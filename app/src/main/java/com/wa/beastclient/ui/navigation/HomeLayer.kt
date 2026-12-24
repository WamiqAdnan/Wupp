package com.wa.beastclient.ui.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.motion.isSettledOnScreen

/**
 * Keeps the chat list built while a chat covers it.
 *
 * Navigation 3 throws a covered screen away and builds it again on the way back, and building the
 * chat list again took so long that the slide back started with a stutter. So the list lives in
 * [HomeLayer], under the navigation host, and the Home entry inside the host is only a
 * [HomeSlideAnchor]: empty, but it slides like any other entry and tells the layer where to be.
 */
@Stable
class HomeLayerState {
    /** The Home entry's slide, or null while another screen fully covers it. */
    internal var slide by mutableStateOf<HomeSlide?>(null)
}

@Stable
internal class HomeSlide(
    val transition: Transition<EnterExitState>,
    /** 0 = in place, 1 = moved aside as far as it goes. */
    val away: State<Float>,
    val dim: State<Float>
)

/** The Home entry in the navigation host. Draws nothing and takes no touches. */
@Composable
fun HomeSlideAnchor(
    layer: HomeLayerState,
    transition: Transition<EnterExitState>,
    reducedMotion: Boolean
) {
    val backEvents = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    // The same timing the host uses for the screen on top (WuppMotion push, pop, predictivePop).
    val away = transition.animateFloat(
        transitionSpec = {
            WuppMotion.orNone(
                when {
                    EnterExitState.Visible isTransitioningTo EnterExitState.PostExit -> WuppMotion.screenSpec()
                    backEvents?.transitionState?.value is NavigationEventTransitionState.InProgress ->
                        WuppMotion.gesturePopSpec()
                    else -> WuppMotion.screenPopSpec()
                },
                reducedMotion
            )
        },
        label = "home_slide"
    ) { state -> if (state == EnterExitState.Visible || reducedMotion) 0f else 1f }
    val dim = navUnderneathDimAlpha(transition, reducedMotion)
    val slide = remember(transition, away, dim) { HomeSlide(transition, away, dim) }
    DisposableEffect(layer, slide) {
        layer.slide = slide
        onDispose { if (layer.slide === slide) layer.slide = null }
    }
    Box(Modifier.fillMaxSize())
}

/**
 * Whether Home stays built while covered. Only when it was in front with nothing on top of it:
 * a dialog left open in it would otherwise stay up over the chat.
 */
internal fun keepsHomeBuilt(covered: Boolean, wasShown: Boolean, windowFocused: Boolean): Boolean =
    !covered || (wasShown && windowFocused)

/** How awake Home is: asleep when covered, so its lists and timers cost nothing under a chat. */
internal fun homeLifecycleFor(shown: Boolean, settled: Boolean): Lifecycle.State = when {
    !shown -> Lifecycle.State.CREATED
    settled -> Lifecycle.State.RESUMED
    else -> Lifecycle.State.STARTED
}

/**
 * Home itself. Goes under the navigation host. [covered] = something is open on top of it.
 * While fully covered it isn't placed: not drawn, not touchable, not read out by TalkBack.
 */
@Composable
fun HomeLayer(
    layer: HomeLayerState,
    covered: Boolean,
    isRtl: Boolean,
    content: @Composable () -> Unit
) {
    val saved = rememberSaveableStateHolder()
    val view = LocalView.current
    val keep = remember(covered) {
        keepsHomeBuilt(covered, wasShown = layer.slide != null, windowFocused = view.hasWindowFocus())
    }
    val shown by remember(layer) { derivedStateOf { layer.slide != null } }
    if (!keep && !shown) return

    val lifecycleState by remember(layer) {
        derivedStateOf {
            val slide = layer.slide
            homeLifecycleFor(shown = slide != null, settled = slide?.transition?.isSettledOnScreen() == true)
        }
    }
    // Back belongs to the screen on top, never to a tab or a search left open in Home.
    val backOwner = rememberNavigationEventDispatcherOwner(enabled = !covered)

    val focusManager = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(layer) {
        // A search box left focused in Home would keep the keyboard up over the chat.
        snapshotFlow { layer.slide == null && hasFocus }.collect { if (it) focusManager.clearFocus(force = true) }
    }

    CompositionLocalProvider(
        LocalLifecycleOwner provides rememberLifecycleOwner(maxLifecycle = lifecycleState),
        LocalNavigationEventDispatcherOwner provides backOwner
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        val slide = layer.slide ?: return@layout
                        // Moved on the GPU: the slide never measures or builds the list again.
                        placeable.placeWithLayer(0, 0) {
                            translationX = WuppMotion.pushExitOffset(placeable.width, isRtl) * slide.away.value
                        }
                    }
                }
                .drawWithContent {
                    drawContent()
                    val alpha = layer.slide?.dim?.value ?: 0f
                    if (alpha > 0.001f) drawRect(color = Color.Black.copy(alpha = alpha))
                }
                .onFocusChanged { hasFocus = it.hasFocus }
                .focusProperties { onEnter = { if (layer.slide == null) cancelFocusChange() } }
                .focusGroup()
        ) {
            saved.SaveableStateProvider("home") { content() }
        }
    }
}
