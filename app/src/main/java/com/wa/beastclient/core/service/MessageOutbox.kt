package com.wa.beastclient.core.service

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.OutboxEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/** Delivery states of a message that hasn't reached WhatsApp yet. */
object OutboxStatus {
    /** Waiting for a connection (clock). */
    const val PENDING = "PENDING"
    /** WhatsApp turned it down five times while connected, or its file is gone; waits for Retry. */
    const val FAILED = "FAILED"
}

/** One queued send: everything the bridge call needs, stored as JSON in the outbox row. */
sealed class OutboxSend {
    abstract val chatJid: String
    abstract val kind: String

    /**
     * Part A4.6: one copy of something going to several chats (a forward or a multi-send). The
     * outbox spaces these out across all chats ([MessageOutbox.FAN_OUT_QUIET_MS]), whenever they
     * go: at once, or later from the offline queue.
     */
    abstract val fanOut: Boolean

    data class Text(
        override val chatJid: String,
        val text: String,
        val quotedId: String = "",
        val quotedSender: String = "",
        val quotedBody: String = "",
        val mentionsCsv: String = "",
        val ghostTyping: Boolean = false,
        val linkPreviewJson: String = "",
        /** Forward count, or [Whatsbridge.NOT_FORWARDED]. */
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
        override val fanOut: Boolean = false
    ) : OutboxSend() {
        override val kind = KIND_TEXT
    }

    data class Contact(
        override val chatJid: String,
        val displayName: String,
        val vcard: String,
        val quotedId: String = "",
        val quotedSender: String = "",
        val quotedBody: String = "",
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
        override val fanOut: Boolean = false
    ) : OutboxSend() {
        override val kind = KIND_CONTACT
    }

    data class Location(
        override val chatJid: String,
        val latitude: Double,
        val longitude: Double,
        val name: String = "",
        val address: String = "",
        val url: String = "",
        val quotedId: String = "",
        val quotedSender: String = "",
        val quotedBody: String = "",
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
        override val fanOut: Boolean = false
    ) : OutboxSend() {
        override val kind = KIND_LOCATION
    }

    data class Media(
        override val chatJid: String,
        val filePath: String,
        val mimeType: String,
        val caption: String,
        val wireMode: String,
        val isVoiceNote: Boolean,
        val durationSec: Long,
        val waveformCsv: String,
        val quotedId: String = "",
        val quotedSender: String = "",
        val quotedBody: String = "",
        /** Size and preview for photos and videos (#285); 0 / blank when there are none. */
        val width: Int = 0,
        val height: Int = 0,
        val thumbnailPath: String = "",
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
        /** A forward's source message, whose copy on WhatsApp's servers can be sent again. */
        val reuseMediaFromId: String = "",
        /** Sound clip attached to an outbound sticker (#403); blank for silent stickers / other media. */
        val soundPath: String = "",
        val soundMimeType: String = "",
        val soundDurationSec: Int = 0,
        /** Photos and videos sent together (#622): their album's id, or blank. */
        val albumParentId: String = "",
        /** On the album's first item only: how many photos and videos it has, so it opens the album. */
        val albumImageCount: Int = 0,
        val albumVideoCount: Int = 0,
        override val fanOut: Boolean = false
    ) : OutboxSend() {
        override val kind = KIND_MEDIA
    }

    fun toJson(): String = JSONObject().apply {
        put("chatJid", chatJid)
        if (fanOut) put("fanOut", true)
        when (val s = this@OutboxSend) {
            is Text -> {
                put("text", s.text)
                putQuote(s.quotedId, s.quotedSender, s.quotedBody)
                put("mentionsCsv", s.mentionsCsv)
                put("ghostTyping", s.ghostTyping)
                put("linkPreviewJson", s.linkPreviewJson)
                put("forwardingScore", s.forwardingScore)
            }
            is Contact -> {
                put("displayName", s.displayName)
                put("vcard", s.vcard)
                putQuote(s.quotedId, s.quotedSender, s.quotedBody)
                put("forwardingScore", s.forwardingScore)
            }
            is Location -> {
                put("latitude", s.latitude)
                put("longitude", s.longitude)
                put("name", s.name)
                put("address", s.address)
                put("url", s.url)
                putQuote(s.quotedId, s.quotedSender, s.quotedBody)
                put("forwardingScore", s.forwardingScore)
            }
            is Media -> {
                put("filePath", s.filePath)
                put("mimeType", s.mimeType)
                put("caption", s.caption)
                put("wireMode", s.wireMode)
                put("isVoiceNote", s.isVoiceNote)
                put("durationSec", s.durationSec)
                put("waveformCsv", s.waveformCsv)
                putQuote(s.quotedId, s.quotedSender, s.quotedBody)
                put("width", s.width)
                put("height", s.height)
                put("thumbnailPath", s.thumbnailPath)
                put("forwardingScore", s.forwardingScore)
                put("reuseMediaFromId", s.reuseMediaFromId)
                put("soundPath", s.soundPath)
                put("soundMimeType", s.soundMimeType)
                put("soundDurationSec", s.soundDurationSec)
                put("albumParentId", s.albumParentId)
                put("albumImageCount", s.albumImageCount)
                put("albumVideoCount", s.albumVideoCount)
            }
        }
    }.toString()

    companion object {
        const val KIND_TEXT = "TEXT"
        const val KIND_CONTACT = "CONTACT"
        const val KIND_LOCATION = "LOCATION"
        const val KIND_MEDIA = "MEDIA"

        private fun JSONObject.putQuote(id: String, sender: String, body: String) {
            put("quotedId", id)
            put("quotedSender", sender)
            put("quotedBody", body)
        }

        /** Null when the row can't be read back (unknown kind or broken JSON). */
        fun fromJson(kind: String, json: String): OutboxSend? = runCatching {
            val o = JSONObject(json)
            val chat = o.getString("chatJid")
            val qid = o.optString("quotedId")
            val qs = o.optString("quotedSender")
            val qb = o.optString("quotedBody")
            // Rows queued before forwards were marked have no count: they aren't forwards.
            val fwd = o.optInt("forwardingScore", Whatsbridge.NOT_FORWARDED)
            val fanOut = o.optBoolean("fanOut", false)
            when (kind) {
                KIND_TEXT -> Text(
                    chatJid = chat,
                    text = o.getString("text"),
                    quotedId = qid,
                    quotedSender = qs,
                    quotedBody = qb,
                    mentionsCsv = o.optString("mentionsCsv"),
                    ghostTyping = o.optBoolean("ghostTyping"),
                    linkPreviewJson = o.optString("linkPreviewJson"),
                    forwardingScore = fwd,
                    fanOut = fanOut
                )
                KIND_CONTACT -> Contact(chat, o.getString("displayName"), o.getString("vcard"), qid, qs, qb, fwd, fanOut)
                KIND_LOCATION -> Location(
                    chatJid = chat,
                    latitude = o.getDouble("latitude"),
                    longitude = o.getDouble("longitude"),
                    name = o.optString("name"),
                    address = o.optString("address"),
                    url = o.optString("url"),
                    quotedId = qid,
                    quotedSender = qs,
                    quotedBody = qb,
                    forwardingScore = fwd,
                    fanOut = fanOut
                )
                KIND_MEDIA -> Media(
                    chatJid = chat,
                    filePath = o.getString("filePath"),
                    mimeType = o.optString("mimeType"),
                    caption = o.optString("caption"),
                    wireMode = o.optString("wireMode"),
                    isVoiceNote = o.optBoolean("isVoiceNote"),
                    durationSec = o.optLong("durationSec"),
                    waveformCsv = o.optString("waveformCsv"),
                    quotedId = qid,
                    quotedSender = qs,
                    quotedBody = qb,
                    width = o.optInt("width"),
                    height = o.optInt("height"),
                    thumbnailPath = o.optString("thumbnailPath"),
                    forwardingScore = fwd,
                    reuseMediaFromId = o.optString("reuseMediaFromId"),
                    soundPath = o.optString("soundPath"),
                    soundMimeType = o.optString("soundMimeType"),
                    soundDurationSec = o.optInt("soundDurationSec"),
                    albumParentId = o.optString("albumParentId"),
                    albumImageCount = o.optInt("albumImageCount"),
                    albumVideoCount = o.optInt("albumVideoCount"),
                    fanOut = fanOut
                )
                else -> null
            }
        }.getOrNull()
    }
}

/**
 * Messages sent with no connection: shown at once with a clock, kept in the `outbox`
 * table, and sent in order as soon as WhatsApp is connected again, when the clock turns into a
 * tick. Same idea as WhatsApp's own pending messages.
 *
 * Each message gets its WhatsApp id on the phone when it is written, and every try sends under
 * that id, so a try that reached WhatsApp but lost its answer can't give the other person a
 * second copy.
 *
 * A try that fails because the connection dropped doesn't count. One that WhatsApp turns down
 * while connected counts, and the next try waits a little longer each time (Part A4.4: 2 s, 5 s,
 * 15 s, 60 s). After [MAX_ATTEMPTS] the message is marked [OutboxStatus.FAILED], shows a red "!",
 * and waits for the user to tap Retry. A message whose file is gone is marked at once: trying
 * again can't help.
 *
 * Part A4.2: each chat has its own lane that sends its messages one at a time, in the order they
 * were written, and at most [MAX_IN_FLIGHT] sends run at once across all chats. A big video in one
 * chat doesn't hold up a text in another, while a backlog stays paced as one stream.
 */
object MessageOutbox {
    private const val TAG = "MessageOutbox"
    /** The first try and four retries ([retryDelayMs]). */
    internal const val MAX_ATTEMPTS = 5

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Part A4.4: when each turned-down message may be tried again ([nowMs] time), by message id.
     * Every trigger (a reconnect, a new message in the chat, the watchdog) honours it, so a
     * message waits out its pause rather than being tried again early. Only Retry skips it. In
     * memory: after a restart the message is tried once the app connects, with its count kept.
     */
    private val retryAt = ConcurrentHashMap<String, Long>()

    /** One retry timer per chat: only a chat's first waiting message can be turned down. */
    private val retryTimers = ConcurrentHashMap<String, Job>()

    /** Test hook: the pause before the next try. */
    @Volatile internal var retryDelay: (Int) -> Long = { retryDelayMs(it) }

    /**
     * Part A4.6: forwards and multi-sends keep #636's pacing however they go out: live, from the
     * offline queue after a reconnect, several forwards at once, or several messages forwarded
     * together. Each new chat in a run gets a start time [WaRealtimeService.forwardGapMs] after
     * the run's previous new chat: the first 5 like quick taps, then a few seconds each, with a
     * longer break every 5. More copies to a chat the run already reached go at once, like
     * WhatsApp forwarding several messages to one chat. A run ends after [FAN_OUT_QUIET_MS]
     * without a new chat.
     *
     * Start times are booked under a lock and waited out after it, outside the send slots, so
     * only a new chat ever waits: a message typed meanwhile in any chat, or another copy to a
     * chat already reached, never waits behind these pauses.
     */
    private val fanOutChats = HashSet<String>()
    private var lastFanOutAt: Long? = null

    /** Test hook: the pause before the run's [Int]th new chat (counting from 0). */
    @Volatile internal var fanOutGap: (Int) -> Long = { WaRealtimeService.forwardGapMs(it) }

    internal const val FAN_OUT_QUIET_MS = 60_000L

    /**
     * True one tick: a message keeps its clock until WhatsApp confirms it has it (the server's
     * ack), like WhatsApp itself, not just until it leaves the phone. Its outbox row stays until
     * then, marked as gone out, so a lost ack means it is sent again under the same id after a
     * reconnect or a restart. A turn-down (nack) shows "Not sent", or is tried again for the few
     * codes where that can help ([isRetryableNack]). No ack within [ACK_TIMEOUT_MS] while still
     * connected counts as one turned-down try.
     */
    internal const val ACK_TIMEOUT_MS = 30_000L

    /** Ids that went out on this connection and wait for their ack, each with its timeout. */
    private val awaitingAck = ConcurrentHashMap<String, Job>()

    /** Acks that came in before their send call returned, by id. */
    private val earlyAcks = ConcurrentHashMap<String, EarlyAck>()
    private class EarlyAck(val error: String, val atMs: Long)

    /** Hands an ack over between the send that just returned and the ack event, so none is lost. */
    private val ackHandoff = Mutex()

    /** Bumped when the connection drops: an ack can't come for a send from an earlier one. */
    private val connectionEpoch = java.util.concurrent.atomic.AtomicInteger(0)

    /** Test hooks: whether a send waits for WhatsApp's ack (tests of other parts turn it off), and how long. */
    @Volatile internal var waitForServerAck = true
    @Volatile internal var ackTimeout: () -> Long = { ACK_TIMEOUT_MS }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /**
     * Part A4.2: at most this many messages go out at once, across all chats. A big video in one
     * chat no longer holds up a text in another, and the total stays at WhatsApp-like levels.
     */
    internal const val MAX_IN_FLIGHT = 2
    private val inFlight = Semaphore(MAX_IN_FLIGHT)

    /** One lane per chat: sends its messages one at a time, in the order they were written. */
    private val lanes = HashMap<String, Job>()
    /** Chats with something new since their lane last looked; guarded by [lanes]. */
    private val dirtyChats = HashSet<String>()

    /** Held while a chat's message is read, sent and marked, so an edit can't slip in between. */
    private val chatLocks = ConcurrentHashMap<String, Mutex>()
    private fun chatLock(chatJid: String): Mutex = chatLocks.getOrPut(chatJid) { Mutex() }

    /**
     * Two chats sending the same file at once (one photo sent to several chats) take turns: the
     * photo's size and preview are handed to the bridge by file path just before its send.
     */
    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    /** Wall-clock start of the last send, for [backlogWaitMs]; guarded by [paceLock]. */
    private var lastSendStartedAt = 0L
    private val paceLock = Mutex()

    /** Test hooks: the bridge call and the connection check. */
    @Volatile internal var sender: suspend (Context, WaDao, String, OutboxSend) -> Unit =
        { context, dao, messageId, send -> sendNow(context, dao, messageId, send) }
    @Volatile internal var connectedCheck: () -> Boolean = { canSendNowReal() }
    @Volatile internal var backlogGap: () -> Long = { backlogGapMs(Random.Default) }
    @Volatile internal var preUploader: suspend (String, OutboxSend.Media) -> Boolean = { messageId, send ->
        Whatsbridge.preUploadMedia(
            messageId,
            send.filePath,
            send.mimeType,
            send.caption,
            send.wireMode,
            send.isVoiceNote
        )
    }
    @Volatile internal var preUploadDropper: (String) -> Unit = { Whatsbridge.dropPreUpload(it) }

    /** Test hooks: stopping a message's upload in the bridge, and allowing it again. */
    @Volatile internal var uploadCanceller: (String) -> Unit = { Whatsbridge.cancelUpload(it) }
    @Volatile internal var uploadCancelClearer: (String) -> Unit = { Whatsbridge.clearUploadCancel(it) }

    /** Part A6.5: messages whose upload the user called off, until they tap retry. */
    private val cancelledUploads: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Why a message the user called off isn't sent; shown nowhere, kept for the logs. */
    internal const val CANCELLED_REASON = "cancelled"

    /** True while [messageId]'s upload is called off and waits for retry. */
    fun isUploadCancelled(messageId: String): Boolean = messageId in cancelledUploads

    /**
     * Part A4.3: uploads started when a photo or video is queued, by message id. They run while
     * the message waits for its turn in its chat, so its turn is only the final send.
     *
     * One runs at a time ([preUploadGate]) and takes one of the [MAX_IN_FLIGHT] slots, so the
     * other slot stays free for final sends: in an album, photo 2 uploads while photo 1 is sent.
     * A message whose turn comes before its early upload started just uploads in its own send,
     * as before, so nothing waits behind an upload that hasn't begun.
     */
    private class PreUpload(val claimed: AtomicBoolean, val job: Deferred<Boolean>)
    private val preUploads = ConcurrentHashMap<String, PreUpload>()
    private val preUploadGate = Semaphore(1)

    /** Starts uploading [send]'s file for [messageId], unless it can't or needn't be. */
    private fun startPreUpload(messageId: String, send: OutboxSend) {
        if (send !is OutboxSend.Media || !shouldPreUpload(send, canSendNow())) return
        val claimed = AtomicBoolean(false)
        val job = scope.async {
            preUploadGate.withPermit {
                inFlight.withPermit {
                    // Its turn came first: the send uploads it instead.
                    if (!claimed.compareAndSet(false, true)) return@async false
                    runCatching { preUploader(messageId, send) }.getOrDefault(false)
                }
            }
        }
        preUploads[messageId] = PreUpload(claimed, job)
    }

    /**
     * Forgets [messageId]'s early upload, and any upload the bridge kept for its retry (Part
     * A4.5): its message went, or won't.
     */
    private fun dropPreUpload(messageId: String) {
        val pending = preUploads.remove(messageId) ?: run {
            runCatching { preUploadDropper(messageId) }
            return
        }
        pending.claimed.set(true)
        pending.job.cancel()
        // An upload already under way finishes first; forget it once it has.
        pending.job.invokeOnCompletion { runCatching { preUploadDropper(messageId) } }
    }

    /** The user deleted [messageId] before it went out: forget its early upload, if any. */
    fun forgetEarlyUpload(messageId: String) = dropPreUpload(messageId)

    /**
     * Before [messageId]'s send: waits for its early upload if that is under way, so the send can
     * use it. One that hasn't started is called off, and the send uploads as usual.
     */
    private suspend fun awaitPreUpload(messageId: String) {
        val pending = preUploads.remove(messageId) ?: return
        if (pending.claimed.compareAndSet(false, true)) {
            pending.job.cancel()
            return
        }
        runCatching { pending.job.await() }
    }

    /** A WhatsApp-format id made on the phone; works offline. */
    fun newMessageId(): String =
        runCatching { Whatsbridge.generateMessageId() }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: fallbackMessageId()

    /** Same shape as the engine's ids ("3EB0" + 18 hex), for when the native library isn't loaded. */
    internal fun fallbackMessageId(random: Random = Random.Default): String {
        val hex = "0123456789ABCDEF"
        return buildString(22) {
            append("3EB0")
            repeat(18) { append(hex[random.nextInt(16)]) }
        }
    }

    /** WhatsApp is connected and the user hasn't paused it with Offline mode. */
    fun canSendNow(): Boolean = connectedCheck()

    private fun canSendNowReal(): Boolean =
        !StealthMatrixManager.config.value.offlineMode &&
            runCatching { Whatsbridge.isConnected() && Whatsbridge.isLoggedIn() }.getOrDefault(false)

    /**
     * Bubbles shown before their file is ready (Part A4.1): a photo being compressed, a video
     * being converted. Kept in memory, and in [PREPARING_PREFS] so one left behind by a crash can
     * be cleaned up on the next start ([sweepAbandonedPlaceholders]).
     */
    private val preparing = ConcurrentHashMap<String, PreparingBubble>()

    private data class PreparingBubble(val chatJid: String, val timestamp: Long)
    private const val PREPARING_PREFS = "outbox_preparing"
    internal const val BUBBLE_TARGET_MS = 50L
    private const val KEY_PREPARING_IDS = "ids"

    /** True while [messageId] is a bubble whose file is still being prepared. */
    fun isPreparing(messageId: String): Boolean = preparing.containsKey(messageId)

    /**
     * Part A4.2: WhatsApp sends a chat's messages in order, so a message written after a photo
     * or video that is still being prepared waits for it. Its preparation runs meanwhile (A4.1).
     */
    private fun isHeldBehindPreparing(chatJid: String, timestamp: Long): Boolean =
        isHeldBehind(preparing.values.map { it.chatJid to it.timestamp }, chatJid, timestamp)

    /**
     * Part A4.1, bubble first: shows [placeholder] in the chat at once with a clock, before its
     * file is copied, compressed or converted. Nothing is sent yet. Finish it with [submit]
     * (`reserved = true`) under the same id, or remove it with [release].
     */
    suspend fun reserve(context: Context, placeholder: MessageEntity, startedAtMs: Long = 0L): MessageEntity {
        val dao = WaUiDatabase.getInstance(context).waDao()
        val latestInChat = runCatching { dao.getLatestMessageForChat(placeholder.chatJid)?.timestamp }.getOrNull()
        val pending = placeholder.copy(
            deliveryStatus = OutboxStatus.PENDING,
            timestamp = orderedOutgoingTimestamp(placeholder.timestamp, latestInChat)
        )
        preparing[pending.id] = PreparingBubble(pending.chatJid, pending.timestamp)
        dao.upsertIncomingMessageAndRefreshChat(
            message = pending,
            chatNameHint = "",
            isGroup = pending.chatJid.endsWith("@g.us"),
            incrementUnread = false
        )
        noteBubbleTime(pending.msgType, startedAtMs)
        // After the bubble is showing; a crash in between leaves one bubble with a clock.
        rememberPreparing(context, pending.id, add = true)
        return dao.getMessage(pending.id) ?: pending
    }

    /**
     * Part A4.1 asks for the bubble within [BUBBLE_TARGET_MS] of the send starting. Slower ones
     * go in the session log, so "sending feels slow" reports come with a number.
     */
    private fun noteBubbleTime(kind: String, startedAtMs: Long) {
        if (startedAtMs <= 0L) return
        val tookMs = SystemClock.elapsedRealtime() - startedAtMs
        if (tookMs > BUBBLE_TARGET_MS) {
            AppLogManager.log("INFO", TAG, "$kind bubble took $tookMs ms (target $BUBBLE_TARGET_MS ms)")
        }
    }

    /**
     * Removes a [reserve]d bubble whose file never got ready (the send failed or was dropped).
     * Does nothing once [submit] has taken it, so it is safe to call on any way out.
     */
    suspend fun release(context: Context, messageId: String) {
        val bubble = preparing.remove(messageId) ?: return
        withContext(NonCancellable) {
            rememberPreparing(context, messageId, add = false)
            val dao = WaUiDatabase.getInstance(context).waDao()
            // The file it shows belongs to the sender, so it isn't deleted here.
            if (dao.getOutboxRow(messageId) == null) dao.deleteMessagePermanentlyFromDb(messageId)
        }
        // Messages written after it no longer wait for it.
        startLane(context.applicationContext, bubble.chatJid)
    }

    /**
     * Removes bubbles left by a crash while their file was being prepared. They can't be sent
     * (what to send was never saved), so they go, like a send that failed before it started.
     */
    suspend fun sweepAbandonedPlaceholders(context: Context) {
        val prefs = runCatching { AccountManager.getScopedPreferences(context, PREPARING_PREFS) }.getOrNull() ?: return
        val saved = prefs.getStringSet(KEY_PREPARING_IDS, emptySet()).orEmpty()
        val abandoned = saved.filterNot { preparing.containsKey(it) }
        if (abandoned.isEmpty()) return
        val dao = WaUiDatabase.getInstance(context).waDao()
        for (id in abandoned) {
            val msg = dao.getMessage(id)
            if (msg != null && msg.isFromMe && msg.deliveryStatus == OutboxStatus.PENDING && dao.getOutboxRow(id) == null) {
                dao.deleteMessagePermanentlyFromDb(id)
                Log.i(TAG, "removed bubble $id left unsent by a restart")
            }
            rememberPreparing(context, id, add = false)
        }
    }

    @Synchronized
    private fun rememberPreparing(context: Context, messageId: String, add: Boolean) {
        runCatching {
            val prefs = AccountManager.getScopedPreferences(context, PREPARING_PREFS)
            val ids = prefs.getStringSet(KEY_PREPARING_IDS, emptySet()).orEmpty().toMutableSet()
            if (if (add) ids.add(messageId) else ids.remove(messageId)) {
                // An added id has to be on disk before a crash; a stale one is harmless, since
                // the sweep only removes a bubble that is still waiting with nothing queued.
                val edit = prefs.edit().putStringSet(KEY_PREPARING_IDS, ids)
                if (add) edit.commit() else edit.apply()
            }
        }
    }

    /**
     * Saves [message] (its id must come from [newMessageId]) with a clock and sends it right
     * away when connected. Returns the message as it stands afterwards.
     *
     * With [reserved], [message] replaces the bubble [reserve] showed and keeps its place in the
     * chat. If the user deleted that bubble in the meantime, nothing is saved or sent.
     */
    suspend fun submit(
        context: Context,
        message: MessageEntity,
        send: OutboxSend,
        reserved: Boolean = false,
        /** [SystemClock.elapsedRealtime] when the send started, to check [BUBBLE_TARGET_MS]; 0 skips it. */
        startedAtMs: Long = 0L,
        /**
         * Wait until the chat's lane has sent it (the default, which paces forwards), or only
         * queue it, so the caller can prepare the next photo meanwhile (Part A4.3).
         */
        waitForTurn: Boolean = true
    ): MessageEntity {
        val dao = WaUiDatabase.getInstance(context).waDao()
        if (reserved) {
            val row = OutboxEntity(
                messageId = message.id,
                chatJid = send.chatJid,
                kind = send.kind,
                payloadJson = send.toJson(),
                createdAt = System.currentTimeMillis()
            )
            // Part A6.5: the user tapped X while the file was being prepared. It is kept, marked
            // not sent, so retry can send it; nothing is uploaded.
            val calledOff = message.id in cancelledUploads
            val pending = message.copy(deliveryStatus = if (calledOff) OutboxStatus.FAILED else OutboxStatus.PENDING)
            // Before the row exists, so its lane can't start a second upload of the same file.
            if (!calledOff) startPreUpload(message.id, send)
            // If this throws, the bubble is still "preparing", so the sender's release() removes it.
            val kept = try {
                dao.enqueueReservedOutgoingMessage(pending, row)
            } catch (t: Throwable) {
                dropPreUpload(message.id)
                throw t
            }
            preparing.remove(message.id)
            rememberPreparing(context, message.id, add = false)
            if (!kept) {
                cancelledUploads.remove(message.id)
                cleanUp(row)
                startLane(context.applicationContext, send.chatJid)
                return pending
            }
            if (calledOff) {
                dao.updateOutboxAttempt(message.id, MAX_ATTEMPTS, CANCELLED_REASON)
                dao.markUnsent(message.id, OutboxStatus.FAILED)
                // Messages written after it no longer wait for it.
                startLane(context.applicationContext, send.chatJid)
                return dao.getMessage(pending.id) ?: pending
            }
            if (waitForTurn) sendChatNow(context, send.chatJid) else startLane(context.applicationContext, send.chatJid)
            return dao.getMessage(pending.id) ?: pending
        }
        // #674: our clock can run behind WhatsApp's. Keep a reply below the message it answers.
        val latestInChat = runCatching { dao.getLatestMessageForChat(message.chatJid)?.timestamp }.getOrNull()
        val pending = message.copy(
            deliveryStatus = OutboxStatus.PENDING,
            timestamp = orderedOutgoingTimestamp(message.timestamp, latestInChat)
        )
        startPreUpload(pending.id, send)
        try {
            dao.enqueueOutgoingMessage(
                message = pending,
                row = OutboxEntity(
                    messageId = pending.id,
                    chatJid = send.chatJid,
                    kind = send.kind,
                    payloadJson = send.toJson(),
                    createdAt = System.currentTimeMillis()
                )
            )
        } catch (t: Throwable) {
            dropPreUpload(pending.id)
            throw t
        }
        noteBubbleTime(pending.msgType, startedAtMs)
        if (waitForTurn) sendChatNow(context, send.chatJid) else startLane(context.applicationContext, send.chatJid)
        return dao.getMessage(pending.id) ?: pending
    }

    /**
     * Sends [chatJid]'s waiting messages on the outbox's own scope and waits for its lane. Leaving
     * the chat cancels the caller, not the send, so a message that went out is always marked sent.
     */
    private suspend fun sendChatNow(context: Context, chatJid: String) {
        if (!canSendNow()) return
        startLane(context.applicationContext, chatJid).join()
    }

    /** Sends what's waiting, in the background. Safe to call often. */
    fun kick(context: Context) {
        val appCtx = context.applicationContext
        scope.launch { flush(appCtx) }
    }

    /**
     * Part A6.5, the X on a photo, video or file still on its way up. Like WhatsApp, the upload
     * stops and the message stays in the chat marked not sent, with retry. False when there is
     * nothing to stop: it isn't media, or it already went out.
     */
    suspend fun cancelUpload(context: Context, messageId: String): Boolean {
        if (messageId.isBlank()) return false
        val dao = WaUiDatabase.getInstance(context).waDao()
        val row = dao.getOutboxRow(messageId)
        if (row == null) {
            // Still being prepared: [submit] keeps it marked not sent and doesn't send it.
            if (!isPreparing(messageId)) return false
            cancelledUploads.add(messageId)
            dao.markUnsent(messageId, OutboxStatus.FAILED)
            return true
        }
        if (row.kind != OutboxSend.KIND_MEDIA || row.sentAt != 0L) return false
        cancelledUploads.add(messageId)
        // Stops an upload under way, early or in its send, and one that starts later.
        runCatching { uploadCanceller(messageId) }
        UploadProgress.clear(messageId)
        retryAt.remove(messageId)
        dao.updateOutboxAttempt(messageId, MAX_ATTEMPTS, CANCELLED_REASON)
        dao.markUnsent(messageId, OutboxStatus.FAILED)
        // Marked not sent, it no longer holds back the chat's later messages.
        startLane(context.applicationContext, row.chatJid)
        return true
    }

    /** Puts a failed message back in the queue and tries it now. */
    suspend fun retry(context: Context, messageId: String) {
        val dao = WaUiDatabase.getInstance(context).waDao()
        val row = dao.getOutboxRow(messageId) ?: return
        // Part A6.5: a message whose upload was called off may upload again.
        if (cancelledUploads.remove(messageId)) runCatching { uploadCancelClearer(messageId) }
        retryAt.remove(messageId)
        awaitingAck.remove(messageId)?.cancel()
        dao.updateOutboxAttempt(messageId, attempts = 0, lastError = "")
        dao.markUnsent(row.messageId, OutboxStatus.PENDING)
        sendChatNow(context, row.chatJid)
    }

    /**
     * True when [messageId] hasn't gone out yet (so there is nothing to revoke or edit remotely).
     * One that went out and waits for WhatsApp's ack has gone out: the other person may have it.
     */
    suspend fun isQueued(context: Context, messageId: String): Boolean =
        isPreparing(messageId) ||
            WaUiDatabase.getInstance(context).waDao().getOutboxRow(messageId)?.let { it.sentAt == 0L } == true

    /** Changes the text of a message that hasn't gone out yet. False if it already went out. */
    suspend fun editQueuedText(context: Context, messageId: String, newText: String): Boolean {
        val dao = WaUiDatabase.getInstance(context).waDao()
        val chatJid = dao.getOutboxRow(messageId)?.chatJid ?: return false
        return chatLock(chatJid).withLock {
            val row = dao.getOutboxRow(messageId) ?: return@withLock false
            // Already went out: the edit has to go to WhatsApp as an edit.
            if (row.sentAt != 0L) return@withLock false
            val send = OutboxSend.fromJson(row.kind, row.payloadJson) as? OutboxSend.Text
                ?: return@withLock false
            val msg = dao.getMessage(messageId) ?: return@withLock false
            dao.updateOutboxPayload(messageId, send.copy(text = newText).toJson())
            // Not "edited": the other person will only ever see this text.
            dao.upsertMessage(msg.copy(body = newText))
            true
        }
    }

    /** Sends everything waiting, every chat in its own lane, and waits for them. */
    suspend fun flush(context: Context) {
        if (!canSendNow()) return
        val appCtx = context.applicationContext
        val chats = WaUiDatabase.getInstance(appCtx).waDao().getOutboxChats()
        chats.map { startLane(appCtx, it) }.joinAll()
    }

    /**
     * Makes sure [chatJid]'s lane runs and looks at its queue again. Returns the lane, which ends
     * once nothing in the chat can go out right now.
     */
    private fun startLane(context: Context, chatJid: String): Job {
        // Offline: nothing can go; the reconnect starts every lane again.
        if (!canSendNow()) return idleLane
        return startLaneLocked(context, chatJid)
    }

    private val idleLane: Job = Job().apply { complete() }

    private fun startLaneLocked(context: Context, chatJid: String): Job = synchronized(lanes) {
        dirtyChats += chatJid
        lanes[chatJid]?.takeIf { it.isActive }
            ?: scope.launch { runLane(context, chatJid) }.also { lanes[chatJid] = it }
    }

    private suspend fun runLane(context: Context, chatJid: String) {
        while (true) {
            synchronized(lanes) {
                if (!dirtyChats.remove(chatJid)) {
                    lanes.remove(chatJid)
                    return
                }
            }
            drainChat(context, chatJid)
        }
    }

    /** Sends [chatJid]'s messages in order until it is empty, waiting, or the connection is gone. */
    private suspend fun drainChat(context: Context, chatJid: String) {
        val dao = WaUiDatabase.getInstance(context).waDao()
        rows@ for (row in dao.getOutboxForChat(chatJid)) {
            if (!canSendNow()) return
            val step = chatLock(chatJid).withLock {
                // Read again under the lock: an edit or a delete may have changed it.
                val current = dao.getOutboxRow(row.messageId) ?: run {
                    // Deleted before it went out.
                    dropPreUpload(row.messageId)
                    retryAt.remove(row.messageId)
                    return@withLock LaneStep.NEXT
                }
                val msg = dao.getMessage(current.messageId)
                // Deleted for everyone while it waited for its ack: never send it again.
                val action = if (msg?.isDeletedBySender == true) {
                    QueuedRowAction.DROP
                } else {
                    resolveQueuedRowAction(msg?.deliveryStatus)
                }
                when (action) {
                    QueuedRowAction.DROP -> {
                        dao.deleteOutboxRow(current.messageId)
                        cleanUp(current)
                        return@withLock LaneStep.NEXT
                    }
                    // Like WhatsApp, a message marked not sent doesn't hold back the next ones.
                    QueuedRowAction.WAIT_FOR_RETRY -> return@withLock LaneStep.NEXT
                    QueuedRowAction.SEND -> Unit
                }
                // Went out on this connection and waits for WhatsApp's ack; later ones go on.
                if (awaitingAck.containsKey(current.messageId)) return@withLock LaneStep.NEXT
                if (msg != null && isHeldBehindPreparing(chatJid, msg.timestamp)) {
                    return@withLock LaneStep.STOP
                }
                // Turned down a moment ago: it waits out its pause, and the chat's later messages
                // wait behind it to stay in order. Its timer starts the lane again.
                val waitMs = (retryAt[current.messageId] ?: 0L) - nowMs()
                if (waitMs > 0L) {
                    scheduleRetry(context.applicationContext, chatJid, waitMs)
                    return@withLock LaneStep.STOP
                }
                val send = OutboxSend.fromJson(current.kind, current.payloadJson)
                if (send == null) {
                    Log.w(TAG, "unreadable outbox row ${current.messageId} (${current.kind}); marking not sent")
                    dao.updateOutboxAttempt(current.messageId, MAX_ATTEMPTS, "unreadable")
                    dao.markUnsent(current.messageId, OutboxStatus.FAILED)
                    return@withLock LaneStep.NEXT
                }
                sendOne(context, dao, current, send)
            }
            when (step) {
                LaneStep.NEXT -> continue@rows
                LaneStep.STOP -> return
            }
        }
    }

    private enum class LaneStep { NEXT, STOP }

    /** One send, within the global limit and the backlog pacing. Says whether the lane goes on. */
    private suspend fun sendOne(context: Context, dao: WaDao, row: OutboxEntity, send: OutboxSend): LaneStep {
        if (send.fanOut) {
            awaitFanOutTurn(send.chatJid)
            // Deleted during the pause (a delete doesn't wait for this chat's lock).
            if (dao.getOutboxRow(row.messageId) == null) {
                dropPreUpload(row.messageId)
                return LaneStep.NEXT
            }
        }
        // Outside the slot: the upload itself holds one while it runs.
        awaitPreUpload(row.messageId)
        val epoch = connectionEpoch.get()
        val error = inFlight.withPermit {
            awaitPacing(row.createdAt)
            runCatching { sender(context, dao, row.messageId, send) }.exceptionOrNull()
        }
        UploadProgress.clear(row.messageId)
        if (error != null && error !is kotlinx.coroutines.CancellationException &&
            (row.messageId in cancelledUploads || error.message == Whatsbridge.UPLOAD_CANCELLED)
        ) {
            // Part A6.5: the user stopped its upload. Not sent, and not tried again by itself.
            cancelledUploads.add(row.messageId)
            retryAt.remove(row.messageId)
            dao.updateOutboxAttempt(row.messageId, MAX_ATTEMPTS, CANCELLED_REASON)
            dao.markUnsent(row.messageId, OutboxStatus.FAILED)
            return LaneStep.NEXT
        }
        if (error == null && cancelledUploads.remove(row.messageId)) {
            // Its upload had finished when X was tapped, and it went out: it is sent, like
            // WhatsApp, where the X is gone once the upload is done.
            runCatching { uploadCancelClearer(row.messageId) }
            dao.updateOutboxAttempt(row.messageId, 0, "")
            dao.markUnsent(row.messageId, OutboxStatus.PENDING)
        }
        if (error == null) {
            if (!waitForServerAck) {
                dao.markOutboxSent(row.messageId)
                cleanUp(row)
                return LaneStep.NEXT
            }
            // It left the phone. The clock stays until WhatsApp says it has it.
            val early = ackHandoff.withLock {
                dao.markOutboxWritten(row.messageId, System.currentTimeMillis())
                earlyAcks.remove(row.messageId) ?: run {
                    // The connection dropped meanwhile: no ack will come, the reconnect resends it.
                    if (connectionEpoch.get() == epoch) startAckWait(context.applicationContext, row.messageId)
                    null
                }
            }
            // Later messages don't wait for this one's ack, like WhatsApp.
            if (early == null) return LaneStep.NEXT
            val written = dao.getOutboxRow(row.messageId) ?: return LaneStep.NEXT
            return settleAck(context, dao, written, early.error)
        }
        if (error is kotlinx.coroutines.CancellationException) throw error
        val outcome = classifySendFailure(row.attempts, canSendNow(), permanent = error is MediaFileGone)
        return when (outcome) {
            is SendFailure.ConnectionLost -> {
                Log.i(TAG, "connection dropped while sending ${row.messageId}; will resend under the same id")
                LaneStep.STOP
            }
            is SendFailure.Rejected -> recordTurnDown(context, dao, row, outcome, error.message.orEmpty())
        }
    }

    /**
     * A try WhatsApp turned down: counted, then tried again after a pause or, after the last
     * try, marked not sent. Says whether the chat's lane goes on.
     */
    private suspend fun recordTurnDown(
        context: Context,
        dao: WaDao,
        row: OutboxEntity,
        outcome: SendFailure.Rejected,
        why: String
    ): LaneStep {
        val reason = why.take(300)
        dao.updateOutboxAttempt(row.messageId, outcome.attempts, reason)
        return if (outcome.giveUp) {
            AppLogManager.log("WARN", TAG, "message ${row.messageId} not sent after ${outcome.attempts} tries: $reason")
            retryAt.remove(row.messageId)
            dao.markUnsent(row.messageId, OutboxStatus.FAILED)
            // Marked not sent, it no longer holds back the chat's next messages.
            LaneStep.NEXT
        } else {
            // Holds back the chat's later messages until it goes, so they stay in order.
            val pause = retryDelay(outcome.attempts)
            retryAt[row.messageId] = nowMs() + pause
            scheduleRetry(context.applicationContext, row.chatJid, pause)
            LaneStep.STOP
        }
    }

    /**
     * WhatsApp's answer for a message this phone sent ([error] blank = it has it). Acks for
     * messages that aren't queued (already settled, or sent outside the queue) change nothing.
     */
    suspend fun onServerAck(context: Context, messageId: String, error: String) {
        if (messageId.isBlank()) return
        val appCtx = context.applicationContext
        val dao = WaUiDatabase.getInstance(appCtx).waDao()
        val row = ackHandoff.withLock {
            val stored = dao.getOutboxRow(messageId) ?: return
            if (stored.sentAt == 0L) {
                // Its send call hasn't returned yet; it picks this up when it does.
                val now = nowMs()
                earlyAcks.entries.removeIf { now - it.value.atMs > EARLY_ACK_KEEP_MS }
                earlyAcks[messageId] = EarlyAck(error, now)
                return
            }
            awaitingAck.remove(messageId)?.cancel()
            stored
        }
        settleAck(appCtx, dao, row, error)
    }

    private const val EARLY_ACK_KEEP_MS = 5 * 60_000L

    /** Applies WhatsApp's answer for [row]. Says whether the chat's lane goes on. */
    private suspend fun settleAck(context: Context, dao: WaDao, row: OutboxEntity, error: String): LaneStep {
        if (error.isBlank()) {
            // One tick: WhatsApp has it.
            dao.markOutboxSent(row.messageId)
            cleanUp(row)
            return LaneStep.NEXT
        }
        Log.w(TAG, "WhatsApp turned down ${row.messageId} (code $error)")
        val outcome = classifySendFailure(row.attempts, stillConnected = true, permanent = !isRetryableNack(error))
        return recordTurnDown(context, dao, row, outcome as SendFailure.Rejected, "turned down by WhatsApp ($error)")
    }

    /** Waits [ackTimeout] for [messageId]'s ack on this connection. */
    private fun startAckWait(context: Context, messageId: String) {
        val timer = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            delay(ackTimeout())
            val self = coroutineContext[Job] ?: return@launch
            if (awaitingAck.remove(messageId, self)) onAckTimeout(context, messageId)
        }
        awaitingAck.put(messageId, timer)?.cancel()
        timer.start()
    }

    /** No ack in time. Still connected: one turned-down try, sent again later under the same id. */
    private suspend fun onAckTimeout(context: Context, messageId: String) {
        // Offline now: the reconnect sends it again, and that try doesn't count.
        if (!canSendNow()) return
        val dao = WaUiDatabase.getInstance(context).waDao()
        val row = ackHandoff.withLock { dao.getOutboxRow(messageId) } ?: return
        Log.w(TAG, "no answer from WhatsApp for $messageId; trying again under the same id")
        val outcome = classifySendFailure(row.attempts, stillConnected = true)
        recordTurnDown(context, dao, row, outcome as SendFailure.Rejected, "no answer from WhatsApp")
    }

    /**
     * The connection dropped: acks for what went out on it won't come. Those messages keep their
     * clock and go out again, under the same id, once the app reconnects.
     */
    fun onConnectionLost() {
        connectionEpoch.incrementAndGet()
        awaitingAck.values.forEach { it.cancel() }
        awaitingAck.clear()
    }

    /**
     * A backlog goes out a little apart rather than in one burst, across all chats together, so
     * two lanes never send faster than one did. A message written after the last send started
     * is not a backlog and goes at once.
     */
    private suspend fun awaitPacing(rowCreatedAt: Long) {
        paceLock.withLock {
            val wait = backlogWaitMs(rowCreatedAt, lastSendStartedAt, System.currentTimeMillis(), backlogGap())
            if (wait > 0L) delay(wait)
            lastSendStartedAt = System.currentTimeMillis()
        }
    }

    /** Books when a fan-out copy to [chatJid] may start, and waits until then. */
    private suspend fun awaitFanOutTurn(chatJid: String) {
        val startAt = synchronized(fanOutChats) {
            val now = nowMs()
            val last = lastFanOutAt
            // A booked start can be ahead of now; that run is still going.
            if (last == null || now - last > FAN_OUT_QUIET_MS) {
                fanOutChats.clear()
                lastFanOutAt = null
            }
            val reached = chatJid in fanOutChats
            val at = fanOutStartAt(reached, fanOutChats.size, lastFanOutAt, now, fanOutGap)
            if (!reached) {
                fanOutChats += chatJid
                lastFanOutAt = at
            }
            at
        }
        val wait = startAt - nowMs()
        if (wait > 0L) delay(wait)
    }

    /** Tests: drops a waiting retry and any lane state, so nothing runs into the next test. */
    internal fun resetForTest() {
        synchronized(fanOutChats) {
            fanOutChats.clear()
            lastFanOutAt = null
        }
        retryTimers.values.forEach { it.cancel() }
        retryTimers.clear()
        retryAt.clear()
        awaitingAck.values.forEach { it.cancel() }
        awaitingAck.clear()
        earlyAcks.clear()
        waitForServerAck = true
        ackTimeout = { ACK_TIMEOUT_MS }
        synchronized(lanes) {
            lanes.values.forEach { it.cancel() }
            lanes.clear()
            dirtyChats.clear()
        }
        preparing.clear()
        preUploads.values.forEach { it.job.cancel() }
        preUploads.clear()
        cancelledUploads.clear()
        uploadCanceller = {}
        uploadCancelClearer = {}
    }

    /** Starts [chatJid]'s lane again in [delayMs], in place of any timer the chat already had. */
    private fun scheduleRetry(context: Context, chatJid: String, delayMs: Long) {
        val timer = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            delay(delayMs)
            retryTimers.remove(chatJid, coroutineContext[Job])
            // Offline by then: the reconnect starts every lane again.
            startLane(context, chatJid)
        }
        retryTimers.put(chatJid, timer)?.cancel()
        timer.start()
    }

    /**
     * Tells the bridge what the replied-to message is, so the quote reaches WhatsApp as a voice
     * note, photo, poll and so on instead of empty text. Built again on every try, so it also
     * works for a reply that waited in the queue across a restart. Phone-only; never fails a send.
     */
    private suspend fun sendQuoteHint(dao: WaDao, send: OutboxSend) {
        val quotedId = when (send) {
            is OutboxSend.Text -> send.quotedId
            is OutboxSend.Contact -> send.quotedId
            is OutboxSend.Location -> send.quotedId
            is OutboxSend.Media -> send.quotedId
        }
        if (quotedId.isBlank()) return
        runCatching {
            val quoted = dao.getMessage(quotedId) ?: return
            val poll = if (quoted.msgType == "POLL") dao.getPoll(quotedId) else null
            Whatsbridge.setQuoteHint(quotedId, quoteHintJson(quoted, poll))
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            // An older native build without the call, or a missing row: the reply still goes, with a text quote.
            Log.w(TAG, "quote hint skipped: ${it.javaClass.simpleName}")
        }
    }

    /** The bridge call for one queued message, under its own id. Throws when it didn't go out. */
    private suspend fun sendNow(context: Context, dao: WaDao, messageId: String, send: OutboxSend) {
        // Part A4.5: every try goes under the id the message was written with. A blank one would
        // let the bridge pick a new id on each try, and a retry could arrive as a second copy.
        check(messageId.isNotBlank()) { "queued message has no id" }
        WaRealtimeService.markChatReadBeforeOutboundReplyIfNeeded(dao, send.chatJid)
        sendQuoteHint(dao, send)
        val sentId = when (send) {
            is OutboxSend.Text -> Whatsbridge.sendTextMessage(
                send.chatJid,
                send.text,
                send.quotedId,
                send.quotedSender,
                send.quotedBody,
                send.mentionsCsv,
                send.ghostTyping,
                send.linkPreviewJson,
                messageId,
                send.forwardingScore
            )
            is OutboxSend.Contact -> Whatsbridge.sendContactMessage(
                send.chatJid,
                send.displayName,
                send.vcard,
                send.quotedId,
                send.quotedSender,
                send.quotedBody,
                messageId,
                send.forwardingScore
            )
            is OutboxSend.Location -> Whatsbridge.sendLocationMessage(
                send.chatJid,
                send.latitude,
                send.longitude,
                send.name,
                send.address,
                send.url,
                send.quotedId,
                send.quotedSender,
                send.quotedBody,
                messageId,
                send.forwardingScore
            )
            is OutboxSend.Media -> fileLocks.getOrPut(send.filePath) { Mutex() }.withLock {
                if (!File(send.filePath).let { it.exists() && it.length() > 0L }) {
                    throw MediaFileGone(send.filePath)
                }
                if (send.width > 0 || send.thumbnailPath.isNotBlank() || send.albumParentId.isNotBlank()) {
                    // Used once, by the send right after it.
                    runCatching {
                        Whatsbridge.setOutboundMediaMeta(
                            send.filePath,
                            send.width,
                            send.height,
                            send.thumbnailPath,
                            send.albumParentId,
                            send.albumImageCount,
                            send.albumVideoCount
                        )
                    }
                }
                if (send.soundPath.isNotBlank() && File(send.soundPath).let { it.exists() && it.length() > 0L }) {
                    // Used once, by the sticker send right after it.
                    runCatching {
                        Whatsbridge.setOutboundStickerSound(
                            send.filePath,
                            send.soundPath,
                            send.soundMimeType,
                            send.soundDurationSec
                        )
                    }
                }
                Whatsbridge.sendMediaMessage(
                    send.chatJid,
                    send.filePath,
                    send.mimeType,
                    send.caption,
                    send.wireMode,
                    send.isVoiceNote,
                    send.durationSec,
                    send.waveformCsv,
                    send.quotedId,
                    send.quotedSender,
                    send.quotedBody,
                    messageId,
                    send.forwardingScore,
                    send.reuseMediaFromId
                )
            }
        }
        check(sentId.isNotBlank()) { "send returned no id" }
        if (sentId != messageId) {
            // Can't happen with a bridge that honours the id; keep the bubble's id either way.
            Log.w(TAG, "bridge sent $messageId as $sentId")
        }
    }

    private fun cleanUp(row: OutboxEntity) {
        retryAt.remove(row.messageId)
        UploadProgress.clear(row.messageId)
        if (cancelledUploads.remove(row.messageId)) runCatching { uploadCancelClearer(row.messageId) }
        awaitingAck.remove(row.messageId)?.cancel()
        if (row.kind != OutboxSend.KIND_MEDIA) return
        dropPreUpload(row.messageId)
        val thumb = (OutboxSend.fromJson(row.kind, row.payloadJson) as? OutboxSend.Media)?.thumbnailPath
        if (!thumb.isNullOrBlank()) runCatching { File(thumb).delete() }
    }
}

internal enum class QueuedRowAction { SEND, DROP, WAIT_FOR_RETRY }

/** What to do with an outbox row, given its message's delivery status (null = message deleted). */
internal fun resolveQueuedRowAction(deliveryStatus: String?): QueuedRowAction = when {
    deliveryStatus == null -> QueuedRowAction.DROP
    // A receipt or a history sync already shows it reached WhatsApp.
    WaDao.deliveryRank(deliveryStatus) >= 1 -> QueuedRowAction.DROP
    deliveryStatus == OutboxStatus.FAILED -> QueuedRowAction.WAIT_FOR_RETRY
    else -> QueuedRowAction.SEND
}

/** The file to send was deleted or emptied: no retry can send it. */
internal class MediaFileGone(path: String) : IllegalStateException("media file is gone: $path")

internal sealed class SendFailure {
    /** The connection went away mid-send. Doesn't count as a try. */
    data object ConnectionLost : SendFailure()
    /** WhatsApp (or the bridge) said no while connected. */
    data class Rejected(val attempts: Int, val giveUp: Boolean) : SendFailure()
}

/** [permanent]: trying again can't help (the file is gone), so it is marked not sent at once. */
/**
 * Nack codes where the same message can go through on another try: 420/421 (the engine fixes its
 * group or device list from the nack), 500 and 503 (WhatsApp's side was busy). Anything else, such
 * as 463 (needs a token), 479 (bad format) or 400/404, won't change by sending again, so the
 * message shows "Not sent" at once and waits for the user.
 */
internal fun isRetryableNack(code: String): Boolean = code.trim() in setOf("420", "421", "500", "503")

internal fun classifySendFailure(previousAttempts: Int, stillConnected: Boolean, permanent: Boolean = false): SendFailure {
    if (!stillConnected && !permanent) return SendFailure.ConnectionLost
    val attempts = previousAttempts + 1
    return SendFailure.Rejected(attempts, giveUp = permanent || attempts >= MessageOutbox.MAX_ATTEMPTS)
}

/**
 * Part A4.6: when a fan-out copy may start. A chat the run already reached, or the run's first,
 * goes [now]; the run's [chatsSoFar]th new chat starts [gap] after the previous new chat's
 * start ([lastNewChatAt]), or now if that is already past.
 */
internal fun fanOutStartAt(
    alreadyReached: Boolean,
    chatsSoFar: Int,
    lastNewChatAt: Long?,
    now: Long,
    gap: (Int) -> Long
): Long {
    if (alreadyReached || chatsSoFar == 0 || lastNewChatAt == null) return now
    return maxOf(now, lastNewChatAt + gap(chatsSoFar))
}

/**
 * Part A4.4: the pause before trying a turned-down message again, after its [attempts]th try:
 * 2 s, 5 s, 15 s, then 60 s. After [MessageOutbox.MAX_ATTEMPTS] tries it is marked not sent.
 */
internal fun retryDelayMs(attempts: Int): Long = when {
    attempts <= 1 -> 2_000L
    attempts == 2 -> 5_000L
    attempts == 3 -> 15_000L
    else -> 60_000L
}

/**
 * How long a send waits before it starts (Part A4.2). Only a backlog waits: a message that was
 * already queued when the last send started goes [gapMs] after that start. A message written
 * since then goes at once, as do the first message and any after a quiet spell.
 */
internal fun backlogWaitMs(rowCreatedAt: Long, lastSendStartedAt: Long, nowMs: Long, gapMs: Long): Long {
    if (lastSendStartedAt <= 0L || rowCreatedAt > lastSendStartedAt) return 0L
    return (lastSendStartedAt + gapMs - nowMs).coerceAtLeast(0L)
}

/**
 * True when a message at [timestamp] in [chatJid] must wait for one written before it whose
 * file is still being prepared ([preparing] holds chat and time of each), so the chat keeps its
 * order (Part A4.2).
 */
internal fun isHeldBehind(preparing: Collection<Pair<String, Long>>, chatJid: String, timestamp: Long): Boolean =
    preparing.any { (chat, ts) -> chat == chatJid && ts < timestamp }

/**
 * Part A4.3: whether a queued photo or video uploads early. Not while offline (it uploads at its
 * turn), and not a forward that points at the copy already on WhatsApp's servers.
 */
internal fun shouldPreUpload(send: OutboxSend.Media, connected: Boolean): Boolean =
    connected && send.reuseMediaFromId.isBlank() && send.filePath.isNotBlank()

/** Gap between messages when a backlog goes out, so it isn't one burst. */
internal fun backlogGapMs(random: Random): Long = 400L + random.nextLong(500L)

/** Clocks this far behind WhatsApp are not followed, so one bad timestamp can't push every reply ahead. */
internal const val MAX_OUTGOING_CLOCK_CATCH_UP_MS = 15L * 60L * 1000L

/**
 * The time to save a message we send (#674). Normally the phone's clock, but if the newest message
 * in the chat is already later (the phone runs a little behind WhatsApp's servers), it goes 1 ms
 * after it so the reply shows below. A far-off newest time is ignored.
 */
internal fun orderedOutgoingTimestamp(nowMs: Long, latestInChatMs: Long?): Long {
    if (latestInChatMs == null || latestInChatMs < nowMs) return nowMs
    if (latestInChatMs - nowMs > MAX_OUTGOING_CLOCK_CATCH_UP_MS) return nowMs
    return latestInChatMs + 1
}
