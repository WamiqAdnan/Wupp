package com.wa.beastclient.ui.components

import com.wa.beastclient.core.service.ChatLiveState
import com.wa.beastclient.core.service.WaRealtimeService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Part A3.6: a row's live state only changes for its own chat. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatRowLiveTest {
    private val ali = "15550001111@s.whatsapp.net"
    private val sara = "15550002222@s.whatsapp.net"
    private val group = "120363000000000002@g.us"

    @Before
    fun setUp() = ChatLiveState.clearAll()

    @After
    fun tearDown() = ChatLiveState.clearAll()

    @Test
    fun aRowOnlyHearsAboutItsOwnChat() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<ChatRowLive>()
        backgroundScope.launch { chatRowLiveFlow(ali, isGroup = false).collect { seen += it } }
        runCurrent()
        assertEquals(listOf(ChatRowLive()), seen)

        // Someone else typing, going online, being seen: nothing for Ali's row.
        ChatLiveState.setTyping(sara, WaRealtimeService.TYPING_STATE_TYPING)
        ChatLiveState.setPresence(sara, isOnline = true, reportedLastSeen = 0L, nowMs = 1_000L)
        ChatLiveState.setPresence(sara, isOnline = false, reportedLastSeen = 0L, nowMs = 2_000L)
        runCurrent()
        assertEquals(1, seen.size)

        ChatLiveState.setTyping(ali, WaRealtimeService.TYPING_STATE_TYPING)
        runCurrent()
        assertEquals(ChatRowLive(typing = WaRealtimeService.TYPING_STATE_TYPING), seen.last())

        ChatLiveState.setTyping(ali, "")
        ChatLiveState.setPresence(ali, isOnline = true, reportedLastSeen = 0L, nowMs = 3_000L)
        runCurrent()
        assertEquals(ChatRowLive(isOnline = true), seen.last())

        ChatLiveState.setPresence(ali, isOnline = false, reportedLastSeen = 0L, nowMs = 4_000L)
        runCurrent()
        assertEquals(ChatRowLive(lastSeen = 4_000L), seen.last())
        assertEquals(4_000L, seen.last().lastSeenOr(saved = 1_000L))
        assertEquals(9_000L, seen.last().lastSeenOr(saved = 9_000L))
    }

    @Test
    fun aGroupRowNamesWhoIsTypingAndAPersonRowDoesNot() {
        ChatLiveState.setTyping(group, WaRealtimeService.TYPING_STATE_RECORDING, "Omar")
        ChatLiveState.setTyping(ali, WaRealtimeService.TYPING_STATE_TYPING, "Ignored")

        assertEquals(
            ChatRowLive(typing = WaRealtimeService.TYPING_STATE_RECORDING, typingSender = "Omar"),
            chatRowLiveNow(group, isGroup = true)
        )
        assertEquals("", chatRowLiveNow(ali, isGroup = false).typingSender)
        assertEquals(
            ChatPresence(typing = WaRealtimeService.TYPING_STATE_RECORDING, typingSender = "Omar"),
            chatPresenceNow(group, isGroup = true)
        )
    }
}
