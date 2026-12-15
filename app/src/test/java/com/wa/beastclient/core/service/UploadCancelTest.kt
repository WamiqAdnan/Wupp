package com.wa.beastclient.core.service

import android.app.Application
import android.content.Context
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.OutboxEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Part A6.5: the X on a photo or video being sent stops its upload. The message stays in the
 * chat marked not sent, isn't tried again on its own, doesn't hold back the chat, and retry
 * sends it. Once it has gone out there is nothing left to stop.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UploadCancelTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val tries: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val stoppedInBridge: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val allowedAgain: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** Uploads in flight in the fake bridge, by message id; a cancel ends them like the bridge does. */
    private val uploads = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    /** Ids whose upload is already done when X is tapped: the send goes on. */
    private val alreadyUploaded: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap
    private val realDelay = MessageOutbox.retryDelay
    private val realPreUploader = MessageOutbox.preUploader
    private val realDropper = MessageOutbox.preUploadDropper

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        WaUiDatabase.closeAndResetInstance()
        AccountManager.init(app)
        AccountManager.roomDatabaseFile(app).let { db ->
            db.parentFile?.listFiles()?.filter { it.name.startsWith(db.name) }?.forEach { it.delete() }
        }
        dao = WaUiDatabase.getInstance(app).waDao()
        MessageOutbox.resetForTest()
        MessageOutbox.waitForServerAck = true
        MessageOutbox.connectedCheck = { true }
        MessageOutbox.backlogGap = { 0L }
        MessageOutbox.retryDelay = { 50L }
        MessageOutbox.preUploader = { _, _ -> false }
        MessageOutbox.preUploadDropper = {}
        MessageOutbox.uploadCanceller = { id ->
            stoppedInBridge += id
            if (id !in alreadyUploaded) {
                uploads[id]?.completeExceptionally(RuntimeException(Whatsbridge.UPLOAD_CANCELLED))
            }
        }
        MessageOutbox.uploadCancelClearer = { id -> allowedAgain += id }
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, send: OutboxSend ->
            tries += id
            if (send is OutboxSend.Media && id.startsWith("SLOW")) {
                val upload = CompletableDeferred<Unit>()
                uploads[id] = upload
                upload.await()
            }
        }
    }

    @After
    fun tearDown() {
        MessageOutbox.connectedCheck = { false }
        uploads.values.forEach { it.cancel() }
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        MessageOutbox.retryDelay = realDelay
        MessageOutbox.preUploader = realPreUploader
        MessageOutbox.preUploadDropper = realDropper
        UploadProgress.resetForTest()
        WaUiDatabase.closeAndResetInstance()
    }

    private val chat = "a@s.whatsapp.net"

    private fun photo(id: String, ts: Long) = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = "me@s.whatsapp.net",
        isFromMe = true,
        timestamp = ts,
        body = "",
        msgType = "IMAGE",
        deliveryStatus = OutboxStatus.PENDING
    )

    private fun photoSend() = OutboxSend.Media(
        chatJid = chat,
        filePath = "/tmp/a.jpg",
        mimeType = "image/jpeg",
        caption = "",
        wireMode = "standard",
        isVoiceNote = false,
        durationSec = 0L,
        waveformCsv = ""
    )

    private suspend fun queuePhoto(id: String, ts: Long = System.currentTimeMillis()) {
        dao.enqueueOutgoingMessage(
            photo(id, ts),
            OutboxEntity(
                messageId = id,
                chatJid = chat,
                kind = OutboxSend.KIND_MEDIA,
                payloadJson = photoSend().toJson(),
                createdAt = ts
            )
        )
    }

    private suspend fun queueText(id: String, ts: Long) {
        dao.enqueueOutgoingMessage(
            MessageEntity(
                id = id,
                chatJid = chat,
                senderJid = "me@s.whatsapp.net",
                isFromMe = true,
                timestamp = ts,
                body = id,
                deliveryStatus = OutboxStatus.PENDING
            ),
            OutboxEntity(
                messageId = id,
                chatJid = chat,
                kind = OutboxSend.KIND_TEXT,
                payloadJson = OutboxSend.Text(chatJid = chat, text = id).toJson(),
                createdAt = ts
            )
        )
    }

    private suspend fun status(id: String) = dao.getMessage(id)?.deliveryStatus

    private suspend fun waitUntil(timeoutMs: Long = 5_000, check: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return true
            delay(10)
        }
        return check()
    }

    private fun triesOf(id: String) = tries.count { it == id }

    @Test
    fun xStopsTheUploadAndLeavesItNotSent() = runBlocking {
        val now = System.currentTimeMillis()
        queuePhoto("SLOW1", now)
        queueText("T1", now + 1)
        MessageOutbox.kick(app)
        assertTrue(waitUntil { uploads.containsKey("SLOW1") })
        UploadProgress.onBridgeEvent(org.json.JSONObject("""{"ids":["SLOW1"],"sent":5,"total":10}"""))

        assertTrue(MessageOutbox.cancelUpload(app, "SLOW1"))

        assertEquals(listOf("SLOW1"), stoppedInBridge.toList())
        assertTrue(waitUntil { status("SLOW1") == OutboxStatus.FAILED })
        val row = assertNotNullRow("SLOW1")
        assertEquals(MessageOutbox.MAX_ATTEMPTS, row.attempts)
        assertEquals(MessageOutbox.CANCELLED_REASON, row.lastError)
        assertFalse(UploadProgress.byMessageId.value.containsKey("SLOW1"))
        // The text written after it isn't held back.
        assertTrue(waitUntil { triesOf("T1") == 1 })
        // Not tried again by itself.
        delay(300)
        assertEquals(1, triesOf("SLOW1"))
        assertEquals(OutboxStatus.FAILED, status("SLOW1"))
        assertTrue(MessageOutbox.isUploadCancelled("SLOW1"))
    }

    @Test
    fun retrySendsItAgain() = runBlocking {
        queuePhoto("SLOW2")
        MessageOutbox.kick(app)
        assertTrue(waitUntil { uploads.containsKey("SLOW2") })
        MessageOutbox.cancelUpload(app, "SLOW2")
        assertTrue(waitUntil { status("SLOW2") == OutboxStatus.FAILED })

        // This time the upload goes through.
        alreadyUploaded += "SLOW2"
        val retried = async(Dispatchers.Default) { MessageOutbox.retry(app, "SLOW2") }
        assertTrue(waitUntil { uploads["SLOW2"]?.isActive == true && triesOf("SLOW2") == 2 })
        uploads["SLOW2"]!!.complete(Unit)
        retried.await()

        assertEquals(listOf("SLOW2"), allowedAgain.toList())
        assertFalse(MessageOutbox.isUploadCancelled("SLOW2"))
        assertTrue(waitUntil { dao.getOutboxRow("SLOW2")?.sentAt?.let { it > 0L } == true })
        assertEquals(OutboxStatus.PENDING, status("SLOW2"))
        MessageOutbox.onServerAck(app, "SLOW2", "")
        assertEquals("SENT", status("SLOW2"))
    }

    @Test
    fun aMessageWhoseUploadIsDoneStillGoesOut() = runBlocking {
        alreadyUploaded += "SLOW3"
        queuePhoto("SLOW3")
        MessageOutbox.kick(app)
        assertTrue(waitUntil { uploads.containsKey("SLOW3") })

        assertTrue(MessageOutbox.cancelUpload(app, "SLOW3"))
        assertEquals(OutboxStatus.FAILED, status("SLOW3"))
        // The bridge had nothing left to stop: the send finishes.
        uploads["SLOW3"]!!.complete(Unit)

        assertTrue(waitUntil { dao.getOutboxRow("SLOW3")?.sentAt?.let { it > 0L } == true })
        assertEquals(OutboxStatus.PENDING, status("SLOW3"))
        assertFalse(MessageOutbox.isUploadCancelled("SLOW3"))
        MessageOutbox.onServerAck(app, "SLOW3", "")
        assertEquals("SENT", status("SLOW3"))
    }

    @Test
    fun nothingToStopOnceItWentOutOrForText() = runBlocking {
        queuePhoto("P4")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { dao.getOutboxRow("P4")?.sentAt?.let { it > 0L } == true })
        assertFalse(MessageOutbox.cancelUpload(app, "P4"))
        assertEquals(OutboxStatus.PENDING, status("P4"))

        MessageOutbox.connectedCheck = { false }
        queueText("T4", System.currentTimeMillis())
        assertFalse(MessageOutbox.cancelUpload(app, "T4"))
        assertFalse(MessageOutbox.cancelUpload(app, "NOPE"))
        assertFalse(MessageOutbox.cancelUpload(app, ""))
        assertTrue(stoppedInBridge.isEmpty())
    }

    @Test
    fun xWhilePreparingKeepsItNotSentAndUnsent() = runBlocking {
        val shown = MessageOutbox.reserve(app, photo("P5", System.currentTimeMillis()))
        assertTrue(MessageOutbox.cancelUpload(app, shown.id))
        assertEquals(OutboxStatus.FAILED, status("P5"))

        MessageOutbox.submit(app, shown, photoSend(), reserved = true)

        assertEquals(OutboxStatus.FAILED, status("P5"))
        val row = assertNotNullRow("P5")
        assertEquals(MessageOutbox.CANCELLED_REASON, row.lastError)
        delay(200)
        assertEquals(0, triesOf("P5"))
        assertFalse(MessageOutbox.isPreparing("P5"))
    }

    @Test
    fun aQueuedPhotoNotYetStartedIsStoppedBeforeItUploads() = runBlocking {
        MessageOutbox.connectedCheck = { false }
        queuePhoto("P6")
        assertTrue(MessageOutbox.cancelUpload(app, "P6"))
        assertEquals(OutboxStatus.FAILED, status("P6"))

        MessageOutbox.connectedCheck = { true }
        MessageOutbox.flush(app)
        delay(200)
        assertEquals(0, triesOf("P6"))
        assertEquals(OutboxStatus.FAILED, status("P6"))
    }

    private suspend fun assertNotNullRow(id: String): OutboxEntity {
        val row = dao.getOutboxRow(id)
        assertNotNull("row $id is kept for retry", row)
        return row!!
    }
}
