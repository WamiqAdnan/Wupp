package com.wa.beastclient.ui.components

import com.wa.beastclient.data.db.ChatMessage
import kotlin.math.abs

/**
 * Photos and videos sent together show as one album bubble, like WhatsApp: two stacked, three as
 * one wide and two below, four or more as a 2×2 grid with "+N" on the last tile.
 *
 * WhatsApp links each item to its album (`albumParentId`). Items without that link (older
 * messages, or several photos sent one by one from Wupp) are grouped when the same person sent
 * them back to back, within a minute of each other.
 */
internal object MediaAlbum {
    /** Items WhatsApp linked to one album show together from two on, like WhatsApp now does (#622). */
    const val MIN_LINKED_ITEMS = 2

    /** Items without a link only group from four on, so a few photos sent one by one stay apart. */
    const val MIN_ITEMS = 4

    /** Tiles drawn in the bubble; the rest are counted on the last tile as "+N". */
    const val GRID_TILES = 4

    /** Items without an album link join when sent this close to the one before. */
    const val MAX_GAP_MS = 60_000L

    /** How far to look either way, so a very long run of photos stays cheap to check. */
    private const val MAX_SCAN = 60

    /**
     * Rows of the chat list that make up one album.
     * [newestIndex] is the row that draws the bubble; the others draw nothing.
     * [items] runs oldest first, the order they were sent.
     */
    data class Run(val newestIndex: Int, val oldestIndex: Int, val items: List<ChatMessage>)

    /**
     * Only photos and videos join: no reply, view once or deleted message. A caption is fine on an
     * item linked to its album (it shows under the album); without a link it keeps its own bubble.
     */
    fun canJoin(m: ChatMessage): Boolean =
        (m.msgType == "IMAGE" || m.msgType == "VIDEO") &&
            !m.mimeType.equals("image/gif", ignoreCase = true) &&
            !m.isViewOnce &&
            !m.isDeletedBySender &&
            (m.body.isBlank() || m.albumParentId.isNotBlank()) &&
            m.quotedId.isNullOrBlank()

    /** The text shown under an album: its captions in the order sent, or blank when it has none. */
    fun caption(items: List<ChatMessage>): String =
        items.map { it.body.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    fun sameAlbum(a: ChatMessage, b: ChatMessage): Boolean {
        if (!canJoin(a) || !canJoin(b)) return false
        if (a.chatJid != b.chatJid || a.isFromMe != b.isFromMe) return false
        if (!a.isFromMe && a.senderJid != b.senderJid) return false
        if (a.albumParentId.isNotBlank() || b.albumParentId.isNotBlank()) {
            return a.albumParentId == b.albumParentId
        }
        return abs(a.timestamp - b.timestamp) <= MAX_GAP_MS
    }

    /**
     * The album that the row at [index] belongs to, or null when it isn't part of one.
     * Rows are newest first, as in the chat list: index 0 is the newest message.
     * [peek] returns null for a row that isn't loaded yet; [skip] marks rows that are never drawn
     * (hidden placeholders), which an album passes over.
     */
    fun runAt(
        index: Int,
        count: Int,
        peek: (Int) -> ChatMessage?,
        skip: (ChatMessage) -> Boolean = { false }
    ): Run? {
        val start = peek(index) ?: return null
        if (!canJoin(start)) return null
        val newer = mutableListOf<Pair<Int, ChatMessage>>()
        var last = start
        var i = index - 1
        while (i >= 0 && index - i <= MAX_SCAN) {
            val m = peek(i) ?: break
            if (skip(m)) { i--; continue }
            if (!sameAlbum(last, m)) break
            newer += i to m
            last = m
            i--
        }
        val older = mutableListOf<Pair<Int, ChatMessage>>()
        last = start
        i = index + 1
        while (i < count && i - index <= MAX_SCAN) {
            val m = peek(i) ?: break
            if (skip(m)) { i++; continue }
            if (!sameAlbum(last, m)) break
            older += i to m
            last = m
            i++
        }
        val size = newer.size + 1 + older.size
        val min = if (start.albumParentId.isNotBlank()) MIN_LINKED_ITEMS else MIN_ITEMS
        if (size < min) return null
        // Oldest first: the far end of "older", back through this row, to the newest.
        val rows = older.reversed() + (index to start) + newer
        return Run(
            newestIndex = rows.last().first,
            oldestIndex = rows.first().first,
            items = rows.map { it.second }
        )
    }

    /** The photos and videos someone reacted to. [counts] holds each message's emojis and how many. */
    fun reacted(items: List<ChatMessage>, counts: Map<String, List<Pair<String, Int>>>): List<ChatMessage> =
        items.filter { !counts[it.id].isNullOrEmpty() || it.reactionSummary.isNotBlank() }

    /** All the reactions in an album added up, for the one pill under its bubble (#810). */
    fun reactionCounts(
        items: List<ChatMessage>,
        counts: Map<String, List<Pair<String, Int>>>
    ): List<Pair<String, Int>> {
        val total = LinkedHashMap<String, Int>()
        items.forEach { item ->
            val own = counts[item.id].orEmpty().ifEmpty {
                // Reactions from before the app kept who reacted: only the emojis are known.
                item.reactionSummary.split(' ').filter { it.isNotBlank() }.distinct().map { it to 1 }
            }
            own.forEach { (emoji, n) -> if (emoji.isNotBlank()) total[emoji] = (total[emoji] ?: 0) + n }
        }
        return total.toList()
    }

    /** "+N" on the last tile: how many items the grid doesn't show. */
    fun hiddenCount(items: Int): Int = (items - GRID_TILES).coerceAtLeast(0)
}
