package com.wa.beastclient.core.service

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Part A2.7 measurement harness & tracker test:
 * measures `JSONObject` parsing + entity extraction against Room `insertHistorySyncBatch` across
 * 2,000 realistic history-sync messages (8 x 250-message batches matching Rust's `BATCH_LIMIT`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HistorySyncJsonTimingTest {

    private lateinit var db: WaUiDatabase

    @Before
    fun setUp() {
        HistorySyncTimingTracker.reset()
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        HistorySyncTimingTracker.reset()
    }

    @Test
    fun trackerFormatsOnlyAfterSyncRuns() {
        assertNull(HistorySyncTimingTracker.formatDiagnosticsLine())
        HistorySyncTimingTracker.record(
            parseNs = 25_000_000L,
            totalNs = 500_000_000L,
            messageCount = 250
        )
        assertEquals(
            "History sync JSON timing: batches=1, messages=250, jsonParseMs=25, totalMs=500 (parse=5.0%)",
            HistorySyncTimingTracker.formatDiagnosticsLine()
        )
    }

    @Test
    fun measureHistorySyncJsonParseVsRoomWriteAcross2000Messages() = runBlocking {
        val dao = db.waDao()
        val batchCount = 8
        val msgsPerBatch = 250
        val chatCount = 40
        val rawBatches = (0 until batchCount).map { batchIdx ->
            buildRealisticHistoryBatchJson(
                batchIdx = batchIdx,
                msgsPerBatch = msgsPerBatch,
                chatCount = chatCount
            )
        }

        // Warm up JIT / SQLite prepared statements with 1 small batch.
        val warmup = JSONObject(rawBatches.first())
        val (warmChats, warmMsgs) = extractEntities(warmup)
        dao.insertHistorySyncBatch(warmChats, warmMsgs)

        var totalJsonParseNs = 0L
        var totalExtractNs = 0L
        var totalDbWriteNs = 0L
        var totalBytes = 0L

        for (raw in rawBatches) {
            totalBytes += raw.length
            val t0 = System.nanoTime()
            val obj = JSONObject(raw)
            val t1 = System.nanoTime()
            val (chats, msgs) = extractEntities(obj)
            val t2 = System.nanoTime()
            dao.insertHistorySyncBatch(chats, msgs)
            val t3 = System.nanoTime()

            totalJsonParseNs += (t1 - t0)
            totalExtractNs += (t2 - t1)
            totalDbWriteNs += (t3 - t2)
            HistorySyncTimingTracker.record(
                parseNs = (t1 - t0) + (t2 - t1),
                totalNs = t3 - t0,
                messageCount = msgs.size
            )
        }

        val totalNs = totalJsonParseNs + totalExtractNs + totalDbWriteNs
        val jsonOnlyPct = (totalJsonParseNs.toDouble() * 100.0) / totalNs.toDouble()
        val jsonPlusExtractPct = ((totalJsonParseNs + totalExtractNs).toDouble() * 100.0) / totalNs.toDouble()
        val line = HistorySyncTimingTracker.formatDiagnosticsLine().orEmpty()
        println(
            "[A2.7-BENCH] batches=$batchCount msgs=${batchCount * msgsPerBatch} payloadKB=${totalBytes / 1024} " +
                "jsonParseMs=${totalJsonParseNs / 1_000_000} extractMs=${totalExtractNs / 1_000_000} " +
                "dbWriteMs=${totalDbWriteNs / 1_000_000} totalMs=${totalNs / 1_000_000} " +
                "jsonOnlyPct=${"%.1f".format(jsonOnlyPct)}% jsonPlusExtractPct=${"%.1f".format(jsonPlusExtractPct)}%"
        )
        println("[A2.7-DIAG] $line")

        assertEquals(chatCount, dao.getAllChatsOnce().size)
        assertTrue(line.startsWith("History sync JSON timing: batches=8, messages=2000,"))
    }

    private fun buildRealisticHistoryBatchJson(
        batchIdx: Int,
        msgsPerBatch: Int,
        chatCount: Int
    ): String {
        val chats = JSONArray()
        for (c in 0 until chatCount) {
            chats.put(
                JSONObject()
                    .put("jid", "1555000${"%04d".format(c)}@s.whatsapp.net")
                    .put("name", "Contact $c")
                    .put("isGroup", c % 5 == 0)
                    .put("unreadCount", c % 3)
                    .put("archived", false)
                    .put("pinned", 0L)
                    .put("muteEndTime", 0L)
                    .put("lastTimestampMs", 1_700_000_000_000L + batchIdx * 100_000L + c * 1000L)
            )
        }
        val messages = JSONArray()
        val baseId = batchIdx * msgsPerBatch
        for (i in 0 until msgsPerBatch) {
            val seq = baseId + i
            val c = seq % chatCount
            val jid = "1555000${"%04d".format(c)}@s.whatsapp.net"
            messages.put(
                JSONObject()
                    .put("id", "A27_MSG_$seq")
                    .put("chatJid", jid)
                    .put("senderJid", jid)
                    .put("senderName", "Contact $c")
                    .put("isFromMe", seq % 2 == 0)
                    .put("timestamp", 1_700_000_000_000L + seq * 100L)
                    .put("body", "History sync benchmark message #$seq with realistic chat text and emoji 🎉")
                    .put("msgType", "TEXT")
                    .put("deliveryStatus", if (seq % 2 == 0) "READ" else "DELIVERED")
                    .put("isViewOnce", false)
                    .put("viewOnceState", "NONE")
                    .put("ephemeralDuration", 0)
                    .put("isForwarded", false)
                    .put("forwardingScore", 0)
            )
        }
        return JSONObject()
            .put("syncType", "RECENT")
            .put("progress", ((batchIdx + 1) * 100) / 8)
            .put("chats", chats)
            .put("messages", messages)
            .put("isFinal", batchIdx == 7)
            .toString()
    }

    private fun extractEntities(obj: JSONObject): Pair<List<ChatEntity>, List<MessageEntity>> {
        val chatsArr = obj.optJSONArray("chats")
        val chats = ArrayList<ChatEntity>(chatsArr?.length() ?: 0)
        if (chatsArr != null) {
            for (i in 0 until chatsArr.length()) {
                val c = chatsArr.optJSONObject(i) ?: continue
                chats.add(
                    ChatEntity(
                        jid = c.optString("jid"),
                        name = c.optString("name"),
                        isGroup = c.optBoolean("isGroup", false),
                        unreadCount = c.optInt("unreadCount", 0),
                        isArchived = c.optBoolean("archived", false),
                        lastMessageTimestamp = c.optLong("lastTimestampMs", 0L)
                    )
                )
            }
        }
        val msgsArr = obj.optJSONArray("messages")
        val msgs = ArrayList<MessageEntity>(msgsArr?.length() ?: 0)
        if (msgsArr != null) {
            for (i in 0 until msgsArr.length()) {
                val m = msgsArr.optJSONObject(i) ?: continue
                msgs.add(
                    MessageEntity(
                        id = m.optString("id"),
                        chatJid = m.optString("chatJid"),
                        senderJid = m.optString("senderJid"),
                        senderName = m.optString("senderName"),
                        isFromMe = m.optBoolean("isFromMe", false),
                        timestamp = m.optLong("timestamp", 0L),
                        body = m.optString("body"),
                        msgType = m.optString("msgType", "TEXT"),
                        deliveryStatus = m.optString("deliveryStatus", "DELIVERED")
                    )
                )
            }
        }
        return chats to msgs
    }
}
