package com.wa.beastclient.ui.theme

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.app.Activity
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class WuppThemeMode(
    val storageKey: String,
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val taglineRes: Int
) {
    LIGHT("light", R.string.wupp_theme_mode_light_label, R.string.wupp_theme_mode_light_tagline),
    // Soft blue-grey dark, the phone-dark-mode default. "dark" stays mapped to AMOLED below so
    // nobody who picked the old dark theme is moved; this one has its own key.
    DARK("night", R.string.wupp_theme_mode_dark_label, R.string.wupp_theme_mode_dark_tagline),
    AMOLED("amoled", R.string.wupp_theme_mode_amoled_label, R.string.wupp_theme_mode_amoled_tagline),
    SYNTHWAVE("synthwave", R.string.wupp_theme_mode_synthwave_label, R.string.wupp_theme_mode_synthwave_tagline),
    SAKURA("sakura", R.string.wupp_theme_mode_sakura_label, R.string.wupp_theme_mode_sakura_tagline),
    NOIR_GOLD("noir_gold", R.string.wupp_theme_mode_noir_gold_label, R.string.wupp_theme_mode_noir_gold_tagline),
    PAPER_INK("paper_ink", R.string.wupp_theme_mode_paper_ink_label, R.string.wupp_theme_mode_paper_ink_tagline),
    GLACIER("glacier", R.string.wupp_theme_mode_glacier_label, R.string.wupp_theme_mode_glacier_tagline),
    EMBER("ember", R.string.wupp_theme_mode_ember_label, R.string.wupp_theme_mode_ember_tagline);

    val label: String get() = appString(labelRes)

    val tagline: String get() = appString(taglineRes)

    companion object {
        fun fromStorageKey(key: String?, legacyDarkFallback: Boolean): WuppThemeMode {
            // Matcha and Deep Sea were near copies of Paper & Ink and Glacier, so they were folded in.
            when (key?.lowercase()) {
                "matcha" -> return PAPER_INK
                "deep_sea", "aurora" -> return GLACIER
                "dark" -> return AMOLED
                "lavender" -> return SAKURA
                "ios" -> return LIGHT
            }
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) }?.let { return it }
            return if (legacyDarkFallback) AMOLED else LIGHT
        }
    }
}

enum class WuppFontStyle(
    val storageKey: String,
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int
) {
    ROBO_CLEAN("roboto", R.string.wupp_font_style_robo_clean_label, R.string.wupp_font_style_robo_clean_subtitle),
    SYSTEM("system", R.string.wupp_font_style_system_label, R.string.wupp_font_style_system_subtitle),
    SERIF_EDITORIAL("serif", R.string.wupp_font_style_serif_editorial_label, R.string.wupp_font_style_serif_editorial_subtitle),
    MONO_TECH("mono", R.string.wupp_font_style_mono_tech_label, R.string.wupp_font_style_mono_tech_subtitle),
    CUSTOM("custom", R.string.wupp_font_style_custom_label, R.string.wupp_font_style_custom_subtitle);

    val label: String get() = appString(labelRes)

    val subtitle: String get() = appString(subtitleRes)

    companion object {
        fun fromStorageKey(key: String?, legacyUseSystemFont: Boolean = false): WuppFontStyle {
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) }?.let { return it }
            return if (legacyUseSystemFont) SYSTEM else ROBO_CLEAN
        }
    }
}

enum class WuppClockFormat(
    val storageKey: String,
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int
) {
    SYSTEM("system", R.string.wupp_clock_format_system_label, R.string.wupp_clock_format_system_subtitle),
    HOUR_24("24h", R.string.wupp_clock_format_hour_24_label, R.string.wupp_clock_format_hour_24_subtitle),
    HOUR_12("12h", R.string.wupp_clock_format_hour_12_label, R.string.wupp_clock_format_hour_12_subtitle);

    val label: String get() = appString(labelRes)

    val subtitle: String get() = appString(subtitleRes)

    companion object {
        fun fromStorageKey(key: String?): WuppClockFormat =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: SYSTEM
    }
}

enum class WuppAccentColor(
    val storageKey: String,
    @androidx.annotation.StringRes val labelRes: Int,
    val accentArgb: Long,
    val brightArgb: Long
) {
    DEFAULT("default", R.string.wupp_accent_color_default_label, 0L, 0L),
    EMERALD("emerald", R.string.theme_picker_emerald, 0xFF0FA58AL, 0xFF2BC46DL),
    OCEAN("ocean", R.string.wupp_accent_color_ocean_label, 0xFF2563EBL, 0xFF3B82F6L),
    VIOLET("violet", R.string.wupp_accent_color_violet_label, 0xFF7C3AEDL, 0xFFA855F7L),
    ROSE("rose", R.string.wupp_accent_color_rose_label, 0xFFE11D48L, 0xFFF43F5EL),
    AMBER("amber", R.string.wupp_accent_color_amber_label, 0xFFD97706L, 0xFFF59E0BL),
    CYAN("cyan", R.string.wupp_accent_color_cyan_label, 0xFF0891B2L, 0xFF06B6D4L),
    PINK("pink", R.string.wupp_accent_color_pink_label, 0xFFDB2777L, 0xFFEC4899L);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromStorageKey(key: String?): WuppAccentColor =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: DEFAULT
    }
}

internal fun blendRgb(base: Color, tint: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = base.red * inv + tint.red * t,
        green = base.green * inv + tint.green * t,
        blue = base.blue * inv + tint.blue * t,
        alpha = 1f
    )
}

internal fun shouldPreferDarkContentOnLuminance(luminance: Float): Boolean {
    val l = luminance.coerceIn(0f, 1f)
    val darkContrast = (l + 0.05f) / 0.0566f // #0C1317 relative luminance ~ 0.0066
    val lightContrast = 1.05f / (l + 0.05f)  // #FFFFFF relative luminance = 1.0
    return darkContrast >= lightContrast
}

/** Picks dark or light ink automatically so FAB/badge icons always achieve the highest contrast. */
fun Color.contrastingContentColor(): Color =
    if (shouldPreferDarkContentOnLuminance(luminance())) WuppFixedColors.OnAccent else Color.White

/** Returns Android 12+ wallpaper-derived Material You palette when supported by this OS version. */
fun resolvePlatformDynamicColorScheme(context: Context, isDark: Boolean): ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}

/** Maps a Material 3 [ColorScheme] (including Material You wallpaper palettes) across backgrounds, buttons, bubbles, and pills. */
internal fun applyDynamicColorSchemeToWaColors(
    base: WaColors,
    scheme: ColorScheme
): WaColors {
    val richButtonAccent = if (base.isDark) {
        val raw = blendRgb(scheme.primary, scheme.onPrimary, 0.38f)
        if (raw.luminance() > 0.30f) blendRgb(raw, scheme.onPrimary, 0.25f) else raw
    } else {
        scheme.primary
    }
    return base.copy(
        chatCanvas = if (base.isDark) {
            blendRgb(scheme.surfaceContainerLowest, scheme.primaryContainer, 0.08f)
        } else {
            blendRgb(scheme.surfaceContainerLow, scheme.primaryContainer, 0.20f)
        },
        appSurface = scheme.background,
        elevatedBar = scheme.surfaceContainerHigh,
        outgoingBubble = if (base.isDark) {
            blendRgb(scheme.primaryContainer, scheme.surfaceContainerLow, 0.12f)
        } else {
            blendRgb(scheme.primaryContainer, Color.White, 0.08f)
        },
        incomingBubble = if (base.isDark) scheme.surfaceContainer else scheme.surface,
        accentGreen = richButtonAccent,
        brightGreen = scheme.primary,
        blueTick = scheme.tertiary,
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        pillActiveBg = scheme.primaryContainer,
        pillActiveText = scheme.onPrimaryContainer,
        pillInactiveBg = scheme.surfaceContainer,
        antiDeleteRed = scheme.error,
        divider = scheme.outlineVariant,
        doodleColor = scheme.onSurface
    )
}

@Immutable
data class WaColors(
    val themeMode: WuppThemeMode,
    val isDark: Boolean,
    val chatCanvas: Color,
    val appSurface: Color,
    val elevatedBar: Color,
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val accentGreen: Color,
    val brightGreen: Color,
    val blueTick: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val pillActiveBg: Color,
    val pillActiveText: Color,
    val pillInactiveBg: Color,
    val antiDeleteRed: Color,
    val warningAmber: Color,
    val quotedBg: Color,
    val divider: Color,
    val mediaScrim: Color,
    val doodleColor: Color,
    val doodleTintAlpha: Float
)


val WaLightColors = WaColors(
    themeMode = WuppThemeMode.LIGHT,
    isDark = false,
    chatCanvas = Color(0xFFEEE9E1),
    appSurface = Color(0xFFFFFFFF),
    elevatedBar = Color(0xFFF1F3F5),
    outgoingBubble = Color(0xFFDCF5D4),
    incomingBubble = Color(0xFFFFFFFF),
    accentGreen = Color(0xFF0A7D68),
    brightGreen = Color(0xFF22A464),
    blueTick = Color(0xFF4FB3E8),
    textPrimary = Color(0xFF121A1F),
    textSecondary = Color(0xFF6A7880),
    pillActiveBg = Color(0xFFD8FDD2),
    pillActiveText = Color(0xFF15603E),
    pillInactiveBg = Color(0xFFF1F3F5),
    antiDeleteRed = Color(0xFFD32F2F),
    warningAmber = Color(0xFFE65100),
    quotedBg = Color(0x14000000),
    divider = Color(0xFFE8ECEE),
    mediaScrim = Color(0x66000000),
    doodleColor = Color(0xFF8C8275),
    doodleTintAlpha = 0.18f
)

val WaAmoledColors = WaColors(
    themeMode = WuppThemeMode.AMOLED,
    isDark = true,
    chatCanvas = Color(0xFF000000),
    appSurface = Color(0xFF000000),
    elevatedBar = Color(0xFF14181B),
    outgoingBubble = Color(0xFF194A36),
    incomingBubble = Color(0xFF1E2226),
    accentGreen = Color(0xFF00C49A),
    brightGreen = Color(0xFF2BC46D),
    blueTick = Color(0xFF4FB3E8),
    textPrimary = Color(0xFFF5F7FA),
    textSecondary = Color(0xFF9AA3AB),
    pillActiveBg = Color(0xFF0A332B),
    pillActiveText = Color(0xFF2FE676),
    pillInactiveBg = Color(0xFF181C20),
    antiDeleteRed = Color(0xFFFF5C72),
    warningAmber = Color(0xFFFFB74D),
    quotedBg = Color(0x4D000000),
    divider = Color(0xFF1F2429),
    mediaScrim = Color(0x80000000),
    doodleColor = Color(0xFFCBD5E1),
    // Visible but quiet on true black (it was 0.055, which nobody could see).
    doodleTintAlpha = 0.085f
)

/**
 * Dark: WhatsApp's own dark mode, measured pixel by pixel from the official app's chat list:
 * the near-black blue background, the off-white and grey text, the green, the dark-green
 * selected chip with its pale-green label, and the grey search bar and chip borders.
 * What the phone's dark mode uses when "Follow phone theme" is on. AMOLED stays true black.
 */
val WaDarkColors = WaColors(
    themeMode = WuppThemeMode.DARK,
    isDark = true,
    chatCanvas = Color(0xFF0D1519),
    appSurface = Color(0xFF0A1014),
    elevatedBar = Color(0xFF20272B),
    outgoingBubble = Color(0xFF0D4F42),
    incomingBubble = Color(0xFF1C2930),
    accentGreen = Color(0xFF21C063),
    brightGreen = Color(0xFF21C063),
    blueTick = Color(0xFF4FB3E8),
    textPrimary = Color(0xFFF7F8FA),
    textSecondary = Color(0xFF8D9599),
    pillActiveBg = Color(0xFF103529),
    pillActiveText = Color(0xFFD9FDD3),
    pillInactiveBg = Color(0xFF23282C),
    antiDeleteRed = Color(0xFFFF5C72),
    warningAmber = Color(0xFFFFB74D),
    quotedBg = Color(0x33000000),
    divider = Color(0xFF23282C),
    mediaScrim = Color(0x80000000),
    doodleColor = Color(0xFFB9C6CD),
    doodleTintAlpha = 0.075f
)


val WaSynthwaveColors = WaColors(
    themeMode = WuppThemeMode.SYNTHWAVE,
    isDark = true,
    chatCanvas = Color(0xFF130924),
    appSurface = Color(0xFF160B29),
    elevatedBar = Color(0xFF21123B),
    outgoingBubble = Color(0xFF831843),
    incomingBubble = Color(0xFF281747),
    accentGreen = Color(0xFFF43F5E),
    brightGreen = Color(0xFFFB7185),
    blueTick = Color(0xFF38BDF8),
    textPrimary = Color(0xFFFDF2F8),
    textSecondary = Color(0xFFC4B5FD),
    pillActiveBg = Color(0xFF4C0519),
    pillActiveText = Color(0xFFFDA4AF),
    pillInactiveBg = Color(0xFF281747),
    antiDeleteRed = Color(0xFFFF4D6D),
    warningAmber = Color(0xFFFBBF24),
    quotedBg = Color(0x38000000),
    divider = Color(0xFF3B1D63),
    mediaScrim = Color(0x73080212),
    doodleColor = Color(0xFFF472B6),
    doodleTintAlpha = 0.08f
)

val WaSakuraColors = WaColors(
    themeMode = WuppThemeMode.SAKURA,
    isDark = false,
    chatCanvas = Color(0xFFFFF5F7),
    appSurface = Color(0xFFFFFBFC),
    elevatedBar = Color(0xFFFDECEF),
    outgoingBubble = Color(0xFFFCDCE3),
    incomingBubble = Color(0xFFFFFFFF),
    accentGreen = Color(0xFFBE185D),
    brightGreen = Color(0xFFEC4899),
    blueTick = Color(0xFF0284C7),
    textPrimary = Color(0xFF311022),
    textSecondary = Color(0xFF83556B),
    pillActiveBg = Color(0xFFFCE7F3),
    pillActiveText = Color(0xFF9D174D),
    pillInactiveBg = Color(0xFFF9E6EC),
    antiDeleteRed = Color(0xFFDC2626),
    warningAmber = Color(0xFFD97706),
    quotedBg = Color(0x129D174D),
    divider = Color(0xFFF4D7E0),
    mediaScrim = Color(0x66000000),
    doodleColor = Color(0xFFBE185D),
    doodleTintAlpha = 0.08f
)

val WaNoirGoldColors = WaColors(
    themeMode = WuppThemeMode.NOIR_GOLD,
    isDark = true,
    chatCanvas = Color(0xFF0B0A08),
    appSurface = Color(0xFF0F0D0A),
    elevatedBar = Color(0xFF1C1812),
    outgoingBubble = Color(0xFF423212),
    incomingBubble = Color(0xFF1F1B14),
    accentGreen = Color(0xFFD9A441),
    brightGreen = Color(0xFFFBBF24),
    blueTick = Color(0xFFFCD34D),
    textPrimary = Color(0xFFFAF5EA),
    textSecondary = Color(0xFFB4A488),
    pillActiveBg = Color(0xFF2D230E),
    pillActiveText = Color(0xFFFDE68A),
    pillInactiveBg = Color(0xFF1E1A13),
    antiDeleteRed = Color(0xFFF87171),
    warningAmber = Color(0xFFF59E0B),
    quotedBg = Color(0x38000000),
    divider = Color(0xFF2B2418),
    mediaScrim = Color(0x80000000),
    doodleColor = Color(0xFFFBBF24),
    doodleTintAlpha = 0.06f
)

val WaPaperInkColors = WaColors(
    themeMode = WuppThemeMode.PAPER_INK,
    isDark = false,
    chatCanvas = Color(0xFFF4EFE6),
    appSurface = Color(0xFFFAF7F2),
    elevatedBar = Color(0xFFECE4D8),
    outgoingBubble = Color(0xFFE0EAD7),
    incomingBubble = Color(0xFFFFFFFF),
    accentGreen = Color(0xFF2D5A27),
    brightGreen = Color(0xFF3E7B34),
    blueTick = Color(0xFF2563EB),
    textPrimary = Color(0xFF1F1B16),
    textSecondary = Color(0xFF6B6256),
    pillActiveBg = Color(0xFFDCE7D4),
    pillActiveText = Color(0xFF1E4619),
    pillInactiveBg = Color(0xFFEBE4D7),
    antiDeleteRed = Color(0xFFB91C1C),
    warningAmber = Color(0xFFB45309),
    quotedBg = Color(0x14000000),
    divider = Color(0xFFDFD5C5),
    mediaScrim = Color(0x66000000),
    doodleColor = Color(0xFF7D705F),
    doodleTintAlpha = 0.14f
)


val WaGlacierColors = WaColors(
    themeMode = WuppThemeMode.GLACIER,
    isDark = true,
    chatCanvas = Color(0xFF09131C),
    appSurface = Color(0xFF0B1620),
    elevatedBar = Color(0xFF122333),
    outgoingBubble = Color(0xFF0E4D64),
    incomingBubble = Color(0xFF152738),
    accentGreen = Color(0xFF06B6D4),
    brightGreen = Color(0xFF22D3EE),
    blueTick = Color(0xFF67E8F9),
    textPrimary = Color(0xFFECF8FF),
    textSecondary = Color(0xFF8AA8BE),
    pillActiveBg = Color(0xFF083344),
    pillActiveText = Color(0xFF67E8F9),
    pillInactiveBg = Color(0xFF152738),
    antiDeleteRed = Color(0xFFFB7185),
    warningAmber = Color(0xFFFBBF24),
    quotedBg = Color(0x38000000),
    divider = Color(0xFF1C3347),
    mediaScrim = Color(0x73020A12),
    doodleColor = Color(0xFF67E8F9),
    doodleTintAlpha = 0.07f
)


val WaEmberColors = WaColors(
    themeMode = WuppThemeMode.EMBER,
    isDark = true,
    chatCanvas = Color(0xFF140A0A),
    appSurface = Color(0xFF160B0B),
    elevatedBar = Color(0xFF241414),
    outgoingBubble = Color(0xFF5A2418),
    incomingBubble = Color(0xFF221717),
    accentGreen = Color(0xFFE2541F),
    brightGreen = Color(0xFFFF6B3D),
    blueTick = Color(0xFF4FB3E8),
    textPrimary = Color(0xFFF8EFEC),
    textSecondary = Color(0xFFB39A95),
    pillActiveBg = Color(0xFF3A1A12),
    pillActiveText = Color(0xFFFF7A4D),
    pillInactiveBg = Color(0xFF221615),
    antiDeleteRed = Color(0xFFFF5C72),
    warningAmber = Color(0xFFFFB74D),
    quotedBg = Color(0x40000000),
    divider = Color(0xFF2C1C1A),
    mediaScrim = Color(0x80000000),
    doodleColor = Color(0xFFE8B9A8),
    doodleTintAlpha = 0.06f
)



/**
 * With "Follow phone theme" on, the picked theme is kept when it already matches the phone
 * (a light theme in light mode, a dark one in dark mode). Otherwise Wupp uses Light or Dark.
 */
fun resolveFollowSystemTheme(picked: WuppThemeMode, follow: Boolean, systemDark: Boolean): WuppThemeMode {
    if (!follow) return picked
    return when {
        colorsForTheme(picked).isDark == systemDark -> picked
        systemDark -> WuppThemeMode.DARK
        else -> WuppThemeMode.LIGHT
    }
}

fun colorsForTheme(
    mode: WuppThemeMode,
    accent: WuppAccentColor = WuppAccentColor.DEFAULT,
    pureBlackOled: Boolean = false,
    customOutgoingBubbleArgb: Long = 0L,
    customIncomingBubbleArgb: Long = 0L,
    dynamicScheme: ColorScheme? = null
): WaColors {
    val base = when (mode) {
        WuppThemeMode.LIGHT -> WaLightColors
        WuppThemeMode.DARK -> WaDarkColors
        WuppThemeMode.AMOLED -> WaAmoledColors
        WuppThemeMode.SYNTHWAVE -> WaSynthwaveColors
        WuppThemeMode.SAKURA -> WaSakuraColors
        WuppThemeMode.NOIR_GOLD -> WaNoirGoldColors
        WuppThemeMode.PAPER_INK -> WaPaperInkColors
        WuppThemeMode.GLACIER -> WaGlacierColors
        WuppThemeMode.EMBER -> WaEmberColors
    }
    var resolved = when {
        dynamicScheme != null -> applyDynamicColorSchemeToWaColors(base, dynamicScheme)
        accent == WuppAccentColor.DEFAULT -> base
        else -> {
            val accentColor = Color(accent.accentArgb)
            val brightColor = Color(accent.brightArgb)
            val outgoing = if (base.isDark) {
                blendRgb(base.appSurface, accentColor, 0.36f)
            } else {
                blendRgb(Color.White, brightColor, 0.22f)
            }
            val pillBg = if (base.isDark) {
                blendRgb(base.appSurface, accentColor, 0.24f)
            } else {
                blendRgb(Color.White, brightColor, 0.20f)
            }
            val pillText = if (base.isDark) brightColor else accentColor
            base.copy(
                accentGreen = accentColor,
                brightGreen = brightColor,
                outgoingBubble = outgoing,
                pillActiveBg = pillBg,
                pillActiveText = pillText
            )
        }
    }

    if (pureBlackOled) {
        // Pure Black OLED forces true #000000 canvases/bars and crisp high-contrast dark surfaces
        resolved = resolved.copy(
            isDark = true,
            chatCanvas = Color.Black,
            appSurface = Color.Black,
            elevatedBar = Color(0xFF07090B),
            incomingBubble = if (resolved.isDark) Color(0xFF101317) else Color(0xFF12161A),
            outgoingBubble = if (resolved.isDark) resolved.outgoingBubble else blendRgb(Color.Black, resolved.accentGreen, 0.38f),
            textPrimary = Color(0xFFF5F7F9),
            textSecondary = Color(0xFF8C98A4),
            pillActiveBg = blendRgb(Color.Black, resolved.accentGreen, 0.22f),
            pillActiveText = resolved.brightGreen,
            pillInactiveBg = Color(0xFF12161B),
            divider = Color(0xFF161B20),
            doodleTintAlpha = 0.075f
        )
    }

    if (customOutgoingBubbleArgb != 0L) {
        resolved = resolved.copy(outgoingBubble = Color(customOutgoingBubbleArgb))
    }
    if (customIncomingBubbleArgb != 0L) {
        resolved = resolved.copy(incomingBubble = Color(customIncomingBubbleArgb))
    }
    return resolved
}

val LocalWaColors = staticCompositionLocalOf { WaAmoledColors }
val LocalWaMonoFamily = staticCompositionLocalOf<FontFamily> { FontFamily.Monospace }
val LocalWuppShowSeconds = staticCompositionLocalOf { false }
val LocalWuppUse24Hour = staticCompositionLocalOf { false }
val LocalWuppChatFontScale = staticCompositionLocalOf { 1.0f }
/** Font for emoji in chat messages when the user picked an emoji style (#497); null = the phone's own. */
val LocalWuppEmojiFontFamily = staticCompositionLocalOf<FontFamily?> { null }
/** Sticker size in chats, in dp (#499). */
val LocalWuppStickerSizeDp = staticCompositionLocalOf { com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP }
/** Text direction forced for the open chat (Auto follows each message). */
val LocalWuppChatTextDirection = staticCompositionLocalOf { com.wa.beastclient.domain.stealth.ChatTextDirection.AUTO }
val LocalWuppClassicUi = staticCompositionLocalOf { false }
/** Smooth mode: no live glass blur, so scrolling keeps full frame rate on weaker phones. */
val LocalWuppSmoothMode = staticCompositionLocalOf { false }
val LocalWuppBubbleRadiusDp = staticCompositionLocalOf { 15 }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WuppTheme(
    themeMode: WuppThemeMode = WuppThemeMode.AMOLED,
    followSystemTheme: Boolean = false,
    accentColor: WuppAccentColor = WuppAccentColor.DEFAULT,
    pureBlackOled: Boolean = false,
    dynamicColors: Boolean = false,
    useSystemFont: Boolean = false,
    fontStyle: WuppFontStyle = if (useSystemFont) WuppFontStyle.SYSTEM else WuppFontStyle.ROBO_CLEAN,
    customFontPath: String = "",
    bubbleCornerRadiusDp: Int = 15,
    customOutgoingBubbleArgb: Long = 0L,
    customIncomingBubbleArgb: Long = 0L,
    showSecondsInTimestamps: Boolean = false,
    use24HourFormat: Boolean = false,
    chatFontScale: Float = 1.0f,
    stickerSizeDp: Int = com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP,
    emojiFontPath: String? = null,
    classicUi: Boolean = false,
    smoothMode: Boolean = false,
    iconPack: com.wa.beastclient.ui.icons.WuppIconPack = com.wa.beastclient.ui.icons.WuppIconPack.AUTO,
    tickStyle: WuppTickStyle = WuppTickStyle.AUTO,
    bubbleStyle: WuppBubbleStyle = WuppBubbleStyle.AUTO,
    assetManager: AssetManager,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val pickedThemeMode = themeMode
    @Suppress("NAME_SHADOWING")
    val themeMode = resolveFollowSystemTheme(pickedThemeMode, followSystemTheme, systemDark)
    // While following the phone, pure black only applies in the phone's dark mode.
    @Suppress("NAME_SHADOWING")
    val pureBlackOled = pureBlackOled && (!followSystemTheme || systemDark)
    val baseIsDark = pureBlackOled || colorsForTheme(themeMode).isDark
    val dynamicScheme = remember(dynamicColors, baseIsDark, context) {
        if (dynamicColors) resolvePlatformDynamicColorScheme(context, baseIsDark) else null
    }
    val waColors = colorsForTheme(
        mode = themeMode,
        accent = accentColor,
        pureBlackOled = pureBlackOled,
        customOutgoingBubbleArgb = customOutgoingBubbleArgb,
        customIncomingBubbleArgb = customIncomingBubbleArgb,
        dynamicScheme = dynamicScheme
    )
    val look = resolveThemeLook(themeMode, iconPack, tickStyle, bubbleStyle)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !waColors.isDark
            controller.isAppearanceLightNavigationBars = !waColors.isDark
        }
    }

    val effectiveFontStyle = if (useSystemFont && fontStyle == WuppFontStyle.ROBO_CLEAN) {
        WuppFontStyle.SYSTEM
    } else {
        fontStyle
    }
    val sansFamily: FontFamily = remember(assetManager, effectiveFontStyle, customFontPath) {
        when (effectiveFontStyle) {
            WuppFontStyle.SYSTEM -> FontFamily.Default
            WuppFontStyle.SERIF_EDITORIAL -> FontFamily.Serif
            WuppFontStyle.MONO_TECH -> FontFamily.Monospace
            WuppFontStyle.CUSTOM -> {
                val f = customFontPath.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
                if (f != null && f.exists() && f.length() > 0L) {
                    runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrNull() ?: FontFamily.SansSerif
                } else {
                    FontFamily.SansSerif
                }
            }
            WuppFontStyle.ROBO_CLEAN -> runCatching {
                FontFamily(Typeface.createFromAsset(assetManager, "fonts/Roboto-Medium.ttf"))
            }.getOrDefault(FontFamily.SansSerif)
        }
    }

    // Tight letter spacing splits joined letters (Arabic titles wrapped their last letter), so
    // use normal spacing when the app runs right to left.
    val rtlUi = LocalLayoutDirection.current == LayoutDirection.Rtl
    val typography = remember(sansFamily, rtlUi) {
        fun tight(value: Float) = if (rtlUi) 0.sp else value.sp
        Typography(
            displaySmall = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = WuppTextSize.DisplayLarge,
                lineHeight = 38.sp,
                letterSpacing = tight(-0.4f)
            ),
            headlineMedium = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = WuppTextSize.Display,
                lineHeight = 32.sp,
                letterSpacing = tight(-0.3f)
            ),
            titleLarge = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.HeadlineLarge,
                lineHeight = 27.sp,
                letterSpacing = tight(-0.2f)
            ),
            titleMedium = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.Title,
                lineHeight = 22.sp
            ),
            labelLarge = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.Body,
                lineHeight = 18.sp
            ),
            bodyLarge = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.Normal,
                fontSize = WuppTextSize.Title,
                lineHeight = 20.5.sp
            ),
            bodyMedium = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.Normal,
                fontSize = WuppTextSize.Body,
                lineHeight = 19.sp
            ),
            labelSmall = TextStyle(
                fontFamily = sansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = WuppTextSize.Caption,
                lineHeight = 14.sp,
                fontFeatureSettings = "tnum"
            )
        )
    }

    val expressiveShapes = remember {
        Shapes(
            extraSmall = RoundedCornerShape(WuppRadius.Small),
            small = RoundedCornerShape(WuppRadius.Medium),
            medium = RoundedCornerShape(WuppRadius.Large),
            large = RoundedCornerShape(WuppRadius.XXLarge),
            extraLarge = RoundedCornerShape(WuppRadius.Sheet)
        )
    }

    val m3Scheme = remember(waColors, themeMode, pureBlackOled, dynamicScheme) {
        buildWuppMaterialColorScheme(
            waColors = waColors,
            themeMode = themeMode,
            pureBlackOled = pureBlackOled,
            dynamicScheme = dynamicScheme
        )
    }

    // #497: the picked emoji font, used only on emoji in chat text. A file Android can't open
    // just falls back to the phone's own emoji.
    val emojiFontFamily = remember(emojiFontPath) {
        emojiFontPath?.let { path ->
            runCatching { FontFamily(androidx.compose.ui.text.font.Font(java.io.File(path))) }.getOrNull()
        }
    }

    CompositionLocalProvider(
        LocalWuppEmojiFontFamily provides emojiFontFamily,
        LocalWaColors provides waColors,
        LocalWaMonoFamily provides sansFamily,
        LocalWuppShowSeconds provides showSecondsInTimestamps,
        LocalWuppUse24Hour provides use24HourFormat,
        LocalWuppChatFontScale provides chatFontScale.coerceIn(0.85f, 1.25f),
        LocalWuppStickerSizeDp provides stickerSizeDp.coerceIn(
            com.wa.beastclient.domain.stealth.STICKER_SIZE_MIN_DP,
            com.wa.beastclient.domain.stealth.STICKER_SIZE_MAX_DP
        ),
        LocalWuppClassicUi provides classicUi,
        LocalWuppSmoothMode provides smoothMode,
        LocalWuppBubbleRadiusDp provides bubbleCornerRadiusDp.coerceIn(4, 24),
        com.wa.beastclient.ui.icons.LocalWuppIconPack provides look.iconPack,
        LocalWuppTickStyle provides look.tickStyle,
        LocalWuppBubbleStyle provides look.bubbleStyle
    ) {
        MaterialExpressiveTheme(
            colorScheme = m3Scheme,
            // Calm motion: no overshoot or bounce, settles fast (closer to a stock Android chat app).
            motionScheme = MotionScheme.standard(),
            shapes = expressiveShapes,
            typography = typography,
            content = content
        )
    }
}

internal fun resolvePaletteStyleForTheme(themeMode: WuppThemeMode): com.materialkolor.PaletteStyle {
    return when (themeMode) {
        WuppThemeMode.SYNTHWAVE,
        WuppThemeMode.EMBER,
        WuppThemeMode.SAKURA -> com.materialkolor.PaletteStyle.Vibrant

        WuppThemeMode.PAPER_INK,
        WuppThemeMode.NOIR_GOLD -> com.materialkolor.PaletteStyle.Neutral

        else -> com.materialkolor.PaletteStyle.Expressive
    }
}

internal fun buildWuppMaterialColorScheme(
    waColors: WaColors,
    themeMode: WuppThemeMode,
    pureBlackOled: Boolean,
    dynamicScheme: ColorScheme?
): ColorScheme {
    val base = dynamicScheme ?: com.materialkolor.material3.dynamicColorScheme(
        seedColor = waColors.accentGreen,
        isDark = waColors.isDark,
        isAmoled = waColors.isDark && (pureBlackOled || themeMode == WuppThemeMode.AMOLED),
        style = resolvePaletteStyleForTheme(themeMode)
    )
    return base.copy(
        primary = waColors.accentGreen,
        onPrimary = waColors.accentGreen.contrastingContentColor(),
        primaryContainer = waColors.pillActiveBg,
        onPrimaryContainer = waColors.pillActiveText,
        secondary = waColors.brightGreen,
        onSecondary = waColors.brightGreen.contrastingContentColor(),
        secondaryContainer = waColors.elevatedBar,
        onSecondaryContainer = waColors.textPrimary,
        tertiary = waColors.blueTick,
        background = waColors.appSurface,
        surface = waColors.appSurface,
        surfaceVariant = waColors.elevatedBar,
        surfaceContainerLow = waColors.appSurface,
        surfaceContainer = if (dynamicScheme != null) waColors.pillInactiveBg else waColors.elevatedBar,
        surfaceContainerHigh = when {
            dynamicScheme != null -> waColors.elevatedBar
            waColors.isDark -> waColors.incomingBubble
            else -> Color(0xFFE7ECEF)
        },
        surfaceContainerHighest = waColors.pillInactiveBg,
        outline = waColors.divider,
        outlineVariant = waColors.divider.copy(alpha = if (waColors.isDark && dynamicScheme == null) 0.65f else 0.7f),
        onBackground = waColors.textPrimary,
        onSurface = waColors.textPrimary,
        onSurfaceVariant = waColors.textSecondary,
        error = waColors.antiDeleteRed
    )
}

