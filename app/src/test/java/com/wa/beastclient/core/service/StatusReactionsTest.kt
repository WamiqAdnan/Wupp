package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** Story reactions must be what WhatsApp sends, or the author never sees them. */
class StatusReactionsTest {
    @Test
    fun likeIsWhatsAppsGreenHeart() {
        assertEquals("💚", StatusReactions.LIKE)
    }

    @Test
    fun quickReactionsAreWhatsAppsEightInOrder() {
        assertEquals(listOf("😍", "😂", "😮", "😥", "🙏", "👏", "🎉", "💯"), StatusReactions.QUICK)
    }
}
