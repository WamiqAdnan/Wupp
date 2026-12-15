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

/**
 * True one tick: a message keeps its clock until WhatsApp confirms it has it (the server's ack),
 * a turn-down shows "Not sent" or is tried again, and a lost ack means the message goes out again
 * under the same id.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ServerAckTickTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val tries: MutableList<String> = Collections.synchronizedList(ArrayList())
    @Volatile private var connected = true

    /** What the fake WhatsApp answers inside the send call, before it returns (null = later). */
    @Volatile private var ackDuringSend: ((String) -> String?)? = null

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap
    private val realDelay = MessageOutbox.retryDelay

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
        MessageOutbox.connectedCheck = { connected }
        MessageOutbox.backlogGap = { 0L }
        MessageOutbox.retryDelay = { 50L }
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, _: OutboxSend ->
            tries += id
            ackDuringSend?.invoke(id)?.let { error -> MessageOutbox.onServerAck(app, id, error) }
        }
    }

    @After
    fun tearDown() {
        connected = false
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        MessageOutbox.retryDelay = realDelay
        WaUiDatabase.closeAndResetInstance()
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

    private suspend fun status(id: String) = dao.getMessage(id)?.deliveryStatus

    /** Went out once and now waits for its ack, still on the clock. */
    private suspend fun waiting(id: String) =
        dao.getOutboxRow(id)?.sentAt?.let { it > 0L } == true && status(id) == OutboxStatus.PENDING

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
    fun theClockStaysUntilWhatsAppHasTheMessage() = runBlocking {
        queue("3EB0A1")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0A1") })
        assertEquals(OutboxStatus.PENDING, dao.getChat("a@s.whatsapp.net")?.lastMessageStatus)

        MessageOutbox.onServerAck(app, "3EB0A1", "")

        assertEquals("SENT", status("3EB0A1"))
        assertEquals("SENT", dao.getChat("a@s.whatsapp.net")?.lastMessageStatus)
        assertNull(dao.getOutboxRow("3EB0A1"))
        assertEquals(1, triesOf("3EB0A1"))
    }

    @Test
    fun anAckThatBeatsTheSendCallStillCounts() = runBlocking {
        ackDuringSend = { "" }
        queue("3EB0A2")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { status("3EB0A2") == "SENT" && dao.getOutboxRow("3EB0A2") == null })
        assertEquals(1, triesOf("3EB0A2"))
    }

    @Test
    fun laterMessagesDoNotWaitForAnEarlierAck() = runBlocking {
        val now = System.currentTimeMillis()
        queue("3EB0B1", ts = now)
        queue("3EB0B2", ts = now + 1)
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0B1") && waiting("3EB0B2") })
        assertEquals(listOf("3EB0B1", "3EB0B2"), tries.toList())

        MessageOutbox.onServerAck(app, "3EB0B2", "")
        MessageOutbox.onServerAck(app, "3EB0B1", "")
        assertEquals("SENT", status("3EB0B1"))
        assertEquals("SENT", status("3EB0B2"))
    }

    @Test
    fun aTurnDownThatCannotChangeShowsNotSentAtOnce() = runBlocking {
        queue("3EB0C1")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0C1") })

        MessageOutbox.onServerAck(app, "3EB0C1", "479")

        assertEquals(OutboxStatus.FAILED, status("3EB0C1"))
        assertNotNull(dao.getOutboxRow("3EB0C1"))
        delay(300)
        assertEquals("not tried again by itself", 1, triesOf("3EB0C1"))

        // Retry sends it again under the same id.
        MessageOutbox.retry(app, "3EB0C1")
        assertTrue(waitUntil { triesOf("3EB0C1") == 2 && waiting("3EB0C1") })
        MessageOutbox.onServerAck(app, "3EB0C1", "")
        assertEquals("SENT", status("3EB0C1"))
    }

    @Test
    fun aBusyServerTurnDownIsTriedAgainUnderTheSameId() = runBlocking {
        queue("3EB0D1")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0D1") })

        MessageOutbox.onServerAck(app, "3EB0D1", "503")

        assertTrue(waitUntil { triesOf("3EB0D1") == 2 })
        assertEquals(OutboxStatus.PENDING, status("3EB0D1"))
        assertEquals(1, dao.getOutboxRow("3EB0D1")?.attempts)
        assertTrue(waitUntil { waiting("3EB0D1") })
        MessageOutbox.onServerAck(app, "3EB0D1", "")
        assertEquals("SENT", status("3EB0D1"))
    }

    @Test
    fun noAnswerInTimeSendsItAgainThenGivesUp() = runBlocking {
        MessageOutbox.ackTimeout = { 100L }
        queue("3EB0E1")
        MessageOutbox.flush(app)

        assertTrue(waitUntil { status("3EB0E1") == OutboxStatus.FAILED })
        assertEquals(MessageOutbox.MAX_ATTEMPTS, triesOf("3EB0E1"))
        assertEquals(MessageOutbox.MAX_ATTEMPTS, dao.getOutboxRow("3EB0E1")?.attempts)
    }

    @Test
    fun aLostConnectionResendsOnceItIsBack() = runBlocking {
        queue("3EB0F1")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0F1") })

        connected = false
        MessageOutbox.onConnectionLost()
        MessageOutbox.flush(app)
        delay(200)
        assertEquals("nothing goes out while offline", 1, triesOf("3EB0F1"))
        assertEquals(OutboxStatus.PENDING, status("3EB0F1"))

        connected = true
        MessageOutbox.flush(app)
        assertTrue(waitUntil { triesOf("3EB0F1") == 2 })
        // A dropped connection isn't WhatsApp turning it down.
        assertEquals(0, dao.getOutboxRow("3EB0F1")?.attempts)
        MessageOutbox.onServerAck(app, "3EB0F1", "")
        assertEquals("SENT", status("3EB0F1"))
    }

    @Test
    fun aMessageWaitingForItsAckHasAlreadyGoneOut() = runBlocking {
        connected = false
        queue("3EB0G1")
        assertTrue(MessageOutbox.isQueued(app, "3EB0G1"))

        connected = true
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0G1") })

        // The other person may have it: delete and edit have to go to WhatsApp.
        assertFalse(MessageOutbox.isQueued(app, "3EB0G1"))
        assertFalse(MessageOutbox.editQueuedText(app, "3EB0G1", "changed"))
        assertEquals("3EB0G1", dao.getMessage("3EB0G1")?.body)
    }

    @Test
    fun deletedForEveryoneWhileWaitingIsNeverSentAgain() = runBlocking {
        queue("3EB0H1")
        MessageOutbox.flush(app)
        assertTrue(waitUntil { waiting("3EB0H1") })

        dao.markMessageRevoked("3EB0H1", System.currentTimeMillis())
        MessageOutbox.onConnectionLost()
        MessageOutbox.flush(app)

        assertTrue(waitUntil { dao.getOutboxRow("3EB0H1") == null })
        assertEquals(1, triesOf("3EB0H1"))
    }

    @Test
    fun anAckForAMessageNotInTheQueueChangesNothing() = runBlocking {
        dao.upsertMessage(
            MessageEntity(
                id = "POLL1",
                chatJid = "a@s.whatsapp.net",
                senderJid = "me@s.whatsapp.net",
                isFromMe = true,
                timestamp = 1_000,
                body = "poll",
                deliveryStatus = "SENT"
            )
        )
        MessageOutbox.onServerAck(app, "POLL1", "")
        MessageOutbox.onServerAck(app, "POLL1", "479")
        MessageOutbox.onServerAck(app, "UNKNOWN", "")
        MessageOutbox.onServerAck(app, "", "")
        assertEquals("SENT", status("POLL1"))
    }

    @Test
    fun onlyAFewTurnDownsAreWorthAnotherTry() {
        listOf("420", "421", "500", "503", " 503 ").forEach { assertTrue(it, isRetryableNack(it)) }
        listOf("400", "404", "406", "463", "479", "429", "", "abc").forEach { assertFalse(it, isRetryableNack(it)) }
    }
}
