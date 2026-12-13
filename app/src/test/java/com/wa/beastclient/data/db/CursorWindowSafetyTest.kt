package com.wa.beastclient.data.db

import android.app.Application
import androidx.paging.PagingSource
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Verifies Part A3.1 (#645): oversized message bodies (2 MB+) and oversized contact bios never
 * crash Android's 2 MB CursorWindow across paging, search, export, and observer queries, while
 * the full body remains readable in chunks and slim JID queries return exact filter sets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CursorWindowSafetyTest {

    private fun openInMemoryDb(): WaUiDatabase =
        Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            WaUiDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()

    @Test
    fun twoMbMessageBodyDoesNotCrashCursorWindowAcrossAllReadQueries() = runBlocking {
        val db = openInMemoryDb()
        try {
            val dao = db.waDao()
            val chatJid = "15550001111@s.whatsapp.net"
            dao.upsertChat(ChatEntity(jid = chatJid, name = "Alice"))

            val twoMbBody = "https://example.com needle_head " + "x".repeat(2 * 1024 * 1024) + " needle_tail"
            val hugeTranscript = "transcript_head " + "t".repeat(200 * 1024)
            val hugeQuoted = "quoted_head " + "q".repeat(100 * 1024)

            dao.upsertMessage(
                MessageEntity(
                    id = "MSG_BEFORE",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 1_000L,
                    body = "short before"
                )
            )
            dao.upsertMessage(
                MessageEntity(
                    id = "MSG_2MB",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 2_000L,
                    body = twoMbBody,
                    audioTranscript = hugeTranscript,
                    quotedBody = hugeQuoted
                )
            )
            dao.upsertMessage(
                MessageEntity(
                    id = "MSG_AFTER",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 3_000L,
                    body = "short after"
                )
            )

            // 1. PagingSource (main chat timeline, keyset pages since Part A3.5)
            val source = MessageKeysetPagingSource(db, dao, chatJid)
            val pageResult = source.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 20,
                    placeholdersEnabled = false
                )
            )
            assertTrue("Expected Page result, got $pageResult", pageResult is PagingSource.LoadResult.Page)
            val paged = (pageResult as PagingSource.LoadResult.Page).data
            assertEquals(3, paged.size)
            // The timeline reads slim rows (Part A3.4): only the start of the big texts.
            val pagedBig = paged.first { it.id == "MSG_2MB" }
            assertEquals(MESSAGE_ROW_BODY_PREVIEW_CHARS, pagedBig.body.length)
            assertTrue(pagedBig.isBodyCut)
            assertTrue(pagedBig.body.startsWith("https://example.com needle_head "))
            assertEquals(MESSAGE_ROW_BODY_PREVIEW_CHARS, pagedBig.audioTranscript?.length)
            assertEquals(MESSAGE_ROW_QUOTE_CHARS, pagedBig.quotedBody?.length)
            assertTrue(paged.filter { it.id != "MSG_2MB" }.none { it.isBodyCut })
            source.invalidate()

            // 2. Recent messages Flow
            val recent = dao.observeRecentMessages(chatJid, limit = 20).first()
            assertEquals(3, recent.size)
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, recent.first { it.id == "MSG_2MB" }.body.length)

            // 3. Direct lookup & boundary queries
            // getMessage returns the whole stored message, read in chunks (Part A3.4).
            val fetched = dao.getMessage("MSG_2MB")
            assertNotNull(fetched)
            assertEquals(twoMbBody, fetched!!.body)
            assertEquals(hugeTranscript, fetched.audioTranscript)
            assertEquals(hugeQuoted, fetched.quotedBody)
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, dao.getMessageCapped("MSG_2MB")!!.body.length)
            assertEquals("MSG_AFTER", dao.getLatestMessageForChat(chatJid)?.id)
            assertEquals("MSG_2MB", dao.getNextNewerMessage(chatJid, 1_000L)?.id)
            assertEquals("MSG_BEFORE", dao.getOldestServerMessage(chatJid)?.id)

            // 4. Paged ascending export reader
            val page1 = dao.getMessagesForChatPageAsc(chatJid, limit = 2, offset = 0)
            val page2 = dao.getMessagesForChatPageAsc(chatJid, limit = 2, offset = 2)
            assertEquals(listOf("MSG_BEFORE", "MSG_2MB"), page1.map { it.id })
            assertEquals(listOf("MSG_AFTER"), page2.map { it.id })
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, page1[1].body.length)

            // 5. FTS search, in-chat LIKE search, and link wall observer
            val ftsHits = dao.searchMessagesFts("needle_head")
            assertEquals(1, ftsHits.size)
            assertEquals("MSG_2MB", ftsHits.single().id)
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, ftsHits.single().body.length)

            val likeHits = dao.searchInChat(chatJid, "needle_tail")
            assertEquals(1, likeHits.size)
            assertEquals("MSG_2MB", likeHits.single().id)
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, likeHits.single().body.length)

            val linkHits = dao.observeChatLinkMessages(chatJid).first()
            assertEquals(1, linkHits.size)
            assertEquals("MSG_2MB", linkHits.single().id)
            assertEquals(CURSOR_WINDOW_SAFE_BODY_CHARS, linkHits.single().body.length)
        } finally {
            db.close()
        }
    }

    @Test
    fun twoMbMessageBodyCanBeReadInFullViaChunkReader() = runBlocking {
        val db = openInMemoryDb()
        try {
            val dao = db.waDao()
            val chatJid = "15550002222@s.whatsapp.net"
            val fullBody = "START_" + "a".repeat(2 * 1024 * 1024) + "_END"
            dao.upsertMessage(
                MessageEntity(
                    id = "MSG_CHUNK",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 5_000L,
                    body = fullBody
                )
            )

            val totalLen = dao.getMessageBodyLength("MSG_CHUNK")
            assertEquals(fullBody.length, totalLen)

            val rebuilt = StringBuilder(fullBody.length)
            var pos = 1
            while (pos <= fullBody.length) {
                val chunk = dao.getMessageBodyChunk("MSG_CHUNK", pos, CURSOR_WINDOW_SAFE_BODY_CHARS)
                assertNotNull(chunk)
                assertTrue(chunk!!.isNotEmpty())
                rebuilt.append(chunk)
                pos += chunk.length
            }
            assertEquals(fullBody.length, rebuilt.length)
            assertTrue(rebuilt.startsWith("START_"))
            assertTrue(rebuilt.endsWith("_END"))
            assertEquals(fullBody, rebuilt.toString())
        } finally {
            db.close()
        }
    }

    @Test
    fun oversizedContactBioDoesNotCrashAndSlimJidQueriesFilterAccurately() = runBlocking {
        val db = openInMemoryDb()
        try {
            val dao = db.waDao()
            val hugeBio = "bio_" + "b".repeat(2 * 1024 * 1024)
            val hugeName = "name_" + "n".repeat(4_096)

            dao.upsertContactRow(
                ContactEntity(
                    jid = "15550003333@s.whatsapp.net",
                    name = hugeName,
                    aboutText = hugeBio,
                    isSaved = true,
                    updatedAt = 1_000L
                )
            )
            dao.upsertContactRow(
                ContactEntity(
                    jid = "15550004444@s.whatsapp.net",
                    name = "Unsaved Person",
                    aboutText = "hi",
                    isSaved = false,
                    updatedAt = 1_000L
                )
            )
            dao.upsertChat(ChatEntity(jid = "15550003333@s.whatsapp.net", name = "Saved DM", isGroup = false))
            dao.upsertChat(ChatEntity(jid = "15550004444@s.whatsapp.net", name = "Unsaved DM", isGroup = false))
            dao.upsertChat(ChatEntity(jid = "120363000000000001@g.us", name = "Family Group", isGroup = true))

            val observedContacts = dao.observeContacts().first()
            assertEquals(2, observedContacts.size)
            val bigContact = observedContacts.first { it.jid == "15550003333@s.whatsapp.net" }
            assertEquals(256, bigContact.name.length)
            assertEquals(512, bigContact.aboutText.length)

            val allContactsOnce = dao.getAllContactsOnce()
            assertEquals(2, allContactsOnce.size)
            assertEquals(512, allContactsOnce.first { it.jid == "15550003333@s.whatsapp.net" }.aboutText.length)

            val savedJids = dao.observeSavedContactJids().first().toSet()
            assertEquals(setOf("15550003333@s.whatsapp.net"), savedJids)

            val personChatJids = dao.observePersonChatJids().first().toSet()
            assertEquals(
                setOf("15550003333@s.whatsapp.net", "15550004444@s.whatsapp.net"),
                personChatJids
            )
        } finally {
            db.close()
        }
    }
}
