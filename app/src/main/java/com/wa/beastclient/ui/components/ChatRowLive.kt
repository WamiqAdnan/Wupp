package com.wa.beastclient.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.service.ChatLiveState
import com.wa.beastclient.domain.drafts.ChatDraftManager
import com.wa.beastclient.domain.mentions.UnreadMentionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * The parts of a chat's row that change on their own, outside the chat list query
 * (Part A3.6): typing, online, last seen, the draft, an unread @mention.
 */
@Immutable
data class ChatRowLive(
    /** [com.wa.beastclient.core.service.WaRealtimeService.TYPING_STATE_TYPING] etc., or "". */
    val typing: String = "",
    /** In a group, who is typing; "" otherwise. */
    val typingSender: String = "",
    val isOnline: Boolean = false,
    /** Newest last seen heard since the app started, or 0. See [lastSeenOr]. */
    val lastSeen: Long = 0L,
    val draft: String = "",
    val hasUnreadMention: Boolean = false
) {
    /** The newer of this and the saved last seen (saving happens in batches). */
    fun lastSeenOr(saved: Long): Long = maxOf(lastSeen, saved)
}

/**
 * One chat's presence: typing, online, last seen. For the chat header, contact info and the
 * peek popup. Unlike [ChatRowLive] it leaves out the draft, which changes with every keystroke
 * in the open chat.
 */
@Immutable
data class ChatPresence(
    val typing: String = "",
    val typingSender: String = "",
    val isOnline: Boolean = false,
    val lastSeen: Long = 0L
) {
    /** The newer of this and the saved last seen (saving happens in batches). */
    fun lastSeenOr(saved: Long): Long = maxOf(lastSeen, saved)
}

/** [ChatPresence] for one chat, read right now. */
fun chatPresenceNow(jid: String, isGroup: Boolean): ChatPresence = ChatPresence(
    typing = ChatLiveState.typing.value[jid].orEmpty(),
    typingSender = if (isGroup) ChatLiveState.typingSenderNames.value[jid].orEmpty() else "",
    isOnline = jid in ChatLiveState.online.value,
    lastSeen = ChatLiveState.lastSeen.value[jid] ?: 0L
)

private val anyPresenceChange: Flow<Any> = merge<Any>(
    ChatLiveState.typing,
    ChatLiveState.typingSenderNames,
    ChatLiveState.online,
    ChatLiveState.lastSeen
)

/** [ChatPresence] for one chat; emits only when that chat's presence changes. */
@Composable
fun rememberChatPresence(jid: String, isGroup: Boolean): State<ChatPresence> {
    val flow = remember(jid, isGroup) {
        anyPresenceChange.map { chatPresenceNow(jid, isGroup) }.distinctUntilChanged()
    }
    val initial = remember(jid, isGroup) { chatPresenceNow(jid, isGroup) }
    return flow.collectAsStateWithLifecycle(initialValue = initial)
}

/** [ChatRowLive] for one chat, read right now. */
fun chatRowLiveNow(jid: String, isGroup: Boolean): ChatRowLive {
    val presence = chatPresenceNow(jid, isGroup)
    return ChatRowLive(
        typing = presence.typing,
        typingSender = presence.typingSender,
        isOnline = presence.isOnline,
        lastSeen = presence.lastSeen,
        draft = ChatDraftManager.drafts.value[jid].orEmpty(),
        hasUnreadMention = isGroup && !UnreadMentionManager.unreadMentionsByChat.value[jid].isNullOrEmpty()
    )
}

/** Fires whenever any chat's live state changes. */
private val anyChatLiveChange: Flow<Any> = merge<Any>(
    anyPresenceChange,
    ChatDraftManager.drafts,
    UnreadMentionManager.unreadMentionsByChat
)

/** [ChatRowLive] for one chat that only emits when that chat's own state changes. */
fun chatRowLiveFlow(jid: String, isGroup: Boolean): Flow<ChatRowLive> =
    anyChatLiveChange.map { chatRowLiveNow(jid, isGroup) }.distinctUntilChanged()

/**
 * [ChatRowLive] for one chat. Someone typing in another chat, or a contact of another chat
 * going online, doesn't redraw this row (Part A3.6).
 */
@Composable
fun rememberChatRowLive(jid: String, isGroup: Boolean): State<ChatRowLive> {
    val flow = remember(jid, isGroup) { chatRowLiveFlow(jid, isGroup) }
    val initial = remember(jid, isGroup) { chatRowLiveNow(jid, isGroup) }
    return flow.collectAsStateWithLifecycle(initialValue = initial)
}
