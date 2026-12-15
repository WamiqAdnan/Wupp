package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Older history from the phone: one ask per chat per 30 s, automatic only after you scroll (Part A5). */
class OlderHistoryPolicyTest {

    @Test
    fun firstAskGoesOut() {
        assertFalse(olderMessagesOnCooldown(nowMs = 100_000L, lastForChatMs = null, lastAnyMs = 0L))
    }

    @Test
    fun sameChatWaitsThirtySeconds() {
        assertTrue(olderMessagesOnCooldown(129_999L, lastForChatMs = 100_000L, lastAnyMs = 100_000L))
        assertFalse(olderMessagesOnCooldown(130_000L, lastForChatMs = 100_000L, lastAnyMs = 100_000L))
    }

    @Test
    fun anotherChatWaitsFiveSeconds() {
        assertTrue(olderMessagesOnCooldown(104_000L, lastForChatMs = null, lastAnyMs = 100_000L))
        assertFalse(olderMessagesOnCooldown(105_000L, lastForChatMs = null, lastAnyMs = 100_000L))
    }

    @Test
    fun onlyAsksByItselfAfterYouScroll() {
        assertFalse(shouldAutoLoadOlder(userScrolled = false, loading = false, exhausted = false))
        assertTrue(shouldAutoLoadOlder(userScrolled = true, loading = false, exhausted = false))
        assertFalse(shouldAutoLoadOlder(userScrolled = true, loading = true, exhausted = false))
    }

    @Test
    fun stopsAskingWhenThePhoneHadNothingOlder() {
        val chat = "123@s.whatsapp.net"
        OlderHistoryExhausted.mark(chat)
        assertFalse(shouldAutoLoadOlder(true, false, OlderHistoryExhausted.contains(chat)))
        OlderHistoryExhausted.clear(chat)
        assertTrue(shouldAutoLoadOlder(true, false, OlderHistoryExhausted.contains(chat)))
    }

    @Test
    fun timingsMatchThePlan() {
        assertEquals(30_000L, OLDER_MESSAGES_CHAT_COOLDOWN_MS)
        assertEquals(5_000L, OLDER_MESSAGES_GLOBAL_COOLDOWN_MS)
    }
}
