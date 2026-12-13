package com.wa.beastclient.core.service

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Part A2.9 kill-test:
 * verifies that events are acknowledged ONLY AFTER Room commits them, and that a simulated
 * mid-sync process kill leaves unacknowledged batches unacked so restarting resumes cleanly
 * into the same Room database with zero lost messages and zero duplicates.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BridgeEventAckKillTest {

    @Test
    fun midSyncProcessKillResumesUnackedBatchesIntoRoomWithZeroLoss() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("a29_kill_test.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()

        // Simulated Rust wa_event_journal: 5 history batches (seq 1..5, 100 messages each).
        val journal = LinkedHashMap<Long, Pair<List<ChatEntity>, List<MessageEntity>>>()
        val chat = ChatEntity(
            jid = "sync_chat@s.whatsapp.net",
            name = "Sync Chat",
            lastMessageTimestamp = 1_700_000_000_000L
        )
        for (seq in 1L..5L) {
            val msgs = (0 until 100).map { i ->
                val globalIdx = ((seq - 1L) * 100L + i).toInt()
                MessageEntity(
                    id = "KILL_MSG_$globalIdx",
                    chatJid = chat.jid,
                    senderJid = chat.jid,
                    senderName = "Sync Chat",
                    isFromMe = false,
                    timestamp = 1_700_000_000_000L + globalIdx * 10L,
                    body = "Message #$globalIdx"
                )
            }
            journal[seq] = listOf(chat) to msgs
        }

        // Session 1: commits batches 1 & 2 to Room and acks them, then dies before batch 3 commits.
        val db1 = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            val ackBatcher = BridgeEventAckBatcher(scope = this) { seqs ->
                for (s in seqs) journal.remove(s)
            }
            val dao = db1.waDao()
            for ((seq, payload) in journal.entries.toList()) {
                if (seq == 3L) {
                    // Simulated SIGKILL mid-sync BEFORE batch 3 commits to Room!
                    break
                }
                dao.insertHistorySyncBatch(payload.first, payload.second)
                ackBatcher.ack(seq, immediate = true)
            }
            assertEquals(200, dao.getMessagesForChat(chat.jid).size)
            assertEquals(listOf(3L, 4L, 5L), journal.keys.toList())
        } finally {
            db1.close()
        }

        // Session 2 (after process restart): reopen Room, replay remaining unacked journal rows 3..5.
        val db2 = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            val ackBatcher = BridgeEventAckBatcher(scope = this) { seqs ->
                for (s in seqs) journal.remove(s)
            }
            val dao = db2.waDao()
            for ((seq, payload) in journal.entries.toList()) {
                dao.insertHistorySyncBatch(payload.first, payload.second)
                ackBatcher.ack(seq, immediate = true)
            }
            assertTrue("all journal rows must be acknowledged after resume", journal.isEmpty())
            val stored = dao.getMessagesForChat(chat.jid)
            assertEquals("all 500 messages must exist with 0 loss and 0 duplicates", 500, stored.size)
            assertEquals(500, stored.map { it.id }.distinct().size)
        } finally {
            db2.close()
            dbFile.delete()
        }
    }

    @Test
    fun ackBatcherCoalescesBurstsAndFlushesImmediatelyOnSyncOrShutdown() = runBlocking {
        val sentBatches = mutableListOf<List<Long>>()
        val batcher = BridgeEventAckBatcher(
            scope = this,
            maxBatchSize = 4,
            flushDelayMs = 10_000L
        ) { seqs ->
            sentBatches.add(seqs.toList())
        }

        // Non-immediate acks coalesce until maxBatchSize (4).
        batcher.ack(0L) // ignored
        batcher.ack(1L)
        batcher.ack(2L)
        batcher.ack(3L)
        assertTrue(sentBatches.isEmpty())

        batcher.ack(4L)
        assertEquals(listOf(listOf(1L, 2L, 3L, 4L)), sentBatches)

        // Immediate ack (HISTORY_SYNC_BATCH) flushes right away along with any buffered seqs.
        batcher.ack(5L)
        batcher.ack(6L, immediate = true)
        assertEquals(listOf(listOf(1L, 2L, 3L, 4L), listOf(5L, 6L)), sentBatches)

        // flushNow() drains any remaining buffered seqs on shutdown.
        batcher.ack(7L)
        batcher.flushNow()
        assertEquals(listOf(listOf(1L, 2L, 3L, 4L), listOf(5L, 6L), listOf(7L)), sentBatches)
    }
}
