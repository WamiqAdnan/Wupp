package com.wa.beastclient.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe a photo up or down to close it (Part C3 M2). */
class MediaFlickToCloseTest {

    @Test
    fun theBlackBehindThePhotoClearsByHalfTheScreen() {
        assertEquals(1f, mediaFlickBackdropAlpha(0f), 0.0001f)
        assertEquals(0.5f, mediaFlickBackdropAlpha(0.25f), 0.0001f)
        assertEquals(0f, mediaFlickBackdropAlpha(0.5f), 0.0001f)
        assertEquals(0f, mediaFlickBackdropAlpha(1f), 0.0001f)
    }

    @Test
    fun theBarsLeaveSoonAfterTheSwipeStarts() {
        assertEquals(1f, mediaFlickChromeAlpha(0f), 0.0001f)
        assertTrue(mediaFlickChromeAlpha(0.1f) < 0.5f)
        assertEquals(0f, mediaFlickChromeAlpha(0.2f), 0.0001f)
    }

    @Test
    fun aShortPullIsEnoughToClose() {
        // Less than a fifth of the screen, so a relaxed thumb swipe closes it.
        assertTrue(MEDIA_FLICK_DISMISS_RATIO > 0f)
        assertTrue(MEDIA_FLICK_DISMISS_RATIO < 0.2f)
    }

    @Test
    fun aLongPullOrAQuickFlickCloses() {
        val height = 2000f
        val density = 2f
        assertTrue("pulled far", mediaDragCloses(320f, 0f, height, density))
        assertTrue("pulled far up", mediaDragCloses(-320f, 0f, height, density))
        assertTrue("short but quick", mediaDragCloses(60f, 2500f, height, density))
        assertTrue("short but quick, up", mediaDragCloses(-60f, -2500f, height, density))
        assertFalse("short and slow", mediaDragCloses(60f, 100f, height, density))
        assertFalse("flicked back means never mind", mediaDragCloses(600f, -2500f, height, density))
        assertFalse("not laid out yet", mediaDragCloses(600f, 2500f, 0f, density))
    }
}
