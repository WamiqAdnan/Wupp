package com.wa.beastclient.core.service

import com.wa.beastclient.data.db.BULK_DB_TX_BATCH_SIZE
import com.wa.beastclient.data.db.OrphanEventEntity
import com.wa.beastclient.data.db.WaDao
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Durable orphan-event buffer backed by Room's `orphan_events` table (Part A2.8).
 *
 * When an edit, delete/revoke, reaction, or pin arrives before its target message is stored
 * (for example, a live edit arriving ahead of a history-sync batch or across a process restart),
 * it is persisted in `orphan_events` in arrival order and replayed as soon as the message lands.
 *
 * Keeps a fast lock-free hint (`hasPendingOrphans`) so normal message writes incur zero extra
 * database reads when no orphan events are waiting.
 */
internal class OrphanEventBuffer(
    private val maxRows: Int = DEFAULT_MAX_ROWS,
    private val retentionMs: Long = DEFAULT_RETENTION_MS
) {
    // Starts true so the first drain after process startup checks any persisted orphans from a
    // previous session; flips false as soon as the table is observed empty.
    private val hasPendingOrphans = AtomicBoolean(true)

    fun resetHintForAccountSwitch() {
        hasPendingOrphans.set(true)
    }

    suspend fun park(
        dao: WaDao,
        targetMessageId: String,
        eventType: String,
        payload: JSONObject,
        eventTs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (targetMessageId.isBlank()) return
        dao.enqueueOrphanEventBounded(
            event = OrphanEventEntity(
                targetMessageId = targetMessageId,
                eventType = eventType,
                payloadJson = payload.toString(),
                eventTs = eventTs,
                createdAt = nowMs
            ),
            maxRows = maxRows,
            retentionMs = retentionMs
        )
        hasPendingOrphans.set(true)
    }

    /**
     * Atomically takes and replays any waiting orphans for [targetMessageId] in exact arrival order.
     * Returns the number of orphan events replayed.
     */
    suspend fun drainForMessage(
        dao: WaDao,
        targetMessageId: String,
        replay: suspend (eventType: String, payload: JSONObject) -> Unit
    ): Int {
        if (targetMessageId.isBlank() || !hasPendingOrphans.get()) return 0
        val pending = dao.takeOrphanEventsForMessage(targetMessageId)
        if (pending.isEmpty()) {
            refreshEmptyHint(dao)
            return 0
        }
        var replayed = 0
        for (item in pending) {
            val payload = runCatching { JSONObject(item.payloadJson) }.getOrNull() ?: continue
            replay(item.eventType, payload)
            replayed++
        }
        refreshEmptyHint(dao)
        return replayed
    }

    /**
     * Batch-checks [targetMessageIds] (for example after `HISTORY_SYNC_BATCH`) and replays any
     * matching waiting orphans in exact arrival order per message.
     */
    suspend fun drainForMessages(
        dao: WaDao,
        targetMessageIds: Collection<String>,
        replay: suspend (eventType: String, payload: JSONObject) -> Unit
    ): Int {
        if (targetMessageIds.isEmpty() || !hasPendingOrphans.get()) return 0
        val distinctIds = targetMessageIds.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        if (distinctIds.isEmpty()) return 0

        val matchingIds = ArrayList<String>()
        var idx = 0
        while (idx < distinctIds.size) {
            val end = minOf(idx + BULK_DB_TX_BATCH_SIZE, distinctIds.size)
            matchingIds.addAll(dao.getOrphanTargetMessageIds(distinctIds.subList(idx, end)))
            idx = end
        }
        if (matchingIds.isEmpty()) {
            refreshEmptyHint(dao)
            return 0
        }

        var totalReplayed = 0
        for (targetId in matchingIds) {
            val pending = dao.takeOrphanEventsForMessage(targetId)
            for (item in pending) {
                val payload = runCatching { JSONObject(item.payloadJson) }.getOrNull() ?: continue
                replay(item.eventType, payload)
                totalReplayed++
            }
        }
        refreshEmptyHint(dao)
        return totalReplayed
    }

    private suspend fun refreshEmptyHint(dao: WaDao) {
        if (dao.countOrphanEvents() == 0) {
            hasPendingOrphans.set(false)
        }
    }

    companion object {
        const val DEFAULT_MAX_ROWS = 2000
        const val DEFAULT_RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    }
}
