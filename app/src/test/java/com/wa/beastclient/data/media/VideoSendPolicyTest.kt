package com.wa.beastclient.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoSendPolicyTest {
    private fun probe(
        container: String = "video/mp4",
        ext: String = "mp4",
        v: String? = "video/avc",
        a: String? = "audio/mp4a-latm",
        hdr: Boolean = false
    ) = VideoProbe(container, ext, v, a, hdr)

    @Test
    fun `h264 aac mp4 is sent as is`() =
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(probe()))

    @Test
    fun `mp4 without audio is sent as is`() =
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(probe(a = null)))

    @Test
    fun `hevc is transcoded`() =
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(v = "video/hevc")))

    @Test
    fun `hdr is transcoded`() =
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(hdr = true)))

    @Test
    fun `quicktime 3gp and webm containers are transcoded`() {
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(container = "video/quicktime", ext = "mov")))
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(container = "video/3gpp", ext = "3gp")))
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(container = "video/webm", ext = "webm", v = "video/x-vnd.on2.vp9")))
    }

    @Test
    fun `non aac audio is transcoded`() =
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(a = "audio/3gpp")))

    @Test
    fun `unknown video codec is transcoded`() =
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(v = null)))

    @Test
    fun `generic mime falls back to extension`() {
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(probe(container = "", ext = "mp4")))
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(container = "", ext = "mkv")))
    }
}

class VideoSendPolicyLimitsTest {
    private fun probe(w: Int = 0, h: Int = 0, rot: Int = 0, fps: Int = 0) =
        VideoProbe("video/mp4", "mp4", "video/avc", "audio/mp4a-latm", false, w, h, rot, fps)

    @Test
    fun `1080p 30fps is sent as is`() =
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(probe(1920, 1080, 0, 30)))

    @Test
    fun `unknown size and fps are sent as is`() {
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(probe()))
        assertNull(VideoSendPolicy.downscaleTarget(probe()))
    }

    @Test
    fun `landscape 4k is transcoded and scaled to 1080 short side`() {
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(probe(3840, 2160)))
        assertEquals(1920 to 1080, VideoSendPolicy.downscaleTarget(probe(3840, 2160)))
    }

    @Test
    fun `portrait 4k stored landscape with rotation 90 scales to 1080x1920`() {
        val p = probe(3840, 2160, 90)
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(p))
        assertEquals(1080 to 1920, VideoSendPolicy.downscaleTarget(p))
    }

    @Test
    fun `rotated 1080p portrait is left alone`() {
        val p = probe(1920, 1080, 90)
        assertEquals(VideoSendAction.SEND_AS_IS, VideoSendPolicy.decide(p))
        assertNull(VideoSendPolicy.downscaleTarget(p))
    }

    @Test
    fun `scaled sizes are even`() {
        val (w, h) = VideoSendPolicy.downscaleTarget(probe(4000, 3001))!!
        assertEquals(0, w % 2)
        assertEquals(0, h % 2)
        assertEquals(1080, minOf(w, h))
    }

    @Test
    fun `60fps is transcoded without downscale`() {
        val p = probe(1920, 1080, 0, 60)
        assertEquals(VideoSendAction.TRANSCODE, VideoSendPolicy.decide(p))
        assertNull(VideoSendPolicy.downscaleTarget(p))
    }

    @Test
    fun `a GIF becomes a video of the same shape with even sides`() {
        assertEquals(480 to 270, VideoSendPolicy.gifVideoSize(480, 270))
        assertEquals(640 to 360, VideoSendPolicy.gifVideoSize(1280, 720))
        assertEquals(360 to 240, VideoSendPolicy.gifVideoSize(120, 80))
        assertEquals(640 to 64, VideoSendPolicy.gifVideoSize(400, 40))
        assertEquals(498 to 282, VideoSendPolicy.gifVideoSize(498, 281))
    }
}
