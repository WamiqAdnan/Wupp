package com.wa.beastclient.core.service

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Bounded suspending Kotlin event lanes (Part A2.5).
 *
 * Replaces the previous four `Channel.UNLIMITED` queues in [WaRealtimeService] with bounded
 * suspending channels matching the Rust priority lanes:
 * - [CALL]: dedicated lane for real-time VoIP signaling so calls never wait behind messages or sync.
 * - [CRITICAL]: live messages, receipts, edits, deletes, reactions, polls, pairing/connection (1024).
 * - [NORMAL]: chat/group/contact updates, media download updates, stickers, typing/presence (512).
 * - [BULK]: heavy history/contact/group/newsletter sync & alias batches (64 batches).
 */
internal enum class RealtimeEventRoute {
    CALL,
    CRITICAL,
    NORMAL,
    BULK
}

/** Routes each Rust bridge event type onto its bounded Kotlin lane (Part A2.5). */
internal fun resolveEventChannelRoute(eventType: String): RealtimeEventRoute = when (eventType) {
    // Dedicated call signaling lane — never shares a queue with messages or sync.
    "CALL_INCOMING",
    "CALL_STATE_UPDATE",
    "CALL_VIDEO_STATE",
    "CALL_KEYFRAME_NEEDED",
    "CALL_TERMINATED",
    "CALL_ACCEPTED_ELSEWHERE",
    "CALL_NETWORK" -> RealtimeEventRoute.CALL

    // Critical lane: live messages, receipts, edits, deletes, reactions, polls, lifecycle.
    "MESSAGE_UPSERT",
    "STATUS_UPSERT",
    "RECEIPT",
    "SERVER_ACK",
    "MESSAGE_EDIT",
    "MESSAGE_REVOKE",
    "MESSAGE_REACTION",
    "MESSAGE_PIN_IN_CHAT",
    "POLL_OPTIONS",
    "POLL_VOTE",
    "VIEW_ONCE_STRIPPED",
    "VIEW_ONCE_EXPIRED",
    "UNDECRYPTABLE_STUB",
    "CALL_LOG_UPSERT",
    "ENGINE_READY",
    "CONNECTION_STATE",
    "QR",
    "PAIR_CODE" -> RealtimeEventRoute.CRITICAL

    // Bulk lane: heavy background sync batches (bounded to 64 batches so heap stays flat).
    "HISTORY_SYNC_BATCH",
    "CONTACTS_SYNC_BATCH",
    "GROUPS_SYNC_BATCH",
    "NEWSLETTERS_SYNC_BATCH",
    "LID_PN_MAPPINGS",
    "MEMBER_LABELS_SYNC",
    "USERNAMES_UPDATE" -> RealtimeEventRoute.BULK

    // Normal lane: chat/profile/media/sticker updates, typing/presence, and safe default.
    "CHAT_META_UPDATE",
    "PROFILE_UPDATE",
    "MEDIA_DOWNLOADED",
    "MEDIA_DOWNLOAD_STATUS",
    "STICKER_ACTION",
    "FAVORITE_STICKERS",
    "MEMBER_LABEL_UPDATE",
    "PRESENCE",
    "CHAT_PRESENCE",
    "UPLOAD_PROGRESS" -> RealtimeEventRoute.NORMAL

    else -> RealtimeEventRoute.NORMAL
}

internal data class KotlinEventLaneCapacities(
    val call: Int = DEFAULT_CALL_CAPACITY,
    val critical: Int = DEFAULT_CRITICAL_CAPACITY,
    val normal: Int = DEFAULT_NORMAL_CAPACITY,
    val bulk: Int = DEFAULT_BULK_CAPACITY
) {
    companion object {
        const val DEFAULT_CALL_CAPACITY = 256
        const val DEFAULT_CRITICAL_CAPACITY = 1024
        const val DEFAULT_NORMAL_CAPACITY = 512
        const val DEFAULT_BULK_CAPACITY = 64
    }
}

internal data class KotlinEventLaneSnapshot(
    val callInFlight: Int,
    val criticalInFlight: Int,
    val normalInFlight: Int,
    val bulkInFlight: Int,
    val callPeak: Int,
    val criticalPeak: Int,
    val normalPeak: Int,
    val bulkPeak: Int,
    val backpressureWaits: Long,
    val closedDrops: Long,
    /** Bulk events parked here while the engine is told to hold Bulk delivery. */
    val bulkOverflow: Int = 0,
    val bulkOverflowPeak: Int = 0,
    /** How many times the app asked the engine to hold Bulk delivery. */
    val bulkPauses: Long = 0L,
    val bulkPaused: Boolean = false,
    /** Times a lane count would have dropped below 0 (should always be 0). */
    val countFloorHits: Long = 0L
)

/**
 * Owns the four bounded suspending Kotlin channels and applies backpressure when any lane is full
 * so heavy sync bursts keep Android heap usage flat instead of queuing unboundedly in RAM.
 */
internal class KotlinEventLanes(
    val capacities: KotlinEventLaneCapacities = KotlinEventLaneCapacities(),
    /**
     * Tells the engine to hold (`true`) or resume (`false`) Bulk delivery. When the Bulk lane is
     * full, the JNI pump thread must not block on it: that thread also carries live messages and
     * calls, which would then wait behind a whole history batch being saved.
     */
    private val onBulkDeliveryPaused: (Boolean) -> Unit = {}
) {
    private val callChannel = Channel<Pair<String, String>>(
        capacity = capacities.call.coerceAtLeast(1),
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    private val criticalChannel = Channel<Pair<String, String>>(
        capacity = capacities.critical.coerceAtLeast(1),
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    private val normalChannel = Channel<Pair<String, String>>(
        capacity = capacities.normal.coerceAtLeast(1),
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    private val bulkChannel = Channel<Pair<String, String>>(
        capacity = capacities.bulk.coerceAtLeast(1),
        onBufferOverflow = BufferOverflow.SUSPEND
    )

    private val callInFlight = AtomicInteger(0)
    private val criticalInFlight = AtomicInteger(0)
    private val normalInFlight = AtomicInteger(0)
    private val bulkInFlight = AtomicInteger(0)

    private val callPeak = AtomicInteger(0)
    private val criticalPeak = AtomicInteger(0)
    private val normalPeak = AtomicInteger(0)
    private val bulkPeak = AtomicInteger(0)

    private val backpressureWaits = AtomicLong(0L)
    private val closedDrops = AtomicLong(0L)

    // Times a lane count would have gone below 0. Should stay 0; anything else means a count bug.
    private val countFloorHits = AtomicLong(0L)

    // Bulk overflow: at most about one JNI batch lands here before the engine stops sending Bulk.
    private val bulkLock = Any()
    private val bulkOverflow = ArrayDeque<Pair<String, String>>()
    private var bulkPaused = false
    private val bulkPauses = AtomicLong(0L)
    private val bulkOverflowPeak = AtomicInteger(0)
    private val bulkResumeDepth: Int = (capacities.bulk.coerceAtLeast(1) / 2)

    fun channelFor(route: RealtimeEventRoute): Channel<Pair<String, String>> = when (route) {
        RealtimeEventRoute.CALL -> callChannel
        RealtimeEventRoute.CRITICAL -> criticalChannel
        RealtimeEventRoute.NORMAL -> normalChannel
        RealtimeEventRoute.BULK -> bulkChannel
    }

    fun allRoutes(): List<RealtimeEventRoute> = RealtimeEventRoute.entries

    /**
     * Enqueues an event onto its bounded lane from a non-suspending thread (such as the Rust JNI
     * pump thread). Uses a zero-allocation `trySend` fast path when buffer space is available, and
     * suspends via `runBlocking { channel.send(...) }` only when the bounded lane is full.
     */
    fun sendBlocking(eventType: String, payloadJson: String): Boolean {
        val route = resolveEventChannelRoute(eventType)
        val item = eventType to payloadJson
        if (route == RealtimeEventRoute.BULK) return offerBulkWithoutBlocking(item)
        val channel = channelFor(route)

        // Count first: the consumer may take the item and uncount it before trySend returns.
        recordEnqueued(route)
        val fast = channel.trySend(item)
        if (fast.isSuccess) return true
        if (fast.isClosed) {
            undoEnqueued(route)
            closedDrops.incrementAndGet()
            return false
        }

        backpressureWaits.incrementAndGet()
        return try {
            runBlocking { channel.send(item) }
            true
        } catch (_: Throwable) {
            undoEnqueued(route)
            closedDrops.incrementAndGet()
            false
        }
    }

    /** Suspending enqueue onto the bounded lane for coroutine callers and tests. */
    suspend fun sendSuspending(eventType: String, payloadJson: String): Boolean {
        val route = resolveEventChannelRoute(eventType)
        val channel = channelFor(route)
        val item = eventType to payloadJson

        // Count first: the consumer may take the item and uncount it before trySend returns.
        recordEnqueued(route)
        val fast = channel.trySend(item)
        if (fast.isSuccess) return true
        if (fast.isClosed) {
            undoEnqueued(route)
            closedDrops.incrementAndGet()
            return false
        }

        backpressureWaits.incrementAndGet()
        return try {
            channel.send(item)
            true
        } catch (_: Throwable) {
            undoEnqueued(route)
            closedDrops.incrementAndGet()
            false
        }
    }

    /**
     * Bulk enqueue for the JNI pump thread. Never blocks: if the Bulk lane is full (or older Bulk
     * events are already parked), the event is parked in order and the engine is asked to hold
     * Bulk delivery. Live messages and calls keep flowing meanwhile.
     */
    private fun offerBulkWithoutBlocking(item: Pair<String, String>): Boolean {
        synchronized(bulkLock) {
            if (bulkOverflow.isEmpty()) {
                recordEnqueued(RealtimeEventRoute.BULK)
                val res = bulkChannel.trySend(item)
                if (res.isSuccess) return true
                undoEnqueued(RealtimeEventRoute.BULK)
                if (res.isClosed) {
                    closedDrops.incrementAndGet()
                    return false
                }
            }
            bulkOverflow.addLast(item)
            bulkOverflowPeak.accumulateAndGet(bulkOverflow.size, ::maxOf)
            if (!bulkPaused) {
                bulkPaused = true
                bulkPauses.incrementAndGet()
            }
            // Repeat the request on every parked event: it's cheap and self-heals if the engine
            // reset its own flag (for example after a new callback was installed).
            notifyBulkDeliveryPaused(true)
            return true
        }
    }

    /** Moves parked Bulk events into the lane as room frees up, then resumes Bulk delivery. */
    private fun refillBulkFromOverflow() {
        synchronized(bulkLock) {
            while (bulkOverflow.isNotEmpty()) {
                recordEnqueued(RealtimeEventRoute.BULK)
                val res = bulkChannel.trySend(bulkOverflow.first())
                if (!res.isSuccess) {
                    undoEnqueued(RealtimeEventRoute.BULK)
                    break
                }
                bulkOverflow.removeFirst()
            }
            if (bulkPaused && bulkOverflow.isEmpty() && bulkInFlight.get() <= bulkResumeDepth) {
                bulkPaused = false
                notifyBulkDeliveryPaused(false)
            }
        }
    }

    private fun notifyBulkDeliveryPaused(paused: Boolean) {
        runCatching { onBulkDeliveryPaused(paused) }
    }

    /**
     * Marks one item as taken by the consumer for [route]. Every send path counts an item before
     * it can reach the channel, so this never runs ahead of the matching count. The floor at 0 is
     * only a guard; [countFloorHits] shows if it was ever needed.
     */
    fun recordDequeued(route: RealtimeEventRoute) {
        decrementInFlight(route)
        if (route == RealtimeEventRoute.BULK) refillBulkFromOverflow()
    }

    /** Takes back a count for an item that never made it into the channel. */
    private fun undoEnqueued(route: RealtimeEventRoute) {
        decrementInFlight(route)
    }

    private fun decrementInFlight(route: RealtimeEventRoute) {
        val before = inFlightCounter(route).getAndUpdate { cur -> (cur - 1).coerceAtLeast(0) }
        if (before <= 0) countFloorHits.incrementAndGet()
    }

    /** Drains any currently buffered items across all four lanes (used on account/session reset). */
    fun drainAllPending() {
        val wasPaused = synchronized(bulkLock) {
            bulkOverflow.clear()
            val paused = bulkPaused
            bulkPaused = false
            paused
        }
        for (route in RealtimeEventRoute.entries) {
            val ch = channelFor(route)
            while (ch.tryReceive().isSuccess) {
                decrementInFlight(route)
            }
        }
        if (wasPaused) notifyBulkDeliveryPaused(false)
    }

    /**
     * Gracefully closes all four channels so no new items are accepted while consumers finish
     * draining any items already buffered.
     */
    fun close() {
        callChannel.close()
        criticalChannel.close()
        normalChannel.close()
        bulkChannel.close()
    }

    /**
     * Immediately cancels all four channels, discarding buffered items and unblocking any producer
     * suspended on backpressure (used during service teardown).
     */
    fun cancel() {
        synchronized(bulkLock) {
            bulkOverflow.clear()
            bulkPaused = false
        }
        callChannel.cancel()
        criticalChannel.cancel()
        normalChannel.cancel()
        bulkChannel.cancel()
        // Buffered items were thrown away without being taken, so nothing is in flight anymore.
        for (route in RealtimeEventRoute.entries) inFlightCounter(route).set(0)
    }

    fun snapshot(): KotlinEventLaneSnapshot = KotlinEventLaneSnapshot(
        callInFlight = callInFlight.get(),
        criticalInFlight = criticalInFlight.get(),
        normalInFlight = normalInFlight.get(),
        bulkInFlight = bulkInFlight.get(),
        callPeak = callPeak.get(),
        criticalPeak = criticalPeak.get(),
        normalPeak = normalPeak.get(),
        bulkPeak = bulkPeak.get(),
        backpressureWaits = backpressureWaits.get(),
        closedDrops = closedDrops.get(),
        bulkOverflow = synchronized(bulkLock) { bulkOverflow.size },
        bulkOverflowPeak = bulkOverflowPeak.get(),
        bulkPauses = bulkPauses.get(),
        bulkPaused = synchronized(bulkLock) { bulkPaused },
        countFloorHits = countFloorHits.get()
    )

    fun formatDiagnosticsLine(): String {
        val s = snapshot()
        return "Kotlin event lanes: inFlight=[call=${s.callInFlight}, crit=${s.criticalInFlight}, " +
            "norm=${s.normalInFlight}, bulk=${s.bulkInFlight}], " +
            "peak=[call=${s.callPeak}/${capacities.call}, crit=${s.criticalPeak}/${capacities.critical}, " +
            "norm=${s.normalPeak}/${capacities.normal}, bulk=${s.bulkPeak}/${capacities.bulk}], " +
            "backpressureWaits=${s.backpressureWaits}, closedDrops=${s.closedDrops}, " +
            "bulkPauses=${s.bulkPauses}, bulkParkedPeak=${s.bulkOverflowPeak}" +
            (if (s.bulkPaused) ", bulkPausedNow" else "") +
            (if (s.countFloorHits > 0L) ", countFloorHits=${s.countFloorHits}" else "")
    }

    private fun recordEnqueued(route: RealtimeEventRoute) {
        val depth = inFlightCounter(route).incrementAndGet()
        peakCounter(route).accumulateAndGet(depth, ::maxOf)
    }

    private fun inFlightCounter(route: RealtimeEventRoute): AtomicInteger = when (route) {
        RealtimeEventRoute.CALL -> callInFlight
        RealtimeEventRoute.CRITICAL -> criticalInFlight
        RealtimeEventRoute.NORMAL -> normalInFlight
        RealtimeEventRoute.BULK -> bulkInFlight
    }

    private fun peakCounter(route: RealtimeEventRoute): AtomicInteger = when (route) {
        RealtimeEventRoute.CALL -> callPeak
        RealtimeEventRoute.CRITICAL -> criticalPeak
        RealtimeEventRoute.NORMAL -> normalPeak
        RealtimeEventRoute.BULK -> bulkPeak
    }
}
