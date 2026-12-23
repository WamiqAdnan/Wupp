package com.wa.beastclient.core.calling

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.telecom.DisconnectCause
import android.util.Log
import android.view.Surface
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.calling.CallActivity
import com.wa.bridge.whatsbridge.Whatsbridge
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Coordinates native Rust (`whatsapp-rust`) VoIP signaling, Android full-duplex audio/video
 * pipelines, call foreground service, and call screen state without any browser backend.
 */
object CallStateManager {
    private const val TAG = "CallStateManager"
    private const val CALL_PREFS_NAME = "wupp_call_state"
    private const val KEY_GROUP_CALL_REFUSED_AT = "group_call_refused_at"

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(CallUiState())
    val uiState: StateFlow<CallUiState> = _uiState.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    private val loggedCallIds = ConcurrentHashMap.newKeySet<String>()

    /** Group video tiles: each sender's name and picture, looked up once per call. */
    private data class GroupTileName(val name: String, val avatarPath: String?)
    private val groupTileNames = ConcurrentHashMap<String, GroupTileName>()
    private val groupTileNameLookups = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var initialized = false

    @Volatile
    private var appInForeground = false

    private var audioController: CallAudioController? = null
    private var telecomCoordinator: TelecomCallCoordinator? = null
    private var audioPipeline: NativeVoipAudioPipeline? = null
    private var videoPipeline: NativeVoipVideoPipeline? = null
    private var localPreviewSurface: Surface? = null
    private var remoteVideoSurface: Surface? = null
    private var callTimerJob: Job? = null
    private var failedDismissJob: Job? = null
    private var outgoingDialJob: Job? = null
    private var videoUpgradeJob: Job? = null

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val ctx = context.applicationContext
        appContext = ctx
        StealthMatrixManager.init(ctx)
        audioController = CallAudioController(
            context = ctx,
            onRoutesChanged = { available, active ->
                _uiState.update { it.copy(availableRoutes = available, audioRoute = active) }
            },
            onVoicePlaybackStarted = {
                // Local AudioTrack.play() starts immediately for audio pipeline priming while dialing;
                // never promote to ACTIVE or start the call timer until Rust signals MediaConnected.
            }
        )
        telecomCoordinator = TelecomCallCoordinator(
            context = ctx,
            onRemoteAnswer = { videoCall ->
                mainScope.launch { answerIncomingCall(audioOnly = !videoCall) }
            },
            onRemoteDisconnect = {
                mainScope.launch { declineOrEndCall() }
            },
            onEndpointsChanged = { available, active ->
                audioController?.syncTelecomRoute(available, active)
            },
            onSessionActiveChanged = { active ->
                audioController?.telecomRoutingActive = active
            },
            // Volume or power pressed while a call rings, wherever you are, like WhatsApp (#587).
            onSilenceRequested = {
                mainScope.launch { silenceIncomingRing() }
            }
        ).also { it.registerApp() }
        // #346: ringback tone while the other phone rings, so you know the call is going through.
        val ringback = OutgoingRingback()
        mainScope.launch {
            _uiState.map { shouldPlayOutgoingRingback(it) }
                .distinctUntilChanged()
                .collect { play -> if (play) ringback.start() else ringback.stop() }
        }
        initialized = true
    }

    fun onConfigChanged(config: GlobalStealthConfig) {
        if (_uiState.value.phase == CallPhase.INCOMING_RINGING) {
            val officialPresent = appContext?.let { OfficialWhatsAppHelper.findInstalledPackage(it) != null } == true
            if (config.offlineMode || (config.suppressIncomingRingWhenOfficialInstalled && officialPresent)) {
                audioController?.stopRinging()
            }
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        appInForeground = inForeground
    }

    @Suppress("UNUSED_PARAMETER")
    fun onTrimMemory(level: Int) {
        // No WebView/Gecko engine retained in RAM.
    }

    fun startOutgoingCall(
        context: Context,
        peerJid: String,
        peerName: String,
        peerAvatarPath: String?,
        phoneDigits: String,
        isVideo: Boolean,
        isGroup: Boolean = false
    ) {
        init(context)
        val ctx = context.applicationContext
        val cfg = StealthMatrixManager.config.value

        if (isMetaAiCallBlocked(peerJid)) {
            Toast.makeText(ctx, appString(R.string.chat_this_chat_doesn_t_support_whatsapp), Toast.LENGTH_SHORT).show()
            return
        }

        if (!isCallStartAllowed(_uiState.value.phase)) {
            launchCallActivity(ctx)
            return
        }

        val groupCall = isGroup || peerJid.trim().endsWith("@g.us")
        // After WhatsApp refuses a group call with 427, don't ask again for a while (#307).
        if (groupCall && isGroupCallCooldownActive(groupCallRefusedAt(ctx), System.currentTimeMillis())) {
            Toast.makeText(ctx, GROUP_CALL_NOT_ALLOWED_MESSAGE, Toast.LENGTH_LONG).show()
            return
        }

        if (cfg.offlineMode || cfg.callBackendMode == CallBackendMode.OFF) {
            openOfficialWhatsApp(ctx, phoneDigits)
            return
        }

        val initiallyConnected = runCatching { Whatsbridge.isConnected() }.getOrDefault(false)
        val connState = WaRealtimeService.bridgeStatus.value.connectionState
        if (!initiallyConnected && (
                connState == "QR_READY" ||
                    connState == "PAIR_CODE_READY" ||
                    connState == "OFFLINE_PAUSED" ||
                    connState == "LOGGED_OUT"
                )
        ) {
            Toast.makeText(ctx, appString(R.string.call_state_connect_to_whatsapp_before_placing_calls), Toast.LENGTH_SHORT).show()
            return
        }

        failedDismissJob?.cancel()
        outgoingDialJob?.cancel()
        val displayTitle = peerName.ifBlank { peerJid.substringBefore("@").ifBlank { appString(R.string.call_state_whatsapp_call) } }

        _uiState.value = CallUiState(
            phase = CallPhase.DIALING,
            callId = "",
            peerJid = peerJid,
            peerFromJid = peerJid,
            peerPhoneDigits = phoneDigits,
            peerName = displayTitle,
            peerAvatarPath = peerAvatarPath,
            direction = CallDirection.OUTGOING,
            isVideo = isVideo,
            startedAsVideo = isVideo,
            isGroup = isGroup,
            isMuted = false,
            isCameraOff = !isVideo,
            hasRemoteVideo = false,
            remoteOrientationDegrees = 0,
            pendingVideoUpgrade = false,
            canAnswerInApp = false,
            statusText = when {
                !initiallyConnected -> appString(R.string.call_state_connecting_to_whatsapp)
                isVideo -> appString(R.string.call_state_video_calling)
                else -> appString(R.string.call_calling)
            }
        )

        telecomCoordinator?.startCall(
            displayName = displayTitle,
            phoneDigits = phoneDigits,
            peerJid = peerJid,
            direction = CallDirection.OUTGOING,
            isVideo = isVideo
        )
        audioController?.startInCallAudio(isVideo = isVideo)
        CallForegroundService.sync(ctx, _uiState.value)
        launchCallActivity(ctx)

        outgoingDialJob = ioScope.launch {
            if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                var ready = false
                repeat(24) {
                    val cur = _uiState.value
                    if (cur.phase != CallPhase.DIALING || cur.peerJid != peerJid) return@launch
                    if (runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                        ready = true
                        return@repeat
                    }
                    delay(250L)
                }
                if (!ready) {
                    mainScope.launch {
                        if (_uiState.value.phase == CallPhase.DIALING && _uiState.value.peerJid == peerJid) {
                            failCall(appString(R.string.call_state_still_connecting_to_whatsapp_please_try))
                        }
                    }
                    return@launch
                }
                mainScope.launch {
                    _uiState.update { cur ->
                        // Don't step back to "Calling…" if the other phone already rings.
                        if (cur.phase == CallPhase.DIALING && cur.peerJid == peerJid && !cur.peerRinging) {
                            cur.copy(statusText = if (isVideo) appString(R.string.call_state_video_calling) else appString(R.string.call_calling))
                        } else cur
                    }
                }
            }

            runCatching {
                Whatsbridge.startOutgoingCall(peerJid, isVideo, isGroup)
            }.onSuccess { callId ->
                mainScope.launch {
                    val cur = _uiState.value
                    if (cur.phase == CallPhase.IDLE || cur.phase == CallPhase.FAILED) {
                        if (callId.isNotBlank()) {
                            ioScope.launch { runCatching { Whatsbridge.terminateCall(callId) } }
                        }
                        return@launch
                    }
                    if (callId.isBlank()) {
                        failCall(appString(R.string.call_state_could_not_obtain_call_id))
                        return@launch
                    }
                    _uiState.update { it.copy(callId = callId) }
                    ensureMediaPipelinesStarted(callId = callId, startVideo = isVideo)
                }
            }.onFailure { err ->
                Log.w(TAG, "startOutgoingCall failed: ${err.message}", err)
                AppLogManager.log("WARN", TAG, "startOutgoingCall failed: ${err.message}", err)
                val notAllowed = groupCall && isGroupCallNotAllowedError(err.message)
                if (notAllowed) markGroupCallRefused(ctx, System.currentTimeMillis())
                mainScope.launch {
                    failCall(
                        if (notAllowed) GROUP_CALL_NOT_ALLOWED_MESSAGE
                        else err.message?.ifBlank { null } ?: appString(R.string.call_state_couldn_t_place_call)
                    )
                }
            }
        }
    }

    fun onGoIncomingCall(
        callId: String,
        fromJid: String,
        callerJid: String,
        callerAltJid: String,
        peerName: String,
        peerAvatarPath: String?,
        isVideo: Boolean,
        isGroup: Boolean = false,
        @Suppress("UNUSED_PARAMETER") isNotice: Boolean = false,
        isSavedContact: Boolean = false,
        chatJid: String = "",
        callerName: String = ""
    ) {
        val ctx = appContext ?: return
        init(ctx)
        if (callId.isBlank()) return

        val cfg = StealthMatrixManager.config.value
        val individualCaller = callerJid.ifBlank { fromJid }
        val effectiveIsGroup = isGroup || chatJid.endsWith("@g.us") || individualCaller.endsWith("@g.us")
        val targetChatJid = resolveIncomingCallTargetChatJid(
            chatJid = chatJid,
            callerJid = individualCaller,
            fromJid = fromJid,
            isGroup = effectiveIsGroup
        )
        when (resolveIncomingAntiCallAction(cfg.antiCallMode, isSavedContact)) {
            IncomingCallPolicyAction.SILENCE -> return
            IncomingCallPolicyAction.REJECT -> {
                if (loggedCallIds.size > 512) loggedCallIds.clear()
                if (shouldPersistLocalCallLog(targetChatJid, effectiveIsGroup) && loggedCallIds.add(callId)) {
                    WaRealtimeService.recordLocalCallLog(
                        context = ctx,
                        callId = callId,
                        peerJid = targetChatJid,
                        isFromMe = false,
                        isVideo = isVideo,
                        isGroup = effectiveIsGroup,
                        timestampMs = System.currentTimeMillis(),
                        durationSec = 0,
                        subtitleOverride = CALL_LOG_BLOCKED_BY_ANTI_CALL,
                        senderJid = individualCaller,
                        senderName = callerName
                    )
                }
                ioScope.launch {
                    runCatching {
                        Whatsbridge.rejectCall(fromJid.ifBlank { individualCaller }, callId)
                    }.onFailure { err ->
                        Log.w(TAG, "Anti-Call reject failed: ${err.message}", err)
                    }
                }
                return
            }
            IncomingCallPolicyAction.ALLOW -> Unit
        }

        val cur = _uiState.value
        if (cur.phase != CallPhase.IDLE && cur.phase != CallPhase.FAILED) {
            return
        }

        failedDismissJob?.cancel()
        val canAnswerInApp = !cfg.offlineMode && cfg.callBackendMode != CallBackendMode.OFF
        val digits = if (effectiveIsGroup) "" else extractDialablePhoneDigits(individualCaller, callerAltJid)
        val label = peerName.ifBlank {
            digits.takeIf { it.isNotEmpty() }?.let { "+$it" }
                ?: targetChatJid.substringBefore("@").ifBlank { appString(R.string.call_state_whatsapp_call) }
        }

        _uiState.value = CallUiState(
            phase = CallPhase.INCOMING_RINGING,
            callId = callId,
            peerJid = targetChatJid,
            peerFromJid = fromJid.ifBlank { individualCaller },
            peerPhoneDigits = digits,
            peerName = label,
            peerAvatarPath = peerAvatarPath,
            senderJid = individualCaller,
            senderName = callerName,
            direction = CallDirection.INCOMING,
            isVideo = isVideo,
            startedAsVideo = isVideo,
            isGroup = effectiveIsGroup,
            isMuted = false,
            isCameraOff = !isVideo,
            hasRemoteVideo = false,
            remoteOrientationDegrees = 0,
            pendingVideoUpgrade = false,
            canAnswerInApp = canAnswerInApp,
            statusText = if (isVideo) appString(R.string.call_state_incoming_video_call) else appString(R.string.call_state_incoming_voice_call)
        )

        val officialInstalled = OfficialWhatsAppHelper.findInstalledPackage(ctx) != null
        if (shouldRingLocallyForIncomingCall(cfg.suppressIncomingRingWhenOfficialInstalled, officialInstalled)) {
            telecomCoordinator?.startCall(
                displayName = label,
                phoneDigits = digits,
                peerJid = targetChatJid,
                direction = CallDirection.INCOMING,
                isVideo = isVideo
            )
            audioController?.startRinging()
            CallForegroundService.sync(ctx, _uiState.value)
            // #646: like WhatsApp, a call only takes over the screen when Wupp is open. In another
            // app it rings as a banner with Answer and Decline; on a locked phone Android opens
            // the call screen from the call notification.
            if (shouldOpenIncomingCallScreen(appInForeground, isPhoneLocked(ctx), FullScreenCallAccess.isAllowed(ctx))) {
                launchCallActivity(ctx)
            }
        }
    }

    /** Locked or screen off: nobody is in the middle of using another app. */
    private fun isPhoneLocked(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val power = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        return keyguard?.isKeyguardLocked == true || power?.isInteractive == false
    }

    /**
     * Stops the ringtone and vibration but keeps the call ringing on screen, so it can still be
     * answered or declined (#421). Local only: nothing is sent to WhatsApp.
     */
    fun silenceIncomingRing() {
        if (_uiState.value.phase != CallPhase.INCOMING_RINGING) return
        audioController?.stopRinging()
        _uiState.update { if (it.phase == CallPhase.INCOMING_RINGING) it.copy(ringSilenced = true) else it }
    }

    /** When the current incoming call was answered, for the log. */
    private var answeredAtMs = 0L

    fun answerIncomingCall(audioOnly: Boolean = false) {
        val ctx = appContext ?: return
        val cur = _uiState.value
        if (cur.phase != CallPhase.INCOMING_RINGING) return

        if (!cur.canAnswerInApp) {
            openOfficialWhatsAppFallback()
            return
        }

        val answerVideo = cur.isVideo && !audioOnly
        answeredAtMs = SystemClock.elapsedRealtime()
        audioController?.stopRinging()
        telecomCoordinator?.markAnswered(isVideo = answerVideo)
        _uiState.update {
            it.copy(
                phase = CallPhase.CONNECTING,
                isVideo = answerVideo,
                isCameraOff = !answerVideo,
                statusText = appString(R.string.call_connecting)
            )
        }
        // Queue MODE_IN_COMMUNICATION & voice focus on the audio thread (never here on the main thread, #459);
        // the mic waits for it before opening. Then promote the FGS mic type before capture starts.
        audioController?.startInCallAudio(isVideo = answerVideo)
        CallForegroundService.sync(ctx, _uiState.value)

        val targetCallId = cur.callId
        ioScope.launch {
            runCatching {
                Whatsbridge.acceptIncomingCall(targetCallId, answerVideo)
            }.onSuccess { actualId ->
                mainScope.launch {
                    val activeId = actualId.ifBlank { targetCallId }
                    if (_uiState.value.phase == CallPhase.IDLE) {
                        if (activeId.isNotBlank()) {
                            ioScope.launch { runCatching { Whatsbridge.terminateCall(activeId) } }
                        }
                        return@launch
                    }
                    _uiState.update { it.copy(callId = activeId) }
                    ensureMediaPipelinesStarted(callId = activeId, startVideo = answerVideo)
                }
            }.onFailure { err ->
                Log.w(TAG, "acceptIncomingCall failed: ${err.message}", err)
                AppLogManager.log("WARN", TAG, "acceptIncomingCall failed: ${err.message}", err)
                // The engine text stays in the log; the screen gets a short, translated line (#616).
                val endedFirst = isCallEndedBeforeConnect(err.message)
                mainScope.launch {
                    failCall(
                        appString(
                            if (endedFirst) R.string.call_state_ended_before_connect
                            else R.string.call_state_couldn_t_answer_call
                        ),
                        telecomDisconnectCause = if (endedFirst) DisconnectCause.REMOTE else DisconnectCause.ERROR
                    )
                }
            }
        }
    }

    fun declineOrEndCall() {
        val cur = _uiState.value
        if (cur.phase == CallPhase.IDLE) return

        val callId = cur.callId
        val fromJid = cur.peerFromJid.ifBlank { cur.peerJid }
        val wasIncomingRinging = cur.phase == CallPhase.INCOMING_RINGING

        val isOutgoing = cur.direction == CallDirection.OUTGOING
        recordFinishedCallLog(
            cur = cur,
            titleOverride = null,
            subtitleOverride = when {
                cur.phase == CallPhase.ACTIVE && cur.durationSec > 0 -> null
                wasIncomingRinging -> "Declined"
                isOutgoing -> "No answer"
                else -> "Ended"
            }
        )
        resetToIdle(
            telecomDisconnectCause = resolveTelecomDisconnectCause(
                reason = "local",
                wasAnswered = cur.phase == CallPhase.ACTIVE,
                wasIncoming = !isOutgoing
            )
        )

        if (callId.isNotBlank()) {
            ioScope.launch {
                runCatching {
                    if (wasIncomingRinging) {
                        Whatsbridge.rejectCall(fromJid, callId)
                    } else {
                        Whatsbridge.terminateCall(callId)
                    }
                }.onFailure {
                    Log.w(TAG, "Remote call reject/terminate note: ${it.message}")
                }
            }
        }
    }

    fun onGoCallTerminated(callId: String, reason: String) {
        mainScope.launch {
            val cur = _uiState.value
            if (!shouldDismissCallFromGoSignal(cur, callId)) return@launch

            val cleanReason = reason.trim()
            if (cur.phase == CallPhase.CONNECTING && cur.direction == CallDirection.INCOMING) {
                // Tells a caller who gave up apart from a call WhatsApp dropped as we answered (#794).
                val waitedMs = SystemClock.elapsedRealtime() - answeredAtMs
                AppLogManager.log("WARN", TAG, "answered call ended from the other side after ${waitedMs}ms: reason=$cleanReason video=${cur.isVideo}")
            }
            val wasMissed = cleanReason.equals("missed", ignoreCase = true) ||
                cleanReason.equals("timeout", ignoreCase = true) ||
                cleanReason.equals("unanswered", ignoreCase = true)
            recordFinishedCallLog(
                cur = cur,
                titleOverride = when {
                    wasMissed && cur.direction == CallDirection.INCOMING ->
                        if (cur.isVideo) "Missed video call" else "Missed voice call"
                    else -> null
                },
                subtitleOverride = when {
                    cur.phase == CallPhase.ACTIVE && cur.durationSec > 0 -> null
                    wasMissed && cur.direction == CallDirection.INCOMING -> "Tap to call back"
                    cleanReason.equals("busy", ignoreCase = true) -> "No answer"
                    cleanReason.equals("rejected", ignoreCase = true) ||
                        cleanReason.equals("declined", ignoreCase = true) ->
                        if (cur.direction == CallDirection.OUTGOING) "No answer" else "Declined"
                    cleanReason.equals("terminated", ignoreCase = true) && cur.direction == CallDirection.INCOMING && cur.phase == CallPhase.INCOMING_RINGING ->
                        "Tap to call back"
                    else -> if (cur.durationSec > 0) null else "No answer"
                }
            )
            val telecomCause = resolveTelecomDisconnectCause(
                reason = cleanReason,
                wasAnswered = cur.phase == CallPhase.ACTIVE,
                wasIncoming = cur.direction == CallDirection.INCOMING
            )
            val showReason = cur.phase != CallPhase.ACTIVE &&
                cleanReason.isNotBlank() &&
                !cleanReason.equals("ended", ignoreCase = true) &&
                !cleanReason.equals("closed", ignoreCase = true)
            if (showReason) {
                failCall(formatTerminationReason(cleanReason), telecomDisconnectCause = telecomCause)
            } else {
                resetToIdle(telecomDisconnectCause = telecomCause)
            }
        }
    }

    fun onGoCallAcceptedElsewhere(callId: String) {
        mainScope.launch {
            val cur = _uiState.value
            if (!shouldDismissCallFromGoSignal(cur, callId)) return@launch
            recordFinishedCallLog(
                cur = cur,
                titleOverride = null,
                subtitleOverride = "Answered elsewhere"
            )
            resetToIdle(telecomDisconnectCause = DisconnectCause.ANSWERED_ELSEWHERE)
        }
    }

    fun onNativeCallStateUpdate(callId: String, state: String, isVideo: Boolean) {
        mainScope.launch {
            val cur = _uiState.value
            when (val decision = resolveNativeCallStateUpdate(cur, callId, state, isVideo)) {
                is CallStateUpdateDecision.Ignore -> return@launch
                is CallStateUpdateDecision.SyncState -> {
                    _uiState.value = decision.newState
                    appContext?.let { CallForegroundService.sync(it, decision.newState) }
                }
                is CallStateUpdateDecision.ActivateCall -> {
                    transitionToActive(decision.effectiveCallId, decision.remoteVideo)
                }
            }
        }
    }

    fun onOutgoingOfferDeliveryReceipt(peerCandidates: Collection<String>) {
        if (peerCandidates.isEmpty()) return
        mainScope.launch {
            val cur = _uiState.value
            val updated = resolveOutgoingOfferReceiptToRinging(cur, peerCandidates) ?: return@launch
            _uiState.value = updated
            appContext?.let { CallForegroundService.sync(it, updated) }
        }
    }

    fun onNativeVideoStateUpdate(
        callId: String,
        videoState: String,
        orientationQuarterTurns: Int,
        upgradePending: Boolean,
        isVideo: Boolean
    ) {
        mainScope.launch {
            val cur = _uiState.value
            if (cur.phase == CallPhase.IDLE || cur.phase == CallPhase.FAILED) return@launch
            if (callId.isNotBlank() && cur.callId.isNotBlank() && cur.callId != callId) return@launch

            val activeId = cur.callId.ifBlank { callId }

            when (videoState.trim()) {
                "Enabled", "UpgradeAccept" -> {
                    _uiState.update {
                        it.copy(
                            isVideo = true,
                            hasRemoteVideo = true,
                            pendingVideoUpgrade = false,
                            remoteOrientationDegrees = if (!it.isRtpOrientationActive) {
                                resolveRemoteOrientation(it.remoteOrientationDegrees, orientationQuarterTurns)
                            } else it.remoteOrientationDegrees
                        )
                    }
                    audioController?.updateVideoState(true)
                    ensureMediaPipelinesStarted(activeId, startVideo = true)
                    if (!_uiState.value.isCameraOff) {
                        videoPipeline?.requestSyncKeyframeBurst()
                    }
                    if (activeId.isNotBlank()) {
                        ioScope.launch { runCatching { Whatsbridge.requestPeerKeyframe(activeId) } }
                    }
                    appContext?.let { CallForegroundService.sync(it, _uiState.value) }
                }
                "UpgradeRequest", "UpgradeRequestV2" -> {
                    _uiState.update {
                        it.copy(
                            pendingVideoUpgrade = upgradePending,
                            remoteOrientationDegrees = if (!it.isRtpOrientationActive) {
                                resolveRemoteOrientation(it.remoteOrientationDegrees, orientationQuarterTurns)
                            } else it.remoteOrientationDegrees
                        )
                    }
                }
                "UpgradeReject", "UpgradeRejectByTimeout", "UpgradeCancel", "UpgradeCancelByTimeout" -> {
                    _uiState.update { it.copy(pendingVideoUpgrade = false) }
                }
                "Paused", "Held", "Disabled", "Stopped" -> {
                    _uiState.update {
                        it.copy(
                            hasRemoteVideo = false,
                            isRtpOrientationActive = false,
                            isVideo = isVideo || !it.isCameraOff,
                            pendingVideoUpgrade = false,
                            remoteOrientationDegrees = resolveRemoteOrientation(it.remoteOrientationDegrees, orientationQuarterTurns)
                        )
                    }
                }
                else -> {
                    _uiState.update {
                        if (!it.isRtpOrientationActive) {
                            it.copy(remoteOrientationDegrees = resolveRemoteOrientation(it.remoteOrientationDegrees, orientationQuarterTurns))
                        } else it
                    }
                }
            }
        }
    }

    fun onNativeKeyframeNeeded(callId: String) {
        val cur = _uiState.value
        if (callId.isNotBlank() && cur.callId.isNotBlank() && cur.callId != callId) return
        videoPipeline?.requestSyncKeyframe()
    }

    /**
     * The call's network dropped ([reconnecting] = true) or came back. The bridge keeps the call
     * up through it (up to about 30 s), so this only changes what the screen says.
     */
    fun onCallNetworkChanged(reconnecting: Boolean) {
        mainScope.launch {
            val cur = _uiState.value
            if (!cur.isInProgress || cur.phase == CallPhase.FAILED || cur.isReconnecting == reconnecting) return@launch
            _uiState.update {
                it.copy(
                    isReconnecting = reconnecting,
                    statusText = callStatusText(it.copy(isReconnecting = reconnecting))
                )
            }
            if (!reconnecting && cur.isVideo && !cur.isCameraOff) {
                // The picture froze while the network was gone; start it again from a full frame.
                videoPipeline?.requestSyncKeyframeBurst()
            }
            appContext?.let { CallForegroundService.sync(it, _uiState.value) }
        }
    }

    /** What the status line says during a connected call. */
    private fun callStatusText(state: CallUiState): String =
        if (state.phase == CallPhase.ACTIVE && state.isReconnecting) {
            appString(R.string.call_state_reconnecting)
        } else if (state.phase == CallPhase.ACTIVE) {
            formatCallTimer(state.durationSec)
        } else {
            state.statusText
        }

    fun onMediaPermissionsGranted() {
        val cur = _uiState.value
        if (cur.phase == CallPhase.IDLE || cur.phase == CallPhase.FAILED) return
        if (cur.callId.isNotBlank()) {
            ensureMediaPipelinesStarted(cur.callId, startVideo = cur.isVideo)
        }
    }

    fun toggleMute() {
        val cur = _uiState.value
        if (!cur.isInProgress) return
        val next = !cur.isMuted
        _uiState.update { it.copy(isMuted = next) }
        audioPipeline?.setMuted(next)
        if (cur.callId.isNotBlank()) {
            ioScope.launch { runCatching { Whatsbridge.setCallMuted(cur.callId, next) } }
        }
    }

    fun toggleCallRecording() {
        val cur = _uiState.value
        val ctx = appContext ?: return
        val pipeline = audioPipeline ?: return
        if (cur.phase != CallPhase.ACTIVE && !cur.isRecording) return

        if (cur.isRecording) {
            val saved = runCatching { pipeline.stopRecording() }.getOrNull()
            _uiState.update {
                it.copy(
                    isRecording = false,
                    recordingStartedEpochMs = 0L,
                    recordingDurationSec = 0,
                    lastRecordingPath = saved?.absolutePath ?: it.lastRecordingPath
                )
            }
            mainScope.launch {
                val msg = if (saved != null) appString(R.string.call_state_call_recording_saved_to_media_vault) else appString(R.string.call_state_call_recording_stopped)
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }
        } else {
            val dir = EagerMediaVault.callRecordingsVaultDir(ctx)
            val safePeer = cur.peerName
                .ifBlank { cur.peerPhoneDigits }
                .ifBlank { cur.peerJid.substringBefore("@") }
                .let { EagerMediaVault.sanitizeVaultFolderName(it) }
                .take(24)
            val outFile = java.io.File(dir, "call_${safePeer}_${System.currentTimeMillis()}.wav")
            if (pipeline.startRecording(outFile)) {
                val now = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        isRecording = true,
                        recordingStartedEpochMs = now,
                        recordingDurationSec = 0
                    )
                }
                mainScope.launch {
                    Toast.makeText(ctx, appString(R.string.call_state_recording_call_locally), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun toggleCamera() {
        val cur = _uiState.value
        if (!cur.isInProgress) return
        if (!cur.isVideo) {
            upgradeToVideo()
            return
        }
        val nextOff = !cur.isCameraOff
        val enable = !nextOff
        _uiState.update {
            it.copy(
                isCameraOff = nextOff,
                isVideo = it.isVideo || enable,
                pendingVideoUpgrade = false
            )
        }
        val canSendCam = enable && hasCameraPermission()
        if (enable) {
            audioController?.updateVideoState(true)
        }
        appContext?.let { CallForegroundService.sync(it, _uiState.value) }
        if (cur.callId.isNotBlank()) {
            if (enable && videoPipeline == null) {
                ensureMediaPipelinesStarted(cur.callId, startVideo = true)
            } else {
                videoPipeline?.setCameraEnabled(canSendCam)
            }
            ioScope.launch {
                val res = runCatching { Whatsbridge.setCallVideoEnabled(cur.callId, enable) }
                res.onFailure { err ->
                    Log.w(TAG, "setCallVideoEnabled($enable) failed: ${err.message}")
                    AppLogManager.log("WARN", TAG, "setCallVideoEnabled($enable) failed: ${err.message}")
                }
                if (enable) {
                    mainScope.launch {
                        if (_uiState.value.isInProgress && !_uiState.value.isCameraOff) {
                            videoPipeline?.requestSyncKeyframeBurst()
                        }
                    }
                    runCatching { Whatsbridge.requestPeerKeyframe(cur.callId) }
                }
            }
        }
    }

    fun upgradeToVideo() {
        val cur = _uiState.value
        if (!cur.isInProgress) return
        if (videoUpgradeJob?.isActive == true) return
        val wasVideo = cur.isVideo
        val targetCallId = cur.callId
        _uiState.update {
            it.copy(
                isVideo = true,
                isCameraOff = false,
                pendingVideoUpgrade = false
            )
        }
        audioController?.updateVideoState(true)
        appContext?.let { CallForegroundService.sync(it, _uiState.value) }
        if (targetCallId.isBlank()) return

        videoUpgradeJob = ioScope.launch {
            // Attach Rust video channels & send <video state=11> FIRST so the FGS promotes to
            // FOREGROUND_SERVICE_TYPE_CAMERA, Compose mounts TextureView, and the video pipeline
            // never races ahead of Rust's video channel setup or drops its first IDR.
            val res = runCatching { Whatsbridge.setCallVideoEnabled(targetCallId, true) }
            if (res.isFailure) {
                val err = res.exceptionOrNull()
                Log.w(TAG, "upgradeToVideo setCallVideoEnabled(true) failed: ${err?.message}", err)
                AppLogManager.log(
                    "ERROR",
                    TAG,
                    "upgradeToVideo setCallVideoEnabled(true) failed: ${err?.message}",
                    err
                )
                mainScope.launch {
                    val latest = _uiState.value
                    if (latest.isInProgress && latest.callId == targetCallId && !latest.hasRemoteVideo && !wasVideo) {
                        _uiState.update {
                            it.copy(
                                isVideo = false,
                                isCameraOff = true,
                                pendingVideoUpgrade = false
                            )
                        }
                        audioController?.updateVideoState(false)
                        appContext?.let { ctx ->
                            CallForegroundService.sync(ctx, _uiState.value)
                            Toast.makeText(
                                ctx,
                                err?.message?.ifBlank { null } ?: "Could not switch to video call",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                return@launch
            }

            mainScope.launch {
                val latest = _uiState.value
                if (!latest.isInProgress || latest.callId != targetCallId || latest.isCameraOff) {
                    return@launch
                }
                if (videoPipeline == null) {
                    ensureMediaPipelinesStarted(targetCallId, startVideo = true)
                } else {
                    videoPipeline?.setCameraEnabled(hasCameraPermission())
                }
                videoPipeline?.requestSyncKeyframeBurst()
            }
            runCatching { Whatsbridge.requestPeerKeyframe(targetCallId) }
        }
    }

    fun declineVideoUpgrade() {
        val cur = _uiState.value
        if (!cur.pendingVideoUpgrade) return
        _uiState.update { it.copy(pendingVideoUpgrade = false) }
        if (cur.callId.isNotBlank() && videoPipeline != null) {
            ioScope.launch { runCatching { Whatsbridge.setCallVideoEnabled(cur.callId, false) } }
        }
    }

    fun flipCamera() {
        videoPipeline?.switchCamera()
    }

    private var routeFallbackJob: Job? = null

    fun setAudioRoute(route: CallAudioRoute) {
        routeFallbackJob?.cancel()
        if (telecomCoordinator?.requestAudioRoute(route) != true) {
            audioController?.setAudioRoute(route)
            return
        }
        // #715: some phones' call system (seen on Android 12) quietly ignores the switch, so the
        // speaker button does nothing. If the route hasn't changed shortly after, switch it here.
        routeFallbackJob = mainScope.launch {
            kotlinx.coroutines.delay(TELECOM_ROUTE_FALLBACK_MS)
            val state = _uiState.value
            if (state.audioRoute != route && state.phase in ROUTE_FALLBACK_PHASES) {
                audioController?.setAudioRoute(route)
            }
        }
    }

    fun playAudioEmoji(emojiId: String) {
        val cur = _uiState.value
        val ctx = appContext ?: return
        val pipeline = audioPipeline ?: return
        if (!shouldShowCallAudioEmojiControls(cur.phase, cur.peerAccepted)) return

        if (cur.activeAudioEmojiId == emojiId) {
            pipeline.stopAudioEmoji()
            _uiState.update { it.copy(activeAudioEmojiId = null) }
            return
        }

        val emoji = findCallAudioEmoji(emojiId) ?: return
        _uiState.update { it.copy(activeAudioEmojiId = emoji.id) }
        ioScope.launch {
            val samples = CallAudioEmojiStore.loadPcmSamples(ctx, emoji)
            val snap = _uiState.value
            if (!shouldShowCallAudioEmojiControls(snap.phase, snap.peerAccepted) ||
                snap.activeAudioEmojiId != emoji.id
            ) {
                return@launch
            }
            if (samples.isEmpty()) {
                mainScope.launch {
                    _uiState.update {
                        if (it.activeAudioEmojiId == emoji.id) it.copy(activeAudioEmojiId = null) else it
                    }
                }
                return@launch
            }
            pipeline.playAudioEmoji(emoji.id, samples) { finishedId ->
                mainScope.launch {
                    _uiState.update { state ->
                        if (state.activeAudioEmojiId == finishedId) state.copy(activeAudioEmojiId = null)
                        else state
                    }
                }
            }
        }
    }

    fun stopAudioEmoji() {
        audioPipeline?.stopAudioEmoji()
        _uiState.update { it.copy(activeAudioEmojiId = null) }
    }

    /**
     * Set by the call UI while the self-view TextureView is alive; resizes its default buffer to the
     * capture size the pipeline just picked (safe to call from any thread).
     */
    @Volatile
    var localPreviewBufferSizer: ((Int, Int) -> Unit)? = null

    /**
     * Single source of truth for the self-view buffer size: the last capture size the pipeline
     * picked (landscape). The UI's recomposition path must use this instead of Compose state, which
     * can lag behind a camera flip and would otherwise restore the previous camera's size.
     */
    @Volatile
    var lastCaptureBuffer: Pair<Int, Int>? = null

    fun attachLocalVideoSurface(surface: Surface?, onPreviousDetached: (() -> Unit)? = null) {
        localPreviewSurface = surface
        val pipeline = videoPipeline
        if (pipeline != null) {
            pipeline.setLocalPreviewSurface(surface, onPreviousDetached)
        } else {
            onPreviousDetached?.invoke()
        }
    }

    fun attachRemoteVideoSurface(surface: Surface?, onPreviousDetached: (() -> Unit)? = null) {
        remoteVideoSurface = surface
        val pipeline = videoPipeline
        if (pipeline != null) {
            pipeline.setRemoteSurface(surface, onPreviousDetached)
        } else {
            onPreviousDetached?.invoke()
        }
    }

    /** A group call tile for [senderJid] has [surface] ready to show their video. */
    fun attachGroupTileSurface(senderJid: String, surface: Surface) {
        videoPipeline?.attachGroupTileSurface(senderJid, surface)
    }

    /** The tile is letting go of [surface]; [onDetached] runs once nothing draws into it. */
    fun detachGroupTileSurface(senderJid: String, surface: Surface, onDetached: (() -> Unit)? = null) {
        val pipeline = videoPipeline
        if (pipeline != null) {
            pipeline.detachGroupTileSurface(senderJid, surface, onDetached)
        } else {
            onDetached?.invoke()
        }
    }

    /**
     * The people sending video in a group call changed. Their names and pictures come from what
     * the phone already knows (saved name, push name, number), once per person per call.
     */
    private fun onGroupVideoTilesChanged(tiles: List<GroupVideoTile>) {
        mainScope.launch {
            _uiState.update { cur -> cur.copy(groupVideoTiles = tiles.map(::withGroupTileName)) }
        }
        val missing = tiles.map { it.senderJid }
            .filter { !groupTileNames.containsKey(it) && groupTileNameLookups.add(it) }
        if (missing.isEmpty()) return
        ioScope.launch {
            val json = runCatching {
                JSONObject(WaRealtimeService.resolveParticipantNamesJson(missing.joinToString(",")))
            }.getOrNull()
            for (jid in missing) {
                val entry = json?.optJSONObject(jid)
                groupTileNames[jid] = GroupTileName(
                    name = groupTileDisplayName(
                        jid = jid,
                        resolvedName = entry?.optString("name").orEmpty(),
                        resolvedPhone = entry?.optString("phone").orEmpty()
                    ),
                    avatarPath = entry?.optString("avatarPath")?.takeIf { it.isNotBlank() }
                )
            }
            mainScope.launch {
                _uiState.update { cur ->
                    cur.copy(groupVideoTiles = cur.groupVideoTiles.map(::withGroupTileName))
                }
            }
        }
    }

    private fun withGroupTileName(tile: GroupVideoTile): GroupVideoTile {
        val known = groupTileNames[tile.senderJid] ?: return tile
        return tile.copy(name = known.name, avatarPath = known.avatarPath)
    }

    fun dismissFailedScreen() {
        failedDismissJob?.cancel()
        if (_uiState.value.phase == CallPhase.FAILED) {
            resetToIdle()
        }
    }

    fun launchCallActivity(context: Context) {
        runCatching {
            val intent = Intent(context, CallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        }.onFailure {
            Log.w(TAG, "Failed launching CallActivity: ${it.message}")
        }
    }

    fun openOfficialWhatsAppFallback() {
        val ctx = appContext ?: return
        val cur = _uiState.value
        openOfficialWhatsApp(ctx, cur.peerPhoneDigits)
        if (cur.phase != CallPhase.IDLE) {
            resetToIdle()
        }
    }

    fun openOfficialWhatsApp(context: Context, phoneDigits: String = "") {
        val cleanDigits = phoneDigits.filter { it.isDigit() }
        val pm = context.packageManager
        val targetPkg = OfficialWhatsAppHelper.findInstalledPackage(context)

        val intent = if (cleanDigits.length >= 7) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$cleanDigits")).apply {
                targetPkg?.let { setPackage(it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else if (targetPkg != null) {
            pm.getLaunchIntentForPackage(targetPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else null

        if (intent != null) {
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, appString(R.string.call_state_official_whatsapp_is_not_installed), Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, appString(R.string.call_state_official_whatsapp_is_not_installed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun transitionToActive(callId: String, remoteVideo: Boolean) {
        val cur = _uiState.value
        if (cur.phase == CallPhase.IDLE || cur.phase == CallPhase.FAILED) return

        val effectiveId = callId.ifBlank { cur.callId }
        val wasActive = cur.phase == CallPhase.ACTIVE
        val startedAt = if (cur.connectedAtEpochMs > 0L) cur.connectedAtEpochMs else System.currentTimeMillis()
        val videoMode = cur.isVideo || remoteVideo

        _uiState.update {
            it.copy(
                callId = effectiveId,
                phase = CallPhase.ACTIVE,
                peerAccepted = true,
                isVideo = videoMode,
                hasRemoteVideo = it.hasRemoteVideo || remoteVideo,
                connectedAtEpochMs = startedAt,
                statusText = if (wasActive) it.statusText else formatCallTimer(it.durationSec)
            )
        }

        telecomCoordinator?.markActive()
        audioController?.startInCallAudio(isVideo = videoMode)
        appContext?.let { CallAudioEmojiStore.preloadAsync(it) }
        if (effectiveId.isNotBlank()) {
            ensureMediaPipelinesStarted(effectiveId, startVideo = videoMode)
            if (videoMode && !_uiState.value.isCameraOff) {
                videoPipeline?.requestSyncKeyframeBurst()
            }
            if (!wasActive && StealthMatrixManager.config.value.autoRecordCalls && !_uiState.value.isRecording) {
                toggleCallRecording()
            }
        }
        appContext?.let { CallForegroundService.sync(it, _uiState.value) }

        if (callTimerJob?.isActive != true) {
            callTimerJob = mainScope.launch {
                while (isActive) {
                    val snap = _uiState.value
                    if (snap.phase != CallPhase.ACTIVE) break
                    val now = System.currentTimeMillis()
                    val elapsedSec = ((now - snap.connectedAtEpochMs) / 1000L)
                        .toInt()
                        .coerceAtLeast(0)
                    val recSec = if (snap.isRecording && snap.recordingStartedEpochMs > 0L) {
                        ((now - snap.recordingStartedEpochMs) / 1000L).toInt().coerceAtLeast(0)
                    } else 0
                    _uiState.update {
                        it.copy(
                            durationSec = elapsedSec,
                            statusText = callStatusText(it.copy(durationSec = elapsedSec)),
                            recordingDurationSec = recSec
                        )
                    }
                    delay(1000L)
                }
            }
        }
    }

    @Synchronized
    private fun ensureMediaPipelinesStarted(callId: String, startVideo: Boolean) {
        val ctx = appContext ?: return
        if (callId.isBlank()) return

        if (audioPipeline == null && hasMicPermission()) {
            audioPipeline = NativeVoipAudioPipeline(callId).apply {
                setMuted(_uiState.value.isMuted)
                start()
            }
        }

        if (startVideo) {
            val sendCam = !_uiState.value.isCameraOff && hasCameraPermission()
            if (videoPipeline == null) {
                videoPipeline = NativeVoipVideoPipeline(
                    context = ctx,
                    callId = callId,
                    onRemoteOrientationDegrees = { deg ->
                        mainScope.launch {
                            _uiState.update {
                                it.copy(
                                    remoteOrientationDegrees = deg,
                                    isRtpOrientationActive = true
                                )
                            }
                        }
                    },
                    onRemoteCodecRotationDegrees = { rotDeg ->
                        mainScope.launch {
                            _uiState.update { it.copy(remoteCodecRotationDegrees = rotDeg) }
                        }
                    },
                    onRemoteVideoSizeChanged = { w, h ->
                        mainScope.launch {
                            _uiState.update {
                                it.copy(
                                    remoteVideoWidth = w,
                                    remoteVideoHeight = h,
                                    hasRemoteVideo = true
                                )
                            }
                        }
                    },
                    onLocalCaptureSizeChosen = { w, h ->
                        lastCaptureBuffer = previewBufferSizeForCapture(w, h)
                        localPreviewBufferSizer?.invoke(w, h)
                    },
                    lossRecoveryEnabled = !_uiState.value.isGroup,
                    onLocalVideoSizeChanged = { w, h ->
                        mainScope.launch {
                            _uiState.update {
                                it.copy(
                                    localVideoWidth = w,
                                    localVideoHeight = h
                                )
                            }
                        }
                    },
                    onRemoteFirstFrameDecoded = {
                        mainScope.launch {
                            _uiState.update { cur ->
                                if (cur.hasRemoteVideo) cur else cur.copy(hasRemoteVideo = true)
                            }
                        }
                    },
                    onRemoteVideoPacketReceived = {
                        mainScope.launch {
                            _uiState.update { cur ->
                                if (cur.hasRemoteVideo) cur else cur.copy(hasRemoteVideo = true, isVideo = true)
                            }
                        }
                    },
                    onGroupVideoTilesChanged = { tiles -> onGroupVideoTilesChanged(tiles) }
                ).apply {
                    setLocalPreviewSurface(localPreviewSurface)
                    setRemoteSurface(remoteVideoSurface)
                    start(enableSendCamera = sendCam)
                }
            } else {
                videoPipeline?.setCameraEnabled(sendCam)
            }
        }
    }

    @Synchronized
    private fun stopPipelines() {
        runCatching { audioPipeline?.stop() }
        audioPipeline = null
        runCatching { videoPipeline?.stop() }
        videoPipeline = null
        lastCaptureBuffer = null
        groupTileNames.clear()
        groupTileNameLookups.clear()
    }

    private fun callPrefs(ctx: Context) = AccountManager.getScopedPreferences(ctx, CALL_PREFS_NAME)

    private fun groupCallRefusedAt(ctx: Context): Long =
        callPrefs(ctx).getLong(KEY_GROUP_CALL_REFUSED_AT, 0L)

    private fun markGroupCallRefused(ctx: Context, nowMs: Long) {
        callPrefs(ctx).edit().putLong(KEY_GROUP_CALL_REFUSED_AT, nowMs).apply()
    }

    private fun failCall(reason: String, telecomDisconnectCause: Int = DisconnectCause.ERROR) {
        AppLogManager.log("WARN", "VoIP", "Call ended/failed: $reason")
        outgoingDialJob?.cancel()
        outgoingDialJob = null
        videoUpgradeJob?.cancel()
        videoUpgradeJob = null
        callTimerJob?.cancel()
        callTimerJob = null
        stopPipelines()
        telecomCoordinator?.disconnect(telecomDisconnectCause)
        audioController?.stopAll()

        _uiState.update {
            it.copy(
                phase = CallPhase.FAILED,
                statusText = appString(R.string.call_state_call_ended),
                errorReason = reason
            )
        }
        appContext?.let { CallForegroundService.sync(it, _uiState.value) }

        failedDismissJob?.cancel()
        failedDismissJob = mainScope.launch {
            delay(3000L)
            if (_uiState.value.phase == CallPhase.FAILED) {
                resetToIdle()
            }
        }
    }

    private fun resetToIdle(telecomDisconnectCause: Int = DisconnectCause.LOCAL) {
        outgoingDialJob?.cancel()
        outgoingDialJob = null
        videoUpgradeJob?.cancel()
        videoUpgradeJob = null
        callTimerJob?.cancel()
        callTimerJob = null
        failedDismissJob?.cancel()
        failedDismissJob = null
        stopPipelines()
        telecomCoordinator?.disconnect(telecomDisconnectCause)
        audioController?.stopAll()
        _uiState.value = CallUiState(phase = CallPhase.IDLE)
        appContext?.let { CallForegroundService.sync(it, _uiState.value) }
    }

    private fun hasMicPermission(): Boolean {
        val ctx = appContext ?: return false
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun hasCameraPermission(): Boolean {
        val ctx = appContext ?: return false
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun formatTerminationReason(raw: String): String = when (raw.lowercase()) {
        "busy" -> appString(R.string.call_state_contact_is_busy)
        "rejected", "declined" -> appString(R.string.call_state_call_declined)
        "timeout", "unanswered" -> "No answer"
        "unavailable" -> appString(R.string.call_state_recipient_unavailable)
        else -> raw
    }

    private fun recordFinishedCallLog(
        cur: CallUiState,
        titleOverride: String?,
        subtitleOverride: String?
    ) {
        val ctx = appContext ?: return
        if (cur.peerJid.isBlank()) return
        if (!shouldPersistLocalCallLog(cur.peerJid, cur.isGroup)) return
        val dedupKey = cur.callId.ifBlank { "${cur.peerJid}_${System.currentTimeMillis() / 10_000L}" }
        if (loggedCallIds.size > 512) {
            loggedCallIds.clear()
        }
        if (!loggedCallIds.add(dedupKey)) return
        val tsMs = if (cur.connectedAtEpochMs > 0L) cur.connectedAtEpochMs else System.currentTimeMillis()
        WaRealtimeService.recordLocalCallLog(
            context = ctx,
            callId = cur.callId,
            peerJid = cur.peerJid,
            isFromMe = cur.direction == CallDirection.OUTGOING,
            isVideo = cur.startedAsVideo,
            isGroup = cur.isGroup,
            timestampMs = tsMs,
            durationSec = cur.durationSec,
            titleOverride = titleOverride,
            subtitleOverride = subtitleOverride,
            senderJid = cur.senderJid.ifBlank { cur.peerJid },
            senderName = cur.senderName
        )
    }
}

internal fun isCallStartAllowed(phase: CallPhase): Boolean =
    phase == CallPhase.IDLE || phase == CallPhase.FAILED

internal fun resolveIncomingCallTargetChatJid(
    chatJid: String,
    callerJid: String,
    fromJid: String,
    isGroup: Boolean
): String {
    val cleanChat = chatJid.trim()
    val cleanCaller = callerJid.trim().ifBlank { fromJid.trim() }
    if (cleanChat.endsWith("@g.us")) return cleanChat
    if (isGroup && cleanChat.isNotBlank()) return cleanChat
    return cleanChat.ifBlank { cleanCaller }
}

internal fun shouldPersistLocalCallLog(
    targetChatJid: String,
    isGroup: Boolean
): Boolean {
    val clean = targetChatJid.trim()
    if (clean.isEmpty()) return false
    return !isGroup || clean.endsWith("@g.us")
}

/**
 * True when answering failed only because the call was already over: the caller hung up,
 * or it was answered or ended on another device while Wupp was still connecting (#616).
 */
internal fun isCallEndedBeforeConnect(message: String?): Boolean {
    val m = message?.lowercase() ?: return false
    return "call ended during" in m || "no pending call offer" in m
}

/** Saved call log text is fixed English; CallLogKit translates it when shown (#407). */
internal const val CALL_LOG_BLOCKED_BY_ANTI_CALL = "Blocked by anti-call"

/** How long the phone's call system gets to switch the speaker before Wupp does it (#715). */
internal const val TELECOM_ROUTE_FALLBACK_MS = 1_200L

private val ROUTE_FALLBACK_PHASES = setOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.ACTIVE)
