package com.wa.beastclient.ui.calling

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.motion.projectGesturePosition
import com.wa.beastclient.ui.motion.settleGesture
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import com.wa.beastclient.core.calling.CALL_AUDIO_EMOJIS
import com.wa.beastclient.core.calling.CallAudioEmoji
import com.wa.beastclient.core.calling.CallAudioRoute
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.CallUiState
import com.wa.beastclient.core.calling.GroupVideoTile
import com.wa.beastclient.core.calling.groupVideoTileRows
import com.wa.beastclient.core.calling.findCallAudioEmoji
import com.wa.beastclient.core.calling.shouldShowCallAudioEmojiControls
import com.wa.beastclient.core.calling.computeSmartVideoDisplayScale
import com.wa.beastclient.core.calling.formatCallTimer
import com.wa.beastclient.core.calling.resolveEffectiveRemoteDisplayRotation
import com.wa.beastclient.core.calling.previewBufferSizeForCapture
import com.wa.beastclient.core.calling.shouldShowLocalPreviewAsPip
import com.wa.beastclient.domain.stealth.CallPipTapAction
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.ui.motion.WuppMotion

/**
 * Full-screen native Voice & Video call interface backed by `whatsapp-rust` VoIP pipelines.
 * Supports lockscreen wake-up, minimize-to-banner for voice calls, and Android PiP for video calls.
 */
class CallActivity : ComponentActivity() {

    private var inPipModeState by mutableStateOf(false)

    /** True while the phone is locked: an incoming call then shows the lock-screen layout. */
    private var keyguardLockedState by mutableStateOf(false)

    private fun refreshKeyguardState() {
        val km = getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        keyguardLockedState = km?.isKeyguardLocked == true
    }

    /**
     * "Message" on the locked ringing screen: unlock, then decline and open the chat. If the
     * unlock is cancelled, the call keeps ringing on screen (only the ringtone stops).
     */
    private fun declineAndOpenChat(chatJid: String) {
        CallStateManager.silenceIncomingRing()
        val openChat = {
            CallStateManager.declineOrEndCall()
            if (chatJid.isNotBlank()) {
                startActivity(
                    android.content.Intent(this, com.wa.beastclient.WuppActivity::class.java).apply {
                        flags = android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra("open_chat_jid", chatJid)
                    }
                )
            }
        }
        val km = getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        if (km == null || !km.isKeyguardLocked) {
            openChat()
            return
        }
        km.requestDismissKeyguard(this, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                openChat()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        refreshKeyguardState()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        answerIfAskedFromBanner(intent)
    }

    /** Answer tapped on the incoming-call banner (#646): the call screen opens and picks up. */
    private fun answerIfAskedFromBanner(intent: android.content.Intent?) {
        if (intent?.action != com.wa.beastclient.core.calling.CallForegroundService.ACTION_ANSWER_CALL) return
        intent.action = null
        if (CallStateManager.uiState.value.phase == CallPhase.INCOMING_RINGING) {
            CallStateManager.answerIncomingCall(audioOnly = false)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        refreshKeyguardState()
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        CallStateManager.init(this)
        refreshKeyguardState()
        if (savedInstanceState == null) answerIfAskedFromBanner(intent)

        setContent {
            val stealth by StealthMatrixManager.config.collectAsStateWithLifecycle()
            val callState by CallStateManager.uiState.collectAsStateWithLifecycle()
            var pendingAnswerAudioOnly by rememberSaveable(callState.callId) { mutableStateOf<Boolean?>(null) }
            var pendingUpgradeToVideo by rememberSaveable(callState.callId) { mutableStateOf(false) }
            var pendingEnableCamera by rememberSaveable(callState.callId) { mutableStateOf(false) }

            val callPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val camGranted = grants[Manifest.permission.CAMERA] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val audioOnly = pendingAnswerAudioOnly
                val wantUpgrade = pendingUpgradeToVideo
                val wantEnableCam = pendingEnableCamera
                pendingAnswerAudioOnly = null
                pendingUpgradeToVideo = false
                pendingEnableCamera = false
                when {
                    micGranted && audioOnly != null -> {
                        CallStateManager.answerIncomingCall(audioOnly = audioOnly || !camGranted)
                    }
                    camGranted && wantUpgrade -> {
                        CallStateManager.upgradeToVideo()
                    }
                    camGranted && wantEnableCam -> {
                        CallStateManager.toggleCamera()
                    }
                    micGranted || camGranted -> {
                        CallStateManager.onMediaPermissionsGranted()
                    }
                }
            }

            fun requestPermsAndAnswer(audioOnly: Boolean, needsCamera: Boolean) {
                val needed = mutableListOf<String>()
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.RECORD_AUDIO)
                }
                if (needsCamera && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(Manifest.permission.CAMERA)
                }
                if (needed.isEmpty()) {
                    CallStateManager.answerIncomingCall(audioOnly)
                } else {
                    pendingAnswerAudioOnly = audioOnly
                    pendingUpgradeToVideo = false
                    pendingEnableCamera = false
                    callPermissionLauncher.launch(needed.toTypedArray())
                }
            }

            fun requestCameraThenUpgrade() {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    CallStateManager.upgradeToVideo()
                } else {
                    pendingAnswerAudioOnly = null
                    pendingUpgradeToVideo = true
                    pendingEnableCamera = false
                    callPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }

            fun requestCameraThenEnable() {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    CallStateManager.toggleCamera()
                } else {
                    pendingAnswerAudioOnly = null
                    pendingUpgradeToVideo = false
                    pendingEnableCamera = true
                    callPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }

            LaunchedEffect(callState.phase, callState.isVideo) {
                if (callState.phase == CallPhase.IDLE) {
                    finish()
                    return@LaunchedEffect
                }
                if (callState.phase == CallPhase.DIALING ||
                    callState.phase == CallPhase.CONNECTING ||
                    callState.phase == CallPhase.ACTIVE
                ) {
                    val needed = mutableListOf<String>()
                    if (ContextCompat.checkSelfPermission(this@CallActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        needed.add(Manifest.permission.RECORD_AUDIO)
                    }
                    if (callState.isVideo && !callState.isCameraOff &&
                        ContextCompat.checkSelfPermission(this@CallActivity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                    ) {
                        needed.add(Manifest.permission.CAMERA)
                    }
                    if (needed.isNotEmpty()) {
                        pendingAnswerAudioOnly = null
                        pendingUpgradeToVideo = false
                        pendingEnableCamera = false
                        callPermissionLauncher.launch(needed.toTypedArray())
                    }
                }
            }

            BackHandler {
                when (callState.phase) {
                    CallPhase.FAILED -> CallStateManager.dismissFailedScreen()
                    CallPhase.INCOMING_RINGING -> finish()
                    else -> finish()
                }
            }

            WuppTheme(
                themeMode = stealth.themeMode,
                followSystemTheme = stealth.followSystemTheme,
                accentColor = stealth.accentColor,
                pureBlackOled = stealth.pureBlackOled,
                dynamicColors = stealth.dynamicMaterialYou,
                useSystemFont = stealth.useSystemFont,
                fontStyle = stealth.fontStyle,
                customFontPath = stealth.customFontPath,
                bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
                customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
                customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
                showSecondsInTimestamps = stealth.showSecondsInTimestamps,
                use24HourFormat = StealthMatrixManager.is24HourEnabled(this, stealth.clockFormat),
                chatFontScale = stealth.chatFontScale,
                classicUi = stealth.classicFlatLook,
                smoothMode = com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(this, stealth.smoothMode),
                iconPack = stealth.iconPack,
                tickStyle = stealth.tickStyle,
                bubbleStyle = stealth.bubbleStyle,
                assetManager = assets
            ) {
                if (callState.phase == CallPhase.INCOMING_RINGING && keyguardLockedState && !inPipModeState) {
                    LockScreenIncomingCall(
                        state = callState,
                        onAnswer = { audioOnly -> requestPermsAndAnswer(audioOnly, callState.isVideo && !audioOnly) },
                        onDecline = { CallStateManager.declineOrEndCall() },
                        onOpenOfficialWa = { CallStateManager.openOfficialWhatsAppFallback() },
                        onMessage = { declineAndOpenChat(callState.peerJid) }
                    )
                    return@WuppTheme
                }
                CallScreenContent(
                    state = callState,
                    isInPip = inPipModeState,
                    pipTapAction = stealth.callPipTapAction,
                    onTogglePipTapAction = {
                        val next = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) {
                            CallPipTapAction.FLIP_CAMERA
                        } else {
                            CallPipTapAction.SWAP_LAYOUT
                        }
                        StealthMatrixManager.updateConfig { it.copy(callPipTapAction = next) }
                    },
                    onMinimize = { finish() },
                    onAnswer = { audioOnly -> requestPermsAndAnswer(audioOnly, callState.isVideo && !audioOnly) },
                    onDeclineOrEnd = { CallStateManager.declineOrEndCall() },
                    onToggleMute = { CallStateManager.toggleMute() },
                    onToggleRecording = { CallStateManager.toggleCallRecording() },
                    onToggleCamera = {
                        when {
                            !callState.isVideo -> requestCameraThenUpgrade()
                            callState.isCameraOff -> requestCameraThenEnable()
                            else -> CallStateManager.toggleCamera()
                        }
                    },
                    onFlipCamera = { CallStateManager.flipCamera() },
                    onSelectAudioRoute = { route -> CallStateManager.setAudioRoute(route) },
                    onPlayAudioEmoji = { emojiId -> CallStateManager.playAudioEmoji(emojiId) },
                    onStopAudioEmoji = { CallStateManager.stopAudioEmoji() },
                    onOpenOfficialWa = { CallStateManager.openOfficialWhatsAppFallback() },
                    onDismissFailed = { CallStateManager.dismissFailedScreen() },
                    onAcceptVideoUpgrade = { requestCameraThenUpgrade() },
                    onDeclineVideoUpgrade = { CallStateManager.declineVideoUpgrade() },
                    onSilenceRing = { CallStateManager.silenceIncomingRing() }
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = CallStateManager.uiState.value
        if (state.phase == CallPhase.ACTIVE && state.isVideo) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(9, 16))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipModeState = isInPictureInPictureMode
    }

    /** Like the phone app: a volume key silences a ringing call without declining it (#421). */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val isVolumeKey = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_MUTE
        val state = CallStateManager.uiState.value
        if (isVolumeKey && state.phase == CallPhase.INCOMING_RINGING && !state.ringSilenced) {
            CallStateManager.silenceIncomingRing()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun CallScreenContent(
    state: CallUiState,
    isInPip: Boolean,
    pipTapAction: CallPipTapAction = CallPipTapAction.SWAP_LAYOUT,
    onTogglePipTapAction: () -> Unit = {},
    onMinimize: () -> Unit,
    onAnswer: (audioOnly: Boolean) -> Unit,
    onDeclineOrEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleRecording: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onSelectAudioRoute: (CallAudioRoute) -> Unit,
    onPlayAudioEmoji: (String) -> Unit,
    onStopAudioEmoji: () -> Unit,
    onOpenOfficialWa: () -> Unit,
    onDismissFailed: () -> Unit,
    onAcceptVideoUpgrade: () -> Unit,
    onDeclineVideoUpgrade: () -> Unit,
    onSilenceRing: () -> Unit = {}
) {
    val mono = LocalWaMonoFamily.current
    val waColors = com.wa.beastclient.ui.theme.LocalWaColors.current
    val accentGreen = waColors.brightGreen
    // A group video call shows one tile per person sending video instead of one big picture.
    val groupTiles = if (state.isGroup) state.groupVideoTiles else emptyList()
    val showGroupGrid = groupTiles.isNotEmpty()
    val showVideoFeed = state.isVideo && (
        state.phase == CallPhase.ACTIVE ||
            state.phase == CallPhase.CONNECTING ||
            state.phase == CallPhase.DIALING
        ) && (!state.isCameraOff || state.hasRemoteVideo || showGroupGrid)
    var showChrome by remember { mutableStateOf(true) }
    var showRouteMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showAudioEmojiTray by rememberSaveable(state.callId) { mutableStateOf(false) }
    val showAudioEmojiControls = shouldShowCallAudioEmojiControls(state.phase, state.peerAccepted)
    LaunchedEffect(showAudioEmojiControls) {
        if (!showAudioEmojiControls) {
            showAudioEmojiTray = false
        }
    }
    var isLayoutSwapped by rememberSaveable(state.callId) { mutableStateOf(false) }
    var manualRemoteRotationOffset by rememberSaveable(state.callId) { mutableIntStateOf(0) }
    var isRemoteVideoFitMode by rememberSaveable(state.callId) { mutableStateOf(false) }

    val canSwapViews = showVideoFeed && !state.isCameraOff && state.hasRemoteVideo && !showGroupGrid
    val effectiveSwapped = isLayoutSwapped && canSwapViews
    val showLocalAsPip = shouldShowLocalPreviewAsPip(
        hasRemoteVideo = state.hasRemoteVideo || showGroupGrid,
        effectiveSwapped = effectiveSwapped
    )

    DisposableEffect(Unit) {
        onDispose {
            CallStateManager.attachRemoteVideoSurface(null)
            CallStateManager.attachLocalVideoSurface(null)
        }
    }

    var rootSizePx by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { rootSizePx = it }
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0B1419),
                        Color(0xFF102229),
                        Color(0xFF091115)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showVideoFeed && !isInPip) {
                    showChrome = !showChrome
                }
            }
    ) {
        if (showVideoFeed) {
            val effectiveRemoteDeg = resolveEffectiveRemoteDisplayRotation(
                videoWidth = state.remoteVideoWidth,
                videoHeight = state.remoteVideoHeight,
                wireOrientationDegrees = state.remoteOrientationDegrees,
                codecRotationDegrees = state.remoteCodecRotationDegrees,
                manualOffsetDegrees = manualRemoteRotationOffset
            )
            val remoteCwDegState by rememberUpdatedState(effectiveRemoteDeg)
            val remoteWState by rememberUpdatedState(state.remoteVideoWidth)
            val remoteHState by rememberUpdatedState(state.remoteVideoHeight)
            val remoteFillCropState by rememberUpdatedState(if (effectiveSwapped) true else !isRemoteVideoFitMode)
            val remoteMaxCropState by rememberUpdatedState(if (effectiveSwapped) 0.99f else 0.28f)
            val localWState by rememberUpdatedState(state.localVideoWidth)
            val localHState by rememberUpdatedState(state.localVideoHeight)
            val localMaxCropState by rememberUpdatedState(if (showLocalAsPip) 0.99f else 0.35f)

            val density = LocalDensity.current
            val pipWidthDp = 108.dp
            val pipHeightDp = 162.dp
            val pipWidthPx = with(density) { pipWidthDp.toPx() }
            val pipHeightPx = with(density) { pipHeightDp.toPx() }
            val marginSidePx = with(density) { 16.dp.toPx() }
            val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val marginTopPx = statusTopPx + with(density) { (if (showChrome) 74.dp else 16.dp).toPx() }
            val marginBottomPx = navBottomPx + with(density) { (if (showChrome) 118.dp else 20.dp).toPx() }

            var pipCorner by rememberSaveable(state.callId) { mutableStateOf(CallPipCorner.TOP_END) }
            var isDraggingPip by remember { mutableStateOf(false) }
            var hasInitializedPipPos by remember(state.callId) { mutableStateOf(false) }
            val pipOffsetX = remember(state.callId) { Animatable(0f) }
            val pipOffsetY = remember(state.callId) { Animatable(0f) }
            val pipScope = rememberCoroutineScope()
            val pipDragScale by animateFloatAsState(
                targetValue = if (isDraggingPip) 1.04f else 1f,
                animationSpec = WuppMotion.springGesture(),
                label = "pip_drag_scale"
            )

            val latestRootSize by rememberUpdatedState(rootSizePx)
            val latestMarginTopPx by rememberUpdatedState(marginTopPx)
            val latestMarginBottomPx by rememberUpdatedState(marginBottomPx)
            val latestPipWidthPx by rememberUpdatedState(pipWidthPx)
            val latestPipHeightPx by rememberUpdatedState(pipHeightPx)
            val latestMarginSidePx by rememberUpdatedState(marginSidePx)

            val pipContext = LocalContext.current
            val pipAppearance by HomeAppearanceManager.config.collectAsState()
            val pipReducedMotion = remember(pipAppearance.reducedMotion, pipContext) {
                HomeAppearanceManager.isReducedMotionEffective(pipContext, pipAppearance)
            }

            LaunchedEffect(rootSizePx, pipCorner, marginTopPx, marginBottomPx) {
                if (rootSizePx.width <= 0 || rootSizePx.height <= 0 || isDraggingPip) return@LaunchedEffect
                val (targetX, targetY) = resolvePipCornerOffsetPx(
                    corner = pipCorner,
                    containerWidthPx = rootSizePx.width.toFloat(),
                    containerHeightPx = rootSizePx.height.toFloat(),
                    cardWidthPx = pipWidthPx,
                    cardHeightPx = pipHeightPx,
                    marginStartPx = marginSidePx,
                    marginEndPx = marginSidePx,
                    marginTopPx = marginTopPx,
                    marginBottomPx = marginBottomPx
                )
                if (!hasInitializedPipPos) {
                    pipOffsetX.snapTo(targetX)
                    pipOffsetY.snapTo(targetY)
                    hasInitializedPipPos = true
                } else {
                    launch { pipOffsetX.settleGesture(targetX, 0f, pipReducedMotion) }
                    launch { pipOffsetY.settleGesture(targetY, 0f, pipReducedMotion) }
                }
            }

            val snapPipToNearestCorner: (Float, Float) -> Unit = { velocityX, velocityY ->
                isDraggingPip = false
                val container = latestRootSize
                if (container.width > 0 && container.height > 0) {
                    val projectedX = projectGesturePosition(pipOffsetX.value, velocityX)
                    val projectedY = projectGesturePosition(pipOffsetY.value, velocityY)
                    val nextCorner = resolveNearestPipCorner(
                        currentX = projectedX,
                        currentY = projectedY,
                        containerWidthPx = container.width.toFloat(),
                        containerHeightPx = container.height.toFloat(),
                        cardWidthPx = latestPipWidthPx,
                        cardHeightPx = latestPipHeightPx,
                        marginStartPx = latestMarginSidePx,
                        marginEndPx = latestMarginSidePx,
                        marginTopPx = latestMarginTopPx,
                        marginBottomPx = latestMarginBottomPx
                    )
                    pipCorner = nextCorner
                    val (targetX, targetY) = resolvePipCornerOffsetPx(
                        corner = nextCorner,
                        containerWidthPx = container.width.toFloat(),
                        containerHeightPx = container.height.toFloat(),
                        cardWidthPx = latestPipWidthPx,
                        cardHeightPx = latestPipHeightPx,
                        marginStartPx = latestMarginSidePx,
                        marginEndPx = latestMarginSidePx,
                        marginTopPx = latestMarginTopPx,
                        marginBottomPx = latestMarginBottomPx
                    )
                    pipScope.launch {
                        launch { pipOffsetX.settleGesture(targetX, velocityX, pipReducedMotion) }
                        launch { pipOffsetY.settleGesture(targetY, velocityY, pipReducedMotion) }
                    }
                }
            }

            val pipPositionModifier = if (hasInitializedPipPos && rootSizePx.width > 0 && rootSizePx.height > 0) {
                Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        translationX = pipOffsetX.value
                        translationY = pipOffsetY.value
                    }
            } else {
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 74.dp, end = 16.dp)
            }

            val pipCardModifier = pipPositionModifier
                .size(width = pipWidthDp, height = pipHeightDp)
                .scale(pipDragScale)
                .clip(RoundedCornerShape(WuppRadius.XLarge))
                .background(Color(0xFF101C22))
                .border(
                    width = if (isDraggingPip) 2.dp else 1.5.dp,
                    color = Color.White.copy(alpha = if (isDraggingPip) 0.52f else 0.28f),
                    shape = RoundedCornerShape(WuppRadius.XLarge)
                )
                .pointerInput(state.callId, pipReducedMotion) {
                    val velocityTracker = VelocityTracker()
                    var dragX = 0f
                    var dragY = 0f
                    detectDragGestures(
                        onDragStart = {
                            isDraggingPip = true
                            dragX = pipOffsetX.value
                            dragY = pipOffsetY.value
                            velocityTracker.resetTracking()
                            pipScope.launch {
                                pipOffsetX.stop()
                                pipOffsetY.stop()
                            }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            snapPipToNearestCorner(velocity.x, velocity.y)
                        },
                        onDragCancel = {
                            snapPipToNearestCorner(0f, 0f)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val container = latestRootSize
                            if (container.width > 0 && container.height > 0) {
                                val (clampedX, clampedY) = clampPipOffsetPx(
                                    x = dragX + dragAmount.x,
                                    y = dragY + dragAmount.y,
                                    containerWidthPx = container.width.toFloat(),
                                    containerHeightPx = container.height.toFloat(),
                                    cardWidthPx = latestPipWidthPx,
                                    cardHeightPx = latestPipHeightPx,
                                    marginStartPx = latestMarginSidePx,
                                    marginEndPx = latestMarginSidePx,
                                    marginTopPx = latestMarginTopPx,
                                    marginBottomPx = latestMarginBottomPx
                                )
                                dragX = clampedX
                                dragY = clampedY
                                pipScope.launch {
                                    pipOffsetX.snapTo(clampedX)
                                    pipOffsetY.snapTo(clampedY)
                                }
                            }
                        }
                    )
                }
                .zIndex(if (isDraggingPip) 4f else 2f)

            // #234: in the system picture-in-picture window, the small tile becomes a fixed inset
            // in the corner (no dragging or tapping there) instead of being hidden.
            val pipWindowInsetModifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .fillMaxWidth(0.32f)
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(WuppRadius.Small))
                .background(Color(0xFF101C22))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.Small))
                .zIndex(2f)

            val handlePipTap = {
                if (pipTapAction == CallPipTapAction.SWAP_LAYOUT && canSwapViews) {
                    isLayoutSwapped = !isLayoutSwapped
                } else {
                    onFlipCamera()
                }
            }

            // Group video call: everyone sending video gets their own tile.
            if (showGroupGrid) {
                GroupVideoGrid(
                    tiles = groupTiles,
                    compact = isInPip,
                    modifier = Modifier.fillMaxSize().zIndex(0f)
                )
            }

            // Remote video feed (either Full-Screen main view or Mini PiP when swapped)
            if (state.hasRemoteVideo && !showGroupGrid) {
                Box(
                    modifier = when {
                        !effectiveSwapped -> Modifier.fillMaxSize().zIndex(0f)
                        isInPip -> pipWindowInsetModifier
                        else -> pipCardModifier.clickable(onClick = handlePipTap)
                    }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                isOpaque = false
                                var boundSurface: Surface? = null
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        applyVideoTextureTransform(
                                            textureView = this@apply,
                                            viewWidth = w,
                                            viewHeight = h,
                                            videoWidth = remoteWState,
                                            videoHeight = remoteHState,
                                            cwRotationDeg = remoteCwDegState,
                                            fillCrop = remoteFillCropState,
                                            maxCropFraction = remoteMaxCropState
                                        )
                                        val s = Surface(st)
                                        boundSurface = s
                                        CallStateManager.attachRemoteVideoSurface(s)
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                        applyVideoTextureTransform(
                                            textureView = this@apply,
                                            viewWidth = w,
                                            viewHeight = h,
                                            videoWidth = remoteWState,
                                            videoHeight = remoteHState,
                                            cwRotationDeg = remoteCwDegState,
                                            fillCrop = remoteFillCropState,
                                            maxCropFraction = remoteMaxCropState
                                        )
                                    }
                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        val staleSurface = boundSurface
                                        boundSurface = null
                                        CallStateManager.attachRemoteVideoSurface(null) {
                                            runCatching { staleSurface?.release() }
                                            runCatching { st.release() }
                                        }
                                        return false
                                    }
                                }
                            }
                        },
                        update = { tv ->
                            val curW = state.remoteVideoWidth
                            val curH = state.remoteVideoHeight
                            val curDeg = effectiveRemoteDeg
                            val curFill = if (effectiveSwapped) true else !isRemoteVideoFitMode
                            val curMaxCrop = if (effectiveSwapped) 0.99f else 0.28f
                            if (tv.width > 0 && tv.height > 0) {
                                applyVideoTextureTransform(
                                    textureView = tv,
                                    viewWidth = tv.width,
                                    viewHeight = tv.height,
                                    videoWidth = curW,
                                    videoHeight = curH,
                                    cwRotationDeg = curDeg,
                                    fillCrop = curFill,
                                    maxCropFraction = curMaxCrop
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (effectiveSwapped && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x73000000))
                                .padding(vertical = 3.dp, horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.peerName.ifBlank { appString(R.string.call_peer) },
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Local camera feed (Full-Screen while dialing / peer camera off / swapped, or Mini PiP)
            if (!state.isCameraOff) {
                Box(
                    modifier = when {
                        !showLocalAsPip -> Modifier.fillMaxSize().zIndex(0f)
                        isInPip -> pipWindowInsetModifier
                        else -> pipCardModifier.clickable(onClick = handlePipTap)
                    }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                var boundSurface: Surface? = null
                                var boundSizer: ((Int, Int) -> Unit)? = null
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        val captured = CallStateManager.lastCaptureBuffer
                                        val bufW = captured?.first ?: localHState.coerceAtLeast(1)
                                        val bufH = captured?.second ?: localWState.coerceAtLeast(1)
                                        st.setDefaultBufferSize(bufW, bufH)
                                        tag = bufW to bufH
                                        applyLocalPreviewTransform(
                                            view = this@apply,
                                            width = w,
                                            height = h,
                                            localPortraitW = localWState,
                                            localPortraitH = localHState,
                                            maxCropFraction = localMaxCropState
                                        )
                                        val s = Surface(st)
                                        boundSurface = s
                                        val sizer: (Int, Int) -> Unit = { camW, camH ->
                                            val (bw, bh) = previewBufferSizeForCapture(camW, camH)
                                            this@apply.post {
                                                if (this@apply.isAvailable && this@apply.surfaceTexture === st) {
                                                    runCatching { st.setDefaultBufferSize(bw, bh) }
                                                    this@apply.tag = bw to bh
                                                }
                                            }
                                        }
                                        boundSizer = sizer
                                        CallStateManager.localPreviewBufferSizer = sizer
                                        CallStateManager.attachLocalVideoSurface(s)
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                        applyLocalPreviewTransform(
                                            view = this@apply,
                                            width = w,
                                            height = h,
                                            localPortraitW = localWState,
                                            localPortraitH = localHState,
                                            maxCropFraction = localMaxCropState
                                        )
                                    }
                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        val staleSurface = boundSurface
                                        boundSurface = null
                                        // Compare-and-clear: a newer view may already own the sizer.
                                        if (CallStateManager.localPreviewBufferSizer === boundSizer) {
                                            CallStateManager.localPreviewBufferSizer = null
                                        }
                                        boundSizer = null
                                        CallStateManager.attachLocalVideoSurface(null) {
                                            runCatching { staleSurface?.release() }
                                            runCatching { st.release() }
                                        }
                                        return false
                                    }
                                }
                            }
                        },
                        update = { tv ->
                            val curLW = state.localVideoWidth
                            val curLH = state.localVideoHeight
                            val targetBuf = CallStateManager.lastCaptureBuffer
                                ?: (curLH.coerceAtLeast(1) to curLW.coerceAtLeast(1))
                            if (tv.tag != targetBuf) {
                                tv.surfaceTexture?.setDefaultBufferSize(targetBuf.first, targetBuf.second)
                                tv.tag = targetBuf
                            }
                            if (tv.width > 0 && tv.height > 0) {
                                applyLocalPreviewTransform(
                                    view = tv,
                                    width = tv.width,
                                    height = tv.height,
                                    localPortraitW = curLW,
                                    localPortraitH = curLH,
                                    maxCropFraction = if (showLocalAsPip) 0.99f else 0.35f
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (showLocalAsPip && state.isMuted && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xB3000000)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MicOff,
                                contentDescription = appString(R.string.per_chat_quick_controls_muted),
                                tint = Color(0xFFFF8A80),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    if (showLocalAsPip && !isInPip) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x73000000))
                                .padding(vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.ui_call_you),
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        } else {
            VoiceCallBackdropContent(state = state, isInPip = isInPip, accentColor = accentGreen)
        }

        if (showVideoFeed && !isInPip) {
            // Subtle top and bottom edge scrims keep header text and dock legible over bright video.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(148.dp)
                    .zIndex(1f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xA6000000), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(180.dp)
                    .zIndex(1f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xB8000000))
                        )
                    )
            )
        }

        if (!isInPip) {
            AnimatedVisibility(
                visible = !showVideoFeed || showChrome || showMoreMenu || showRouteMenu,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize().zIndex(3f)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top header bar: minimize button left, centered title & timer, flip/REC right
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(0x99142026))
                                .border(1.dp, Color(0x26FFFFFF), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = appString(R.string.call_minimize),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 56.dp)
                        ) {
                            if (showVideoFeed) {
                                Text(
                                    text = state.peerName.ifBlank { appString(R.string.call_call) },
                                    color = Color.White,
                                    fontSize = WuppTextSize.Title,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = state.statusText.ifBlank { appString(R.string.call_connecting) },
                                    color = if (state.phase == CallPhase.ACTIVE) accentGreen else Color(0xFFE0E7EB),
                                    fontSize = WuppTextSize.BodySmall,
                                    fontFamily = mono,
                                    fontWeight = FontWeight.Medium
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(WuppRadius.Large))
                                        .background(Color(0x66142026))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = Color(0xCCDAE5EA),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (state.isVideo) appString(R.string.call_end_to_end_encrypted_video) else appString(R.string.call_end_to_end_encrypted),
                                        color = Color(0xCCDAE5EA),
                                        fontSize = WuppTextSize.Label
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            if (state.isRecording) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(WuppRadius.Large))
                                        .background(Color(0xD9E53935))
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FiberManualRecord,
                                        contentDescription = appString(R.string.call_recording),
                                        tint = Color.White,
                                        modifier = Modifier.size(9.dp)
                                    )
                                    Text(
                                        text = formatCallTimer(state.recordingDurationSec),
                                        color = Color.White,
                                        fontSize = WuppTextSize.Caption,
                                        fontFamily = mono,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (state.isVideo && !state.isCameraOff) {
                                IconButton(
                                    onClick = onFlipCamera,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x99142026))
                                        .border(1.dp, Color(0x26FFFFFF), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cameraswitch,
                                        contentDescription = appString(R.string.call_flip_camera),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom controls
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.pendingVideoUpgrade && state.phase == CallPhase.ACTIVE) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WuppRadius.XLarge))
                                    .background(Color(0xEB152026))
                                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(WuppRadius.XLarge))
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.ui_call_peer_requested_video),
                                    color = Color.White,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onDeclineVideoUpgrade) {
                                        Text(stringResource(R.string.ui_call_voice), color = Color.White, fontSize = WuppTextSize.Label)
                                    }
                                    Button(
                                        onClick = onAcceptVideoUpgrade,
                                        colors = ButtonDefaults.buttonColors(containerColor = accentGreen)
                                    ) {
                                        Text(stringResource(R.string.ui_call_switch), color = Color(0xFF0A1418), fontSize = WuppTextSize.Label)
                                    }
                                }
                            }
                        }
                        when (state.phase) {
                            CallPhase.FAILED -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                        .background(Color(0xE0152026))
                                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(WuppRadius.XXLarge))
                                        .padding(20.dp)
                                ) {
                                    Text(
                                        text = state.errorReason ?: appString(R.string.call_couldn_t_connect_call),
                                        color = Color(0xFFFF8A80),
                                        fontSize = WuppTextSize.Body,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        OutlinedButton(onClick = onDismissFailed) {
                                            Text(stringResource(R.string.common_close), color = Color.White)
                                        }
                                        Button(
                                            onClick = onOpenOfficialWa,
                                            colors = ButtonDefaults.buttonColors(containerColor = accentGreen)
                                        ) {
                                            Text(stringResource(R.string.ui_call_open_in_official_app), color = Color(0xFF0A1418))
                                        }
                                    }
                                }
                            }

                            CallPhase.INCOMING_RINGING -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(40.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(40.dp))
                                            .background(Color(0xE0141F25))
                                            .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(40.dp))
                                            .padding(horizontal = 30.dp, vertical = 16.dp)
                                    ) {
                                        CallRoundAction(
                                            icon = Icons.Rounded.CallEnd,
                                            label = appString(R.string.call_decline),
                                            containerColor = WuppFixedColors.Danger,
                                            contentColor = Color.White,
                                            onClick = onDeclineOrEnd
                                        )
                                        if (state.canAnswerInApp) {
                                            CallRoundAction(
                                                icon = if (state.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                                label = appString(R.string.call_answer),
                                                containerColor = accentGreen,
                                                contentColor = Color(0xFF091418),
                                                onClick = { onAnswer(false) }
                                            )
                                        } else {
                                            CallRoundAction(
                                                icon = Icons.Rounded.Call,
                                                label = appString(R.string.call_official),
                                                containerColor = accentGreen,
                                                contentColor = Color(0xFF091418),
                                                onClick = onOpenOfficialWa
                                            )
                                        }
                                    }
                                    if (state.canAnswerInApp && state.isVideo) {
                                        OutlinedButton(onClick = { onAnswer(true) }) {
                                            Text(stringResource(R.string.ui_call_answer_audio_only), color = Color.White, fontSize = WuppTextSize.BodySmall)
                                        }
                                    }
                                    // Stop the ringtone without declining (#421). The call keeps ringing on screen.
                                    if (state.ringSilenced) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.VolumeOff, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                                            Text(stringResource(R.string.call_ring_silenced), color = Color.White.copy(alpha = 0.7f), fontSize = WuppTextSize.BodySmall)
                                        }
                                    } else {
                                        OutlinedButton(onClick = onSilenceRing) {
                                            Icon(Icons.AutoMirrored.Rounded.VolumeOff, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.call_silence_ring), color = Color.White, fontSize = WuppTextSize.BodySmall)
                                        }
                                    }
                                }
                            }

                            else -> {
                                val haptics = LocalHapticFeedback.current
                                val activePlayingEmoji = remember(state.activeAudioEmojiId) {
                                    state.activeAudioEmojiId?.let { findCallAudioEmoji(it) }
                                }
                                AnimatedVisibility(
                                    visible = showAudioEmojiControls && activePlayingEmoji != null && !showAudioEmojiTray,
                                    enter = fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS)),
                                    exit = fadeOut(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_SHORT_MS)))
                                ) {
                                    activePlayingEmoji?.let { playing ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(100))
                                                .background(Color(0xE816232A))
                                                .border(1.dp, accentGreen.copy(alpha = 0.55f), RoundedCornerShape(100))
                                                .clickable { onStopAudioEmoji() }
                                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.GraphicEq,
                                                contentDescription = null,
                                                tint = accentGreen,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = appString(R.string.call_tap_to_stop, playing.emoji),
                                                color = Color.White,
                                                fontSize = WuppTextSize.Label,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                AnimatedVisibility(
                                    visible = showAudioEmojiControls && showAudioEmojiTray,
                                    enter = fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_MS)),
                                    exit = fadeOut(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_MS)))
                                ) {
                                    CallAudioEmojiTray(
                                        emojis = CALL_AUDIO_EMOJIS,
                                        activeEmojiId = state.activeAudioEmojiId,
                                        accentGreen = accentGreen,
                                        onTapEmoji = { emoji ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onPlayAudioEmoji(emoji.id)
                                        },
                                        onClose = { showAudioEmojiTray = false }
                                    )
                                }

                                val controlSize = if (showAudioEmojiControls) 46.dp else 50.dp
                                val controlSpacing = if (showAudioEmojiControls) 8.dp else 12.dp
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(controlSpacing, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(36.dp))
                                        .background(Color(0xE0141F25))
                                        .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(36.dp))
                                        .padding(horizontal = if (showAudioEmojiControls) 12.dp else 14.dp, vertical = 10.dp)
                                ) {
                                    // More options (Call Recording & Audio Devices)
                                    Box {
                                        CallCircleControl(
                                            icon = Icons.Rounded.MoreHoriz,
                                            contentDescription = appString(R.string.call_more_call_options),
                                            active = state.isRecording,
                                            activeContainer = WuppFixedColors.Danger,
                                            activeContent = Color.White,
                                            size = controlSize,
                                            onClick = { showMoreMenu = true }
                                        )
                                        DropdownMenu(
                                            expanded = showMoreMenu,
                                            onDismissRequest = { showMoreMenu = false }
                                        ) {
                                            if (state.phase == CallPhase.ACTIVE) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(if (state.isRecording) appString(R.string.call_stop_recording) else appString(R.string.call_record_call))
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = if (state.isRecording) Icons.Rounded.StopCircle else Icons.Rounded.FiberManualRecord,
                                                            contentDescription = null,
                                                            tint = if (state.isRecording) WuppFixedColors.Danger else waColors.textPrimary
                                                        )
                                                    },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        onToggleRecording()
                                                    }
                                                )
                                            }
                                            if (canSwapViews) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.ui_call_swap_main_mini_view)) },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.PictureInPictureAlt,
                                                            contentDescription = null
                                                        )
                                                    },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        isLayoutSwapped = !isLayoutSwapped
                                                    }
                                                )
                                            }
                                            if (showVideoFeed && state.hasRemoteVideo) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (isRemoteVideoFitMode)
                                                                appString(R.string.call_video_framing_fit_full_frame)
                                                            else
                                                                appString(R.string.call_video_framing_smart_fill)
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.FitScreen,
                                                            contentDescription = null
                                                        )
                                                    },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        isRemoteVideoFitMode = !isRemoteVideoFitMode
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.ui_call_rotate_peer_video_90)) },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.RotateRight,
                                                            contentDescription = null
                                                        )
                                                    },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        manualRemoteRotationOffset = (manualRemoteRotationOffset + 90) % 360
                                                    }
                                                )
                                            }
                                            if (showVideoFeed) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (pipTapAction == CallPipTapAction.SWAP_LAYOUT)
                                                                appString(R.string.call_mini_view_tap_swap)
                                                            else
                                                                appString(R.string.call_mini_view_tap_flip_camera)
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Cameraswitch,
                                                            contentDescription = null
                                                        )
                                                    },
                                                    onClick = {
                                                        showMoreMenu = false
                                                        onTogglePipTapAction()
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.ui_call_minimize_call)) },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CloseFullscreen,
                                                        contentDescription = null
                                                    )
                                                },
                                                onClick = {
                                                    showMoreMenu = false
                                                    onMinimize()
                                                }
                                            )
                                        }
                                    }

                                    // Audio Route (Speaker / Bluetooth / Earpiece)
                                    Box {
                                        CallCircleControl(
                                            icon = routeIcon(state.audioRoute),
                                            contentDescription = state.audioRoute.label,
                                            active = state.audioRoute != CallAudioRoute.EARPIECE,
                                            size = controlSize,
                                            onClick = {
                                                if (state.availableRoutes.size <= 2) {
                                                    state.availableRoutes.firstOrNull { it != state.audioRoute }
                                                        ?.let(onSelectAudioRoute)
                                                } else {
                                                    showRouteMenu = true
                                                }
                                            }
                                        )
                                        DropdownMenu(
                                            expanded = showRouteMenu,
                                            onDismissRequest = { showRouteMenu = false }
                                        ) {
                                            state.availableRoutes.forEach { route ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = if (route == state.audioRoute) "${route.label} ✓" else route.label
                                                        )
                                                    },
                                                    onClick = {
                                                        showRouteMenu = false
                                                        onSelectAudioRoute(route)
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    // Audio Emoji Soundboard (only shown after both sides answer)
                                    if (showAudioEmojiControls) {
                                        CallCircleControl(
                                            icon = if (state.activeAudioEmojiId != null) Icons.Rounded.GraphicEq else Icons.Rounded.EmojiEmotions,
                                            contentDescription = appString(R.string.call_audio_emojis),
                                            active = showAudioEmojiTray || state.activeAudioEmojiId != null,
                                            activeContainer = if (state.activeAudioEmojiId != null) accentGreen else Color.White,
                                            activeContent = Color(0xFF0A1418),
                                            size = controlSize,
                                            onClick = { showAudioEmojiTray = !showAudioEmojiTray }
                                        )
                                    }

                                    // Camera Toggle
                                    CallCircleControl(
                                        icon = if (state.isVideo && !state.isCameraOff) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                        contentDescription = if (!state.isVideo || state.isCameraOff) appString(R.string.call_turn_camera_on) else appString(R.string.call_turn_camera_off),
                                        active = state.isVideo && !state.isCameraOff,
                                        size = controlSize,
                                        onClick = onToggleCamera
                                    )

                                    // Microphone Mute
                                    CallCircleControl(
                                        icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                        contentDescription = if (state.isMuted) appString(R.string.call_unmute) else appString(R.string.per_chat_quick_controls_mute),
                                        active = state.isMuted,
                                        activeContent = Color(0xFFD32F2F),
                                        size = controlSize,
                                        onClick = onToggleMute
                                    )

                                    // End Call
                                    CallCircleControl(
                                        icon = Icons.Rounded.CallEnd,
                                        contentDescription = appString(R.string.call_end_call),
                                        active = true,
                                        activeContainer = WuppFixedColors.Danger,
                                        activeContent = Color.White,
                                        size = controlSize,
                                        onClick = onDeclineOrEnd
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceCallBackdropContent(
    state: CallUiState,
    isInPip: Boolean,
    accentColor: Color
) {
    val mono = LocalWaMonoFamily.current
    val pulseTransition = rememberInfiniteTransition(label = "callAura")
    val auraScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = WuppMotion.PULSE_LOOP_MS),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auraScale"
    )
    val shouldPulse = state.phase == CallPhase.DIALING ||
        state.phase == CallPhase.INCOMING_RINGING ||
        state.phase == CallPhase.CONNECTING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (shouldPulse && !isInPip) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .scale(auraScale)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.20f))
                )
            }
            ContactAvatar(
                jid = state.peerJid.ifBlank { "call" },
                avatarPath = state.peerAvatarPath,
                isGroup = state.isGroup,
                size = if (isInPip) 68.dp else 120.dp
            )
        }
        if (!isInPip) {
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = state.peerName.ifBlank { appString(R.string.call_incoming_call) },
                color = Color.White,
                fontSize = WuppTextSize.Display,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (state.isGroup && state.senderName.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = appString(R.string.call_started_by, state.senderName),
                    color = Color(0xCCD0D6DA),
                    fontSize = WuppTextSize.Body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (state.peerPhoneDigits.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "+${state.peerPhoneDigits}",
                    color = Color(0xB3D0D6DA),
                    fontSize = WuppTextSize.Body,
                    fontFamily = mono
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = state.statusText.ifBlank { appString(R.string.call_calling) },
                color = if (state.phase == CallPhase.ACTIVE) accentColor else Color(0xFFD0D6DA),
                fontSize = WuppTextSize.Title,
                fontWeight = FontWeight.Medium,
                fontFamily = if (state.phase == CallPhase.ACTIVE) mono else null
            )
        }
    }
}

@Composable
private fun CallRoundAction(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(containerColor)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = WuppTextSize.BodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CallAudioEmojiTray(
    emojis: List<CallAudioEmoji>,
    activeEmojiId: String?,
    accentGreen: Color,
    onTapEmoji: (CallAudioEmoji) -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(32.dp))
            .background(Color(0xEB142026))
            .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(32.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        emojis.forEach { item ->
            val isPlaying = item.id == activeEmojiId
            val tileScale by animateFloatAsState(
                targetValue = if (isPlaying) 1.08f else 1f,
                animationSpec = WuppMotion.springPop(),
                label = "emoji_tile_scale_${item.id}"
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .scale(tileScale)
                    .clip(CircleShape)
                    .background(
                        if (isPlaying) accentGreen.copy(alpha = 0.28f)
                        else Color(0x1CFFFFFF)
                    )
                    .border(
                        width = if (isPlaying) 1.5.dp else 1.dp,
                        color = if (isPlaying) accentGreen else Color(0x20FFFFFF),
                        shape = CircleShape
                    )
                    .clickable { onTapEmoji(item) }
            ) {
                Text(
                    text = item.emoji,
                    fontSize = WuppTextSize.Headline
                )
            }
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0x14FFFFFF))
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = appString(R.string.call_close_audio_emojis),
                tint = Color(0xCCFFFFFF),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun CallCircleControl(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    activeContainer: Color = Color.White,
    activeContent: Color = Color(0xFF0A1418),
    size: Dp = 50.dp,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) activeContainer else Color(0x2BFFFFFF))
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) activeContent else Color.White,
            modifier = Modifier.size(if (size < 48.dp) 21.dp else 23.dp)
        )
    }
}

/**
 * A group video call's tiles: up to two per row, filling the screen. Each tile keeps its place in
 * one layout, keyed by person, so a tile's video isn't restarted when someone else joins or leaves.
 */
@Composable
private fun GroupVideoGrid(
    tiles: List<GroupVideoTile>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val gap = if (compact) 2.dp else 4.dp
    Layout(
        content = {
            tiles.forEach { tile ->
                key(tile.senderJid) {
                    GroupVideoTileView(tile = tile, compact = compact)
                }
            }
        },
        modifier = modifier
            .then(if (compact) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars))
            .padding(gap)
    ) { measurables, constraints ->
        val rows = groupVideoTileRows(measurables.size)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (rows.isEmpty() || width == Constraints.Infinity || height == Constraints.Infinity) {
            return@Layout layout(0, 0) {}
        }
        val gapPx = gap.roundToPx()
        val rowHeight = ((height - gapPx * (rows.size - 1)) / rows.size).coerceAtLeast(0)
        val placed = ArrayList<Triple<Placeable, Int, Int>>(measurables.size)
        var index = 0
        rows.forEachIndexed { rowIndex, perRow ->
            val tileWidth = ((width - gapPx * (perRow - 1)) / perRow).coerceAtLeast(0)
            val y = rowIndex * (rowHeight + gapPx)
            repeat(perRow) { column ->
                val placeable = measurables[index++].measure(Constraints.fixed(tileWidth, rowHeight))
                placed += Triple(placeable, column * (tileWidth + gapPx), y)
            }
        }
        layout(width, height) {
            placed.forEach { (placeable, x, y) -> placeable.placeRelative(x, y) }
        }
    }
}

/** One person's video in a group call, with their name. Their picture shows until video starts. */
@Composable
private fun GroupVideoTileView(tile: GroupVideoTile, compact: Boolean) {
    val senderJid = tile.senderJid
    val rotation = resolveEffectiveRemoteDisplayRotation(
        videoWidth = tile.videoWidth,
        videoHeight = tile.videoHeight,
        wireOrientationDegrees = tile.orientationDegrees,
        codecRotationDegrees = tile.codecRotationDegrees
    )
    val widthState by rememberUpdatedState(tile.videoWidth)
    val heightState by rememberUpdatedState(tile.videoHeight)
    val rotationState by rememberUpdatedState(rotation)
    val name = tile.name.ifBlank { stringResource(R.string.call_group_participant) }
    val tileShape = RoundedCornerShape(if (compact) WuppRadius.Small else WuppRadius.Large)
    Box(
        modifier = Modifier
            .clip(tileShape)
            .background(Color(0xFF1A2A31))
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    var boundSurface: Surface? = null
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            applyVideoTextureTransform(
                                textureView = this@apply,
                                viewWidth = w,
                                viewHeight = h,
                                videoWidth = widthState,
                                videoHeight = heightState,
                                cwRotationDeg = rotationState,
                                fillCrop = true,
                                maxCropFraction = 0.99f
                            )
                            val s = Surface(st)
                            boundSurface = s
                            CallStateManager.attachGroupTileSurface(senderJid, s)
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            applyVideoTextureTransform(
                                textureView = this@apply,
                                viewWidth = w,
                                viewHeight = h,
                                videoWidth = widthState,
                                videoHeight = heightState,
                                cwRotationDeg = rotationState,
                                fillCrop = true,
                                maxCropFraction = 0.99f
                            )
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            val staleSurface = boundSurface ?: return true
                            boundSurface = null
                            // Freed only once no decoder draws into it any more.
                            CallStateManager.detachGroupTileSurface(senderJid, staleSurface) {
                                runCatching { staleSurface.release() }
                                runCatching { st.release() }
                            }
                            return false
                        }
                    }
                }
            },
            update = { tv ->
                if (tv.width > 0 && tv.height > 0) {
                    applyVideoTextureTransform(
                        textureView = tv,
                        viewWidth = tv.width,
                        viewHeight = tv.height,
                        videoWidth = tile.videoWidth,
                        videoHeight = tile.videoHeight,
                        cwRotationDeg = rotation,
                        fillCrop = true,
                        maxCropFraction = 0.99f
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        AnimatedVisibility(
            visible = !tile.hasFrame,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A2A31)),
                contentAlignment = Alignment.Center
            ) {
                // Only a picture the phone already has: no profile photo is fetched for this.
                ContactAvatar(
                    jid = senderJid,
                    avatarPath = tile.avatarPath,
                    isGroup = false,
                    size = if (compact) 28.dp else 64.dp,
                    initialChar = name.firstOrNull()?.uppercase(),
                    hideAvatar = tile.avatarPath == null
                )
            }
        }
        if (!compact) {
            Text(
                text = name,
                color = Color.White,
                fontSize = WuppTextSize.Caption,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color(0x73000000), RoundedCornerShape(WuppRadius.Small))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

private fun applyLocalPreviewTransform(
    view: TextureView,
    width: Int,
    height: Int,
    localPortraitW: Int = 480,
    localPortraitH: Int = 640,
    maxCropFraction: Float = 0.35f
) {
    // Camera2 supplies the sensor transform to TextureView. Compensate for screen rotation.
    val degrees = when (view.display?.rotation) {
        Surface.ROTATION_90 -> 270
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 90
        else -> 0
    }
    applyVideoTextureTransform(
        textureView = view,
        viewWidth = width,
        viewHeight = height,
        videoWidth = localPortraitW.coerceAtLeast(1),
        videoHeight = localPortraitH.coerceAtLeast(1),
        cwRotationDeg = degrees,
        fillCrop = true,
        maxCropFraction = maxCropFraction
    )
}

private fun applyVideoTextureTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    cwRotationDeg: Int,
    fillCrop: Boolean,
    maxCropFraction: Float = 0.28f
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val vw = viewWidth.toFloat()
    val vh = viewHeight.toFloat()
    val cx = vw / 2f
    val cy = vh / 2f
    val rot = ((cwRotationDeg % 360) + 360) % 360
    val rotatedW = if (rot == 90 || rot == 270) videoHeight.toFloat() else videoWidth.toFloat()
    val rotatedH = if (rot == 90 || rot == 270) videoWidth.toFloat() else videoHeight.toFloat()

    val matrix = Matrix()
    // Undo TextureView's default full-bounds stretch back to true decoded pixel dimensions
    matrix.setScale(videoWidth.toFloat() / vw, videoHeight.toFloat() / vh, cx, cy)
    if (rot != 0) {
        matrix.postRotate(rot.toFloat(), cx, cy)
    }
    val uniformScale = computeSmartVideoDisplayScale(
        viewWidth = vw,
        viewHeight = vh,
        rotatedVideoWidth = rotatedW,
        rotatedVideoHeight = rotatedH,
        fillCrop = fillCrop,
        maxCropFraction = maxCropFraction
    )
    matrix.postScale(uniformScale, uniformScale, cx, cy)
    textureView.setTransform(matrix)
}

private fun routeIcon(route: CallAudioRoute): ImageVector = when (route) {
    CallAudioRoute.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
    CallAudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
    CallAudioRoute.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
    CallAudioRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
}

internal enum class CallPipCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END
}

internal fun resolvePipCornerOffsetPx(
    corner: CallPipCorner,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): Pair<Float, Float> {
    val minX = marginStartPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - cardWidthPx - marginEndPx).coerceAtLeast(minX)
    val minY = marginTopPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - cardHeightPx - marginBottomPx).coerceAtLeast(minY)
    return when (corner) {
        CallPipCorner.TOP_START -> minX to minY
        CallPipCorner.TOP_END -> maxX to minY
        CallPipCorner.BOTTOM_START -> minX to maxY
        CallPipCorner.BOTTOM_END -> maxX to maxY
    }
}

internal fun clampPipOffsetPx(
    x: Float,
    y: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): Pair<Float, Float> {
    val minX = marginStartPx.coerceAtLeast(0f)
    val maxX = (containerWidthPx - cardWidthPx - marginEndPx).coerceAtLeast(minX)
    val minY = marginTopPx.coerceAtLeast(0f)
    val maxY = (containerHeightPx - cardHeightPx - marginBottomPx).coerceAtLeast(minY)
    return x.coerceIn(minX, maxX) to y.coerceIn(minY, maxY)
}

internal fun resolveNearestPipCorner(
    currentX: Float,
    currentY: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    cardWidthPx: Float,
    cardHeightPx: Float,
    marginStartPx: Float,
    marginEndPx: Float,
    marginTopPx: Float,
    marginBottomPx: Float
): CallPipCorner {
    var bestCorner = CallPipCorner.TOP_END
    var bestDistSq = Float.POSITIVE_INFINITY
    for (corner in CallPipCorner.entries) {
        val (tx, ty) = resolvePipCornerOffsetPx(
            corner = corner,
            containerWidthPx = containerWidthPx,
            containerHeightPx = containerHeightPx,
            cardWidthPx = cardWidthPx,
            cardHeightPx = cardHeightPx,
            marginStartPx = marginStartPx,
            marginEndPx = marginEndPx,
            marginTopPx = marginTopPx,
            marginBottomPx = marginBottomPx
        )
        val dx = currentX - tx
        val dy = currentY - ty
        val distSq = dx * dx + dy * dy
        if (distSq < bestDistSq) {
            bestDistSq = distSq
            bestCorner = corner
        }
    }
    return bestCorner
}
