package com.wa.beastclient.core.service

/** One "load older from phone" request per chat every 30 s, tapped or automatic (Part A5). */
internal const val OLDER_MESSAGES_CHAT_COOLDOWN_MS = 30_000L

/** And one overall every 5 s, so flicking through chats can't queue up requests. */
internal const val OLDER_MESSAGES_GLOBAL_COOLDOWN_MS = 5_000L

/** True while either cooldown still holds the next request back. */
internal fun olderMessagesOnCooldown(nowMs: Long, lastForChatMs: Long?, lastAnyMs: Long): Boolean =
    (lastForChatMs != null && nowMs - lastForChatMs < OLDER_MESSAGES_CHAT_COOLDOWN_MS) ||
        (lastAnyMs > 0L && nowMs - lastAnyMs < OLDER_MESSAGES_GLOBAL_COOLDOWN_MS)

/**
 * Chats where the phone sent nothing older the last time it was asked. Scrolling to the top
 * of those doesn't ask again by itself for the rest of this app session; the button still
 * works. Memory only.
 */
internal object OlderHistoryExhausted {
    private val chats = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun mark(chatJid: String) {
        if (chats.size > 500) chats.clear()
        chats.add(chatJid.trim())
    }

    fun clear(chatJid: String) {
        chats.remove(chatJid.trim())
    }

    fun contains(chatJid: String): Boolean = chatJid.trim() in chats
}

/** Whether reaching the top of a chat should ask the phone for older messages by itself. */
internal fun shouldAutoLoadOlder(userScrolled: Boolean, loading: Boolean, exhausted: Boolean): Boolean =
    userScrolled && !loading && !exhausted
