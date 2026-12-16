package com.wa.beastclient.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class CustomStickerItem(
    val id: String,
    val label: String,
    val filePath: String,
    val createdAt: Long,
    val soundPath: String = "",
    val soundMimeType: String = "",
    val soundDurationSec: Int = 0
)

data class StickerImportSummary(
    val importedCount: Int,
    val skippedCount: Int
)

/**
 * Local-only store for stickers created in Wupp Sticker Studio.
 * Encodes 512x512 WebP assets with transparency and stores metadata locally with zero network traffic.
 */
class CustomStickerStore private constructor(private val appContext: Context) {
    private val stickersDir: File
        get() = EagerMediaVault.customStickersDir(appContext)
    private val manifestFile: File
        get() = File(stickersDir, "manifest.json")

    private val _stickers = MutableStateFlow<List<CustomStickerItem>>(emptyList())
    val stickers: StateFlow<List<CustomStickerItem>> = _stickers.asStateFlow()

    init {
        refresh()
    }

    fun reloadForActiveAccount() {
        refresh()
    }

    fun refresh() {
        val loaded = loadManifest()
            .filter { File(it.filePath).let { f -> f.exists() && f.length() > 0L } }
            .map { item ->
                if (item.soundPath.isNotBlank() && !File(item.soundPath).let { f -> f.exists() && f.length() > 0L }) {
                    item.copy(soundPath = "", soundMimeType = "", soundDurationSec = 0)
                } else {
                    item
                }
            }
        val knownPaths = loaded.mapTo(HashSet()) { it.filePath }
        val discovered = stickersDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("webp", ignoreCase = true) && !knownPaths.contains(it.absolutePath) }
            ?.map { f ->
                CustomStickerItem(
                    id = f.nameWithoutExtension,
                    label = "Studio Sticker",
                    filePath = f.absolutePath,
                    createdAt = f.lastModified()
                )
            }
            .orEmpty()
        val merged = (loaded + discovered).sortedByDescending { it.createdAt }
        _stickers.value = merged
    }

    fun saveStickerBitmap(
        bitmap: Bitmap,
        label: String = "My Sticker",
        soundUri: Uri? = null
    ): Result<CustomStickerItem> =
        runCatching {
            val dir = stickersDir
            if (!dir.exists()) dir.mkdirs()
            val scaled = if (bitmap.width == 512 && bitmap.height == 512) {
                bitmap
            } else {
                Bitmap.createScaledBitmap(bitmap, 512, 512, true)
            }
            val now = System.currentTimeMillis()
            val id = "studio_$now"
            val outFile = File(dir, "$id.webp")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            FileOutputStream(outFile).use { out ->
                scaled.compress(format, 90, out)
            }
            if (scaled !== bitmap) scaled.recycle()

            val soundInfo = soundUri?.let { copySoundUriToStickersDir(id, it) }
            val item = CustomStickerItem(
                id = id,
                label = label.trim().ifBlank { "My Sticker" }.take(32),
                filePath = outFile.absolutePath,
                createdAt = now,
                soundPath = soundInfo?.first.orEmpty(),
                soundMimeType = soundInfo?.second.orEmpty(),
                soundDurationSec = soundInfo?.third ?: 0
            )
            val updated = listOf(item) + _stickers.value.filterNot { it.id == id }
            saveManifest(updated)
            _stickers.value = updated
            item
        }

    fun deleteSticker(id: String): Boolean {
        val target = _stickers.value.firstOrNull { it.id == id } ?: return false
        runCatching { File(target.filePath).delete() }
        if (target.soundPath.isNotBlank()) {
            runCatching { File(target.soundPath).delete() }
        }
        val updated = _stickers.value.filterNot { it.id == id }
        saveManifest(updated)
        _stickers.value = updated
        return true
    }

    private fun copySoundUriToStickersDir(id: String, soundUri: Uri): Triple<String, String, Int> {
        val dir = stickersDir
        if (!dir.exists()) dir.mkdirs()
        val resolver = appContext.contentResolver
        val rawMime = resolver.getType(soundUri).orEmpty().trim()
        val displayName = resolveDisplayName(soundUri)
        val (ext, mime) = resolveAudioExtensionAndMime(rawMime, displayName)
        val dest = File(dir, "${id}_sound.$ext")
        resolver.openInputStream(soundUri)?.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out) }
        } ?: error("Unable to open sticker sound URI")
        require(dest.exists() && dest.length() > 0L) { "Empty sticker sound file" }
        val durationSec = probeAudioDurationSec(dest)
        return Triple(dest.absolutePath, mime, durationSec)
    }

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "file") return File(uri.path.orEmpty()).name
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun resolveAudioExtensionAndMime(rawMime: String, displayName: String): Pair<String, String> {
        val lowerMime = rawMime.lowercase()
        val nameExt = displayName.substringAfterLast('.', "").lowercase()
        val ext = when {
            lowerMime.contains("mpeg") || lowerMime.contains("mp3") -> "mp3"
            lowerMime.contains("ogg") || lowerMime.contains("opus") -> "ogg"
            lowerMime.contains("wav") -> "wav"
            lowerMime.contains("mp4") || lowerMime.contains("m4a") -> "m4a"
            lowerMime.contains("aac") -> "aac"
            lowerMime.contains("flac") -> "flac"
            lowerMime.contains("amr") -> "amr"
            nameExt in setOf("mp3", "ogg", "opus", "wav", "m4a", "aac", "flac", "amr") ->
                if (nameExt == "opus") "ogg" else nameExt
            else -> "ogg"
        }
        val mime = if (rawMime.startsWith("audio/", ignoreCase = true)) {
            rawMime
        } else {
            mimeForExtension(ext)
        }
        return ext to mime
    }

    fun importWebpStickersFromTreeUri(treeUri: Uri): Result<StickerImportSummary> =
        runCatching {
            val resolver = appContext.contentResolver
            val dir = stickersDir
            if (!dir.exists()) dir.mkdirs()

            val webpDocs = ArrayList<Pair<Uri, String>>()
            fun walkTree(docId: String, depth: Int) {
                if (webpDocs.size >= MAX_WHATSAPP_STICKER_IMPORT || depth > 2) return
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                resolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext() && webpDocs.size < MAX_WHATSAPP_STICKER_IMPORT) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (childId.isBlank()) continue
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (name.equals("WhatsApp Stickers", ignoreCase = true) ||
                                name.equals("Media", ignoreCase = true) ||
                                name.equals("WhatsApp", ignoreCase = true)
                            ) {
                                walkTree(childId, depth + 1)
                            }
                        } else if (mime.equals("image/webp", ignoreCase = true) ||
                            name.endsWith(".webp", ignoreCase = true)
                        ) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            webpDocs.add(docUri to name)
                        }
                    }
                }
            }

            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            walkTree(rootDocId, 0)

            val staged = ArrayList<File>(webpDocs.size)
            val tmpDir = File(appContext.cacheDir, "wa_sticker_import_${System.currentTimeMillis()}").apply { mkdirs() }
            return@runCatching try {
                webpDocs.forEachIndexed { idx, (docUri, displayName) ->
                    val safeName = displayName.substringAfterLast('/')
                        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                        .ifBlank { "sticker_$idx.webp" }
                    val tmpFile = File(tmpDir, safeName.let { if (it.endsWith(".webp", true)) it else "$it.webp" })
                    resolver.openInputStream(docUri)?.use { input ->
                        FileOutputStream(tmpFile).use { output -> input.copyTo(output) }
                    }
                    if (tmpFile.exists() && tmpFile.length() > 0L) {
                        staged.add(tmpFile)
                    }
                }
                val (updated, summary) = importWebpFilesToDir(dir, staged, _stickers.value)
                if (summary.importedCount > 0) {
                    saveManifest(updated)
                    _stickers.value = updated
                }
                summary
            } finally {
                tmpDir.deleteRecursively()
            }
        }

    private fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "amr" -> "audio/amr"
        else -> "audio/ogg; codecs=opus"
    }

    private fun probeAudioDurationSec(file: File): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms > 0L) ((ms + 500L) / 1000L).toInt().coerceAtLeast(1) else 0
        } catch (_: Throwable) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadManifest(): List<CustomStickerItem> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val path = obj.optString("filePath").trim()
                    if (id.isNotBlank() && path.isNotBlank()) {
                        add(
                            CustomStickerItem(
                                id = id,
                                label = obj.optString("label", "My Sticker"),
                                filePath = path,
                                createdAt = obj.optLong("createdAt", 0L),
                                soundPath = obj.optString("soundPath", ""),
                                soundMimeType = obj.optString("soundMimeType", ""),
                                soundDurationSec = obj.optInt("soundDurationSec", 0)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(items: List<CustomStickerItem>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("label", item.label)
                        put("filePath", item.filePath)
                        put("createdAt", item.createdAt)
                        put("soundPath", item.soundPath)
                        put("soundMimeType", item.soundMimeType)
                        put("soundDurationSec", item.soundDurationSec)
                    }
                )
            }
            manifestFile.writeText(arr.toString())
        }
    }

    companion object {
        const val PACK_NAME = "My Stickers"
        private const val MAX_WHATSAPP_STICKER_IMPORT = 500

        fun whatsAppStickersInitialTreeUri(): Uri =
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers"
            )

        internal fun importWebpFilesToDir(
            stickersDir: File,
            sourceFiles: List<File>,
            existingItems: List<CustomStickerItem>
        ): Pair<List<CustomStickerItem>, StickerImportSummary> {
            if (!stickersDir.exists()) stickersDir.mkdirs()
            val existingIds = existingItems.mapTo(HashSet()) { it.id }
            val existingHashes = existingItems.mapNotNullTo(HashSet()) { item ->
                val f = File(item.filePath)
                if (f.exists() && f.length() > 0L) {
                    runCatching { EagerMediaVault.computeSha256(f).take(12) }.getOrNull()
                } else null
            }
            val added = ArrayList<CustomStickerItem>()
            var skipped = 0
            val baseNow = System.currentTimeMillis()
            sourceFiles.forEachIndexed { idx, src ->
                if (!src.exists() || !src.isFile || src.length() <= 0L || !src.extension.equals("webp", ignoreCase = true)) {
                    return@forEachIndexed
                }
                val shortHash = runCatching { EagerMediaVault.computeSha256(src).take(12) }.getOrNull()
                    ?.takeIf { it.length == 12 } ?: return@forEachIndexed
                val itemId = "wa_import_$shortHash"
                val dest = File(stickersDir, "$itemId.webp")
                if (itemId in existingIds || shortHash in existingHashes || (dest.exists() && dest.length() > 0L)) {
                    skipped++
                    return@forEachIndexed
                }
                val copied = runCatching {
                    src.copyTo(dest, overwrite = true)
                    true
                }.getOrDefault(false)
                if (!copied) return@forEachIndexed
                existingIds.add(itemId)
                existingHashes.add(shortHash)
                added.add(
                    CustomStickerItem(
                        id = itemId,
                        label = "WhatsApp Sticker",
                        filePath = dest.absolutePath,
                        createdAt = baseNow - idx
                    )
                )
            }
            val merged = (added + existingItems).sortedByDescending { it.createdAt }
            return merged to StickerImportSummary(importedCount = added.size, skippedCount = skipped)
        }

        @Volatile
        private var instance: CustomStickerStore? = null

        fun getInstance(context: Context): CustomStickerStore {
            return instance ?: synchronized(this) {
                instance ?: CustomStickerStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
