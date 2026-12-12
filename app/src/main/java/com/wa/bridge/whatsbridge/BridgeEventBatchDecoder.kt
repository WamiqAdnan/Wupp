package com.wa.bridge.whatsbridge

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/**
 * Decodes batched Rust -> JVM event arrays (`[{"t":"EVENT_TYPE","p":<raw json>}, ...]`, Part A2.4)
 * and forwards each item to [onEvent] in order.
 *
 * Uses a single-pass O(n) raw-slice scanner for the canonical Rust wire shape so large payloads
 * (e.g. `HISTORY_SYNC_BATCH`) are sliced straight out of the batch string without double-parsing
 * their inner JSON trees on the JNI pump thread. Falls back to [JSONArray] for any non-canonical
 * formatting (such as reordered keys).
 */
object BridgeEventBatchDecoder {

    // Counters for batches that couldn't be read in one go (shown in the diagnostics report).
    private val unreadableBatches = AtomicLong(0L)
    private val salvagedEvents = AtomicLong(0L)
    private val lostEvents = AtomicLong(0L)

    /** One diagnostics line, or null when every batch was read cleanly. */
    @JvmStatic
    fun diagnosticsLine(): String? {
        val bad = unreadableBatches.get()
        if (bad == 0L) return null
        return "Bridge event batches: unreadable=$bad, salvagedEvents=${salvagedEvents.get()}, " +
            "lostEvents>=${lostEvents.get()}"
    }

    /**
     * Decodes [batchJson] and invokes [onEvent] for each entry. Returns the number of events
     * dispatched. Any malformed input is safely ignored without throwing across JNI.
     */
    @JvmStatic
    fun dispatch(batchJson: String, onEvent: (eventType: String, payloadJson: String) -> Unit): Int {
        if (batchJson.isEmpty()) return 0

        val types = ArrayList<String>(16)
        val payloads = ArrayList<String>(16)
        if (tryParseFast(batchJson, types, payloads)) {
            var count = 0
            for (idx in 0 until types.size) {
                deliverSafely(types[idx], payloads[idx], onEvent)
                count++
            }
            return count
        }

        return dispatchFallback(batchJson, onEvent)
    }

    private fun deliverSafely(
        eventType: String,
        payloadJson: String,
        onEvent: (String, String) -> Unit
    ) {
        try {
            onEvent(eventType, payloadJson)
        } catch (t: Throwable) {
            runCatching {
                android.util.Log.e(
                    "Whatsbridge",
                    "Batched bridge callback error on $eventType: ${t.message}",
                    t
                )
            }
        }
    }

    private fun tryParseFast(
        json: String,
        outTypes: ArrayList<String>,
        outPayloads: ArrayList<String>
    ): Boolean {
        val len = json.length
        var i = skipWs(json, 0, len)
        if (i >= len || json[i] != '[') return false
        i = skipWs(json, i + 1, len)
        if (i >= len) return false
        if (json[i] == ']') {
            return skipWs(json, i + 1, len) == len
        }

        while (true) {
            if (i >= len || json[i] != '{') return false
            i = skipWs(json, i + 1, len)

            // Expect `"t"`
            if (!matchesLiteral(json, i, len, "\"t\"")) return false
            i = skipWs(json, i + 3, len)
            if (i >= len || json[i] != ':') return false
            i = skipWs(json, i + 1, len)

            val parsedType = readJsonString(json, i, len) ?: return false
            val eventType = parsedType.first
            i = skipWs(json, parsedType.second, len)

            if (i >= len || json[i] != ',') return false
            i = skipWs(json, i + 1, len)

            // Expect `"p"`
            if (!matchesLiteral(json, i, len, "\"p\"")) return false
            i = skipWs(json, i + 3, len)
            if (i >= len || json[i] != ':') return false
            i = skipWs(json, i + 1, len)

            val payloadStart = i
            val payloadEnd = scanJsonValueEnd(json, payloadStart, len)
            if (payloadEnd <= payloadStart) return false
            val payloadSlice = json.substring(payloadStart, payloadEnd)

            i = skipWs(json, payloadEnd, len)
            if (i >= len || json[i] != '}') return false
            i = skipWs(json, i + 1, len)

            if (eventType.isNotEmpty()) {
                outTypes.add(eventType)
                outPayloads.add(payloadSlice)
            }

            if (i >= len) return false
            when (json[i]) {
                ',' -> {
                    i = skipWs(json, i + 1, len)
                }
                ']' -> {
                    return skipWs(json, i + 1, len) == len
                }
                else -> return false
            }
        }
    }

    private fun dispatchFallback(
        batchJson: String,
        onEvent: (String, String) -> Unit
    ): Int {
        return try {
            val arr = JSONArray(batchJson)
            var count = 0
            for (idx in 0 until arr.length()) {
                val item = arr.optJSONObject(idx) ?: continue
                val eventType = item.optString("t", "")
                if (eventType.isEmpty()) continue
                deliverSafely(eventType, payloadToJson(item.opt("p")), onEvent)
                count++
            }
            count
        } catch (_: Throwable) {
            // One malformed payload must not cost the whole batch (up to 64 live events).
            salvageElements(batchJson, onEvent)
        }
    }

    /**
     * Last resort when the batch isn't valid JSON as a whole: walk the top-level array element by
     * element, deliver every element that parses, and count the rest. Logs counts only, never
     * payloads (they can hold message text and diagnostics get shared publicly).
     */
    private fun salvageElements(
        batchJson: String,
        onEvent: (String, String) -> Unit
    ): Int {
        unreadableBatches.incrementAndGet()
        val len = batchJson.length
        var i = skipWs(batchJson, 0, len)
        var delivered = 0
        var lost = 0
        if (i >= len || batchJson[i] != '[') {
            lost = 1
        } else {
            i++
            while (true) {
                i = skipWs(batchJson, i, len)
                if (i >= len || batchJson[i] == ']') break
                if (batchJson[i] == ',') {
                    i++
                    continue
                }
                val end = scanJsonValueEnd(batchJson, i, len)
                if (end <= i) {
                    // Can't find where this element ends, so the rest can't be split safely.
                    lost++
                    break
                }
                val item = runCatching { JSONObject(batchJson.substring(i, end)) }.getOrNull()
                val eventType = item?.optString("t", "").orEmpty()
                if (item == null || eventType.isEmpty()) {
                    lost++
                } else {
                    deliverSafely(eventType, payloadToJson(item.opt("p")), onEvent)
                    delivered++
                }
                i = end
            }
        }
        salvagedEvents.addAndGet(delivered.toLong())
        lostEvents.addAndGet(lost.toLong())
        runCatching {
            android.util.Log.e(
                "Whatsbridge",
                "Unreadable bridge event batch (${batchJson.length} chars): delivered=$delivered, lost>=$lost"
            )
        }
        return delivered
    }

    private fun payloadToJson(rawPayload: Any?): String = when (rawPayload) {
        null, JSONObject.NULL -> "{}"
        is JSONObject -> rawPayload.toString()
        is JSONArray -> rawPayload.toString()
        is String -> JSONObject.quote(rawPayload)
        else -> rawPayload.toString()
    }

    private fun skipWs(s: String, start: Int, len: Int): Int {
        var i = start
        while (i < len) {
            when (s[i]) {
                ' ', '\t', '\n', '\r' -> i++
                else -> return i
            }
        }
        return i
    }

    private fun matchesLiteral(s: String, start: Int, len: Int, lit: String): Boolean {
        val litLen = lit.length
        if (start + litLen > len) return false
        for (k in 0 until litLen) {
            if (s[start + k] != lit[k]) return false
        }
        return true
    }

    private fun readJsonString(s: String, start: Int, len: Int): Pair<String, Int>? {
        if (start >= len || s[start] != '"') return null
        var i = start + 1
        var hasEscape = false
        while (i < len) {
            val c = s[i]
            if (c == '\\') {
                hasEscape = true
                i += 2
                continue
            }
            if (c == '"') {
                if (!hasEscape) {
                    return Pair(s.substring(start + 1, i), i + 1)
                }
                val unescaped = unescapeJsonString(s, start + 1, i) ?: return null
                return Pair(unescaped, i + 1)
            }
            i++
        }
        return null
    }

    private fun unescapeJsonString(s: String, start: Int, end: Int): String? {
        val sb = StringBuilder(end - start)
        var i = start
        while (i < end) {
            val c = s[i]
            if (c != '\\') {
                sb.append(c)
                i++
                continue
            }
            if (i + 1 >= end) return null
            when (val esc = s[i + 1]) {
                '"', '\\', '/' -> {
                    sb.append(esc)
                    i += 2
                }
                'b' -> {
                    sb.append('\b')
                    i += 2
                }
                'f' -> {
                    sb.append('\u000C')
                    i += 2
                }
                'n' -> {
                    sb.append('\n')
                    i += 2
                }
                'r' -> {
                    sb.append('\r')
                    i += 2
                }
                't' -> {
                    sb.append('\t')
                    i += 2
                }
                'u' -> {
                    if (i + 6 > end) return null
                    val hex = s.substring(i + 2, i + 6)
                    val code = hex.toIntOrNull(16) ?: return null
                    sb.append(code.toChar())
                    i += 6
                }
                else -> return null
            }
        }
        return sb.toString()
    }

    private fun scanJsonValueEnd(s: String, start: Int, len: Int): Int {
        if (start >= len) return -1
        return when (s[start]) {
            '{', '[' -> {
                var i = start
                var depth = 0
                var inString = false
                var escaped = false
                while (i < len) {
                    val c = s[i]
                    if (inString) {
                        if (escaped) {
                            escaped = false
                        } else if (c == '\\') {
                            escaped = true
                        } else if (c == '"') {
                            inString = false
                        }
                    } else {
                        when (c) {
                            '"' -> inString = true
                            '{', '[' -> depth++
                            '}', ']' -> {
                                depth--
                                if (depth == 0) return i + 1
                                if (depth < 0) return -1
                            }
                        }
                    }
                    i++
                }
                -1
            }
            '"' -> {
                var i = start + 1
                var escaped = false
                while (i < len) {
                    val c = s[i]
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        return i + 1
                    }
                    i++
                }
                -1
            }
            else -> {
                var i = start
                while (i < len) {
                    when (s[i]) {
                        ',', '}', ']', ' ', '\t', '\n', '\r' -> break
                        else -> i++
                    }
                }
                if (i == start) -1 else i
            }
        }
    }
}
