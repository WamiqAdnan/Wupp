package com.wa.beastclient.core.perf

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PerfLabA1Test {

    private lateinit var app: Application
    private lateinit var db: WaUiDatabase

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        PerfDiagnosticsTracker.resetForTests()
    }

    @After
    fun tearDown() {
        db.close()
        PerfDiagnosticsTracker.resetForTests()
    }

    @Test
    fun eventReplayGivesIdenticalNumbersTwiceWithZeroDrops() = runBlocking {
        val file = DebugEventReplay.generateDeterministicBurstFile(
            context = app,
            fileName = "test_replay_1000.jsonl",
            messageCount = 1_000,
            chatCount = 25
        )
        val first = DebugEventReplay.replayJsonlFile(file = file, db = db)
        val second = DebugEventReplay.replayJsonlFile(file = file, db = db)

        assertEquals(1_000, first.eventCount)
        assertEquals(1_000, first.messagesApplied)
        assertEquals(25, first.chatsTouched)
        assertEquals(0, first.droppedEvents)

        assertEquals(first.eventCount, second.eventCount)
        assertEquals(first.messagesApplied, second.messagesApplied)
        assertEquals(first.chatsTouched, second.chatsTouched)
        assertEquals(0, second.droppedEvents)
    }

    @Test
    fun diagnosticsTrackerKeepsTop5SlowQueriesAndCountsDroppedEvents() {
        PerfDiagnosticsTracker.recordDroppedBridgeEvent(3)
        PerfDiagnosticsTracker.recordScreenJankLine("chat", "chat: 300 frames, 1.0% janky")
        for (i in 1..8) {
            PerfDiagnosticsTracker.recordDbQuery("SELECT * FROM messages WHERE id = $i", durationMs = i * 10L)
        }
        // Under threshold (5ms) should be ignored.
        PerfDiagnosticsTracker.recordDbQuery("SELECT 1", durationMs = 2L)

        assertEquals(3L, PerfDiagnosticsTracker.getDroppedBridgeEvents())
        val top5 = PerfDiagnosticsTracker.getTopSlowQueries()
        assertEquals(5, top5.size)
        assertEquals(80L, top5.first().durationMs)
        assertEquals(40L, top5.last().durationMs)

        val report = PerfDiagnosticsTracker.formatReportSection()
        assertTrue(report.contains("Dropped bridge events: 3"))
        assertTrue(report.contains("chat: 300 frames, 1.0% janky"))
        assertTrue(report.contains("80 ms"))
        assertTrue(report.contains("Java heap:"))
        assertTrue(report.contains("Native/Bitmap heap:"))
    }
}
