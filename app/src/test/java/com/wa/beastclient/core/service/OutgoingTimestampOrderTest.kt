package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** #674: a reply never sorts above the message it answers. */
class OutgoingTimestampOrderTest {

    private val now = 1_800_000_000_000L

    @Test
    fun usesPhoneClockWhenChatIsOlder() {
        assertEquals(now, orderedOutgoingTimestamp(now, now - 5_000L))
        assertEquals(now, orderedOutgoingTimestamp(now, null))
    }

    @Test
    fun goesJustAfterNewestWhenPhoneClockIsBehind() {
        assertEquals(now + 20_001L, orderedOutgoingTimestamp(now, now + 20_000L))
        assertEquals(now + 1L, orderedOutgoingTimestamp(now, now))
    }

    @Test
    fun ignoresFarFutureTimestamps() {
        val farAhead = now + MAX_OUTGOING_CLOCK_CATCH_UP_MS + 1L
        assertEquals(now, orderedOutgoingTimestamp(now, farAhead))
    }
}
