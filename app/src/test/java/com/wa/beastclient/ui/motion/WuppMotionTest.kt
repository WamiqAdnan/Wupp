package com.wa.beastclient.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppMotionTest {

    @Test
    fun newScreenComesFromTheTrailingEdge() {
        // Left-to-right: from the right. Arabic: from the left.
        assertEquals(1080, WuppMotion.pushEnterOffset(1080, isRtl = false))
        assertEquals(-1080, WuppMotion.pushEnterOffset(1080, isRtl = true))
    }

    @Test
    fun oldScreenShiftsBackAQuarterTheOtherWay() {
        assertEquals(-270, WuppMotion.pushExitOffset(1080, isRtl = false))
        assertEquals(270, WuppMotion.pushExitOffset(1080, isRtl = true))
    }

    @Test
    fun backGestureNeverRunsAheadOfTheFinger() {
        // #573: with the screen easing, a third of the way in the chat was most of the way gone.
        assertTrue(WuppMotion.ScreenEasing.transform(0.33f) > 0.6f)
        var t = 0f
        while (t <= 1f) {
            assertEquals(t, WuppMotion.GestureEasing.transform(t), 0.0001f)
            t += 0.05f
        }
    }

    @Test
    fun screenChangeIsShortAndDoesNotOvershoot() {
        assertTrue(WuppMotion.SCREEN_MS in 200..350)
        // The easing never goes past the end value (no bounce).
        var t = 0f
        while (t <= 1f) {
            val v = WuppMotion.ScreenEasing.transform(t)
            assertTrue("eased value $v at $t", v in 0f..1.0001f)
            t += 0.05f
        }
    }

    @Test
    fun durationsGrowStepByStep() {
        val steps = listOf(
            WuppMotion.INSTANT_MS,
            WuppMotion.SHORT_MS,
            WuppMotion.MEDIUM_SHORT_MS,
            WuppMotion.MEDIUM_MS,
            WuppMotion.LONG_MS,
            WuppMotion.SCREEN_MS
        )
        assertEquals(steps.sorted().distinct(), steps)
    }

    @Test
    fun exitsAreFasterThanEnters() {
        assertEquals(150, WuppMotion.exitMs(WuppMotion.MEDIUM_MS))
        assertTrue(WuppMotion.exitMs(WuppMotion.LONG_MS) < WuppMotion.LONG_MS)
        assertEquals(210, WuppMotion.SCREEN_POP_MS)
        assertEquals(WuppMotion.exitMs(WuppMotion.SCREEN_MS), WuppMotion.SCREEN_POP_MS)
        assertTrue(WuppMotion.SCREEN_POP_MS < WuppMotion.SCREEN_MS)
    }

    @Test
    fun reducedMotionFadesTake150Ms() {
        // Part C2, rule 6: with "Remove animations" on, slides become 150 ms fades.
        assertEquals(150, WuppMotion.REDUCED_FADE_MS)
    }

    @Test
    fun arrivingCurveIsAheadOfLeavingCurve() {
        // Arriving things cover most of the way early; leaving things start slowly.
        assertTrue(WuppMotion.EmphasizedDecelerate.transform(0.3f) > 0.7f)
        assertTrue(WuppMotion.EmphasizedAccelerate.transform(0.3f) < 0.15f)
    }

    @Test
    fun springsUseTheirTokens() {
        val gesture = WuppMotion.springGesture<Float>()
        assertEquals(WuppMotion.GESTURE_DAMPING, gesture.dampingRatio, 0f)
        assertEquals(WuppMotion.GESTURE_STIFFNESS, gesture.stiffness, 0f)
        assertEquals(1f, WuppMotion.springLayout<Float>().dampingRatio, 0f)
        assertTrue("a pop bounces a little", WuppMotion.springPop<Float>().dampingRatio < 1f)
    }

    @Test
    fun underneathListDimsOnlyWhenCoveredAndClearsInReducedMotion() {
        assertEquals(
            0f,
            WuppMotion.underneathDimAlpha(androidx.compose.animation.EnterExitState.Visible, reducedMotion = false),
            0f
        )
        assertEquals(
            WuppMotion.BACKGROUND_DIM_ALPHA,
            WuppMotion.underneathDimAlpha(androidx.compose.animation.EnterExitState.PostExit, reducedMotion = false),
            0f
        )
        assertEquals(
            WuppMotion.BACKGROUND_DIM_ALPHA,
            WuppMotion.underneathDimAlpha(androidx.compose.animation.EnterExitState.PreEnter, reducedMotion = false),
            0f
        )
        assertTrue(WuppMotion.BACKGROUND_DIM_ALPHA in 0.08f..0.25f)
        assertEquals(
            0f,
            WuppMotion.underneathDimAlpha(androidx.compose.animation.EnterExitState.PostExit, reducedMotion = true),
            0f
        )
    }

    @Test
    fun leadingEdgeDividerShowsOnlyWhileSliding() {
        assertEquals(WuppMotion.EDGE_DIVIDER_ALPHA, WuppMotion.edgeDividerAlpha(isTransitioning = true, reducedMotion = false), 0f)
        assertEquals(0f, WuppMotion.edgeDividerAlpha(isTransitioning = false, reducedMotion = false), 0f)
        assertEquals(0f, WuppMotion.edgeDividerAlpha(isTransitioning = true, reducedMotion = true), 0f)
    }

    @Test
    fun predictiveBackScalesToNinetyPercentAndRoundsCorners() {
        assertEquals(1f, WuppMotion.predictiveBackScale(0f, reducedMotion = false), 0.0001f)
        assertEquals(0.95f, WuppMotion.predictiveBackScale(0.5f, reducedMotion = false), 0.0001f)
        assertEquals(WuppMotion.PREDICTIVE_BACK_MIN_SCALE, WuppMotion.predictiveBackScale(1f, reducedMotion = false), 0.0001f)
        assertEquals(1f, WuppMotion.predictiveBackScale(0.8f, reducedMotion = true), 0.0001f)

        assertEquals(0f, WuppMotion.predictiveBackCornerFraction(0f, reducedMotion = false), 0.0001f)
        assertEquals(0.5f, WuppMotion.predictiveBackCornerFraction(WuppMotion.PREDICTIVE_BACK_CORNER_RAMP_END / 2f, reducedMotion = false), 0.0001f)
        assertEquals(1f, WuppMotion.predictiveBackCornerFraction(WuppMotion.PREDICTIVE_BACK_CORNER_RAMP_END, reducedMotion = false), 0.0001f)
        assertEquals(1f, WuppMotion.predictiveBackCornerFraction(1f, reducedMotion = false), 0.0001f)
        assertEquals(0f, WuppMotion.predictiveBackCornerFraction(1f, reducedMotion = true), 0.0001f)
    }

    @Test
    fun predictiveBackCommitRespectsThresholdAndFlingVelocity() {
        assertTrue(!WuppMotion.shouldCommitPredictiveBack(progress = 0.2f, velocityFractionPerSec = 0f))
        assertTrue(WuppMotion.shouldCommitPredictiveBack(progress = 0.4f, velocityFractionPerSec = 0f))
        // Quick forward fling commits even before 1/3 distance.
        assertTrue(WuppMotion.shouldCommitPredictiveBack(progress = 0.15f, velocityFractionPerSec = WuppMotion.PREDICTIVE_BACK_COMMIT_VELOCITY_FRACTION))
        // Quick backward fling cancels even slightly past 1/3 distance.
        assertTrue(!WuppMotion.shouldCommitPredictiveBack(progress = 0.45f, velocityFractionPerSec = -WuppMotion.PREDICTIVE_BACK_COMMIT_VELOCITY_FRACTION))
    }

    @Test
    fun bottomTabSwitchShiftsEightDpAndGrowsIndicatorPill() {
        assertEquals(8f, WuppMotion.TAB_SWITCH_SHIFT.value, 0.0001f)
        assertEquals(24f, WuppMotion.tabSwitchOffsetPx(progress = 0f, shiftPx = 24f, reducedMotion = false), 0.0001f)
        assertEquals(12f, WuppMotion.tabSwitchOffsetPx(progress = 0.5f, shiftPx = 24f, reducedMotion = false), 0.0001f)
        assertEquals(0f, WuppMotion.tabSwitchOffsetPx(progress = 1f, shiftPx = 24f, reducedMotion = false), 0.0001f)
        assertEquals(0f, WuppMotion.tabSwitchOffsetPx(progress = 0f, shiftPx = 24f, reducedMotion = true), 0.0001f)

        assertEquals(WuppMotion.TAB_INDICATOR_COLLAPSED_SCALE, WuppMotion.tabIndicatorScaleX(0f, reducedMotion = false), 0.0001f)
        assertEquals(1f, WuppMotion.tabIndicatorScaleX(1f, reducedMotion = false), 0.0001f)
        assertEquals(1f, WuppMotion.tabIndicatorScaleX(0f, reducedMotion = true), 0.0001f)
    }

    @Test
    fun destinationReadyGateWaitsWhenFastAndCapsWhenSlow() = kotlinx.coroutines.runBlocking {
        var preparedCount = 0
        val alreadyReady = WuppMotion.awaitDestinationReady(
            isAlreadyReady = { true },
            prepare = { preparedCount++ }
        )
        assertTrue(alreadyReady)
        assertEquals(0, preparedCount)

        var loaded = false
        val fastReady = WuppMotion.awaitDestinationReady(
            isAlreadyReady = { loaded },
            prepare = {
                kotlinx.coroutines.delay(5)
                loaded = true
            },
            maxWaitMs = 120L
        )
        assertTrue(fastReady)
        assertTrue(loaded)

        val slowTimedOut = WuppMotion.awaitDestinationReady(
            isAlreadyReady = { false },
            prepare = { kotlinx.coroutines.delay(500) },
            maxWaitMs = 20L
        )
        assertTrue(!slowTimedOut)
    }

    /** Decoding a video's preview can't be stopped halfway; the tap must not wait for it anyway. */
    @Test
    fun destinationReadyCapHoldsForWorkThatCannotBeStopped() = kotlinx.coroutines.runBlocking {
        val release = java.util.concurrent.CountDownLatch(1)
        val ready = WuppMotion.awaitDestinationReady(
            isAlreadyReady = { false },
            prepare = {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    release.await(20, java.util.concurrent.TimeUnit.SECONDS)
                }
            },
            maxWaitMs = 20L
        )
        // Still blocked here, so the wait can only have ended because of the cap.
        assertEquals(1L, release.count)
        assertTrue(!ready)
        release.countDown()
    }
}
