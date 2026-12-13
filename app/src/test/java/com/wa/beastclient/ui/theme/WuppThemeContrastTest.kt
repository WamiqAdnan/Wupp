package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppThemeContrastTest {
    private fun srgbChannelLuminance(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF).toInt()
        val g = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        return 0.2126 * srgbChannelLuminance(r) +
            0.7152 * srgbChannelLuminance(g) +
            0.0722 * srgbChannelLuminance(b)
    }

    private fun contrastRatio(lumA: Double, lumB: Double): Double {
        val hi = max(lumA, lumB)
        val lo = min(lumA, lumB)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun allThemeAccentAndBrightColorsMeetWcagAaWithContrastingContentColor() {
        val whiteLum = 1.0
        val darkInkLum = relativeLuminance(0xFF0C1317)

        val paletteColors = listOf(
            "Dark accentGreen" to 0xFF0FA58AL,
            "Dark brightGreen" to 0xFF2BC46DL,
            "Light accentGreen" to 0xFF0A7D68L,
            "Light brightGreen" to 0xFF22A464L,
            "AMOLED accentGreen" to 0xFF00C49AL,
            "AMOLED brightGreen" to 0xFF2BC46DL,
            "Aurora accentGreen" to 0xFF00E5B8L,
            "Aurora brightGreen" to 0xFF3DF5C8L,
            "Synthwave accentGreen" to 0xFFF43F5EL,
            "Synthwave brightGreen" to 0xFFFB7185L,
            "Sakura accentGreen" to 0xFFBE185DL,
            "Sakura brightGreen" to 0xFFEC4899L,
            "NoirGold accentGreen" to 0xFFD9A441L,
            "NoirGold brightGreen" to 0xFFFBBF24L,
            "PaperInk accentGreen" to 0xFF2D5A27L,
            "PaperInk brightGreen" to 0xFF3E7B34L,
            "Matcha accentGreen" to 0xFF2E7D32L,
            "Matcha brightGreen" to 0xFF43A047L,
            "Glacier accentGreen" to 0xFF06B6D4L,
            "Glacier brightGreen" to 0xFF22D3EEL,
            "iOS accentGreen" to 0xFF007AFFL,
            "iOS brightGreen" to 0xFF007AFFL
        )

        for ((label, argb) in paletteColors) {
            val lum = relativeLuminance(argb)
            val useDark = shouldPreferDarkContentOnLuminance(lum.toFloat())
            val chosenLum = if (useDark) darkInkLum else whiteLum
            val ratio = contrastRatio(lum, chosenLum)
            assertTrue(
                "$label contrast was $ratio (< 4.5:1) with useDark=$useDark",
                ratio >= 4.5
            )
        }
    }

    private fun channel(v: Float): Double =
        if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    private fun luminanceOf(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    /** [fg] painted over [bg], for see-through chip and bubble colors. */
    private fun Color.over(bg: Color): Color = Color(
        red = red * alpha + bg.red * (1 - alpha),
        green = green * alpha + bg.green * (1 - alpha),
        blue = blue * alpha + bg.blue * (1 - alpha)
    )

    /**
     * Part B1.2: text on bubbles, screens and chips reaches 4.5:1 (WCAG AA) in every built-in theme
     * with its own accent. Custom accents and pure black aren't covered yet.
     */
    @Test
    fun textOnBubblesScreensAndChipsMeetsWcagAaInEveryTheme() {
        val problems = mutableListOf<String>()
        for (mode in WuppThemeMode.entries) {
            val c = colorsForTheme(mode)
            val pairs = listOf(
                "textPrimary on incomingBubble" to (c.textPrimary to c.incomingBubble),
                "textPrimary on outgoingBubble" to (c.textPrimary to c.outgoingBubble),
                "textPrimary on appSurface" to (c.textPrimary to c.appSurface),
                "textSecondary on appSurface" to (c.textSecondary to c.appSurface),
                "textPrimary on pillInactiveBg" to (c.textPrimary to c.pillInactiveBg),
                "pillActiveText on pillActiveBg" to (c.pillActiveText to c.pillActiveBg)
            )
            for ((label, pair) in pairs) {
                val (fg, bg) = pair
                val ratio = contrastRatio(luminanceOf(fg.over(c.appSurface)), luminanceOf(bg.over(c.appSurface)))
                if (ratio < 4.5) problems += "${mode.name}: $label is ${"%.2f".format(ratio)}:1"
            }
        }
        assertTrue(problems.joinToString(separator = "\n", prefix = "\n"), problems.isEmpty())
    }
}
