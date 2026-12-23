package com.wa.beastclient.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.Shadow
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.LocalWuppSmoothMode
import com.wa.beastclient.ui.theme.contrastingContentColor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val TrackWidth = 56.dp
private val TrackHeight = 28.dp
private val ThumbWidth = 34.dp
private val ThumbHeight = 24.dp
private val ThumbInset = 2.dp

/** An accent this light would hide a white thumb, so the thumb turns dark on it. */
private const val LIGHT_ACCENT_LUMINANCE = 0.72f

internal fun switchThumbOn(accent: Color): Color =
    if (accent.luminance() > LIGHT_ACCENT_LUMINANCE) accent.contrastingContentColor() else Color.White

/** Which side a dragged thumb settles on. */
internal fun switchSettlesOn(position: Float): Boolean = position > 0.5f

/**
 * The app's switch: a wide white thumb in a colored track that turns to clear glass while your
 * finger is on it. Tap it or slide it. Classic mode keeps the Material switch.
 * Adapted from the toggle sample in AndroidLiquidGlass (Apache-2.0).
 *
 * With [onCheckedChange] null the switch only shows the state, for rows that are clickable
 * themselves.
 */
@Composable
fun WuppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = LocalWaColors.current.accentGreen
) {
    if (LocalWuppClassicUi.current) {
        ClassicSwitch(checked, onCheckedChange, modifier, enabled, accent)
        return
    }
    val colors = LocalWaColors.current
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestChecked by rememberUpdatedState(checked)
    val latestOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val travelPx = with(LocalDensity.current) { (TrackWidth - ThumbWidth - ThumbInset * 2).toPx() }

    val position = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked, reducedMotion) {
        position.animateTo(if (checked) 1f else 0f, WuppMotion.orNone(WuppMotion.springGesture(), reducedMotion))
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val held = animateFloatAsState(
        targetValue = if (enabled && (pressed || dragged)) 1f else 0f,
        animationSpec = WuppMotion.orNone(WuppMotion.springPop(), reducedMotion),
        label = "switch_held"
    )
    // Only a held thumb is glass, so a page full of idle switches costs nothing extra.
    val canRefract = isRenderEffectSupported() && !LocalWuppSmoothMode.current && !reducedMotion
    val glassThumb by remember(canRefract) { derivedStateOf { canRefract && held.value > 0.02f } }
    val trackBackdrop = rememberLayerBackdrop()

    val trackOff = if (colors.isDark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.14f)
    val thumbOn = switchThumbOn(accent)

    val touch = if (onCheckedChange != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .draggable(
                state = rememberDraggableState { delta ->
                    val step = (if (isRtl) -delta else delta) / travelPx
                    scope.launch { position.snapTo((position.value + step).coerceIn(0f, 1f)) }
                },
                orientation = Orientation.Horizontal,
                enabled = enabled,
                interactionSource = interactionSource,
                onDragStopped = {
                    val wanted = switchSettlesOn(position.value)
                    if (wanted != latestChecked) latestOnCheckedChange?.invoke(wanted)
                    // The setting may refuse, or need a moment: rest on what it really is.
                    withFrameNanos { }
                    withFrameNanos { }
                    position.animateTo(
                        if (latestChecked) 1f else 0f,
                        WuppMotion.orNone(WuppMotion.springGesture(), reducedMotion)
                    )
                }
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(touch)
            .wrapContentSize(Alignment.Center)
            .requiredSize(TrackWidth, TrackHeight)
            .alpha(if (enabled) 1f else 0.42f),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(if (glassThumb) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .clip(CircleShape)
                .drawBehind { drawRect(lerp(trackOff, accent, position.value.coerceIn(0f, 1f))) }
        )
        Box(
            modifier = Modifier
                .offset { IntOffset((ThumbInset.toPx() + travelPx * position.value).roundToInt(), 0) }
                .size(ThumbWidth, ThumbHeight)
                .graphicsLayer {
                    val grow = 1f + THUMB_GROWTH * held.value
                    scaleX = grow
                    scaleY = grow
                }
                .then(
                    if (glassThumb) {
                        Modifier.drawBackdrop(
                            backdrop = trackBackdrop,
                            shape = { CircleShape },
                            effects = {
                                lens(refractionHeight = 5.dp.toPx(), refractionAmount = 10.dp.toPx(), depthEffect = true)
                            },
                            highlight = { Highlight(width = 0.6.dp, alpha = 0.9f, style = HighlightStyle.Default) },
                            shadow = { Shadow(radius = 5.dp, color = Color.Black.copy(alpha = 0.18f)) },
                            onDrawSurface = {
                                val body = lerp(Color.White, thumbOn, position.value.coerceIn(0f, 1f))
                                drawRect(body.copy(alpha = (1f - held.value * 0.72f).coerceIn(0f, 1f)))
                            }
                        )
                    } else {
                        Modifier
                            .shadow(elevation = 2.dp, shape = CircleShape)
                            .drawBehind { drawRect(lerp(Color.White, thumbOn, position.value.coerceIn(0f, 1f))) }
                    }
                )
        )
    }
}

private const val THUMB_GROWTH = 0.22f

@Composable
private fun ClassicSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    accent: Color
) {
    val colors = LocalWaColors.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = accent.contrastingContentColor(),
            checkedTrackColor = accent,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = if (colors.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
            uncheckedBorderColor = colors.textSecondary.copy(alpha = 0.7f),
            disabledCheckedTrackColor = accent.copy(alpha = 0.4f),
            disabledCheckedThumbColor = accent.contrastingContentColor().copy(alpha = 0.8f),
            disabledUncheckedThumbColor = colors.textSecondary.copy(alpha = 0.5f),
            disabledUncheckedTrackColor = Color.Transparent,
            disabledUncheckedBorderColor = colors.textSecondary.copy(alpha = 0.35f)
        )
    )
}

/** The app's slider: a thin line with the same white thumb as [WuppSwitch]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WuppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    accent: Color = LocalWaColors.current.accentGreen
) {
    val colors = LocalWaColors.current
    val sliderColors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = colors.pillInactiveBg
    )
    if (LocalWuppClassicUi.current) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            colors = sliderColors
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val held = animateFloatAsState(
        targetValue = if (enabled && (pressed || dragged)) 1f else 0f,
        animationSpec = WuppMotion.orNone(WuppMotion.springPop(), rememberReducedMotion()),
        label = "slider_held"
    )
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = sliderColors,
        interactionSource = interactionSource,
        thumb = {
            Box(
                modifier = Modifier
                    .size(ThumbWidth, ThumbHeight)
                    .graphicsLayer {
                        val grow = 1f + THUMB_GROWTH * held.value
                        scaleX = grow
                        scaleY = grow
                    }
                    .shadow(elevation = 3.dp, shape = CircleShape)
                    .background(Color.White)
            )
        },
        track = { trackState ->
            SliderDefaults.Track(
                sliderState = trackState,
                modifier = Modifier.height(6.dp),
                enabled = enabled,
                colors = sliderColors,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp
            )
        }
    )
}
