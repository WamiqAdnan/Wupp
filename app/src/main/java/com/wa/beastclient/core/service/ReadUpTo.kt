package com.wa.beastclient.core.service

import com.wa.beastclient.data.db.UnreadMessageSenderTuple

/** Most read receipts one "Mark read up to here" tap sends (#768). */
internal const val READ_UP_TO_MAX_RECEIPTS = 100

/** Message ids per read receipt, the same size "Mark as read" uses. */
internal const val READ_UP_TO_BATCH_SIZE = 25

/** Pause between receipts when one tap needs several. */
internal const val READ_UP_TO_BATCH_GAP_MS = 350L

/** One read receipt to send: the sender (blank outside groups) and the message ids it covers. */
internal data class ReadReceiptBatch(val senderJid: String, val ids: List<String>)

/**
 * Plans the read receipts for "Mark read up to here" (#768).
 *
 * The chosen message always comes first, then the unread messages before it, then recent
 * ones that are already read here (ghost mode reads them without telling the sender).
 * Duplicates are dropped, at most [maxTotal] messages are covered, and each receipt holds
 * up to [batchSize] ids. Groups get one receipt per sender, since a receipt names one sender.
 */
internal fun planReadUpToReceipts(
    target: UnreadMessageSenderTuple,
    unreadBefore: List<UnreadMessageSenderTuple>,
    recentBefore: List<UnreadMessageSenderTuple>,
    isGroup: Boolean,
    maxTotal: Int = READ_UP_TO_MAX_RECEIPTS,
    batchSize: Int = READ_UP_TO_BATCH_SIZE
): List<ReadReceiptBatch> {
    if (maxTotal <= 0 || batchSize <= 0) return emptyList()
    val picked = (listOf(target) + unreadBefore + recentBefore)
        .filter { it.id.isNotBlank() }
        .distinctBy { it.id }
        .take(maxTotal)
    return picked
        .groupBy { if (isGroup) it.senderJid else "" }
        .flatMap { (sender, list) ->
            list.chunked(batchSize).map { chunk -> ReadReceiptBatch(sender, chunk.map { it.id }) }
        }
}
