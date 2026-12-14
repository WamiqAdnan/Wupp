package com.wa.beastclient.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import kotlinx.coroutines.CancellationException
import kotlin.math.max

/*
 * Hold the mic to record, like WhatsApp (Part D4.6, K6-K8):
 * - hold: recording starts, the mic grows under your finger, a lock pill rises above it
 * - let go: the voice message is sent
 * - slide toward the start edge: cancelled (the recording is thrown away)
 * - slide up: locked, so you can let go and keep talking (the hands-free card takes over)
 * - a quick tap only shows "Hold to record, release to send"
 */

/** How long the finger has to stay down before recording starts. Shorter is a tap. */
internal const val VOICE_HOLD_START_MS = 180L

/** A hold shorter than this is thrown away instead of sent, with the tip shown. */
internal const val VOICE_HOLD_MIN_SEND_MS = 700L

/** How long the "Hold to record" tip stays up after a tap. */
internal const val VOICE_HOLD_TIP_MS = 1_800L

/** How far you slide up to lock the recording. */
internal val VoiceHoldLockDistance: Dp = 80.dp

/** What a drag during a hold has done so far. */
internal enum class VoiceHoldDrag { NONE, CANCEL, LOCK }

/** How a hold ended. */
internal enum class VoiceHoldEnd {
    /** The finger came up: send it (if it was long enough). */
    RELEASE,
    /** Slid toward the start edge far enough: throw it away. */
    CANCEL,
    /** Slid up far enough: keep recording hands-free. */
    LOCK,
    /** The mic left the screen mid-hold (chat closed): throw it away. */
    ABORT
}

/** Distance slid toward the start edge (left, or right in right-to-left languages), never negative. */
internal fun voiceHoldStartwardPx(dx: Float, isRtl: Boolean): Float = if (isRtl) max(0f, dx) else max(0f, -dx)

/** Distance slid up, never negative. */
internal fun voiceHoldUpwardPx(dy: Float): Float = max(0f, -dy)

/** Slide-to-cancel distance: about a third of the screen, kept between 100 and 180 dp. */
internal fun voiceHoldCancelDistancePx(screenWidthPx: Float, density: Float): Float =
    (screenWidthPx * 0.35f).coerceIn(100f * density, 180f * density)

/**
 * Lock wins when you've slid up more than sideways; cancel needs the full sideways distance.
 * Only one can happen, so a diagonal slide can't both lock and cancel.
 */
internal fun resolveVoiceHoldDrag(dx: Float, dy: Float, isRtl: Boolean, cancelPx: Float, lockPx: Float): VoiceHoldDrag {
    val up = voiceHoldUpwardPx(dy)
    val side = voiceHoldStartwardPx(dx, isRtl)
    return when {
        up >= lockPx && up >= side -> VoiceHoldDrag.LOCK
        side >= cancelPx -> VoiceHoldDrag.CANCEL
        up >= lockPx -> VoiceHoldDrag.LOCK
        else -> VoiceHoldDrag.NONE
    }
}

/** A hold this long gets sent; anything shorter was probably a slip. */
internal fun shouldSendHeldVoice(heldMs: Long): Boolean = heldMs >= VOICE_HOLD_MIN_SEND_MS

/** What the screen does at each step of a hold. Built fresh each composition, so it never goes stale. */
internal class VoiceHoldHandlers(
    /** A quick tap. */
    val onTap: () -> Unit,
    /** The hold began. Return false if recording couldn't start (no mic permission, a guard dialog). */
    val onHoldStart: () -> Boolean,
    /** The hold ended; [heldMs] is how long recording ran. */
    val onHoldEnd: (end: VoiceHoldEnd, heldMs: Long) -> Unit
)

/** Where the finger is during a hold, and whether the tip is up. */
@Stable
internal class VoiceHoldState {
    /** The finger is down and recording. */
    var holding by mutableStateOf(false)
        private set

    /**
     * Let go or cancelled, and the recording is stopping. Keeps the hands-free card from
     * flashing for a frame while the "recording" flag catches up.
     */
    var settling by mutableStateOf(false)

    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    var tipVisible by mutableStateOf(false)
    internal var startedAtMs: Long = 0L
        private set

    fun begin(nowMs: Long) {
        holding = true
        settling = false
        dx = 0f
        dy = 0f
        startedAtMs = nowMs
    }

    fun finish(keepsRecording: Boolean) {
        holding = false
        settling = !keepsRecording
        dx = 0f
        dy = 0f
    }
}

/**
 * The mic's touch handling: tap, hold, slide to cancel, slide up to lock. Pointer positions are
 * physical pixels, so [isRtl] flips which way "toward the start" is.
 */
internal fun Modifier.voiceHoldGesture(
    state: VoiceHoldState,
    enabled: Boolean,
    isRtl: Boolean,
    cancelDistancePx: Float,
    lockDistancePx: Float,
    interactionSource: MutableInteractionSource,
    handlers: () -> VoiceHoldHandlers
): Modifier = if (!enabled) this else pointerInput(state, isRtl, cancelDistancePx, lockDistancePx) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        val press = PressInteraction.Press(down.position)
        interactionSource.tryEmit(press)

        // A quick tap, or the start of a hold.
        var tapped = false
        var lost = false
        withTimeoutOrNull(VOICE_HOLD_START_MS) {
            while (!tapped && !lost) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                when {
                    change == null -> lost = true
                    change.changedToUp() -> {
                        change.consume()
                        tapped = true
                    }
                    else -> change.consume()
                }
            }
        }
        if (tapped || lost) {
            interactionSource.tryEmit(PressInteraction.Release(press))
            if (tapped) handlers().onTap()
            return@awaitEachGesture
        }

        state.begin(System.currentTimeMillis())
        if (!handlers().onHoldStart()) {
            state.finish(keepsRecording = false)
            state.settling = false
            interactionSource.tryEmit(PressInteraction.Release(press))
            return@awaitEachGesture
        }

        var end = VoiceHoldEnd.RELEASE
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || change.changedToUp() || !change.pressed) {
                    change?.consume()
                    end = VoiceHoldEnd.RELEASE
                    break
                }
                change.consume()
                val delta = change.position - down.position
                state.dx = delta.x
                state.dy = delta.y
                when (resolveVoiceHoldDrag(delta.x, delta.y, isRtl, cancelDistancePx, lockDistancePx)) {
                    VoiceHoldDrag.CANCEL -> {
                        end = VoiceHoldEnd.CANCEL
                        break
                    }
                    VoiceHoldDrag.LOCK -> {
                        end = VoiceHoldEnd.LOCK
                        break
                    }
                    VoiceHoldDrag.NONE -> Unit
                }
            }
        } catch (e: CancellationException) {
            end = VoiceHoldEnd.ABORT
            throw e
        } finally {
            val heldMs = System.currentTimeMillis() - state.startedAtMs
            state.finish(keepsRecording = end == VoiceHoldEnd.LOCK)
            interactionSource.tryEmit(PressInteraction.Release(press))
            handlers().onHoldEnd(end, heldMs)
        }
    }
}

/**
 * Covers the message field while you hold: blinking mic, timer, and "Slide to cancel" that drifts
 * toward the start edge with your finger and fades as you get close to cancelling.
 */
@Composable
internal fun VoiceHoldStrip(
    state: VoiceHoldState,
    elapsedSec: Int,
    isRtl: Boolean,
    cancelDistancePx: Float,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val loops = rememberInfiniteTransition(label = "voice_hold_strip")
    val dotAlpha by loops.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = WuppMotion.RECORDING_DOT_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_hold_dot"
    )
    val nudge by loops.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = WuppMotion.HINT_LOOP_MS, easing = WuppMotion.StandardEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_hold_nudge"
    )
    val nudgePx = with(LocalDensity.current) { 6.dp.toPx() }
    // -1 moves toward the start edge in physical pixels.
    val startward = if (isRtl) 1f else -1f
    Row(
        modifier = modifier.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            tint = colors.antiDeleteRed,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { alpha = dotAlpha }
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "%d:%02d".format(elapsedSec / 60, elapsedSec % 60),
            color = colors.textPrimary,
            fontSize = WuppTextSize.Title,
            fontFamily = LocalWaMonoFamily.current
        )
        Spacer(modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.graphicsLayer {
                val progress = (voiceHoldStartwardPx(state.dx, isRtl) / cancelDistancePx).coerceIn(0f, 1f)
                alpha = 1f - progress
                translationX = startward * (progress * cancelDistancePx * 0.5f + nudge * nudgePx * (1f - progress))
            }
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = stringResource(R.string.voice_hold_slide_to_cancel),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
    }
}

/**
 * Drawn inside the mic button while you hold, spilling outside it: the big mic that follows your
 * finger, and the lock pill above it. Takes no room of its own, so nothing else moves.
 */
@Composable
internal fun VoiceHoldMicOverlay(
    state: VoiceHoldState,
    isRtl: Boolean,
    cancelDistancePx: Float,
    lockDistancePx: Float
) {
    val colors = LocalWaColors.current
    val grow = remember { Animatable(0.5f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, WuppMotion.springPop()) }
    val bob = rememberInfiniteTransition(label = "voice_hold_lock")
    val bobFraction by bob.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = WuppMotion.HINT_LOOP_MS, easing = WuppMotion.StandardEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_hold_lock_bob"
    )
    val density = LocalDensity.current
    val bobPx = with(density) { 5.dp.toPx() }
    val pillLiftPx = with(density) { 96.dp.toPx() }
    val startward = if (isRtl) 1f else -1f
    val sideOf = { voiceHoldStartwardPx(state.dx, isRtl).coerceAtMost(cancelDistancePx) }
    val upOf = { voiceHoldUpwardPx(state.dy).coerceAtMost(lockDistancePx) }

    // The lock pill: rises a little as you slide up, fades as you slide toward cancel.
    Box(
        modifier = Modifier
            .requiredSize(width = 42.dp, height = 96.dp)
            .graphicsLayer {
                val up = upOf()
                val side = sideOf()
                translationY = -pillLiftPx - up * 0.35f
                alpha = (1f - side / cancelDistancePx * 1.6f).coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(WuppRadius.XLarge))
            .background(colors.elevatedBar)
            .border(1.dp, colors.textSecondary.copy(alpha = 0.2f), RoundedCornerShape(WuppRadius.XLarge)),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(top = 12.dp)
        ) {
            val nearLock = voiceHoldUpwardPx(state.dy) >= lockDistancePx * 0.8f
            Icon(
                imageVector = if (nearLock) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = stringResource(R.string.voice_hold_slide_up_to_lock),
                tint = if (nearLock) colors.brightGreen else colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        val upFraction = upOf() / lockDistancePx
                        translationY = -bobFraction * bobPx
                        alpha = 1f - upFraction
                    }
            )
        }
    }

    // The big mic under the finger: follows a sideways slide or an upward slide, whichever is bigger.
    Box(
        modifier = Modifier
            .requiredSize(76.dp)
            .graphicsLayer {
                val side = sideOf()
                val up = upOf()
                if (side >= up) {
                    translationX = startward * side
                } else {
                    translationY = -up
                }
                scaleX = grow.value
                scaleY = grow.value
            }
            .clip(CircleShape)
            .background(colors.brightGreen),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            tint = colors.brightGreen.contrastingContentColor(),
            modifier = Modifier.size(30.dp)
        )
    }
}

/**
 * The "Hold to record, release to send" bubble above the mic after a tap. Its end lines up with
 * the mic's end and it grows toward the start edge. Takes no room of its own.
 */
@Composable
internal fun BoxScope.VoiceHoldTip(state: VoiceHoldState) {
    LaunchedEffect(state.tipVisible) {
        if (state.tipVisible) {
            kotlinx.coroutines.delay(VOICE_HOLD_TIP_MS)
            state.tipVisible = false
        }
    }
    if (!state.tipVisible) return
    val colors = LocalWaColors.current
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, WuppMotion.enter(WuppMotion.MEDIUM_SHORT_MS)) }
    val gapPx = with(LocalDensity.current) { 10.dp.roundToPx() }
    Box(modifier = Modifier.matchParentSize()) {
        Text(
            text = stringResource(R.string.voice_hold_tip),
            color = colors.textPrimary,
            fontSize = WuppTextSize.Body,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints())
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.placeRelative(
                            x = constraints.maxWidth - placeable.width,
                            y = -placeable.height - gapPx
                        )
                    }
                }
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * gapPx
                }
                .widthIn(max = 260.dp)
                .clip(RoundedCornerShape(WuppRadius.Medium))
                .background(colors.elevatedBar)
                .border(1.dp, colors.textSecondary.copy(alpha = 0.2f), RoundedCornerShape(WuppRadius.Medium))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** Bars in the live recording waveform. */
internal const val VOICE_LEVEL_BARS = 34

/** How often the live waveform takes a new mic level. */
internal const val VOICE_LEVEL_SAMPLE_MS = 80L
