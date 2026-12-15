package com.wa.beastclient.core.service

import android.app.Application
import android.content.Context
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.OutboxEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * Part A4.3: a photo or video starts uploading as soon as it is queued, while it waits for its
 * turn in its chat, so its turn is only the final send.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EarlyUploadTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val events: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val chat = "a@s.whatsapp.net"

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap
    private val realPreUploader = MessageOutbox.preUploader
    private val realDropper = MessageOutbox.preUploadDropper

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
        MessageOutbox.connectedCheck = { true }
        MessageOutbox.backlogGap = { 0L }
        MessageOutbox.preUploadDropper = { id -> events += "drop $id" }
    }

    @After
    fun tearDown() {
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        MessageOutbox.preUploader = realPreUploader
        MessageOutbox.preUploadDropper = realDropper
        WaUiDatabase.closeAndResetInstance()
    }

    private fun sendWith(slowMs: Map<String, Long> = emptyMap()) {
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, _: OutboxSend ->
            events += "send $id"
            slowMs[id]?.let { delay(it) }
            events += "sent $id"
        }
    }

    private fun preUploadWith(slowMs: Map<String, Long> = emptyMap()) {
        MessageOutbox.preUploader = { id: String, _: OutboxSend.Media ->
            events += "upload $id"
            delay(slowMs[id] ?: 50L)
            events += "uploaded $id"
            true
        }
    }

    private suspend fun queueText(id: String, chatJid: String = chat) {
        dao.enqueueOutgoingMessage(
            MessageEntity(
                id = id,
                chatJid = chatJid,
                senderJid = "me@s.whatsapp.net",
                isFromMe = true,
                timestamp = System.currentTimeMillis(),
                body = id,
                deliveryStatus = OutboxStatus.PENDING
            ),
            OutboxEntity(
                messageId = id,
                chatJid = chatJid,
                kind = OutboxSend.KIND_TEXT,
                payloadJson = OutboxSend.Text(chatJid = chatJid, text = id).toJson(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun queuePhoto(id: String, chatJid: String = chat, forwardOf: String = "") {
        MessageOutbox.submit(
            context = app,
            message = MessageEntity(
                id = id,
                chatJid = chatJid,
                senderJid = "me@s.whatsapp.net",
                isFromMe = true,
                timestamp = System.currentTimeMillis(),
                msgType = "IMAGE"
            ),
            send = OutboxSend.Media(
                chatJid = chatJid,
                filePath = "/media/$id.jpg",
                mimeType = "image/jpeg",
                caption = "",
                wireMode = "standard",
                isVoiceNote = false,
                durationSec = 0,
                waveformCsv = "",
                reuseMediaFromId = forwardOf
            ),
            waitForTurn = false
        )
    }

    private fun at(event: String): Int = events.indexOf(event).also { assertTrue("missing '$event' in $events", it >= 0) }

    @Test
    fun aPhotoUploadsWhileTheMessageBeforeItIsStillSending() = runBlocking {
        sendWith(slowMs = mapOf("3EB0SLOW" to 400L))
        preUploadWith()
        queueText("3EB0SLOW")
        delay(5)

        queuePhoto("3EB0PHOTO")
        MessageOutbox.flush(app)

        // Uploaded during the text's send, so its own turn is only the final send.
        assertTrue(events.toString(), at("uploaded 3EB0PHOTO") < at("sent 3EB0SLOW"))
        assertTrue(events.toString(), at("sent 3EB0SLOW") < at("send 3EB0PHOTO"))
        assertTrue(events.contains("sent 3EB0PHOTO"))
    }

    @Test
    fun aTurnThatComesBeforeItsUploadStartedUploadsInItsOwnSend() = runBlocking {
        val other = "b@s.whatsapp.net"
        sendWith(slowMs = mapOf("3EB0BTEXT" to 100L))
        // A long early upload in another chat holds the one early-upload spot. Its chat is busy
        // with a text first, so its own turn can't call that upload off.
        preUploadWith(slowMs = mapOf("3EB0OTHER" to 600L))
        queueText("3EB0BTEXT", chatJid = other)
        delay(5)
        queuePhoto("3EB0OTHER", chatJid = other)
        delay(50)

        queuePhoto("3EB0MINE")
        MessageOutbox.flush(app)

        assertFalse("waited for an upload that hadn't begun: $events", events.contains("upload 3EB0MINE"))
        assertTrue("it didn't wait for the other chat's upload: $events", at("sent 3EB0MINE") < at("uploaded 3EB0OTHER"))
        assertTrue(events.contains("sent 3EB0OTHER"))
    }

    @Test
    fun nothingUploadsEarlyWhileOfflineOrForAForward() = runBlocking {
        sendWith()
        preUploadWith()
        MessageOutbox.connectedCheck = { false }
        queuePhoto("3EB0OFFLINE")
        MessageOutbox.connectedCheck = { true }
        queuePhoto("3EB0FORWARD", forwardOf = "3EB0SOURCE")
        MessageOutbox.flush(app)

        assertFalse(events.toString(), events.any { it.startsWith("upload ") })
        assertTrue(events.contains("sent 3EB0OFFLINE") && events.contains("sent 3EB0FORWARD"))
    }

    @Test
    fun aPhotoDeletedBeforeItsTurnForgetsItsUpload() = runBlocking {
        sendWith(slowMs = mapOf("3EB0SLOW" to 300L))
        preUploadWith()
        queueText("3EB0SLOW")
        delay(5)
        queuePhoto("3EB0GONE")
        delay(100)
        // Deleted while the text before it is still sending.
        dao.deleteMessagePermanentlyFromDb("3EB0GONE")

        MessageOutbox.flush(app)
        delay(100)

        assertFalse(events.contains("send 3EB0GONE"))
        assertTrue(events.toString(), events.contains("drop 3EB0GONE"))
    }

    @Test
    fun onlyNewFilesUploadEarly() {
        val photo = OutboxSend.Media(
            chatJid = chat,
            filePath = "/media/a.jpg",
            mimeType = "image/jpeg",
            caption = "",
            wireMode = "standard",
            isVoiceNote = false,
            durationSec = 0,
            waveformCsv = ""
        )
        assertTrue(shouldPreUpload(photo, connected = true))
        assertFalse(shouldPreUpload(photo, connected = false))
        assertFalse(shouldPreUpload(photo.copy(reuseMediaFromId = "3EB0SRC"), connected = true))
        assertFalse(shouldPreUpload(photo.copy(filePath = ""), connected = true))
    }
}
