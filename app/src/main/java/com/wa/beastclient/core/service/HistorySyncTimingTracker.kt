package com.wa.beastclient.core.service

import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight rolling timing stats for `HISTORY_SYNC_BATCH` JSON parsing vs total sync handling
 * (Part A2.7). Appears in Diagnostics exports only after at least one history sync batch runs, so
 * budget-phone traces can confirm whether JSON parsing ever approaches the 15% threshold.
 */
internal object HistorySyncTimingTracker {
    private val batches = AtomicLong(0L)
    private val messages = AtomicLong(0L)
    private val jsonParseNs = AtomicLong(0L)
    private val totalNs = AtomicLong(0L)

    data class Snapshot(
        val batches: Long,
        val messages: Long,
        val jsonParseNs: Long,
        val totalNs: Long
    ) {
        val jsonParseMs: Long get() = jsonParseNs / 1_000_000L
        val totalMs: Long get() = totalNs / 1_000_000L
        val parseSharePct: Double
            get() = if (totalNs > 0L) (jsonParseNs.toDouble() * 100.0) / totalNs.toDouble() else 0.0
    }

    fun record(parseNs: Long, totalNs: Long, messageCount: Int) {
        batches.incrementAndGet()
        if (messageCount > 0) messages.addAndGet(messageCount.toLong())
        if (parseNs > 0L) jsonParseNs.addAndGet(parseNs)
        if (totalNs > 0L) this.totalNs.addAndGet(totalNs)
    }

    fun snapshot(): Snapshot = Snapshot(
        batches = batches.get(),
        messages = messages.get(),
        jsonParseNs = jsonParseNs.get(),
        totalNs = totalNs.get()
    )

    fun reset() {
        batches.set(0L)
        messages.set(0L)
        jsonParseNs.set(0L)
        totalNs.set(0L)
    }

    fun formatDiagnosticsLine(): String? {
        val s = snapshot()
        if (s.batches <= 0L) return null
        val pct = String.format(Locale.US, "%.1f", s.parseSharePct)
        return "History sync JSON timing: batches=${s.batches}, messages=${s.messages}, " +
            "jsonParseMs=${s.jsonParseMs}, totalMs=${s.totalMs} (parse=${pct}%)"
    }
}
