package com.wa.beastclient.ui.components

import com.wa.beastclient.ui.voiceLevelFromAmplitude
import com.wa.beastclient.ui.voiceLevelFromBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hold the mic to record, slide to cancel, slide up to lock (Part D4.6, K6-K8). */
class VoiceHoldGestureTest {

    private val cancelPx = 300f
    private val lockPx = 200f

    @Test
    fun slidingTowardTheStartEdgeFollowsTheLayoutDirection() {
        // Left-to-right: the start edge is on the left, so a negative x is toward it.
        assertEquals(120f, voiceHoldStartwardPx(-120f, isRtl = false))
        assertEquals(0f, voiceHoldStartwardPx(120f, isRtl = false))
        // Right-to-left (Arabic): the start edge is on the right.
        assertEquals(120f, voiceHoldStartwardPx(120f, isRtl = true))
        assertEquals(0f, voiceHoldStartwardPx(-120f, isRtl = true))
    }

    @Test
    fun onlyUpwardMovementCountsTowardTheLock() {
        assertEquals(90f, voiceHoldUpwardPx(-90f))
        assertEquals(0f, voiceHoldUpwardPx(90f))
    }

    @Test
    fun smallMovesDoNothing() {
        assertEquals(VoiceHoldDrag.NONE, resolveVoiceHoldDrag(-100f, -50f, false, cancelPx, lockPx))
        assertEquals(VoiceHoldDrag.NONE, resolveVoiceHoldDrag(0f, 0f, false, cancelPx, lockPx))
        // Sliding the wrong way (toward the end edge, or down) never cancels or locks.
        assertEquals(VoiceHoldDrag.NONE, resolveVoiceHoldDrag(900f, 900f, false, cancelPx, lockPx))
    }

    @Test
    fun slidingFarEnoughTowardTheStartCancels() {
        assertEquals(VoiceHoldDrag.CANCEL, resolveVoiceHoldDrag(-300f, 0f, false, cancelPx, lockPx))
        assertEquals(VoiceHoldDrag.CANCEL, resolveVoiceHoldDrag(300f, 0f, true, cancelPx, lockPx))
        // The same slide in the other layout direction is away from the start: nothing happens.
        assertEquals(VoiceHoldDrag.NONE, resolveVoiceHoldDrag(300f, 0f, false, cancelPx, lockPx))
    }

    @Test
    fun slidingUpFarEnoughLocks() {
        assertEquals(VoiceHoldDrag.LOCK, resolveVoiceHoldDrag(0f, -200f, false, cancelPx, lockPx))
        assertEquals(VoiceHoldDrag.LOCK, resolveVoiceHoldDrag(-40f, -250f, false, cancelPx, lockPx))
    }

    @Test
    fun aDiagonalSlideGoesToWhicheverDirectionIsBigger() {
        // Mostly up and past the lock line: lock, even though it's past the cancel line too.
        assertEquals(VoiceHoldDrag.LOCK, resolveVoiceHoldDrag(-310f, -350f, false, cancelPx, lockPx))
        // Mostly sideways and past the cancel line: cancel.
        assertEquals(VoiceHoldDrag.CANCEL, resolveVoiceHoldDrag(-400f, -210f, false, cancelPx, lockPx))
    }

    @Test
    fun cancelDistanceIsAThirdOfTheScreenWithinLimits() {
        val density = 3f
        // A 360 dp phone (1080 px): a third is 126 dp, inside the 100-180 dp range.
        assertEquals(1080f * 0.35f, voiceHoldCancelDistancePx(1080f, density), 0.01f)
        // A tiny screen still needs at least 100 dp.
        assertEquals(300f, voiceHoldCancelDistancePx(600f, density), 0.01f)
        // A tablet doesn't make you slide forever: at most 180 dp.
        assertEquals(540f, voiceHoldCancelDistancePx(3000f, density), 0.01f)
    }

    @Test
    fun aVeryShortHoldIsNotSent() {
        assertFalse(shouldSendHeldVoice(0L))
        assertFalse(shouldSendHeldVoice(VOICE_HOLD_MIN_SEND_MS - 1))
        assertTrue(shouldSendHeldVoice(VOICE_HOLD_MIN_SEND_MS))
        assertTrue(shouldSendHeldVoice(12_000L))
    }

    @Test
    fun theHandsFreeCardWaitsUntilTheRecordingHasStopped() {
        val state = VoiceHoldState()
        state.begin(nowMs = 1_000L)
        assertTrue(state.holding)
        assertFalse(state.settling)

        // Let go or cancelled: the hold is over but the recording is still stopping.
        state.finish(keepsRecording = false)
        assertFalse(state.holding)
        assertTrue(state.settling)

        // Locked: the hands-free card should come in right away.
        state.begin(nowMs = 2_000L)
        assertFalse(state.settling)
        state.finish(keepsRecording = true)
        assertFalse(state.holding)
        assertFalse(state.settling)
    }

    @Test
    fun finishingAHoldResetsTheFingerPosition() {
        val state = VoiceHoldState()
        state.begin(nowMs = 0L)
        state.dx = -120f
        state.dy = -40f
        state.finish(keepsRecording = false)
        assertEquals(0f, state.dx)
        assertEquals(0f, state.dy)
    }

    @Test
    fun micLevelsAreScaledToZeroToOne() {
        assertEquals(0f, voiceLevelFromBar(0))
        assertEquals(1f, voiceLevelFromBar(100), 0.0001f)
        assertEquals(1f, voiceLevelFromBar(250), 0.0001f)
        // Quiet speech still shows: a level of 25 fills half the bar.
        assertEquals(0.5f, voiceLevelFromBar(25), 0.0001f)

        assertEquals(0f, voiceLevelFromAmplitude(0))
        assertEquals(0f, voiceLevelFromAmplitude(-5))
        assertEquals(1f, voiceLevelFromAmplitude(32767), 0.0001f)
        assertEquals(1f, voiceLevelFromAmplitude(99_999), 0.0001f)
    }
}
