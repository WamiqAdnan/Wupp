package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The chat doodle (B6.1): dense, varied, never overlapping, the same on every run. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DoodlePatternTest {

    private val stamps = DoodlePattern.stamps

    @Test
    fun drawingsNeverTouchEachOther() {
        for (i in stamps.indices) for (j in i + 1 until stamps.size) {
            val a = stamps[i]
            val b = stamps[j]
            val d = DoodlePattern.wrappedDistance(a.x, a.y, b.x, b.y)
            assertTrue("stamps $i and $j overlap", d >= a.radiusDp + b.radiusDp + DoodlePattern.FILLER_GAP_DP - 0.01f)
        }
    }

    @Test
    fun theTileIsDenseAndVaried() {
        val mains = stamps.filterNot { it.filler }
        val fillers = stamps.filter { it.filler }
        println("doodle tile: ${mains.size} drawings, ${fillers.size} small marks")
        assertTrue("only ${mains.size} drawings", mains.size in 40..110)
        assertTrue("only ${fillers.size} small marks", fillers.size >= 30)
        val distinct = mains.map { it.glyph }.toSet().size
        val expected = minOf(mains.size, DoodlePattern.mainGlyphCount) - 4
        assertTrue("only $distinct different drawings", distinct >= expected)
        assertTrue(stamps.all { it.x in 0f..DoodlePattern.TILE_DP && it.y in 0f..DoodlePattern.TILE_DP })
    }

    @Test
    fun theLayoutIsTheSameEveryTime() {
        assertEquals(DoodlePattern.layout(), DoodlePattern.layout())
    }

    @Test
    fun theTileRendersAsAnAlphaMaskSizedInDp() {
        val tile = DoodlePattern.renderTile(3f)
        assertEquals(Bitmap.Config.ALPHA_8, tile.config)
        assertEquals((DoodlePattern.TILE_DP * 3f).toInt(), tile.width)
        var inked = 0
        val total = tile.width * tile.height
        val row = IntArray(tile.width)
        for (y in 0 until tile.height) {
            tile.getPixels(row, 0, tile.width, 0, y, tile.width, 1)
            for (px in row) if ((px ushr 24) > 40) inked++
        }
        val coverage = inked.toFloat() / total
        println("doodle tile ink coverage: $coverage")
        assertTrue("ink covers ${"%.3f".format(coverage)} of the tile", coverage in 0.03f..0.25f)
    }
}
