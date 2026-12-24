package com.wa.beastclient.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaZoomTest {

    // A 1080 x 2400 screen and a 600 x 450 (4:3) photo bubble near the bottom left.
    private val w = 1080f
    private val h = 2400f
    private val bubble = Rect(left = 60f, top = 1500f, right = 660f, bottom = 1950f)

    @Test
    fun startsExactlyOverTheBubble() {
        val t = mediaZoomTransform(bubble, w, h, 0f)
        // Fitted full screen, a 4:3 photo is 1080 wide; the bubble is 600 wide.
        assertEquals(600f / 1080f, t.scale, 0.0001f)
        assertEquals(bubble.center.x - w / 2f, t.translationX, 0.01f)
        assertEquals(bubble.center.y - h / 2f, t.translationY, 0.01f)
    }

    @Test
    fun endsFullScreen() {
        val t = mediaZoomTransform(bubble, w, h, 1f)
        assertEquals(MediaZoomTransform(1f, 0f, 0f), t)
    }

    @Test
    fun tallPhotoFitsByHeight() {
        // 300 x 1200 bubble (1:4) is taller than the screen's shape, so it fits by height.
        val tall = Rect(0f, 0f, 300f, 1200f)
        val t = mediaZoomTransform(tall, w, h, 0f)
        assertEquals(1200f / 2400f, t.scale, 0.0001f)
    }

    @Test
    fun badSizesDoNothing() {
        assertEquals(MediaZoomTransform(1f, 0f, 0f), mediaZoomTransform(Rect.Zero, w, h, 0f))
        assertEquals(MediaZoomTransform(1f, 0f, 0f), mediaZoomTransform(bubble, 0f, h, 0f))
    }

    /** An album tile is square, the photo in it isn't: it starts cropped like the tile and opens up. */
    @Test
    fun aCroppedTileOpensUpAsItGrows() {
        val tile = Rect(100f, 1000f, 400f, 1300f)
        val aspect = 16f / 9f
        val start = mediaZoomTransform(tile, w, h, 0f, aspect)
        assertEquals("as wide as the tile", 300f, start.clipWidth * start.scale, 0.1f)
        assertEquals("as tall as the tile", 300f, start.clipHeight * start.scale, 0.1f)
        val almost = mediaZoomTransform(tile, w, h, 0.9999f, aspect)
        assertEquals("the whole photo", w, almost.clipWidth, 1f)
        assertEquals(w / aspect, almost.clipHeight, 1f)
    }
}
