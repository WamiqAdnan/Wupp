package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.core.service.OutboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Part A4.7: clock → one tick → two ticks → blue → played, and never back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DeliveryStatusOrderTest {

    private lateinit var db: WaUiDatabase
    private lateinit var dao: WaDao
    private val chat = "111@s.whatsapp.net"

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.waDao()
    }

    @After
    fun tearDown() = db.close()

    private fun mine(id: String, status: String, ts: Long = 1_000) = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = "me@s.whatsapp.net",
        senderName = "You",
        isFromMe = true,
        timestamp = ts,
        body = "hello $id",
        deliveryStatus = status
    )

    private fun theirs(id: String, status: String, ts: Long = 1_000) = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = chat,
        senderName = "Sam",
        isFromMe = false,
        timestamp = ts,
        body = "hi $id",
        deliveryStatus = status
    )

    private suspend fun save(message: MessageEntity) = dao.upsertIncomingMessageAndRefreshChat(
        message = message,
        chatNameHint = "Sam",
        isGroup = false,
        incrementUnread = true
    )

    private suspend fun status(id: String) = dao.getMessage(id)?.deliveryStatus

    @Test
    fun ranksGoForwardOnly() {
        assertEquals("READ", furthestDeliveryStatus("READ", "SENT"))
        assertEquals("READ", furthestDeliveryStatus("READ", "DELIVERED"))
        assertEquals("PLAYED", furthestDeliveryStatus("PLAYED", "READ"))
        assertEquals("DELIVERED", furthestDeliveryStatus("SENT", "DELIVERED"))
        assertEquals("SENT", furthestDeliveryStatus("PENDING", "SENT"))
        assertEquals("SENT", furthestDeliveryStatus("FAILED", "SENT"))
        assertEquals("SENT", furthestDeliveryStatus("SENT", "PENDING"))
        assertEquals("READ", furthestDeliveryStatus("READ", ""))
        assertEquals("DELIVERED", furthestDeliveryStatus("", "DELIVERED"))
        // A tie keeps what's stored, so a save never flips waiting and not sent.
        assertEquals("FAILED", furthestDeliveryStatus("FAILED", "PENDING"))
        assertEquals("PENDING", furthestDeliveryStatus("PENDING", "FAILED"))
        // …except a tick saved while offline gives way to the real one.
        assertEquals("SENT", furthestDeliveryStatus("LOCAL_SENT", "SENT"))
        assertEquals("SENT", furthestDeliveryStatus("SENT", "LOCAL_SENT"))
    }

    @Test
    fun savingAgainKeepsBlueTicksAndTheirTimes() = runBlocking {
        dao.upsertMessage(mine("3EB0A", "SENT"))
        dao.updateDeliveryStatus("3EB0A", "DELIVERED", receiptTs = 2_000)
        dao.updateDeliveryStatus("3EB0A", "READ", receiptTs = 3_000)

        // An echo or a history sync brings the same message with an older status.
        dao.upsertMessage(mine("3EB0A", "SENT").copy(body = "hello again"))

        val stored = dao.getMessage("3EB0A")!!
        assertEquals("READ", stored.deliveryStatus)
        assertEquals(2_000L, stored.deliveredAt)
        assertEquals(3_000L, stored.readAt)
        // The rest of the save still goes through.
        assertEquals("hello again", stored.body)
    }

    @Test
    fun aHigherStatusStillMovesForward() = runBlocking {
        dao.upsertMessage(mine("3EB0B", "SENT"))
        dao.upsertMessage(mine("3EB0B", "DELIVERED"))
        assertEquals("DELIVERED", status("3EB0B"))
        dao.updateDeliveryStatus("3EB0B", "PLAYED", receiptTs = 5_000)
        assertEquals("PLAYED", status("3EB0B"))
        assertEquals(5_000L, dao.getMessage("3EB0B")!!.playedAt)
    }

    @Test
    fun anEchoDoesNotLowerTheBubbleOrTheChatList() = runBlocking {
        save(mine("3EB0C", "SENT"))
        dao.updateDeliveryStatus("3EB0C", "READ", receiptTs = 3_000)
        assertEquals("READ", dao.getChat(chat)?.lastMessageStatus)

        save(mine("3EB0C", "SENT"))

        assertEquals("READ", status("3EB0C"))
        assertEquals("READ", dao.getChat(chat)?.lastMessageStatus)
    }

    @Test
    fun aMessageYouReadStaysReadWhenSyncedAgain() = runBlocking {
        save(theirs("ABC1", "DELIVERED"))
        assertEquals(1, dao.getChat(chat)?.unreadCount)
        dao.markIncomingLocallyRead(chat)
        assertEquals("READ", status("ABC1"))

        // History sync saves incoming messages as delivered.
        save(theirs("ABC1", "DELIVERED"))

        assertEquals("READ", status("ABC1"))
        assertEquals(1, dao.getChat(chat)?.unreadCount)
    }

    @Test
    fun clockAndNotSentStillSwitchThroughTheOutbox() = runBlocking {
        dao.upsertMessage(mine("3EB0D", OutboxStatus.PENDING))
        dao.markUnsent("3EB0D", OutboxStatus.FAILED)
        assertEquals(OutboxStatus.FAILED, status("3EB0D"))

        // Re-saving the bubble (an edit while queued) doesn't undo that.
        dao.upsertMessage(mine("3EB0D", OutboxStatus.PENDING).copy(body = "edited"))
        assertEquals(OutboxStatus.FAILED, status("3EB0D"))

        dao.markUnsent("3EB0D", OutboxStatus.PENDING)
        assertEquals(OutboxStatus.PENDING, status("3EB0D"))
        dao.updateDeliveryStatus("3EB0D", "SENT")
        assertEquals("SENT", status("3EB0D"))
    }

    @Test
    fun aNewerMessageStillSetsTheChatListTicks() = runBlocking {
        save(mine("3EB0E", "SENT", ts = 1_000))
        dao.updateDeliveryStatus("3EB0E", "READ", receiptTs = 2_000)
        save(mine("3EB0F", "SENT", ts = 5_000))
        assertEquals("3EB0F", dao.getChat(chat)?.lastMessageId)
        assertEquals("SENT", dao.getChat(chat)?.lastMessageStatus)
    }
}
