package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.theme.WuppChatColors
import com.wa.beastclient.ui.camera.WuppCameraLauncher
import com.wa.beastclient.domain.stealth.ChatTextDirection
import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.extractDialablePhoneDigits
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.BridgeStatus
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEditEntity
import com.wa.beastclient.data.db.MessageReactionEntity
import com.wa.beastclient.data.db.displayCopy
import com.wa.beastclient.data.media.isStickerMatchedByFavoriteKeys
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.withMentions
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.stealth.ChatWallpaperOverride
import com.wa.beastclient.domain.stealth.EffectiveChatPrivacy
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.calling.CallingSetupDialog
import com.wa.beastclient.ui.components.AnimatedStickerImage
import com.wa.beastclient.ui.components.CallBackConfirmSheet
import com.wa.beastclient.ui.components.ContactSharingHelper
import com.wa.beastclient.ui.components.DoodleBackground
import com.wa.beastclient.ui.components.ForwardMessageDialog
import com.wa.beastclient.ui.components.FullScreenMediaViewer
import com.wa.beastclient.ui.components.InAppContactPickerSheet
import com.wa.beastclient.ui.components.InAppPdfViewerDialog
import com.wa.beastclient.ui.components.MessageHistorySheet
import com.wa.beastclient.ui.components.MessageInfoPage
import com.wa.beastclient.ui.components.OutboundMediaPreviewDialog
import com.wa.beastclient.ui.components.PerChatQuickControlsSheet
import com.wa.beastclient.ui.components.PinDurationDialog
import com.wa.beastclient.ui.components.ProfilePhotoLightbox
import com.wa.beastclient.ui.components.QuickScheduleSheet
import com.wa.beastclient.ui.components.ReactionQuickAddDialog
import com.wa.beastclient.ui.components.ScheduleMessageDialog
import com.wa.beastclient.ui.components.ScheduledMessagesSheet
import com.wa.beastclient.ui.components.SendContactPreviewDialog
import com.wa.beastclient.ui.components.ShareLocationSheet
import com.wa.beastclient.ui.components.StickerStudioDialog
import com.wa.beastclient.ui.components.WallpaperPickerDialog
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Privacy settings, sticker sheets, message history and wallpaper of this chat. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChatSettingsPopups(
    chatJid: String,
    viewModel: MainViewModel,
    onOpenContactInfo: (String) -> Unit,
    chat: ChatEntity?,
    ui: ChatScreenState,
    people: ChatPeople,
    bridgeStatus: BridgeStatus,
    stealthConfig: GlobalStealthConfig,
    effectivePrivacy: EffectiveChatPrivacy?,
    effectiveWallpaper: ChatWallpaperOverride,
    hasChatWallpaperOverride: Boolean,
    allowUnsavedColdStartFlag: Boolean,
    canSendOutbound: Boolean,
    allChats: List<ChatEntity>,
    allContacts: List<ContactEntity>,
    deletedHistory: List<ChatMessage>,
    editedHistory: List<ChatMessage>,
    allEditsHistory: List<MessageEditEntity>,
    favoriteStickerKeys: Set<String>,
    runWithOutboundGuard: (() -> Unit) -> Unit
) {
    val colors = LocalWaColors.current
    // Per-Chat Quick Controls & Privacy Sheet
    if (ui.showGhostOverrideSheet) {
        val chatSavedCount = remember(deletedHistory, editedHistory, chatJid) {
            (deletedHistory.asSequence().filter { it.chatJid == chatJid }.map { it.id } +
                editedHistory.asSequence().filter { it.chatJid == chatJid }.map { it.id }).toSet().size
        }
        PerChatQuickControlsSheet(
            chat = chat,
            chatJid = chatJid,
            effectivePrivacy = effectivePrivacy,
            stealthConfig = stealthConfig,
            savedHistoryCount = chatSavedCount,
            onSavePrivacyOverride = { sendRead, sendPlayed, sendTyping ->
                viewModel.saveChatPrivacyOverride(chatJid, sendRead, sendPlayed, sendTyping)
            },
            onClearPrivacyOverride = { viewModel.clearChatPrivacyOverride(chatJid) },
            onSetGalleryVisibility = { overrideVisible ->
                viewModel.setChatMediaVisibility(chatJid, overrideVisible)
            },
            onTogglePin = { chat?.let { viewModel.togglePinChat(it) } },
            onToggleMute = { chat?.let { viewModel.muteChats(listOf(it.jid), !it.isMuted) } },
            onToggleFavorite = { chat?.let { viewModel.toggleFavoriteChat(it) } },
            onToggleLock = {
                chat?.let {
                    // Locking the chat you're in keeps it open until Wupp goes to the background (#649).
                    if (!it.isLocked) {
                        com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(chatJid)
                        com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(it.jid)
                    }
                    viewModel.setChatLock(it.jid, !it.isLocked)
                }
            },
            onOpenWallpaper = { ui.showWallpaperDialog = true },
            onOpenChatHistory = { ui.showChatHistorySheet = true },
            onSetHideChatNames = { enabled -> viewModel.setChatHideNames(chatJid, enabled) },
            onSetHideChatDps = { enabled -> viewModel.setChatHideDps(chatJid, enabled) },
            onSetTextDirection = { mode -> viewModel.setPerChatTextDirection(chatJid, mode) },
            onSetHideChatNamesAndDps = { enabled -> viewModel.setChatHideNamesAndDps(chatJid, enabled) },
            onSetKeepHistory = { keep -> viewModel.setChatKeepsHistory(chatJid, keep) },
            contactsByJid = people.contactsByJid,
            lidToPn = people.lidToPnMap,
            onDismiss = { ui.showGhostOverrideSheet = false }
        )
    }

    if (ui.showStickerStudioDialog) {
        StickerStudioDialog(
            canSendNow = canSendOutbound,
            onSaveToPack = { bmp, label, soundUri -> viewModel.saveCustomSticker(bmp, label, soundUri) },
            onSaveAndSend = { bmp, label, soundUri ->
                runWithOutboundGuard {
                    viewModel.saveCustomStickerAndSend(
                        chatJid = chatJid,
                        bitmap = bmp,
                        label = label,
                        soundUri = soundUri,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag,
                        quoted = ui.replyTarget
                    )
                    ui.replyTarget = null
                }
            },
            onDismiss = { ui.showStickerStudioDialog = false }
        )
    }

    ui.activeStickerActionMsg?.let { stickerMsg ->
        val file = stickerMsg.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        val isFav = isStickerMatchedByFavoriteKeys(
            sha256 = stickerMsg.mediaSha256,
            localPath = stickerMsg.localMediaPath,
            messageId = stickerMsg.id,
            favoriteKeys = favoriteStickerKeys
        )

        AlertDialog(
            onDismissRequest = { ui.activeStickerActionMsg = null },
            title = {
                Text(
                    text = stringResource(R.string.ui_chat_sticker),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (file != null) {
                        AnimatedStickerImage(
                            file = file,
                            contentDescription = appString(R.string.chat_sticker_preview),
                            maxDecodeDimPx = 512,
                            modifier = Modifier.size(160.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.toggleFavoriteSticker(stickerMsg)
                            ui.activeStickerActionMsg = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.pillActiveBg,
                            contentColor = colors.brightGreen
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = null,
                            tint = if (isFav) colors.brightGreen else colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFav) appString(R.string.chat_peek_remove_favorite) else appString(R.string.chat_peek_add_favorite),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ui.activeStickerActionMsg = null }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (ui.showChatHistorySheet) {
        LaunchedEffect(deletedHistory, editedHistory) {
            val histJids = (deletedHistory + editedHistory)
                .asSequence()
                .filter { it.chatJid == chatJid && !it.isFromMe }
                .map { it.senderJid }
                .filter { it.contains("@") }
                .distinct()
                .toList()
            if (histJids.isNotEmpty()) viewModel.resolveParticipantsLocally(histJids)
        }
        MessageHistorySheet(
            deletedMessages = deletedHistory,
            editedMessages = editedHistory,
            allEdits = allEditsHistory,
            chats = allChats,
            initialChatJid = chatJid,
            onJumpToChat = { targetJid ->
                if (targetJid != chatJid) onOpenContactInfo(targetJid)
            },
            onDeleteEntry = { viewModel.deleteMessageHistoryItem(it) },
            onClearAll = { scoped -> viewModel.clearAllMessageHistory(scoped) },
            onDismiss = { ui.showChatHistorySheet = false },
            participantMeta = people.participantMeta,
            contacts = allContacts,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }

    if (ui.showWallpaperDialog) {
        val chatTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        WallpaperPickerDialog(
            currentUri = stealthConfig.chatWallpaperUri,
            currentDim = stealthConfig.chatWallpaperDim,
            showDoodleOnPresets = stealthConfig.chatWallpaperShowDoodle,
            currentScale = stealthConfig.chatWallpaperScale,
            currentOffsetX = stealthConfig.chatWallpaperOffsetX,
            currentOffsetY = stealthConfig.chatWallpaperOffsetY,
            onSelectUri = { viewModel.setChatWallpaper(it) },
            onPickCustomImage = { viewModel.importChatWallpaperFromUri(it) },
            onDimChange = { viewModel.setChatWallpaperDim(it) },
            onToggleDoodle = { viewModel.setChatWallpaperShowDoodle(it) },
            onPositionChange = { scale, ox, oy -> viewModel.setChatWallpaperPosition(scale, ox, oy) },
            onDismiss = { ui.showWallpaperDialog = false },
            chatTitle = chatTitle,
            hasChatOverride = hasChatWallpaperOverride,
            chatUri = effectiveWallpaper.uri,
            chatDim = effectiveWallpaper.dim,
            chatShowDoodle = effectiveWallpaper.showDoodle,
            chatScale = effectiveWallpaper.scale,
            chatOffsetX = effectiveWallpaper.offsetXFraction,
            chatOffsetY = effectiveWallpaper.offsetYFraction,
            onSelectChatUri = { viewModel.setPerChatWallpaper(chatJid, it) },
            onPickChatCustomImage = { viewModel.importPerChatWallpaperFromUri(chatJid, it) },
            onChatDimChange = { viewModel.setPerChatWallpaperDim(chatJid, it) },
            onToggleChatDoodle = { viewModel.setPerChatWallpaperShowDoodle(chatJid, it) },
            onChatPositionChange = { scale, ox, oy -> viewModel.setPerChatWallpaperPosition(chatJid, scale, ox, oy) },
            onResetChatToGlobal = { viewModel.clearPerChatWallpaper(chatJid) }
        )
    }
}

/** Sending a message later, and the messages waiting to go out. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChatSchedulePopups(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    pendingMentions: MutableMap<String, String>
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    if (ui.showScheduleDialog) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ScheduleMessageDialog(
            chatJid = chatJid,
            chatTitle = resolvedTitle,
            initialMessage = ui.editingScheduledMessage,
            initialText = if (ui.editingScheduledMessage == null) ui.draftValue.text else "",
            colors = colors,
            onDismiss = {
                ui.showScheduleDialog = false
                ui.editingScheduledMessage = null
            },
            onSave = { typed ->
                // #707: keep @mentions picked in the composer, and @all / @everyone in groups.
                val fromDraft = ui.editingScheduledMessage == null
                val (wireText, pickedCsv) = buildOutboundMentionPayload(
                    typed.text,
                    if (fromDraft) pendingMentions else emptyMap()
                )
                val msg = typed.withMentions(
                    wireText = wireText,
                    pickedMentionsCsv = pickedCsv,
                    everyoneFromComposer = fromDraft && ui.ghostMentionEveryone
                )
                if (ui.editingScheduledMessage != null) {
                    viewModel.updateScheduledMessage(msg)
                } else {
                    viewModel.scheduleMessage(msg)
                    if (ui.draftValue.text.isNotBlank() && ui.draftValue.text == typed.text) {
                        ui.draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                        pendingMentions.clear()
                        ui.ghostMentionEveryone = false
                    }
                }
                ui.showScheduleDialog = false
                ui.editingScheduledMessage = null
            }
        )
    }

    if (ui.showQuickSchedule) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        QuickScheduleSheet(
            colors = colors,
            onDismiss = { ui.showQuickSchedule = false },
            onSchedule = { epochMs ->
                val text = ui.draftValue.text.trim()
                if (text.isNotEmpty()) {
                    // #707: send the @mentions picked in the composer, like the Send button does.
                    val (wireText, pickedCsv) = buildOutboundMentionPayload(text, pendingMentions)
                    viewModel.scheduleMessage(
                        com.wa.beastclient.domain.scheduling.ScheduledMessage(
                            chatJid = chatJid,
                            chatTitle = resolvedTitle,
                            text = text,
                            scheduledEpochMs = epochMs
                        ).withMentions(
                            wireText = wireText,
                            pickedMentionsCsv = pickedCsv,
                            everyoneFromComposer = ui.ghostMentionEveryone
                        )
                    )
                    pendingMentions.clear()
                    ui.ghostMentionEveryone = false
                    ui.draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                    viewModel.saveChatDraft(chatJid, "")
                    Toast.makeText(
                        context,
                        appString(
                            R.string.quick_schedule_done,
                            android.text.format.DateUtils.formatDateTime(
                                context,
                                epochMs,
                                android.text.format.DateUtils.FORMAT_SHOW_DATE or
                                    android.text.format.DateUtils.FORMAT_SHOW_TIME or
                                    android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                            )
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                ui.showQuickSchedule = false
            }
        )
    }

    if (ui.showScheduledSheet) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ScheduledMessagesSheet(
            filterChatJid = chatJid,
            filterChatTitle = resolvedTitle,
            colors = colors,
            onDismiss = { ui.showScheduledSheet = false },
            onOpenComposer = { _, _ ->
                ui.editingScheduledMessage = null
                ui.showScheduleDialog = true
            },
            onEditMessage = { msg ->
                ui.editingScheduledMessage = msg
                ui.showScheduleDialog = true
            },
            onPauseMessage = { viewModel.pauseScheduledMessage(it) },
            onResumeMessage = { viewModel.resumeScheduledMessage(it) },
            onDeleteMessage = { viewModel.deleteScheduledMessage(it) },
            onRetryMessage = { viewModel.retryScheduledMessage(it) }
        )
    }
}

/** Picks a contact to share, then asks before sending it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShareContactPopups(
    chatJid: String,
    viewModel: MainViewModel,
    ui: ChatScreenState,
    bridgeStatus: BridgeStatus,
    allowUnsavedColdStartFlag: Boolean,
    scope: CoroutineScope,
    runWithOutboundGuard: (() -> Unit) -> Unit,
    scrollToNewest: suspend () -> Unit,
    contactPermissionLauncher: ManagedActivityResultLauncher<String, Boolean>
) {
    val colors = LocalWaColors.current
    if (ui.showInAppContactPicker) {
        val allContactsList by viewModel.allContacts.collectAsStateWithLifecycle(initialValue = emptyList())
        val allChatsList by viewModel.allChats.collectAsStateWithLifecycle(initialValue = emptyList())
        val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
        InAppContactPickerSheet(
            colors = colors,
            contacts = allContactsList,
            chats = allChatsList,
            ownJid = bridgeStatus.ownJid,
            onRequestPermission = {
                contactPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onDismiss = { ui.showInAppContactPicker = false },
            onContactSelected = { preview ->
                ui.showInAppContactPicker = false
                ui.pendingShareContact = preview
            }
        )
    }

    ui.pendingShareContact?.let { contact ->
        SendContactPreviewDialog(
            contact = contact,
            colors = colors,
            onDismiss = { ui.pendingShareContact = null },
            onSend = { confirmedContact ->
                ui.pendingShareContact = null
                runWithOutboundGuard {
                    ui.scrollToBottomPending = true
                    val phones = if (confirmedContact.allPhones.isNotEmpty()) {
                        val chosen = confirmedContact.allPhones.firstOrNull { it.first == confirmedContact.phoneNumber }
                        val rest = confirmedContact.allPhones.filter { it.first != confirmedContact.phoneNumber }
                        if (chosen != null) listOf(chosen) + rest else confirmedContact.allPhones
                    } else if (confirmedContact.phoneNumber.isNotBlank()) {
                        listOf(confirmedContact.phoneNumber to confirmedContact.phoneTypeLabel)
                    } else {
                        emptyList()
                    }
                    val vcard = ContactSharingHelper.buildVCard(confirmedContact.displayName, phones)
                    viewModel.sendContact(
                        chatJid = chatJid,
                        displayName = confirmedContact.displayName,
                        phoneNumber = confirmedContact.phoneNumber,
                        vcard = vcard,
                        quoted = ui.replyTarget,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag
                    )
                    ui.replyTarget = null
                    ui.draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }
}

/** The replies under a community announcement (#395). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun AnnouncementThreadPopup(
    chatJid: String,
    ui: ChatScreenState,
    people: ChatPeople,
    stealthConfig: GlobalStealthConfig,
    announcementReplies: Map<String, List<ChatMessage>>
) {
    val colors = LocalWaColors.current
    // Replies to a community announcement (#395). Local only: these messages are already synced.
    ui.announcementThreadTarget?.let { root ->
        val replies = announcementReplies[root.id].orEmpty().sortedBy { it.timestamp }
        val threadUse24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
        ModalBottomSheet(
            onDismissRequest = { ui.announcementThreadTarget = null },
            containerColor = if (colors.isDark) WuppChatColors.SheetDark else colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.announcement_replies_count, replies.size, replies.size),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = root.body.ifBlank { appString(R.string.chat_quoted_message) },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(colors.textSecondary.copy(alpha = 0.10f))
                        .padding(10.dp)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(replies.size, key = { replies[it].id }) { i ->
                        val r = replies[i]
                        val who = if (r.isFromMe) {
                            appString(R.string.ui_call_you)
                        } else if (stealthConfig.hidesNamesIn(chatJid)) {
                            appString(R.string.chat_member)
                        } else {
                            resolveSenderDisplayInfo(
                                rawJidOrText = r.senderJid,
                                explicitName = r.senderName,
                                isSelf = false,
                                participantMeta = people.participantMeta,
                                chatsByJid = people.chatsByJid,
                                senderPushByJid = people.senderPushByJid
                            ).primary.ifBlank { r.senderName.ifBlank { appString(R.string.chat_member) } }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Large))
                                .background(if (colors.isDark) WuppChatColors.SheetCardDark else colors.pillInactiveBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = who,
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatMessageClock(r.timestamp, includeSeconds = false, use24Hour = threadUse24h),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Caption
                                )
                            }
                            Text(
                                text = r.body.ifBlank { threadReplyFallbackText(r) },
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Asks before calling back from a call in the chat. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CallBackPopup(
    chatJid: String,
    chat: ChatEntity?,
    ui: ChatScreenState,
    isChannel: Boolean,
    stealthConfig: GlobalStealthConfig,
    initiateCall: (Boolean) -> Unit
) {
    ui.callBackConfirmIsVideo?.let { preferVideo ->
        val hideNames = stealthConfig.hidesNamesIn(chatJid)
        val hideDps = stealthConfig.hidesDpsIn(chatJid)
        val sheetName = remember(chat?.name, chatJid, hideNames) {
            StealthMatrixManager.maskChatTitleIfHidden(
                rawTitle = chat?.name?.ifBlank { chatJid.substringBefore("@") } ?: chatJid.substringBefore("@"),
                isGroup = chat?.isGroup == true,
                isChannel = isChannel,
                hideNames = hideNames
            )
        }
        CallBackConfirmSheet(
            name = sheetName,
            preferVideo = preferVideo,
            avatar = {
                ContactAvatar(
                    jid = chatJid,
                    avatarPath = if (hideDps) null else chat?.avatarPath,
                    isGroup = chat?.isGroup == true,
                    size = 64.dp,
                    initialChar = if (hideDps || hideNames) null else extractAvatarInitialChar(chat?.name.orEmpty()),
                    hideAvatar = hideDps
                )
            },
            onCall = { isVideo ->
                ui.callBackConfirmIsVideo = null
                initiateCall(isVideo)
            },
            onDismiss = { ui.callBackConfirmIsVideo = null }
        )
    }
}

/** Who reacted to a message, and with what. Read on the phone, no server calls. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReactionDetailsPopup(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    people: ChatPeople,
    isChannel: Boolean,
    bridgeStatus: BridgeStatus,
    stealthConfig: GlobalStealthConfig,
    isGroupComposerBlocked: Boolean,
    runWithOutboundGuard: (() -> Unit) -> Unit
) {
    val colors = LocalWaColors.current
    ui.reactionDetailsTarget?.let { target ->
        // Wait for the first read of the reactor list (a quick local query) before showing the
        // sheet, so it opens at its real height instead of growing after it has slid up.
        val loadedReactions by remember(target.id) {
            viewModel.observeReactionsFor(target.id)
        }.collectAsStateWithLifecycle<List<MessageReactionEntity>?>(initialValue = null)
        val storedReactions = loadedReactions ?: return@let
        val effectiveReactions = remember(storedReactions, target.reactionSummary, people.participantMeta, bridgeStatus.ownJid, bridgeStatus.ownLid) {
            if (storedReactions.isNotEmpty()) {
                ParticipantDisplayResolver.deduplicateReactions(
                    reactions = storedReactions,
                    participantMeta = people.participantMeta,
                    lidToPn = WaRealtimeService.persistedLidToPn,
                    ownJid = bridgeStatus.ownJid,
                    ownLid = bridgeStatus.ownLid
                )
            } else {
                target.reactionSummary
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                    .mapIndexed { idx, emoji ->
                        MessageReactionEntity(
                            messageId = target.id,
                            actor = "${MessageReactionEntity.LEGACY_PREFIX}$idx:$emoji",
                            emoji = emoji,
                            updatedAt = 0L
                        )
                    }
            }
        }
        LaunchedEffect(target.id, storedReactions) {
            val actorJids = storedReactions
                .asSequence()
                .map { it.actor.trim() }
                .filter {
                    it.contains("@") &&
                        it != MessageReactionEntity.ME_ACTOR &&
                        !it.startsWith(MessageReactionEntity.LEGACY_PREFIX)
                }
                .distinct()
                .toList()
            if (actorJids.isNotEmpty()) {
                viewModel.resolveParticipantsLocally(actorJids, forceRefreshUnresolved = true)
            }
        }
        val groupedCounts = remember(effectiveReactions) {
            effectiveReactions.groupingBy { it.emoji }.eachCount().entries.toList()
        }
        var selectedEmojiFilter by remember(target.id) { mutableStateOf<String?>(null) }
        var showSheetQuickReact by remember(target.id) { mutableStateOf(false) }
        val visibleReactions = remember(effectiveReactions, selectedEmojiFilter) {
            val f = selectedEmojiFilter
            if (f == null) effectiveReactions else effectiveReactions.filter { it.emoji == f }
        }
        LaunchedEffect(effectiveReactions.size) {
            if (selectedEmojiFilter != null && effectiveReactions.none { it.emoji == selectedEmojiFilter }) {
                selectedEmojiFilter = null
            }
        }
        val sheetBg = if (colors.isDark) WuppChatColors.SheetDark else colors.elevatedBar
        val chipBg = if (colors.isDark) WuppChatColors.ChipDark else colors.pillInactiveBg
        val chipSelectedBg = if (colors.isDark) WuppChatColors.ChipSelectedDark else colors.pillActiveBg

        // The reactor list loads a moment after the sheet opens, so a half-open first stop
        // would leave it cut off. Open straight to full content height, like WhatsApp.
        ModalBottomSheet(
            onDismissRequest = { ui.reactionDetailsTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = sheetBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val totalCount = effectiveReactions.size
                Text(
                    text = if (totalCount == 1) appString(R.string.chat_1_reaction) else appString(R.string.chat_reactions, totalCount),
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quick-react toggle chip (add or switch your own reaction)
                    if (!isChannel && !isGroupComposerBlocked) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .widthIn(min = 58.dp)
                                .clip(CircleShape)
                                .background(if (showSheetQuickReact) chipSelectedBg else chipBg)
                                .clickable { showSheetQuickReact = !showSheetQuickReact }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddReaction,
                                contentDescription = appString(R.string.chat_add_reaction),
                                tint = colors.textPrimary.copy(alpha = 0.88f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (groupedCounts.size > 1) {
                        val isAll = selectedEmojiFilter == null
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (isAll) chipSelectedBg else chipBg)
                                .clickable { selectedEmojiFilter = null }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = appString(R.string.chat_all, totalCount),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }

                    groupedCounts.forEach { (emoji, count) ->
                        val selected = selectedEmojiFilter == emoji || (groupedCounts.size == 1 && selectedEmojiFilter == null)
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (selected) chipSelectedBg else chipBg)
                                .clickable {
                                    selectedEmojiFilter = if (selectedEmojiFilter == emoji) null else emoji
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(text = emoji, fontSize = WuppTextSize.TitleLarge)
                            Text(
                                text = count.toString(),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(visible = showSheetQuickReact) {
                    val quickList = stealthConfig.quickReactionEmojis.ifEmpty {
                        StealthMatrixManager.DEFAULT_QUICK_REACTIONS
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.XLarge))
                            .background(chipBg)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickList.forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = WuppTextSize.HeadlineLarge,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        runWithOutboundGuard {
                                            viewModel.sendReaction(chatJid, target, emoji)
                                        }
                                        showSheetQuickReact = false
                                    }
                                    .padding(6.dp)
                            )
                        }
                    }
                }

                if (visibleReactions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_chat_no_reactions_yet),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        visibleReactions.forEach { item ->
                            val isLegacy = item.actor.startsWith(MessageReactionEntity.LEGACY_PREFIX)
                            val reactorInfo = if (!isLegacy) {
                                ParticipantDisplayResolver.resolve(
                                    rawJidOrText = item.actor,
                                    explicitName = "",
                                    isSelf = item.actor == MessageReactionEntity.ME_ACTOR,
                                    ownJid = bridgeStatus.ownJid,
                                    ownLid = bridgeStatus.ownLid,
                                    participantMeta = people.participantMeta,
                                    chatsByJid = people.chatsByJid,
                                    contactsByJid = people.contactsByJid,
                                    senderPushByJid = people.senderPushByJid,
                                    lidToPn = WaRealtimeService.persistedLidToPn,
                                    prefixPushWithTilde = false
                                )
                            } else null
                            val isMe = item.actor == MessageReactionEntity.ME_ACTOR || reactorInfo?.isSelf == true
                            val altJid = reactorInfo?.altJid.orEmpty()
                            val reactorAvatar = when {
                                isMe -> bridgeStatus.ownJid.takeIf { it.isNotBlank() }?.let { people.chatsByJid[it]?.avatarPath }
                                isLegacy -> null
                                else -> reactorInfo?.avatarPath?.takeIf { it.isNotBlank() }
                                    ?: if (chat?.isGroup != true) chat?.avatarPath?.takeIf { it.isNotBlank() } else null
                            }
                            val reactorName = when {
                                isMe -> com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
                                isLegacy -> if (chat?.isGroup != true) {
                                    chat?.name?.takeIf { it.isNotBlank() } ?: com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_attach_contact)
                                } else {
                                    "Participant"
                                }
                                else -> reactorInfo?.primary?.ifBlank { com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member) } ?: com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WuppRadius.Large))
                                    .then(
                                        when {
                                            isMe && !isChannel && !isGroupComposerBlocked -> Modifier.clickable {
                                                runWithOutboundGuard {
                                                    viewModel.sendReaction(chatJid, target, "")
                                                }
                                                if (effectiveReactions.size <= 1) {
                                                    ui.reactionDetailsTarget = null
                                                }
                                            }
                                            !isMe && !isLegacy && chat?.isGroup == true && !isChannel -> Modifier.clickable {
                                                ui.reactionDetailsTarget = null
                                                ui.participantPopupTarget = ParticipantPopupTarget(
                                                    jid = reactorInfo?.canonicalJid?.ifBlank { item.actor } ?: item.actor,
                                                    name = reactorName,
                                                    avatarPath = reactorAvatar,
                                                    phoneDisplay = reactorInfo?.secondaryPhone.orEmpty(),
                                                    altJid = altJid,
                                                    isAdmin = false
                                                )
                                            }
                                            else -> Modifier
                                        }
                                    )
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    jid = if (isMe) bridgeStatus.ownJid else if (isLegacy) "" else item.actor,
                                    avatarPath = reactorAvatar,
                                    isGroup = false,
                                    size = 44.dp,
                                    initialChar = extractAvatarInitialChar(reactorName)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = reactorName,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Title,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isMe && !isChannel && !isGroupComposerBlocked) {
                                        Text(
                                            text = stringResource(R.string.ui_chat_tap_to_remove),
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.BodySmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = item.emoji,
                                    fontSize = WuppTextSize.HeadlineLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Edit history, message info and editing a sent message. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MessageDetailsPopups(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    people: ChatPeople,
    bridgeStatus: BridgeStatus,
    stealthConfig: GlobalStealthConfig,
    effectiveWallpaper: ChatWallpaperOverride,
    chatTextDirection: ChatTextDirection
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    // Unlimited Edit History Bottom Sheet
    ui.editHistoryTarget?.let { target ->
        val edits by viewModel.observeEdits(target.id).collectAsStateWithLifecycle(initialValue = emptyList())
        ModalBottomSheet(
            onDismissRequest = { ui.editHistoryTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ui_chat_unlimited_edit_history),
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge
                )
                Card(colors = CardDefaults.cardColors(containerColor = colors.pillActiveBg)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(appString(R.string.chat_current_version, formatMessageClock(target.editedAt, includeSeconds = showSeconds, use24Hour = use24Hour)), fontSize = WuppTextSize.Label, fontWeight = FontWeight.Bold, color = colors.pillActiveText)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(target.body, color = colors.textPrimary, fontSize = WuppTextSize.Body)
                    }
                }
                if (edits.isEmpty()) {
                    Text(stringResource(R.string.ui_chat_no_prior_revisions_recorded_yet), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                } else {
                    edits.forEachIndexed { idx, rev ->
                        Card(colors = CardDefaults.cardColors(containerColor = colors.pillInactiveBg)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = appString(R.string.message_history_revision, edits.size - idx, formatMessageClock(rev.editedAt, includeSeconds = showSeconds, use24Hour = use24Hour)),
                                    fontSize = WuppTextSize.Caption,
                                    fontFamily = mono,
                                    color = colors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(rev.oldText, color = colors.textPrimary, fontSize = WuppTextSize.Body)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Message info page (DMs & groups)
    ui.groupReceiptsTarget?.let { target ->
        val rawReceipts by viewModel.observeGroupReceipts(target.id).collectAsStateWithLifecycle(initialValue = null)
        val receipts = rawReceipts.orEmpty()
        val receiptsLoaded = rawReceipts != null
        LaunchedEffect(target.id, receipts) {
            val jidsToResolve = buildSet {
                if (target.senderJid.contains("@")) add(target.senderJid)
                receipts.forEach { r ->
                    if (r.participantJid.contains("@")) add(r.participantJid)
                }
            }
            if (jidsToResolve.isNotEmpty()) {
                viewModel.resolveParticipantsLocally(jidsToResolve, forceRefreshUnresolved = true)
            }
        }
        val infoIsGroup = chat?.isGroup == true || chatJid.endsWith("@g.us")
        MessageInfoPage(
            msg = target,
            isGroup = infoIsGroup,
            groupReceipts = receipts,
            mono = mono,
            showSeconds = showSeconds,
            use24Hour = use24Hour,
            onDismiss = { ui.groupReceiptsTarget = null },
            isDestinationReady = !infoIsGroup || receiptsLoaded,
            wallpaper = { mod ->
                DoodleBackground(
                    wallpaperUriOverride = effectiveWallpaper.uri,
                    wallpaperDimOverride = effectiveWallpaper.dim,
                    showDoodleOverride = effectiveWallpaper.showDoodle,
                    wallpaperScaleOverride = effectiveWallpaper.scale,
                    wallpaperOffsetXOverride = effectiveWallpaper.offsetXFraction,
                    wallpaperOffsetYOverride = effectiveWallpaper.offsetYFraction,
                    backdropState = null,
                    modifier = mod
                ) {}
            },
            bubble = {
                // The real bubble, read-only: taps do nothing and playing a voice note here
                // never sends a played receipt.
                MessageBubbleRow(
                    msg = target,
                    isGroup = infoIsGroup,
                    showTail = stealthConfig.bubbleTails,
                    showSenderHeader = false,
                    tailOnTop = stealthConfig.bubbleTailOnTop,
                    ghostPlayedActive = true,
                    onClickEditBadge = {},
                    onManualSendPlayedReceipt = {},
                    onOpenMedia = {},
                    onLongPress = {},
                    hideContactNames = stealthConfig.hidesNamesIn(chatJid),
                    hideProfilePictures = stealthConfig.hidesDpsIn(chatJid),
                    ownAvatarJid = people.ownAvatarJid,
                    ownAvatarPath = people.ownAvatarPath
                )
            },
            participantMeta = people.participantMeta,
            chatsByJid = people.chatsByJid,
            contactsByJid = people.contactsByJid,
            senderPushByJid = people.senderPushByJid,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }

    // Edit Message Text Dialog
    ui.editMessageDialogTarget?.let { target ->
        var newBody by remember(target.id) { mutableStateOf(target.body) }
        AlertDialog(
            onDismissRequest = { ui.editMessageDialogTarget = null },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_chat_edit_message), color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newBody,
                    onValueChange = { newBody = it },
                    // Lines up like the message box: the chat's direction, or from the text itself
                    // (Arabic, Hebrew... right to left) on Auto (#624).
                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                        textDirection = editTextDirection(chatTextDirection)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editMessage(chatJid, target.id, newBody)
                        ui.editMessageDialogTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(stringResource(R.string.ui_chat_save_edit), color = colors.accentGreen.contrastingContentColor())
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.editMessageDialogTarget = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

/** The chat photo in full, a new poll and sharing a location. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChatAttachPopups(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    isKnownChatOrContact: Boolean,
    scope: CoroutineScope,
    runWithOutboundGuard: (() -> Unit) -> Unit,
    scrollToNewest: suspend () -> Unit
) {
    val colors = LocalWaColors.current
    if (ui.showProfilePhotoLightbox) {
        val avatarTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ProfilePhotoLightbox(
            jid = chatJid,
            title = avatarTitle,
            avatarPath = chat?.avatarPath,
            onDismiss = { ui.showProfilePhotoLightbox = false },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(chatJid) },
            onSaveAvatar = {
                viewModel.exportMediaToGallery(chat?.avatarPath, "${avatarTitle}_avatar.jpg", "image/jpeg")
            }
        )
    }

    if (ui.showCreatePollDialog) {
        com.wa.beastclient.ui.components.CreatePollSheet(
            onSend = { question, options, multiple ->
                ui.showCreatePollDialog = false
                viewModel.sendPoll(chatJid, question, options, multiple)
            },
            onDismiss = { ui.showCreatePollDialog = false }
        )
    }

    if (ui.showShareLocationSheet) {
        ShareLocationSheet(
            colors = colors,
            onDismiss = { ui.showShareLocationSheet = false },
            onSendLocation = { lat, lng, name, address ->
                ui.showShareLocationSheet = false
                runWithOutboundGuard {
                    val allowUnsaved = !isKnownChatOrContact && ui.coldStartConfirmed
                    ui.scrollToBottomPending = true
                    viewModel.sendLocationMessage(
                        chatJid = chatJid,
                        latitude = lat,
                        longitude = lng,
                        name = name,
                        address = address,
                        quoted = ui.replyTarget,
                        allowUnsavedColdStart = allowUnsaved
                    )
                    ui.replyTarget = null
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }
}

/** What you can do with a call in the chat, and its details. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun CallMessagePopups(
    ui: ChatScreenState,
    initiateCall: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    ui.callMessageActionTarget?.let { callMsg ->
        val defaultVideo = resolveCallMessageIsVideo(callMsg.body)
        ModalBottomSheet(
            onDismissRequest = { ui.callMessageActionTarget = null },
            containerColor = if (colors.isDark) WuppChatColors.CallSheetDark else colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = callMsg.body.substringBefore("|").ifBlank { appString(R.string.call_call) },
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                ActionSheetRow(
                    title = if (defaultVideo) appString(R.string.chat_video_call_back) else appString(R.string.chat_voice_call_back),
                    icon = if (defaultVideo) Icons.Rounded.Videocam else Icons.Rounded.Call
                ) {
                    ui.callMessageActionTarget = null
                    initiateCall(defaultVideo)
                }
                ActionSheetRow(
                    title = if (defaultVideo) appString(R.string.chat_voice_call_instead) else appString(R.string.chat_video_call_instead),
                    icon = if (defaultVideo) Icons.Rounded.Call else Icons.Rounded.Videocam
                ) {
                    ui.callMessageActionTarget = null
                    initiateCall(!defaultVideo)
                }
                ActionSheetRow(
                    title = appString(R.string.chat_view_call_info),
                    icon = Icons.Rounded.Info
                ) {
                    ui.callMessageActionTarget = null
                    ui.callInfoDialogTarget = callMsg
                }
                ActionSheetRow(
                    title = appString(R.string.chat_delete_from_chat),
                    icon = Icons.Rounded.Delete
                ) {
                    ui.callMessageActionTarget = null
                    ui.deleteConfirmTarget = callMsg
                }
            }
        }
    }

    ui.callInfoDialogTarget?.let { callMsg ->
        val parts = callMsg.body.split("|", limit = 2)
        val title = parts.getOrNull(0)?.ifBlank { appString(R.string.chat_voice_call) } ?: appString(R.string.chat_voice_call)
        val subtitle = parts.getOrNull(1)?.ifBlank {
            when {
                callMsg.durationSec in 1..59 -> appString(R.string.chat_sec, callMsg.durationSec)
                callMsg.durationSec >= 60 -> appString(R.string.chat_min, (callMsg.durationSec + 30) / 60)
                else -> "No answer"
            }
        } ?: "No answer"
        val formattedTime = remember(callMsg.timestamp) {
            SimpleDateFormat("MMM d, yyyy · h:mm:ss a", Locale.getDefault()).format(Date(callMsg.timestamp))
        }
        AlertDialog(
            onDismissRequest = { ui.callInfoDialogTarget = null },
            containerColor = colors.elevatedBar,
            title = { Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (callMsg.isFromMe) appString(R.string.chat_direction_outgoing) else appString(R.string.chat_direction_incoming),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Body
                    )
                    Text(
                        text = appString(R.string.chat_status, subtitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                    Text(
                        text = appString(R.string.chat_time, formattedTime),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val isVideo = resolveCallMessageIsVideo(callMsg.body)
                        ui.callInfoDialogTarget = null
                        initiateCall(isVideo)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brightGreen,
                        contentColor = colors.brightGreen.contrastingContentColor()
                    )
                ) {
                    Text(stringResource(R.string.ui_chat_call_back))
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.callInfoDialogTarget = null }) {
                    Text(stringResource(R.string.common_close))
                }
            }
        )
    }
}

/** The sheet for a person in a group, and their photo in full. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun GroupPersonPopups(
    viewModel: MainViewModel,
    onOpenContactInfo: (String) -> Unit,
    onNavigateToChat: (String) -> Unit,
    ui: ChatScreenState,
    initiateCallFor: (ParticipantPopupTarget?, Boolean) -> Unit,
    resolvePhoneDigitsForJid: suspend (String) -> String
) {
    val context = LocalContext.current
    ui.participantPopupTarget?.let { popup ->
        var resolvedDigits by remember(popup.jid, popup.altJid, popup.phoneDisplay) {
            mutableStateOf(
                extractDialablePhoneDigits(popup.jid, popup.altJid, popup.phoneDisplay)
            )
        }
        LaunchedEffect(popup.jid) {
            if (resolvedDigits.isEmpty()) {
                resolvedDigits = resolvePhoneDigitsForJid(popup.jid)
            }
        }
        val formattedPhone = remember(resolvedDigits, popup.phoneDisplay) {
            when {
                resolvedDigits.isNotEmpty() -> "+$resolvedDigits"
                popup.phoneDisplay.isNotBlank() -> popup.phoneDisplay
                else -> popup.jid.substringBefore("@")
            }
        }
        val resolveDirectChatJid: () -> String = {
            when {
                popup.altJid.endsWith("@s.whatsapp.net", ignoreCase = true) -> popup.altJid
                resolvedDigits.isNotEmpty() -> "$resolvedDigits@s.whatsapp.net"
                else -> popup.jid
            }
        }
        GroupParticipantActionSheet(
            target = popup,
            formattedPhone = formattedPhone,
            onDismiss = { ui.participantPopupTarget = null },
            onCall = {
                ui.participantPopupTarget = null
                initiateCallFor(popup, false)
            },
            onVideoCall = {
                ui.participantPopupTarget = null
                initiateCallFor(popup, true)
            },
            onMessage = {
                val dmJid = resolveDirectChatJid()
                ui.participantPopupTarget = null
                onNavigateToChat(dmJid)
            },
            onSaveContact = {
                ui.participantPopupTarget = null
                val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                    type = ContactsContract.RawContacts.CONTENT_TYPE
                    putExtra(ContactsContract.Intents.Insert.NAME, popup.name)
                    if (resolvedDigits.isNotEmpty()) {
                        putExtra(ContactsContract.Intents.Insert.PHONE, "+$resolvedDigits")
                    }
                }
                runCatching { context.startActivity(insertIntent) }.onFailure {
                    Toast.makeText(context, appString(R.string.chat_no_contacts_app_available), Toast.LENGTH_SHORT).show()
                }
            },
            onViewProfilePhoto = {
                ui.participantPopupTarget = null
                ui.participantAvatarTarget = Triple(popup.jid, popup.name, popup.avatarPath)
            },
            onOpenContactInfo = {
                val infoJid = resolveDirectChatJid()
                ui.participantPopupTarget = null
                onOpenContactInfo(infoJid)
            }
        )
    }

    ui.participantAvatarTarget?.let { (pJid, pName, pPath) ->
        ProfilePhotoLightbox(
            jid = pJid,
            title = pName.ifBlank { pJid.substringBefore("@") },
            avatarPath = pPath,
            onDismiss = { ui.participantAvatarTarget = null },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(pJid) },
            onSaveAvatar = {
                viewModel.exportMediaToGallery(pPath, "${pName.ifBlank { pJid.substringBefore("@") }}_avatar.jpg", "image/jpeg")
            }
        )
    }
}

/** View-once, the album page, full-screen photos and videos, and PDFs. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ChatMediaPopups(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    people: ChatPeople,
    isChannel: Boolean,
    isGroupComposerBlocked: Boolean,
    loadedMessagesById: Map<String, ChatMessage>,
    downloadingMediaIds: Set<String>,
    runWithOutboundGuard: (() -> Unit) -> Unit,
    startReplyTo: (ChatMessage) -> Unit,
    stealthConfig: GlobalStealthConfig,
    reactionTextFor: (ChatMessage) -> String
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val react: (ChatMessage, String) -> Unit = { item, emoji ->
        runWithOutboundGuard { viewModel.sendReaction(chatJid, item, emoji) }
    }
    ui.pendingViewOnceSheetTarget?.let { target ->
        val isStub = com.wa.beastclient.core.service.WaRealtimeService.isViewOnceStubWithoutKeys(target)
        val kindLabel = when (target.msgType.uppercase()) {
            "VIDEO" -> appString(R.string.chat_view_once_video)
            "PTT", "AUDIO" -> appString(R.string.chat_view_once_voice_message)
            else -> appString(R.string.chat_view_once_photo)
        }
        AlertDialog(
            onDismissRequest = { ui.pendingViewOnceSheetTarget = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = kindLabel,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = if (isStub) {
                        appString(R.string.chat_whatsapp_did_not_include_decryption_keys)
                    } else {
                        appString(R.string.view_once_download_without_seen)
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.downloadViewOnce(target)
                        ui.pendingViewOnceSheetTarget = null
                    }
                ) {
                    Text(
                        text = appString(R.string.view_once_download_only),
                        color = colors.brightGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.pendingViewOnceSheetTarget = null }) {
                    Text(text = stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    ui.albumPageIds?.let { ids ->
        val items = ids.mapNotNull { id -> loadedMessagesById[id] }
        if (items.isEmpty()) {
            ui.albumPageIds = null
        } else {
            val first = items.first()
            MediaAlbumPage(
                items = items,
                title = if (first.isFromMe) appString(R.string.ui_call_you) else resolveSenderDisplayInfo(
                    rawJidOrText = first.senderJid,
                    explicitName = first.senderName,
                    isSelf = false,
                    participantMeta = people.participantMeta,
                    chatsByJid = people.chatsByJid,
                    senderPushByJid = people.senderPushByJid
                ).primary.ifBlank { chat?.name.orEmpty() },
                isItemDownloading = { id -> downloadingMediaIds.contains(id) },
                onOpenItem = { item -> ui.mediaLightboxTarget = item },
                onDownloadItem = { item -> viewModel.requestMediaDownload(item, userInitiated = true) },
                onDismiss = { ui.albumPageIds = null },
                startAtId = ui.albumPageStartId,
                reactionTextFor = reactionTextFor,
                onOpenReactions = { item -> ui.reactionDetailsTarget = item },
                quickReactions = stealthConfig.quickReactionEmojis.ifEmpty {
                    StealthMatrixManager.DEFAULT_QUICK_REACTIONS
                },
                myReactionTo = { id -> viewModel.observeMyReaction(id) },
                onReact = if (isChannel) null else react,
                onReactWithAny = { item -> ui.mediaReactionPickerTarget = item }
            )
        }
    }

    // Full-screen Media / View Once Lightbox
    ui.mediaLightboxTarget?.let { target ->
        val liveTarget = loadedMessagesById[target.id] ?: target
        val galleryItems by remember(chatJid, liveTarget.isViewOnce) {
            if (liveTarget.isViewOnce) kotlinx.coroutines.flow.flowOf(emptyList())
            else viewModel.observeChatGalleryMedia(chatJid)
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val resolveSenderLabel: (ChatMessage) -> String = { item ->
            if (item.isFromMe) {
                "You"
            } else if (chat?.isGroup == true) {
                resolveSenderDisplayInfo(
                    rawJidOrText = item.senderJid,
                    explicitName = item.senderName,
                    isSelf = false,
                    participantMeta = people.participantMeta,
                    chatsByJid = people.chatsByJid,
                    contactsByJid = people.contactsByJid,
                    lidToPn = people.lidToPnMap,
                    senderPushByJid = people.senderPushByJid
                ).primary.takeIf {
                    it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, chatJid)
                } ?: chat?.name?.takeIf { it.isNotBlank() }.orEmpty().ifBlank { com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member) }
            } else {
                ParticipantDisplayResolver.resolveDisplayName(
                    jid = item.senderJid.ifBlank { chatJid },
                    explicitName = item.senderName.ifBlank { chat?.name.orEmpty() },
                    chatsByJid = people.chatsByJid,
                    contactsByJid = people.contactsByJid,
                    lidToPn = people.lidToPnMap,
                    isGroup = false
                )
            }
        }
        FullScreenMediaViewer(
            msg = liveTarget,
            senderDisplayName = resolveSenderLabel(liveTarget),
            originKeyFor = { it.id },
            onDismiss = { ui.mediaLightboxTarget = null },
            onSaveToGallery = { item ->
                val (ext, fallbackMime) = when {
                    item.mimeType.contains("mp4", ignoreCase = true) || item.msgType == "VIDEO" ->
                        "mp4" to "video/mp4"
                    item.msgType == "PTT" || item.msgType == "AUDIO" || item.mimeType.startsWith("audio/", ignoreCase = true) ->
                        (if (item.mimeType.contains("m4a", ignoreCase = true) || item.mimeType.contains("mp4", ignoreCase = true)) "m4a" else "ogg") to "audio/ogg"
                    else -> "png" to "image/png"
                }
                val mime = item.mimeType.ifBlank { fallbackMime }
                viewModel.exportMediaToGallery(
                    item.localMediaPath,
                    "WA_Vault_${item.id}.$ext",
                    mime
                )
            },
            onReply = if (isChannel || isGroupComposerBlocked) null else {
                { item -> startReplyTo(item) }
            },
            onQuickReaction = if (isChannel) null else react,
            onReactWithAny = if (isChannel) null else {
                { item -> ui.mediaReactionPickerTarget = item }
            },
            reactionTextFor = reactionTextFor,
            onOpenReactions = { item -> ui.reactionDetailsTarget = item },
            onMarkViewOnceSeen = { item ->
                viewModel.markViewOnceOpened(item)
                ui.mediaLightboxTarget = item.displayCopy(viewOnceState = "STRIPPED", deliveryStatus = "PLAYED")
                Toast.makeText(context, appString(R.string.view_once_marked_seen_toast), Toast.LENGTH_SHORT).show()
            },
            gallery = galleryItems,
            senderDisplayNameFor = resolveSenderLabel
        )
    }

    // Any emoji for one photo, from the album page or from full screen.
    ui.mediaReactionPickerTarget?.let { target ->
        ReactionQuickAddDialog(
            onPick = { emoji ->
                react(target, emoji)
                ui.mediaReactionPickerTarget = null
            },
            onDismiss = { ui.mediaReactionPickerTarget = null },
            onAddToList = { emoji -> viewModel.addSavedReactionEmoji(emoji) }
        )
    }

    ui.pdfViewerTarget?.let { (file, title) ->
        InAppPdfViewerDialog(
            file = file,
            title = title,
            colors = colors,
            onDismiss = { ui.pdfViewerTarget = null }
        )
    }
}

/** The camera, and the preview of photos and videos before they go out. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun OutgoingMediaPopups(
    chatJid: String,
    viewModel: MainViewModel,
    chat: ChatEntity?,
    ui: ChatScreenState,
    allowUnsavedColdStartFlag: Boolean,
    scope: CoroutineScope,
    runWithOutboundGuard: (() -> Unit) -> Unit,
    scrollToNewest: suspend () -> Unit,
    chatCamera: WuppCameraLauncher
) {
    com.wa.beastclient.ui.camera.WuppCameraHost(chatCamera)

    // Part A4.3: a video that needs converting starts while the preview is open.
    LaunchedEffect(ui.pendingOutboundPreviews) {
        if (ui.pendingOutboundPreviews.isNotEmpty()) viewModel.startEarlyMediaPrep(ui.pendingOutboundPreviews)
    }

    if (ui.pendingOutboundPreviews.isNotEmpty()) {
        val recipientLabel = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        OutboundMediaPreviewDialog(
            stagedItems = ui.pendingOutboundPreviews,
            recipientLabel = recipientLabel,
            initialCaption = ui.draftValue.text.trim(),
            initialQualityMode = ui.qualityMode,
            onDismiss = {
                ui.pendingOutboundPreviews = emptyList()
                ui.addingToPreview = false
                viewModel.dropEarlyMediaPrep()
            },
            onAddMore = {
                ui.addingToPreview = true
                chatCamera.open(startWithVideo = false)
            },
            onSendBatch = { items, chosenQuality, isViewOnce ->
                ui.pendingOutboundPreviews = emptyList()
                ui.addingToPreview = false
                ui.qualityMode = chosenQuality
                runWithOutboundGuard {
                    ui.scrollToBottomPending = true
                    viewModel.sendStagedMediaBatch(
                        chatJid = chatJid,
                        items = items,
                        qualityMode = chosenQuality,
                        isViewOnce = isViewOnce,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag,
                        quoted = ui.replyTarget
                    )
                    ui.replyTarget = null
                    ui.draftValue = TextFieldValue("")
                    viewModel.saveChatDraft(chatJid, "")
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }
}

/** Questions before something goes out: ghost mode, stickers, unsaved numbers and calls. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SendGuardPopups(
    chatJid: String,
    viewModel: MainViewModel,
    ui: ChatScreenState,
    bridgeStatus: BridgeStatus,
    stealthConfig: GlobalStealthConfig,
    allowUnsavedColdStartFlag: Boolean,
    runWithOutboundGuard: (() -> Unit) -> Unit,
    launchOutgoingCallFlow: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    ui.pendingGhostGuardAction?.let { pendingAction ->
        AlertDialog(
            onDismissRequest = { ui.pendingGhostGuardAction = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_send_in_ghost_mode), fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.ui_chat_ghost_mode_is_active_wupp),
                        fontSize = WuppTextSize.Body
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    // #390: stop asking for every message; it can be turned back on in Privacy settings.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .clickable { ui.ghostGuardDontAskAgain = !ui.ghostGuardDontAskAgain }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = ui.ghostGuardDontAskAgain,
                            onCheckedChange = { ui.ghostGuardDontAskAgain = it }
                        )
                        Text(
                            stringResource(R.string.ghost_guard_dont_show_again),
                            fontSize = WuppTextSize.Body,
                            color = colors.textPrimary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val act = ui.pendingGhostGuardAction
                        ui.pendingGhostGuardAction = null
                        if (ui.ghostGuardDontAskAgain) {
                            ui.ghostGuardDontAskAgain = false
                            viewModel.updateGlobalStealth { c -> c.copy(ghostOutboundGuardPrompt = false) }
                            Toast.makeText(context, appString(R.string.ghost_guard_turned_off_hint), Toast.LENGTH_LONG).show()
                        }
                        act?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_send_anyway), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { ui.pendingGhostGuardAction = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    ui.pendingStickerConfirm?.let { pending ->
        // #267: preview the sticker before it goes out.
        AlertDialog(
            onDismissRequest = { ui.pendingStickerConfirm = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            title = { Text(stringResource(R.string.sticker_confirm_title), fontWeight = FontWeight.SemiBold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AnimatedStickerImage(
                        file = pending.file,
                        contentDescription = appString(R.string.ui_chat_sticker),
                        maxDecodeDimPx = 320,
                        modifier = Modifier.size(150.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ui.pendingStickerConfirm = null
                        runWithOutboundGuard {
                            viewModel.sendSticker(
                                chatJid,
                                pending.file,
                                allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                quoted = ui.replyTarget,
                                soundPath = pending.soundPath,
                                soundMimeType = pending.soundMimeType,
                                soundDurationSec = pending.soundDurationSec,
                                source = pending.source
                            )
                            ui.replyTarget = null
                        }
                    }
                ) {
                    Text(stringResource(R.string.common_send), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.pendingStickerConfirm = null }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    ui.pendingColdStartAction?.let {
        AlertDialog(
            onDismissRequest = { ui.pendingColdStartAction = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_unsaved_number_warning), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    stringResource(R.string.ui_chat_this_number_isn_t_saved),
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val act = ui.pendingColdStartAction
                        ui.pendingColdStartAction = null
                        ui.coldStartConfirmed = true
                        act?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_send_anyway_2), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { ui.pendingColdStartAction = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    ui.pendingColdCallVideo?.let { targetIsVideo ->
        AlertDialog(
            onDismissRequest = { ui.pendingColdCallVideo = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_cold_call_safety_warning), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    stringResource(R.string.ui_chat_this_number_isn_t_saved_2),
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ui.pendingColdCallVideo = null
                        launchOutgoingCallFlow(targetIsVideo)
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_place_call_anyway), color = colors.antiDeleteRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { ui.pendingColdCallVideo = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    if (ui.showCallingSetupDialog) {
        CallingSetupDialog(
            ownJid = bridgeStatus.ownJid,
            stealth = stealthConfig,
            onDismiss = { ui.showCallingSetupDialog = false },
            onCallViaOfficialApp = {
                ui.showCallingSetupDialog = false
                CallStateManager.openOfficialWhatsApp(context, ui.pendingSetupOfficialFallbackDigits)
            }
        )
    }
}

/** Deleting, pinning and forwarding. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MessageActionPopups(
    chatJid: String,
    viewModel: MainViewModel,
    ui: ChatScreenState,
    people: ChatPeople,
    allChats: List<ChatEntity>
) {
    val colors = LocalWaColors.current
    ui.deleteConfirmTarget?.let { target ->
        val mode = resolveMessageDeleteDialogMode(target)
        val dialogTitle = when (mode) {
            MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED -> stringResource(R.string.chat_delete_captured_title)
            MessageDeleteDialogMode.DELETE_FOR_ME_INCOMING,
            MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS -> stringResource(R.string.chat_delete_dialog_title)
        }
        val dialogBody = when (mode) {
            MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED -> stringResource(R.string.chat_delete_captured_body)
            MessageDeleteDialogMode.DELETE_FOR_ME_INCOMING -> stringResource(R.string.chat_delete_incoming_body)
            MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS -> stringResource(R.string.chat_delete_outgoing_body)
        }
        AlertDialog(
            onDismissRequest = { ui.deleteConfirmTarget = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(dialogTitle, fontWeight = FontWeight.SemiBold) },
            text = { Text(dialogBody, fontSize = WuppTextSize.Body) },
            confirmButton = {
                if (mode == MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = {
                                viewModel.revokeMessageForEveryone(chatJid, target.id)
                                ui.deleteConfirmTarget = null
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.chat_delete_for_everyone),
                                color = colors.antiDeleteRed,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.deleteMessageFromDevice(target.id)
                                ui.deleteConfirmTarget = null
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.chat_delete_for_me),
                                color = colors.accentGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = { ui.deleteConfirmTarget = null }) {
                            Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                        }
                    }
                } else {
                    TextButton(
                        onClick = {
                            viewModel.deleteMessageFromDevice(target.id)
                            ui.deleteConfirmTarget = null
                        }
                    ) {
                        Text(
                            text = if (mode == MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED) {
                                stringResource(R.string.chat_delete_from_device)
                            } else {
                                stringResource(R.string.chat_delete_for_me)
                            },
                            color = colors.antiDeleteRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = if (mode == MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS) {
                null
            } else {
                {
                    TextButton(onClick = { ui.deleteConfirmTarget = null }) {
                        Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                    }
                }
            }
        )
    }

    ui.pinDurationDialogTarget?.let { target ->
        PinDurationDialog(
            onDismiss = { ui.pinDurationDialogTarget = null },
            onConfirm = { durationSec ->
                viewModel.pinMessage(chatJid, target, durationSec)
                ui.pinDurationDialogTarget = null
            },
            colors = colors
        )
    }

    ui.forwardTarget?.let { target ->
        val lockedGroups by com.wa.beastclient.core.service.WaRealtimeService.announceLockedGroups.collectAsStateWithLifecycle()
        ForwardMessageDialog(
            allChats = allChats,
            announceLockedGroups = lockedGroups,
            currentChatJid = chatJid,
            colors = colors,
            contactsByJid = people.contactsByJid,
            lidToPn = people.lidToPnMap,
            maxRecipients = WaRealtimeService.forwardRecipientLimit(listOf(target)),
            onDismiss = { ui.forwardTarget = null },
            onConfirmForward = { targetJids ->
                viewModel.forwardMessage(target, targetJids)
                ui.forwardTarget = null
            }
        )
    }

    // Bulk-forward dialog (from multi-select)
    if (ui.forwardTargets.isNotEmpty()) {
        val lockedGroups by com.wa.beastclient.core.service.WaRealtimeService.announceLockedGroups.collectAsStateWithLifecycle()
        ForwardMessageDialog(
            allChats = allChats,
            announceLockedGroups = lockedGroups,
            currentChatJid = chatJid,
            colors = colors,
            contactsByJid = people.contactsByJid,
            lidToPn = people.lidToPnMap,
            maxRecipients = WaRealtimeService.forwardRecipientLimit(ui.forwardTargets),
            onDismiss = { ui.forwardTargets = emptyList() },
            onConfirmForward = { targetJids ->
                viewModel.forwardMessages(ui.forwardTargets, targetJids)
                ui.forwardTargets = emptyList()
            }
        )
    }

    // Bulk-delete dialog (from multi-select)
    if (ui.deleteConfirmTargets.isNotEmpty()) {
        val hasOutgoing = ui.deleteConfirmTargets.any { it.isFromMe && !it.isDeletedBySender }
        AlertDialog(
            onDismissRequest = { ui.deleteConfirmTargets = emptyList() },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(if (ui.deleteConfirmTargets.size == 1) appString(R.string.chat_delete_one_message_title) else appString(R.string.chat_delete_messages_title, ui.deleteConfirmTargets.size), fontWeight = FontWeight.SemiBold) },
            text = { Text(stringResource(R.string.ui_chat_choose_how_to_delete_the), fontSize = WuppTextSize.Body) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
                    if (hasOutgoing) {
                        TextButton(onClick = {
                            val outgoing = ui.deleteConfirmTargets.filter { it.isFromMe && !it.isDeletedBySender }
                            viewModel.revokeMessagesForEveryone(chatJid, outgoing.map { it.id })
                            val others = ui.deleteConfirmTargets.filter { !it.isFromMe || it.isDeletedBySender }
                            if (others.isNotEmpty()) viewModel.deleteMessagesFromDevice(others.map { it.id })
                            ui.deleteConfirmTargets = emptyList()
                        }) {
                            Text(text = stringResource(R.string.chat_delete_for_everyone), color = colors.antiDeleteRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    TextButton(onClick = {
                        viewModel.deleteMessagesFromDevice(ui.deleteConfirmTargets.map { it.id })
                        ui.deleteConfirmTargets = emptyList()
                    }) {
                        Text(text = stringResource(R.string.chat_delete_for_me), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { ui.deleteConfirmTargets = emptyList() }) {
                        Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                    }
                }
            },
            dismissButton = null
        )
    }
}
