package com.wa.beastclient.core.logging

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.wa.beastclient.BuildConfig
import java.io.File
import java.io.OutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Captures rolling runtime/bridge logs and uncaught crash traces locally, and lets users
 * inspect, save to Downloads / Files, or share diagnostic reports when troubleshooting bugs.
 */
object AppLogManager {
    private const val TAG = "AppLogManager"
    private const val PREFS_NAME = "wupp_diagnostics_prefs"
    private const val KEY_PENDING_CRASH_NOTICE = "pending_crash_notice"
    private const val KEY_LAST_CRASH_EPOCH_MS = "last_crash_epoch_ms"
    private const val KEY_LAST_EXIT_SCAN_MS = "last_exit_scan_epoch_ms"
    private const val MAX_TRACE_BYTES = 256 * 1024
    private const val MAX_TRACE_LINES = 400
    private const val LOGS_DIR_NAME = "logs"
    private const val SESSION_LOG_FILE = "wupp_session.log"
    private const val PREV_LOG_FILE = "wupp_session_prev.log"
    private const val CRASH_LOG_FILE = "crash_latest.log"
    private const val MAX_SESSION_BYTES = 512L * 1024L

    private val writeLock = Any()
    private val pendingLines = ArrayList<String>(32)
    private val logFlushExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "wupp-log-flush").apply { isDaemon = true }
    }
    private var scheduledFlush: ScheduledFuture<*>? = null
    private val lineTimeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var crashHandlerInstalled = false

    fun installCrashHandler(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        ensureLogDir(appCtx)
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordUncaughtCrash(appCtx, thread, throwable)
            } catch (_: Throwable) {
                // Never mask original crash propagation
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
        log("INFO", "App", "Wupp v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) started on ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        logFlushExecutor.execute { runCatching { capturePreviousAbnormalExit(appCtx) } }
    }

    /**
     * Native crashes (Rust bridge, codecs) and ANRs kill the process without reaching the
     * uncaught-exception handler, so they never produced a crash report (#265). Android keeps the
     * reason and trace, so on the next start turn the newest unseen one into a crash report.
     */
    private fun capturePreviousAbnormalExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
        if (exits.isEmpty()) return
        val lastScan = prefs.getLong(KEY_LAST_EXIT_SCAN_MS, 0L)
        val newest = exits.maxOf { it.timestamp }
        prefs.edit().putLong(KEY_LAST_EXIT_SCAN_MS, maxOf(newest, lastScan)).commit()
        // First scan after install/update: only look back a few hours instead of reporting old history.
        val since = if (lastScan == 0L) System.currentTimeMillis() - 6 * 3600_000L else lastScan
        val lastJavaCrash = prefs.getLong(KEY_LAST_CRASH_EPOCH_MS, 0L)
        val exit = exits
            .filter { it.timestamp > since && isReportableExit(it.reason, it.timestamp, lastJavaCrash) }
            .maxByOrNull { it.timestamp } ?: return

        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val reason = formatExitReasonName(exit.reason)
        val trace = runCatching {
            exit.traceInputStream?.use { input ->
                val bytes = input.readNBytesCompat(MAX_TRACE_BYTES)
                readableTraceText(bytes, isText = exit.reason == ApplicationExitInfo.REASON_ANR)
            }
        }.getOrNull().orEmpty()
        val header = formatDiagnosticReportHeader(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            abisCsv = Build.SUPPORTED_ABIS.joinToString(", "),
            generatedAtFormatted = fmt.format(Date())
        )
        val body = buildString {
            append(header)
            appendLine()
            appendLine("PREVIOUS SESSION ENDED: $reason at ${fmt.format(Date(exit.timestamp))}")
            appendLine("process=${exit.processName} status=${exit.status} importance=${exit.importance} pssKb=${exit.pss}")
            exit.description?.takeIf { it.isNotBlank() }?.let { appendLine("description: $it") }
            if (trace.isNotBlank()) {
                appendLine()
                appendLine("--- System trace ---")
                appendLine(trace)
            }
        }
        synchronized(writeLock) {
            val dir = ensureLogDir(context)
            File(dir, CRASH_LOG_FILE).writeText(body)
            File(dir, SESSION_LOG_FILE).appendText(
                "${fmt.format(Date())} [CRASH/System] Previous session ended with $reason (${exit.description.orEmpty()})\n"
            )
        }
        prefs.edit()
            .putBoolean(KEY_PENDING_CRASH_NOTICE, true)
            .putLong(KEY_LAST_CRASH_EPOCH_MS, exit.timestamp)
            .commit()
    }

    /** Native crashes and ANRs always; Java crashes only if the in-process handler missed them. */
    internal fun isReportableExit(reason: Int, exitTimestamp: Long, lastJavaCrashMs: Long): Boolean = when (reason) {
        ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR -> true
        ApplicationExitInfo.REASON_CRASH -> lastJavaCrashMs < exitTimestamp - 10_000L
        else -> false
    }

    /**
     * ANR traces are plain text. Native tombstones (Android 12+) are protobuf, but the frames,
     * library names and abort message inside are readable strings, so pull those out.
     */
    internal fun readableTraceText(bytes: ByteArray, isText: Boolean): String {
        val lines = if (isText) {
            String(bytes, Charsets.UTF_8).lineSequence()
        } else {
            val runs = ArrayList<String>()
            val sb = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 0x20..0x7E) {
                    sb.append(c.toChar())
                } else {
                    if (sb.length >= 6) runs.add(sb.toString())
                    sb.setLength(0)
                }
            }
            if (sb.length >= 6) runs.add(sb.toString())
            runs.asSequence()
        }
        return lines.filter { it.isNotBlank() }.take(MAX_TRACE_LINES).joinToString("\n")
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun log(level: String, tag: String, message: String, throwable: Throwable? = null) {
        val ctx = appContext ?: return
        val cleanLevel = level.trim().uppercase(Locale.US).ifBlank { "INFO" }
        val cleanTag = tag.trim().ifBlank { "Wupp" }
        val ts = lineTimeFormat.get()?.format(Date()).orEmpty()
        val stack = throwable?.let { "\n${stackTraceToString(it)}" }.orEmpty()
        val entry = "$ts [$cleanLevel/$cleanTag] $message$stack"
        val urgent = cleanLevel == "ERROR" || cleanLevel == "CRASH" || throwable != null

        synchronized(writeLock) {
            pendingLines.add(entry)
            if (urgent || pendingLines.size >= 32) {
                scheduledFlush?.cancel(false)
                scheduledFlush = null
                flushPendingLocked(ctx)
            } else if (scheduledFlush == null || scheduledFlush?.isDone == true) {
                scheduledFlush = logFlushExecutor.schedule(
                    {
                        val currentCtx = appContext ?: return@schedule
                        synchronized(writeLock) {
                            scheduledFlush = null
                            flushPendingLocked(currentCtx)
                        }
                    },
                    3L,
                    TimeUnit.SECONDS
                )
            }
        }
    }

    private fun flushPendingLocked(ctx: Context) {
        if (pendingLines.isEmpty()) return
        val batchText = buildString {
            pendingLines.forEach { appendLine(it) }
        }
        pendingLines.clear()
        runCatching {
            val dir = ensureLogDir(ctx)
            val file = File(dir, SESSION_LOG_FILE)
            rotateIfOversizedLocked(dir, file)
            file.appendText(batchText)
        }
    }

    internal fun formatDiagnosticReportHeader(
        versionName: String,
        versionCode: Int,
        manufacturer: String,
        model: String,
        androidRelease: String,
        sdkInt: Int,
        abisCsv: String,
        generatedAtFormatted: String
    ): String = buildString {
        appendLine("=== Wupp Diagnostic Report ===")
        appendLine("Generated: $generatedAtFormatted")
        appendLine("App Version: $versionName ($versionCode)")
        appendLine("Device: $manufacturer $model")
        appendLine("Android: $androidRelease (API $sdkInt)")
        appendLine("ABIs: $abisCsv")
        appendLine("==============================")
    }

    private fun recordUncaughtCrash(context: Context, thread: Thread, throwable: Throwable) {
        val nowMs = System.currentTimeMillis()
        val formattedTime = lineTimeFormat.get()?.format(Date(nowMs)).orEmpty()
        val header = formatDiagnosticReportHeader(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            abisCsv = Build.SUPPORTED_ABIS.joinToString(", "),
            generatedAtFormatted = formattedTime
        )
        val stack = stackTraceToString(throwable)
        val tailLines = synchronized(writeLock) {
            flushPendingLocked(context)
            val session = File(ensureLogDir(context), SESSION_LOG_FILE)
            if (session.exists()) {
                runCatching { session.readLines().takeLast(200).joinToString("\n") }.getOrDefault("")
            } else ""
        }

        val crashBody = buildString {
            append(header)
            appendLine()
            appendLine("FATAL CRASH on thread '${thread.name}' (id=${thread.id})")
            appendLine(stack)
            if (tailLines.isNotBlank()) {
                appendLine()
                appendLine("--- Recent Logs Before Crash ---")
                appendLine(tailLines)
            }
        }

        synchronized(writeLock) {
            val dir = ensureLogDir(context)
            File(dir, CRASH_LOG_FILE).writeText(crashBody)
            File(dir, SESSION_LOG_FILE).appendText(
                "$formattedTime [CRASH/${thread.name}] ${throwable.javaClass.simpleName}: ${throwable.message}\n$stack\n"
            )
        }
        // commit(), not apply(): the process dies right after this handler returns.
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PENDING_CRASH_NOTICE, true)
            .putLong(KEY_LAST_CRASH_EPOCH_MS, nowMs)
            .commit()
    }

    fun hasCrashLog(context: Context): Boolean {
        val file = File(ensureLogDir(context.applicationContext), CRASH_LOG_FILE)
        return file.exists() && file.length() > 0L
    }

    fun hasPendingCrashNotice(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PENDING_CRASH_NOTICE, false) && hasCrashLog(context)

    fun dismissCrashNotice(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PENDING_CRASH_NOTICE, false)
            .apply()
    }

    fun buildCombinedReportText(context: Context, maxSessionLines: Int = 600): String {
        val ctx = context.applicationContext
        val nowFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val header = formatDiagnosticReportHeader(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            abisCsv = Build.SUPPORTED_ABIS.joinToString(", "),
            generatedAtFormatted = nowFormatted
        )
        return synchronized(writeLock) {
            flushPendingLocked(ctx)
            val dir = ensureLogDir(ctx)
            val crashFile = File(dir, CRASH_LOG_FILE)
            val prevFile = File(dir, PREV_LOG_FILE)
            val currFile = File(dir, SESSION_LOG_FILE)

            buildString {
                appendLine(header)
                val laneStatsLine = runCatching {
                    formatRustEventLaneStatsLine(
                        com.wa.bridge.whatsbridge.Whatsbridge.getEventLaneStatsJson()
                    )
                }.getOrNull()
                if (!laneStatsLine.isNullOrBlank()) {
                    appendLine(laneStatsLine)
                }
                val kotlinLaneLine = runCatching {
                    com.wa.beastclient.core.service.WaRealtimeService.kotlinEventLaneDiagnosticsLine()
                }.getOrNull()
                if (!kotlinLaneLine.isNullOrBlank()) {
                    appendLine(kotlinLaneLine)
                }
                val historyTimingLine = runCatching {
                    com.wa.beastclient.core.service.HistorySyncTimingTracker.formatDiagnosticsLine()
                }.getOrNull()
                if (!historyTimingLine.isNullOrBlank()) {
                    appendLine(historyTimingLine)
                }
                val batchDecoderLine = runCatching {
                    com.wa.bridge.whatsbridge.BridgeEventBatchDecoder.diagnosticsLine()
                }.getOrNull()
                if (!batchDecoderLine.isNullOrBlank()) {
                    appendLine(batchDecoderLine)
                }
                if (crashFile.exists() && crashFile.length() > 0L) {
                    appendLine()
                    appendLine("--- Latest Crash Report ---")
                    appendLine(runCatching { crashFile.readText() }.getOrDefault(""))
                }
                val osExits = collectRecentProcessExitLines(ctx)
                if (osExits.isNotEmpty()) {
                    appendLine()
                    appendLine("--- Recent OS Process Exits (${osExits.size}) ---")
                    osExits.forEach { appendLine(it) }
                }
                val sessionLines = buildList {
                    if (prevFile.exists()) {
                        runCatching { addAll(prevFile.readLines().takeLast(maxSessionLines / 2)) }
                    }
                    if (currFile.exists()) {
                        runCatching { addAll(currFile.readLines().takeLast(maxSessionLines)) }
                    }
                }.takeLast(maxSessionLines)
                appendLine()
                appendLine("--- Session Logs (${sessionLines.size} lines) ---")
                if (sessionLines.isEmpty()) {
                    appendLine("(No runtime logs recorded yet in this session.)")
                } else {
                    sessionLines.forEach { appendLine(it) }
                }
            }
        }
    }

    internal fun formatExitReasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        else -> "REASON_$reason"
    }

    private fun collectRecentProcessExitLines(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return emptyList()
            val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            exits.map { info ->
                val ts = fmt.format(Date(info.timestamp))
                val reason = formatExitReasonName(info.reason)
                val desc = info.description?.trim()?.take(180).orEmpty()
                if (desc.isNotEmpty()) {
                    "$ts reason=$reason status=${info.status} pssKb=${info.pss} desc=$desc"
                } else {
                    "$ts reason=$reason status=${info.status} pssKb=${info.pss}"
                }
            }
        }.getOrDefault(emptyList())
    }

    fun readLogPreview(context: Context, maxLines: Int = 120): String =
        buildCombinedReportText(context, maxSessionLines = maxLines)

    fun suggestedLogFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return "wupp-logs-$stamp.txt"
    }

    fun buildShareLogsIntent(context: Context): Intent? {
        val ctx = context.applicationContext
        return runCatching {
            val shareDir = File(ctx.cacheDir, "shared_logs").apply { mkdirs() }
            // Keep cache tidy by pruning old temporary exports
            shareDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }
                ?.forEach { runCatching { it.delete() } }

            val outFile = File(shareDir, suggestedLogFileName())
            outFile.writeText(buildCombinedReportText(ctx))
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Wupp Diagnostic Logs (${BuildConfig.VERSION_NAME})")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.onFailure {
            Log.w(TAG, "Failed to prepare shared log file: ${it.message}")
        }.getOrNull()
    }

    fun writeReportToStream(context: Context, out: OutputStream): Result<Unit> = runCatching {
        val report = buildCombinedReportText(context)
        out.bufferedWriter().use { writer -> writer.write(report) }
    }

    fun saveLogsToDownloads(context: Context): Result<String> = runCatching {
        val ctx = context.applicationContext
        val fileName = suggestedLogFileName()
        val content = buildCombinedReportText(ctx)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Wupp")
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create file in Downloads")
            resolver.openOutputStream(uri)?.use { stream ->
                stream.bufferedWriter().use { it.write(content) }
            } ?: error("Unable to write to Downloads")
            "Downloads/Wupp/$fileName"
        } else {
            val baseDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ensureLogDir(ctx)
            val targetDir = File(baseDir, "Wupp").apply { mkdirs() }
            val outFile = File(targetDir, fileName)
            outFile.writeText(content)
            outFile.absolutePath
        }
    }

    fun clearLogs(context: Context) {
        val ctx = context.applicationContext
        synchronized(writeLock) {
            pendingLines.clear()
            scheduledFlush?.cancel(false)
            scheduledFlush = null
            val dir = ensureLogDir(ctx)
            runCatching { File(dir, SESSION_LOG_FILE).delete() }
            runCatching { File(dir, PREV_LOG_FILE).delete() }
            runCatching { File(dir, CRASH_LOG_FILE).delete() }
        }
        dismissCrashNotice(ctx)
    }

    private fun ensureLogDir(context: Context): File =
        File(context.filesDir, LOGS_DIR_NAME).apply { mkdirs() }

    private fun rotateIfOversizedLocked(dir: File, current: File) {
        if (current.exists() && current.length() >= MAX_SESSION_BYTES) {
            val prev = File(dir, PREV_LOG_FILE)
            if (prev.exists()) runCatching { prev.delete() }
            runCatching { current.renameTo(prev) }
        }
    }

    private fun stackTraceToString(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }

    internal fun formatRustEventLaneStatsLine(rawJson: String): String? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val o = org.json.JSONObject(rawJson)
            val dropped = o.optLong("totalDropped", 0L)
            val critDrop = o.optLong("criticalDropped", 0L)
            val normDrop = o.optLong("normalDropped", 0L)
            val mergeEvict = o.optLong("mergeEvicted", 0L)
            val bulkDrop = o.optLong("bulkDropped", 0L)
            val coalesced = o.optLong("mergeCoalesced", 0L)
            val waits = o.optLong("backpressureWaits", 0L)
            val preemptions = o.optLong("criticalPreemptions", 0L)
            val bulkYields = o.optLong("bulkBudgetYields", 0L)
            val jniBatches = o.optLong("jniBatchesSent", 0L)
            val jniEvents = o.optLong("jniEventsSent", 0L)
            val critLen = o.optInt("criticalLen", 0)
            val normLen = o.optInt("normalLen", 0)
            val mergeLen = o.optInt("mergeLen", 0)
            val bulkLen = o.optInt("bulkLen", 0)
            val bulkPauses = o.optLong("bulkPauses", 0L)
            val bulkPausedNow = o.optBoolean("bulkPaused", false)
            "Rust event lanes: dropped=$dropped (crit=$critDrop, norm=$normDrop, mergeEvict=$mergeEvict, bulk=$bulkDrop), " +
                "backpressureWaits=$waits, mergeCoalesced=$coalesced, preemptions=$preemptions, bulkYields=$bulkYields, " +
                "jniBatches=$jniBatches, jniEvents=$jniEvents, " +
                "depth=[crit=$critLen, norm=$normLen, merge=$mergeLen, bulk=$bulkLen], " +
                "bulkPauses=$bulkPauses" + if (bulkPausedNow) " (paused now)" else ""
        }.getOrNull()
    }
}
