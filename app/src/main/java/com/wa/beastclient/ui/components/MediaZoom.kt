package com.wa.beastclient.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp

/**
 * Remembers where photo and video bubbles sit on screen, so the full-screen viewer can grow
 * out of the one that was tapped (and shrink back into it), like the official app.
 *
 * Holds only the most recent bubbles; looking one up checks it's still on screen.
 */
object MediaOrigins {
    private const val MAX_TRACKED = 64

    private val coords = object : LinkedHashMap<String, LayoutCoordinates>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LayoutCoordinates>?): Boolean =
            size > MAX_TRACKED
    }

    internal fun record(messageId: String, layout: LayoutCoordinates) {
        coords[messageId] = layout
    }

    /**
     * Where the bubble for [messageId] is on screen now, or null if it isn't showing. A bubble
     * half under the header still gives its whole shape, so the picture lands at the right size.
     */
    fun boundsOf(messageId: String): Rect? {
        val layout = coords[messageId]?.takeIf { it.isAttached } ?: return null
        val shown = layout.boundsInWindow()
        if (shown.width <= 0f || shown.height <= 0f) return null
        return Rect(layout.positionInWindow(), layout.size.toSize())
    }

    /**
     * The bubble whose picture is in the full-screen viewer right now. It's left empty in the
     * chat meanwhile, so the picture is never on screen twice while it flies out or back.
     */
    var openInViewer by mutableStateOf<String?>(null)
        internal set
}

/** Tracks this photo/video bubble's spot for [MediaOrigins]. Storing it is cheap: no math until a tap. */
fun Modifier.trackMediaOrigin(messageId: String): Modifier =
    if (messageId.isBlank()) {
        this
    } else {
        onPlaced { MediaOrigins.record(messageId, it) }
            // Read while drawing, so opening a photo redraws bubbles but never rebuilds them.
            .drawWithContent { if (MediaOrigins.openInViewer != messageId) drawContent() }
    }

/**
 * Scale and shift that make the full-screen photo sit exactly over its chat bubble, and the part
 * of it that shows ([clipWidth] x [clipHeight] around the middle, in the photo's own size).
 */
internal data class MediaZoomTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val clipWidth: Float = Float.POSITIVE_INFINITY,
    val clipHeight: Float = Float.POSITIVE_INFINITY
)

/**
 * At [progress] 0 the full-screen photo (shown fitted and centred in a [fullWidth] x [fullHeight]
 * screen) is shrunk and moved onto [origin], the tapped bubble; at 1 it fills the screen as usual.
 * [mediaAspect] is the photo's own shape. Where the bubble crops it (an album tile, a very tall
 * photo), it starts cropped the same way and opens up as it grows.
 */
internal fun mediaZoomTransform(
    origin: Rect,
    fullWidth: Float,
    fullHeight: Float,
    progress: Float,
    mediaAspect: Float = origin.width / origin.height
): MediaZoomTransform {
    if (fullWidth <= 0f || fullHeight <= 0f || origin.width <= 0f || origin.height <= 0f) {
        return MediaZoomTransform(1f, 0f, 0f)
    }
    val p = progress.coerceIn(0f, 1f)
    // Fully open is exactly "no change" (no rounding leftovers or -0 shifts).
    if (p >= 1f) return MediaZoomTransform(1f, 0f, 0f)
    val aspect = if (mediaAspect > 0f && mediaAspect.isFinite()) mediaAspect else origin.width / origin.height
    val shownWidth = if (aspect > fullWidth / fullHeight) fullWidth else fullHeight * aspect
    val shownHeight = shownWidth / aspect
    val startScale = maxOf(origin.width / shownWidth, origin.height / shownHeight)
    val startX = origin.center.x - fullWidth / 2f
    val startY = origin.center.y - fullHeight / 2f
    return MediaZoomTransform(
        scale = startScale + (1f - startScale) * p,
        translationX = startX * (1f - p),
        translationY = startY * (1f - p),
        clipWidth = lerp(origin.width / startScale, shownWidth, p),
        clipHeight = lerp(origin.height / startScale, shownHeight, p)
    )
}
