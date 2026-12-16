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
        VoiceNotePlaybackManager.nextDotPositionMs(previous, frameMs, speed, player.toDouble(), duration)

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

    /**
     * Some phones update the player's position only every half second or second. The dot used to
     * run ahead, wait, and run again: the step-by-step look. With the estimate in between reports
     * it should move the same amount on every frame.
     */
    @Test
    fun glidesEvenly_whenThePlayerReportsOnlyEveryHalfSecondOrSecond() {
        for (reportEveryMs in listOf(10L, 100L, 250L, 500L, 1_000L)) {
            for (speed in VoiceNotePlaybackManager.PLAYBACK_SPEEDS) {
                val estimate = VoiceNotePlaybackManager.PlayerPositionEstimate()
                val frameMs = 1_000.0 / 60.0
                var shown = -1.0
                var previousShown = -1.0
                var minStep = Double.MAX_VALUE
                var maxStep = 0.0
                var maxGap = 0.0
                for (frame in 0..600) {
                    val nowMs = frame * frameMs
                    val trueMs = 500.0 + nowMs * speed
                    val raw = (trueMs / reportEveryMs).toLong() * reportEveryMs
                    val playerMs = estimate.estimateMs(raw, nowMs, speed)
                    shown = VoiceNotePlaybackManager.nextDotPositionMs(
                        shown, if (frame == 0) 0.0 else frameMs, speed, playerMs, 60_000L
                    )
                    if (frame > 90) {
                        val step = shown - previousShown
                        minStep = minOf(minStep, step)
                        maxStep = maxOf(maxStep, step)
                        maxGap = maxOf(maxGap, kotlin.math.abs(shown - trueMs))
                    }
                    previousShown = shown
                }
                val ideal = frameMs * speed
                assertTrue("every $reportEveryMs ms at $speed×: steps $minStep..$maxStep", minStep > ideal * 0.8 && maxStep < ideal * 1.2)
                assertTrue("every $reportEveryMs ms at $speed×: $maxGap ms off", maxGap < 40.0)
            }
        }
    }

    @Test
    fun estimate_runsOnBetweenReports_andStopsAfterAWhile() {
        val estimate = VoiceNotePlaybackManager.PlayerPositionEstimate()
        assertEquals(1_000.0, estimate.estimateMs(1_000L, 0.0, 1f), 0.001)
        assertEquals(1_300.0, estimate.estimateMs(1_000L, 300.0, 1f), 0.001)
        // A fresh report wins at once.
        assertEquals(1_310.0, estimate.estimateMs(1_310L, 310.0, 1f), 0.001)
        // No report for a long time (a stall): it stops 1.5 s past the last one.
        assertEquals(2_810.0, estimate.estimateMs(1_310L, 9_000.0, 1f), 0.001)
        // At 2× the note moves twice as fast.
        val fast = VoiceNotePlaybackManager.PlayerPositionEstimate()
        fast.estimateMs(0L, 0.0, 2f)
        assertEquals(200.0, fast.estimateMs(0L, 100.0, 2f), 0.001)
    }

    /**
     * Drives [VoiceNotePlaybackManager.VoiceDotClock] the way the bubble does: one call per screen
     * frame. [rawAt] gives the player's position for a frame time, or null while it isn't moving.
     * Returns what the clock drew on every frame.
     */
    private fun runClock(
        frames: Int,
        speedAt: (Int) -> Float = { 1f },
        durationMs: Long = 60_000L,
        rawAt: (frame: Int, nowMs: Double) -> Long?
    ): List<Double> {
        val clock = VoiceNotePlaybackManager.VoiceDotClock()
        val frameMs = 1_000.0 / 60.0
        return (0 until frames).map { frame ->
            val nowMs = frame * frameMs
            clock.onFrame((nowMs * 1_000_000.0).toLong(), rawAt(frame, nowMs), speedAt(frame), durationMs)
        }
    }

    /**
     * The bug users still saw after #763. A note tapped from the start says "playing" while the
     * player is still getting ready, so the first frames have no position. The old loop quit on the
     * first one and the dot only moved with the time text. The clock has to keep going and glide
     * from the moment the player moves.
     */
    @Test
    fun aFreshNote_keepsGlidingOnceThePlayerStarts() {
        for (reportEveryMs in listOf(10L, 250L, 1_000L)) {
            val startFrame = 6 // about 100 ms of getting ready
            val frameMs = 1_000.0 / 60.0
            val shown = runClock(frames = 300) { frame, nowMs ->
                if (frame < startFrame) null
                else ((nowMs - startFrame * frameMs) / reportEveryMs).toLong() * reportEveryMs
            }
            // Nothing to draw while getting ready: the bubble keeps the dot at the start.
            assertTrue(shown.take(startFrame).all { it < 0.0 })
            // Then it moves on every single frame, about one frame's worth each time.
            val steps = shown.drop(startFrame + 1).zipWithNext { a, b -> b - a }
            assertTrue(
                "every $reportEveryMs ms: steps ${steps.minOrNull()}..${steps.maxOrNull()}",
                steps.all { it > frameMs * 0.8 && it < frameMs * 1.2 }
            )
            val trueEnd = (299 - startFrame) * frameMs
            assertEquals("every $reportEveryMs ms", trueEnd, shown.last(), 40.0)
        }
    }

    /** A short hold mid-note (the player buffers after a rewind) keeps the dot still, then it carries on. */
    @Test
    fun aShortHold_keepsTheDotStill_andDoesNotJumpAheadAfter() {
        val frameMs = 1_000.0 / 60.0
        // Plays 1 s, stands still at 1 000 ms for half a second, then plays on from there.
        val shown = runClock(frames = 180) { frame, nowMs ->
            when {
                frame < 60 -> (nowMs / 10.0).toLong() * 10L
                frame < 90 -> null
                else -> 1_000L + ((nowMs - 90 * frameMs) / 10.0).toLong() * 10L
            }
        }
        val held = shown[59]
        assertTrue(shown.subList(60, 90).all { it == held })
        val steps = shown.drop(59).zipWithNext { a, b -> b - a }
        assertTrue("went back: ${steps.minOrNull()}", steps.all { it >= 0.0 })
        assertTrue("jumped ahead: ${steps.maxOrNull()}", steps.all { it < frameMs * 1.3 })
        assertEquals(1_000.0 + 89 * frameMs, shown.last(), 40.0)
    }

    /** Tapping 1× → 1.5× → 2× changes how fast the dot moves, without a jump. */
    @Test
    fun aSpeedChange_changesThePace_withoutAJump() {
        val frameMs = 1_000.0 / 60.0
        val speedAt = { frame: Int -> if (frame < 120) 1f else 2f }
        var trueMs = 0.0
        val truth = DoubleArray(240)
        for (frame in 0 until 240) {
            if (frame > 0) trueMs += frameMs * speedAt(frame)
            truth[frame] = trueMs
        }
        val shown = runClock(frames = 240, speedAt = speedAt) { frame, _ ->
            (truth[frame] / 10.0).toLong() * 10L
        }
        val steps = shown.drop(30).zipWithNext { a, b -> b - a }
        assertTrue("jumped: ${steps.maxOrNull()}", steps.all { it > 0.0 && it < frameMs * 2f * 1.2 })
        assertEquals(truth.last(), shown.last(), 40.0)
    }

    /** The dot stops on the last frame of the note, never past it. */
    @Test
    fun theDot_reachesTheEndExactly() {
        val shown = runClock(frames = 200, durationMs = 3_000L) { _, nowMs ->
            (nowMs / 10.0).toLong() * 10L + 2_000L
        }
        assertEquals(3_000.0, shown.last(), 0.001)
        assertTrue(shown.all { it <= 3_000.0 })
    }

    /** The player's exact length wins over the message's whole seconds, which can be up to 1 s off. */
    @Test
    fun noteLength_prefersThePlayersOwn() {
        assertEquals(6_540L, VoiceNotePlaybackManager.pickDurationMs(playerDurationMs = 6_540L, hintMs = 7_000L))
        assertEquals(6_540L, VoiceNotePlaybackManager.pickDurationMs(playerDurationMs = 6_540L, hintMs = 6_000L))
        // Not known yet (C.TIME_UNSET is a large negative number): use the message's.
        assertEquals(7_000L, VoiceNotePlaybackManager.pickDurationMs(playerDurationMs = Long.MIN_VALUE + 1, hintMs = 7_000L))
        assertEquals(0L, VoiceNotePlaybackManager.pickDurationMs(playerDurationMs = 0L, hintMs = -5L))
    }

    @Test
    fun aSlightlyLateReport_neverPullsTheDotBack() {
        val shown = next(2_000.0, 16.67, 1_550L)
        assertTrue("dot went back to $shown", shown >= 2_000.0)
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
