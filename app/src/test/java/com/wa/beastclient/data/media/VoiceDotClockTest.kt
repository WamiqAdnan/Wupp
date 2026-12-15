package com.wa.beastclient.data.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The voice note dot: it should glide at the screen's refresh rate, keep in step with the player,
 * never wobble backwards, and jump only on a real seek. Also the slower time-text ticker.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceDotClockTest {

    // VoiceNotePlaybackManager builds a Dispatchers.Main scope when it loads.
    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    private fun next(previous: Double, frameMs: Double, player: Long, speed: Float = 1f, duration: Long = 10_000L) =
        VoiceNotePlaybackManager.nextDotPositionMs(previous, frameMs, speed, player, duration)

    @Test
    fun firstFrame_startsExactlyWhereThePlayerIs() {
        assertEquals(1_234.0, next(-1.0, 0.0, 1_234L), 0.001)
    }

    @Test
    fun movesByTheFrameTime_whenThePlayerAgrees() {
        assertEquals(1_016.67, next(1_000.0, 16.67, 1_017L), 0.2)
        assertEquals(1_008.33, next(1_000.0, 8.33, 1_008L), 0.2)
    }

    @Test
    fun movesFasterAtHigherSpeed() {
        assertEquals(1_033.33, next(1_000.0, 16.67, 1_033L, speed = 2f), 0.2)
        assertEquals(1_025.0, next(1_000.0, 16.67, 1_025L, speed = 1.5f), 0.2)
    }

    @Test
    fun smallBackwardWobble_neverMovesTheDotBack() {
        val shown = next(1_000.0, 16.67, 985L)
        assertTrue("dot went back to $shown", shown >= 1_000.0)
    }

    @Test
    fun aSeekOrStall_jumpsStraightToThePlayer() {
        assertEquals(6_000.0, next(1_000.0, 16.67, 6_000L), 0.001)
        assertEquals(200.0, next(5_000.0, 16.67, 200L), 0.001)
    }

    @Test
    fun aLongFrame_doesNotRunAheadOfThePlayer() {
        // The app was in the background for two seconds while the note kept playing.
        assertEquals(3_000.0, next(1_000.0, 2_000.0, 3_000L), 0.001)
        // A long frame while the player stood still doesn't push the dot past 100 ms.
        assertTrue(next(1_000.0, 2_000.0, 1_000L) <= 1_100.0)
    }

    @Test
    fun neverPassesTheEndOrGoesBelowZero() {
        assertEquals(10_000.0, next(9_995.0, 16.67, 10_000L), 0.001)
        assertEquals(10_000.0, next(-1.0, 0.0, 12_000L), 0.001)
        assertEquals(0.0, next(-1.0, 0.0, -50L), 0.001)
    }

    /**
     * The player's position moves in uneven 10 ms steps while the screen draws every 16.7 ms, so
     * drawing it as is makes the dot move 10 ms one frame and 20 ms the next: the stutter. The dot
     * clock should move almost the same amount every frame and stay close to the player.
     */
    @Test
    fun glidesEvenlyBetweenUnevenPlayerSteps() {
        val frameMs = 1_000.0 / 60.0
        var shown = -1.0
        var previousShown = -1.0
        var minStep = Double.MAX_VALUE
        var maxStep = 0.0
        var maxGap = 0.0
        for (frame in 0..300) {
            val trueMs = 500.0 + frame * frameMs
            val playerMs = ((trueMs / 10.0).toLong() * 10L) // reported in 10 ms steps
            shown = next(shown, if (frame == 0) 0.0 else frameMs, playerMs)
            if (frame > 30) {
                val step = shown - previousShown
                minStep = minOf(minStep, step)
                maxStep = maxOf(maxStep, step)
                maxGap = maxOf(maxGap, kotlin.math.abs(shown - trueMs))
            }
            previousShown = shown
        }
        assertTrue("uneven steps: $minStep..$maxStep ms", maxStep - minStep < 3.0)
        assertTrue("fell behind by $maxGap ms", maxGap < 15.0)
    }

    @Test
    fun timeTicker_wakesJustAfterEachWholeSecond_andAtLeast4TimesASecond() {
        assertEquals(250L, VoiceNotePlaybackManager.nextTickDelayMs(0L, 1f))
        assertEquals(115L, VoiceNotePlaybackManager.nextTickDelayMs(900L, 1f))
        assertEquals(50L, VoiceNotePlaybackManager.nextTickDelayMs(995L, 1f))
        // At 2× a second of the note passes in half the time.
        assertEquals(115L, VoiceNotePlaybackManager.nextTickDelayMs(1_800L, 2f))
        for (pos in 0L..3_000L step 37L) {
            for (speed in VoiceNotePlaybackManager.PLAYBACK_SPEEDS) {
                val delay = VoiceNotePlaybackManager.nextTickDelayMs(pos, speed)
                assertTrue(delay in 50L..250L)
            }
        }
    }
}
