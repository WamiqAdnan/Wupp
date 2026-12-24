package com.wa.beastclient.data.db

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo

/** A long text shows this many characters in the chat list; the rest loads when it's needed (A3.4). */
internal const val MESSAGE_ROW_BODY_PREVIEW_CHARS: Int = 4_096

/** Shared contact cards (vCards) are read whole so the card can parse them; still capped. */
internal const val MESSAGE_ROW_CONTACT_BODY_CHARS: Int = 65_536

/** A reply strip shows a line or two of the quoted text. */
internal const val MESSAGE_ROW_QUOTE_CHARS: Int = 512

/**
 * What the chat screen needs to draw a message and to start an action on it (Part A3.4).
 *
 * Read-only on purpose. Both the stored [MessageEntity] and the slim [MessageRow] are a
 * [ChatMessage], so bubbles take either. Saving needs a [MessageEntity], so a preview can never be
 * written back over the real text: load the full message by id first (see
 * [WaDao.getMessage]) whenever [isBodyCut] matters (copy, quote, forward, edit, share).
 */
@Immutable
interface ChatMessage {
    val id: String
    val chatJid: String
    val senderJid: String
    val senderName: String
    val isFromMe: Boolean
    val timestamp: Long
    /** The text. On a [MessageRow] only its start; check [isBodyCut] before copying, quoting or sending it. */
    val body: String
    val msgType: String
    val mimeType: String
    val localMediaPath: String?
    val mediaSha256: String?
    val fileSize: Long
    val durationSec: Int
    val waveformCsv: String
    val audioTranscript: String?
    val deliveryStatus: String
    val isDeletedBySender: Boolean
    val deletedAt: Long
    val isEdited: Boolean
    val editedAt: Long
    val isViewOnce: Boolean
    val viewOnceState: String
    val isEphemeral: Boolean
    val ephemeralDuration: Int
    val ephemeralStart: Long
    val quotedId: String?
    val quotedSender: String?
    val quotedBody: String?
    val mentionsCsv: String
    val reactionSummary: String
    val isPinned: Boolean
    val pinnedUntil: Long
    val pinnedAt: Long
    val deliveredAt: Long
    val readAt: Long
    val playedAt: Long
    val linkUrl: String
    val linkTitle: String
    val linkDescription: String
    val linkThumbPath: String
    val mediaWidth: Int
    val mediaHeight: Int
    val hasHdCopy: Boolean
    val quotedType: String
    val interactiveJson: String
    val isForwarded: Boolean
    val forwardingScore: Int
    val albumParentId: String
    val isBroadcast: Boolean

    /** True when [body] holds only the start of a longer text. */
    val isBodyCut: Boolean
}

/**
 * Slim chat-list row (Part A3.4): every display column, with the heavy text capped inside SQLite
 * so a page of rows stays small in the CursorWindow and on the heap. Never saved; never a
 * [MessageEntity].
 */
@Immutable
data class MessageRow(
    @ColumnInfo(name = "id")
    override val id: String,
    @ColumnInfo(name = "chat_jid")
    override val chatJid: String,
    @ColumnInfo(name = "sender_jid")
    override val senderJid: String,
    @ColumnInfo(name = "sender_name")
    override val senderName: String,
    @ColumnInfo(name = "is_from_me")
    override val isFromMe: Boolean,
    @ColumnInfo(name = "timestamp")
    override val timestamp: Long,
    @ColumnInfo(name = "body")
    override val body: String,
    @ColumnInfo(name = "msg_type")
    override val msgType: String,
    @ColumnInfo(name = "mime_type")
    override val mimeType: String,
    @ColumnInfo(name = "local_media_path")
    override val localMediaPath: String?,
    @ColumnInfo(name = "media_sha256")
    override val mediaSha256: String?,
    @ColumnInfo(name = "file_size")
    override val fileSize: Long,
    @ColumnInfo(name = "duration_sec")
    override val durationSec: Int,
    @ColumnInfo(name = "waveform_csv")
    override val waveformCsv: String,
    @ColumnInfo(name = "audio_transcript")
    override val audioTranscript: String?,
    @ColumnInfo(name = "delivery_status")
    override val deliveryStatus: String,
    @ColumnInfo(name = "is_deleted_by_sender")
    override val isDeletedBySender: Boolean,
    @ColumnInfo(name = "deleted_at")
    override val deletedAt: Long,
    @ColumnInfo(name = "is_edited")
    override val isEdited: Boolean,
    @ColumnInfo(name = "edited_at")
    override val editedAt: Long,
    @ColumnInfo(name = "is_view_once")
    override val isViewOnce: Boolean,
    @ColumnInfo(name = "view_once_state")
    override val viewOnceState: String,
    @ColumnInfo(name = "is_ephemeral")
    override val isEphemeral: Boolean,
    @ColumnInfo(name = "ephemeral_duration")
    override val ephemeralDuration: Int,
    @ColumnInfo(name = "ephemeral_start")
    override val ephemeralStart: Long,
    @ColumnInfo(name = "quoted_id")
    override val quotedId: String?,
    @ColumnInfo(name = "quoted_sender")
    override val quotedSender: String?,
    @ColumnInfo(name = "quoted_body")
    override val quotedBody: String?,
    @ColumnInfo(name = "mentions_csv")
    override val mentionsCsv: String,
    @ColumnInfo(name = "reaction_summary")
    override val reactionSummary: String,
    @ColumnInfo(name = "is_pinned")
    override val isPinned: Boolean,
    @ColumnInfo(name = "pinned_until")
    override val pinnedUntil: Long,
    @ColumnInfo(name = "pinned_at")
    override val pinnedAt: Long,
    @ColumnInfo(name = "delivered_at")
    override val deliveredAt: Long,
    @ColumnInfo(name = "read_at")
    override val readAt: Long,
    @ColumnInfo(name = "played_at")
    override val playedAt: Long,
    @ColumnInfo(name = "link_url")
    override val linkUrl: String,
    @ColumnInfo(name = "link_title")
    override val linkTitle: String,
    @ColumnInfo(name = "link_description")
    override val linkDescription: String,
    @ColumnInfo(name = "link_thumb_path")
    override val linkThumbPath: String,
    @ColumnInfo(name = "media_width")
    override val mediaWidth: Int,
    @ColumnInfo(name = "media_height")
    override val mediaHeight: Int,
    @ColumnInfo(name = "has_hd_copy")
    override val hasHdCopy: Boolean,
    @ColumnInfo(name = "quoted_type")
    override val quotedType: String,
    @ColumnInfo(name = "interactive_json")
    override val interactiveJson: String,
    @ColumnInfo(name = "is_forwarded")
    override val isForwarded: Boolean,
    @ColumnInfo(name = "forwarding_score")
    override val forwardingScore: Int,
    @ColumnInfo(name = "album_parent_id")
    override val albumParentId: String,
    @ColumnInfo(name = "is_broadcast")
    override val isBroadcast: Boolean,
    @ColumnInfo(name = "body_cut")
    override val isBodyCut: Boolean
) : ChatMessage

/** Same test as the chat's contact card check: a CONTACT message or a vCard by mime type. */
internal const val IS_CONTACT_CARD_SQL: String =
    "(upper(messages.msg_type) = 'CONTACT' OR lower(messages.mime_type) IN ('text/vcard', 'text/x-vcard'))"

/** SELECT list for [MessageRow]. Table-qualified like [SAFE_MESSAGE_COLUMNS]. */
internal const val MESSAGE_ROW_COLUMNS: String =
    "messages.id, " +
        "messages.chat_jid, " +
        "messages.sender_jid, " +
        "substr(messages.sender_name, 1, 256) AS sender_name, " +
        "messages.is_from_me, " +
        "messages.timestamp, " +
        "CASE WHEN $IS_CONTACT_CARD_SQL THEN substr(messages.body, 1, $MESSAGE_ROW_CONTACT_BODY_CHARS) ELSE substr(messages.body, 1, $MESSAGE_ROW_BODY_PREVIEW_CHARS) END AS body, " +
        "(CASE WHEN $IS_CONTACT_CARD_SQL THEN length(messages.body) > $MESSAGE_ROW_CONTACT_BODY_CHARS ELSE length(messages.body) > $MESSAGE_ROW_BODY_PREVIEW_CHARS END) AS body_cut, " +
        "messages.msg_type, " +
        "messages.mime_type, " +
        "messages.local_media_path, " +
        "messages.media_sha256, " +
        "messages.file_size, " +
        "messages.duration_sec, " +
        "messages.waveform_csv, " +
        "substr(messages.audio_transcript, 1, $MESSAGE_ROW_BODY_PREVIEW_CHARS) AS audio_transcript, " +
        "messages.delivery_status, " +
        "messages.is_deleted_by_sender, " +
        "messages.deleted_at, " +
        "messages.is_edited, " +
        "messages.edited_at, " +
        "messages.is_view_once, " +
        "messages.view_once_state, " +
        "messages.is_ephemeral, " +
        "messages.ephemeral_duration, " +
        "messages.ephemeral_start, " +
        "messages.quoted_id, " +
        "messages.quoted_sender, " +
        "substr(messages.quoted_body, 1, $MESSAGE_ROW_QUOTE_CHARS) AS quoted_body, " +
        "substr(messages.mentions_csv, 1, 16384) AS mentions_csv, " +
        "messages.reaction_summary, " +
        "messages.is_pinned, " +
        "messages.pinned_until, " +
        "messages.pinned_at, " +
        "messages.delivered_at, " +
        "messages.read_at, " +
        "messages.played_at, " +
        "messages.link_url, " +
        "substr(messages.link_title, 1, 512) AS link_title, " +
        "substr(messages.link_description, 1, 1024) AS link_description, " +
        "messages.link_thumb_path, " +
        "messages.media_width, " +
        "messages.media_height, " +
        "messages.has_hd_copy, " +
        "messages.quoted_type, " +
        "CASE WHEN messages.msg_type = 'INTERACTIVE' THEN substr(messages.interactive_json, 1, $CURSOR_WINDOW_SAFE_BODY_CHARS) ELSE '' END AS interactive_json, " +
        "messages.is_forwarded, " +
        "messages.forwarding_score, " +
        "messages.album_parent_id, " +
        "messages.is_broadcast"

/** Characters per chunk when a long text is read back whole (SQLite `substr` counts characters). */
internal const val FULL_TEXT_CHUNK_CHARS: Int = 262_144

/** [SAFE_MESSAGE_COLUMNS] caps `quoted_body` at this many characters. */
internal const val SAFE_QUOTED_BODY_CHARS: Int = 2_048

/** Stored length (in SQLite characters) of each big text column of one message. */
data class MessageTextLengths(
    @ColumnInfo(name = "body")
    val body: Int,
    @ColumnInfo(name = "audio_transcript")
    val audioTranscript: Int?,
    @ColumnInfo(name = "quoted_body")
    val quotedBody: Int?,
    @ColumnInfo(name = "interactive_json")
    val interactiveJson: Int
)

/**
 * Rebuilds a text of [totalChars] SQLite characters from 1-based `substr` chunks. Positions move
 * by the chunk size in SQLite characters, not by the Kotlin length (emoji count twice there).
 */
internal suspend fun readTextInChunks(
    totalChars: Int,
    chunkChars: Int = FULL_TEXT_CHUNK_CHARS,
    readChunk: suspend (startPos: Int, length: Int) -> String?
): String {
    val sb = StringBuilder(totalChars.coerceAtMost(8 * 1024 * 1024))
    var pos = 1
    while (pos <= totalChars) {
        val chunk = readChunk(pos, chunkChars) ?: break
        if (chunk.isEmpty()) break
        sb.append(chunk)
        pos += chunkChars
    }
    return sb.toString()
}

/**
 * A changed copy for drawing only (Part A3.4). Keeps the concrete type, so a stored message stays a
 * stored message and a row stays a row.
 */
fun ChatMessage.displayCopy(
    body: String = this.body,
    isEdited: Boolean = this.isEdited,
    viewOnceState: String = this.viewOnceState,
    deliveryStatus: String = this.deliveryStatus,
    /** Only a row can be cut; set false when [body] isn't this message's own text. */
    isBodyCut: Boolean = this.isBodyCut
): ChatMessage = when (this) {
    is MessageRow -> copy(
        body = body,
        isEdited = isEdited,
        viewOnceState = viewOnceState,
        deliveryStatus = deliveryStatus,
        isBodyCut = isBodyCut
    )
    is MessageEntity -> copy(body = body, isEdited = isEdited, viewOnceState = viewOnceState, deliveryStatus = deliveryStatus)
    else -> this
}
