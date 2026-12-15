package com.wa.beastclient.data.db

import android.content.Context
import android.os.SystemClock
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.data.media.StickerFavoritesStore
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.yield
import org.json.JSONObject
import java.io.File

/** Summary of one background database and media maintenance pass (Part A3.9). */
data class DbMaintenanceReport(
    val clearedMissingMediaRefs: Int = 0,
    val prunedOrphanChildRows: Int = 0,
    val prunedOrphanMediaFiles: Int = 0,
    val freedBytes: Long = 0L,
    val ftsSegmentsBefore: Int = 0,
    val ftsSegmentsAfter: Int = 0,
    val ftsOptimized: Boolean = false,
    val ranPragmaOptimize: Boolean = false,
    val skippedHeavySqlDueToLowSpace: Boolean = false,
    val durationMs: Long = 0L
)

/**
 * Performs bounded weekly database and media hygiene for the active account (Part A3.9):
 *
 * 1. Prunes stale media path pointers in Room where the local file no longer exists inside app
 *    storage (non-view-once messages, link thumbs, statuses, avatars).
 * 2. Prunes orphan child rows whose parent message, status, or poll is gone, plus expired
 *    `orphan_events` past retention.
 * 3. Prunes orphan files inside the account's `media/` directory that are unreferenced and older
 *    than the 24-hour grace window. A file counts as referenced when Room points at it, or when its
 *    name is the id of a stored message or status (the bridge finds downloads and thumbnails by
 *    that name, even when Room has no path). `media/avatars` and `media/stickers` are skipped
 *    entirely: the bridge reuses those by name, and deleting one would only make it fetch the file
 *    from WhatsApp again. Saved `vault/` and `stickers/` folders are never pruned here.
 * 4. Merges fragmented `messages_fts` segments in small steps, so the writer is never held for long.
 * 5. Runs `PRAGMA optimize` on the SQLite writer connection and a passive WAL checkpoint.
 *
 * Completely local to the device; makes zero network requests.
 */
object DbMaintenance {
    internal const val PAGE_SIZE = 500
    internal const val ORPHAN_EVENT_RETENTION_MS = 7L * 24 * 60 * 60 * 1000L
    internal const val ORPHAN_FILE_GRACE_MS = 24L * 60 * 60 * 1000L
    internal const val MIN_FREE_BYTES_FOR_COMPACT = 64L * 1024L * 1024L

    /** Pages written per FTS merge step (~2 MB at 4 KB pages), so each step is short. */
    internal const val FTS_MERGE_PAGES_PER_STEP = 500
    /** Hard cap on merge steps per run; the rest waits for next week. */
    internal const val FTS_MERGE_MAX_STEPS = 400

    /** `media/` folders the bridge reads back by file name. Never pruned here. */
    internal val BRIDGE_CACHE_SUBDIRS = setOf("avatars", "stickers")

    /** Suffix the bridge adds to a sticker id for its sound (`STICKER_SOUND_SUFFIX` in Rust). */
    internal const val STICKER_SOUND_SUFFIX = "__sound"

    suspend fun run(
        context: Context,
        database: WaUiDatabase,
        mediaDir: File = File(AccountManager.dataDir(context), "media"),
        ownedRoots: List<File> = defaultOwnedRoots(context, mediaDir),
        nowMs: Long = System.currentTimeMillis(),
        usableSpaceBytes: Long = mediaDir.takeIf { it.exists() }?.usableSpace
            ?: context.filesDir?.usableSpace
            ?: Long.MAX_VALUE
    ): DbMaintenanceReport {
        val startedMs = SystemClock.elapsedRealtime()
        val dao = database.waDao()
        val normalizedRoots = ownedRoots.mapNotNull { root ->
            runCatching { root.canonicalPath.trimEnd(File.separatorChar) + File.separator }.getOrNull()
        }

        val referencedPaths = HashSet<String>()
        // File-name stems (bridge `safe_file_component` of an id) that are still in use.
        val activeIdNames = HashSet<String>()
        var clearedMissingRefs = 0

        // 1a. Messages local_media_path (keyset-paged so clearing rows never skips entries)
        val missingMessageMediaIds = ArrayList<String>()
        var afterMsgMediaId = ""
        while (true) {
            val page = dao.getMessageMediaRefsAfter(afterId = afterMsgMediaId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                val canonical = canonicalPathOrNull(ref.localMediaPath)
                val file = File(ref.localMediaPath)
                val existsNonEmpty = file.isFile && file.length() > 0L
                if (!existsNonEmpty && !ref.isViewOnce && isOwnedPath(canonical, normalizedRoots)) {
                    missingMessageMediaIds += ref.id
                } else if (canonical != null && existsNonEmpty) {
                    referencedPaths += canonical
                }
            }
            afterMsgMediaId = page.last().id
            yield()
        }
        missingMessageMediaIds.chunked(PAGE_SIZE).forEach { chunk ->
            dao.clearLocalMediaPaths(chunk)
            clearedMissingRefs += chunk.size
            yield()
        }

        // 1b. Messages link_thumb_path
        val missingLinkThumbIds = ArrayList<String>()
        var afterLinkThumbId = ""
        while (true) {
            val page = dao.getMessageLinkThumbsAfter(afterId = afterLinkThumbId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                val canonical = canonicalPathOrNull(ref.linkThumbPath)
                val file = File(ref.linkThumbPath)
                val existsNonEmpty = file.isFile && file.length() > 0L
                if (!existsNonEmpty && isOwnedPath(canonical, normalizedRoots)) {
                    missingLinkThumbIds += ref.id
                } else if (canonical != null && existsNonEmpty) {
                    referencedPaths += canonical
                }
            }
            afterLinkThumbId = page.last().id
            yield()
        }
        missingLinkThumbIds.chunked(PAGE_SIZE).forEach { chunk ->
            dao.clearLinkThumbPaths(chunk)
            clearedMissingRefs += chunk.size
            yield()
        }

        // 1c. Statuses local_media_path
        val missingStatusMediaIds = ArrayList<String>()
        var afterStatusMediaId = ""
        while (true) {
            val page = dao.getStatusMediaRefsAfter(afterId = afterStatusMediaId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                val canonical = canonicalPathOrNull(ref.localMediaPath)
                val file = File(ref.localMediaPath)
                val existsNonEmpty = file.isFile && file.length() > 0L
                if (!existsNonEmpty && isOwnedPath(canonical, normalizedRoots)) {
                    missingStatusMediaIds += ref.id
                } else if (canonical != null && existsNonEmpty) {
                    referencedPaths += canonical
                }
            }
            afterStatusMediaId = page.last().id
            yield()
        }
        missingStatusMediaIds.chunked(PAGE_SIZE).forEach { chunk ->
            dao.clearStatusLocalMediaPaths(chunk)
            clearedMissingRefs += chunk.size
            yield()
        }

        // 1d. Chats & contacts avatar_path
        val missingChatAvatars = ArrayList<String>()
        var afterChatJid = ""
        while (true) {
            val page = dao.getChatAvatarRefsAfter(afterJid = afterChatJid, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                val canonical = canonicalPathOrNull(ref.avatarPath)
                val file = File(ref.avatarPath)
                val existsNonEmpty = file.isFile && file.length() > 0L
                if (!existsNonEmpty && isOwnedPath(canonical, normalizedRoots)) {
                    missingChatAvatars += ref.jid
                } else if (canonical != null && existsNonEmpty) {
                    referencedPaths += canonical
                }
            }
            afterChatJid = page.last().jid
            yield()
        }
        missingChatAvatars.chunked(PAGE_SIZE).forEach { chunk ->
            dao.clearChatAvatarPaths(chunk)
            clearedMissingRefs += chunk.size
            yield()
        }

        val missingContactAvatars = ArrayList<String>()
        var afterContactJid = ""
        while (true) {
            val page = dao.getContactAvatarRefsAfter(afterJid = afterContactJid, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                val canonical = canonicalPathOrNull(ref.avatarPath)
                val file = File(ref.avatarPath)
                val existsNonEmpty = file.isFile && file.length() > 0L
                if (!existsNonEmpty && isOwnedPath(canonical, normalizedRoots)) {
                    missingContactAvatars += ref.jid
                } else if (canonical != null && existsNonEmpty) {
                    referencedPaths += canonical
                }
            }
            afterContactJid = page.last().jid
            yield()
        }
        missingContactAvatars.chunked(PAGE_SIZE).forEach { chunk ->
            dao.clearContactAvatarPaths(chunk)
            clearedMissingRefs += chunk.size
            yield()
        }

        // 1e. Profile history & pending outbox attachments (protect in-flight uploads)
        var afterProfileId = -1L
        while (true) {
            val page = dao.getProfileHistoryAvatarRefsAfter(afterId = afterProfileId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (ref in page) {
                canonicalPathOrNull(ref.avatarPath)?.let { referencedPaths += it }
            }
            afterProfileId = page.last().id
            yield()
        }

        var afterOutboxId = ""
        while (true) {
            val page = dao.getOutboxMediaRefsAfter(afterMessageId = afterOutboxId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (row in page) {
                activeIdNames += MediaThumbs.safeName(row.messageId)
                collectOutboxMediaPaths(row.payloadJson, referencedPaths)
            }
            afterOutboxId = page.last().messageId
            yield()
        }

        runCatching {
            StickerFavoritesStore.getInstance(context).records.value.forEach { rec ->
                listOf(rec.filePath, rec.originalPath, rec.soundPath)
                    .filter { it.isNotBlank() }
                    .forEach { path -> canonicalPathOrNull(path)?.let { referencedPaths += it } }
            }
        }

        // 2. Prune orphan child DB rows before scanning thumb IDs
        val prunedChildRows = pruneOrphanChildRows(dao, nowMs)
        yield()

        // 3. Collect remaining message, quoted and status ids. One pass over messages reads both the id
        //    and the quoted id, so quoted ids don't need their own (unindexed) scan.
        var afterMsgId = ""
        while (true) {
            val page = dao.getMessageIdAndQuotedIdAfter(afterId = afterMsgId, limit = PAGE_SIZE)
            if (page.isEmpty()) break
            for (row in page) {
                activeIdNames += MediaThumbs.safeName(row.id)
                row.quotedId?.takeIf { it.isNotBlank() }?.let { activeIdNames += MediaThumbs.safeName(it) }
            }
            afterMsgId = page.last().id
            yield()
        }

        var afterStatusId = ""
        while (true) {
            val ids = dao.getStatusIdsAfter(afterId = afterStatusId, limit = PAGE_SIZE)
            if (ids.isEmpty()) break
            for (id in ids) activeIdNames += MediaThumbs.safeName(id)
            afterStatusId = ids.last()
            yield()
        }

        // 4. Prune unreferenced files inside <accountDataDir>/media/ older than grace period
        val (prunedFiles, freedBytes) = pruneOrphanMediaFiles(
            mediaDir = mediaDir,
            referencedPaths = referencedPaths,
            activeIdNames = activeIdNames,
            nowMs = nowMs
        )
        yield()

        // 5 & 6. FTS4 segment merge + PRAGMA optimize + WAL checkpoint when enough disk is free
        val ftsSegmentsBefore = readFtsSegmentCount(database)
        var ftsSegmentsAfter = ftsSegmentsBefore
        var ftsOptimized = false
        var ranPragmaOptimize = false
        val skippedLowSpace = usableSpaceBytes < MIN_FREE_BYTES_FOR_COMPACT

        if (!skippedLowSpace) {
            val writable = database.openHelper.writableDatabase
            if (ftsSegmentsBefore > 1) {
                ftsOptimized = mergeFtsIncrementally(database) > 0
                ftsSegmentsAfter = readFtsSegmentCount(database)
            }
            yield()
            ranPragmaOptimize = runCatching {
                database.runInTransaction {
                    runCatching { writable.query("PRAGMA analysis_limit = 400;").use { it.moveToFirst() } }
                    // On SQLite < 3.46, PRAGMA optimize only checks tables queried on the current
                    // connection. Touch key indexed lookups first so background workers still inspect
                    // messages and chats even on a fresh connection.
                    runCatching {
                        writable.query("SELECT 1 FROM messages WHERE chat_jid = '' ORDER BY timestamp DESC, id DESC LIMIT 1")
                            .use { it.moveToFirst() }
                        writable.query("SELECT 1 FROM chats WHERE is_pinned = 1 LIMIT 1")
                            .use { it.moveToFirst() }
                    }
                    writable.query("PRAGMA optimize;").use { cursor ->
                        while (cursor.moveToNext()) { /* consume all rows */ }
                    }
                }
                true
            }.getOrDefault(false)
            runCatching {
                if (writable.isWriteAheadLoggingEnabled) {
                    writable.query("PRAGMA wal_checkpoint(PASSIVE);").use { it.moveToFirst() }
                }
            }
        }

        return DbMaintenanceReport(
            clearedMissingMediaRefs = clearedMissingRefs,
            prunedOrphanChildRows = prunedChildRows,
            prunedOrphanMediaFiles = prunedFiles,
            freedBytes = freedBytes,
            ftsSegmentsBefore = ftsSegmentsBefore,
            ftsSegmentsAfter = ftsSegmentsAfter,
            ftsOptimized = ftsOptimized,
            ranPragmaOptimize = ranPragmaOptimize,
            skippedHeavySqlDueToLowSpace = skippedLowSpace,
            durationMs = (SystemClock.elapsedRealtime() - startedMs).coerceAtLeast(0L)
        )
    }

    /**
     * Merges `messages_fts` b-trees with FTS4's incremental `merge=X,Y` command instead of one big
     * `optimize`. Each step writes about [FTS_MERGE_PAGES_PER_STEP] pages in its own short
     * transaction, so incoming messages are never held behind a long index rewrite, and the work
     * stops when SQLite reports nothing left to merge (fewer than 2 changes, per the FTS4 docs).
     * Returns how many steps did work.
     */
    private suspend fun mergeFtsIncrementally(database: WaUiDatabase): Int {
        val writable = database.openHelper.writableDatabase
        var steps = 0
        while (steps < FTS_MERGE_MAX_STEPS) {
            val didWork = runCatching {
                database.runInTransaction<Boolean> {
                    val before = writable.query("SELECT total_changes()").use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    }
                    writable.execSQL(
                        "INSERT INTO messages_fts(messages_fts) VALUES('merge=$FTS_MERGE_PAGES_PER_STEP,2')"
                    )
                    val after = writable.query("SELECT total_changes()").use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    }
                    after - before >= 2
                }
            }.getOrDefault(false)
            if (!didWork) break
            steps++
            yield()
        }
        return steps
    }

    private suspend fun pruneOrphanChildRows(dao: WaDao, nowMs: Long): Int {
        var deleted = 0
        deleted += dao.pruneOrphanReactions()
        yield()
        deleted += dao.pruneOrphanMessageEdits()
        yield()
        deleted += dao.pruneOrphanGroupReceipts()
        yield()
        deleted += dao.pruneOrphanPolls()
        yield()
        val cutoffMs = nowMs - ORPHAN_EVENT_RETENTION_MS
        if (cutoffMs > 0L) {
            // A vote can arrive before its poll (votes are not parked like reactions), so only
            // votes that have waited longer than the orphan retention are dropped.
            deleted += dao.pruneOrphanPollVotesBefore(cutoffMs)
            yield()
            deleted += dao.pruneOrphanEventsBeforeCounted(cutoffMs)
        }
        return deleted
    }

    internal fun pruneOrphanMediaFiles(
        mediaDir: File,
        referencedPaths: Set<String>,
        activeIdNames: Set<String>,
        nowMs: Long,
        graceMs: Long = ORPHAN_FILE_GRACE_MS
    ): Pair<Int, Long> {
        if (!mediaDir.isDirectory) return 0 to 0L
        val skippedDirs = BRIDGE_CACHE_SUBDIRS.mapNotNull { canonicalPathOrNull(File(mediaDir, it).path) }.toSet()
        val cutoffMs = (nowMs - graceMs).coerceAtLeast(0L)
        var pruned = 0
        var freed = 0L

        mediaDir.walkTopDown()
            .onEnter { dir -> canonicalPathOrNull(dir.path) !in skippedDirs }
            .forEach { candidate ->
                if (!candidate.isFile) return@forEach
                val modified = candidate.lastModified()
                // Keep files created recently (or where mtime is unavailable) so active sends/downloads are safe.
                if (modified <= 0L || modified > cutoffMs) return@forEach

                val canonical = canonicalPathOrNull(candidate.path) ?: return@forEach
                if (canonical in referencedPaths) return@forEach
                // The bridge names downloads, thumbnails and sticker sounds after the message id.
                val stem = candidate.nameWithoutExtension.removeSuffix(STICKER_SOUND_SUFFIX)
                if (stem in activeIdNames) return@forEach

                val size = candidate.length()
                if (runCatching { candidate.delete() }.getOrDefault(false)) {
                    pruned++
                    freed += size
                }
            }
        return pruned to freed
    }

    internal fun readFtsSegmentCount(database: WaUiDatabase): Int = runCatching {
        database.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM messages_fts_segdir")
            .use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
    }.getOrDefault(0)

    private fun collectOutboxMediaPaths(payloadJson: String, out: MutableSet<String>) {
        if (payloadJson.isBlank()) return
        runCatching {
            val obj = JSONObject(payloadJson)
            listOf("filePath", "thumbnailPath", "soundPath").forEach { key ->
                val p = obj.optString(key).trim()
                if (p.isNotEmpty()) {
                    canonicalPathOrNull(p)?.let { out += it }
                }
            }
        }
    }

    /**
     * Internal storage only. A file on external storage can look missing just because the card is
     * unmounted, and clearing its path then would lose a good download.
     */
    private fun defaultOwnedRoots(context: Context, mediaDir: File): List<File> =
        listOfNotNull(
            context.applicationContext.filesDir,
            mediaDir
        )

    private fun canonicalPathOrNull(path: String?): String? {
        val trimmed = path?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching { File(trimmed).canonicalPath }
            .getOrElse { runCatching { File(trimmed).absolutePath }.getOrNull() }
    }

    private fun isOwnedPath(canonicalPath: String?, normalizedRoots: List<String>): Boolean {
        if (canonicalPath == null) return false
        return normalizedRoots.any { root -> canonicalPath.startsWith(root) }
    }
}
