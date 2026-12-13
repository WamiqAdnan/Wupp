package com.wa.beastclient.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * The one place Wupp's animation timing lives (Part C1): durations, curves and springs.
 * Screens pick a token from here instead of writing their own numbers, so the same kind of
 * movement feels the same everywhere and can be tuned in one spot. `MotionTokenScanTest`
 * keeps new raw numbers out.
 *
 * Material's own parts (buttons, menus, sheets) still follow `MaterialTheme.motionScheme`,
 * set in `WuppTheme`.
 *
 * Screen-to-screen motion is kept short and plain like a stock Android app:
 * the new screen slides in from the side over the old one, the old one shifts
 * back a little, and nothing bounces, scales or fades.
 *
 * No fade on purpose: fading a screen that has live glass blur makes the phone
 * draw it twice per frame, which is what made opening chats stutter on slower phones.
 */
object WuppMotion {

    // ---- Durations (start values, to tune against recordings of the official app) ----

    /** Press states, a tick swapping. */
    const val INSTANT_MS = 50

    /** Icon cross-fades, small fades. */
    const val SHORT_MS = 100

    /** Small things changing in place: a chip, a counter, a quick fade in or out. */
    const val MEDIUM_SHORT_MS = 150

    /** Chips, badges, the FAB changing shape, the reaction tray coming in. */
    const val MEDIUM_MS = 200

    /** Sheets, panels, media growing to full screen. */
    const val LONG_MS = 250

    /** How long a screen change takes. */
    const val SCREEN_MS = 280

    /** Exits run a bit faster than enters: something leaving shouldn't hold you up. */
    const val EXIT_FACTOR = 0.75f

    /** How long the exit of an animation that takes [enterMs] to come in should take. */
    fun exitMs(enterMs: Int): Int = (enterMs * EXIT_FACTOR).roundToInt()

    // ---- Curves ----

    /** Moving on screen: quick start, long gentle stop, no overshoot. */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Screen changes use the standard curve. */
    val ScreenEasing: Easing = StandardEasing

    /** Something arriving: it comes in fast and settles softly. */
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Something leaving: it starts slowly, then speeds away. */
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    // ---- Springs ----

    /** Settling after a drag (swipe to reply, swipe to dismiss): firm, barely any bounce. */
    const val GESTURE_DAMPING = 0.85f
    const val GESTURE_STIFFNESS = 800f

    /** A small pop: a reaction landing, a badge bumping. */
    const val POP_DAMPING = 0.6f
    const val POP_STIFFNESS = 600f

    /** No bounce: list items sliding to a new place, a color following a toggle. */
    const val LAYOUT_DAMPING = 1f
    const val LAYOUT_STIFFNESS = 400f

    fun <T> springGesture(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(GESTURE_DAMPING, GESTURE_STIFFNESS, visibilityThreshold)

    fun <T> springPop(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(POP_DAMPING, POP_STIFFNESS, visibilityThreshold)

    fun <T> springLayout(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(LAYOUT_DAMPING, LAYOUT_STIFFNESS, visibilityThreshold)

    // ---- Loops ----

    /** One rise or fall of a typing dot. */
    const val TYPING_DOT_MS = 420

    /** Each typing dot starts this much after the one before it (a third of a beat). */
    const val TYPING_DOT_STAGGER_MS = 140

    /** One sway of an idle hint that loops, like the call slider nudging side to side. */
    const val HINT_LOOP_MS = 1400

    /** One breath of a pulsing ring, like the glow around a ringing call. */
    const val PULSE_LOOP_MS = 1200

    /** One pass of the live waveform while you record a voice message. */
    const val RECORDING_WAVE_LOOP_MS = 1150

    /** One fade of the red dot while you record. */
    const val RECORDING_DOT_MS = 620

    // ---- Ready-made specs ----

    /** Something arriving, over [durationMs] (a token above). */
    fun <T> enter(durationMs: Int = MEDIUM_MS): FiniteAnimationSpec<T> =
        tween(durationMs, easing = EmphasizedDecelerate)

    /** Something leaving that took [enterMs] to come in; runs for [exitMs] of it. */
    fun <T> exit(enterMs: Int = MEDIUM_MS): FiniteAnimationSpec<T> =
        tween(exitMs(enterMs), easing = EmphasizedAccelerate)

    /** Something moving or resizing on screen. */
    fun <T> move(durationMs: Int = MEDIUM_MS): FiniteAnimationSpec<T> =
        tween(durationMs, easing = StandardEasing)

    /** A fade or color change, starting after [delayMs] (for a cross-fade where the old one leaves first). */
    fun <T> fade(durationMs: Int = SHORT_MS, delayMs: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMs, delayMillis = delayMs)

    /** No animation: jump straight to the end. For "Remove animations". */
    fun <T> none(): FiniteAnimationSpec<T> = snap()

    /**
     * With "Remove animations" on, springs become snaps (Part C2, rule 6). Pass any spec;
     * it's swapped for [none] when [reducedMotion] is true.
     */
    fun <T> orNone(spec: FiniteAnimationSpec<T>, reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) none() else spec

    // ---- Screen changes ----

    /** The screen underneath moves this fraction of its width. */
    const val PARALLAX_FRACTION = 0.25f

    /** Subtle black scrim over the list underneath while a screen slides over it (Part C3 N1). */
    const val BACKGROUND_DIM_ALPHA = 0.14f

    /** Crisp hairline along the leading edge of a sliding screen while in motion (Part C3 N1). */
    const val EDGE_DIVIDER_ALPHA = 0.12f

    /** Reduced motion: a short cross-fade instead of sliding. */
    const val REDUCED_FADE_MS = MEDIUM_SHORT_MS

    /** Back-button pop duration: reverse of N1 at screen * exitFactor (Part C3 N2). */
    val SCREEN_POP_MS: Int = exitMs(SCREEN_MS)

    fun <T> screenSpec(): FiniteAnimationSpec<T> = tween(SCREEN_MS, easing = ScreenEasing)

    /** Faster screen exit spec for back-button navigation (Part C3 N2). */
    fun <T> screenPopSpec(): FiniteAnimationSpec<T> = tween(SCREEN_POP_MS, easing = ScreenEasing)

    /** Linear pop-duration spec so the underneath dim clears in sync with N2 pop and predictive back. */
    fun <T> gesturePopSpec(): FiniteAnimationSpec<T> = tween(SCREEN_POP_MS, easing = GestureEasing)

    /** Target scrim alpha for a base screen underneath a pushed route (0 when visible or reduced motion). */
    fun underneathDimAlpha(state: EnterExitState, reducedMotion: Boolean): Float =
        if (reducedMotion || state == EnterExitState.Visible) 0f else BACKGROUND_DIM_ALPHA

    /** Leading-edge hairline alpha while a screen is sliding over another (0 once settled). */
    fun edgeDividerAlpha(isTransitioning: Boolean, reducedMotion: Boolean): Float =
        if (isTransitioning && !reducedMotion) EDGE_DIVIDER_ALPHA else 0f

    private val screenOffsetSpec: FiniteAnimationSpec<IntOffset> = tween(SCREEN_MS, easing = ScreenEasing)

    private val popOffsetSpec: FiniteAnimationSpec<IntOffset> = tween(SCREEN_POP_MS, easing = ScreenEasing)

    /**
     * Where the new screen starts when opening it: off the trailing edge
     * (right in left-to-right languages, left in Arabic).
     */
    fun pushEnterOffset(fullWidth: Int, isRtl: Boolean): Int = if (isRtl) -fullWidth else fullWidth

    /** Where the old screen ends up when a new one opens over it. */
    fun pushExitOffset(fullWidth: Int, isRtl: Boolean): Int =
        (if (isRtl) fullWidth else -fullWidth).times(PARALLAX_FRACTION).toInt()

    /** Opening a screen. */
    fun push(isRtl: Boolean, reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            fadeIn(tween(REDUCED_FADE_MS)) togetherWith fadeOut(tween(REDUCED_FADE_MS))
        } else {
            slideInHorizontally(screenOffsetSpec) { w -> pushEnterOffset(w, isRtl) } togetherWith
                slideOutHorizontally(screenOffsetSpec) { w -> pushExitOffset(w, isRtl) }
        }

    /**
     * While the back gesture is dragged, Android moves the animation along with the finger. An
     * eased curve there ran ahead of it: a third of the way in, the chat was already about
     * three quarters gone and looked like it went back early (#573). Even, so the screen moves
     * exactly as far as the finger has, and only leaves when you let go.
     */
    val GestureEasing = LinearEasing

    private val gestureOffsetSpec: FiniteAnimationSpec<IntOffset> = tween(SCREEN_POP_MS, easing = GestureEasing)

    /** Going back with the back gesture: [pop], but following the finger evenly. */
    fun predictivePop(isRtl: Boolean, reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            fadeIn(tween(exitMs(REDUCED_FADE_MS), easing = GestureEasing)) togetherWith
                fadeOut(tween(exitMs(REDUCED_FADE_MS), easing = GestureEasing))
        } else {
            slideInHorizontally(gestureOffsetSpec) { w -> pushExitOffset(w, isRtl) } togetherWith
                slideOutHorizontally(gestureOffsetSpec) { w -> pushEnterOffset(w, isRtl) }
        }

    /** Going back (back button, or a tap on the back arrow): reverse of [push] at screen * exitFactor (N2). */
    fun pop(isRtl: Boolean, reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            fadeIn(tween(exitMs(REDUCED_FADE_MS))) togetherWith fadeOut(tween(exitMs(REDUCED_FADE_MS)))
        } else {
            slideInHorizontally(popOffsetSpec) { w -> pushExitOffset(w, isRtl) } togetherWith
                slideOutHorizontally(popOffsetSpec) { w -> pushEnterOffset(w, isRtl) }
        }
}
