package com.wa.beastclient.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Big camera photos are shrunk before they're drawn, so they can't crash the preview. */
class BoundedBitmapTest {
    @Test
    fun smallPhotosAreDecodedAsIs() {
        assertEquals(1, boundedSampleSize(1080, 1920))
        assertEquals(1, boundedSampleSize(2560, 1440))
        assertEquals(1, boundedSampleSize(0, 0))
    }

    @Test
    fun a200MegapixelPhotoIsShrunkWhileDecoding() {
        // Galaxy S23 Ultra 200 MP: 16320 x 12240, about 800 MB at full size.
        val sample = boundedSampleSize(16_320, 12_240)
        assertEquals(4, sample)
        val longest = 16_320 / sample
        assertTrue(longest in SCREEN_BITMAP_MAX_SIDE until SCREEN_BITMAP_MAX_SIDE * 2)
        // At most about 50 MB before the last scale step, far below Android's 100 MB draw limit.
        assertTrue((16_320L / sample) * (12_240L / sample) * 4 < 60_000_000L)
    }

    @Test
    fun a50MegapixelPhotoIsHalved() {
        assertEquals(2, boundedSampleSize(8_160, 6_120))
    }
}
