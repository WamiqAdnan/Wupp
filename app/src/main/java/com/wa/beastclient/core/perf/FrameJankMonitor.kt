package com.wa.beastclient.core.perf

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import com.wa.beastclient.core.logging.AppLogManager

/**
 * Counts slow frames on the user's own phone and writes a one-line summary to the session log
 * about once a minute while the app is drawing.
 *
 * "It lags on my phone" reports then come with numbers (how many frames missed their deadline,
 * and how slow the slowest ones were) instead of guesses. Nothing leaves the phone unless the
 * user shares their log.
 */
object FrameJankMonitor {

    private const val TAG = "FrameJank"
    private const val REPORT_EVERY_MS = 60_000L
    private const val MIN_FRAMES_TO_REPORT = 120

    private var thread: HandlerThread? = null

    /** Which screen is showing ("home", "chat", ...), so slow frames can be split by screen. */
    @Volatile
    var screen: String = "home"

    /** True while a screen is sliding in. Those frames are counted on their own ("chat-open"). */
    @Volatile
    var opening: Boolean = false

    /**
     * True while Smooth mode is on "auto" and still off. Then steady slow scrolling calls
     * [onSlowScrolling] once (see [SlowScrollJudge]).
     */
    @Volatile
    var watchForSlowScrolling: Boolean = false

    /** Called on the frame-metrics thread, at most once per app run. */
    @Volatile
    var onSlowScrolling: (() -> Unit)? = null

    private val slowJudge = SlowScrollJudge()

    fun attach(activity: Activity) {
        val handlerThread = thread ?: HandlerThread("wupp-frame-metrics").also {
            it.start()
            thread = it
        }
        val tally = JankTally()
        val byScreen = JankBook()
        var lastReport = SystemClock.elapsedRealtime()
        val listener = Window.OnFrameMetricsAvailableListener { window, metrics, _ ->
            val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            val deadline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                metrics.getMetric(FrameMetrics.DEADLINE)
            } else {
                @Suppress("DEPRECATION")
                val hz = window.windowManager.defaultDisplay.refreshRate.takeIf { it > 1f } ?: 60f
                (1_000_000_000L / hz).toLong()
            }
            tally.record(total, deadline)
            byScreen.record(screenLabel(screen, opening), total, deadline)
            // Screen transitions are heavy on every phone, so only settled frames count here.
            if (watchForSlowScrolling && !opening && slowJudge.record(total, deadline)) {
                watchForSlowScrolling = false
                onSlowScrolling?.invoke()
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastReport >= REPORT_EVERY_MS) {
                lastReport = now
                val summary = tally.drain()
                val perScreen = byScreen.drainLines(MIN_FRAMES_PER_SCREEN)
                if (summary.frames >= MIN_FRAMES_TO_REPORT) {
                    AppLogManager.log("INFO", TAG, summary.toLogLine())
                    PerfDiagnosticsTracker.recordScreenJankLine("all", "all: ${summary.toLogLine()}")
                    perScreen.forEach { line ->
                        AppLogManager.log("INFO", TAG, line)
                        val label = line.substringBefore(":").trim()
                        PerfDiagnosticsTracker.recordScreenJankLine(label, line)
                    }
                }
            }
        }
        runCatching {
            activity.window.addOnFrameMetricsAvailableListener(listener, Handler(handlerThread.looper))
        }
    }
}

private const val MIN_FRAMES_PER_SCREEN = 30

/**
 * Decides when a phone is too slow for the live blur: [windowsNeeded] windows of [windowFrames]
 * frames in a row where at least [slowShare] of frames took over twice their time (each one drops
 * a frame or more). A phone under 20 fps on a 60–90 Hz screen hits that on nearly every frame; a
 * phone that's fine sees a few percent at most. Fires once, then stays quiet.
 * Not thread-safe: fed from the frame-metrics thread.
 */
internal class SlowScrollJudge(
    private val windowFrames: Int = 240,
    private val slowShare: Double = 0.25,
    private val windowsNeeded: Int = 2
) {
    private var frames = 0
    private var slow = 0
    private var badWindows = 0
    private var fired = false

    /** True once, on the frame that completes the last slow window. */
    fun record(totalNs: Long, deadlineNs: Long): Boolean {
        if (fired || deadlineNs <= 0) return false
        frames++
        if (totalNs > deadlineNs * 2) slow++
        if (frames < windowFrames) return false
        badWindows = if (slow >= windowFrames * slowShare) badWindows + 1 else 0
        frames = 0
        slow = 0
        if (badWindows < windowsNeeded) return false
        fired = true
        return true
    }
}

/** "chat" while reading a chat, "chat-open" while it slides in. */
internal fun screenLabel(screen: String, opening: Boolean): String =
    if (opening) "$screen-open" else screen

/** One [JankTally] per screen label. Not thread-safe: fed from the frame-metrics thread. */
internal class JankBook(private val capacityPerScreen: Int = 1024) {
    private val tallies = LinkedHashMap<String, JankTally>()

    fun record(label: String, totalNs: Long, deadlineNs: Long) {
        tallies.getOrPut(label) { JankTally(capacityPerScreen) }.record(totalNs, deadlineNs)
    }

    /** "chat: 900 frames, ..." for each screen with at least [minFrames] frames, then starts over. */
    fun drainLines(minFrames: Int): List<String> {
        val lines = tallies.entries
            .map { (label, tally) -> label to tally.drain() }
            .filter { (_, summary) -> summary.frames >= minFrames }
            .sortedByDescending { (_, summary) -> summary.frames }
            .map { (label, summary) -> "$label: ${summary.toLogLine()}" }
        tallies.clear()
        return lines
    }
}

/** Frame timing tally. Not thread-safe: fed from one frame-metrics thread. */
internal class JankTally(private val capacity: Int = 4096) {
    private val durationsNs = LongArray(capacity)
    private var count = 0
    private var frames = 0
    private var janky = 0
    private var frozen = 0

    /** [totalNs]: how long the frame took. [deadlineNs]: how long it had (one refresh). */
    fun record(totalNs: Long, deadlineNs: Long) {
        frames++
        if (deadlineNs > 0 && totalNs > deadlineNs) janky++
        if (totalNs >= FROZEN_NS) frozen++
        if (count < capacity) durationsNs[count++] = totalNs
    }

    /** Summary of everything recorded since the last call, then starts over. */
    fun drain(): JankSummary {
        val sorted = durationsNs.copyOf(count).also { it.sort() }
        val summary = JankSummary(
            frames = frames,
            janky = janky,
            frozen = frozen,
            p50Ms = percentileMs(sorted, 0.50),
            p90Ms = percentileMs(sorted, 0.90),
            p99Ms = percentileMs(sorted, 0.99)
        )
        count = 0
        frames = 0
        janky = 0
        frozen = 0
        return summary
    }

    companion object {
        /** Android vitals counts a frame over 700 ms as frozen. */
        const val FROZEN_NS = 700_000_000L

        fun percentileMs(sorted: LongArray, p: Double): Double {
            if (sorted.isEmpty()) return 0.0
            val index = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
            return sorted[index] / 1_000_000.0
        }
    }
}

internal data class JankSummary(
    val frames: Int,
    val janky: Int,
    val frozen: Int,
    val p50Ms: Double,
    val p90Ms: Double,
    val p99Ms: Double
) {
    val jankyPercent: Double get() = if (frames == 0) 0.0 else janky * 100.0 / frames

    fun toLogLine(): String = String.format(
        java.util.Locale.US,
        "%d frames, %.1f%% slow, %d frozen, p50 %.1f ms, p90 %.1f ms, p99 %.1f ms",
        frames, jankyPercent, frozen, p50Ms, p90Ms, p99Ms
    )
}
