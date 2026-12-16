package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import com.wa.beastclient.domain.appearance.HomeAccentStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Dark theme uses WhatsApp's dark-mode colors, measured from the official app's chat list.
 * If one of these changes, Wupp's dark mode stops matching WhatsApp's.
 */
class WhatsAppDarkPaletteTest {
    private fun hex(c: Color) = "#%06X".format(c.value.shr(32).toLong() and 0xFFFFFF)

    @Test
    fun dark_theme_matches_whatsapps_measured_colors() {
        val c = WaDarkColors
        assertEquals("#0A1014", hex(c.appSurface))
        assertEquals("#F7F8FA", hex(c.textPrimary))
        assertEquals("#8D9599", hex(c.textSecondary))
        assertEquals("#21C063", hex(c.brightGreen))
        assertEquals("#103529", hex(c.pillActiveBg))
        assertEquals("#D9FDD3", hex(c.pillActiveText))
        assertEquals("#23282C", hex(c.pillInactiveBg))
        assertEquals("#23282C", hex(c.divider))
        assertEquals("#20272B", hex(c.elevatedBar))
    }

    @Test
    fun default_green_accent_is_whatsapps_dark_green() {
        assertEquals("#21C063", hex(HomeAccentStyle.EMERALD.resolve(isDark = true)))
    }
}
