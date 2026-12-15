package com.wa.beastclient.ui.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.motion.isSettledOnScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Dims a base screen (like Home) slightly while another screen slides over it, and clears the dim
 * 1:1 with the finger during predictive back (Part C3 N1/N2/N3).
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
                    WuppMotion.orNone(WuppMotion.gesturePopSpec(), reducedMotion)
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
 * Transition chrome for a pushed screen (Chat, Contact Info):
 * - During N1 push and N2 back-button pop: draws a crisp 1 dp leading-edge hairline.
 * - During N3 predictive back swipe: clips the shrinking card to smooth rounded corners on the GPU
 *   in exact lockstep with Navigation 3's SeekableTransitionState (zero recompositions per frame).
 *
 * Passively reads [LocalNavigationEventDispatcherOwner]'s transitionState without registering a
 * competing back handler, so Navigation 3 stays the single owner of back gestures (#661 safe).
 */
@Composable
fun Modifier.navPushedScreenChrome(
    transition: Transition<EnterExitState>,
    isRtl: Boolean,
    reducedMotion: Boolean
): Modifier {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    val isBackGestureInProgress = remember(transition) { mutableStateOf(false) }
    val predictiveExitLatched = remember(transition) { mutableStateOf(false) }

    LaunchedEffect(dispatcher, transition) {
        if (dispatcher == null) return@LaunchedEffect
        dispatcher.transitionState
            .map { it is NavigationEventTransitionState.InProgress }
            .distinctUntilChanged()
            .collect { isBackGestureInProgress.value = it }
    }

    LaunchedEffect(transition) {
        snapshotFlow {
            val exiting = transition.targetState == EnterExitState.PostExit ||
                transition.currentState == EnterExitState.PostExit
            Triple(isBackGestureInProgress.value, exiting, transition.isSettledOnScreen())
        }.collect { (inProgress, exiting, settled) ->
            if (inProgress && exiting) {
                predictiveExitLatched.value = true
            } else if (!inProgress && settled) {
                predictiveExitLatched.value = false
            }
        }
    }

    val exitProgressState = transition.animateFloat(
        transitionSpec = { WuppMotion.orNone(WuppMotion.gesturePopSpec(), reducedMotion) },
        label = "nav_predictive_back_exit_progress"
    ) { state ->
        if (state == EnterExitState.PostExit) 1f else 0f
    }

    return this
        .graphicsLayer {
            val progress = if (predictiveExitLatched.value) exitProgressState.value else 0f
            val cornerFraction = WuppMotion.predictiveBackCornerFraction(progress, reducedMotion)
            if (cornerFraction > 0.001f) {
                shape = RoundedCornerShape(WuppMotion.PREDICTIVE_BACK_CORNER_RADIUS * cornerFraction)
                clip = true
            } else {
                shape = RectangleShape
                clip = false
            }
        }
        .navLeadingEdgeDivider(
            isTransitioning = { !transition.isSettledOnScreen() && !predictiveExitLatched.value },
            isRtl = isRtl,
            reducedMotion = reducedMotion
        )
}

/**
 * Draws a crisp leading-edge hairline on a sliding screen (left in LTR, right in Arabic RTL) while
 * [isTransitioning] is true, giving clear depth separation over the dimmed screen underneath
 * without drawing anything once settled (Part C3 N1/N2).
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
