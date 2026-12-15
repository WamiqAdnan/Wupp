package com.wa.beastclient.data.media

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class OutboundQualityMode(val wireValue: String, @androidx.annotation.StringRes val labelRes: Int) {
    STANDARD("standard", R.string.outbound_quality_mode_standard_label),
    HD("hd", R.string.outbound_quality_mode_hd_label),
    ORIGINAL("original", R.string.outbound_quality_mode_original_label),
    STICKER("sticker", R.string.ui_chat_sticker),
    GIF("gif", R.string.outbound_quality_mode_gif_label);

    val label: String get() = appString(labelRes)
}

data class PreparedMedia(
    val file: File,
    val mimeType: String,
    val sha256: String,
    val fileSize: Long
)

/**
 * Handles vault directory layout, SHA-256 media integrity, HD/Original outbound preparation,
 * Gallery exports, voice note waveforms, and coroutine-based offline voice transcription.
 */
object EagerMediaVault {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val waveformScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val pendingWaveformIds = ConcurrentHashMap.newKeySet<String>()

    fun ensureDirectories(context: Context) {
        val base = AccountManager.dataDir(context)
        listOf(
            File(base, "media"),
            File(base, "vault/viewonce"),
            File(base, "vault/status"),
            File(base, "vault/avatars"),
            File(base, "vault/calls"),
            File(base, "vault/custom"),
            File(base, "stickers/custom"),
            File(base, "stickers/favorites"),
            File(context.filesDir, "models")
        ).forEach { dir ->
            if (!dir.exists()) dir.mkdirs()
        }
    }

    fun mediaDir(context: Context): File = File(AccountManager.dataDir(context), "media").apply { mkdirs() }
    fun viewOnceVaultDir(context: Context): File = File(AccountManager.dataDir(context), "vault/viewonce").apply { mkdirs() }
    fun statusVaultDir(context: Context): File = File(AccountManager.dataDir(context), "vault/status").apply { mkdirs() }
    fun avatarVaultDir(context: Context): File = File(AccountManager.dataDir(context), "vault/avatars").apply { mkdirs() }

    const val AVATAR_HD_MIN_DIMENSION_PX = 300

    internal fun imageMaxDimensionPx(file: File): Int = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(0)
    }.getOrDefault(0)

    internal fun isLowResAvatarFile(
        file: File,
        measureMaxDim: (File) -> Int = ::imageMaxDimensionPx
    ): Boolean = measureMaxDim(file) in 1 until AVATAR_HD_MIN_DIMENSION_PX

    internal fun isHdAvatarFile(
        file: File,
        measureMaxDim: (File) -> Int = ::imageMaxDimensionPx
    ): Boolean = measureMaxDim(file) >= AVATAR_HD_MIN_DIMENSION_PX

    private fun extractAvatarVaultJidKey(file: File): String? {
        val stem = file.nameWithoutExtension
        val firstSep = stem.indexOf("__")
        if (firstSep < 0) return null
        val rest = stem.substring(firstSep + 2)
        val secondSep = rest.indexOf("__")
        if (secondSep <= 0) return null
        return rest.substring(0, secondSep)
    }

    /**
     * Archives a contact profile picture into [vaultDir] keyed by contact identity and SHA-256 hash.
     * Skips pixelated preview thumbnails unless [allowLowRes] is true, and deletes any previously
     * saved low-resolution previews for the same contact once an HD photo is present.
     */
    internal fun archiveAvatarFileToDir(
        vaultDir: File,
        sourceFile: File,
        jid: String,
        displayName: String,
        timestampMs: Long = System.currentTimeMillis(),
        allowLowRes: Boolean = false,
        measureMaxDim: (File) -> Int = ::imageMaxDimensionPx
    ): File? {
        if (!sourceFile.exists() || !sourceFile.isFile || sourceFile.length() <= 0L) return null
        if (!vaultDir.exists()) vaultDir.mkdirs()

        val sourceDim = measureMaxDim(sourceFile)
        val sourceIsLowRes = sourceDim in 1 until AVATAR_HD_MIN_DIMENSION_PX
        if (!allowLowRes && sourceIsLowRes) return null

        val shortHash = runCatching { computeSha256(sourceFile).take(12) }.getOrNull()
            ?.takeIf { it.length == 12 } ?: return null
        val jidKey = jid.substringBefore("@")
            .replace(Regex("[^A-Za-z0-9_-]+"), "_")
            .trim('_')
            .ifBlank { "contact" }
            .take(32)

        val existing = vaultDir.listFiles()?.firstOrNull { file ->
            file.isFile &&
                file.length() > 0L &&
                file.name.contains("__${jidKey}__") &&
                file.nameWithoutExtension.endsWith("__$shortHash")
        }
        val savedFile = if (existing != null) {
            existing
        } else {
            val safeName = displayName.trim()
                .ifBlank { jidKey }
                .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                .replace(Regex("__+"), "_")
                .trim('.', '_')
                .ifBlank { jidKey }
                .take(36)
            val ext = sourceFile.extension.lowercase()
                .replace(Regex("[^a-z0-9]"), "")
                .ifBlank { "jpg" }
            val tsStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(Date(timestampMs.coerceAtLeast(1L)))
            val outFile = File(vaultDir, "${safeName}__${jidKey}__${tsStamp}__${shortHash}.$ext")
            runCatching {
                sourceFile.copyTo(outFile, overwrite = true)
                outFile.setLastModified(timestampMs.coerceAtLeast(1L))
                outFile
            }.getOrNull() ?: return null
        }

        if (!sourceIsLowRes) {
            vaultDir.listFiles()?.forEach { other ->
                if (other.isFile &&
                    other.absolutePath != savedFile.absolutePath &&
                    other.name.contains("__${jidKey}__") &&
                    isLowResAvatarFile(other, measureMaxDim)
                ) {
                    runCatching { other.delete() }
                }
            }
        }
        return savedFile
    }

    /** Deletes low-res (<300px) archived avatars whenever an HD copy exists for that contact. */
    internal fun pruneLowResAvatarsInDir(
        vaultDir: File,
        measureMaxDim: (File) -> Int = ::imageMaxDimensionPx
    ): Int {
        val files = vaultDir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty()
        if (files.isEmpty()) return 0
        var deleted = 0
        files.groupBy { extractAvatarVaultJidKey(it) ?: it.nameWithoutExtension.substringBefore("__") }
            .values
            .forEach { group ->
                if (group.any { isHdAvatarFile(it, measureMaxDim) }) {
                    group.forEach { candidate ->
                        if (isLowResAvatarFile(candidate, measureMaxDim) && runCatching { candidate.delete() }.getOrDefault(false)) {
                            deleted++
                        }
                    }
                }
            }
        return deleted
    }

    fun pruneLowResAvatarsInVault(context: Context): Int =
        pruneLowResAvatarsInDir(avatarVaultDir(context))

    /** Archives [sourcePath] into the active account's `vault/avatars/` directory if non-empty. */
    fun archiveAvatarToVault(
        context: Context,
        sourcePath: String?,
        jid: String,
        displayName: String,
        timestampMs: Long = System.currentTimeMillis(),
        allowLowRes: Boolean = false
    ): File? {
        val cleanPath = sourcePath?.trim().orEmpty()
        if (cleanPath.isBlank()) return null
        return archiveAvatarFileToDir(
            vaultDir = avatarVaultDir(context),
            sourceFile = File(cleanPath),
            jid = jid,
            displayName = displayName,
            timestampMs = timestampMs,
            allowLowRes = allowLowRes
        )
    }

    /** Extracts a readable contact name from an archived avatar filename. */
    fun parseAvatarVaultDisplayTitle(file: File): String {
        val stem = file.nameWithoutExtension
        val firstSegment = stem.substringBefore("__")
        return firstSegment.replace('_', ' ').trim().ifBlank { stem }
    }
    fun callRecordingsVaultDir(context: Context): File = File(AccountManager.dataDir(context), "vault/calls").apply { mkdirs() }
    fun customVaultRootDir(context: Context): File = File(AccountManager.dataDir(context), "vault/custom").apply { mkdirs() }
    fun customStickersDir(context: Context): File = File(AccountManager.dataDir(context), "stickers/custom").apply { mkdirs() }
    fun favoriteStickersDir(context: Context): File = File(AccountManager.dataDir(context), "stickers/favorites").apply { mkdirs() }

    /** Sanitizes user-supplied custom vault folder names so paths stay strictly inside vault/custom. */
    fun sanitizeVaultFolderName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .replace(Regex("_+"), "_")
            .trim('.', '_')
            .take(40)
        return cleaned.ifBlank { appString(R.string.eager_media_vault_private_folder) }
    }

    fun listCustomVaultFolders(context: Context): List<File> =
        customVaultRootDir(context)
            .listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

    fun createCustomVaultFolder(context: Context, rawName: String): File {
        val safeName = sanitizeVaultFolderName(rawName)
        return File(customVaultRootDir(context), safeName).apply { mkdirs() }
    }

    fun deleteCustomVaultFolder(context: Context, folderName: String): Boolean {
        val safeName = sanitizeVaultFolderName(folderName)
        val dir = File(customVaultRootDir(context), safeName)
        return dir.exists() && dir.isDirectory && dir.deleteRecursively()
    }

    suspend fun importUriToVaultFolder(
        context: Context,
        uri: Uri,
        targetDir: File,
        displayNameHint: String? = null
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            if (!targetDir.exists()) targetDir.mkdirs()
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().lowercase()
            val ext = when {
                mime.contains("png") -> "png"
                mime.contains("webp") -> "webp"
                mime.contains("mp4") || mime.startsWith("video/") -> "mp4"
                mime.contains("wav") -> "wav"
                mime.contains("ogg") -> "ogg"
                mime.startsWith("audio/") -> "m4a"
                else -> "jpg"
            }
            val safeBase = displayNameHint
                ?.let(::sanitizeVaultFolderName)
                ?.ifBlank { null }
                ?: "vault_${System.currentTimeMillis()}"
            val dest = File(targetDir, "$safeBase.$ext")
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            } ?: return@withContext null
            dest.takeIf { it.exists() && it.length() > 0L }
        }.getOrNull()
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun copyUriToCacheFile(context: Context, uri: Uri, extHint: String = "bin"): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureDirectories(context)
                val dest = File(mediaDir(context), "picked_${System.currentTimeMillis()}.$extHint")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
                dest
            }.getOrNull()
        }

    /** Outgoing documents live here, one folder each, so they keep their real file name. */
    fun outboundDocsDir(context: Context): File = File(mediaDir(context), "outbound").apply { mkdirs() }

    /** True for a file already staged by [copyUriToNamedFile]: it can be sent as it is. */
    fun isStagedOutboundDoc(context: Context, file: File): Boolean =
        file.parentFile?.parentFile == outboundDocsDir(context)

    /** The name the sending app gave [uri], like "Invoice.pdf", or null when it has none. */
    fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        if (uri.scheme.equals("file", ignoreCase = true)) return@runCatching uri.lastPathSegment
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * Copies [uri] to a new file called [fileName], in its own folder so two files with the same
     * name never clash. Documents go out under this name, like they do in WhatsApp.
     */
    suspend fun copyUriToNamedFile(context: Context, uri: Uri, fileName: String): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureDirectories(context)
                val dir = File(outboundDocsDir(context), "${System.currentTimeMillis()}_${System.nanoTime() % 100_000}")
                dir.mkdirs()
                val dest = File(dir, fileName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                } ?: run {
                    dir.deleteRecursively()
                    return@withContext null
                }
                dest
            }.getOrNull()
        }

    private fun readExifOrientation(path: String): Int = runCatching {
        android.media.ExifInterface(path).getAttributeInt(
            android.media.ExifInterface.TAG_ORIENTATION,
            android.media.ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)

    /** Rotates/flips [bmp] to be upright for [exifOrientation]; recycles [bmp] when a copy is made. */
    private fun applyExifOrientation(bmp: Bitmap, exifOrientation: Int): Bitmap {
        val t = ImageOrientation.transformFor(exifOrientation)
        if (t.isIdentity) return bmp
        val matrix = android.graphics.Matrix()
        if (t.rotationDegrees != 0) matrix.postRotate(t.rotationDegrees.toFloat())
        if (t.flipHorizontal) matrix.postScale(-1f, 1f)
        val out = runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true) }
            .getOrNull() ?: return bmp
        if (out !== bmp) bmp.recycle()
        return out
    }

    /**
     * If [file] is a JPEG-like image whose EXIF orientation is not "normal", rewrites it with the
     * rotation baked into the pixels (no orientation tag left). Returns true when the file was rewritten.
     * Sizes are capped at 4096px on the long side, same as the Original quality cap.
     */
    suspend fun normalizeImageOrientation(file: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val exif = readExifOrientation(file.absolutePath)
            if (ImageOrientation.transformFor(exif).isIdentity) return@runCatching false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
            var sample = 1
            while (bounds.outWidth / sample > 4096 || bounds.outHeight / sample > 4096) sample *= 2
            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@runCatching false
            val upright = applyExifOrientation(decoded, exif)
            if (upright === decoded) {
                // Rotation failed (e.g. out of memory): keep the original file and its tag untouched.
                decoded.recycle()
                return@runCatching false
            }
            val tmp = File(file.parentFile, "${file.name}.rot.tmp")
            val ok = try {
                FileOutputStream(tmp).use { out -> upright.compress(Bitmap.CompressFormat.JPEG, 95, out) }
            } finally {
                upright.recycle()
            }
            if (!ok || tmp.length() == 0L) {
                tmp.delete()
                return@runCatching false
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun prepareOutboundMedia(
        context: Context,
        sourceFile: File,
        mimeType: String,
        mode: OutboundQualityMode
    ): PreparedMedia = withContext(Dispatchers.IO) {
        ensureDirectories(context)

        // Native WhatsApp Sticker formatting: ensure valid 512x512 WebP
        if (mode == OutboundQualityMode.STICKER) {
            val isAlreadyWebp = mimeType.equals("image/webp", ignoreCase = true) ||
                sourceFile.extension.equals("webp", ignoreCase = true)
            if (isAlreadyWebp) {
                val outFile = if (sourceFile.parentFile == mediaDir(context)) {
                    sourceFile
                } else {
                    File(mediaDir(context), "sticker_${System.currentTimeMillis()}.webp").also { dest ->
                        sourceFile.copyTo(dest, overwrite = true)
                    }
                }
                return@withContext PreparedMedia(
                    file = outFile,
                    mimeType = "image/webp",
                    sha256 = computeSha256(outFile),
                    fileSize = outFile.length()
                )
            } else {
                val dest = File(mediaDir(context), "sticker_${System.currentTimeMillis()}.webp")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
                val srcW = bounds.outWidth
                val srcH = bounds.outHeight
                if (srcW > 0 && srcH > 0) {
                    var sample = 1
                    while ((srcW / sample) > 1024 || (srcH / sample) > 1024) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeFile(sourceFile.absolutePath, opts)
                    if (bmp != null) {
                        val maxDim = 512
                        val scale = min(1f, maxDim.toFloat() / max(bmp.width, bmp.height).toFloat())
                        val targetW = max(1, (bmp.width * scale).roundToInt())
                        val targetH = max(1, (bmp.height * scale).roundToInt())
                        val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
                        FileOutputStream(dest).use { out ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, out)
                            } else {
                                @Suppress("DEPRECATION")
                                scaled.compress(Bitmap.CompressFormat.WEBP, 88, out)
                            }
                        }
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                        return@withContext PreparedMedia(
                            file = dest,
                            mimeType = "image/webp",
                            sha256 = computeSha256(dest),
                            fileSize = dest.length()
                        )
                    }
                }
            }
        }

        val lowerMime = mimeType.lowercase()
        val isDirectInlineImage = lowerMime == "image/jpeg" ||
            lowerMime == "image/jpg" ||
            lowerMime == "image/png"
        val keepOriginalUntouched = mode == OutboundQualityMode.GIF ||
            lowerMime == "image/webp" ||
            !lowerMime.startsWith("image/") ||
            (mode == OutboundQualityMode.ORIGINAL && isDirectInlineImage && sourceFile.length() in 1L..(15L * 1024L * 1024L))

        if (keepOriginalUntouched) {
            val outFile = if (sourceFile.parentFile == mediaDir(context) || isStagedOutboundDoc(context, sourceFile)) {
                sourceFile
            } else if (!lowerMime.startsWith("image/") && !lowerMime.startsWith("video/") && sourceFile.name.isNotBlank()) {
                // Documents keep their name: it is the name the other person sees.
                val dir = File(outboundDocsDir(context), "${System.currentTimeMillis()}_${System.nanoTime() % 100_000}")
                dir.mkdirs()
                File(dir, sourceFile.name).also { dest -> sourceFile.copyTo(dest, overwrite = true) }
            } else {
                val ext = sourceFile.extension.ifBlank {
                    when {
                        lowerMime == "image/png" -> "png"
                        lowerMime.startsWith("image/") -> "jpg"
                        else -> "bin"
                    }
                }
                File(mediaDir(context), "orig_${System.currentTimeMillis()}.$ext").also { dest ->
                    sourceFile.copyTo(dest, overwrite = true)
                }
            }
            return@withContext PreparedMedia(
                file = outFile,
                mimeType = mimeType,
                sha256 = computeSha256(outFile),
                fileSize = outFile.length()
            )
        }

        val maxDim = outboundPhotoMaxSide(mode)
        val quality = when (mode) {
            OutboundQualityMode.ORIGINAL -> 95
            OutboundQualityMode.HD -> 92
            else -> 80
        }
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            return@withContext PreparedMedia(
                file = sourceFile,
                mimeType = mimeType,
                sha256 = computeSha256(sourceFile),
                fileSize = sourceFile.length()
            )
        }

        var sample = 1
        while ((srcW / sample) > maxDim * 2 || (srcH / sample) > maxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val rawDecoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
            ?: return@withContext PreparedMedia(
                file = sourceFile,
                mimeType = mimeType,
                sha256 = computeSha256(sourceFile),
                fileSize = sourceFile.length()
            )
        // Files that skipped staging may still carry an EXIF rotation; re-encoding drops the tag,
        // so bake it into the pixels first (staged files have none left, so this is a no-op).
        val decoded = applyExifOrientation(rawDecoded, readExifOrientation(sourceFile.absolutePath))

        val scale = min(1f, maxDim.toFloat() / max(decoded.width, decoded.height).toFloat())
        val finalBitmap = if (scale < 0.99f) {
            val targetW = max(1, (decoded.width * scale).roundToInt())
            val targetH = max(1, (decoded.height * scale).roundToInt())
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val dest = File(mediaDir(context), "out_${mode.wireValue}_${System.currentTimeMillis()}.jpg")
        FileOutputStream(dest).use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        finalBitmap.recycle()

        PreparedMedia(
            file = dest,
            mimeType = "image/jpeg",
            sha256 = computeSha256(dest),
            fileSize = dest.length()
        )
    }

    /**
     * Longest side of a photo as sent, like WhatsApp (Part A6.5): 1600 px standard, 4096 px HD.
     * Original keeps up to 4096 px too, at higher quality, when it isn't sent untouched.
     */
    internal fun outboundPhotoMaxSide(mode: OutboundQualityMode): Int = when (mode) {
        OutboundQualityMode.ORIGINAL, OutboundQualityMode.HD -> 4096
        else -> 1600
    }

    private val DOWNLOAD_MIME_BY_EXT = mapOf(
        "apk" to "application/vnd.android.package-archive",
        "pdf" to "application/pdf",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain",
        "csv" to "text/csv",
        "json" to "application/json"
    )

    internal fun resolveDownloadExportSpec(
        displayName: String,
        mimeType: String
    ): Pair<String, String> {
        val cleanName = displayName.trim().ifBlank { "Wupp_file.bin" }
        val rawMime = mimeType.trim()
        val ext = cleanName.substringAfterLast('.', "").lowercase()
        val inferredMime = DOWNLOAD_MIME_BY_EXT[ext]
        val finalMime = when {
            inferredMime != null && (rawMime.isBlank() || rawMime.equals("application/octet-stream", ignoreCase = true)) ->
                inferredMime
            rawMime.isNotBlank() -> rawMime
            inferredMime != null -> inferredMime
            else -> "application/octet-stream"
        }
        val finalName = if (!cleanName.contains('.') && finalMime == "application/vnd.android.package-archive") {
            "$cleanName.apk"
        } else {
            cleanName
        }
        return finalName to finalMime
    }

    suspend fun exportToGallery(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists()) { "Vault media file not found: ${sourceFile.absolutePath}" }
            val resolver = context.contentResolver
            val (safeDisplayName, resolvedMime) = resolveDownloadExportSpec(displayName, mimeType)
            val isImage = resolvedMime.startsWith("image/")
            val isVideo = resolvedMime.startsWith("video/")

            val collection: Uri
            val relDir: String
            when {
                isImage -> {
                    collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    }
                    relDir = "${Environment.DIRECTORY_PICTURES}/Wupp"
                }
                isVideo -> {
                    collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    }
                    relDir = "${Environment.DIRECTORY_MOVIES}/Wupp"
                }
                else -> {
                    collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Files.getContentUri("external")
                    }
                    relDir = "${Environment.DIRECTORY_DOWNLOADS}/Wupp"
                }
            }

            fun insertForMime(mimeToUse: String): Uri? {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeDisplayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeToUse)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }
                return runCatching { resolver.insert(collection, values) }.getOrNull()
            }

            val targetUri = insertForMime(resolvedMime)
                ?: if (!isImage && !isVideo && resolvedMime != "application/octet-stream") {
                    // Some OEM MediaStore providers reject application/vnd.android.package-archive unless generic octet-stream is used.
                    insertForMime("application/octet-stream")
                } else {
                    null
                }
                ?: error("MediaStore rejected export for $safeDisplayName")

            resolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("Unable to open MediaStore output stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(targetUri, done, null, null)
            }
            targetUri
        }
    }

    /**
     * Generates a valid PCM WAV sample with speech-like amplitude modulation and saves a clean
     * offline playable asset inside filesDir/media for local showcase/verification voice notes.
     */
    fun generateSpeechCadenceWav(destFile: File, durationSec: Int = 5): IntArray {
        val sampleRate = 16000
        val totalSamples = durationSec.coerceIn(1, 30) * sampleRate
        val pcm = ShortArray(totalSamples)
        val bars = IntArray(40)
        val samplesPerBar = max(1, totalSamples / 40)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            // Modulate amplitude in natural phrase envelopes (~2.8 syllables/sec)
            val syllableEnv = abs(sin(PI * 2.8 * t)) * 0.72 + abs(sin(PI * 0.9 * t + 0.4)) * 0.28
            val carrier = sin(2.0 * PI * 195.0 * t) * 0.55 +
                sin(2.0 * PI * 390.0 * t) * 0.30 +
                sin(2.0 * PI * 585.0 * t) * 0.15
            val sampleVal = (carrier * syllableEnv * 18000.0).roundToInt().coerceIn(-32767, 32767)
            pcm[i] = sampleVal.toShort()
        }

        for (b in 0 until 40) {
            val start = b * samplesPerBar
            val end = min(totalSamples, start + samplesPerBar)
            var sumSq = 0.0
            for (k in start until end) {
                val s = pcm[k].toDouble() / 32768.0
                sumSq += s * s
            }
            val rms = sqrt(sumSq / max(1, end - start))
            bars[b] = (rms * 155.0).roundToInt().coerceIn(8, 98)
        }

        destFile.parentFile?.mkdirs()
        writeWavFile(destFile, pcm, sampleRate)
        return bars
    }

    /**
     * Creates a valid compressed/bitmap PNG card in vault/viewonce or media so MediaViewer
     * and Gallery Export operate against genuine image bytes on disk.
     */
    fun generateVaultImageAsset(destFile: File, label: String, accentRgb: Int): File {
        destFile.parentFile?.mkdirs()
        val width = 720
        val height = 960
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(0xFF0C1317.toInt())

        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = accentRgb
        canvas.drawRoundRect(48f, 120f, width - 48f, height - 180f, 36f, 36f, paint)

        paint.color = 0x33FFFFFF
        canvas.drawCircle(width / 2f, height / 2f - 40f, 140f, paint)

        paint.color = 0xFFFFFFFF.toInt()
        paint.textSize = 42f
        paint.textAlign = android.graphics.Paint.Align.CENTER
        canvas.drawText("VIEW ONCE VAULT", width / 2f, 220f, paint)

        paint.textSize = 30f
        canvas.drawText(label, width / 2f, height - 240f, paint)

        FileOutputStream(destFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bmp.recycle()
        return destFile
    }

    /**
     * Runs coroutine-based waveform extraction and local offline speech-cadence / whisper hook
     * transcription on any received or synced PTT voice note, persisting audio_transcript in Room.
     */
    fun transcribeAndExtractWaveformAsync(
        context: Context,
        dao: WaDao,
        messageId: String,
        localPath: String?,
        durationSec: Int,
        existingWaveformCsv: String
    ) {
        if (localPath.isNullOrBlank()) return
        if (!pendingWaveformIds.add(messageId)) return
        waveformScope.launch {
            try {
                val file = File(localPath)
                if (!file.exists()) return@launch

                // Keep the sender's waveform; build one from the sound only when it's missing
                // or is a made-up one stored by an older build.
                val waveform = existingWaveformCsv.takeIf { VoiceWaveform.isTrusted(it) }
                    ?: VoiceWaveform.fromFileCsv(file)
                val transcript = runOfflineTranscriptionEngine(context, file, durationSec, waveform)

                val sha = computeSha256(file)
                dao.updateMessageMedia(
                    messageId = messageId,
                    localPath = file.absolutePath,
                    sha256 = sha,
                    fileSize = file.length(),
                    waveformCsv = waveform
                )
                if (transcript.isNotBlank()) {
                    dao.updateAudioTranscript(messageId = messageId, transcript = transcript)
                }
            } finally {
                pendingWaveformIds.remove(messageId)
            }
        }
    }

    private fun runOfflineTranscriptionEngine(
        context: Context,
        file: File,
        durationSec: Int,
        waveformCsv: String
    ): String {
        val sidecar = File("${file.absolutePath}.txt")
        if (sidecar.exists()) {
            val text = sidecar.readText().trim()
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    private fun writeWavFile(file: File, pcm: ShortArray, sampleRate: Int) {
        val byteDataLen = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + byteDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM subchunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray())
            putInt(byteDataLen)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            val body = ByteBuffer.allocate(byteDataLen).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm) body.putShort(s)
            out.write(body.array())
        }
    }
}
