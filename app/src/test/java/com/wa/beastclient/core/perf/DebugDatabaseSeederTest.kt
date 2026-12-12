package com.wa.beastclient.core.perf

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DebugDatabaseSeederTest {

    private lateinit var app: Application
    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun standardPresetSeedsExpectedCountsTypesAndSpeed() = runBlocking {
        val result = DebugDatabaseSeeder.seed(
            context = app,
            db = db,
            preset = DebugDatabaseSeeder.Preset.STANDARD
        )

        assertEquals(1_000, result.chatsInserted)
        assertEquals(100_000, result.messagesInserted)
        assertTrue("Expected at least 5,000 media rows, got ${result.mediaRowsInserted}", result.mediaRowsInserted >= 5_000)
        assertEquals(20, result.statusesInserted)
        assertTrue("Standard 100k seed should finish well under 60s, took ${result.elapsedMs}ms", result.elapsedMs < 60_000L)

        // Verify the 3 large groups each have 1,000 distinct members.
        for (i in 2..4) {
            val groupJid = "${DebugDatabaseSeeder.SEED_PREFIX}grp_${i.toString().padStart(4, '0')}@g.us"
            val senders = dao.getDistinctSenders(groupJid)
            assertEquals("Large group $groupJid should have 1,000 distinct senders", 1_000, senders.size)
        }

        // Verify hero unread chat has 300 unread for Journey 5.
        val unreadChat = dao.getChat("${DebugDatabaseSeeder.SEED_PREFIX}dm_0001@s.whatsapp.net")
        assertNotNull(unreadChat)
        assertEquals(300, unreadChat?.unreadCount)

        // Verify hero mixed chat includes every message type.
        val sqlDb = db.openHelper.readableDatabase
        val heroJid = "${DebugDatabaseSeeder.SEED_PREFIX}dm_0000@s.whatsapp.net"
        val types = mutableSetOf<String>()
        sqlDb.query("SELECT DISTINCT msg_type FROM messages WHERE chat_jid = '$heroJid'").use { c ->
            while (c.moveToNext()) types.add(c.getString(0))
        }
        val requiredTypes = setOf(
            "TEXT", "IMAGE", "VIDEO", "GIF", "STICKER", "PTT", "AUDIO",
            "DOCUMENT", "LOCATION", "POLL", "INTERACTIVE", "CALL",
            "SYSTEM", "VIEW_ONCE_STRIPPED", "UNDECRYPTABLE"
        )
        assertTrue("Missing message types: ${requiredTypes - types}", types.containsAll(requiredTypes))

        // Verify fake thumbnails exist on disk and are non-empty files.
        sqlDb.query("SELECT DISTINCT local_media_path FROM messages WHERE local_media_path IS NOT NULL LIMIT 10").use { c ->
            var checked = 0
            while (c.moveToNext()) {
                val path = c.getString(0)
                val file = File(path)
                assertTrue("Fake thumbnail missing: $path", file.exists() && file.length() > 0L)
                checked += 1
            }
            assertTrue("Expected non-null media paths", checked > 0)
        }

        // Verify FTS4 index is populated for seeded messages.
        val ftsHits = sqlDb.query("SELECT COUNT(*) FROM messages_fts WHERE messages_fts MATCH 'Quarterly'").use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        assertTrue("Expected FTS4 hits on seeded messages", ftsHits > 0)
    }

    @Test
    fun clearSeededDataRemovesOnlySeedRowsAndPreservesRealChats() = runBlocking {
        val realChatJid = "15551234567@s.whatsapp.net"
        dao.upsertChat(
            ChatEntity(
                jid = realChatJid,
                name = "Real Friend",
                lastMessageId = "REAL_MSG_1",
                lastMessagePreview = "Hello real world",
                lastMessageTimestamp = 10_000L
            )
        )
        dao.insertMessagesIgnore(
            listOf(
                MessageEntity(
                    id = "REAL_MSG_1",
                    chatJid = realChatJid,
                    senderJid = realChatJid,
                    senderName = "Real Friend",
                    timestamp = 10_000L,
                    body = "Hello real world"
                )
            )
        )

        DebugDatabaseSeeder.seed(app, db, DebugDatabaseSeeder.Preset.QUICK)
        val beforeClear = DebugDatabaseSeeder.getSeedSummary(db)
        assertEquals(100, beforeClear.seededChats)
        assertEquals(10_000, beforeClear.seededMessages)

        DebugDatabaseSeeder.clearSeededData(app, db)
        val afterClear = DebugDatabaseSeeder.getSeedSummary(db)
        assertEquals(0, afterClear.seededChats)
        assertEquals(0, afterClear.seededMessages)

        // Real chat and message must still be intact.
        assertNotNull(dao.getChat(realChatJid))
        assertNotNull(dao.getMessage("REAL_MSG_1"))
    }
}
