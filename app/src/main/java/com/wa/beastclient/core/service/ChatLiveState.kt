package com.wa.beastclient.core.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What chats are doing right now: who is typing or recording, who is online, and last seen
 * times heard since the app started. Kept in memory (Part A3.6).
 *
 * These used to be columns in the chats table. Every "typing", every "stopped typing" and every
 * contact going online or offline was a write there, and each write made the chat list read the
 * whole table again and redo its filters. Typing and online never outlive the connection anyway:
 * they were wiped on every start.
 *
 * Last seen is still saved, so it shows after a restart, but in batches: [setPresence] queues
 * it and the service writes the queue every [LAST_SEEN_SAVE_DELAY_MS] in one transaction.
 * Until then the value here is the newer one, so screens show the larger of the two.
 */
object ChatLiveState {
    private val _typing = MutableStateFlow<Map<String, String>>(emptyMap())

    /**
     * Chat JID -> [WaRealtimeService.TYPING_STATE_TYPING] or
     * [WaRealtimeService.TYPING_STATE_RECORDING], only while it lasts.
     */
    val typing: StateFlow<Map<String, String>> = _typing.asStateFlow()

    private val _typingSenderNames = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Group chat JID -> name of the member typing right now (only while they type). */
    val typingSenderNames: StateFlow<Map<String, String>> = _typingSenderNames.asStateFlow()

    private val _online = MutableStateFlow<Set<String>>(emptySet())

    /** Contacts WhatsApp said are online and hasn't said went offline since. */
    val online: StateFlow<Set<String>> = _online.asStateFlow()

    private val _lastSeen = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Last seen times heard since the app started (newest per contact). */
    val lastSeen: StateFlow<Map<String, Long>> = _lastSeen.asStateFlow()

    private val pendingLastSeen = HashMap<String, Long>()

    /** Wait before saving queued last seen times: a burst of presence costs one write. */
    const val LAST_SEEN_SAVE_DELAY_MS = 30_000L

    /** Sets or clears ([state] blank) a chat's typing state, and who is typing in a group. */
    fun setTyping(chatJid: String, state: String, senderName: String = "") {
        if (chatJid.isBlank()) return
        _typing.update { it.withEntry(chatJid, state) }
        _typingSenderNames.update { it.withEntry(chatJid, if (state.isBlank()) "" else senderName) }
    }

    /**
     * Records a presence update. An "offline" update without a time, for someone we saw online,
     * means they were last seen just now ([nowMs]) (#200).
     *
     * @return true when a last seen time was queued for saving.
     */
    fun setPresence(jid: String, isOnline: Boolean, reportedLastSeen: Long, nowMs: Long): Boolean {
        if (jid.isBlank()) return false
        var wasOnline = false
        _online.update { current ->
            wasOnline = jid in current
            when {
                isOnline && !wasOnline -> current + jid
                !isOnline && wasOnline -> current - jid
                else -> current
            }
        }
        val seen = when {
            isOnline -> 0L
            reportedLastSeen > 0L -> reportedLastSeen
            wasOnline -> nowMs
            else -> 0L
        }
        if (seen <= 0L) return false
        var newer = false
        _lastSeen.update { current ->
            newer = seen > (current[jid] ?: 0L)
            if (newer) current + (jid to seen) else current
        }
        if (newer) synchronized(pendingLastSeen) { pendingLastSeen[jid] = seen }
        return newer
    }

    /** Takes the last seen times waiting to be saved. Each is handed out once. */
    fun takePendingLastSeen(): Map<String, Long> = synchronized(pendingLastSeen) {
        if (pendingLastSeen.isEmpty()) emptyMap() else HashMap(pendingLastSeen).also { pendingLastSeen.clear() }
    }

    /** Puts back a batch that couldn't be saved, unless a newer time came in meanwhile. */
    fun requeueLastSeen(batch: Map<String, Long>) {
        if (batch.isEmpty()) return
        synchronized(pendingLastSeen) {
            for ((jid, ts) in batch) {
                if (ts > (pendingLastSeen[jid] ?: 0L)) pendingLastSeen[jid] = ts
            }
        }
    }

    /** Clears typing and online, e.g. when the connection drops. Last seen stays true. */
    fun clearLive() {
        _typing.value = emptyMap()
        _typingSenderNames.value = emptyMap()
        _online.value = emptySet()
    }

    /** Forgets everything, including unsaved last seen times: another account is starting. */
    fun clearAll() {
        clearLive()
        _lastSeen.value = emptyMap()
        synchronized(pendingLastSeen) { pendingLastSeen.clear() }
    }

    private fun Map<String, String>.withEntry(key: String, value: String): Map<String, String> = when {
        value.isNotBlank() -> if (this[key] == value) this else this + (key to value)
        key in this -> this - key
        else -> this
    }
}
