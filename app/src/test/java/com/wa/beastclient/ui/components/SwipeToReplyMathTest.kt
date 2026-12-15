package com.wa.beastclient.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeToReplyMathTest {

    @Test
    fun rowFollowsFingerOneToOneBeforeThresholdThenResists() {
        // 1:1 up to threshold (100px)
        assertEquals(60f, swipeReplyNextOffset(0f, 60f, thresholdPx = 100f, maxPx = 150f), 0.001f)
        // Crossing threshold: 40px at 1:1 to hit 100, then 60px at 0.35 -> 121
        assertEquals(121f, swipeReplyNextOffset(60f, 100f, thresholdPx = 100f, maxPx = 150f), 0.001f)
    }

    @Test
    fun rowNeverGoesBackwardsOrPastTheLimit() {
        assertEquals(0f, swipeReplyNextOffset(10f, -100f, thresholdPx = 100f, maxPx = 150f), 0.001f)
        assertEquals(150f, swipeReplyNextOffset(145f, 100f, thresholdPx = 100f, maxPx = 150f), 0.001f)
    }

    @Test
    fun fastForwardFlickCommitsEvenSlightlyBeforeThreshold() {
        assertTrue(shouldCommitSwipeReply(offsetPx = 100f, thresholdPx = 100f, forwardVelocityPx = 0f, flingVelocityPx = 800f))
        assertTrue(shouldCommitSwipeReply(offsetPx = 50f, thresholdPx = 100f, forwardVelocityPx = 900f, flingVelocityPx = 800f))
        assertFalse(shouldCommitSwipeReply(offsetPx = 50f, thresholdPx = 100f, forwardVelocityPx = 200f, flingVelocityPx = 800f))
        assertFalse(shouldCommitSwipeReply(offsetPx = 10f, thresholdPx = 100f, forwardVelocityPx = 1200f, flingVelocityPx = 800f))
    }
}
