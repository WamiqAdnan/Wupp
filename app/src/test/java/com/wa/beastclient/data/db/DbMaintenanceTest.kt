package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import androidx.room.RoomDatabase
import com.wa.beastclient.data.media.MediaThumbs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Tests Part A3.9 weekly DB & media maintenance behavior. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DbMaintenanceTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var rootDir: File
    private lateinit var mediaDir: File
    private lateinit var vaultDir: File
    private var db: WaUiDatabase? = null

    @Before
    fun setUp() {
        rootDir = File(app.cacheDir, "db-maint-test-${System.nanoTime()}").apply { mkdirs() }
        mediaDir = File(rootDir, "media").apply { mkdirs() }
        vaultDir = File(rootDir, "vault").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db?.close()
        rootDir.deleteRecursively()
    }

    private fun openWalDb(): WaUiDatabase {
        val dbFile = File(rootDir, "wa_maint.db")
        return Room.databaseBuilder(app, WaUiDatabase::class.java, dbFile.absolutePath)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addCallback(WaUiDatabase.Companion.ConnectionSetupCallback)
            .allowMainThreadQueries()
            .build()
            .also { db = it }
    }

    @Test
    fun pragmaOptimizePopulatesStatsAndFtsOptimizeCompactsSegments() = runBlocking {
        val database = openWalDb()
        val dao = database.waDao()
        val chatJid = "15550001111@s.whatsapp.net"
        dao.upsertChat(ChatEntity(jid = chatJid, name = "Alice"))

        // Insert messages in separate batches to fragment messages_fts into multiple B-tree segments.
        for (batch in 0 until 6) {
            val msgs = (0 until 20).map { i ->
                val idx = batch * 20 + i
                MessageEntity(
                    id = "M_$idx",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = 1_700_000_000_000L + idx,
                    body = "alpha beta batch$batch token$idx searchneedle"
                )
            }
            dao.insertMessagesIgnore(msgs)
        }

        val segsBefore = DbMaintenance.readFtsSegmentCount(database)
        assertTrue("Expected fragmented FTS4 segments (>1), got $segsBefore", segsBefore > 1)

        val report = DbMaintenance.run(
            context = app,
            database = database,
            mediaDir = mediaDir,
            ownedRoots = listOf(rootDir),
            usableSpaceBytes = 512L * 1024L * 1024L
        )

        assertTrue(report.ranPragmaOptimize)
        assertTrue(report.ftsOptimized)
        assertEquals(segsBefore, report.ftsSegmentsBefore)
        assertTrue(
            "Expected incremental merge to reduce FTS4 segments, got $segsBefore -> ${report.ftsSegmentsAfter}",
            report.ftsSegmentsAfter < segsBefore
        )

        // Full-text search still returns all matching rows after segment merge.
        val hits = dao.searchMessagesFts("searchneedle")
        assertEquals(80, hits.size) // searchMessagesFts has LIMIT 80

        // PRAGMA optimize populated sqlite_stat1 on at least the messages table/index.
        val hasStat1Rows = database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM sqlite_stat1")
            .use { c -> c.moveToFirst() && c.getInt(0) > 0 }
        assertTrue("Expected PRAGMA optimize to populate sqlite_stat1", hasStat1Rows)
    }

    @Test
    fun prunesOrphanChildRowsAndDanglingMediaPointersOnly() = runBlocking {
        val database = openWalDb()
        val dao = database.waDao()
        val nowMs = 1_800_000_000_000L
        val chatJid = "15550002222@s.whatsapp.net"
        dao.upsertChat(ChatEntity(jid = chatJid, name = "Bob", avatarPath = File(mediaDir, "avatars/missing_chat.jpg").absolutePath))
        dao.upsertContactRow(ContactEntity(jid = chatJid, name = "Bob", avatarPath = File(mediaDir, "avatars/missing_contact.jpg").absolutePath))

        val liveImg = File(mediaDir, "images/live.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val missingImg = File(mediaDir, "images/deleted.jpg") // never created
        val missingLinkThumb = File(mediaDir, "thumbs/missing_link.jpg")
        val missingVoImg = File(vaultDir, "viewonce/vo_missing.jpg")

        dao.insertMessagesIgnore(
            listOf(
                MessageEntity(
                    id = "MSG_LIVE",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = nowMs - 10_000L,
                    body = "with live media",
                    localMediaPath = liveImg.absolutePath
                ),
                MessageEntity(
                    id = "MSG_MISSING",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = nowMs - 5_000L,
                    body = "with deleted file",
                    localMediaPath = missingImg.absolutePath,
                    linkThumbPath = missingLinkThumb.absolutePath
                ),
                MessageEntity(
                    id = "MSG_VO",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = nowMs - 2_000L,
                    isViewOnce = true,
                    viewOnceState = "OPENED",
                    localMediaPath = missingVoImg.absolutePath
                )
            )
        )

        dao.upsertStatus(
            StatusEntity(
                id = "STATUS_1",
                senderJid = chatJid,
                localMediaPath = File(mediaDir, "videos/missing_status.mp4").absolutePath,
                timestamp = nowMs - 1_000L
            )
        )

        // Valid vs orphan child rows
        dao.upsertReaction(MessageReactionEntity("MSG_LIVE", "me", "👍", nowMs))
        dao.upsertReaction(MessageReactionEntity("MSG_GONE", "me", "🔥", nowMs))
        dao.insertMessageEdit(MessageEditEntity(messageId = "MSG_LIVE", oldText = "old", editedAt = nowMs))
        dao.insertMessageEdit(MessageEditEntity(messageId = "MSG_GONE", oldText = "ghost", editedAt = nowMs))
        dao.upsertGroupReceipt(GroupReceiptEntity("STATUS_1", chatJid, "Bob", "READ", nowMs))
        dao.upsertGroupReceipt(GroupReceiptEntity("MSG_GONE", chatJid, "Bob", "DELIVERED", nowMs))
        dao.upsertPoll(PollEntity("MSG_LIVE", chatJid, "[\"A\"]", 1))
        dao.upsertPoll(PollEntity("MSG_GONE", chatJid, "[\"B\"]", 1))
        dao.insertPollVote(PollVoteEntity("MSG_LIVE", "me", chatJid, "[0]", nowMs))
        // An orphan vote past retention is dropped; a fresh one may still get its poll, so it stays.
        dao.insertPollVote(
            PollVoteEntity("MSG_GONE", "me", chatJid, "[0]", nowMs - DbMaintenance.ORPHAN_EVENT_RETENTION_MS - 60_000L)
        )
        dao.insertPollVote(PollVoteEntity("POLL_NOT_YET_STORED", "me", chatJid, "[1]", nowMs - 60_000L))

        // Expired vs fresh orphan_events
        dao.enqueueOrphanEventBounded(
            OrphanEventEntity(
                targetMessageId = "FUTURE_1",
                eventType = "REACTION",
                payloadJson = "{}",
                createdAt = nowMs - DbMaintenance.ORPHAN_EVENT_RETENTION_MS - 60_000L
            )
        )
        dao.enqueueOrphanEventBounded(
            OrphanEventEntity(
                targetMessageId = "FUTURE_2",
                eventType = "REACTION",
                payloadJson = "{}",
                createdAt = nowMs - 60_000L
            )
        )

        val report = DbMaintenance.run(
            context = app,
            database = database,
            mediaDir = mediaDir,
            ownedRoots = listOf(rootDir),
            nowMs = nowMs
        )

        assertEquals(5, report.clearedMissingMediaRefs) // MSG_MISSING localMediaPath + linkThumbPath, STATUS_1, chat avatar, contact avatar
        assertEquals(6, report.prunedOrphanChildRows) // reaction + edit + receipt + poll + vote + expired orphan_event

        assertEquals(liveImg.absolutePath, dao.getMessage("MSG_LIVE")?.localMediaPath)
        assertNull(dao.getMessage("MSG_MISSING")?.localMediaPath)
        assertEquals("", dao.getMessage("MSG_MISSING")?.linkThumbPath)
        // View-once rows are preserved untouched.
        assertEquals(missingVoImg.absolutePath, dao.getMessage("MSG_VO")?.localMediaPath)
        assertNull(dao.getStatusById("STATUS_1")?.localMediaPath)
        assertNull(dao.getChat(chatJid)?.avatarPath)
        assertNull(dao.getContact(chatJid)?.avatarPath)

        // Valid child rows remain; orphans are gone.
        assertEquals(1, dao.getReactionsFor("MSG_LIVE").size)
        assertTrue(dao.getReactionsFor("MSG_GONE").isEmpty())
        assertEquals(1, dao.getMessageEditsOnce("MSG_LIVE").size)
        assertTrue(dao.getMessageEditsOnce("MSG_GONE").isEmpty())
        assertNotNull(dao.getPoll("MSG_LIVE"))
        assertNull(dao.getPoll("MSG_GONE"))
        assertNull(dao.getPollVote("MSG_GONE", "me"))
        assertNotNull(dao.getPollVote("POLL_NOT_YET_STORED", "me"))
        assertTrue(dao.getOrphanEventsForMessage("FUTURE_1").isEmpty())
        assertEquals(1, dao.getOrphanEventsForMessage("FUTURE_2").size)
    }

    @Test
    fun prunesOldUnreferencedMediaFilesWhileProtectingGracePeriodReplyThumbsOutboxAndVault() = runBlocking {
        val database = openWalDb()
        val dao = database.waDao()
        val nowMs = 1_800_000_000_000L
        val oldMtime = nowMs - DbMaintenance.ORPHAN_FILE_GRACE_MS - 10_000L
        val freshMtime = nowMs - 60_000L
        val chatJid = "15550003333@s.whatsapp.net"
        dao.upsertChat(ChatEntity(jid = chatJid, name = "Carol"))

        val refMedia = File(mediaDir, "images/kept.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(10, 20, 30))
            setLastModified(oldMtime)
        }
        val outboxFile = File(mediaDir, "outbound/pending_send.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(11, 22, 33))
            setLastModified(oldMtime)
        }
        val orphanMedia = File(mediaDir, "images/orphan_old.jpg").apply {
            writeBytes(ByteArray(128) { 7 })
            setLastModified(oldMtime)
        }
        val freshOrphanMedia = File(mediaDir, "images/orphan_fresh.jpg").apply {
            writeBytes(byteArrayOf(5, 6, 7))
            setLastModified(freshMtime)
        }
        val liveThumb = File(mediaDir, "thumbs/${MediaThumbs.safeName("MSG_REF")}.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2))
            setLastModified(oldMtime)
        }
        val replyQuotedThumb = File(mediaDir, "thumbs/${MediaThumbs.safeName("QUOTED_ORIGINAL")}.jpg").apply {
            writeBytes(byteArrayOf(3, 4))
            setLastModified(oldMtime)
        }
        val orphanThumb = File(mediaDir, "thumbs/${MediaThumbs.safeName("DELETED_MSG")}.jpg").apply {
            writeBytes(ByteArray(64) { 9 })
            setLastModified(oldMtime)
        }
        // The bridge finds these by file name, so they stay even with no Room path pointing at them.
        val downloadNamedById = File(mediaDir, "videos/${MediaThumbs.safeName("MSG_REF")}.mp4").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(4, 4))
            setLastModified(oldMtime)
        }
        val stickerSound = File(mediaDir, "audio/${MediaThumbs.safeName("MSG_REF")}__sound.ogg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(5, 5))
            setLastModified(oldMtime)
        }
        val cachedAvatar = File(mediaDir, "avatars/cbf29ce484222325_15550009999_s.whatsapp.net.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(6, 6))
            setLastModified(oldMtime)
        }
        val syncedSticker = File(mediaDir, "stickers/FAV_STICKER_1.webp").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(7, 7))
            setLastModified(oldMtime)
        }
        val vaultProtected = File(vaultDir, "viewonce/saved_forever.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(8, 8, 8))
            setLastModified(oldMtime)
        }

        dao.insertMessagesIgnore(
            listOf(
                MessageEntity(
                    id = "MSG_REF",
                    chatJid = chatJid,
                    senderJid = chatJid,
                    timestamp = nowMs,
                    localMediaPath = refMedia.absolutePath,
                    quotedId = "QUOTED_ORIGINAL"
                )
            )
        )
        dao.upsertOutbox(
            OutboxEntity(
                messageId = "OUT_1",
                chatJid = chatJid,
                kind = "MEDIA",
                payloadJson = """{"filePath":"${outboxFile.absolutePath}"}""",
                createdAt = oldMtime
            )
        )

        val report = DbMaintenance.run(
            context = app,
            database = database,
            mediaDir = mediaDir,
            ownedRoots = listOf(rootDir),
            nowMs = nowMs
        )

        assertEquals(2, report.prunedOrphanMediaFiles)
        assertEquals(128L + 64L, report.freedBytes)

        assertTrue("Referenced media kept", refMedia.exists())
        assertTrue("Outbox attachment kept", outboxFile.exists())
        assertTrue("Fresh (<24h) unreferenced file kept", freshOrphanMedia.exists())
        assertTrue("Active message thumb kept", liveThumb.exists())
        assertTrue("Reply-quoted thumb kept", replyQuotedThumb.exists())
        assertTrue("Vault file untouched", vaultProtected.exists())
        assertTrue("Download named after a stored message kept", downloadNamedById.exists())
        assertTrue("Sticker sound named after a stored message kept", stickerSound.exists())
        assertTrue("Bridge avatar cache untouched", cachedAvatar.exists())
        assertTrue("Synced sticker cache untouched", syncedSticker.exists())

        assertFalse("Old orphan media deleted", orphanMedia.exists())
        assertFalse("Old orphan thumb deleted", orphanThumb.exists())
    }

    @Test
    fun lowDiskSpaceSkipsHeavySqlCompactionWhileStillPruningOrphans() = runBlocking {
        val database = openWalDb()
        val dao = database.waDao()
        val nowMs = 1_800_000_000_000L
        dao.upsertReaction(MessageReactionEntity("MISSING_MSG", "me", "👍", nowMs))

        val report = DbMaintenance.run(
            context = app,
            database = database,
            mediaDir = mediaDir,
            ownedRoots = listOf(rootDir),
            nowMs = nowMs,
            usableSpaceBytes = 10L * 1024L * 1024L // < 64 MB
        )

        assertTrue(report.skippedHeavySqlDueToLowSpace)
        assertFalse(report.ranPragmaOptimize)
        assertFalse(report.ftsOptimized)
        assertEquals(1, report.prunedOrphanChildRows)
    }
}
