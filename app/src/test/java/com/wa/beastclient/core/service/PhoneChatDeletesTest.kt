package com.wa.beastclient.core.service

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A chat deleted or cleared in WhatsApp only takes the messages WhatsApp says it covers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneChatDeletesTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao

    private val chat = "15550001111@s.whatsapp.net"
    private val start = 1_700_000_000_000L
    private val minute = 60_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java).allowMainThreadQueries().build()
        dao = db.waDao()
    }

    @After
    fun tearDown() = db.close()

    /** Five messages a minute apart, m0 to m4. The even ones are yours, sent 700 ms into the second. */
    private suspend fun seedChat(unread: Int = 0) {
        dao.upsertChat(
            ChatEntity(
                jid = chat,
                name = "Sam",
                unreadCount = unread,
                lastMessageId = "m4",
                lastMessagePreview = "text 4",
                lastMessageTimestamp = start + 4 * minute + 700
            )
        )
        (0..4).forEach { i ->
            val mine = i % 2 == 0
            addMessage("m$i", start + i * minute + if (mine) 700 else 0, mine, body = "text $i")
        }
    }

    private suspend fun addMessage(id: String, at: Long, mine: Boolean, type: String = "TEXT", body: String = "") =
        dao.upsertMessage(
            MessageEntity(id = id, chatJid = chat, senderJid = chat, isFromMe = mine, timestamp = at, msgType = type, body = body)
        )

    private fun event(
        kind: String,
        upToMs: Long,
        named: List<String> = emptyList(),
        noticesUpToMs: Long = upToMs,
        deleteStarred: Boolean = false
    ) = JSONObject()
        .put("kind", kind)
        .put("deleteStarred", deleteStarred)
        .put(
            "range",
            JSONObject().put("upToMs", upToMs).put("noticesUpToMs", noticesUpToMs).put("messageIds", JSONArray(named))
        )

    private suspend fun apply(json: JSONObject) = applyPhoneDelete(app, dao, json, listOf(chat))

    private suspend fun messagesLeft() = dao.getMessagesForChat(chat).map { it.id }.sorted()

    @Test
    fun `deleting the split off chat keeps the rest of the conversation`() = runBlocking {
        seedChat(unread = 1)
        val read = apply(event("DELETE_CHAT", start + 999, named = listOf("m0")))
        assertEquals(listOf("m1", "m2", "m3", "m4"), messagesLeft())
        val row = dao.getChat(chat)!!
        assertEquals("text 4", row.lastMessagePreview)
        assertEquals(1, row.unreadCount)
        assertEquals(emptyList<String>(), read)
    }

    @Test
    fun `deleting a whole chat removes it`() = runBlocking {
        seedChat(unread = 2)
        assertEquals(listOf(chat), apply(event("DELETE_CHAT", start + 4 * minute + 999)))
        assertEquals(emptyList<String>(), messagesLeft())
        assertNull(dao.getChat(chat))
    }

    @Test
    fun `a whole chat goes even when this phone's clock runs ahead`() = runBlocking {
        seedChat()
        addMessage("m5", start + 4 * minute + 800, mine = true)
        // WhatsApp got m5 a minute before the time Wupp saved it with, so m4 looks newer than the range.
        apply(event("DELETE_CHAT", start + 3 * minute + 999, named = listOf("m5")))
        assertEquals(emptyList<String>(), messagesLeft())
        assertNull(dao.getChat(chat))
    }

    @Test
    fun `a message that came after the delete stays`() = runBlocking {
        seedChat()
        addMessage("late", start + 5 * minute, mine = false)
        apply(event("DELETE_CHAT", start + 4 * minute + 999))
        assertEquals(listOf("late"), messagesLeft())
        assertNotNull(dao.getChat(chat))
    }

    @Test
    fun `a leftover notice doesn't keep a deleted chat alive`() = runBlocking {
        seedChat()
        addMessage("notice", start + 5 * minute, mine = false, type = "SYSTEM")
        apply(event("DELETE_CHAT", start + 4 * minute + 999))
        assertEquals(emptyList<String>(), messagesLeft())
        assertNull(dao.getChat(chat))
    }

    @Test
    fun `a call covered by the delete goes too`() = runBlocking {
        seedChat()
        addMessage("call", start + 5 * minute, mine = false, type = "CALL")
        apply(event("DELETE_CHAT", start + 4 * minute + 999, noticesUpToMs = start + 5 * minute + 999))
        assertNull(dao.getChat(chat))
    }

    @Test
    fun `an old delete leaves a chat whose messages haven't loaded yet`() = runBlocking {
        dao.upsertChat(ChatEntity(jid = chat, name = "Sam", unreadCount = 3, lastMessageTimestamp = start + minute))
        assertEquals(emptyList<String>(), apply(event("DELETE_CHAT", start)))
        assertEquals(3, dao.getChat(chat)!!.unreadCount)
    }

    @Test
    fun `clearing a chat empties it but keeps it in the list`() = runBlocking {
        seedChat(unread = 2)
        assertEquals(listOf(chat), apply(event("CLEAR_CHAT", start + 4 * minute + 999)))
        assertEquals(emptyList<String>(), messagesLeft())
        val row = dao.getChat(chat)!!
        assertEquals("", row.lastMessagePreview)
        assertEquals(start + 4 * minute + 700, row.lastMessageTimestamp)
        assertEquals(0, row.unreadCount)
    }

    @Test
    fun `clearing keeps starred messages when asked`() = runBlocking {
        seedChat()
        StarredMessages.set(app, "m1", true)
        StarredMessages.set(app, "m2", true)
        StarredMessages.set(app, "m2", false)
        apply(event("CLEAR_CHAT", start + 4 * minute + 999, named = listOf("m4")))
        assertEquals(listOf("m1"), messagesLeft())
        assertEquals("text 1", dao.getChat(chat)!!.lastMessagePreview)
    }

    @Test
    fun `starred messages go when WhatsApp says so`() = runBlocking {
        seedChat()
        StarredMessages.set(app, "m1", true)
        apply(event("CLEAR_CHAT", start + 4 * minute + 999, deleteStarred = true))
        assertEquals(emptyList<String>(), messagesLeft())

        seedChat()
        apply(event("DELETE_CHAT", start + 4 * minute + 999))
        assertEquals(emptyList<String>(), messagesLeft())
    }

    @Test
    fun `without a range nothing is deleted`() = runBlocking {
        seedChat()
        apply(JSONObject().put("kind", "DELETE_CHAT").put("range", JSONObject.NULL))
        assertEquals(5, messagesLeft().size)
    }

    @Test
    fun `more named and starred messages than one query can hold`() = runBlocking {
        seedChat()
        val many = (1..2_000).map { "x$it" }
        many.forEach { StarredMessages.set(app, it, true) }
        apply(event("CLEAR_CHAT", start + 999, named = many + "m4"))
        assertEquals(listOf("m1", "m3"), messagesLeft())
    }
}
