package com.wa.beastclient.ui.components

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.motion.WuppMotion

/**
 * Three dots that rise and fall in turn, shown next to "typing…" in the chat header.
 * Drawn in code so the app ships no third-party animation file for it. The dots
 * hold still when Reduce motion is on in Wupp or animations are off in Android.
 * They sit beside visible text, so they stay out of the accessibility tree.
 */
@Composable
fun TypingDots(
    color: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val reducedMotion = remember(appearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, appearance)
    }
    // Still while its screen is covered by another one: an endless animation nobody sees costs battery.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (reducedMotion || !lifecycleState.isAtLeast(Lifecycle.State.STARTED)) {
        Canvas(modifier = modifier) {
            val radius = size.minDimension * 0.11f
            val gap = size.width / 4f
            repeat(3) { index ->
                drawCircle(color = color, radius = radius, center = Offset(gap * (index + 1), size.height / 2f))
            }
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phases = List(3) { index ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = WuppMotion.TYPING_DOT_MS),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset(index * WuppMotion.TYPING_DOT_STAGGER_MS)
            ),
            label = "typing_dot_$index"
        )
    }
    val p0 by phases[0]
    val p1 by phases[1]
    val p2 by phases[2]

    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.11f
        val gap = size.width / 4f
        val midY = size.height / 2f
        val lift = size.height * 0.18f
        listOf(p0, p1, p2).forEachIndexed { index, phase ->
            drawCircle(
                color = color.copy(alpha = 0.55f + 0.45f * phase),
                radius = radius,
                center = Offset(gap * (index + 1), midY - lift * phase)
            )
        }
    }
}
