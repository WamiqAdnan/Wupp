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
        val lanes = KotlinEventLanes(
            KotlinEventLaneCapacities(call = 4, critical = 4, normal = 4, bulk = 2)
        )
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", """{"i":0}"""))
        assertTrue(lanes.sendBlocking("HISTORY_SYNC_BATCH", """{"i":1}"""))

        val entered = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val result = AtomicBoolean(true)

        val producerThread = Thread {
            entered.countDown()
            result.set(lanes.sendBlocking("HISTORY_SYNC_BATCH", """{"i":2}"""))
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
}
