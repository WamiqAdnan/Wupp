package com.wa.beastclient.ui.navigation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Called with a chat's JID the moment a finger goes down on its row, before the tap
 * finishes. The chat's newest messages start loading from the phone's own database
 * then, so they're ready when the chat slides in. Nothing is sent to WhatsApp.
 */
val LocalChatPrewarm = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * Fires [LocalChatPrewarm] at `t = 0 ms` on the initial finger-down event (Part C3 N1).
 *
 * Inside a scrollable `LazyColumn`, `clickable`/`combinedClickable` delays `PressInteraction.Press`
 * by 100 ms (`TapIndicationDelay`) so ripples don't flash while scrolling—which meant quick taps
 * didn't start prewarming until finger-up. Listening passively on [PointerEventPass.Initial]
 * without consuming the event gives the local database the full touch-down head start while
 * leaving scrolling, clicking, long-press, and ripples untouched.
 */
@Composable
fun Modifier.prewarmChatOnPressDown(
    chatJid: String,
    enabled: Boolean = true
): Modifier {
    val prewarm = LocalChatPrewarm.current
    return prewarmChatOnPressDown(chatJid = chatJid, enabled = enabled, onPressDown = prewarm)
}

/** Testable overload of [prewarmChatOnPressDown] taking an explicit [onPressDown] callback. */
@Composable
fun Modifier.prewarmChatOnPressDown(
    chatJid: String,
    enabled: Boolean = true,
    onPressDown: (String) -> Unit
): Modifier {
    if (!enabled || chatJid.isBlank()) return this
    val latestOnPressDown by rememberUpdatedState(onPressDown)
    return this.pointerInput(chatJid) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            latestOnPressDown(chatJid)
        }
    }
}
