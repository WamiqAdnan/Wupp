package com.wa.beastclient.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.ui.icons.WuppIconPack

/** How sent / delivered / read receipts are drawn next to message times. */
enum class WuppTickStyle(val storageKey: String, @StringRes val labelRes: Int) {
    AUTO("auto", R.string.style_auto_label),
    CLASSIC("classic", R.string.tick_style_classic),
    THREAD("thread", R.string.tick_style_thread),
    DOTS("dots", R.string.tick_style_dots),
    RINGS("rings", R.string.tick_style_rings),
    DIAMONDS("diamonds", R.string.tick_style_diamonds),
    BARS("bars", R.string.tick_style_bars);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromStorageKey(key: String?): WuppTickStyle =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: AUTO
    }
}

/** Outline of chat message bubbles. */
enum class WuppBubbleStyle(val storageKey: String, @StringRes val labelRes: Int) {
    AUTO("auto", R.string.style_auto_label),
    CLASSIC("classic", R.string.bubble_style_classic),
    ROUND("round", R.string.bubble_style_round),
    STACK("stack", R.string.bubble_style_stack),
    LEAF("leaf", R.string.bubble_style_leaf),
    SQUARE("square", R.string.bubble_style_square),
    OUTLINE("outline", R.string.bubble_style_outline);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromStorageKey(key: String?): WuppBubbleStyle =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: AUTO
    }
}

/** The icon pack, receipts and bubbles a theme brings with it when the user leaves them on Auto. */
data class WuppThemeLook(
    val iconPack: WuppIconPack,
    val tickStyle: WuppTickStyle,
    val bubbleStyle: WuppBubbleStyle
)

fun WuppThemeMode.look(): WuppThemeLook = when (this) {
    WuppThemeMode.LIGHT -> WuppThemeLook(WuppIconPack.OUTLINE, WuppTickStyle.CLASSIC, WuppBubbleStyle.CLASSIC)
    WuppThemeMode.DARK -> WuppThemeLook(WuppIconPack.CLASSIC, WuppTickStyle.CLASSIC, WuppBubbleStyle.CLASSIC)
    WuppThemeMode.AMOLED -> WuppThemeLook(WuppIconPack.THREAD, WuppTickStyle.CLASSIC, WuppBubbleStyle.CLASSIC)
    WuppThemeMode.SYNTHWAVE -> WuppThemeLook(WuppIconPack.PIXEL, WuppTickStyle.BARS, WuppBubbleStyle.SQUARE)
    WuppThemeMode.SAKURA -> WuppThemeLook(WuppIconPack.DUOTONE, WuppTickStyle.DOTS, WuppBubbleStyle.LEAF)
    WuppThemeMode.NOIR_GOLD -> WuppThemeLook(WuppIconPack.SHARP, WuppTickStyle.DIAMONDS, WuppBubbleStyle.LEAF)
    WuppThemeMode.PAPER_INK -> WuppThemeLook(WuppIconPack.THREAD, WuppTickStyle.THREAD, WuppBubbleStyle.OUTLINE)
    WuppThemeMode.GLACIER -> WuppThemeLook(WuppIconPack.OUTLINE, WuppTickStyle.RINGS, WuppBubbleStyle.ROUND)
    WuppThemeMode.EMBER -> WuppThemeLook(WuppIconPack.CLASSIC, WuppTickStyle.BARS, WuppBubbleStyle.STACK)
}

/** Resolves Auto choices against [theme]; explicit picks are kept. */
fun resolveThemeLook(
    theme: WuppThemeMode,
    iconPack: WuppIconPack,
    tickStyle: WuppTickStyle,
    bubbleStyle: WuppBubbleStyle
): WuppThemeLook {
    val look = theme.look()
    return WuppThemeLook(
        iconPack = if (iconPack == WuppIconPack.AUTO) look.iconPack else iconPack,
        tickStyle = if (tickStyle == WuppTickStyle.AUTO) look.tickStyle else tickStyle,
        bubbleStyle = if (bubbleStyle == WuppBubbleStyle.AUTO) look.bubbleStyle else bubbleStyle
    )
}

val LocalWuppTickStyle = staticCompositionLocalOf { WuppTickStyle.CLASSIC }
val LocalWuppBubbleStyle = staticCompositionLocalOf { WuppBubbleStyle.CLASSIC }
