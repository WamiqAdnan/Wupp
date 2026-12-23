package com.wa.beastclient.ui

import com.wa.beastclient.R

import com.wa.beastclient.core.appicon.AppIcon
import com.wa.beastclient.core.appicon.AppIconManager
import com.wa.beastclient.core.i18n.appString

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.wa.beastclient.core.service.BridgeStatus
import com.wa.beastclient.core.service.GroupMemberSync
import com.wa.beastclient.data.db.displayJid
import com.wa.beastclient.core.service.OutboundReservation
import com.wa.beastclient.core.service.PairCodeError
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.ui.components.OutboundAlbumSlot
import com.wa.beastclient.core.update.AppReleaseInfo
import com.wa.beastclient.core.update.UpdateUiState
import com.wa.beastclient.core.update.WuppUpdater
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.GroupReceiptEntity
import com.wa.beastclient.data.db.MessageEditEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.MessageKeysetPagingSource
import com.wa.beastclient.data.db.MessagePageStart
import com.wa.beastclient.data.db.MessagePagerControl
import com.wa.beastclient.data.db.MessageRow
import com.wa.beastclient.data.db.MessageReactionEntity
import com.wa.beastclient.data.db.PresenceLogEntity
import com.wa.beastclient.data.db.ProfileHistoryEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.data.media.BuiltinSticker
import com.wa.beastclient.data.media.CuppyPackManager
import com.wa.beastclient.data.media.CustomStickerItem
import com.wa.beastclient.data.media.CustomStickerStore
import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.data.media.extensionOfName
import com.wa.beastclient.data.media.outboundDocumentName
import com.wa.beastclient.data.media.OutboundVideoPreparer
import com.wa.beastclient.data.media.OutboundVideoResult
import com.wa.beastclient.data.media.VideoSendAction
import com.wa.beastclient.data.media.VideoSendPolicy
import com.wa.beastclient.data.media.OpusOggVoiceRecorder
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.data.media.hasExtractableAudioTrack
import com.wa.beastclient.data.media.FavoriteStickerRecord
import com.wa.beastclient.data.media.SoundPoolManager
import com.wa.beastclient.data.media.StickerFavoritesStore
import com.wa.beastclient.data.media.collectStickerLookupKeys
import com.wa.beastclient.data.media.isStickerMatchedByFavoriteKeys
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.drafts.ChatDraftManager
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.ChatListStore
import com.wa.beastclient.domain.mentions.UnreadMentionEntry
import com.wa.beastclient.domain.mentions.UnreadMentionManager
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.ScheduledMessageManager
import com.wa.beastclient.domain.accounts.WuppAccount
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.domain.security.AppLockConfig
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.settings.SettingsBackupManager
import com.wa.beastclient.domain.settings.SettingsBackupPending
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.EffectiveChatPrivacy
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.PrimaryHeartbeatStatus
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.components.StagedOutboundMedia
import com.wa.beastclient.ui.components.probeVideoMetadata
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import com.wa.beastclient.core.flow.throttleLatest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Key of the "list:<id>" choice in the "Chats opens on" setting (#537). */
internal const val DEFAULT_FILTER_LIST_PREFIX = "list:"

/** Chips the Chats tab can open on (#537). Locked, Deleted and Edited always need a tap. */
internal val DEFAULT_FILTER_CHIPS = listOf(HomeFilterChip.ALL, HomeFilterChip.UNREAD, HomeFilterChip.FAVORITES)

/**
 * The chip and list the Chats tab opens on, from the saved [key]. A list that was deleted, or
 * a key we don't know, falls back to All.
 */
internal fun resolveDefaultHomeFilter(key: String, listIds: Collection<String>): Pair<HomeFilterChip, String?> {
    if (key.startsWith(DEFAULT_FILTER_LIST_PREFIX)) {
        val id = key.removePrefix(DEFAULT_FILTER_LIST_PREFIX)
        return HomeFilterChip.ALL to id.takeIf { it in listIds }
    }
    val chip = DEFAULT_FILTER_CHIPS.firstOrNull { it.name == key } ?: HomeFilterChip.ALL
    return chip to null
}

enum class HomeFilterChip(@androidx.annotation.StringRes val labelRes: Int) {
    ALL(R.string.home_filter_all),
    UNREAD(R.string.home_filter_unread),
    FAVORITES(R.string.home_filter_favorites),
    GROUPS(R.string.nav_groups),
    LOCKED(R.string.home_filter_locked),
    DELETED(R.string.message_history_deleted),
    EDITED(R.string.ui_chat_peek_popup_edited);

    val label: String get() = appString(labelRes)
}

internal const val MAX_PINNED_CHATS = 3

/** Gap between WhatsApp mute syncs when a whole list is muted at once (#533). */
internal const val LIST_MUTE_SYNC_GAP_MS = 400L

internal const val INVITE_KIND_CHANNEL = "channel"
internal const val INVITE_KIND_GROUP = "group"

/** What a channel or group invite link points at, before following / joining. */
data class InviteLinkPreview(
    val kind: String,
    val code: String,
    val jid: String,
    val name: String,
    val description: String,
    val size: Long,
    val needsApproval: Boolean,
    val alreadyMember: Boolean
)

/**
 * Wupp-only pins sort below WhatsApp's synced pins (#352). Synced pins use a timestamp (>= 0), so
 * local ones get a negative order; newer local pins still come first.
 */
internal const val LOCAL_PIN_ORDER_BASE = -4_000_000_000_000L

/** True for a chat shown pinned only because of a Wupp-only pin. */
internal fun ChatEntity.isLocalPin(): Boolean = isPinned && pinOrder < 0L

/** Marks chats pinned in Wupp only so lists sort and badge them like pinned chats (#352). */
internal fun applyLocalPins(
    chats: List<ChatEntity>,
    localPins: Map<String, Long>,
    aliasToCanonical: Map<String, String> = emptyMap()
): List<ChatEntity> {
    if (localPins.isEmpty()) return chats
    val resolved = resolveLocalPinKeys(localPins, aliasToCanonical)
    return chats.map { chat ->
        val pinnedAt = resolved[chat.jid]
        if (pinnedAt != null && !chat.isPinned) {
            chat.copy(isPinned = true, pinOrder = LOCAL_PIN_ORDER_BASE + pinnedAt.coerceIn(0L, 3_000_000_000_000L))
        } else {
            chat
        }
    }
}

/**
 * A chat can move from its @lid id to its phone number id after it was pinned in Wupp. Map the
 * stored keys to the chat's current id so the pin doesn't vanish on its own.
 */
internal fun resolveLocalPinKeys(
    localPins: Map<String, Long>,
    aliasToCanonical: Map<String, String>
): Map<String, Long> {
    if (aliasToCanonical.isEmpty()) return localPins
    val out = HashMap<String, Long>(localPins.size)
    localPins.forEach { (jid, at) ->
        val key = aliasToCanonical[jid]?.takeIf { it.isNotBlank() } ?: jid
        out[key] = maxOf(out[key] ?: 0L, at)
    }
    return out
}

/**
 * A community's announcement group has no picture of its own; WhatsApp shows the community's.
 * Do the same so it isn't a blank avatar (#395). Local only, nothing is fetched.
 */
internal fun inheritCommunityAvatars(chats: List<ChatEntity>): List<ChatEntity> {
    val parentAvatars = chats.asSequence()
        .filter { it.isCommunityParent && !it.avatarPath.isNullOrBlank() }
        .associate { it.jid to it.avatarPath }
    if (parentAvatars.isEmpty()) return chats
    return chats.map { chat ->
        val inherited = if (chat.avatarPath.isNullOrBlank() && chat.isDefaultSubgroup) parentAvatars[chat.parentGroupJid] else null
        if (inherited != null) chat.copy(avatarPath = inherited) else chat
    }
}

/** Stored local pin keys that point at [jid], directly or through an old alias. */
internal fun localPinKeysFor(
    jid: String,
    localPins: Map<String, Long>,
    aliasToCanonical: Map<String, String>
): List<String> = localPins.keys.filter { it == jid || aliasToCanonical[it] == jid }

/** The chat as the lists show it: pinned when it has a Wupp-only pin too. */
internal fun ChatEntity.withLocalPins(
    localPins: Map<String, Long>,
    aliasToCanonical: Map<String, String> = emptyMap()
): ChatEntity = if (isPinned || localPins.isEmpty()) this else applyLocalPins(listOf(this), localPins, aliasToCanonical).first()

internal fun canPinMoreChats(
    chats: List<ChatEntity>,
    targetJids: Collection<String>
): Boolean {
    val alreadyPinnedSet = chats
        .filter {
            it.isPinned &&
                !it.isCommunityParent &&
                !it.jid.endsWith("@newsletter") &&
                it.jid != "status@broadcast" &&
                !it.jid.endsWith("@broadcast")
        }
        .mapTo(HashSet()) { it.jid }
    val additionalPins = targetJids
        .asSequence()
        .filter {
            it.isNotBlank() &&
                !it.endsWith("@newsletter") &&
                it != "status@broadcast" &&
                !it.endsWith("@broadcast") &&
                it !in alreadyPinnedSet
        }
        .distinct()
        .count()
    return alreadyPinnedSet.size + additionalPins <= MAX_PINNED_CHATS
}

/** Archived-screen scope: only honored when chats and groups are shown in separate tabs. */
internal fun resolveArchivedGroupFilter(separateGroupsAndChats: Boolean, requested: Boolean?): Boolean? =
    if (separateGroupsAndChats) requested else null

/** Archived threads for one tab: null = all, false = chats only, true = groups only. */
internal fun archivedThreadsFor(threads: List<ChatEntity>, groupFilter: Boolean?): List<ChatEntity> =
    if (groupFilter == null) threads else threads.filter { it.isGroup == groupFilter }

internal fun filterHomeThreads(
    chats: List<ChatEntity>,
    chip: HomeFilterChip,
    query: String,
    hideLocked: Boolean,
    groupFilter: Boolean? = null,
    includeCommunityParents: Boolean = false,
    listJids: Set<String>? = null,
    lidToPn: Map<String, String> = emptyMap()
): List<ChatEntity> {
    val pnToLid = if (listJids != null && lidToPn.isNotEmpty()) lidToPn.entries.associate { (k, v) -> v to k } else emptyMap()
    val chatThreads = chats.filter {
        // Communities live in their own tab; if that tab is hidden they show here instead (#395).
        (!it.isCommunityParent || (includeCommunityParents && it.isGroup)) &&
            !it.jid.endsWith("@newsletter") &&
            it.jid != "status@broadcast" &&
            !it.jid.endsWith("@broadcast") &&
            !it.isPhantomEmptyDm() &&
            !(it.name.startsWith("@") && it.lastMessagePreview.isBlank()) &&
            (groupFilter == null || it.isGroup == groupFilter)
    }
    val effectiveChip = if (groupFilter != null && chip == HomeFilterChip.GROUPS) {
        HomeFilterChip.ALL
    } else {
        chip
    }
    val byChip = when (effectiveChip) {
        HomeFilterChip.ALL -> chatThreads.filter { !hideLocked || !it.isLocked }
        HomeFilterChip.UNREAD -> chatThreads.filter { (!hideLocked || !it.isLocked) && it.unreadCount > 0 }
        HomeFilterChip.FAVORITES -> chatThreads.filter { (!hideLocked || !it.isLocked) && it.isFavorite }
        HomeFilterChip.GROUPS -> chatThreads.filter { (!hideLocked || !it.isLocked) && it.isGroup }
        HomeFilterChip.LOCKED -> if (hideLocked) emptyList() else chatThreads.filter { it.isLocked }
        HomeFilterChip.DELETED -> chatThreads.filter { (!hideLocked || !it.isLocked) && (it.hasDeletedMessages || it.lastMessageIsDeleted) }
        HomeFilterChip.EDITED -> chatThreads.filter { (!hideLocked || !it.isLocked) && it.hasEditedMessages }
    }.let { rows ->
        // One of your own lists (#279). A chat saved under its phone number still matches after
        // it moves to its @lid id, and the other way round.
        if (listJids == null) rows
        else rows.filter { chat ->
            chat.jid in listJids ||
                lidToPn[chat.jid]?.let { it in listJids } == true ||
                pnToLid[chat.jid]?.let { it in listJids } == true
        }
    }
    val q = query.trim().lowercase()
    val filtered = if (q.isEmpty()) byChip
    else byChip.filter {
        it.name.lowercase().contains(q) ||
            it.jid.lowercase().contains(q) ||
            it.lastMessagePreview.lowercase().contains(q) ||
            (it.isGroup && it.lastMessageSenderName.lowercase().contains(q))
    }
    val recency = compareByDescending<ChatEntity> { it.isPinned }
        .thenByDescending { if (it.isPinned) it.pinOrder else 0L }
        .thenByDescending { it.lastMessageTimestamp }
    if (q.isEmpty()) return filtered.sortedWith(recency)
    // While searching, people and groups whose name matches come before chats that only matched
    // through their last message, like the official app (#394).
    return filtered.sortedWith(compareBy<ChatEntity> { searchNameRank(it.name, it.jid, q) }.then(recency))
}

/** Unread chats on the Chats tab, and on the Groups tab when groups have their own tab (else 0). */
data class HomeUnreadCounts(val chats: Int = 0, val groups: Int = 0)

/**
 * The tab badges and the Unread chip all come from here. Each count is exactly the number of rows
 * the Unread chip lists (same filter, no search, no list picked), so the badge, the chip and the
 * list can't disagree. They used to be three copies of the rule that had drifted apart.
 */
internal fun computeHomeUnreadCounts(
    chats: List<ChatEntity>,
    hideLocked: Boolean,
    separateGroupsAndChats: Boolean,
    includeCommunityParents: Boolean
): HomeUnreadCounts {
    fun unreadRows(groupFilter: Boolean?): Int = filterHomeThreads(
        chats = chats,
        chip = HomeFilterChip.UNREAD,
        query = "",
        hideLocked = hideLocked,
        groupFilter = groupFilter,
        includeCommunityParents = includeCommunityParents
    ).size
    return HomeUnreadCounts(
        chats = unreadRows(if (separateGroupsAndChats) false else null),
        groups = if (separateGroupsAndChats) unreadRows(true) else 0
    )
}

/** 0 = name starts with the query, 1 = a word starts with it, 2 = name contains it, 3 = number, 4 = message only. */
internal fun searchNameRank(name: String, jid: String, lowerQuery: String): Int {
    val n = name.lowercase()
    val digits = lowerQuery.filter { it.isDigit() }
    return when {
        n.startsWith(lowerQuery) -> 0
        n.split(' ', '-', '_', '.').any { it.startsWith(lowerQuery) } -> 1
        n.contains(lowerQuery) -> 2
        digits.length >= 3 && jid.substringBefore("@").contains(digits) -> 3
        else -> 4
    }
}

/** Address-book contacts that match [query] but have no chat yet, best matches first. */
internal fun searchContactsWithoutChat(
    contacts: List<com.wa.beastclient.data.db.ContactEntity>,
    chatJids: Set<String>,
    query: String,
    limit: Int = 8
): List<com.wa.beastclient.data.db.ContactEntity> {
    val q = query.trim().lowercase()
    if (q.length < 2) return emptyList()
    val digits = q.filter { it.isDigit() }
    return contacts.asSequence()
        .filter { c ->
            !c.jid.endsWith("@g.us") && !c.jid.endsWith("@newsletter") && !c.jid.endsWith("@broadcast") &&
                c.jid !in chatJids && c.name.isNotBlank() &&
                (c.name.lowercase().contains(q) || (digits.length >= 3 && c.jid.substringBefore("@").contains(digits)))
        }
        .sortedWith(compareBy<com.wa.beastclient.data.db.ContactEntity> { searchNameRank(it.name, it.jid, q) }.thenBy { it.name.lowercase() })
        .distinctBy { it.jid }
        .take(limit)
        .toList()
}

internal fun resolveEffectiveMediaMimeType(
    rawMimeType: String?,
    detectedMimeType: String?
): String {
    val raw = rawMimeType?.trim().orEmpty()
    val detected = detectedMimeType?.trim().orEmpty()
    val rawSpecific = raw.isNotEmpty() &&
        !raw.equals("*/*", ignoreCase = true) &&
        !raw.endsWith("/*") &&
        !raw.equals("application/octet-stream", ignoreCase = true)
    if (rawSpecific) return raw
    val detectedUseful = detected.isNotEmpty() &&
        !detected.equals("*/*", ignoreCase = true) &&
        !detected.equals("application/octet-stream", ignoreCase = true)
    if (detectedUseful) return detected
    if (raw.isNotEmpty() && !raw.equals("*/*", ignoreCase = true)) return raw
    return "application/octet-stream"
}

/**
 * How often the chat, contact and call lists may refresh. Room re-runs a list query on every
 * write to its table, which during history sync is hundreds of times a second.
 */
private const val DB_LIST_THROTTLE_MS = 250L

/** Give up pre-loading a pressed chat after this long (the chat screen loads it anyway). */
private const val PREWARM_TIMEOUT_MS = 2_000L

/** How many chats from the top of Home get their newest messages loaded while Home is idle. */
internal const val TOP_CHAT_PREWARM_COUNT = 4

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val dao: WaDao
        get() = WaUiDatabase.getInstance(appContext).waDao()

    val accounts: StateFlow<List<WuppAccount>> = AccountManager.accounts
    val activeAccountId: StateFlow<String> = AccountManager.activeAccountId
    val accountGeneration: StateFlow<Long> = AccountManager.accountGeneration

    private val _isSwitchingAccount = MutableStateFlow(false)
    val isSwitchingAccount: StateFlow<Boolean> = _isSwitchingAccount.asStateFlow()

    private val activeDaoFlow: Flow<WaDao> = AccountManager.accountGeneration
        .map { WaUiDatabase.getInstance(appContext).waDao() }

    val stealthConfig: StateFlow<GlobalStealthConfig> = StealthMatrixManager.config
    val chatDrafts: StateFlow<Map<String, String>> = ChatDraftManager.drafts
    val unreadMentionsByChat: StateFlow<Map<String, List<UnreadMentionEntry>>> =
        UnreadMentionManager.unreadMentionsByChat
    val appLockConfig: StateFlow<AppLockConfig> = AppLockManager.config
    val isAppLocked: StateFlow<Boolean> = AppLockManager.isLocked
    val bridgeStatus: StateFlow<BridgeStatus> = WaRealtimeService.bridgeStatus
    val updateState: StateFlow<UpdateUiState> = WuppUpdater.state
    val autoUpdateEnabled: StateFlow<Boolean> = WuppUpdater.autoCheckEnabled
    val includePreReleases: StateFlow<Boolean> = WuppUpdater.includePreReleases
    val showUpdatePrompt: StateFlow<Boolean> = WuppUpdater.showPromptDialog
    val updatePopupEnabled: StateFlow<Boolean> = WuppUpdater.promptEnabled

    val lockedChatsRevealed: StateFlow<Boolean> = AppLockManager.lockedChatsRevealed
    val unlockedChats: StateFlow<Set<String>> = AppLockManager.unlockedChats

    /** Locked chats' JIDs; null until the first read, so nothing shows before we know (#649). */
    val lockedChatJids: StateFlow<Set<String>?> = activeDaoFlow
        .flatMapLatest { it.observeLockedChatJids() }
        .map<List<String>, Set<String>?> { it.toSet() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** True while the separate Archived chats screen is open (Home never mixes archived chats in). */
    private val _archivedScreenOpen = MutableStateFlow(false)
    val archivedScreenOpen: StateFlow<Boolean> = _archivedScreenOpen.asStateFlow()

    /**
     * Which archived threads the Archived screen shows: null = all, false = chats only, true = groups only.
     * Only used when "Separate chats and groups" is on; otherwise the screen always shows everything.
     */
    private val _archivedScreenGroupFilter = MutableStateFlow<Boolean?>(null)

    private val _selectedFilter = MutableStateFlow(HomeFilterChip.ALL)
    val selectedFilter: StateFlow<HomeFilterChip> = _selectedFilter.asStateFlow()

    private val _selectedGroupsFilter = MutableStateFlow(HomeFilterChip.ALL)
    val selectedGroupsFilter: StateFlow<HomeFilterChip> = _selectedGroupsFilter.asStateFlow()

    /** Your own chat lists (#279) and which one each Home tab is showing (null = none). */
    val chatLists: StateFlow<List<ChatList>> = ChatListStore.observe(appContext)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    private val _selectedListId = MutableStateFlow<String?>(null)
    val selectedListId: StateFlow<String?> = _selectedListId.asStateFlow()
    private val _selectedGroupsListId = MutableStateFlow<String?>(null)
    val selectedGroupsListId: StateFlow<String?> = _selectedGroupsListId.asStateFlow()

    /** Opens the Chats tab on the chip or list picked in Home appearance (#537). */
    private fun applyDefaultHomeFilter() {
        // With the chips hidden there would be no way back to All, so it always opens there.
        val key = if (HomeAppearanceManager.config.value.showFilterChips) {
            StealthMatrixManager.config.value.defaultHomeFilter
        } else {
            HomeFilterChip.ALL.name
        }
        val (chip, listId) = resolveDefaultHomeFilter(key, ChatListStore.current(appContext).map { it.id })
        _selectedFilter.value = chip
        _selectedListId.value = listId
    }

    private val _homeSearchQuery = MutableStateFlow("")
    val homeSearchQuery: StateFlow<String> = _homeSearchQuery.asStateFlow()

    private val _rawFtsSearchResults = MutableStateFlow<List<MessageEntity>>(emptyList())

    private val _bulkVerifyOutput = MutableStateFlow<String?>(null)
    val bulkVerifyOutput: StateFlow<String?> = _bulkVerifyOutput.asStateFlow()

    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()
    private val _isVoiceRecordingPaused = MutableStateFlow(false)
    val isVoiceRecordingPaused: StateFlow<Boolean> = _isVoiceRecordingPaused.asStateFlow()
    private var activeRecorder: MediaRecorder? = null
    private var activeOpusRecorder: OpusOggVoiceRecorder? = null
    private var activeRecordingFile: File? = null
    private var recordingStartMs: Long = 0L
    private var accumulatedRecordingMs: Long = 0L

    /** One chat's cached message pages and the control that moves them (Part A3.5). */
    private class ChatPager(val pages: Flow<PagingData<MessageRow>>, val control: MessagePagerControl)

    private val pagerFlowCache = object : LinkedHashMap<String, ChatPager>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, ChatPager>?
        ): Boolean = size > 12
    }

    private val _participantMeta = MutableStateFlow<Map<String, ResolvedParticipantUi>>(emptyMap())
    val participantMeta: StateFlow<Map<String, ResolvedParticipantUi>> = _participantMeta.asStateFlow()

    private val _quotedMsgMeta = MutableStateFlow<Map<String, QuotedSenderMeta>>(emptyMap())
    val quotedMsgMeta: StateFlow<Map<String, QuotedSenderMeta>> = _quotedMsgMeta.asStateFlow()

    init {
        AccountManager.init(appContext)
        ChatDraftManager.init(appContext)
        UnreadMentionManager.init(appContext)
        HomeAppearanceManager.init(appContext)
        StealthMatrixManager.init(appContext)
        AppLockManager.init(appContext)
        WuppUpdater.init(appContext)
        applyDefaultHomeFilter()
        viewModelScope.launch {
            WuppUpdater.checkForUpdates(appContext, silent = true)
        }
        viewModelScope.launch {
            AppLockManager.isLocked.collect { locked ->
                if (locked) {
                    AppLockManager.setLockedChatsRevealed(false)
                }
            }
        }
        viewModelScope.launch {
            AppLockManager.lockedChatsRevealed.collect { revealed ->
                if (!revealed) {
                    if (_selectedFilter.value == HomeFilterChip.LOCKED) {
                        _selectedFilter.value = HomeFilterChip.ALL
                    }
                    if (_selectedGroupsFilter.value == HomeFilterChip.LOCKED) {
                        _selectedGroupsFilter.value = HomeFilterChip.ALL
                    }
                }
            }
        }
        viewModelScope.launch {
            AccountManager.accountGeneration.drop(1).collect {
                synchronized(pagerFlowCache) {
                    pagerFlowCache.clear()
                }
                _rawFtsSearchResults.value = emptyList()
                _homeSearchQuery.value = ""
                _bulkVerifyOutput.value = null
                AppLockManager.setLockedChatsRevealed(false)
                ChatDraftManager.reloadForActiveAccount()
                UnreadMentionManager.reloadForActiveAccount()
                _selectedGroupsFilter.value = HomeFilterChip.ALL
                _selectedGroupsListId.value = null
                applyDefaultHomeFilter()
                _archivedScreenOpen.value = false
                _archivedScreenGroupFilter.value = null
                _participantMeta.value = emptyMap()
                _quotedMsgMeta.value = emptyMap()
                viewModelScope.launch(Dispatchers.IO) {
                    purgeExpiredStatuses()
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            purgeExpiredStatuses()
        }
    }

    val heartbeatStatus: StateFlow<PrimaryHeartbeatStatus> = stealthConfig
        .map { StealthMatrixManager.computeHeartbeatStatus(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StealthMatrixManager.computeHeartbeatStatus())

    // Part A3.6: the one chat list query. Typing, online and last seen aren't in it (they're in
    // ChatLiveState), so it reloads for real changes only: a message, a read, a pin, a rename.
    private val allChatsIncludingArchived: StateFlow<List<ChatEntity>> = activeDaoFlow
        .flatMapLatest { it.observeChatList() }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        // Settings restored from a backup can name chats that were not synced yet. Apply those
        // chat settings once the chats show up. collectLatest + delay acts as a debounce.
        viewModelScope.launch {
            allChatsIncludingArchived.collectLatest { chats ->
                if (chats.isEmpty() || !SettingsBackupPending.hasAny(appContext)) return@collectLatest
                kotlinx.coroutines.delay(1500)
                // Take the account and its database together, and finish the pass even if a new
                // chat-list emission (often caused by our own writes) arrives meanwhile.
                val accountId = AccountManager.activeAccountId.value
                val activeDao = dao
                val ownJid = SettingsBackupManager.currentOwnJid(bridgeStatus.value.ownJid)
                val jids = chats.mapTo(HashSet(chats.size * 2)) { it.jid }
                withContext(kotlinx.coroutines.NonCancellable) {
                    try {
                        SettingsBackupManager.applyPendingChatSettings(appContext, activeDao, accountId, ownJid, jids)
                    } catch (e: Exception) {
                        // Entries stay pending and the next chat-list change tries again.
                    }
                }
            }
        }
    }

    /** Chats that aren't archived, in list order. Taken from the one query, not a second one. */
    val allChats: StateFlow<List<ChatEntity>> = allChatsIncludingArchived
        .map { chats -> chats.filterNot { it.isArchived } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val hiddenLockedJids: StateFlow<Set<String>> = combine(
        allChatsIncludingArchived,
        appLockConfig,
        lockedChatsRevealed
    ) { chats, lockCfg, revealed ->
        if (!AppLockManager.shouldHideLockedChats(lockCfg, revealed)) emptySet()
        else chats.asSequence()
            .filter { it.isLocked }
            .flatMap { chat ->
                val bare = chat.jid.substringBefore("@").substringBefore(":")
                if (bare.isNotBlank()) sequenceOf(chat.jid, bare) else sequenceOf(chat.jid)
            }
            .toSet()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    val ftsSearchResults: StateFlow<List<MessageEntity>> = combine(
        _rawFtsSearchResults,
        hiddenLockedJids
    ) { hits, hiddenJids ->
        if (hiddenJids.isEmpty()) hits
        else hits.filter { it.chatJid !in hiddenJids && it.chatJid.substringBefore("@").substringBefore(":") !in hiddenJids }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allContacts: StateFlow<List<ContactEntity>> = activeDaoFlow
        .flatMapLatest { it.observeContacts() }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val lidToPnMap: StateFlow<Map<String, String>> = WaRealtimeService.lidToPnFlow
    val forwardProgress: StateFlow<WaRealtimeService.ForwardProgress?> = WaRealtimeService.forwardProgress

    /**
     * Groups whose last message came from someone you haven't saved. The Home list puts
     * "~ " before their name, like WhatsApp. Worked out on the phone; nothing is asked
     * from the server.
     */
    val groupsWithUnsavedLastSender: StateFlow<Set<String>> = activeDaoFlow
        .flatMapLatest { d -> combine(d.observeGroupLastSenders(), d.observeSavedContactJids()) { rows, savedJids -> rows to savedJids } }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .map { (rows, savedJids) ->
            if (rows.isEmpty()) return@map emptySet()
            val saved = savedJids.asSequence().map { normalizeSenderJid(it) }.toHashSet()
            val senders = rows.map { normalizeSenderJid(it.senderJid) }
            val aliases = runCatching {
                WaRealtimeService.findKnownAliasesForBatch(appContext, senders.filter { it !in saved })
            }.getOrDefault(emptyMap())
            groupsWithUnsavedSender(rows, saved, aliases)
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    /**
     * Saved or not, per chat, as the bridge's own contact store says (the saved names synced from
     * your phone). It survives a fresh app database, when the contacts table is still empty.
     * Per account; a contact you save later shows up through the contacts table instead.
     */
    private val bridgeSavedByJid = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private var bridgeSavedAccount: Any? = null

    /** Jids from [jids] that the bridge knows under a saved name; null when it can't tell. */
    private fun bridgeSavedJids(jids: List<String>, account: Any): Set<String>? {
        if (bridgeSavedAccount !== account) {
            bridgeSavedByJid.clear()
            bridgeSavedAccount = account
        }
        val unknown = jids.filter { !bridgeSavedByJid.containsKey(it) }
        for (chunk in unknown.chunked(80)) {
            val raw = runCatching { WaRealtimeService.resolveParticipantNamesJson(chunk.joinToString(",")) }.getOrNull()
            val obj = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
            // No answer (bridge not ready): don't guess, or every chat would get a "~".
            if (obj == null || obj.length() == 0) return null
            for (jid in chunk) {
                val item = obj.optJSONObject(jid)
                if (item != null) bridgeSavedByJid[jid] = item.optString("savedName").isNotBlank()
            }
        }
        return jids.filterTo(HashSet()) { bridgeSavedByJid[it] == true }
    }

    /**
     * Private chats with someone you haven't saved, so the chat list can show "~ Name" like
     * WhatsApp does for unsaved people. Saved means saved in the contacts table (as for
     * [groupsWithUnsavedLastSender]) or under a saved name in the bridge's contact store.
     */
    val unsavedPrivateChats: StateFlow<Set<String>> = activeDaoFlow
        .flatMapLatest { d ->
            combine(d.observePersonChatJids(), d.observeSavedContactJids()) { chatJids, savedJids ->
                Triple(d, chatJids, savedJids)
            }
        }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .map { (account, chatJids, savedJids) ->
            val saved = savedJids.asSequence().map { normalizeSenderJid(it) }.toHashSet()
            val people = chatJids.asSequence().filter { isPersonChatJid(it) }.map { normalizeSenderJid(it) }.toList()
            val aliases = runCatching {
                WaRealtimeService.findKnownAliasesForBatch(appContext, people.filter { it !in saved })
            }.getOrDefault(emptyMap())
            val candidates = people.filter { it !in saved && aliases[it]?.let { a -> normalizeSenderJid(a) in saved } != true }
            if (candidates.isEmpty()) return@map emptySet()
            val fromBridge = bridgeSavedJids(candidates, account) ?: return@map emptySet()
            unsavedPersonChats(people, saved + fromBridge, aliases)
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    val callLogs: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeCallLogs() }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** File path → SHA-256 of its bytes, so each sticker file is hashed only once. */
    private val stickerFileHashCache = ConcurrentHashMap<String, String>()

    val recentGifs: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeRecentGifs() }
        .throttleLatest(DB_LIST_THROTTLE_MS)
        .map { list -> list.filter { File(it.localMediaPath.orEmpty()).length() > 0L } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val recentStickers: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeRecentStickers() }
        .map { list ->
            list.filter { !it.localMediaPath.isNullOrBlank() && File(it.localMediaPath).exists() }
                // Every send stores its own copy of the sticker and no hash is saved for it,
                // so the same sticker sent several times showed up several times. Compare the
                // files' bytes instead.
                .distinctBy { msg ->
                    val path = msg.localMediaPath.orEmpty()
                    stickerFileHashCache.getOrPut(path) {
                        runCatching { EagerMediaVault.computeSha256(File(path)) }.getOrDefault(path)
                    }
                }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val allLocalStickers: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeAllLocalStickers() }
        .map { list ->
            list.filter { !it.localMediaPath.isNullOrBlank() && File(it.localMediaPath).exists() }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val stickerFavoritesStore = StickerFavoritesStore.getInstance(appContext)

    val favoriteStickerKeys: StateFlow<Set<String>> = stickerFavoritesStore.favorites

    val favoriteStickers: StateFlow<List<MessageEntity>> = combine(
        allLocalStickers,
        stickerFavoritesStore.records,
        favoriteStickerKeys
    ) { stickers, records, favKeys ->
        resolveFavoriteStickerEntities(
            allLocalStickers = stickers,
            favoriteRecords = records,
            favoriteKeys = favKeys
        )
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val cuppyStickers: StateFlow<List<BuiltinSticker>> = flow {
        emit(CuppyPackManager.getCuppyStickers(appContext))
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val customStickerStore = CustomStickerStore.getInstance(appContext)
    val customStickers: StateFlow<List<CustomStickerItem>> = customStickerStore.stickers

    /**
     * Every archived chat and group that can be shown (same rules as Home: no channels, broadcasts,
     * community parents or empty placeholder chats; locked chats hidden while locked).
     * Archived row counts and the Archived screen both come from this list, so they always agree.
     */
    val allArchivedThreads: StateFlow<List<ChatEntity>> = combine(
        allChatsIncludingArchived,
        appLockConfig,
        lockedChatsRevealed
    ) { chats, lockCfg, revealed ->
        filterHomeThreads(
            chats = chats.filter { it.isArchived },
            chip = HomeFilterChip.ALL,
            query = "",
            hideLocked = AppLockManager.shouldHideLockedChats(lockCfg, revealed)
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Chats-only / groups-only / everything, depending on which tab opened the Archived screen. */
    val archivedScreenGroupFilter: StateFlow<Boolean?> = combine(
        _archivedScreenGroupFilter,
        stealthConfig
    ) { requested, stealth ->
        resolveArchivedGroupFilter(stealth.separateGroupsAndChats, requested)
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** What the Archived screen lists right now. */
    val archivedChats: StateFlow<List<ChatEntity>> = combine(
        allArchivedThreads,
        archivedScreenGroupFilter
    ) { threads, groupFilter ->
        archivedThreadsFor(threads, groupFilter)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val hiddenLockedChatsCount: StateFlow<Int> = combine(
        allChats,
        appLockConfig,
        lockedChatsRevealed
    ) { chats, lockCfg, revealed ->
        if (!AppLockManager.shouldHideLockedChats(lockCfg, revealed)) 0
        else chats.count {
            it.isLocked &&
                !it.isCommunityParent &&
                !it.jid.endsWith("@newsletter") &&
                it.jid != "status@broadcast" &&
                !it.jid.endsWith("@broadcast") &&
                !it.isPhantomEmptyDm() &&
                !(it.name.startsWith("@") && it.lastMessagePreview.isBlank())
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, 0)

    private val localPinnedChats = stealthConfig
        .map { it.localPinnedChats }
        .distinctUntilChanged()

    private val homeFilterCriteria = combine(
        allChats,
        _homeSearchQuery,
        appLockConfig,
        lockedChatsRevealed,
        localPinnedChats
    ) { chats, query, lockCfg, revealed, localPins ->
        QuadFilterState(inheritCommunityAvatars(applyLocalPins(chats, localPins, WaRealtimeService.persistedLidToPn)), query, AppLockManager.shouldHideLockedChats(lockCfg, revealed))
    }

    private data class QuadFilterState(
        val chats: List<ChatEntity>,
        val query: String,
        val hideLocked: Boolean
    )

    /** True when the Communities tab is hidden, so communities join the chat/group lists. */
    private val communitiesTabHidden = com.wa.beastclient.domain.appearance.HomeAppearanceManager.config
        .map { COMMUNITIES_TAB_ID in it.hiddenNavTabs }
        .distinctUntilChanged()

    /** The chats of the selected list, or null when no list is selected (or it was deleted). */
    private fun selectedListJids(lists: List<ChatList>, id: String?): Set<String>? =
        id?.let { wanted -> lists.firstOrNull { it.id == wanted }?.chatJids?.toSet() }

    val filteredChats: StateFlow<List<ChatEntity>> = combine(
        homeFilterCriteria,
        _selectedFilter,
        stealthConfig,
        communitiesTabHidden,
        combine(chatLists, _selectedListId) { lists, id -> selectedListJids(lists, id) }
    ) { state, chip, stealth, showCommunities, listJids ->
        val groupFilter = if (stealth.separateGroupsAndChats) false else null
        filterHomeThreads(
            state.chats, chip, state.query, state.hideLocked,
            groupFilter = groupFilter,
            includeCommunityParents = showCommunities,
            listJids = listJids,
            lidToPn = WaRealtimeService.persistedLidToPn
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val homeUnreadCounts: StateFlow<HomeUnreadCounts> = combine(
        homeFilterCriteria,
        stealthConfig,
        communitiesTabHidden
    ) { state, stealth, showCommunities ->
        computeHomeUnreadCounts(
            chats = state.chats,
            hideLocked = state.hideLocked,
            separateGroupsAndChats = stealth.separateGroupsAndChats,
            includeCommunityParents = showCommunities
        )
    }.distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, HomeUnreadCounts())

    val filteredGroups: StateFlow<List<ChatEntity>> = combine(
        homeFilterCriteria,
        _selectedGroupsFilter,
        communitiesTabHidden,
        combine(chatLists, _selectedGroupsListId) { lists, id -> selectedListJids(lists, id) }
    ) { state, chip, showCommunities, listJids ->
        filterHomeThreads(
            state.chats, chip, state.query, state.hideLocked,
            groupFilter = true,
            includeCommunityParents = showCommunities,
            listJids = listJids,
            lidToPn = WaRealtimeService.persistedLidToPn
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val channels: StateFlow<List<ChatEntity>> = allChats
        .map { chats ->
            chats.filter { it.jid.endsWith("@newsletter") }
                .sortedWith(
                    compareByDescending<ChatEntity> { it.isPinned }
                        .thenByDescending { if (it.isPinned) it.pinOrder else 0L }
                        .thenByDescending { it.lastMessageTimestamp }
                        .thenBy { it.name.lowercase() }
                )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // #574: other people's statuses stay for the "Keep statuses for" time; the screens still
    // drop your own after 24 hours, since they're gone on WhatsApp by then.
    val statuses: StateFlow<List<StatusEntity>> = combine(
        activeDaoFlow.flatMapLatest { it.observeStatuses() },
        StealthMatrixManager.config.map { it.statusKeepHours }.distinctUntilChanged()
    ) { list, keepHours ->
        val cutoff = System.currentTimeMillis() - StealthMatrixManager.statusKeepWindowMs(keepHours)
        list.filter { it.timestamp >= cutoff }
    }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    suspend fun purgeExpiredStatuses() {
        runCatching {
            val cutoff = System.currentTimeMillis() - StealthMatrixManager.statusKeepWindowMs()
            val expired = dao.getExpiredStatuses(cutoff)
            if (expired.isNotEmpty()) {
                expired.forEach { old ->
                    com.wa.beastclient.data.media.MediaThumbs.delete(appContext, old.id)
                    old.localMediaPath?.let { path ->
                        val f = File(path)
                        if (f.exists() && f.absolutePath.contains("status")) {
                            f.delete()
                        }
                    }
                }
                dao.purgeExpiredStatusesWithReceipts(cutoff)
            }
        }
    }

    val viewOnceVault: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeViewOnceVault() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deletedMessagesHistory: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeDeletedMessages() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val editedMessagesHistory: StateFlow<List<MessageEntity>> = activeDaoFlow
        .flatMapLatest { it.observeEditedMessages() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMessageEdits: StateFlow<List<MessageEditEntity>> = activeDaoFlow
        .flatMapLatest { it.observeAllMessageEdits() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val presenceLogs: StateFlow<List<PresenceLogEntity>> = activeDaoFlow
        .flatMapLatest { it.observeAllPresenceLogs() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profileHistory: StateFlow<List<ProfileHistoryEntity>> = activeDaoFlow
        .flatMapLatest { it.observeAllProfileHistory() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectFilter(chip: HomeFilterChip) {
        _selectedFilter.value = chip
        _selectedListId.value = null
    }

    fun selectGroupsFilter(chip: HomeFilterChip) {
        _selectedGroupsFilter.value = chip
        _selectedGroupsListId.value = null
    }

    /** Shows one of your lists on the Chats (or Groups) tab; built-in chips go back to All. */
    fun selectChatList(id: String, groupsTab: Boolean) {
        if (groupsTab) {
            _selectedGroupsFilter.value = HomeFilterChip.ALL
            _selectedGroupsListId.value = id
        } else {
            _selectedFilter.value = HomeFilterChip.ALL
            _selectedListId.value = id
        }
    }

    fun createChatList(name: String, chatJids: Collection<String>, groupsTab: Boolean) {
        val created = ChatListStore.create(appContext, name, chatJids)
        if (created == null) {
            showToast(appString(R.string.chat_lists_limit_reached, ChatListStore.MAX_LISTS))
            return
        }
        selectChatList(created.id, groupsTab)
    }

    fun updateChatList(id: String, name: String, chatJids: Collection<String>) {
        ChatListStore.update(appContext, id, name, chatJids)
    }

    fun deleteChatList(id: String) {
        ChatListStore.delete(appContext, id)
        if (_selectedListId.value == id) _selectedListId.value = null
        if (_selectedGroupsListId.value == id) _selectedGroupsListId.value = null
    }

    /**
     * Opens the Archived screen.
     * @param groupFilter null = all archived threads, false = chats only, true = groups only
     *   (ignored unless "Separate chats and groups" is on).
     */
    fun openArchivedScreen(groupFilter: Boolean? = null) {
        _archivedScreenGroupFilter.value = groupFilter
        _archivedScreenOpen.value = true
    }

    fun closeArchivedScreen() {
        _archivedScreenOpen.value = false
    }

    fun setLockedChatsRevealed(revealed: Boolean) {
        AppLockManager.setLockedChatsRevealed(revealed)
        if (!revealed) {
            if (_selectedFilter.value == HomeFilterChip.LOCKED) {
                _selectedFilter.value = HomeFilterChip.ALL
            }
            if (_selectedGroupsFilter.value == HomeFilterChip.LOCKED) {
                _selectedGroupsFilter.value = HomeFilterChip.ALL
            }
        }
    }

    fun updateHomeSearch(query: String) {
        if (AppLockManager.config.value.hasSecretCode &&
            !AppLockManager.lockedChatsRevealed.value &&
            AppLockManager.verifySecretCode(query)
        ) {
            _homeSearchQuery.value = ""
            _rawFtsSearchResults.value = emptyList()
            _selectedFilter.value = HomeFilterChip.LOCKED
            _selectedGroupsFilter.value = HomeFilterChip.LOCKED
            return
        }
        _homeSearchQuery.value = query
        viewModelScope.launch(Dispatchers.IO) {
            val cleaned = query.trim().replace("\"", "")
            if (cleaned.length < 2) {
                _rawFtsSearchResults.value = emptyList()
            } else {
                val results = runCatching {
                    dao.searchMessagesFts("$cleaned*")
                }.getOrDefault(emptyList())
                _rawFtsSearchResults.value = results
            }
        }
    }

    val activeUnreadDivider: StateFlow<com.wa.beastclient.core.service.UnreadDividerState?> =
        WaRealtimeService.activeUnreadDivider

    fun setActiveChat(chatJid: String?) {
        WaRealtimeService.activeChatJid.value = chatJid
        if (!chatJid.isNullOrBlank()) {
            WaRealtimeService.onChatOpened(appContext, chatJid)
        }
    }

    fun clearUnreadDivider(chatJid: String? = null) {
        WaRealtimeService.clearUnreadDivider(chatJid)
    }

    val downloadingMediaIds: StateFlow<Set<String>> = WaRealtimeService.downloadingMediaIds
    val failedMediaIds: StateFlow<Map<String, String>> = WaRealtimeService.failedMediaIds

    /**
     * The whole stored message for an action that starts from a chat row (Part A3.4). Rows and
     * other lists only carry the start of long texts, so anything that copies, quotes, forwards,
     * edits or sends a message must go through here. Falls back to [msg] only if it is already a
     * stored message and the row has since been removed.
     */
    suspend fun loadFullMessage(msg: ChatMessage): MessageEntity? =
        withContext(Dispatchers.IO) { runCatching { dao.getMessage(msg.id) }.getOrNull() } ?: (msg as? MessageEntity)

    /** The whole text of one message, for a bubble whose row holds only the start (Part A3.4). */
    suspend fun loadFullMessageText(messageId: String): String? =
        withContext(Dispatchers.IO) { runCatching { dao.getMessage(messageId)?.body }.getOrNull() }

    /** [loadFullMessage] for a reply target; null stays null. */
    private suspend fun fullQuote(quoted: ChatMessage?): MessageEntity? = quoted?.let { loadFullMessage(it) }

    fun requestMediaDownload(msg: ChatMessage, userInitiated: Boolean = true) {
        WaRealtimeService.requestMediaDownload(appContext, msg, userInitiated)
    }

    fun requestStatusMediaDownload(status: StatusEntity, userInitiated: Boolean = true) {
        WaRealtimeService.requestStatusMediaDownload(appContext, status, userInitiated)
    }

    fun markStatusViewed(status: StatusEntity) {
        if (status.isViewed) return
        viewModelScope.launch {
            WaRealtimeService.markStatusViewed(appContext, status)
                .onSuccess { sentToServer ->
                    showToast(
                        if (sentToServer) appString(R.string.main_view_model_marked_status_as_viewed)
                        else appString(R.string.main_view_model_marked_status_viewed_locally)
                    )
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_failed_to_mark_status_as_viewed))
                }
        }
    }

    /**
     * The chat as the chat list already holds it in memory, or null. No database read, so the
     * chat screen can draw its real name and status on the very first frame instead of a
     * placeholder that jumps a moment later.
     */
    fun cachedChat(chatJid: String): ChatEntity? =
        allChatsIncludingArchived.value.firstOrNull { it.jid == chatJid }
            ?.withLocalPins(stealthConfig.value.localPinnedChats, WaRealtimeService.persistedLidToPn)

    /** One chat, with its Wupp-only pin applied so pin/unpin labels match the chat list. */
    fun observeChat(chatJid: String): Flow<ChatEntity?> =
        combine(activeDaoFlow.flatMapLatest { it.observeChat(chatJid) }, localPinnedChats) { chat, localPins ->
            chat?.withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }

    fun observeQuotedReplies(chatJid: String): Flow<List<MessageRow>> =
        activeDaoFlow.flatMapLatest { it.observeQuotedReplies(chatJid) }

    fun observeRecentMessages(chatJid: String, limit: Int = 20): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observeRecentMessages(chatJid, limit) }

    fun observeMyReaction(messageId: String): Flow<String?> =
        activeDaoFlow.flatMapLatest { it.observeMyReaction(messageId) }

    fun observeReactionsFor(messageId: String): Flow<List<MessageReactionEntity>> =
        activeDaoFlow.flatMapLatest { it.observeReactionsFor(messageId) }

    fun observeChatReactionCounts(chatJid: String): Flow<Map<String, List<Pair<String, Int>>>> =
        activeDaoFlow.flatMapLatest { dao ->
            dao.observeChatReactionCounts(chatJid).map { rows ->
                rows.groupBy(
                    keySelector = { it.messageId },
                    valueTransform = { it.emoji to it.count }
                )
            }
        }

    fun observeChatGalleryMedia(chatJid: String): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observeChatGalleryMedia(chatJid) }

    fun observeChatMediaWallItems(chatJid: String): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observeChatMediaWallItems(chatJid) }

    fun observeChatDocuments(chatJid: String): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observeChatDocumentMessages(chatJid) }

    fun observeChatLinkMessages(chatJid: String): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observeChatLinkMessages(chatJid) }

    fun observeContact(jid: String): Flow<ContactEntity?> =
        activeDaoFlow.flatMapLatest { it.observeContact(jid) }

    fun observeEffectivePrivacy(chatJid: String): Flow<EffectiveChatPrivacy> =
        activeDaoFlow.flatMapLatest { StealthMatrixManager.observeEffectivePrivacy(it, chatJid) }

    fun canInitiateOutbound(chatJid: String): Flow<Boolean> {
        val ownJid = bridgeStatus.value.ownJid
        if (chatJid.endsWith("@g.us") ||
            chatJid == "status@broadcast" ||
            chatJid.endsWith("@newsletter") ||
            StealthMatrixManager.isSelfChatJid(chatJid, ownJid)
        ) {
            return MutableStateFlow(true)
        }
        return activeDaoFlow.flatMapLatest { d ->
            combine(
                d.observeContact(chatJid),
                d.observeChat(chatJid),
                d.observeRecentMessages(chatJid, 1)
            ) { contact, chat, recentMsgs ->
                val aliasAllowed = if (
                    recentMsgs.isEmpty() &&
                    contact?.isSaved != true &&
                    (chat?.lastMessageTimestamp ?: 0L) <= 0L
                ) {
                    val aliases = WaRealtimeService.findKnownAliasesFor(appContext, chatJid)
                    StealthMatrixManager.canInitiateOutboundMessage(
                        dao = d,
                        chatJid = chatJid,
                        ownJid = ownJid,
                        context = appContext,
                        aliasJids = aliases
                    )
                } else {
                    true
                }
                aliasAllowed
            }
        }
    }

    /**
     * A chat's message pages. A chat left on an older stretch after a jump comes back at its
     * newest message, like WhatsApp; the reload starts now, so it's usually ready on open.
     */
    fun pagedMessages(chatJid: String): Flow<PagingData<MessageRow>> {
        val pager = chatPager(chatJid)
        if (pager.control.isAwayFromNewest) pager.control.restartAt(MessagePageStart.Newest)
        return pager.pages
    }

    /**
     * Keyset pages (Part A3.5): each page starts after a known message by (timestamp, id), so
     * nothing repeats or shifts while messages land, and a jump loads around its target directly.
     */
    private fun chatPager(chatJid: String): ChatPager = synchronized(pagerFlowCache) {
        val cacheKey = "${AccountManager.activeAccountId.value}::${AccountManager.accountGeneration.value}::$chatJid"
        pagerFlowCache.getOrPut(cacheKey) {
            val control = MessagePagerControl()
            val pages = Pager(
                config = PagingConfig(
                    pageSize = 60,
                    // One page, not two: a smaller first read is ready before the chat slides in.
                    // A jump (unread line, quote, mention, search) loads around its target.
                    initialLoadSize = 60,
                    prefetchDistance = 20,
                    enablePlaceholders = false
                ),
                pagingSourceFactory = {
                    control.newSource { start ->
                        val db = WaUiDatabase.getInstance(appContext)
                        MessageKeysetPagingSource(db, db.waDao(), chatJid, start)
                    }
                }
            ).flow.cachedIn(viewModelScope)
            ChatPager(pages, control)
        }
    }

    /**
     * Reloads a chat's open timeline around one of its messages, for a jump to a quote, mention,
     * search hit or the unread line that isn't loaded yet. One local read, however far back.
     * False if the message isn't stored in this chat. Local only: nothing goes to WhatsApp.
     */
    suspend fun showChatAround(chatJid: String, messageId: String): Boolean {
        val id = messageId.trim()
        if (id.isEmpty()) return false
        val key = withContext(Dispatchers.IO) {
            runCatching { dao.getMessageKeyInChat(chatJid, id) }.getOrNull()
        } ?: return false
        chatPager(chatJid).control.restartAt(MessagePageStart.Around(key))
        return true
    }

    /** Reloads a chat's timeline at its newest message, e.g. after a jump back in time. */
    fun showNewestMessages(chatJid: String) {
        chatPager(chatJid).control.restartAt(MessagePageStart.Newest)
    }

    private val prewarmJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    /**
     * Starts loading a chat's newest messages and group sender names from the local database while
     * the finger is still on its row, so the chat opens ready on its first frame (Part C2.5 / C3 N1).
     * Reuses the same cached pages the chat screen reads. Local only: nothing goes to WhatsApp.
     */
    fun prewarmChat(chatJid: String) {
        val jid = chatJid.trim()
        if (jid.isEmpty() || prewarmJobs[jid]?.isActive == true) return
        prewarmChatNames(jid)
        val job = viewModelScope.launch { warmChatPages(jid) }
        prewarmJobs[jid] = job
        job.invokeOnCompletion { prewarmJobs.remove(jid, job) }
    }

    /**
     * Loads the newest messages of the first few chats on Home, one at a time, so tapping any of
     * them opens smoothly. Call it once Home has been quiet for a moment; a chat that is still
     * warm costs nothing. Local only: nothing goes to WhatsApp.
     */
    suspend fun prewarmTopChats(chatJids: List<String>) {
        for (jid in chatJids.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(TOP_CHAT_PREWARM_COUNT)) {
            if (prewarmJobs[jid]?.isActive == true) continue
            warmChatPages(jid)
        }
    }

    private suspend fun warmChatPages(jid: String) {
        try {
            com.wa.beastclient.core.perf.PagingWarmUp.loadFirstPage(pagedMessages(jid), PREWARM_TIMEOUT_MS)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // The chat screen loads the messages itself if this didn't work.
        }
    }

    suspend fun searchInChat(chatJid: String, query: String): List<MessageEntity> =
        withContext(Dispatchers.IO) {
            if (query.trim().length < 2) emptyList()
            else dao.searchInChat(chatJid, query.trim())
        }

    fun observeEdits(messageId: String): Flow<List<MessageEditEntity>> =
        activeDaoFlow.flatMapLatest { it.observeMessageEdits(messageId) }

    fun observeGroupReceipts(messageId: String): Flow<List<GroupReceiptEntity>> =
        activeDaoFlow.flatMapLatest { it.observeGroupReceipts(messageId) }

    /** Live list of people who viewed one of the user's own statuses (uses saved receipts only). */
    fun observeStatusViewers(statusId: String): Flow<List<com.wa.beastclient.ui.components.StatusViewer>> =
        observeGroupReceipts(statusId).map { receipts ->
            val own = bridgeStatus.value
            com.wa.beastclient.ui.components.buildStatusViewers(
                receipts = receipts,
                lidToPn = WaRealtimeService.persistedLidToPn,
                ownJids = setOf(own.ownJid, own.ownLid)
            )
        }

    /** Flips between the saved Ghost and Visible privacy profiles (#315). */
    fun switchGhostProfile() {
        updateGlobalStealth { com.wa.beastclient.domain.stealth.GhostProfiles.switch(it) }
        val nowVisible = stealthConfig.value.ghostProfileVisibleActive
        showToast(
            if (nowVisible) appString(R.string.ghost_profile_switched_visible)
            else appString(R.string.ghost_profile_switched_ghost)
        )
    }

    fun setThemeMode(themeMode: WuppThemeMode) {
        StealthMatrixManager.updateConfig { it.copy(themeMode = themeMode) }
    }

    fun setAccentColor(accentColor: com.wa.beastclient.ui.theme.WuppAccentColor) {
        StealthMatrixManager.updateConfig { it.copy(accentColor = accentColor) }
    }

    fun setUseSystemFont(enabled: Boolean) {
        StealthMatrixManager.updateConfig {
            it.copy(
                useSystemFont = enabled,
                fontStyle = if (enabled) com.wa.beastclient.ui.theme.WuppFontStyle.SYSTEM else com.wa.beastclient.ui.theme.WuppFontStyle.ROBO_CLEAN
            )
        }
    }

    fun setFollowSystemTheme(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(followSystemTheme = enabled) }
    }

    fun setPureBlackOled(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(pureBlackOled = enabled) }
    }

    fun setDynamicMaterialYou(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(dynamicMaterialYou = enabled) }
    }

    fun setAntiCallMode(mode: com.wa.beastclient.domain.stealth.AntiCallMode) {
        val prev = StealthMatrixManager.config.value.antiCallMode
        StealthMatrixManager.updateConfig { it.copy(antiCallMode = mode) }
        if (!StealthMatrixManager.config.value.offlineMode) {
            val targetCallAdd = when {
                mode == com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED -> "known"
                prev == com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED &&
                    mode == com.wa.beastclient.domain.stealth.AntiCallMode.OFF -> "all"
                else -> null
            }
            if (targetCallAdd != null) {
                viewModelScope.launch {
                    WaRealtimeService.updateAccountPrivacySetting("calladd", targetCallAdd)
                }
            }
        }
    }

    fun setSilenceUnknownCallers(enabled: Boolean) {
        val currentMode = StealthMatrixManager.config.value.antiCallMode
        if (enabled) {
            StealthMatrixManager.updateConfig {
                it.copy(antiCallMode = com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED)
            }
        } else if (currentMode == com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED) {
            StealthMatrixManager.updateConfig {
                it.copy(antiCallMode = com.wa.beastclient.domain.stealth.AntiCallMode.OFF)
            }
        }
        if (!StealthMatrixManager.config.value.offlineMode) {
            viewModelScope.launch {
                WaRealtimeService.updateAccountPrivacySetting("calladd", if (enabled) "known" else "all")
                    .onSuccess {
                        showToast(
                            if (enabled) appString(R.string.main_view_model_silence_unknown_callers_enabled_across_your)
                            else appString(R.string.main_view_model_silence_unknown_callers_turned_off)
                        )
                    }
                    .onFailure {
                        showToast(
                            if (enabled) appString(R.string.main_view_model_silencing_unknown_callers_in_wupp_whatsapp)
                            else appString(R.string.main_view_model_turned_off_in_wupp_whatsapp_account)
                        )
                    }
            }
        }
    }

    fun setFontStyle(style: com.wa.beastclient.ui.theme.WuppFontStyle) {
        StealthMatrixManager.updateConfig {
            it.copy(
                fontStyle = style,
                useSystemFont = style == com.wa.beastclient.ui.theme.WuppFontStyle.SYSTEM
            )
        }
    }

    fun importCustomFontFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val fontsDir = File(appContext.filesDir, "fonts").apply { mkdirs() }
            val dest = File(fontsDir, "custom_user_font_${System.currentTimeMillis()}.ttf")
            val ok = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                }
                dest.exists() && dest.length() > 100L &&
                    android.graphics.Typeface.createFromFile(dest) != null
            }.getOrDefault(false)
            if (ok) {
                fontsDir.listFiles()?.forEach { old ->
                    if (old.absolutePath != dest.absolutePath) old.delete()
                }
                StealthMatrixManager.updateConfig {
                    it.copy(
                        fontStyle = com.wa.beastclient.ui.theme.WuppFontStyle.CUSTOM,
                        customFontPath = dest.absolutePath,
                        useSystemFont = false
                    )
                }
                showToast(appString(R.string.main_view_model_custom_font_applied))
            } else {
                dest.delete()
                showToast(appString(R.string.main_view_model_unsupported_font_file_use_ttf_or))
            }
        }
    }

    fun setBubbleCornerRadiusDp(radiusDp: Int) {
        StealthMatrixManager.updateConfig { it.copy(bubbleCornerRadiusDp = radiusDp.coerceIn(4, 24)) }
    }

    fun setBubbleTails(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(bubbleTails = enabled) }
    }

    fun setBubbleStyle(style: com.wa.beastclient.ui.theme.WuppBubbleStyle) {
        StealthMatrixManager.updateConfig { it.copy(bubbleStyle = style) }
    }

    fun setTickStyle(style: com.wa.beastclient.ui.theme.WuppTickStyle) {
        StealthMatrixManager.updateConfig { it.copy(tickStyle = style) }
    }

    fun setIconPack(pack: com.wa.beastclient.ui.icons.WuppIconPack) {
        StealthMatrixManager.updateConfig { it.copy(iconPack = pack) }
    }

    private val appIconMutex = Mutex()
    private val _appIcon = MutableStateFlow(AppIcon.CLASSIC)

    /** The launcher icon in use (#675). Android keeps the choice, so [refreshAppIcon] reads it. */
    val appIcon: StateFlow<AppIcon> = _appIcon.asStateFlow()

    fun refreshAppIcon() {
        viewModelScope.launch(Dispatchers.Default) {
            appIconMutex.withLock { _appIcon.value = AppIconManager.current(appContext) }
        }
    }

    fun setAppIcon(icon: AppIcon) {
        if (icon == _appIcon.value) return
        _appIcon.value = icon
        viewModelScope.launch(Dispatchers.Default) {
            appIconMutex.withLock {
                // After a few quick taps only the last pick counts.
                val wanted = _appIcon.value
                if (wanted == AppIconManager.current(appContext)) return@launch
                if (AppIconManager.select(appContext, wanted)) {
                    showToast(appString(R.string.app_icon_changed))
                } else {
                    _appIcon.value = AppIconManager.current(appContext)
                    showToast(appString(R.string.app_icon_failed))
                }
            }
        }
    }

    fun setCustomBubbleColors(outgoingArgb: Long, incomingArgb: Long) {
        StealthMatrixManager.updateConfig {
            it.copy(
                customOutgoingBubbleArgb = outgoingArgb,
                customIncomingBubbleArgb = incomingArgb
            )
        }
    }

    fun setVaultLockEnabled(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(vaultLockEnabled = enabled) }
    }

    fun setAutoRecordCalls(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(autoRecordCalls = enabled) }
    }

    fun saveCustomSticker(
        bitmap: android.graphics.Bitmap,
        label: String,
        soundUri: Uri? = null
    ): CustomStickerItem? {
        val result = customStickerStore.saveStickerBitmap(bitmap, label, soundUri)
        result.onSuccess { showToast(appString(R.string.main_view_model_saved_sticker_to_my_stickers)) }
            .onFailure { showToast(appString(R.string.main_view_model_failed_to_save_sticker, it.message)) }
        return result.getOrNull()
    }

    fun saveCustomStickerAndSend(
        chatJid: String,
        bitmap: android.graphics.Bitmap,
        label: String,
        soundUri: Uri? = null,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = saveCustomSticker(bitmap, label, soundUri) ?: return@launch
            sendCustomSticker(
                chatJid = chatJid,
                custom = saved,
                allowUnsavedColdStart = allowUnsavedColdStart,
                quoted = quoted
            )
        }
    }

    fun sendCustomSticker(
        chatJid: String,
        custom: CustomStickerItem,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        sendSticker(
            chatJid = chatJid,
            stickerFile = File(custom.filePath),
            allowUnsavedColdStart = allowUnsavedColdStart,
            quoted = quoted,
            soundPath = custom.soundPath,
            soundMimeType = custom.soundMimeType,
            soundDurationSec = custom.soundDurationSec
        )
    }

    fun deleteCustomSticker(id: String) {
        if (customStickerStore.deleteSticker(id)) {
            showToast(appString(R.string.main_view_model_sticker_deleted_from_my_stickers))
        }
    }

    fun setQuickReactionEmojis(emojis: List<String>) {
        StealthMatrixManager.updateConfig {
            it.copy(quickReactionEmojis = StealthMatrixManager.sanitizeQuickReactions(emojis))
        }
    }

    fun resetQuickReactionEmojis() {
        StealthMatrixManager.updateConfig {
            it.copy(quickReactionEmojis = StealthMatrixManager.DEFAULT_QUICK_REACTIONS)
        }
    }

    fun setAppLanguage(languageCode: String) {
        val normalized = when (languageCode) {
            in LocaleHelper.SUPPORTED_LANGUAGES -> languageCode
            else -> LocaleHelper.LANG_SYSTEM
        }
        StealthMatrixManager.updateConfig { it.copy(appLanguage = normalized) }
    }

    fun setChatWallpaper(uri: String) {
        StealthMatrixManager.updateConfig { it.copy(chatWallpaperUri = uri) }
    }

    fun setChatWallpaperDim(dim: Float) {
        StealthMatrixManager.updateConfig { it.copy(chatWallpaperDim = dim.coerceIn(0f, 0.75f)) }
    }

    fun setChatWallpaperShowDoodle(show: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(chatWallpaperShowDoodle = show) }
    }

    fun setChatWallpaperPosition(scale: Float, offsetX: Float, offsetY: Float) {
        StealthMatrixManager.updateConfig {
            it.copy(
                chatWallpaperScale = scale.coerceIn(1f, 3f),
                chatWallpaperOffsetX = offsetX.coerceIn(-1f, 1f),
                chatWallpaperOffsetY = offsetY.coerceIn(-1f, 1f)
            )
        }
    }

    fun importChatWallpaperFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = com.wa.beastclient.ui.components.copyCustomWallpaperImage(
                appContext,
                uri,
                keepFilePaths = StealthMatrixManager.referencedWallpaperFilePaths()
            )
            if (!saved.isNullOrBlank()) {
                StealthMatrixManager.updateConfig { it.copy(chatWallpaperUri = saved) }
            }
        }
    }

    /** Home screen wallpaper from the gallery (#388). The image is copied into app storage. */
    fun importHomeWallpaperFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = com.wa.beastclient.ui.components.copyCustomWallpaperImage(
                appContext,
                uri,
                keepFilePaths = StealthMatrixManager.referencedWallpaperFilePaths()
            )
            if (!saved.isNullOrBlank()) {
                StealthMatrixManager.updateConfig { it.copy(homeWallpaperUri = saved) }
            }
        }
    }

    fun clearHomeWallpaper() = StealthMatrixManager.updateConfig { it.copy(homeWallpaperUri = "") }

    fun setHomeWallpaperDim(dim: Float) =
        StealthMatrixManager.updateConfig { it.copy(homeWallpaperDim = dim.coerceIn(0f, 0.8f)) }

    fun setHomeWallpaperBlur(blur: Float) =
        StealthMatrixManager.updateConfig { it.copy(homeWallpaperBlur = blur.coerceIn(0f, 24f)) }

    fun setPerChatWallpaper(chatJid: String, uri: String) {
        StealthMatrixManager.setChatWallpaperOverride(chatJid) { prev ->
            prev.copy(uri = uri)
        }
    }

    fun setPerChatWallpaperDim(chatJid: String, dim: Float) {
        StealthMatrixManager.setChatWallpaperOverride(chatJid) { prev ->
            prev.copy(dim = dim.coerceIn(0f, 0.75f))
        }
    }

    fun setPerChatWallpaperShowDoodle(chatJid: String, show: Boolean) {
        StealthMatrixManager.setChatWallpaperOverride(chatJid) { prev ->
            prev.copy(showDoodle = show)
        }
    }

    fun setPerChatWallpaperPosition(chatJid: String, scale: Float, offsetX: Float, offsetY: Float) {
        StealthMatrixManager.setChatWallpaperOverride(chatJid) { prev ->
            prev.copy(
                scale = scale.coerceIn(1f, 3f),
                offsetXFraction = offsetX.coerceIn(-1f, 1f),
                offsetYFraction = offsetY.coerceIn(-1f, 1f)
            )
        }
    }

    fun importPerChatWallpaperFromUri(chatJid: String, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val saved = com.wa.beastclient.ui.components.copyCustomWallpaperImage(
                appContext,
                uri,
                keepFilePaths = StealthMatrixManager.referencedWallpaperFilePaths()
            )
            if (!saved.isNullOrBlank()) {
                StealthMatrixManager.setChatWallpaperOverride(chatJid) { prev ->
                    prev.copy(uri = saved)
                }
            }
        }
    }

    fun clearPerChatWallpaper(chatJid: String, altChatJid: String = "") {
        StealthMatrixManager.clearChatWallpaperOverride(chatJid, altChatJid)
    }

    fun setAutoDownloadEnabled(enabled: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(autoDownloadEnabled = enabled) }
        WaRealtimeService.syncAutoDownloadPolicy(appContext)
    }

    fun setPerChatTextDirection(chatJid: String, mode: com.wa.beastclient.domain.stealth.ChatTextDirection) {
        StealthMatrixManager.setPerChatTextDirection(chatJid, mode)
    }

    fun setPerChatAutoDownload(chatJid: String, mask: Int?) {
        StealthMatrixManager.setPerChatAutoDownload(chatJid, mask)
        WaRealtimeService.syncAutoDownloadPolicy(appContext)
    }

    fun setAutoDownloadMask(network: AutoDownloadNetwork, mask: Int) {
        StealthMatrixManager.updateConfig { cfg ->
            when (network) {
                AutoDownloadNetwork.MOBILE -> cfg.copy(autoDownloadMobileMask = mask)
                AutoDownloadNetwork.WIFI -> cfg.copy(autoDownloadWifiMask = mask)
                AutoDownloadNetwork.ROAMING -> cfg.copy(autoDownloadRoamingMask = mask)
            }
        }
        WaRealtimeService.syncAutoDownloadPolicy(appContext)
    }

    fun setMediaVisibilityInGallery(visible: Boolean) {
        StealthMatrixManager.updateConfig { it.copy(mediaVisibilityInGallery = visible) }
    }

    fun setChatMediaVisibility(chatJid: String, overrideVisible: Boolean?) {
        StealthMatrixManager.setChatGalleryVisibility(chatJid, overrideVisible)
    }

    fun updateGlobalStealth(transform: (GlobalStealthConfig) -> GlobalStealthConfig) {
        val prevGhost = stealthConfig.value.ghostPresence
        val prevImmunity = stealthConfig.value.disappearingImmunity
        StealthMatrixManager.updateConfig(transform)
        val newGhost = stealthConfig.value.ghostPresence
        val newImmunity = stealthConfig.value.disappearingImmunity
        if (prevGhost != newGhost) {
            viewModelScope.launch { WaRealtimeService.setGhostPresence(newGhost) }
        }
        if (prevImmunity && !newImmunity) {
            WaRealtimeService.sweepExpiredEphemeralNow(appContext)
        }
    }

    // Typing → paused → typing can follow each other within a second; one at a time, in order,
    // so the other phone never ends up showing an older state.
    private val chatPresenceSendLock = kotlinx.coroutines.sync.Mutex()

    fun sendChatPresence(chatJid: String, isComposing: Boolean, isAudio: Boolean = false) {
        viewModelScope.launch {
            chatPresenceSendLock.lock()
            try {
                WaRealtimeService.sendChatPresence(appContext, chatJid, isComposing, isAudio)
            } finally {
                chatPresenceSendLock.unlock()
            }
        }
    }

    fun saveChatPrivacyOverride(
        chatJid: String,
        sendRead: Boolean,
        sendPlayed: Boolean,
        sendTyping: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            StealthMatrixManager.setChatPrivacyOverride(dao, chatJid, sendRead, sendPlayed, sendTyping)
        }
    }

    fun clearChatPrivacyOverride(chatJid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            StealthMatrixManager.clearChatPrivacyOverride(dao, chatJid)
        }
    }

    fun getChatDraft(chatJid: String): String = ChatDraftManager.getDraft(chatJid)

    fun saveChatDraft(chatJid: String, text: String) = ChatDraftManager.saveDraft(chatJid, text)

    fun markMentionSeen(chatJid: String, messageId: String) =
        UnreadMentionManager.markMentionSeen(chatJid, messageId)

    fun markMentionsSeen(chatJid: String, messageIds: Collection<String>) =
        UnreadMentionManager.markMentionsSeen(chatJid, messageIds)

    fun clearChatMentions(chatJid: String) =
        UnreadMentionManager.clearChatMentions(chatJid)

    fun toggleFavoriteChat(chat: ChatEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateFavorite(chat.jid, !chat.isFavorite)
        }
    }

    fun setChatLock(chatJid: String, locked: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateChatLock(chatJid, locked)
            if (locked) {
                WaRealtimeService.cancelChatNotification(appContext, chatJid)
                com.wa.beastclient.core.shortcuts.AppShortcutManager.disableChatShortcuts(
                    context = appContext,
                    accountId = activeAccountId.value,
                    chatJids = listOf(chatJid)
                )
            }
        }
    }

    fun clearChatMessages(chatJid: String) {
        viewModelScope.launch(Dispatchers.IO) {
            UnreadMentionManager.clearChatMentions(chatJid)
            dao.deleteMessagesForChat(chatJid)
            dao.updateChatPreviewAfterClear(chatJid, "", "TEXT", System.currentTimeMillis(), 0)
        }
    }

    /**
     * A group's members and admins for the screens, read from Room (Part A3.11). Screens never ask
     * the engine for this; call [refreshGroupMembers] when a group opens and Room is updated only
     * if its saved copy is missing, stale or old. With nothing saved yet, the people who have
     * written in the group stand in, like before.
     */
    fun groupMembers(groupJid: String): Flow<GroupMembersUi> {
        if (!groupJid.endsWith("@g.us")) return flowOf(GroupMembersUi(loaded = true))
        return dao.observeGroupMembers(groupJid)
            .map { rows ->
                if (rows.isEmpty()) {
                    GroupMembersUi(members = dao.getDistinctSenders(groupJid), loaded = true)
                } else {
                    GroupMembersUi(
                        members = rows.map { it.displayJid() }.distinct(),
                        admins = buildSet {
                            rows.filter { it.isAdmin }.forEach { row ->
                                add(row.memberJid)
                                if (row.phoneJid.isNotBlank()) add(row.phoneJid)
                            }
                        },
                        loaded = true
                    )
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    /** Fetches a group's members from WhatsApp only if Room's copy needs it (see [GroupMemberSync]). */
    fun refreshGroupMembers(groupJid: String) {
        if (!groupJid.endsWith("@g.us")) return
        viewModelScope.launch { GroupMemberSync.refreshIfNeeded(appContext, groupJid) }
    }

    fun exportChatToText(chatJid: String, context: android.content.Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val chat = dao.getChat(chatJid)
            val chatsByJid = dao.getAllChatsOnce().associateBy { it.jid }
            val contactsByJid = dao.getAllContactsOnce().associateBy { it.jid }
            val metaSnapshot = _participantMeta.value
            val status = bridgeStatus.value
            val title = chat?.name?.ifBlank { chatJid.substringBefore("@") } ?: chatJid.substringBefore("@")
            val dateFormat = java.text.SimpleDateFormat("dd/MM/yyyy, HH:mm", java.util.Locale.getDefault())
            val file = java.io.File(context.cacheDir, "chat_${chatJid.filter { it.isLetterOrDigit() }}.txt")
            val pageSize = 500
            val chunkChars = com.wa.beastclient.data.db.CURSOR_WINDOW_SAFE_BODY_CHARS
            file.bufferedWriter().use { writer ->
                writer.write(appString(R.string.main_view_model_whatsapp_chat_with_n_n, title))
                var offset = 0
                while (true) {
                    val page = dao.getMessagesForChatPageAsc(chatJid, limit = pageSize, offset = offset)
                    if (page.isEmpty()) break
                    for (m in page) {
                        val time = dateFormat.format(java.util.Date(m.timestamp))
                        val sender = if (m.isFromMe) {
                            "You"
                        } else {
                            ParticipantDisplayResolver.resolve(
                                rawJidOrText = m.senderJid,
                                explicitName = m.senderName,
                                isSelf = false,
                                ownJid = status.ownJid,
                                ownLid = status.ownLid,
                                participantMeta = metaSnapshot,
                                chatsByJid = chatsByJid,
                                contactsByJid = contactsByJid,
                                lidToPn = WaRealtimeService.persistedLidToPn,
                                prefixPushWithTilde = false
                            ).primary
                        }
                        writer.write("[$time] $sender: ")
                        writer.write(m.body)
                        if (m.body.length >= chunkChars) {
                            val totalLen = dao.getMessageBodyLength(m.id) ?: m.body.length
                            var pos = m.body.length + 1
                            while (pos <= totalLen) {
                                val chunk = dao.getMessageBodyChunk(m.id, pos, chunkChars)
                                if (chunk.isNullOrEmpty()) break
                                writer.write(chunk)
                                pos += chunk.length
                            }
                        }
                        writer.write("\n")
                    }
                    if (page.size < pageSize) break
                    offset += page.size
                }
            }
            withContext(Dispatchers.Main) {
                runCatching {
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, appString(R.string.contact_info_export_chat)))
                }.onFailure {
                    showToast(appString(R.string.main_view_model_export_failed, it.message))
                }
            }
        }
    }

    /** Adds or removes a Wupp-only pin. Never talks to WhatsApp (#352). */
    private fun setLocalPin(jid: String, pinned: Boolean) {
        StealthMatrixManager.updateConfig { c ->
            val next = if (pinned) {
                c.localPinnedChats + (jid to System.currentTimeMillis())
            } else {
                // Also drop keys saved under the chat's old @lid id.
                c.localPinnedChats - localPinKeysFor(jid, c.localPinnedChats, WaRealtimeService.persistedLidToPn).toSet()
            }
            c.copy(localPinnedChats = next)
        }
    }

    private fun hasLocalPin(jid: String, localPins: Map<String, Long> = stealthConfig.value.localPinnedChats): Boolean =
        localPinKeysFor(jid, localPins, WaRealtimeService.persistedLidToPn).isNotEmpty()

    fun togglePinChat(chat: ChatEntity) {
        val isLocalPin = hasLocalPin(chat.jid)
        viewModelScope.launch(Dispatchers.IO) {
            val syncedPinned = dao.getChat(chat.jid)?.isPinned == true
            if (isLocalPin) {
                setLocalPin(chat.jid, pinned = false)
                if (!syncedPinned) return@launch
            }
            val targetPinned = !syncedPinned && !isLocalPin
            if (targetPinned &&
                !chat.jid.endsWith("@newsletter") &&
                dao.countPinnedChats() >= MAX_PINNED_CHATS
            ) {
                // WhatsApp only syncs 3 pins; the rest stay in Wupp (#352).
                setLocalPin(chat.jid, pinned = true)
                showToast(appString(R.string.local_pin_added, MAX_PINNED_CHATS))
                return@launch
            }
            dao.updatePinned(chat.jid, targetPinned, if (targetPinned) System.currentTimeMillis() else 0L)
            WaRealtimeService.syncChatPin(getApplication(), chat.jid, targetPinned)
        }
    }

    fun pinChats(jids: Collection<String>, pinned: Boolean) {
        if (jids.isEmpty()) return
        val distinctJids = jids.filter { it.isNotBlank() }.distinct()
        if (distinctJids.isEmpty()) return
        val localPins = stealthConfig.value.localPinnedChats
        viewModelScope.launch(Dispatchers.IO) {
            if (!pinned) {
                distinctJids.forEach { jid ->
                    val wasLocal = hasLocalPin(jid, localPins)
                    if (wasLocal) setLocalPin(jid, pinned = false)
                    // A Wupp-only pin was never on WhatsApp, so there is nothing to unpin there.
                    if (wasLocal && dao.getChat(jid)?.isPinned != true) return@forEach
                    dao.updatePinned(jid, false, 0L)
                    WaRealtimeService.syncChatPin(getApplication(), jid, false)
                }
                return@launch
            }
            var freeSyncedSlots = (MAX_PINNED_CHATS - dao.countPinnedChats()).coerceAtLeast(0)
            var addedLocally = 0
            val order = System.currentTimeMillis()
            distinctJids.forEach { jid ->
                if (hasLocalPin(jid, localPins) || dao.getChat(jid)?.isPinned == true) return@forEach
                val countsTowardLimit = !jid.endsWith("@newsletter") &&
                    jid != "status@broadcast" &&
                    !jid.endsWith("@broadcast")
                if (countsTowardLimit && freeSyncedSlots == 0) {
                    setLocalPin(jid, pinned = true)
                    addedLocally++
                    return@forEach
                }
                if (countsTowardLimit) freeSyncedSlots--
                dao.updatePinned(jid, true, order)
                WaRealtimeService.syncChatPin(getApplication(), jid, true)
            }
            if (addedLocally > 0) {
                showToast(appString(R.string.local_pin_added, MAX_PINNED_CHATS))
            }
        }
    }

    /**
     * Looks up a channel or group invite link (one request, only when the user opens the link).
     * Returns null when Wupp can't look it up (offline mode, not connected, old bridge, bad link).
     */
    suspend fun resolveInviteLink(kind: String, code: String): InviteLinkPreview? = withContext(Dispatchers.IO) {
        if (stealthConfig.value.offlineMode) return@withContext null
        val raw = try {
            com.wa.bridge.whatsbridge.Whatsbridge.resolveInviteLink(kind, code)
        } catch (t: Throwable) {
            android.util.Log.w("MainViewModel", "invite lookup failed: ${t.message}")
            return@withContext null
        }
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@withContext null
        val jid = json.optString("jid")
        if (jid.isBlank()) return@withContext null
        InviteLinkPreview(
            kind = kind,
            code = code,
            jid = jid,
            name = json.optString("name"),
            description = json.optString("description"),
            size = json.optLong("size", 0L),
            needsApproval = json.optBoolean("approval", false),
            alreadyMember = json.optBoolean("member", false) || dao.getChat(jid) != null
        )
    }

    /**
     * Follows the channel or joins the group, then makes sure the chat row exists so it can open.
     * Returns the chat jid to open, or null when it failed (a toast says why). Group joins that
     * need admin approval return null too, with a toast.
     */
    suspend fun joinInviteLink(preview: InviteLinkPreview): String? = withContext(Dispatchers.IO) {
        if (preview.alreadyMember && dao.getChat(preview.jid) != null) return@withContext preview.jid
        if (stealthConfig.value.offlineMode) {
            showToast(appString(R.string.invite_link_offline))
            return@withContext null
        }
        val isChannel = preview.kind == INVITE_KIND_CHANNEL
        val raw = try {
            com.wa.bridge.whatsbridge.Whatsbridge.joinInvite(
                preview.kind,
                if (isChannel) preview.jid else preview.code
            )
        } catch (t: Throwable) {
            android.util.Log.w("MainViewModel", "invite join failed: ${t.message}")
            showToast(appString(R.string.invite_link_join_failed))
            return@withContext null
        }
        val json = runCatching { JSONObject(raw) }.getOrNull()
        val jid = json?.optString("jid").orEmpty().ifBlank { preview.jid }
        if (json?.optBoolean("pending", false) == true) {
            showToast(appString(R.string.invite_link_request_sent))
            return@withContext null
        }
        val row = ChatEntity(
            jid = jid,
            name = preview.name.ifBlank { jid.substringBefore("@") },
            aboutText = preview.description,
            isGroup = !isChannel
        )
        if (isChannel) {
            dao.upsertSyncedNewsletters(listOf(row))
            runCatching { com.wa.bridge.whatsbridge.Whatsbridge.fetchNewsletterMessages(jid) }
        } else {
            dao.upsertSyncedGroups(listOf(row))
        }
        jid
    }

    /** Hides names in this chat only (#388). Turning it off also clears the global switch if that was on. */
    fun setChatHideNames(chatJid: String, hide: Boolean) = StealthMatrixManager.updateConfig { c ->
        if (hide) c.copy(perChatHideNames = c.perChatHideNames + chatJid)
        else c.copy(perChatHideNames = c.perChatHideNames - chatJid, hideChatContactNames = false)
    }

    /** Hides profile pictures in this chat only (#388). */
    fun setChatHideDps(chatJid: String, hide: Boolean) = StealthMatrixManager.updateConfig { c ->
        if (hide) c.copy(perChatHideDps = c.perChatHideDps + chatJid)
        else c.copy(perChatHideDps = c.perChatHideDps - chatJid, hideChatProfilePictures = false)
    }

    fun setChatHideNamesAndDps(chatJid: String, hide: Boolean) {
        setChatHideNames(chatJid, hide)
        setChatHideDps(chatJid, hide)
    }

    /** Leaves a chat out of Message History, e.g. a group whose bots keep editing messages (#403). */
    fun setChatKeepsHistory(chatJid: String, keep: Boolean) = StealthMatrixManager.updateConfig { c ->
        c.copy(historyExcludedChats = if (keep) c.historyExcludedChats - chatJid else c.historyExcludedChats + chatJid)
    }

    fun muteChats(jids: Collection<String>, muted: Boolean) {
        if (jids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            jids.forEach { jid ->
                com.wa.beastclient.core.service.KeptChatMutes.forget(getApplication(), jid)
                dao.updateMuted(jid, muted, 0L)
                WaRealtimeService.syncChatMute(jid, muted)
            }
        }
    }

    /**
     * #533: mutes or unmutes every chat in one of your lists, synced to WhatsApp like the chat
     * menu does. Changes show here at once; the phone sync is spaced out so a long list doesn't
     * send a burst of changes to WhatsApp in one go.
     */
    fun muteChatList(jids: Collection<String>, muted: Boolean) {
        if (jids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            // Only chats that exist here and actually change, so nothing extra goes to WhatsApp.
            val targets = jids.distinct().filter { jid -> dao.getChat(jid)?.let { it.isMuted != muted } == true }
            if (targets.isEmpty()) return@launch
            targets.forEach { jid ->
                com.wa.beastclient.core.service.KeptChatMutes.forget(getApplication(), jid)
                dao.updateMuted(jid, muted, 0L)
            }
            showToast(
                getApplication<Application>().resources.getQuantityString(
                    if (muted) R.plurals.chat_lists_muted_count else R.plurals.chat_lists_unmuted_count,
                    targets.size,
                    targets.size
                )
            )
            targets.forEachIndexed { idx, jid ->
                if (idx > 0) kotlinx.coroutines.delay(LIST_MUTE_SYNC_GAP_MS)
                WaRealtimeService.syncChatMute(jid, muted)
            }
        }
    }

    /** #456: keeps an emoji in the big reaction grid, first in line. */
    fun addSavedReactionEmoji(emoji: String) {
        updateGlobalStealth { c -> c.copy(savedReactionEmojis = StealthMatrixManager.withSavedReactionEmoji(c.savedReactionEmojis, emoji)) }
        showToast(appString(R.string.reaction_saved_added, emoji))
    }

    /** #456: long-press on an added emoji takes it back off the grid. */
    fun removeSavedReactionEmoji(emoji: String) {
        updateGlobalStealth { c -> c.copy(savedReactionEmojis = c.savedReactionEmojis - emoji) }
        showToast(appString(R.string.reaction_saved_removed, emoji))
    }

    fun archiveChats(jids: Collection<String>, archived: Boolean) {
        if (jids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            jids.forEach { jid ->
                dao.updateArchived(jid, archived)
                WaRealtimeService.syncChatArchive(jid, archived)
            }
        }
    }

    fun favoriteChats(jids: Collection<String>, favorite: Boolean) {
        if (jids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            jids.forEach { dao.updateFavorite(it, favorite) }
        }
    }

    fun setChatsUnreadLocal(jids: Collection<String>, unread: Boolean) {
        if (jids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            jids.forEach { jid ->
                if (unread) {
                    // A chat with unread messages keeps its count (Part A3.7).
                    dao.markChatUnreadLocally(jid)
                } else {
                    dao.clearLocalUnread(jid)
                    UnreadMentionManager.clearChatMentions(jid)
                }
            }
        }
    }

    fun deleteChats(jids: Collection<String>, syncToWhatsApp: Boolean) {
        if (jids.isEmpty()) return
        com.wa.beastclient.core.shortcuts.AppShortcutManager.disableChatShortcuts(
            context = appContext,
            accountId = activeAccountId.value,
            chatJids = jids
        )
        viewModelScope.launch {
            WaRealtimeService.deleteChats(appContext, jids, syncToWhatsApp)
                .onSuccess {
                    if (syncToWhatsApp) {
                        showToast(if (jids.size == 1) appString(R.string.main_view_model_chat_deleted_on_whatsapp) else appString(R.string.main_view_model_chats_deleted_on_whatsapp, jids.size))
                    }
                }
                .onFailure { err ->
                    showToast(appString(R.string.main_view_model_deleted_locally_sync_failed, err.message ?: appString(R.string.main_view_model_not_connected)))
                }
        }
    }

    fun toggleChannelMute(chatJid: String, currentlyMuted: Boolean) {
        viewModelScope.launch {
            val targetMuted = !currentlyMuted
            WaRealtimeService.toggleChannelMute(appContext, chatJid, targetMuted)
                .onSuccess {
                    showToast(if (targetMuted) appString(R.string.main_view_model_channel_muted) else appString(R.string.main_view_model_channel_notifications_on))
                }
                .onFailure {
                    showToast(if (targetMuted) appString(R.string.main_view_model_channel_muted_locally) else appString(R.string.main_view_model_channel_unmuted_locally))
                }
        }
    }

    fun isGroupAnnounceLocked(chatJid: String): Flow<Boolean> =
        WaRealtimeService.announceLockedGroups.map { it.contains(chatJid) }

    fun sendReaction(chatJid: String, target: ChatMessage, emoji: String) {
        viewModelScope.launch {
            val stored = loadFullMessage(target) ?: return@launch
            WaRealtimeService.sendReaction(appContext, chatJid, stored, emoji)
                .onFailure { err ->
                    showToast(appString(R.string.main_view_model_reaction_saved_locally, err.message ?: appString(R.string.main_view_model_offline_lower)))
                }
        }
    }

    fun observePinnedMessages(chatJid: String): Flow<List<MessageEntity>> =
        activeDaoFlow.flatMapLatest { it.observePinnedMessages(chatJid) }

    fun switchAccount(accountId: String) {
        if (_isSwitchingAccount.value) return
        if (_isRecordingVoice.value) {
            cancelVoiceRecording()
        }
        viewModelScope.launch {
            _isSwitchingAccount.value = true
            try {
                WaRealtimeService.switchActiveAccount(appContext, accountId)
                    .onSuccess {
                        val acc = AccountManager.getActiveAccount()
                        showToast(appString(R.string.main_view_model_switched_to, acc.displayTitle))
                    }
                    .onFailure { err ->
                        showToast(err.message ?: appString(R.string.main_view_model_unable_to_switch_accounts))
                    }
            } finally {
                _isSwitchingAccount.value = false
            }
        }
    }

    fun addAndSwitchAccount(label: String) {
        if (_isSwitchingAccount.value) return
        val created = AccountManager.createAccount(appContext, label)
        switchAccount(created.id)
    }

    fun renameAccount(accountId: String, newLabel: String) {
        AccountManager.renameAccount(appContext, accountId, newLabel)
    }

    fun removeInactiveAccount(accountId: String) {
        val removed = AccountManager.removeInactiveAccount(appContext, accountId)
        if (removed) {
            showToast(appString(R.string.main_view_model_account_removed))
        } else {
            showToast(appString(R.string.main_view_model_switch_to_another_account_first))
        }
    }

    fun pinMessage(chatJid: String, target: ChatMessage, durationSec: Long) {
        viewModelScope.launch {
            WaRealtimeService.pinInChatMessage(
                context = appContext,
                chatJid = chatJid,
                targetMsgId = target.id,
                fromMe = target.isFromMe,
                senderJid = target.senderJid,
                durationSec = durationSec,
                isUnpin = false
            ).onFailure { err ->
                showToast(appString(R.string.main_view_model_pin_saved_locally, err.message ?: appString(R.string.main_view_model_offline_lower)))
            }
        }
    }

    fun unpinMessage(chatJid: String, target: ChatMessage) {
        viewModelScope.launch {
            WaRealtimeService.pinInChatMessage(
                context = appContext,
                chatJid = chatJid,
                targetMsgId = target.id,
                fromMe = target.isFromMe,
                senderJid = target.senderJid,
                durationSec = 0L,
                isUnpin = true
            ).onFailure { err ->
                showToast(appString(R.string.main_view_model_unpin_saved_locally, err.message ?: appString(R.string.main_view_model_offline_lower)))
            }
        }
    }

    fun pairWithPhoneNumber(phone: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val digits = phone.filter { it.isDigit() }
            if (digits.length < 7) {
                showToast(appString(R.string.main_view_model_enter_country_code_phone_digits))
                return@launch
            }
            WaRealtimeService.pairWithPhoneNumber(digits)
                .onSuccess { code ->
                    showToast(appString(R.string.main_view_model_pairing_code, code))
                    onResult(code)
                }
                .onFailure { err ->
                    showToast(appString(PairCodeError.of(err).message))
                    onResult("")
                }
        }
    }

    fun setUnlinkedConnectionMode(androidCompanion: Boolean) {
        viewModelScope.launch {
            WaRealtimeService.setAccountConnectionMode(appContext, androidCompanion)
                .onSuccess { enabled ->
                    showToast(
                        if (enabled) appString(R.string.main_view_model_view_once_mode_ready_scan_qr)
                        else appString(R.string.main_view_model_switched_back_to_standard_linking)
                    )
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_unable_to_switch_linking_mode))
                }
        }
    }

    fun relinkForViewOnceMode(enableViewOnce: Boolean) {
        viewModelScope.launch {
            WaRealtimeService.relinkForViewOnceMode(appContext, enableViewOnce)
                .onSuccess { enabled ->
                    showToast(
                        if (enabled) appString(R.string.main_view_model_scan_qr_code_to_link_as)
                        else appString(R.string.main_view_model_re_link_your_account_in_standard)
                    )
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_unable_to_switch_view_once_mode))
                }
        }
    }

    private var lastOfflineToggleMs: Long = 0L

    fun setOfflineMode(enabled: Boolean) {
        val current = StealthMatrixManager.config.value.offlineMode
        if (current == enabled) return
        val now = System.currentTimeMillis()
        if (now - lastOfflineToggleMs < 2_000L) {
            showToast(appString(R.string.main_view_model_hold_on_switching_connection_state))
            return
        }
        lastOfflineToggleMs = now
        WaRealtimeService.setOfflineMode(appContext, enabled)
        showToast(
            if (enabled) appString(R.string.main_view_model_wupp_is_now_offline_sync_paused)
            else appString(R.string.main_view_model_connecting_wupp_back_live)
        )
    }

    fun toggleOfflineMode() {
        setOfflineMode(!StealthMatrixManager.config.value.offlineMode)
    }

    fun reconnectSocket() {
        if (StealthMatrixManager.config.value.offlineMode) {
            setOfflineMode(false)
            return
        }
        val intent = Intent(appContext, WaRealtimeService::class.java).apply {
            action = WaRealtimeService.ACTION_RECONNECT
        }
        appContext.startService(intent)
    }

    /**
     * Sends one text to several chats (#396), at most [WaRealtimeService.MAX_FORWARD_RECIPIENTS].
     * Every chat shows its bubble at once; the copies are marked fan-out, so the outbox spaces
     * them out like forwarding ([WaRealtimeService.forwardGapMs]), now or after a reconnect
     * (Part A4.6).
     */
    fun sendTextToMany(targets: List<String>, text: String) {
        val clean = text.trim()
        val jids = targets.filter { it.isNotBlank() }.distinct().take(WaRealtimeService.MAX_FORWARD_RECIPIENTS)
        if (clean.isEmpty() || jids.isEmpty()) return
        showToast(appString(R.string.multi_send_done, jids.size))
        for (jid in jids) {
            viewModelScope.launch {
                WaRealtimeService.sendTextMessage(
                    context = appContext,
                    chatJid = jid,
                    text = clean,
                    quoted = null,
                    ghostMentionEveryone = false,
                    fanOut = true
                ).onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_send_failed))
                }
            }
        }
    }

    fun sendText(
        chatJid: String,
        text: String,
        quoted: ChatMessage?,
        ghostMentionEveryone: Boolean,
        allowUnsavedColdStart: Boolean = false,
        explicitMentionsCsv: String = "",
        linkPreview: com.wa.beastclient.core.linkpreview.LinkPreviewData? = null
    ) {
        if (text.isBlank()) return
        viewModelScope.launch {
            WaRealtimeService.sendTextMessage(
                context = appContext,
                chatJid = chatJid,
                text = text.trim(),
                quoted = fullQuote(quoted),
                ghostMentionEveryone = ghostMentionEveryone,
                allowUnsavedColdStart = allowUnsavedColdStart,
                explicitMentionsCsv = explicitMentionsCsv,
                linkPreview = linkPreview
            )
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_send_failed))
                }
        }
    }

    fun sendContact(
        chatJid: String,
        displayName: String,
        phoneNumber: String,
        vcard: String,
        quoted: ChatMessage? = null,
        allowUnsavedColdStart: Boolean = false
    ) {
        viewModelScope.launch {
            WaRealtimeService.sendContactMessage(
                context = appContext,
                chatJid = chatJid,
                displayName = displayName,
                phoneNumber = phoneNumber,
                vcard = vcard,
                quoted = fullQuote(quoted),
                allowUnsavedColdStart = allowUnsavedColdStart
            ).onFailure { err ->
                showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_contact))
            }
        }
    }

    /** Sends a poll (#443). Returns through a toast if it can't be sent. */
    fun sendPoll(chatJid: String, question: String, options: List<String>, multipleAnswers: Boolean) {
        viewModelScope.launch {
            WaRealtimeService.sendPoll(appContext, chatJid, question, options, multipleAnswers)
                .onFailure { err -> showToast(pollErrorText(err)) }
        }
    }

    /** Votes on a poll; an empty list takes your vote back (#443). */
    fun votePoll(pollId: String, options: List<String>) {
        viewModelScope.launch {
            WaRealtimeService.votePoll(appContext, pollId, options)
                .onFailure { err -> showToast(pollErrorText(err)) }
        }
    }

    private fun pollErrorText(err: Throwable): String {
        val raw = err.message.orEmpty()
        return when {
            raw.startsWith("ERROR_463_GUARD") -> appString(R.string.poll_error_first_message)
            raw.contains("key was not received") -> appString(R.string.poll_error_cannot_vote_here)
            raw.isNotBlank() && !raw.contains("failed") -> raw
            else -> appString(R.string.poll_error_generic)
        }
    }

    /** Looks someone up by @username (#98). The result JSON has a "status" field. */
    suspend fun findByUsername(username: String, key: String): Result<JSONObject> =
        WaRealtimeService.findByUsername(username, key)

    fun scheduleMessage(item: ScheduledMessage) {
        ScheduledMessageManager.scheduleMessage(appContext, item)
    }

    fun updateScheduledMessage(item: ScheduledMessage) {
        ScheduledMessageManager.updateScheduledMessage(appContext, item)
    }

    fun pauseScheduledMessage(id: String) {
        ScheduledMessageManager.pauseScheduledMessage(appContext, id)
    }

    fun resumeScheduledMessage(id: String) {
        ScheduledMessageManager.resumeScheduledMessage(appContext, id)
    }

    fun deleteScheduledMessage(id: String) {
        ScheduledMessageManager.deleteScheduledMessage(appContext, id)
    }

    fun retryScheduledMessage(id: String) {
        ScheduledMessageManager.retryScheduledMessage(appContext, id)
    }

    fun forwardMessage(msg: ChatMessage, targetChatJids: List<String>) {
        if (targetChatJids.isEmpty()) return
        viewModelScope.launch {
            val full = loadFullMessage(msg) ?: return@launch
            WaRealtimeService.forwardMessageToChats(appContext, full, targetChatJids)
                .onSuccess { count ->
                    showToast(if (count == 1) appString(R.string.main_view_model_forwarded_to_one_chat) else appString(R.string.main_view_model_forwarded_to_chats, count))
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_forward_failed))
                }
        }
    }

    fun forwardMessages(msgs: List<ChatMessage>, targetChatJids: List<String>) {
        if (msgs.isEmpty() || targetChatJids.isEmpty()) return
        viewModelScope.launch {
            val full = msgs.mapNotNull { loadFullMessage(it) }
            // Part A4.6: all of them to one chat, then the next, paced by the outbox as one forward.
            val outcome = if (full.isEmpty()) {
                Result.failure(IllegalStateException(appString(R.string.main_view_model_forward_failed)))
            } else {
                WaRealtimeService.forwardMessagesToChats(appContext, full, targetChatJids)
            }
            val forwardedCount = outcome.getOrNull()?.messages ?: 0
            val firstErr = outcome.exceptionOrNull()
            if (forwardedCount > 0) {
                showToast(
                    if (msgs.size == 1) appString(R.string.main_view_model_forwarded_message)
                    else appString(R.string.main_view_model_forwarded_messages, forwardedCount, msgs.size)
                )
            } else {
                showToast(firstErr?.message ?: appString(R.string.main_view_model_forward_failed))
            }
        }
    }

    fun sendStatusReply(
        status: StatusEntity,
        text: String,
        onDone: ((Boolean) -> Unit)? = null
    ) {
        if (text.isBlank()) return
        viewModelScope.launch {
            WaRealtimeService.sendStatusReply(appContext, status, text.trim())
                .onSuccess {
                    showToast(appString(R.string.main_view_model_reply_sent))
                    onDone?.invoke(true)
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_status_reply))
                    onDone?.invoke(false)
                }
        }
    }

    fun sendStatusReaction(
        status: StatusEntity,
        emoji: String
    ) {
        viewModelScope.launch {
            WaRealtimeService.sendStatusReaction(appContext, status, emoji)
                .onFailure { err ->
                    showToast(appString(R.string.main_view_model_reaction_failed, err.message))
                }
        }
    }

    fun editMessage(chatJid: String, messageId: String, newText: String) {
        if (newText.isBlank()) return
        viewModelScope.launch {
            WaRealtimeService.editOwnMessage(appContext, chatJid, messageId, newText.trim())
                .onFailure { showToast(appString(R.string.main_view_model_edit_error, it.message)) }
        }
    }

    fun revokeMessageForEveryone(chatJid: String, messageId: String) {
        val antiDeleteOn = stealthConfig.value.antiDeleteEnabled
        viewModelScope.launch {
            WaRealtimeService.revokeMessageForEveryone(appContext, chatJid, messageId)
                .onSuccess {
                    showToast(
                        if (antiDeleteOn) appString(R.string.main_view_model_deleted_for_everyone_local_copy_kept)
                        else appString(R.string.main_view_model_message_deleted_for_everyone)
                    )
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_delete_for_everyone_failed))
                }
        }
    }

    /** Part A6.5: stops the upload of a photo or video being sent; it stays, marked not sent. */
    fun cancelUpload(messageId: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.wa.beastclient.core.service.MessageOutbox.cancelUpload(appContext, messageId)
        }
    }

    /** Sends a message marked "not sent" again, under the same id. */
    fun retryUnsentMessage(messageId: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.wa.beastclient.core.service.MessageOutbox.retry(appContext, messageId)
        }
    }

    fun deleteMessageFromDevice(messageId: String) {
        viewModelScope.launch {
            WaRealtimeService.deleteMessagePermanently(appContext, messageId)
                .onSuccess {
                    showToast(appString(R.string.main_view_model_deleted_from_device))
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_delete_failed))
                }
        }
    }

    fun deleteMessagesFromDevice(messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        viewModelScope.launch {
            var deletedCount = 0
            var firstErr: Throwable? = null
            for (id in messageIds) {
                WaRealtimeService.deleteMessagePermanently(appContext, id)
                    .onSuccess { deletedCount++ }
                    .onFailure { if (firstErr == null) firstErr = it }
            }
            if (deletedCount > 0) {
                showToast(if (deletedCount == 1) appString(R.string.main_view_model_deleted_one_from_device) else appString(R.string.main_view_model_deleted_from_device_2, deletedCount))
            } else {
                showToast(firstErr?.message ?: appString(R.string.main_view_model_delete_failed))
            }
        }
    }

    fun revokeMessagesForEveryone(chatJid: String, messageIds: List<String>) {
        if (messageIds.isEmpty()) return
        val antiDeleteOn = stealthConfig.value.antiDeleteEnabled
        viewModelScope.launch {
            var revokedCount = 0
            var firstErr: Throwable? = null
            messageIds.forEachIndexed { index, id ->
                if (index > 0) kotlinx.coroutines.delay(350L)
                WaRealtimeService.revokeMessageForEveryone(appContext, chatJid, id)
                    .onSuccess { revokedCount++ }
                    .onFailure { if (firstErr == null) firstErr = it }
            }
            if (revokedCount > 0) {
                showToast(
                    if (antiDeleteOn) appString(R.string.main_view_model_deleted_for_everyone_local_copies_kept, revokedCount)
                    else if (revokedCount == 1) appString(R.string.main_view_model_deleted_one_for_everyone) else appString(R.string.main_view_model_deleted_for_everyone_count, revokedCount)
                )
            } else {
                showToast(firstErr?.message ?: appString(R.string.main_view_model_delete_for_everyone_failed))
            }
        }
    }

    fun markChatReadExplicitly(chatJid: String) {
        viewModelScope.launch {
            WaRealtimeService.markChatReadExplicitly(appContext, chatJid)
                .onSuccess { count ->
                    showToast(appString(R.string.main_view_model_sent_manual_read_receipts_msgs, count))
                }
        }
    }

    fun markReadUpToExplicitly(msg: ChatMessage) {
        viewModelScope.launch {
            WaRealtimeService.markReadUpToExplicitly(appContext, msg)
                .onSuccess { count ->
                    showToast(
                        if (count > 0) {
                            appString(R.string.main_view_model_sent_manual_read_receipts_msgs, count)
                        } else {
                            appString(R.string.main_view_model_marked_read_up_to_here)
                        }
                    )
                }
        }
    }

    fun markAudioPlayedExplicitly(msg: ChatMessage) {
        viewModelScope.launch {
            WaRealtimeService.sendManualPlayedReceipt(appContext, msg)
                .onSuccess { showToast(appString(R.string.main_view_model_sent_manual_played_receipt)) }
        }
    }

    fun markViewOnceOpened(msg: ChatMessage) {
        WaRealtimeService.markViewOnceOpened(appContext, msg)
    }

    fun downloadViewOnce(msg: ChatMessage) {
        WaRealtimeService.downloadViewOnce(appContext, msg)
    }

    fun downloadViewOnceAndMarkOpened(msg: ChatMessage) {
        WaRealtimeService.downloadViewOnceAndMarkOpened(appContext, msg)
    }

    fun deleteMessageHistoryItem(msg: ChatMessage) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteEditsForMessage(msg.id)
            if (msg.isDeletedBySender) {
                dao.deleteMessageById(msg.id)
                val path = msg.localMediaPath
                if (!path.isNullOrBlank() && dao.countMediaPathReferences(path) == 0) {
                    runCatching { File(path).delete() }
                }
                if (!dao.hasAnyDeletedMessage(msg.chatJid)) {
                    dao.getChat(msg.chatJid)?.let { c ->
                        if (c.hasDeletedMessages) dao.upsertChat(c.copy(hasDeletedMessages = false))
                    }
                }
            } else if (msg.isEdited) {
                dao.clearEditedFlagForMessage(msg.id)
                if (!dao.hasAnyEditedMessage(msg.chatJid)) {
                    dao.getChat(msg.chatJid)?.let { c ->
                        if (c.hasEditedMessages) dao.upsertChat(c.copy(hasEditedMessages = false))
                    }
                }
            }
            showToast(appString(R.string.main_view_model_removed_from_message_history))
        }
    }

    fun clearAllMessageHistory(scopedChatJid: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val targetDeleted = if (scopedChatJid.isNullOrBlank()) {
                dao.getAllDeletedMessagesOnce()
            } else {
                dao.getDeletedMessagesForChatOnce(scopedChatJid)
            }
            val mediaPaths = targetDeleted.mapNotNull { it.localMediaPath?.takeIf(String::isNotBlank) }.distinct()
            if (scopedChatJid.isNullOrBlank()) {
                dao.deleteAllSenderDeletedMessages()
                dao.deleteAllMessageEdits()
                dao.clearAllEditedFlags()
                dao.clearAllChatDeletedFlags()
                dao.clearAllChatEditedFlags()
            } else {
                dao.deleteSenderDeletedMessagesForChat(scopedChatJid)
                dao.deleteMessageEditsForChat(scopedChatJid)
                dao.clearEditedFlagsForChat(scopedChatJid)
                dao.clearChatHistoryFlags(scopedChatJid)
            }
            mediaPaths.forEach { path ->
                if (dao.countMediaPathReferences(path) == 0) {
                    runCatching { File(path).delete() }
                }
            }
            showToast(appString(R.string.main_view_model_message_history_cleared))
        }
    }

    suspend fun stageMediaForPreview(uri: Uri, rawMimeType: String?): StagedOutboundMedia? {
        val detectedMime = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
        var resolvedMime = resolveEffectiveMediaMimeType(rawMimeType, detectedMime)
        val isPhotoOrVideo = resolvedMime.startsWith("image/", ignoreCase = true) ||
            resolvedMime.startsWith("video/", ignoreCase = true)
        // Documents keep the name they had in the other app, like in WhatsApp.
        val displayName = if (isPhotoOrVideo) null else EagerMediaVault.queryDisplayName(appContext, uri)
        if (resolvedMime.equals("application/octet-stream", ignoreCase = true)) {
            // An unknown type gets a better one from the name ("Report.docx"), so it opens right.
            extensionOfName(displayName)
                ?.let { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                ?.takeIf { it.startsWith("application/", ignoreCase = true) }
                ?.let { resolvedMime = it }
        }
        val ext = when {
            resolvedMime.contains("png", ignoreCase = true) -> "png"
            resolvedMime.contains("webp", ignoreCase = true) -> "webp"
            resolvedMime.contains("gif", ignoreCase = true) -> "gif"
            resolvedMime.contains("mp4", ignoreCase = true) -> "mp4"
            resolvedMime.contains("quicktime", ignoreCase = true) -> "mov"
            resolvedMime.contains("x-matroska", ignoreCase = true) -> "mkv"
            resolvedMime.contains("webm", ignoreCase = true) -> "webm"
            resolvedMime.contains("3gpp", ignoreCase = true) -> "3gp"
            resolvedMime.contains("pdf", ignoreCase = true) -> "pdf"
            resolvedMime.contains("vcard", ignoreCase = true) || resolvedMime.contains("vcf", ignoreCase = true) -> "vcf"
            resolvedMime.startsWith("video/", ignoreCase = true) -> "mp4"
            resolvedMime.startsWith("image/", ignoreCase = true) -> "jpg"
            else -> android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime.lowercase()) ?: "bin"
        }
        val copied = if (isPhotoOrVideo) {
            EagerMediaVault.copyUriToCacheFile(appContext, uri, ext)
        } else {
            val fileName = outboundDocumentName(
                displayName = displayName,
                extFromMime = ext,
                fallbackBase = "file_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            )
            EagerMediaVault.copyUriToNamedFile(appContext, uri, fileName)
        }
        if (copied == null) {
            showToast(appString(R.string.main_view_model_unable_to_read_selected_file))
            return null
        }
        var stagedMime = resolvedMime
        if (resolvedMime.startsWith("image/", ignoreCase = true) &&
            !resolvedMime.contains("png", ignoreCase = true) &&
            !resolvedMime.contains("webp", ignoreCase = true) &&
            !resolvedMime.contains("gif", ignoreCase = true)
        ) {
            // Bake the EXIF rotation into the pixels so preview, editor, compression and the
            // receiver all see the same upright picture (#292).
            if (EagerMediaVault.normalizeImageOrientation(copied)) stagedMime = "image/jpeg"
        }
        val isVideo = stagedMime.startsWith("video/", ignoreCase = true)
        val durationSec = if (isVideo) {
            withContext(Dispatchers.IO) { probeVideoMetadata(copied).durationSec }
        } else {
            0
        }
        return StagedOutboundMedia(
            file = copied,
            mimeType = stagedMime,
            isVideo = isVideo,
            durationSec = durationSec,
            fileSize = copied.length()
        )
    }

    suspend fun stageMultipleMediaForPreview(
        uris: List<Uri>,
        fallbackMimeType: String = "image/jpeg"
    ): List<StagedOutboundMedia> = uris.mapNotNull { uri ->
        stageMediaForPreview(uri, fallbackMimeType)
    }

    /** What to hand to the sender for one outgoing video (or any media). */
    private class OutboundSendPlan(
        val file: File,
        val mimeType: String,
        val forceDocument: Boolean = false,
        /** A GIF: loops without sound, whatever quality was picked. */
        val isGif: Boolean = false,
        /** Original staged file that was replaced by a converted copy (safe to delete after sending). */
        val replacedOriginal: File? = null
    )

    /**
     * Part A4.3: video conversions started when the preview opened, by staged file path, so a
     * video that needs converting is often ready by the time Send is tapped. Local only.
     */
    private val earlyVideoPrep = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<OutboundVideoResult>>()

    /** Starts converting the videos in a preview that just opened (or grew). */
    fun startEarlyMediaPrep(items: List<StagedOutboundMedia>) {
        for (staged in items) {
            if (!staged.isVideo) continue
            earlyVideoPrep.computeIfAbsent(staged.file.absolutePath) {
                viewModelScope.async(Dispatchers.IO) {
                    val probe = OutboundVideoPreparer.probe(staged.file, staged.mimeType)
                    OutboundVideoPreparer.prepare(appContext, staged.file, probe)
                }
            }
        }
    }

    /**
     * Calls off early conversions: all of them when the preview is closed without sending, or
     * those not in [keep] (videos removed from the preview before Send). Their output is deleted.
     */
    fun dropEarlyMediaPrep(keep: Set<String> = emptySet()) {
        for (key in earlyVideoPrep.keys.toList()) {
            if (key in keep) continue
            val pending = earlyVideoPrep.remove(key) ?: continue
            pending.cancel()
            viewModelScope.launch(NonCancellable + Dispatchers.IO) {
                // Finished before the cancel: its converted copy isn't needed.
                val done = runCatching { pending.await() }.getOrNull()
                if (done is OutboundVideoResult.Ready && done.converted) runCatching { done.file.delete() }
            }
        }
    }

    /** The early conversion of [file], or null when there is none (or it was called off). */
    private suspend fun takeEarlyVideoPrep(file: File): OutboundVideoResult? {
        val pending = earlyVideoPrep.remove(file.absolutePath) ?: return null
        return try {
            pending.await()
        } catch (e: CancellationException) {
            // Called off, not this send: convert here instead.
            currentCoroutineContext().ensureActive()
            null
        } catch (t: Throwable) {
            OutboundVideoResult.SendAsDocument(file, t.message.orEmpty())
        }
    }

    /**
     * Makes sure a video is H.264/AAC MP4 before sending (#285). Returns null when the send must be
     * aborted (view-once video that could not be converted: never downgrade it to a normal file).
     * If conversion fails otherwise, the original goes out as a plain file, with a toast.
     */
    private suspend fun planOutboundSend(
        file: File,
        mimeType: String,
        isVideo: Boolean,
        isViewOnce: Boolean
    ): OutboundSendPlan? {
        if (!isVideo) {
            val gif = if (mimeType.equals("image/gif", ignoreCase = true) && !isViewOnce) {
                OutboundVideoPreparer.gifToMp4(appContext, file)
            } else {
                null
            }
            return if (gif != null) {
                OutboundSendPlan(gif, "video/mp4", isGif = true, replacedOriginal = file)
            } else {
                OutboundSendPlan(file, mimeType)
            }
        }
        val early = earlyVideoPrep[file.absolutePath]
        // Part A4.3: converted while the preview was open; often done by now.
        val prepared = (if (early?.isCompleted == true) takeEarlyVideoPrep(file) else null)
            ?: run {
                val probe = withContext(Dispatchers.IO) { OutboundVideoPreparer.probe(file, mimeType) }
                if (VideoSendPolicy.decide(probe) == VideoSendAction.TRANSCODE) {
                    showToast(appContext.getString(com.wa.beastclient.R.string.video_optimizing))
                }
                takeEarlyVideoPrep(file) ?: try {
                    OutboundVideoPreparer.prepare(appContext, file, probe)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    OutboundVideoResult.SendAsDocument(file, t.message.orEmpty())
                }
            }
        return when (prepared) {
            is OutboundVideoResult.Ready ->
                OutboundSendPlan(prepared.file, prepared.mimeType, replacedOriginal = if (prepared.converted) file else null)
            is OutboundVideoResult.SendAsDocument -> {
                if (isViewOnce) {
                    showToast(appContext.getString(com.wa.beastclient.R.string.video_viewonce_failed))
                    null
                } else {
                    showToast(appContext.getString(com.wa.beastclient.R.string.video_sent_as_file))
                    OutboundSendPlan(
                        file = withContext(Dispatchers.IO) { renameForDocumentSend(file, mimeType) },
                        mimeType = mimeType,
                        forceDocument = true,
                        replacedOriginal = file
                    )
                }
            }
        }
    }

    /** Gives a document-fallback video a readable name like video_20261201_101500.mp4. */
    private fun renameForDocumentSend(file: File, mimeType: String): File {
        val ext = when {
            mimeType.contains("mp4", ignoreCase = true) -> "mp4"
            mimeType.contains("quicktime", ignoreCase = true) -> "mov"
            else -> file.extension.ifBlank { "mp4" }
        }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val target = File(file.parentFile, "video_$stamp.$ext")
        if (target.exists()) return file
        // Copy (not rename): the same staged file may still be needed for other chats.
        return runCatching { file.copyTo(target) }.getOrDefault(file)
    }

    /**
     * Part A4.1, bubble first: shows [staged] in [chatJid] with a clock before a video is
     * converted. Null, after a toast, when it can't be sent there (the same checks as the send).
     */
    private suspend fun reserveStagedBubble(
        chatJid: String,
        staged: StagedOutboundMedia,
        caption: String,
        qualityMode: OutboundQualityMode,
        isViewOnce: Boolean,
        allowUnsavedColdStart: Boolean,
        quoted: ChatMessage? = null,
        albumParentId: String = ""
    ): OutboundReservation? = WaRealtimeService.reserveOutboundMedia(
        context = appContext,
        chatJid = chatJid,
        sourceFile = staged.file,
        mimeType = staged.mimeType,
        caption = caption,
        qualityMode = qualityMode,
        isViewOnce = isViewOnce,
        durationSec = staged.durationSec,
        allowUnsavedColdStart = allowUnsavedColdStart,
        quoted = fullQuote(quoted),
        albumParentId = albumParentId
    ).onFailure { err ->
        showToast(err.message ?: appString(R.string.main_view_model_media_send_failed))
    }.getOrNull()

    /** Takes away bubbles whose send was dropped before it started. */
    private suspend fun releaseBubbles(reservations: List<OutboundReservation?>) {
        withContext(NonCancellable) {
            reservations.forEach { it?.let { r -> WaRealtimeService.releaseOutboundReservation(appContext, r) } }
        }
    }

    /**
     * Runs [block], taking [reservations] away again if it fails or is cancelled. A bubble the
     * send already queued stays, so this is safe around the whole send.
     */
    private suspend inline fun <T> releasingOnFailure(reservations: List<OutboundReservation?>, block: () -> T): T =
        try {
            block()
        } catch (t: Throwable) {
            releaseBubbles(reservations)
            throw t
        }

    /** [planOutboundSend], taking [reservations] away again if the send is dropped. */
    private suspend fun planReserved(
        file: File,
        mimeType: String,
        isVideo: Boolean,
        isViewOnce: Boolean,
        reservations: List<OutboundReservation?>
    ): OutboundSendPlan? {
        val plan = releasingOnFailure(reservations) { planOutboundSend(file, mimeType, isVideo, isViewOnce) }
        if (plan == null) releaseBubbles(reservations)
        return plan
    }

    private suspend fun sendPlanned(
        chatJid: String,
        staged: StagedOutboundMedia,
        plan: OutboundSendPlan,
        caption: String,
        qualityMode: OutboundQualityMode,
        isViewOnce: Boolean,
        allowUnsavedColdStart: Boolean,
        quoted: ChatMessage? = null,
        album: OutboundAlbumSlot? = null,
        reservation: OutboundReservation? = null,
        waitForTurn: Boolean = true
    ): Boolean {
        var ok = false
        WaRealtimeService.sendMediaMessage(
            context = appContext,
            chatJid = chatJid,
            quoted = fullQuote(quoted),
            sourceFile = plan.file,
            mimeType = plan.mimeType,
            caption = caption,
            qualityMode = if (plan.isGif) OutboundQualityMode.GIF else qualityMode,
            isVoiceNote = false,
            durationSec = staged.durationSec,
            isViewOnce = isViewOnce,
            allowUnsavedColdStart = allowUnsavedColdStart,
            forceDocument = plan.forceDocument,
            albumParentId = album?.parentId.orEmpty(),
            albumImageCount = album?.imageCount ?: 0,
            albumVideoCount = album?.videoCount ?: 0,
            reservation = reservation,
            waitForTurn = waitForTurn
        ).onSuccess {
            ok = true
        }.onFailure { err ->
            showToast(err.message ?: appString(R.string.main_view_model_media_send_failed))
        }
        return ok
    }

    private fun deleteReplacedOriginal(plan: OutboundSendPlan) {
        val original = plan.replacedOriginal ?: return
        if (original.absolutePath != plan.file.absolutePath) runCatching { original.delete() }
    }

    private suspend fun sendStagedMediaNow(
        chatJid: String,
        staged: StagedOutboundMedia,
        caption: String,
        qualityMode: OutboundQualityMode,
        isViewOnce: Boolean,
        allowUnsavedColdStart: Boolean,
        quoted: ChatMessage? = null
    ) {
        val reservation = reserveStagedBubble(
            chatJid, staged, caption, qualityMode, isViewOnce, allowUnsavedColdStart, quoted
        ) ?: return
        releasingOnFailure(listOf(reservation)) {
            val plan = planReserved(staged.file, staged.mimeType, staged.isVideo, isViewOnce, listOf(reservation))
                ?: return
            if (sendPlanned(
                    chatJid, staged, plan, caption, qualityMode, isViewOnce, allowUnsavedColdStart, quoted,
                    reservation = reservation
                )
            ) {
                deleteReplacedOriginal(plan)
            }
        }
    }

    /**
     * Sends one staged item to several chats. The video is converted once, sent to each chat in
     * order, and the original staged copy is deleted at the end.
     */
    fun sendStagedMediaToChats(
        targets: List<String>,
        staged: StagedOutboundMedia,
        caption: String,
        qualityMode: OutboundQualityMode,
        isViewOnce: Boolean = false,
        allowUnsavedColdStart: Boolean = false
    ) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            // A chat it can't go to says so now and gets no bubble.
            val reservations = targets.map { jid ->
                reserveStagedBubble(jid, staged, caption, qualityMode, isViewOnce, allowUnsavedColdStart)
            }
            if (reservations.all { it == null }) return@launch
            releasingOnFailure(reservations) {
                val plan = planReserved(staged.file, staged.mimeType, staged.isVideo, isViewOnce, reservations)
                    ?: return@launch
                var anySent = false
                for ((index, jid) in targets.withIndex()) {
                    val reservation = reservations[index] ?: continue
                    if (sendPlanned(
                            jid, staged, plan, caption, qualityMode, isViewOnce, allowUnsavedColdStart,
                            reservation = reservation
                        )
                    ) {
                        anySent = true
                    }
                }
                if (anySent) deleteReplacedOriginal(plan)
            }
        }
    }

    /**
     * Sends several staged items one after another so chat order matches selection order. Two or
     * more photos and videos go out as one album, like WhatsApp, so they stay in one bubble with
     * the caption under them (#622).
     */
    fun sendStagedMediaBatch(
        chatJid: String,
        items: List<Pair<StagedOutboundMedia, String>>,
        qualityMode: OutboundQualityMode,
        isViewOnce: Boolean = false,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        // Videos taken out of the preview before Send don't need their early conversion.
        dropEarlyMediaPrep(keep = items.map { it.first.file.absolutePath }.toSet())
        viewModelScope.launch {
            // Part A4.1: every bubble shows at once, already in its album, before any video is
            // converted. The album is worked out again once the files are ready, under the same
            // id, so a video that has to go out as a file leaves it.
            val albumEnabled = !isViewOnce && quoted == null
            val provisionalSlots = OutboundAlbumSlot.plan(
                kinds = items.map { (staged, _) -> stagedAlbumKind(staged) },
                enabled = albumEnabled,
                newId = { com.wa.beastclient.core.service.MessageOutbox.newMessageId() }
            )
            val reservations = ArrayList<OutboundReservation>(items.size)
            for ((index, item) in items.withIndex()) {
                val (staged, caption) = item
                val reservation = reserveStagedBubble(
                    chatJid, staged, caption, qualityMode, isViewOnce, allowUnsavedColdStart,
                    quoted = if (index == 0) quoted else null,
                    albumParentId = provisionalSlots[index]?.parentId.orEmpty()
                )
                if (reservation == null) {
                    releaseBubbles(reservations)
                    return@launch
                }
                reservations += reservation
            }
            val albumId = provisionalSlots.firstNotNullOfOrNull { it?.parentId }
            releasingOnFailure(reservations) {
                // Videos are converted first, so a video that has to go out as a file isn't counted
                // in the album.
                val plans = items.mapIndexed { index, (staged, _) ->
                    planOutboundSend(staged.file, staged.mimeType, staged.isVideo, isViewOnce)
                        .also { if (it == null) releaseBubbles(listOf(reservations[index])) }
                }
                val slots = OutboundAlbumSlot.plan(
                    kinds = items.indices.map { i ->
                        val plan = plans[i]
                        when {
                            plan == null || plan.forceDocument -> null
                            items[i].first.isVideo -> OutboundAlbumSlot.Kind.VIDEO
                            plan.mimeType.startsWith("image/", ignoreCase = true) &&
                                !plan.mimeType.equals("image/gif", ignoreCase = true) -> OutboundAlbumSlot.Kind.IMAGE
                            else -> null
                        }
                    },
                    // A reply or view once can't be part of an album.
                    enabled = albumEnabled,
                    newId = { albumId ?: com.wa.beastclient.core.service.MessageOutbox.newMessageId() }
                )
                for ((index, item) in items.withIndex()) {
                    val (staged, caption) = item
                    val plan = plans[index] ?: continue
                    if (sendPlanned(
                            chatJid, staged, plan, caption, qualityMode, isViewOnce, allowUnsavedColdStart,
                            if (index == 0) quoted else null,
                            slots[index],
                            reservations[index],
                            // Part A4.3: the next item is prepared while this one uploads.
                            waitForTurn = false
                        )
                    ) {
                        deleteReplacedOriginal(plan)
                    }
                }
            }
        }
    }

    /** How [staged] would join an album before any conversion: the same rule as after it. */
    private fun stagedAlbumKind(staged: StagedOutboundMedia): OutboundAlbumSlot.Kind? = when {
        staged.isVideo -> OutboundAlbumSlot.Kind.VIDEO
        staged.mimeType.startsWith("image/", ignoreCase = true) &&
            !staged.mimeType.equals("image/gif", ignoreCase = true) -> OutboundAlbumSlot.Kind.IMAGE
        else -> null
    }

    fun sendPickedMedia(
        chatJid: String,
        uri: Uri,
        mimeType: String,
        caption: String,
        qualityMode: OutboundQualityMode,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        viewModelScope.launch {
            val staged = stageMediaForPreview(uri, mimeType) ?: return@launch
            sendStagedMediaNow(chatJid, staged, caption, qualityMode, false, allowUnsavedColdStart, quoted)
        }
    }

    /**
     * Sends [stickerFile]. [source] is the sticker message it came from (recents or favorites):
     * its copy on WhatsApp's servers is reused, and a sticker with sound keeps its sound (#403).
     */
    fun sendSticker(
        chatJid: String,
        stickerFile: File,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null,
        soundPath: String = "",
        soundMimeType: String = "",
        soundDurationSec: Int = 0,
        source: ChatMessage? = null
    ) {
        viewModelScope.launch {
            if (!stickerFile.exists() || stickerFile.length() == 0L) {
                showToast(appString(R.string.main_view_model_sticker_file_not_found))
                return@launch
            }
            WaRealtimeService.sendMediaMessage(
                context = appContext,
                chatJid = chatJid,
                quoted = fullQuote(quoted),
                sourceFile = stickerFile,
                mimeType = "image/webp",
                caption = "",
                qualityMode = OutboundQualityMode.STICKER,
                isVoiceNote = false,
                durationSec = if (soundDurationSec > 0) soundDurationSec else (source?.durationSec ?: 0),
                allowUnsavedColdStart = allowUnsavedColdStart,
                soundPath = soundPath,
                soundMimeType = soundMimeType,
                soundDurationSec = soundDurationSec,
                reuseMediaFromId = source?.id.orEmpty()
            ).onFailure { err ->
                showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_sticker))
            }
        }
    }

    /** Sends a GIF. [source] is the message it came from: its copy on WhatsApp's servers is reused. */
    fun sendGifMessage(
        chatJid: String,
        gifMp4File: File,
        caption: String = "",
        durationSec: Int = 0,
        allowUnsavedColdStart: Boolean = false,
        quoted: ChatMessage? = null,
        source: ChatMessage? = null
    ) {
        viewModelScope.launch {
            if (!gifMp4File.exists() || gifMp4File.length() == 0L) {
                showToast(appString(R.string.main_view_model_gif_file_not_found))
                return@launch
            }
            // Part A4.1: the bubble shows before a clip is converted.
            val reservation = WaRealtimeService.reserveOutboundMedia(
                context = appContext,
                chatJid = chatJid,
                sourceFile = gifMp4File,
                mimeType = "video/mp4",
                caption = caption,
                qualityMode = OutboundQualityMode.GIF,
                durationSec = durationSec,
                allowUnsavedColdStart = allowUnsavedColdStart,
                quoted = fullQuote(quoted)
            ).getOrElse { err ->
                showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_gif))
                return@launch
            }
            releasingOnFailure(listOf(reservation)) {
                // GIF clips that are HEVC or otherwise unsupported go through the same conversion.
                val plan = planReserved(gifMp4File, "video/mp4", isVideo = true, isViewOnce = false, reservations = listOf(reservation))
                    ?: return@launch
                WaRealtimeService.sendMediaMessage(
                    context = appContext,
                    chatJid = chatJid,
                    quoted = fullQuote(quoted),
                    sourceFile = plan.file,
                    mimeType = plan.mimeType,
                    forceDocument = plan.forceDocument,
                    caption = caption,
                    qualityMode = OutboundQualityMode.GIF,
                    isVoiceNote = false,
                    durationSec = durationSec,
                    allowUnsavedColdStart = allowUnsavedColdStart,
                    reservation = reservation,
                    reuseMediaFromId = if (plan.file == gifMp4File) source?.id.orEmpty() else ""
                ).onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_gif))
                }
            }
        }
    }

    private val syncedFavoriteFetch = java.util.concurrent.atomic.AtomicBoolean(false)
    private val syncedFavoriteFailures = ConcurrentHashMap.newKeySet<String>()

    /**
     * Fetches the pictures of stickers favorited in the official app, when the sticker panel opens.
     * One at a time, a limited number per opening, and each one only once: it's kept afterwards.
     * One that fails isn't retried until Wupp restarts.
     */
    fun fetchSyncedFavoriteStickers() {
        if (!syncedFavoriteFetch.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!runCatching { com.wa.bridge.whatsbridge.Whatsbridge.isConnected() }.getOrDefault(false)) return@launch
                stickerFavoritesStore.syncedWaitingForPicture()
                    .filterNot { it in syncedFavoriteFailures }
                    .take(SYNCED_FAVORITES_PER_OPEN)
                    .forEach { id ->
                        val path = runCatching {
                            com.wa.bridge.whatsbridge.Whatsbridge.downloadSyncedFavoriteSticker(id)
                        }.getOrDefault("")
                        if (path.isNotBlank()) {
                            stickerFavoritesStore.attachSyncedPicture(id, path)
                        } else {
                            syncedFavoriteFailures.add(id)
                        }
                    }
            } finally {
                syncedFavoriteFetch.set(false)
            }
        }
    }

    fun toggleFavoriteSticker(msg: ChatMessage): Boolean {
        val knownSoundPath = WaRealtimeService.stickerSoundPaths.value[msg.id]
            ?.takeIf { path -> path.isNotBlank() && File(path).let { it.exists() && it.length() > 0L } }
        val soundMime = knownSoundPath?.let { com.wa.beastclient.data.media.inferStickerAudioMimeType(it) }
        val favorited = stickerFavoritesStore.toggleFavoriteSticker(
            sha256 = msg.mediaSha256,
            localPath = msg.localMediaPath,
            messageId = msg.id,
            soundPath = knownSoundPath,
            soundMimeType = soundMime,
            soundDurationSec = msg.durationSec
        )
        if (favorited && knownSoundPath == null && msg.durationSec > 0) {
            WaRealtimeService.requestStickerSoundDownload(appContext, msg)
        }
        return favorited
    }

    fun resolveStickerSoundForSend(msg: ChatMessage): Triple<String?, String?, Int> {
        stickerFavoritesStore.findFavoriteSound(
            sha256 = msg.mediaSha256,
            localPath = msg.localMediaPath,
            messageId = msg.id
        )?.let { (path, mime, dur) ->
            return Triple(path, mime, dur)
        }
        val sessionPath = WaRealtimeService.stickerSoundPaths.value[msg.id]
            ?.takeIf { path -> path.isNotBlank() && File(path).let { it.exists() && it.length() > 0L } }
            ?: return Triple(null, null, 0)
        return Triple(
            sessionPath,
            com.wa.beastclient.data.media.inferStickerAudioMimeType(sessionPath),
            msg.durationSec.coerceAtLeast(1)
        )
    }

    /** Copies a keyboard sticker before the keyboard's read grant is released, then sends it. */
    suspend fun sendKeyboardSticker(chatJid: String, uri: Uri, quoted: ChatMessage? = null) {
        val cached = withContext(Dispatchers.IO) { EagerMediaVault.copyUriToCacheFile(appContext, uri, "webp") }
        if (cached == null) {
            showToast(appString(R.string.main_view_model_unable_to_read_selected_file))
            return
        }
        val prepared = EagerMediaVault.prepareOutboundMedia(
            context = appContext,
            sourceFile = cached,
            mimeType = "image/webp",
            mode = OutboundQualityMode.STICKER
        )
        sendSticker(chatJid, prepared.file, quoted = quoted)
    }

    /** Copies a keyboard GIF (MP4) before the read grant is released, then sends it as a GIF. */
    suspend fun sendKeyboardGifMp4(chatJid: String, uri: Uri, quoted: ChatMessage? = null) {
        val cached = withContext(Dispatchers.IO) { EagerMediaVault.copyUriToCacheFile(appContext, uri, "mp4") }
        if (cached == null) {
            showToast(appString(R.string.main_view_model_unable_to_read_selected_file))
            return
        }
        sendGifMessage(chatJid, cached, quoted = quoted)
    }

    fun sendStickerFromUri(chatJid: String, uri: Uri, allowUnsavedColdStart: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val cachedFile = EagerMediaVault.copyUriToCacheFile(appContext, uri, "webp") ?: return@launch
            val prepared = EagerMediaVault.prepareOutboundMedia(
                context = appContext,
                sourceFile = cachedFile,
                mimeType = "image/webp",
                mode = OutboundQualityMode.STICKER
            )
            sendSticker(chatJid, prepared.file, allowUnsavedColdStart = allowUnsavedColdStart)
        }
    }

    fun sendLocationMessage(
        chatJid: String,
        latitude: Double,
        longitude: Double,
        name: String = "",
        address: String = "",
        url: String = "",
        quoted: ChatMessage? = null,
        allowUnsavedColdStart: Boolean = false
    ) {
        viewModelScope.launch {
            WaRealtimeService.sendLocationMessage(
                context = appContext,
                chatJid = chatJid,
                latitude = latitude,
                longitude = longitude,
                name = name,
                address = address,
                url = url,
                quoted = fullQuote(quoted),
                allowUnsavedColdStart = allowUnsavedColdStart
            ).onFailure { err ->
                showToast(err.message ?: appString(R.string.main_view_model_failed_to_send_location))
            }
        }
    }

    fun toggleVoiceRecording(
        chatJid: String,
        hasRecordPermission: Boolean,
        allowUnsavedColdStart: Boolean = false,
        isViewOnce: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        if (_isRecordingVoice.value) {
            stopAndSendVoiceRecording(
                chatJid = chatJid,
                allowUnsavedColdStart = allowUnsavedColdStart,
                isViewOnce = isViewOnce,
                quoted = quoted
            )
        } else {
            startVoiceRecording(hasRecordPermission)
        }
    }

    /**
     * Starts recording for a hold on the mic (Part D4.6). True when it's recording; false when the
     * mic couldn't start (a toast says why). The mic permission is checked by the caller.
     */
    fun beginHeldVoiceRecording(): Boolean {
        if (_isRecordingVoice.value) return true
        startVoiceRecording(hasRecordPermission = true)
        return _isRecordingVoice.value
    }

    /** How loud the mic is right now, 0 to 1, for the live waveform. Zero when not recording. */
    fun currentVoiceLevel(): Float {
        if (!_isRecordingVoice.value || _isVoiceRecordingPaused.value) return 0f
        activeOpusRecorder?.let { return voiceLevelFromBar(it.currentLevel()) }
        val amplitude = activeRecorder?.let { rec -> runCatching { rec.maxAmplitude }.getOrDefault(0) } ?: 0
        return voiceLevelFromAmplitude(amplitude)
    }

    fun pauseOrResumeVoiceRecording() {
        if (!_isRecordingVoice.value) return
        val opusRec = activeOpusRecorder
        val rec = activeRecorder
        if (!resolveVoicePauseSupported(Build.VERSION.SDK_INT, opusRec != null)) {
            showToast(appString(R.string.main_view_model_pause_requires_android_7_or_newer))
            return
        }
        val now = System.currentTimeMillis()
        if (_isVoiceRecordingPaused.value) {
            val resumedOk = when {
                opusRec != null -> {
                    opusRec.resume()
                    true
                }
                rec != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> {
                    runCatching { rec.resume() }.isSuccess
                }
                else -> false
            }
            if (resumedOk) {
                recordingStartMs = now
                _isVoiceRecordingPaused.value = false
            }
        } else {
            val pausedOk = when {
                opusRec != null -> {
                    opusRec.pause()
                    true
                }
                rec != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> {
                    runCatching { rec.pause() }.isSuccess
                }
                else -> false
            }
            if (pausedOk) {
                accumulatedRecordingMs = computeRecordedElapsedMs(
                    isPaused = false,
                    accumulatedMs = accumulatedRecordingMs,
                    segmentStartMs = recordingStartMs,
                    nowMs = now
                )
                _isVoiceRecordingPaused.value = true
            }
        }
    }

    private fun startVoiceRecording(hasRecordPermission: Boolean) {
        if (!hasRecordPermission) {
            showToast(appString(R.string.chat_microphone_permission_required_to_record_voice))
            return
        }
        val mediaDir = EagerMediaVault.mediaDir(appContext)
        val ts = System.currentTimeMillis()
        accumulatedRecordingMs = 0L
        _isVoiceRecordingPaused.value = false

        // Prefer deterministic AudioRecord + MediaCodec(audio/opus) + RFC 7845 OggOpus muxing on Android 10+
        // so Official WhatsApp always receives spec-compliant Ogg/Opus PTT frames.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val opusFile = File(mediaDir, "ptt_rec_${ts}_opus.ogg")
            val opusRec = OpusOggVoiceRecorder(opusFile)
            if (opusRec.start()) {
                SoundPoolManager.playPttStart()
                activeOpusRecorder = opusRec
                activeRecorder = null
                activeRecordingFile = opusFile
                recordingStartMs = System.currentTimeMillis()
                _isRecordingVoice.value = true
                return
            } else {
                runCatching { opusFile.delete() }
            }
        }

        var startedRecorder: MediaRecorder? = null
        var startedFile: File? = null

        for ((idx, profile) in buildVoiceRecorderProfiles(Build.VERSION.SDK_INT).withIndex()) {
            val candidate = File(mediaDir, "ptt_rec_${ts}_$idx.${profile.ext}")
            val rec = runCatching {
                val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(appContext)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                instance.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    if (profile.isOggOpus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setOutputFormat(MediaRecorder.OutputFormat.OGG)
                        setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                    } else {
                        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    }
                    setAudioChannels(1)
                    setAudioSamplingRate(profile.sampleRateHz)
                    setAudioEncodingBitRate(profile.bitRate)
                    setOutputFile(candidate.absolutePath)
                    prepare()
                    start()
                }
                instance
            }.onFailure {
                runCatching { candidate.delete() }
            }.getOrNull()

            if (rec != null) {
                startedRecorder = rec
                startedFile = candidate
                break
            }
        }

        if (startedRecorder == null || startedFile == null) {
            activeRecorder = null
            activeOpusRecorder = null
            activeRecordingFile = null
            _isRecordingVoice.value = false
            showToast(appString(R.string.main_view_model_unable_to_access_microphone_to_record))
            return
        }

        SoundPoolManager.playPttStart()
        activeOpusRecorder = null
        activeRecorder = startedRecorder
        activeRecordingFile = startedFile
        recordingStartMs = System.currentTimeMillis()
        _isRecordingVoice.value = true
    }

    fun cancelVoiceRecording() {
        SoundPoolManager.playPttCancel()
        activeOpusRecorder?.let { rec -> viewModelScope.launch(Dispatchers.IO) { rec.cancelAndDelete() } }
        activeOpusRecorder = null
        runCatching { activeRecorder?.stop() }
        runCatching { activeRecorder?.release() }
        activeRecorder = null
        activeRecordingFile?.delete()
        activeRecordingFile = null
        accumulatedRecordingMs = 0L
        _isVoiceRecordingPaused.value = false
        _isRecordingVoice.value = false
    }

    private fun stopAndSendVoiceRecording(
        chatJid: String,
        allowUnsavedColdStart: Boolean = false,
        isViewOnce: Boolean = false,
        quoted: ChatMessage? = null
    ) {
        val opusRec = activeOpusRecorder
        activeOpusRecorder = null
        val rec = activeRecorder
        activeRecorder = null
        val file = activeRecordingFile
        activeRecordingFile = null
        val wasPaused = _isVoiceRecordingPaused.value
        val elapsedMs = computeRecordedElapsedMs(
            isPaused = wasPaused,
            accumulatedMs = accumulatedRecordingMs,
            segmentStartMs = recordingStartMs,
            nowMs = System.currentTimeMillis()
        )
        accumulatedRecordingMs = 0L
        _isVoiceRecordingPaused.value = false
        _isRecordingVoice.value = false

        viewModelScope.launch {
            // Finalizing waits for the encoder to drain (up to 5s), so keep it off the main thread.
            val stopSucceeded = kotlinx.coroutines.withContext(Dispatchers.IO) {
                when {
                    opusRec != null -> opusRec.stopAndFinalize()
                    rec != null -> {
                        val ok = runCatching { rec.stop() }.isSuccess
                        runCatching { rec.release() }
                        ok
                    }
                    else -> false
                }
            }

            if (!stopSucceeded || elapsedMs < 600L || file == null || !file.exists() || file.length() <= 1024L) {
                kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { file?.delete() } }
                showToast(
                    if (elapsedMs < 600L) appString(R.string.main_view_model_hold_longer_to_record_a_voice)
                    else appString(R.string.main_view_model_voice_recording_failed_please_try_again)
                )
                return@launch
            }

            SoundPoolManager.playPttEnd()
            val elapsedSec = ((elapsedMs + 500L) / 1000L).toInt().coerceIn(1, 300)
            val recordedWaveformCsv = opusRec?.waveformCsv().orEmpty()

            val validatedDurationSec = kotlinx.coroutines.withContext(Dispatchers.IO) {
                probeValidRecordedAudioDurationSec(file, elapsedSec)
            }
            if (validatedDurationSec <= 0) {
                runCatching { file.delete() }
                showToast(appString(R.string.main_view_model_recorded_voice_file_was_unreadable_please))
                return@launch
            }

            val dispatch = resolveOutboundAudioDispatch(file.extension)
            WaRealtimeService.sendMediaMessage(
                context = appContext,
                chatJid = chatJid,
                sourceFile = file,
                mimeType = dispatch.mimeType,
                caption = "",
                qualityMode = OutboundQualityMode.STANDARD,
                isVoiceNote = dispatch.isVoiceNote,
                durationSec = validatedDurationSec,
                isViewOnce = isViewOnce,
                waveformCsvOverride = if (dispatch.isVoiceNote) recordedWaveformCsv else "",
                allowUnsavedColdStart = allowUnsavedColdStart,
                quoted = fullQuote(quoted)
            ).onFailure { err ->
                showToast(err.message ?: appString(R.string.main_view_model_voice_send_failed))
            }
        }
    }

    fun exportMediaToGallery(localPath: String?, displayName: String, mimeType: String) {
        if (localPath.isNullOrBlank()) {
            showToast(appString(R.string.main_view_model_no_decrypted_file_on_disk_for))
            return
        }
        viewModelScope.launch {
            val resolvedMime = EagerMediaVault.resolveDownloadExportSpec(displayName, mimeType).second
            val isGalleryMedia = resolvedMime.startsWith("image/") || resolvedMime.startsWith("video/")
            EagerMediaVault.exportToGallery(appContext, File(localPath), displayName, resolvedMime)
                .onSuccess {
                    val where = if (isGalleryMedia) appString(R.string.chat_gallery) else "Downloads/Wupp"
                    showToast(appString(R.string.main_view_model_saved_to, where, displayName))
                }
                .onFailure { showToast(appString(R.string.main_view_model_export_failed, it.message)) }
        }
    }

    fun seedShowcaseData() {
        viewModelScope.launch {
            WaRealtimeService.seedBenchmarkAndShowcase(appContext)
                .onSuccess { showToast("Seeded 1,220-msg thread + all Mod showcases") }
                .onFailure { showToast("Seed failed: ${it.message}") }
        }
    }

    fun recordPrimaryHeartbeatNow() {
        StealthMatrixManager.recordPrimaryHeartbeat()
        showToast("Primary phone heartbeat reset (14d window refreshed)")
    }

    fun verifyBulkNumbers(phonesCsv: String) {
        if (phonesCsv.isBlank()) return
        viewModelScope.launch {
            WaRealtimeService.verifyBulkNumbers(phonesCsv)
                .onSuccess { _bulkVerifyOutput.value = it }
                .onFailure { _bulkVerifyOutput.value = appString(R.string.main_view_model_error, it.message) }
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            val result = WuppUpdater.checkForUpdates(appContext, silent = silent)
            if (!silent) {
                when (result) {
                    is UpdateUiState.UpToDate -> showToast(appString(R.string.main_view_model_you_re_on_the_latest_wupp, result.currentVersion))
                    is UpdateUiState.Error -> showToast(result.message)
                    else -> Unit
                }
            }
        }
    }

    fun downloadUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            WuppUpdater.downloadUpdate(appContext, release)
            val current = WuppUpdater.state.value
            if (current is UpdateUiState.Error) {
                showToast(current.message)
            }
        }
    }

    fun downloadUpdateToDevice(release: AppReleaseInfo, existingApkPath: String? = null) {
        viewModelScope.launch {
            WuppUpdater.downloadToDevice(appContext, release, existingApkPath)
                .onSuccess { savedRelPath ->
                    showToast(appString(R.string.main_view_model_saved_apk_to, savedRelPath))
                }
                .onFailure { err ->
                    showToast(err.message ?: appString(R.string.main_view_model_unable_to_save_apk_to_downloads))
                }
        }
    }

    fun installDownloadedApk(apkFile: File) {
        WuppUpdater.installApk(appContext, apkFile).onFailure { err ->
            showToast(err.message ?: appString(R.string.main_view_model_unable_to_launch_apk_installer))
        }
    }

    fun installExternalApkFallback(apkFile: File) {
        WuppUpdater.installViaExternalChooser(appContext, apkFile).onFailure { err ->
            showToast(err.message ?: appString(R.string.main_view_model_unable_to_open_external_apk_installer))
        }
    }

    fun openUpdatePrompt() {
        WuppUpdater.openPromptDialog()
    }

    fun dismissUpdatePrompt(skipVersion: Boolean = false) {
        WuppUpdater.dismissPromptDialog(appContext, skipVersion = skipVersion)
    }

    fun setUpdatePopupEnabled(enabled: Boolean) {
        WuppUpdater.setPromptEnabled(appContext, enabled)
    }

    fun setIncludePreReleases(enabled: Boolean) {
        WuppUpdater.setIncludePreReleases(appContext, enabled)
        viewModelScope.launch {
            WuppUpdater.checkForUpdates(appContext, silent = !enabled)
        }
    }

    fun setLocalContactFallbackEnabled(enabled: Boolean) {
        updateGlobalStealth { c -> c.copy(localContactFallbackEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            if (!enabled) {
                DeviceContactFallbackResolver.clearCache()
                val restored = DeviceContactFallbackResolver.restoreServerNames(
                    context = appContext,
                    dao = dao,
                    restoreFallbackOnlyJids = true
                )
                _participantMeta.value = emptyMap()
                showToast(
                    if (restored > 0) appString(R.string.main_view_model_local_contact_fallback_disabled_restored_name, restored)
                    else appString(R.string.main_view_model_local_contact_fallback_disabled)
                )
            } else {
                val updated = DeviceContactFallbackResolver.backfillMissingContactNames(
                    context = appContext,
                    dao = dao,
                    forceRefresh = true
                )
                _participantMeta.value = emptyMap()
                showToast(
                    if (updated > 0) appString(R.string.main_view_model_synced_contact_name_s_from_phonebook, updated)
                    else appString(R.string.main_view_model_local_contact_fallback_enabled)
                )
            }
        }
    }

    fun setPreferPhonebookContactNames(prefer: Boolean) {
        updateGlobalStealth { c -> c.copy(preferPhonebookContactNames = prefer) }
        viewModelScope.launch(Dispatchers.IO) {
            if (prefer) {
                val updated = DeviceContactFallbackResolver.backfillMissingContactNames(
                    context = appContext,
                    dao = dao,
                    forceRefresh = true
                )
                _participantMeta.value = emptyMap()
                showToast(
                    if (updated > 0) appString(R.string.main_view_model_showing_phonebook_names_updated, updated)
                    else appString(R.string.main_view_model_phonebook_names_prioritized_over_server_names)
                )
            } else {
                val restored = DeviceContactFallbackResolver.restoreServerNames(
                    context = appContext,
                    dao = dao,
                    restoreFallbackOnlyJids = false
                )
                _participantMeta.value = emptyMap()
                showToast(
                    if (restored > 0) appString(R.string.main_view_model_restored_server_contact_name_s, restored)
                    else appString(R.string.main_view_model_server_contact_names_prioritized)
                )
            }
        }
    }

    /** Back from the system contact editor (#458): show the new phonebook name everywhere. */
    fun applyEditedContact(jid: String, phoneDigits: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val applied = DeviceContactFallbackResolver.applyEditedContactName(appContext, dao, jid, phoneDigits)
            if (applied != null) _participantMeta.value = emptyMap()
        }
    }

    fun syncDeviceContactFallbacks(forceRefresh: Boolean = true, notifyUser: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!DeviceContactFallbackResolver.isFallbackEnabled()) {
                if (notifyUser) showToast(appString(R.string.main_view_model_local_contact_fallback_is_turned_off))
                return@launch
            }
            val updated = DeviceContactFallbackResolver.backfillMissingContactNames(
                context = appContext,
                dao = dao,
                forceRefresh = forceRefresh
            )
            // Drop cached participant entries that had neither saved nor push names from the server so open screens re-resolve.
            val currentMeta = _participantMeta.value
            val staleKeys = currentMeta.entries
                .filter { (_, v) ->
                    DeviceContactFallbackResolver.isPreferPhonebookEnabled() ||
                        (DeviceContactFallbackResolver.isServerNameMissing(v.savedName, v.jid, v.altJid) &&
                            DeviceContactFallbackResolver.isServerNameMissing(v.pushName, v.jid, v.altJid))
                }
                .map { it.key }
            if (staleKeys.isNotEmpty()) {
                _participantMeta.value = currentMeta - staleKeys.toSet()
            }
            if (notifyUser) {
                val msg = if (updated > 0) {
                    appString(R.string.main_view_model_synced_contact_name_s_from_phonebook, updated)
                } else if (DeviceContactFallbackResolver.isPreferPhonebookEnabled()) {
                    appString(R.string.main_view_model_phonebook_contacts_up_to_date)
                } else {
                    appString(R.string.main_view_model_device_contact_fallback_active_server_names)
                }
                showToast(msg)
            }
        }
    }

    fun resolveParticipantsLocally(
        jids: Collection<String>,
        forceRefreshUnresolved: Boolean = false
    ) {
        val current = _participantMeta.value
        val missing = jids
            .asSequence()
            .map { ParticipantDisplayResolver.stripDevice(it) }
            .filter { j ->
                if (j.isBlank() || !j.contains("@")) return@filter false
                val existing = current[j]
                if (existing == null) return@filter true
                forceRefreshUnresolved &&
                    !existing.isSelf &&
                    existing.savedName.isBlank() &&
                    existing.pushName.isBlank() &&
                    existing.phone.isBlank()
            }
            .distinct()
            // Skip people already being looked up: a chat now starts its lookup when it's
            // tapped and again once it opens, and the same person must not be asked twice.
            .filter { participantLookupsInFlight.add(it) }
            .toList()
        if (missing.isEmpty()) return
        // Large groups have hundreds of members: look them up 80 at a time instead of
        // dropping everyone after the first 80 (they stayed as bare numbers).
        // One batch at a time: each batch can ask WhatsApp about up to 40 unknown people, and
        // a dozen of those at once when a big group opens looks like a burst from a bot.
        viewModelScope.launch(Dispatchers.IO) {
            try {
                missing.chunked(80).forEach { resolveParticipantChunk(it) }
            } finally {
                participantLookupsInFlight.removeAll(missing.toSet())
            }
        }
    }

    private val participantLookupsInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * Starts looking up the names of a group's recent senders the moment the chat is tapped,
     * while it slides in. The chat used to start only after its messages loaded, so bubbles and
     * the header showed "~ Name +92 300..." first and then switched to saved names. Same people
     * the chat would look up anyway, so no extra requests.
     */
    fun prewarmChatNames(chatJid: String) {
        if (!chatJid.endsWith("@g.us")) return
        viewModelScope.launch(Dispatchers.IO) {
            val senders = runCatching { dao.getRecentIncomingTuplesForRead(chatJid, 60) }
                .getOrDefault(emptyList())
                .map { it.senderJid }
                .filter { it.contains("@") }
            if (senders.isNotEmpty()) resolveParticipantsLocally(senders)
        }
    }

    /** Whether only admins can post in this group, from what's already known (no lookup). */
    fun isGroupAnnounceLockedNow(chatJid: String): Boolean =
        WaRealtimeService.announceLockedGroups.value.contains(chatJid)

    private suspend fun resolveParticipantChunk(missing: List<String>) {
        withContext(Dispatchers.IO) {
            val raw = WaRealtimeService.resolveParticipantNamesJson(missing.joinToString(","))
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
            val parsed = HashMap<String, ResolvedParticipantUi>(missing.size * 2)
            val fallbackEnabled = DeviceContactFallbackResolver.isFallbackEnabled()
            val preferPhonebook = DeviceContactFallbackResolver.isPreferPhonebookEnabled()
            val status = bridgeStatus.value
            val persistedAliases = WaRealtimeService.persistedLidToPn

            suspend fun resolveOne(rawKey: String, item: JSONObject?) {
                val key = ParticipantDisplayResolver.stripDevice(rawKey)
                if (key.isBlank()) return
                var altJid = ParticipantDisplayResolver.stripDevice(item?.optString("altJid").orEmpty())
                if (altJid.isBlank()) {
                    altJid = if (key.endsWith("@lid")) {
                        persistedAliases[key].orEmpty()
                    } else if (key.endsWith("@s.whatsapp.net")) {
                        // Reverse index instead of scanning every alias for every member.
                        ParticipantDisplayResolver.lidPnIndexFor(persistedAliases)
                            .lidsByPn[key]?.firstOrNull().orEmpty()
                    } else ""
                }
                val serverSaved = item?.optString("savedName").orEmpty()
                val fallbackName = item?.optString("name").orEmpty()
                val serverPush = item?.optString("pushName").orEmpty().ifBlank { fallbackName }
                var phone = item?.optString("phone").orEmpty()
                if (phone.isBlank()) {
                    phone = when {
                        key.endsWith("@s.whatsapp.net") -> key.substringBefore("@")
                        altJid.endsWith("@s.whatsapp.net") -> altJid.substringBefore("@")
                        else -> ""
                    }
                }
                val phonebookName = if (fallbackEnabled) {
                    DeviceContactFallbackResolver.lookupForParticipant(
                        context = appContext,
                        jid = key,
                        altJid = altJid,
                        phone = phone
                    ).orEmpty()
                } else ""
                val dbContactName = listOfNotNull(
                    dao.getContact(key)?.name,
                    altJid.takeIf { it.isNotBlank() }?.let { dao.getContact(it)?.name },
                    dao.getChat(key)?.takeIf { !it.isGroup }?.name,
                    altJid.takeIf { it.isNotBlank() }?.let { dao.getChat(it)?.takeIf { c -> !c.isGroup }?.name }
                ).firstOrNull {
                    DeviceContactFallbackResolver.isUsableDisplayName(it, key, altJid)
                }.orEmpty()
                val bestServerSaved = serverSaved.takeIf {
                    DeviceContactFallbackResolver.isUsableDisplayName(it, key, altJid)
                }.orEmpty()
                val effectiveSaved = when {
                    preferPhonebook && phonebookName.isNotBlank() -> phonebookName
                    bestServerSaved.isNotBlank() -> bestServerSaved
                    dbContactName.isNotBlank() -> dbContactName
                    fallbackEnabled && DeviceContactFallbackResolver.isServerNameMissing(serverPush, key, altJid) -> phonebookName
                    else -> ""
                }
                val cleanPush = serverPush.takeIf {
                    DeviceContactFallbackResolver.isUsableDisplayName(it, key, altJid)
                }.orEmpty()
                val isSelf = item?.optBoolean("isSelf", false) == true ||
                    ParticipantDisplayResolver.isSelfParticipant(
                        rawJid = key,
                        altJid = altJid,
                        ownJid = status.ownJid,
                        ownLid = status.ownLid,
                        lidToPn = persistedAliases
                    )
                val avatarPath = item?.optString("avatarPath").orEmpty().ifBlank {
                    dao.getChat(key)?.avatarPath
                        ?: altJid.takeIf { it.isNotBlank() }?.let { dao.getChat(it)?.avatarPath }
                        ?: ""
                }
                val resolvedEntry = ResolvedParticipantUi(
                    jid = key,
                    altJid = altJid,
                    savedName = effectiveSaved,
                    pushName = cleanPush,
                    phone = phone,
                    avatarPath = avatarPath,
                    isSelf = isSelf
                )
                parsed[key] = resolvedEntry
                if (altJid.isNotBlank() && altJid != key) {
                    parsed[altJid] = resolvedEntry.copy(jid = altJid, altJid = key)
                }

                // Persist newly discovered LID<->PN pairs and heal stale Room rows locally.
                val lidPair = when {
                    key.endsWith("@lid") && altJid.endsWith("@s.whatsapp.net") -> key to altJid
                    key.endsWith("@s.whatsapp.net") && altJid.endsWith("@lid") -> altJid to key
                    else -> null
                }
                if (lidPair != null) {
                    val (lid, pn) = lidPair
                    WaRealtimeService.rememberAndPersistAlias(appContext, lidJid = lid, pnJid = pn)
                    runCatching { dao.mergeDuplicateChatAlias(canonicalJid = pn, duplicateJid = lid) }
                }
                val bestDisplayName = effectiveSaved.ifBlank { cleanPush }
                if (bestDisplayName.isNotBlank()) {
                    val targets = listOf(key, altJid).filter { it.isNotBlank() }.distinct()
                    for (t in targets) {
                        val user = t.substringBefore("@")
                        runCatching {
                            dao.updateGroupReceiptParticipantName(t, user, bestDisplayName)
                            dao.updateSenderNameForJid(t, user, bestDisplayName)
                        }
                    }
                }
            }

            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                resolveOne(key, obj.optJSONObject(key))
            }
            missing.forEach { k ->
                if (!parsed.containsKey(k)) {
                    resolveOne(k, null)
                }
            }
            if (parsed.isNotEmpty()) {
                _participantMeta.value = _participantMeta.value + parsed
            }
        }
    }

    fun resolveQuotedSendersLocally(quotedIds: Collection<String>) {
        val current = _quotedMsgMeta.value
        val missing = quotedIds
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !current.containsKey(it) }
            .distinct()
            .take(50)
            .toList()
        if (missing.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = HashMap<String, QuotedSenderMeta>(missing.size)
            val discoveredJids = mutableSetOf<String>()
            for (qid in missing) {
                val msg = dao.getMessage(qid)
                if (msg != null) {
                    resolved[qid] = QuotedSenderMeta(
                        senderJid = msg.senderJid,
                        senderName = msg.senderName,
                        isFromMe = msg.isFromMe
                    )
                    if (msg.senderJid.contains("@")) {
                        discoveredJids += msg.senderJid
                    }
                } else {
                    resolved[qid] = QuotedSenderMeta()
                }
            }
            if (resolved.isNotEmpty()) {
                _quotedMsgMeta.value = _quotedMsgMeta.value + resolved
            }
            if (discoveredJids.isNotEmpty()) {
                resolveParticipantsLocally(discoveredJids)
            }
        }
    }

    fun requestFullProfilePicture(jid: String) {
        if (jid.isBlank()) return
        WaRealtimeService.requestFullProfilePicture(jid)
    }

    suspend fun fetchOwnProfile() = WaRealtimeService.fetchOwnProfile()

    suspend fun saveOwnPushName(name: String) = WaRealtimeService.updateOwnPushName(name)
        .onSuccess { showToast(appString(R.string.main_view_model_display_name_updated)) }
        .onFailure { showToast(it.message ?: appString(R.string.main_view_model_failed_to_update_display_name)) }

    suspend fun saveOwnAbout(about: String) = WaRealtimeService.updateOwnAbout(about)
        .onSuccess { showToast(appString(R.string.main_view_model_about_updated)) }
        .onFailure { showToast(it.message ?: appString(R.string.main_view_model_failed_to_update_about)) }

    suspend fun fetchAccountPrivacy() = WaRealtimeService.fetchAccountPrivacySettings()

    suspend fun setAccountPrivacy(category: String, value: String) =
        WaRealtimeService.updateAccountPrivacySetting(category, value)
            .onSuccess {
                if (category.equals("calladd", ignoreCase = true)) {
                    val enabled = value.equals("known", ignoreCase = true)
                    StealthMatrixManager.updateConfig { cfg ->
                        when {
                            enabled && cfg.antiCallMode == com.wa.beastclient.domain.stealth.AntiCallMode.OFF ->
                                cfg.copy(antiCallMode = com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED)
                            !enabled && cfg.antiCallMode == com.wa.beastclient.domain.stealth.AntiCallMode.SILENCE_UNSAVED ->
                                cfg.copy(antiCallMode = com.wa.beastclient.domain.stealth.AntiCallMode.OFF)
                            else -> cfg
                        }
                    }
                }
            }
            .onFailure { showToast(it.message ?: appString(R.string.main_view_model_failed_to_update_privacy_setting)) }

    suspend fun setDefaultDisappearingTimer(seconds: Int) =
        WaRealtimeService.setDefaultDisappearingTimerSec(seconds)
            .onSuccess { showToast(appString(R.string.main_view_model_default_timer_updated)) }
            .onFailure { showToast(it.message ?: appString(R.string.main_view_model_failed_to_update_timer)) }

    suspend fun fetchBlockedContacts() = WaRealtimeService.fetchBlockedContacts().map { (list, supported) ->
        withContext(Dispatchers.IO) { list.map { resolveBlockedContactName(it) } } to supported
    }

    /** Fills blank blocklist names from local chats, contacts and the phonebook. No server calls. */
    private suspend fun resolveBlockedContactName(item: com.wa.beastclient.core.service.BlockedContactUi):
        com.wa.beastclient.core.service.BlockedContactUi {
        val keys = listOf(item.jid, item.altJid).filter { it.isNotBlank() }
        val phoneDigits = item.phone.filter { it.isDigit() }.ifBlank {
            keys.firstOrNull { it.endsWith("@s.whatsapp.net") }?.substringBefore("@")?.filter { it.isDigit() }.orEmpty()
        }
        fun usable(name: String?) = DeviceContactFallbackResolver.isUsableDisplayName(name, item.jid, item.altJid)
        val name = item.name.takeIf { usable(it) }
            ?: keys.firstNotNullOfOrNull { key ->
                runCatching { dao.getContact(key)?.name }.getOrNull()?.takeIf { usable(it) }
                    ?: runCatching { dao.getChat(key)?.takeIf { !it.isGroup }?.name }.getOrNull()?.takeIf { usable(it) }
            }
            ?: runCatching {
                DeviceContactFallbackResolver.lookupForParticipant(appContext, item.jid, item.altJid, phoneDigits)
            }.getOrNull()?.takeIf { usable(it) }
            ?: ""
        val phone = if (phoneDigits.isNotBlank()) {
            DeviceContactFallbackResolver.formatIntlPhoneCompact(phoneDigits).ifBlank { "+$phoneDigits" }
        } else ""
        return item.copy(name = name, phone = phone)
    }

    suspend fun setContactBlocked(jid: String, blocked: Boolean) =
        WaRealtimeService.setContactBlocked(jid, blocked)
            .onSuccess { showToast(if (blocked) appString(R.string.main_view_model_contact_blocked) else appString(R.string.main_view_model_contact_unblocked)) }
            .onFailure { showToast(it.message ?: appString(R.string.main_view_model_blocklist_update_failed)) }

    suspend fun loadStorageStats() = kotlinx.coroutines.withContext(Dispatchers.IO) {
        WaRealtimeService.computeStorageStats(appContext)
    }

    suspend fun clearTempCache(): Long = kotlinx.coroutines.withContext(Dispatchers.IO) {
        WaRealtimeService.clearSafeTempCache(appContext)
    }

    /** Space used by downloaded chat media that "delete downloaded media" would free (#464). */
    suspend fun downloadedMediaBytes(chatJid: String? = null): Long = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val plan = com.wa.beastclient.domain.storage.planDownloadedMediaCleanup(dao.getMessageMediaRefs(), chatJid)
        plan.files.sumOf { path -> ownedMediaFile(path)?.takeIf { it.isFile }?.length() ?: 0L }
    }

    /**
     * Deletes downloaded photos, videos, voice notes, documents and stickers for one chat or
     * all of them, keeping the messages so they can be downloaded again (#464). Phone-only:
     * nothing is sent to WhatsApp. Returns the bytes freed.
     */
    suspend fun deleteDownloadedMedia(chatJid: String? = null): Long = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val plan = com.wa.beastclient.domain.storage.planDownloadedMediaCleanup(dao.getMessageMediaRefs(), chatJid)
        var freed = 0L
        plan.files.forEach { path ->
            val file = ownedMediaFile(path) ?: return@forEach
            val size = if (file.isFile) file.length() else 0L
            if (!file.exists() || file.delete()) freed += size
        }
        plan.messageIds.chunked(500).forEach { dao.clearLocalMediaPaths(it) }
        freed
    }

    /** [path] as a file, only when it sits inside Wupp's own storage; never touch anything else. */
    private fun ownedMediaFile(path: String): java.io.File? = runCatching {
        val file = java.io.File(path).canonicalFile
        val roots = listOfNotNull(appContext.filesDir?.parentFile, appContext.getExternalFilesDir(null)?.parentFile)
            .map { it.canonicalPath + java.io.File.separator }
        file.takeIf { f -> roots.any { f.path.startsWith(it) } }
    }.getOrNull()

    private fun showToast(text: String) {
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(appContext, text, Toast.LENGTH_SHORT).show()
        }
    }
}

data class ResolvedParticipantUi(
    val jid: String,
    val altJid: String = "",
    val savedName: String = "",
    val pushName: String = "",
    val phone: String = "",
    val avatarPath: String = "",
    val isSelf: Boolean = false
)

data class QuotedSenderMeta(
    val senderJid: String = "",
    val senderName: String = "",
    val isFromMe: Boolean = false
)

internal data class VoiceRecorderProfile(
    val isOggOpus: Boolean,
    val sampleRateHz: Int,
    val bitRate: Int,
    val ext: String
)

internal data class OutboundAudioDispatch(
    val mimeType: String,
    val isVoiceNote: Boolean
)

internal fun buildVoiceRecorderProfiles(sdkInt: Int): List<VoiceRecorderProfile> =
    if (sdkInt >= Build.VERSION_CODES.Q) {
        listOf(
            VoiceRecorderProfile(isOggOpus = true, sampleRateHz = 48_000, bitRate = 32_000, ext = "ogg"),
            VoiceRecorderProfile(isOggOpus = true, sampleRateHz = 16_000, bitRate = 24_000, ext = "ogg"),
            VoiceRecorderProfile(isOggOpus = false, sampleRateHz = 44_100, bitRate = 64_000, ext = "m4a")
        )
    } else {
        listOf(
            VoiceRecorderProfile(isOggOpus = false, sampleRateHz = 44_100, bitRate = 64_000, ext = "m4a")
        )
    }

internal fun resolveOutboundAudioDispatch(extension: String): OutboundAudioDispatch {
    val cleanExt = extension.trim().lowercase()
    return if (cleanExt == "ogg" || cleanExt == "opus") {
        OutboundAudioDispatch(mimeType = "audio/ogg; codecs=opus", isVoiceNote = true)
    } else {
        // Send AAC/M4A as standard audio instead of PTT=true so WhatsApp's Opus PTT player never fails to open it.
        OutboundAudioDispatch(mimeType = "audio/mp4", isVoiceNote = false)
    }
}

internal fun hasValidAudioContainerHeader(extension: String, headerBytes: ByteArray): Boolean {
    val cleanExt = extension.trim().lowercase()
    return when (cleanExt) {
        "ogg", "opus" -> {
            headerBytes.size >= 4 &&
                headerBytes[0] == 'O'.code.toByte() &&
                headerBytes[1] == 'g'.code.toByte() &&
                headerBytes[2] == 'g'.code.toByte() &&
                headerBytes[3] == 'S'.code.toByte()
        }
        "m4a", "mp4" -> {
            headerBytes.size >= 8 &&
                headerBytes[4] == 'f'.code.toByte() &&
                headerBytes[5] == 't'.code.toByte() &&
                headerBytes[6] == 'y'.code.toByte() &&
                headerBytes[7] == 'p'.code.toByte()
        }
        else -> headerBytes.size >= 8
    }
}

private fun probeValidRecordedAudioDurationSec(file: File, fallbackElapsedSec: Int): Int {
    if (!file.exists() || file.length() <= 1024L) return 0
    val header = ByteArray(16)
    val readLen = runCatching {
        file.inputStream().use { input -> input.read(header).coerceAtLeast(0) }
    }.getOrDefault(0)
    if (!hasValidAudioContainerHeader(file.extension, header.copyOf(readLen))) return 0
    if (!hasExtractableAudioTrack(file)) return 0

    val retriever = MediaMetadataRetriever()
    val durationMs = try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
        -1L
    } finally {
        runCatching { retriever.release() }
    }
    if (durationMs < 0L) return 0
    if (durationMs == 0L) return fallbackElapsedSec.coerceIn(1, 300)
    return ((durationMs + 500L) / 1000L).toInt().coerceIn(1, 300)
}

/**
 * A recorder level (6-100, from the RMS of a 20 ms frame) as 0-1 for the live waveform. Square
 * root so normal speech (levels 10-50) fills the bars instead of hugging the bottom.
 */
internal fun voiceLevelFromBar(bar: Int): Float =
    if (bar <= 0) 0f else kotlin.math.sqrt(bar.coerceIn(0, 100) / 100f)

/** [android.media.MediaRecorder.getMaxAmplitude] (0-32767) as 0-1, same curve as [voiceLevelFromBar]. */
internal fun voiceLevelFromAmplitude(amplitude: Int): Float =
    if (amplitude <= 0) 0f else kotlin.math.sqrt(amplitude.coerceIn(0, 32767) / 32767f)

internal fun computeRecordedElapsedMs(
    isPaused: Boolean,
    accumulatedMs: Long,
    segmentStartMs: Long,
    nowMs: Long
): Long {
    val safeAcc = accumulatedMs.coerceAtLeast(0L)
    if (isPaused) return safeAcc
    val segmentMs = if (segmentStartMs > 0L) (nowMs - segmentStartMs).coerceAtLeast(0L) else 0L
    return safeAcc + segmentMs
}

internal fun resolveVoicePauseSupported(sdkInt: Int, isOpusRecorder: Boolean): Boolean =
    isOpusRecorder || sdkInt >= Build.VERSION_CODES.N

/**
 * Merges persisted favorite sticker records (durable local copies) with uncapped local DB stickers
 * matching [favoriteKeys], newest-favorited first, deduplicated cleanly without blank-key collisions.
 */
/** How many favorites from the phone get their picture fetched each time the sticker panel opens. */
private const val SYNCED_FAVORITES_PER_OPEN = 24

internal fun resolveFavoriteStickerEntities(
    allLocalStickers: List<MessageEntity>,
    favoriteRecords: List<FavoriteStickerRecord>,
    favoriteKeys: Set<String>,
    fileExists: (String) -> Boolean = { path ->
        path.isNotBlank() && File(path).let { it.exists() && it.length() > 0L }
    }
): List<MessageEntity> {
    if (favoriteRecords.isEmpty() && favoriteKeys.isEmpty()) return emptyList()

    val result = mutableListOf<MessageEntity>()
    val seenKeys = HashSet<String>()
    val seenIds = HashSet<String>()

    fun recordSeen(msg: MessageEntity, extraKeys: Collection<String> = emptyList()) {
        seenIds.add(msg.id)
        seenKeys.addAll(
            collectStickerLookupKeys(
                sha256 = msg.mediaSha256,
                localPath = msg.localMediaPath,
                messageId = msg.id,
                extraPaths = extraKeys
            )
        )
    }

    // 1. Persisted favorite records first (newest-favorited first)
    favoriteRecords.forEach { rec ->
        val recLookupKeys = collectStickerLookupKeys(
            sha256 = rec.sha256,
            localPath = rec.filePath,
            messageId = rec.messageId,
            extraPaths = listOf(rec.key, rec.originalPath)
        )
        if (recLookupKeys.any { it in seenKeys }) return@forEach

        val matchedDb = allLocalStickers.firstOrNull { dbMsg ->
            val dbKeys = collectStickerLookupKeys(dbMsg.mediaSha256, dbMsg.localMediaPath, dbMsg.id)
            dbKeys.any { it in recLookupKeys }
        }
        val resolvedPath = rec.filePath.takeIf(fileExists)
            ?: rec.originalPath.takeIf(fileExists)
            ?: matchedDb?.localMediaPath?.takeIf(fileExists)
            ?: return@forEach

        val baseId = matchedDb?.id
            ?: rec.messageId.takeIf { it.isNotBlank() }
            ?: "fav_${rec.key}"
        val uniqueId = if (seenIds.contains(baseId)) "fav_${rec.key}_${result.size}" else baseId

        val entity = if (matchedDb != null) {
            matchedDb.copy(
                id = uniqueId,
                localMediaPath = resolvedPath,
                mediaSha256 = matchedDb.mediaSha256?.takeIf { it.isNotBlank() } ?: rec.sha256.takeIf { it.isNotBlank() },
                durationSec = matchedDb.durationSec.takeIf { it > 0 } ?: rec.soundDurationSec
            )
        } else {
            MessageEntity(
                id = uniqueId,
                chatJid = "favorites@local",
                senderJid = "favorites@local",
                senderName = "Favorite",
                isFromMe = true,
                timestamp = rec.addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                body = "",
                msgType = "STICKER",
                mimeType = "image/webp",
                localMediaPath = resolvedPath,
                mediaSha256 = rec.sha256.takeIf { it.isNotBlank() },
                durationSec = rec.soundDurationSec
            )
        }
        result.add(entity)
        recordSeen(entity, recLookupKeys)
    }

    // 2. Fallback: DB stickers matched via legacy SharedPreferences or synced favorite keys
    allLocalStickers.forEach { msg ->
        val path = msg.localMediaPath.orEmpty()
        if (!fileExists(path)) return@forEach
        if (!isStickerMatchedByFavoriteKeys(msg.mediaSha256, path, msg.id, favoriteKeys)) return@forEach
        val msgKeys = collectStickerLookupKeys(msg.mediaSha256, path, msg.id)
        if (msgKeys.any { it in seenKeys } || seenIds.contains(msg.id)) return@forEach
        result.add(msg)
        recordSeen(msg)
    }

    return result
}

/** Bottom bar id of the Communities tab (see DEFAULT_NAV_TAB_ORDER). */
internal const val COMMUNITIES_TAB_ID = 2

/** Gap between messages when sending one text to several chats: 2 to 4.5 seconds (#396). */
/** "123:4@s.whatsapp.net" → "123@s.whatsapp.net", so device ids don't hide a saved contact. */
internal fun normalizeSenderJid(jid: String): String {
    val clean = jid.trim()
    if (!clean.contains("@")) return clean
    return clean.substringBefore("@").substringBefore(":") + "@" + clean.substringAfter("@")
}

/** A one-to-one chat with a person (not a group, channel, broadcast or status). */
internal fun isPersonChatJid(jid: String): Boolean =
    jid.endsWith("@s.whatsapp.net", ignoreCase = true) || jid.endsWith("@lid", ignoreCase = true)

/** Person chats that are neither saved nor known under a saved alias (lid ↔ phone). */
internal fun unsavedPersonChats(
    chatJids: List<String>,
    savedJids: Set<String>,
    aliases: Map<String, String>
): Set<String> {
    return chatJids.asSequence()
        .map { normalizeSenderJid(it) }
        .filter { jid -> jid !in savedJids && aliases[jid]?.let { normalizeSenderJid(it) in savedJids } != true }
        .toSet()
}

/** Group jids whose last sender is neither saved nor known under a saved alias (lid ↔ phone). */
internal fun groupsWithUnsavedSender(
    rows: List<com.wa.beastclient.data.db.GroupLastSenderRow>,
    savedJids: Set<String>,
    aliases: Map<String, String>
): Set<String> = rows.asSequence()
    .filter { row ->
        val jid = normalizeSenderJid(row.senderJid)
        jid !in savedJids && aliases[jid]?.let { normalizeSenderJid(it) in savedJids } != true
    }
    .map { it.chatJid }
    .toSet()

/** What a group screen shows about its members (Part A3.11). [loaded] is false until Room answers. */
data class GroupMembersUi(
    val members: List<String> = emptyList(),
    val admins: Set<String> = emptySet(),
    val loaded: Boolean = false
)
