package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WaColors

/**
 * One step of the blur. It appears between [from] and [to], where 0 is the outer end of the fade
 * and 1 is where the blur is complete.
 */
internal class BlurStep(val radius: Dp, val saturation: Float, val from: Float, val to: Float)

/**
 * Each step is about three times as strong as the one before and takes over while that one is
 * still coming in. One blur that only fades in would show sharp text through a haze.
 */
internal val SoftEdgeSteps = listOf(
    BlurStep(radius = 2.5.dp, saturation = 1.15f, from = 0f, to = 0.42f),
    BlurStep(radius = 8.dp, saturation = 1.4f, from = 0.2f, to = 0.7f),
    BlurStep(radius = 24.dp, saturation = 1.8f, from = 0.48f, to = 1f)
)

/** Tint over the full blur. The chat's name and status line sit right on this. */
internal const val SOFT_EDGE_TINT_DARK = 0.66f
internal const val SOFT_EDGE_TINT_LIGHT = 0.72f

/**
 * The second line of a header: a status in gray, or in green while it's [active] ("online",
 * "typing…"). Plain gray and green get lost on glass once a bright photo is behind them.
 */
internal fun headerStatusColor(colors: WaColors, onGlass: Boolean, active: Boolean = false): Color = when {
    active && onGlass -> lerp(colors.brightGreen, colors.textPrimary, 0.7f)
    active -> colors.brightGreen
    onGlass -> colors.textPrimary.copy(alpha = 0.92f)
    else -> colors.textSecondary
}

/** Eases in and out, so neither end of the fade shows as a line. */
internal fun softEdgeCurve(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private const val CURVE_SAMPLES = 12

/**
 * Gradient stops for something that comes in between [from] and [to] (as in [BlurStep]), drawn in
 * a box that covers [start] to [end] of the fade. [end] may go past 1, into the full blur.
 */
internal fun softEdgeStops(from: Float, to: Float, start: Float, end: Float): List<Pair<Float, Float>> {
    val length = end - start
    if (length <= 0f || to <= from) return listOf(0f to 1f, 1f to 1f)
    return (0..CURVE_SAMPLES).map { i ->
        val part = i / CURVE_SAMPLES.toFloat()
        ((from + (to - from) * part - start) / length).coerceIn(0f, 1f) to softEdgeCurve(part)
    }
}

/**
 * Space between the edge of the screen and something that ends at [end] of the fade. Rounding can
 * leave it a hair under zero, and a negative padding crashes.
 */
internal fun softEdgeInset(full: Dp, fade: Dp, end: Float): Dp = (full + fade - fade * end).coerceAtLeast(0.dp)

/**
 * The blur behind a floating header ([atTop]) or message bar. What scrolls under it gets softer
 * and softer over [fade] until it's fully blurred, and its colors shine through all the way to
 * the edge of the screen. There is no line where it starts.
 *
 * Only for a live backdrop. Without blur, sharp text would sit behind the header's own text, so
 * use [scrollEdgeFade] there.
 */
@Composable
private fun SoftGlassEdge(
    backdropState: WuppBackdropState,
    atTop: Boolean,
    /** How much of the screen's edge is under full blur. */
    full: Dp,
    fade: Dp,
    modifier: Modifier = Modifier
) {
    if (!backdropState.live || fade <= 0.dp) return
    val colors = LocalWaColors.current
    val tint = resolveChromeBarTintColor(colors)
    val tintAlpha = if (colors.isDark) SOFT_EDGE_TINT_DARK else SOFT_EDGE_TINT_LIGHT
    val edgeAt = (full + fade) / fade
    Box(modifier = modifier.fillMaxWidth().height(full + fade)) {
        SoftEdgeSteps.forEachIndexed { i, step ->
            // A step stops where the next one covers it, so no blur is drawn that nobody sees.
            val end = SoftEdgeSteps.getOrNull(i + 1)?.to ?: edgeAt
            val outer = fade * step.from
            val inner = softEdgeInset(full, fade, end)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (atTop) inner else outer,
                        bottom = if (atTop) outer else inner
                    )
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = softEdgeBrush(Color.Black, 1f, step.from, step.to, step.from, end, atTop),
                            blendMode = BlendMode.DstIn
                        )
                    }
                    .drawPlainBackdrop(
                        backdrop = backdropState.backdrop,
                        shape = { RectangleShape },
                        effects = {
                            // Blur first. Coming second it also reads past the edge of the screen,
                            // where there's nothing, and sharp outlines show through there.
                            blur(step.radius.toPx())
                            colorControls(saturation = step.saturation)
                        }
                    )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(softEdgeBrush(tint, tintAlpha, 0f, 1f, 0f, edgeAt, atTop)) }
        )
    }
}

/** How far below a header the blur reaches, and how much of the header it needs to be complete. */
internal val HeaderFadeBelow = 56.dp
private val HeaderFadeInside = 12.dp

/** The same above a message bar. Most of that fade is behind the bar, so the newest message stays sharp. */
private val BarFadeAbove = 12.dp
private val BarFadeInside = 48.dp

/** [SoftGlassEdge] behind a header that's [height] tall, status bar included. */
@Composable
fun SoftGlassHeaderEdge(backdropState: WuppBackdropState, height: Dp, modifier: Modifier = Modifier) {
    SoftGlassEdge(
        backdropState = backdropState,
        atTop = true,
        full = (height - HeaderFadeInside).coerceAtLeast(0.dp),
        fade = HeaderFadeBelow + HeaderFadeInside,
        modifier = modifier
    )
}

/**
 * [SoftGlassEdge] behind a bottom bar that's [height] tall. It runs on [below] the bar, so the
 * phone's own navigation bar sits on the same blur.
 */
@Composable
fun SoftGlassBarEdge(backdropState: WuppBackdropState, height: Dp, below: Dp, modifier: Modifier = Modifier) {
    SoftGlassEdge(
        backdropState = backdropState,
        atTop = false,
        full = (height - BarFadeInside).coerceAtLeast(0.dp) + below,
        fade = BarFadeAbove + BarFadeInside,
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            layout(placeable.width, (placeable.height - below.roundToPx()).coerceAtLeast(0)) { placeable.place(0, 0) }
        }
    )
}

private fun softEdgeBrush(
    color: Color,
    alpha: Float,
    from: Float,
    to: Float,
    start: Float,
    end: Float,
    atTop: Boolean
): Brush {
    val stops = softEdgeStops(from, to, start, end).map { (at, amount) -> at to color.copy(alpha = alpha * amount) }
    // The fade is measured from its outer end, which is the bottom of a header.
    val downward = if (atTop) stops.map { (at, c) -> (1f - at) to c }.reversed() else stops
    return Brush.verticalGradient(*downward.toTypedArray())
}
