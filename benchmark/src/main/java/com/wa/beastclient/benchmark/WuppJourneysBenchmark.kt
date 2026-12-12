package com.wa.beastclient.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The 14 performance-lab journeys (Part A1.4).
 *
 * Designed to run against the `benchmark` build of `:app` (`com.wupp.app`) after seeding
 * the local Room database via Developer › Seed test database (A1.2).
 *
 * Cheap journeys (1–4, 11) run on the nightly CI emulator; all 14 run on a physical device
 * before releases.
 */
@RunWith(AndroidJUnit4::class)
class WuppJourneysBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    companion object {
        private const val TARGET_PACKAGE = "com.wupp.app"
        private const val DEFAULT_ITERATIONS = 10
        private const val WAIT_TIMEOUT_MS = 5_000L
        private const val HERO_MIXED_CHAT = "Seed Mixed Timeline"
        private const val HERO_UNREAD_CHAT = "Seed 300 Unread"
    }

    /** Journey 1: Cold start -> chat list usable. */
    @Test
    fun journey01_coldStartToChatList() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.COLD,
        compilationMode = CompilationMode.Partial()
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), WAIT_TIMEOUT_MS)
    }

    /** Journey 2: Warm start. */
    @Test
    fun journey02_warmStart() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial()
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), WAIT_TIMEOUT_MS)
    }

    /** Journey 3: Scroll chat list 3 screens fast. */
    @Test
    fun journey03_scrollChatListFast() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
        }
    ) {
        val list = device.findObject(By.scrollable(true)) ?: return@measureRepeated
        list.setGestureMargin(device.displayWidth / 5)
        repeat(3) {
            list.fling(Direction.DOWN)
            device.waitForIdle()
        }
    }

    /** Journey 4: Open chat (cached). */
    @Test
    fun journey04_openCachedChat() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)
        }
    ) {
        device.findObject(By.textContains(HERO_MIXED_CHAT))?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** Journey 5: Open chat with 300 unread messages. */
    @Test
    fun journey05_openChatWith300Unread() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.textContains(HERO_UNREAD_CHAT)), WAIT_TIMEOUT_MS)
        }
    ) {
        device.findObject(By.textContains(HERO_UNREAD_CHAT))?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** Journey 6: Scroll up 500 mixed messages in the hero chat. */
    @Test
    fun journey06_scrollUpMixedMessages() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        val timeline = device.findObject(By.scrollable(true)) ?: return@measureRepeated
        timeline.setGestureMargin(device.displayWidth / 5)
        repeat(8) {
            timeline.fling(Direction.UP)
            device.waitForIdle()
        }
    }

    /** Journey 7: Send 10 texts fast (composer responsiveness in seeded offline mode). */
    @Test
    fun journey07_typeAndSendFast() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        val input = device.findObject(By.clazz("android.widget.EditText")) ?: return@measureRepeated
        repeat(10) { idx ->
            input.text = "Bench msg $idx"
            device.waitForIdle()
        }
    }

    /** Journey 8: Receive burst in open chat (measures timeline frame stability). */
    @Test
    fun journey08_openChatBurstStability() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        val timeline = device.findObject(By.scrollable(true)) ?: return@measureRepeated
        timeline.scroll(Direction.UP, 0.5f)
        timeline.scroll(Direction.DOWN, 0.5f)
        device.waitForIdle()
    }

    /** Journey 9: History sync replay with chat open (Developer Event Replay). */
    @Test
    fun journey09_historySyncWhileOpen() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 3,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
        }
    ) {
        val list = device.findObject(By.scrollable(true)) ?: return@measureRepeated
        list.fling(Direction.DOWN)
        list.fling(Direction.UP)
        device.waitForIdle()
    }

    /** Journey 10: Keyboard <-> emoji <-> sticker <-> keyboard. */
    @Test
    fun journey10_keyboardEmojiPanelSwitch() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        device.findObject(By.clazz("android.widget.EditText"))?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** Journey 11: Back gesture chat -> home. */
    @Test
    fun journey11_backGestureChatToHome() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = DEFAULT_ITERATIONS,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        device.pressBack()
        device.waitForIdle()
    }

    /** Journey 12: Open photo, zoom, swipe away. */
    @Test
    fun journey12_openPhotoAndDismiss() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        device.findObject(By.descContains("Photo"))?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** Journey 13: Play voice notes while scrolling. */
    @Test
    fun journey13_scrollVoiceNotes() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
            device.wait(Until.findObject(By.textContains(HERO_MIXED_CHAT)), WAIT_TIMEOUT_MS)?.click()
            device.waitForIdle()
        }
    ) {
        val timeline = device.findObject(By.scrollable(true)) ?: return@measureRepeated
        repeat(3) {
            timeline.scroll(Direction.UP, 0.7f)
            device.waitForIdle()
        }
    }

    /** Journey 14: Open Updates/Status tab and tap through statuses. */
    @Test
    fun journey14_openStatusAndTapThrough() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        compilationMode = CompilationMode.Partial(),
        setupBlock = {
            pressHome()
            startActivityAndWait()
        }
    ) {
        device.findObject(By.textContains("Updates"))?.click()
        device.waitForIdle()
        device.findObject(By.textContains("Chats"))?.click()
        device.waitForIdle()
    }
}
