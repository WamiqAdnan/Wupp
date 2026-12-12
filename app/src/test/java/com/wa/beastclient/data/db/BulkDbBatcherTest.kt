package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BulkDbBatcherTest {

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

    @Test
    fun runChunkedBulkWritesSplitsAt200RowsPerTransaction() = runBlocking {
        assertEquals(200, BULK_DB_TX_BATCH_SIZE)

        val emptyChunks = mutableListOf<Int>()
        assertEquals(0, runChunkedBulkWrites(emptyList<Int>()) { emptyChunks.add(it.size) })
        assertTrue(emptyChunks.isEmpty())

        val exact200 = mutableListOf<Int>()
        assertEquals(1, runChunkedBulkWrites((1..200).toList()) { exact200.add(it.size) })
        assertEquals(listOf(200), exact200)

        val sizes = mutableListOf<Int>()
        val txCount = runChunkedBulkWrites((1..650).toList()) { chunk ->
            sizes.add(chunk.size)
        }
        assertEquals(4, txCount)
        assertEquals(listOf(200, 200, 200, 50), sizes)
    }

    @Test
    fun insertHistorySyncBatchPersists650MessagesAcrossChunkedTransactions() = runBlocking {
        val chats = (0 until 25).map { c ->
            ChatEntity(
                jid = "chat_$c@s.whatsapp.net",
                name = "Contact $c",
                isGroup = false,
                unreadCount = 2,
                lastMessageTimestamp = 1_700_000_000_000L + c * 1000L
            )
        }
        val messages = (0 until 650).map { i ->
            val chatIdx = i % 25
            MessageEntity(
                id = "hist_msg_$i",
                chatJid = "chat_$chatIdx@s.whatsapp.net",
                senderJid = "chat_$chatIdx@s.whatsapp.net",
                senderName = "Contact $chatIdx",
                isFromMe = false,
                timestamp = 1_700_000_000_000L + i * 100L,
                body = "Synced message #$i"
            )
        }

        dao.insertHistorySyncBatch(chats, messages)

        assertEquals(25, dao.getAllChatsOnce().size)
        var totalStored = 0
        for (c in 0 until 25) {
            val jid = "chat_$c@s.whatsapp.net"
            val chatMsgs = dao.getMessagesForChat(jid)
            assertEquals(26, chatMsgs.size)
            totalStored += chatMsgs.size
            val storedChat = dao.getChat(jid)
            assertNotNull(storedChat)
            assertTrue(storedChat!!.lastMessagePreview.startsWith("Synced message #"))
        }
        assertEquals(650, totalStored)
    }

    @Test
    fun criticalSingleRowWriteSucceedsConcurrentlyWithChunkedBulkSync() = runBlocking {
        val bulkChats = listOf(
            ChatEntity(jid = "bulk@s.whatsapp.net", name = "Bulk Sender", lastMessageTimestamp = 1000L)
        )
        val bulkMsgs = (0 until 450).map { i ->
            MessageEntity(
                id = "bulk_$i",
                chatJid = "bulk@s.whatsapp.net",
                senderJid = "bulk@s.whatsapp.net",
                senderName = "Bulk Sender",
                isFromMe = false,
                timestamp = 1000L + i,
                body = "Old message $i"
            )
        }
        val liveMsg = MessageEntity(
            id = "live_crit_1",
            chatJid = "vip@s.whatsapp.net",
            senderJid = "vip@s.whatsapp.net",
            senderName = "VIP",
            isFromMe = false,
            timestamp = 9_999_999L,
            body = "Urgent live message"
        )

        val bulkJob = launch(Dispatchers.IO) {
            dao.insertHistorySyncBatch(bulkChats, bulkMsgs)
        }
        val criticalJob = launch(Dispatchers.IO) {
            dao.upsertIncomingMessageAndRefreshChat(
                message = liveMsg,
                chatNameHint = "VIP",
                isGroup = false,
                incrementUnread = true
            )
        }

        bulkJob.join()
        criticalJob.join()

        assertEquals(450, dao.getMessagesForChat("bulk@s.whatsapp.net").size)
        val liveStored = dao.getMessage("live_crit_1")
        assertNotNull(liveStored)
        assertEquals("Urgent live message", liveStored!!.body)
        assertEquals(1, dao.getChat("vip@s.whatsapp.net")!!.unreadCount)
    }

    @Test
    fun chunkedContactsGroupsNewslettersAndUsernamesPersistAllRows() = runBlocking {
        val contacts = (0 until 450).map { i ->
            ContactEntity(
                jid = "1000$i@s.whatsapp.net",
                name = "User $i",
                isSaved = true,
                updatedAt = 1_700_000_000_000L + i
            )
        }
        dao.upsertContacts(contacts)
        assertEquals(450, dao.getAllContactsOnce().size)

        val groups = (0 until 230).map { i ->
            ChatEntity(jid = "grp_$i@g.us", name = "Group $i", isGroup = true)
        }
        dao.upsertSyncedGroups(groups)

        val newsletters = (0 until 230).map { i ->
            ChatEntity(jid = "ch_$i@newsletter", name = "Channel $i", isGroup = false)
        }
        dao.upsertSyncedNewsletters(newsletters)
        assertEquals(460, dao.getAllChatsOnce().size)

        val usernames = (0 until 450).map { i ->
            ContactUsernameEntity(
                jid = "1000$i@s.whatsapp.net",
                username = "handle_$i",
                updatedAt = 1_700_000_000_000L + i
            )
        }
        dao.upsertContactUsernamesBatched(usernames)
        dao.deleteContactUsernamesBatched(usernames.map { it.jid })

        val txCount = db.withChunkedBulkTransactions((1..420).toList()) { /* no-op tx */ }
        assertEquals(3, txCount)
    }
}
