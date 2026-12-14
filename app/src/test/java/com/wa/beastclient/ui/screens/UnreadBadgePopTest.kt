package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The unread badge pops in on the first unread message and bumps when the count grows (Part C3 H2). */
class UnreadBadgePopTest {

    @Test
    fun aNewBadgeGrowsInFromSmall() {
        assertEquals(0.4f, unreadBadgePopStartScale(0), 0.0001f)
        assertEquals(0.4f, unreadBadgePopStartScale(-1), 0.0001f)
    }

    @Test
    fun aBadgeThatIsAlreadyThereOnlyBumps() {
        val bump = unreadBadgePopStartScale(3)
        assertTrue(bump > unreadBadgePopStartScale(0))
        assertTrue(bump < 1f)
    }
}
