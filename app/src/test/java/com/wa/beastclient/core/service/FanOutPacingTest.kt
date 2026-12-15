package com.wa.beastclient.core.service

import android.app.Application
import android.content.Context
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.OutboxEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Part A4.6: forwards and multi-sends keep #636's pacing however they go out. The gaps here are
 * shortened through [MessageOutbox.fanOutGap].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FanOutPacingTest {

    private lateinit var app: Application
    private lateinit var dao: WaDao
    private val order: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val startedAt = ConcurrentHashMap<String, Long>()

    private val realSender = MessageOutbox.sender
    private val realConnected = MessageOutbox.connectedCheck
    private val realGap = MessageOutbox.backlogGap
    private val realFanOutGap = MessageOutbox.fanOutGap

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
        // These tests are about other parts of sending; ServerAckTickTest covers the ack.
        MessageOutbox.waitForServerAck = false
        MessageOutbox.connectedCheck = { true }
        MessageOutbox.backlogGap = { 0L }
        MessageOutbox.sender = { _: Context, _: WaDao, id: String, _: OutboxSend ->
            startedAt[id] = System.nanoTime() / 1_000_000L
            order += id
        }
    }

    @After
    fun tearDown() {
        MessageOutbox.resetForTest()
        MessageOutbox.sender = realSender
        MessageOutbox.connectedCheck = realConnected
        MessageOutbox.backlogGap = realGap
        MessageOutbox.fanOutGap = realFanOutGap
        WaUiDatabase.closeAndResetInstance()
    }

    private var clock = 1_000L

    /** Queues a text the way the app does while offline: saved, waiting for a reconnect. */
    private suspend fun queue(id: String, chat: String, fanOut: Boolean) {
        val ts = clock++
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
                payloadJson = OutboxSend.Text(chatJid = chat, text = id, fanOut = fanOut).toJson(),
                createdAt = ts
            )
        )
    }

    private fun gapBetween(first: String, second: String): Long = startedAt.getValue(second) - startedAt.getValue(first)

    @Test
    fun aForwardQueuedOfflineIsStillSpacedOutAfterTheReconnect() = runBlocking {
        MessageOutbox.fanOutGap = { 150L }
        for (i in 1..4) queue("3EB0F$i", "$i@s.whatsapp.net", fanOut = true)

        MessageOutbox.flush(app)

        assertEquals(4, order.size)
        // Each new chat started at least the gap after the one before, whichever lane it was in.
        val starts = order.map { startedAt.getValue(it) }
        starts.zipWithNext().forEach { (a, b) -> assertTrue("gap ${b - a} in $order", b - a >= 140L) }
    }

    @Test
    fun aMessageTypedInAnotherChatIsNotHeldBackByThePauses() = runBlocking {
        MessageOutbox.fanOutGap = { 400L }
        for (i in 1..3) queue("3EB0F$i", "$i@s.whatsapp.net", fanOut = true)
        queue("3EB0TYPED", "typed@s.whatsapp.net", fanOut = false)

        MessageOutbox.flush(app)

        assertEquals(4, order.size)
        val firstForward = order.first { it.startsWith("3EB0F") }
        assertTrue(
            "the typed message went before the second forwarded copy: $order",
            order.indexOf("3EB0TYPED") <= order.indexOf(firstForward) + 1
        )
        assertTrue(gapBetween(firstForward, "3EB0TYPED") < 300L)
    }

    @Test
    fun moreMessagesToAChatTheRunReachedGoAtOnce() = runBlocking {
        MessageOutbox.fanOutGap = { 300L }
        // Three messages forwarded together to chat A, then the same to chat B.
        for (i in 1..3) queue("3EB0A$i", "a@s.whatsapp.net", fanOut = true)
        for (i in 1..3) queue("3EB0B$i", "b@s.whatsapp.net", fanOut = true)

        MessageOutbox.flush(app)

        assertEquals(6, order.size)
        assertEquals(listOf("3EB0A1", "3EB0A2", "3EB0A3"), order.filter { it.startsWith("3EB0A") })
        assertEquals(listOf("3EB0B1", "3EB0B2", "3EB0B3"), order.filter { it.startsWith("3EB0B") })
        // Only the second chat's first copy waited; more copies to a reached chat didn't.
        assertTrue(kotlin.math.abs(gapBetween("3EB0A1", "3EB0B1")) >= 290L)
        assertTrue("A: ${gapBetween("3EB0A1", "3EB0A3")} ms", gapBetween("3EB0A1", "3EB0A3") < 250L)
        assertTrue("B: ${gapBetween("3EB0B1", "3EB0B3")} ms", gapBetween("3EB0B1", "3EB0B3") < 250L)
    }

    @Test
    fun twoForwardsAtOnceShareOneRun() = runBlocking {
        MessageOutbox.fanOutGap = { 150L }
        // Two forwards to different chats, queued side by side.
        queue("3EB0X1", "x1@s.whatsapp.net", fanOut = true)
        queue("3EB0Y1", "y1@s.whatsapp.net", fanOut = true)
        queue("3EB0X2", "x2@s.whatsapp.net", fanOut = true)
        queue("3EB0Y2", "y2@s.whatsapp.net", fanOut = true)

        MessageOutbox.flush(app)

        val starts = order.map { startedAt.getValue(it) }.sorted()
        // Four new chats: three gaps, not two runs side by side at twice the rate.
        assertTrue("took ${starts.last() - starts.first()} ms for $order", starts.last() - starts.first() >= 420L)
    }

    @Test
    fun aCopyDeletedDuringItsPauseIsNotSent() = runBlocking {
        MessageOutbox.fanOutGap = { 400L }
        queue("3EB0F1", "1@s.whatsapp.net", fanOut = true)
        queue("3EB0F2", "2@s.whatsapp.net", fanOut = true)

        val run = launch { MessageOutbox.flush(app) }
        delay(150)
        dao.deleteMessagePermanentlyFromDb(order.firstOrNull()?.let { if (it == "3EB0F1") "3EB0F2" else "3EB0F1" } ?: "3EB0F2")
        run.join()

        assertEquals("one went, the deleted one didn't: $order", 1, order.size)
    }

    @Test
    fun theFanOutMarkIsKeptInTheQueueAndOldRowsAreNotFanOut() {
        val marked = OutboxSend.Text(chatJid = "a@s.whatsapp.net", text = "hi", fanOut = true)
        assertTrue(OutboxSend.fromJson(OutboxSend.KIND_TEXT, marked.toJson())!!.fanOut)
        val media = OutboxSend.Media(
            chatJid = "a@s.whatsapp.net",
            filePath = "/m/a.jpg",
            mimeType = "image/jpeg",
            caption = "",
            wireMode = "standard",
            isVoiceNote = false,
            durationSec = 0,
            waveformCsv = "",
            fanOut = true
        )
        assertTrue(OutboxSend.fromJson(OutboxSend.KIND_MEDIA, media.toJson())!!.fanOut)
        val contact = OutboxSend.Contact("a@s.whatsapp.net", "A", "vcard", fanOut = true)
        assertTrue(OutboxSend.fromJson(OutboxSend.KIND_CONTACT, contact.toJson())!!.fanOut)
        val location = OutboxSend.Location("a@s.whatsapp.net", 1.0, 2.0, fanOut = true)
        assertTrue(OutboxSend.fromJson(OutboxSend.KIND_LOCATION, location.toJson())!!.fanOut)
        // Queued before this change: a plain message.
        assertFalse(OutboxSend.fromJson(OutboxSend.KIND_TEXT, """{"chatJid":"a@s.whatsapp.net","text":"hi"}""")!!.fanOut)
    }

    @Test
    fun onlyANewChatWaitsAndOnlyForWhatIsLeftOfItsGap() {
        val gap = { _: Int -> 3_000L }
        // The run's first chat, and a chat it already reached: now.
        assertEquals(10_000L, fanOutStartAt(alreadyReached = false, chatsSoFar = 0, lastNewChatAt = null, now = 10_000, gap = gap))
        assertEquals(10_000L, fanOutStartAt(alreadyReached = true, chatsSoFar = 7, lastNewChatAt = 9_000, now = 10_000, gap = gap))
        // A new chat: the gap after the previous new chat, or now if that has passed.
        assertEquals(12_000L, fanOutStartAt(alreadyReached = false, chatsSoFar = 7, lastNewChatAt = 9_000, now = 10_000, gap = gap))
        assertEquals(20_000L, fanOutStartAt(alreadyReached = false, chatsSoFar = 7, lastNewChatAt = 9_000, now = 20_000, gap = gap))
        // Booked ahead of now by the chat before it: queues after that one.
        assertEquals(16_000L, fanOutStartAt(alreadyReached = false, chatsSoFar = 8, lastNewChatAt = 13_000, now = 10_000, gap = gap))
        // #636's real gaps: quick for WhatsApp's first 5, then seconds, with a break every 5.
        val random = kotlin.random.Random(3)
        assertTrue(WaRealtimeService.forwardGapMs(2, random) in 600L until 1_500L)
        assertTrue(WaRealtimeService.forwardGapMs(7, random) in 2_500L until 5_000L)
        assertTrue(WaRealtimeService.forwardGapMs(10, random) in 8_000L until 15_000L)
    }
}
