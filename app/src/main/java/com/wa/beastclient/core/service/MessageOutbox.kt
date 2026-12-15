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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Delivery states of a message that hasn't reached WhatsApp yet. */
object OutboxStatus {
    /** Waiting for a connection (clock). */
    const val PENDING = "PENDING"
    /** WhatsApp turned it down several times while connected; waits for Retry. */
    const val FAILED = "FAILED"
}

/** One queued send: everything the bridge call needs, stored as JSON in the outbox row. */
sealed class OutboxSend {
    abstract val chatJid: String
    abstract val kind: String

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
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED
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
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED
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
        val forwardingScore: Int = Whatsbridge.NOT_FORWARDED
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
        val albumVideoCount: Int = 0
    ) : OutboxSend() {
        override val kind = KIND_MEDIA
    }

    fun toJson(): String = JSONObject().apply {
        put("chatJid", chatJid)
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
                    forwardingScore = fwd
                )
                KIND_CONTACT -> Contact(chat, o.getString("displayName"), o.getString("vcard"), qid, qs, qb, fwd)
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
                    forwardingScore = fwd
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
                    albumVideoCount = o.optInt("albumVideoCount")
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
 * while connected counts; after [MAX_ATTEMPTS] the message is marked [OutboxStatus.FAILED] and
 * waits for the user to tap Retry.
 */
object MessageOutbox {
    private const val TAG = "MessageOutbox"
    internal const val MAX_ATTEMPTS = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val flushLock = Mutex()
    @Volatile private var retryJob: Job? = null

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
    fun canSendNow(): Boolean =
        !StealthMatrixManager.config.value.offlineMode &&
            runCatching { Whatsbridge.isConnected() && Whatsbridge.isLoggedIn() }.getOrDefault(false)

    /**
     * Bubbles shown before their file is ready (Part A4.1): a photo being compressed, a video
     * being converted. Kept in memory, and in [PREPARING_PREFS] so one left behind by a crash can
     * be cleaned up on the next start ([sweepAbandonedPlaceholders]).
     */
    private val preparing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private const val PREPARING_PREFS = "outbox_preparing"
    internal const val BUBBLE_TARGET_MS = 50L
    private const val KEY_PREPARING_IDS = "ids"

    /** True while [messageId] is a bubble whose file is still being prepared. */
    fun isPreparing(messageId: String): Boolean = messageId in preparing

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
        preparing += pending.id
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
        if (!preparing.remove(messageId)) return
        withContext(NonCancellable) {
            rememberPreparing(context, messageId, add = false)
            val dao = WaUiDatabase.getInstance(context).waDao()
            // The file it shows belongs to the sender, so it isn't deleted here.
            if (dao.getOutboxRow(messageId) == null) dao.deleteMessagePermanentlyFromDb(messageId)
        }
    }

    /**
     * Removes bubbles left by a crash while their file was being prepared. They can't be sent
     * (what to send was never saved), so they go, like a send that failed before it started.
     */
    suspend fun sweepAbandonedPlaceholders(context: Context) {
        val prefs = runCatching { AccountManager.getScopedPreferences(context, PREPARING_PREFS) }.getOrNull() ?: return
        val saved = prefs.getStringSet(KEY_PREPARING_IDS, emptySet()).orEmpty()
        val abandoned = saved.filterNot { it in preparing }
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
        startedAtMs: Long = 0L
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
            val pending = message.copy(deliveryStatus = OutboxStatus.PENDING)
            // If this throws, the bubble is still "preparing", so the sender's release() removes it.
            val kept = dao.enqueueReservedOutgoingMessage(pending, row)
            preparing.remove(message.id)
            rememberPreparing(context, message.id, add = false)
            if (!kept) {
                cleanUp(row)
                return pending
            }
            flushDetached(context)
            return dao.getMessage(pending.id) ?: pending
        }
        // #674: our clock can run behind WhatsApp's. Keep a reply below the message it answers.
        val latestInChat = runCatching { dao.getLatestMessageForChat(message.chatJid)?.timestamp }.getOrNull()
        val pending = message.copy(
            deliveryStatus = OutboxStatus.PENDING,
            timestamp = orderedOutgoingTimestamp(message.timestamp, latestInChat)
        )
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
        noteBubbleTime(pending.msgType, startedAtMs)
        flushDetached(context)
        return dao.getMessage(pending.id) ?: pending
    }

    /**
     * Sends on the outbox's own scope and waits for it. Leaving the chat cancels the caller, not
     * the send, so a message that went out is always marked sent.
     */
    private suspend fun flushDetached(context: Context) {
        val appCtx = context.applicationContext
        scope.launch { flush(appCtx) }.join()
    }

    /** Sends what's waiting, in the background. Safe to call often. */
    fun kick(context: Context) {
        val appCtx = context.applicationContext
        scope.launch { flush(appCtx) }
    }

    /** Puts a failed message back in the queue and tries it now. */
    suspend fun retry(context: Context, messageId: String) {
        val dao = WaUiDatabase.getInstance(context).waDao()
        val row = dao.getOutboxRow(messageId) ?: return
        dao.updateOutboxAttempt(messageId, attempts = 0, lastError = "")
        dao.markUnsent(row.messageId, OutboxStatus.PENDING)
        flushDetached(context)
    }

    /** True when [messageId] hasn't gone out yet (so there is nothing to revoke or edit remotely). */
    suspend fun isQueued(context: Context, messageId: String): Boolean =
        isPreparing(messageId) || WaUiDatabase.getInstance(context).waDao().getOutboxRow(messageId) != null

    /** Changes the text of a message that hasn't gone out yet. False if it already went out. */
    suspend fun editQueuedText(context: Context, messageId: String, newText: String): Boolean =
        flushLock.withLock {
            val dao = WaUiDatabase.getInstance(context).waDao()
            val row = dao.getOutboxRow(messageId) ?: return@withLock false
            val send = OutboxSend.fromJson(row.kind, row.payloadJson) as? OutboxSend.Text
                ?: return@withLock false
            val msg = dao.getMessage(messageId) ?: return@withLock false
            dao.updateOutboxPayload(messageId, send.copy(text = newText).toJson())
            // Not "edited": the other person will only ever see this text.
            dao.upsertMessage(msg.copy(body = newText))
            true
        }

    suspend fun flush(context: Context) {
        if (!canSendNow()) return
        val dao = WaUiDatabase.getInstance(context).waDao()
        var retryAfterMs = 0L
        flushLock.withLock {
            // A message that failed this round holds back the later ones in its chat, so the
            // other person never gets them out of order.
            val blockedChats = HashSet<String>()
            var sentThisRound = 0
            for (row in dao.getOutbox()) {
                if (!canSendNow()) return@withLock
                if (row.chatJid in blockedChats) continue
                val msg = dao.getMessage(row.messageId)
                when (resolveQueuedRowAction(msg?.deliveryStatus)) {
                    QueuedRowAction.DROP -> {
                        dao.deleteOutboxRow(row.messageId)
                        cleanUp(row)
                        continue
                    }
                    // Like WhatsApp, a message marked not sent doesn't hold back the next ones.
                    QueuedRowAction.WAIT_FOR_RETRY -> continue
                    QueuedRowAction.SEND -> Unit
                }
                val send = OutboxSend.fromJson(row.kind, row.payloadJson)
                if (send == null) {
                    Log.w(TAG, "unreadable outbox row ${row.messageId} (${row.kind}); marking not sent")
                    dao.updateOutboxAttempt(row.messageId, MAX_ATTEMPTS, "unreadable")
                    dao.markUnsent(row.messageId, OutboxStatus.FAILED)
                    continue
                }
                // A backlog goes out a little apart rather than in one burst.
                if (sentThisRound > 0) delay(backlogGapMs(Random.Default))
                val error = runCatching { sendNow(context, dao, row.messageId, send) }.exceptionOrNull()
                if (error == null) {
                    dao.markOutboxSent(row.messageId)
                    cleanUp(row)
                    sentThisRound++
                    continue
                }
                val stillConnected = canSendNow()
                when (val outcome = classifySendFailure(row.attempts, stillConnected)) {
                    is SendFailure.ConnectionLost -> {
                        Log.i(TAG, "connection dropped while sending ${row.messageId}; will resend under the same id")
                        return@withLock
                    }
                    is SendFailure.Rejected -> {
                        val reason = error.message.orEmpty().take(300)
                        dao.updateOutboxAttempt(row.messageId, outcome.attempts, reason)
                        blockedChats += row.chatJid
                        if (outcome.giveUp) {
                            AppLogManager.log("WARN", TAG, "message ${row.messageId} not sent after ${outcome.attempts} tries: $reason")
                            dao.markUnsent(row.messageId, OutboxStatus.FAILED)
                        } else {
                            val wait = retryDelayMs(outcome.attempts)
                            retryAfterMs = if (retryAfterMs == 0L) wait else minOf(retryAfterMs, wait)
                        }
                    }
                }
            }
        }
        if (retryAfterMs > 0L) scheduleRetry(context.applicationContext, retryAfterMs)
    }

    private fun scheduleRetry(context: Context, delayMs: Long) {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            delay(delayMs)
            flush(context)
        }
    }

    /** The bridge call for one queued message, under its own id. Throws when it didn't go out. */
    private suspend fun sendNow(context: Context, dao: WaDao, messageId: String, send: OutboxSend) {
        WaRealtimeService.markChatReadBeforeOutboundReplyIfNeeded(dao, send.chatJid)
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
            is OutboxSend.Media -> {
                check(File(send.filePath).let { it.exists() && it.length() > 0L }) {
                    "media file is gone: ${send.filePath}"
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
        if (row.kind != OutboxSend.KIND_MEDIA) return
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

internal sealed class SendFailure {
    /** The connection went away mid-send. Doesn't count as a try. */
    data object ConnectionLost : SendFailure()
    /** WhatsApp (or the bridge) said no while connected. */
    data class Rejected(val attempts: Int, val giveUp: Boolean) : SendFailure()
}

internal fun classifySendFailure(previousAttempts: Int, stillConnected: Boolean): SendFailure {
    if (!stillConnected) return SendFailure.ConnectionLost
    val attempts = previousAttempts + 1
    return SendFailure.Rejected(attempts, giveUp = attempts >= MessageOutbox.MAX_ATTEMPTS)
}

/** Wait before trying a turned-down message again: 5 s, then 15 s. */
internal fun retryDelayMs(attempts: Int): Long = if (attempts <= 1) 5_000L else 15_000L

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
