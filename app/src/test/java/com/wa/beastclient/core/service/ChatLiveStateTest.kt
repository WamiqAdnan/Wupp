package com.wa.beastclient.core.service

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Part A3.6: typing, online and last seen live in memory; last seen is saved in batches. */
class ChatLiveStateTest {
    private val ali = "15550001111@s.whatsapp.net"
    private val sara = "15550002222@s.whatsapp.net"
    private val group = "120363000000000001@g.us"

    @Before
    fun setUp() = ChatLiveState.clearAll()

    @After
    fun tearDown() = ChatLiveState.clearAll()

    @Test
    fun typingIsSetAndClearedWithWhoIsTyping() {
        ChatLiveState.setTyping(group, WaRealtimeService.TYPING_STATE_TYPING, "Ali")
        assertEquals(WaRealtimeService.TYPING_STATE_TYPING, ChatLiveState.typing.value[group])
        assertEquals("Ali", ChatLiveState.typingSenderNames.value[group])

        ChatLiveState.setTyping(group, WaRealtimeService.TYPING_STATE_RECORDING, "Ali")
        assertEquals(WaRealtimeService.TYPING_STATE_RECORDING, ChatLiveState.typing.value[group])

        ChatLiveState.setTyping(group, "", "Ali")
        assertNull(ChatLiveState.typing.value[group])
        assertNull("Who was typing goes away with the typing", ChatLiveState.typingSenderNames.value[group])
    }

    @Test
    fun anUnchangedTypingStateDoesNotEmitANewMap() {
        ChatLiveState.setTyping(ali, WaRealtimeService.TYPING_STATE_TYPING)
        val before = ChatLiveState.typing.value
        ChatLiveState.setTyping(ali, WaRealtimeService.TYPING_STATE_TYPING)
        assertSame(before, ChatLiveState.typing.value)
        ChatLiveState.setTyping(sara, "")
        assertSame("Clearing a chat that wasn't typing changes nothing", before, ChatLiveState.typing.value)
    }

    @Test
    fun onlineThenOfflineWithoutATimeMeansLastSeenJustNow() {
        assertFalse(ChatLiveState.setPresence(ali, isOnline = true, reportedLastSeen = 0L, nowMs = 1_000L))
        assertTrue(ali in ChatLiveState.online.value)

        assertTrue(ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 0L, nowMs = 5_000L))
        assertFalse(ali in ChatLiveState.online.value)
        assertEquals(5_000L, ChatLiveState.lastSeen.value[ali])
    }

    @Test
    fun offlineWithoutATimeForSomeoneNotSeenOnlineRecordsNothing() {
        assertFalse(ChatLiveState.setPresence(sara, isOnline = false, reportedLastSeen = 0L, nowMs = 5_000L))
        assertNull(ChatLiveState.lastSeen.value[sara])
        assertTrue(ChatLiveState.takePendingLastSeen().isEmpty())
    }

    @Test
    fun lastSeenNeverGoesBackwards() {
        assertTrue(ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 9_000L, nowMs = 10_000L))
        assertFalse(ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 3_000L, nowMs = 11_000L))
        assertEquals(9_000L, ChatLiveState.lastSeen.value[ali])
    }

    @Test
    fun aBurstOfPresenceBecomesOneBatchKeepingTheNewestPerContact() {
        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 1_000L, nowMs = 1_000L)
        ChatLiveState.setPresence(sara, isOnline = false, reportedLastSeen = 2_000L, nowMs = 2_000L)
        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 4_000L, nowMs = 4_000L)

        assertEquals(mapOf(ali to 4_000L, sara to 2_000L), ChatLiveState.takePendingLastSeen())
        assertTrue("Each time is handed out once", ChatLiveState.takePendingLastSeen().isEmpty())
        assertEquals("Memory keeps them after saving", 4_000L, ChatLiveState.lastSeen.value[ali])
    }

    @Test
    fun aFailedSaveIsRequeuedUnlessSomethingNewerCameIn() {
        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 1_000L, nowMs = 1_000L)
        ChatLiveState.setPresence(sara, isOnline = false, reportedLastSeen = 2_000L, nowMs = 2_000L)
        val batch = ChatLiveState.takePendingLastSeen()
        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 7_000L, nowMs = 7_000L)

        ChatLiveState.requeueLastSeen(batch)
        assertEquals(mapOf(ali to 7_000L, sara to 2_000L), ChatLiveState.takePendingLastSeen())
    }

    @Test
    fun clearLiveKeepsLastSeenAndClearAllForgetsEverything() {
        ChatLiveState.setTyping(ali, WaRealtimeService.TYPING_STATE_TYPING)
        ChatLiveState.setPresence(sara, isOnline = true, reportedLastSeen = 0L, nowMs = 1_000L)
        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 3_000L, nowMs = 3_000L)

        ChatLiveState.clearLive()
        assertTrue(ChatLiveState.typing.value.isEmpty())
        assertTrue(ChatLiveState.online.value.isEmpty())
        assertEquals(3_000L, ChatLiveState.lastSeen.value[ali])

        ChatLiveState.clearAll()
        assertTrue(ChatLiveState.lastSeen.value.isEmpty())
        assertTrue("Unsaved times of the old account are dropped", ChatLiveState.takePendingLastSeen().isEmpty())
    }

    @Test
    fun blankJidsAreIgnored() {
        ChatLiveState.setTyping("", WaRealtimeService.TYPING_STATE_TYPING)
        assertFalse(ChatLiveState.setPresence("", isOnline = false, reportedLastSeen = 1_000L, nowMs = 1_000L))
        assertTrue(ChatLiveState.typing.value.isEmpty())
        assertTrue(ChatLiveState.lastSeen.value.isEmpty())
    }
}
