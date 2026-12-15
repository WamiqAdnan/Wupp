package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Typing and recording states go out like WhatsApp's, at most once per 5 s per state (Part A5). */
class ChatStatePacerTest {

    @Test
    fun theFirstKeystrokeSendsTyping() {
        val pacer = ChatStatePacer()
        assertEquals(ChatStateActivity.TYPING, pacer.onActivity(ChatStateActivity.TYPING, 1_000L))
    }

    @Test
    fun steadyTypingResendsAtMostEveryFiveSeconds() {
        val pacer = ChatStatePacer()
        var sent = 0
        // A keystroke every 200 ms for 30 s.
        for (t in 0L..30_000L step 200L) {
            if (pacer.onActivity(ChatStateActivity.TYPING, t) != null) sent++
        }
        assertEquals(7, sent) // at 0, 5, 10, 15, 20, 25 and 30 s
    }

    @Test
    fun stoppingSendsPausedOnce() {
        val pacer = ChatStatePacer()
        pacer.onActivity(ChatStateActivity.TYPING, 0L)
        assertEquals(ChatStateActivity.IDLE, pacer.onActivity(ChatStateActivity.IDLE, 2_500L))
        assertNull(pacer.onActivity(ChatStateActivity.IDLE, 3_000L))
    }

    @Test
    fun nothingIsSentWhenNothingWasShown() {
        assertNull(ChatStatePacer().onActivity(ChatStateActivity.IDLE, 0L))
    }

    @Test
    fun startingToRecordSwitchesStateRightAway() {
        val pacer = ChatStatePacer()
        pacer.onActivity(ChatStateActivity.TYPING, 0L)
        assertEquals(ChatStateActivity.RECORDING, pacer.onActivity(ChatStateActivity.RECORDING, 1_000L))
        assertNull(pacer.onActivity(ChatStateActivity.RECORDING, 5_000L))
        assertEquals(ChatStateActivity.RECORDING, pacer.onActivity(ChatStateActivity.RECORDING, 6_000L))
    }

    @Test
    fun ghostModeForgetsWithoutSending() {
        val pacer = ChatStatePacer()
        pacer.onActivity(ChatStateActivity.TYPING, 0L)
        pacer.reset()
        assertEquals(ChatStateActivity.IDLE, pacer.lastSent)
        assertNull(pacer.onActivity(ChatStateActivity.IDLE, 1_000L))
    }

    @Test
    fun timingsMatchThePlan() {
        assertEquals(5_000L, CHAT_STATE_RESEND_MS)
        assertEquals(2_500L, CHAT_STATE_TYPING_IDLE_MS)
    }
}
