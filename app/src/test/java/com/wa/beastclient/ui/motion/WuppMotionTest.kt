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
}
