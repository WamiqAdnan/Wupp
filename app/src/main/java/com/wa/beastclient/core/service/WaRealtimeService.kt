package com.wa.beastclient.core.service

import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.LocusIdCompat
import com.wa.beastclient.BubbleChatActivity
import com.wa.beastclient.MainActivity
import com.wa.beastclient.BuildConfig
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.linkpreview.LinkPreviewData
import com.wa.beastclient.core.linkpreview.LinkPreviewStore
import com.wa.beastclient.core.linkpreview.withLinkPreview
import com.wa.beastclient.core.shortcuts.AppShortcutManager
import com.wa.beastclient.data.db.AccountCacheEntity
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.displayJid
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.ContactUsernameEntity
import com.wa.beastclient.data.db.PollEntity
import com.wa.beastclient.data.db.PollVoteEntity
import com.wa.beastclient.data.db.GroupReceiptEntity
import com.wa.beastclient.data.db.MessageEditEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.UnreadMessageSenderTuple
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.MessageReactionEntity
import com.wa.beastclient.data.db.PresenceLogEntity
import com.wa.beastclient.data.db.ProfileHistoryEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.data.db.BULK_DB_TX_BATCH_SIZE
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.data.db.runChunkedBulkWrites
import com.wa.beastclient.data.db.withChunkedBulkTransactions
import com.wa.beastclient.data.media.CustomStickerStore
import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.data.media.VoiceWaveform
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.data.media.OutboundVideoPreparer
import com.wa.beastclient.data.media.OutboundVideoResult
import com.wa.beastclient.data.media.SoundPoolManager
import com.wa.beastclient.data.media.StickerFavoritesStore
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.ViewOnceLinkResolution
import com.wa.beastclient.domain.accounts.resolveViewOnceLinkOutcome
import java.util.concurrent.atomic.AtomicBoolean
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.domain.mentions.UnreadMentionManager
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.domain.contacts.MemberLabelStore
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.components.isOwnStatusSender
import com.wa.bridge.whatsbridge.NativeBridgeCallback
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class BridgeStatus(
    val engineReady: Boolean = false,
    val isLoggedIn: Boolean = false,
    val connectionState: String = "INITIALIZING",
    val ownJid: String = "",
    val ownLid: String = "",
    val latestQrCode: String? = null,
    val latestPairCode: String? = null,
    val syncProgressPct: Int = 0,
    val isSyncing: Boolean = false,
    val lastError: String? = null,
    val isAndroidCompanion: Boolean = false,
    val hasPendingModeMigration: Boolean = false,
    /**
     * Logged in on the strength of the account the app remembers from last time, before the
     * engine has opened its own store (A9.4). Lets the chat list show at once; ENGINE_READY then
     * confirms it or sends the user to the link screen.
     */
    val identityFromCache: Boolean = false
)

/**
 * The status to show before the engine is up (A9.4). An account that was linked last time
 * ([cachedOwnJid] not blank) opens straight to its stored chats as "Connecting", instead of a
 * spinner until the engine has opened its store. Anything the engine already reported wins.
 */
internal fun seedBridgeStatusFromCache(
    current: BridgeStatus,
    cachedOwnJid: String,
    offlineMode: Boolean
): BridgeStatus {
    val own = cachedOwnJid.trim()
    if (current.engineReady || current.isLoggedIn || own.isBlank()) return current
    return current.copy(
        isLoggedIn = true,
        ownJid = own,
        connectionState = if (offlineMode) "OFFLINE_PAUSED" else "CONNECTING",
        identityFromCache = true
    )
}

data class UnreadDividerState(
    val chatJid: String,
    val unreadCount: Int,
    val firstUnreadMessageId: String
)

/** A media bubble shown before its file was ready (Part A4.1). */
data class OutboundReservation(val messageId: String, val chatJid: String)

/**
 * Resolves the UI message type and bridge upload wire mode for outbound attachments.
 * Images and videos remain native IMAGE/VIDEO messages even when [OutboundQualityMode.ORIGINAL]
 * is active so photos with captions render as inline image bubbles instead of FILE document cards.
 */
internal fun resolveOutboundMediaDispatch(
    mimeType: String,
    qualityMode: OutboundQualityMode,
    isVoiceNote: Boolean
): Pair<String, String> = when {
    isVoiceNote -> "PTT" to qualityMode.wireValue
    qualityMode == OutboundQualityMode.GIF -> "GIF" to OutboundQualityMode.GIF.wireValue
    qualityMode == OutboundQualityMode.STICKER || (mimeType.equals("image/webp", ignoreCase = true) && qualityMode.wireValue == "sticker") -> "STICKER" to "sticker"
    mimeType.startsWith("video/", ignoreCase = true) -> {
        val wireMode = if (qualityMode == OutboundQualityMode.ORIGINAL) {
            OutboundQualityMode.HD.wireValue
        } else {
            qualityMode.wireValue
        }
        "VIDEO" to wireMode
    }
    mimeType.equals("text/vcard", ignoreCase = true) || mimeType.equals("text/x-vcard", ignoreCase = true) -> "CONTACT" to "document"
    mimeType.startsWith("image/", ignoreCase = true) -> "IMAGE" to qualityMode.wireValue
    qualityMode == OutboundQualityMode.ORIGINAL -> "DOCUMENT" to OutboundQualityMode.ORIGINAL.wireValue
    mimeType.startsWith("audio/", ignoreCase = true) -> "AUDIO" to qualityMode.wireValue
    else -> "DOCUMENT" to qualityMode.wireValue
}

/**
 * Formats the local MessageEntity body for outbound media.
 * Documents preserve the filename on line 1 and optional caption on line 2 so
 * DocumentMessageCard never renders a user caption as a broken filename.
 */
internal fun formatOutboundMediaBody(
    msgType: String,
    caption: String,
    fileName: String
): String {
    val cleanCaption = caption.trim()
    val cleanFileName = fileName.trim()
    return if (msgType.equals("DOCUMENT", ignoreCase = true)) {
        when {
            cleanFileName.isNotEmpty() && cleanCaption.isNotEmpty() -> "$cleanFileName\n$cleanCaption"
            cleanFileName.isNotEmpty() -> cleanFileName
            else -> cleanCaption
        }
    } else {
        cleanCaption
    }
}

internal fun resolveEngineReadyBridgeStatus(
    current: BridgeStatus,
    eventLoggedIn: Boolean,
    eventOwnJid: String,
    nativeLoggedIn: Boolean,
    nativeOwnJid: String,
    offlineMode: Boolean
): BridgeStatus {
    // A remembered identity (A9.4) is only a guess until the engine says so: don't let it keep
    // a session the engine no longer has logged in.
    val fallbackOwn = if (current.identityFromCache) "" else current.ownJid
    val own = eventOwnJid.trim().ifBlank { nativeOwnJid.trim() }.ifBlank { fallbackOwn }
    val loggedIn = eventLoggedIn || nativeLoggedIn || own.isNotBlank()
    val offlinePaused = loggedIn && offlineMode
    return current.copy(
        engineReady = true,
        isLoggedIn = loggedIn,
        identityFromCache = false,
        ownJid = if (loggedIn) own else "",
        connectionState = when {
            !loggedIn -> "AWAITING_PAIR"
            offlinePaused -> "OFFLINE_PAUSED"
            else -> "CONNECTING"
        }
    )
}

/** What the WhatsApp link needs when the phone's default network becomes available. */
internal enum class NetworkReaction {
    /** Nothing: the link is fine, or a reaction ran moments ago. */
    NONE,
    /** The link is down: reset the socket so it reconnects now. */
    RESET_SOCKET,
    /** The link is up on a network the phone just left: reconnect on the new one. */
    RECONNECT_ON_NEW_NETWORK
}

/**
 * Holds events that must wait for a staged View Once link to finish, without blocking the
 * consumer that owns them.
 *
 * The old consumers suspended on the migration gate inline. `CONNECTION_STATE: CONNECTED` is the
 * event that opens that gate, and it shares the realtime channel with ordinary events, so any
 * ordinary event queued just before it deadlocked the link on "Finishing link...". This buffer
 * lets bypass events through immediately, keeps held events in arrival order, and releases them
 * (or drops them if the link was cancelled) once their gate settles.
 *
 * Not thread-safe: each consumer coroutine owns its own instance.
 */
internal class GatedEventBuffer<T> {
    private val held = ArrayDeque<T>()

    /** The gate the held events are waiting on, or null when nothing is held. */
    var heldGate: CompletableDeferred<Boolean>? = null
        private set

    val heldCount: Int get() = held.size

    /** Returns the events that can be dispatched now, in order. */
    suspend fun accept(
        event: T,
        isBypass: Boolean,
        currentGate: CompletableDeferred<Boolean>?
    ): List<T> {
        val ready = releaseIfSettled().toMutableList()
        when {
            isBypass -> ready.add(event)
            currentGate != null && !currentGate.isCompleted -> {
                held.addLast(event)
                heldGate = currentGate
            }
            // An older batch is still waiting: queue behind it so order is kept.
            held.isNotEmpty() -> held.addLast(event)
            else -> ready.add(event)
        }
        return ready
    }

    /**
     * Once the held gate has settled, returns the held events if the link finished
     * (`true`) or drops them if it was cancelled (`false`). Returns nothing while pending.
     */
    suspend fun releaseIfSettled(): List<T> {
        val gate = heldGate ?: return emptyList()
        if (!gate.isCompleted) return emptyList()
        val allowed = runCatching { gate.await() }.getOrDefault(false)
        val out = if (allowed) held.toList() else emptyList()
        held.clear()
        heldGate = null
        return out
    }
}

/**
 * Persistent remoteMessaging foreground service hosting the Rust whatsapp-rust bridge,
 * bounded suspending event lanes (Part A2.5), sync WakeLock, and network switch socket resetter.
 */
class WaRealtimeService : Service() {

    private data class PendingDownloadedMedia(
        val localPath: String,
        val sha256: String,
        val fileSize: Long,
        val waveformCsv: String,
        val isStatus: Boolean,
        val isHistorical: Boolean,
        val isFromMe: Boolean,
        val mediaType: String,
        val mimeType: String
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val eventLanes = KotlinEventLanes(
        onBulkDeliveryPaused = { paused -> Whatsbridge.setBulkDeliveryPaused(paused) }
    )
    private val bridgeEventAckBatcher = BridgeEventAckBatcher(
        scope = serviceScope,
        sendAck = { seqs -> Whatsbridge.ackBridgeEvents(seqs) }
    )
    private val pendingDownloadedMedia = ConcurrentHashMap<String, PendingDownloadedMedia>()
    private lateinit var dao: WaDao
    private var wakeLock: PowerManager.WakeLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    /**
     * The default network last reported, kept across a loss so the next one can be compared with
     * it. Only touched on the connectivity callback thread.
     */
    private var lastDefaultNetwork: Network? = null
    @Volatile
    private var lastNetworkResetMs: Long = 0L
    /** Follow-up reconnects after a network change (A7.2); one at a time, restarted on each change. */
    @Volatile
    private var networkRecoveryJob: Job? = null
    private var linkFinishJob: Job? = null
    private var pairCodeExpiryJob: Job? = null
    private val pushnameCache = ConcurrentHashMap<String, String>()
    private val requestedAvatarJids = ConcurrentHashMap.newKeySet<String>()
    private val pendingAvatarBatch = ConcurrentHashMap.newKeySet<String>()

    private fun rememberPushname(jid: String, name: String) {
        if (jid.isBlank() || name.isBlank()) return
        if (pushnameCache.size >= 4096 && !pushnameCache.containsKey(jid)) {
            pushnameCache.clear()
        }
        pushnameCache.putIfAbsent(jid, name)
    }
    private var avatarBatchFlushJob: Job? = null
    private val avatarBatchLock = Any()
    @Volatile
    private var lastWatchdogReconnectMs: Long = 0L
    @Volatile
    private var watchdogConsecutiveFailures: Int = 0
    @Volatile
    private var nextEphemeralExpiryMs: Long? = null
    @Volatile
    private var lastAvatarSyncElapsedMs: Long = 0L
    @Volatile
    private var lastLidHealElapsedMs: Long = 0L
    @Volatile
    private var lastStatusSweepElapsedMs: Long = 0L
    /** #676: the HD copy of a status kept before its normal copy arrived, by the normal copy's id. */
    private val hdStatusCopyByParent = ConcurrentHashMap<String, String>()
    private val typingExpiryJobs = ConcurrentHashMap<String, Job>()
    @Volatile private var lastSeenSaveJob: Job? = null
    private var postConnectSyncJob: Job? = null
    private var missingAvatarSyncJob: Job? = null
    private val orphanEvents = OrphanEventBuffer()
    private val chatAliasToCanonical = ConcurrentHashMap<String, String>()
    private val verifiedCleanDuplicateLids = ConcurrentHashMap.newKeySet<String>()

    private fun markDuplicateLidCleaned(lidJid: String) {
        if (lidJid.isBlank()) return
        if (verifiedCleanDuplicateLids.size >= 4096 && !verifiedCleanDuplicateLids.contains(lidJid)) {
            verifiedCleanDuplicateLids.clear()
        }
        verifiedCleanDuplicateLids.add(lidJid)
    }

    private suspend fun mergeDuplicateAliasIfUnverified(canonicalJid: String, duplicateJid: String) {
        if (duplicateJid.isBlank() || canonicalJid.isBlank() || canonicalJid == duplicateJid) return
        if (verifiedCleanDuplicateLids.contains(duplicateJid)) return
        dao.mergeDuplicateChatAlias(canonicalJid = canonicalJid, duplicateJid = duplicateJid)
        markDuplicateLidCleaned(duplicateJid)
    }

    private fun metaAiPrefs() = AccountManager.getScopedPreferences(applicationContext, ALIAS_PREFS_NAME)

    private fun savedActiveMetaAiJid(): String? =
        metaAiPrefs().getString(MetaAiJids.PREFS_KEY_ACTIVE, null)?.takeIf { it.isNotBlank() }

    private fun getActiveMetaAiJid(): String = savedActiveMetaAiJid() ?: MetaAiJids.LEGACY_BOT_JID

    /** Saves the active Meta AI id. Writes only when the value actually changes. */
    private fun setActiveMetaAiJid(jid: String) {
        if (savedActiveMetaAiJid() == jid) return
        metaAiPrefs().edit().putString(MetaAiJids.PREFS_KEY_ACTIVE, jid).apply()
    }

    private suspend fun canonicalizeAndMergeAlias(
        rawJid: String,
        rawAltJid: String,
        nameHint: String? = null
    ): String {
        val jid = stripJidDevice(rawJid)
        // Someone else's chat never pairs with your own number or LID (it would land in "You").
        val alt = stripJidDevice(rawAltJid).let { if (isMixedSelfPair(jid, it)) "" else it }
        if (jid.isBlank()) return jid
        if (jid.endsWith("@g.us") || jid.endsWith("@newsletter") || jid == "status@broadcast") {
            return jid
        }
        val activeMeta = savedActiveMetaAiJid()
        val effectiveName = nameHint?.takeIf { it.isNotBlank() } ?: pushnameCache[jid] ?: pushnameCache[alt]
        if (MetaAiJids.isFreshBotJid(jid) &&
            MetaAiJids.canPromote(jid, listOf(effectiveName, dao.getChat(jid)?.name, dao.getContact(jid)?.name))
        ) {
            setActiveMetaAiJid(MetaAiJids.normalizeBot(jid))
        }
        val currentMeta = savedActiveMetaAiJid()
        val isMetaAiJid = MetaAiJids.isMetaAi(jid, effectiveName, currentMeta) ||
            (alt.isNotBlank() && MetaAiJids.isMetaAi(alt, effectiveName, currentMeta))
        if (isMetaAiJid) {
            var target = getActiveMetaAiJid()
            // Legacy Meta AI is a dead endpoint. If a working @bot id is in play, adopt it as the
            // canonical target so the live chat is never merged into (buried behind) the dead one.
            if (MetaAiJids.isLegacy(target)) {
                val freshIncoming = listOf(jid, alt)
                    .firstOrNull { it.isNotBlank() && MetaAiJids.isFreshBotJid(it) }
                if (freshIncoming != null) {
                    target = MetaAiJids.normalizeBot(freshIncoming)
                    setActiveMetaAiJid(target)
                }
            }
            listOf(jid, alt)
                .filter { it.isNotBlank() && it != target }
                .distinct()
                .forEach { dup ->
                    mergeDuplicateAliasIfUnverified(canonicalJid = target, duplicateJid = dup)
                    if (activeChatJid.value == dup) activeChatJid.value = target
                }
            pushnameCache[target] = "Meta AI"
            return target
        }
        val mapped = when {
            jid.endsWith("@lid") && alt.endsWith("@s.whatsapp.net") -> {
                rememberAndPersistAlias(applicationContext, lidJid = jid, pnJid = alt)
                mergeDuplicateAliasIfUnverified(canonicalJid = alt, duplicateJid = jid)
                pushnameCache[jid]?.let { n -> rememberPushname(alt, n) }
                if (activeChatJid.value == jid) activeChatJid.value = alt
                alt
            }
            jid.endsWith("@s.whatsapp.net") && alt.endsWith("@lid") -> {
                rememberAndPersistAlias(applicationContext, lidJid = alt, pnJid = jid)
                mergeDuplicateAliasIfUnverified(canonicalJid = jid, duplicateJid = alt)
                pushnameCache[alt]?.let { n -> rememberPushname(jid, n) }
                if (activeChatJid.value == alt) activeChatJid.value = jid
                jid
            }
            else -> {
                val cached = persistedLidToPn[jid] ?: chatAliasToCanonical[jid]
                if (cached != null && cached != jid) {
                    mergeDuplicateAliasIfUnverified(canonicalJid = cached, duplicateJid = jid)
                    if (activeChatJid.value == jid) activeChatJid.value = cached
                    cached
                } else {
                    jid
                }
            }
        }
        return mapped
    }

    private suspend fun handleLidPnMappings(json: JSONObject) {
        val arr = json.optJSONArray("mappings") ?: return
        val pairs = ArrayList<Pair<String, String>>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val pn = stripJidDevice(item.optString("pn"))
            val lid = stripJidDevice(item.optString("lid"))
            if (pn.endsWith("@s.whatsapp.net") && lid.endsWith("@lid") && !isMixedSelfPair(lid, pn)) {
                pairs.add(lid to pn)
                if (activeChatJid.value == lid) activeChatJid.value = pn
            }
        }
        if (pairs.isEmpty()) return
        rememberAndPersistAliases(applicationContext, pairs)

        val unverified = pairs.filter { (lid, _) -> !verifiedCleanDuplicateLids.contains(lid) }
        if (unverified.isEmpty()) return
        val localLids = dao.collectLocalLidJids()
        val toMerge = unverified.filter { (lid, _) -> localLids.contains(lid) }
        if (toMerge.isNotEmpty()) {
            WaUiDatabase.getInstance(applicationContext)
                .withChunkedBulkTransactions(toMerge, BULK_DB_TX_BATCH_SIZE) { chunk ->
                    for ((lid, pn) in chunk) {
                        dao.mergeDuplicateChatAlias(canonicalJid = pn, duplicateJid = lid)
                    }
                }
        }
        for ((lid, _) in unverified) {
            markDuplicateLidCleaned(lid)
        }
    }

    private suspend fun healDuplicateLidChatsLocally(queryRustBridge: Boolean) {
        loadPersistedAliases(applicationContext)
        val localLids = dao.collectLocalLidJids()
        if (localLids.isNotEmpty()) {
            for ((lid, pn) in persistedLidToPn.entries.toList()) {
                if (lid.endsWith("@lid") && pn.endsWith("@s.whatsapp.net") && localLids.contains(lid) &&
                    !isMixedSelfPair(lid, pn)
                ) {
                    dao.mergeDuplicateChatAlias(canonicalJid = pn, duplicateJid = lid)
                    markDuplicateLidCleaned(lid)
                }
            }
        }
        val allChatsSnapshot = dao.getAllChatsOnce()
        val metaChats = allChatsSnapshot
            .map { stripJidDevice(it.jid) to it.name }
            .filter { (j, n) -> MetaAiJids.isMetaAi(j, n, savedActiveMetaAiJid()) }
        if (metaChats.isNotEmpty()) {
            val target = MetaAiJids.pickActive(savedActiveMetaAiJid(), metaChats)
            if (target != MetaAiJids.LEGACY_BOT_JID) setActiveMetaAiJid(target)
            val metaDupJids = metaChats.map { it.first }.filter { it != target }.distinct()
            metaDupJids.forEach { dup ->
                // Move messages over, then drop the stale row so it can't come back.
                dao.mergeDuplicateChatAlias(canonicalJid = target, duplicateJid = dup)
                markDuplicateLidCleaned(dup)
                if (activeChatJid.value == dup) activeChatJid.value = target
            }
            if (metaDupJids.isNotEmpty()) dao.updateChatName(target, "Meta AI", overwrite = true)
        }
        if (!queryRustBridge) return
        val unresolvedLids = localLids.asSequence()
            .map { stripJidDevice(it) }
            .filter { it.endsWith("@lid") && !persistedLidToPn.containsKey(it) }
            .take(250)
            .toList()
        if (unresolvedLids.isEmpty()) return
        val rawAliases = runCatching {
            Whatsbridge.resolveLocalDmAliasesJson(unresolvedLids.joinToString(","))
        }.getOrDefault("{}")
        val obj = runCatching { JSONObject(rawAliases) }.getOrNull() ?: return
        val resolvedPairs = ArrayList<Pair<String, String>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val lid = stripJidDevice(keys.next())
            val pn = stripJidDevice(obj.optString(lid))
            if (lid.endsWith("@lid") && pn.endsWith("@s.whatsapp.net")) {
                resolvedPairs.add(lid to pn)
            }
        }
        if (resolvedPairs.isEmpty()) return
        rememberAndPersistAliases(applicationContext, resolvedPairs)
        for ((lid, pn) in resolvedPairs) {
            dao.mergeDuplicateChatAlias(canonicalJid = pn, duplicateJid = lid)
            markDuplicateLidCleaned(lid)
            if (activeChatJid.value == lid) activeChatJid.value = pn
        }
    }

    /** One member label update from a label-change message or a history member list (#403). */
    private fun handleMemberLabelUpdate(groupJid: String, entry: JSONObject) {
        if (!groupJid.endsWith("@g.us")) return
        val ids = entry.optJSONArray("memberJids") ?: return
        val memberJids = (0 until ids.length())
            .map { stripJidDevice(ids.optString(it)) }
            .filter { it.isNotBlank() }
        if (memberJids.isEmpty()) return
        MemberLabelStore.record(
            applicationContext,
            groupJid,
            memberJids,
            entry.optString("label"),
            labelTsMs = entry.optLong("labelTsMs", 0L)
        )
    }

    private fun stripJidDevice(rawJid: String): String {
        val trimmed = rawJid.trim()
        val atIdx = trimmed.indexOf('@')
        if (atIdx <= 0) return trimmed
        val user = trimmed.substring(0, atIdx).substringBefore(':')
        val server = trimmed.substring(atIdx + 1)
        return if (user.isNotBlank() && server.isNotBlank()) "$user@$server" else trimmed
    }

    private fun isNumericOrPhoneString(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        var hasDigit = false
        for (ch in trimmed) {
            when {
                ch.isDigit() -> hasDigit = true
                ch == '+' || ch == '-' || ch == ' ' || ch == '(' || ch == ')' -> Unit
                else -> return false
            }
        }
        return hasDigit
    }

    private fun getAliasesForJid(rawJid: String): List<String> {
        val clean = stripJidDevice(rawJid)
        if (clean.isBlank()) return emptyList()
        val aliases = LinkedHashSet<String>()
        persistedLidToPn[clean]?.let { if (it.isNotBlank() && it != clean) aliases.add(it) }
        chatAliasToCanonical[clean]?.let { if (it.isNotBlank() && it != clean) aliases.add(it) }
        if (clean.endsWith("@s.whatsapp.net")) {
            for ((lid, pn) in persistedLidToPn) {
                if (pn == clean && lid.isNotBlank() && lid != clean) {
                    aliases.add(lid)
                }
            }
            for ((alias, canon) in chatAliasToCanonical) {
                if (canon == clean && alias.isNotBlank() && alias != clean) {
                    aliases.add(alias)
                }
            }
        }
        return aliases.toList()
    }

    private suspend fun propagateStatusAndSenderName(
        rawJid: String,
        name: String,
        overwriteStatus: Boolean
    ) {
        val jid = stripJidDevice(rawJid)
        if (jid.isBlank() || name.isBlank()) return
        val targets = buildSet {
            add(jid)
            addAll(getAliasesForJid(jid))
        }
        for (target in targets) {
            val clean = stripJidDevice(target)
            if (clean.isBlank()) continue
            val user = clean.substringBefore("@")
            dao.updateSenderNameForJid(clean, user, name)
            dao.updateGroupReceiptParticipantName(clean, user, name)
            dao.updateStatusSenderNameForJid(clean, user, name, overwrite = overwriteStatus)
            dao.updatePresenceLogContactName(clean, user, name)
            dao.updateProfileHistoryContactName(clean, user, name)
        }
    }

    private suspend fun replayOrphanEvent(eventType: String, payload: JSONObject) {
        when (eventType) {
            "MESSAGE_EDIT" -> handleMessageEdit(payload, allowParkOrphan = false)
            "MESSAGE_REVOKE" -> handleMessageRevoke(payload, allowParkOrphan = false)
            "MESSAGE_REACTION" -> handleReaction(payload, allowParkOrphan = false)
            "MESSAGE_PIN_IN_CHAT" -> handleMessagePinInChat(payload, allowParkOrphan = false)
        }
    }

    private suspend fun drainOrphanEventsForMessage(messageId: String) {
        orphanEvents.drainForMessage(dao, messageId) { eventType, payload ->
            replayOrphanEvent(eventType, payload)
        }
    }

    private suspend fun drainOrphanEventsForMessages(messageIds: Collection<String>) {
        orphanEvents.drainForMessages(dao, messageIds) { eventType, payload ->
            replayOrphanEvent(eventType, payload)
        }
    }

    private suspend fun purgeExpiredEphemeralIfNeeded() {
        if (StealthMatrixManager.config.value.disappearingImmunity) return
        val nowMs = System.currentTimeMillis()
        val cachedExpiry = nextEphemeralExpiryMs
        if (cachedExpiry != null && nowMs < cachedExpiry) {
            return
        }
        while (true) {
            val expiredIds = dao.getExpiredEphemeralMessageIds(nowMs, limit = 500)
            if (expiredIds.isEmpty()) break
            for (id in expiredIds) {
                deleteMessagePermanentlyInternal(applicationContext, dao, id)
            }
            if (expiredIds.size < 500) break
        }
        nextEphemeralExpiryMs = dao.getNextEphemeralExpiryMs() ?: Long.MAX_VALUE
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Go foreground before any slow setup below. A startForegroundService() call only gives
        // the service a few seconds to do this, and the database/migration work after an app
        // update can eat that window and crash the app.
        promoteForeground(appString(R.string.wa_realtime_real_time_sync_starting))
        AccountManager.init(applicationContext)
        cleanupOrphanedMigrationArtifactsOnStartup(applicationContext)
        dao = WaUiDatabase.getInstance(applicationContext).waDao()
        loadPersistedAliases(applicationContext)
        EagerMediaVault.ensureDirectories(applicationContext)
        StealthMatrixManager.init(applicationContext)
        AppLockManager.init(applicationContext)
        UnreadMentionManager.init(applicationContext)
        CallStateManager.init(applicationContext)
        SoundPoolManager.init(applicationContext)

        launchStartupMaintenance()

        startEventConsumer()
        registerNetworkWatcher()
        initializeGoBridge()
        startSocketWatchdog()
    }

    /**
     * Older builds copied received stickers into Pictures/Wupp (#245, #368). Remove those copies
     * once. Only entries Wupp itself created are touched: the export log records which message
     * each one came from, and Android lets an app delete rows it inserted without a permission.
     */
    private suspend fun removeStickersWrongfullyExportedToGallery() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val ctx = applicationContext
        val flags = AccountManager.getScopedPreferences(ctx, "wupp_gallery_exported")
        if (flags.getBoolean(KEY_STICKER_GALLERY_CLEANUP_DONE, false)) return
        val exportedIds = flags.all.keys.filter { it.startsWith("exp_") }.map { it.removePrefix("exp_") }
        var removed = 0
        for (id in exportedIds) {
            val msg = runCatching { dao.getMessage(id) }.getOrNull() ?: continue
            if (!isStickerMedia(msg.msgType, "")) continue
            val name = "Wupp_${msg.id.take(12)}.jpg"
            removed += runCatching {
                ctx.contentResolver.delete(
                    android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf(name, "%Wupp%")
                )
            }.getOrDefault(0)
        }
        flags.edit().putBoolean(KEY_STICKER_GALLERY_CLEANUP_DONE, true).apply()
        if (removed > 0) com.wa.beastclient.core.logging.AppLogManager.log("INFO", TAG, "Removed $removed sticker(s) wrongly saved to the gallery")
    }

    private fun launchStartupMaintenance() {
        serviceScope.launch {
            reloadGroupLocks(applicationContext)
            // Part A4.1: bubbles a crash left while their file was being prepared.
            runCatching { MessageOutbox.sweepAbandonedPlaceholders(applicationContext) }
            runCatching {
                dao.clearAllChatPresence()
                dao.clearFakeTranscripts()
                dao.deleteShowcaseChats()
                dao.deleteShowcaseMessages()
                dao.deleteShowcaseStatuses()
                // Issue #65: Auto-purge expired statuses and remove stale cached files. Kept as
                // long as "Keep statuses for" says (#574), 24 hours by default.
                val statusCutoff = System.currentTimeMillis() - StealthMatrixManager.statusKeepWindowMs()
                val expiredStatuses = dao.getExpiredStatuses(statusCutoff)
                expiredStatuses.forEach { old ->
                    com.wa.beastclient.data.media.MediaThumbs.delete(applicationContext, old.id)
                    old.localMediaPath?.let { path ->
                        runCatching {
                            val f = File(path)
                            if (f.exists() && f.absolutePath.contains("status")) {
                                f.delete()
                            }
                        }
                    }
                }
                dao.purgeExpiredStatusesWithReceipts(statusCutoff)
                removeStickersWrongfullyExportedToGallery()
                dao.deleteEmptyUnknownMessages()
                dao.purgeLegacyDecryptStubMessages()
                dao.deleteOrphanReactions()
                dao.normalizeViewOncePreviews()
                val healPrefs = AccountManager.getScopedPreferences(applicationContext, "wupp_migrations")
                if (!healPrefs.getBoolean("newsletter_unread_healed_v1", false)) {
                    dao.resetInflatedNewsletterUnread()
                    healPrefs.edit().putBoolean("newsletter_unread_healed_v1", true).apply()
                }
                dao.cleanupEmptyProtocolChats()
                // Broadcast list messages from older builds were saved under the hidden list chat.
                dao.moveBroadcastListMessagesToSenders()
                dao.clearStaleUnpinnedPinOrders()
                dao.clearAllOnline()
                dao.clearGroupJidSendersOnMessages()
                dao.clearGroupJidChatSenderPreviews()
                healGroupLastSenderNames()
                healDuplicateLidChatsLocally(queryRustBridge = false)
                dao.getChatsWithReactionPreview().forEach { chat ->
                    val latest = dao.getLatestMessageForChat(chat.jid) ?: return@forEach
                    val realPreview = WaDao.previewTextFor(latest)
                    if (!realPreview.contains(" reacted ")) {
                        val latestSenderName = if (latest.isFromMe) "" else latest.senderName.ifBlank { latest.senderJid.substringBefore("@") }
                        dao.upsertChat(
                            chat.copy(
                                lastMessageId = latest.id,
                                lastMessagePreview = realPreview,
                                lastMessageType = if (latest.isViewOnce) "VIEW_ONCE_${latest.msgType}" else latest.msgType,
                                lastMessageFromMe = latest.isFromMe,
                                lastMessageStatus = latest.deliveryStatus,
                                lastMessageIsDeleted = latest.isDeletedBySender,
                                lastMessageTimestamp = latest.timestamp,
                                lastMessageSenderName = latestSenderName
                            )
                        )
                    }
                }
                dao.getChatsWithBlankPreview().forEach { chat ->
                    val latest = dao.getLatestMessageForChat(chat.jid)
                    if (latest != null) {
                        val latestSenderName = if (latest.isFromMe) "" else latest.senderName.ifBlank { latest.senderJid.substringBefore("@") }
                        dao.upsertChat(
                            chat.copy(
                                lastMessageId = latest.id,
                                lastMessagePreview = WaDao.previewTextFor(latest),
                                lastMessageType = if (latest.isViewOnce) "VIEW_ONCE_${latest.msgType}" else latest.msgType,
                                lastMessageFromMe = latest.isFromMe,
                                lastMessageStatus = latest.deliveryStatus,
                                lastMessageIsDeleted = latest.isDeletedBySender,
                                lastMessageTimestamp = maxOf(chat.lastMessageTimestamp, latest.timestamp),
                                lastMessageSenderName = latestSenderName
                            )
                        )
                    }
                }
                dao.getAllChatsOnce().forEach { chat ->
                    if (DeviceContactFallbackResolver.isUsableDisplayName(chat.name, chat.jid)) {
                        pushnameCache[chat.jid] = chat.name
                    } else if (!chat.isGroup) {
                        val savedContactName = dao.getContact(chat.jid)?.name?.takeIf {
                            DeviceContactFallbackResolver.isUsableDisplayName(it, chat.jid)
                        }
                        val fallbackName = savedContactName ?: dao.getLatestIncomingSenderName(chat.jid)?.takeIf {
                            DeviceContactFallbackResolver.isUsableDisplayName(it, chat.jid)
                        }
                        if (!fallbackName.isNullOrBlank()) {
                            pushnameCache[chat.jid] = fallbackName
                            dao.updateChatName(chat.jid, fallbackName, overwrite = true)
                        }
                    }
                }
                DeviceContactFallbackResolver.backfillMissingContactNames(applicationContext, dao)
                purgeExpiredEphemeralIfNeeded()
            }
        }
    }

    internal fun clearSessionCachesBeforeSwitch(drainEventChannels: Boolean = true) {
        postConnectSyncJob?.cancel()
        postConnectSyncJob = null
        missingAvatarSyncJob?.cancel()
        missingAvatarSyncJob = null
        appOpenAvatarVaultJob?.cancel()
        appOpenAvatarVaultJob = null
        _avatarVaultFetchProgress.value = null
        synchronized(avatarBatchLock) {
            avatarBatchFlushJob?.cancel()
            avatarBatchFlushJob = null
            pendingAvatarBatch.clear()
        }
        typingExpiryJobs.values.forEach { it.cancel() }
        typingExpiryJobs.clear()
        // The old account's database is about to close: drop its unsaved last seen times too.
        lastSeenSaveJob?.cancel()
        lastSeenSaveJob = null
        ChatLiveState.clearAll()
        if (drainEventChannels) {
            eventLanes.drainAllPending()
        }
        pendingDownloadedMedia.clear()
        clearStickerSoundPaths()
        pushnameCache.clear()
        requestedAvatarJids.clear()
        orphanEvents.resetHintForAccountSwitch()
        chatAliasToCanonical.clear()
        verifiedCleanDuplicateLids.clear()
        lastWatchdogReconnectMs = 0L
        watchdogConsecutiveFailures = 0
        nextEphemeralExpiryMs = null
        lastAvatarSyncElapsedMs = 0L
        lastLidHealElapsedMs = 0L
        lastStatusSweepElapsedMs = 0L
    }

    internal fun rebindAfterAccountSwitch() {
        dao = WaUiDatabase.getInstance(applicationContext).waDao()
        launchStartupMaintenance()
        promoteForeground(appString(R.string.wa_realtime_real_time_sync_starting))
        initializeGoBridge()
    }

    internal fun reinitBridgeForConfigChange() {
        serviceScope.launch(Dispatchers.IO) {
            bridgeLifecycleMutex.withLock {
                reinitBridgeLocked()
            }
        }
    }

    private suspend fun reinitBridgeLocked(wipeSessionFiles: Boolean = false) {
        terminalSyncHalted = false
        rateLimitedUntilElapsedMs = 0L
        runCatching { Whatsbridge.shutdownClient() }
            .onFailure { runCatching { Whatsbridge.disconnectClient() } }
        if (wipeSessionFiles) {
            val activeDir = activeBridgeDataDir(applicationContext)
            deleteRustSessionFiles(activeDir)
            if (isAndroidCompanionEnabled(applicationContext)) {
                writeAndroidCompanionConfigFile(
                    appCtx = applicationContext,
                    dataRoot = activeDir,
                    enableViewOnce = true,
                    preservePhoneId = false
                )
            }
        }
        val androidMode = isAndroidCompanionEnabled(applicationContext)
        _bridgeStatus.value = _bridgeStatus.value.copy(
            engineReady = false,
            isLoggedIn = if (wipeSessionFiles) false else _bridgeStatus.value.isLoggedIn,
            connectionState = "REINITIALIZING",
            latestQrCode = null,
            latestPairCode = null,
            lastError = null,
            isAndroidCompanion = androidMode
        )
        initializeGoBridgeLocked()
    }

    /**
     * Resolves an in-flight View Once / mode-change QR link once the staged session reaches
     * `CONNECTED` with a confirmed WhatsApp JID:
     * - Different account: registers & switches cleanly to the isolated staged account with zero
     *   socket restart and zero consultation with the previous Web account.
     * - Same account: moves the previous Web `wa_rust.db*` aside for asynchronous backend logout,
     *   promotes the newly paired Android session into the account's directory (keeping local
     *   chats/Vault intact), and restarts the bridge on that directory.
     * - Existing inactive other account: updates that other account cleanly without touching the
     *   previous Web account.
     *
     * Returns `true` if a bridge re-initialization was started on a target directory (so the
     * caller should skip duplicate post-connect work on the just-closed staging session).
     */
    private suspend fun finalizePendingViewOnceMigration(
        ownJid: String,
        ownLid: String
    ): Boolean = bridgeLifecycleMutex.withLock {
        val pending = pendingViewOnceMigration ?: return@withLock false
        val appCtx = applicationContext
        val effectiveOwnJid = ownJid.trim().ifBlank {
            runCatching { Whatsbridge.getOwnJID() }.getOrDefault("").trim()
        }
        val resolution = resolveViewOnceLinkOutcome(
            sourceAccountId = pending.sourceAccountId,
            sourceOwnJid = pending.sourceOwnJid,
            sourceOwnLid = pending.sourceOwnLid,
            linkedOwnJid = effectiveOwnJid,
            linkedOwnLid = ownLid,
            stagingAccountId = pending.stagingAccountId,
            existingAccounts = AccountManager.accounts.value
        )
        val stagingDir = File(pending.stagingDirPath)
        when (resolution) {
            is ViewOnceLinkResolution.NewDifferentAccount -> {
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    "ViewOnceMode",
                    "[DIAG] Linked different account -> activating isolated slot ${resolution.newAccountId} without touching ${pending.sourceAccountId}"
                )
                clearNotificationsAndSessionUiState(appCtx)
                clearSessionCachesBeforeSwitch(drainEventChannels = false)
                WaUiDatabase.closeAndResetInstance()

                AccountManager.registerPreparedAccount(
                    context = appCtx,
                    accountId = resolution.newAccountId,
                    ownJid = effectiveOwnJid
                )
                AccountManager.setActiveAccount(appCtx, resolution.newAccountId)
                dao = WaUiDatabase.getInstance(appCtx).waDao()
                reloadAccountScopedManagers(appCtx)
                launchStartupMaintenance()

                clearPendingMigrationState(appCtx, allowBufferedEvents = true)
                _bridgeStatus.value = _bridgeStatus.value.copy(
                    isAndroidCompanion = pending.targetEnableViewOnce
                )
                false
            }
            is ViewOnceLinkResolution.SameAccount -> {
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    "ViewOnceMode",
                    "[DIAG] Linked same account (${resolution.targetAccountId}) -> promoting session and logging out old backend session"
                )
                val targetDir = AccountManager.dataDir(appCtx, resolution.targetAccountId)
                targetDir.mkdirs()
                val logoutDir = prepareBackendLogoutDir(appCtx, targetDir)

                runCatching { Whatsbridge.shutdownClient() }
                    .onFailure { runCatching { Whatsbridge.disconnectClient() } }
                moveRustSessionFiles(fromDir = stagingDir, toDir = targetDir)
                syncAndroidCompanionConfigFile(
                    fromDir = stagingDir,
                    toDir = targetDir,
                    appCtx = appCtx,
                    enableViewOnce = pending.targetEnableViewOnce
                )
                runCatching { stagingDir.deleteRecursively() }

                clearPendingMigrationState(appCtx, allowBufferedEvents = true)
                if (effectiveOwnJid.isNotBlank()) {
                    AccountManager.updateActiveIdentity(appCtx, ownJid = effectiveOwnJid)
                }
                _bridgeStatus.value = _bridgeStatus.value.copy(
                    engineReady = true,
                    isLoggedIn = false,
                    connectionState = "PAIRED",
                    latestQrCode = null,
                    latestPairCode = null,
                    lastError = null,
                    isAndroidCompanion = pending.targetEnableViewOnce
                )
                initializeGoBridgeLocked()
                if (logoutDir != null) {
                    launchBackgroundBackendLogout(appCtx, logoutDir)
                }
                true
            }
            is ViewOnceLinkResolution.ExistingOtherAccount -> {
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    "ViewOnceMode",
                    "[DIAG] Linked existing other account (${resolution.targetAccountId}) -> switching without touching ${pending.sourceAccountId}"
                )
                val targetDir = AccountManager.dataDir(appCtx, resolution.targetAccountId)
                targetDir.mkdirs()
                val logoutDir = prepareBackendLogoutDir(appCtx, targetDir)

                runCatching { Whatsbridge.shutdownClient() }
                    .onFailure { runCatching { Whatsbridge.disconnectClient() } }
                moveRustSessionFiles(fromDir = stagingDir, toDir = targetDir)
                syncAndroidCompanionConfigFile(
                    fromDir = stagingDir,
                    toDir = targetDir,
                    appCtx = appCtx,
                    enableViewOnce = pending.targetEnableViewOnce
                )
                runCatching { stagingDir.deleteRecursively() }

                clearNotificationsAndSessionUiState(appCtx)
                clearSessionCachesBeforeSwitch(drainEventChannels = false)
                WaUiDatabase.closeAndResetInstance()
                AccountManager.setActiveAccount(appCtx, resolution.targetAccountId)
                if (effectiveOwnJid.isNotBlank()) {
                    AccountManager.updateActiveIdentity(appCtx, ownJid = effectiveOwnJid)
                }
                dao = WaUiDatabase.getInstance(appCtx).waDao()
                reloadAccountScopedManagers(appCtx)
                launchStartupMaintenance()

                clearPendingMigrationState(appCtx, allowBufferedEvents = true)
                _bridgeStatus.value = _bridgeStatus.value.copy(
                    engineReady = true,
                    isLoggedIn = false,
                    connectionState = "PAIRED",
                    latestQrCode = null,
                    latestPairCode = null,
                    lastError = null,
                    isAndroidCompanion = pending.targetEnableViewOnce
                )
                initializeGoBridgeLocked()
                if (logoutDir != null) {
                    launchBackgroundBackendLogout(appCtx, logoutDir)
                }
                true
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every startForegroundService() needs a matching startForeground(). If the service is
        // already foreground Android accepts the earlier call; if it isn't (sticky restart, or a
        // failed earlier attempt), this is where it gets promoted.
        promoteForeground(lastForegroundStatusLine ?: appString(R.string.wa_realtime_real_time_sync_starting))
        when (intent?.action) {
            ACTION_RECONNECT -> serviceScope.launch(Dispatchers.IO) {
                StealthMatrixManager.init(applicationContext)
                val curState = _bridgeStatus.value.connectionState
                val statusLoggedIn = _bridgeStatus.value.isLoggedIn
                val forceUnlinkedReset = !statusLoggedIn && (curState == "LOGGED_OUT" || curState == "PAIRED")
                val loggedIn = if (forceUnlinkedReset) {
                    false
                } else {
                    runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                }
                if (loggedIn && terminalSyncHalted && curState != "STREAM_REPLACED") {
                    return@launch
                }
                if (SystemClock.elapsedRealtime() < rateLimitedUntilElapsedMs) {
                    return@launch
                }
                if (!hasValidatedInternet()) {
                    if (!loggedIn) {
                        _bridgeStatus.value = _bridgeStatus.value.copy(
                            latestQrCode = null,
                            lastError = appString(R.string.wa_realtime_no_internet_connection_check_wi_fi)
                        )
                    }
                    return@launch
                }
                if (!loggedIn) {
                    terminalSyncHalted = false
                    _bridgeStatus.value = _bridgeStatus.value.copy(
                        latestQrCode = null,
                        lastError = null,
                        connectionState = "RECONNECTING"
                    )
                    if (forceUnlinkedReset || shouldReinitForUnlinkedReload(curState)) {
                        bridgeLifecycleMutex.withLock {
                            reinitBridgeLocked(wipeSessionFiles = forceUnlinkedReset)
                        }
                    } else {
                        runCatching { Whatsbridge.connectClient() }
                            .onFailure {
                                bridgeLifecycleMutex.withLock {
                                    reinitBridgeLocked()
                                }
                            }
                    }
                } else if (!StealthMatrixManager.config.value.offlineMode) {
                    terminalSyncHalted = false
                    runCatching { Whatsbridge.connectClient() }
                }
            }
            ACTION_DISCONNECT -> serviceScope.launch(Dispatchers.IO) {
                runCatching { Whatsbridge.disconnectClient() }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val setupDone = getSharedPreferences("wupp_setup_prefs", Context.MODE_PRIVATE)
            .getBoolean("setup_completed_v1", false)
        if (setupDone && runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
            SyncWatchdogJobService.scheduleTaskRemovedBounce(applicationContext)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterNetworkWatcher()
        releaseSyncWakeLock()
        bridgeEventAckBatcher.flushNow()
        runCatching { Whatsbridge.disconnectClient() }
        eventLanes.cancel()
        serviceScope.cancel()
        isForegroundActive = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** True once startForeground() has succeeded for this service instance. */
    @Volatile
    private var isForegroundActive = false

    /** Text currently shown in the ongoing sync notification, reused when re-promoting. */
    @Volatile
    private var lastForegroundStatusLine: String? = null

    private val foregroundLock = Any()

    /**
     * Shows [statusLine] in the ongoing sync notification and makes sure the service is in the
     * foreground.
     *
     * startForeground() is only called while the service isn't foreground yet. Later status
     * changes (connected, reconnecting, ...) just update the notification text: calling
     * startForeground() again from the background can throw on Android 12+, and the old code then
     * stopped the whole service, which crashed the app when a start request was still waiting.
     */
    private fun promoteForeground(statusLine: String) {
        synchronized(foregroundLock) {
            lastForegroundStatusLine = statusLine
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = buildForegroundNotification(mgr, statusLine)
            if (isForegroundActive) {
                runCatching { mgr.notify(NOTIF_ID, notif) }
                return
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
                } else {
                    startForeground(NOTIF_ID, notif)
                }
            }.onSuccess {
                isForegroundActive = true
            }.onFailure { err ->
                // Only reached when the service never made it to the foreground, e.g. a sticky
                // restart from the background on Android 12+. Retry later through the watchdog.
                Log.w(TAG, "Unable to elevate foreground service in current process state: ${err.message}")
                SyncWatchdogJobService.scheduleOneShotRetry(applicationContext, delayMs = 15_000L)
                stopSelf()
            }
        }
    }

    private fun buildForegroundNotification(mgr: NotificationManager, statusLine: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                appString(R.string.channel_realtime_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = appString(R.string.wa_realtime_keeps_whatsapp_syncing_in_real_time)
                setShowBadge(false)
            }
            mgr.createNotificationChannel(ch)
            ensureMessageNotificationChannel(mgr)
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Wupp")
            .setContentText(statusLine)
            .setSmallIcon(R.drawable.ic_stat_wupp)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun hasValidatedInternet(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun startSocketWatchdog() {
        serviceScope.launch {
            delay(20_000L)
            while (true) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val isInteractive = runCatching { pm?.isInteractive ?: true }.getOrDefault(true)
                val pollDelay = computeWatchdogPollDelayMs(
                    connectionState = _bridgeStatus.value.connectionState,
                    isInteractive = isInteractive,
                    skipBackgroundReconnect = shouldSkipBackgroundReconnect()
                )
                delay(pollDelay)
                runCatching { purgeExpiredEphemeralIfNeeded() }
                nudgeReconnectIfNeeded()
            }
        }
    }

    fun nudgeReconnectIfNeeded() {
        serviceScope.launch {
            if (shouldSkipBackgroundReconnect()) return@launch
            val loggedIn = runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
            if (!loggedIn) return@launch
            val connected = runCatching { Whatsbridge.isConnected() }.getOrDefault(false)
            if (connected) {
                watchdogConsecutiveFailures = 0
                MessageOutbox.flush(applicationContext)
                return@launch
            }
            if (!hasValidatedInternet()) return@launch
            val cooldownMs = when (watchdogConsecutiveFailures) {
                0 -> 60_000L
                1 -> 120_000L
                else -> 300_000L
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastWatchdogReconnectMs < cooldownMs) return@launch
            lastWatchdogReconnectMs = now
            watchdogConsecutiveFailures = (watchdogConsecutiveFailures + 1).coerceAtMost(5)
            Log.i(TAG, "Self-healing socket reconnect (attempt=$watchdogConsecutiveFailures)")
            runCatching { Whatsbridge.connectClient() }
        }
    }

    private fun acquireSyncWakeLock() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WaBeast:SyncWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(60_000L)
            }
        }
    }

    private fun releaseSyncWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                syncAutoDownloadPolicy(applicationContext)
                MessageOutbox.kick(applicationContext)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                syncAutoDownloadPolicy(applicationContext)
            }

            override fun onLost(network: Network) {
                if (StealthMatrixManager.config.value.offlineMode && _bridgeStatus.value.isLoggedIn) {
                    _bridgeStatus.value = _bridgeStatus.value.copy(connectionState = "OFFLINE_PAUSED")
                } else {
                    _bridgeStatus.value = _bridgeStatus.value.copy(connectionState = "RECONNECTING")
                }
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }
        registerDefaultNetworkWatcher(cm)
    }

    /**
     * Follows the phone's default network (the one new connections use) and decides what the
     * WhatsApp link needs when it changes. A switch from Wi-Fi to mobile data (or back, or onto a
     * VPN) strands a socket on the old network that can still look connected; it's reconnected
     * on the new network right away instead of waiting about a minute for the keepalive to give up.
     * A network coming back while the link is down resets the socket, as before.
     */
    private fun registerDefaultNetworkWatcher(cm: ConnectivityManager) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = lastDefaultNetwork
                lastDefaultNetwork = network
                // The first report after registering is the network the service started on.
                if (previous == null) return
                onDefaultNetworkAvailable(switched = previous != network)
            }

            override fun onLost(network: Network) {
                // The default network is gone with nothing in its place: nothing to dial until the
                // next one shows up. A late loss of the old network after a switch is ignored.
                if (network == lastDefaultNetwork) networkRecoveryJob?.cancel()
            }
        }
        defaultNetworkCallback = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    private fun onDefaultNetworkAvailable(switched: Boolean) {
        val elapsed = SystemClock.elapsedRealtime()
        val connected = runCatching { Whatsbridge.isConnected() }.getOrDefault(false)
        val reaction = decideNetworkReaction(
            switched = switched,
            connected = connected,
            skipBackgroundReconnect = shouldSkipBackgroundReconnect(),
            sinceLastReactionMs = elapsed - lastNetworkResetMs
        )
        // Whatever happens now, keep checking for a few minutes that the session comes back on
        // this network (A7.2). A new network or a session that is already up needs nothing.
        if (switched || !connected) startNetworkRecovery()
        if (reaction == NetworkReaction.NONE) return
        lastNetworkResetMs = elapsed
        serviceScope.launch {
            if (shouldSkipBackgroundReconnect() ||
                !runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
            ) {
                return@launch
            }
            when (reaction) {
                NetworkReaction.RECONNECT_ON_NEW_NETWORK -> {
                    val reconnected = runCatching { Whatsbridge.reconnectAfterNetworkSwitch() }.getOrDefault(false)
                    Log.d(TAG, "Default network changed while connected -> reconnect on the new network: $reconnected")
                }
                NetworkReaction.RESET_SOCKET -> {
                    Log.d(TAG, "Network changed while disconnected -> resetting Rust socket")
                    runCatching { Whatsbridge.resetSocket() }
                }
                NetworkReaction.NONE -> Unit
            }
        }
    }

    /**
     * After a network change, checks 1, 2, 5, 10 and 30 s later, then every 30 s for a few
     * minutes, and asks the engine to reconnect on the new network while the session isn't back
     * (A7.2). Without this, a first attempt that fails on a network still coming up leaves the
     * engine on its own growing wait, and the app sat on "Connecting" (Wi-Fi to mobile data).
     * The bridge skips a check while an attempt is still dialing, during a call, or while rate
     * limited, so this never adds a reconnect on top of one in progress.
     */
    private fun startNetworkRecovery() {
        networkRecoveryJob?.cancel()
        networkRecoveryJob = serviceScope.launch {
            var step = 0
            while (true) {
                val wait = networkRecoveryDelayMs(step) ?: break
                delay(wait)
                step++
                if (shouldSkipBackgroundReconnect()) break
                if (_bridgeStatus.value.connectionState in SESSION_UP_STATES) break
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) break
                val kicked = runCatching { Whatsbridge.reconnectForNetworkRecovery() }.getOrDefault(false)
                if (kicked) Log.d(TAG, "Network recovery: reconnecting (check $step)")
            }
        }
    }

    /**
     * Once you approve the link, WhatsApp restarts the connection and your phone waits for Wupp to
     * come back on it. If the old connection died in the meantime (phones cut off apps in the
     * background), nothing happened until the phone gave up and removed the link (#797). So when
     * the restart doesn't come, connect again ourselves. Stops as soon as the link is done or gone.
     */
    private fun watchLinkFinish() {
        acquireSyncWakeLock()
        linkFinishJob?.cancel()
        linkFinishJob = serviceScope.launch {
            for (wait in LINK_FINISH_CHECKS_MS) {
                delay(wait)
                if (_bridgeStatus.value.connectionState != "PAIRED") break
                runCatching { Whatsbridge.reconnectForNetworkRecovery() }
            }
        }
    }

    private fun unregisterNetworkWatcher() {
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        networkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        networkCallback = null
        defaultNetworkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        defaultNetworkCallback = null
        lastDefaultNetwork = null
    }

    private fun initializeGoBridge() {
        serviceScope.launch(Dispatchers.IO) {
            bridgeLifecycleMutex.withLock {
                initializeGoBridgeLocked()
            }
        }
    }

    internal suspend fun initializeGoBridgeLocked() {
        runCatching {
            val callback = NativeBridgeCallback { eventType, payloadJson ->
                if (eventType == "BRIDGE_LOG") {
                    runCatching {
                        val json = JSONObject(payloadJson)
                        val lvl = json.optString("level", "INFO")
                        val mod = json.optString("module", "Rust")
                        val msg = json.optString("msg")
                        if (lvl == "ERROR" || lvl == "WARN") {
                            Log.w("WaBridgeRs", "[$lvl/$mod] $msg")
                        } else {
                            Log.i("WaBridgeRs", "[$mod] $msg")
                        }
                        com.wa.beastclient.core.logging.AppLogManager.log(lvl, "Bridge/$mod", msg)
                    }
                    return@NativeBridgeCallback
                }
                eventLanes.sendBlocking(eventType, payloadJson)
            }
            terminalSyncHalted = false
            rateLimitedUntilElapsedMs = 0L
            val dataRoot = activeBridgeDataDir(applicationContext)
            val androidMode = refreshAndroidCompanionConfigIfEnabled(dataRoot)
            Whatsbridge.initClient(dataRoot.absolutePath, callback)
            Whatsbridge.setGhostPresence(effectiveGhostPresence(StealthMatrixManager.config.value.ghostPresence, AppVisibilityTracker.isAnyScreenVisible))
            syncAutoDownloadPolicy(applicationContext)
            val loggedIn = runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
            val own = if (loggedIn) runCatching { Whatsbridge.getOwnJID() }.getOrDefault("") else ""
            if (loggedIn && StealthMatrixManager.config.value.offlineMode && pendingViewOnceMigration == null) {
                runCatching { Whatsbridge.disconnectClient() }
                _bridgeStatus.value = resolveEngineReadyBridgeStatus(
                    current = _bridgeStatus.value,
                    eventLoggedIn = true,
                    eventOwnJid = own,
                    nativeLoggedIn = true,
                    nativeOwnJid = own,
                    offlineMode = true
                ).copy(isAndroidCompanion = androidMode)
                promoteForeground(appString(R.string.wa_realtime_offline_mode_sync_paused))
            } else {
                // `initClient` already spawns the whatsapp-rust bot runner which connects cleanly
                // on its own — do not call `connectClient()` right after init or it forces an
                // immediate disconnect in the middle of the initial Noise handshake.
                _bridgeStatus.value = _bridgeStatus.value.copy(isAndroidCompanion = androidMode)
            }
        }.onFailure { err ->
            Log.e(TAG, "Rust bridge init failed", err)
            _bridgeStatus.value = _bridgeStatus.value.copy(
                engineReady = true,
                connectionState = "OFFLINE_READY",
                lastError = err.message,
                isAndroidCompanion = isAndroidCompanionEnabled(applicationContext)
            )
        }
    }

    /**
     * Refreshes OS/build/SIM metadata and applies default version upgrades ONLY when the active
     * account has explicitly opted into Android Companion mode (`enabled == true`).
     * Standard Web accounts are never modified and never get an Android config file.
     */
    private fun refreshAndroidCompanionConfigIfEnabled(dataRoot: File): Boolean {
        val cfgFile = File(dataRoot, "android_companion_mode.json")
        if (!cfgFile.exists() || cfgFile.length() == 0L) {
            return false
        }
        return runCatching {
            val existing = JSONObject(cfgFile.readText())
            if (!existing.optBoolean("enabled", false)) {
                return@runCatching false
            }
            val currentVersion = DEFAULT_ANDROID_COMPANION_VERSION
            val arr = existing.optJSONArray("appVersion")
            val saved = if (arr != null && arr.length() == 4) {
                (0 until 4).map { arr.optInt(it, 0) }
            } else {
                emptyList()
            }
            val isManual = existing.optBoolean("manualVersionOverride", false)
            val isOlder = saved.size != 4 || isRemoteVersionNewer(currentVersion, saved)
            val liveOs = Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "14"
            val liveBuild = Build.ID?.takeIf { it.isNotBlank() } ?: "UP1A.231005.007"
            val liveBoard = Build.BOARD?.takeIf { it.isNotBlank() }
            val (liveMcc, liveMnc) = readSimMccMnc(applicationContext)
            var dirty = false
            if (!isManual && isOlder) {
                existing.put("appVersion", JSONArray(currentVersion))
                dirty = true
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    "AndroidMode",
                    "Upgraded android_companion_mode.json appVersion from $saved to $currentVersion"
                )
            }
            if (existing.optString("osVersion") != liveOs || existing.optString("osBuildNumber") != liveBuild) {
                existing.put("osVersion", liveOs)
                existing.put("osBuildNumber", liveBuild)
                dirty = true
            }
            if (liveBoard != null && existing.optString("deviceBoard") != liveBoard) {
                existing.put("deviceBoard", liveBoard)
                dirty = true
            }
            if (existing.optString("mcc") != liveMcc || existing.optString("mnc") != liveMnc) {
                existing.put("mcc", liveMcc)
                existing.put("mnc", liveMnc)
                dirty = true
            }
            if (existing.optString("phoneId").isBlank()) {
                existing.put("phoneId", UUID.randomUUID().toString())
                dirty = true
            }
            if (dirty) {
                cfgFile.writeText(existing.toString(2))
            }
            true
        }.getOrDefault(false)
    }

    private fun startEventConsumer() {
        eventLanes.allRoutes().forEach { route ->
            consumeGatedEvents(route)
        }
    }

    /**
     * Dispatches one bounded lane in order. While a View Once link is staged, ordinary events are held
     * (not awaited inline) so `CONNECTION_STATE` can still reach [finalizePendingViewOnceMigration]
     * and open the gate. When the gate settles, a release marker wakes this consumer so held
     * events are flushed even if no new event arrives on this lane.
     */
    private fun consumeGatedEvents(route: RealtimeEventRoute) {
        val channel = eventLanes.channelFor(route)
        serviceScope.launch {
            val buffer = GatedEventBuffer<Pair<String, String>>()
            for (event in channel) {
                val ready = if (event.first == MIGRATION_GATE_RELEASED_EVENT) {
                    buffer.releaseIfSettled()
                } else {
                    eventLanes.recordDequeued(route)
                    val previousGate = buffer.heldGate
                    val out = buffer.accept(
                        event = event,
                        isBypass = event.first in MIGRATION_BYPASS_EVENTS,
                        currentGate = pendingMigrationGate
                    )
                    val heldGate = buffer.heldGate
                    if (heldGate != null && heldGate !== previousGate) {
                        serviceScope.launch {
                            runCatching { heldGate.await() }
                            runCatching { channel.send(MIGRATION_GATE_RELEASED_EVENT to "{}") }
                        }
                    }
                    out
                }
                ready.forEach { dispatchEventSafely(it.first, it.second) }
                // Dispatching CONNECTED may itself have settled the gate (finalize runs inline).
                buffer.releaseIfSettled().forEach { dispatchEventSafely(it.first, it.second) }
            }
        }
    }

    private suspend fun dispatchEventSafely(eventType: String, payloadJson: String) {
        runCatching {
            if (eventType == "HISTORY_SYNC_BATCH") {
                val startNs = System.nanoTime()
                val json = JSONObject(payloadJson)
                val parseNs = System.nanoTime() - startNs
                val journalSeq = json.optLong("__seq", 0L)
                val msgCount = json.optJSONArray("messages")?.length() ?: 0
                dispatchEvent(eventType, json)
                if (journalSeq > 0L) {
                    bridgeEventAckBatcher.ack(journalSeq, immediate = true)
                }
                val totalNs = System.nanoTime() - startNs
                HistorySyncTimingTracker.record(
                    parseNs = parseNs,
                    totalNs = totalNs,
                    messageCount = msgCount
                )
            } else {
                val json = JSONObject(payloadJson)
                val journalSeq = json.optLong("__seq", 0L)
                dispatchEvent(eventType, json)
                if (journalSeq > 0L) {
                    bridgeEventAckBatcher.ack(journalSeq, immediate = false)
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "Error dispatching $eventType: ${err.message}", err)
        }
    }

    private suspend fun dispatchEvent(eventType: String, json: JSONObject) {
        when (eventType) {
            "ENGINE_READY" -> {
                val nativeLoggedIn = runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                val nativeOwn = if (nativeLoggedIn) runCatching { Whatsbridge.getOwnJID() }.getOrDefault("") else ""
                val isAndroid = json.optBoolean("isAndroidCompanion", isAndroidCompanionEnabled(applicationContext))
                val resolved = resolveEngineReadyBridgeStatus(
                    current = _bridgeStatus.value,
                    eventLoggedIn = json.optBoolean("isLoggedIn", false),
                    eventOwnJid = json.optString("ownJid", ""),
                    nativeLoggedIn = nativeLoggedIn,
                    nativeOwnJid = nativeOwn,
                    offlineMode = StealthMatrixManager.config.value.offlineMode
                ).copy(
                    isAndroidCompanion = isAndroid,
                    hasPendingModeMigration = pendingViewOnceMigration != null
                )
                _bridgeStatus.value = resolved
                if (pendingViewOnceMigration == null && resolved.isLoggedIn && resolved.ownJid.isNotBlank()) {
                    AccountManager.updateActiveIdentity(applicationContext, ownJid = resolved.ownJid)
                }
            }
            "QR" -> {
                terminalSyncHalted = false
                rateLimitedUntilElapsedMs = 0L
                _bridgeStatus.value = _bridgeStatus.value.copy(
                    latestQrCode = json.optString("code"),
                    isLoggedIn = false,
                    connectionState = "QR_READY",
                    lastError = null
                )
            }
            "PAIR_CODE" -> {
                val code = json.optString("code")
                pairCodeExpiryJob?.cancel()
                if (code.isBlank()) {
                    // The code on screen can't finish any more.
                    _bridgeStatus.value = _bridgeStatus.value.copy(latestPairCode = null)
                } else {
                    terminalSyncHalted = false
                    rateLimitedUntilElapsedMs = 0L
                    _bridgeStatus.value = _bridgeStatus.value.copy(
                        latestPairCode = code,
                        connectionState = "PAIR_CODE_READY",
                        lastError = null
                    )
                    pairCodeExpiryJob = serviceScope.launch {
                        delay(json.optLong("validForMs", PAIR_CODE_VALID_MS))
                        _bridgeStatus.value = _bridgeStatus.value.copy(latestPairCode = null)
                    }
                }
            }
            "CONNECTION_STATE" -> {
                val st = json.optString("state", "DISCONNECTED")
                val reason = json.optString("reason", "")
                val code = json.optString("code", "")
                val own = json.optString("ownJid", _bridgeStatus.value.ownJid)
                val ownLid = json.optString("ownLid", _bridgeStatus.value.ownLid)
                if (st == "CONNECTED" && pendingViewOnceMigration != null) {
                    val handledByReinit = finalizePendingViewOnceMigration(ownJid = own, ownLid = ownLid)
                    if (handledByReinit) {
                        return
                    }
                }
                if (pendingViewOnceMigration == null && own.endsWith("@s.whatsapp.net") && ownLid.endsWith("@lid")) {
                    noteSelfIdentityAndDropMixedAliases(applicationContext, ownPn = own, ownLid = ownLid)
                    rememberAndPersistAlias(applicationContext, lidJid = ownLid, pnJid = own)
                }
                // Gone: no ack comes for what went out on it; those messages go out again later.
                if (st != "CONNECTED") MessageOutbox.onConnectionLost()
                when (st) {
                    "CONNECTED" -> {
                        terminalSyncHalted = false
                        rateLimitedUntilElapsedMs = 0L
                    }
                    "LOGGED_OUT", "TEMPORARY_BAN", "STREAM_REPLACED" -> {
                        terminalSyncHalted = true
                    }
                    "CLIENT_OUTDATED" -> {
                        terminalSyncHalted = true
                        if (isAndroidCompanionEnabled(applicationContext)) {
                            serviceScope.launch(Dispatchers.IO) {
                                fetchLatestExpAndroidVersionAndReconnectIfNewer(applicationContext, force = false)
                            }
                        } else {
                            val now = SystemClock.elapsedRealtime()
                            if (lastWebOutdatedRetryElapsedMs == 0L ||
                                (now - lastWebOutdatedRetryElapsedMs) >= WEB_OUTDATED_RETRY_COOLDOWN_MS
                            ) {
                                lastWebOutdatedRetryElapsedMs = now
                                com.wa.beastclient.core.logging.AppLogManager.log(
                                    "INFO",
                                    "ConnectionMode",
                                    "[DIAG] Standard Web 405 ClientOutdated — retrying once with fresh web version fetch"
                                )
                                reinitBridgeForConfigChange()
                            }
                        }
                    }
                    "CONNECT_FAILURE" -> {
                        if (!json.optBoolean("shouldReconnect", false)) {
                            terminalSyncHalted = true
                        }
                    }
                    "RATE_LIMITED" -> {
                        val backoffSec = json.optLong("backoffSecs", 180L).coerceAtLeast(30L)
                        rateLimitedUntilElapsedMs = SystemClock.elapsedRealtime() + (backoffSec * 1000L)
                    }
                }
                // Keep `isLoggedIn = false` across `PAIRED` and the subsequent `515` restart
                // (`DISCONNECTED`/`RECONNECTING`) until genuine `CONNECTED` arrives, so HomeScreen
                // and post-connect sync IQs never run on an unauthenticated pairing socket.
                val nextLoggedIn = when (st) {
                    "LOGGED_OUT", "QR_EXPIRED", "PAIRED" -> false
                    "CONNECTED" -> true
                    else -> _bridgeStatus.value.isLoggedIn
                }
                val offlinePaused = nextLoggedIn && StealthMatrixManager.config.value.offlineMode
                val keepingPairFinish = !nextLoggedIn &&
                    _bridgeStatus.value.connectionState == "PAIRED" &&
                    (st == "DISCONNECTED" || st == "RECONNECTING" || st == "CONNECTING")
                val effectiveState = when {
                    offlinePaused && (st == "DISCONNECTED" || st == "RECONNECTING" || st == "CONNECTING") -> "OFFLINE_PAUSED"
                    keepingPairFinish -> "PAIRED"
                    else -> st
                }
                val errSummary = when (st) {
                    "LOGGED_OUT" -> if (_bridgeStatus.value.connectionState == "PAIRED") {
                        appString(R.string.wa_realtime_link_not_finished)
                    } else {
                        formatLoggedOutErrorSummary(code, reason)
                    }
                    "TEMPORARY_BAN" -> appString(R.string.wa_realtime_temporary_ban, reason)
                    "CLIENT_OUTDATED" -> appString(R.string.wa_realtime_update_required_405_clientoutdated)
                    "RATE_LIMITED" -> appString(R.string.wa_realtime_rate_limited_cooling_down, reason)
                    "CONNECT_FAILURE" -> json.optString("message").ifBlank { reason }
                    "STREAM_REPLACED" -> appString(R.string.wa_realtime_replaced_by_another_active_session)
                    else -> null
                }
                _bridgeStatus.value = _bridgeStatus.value.copy(
                    engineReady = true,
                    isLoggedIn = nextLoggedIn,
                    connectionState = effectiveState,
                    ownJid = if (st == "LOGGED_OUT") "" else own,
                    ownLid = if (st == "LOGGED_OUT") "" else ownLid,
                    latestQrCode = if (nextLoggedIn || st == "PAIRED" || st == "LOGGED_OUT" || st == "QR_EXPIRED" || st == "CLIENT_OUTDATED") {
                        null
                    } else {
                        _bridgeStatus.value.latestQrCode
                    },
                    // A code outlives the QR codes as long as the connection it belongs to is up.
                    latestPairCode = if (nextLoggedIn || st == "PAIRED" || st == "LOGGED_OUT" ||
                        (st == "QR_EXPIRED" && json.optBoolean("disconnected", true))
                    ) {
                        null
                    } else {
                        _bridgeStatus.value.latestPairCode
                    },
                    lastError = errSummary ?: if (st == "CONNECTED" || st == "PAIRED" || st == "QR_EXPIRED") null else _bridgeStatus.value.lastError,
                    hasPendingModeMigration = pendingViewOnceMigration != null
                )
                if (st == "PAIRED") watchLinkFinish()
                if (st == "LOGGED_OUT") {
                    val isStaging = pendingViewOnceMigration != null
                    val stage = json.optString("stage", "")
                    val mode = json.optString(
                        "mode",
                        if (_bridgeStatus.value.isAndroidCompanion) "android_companion" else "web"
                    )
                    com.wa.beastclient.core.logging.AppLogManager.log(
                        "WARN",
                        "ConnectionMode",
                        "[DIAG] Terminal LOGGED_OUT mode=$mode stage=$stage code=$code reason=$reason staging=$isStaging — wiping stale Rust credentials"
                    )
                    clearSessionCachesBeforeSwitch()
                    _downloadingMediaIds.value = emptySet()
                    _failedMediaIds.value = emptyMap()
                    if (!isStaging) {
                        AccountManager.clearActiveIdentity(applicationContext)
                    }
                    // Wipe dead Rust credentials (e.g. after 516 device-removed during pairing) so
                    // Reload QR or app restart starts cleanly unlinked while keeping chats, Vault,
                    // and `android_companion_mode.json` intact.
                    serviceScope.launch(Dispatchers.IO) {
                        bridgeLifecycleMutex.withLock {
                            if (_bridgeStatus.value.connectionState == "LOGGED_OUT") {
                                runCatching { Whatsbridge.shutdownClient() }
                                deleteRustSessionFiles(activeBridgeDataDir(applicationContext))
                            }
                        }
                    }
                } else if (nextLoggedIn && own.isNotBlank() && pendingViewOnceMigration == null) {
                    AccountManager.updateActiveIdentity(applicationContext, ownJid = own)
                }
                val statusLine = when {
                    effectiveState == "PAIRED" -> appString(R.string.wa_realtime_finishing_whatsapp_link)
                    !nextLoggedIn -> appString(R.string.wa_realtime_waiting_to_link_whatsapp)
                    effectiveState == "OFFLINE_PAUSED" -> appString(R.string.wa_realtime_offline_mode_sync_paused)
                    effectiveState == "TEMPORARY_BAN" -> appString(R.string.wa_realtime_account_temp_banned_sync_halted)
                    effectiveState == "CLIENT_OUTDATED" -> appString(R.string.wa_realtime_client_update_needed_sync_halted)
                    effectiveState == "STREAM_REPLACED" -> appString(R.string.wa_realtime_session_replaced_elsewhere)
                    effectiveState == "RATE_LIMITED" -> appString(R.string.wa_realtime_server_cooldown_active)
                    effectiveState == "CONNECTED" -> appString(R.string.wa_realtime_real_time_sync_active)
                    effectiveState == "RECONNECTING" -> appString(R.string.wa_realtime_reconnecting_real_time_sync)
                    else -> appString(R.string.wa_realtime_real_time_sync, effectiveState)
                }
                promoteForeground(statusLine)
                if (st == "CONNECTED") {
                    watchdogConsecutiveFailures = 0
                    // Messages written while offline go out now; their clocks turn into ticks.
                    MessageOutbox.kick(applicationContext)
                    clearPresenceSubscriptions()
                    SyncWatchdogJobService.schedulePeriodic(applicationContext)
                    runCatching {
                        Whatsbridge.setGhostPresence(effectiveGhostPresence(StealthMatrixManager.config.value.ghostPresence, AppVisibilityTracker.isAnyScreenVisible))
                    }
                    postConnectSyncJob?.cancel()
                    postConnectSyncJob = serviceScope.launch {
                        // Heal any existing split @lid/@pn chats from local SQLite with cooldown so brief
                        // network flaps don't repeatedly rescan SQLite/Rust, then sync contacts/avatars.
                        val elapsed = SystemClock.elapsedRealtime()
                        if (lastLidHealElapsedMs == 0L || elapsed - lastLidHealElapsedMs >= 300_000L) {
                            lastLidHealElapsedMs = elapsed
                            healDuplicateLidChatsLocally(queryRustBridge = true)
                        }
                        if (pendingAppOpenAvatarVaultFetch) {
                            pendingAppOpenAvatarVaultFetch = false
                            runAvatarVaultFetch(force = false)
                        }
                        delay(4_000L)
                        if (shouldSkipBackgroundReconnect()) return@launch
                        if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@launch
                        triggerContactsAndAvatarsSync("")
                        scheduleMissingAvatarSync()
                        applyPendingPinsIfAny()
                        flushPendingPinUploads(applicationContext)
                    }
                }
            }
            "LID_PN_MAPPINGS" -> handleLidPnMappings(json)
            "MEMBER_LABEL_UPDATE" -> handleMemberLabelUpdate(json.optString("groupJid"), json)
            "MEMBER_LABELS_SYNC" -> {
                val groupJid = json.optString("groupJid")
                val entries = json.optJSONArray("labels")
                if (entries != null) {
                    for (i in 0 until entries.length()) {
                        entries.optJSONObject(i)?.let { handleMemberLabelUpdate(groupJid, it) }
                    }
                }
            }
            "HISTORY_SYNC_BATCH" -> {
                handleHistorySyncBatch(json)
                applyPendingPinsIfAny()
            }
            "CONTACTS_SYNC_BATCH" -> handleContactsSyncBatch(json)
            "GROUPS_SYNC_BATCH" -> {
                handleGroupsSyncBatch(json)
                applyPendingPinsIfAny()
            }
            "NEWSLETTERS_SYNC_BATCH" -> {
                handleNewslettersSyncBatch(json)
                applyPendingPinsIfAny()
            }
            "MESSAGE_UPSERT" -> {
                handleMessageUpsert(json)
                applyPendingPinsIfAny()
            }
            "STATUS_UPSERT" -> handleStatusUpsert(json)
            "MESSAGE_REVOKE" -> handleMessageRevoke(json)
            "MESSAGE_EDIT" -> handleMessageEdit(json)
            "MESSAGE_REACTION" -> handleReaction(json)
            "POLL_VOTE" -> handlePollVote(json)
            "POLL_OPTIONS" -> handlePollOptions(json)
            "FAVORITE_STICKERS" -> com.wa.beastclient.data.media.StickerFavoritesStore
                .getInstance(applicationContext)
                .applySynced(com.wa.beastclient.data.media.parseSyncedFavoriteStickers(json))
            "USERNAMES_UPDATE" -> handleUsernamesUpdate(json)
            "MESSAGE_PIN_IN_CHAT" -> handleMessagePinInChat(json)
            "VIEW_ONCE_STRIPPED" -> handleViewOnceStripped(json)
            "VIEW_ONCE_EXPIRED" -> handleViewOnceExpired(json)
            "UNDECRYPTABLE_STUB" -> handleUndecryptableStub(json)
            "UNDECRYPTABLE_RESOLVED" -> handleUndecryptableResolved(json)
            "MEDIA_DOWNLOADED" -> handleMediaDownloaded(json)
            "MEDIA_DOWNLOAD_STATUS" -> handleMediaDownloadStatus(json)
            "RECEIPT" -> handleReceipt(json)
            // WhatsApp has (or turned down) a message this phone sent: the clock becomes a tick.
            "SERVER_ACK" -> MessageOutbox.onServerAck(applicationContext, json.optString("id"), json.optString("error"))
            "UPLOAD_PROGRESS" -> UploadProgress.onBridgeEvent(json)
            "PRESENCE" -> handlePresence(json)
            "CHAT_PRESENCE" -> handleChatPresence(json)
            "CHAT_META_UPDATE" -> handleChatMetaUpdate(json)
            "PROFILE_UPDATE" -> handleProfileUpdate(json)
            "STICKER_ACTION" -> handleStickerAction(json)
            "CALL_INCOMING" -> handleGoCallIncoming(json)
            "CALL_LOG_UPSERT" -> handleCallLogUpsert(json)
            "CALL_TERMINATED" -> CallStateManager.onGoCallTerminated(
                callId = json.optString("callId"),
                reason = json.optString("reason")
            )
            "CALL_ACCEPTED_ELSEWHERE" -> CallStateManager.onGoCallAcceptedElsewhere(
                callId = json.optString("callId")
            )
            "CALL_STATE_UPDATE" -> CallStateManager.onNativeCallStateUpdate(
                callId = json.optString("callId"),
                state = json.optString("state"),
                isVideo = json.optBoolean("isVideo", false)
            )
            "CALL_VIDEO_STATE" -> CallStateManager.onNativeVideoStateUpdate(
                callId = json.optString("callId"),
                videoState = json.optString("state"),
                orientationQuarterTurns = json.optInt("orientation", -1),
                upgradePending = json.optBoolean("hasToken", false),
                isVideo = json.optBoolean("isVideo", false)
            )
            "CALL_KEYFRAME_NEEDED" -> CallStateManager.onNativeKeyframeNeeded(
                callId = json.optString("callId")
            )
            "CALL_NETWORK" -> CallStateManager.onCallNetworkChanged(
                reconnecting = json.optBoolean("reconnecting", false)
            )
            "BRIDGE_LOG" -> {
                val lvl = json.optString("level", "INFO")
                val mod = json.optString("module", "Go")
                val msg = json.optString("msg")
                com.wa.beastclient.core.logging.AppLogManager.log(lvl, "Bridge/$mod", msg)
                if (lvl == "ERROR" || lvl == "WARN") {
                    Log.w("WaBridgeRs", "[$lvl/$mod] $msg")
                } else {
                    Log.i("WaBridgeRs", "[$mod] $msg")
                }
            }
        }
    }

    private suspend fun handleHistorySyncBatch(json: JSONObject) {
        val progress = json.optInt("progress", 0)
        val isFinal = json.optBoolean("isFinal", false)
        val chatsArrPre = json.optJSONArray("chats")
        val msgsArrPre = json.optJSONArray("messages")
        val hasPayload = (chatsArrPre?.length() ?: 0) > 0 || (msgsArrPre?.length() ?: 0) > 0
        if (hasPayload) {
            acquireSyncWakeLock()
        }
        _bridgeStatus.value = _bridgeStatus.value.copy(
            isSyncing = !isFinal,
            syncProgressPct = progress
        )
        try {
            val syncedContacts = ArrayList<ContactEntity>(128)
            val pushArr = json.optJSONArray("pushnames")
            if (pushArr != null && pushArr.length() > 0) {
                val pushItems = ArrayList<JSONObject>(pushArr.length())
                for (i in 0 until pushArr.length()) {
                    pushArr.optJSONObject(i)?.let { pushItems.add(it) }
                }
                WaUiDatabase.getInstance(applicationContext)
                    .withChunkedBulkTransactions(pushItems, BULK_DB_TX_BATCH_SIZE) { chunk ->
                        for (item in chunk) {
                            val jid = item.optString("jid")
                            val altJid = item.optString("altJid")
                            val name = item.optString("name").trim()
                            val canonicalJid = if (altJid.isNotBlank()) canonicalizeAndMergeAlias(jid, altJid) else (chatAliasToCanonical[jid] ?: jid)
                            if (canonicalJid.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(name, canonicalJid, altJid)) {
                                val prevName = pushnameCache.put(canonicalJid, name)
                                val existingChat = dao.getChat(canonicalJid)
                                val shouldOverwrite = existingChat != null && DeviceContactFallbackResolver.isServerNameMissing(existingChat.name, canonicalJid, altJid)
                                if (shouldOverwrite) {
                                    dao.updateChatName(canonicalJid, name, overwrite = true)
                                }
                                if (prevName != name) {
                                    propagateStatusAndSenderName(canonicalJid, name, overwriteStatus = false)
                                }
                                syncedContacts.add(
                                    ContactEntity(
                                        jid = canonicalJid,
                                        name = name,
                                        isSaved = false,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                )
                            }
                            if (jid != canonicalJid && jid.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(name, jid, altJid)) {
                                if (pushnameCache.put(jid, name) != name) {
                                    propagateStatusAndSenderName(jid, name, overwriteStatus = false)
                                }
                            }
                            if (altJid.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(name, altJid, canonicalJid)) {
                                if (pushnameCache.put(altJid, name) != name) {
                                    dao.updateChatName(altJid, name, overwrite = false)
                                    propagateStatusAndSenderName(altJid, name, overwriteStatus = false)
                                }
                            }
                        }
                    }
            }

            val chatsMap = LinkedHashMap<String, ChatEntity>()
            val unreadByChat = mutableMapOf<String, Int>()
            val chatsArr = json.optJSONArray("chats")
            if (chatsArr != null) {
                for (i in 0 until chatsArr.length()) {
                    val c = chatsArr.optJSONObject(i) ?: continue
                    val rawJid = c.optString("jid")
                    if (rawJid.isBlank() || rawJid == "status@broadcast" || rawJid.endsWith("@broadcast")) continue
                    val altJid = c.optString("altJid")
                    val rawChatName = c.optString("name").trim()
                    val jid = canonicalizeAndMergeAlias(rawJid, altJid, nameHint = rawChatName)
                    if (jid == "status@broadcast" || jid.endsWith("@broadcast")) continue
                    val hasUnread = c.has("unreadCount") && !c.isNull("unreadCount")
                    val rawUnread = if (hasUnread) c.optInt("unreadCount", 0).coerceAtLeast(0) else -1
                    // "Mark as unread" on the phone has no count; show it as 1 like WhatsApp does.
                    val unread = if (c.optBoolean("markedUnread", false) && rawUnread <= 0) 1 else rawUnread
                    if (unread >= 0) {
                        unreadByChat[jid] = maxOf(unreadByChat[jid] ?: 0, unread)
                    }
                    val rawName = c.optString("name").trim()
                    val name = if (DeviceContactFallbackResolver.isUsableDisplayName(rawName, jid, altJid)) {
                        rawName
                    } else {
                        pushnameCache[jid] ?: altJid.takeIf { it.isNotBlank() }?.let { pushnameCache[it] } ?: jid.substringBefore("@")
                    }
                    val incomingIsReal = DeviceContactFallbackResolver.isUsableDisplayName(name, jid, altJid)
                    val resolvedChatName = if (incomingIsReal) {
                        pushnameCache[jid] = name
                        if (altJid.isNotBlank()) pushnameCache[altJid] = name
                        name
                    } else {
                        pushnameCache[jid]
                            ?: altJid.takeIf { it.isNotBlank() }?.let { pushnameCache[it] }
                            ?: name
                    }
                    val resolvedIsReal = DeviceContactFallbackResolver.isUsableDisplayName(resolvedChatName, jid, altJid)
                    if (altJid.isNotBlank() && resolvedIsReal) {
                        dao.updateChatName(altJid, resolvedChatName, overwrite = false)
                    }
                    val rawPinned = c.optLong("pinned", 0L)
                    val pinnedMs = if (rawPinned in 1L..9_999_999_999L) rawPinned * 1000L else rawPinned
                    chatsMap[jid] = ChatEntity(
                        jid = jid,
                        name = resolvedChatName,
                        isGroup = c.optBoolean("isGroup", jid.endsWith("@g.us")),
                        unreadCount = unreadByChat[jid] ?: -1,
                        isArchived = c.optBoolean("archived", false),
                        isPinned = pinnedMs > 0L,
                        pinOrder = if (pinnedMs > 0L) pinnedMs else 0L,
                        isMuted = c.optLong("muteEndTime", 0L) > 0L,
                        muteEndTime = c.optLong("muteEndTime", 0L),
                        lastMessageTimestamp = c.optLong("lastTimestampMs", 0L),
                        lastMessageType = "",
                        ephemeralDuration = c.optInt("ephemeralSec", 0),
                        isCommunityParent = c.optBoolean("isCommunityParent", false),
                        parentGroupJid = c.optString("parentGroupJid", ""),
                        isDefaultSubgroup = c.optBoolean("isDefaultSubgroup", false),
                        isLocked = c.optBoolean("locked", false)
                    )
                }
            }
            val chatsList = chatsMap.values.toList()
            for (ch in chatsList) {
                if (!ch.isGroup && !ch.isCommunityParent && !ch.jid.endsWith("@newsletter")) {
                    val bare = ch.jid.substringBefore("@")
                    val savedName = ch.name.isNotBlank() && ch.name != bare && ch.name != ch.jid && !ch.name.startsWith("+")
                    syncedContacts.add(
                        ContactEntity(
                            jid = ch.jid,
                            name = ch.name.ifBlank { bare },
                            aboutText = ch.aboutText,
                            avatarPath = ch.avatarPath,
                            isSaved = savedName,
                            updatedAt = maxOf(ch.lastMessageTimestamp, System.currentTimeMillis())
                        )
                    )
                }
            }
            if (syncedContacts.isNotEmpty()) {
                dao.upsertContacts(syncedContacts)
            }

            val msgList = mutableListOf<MessageEntity>()
            val hdParentIds = mutableListOf<String>()
            val msgsArr = json.optJSONArray("messages")
            if (msgsArr != null) {
                val batchIds = HashSet<String>(msgsArr.length() * 2)
                for (i in 0 until msgsArr.length()) {
                    msgsArr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let { batchIds.add(it) }
                }
                for (i in 0 until msgsArr.length()) {
                    val m = msgsArr.optJSONObject(i) ?: continue
                    val hdParentId = m.optString("hdParentId")
                    if (hdParentId.isNotBlank() && (hdParentId in batchIds || dao.messageExists(hdParentId))) {
                        hdParentIds.add(hdParentId)
                        continue
                    }
                    var entity = parseNormalizedMessage(m)
                    val canonMsgChat = canonicalizeAndMergeAlias(entity.chatJid, m.optString("altChatJid"))
                    if (canonMsgChat != entity.chatJid) {
                        entity = entity.copy(chatJid = canonMsgChat)
                    }
                    rememberPollDefinition(m, entity.chatJid)
                    val isGrpMsg = m.optBoolean("isGroup", entity.chatJid.endsWith("@g.us"))
                    val altS = stripJidDevice(m.optString("altSenderJid"))
                    if (isGrpMsg && DeviceContactFallbackResolver.isGroupJidLikeIdentifier(entity.senderJid, entity.chatJid)) {
                        entity = entity.copy(senderJid = "")
                    } else if (entity.senderJid.isNotBlank()) {
                        val canonSender = canonicalizeAndMergeAlias(entity.senderJid, altS).ifBlank { stripJidDevice(entity.senderJid) }
                        if (canonSender != entity.senderJid) {
                            entity = entity.copy(senderJid = canonSender)
                        }
                    }
                    val rawQuotedSender = entity.quotedSender?.trim().orEmpty()
                    if (rawQuotedSender.endsWith("@lid")) {
                        val canonQuoted = resolveCanonicalDmJid(rawQuotedSender, "", persistedLidToPn)
                        if (canonQuoted != rawQuotedSender) {
                            entity = entity.copy(quotedSender = canonQuoted)
                        }
                    }
                    if (!entity.isFromMe && DeviceContactFallbackResolver.isServerNameMissing(entity.senderName, entity.senderJid, altS)) {
                        val resolvedSName = resolveSenderNameLocally(entity.senderJid, altS, entity.senderName, entity.chatJid)
                        if (resolvedSName.isNotBlank()) {
                            entity = entity.copy(senderName = resolvedSName)
                        } else if (DeviceContactFallbackResolver.isGroupJidLikeIdentifier(entity.senderName, entity.chatJid)) {
                            entity = entity.copy(senderName = "")
                        }
                    } else if (!entity.isFromMe && entity.senderJid.isNotBlank() &&
                        DeviceContactFallbackResolver.isUsableDisplayName(entity.senderName, entity.senderJid, altS)
                    ) {
                        rememberPushname(entity.senderJid, entity.senderName.trim())
                        if (altS.isNotBlank()) rememberPushname(altS, entity.senderName.trim())
                    }
                    if (!entity.isFromMe && (unreadByChat[entity.chatJid] ?: 0) == 0 && entity.deliveryStatus != "PLAYED") {
                        entity = entity.copy(deliveryStatus = "READ")
                    }
                    if (entity.msgType == "CALL" && !entity.body.endsWith("|Incoming call")) {
                        val stale = dao.findPlaceholderCallMessage(entity.chatJid, entity.timestamp)
                        if (stale != null) {
                            dao.updateCallMessageDetails(stale.id, entity.body, entity.durationSec, entity.isFromMe)
                            continue
                        }
                    }
                    msgList.add(entity)
                }
            }

            dao.insertHistorySyncBatch(chatsList, msgList)
            if (hdParentIds.isNotEmpty()) dao.markHasHdCopy(hdParentIds.distinct())
            reconcileHistoryPins(chatsList)
            val statusSnap = _bridgeStatus.value
            if (unreadByChat.isNotEmpty()) {
                val syncedMsgsByGroup = msgList
                    .asSequence()
                    .filter { it.chatJid.endsWith("@g.us") && !it.isFromMe }
                    .groupBy { it.chatJid }
                for ((gJid, unread) in unreadByChat) {
                    if (!gJid.endsWith("@g.us")) continue
                    if (unread <= 0) {
                        UnreadMentionManager.clearChatMentions(gJid)
                    } else if (!isChatActivelyVisible(gJid)) {
                        val recentUnread = syncedMsgsByGroup[gJid]
                            .orEmpty()
                            .sortedByDescending { it.timestamp }
                            .take(unread.coerceAtMost(50))
                        for (m in recentUnread) {
                            if (UnreadMentionManager.doesMessageMentionMe(
                                    chatJid = gJid,
                                    mentionsCsv = m.mentionsCsv,
                                    isFromMe = m.isFromMe,
                                    ownJid = statusSnap.ownJid,
                                    ownLid = statusSnap.ownLid,
                                    lidToPn = persistedLidToPn
                                )
                            ) {
                                UnreadMentionManager.recordUnreadMention(gJid, m.id, m.timestamp)
                            }
                        }
                    }
                }
            }
            dao.deleteEmptyUnknownMessages()
            DeviceContactFallbackResolver.backfillMissingContactNames(applicationContext, dao)
            dao.cleanupEmptyProtocolChats()
            val statusesArr = json.optJSONArray("statuses")
            if (statusesArr != null && statusesArr.length() > 0) {
                val rawStatusIds = ArrayList<String>(statusesArr.length())
                val statusPairs = ArrayList<Pair<String, String>>(statusesArr.length())
                for (i in 0 until statusesArr.length()) {
                    val stObj = statusesArr.optJSONObject(i) ?: continue
                    val sid = stObj.optString("id")
                    if (sid.isBlank()) continue
                    rawStatusIds.add(sid)
                    statusPairs.add(sid to stObj.optString("hdParentId"))
                }
                // Also look up each HD copy's normal copy, so an HD status is saved once (#676).
                val lookupIds = (
                    rawStatusIds +
                        statusPairs.map { it.second }.filter { it.isNotBlank() } +
                        rawStatusIds.mapNotNull { hdStatusCopyByParent[it] }
                    ).distinct()
                val existingById = if (lookupIds.isNotEmpty()) {
                    lookupIds.chunked(250).flatMap { chunk ->
                        dao.getStatusesByIds(chunk)
                    }.associateBy { it.id }
                } else {
                    emptyMap()
                }
                val hdDropped = hdStatusDuplicates(statusPairs, { it in existingById }, { hdStatusCopyByParent[it] })
                val viewedViaDroppedCopy = LinkedHashSet<String>()
                val statusMap = LinkedHashMap<String, StatusEntity>(rawStatusIds.size)
                for (i in 0 until statusesArr.length()) {
                    val stObj = statusesArr.optJSONObject(i) ?: continue
                    val sid = stObj.optString("id")
                    if (sid.isBlank()) continue
                    val keptInstead = hdDropped[sid]
                    if (keptInstead != null) {
                        if (stObj.optBoolean("isViewed", false)) viewedViaDroppedCopy.add(keptInstead)
                        continue
                    }
                    val prev = statusMap[sid] ?: existingById[sid]
                    buildMergedStatusEntity(stObj, prev)?.let { built ->
                        statusMap[sid] = built
                    }
                    val hdParent = stObj.optString("hdParentId")
                    if (hdParent.isNotBlank()) rememberHdStatusCopy(hdParent, sid)
                }
                for (kept in viewedViaDroppedCopy) {
                    statusMap[kept]?.let { statusMap[kept] = it.copy(isViewed = true) }
                }
                if (statusMap.isNotEmpty()) {
                    runChunkedBulkWrites(statusMap.values.toList(), BULK_DB_TX_BATCH_SIZE) { chunk ->
                        dao.upsertStatuses(chunk)
                    }
                    sweepExpiredStatuses()
                }
                for (kept in viewedViaDroppedCopy) {
                    if (kept !in statusMap) dao.markStatusViewed(kept)
                }
            }
            val historyDb = WaUiDatabase.getInstance(applicationContext)
            val rxArr = json.optJSONArray("reactions")
            if (rxArr != null && rxArr.length() > 0) {
                val rxItems = ArrayList<JSONObject>(rxArr.length())
                for (i in 0 until rxArr.length()) {
                    rxArr.optJSONObject(i)?.let { rxItems.add(it) }
                }
                historyDb.withChunkedBulkTransactions(rxItems, BULK_DB_TX_BATCH_SIZE) { chunk ->
                    for (rxObj in chunk) {
                        handleReaction(rxObj)
                    }
                }
            }
            val pinsArr = json.optJSONArray("pins")
            if (pinsArr != null && pinsArr.length() > 0) {
                val pinItems = ArrayList<JSONObject>(pinsArr.length())
                for (i in 0 until pinsArr.length()) {
                    pinsArr.optJSONObject(i)?.let { pinItems.add(it) }
                }
                historyDb.withChunkedBulkTransactions(pinItems, BULK_DB_TX_BATCH_SIZE) { chunk ->
                    for (pinObj in chunk) {
                        handleMessagePinInChat(pinObj)
                    }
                }
            }
            val revokesArr = json.optJSONArray("revokes")
            if (revokesArr != null && revokesArr.length() > 0) {
                val revItems = ArrayList<JSONObject>(revokesArr.length())
                for (i in 0 until revokesArr.length()) {
                    revokesArr.optJSONObject(i)?.let { revItems.add(it) }
                }
                historyDb.withChunkedBulkTransactions(revItems, BULK_DB_TX_BATCH_SIZE) { chunk ->
                    for (revObj in chunk) {
                        handleMessageRevoke(revObj)
                    }
                }
            }
            if (msgList.isNotEmpty()) {
                drainOrphanEventsForMessages(msgList.map { it.id })
                if (msgList.any { it.isEphemeral && it.ephemeralDuration > 0 }) {
                    nextEphemeralExpiryMs = null
                }
            }
        } finally {
            if (hasPayload) {
                releaseSyncWakeLock()
            }
            if (isFinal) {
                runCatching { healGroupLastSenderNames() }
                scheduleMissingAvatarSync()
            }
        }
    }

    private fun triggerContactsAndAvatarsSync(jidsCsv: String) {
        runCatching {
            Whatsbridge::class.java
                .getMethod("syncContactsAndAvatars", String::class.java)
                .invoke(null, jidsCsv)
        }
    }

    private fun requestSingleAvatarIfNeeded(jid: String) {
        val clean = jid.trim()
        if (clean.isBlank() || clean == "status@broadcast" || clean.endsWith("@broadcast")) {
            return
        }
        if (requestedAvatarJids.size >= 4096 && !requestedAvatarJids.contains(clean)) {
            requestedAvatarJids.clear()
        }
        if (!requestedAvatarJids.add(clean)) {
            return
        }
        pendingAvatarBatch.add(clean)
        synchronized(avatarBatchLock) {
            if (avatarBatchFlushJob?.isActive == true) {
                return
            }
            avatarBatchFlushJob = serviceScope.launch(Dispatchers.IO) {
                delay(700L)
                while (true) {
                    val batch = ArrayList<String>(35)
                    val it = pendingAvatarBatch.iterator()
                    while (it.hasNext() && batch.size < 35) {
                        val next = it.next()
                        if (pendingAvatarBatch.remove(next)) {
                            batch.add(next)
                        }
                    }
                    if (batch.isNotEmpty() && runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                        triggerContactsAndAvatarsSync("avatars:" + batch.joinToString(","))
                    }
                    val done = synchronized(avatarBatchLock) {
                        if (pendingAvatarBatch.isEmpty()) {
                            avatarBatchFlushJob = null
                            true
                        } else {
                            false
                        }
                    }
                    if (done) break
                    delay(4_000L)
                }
            }
        }
    }

    private fun runAvatarVaultFetch(force: Boolean) {
        if (!force && !StealthMatrixManager.config.value.avatarVaultAutoFetchEnabled) return
        if (appOpenAvatarVaultJob?.isActive == true && !force) return
        if (force) appOpenAvatarVaultJob?.cancel()

        appOpenAvatarVaultJob = serviceScope.launch(Dispatchers.IO) {
            try {
                if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                    pendingAppOpenAvatarVaultFetch = true
                    return@launch
                }
                val cfg = StealthMatrixManager.config.value
                val resolveCanon: (String) -> String = { raw ->
                    val stripped = stripJidDevice(raw)
                    persistedLidToPn[stripped] ?: chatAliasToCanonical[stripped] ?: stripped
                }
                val contactsByJid = runCatching { dao.getAllContactsOnce() }.getOrDefault(emptyList())
                    .associateBy { resolveCanon(it.jid) }
                val chatsByJid = runCatching { dao.getAllChatsOnce() }.getOrDefault(emptyList())
                    .associateBy { resolveCanon(it.jid) }

                data class AvatarTarget(val jid: String, val displayName: String, val localAvatarPath: String?)

                val selectedSet = cfg.avatarVaultSelectedJids
                    .mapNotNull { resolveCanon(it).takeIf(String::isNotBlank) }
                    .toSet()
                val excludedSet = cfg.avatarVaultExcludedJids
                    .mapNotNull { resolveCanon(it).takeIf(String::isNotBlank) }
                    .toSet()

                val orderedTargets = LinkedHashMap<String, AvatarTarget>()
                val sortedChats = chatsByJid.values.sortedByDescending { it.lastMessageTimestamp }
                for (chat in sortedChats) {
                    val jid = resolveCanon(chat.jid)
                    if (!isAvatarVaultTargetEligible(jid, cfg.avatarVaultSelectedOnly, selectedSet, excludedSet)) {
                        continue
                    }
                    val contact = contactsByJid[jid]
                    val displayName = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
                        jid = jid,
                        explicitName = chat.name.ifBlank { pushnameCache[jid].orEmpty() },
                        chatsByJid = chatsByJid,
                        contactsByJid = contactsByJid,
                        lidToPn = persistedLidToPn
                    )
                    orderedTargets.putIfAbsent(
                        jid,
                        AvatarTarget(
                            jid = jid,
                            displayName = displayName,
                            localAvatarPath = chat.avatarPath ?: contact?.avatarPath
                        )
                    )
                }

                for (contact in contactsByJid.values) {
                    val jid = resolveCanon(contact.jid)
                    if (!isAvatarVaultTargetEligible(jid, cfg.avatarVaultSelectedOnly, selectedSet, excludedSet)) {
                        continue
                    }
                    val displayName = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
                        jid = jid,
                        explicitName = pushnameCache[jid].orEmpty(),
                        chatsByJid = chatsByJid,
                        contactsByJid = contactsByJid,
                        lidToPn = persistedLidToPn
                    )
                    orderedTargets.putIfAbsent(
                        jid,
                        AvatarTarget(
                            jid = jid,
                            displayName = displayName,
                            localAvatarPath = contact.avatarPath
                        )
                    )
                }

                val targets = if (cfg.avatarVaultSelectedOnly) {
                    orderedTargets.values.toList()
                } else {
                    orderedTargets.values.take(120)
                }
                if (targets.isEmpty()) return@launch

                targets.forEachIndexed { idx, target ->
                    if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@launch
                    if (SystemClock.elapsedRealtime() < rateLimitedUntilElapsedMs) return@launch
                    _avatarVaultFetchProgress.value = "Syncing pictures ${idx + 1}/${targets.size}…"

                    val existingPath = target.localAvatarPath?.takeIf { it.isNotBlank() }
                    if (existingPath != null) {
                        val existingFile = File(existingPath)
                        if (existingFile.exists() &&
                            existingFile.length() > 0L &&
                            !EagerMediaVault.isLowResAvatarFile(existingFile)
                        ) {
                            EagerMediaVault.archiveAvatarToVault(
                                context = applicationContext,
                                sourcePath = existingPath,
                                jid = target.jid,
                                displayName = target.displayName,
                                timestampMs = existingFile.lastModified(),
                                allowLowRes = false
                            )
                        }
                    }

                    val fetchedPath = runCatching {
                        Whatsbridge.fetchFullProfilePicture(target.jid)
                    }.getOrDefault("")
                    if (fetchedPath.isNotBlank()) {
                        EagerMediaVault.archiveAvatarToVault(
                            context = applicationContext,
                            sourcePath = fetchedPath,
                            jid = target.jid,
                            displayName = target.displayName,
                            timestampMs = System.currentTimeMillis(),
                            allowLowRes = false
                        )
                    }
                    delay(250L)
                }
                EagerMediaVault.pruneLowResAvatarsInVault(applicationContext)
            } finally {
                _avatarVaultFetchProgress.value = null
            }
        }
    }

    private fun scheduleMissingAvatarSync(includeStatuses: Boolean = true) {
        val elapsed = SystemClock.elapsedRealtime()
        if (lastAvatarSyncElapsedMs > 0L && elapsed - lastAvatarSyncElapsedMs < 300_000L) {
            return
        }
        lastAvatarSyncElapsedMs = elapsed
        missingAvatarSyncJob?.cancel()
        missingAvatarSyncJob = serviceScope.launch(Dispatchers.IO) {
            if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@launch
            val missing = LinkedHashSet<String>()
            if (includeStatuses) {
                val statuses = runCatching { dao.getAllStatusesOnce() }.getOrDefault(emptyList())
                for (st in statuses) {
                    val sJid = st.senderJid.trim()
                    if (sJid.isBlank() || sJid == "status@broadcast" || sJid.endsWith("@broadcast")) continue
                    val chatAvatar = runCatching { dao.getChat(sJid)?.avatarPath }.getOrNull()
                    val hasValidFile = !chatAvatar.isNullOrBlank() &&
                        File(chatAvatar).let { it.exists() && it.length() > 0L }
                    if (!hasValidFile && requestedAvatarJids.add(sJid)) {
                        missing.add(sJid)
                        if (missing.size >= 25) break
                    }
                }
            }
            val chats = runCatching { dao.getAllChatsOnce() }.getOrDefault(emptyList())
            for (ch in chats) {
                if (ch.jid == "status@broadcast" || ch.jid.endsWith("@broadcast")) {
                    continue
                }
                val hasValidFile = !ch.avatarPath.isNullOrBlank() &&
                    File(ch.avatarPath).let { it.exists() && it.length() > 0L }
                if (!hasValidFile && requestedAvatarJids.add(ch.jid)) {
                    missing.add(ch.jid)
                    if (missing.size >= 140) break
                }
            }
            if (missing.isEmpty()) return@launch
            val waves = missing.chunked(35).take(4)
            waves.forEachIndexed { idx, batch ->
                if (idx > 0) delay(8_500L + (idx * 750L))
                if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@launch
                triggerContactsAndAvatarsSync("avatars:" + batch.joinToString(","))
            }
        }
    }

    private suspend fun resolveSenderNameLocally(
        senderJid: String,
        altSenderJid: String,
        rawSenderName: String,
        chatJid: String
    ): String {
        val cleanSender = stripJidDevice(senderJid)
        val cleanAlt = stripJidDevice(altSenderJid)
        val cleanRaw = rawSenderName.trim()
        val allJids = linkedSetOf<String>()
        if (cleanSender.isNotBlank()) {
            allJids.add(cleanSender)
            allJids.addAll(getAliasesForJid(cleanSender))
        }
        if (cleanAlt.isNotBlank()) {
            allJids.add(cleanAlt)
            allJids.addAll(getAliasesForJid(cleanAlt))
        }
        val pnCandidate = allJids.firstOrNull { it.endsWith("@s.whatsapp.net") }.orEmpty()
        val effectivePrimary = pnCandidate.ifBlank { cleanSender }
        val effectiveAlt = allJids.firstOrNull { it != effectivePrimary }.orEmpty().ifBlank { cleanAlt }

        if (DeviceContactFallbackResolver.isPreferPhonebookEnabled() &&
            allJids.isNotEmpty() &&
            !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(effectivePrimary, chatJid)
        ) {
            val localName = DeviceContactFallbackResolver.lookupForParticipant(
                applicationContext,
                effectivePrimary,
                effectiveAlt
            )
            if (!localName.isNullOrBlank() &&
                !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(localName, chatJid) &&
                DeviceContactFallbackResolver.isUsableDisplayName(localName, effectivePrimary, effectiveAlt)
            ) {
                return localName.trim()
            }
        }
        fun fits(cand: String): Boolean =
            !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(cand, chatJid) &&
                allJids.all { j -> DeviceContactFallbackResolver.isUsableDisplayName(cand, j, effectiveAlt) }

        // WhatsApp shows the name you saved for someone ahead of the name they picked.
        val senderIsGroupLike = DeviceContactFallbackResolver.isGroupJidLikeIdentifier(cleanSender, chatJid)
        if (allJids.isNotEmpty() && !senderIsGroupLike) {
            for (j in allJids) {
                val saved = dao.getContact(j)?.takeIf { it.isSaved }?.name?.trim().orEmpty()
                if (saved.isNotBlank() && fits(saved)) return saved
            }
        }
        if (!DeviceContactFallbackResolver.isGroupJidLikeIdentifier(cleanRaw, chatJid) &&
            DeviceContactFallbackResolver.isUsableDisplayName(cleanRaw, effectivePrimary, effectiveAlt)
        ) {
            return cleanRaw
        }
        if (allJids.isEmpty()) return ""
        if (senderIsGroupLike) return ""

        val candidates = ArrayList<String>(allJids.size * 3 + 1)
        for (j in allJids) {
            dao.getChat(j)?.takeIf { !it.isGroup }?.name?.let { candidates.add(it) }
        }
        for (j in allJids) {
            pushnameCache[j]?.let { candidates.add(it) }
        }
        for (j in allJids) {
            dao.getContact(j)?.name?.let { candidates.add(it) }
        }
        DeviceContactFallbackResolver.lookupForParticipant(
            applicationContext,
            effectivePrimary,
            effectiveAlt
        )?.let { candidates.add(it) }

        return candidates.firstOrNull { fits(it) }?.trim().orEmpty()
    }

    /**
     * The name you saved for this person, looked up under every id WhatsApp uses for them (phone
     * number and LID). Null when there is none, or when "Prefer phonebook names" is on: the chat's
     * name already follows that choice then.
     */
    private suspend fun savedContactNameFor(jid: String): String? {
        if (DeviceContactFallbackResolver.isPreferPhonebookEnabled()) return null
        val clean = stripJidDevice(jid)
        if (clean.isBlank() || clean.endsWith("@g.us") || clean.endsWith("@newsletter")) return null
        val jids = linkedSetOf(clean).apply { addAll(getAliasesForJid(clean)) }
        for (j in jids) {
            val saved = dao.getContact(j)?.takeIf { it.isSaved }?.name?.trim().orEmpty()
            if (saved.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(saved, clean)) return saved
        }
        return null
    }

    private suspend fun healGroupLastSenderNames() {
        val groupChats = runCatching { dao.getAllChatsOnce() }
            .getOrDefault(emptyList())
            .filter { it.isGroup && !it.lastMessageFromMe }
        if (groupChats.isEmpty()) return

        val pendingResolution = LinkedHashMap<String, MutableList<Pair<ChatEntity, MessageEntity>>>()
        for (chat in groupChats) {
            val latest = dao.getLatestMessageForChat(chat.jid) ?: continue
            if (latest.isFromMe) {
                if (chat.lastMessageSenderName.isNotBlank()) {
                    dao.updateChatLastSenderName(chat.jid, "")
                }
                continue
            }
            if (DeviceContactFallbackResolver.isGroupJidLikeIdentifier(latest.senderJid, chat.jid)) {
                dao.updateChatLastSenderName(chat.jid, "")
                continue
            }
            val currentLabel = chat.lastMessageSenderName.trim()
            val needsHeal = currentLabel.isBlank() ||
                DeviceContactFallbackResolver.isGroupJidLikeIdentifier(currentLabel, chat.jid) ||
                DeviceContactFallbackResolver.isServerNameMissing(currentLabel, latest.senderJid)
            if (!needsHeal) continue

            val localName = resolveSenderNameLocally(latest.senderJid, "", latest.senderName, chat.jid)
            if (localName.isNotBlank()) {
                dao.updateMessageSenderName(latest.id, localName)
                dao.updateChatLastSenderName(chat.jid, localName)
            } else if (latest.senderJid.contains("@")) {
                pendingResolution.getOrPut(latest.senderJid) { mutableListOf() }.add(chat to latest)
            } else if (DeviceContactFallbackResolver.isGroupJidLikeIdentifier(currentLabel, chat.jid)) {
                dao.updateChatLastSenderName(chat.jid, "")
            }
        }
        if (pendingResolution.isEmpty()) return
        val rawJson = resolveParticipantNamesJson(pendingResolution.keys.take(40).joinToString(","))
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val preferPhonebook = DeviceContactFallbackResolver.isPreferPhonebookEnabled()
        for ((sJid, pairs) in pendingResolution) {
            val item = obj.optJSONObject(sJid) ?: continue
            val altJid = item.optString("altJid")
            val phone = item.optString("phone")
            val phonebookName = DeviceContactFallbackResolver
                .lookupForParticipant(applicationContext, sJid, altJid, phone)
                .orEmpty()
            val bestName = if (preferPhonebook) {
                sequenceOf(
                    phonebookName,
                    item.optString("savedName"),
                    item.optString("pushName"),
                    item.optString("name")
                )
            } else {
                sequenceOf(
                    item.optString("savedName"),
                    item.optString("pushName"),
                    item.optString("name"),
                    phonebookName
                )
            }.firstOrNull {
                !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it) &&
                    DeviceContactFallbackResolver.isUsableDisplayName(it, sJid, altJid)
            } ?: DeviceContactFallbackResolver.formatIntlPhoneCompact(phone)
            if (bestName.isNotBlank()) {
                for ((chat, msg) in pairs) {
                    dao.updateMessageSenderName(msg.id, bestName)
                    dao.updateChatLastSenderName(chat.jid, bestName)
                }
            }
        }
    }

    private suspend fun handleMessageUpsert(json: JSONObject) {
        // The HD copy of a photo or video we already have: keep just the first one (#412).
        val hdParentId = json.optString("hdParentId")
        if (hdParentId.isNotBlank() && dao.messageExists(hdParentId)) {
            // Show "HD" on the copy we kept.
            dao.markHasHdCopy(listOf(hdParentId))
            return
        }
        var msg = parseNormalizedMessage(json)
        if (msg.msgType == "UNKNOWN" && msg.body.isBlank() && !msg.isViewOnce) {
            if (!msg.isFromMe && (isBotChatJid(msg.chatJid) || isBotChatJid(msg.senderJid))) {
                unstartedBotAnswers.hold(msg.id, json)
            }
            return
        }
        val isSync = json.optBoolean("isSync", false)
        // Promote a working @bot JID only on live messages named "Meta AI" so synced or non-Meta AI bots never hijack the slot.
        if (!isSync) {
            val liveBotJid = listOf(msg.chatJid, json.optString("altChatJid"))
                .map { stripJidDevice(it) }
                .firstOrNull { MetaAiJids.isFreshBotJid(it) }
            if (liveBotJid != null) {
                val names = listOf(
                    dao.getChat(liveBotJid)?.name,
                    dao.getContact(liveBotJid)?.name,
                    msg.senderName,
                    pushnameCache[liveBotJid]
                )
                if (MetaAiJids.canPromote(liveBotJid, names)) {
                    setActiveMetaAiJid(MetaAiJids.normalizeBot(liveBotJid))
                }
            }
        }
        val canonicalChat = canonicalizeAndMergeAlias(msg.chatJid, json.optString("altChatJid"), nameHint = msg.senderName)
        if (canonicalChat != msg.chatJid) {
            msg = msg.copy(chatJid = canonicalChat)
        }
        rememberPollDefinition(json, msg.chatJid)
        val isGrp = json.optBoolean("isGroup", msg.chatJid.endsWith("@g.us"))
        val altSender = stripJidDevice(json.optString("altSenderJid"))
        if (isGrp && DeviceContactFallbackResolver.isGroupJidLikeIdentifier(msg.senderJid, msg.chatJid)) {
            msg = msg.copy(senderJid = "")
        } else if (msg.senderJid.isNotBlank()) {
            val canonicalSender = canonicalizeAndMergeAlias(msg.senderJid, altSender).ifBlank { stripJidDevice(msg.senderJid) }
            if (canonicalSender != msg.senderJid) {
                msg = msg.copy(senderJid = canonicalSender)
            }
        }
        val rawQuotedSender = msg.quotedSender?.trim().orEmpty()
        if (rawQuotedSender.endsWith("@lid")) {
            val canonQuoted = resolveCanonicalDmJid(rawQuotedSender, "", persistedLidToPn)
            if (canonQuoted != rawQuotedSender) {
                msg = msg.copy(quotedSender = canonQuoted)
            }
        }
        if (isGrp && !msg.isFromMe) {
            val resolvedSender = resolveSenderNameLocally(msg.senderJid, altSender, msg.senderName, msg.chatJid)
            if (resolvedSender.isNotBlank()) {
                msg = msg.copy(senderName = resolvedSender)
            } else if (DeviceContactFallbackResolver.isGroupJidLikeIdentifier(msg.senderName, msg.chatJid)) {
                msg = msg.copy(senderName = "")
            }
        }
        if (!msg.isFromMe && msg.senderJid.isNotBlank() &&
            DeviceContactFallbackResolver.isUsableDisplayName(msg.senderName, msg.senderJid, altSender)
        ) {
            val trimmedSenderName = msg.senderName.trim()
            rememberPushname(msg.senderJid, trimmedSenderName)
            if (altSender.isNotBlank()) rememberPushname(altSender, trimmedSenderName)
        }
        val isActiveChat = isChatActivelyVisible(msg.chatJid)
        // A message landing in the open chat isn't read yet: the chat screen sends its read
        // receipt once it has actually been on screen (ReadReceiptBatcher, Part A5).
        val usableSender = msg.senderName.takeIf {
            !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, msg.chatJid) &&
                DeviceContactFallbackResolver.isUsableDisplayName(
                    it,
                    if (isGrp) msg.senderJid else msg.chatJid,
                    altSender
                )
        }
        val nameHint = if (!isGrp && !msg.isFromMe) {
            usableSender ?: pushnameCache[msg.chatJid] ?: ""
        } else {
            pushnameCache[msg.chatJid] ?: ""
        }
        if (msg.msgType == "CALL" && !msg.body.endsWith("|Incoming call")) {
            val placeholder = dao.findPlaceholderCallMessage(msg.chatJid, msg.timestamp)
            if (placeholder != null) {
                dao.updateCallMessageDetails(placeholder.id, msg.body, msg.durationSec, msg.isFromMe)
                return
            }
        }
        pendingDownloadedMedia.remove(msg.id)?.let { early ->
            msg = msg.copy(
                localMediaPath = early.localPath,
                mediaSha256 = early.sha256.ifBlank { msg.mediaSha256 },
                fileSize = if (early.fileSize > 0L) early.fileSize else msg.fileSize,
                waveformCsv = early.waveformCsv.ifBlank { msg.waveformCsv }
            )
        }
        val insertedNew = dao.upsertIncomingMessageAndRefreshChat(
            message = msg,
            chatNameHint = nameHint,
            isGroup = isGrp,
            incrementUnread = !isSync && !isActiveChat
        )
        pendingDownloadedMedia.remove(msg.id)?.let { raceDl ->
            dao.updateMessageMedia(
                msg.id,
                raceDl.localPath,
                raceDl.sha256,
                raceDl.fileSize,
                raceDl.waveformCsv
            )
            msg = msg.copy(
                localMediaPath = raceDl.localPath,
                mediaSha256 = raceDl.sha256.ifBlank { msg.mediaSha256 },
                fileSize = if (raceDl.fileSize > 0L) raceDl.fileSize else msg.fileSize,
                waveformCsv = raceDl.waveformCsv.ifBlank { msg.waveformCsv }
            )
            if (msg.msgType == "PTT" || msg.msgType == "AUDIO") {
                EagerMediaVault.transcribeAndExtractWaveformAsync(
                    context = applicationContext,
                    dao = dao,
                    messageId = msg.id,
                    localPath = raceDl.localPath,
                    durationSec = msg.durationSec,
                    existingWaveformCsv = msg.waveformCsv
                )
            }
        }
        if (msg.isEphemeral && msg.ephemeralDuration > 0) {
            nextEphemeralExpiryMs = null
        }
        if (!isGrp && !msg.isFromMe && !msg.chatJid.endsWith("@newsletter") &&
            DeviceContactFallbackResolver.isUsableDisplayName(nameHint, msg.chatJid)
        ) {
            dao.upsertContacts(
                listOf(
                    ContactEntity(
                        jid = msg.chatJid,
                        name = nameHint,
                        isSaved = false,
                        updatedAt = msg.timestamp
                    )
                )
            )
        }
        drainOrphanEventsForMessage(msg.id)
        if (!isSync && !msg.isFromMe) {
            clearTypingOnIncomingMessage(msg.chatJid)
        }
        if (dao.getChat(msg.chatJid)?.avatarPath.isNullOrBlank()) {
            requestSingleAvatarIfNeeded(msg.chatJid)
        }
        val preExistingChatTs = dao.getChat(msg.chatJid)?.lastMessageTimestamp ?: 0L
        if (isGrp && insertedNew && !isSync && !msg.isFromMe) {
            val statusSnap = _bridgeStatus.value
            if (UnreadMentionManager.doesMessageMentionMe(
                    chatJid = msg.chatJid,
                    mentionsCsv = msg.mentionsCsv,
                    isFromMe = false,
                    ownJid = statusSnap.ownJid,
                    ownLid = statusSnap.ownLid,
                    lidToPn = persistedLidToPn
                )
            ) {
                UnreadMentionManager.recordUnreadMention(msg.chatJid, msg.id, msg.timestamp)
            }
        }
        if (isActiveChat || (msg.isFromMe && (!isSync || msg.timestamp >= preExistingChatTs - 1000L))) {
            dao.clearLocalUnread(msg.chatJid)
            if (msg.isFromMe) {
                UnreadMentionManager.markMentionsSeenUpTo(msg.chatJid, msg.timestamp)
                val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                runCatching { mgr?.cancel(notificationIdForChat(msg.chatJid)) }; refreshMessageGroupSummary(mgr)
            }
        }
        val targetChat = dao.getChat(msg.chatJid)
        val suppressHiddenAlerts = AppLockManager.shouldSuppressAlertsForChat(targetChat?.isLocked == true)
        val isMedia = msg.msgType in setOf("IMAGE", "VIDEO", "AUDIO", "PTT", "DOCUMENT", "STICKER") ||
            msg.mimeType.startsWith("image/", ignoreCase = true) ||
            msg.mimeType.startsWith("video/", ignoreCase = true) ||
            msg.mimeType.startsWith("audio/", ignoreCase = true) ||
            msg.mimeType.startsWith("application/", ignoreCase = true)
        if (shouldAutoDownloadIncomingMessage(
                insertedNew = insertedNew,
                isSync = isSync,
                isMedia = isMedia,
                isFromMe = msg.isFromMe,
                localMediaPathBlank = msg.localMediaPath.isNullOrBlank()
            ) && !isViewOnceBlockedDownload(msg, userInitiated = false)
        ) {
            if (msg.isViewOnce ||
                StealthMatrixManager.isAutoDownloadAllowed(applicationContext, msg.msgType, msg.mimeType, chatJid = msg.chatJid)
            ) {
                requestMediaDownload(applicationContext, msg, userInitiated = false)
            }
        } else if (msg.isViewOnce && !msg.isFromMe && !msg.localMediaPath.isNullOrBlank()) {
            exportIncomingMediaToGalleryIfEligible(
                context = applicationContext,
                msg = msg,
                localPath = msg.localMediaPath,
                mediaType = msg.msgType,
                mimeType = msg.mimeType,
                isHistorical = isSync,
                isFromMe = msg.isFromMe
            )
        }
        if (insertedNew && !isSync && !msg.isFromMe && !isActiveChat && !msg.chatJid.endsWith("@newsletter")) {
            if (!suppressHiddenAlerts) {
                postIncomingMessageNotification(msg, isGrp)
            }
        }
    }

    private suspend fun postIncomingMessageNotification(msg: MessageEntity, isGroup: Boolean) {
        if (msg.chatJid == "status@broadcast" || msg.chatJid.endsWith("@newsletter")) return
        val chat = dao.getChat(msg.chatJid)
        if (chat?.isMuted == true || chat?.isArchived == true) return
        // #569: a chat deleted while muted comes back muted.
        if (chat != null) {
            KeptChatMutes.take(applicationContext, msg.chatJid)?.let { muteEnd ->
                dao.updateMuted(msg.chatJid, true, muteEnd)
                return
            }
        }
        if (AppLockManager.shouldSuppressAlertsForChat(chat?.isLocked == true)) return
        val stealthCfg = StealthMatrixManager.config.value
        if (isGroup && !stealthCfg.notifyGroupEnabled) return
        if (!isGroup && !stealthCfg.notifyDmEnabled) return

        val alertMode = resolveIncomingAlertMode(
            isUiForeground = isUiForeground,
            activeChatJid = activeChatJid.value,
            messageChatJid = msg.chatJid
        )
        if (alertMode == IncomingAlertMode.IN_APP_TONE) {
            // On the chat list: the list updates in front of you, so just a soft tone (no banner).
            SoundPoolManager.playIncoming()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        // Like WhatsApp, a 1:1 chat is titled with the name you saved for the person ("Talha"),
        // not the name they picked ("talha"). The saved name can sit under their other id (phone
        // number vs LID), so the chat row may still hold the picked name: fix that row too.
        val savedDmName = if (isGroup) null else savedContactNameFor(msg.chatJid)
        if (savedDmName != null && chat != null && chat.name.trim() != savedDmName) {
            dao.updateChatName(msg.chatJid, savedDmName, overwrite = true)
        }
        val chatTitle = savedDmName ?: chat?.name?.takeIf {
            DeviceContactFallbackResolver.isUsableDisplayName(it, msg.chatJid)
        } ?: msg.senderName.takeIf {
            !isGroup && DeviceContactFallbackResolver.isUsableDisplayName(it, msg.chatJid)
        } ?: if (msg.chatJid.endsWith("@lid", ignoreCase = true)) {
            ParticipantDisplayResolver.formatUnresolvedLidLabel(msg.chatJid)
        } else if (msg.chatJid.endsWith("@s.whatsapp.net", ignoreCase = true)) {
            DeviceContactFallbackResolver.formatIntlPhoneCompact(msg.chatJid.substringBefore("@"))
                .ifBlank { msg.chatJid.substringBefore("@") }
        } else {
            msg.chatJid.substringBefore("@")
        }

        val bodyPreview = notificationBodyPreview(
            msgType = msg.msgType,
            body = msg.body,
            isViewOnce = msg.isViewOnce,
            durationSec = msg.durationSec
        )

        val senderLabel = if (isGroup) {
            resolveSenderNameLocally(msg.senderJid, "", msg.senderName, msg.chatJid)
                .takeIf { it.isNotBlank() }
                ?: if (msg.senderJid.endsWith("@lid", ignoreCase = true)) {
                    ParticipantDisplayResolver.formatUnresolvedLidLabel(msg.senderJid)
                } else if (msg.senderJid.endsWith("@s.whatsapp.net", ignoreCase = true)) {
                    DeviceContactFallbackResolver.formatIntlPhoneCompact(msg.senderJid.substringBefore("@"))
                        .ifBlank { msg.senderJid.substringBefore("@") }
                } else {
                    msg.senderJid.substringBefore("@").substringBefore(":").ifBlank { chatTitle }
                }
        } else {
            chatTitle
        }

        val entry = NotificationHistoryEntry(
            senderName = senderLabel,
            text = bodyPreview,
            timestamp = msg.timestamp,
            isSelf = false
        )
        val state = notificationThreads.compute(msg.chatJid) { _, existing ->
            val updated = (existing?.entries.orEmpty() + entry).takeLast(6)
            NotificationChatState(
                chatTitle = chatTitle,
                isGroup = isGroup,
                lastMessageId = msg.id,
                entries = updated
            )
        } ?: return

        dispatchChatNotification(
            applicationContext,
            msg.chatJid,
            state,
            alertOnce = false,
            alertWhileOpen = alertMode == IncomingAlertMode.FULL_ALERT
        )
    }

    private suspend fun buildMergedStatusEntity(
        json: JSONObject,
        existingStatus: StatusEntity?
    ): StatusEntity? {
        val id = json.optString("id")
        if (id.isBlank()) return null
        val rawSenderJid = stripJidDevice(json.optString("senderJid"))
        val rawAltSenderJid = stripJidDevice(json.optString("altSenderJid"))
        val senderJid = canonicalizeAndMergeAlias(rawSenderJid, rawAltSenderJid).ifBlank { rawSenderJid }
        val candidateJids = listOf(senderJid, rawSenderJid, rawAltSenderJid)
            .filter { it.isNotBlank() }
            .distinct()

        val rawName = json.optString("senderName").trim()
        val rawIsUseful = rawName.isNotBlank() &&
            !isNumericOrPhoneString(rawName) &&
            rawName != senderJid &&
            rawName != senderJid.substringBefore("@")
        if (rawIsUseful && senderJid.isNotBlank()) {
            rememberPushname(senderJid, rawName)
        }

        val chatBetterName = candidateJids.firstNotNullOfOrNull { j ->
            dao.getChat(j)?.name?.trim()?.takeIf {
                it.isNotBlank() && !isNumericOrPhoneString(it) && it != j && it != j.substringBefore("@")
            }
        }
        val cacheBetterName = candidateJids.firstNotNullOfOrNull { j ->
            pushnameCache[j]?.trim()?.takeIf {
                it.isNotBlank() && !isNumericOrPhoneString(it) && it != j && it != j.substringBefore("@")
            }
        }
        val existingBetterName = existingStatus?.senderName?.trim()?.takeIf {
            it.isNotBlank() && it != "Status" && !isNumericOrPhoneString(it) &&
                it != senderJid && it != senderJid.substringBefore("@")
        }

        val resolvedName = when {
            rawIsUseful -> rawName
            chatBetterName != null -> chatBetterName
            cacheBetterName != null -> cacheBetterName
            existingBetterName != null -> existingBetterName
            rawName.isNotBlank() -> rawName
            else -> candidateJids.firstNotNullOfOrNull { j ->
                dao.getChat(j)?.name?.takeIf { it.isNotBlank() } ?: pushnameCache[j]
            } ?: senderJid.substringBefore("@").ifBlank { "Status" }
        }
        val existingPath = existingStatus?.localMediaPath?.takeIf {
            it.isNotBlank() && File(it).exists()
        } ?: json.optString("mediaPath").takeIf { it.isNotBlank() && File(it).exists() }
        return StatusEntity(
            id = id,
            senderJid = senderJid,
            senderName = resolvedName,
            caption = json.optString("body"),
            msgType = json.optString("msgType", "IMAGE"),
            mimeType = json.optString("mimeType"),
            localMediaPath = existingPath,
            timestamp = json.optLong("timestamp", System.currentTimeMillis()),
            isRevoked = existingStatus?.isRevoked == true,
            revokedAt = existingStatus?.revokedAt ?: 0L,
            isViewed = (existingStatus?.isViewed == true) || json.optBoolean("isViewed", false)
        )
    }

    private suspend fun sweepExpiredStatuses() {
        val elapsed = SystemClock.elapsedRealtime()
        if (lastStatusSweepElapsedMs > 0L && elapsed - lastStatusSweepElapsedMs < 300_000L) {
            return
        }
        lastStatusSweepElapsedMs = elapsed
        // Issue #65: Periodically sweep expired statuses (>24h) so old stories never linger
        val sweepCutoff = System.currentTimeMillis() - StealthMatrixManager.statusKeepWindowMs()
        val expiredList = dao.getExpiredStatuses(sweepCutoff)
        if (expiredList.isNotEmpty()) {
            expiredList.forEach { old ->
                com.wa.beastclient.data.media.MediaThumbs.delete(applicationContext, old.id)
                old.localMediaPath?.let { path ->
                    runCatching {
                        val f = File(path)
                        if (f.exists() && f.absolutePath.contains("status")) {
                            f.delete()
                        }
                    }
                }
            }
            dao.purgeExpiredStatusesWithReceipts(sweepCutoff)
        }
    }

    private suspend fun handleStatusUpsert(json: JSONObject) {
        val id = json.optString("id")
        if (id.isBlank()) return
        if (dropHdStatusCopy(id, json.optString("hdParentId"), json.optBoolean("isViewed", false))) return
        val status = buildMergedStatusEntity(json, dao.getStatusById(id)) ?: return
        dao.upsertStatus(status)
        sweepExpiredStatuses()
        if (status.senderJid.isNotBlank() && dao.getChat(status.senderJid)?.avatarPath.isNullOrBlank()) {
            requestSingleAvatarIfNeeded(status.senderJid)
        }
    }

    /**
     * #676: a photo or video status posted in HD comes as two messages, so the second copy is
     * dropped and the status shows once. True when [id] is that second copy.
     */
    private suspend fun dropHdStatusCopy(id: String, hdParentId: String, isViewed: Boolean): Boolean {
        val hdCopy = hdStatusCopyByParent[id]
        val saved = listOfNotNull(id, hdParentId.takeIf { it.isNotBlank() }, hdCopy)
            .filterTo(HashSet()) { dao.getStatusById(it) != null }
        val keptInstead = hdStatusDuplicates(listOf(id to hdParentId), { it in saved }, { hdCopy })[id]
        if (keptInstead != null) {
            if (isViewed) dao.markStatusViewed(keptInstead)
            return true
        }
        if (hdParentId.isNotBlank()) rememberHdStatusCopy(hdParentId, id)
        return false
    }

    /** Notes that the HD copy [copyId] was kept for [parentId], so the normal copy is dropped later. */
    private fun rememberHdStatusCopy(parentId: String, copyId: String) {
        if (hdStatusCopyByParent.size > 2_000) hdStatusCopyByParent.clear()
        hdStatusCopyByParent[parentId] = copyId
    }

    private suspend fun handleMessageRevoke(json: JSONObject, allowParkOrphan: Boolean = true) {
        val targetId = json.optString("targetMessageId")
        val revokedAt = json.optLong("revokedAt", 0L).takeIf { it > 0L } ?: System.currentTimeMillis()
        val isStatus = json.optBoolean("isStatus", false)
        if (targetId.isBlank()) return
        if (isStatus) {
            dao.markStatusRevoked(targetId, revokedAt)
            return
        }
        val existing = dao.getMessage(targetId)
        if (existing == null) {
            if (allowParkOrphan) {
                orphanEvents.park(
                    dao = dao,
                    targetMessageId = targetId,
                    eventType = "MESSAGE_REVOKE",
                    payload = json,
                    eventTs = revokedAt
                )
            }
            return
        }
        if (StealthMatrixManager.config.value.keepsHistoryFor(existing.chatJid)) {
            dao.markMessageRevoked(targetId, revokedAt)
        } else {
            UnreadMentionManager.removeMention(existing.chatJid, targetId)
            deleteMessagePermanentlyInternal(applicationContext, dao, targetId)
        }
    }

    /** Meta AI's answer while it is typed: saved in batches, without an "Edited" mark. */
    private val botAnswerStream by lazy {
        BotAnswerStream(
            scope = serviceScope,
            now = { android.os.SystemClock.uptimeMillis() },
            save = { id, text -> dao.applyBotStreamText(id, text) }
        )
    }

    private val unstartedBotAnswers = UnstartedBotAnswers()

    private suspend fun handleMessageEdit(json: JSONObject, allowParkOrphan: Boolean = true) {
        val targetId = json.optString("targetMessageId")
        val newBody = json.optString("newBody")
        val editedAt = json.optLong("editedAt", System.currentTimeMillis())
        if (targetId.isNotBlank()) {
            val target = dao.getMessage(targetId)
            if (target == null) {
                val botAnswer = unstartedBotAnswers.start(targetId, newBody)
                if (botAnswer != null) {
                    handleMessageUpsert(botAnswer)
                } else if (allowParkOrphan) {
                    orphanEvents.park(
                        dao = dao,
                        targetMessageId = targetId,
                        eventType = "MESSAGE_EDIT",
                        payload = json,
                        eventTs = editedAt
                    )
                }
                return
            }
            // Meta AI writes its answer as a run of edits. Show it growing, not as "Edited".
            val botStep = json.optString("botEdit")
            if (!target.isFromMe && (botStep.isNotEmpty() || isBotChatJid(target.chatJid))) {
                botAnswerStream.offer(targetId, newBody, final = botStep == "last")
                return
            }
            val chatJid = target.chatJid
            dao.applyMessageEdit(
                targetId, newBody, editedAt,
                keepHistory = chatJid.isBlank() || StealthMatrixManager.config.value.keepsHistoryFor(chatJid)
            )
        }
    }

    private fun isBotChatJid(jid: String): Boolean =
        jid.endsWith("@bot", ignoreCase = true) || MetaAiJids.isLegacy(jid)

    /** Saves a poll's options when a poll message arrives (#443). */
    private suspend fun rememberPollDefinition(json: JSONObject, chatJid: String) {
        if (json.optString("msgType") != "POLL") return
        val options = json.optJSONArray("pollOptions") ?: return
        val id = json.optString("id").ifBlank { return }
        val names = (0 until options.length()).mapNotNull { options.optString(it).takeIf(String::isNotBlank) }
        if (names.isEmpty()) return
        // Keep options people added later, whichever arrived first.
        val merged = mergePollOptions(names, dao.getPoll(id)?.optionsJson)
        dao.upsertPoll(
            PollEntity(
                messageId = id,
                chatJid = chatJid,
                optionsJson = JSONArray(merged).toString(),
                selectableCount = json.optInt("pollSelectable", 1).coerceIn(1, merged.size)
            )
        )
    }

    /** Someone added an option to a poll; the bridge sends the full list. */
    private suspend fun handlePollOptions(json: JSONObject) {
        val pollId = json.optString("pollId").ifBlank { return }
        val options = json.optJSONArray("options") ?: return
        val names = (0 until options.length()).mapNotNull { options.optString(it).takeIf(String::isNotBlank) }
        if (names.isEmpty()) return
        val existing = dao.getPoll(pollId)
        val merged = mergePollOptions(names, existing?.optionsJson)
        dao.upsertPoll(
            PollEntity(
                messageId = pollId,
                chatJid = existing?.chatJid ?: json.optString("chatJid"),
                optionsJson = JSONArray(merged).toString(),
                selectableCount = (existing?.selectableCount ?: 1).let { sel ->
                    // "Several answers" polls let you pick every option, the new one included.
                    if (existing != null && sel >= mergePollOptions(emptyList(), existing.optionsJson).size) merged.size else sel
                }.coerceIn(1, merged.size)
            )
        )
    }

    /** One person's latest choice on a poll (#443). An empty list means they took their vote back. */
    private suspend fun handlePollVote(json: JSONObject) {
        val pollId = json.optString("pollId").ifBlank { return }
        val rawVoter = stripJidDevice(json.optString("voterJid"))
        val altVoter = stripJidDevice(json.optString("voterAltJid"))
        val status = _bridgeStatus.value
        val isFromMe = json.optBoolean("isFromMe", false) ||
            json.optString("voter") == PollVoteEntity.ME ||
            ParticipantDisplayResolver.isSelfParticipant(
                rawJid = rawVoter,
                altJid = altVoter,
                ownJid = status.ownJid,
                ownLid = status.ownLid,
                lidToPn = persistedLidToPn
            )
        val voterJid = if (isFromMe) status.ownJid else canonicalizeAndMergeAlias(rawVoter, altVoter).ifBlank { rawVoter }
        val key = if (isFromMe) PollVoteEntity.ME else voterJid.ifBlank { json.optString("voter") }
        if (key.isBlank()) return
        val picked = json.optJSONArray("options") ?: JSONArray()
        dao.applyPollVote(
            PollVoteEntity(
                pollId = pollId,
                voter = key,
                voterJid = voterJid,
                optionsJson = picked.toString(),
                updatedAt = json.optLong("timestamp", System.currentTimeMillis())
            )
        )
    }

    /** Contacts' WhatsApp @usernames (#98). A blank username means it was removed. */
    private suspend fun handleUsernamesUpdate(json: JSONObject) {
        val users = json.optJSONArray("users") ?: return
        val now = System.currentTimeMillis()
        val upserts = ArrayList<ContactUsernameEntity>()
        val removals = ArrayList<String>()
        for (i in 0 until users.length()) {
            val u = users.optJSONObject(i) ?: continue
            val ids = listOf(u.optString("jid"), u.optString("altJid"))
                .map { stripJidDevice(it) }
                .filter { it.isNotBlank() }
                .distinct()
            val username = u.optString("username").trim().removePrefix("@")
            if (username.isBlank()) removals += ids
            else ids.forEach { upserts += ContactUsernameEntity(it, username, now) }
        }
        if (removals.isNotEmpty()) dao.deleteContactUsernamesBatched(removals)
        if (upserts.isNotEmpty()) dao.upsertContactUsernamesBatched(upserts)
    }

    private suspend fun handleReaction(json: JSONObject, allowParkOrphan: Boolean = true) {
        val targetId = json.optString("targetMessageId")
        if (targetId.isBlank()) return
        val summary = json.optString("reactionSummary").trim()
        val emoji = json.optString("emoji")
        val rawSenderJid = stripJidDevice(json.optString("senderJid"))
        val altSenderJid = stripJidDevice(json.optString("altSenderJid"))
        val senderJid = canonicalizeAndMergeAlias(rawSenderJid, altSenderJid).ifBlank { rawSenderJid }
        val senderNameHint = json.optString("senderName").trim()
        val status = _bridgeStatus.value
        val isFromMe = json.optBoolean("isFromMe", false) ||
            ParticipantDisplayResolver.isSelfParticipant(
                rawJid = senderJid,
                altJid = altSenderJid,
                ownJid = status.ownJid,
                ownLid = status.ownLid,
                lidToPn = persistedLidToPn
            )
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        val rawChat = json.optString("chatJid")
        val rawAlt = json.optString("altChatJid")
        if (rawChat.isNotBlank() && rawAlt.isNotBlank()) {
            canonicalizeAndMergeAlias(rawChat, rawAlt)
        }
        if (!isFromMe && senderJid.isNotBlank() &&
            DeviceContactFallbackResolver.isUsableDisplayName(senderNameHint, senderJid, altSenderJid)
        ) {
            pushnameCache[senderJid] = senderNameHint
            if (rawSenderJid.isNotBlank()) pushnameCache[rawSenderJid] = senderNameHint
            if (altSenderJid.isNotBlank()) pushnameCache[altSenderJid] = senderNameHint
            propagateStatusAndSenderName(senderJid, senderNameHint, overwriteStatus = false)
        }
        val existing = dao.getMessage(targetId)
        if (existing == null) {
            if (allowParkOrphan) {
                orphanEvents.park(
                    dao = dao,
                    targetMessageId = targetId,
                    eventType = "MESSAGE_REACTION",
                    payload = json,
                    eventTs = ts
                )
            }
            return
        }
        if (summary.isNotBlank() || existing.chatJid.endsWith("@newsletter")) {
            // Channel reactions arrive as aggregate counts, not per-participant entries.
            val updated = when {
                summary.isNotBlank() -> summary
                emoji.isBlank() -> ""
                existing.reactionSummary.isBlank() -> emoji
                existing.reactionSummary.contains(emoji) -> existing.reactionSummary
                else -> "${existing.reactionSummary} $emoji"
            }
            dao.updateReactionSummary(targetId, updated)
        } else {
            val actor = if (isFromMe) {
                MessageReactionEntity.ME_ACTOR
            } else {
                senderJid.ifBlank { "unknown" }
            }
            dao.applyReaction(targetId, actor, emoji, ts)
        }
    }

    private suspend fun handleMessagePinInChat(json: JSONObject, allowParkOrphan: Boolean = true) {
        val targetId = json.optString("targetMessageId")
        if (targetId.isBlank()) return
        val isUnpin = json.optBoolean("isUnpin", false)
        val durationSec = json.optLong("durationSec", 0L)
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        val pinnedUntil = if (!isUnpin && durationSec > 0) ts + (durationSec * 1000L) else 0L

        val existing = dao.getMessage(targetId)
        if (existing == null) {
            if (allowParkOrphan) {
                orphanEvents.park(
                    dao = dao,
                    targetMessageId = targetId,
                    eventType = "MESSAGE_PIN_IN_CHAT",
                    payload = json,
                    eventTs = ts
                )
            }
            return
        }
        dao.updateMessagePinnedStatus(
            messageId = targetId,
            isPinned = !isUnpin,
            pinnedAt = ts,
            pinnedUntil = pinnedUntil
        )
    }

    private suspend fun handleViewOnceStripped(json: JSONObject) {
        val id = json.optString("id")
        if (id.isBlank()) return
        _downloadingMediaIds.value = _downloadingMediaIds.value - id
        _failedMediaIds.value = _failedMediaIds.value - id
        val existing = dao.getMessage(id)
        val existingHasFile = !existing?.localMediaPath.isNullOrBlank() &&
            File(existing.localMediaPath).let { it.exists() && it.length() > 0L }
        if (existingHasFile) return
        val isUnavailableStub = json.optBoolean("isUnavailableStub", false)
        val requestedState = json.optString("viewOnceState")
            .takeIf { it.isNotBlank() }
            ?: if (isUnavailableStub) "AVAILABLE" else "STRIPPED"
        val resolvedVoState = if (existing?.viewOnceState == "STRIPPED") "STRIPPED" else requestedState
        val mediaTypeHint = json.optString("mediaType")
        val resolvedType = when {
            existing?.msgType in setOf("IMAGE", "VIDEO", "PTT", "AUDIO") -> existing!!.msgType
            mediaTypeHint in setOf("IMAGE", "VIDEO", "PTT", "AUDIO", "VIEW_ONCE_STUB") -> mediaTypeHint
            isUnavailableStub -> "VIEW_ONCE_STUB"
            else -> "VIEW_ONCE_STRIPPED"
        }
        val resolvedMime = existing?.mimeType?.takeIf {
            it.isNotBlank() && !it.equals("application/x-view-once-stub", ignoreCase = true)
        } ?: "application/x-view-once-stub"
        val rawChat = json.optString("chatJid").ifBlank { existing?.chatJid.orEmpty() }
        val canonicalChat = canonicalizeAndMergeAlias(rawChat, json.optString("altChatJid")).ifBlank { rawChat }
        val rawSender = stripJidDevice(json.optString("senderJid").ifBlank { existing?.senderJid.orEmpty() })
        val altSender = stripJidDevice(json.optString("altSenderJid"))
        val canonicalSender = canonicalizeAndMergeAlias(rawSender, altSender).ifBlank { rawSender }
        val isFromMe = json.optBoolean("isFromMe", existing?.isFromMe ?: false)
        val rawPush = json.optString("pushName").ifBlank { existing?.senderName.orEmpty() }
        val resolvedSenderName = if (isFromMe) {
            "You"
        } else {
            resolveSenderNameLocally(canonicalSender, altSender, rawPush, canonicalChat)
                .ifBlank { rawPush.takeIf { DeviceContactFallbackResolver.isUsableDisplayName(it, canonicalSender, altSender) }.orEmpty() }
        }
        val msg = MessageEntity(
            id = id,
            chatJid = canonicalChat,
            senderJid = canonicalSender,
            senderName = resolvedSenderName,
            isFromMe = isFromMe,
            timestamp = json.optLong("timestamp", existing?.timestamp ?: System.currentTimeMillis()),
            body = if (isUnavailableStub) "" else json.optString("reason", existing?.body.orEmpty()),
            msgType = resolvedType,
            mimeType = resolvedMime,
            durationSec = existing?.durationSec ?: 0,
            fileSize = existing?.fileSize ?: 0L,
            isViewOnce = true,
            viewOnceState = resolvedVoState,
            deliveryStatus = existing?.deliveryStatus?.ifBlank { "DELIVERED" } ?: "DELIVERED"
        )
        dao.upsertIncomingMessageAndRefreshChat(
            message = msg,
            chatNameHint = if (!msg.chatJid.endsWith("@g.us") && !isFromMe) msg.senderName else "",
            isGroup = msg.chatJid.endsWith("@g.us"),
            incrementUnread = existing == null && !isChatActivelyVisible(msg.chatJid)
        )
    }

    private suspend fun handleViewOnceExpired(json: JSONObject) {
        val messageId = json.optString("messageId")
        val mediaTypeHint = json.optString("mediaType")
        if (messageId.isBlank()) return
        _downloadingMediaIds.value = _downloadingMediaIds.value - messageId
        _failedMediaIds.value = _failedMediaIds.value - messageId
        dao.markViewOnceStrippedIfUndownloaded(messageId, mediaTypeHint)
    }

    private suspend fun handleUndecryptableStub(json: JSONObject) {
        val id = json.optString("id")
        val rawChatJid = json.optString("chatJid")
        if (id.isBlank() || rawChatJid.isBlank() || rawChatJid == "status@broadcast" || rawChatJid.endsWith("@broadcast")) return
        val existing = dao.getMessage(id)
        if (existing != null && existing.msgType != "UNDECRYPTABLE") return

        val canonicalChat = canonicalizeAndMergeAlias(rawChatJid, json.optString("altChatJid"))
        val rawSender = stripJidDevice(json.optString("senderJid"))
        val altSender = stripJidDevice(json.optString("altSenderJid"))
        val senderJid = canonicalizeAndMergeAlias(rawSender, altSender).ifBlank { rawSender }
        val pushName = json.optString("pushName")
        val isFromMe = json.optBoolean("isFromMe", false)
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        val resolvedSenderName = if (isFromMe) {
            "You"
        } else {
            resolveSenderNameLocally(senderJid, altSender, pushName, canonicalChat)
                .ifBlank { pushName.takeIf { DeviceContactFallbackResolver.isUsableDisplayName(it, senderJid, altSender) }.orEmpty() }
        }

        val unavailableType = json.optString("unavailableType")
        val stubBody = if (unavailableType == "bot") {
            appString(R.string.wa_realtime_couldn_t_open_this_meta_ai)
        } else {
            appString(R.string.chat_waiting_for_this_message_this_may)
        }
        val msg = MessageEntity(
            id = id,
            chatJid = canonicalChat,
            senderJid = senderJid,
            senderName = resolvedSenderName,
            isFromMe = isFromMe,
            timestamp = ts,
            body = stubBody,
            msgType = "UNDECRYPTABLE",
            deliveryStatus = "DELIVERED"
        )
        dao.upsertIncomingMessageAndRefreshChat(
            message = msg,
            chatNameHint = if (!canonicalChat.endsWith("@g.us") && !isFromMe) resolvedSenderName else "",
            isGroup = canonicalChat.endsWith("@g.us"),
            incrementUnread = false
        )
    }

    private suspend fun handleUndecryptableResolved(json: JSONObject) {
        val id = json.optString("id")
        if (id.isNotBlank()) {
            dao.deleteUndecryptableStubAndRefreshChat(id)
        }
    }

    private fun handleMediaDownloadStatus(json: JSONObject) {
        val messageId = json.optString("messageId")
        val status = json.optString("status")
        val reason = json.optString("reason")
        if (messageId.isBlank()) return
        when (status) {
            "DOWNLOADING" -> {
                downloadingStartedAtMs.putIfAbsent(messageId, System.currentTimeMillis())
                _downloadingMediaIds.value = _downloadingMediaIds.value + messageId
                _failedMediaIds.value = _failedMediaIds.value - messageId
            }
            "FAILED" -> {
                downloadingStartedAtMs.remove(messageId)
                _downloadingMediaIds.value = _downloadingMediaIds.value - messageId
                _failedMediaIds.value = _failedMediaIds.value + (messageId to reason.ifBlank { "Tap to retry" })
                // So an exported log says why a photo or sticker wouldn't load.
                val mediaType = json.optString("mediaType").ifBlank { "media" }
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "WARN", TAG, "Media download failed ($mediaType) $messageId: ${reason.ifBlank { "no reason" }}"
                )
            }
        }
    }

    private suspend fun handleMediaDownloaded(json: JSONObject) {
        val messageId = json.optString("messageId")
        val localPath = json.optString("localPath")
        val sha256 = json.optString("sha256")
        val fileSize = json.optLong("fileSize", 0L)
        val waveformCsv = json.optString("waveformCsv")
        val isStatus = json.optBoolean("isStatus", false)
        val isHistorical = json.optBoolean("isHistorical", false)
        val isFromMe = json.optBoolean("isFromMe", false)
        val mediaType = json.optString("mediaType")
        val mimeType = json.optString("mimeType")

        if (messageId.isNotBlank()) {
            downloadingStartedAtMs.remove(messageId)
            _downloadingMediaIds.value = _downloadingMediaIds.value - messageId
            _failedMediaIds.value = _failedMediaIds.value - messageId
        }

        // A sticker's sound (#403). It is not a message of its own, so it never touches the
        // message table, gallery export or transcription.
        if (isStickerSoundId(messageId)) {
            if (localPath.isNotBlank() && File(localPath).let { it.exists() && it.length() > 0L }) {
                rememberStickerSoundPath(messageId.removeSuffix(STICKER_SOUND_SUFFIX), localPath)
            }
            return
        }

        if (isStatus) {
            dao.updateStatusMedia(messageId, localPath)
            return
        }
        dao.updateMessageMedia(messageId, localPath, sha256, fileSize, waveformCsv)
        val msg = dao.getMessage(messageId)
        if (msg == null && messageId.isNotBlank()) {
            if (pendingDownloadedMedia.size > 256) {
                pendingDownloadedMedia.clear()
            }
            pendingDownloadedMedia[messageId] = PendingDownloadedMedia(
                localPath = localPath,
                sha256 = sha256,
                fileSize = fileSize,
                waveformCsv = waveformCsv,
                isStatus = false,
                isHistorical = isHistorical,
                isFromMe = isFromMe,
                mediaType = mediaType,
                mimeType = mimeType
            )
            return
        }
        if (msg != null && (msg.msgType == "PTT" || msg.msgType == "AUDIO")) {
            EagerMediaVault.transcribeAndExtractWaveformAsync(
                context = applicationContext,
                dao = dao,
                messageId = messageId,
                localPath = localPath,
                durationSec = msg.durationSec,
                existingWaveformCsv = waveformCsv.ifBlank { msg.waveformCsv }
            )
        } else if (msg != null && msg.msgType != "INTERACTIVE") {
            // A business message's top picture (ads, receipts) stays out of the gallery.
            exportIncomingMediaToGalleryIfEligible(
                context = applicationContext,
                msg = msg,
                localPath = localPath,
                mediaType = mediaType,
                mimeType = mimeType,
                isHistorical = isHistorical,
                isFromMe = isFromMe
            )
            if (msg.isViewOnce && markOpenedAfterDownloadIds.remove(messageId)) {
                markViewOnceOpened(applicationContext, msg)
            }
        }
    }

    private suspend fun handleReceipt(json: JSONObject) {
        val rawChat = json.optString("chatJid")
        val altChatJid = json.optString("altChatJid")
        val chatJid = canonicalizeAndMergeAlias(rawChat, altChatJid).ifBlank { rawChat }
        val rawSenderJid = stripJidDevice(json.optString("senderJid"))
        val altSenderJid = stripJidDevice(json.optString("altSenderJid"))
        val senderJid = if (rawSenderJid.isNotBlank()) {
            canonicalizeAndMergeAlias(rawSenderJid, altSenderJid).ifBlank { rawSenderJid }
        } else {
            ""
        }
        val receiptType = json.optString("receiptType", "DELIVERED")
        val rawReceiptTs = json.optLong("timestamp", 0L)
        val timestamp = when {
            rawReceiptTs <= 0L -> System.currentTimeMillis()
            rawReceiptTs < 10_000_000_000L -> rawReceiptTs * 1000L
            else -> rawReceiptTs
        }
        val isPrimaryActive = json.optBoolean("isPrimaryActive", false)
        if (isPrimaryActive) {
            StealthMatrixManager.recordPrimaryHeartbeat(timestamp)
        }
        val ids = json.optJSONArray("messageIds")
        var maxMatchedTs = 0L
        var hasUnknownReceiptId = false
        val isStatusReadReceipt = chatJid == "status@broadcast" &&
            (receiptType == "READ_SELF" || receiptType == "PLAYED_SELF" || receiptType == "READ")
        // Viewers of the user's own status arrive as READ/PLAYED receipts from the viewer.
        // Only our own statuses that exist locally count; anything else is ignored.
        val ownStatusIds = HashSet<String>()
        if (chatJid == "status@broadcast" && (receiptType == "READ" || receiptType == "PLAYED") &&
            senderJid.isNotBlank() && ids != null
        ) {
            val own = _bridgeStatus.value
            for (i in 0 until ids.length()) {
                val sid = ids.optString(i)
                val st = if (sid.isBlank()) null else dao.getStatusById(sid)
                if (st != null && (isOwnStatusSender(st.senderJid, own.ownJid) ||
                        (own.ownLid.isNotBlank() && isOwnStatusSender(st.senderJid, own.ownLid)))
                ) {
                    ownStatusIds.add(sid)
                }
            }
        }
        val isStatusViewerReceipt = ownStatusIds.isNotEmpty()
        val resolvedReceiptName = if ((chatJid.endsWith("@g.us") || isStatusViewerReceipt) && senderJid.isNotBlank()) {
            resolveSenderNameLocally(senderJid, altSenderJid, "", chatJid)
        } else {
            ""
        }
        if (ids != null) {
            for (i in 0 until ids.length()) {
                val id = ids.optString(i)
                if (id.isBlank()) continue
                if (isStatusReadReceipt) {
                    dao.markStatusViewed(id)
                }
                val msgRow = dao.getMessage(id)
                // In a group, one member's receipt must not mark your whole message
                // delivered/read; that is decided below once every member has answered.
                val isOwnGroupMessageReceipt = msgRow?.isFromMe == true &&
                    chatJid.endsWith("@g.us") &&
                    senderJid.isNotBlank() &&
                    (receiptType == "DELIVERED" || receiptType == "READ" || receiptType == "PLAYED")
                if (!isOwnGroupMessageReceipt) {
                    dao.updateDeliveryStatus(id, receiptType, timestamp)
                }
                // A voice note you played on your phone: mark it played here too, so the
                // chat list shows the blue mic like WhatsApp does.
                if (receiptType == "PLAYED_SELF" && msgRow != null && !msgRow.isFromMe) {
                    dao.updateDeliveryStatus(id, "PLAYED", timestamp)
                }
                if (msgRow == null) {
                    hasUnknownReceiptId = true
                }
                if (msgRow?.isViewOnce == true && (receiptType == "PLAYED" || receiptType == "PLAYED_SELF")) {
                    dao.markViewOnceOpened(id)
                }
                if (msgRow != null && msgRow.timestamp > maxMatchedTs) {
                    maxMatchedTs = msgRow.timestamp
                }
                if (senderJid.isNotBlank() && (chatJid.endsWith("@g.us") || id in ownStatusIds)) {
                    dao.upsertGroupReceiptMonotonic(
                        GroupReceiptEntity(
                            messageId = id,
                            participantJid = senderJid,
                            participantName = resolvedReceiptName,
                            status = receiptType,
                            timestamp = timestamp
                        )
                    )
                }
                if (isOwnGroupMessageReceipt) {
                    dao.updateDeliveryStatus(id, resolveOwnGroupMessageStatus(chatJid, id, receiptType), timestamp)
                }
            }
        }
        if (receiptType == "DELIVERED" &&
            hasUnknownReceiptId &&
            !isStatusReadReceipt &&
            chatJid.isNotBlank() &&
            !chatJid.endsWith("@g.us") &&
            !chatJid.endsWith("@newsletter")
        ) {
            val curCall = CallStateManager.uiState.value
            if (curCall.direction == com.wa.beastclient.core.calling.CallDirection.OUTGOING &&
                curCall.phase == com.wa.beastclient.core.calling.CallPhase.DIALING &&
                !curCall.peerAccepted
            ) {
                val peerCandidates = buildSet {
                    add(chatJid)
                    if (altChatJid.isNotBlank()) add(altChatJid)
                    if (senderJid.isNotBlank()) add(senderJid)
                    if (altSenderJid.isNotBlank()) add(altSenderJid)
                    addAll(findKnownAliasesFor(applicationContext, chatJid))
                }
                CallStateManager.onOutgoingOfferDeliveryReceipt(peerCandidates)
            }
        }
        if ((receiptType == "READ_SELF" || receiptType == "PLAYED_SELF") &&
            chatJid.isNotBlank() &&
            chatJid != "status@broadcast" &&
            !chatJid.endsWith("@newsletter")
        ) {
            val readCutoffTs = maxOf(maxMatchedTs, timestamp)
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val targets = listOfNotNull(
                chatJid,
                altChatJid.takeIf { it.isNotBlank() },
                rawChat.takeIf { it.isNotBlank() }
            ).distinct()
            targets.forEach { target ->
                // Your phone may have read only part of the chat: newer unread ones stay counted.
                dao.markChatReadUpTo(target, readCutoffTs, timestamp)
                UnreadMentionManager.markMentionsSeenUpTo(target, readCutoffTs)
                runCatching { mgr?.cancel(notificationIdForChat(target)) }; refreshMessageGroupSummary(mgr)
            }
        }
        // On 1:1 DMs, a READ/DELIVERED receipt advances prior outgoing ticks up to that message timestamp
        if (maxMatchedTs > 0L && chatJid.isNotBlank() && !chatJid.endsWith("@g.us") && !chatJid.endsWith("@newsletter")) {
            val cascadeStatus = if (receiptType == "PLAYED") "READ" else receiptType
            val cascadeRank = WaDao.deliveryRank(cascadeStatus)
            if (cascadeRank >= 2) {
                dao.markDmOutgoingStatusUpTo(chatJid, maxMatchedTs, cascadeStatus, cascadeRank, timestamp)
                dao.markDmChatLastStatusIfHigher(chatJid, maxMatchedTs, cascadeStatus, cascadeRank)
                if (altChatJid.isNotBlank() && altChatJid != chatJid) {
                    dao.markDmOutgoingStatusUpTo(altChatJid, maxMatchedTs, cascadeStatus, cascadeRank, timestamp)
                    dao.markDmChatLastStatusIfHigher(altChatJid, maxMatchedTs, cascadeStatus, cascadeRank)
                }
            }
        }
    }

    /** Group jid → (when read, members saved on this device). */
    private val cachedGroupMembers = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    /**
     * Status for your own group message, like the official app: delivered once every other member
     * got it, read once every other member read it. Members come from the library's local store
     * only (no server request). If they are not saved on this device, fall back to [receiptType].
     */
    private suspend fun resolveOwnGroupMessageStatus(groupJid: String, messageId: String, receiptType: String): String {
        val now = System.currentTimeMillis()
        val members = cachedGroupMembers[groupJid]
            ?.takeIf { now - it.first < GROUP_MEMBERS_CACHE_MS }
            ?.second
            ?: runCatching {
                val arr = JSONArray(Whatsbridge.getCachedGroupParticipantsJson(groupJid))
                buildList {
                    for (i in 0 until arr.length()) {
                        val jid = stripJidDevice(arr.optString(i).trim())
                        if (jid.isNotBlank()) add(jid)
                    }
                }
            }.getOrDefault(emptyList()).also {
                // Not saved yet: don't cache, so the list is picked up right after you send here.
                if (it.isNotEmpty()) cachedGroupMembers[groupJid] = now to it
            }
        val status = _bridgeStatus.value
        val ownJids = setOf(stripJidDevice(status.ownJid), stripJidDevice(status.ownLid))
            .filter { it.isNotBlank() }
            .toSet()
        val receipts = dao.getGroupReceipts(messageId).associate { it.participantJid to it.status }
        return aggregateGroupReceiptStatus(members, ownJids, receipts) ?: receiptType
    }

    private suspend fun handlePresence(json: JSONObject) {
        val rawJid = stripJidDevice(json.optString("jid"))
        val altJid = stripJidDevice(json.optString("altJid"))
        val jid = canonicalizeAndMergeAlias(rawJid, altJid).ifBlank { rawJid }
        val isOnline = json.optBoolean("isOnline", false)
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        if (jid.isBlank()) return
        // Online and last seen live in memory (Part A3.6); last seen is saved in batches. #200: an
        // "offline" update without a time, for someone we saw online, means "last seen just now".
        val reportedLastSeen = json.optLong("lastSeen", 0L)
        if (ChatLiveState.setPresence(jid, isOnline, reportedLastSeen, ts)) scheduleLastSeenSave()
        val resolvedName = resolveSenderNameLocally(jid, altJid, "", jid)
        val name = resolvedName.ifBlank {
            if (jid.endsWith("@s.whatsapp.net")) {
                DeviceContactFallbackResolver.formatIntlPhoneCompact(jid.substringBefore("@"))
                    .ifBlank { jid.substringBefore("@") }
            } else {
                ""
            }
        }
        dao.insertPresenceLog(
            PresenceLogEntity(
                jid = jid,
                contactName = name,
                state = if (isOnline) "ONLINE" else "OFFLINE",
                timestamp = ts
            )
        )
    }

    private suspend fun handleChatPresence(json: JSONObject) {
        val rawChat = stripJidDevice(json.optString("chatJid"))
        val altChat = stripJidDevice(json.optString("altChatJid"))
        val chatJid = canonicalizeAndMergeAlias(rawChat, altChat).ifBlank { rawChat }
        val rawSender = stripJidDevice(json.optString("senderJid"))
        val altSender = stripJidDevice(json.optString("altSenderJid"))
        if (rawSender.isNotBlank() && altSender.isNotBlank()) {
            canonicalizeAndMergeAlias(rawSender, altSender)
        }
        val state = json.optString("state")
        val media = json.optString("media")
        val text = when {
            state == "composing" && media == "audio" -> TYPING_STATE_RECORDING
            state == "composing" -> TYPING_STATE_TYPING
            else -> ""
        }
        typingExpiryJobs.remove(chatJid)?.cancel()
        // Groups: remember who is typing, so the typing bubble can show their name.
        val isGroupChat = chatJid.endsWith("@g.us")
        val senderName = if (isGroupChat && text.isNotBlank() && rawSender.isNotBlank()) {
            val sender = canonicalizeAndMergeAlias(rawSender, altSender).ifBlank { rawSender }
            val name = resolveSenderNameLocally(sender, altSender, "", chatJid).trim()
            name.takeIf { DeviceContactFallbackResolver.isUsableDisplayName(it, sender, altSender) }.orEmpty()
        } else {
            ""
        }
        // In memory, not the chats table (Part A3.6): only this chat's row and header redraw.
        ChatLiveState.setTyping(chatJid, text, senderName)
        if (text.isNotBlank()) {
            // Shown until they stop ("paused"), their message arrives, or this safety timeout
            // passes without a fresh "typing" (they closed the app mid-sentence).
            typingExpiryJobs[chatJid] = serviceScope.launch {
                delay(TYPING_SAFETY_TIMEOUT_MS)
                ChatLiveState.setTyping(chatJid, "")
                typingExpiryJobs.remove(chatJid)
            }
        }
    }

    /** Their message arrived, so they're done typing it: drop the typing state right away. */
    private fun clearTypingOnIncomingMessage(chatJid: String) {
        if (typingExpiryJobs.remove(chatJid)?.also { it.cancel() } == null) return
        ChatLiveState.setTyping(chatJid, "")
    }

    /**
     * Saves queued last seen times soon, all in one transaction, so a burst of presence updates
     * reloads the chat list once instead of once per contact (Part A3.6).
     */
    private fun scheduleLastSeenSave() {
        if (lastSeenSaveJob?.isActive == true) return
        lastSeenSaveJob = serviceScope.launch {
            // Keeps going while times keep coming in, so one heard during a save isn't left behind.
            while (true) {
                delay(ChatLiveState.LAST_SEEN_SAVE_DELAY_MS)
                val batch = ChatLiveState.takePendingLastSeen()
                if (batch.isEmpty()) break
                runCatching { dao.saveLastSeenTimes(batch) }
                    .onFailure { ChatLiveState.requeueLastSeen(batch) }
            }
        }
    }

    private suspend fun handleContactsSyncBatch(json: JSONObject) {
        val arr = json.optJSONArray("contacts") ?: return
        val contactEntities = ArrayList<ContactEntity>(arr.length())
        val existingContacts = dao.getAllContactsOnce().associateBy { it.jid }
        val existingChats = dao.getAllChatsOnce().associateBy { it.jid }
        val now = System.currentTimeMillis()
        val preferPhonebook = DeviceContactFallbackResolver.isPreferPhonebookEnabled()
        var namesChanged = false
        val contactItems = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { contactItems.add(it) }
        }
        WaUiDatabase.getInstance(applicationContext)
            .withChunkedBulkTransactions(contactItems, BULK_DB_TX_BATCH_SIZE) { chunk ->
                for (item in chunk) {
                    val rawJid = item.optString("jid")
                    val altJid = item.optString("altJid")
                    val serverName = item.optString("name").trim()
                    val isCustom = item.optBoolean("isCustom", false)
                    val canonicalJid = if (altJid.isNotBlank()) canonicalizeAndMergeAlias(rawJid, altJid) else (chatAliasToCanonical[rawJid] ?: rawJid)
                    if (serverName.isBlank()) continue
                    val localPhonebookName = if (preferPhonebook && canonicalJid.isNotBlank()) {
                        DeviceContactFallbackResolver.lookupForParticipant(applicationContext, canonicalJid, altJid)
                    } else null
                    val effectiveName = localPhonebookName ?: serverName
                    val effectiveIsSaved = isCustom || !localPhonebookName.isNullOrBlank()
                    if (canonicalJid.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(effectiveName, canonicalJid, altJid)) {
                        DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, canonicalJid, serverName)
                        pushnameCache[canonicalJid] = effectiveName
                        val existingChat = existingChats[canonicalJid]
                        val existingContact = existingContacts[canonicalJid]
                        val overwrite = effectiveIsSaved || (existingChat != null && DeviceContactFallbackResolver.isServerNameMissing(existingChat.name, canonicalJid, altJid))
                        val nameChanged = existingContact?.name != effectiveName
                        if (existingChat != null && overwrite && existingChat.name != effectiveName) {
                            dao.updateChatName(canonicalJid, effectiveName, overwrite = true)
                            namesChanged = true
                        }
                        if (nameChanged) {
                            propagateStatusAndSenderName(canonicalJid, effectiveName, overwriteStatus = effectiveIsSaved)
                            namesChanged = true
                        }
                        if (existingContact == null ||
                            existingContact.name != effectiveName ||
                            (effectiveIsSaved && !existingContact.isSaved)
                        ) {
                            contactEntities.add(
                                ContactEntity(
                                    jid = canonicalJid,
                                    name = effectiveName,
                                    isSaved = effectiveIsSaved || (existingContact?.isSaved == true),
                                    updatedAt = now
                                )
                            )
                        }
                    }
                    if (altJid.isNotBlank() && DeviceContactFallbackResolver.isUsableDisplayName(effectiveName, altJid, canonicalJid)) {
                        DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, altJid, serverName)
                        pushnameCache[altJid] = effectiveName
                        val existingAltChat = existingChats[altJid]
                        val existingAltContact = existingContacts[altJid]
                        if (existingAltChat != null && existingAltChat.name != effectiveName &&
                            (effectiveIsSaved || DeviceContactFallbackResolver.isServerNameMissing(existingAltChat.name, altJid, canonicalJid))
                        ) {
                            dao.updateChatName(altJid, effectiveName, overwrite = effectiveIsSaved)
                            namesChanged = true
                        }
                        if (existingAltContact?.name != effectiveName) {
                            propagateStatusAndSenderName(altJid, effectiveName, overwriteStatus = effectiveIsSaved)
                            namesChanged = true
                        }
                    }
                }
            }
        if (contactEntities.isNotEmpty()) {
            dao.upsertContacts(contactEntities)
        }
        if (contactEntities.isNotEmpty() || namesChanged) {
            runCatching { healGroupLastSenderNames() }
        }
    }

    private suspend fun handleGroupsSyncBatch(json: JSONObject) {
        val arr = json.optJSONArray("groups") ?: return
        val entities = ArrayList<ChatEntity>(arr.length())
        // A community's announcement group is always admin-only, so those are known up front.
        val announcementGroups = HashMap<String, Boolean>()
        for (i in 0 until arr.length()) {
            val g = arr.optJSONObject(i) ?: continue
            val jid = g.optString("jid")
            if (jid.isBlank()) continue
            val name = g.optString("name").ifBlank { jid.substringBefore("@") }
            val topic = g.optString("topic")
            val isCommunityParent = g.optBoolean("isCommunityParent", false)
            val parentGroupJid = g.optString("parentGroupJid")
            val isDefaultSubgroup = g.optBoolean("isDefaultSubgroup", false)
            // No admin-only flag here: WhatsApp's group list doesn't say which groups are
            // admin-only. Older bridges sent "false" for every group, which wiped the saved
            // admin-only groups on each sync, so opening one showed the message box for a
            // moment before the real answer came in. The saved state comes from opening the
            // group and from live "only admins can send" changes instead.
            if (isDefaultSubgroup) announcementGroups[jid] = true
            if (name.isNotBlank() && name != jid.substringBefore("@")) {
                pushnameCache[jid] = name
            }
            entities.add(
                ChatEntity(
                    jid = jid,
                    name = name,
                    aboutText = topic,
                    isGroup = true,
                    isCommunityParent = isCommunityParent,
                    parentGroupJid = parentGroupJid,
                    isDefaultSubgroup = isDefaultSubgroup
                )
            )
        }
        if (announcementGroups.isNotEmpty()) {
            updateGroupAnnounceLocks(applicationContext, announcementGroups)
        }
        if (entities.isNotEmpty()) {
            dao.upsertSyncedGroups(entities)
            scheduleMissingAvatarSync(includeStatuses = false)
        }
    }

    private suspend fun handleNewslettersSyncBatch(json: JSONObject) {
        val arr = json.optJSONArray("channels") ?: return
        val entities = ArrayList<ChatEntity>(arr.length())
        val postable = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val jid = c.optString("jid")
            if (jid.isBlank()) continue
            val name = c.optString("name").ifBlank { jid.substringBefore("@") }
            val desc = c.optString("description")
            val isMuted = c.optBoolean("isMuted", false)
            if (c.optBoolean("canPost", false)) postable.add(jid)
            val avatarPath = c.optString("avatarPath").ifBlank { null }
            if (name.isNotBlank() && name != jid.substringBefore("@")) {
                pushnameCache[jid] = name
            }
            entities.add(
                ChatEntity(
                    jid = jid,
                    name = name,
                    aboutText = desc,
                    avatarPath = avatarPath,
                    isGroup = false,
                    isMuted = isMuted,
                    lastMessagePreview = desc
                )
            )
        }
        if (entities.isNotEmpty()) {
            dao.upsertSyncedNewsletters(entities)
        }
        // The batch is the full list of channels you follow, so it replaces what was known.
        rememberChannelsYouPostIn(applicationContext, postable)
    }

    /** Writes a pin record to the chat row (and its alias), if the chat exists yet. */
    private suspend fun applyPinRecordIfChatExists(jid: String, rec: PinRecord, extraJid: String = ""): Boolean {
        val targets = listOf(jid, extraJid, chatAliasToCanonical[jid].orEmpty())
            .filter { it.isNotBlank() }
            .distinct()
        var applied = false
        for (target in targets) {
            if (dao.getChat(target) != null) {
                dao.updatePinned(target, rec.pinned, ChatPinRules.pinOrderFor(rec))
                applied = true
            }
        }
        return applied
    }

    /** Applies phone pin changes that arrived before their chat existed. Cheap when nothing waits. */
    private suspend fun applyPendingPinsIfAny() {
        val pending = ChatPinSync.pendingApply(applicationContext)
        if (pending.isEmpty()) return
        val now = System.currentTimeMillis()
        for ((jid, rec) in pending) {
            if (applyPinRecordIfChatExists(jid, rec) || ChatPinRules.applyExpired(rec, now)) {
                ChatPinSync.markApplied(applicationContext, jid)
            }
        }
    }

    /**
     * History sync is an old snapshot. It may only add pins; a newer pin choice we already
     * know (from the phone or from Wupp) always wins over it.
     */
    private suspend fun reconcileHistoryPins(chats: List<ChatEntity>) {
        for (ch in chats) {
            val rec = ChatPinSync.get(applicationContext, ch.jid) ?: continue
            val keep = ChatPinRules.overrideHistory(rec, if (ch.isPinned) ch.pinOrder else 0L) ?: continue
            if (applyPinRecordIfChatExists(ch.jid, keep)) {
                ChatPinSync.markApplied(applicationContext, ch.jid)
            }
        }
    }

    private suspend fun handleChatMetaUpdate(json: JSONObject) {
        val kind = json.optString("kind")
        val rawJid = json.optString("jid")
        val altJid = json.optString("altJid")
        if (rawJid.isBlank()) return
        val jid = if (altJid.isNotBlank()) canonicalizeAndMergeAlias(rawJid, altJid) else (chatAliasToCanonical[rawJid] ?: rawJid)
        val preferPhonebook = DeviceContactFallbackResolver.isPreferPhonebookEnabled()
        when (kind) {
            "CONTACT" -> {
                val serverName = json.optString("name").trim()
                val ts = json.optLong("timestamp", System.currentTimeMillis())
                val localPhonebookName = if (preferPhonebook) {
                    DeviceContactFallbackResolver.lookupForParticipant(applicationContext, jid, altJid)
                } else null
                val effectiveName = localPhonebookName ?: serverName
                if (DeviceContactFallbackResolver.isUsableDisplayName(effectiveName, jid, altJid)) {
                    DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, jid, serverName)
                    pushnameCache[jid] = effectiveName
                    dao.updateChatName(jid, effectiveName, overwrite = true)
                    propagateStatusAndSenderName(jid, effectiveName, overwriteStatus = true)
                    dao.upsertContacts(
                        listOf(ContactEntity(jid = jid, name = effectiveName, isSaved = true, updatedAt = ts))
                    )
                    if (altJid.isNotBlank()) {
                        DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, altJid, serverName)
                        pushnameCache[altJid] = effectiveName
                        dao.updateChatName(altJid, effectiveName, overwrite = true)
                        propagateStatusAndSenderName(altJid, effectiveName, overwriteStatus = true)
                    }
                    // The same person's chat can be stored under their other id (LID vs phone
                    // number) when the sync named only one of them. Give that chat the saved name too.
                    for (alias in getAliasesForJid(jid)) {
                        if (alias != altJid) dao.updateChatName(alias, effectiveName, overwrite = true)
                    }
                }
            }
            "PUSHNAME" -> {
                val serverName = json.optString("name").trim()
                val ts = json.optLong("timestamp", System.currentTimeMillis())
                val localPhonebookName = if (preferPhonebook) {
                    DeviceContactFallbackResolver.lookupForParticipant(applicationContext, jid, altJid)
                } else null
                val effectiveName = localPhonebookName ?: serverName
                if (DeviceContactFallbackResolver.isUsableDisplayName(effectiveName, jid, altJid)) {
                    DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, jid, serverName)
                    pushnameCache[jid] = effectiveName
                    val existingChat = dao.getChat(jid)
                    val overwrite = !localPhonebookName.isNullOrBlank() ||
                        (existingChat != null && DeviceContactFallbackResolver.isServerNameMissing(existingChat.name, jid, altJid))
                    dao.updateChatName(jid, effectiveName, overwrite = overwrite)
                    propagateStatusAndSenderName(jid, effectiveName, overwriteStatus = !localPhonebookName.isNullOrBlank())
                    dao.upsertContacts(
                        listOf(ContactEntity(jid = jid, name = effectiveName, isSaved = !localPhonebookName.isNullOrBlank(), updatedAt = ts))
                    )
                    if (altJid.isNotBlank()) {
                        DeviceContactFallbackResolver.recordServerNameBackup(applicationContext, altJid, serverName)
                        pushnameCache[altJid] = effectiveName
                        dao.updateChatName(altJid, effectiveName, overwrite = overwrite)
                        propagateStatusAndSenderName(altJid, effectiveName, overwriteStatus = !localPhonebookName.isNullOrBlank())
                    }
                }
            }
            "MUTE" -> {
                val muted = json.optBoolean("muted")
                val muteEnd = json.optLong("muteEnd")
                // The phone's choice wins over a mute kept from a deleted chat (#569); a mute
                // for a chat that has no row yet waits until the chat shows up.
                if (muted && dao.getChat(jid) == null) {
                    KeptChatMutes.remember(applicationContext, jid, muteEnd)
                } else {
                    KeptChatMutes.forget(applicationContext, jid)
                }
                dao.updateMuted(jid, muted, muteEnd)
                if (altJid.isNotBlank() && altJid != jid) {
                    dao.updateMuted(altJid, muted, muteEnd)
                }
            }
            "PIN" -> {
                val pinned = json.optBoolean("pinned")
                val ts = json.optLong("timestamp").takeIf { it > 0L } ?: System.currentTimeMillis()
                if (ChatPinRules.phoneRejectedWuppPin(ChatPinSync.get(applicationContext, jid), pinned, ts)) {
                    // The phone already had 3 pins. Keep it pinned here as a Wupp-only pin.
                    Log.i(TAG, "PIN: phone refused a Wupp pin for $jid, keeping it as a Wupp-only pin")
                    StealthMatrixManager.updateConfig { c ->
                        if (jid in c.localPinnedChats) c
                        else c.copy(localPinnedChats = c.localPinnedChats + (jid to System.currentTimeMillis()))
                    }
                }
                if (ChatPinSync.recordRemote(applicationContext, jid, pinned, ts)) {
                    val rec = PinRecord(pinned = pinned, at = ts)
                    // The chat may not exist yet (pins often arrive before history sync).
                    // Then the record waits and is applied when the chat shows up.
                    if (applyPinRecordIfChatExists(jid, rec, extraJid = altJid)) {
                        ChatPinSync.markApplied(applicationContext, jid)
                    }
                } else {
                    Log.i(TAG, "PIN: keeping a newer Wupp pin change for $jid that is still waiting to be sent")
                }
            }
            "ARCHIVE" -> {
                val archived = json.optBoolean("archived")
                dao.updateArchivedFromSync(jid, archived)
                if (altJid.isNotBlank() && altJid != jid) {
                    dao.updateArchivedFromSync(altJid, archived)
                }
            }
            "GROUP_ANNOUNCE" -> setGroupAnnounceLocked(applicationContext, jid, json.optBoolean("locked", false))
            "OWN_PUSH_NAME" -> {
                val name = json.optString("name").trim()
                if (name.isNotEmpty()) {
                    AccountDataCache.patchField(applicationContext, AccountCacheEntity.OWN_PROFILE, "pushName", name)
                }
            }
            "GROUP_MEMBERS_CHANGED" -> {
                // Room keeps the member list (Part A3.11). Mark it stale; if the user is looking
                // at this group right now, fetch it again so the change shows like it does in
                // WhatsApp. Otherwise it is fetched the next time the group is opened.
                dao.markGroupMembersStale(jid)
                if (activeChatJid.value == jid) {
                    serviceScope.launch { GroupMemberSync.refreshIfNeeded(applicationContext, jid) }
                }
            }
            "EPHEMERAL" -> {
                val ephSec = json.optInt("ephemeralSec", 0)
                dao.updateChatEphemeralDuration(jid, ephSec)
                if (altJid.isNotBlank() && altJid != jid) {
                    dao.updateChatEphemeralDuration(altJid, ephSec)
                }
            }
            "MARK_READ" -> {
                val readTs = json.optLong("timestamp", System.currentTimeMillis()).takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                StealthMatrixManager.recordPrimaryHeartbeat(readTs)
                val canonicalTarget = canonicalizeAndMergeAlias(jid, altJid)
                val targets = listOfNotNull(
                    canonicalTarget.takeIf { it.isNotBlank() },
                    jid.takeIf { it.isNotBlank() },
                    altJid.takeIf { it.isNotBlank() }
                ).distinct()
                if (json.optBoolean("read")) {
                    val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    targets.forEach { t ->
                        val latestMsgTs = dao.getLatestMessageForChat(t)?.timestamp ?: 0L
                        val readCutoffTs = maxOf(latestMsgTs, readTs)
                        dao.markChatReadUpTo(t, readCutoffTs, readTs)
                        UnreadMentionManager.clearChatMentions(t)
                        runCatching { mgr?.cancel(notificationIdForChat(t)) }; refreshMessageGroupSummary(mgr)
                    }
                } else {
                    targets.forEach { t -> dao.markChatUnreadLocally(t) }
                }
            }
            "DELETE_CHAT", "CLEAR_CHAT" -> {
                val lastMsgTsMs = json.optLong("lastMessageTimestampMs", 0L)
                val targets = listOfNotNull(
                    jid.takeIf { it.isNotBlank() },
                    altJid.takeIf { it.isNotBlank() && it != jid }
                )
                val latestTs = targets.mapNotNull { dao.getLatestMessageForChat(it)?.timestamp }.maxOrNull() ?: 0L
                val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                targets.forEach { t ->
                    if (lastMsgTsMs > 0L) {
                        UnreadMentionManager.markMentionsSeenUpTo(t, lastMsgTsMs)
                    } else {
                        UnreadMentionManager.clearChatMentions(t)
                    }
                    runCatching { mgr?.cancel(notificationIdForChat(t)) }; refreshMessageGroupSummary(mgr)
                }

                if (kind == "DELETE_CHAT" && !(lastMsgTsMs > 0L && latestTs > lastMsgTsMs + 1000L)) {
                    targets.forEach { t ->
                        dao.deleteMessagesForChat(t)
                        dao.deleteChatRow(t)
                    }
                } else {
                    targets.forEach { t ->
                        if (lastMsgTsMs > 0L) {
                            dao.deleteMessagesForChatUpTo(t, lastMsgTsMs)
                        } else {
                            dao.deleteMessagesForChat(t)
                        }
                        val remainingLatest = dao.getLatestMessageForChat(t)
                        if (remainingLatest != null) {
                            dao.updateChatPreviewAfterClear(
                                chatJid = t,
                                preview = remainingLatest.body.ifBlank { remainingLatest.msgType },
                                type = remainingLatest.msgType,
                                timestamp = remainingLatest.timestamp,
                                unreadCount = 0
                            )
                        } else {
                            dao.updateChatPreviewAfterClear(
                                chatJid = t,
                                preview = "",
                                type = "UNKNOWN",
                                timestamp = if (kind == "CLEAR_CHAT") latestTs else 0L,
                                unreadCount = 0
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun handleProfileUpdate(json: JSONObject) {
        val rawJid = json.optString("jid")
        val altJid = json.optString("altJid")
        if (rawJid.isBlank()) return
        val jid = if (altJid.isNotBlank()) canonicalizeAndMergeAlias(rawJid, altJid) else (chatAliasToCanonical[rawJid] ?: rawJid)
        val avatarPath = json.optString("avatarPath")
        val aboutText = json.optString("aboutText")
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        val name = dao.getChat(jid)?.name?.takeIf { it.isNotBlank() }
            ?: dao.getContact(jid)?.name?.takeIf { it.isNotBlank() }
            ?: pushnameCache[jid]
            ?: jid.substringBefore("@")
        val excluded = StealthMatrixManager.config.value.avatarVaultExcludedJids.any { ex ->
            val stripped = stripJidDevice(ex)
            val resolved = persistedLidToPn[stripped] ?: chatAliasToCanonical[stripped] ?: stripped
            resolved == jid || stripped == rawJid || stripped == jid
        }
        val prevAvatarPath = dao.getChat(jid)?.avatarPath ?: dao.getContact(jid)?.avatarPath
        if (!excluded && !prevAvatarPath.isNullOrBlank() && prevAvatarPath != avatarPath) {
            val prevFile = File(prevAvatarPath)
            if (!EagerMediaVault.isLowResAvatarFile(prevFile)) {
                EagerMediaVault.archiveAvatarToVault(
                    context = applicationContext,
                    sourcePath = prevAvatarPath,
                    jid = jid,
                    displayName = name,
                    timestampMs = prevFile.lastModified().takeIf { it > 0L } ?: (ts - 1_000L).coerceAtLeast(1L),
                    allowLowRes = false
                )
            }
        }
        if (avatarPath.isNotBlank()) {
            if (!excluded) {
                EagerMediaVault.archiveAvatarToVault(
                    context = applicationContext,
                    sourcePath = avatarPath,
                    jid = jid,
                    displayName = name,
                    timestampMs = ts,
                    allowLowRes = false
                )
            }
            dao.updateChatAvatar(jid, avatarPath)
            dao.updateContactAvatar(jid, avatarPath)
            if (altJid.isNotBlank()) {
                dao.updateChatAvatar(altJid, avatarPath)
                dao.updateContactAvatar(altJid, avatarPath)
            }
        }
        if (aboutText.isNotBlank()) {
            dao.updateChatAbout(jid, aboutText)
            dao.updateContactAbout(jid, aboutText)
            if (altJid.isNotBlank()) dao.updateChatAbout(altJid, aboutText)
        }
        if (avatarPath.isNotBlank() || aboutText.isNotBlank()) {
            dao.insertProfileHistory(
                ProfileHistoryEntity(
                    jid = jid,
                    contactName = name,
                    avatarPath = avatarPath.ifBlank { null },
                    aboutText = aboutText,
                    capturedAt = ts
                )
            )
        }
    }

    private suspend fun handleGoCallIncoming(json: JSONObject) {
        val callId = json.optString("callId")
        val fromJid = stripJidDevice(json.optString("fromJid"))
        val rawCallerJid = stripJidDevice(json.optString("callerJid"))
        val rawAltJid = stripJidDevice(json.optString("callerAltJid"))
        val callerJid = canonicalizeAndMergeAlias(rawCallerJid, rawAltJid).ifBlank { rawCallerJid }
        val chatJid = stripJidDevice(json.optString("chatJid")).ifBlank { callerJid }
        val isVideo = json.optBoolean("isVideo", false)
        val isGroup = json.optBoolean("isGroup", false)
        val isNotice = json.optBoolean("isNotice", false)

        val peerChat = dao.getChat(chatJid) ?: dao.getChat(callerJid)
        val callerChat = dao.getChat(callerJid) ?: dao.getChat(rawAltJid)
        val isLockedPeer = peerChat?.isLocked == true || callerChat?.isLocked == true
        if (AppLockManager.shouldSuppressAlertsForChat(isLockedPeer)) {
            Log.d(TAG, "Suppressing incoming call alert/screen while chat $callerJid remains hidden")
            return
        }
        val callerName = listOfNotNull(
            callerChat?.name?.takeIf { it.isNotBlank() && !isNumericOrPhoneString(it) },
            resolveSenderNameLocally(callerJid, rawAltJid, "", chatJid).takeIf { it.isNotBlank() },
            pushnameCache[callerJid],
            pushnameCache[rawAltJid],
            callerChat?.name?.takeIf { it.isNotBlank() }
        ).firstOrNull().orEmpty()
        val resolvedName = listOfNotNull(
            peerChat?.name?.takeIf { it.isNotBlank() && !isNumericOrPhoneString(it) },
            callerName.takeIf { it.isNotBlank() },
            peerChat?.name?.takeIf { it.isNotBlank() }
        ).firstOrNull().orEmpty()
        val avatarPath = peerChat?.avatarPath ?: callerChat?.avatarPath
        val callerAliases = buildList {
            if (callerJid.isNotBlank()) add(callerJid)
            if (rawAltJid.isNotBlank()) add(rawAltJid)
            if (chatJid.isNotBlank() && !chatJid.endsWith("@g.us")) add(chatJid)
            if (callerJid.isNotBlank()) addAll(findKnownAliasesFor(applicationContext, callerJid))
        }.distinct()
        val isSavedContact = callerAliases.any { jid -> dao.getContact(jid)?.isSaved == true } ||
            DeviceContactFallbackResolver.hasSavedPhonebookContact(
                applicationContext,
                callerJid.ifBlank { chatJid },
                rawAltJid
            )

        CallStateManager.onGoIncomingCall(
            callId = callId,
            fromJid = fromJid,
            callerJid = callerJid,
            callerAltJid = rawAltJid,
            peerName = resolvedName,
            peerAvatarPath = avatarPath,
            isVideo = isVideo,
            isGroup = isGroup || chatJid.endsWith("@g.us"),
            isNotice = isNotice,
            isSavedContact = isSavedContact,
            chatJid = chatJid,
            callerName = callerName
        )
    }

    private suspend fun handleCallLogUpsert(json: JSONObject) {
        val rawChat = stripJidDevice(json.optString("chatJid"))
        if (rawChat.isBlank()) return
        val rawAlt = stripJidDevice(json.optString("altChatJid"))
        val canonicalChat = canonicalizeAndMergeAlias(rawChat, rawAlt).ifBlank { rawChat }
        val id = json.optString("id").ifBlank {
            "call_${canonicalChat.substringBefore("@")}_${json.optLong("timestamp", System.currentTimeMillis()) / 1000L}"
        }
        val ts = json.optLong("timestamp", System.currentTimeMillis())
        val body = json.optString("body").ifBlank { "Voice call|No answer" }
        val durationSec = json.optInt("durationSec", 0).coerceAtLeast(0)
        val isFromMe = json.optBoolean("isFromMe", false)
        val isGroup = json.optBoolean("isGroup", canonicalChat.endsWith("@g.us"))
        val rawSender = stripJidDevice(json.optString("senderJid")).ifBlank { canonicalChat }
        val altSender = stripJidDevice(json.optString("altSenderJid"))
        val senderJid = canonicalizeAndMergeAlias(rawSender, altSender).ifBlank { rawSender }
        val senderName = if (isFromMe) {
            "You"
        } else {
            resolveSenderNameLocally(senderJid, altSender, "", canonicalChat)
                .ifBlank { pushnameCache[senderJid].orEmpty() }
        }
        persistCallMessage(
            dao = dao,
            id = id,
            chatJid = canonicalChat,
            senderJid = senderJid,
            senderName = senderName,
            isFromMe = isFromMe,
            isGroup = isGroup,
            timestamp = ts,
            body = body,
            durationSec = durationSec
        )
    }

    private fun handleStickerAction(json: JSONObject) {
        val sha = json.optString("fileEncSha256").takeIf { it.isNotBlank() }
        val isFav = json.optBoolean("isFavorite", false)
        if (sha != null) {
            val store = StickerFavoritesStore.getInstance(applicationContext)
            if (isFav) {
                store.addFavorite(sha)
            } else {
                store.removeFavorite(sha)
            }
        }
    }

    private fun parseNormalizedMessage(json: JSONObject): MessageEntity {
        val chatJidForLabel = json.optString("chatJid")
        // Only messages that actually carry a label update it (#403). Plain text and most other
        // messages carry none, and must not wipe the label the member set.
        if (chatJidForLabel.endsWith("@g.us") &&
            !json.optBoolean("isFromMe", false) &&
            json.optBoolean("hasMemberLabel", false)
        ) {
            MemberLabelStore.record(
                applicationContext,
                chatJidForLabel,
                listOf(stripJidDevice(json.optString("senderJid")), stripJidDevice(json.optString("altSenderJid"))),
                json.optString("memberLabel"),
                labelTsMs = json.optLong("memberLabelTsMs", 0L)
            )
        }
        val body = json.optString("body")
        val ephSec = json.optInt("ephemeralDuration", 0)
        val isFromMe = json.optBoolean("isFromMe", false)
        val defaultStatus = if (isFromMe) "SENT" else "DELIVERED"
        val existingMediaPath = json.optString("mediaPath")
            .takeIf { it.isNotBlank() && File(it).let { f -> f.exists() && f.length() > 0L } }
        val isViewOnce = json.optBoolean("isViewOnce", false)
        val rawVoState = json.optString("viewOnceState", "NONE")
        val resolvedVoState = if (isViewOnce && existingMediaPath != null && rawVoState != "STRIPPED") {
            "AVAILABLE"
        } else {
            rawVoState
        }
        return MessageEntity(
            id = json.optString("id"),
            chatJid = json.optString("chatJid"),
            senderJid = json.optString("senderJid"),
            senderName = json.optString("senderName"),
            isFromMe = isFromMe,
            timestamp = json.optLong("timestamp", System.currentTimeMillis()),
            body = body,
            msgType = json.optString("msgType", "TEXT"),
            mimeType = json.optString("mimeType"),
            localMediaPath = existingMediaPath,
            durationSec = json.optInt("durationSec", 0),
            fileSize = json.optLong("fileSize", 0L),
            mediaWidth = json.optInt("mediaWidth", 0).coerceAtLeast(0),
            mediaHeight = json.optInt("mediaHeight", 0).coerceAtLeast(0),
            deliveryStatus = json.optString("deliveryStatus").ifBlank { defaultStatus },
            isViewOnce = isViewOnce,
            viewOnceState = resolvedVoState,
            isEphemeral = json.optBoolean("isEphemeral", false) || ephSec > 0,
            ephemeralDuration = ephSec,
            quotedId = json.optString("quotedId").ifBlank { null },
            quotedSender = json.optString("quotedSender").ifBlank { null },
            quotedBody = json.optString("quotedBody").ifBlank { null },
            quotedType = json.optString("quotedType").trim().uppercase(),
            mentionsCsv = json.optString("mentionsCsv"),
            reactionSummary = json.optString("reactionSummary"),
            // A business message's buttons, list and cards (msgType INTERACTIVE).
            interactiveJson = json.optJSONObject("interactive")?.toString().orEmpty(),
            isForwarded = json.optBoolean("isForwarded", false),
            forwardingScore = json.optInt("forwardingScore", 0).coerceAtLeast(0),
            albumParentId = json.optString("albumParentId").trim(),
            isBroadcast = json.optBoolean("isBroadcast", false)
        ).withLinkPreview(
            applicationContext,
            LinkPreviewStore.fromBridgeJson(json.optJSONObject("linkPreview"))
        )
    }

    data class ForwardProgress(val sent: Int, val total: Int)

    companion object {
        private const val TAG = "WaRealtimeService"
        const val CHANNEL_ID = "wa_realtime_channel"
        const val MESSAGES_CHANNEL_ID = "wa_messages_channel"
        private const val NOTIF_ID = 1042
        const val ACTION_RECONNECT = "com.wupp.app.action.RECONNECT"
        const val ACTION_DISCONNECT = "com.wupp.app.action.DISCONNECT"
        const val OFFLINE_OUTBOUND_ERROR = "Wupp is in Offline mode — tap Offline to go Live"
        /** At most one status post from Wupp this often (#496), so a double tap never posts twice. */
        const val STATUS_POST_COOLDOWN_MS = 15_000L
        const val MAX_FORWARD_RECIPIENTS = 50
        const val FORWARD_BATCH_SIZE = 5
        const val META_AI_BOT_JID = "13135550002@bot"

        private val _forwardProgress = MutableStateFlow<ForwardProgress?>(null)
        val forwardProgress: StateFlow<ForwardProgress?> = _forwardProgress.asStateFlow()

        private val _avatarVaultFetchProgress = MutableStateFlow<String?>(null)
        val avatarVaultFetchProgress: StateFlow<String?> = _avatarVaultFetchProgress.asStateFlow()

        @Volatile
        private var lastAppOpenAvatarVaultFetchMs: Long = 0L

        @Volatile
        private var pendingAppOpenAvatarVaultFetch: Boolean = false

        private var appOpenAvatarVaultJob: Job? = null

        internal fun isAvatarVaultTargetEligible(
            canonJid: String,
            selectedOnly: Boolean,
            selectedSet: Set<String>,
            excludedSet: Set<String>
        ): Boolean {
            if (canonJid.isBlank() ||
                canonJid == "status@broadcast" ||
                canonJid.endsWith("@broadcast") ||
                canonJid.endsWith("@newsletter")
            ) {
                return false
            }
            if (canonJid in excludedSet) return false
            if (!selectedOnly && canonJid.endsWith("@g.us")) return false
            if (selectedOnly && canonJid !in selectedSet) return false
            return true
        }

        fun triggerAppOpenAvatarVaultFetch(context: Context, force: Boolean = false) {
            if (!force && !StealthMatrixManager.config.value.avatarVaultAutoFetchEnabled) return
            val elapsed = SystemClock.elapsedRealtime()
            if (!force && lastAppOpenAvatarVaultFetchMs > 0L && (elapsed - lastAppOpenAvatarVaultFetchMs) < 15_000L) {
                return
            }
            lastAppOpenAvatarVaultFetchMs = elapsed
            val svc = instance
            if (svc == null) {
                pendingAppOpenAvatarVaultFetch = true
                return
            }
            svc.runAvatarVaultFetch(force = force)
        }

        internal fun chunkForwardTargets(
            targets: List<String>,
            batchSize: Int = FORWARD_BATCH_SIZE
        ): List<List<String>> = targets.chunked(batchSize.coerceAtLeast(1))

        /**
         * How long to wait before sending to chat number [index] (counting from 0) when one message
         * goes to many chats. The first [FORWARD_BATCH_SIZE] (WhatsApp's own forward limit) go out
         * like quick taps. After that each chat waits a few random seconds, with a longer break
         * every [FORWARD_BATCH_SIZE] chats, so 50 chats take about 4 minutes instead of one burst.
         */
        internal fun forwardGapMs(index: Int, random: kotlin.random.Random = kotlin.random.Random.Default): Long = when {
            index <= 0 -> 0L
            index < FORWARD_BATCH_SIZE -> random.nextLong(600L, 1_500L)
            index % FORWARD_BATCH_SIZE == 0 -> random.nextLong(8_000L, 15_000L)
            else -> random.nextLong(2_500L, 5_000L)
        }
        internal val DEFAULT_ANDROID_COMPANION_VERSION = listOf(2, 26, 48, 5)
        private const val EXP_VERSION_JSON_URL =
            "https://raw.githubusercontent.com/hanzalaramz/Wupp/main/exp_android_version.json"
        private const val EXP_VERSION_CHECK_COOLDOWN_MS = 6L * 60L * 60L * 1000L
        private const val WEB_OUTDATED_RETRY_COOLDOWN_MS = 10L * 60L * 1000L
        private val bridgeLifecycleMutex = Mutex()

        /** How long WhatsApp accepts a linking code. */
        private const val PAIR_CODE_VALID_MS = 180_000L

        /**
         * Waits between checks that an approved link got finished. WhatsApp's own restart takes a
         * second or two, so the first check leaves it plenty of time.
         */
        private val LINK_FINISH_CHECKS_MS = longArrayOf(12_000L, 20_000L, 20_000L, 30_000L, 30_000L)

        /** One request at a time: a second tap waits, then gets the same code. */
        private val pairCodeMutex = Mutex()
        @Volatile
        private var lastExpVersionAutoCheckElapsedMs: Long = 0L
        @Volatile
        private var lastWebOutdatedRetryElapsedMs: Long = 0L

        internal fun shouldReinitForUnlinkedReload(connectionState: String): Boolean {
            return connectionState in setOf(
                "QR_EXPIRED",
                "CLIENT_OUTDATED",
                "CONNECT_FAILURE",
                "LOGGED_OUT",
                "DISCONNECTED",
                "OFFLINE_READY"
            )
        }

        internal fun formatLoggedOutErrorSummary(code: String, reason: String): String {
            return when (code.trim()) {
                "516" -> appString(R.string.wa_realtime_whatsapp_rejected_this_link_516_device)
                "401" -> appString(R.string.wa_realtime_session_rejected_401_unauthorized_tap_reload)
                else -> {
                    val detail = reason.trim().ifBlank { appString(R.string.wa_realtime_logged_out) }
                    appString(R.string.wa_realtime_session_signed_out_tap_reload_qr, detail)
                }
            }
        }

        internal fun shouldAutoDownloadIncomingMessage(
            insertedNew: Boolean,
            isSync: Boolean,
            isMedia: Boolean,
            isFromMe: Boolean,
            localMediaPathBlank: Boolean
        ): Boolean = insertedNew && !isSync && isMedia && !isFromMe && localMediaPathBlank

        private const val VIEW_ONCE_MIGRATION_PREFS = "wupp_view_once_migration_prefs"
        private const val KEY_PENDING_STAGING_DIR = "pending_staging_dir"
        private const val BACKEND_LOGOUT_DIR_PREFIX = "pending_backend_logout_"
        /** Internal wake-up marker sent into a consumer's own channel; never reaches dispatch. */
        private const val MIGRATION_GATE_RELEASED_EVENT = "__MIGRATION_GATE_RELEASED__"
        private val MIGRATION_BYPASS_EVENTS = setOf(
            "ENGINE_READY",
            "QR",
            "PAIR_CODE",
            "CONNECTION_STATE"
        )

        internal data class PendingViewOnceMigration(
            val sourceAccountId: String,
            val sourceOwnJid: String,
            val sourceOwnLid: String,
            val stagingAccountId: String,
            val stagingDirPath: String,
            val targetEnableViewOnce: Boolean
        )

        @Volatile
        private var pendingViewOnceMigration: PendingViewOnceMigration? = null

        @Volatile
        private var pendingMigrationGate: CompletableDeferred<Boolean>? = null

        private fun persistPendingStagingDir(context: Context, path: String?) {
            runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    VIEW_ONCE_MIGRATION_PREFS,
                    Context.MODE_PRIVATE
                )
                prefs.edit().apply {
                    if (path.isNullOrBlank()) remove(KEY_PENDING_STAGING_DIR)
                    else putString(KEY_PENDING_STAGING_DIR, path)
                }.apply()
            }
        }

        private fun clearPendingMigrationState(context: Context, allowBufferedEvents: Boolean) {
            pendingViewOnceMigration = null
            persistPendingStagingDir(context, null)
            val gate = pendingMigrationGate
            pendingMigrationGate = null
            gate?.complete(allowBufferedEvents)
        }

        private fun activeBridgeDataDir(context: Context): File {
            val pending = pendingViewOnceMigration
            return if (pending != null) {
                File(pending.stagingDirPath).apply { if (!exists()) mkdirs() }
            } else {
                AccountManager.dataDir(context)
            }
        }

        private fun cleanupOrphanedMigrationArtifactsOnStartup(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                val prefs = appCtx.getSharedPreferences(VIEW_ONCE_MIGRATION_PREFS, Context.MODE_PRIVATE)
                val staleStagingPath = prefs.getString(KEY_PENDING_STAGING_DIR, null)
                if (!staleStagingPath.isNullOrBlank()) {
                    val staleDir = File(staleStagingPath)
                    val registeredDirs = AccountManager.accounts.value
                        .map { AccountManager.dataDir(appCtx, it.id).canonicalPath }
                        .toSet()
                    if (staleDir.exists() && staleDir.canonicalPath !in registeredDirs) {
                        staleDir.deleteRecursively()
                    }
                    prefs.edit().remove(KEY_PENDING_STAGING_DIR).apply()
                }
            }
            val pendingLogoutDirs = appCtx.filesDir
                ?.listFiles { f -> f.isDirectory && f.name.startsWith(BACKEND_LOGOUT_DIR_PREFIX) }
                ?.toList()
                .orEmpty()
            pendingLogoutDirs.forEach { dir ->
                val dbFile = File(dir, "wa_rust.db")
                if (!dbFile.exists()) {
                    runCatching { dir.deleteRecursively() }
                } else {
                    launchBackgroundBackendLogout(appCtx, dir, initialDelayMs = 5_000L)
                }
            }
        }

        private fun deleteRustSessionFiles(dataRoot: File) {
            listOf("wa_rust.db", "wa_rust.db-wal", "wa_rust.db-shm").forEach { name ->
                runCatching {
                    val f = File(dataRoot, name)
                    if (f.exists()) f.delete()
                }
            }
        }

        private fun copyOrMoveFile(src: File, dst: File) {
            if (!src.exists()) return
            if (dst.exists()) dst.delete()
            if (!src.renameTo(dst)) {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
        }

        private fun moveRustSessionFiles(fromDir: File, toDir: File) {
            toDir.mkdirs()
            deleteRustSessionFiles(toDir)
            listOf("wa_rust.db", "wa_rust.db-wal", "wa_rust.db-shm").forEach { name ->
                val src = File(fromDir, name)
                if (src.exists()) {
                    runCatching { copyOrMoveFile(src, File(toDir, name)) }
                }
            }
        }

        /**
         * Moves an existing session's `wa_rust.db*` (and its `android_companion_mode.json` if any)
         * into a temporary folder so it can be logged out cleanly on WhatsApp's backend without
         * blocking or colliding with the newly linked session.
         */
        private fun prepareBackendLogoutDir(appCtx: Context, oldSessionDir: File): File? {
            val oldDb = File(oldSessionDir, "wa_rust.db")
            if (!oldDb.exists()) return null
            val logoutDir = File(appCtx.filesDir, "${BACKEND_LOGOUT_DIR_PREFIX}${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
            logoutDir.mkdirs()
            moveRustSessionFiles(fromDir = oldSessionDir, toDir = logoutDir)
            val oldCfg = File(oldSessionDir, "android_companion_mode.json")
            if (oldCfg.exists()) {
                runCatching { copyOrMoveFile(oldCfg, File(logoutDir, "android_companion_mode.json")) }
            }
            return logoutDir
        }

        private fun writeAndroidCompanionConfigFile(
            appCtx: Context,
            dataRoot: File,
            enableViewOnce: Boolean,
            preservePhoneId: Boolean
        ) {
            val cfgFile = File(dataRoot, "android_companion_mode.json")
            if (!enableViewOnce) {
                if (cfgFile.exists()) cfgFile.delete()
                return
            }
            val (liveMcc, liveMnc) = readSimMccMnc(appCtx)
            val locale = java.util.Locale.getDefault()
            val existing = if (preservePhoneId && cfgFile.exists() && cfgFile.length() > 0L) {
                runCatching { JSONObject(cfgFile.readText()) }.getOrNull()
            } else {
                null
            }
            val phoneId = existing?.optString("phoneId")?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString()
            val json = JSONObject().apply {
                put("enabled", true)
                put("appVersion", JSONArray(DEFAULT_ANDROID_COMPANION_VERSION))
                put("osVersion", Build.VERSION.RELEASE?.takeIf { it.isNotBlank() } ?: "14")
                put("osBuildNumber", Build.ID?.takeIf { it.isNotBlank() } ?: "UP1A.231005.007")
                put("manufacturer", Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "Google")
                put("device", Build.MODEL?.takeIf { it.isNotBlank() } ?: "Pixel 8")
                Build.BOARD?.takeIf { it.isNotBlank() }?.let { put("deviceBoard", it) }
                put("phoneId", phoneId)
                put("localeLanguage", locale.language.takeIf { it.length == 2 } ?: "en")
                put("localeCountry", locale.country.takeIf { it.length == 2 } ?: "US")
                put("mcc", liveMcc)
                put("mnc", liveMnc)
            }
            cfgFile.writeText(json.toString(2))
        }

        private fun syncAndroidCompanionConfigFile(
            fromDir: File,
            toDir: File,
            appCtx: Context,
            enableViewOnce: Boolean
        ) {
            val dstCfg = File(toDir, "android_companion_mode.json")
            if (!enableViewOnce) {
                if (dstCfg.exists()) dstCfg.delete()
                return
            }
            val srcCfg = File(fromDir, "android_companion_mode.json")
            if (srcCfg.exists() && srcCfg.length() > 0L) {
                runCatching { copyOrMoveFile(srcCfg, dstCfg) }
            } else {
                writeAndroidCompanionConfigFile(appCtx, toDir, enableViewOnce = true, preservePhoneId = false)
            }
        }

        private fun launchBackgroundBackendLogout(
            appCtx: Context,
            logoutDir: File,
            initialDelayMs: Long = 1_500L
        ) {
            val scope = instance?.serviceScope
            val runner: suspend () -> Unit = {
                if (initialDelayMs > 0L) delay(initialDelayMs)
                runCatching {
                    Whatsbridge.logoutSessionAtDir(logoutDir.absolutePath)
                }.onFailure { err ->
                    Log.w(TAG, "Background backend logout warning: ${err.message}")
                }
                runCatching { logoutDir.deleteRecursively() }
            }
            if (scope != null) {
                scope.launch(Dispatchers.IO) { runner() }
            } else {
                kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runner() }
            }
        }

        private fun clearNotificationsAndSessionUiState(appCtx: Context) {
            val mgr = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notificationThreads.keys.toList().forEach { jid ->
                runCatching { mgr?.cancel(notificationIdForChat(jid)) }; refreshMessageGroupSummary(mgr)
            }
            notificationThreads.clear()
            lastChatHistoryAnchorMs.clear()
            sentStatusReceiptIds.clear()
            _announceLockedGroups.value = emptySet()
            activeChatJid.value = null
            _activeUnreadDivider.value = null
            terminalSyncHalted = false
            rateLimitedUntilElapsedMs = 0L
            _downloadingMediaIds.value = emptySet()
            _failedMediaIds.value = emptyMap()
        }

        private fun reloadAccountScopedManagers(appCtx: Context) {
            EagerMediaVault.ensureDirectories(appCtx)
            StealthMatrixManager.reloadForActiveAccount(appCtx)
            UnreadMentionManager.reloadForActiveAccount()
            CustomStickerStore.getInstance(appCtx).reloadForActiveAccount()
            StickerFavoritesStore.getInstance(appCtx).reloadForActiveAccount()
            com.wa.beastclient.domain.scheduling.ScheduledMessageManager.reloadForActiveAccount(appCtx)
            resetAliasesForAccountSwitch(appCtx)
            GroupMemberSync.reset()
            // The next channel sync fills this in again for the new account.
            rememberChannelsYouPostIn(appCtx, emptySet())
            reloadGroupLocks(appCtx)
        }

        private suspend fun cancelPendingViewOnceMigrationLocked(appCtx: Context, restoreSourceBridge: Boolean): Boolean {
            val pending = pendingViewOnceMigration ?: return false
            runCatching { Whatsbridge.shutdownClient() }
                .onFailure { runCatching { Whatsbridge.disconnectClient() } }
            clearPendingMigrationState(appCtx, allowBufferedEvents = false)
            instance?.clearSessionCachesBeforeSwitch(drainEventChannels = true)
            runCatching {
                val stagingDir = File(pending.stagingDirPath)
                if (stagingDir.exists()) stagingDir.deleteRecursively()
            }
            com.wa.beastclient.core.logging.AppLogManager.log(
                "INFO",
                "ViewOnceMode",
                "[DIAG] Cancelled pending View Once link — restored source account ${pending.sourceAccountId}"
            )
            if (restoreSourceBridge) {
                val restoredAndroidMode = isAndroidCompanionEnabled(appCtx)
                _bridgeStatus.value = BridgeStatus(
                    engineReady = false,
                    isLoggedIn = false,
                    connectionState = "REINITIALIZING",
                    isAndroidCompanion = restoredAndroidMode
                )
                val svc = instance
                if (svc != null) {
                    svc.initializeGoBridgeLocked()
                } else {
                    ensureStarted(appCtx)
                }
            }
            return true
        }

        internal fun parseAndroidVersionParts(rawVersion: String): List<Int>? {
            val parts = rawVersion.trim().split(".")
            if (parts.size != 4) return null
            val nums = parts.map { it.toIntOrNull() ?: return null }
            return if (nums.all { it in 0..9999 }) nums else null
        }

        internal fun isRemoteVersionNewer(remote: List<Int>, current: List<Int>): Boolean {
            if (remote.size != 4) return false
            if (current.size != 4) return true
            val diff = remote.zip(current).firstOrNull { (r, c) -> r != c } ?: return false
            return diff.first > diff.second
        }

        internal fun parseOperatorMccMnc(operator: String?): Pair<String, String> {
            val clean = operator?.trim().orEmpty()
            return if (clean.length in 5..6 && clean.all(Char::isDigit)) {
                clean.substring(0, 3) to clean.substring(3).padStart(3, '0')
            } else {
                "000" to "000"
            }
        }

        internal fun readSimMccMnc(context: Context): Pair<String, String> {
            return runCatching {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
                val netOp = tm?.networkOperator?.takeIf { it.length in 5..6 && it.all(Char::isDigit) }
                val simOp = tm?.simOperator?.takeIf { it.length in 5..6 && it.all(Char::isDigit) }
                parseOperatorMccMnc(netOp ?: simOp)
            }.getOrDefault("000" to "000")
        }

        fun isAndroidCompanionEnabled(context: Context): Boolean {
            pendingViewOnceMigration?.let { return it.targetEnableViewOnce }
            return runCatching {
                val cfgFile = File(AccountManager.dataDir(context), "android_companion_mode.json")
                if (!cfgFile.exists() || cfgFile.length() == 0L) return false
                JSONObject(cfgFile.readText()).optBoolean("enabled", false)
            }.getOrDefault(false)
        }

        /**
         * Switches the active unlinked account between Standard Web (default) and Native Android
         * Companion mode, cleanly shutting down the Rust client and wiping `wa_rust.db*` first
         * so cached Android/Web versions and ephemeral keys never leak across modes.
         * If a View Once migration QR is currently staged on top of a logged-in Web account,
         * tapping cancel restores the original account without logging it out.
         */
        /**
         * View Once mode (native Android companion linking) is offered only in test builds.
         * Release builds can still leave it, so anyone already using it isn't stuck.
         */
        val isAndroidCompanionModeAvailable: Boolean
            get() = BuildConfig.ANDROID_COMPANION_MODE

        /** Settings shows the View Once switch in test builds, or anywhere it's on (to turn it off). */
        internal fun shouldShowViewOnceModeToggle(available: Boolean, currentlyOn: Boolean): Boolean =
            available || currentlyOn

        internal fun canTurnOnViewOnceMode(available: Boolean): Boolean = available

        suspend fun setAccountConnectionMode(
            context: Context,
            androidCompanion: Boolean
        ): Result<Boolean> = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                bridgeLifecycleMutex.withLock {
                    val pending = pendingViewOnceMigration
                    if (pending != null && androidCompanion != pending.targetEnableViewOnce) {
                        cancelPendingViewOnceMigrationLocked(appCtx, restoreSourceBridge = true)
                        return@withLock isAndroidCompanionEnabled(appCtx)
                    }
                    check(!androidCompanion || canTurnOnViewOnceMode(isAndroidCompanionModeAvailable)) {
                        appString(R.string.wa_realtime_view_once_mode_test_builds_only)
                    }
                    val alreadyLoggedIn = _bridgeStatus.value.isLoggedIn ||
                        runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                    check(!alreadyLoggedIn) {
                        appString(R.string.wa_realtime_unlink_this_account_or_add_another)
                    }
                    terminalSyncHalted = false
                    rateLimitedUntilElapsedMs = 0L
                    runCatching { Whatsbridge.shutdownClient() }
                        .onFailure { runCatching { Whatsbridge.disconnectClient() } }

                    val dataRoot = AccountManager.dataDir(appCtx)
                    dataRoot.mkdirs()
                    // Unlinked session only: wipe Rust SQLite store so a 24h-cached Android version
                    // (e.g. 2.26.47) can never poison Standard Web with 405 ClientOutdated.
                    deleteRustSessionFiles(dataRoot)
                    writeAndroidCompanionConfigFile(
                        appCtx = appCtx,
                        dataRoot = dataRoot,
                        enableViewOnce = androidCompanion,
                        preservePhoneId = true
                    )
                    com.wa.beastclient.core.logging.AppLogManager.log(
                        "INFO",
                        "ConnectionMode",
                        if (androidCompanion) {
                            "[DIAG] Switched unlinked account to View Once (Android) mode"
                        } else {
                            "[DIAG] Switched unlinked account to Standard Web mode"
                        }
                    )
                    _bridgeStatus.value = _bridgeStatus.value.copy(
                        engineReady = false,
                        isLoggedIn = false,
                        connectionState = "REINITIALIZING",
                        latestQrCode = null,
                        latestPairCode = null,
                        lastError = null,
                        isAndroidCompanion = androidCompanion
                    )
                    val svc = instance
                    if (svc != null) {
                        svc.initializeGoBridgeLocked()
                    } else {
                        ensureStarted(appCtx)
                    }
                    androidCompanion
                }
            }
        }

        /**
         * Starts a View Once (Android Companion) vs. Standard Web link transition.
         *
         * When currently logged into an account, this keeps the existing account untouched in its
         * own directory (NO premature logout or DB wipe!) and opens the QR pairing flow inside an
         * isolated staging account slot. Once the new QR link finishes (`CONNECTED`):
         * - Scanning a DIFFERENT WhatsApp account cleanly switches to the new isolated account
         *   without consulting or mixing with the previous Web account.
         * - Scanning the SAME WhatsApp account promotes the new session into the account (keeping
         *   local chats & Media Vault) and logs out the superseded Web session on WhatsApp's backend.
         * - Cancelling before completion restores the previous account untouched.
         */
        suspend fun relinkForViewOnceMode(
            context: Context,
            enableViewOnce: Boolean
        ): Result<Boolean> = withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            if (enableViewOnce && !canTurnOnViewOnceMode(isAndroidCompanionModeAvailable)) {
                return@withContext Result.failure(
                    IllegalStateException(appString(R.string.wa_realtime_view_once_mode_test_builds_only))
                )
            }
            if (!accountSwitchInFlight.compareAndSet(false, true)) {
                return@withContext Result.failure(IllegalStateException(appString(R.string.wa_realtime_another_session_change_is_already_in)))
            }
            try {
                bridgeLifecycleMutex.withLock {
                    AccountManager.init(appCtx)
                    val activeAccount = AccountManager.getActiveAccount()
                    val nativeLoggedIn = runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                    val wasLoggedIn = _bridgeStatus.value.isLoggedIn || nativeLoggedIn
                    val sourceOwnJid = _bridgeStatus.value.ownJid.trim()
                        .ifBlank { if (nativeLoggedIn) runCatching { Whatsbridge.getOwnJID() }.getOrDefault("").trim() else "" }
                        .ifBlank { activeAccount.ownJid.trim() }
                    val sourceOwnLid = _bridgeStatus.value.ownLid.trim()

                    if (wasLoggedIn && sourceOwnJid.isNotBlank()) {
                        // Safe staged migration: keep the existing account & Web credentials intact
                        // until the newly scanned QR actually reaches CONNECTED.
                        if (pendingViewOnceMigration != null) {
                            cancelPendingViewOnceMigrationLocked(appCtx, restoreSourceBridge = false)
                        } else {
                            runCatching { Whatsbridge.shutdownClient() }
                                .onFailure { runCatching { Whatsbridge.disconnectClient() } }
                        }

                        instance?.clearSessionCachesBeforeSwitch(drainEventChannels = true)
                        terminalSyncHalted = false
                        rateLimitedUntilElapsedMs = 0L
                        _downloadingMediaIds.value = emptySet()
                        _failedMediaIds.value = emptyMap()

                        val stagingAccountId = AccountManager.allocateNextAccountId(appCtx)
                        val stagingDir = AccountManager.dataDir(appCtx, stagingAccountId)
                        runCatching { if (stagingDir.exists()) stagingDir.deleteRecursively() }
                        stagingDir.mkdirs()
                        writeAndroidCompanionConfigFile(
                            appCtx = appCtx,
                            dataRoot = stagingDir,
                            enableViewOnce = enableViewOnce,
                            preservePhoneId = false
                        )

                        pendingMigrationGate = CompletableDeferred()
                        pendingViewOnceMigration = PendingViewOnceMigration(
                            sourceAccountId = activeAccount.id,
                            sourceOwnJid = sourceOwnJid,
                            sourceOwnLid = sourceOwnLid,
                            stagingAccountId = stagingAccountId,
                            stagingDirPath = stagingDir.absolutePath,
                            targetEnableViewOnce = enableViewOnce
                        )
                        persistPendingStagingDir(appCtx, stagingDir.absolutePath)

                        com.wa.beastclient.core.logging.AppLogManager.log(
                            "INFO",
                            "ViewOnceMode",
                            "[DIAG] Staged View Once mode=$enableViewOnce in isolated slot $stagingAccountId (preserving ${activeAccount.id} until linked)"
                        )
                    } else {
                        // Already unlinked: switch mode directly on the active empty account slot.
                        runCatching { Whatsbridge.shutdownClient() }
                            .onFailure { runCatching { Whatsbridge.disconnectClient() } }
                        instance?.clearSessionCachesBeforeSwitch(drainEventChannels = true)
                        terminalSyncHalted = false
                        rateLimitedUntilElapsedMs = 0L
                        _downloadingMediaIds.value = emptySet()
                        _failedMediaIds.value = emptyMap()

                        val dataRoot = AccountManager.dataDir(appCtx)
                        dataRoot.mkdirs()
                        deleteRustSessionFiles(dataRoot)
                        writeAndroidCompanionConfigFile(
                            appCtx = appCtx,
                            dataRoot = dataRoot,
                            enableViewOnce = enableViewOnce,
                            preservePhoneId = false
                        )
                        com.wa.beastclient.core.logging.AppLogManager.log(
                            "INFO",
                            "ViewOnceMode",
                            "[DIAG] Set unlinked View Once mode=$enableViewOnce directly on ${activeAccount.id}"
                        )
                    }

                    _bridgeStatus.value = BridgeStatus(
                        engineReady = false,
                        isLoggedIn = false,
                        connectionState = "INITIALIZING",
                        isAndroidCompanion = enableViewOnce,
                        hasPendingModeMigration = pendingViewOnceMigration != null
                    )

                    val svc = instance
                    if (svc != null) {
                        svc.promoteForeground(appString(R.string.wa_realtime_waiting_to_link_whatsapp))
                        svc.initializeGoBridgeLocked()
                    } else {
                        ensureStarted(appCtx)
                    }
                    Result.success(enableViewOnce)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "relinkForViewOnceMode failed", t)
                Result.failure(t)
            } finally {
                accountSwitchInFlight.set(false)
            }
        }

        fun fetchLatestExpAndroidVersionAndReconnectIfNewer(
            context: Context,
            force: Boolean = false
        ): Result<String?> {
            return runCatching {
                if (!isAndroidCompanionEnabled(context)) {
                    return@runCatching null
                }
                val now = SystemClock.elapsedRealtime()
                if (!force && lastExpVersionAutoCheckElapsedMs > 0L &&
                    (now - lastExpVersionAutoCheckElapsedMs) < EXP_VERSION_CHECK_COOLDOWN_MS
                ) {
                    return@runCatching null
                }
                lastExpVersionAutoCheckElapsedMs = now
                val req = okhttp3.Request.Builder()
                    .url(EXP_VERSION_JSON_URL)
                    .cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                    .header("Accept", "application/json")
                    .build()
                val body = com.wa.beastclient.core.network.WuppHttpClient.versionManifestClient
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        if (!resp.isSuccessful) {
                            error("Version manifest HTTP ${resp.code}")
                        }
                        resp.body.string()
                    }
                val arr = JSONObject(body).optJSONArray("androidVersion")
                    ?: error("Missing androidVersion array")
                require(arr.length() == 4) { "Invalid androidVersion length" }
                val remote = (0 until 4).map { arr.optInt(it, -1) }
                require(remote.all { it in 0..9999 }) { "Invalid androidVersion numbers" }

                val current = parseAndroidVersionParts(readAndroidCompanionVersion(context)).orEmpty()
                if (!isRemoteVersionNewer(remote, current)) {
                    com.wa.beastclient.core.logging.AppLogManager.log(
                        "INFO",
                        "AndroidMode",
                        "[DIAG] Version check: local ${current.joinToString(".")} is already up to date (remote ${remote.joinToString(".")})"
                    )
                    return@runCatching null
                }
                val formatted = remote.joinToString(".")
                updateAndroidCompanionVersionAndReconnect(context, formatted).getOrThrow()
                formatted
            }
        }

        fun readAndroidCompanionVersion(context: Context): String {
            return runCatching {
                // Read from the folder the bridge is actually using: during a staged View Once
                // link that is the staging slot, not the still-active source account.
                val cfgFile = File(activeBridgeDataDir(context), "android_companion_mode.json")
                if (!cfgFile.exists() || cfgFile.length() == 0L) {
                    return DEFAULT_ANDROID_COMPANION_VERSION.joinToString(".")
                }
                val arr = JSONObject(cfgFile.readText()).optJSONArray("appVersion")
                if (arr != null && arr.length() == 4) {
                    (0 until 4).joinToString(".") { arr.optInt(it, 0).toString() }
                } else {
                    DEFAULT_ANDROID_COMPANION_VERSION.joinToString(".")
                }
            }.getOrDefault(DEFAULT_ANDROID_COMPANION_VERSION.joinToString("."))
        }

        fun updateAndroidCompanionVersionAndReconnect(context: Context, rawVersion: String): Result<String> {
            return runCatching {
                check(isAndroidCompanionEnabled(context)) {
                    appString(R.string.wa_realtime_android_version_override_is_only_available)
                }
                val nums = parseAndroidVersionParts(rawVersion)
                    ?: throw IllegalArgumentException(appString(R.string.wa_realtime_use_4_numbers_like_2_26))
                // Write to the folder the bridge is actually using. During a staged View Once
                // link the active account is still the Standard Web source, so writing there
                // would be ignored by the staged login and would flip the source to View Once.
                val dataRoot = activeBridgeDataDir(context)
                dataRoot.mkdirs()
                val cfgFile = File(dataRoot, "android_companion_mode.json")
                val (liveMcc, liveMnc) = readSimMccMnc(context)
                val json = if (cfgFile.exists() && cfgFile.length() > 0L) {
                    runCatching { JSONObject(cfgFile.readText()) }.getOrElse { JSONObject() }
                } else {
                    JSONObject()
                }
                json.put("enabled", true)
                json.put("appVersion", JSONArray(nums))
                json.put("manualVersionOverride", true)
                if (json.optString("phoneId").isBlank()) {
                    json.put("phoneId", UUID.randomUUID().toString())
                }
                json.put("mcc", liveMcc)
                json.put("mnc", liveMnc)
                cfgFile.writeText(json.toString(2))
                val formatted = nums.joinToString(".")
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    "AndroidMode",
                    "[DIAG] Android version set -> $formatted (reconnecting)"
                )
                instance?.reinitBridgeForConfigChange()
                formatted
            }
        }

        internal fun canonicalMetaAiJid(rawJid: String): String {
            val clean = rawJid.trim().substringBefore(":")
            val user = clean.substringBefore("@")
            return if (user == "13135550002") META_AI_BOT_JID else rawJid
        }
        private const val ALIAS_PREFS_NAME = "wupp_jid_aliases"

        private const val CHANNEL_PREFS_NAME = "wupp_channels"
        private const val KEY_CHANNELS_YOU_POST_IN = "can_post"
        private val _channelsYouPostIn = MutableStateFlow<Set<String>>(emptySet())
        @Volatile
        private var channelsYouPostInLoaded = false

        /** Channels you own or admin, where Wupp shows a message box for text posts and polls. */
        fun channelsYouPostIn(context: Context): StateFlow<Set<String>> {
            if (!channelsYouPostInLoaded) {
                channelsYouPostInLoaded = true
                _channelsYouPostIn.value = context.applicationContext
                    .getSharedPreferences(CHANNEL_PREFS_NAME, Context.MODE_PRIVATE)
                    .getStringSet(KEY_CHANNELS_YOU_POST_IN, emptySet())
                    ?.toSet()
                    .orEmpty()
            }
            return _channelsYouPostIn.asStateFlow()
        }

        internal fun rememberChannelsYouPostIn(context: Context, jids: Set<String>) {
            channelsYouPostInLoaded = true
            _channelsYouPostIn.value = jids
            context.applicationContext.getSharedPreferences(CHANNEL_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_CHANNELS_YOU_POST_IN, jids)
                .apply()
        }
        internal val persistedLidToPn = ConcurrentHashMap<String, String>()
        private val _lidToPnFlow = MutableStateFlow<Map<String, String>>(emptyMap())
        val lidToPnFlow: StateFlow<Map<String, String>> = _lidToPnFlow.asStateFlow()

        /** Your own number and LID, so a link between someone else and you is never kept. */
        @Volatile
        private var selfPnForAliases = ""
        @Volatile
        private var selfLidForAliases = ""

        /**
         * True when a LID/number pair mixes you with someone else: their LID with your number, or
         * your LID with their number. Keeping one files that person's chat under "You" and copies
         * their name onto you. It happened to people who hide their number behind a username.
         */
        internal fun isMixedSelfAlias(lidJid: String, pnJid: String, ownPn: String, ownLid: String): Boolean {
            val lidIsOwn = ownLid.isNotBlank() && lidJid == ownLid
            val pnIsOwn = ownPn.isNotBlank() && pnJid == ownPn
            return lidIsOwn != pnIsOwn
        }

        /** [isMixedSelfAlias] for two JIDs in either order. Anything that isn't a LID/number pair is fine. */
        internal fun isMixedSelfPair(a: String, b: String): Boolean = when {
            a.endsWith("@lid") && b.endsWith("@s.whatsapp.net") ->
                isMixedSelfAlias(a, b, selfPnForAliases, selfLidForAliases)
            a.endsWith("@s.whatsapp.net") && b.endsWith("@lid") ->
                isMixedSelfAlias(b, a, selfPnForAliases, selfLidForAliases)
            else -> false
        }

        /** Saved LIDs that point at your number (other than your own LID): links to drop. */
        internal fun mixedSelfAliasLids(aliases: Map<String, String>, ownPn: String, ownLid: String): List<String> =
            aliases.filter { (lid, pn) -> isMixedSelfAlias(lid, pn, ownPn, ownLid) }.keys.toList()

        /** Learns who you are, then forgets any saved link between someone else and you. */
        internal fun noteSelfIdentityAndDropMixedAliases(context: Context, ownPn: String, ownLid: String) {
            selfPnForAliases = ownPn
            selfLidForAliases = ownLid
            loadPersistedAliases(context)
            val bad = mixedSelfAliasLids(HashMap(persistedLidToPn), ownPn, ownLid)
            if (bad.isEmpty()) return
            val editor = AccountManager.getScopedPreferences(context, ALIAS_PREFS_NAME).edit()
            for (lid in bad) {
                persistedLidToPn.remove(lid)
                instance?.chatAliasToCanonical?.remove(lid)
                editor.remove(lid)
            }
            editor.apply()
            ParticipantDisplayResolver.invalidateIdIndexes()
            Log.i(TAG, "Dropped ${bad.size} saved link(s) that tied someone else to your own number")
        }
        @Volatile
        private var aliasesLoaded = false

        private fun publishLidToPn() {
            _lidToPnFlow.value = HashMap(persistedLidToPn)
        }

        private val _activeUnreadDivider = MutableStateFlow<UnreadDividerState?>(null)
        val activeUnreadDivider: StateFlow<UnreadDividerState?> = _activeUnreadDivider.asStateFlow()

        internal fun resolveUnreadDividerState(
            chatJid: String,
            unreadCount: Int,
            recentVisibleIncomingIdsDesc: List<String>
        ): UnreadDividerState? {
            val cleanChat = chatJid.trim()
            if (cleanChat.isEmpty() || unreadCount <= 0 || recentVisibleIncomingIdsDesc.isEmpty()) return null
            val clampedCount = minOf(unreadCount, recentVisibleIncomingIdsDesc.size)
            val firstUnreadId = recentVisibleIncomingIdsDesc[clampedCount - 1].trim()
            if (firstUnreadId.isEmpty()) return null
            return UnreadDividerState(
                chatJid = cleanChat,
                unreadCount = clampedCount,
                firstUnreadMessageId = firstUnreadId
            )
        }

        internal fun formatUnreadDividerLabel(unreadCount: Int): String {
            val count = unreadCount.coerceAtLeast(1)
            return if (count == 1) appString(R.string.wa_realtime_1_unread_message) else appString(R.string.wa_realtime_unread_messages, count)
        }

        fun clearUnreadDivider(chatJid: String? = null) {
            val current = _activeUnreadDivider.value ?: return
            if (chatJid == null || current.chatJid == chatJid) {
                _activeUnreadDivider.value = null
            }
        }

        private const val GROUP_MEMBERS_CACHE_MS = 10 * 60 * 1000L

        /**
         * Your group message's status from the members' receipts: "READ" when every other member
         * read it, "DELIVERED" when every other member got it, otherwise "SENT".
         * Returns null when the member list is unknown, so the caller can fall back.
         */
        internal fun aggregateGroupReceiptStatus(
            memberJids: List<String>,
            ownJids: Set<String>,
            receipts: Map<String, String>
        ): String? {
            val members = memberJids.distinct()
            if (members.isEmpty()) return null
            val others = members.count { it !in ownJids }
            // The saved list includes you; if your jid didn't match, still leave one out for you.
            val required = if (others == members.size) members.size - 1 else others
            if (required <= 0) return null
            val fromOthers = receipts.filterKeys { it !in ownJids }.values.map { WaDao.deliveryRank(it) }
            return when {
                fromOthers.count { it >= 3 } >= required -> "READ"
                fromOthers.count { it >= 2 } >= required -> "DELIVERED"
                else -> "SENT"
            }
        }

        /** How to alert for a new message from a chat you are not currently reading. */
        internal enum class IncomingAlertMode {
            /** Normal notification with sound, vibration and banner. */
            FULL_ALERT,
            /** Silent notification plus the soft in-app tone (you're looking at the chat list). */
            IN_APP_TONE
        }

        /**
         * App in background → full alert.
         * App open inside a different chat → full alert, like the official app (#303).
         * App open on the chat list → soft in-app tone only.
         */
        internal fun resolveIncomingAlertMode(
            isUiForeground: Boolean,
            activeChatJid: String?,
            messageChatJid: String
        ): IncomingAlertMode = when {
            !isUiForeground -> IncomingAlertMode.FULL_ALERT
            !activeChatJid.isNullOrBlank() && activeChatJid != messageChatJid -> IncomingAlertMode.FULL_ALERT
            else -> IncomingAlertMode.IN_APP_TONE
        }

        internal fun shouldAutoMarkChatRead(
            activeChatJid: String?,
            targetChatJid: String,
            isUiForeground: Boolean,
            isAppLocked: Boolean
        ): Boolean =
            isUiForeground &&
                !isAppLocked &&
                !activeChatJid.isNullOrBlank() &&
                activeChatJid == targetChatJid

        fun isChatActivelyVisible(chatJid: String): Boolean =
            shouldAutoMarkChatRead(
                activeChatJid = activeChatJid.value,
                targetChatJid = chatJid,
                isUiForeground = isUiForeground,
                isAppLocked = AppLockManager.isLocked.value
            )

        internal fun resolveCanonicalDmJid(
            rawJid: String,
            rawAltJid: String,
            cachedAliases: Map<String, String>
        ): String {
            val jid = rawJid.trim()
            val alt = rawAltJid.trim()
            if (jid.isBlank() || jid.endsWith("@g.us") || jid.endsWith("@newsletter") || jid == "status@broadcast") {
                return jid
            }
            return when {
                jid.endsWith("@lid") && alt.endsWith("@s.whatsapp.net") -> alt
                jid.endsWith("@s.whatsapp.net") && alt.endsWith("@lid") -> jid
                else -> cachedAliases[jid] ?: jid
            }
        }

        private fun loadPersistedAliases(context: Context) {
            if (aliasesLoaded) return
            synchronized(persistedLidToPn) {
                if (aliasesLoaded) return
                val prefs = AccountManager.getScopedPreferences(context, ALIAS_PREFS_NAME)
                prefs.all.forEach { (lid, pnAny) ->
                    val pn = (pnAny as? String).orEmpty().trim()
                    if (lid.endsWith("@lid") && pn.endsWith("@s.whatsapp.net")) {
                        persistedLidToPn[lid] = pn
                    }
                }
                aliasesLoaded = true
                publishLidToPn()
            }
        }

        internal fun rememberAndPersistAliases(context: Context, pairs: List<Pair<String, String>>) {
            if (pairs.isEmpty()) return
            var editor: android.content.SharedPreferences.Editor? = null
            var changed = false
            for ((lidJid, pnJid) in pairs) {
                val cleanLid = lidJid.trim()
                val cleanPn = pnJid.trim()
                if (!cleanLid.endsWith("@lid") || !cleanPn.endsWith("@s.whatsapp.net")) continue
                if (isMixedSelfAlias(cleanLid, cleanPn, selfPnForAliases, selfLidForAliases)) continue
                val existing = persistedLidToPn.put(cleanLid, cleanPn)
                if (existing != null && existing != cleanPn) ParticipantDisplayResolver.invalidateIdIndexes()
                instance?.chatAliasToCanonical?.set(cleanLid, cleanPn)
                if (existing != cleanPn) {
                    changed = true
                    val activeEditor = editor ?: AccountManager.getScopedPreferences(context, ALIAS_PREFS_NAME).edit().also {
                        editor = it
                    }
                    activeEditor.putString(cleanLid, cleanPn)
                }
            }
            editor?.apply()
            if (changed) publishLidToPn()
        }

        internal fun rememberAndPersistAlias(context: Context, lidJid: String, pnJid: String) {
            rememberAndPersistAliases(context, listOf(lidJid to pnJid))
        }

        internal fun resetAliasesForAccountSwitch(context: Context) {
            synchronized(persistedLidToPn) {
                persistedLidToPn.clear()
                ParticipantDisplayResolver.invalidateIdIndexes()
                aliasesLoaded = false
                publishLidToPn()
                selfPnForAliases = ""
                selfLidForAliases = ""
            }
            loadPersistedAliases(context)
        }

        internal suspend fun findKnownAliasesFor(
            context: Context,
            chatJid: String
        ): List<String> {
            loadPersistedAliases(context)
            val clean = chatJid.trim()
            if (clean.isBlank()) return emptyList()
            val aliases = LinkedHashSet<String>()
            if (clean.endsWith("@lid")) {
                persistedLidToPn[clean]?.let { if (it.isNotBlank() && it != clean) aliases.add(it) }
            } else {
                for ((lid, pn) in persistedLidToPn) {
                    if (pn == clean && lid.isNotBlank() && lid != clean) {
                        aliases.add(lid)
                    }
                }
            }
            val aliasJson = runCatching { Whatsbridge.resolveLocalDmAliasesJson(clean) }.getOrNull()
            if (!aliasJson.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(aliasJson)
                    val direct = obj.optString(clean).trim()
                    if (direct.isNotBlank() && direct != clean) aliases.add(direct)
                }
            }
            return aliases.toList()
        }

        /**
         * Looks up the phone/LID counterpart for many one-to-one chat JIDs with at most one native call.
         * Returns jid -> alias for the JIDs that have a known alias. Local only.
         */
        /** How many LID/phone pairs are known locally. Cheap; grows when new aliases are learned. */
        internal fun knownAliasCount(context: Context): Int {
            loadPersistedAliases(context)
            return persistedLidToPn.size
        }

        internal fun findKnownAliasesForBatch(context: Context, jids: Collection<String>): Map<String, String> {
            loadPersistedAliases(context)
            val clean = jids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (clean.isEmpty()) return emptyMap()
            val out = HashMap<String, String>()
            val pnToLid = HashMap<String, String>()
            for ((lid, pn) in persistedLidToPn) pnToLid[pn] = lid
            val unresolved = ArrayList<String>()
            for (jid in clean) {
                val known = if (jid.endsWith("@lid")) persistedLidToPn[jid] else pnToLid[jid]
                if (known != null && known != jid) out[jid] = known else unresolved.add(jid)
            }
            if (unresolved.isNotEmpty()) {
                val raw = runCatching { Whatsbridge.resolveLocalDmAliasesJson(unresolved.joinToString(",")) }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    runCatching {
                        // The bridge answers as lid -> pn, so read it in both directions.
                        val obj = JSONObject(raw)
                        val want = unresolved.toHashSet()
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val lid = keys.next()
                            val pn = obj.optString(lid).trim()
                            if (pn.isBlank()) continue
                            if (lid in want && pn != lid) out[lid] = pn
                            if (pn in want && lid != pn) out.putIfAbsent(pn, lid)
                        }
                    }
                }
            }
            return out
        }

        /** The Meta AI address Wupp routes Meta AI messages to, once it has learned it. */
        fun savedActiveMetaAiJid(context: Context): String? =
            AccountManager.getScopedPreferences(context, ALIAS_PREFS_NAME)
                .getString(MetaAiJids.PREFS_KEY_ACTIVE, null)?.takeIf { it.isNotBlank() }

        internal suspend fun resolveCanonicalOutboundChatJid(
            context: Context,
            dao: WaDao,
            rawChatJid: String
        ): String {
            loadPersistedAliases(context)
            val clean = rawChatJid.trim()
            if (clean.isNotBlank()) {
                val activeMeta = AccountManager.getScopedPreferences(context, ALIAS_PREFS_NAME)
                    .getString(MetaAiJids.PREFS_KEY_ACTIVE, null)?.takeIf { it.isNotBlank() }
                val mapped = MetaAiJids.resolveOutbound(clean, activeMeta)
                if (mapped != clean) return mapped
            }
            if (clean.isBlank() || !clean.endsWith("@lid")) return clean
            persistedLidToPn[clean]?.let { pn ->
                dao.mergeDuplicateChatAlias(canonicalJid = pn, duplicateJid = clean)
                return pn
            }
            val aliasJson = runCatching { Whatsbridge.resolveLocalDmAliasesJson(clean) }.getOrNull()
            val resolvedPn = aliasJson?.let { raw ->
                runCatching { JSONObject(raw).optString(clean).trim() }.getOrNull()
            }.orEmpty()
            if (resolvedPn.endsWith("@s.whatsapp.net")) {
                rememberAndPersistAlias(context, lidJid = clean, pnJid = resolvedPn)
                dao.mergeDuplicateChatAlias(canonicalJid = resolvedPn, duplicateJid = clean)
                return resolvedPn
            }
            return clean
        }

        private suspend fun persistCallMessage(
            dao: WaDao,
            id: String,
            chatJid: String,
            senderJid: String,
            senderName: String,
            isFromMe: Boolean,
            isGroup: Boolean,
            timestamp: Long,
            body: String,
            durationSec: Int,
            chatNameHint: String = if (isGroup || chatJid.endsWith("@g.us")) "" else senderName
        ) {
            if (!body.endsWith("|Incoming call")) {
                val placeholder = dao.findPlaceholderCallMessage(chatJid, timestamp)
                if (placeholder != null) {
                    dao.updateCallMessageDetails(placeholder.id, body, durationSec, isFromMe)
                    val chat = dao.getChat(chatJid)
                    if (chat != null && chat.lastMessageId == placeholder.id) {
                        val updated = dao.getMessage(placeholder.id) ?: placeholder.copy(
                            body = body,
                            durationSec = durationSec,
                            isFromMe = isFromMe
                        )
                        dao.upsertChat(
                            chat.copy(
                                lastMessagePreview = WaDao.previewTextFor(updated),
                                lastMessageFromMe = isFromMe
                            )
                        )
                    }
                    return
                }
            }
            val msg = MessageEntity(
                id = id,
                chatJid = chatJid,
                senderJid = senderJid.ifBlank { chatJid },
                senderName = senderName,
                isFromMe = isFromMe,
                timestamp = timestamp,
                body = body,
                msgType = "CALL",
                durationSec = durationSec,
                deliveryStatus = if (isFromMe) "SENT" else "READ"
            )
            dao.upsertIncomingMessageAndRefreshChat(
                message = msg,
                chatNameHint = chatNameHint,
                isGroup = isGroup,
                incrementUnread = false
            )
        }

        fun recordLocalCallLog(
            context: Context,
            callId: String,
            peerJid: String,
            isFromMe: Boolean,
            isVideo: Boolean,
            isGroup: Boolean,
            timestampMs: Long,
            durationSec: Int,
            titleOverride: String? = null,
            subtitleOverride: String? = null,
            senderJid: String = peerJid,
            senderName: String = ""
        ) {
            if (peerJid.isBlank()) return
            val appCtx = context.applicationContext
            companionScope.launch {
                runCatching {
                    val dao = WaUiDatabase.getInstance(appCtx).waDao()
                    // Saved in fixed English like the bridge's entries; the UI translates it
                    // when shown (localizeCallText), so it follows later language changes.
                    val title = titleOverride ?: if (isVideo) "Video call" else "Voice call"
                    val sub = subtitleOverride ?: when {
                        durationSec in 1..59 -> "$durationSec sec"
                        durationSec >= 60 -> {
                            val m = durationSec / 60
                            val s = durationSec % 60
                            if (s == 0) "$m min" else "$m min $s sec"
                        }
                        else -> "No answer"
                    }
                    val safeId = callId.ifBlank { "${peerJid.substringBefore("@")}_${timestampMs / 1000L}" }
                    val effectiveSenderJid = senderJid.ifBlank { peerJid }
                    val effectiveSenderName = senderName.ifBlank {
                        dao.getChat(effectiveSenderJid)?.name.orEmpty()
                    }
                    val groupChatName = if (isGroup || peerJid.endsWith("@g.us")) {
                        dao.getChat(peerJid)?.name.orEmpty()
                    } else {
                        effectiveSenderName
                    }
                    persistCallMessage(
                        dao = dao,
                        id = "call_$safeId",
                        chatJid = peerJid,
                        senderJid = effectiveSenderJid,
                        senderName = effectiveSenderName,
                        isFromMe = isFromMe,
                        isGroup = isGroup,
                        timestamp = timestampMs,
                        body = "$title|$sub",
                        durationSec = durationSec.coerceAtLeast(0),
                        chatNameHint = groupChatName
                    )
                }.onFailure {
                    Log.w(TAG, "recordLocalCallLog failed: ${it.message}")
                }
            }
        }

        @Volatile
        private var terminalSyncHalted: Boolean = false

        @Volatile
        private var rateLimitedUntilElapsedMs: Long = 0L

        internal fun shouldSkipBackgroundReconnect(): Boolean =
            StealthMatrixManager.config.value.offlineMode ||
                terminalSyncHalted ||
                SystemClock.elapsedRealtime() < rateLimitedUntilElapsedMs

        /**
         * Adapts background socket watchdog cadence to connection and screen state so idle
         * devices sleep cleanly instead of polling JNI and SQLite every 45 seconds.
         */
        internal fun computeWatchdogPollDelayMs(
            connectionState: String,
            isInteractive: Boolean,
            skipBackgroundReconnect: Boolean
        ): Long = when {
            skipBackgroundReconnect -> 180_000L
            connectionState == "CONNECTED" -> if (isInteractive) 60_000L else 180_000L
            else -> 45_000L
        }

        /** Shortest gap between two reactions to network changes, so a flapping network can't loop. */
        internal const val NETWORK_REACTION_GAP_MS = 10_000L

        /** Connection states where the session is up; network recovery stops at these. */
        internal val SESSION_UP_STATES = setOf("CONNECTED", "SYNCING")

        /** Waits between network-recovery checks: 1, 2, 5, 10, then 30 s (A7.2). */
        private val NETWORK_RECOVERY_BACKOFF_MS = longArrayOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L)

        /** Ten checks, about three and a half minutes; after that the engine's own retries carry on. */
        internal const val NETWORK_RECOVERY_MAX_CHECKS = 10

        /** The wait before network-recovery check [step] (0-based), or null when it's time to stop. */
        internal fun networkRecoveryDelayMs(step: Int): Long? = when {
            step < 0 || step >= NETWORK_RECOVERY_MAX_CHECKS -> null
            else -> NETWORK_RECOVERY_BACKOFF_MS[minOf(step, NETWORK_RECOVERY_BACKOFF_MS.lastIndex)]
        }

        /**
         * What the link needs when the default network becomes available. [switched] is true when
         * it's a different network from the last one (Wi-Fi to mobile data, or back), false when the
         * same network came back. A live link on the same network is left alone.
         */
        internal fun decideNetworkReaction(
            switched: Boolean,
            connected: Boolean,
            skipBackgroundReconnect: Boolean,
            sinceLastReactionMs: Long
        ): NetworkReaction = when {
            skipBackgroundReconnect -> NetworkReaction.NONE
            sinceLastReactionMs < NETWORK_REACTION_GAP_MS -> NetworkReaction.NONE
            !connected -> NetworkReaction.RESET_SOCKET
            switched -> NetworkReaction.RECONNECT_ON_NEW_NETWORK
            else -> NetworkReaction.NONE
        }

        internal fun isForwardableMessageType(msg: ChatMessage): Boolean {
            if (msg.isViewOnce || msg.msgType == "VIEW_ONCE_STRIPPED" || msg.isDeletedBySender) return false
            val upper = msg.msgType.uppercase()
            if (upper in setOf("CALL", "SYSTEM", "UNDECRYPTABLE", "UNKNOWN")) return false
            if (upper == "TEXT") return msg.body.isNotBlank()
            return upper in setOf("IMAGE", "VIDEO", "GIF", "AUDIO", "PTT", "DOCUMENT", "STICKER", "LOCATION")
        }

        internal fun normalizeForwardTargetJids(rawTargets: Collection<String>): List<String> =
            rawTargets.asSequence()
                .map { it.trim() }
                .filter {
                    it.isNotBlank() &&
                        it != "status@broadcast" &&
                        !it.endsWith("@newsletter") &&
                        !it.endsWith("@broadcast")
                }
                .distinct()
                .take(MAX_FORWARD_RECIPIENTS)
                .toList()

        internal fun ensureOnlineForOutbound(
            offlineMode: Boolean = StealthMatrixManager.config.value.offlineMode
        ) {
            if (offlineMode) {
                throw IllegalStateException(OFFLINE_OUTBOUND_ERROR)
            }
        }

        fun isRealtimeStatusNotificationHidden(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val ch = mgr.getNotificationChannel(CHANNEL_ID) ?: return false
            return ch.importance == NotificationManager.IMPORTANCE_NONE
        }

        private tailrec fun findActivity(ctx: Context): android.app.Activity? = when (ctx) {
            is android.app.Activity -> ctx
            is android.content.ContextWrapper -> findActivity(ctx.baseContext)
            else -> null
        }

        private fun launchSettingsIntent(context: Context, intent: Intent): Boolean =
            runCatching {
                val activity = findActivity(context)
                if (activity != null) {
                    activity.startActivity(intent)
                } else {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
                true
            }.getOrDefault(false)

        fun openNotificationChannelSettings(context: Context, channelId: String) {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                }
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra("app_package", context.packageName)
                    putExtra("app_uid", context.applicationInfo.uid)
                }
            }
            if (!launchSettingsIntent(context, intent)) {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.fromParts("package", context.packageName, null)
                }
                launchSettingsIntent(context, fallback)
            }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        fun openBatteryOptimizationSettings(context: Context) {
            val pkgUri = android.net.Uri.fromParts("package", context.packageName, null)
            val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = pkgUri
            }
            if (!isIgnoringBatteryOptimizations(context)) {
                val requestPrompt = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = pkgUri
                }
                if (launchSettingsIntent(context, requestPrompt)) return
            }
            if (launchSettingsIntent(context, appDetails)) return
            launchSettingsIntent(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        @Volatile
        var isUiForeground: Boolean = false

        private data class NotificationHistoryEntry(
            val senderName: String,
            val text: String,
            val timestamp: Long,
            val isSelf: Boolean
        )

        private data class NotificationChatState(
            val chatTitle: String,
            val isGroup: Boolean,
            val lastMessageId: String,
            val entries: List<NotificationHistoryEntry>
        )

        private val notificationThreads = ConcurrentHashMap<String, NotificationChatState>()

        fun clearNotificationHistory(chatJid: String) {
            notificationThreads.remove(chatJid)
        }

        fun cancelChatNotification(context: Context, chatJid: String) {
            notificationThreads.remove(chatJid)
            val mgr = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            runCatching { mgr?.cancel(notificationIdForChat(chatJid)) }; refreshMessageGroupSummary(mgr)
        }

        suspend fun appendSelfReplyToNotification(
            context: Context,
            chatJid: String,
            replyText: String,
            timestampMs: Long
        ) {
            val appCtx = context.applicationContext
            val entry = NotificationHistoryEntry(com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you), replyText, timestampMs, isSelf = true)
            val state = notificationThreads.computeIfPresent(chatJid) { _, current ->
                current.copy(entries = (current.entries + entry).takeLast(6))
            } ?: return
            dispatchChatNotification(appCtx, chatJid, state, alertOnce = true)
        }

        suspend fun refreshMessageNotificationAfterAction(context: Context, chatJid: String) {
            val appCtx = context.applicationContext
            val state = notificationThreads[chatJid] ?: return
            dispatchChatNotification(appCtx, chatJid, state, alertOnce = true)
        }

        /**
         * #535: opens Android's own settings for the message channel, where the tone is picked
         * from the phone's sounds. Apps can't change a channel's sound themselves once it exists.
         */
        fun openMessageToneSettings(context: Context) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            mgr?.let { ensureMessageNotificationChannel(it) }
            openNotificationChannelSettings(context, MESSAGES_CHANNEL_ID)
        }

        private fun ensureMessageNotificationChannel(mgr: NotificationManager) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val msgCh = NotificationChannel(
                    MESSAGES_CHANNEL_ID,
                    appString(R.string.wa_realtime_messages),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = appString(R.string.wa_realtime_incoming_whatsapp_chat_and_group_message)
                    enableVibration(true)
                    setShowBadge(true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setAllowBubbles(true)
                    }
                }
                mgr.createNotificationChannel(msgCh)
            }
        }

        private suspend fun dispatchChatNotification(
            appCtx: Context,
            chatJid: String,
            state: NotificationChatState,
            alertOnce: Boolean,
            /** Play sound / vibrate / show the banner even though Wupp is on screen (another chat is open). */
            alertWhileOpen: Boolean = false
        ) {
            val mgr = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val dao = WaUiDatabase.getInstance(appCtx).waDao()
            val chatEntity = dao.getChat(chatJid)
            if (AppLockManager.shouldSuppressAlertsForChat(chatEntity?.isLocked == true)) {
                notificationThreads.remove(chatJid)
                runCatching { mgr.cancel(notificationIdForChat(chatJid)) }; refreshMessageGroupSummary(mgr)
                return
            }
            ensureMessageNotificationChannel(mgr)

            val stealthCfg = StealthMatrixManager.config.value
            val privateConversation = isPrivateMessageNotification(dao, chatJid)
            val showPreview = stealthCfg.notifyShowPreview && !privateConversation
            val policy = resolveNotificationActionPolicy(
                notifyShowPreview = showPreview,
                isChannel = chatJid.endsWith("@newsletter"),
                isAnnounceLocked = _announceLockedGroups.value.contains(chatJid)
            )
            if (notificationThreads[chatJid] !== state) return
            val entriesSnapshot = state.entries
            val latest = entriesSnapshot.lastOrNull()
            val notifId = notificationIdForChat(chatJid)
            val activeAccountId = AccountManager.activeAccountId.value
            val appLockEnabled = AppLockManager.config.value.mode != AppLockMode.OFF
            val conversationHandle = if (
                AppShortcutManager.shouldPublishConversationNotification(
                    showPreview = showPreview,
                    isPrivateConversation = privateConversation,
                    isAppLockEnabled = appLockEnabled,
                    chatJid = chatJid
                )
            ) {
                AppShortcutManager.pushConversationShortcut(
                    context = appCtx,
                    accountId = activeAccountId,
                    chatJid = chatJid,
                    chatTitle = state.chatTitle,
                    avatarPath = chatEntity?.avatarPath
                )
            } else {
                null
            }

            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_chat_jid", chatJid)
                putExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID, activeAccountId)
            }
            val contentPendingIntent = PendingIntent.getActivity(
                appCtx,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val fallbackText = when {
                !showPreview -> appString(R.string.wa_realtime_new_message)
                latest == null -> appString(R.string.wa_realtime_new_message)
                state.isGroup && !latest.isSelf && latest.senderName.isNotBlank() ->
                    "${latest.senderName}: ${latest.text}"
                else -> latest.text
            }

            val builder = NotificationCompat.Builder(appCtx, MESSAGES_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_wupp)
                .setContentTitle(if (privateConversation) "Wupp" else state.chatTitle)
                .setVisibility(if (privateConversation) NotificationCompat.VISIBILITY_SECRET else NotificationCompat.VISIBILITY_PRIVATE)
                .setContentText(fallbackText)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setOnlyAlertOnce(alertOnce)
                .setSilent(alertOnce || (isUiForeground && !alertWhileOpen))
                .setWhen(latest?.timestamp ?: System.currentTimeMillis())
                .setShowWhen(true)
                .setGroup(MESSAGE_GROUP_KEY)
                .setContentIntent(contentPendingIntent)

            if (conversationHandle != null) {
                builder
                    .setShortcutId(conversationHandle.shortcutId)
                    .setLocusId(LocusIdCompat(conversationHandle.shortcutId))
                    .addPerson(conversationHandle.person)

                val bubbleIntent = Intent(appCtx, BubbleChatActivity::class.java).apply {
                    action = AppShortcutManager.ACTION_SHORTCUT_OPEN_CHAT
                    data = android.net.Uri.parse("wupp://bubble/$notifId")
                    putExtra("open_chat_jid", chatJid)
                    putExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID, activeAccountId)
                }
                val bubbleFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val bubblePendingIntent = PendingIntent.getActivity(
                    appCtx,
                    notifId,
                    bubbleIntent,
                    bubbleFlags
                )
                val bubbleMetadata = NotificationCompat.BubbleMetadata.Builder(
                    bubblePendingIntent,
                    conversationHandle.icon
                )
                    .setDesiredHeight(600)
                    .setAutoExpandBubble(false)
                    .setSuppressNotification(false)
                    .build()
                builder.setBubbleMetadata(bubbleMetadata)
            }

            if (showPreview && entriesSnapshot.isNotEmpty()) {
                val mePerson = Person.Builder().setName(com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)).build()
                val style = NotificationCompat.MessagingStyle(mePerson)
                    .setGroupConversation(state.isGroup)
                if (state.isGroup) {
                    style.setConversationTitle(state.chatTitle)
                }
                entriesSnapshot.forEach { item ->
                    val sender = if (item.isSelf) {
                        null
                    } else if (!state.isGroup && conversationHandle != null) {
                        conversationHandle.person
                    } else {
                        Person.Builder().setName(item.senderName.ifBlank { state.chatTitle }).build()
                    }
                    style.addMessage(item.text, item.timestamp, sender)
                }
                builder.setStyle(style)
            } else {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(fallbackText))
            }

            // Mute (#557): same mute as in the chat menu, synced to WhatsApp.
            val muteAction = if (policy.showMarkReadAction) {
                val muteIntent = Intent(appCtx, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_MUTE
                    data = android.net.Uri.parse("wupp://notif/mute/$notifId")
                    putExtra(NotificationActionReceiver.EXTRA_CHAT_JID, chatJid)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
                }
                val mutePendingIntent = PendingIntent.getBroadcast(
                    appCtx,
                    notifId,
                    muteIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                NotificationCompat.Action.Builder(
                    R.drawable.ic_stat_wupp,
                    appString(R.string.notification_action_mute),
                    mutePendingIntent
                )
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MUTE)
                    .setShowsUserInterface(false)
                    .build()
            } else {
                null
            }

            val replyAction = if (policy.showReplyAction) {
                val remoteInput = RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY_TEXT)
                    .setLabel(appString(R.string.ui_full_screen_media_viewer_reply))
                    .build()
                val replyIntent = Intent(appCtx, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_INLINE_REPLY
                    data = android.net.Uri.parse("wupp://notif/reply/$notifId")
                    putExtra(NotificationActionReceiver.EXTRA_CHAT_JID, chatJid)
                    putExtra(NotificationActionReceiver.EXTRA_MESSAGE_ID, state.lastMessageId)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
                    putExtra(NotificationActionReceiver.EXTRA_IS_GROUP, state.isGroup)
                }
                val mutableFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val replyPendingIntent = PendingIntent.getBroadcast(
                    appCtx,
                    notifId,
                    replyIntent,
                    mutableFlags
                )
                NotificationCompat.Action.Builder(
                    R.drawable.ic_stat_wupp,
                    appString(R.string.ui_full_screen_media_viewer_reply),
                    replyPendingIntent
                )
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(true)
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                    // Replies send in the background, so Android Auto and watches can use it.
                    .setShowsUserInterface(false)
                    .build()
            } else {
                null
            }

            val readAction = if (policy.showMarkReadAction) {
                val readIntent = Intent(appCtx, NotificationActionReceiver::class.java).apply {
                    action = NotificationActionReceiver.ACTION_MARK_READ
                    data = android.net.Uri.parse("wupp://notif/read/$notifId")
                    putExtra(NotificationActionReceiver.EXTRA_CHAT_JID, chatJid)
                    putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
                }
                val readPendingIntent = PendingIntent.getBroadcast(
                    appCtx,
                    notifId,
                    readIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                NotificationCompat.Action.Builder(
                    R.drawable.ic_stat_wupp,
                    appString(R.string.chat_peek_mark_read),
                    readPendingIntent
                )
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    .setShowsUserInterface(false)
                    .build()
            } else {
                null
            }

            // Left to right like WhatsApp: Reply, Mark as read, Mute.
            for (kind in notificationActionOrder(policy)) {
                when (kind) {
                    NotificationActionKind.REPLY -> replyAction
                    NotificationActionKind.MARK_READ -> readAction
                    NotificationActionKind.MUTE -> muteAction
                }?.let { builder.addAction(it) }
            }

            if (!stealthCfg.notifyVibrateEnabled) {
                builder.setVibrate(longArrayOf(0L))
            }

            // #351: the chat's photo as the notification icon (only when previews are shown), so
            // bubble/notification apps can show who it's from.
            if (showPreview && !privateConversation) {
                decodeNotificationAvatar(chatEntity?.avatarPath)?.let { builder.setLargeIcon(it) }
            }

            runCatching { mgr.notify(notifId, builder.build()) }
                .onFailure { Log.w(TAG, "Failed to post message notification: ${it.message}") }
            refreshMessageGroupSummary(mgr)
        }

        private const val MESSAGE_GROUP_KEY = "wupp_messages"
        private const val MESSAGE_SUMMARY_ID = 19_999

        /**
         * Bundles chat notifications under one "N messages from M chats" summary, like the
         * official app (#351). Android only bundles a group once it has a summary. The summary
         * never makes a sound itself; each chat notification still alerts as before.
         */
        private fun refreshMessageGroupSummary(mgr: NotificationManager?) {
            mgr ?: return
            runCatching {
                val children = mgr.activeNotifications.filter {
                    it.id != MESSAGE_SUMMARY_ID &&
                        it.notification.group == MESSAGE_GROUP_KEY &&
                        (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
                }
                val ctx = com.wa.beastclient.core.i18n.AppStrings.localizedContext()
                if (ctx == null || !StealthMatrixManager.config.value.groupMessageNotifications || children.size < 2) {
                    mgr.cancel(MESSAGE_SUMMARY_ID)
                    return@runCatching
                }
                val chatCount = children.size
                val messageCount = notificationThreads.values.sumOf { it.entries.count { e -> !e.isSelf } }
                    .coerceAtLeast(chatCount)
                val summaryText = appString(R.string.notification_summary_messages_from_chats, messageCount, chatCount)
                val openIntent = PendingIntent.getActivity(
                    ctx,
                    MESSAGE_SUMMARY_ID,
                    Intent(ctx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val summary = NotificationCompat.Builder(ctx, MESSAGES_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_wupp)
                    .setContentTitle(summaryText)
                    .setContentText(summaryText)
                    .setSubText(summaryText)
                    .setStyle(NotificationCompat.InboxStyle().setSummaryText(summaryText))
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setGroup(MESSAGE_GROUP_KEY)
                    .setGroupSummary(true)
                    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .setContentIntent(openIntent)
                    .build()
                mgr.notify(MESSAGE_SUMMARY_ID, summary)
            }.onFailure { Log.w(TAG, "Message summary update failed: ${it.message}") }
        }

        /** Small, downscaled copy of a chat photo for a notification icon; null if there is none. */
        private fun decodeNotificationAvatar(path: String?): android.graphics.Bitmap? {
            if (path.isNullOrBlank()) return null
            return runCatching {
                val file = java.io.File(path)
                if (!file.exists() || file.length() <= 0L) return null
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                var sample = 1
                while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 192) sample *= 2
                android.graphics.BitmapFactory.decodeFile(
                    file.absolutePath,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }.getOrNull()
        }

        private fun notificationIdForChat(chatJid: String): Int =
            20_000 + (chatJid.hashCode() and 0x0FFFFFFF)

        @Volatile
        var instance: WaRealtimeService? = null
            private set

        internal fun kotlinEventLaneDiagnosticsLine(): String? =
            instance?.eventLanes?.formatDiagnosticsLine()

        private val companionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _bridgeStatus = MutableStateFlow(BridgeStatus())
        val bridgeStatus: StateFlow<BridgeStatus> = _bridgeStatus.asStateFlow()

        /** What the chat list stores while someone types (shown translated, see typingStatusLabel). */
        const val TYPING_STATE_TYPING = "typing..."
        const val TYPING_STATE_RECORDING = "recording audio..."

        /**
         * How long "typing" stays up with no update. Ends sooner on "paused" or their message.
         * Long enough to ride out gaps between their app's typing updates, short enough that a
         * closed app doesn't leave dots forever.
         */
        const val TYPING_SAFETY_TIMEOUT_MS = 25_000L

        val activeChatJid = MutableStateFlow<String?>(null)
        private val _announceLockedGroups = MutableStateFlow<Set<String>>(emptySet())
        val announceLockedGroups: StateFlow<Set<String>> = _announceLockedGroups.asStateFlow()

        private val _downloadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
        val downloadingMediaIds: StateFlow<Set<String>> = _downloadingMediaIds.asStateFlow()

        private val _failedMediaIds = MutableStateFlow<Map<String, String>>(emptyMap())
        val failedMediaIds: StateFlow<Map<String, String>> = _failedMediaIds.asStateFlow()
        private val lastChatHistoryAnchorMs = ConcurrentHashMap<String, Long>()

        private fun reloadGroupLocks(context: Context) {
            val prefs = AccountManager.getScopedPreferences(context, "wupp_group_locks")
            val saved = prefs.getStringSet("locked_groups", emptySet()) ?: emptySet()
            _announceLockedGroups.value = saved.toSet()
        }

        private fun updateGroupAnnounceLocks(context: Context, updates: Map<String, Boolean>) {
            val next = _announceLockedGroups.value.toMutableSet()
            updates.forEach { (jid, locked) ->
                if (locked) next.add(jid) else next.remove(jid)
            }
            _announceLockedGroups.value = next
            AccountManager.getScopedPreferences(context, "wupp_group_locks")
                .edit()
                .putStringSet("locked_groups", next)
                .apply()
        }

        private fun setGroupAnnounceLocked(context: Context, jid: String, locked: Boolean) {
            updateGroupAnnounceLocks(context, mapOf(jid to locked))
        }

        fun setOfflineMode(context: Context, enabled: Boolean) {
            val appCtx = context.applicationContext
            StealthMatrixManager.init(appCtx)
            StealthMatrixManager.updateConfig { it.copy(offlineMode = enabled) }
            CallStateManager.onConfigChanged(StealthMatrixManager.config.value)
            val svc = instance
            val loggedIn = _bridgeStatus.value.isLoggedIn || runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
            if (enabled) {
                if (loggedIn) {
                    _bridgeStatus.value = _bridgeStatus.value.copy(
                        isLoggedIn = true,
                        connectionState = "OFFLINE_PAUSED"
                    )
                }
                svc?.promoteForeground(appString(R.string.wa_realtime_offline_mode_sync_paused))
                if (svc != null) {
                    runCatching {
                        val intent = Intent(appCtx, WaRealtimeService::class.java).apply {
                            action = ACTION_DISCONNECT
                        }
                        appCtx.startService(intent)
                    }.onFailure {
                        companionScope.launch { runCatching { Whatsbridge.disconnectClient() } }
                    }
                } else {
                    companionScope.launch { runCatching { Whatsbridge.disconnectClient() } }
                }
            } else {
                if (loggedIn) {
                    _bridgeStatus.value = _bridgeStatus.value.copy(
                        isLoggedIn = true,
                        connectionState = "CONNECTING"
                    )
                }
                svc?.promoteForeground(appString(R.string.wa_realtime_reconnecting_real_time_sync))
                runCatching {
                    val intent = Intent(appCtx, WaRealtimeService::class.java).apply {
                        action = ACTION_RECONNECT
                    }
                    if (svc?.isForegroundActive == true) {
                        // Already foreground: a plain start is enough and sets no new deadline.
                        appCtx.startService(intent)
                    } else {
                        ContextCompat.startForegroundService(appCtx, intent)
                    }
                }
            }
        }

        /**
         * Shows the remembered account's stored chats before the engine is up (A9.4). Cheap: one
         * small preferences read. Does nothing once the engine has reported or for an account
         * that was never linked (or was logged out, which clears the remembered identity).
         */
        fun seedStatusFromCache(context: Context) {
            AccountManager.init(context.applicationContext)
            val cached = AccountManager.getActiveAccount().ownJid
            _bridgeStatus.update { current ->
                seedBridgeStatusFromCache(current, cached, StealthMatrixManager.config.value.offlineMode)
            }
        }

        fun ensureStarted(context: Context) {
            // Already running in the foreground: nothing to start. Another
            // startForegroundService() here would only open a new "must call startForeground()"
            // window, which is what kept crashing the app on reopen.
            if (instance?.isForegroundActive == true) return
            runCatching {
                val intent = Intent(context, WaRealtimeService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun onChatOpened(context: Context, chatJid: String) {
            val appCtx = context.applicationContext
            clearNotificationHistory(chatJid)
            runCatching {
                val mgr = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                mgr.cancel(notificationIdForChat(chatJid))
                refreshMessageGroupSummary(mgr)
            }
            companionScope.launch {
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                val chatBeforeRead = dao.getChat(chatJid)
                val unreadBeforeOpen = chatBeforeRead?.unreadCount ?: 0
                val existingDivider = _activeUnreadDivider.value
                if (unreadBeforeOpen > 0) {
                    val recentIncomingIds = dao.getRecentVisibleIncomingIds(
                        chatJid,
                        unreadBeforeOpen.coerceAtMost(500)
                    )
                    _activeUnreadDivider.value = resolveUnreadDividerState(
                        chatJid = chatJid,
                        unreadCount = unreadBeforeOpen,
                        recentVisibleIncomingIdsDesc = recentIncomingIds
                    )
                } else if (existingDivider?.chatJid != chatJid) {
                    _activeUnreadDivider.value = null
                }
                val offline = StealthMatrixManager.config.value.offlineMode
                // Opening a chat clears its count. Read receipts go out per message once each has
                // been on screen (ReadReceiptBatcher, Part A5), not for the last 25 all at once.
                dao.clearLocalUnread(chatJid)
                if (!offline && runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                    if (chatJid.endsWith("@newsletter")) {
                        runCatching {
                            Whatsbridge.fetchNewsletterMessages(chatJid)
                        }
                    } else if (chatJid.endsWith("@g.us")) {
                        runCatching {
                            Whatsbridge::class.java
                                .getMethod("fetchGroupLockState", String::class.java)
                                .invoke(null, chatJid)
                        }
                        val minTs = System.currentTimeMillis() - 30L * 86_400_000L
                        val blankMsg = dao.getLatestBlankSenderGroupMessage(chatJid, minTs)
                        if (blankMsg != null) {
                            val newer = dao.getNextNewerMessage(chatJid, blankMsg.timestamp)
                            val anchorId = newer?.id ?: blankMsg.id
                            val anchorFromMe = newer?.isFromMe ?: blankMsg.isFromMe
                            val anchorTs = newer?.timestamp ?: (blankMsg.timestamp + 2000L)
                            runCatching {
                                Whatsbridge.requestGroupHistoryBackfill(chatJid, anchorId, anchorFromMe, anchorTs)
                            }.onFailure {
                                Log.w(TAG, "requestGroupHistoryBackfill failed for $chatJid: ${it.message}")
                            }
                        }
                    }
                    val missingMedia = dao.getUndownloadedMediaMessages(chatJid, limit = 25)
                        .sortedBy { if (it.msgType == "PTT" || it.msgType == "AUDIO") 0 else 1 }
                    for (msg in missingMedia) {
                        if (StealthMatrixManager.isAutoDownloadAllowed(appCtx, msg.msgType, msg.mimeType, chatJid = chatJid)) {
                            requestMediaDownload(appCtx, msg, userInitiated = false)
                            delay(120L)
                        }
                    }
                }
            }
        }

        fun resolveParticipantNamesJson(jidsCsv: String): String {
            if (jidsCsv.isBlank()) return "{}"
            return runCatching { Whatsbridge.resolveParticipantNamesJson(jidsCsv) }
                .getOrDefault("{}")
        }

        private val presenceSubscribedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
        /** Last real send per contact. Survives reconnects so a shaky network can't repeat it fast. */
        private val presenceLastSentAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

        /**
         * Asks WhatsApp to push online / last-seen updates for a 1:1 chat. Only called when the
         * user opens that chat; nothing on Home or in the background asks for it. WhatsApp only
         * sends presence for contacts a client has subscribed to, so without this the chat header
         * never shows "online" or "last seen" (#289). Throttled to once per contact per 10 minutes.
         * The cache is cleared on reconnect because the server forgets subscriptions then, but a
         * repeat is still held back for at least a minute.
         */
        fun subscribePresenceForChat(jid: String, ownJid: String = "") {
            val trimmed = jid.trim()
            val server = trimmed.substringAfter("@", "")
            val clean = if (server.isBlank()) trimmed else "${trimmed.substringBefore("@").substringBefore(":")}@$server"
            if (!isPresenceSubscribable(clean, ownJid)) return
            if (StealthMatrixManager.config.value.offlineMode) return
            // Ghost Mode shows you as offline, and WhatsApp doesn't send presence to an offline
            // client (#789), so this would be a request with no answer.
            if (StealthMatrixManager.config.value.ghostPresence) return
            if (!AppVisibilityTracker.isAnyScreenVisible) return
            val now = SystemClock.elapsedRealtime()
            val last = presenceSubscribedAt[clean]
            if (last != null && now - last < PRESENCE_RESUBSCRIBE_MS) return
            val lastSent = presenceLastSentAt[clean]
            if (lastSent != null && now - lastSent < PRESENCE_MIN_GAP_MS) return
            presenceSubscribedAt[clean] = now
            presenceLastSentAt[clean] = now
            if (presenceLastSentAt.size > 500) {
                presenceLastSentAt.entries.removeIf { now - it.value > PRESENCE_RESUBSCRIBE_MS }
            }
            companionScope.launch {
                runCatching { Whatsbridge.subscribeContactPresence(clean) }
                    .onFailure {
                        presenceSubscribedAt.remove(clean)
                        Log.w(TAG, "subscribePresenceForChat failed for $clean: ${it.message}")
                    }
            }
        }

        internal fun clearPresenceSubscriptions() = presenceSubscribedAt.clear()

        enum class OlderMessagesResult { REQUESTED, COOLDOWN, NOTHING_TO_ANCHOR, OFFLINE, FAILED }

        private val olderMessagesRequestedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
        @Volatile private var lastOlderMessagesRequestAt = 0L

        /**
         * "Load older messages" (#428): asks our own phone for the messages before the oldest one
         * we have, the same request WhatsApp Web sends. Runs on a tap, or once when you scroll to
         * the top of a chat (Part A5). Held back to one per chat every 30 seconds and one overall
         * every 5 seconds, so repeated taps or scrolls send nothing.
         */
        suspend fun requestOlderMessages(context: Context, chatJid: String): OlderMessagesResult = withContext(Dispatchers.IO) {
            val clean = chatJid.trim()
            if (clean.isBlank() || clean.endsWith("@newsletter") || clean.endsWith("@broadcast")) {
                return@withContext OlderMessagesResult.NOTHING_TO_ANCHOR
            }
            if (StealthMatrixManager.config.value.offlineMode ||
                !runCatching { Whatsbridge.isConnected() }.getOrDefault(false)
            ) {
                return@withContext OlderMessagesResult.OFFLINE
            }
            val now = SystemClock.elapsedRealtime()
            if (olderMessagesOnCooldown(now, olderMessagesRequestedAt[clean], lastOlderMessagesRequestAt)) {
                return@withContext OlderMessagesResult.COOLDOWN
            }
            val oldest = WaUiDatabase.getInstance(context).waDao().getOldestServerMessage(clean)
                ?: return@withContext OlderMessagesResult.NOTHING_TO_ANCHOR
            olderMessagesRequestedAt[clean] = now
            lastOlderMessagesRequestAt = now
            runCatching {
                Whatsbridge.requestOlderMessages(clean, oldest.id, oldest.isFromMe, oldest.timestamp, OLDER_MESSAGES_BATCH)
            }.fold(
                onSuccess = { OlderMessagesResult.REQUESTED },
                onFailure = {
                    Log.w(TAG, "requestOlderMessages failed for $clean: ${it.message}")
                    OlderMessagesResult.FAILED
                }
            )
        }

        private const val OLDER_MESSAGES_BATCH = 50

        private const val PRESENCE_RESUBSCRIBE_MS = 10 * 60_000L
        private const val PRESENCE_MIN_GAP_MS = 60_000L

        fun requestAvatarIfNeeded(jid: String) {
            val clean = jid.trim()
            if (clean.isBlank() || clean == "status@broadcast" || clean.endsWith("@broadcast")) return
            val svc = instance
            if (svc != null) {
                svc.requestSingleAvatarIfNeeded(clean)
            } else if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                companionScope.launch {
                    runCatching { Whatsbridge.syncContactsAndAvatars(clean) }
                }
            }
        }

        fun requestFullProfilePicture(jid: String) {
            if (jid.isBlank()) return
            companionScope.launch {
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return@launch
                runCatching {
                    Whatsbridge::class.java
                        .getMethod("fetchFullProfilePicture", String::class.java)
                        .invoke(null, jid)
                }.onFailure {
                    Log.w(TAG, "requestFullProfilePicture failed for $jid: ${it.message}")
                }
            }
        }

        fun syncAutoDownloadPolicy(context: Context) {
            val appCtx = context.applicationContext
            val mask = StealthMatrixManager.activeAutoDownloadMask(appCtx)
            val allowPhoto = (mask and StealthMatrixManager.MEDIA_PHOTO) != 0
            val allowAudio = (mask and StealthMatrixManager.MEDIA_AUDIO) != 0
            val allowVideo = (mask and StealthMatrixManager.MEDIA_VIDEO) != 0
            val allowDoc = (mask and StealthMatrixManager.MEDIA_DOCUMENT) != 0
            runCatching {
                Whatsbridge.setAutoDownloadPolicy(
                    allowPhoto, allowAudio, allowVideo, allowDoc,
                    allowVoiceNotes = StealthMatrixManager.config.value.autoDownloadEnabled
                )
                Whatsbridge.setPerChatAutoDownloadJson(StealthMatrixManager.getPerChatAutoDownloadJson())
            }.onFailure {
                Log.w(TAG, "syncAutoDownloadPolicy failed: ${it.message}")
            }
        }

        private val downloadingStartedAtMs = ConcurrentHashMap<String, Long>()
        private val markOpenedAfterDownloadIds = ConcurrentHashMap.newKeySet<String>()

        internal fun isViewOnceStubWithoutKeys(msg: ChatMessage): Boolean =
            msg.msgType == "VIEW_ONCE_STUB" ||
                msg.msgType == "VIEW_ONCE_STRIPPED" ||
                msg.mimeType.equals("application/x-view-once-stub", ignoreCase = true)

        /**
         * View-once media can always be downloaded locally when keys exist without sending an
         * automatic played/read receipt; the user decides when to mark it as seen.
         */
        internal fun isViewOnceDownloadAllowed(isAndroidCompanion: Boolean): Boolean =
            isAndroidCompanion

        internal fun isViewOnceBlockedDownload(
            msg: ChatMessage,
            userInitiated: Boolean = false,
            viewOnceDownloadAllowed: Boolean = isViewOnceDownloadAllowed(_bridgeStatus.value.isAndroidCompanion)
        ): Boolean =
            (msg.isViewOnce && !viewOnceDownloadAllowed) ||
            (msg.isViewOnce && msg.viewOnceState == "STRIPPED") ||
                (msg.msgType == "VIEW_ONCE_STRIPPED" && msg.viewOnceState == "STRIPPED") ||
                (!userInitiated && isViewOnceStubWithoutKeys(msg))

        fun downloadViewOnce(context: Context, msg: ChatMessage) {
            if (msg.id.isBlank() || !msg.isViewOnce) return
            requestMediaDownload(context, msg, userInitiated = true)
        }

        fun downloadViewOnceAndMarkOpened(context: Context, msg: ChatMessage) {
            if (msg.id.isBlank() || !msg.isViewOnce) return
            if (!isViewOnceDownloadAllowed(_bridgeStatus.value.isAndroidCompanion)) return
            markOpenedAfterDownloadIds.add(msg.id)
            requestMediaDownload(context, msg, userInitiated = true)
        }

        internal suspend fun exportIncomingMediaToGalleryIfEligible(
            context: Context,
            msg: MessageEntity,
            localPath: String,
            mediaType: String,
            mimeType: String,
            isHistorical: Boolean,
            isFromMe: Boolean
        ) {
            if (isFromMe || msg.chatJid.endsWith("@newsletter")) return
            // Statuses are kept in Wupp's own Media Vault, never copied to the phone gallery (#403).
            if (msg.chatJid == "status@broadcast" || msg.chatJid.endsWith("@broadcast")) return
            // Stickers are image/webp but never belong in the phone gallery (#245, #368, #403).
            // Some arrive typed as images, so the WebP / Lottie file type counts as a sticker too.
            if (isStickerMedia(msg.msgType, mediaType) ||
                mimeType.equals("image/webp", ignoreCase = true) ||
                msg.mimeType.equals("image/webp", ignoreCase = true) ||
                mimeType.equals("application/was", ignoreCase = true)
            ) return
            val isImageOrVideo = mediaType == "IMAGE" || mediaType == "VIDEO" ||
                msg.msgType == "IMAGE" || msg.msgType == "VIDEO" ||
                mimeType.startsWith("image/", ignoreCase = true) ||
                mimeType.startsWith("video/", ignoreCase = true)
            if (!isImageOrVideo) return

            if (!msg.isViewOnce) {
                if (isHistorical) return
                if (!StealthMatrixManager.shouldShowChatMediaInGallery(msg.chatJid, msg.senderJid)) return
            }

            val vaultFile = File(localPath)
            if (!vaultFile.exists() || vaultFile.length() <= 0L) return
            val galleryPrefs = AccountManager.getScopedPreferences(context.applicationContext, "wupp_gallery_exported")
            val exportKey = "exp_${msg.id}"
            if (galleryPrefs.getBoolean(exportKey, false)) return

            val resolvedMime = mimeType.ifBlank { msg.mimeType }.ifBlank {
                if (msg.msgType == "VIDEO" || mediaType == "VIDEO") "video/mp4" else "image/jpeg"
            }
            val ext = if (resolvedMime.startsWith("video/", ignoreCase = true)) "mp4" else "jpg"
            val prefix = if (msg.isViewOnce) "WA_ViewOnce" else "Wupp"
            val displayName = "${prefix}_${msg.id.take(12)}.$ext"
            EagerMediaVault.exportToGallery(context.applicationContext, vaultFile, displayName, resolvedMime)
                .onSuccess {
                    galleryPrefs.edit().putBoolean(exportKey, true).apply()
                }
        }

        /** Download id of a sticker's sound; must match the bridge's `STICKER_SOUND_SUFFIX`. */
        internal const val STICKER_SOUND_SUFFIX = "__sound"
        private const val STICKER_SOUND_REQUEST_TIMEOUT_MS = 30_000L
        private const val MAX_STICKER_SOUND_PATHS = 300

        internal fun stickerSoundId(stickerId: String): String = stickerId + STICKER_SOUND_SUFFIX

        internal fun isStickerSoundId(id: String): Boolean =
            id.length > STICKER_SOUND_SUFFIX.length && id.endsWith(STICKER_SOUND_SUFFIX)

        /** Downloaded sticker sounds this session, by sticker message id. */
        private val _stickerSoundPaths = MutableStateFlow<Map<String, String>>(emptyMap())
        val stickerSoundPaths: StateFlow<Map<String, String>> = _stickerSoundPaths.asStateFlow()

        internal fun rememberStickerSoundPath(stickerId: String, path: String) {
            val current = _stickerSoundPaths.value
            val trimmed = if (current.size >= MAX_STICKER_SOUND_PATHS) {
                current.entries.drop(current.size - MAX_STICKER_SOUND_PATHS + 1).associate { it.key to it.value }
            } else {
                current
            }
            _stickerSoundPaths.value = trimmed + (stickerId to path)
            instance?.applicationContext?.let { appCtx ->
                if (path.isNotBlank() && File(path).let { it.exists() && it.length() > 0L }) {
                    StickerFavoritesStore.getInstance(appCtx).attachSoundByMessageId(
                        messageId = stickerId,
                        sourceSoundPath = path,
                        soundMimeType = com.wa.beastclient.data.media.inferStickerAudioMimeType(path)
                    )
                }
            }
        }

        internal fun clearStickerSoundPaths() {
            _stickerSoundPaths.value = emptyMap()
        }

        /**
         * Fetches a sticker's sound when the user taps its speaker (#403). Only ever user-started,
         * one sticker at a time, like the official app. If the file is already on the phone the
         * bridge answers straight away without any server traffic.
         */
        fun requestStickerSoundDownload(context: Context, msg: ChatMessage) {
            if (msg.id.isBlank() || msg.msgType != "STICKER" || msg.durationSec <= 0) return
            val soundId = stickerSoundId(msg.id)
            val nowMs = System.currentTimeMillis()
            val startedAt = downloadingStartedAtMs[soundId]
            if (_downloadingMediaIds.value.contains(soundId) &&
                startedAt != null && nowMs - startedAt < STICKER_SOUND_REQUEST_TIMEOUT_MS
            ) return
            if (StealthMatrixManager.config.value.offlineMode) {
                _failedMediaIds.value = _failedMediaIds.value +
                    (soundId to appString(R.string.wa_realtime_offline_go_live_to_download))
                return
            }
            downloadingStartedAtMs[soundId] = nowMs
            _downloadingMediaIds.value = _downloadingMediaIds.value + soundId
            _failedMediaIds.value = _failedMediaIds.value - soundId
            companionScope.launch {
                val sent = runCatching {
                    Whatsbridge.requestMediaDownload(msg.chatJid, msg.senderJid, soundId, msg.timestamp)
                }
                if (sent.isFailure) {
                    Log.w(TAG, "sticker sound request failed for ${msg.id}: ${sent.exceptionOrNull()?.message}")
                }
                if (sent.isSuccess) delay(STICKER_SOUND_REQUEST_TIMEOUT_MS)
                if (_downloadingMediaIds.value.contains(soundId) && !_stickerSoundPaths.value.containsKey(msg.id)) {
                    downloadingStartedAtMs.remove(soundId)
                    _downloadingMediaIds.value = _downloadingMediaIds.value - soundId
                    _failedMediaIds.value = _failedMediaIds.value + (soundId to "Tap to retry")
                }
            }
        }

        fun requestMediaDownload(context: Context, msg: ChatMessage, userInitiated: Boolean = true) {
            if (msg.id.isBlank()) return
            if (isViewOnceBlockedDownload(msg, userInitiated = userInitiated)) return
            val nowMs = System.currentTimeMillis()
            val alreadyDownloading = _downloadingMediaIds.value.contains(msg.id)
            val elapsedMs = downloadingStartedAtMs[msg.id]?.let { nowMs - it } ?: Long.MAX_VALUE
            if (!shouldAllowMediaDownloadRequest(alreadyDownloading, userInitiated, elapsedMs)) return
            if (!userInitiated && _failedMediaIds.value.containsKey(msg.id)) return
            if (!userInitiated && !msg.isViewOnce &&
                !StealthMatrixManager.isAutoDownloadAllowed(context, msg.msgType, msg.mimeType, chatJid = msg.chatJid)
            ) return

            val appCtx = context.applicationContext
            downloadingStartedAtMs[msg.id] = nowMs
            _downloadingMediaIds.value = _downloadingMediaIds.value + msg.id
            if (userInitiated) {
                _failedMediaIds.value = _failedMediaIds.value - msg.id
            }
            companionScope.launch {
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                val existingMsg = dao.getMessage(msg.id)
                val existingLocal = existingMsg?.localMediaPath
                if (!existingLocal.isNullOrBlank() && File(existingLocal).let { it.exists() && it.length() > 0L }) {
                    downloadingStartedAtMs.remove(msg.id)
                    _downloadingMediaIds.value = _downloadingMediaIds.value - msg.id
                    _failedMediaIds.value = _failedMediaIds.value - msg.id
                    if (existingMsg.isViewOnce) {
                        exportIncomingMediaToGalleryIfEligible(
                            context = appCtx,
                            msg = existingMsg,
                            localPath = existingLocal,
                            mediaType = existingMsg.msgType,
                            mimeType = existingMsg.mimeType,
                            isHistorical = false,
                            isFromMe = existingMsg.isFromMe
                        )
                        if (markOpenedAfterDownloadIds.remove(msg.id)) {
                            markViewOnceOpened(appCtx, existingMsg)
                        }
                    }
                    return@launch
                }
                if (StealthMatrixManager.config.value.offlineMode) {
                    markOpenedAfterDownloadIds.remove(msg.id)
                    downloadingStartedAtMs.remove(msg.id)
                    _downloadingMediaIds.value = _downloadingMediaIds.value - msg.id
                    if (userInitiated) {
                        _failedMediaIds.value = _failedMediaIds.value + (msg.id to appString(R.string.wa_realtime_offline_go_live_to_download))
                    }
                    return@launch
                }
                if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                    markOpenedAfterDownloadIds.remove(msg.id)
                    downloadingStartedAtMs.remove(msg.id)
                    _downloadingMediaIds.value = _downloadingMediaIds.value - msg.id
                    return@launch
                }
                runCatching {
                    val hasCached = runCatching { Whatsbridge.hasCachedMediaMeta(msg.id) }.getOrDefault(false)
                    if (hasCached) {
                        Whatsbridge.requestMediaDownload(msg.chatJid, msg.senderJid, msg.id, msg.timestamp)
                        delay(25_000L)
                    } else {
                        triggerMediaDownloadWithAnchor(dao, msg)
                        delay(30_000L)
                    }
                    // The bridge may still be on it: a failed download asks the sender's phone to
                    // upload it again, which can take a minute. Keep the spinner while it works,
                    // instead of showing a Retry that can't do anything yet.
                    val giveUpAtMs = nowMs + MEDIA_DOWNLOAD_MAX_WAIT_MS
                    while (System.currentTimeMillis() < giveUpAtMs &&
                        _downloadingMediaIds.value.contains(msg.id) &&
                        downloadingStartedAtMs[msg.id] == nowMs &&
                        dao.getMessageCapped(msg.id)?.localMediaPath.isNullOrBlank() &&
                        runCatching { Whatsbridge.isMediaDownloadInFlight(msg.id) }.getOrDefault(false)
                    ) {
                        delay(2_000L)
                    }
                    // Only the file path and view-once state are read here, so the capped row is enough.
                    val refreshed = dao.getMessageCapped(msg.id)
                    if (refreshed?.localMediaPath.isNullOrBlank() &&
                        _downloadingMediaIds.value.contains(msg.id) &&
                        downloadingStartedAtMs[msg.id] == nowMs
                    ) {
                        markOpenedAfterDownloadIds.remove(msg.id)
                        downloadingStartedAtMs.remove(msg.id)
                        _downloadingMediaIds.value = _downloadingMediaIds.value - msg.id
                        if (refreshed?.viewOnceState != "STRIPPED") {
                            val failMsg = if (isViewOnceStubWithoutKeys(msg)) {
                                appString(R.string.wa_realtime_whatsapp_withheld_keys_on_primary_phone)
                            } else {
                                "Tap to retry"
                            }
                            _failedMediaIds.value = _failedMediaIds.value + (msg.id to failMsg)
                            com.wa.beastclient.core.logging.AppLogManager.log(
                                "WARN", TAG, "Media download timed out (${msg.msgType}) ${msg.id}"
                            )
                        }
                    }
                }.onFailure {
                    markOpenedAfterDownloadIds.remove(msg.id)
                    downloadingStartedAtMs.remove(msg.id)
                    _downloadingMediaIds.value = _downloadingMediaIds.value - msg.id
                    _failedMediaIds.value = _failedMediaIds.value + (msg.id to (it.message ?: appString(R.string.wa_realtime_download_failed)))
                    Log.w(TAG, "requestMediaDownload failed for ${msg.id}: ${it.message}")
                }
            }
        }

        fun requestStatusMediaDownload(context: Context, status: StatusEntity, userInitiated: Boolean = true) {
            if (status.id.isBlank()) return
            val upperType = status.msgType.uppercase()
            val isMedia = upperType in setOf("IMAGE", "VIDEO", "AUDIO", "PTT") ||
                status.mimeType.startsWith("image/", ignoreCase = true) ||
                status.mimeType.startsWith("video/", ignoreCase = true) ||
                status.mimeType.startsWith("audio/", ignoreCase = true)
            if (!isMedia) return
            if (_downloadingMediaIds.value.contains(status.id)) return
            if (!userInitiated && _failedMediaIds.value.containsKey(status.id)) return

            val appCtx = context.applicationContext
            _downloadingMediaIds.value = _downloadingMediaIds.value + status.id
            if (userInitiated) {
                _failedMediaIds.value = _failedMediaIds.value - status.id
            }
            companionScope.launch {
                if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                    _downloadingMediaIds.value = _downloadingMediaIds.value - status.id
                    return@launch
                }
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                runCatching {
                    val hasCached = runCatching { Whatsbridge.hasCachedMediaMeta(status.id) }.getOrDefault(false)
                    Whatsbridge.requestMediaDownload("status@broadcast", status.senderJid, status.id, status.timestamp)
                    delay(if (hasCached) 15_000L else 25_000L)
                    val refreshed = dao.getStatusById(status.id)
                    if (refreshed?.localMediaPath.isNullOrBlank() && _downloadingMediaIds.value.contains(status.id)) {
                        _downloadingMediaIds.value = _downloadingMediaIds.value - status.id
                        _failedMediaIds.value = _failedMediaIds.value + (status.id to "Tap to retry")
                    }
                }.onFailure {
                    _downloadingMediaIds.value = _downloadingMediaIds.value - status.id
                    _failedMediaIds.value = _failedMediaIds.value + (status.id to (it.message ?: appString(R.string.wa_realtime_download_failed)))
                    Log.w(TAG, "requestStatusMediaDownload failed for ${status.id}: ${it.message}")
                }
            }
        }

        private suspend fun triggerMediaDownloadWithAnchor(dao: WaDao, msg: ChatMessage) {
            val now = System.currentTimeMillis()
            if (lastChatHistoryAnchorMs.size > 256) {
                lastChatHistoryAnchorMs.entries.removeIf { now - it.value >= 300_000L }
            }
            val prevAnchor = lastChatHistoryAnchorMs[msg.chatJid] ?: 0L
            if (now - prevAnchor >= 28_000L) {
                val newer = dao.getNextNewerMessage(msg.chatJid, msg.timestamp)
                if (newer != null) {
                    var shouldDispatchAnchor = false
                    lastChatHistoryAnchorMs.compute(msg.chatJid) { _, existing ->
                        if (existing == null || now - existing >= 28_000L) {
                            shouldDispatchAnchor = true
                            now
                        } else {
                            existing
                        }
                    }
                    if (shouldDispatchAnchor) {
                        Whatsbridge.requestMediaDownload(newer.chatJid, newer.senderJid, newer.id, newer.timestamp)
                    }
                }
            }
            Whatsbridge.requestMediaDownload(msg.chatJid, msg.senderJid, msg.id, msg.timestamp)
        }

        /**
         * Asks for a linking code; [PairCodeError] says why there is none. The engine stops when its
         * QR codes run out, so it is started again first when needed (#818).
         */
        suspend fun pairWithPhoneNumber(phoneDigits: String): Result<String> = withContext(Dispatchers.IO) {
            pairCodeMutex.withLock {
                val first = runCatching { Whatsbridge.pairWithPhoneNumber(phoneDigits) }
                val stopped = first.isFailure &&
                    PairCodeError.of(first.exceptionOrNull()) == PairCodeError.PAIR_ENGINE_STOPPED
                val service = instance
                if (!stopped || service == null) return@withLock first
                bridgeLifecycleMutex.withLock {
                    service.reinitBridgeLocked(wipeSessionFiles = _bridgeStatus.value.connectionState == "LOGGED_OUT")
                }
                runCatching { Whatsbridge.pairWithPhoneNumber(phoneDigits) }
            }
        }

        suspend fun setGhostPresence(enabled: Boolean) = withContext(Dispatchers.IO) {
            StealthMatrixManager.updateConfig { it.copy(ghostPresence = enabled) }
            runCatching { Whatsbridge.setGhostPresence(effectiveGhostPresence(enabled, AppVisibilityTracker.isAnyScreenVisible)) }
        }

        private var presenceVisibilityJob: kotlinx.coroutines.Job? = null

        /**
         * Shows the account online only while a Wupp screen is open (#119). Before this, the
         * sync service kept the socket alive in the background and the account stayed "online"
         * until the app was force-stopped. Going away waits a few seconds so quick app switches
         * don't flicker; coming back is immediate.
         */
        fun onAppVisibilityChanged(visible: Boolean) {
            presenceVisibilityJob?.cancel()
            presenceVisibilityJob = companionScope.launch {
                if (!visible) kotlinx.coroutines.delay(APP_AWAY_PRESENCE_DELAY_MS)
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return@launch
                val ghost = effectiveGhostPresence(StealthMatrixManager.config.value.ghostPresence, visible)
                runCatching { Whatsbridge.setGhostPresence(ghost) }
            }
        }

        private const val APP_AWAY_PRESENCE_DELAY_MS = 5_000L

        suspend fun sendTextMessage(
            context: Context,
            chatJid: String,
            text: String,
            quoted: MessageEntity?,
            ghostMentionEveryone: Boolean,
            requireLinkedSession: Boolean = false,
            allowUnsavedColdStart: Boolean = false,
            explicitMentionsCsv: String = "",
            linkPreview: LinkPreviewData? = null,
            /** Forward count, or [Whatsbridge.NOT_FORWARDED] for a new message. */
            forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
            /**
             * Part A4.5: the id to send it under, chosen and saved by the caller beforehand so a
             * second try after a crash can't send a second copy. Blank: a new one.
             */
            messageId: String = "",
            /** Part A4.6: one of several copies (a forward or multi-send), paced by the outbox. */
            fanOut: Boolean = false
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            val startedAtMs = SystemClock.elapsedRealtime()
            runCatching {
                val dao = WaUiDatabase.getInstance(context).waDao()
                requireLinkedForOutbound(requireLinkedSession, R.string.wa_realtime_open_wupp_and_reconnect_before_replying)
                val effectiveChatJid = resolveCanonicalOutboundChatJid(context, dao, chatJid)
                val aliases = findKnownAliasesFor(context, effectiveChatJid)
                if (!allowUnsavedColdStart &&
                    !StealthMatrixManager.canInitiateOutboundMessage(
                        dao = dao,
                        chatJid = effectiveChatJid,
                        ownJid = _bridgeStatus.value.ownJid,
                        context = context,
                        aliasJids = aliases
                    )
                ) {
                    error("ERROR_463_GUARD: First message to unsaved contact blocked to protect companion Error 463 ban. Confirm cold-start send first.")
                }

                val privacy = StealthMatrixManager.getEffectivePrivacy(dao, effectiveChatJid)
                val mentionSet = linkedSetOf<String>()
                explicitMentionsCsv.split(',').forEach { m ->
                    val cleanM = m.trim()
                    if (cleanM.isNotBlank()) mentionSet.add(cleanM)
                }
                val ownUser = _bridgeStatus.value.ownJid.substringBefore("@").substringBefore(":")
                val ownLidUser = _bridgeStatus.value.ownLid.substringBefore("@").substringBefore(":")
                // #766: "@all" in a group is WhatsApp's own mention-all. The group's JID in the
                // mentions tells the bridge to send it that way. Over 32 people it's for admins.
                val isGroupChat = effectiveChatJid.endsWith("@g.us")
                val realMentionAll = isGroupChat && textHasMentionAll(text) && runCatching {
                    val saved = dao.getGroupMembersOnce(effectiveChatJid)
                    val selfAdmin = saved.any { m ->
                        (m.isAdmin || m.isSuperAdmin) &&
                            (isOwnUser(m.memberJid, ownUser, ownLidUser) || isOwnUser(m.phoneJid, ownUser, ownLidUser))
                    }
                    canMentionAll(saved.size, selfAdmin)
                }.getOrDefault(true)
                if (realMentionAll) mentionSet.add(effectiveChatJid)
                // Wupp's silent @everyone lists each member instead; not needed on top of @all.
                val mentionEveryone = ghostMentionEveryone && isGroupChat && !realMentionAll
                if (mentionEveryone) {
                    runCatching {
                        // Part A4.1: the bubble never waits on WhatsApp. Members come from Room
                        // (Part A3.11), or from who has written here when none are saved yet; the
                        // saved list is refreshed after the message is queued.
                        val saved = dao.getGroupMembersOnce(effectiveChatJid).map { it.displayJid() }
                        val members = saved.ifEmpty { dao.getDistinctSenders(effectiveChatJid) }
                        for (member in members) {
                            val participant = member.trim()
                            val participantUser = participant.substringBefore("@").substringBefore(":")
                            if (participant.isNotBlank() &&
                                !participant.endsWith("@g.us", ignoreCase = true) &&
                                (ownUser.isBlank() || participantUser != ownUser) &&
                                (ownLidUser.isBlank() || participantUser != ownLidUser)
                            ) {
                                mentionSet.add(participant)
                            }
                        }
                    }
                }
                val mentionsCsv = mentionSet.joinToString(",")

                val ownJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" }
                val entity = MessageEntity(
                    id = messageId.ifBlank { MessageOutbox.newMessageId() },
                    chatJid = effectiveChatJid,
                    senderJid = ownJid,
                    senderName = "You",
                    isFromMe = true,
                    timestamp = System.currentTimeMillis(),
                    body = text,
                    msgType = "TEXT",
                    quotedId = quoted?.id,
                    quotedSender = quoted?.senderName ?: quoted?.senderJid,
                    quotedBody = quoted?.body?.ifBlank { WaDao.previewTextFor(quoted) },
                    quotedType = quoted?.msgType.orEmpty(),
                    mentionsCsv = mentionsCsv,
                    isForwarded = forwardingScore >= 0,
                    forwardingScore = forwardingScore.coerceAtLeast(0)
                ).withLinkPreview(context, linkPreview)
                SoundPoolManager.playSend()
                val stored = MessageOutbox.submit(
                    context = context,
                    message = entity,
                    startedAtMs = startedAtMs,
                    send = OutboxSend.Text(
                        chatJid = effectiveChatJid,
                        text = text,
                        quotedId = quoted?.id.orEmpty(),
                        quotedSender = quoted?.senderJid.orEmpty(),
                        quotedBody = quoted?.body.orEmpty(),
                        mentionsCsv = mentionsCsv,
                        ghostTyping = !privacy.sendChatPresence,
                        linkPreviewJson = linkPreview?.toBridgeJson().orEmpty(),
                        forwardingScore = forwardingScore,
                        fanOut = fanOut
                    )
                )
                if (mentionEveryone) {
                    val appCtx = context.applicationContext
                    companionScope.launch { GroupMemberSync.refreshIfNeeded(appCtx, effectiveChatJid) }
                }
                stored
            }
        }

        /**
         * A message can wait for a connection, but not for an account: with nothing linked there
         * is no one to send it as. [required] is set by notification replies, which say so.
         */
        private fun requireLinkedForOutbound(required: Boolean, messageRes: Int) {
            if (required && !runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                error(appString(messageRes))
            }
        }

        /** Sends a poll (#443). [options] must hold 2 to 12 different, non-blank names. */
        suspend fun sendPoll(
            context: Context,
            chatJid: String,
            question: String,
            options: List<String>,
            multipleAnswers: Boolean
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val cleanOptions = options.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                require(question.isNotBlank() && cleanOptions.size in 2..12) { "Invalid poll" }
                val dao = WaUiDatabase.getInstance(context).waDao()
                val effectiveChatJid = resolveCanonicalOutboundChatJid(context, dao, chatJid)
                val aliases = findKnownAliasesFor(context, effectiveChatJid)
                if (!StealthMatrixManager.canInitiateOutboundMessage(
                        dao = dao,
                        chatJid = effectiveChatJid,
                        ownJid = _bridgeStatus.value.ownJid,
                        context = context,
                        aliasJids = aliases
                    )
                ) {
                    error("ERROR_463_GUARD: First message to unsaved contact blocked to protect companion Error 463 ban. Confirm cold-start send first.")
                }
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    error(appString(R.string.wa_realtime_open_wupp_and_reconnect_before_replying))
                }
                markChatReadBeforeOutboundReplyIfNeeded(dao, effectiveChatJid)
                val optionsJson = JSONArray(cleanOptions).toString()
                val stanzaId = Whatsbridge.sendPoll(effectiveChatJid, question.trim(), optionsJson, multipleAnswers)
                if (stanzaId.isBlank()) error("send poll failed")
                val selectable = if (multipleAnswers) cleanOptions.size else 1
                dao.upsertPoll(PollEntity(stanzaId, effectiveChatJid, optionsJson, selectable))
                val entity = MessageEntity(
                    id = stanzaId,
                    chatJid = effectiveChatJid,
                    senderJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" },
                    senderName = "You",
                    isFromMe = true,
                    timestamp = System.currentTimeMillis(),
                    body = question.trim(),
                    msgType = "POLL",
                    deliveryStatus = if (runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) "SENT" else "LOCAL_SENT"
                )
                dao.upsertIncomingMessageAndRefreshChat(
                    message = entity,
                    chatNameHint = "",
                    isGroup = effectiveChatJid.endsWith("@g.us"),
                    incrementUnread = false
                )
                SoundPoolManager.playSend()
                entity
            }
        }

        /**
         * Votes on a poll (#443), or takes the vote back when [options] is empty. The new choice
         * shows right away; the bridge also reports it back as a normal vote event.
         */
        suspend fun votePoll(context: Context, pollId: String, options: List<String>): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    ensureOnlineForOutbound()
                    if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        error(appString(R.string.wa_realtime_open_wupp_and_reconnect_before_replying))
                    }
                    Whatsbridge.votePoll(pollId, JSONArray(options).toString())
                    WaUiDatabase.getInstance(context).waDao().applyPollVote(
                        PollVoteEntity(
                            pollId = pollId,
                            voter = PollVoteEntity.ME,
                            voterJid = _bridgeStatus.value.ownJid,
                            optionsJson = JSONArray(options).toString(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    Unit
                }
            }

        /** Looks someone up by WhatsApp @username (#98). See [Whatsbridge.findByUsername]. */
        suspend fun findByUsername(username: String, key: String): Result<JSONObject> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    error(appString(R.string.wa_realtime_open_wupp_and_reconnect_before_replying))
                }
                JSONObject(Whatsbridge.findByUsername(username, key))
            }
        }

        suspend fun sendContactMessage(
            context: Context,
            chatJid: String,
            displayName: String,
            phoneNumber: String,
            vcard: String,
            quoted: MessageEntity? = null,
            requireLinkedSession: Boolean = false,
            allowUnsavedColdStart: Boolean = false,
            /** Forward count, or [Whatsbridge.NOT_FORWARDED] for a new message. */
            forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
            /** Part A4.6: one of several copies (a forward or multi-send), paced by the outbox. */
            fanOut: Boolean = false
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            runCatching {
                val dao = WaUiDatabase.getInstance(context).waDao()
                requireLinkedForOutbound(requireLinkedSession, R.string.wa_realtime_open_wupp_and_reconnect_before_sending_2)
                val effectiveChatJid = resolveCanonicalOutboundChatJid(context, dao, chatJid)
                val aliases = findKnownAliasesFor(context, effectiveChatJid)
                if (!allowUnsavedColdStart &&
                    !StealthMatrixManager.canInitiateOutboundMessage(
                        dao = dao,
                        chatJid = effectiveChatJid,
                        ownJid = _bridgeStatus.value.ownJid,
                        context = context,
                        aliasJids = aliases
                    )
                ) {
                    error("ERROR_463_GUARD: First message to unsaved contact blocked to protect companion Error 463 ban. Confirm cold-start send first.")
                }
                val ownJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" }
                val bodyText = if (phoneNumber.isNotBlank()) "$displayName\n$phoneNumber" else displayName
                val entity = MessageEntity(
                    id = MessageOutbox.newMessageId(),
                    chatJid = effectiveChatJid,
                    senderJid = ownJid,
                    senderName = "You",
                    isFromMe = true,
                    timestamp = System.currentTimeMillis(),
                    body = bodyText,
                    msgType = "CONTACT",
                    mimeType = "text/vcard",
                    quotedId = quoted?.id,
                    quotedSender = quoted?.senderName ?: quoted?.senderJid,
                    quotedBody = quoted?.body?.ifBlank { WaDao.previewTextFor(quoted) },
                    quotedType = quoted?.msgType.orEmpty(),
                    isForwarded = forwardingScore >= 0,
                    forwardingScore = forwardingScore.coerceAtLeast(0)
                )
                SoundPoolManager.playSend()
                MessageOutbox.submit(
                    context,
                    entity,
                    OutboxSend.Contact(
                        chatJid = effectiveChatJid,
                        displayName = displayName,
                        vcard = vcard,
                        quotedId = quoted?.id.orEmpty(),
                        quotedSender = quoted?.senderJid.orEmpty(),
                        quotedBody = quoted?.body.orEmpty(),
                        forwardingScore = forwardingScore,
                        fanOut = fanOut
                    )
                )
            }
        }

        suspend fun sendLocationMessage(
            context: Context,
            chatJid: String,
            latitude: Double,
            longitude: Double,
            name: String = "",
            address: String = "",
            url: String = "",
            quoted: MessageEntity? = null,
            requireLinkedSession: Boolean = false,
            allowUnsavedColdStart: Boolean = false,
            /** Forward count, or [Whatsbridge.NOT_FORWARDED] for a new message. */
            forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
            /** Part A4.6: one of several copies (a forward or multi-send), paced by the outbox. */
            fanOut: Boolean = false
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            runCatching {
                val dao = WaUiDatabase.getInstance(context).waDao()
                requireLinkedForOutbound(requireLinkedSession, R.string.wa_realtime_open_wupp_and_reconnect_before_sending)
                val effectiveChatJid = resolveCanonicalOutboundChatJid(context, dao, chatJid)
                val aliases = findKnownAliasesFor(context, effectiveChatJid)
                if (!allowUnsavedColdStart &&
                    !StealthMatrixManager.canInitiateOutboundMessage(
                        dao = dao,
                        chatJid = effectiveChatJid,
                        ownJid = _bridgeStatus.value.ownJid,
                        context = context,
                        aliasJids = aliases
                    )
                ) {
                    error("ERROR_463_GUARD: First message to unsaved contact blocked to protect companion Error 463 ban. Confirm cold-start send first.")
                }
                val ownJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" }
                val cleanName = name.trim()
                val cleanAddr = address.trim()
                val bodyText = com.wa.beastclient.ui.components.buildLocationBodyText(
                    latitude = latitude,
                    longitude = longitude,
                    name = cleanName,
                    address = cleanAddr
                )
                val entity = MessageEntity(
                    id = MessageOutbox.newMessageId(),
                    chatJid = effectiveChatJid,
                    senderJid = ownJid,
                    senderName = "You",
                    isFromMe = true,
                    timestamp = System.currentTimeMillis(),
                    body = bodyText,
                    msgType = "LOCATION",
                    mimeType = "application/x-wa-location",
                    quotedId = quoted?.id,
                    quotedSender = quoted?.senderName ?: quoted?.senderJid,
                    quotedBody = quoted?.body?.ifBlank { WaDao.previewTextFor(quoted) },
                    quotedType = quoted?.msgType.orEmpty(),
                    isForwarded = forwardingScore >= 0,
                    forwardingScore = forwardingScore.coerceAtLeast(0)
                )
                SoundPoolManager.playSend()
                MessageOutbox.submit(
                    context,
                    entity,
                    OutboxSend.Location(
                        chatJid = effectiveChatJid,
                        latitude = latitude,
                        longitude = longitude,
                        name = cleanName,
                        address = cleanAddr,
                        url = url.trim(),
                        quotedId = quoted?.id.orEmpty(),
                        quotedSender = quoted?.senderJid.orEmpty(),
                        quotedBody = quoted?.body.orEmpty(),
                        forwardingScore = forwardingScore,
                        fanOut = fanOut
                    )
                )
            }
        }

        suspend fun sendStatusReply(
            context: Context,
            status: StatusEntity,
            text: String
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val targetChatJid = status.senderJid.ifBlank { error(appString(R.string.wa_realtime_invalid_status_sender_jid)) }
                val dao = WaUiDatabase.getInstance(context).waDao()
                val privacy = StealthMatrixManager.getEffectivePrivacy(dao, targetChatJid)
                val statusCaption = com.wa.beastclient.ui.components.resolveStatusQuoteFallback(status)

                // One typed call, one message. This used to go through reflection with the
                // arguments shifted, so the author's JID went out as the reply text and a
                // fallback then sent the real reply a second time (#590).
                val stanzaId = if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    Whatsbridge.sendStatusReply(
                        authorJid = targetChatJid,
                        statusId = status.id,
                        replyText = text,
                        statusType = status.msgType,
                        statusCaption = status.caption,
                        ghostTyping = !privacy.sendChatPresence
                    )
                } else {
                    "LOCAL_${UUID.randomUUID().toString().take(12).uppercase()}"
                }

                val ownJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" }
                val entity = MessageEntity(
                    id = stanzaId,
                    chatJid = targetChatJid,
                    senderJid = ownJid,
                    senderName = "You",
                    isFromMe = true,
                    timestamp = System.currentTimeMillis(),
                    body = text,
                    msgType = "TEXT",
                    deliveryStatus = if (runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) "SENT" else "LOCAL_SENT",
                    quotedId = status.id,
                    quotedSender = status.senderName.ifBlank { status.senderJid.substringBefore("@") },
                    quotedBody = statusCaption
                )
                dao.upsertIncomingMessageAndRefreshChat(
                    message = entity,
                    chatNameHint = status.senderName.ifBlank { targetChatJid.substringBefore("@") },
                    isGroup = false,
                    incrementUnread = false
                )
                SoundPoolManager.playSend()
                entity
            }
        }

        /** When the last status went out from Wupp, for the posting cooldown (#496). */
        @Volatile
        private var lastStatusPostAtMs = 0L

        /**
         * Posts a status straight from Wupp (#496): text when [sourceFile] is null, otherwise
         * the photo or video. WhatsApp sends it to the people chosen on the phone under
         * Settings › Privacy › Status; we never pick the audience ourselves. One post per
         * [STATUS_POST_COOLDOWN_MS] at most. Returns how many people it went to.
         */
        suspend fun postStatus(
            context: Context,
            text: String,
            backgroundArgb: Int,
            sourceFile: File?,
            mimeType: String,
            caption: String,
            /** Status font code from WhatsApp's protocol (0 = the default font). Text only. */
            fontType: Int = 0,
            quality: OutboundQualityMode = OutboundQualityMode.HD
        ): Result<Int> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val now = System.currentTimeMillis()
                if (now - lastStatusPostAtMs < STATUS_POST_COOLDOWN_MS) {
                    error(appString(R.string.status_post_too_fast))
                }
                var kind = "text"
                var filePath = ""
                var outMime = ""
                var durationSec = 0
                var convertedVideo: File? = null
                if (sourceFile != null) {
                    val playable = if (mimeType.startsWith("video/", ignoreCase = true)) {
                        playableStatusVideo(context, sourceFile, mimeType).also { if (it.converted) convertedVideo = it.file }
                    } else {
                        null
                    }
                    val prepared = EagerMediaVault.prepareOutboundMedia(
                        context, playable?.file ?: sourceFile, playable?.mimeType ?: mimeType, quality
                    )
                    outMime = prepared.mimeType
                    val isVideo = outMime.startsWith("video/", ignoreCase = true)
                    kind = if (isVideo) "video" else "image"
                    filePath = prepared.file.absolutePath
                    if (isVideo) durationSec = probeOutboundVideoDurationSec(prepared.file)
                    com.wa.beastclient.data.media.OutboundMediaMeta
                        .build(prepared.file, isVideo = isVideo, cacheDir = context.applicationContext.cacheDir)
                        ?.let { meta ->
                            runCatching {
                                Whatsbridge.setOutboundMediaMeta(filePath, meta.width, meta.height, meta.thumbnail?.absolutePath.orEmpty())
                            }
                        }
                }
                val raw = try {
                    Whatsbridge.postStatus(kind, text.trim(), backgroundArgb, fontType, filePath, caption.trim(), durationSec)
                } catch (_: UnsatisfiedLinkError) {
                    convertedVideo?.delete()
                    error(appString(R.string.status_post_needs_update))
                } catch (e: Exception) {
                    convertedVideo?.delete()
                    error(statusPostErrorMessage(e.message.orEmpty()))
                }
                // The converted copy is the one kept with the status.
                if (convertedVideo != null) sourceFile?.delete()
                lastStatusPostAtMs = now
                val result = JSONObject(raw)
                val id = result.optString("id").ifBlank { error(appString(R.string.status_post_failed)) }
                // Show it under My status right away; the phone's copy merges in by id later.
                WaUiDatabase.getInstance(context).waDao().upsertStatus(
                    StatusEntity(
                        id = id,
                        senderJid = _bridgeStatus.value.ownJid,
                        caption = if (kind == "text") text.trim() else caption.trim(),
                        msgType = kind.uppercase(java.util.Locale.ROOT),
                        mimeType = outMime,
                        localMediaPath = filePath.ifBlank { null },
                        timestamp = now,
                        isViewed = true
                    )
                )
                result.optInt("recipients")
            }
        }

        /**
         * A status has to play inside WhatsApp's viewer, so a video goes out as H.264/AAC MP4 like
         * one sent in a chat. Camera videos in HEVC, HDR, 4K or 60 fps went out as they were, and
         * WhatsApp said there was a problem with the file (#808).
         */
        private suspend fun playableStatusVideo(
            context: Context,
            source: File,
            mimeType: String
        ): OutboundVideoResult.Ready {
            val probe = OutboundVideoPreparer.probe(source, mimeType)
            return OutboundVideoPreparer.prepare(context, source, probe) as? OutboundVideoResult.Ready
                ?: error(appString(R.string.status_post_video_failed))
        }

        /** Turns the bridge's STATUS_* codes into something a person can act on. */
        private fun statusPostErrorMessage(raw: String): String = when {
            raw.contains("STATUS_AUDIENCE_UNKNOWN") -> appString(R.string.status_post_audience_unknown)
            raw.contains("STATUS_AUDIENCE_UNSUPPORTED") -> appString(R.string.status_post_audience_unsupported)
            raw.contains("STATUS_NO_RECIPIENTS") -> appString(R.string.status_post_no_recipients)
            raw.contains("no LID", ignoreCase = true) -> appString(R.string.status_post_audience_unknown)
            else -> appString(R.string.status_post_failed)
        }

        /**
         * Likes a status (or takes the like back with an empty [emoji]): a reaction on the status
         * that only its author sees, next to your name in their viewers list. WhatsApp's like is
         * the green heart, [StatusReactions.LIKE].
         */
        suspend fun sendStatusReaction(
            context: Context,
            status: StatusEntity,
            emoji: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val targetChatJid = status.senderJid.ifBlank { error(appString(R.string.wa_realtime_invalid_status_sender_jid)) }
                // It used to report success while logged out and send nothing.
                check(runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    appString(R.string.wa_realtime_status_like_offline)
                }
                // One typed call. This went through reflection with a second, wrong fallback.
                Whatsbridge.sendStatusReaction(targetChatJid, status.id, emoji)
                com.wa.beastclient.core.logging.AppLogManager.log(
                    "INFO",
                    TAG,
                    if (emoji.isBlank()) "Status like removed" else "Status like sent"
                )
                Unit
            }.onFailure { err ->
                com.wa.beastclient.core.logging.AppLogManager.log("WARN", TAG, "Status like failed: ${err.message}")
            }
        }

        /** From this forward count on, WhatsApp shows "Forwarded many times". */
        const val FREQUENTLY_FORWARDED_SCORE = 5

        /** What WhatsApp Web sends once a message has been forwarded many times. */
        private const val FREQUENTLY_FORWARDED_SENTINEL = 127

        /**
         * The forward count a copy of [msg] gets, worked out like WhatsApp Web: a first forward
         * counts 0, each forward of a forward adds one, and from 5 on it jumps to 127. Your own
         * message that you wrote yourself goes out as a new message ([Whatsbridge.NOT_FORWARDED]),
         * so it has no label, like on WhatsApp.
         */
        internal fun nextForwardingScore(msg: ChatMessage): Int = when {
            msg.isForwarded -> {
                val next = msg.forwardingScore.coerceAtLeast(0) + 1
                if (next >= FREQUENTLY_FORWARDED_SCORE) FREQUENTLY_FORWARDED_SENTINEL else next
            }
            msg.isFromMe -> Whatsbridge.NOT_FORWARDED
            else -> 0
        }

        /** Shows "Forwarded many times". */
        fun isFrequentlyForwarded(msg: ChatMessage): Boolean =
            msg.isForwarded && msg.forwardingScore >= FREQUENTLY_FORWARDED_SCORE

        /**
         * How many chats [msgs] can go to at once. Raised from 5 to [MAX_FORWARD_RECIPIENTS]; past the
         * first 5 they're sent slowly, a few seconds apart (see [forwardGapMs]).
         */
        fun forwardRecipientLimit(msgs: Collection<ChatMessage>): Int = MAX_FORWARD_RECIPIENTS

        suspend fun forwardMessageToChats(
            context: Context,
            msg: MessageEntity,
            targetChatJids: Collection<String>
        ): Result<Int> = forwardMessagesToChats(context, listOf(msg), targetChatJids).map { it.copies }

        /** What a forward queued: [copies] in all, and how many of the [messages] had at least one. */
        data class ForwardOutcome(val copies: Int, val messages: Int)

        /**
         * Forwards [msgs] to [targetChatJids], chat by chat: all of them to one chat before the
         * next, like WhatsApp, so each chat gets them in order.
         *
         * Part A4.6: every copy is marked fan-out and the outbox spaces the chats out (#636's
         * [forwardGapMs]), across every forward and multi-send at once, and the same after a
         * reconnect as live. This loop doesn't wait on its own: it would only add to that.
         */
        suspend fun forwardMessagesToChats(
            context: Context,
            msgs: List<MessageEntity>,
            targetChatJids: Collection<String>
        ): Result<ForwardOutcome> = withContext(Dispatchers.IO) {
            runCatching {
                // No connection check: each forwarded copy waits in the outbox if it has to.
                require(msgs.isNotEmpty()) { appString(R.string.main_view_model_forward_failed) }
                val targets = normalizeForwardTargetJids(targetChatJids)
                require(targets.isNotEmpty()) { "Select at least one chat to forward to" }
                require(targets.size <= MAX_FORWARD_RECIPIENTS) {
                    appString(R.string.forward_many_times_one_chat)
                }
                var firstErr: Throwable? = null
                // Each message checked and its file staged once, not once per chat.
                val items = msgs.mapNotNull { msg ->
                    runCatching { prepareForward(context, msg) }
                        .onFailure { if (firstErr == null) firstErr = it }
                        .getOrNull()
                }
                if (items.isEmpty()) throw firstErr ?: IllegalStateException(appString(R.string.main_view_model_forward_failed))

                var copies = 0
                val forwardedIds = HashSet<String>()
                _forwardProgress.value = ForwardProgress(0, targets.size)
                try {
                    targets.forEachIndexed { chatIndex, targetJid ->
                        for (item in items) {
                            forwardCopy(context, item, targetJid)
                                .onSuccess {
                                    copies++
                                    forwardedIds += item.msg.id
                                }
                                .onFailure { err -> if (firstErr == null) firstErr = err }
                        }
                        _forwardProgress.value = ForwardProgress(chatIndex + 1, targets.size)
                    }
                } finally {
                    _forwardProgress.value = null
                }

                if (copies == 0 && firstErr != null) {
                    throw firstErr!!
                }
                ForwardOutcome(copies, forwardedIds.size)
            }
        }

        /** A message ready to forward: its kind, its staged file (for media), and its forward count. */
        private class ForwardItem(
            val msg: MessageEntity,
            val upper: String,
            val file: File?,
            val forwardingScore: Int
        )

        private fun prepareForward(context: Context, msg: MessageEntity): ForwardItem {
            require(isForwardableMessageType(msg)) { "This message type cannot be forwarded" }
            val upper = msg.msgType.uppercase()
            val sourceFile = if (upper != "TEXT" && upper != "CONTACT" && upper != "LOCATION") {
                msg.localMediaPath?.takeIf { it.isNotBlank() }?.let(::File)
                    ?.takeIf { it.exists() && it.length() > 0L }
                    ?: error(appString(R.string.wa_realtime_download_this_media_before_forwarding))
            } else {
                null
            }

            // Stage documents inside mediaDir with clean filename so prepareOutboundMedia keeps the real name.
            val preparedFile = if (upper == "DOCUMENT" && sourceFile != null) {
                val cleanName = com.wa.beastclient.ui.components.buildDocumentExportFileName(msg, sourceFile)
                val staged = File(EagerMediaVault.mediaDir(context), cleanName)
                if (staged.absolutePath != sourceFile.absolutePath) {
                    sourceFile.copyTo(staged, overwrite = true)
                }
                staged
            } else {
                sourceFile
            }

            // Like WhatsApp: someone else's message (or one already forwarded) goes out with the
            // Forwarded label. "Hide Forwarded Flag" sends it as a new message instead.
            val forwardingScore = if (StealthMatrixManager.config.value.hideForwardedFlag) {
                Whatsbridge.NOT_FORWARDED
            } else {
                nextForwardingScore(msg)
            }
            return ForwardItem(msg, upper, preparedFile, forwardingScore)
        }

        /** Queues one forwarded copy of [item] for [targetJid] and waits for its turn. */
        private suspend fun forwardCopy(context: Context, item: ForwardItem, targetJid: String): Result<Unit> {
            val msg = item.msg
            val upper = item.upper
            val preparedFile = item.file
            val forwardingScore = item.forwardingScore
            return when (upper) {
                "TEXT" -> sendTextMessage(
                    context = context,
                    chatJid = targetJid,
                    text = msg.body.trim(),
                    quoted = null,
                    ghostMentionEveryone = false,
                    forwardingScore = forwardingScore,
                    fanOut = true
                ).map { }
                "CONTACT" -> {
                    val bodyLines = msg.body.trim().lines()
                    val name = bodyLines.firstOrNull()?.trim()?.ifBlank { "Contact" } ?: "Contact"
                    val phone = if (bodyLines.size > 1) bodyLines[1].trim() else ""
                    val vcard = "BEGIN:VCARD\nVERSION:3.0\nFN:$name\nTEL;TYPE=CELL:$phone\nEND:VCARD"
                    sendContactMessage(
                        context = context,
                        chatJid = targetJid,
                        displayName = name,
                        phoneNumber = phone,
                        vcard = vcard,
                        quoted = null,
                        forwardingScore = forwardingScore,
                        fanOut = true
                    ).map { }
                }
                "LOCATION" -> {
                    val parsedLoc = com.wa.beastclient.ui.components.parseLocationPayload(msg.body, msg.mimeType)
                    if (parsedLoc != null) {
                        sendLocationMessage(
                            context = context,
                            chatJid = targetJid,
                            latitude = parsedLoc.latitude,
                            longitude = parsedLoc.longitude,
                            name = parsedLoc.title,
                            address = parsedLoc.address,
                            quoted = null,
                            forwardingScore = forwardingScore,
                            fanOut = true
                        ).map { }
                    } else {
                        sendTextMessage(
                            context = context,
                            chatJid = targetJid,
                            text = msg.body.trim(),
                            quoted = null,
                            ghostMentionEveryone = false,
                            forwardingScore = forwardingScore,
                            fanOut = true
                        ).map { }
                    }
                }
                "STICKER" -> sendMediaMessage(
                    context = context,
                    chatJid = targetJid,
                    sourceFile = preparedFile!!,
                    mimeType = "image/webp",
                    caption = "",
                    qualityMode = OutboundQualityMode.STICKER,
                    isVoiceNote = false,
                    // A sticker's sound length; the bridge sends the sound along (#403).
                    durationSec = msg.durationSec,
                    forwardingScore = forwardingScore,
                    fanOut = true,
                    reuseMediaFromId = msg.id
                ).map { }
                "PTT", "AUDIO" -> sendMediaMessage(
                    context = context,
                    chatJid = targetJid,
                    sourceFile = preparedFile!!,
                    mimeType = msg.mimeType.ifBlank { "audio/ogg" },
                    caption = "",
                    // Standard keeps a music file an audio message; Original would send it as a file.
                    qualityMode = if (upper == "PTT") OutboundQualityMode.ORIGINAL else OutboundQualityMode.STANDARD,
                    isVoiceNote = (upper == "PTT"),
                    durationSec = msg.durationSec,
                    waveformCsvOverride = if (upper == "PTT") msg.waveformCsv else "",
                    forwardingScore = forwardingScore,
                    fanOut = true,
                    reuseMediaFromId = msg.id
                ).map { }
                "IMAGE" -> sendMediaMessage(
                    context = context,
                    chatJid = targetJid,
                    sourceFile = preparedFile!!,
                    mimeType = msg.mimeType.ifBlank { "image/jpeg" },
                    caption = msg.body,
                    // The same photo, not squeezed again: like WhatsApp, and it lets the copy on
                    // WhatsApp's servers be reused.
                    qualityMode = OutboundQualityMode.ORIGINAL,
                    isVoiceNote = false,
                    durationSec = 0,
                    forwardingScore = forwardingScore,
                    fanOut = true,
                    reuseMediaFromId = msg.id
                ).map { }
                "VIDEO", "GIF" -> sendMediaMessage(
                    context = context,
                    chatJid = targetJid,
                    sourceFile = preparedFile!!,
                    mimeType = msg.mimeType.ifBlank { "video/mp4" },
                    caption = msg.body,
                    qualityMode = if (upper == "GIF") OutboundQualityMode.GIF else OutboundQualityMode.STANDARD,
                    isVoiceNote = false,
                    durationSec = msg.durationSec,
                    forwardingScore = forwardingScore,
                    fanOut = true,
                    reuseMediaFromId = msg.id
                ).map { }
                else -> sendMediaMessage(
                    context = context,
                    chatJid = targetJid,
                    sourceFile = preparedFile!!,
                    mimeType = com.wa.beastclient.ui.components.resolveDocumentMimeType(msg, preparedFile),
                    caption = com.wa.beastclient.ui.components.resolveDocumentCaptionLine(msg.body),
                    qualityMode = OutboundQualityMode.ORIGINAL,
                    isVoiceNote = false,
                    durationSec = 0,
                    forwardingScore = forwardingScore,
                    fanOut = true,
                    reuseMediaFromId = msg.id
                ).map { }
            }
        }

        suspend fun sendMediaMessage(
            context: Context,
            chatJid: String,
            sourceFile: File,
            mimeType: String,
            caption: String,
            qualityMode: OutboundQualityMode,
            isVoiceNote: Boolean,
            durationSec: Int,
            isViewOnce: Boolean = false,
            waveformCsvOverride: String = "",
            allowUnsavedColdStart: Boolean = false,
            forceDocument: Boolean = false,
            quoted: MessageEntity? = null,
            /** Forward count, or [Whatsbridge.NOT_FORWARDED] for a new message. */
            forwardingScore: Int = Whatsbridge.NOT_FORWARDED,
            /** For a forward: the source message, whose copy on WhatsApp's servers is sent again. */
            reuseMediaFromId: String = "",
            /** Attached audio clip for an outbound sound sticker (#403). */
            soundPath: String = "",
            soundMimeType: String = "",
            soundDurationSec: Int = 0,
            /** Photos and videos sent together (#622): see [OutboxSend.Media.albumParentId]. */
            albumParentId: String = "",
            albumImageCount: Int = 0,
            albumVideoCount: Int = 0,
            /**
             * The bubble [reserveOutboundMedia] already showed for this send (Part A4.1). Without
             * one, the bubble is shown here, before the file is prepared.
             */
            reservation: OutboundReservation? = null,
            /**
             * False to only queue it and return, so the caller can prepare the next item while
             * this one uploads (Part A4.3, albums). By default it waits for its turn to finish.
             */
            waitForTurn: Boolean = true,
            /** Part A4.6: one of several copies (a forward or multi-send), paced by the outbox. */
            fanOut: Boolean = false
        ): Result<MessageEntity> = withContext(Dispatchers.IO) {
            val startedAtMs = SystemClock.elapsedRealtime()
            runCatching {
                var reservedId: String? = reservation?.messageId
                try {
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    val effectiveChatJid = reservation?.chatJid
                        ?: resolveCanonicalOutboundChatJid(context, dao, chatJid)
                    requireOutboundMediaAllowed(context, dao, effectiveChatJid, allowUnsavedColdStart)

                    val effectiveQuality = outboundMediaQuality(qualityMode, isViewOnce)
                    // Part A4.1: the bubble shows with a clock now; copying, compressing and hashing
                    // the file come after it.
                    if (reservedId == null) {
                        reservedId = reserveOutboundMediaBubble(
                            context = context,
                            chatJid = effectiveChatJid,
                            sourceFile = sourceFile,
                            mimeType = mimeType,
                            caption = caption,
                            qualityMode = qualityMode,
                            isVoiceNote = isVoiceNote,
                            durationSec = durationSec,
                            isViewOnce = isViewOnce,
                            forceDocument = forceDocument,
                            quoted = quoted,
                            forwardingScore = forwardingScore,
                            albumParentId = albumParentId,
                            startedAtMs = startedAtMs
                        ).messageId
                    }
                    val prepared = EagerMediaVault.prepareOutboundMedia(context, sourceFile, mimeType, effectiveQuality)
                    val (msgType, wireQualityMode) = if (forceDocument) {
                        "DOCUMENT" to "forcedocument"
                    } else {
                        resolveOutboundMediaDispatch(
                            mimeType = prepared.mimeType,
                            qualityMode = effectiveQuality,
                            isVoiceNote = isVoiceNote
                        )
                    }
                    val srcSoundFile = soundPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                    val (effectiveSoundPath, effectiveSoundMime, effectiveStickerSoundDuration) =
                        if (msgType == "STICKER" && srcSoundFile != null) {
                            val mediaDir = EagerMediaVault.mediaDir(context)
                            val stagedSound = if (srcSoundFile.parentFile == mediaDir) {
                                srcSoundFile
                            } else {
                                val ext = srcSoundFile.extension.ifBlank { "ogg" }
                                val dest = File(mediaDir, "sticker_sound_${System.currentTimeMillis()}.$ext")
                                runCatching { srcSoundFile.copyTo(dest, overwrite = true) }.getOrElse { srcSoundFile }
                            }
                            val dur = if (soundDurationSec > 0) {
                                soundDurationSec
                            } else {
                                probeOutboundVideoDurationSec(stagedSound).coerceAtLeast(1)
                            }
                            Triple(
                                stagedSound.absolutePath,
                                soundMimeType.ifBlank { "audio/ogg; codecs=opus" },
                                dur.coerceAtLeast(1)
                            )
                        } else {
                            Triple("", "", 0)
                        }
                    val effectiveDurationSec = when {
                        effectiveSoundPath.isNotBlank() -> effectiveStickerSoundDuration
                        (msgType == "VIDEO" || msgType == "GIF") && durationSec <= 0 -> probeOutboundVideoDurationSec(prepared.file)
                        else -> durationSec
                    }
                    val waveformCsv = if (isVoiceNote) {
                        waveformCsvOverride.trim().ifBlank {
                            VoiceWaveform.fromFileCsv(prepared.file)
                        }
                    } else ""
                    val voActive = isViewOnce && isViewOnceSupportedForMediaType(
                        msgType = msgType,
                        isGif = effectiveQuality == OutboundQualityMode.GIF
                    )
                    val wireModeWithVo = if (voActive) {
                        "${wireQualityMode}:viewonce"
                    } else {
                        wireQualityMode
                    }
                    val resolvedOutMime = if (effectiveQuality == OutboundQualityMode.GIF && !prepared.mimeType.startsWith("video/", ignoreCase = true)) {
                        "video/mp4"
                    } else {
                        prepared.mimeType
                    }

                    // Photos and videos carry their size and a tiny preview, like WhatsApp's own (#285).
                    // The preview file stays until the message has gone out.
                    val outMeta = if (!isVoiceNote && (msgType == "IMAGE" || msgType == "VIDEO" || msgType == "GIF")) {
                        com.wa.beastclient.data.media.OutboundMediaMeta.build(prepared.file, isVideo = msgType != "IMAGE", cacheDir = context.applicationContext.cacheDir)
                    } else {
                        null
                    }

                    // Only a plain photo or video joins an album; anything that went out another way
                    // (a document, view once) stays on its own.
                    val albumLink = if (!voActive && (msgType == "IMAGE" || msgType == "VIDEO")) albumParentId else ""
                    val entity = MessageEntity(
                        id = checkNotNull(reservedId),
                        chatJid = effectiveChatJid,
                        senderJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" },
                        senderName = "You",
                        isFromMe = true,
                        timestamp = System.currentTimeMillis(),
                        body = formatOutboundMediaBody(msgType, caption, prepared.file.name),
                        msgType = msgType,
                        mimeType = resolvedOutMime,
                        localMediaPath = prepared.file.absolutePath,
                        mediaSha256 = prepared.sha256,
                        fileSize = prepared.fileSize,
                        durationSec = effectiveDurationSec,
                        waveformCsv = waveformCsv,
                        isViewOnce = voActive,
                        viewOnceState = if (voActive) "AVAILABLE" else "NONE",
                        quotedId = quoted?.id,
                        quotedSender = quoted?.senderName ?: quoted?.senderJid,
                        quotedBody = quoted?.body?.ifBlank { WaDao.previewTextFor(quoted) },
                        quotedType = quoted?.msgType.orEmpty(),
                        isForwarded = forwardingScore >= 0,
                        forwardingScore = forwardingScore.coerceAtLeast(0),
                        albumParentId = albumLink
                    )
                    if (effectiveSoundPath.isNotBlank()) {
                        rememberStickerSoundPath(entity.id, effectiveSoundPath)
                    }
                    if (isVoiceNote) SoundPoolManager.playPttSent() else SoundPoolManager.playSend()
                    val stored = MessageOutbox.submit(
                        context = context,
                        message = entity,
                        reserved = true,
                        waitForTurn = waitForTurn,
                        send = OutboxSend.Media(
                            chatJid = effectiveChatJid,
                            filePath = prepared.file.absolutePath,
                            mimeType = resolvedOutMime,
                            caption = caption,
                            wireMode = wireModeWithVo,
                            isVoiceNote = isVoiceNote,
                            durationSec = effectiveDurationSec.toLong(),
                            waveformCsv = waveformCsv,
                            quotedId = quoted?.id.orEmpty(),
                            quotedSender = quoted?.senderJid.orEmpty(),
                            quotedBody = quoted?.body.orEmpty(),
                            width = outMeta?.width ?: 0,
                            height = outMeta?.height ?: 0,
                            thumbnailPath = outMeta?.thumbnail?.absolutePath.orEmpty(),
                            forwardingScore = forwardingScore,
                            reuseMediaFromId = if (voActive || effectiveSoundPath.isNotBlank()) "" else reuseMediaFromId,
                            soundPath = effectiveSoundPath,
                            soundMimeType = effectiveSoundMime,
                            soundDurationSec = effectiveStickerSoundDuration,
                            albumParentId = albumLink,
                            albumImageCount = if (albumLink.isNotBlank()) albumImageCount else 0,
                            albumVideoCount = if (albumLink.isNotBlank()) albumVideoCount else 0,
                            fanOut = fanOut
                        )
                    )
                    if (isVoiceNote) {
                        EagerMediaVault.transcribeAndExtractWaveformAsync(
                            context = context,
                            dao = dao,
                            messageId = entity.id,
                            localPath = prepared.file.absolutePath,
                            durationSec = durationSec,
                            existingWaveformCsv = waveformCsv
                        )
                    }
                    stored
                } catch (t: Throwable) {
                    // The file never got ready: take the bubble away again. No-op once queued.
                    reservedId?.let { MessageOutbox.release(context, it) }
                    throw t
                }
            }
        }

        /** Photos and videos sent as view once go in HD, never as the untouched original. */
        private fun outboundMediaQuality(qualityMode: OutboundQualityMode, isViewOnce: Boolean): OutboundQualityMode =
            if (isViewOnce && qualityMode == OutboundQualityMode.ORIGINAL) OutboundQualityMode.HD else qualityMode

        /** The checks every media send makes first. Local only. */
        private suspend fun requireOutboundMediaAllowed(
            context: Context,
            dao: WaDao,
            effectiveChatJid: String,
            allowUnsavedColdStart: Boolean
        ) {
            if (allowUnsavedColdStart) return
            val aliases = findKnownAliasesFor(context, effectiveChatJid)
            if (!StealthMatrixManager.canInitiateOutboundMessage(
                    dao = dao,
                    chatJid = effectiveChatJid,
                    ownJid = _bridgeStatus.value.ownJid,
                    context = context,
                    aliasJids = aliases
                )
            ) {
                error("ERROR_463_GUARD: First message to unsaved contact blocked to protect account reputation.")
            }
        }

        /**
         * Part A4.1, bubble first: makes the same checks as [sendMediaMessage], then shows the
         * bubble with a clock at once, before a photo is compressed or a video converted. Hand the
         * result to [sendMediaMessage]; if the send is dropped before that, call
         * [releaseOutboundReservation]. Local only: nothing goes to WhatsApp here.
         */
        suspend fun reserveOutboundMedia(
            context: Context,
            chatJid: String,
            sourceFile: File,
            mimeType: String,
            caption: String,
            qualityMode: OutboundQualityMode,
            isViewOnce: Boolean = false,
            durationSec: Int = 0,
            allowUnsavedColdStart: Boolean = false,
            quoted: MessageEntity? = null,
            albumParentId: String = ""
        ): Result<OutboundReservation> = withContext(Dispatchers.IO) {
            val startedAtMs = SystemClock.elapsedRealtime()
            runCatching {
                val dao = WaUiDatabase.getInstance(context).waDao()
                val effectiveChatJid = resolveCanonicalOutboundChatJid(context, dao, chatJid)
                requireOutboundMediaAllowed(context, dao, effectiveChatJid, allowUnsavedColdStart)
                reserveOutboundMediaBubble(
                    context = context,
                    chatJid = effectiveChatJid,
                    sourceFile = sourceFile,
                    mimeType = mimeType,
                    caption = caption,
                    qualityMode = qualityMode,
                    isVoiceNote = false,
                    durationSec = durationSec,
                    isViewOnce = isViewOnce,
                    forceDocument = false,
                    quoted = quoted,
                    forwardingScore = Whatsbridge.NOT_FORWARDED,
                    albumParentId = albumParentId,
                    startedAtMs = startedAtMs
                )
            }
        }

        /** Takes away a bubble from [reserveOutboundMedia] whose send was dropped. */
        suspend fun releaseOutboundReservation(context: Context, reservation: OutboundReservation) {
            MessageOutbox.release(context.applicationContext, reservation.messageId)
        }

        /**
         * The bubble shown while the file is prepared: its type, caption, reply and album as far
         * as they are known now, showing the file as picked. [sendMediaMessage] replaces it with
         * the finished message under the same id and at the same place in the chat.
         */
        private suspend fun reserveOutboundMediaBubble(
            context: Context,
            chatJid: String,
            sourceFile: File,
            mimeType: String,
            caption: String,
            qualityMode: OutboundQualityMode,
            isVoiceNote: Boolean,
            durationSec: Int,
            isViewOnce: Boolean,
            forceDocument: Boolean,
            quoted: MessageEntity?,
            forwardingScore: Int,
            albumParentId: String,
            startedAtMs: Long
        ): OutboundReservation {
            val effectiveQuality = outboundMediaQuality(qualityMode, isViewOnce)
            val msgType = if (forceDocument) {
                "DOCUMENT"
            } else {
                resolveOutboundMediaDispatch(mimeType = mimeType, qualityMode = effectiveQuality, isVoiceNote = isVoiceNote).first
            }
            val voActive = isViewOnce && isViewOnceSupportedForMediaType(
                msgType = msgType,
                isGif = effectiveQuality == OutboundQualityMode.GIF
            )
            val albumLink = if (!voActive && (msgType == "IMAGE" || msgType == "VIDEO")) albumParentId else ""
            val placeholder = MessageEntity(
                id = MessageOutbox.newMessageId(),
                chatJid = chatJid,
                senderJid = _bridgeStatus.value.ownJid.ifBlank { "me@s.whatsapp.net" },
                senderName = "You",
                isFromMe = true,
                timestamp = System.currentTimeMillis(),
                body = formatOutboundMediaBody(msgType, caption, sourceFile.name),
                msgType = msgType,
                mimeType = if (effectiveQuality == OutboundQualityMode.GIF && !mimeType.startsWith("video/", ignoreCase = true)) {
                    "video/mp4"
                } else {
                    mimeType
                },
                localMediaPath = sourceFile.absolutePath,
                fileSize = sourceFile.length(),
                durationSec = durationSec,
                isViewOnce = voActive,
                viewOnceState = if (voActive) "AVAILABLE" else "NONE",
                quotedId = quoted?.id,
                quotedSender = quoted?.senderName ?: quoted?.senderJid,
                quotedBody = quoted?.body?.ifBlank { WaDao.previewTextFor(quoted) },
                quotedType = quoted?.msgType.orEmpty(),
                isForwarded = forwardingScore >= 0,
                forwardingScore = forwardingScore.coerceAtLeast(0),
                albumParentId = albumLink
            )
            val shown = MessageOutbox.reserve(context.applicationContext, placeholder, startedAtMs)
            return OutboundReservation(messageId = shown.id, chatJid = chatJid)
        }

        private fun probeOutboundVideoDurationSec(file: File): Int {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (ms > 0L) ((ms + 500L) / 1000L).toInt().coerceAtLeast(1) else 0
            } catch (_: Throwable) {
                0
            } finally {
                runCatching { retriever.release() }
            }
        }

        suspend fun editOwnMessage(context: Context, chatJid: String, messageId: String, newText: String): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    // Not sent yet: just change what will be sent.
                    if (MessageOutbox.editQueuedText(context, messageId, newText)) return@runCatching
                    ensureOnlineForOutbound()
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        withChannelPostError { Whatsbridge.editMessage(chatJid, messageId, newText) }
                    }
                    // Only after the server took it, so a refused edit doesn't change the text here.
                    dao.applyMessageEdit(messageId, newText, System.currentTimeMillis())
                    Unit
                }
            }

        /** Turns the bridge's "channel post has no id" error into plain words. */
        private inline fun withChannelPostError(block: () -> Unit) {
            try {
                block()
            } catch (e: Exception) {
                if (e.message.orEmpty().contains("CHANNEL_POST_NO_ID")) {
                    error(appString(R.string.channel_post_cant_change))
                }
                throw e
            }
        }

        suspend fun revokeMessageForEveryone(
            context: Context,
            chatJid: String,
            messageId: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                // Not sent yet: nobody else has it, so removing it here is enough.
                if (MessageOutbox.isQueued(appCtx, messageId)) {
                    deleteMessagePermanentlyInternal(appCtx, dao, messageId)
                    return@runCatching
                }
                ensureOnlineForOutbound()
                if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    withChannelPostError { Whatsbridge.revokeMessage(chatJid, messageId) }
                }
                if (StealthMatrixManager.config.value.antiDeleteEnabled) {
                    dao.markMessageRevoked(messageId, System.currentTimeMillis())
                } else {
                    deleteMessagePermanentlyInternal(appCtx, dao, messageId)
                }
                Unit
            }
        }

        suspend fun deleteMessagePermanently(
            context: Context,
            messageId: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                deleteMessagePermanentlyInternal(appCtx, dao, messageId)
            }
        }

        private suspend fun deleteMessagePermanentlyInternal(
            appCtx: Context,
            dao: WaDao,
            messageId: String
        ) {
            val orphanMediaPath = dao.deleteMessagePermanentlyFromDb(messageId)
            MessageOutbox.forgetEarlyUpload(messageId)
            if (!orphanMediaPath.isNullOrBlank()) {
                runCatching {
                    val file = File(orphanMediaPath)
                    val canonicalPath = file.canonicalPath
                    val safeRoots = listOfNotNull(
                        appCtx.filesDir?.canonicalPath,
                        appCtx.cacheDir?.canonicalPath,
                        appCtx.getExternalFilesDir(null)?.canonicalPath
                    )
                    if (file.exists() && safeRoots.any { canonicalPath.startsWith(it) }) {
                        file.delete()
                    }
                }
            }
        }

        private val sentStatusReceiptIds = ConcurrentHashMap.newKeySet<String>()

        suspend fun markStatusViewed(context: Context, status: StatusEntity): Result<Boolean> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val appCtx = context.applicationContext
                    val dao = WaUiDatabase.getInstance(appCtx).waDao()
                    dao.markStatusViewed(status.id)

                    if (status.isViewed) return@runCatching false
                    // #574: a status kept past its 24 hours is gone on WhatsApp; never send a
                    // receipt for it.
                    if (System.currentTimeMillis() - status.timestamp > StealthMatrixManager.statusKeepWindowMs(StealthMatrixManager.STATUS_LIFETIME_HOURS)) {
                        return@runCatching false
                    }
                    val cfg = StealthMatrixManager.config.value
                    val sender = status.senderJid.trim()
                    val isOwnOrSystem = sender.isBlank() ||
                        sender.endsWith("@newsletter") ||
                        sender.endsWith("@g.us") ||
                        isOwnStatusSender(sender, _bridgeStatus.value.ownJid)
                    val isLoggedIn = runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                    if (!shouldSendManualStatusViewReceipt(
                            isAlreadyViewed = status.isViewed,
                            offlineMode = cfg.offlineMode,
                            isOwnOrSystemSender = isOwnOrSystem,
                            isLoggedIn = isLoggedIn
                        )
                    ) {
                        return@runCatching false
                    }
                    if (sentStatusReceiptIds.size > 1024) {
                        sentStatusReceiptIds.clear()
                    }
                    if (!sentStatusReceiptIds.add(status.id)) return@runCatching false

                    Whatsbridge.markReadManual("status@broadcast", sender, status.id)
                    true
                }.onFailure { err ->
                    sentStatusReceiptIds.remove(status.id)
                    Log.w(TAG, "markStatusViewed failed for ${status.id}: ${err.message}")
                }
            }

        internal fun shouldSendManualStatusViewReceipt(
            isAlreadyViewed: Boolean,
            offlineMode: Boolean,
            isOwnOrSystemSender: Boolean,
            isLoggedIn: Boolean
        ): Boolean = !isAlreadyViewed && !offlineMode && !isOwnOrSystemSender && isLoggedIn

        internal suspend fun markChatReadBeforeOutboundReplyIfNeeded(
            dao: WaDao,
            chatJid: String
        ) {
            val cfg = StealthMatrixManager.config.value
            val privacy = StealthMatrixManager.getEffectivePrivacy(dao, chatJid)
            if (!StealthMatrixManager.shouldSendBlueTicksOnReply(
                    blueTicksAfterReply = cfg.blueTicksAfterReply,
                    offlineMode = cfg.offlineMode,
                    chatJid = chatJid,
                    ownJid = _bridgeStatus.value.ownJid,
                    effectiveSendReadReceipts = privacy.sendReadReceipts
                )
            ) {
                return
            }
            val unreadTuples = dao.getUnreadIncomingTuples(chatJid)
            if (unreadTuples.isEmpty()) return
            dao.markChatRead(chatJid)
            UnreadMentionManager.clearChatMentions(chatJid)
            if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                val isGroup = chatJid.endsWith("@g.us")
                unreadTuples.groupBy { if (isGroup) it.senderJid else "" }.forEach { (sender, list) ->
                    val idsCsv = list.joinToString(",") { it.id }
                    Log.i(TAG, "blueTicksAfterReply($chatJid): sending MarkRead for ${list.size} msgs before reply (sender=$sender)")
                    runCatching { Whatsbridge.markReadManual(chatJid, sender, idsCsv) }
                        .onFailure { Log.w(TAG, "blueTicksAfterReply markReadManual failed for $chatJid: ${it.message}") }
                }
            }
        }

        suspend fun markChatReadExplicitly(
            context: Context,
            chatJid: String,
            clearUnreadMentions: Boolean = true
        ): Result<Int> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    val chat = dao.getChat(chatJid)
                    val recentLimit = maxOf(chat?.unreadCount ?: 0, 10).coerceIn(5, 25)
                    val unreadTuples = dao.getUnreadIncomingTuples(chatJid)
                    val recentTuples = dao.getRecentIncomingTuplesForRead(chatJid, recentLimit)
                    val combinedTuples = (recentTuples + unreadTuples).distinctBy { it.id }.take(25)
                    dao.markChatRead(chatJid)
                    if (clearUnreadMentions) {
                        UnreadMentionManager.clearChatMentions(chatJid)
                    }
                    if (combinedTuples.isNotEmpty() && runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        val isGroup = chatJid.endsWith("@g.us")
                        combinedTuples.groupBy { if (isGroup) it.senderJid else "" }.forEach { (sender, list) ->
                            val idsCsv = list.joinToString(",") { it.id }
                            Log.i(TAG, "markChatReadExplicitly($chatJid): sending MarkRead for ${list.size} msgs (sender=$sender)")
                            runCatching { Whatsbridge.markReadManual(chatJid, sender, idsCsv) }
                                .onFailure { Log.w(TAG, "markReadManual failed for $chatJid (sender=$sender): ${it.message}") }
                        }
                    } else {
                        Log.i(TAG, "markChatReadExplicitly($chatJid): no outgoing MarkRead sent (count=${combinedTuples.size})")
                    }
                    combinedTuples.size
                }
            }

        /**
         * "Mark read up to here" (#768): marks [msg] and everything before it as read, and
         * sends read receipts for them. Messages after it stay unread. Offline mode only
         * marks them here. Returns how many messages got a receipt.
         */
        suspend fun markReadUpToExplicitly(context: Context, msg: ChatMessage): Result<Int> =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (msg.isFromMe || msg.id.isBlank()) return@runCatching 0
                    val chatJid = msg.chatJid
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    val unreadBefore = dao.getUnreadIncomingTuplesUpTo(chatJid, msg.timestamp, READ_UP_TO_MAX_RECEIPTS)
                    val recentBefore = dao.getRecentIncomingTuplesUpTo(chatJid, msg.timestamp, READ_UP_TO_BATCH_SIZE)
                    dao.markChatReadUpTo(chatJid, msg.timestamp, System.currentTimeMillis())
                    if (StealthMatrixManager.config.value.offlineMode ||
                        !runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                    ) {
                        Log.i(TAG, "markReadUpToExplicitly($chatJid): marked here only, no receipt sent")
                        return@runCatching 0
                    }
                    val batches = planReadUpToReceipts(
                        target = UnreadMessageSenderTuple(msg.id, msg.senderJid),
                        unreadBefore = unreadBefore,
                        recentBefore = recentBefore,
                        isGroup = chatJid.endsWith("@g.us")
                    )
                    var sent = 0
                    batches.forEachIndexed { index, batch ->
                        if (index > 0) delay(READ_UP_TO_BATCH_GAP_MS)
                        runCatching { Whatsbridge.markReadManual(chatJid, batch.senderJid, batch.ids.joinToString(",")) }
                            .onSuccess { sent += batch.ids.size }
                            .onFailure { Log.w(TAG, "markReadUpToExplicitly($chatJid) failed (sender=${batch.senderJid}): ${it.message}") }
                    }
                    Log.i(TAG, "markReadUpToExplicitly($chatJid): sent receipts for $sent msgs in ${batches.size} batches")
                    sent
                }
            }

        suspend fun sendManualPlayedReceipt(context: Context, msg: ChatMessage): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (StealthMatrixManager.config.value.offlineMode) return@runCatching
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    dao.updateDeliveryStatus(msg.id, "PLAYED")
                    if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        val senderParam = if (msg.chatJid.endsWith("@g.us")) msg.senderJid else ""
                        Whatsbridge.sendPlayedReceiptManual(msg.chatJid, senderParam, msg.id)
                    }
                    Unit
                }
            }

        fun markViewOnceOpened(context: Context, msg: ChatMessage) {
            if (msg.id.isBlank() || !msg.isViewOnce) return
            val appCtx = context.applicationContext
            companionScope.launch {
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                dao.markViewOnceOpened(msg.id)
                if (!msg.isFromMe &&
                    !StealthMatrixManager.config.value.offlineMode &&
                    runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)
                ) {
                    val senderParam = if (msg.chatJid.endsWith("@g.us")) msg.senderJid else ""
                    runCatching {
                        Whatsbridge.markReadManual(msg.chatJid, senderParam, msg.id)
                        Whatsbridge.sendPlayedReceiptManual(msg.chatJid, senderParam, msg.id)
                    }.onFailure {
                        Log.w(TAG, "markViewOnceOpened receipt failed for ${msg.id}: ${it.message}")
                    }
                }
            }
        }

        suspend fun sendChatPresence(
            context: Context,
            chatJid: String,
            isComposing: Boolean,
            isAudio: Boolean = false
        ) = withContext(Dispatchers.IO) {
            runCatching {
                val cfg = StealthMatrixManager.config.value
                if (cfg.offlineMode || cfg.ghostPresence) return@runCatching
                val dao = WaUiDatabase.getInstance(context.applicationContext).waDao()
                val privacy = StealthMatrixManager.getEffectivePrivacy(dao, chatJid)
                if (!privacy.sendChatPresence) return@runCatching
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return@runCatching
                val state = if (isComposing) "composing" else "paused"
                val media = if (isComposing && isAudio) "audio" else ""
                Whatsbridge.sendChatPresenceManual(chatJid, state, media, false)
            }
        }

        /**
         * Sends a Wupp pin/unpin to WhatsApp so the phone shows it too. If it can't be sent now
         * (offline mode, not connected, or the send failed) it is kept and retried on reconnect.
         */
        suspend fun syncChatPin(context: Context, chatJid: String, pinned: Boolean) = withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            if (pinned && !chatJid.endsWith("@newsletter") &&
                WaUiDatabase.getInstance(appContext).waDao().countPinnedChats() > 3
            ) {
                Log.w(TAG, "Refusing pin_chat App State sync beyond WhatsApp 3-chat limit for $chatJid")
                return@withContext
            }
            ChatPinSync.recordLocal(appContext, chatJid, pinned)
            sendPinChange(appContext, chatJid, pinned)
        }

        /** One send attempt. Returns true once WhatsApp accepted it. */
        private fun sendPinChange(context: Context, chatJid: String, pinned: Boolean): Boolean {
            if (StealthMatrixManager.config.value.offlineMode) return false
            if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return false
            return runCatching { Whatsbridge.pinChat(chatJid, pinned) }
                .onSuccess { ChatPinSync.markUploaded(context, chatJid) }
                .onFailure {
                    val keep = ChatPinSync.markUploadFailed(context, chatJid)
                    Log.w(TAG, "pin_chat sync failed for $chatJid (will retry=$keep): ${it.message}")
                }
                .isSuccess
        }

        /** Re-sends Wupp pin changes that didn't reach WhatsApp yet, one at a time. */
        internal suspend fun flushPendingPinUploads(context: Context) = withContext(Dispatchers.IO) {
            val pending = ChatPinSync.pendingUpload(context)
            if (pending.isEmpty()) return@withContext
            for ((jid, rec) in pending.entries.sortedBy { it.value.at }) {
                if (StealthMatrixManager.config.value.offlineMode) return@withContext
                if (!runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) return@withContext
                sendPinChange(context, jid, rec.pinned)
                delay(1_500L)
            }
        }

        suspend fun syncChatMute(chatJid: String, muted: Boolean) = withContext(Dispatchers.IO) {
            runCatching {
                if (StealthMatrixManager.config.value.offlineMode) return@runCatching
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return@runCatching
                Whatsbridge.muteChat(chatJid, muted)
            }
        }

        suspend fun syncChatArchive(chatJid: String, archived: Boolean) = withContext(Dispatchers.IO) {
            runCatching {
                if (StealthMatrixManager.config.value.offlineMode) return@runCatching
                if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) return@runCatching
                Whatsbridge.archiveChat(chatJid, archived)
            }
        }

        fun sweepExpiredEphemeralNow(context: Context) {
            if (StealthMatrixManager.config.value.disappearingImmunity) return
            companionScope.launch {
                val appCtx = context.applicationContext
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                val nowMs = System.currentTimeMillis()
                while (true) {
                    val expiredIds = dao.getExpiredEphemeralMessageIds(nowMs, limit = 500)
                    if (expiredIds.isEmpty()) break
                    for (id in expiredIds) {
                        deleteMessagePermanentlyInternal(appCtx, dao, id)
                    }
                    if (expiredIds.size < 500) break
                }
            }
        }

        /**
         * "Clear history when I close Wupp" (#272). Removes deleted messages, old edit versions,
         * and disappearing messages kept past their timer, but only ones logged at or before
         * [cutoffMs] (when Wupp was last closed). Anything logged while Wupp was closed stays for
         * the next visit. Runs on this phone only.
         */
        suspend fun clearHistoryLoggedBefore(context: Context, cutoffMs: Long): Int = withContext(Dispatchers.IO) {
            if (cutoffMs <= 0L) return@withContext 0
            val appCtx = context.applicationContext
            val dao = WaUiDatabase.getInstance(appCtx).waDao()
            var removed = 0
            while (true) {
                val deletedIds = dao.getSenderDeletedMessageIdsBefore(cutoffMs, limit = 500)
                if (deletedIds.isEmpty()) break
                deletedIds.forEach { id ->
                    deleteMessagePermanentlyInternal(appCtx, dao, id)
                    removed++
                }
                if (deletedIds.size < 500) break
            }
            dao.deleteMessageEditsBefore(cutoffMs)
            removed += dao.clearEditedFlagsBefore(cutoffMs)
            while (true) {
                val expiredIds = dao.getExpiredEphemeralMessageIds(cutoffMs, limit = 500)
                if (expiredIds.isEmpty()) break
                expiredIds.forEach { id ->
                    deleteMessagePermanentlyInternal(appCtx, dao, id)
                    removed++
                }
                if (expiredIds.size < 500) break
            }
            dao.refreshChatHistoryFlags()
            removed
        }

        suspend fun toggleChannelMute(context: Context, chatJid: String, muted: Boolean): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val dao = WaUiDatabase.getInstance(context).waDao()
                    dao.updateMuted(chatJid, muted, 0L)
                    if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        Whatsbridge::class.java
                            .getMethod("toggleNewsletterMute", String::class.java, Boolean::class.javaPrimitiveType)
                            .invoke(null, chatJid, muted)
                    }
                    Unit
                }
            }

        suspend fun deleteChats(
            context: Context,
            chatJids: Collection<String>,
            syncToWhatsApp: Boolean
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val dao = WaUiDatabase.getInstance(appCtx).waDao()
                val mgr = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val remoteTargets = mutableListOf<Pair<String, com.wa.beastclient.data.db.MessageEntity?>>()

                chatJids.distinct().forEach { jid ->
                    val latest = dao.getLatestMessageForChat(jid)
                    // #569: the mute lives on the chat row; keep it so the chat comes back muted.
                    dao.getChat(jid)?.takeIf { it.isMuted }?.let { KeptChatMutes.remember(appCtx, jid, it.muteEndTime) }

                    runCatching { mgr?.cancel(notificationIdForChat(jid)) }; refreshMessageGroupSummary(mgr)
                    UnreadMentionManager.clearChatMentions(jid)
                    dao.deleteMessagesForChat(jid)
                    dao.deleteChatRow(jid)

                    if (syncToWhatsApp &&
                        !jid.endsWith("@newsletter") &&
                        !jid.endsWith("@broadcast")
                    ) {
                        remoteTargets.add(jid to latest)
                    }
                }

                if (syncToWhatsApp && remoteTargets.isNotEmpty()) {
                    if (!runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                        throw IllegalStateException(appString(R.string.wa_realtime_deleted_locally_but_whatsapp_isn_t))
                    }
                    var firstRemoteErr: Throwable? = null
                    remoteTargets.forEachIndexed { idx, (jid, latest) ->
                        if (idx > 0) delay(150L)
                        runCatching {
                            Whatsbridge.deleteChatRemote(
                                jid,
                                latest?.id ?: "",
                                latest?.isFromMe ?: false,
                                latest?.senderJid ?: "",
                                latest?.timestamp ?: 0L,
                                false
                            )
                        }.onFailure { err ->
                            if (firstRemoteErr == null) firstRemoteErr = err
                        }
                    }
                    firstRemoteErr?.let { throw it }
                }
                Unit
            }
        }

        suspend fun sendReaction(
            context: Context,
            chatJid: String,
            targetMsg: MessageEntity,
            emoji: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val dao = WaUiDatabase.getInstance(context).waDao()
                val isChannel = chatJid.endsWith("@newsletter")
                val finalEmoji: String
                if (isChannel) {
                    val existingSummary = targetMsg.reactionSummary.trim()
                    finalEmoji = if (emoji.isBlank() || existingSummary == emoji) "" else emoji
                    val updatedSummary = when {
                        finalEmoji.isBlank() -> ""
                        existingSummary.isBlank() -> finalEmoji
                        existingSummary.contains(finalEmoji) -> existingSummary
                        else -> "$existingSummary $finalEmoji"
                    }
                    dao.updateReactionSummary(targetMsg.id, updatedSummary)
                } else {
                    // WhatsApp keeps a single reaction per person: tapping the same emoji clears it,
                    // tapping another one replaces it, and other participants' reactions stay intact.
                    val currentMine = dao.getMyReaction(targetMsg.id)
                    finalEmoji = if (emoji.isBlank() || currentMine == emoji) "" else emoji
                    dao.applyReaction(
                        messageId = targetMsg.id,
                        actor = MessageReactionEntity.ME_ACTOR,
                        emoji = finalEmoji,
                        timestamp = System.currentTimeMillis()
                    )
                }
                if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false) && !isChannel) {
                    markChatReadBeforeOutboundReplyIfNeeded(dao, chatJid)
                    Whatsbridge::class.java
                        .getMethod(
                            "sendReaction",
                            String::class.java,
                            String::class.java,
                            String::class.java,
                            Boolean::class.javaPrimitiveType,
                            String::class.java
                        )
                        .invoke(null, chatJid, targetMsg.id, targetMsg.senderJid, targetMsg.isFromMe, finalEmoji)
                }
                Unit
            }
        }

        suspend fun pinInChatMessage(
            context: Context,
            chatJid: String,
            targetMsgId: String,
            fromMe: Boolean,
            senderJid: String,
            durationSec: Long,
            isUnpin: Boolean
        ): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                ensureOnlineForOutbound()
                val dao = WaUiDatabase.getInstance(context).waDao()
                val now = System.currentTimeMillis()
                val pinnedUntil = if (!isUnpin && durationSec > 0) now + (durationSec * 1000L) else 0L
                dao.updateMessagePinnedStatus(
                    messageId = targetMsgId,
                    isPinned = !isUnpin,
                    pinnedAt = now,
                    pinnedUntil = pinnedUntil
                )
                if (runCatching { Whatsbridge.isLoggedIn() }.getOrDefault(false)) {
                    runCatching {
                        Whatsbridge::class.java
                            .getMethod(
                                "pinChatMessage",
                                String::class.java,
                                String::class.java,
                                Boolean::class.javaPrimitiveType,
                                String::class.java,
                                Long::class.javaPrimitiveType,
                                Boolean::class.javaPrimitiveType
                            )
                            .invoke(null, chatJid, targetMsgId, fromMe, senderJid, durationSec, isUnpin)
                    }
                }
                Unit
            }
        }

        suspend fun verifyBulkNumbers(phonesCsv: String): Result<String> = withContext(Dispatchers.IO) {
            runCatching {
                if (runCatching { Whatsbridge.isConnected() }.getOrDefault(false)) {
                    Whatsbridge.verifyNumbersOnWhatsApp(phonesCsv)
                } else {
                    // Structured response explaining offline vs companion mode
                    val out = JSONArray()
                    phonesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { q ->
                        val normalized = q.filter { it.isDigit() }
                        out.put(JSONObject().apply {
                            put("query", q)
                            put("jid", if (normalized.length >= 10) "$normalized@s.whatsapp.net" else "")
                            put("isIn", normalized.length >= 10 && _bridgeStatus.value.connectionState == "CONNECTED")
                            put("note", "Link active companion session to execute live server IsOnWhatsApp check")
                        })
                    }
                    out.toString(2)
                }
            }
        }

        /**
         * Seeds a complete, realistic showcase dataset including 1,220 messages for Paging 3 scroll
         * benchmarking plus live Anti-Delete, Edit History, View Once Vault & Key=0B Stripped stub,
         * playable Voice Note + offline transcript, Status Vault, Presence Logs, and Avatar History.
         */
        suspend fun seedBenchmarkAndShowcase(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                val dao = WaUiDatabase.getInstance(context).waDao()
                EagerMediaVault.ensureDirectories(context)
                val now = System.currentTimeMillis()
                val elenaJid = "15550192834@s.whatsapp.net"
                val marcusJid = "15550198811@s.whatsapp.net"
                val groupJid = "120363044556677889@g.us"
                val unsavedLeadJid = "15550000463@s.whatsapp.net"

                // Create real View Once PNG, Status PNG, Avatar PNG, and Voice Note WAV files on disk
                val voImageFile = EagerMediaVault.generateVaultImageAsset(
                    File(EagerMediaVault.viewOnceVaultDir(context), "vo_elena_blueprint.png"),
                    "Elena · Decrypted Prior to Expiry",
                    0xFF0E5A4A.toInt()
                )
                val statusImageFile = EagerMediaVault.generateVaultImageAsset(
                    File(EagerMediaVault.statusVaultDir(context), "status_marcus_revoked.png"),
                    "Marcus Status · Preserved After Delete",
                    0xFF202B32.toInt()
                )
                val elenaAvatarFile = EagerMediaVault.generateVaultImageAsset(
                    File(EagerMediaVault.avatarVaultDir(context), "elena_avatar_v2.png"),
                    "Elena Profile Snapshot",
                    0xFF0FA58A.toInt()
                )
                val pttFile = File(EagerMediaVault.mediaDir(context), "ptt_elena_demo.wav")
                val pttWaveform = EagerMediaVault.generateSpeechCadenceWav(pttFile, durationSec = 5).joinToString(",")
                File("${pttFile.absolutePath}.txt").writeText(
                    "Hey! Pushing the native Rust bridge build now—check the View Once vault and anti-delete logs on device."
                )

                val chats = listOf(
                    ChatEntity(
                        jid = elenaJid,
                        name = "Elena Vance",
                        avatarPath = elenaAvatarFile.absolutePath,
                        aboutText = "Systems & Protocol R&D · Dark Mode only",
                        isFavorite = true,
                        isPinned = true,
                        pinOrder = 100L,
                        isOnline = true,
                        lastSeen = now - 5_000L,
                        lastMessageId = "msg_elena_vo_stripped",
                        lastMessagePreview = "View once media (Restricted on Companion)",
                        lastMessageType = "VIEW_ONCE_STRIPPED",
                        lastMessageTimestamp = now - 15_000L,
                        hasDeletedMessages = true,
                        hasEditedMessages = true,
                        ephemeralDuration = 86400
                    ),
                    ChatEntity(
                        jid = marcusJid,
                        name = "Marcus Chen",
                        aboutText = "At the lab",
                        isFavorite = true,
                        unreadCount = 2,
                        lastSeen = now - 320_000L,
                        lastMessageId = "msg_marcus_unread_2",
                        lastMessagePreview = "Did you test manual blue-tick dispatch yet?",
                        lastMessageType = "TEXT",
                        lastMessageTimestamp = now - 90_000L,
                        hasEditedMessages = true
                    ),
                    ChatEntity(
                        jid = groupJid,
                        name = "Arch Engineering Core (1.2k)",
                        isGroup = true,
                        unreadCount = 1,
                        lastMessageId = "msg_grp_1220",
                        lastMessagePreview = "Group benchmark message #1220 · 120fps Paging verified",
                        lastMessageType = "TEXT",
                        lastMessageSenderName = "Marcus Chen",
                        lastMessageTimestamp = now - 120_000L,
                        hasDeletedMessages = true
                    ),
                    ChatEntity(
                        jid = unsavedLeadJid,
                        name = "+1 555-000-0463 (Unsaved)",
                        unreadCount = 0,
                        lastMessagePreview = "No prior history (Error 463 Ban Guard Demo)",
                        lastMessageTimestamp = now - 3_600_000L
                    )
                )

                val msgs = mutableListOf<MessageEntity>()

                // Elena thread showcasing every mod card
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_1",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 700_000L,
                        body = "Welcome to Wupp local companion! Every Signal session stays isolated in wa_protocol.db.",
                        deliveryStatus = "DELIVERED",
                        isEphemeral = true,
                        ephemeralDuration = 86400,
                        ephemeralStart = now - 700_000L
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_deleted",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 520_000L,
                        body = "Original unreleased staging key backup: 9942-DELTA-881 (she revoked this 12s later)",
                        deliveryStatus = "DELIVERED",
                        isDeletedBySender = true,
                        deletedAt = now - 508_000L
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_edited",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 410_000L,
                        body = "Meet at 9:30 PM — bring the Pixel test rig.",
                        deliveryStatus = "DELIVERED",
                        isEdited = true,
                        editedAt = now - 380_000L,
                        reactionSummary = "🔥 💯"
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_ptt",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 250_000L,
                        body = "",
                        msgType = "PTT",
                        mimeType = "audio/wav",
                        localMediaPath = pttFile.absolutePath,
                        mediaSha256 = EagerMediaVault.computeSha256(pttFile),
                        fileSize = pttFile.length(),
                        durationSec = 5,
                        waveformCsv = pttWaveform,
                        audioTranscript = "Hey! Pushing the native Rust bridge build now—check the View Once vault and anti-delete logs on device.",
                        deliveryStatus = "DELIVERED"
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_vo_ok",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 160_000L,
                        body = "View once blueprint captured cleanly from HistorySync bundle",
                        msgType = "IMAGE",
                        mimeType = "image/png",
                        localMediaPath = voImageFile.absolutePath,
                        mediaSha256 = EagerMediaVault.computeSha256(voImageFile),
                        fileSize = voImageFile.length(),
                        isViewOnce = true,
                        viewOnceState = "AVAILABLE",
                        deliveryStatus = "DELIVERED"
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_elena_vo_stripped",
                        chatJid = elenaJid,
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        isFromMe = false,
                        timestamp = now - 15_000L,
                        body = "Key=0B stripped by Meta server on companion session",
                        msgType = "VIEW_ONCE_STRIPPED",
                        mimeType = "application/x-view-once-stub",
                        isViewOnce = true,
                        viewOnceState = "STRIPPED",
                        deliveryStatus = "DELIVERED"
                    )
                )

                // Marcus unread messages for Manual Blue-Tick verification
                msgs.add(
                    MessageEntity(
                        id = "msg_marcus_unread_1",
                        chatJid = marcusJid,
                        senderJid = marcusJid,
                        senderName = "Marcus Chen",
                        isFromMe = false,
                        timestamp = now - 180_000L,
                        body = "Just sent a message while Ghost Read is active — double-ticks won't send automatically.",
                        deliveryStatus = "DELIVERED",
                        isEdited = true,
                        editedAt = now - 160_000L
                    )
                )
                msgs.add(
                    MessageEntity(
                        id = "msg_marcus_unread_2",
                        chatJid = marcusJid,
                        senderJid = marcusJid,
                        senderName = "Marcus Chen",
                        isFromMe = false,
                        timestamp = now - 90_000L,
                        body = "Did you test manual blue-tick dispatch yet?",
                        quotedId = "msg_marcus_unread_1",
                        quotedSender = "Marcus Chen",
                        quotedBody = "Just sent a message while Ghost Read is active — double-ticks won't send automatically.",
                        deliveryStatus = "DELIVERED"
                    )
                )

                // 1,220 group messages for 120fps Paging 3 scroll benchmark
                val baseGrpTs = now - 1_220 * 15_000L
                val participants = listOf(
                    "15550192834@s.whatsapp.net" to "Elena Vance",
                    "15550198811@s.whatsapp.net" to "Marcus Chen",
                    "15550194422@s.whatsapp.net" to "Devon Brooks"
                )
                for (idx in 1..1220) {
                    val isMe = idx % 4 == 0
                    val p = participants[idx % participants.size]
                    msgs.add(
                        MessageEntity(
                            id = "msg_grp_$idx",
                            chatJid = groupJid,
                            senderJid = if (isMe) "me@s.whatsapp.net" else p.first,
                            senderName = if (isMe) "You" else p.second,
                            isFromMe = isMe,
                            timestamp = baseGrpTs + idx * 14_000L,
                            body = when (idx) {
                                1218 -> "Anti-Delete test entry in group timeline (retained locally)."
                                1220 -> "Group benchmark message #1220 · 120fps Paging verified"
                                else -> "Benchmark log #$idx: Signal pre-key rotation & WAL batch sync nominal."
                            },
                            deliveryStatus = if (isMe) "READ" else "DELIVERED",
                            isDeletedBySender = (idx == 1218),
                            deletedAt = if (idx == 1218) now - 150_000L else 0L
                        )
                    )
                }

                dao.insertHistorySyncBatch(chats, msgs)

                // Multi-version edit history entries for Elena & Marcus
                if (dao.getMessageEditsOnce("msg_elena_edited").isEmpty()) {
                    dao.insertMessageEdit(
                        MessageEditEntity(
                            messageId = "msg_elena_edited",
                            oldText = "Meet at 8:00 PM at the coffee shop.",
                            editedAt = now - 400_000L
                        )
                    )
                    dao.insertMessageEdit(
                        MessageEditEntity(
                            messageId = "msg_elena_edited",
                            oldText = "Actually 9:00 PM — forgot my laptop charger.",
                            editedAt = now - 390_000L
                        )
                    )
                }
                if (dao.getMessageEditsOnce("msg_marcus_unread_1").isEmpty()) {
                    dao.insertMessageEdit(
                        MessageEditEntity(
                            messageId = "msg_marcus_unread_1",
                            oldText = "Testing message before ghost edit.",
                            editedAt = now - 170_000L
                        )
                    )
                }

                // Group receipts for latest group message
                dao.upsertGroupReceipt(
                    GroupReceiptEntity("msg_grp_1220", elenaJid, "Elena Vance", "READ", now - 110_000L)
                )
                dao.upsertGroupReceipt(
                    GroupReceiptEntity("msg_grp_1220", marcusJid, "Marcus Chen", "DELIVERED", now - 108_000L)
                )

                // Status Vault with a revoked status preserved locally
                dao.upsertStatus(
                    StatusEntity(
                        id = "st_marcus_1",
                        senderJid = marcusJid,
                        senderName = "Marcus Chen",
                        caption = "Late night SQLite WAL profiler run [deleted by contact 4m later]",
                        msgType = "IMAGE",
                        mimeType = "image/png",
                        localMediaPath = statusImageFile.absolutePath,
                        timestamp = now - 900_000L,
                        isRevoked = true,
                        revokedAt = now - 660_000L
                    )
                )
                dao.upsertStatus(
                    StatusEntity(
                        id = "st_elena_1",
                        senderJid = elenaJid,
                        senderName = "Elena Vance",
                        caption = "Zero-loss View Once capture confirmed",
                        msgType = "IMAGE",
                        mimeType = "image/png",
                        localMediaPath = voImageFile.absolutePath,
                        timestamp = now - 300_000L,
                        isRevoked = false
                    )
                )

                // Presence History timeline
                dao.insertPresenceLog(PresenceLogEntity(jid = elenaJid, contactName = "Elena Vance", state = "OFFLINE", timestamp = now - 1_800_000L))
                dao.insertPresenceLog(PresenceLogEntity(jid = elenaJid, contactName = "Elena Vance", state = "ONLINE", timestamp = now - 600_000L))
                dao.insertPresenceLog(PresenceLogEntity(jid = marcusJid, contactName = "Marcus Chen", state = "ONLINE", timestamp = now - 400_000L))
                dao.insertPresenceLog(PresenceLogEntity(jid = marcusJid, contactName = "Marcus Chen", state = "OFFLINE", timestamp = now - 320_000L))

                // Avatar & Bio Archiver snapshots
                dao.insertProfileHistory(
                    ProfileHistoryEntity(
                        jid = elenaJid,
                        contactName = "Elena Vance",
                        avatarPath = elenaAvatarFile.absolutePath,
                        aboutText = "Systems & Protocol R&D · Dark Mode only",
                        capturedAt = now - 1_200_000L
                    )
                )
                dao.insertProfileHistory(
                    ProfileHistoryEntity(
                        jid = marcusJid,
                        contactName = "Marcus Chen",
                        avatarPath = statusImageFile.absolutePath,
                        aboutText = "Building companion bridges",
                        capturedAt = now - 2_400_000L
                    )
                )
                Unit
            }
        }

        private fun unwrapReflectFailure(err: Throwable): Throwable =
            if (err is java.lang.reflect.InvocationTargetException && err.targetException != null) {
                err.targetException
            } else {
                err
            }

        private fun hasBridgeMethod(name: String, vararg paramTypes: Class<*>): Boolean =
            runCatching {
                Whatsbridge::class.java.getMethod(name, *paramTypes)
                true
            }.getOrDefault(false)

        suspend fun fetchOwnProfile(): Result<OwnProfileUi> = withContext(Dispatchers.IO) {
            runCatching {
                val ownJid = _bridgeStatus.value.ownJid
                val phone = ownJid.substringBefore("@").substringBefore(":").takeIf { it.isNotBlank() }?.let { "+$it" }.orEmpty()
                if (!hasBridgeMethod("getOwnProfileJson")) {
                    return@runCatching OwnProfileUi(
                        ownJid = ownJid,
                        phone = phone,
                        pushName = "",
                        about = "",
                        syncSupported = false
                    )
                }
                // Room copy first (Part A3.11): WhatsApp is asked at most every few hours.
                val ctx = instance?.applicationContext
                val now = System.currentTimeMillis()
                val cached = AccountDataCache.read(ctx, AccountCacheEntity.OWN_PROFILE)
                val raw = if (AccountDataCache.isFresh(cached, now)) {
                    cached!!.json
                } else {
                    try {
                        (Whatsbridge::class.java.getMethod("getOwnProfileJson").invoke(null) as? String)
                            .orEmpty().ifBlank { "{}" }
                            .also { AccountDataCache.write(ctx, AccountCacheEntity.OWN_PROFILE, it, now) }
                    } catch (t: Throwable) {
                        cached?.json ?: throw unwrapReflectFailure(t)
                    }
                }
                val obj = JSONObject(raw.ifBlank { "{}" })
                val profile = OwnProfileUi(
                    ownJid = obj.optString("ownJid", ownJid),
                    phone = obj.optString("phone", phone),
                    pushName = obj.optString("pushName", ""),
                    about = obj.optString("about", ""),
                    syncSupported = true
                )
                instance?.applicationContext?.let { ctx ->
                    AccountManager.updateActiveIdentity(ctx, profile.ownJid, profile.pushName)
                }
                profile
            }
        }

        suspend fun updateOwnPushName(name: String): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                try {
                    Whatsbridge::class.java
                        .getMethod("setOwnPushName", String::class.java)
                        .invoke(null, name.trim())
                } catch (t: Throwable) {
                    throw unwrapReflectFailure(t)
                }
                AccountDataCache.patchField(
                    instance?.applicationContext, AccountCacheEntity.OWN_PROFILE, "pushName", name.trim()
                )
                Unit
            }
        }

        suspend fun updateOwnAbout(about: String): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                try {
                    Whatsbridge::class.java
                        .getMethod("setOwnAbout", String::class.java)
                        .invoke(null, about.trim())
                } catch (t: Throwable) {
                    throw unwrapReflectFailure(t)
                }
                AccountDataCache.patchField(
                    instance?.applicationContext, AccountCacheEntity.OWN_PROFILE, "about", about.trim()
                )
                Unit
            }
        }

        suspend fun fetchAccountPrivacySettings(): Result<AccountPrivacyUi> = withContext(Dispatchers.IO) {
            runCatching {
                val timerSec = StealthMatrixManager.config.value.defaultDisappearingSec
                if (!hasBridgeMethod("getAccountPrivacySettingsJson")) {
                    return@runCatching AccountPrivacyUi(
                        defaultDisappearingSec = timerSec,
                        syncSupported = false
                    )
                }
                val ctx = instance?.applicationContext
                val now = System.currentTimeMillis()
                val cached = AccountDataCache.read(ctx, AccountCacheEntity.PRIVACY)
                val raw = if (AccountDataCache.isFresh(cached, now)) {
                    cached!!.json
                } else {
                    try {
                        (Whatsbridge::class.java.getMethod("getAccountPrivacySettingsJson").invoke(null) as? String)
                            .orEmpty()
                            .also { AccountDataCache.write(ctx, AccountCacheEntity.PRIVACY, it, now) }
                    } catch (t: Throwable) {
                        cached?.json ?: throw unwrapReflectFailure(t)
                    }
                }
                parseAccountPrivacyJson(raw, timerSec, syncSupported = true)
            }
        }

        suspend fun updateAccountPrivacySetting(category: String, value: String): Result<AccountPrivacyUi> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val raw = try {
                        Whatsbridge::class.java
                            .getMethod("setAccountPrivacySetting", String::class.java, String::class.java)
                            .invoke(null, category, value) as? String
                    } catch (t: Throwable) {
                        throw unwrapReflectFailure(t)
                    }
                    // The bridge answers with the settings as they are now: keep that copy.
                    AccountDataCache.write(instance?.applicationContext, AccountCacheEntity.PRIVACY, raw.orEmpty())
                    parseAccountPrivacyJson(
                        raw.orEmpty(),
                        StealthMatrixManager.config.value.defaultDisappearingSec,
                        syncSupported = true
                    )
                }
            }

        suspend fun setDefaultDisappearingTimerSec(seconds: Int): Result<Unit> = withContext(Dispatchers.IO) {
            runCatching {
                val clamped = seconds.coerceAtLeast(0)
                if (hasBridgeMethod("setDefaultDisappearingTimerSec", Long::class.javaPrimitiveType!!)) {
                    try {
                        Whatsbridge::class.java
                            .getMethod("setDefaultDisappearingTimerSec", Long::class.javaPrimitiveType!!)
                            .invoke(null, clamped.toLong())
                    } catch (t: Throwable) {
                        throw unwrapReflectFailure(t)
                    }
                }
                StealthMatrixManager.updateConfig { it.copy(defaultDisappearingSec = clamped) }
            }
        }

        suspend fun fetchBlockedContacts(): Result<Pair<List<BlockedContactUi>, Boolean>> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = instance?.applicationContext
                    val now = System.currentTimeMillis()
                    val cached = AccountDataCache.read(ctx, AccountCacheEntity.BLOCKLIST)
                    val raw = when {
                        // Room copy first (Part A3.11), and also when offline.
                        AccountDataCache.isFresh(cached, now) -> cached!!.json
                        // Offline, the bridge answers "[]", which would read as "no blocked contacts".
                        !hasBridgeMethod("getBlocklistJson") || !_bridgeStatus.value.engineReady ->
                            cached?.json ?: return@runCatching emptyList<BlockedContactUi>() to false
                        else -> try {
                            (Whatsbridge::class.java.getMethod("getBlocklistJson").invoke(null) as? String)
                                .orEmpty().ifBlank { "[]" }
                                .also { AccountDataCache.write(ctx, AccountCacheEntity.BLOCKLIST, it, now) }
                        } catch (t: Throwable) {
                            cached?.json ?: throw unwrapReflectFailure(t)
                        }
                    }
                    val arr = JSONArray(raw.ifBlank { "[]" })
                    val items = ArrayList<BlockedContactUi>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val jid = o.optString("jid")
                        if (jid.isBlank()) continue
                        items += BlockedContactUi(
                            jid = jid,
                            name = o.optString("name").trim(),
                            phone = o.optString("phone").trim(),
                            altJid = o.optString("alt_jid").trim()
                        )
                    }
                    items to true
                }
            }

        suspend fun setContactBlocked(jid: String, blocked: Boolean): Result<Unit> =
            withContext(Dispatchers.IO) {
                runCatching {
                    try {
                        Whatsbridge::class.java
                            .getMethod("setContactBlocked", String::class.java, Boolean::class.javaPrimitiveType!!)
                            .invoke(null, jid, blocked)
                    } catch (t: Throwable) {
                        throw unwrapReflectFailure(t)
                    }
                    // The list changed: the next open fetches it again.
                    AccountDataCache.clear(instance?.applicationContext, AccountCacheEntity.BLOCKLIST)
                    Unit
                }
            }

        private val accountSwitchInFlight = AtomicBoolean(false)

        suspend fun switchActiveAccount(
            context: Context,
            targetAccountId: String
        ): Result<Unit> = withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            AccountManager.init(appCtx)
            if (CallStateManager.uiState.value.phase != CallPhase.IDLE) {
                return@withContext Result.failure(IllegalStateException(appString(R.string.wa_realtime_end_active_call_before_switching_accounts)))
            }
            val cleanTarget = targetAccountId.trim().ifBlank { AccountManager.DEFAULT_ACCOUNT_ID }
            if (AccountManager.accounts.value.none { it.id == cleanTarget }) {
                return@withContext Result.failure(IllegalStateException(appString(R.string.wa_realtime_account_not_found)))
            }
            if (pendingViewOnceMigration == null &&
                cleanTarget == AccountManager.activeAccountId.value &&
                _bridgeStatus.value.engineReady
            ) {
                return@withContext Result.success(Unit)
            }
            if (!accountSwitchInFlight.compareAndSet(false, true)) {
                return@withContext Result.failure(IllegalStateException(appString(R.string.wa_realtime_account_switch_already_in_progress)))
            }
            try {
                bridgeLifecycleMutex.withLock {
                    if (pendingViewOnceMigration != null) {
                        cancelPendingViewOnceMigrationLocked(appCtx, restoreSourceBridge = false)
                    } else {
                        try {
                            Whatsbridge.shutdownClient()
                        } catch (_: UnsatisfiedLinkError) {
                            runCatching { Whatsbridge.disconnectClient() }
                        } catch (err: Throwable) {
                            Log.w(TAG, "shutdownClient warning during account switch: ${err.message}")
                        }
                    }

                    clearNotificationsAndSessionUiState(appCtx)
                    instance?.clearSessionCachesBeforeSwitch()
                    WaUiDatabase.closeAndResetInstance()

                    if (!AccountManager.setActiveAccount(appCtx, cleanTarget)) {
                        return@withLock Result.failure(IllegalStateException(appString(R.string.wa_realtime_unable_to_activate_account)))
                    }

                    reloadAccountScopedManagers(appCtx)
                    _bridgeStatus.value = BridgeStatus(
                        engineReady = false,
                        connectionState = "SWITCHING_ACCOUNT",
                        isAndroidCompanion = isAndroidCompanionEnabled(appCtx)
                    )

                    val svc = instance
                    if (svc != null) {
                        svc.rebindAfterAccountSwitch()
                    } else {
                        ensureStarted(appCtx)
                    }
                    Result.success(Unit)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "switchActiveAccount failed", t)
                Result.failure(t)
            } finally {
                accountSwitchInFlight.set(false)
            }
        }

        fun computeStorageStats(context: Context): WuppStorageStats {
            val appCtx = context.applicationContext
            AccountManager.init(appCtx)
            val uiDb = AccountManager.roomDatabaseFile(appCtx)
            val dataRoot = AccountManager.dataDir(appCtx)
            val rustDb = File(dataRoot, "wa_rust.db")
            val dbFiles = listOf(
                uiDb,
                File("${uiDb.absolutePath}-wal"),
                File("${uiDb.absolutePath}-shm"),
                rustDb,
                File("${rustDb.absolutePath}-wal"),
                File("${rustDb.absolutePath}-shm")
            )
            val dbBytes = dbFiles.sumOf { if (it.exists() && it.isFile) it.length() else 0L }
            val mediaRoot = File(dataRoot, "wa_vault")
            val vaultBytes = if (mediaRoot.exists()) {
                folderByteSize(mediaRoot)
            } else {
                listOf("media", "vault", "stickers")
                    .map { File(dataRoot, it) }
                    .sumOf { folderByteSize(it) }
            }
            val cacheBytes = folderByteSize(appCtx.cacheDir)
            return WuppStorageStats(
                dbBytes = dbBytes,
                vaultBytes = vaultBytes,
                tempCacheBytes = cacheBytes
            )
        }

        fun clearSafeTempCache(context: Context): Long {
            val appCtx = context.applicationContext
            val before = folderByteSize(appCtx.cacheDir)
            appCtx.cacheDir?.listFiles()?.forEach { child ->
                runCatching {
                    if (child.isDirectory) child.deleteRecursively() else child.delete()
                }
            }
            return before
        }

        private fun folderByteSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            if (dir.isFile) return dir.length()
            var total = 0L
            dir.walkTopDown().forEach { f ->
                if (f.isFile) total += f.length()
            }
            return total
        }

        private fun parseAccountPrivacyJson(
            raw: String,
            timerSec: Int,
            syncSupported: Boolean
        ): AccountPrivacyUi {
            val obj = JSONObject(raw.ifBlank { "{}" })
            return AccountPrivacyUi(
                lastSeen = obj.optString("lastSeen", "all").ifBlank { "all" },
                online = obj.optString("online", "all").ifBlank { "all" },
                profile = obj.optString("profile", "all").ifBlank { "all" },
                status = obj.optString("status", "contacts").ifBlank { "contacts" },
                groupAdd = obj.optString("groupAdd", "all").ifBlank { "all" },
                readReceipts = obj.optString("readReceipts", "all").ifBlank { "all" },
                callAdd = obj.optString("callAdd", "all").ifBlank { "all" },
                defaultDisappearingSec = timerSec,
                syncSupported = syncSupported
            )
        }
    }
}

data class OwnProfileUi(
    val ownJid: String = "",
    val phone: String = "",
    val pushName: String = "",
    val about: String = "",
    val syncSupported: Boolean = false
)

data class AccountPrivacyUi(
    val lastSeen: String = "all",
    val online: String = "all",
    val profile: String = "all",
    val status: String = "contacts",
    val groupAdd: String = "all",
    val readReceipts: String = "all",
    val callAdd: String = "all",
    val defaultDisappearingSec: Int = 0,
    val syncSupported: Boolean = false
)

data class BlockedContactUi(
    val jid: String,
    val name: String,
    val phone: String,
    val altJid: String = ""
)

data class WuppStorageStats(
    val dbBytes: Long = 0L,
    val vaultBytes: Long = 0L,
    val tempCacheBytes: Long = 0L
)

/**
 * A poll's options: [incoming] in order, then any option only the stored copy has (one someone
 * added later). The list never shrinks, whichever copy arrives first.
 */
internal fun mergePollOptions(incoming: List<String>, storedJson: String?): List<String> {
    val stored = runCatching {
        val arr = JSONArray(storedJson ?: return incoming)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())
    return (incoming + stored).distinct()
}

/**
 * A photo or video status posted in HD reaches us as two messages: the normal copy and an HD copy
 * that points back to it (its `hdParentId`). WhatsApp shows it once, so Wupp keeps one (#676):
 * - the HD copy is dropped when its normal copy is in the same batch or already saved;
 * - if the HD copy came first and is already saved, the normal copy is dropped instead.
 *
 * [items] are (status id, hdParentId) pairs, [isSaved] says whether a status is stored already,
 * and [savedHdCopyOf] gives the HD copy kept earlier for a normal copy, if known.
 * Returns each dropped id with the id kept in its place.
 */
internal fun hdStatusDuplicates(
    items: List<Pair<String, String>>,
    isSaved: (String) -> Boolean,
    savedHdCopyOf: (String) -> String? = { null }
): Map<String, String> {
    val inBatch = items.mapTo(HashSet()) { it.first }
    val dropped = LinkedHashMap<String, String>()
    for ((id, parent) in items) {
        if (parent.isBlank() || parent == id) continue
        if (isSaved(id) && !isSaved(parent)) {
            // The HD copy came first and is on screen already, so it stays.
            if (parent in inBatch) dropped[parent] = id
        } else if (parent in inBatch || isSaved(parent)) {
            dropped[id] = parent
        }
    }
    for ((id, parent) in items) {
        if (parent.isNotBlank() || id in dropped || isSaved(id)) continue
        val hdCopy = savedHdCopyOf(id) ?: continue
        if (hdCopy != id && isSaved(hdCopy)) dropped[id] = hdCopy
    }
    return dropped
}

/** Longest the app keeps a download spinning while the bridge still reports it in progress. */
internal const val MEDIA_DOWNLOAD_MAX_WAIT_MS = 90_000L

internal fun shouldAllowMediaDownloadRequest(
    isAlreadyDownloading: Boolean,
    userInitiated: Boolean,
    elapsedSinceStartMs: Long,
    manualRetryGraceMs: Long = 4_000L
): Boolean {
    if (!isAlreadyDownloading) return true
    return userInitiated && elapsedSinceStartMs >= manualRetryGraceMs
}

internal fun isViewOnceSupportedForMediaType(
    msgType: String,
    isGif: Boolean = false
): Boolean {
    if (isGif) return false
    return when (msgType.trim().uppercase()) {
        "IMAGE", "VIDEO", "PTT", "AUDIO" -> true
        else -> false
    }
}

/** Only real people get presence: not groups, channels, broadcasts, bots or your own chat. */
internal fun isPresenceSubscribable(jid: String, ownJid: String): Boolean {
    if (jid.isBlank()) return false
    val isPerson = jid.endsWith("@s.whatsapp.net") || jid.endsWith("@lid")
    if (!isPerson) return false
    val ownUser = ownJid.substringBefore("@").substringBefore(":")
    return ownUser.isBlank() || jid.substringBefore("@").substringBefore(":") != ownUser
}

private const val KEY_STICKER_GALLERY_CLEANUP_DONE = "sticker_gallery_cleanup_v1"

/** True for sticker messages, which must never be mirrored into the phone gallery. */
internal fun isStickerMedia(msgType: String, mediaType: String): Boolean =
    msgType.equals("STICKER", ignoreCase = true) || mediaType.equals("STICKER", ignoreCase = true)

/** Hidden when Ghost Mode is on, or when no Wupp screen is open (#119). */
internal fun effectiveGhostPresence(userGhostMode: Boolean, appVisible: Boolean): Boolean = userGhostMode || !appVisible
