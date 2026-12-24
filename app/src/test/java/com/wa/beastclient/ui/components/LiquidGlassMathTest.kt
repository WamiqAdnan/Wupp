package com.wa.beastclient.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.wa.beastclient.ui.theme.WaAmoledColors
import com.wa.beastclient.ui.theme.WaDarkColors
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

        val barDark = worst(WaAmoledColors.appSurface, SOFT_EDGE_TINT_DARK, dark = true)
        val barLight = worst(WaLightColors.appSurface, SOFT_EDGE_TINT_LIGHT, dark = false)
        assertTrue("bar dark ${contrast(WaAmoledColors.textPrimary, barDark)}", contrast(WaAmoledColors.textPrimary, barDark) >= 4.5f)
        assertTrue("bar light ${contrast(WaLightColors.textPrimary, barLight)}", contrast(WaLightColors.textPrimary, barLight) >= 4.5f)
    }

    @Test
    fun headerStatusStaysReadableOverAnyPhoto() {
        for (colors in listOf(WaAmoledColors, WaDarkColors, WaLightColors)) {
            val tint = if (colors.isDark) SOFT_EDGE_TINT_DARK else SOFT_EDGE_TINT_LIGHT
            val behind = worst(colors.appSurface, tint, colors.isDark)
            for (active in listOf(true, false)) {
                val text = headerStatusColor(colors, onGlass = true, active = active).compositeOver(behind)
                assertTrue("active=$active ${contrast(text, behind)}", contrast(text, behind) >= 4.5f)
            }
        }
        // Without glass nothing changes.
        assertEquals(WaDarkColors.textSecondary, headerStatusColor(WaDarkColors, onGlass = false))
        assertEquals(WaDarkColors.brightGreen, headerStatusColor(WaDarkColors, onGlass = false, active = true))
    }

    @Test
    fun withoutBlurNothingShowsThrough() {
        for (dark in listOf(true, false)) {
            assertEquals(1f, resolveGlassButtonAlpha(dark, liveBlur = false), 0f)
            assertEquals(1f, resolveGlassFieldAlpha(dark, liveBlur = false), 0f)
        }
    }

    /** How much of [step] is there at [at] on the way in, read back from its gradient. */
    private fun amount(step: BlurStep, at: Float): Float {
        val stops = softEdgeStops(step.from, step.to, start = 0f, end = 2f).map { (x, v) -> x * 2f to v }
        if (at <= stops.first().first) return stops.first().second
        val i = stops.indexOfFirst { it.first >= at }.takeIf { it > 0 } ?: return stops.last().second
        val (x0, v0) = stops[i - 1]
        val (x1, v1) = stops[i]
        return v0 + (v1 - v0) * (at - x0) / (x1 - x0)
    }

    @Test
    fun blurStartsFromNothingAndOnlyGetsStronger() {
        assertEquals(0f, SoftEdgeSteps.maxOf { amount(it, 0f) }, 0f)
        // The first tenth is barely there: that's what keeps it from starting at a line.
        assertTrue(SoftEdgeSteps.maxOf { amount(it, 0.1f) } < 0.15f)
        var before = 0f
        for (i in 0..100) {
            // The blur you see: every step lies over the ones before it.
            var radius = 0f
            for (step in SoftEdgeSteps) radius += (step.radius.value - radius) * amount(step, i / 100f)
            assertTrue("weaker at $i", radius >= before - 0.001f)
            assertTrue("jumps at $i: $before to $radius", radius - before < 1.2f)
            before = radius
        }
        assertEquals(SoftEdgeSteps.last().radius.value, before, 0.001f)
    }

    @Test
    fun noBarSizeGivesANegativePadding() {
        for (fade in listOf(60.dp, 68.dp)) {
            for (i in 0..8000) {
                val full = (i * 0.0733f).dp
                val inset = softEdgeInset(full, fade, (full + fade) / fade)
                assertTrue("$full of $fade gives $inset", inset >= 0.dp && inset < 0.01.dp)
            }
        }
    }

    @Test
    fun noStepEndsWhereYouCouldSeeIt() {
        SoftEdgeSteps.zipWithNext { step, next ->
            assertTrue("the next step starts before this one is done", next.from < step.to)
            assertTrue("this one is complete before the next covers it", step.to <= next.to)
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
