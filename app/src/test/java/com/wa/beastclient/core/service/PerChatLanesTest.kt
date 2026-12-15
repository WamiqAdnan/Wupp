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
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Part A4.2: one send lane per chat, at most [MessageOutbox.MAX_IN_FLIGHT] sends at once across
 * all chats, each chat in the order its messages were written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PerChatLanesTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val events: MutableList<String> = Collections.synchronizedList(ArrayList())

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap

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
    }

    @After
    fun tearDown() {
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        WaUiDatabase.closeAndResetInstance()
    }

    private fun sendWith(block: suspend (String, OutboxSend) -> Unit) {
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, send: OutboxSend -> block(id, send) }
    }

    private suspend fun queue(id: String, chat: String, ts: Long, createdAt: Long = ts) {
        dao.enqueueOutgoingMessage(
            MessageEntity(
                id = id,
                chatJid = chat,
                senderJid = "me@s.whatsapp.net",
                senderName = "You",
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
                createdAt = createdAt
            )
        )
    }

    private suspend fun sent(id: String) = dao.getMessage(id)?.deliveryStatus == "SENT" && dao.getOutboxRow(id) == null

    @Test
    fun aTextInOneChatGoesOutWhileABigVideoInAnotherIsStillSending() = runBlocking {
        queue("3EB0VIDEO", "a@s.whatsapp.net", 1_000)
        queue("3EB0TEXT", "b@s.whatsapp.net", 2_000)
        sendWith { id, _ ->
            events += "start $id"
            if (id == "3EB0VIDEO") delay(400)
            events += "end $id"
        }

        MessageOutbox.flush(app)

        assertTrue(sent("3EB0VIDEO") && sent("3EB0TEXT"))
        assertTrue(
            "the text finished before the video: $events",
            events.indexOf("end 3EB0TEXT") < events.indexOf("end 3EB0VIDEO")
        )
    }

    @Test
    fun neverMoreThanTwoSendsAtOnceAcrossChats() = runBlocking {
        for (i in 1..5) queue("3EB0M$i", "$i@s.whatsapp.net", 1_000L + i)
        val running = AtomicInteger()
        val most = AtomicInteger()
        sendWith { _, _ ->
            most.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
            delay(80)
            running.decrementAndGet()
        }

        MessageOutbox.flush(app)

        for (i in 1..5) assertTrue("3EB0M$i sent", sent("3EB0M$i"))
        assertEquals(MessageOutbox.MAX_IN_FLIGHT, most.get())
    }

    @Test
    fun aChatSendsInTheOrderItsMessagesWereWrittenNotQueued() = runBlocking {
        val chat = "a@s.whatsapp.net"
        // The photo was written first but its file took a while, so it was queued last.
        queue("3EB0PHOTO", chat, ts = 1_000, createdAt = 9_000)
        queue("3EB0TEXT", chat, ts = 2_000, createdAt = 3_000)
        sendWith { id, _ -> events += id }

        MessageOutbox.flush(app)

        assertEquals(listOf("3EB0PHOTO", "3EB0TEXT"), events.toList())
    }

    @Test
    fun aTextWrittenAfterAPhotoStillBeingPreparedWaitsForIt() = runBlocking {
        val chat = "a@s.whatsapp.net"
        sendWith { id, _ -> events += id }
        val before = System.currentTimeMillis()
        queue("3EB0EARLIER", chat, ts = before - 10_000)
        MessageOutbox.reserve(
            app,
            MessageEntity(
                id = "3EB0PHOTO",
                chatJid = chat,
                senderJid = "me@s.whatsapp.net",
                isFromMe = true,
                timestamp = before,
                msgType = "IMAGE"
            )
        )
        queue("3EB0LATER", chat, ts = before + 5_000)

        MessageOutbox.flush(app)
        // Written before the photo: goes. Written after: waits for it.
        assertTrue(sent("3EB0EARLIER"))
        assertNotNull(dao.getOutboxRow("3EB0LATER"))

        // The photo's send is dropped, so the text goes.
        MessageOutbox.release(app, "3EB0PHOTO")
        MessageOutbox.flush(app)
        assertTrue(sent("3EB0LATER"))
        assertEquals(listOf("3EB0EARLIER", "3EB0LATER"), events.toList())
    }

    @Test
    fun aTurnedDownMessageHoldsBackOnlyItsOwnChat() = runBlocking {
        queue("3EB0A1", "a@s.whatsapp.net", 1_000)
        queue("3EB0A2", "a@s.whatsapp.net", 2_000)
        queue("3EB0B1", "b@s.whatsapp.net", 1_500)
        sendWith { id, _ ->
            if (id == "3EB0A1") error("not-acceptable")
            events += id
        }

        MessageOutbox.flush(app)

        assertFalse(sent("3EB0A1"))
        assertEquals(1, dao.getOutboxRow("3EB0A1")?.attempts)
        assertNotNull("waits behind A1 to stay in order", dao.getOutboxRow("3EB0A2"))
        assertTrue(sent("3EB0B1"))
        // Offline again before the retry fires, so nothing runs after the test.
        MessageOutbox.connectedCheck = { false }
    }

    @Test
    fun aMessageGivenUpOnNoLongerHoldsBackItsChat() = runBlocking {
        queue("3EB0A1", "a@s.whatsapp.net", 1_000)
        queue("3EB0A2", "a@s.whatsapp.net", 2_000)
        dao.updateOutboxAttempt("3EB0A1", MessageOutbox.MAX_ATTEMPTS - 1, "earlier")
        sendWith { id, _ ->
            if (id == "3EB0A1") error("not-acceptable")
            events += id
        }

        MessageOutbox.flush(app)

        assertEquals(OutboxStatus.FAILED, dao.getMessage("3EB0A1")?.deliveryStatus)
        assertTrue(sent("3EB0A2"))
    }

    @Test
    fun nothingGoesOutWhileOffline() = runBlocking {
        queue("3EB0A1", "a@s.whatsapp.net", 1_000)
        MessageOutbox.connectedCheck = { false }
        sendWith { id, _ -> events += id }

        MessageOutbox.flush(app)

        assertTrue(events.isEmpty())
        assertNotNull(dao.getOutboxRow("3EB0A1"))
        assertNull(dao.getMessage("3EB0A1")?.takeIf { it.deliveryStatus == "SENT" })
    }

    @Test
    fun onlyABacklogIsPacedAndAcrossAllChats() {
        // Queued before the last send started: waits out the gap from that start.
        assertEquals(500L, backlogWaitMs(rowCreatedAt = 900, lastSendStartedAt = 1_000, nowMs = 1_100, gapMs = 600))
        assertEquals(0L, backlogWaitMs(rowCreatedAt = 900, lastSendStartedAt = 1_000, nowMs = 2_000, gapMs = 600))
        // Written after it, or the very first send: goes at once.
        assertEquals(0L, backlogWaitMs(rowCreatedAt = 1_050, lastSendStartedAt = 1_000, nowMs = 1_100, gapMs = 600))
        assertEquals(0L, backlogWaitMs(rowCreatedAt = 900, lastSendStartedAt = 0, nowMs = 1_100, gapMs = 600))
    }

    @Test
    fun onlyEarlierPreparingMessagesInTheSameChatHoldOneBack() {
        val preparing = listOf("a" to 1_000L, "b" to 500L)
        assertTrue(isHeldBehind(preparing, "a", 2_000))
        assertFalse(isHeldBehind(preparing, "a", 900))
        assertFalse(isHeldBehind(preparing, "c", 2_000))
    }
}
