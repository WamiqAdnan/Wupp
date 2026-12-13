package com.wa.beastclient.data.db

import android.app.Application
import androidx.paging.PagingSource
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Part A3.4: the chat timeline reads slim [MessageRow]s, and [WaDao.getMessage] always gives back
 * the whole stored message, so nothing that reads, changes and saves a message can cut its text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MessageRowTest {
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao
    private val chat = "15550002222@s.whatsapp.net"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
        runBlocking { dao.upsertChat(ChatEntity(jid = chat, name = "Bob")) }
    }

    @After
    fun tearDown() = db.close()

    private fun msg(id: String, ts: Long, body: String, type: String = "TEXT") = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = chat,
        timestamp = ts,
        body = body,
        msgType = type
    )

    private suspend fun timeline(): List<MessageRow> {
        val result = dao.pagingMessages(chat).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 50, placeholdersEnabled = false)
        )
        return (result as PagingSource.LoadResult.Page).data
    }

    @Test
    fun rowsCapHeavyTextAndFlagOnlyRealCuts() = runBlocking {
        val longText = "L".repeat(10_000)
        val vcard = "BEGIN:VCARD\nFN:Ann\n" + "NOTE:" + "n".repeat(20_000) + "\nEND:VCARD"
        dao.upsertMessage(msg("short", 1, "hi"))
        dao.upsertMessage(
            msg("long", 2, longText).copy(
                quotedBody = "q".repeat(3_000),
                linkDescription = "d".repeat(5_000),
                // Only business messages need their card JSON in the list.
                interactiveJson = "{\"stale\":true}"
            )
        )
        dao.upsertMessage(msg("contact", 3, vcard, type = "CONTACT"))
        dao.upsertMessage(msg("card", 4, "Pick one", type = "INTERACTIVE").copy(interactiveJson = "{\"buttons\":[1]}"))

        val rows = timeline().associateBy { it.id }
        assertEquals(4, rows.size)

        assertEquals("hi", rows.getValue("short").body)
        assertFalse(rows.getValue("short").isBodyCut)

        val long = rows.getValue("long")
        assertEquals(longText.take(MESSAGE_ROW_BODY_PREVIEW_CHARS), long.body)
        assertTrue(long.isBodyCut)
        assertEquals(MESSAGE_ROW_QUOTE_CHARS, long.quotedBody?.length)
        assertEquals(1_024, long.linkDescription.length)
        assertEquals("", long.interactiveJson)

        // A shared contact card is read whole so it can still be parsed.
        assertEquals(vcard, rows.getValue("contact").body)
        assertFalse(rows.getValue("contact").isBodyCut)

        assertEquals("{\"buttons\":[1]}", rows.getValue("card").interactiveJson)
    }

    @Test
    fun cutFlagCountsCharactersNotUtf16Units() = runBlocking {
        // Each emoji is one SQLite character but two Kotlin chars.
        val fits = "😀".repeat(3_000)
        val tooLong = "😀".repeat(5_000)
        dao.upsertMessage(msg("fits", 1, fits))
        dao.upsertMessage(msg("tooLong", 2, tooLong))

        val rows = timeline().associateBy { it.id }
        assertEquals(fits, rows.getValue("fits").body)
        assertFalse(rows.getValue("fits").isBodyCut)
        assertTrue(rows.getValue("tooLong").isBodyCut)
        assertEquals(MESSAGE_ROW_BODY_PREVIEW_CHARS * 2, rows.getValue("tooLong").body.length)
    }

    @Test
    fun getMessageRebuildsLongEmojiTextAcrossChunkEdges() = runBlocking {
        // Longer than one chunk, with two-unit emoji everywhere, so a wrong step would show.
        val body = buildString {
            repeat(FULL_TEXT_CHUNK_CHARS / 3 + 11) { append("ab😀") }
        }
        dao.upsertMessage(msg("big", 1, body))
        assertEquals(body, dao.getMessage("big")!!.body)
        assertTrue(dao.messageExists("big"))
        assertFalse(dao.messageExists("nope"))
    }

    @Test
    fun deleteForEveryoneAndEditKeepTheWholeText() = runBlocking {
        val original = "start " + "x".repeat(150_000) + " end"
        dao.upsertMessage(msg("m", 1, original))

        // Anti-delete keeps the text; it used to be cut to 64 KB when the row was saved back.
        dao.markMessageRevoked("m", deletedAt = 5)
        val revoked = dao.getMessage("m")
        assertNotNull(revoked)
        assertTrue(revoked!!.isDeletedBySender)
        assertEquals(original.length, dao.getMessageBodyLength("m"))

        // Edit history keeps the whole old text.
        dao.upsertMessage(msg("e", 2, original))
        dao.applyMessageEdit("e", newText = "short now", editedAt = 9)
        val oldText = dao.observeAllMessageEdits().first().single { it.messageId == "e" }.oldText
        assertEquals(original, oldText)
        assertEquals("short now", dao.getMessage("e")!!.body)
    }

    @Test
    fun displayCopyKeepsTheConcreteType() {
        val entity = msg("a", 1, "hello")
        val row = MessageRow(
            id = "r", chatJid = chat, senderJid = chat, senderName = "", isFromMe = false, timestamp = 1,
            body = "hi", msgType = "TEXT", mimeType = "", localMediaPath = null, mediaSha256 = null,
            fileSize = 0, durationSec = 0, waveformCsv = "", audioTranscript = null, deliveryStatus = "SENT",
            isDeletedBySender = false, deletedAt = 0, isEdited = true, editedAt = 0, isViewOnce = false,
            viewOnceState = "NONE", isEphemeral = false, ephemeralDuration = 0, ephemeralStart = 0,
            quotedId = null, quotedSender = null, quotedBody = null, mentionsCsv = "", reactionSummary = "",
            isPinned = false, pinnedUntil = 0, pinnedAt = 0, deliveredAt = 0, readAt = 0, playedAt = 0,
            linkUrl = "", linkTitle = "", linkDescription = "", linkThumbPath = "", mediaWidth = 0,
            mediaHeight = 0, hasHdCopy = false, quotedType = "", interactiveJson = "", isForwarded = false,
            forwardingScore = 0, albumParentId = "", isBroadcast = false, isBodyCut = false
        )
        assertTrue(entity.displayCopy(body = "x") is MessageEntity)
        val rowCopy = row.displayCopy(isEdited = false)
        assertTrue(rowCopy is MessageRow)
        assertFalse(rowCopy.isEdited)
        assertFalse(entity.isBodyCut)
    }

    @Test
    fun readTextInChunksStopsAtTheEndAndOnEmptyChunks() = runBlocking {
        val text = "abcdefghij"
        val calls = mutableListOf<Int>()
        val rebuilt = readTextInChunks(totalChars = text.length, chunkChars = 4) { pos, n ->
            calls += pos
            text.substring((pos - 1).coerceAtMost(text.length), (pos - 1 + n).coerceAtMost(text.length))
        }
        assertEquals(text, rebuilt)
        assertEquals(listOf(1, 5, 9), calls)
        assertEquals("", readTextInChunks(totalChars = 50, chunkChars = 4) { _, _ -> "" })
    }
}
