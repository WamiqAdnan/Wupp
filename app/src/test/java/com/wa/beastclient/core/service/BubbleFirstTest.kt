package com.wa.beastclient.core.service

import android.app.Application
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.OutboxEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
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

/**
 * Part A4.1, bubble first: a photo or video shows in the chat with a clock the moment it is sent,
 * before its file is compressed or converted, and the finished message takes that bubble's place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BubbleFirstTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val chat = "111@s.whatsapp.net"

    @Before
    fun setUp() {
        // These tests are about other parts of sending; ServerAckTickTest covers the ack.
        MessageOutbox.waitForServerAck = false
        app = RuntimeEnvironment.getApplication()
        WaUiDatabase.closeAndResetInstance()
        AccountManager.init(app)
        AccountManager.roomDatabaseFile(app).let { db ->
            db.parentFile?.listFiles()?.filter { it.name.startsWith(db.name) }?.forEach { it.delete() }
        }
        dao = WaUiDatabase.getInstance(app).waDao()
    }

    @After
    fun tearDown() {
        MessageOutbox.resetForTest()
        WaUiDatabase.closeAndResetInstance()
    }

    private fun mine(id: String, ts: Long, type: String = "IMAGE", album: String = "") = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = "me@s.whatsapp.net",
        senderName = "You",
        isFromMe = true,
        timestamp = ts,
        msgType = type,
        localMediaPath = "/staged/$id.jpg",
        albumParentId = album
    )

    private fun theirs(id: String, ts: Long) = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = chat,
        senderName = "Sam",
        timestamp = ts,
        body = "hi $id",
        msgType = "TEXT",
        deliveryStatus = "DELIVERED"
    )

    private suspend fun insertTheirs(id: String, ts: Long) {
        dao.upsertIncomingMessageAndRefreshChat(theirs(id, ts), "Sam", isGroup = false, incrementUnread = false)
    }

    private fun mediaSend(file: String) = OutboxSend.Media(
        chatJid = chat,
        filePath = file,
        mimeType = "video/mp4",
        caption = "",
        wireMode = "forcedocument",
        isVoiceNote = false,
        durationSec = 0,
        waveformCsv = ""
    )

    @Test
    fun theBubbleShowsWithAClockBeforeAnythingIsQueued() = runBlocking {
        insertTheirs("3EB0OLD", 1_000)
        val shown = MessageOutbox.reserve(app, mine("3EB0NEW", 2_000))

        val msg = dao.getMessage("3EB0NEW")
        assertNotNull(msg)
        assertEquals(OutboxStatus.PENDING, msg!!.deliveryStatus)
        assertEquals(2_000L, shown.timestamp)
        // The chat list moves to it at once, with a clock.
        assertEquals("3EB0NEW", dao.getChat(chat)?.lastMessageId)
        assertEquals(OutboxStatus.PENDING, dao.getChat(chat)?.lastMessageStatus)
        // Nothing is sent until the file is ready.
        assertNull(dao.getOutboxRow("3EB0NEW"))
        assertTrue(MessageOutbox.isPreparing("3EB0NEW"))
        // Delete for everyone on it only needs to remove it here.
        assertTrue(MessageOutbox.isQueued(app, "3EB0NEW"))
        MessageOutbox.release(app, "3EB0NEW")
    }

    @Test
    fun aBubbleSentWhileThePhoneClockIsBehindStillGoesBelowTheLastMessage() = runBlocking {
        insertTheirs("3EB0OLD", 5_000)
        val shown = MessageOutbox.reserve(app, mine("3EB0NEW", 4_000))
        assertEquals(5_001L, shown.timestamp)
        MessageOutbox.release(app, "3EB0NEW")
    }

    @Test
    fun theFinishedMessageTakesTheBubblesPlaceAndIsQueued() = runBlocking {
        MessageOutbox.reserve(app, mine("3EB0VID", 2_000, type = "VIDEO", album = "3EB0ALBUM"))
        // Something arrives while the video is converted.
        insertTheirs("3EB0LATER", 3_000)

        // The conversion failed, so it goes out as a file and leaves the album.
        val finished = mine("3EB0VID", 9_000, type = "DOCUMENT").copy(localMediaPath = "/media/video.mp4")
        MessageOutbox.submit(app, finished, mediaSend("/media/video.mp4"), reserved = true)

        val msg = dao.getMessage("3EB0VID")!!
        assertEquals("keeps its place in the chat", 2_000L, msg.timestamp)
        assertEquals("DOCUMENT", msg.msgType)
        assertEquals("", msg.albumParentId)
        assertEquals("/media/video.mp4", msg.localMediaPath)
        assertEquals(OutboxStatus.PENDING, msg.deliveryStatus)
        assertNotNull(dao.getOutboxRow("3EB0VID"))
        assertFalse(MessageOutbox.isPreparing("3EB0VID"))
        // The newer message stays the chat's latest.
        assertEquals("3EB0LATER", dao.getChat(chat)?.lastMessageId)
        // Taken by submit, so a late release can't remove it.
        MessageOutbox.release(app, "3EB0VID")
        assertNotNull(dao.getMessage("3EB0VID"))
    }

    @Test
    fun aDroppedSendTakesTheBubbleAwayAndTheChatListGoesBack() = runBlocking {
        insertTheirs("3EB0OLD", 1_000)
        MessageOutbox.reserve(app, mine("3EB0NEW", 2_000))

        MessageOutbox.release(app, "3EB0NEW")

        assertNull(dao.getMessage("3EB0NEW"))
        assertEquals("3EB0OLD", dao.getChat(chat)?.lastMessageId)
        assertFalse(MessageOutbox.isPreparing("3EB0NEW"))
        // A second release does nothing.
        MessageOutbox.release(app, "3EB0NEW")
        assertNotNull(dao.getMessage("3EB0OLD"))
    }

    @Test
    fun aBubbleDeletedWhileItsFileWasPreparedIsNeverSent() = runBlocking {
        MessageOutbox.reserve(app, mine("3EB0GONE", 2_000))
        dao.deleteMessagePermanentlyFromDb("3EB0GONE")

        MessageOutbox.submit(app, mine("3EB0GONE", 2_000), mediaSend("/media/x.jpg"), reserved = true)

        assertNull(dao.getMessage("3EB0GONE"))
        assertNull(dao.getOutboxRow("3EB0GONE"))
        assertFalse(MessageOutbox.isPreparing("3EB0GONE"))
    }

    @Test
    fun aRestartRemovesOnlyBubblesThatWereLeftPreparing() = runBlocking {
        // Left by a crash: still waiting, nothing queued.
        dao.upsertIncomingMessageAndRefreshChat(
            mine("3EB0LEFT", 1_000).copy(deliveryStatus = OutboxStatus.PENDING), "", false, false
        )
        // Queued before the crash, and already sent: both stay.
        dao.enqueueOutgoingMessage(
            mine("3EB0QUEUED", 1_100).copy(deliveryStatus = OutboxStatus.PENDING),
            OutboxEntity(messageId = "3EB0QUEUED", chatJid = chat, kind = "MEDIA", payloadJson = "{}", createdAt = 1_100)
        )
        dao.upsertIncomingMessageAndRefreshChat(mine("3EB0SENT", 1_200).copy(deliveryStatus = "SENT"), "", false, false)
        val prefs = AccountManager.getScopedPreferences(app, "outbox_preparing")
        prefs.edit().putStringSet("ids", setOf("3EB0LEFT", "3EB0QUEUED", "3EB0SENT")).commit()
        // Still being prepared in this run: stays.
        MessageOutbox.reserve(app, mine("3EB0LIVE", 1_300))

        MessageOutbox.sweepAbandonedPlaceholders(app)

        assertNull(dao.getMessage("3EB0LEFT"))
        assertNotNull(dao.getMessage("3EB0QUEUED"))
        assertNotNull(dao.getMessage("3EB0SENT"))
        assertNotNull(dao.getMessage("3EB0LIVE"))
        assertEquals(setOf("3EB0LIVE"), prefs.getStringSet("ids", emptySet()))
        MessageOutbox.release(app, "3EB0LIVE")
        assertEquals(emptySet<String>(), prefs.getStringSet("ids", emptySet()))
    }
}
