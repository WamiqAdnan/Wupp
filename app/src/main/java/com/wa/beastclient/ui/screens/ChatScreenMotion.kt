package com.wa.beastclient.ui.screens

import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.wa.beastclient.data.db.MessageRow
import com.wa.beastclient.ui.motion.WuppMotion
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// The parts of a chat that change on every frame while something moves (the keyboard, the emoji
// panel, scrolling, typing). Each one is read here, in a small piece of its own or while laying
// out, so a moving keyboard no longer runs the whole chat screen again for every frame.

/**
 * The room the keyboard takes above the navigation bar. Read it in an effect or while laying out,
 * not while composing: it changes on every frame while the keyboard moves.
 */
@Stable
internal class KeyboardSpace(
    private val ime: WindowInsets,
    private val imeTarget: WindowInsets,
    private val navigationBars: WindowInsets,
    private val density: Density
) {
    val px: Int get() = (ime.getBottom(density) - navigationBars.getBottom(density)).coerceAtLeast(0)

    /** False while the keyboard is on its way up or down. */
    val settled: Boolean get() = ime.getBottom(density) == imeTarget.getBottom(density)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberKeyboardSpace(): KeyboardSpace {
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val bars = WindowInsets.navigationBars
    val density = LocalDensity.current
    return remember(ime, target, bars, density) { KeyboardSpace(ime, target, bars, density) }
}

private const val KEYBOARD_HEIGHT_PREF = "cached_ime_height_dp"

/** The keyboard's height, remembered so the emoji panel opens exactly as tall. */
@Composable
internal fun rememberKeyboardHeight(keyboard: KeyboardSpace, prefs: SharedPreferences): State<Dp> {
    val height = remember { mutableStateOf(prefs.getFloat(KEYBOARD_HEIGHT_PREF, 296f).coerceIn(220f, 420f).dp) }
    val density = LocalDensity.current
    LaunchedEffect(keyboard, density) {
        // Only once the keyboard has finished opening. While it opens or closes the space changes
        // every frame, and the closing frames used to overwrite the real height with a small one,
        // so the panel opened too short.
        snapshotFlow { if (keyboard.settled) keyboard.px else 0 }.collect { px ->
            val shown = with(density) { px.toDp().value }
            if (shown > 120f) {
                val measured = shown.coerceIn(220f, 420f)
                if (abs(measured - height.value.value) > 4f) {
                    height.value = measured.dp
                    prefs.edit().putFloat(KEYBOARD_HEIGHT_PREF, measured).apply()
                }
            }
        }
    }
    return height
}

/**
 * Height of the emoji panel's space. While the keyboard moves the two always add up to
 * [desiredPx], so the message box stays put when you switch between them.
 */
internal fun emojiDockTargetPx(open: Boolean, desiredPx: Int, keyboardPx: Int): Int =
    if (open) (desiredPx - keyboardPx).coerceAtLeast(0) else 0

/** The space under the message box for the emoji, GIF and sticker panel. */
@Composable
internal fun EmojiDockSpace(
    ui: ChatScreenState,
    keyboard: KeyboardSpace,
    desiredHeight: Dp,
    panel: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val desiredPx by rememberUpdatedState(with(density) { desiredHeight.roundToPx() })
    fun target(): Int = emojiDockTargetPx(ui.showEmojiPicker || ui.holdDockForIme, desiredPx, keyboard.px)
    // While the keyboard is taking over, the panel follows it exactly instead of animating.
    fun followsKeyboard(): Boolean = keyboard.px > 0 || ui.holdDockForIme

    val height = remember { Animatable(target().toFloat()) }
    LaunchedEffect(keyboard) {
        snapshotFlow { target() to followsKeyboard() }.collectLatest { (px, follow) ->
            if (follow) height.snapTo(px.toFloat())
            else height.animateTo(px.toFloat(), WuppMotion.move(WuppMotion.MEDIUM_MS))
        }
    }
    // The panel stays until it's fully closed or the keyboard covers it, so no empty strip shows.
    val showPanel by remember { derivedStateOf { ui.showEmojiPicker || height.value > 0.5f } }
    Box(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val shownPx = if (followsKeyboard()) target() else height.value.roundToInt()
                // Measured once at its full height and uncovered from there, so opening it doesn't
                // lay out the emoji grid again on every frame.
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = desiredPx))
                layout(placeable.width, shownPx) { placeable.place(0, 0) }
            }
    ) {
        if (showPanel) panel()
    }
}

/**
 * How tall the message bar is, with whatever is open under it, but without the @mention list on
 * top. Changes on every frame while the emoji panel moves, so read it while laying out or drawing.
 */
@Stable
internal class MessageBarSpace(private val ui: ChatScreenState, private val density: Density) {
    private val px: Int get() = (ui.bottomOverlayPx - ui.mentionListPx).coerceAtLeast(0)
    val measured: Boolean get() = px > 0
    val height: Dp get() = px.let { if (it > 0) with(density) { it.toDp() } else 58.dp }
}

/** Room around the messages. The list asks for it while laying out, so it can move without rebuilding. */
@Stable
private class ChatListPadding(private val top: Dp, private val messageBar: MessageBarSpace) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 8.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 8.dp
    override fun calculateTopPadding(): Dp = top
    override fun calculateBottomPadding(): Dp = messageBar.height + 8.dp
}

@Composable
internal fun rememberChatListPadding(top: Dp, messageBar: MessageBarSpace): PaddingValues =
    remember(top, messageBar) { ChatListPadding(top, messageBar) }

/** While scrolling, the day of the topmost message stays at the top, then fades out. */
@Composable
internal fun FloatingDate(
    listState: LazyListState,
    pagedItems: LazyPagingItems<MessageRow>,
    hidden: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val topVisibleTimestamp by remember(listState, pagedItems) {
        derivedStateOf {
            val top = listState.layoutInfo.visibleItemsInfo.maxByOrNull { it.index }
            // The "load older" row sits past the last message; use the message under it.
            val idx = top?.index?.coerceAtMost(pagedItems.itemCount - 1) ?: -1
            if (idx < 0) 0L else pagedItems.peek(idx)?.timestamp ?: 0L
        }
    }
    var showFloatingDate by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                showFloatingDate = true
            } else {
                delay(1200)
                showFloatingDate = false
            }
        }
    }
    AnimatedVisibility(
        visible = showFloatingDate && topVisibleTimestamp > 0L && !hidden(),
        // Fades out slower than it came in on purpose: it leaves on its own once
        // scrolling stops, so a soft exit reads calmer than a quick one.
        enter = fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS)),
        exit = fadeOut(WuppMotion.fade(WuppMotion.LONG_MS)),
        // Clear of the header, past the edge where messages fade out.
        modifier = modifier.padding(top = 10.dp)
    ) {
        DateHeaderPill(timestamp = topVisibleTimestamp)
    }
}

/** The "@name" being typed in a group, or null. Changes only when the mention itself does. */
@Composable
internal fun rememberActiveMentionQuery(ui: ChatScreenState, isGroupThread: Boolean): State<ActiveMentionQuery?> =
    remember(ui, isGroupThread) {
        derivedStateOf {
            if (isGroupThread) extractActiveMentionQuery(ui.draftValue.text, ui.draftValue.selection.end) else null
        }
    }

/** Whether anything is typed. Changes on the first and last letter, not on every one. */
@Composable
internal fun rememberHasDraftText(ui: ChatScreenState): State<Boolean> =
    remember(ui) { derivedStateOf { ui.draftValue.text.isNotBlank() } }

@Composable
internal fun rememberDraftIsEmpty(ui: ChatScreenState): State<Boolean> =
    remember(ui) { derivedStateOf { ui.draftValue.text.isEmpty() } }
