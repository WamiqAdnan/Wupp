package com.wa.beastclient.data.db

import androidx.room.withTransaction
import kotlinx.coroutines.yield

/**
 * Target Room transaction size for Bulk sync writes (Part A2.6).
 *
 * Grouping ~200 rows per transaction avoids per-row fsync and Room invalidation storms while
 * keeping each SQLite write lock short enough that live Critical single-row writes can slip in
 * immediately between chunks.
 */
internal const val BULK_DB_TX_BATCH_SIZE: Int = 200

/** Per-chat summary computed once from a history sync batch and applied in 200-row transactions. */
data class HistorySyncChatSummary(
    val chatJid: String,
    val newestAckedOwn: MessageEntity?,
    val latestMessage: MessageEntity
)

/**
 * Runs [writeChunk] on consecutive slices of at most [chunkSize] items (default 200), yielding
 * between slices so waiting Critical single-row transactions are never starved by long Bulk syncs.
 *
 * Returns the number of chunks (transactions) executed.
 */
internal suspend inline fun <T> runChunkedBulkWrites(
    items: List<T>,
    chunkSize: Int = BULK_DB_TX_BATCH_SIZE,
    yieldBetweenChunks: Boolean = true,
    writeChunk: (List<T>) -> Unit
): Int {
    if (items.isEmpty()) return 0
    val safeSize = chunkSize.coerceAtLeast(1)
    val total = items.size
    var start = 0
    var chunks = 0
    while (start < total) {
        val end = minOf(start + safeSize, total)
        writeChunk(items.subList(start, end))
        chunks++
        start = end
        if (yieldBetweenChunks && start < total) {
            yield()
        }
    }
    return chunks
}

/**
 * Executes [block] inside a Room [withTransaction] per chunk of at most [chunkSize] items
 * (default 200), yielding between transactions so Critical writes can acquire SQLite immediately.
 */
internal suspend fun <T> WaUiDatabase.withChunkedBulkTransactions(
    items: List<T>,
    chunkSize: Int = BULK_DB_TX_BATCH_SIZE,
    yieldBetweenChunks: Boolean = true,
    block: suspend (List<T>) -> Unit
): Int = runChunkedBulkWrites(
    items = items,
    chunkSize = chunkSize,
    yieldBetweenChunks = yieldBetweenChunks
) { chunk ->
    withTransaction {
        block(chunk)
    }
}
