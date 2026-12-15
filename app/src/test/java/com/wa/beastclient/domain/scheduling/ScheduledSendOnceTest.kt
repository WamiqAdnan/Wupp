package com.wa.beastclient.domain.scheduling

import android.app.Application
import android.content.Context
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Part A4.5: a scheduled message goes out once, under one id, even when the alarm and the watchdog
 * run at the same moment or the app dies mid-send.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScheduledSendOnceTest {

    private lateinit var app: Application
    private val sends: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val inChat = ConcurrentHashMap<String, MessageEntity>()

    private val realSender = ScheduledMessageManager.sender
    private val realQueued = ScheduledMessageManager.queuedMessage
    private val realLoggedIn = ScheduledMessageManager.loggedInCheck
    private val realPacing = ScheduledMessageManager.pacingMs

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        AccountManager.init(app)
        AccountManager.getScopedPreferences(app, "wupp_scheduled_messages").edit().clear().commit()
        ScheduledMessageManager.reloadForActiveAccount(app)
        ScheduledMessageManager.loggedInCheck = { true }
        ScheduledMessageManager.pacingMs = 0L
        ScheduledMessageManager.queuedMessage = { _: Context, id: String -> inChat[id] }
        sendWith { _, messageId -> Result.success(queue(messageId)) }
    }

    @After
    fun tearDown() {
        ScheduledMessageManager.sender = realSender
        ScheduledMessageManager.queuedMessage = realQueued
        ScheduledMessageManager.loggedInCheck = realLoggedIn
        ScheduledMessageManager.pacingMs = realPacing
        AccountManager.getScopedPreferences(app, "wupp_scheduled_messages").edit().clear().commit()
        ScheduledMessageManager.reloadForActiveAccount(app)
    }

    private fun sendWith(block: suspend (ScheduledMessage, String) -> Result<MessageEntity>) {
        ScheduledMessageManager.sender = { _: Context, item: ScheduledMessage, messageId: String ->
            sends += messageId
            delay(100)
            block(item, messageId)
        }
    }

    /** What the real send does first: the message is saved in its chat, waiting to go. */
    private fun queue(messageId: String) = MessageEntity(
        id = messageId,
        chatJid = CHAT,
        senderJid = "me@s.whatsapp.net",
        isFromMe = true,
        timestamp = System.currentTimeMillis(),
        body = "hi"
    ).also { inChat[messageId] = it }

    /** A due message, as the app finds it on disk when it starts (after a crash, mid-send). */
    private fun due(pendingMessageId: String = "") = ScheduledMessage(
        id = "sched-1",
        chatJid = CHAT,
        text = "hi",
        scheduledEpochMs = System.currentTimeMillis() - 1_000,
        pendingMessageId = pendingMessageId
    ).also {
        AccountManager.getScopedPreferences(app, "wupp_scheduled_messages").edit()
            .putString("scheduled_messages_json", ScheduledMessageManager.encodeMessagesJson(listOf(it)))
            .commit()
        ScheduledMessageManager.reloadForActiveAccount(app)
    }

    private fun stored() = ScheduledMessageManager.messages.value.single()

    @Test
    fun theAlarmAndTheWatchdogAtOnceSendItOnce() = runBlocking {
        due()

        listOf(
            async { ScheduledMessageManager.processDueMessages(app) },
            async { ScheduledMessageManager.processDueMessages(app) }
        ).awaitAll()

        assertEquals("one send: $sends", 1, sends.size)
        assertEquals(ScheduledStatus.SENT, stored().status)
        assertEquals("", stored().pendingMessageId)
    }

    @Test
    fun itsIdIsOnDiskBeforeItIsSent() = runBlocking {
        due()
        var savedFirst = false
        sendWith { _, messageId ->
            val onDisk = AccountManager.getScopedPreferences(app, "wupp_scheduled_messages")
                .getString("scheduled_messages_json", null)
            savedFirst = ScheduledMessageManager.decodeMessagesJson(onDisk).single().pendingMessageId == messageId
            Result.success(queue(messageId))
        }

        ScheduledMessageManager.processDueMessages(app)

        assertTrue(savedFirst)
    }

    @Test
    fun afterACrashMidSendItIsNotSentAgain() = runBlocking {
        // The app died after the message was queued but before it was marked sent.
        queue("3EB0CLAIMED")
        due(pendingMessageId = "3EB0CLAIMED")

        ScheduledMessageManager.processDueMessages(app)

        assertTrue("no second copy: $sends", sends.isEmpty())
        assertEquals(ScheduledStatus.SENT, stored().status)
    }

    @Test
    fun afterACrashBeforeItWasQueuedItGoesUnderTheSameId() = runBlocking {
        due(pendingMessageId = "3EB0CLAIMED")

        ScheduledMessageManager.processDueMessages(app)

        assertEquals(listOf("3EB0CLAIMED"), sends.toList())
        assertEquals(ScheduledStatus.SENT, stored().status)
    }

    @Test
    fun aSendThatFailsAfterItWasQueuedIsNotMarkedFailed() = runBlocking {
        due()
        sendWith { _, messageId ->
            queue(messageId)
            Result.failure(IllegalStateException("after the insert"))
        }

        ScheduledMessageManager.processDueMessages(app)

        // Marked failed, a Retry would send a second copy; the outbox sends this one.
        assertEquals(ScheduledStatus.SENT, stored().status)
    }

    @Test
    fun aRepeatingMessageGetsANewIdEachTime() = runBlocking {
        ScheduledMessageManager.scheduleMessage(
            app,
            ScheduledMessage(
                id = "sched-daily",
                chatJid = CHAT,
                text = "hi",
                scheduledEpochMs = System.currentTimeMillis() - 1_000,
                repeatType = ScheduledRepeatType.DAILY
            )
        )
        ScheduledMessageManager.processDueMessages(app)
        val next = stored()
        assertEquals(ScheduledStatus.PENDING, next.status)
        assertEquals("", next.pendingMessageId)

        // The next day's send, made due now.
        ScheduledMessageManager.updateScheduledMessage(app, next.copy(scheduledEpochMs = System.currentTimeMillis() - 1_000))
        ScheduledMessageManager.processDueMessages(app)

        assertEquals(2, sends.size)
        assertTrue("two different ids: $sends", sends[0] != sends[1])
    }

    @Test
    fun editingStartsANewSendAndTheIdSurvivesARestart() {
        val item = due(pendingMessageId = "3EB0OLD")
        assertEquals("kept across a restart", "3EB0OLD", stored().pendingMessageId)

        ScheduledMessageManager.updateScheduledMessage(app, item.copy(text = "edited"))
        assertEquals("", stored().pendingMessageId)

        due(pendingMessageId = "3EB0OLD")
        ScheduledMessageManager.scheduleMessage(app, item.copy(text = "edited again"))
        assertEquals("", stored().pendingMessageId)
    }

    private companion object {
        const val CHAT = "a@s.whatsapp.net"
    }
}
