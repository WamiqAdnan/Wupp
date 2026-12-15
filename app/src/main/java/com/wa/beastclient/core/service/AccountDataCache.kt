package com.wa.beastclient.core.service

import android.content.Context
import com.wa.beastclient.data.db.AccountCacheEntity
import com.wa.beastclient.data.db.WaUiDatabase
import org.json.JSONObject

/**
 * Room copy of account data the settings screens show: own profile, privacy settings and the
 * blocklist (Part A3.11). A screen opens from this copy; WhatsApp is asked again only when it is
 * older than [MAX_AGE_MS], or after a change made here (which updates or clears it). When the
 * server call fails, the saved copy is shown instead of an error.
 */
object AccountDataCache {
    /** How long a saved copy is shown without asking WhatsApp again. */
    internal const val MAX_AGE_MS = 6L * 60 * 60 * 1000

    internal fun isFresh(row: AccountCacheEntity?, nowMs: Long): Boolean =
        row != null && row.json.isNotBlank() && row.updatedAt > 0L &&
            nowMs >= row.updatedAt && nowMs - row.updatedAt < MAX_AGE_MS

    suspend fun read(context: Context?, key: String): AccountCacheEntity? {
        val ctx = context ?: return null
        return runCatching { WaUiDatabase.getInstance(ctx).waDao().getAccountCache(key) }.getOrNull()
    }

    suspend fun write(context: Context?, key: String, json: String, nowMs: Long = System.currentTimeMillis()) {
        val ctx = context ?: return
        if (json.isBlank()) return
        runCatching {
            WaUiDatabase.getInstance(ctx).waDao().upsertAccountCache(AccountCacheEntity(key, json, nowMs))
        }
    }

    /** Drops a saved copy, so the next open asks WhatsApp. */
    suspend fun clear(context: Context?, key: String) {
        val ctx = context ?: return
        runCatching { WaUiDatabase.getInstance(ctx).waDao().deleteAccountCache(key) }
    }

    /** Updates one field of a saved JSON object after a change made in Wupp, keeping its age. */
    suspend fun patchField(context: Context?, key: String, field: String, value: String) {
        val row = read(context, key) ?: return
        val patched = runCatching { JSONObject(row.json).put(field, value).toString() }.getOrNull() ?: return
        write(context, key, patched, row.updatedAt)
    }
}
