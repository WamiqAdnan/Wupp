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
    "CHAT_PRESENCE" -> RealtimeEventRoute.NORMAL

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
    val closedDrops: Long
)

/**
 * Owns the four bounded suspending Kotlin channels and applies backpressure when any lane is full
 * so heavy sync bursts keep Android heap usage flat instead of queuing unboundedly in RAM.
 */
internal class KotlinEventLanes(
    val capacities: KotlinEventLaneCapacities = KotlinEventLaneCapacities()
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
        val channel = channelFor(route)
        val item = eventType to payloadJson

        val fast = channel.trySend(item)
        if (fast.isSuccess) {
            recordEnqueued(route)
            return true
        }
        if (fast.isClosed) {
            closedDrops.incrementAndGet()
            return false
        }

        backpressureWaits.incrementAndGet()
        recordEnqueued(route)
        return try {
            runBlocking { channel.send(item) }
            true
        } catch (_: Throwable) {
            recordDequeued(route)
            closedDrops.incrementAndGet()
            false
        }
    }

    /** Suspending enqueue onto the bounded lane for coroutine callers and tests. */
    suspend fun sendSuspending(eventType: String, payloadJson: String): Boolean {
        val route = resolveEventChannelRoute(eventType)
        val channel = channelFor(route)
        val item = eventType to payloadJson

        val fast = channel.trySend(item)
        if (fast.isSuccess) {
            recordEnqueued(route)
            return true
        }
        if (fast.isClosed) {
            closedDrops.incrementAndGet()
            return false
        }

        backpressureWaits.incrementAndGet()
        recordEnqueued(route)
        return try {
            channel.send(item)
            true
        } catch (_: Throwable) {
            recordDequeued(route)
            closedDrops.incrementAndGet()
            false
        }
    }

    /** Marks one item as dequeued by the consumer for [route]. */
    fun recordDequeued(route: RealtimeEventRoute) {
        inFlightCounter(route).updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
    }

    /** Drains any currently buffered items across all four lanes (used on account/session reset). */
    fun drainAllPending() {
        for (route in RealtimeEventRoute.entries) {
            val ch = channelFor(route)
            while (ch.tryReceive().isSuccess) {
                recordDequeued(route)
            }
        }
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
        callChannel.cancel()
        criticalChannel.cancel()
        normalChannel.cancel()
        bulkChannel.cancel()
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
        closedDrops = closedDrops.get()
    )

    fun formatDiagnosticsLine(): String {
        val s = snapshot()
        return "Kotlin event lanes: inFlight=[call=${s.callInFlight}, crit=${s.criticalInFlight}, " +
            "norm=${s.normalInFlight}, bulk=${s.bulkInFlight}], " +
            "peak=[call=${s.callPeak}/${capacities.call}, crit=${s.criticalPeak}/${capacities.critical}, " +
            "norm=${s.normalPeak}/${capacities.normal}, bulk=${s.bulkPeak}/${capacities.bulk}], " +
            "backpressureWaits=${s.backpressureWaits}, closedDrops=${s.closedDrops}"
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
