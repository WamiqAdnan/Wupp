package com.wa.beastclient.data.media

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class FavoriteStickerRecord(
    val key: String,
    val sha256: String,
    val filePath: String,
    val originalPath: String,
    val messageId: String,
    val addedAt: Long,
    val soundPath: String = "",
    val soundMimeType: String = "",
    val soundDurationSec: Int = 0
)

internal fun inferStickerAudioMimeType(filePath: String, fallback: String = "audio/ogg; codecs=opus"): String {
    val ext = File(filePath).extension.lowercase()
    return when (ext) {
        "ogg", "opus" -> "audio/ogg; codecs=opus"
        "mp3" -> "audio/mpeg"
        "m4a", "mp4", "aac" -> "audio/mp4"
        "wav" -> "audio/wav"
        else -> fallback.ifBlank { "audio/ogg; codecs=opus" }
    }
}

/**
 * Collects all non-blank lookup keys for a sticker so blank SHA-256 values never match falsely.
 */
internal fun collectStickerLookupKeys(
    sha256: String?,
    localPath: String?,
    messageId: String?,
    extraPaths: Collection<String> = emptyList()
): Set<String> = buildSet {
    sha256?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    localPath?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    messageId?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    extraPaths.forEach { raw ->
        raw.trim().takeIf { it.isNotEmpty() }?.let(::add)
    }
}

/** Download id the bridge gives a sticker favorited in the official app; must match `SYNCED_FAVORITE_PREFIX`. */
internal const val SYNCED_FAVORITE_PREFIX = "favsync_"

/** One sticker starred ([isFavorite]) or unstarred on the phone, from the bridge's `FAVORITE_STICKERS`. */
internal data class SyncedFavoriteSticker(
    val id: String,
    val sha256: String,
    val isFavorite: Boolean,
    val timestamp: Long
)

internal fun parseSyncedFavoriteStickers(json: JSONObject): List<SyncedFavoriteSticker> {
    val arr = json.optJSONArray("items") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").trim()
        val sha = o.optString("sha256").trim().lowercase()
        if (!id.startsWith(SYNCED_FAVORITE_PREFIX) || sha.length != 64) return@mapNotNull null
        SyncedFavoriteSticker(id, sha, o.optBoolean("isFavorite", false), o.optLong("timestamp", 0L))
    }
}

/**
 * Favorites after the phone's changes: a sticker starred there is added (waiting for its picture,
 * so with no file yet) unless it's already a favorite here; one unstarred there is dropped,
 * whichever device starred it. Returns the new list and the hashes that were dropped.
 */
internal fun applySyncedFavorites(
    current: List<FavoriteStickerRecord>,
    changes: List<SyncedFavoriteSticker>,
    now: Long
): Pair<List<FavoriteStickerRecord>, Set<String>> {
    var records = current
    val removed = mutableSetOf<String>()
    changes.forEach { change ->
        if (change.isFavorite) {
            removed.remove(change.sha256)
            val known = records.any { it.sha256.equals(change.sha256, ignoreCase = true) || it.messageId == change.id }
            if (!known) {
                records = listOf(
                    FavoriteStickerRecord(
                        key = change.sha256,
                        sha256 = change.sha256,
                        filePath = "",
                        originalPath = "",
                        messageId = change.id,
                        addedAt = change.timestamp.takeIf { it > 0L } ?: now
                    )
                ) + records
            }
        } else {
            val before = records.size
            records = records.filterNot { it.sha256.equals(change.sha256, ignoreCase = true) || it.messageId == change.id }
            if (records.size != before) removed.add(change.sha256)
        }
    }
    return records to removed
}

internal fun isStickerMatchedByFavoriteKeys(
    sha256: String?,
    localPath: String?,
    messageId: String?,
    favoriteKeys: Set<String>
): Boolean {
    if (favoriteKeys.isEmpty()) return false
    val keys = collectStickerLookupKeys(sha256, localPath, messageId)
    return keys.any { it in favoriteKeys }
}

/**
 * Manages locally favorited stickers with persistent SharedPreferences keys plus
 * account-scoped local copies in `stickers/favorites/` so favorited stickers remain
 * available even if chat history exceeds recent limits or original messages are cleared.
 */
class StickerFavoritesStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences
        get() = AccountManager.getScopedPreferences(appContext, "wupp_sticker_favorites")
    private val favoritesDir: File
        get() = EagerMediaVault.favoriteStickersDir(appContext)
    private val manifestFile: File
        get() = File(favoritesDir, "manifest.json")

    private val _records = MutableStateFlow<List<FavoriteStickerRecord>>(emptyList())
    val records: StateFlow<List<FavoriteStickerRecord>> = _records.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    init {
        reloadForActiveAccount()
    }

    fun reloadForActiveAccount() {
        val loadedRecords = loadManifest()
        val loadedKeys = loadFavoriteKeys()
        _records.value = loadedRecords
        _favorites.value = mergeKeys(loadedKeys, loadedRecords)
    }

    private fun loadFavoriteKeys(): Set<String> {
        val raw = prefs.getStringSet(KEY_FAVORITES, null) ?: emptySet()
        return raw.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
    }

    private fun mergeKeys(
        rawKeys: Set<String>,
        records: List<FavoriteStickerRecord>
    ): Set<String> = buildSet {
        rawKeys.forEach { k ->
            k.trim().takeIf { it.isNotEmpty() }?.let(::add)
        }
        records.forEach { rec ->
            addAll(
                collectStickerLookupKeys(
                    sha256 = rec.sha256,
                    localPath = rec.filePath,
                    messageId = rec.messageId,
                    extraPaths = listOf(rec.key, rec.originalPath)
                )
            )
        }
    }

    fun isFavorite(key: String): Boolean {
        val clean = key.trim()
        if (clean.isEmpty()) return false
        return _favorites.value.contains(clean)
    }

    fun toggleFavoriteSticker(
        sha256: String?,
        localPath: String?,
        messageId: String?,
        soundPath: String? = null,
        soundMimeType: String? = null,
        soundDurationSec: Int = 0
    ): Boolean {
        val cleanSha = sha256?.trim().orEmpty()
        val cleanPath = localPath?.trim().orEmpty()
        val cleanId = messageId?.trim().orEmpty()
        val cleanSoundPath = soundPath?.trim().orEmpty()
        val cleanSoundMime = soundMimeType?.trim().orEmpty()
        val candidateKeys = collectStickerLookupKeys(cleanSha, cleanPath, cleanId)
        if (candidateKeys.isEmpty()) return false

        val currentRecords = _records.value
        val matchingRecords = currentRecords.filter { rec ->
            val recKeys = collectStickerLookupKeys(
                sha256 = rec.sha256,
                localPath = rec.filePath,
                messageId = rec.messageId,
                extraPaths = listOf(rec.key, rec.originalPath)
            )
            recKeys.any { it in candidateKeys }
        }
        val alreadyFav = matchingRecords.isNotEmpty() || candidateKeys.any { it in _favorites.value }

        return if (alreadyFav) {
            val keysToRemove = candidateKeys.toMutableSet()
            matchingRecords.forEach { rec ->
                keysToRemove.addAll(
                    collectStickerLookupKeys(
                        sha256 = rec.sha256,
                        localPath = rec.filePath,
                        messageId = rec.messageId,
                        extraPaths = listOf(rec.key, rec.originalPath)
                    )
                )
                deleteManagedCopyIfOwned(rec.filePath)
                deleteManagedCopyIfOwned(rec.soundPath)
            }
            val nextRecords = currentRecords.filterNot { it in matchingRecords }
            val nextPrefsKeys = loadFavoriteKeys().filterNot { it in keysToRemove }.toSet()
            saveManifest(nextRecords)
            prefs.edit().putStringSet(KEY_FAVORITES, nextPrefsKeys).apply()
            _records.value = nextRecords
            _favorites.value = mergeKeys(nextPrefsKeys, nextRecords)
            false
        } else {
            val primaryKey = cleanSha.ifBlank { cleanPath.ifBlank { cleanId } }
            val persistedPath = persistStickerCopy(primaryKey, cleanPath)
            val persistedSoundPath = persistSoundCopy(primaryKey, cleanSoundPath)
            val resolvedSoundMime = if (persistedSoundPath.isNotBlank()) {
                cleanSoundMime.ifBlank { inferStickerAudioMimeType(persistedSoundPath) }
            } else {
                ""
            }
            val resolvedSha = cleanSha.ifBlank {
                persistedPath.takeIf { it.isNotBlank() }?.let { path ->
                    runCatching { EagerMediaVault.computeSha256(File(path)) }.getOrDefault("")
                }.orEmpty()
            }
            val newRecord = FavoriteStickerRecord(
                key = primaryKey,
                sha256 = resolvedSha,
                filePath = persistedPath.ifBlank { cleanPath },
                originalPath = cleanPath,
                messageId = cleanId,
                addedAt = System.currentTimeMillis(),
                soundPath = persistedSoundPath,
                soundMimeType = resolvedSoundMime,
                soundDurationSec = if (persistedSoundPath.isNotBlank()) soundDurationSec.coerceAtLeast(1) else soundDurationSec.coerceAtLeast(0)
            )
            val dedupedExisting = currentRecords.filterNot { rec ->
                (resolvedSha.isNotBlank() && rec.sha256 == resolvedSha) ||
                    (newRecord.filePath.isNotBlank() && rec.filePath == newRecord.filePath) ||
                    rec.key == primaryKey
            }
            val nextRecords = listOf(newRecord) + dedupedExisting
            val nextPrefsKeys = loadFavoriteKeys().toMutableSet().apply {
                add(primaryKey)
                if (resolvedSha.isNotBlank()) add(resolvedSha)
                if (cleanPath.isNotBlank()) add(cleanPath)
            }
            saveManifest(nextRecords)
            prefs.edit().putStringSet(KEY_FAVORITES, nextPrefsKeys).apply()
            _records.value = nextRecords
            _favorites.value = mergeKeys(nextPrefsKeys, nextRecords)
            true
        }
    }

    /** Applies stickers starred or unstarred in the official app. */
    @Synchronized
    internal fun applySynced(changes: List<SyncedFavoriteSticker>) {
        if (changes.isEmpty()) return
        val current = _records.value
        val (next, removedShas) = applySyncedFavorites(current, changes, System.currentTimeMillis())
        if (next == current) return
        current.filterNot { it in next }.forEach { deleteManagedCopyIfOwned(it.filePath) }
        val nextPrefsKeys = loadFavoriteKeys().filterNot { it in removedShas }.toSet()
        saveManifest(next)
        prefs.edit().putStringSet(KEY_FAVORITES, nextPrefsKeys).apply()
        _records.value = next
        _favorites.value = mergeKeys(nextPrefsKeys, next)
    }

    /** Favorites from the phone whose picture isn't on this phone yet. */
    fun syncedWaitingForPicture(): List<String> = _records.value
        .filter { it.messageId.startsWith(SYNCED_FAVORITE_PREFIX) }
        .filter { rec -> rec.filePath.isBlank() || !File(rec.filePath).let { it.exists() && it.length() > 0L } }
        .map { it.messageId }

    /** Stores the downloaded picture of a favorite from the phone. */
    @Synchronized
    fun attachSyncedPicture(id: String, downloadedPath: String) {
        val current = _records.value
        val rec = current.firstOrNull { it.messageId == id } ?: return
        val kept = persistStickerCopy(rec.key, downloadedPath).ifBlank { return }
        val next = current.map { if (it.messageId == id) it.copy(filePath = kept, originalPath = downloadedPath) else it }
        saveManifest(next)
        _records.value = next
        _favorites.value = mergeKeys(loadFavoriteKeys(), next)
    }

    fun addFavorite(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        val nextPrefsKeys = loadFavoriteKeys().toMutableSet()
        if (nextPrefsKeys.add(clean)) {
            prefs.edit().putStringSet(KEY_FAVORITES, nextPrefsKeys).apply()
        }
        _favorites.value = mergeKeys(nextPrefsKeys, _records.value)
    }

    fun removeFavorite(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        val currentRecords = _records.value
        val matchingRecords = currentRecords.filter { rec ->
            clean == rec.key || clean == rec.sha256 || clean == rec.filePath ||
                clean == rec.originalPath || clean == rec.messageId
        }
        val keysToRemove = mutableSetOf(clean)
        matchingRecords.forEach { rec ->
            keysToRemove.addAll(
                collectStickerLookupKeys(
                    sha256 = rec.sha256,
                    localPath = rec.filePath,
                    messageId = rec.messageId,
                    extraPaths = listOf(rec.key, rec.originalPath)
                )
            )
                deleteManagedCopyIfOwned(rec.filePath)
                deleteManagedCopyIfOwned(rec.soundPath)
            }
            val nextRecords = currentRecords.filterNot { it in matchingRecords }
            if (matchingRecords.isNotEmpty()) {
                saveManifest(nextRecords)
                _records.value = nextRecords
            }
            val nextPrefsKeys = loadFavoriteKeys().filterNot { it in keysToRemove }.toSet()
            prefs.edit().putStringSet(KEY_FAVORITES, nextPrefsKeys).apply()
            _favorites.value = mergeKeys(nextPrefsKeys, nextRecords)
        }

    fun attachSoundByMessageId(
        messageId: String,
        sourceSoundPath: String,
        soundMimeType: String = "",
        soundDurationSec: Int = 0
    ) {
        val cleanId = messageId.trim()
        val cleanSound = sourceSoundPath.trim()
        if (cleanId.isBlank() || cleanSound.isBlank()) return
        val currentRecords = _records.value
        var changed = false
        val nextRecords = currentRecords.map { rec ->
            if (rec.messageId == cleanId) {
                val persisted = persistSoundCopy(rec.key, cleanSound)
                if (persisted.isNotBlank()) {
                    changed = true
                    val mime = soundMimeType.trim().ifBlank { inferStickerAudioMimeType(persisted) }
                    val dur = maxOf(rec.soundDurationSec, soundDurationSec).coerceAtLeast(1)
                    rec.copy(soundPath = persisted, soundMimeType = mime, soundDurationSec = dur)
                } else {
                    rec
                }
            } else {
                rec
            }
        }
        if (changed) {
            saveManifest(nextRecords)
            _records.value = nextRecords
        }
    }

    fun findFavoriteSound(
        sha256: String?,
        localPath: String?,
        messageId: String?
    ): Triple<String, String, Int>? {
        val lookupKeys = collectStickerLookupKeys(sha256, localPath, messageId)
        if (lookupKeys.isEmpty()) return null
        val match = _records.value.firstOrNull { rec ->
            val recKeys = collectStickerLookupKeys(
                sha256 = rec.sha256,
                localPath = rec.filePath,
                messageId = rec.messageId,
                extraPaths = listOf(rec.key, rec.originalPath)
            )
            recKeys.any { it in lookupKeys } &&
                rec.soundPath.isNotBlank() &&
                File(rec.soundPath).let { it.exists() && it.length() > 0L }
        } ?: return null
        val mime = match.soundMimeType.ifBlank { inferStickerAudioMimeType(match.soundPath) }
        return Triple(match.soundPath, mime, match.soundDurationSec.coerceAtLeast(1))
    }

    private fun persistSoundCopy(primaryKey: String, sourceSoundPath: String): String {
        if (sourceSoundPath.isBlank()) return ""
        return runCatching {
            val src = File(sourceSoundPath)
            if (!src.exists() || src.length() <= 0L) return ""
            val dir = favoritesDir
            if (!dir.exists()) dir.mkdirs()
            if (src.parentFile?.canonicalPath == dir.canonicalPath) {
                return src.absolutePath
            }
            val ext = src.extension.lowercase().takeIf { it.isNotBlank() && it.length <= 5 } ?: "ogg"
            val dest = File(dir, "fav_${shortStableHash(primaryKey)}_sound.$ext")
            if (!dest.exists() || dest.length() != src.length()) {
                src.copyTo(dest, overwrite = true)
            }
            dest.absolutePath
        }.getOrDefault(sourceSoundPath)
    }

    private fun persistStickerCopy(primaryKey: String, sourcePath: String): String {
        if (sourcePath.isBlank()) return ""
        return runCatching {
            val src = File(sourcePath)
            if (!src.exists() || src.length() <= 0L) return ""
            val dir = favoritesDir
            if (!dir.exists()) dir.mkdirs()
            if (src.parentFile?.canonicalPath == dir.canonicalPath) {
                return src.absolutePath
            }
            val ext = src.extension.lowercase().takeIf { it.isNotBlank() && it.length <= 5 } ?: "webp"
            val stableName = "fav_${shortStableHash(primaryKey)}.$ext"
            val dest = File(dir, stableName)
            if (!dest.exists() || dest.length() != src.length()) {
                src.copyTo(dest, overwrite = true)
            }
            dest.absolutePath
        }.getOrDefault(sourcePath)
    }

    private fun deleteManagedCopyIfOwned(filePath: String) {
        if (filePath.isBlank()) return
        runCatching {
            val file = File(filePath)
            val dir = favoritesDir
            if (file.exists() && file.parentFile?.canonicalPath == dir.canonicalPath) {
                file.delete()
            }
        }
    }

    private fun shortStableHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun loadManifest(): List<FavoriteStickerRecord> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("key").trim()
                    val filePath = obj.optString("filePath").trim()
                    if (key.isNotBlank() || filePath.isNotBlank()) {
                        add(
                            FavoriteStickerRecord(
                                key = key.ifBlank { filePath },
                                sha256 = obj.optString("sha256").trim(),
                                filePath = filePath,
                                originalPath = obj.optString("originalPath").trim(),
                                messageId = obj.optString("messageId").trim(),
                                addedAt = obj.optLong("addedAt", 0L),
                                soundPath = obj.optString("soundPath").trim(),
                                soundMimeType = obj.optString("soundMimeType").trim(),
                                soundDurationSec = obj.optInt("soundDurationSec", 0)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(items: List<FavoriteStickerRecord>) {
        runCatching {
            val dir = favoritesDir
            if (!dir.exists()) dir.mkdirs()
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("key", item.key)
                        put("sha256", item.sha256)
                        put("filePath", item.filePath)
                        put("originalPath", item.originalPath)
                        put("messageId", item.messageId)
                        put("addedAt", item.addedAt)
                        if (item.soundPath.isNotBlank()) put("soundPath", item.soundPath)
                        if (item.soundMimeType.isNotBlank()) put("soundMimeType", item.soundMimeType)
                        if (item.soundDurationSec > 0) put("soundDurationSec", item.soundDurationSec)
                    }
                )
            }
            manifestFile.writeText(arr.toString())
        }
    }

    companion object {
        private const val KEY_FAVORITES = "favorite_sticker_keys"

        @Volatile
        private var instance: StickerFavoritesStore? = null

        fun getInstance(context: Context): StickerFavoritesStore {
            return instance ?: synchronized(this) {
                instance ?: StickerFavoritesStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
