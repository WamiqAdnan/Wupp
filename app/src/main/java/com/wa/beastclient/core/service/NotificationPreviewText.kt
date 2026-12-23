package com.wa.beastclient.core.service

import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString

/**
 * The line a message notification shows for one message, the way WhatsApp writes it:
 * "🎤 Sent a voice message (0:16)", "📷 Photo", or the caption after the media's emoji.
 */
internal fun notificationBodyPreview(
    msgType: String,
    body: String,
    isViewOnce: Boolean,
    durationSec: Int
): String {
    val type = msgType.uppercase()
    val text = body.trim()
    return when {
        isViewOnce -> when (type) {
            "VIDEO" -> appString(R.string.wa_realtime_view_once_video)
            "PTT", "AUDIO" -> appString(R.string.wa_realtime_view_once_voice_message)
            else -> appString(R.string.wa_realtime_view_once_photo)
        }
        type == "PTT" -> if (durationSec > 0) {
            appString(R.string.notification_voice_message_sent_duration, formatMediaClock(durationSec))
        } else {
            appString(R.string.notification_voice_message_sent)
        }
        type == "AUDIO" -> appString(R.string.home_audio) +
            if (durationSec > 0) " (${formatMediaClock(durationSec)})" else ""
        type == "POLL" -> "📊 " + text.ifBlank { appString(R.string.poll_label) }
        type == "IMAGE" -> if (text.isNotBlank()) "📷 $text" else appString(R.string.home_photo)
        type == "VIDEO" -> if (text.isNotBlank()) "🎥 $text" else appString(R.string.home_video)
        type == "GIF" -> text.ifBlank { "GIF" }
        type == "DOCUMENT" -> if (text.isNotBlank()) "📄 $text" else appString(R.string.home_document)
        type == "STICKER" -> appString(R.string.home_sticker)
        text.isNotBlank() -> text
        type == "INTERACTIVE" -> appString(R.string.interactive_message_label)
        else -> appString(R.string.wa_realtime_new_message)
    }
}

/** A voice note or audio length as a clock: 0:16, 12:05, or 1:02:09 past an hour. */
internal fun formatMediaClock(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
