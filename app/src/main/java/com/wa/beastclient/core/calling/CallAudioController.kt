package com.wa.beastclient.core.calling

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.wa.beastclient.core.audio.AudioServiceThread

/**
 * Coordinates Android telecom audio focus, communication-mode hardware AEC,
 * earpiece/speaker/Bluetooth routing, proximity screen-off wake locks, and native ringtones.
 *
 * Every audio-service call runs on [AudioServiceThread], never on the main thread: setting the
 * call mode can hang for seconds on some phones and used to freeze the call screen (#459).
 * Route changes are reported through [onRoutesChanged] from that thread.
 */
class CallAudioController(
    context: Context,
    private val onRoutesChanged: (available: Set<CallAudioRoute>, active: CallAudioRoute) -> Unit,
    private val onVoicePlaybackStarted: () -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private var focusRequest: AudioFocusRequest? = null
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var commDeviceListener: Any? = null
    private var ringtone: Ringtone? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null
    /** #715: keeps the CPU and Wi-Fi awake while a call is on, so audio doesn't cut with the screen off. */
    private var callCpuLock: PowerManager.WakeLock? = null
    private var callWifiLock: android.net.wifi.WifiManager.WifiLock? = null

    @Volatile
    var telecomRoutingActive: Boolean = false

    private var activeRoute: CallAudioRoute = CallAudioRoute.EARPIECE
    private var inCallAudioActive: Boolean = false
    private var currentIsVideo: Boolean = false
    private var ringingActive: Boolean = false

    /** All state below is only touched on the audio thread, so the calls stay in order. */
    private inline fun runOnAudioThread(crossinline block: () -> Unit) {
        AudioServiceThread.post { block() }
    }

    fun syncTelecomRoute(available: Set<CallAudioRoute>, active: CallAudioRoute) {
        runOnAudioThread {
            activeRoute = active
            onRoutesChanged(available, active)
            if (inCallAudioActive) {
                updateProximityLock()
            }
        }
    }

    fun refreshRoutes(isVideoCall: Boolean = currentIsVideo): Pair<Set<CallAudioRoute>, CallAudioRoute> {
        val available = queryAvailableRoutes()
        val chosen = if (activeRoute in available) activeRoute else chooseDefaultRoute(available, isVideoCall)
        activeRoute = chosen
        onRoutesChanged(available, chosen)
        return available to chosen
    }

    fun startRinging() {
        runOnAudioThread {
            if (ringingActive) return@runOnAudioThread
            ringingActive = true
            val ringerMode = runCatching { audioManager.ringerMode }
                .getOrDefault(AudioManager.RINGER_MODE_NORMAL)
            // #535: the ringtone picked in Settings, or the phone's own. "Silent" only vibrates.
            val picked = runCatching {
                com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value.callRingtoneUri
            }.getOrDefault("")
            if (ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                picked != com.wa.beastclient.domain.stealth.StealthMatrixManager.CALL_RINGTONE_SILENT
            ) {
                runCatching {
                    val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    val custom = picked.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                    // A sound that was deleted or can't be read falls back to the phone's ringtone.
                    val rt = custom?.let { runCatching { RingtoneManager.getRingtone(appContext, it) }.getOrNull() }
                        ?: RingtoneManager.getRingtone(appContext, defaultUri)
                    rt?.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        rt?.isLooping = true
                    }
                    val played = runCatching { rt?.play() }.isSuccess
                    ringtone = if (played || custom == null) {
                        rt
                    } else {
                        // The picked sound couldn't play (no access to the file): use the phone's.
                        RingtoneManager.getRingtone(appContext, defaultUri)?.also { fallback ->
                            fallback.audioAttributes = rt?.audioAttributes ?: fallback.audioAttributes
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) fallback.isLooping = true
                            runCatching { fallback.play() }
                        }
                    }
                }
            }
            if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
                startRingVibration()
            }
        }
    }

    fun stopRinging() {
        runOnAudioThread {
            ringingActive = false
            runCatching { ringtone?.stop() }
            ringtone = null
            stopRingVibration()
        }
    }

    fun startInCallAudio(isVideo: Boolean) {
        runOnAudioThread {
            if (inCallAudioActive) {
                updateVideoState(isVideo)
                return@runOnAudioThread
            }
            stopRinging()
            currentIsVideo = isVideo
            inCallAudioActive = true
            requestVoiceAudioFocus()
            runCatching { audioManager.isMicrophoneMute = false }
            runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }
            acquireCallLocks()
            registerPlaybackWatcher()
            if (!telecomRoutingActive) {
                registerCommDeviceWatcher()
                val available = queryAvailableRoutes()
                val route = chooseDefaultRoute(available, isVideo)
                applyAudioRouteInternal(route, available)
            }
            updateProximityLock()
        }
    }

    fun updateVideoState(isVideo: Boolean) {
        runOnAudioThread {
            if (currentIsVideo == isVideo) return@runOnAudioThread
            currentIsVideo = isVideo
            if (inCallAudioActive) {
                if (!telecomRoutingActive) {
                    val available = queryAvailableRoutes()
                    if (isVideo && activeRoute == CallAudioRoute.EARPIECE && CallAudioRoute.SPEAKER in available) {
                        applyAudioRouteInternal(CallAudioRoute.SPEAKER, available)
                    }
                }
                updateProximityLock()
            }
        }
    }

    fun setAudioRoute(route: CallAudioRoute) {
        runOnAudioThread {
            val available = queryAvailableRoutes()
            val target = if (route in available) route else chooseDefaultRoute(available, currentIsVideo)
            applyAudioRouteInternal(target, available)
            updateProximityLock()
        }
    }

    fun stopAll() {
        runOnAudioThread {
            stopRinging()
            inCallAudioActive = false
            currentIsVideo = false
            releaseProximityLock()
            releaseCallLocks()
            unregisterPlaybackWatcher()
            unregisterCommDeviceWatcher()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { audioManager.clearCommunicationDevice() }
                // The Android 12 speaker fallback may have set this; never leave it on after a call.
                @Suppress("DEPRECATION")
                runCatching { if (audioManager.isSpeakerphoneOn) audioManager.isSpeakerphoneOn = false }
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                    audioManager.stopBluetoothSco()
                    audioManager.isBluetoothScoOn = false
                    audioManager.isSpeakerphoneOn = false
                }
            }
            runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
            abandonVoiceAudioFocus()
            activeRoute = CallAudioRoute.EARPIECE
            onRoutesChanged(setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER), CallAudioRoute.EARPIECE)
        }
    }

    private fun queryAvailableRoutes(): Set<CallAudioRoute> {
        val routes = linkedSetOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = runCatching { audioManager.availableCommunicationDevices }.getOrDefault(emptyList())
            for (d in devices) {
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET -> routes.add(CallAudioRoute.BLUETOOTH)
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> routes.add(CallAudioRoute.WIRED_HEADSET)
                }
            }
        } else {
            val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
            for (d in outputs) {
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> routes.add(CallAudioRoute.BLUETOOTH)
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> routes.add(CallAudioRoute.WIRED_HEADSET)
                }
            }
        }
        return routes
    }

    private fun chooseDefaultRoute(available: Set<CallAudioRoute>, isVideo: Boolean): CallAudioRoute = when {
        CallAudioRoute.BLUETOOTH in available -> CallAudioRoute.BLUETOOTH
        CallAudioRoute.WIRED_HEADSET in available -> CallAudioRoute.WIRED_HEADSET
        isVideo && CallAudioRoute.SPEAKER in available -> CallAudioRoute.SPEAKER
        else -> CallAudioRoute.EARPIECE
    }

    private fun applyAudioRouteInternal(route: CallAudioRoute, available: Set<CallAudioRoute>) {
        activeRoute = route
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val commDevices = runCatching { audioManager.availableCommunicationDevices }.getOrDefault(emptyList())
            val matching = commDevices.firstOrNull { dev ->
                when (route) {
                    CallAudioRoute.BLUETOOTH -> dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    CallAudioRoute.WIRED_HEADSET -> dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        dev.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    CallAudioRoute.SPEAKER -> dev.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    CallAudioRoute.EARPIECE -> dev.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
            }
            val switched = matching != null &&
                runCatching { audioManager.setCommunicationDevice(matching) }.getOrDefault(false)
            if (!switched) {
                // #715: some Android 12 phones (seen on Infinix) don't list the speaker or refuse
                // setCommunicationDevice. Fall back to the older speaker switch so it still works.
                @Suppress("DEPRECATION")
                when (route) {
                    CallAudioRoute.SPEAKER -> {
                        runCatching { audioManager.clearCommunicationDevice() }
                        runCatching { audioManager.isSpeakerphoneOn = true }
                    }
                    CallAudioRoute.EARPIECE, CallAudioRoute.WIRED_HEADSET -> {
                        runCatching { audioManager.clearCommunicationDevice() }
                        runCatching { audioManager.isSpeakerphoneOn = false }
                    }
                    CallAudioRoute.BLUETOOTH -> Unit
                }
            } else if (route != CallAudioRoute.SPEAKER) {
                // Leave no stale speaker flag from a fallback above.
                @Suppress("DEPRECATION")
                runCatching { if (audioManager.isSpeakerphoneOn) audioManager.isSpeakerphoneOn = false }
            }
        } else {
            @Suppress("DEPRECATION")
            when (route) {
                CallAudioRoute.BLUETOOTH -> {
                    runCatching { audioManager.isSpeakerphoneOn = false }
                    runCatching {
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                }
                CallAudioRoute.WIRED_HEADSET, CallAudioRoute.EARPIECE -> {
                    runCatching {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                    }
                    runCatching { audioManager.isSpeakerphoneOn = false }
                }
                CallAudioRoute.SPEAKER -> {
                    runCatching {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                    }
                    runCatching { audioManager.isSpeakerphoneOn = true }
                }
            }
        }
        onRoutesChanged(available, route)
    }

    /**
     * #715: with the screen off (phone at the ear), Wi-Fi drops into power save and hands over
     * packets in bursts, which the call hears as cuts. Calling apps hold a Wi-Fi lock and a CPU
     * wake lock for the length of the call. Both are released in [stopAll]; the timeout is only a
     * backstop if a call ends without it.
     */
    private fun acquireCallLocks() {
        if (callCpuLock?.isHeld != true) {
            callCpuLock = runCatching {
                powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Wupp:CallCpu")?.apply {
                    setReferenceCounted(false)
                    acquire(CALL_LOCK_TIMEOUT_MS)
                }
            }.getOrNull()
        }
        if (callWifiLock?.isHeld != true) {
            callWifiLock = runCatching {
                val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifi?.createWifiLock(mode, "Wupp:CallWifi")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
        }
    }

    private fun releaseCallLocks() {
        callCpuLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        callCpuLock = null
        callWifiLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        callWifiLock = null
    }

    private fun updateProximityLock() {
        val shouldHold = inCallAudioActive && !currentIsVideo && activeRoute == CallAudioRoute.EARPIECE
        if (shouldHold) {
            acquireProximityLock()
        } else {
            releaseProximityLock()
        }
    }

    private fun acquireProximityLock() {
        val lock = proximityWakeLock ?: run {
            val pm = powerManager ?: return
            @Suppress("DEPRECATION")
            val created = if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "Wupp:CallProximityLock")
            } else null
            proximityWakeLock = created
            created
        } ?: return
        if (!lock.isHeld) {
            runCatching { lock.acquire(2 * 60 * 60 * 1000L) }
        }
    }

    private fun releaseProximityLock() {
        val lock = proximityWakeLock ?: return
        if (lock.isHeld) {
            runCatching {
                @Suppress("DEPRECATION")
                lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }
    }

    private fun requestVoiceAudioFocus() {
        if (focusRequest != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setWillPauseWhenDucked(false)
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun abandonVoiceAudioFocus() {
        val req = focusRequest ?: return
        focusRequest = null
        runCatching { audioManager.abandonAudioFocusRequest(req) }
    }

    private fun registerPlaybackWatcher() {
        if (playbackCallback != null) return
        val cb = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                val hasVoiceStream = configs.any { cfg ->
                    val usage = cfg.audioAttributes.usage
                    val content = cfg.audioAttributes.contentType
                    usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
                        usage == AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING ||
                        content == AudioAttributes.CONTENT_TYPE_SPEECH
                }
                if (hasVoiceStream) {
                    onVoicePlaybackStarted()
                }
            }
        }
        playbackCallback = cb
        runCatching { audioManager.registerAudioPlaybackCallback(cb, AudioServiceThread.handler) }
    }

    private fun unregisterPlaybackWatcher() {
        val cb = playbackCallback ?: return
        playbackCallback = null
        runCatching { audioManager.unregisterAudioPlaybackCallback(cb) }
    }

    private fun registerCommDeviceWatcher() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || commDeviceListener != null) return
        val listener = AudioManager.OnCommunicationDeviceChangedListener {
            refreshRoutes(currentIsVideo)
            updateProximityLock()
        }
        commDeviceListener = listener
        runCatching { audioManager.addOnCommunicationDeviceChangedListener(AudioServiceThread.executor, listener) }
    }

    private fun unregisterCommDeviceWatcher() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val listener = commDeviceListener as? AudioManager.OnCommunicationDeviceChangedListener ?: return
        commDeviceListener = null
        runCatching { audioManager.removeOnCommunicationDeviceChangedListener(listener) }
    }

    private fun activeVibrator(): Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private fun startRingVibration() {
        runCatching {
            val vib = activeVibrator() ?: return
            if (!vib.hasVibrator()) return
            val pattern = longArrayOf(0L, 800L, 1200L)
            vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun stopRingVibration() {
        runCatching { activeVibrator()?.cancel() }
    }
}

/** Backstop for the call CPU lock if a call somehow never ends cleanly (#715). */
internal const val CALL_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L
