package com.wa.beastclient.core.calling

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Display
import android.view.Surface
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.bridge.whatsbridge.Whatsbridge
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

internal enum class AvcBitrateMode {
    VBR,
    CBR,
    DEFAULT
}

internal data class VideoEncoderCandidate(
    val width: Int,
    val height: Int,
    val bitrateMode: AvcBitrateMode,
    val bitrate: Int
)

internal fun buildAvcEncoderCandidates(): List<VideoEncoderCandidate> = listOf(
    VideoEncoderCandidate(width = 544, height = 960, bitrateMode = AvcBitrateMode.VBR, bitrate = 1_000_000),
    VideoEncoderCandidate(width = 544, height = 960, bitrateMode = AvcBitrateMode.CBR, bitrate = 1_000_000),
    VideoEncoderCandidate(width = 480, height = 848, bitrateMode = AvcBitrateMode.DEFAULT, bitrate = 850_000),
    VideoEncoderCandidate(width = 480, height = 640, bitrateMode = AvcBitrateMode.DEFAULT, bitrate = 800_000),
    VideoEncoderCandidate(width = 368, height = 480, bitrateMode = AvcBitrateMode.DEFAULT, bitrate = 500_000)
)

internal fun isSoftwareAvcCodec(name: String): Boolean {
    val lower = name.lowercase()
    return lower.startsWith("omx.google.") ||
        lower.startsWith("c2.android.") ||
        lower.contains(".sw.")
}

internal fun selectBestCameraCaptureSize(
    sizes: List<Pair<Int, Int>>,
    targetWidth: Int = 640,
    targetHeight: Int = 480
): Pair<Int, Int> {
    val valid = sizes.filter { it.first > 0 && it.second > 0 }
    if (valid.isEmpty()) return targetWidth to targetHeight
    val targetArea = targetWidth * targetHeight
    val targetRatio = targetWidth.toDouble() / targetHeight.toDouble()
    return valid.minWithOrNull(
        compareBy<Pair<Int, Int>>(
            { (w, h) -> if (w == targetWidth && h == targetHeight) 0 else 1 },
            { (w, h) ->
                val minDim = minOf(w, h)
                if (minDim >= 360) 0 else 1
            },
            { (w, h) -> abs((w.toDouble() / h.toDouble()) - targetRatio) },
            { (w, h) -> abs((w * h) - targetArea) }
        )
    ) ?: (targetWidth to targetHeight)
}

internal fun isCaptureSessionCallbackStale(
    running: Boolean,
    sendEnabled: Boolean,
    sameCameraInstance: Boolean,
    callbackSessionGen: Long,
    activeSessionGen: Long
): Boolean = !running || !sendEnabled || !sameCameraInstance || callbackSessionGen != activeSessionGen

internal fun shouldDeferCaptureSessionRestart(
    sessionConfiguring: Boolean,
    hasActiveCamera: Boolean
): Boolean = sessionConfiguring && hasActiveCamera

internal fun shouldContinueEncoderDrain(
    running: Boolean,
    sendEnabled: Boolean,
    callbackEncGen: Long,
    activeEncGen: Long
): Boolean = running && sendEnabled && callbackEncGen == activeEncGen

/**
 * Computes a strictly monotonic 90 kHz RTP timestamp from a call-lifetime clock so encoder
 * restarts (camera flip or camera off->on) never jump backwards.
 */
internal fun computeMonotonicRtpTimestamp90k(
    lastTs90k: Long,
    elapsedNs: Long
): Long {
    val candidate = ((elapsedNs.coerceAtLeast(0L) * 90L) / 1_000_000L) and 0xFFFF_FFFFL
    if (lastTs90k < 0L) return candidate
    val delta = (candidate - lastTs90k) and 0xFFFF_FFFFL
    return if (delta in 1L until 0x8000_0000L) {
        candidate
    } else {
        (lastTs90k + 90L) and 0xFFFF_FFFFL
    }
}

/**
 * Returns true if the Annex-B H.264 access unit contains a NAL unit with [targetNalType]
 * (e.g., 5 = IDR, 7 = SPS, 8 = PPS).
 */
internal fun annexBContainsNalType(data: ByteArray, targetNalType: Int): Boolean {
    var i = 0
    val len = data.size
    while (i + 3 < len) {
        val startCodeLen = when {
            i + 4 < len && data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
            data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte() -> 3
            else -> {
                i++
                continue
            }
        }
        val nalIdx = i + startCodeLen
        if (nalIdx < len && (data[nalIdx].toInt() and 0x1F) == targetNalType) {
            return true
        }
        i = nalIdx + 1
    }
    return false
}

/**
 * Builds an outbound H.264 Annex-B access unit, detecting IDR frames from both MediaCodec flags
 * and NAL unit type 5, and prepending cached SPS/PPS only when not already present in [frameData].
 */
internal fun buildOutboundAccessUnit(
    frameData: ByteArray,
    isKeyFlag: Boolean,
    codecConfigAnnexB: ByteArray?
): Pair<ByteArray, Boolean> {
    val isIdr = isKeyFlag || annexBContainsNalType(frameData, 5)
    val au = if (isIdr && codecConfigAnnexB != null && codecConfigAnnexB.isNotEmpty() && !annexBContainsNalType(frameData, 7)) {
        codecConfigAnnexB + frameData
    } else {
        frameData
    }
    return au to isIdr
}

/**
 * Computes uniform display scale for video TextureView rendering.
 *
 * - When [fillCrop] is false ("Fit"), returns exact aspect-fit scale (zero cropping).
 * - When [fillCrop] is true ("Smart fill"), fills the viewport edge-to-edge whenever cropping
 *   stays within [maxCropFraction] (e.g., 9:16 portrait video on a 20:9 screen), and smoothly
 *   caps aggressive zoom when aspect ratios diverge sharply (e.g., landscape/4:3 on a tall phone).
 */
internal fun computeSmartVideoDisplayScale(
    viewWidth: Float,
    viewHeight: Float,
    rotatedVideoWidth: Float,
    rotatedVideoHeight: Float,
    fillCrop: Boolean,
    maxCropFraction: Float = 0.28f
): Float {
    if (viewWidth <= 0f || viewHeight <= 0f || rotatedVideoWidth <= 0f || rotatedVideoHeight <= 0f) {
        return 1f
    }
    val fitScale = minOf(viewWidth / rotatedVideoWidth, viewHeight / rotatedVideoHeight)
    if (!fillCrop) return fitScale
    val fillScale = maxOf(viewWidth / rotatedVideoWidth, viewHeight / rotatedVideoHeight)
    val clampedMaxCrop = maxCropFraction.coerceIn(0f, 0.99f)
    if (clampedMaxCrop >= 0.99f || fillScale <= 0f) return fillScale
    val cropFraction = 1f - (fitScale / fillScale)
    return if (cropFraction <= clampedMaxCrop) {
        fillScale
    } else {
        fitScale / (1f - clampedMaxCrop)
    }
}

/**
 * Reads a pulled video packet's header: who sent it (a group member's JID; "" on a 1:1 call) and
 * where its H.264 data starts. Header: flags, orientation, sender length (u16 little-endian),
 * timestamp (u32 little-endian), then the sender. Null for a packet with no picture in it.
 */
internal fun videoPacketSender(packet: ByteArray): Pair<String, Int>? {
    if (packet.size <= 8) return null
    val senderLen = (packet[2].toInt() and 0xFF) or ((packet[3].toInt() and 0xFF) shl 8)
    val payloadStart = 8 + senderLen
    if (packet.size <= payloadStart) return null
    val sender = if (senderLen > 0) String(packet, 8, senderLen, Charsets.UTF_8) else ""
    return sender to payloadStart
}

/** The lowest bitrate the call encoder is ever set to. Matches the bridge's floor. */
internal const val MIN_ENCODER_BITRATE_BPS = 200_000

/**
 * The bitrate to give the encoder next, or null to leave it as it is.
 *
 * [target] is the bridge's rate for the encoder (-1 when the call is gone). It is kept between
 * [MIN_ENCODER_BITRATE_BPS] and [maxBps] and rounded to 10 kbit/s. A move smaller than 3% (at
 * least 20 kbit/s) is skipped, so the encoder isn't nudged every half second.
 */
internal fun nextEncoderBitrate(current: Int, target: Int, maxBps: Int): Int? {
    if (target <= 0 || maxBps <= 0) return null
    val floor = MIN_ENCODER_BITRATE_BPS.coerceAtMost(maxBps)
    val rounded = (((target.toLong() + 5_000L) / 10_000L) * 10_000L)
        .coerceIn(floor.toLong(), maxBps.toLong())
        .toInt()
    if (current <= 0) return rounded
    val minStep = maxOf(20_000, current / 100 * 3)
    return if (kotlin.math.abs(rounded - current) >= minStep) rounded else null
}

internal data class DecoderBootstrapPlan(
    val csd0: ByteArray?,
    val bootstrapIdrFrame: ByteArray?,
    val bootstrapIdrTs90k: Long,
    val feedCurrentFrame: Boolean
)

/**
 * Resolves how to initialize the H.264 MediaCodec decoder when [targetSurface] is ready.
 * If the current packet is a keyframe with SPS/PPS (or cached SPS/PPS), opens directly on it.
 * If the current packet is a delta frame (e.g., initial IDR arrived before TextureView mounted),
 * bootstraps the decoder using [cachedIdrFrame] + [cachedSpsPps] before feeding the delta frame.
 */
internal fun resolveDecoderBootstrap(
    isCurrentKey: Boolean,
    currentPayload: ByteArray,
    currentTs90k: Long,
    cachedSpsPps: ByteArray?,
    cachedIdrFrame: ByteArray?,
    cachedIdrTs90k: Long
): DecoderBootstrapPlan? {
    val hasInlineSps = annexBContainsNalType(currentPayload, 7)
    if (isCurrentKey && (cachedSpsPps != null || hasInlineSps)) {
        return DecoderBootstrapPlan(
            csd0 = cachedSpsPps,
            bootstrapIdrFrame = null,
            bootstrapIdrTs90k = 0L,
            feedCurrentFrame = true
        )
    }
    if (cachedIdrFrame != null && (cachedSpsPps != null || annexBContainsNalType(cachedIdrFrame, 7))) {
        return DecoderBootstrapPlan(
            csd0 = cachedSpsPps,
            bootstrapIdrFrame = cachedIdrFrame,
            bootstrapIdrTs90k = cachedIdrTs90k,
            feedCurrentFrame = !isCurrentKey && currentPayload.isNotEmpty()
        )
    }
    return null
}

/**
 * Hardware MediaCodec H.264 Annex-B video encoder (Camera2 -> GL upright portrait relay ->
 * Rust VoIP) and decoder (Rust VoIP -> remote Surface) supporting front/back switching and PLI.
 */
class NativeVoipVideoPipeline(
    private val context: Context,
    private val callId: String,
    private val onRemoteOrientationDegrees: (Int) -> Unit = {},
    private val onRemoteCodecRotationDegrees: (Int) -> Unit = {},
    private val onRemoteVideoSizeChanged: (Int, Int) -> Unit = { _, _ -> },
    private val onLocalVideoSizeChanged: (Int, Int) -> Unit = { _, _ -> },
    /** Called synchronously with the chosen capture size BEFORE the capture session is created. */
    private val onLocalCaptureSizeChosen: (Int, Int) -> Unit = { _, _ -> },
    private val onRemoteFirstFrameDecoded: () -> Unit = {},
    private val onRemoteVideoPacketReceived: () -> Unit = {},
    /**
     * Loss detection (timestamp gaps, H.264 frame_num continuity, queue failures) closes the decode
     * gate and asks the peer for keyframes. Group calls multiplex several senders into one channel
     * without a sender id, so interleaved streams would look like constant loss: disabled there.
     */
    private val lossRecoveryEnabled: Boolean = true,
    /** Group calls: the people sending video changed, or one tile's picture size or first frame. */
    private val onGroupVideoTilesChanged: (List<GroupVideoTile>) -> Unit = {}
) {
    companion object {
        private const val TAG = "NativeVoipVideo"
        private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val CAM_WIDTH = 1280
        private const val CAM_HEIGHT = 720
        private const val ENC_WIDTH = 544
        private const val ENC_HEIGHT = 960
        private const val BITRATE = 800_000
        private const val FPS = 24
        private const val I_FRAME_INTERVAL_SEC = 2
        private const val MAX_CAMERA_OPEN_RETRIES = 3
        /** How often the encoder asks the bridge for the rate to send at. */
        private const val ENCODER_BITRATE_CHECK_MS = 500L
    }

    private val running = AtomicBoolean(false)
    private val sendEnabled = AtomicBoolean(false)
    private val useFrontCamera = AtomicBoolean(true)
    private val cameraOpening = AtomicBoolean(false)
    private val orientationSent = AtomicBoolean(false)

    private val pipelineClockStartNs = System.nanoTime()
    private val lastSentTs90k = AtomicLong(-1L)

    private val localSurfaceRef = AtomicReference<Surface?>(null)
    private val remoteSurfaceRef = AtomicReference<Surface?>(null)

    private val controlExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "wupp-voip-vctrl").apply { isDaemon = true }
    }

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var cameraClosedLatch: CountDownLatch? = null
    private var captureSession: CameraCaptureSession? = null

    private var encoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var glRelay: CameraVideoGlRelay? = null
    private var glCameraSurface: Surface? = null
    private var encoderDrainThread: Thread? = null
    private var decoderThread: Thread? = null

    @Volatile
    private var codecConfigAnnexB: ByteArray? = null
    /** The top bitrate the current encoder was opened with; the bridge never asks for more. */
    @Volatile
    private var encoderMaxBitrate: Int = 0
    private val cameraLock = Any()
    private val decoderSurfaceLock = Any()
    private var activeDecoder: MediaCodec? = null
    private var configuredRemoteSurface: Surface? = null

    /** Group calls: one decoder and tile per person sending video. */
    private val groupVideo = GroupVideoDecoders(
        buildFormat = this::buildDecoderFormat,
        openDecoder = this::openConfiguredAvcDecoder,
        parameterSets = this::extractParameterSetsAnnexB,
        requestKeyframe = { Whatsbridge.requestPeerKeyframe(callId) },
        onTilesChanged = { tiles -> onGroupVideoTilesChanged(tiles) }
    )

    private val cameraGeneration = AtomicLong(0L)
    private val sessionGeneration = AtomicLong(0L)
    private val encoderGeneration = AtomicLong(0L)
    private var startedEncoderGen: Long = 0L
    private var sessionConfiguring: Boolean = false
    private var pendingSessionRestart: Boolean = false
    private val pendingDetachedCallbacks = ArrayList<() -> Unit>(2)

    private fun flushDetachedCallbacksOutsideLock(callbacks: List<() -> Unit>) {
        for (cb in callbacks) {
            runCatching { cb() }
        }
    }

    private fun submitControl(onRejected: (() -> Unit)? = null, block: () -> Unit) {
        val submitted = runCatching {
            controlExecutor.execute {
                runCatching(block).onFailure { err ->
                    Log.w(TAG, "VoIP video control task error: ${err.message}", err)
                }
            }
        }
        if (submitted.isFailure) {
            onRejected?.invoke()
        }
    }

    private fun scheduleControl(delayMs: Long, block: () -> Unit) {
        runCatching {
            controlExecutor.schedule({
                runCatching(block).onFailure { err ->
                    Log.w(TAG, "VoIP video scheduled control task error: ${err.message}", err)
                }
            }, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    fun start(enableSendCamera: Boolean) {
        if (!running.compareAndSet(false, true)) return
        sendEnabled.set(enableSendCamera)

        decoderThread = Thread({ runDecoderLoop() }, "wupp-voip-vdec").apply {
            isDaemon = true
            start()
        }

        if (enableSendCamera) {
            submitControl { reconcileCameraState() }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        sendEnabled.set(false)
        cameraGeneration.incrementAndGet()
        sessionGeneration.incrementAndGet()
        encoderGeneration.incrementAndGet()
        submitControl {
            stopCameraAndEncoder()
            synchronized(decoderSurfaceLock) {
                releaseActiveDecoderLocked()
            }
        }
        runCatching { controlExecutor.shutdown() }
        decoderThread = null
    }

    fun setLocalPreviewSurface(surface: Surface?, onPreviousDetached: (() -> Unit)? = null) {
        val prev = localSurfaceRef.getAndSet(surface)
        if (prev === surface && onPreviousDetached == null) return
        if (running.get() || onPreviousDetached != null) {
            submitControl(onRejected = onPreviousDetached) {
                var deferRelease = false
                if (prev !== surface && running.get() && sendEnabled.get()) {
                    deferRelease = restartCaptureSessionOnly(onPreviousDetached)
                } else if (surface == null && localSurfaceRef.get() == null && !sendEnabled.get()) {
                    val prevSession = synchronized(cameraLock) {
                        val s = captureSession
                        captureSession = null
                        if (s != null && onPreviousDetached != null) {
                            pendingDetachedCallbacks.add(onPreviousDetached)
                            deferRelease = true
                        }
                        s
                    }
                    if (prevSession != null) {
                        runCatching { prevSession.stopRepeating() }
                        runCatching { prevSession.abortCaptures() }
                        runCatching { prevSession.close() }
                        if (deferRelease) {
                            scheduleControl(450L) {
                                val leftover = synchronized(cameraLock) {
                                    if (pendingDetachedCallbacks.isEmpty()) emptyList()
                                    else pendingDetachedCallbacks.toList().also { pendingDetachedCallbacks.clear() }
                                }
                                flushDetachedCallbacksOutsideLock(leftover)
                            }
                        }
                    }
                }
                if (!deferRelease) {
                    onPreviousDetached?.invoke()
                }
            }
        }
    }

    fun setRemoteSurface(surface: Surface?, onPreviousDetached: (() -> Unit)? = null) {
        val prev = remoteSurfaceRef.getAndSet(surface)
        if (surface != null && running.get()) {
            submitControl { runCatching { Whatsbridge.requestPeerKeyframe(callId) } }
        }
        if (prev !== surface || onPreviousDetached != null) {
            submitControl(onRejected = onPreviousDetached) {
                synchronized(decoderSurfaceLock) {
                    val detachPrev = prev != null && configuredRemoteSurface === prev
                    val detachCleared = surface == null && remoteSurfaceRef.get() == null
                    if (detachPrev || detachCleared) {
                        releaseActiveDecoderLocked()
                    }
                }
                onPreviousDetached?.invoke()
            }
        }
    }

    /** A group call tile for [senderJid] has [surface] ready to draw into. */
    fun attachGroupTileSurface(senderJid: String, surface: Surface) {
        groupVideo.attachSurface(senderJid, surface)
    }

    /**
     * The group call tile for [senderJid] is letting go of [surface]. [onDetached] runs once no
     * decoder draws into it any more, so the tile can free it safely.
     */
    fun detachGroupTileSurface(senderJid: String, surface: Surface, onDetached: (() -> Unit)? = null) {
        groupVideo.detachSurface(senderJid, surface)
        submitControl(onRejected = onDetached) {
            groupVideo.releaseDetached(senderJid)
            onDetached?.invoke()
        }
    }

    fun setCameraEnabled(enabled: Boolean) {
        sendEnabled.set(enabled)
        if (!enabled) {
            encoderGeneration.incrementAndGet()
            sessionGeneration.incrementAndGet()
        }
        if (!running.get()) return
        submitControl { reconcileCameraState() }
    }

    fun switchCamera() {
        useFrontCamera.set(!useFrontCamera.get())
        if (!running.get() || !sendEnabled.get()) return
        submitControl {
            stopCameraAndEncoder()
            if (running.get() && sendEnabled.get()) {
                startCameraAndEncoder(retryAttempt = 0)
            }
        }
    }

    fun requestSyncKeyframe() {
        synchronized(cameraLock) {
            if (!running.get() || !sendEnabled.get()) return
            val enc = encoder ?: return
            runCatching {
                val params = Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                }
                enc.setParameters(params)
            }
        }
    }

    /**
     * Nudges the hardware encoder for an immediate IDR keyframe plus staggered follow-ups so
     * post-connect, camera-toggle, and camera-flip transitions always deliver SPS+PPS+IDR quickly.
     */
    fun requestSyncKeyframeBurst() {
        if (!running.get() || !sendEnabled.get()) return
        requestSyncKeyframe()
        scheduleControl(350L) {
            if (running.get() && sendEnabled.get()) requestSyncKeyframe()
        }
        scheduleControl(900L) {
            if (running.get() && sendEnabled.get()) requestSyncKeyframe()
        }
    }

    private fun reconcileCameraState() {
        val (shouldStopOnly, needsFreshStart) = synchronized(cameraLock) {
            if (!running.get() || !sendEnabled.get()) {
                true to false
            } else {
                val fresh = (cameraDevice == null && !cameraOpening.get()) ||
                    encoder == null ||
                    startedEncoderGen != encoderGeneration.get()
                false to fresh
            }
        }
        if (shouldStopOnly) {
            stopCameraAndEncoder()
            return
        }
        if (needsFreshStart) {
            stopCameraAndEncoder()
            if (running.get() && sendEnabled.get()) {
                startCameraAndEncoder(retryAttempt = 0)
            }
        }
    }

    // Decoder-thread state (only touched on the decoder thread under decoderSurfaceLock).
    private var remoteFirstFrameReported = false
    private var configuredSpsPps: ByteArray? = null
    private val decoderInfo = MediaCodec.BufferInfo()

    private fun buildDecoderFormat(csd0: ByteArray?): MediaFormat {
        val fmt = MediaFormat.createVideoFormat(MIME_AVC, CAM_WIDTH, CAM_HEIGHT)
        csd0?.let { fmt.setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
        // Adaptive playback: tolerate a mid-stream resolution change without reconfiguring.
        // Clamped to the device decoder's real limits when they can be queried.
        var maxW = 1920
        var maxH = 1088
        runCatching {
            val caps = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { !it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME_AVC, true) } }
                ?.getCapabilitiesForType(MIME_AVC)?.videoCapabilities
            if (caps != null) {
                maxW = maxW.coerceAtMost(caps.supportedWidths.upper)
                maxH = maxH.coerceAtMost(caps.supportedHeights.upper)
            }
        }
        fmt.setInteger(MediaFormat.KEY_MAX_WIDTH, maxW)
        fmt.setInteger(MediaFormat.KEY_MAX_HEIGHT, maxH)
        // Real-time call video (#243): ask for real-time priority, and for low-latency output
        // (no frame buffering before display) on decoders that say they support it.
        fmt.setInteger(MediaFormat.KEY_PRIORITY, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && decoderSupportsLowLatency()) {
            fmt.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        return fmt
    }

    private fun decoderSupportsLowLatency(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { !it.isEncoder && it.supportedTypes.any { t -> t.equals(MIME_AVC, true) } }
                ?.getCapabilitiesForType(MIME_AVC)
                ?.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency) == true
        }.getOrDefault(false)
    }

    /** Renders every decoded frame that is ready. Call with [decoderSurfaceLock] held. */
    private fun drainDecoderOutputLocked(dec: MediaCodec) {
        val info = decoderInfo
        while (true) {
            val outIdx = dec.dequeueOutputBuffer(info, 0)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                runCatching {
                    val outFmt = dec.outputFormat
                    val w = if (outFmt.containsKey("crop-right") && outFmt.containsKey("crop-left")) {
                        outFmt.getInteger("crop-right") - outFmt.getInteger("crop-left") + 1
                    } else if (outFmt.containsKey(MediaFormat.KEY_WIDTH)) {
                        outFmt.getInteger(MediaFormat.KEY_WIDTH)
                    } else {
                        0
                    }
                    val h = if (outFmt.containsKey("crop-bottom") && outFmt.containsKey("crop-top")) {
                        outFmt.getInteger("crop-bottom") - outFmt.getInteger("crop-top") + 1
                    } else if (outFmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        outFmt.getInteger(MediaFormat.KEY_HEIGHT)
                    } else {
                        0
                    }
                    val codecRot = if (outFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                        runCatching { outFmt.getInteger(MediaFormat.KEY_ROTATION) }.getOrDefault(0)
                    } else {
                        0
                    }
                    Log.i(TAG, "Remote decoder output format: ${w}x$h codecRot=$codecRot")
                    onRemoteCodecRotationDegrees(codecRot)
                    if (w > 0 && h > 0) {
                        onRemoteVideoSizeChanged(w, h)
                    }
                }
            } else if (outIdx >= 0) {
                dec.releaseOutputBuffer(outIdx, true)
                if (!remoteFirstFrameReported) {
                    remoteFirstFrameReported = true
                    onRemoteFirstFrameDecoded()
                }
            } else {
                break
            }
        }
    }

    private fun releaseActiveDecoderLocked() {
        activeDecoder?.let { dec ->
            runCatching { dec.stop() }
            runCatching { dec.release() }
        }
        activeDecoder = null
        configuredRemoteSurface = null
    }

    private fun openConfiguredAvcEncoder(): Triple<MediaCodec, Surface, VideoEncoderCandidate>? {
        val explicitCodecs = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS)
                .codecInfos
                .filter { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals(MIME_AVC, ignoreCase = true) }
                }
                .sortedBy { if (isSoftwareAvcCodec(it.name)) 1 else 0 }
                .map { it.name }
        }.getOrDefault(emptyList())

        val codecNamesToTry: List<String?> = buildList {
            add(null)
            explicitCodecs.forEach { add(it) }
        }
        val presets = buildAvcEncoderCandidates()

        for (codecName in codecNamesToTry) {
            // Each size is tried with the low-latency hints first, then without them, so an
            // encoder that rejects a hint keeps its resolution instead of dropping a size.
            for (preset in presets) for (tuned in booleanArrayOf(true, false)) {
                var enc: MediaCodec? = null
                var inputSurf: Surface? = null
                try {
                    val format = MediaFormat.createVideoFormat(MIME_AVC, preset.width, preset.height).apply {
                        setInteger(
                            MediaFormat.KEY_COLOR_FORMAT,
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                        )
                        setInteger(MediaFormat.KEY_BIT_RATE, preset.bitrate)
                        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
                        // Live call (#243): real-time priority, and no B-frames, which hold
                        // frames back for reordering and add delay. Encoders ignore keys they
                        // don't know, so these are safe on every device.
                        if (tuned) {
                            setInteger(MediaFormat.KEY_PRIORITY, 0)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                                setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                            }
                        }
                        when (preset.bitrateMode) {
                            AvcBitrateMode.VBR -> setInteger(
                                MediaFormat.KEY_BITRATE_MODE,
                                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                            )
                            AvcBitrateMode.CBR -> setInteger(
                                MediaFormat.KEY_BITRATE_MODE,
                                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                            )
                            AvcBitrateMode.DEFAULT -> Unit
                        }
                    }
                    enc = if (codecName == null) {
                        MediaCodec.createEncoderByType(MIME_AVC)
                    } else {
                        MediaCodec.createByCodecName(codecName)
                    }
                    enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    inputSurf = enc.createInputSurface()
                    enc.start()
                    return Triple(enc, inputSurf, preset)
                } catch (t: Throwable) {
                    Log.w(
                        TAG,
                        "AVC encoder attempt failed codec=${codecName ?: "default"} size=${preset.width}x${preset.height} mode=${preset.bitrateMode} tuned=$tuned: ${t.message}"
                    )
                    runCatching { inputSurf?.release() }
                    runCatching { enc?.release() }
                }
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun startCameraAndEncoder(retryAttempt: Int = 0) {
        var shouldCleanupAfterLock = false
        synchronized(cameraLock) {
            if (!running.get() || !sendEnabled.get() || cameraDevice != null || cameraOpening.get()) return
            try {
                val (enc, inputSurf, encPreset) = openConfiguredAvcEncoder()
                    ?: throw IllegalStateException("No compatible H.264 encoder found")
                encoder = enc
                encoderInputSurface = inputSurf
                codecConfigAnnexB = null
                encoderMaxBitrate = encPreset.bitrate

                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val isFront = useFrontCamera.get()
                val targetFacing = if (isFront) {
                    CameraCharacteristics.LENS_FACING_FRONT
                } else {
                    CameraCharacteristics.LENS_FACING_BACK
                }
                val camId = cm.cameraIdList.firstOrNull { id ->
                    val chars = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: return@firstOrNull false
                    val facingMatch = chars.get(CameraCharacteristics.LENS_FACING) == targetFacing
                    val hasSurfaceOut = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                        ?.getOutputSizes(SurfaceTexture::class.java)
                        ?.isNotEmpty() == true
                    facingMatch && hasSurfaceOut
                } ?: cm.cameraIdList.firstOrNull { id ->
                    runCatching { cm.getCameraCharacteristics(id) }
                        .getOrNull()
                        ?.get(CameraCharacteristics.LENS_FACING) == targetFacing
                } ?: cm.cameraIdList.firstOrNull()
                if (camId == null) {
                    shouldCleanupAfterLock = true
                    return@synchronized
                }

                val characteristics = cm.getCameraCharacteristics(camId)
                val sensorDeg = characteristics
                    .get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                val streamMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val availableSizes = streamMap
                    ?.getOutputSizes(SurfaceTexture::class.java)
                    ?.map { it.width to it.height }
                    .orEmpty()
                val (camW, camH) = selectBestCameraCaptureSize(availableSizes, CAM_WIDTH, CAM_HEIGHT)
                // Resize the on-screen preview buffer first so the camera streams exactly this size
                // into it; otherwise a flip keeps the old camera's buffer size and the self-view
                // is stretched/squeezed by the UI transform.
                Log.i(TAG, "capture size ${camW}x$camH facing=${if (isFront) "front" else "back"} sensor=$sensorDeg")
                onLocalCaptureSizeChosen(camW, camH)
                onLocalVideoSizeChanged(camH.coerceAtMost(camW), maxOf(camW, camH))

                val relay = CameraVideoGlRelay(
                    encWidth = encPreset.width,
                    encHeight = encPreset.height,
                    camWidth = camW,
                    camHeight = camH,
                    sensorDeg = sensorDeg,
                    isFrontCamera = isFront,
                    encoderInputSurface = inputSurf,
                    displayRotationProvider = { currentDisplayRotationDegrees() }
                )
                val relaySurface = relay.startAndGetCameraSurface()
                if (relaySurface == null) {
                    relay.stop()
                    shouldCleanupAfterLock = true
                    return@synchronized
                }
                glRelay = relay
                glCameraSurface = relaySurface

                // Frames are already rotated to upright portrait before H.264 encoding;
                // announce orientation 0 once instead of spamming signaling on every camera flip.
                if (orientationSent.compareAndSet(false, true)) {
                    runCatching {
                        Whatsbridge.setCallVideoOrientation(callId, 0)
                    }
                }

                val myEncGen = encoderGeneration.incrementAndGet()
                startedEncoderGen = myEncGen
                encoderDrainThread = Thread({ runEncoderDrainLoop(enc, myEncGen) }, "wupp-voip-venc").apply {
                    isDaemon = true
                    start()
                }

                val thread = HandlerThread("wupp-voip-cam").apply { start() }
                val handler = Handler(thread.looper)
                cameraThread = thread
                cameraHandler = handler
                val myCamGen = cameraGeneration.incrementAndGet()
                val myClosedLatch = CountDownLatch(1)
                cameraClosedLatch = myClosedLatch
                cameraOpening.set(true)

                cm.openCamera(camId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        synchronized(cameraLock) {
                            if (myCamGen == cameraGeneration.get()) {
                                cameraOpening.set(false)
                            }
                            if (!running.get() || !sendEnabled.get() || myCamGen != cameraGeneration.get()) {
                                runCatching { camera.close() }
                                myClosedLatch.countDown()
                                return
                            }
                            cameraDevice = camera
                            createCaptureSessionLocked(camera)
                        }
                        // Nudge an immediate keyframe once camera streaming begins (critical on flip/resume)
                        scheduleControl(250L) {
                            if (running.get() && sendEnabled.get() && myCamGen == cameraGeneration.get()) {
                                requestSyncKeyframe()
                            }
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        synchronized(cameraLock) {
                            if (myCamGen == cameraGeneration.get()) {
                                cameraOpening.set(false)
                            }
                            if (cameraDevice === camera) {
                                sessionGeneration.incrementAndGet()
                                runCatching { captureSession?.close() }
                                captureSession = null
                                cameraDevice = null
                            }
                            runCatching { camera.close() }
                        }
                        myClosedLatch.countDown()
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        Log.w(TAG, "CameraDevice error=$error retryAttempt=$retryAttempt")
                        AppLogManager.log("WARN", TAG, "CameraDevice error=$error retryAttempt=$retryAttempt")
                        val shouldRetry: Boolean
                        synchronized(cameraLock) {
                            if (myCamGen == cameraGeneration.get()) {
                                cameraOpening.set(false)
                            }
                            if (cameraDevice === camera) {
                                sessionGeneration.incrementAndGet()
                                runCatching { captureSession?.close() }
                                captureSession = null
                                cameraDevice = null
                            }
                            runCatching { camera.close() }
                            shouldRetry = running.get() &&
                                sendEnabled.get() &&
                                myCamGen == cameraGeneration.get() &&
                                retryAttempt < MAX_CAMERA_OPEN_RETRIES
                        }
                        myClosedLatch.countDown()
                        if (shouldRetry) {
                            scheduleControl(350L) {
                                if (running.get() && sendEnabled.get() && myCamGen == cameraGeneration.get()) {
                                    stopCameraAndEncoder()
                                    if (running.get() && sendEnabled.get()) {
                                        startCameraAndEncoder(retryAttempt = retryAttempt + 1)
                                    }
                                }
                            }
                        }
                    }

                    override fun onClosed(camera: CameraDevice) {
                        synchronized(cameraLock) {
                            if (myCamGen == cameraGeneration.get()) {
                                cameraOpening.set(false)
                            }
                            if (cameraDevice === camera) {
                                sessionGeneration.incrementAndGet()
                                captureSession = null
                                cameraDevice = null
                            }
                        }
                        myClosedLatch.countDown()
                    }
                }, handler)
            } catch (t: Throwable) {
                cameraOpening.set(false)
                cameraClosedLatch?.countDown()
                Log.e(TAG, "Failed starting Camera2/H264 encoder: ${t.message}", t)
                AppLogManager.log("ERROR", TAG, "Failed starting Camera2/H264 encoder: ${t.message}", t)
                shouldCleanupAfterLock = true
            }
        }
        if (shouldCleanupAfterLock) {
            stopCameraAndEncoder()
        }
    }

    private fun restartCaptureSessionOnly(onPreviousDetached: (() -> Unit)? = null): Boolean {
        var deferRelease = false
        val prevSession: CameraCaptureSession?
        val camToRestart: CameraDevice
        synchronized(cameraLock) {
            if (!running.get() || !sendEnabled.get()) return false
            val cam = cameraDevice ?: return false
            if (shouldDeferCaptureSessionRestart(sessionConfiguring, true)) {
                pendingSessionRestart = true
                if (onPreviousDetached != null) {
                    pendingDetachedCallbacks.add(onPreviousDetached)
                    deferRelease = true
                }
                return deferRelease
            }
            sessionGeneration.incrementAndGet()
            prevSession = captureSession
            captureSession = null
            if (prevSession != null && onPreviousDetached != null) {
                pendingDetachedCallbacks.add(onPreviousDetached)
                deferRelease = true
            }
            camToRestart = cam
        }
        if (prevSession != null) {
            runCatching { prevSession.stopRepeating() }
            runCatching { prevSession.abortCaptures() }
            runCatching { prevSession.close() }
            if (deferRelease) {
                scheduleControl(450L) {
                    val leftover = synchronized(cameraLock) {
                        if (pendingDetachedCallbacks.isEmpty()) emptyList()
                        else pendingDetachedCallbacks.toList().also { pendingDetachedCallbacks.clear() }
                    }
                    flushDetachedCallbacksOutsideLock(leftover)
                }
            }
        }
        synchronized(cameraLock) {
            if (running.get() && sendEnabled.get() && cameraDevice === camToRestart) {
                createCaptureSessionLocked(camToRestart)
            }
        }
        return deferRelease
    }

    private fun currentDisplayRotationDegrees(): Int {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val rot = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        return when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }

    @Suppress("DEPRECATION")
    private fun createCaptureSessionLocked(
        camera: CameraDevice,
        includeLocalSurface: Boolean = true
    ) {
        if (!running.get() || !sendEnabled.get() || cameraDevice !== camera) return
        val encSurf = (glCameraSurface ?: encoderInputSurface)?.takeIf { it.isValid } ?: return
        val handler = cameraHandler ?: return
        if (cameraThread?.isAlive != true) return
        val targets = buildList {
            add(encSurf)
            if (includeLocalSurface) {
                localSurfaceRef.get()?.takeIf { it.isValid }?.let { add(it) }
            }
        }
        val mySessionGen = sessionGeneration.incrementAndGet()
        sessionConfiguring = true
        pendingSessionRestart = false
        runCatching {
            camera.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        var shouldRestartNow = false
                        synchronized(cameraLock) {
                            sessionConfiguring = false
                            if (isCaptureSessionCallbackStale(
                                    running = running.get(),
                                    sendEnabled = sendEnabled.get(),
                                    sameCameraInstance = cameraDevice === camera,
                                    callbackSessionGen = mySessionGen,
                                    activeSessionGen = sessionGeneration.get()
                                )
                            ) {
                                runCatching { session.close() }
                                return
                            }
                            if (pendingSessionRestart) {
                                pendingSessionRestart = false
                                runCatching { session.close() }
                                shouldRestartNow = true
                                return@synchronized
                            }
                            val activeTargets = targets.filter { it.isValid }
                            val activeHandler = cameraHandler
                            if (activeTargets.isEmpty() || activeHandler == null || cameraThread?.isAlive != true) {
                                runCatching { session.close() }
                                return
                            }
                            val reqResult = runCatching {
                                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                    activeTargets.forEach { addTarget(it) }
                                    set(
                                        CaptureRequest.CONTROL_MODE,
                                        CaptureRequest.CONTROL_MODE_AUTO
                                    )
                                }
                                session.setRepeatingRequest(req.build(), null, activeHandler)
                            }
                            reqResult.onSuccess {
                                captureSession = session
                            }.onFailure { err ->
                                Log.w(
                                    TAG,
                                    "setRepeatingRequest failed (targets=${activeTargets.size}): ${err.message}"
                                )
                                AppLogManager.log(
                                    "WARN",
                                    TAG,
                                    "setRepeatingRequest failed (targets=${activeTargets.size}): ${err.message}",
                                    err
                                )
                                runCatching { session.close() }
                                if (captureSession === session) {
                                    captureSession = null
                                }
                                if (includeLocalSurface && activeTargets.size > 1 &&
                                    !isCaptureSessionCallbackStale(
                                        running = running.get(),
                                        sendEnabled = sendEnabled.get(),
                                        sameCameraInstance = cameraDevice === camera,
                                        callbackSessionGen = mySessionGen,
                                        activeSessionGen = sessionGeneration.get()
                                    )
                                ) {
                                    createCaptureSessionLocked(camera, includeLocalSurface = false)
                                }
                            }
                        }
                        if (shouldRestartNow) {
                            submitControl { restartCaptureSessionOnly() }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        var shouldRestartNow = false
                        synchronized(cameraLock) {
                            sessionConfiguring = false
                            runCatching { session.close() }
                            if (captureSession === session) {
                                captureSession = null
                            }
                            if (isCaptureSessionCallbackStale(
                                    running = running.get(),
                                    sendEnabled = sendEnabled.get(),
                                    sameCameraInstance = cameraDevice === camera,
                                    callbackSessionGen = mySessionGen,
                                    activeSessionGen = sessionGeneration.get()
                                )
                            ) {
                                return
                            }
                            if (pendingSessionRestart) {
                                pendingSessionRestart = false
                                shouldRestartNow = true
                                return@synchronized
                            }
                            Log.w(TAG, "Camera capture session configure failed (targets=${targets.size})")
                            AppLogManager.log(
                                "WARN",
                                TAG,
                                "Camera capture session configure failed (targets=${targets.size})"
                            )
                            if (includeLocalSurface && targets.size > 1) {
                                createCaptureSessionLocked(camera, includeLocalSurface = false)
                            }
                        }
                        if (shouldRestartNow) {
                            submitControl { restartCaptureSessionOnly() }
                        }
                    }

                    override fun onClosed(session: CameraCaptureSession) {
                        val detached = synchronized(cameraLock) {
                            if (captureSession === session) {
                                captureSession = null
                            }
                            if (pendingDetachedCallbacks.isEmpty()) emptyList()
                            else pendingDetachedCallbacks.toList().also { pendingDetachedCallbacks.clear() }
                        }
                        flushDetachedCallbacksOutsideLock(detached)
                    }
                },
                handler
            )
        }.onFailure { err ->
            sessionConfiguring = false
            Log.w(TAG, "createCaptureSession failed (targets=${targets.size}): ${err.message}")
            AppLogManager.log(
                "WARN",
                TAG,
                "createCaptureSession failed (targets=${targets.size}): ${err.message}",
                err
            )
            if (includeLocalSurface && targets.size > 1 &&
                !isCaptureSessionCallbackStale(
                    running = running.get(),
                    sendEnabled = sendEnabled.get(),
                    sameCameraInstance = cameraDevice === camera,
                    callbackSessionGen = mySessionGen,
                    activeSessionGen = sessionGeneration.get()
                )
            ) {
                createCaptureSessionLocked(camera, includeLocalSurface = false)
            }
        }
    }

    private fun stopCameraAndEncoder() {
        val prevSession: CameraCaptureSession?
        val prevCam: CameraDevice?
        val prevClosedLatch: CountDownLatch?
        val prevThread: HandlerThread?
        val prevRelay: CameraVideoGlRelay?
        val prevEnc: MediaCodec?
        val prevDrain: Thread?
        val prevInputSurf: Surface?
        val pendingDetached: List<() -> Unit>

        synchronized(cameraLock) {
            cameraGeneration.incrementAndGet()
            sessionGeneration.incrementAndGet()
            encoderGeneration.incrementAndGet()
            startedEncoderGen = 0L
            cameraOpening.set(false)
            sessionConfiguring = false
            pendingSessionRestart = false

            prevSession = captureSession
            captureSession = null
            prevCam = cameraDevice
            cameraDevice = null
            prevClosedLatch = cameraClosedLatch
            cameraClosedLatch = null
            prevThread = cameraThread
            cameraThread = null
            cameraHandler = null
            prevRelay = glRelay
            glRelay = null
            glCameraSurface = null
            prevEnc = encoder
            encoder = null
            prevDrain = encoderDrainThread
            encoderDrainThread = null
            prevInputSurf = encoderInputSurface
            encoderInputSurface = null
            codecConfigAnnexB = null
            pendingDetached = if (pendingDetachedCallbacks.isEmpty()) {
                emptyList()
            } else {
                pendingDetachedCallbacks.toList().also { pendingDetachedCallbacks.clear() }
            }
        }

        // Perform blocking HAL/GL/MediaCodec teardown OUTSIDE cameraLock so CameraDevice.onClosed
        // can complete cleanly without deadlocking and release both the camera hardware and Surface
        // producer slot before switchCamera() opens the other lens.
        if (prevSession != null) {
            runCatching { prevSession.stopRepeating() }
            runCatching { prevSession.abortCaptures() }
            runCatching { prevSession.close() }
        }
        if (prevCam != null) {
            runCatching { prevCam.close() }
            if (prevClosedLatch != null) {
                runCatching { prevClosedLatch.await(1000, TimeUnit.MILLISECONDS) }
            }
        }
        flushDetachedCallbacksOutsideLock(pendingDetached)
        runCatching { prevThread?.quitSafely() }
        runCatching { prevRelay?.stop() }

        // Signal EOS and let the drain loop exit before stopping/releasing MediaCodec so
        // getOutputBuffer() can never race against a torn-down native codec instance.
        runCatching { prevEnc?.signalEndOfInputStream() }
        if (prevDrain != null && prevDrain !== Thread.currentThread()) {
            runCatching { prevDrain.join(350) }
        }
        runCatching { prevEnc?.stop() }
        runCatching { prevEnc?.release() }
        runCatching { prevInputSurf?.release() }
    }

    private fun runEncoderDrainLoop(enc: MediaCodec, myEncGen: Long) {
        val info = MediaCodec.BufferInfo()
        var sentAcceptedIdr = false
        var lastPushAccepted = false
        var lastKeyframeNudgeMs = 0L
        var lastBitrateCheckMs = 0L
        var appliedBitrate = encoderMaxBitrate
        while (shouldContinueEncoderDrain(running.get(), sendEnabled.get(), myEncGen, encoderGeneration.get())) {
            val outIdx = runCatching { enc.dequeueOutputBuffer(info, 25_000) }.getOrElse { break }
            if (outIdx < 0) continue
            if (!shouldContinueEncoderDrain(running.get(), sendEnabled.get(), myEncGen, encoderGeneration.get())) {
                runCatching { enc.releaseOutputBuffer(outIdx, false) }
                break
            }
            var fatalCodecError = false
            try {
                val buf = enc.getOutputBuffer(outIdx)
                if (buf != null && info.size > 0) {
                    val data = ByteArray(info.size)
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    buf.get(data)

                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        codecConfigAnnexB = data
                    } else if (shouldContinueEncoderDrain(running.get(), sendEnabled.get(), myEncGen, encoderGeneration.get())) {
                        val isKeyFlag = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                        val (au, isIdr) = buildOutboundAccessUnit(
                            frameData = data,
                            isKeyFlag = isKeyFlag,
                            codecConfigAnnexB = codecConfigAnnexB
                        )
                        val elapsedNs = (System.nanoTime() - pipelineClockStartNs).coerceAtLeast(0L)
                        val ts90k = computeMonotonicRtpTimestamp90k(lastSentTs90k.get(), elapsedNs)
                        lastSentTs90k.set(ts90k)

                        val pushResult = runCatching { Whatsbridge.pushVoipVideoAu(callId, au, ts90k) }
                            .getOrDefault(-1)
                        val accepted = pushResult > 0
                        val nowMs = System.currentTimeMillis()
                        if (accepted && isIdr) {
                            sentAcceptedIdr = true
                        } else if (!sentAcceptedIdr || (accepted && !lastPushAccepted && !isIdr)) {
                            // If the first IDR was dropped while setCallVideoEnabled(true) was still
                            // attaching channels (or push just transitioned from dropped -> accepted),
                            // nudge MediaCodec for an immediate sync IDR so the peer renders right away.
                            if (nowMs - lastKeyframeNudgeMs >= 300L) {
                                lastKeyframeNudgeMs = nowMs
                                requestSyncKeyframe()
                            }
                        }
                        lastPushAccepted = accepted

                        // The bridge sets the rate from what the other side reports (lost video, round
                        // trip, its own estimate); the encoder just follows it.
                        if (nowMs - lastBitrateCheckMs >= ENCODER_BITRATE_CHECK_MS) {
                            lastBitrateCheckMs = nowMs
                            val maxBps = encoderMaxBitrate
                            val target = runCatching { Whatsbridge.voipVideoTargetBitrate(callId, maxBps) }
                                .getOrDefault(-1)
                            val next = nextEncoderBitrate(appliedBitrate, target, maxBps)
                            if (next != null) {
                                runCatching {
                                    enc.setParameters(
                                        Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, next) }
                                    )
                                    appliedBitrate = next
                                    Log.i(TAG, "Video bitrate -> ${next / 1000} kbps")
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Encoder drain loop exiting cleanly on codec teardown: ${t.message}")
                fatalCodecError = true
            } finally {
                runCatching { enc.releaseOutputBuffer(outIdx, false) }
            }
            if (fatalCodecError) break
        }
    }

    private fun openConfiguredAvcDecoder(
        format: MediaFormat,
        targetSurface: Surface
    ): MediaCodec? {
        val explicitDecoders = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS)
                .codecInfos
                .filter { info ->
                    !info.isEncoder && info.supportedTypes.any { it.equals(MIME_AVC, ignoreCase = true) }
                }
                .sortedBy { if (isSoftwareAvcCodec(it.name)) 1 else 0 }
                .map { it.name }
        }.getOrDefault(emptyList())

        val codecNamesToTry: List<String?> = buildList {
            add(null)
            explicitDecoders.forEach { add(it) }
        }

        for (codecName in codecNamesToTry) {
            var dec: MediaCodec? = null
            try {
                dec = if (codecName == null) {
                    MediaCodec.createDecoderByType(MIME_AVC)
                } else {
                    MediaCodec.createByCodecName(codecName)
                }
                dec.configure(format, targetSurface, null, 0)
                dec.start()
                return dec
            } catch (t: Throwable) {
                Log.w(TAG, "AVC decoder attempt failed codec=${codecName ?: "default"}: ${t.message}")
                runCatching { dec?.release() }
            }
        }
        return null
    }

    /** @return false when the frame was NOT handed to the decoder (no input buffer / too large). */
    private fun queueDecoderFrame(dec: MediaCodec, data: ByteArray, ts90k: Long, isKey: Boolean): Boolean {
        // Free output buffers first so the codec can always accept the next input buffer.
        drainDecoderOutputLocked(dec)
        val inIdx = dec.dequeueInputBuffer(20_000)
        if (inIdx >= 0) {
            val inBuf = dec.getInputBuffer(inIdx)
            inBuf?.clear()
            val ptsUs = (ts90k * 1_000L) / 90L
            if (inBuf != null && data.size <= inBuf.remaining()) {
                inBuf.put(data)
                val decFlags = if (isKey) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                dec.queueInputBuffer(inIdx, 0, data.size, ptsUs, decFlags)
                return true
            } else {
                dec.queueInputBuffer(inIdx, 0, 0, ptsUs, 0)
                return false
            }
        }
        return false
    }

    private fun runDecoderLoop() {
        var cachedSpsPps: ByteArray? = null
        var cachedIdrFrame: ByteArray? = null
        var cachedIdrTs90k = 0L
        var lastOrientation = -1
        remoteFirstFrameReported = false
        configuredSpsPps = null
        var deltasSinceIdr = 0
        var peerKeyframeReqsSinceIdr = 0
        var remotePacketReported = false
        val gate = VideoDecodeGate()
        val frameNumTracker = H264FrameNumTracker()
        var lastPeerKeyframeReqMs = 0L

        try {
            while (running.get()) {
                // Keep draining decoded frames even when no packet is pending or the gate is closed.
                synchronized(decoderSurfaceLock) {
                    val d = activeDecoder
                    if (d != null) {
                        try {
                            drainDecoderOutputLocked(d)
                        } catch (t: Throwable) {
                            Log.w(TAG, "Decoder drain failed, resetting decoder: ${t.message}")
                            releaseActiveDecoderLocked()
                            gate.onDecoderProblem()
                        }
                    }
                }
                groupVideo.tick(System.currentTimeMillis())
                val pullStartNs = System.nanoTime()
                val packet = runCatching { Whatsbridge.pullVoipVideoFrame(callId) }.getOrNull()
                if (packet == null) {
                    // If TextureView attached while no new packet has arrived yet, bootstrap from cached IDR.
                    val idleIdr = cachedIdrFrame
                    if (idleIdr != null) {
                        synchronized(decoderSurfaceLock) {
                            val targetSurface = remoteSurfaceRef.get()
                            if (targetSurface != null && targetSurface.isValid &&
                                (activeDecoder == null || configuredRemoteSurface !== targetSurface)
                            ) {
                                val plan = resolveDecoderBootstrap(
                                    isCurrentKey = true,
                                    currentPayload = idleIdr,
                                    currentTs90k = cachedIdrTs90k,
                                    cachedSpsPps = cachedSpsPps,
                                    cachedIdrFrame = idleIdr,
                                    cachedIdrTs90k = cachedIdrTs90k
                                )
                                if (plan != null) {
                                    releaseActiveDecoderLocked()
                                    val opened = openConfiguredAvcDecoder(buildDecoderFormat(plan.csd0), targetSurface)
                                    if (opened != null) {
                                        activeDecoder = opened
                                        configuredRemoteSurface = targetSurface
                                        configuredSpsPps = plan.csd0
                                        gate.onDecoderProblem()
                                        val queued = runCatching {
                                            queueDecoderFrame(opened, idleIdr, cachedIdrTs90k, true)
                                        }.getOrDefault(false)
                                        // The cached IDR is only a still picture. Later P-frames may
                                        // follow it only if nothing newer has arrived since.
                                        if (queued && deltasSinceIdr == 0) gate.onBootstrappedWithKeyframe()
                                    }
                                }
                            }
                        }
                    }
                    // Guard against tight busy-spin when the Rust video playout channel is absent
                    // (e.g., audio call upgrading to video or call terminating).
                    if (System.nanoTime() - pullStartNs < 5_000_000L) {
                        runCatching { Thread.sleep(20) }
                    }
                    continue
                }
                val (sender, payloadStart) = videoPacketSender(packet) ?: continue

                // The header keyframe bit is also set for SPS/PPS-only access units, which must
                // never be treated as a resume point: only a real IDR slice (NAL 5) counts.
                val rawOrientation = packet[1].toInt() and 0x03
                val payload = packet.copyOfRange(payloadStart, packet.size)
                val isKey = annexBContainsNalType(payload, 5)
                if (sender.isNotEmpty()) {
                    // A group call: this person's picture goes to their own decoder and tile.
                    val senderTs90k = ByteBuffer.wrap(packet, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int.toLong() and 0xFFFF_FFFFL
                    if (!remotePacketReported) {
                        remotePacketReported = true
                        onRemoteVideoPacketReceived()
                    }
                    groupVideo.onPacket(
                        senderJid = sender,
                        payload = payload,
                        ts90k = senderTs90k,
                        isKey = isKey,
                        orientationQuarterTurns = rawOrientation,
                        nowMs = System.currentTimeMillis()
                    )
                    continue
                }
                if (isKey) deltasSinceIdr = 0 else deltasSinceIdr++
                if (isKey && payload.isNotEmpty()) {
                    cachedIdrFrame = payload.copyOf()
                }
                if (rawOrientation != lastOrientation) {
                    lastOrientation = rawOrientation
                    onRemoteOrientationDegrees(whatsappOrientationToClockwiseDegrees(rawOrientation))
                }

                val ts90k = ByteBuffer.wrap(packet, 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int.toLong() and 0xFFFF_FFFFL
                if (isKey && payload.isNotEmpty()) {
                    cachedIdrTs90k = ts90k
                }

                var spsChanged = false
                extractParameterSetsAnnexB(payload)?.let { ps ->
                    val configured = configuredSpsPps
                    spsChanged = isKey && configured != null && !ps.contentEquals(configured)
                    cachedSpsPps = ps
                }
                if (!remotePacketReported && (isKey || cachedSpsPps != null)) {
                    remotePacketReported = true
                    onRemoteVideoPacketReceived()
                }

                // Timestamp gap / backwards jump / H.264 frame_num hole => frames were lost.
                var lossSuspected = false
                if (lossRecoveryEnabled) {
                    val tsLoss = gate.observe(ts90k, isKey)
                    val fnLoss = frameNumTracker.inspect(payload)
                    if (fnLoss && !isKey) gate.onDecoderProblem()
                    lossSuspected = tsLoss || fnLoss
                }

                var requestPeerKeyframe = false
                synchronized(decoderSurfaceLock) {
                    val targetSurface = remoteSurfaceRef.get()
                    if (targetSurface == null || !targetSurface.isValid) {
                        if (activeDecoder != null) {
                            releaseActiveDecoderLocked()
                            gate.onDecoderProblem()
                        }
                        return@synchronized
                    }

                    if (spsChanged && activeDecoder != null) {
                        // New resolution/profile on an IDR: rebuild the decoder from this IDR's SPS/PPS.
                        releaseActiveDecoderLocked()
                        gate.onDecoderProblem()
                    }

                    var feedCurrent = true
                    if (activeDecoder == null || configuredRemoteSurface !== targetSurface) {
                        releaseActiveDecoderLocked()
                        gate.onDecoderProblem()
                        val plan = resolveDecoderBootstrap(
                            isCurrentKey = isKey,
                            currentPayload = payload,
                            currentTs90k = ts90k,
                            cachedSpsPps = cachedSpsPps,
                            cachedIdrFrame = cachedIdrFrame,
                            cachedIdrTs90k = cachedIdrTs90k
                        )
                        if (plan == null) {
                            requestPeerKeyframe = true
                            return@synchronized
                        }
                        val opened = openConfiguredAvcDecoder(buildDecoderFormat(plan.csd0), targetSurface)
                        if (opened != null) {
                            activeDecoder = opened
                            configuredRemoteSurface = targetSurface
                            configuredSpsPps = plan.csd0
                            val bootIdr = plan.bootstrapIdrFrame
                            if (bootIdr == null) {
                                // Opened directly on the current IDR.
                                gate.onBootstrappedWithKeyframe()
                            } else {
                                val queued = runCatching {
                                    queueDecoderFrame(opened, bootIdr, plan.bootstrapIdrTs90k, true)
                                }.getOrDefault(false)
                                // A cached IDR is a still picture. The current delta frame may only
                                // follow it if it is the very next frame with no loss in between;
                                // otherwise keep the gate closed and wait for a fresh IDR.
                                val contiguous = queued && deltasSinceIdr <= 1 && !lossSuspected
                                if (contiguous) {
                                    gate.onBootstrappedWithKeyframe()
                                } else {
                                    gate.onDecoderProblem()
                                    feedCurrent = false
                                    requestPeerKeyframe = true
                                }
                            }
                            if (feedCurrent) feedCurrent = plan.feedCurrentFrame
                        } else {
                            return@synchronized
                        }
                    }

                    // Drop P-frames (keep the last good picture on screen) until an IDR arrives
                    // after any loss/gap/decoder problem; ask the peer for one meanwhile.
                    val decision = gate.decide(isKey)
                    if (!decision.feed) {
                        requestPeerKeyframe = requestPeerKeyframe || decision.requestKeyframe
                        return@synchronized
                    }
                    if (isKey) peerKeyframeReqsSinceIdr = 0

                    val dec = activeDecoder ?: return@synchronized
                    try {
                        if (feedCurrent && !queueDecoderFrame(dec, payload, ts90k, isKey) && lossRecoveryEnabled) {
                            // Input buffer was not available in time: this frame was NOT decoded, so
                            // every following P-frame would reference a missing picture.
                            gate.onDecoderProblem()
                            requestPeerKeyframe = true
                        }

                        drainDecoderOutputLocked(dec)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Recoverable decoder frame failure, resetting decoder: ${t.message}")
                        releaseActiveDecoderLocked()
                        gate.onDecoderProblem()
                        requestPeerKeyframe = true
                    }
                }
                if (requestPeerKeyframe) {
                    val nowMs = System.currentTimeMillis()
                    // Back off after 3 unanswered requests so a stubborn sender is not flooded.
                    val minGapMs = if (peerKeyframeReqsSinceIdr >= 3) 2_000L else 500L
                    if (nowMs - lastPeerKeyframeReqMs >= minGapMs) {
                        lastPeerKeyframeReqMs = nowMs
                        peerKeyframeReqsSinceIdr++
                        runCatching { Whatsbridge.requestPeerKeyframe(callId) }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Video decoder loop error: ${t.message}", t)
            AppLogManager.log("ERROR", TAG, "Video decoder loop error: ${t.message}", t)
        } finally {
            synchronized(decoderSurfaceLock) {
                releaseActiveDecoderLocked()
            }
            groupVideo.releaseAll()
        }
    }

    /**
     * Scans Annex-B byte stream and extracts concatenated SPS (type 7) + PPS (type 8) NAL units
     * with 4-byte start codes whenever present in an IDR access unit.
     */
    private fun extractParameterSetsAnnexB(data: ByteArray): ByteArray? {
        val nals = ArrayList<ByteArray>(2)
        var i = 0
        val len = data.size
        while (i + 4 < len) {
            val startCodeLen = when {
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
                data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte() -> 3
                else -> {
                    i++
                    continue
                }
            }
            val nalStart = i + startCodeLen
            var next = nalStart
            while (next + 3 < len) {
                if (data[next] == 0.toByte() && data[next + 1] == 0.toByte() &&
                    (data[next + 2] == 1.toByte() || (next + 4 < len && data[next + 2] == 0.toByte() && data[next + 3] == 1.toByte()))
                ) {
                    break
                }
                next++
            }
            if (next + 3 >= len) next = len
            if (nalStart < next) {
                val nalType = data[nalStart].toInt() and 0x1F
                if (nalType == 7 || nalType == 8) {
                    nals.add(byteArrayOf(0, 0, 0, 1) + data.copyOfRange(nalStart, next))
                }
            }
            i = next
        }
        if (nals.isEmpty()) return null
        val total = nals.sumOf { it.size }
        val merged = ByteArray(total)
        var pos = 0
        for (nal in nals) {
            nal.copyInto(merged, pos)
            pos += nal.size
        }
        return merged
    }
}
