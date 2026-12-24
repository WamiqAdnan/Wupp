package com.wa.beastclient.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import com.wa.beastclient.core.linkpreview.LinkPreviewData
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.ResolvedParticipantUi
import com.wa.beastclient.ui.components.SharedContactPreview
import com.wa.beastclient.ui.components.StagedOutboundMedia
import java.io.File
import kotlinx.coroutines.Job

/**
 * What's open, picked or typed on one chat's screen. One of these is kept per open chat.
 *
 * It's a class, not a long list of variables in [ChatScreen], because that function grew past what
 * Android and R8 can handle: opening a chat crashed (#825).
 */
@Stable
internal class ChatScreenState(
    draft: MutableState<TextFieldValue>,
    dockExpanded: MutableState<Boolean>
) {
    var draftValue by draft
    var isDockExpanded by dockExpanded
    var pinDurationDialogTarget by mutableStateOf<ChatMessage?>(null)
    var announcementThreadTarget by mutableStateOf<ChatMessage?>(null)
    var coldStartConfirmed by mutableStateOf(false)
    var pendingGhostGuardAction by mutableStateOf<(() -> Unit)?>(null)
    var ghostGuardDontAskAgain by mutableStateOf(false)
    var pendingStickerConfirm by mutableStateOf<PendingStickerConfirm?>(null)
    var pendingColdStartAction by mutableStateOf<(() -> Unit)?>(null)
    var replyTarget by mutableStateOf<ChatMessage?>(null)
    var showCallingSetupDialog by mutableStateOf(false)
    var pendingSetupOfficialFallbackDigits by mutableStateOf("")
    var pendingColdCallVideo by mutableStateOf<Boolean?>(null)
    var pendingPermissionCallIsVideo by mutableStateOf<Boolean?>(null)
    var pendingParticipantCall by mutableStateOf<Pair<ParticipantPopupTarget, Boolean>?>(null)

    // Tapping a call in the chat asks first (voice or video) instead of calling straight away.
    var callBackConfirmIsVideo by mutableStateOf<Boolean?>(null)

    // Set once you drag the chat yourself; jumps to a reply or to the bottom don't count. The
    // "load older from phone" row only asks by itself after this (Part A5).
    var userScrolledChat by mutableStateOf(false)
    var scrollToBottomPending by mutableStateOf(false)
    var highlightedMessageId by mutableStateOf<String?>(null)
    var activeJumpJob by mutableStateOf<Job?>(null)
    var didScrollToUnreadDivider by mutableStateOf(false)
    var initialUnreadCount by mutableStateOf<Int?>(null)
    var lastLatestMsgId by mutableStateOf<String?>(null)
    var statusTrackerSeeded by mutableStateOf(false)
    var lastReadToastAtMs by mutableLongStateOf(0L)
    var readReceiptBannerTitle by mutableStateOf<String?>(null)
    var ghostMentionEveryone by mutableStateOf(false)

    // Where the message box sits on screen, so the @mention list can line up with it (#766).
    var composerPillLeftPx by mutableStateOf(0f)
    var composerPillRightPx by mutableStateOf(0f)
    var draftLinkPreview by mutableStateOf<LinkPreviewData?>(null)
    var dismissedLinkUrl by mutableStateOf<String?>(null)
    var qualityMode by mutableStateOf(OutboundQualityMode.HD)
    var showAttachTray by mutableStateOf(false)
    var showEmojiPicker by mutableStateOf(false)
    var holdDockForIme by mutableStateOf(false)
    var typedThisVisit by mutableStateOf(false)
    var showSearchInChat by mutableStateOf(false)
    var inChatQuery by mutableStateOf("")
    var inChatMatches by mutableStateOf<List<ChatMessage>>(emptyList())
    var showOverflow by mutableStateOf(false)
    var showSelectionOverflow by mutableStateOf(false)
    var showGhostOverrideSheet by mutableStateOf(false)
    var showStickerStudioDialog by mutableStateOf(false)
    var showChatHistorySheet by mutableStateOf(false)
    var editHistoryTarget by mutableStateOf<ChatMessage?>(null)
    var reactionDetailsTarget by mutableStateOf<ChatMessage?>(null)
    var groupReceiptsTarget by mutableStateOf<ChatMessage?>(null)
    var actionMenuTarget by mutableStateOf<ChatMessage?>(null)
    var deleteConfirmTarget by mutableStateOf<ChatMessage?>(null)
    var forwardTarget by mutableStateOf<ChatMessage?>(null)
    var showMoreReactionEmojis by mutableStateOf(false)
    var showReactionEmojiInput by mutableStateOf(false)
    var editMessageDialogTarget by mutableStateOf<ChatMessage?>(null)
    var mediaLightboxTarget by mutableStateOf<ChatMessage?>(null)

    // The album page (all photos and videos of one album), by message id.
    var albumPageIds by mutableStateOf<List<String>?>(null)

    // The photo the album page opens at, when it isn't the first one.
    var albumPageStartId by mutableStateOf<String?>(null)

    // Picking any emoji for a photo on the album page or in full screen.
    var mediaReactionPickerTarget by mutableStateOf<ChatMessage?>(null)
    var pendingViewOnceSheetTarget by mutableStateOf<ChatMessage?>(null)
    var activeStickerActionMsg by mutableStateOf<ChatMessage?>(null)
    var pdfViewerTarget by mutableStateOf<Pair<File, String>?>(null)
    var pendingOutboundPreviews by mutableStateOf<List<StagedOutboundMedia>>(emptyList())

    // The camera was opened from the preview to add more items to it.
    var addingToPreview by mutableStateOf(false)
    var showProfilePhotoLightbox by mutableStateOf(false)
    var participantAvatarTarget by mutableStateOf<Triple<String, String, String?>?>(null)
    var participantPopupTarget by mutableStateOf<ParticipantPopupTarget?>(null)
    var showWallpaperDialog by mutableStateOf(false)
    var showShareLocationSheet by mutableStateOf(false)
    var showCreatePollDialog by mutableStateOf(false)
    var callMessageActionTarget by mutableStateOf<ChatMessage?>(null)
    var callInfoDialogTarget by mutableStateOf<ChatMessage?>(null)
    var showScheduleDialog by mutableStateOf(false)
    var showQuickSchedule by mutableStateOf(false)
    var showScheduledSheet by mutableStateOf(false)
    var editingScheduledMessage by mutableStateOf<ScheduledMessage?>(null)

    // Multi-selection: keyed by message id so toggling is O(1).
    var selectedMessages by mutableStateOf<Map<String, ChatMessage>>(emptyMap())

    // Bulk delete/forward targets (populated when the user triggers the action from multi-select bar).
    var deleteConfirmTargets by mutableStateOf<List<ChatMessage>>(emptyList())
    var forwardTargets by mutableStateOf<List<ChatMessage>>(emptyList())
    var showInAppContactPicker by mutableStateOf(false)
    var pendingShareContact by mutableStateOf<SharedContactPreview?>(null)
    var micPermStartsHandsFree by mutableStateOf(false)
    var bottomOverlayPx by mutableIntStateOf(0)

    // The @mention list floats over the messages, as in WhatsApp, so the chat doesn't jump up.
    var mentionListPx by mutableIntStateOf(0)
    var overlayOriginInRoot by mutableStateOf(Offset.Zero)
    var overlaySizePx by mutableStateOf(IntSize.Zero)
    var selectTextTarget by mutableStateOf<ChatMessage?>(null)
    var pendingTranscribeSetupTarget by mutableStateOf<ChatMessage?>(null)

    fun openAlbumPage(items: List<ChatMessage>, startAt: ChatMessage? = null) {
        albumPageStartId = startAt?.id
        albumPageIds = items.map { it.id }
    }
}

@Composable
internal fun rememberChatScreenState(chatJid: String, viewModel: MainViewModel): ChatScreenState {
    val initialDraft = remember(chatJid) { viewModel.getChatDraft(chatJid) }
    val draft = rememberSaveable(chatJid, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                text = initialDraft,
                selection = TextRange(initialDraft.length)
            )
        )
    }
    val dockExpanded = rememberSaveable(chatJid) { mutableStateOf(false) }
    return remember(chatJid) { ChatScreenState(draft, dockExpanded) }
}

/** Names and pictures of the people in a chat, from what the phone already knows. */
@Immutable
internal class ChatPeople(
    val participantMeta: Map<String, ResolvedParticipantUi>,
    val chatsByJid: Map<String, ChatEntity>,
    val contactsByJid: Map<String, ContactEntity>,
    val senderPushByJid: Map<String, String>,
    val lidToPnMap: Map<String, String>,
    val ownAvatarJid: String,
    val ownAvatarPath: String?
)
