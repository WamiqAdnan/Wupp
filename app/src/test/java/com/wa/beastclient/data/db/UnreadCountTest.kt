package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Part A3.7: the stored unread count moves with messages, in the same transaction, and marking
 * a chat read only writes what changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UnreadCountTest {
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao
    private val chat = "15550007777@s.whatsapp.net"

    @Before
    fun setUp() = runBlocking<Unit> {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
        dao.upsertChat(ChatEntity(jid = chat, name = "Unread"))
    }

    @After
    fun tearDown() = db.close()

    private fun incoming(id: String, ts: Long, status: String = "DELIVERED", type: String = "TEXT", body: String = "hi $id") =
        MessageEntity(
            id = id,
            chatJid = chat,
            senderJid = chat,
            timestamp = ts,
            body = body,
            msgType = type,
            deliveryStatus = status
        )

    private suspend fun status(id: String) = dao.getMessage(id)!!.deliveryStatus
    private suspend fun unread() = dao.getUnreadCount(chat)!!

    @Test
    fun markingAChatReadOnlyWritesTheUnreadMessages() = runBlocking {
        val old = (1..200).map { incoming("OLD$it", ts = it.toLong(), status = "READ") }
        dao.insertMessagesIgnore(old)
        dao.insertMessagesIgnore(
            listOf(
                incoming("N1", 1_001L),
                incoming("N2", 1_002L),
                incoming("N3", 1_003L),
                incoming("VOICE", 1_004L, status = "PLAYED", type = "PTT"),
                incoming("MINE", 1_005L).copy(isFromMe = true, deliveryStatus = "SENT")
            )
        )
        dao.updateUnreadCount(chat, 3)

        // Each written message also rewrites its search entry, so this number is the real cost.
        assertEquals("Only the three unread messages are written, not all 203", 3, dao.markChatRead(chat))
        assertEquals(0, unread())
        assertEquals("READ", status("N2"))
        assertEquals("A played voice note stays played", "PLAYED", status("VOICE"))
        assertEquals("Your own message is untouched", "SENT", status("MINE"))

        assertEquals("Reading it again writes nothing", 0, dao.markChatRead(chat))
        assertEquals("A chat already at 0 isn't written either", 0, dao.clearLocalUnread(chat))
    }

    @Test
    fun aPartialReadOnYourPhoneKeepsNewerMessagesCounted() = runBlocking {
        dao.insertMessagesIgnore((1..5).map { incoming("M$it", ts = it * 1_000L) })
        dao.updateUnreadCount(chat, 5)

        assertEquals(2, dao.markChatReadUpTo(chat, upToTs = 3_000L, readTs = 3_500L))
        assertEquals(2, unread())
        assertEquals("READ", status("M3"))
        assertEquals("DELIVERED", status("M4"))
        assertTrue(dao.getMessage("M1")!!.readAt > 0L)

        assertEquals("Reading the rest clears it", 0, dao.markChatReadUpTo(chat, upToTs = 9_000L, readTs = 9_000L))
        assertEquals(0, unread())
    }

    @Test
    fun aPartialReadNeverRaisesTheCount() = runBlocking {
        dao.insertMessagesIgnore((1..4).map { incoming("M$it", ts = it * 1_000L) })
        dao.updateUnreadCount(chat, 1)

        assertEquals(1, dao.markChatReadUpTo(chat, upToTs = 1_000L, readTs = 1_000L))
        assertEquals(1, unread())
    }

    @Test
    fun aChatAtZeroStaysAtZeroButItsMessagesStillGetMarked() = runBlocking {
        dao.insertMessagesIgnore((1..3).map { incoming("M$it", ts = it * 1_000L) })

        assertEquals(0, dao.markChatReadUpTo(chat, upToTs = 2_000L, readTs = 2_000L))
        assertEquals(0, unread())
        assertEquals("READ", status("M2"))
        assertEquals("DELIVERED", status("M3"))
    }

    @Test
    fun infoLinesAndEmptyPlaceholdersAreNotCounted() = runBlocking {
        dao.insertMessagesIgnore(
            listOf(
                incoming("SYS", 2_000L, type = "SYSTEM", body = "Ali joined"),
                incoming("BLANK", 3_000L, type = "UNKNOWN", body = ""),
                incoming("REAL", 4_000L)
            )
        )
        dao.updateUnreadCount(chat, 3)

        assertEquals(1, dao.markChatReadUpTo(chat, upToTs = 1_000L, readTs = 1_000L))
    }

    @Test
    fun theRecountStopsAtTheCurrentCount() = runBlocking {
        dao.insertMessagesIgnore((1..10).map { incoming("M$it", ts = it * 1_000L) })
        assertEquals(4, dao.countUnreadIncomingAfter(chat, afterTs = 0L, atMost = 4))
        assertEquals(10, dao.countUnreadIncomingAfter(chat, afterTs = 0L, atMost = 50))
        assertEquals(3, dao.countUnreadIncomingAfter(chat, afterTs = 7_000L, atMost = 50))
    }

    @Test
    fun markAsUnreadKeepsARealCount() = runBlocking {
        assertEquals(1, dao.markChatUnreadLocally(chat))
        assertEquals(1, unread())

        dao.updateUnreadCount(chat, 5)
        assertEquals("A chat with 5 unread doesn't drop to 1", 0, dao.markChatUnreadLocally(chat))
        assertEquals(5, unread())
    }

    @Test
    fun newMessagesCountUpAndAReadBringsItBackToZeroInStep() = runBlocking {
        for (i in 1..3) {
            dao.upsertIncomingMessageAndRefreshChat(incoming("LIVE$i", ts = i * 1_000L), "Unread", isGroup = false, incrementUnread = true)
        }
        assertEquals(3, unread())
        // The same message again (a resend from the server) doesn't count twice.
        dao.upsertIncomingMessageAndRefreshChat(incoming("LIVE3", ts = 3_000L), "Unread", isGroup = false, incrementUnread = true)
        assertEquals(3, unread())

        assertEquals(3, dao.markChatRead(chat))
        assertEquals(0, unread())

        dao.upsertIncomingMessageAndRefreshChat(incoming("LIVE4", ts = 4_000L), "Unread", isGroup = false, incrementUnread = true)
        assertEquals(1, unread())
        assertEquals("DELIVERED", status("LIVE4"))
    }

    @Test
    fun theRecountSeeksTheIndexFromTheReadPoint() {
        val plan = mutableListOf<String>()
        db.openHelper.readableDatabase.query(
            "EXPLAIN QUERY PLAN SELECT 1 FROM messages WHERE chat_jid = ? AND timestamp > ? AND is_from_me = 0 " +
                "AND delivery_status != 'READ' AND delivery_status != 'PLAYED' AND msg_type != 'SYSTEM' LIMIT ?",
            arrayOf<Any>(chat, 1_000L, 10)
        ).use { c ->
            val detail = c.getColumnIndex("detail")
            while (c.moveToNext()) plan += c.getString(detail)
        }
        val rendered = plan.joinToString(" | ")
        assertTrue("Should use the composite index, got: $rendered", rendered.contains("index_messages_chat_jid_timestamp_id"))
        assertTrue("Should start at the read point, got: $rendered", rendered.contains("timestamp>"))
        assertFalse("No full scan, got: $rendered", rendered.contains("SCAN messages"))
    }
}
