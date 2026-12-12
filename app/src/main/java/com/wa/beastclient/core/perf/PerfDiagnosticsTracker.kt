package com.wa.beastclient.core.perf

import android.os.Debug
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Collects lightweight runtime performance signals for the Diagnostics report (A1.8):
 * - per-screen / per-journey jank summaries from [FrameJankMonitor]
 * - dropped bridge event counter
 * - top 5 slowest SQLite queries (ms)
 * - heap + native (bitmap) memory snapshot for reports and crashes
 *
 * All data stays on the phone and is only included when the user exports or shares a log.
 */
object PerfDiagnosticsTracker {

    private const val MAX_SLOW_QUERIES = 5
    private const val SLOW_QUERY_THRESHOLD_MS = 5L
    private const val MAX_SQL_PREVIEW_LEN = 120

    data class SlowQueryRecord(
        val sql: String,
        val durationMs: Long,
        val recordedAtMs: Long
    )

    private val droppedBridgeEvents = AtomicLong(0L)
    private val latestScreenJank = ConcurrentHashMap<String, String>()
    private val slowQueriesLock = Any()
    private val slowestQueries = ArrayList<SlowQueryRecord>(MAX_SLOW_QUERIES + 1)

    fun recordDroppedBridgeEvent(count: Long = 1L) {
        if (count > 0L) droppedBridgeEvents.addAndGet(count)
    }

    fun getDroppedBridgeEvents(): Long = droppedBridgeEvents.get()

    fun recordScreenJankLine(screenLabel: String, line: String) {
        if (screenLabel.isBlank() || line.isBlank()) return
        latestScreenJank[screenLabel] = line
    }

    fun recordDbQuery(sql: String, durationMs: Long) {
        if (durationMs < SLOW_QUERY_THRESHOLD_MS) return
        val normalized = normalizeSql(sql)
        if (normalized.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(slowQueriesLock) {
            val existingIdx = slowestQueries.indexOfFirst { it.sql == normalized }
            if (existingIdx >= 0) {
                if (durationMs > slowestQueries[existingIdx].durationMs) {
                    slowestQueries[existingIdx] = SlowQueryRecord(normalized, durationMs, now)
                }
            } else {
                slowestQueries.add(SlowQueryRecord(normalized, durationMs, now))
            }
            slowestQueries.sortByDescending { it.durationMs }
            while (slowestQueries.size > MAX_SLOW_QUERIES) {
                slowestQueries.removeAt(slowestQueries.lastIndex)
            }
        }
    }

    fun getTopSlowQueries(): List<SlowQueryRecord> = synchronized(slowQueriesLock) {
        slowestQueries.toList()
    }

    fun formatMemoryLine(): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
        val maxMb = rt.maxMemory() / (1024.0 * 1024.0)
        val pct = if (maxMb > 0.0) (usedMb / maxMb) * 100.0 else 0.0
        val nativeMb = runCatching { Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0) }.getOrDefault(0.0)
        return String.format(
            Locale.US,
            "Java heap: %.1f / %.1f MB (%.0f%%) | Native/Bitmap heap: %.1f MB",
            usedMb,
            maxMb,
            pct,
            nativeMb
        )
    }

    fun formatReportSection(): String = buildString {
        appendLine("--- Performance Diagnostics (A1.8) ---")
        appendLine(formatMemoryLine())
        appendLine("Dropped bridge events: ${getDroppedBridgeEvents()}")

        val jankLines = latestScreenJank.values.sorted()
        if (jankLines.isEmpty()) {
            appendLine("Per-screen jank: (no settled frame windows recorded yet)")
        } else {
            appendLine("Per-screen jank:")
            jankLines.forEach { appendLine("  - $it") }
        }

        val slow = getTopSlowQueries()
        if (slow.isEmpty()) {
            appendLine("Slowest DB queries (>= ${SLOW_QUERY_THRESHOLD_MS}ms): (none recorded)")
        } else {
            appendLine("Slowest DB queries (top ${slow.size}):")
            slow.forEachIndexed { idx, rec ->
                appendLine("  ${idx + 1}. ${rec.durationMs} ms — ${rec.sql}")
            }
        }
    }

    internal fun normalizeSql(raw: String): String {
        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
        return if (collapsed.length > MAX_SQL_PREVIEW_LEN) {
            collapsed.substring(0, MAX_SQL_PREVIEW_LEN) + "…"
        } else {
            collapsed
        }
    }

    internal fun resetForTests() {
        droppedBridgeEvents.set(0L)
        latestScreenJank.clear()
        synchronized(slowQueriesLock) {
            slowestQueries.clear()
        }
    }
}
