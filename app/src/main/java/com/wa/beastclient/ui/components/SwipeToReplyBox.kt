package com.wa.beastclient.ui.components

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.motion.GESTURE_FLING_VELOCITY_DP_PER_SEC
import com.wa.beastclient.ui.motion.applyRubberBandDrag
import com.wa.beastclient.ui.motion.settleGesture
import com.wa.beastclient.ui.theme.LocalWaColors
import kotlinx.coroutines.launch

/**
 * Swipe a message toward the middle of the screen to reply (Part C2.1 / T7):
 * - Follows the finger 1:1 up to the reply threshold, then adds gentle resistance.
 * - Plays a haptic tick at the threshold (or on a fast forward flick).
 * - Settles back with [com.wa.beastclient.ui.motion.WuppMotion.springGesture] carrying the
 *   finger's release velocity, and can be re-grabbed mid-spring.
 * - Mirrored for right-to-left languages and uses GPU-only `graphicsLayer` translation.
 */
@Composable
fun SwipeToReplyBox(
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsState()
    val reducedMotion = remember(appearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, appearance)
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { SWIPE_REPLY_THRESHOLD_DP.dp.toPx() }
    val maxDragPx = with(density) { SWIPE_REPLY_MAX_DP.dp.toPx() }
    val flingVelocityPx = with(density) { GESTURE_FLING_VELOCITY_DP_PER_SEC.dp.toPx() }
    // Finger moving right is "forward" in left-to-right languages, left in Arabic.
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    val offsetX = remember { Animatable(0f) }
    var triggered by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .pointerInput(forward, thresholdPx, maxDragPx, reducedMotion) {
                val velocityTracker = VelocityTracker()
                var dragOffset = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragOffset = offsetX.value
                        triggered = dragOffset >= thresholdPx
                        velocityTracker.resetTracking()
                        scope.launch { offsetX.stop() }
                    },
                    onDragEnd = {
                        val forwardVelocity = velocityTracker.calculateVelocity().x * forward
                        val commit = triggered || shouldCommitSwipeReply(
                            offsetPx = dragOffset,
                            thresholdPx = thresholdPx,
                            forwardVelocityPx = forwardVelocity,
                            flingVelocityPx = flingVelocityPx
                        )
                        if (commit) {
                            if (!triggered) {
                                haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            }
                            onReply()
                        }
                        triggered = false
                        scope.launch { offsetX.settleGesture(0f, forwardVelocity, reducedMotion) }
                    },
                    onDragCancel = {
                        triggered = false
                        scope.launch { offsetX.settleGesture(0f, 0f, reducedMotion) }
                    }
                ) { change, dragAmount ->
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val forwardDrag = dragAmount * forward
                    if (dragOffset > 0f || forwardDrag > 0f) {
                        change.consume()
                        dragOffset = swipeReplyNextOffset(dragOffset, forwardDrag, thresholdPx, maxDragPx)
                        val target = dragOffset
                        scope.launch { offsetX.snapTo(target) }
                        if (!triggered && target >= thresholdPx) {
                            triggered = true
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        }
                    }
                }
            }
    ) {
        // Always composed; only its drawing changes while dragging.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp)
                .size(34.dp)
                .graphicsLayer {
                    val progress = (offsetX.value / thresholdPx).coerceIn(0f, 1f)
                    val shown = if (progress > 0.05f) progress else 0f
                    alpha = shown
                    scaleX = 0.6f + 0.4f * shown
                    scaleY = scaleX
                }
                .background(colors.elevatedBar.copy(alpha = 0.9f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Reply,
                contentDescription = appString(R.string.ui_full_screen_media_viewer_reply),
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        Box(modifier = Modifier.graphicsLayer { translationX = offsetX.value * forward }) {
            content()
        }
    }
}

internal const val SWIPE_REPLY_THRESHOLD_DP = 64
internal const val SWIPE_REPLY_MAX_DP = 88

/** Resistance applied only past the reply threshold so the bubble follows 1:1 up to threshold. */
internal const val SWIPE_REPLY_OVERSHOOT_RESISTANCE = 0.35f

/** Minimum fraction of threshold needed for a fast forward flick to still commit a reply. */
internal const val SWIPE_REPLY_FLING_MIN_FRACTION = 0.45f

/** Next row offset (always >= 0, in the "forward" direction) after the finger moved [forwardDragPx]. */
internal fun swipeReplyNextOffset(
    currentPx: Float,
    forwardDragPx: Float,
    thresholdPx: Float,
    maxPx: Float
): Float = applyRubberBandDrag(
    currentPx = currentPx,
    deltaPx = forwardDragPx,
    thresholdPx = thresholdPx,
    maxPx = maxPx,
    pastThresholdResistance = SWIPE_REPLY_OVERSHOOT_RESISTANCE
)

/** True when the release position or forward flick velocity should trigger a reply. */
internal fun shouldCommitSwipeReply(
    offsetPx: Float,
    thresholdPx: Float,
    forwardVelocityPx: Float,
    flingVelocityPx: Float
): Boolean = offsetPx >= thresholdPx ||
    (offsetPx >= thresholdPx * SWIPE_REPLY_FLING_MIN_FRACTION && forwardVelocityPx >= flingVelocityPx)
