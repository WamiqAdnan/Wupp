package com.wa.beastclient.ui.screens

import com.wa.beastclient.core.perf.PerfTrace
import com.wa.beastclient.data.db.MessageEntity

/**
 * Content type for a chat row, so the message list can reuse a photo bubble for the next photo
 * instead of rebuilding it from scratch while scrolling.
 *
 * Kept coarse on purpose: direction plus the bubble's main layout. Finer splits (quoted or not,
 * edited or not) would leave fewer rows to reuse from.
 */
internal fun messageRowContentType(msg: MessageEntity?): String = PerfTrace.section("wupp:row_build") {
    if (msg == null) return@section "msg_placeholder"
    val kind = when (msg.msgType) {
        "IMAGE", "VIDEO", "GIF" -> "media"
        "STICKER" -> "sticker"
        "PTT", "AUDIO" -> "audio"
        "DOCUMENT" -> "document"
        "CALL" -> return@section "call"
        "POLL" -> "poll"
        "INTERACTIVE" -> "interactive"
        "LOCATION" -> "location"
        "SYSTEM" -> return@section "system"
        else -> "text"
    }
    if (msg.isFromMe) "out_$kind" else "in_$kind"
}
