package com.wa.beastclient.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.paging.ItemSnapshotList
import androidx.paging.compose.LazyPagingItems
import kotlin.math.abs

/**
 * How far to scroll the bottom-anchored chat list after a row changed height by [delta] px, so
 * the reader doesn't lose their place (#415, #473). Positive values scroll toward older messages
 * (the content moves down on screen).
 *
 * - At the newest line ([anchorOffset] within [pinnedSlopPx]): 0. The list follows the growing
 *   answer and its newest line stays just above the message bar, like WhatsApp.
 * - Scrolled up, even a little, and the row is the bottom one on screen: keep what's on screen
 *   still, for growth and shrink alike.
 * - [keepTop] (the row was just expanded with "Read more"): keep its top still, so the rest of
 *   the text opens downward where you were reading.
 * - Any other row: 0. Rows below the screen don't move what you see.
 *
 * Never scrolls past the newest message (the result never pushes the offset below zero).
 */
internal fun readingShift(
    delta: Int,
    isAnchor: Boolean,
    anchorOffset: Int,
    pinnedSlopPx: Int,
    keepTop: Boolean
): Int {
    if (delta == 0) return 0
    val shift = when {
        keepTop -> delta
        !isAnchor -> 0
        anchorOffset <= pinnedSlopPx -> 0
        else -> delta
    }
    return if (isAnchor) maxOf(shift, -anchorOffset) else shift
}

/**
 * Keeps the chat still while a message changes height, with no visible jump.
 *
 * Each row reports its height from its own measure ([rowHeight]). When a change needs a
 * correction, the whole list is drawn shifted by it in that same frame ([listShift]), and the
 * shift is then turned into a real scroll ([settle]). Before, the correction only came a frame
 * later, so every step of a Meta AI answer made the text twitch.
 *
 * The scroll uses [LazyListState.dispatchRawDelta]: it works while your finger is on the list
 * and doesn't count as a scroll, so the floating date doesn't pop up on its own.
 */
@Stable
internal class ReadingPositionKeeper(
    private val listState: LazyListState,
    private val pinnedSlopPx: Int
) {
    private val heights = object : LinkedHashMap<Any, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Int>?) = size > MAX_ROWS
    }
    private val pendingShift = mutableFloatStateOf(0f)
    private var keepTopKey: Any? = null

    /** Correction drawn but not yet scrolled; read while drawing. */
    val shiftPx: Float get() = pendingShift.floatValue

    /** The next height change of [key] keeps its top still ("Read more"). */
    fun keepTopOf(key: Any) {
        keepTopKey = key
    }

    /** Called from a row's measure with its new height. */
    fun onRowMeasured(key: Any, index: Int, height: Int) {
        val previous = heights.put(key, height) ?: return
        if (previous == height) return
        // Read without subscribing: this runs inside every row's measure, and rows must not
        // re-measure on every scrolled pixel.
        Snapshot.withoutReadObservation { correct(key, index, height - previous) }
    }

    private fun correct(key: Any, index: Int, delta: Int) {
        val firstIndex = listState.firstVisibleItemIndex
        // Rows below the screen don't change what you see.
        if (index < firstIndex) return
        val keepTop = keepTopKey == key
        if (keepTop) keepTopKey = null
        val shift = readingShift(
            delta = delta,
            isAnchor = isAnchor(index, firstIndex),
            anchorOffset = listState.firstVisibleItemScrollOffset,
            pinnedSlopPx = pinnedSlopPx,
            keepTop = keepTop
        )
        if (shift != 0) pendingShift.floatValue += shift
    }

    /** Turns the drawn shift into a real scroll. Call after the frame that set it. */
    fun settle() {
        val shift = pendingShift.floatValue
        if (shift == 0f) return
        listState.dispatchRawDelta(shift)
        pendingShift.floatValue -= shift
    }

    /** The bottom row on screen, skipping empty rows (hidden placeholders) under it. */
    private fun isAnchor(index: Int, firstIndex: Int): Boolean {
        if (index == firstIndex) return true
        val visible = listState.layoutInfo.visibleItemsInfo
        for (i in firstIndex until index) {
            val row = visible.firstOrNull { it.index == i } ?: return false
            if (row.size > 0) return false
        }
        return true
    }

    private companion object {
        const val MAX_ROWS = 400
    }
}

/** Reports this row's height to [keeper]. */
internal fun Modifier.reportRowHeight(keeper: ReadingPositionKeeper, key: Any, index: Int): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        keeper.onRowMeasured(key, index, placeable.height)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** Draws the list moved by the correction not yet scrolled, so nothing jumps for a frame. */
internal fun Modifier.drawReadingShift(keeper: ReadingPositionKeeper): Modifier =
    graphicsLayer { translationY = keeper.shiftPx }

/**
 * True when a new message should take the list down to it: within the last few rows, and not
 * scrolled up inside a tall one (offsets count from the bottom of the bottom row on screen).
 */
internal fun isNearNewestMessages(firstIndex: Int, firstOffset: Int, viewportHeight: Int): Boolean =
    firstIndex <= 3 && (viewportHeight <= 0 || firstOffset < viewportHeight / 3)

/**
 * True when the "scroll to newest" button should show: a few rows up, or half a screen up
 * inside one tall message (a long Meta AI answer is a single row).
 */
internal fun isFarFromNewestMessages(firstIndex: Int, firstOffset: Int, viewportHeight: Int): Boolean =
    firstIndex > 2 || (viewportHeight > 0 && firstOffset > viewportHeight / 2)

/**
 * How far Compose looks for a row that moved, around its old index. Past this it gives up on the
 * row and keeps the old number, which is another message by then.
 */
private const val COMPOSE_KEY_LOOKUP_ROWS = 100

/**
 * Keeps the message you're reading in place when the chat reloads far from its newest end (#563).
 *
 * Any change to the messages reloads the list with only the stretch around the reading position,
 * so message 250 can become number 30. LazyColumn follows a message by its key, but only looks
 * nearby, so the chat jumped: after loading older messages, or on coming back to the app. This
 * points the list at the same message right before the new rows are laid out, so nothing moves.
 */
internal class ReloadPlaceKeeper<T : Any>(
    private val listState: LazyListState,
    private val items: LazyPagingItems<T>,
    private val id: (T) -> String
) {
    private var laidOut: ItemSnapshotList<T>? = null

    /** Called from the list's measure, while [listState] still describes the rows from before. */
    fun beforeLayout() {
        val loaded = items.itemSnapshotList
        if (loaded === laidOut) return
        laidOut = loaded
        // Read without subscribing: only a reload should bring the list back here, not a scroll.
        Snapshot.withoutReadObservation { followFirstRow(loaded) }
    }

    private fun followFirstRow(loaded: ItemSnapshotList<T>) {
        for (row in listState.layoutInfo.visibleItemsInfo) {
            val index = loaded.indexOfFirst { it != null && id(it) == row.key }
            if (index < 0) continue
            if (abs(index - row.index) >= COMPOSE_KEY_LOOKUP_ROWS) listState.requestScrollToItem(index, -row.offset)
            return
        }
    }
}

/** Put on the chat's list: lets [keeper] hold the reading position before each layout. */
internal fun Modifier.keepPlaceOnReload(keeper: ReloadPlaceKeeper<*>): Modifier =
    layout { measurable, constraints ->
        keeper.beforeLayout()
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
