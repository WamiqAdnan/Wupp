package com.wa.beastclient.ui.components

import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageForwardingTest {

    private fun msg(
        msgType: String,
        body: String = "hello",
        isViewOnce: Boolean = false,
        isDeleted: Boolean = false
    ) = MessageEntity(
        id = "m1",
        chatJid = "123@s.whatsapp.net",
        senderJid = "123@s.whatsapp.net",
        senderName = "User",
        isFromMe = false,
        timestamp = 1000L,
        body = body,
        msgType = msgType,
        isViewOnce = isViewOnce,
        isDeletedBySender = isDeleted
    )

    @Test
    fun forwardableMessageTypeAllowsStandardMediaTextDocsAndBlocksViewOnceDeletedOrCalls() {
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("TEXT", "Hi")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("IMAGE", "")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("VIDEO", "")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("GIF", "")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("DOCUMENT", "app.apk")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("STICKER", "")))
        assertTrue(WaRealtimeService.isForwardableMessageType(msg("PTT", "")))

        assertFalse(WaRealtimeService.isForwardableMessageType(msg("TEXT", "   ")))
        assertFalse(WaRealtimeService.isForwardableMessageType(msg("IMAGE", "", isViewOnce = true)))
        assertFalse(WaRealtimeService.isForwardableMessageType(msg("TEXT", "deleted", isDeleted = true)))
        assertFalse(WaRealtimeService.isForwardableMessageType(msg("CALL", "Missed call")))
        assertFalse(WaRealtimeService.isForwardableMessageType(msg("UNDECRYPTABLE", "")))
    }

    @Test
    fun normalizeForwardTargetsDeduplicatesSkipsChannelsBroadcastsAndAllowsAboveFive() {
        val normalized = WaRealtimeService.normalizeForwardTargetJids(
            listOf(
                "111@s.whatsapp.net",
                "status@broadcast",
                "chan@newsletter",
                "111@s.whatsapp.net",
                "222@g.us",
                "333@s.whatsapp.net",
                "444@s.whatsapp.net",
                "555@s.whatsapp.net",
                "666@s.whatsapp.net",
                "777@s.whatsapp.net"
            )
        )
        assertEquals(
            listOf(
                "111@s.whatsapp.net",
                "222@g.us",
                "333@s.whatsapp.net",
                "444@s.whatsapp.net",
                "555@s.whatsapp.net",
                "666@s.whatsapp.net",
                "777@s.whatsapp.net"
            ),
            normalized
        )
        assertEquals(50, WaRealtimeService.MAX_FORWARD_RECIPIENTS)
    }

    @Test
    fun chunkForwardTargetsSplitsIntoBatchesOfFiveAndGapsAreSafe() {
        val targets = (1..12).map { "$it@s.whatsapp.net" }
        val batches = WaRealtimeService.chunkForwardTargets(targets)
        assertEquals(3, batches.size)
        assertEquals(5, batches[0].size)
        assertEquals(5, batches[1].size)
        assertEquals(2, batches[2].size)

        val rng = kotlin.random.Random(42)
        assertEquals(0L, WaRealtimeService.forwardGapMs(0, rng))
        repeat(50) {
            // The first 5 chats: quick, like tapping.
            for (i in 1..4) assertTrue(WaRealtimeService.forwardGapMs(i, rng) in 600L until 1_500L)
            // After that: a few seconds per chat, a longer break every 5.
            for (i in listOf(6, 7, 8, 9, 11, 49)) assertTrue(WaRealtimeService.forwardGapMs(i, rng) in 2_500L until 5_000L)
            for (i in listOf(5, 10, 45)) assertTrue(WaRealtimeService.forwardGapMs(i, rng) in 8_000L until 15_000L)
        }
        // 50 chats can never all go out within a minute.
        val minTotal = (0 until 50).sumOf { i ->
            when {
                i == 0 -> 0L
                i < 5 -> 600L
                i % 5 == 0 -> 8_000L
                else -> 2_500L
            }
        }
        assertTrue(minTotal > 60_000L)
    }

    @Test
    fun filterForwardTargetChatsExcludesChannelsCommunitiesAndLockedGroups() {
        val chats = listOf(
            ChatEntity(jid = "alice@s.whatsapp.net", name = "Alice", lastMessageTimestamp = 300),
            ChatEntity(jid = "locked@g.us", name = "Announcements", isGroup = true, lastMessageTimestamp = 400),
            ChatEntity(jid = "friends@g.us", name = "Friends", isGroup = true, lastMessageTimestamp = 500),
            ChatEntity(jid = "news@newsletter", name = "News", lastMessageTimestamp = 600),
            ChatEntity(jid = "comm@g.us", name = "Community", isGroup = true, isCommunityParent = true, lastMessageTimestamp = 700)
        )
        val filtered = filterForwardTargetChats(
            allChats = chats,
            announceLockedGroups = setOf("locked@g.us"),
            query = ""
        )
        assertEquals(listOf("friends@g.us", "alice@s.whatsapp.net"), filtered.map { it.jid })

        val searched = filterForwardTargetChats(
            allChats = chats,
            announceLockedGroups = setOf("locked@g.us"),
            query = "ali"
        )
        assertEquals(listOf("alice@s.whatsapp.net"), searched.map { it.jid })
    }
}
