package com.wa.beastclient.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D

/**
 * Shared gesture physics for "The finger wins" (Part C2, rules 1, 2, 6, 8):
 * - Everything you drag follows the finger 1:1 (with soft rubber-band resistance only past a
 *   bounded trigger threshold).
 * - On release, it settles with [WuppMotion.springGesture] carrying the finger's release velocity,
 *   or snaps immediately when "Remove animations" is on.
 */

/** Minimum flick speed (dp/s) that counts as an intentional fling on release. */
internal const val GESTURE_FLING_VELOCITY_DP_PER_SEC = 550f

/** How far ahead (seconds) release velocity projects a dragged item to pick its landing slot. */
internal const val GESTURE_PROJECTION_SECONDS = 0.14f

/**
 * Settles an [Animatable] to [targetValue] using [WuppMotion.springGesture] and the finger's
 * release velocity ([velocityPxPerSec]). When [reducedMotion] is enabled, snaps immediately.
 */
suspend fun Animatable<Float, AnimationVector1D>.settleGesture(
    targetValue: Float,
    velocityPxPerSec: Float = 0f,
    reducedMotion: Boolean = false
) {
    animateTo(
        targetValue = targetValue,
        animationSpec = WuppMotion.orNone(WuppMotion.springGesture(), reducedMotion),
        initialVelocity = if (reducedMotion) 0f else velocityPxPerSec
    )
}

/**
 * Projects where a dragged element is headed based on its release velocity, so a quick flick
 * lands in the corner or tab you threw it toward instead of snapping back.
 */
fun projectGesturePosition(
    positionPx: Float,
    velocityPxPerSec: Float,
    projectionSec: Float = GESTURE_PROJECTION_SECONDS
): Float = positionPx + velocityPxPerSec * projectionSec

/**
 * Computes the next drag offset for a one-way threshold gesture (like swipe-to-reply):
 * - Follows the finger **1:1** from `0` up to [thresholdPx].
 * - Applies gentle rubber-band [pastThresholdResistance] only beyond [thresholdPx] up to [maxPx].
 * - Always follows **1:1** when pulling back toward `0` so cancelling feels instant.
 */
fun applyRubberBandDrag(
    currentPx: Float,
    deltaPx: Float,
    thresholdPx: Float,
    maxPx: Float,
    pastThresholdResistance: Float = 0.35f
): Float {
    val safeThreshold = thresholdPx.coerceIn(0f, maxPx)
    if (deltaPx <= 0f) {
        return (currentPx + deltaPx).coerceIn(0f, maxPx)
    }
    if (currentPx >= safeThreshold) {
        return (currentPx + deltaPx * pastThresholdResistance).coerceIn(0f, maxPx)
    }
    val roomBeforeThreshold = safeThreshold - currentPx
    return if (deltaPx <= roomBeforeThreshold) {
        (currentPx + deltaPx).coerceIn(0f, maxPx)
    } else {
        val overshoot = deltaPx - roomBeforeThreshold
        (safeThreshold + overshoot * pastThresholdResistance).coerceIn(0f, maxPx)
    }
}

/**
 * Scales a predictive-back swipe ([backProgress] in `0..1`) down from whatever [startOpenProgress]
 * the viewer was currently at when interrupted, so swiping back mid-open never jumps to `1f`.
 */
fun interruptibleBackProgress(startOpenProgress: Float, backProgress: Float): Float =
    (startOpenProgress.coerceIn(0f, 1f) * (1f - backProgress.coerceIn(0f, 1f))).coerceIn(0f, 1f)
