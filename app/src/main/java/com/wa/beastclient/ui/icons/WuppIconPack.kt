package com.wa.beastclient.ui.icons

import androidx.annotation.StringRes
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString

/**
 * Icon sets the whole app can switch between. Screens keep asking for the Rounded icon they
 * always used; [Icon] below swaps it for the matching icon from the chosen pack, and falls
 * back to the closest Material style when a custom pack has no drawing for it yet.
 */
enum class WuppIconPack(
    val storageKey: String,
    @StringRes val labelRes: Int,
    @StringRes val taglineRes: Int
) {
    AUTO("auto", R.string.style_auto_label, R.string.style_auto_tagline),
    CLASSIC("classic", R.string.icon_pack_classic_label, R.string.icon_pack_classic_tagline),
    THREAD("thread", R.string.icon_pack_thread_label, R.string.icon_pack_thread_tagline),
    PIXEL("pixel", R.string.icon_pack_pixel_label, R.string.icon_pack_pixel_tagline),
    OUTLINE("outline", R.string.icon_pack_outline_label, R.string.icon_pack_outline_tagline),
    SHARP("sharp", R.string.icon_pack_sharp_label, R.string.icon_pack_sharp_tagline),
    DUOTONE("duotone", R.string.icon_pack_duotone_label, R.string.icon_pack_duotone_tagline);

    val label: String get() = appString(labelRes)

    val tagline: String get() = appString(taglineRes)

    /** Returns this pack's version of [icon], or [icon] itself when the pack has no match. */
    fun resolve(icon: ImageVector): ImageVector {
        val name = icon.name
        if (WuppGlyphs.isGlyph(name)) return WuppGlyphs.forPack(name, this) ?: icon
        return when (this) {
            CLASSIC -> icon
            OUTLINE -> materialOutlinedTwin(name) ?: icon
            SHARP -> materialSharpTwin(name) ?: icon
            DUOTONE -> materialTwoToneTwin(name) ?: icon
            // AUTO is swapped for the theme's own pack before drawing; Thread is the safe stand-in.
            THREAD, AUTO -> ThreadIcons.forName(name) ?: materialOutlinedTwin(name) ?: icon
            PIXEL -> PixelIcons.forName(name) ?: materialSharpTwin(name) ?: icon
        }
    }

    /**
     * Bottom-bar icon for a tab: outlined when idle, filled when selected (Part C3 N4), while
     * still respecting the active icon pack (Pixel stays pixel art, Sharp stays sharp, etc.).
     */
    fun resolveNavIcon(filled: ImageVector, outlined: ImageVector, selected: Boolean): ImageVector {
        val name = filled.name
        return when (this) {
            CLASSIC, OUTLINE -> if (selected) filled else outlined
            SHARP -> if (selected) (materialSharpTwin(name) ?: filled) else outlined
            DUOTONE -> if (selected) filled else (materialTwoToneTwin(name) ?: outlined)
            THREAD, AUTO -> if (selected) filled else (ThreadIcons.forName(name) ?: outlined)
            PIXEL -> PixelIcons.forName(name) ?: if (selected) filled else outlined
        }
    }

    companion object {
        fun fromStorageKey(key: String?): WuppIconPack =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: AUTO
    }
}

val LocalWuppIconPack = staticCompositionLocalOf { WuppIconPack.THREAD }

/** Drop-in for Material's `Icon` that draws [imageVector] from the active [WuppIconPack]. */
@Composable
fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    val pack = LocalWuppIconPack.current
    val resolved = remember(imageVector, pack) { pack.resolve(imageVector) }
    androidx.compose.material3.Icon(
        imageVector = resolved,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}

@Composable
fun Icon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    androidx.compose.material3.Icon(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}

@Composable
fun Icon(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    androidx.compose.material3.Icon(
        bitmap = bitmap,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}
