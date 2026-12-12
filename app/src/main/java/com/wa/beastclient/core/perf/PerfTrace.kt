package com.wa.beastclient.core.perf

import androidx.tracing.Trace

/**
 * Lightweight wrapper around AndroidX [Trace] (Perfetto custom sections, A1.6).
 *
 * Android truncates trace section labels at 127 characters; [perfSection] enforces
 * that limit and always pairs begin/end in a `finally` block.
 */
object PerfTrace {
    const val MAX_LABEL_LEN = 127

    @Volatile
    var traceSupported: Boolean = true

    inline fun <T> section(label: String, block: () -> T): T {
        val started = if (traceSupported) {
            val safeLabel = if (label.length > MAX_LABEL_LEN) label.substring(0, MAX_LABEL_LEN) else label
            try {
                Trace.beginSection(safeLabel)
                true
            } catch (_: RuntimeException) {
                traceSupported = false
                false
            }
        } else {
            false
        }
        return try {
            block()
        } finally {
            if (started) {
                try {
                    Trace.endSection()
                } catch (_: RuntimeException) {
                    traceSupported = false
                }
            }
        }
    }
}
