package com.wa.beastclient.data.db

/**
 * Longest last-message line kept for a chat (Part A3.6). The list shows one to three lines of
 * it. The line used to hold the whole last message, so one very long message was read in full
 * every time the chat list reloaded.
 */
const val CHAT_PREVIEW_MAX_CHARS = 512

/**
 * SELECT list for the chat list: every column of `chats`, with the last-message line capped at
 * [CHAT_PREVIEW_MAX_CHARS]. Old rows saved before the cap come back short too. Writing such a
 * row back keeps the short line, which is what new writes store anyway.
 */
internal const val CHAT_LIST_COLUMNS: String =
    "jid, name, avatar_path, about_text, is_group, is_favorite, is_pinned, pin_order, " +
        "is_muted, mute_end_time, is_archived, unread_count, last_message_id, " +
        "substr(last_message_preview, 1, $CHAT_PREVIEW_MAX_CHARS) AS last_message_preview, " +
        "last_message_type, last_message_from_me, last_message_status, last_message_is_deleted, " +
        "last_message_timestamp, last_message_sender_name, has_deleted_messages, has_edited_messages, " +
        "is_online, last_seen, chat_presence, ephemeral_duration, is_community_parent, " +
        "parent_group_jid, is_default_subgroup, is_locked, local_archive_override"

/** Cuts a last-message line to [CHAT_PREVIEW_MAX_CHARS] without splitting an emoji in half. */
fun capChatPreview(text: String): String {
    if (text.length <= CHAT_PREVIEW_MAX_CHARS) return text
    val end = if (Character.isHighSurrogate(text[CHAT_PREVIEW_MAX_CHARS - 1])) {
        CHAT_PREVIEW_MAX_CHARS - 1
    } else {
        CHAT_PREVIEW_MAX_CHARS
    }
    return text.substring(0, end)
}
