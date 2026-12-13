package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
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

/** Part A3.6: one chat list query with a capped last-message line, and batched last seen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatListQueryTest {
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
    }

    @After
    fun tearDown() = db.close()

    private fun chat(jid: String, ts: Long, preview: String = "hi", pinned: Boolean = false, pinOrder: Long = 0L, archived: Boolean = false) =
        ChatEntity(
            jid = jid,
            name = jid.substringBefore("@"),
            isPinned = pinned,
            pinOrder = pinOrder,
            isArchived = archived,
            lastMessageId = "last-$jid",
            lastMessagePreview = preview,
            lastMessageTimestamp = ts
        )

    @Test
    fun listColumnsNameEveryColumnOfTheChatsTableOnce() {
        val tableColumns = mutableListOf<String>()
        db.openHelper.readableDatabase.query("PRAGMA table_info(chats)").use { c ->
            val nameCol = c.getColumnIndex("name")
            while (c.moveToNext()) tableColumns += c.getString(nameCol)
        }
        val listed = CHAT_LIST_COLUMNS
            .replace(Regex("""substr\([^)]*\)\s+AS\s+(\w+)"""), "$1")
            .split(',')
            .map { it.trim() }
        assertEquals("A column added to chats must be added to CHAT_LIST_COLUMNS", tableColumns.sorted(), listed.sorted())
        assertEquals("No column twice", listed.size, listed.toSet().size)
    }

    @Test
    fun oneQueryReturnsArchivedTooInListOrder() = runBlocking {
        dao.upsertChat(chat("old@s.whatsapp.net", ts = 1_000L))
        dao.upsertChat(chat("new@s.whatsapp.net", ts = 9_000L))
        dao.upsertChat(chat("archived@s.whatsapp.net", ts = 5_000L, archived = true))
        dao.upsertChat(chat("pinA@s.whatsapp.net", ts = 100L, pinned = true, pinOrder = 2L))
        dao.upsertChat(chat("pinB@s.whatsapp.net", ts = 200L, pinned = true, pinOrder = 7L))

        val order = dao.observeChatList().first().map { it.jid.substringBefore("@") }
        assertEquals(listOf("pinB", "pinA", "new", "archived", "old"), order)
    }

    @Test
    fun aHugeLastMessageComesBackShortAndShortOnesUntouched() = runBlocking {
        val huge = "x".repeat(200_000)
        dao.upsertChat(chat("long@s.whatsapp.net", ts = 2L, preview = huge))
        dao.upsertChat(chat("short@s.whatsapp.net", ts = 1L, preview = "See you at 7 🎉"))

        val rows = dao.observeChatList().first().associateBy { it.jid }
        assertEquals(CHAT_PREVIEW_MAX_CHARS, rows.getValue("long@s.whatsapp.net").lastMessagePreview.length)
        assertEquals("See you at 7 🎉", rows.getValue("short@s.whatsapp.net").lastMessagePreview)
        // The one-chat read used by the chat screen still has the whole row.
        assertEquals(huge.length, dao.getChat("long@s.whatsapp.net")!!.lastMessagePreview.length)
    }

    @Test
    fun previewWritesAreCapped() = runBlocking {
        val jid = "stream@s.whatsapp.net"
        dao.upsertChat(chat(jid, ts = 1L))
        dao.setStreamedPreview(jid, "last-$jid", "y".repeat(5_000))
        assertEquals(CHAT_PREVIEW_MAX_CHARS, dao.getChat(jid)!!.lastMessagePreview.length)

        dao.updateChatPreviewAfterClear(jid, "z".repeat(5_000), "TEXT", 2L, 0)
        assertEquals(CHAT_PREVIEW_MAX_CHARS, dao.getChat(jid)!!.lastMessagePreview.length)

        val body = "w".repeat(9_000)
        val msg = MessageEntity(id = "m1", chatJid = jid, senderJid = jid, timestamp = 3L, body = body)
        assertEquals(CHAT_PREVIEW_MAX_CHARS, WaDao.previewTextFor(msg).length)
    }

    @Test
    fun cappingNeverSplitsAnEmoji() {
        val text = "a".repeat(CHAT_PREVIEW_MAX_CHARS - 1) + "😀" + "tail"
        assertEquals("a".repeat(CHAT_PREVIEW_MAX_CHARS - 1), capChatPreview(text))
        val exact = "b".repeat(CHAT_PREVIEW_MAX_CHARS - 2) + "😀" + "tail"
        assertEquals("b".repeat(CHAT_PREVIEW_MAX_CHARS - 2) + "😀", capChatPreview(exact))
        assertEquals("short", capChatPreview("short"))
    }

    @Test
    fun savedLastSeenOnlyMovesForward() = runBlocking {
        val ali = "ali@s.whatsapp.net"
        val sara = "sara@s.whatsapp.net"
        dao.upsertChat(chat(ali, ts = 1L).copy(lastSeen = 5_000L))
        dao.upsertChat(chat(sara, ts = 2L))

        dao.saveLastSeenTimes(mapOf(ali to 3_000L, sara to 9_000L, "unknown@s.whatsapp.net" to 1L))
        assertEquals(5_000L, dao.getChat(ali)!!.lastSeen)
        assertEquals(9_000L, dao.getChat(sara)!!.lastSeen)
        assertTrue(dao.getChat("unknown@s.whatsapp.net") == null)
    }
}
