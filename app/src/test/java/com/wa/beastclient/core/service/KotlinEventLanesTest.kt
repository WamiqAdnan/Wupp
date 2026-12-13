package com.wa.beastclient.core.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class KotlinEventLanesTest {

    @Test
    fun defaultCapacitiesMatchA25Spec() {
        val lanes = KotlinEventLanes()
        assertEquals(256, lanes.capacities.call)
        assertEquals(1024, lanes.capacities.critical)
        assertEquals(512, lanes.capacities.normal)
        assertEquals(64, lanes.capacities.bulk)
        lanes.close()
    }

    @Test
    fun bulkSyncAppliesSuspendingBackpressureAndKeepsDepthBoundedWithZeroDrops() = runBlocking {
        val lanes = KotlinEventLanes()
        val totalBatches = 500
        val received = mutableListOf<String>()

        val consumer = launch(Dispatchers.Default) {
            val ch = lanes.channelFor(RealtimeEventRoute.BULK)
            for ((eventType, payload) in ch) {
                lanes.recordDequeued(RealtimeEventRoute.BULK)
                assertEquals("HISTORY_SYNC_BATCH", eventType)
                received.add(payload)
                if (received.size % 16 == 0) {
                    delay(1)
                }
            }
        }

        val producer = launch(Dispatchers.IO) {
            for (i in 0 until totalBatches) {
                assertTrue(lanes.sendSuspending("HISTORY_SYNC_BATCH", """{"batch":$i}"""))
            }
            lanes.close()
        }

        producer.join()
        consumer.join()

        assertEquals(totalBatches, received.size)
        assertEquals("""{"batch":0}""", received.first())
        assertEquals("""{"batch":499}""", received.last())

        val snap = lanes.snapshot()
        assertEquals(0, snap.bulkInFlight)
        assertEquals(0L, snap.closedDrops)
        assertTrue(
            "expected Bulk peak depth to stay bounded <= 66 (64 buffered + 1 suspended sender + 1 in-flight receive), was ${snap.bulkPeak}",
            snap.bulkPeak <= KotlinEventLaneCapacities.DEFAULT_BULK_CAPACITY + 2
        )
        assertTrue(
            "expected backpressure waits during 500-batch flood over 64-batch lane",
            snap.backpressureWaits > 0L
        )
    }

    @Test
    fun fullBulkLaneNeverBlocksCallsOrLiveCriticalMessages() = runBlocking {
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 8, critical = 16, normal = 8, bulk = 4)
        )

        // Fill Bulk completely (4/4) with no consumer running.
        repeat(4) { i ->
            assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", """{"b":$i}"""))
        }
        assertEquals(4, lanes.snapshot().bulkInFlight)

        // Calls and Critical messages must still pass through immediately with zero waits.
        assertTrue(lanes.sendBlocking("CALL_INCOMING", """{"callId":"c1"}"""))
        assertTrue(lanes.sendBlocking("MESSAGE_UPSERT", """{"id":"m1"}"""))
        assertEquals(0L, lanes.snapshot().backpressureWaits)

        val callEvent = lanes.channelFor(RealtimeEventRoute.CALL).receive()
        lanes.recordDequeued(RealtimeEventRoute.CALL)
        val critEvent = lanes.channelFor(RealtimeEventRoute.CRITICAL).receive()
        lanes.recordDequeued(RealtimeEventRoute.CRITICAL)

        assertEquals("CALL_INCOMING" to """{"callId":"c1"}""", callEvent)
        assertEquals("MESSAGE_UPSERT" to """{"id":"m1"}""", critEvent)
        lanes.cancel()
    }

    @Test
    fun cancelUnblocksProducerWaitingInSendBlocking() {
        // Critical still waits when full (keeps order); only Bulk parks instead of blocking.
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 4, critical = 2, normal = 4, bulk = 2)
        )
        assertTrue(lanes.sendBlocking("MESSAGE_UPSERT", """{"i":0}"""))
        assertTrue(lanes.sendBlocking("MESSAGE_UPSERT", """{"i":1}"""))

        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val result = AtomicBoolean(true)

        val producerThread = Thread {
            entered.countDown()
            result.set(lanes.sendBlocking("MESSAGE_UPSERT", """{"i":2}"""))
            finished.countDown()
        }
        producerThread.start()

        assertTrue(entered.await(2, TimeUnit.SECONDS))
        Thread.sleep(30)
        lanes.cancel()

        assertTrue(
            "cancel() must unblock sendBlocking() promptly",
            finished.await(2, TimeUnit.SECONDS)
        )
        assertFalse(result.get())
        assertTrue(lanes.snapshot().backpressureWaits >= 1L)
        assertTrue(lanes.snapshot().closedDrops >= 1L)
    }

    @Test
    fun drainAllPendingClearsBufferedItemsAndFormatsDiagnostics() = runBlocking {
        val lanes = KotlinEventLanes()
        lanes.sendSuspending("CALL_INCOMING", "{}")
        lanes.sendSuspending("MESSAGE_UPSERT", "{}")
        lanes.sendSuspending("CHAT_META_UPDATE", "{}")
        lanes.sendSuspending("HISTORY_SYNC_BATCH", "{}")

        val before = lanes.snapshot()
        assertEquals(1, before.callInFlight)
        assertEquals(1, before.criticalInFlight)
        assertEquals(1, before.normalInFlight)
        assertEquals(1, before.bulkInFlight)

        val diag = lanes.formatDiagnosticsLine()
        assertTrue(diag.contains("peak=[call=1/256, crit=1/1024, norm=1/512, bulk=1/64]"))

        lanes.drainAllPending()
        val after = lanes.snapshot()
        assertEquals(0, after.callInFlight)
        assertEquals(0, after.criticalInFlight)
        assertEquals(0, after.normalInFlight)
        assertEquals(0, after.bulkInFlight)

        // Confirm channels are still open after drainAllPending()
        val next = async {
            val item = lanes.channelFor(RealtimeEventRoute.CRITICAL).receive()
            lanes.recordDequeued(RealtimeEventRoute.CRITICAL)
            item
        }
        assertTrue(lanes.sendSuspending("RECEIPT", """{"ok":true}"""))
        assertEquals("RECEIPT" to """{"ok":true}""", next.await())
        lanes.close()
    }

    @Test
    fun fullBulkLaneParksEventsAndPausesEngineInsteadOfBlockingThePump() {
        val pauseCalls = mutableListOf<Boolean>()
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 4, critical = 4, normal = 4, bulk = 2),
            onBulkDeliveryPaused = { paused -> synchronized(pauseCalls) { pauseCalls.add(paused) } }
        )
        val bulk = lanes.channelFor(RealtimeEventRoute.BULK)

        // Lane holds 2; the 3rd and 4th must return at once (parked), not block the pump thread.
        val done = CountDownLatch(1)
        val results = mutableListOf<Boolean>()
        Thread {
            repeat(4) { i -> results.add(lanes.sendBlocking("HISTORY_SYNC_BATCH", """{"b":$i}""")) }
            done.countDown()
        }.start()
        assertTrue("sendBlocking must not block on a full Bulk lane", done.await(2, TimeUnit.SECONDS))
        assertEquals(listOf(true, true, true, true), results)

        // A live message right behind the parked Bulk events goes straight through.
        assertTrue(lanes.sendBlocking("MESSAGE_UPSERT", """{"id":"live"}"""))
        assertEquals(0L, lanes.snapshot().backpressureWaits)

        val parked = lanes.snapshot()
        assertEquals(2, parked.bulkOverflow)
        assertTrue(parked.bulkPaused)
        assertEquals(1L, parked.bulkPauses)
        assertEquals(true, synchronized(pauseCalls) { pauseCalls.first() })

        // Consuming refills from the parked events in order, then resumes at half capacity.
        val order = mutableListOf<String>()
        repeat(4) {
            val item = bulk.tryReceive().getOrNull()!!
            lanes.recordDequeued(RealtimeEventRoute.BULK)
            order.add(item.second)
        }
        assertEquals(listOf("""{"b":0}""", """{"b":1}""", """{"b":2}""", """{"b":3}"""), order)
        val after = lanes.snapshot()
        assertEquals(0, after.bulkOverflow)
        assertFalse(after.bulkPaused)
        assertEquals(false, synchronized(pauseCalls) { pauseCalls.last() })
        lanes.cancel()
    }

    @Test
    fun drainAllPendingDropsParkedBulkAndResumesEngine() {
        val pauseCalls = mutableListOf<Boolean>()
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 4, critical = 4, normal = 4, bulk = 1),
            onBulkDeliveryPaused = { paused -> pauseCalls.add(paused) }
        )
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", "{}"))
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", "{}"))
        assertTrue(lanes.snapshot().bulkPaused)

        lanes.drainAllPending()
        val s = lanes.snapshot()
        assertEquals(0, s.bulkOverflow)
        assertEquals(0, s.bulkInFlight)
        assertFalse(s.bulkPaused)
        assertEquals(false, pauseCalls.last())

        // Fresh Bulk events flow normally again.
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", "{}"))
        assertEquals(1, lanes.snapshot().bulkInFlight)
        lanes.cancel()
    }

    /**
     * Each send path used to count an item only after handing it to the channel. A fast consumer
     * could take it and uncount it first (the floor at 0 swallowed that), leaving the count one too
     * high for good. Here producers and consumers race hard on every path; every count must end at
     * exactly 0 and the floor must never be hit.
     */
    @Test
    fun countsEndAtZeroWhenConsumersRaceProducersOnEveryPath() = runBlocking {
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 2, critical = 2, normal = 2, bulk = 2),
            onBulkDeliveryPaused = {}
        )
        val perPath = 20_000
        val received = java.util.concurrent.atomic.AtomicInteger(0)
        val consumers = RealtimeEventRoute.entries.map { route ->
            launch(Dispatchers.Default) {
                for (item in lanes.channelFor(route)) {
                    lanes.recordDequeued(route)
                    received.incrementAndGet()
                }
            }
        }
        // sendBlocking from plain threads (the JNI pump), sendSuspending from coroutines.
        val threads = listOf("CALL_INCOMING", "MESSAGE_UPSERT", "HISTORY_SYNC_BATCH").map { type ->
            Thread { repeat(perPath) { assertTrue(lanes.sendBlocking(type, "{}")) } }.apply { start() }
        }
        val suspending = launch(Dispatchers.IO) {
            repeat(perPath) { assertTrue(lanes.sendSuspending("PRESENCE", "{}")) }
        }
        threads.forEach { it.join() }
        suspending.join()

        // Parked Bulk events reach the channel only as the consumer frees room, so wait for all.
        val deadline = System.currentTimeMillis() + 10_000
        while (received.get() < perPath * 4 && System.currentTimeMillis() < deadline) delay(5)
        assertEquals(perPath * 4, received.get())

        val s = lanes.snapshot()
        assertEquals(0, s.callInFlight)
        assertEquals(0, s.criticalInFlight)
        assertEquals(0, s.normalInFlight)
        assertEquals(0, s.bulkInFlight)
        assertEquals(0, s.bulkOverflow)
        assertFalse("Bulk must not stay paused once everything is consumed", s.bulkPaused)
        assertEquals(0L, s.countFloorHits)
        assertFalse(lanes.formatDiagnosticsLine().contains("countFloorHits"))
        lanes.close()
        consumers.forEach { it.join() }
    }

    @Test
    fun failedSendsTakeTheirCountBack() = runBlocking {
        val lanes = KotlinEventLanes(KotlinEventLaneCapacities(call = 1, critical = 1, normal = 1, bulk = 1))
        lanes.close()
        assertFalse(lanes.sendBlocking("MESSAGE_UPSERT", "{}"))
        assertFalse(lanes.sendSuspending("PRESENCE", "{}"))
        assertFalse(lanes.sendBlocking("HISTORY_SYNC_BATCH", "{}"))
        val s = lanes.snapshot()
        assertEquals(0, s.criticalInFlight)
        assertEquals(0, s.normalInFlight)
        assertEquals(0, s.bulkInFlight)
        assertEquals(3L, s.closedDrops)
        assertEquals(0L, s.countFloorHits)
    }

    @Test
    fun cancelClearsCountsForThrownAwayItems() {
        val lanes = KotlinEventLanes(KotlinEventLaneCapacities(call = 4, critical = 4, normal = 4, bulk = 4))
        assertTrue(lanes.sendBlocking("MESSAGE_UPSERT", "{}"))
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", "{}"))
        lanes.cancel()
        val s = lanes.snapshot()
        assertEquals(0, s.criticalInFlight)
        assertEquals(0, s.bulkInFlight)
    }
}
