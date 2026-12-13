package com.wa.beastclient.ui.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wa.beastclient.ui.motion.WuppMotion

/**
 * Dims a base screen (like Home) slightly while another screen slides over it, and clears the dim
 * 1:1 with the finger during predictive back (Part C3 N1).
 *
 * Uses a single GPU `drawRect` instead of `fadeOut` so live glass blur is never forced into a
 * second offscreen render pass, and reads the animated state inside `drawWithContent` so the
 * screen underneath never recomposes during the slide.
 */
@Composable
fun Modifier.navUnderneathDim(
    transition: Transition<EnterExitState>,
    reducedMotion: Boolean
): Modifier {
    val dimAlphaState = transition.animateFloat(
        transitionSpec = {
            when {
                EnterExitState.Visible isTransitioningTo EnterExitState.PostExit ->
                    WuppMotion.orNone(WuppMotion.screenSpec(), reducedMotion)
                else ->
                    WuppMotion.orNone(WuppMotion.gestureScreenSpec(), reducedMotion)
            }
        },
        label = "nav_underneath_dim"
    ) { state ->
        WuppMotion.underneathDimAlpha(state, reducedMotion)
    }
    return this.drawWithContent {
        drawContent()
        val alpha = dimAlphaState.value
        if (alpha > 0.001f) {
            drawRect(color = Color.Black.copy(alpha = alpha))
        }
    }
}

/**
 * Draws a crisp leading-edge hairline on a sliding screen (left in LTR, right in Arabic RTL) while
 * [isTransitioning] is true, giving clear depth separation over the dimmed screen underneath
 * without drawing anything once settled (Part C3 N1).
 */
fun Modifier.navLeadingEdgeDivider(
    isTransitioning: () -> Boolean,
    isRtl: Boolean,
    reducedMotion: Boolean
): Modifier = this.drawWithContent {
    drawContent()
    val alpha = WuppMotion.edgeDividerAlpha(isTransitioning(), reducedMotion)
    if (alpha > 0.001f) {
        val strokePx = 1.dp.toPx()
        val leftX = if (isRtl) size.width - strokePx else 0f
        drawRect(
            color = Color.Black.copy(alpha = alpha),
            topLeft = Offset(leftX, 0f),
            size = Size(strokePx, size.height)
        )
    }
}
