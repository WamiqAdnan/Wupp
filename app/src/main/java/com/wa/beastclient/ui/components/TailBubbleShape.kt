package com.wa.beastclient.ui.components

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wa.beastclient.ui.theme.WuppRadius

/**
 * Chat bubble with a small curved tail on the sender's side. The tail sits at the bottom
 * corner by default, or at the top corner when [tailOnTop] is set (#481).
 */
class TailBubbleShape(
    private val isFromMe: Boolean,
    private val showTail: Boolean,
    private val cornerRadiusDp: Int = 15,
    private val tailOnTop: Boolean = false
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxR = minOf(size.width, size.height) / 2f
        val r = minOf(with(density) { cornerRadiusDp.coerceIn(4, 24).dp.toPx() }, maxR)
        if (!showTail) {
            return Outline.Rounded(
                RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = CornerRadius(r)
                )
            )
        }

        val tailW = with(density) { 5.5.dp.toPx() }
        val tailRise = with(density) { 11.dp.toPx() }.coerceAtMost(size.height * 0.55f)
        val w = size.width
        val h = size.height

        val path = Path().apply {
            if (tailOnTop && isFromMe) {
                // Square top corner with the tail running out from it, toward the sender's side.
                val bodyRight = (w - tailW).coerceAtLeast(r * 1.5f)
                moveTo(r, 0f)
                lineTo(w - 3.5f, 0f)
                quadraticTo(w + 0.5f, 0f, w - 1f, 1.5f)
                quadraticTo(bodyRight, 3f, bodyRight, tailRise)
                lineTo(bodyRight, h - r)
                quadraticTo(bodyRight, h, bodyRight - r, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                lineTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                close()
            } else if (tailOnTop) {
                val bodyLeft = tailW.coerceAtMost(w * 0.25f)
                moveTo(3.5f, 0f)
                lineTo(w - r, 0f)
                quadraticTo(w, 0f, w, r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(bodyLeft + r, h)
                quadraticTo(bodyLeft, h, bodyLeft, h - r)
                lineTo(bodyLeft, tailRise)
                quadraticTo(bodyLeft, 3f, 1f, 1.5f)
                quadraticTo(-0.5f, 0f, 3.5f, 0f)
                close()
            } else if (isFromMe) {
                val bodyRight = (w - tailW).coerceAtLeast(r * 1.5f)
                moveTo(r, 0f)
                lineTo(bodyRight - r, 0f)
                quadraticTo(bodyRight, 0f, bodyRight, r)
                lineTo(bodyRight, h - tailRise)
                quadraticTo(bodyRight, h - 3f, w - 1f, h - 1.5f)
                quadraticTo(w + 0.5f, h, w - 3.5f, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                lineTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                close()
            } else {
                val bodyLeft = tailW.coerceAtMost(w * 0.25f)
                moveTo(bodyLeft + r, 0f)
                lineTo(w - r, 0f)
                quadraticTo(w, 0f, w, r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(3.5f, h)
                quadraticTo(-0.5f, h, 1f, h - 1.5f)
                quadraticTo(bodyLeft, h - 3f, bodyLeft, h - tailRise)
                lineTo(bodyLeft, r)
                quadraticTo(bodyLeft, 0f, bodyLeft + r, 0f)
                close()
            }
        }
        return Outline.Generic(path)
    }
}

/**
 * Clips a message bubble to [shape].
 *
 * `Modifier.clip` also tests every touch against the shape. With four equal corners Compose does
 * that with plain math. A tail, or the uneven corners of Leaf and Stack, makes it a path: Compose
 * intersects that with a 0.01 px square, and from 8,192 px down the result is always empty, so the
 * bottom of a tall message stopped taking taps and long presses (#559, #623). Those bubbles clip
 * only what is drawn (their color, ripple and content) and leave touches alone.
 */
fun Modifier.clipBubble(shape: Shape): Modifier =
    if (shape is CornerBasedShape && shape.hasEqualCorners()) clip(shape) else clipDrawingTo(shape)

private fun CornerBasedShape.hasEqualCorners(): Boolean =
    topStart == topEnd && topEnd == bottomEnd && bottomEnd == bottomStart

private fun Modifier.clipDrawingTo(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    onDrawWithContent {
        clipPath(path) { this@onDrawWithContent.drawContent() }
    }
}

val ClusterInnerShape = RoundedCornerShape(WuppRadius.Large)

fun whatsAppClusterInnerShape(cornerRadiusDp: Int): RoundedCornerShape =
    RoundedCornerShape(cornerRadiusDp.coerceIn(4, 24).dp)

/**
 * Bubble outline for the chosen [WuppBubbleStyle]. [isFromMe] decides which side is the
 * sender's; first/last tell where the bubble sits in a run of messages from one person.
 */
fun styledBubbleShape(
    style: com.wa.beastclient.ui.theme.WuppBubbleStyle,
    isFromMe: Boolean,
    showTail: Boolean,
    isFirstInCluster: Boolean,
    isLastInCluster: Boolean,
    cornerRadiusDp: Int,
    tailOnTop: Boolean = false
): Shape {
    val r = cornerRadiusDp.coerceIn(4, 24).dp
    return when (style) {
        com.wa.beastclient.ui.theme.WuppBubbleStyle.AUTO,
        com.wa.beastclient.ui.theme.WuppBubbleStyle.CLASSIC ->
            if (showTail) TailBubbleShape(isFromMe, true, cornerRadiusDp, tailOnTop) else whatsAppClusterInnerShape(cornerRadiusDp)

        com.wa.beastclient.ui.theme.WuppBubbleStyle.ROUND -> RoundedCornerShape(maxOf(r, 20.dp))

        com.wa.beastclient.ui.theme.WuppBubbleStyle.STACK -> {
            // Joined corners on the sender's side, so a run of messages reads as one block.
            val big = maxOf(r, 18.dp)
            val joined = 5.dp
            val senderTop = if (isFirstInCluster) big else joined
            val senderBottom = if (isLastInCluster) big else joined
            if (isFromMe) {
                RoundedCornerShape(topStart = big, topEnd = senderTop, bottomEnd = senderBottom, bottomStart = big)
            } else {
                RoundedCornerShape(topStart = senderTop, topEnd = big, bottomEnd = big, bottomStart = senderBottom)
            }
        }

        com.wa.beastclient.ui.theme.WuppBubbleStyle.LEAF -> {
            val big = maxOf(r, 18.dp)
            val small = 4.dp
            if (isFromMe) {
                RoundedCornerShape(topStart = big, topEnd = small, bottomEnd = big, bottomStart = small)
            } else {
                RoundedCornerShape(topStart = small, topEnd = big, bottomEnd = small, bottomStart = big)
            }
        }

        com.wa.beastclient.ui.theme.WuppBubbleStyle.SQUARE -> RoundedCornerShape(3.dp)

        com.wa.beastclient.ui.theme.WuppBubbleStyle.OUTLINE -> RoundedCornerShape(r)
    }
}
