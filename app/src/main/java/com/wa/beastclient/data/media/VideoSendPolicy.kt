package com.wa.beastclient.data.media

/**
 * What we learned about a video file before sending. Codec fields are MIME types ("video/avc").
 * [width]/[height]/[frameRate] are 0 when the file did not report them; [rotation] is degrees (0/90/180/270).
 */
data class VideoProbe(
    val containerMime: String,
    val fileExtension: String,
    val videoCodecMime: String?,
    val audioCodecMime: String?,
    val isHdr: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val rotation: Int = 0,
    val frameRate: Int = 0
) {
    /** Upright (as displayed) size, or null when unknown. */
    val uprightSize: Pair<Int, Int>?
        get() = if (width <= 0 || height <= 0) null else if (rotation == 90 || rotation == 270) height to width else width to height

    /** Short side of the upright picture, 0 when unknown. */
    val shortSidePx: Int get() = uprightSize?.let { minOf(it.first, it.second) } ?: 0
}

enum class VideoSendAction { SEND_AS_IS, TRANSCODE }

/**
 * Pure decision: only an MP4 with H.264 video, AAC (or no) audio, SDR colour, at most 1080p short
 * side and at most 30 fps is sent untouched. Anything else (HEVC, HDR, MOV, 3GP, MKV, WebM,
 * AMR/Opus/AC3 audio, unknown codecs, 4K, 60 fps) is converted first. Unknown size or fps never
 * triggers a conversion by itself.
 */
object VideoSendPolicy {
    const val MAX_SHORT_SIDE_PX = 1080
    const val MAX_FRAME_RATE = 30
    private const val GIF_MIN_SHORT_SIDE_PX = 240.0
    private const val GIF_MAX_LONG_SIDE_PX = 640.0
    private const val H264 = "video/avc"
    private const val AAC = "audio/mp4a-latm"

    fun decide(probe: VideoProbe): VideoSendAction {
        val container = probe.containerMime.trim().lowercase()
        val ext = probe.fileExtension.trim().lowercase().removePrefix(".")
        val isMp4 = container == "video/mp4" || ((container.isEmpty() || container == "video/*") && ext in setOf("mp4", "m4v"))
        val videoOk = probe.videoCodecMime.equals(H264, ignoreCase = true)
        val audioOk = probe.audioCodecMime == null || probe.audioCodecMime.equals(AAC, ignoreCase = true)
        val sizeOk = probe.shortSidePx <= MAX_SHORT_SIDE_PX
        val fpsOk = probe.frameRate <= MAX_FRAME_RATE
        return if (isMp4 && videoOk && audioOk && !probe.isHdr && sizeOk && fpsOk) {
            VideoSendAction.SEND_AS_IS
        } else {
            VideoSendAction.TRANSCODE
        }
    }

    /**
     * Output size (upright, even numbers) so the short side becomes [MAX_SHORT_SIDE_PX], or null when no
     * downscale is needed or the size is unknown. Never upscales.
     */
    fun downscaleTarget(probe: VideoProbe): Pair<Int, Int>? {
        val (w, h) = probe.uprightSize ?: return null
        val short = minOf(w, h)
        if (short <= MAX_SHORT_SIDE_PX) return null
        val scale = MAX_SHORT_SIDE_PX.toDouble() / short
        return even(w * scale) to even(h * scale)
    }

    /** Size of the video made from a GIF: the same shape, at most 640 px, and not too tiny to encode. */
    fun gifVideoSize(width: Int, height: Int): Pair<Int, Int> {
        val long = maxOf(width, height).toDouble()
        val short = minOf(width, height).toDouble()
        val scale = minOf(maxOf(1.0, GIF_MIN_SHORT_SIDE_PX / short), GIF_MAX_LONG_SIDE_PX / long)
        return even(width * scale) to even(height * scale)
    }

    /** H.264 needs even sides. */
    private fun even(v: Double): Int = maxOf(2, (Math.round(v / 2.0) * 2).toInt())
}
