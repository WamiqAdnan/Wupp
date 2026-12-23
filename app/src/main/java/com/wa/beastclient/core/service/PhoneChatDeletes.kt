package com.wa.beastclient.core.service

import android.content.Context
import android.util.Log
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.domain.mentions.UnreadMentionManager
import org.json.JSONObject

/**
 * Applies "Delete chat" or "Clear chat" done in WhatsApp to [chatJids]. WhatsApp says how far it
 * goes, and that matters: one person can have two chats on the phone that are one chat here, so
 * deleting one of them must not take the other's messages.
 * Returns the chats with nothing unread left.
 */
internal suspend fun applyPhoneDelete(
    context: Context,
    dao: WaDao,
    json: JSONObject,
    chatJids: List<String>
): List<String> {
    val kind = json.optString("kind")
    val range = json.optJSONObject("range")
    if (range == null) {
        Log.w("PhoneChatDeletes", "$kind without a range, ignored like WhatsApp does")
        return emptyList()
    }
    val upTo = range.optLong("upToMs")
    val named = range.optJSONArray("messageIds")
    val messageIds = List(named?.length() ?: 0) { named?.optString(it).orEmpty() }
    val keepStarred = kind == "CLEAR_CHAT" && !json.optBoolean("deleteStarred")
    val keepIds = if (keepStarred) StarredMessages.ids(context) else emptySet()
    return chatJids.filter { jid ->
        val unreadLeft = dao.applyDeleteFromPhone(
            chatJid = jid,
            upTo = upTo,
            noticesUpTo = range.optLong("noticesUpToMs"),
            messageIds = messageIds,
            keepIds = keepIds,
            removeChat = kind == "DELETE_CHAT"
        )
        UnreadMentionManager.markMentionsSeenUpTo(jid, upTo)
        unreadLeft == 0
    }
}
