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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Part A4.4: a message WhatsApp turns down is tried again after 2 s, 5 s, 15 s and 60 s, then
 * marked not sent with a red "!" until the user taps Retry. Pauses here are shortened by the
 * [MessageOutbox.retryDelay] hook.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RetryBackoffTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val tries: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val failuresLeft = ConcurrentHashMap<String, AtomicInteger>()

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap
    private val realDelay = MessageOutbox.retryDelay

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
        // Fails each message as many times as [failuresLeft] says, then lets it through.
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, _: OutboxSend ->
            tries += id
            if ((failuresLeft[id]?.getAndDecrement() ?: 0) > 0) error("not-acceptable")
        }
    }

    @After
    fun tearDown() {
        MessageOutbox.connectedCheck = { false }
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        MessageOutbox.retryDelay = realDelay
        WaUiDatabase.closeAndResetInstance()
    }

    private fun failFirst(id: String, times: Int) {
        failuresLeft[id] = AtomicInteger(times)
    }

    private suspend fun queue(id: String, chat: String = "a@s.whatsapp.net", ts: Long = System.currentTimeMillis()) {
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

    private suspend fun sent(id: String) = dao.getMessage(id)?.deliveryStatus == "SENT" && dao.getOutboxRow(id) == null

    private suspend fun waitUntil(timeoutMs: Long, check: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (check()) return true
            delay(10)
        }
        return check()
    }

    private fun triesOf(id: String) = tries.count { it == id }

    @Test
    fun pausesGrowThenStopAtAMinute() {
        assertEquals(listOf(2_000L, 5_000L, 15_000L, 60_000L), (1..4).map { retryDelayMs(it) })
        assertEquals(60_000L, retryDelayMs(9))
        assertEquals(5, MessageOutbox.MAX_ATTEMPTS)
    }

    @Test
    fun aTurnedDownMessageIsTriedAgainOnItsOwnAndGoesOut() = runBlocking {
        MessageOutbox.retryDelay = { 80L }
        failFirst("3EB0A1", 2)
        queue("3EB0A1")

        MessageOutbox.flush(app)

        assertTrue("sent after two pauses: $tries", waitUntil(2_000) { sent("3EB0A1") })
        assertEquals(3, triesOf("3EB0A1"))
    }

    @Test
    fun afterFiveTriesItIsMarkedNotSentAndStopsTrying() = runBlocking {
        MessageOutbox.retryDelay = { 30L }
        failFirst("3EB0A1", 100)
        queue("3EB0A1")

        MessageOutbox.flush(app)

        assertTrue(waitUntil(2_000) { dao.getMessage("3EB0A1")?.deliveryStatus == OutboxStatus.FAILED })
        delay(200)
        assertEquals("no endless loop: $tries", MessageOutbox.MAX_ATTEMPTS, triesOf("3EB0A1"))
        assertNotNull("kept for Retry", dao.getOutboxRow("3EB0A1"))
    }

    @Test
    fun aNewMessageInTheChatDoesNotCutThePauseShort() = runBlocking {
        MessageOutbox.retryDelay = { 400L }
        failFirst("3EB0A1", 1)
        queue("3EB0A1", ts = 1_000)
        MessageOutbox.flush(app)
        assertEquals(1, triesOf("3EB0A1"))

        // Written during the pause: starts the lane, which must not try A1 early.
        queue("3EB0A2", ts = 2_000)
        MessageOutbox.flush(app)
        assertEquals("tried again early: $tries", 1, triesOf("3EB0A1"))
        assertFalse("A2 waits behind A1 to stay in order", sent("3EB0A2"))

        assertTrue(waitUntil(2_000) { sent("3EB0A1") && sent("3EB0A2") })
        assertEquals(listOf("3EB0A1", "3EB0A1", "3EB0A2"), tries.toList())
    }

    @Test
    fun eachChatWaitsOutOnlyItsOwnPause() = runBlocking {
        MessageOutbox.retryDelay = { 5_000L }
        failFirst("3EB0A1", 1)
        queue("3EB0A1", chat = "a@s.whatsapp.net")
        MessageOutbox.flush(app)

        // A short pause in another chat isn't lost behind chat A's long one.
        MessageOutbox.retryDelay = { 80L }
        failFirst("3EB0B1", 1)
        queue("3EB0B1", chat = "b@s.whatsapp.net")
        MessageOutbox.flush(app)

        assertTrue("B retried on its own timer: $tries", waitUntil(1_500) { sent("3EB0B1") })
        assertEquals(1, triesOf("3EB0A1"))
    }

    @Test
    fun tappingRetrySkipsThePause() = runBlocking {
        MessageOutbox.retryDelay = { 10_000L }
        failFirst("3EB0A1", 1)
        queue("3EB0A1")
        MessageOutbox.flush(app)
        assertFalse(sent("3EB0A1"))

        MessageOutbox.retry(app, "3EB0A1")

        assertTrue(sent("3EB0A1"))
        assertEquals(2, triesOf("3EB0A1"))
    }

    @Test
    fun aMessageWhoseFileIsGoneIsMarkedNotSentAtOnce() = runBlocking {
        MessageOutbox.retryDelay = { 30L }
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, _: OutboxSend ->
            tries += id
            throw MediaFileGone("/media/$id.jpg")
        }
        queue("3EB0A1", ts = 1_000)
        queue("3EB0A2", ts = 2_000)

        MessageOutbox.flush(app)
        delay(150)

        assertEquals(OutboxStatus.FAILED, dao.getMessage("3EB0A1")?.deliveryStatus)
        assertEquals("tried once, not five times: $tries", 1, triesOf("3EB0A1"))
        // It doesn't hold back the chat either.
        assertEquals(1, triesOf("3EB0A2"))
    }

    @Test
    fun aGoneFileCountsEvenIfTheConnectionDroppedToo() {
        assertEquals(SendFailure.Rejected(1, giveUp = true), classifySendFailure(0, stillConnected = false, permanent = true))
        assertEquals(SendFailure.ConnectionLost, classifySendFailure(0, stillConnected = false))
    }
}
