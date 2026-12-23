package com.wa.beastclient.core.service

import org.json.JSONObject

/**
 * Meta AI answers that opened with nothing to read yet, such as "Searching the web" (#677). The
 * opening message is kept here, and the first step with text turns it into the chat message.
 */
internal class UnstartedBotAnswers {
    private val openings = object : LinkedHashMap<String, JSONObject>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, JSONObject>) = size > MAX_HELD
    }

    @Synchronized
    fun hold(messageId: String, opening: JSONObject) {
        if (messageId.isNotBlank()) openings[messageId] = opening
    }

    /** The message to save now that the answer has [text], or null when it isn't one held here. */
    @Synchronized
    fun start(messageId: String, text: String): JSONObject? {
        if (text.isBlank()) return null
        val opening = openings.remove(messageId) ?: return null
        return JSONObject(opening.toString()).put("msgType", "TEXT").put("body", text)
    }

    private companion object {
        const val MAX_HELD = 16
    }
}
