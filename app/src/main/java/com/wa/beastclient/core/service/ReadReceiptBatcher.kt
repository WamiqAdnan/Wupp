package com.wa.beastclient.core.service

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A message counts as read once it has been on screen this long with the app in front (Part A5). */
internal const val READ_RECEIPT_MIN_VISIBLE_MS = 300L

/** At least this much of a message (or of the screen, for a tall one) has to show. */
internal const val READ_RECEIPT_MIN_VISIBLE_FRACTION = 0.5f

/** How long seen messages are gathered before the first receipt for a chat goes out. */
internal const val READ_RECEIPT_BATCH_DELAY_MS = 1_000L

/** One receipt send per chat at most this often. */
internal const val READ_RECEIPT_MIN_GAP_MS = 2_000L

/** Ids remembered as already queued or sent, so scrolling back and forth doesn't send twice. */
private const val READ_RECEIPT_REMEMBERED_IDS = 2_000

/**
 * True when a message on screen still owes its sender a read receipt: someone else's message we
 * haven't marked read yet. Info lines and call entries aren't real messages, so they never do.
 */
internal fun needsReadReceipt(isFromMe: Boolean, id: String, deliveryStatus: String, msgType: String): Boolean =
    !isFromMe &&
        id.isNotBlank() &&
        deliveryStatus != "READ" &&
        deliveryStatus != "PLAYED" &&
        msgType != "SYSTEM" &&
        msgType != "CALL"

/**
 * How long to wait before sending a chat's receipts: about a second to gather what's on screen,
 * and never sooner than [READ_RECEIPT_MIN_GAP_MS] after the chat's last send.
 */
internal fun readReceiptFlushDelayMs(nowMs: Long, lastFlushAtMs: Long?): Long {
    if (lastFlushAtMs == null) return READ_RECEIPT_BATCH_DELAY_MS
    return maxOf(READ_RECEIPT_BATCH_DELAY_MS, lastFlushAtMs + READ_RECEIPT_MIN_GAP_MS - nowMs)
}

/**
 * One receipt covers many messages. In a group each receipt names its sender, so a batch splits
 * by sender there; a group message with no known sender is left out rather than sent wrong.
 */
internal fun groupReadReceiptsBySender(senderById: Map<String, String>, isGroup: Boolean): Map<String, List<String>> =
    senderById.entries
        .filter { !isGroup || it.value.isNotBlank() }
        .groupBy({ if (isGroup) it.value else "" }, { it.key })

/**
 * Read receipts the way WhatsApp sends them (Part A5). The chat screen reports a message once it
 * has been on screen for [READ_RECEIPT_MIN_VISIBLE_MS] with the app in front. Seen messages are
 * gathered per chat and go out together about a second later, one receipt per chat (one per
 * sender in a group), and never more than once every [READ_RECEIPT_MIN_GAP_MS] per chat. Read
 * receipts off, ghost mode and Offline mode send nothing. A message is marked read here only once
 * its receipt went out, so one you never scrolled to is still owed and goes out when you see it.
 */
object ReadReceiptBatcher {
    private const val TAG = "ReadReceiptBatcher"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private class PendingReads(val ownJid: String) {
        val senderById = LinkedHashMap<String, String>()
    }

    /** Chats with seen messages waiting; a chat is here exactly while its send is scheduled. */
    private val pending = HashMap<String, PendingReads>()
    private val lastFlushAtMs = HashMap<String, Long>()
    private val rememberedIds = LinkedHashSet<String>()

    /** [messageId] in [chatJid] has been on screen long enough. [senderJid] matters in groups. */
    fun onMessageSeen(context: Context, chatJid: String, messageId: String, senderJid: String) {
        if (chatJid.isBlank() || messageId.isBlank()) return
        // Only while you're looking: the app in front, this chat open, and not behind the app lock.
        if (!WaRealtimeService.isChatActivelyVisible(chatJid)) return
        val ownJid = WaRealtimeService.bridgeStatus.value.ownJid
        val appCtx = context.applicationContext
        val delayMs = synchronized(lock) {
            if (!rememberedIds.add(messageId)) return
            while (rememberedIds.size > READ_RECEIPT_REMEMBERED_IDS) {
                rememberedIds.remove(rememberedIds.first())
            }
            val waiting = pending[chatJid]
            if (waiting != null) {
                waiting.senderById[messageId] = senderJid
                return
            }
            pending[chatJid] = PendingReads(ownJid).also { it.senderById[messageId] = senderJid }
            readReceiptFlushDelayMs(SystemClock.elapsedRealtime(), lastFlushAtMs[chatJid])
        }
        scope.launch {
            delay(delayMs)
            flush(appCtx, chatJid)
        }
    }

    private suspend fun flush(context: Context, chatJid: String) {
        val batch = synchronized(lock) {
            lastFlushAtMs[chatJid] = SystemClock.elapsedRealtime()
            pending.remove(chatJid)
        } ?: return
        val ids = batch.senderById.keys.toList()
        val handled = runCatching { send(context, chatJid, batch) }
            .onFailure { Log.w(TAG, "read receipts for $chatJid failed: ${it.message}") }
            .getOrDefault(false)
        if (!handled) {
            // Not sent: forget them, so they go out the next time they're on screen.
            synchronized(lock) { rememberedIds.removeAll(ids.toSet()) }
        }
    }

    /** Returns true when the batch is done with (sent, or nothing left to send). */
    private suspend fun send(context: Context, chatJid: String, batch: PendingReads): Boolean {
        val cfg = StealthMatrixManager.config.value
        if (cfg.offlineMode) return false
        // Another account took over since these were seen.
        if (batch.ownJid != WaRealtimeService.bridgeStatus.value.ownJid) return true
        val dao = WaUiDatabase.getInstance(context).waDao()
        if (!StealthMatrixManager.getEffectivePrivacy(dao, chatJid).sendReadReceipts) return false
        if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return false
        // Your phone may have read some of them meanwhile; those need no receipt from us.
        val stillUnread = dao.filterUnreadIncomingIds(batch.senderById.keys.toList()).toSet()
        val toSend = batch.senderById.filterKeys { it in stillUnread }
        if (toSend.isEmpty()) return true
        val bySender = groupReadReceiptsBySender(toSend, isGroup = chatJid.endsWith("@g.us"))
        var allSent = true
        val readTs = System.currentTimeMillis()
        bySender.forEach { (sender, list) ->
            val sent = runCatching { Whatsbridge.markReadManual(chatJid, sender, list.joinToString(",")) }
                .onFailure { Log.w(TAG, "markRead for ${list.size} in $chatJid failed: ${it.message}") }
                .isSuccess
            if (sent) dao.markIncomingReadByIds(list, readTs) else allSent = false
        }
        return allSent
    }
}
