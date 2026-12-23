package com.wa.beastclient.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.wa.beastclient.ui.theme.WaAmoledColors
import com.wa.beastclient.ui.theme.WaLightColors
import com.wa.beastclient.ui.theme.WuppFixedColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassMathTest {

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private val darkTint = Color(0xFF14181C)
    private val lightTint = Color(0xFFF7F9FC)

    /** The worst a chat can put under the glass: a white photo in dark mode, a black one in light. */
    private fun worst(tint: Color, alpha: Float, dark: Boolean): Color =
        tint.copy(alpha = alpha).compositeOver(if (dark) Color.White else Color.Black)

    @Test
    fun iconsStayClearOverAnyPhoto() {
        val dark = worst(darkTint, resolveGlassButtonAlpha(isDark = true, liveBlur = true), dark = true)
        val light = worst(lightTint, resolveGlassButtonAlpha(isDark = false, liveBlur = true), dark = false)
        assertTrue("dark ${contrast(WaAmoledColors.textPrimary, dark)}", contrast(WaAmoledColors.textPrimary, dark) >= 3f)
        assertTrue("light ${contrast(WaLightColors.textPrimary, light)}", contrast(WaLightColors.textPrimary, light) >= 3f)

        val media = worst(WuppFixedColors.PreviewButton, MEDIA_GLASS_ALPHA, dark = true)
        assertTrue("media ${contrast(Color.White, media)}", contrast(Color.White, media) >= 3f)
    }

    @Test
    fun textStaysReadableOverAnyPhoto() {
        val fieldDark = worst(darkTint, resolveGlassFieldAlpha(isDark = true, liveBlur = true), dark = true)
        val fieldLight = worst(lightTint, resolveGlassFieldAlpha(isDark = false, liveBlur = true), dark = false)
        assertTrue("field dark ${contrast(WaAmoledColors.textPrimary, fieldDark)}", contrast(WaAmoledColors.textPrimary, fieldDark) >= 4.5f)
        assertTrue("field light ${contrast(WaLightColors.textPrimary, fieldLight)}", contrast(WaLightColors.textPrimary, fieldLight) >= 4.5f)

        val barDark = worst(WaAmoledColors.appSurface, FEATHERED_BAR_ALPHA_DARK, dark = true)
        val barLight = worst(WaLightColors.appSurface, FEATHERED_BAR_ALPHA_LIGHT, dark = false)
        assertTrue("bar dark ${contrast(WaAmoledColors.textPrimary, barDark)}", contrast(WaAmoledColors.textPrimary, barDark) >= 4.5f)
        assertTrue("bar light ${contrast(WaLightColors.textPrimary, barLight)}", contrast(WaLightColors.textPrimary, barLight) >= 4.5f)
    }

    @Test
    fun withoutBlurNothingShowsThrough() {
        for (dark in listOf(true, false)) {
            assertEquals(1f, resolveGlassButtonAlpha(dark, liveBlur = false), 0f)
            assertEquals(1f, resolveGlassFieldAlpha(dark, liveBlur = false), 0f)
        }
    }

    @Test
    fun messagesAreFullyVisibleBetweenTheBarsAndGoneAtTheEdges() {
        val stops = scrollUnderGlassStops(heightPx = 1000f, topEdgePx = 100f, bottomEdgePx = 60f, topRunPx = 64f, bottomRunPx = 44f)
        assertEquals(listOf(0f, 0f, 1f, 1f, 0f, 0f), stops.map { it.second })
        assertEquals(0.036f, stops[1].first, 0.0001f)
        assertEquals(0.100f, stops[2].first, 0.0001f)
        assertEquals(0.940f, stops[3].first, 0.0001f)
        assertEquals(0.984f, stops[4].first, 0.0001f)
    }

    @Test
    fun aSquashedListStillGetsAValidFade() {
        for (height in listOf(0f, 1f, 50f, 120f)) {
            val at = scrollUnderGlassStops(height, 100f, 60f, 64f, 44f).map { it.first }
            assertEquals("in order at $height", at.sorted(), at)
            assertTrue(at.all { it in 0f..1f })
        }
    }

    @Test
    fun switchThumbShowsOnEveryAccent() {
        assertEquals(Color.White, switchThumbOn(WaLightColors.accentGreen))
        assertEquals(Color.White, switchThumbOn(WaAmoledColors.accentGreen))
        assertTrue(contrast(switchThumbOn(Color.White), Color.White) >= 3f)
        assertTrue(switchSettlesOn(0.51f))
        assertTrue(!switchSettlesOn(0.5f))
    }
}
