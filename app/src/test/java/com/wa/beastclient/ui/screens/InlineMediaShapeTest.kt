package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** A photo bubble gets its shape before the photo is here, so it doesn't jump (A6.1). */
class InlineMediaShapeTest {

    @Test
    fun decodedFileWins() {
        assertEquals(4000 to 3000, inlineMediaShape(4000, 3000, 1600, 1200, 40, 30))
    }

    @Test
    fun reportedSizeBeforeDownload() {
        assertEquals(1080 to 1920, inlineMediaShape(0, 0, 1080, 1920, 23, 40))
    }

    @Test
    fun embeddedPreviewWhenNoSizeCameWithTheMessage() {
        assertEquals(40 to 23, inlineMediaShape(0, 0, 0, 0, 40, 23))
    }

    @Test
    fun halfKnownSizesAreIgnored() {
        assertEquals(40 to 30, inlineMediaShape(4000, 0, 0, 1200, 40, 30))
    }

    @Test
    fun nothingKnown() {
        assertEquals(0 to 0, inlineMediaShape(0, 0, 0, 0, 0, 0))
    }
}
