package com.wa.beastclient.ui.components

import com.wa.beastclient.core.service.WaRealtimeService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingStatusTest {

    @Test
    fun storedStateMapsToKind() {
        assertEquals(TypingKind.NONE, typingKindOf(null))
        assertEquals(TypingKind.NONE, typingKindOf(""))
        assertEquals(TypingKind.TYPING, typingKindOf(WaRealtimeService.TYPING_STATE_TYPING))
        assertEquals(TypingKind.RECORDING, typingKindOf(WaRealtimeService.TYPING_STATE_RECORDING))
        // Older stored values from before this change.
        assertEquals(TypingKind.RECORDING, typingKindOf("recording"))
        assertEquals(TypingKind.TYPING, typingKindOf("composing"))
    }

    @Test
    fun labelsComeFromStringsNotTheStoredText() {
        assertEquals("", typingStatusLabel(""))
        assertEquals("typing…", typingStatusLabel(WaRealtimeService.TYPING_STATE_TYPING))
        assertEquals("recording audio…", typingStatusLabel(WaRealtimeService.TYPING_STATE_RECORDING))
    }

    @Test
    fun groupLabelsNameWhoIsTyping() {
        assertEquals("Ali is typing…", typingStatusLabel(WaRealtimeService.TYPING_STATE_TYPING, "Ali"))
        assertEquals("Ali is recording audio…", typingStatusLabel(WaRealtimeService.TYPING_STATE_RECORDING, " Ali "))
    }

    @Test
    fun typerNamesAreAddedAndRemoved() {
        val jid = "typing-test@g.us"
        com.wa.beastclient.core.service.ChatLiveState.setTyping(jid, WaRealtimeService.TYPING_STATE_TYPING, "Ali")
        assertEquals("Ali", com.wa.beastclient.core.service.ChatLiveState.typingSenderNames.value[jid])
        com.wa.beastclient.core.service.ChatLiveState.setTyping(jid, "")
        assertEquals(null, com.wa.beastclient.core.service.ChatLiveState.typingSenderNames.value[jid])
    }

    @Test
    fun safetyTimeoutOutlastsTypingUpdatesButNotForever() {
        // Long enough to cover gaps between "typing" updates; short enough to clear a closed app.
        assertTrue(WaRealtimeService.TYPING_SAFETY_TIMEOUT_MS in 15_000L..30_000L)
    }
}
