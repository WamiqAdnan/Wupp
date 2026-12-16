package com.wa.beastclient.core.service

import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.PollEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.ui.components.parseLocationPayload
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the bridge needs to send a reply's quote as the right kind of message (voice note with its
 * length, photo, document, place, contact, poll...), as JSON for [com.wa.bridge.whatsbridge.Whatsbridge.setQuoteHint].
 *
 * Before, the quote always went out as plain text, so a photo or voice note with no caption showed
 * up as an empty quote on WhatsApp. The bridge adds the download details and preview it saved
 * itself. Nothing here talks to the network.
 */
internal fun quoteHintJson(quoted: MessageEntity, poll: PollEntity? = null): String {
    val json = JSONObject()
    val mime = quoted.mimeType.trim()
    val type = quoteKind(quoted)
    json.put("type", type)
    if (quoted.durationSec > 0) json.put("seconds", quoted.durationSec)
    if (mime.isNotEmpty()) json.put("mime", mime)
    if (quoted.isViewOnce || quoted.msgType == "VIEW_ONCE_STRIPPED" || quoted.msgType == "VIEW_ONCE_STUB") {
        json.put("viewOnce", true)
    }
    if (quoted.msgType == "GIF" || mime.contains("gif", ignoreCase = true)) json.put("gif", true)

    when (type) {
        "LOCATION" -> parseLocationPayload(quoted.body, mime)?.let { place ->
            json.put("lat", place.latitude)
            json.put("lon", place.longitude)
            // Only a name the sender gave. The parser fills in "Shared location" and the
            // coordinates when there is none, and those shouldn't travel as the place's name.
            if (locationLabel(quoted.body).isNotEmpty()) {
                json.put("placeName", place.title)
                if (place.address != place.title) json.put("placeAddress", place.address)
            }
        }
        "CONTACT" -> {
            val lines = quoted.body.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val name = lines.firstOrNull().orEmpty()
            val phone = lines.getOrNull(1).orEmpty()
            if (name.isNotEmpty()) {
                json.put("contactName", name)
                json.put("vcard", minimalVcard(name, phone))
            }
        }
        "POLL" -> poll?.let {
            val options = runCatching { JSONArray(it.optionsJson) }.getOrNull()
            if (options != null) {
                val names = JSONArray()
                for (i in 0 until options.length()) {
                    options.optString(i).trim().takeIf { o -> o.isNotEmpty() }?.let(names::put)
                }
                json.put("pollOptions", names)
            }
            json.put("pollSelectable", it.selectableCount.coerceAtLeast(0))
        }
    }

    // A label for kinds the bridge can't rebuild (calls, buttons, ...), so the quote is never blank.
    WaDao.previewTextFor(quoted).trim().takeIf { it.isNotEmpty() }?.let { json.put("text", it) }
    return json.toString()
}

/** The kind the bridge rebuilds the quote as. */
private fun quoteKind(quoted: MessageEntity): String {
    val mime = quoted.mimeType.lowercase()
    return when (quoted.msgType) {
        // An opened view-once keeps its original kind in the mime type.
        "VIEW_ONCE_STRIPPED", "VIEW_ONCE_STUB" -> when {
            mime.startsWith("video") -> "VIDEO"
            mime.startsWith("audio") -> "PTT"
            else -> "IMAGE"
        }
        "VIDEO" -> if (mime.contains("gif")) "GIF" else "VIDEO"
        else -> quoted.msgType.uppercase()
    }
}

/** The name in "lat,lng (name)", or "" when the sender gave none. */
private fun locationLabel(body: String): String =
    body.trim().takeIf { it.endsWith(")") && it.contains("(") }
        ?.substringAfter("(")?.substringBeforeLast(")")?.trim()
        .orEmpty()

private fun minimalVcard(name: String, phone: String): String = buildString {
    append("BEGIN:VCARD\nVERSION:3.0\nFN:").append(name.replace("\n", " ")).append('\n')
    if (phone.isNotEmpty()) append("TEL;TYPE=CELL:").append(phone).append('\n')
    append("END:VCARD")
}
