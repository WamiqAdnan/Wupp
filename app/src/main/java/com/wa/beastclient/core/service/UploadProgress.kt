package com.wa.beastclient.core.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * Part A6.5: how far each photo, video or file being sent is in its upload, by message id, from
 * 0 to 1. Kept in memory only: after a restart a send starts its upload again anyway.
 *
 * The bridge reports it (`UPLOAD_PROGRESS`); one upload can serve several messages, the same
 * file sent to several chats, so each report names every message waiting for it.
 */
object UploadProgress {
    private val fractions = MutableStateFlow<Map<String, Float>>(emptyMap())

    val byMessageId: StateFlow<Map<String, Float>> = fractions.asStateFlow()

    fun onBridgeEvent(json: JSONObject) {
        val report = parseUploadProgress(json) ?: return
        fractions.update { current ->
            current + report.messageIds.associateWith { report.fraction }
        }
    }

    /** [messageId]'s upload is over: sent, failed or called off. */
    fun clear(messageId: String) {
        if (messageId.isBlank()) return
        fractions.update { current -> if (messageId in current) current - messageId else current }
    }

    internal fun resetForTest() {
        fractions.value = emptyMap()
    }
}

internal data class UploadProgressReport(val messageIds: List<String>, val fraction: Float)

/** Reads one `UPLOAD_PROGRESS` event; null if it names no message or no size. */
internal fun parseUploadProgress(json: JSONObject): UploadProgressReport? {
    val total = json.optLong("total", 0L)
    if (total <= 0L) return null
    val ids = json.optJSONArray("ids") ?: return null
    val messageIds = (0 until ids.length())
        .map { ids.optString(it).trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    if (messageIds.isEmpty()) return null
    val sent = json.optLong("sent", 0L).coerceIn(0L, total)
    return UploadProgressReport(messageIds, sent.toFloat() / total.toFloat())
}
