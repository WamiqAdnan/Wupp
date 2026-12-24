package com.wa.beastclient.ui.screens

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.PaddingValues
import com.wa.beastclient.ui.components.WuppGlassMenu
import com.wa.beastclient.ui.components.GlassButtonSize
import com.wa.beastclient.ui.components.HeaderFadeBelow
import com.wa.beastclient.ui.components.SoftGlassHeaderEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Edit
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import com.wa.beastclient.ui.components.WuppSwitch
import com.wa.beastclient.ui.components.ExpressiveIconBadge
import com.wa.beastclient.ui.components.WuppGlassCircleButton
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.components.rememberWuppBackdropState
import com.wa.beastclient.ui.components.wuppBackdropSource
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PhotoSizeSelectActual
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.GroupMembersUi
import com.wa.beastclient.ui.ResolvedParticipantUi
import com.wa.beastclient.ui.components.ChatMediaVisibilitySelector
import com.wa.beastclient.ui.components.FullScreenMediaViewer
import com.wa.beastclient.ui.components.trackMediaOrigin
import com.wa.beastclient.ui.components.InAppPdfViewerDialog
import com.wa.beastclient.ui.components.MessageHistorySheet
import com.wa.beastclient.ui.components.PerChatQuickControlsSheet
import com.wa.beastclient.ui.components.ProfilePhotoLightbox
import com.wa.beastclient.ui.components.WallpaperPickerDialog
import com.wa.beastclient.ui.components.formatBytesCompact
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.components.isDocumentMessage
import com.wa.beastclient.ui.components.openDocumentNatively
import com.wa.beastclient.ui.components.resolveDocumentTitleLine
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

internal data class ChatWallLinkItem(
    val messageId: String,
    val rawUrl: String,
    val openUrl: String,
    val host: String,
    val snippet: String,
    val timestampMs: Long
)

private val CHAT_WALL_URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)[^\s<>\]"']+""")

/** Extracts deduplicated clickable web links and message context snippets for the chat Links wall. */
internal fun extractChatWallLinks(messages: List<MessageEntity>): List<ChatWallLinkItem> {
    if (messages.isEmpty()) return emptyList()
    val result = ArrayList<ChatWallLinkItem>(messages.size)
    val seen = HashSet<String>(messages.size)
    for (msg in messages) {
        val body = msg.body
        if (body.isBlank()) continue
        for (match in CHAT_WALL_URL_REGEX.findAll(body)) {
            val cleaned = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '"', '\'')
            if (cleaned.length < 6) continue
            val normalized = if (cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true)
            ) {
                cleaned
            } else {
                "https://$cleaned"
            }
            val dedupKey = "${msg.id}|${normalized.lowercase(Locale.US)}"
            if (!seen.add(dedupKey)) continue
            val host = normalized
                .substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .removePrefix("www.")
                .ifBlank { cleaned }
            result += ChatWallLinkItem(
                messageId = msg.id,
                rawUrl = cleaned,
                openUrl = normalized,
                host = host,
                snippet = body.replace('\n', ' ').trim(),
                timestampMs = msg.timestamp
            )
        }
    }
    return result
}

private suspend fun loadChatWallThumbnail(path: String?, isVideo: Boolean): ImageBitmap? =
    withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext null
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) return@withContext null
        runCatching {
            val raw: Bitmap? = if (isVideo) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    runCatching { retriever.release() }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 360) sample *= 2
                BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
            raw?.asImageBitmap()
        }.getOrNull()
    }

private data class MemberActionTarget(
    val participantJid: String,
    val chatJid: String,
    val displayName: String,
    val phone: String,
    val avatarPath: String?
)

private fun stripMemberJidDevice(rawJid: String): String {
    val trimmed = rawJid.trim()
    val atIdx = trimmed.indexOf('@')
    if (atIdx <= 0) return trimmed
    val user = trimmed.substring(0, atIdx).substringBefore(':')
    val server = trimmed.substring(atIdx + 1)
    return if (user.isNotBlank() && server.isNotBlank()) "$user@$server" else trimmed
}

internal fun resolveMemberChatJid(
    participantJid: String,
    meta: ResolvedParticipantUi?
): String {
    val cleanPrimary = stripMemberJidDevice(participantJid)
    if (cleanPrimary.endsWith("@s.whatsapp.net", ignoreCase = true)) {
        return cleanPrimary
    }
    val cleanAlt = stripMemberJidDevice(meta?.altJid.orEmpty())
    if (cleanAlt.endsWith("@s.whatsapp.net", ignoreCase = true)) {
        return cleanAlt
    }
    val digits = meta?.phone.orEmpty().filter(Char::isDigit)
    if (digits.length >= 7) {
        return "$digits@s.whatsapp.net"
    }
    return cleanPrimary.ifBlank { participantJid.trim() }
}

internal fun resolveMemberDisplayPhone(
    participantJid: String,
    meta: ResolvedParticipantUi?
): String {
    val explicitPhone = meta?.phone?.trim().orEmpty()
    if (explicitPhone.isNotBlank()) {
        return explicitPhone
    }
    val cleanPrimary = stripMemberJidDevice(participantJid)
    if (cleanPrimary.endsWith("@s.whatsapp.net", ignoreCase = true)) {
        val user = cleanPrimary.substringBefore("@")
        if (user.isNotBlank()) return "+$user"
    }
    val cleanAlt = stripMemberJidDevice(meta?.altJid.orEmpty())
    if (cleanAlt.endsWith("@s.whatsapp.net", ignoreCase = true)) {
        val user = cleanAlt.substringBefore("@")
        if (user.isNotBlank()) return "+$user"
    }
    return ""
}

/**
 * Opens Android's own contact editor for this number (#458): the saved contact when there is
 * one, otherwise "new contact" with the name and number filled in. Editing there updates the
 * phone's contacts, which official WhatsApp also reads; Wupp picks the new name up on return.
 */
internal fun buildEditContactIntent(context: android.content.Context, phoneDigits: String, displayName: String): Intent {
    val existing = com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
        .findPhonebookContactUri(context, phoneDigits)
    return if (existing != null) {
        Intent(Intent.ACTION_EDIT, existing)
            // Return to Wupp after Save instead of staying in the Contacts app.
            .putExtra("finishActivityOnSaveCompleted", true)
    } else {
        Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, "+$phoneDigits")
            if (displayName.isNotBlank() && displayName.any { it.isLetter() }) {
                putExtra(ContactsContract.Intents.Insert.NAME, displayName)
            }
            putExtra("finishActivityOnSaveCompleted", true)
        }
    }
}

internal fun isGroupMemberAdmin(
    participantJid: String,
    resolvedChatJid: String,
    meta: ResolvedParticipantUi?,
    groupAdmins: Set<String>
): Boolean {
    if (groupAdmins.isEmpty()) return false
    val candidates = buildList {
        add(participantJid)
        add(resolvedChatJid)
        meta?.altJid?.takeIf { it.isNotBlank() }?.let(::add)
    }.flatMap { jid ->
        val clean = stripMemberJidDevice(jid)
        val user = clean.substringBefore("@")
        listOfNotNull(jid.takeIf { it.isNotBlank() }, clean.takeIf { it.isNotBlank() }, user.takeIf { it.isNotBlank() })
    }
    return candidates.any { it in groupAdmins }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactInfoScreen(
    chatJid: String,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit
) {
    // Navigation 3's NavDisplay owns system back + predictive back for this route (Part C3 N3).
    val context = LocalContext.current
    val colors = LocalWaColors.current
    val dao = remember { WaUiDatabase.getInstance(context).waDao() }

    val chat by viewModel.observeChat(chatJid).collectAsStateWithLifecycle(initialValue = null)
    // Online comes from memory, not the chat row (Part A3.6).
    val presenceState = com.wa.beastclient.ui.components.rememberChatPresence(chatJid, chatJid.endsWith("@g.us"))
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val allContacts by viewModel.allContacts.collectAsStateWithLifecycle()
    val contact = remember(chatJid, allContacts) { allContacts.firstOrNull { it.jid == chatJid } }
    val stealthConfig by viewModel.stealthConfig.collectAsStateWithLifecycle()
    val deletedHistory by viewModel.deletedMessagesHistory.collectAsStateWithLifecycle()
    val editedHistory by viewModel.editedMessagesHistory.collectAsStateWithLifecycle()
    val allEditsHistory by viewModel.allMessageEdits.collectAsStateWithLifecycle()
    var showChatHistorySheet by remember { mutableStateOf(false) }
    val galleryMedia by viewModel.observeChatGalleryMedia(chatJid).collectAsStateWithLifecycle(initialValue = emptyList())
    val wallMediaItems by viewModel.observeChatMediaWallItems(chatJid).collectAsStateWithLifecycle(initialValue = emptyList())
    val rawDocMessages by viewModel.observeChatDocuments(chatJid).collectAsStateWithLifecycle(initialValue = emptyList())
    val rawLinkMessages by viewModel.observeChatLinkMessages(chatJid).collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadingMediaIds by viewModel.downloadingMediaIds.collectAsStateWithLifecycle()
    val docItems = remember(rawDocMessages) { rawDocMessages.filter { isDocumentMessage(it) } }
    val linkItems = remember(rawLinkMessages) { extractChatWallLinks(rawLinkMessages) }
    val use24Hour = LocalWuppUse24Hour.current

    val isGroup = remember(chatJid, chat) { chat?.isGroup == true || chatJid.endsWith("@g.us") }
    val isChannel = remember(chatJid) { chatJid.endsWith("@newsletter") }

    val chatTitle = remember(chat?.name, contact?.name, chatJid) {
        chat?.name?.ifBlank { contact?.name }.orEmpty().ifBlank { chatJid.substringBefore("@") }
    }
    // #458: the person's phone number, for the system contact editor (LID chats map to it).
    val contactPhoneDigits = remember(chatJid) {
        val pnJid = when {
            chatJid.endsWith("@s.whatsapp.net") -> chatJid
            chatJid.endsWith("@lid") -> com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn[chatJid].orEmpty()
            else -> ""
        }
        pnJid.substringBefore("@").substringBefore(":").filter { it.isDigit() }
    }
    val canEditContact = !isGroup && !isChannel && contactPhoneDigits.isNotBlank() &&
        !com.wa.beastclient.core.service.MetaAiJids.isMetaAi(chatJid, chat?.name)
    val editContactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Whatever happened in the editor, pick up the phonebook name for this number.
        viewModel.applyEditedContact(chatJid, contactPhoneDigits)
    }
    val effectiveAbout = remember(chat?.aboutText, contact?.aboutText) {
        chat?.aboutText?.takeIf { it.isNotBlank() }
            ?: contact?.aboutText?.takeIf { it.isNotBlank() }.orEmpty()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var mediaWallSubTab by remember { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showProfilePhotoLightbox by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    // #464: size of this chat's downloaded media, measured when the confirm dialog opens.
    var deleteMediaSizeBytes by remember { mutableStateOf<Long?>(null) }
    val mediaScope = rememberCoroutineScope()
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showGhostPrivacySheet by remember { mutableStateOf(false) }
    var showMediaVisibilityDialog by remember { mutableStateOf(false) }
    var showAutoDownloadSheet by remember { mutableStateOf(false) }
    var mediaViewerTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var fallbackPdfTarget by remember { mutableStateOf<Pair<File, String>?>(null) }
    var activeMemberActionTarget by remember { mutableStateOf<MemberActionTarget?>(null) }

    // Group participants & admins, read from Room (Part A3.11). Opening this screen asks
    // WhatsApp only when the saved list is missing, stale or old.
    val groupMembersUi by remember(chatJid, isGroup) {
        if (isGroup) viewModel.groupMembers(chatJid) else kotlinx.coroutines.flow.flowOf(GroupMembersUi(loaded = true))
    }.collectAsStateWithLifecycle(initialValue = GroupMembersUi())
    val groupParticipants = groupMembersUi.members
    val groupAdmins = groupMembersUi.admins
    var memberSearchQuery by remember { mutableStateOf("") }
    var isMemberSearchActive by remember { mutableStateOf(false) }
    val participantMeta by viewModel.participantMeta.collectAsStateWithLifecycle()
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val chatsByJid = remember(allChats) { allChats.associateBy { it.jid } }
    val contactsByJid = remember(allContacts) { allContacts.associateBy { it.jid } }
    val lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn

    val otherParticipants = remember(groupParticipants, participantMeta, bridgeStatus.ownJid, bridgeStatus.ownLid) {
        groupParticipants
            .filter { jid ->
                val meta = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.lookupMeta(jid, participantMeta, lidToPn)
                meta?.isSelf != true &&
                    !com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.isSelfParticipant(
                        rawJid = jid,
                        altJid = meta?.altJid.orEmpty(),
                        ownJid = bridgeStatus.ownJid,
                        ownLid = bridgeStatus.ownLid,
                        lidToPn = lidToPn
                    )
            }
            .distinctBy { jid ->
                val meta = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.lookupMeta(jid, participantMeta, lidToPn)
                com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveCanonicalJid(jid, meta, lidToPn)
            }
    }
    val totalMembersCount = remember(otherParticipants) {
        (1 + otherParticipants.size).coerceAtLeast(1)
    }

    val filteredMembers = remember(otherParticipants, memberSearchQuery, participantMeta, chatsByJid, contactsByJid) {
        if (memberSearchQuery.isBlank()) {
            otherParticipants
        } else {
            val q = memberSearchQuery.lowercase().trim()
            otherParticipants.filter { jid ->
                val resolved = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                    rawJidOrText = jid,
                    ownJid = bridgeStatus.ownJid,
                    ownLid = bridgeStatus.ownLid,
                    participantMeta = participantMeta,
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    lidToPn = lidToPn,
                    prefixPushWithTilde = false
                )
                jid.lowercase().contains(q) ||
                    resolved.canonicalJid.lowercase().contains(q) ||
                    resolved.primary.lowercase().contains(q) ||
                    resolved.secondaryPhone.lowercase().contains(q)
            }
        }
    }

    val mediaVisibilityOverride = remember(stealthConfig, chatJid) {
        StealthMatrixManager.getChatGalleryOverride(chatJid, stealthConfig)
    }
    val mediaVisibilityLabel = when (mediaVisibilityOverride) {
        true -> appString(R.string.contact_info_yes)
        false -> appString(R.string.contact_info_no)
        else -> appString(R.string.media_policy_default_value, if (stealthConfig.mediaVisibilityInGallery) appString(R.string.contact_info_yes) else appString(R.string.contact_info_no))
    }

    val effectiveWallpaper = remember(stealthConfig, chatJid) {
        StealthMatrixManager.resolveChatWallpaper(chatJid, cfg = stealthConfig)
    }
    val hasWallpaperOverride = remember(stealthConfig, chatJid) {
        StealthMatrixManager.hasChatWallpaperOverride(chatJid, cfg = stealthConfig)
    }

    val effectivePrivacy by viewModel.observeEffectivePrivacy(chatJid)
        .collectAsStateWithLifecycle(
            initialValue = com.wa.beastclient.domain.stealth.EffectiveChatPrivacy(
                sendReadReceipts = !stealthConfig.hideReadReceipts && !stealthConfig.blueTicksAfterReply,
                sendPlayedReceipts = !stealthConfig.hidePlayedReceipts,
                sendChatPresence = !stealthConfig.hideTypingRecording,
                hasCustomOverride = false
            )
        )

    LaunchedEffect(chatJid) {
        if (isGroup) viewModel.refreshGroupMembers(chatJid)
        viewModel.requestFullProfilePicture(chatJid)
    }
    LaunchedEffect(groupParticipants) {
        if (groupParticipants.isNotEmpty()) viewModel.resolveParticipantsLocally(groupParticipants)
    }

    val infoBackdropState = rememberWuppBackdropState()
    val classicMode = stealthConfig.classicFlatLook
    // With live glass the page scrolls on under the header; without blur it stops at its edge.
    val scrollsUnderHeader = infoBackdropState.live && !classicMode

    Scaffold(
        topBar = {
            WuppGlassTopBar(
                backdropState = infoBackdropState,
                classicMode = classicMode,
                showBottomDivider = !scrollsUnderHeader,
                floating = scrollsUnderHeader,
                leading = {
                    WuppGlassCircleButton(
                        onClick = onBack,
                        contentDescription = appString(R.string.full_screen_status_viewer_back),
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        size = GlassButtonSize,
                        iconSize = 21.dp,
                        backdropState = infoBackdropState,
                        classicMode = classicMode
                    )
                },
                center = {
                    Text(
                        text = if (isGroup) appString(R.string.contact_info_group_info) else if (isChannel) appString(R.string.contact_info_channel_info) else appString(R.string.quick_contact_contact_info),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.TitleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailing = {
                    Box {
                        WuppGlassCircleButton(
                            onClick = { showOverflowMenu = true },
                            contentDescription = appString(R.string.full_screen_status_viewer_more),
                            imageVector = Icons.Rounded.MoreHoriz,
                            size = GlassButtonSize,
                            iconSize = 21.dp,
                            backdropState = infoBackdropState,
                            classicMode = classicMode
                        )
                        WuppGlassMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            backdropState = infoBackdropState,
                            classicMode = classicMode
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                text = { Text(stringResource(R.string.ui_contact_qr_code_share)) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.exportChatToText(chatJid, context)
                                }
                            )
                            if (canEditContact) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                    text = { Text(stringResource(R.string.contact_info_edit_contact)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val intent = buildEditContactIntent(context, contactPhoneDigits, chatTitle)
                                        com.wa.beastclient.domain.security.AppLockManager.suspendNextBackgroundLock()
                                        val opened = runCatching { editContactLauncher.launch(intent) }.isSuccess
                                        if (!opened) {
                                            Toast.makeText(context, appString(R.string.contact_info_no_contacts_app), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Wallpaper, null) },
                                text = { Text(stringResource(R.string.ui_contact_info_wallpaper_sound)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showWallpaperDialog = true
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Security, null) },
                                text = { Text(stringResource(R.string.ui_contact_info_privacy_overrides)) },
                                onClick = {
                                    showOverflowMenu = false
                                    showGhostPrivacySheet = true
                                }
                            )
                            val pinMenuChat = chat
                            if (pinMenuChat != null && !pinMenuChat.isLocked && !pinMenuChat.jid.endsWith("@newsletter") &&
                                com.wa.beastclient.core.shortcuts.AppShortcutManager.isPinShortcutSupported(context)
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.AddToHomeScreen, null) },
                                    text = { Text(stringResource(R.string.ui_contact_info_add_shortcut)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        val pinned = com.wa.beastclient.core.shortcuts.AppShortcutManager.requestPinChatShortcut(
                                            context = context,
                                            accountId = viewModel.activeAccountId.value,
                                            chat = pinMenuChat
                                        )
                                        if (!pinned) {
                                            Toast.makeText(context, appString(R.string.contact_info_pin_shortcut_failed), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            if (!isChannel) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) },
                                    text = { Text(stringResource(R.string.storage_delete_downloaded_media)) },
                                    onClick = {
                                        showOverflowMenu = false
                                        mediaScope.launch { deleteMediaSizeBytes = viewModel.downloadedMediaBytes(chatJid) }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Clear, null, tint = colors.antiDeleteRed) },
                                text = { Text(stringResource(R.string.ui_contact_info_clear_chat), color = colors.antiDeleteRed) },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearChatDialog = true
                                }
                            )
                        }
                    }
                }
            )
        },
        containerColor = colors.appSurface
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (scrollsUnderHeader) {
                        Modifier.wuppBackdropSource(infoBackdropState)
                    } else {
                        Modifier.padding(innerPadding)
                    }
                ),
            contentPadding = if (scrollsUnderHeader) {
                PaddingValues(
                    // The photo rests clear of the fade.
                    top = innerPadding.calculateTopPadding() + HeaderFadeBelow - 24.dp,
                    bottom = innerPadding.calculateBottomPadding()
                )
            } else {
                PaddingValues()
            }
        ) {
            // Hero section: Centered large avatar, Name, Subtitle, MB/iOS-style vertical quick action tiles
            item(key = "hero_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.appSurface)
                        .padding(top = 18.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(CircleShape)
                            .border(2.dp, colors.accentGreen.copy(alpha = 0.35f), CircleShape)
                            .padding(3.dp)
                            .clickable { showProfilePhotoLightbox = true },
                        contentAlignment = Alignment.Center
                    ) {
                        ContactAvatar(
                            jid = chatJid,
                            avatarPath = chat?.avatarPath,
                            isGroup = isGroup,
                            size = 118.dp
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = chatTitle,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.HeadlineLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

                    // Their WhatsApp @username, when they have one and WhatsApp shared it (#98).
                    if (!isGroup && !isChannel) {
                        val usernameIds = remember(chatJid) {
                            val lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn
                            buildList {
                                add(chatJid)
                                lidToPn[chatJid]?.let(::add)
                                lidToPn.entries.firstOrNull { it.value == chatJid }?.key?.let(::add)
                            }.distinct()
                        }
                        val username by remember(usernameIds) { dao.observeUsernameFor(usernameIds) }
                            .collectAsStateWithLifecycle(initialValue = null)
                        username?.takeIf { it.isNotBlank() }?.let { handle ->
                            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                            Text(
                                text = "@$handle",
                                color = colors.accentGreen,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(top = 2.dp, start = 24.dp, end = 24.dp)
                                    .clip(RoundedCornerShape(WuppRadius.Small))
                                    .clickable(onClickLabel = appString(R.string.username_copy)) {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString("@$handle"))
                                        android.widget.Toast.makeText(
                                            context,
                                            appString(R.string.username_copied),
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val isOnlineNow = presenceState.value.isOnline
                    val subtitleText = when {
                        isGroup -> appString(R.string.contact_info_group_members, if (groupParticipants.isNotEmpty()) groupParticipants.size else 1)
                        isChannel -> appString(R.string.contact_info_public_channel)
                        isOnlineNow -> appString(R.string.contact_info_online)
                        effectiveAbout.isNotBlank() -> effectiveAbout
                        else -> chatJid.substringBefore("@")
                    }
                    Text(
                        text = subtitleText,
                        color = if (isOnlineNow && !isGroup && !isChannel) colors.brightGreen else colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Quick actions like WhatsApp's: round glass with the name underneath.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InfoActionPill(
                            icon = Icons.AutoMirrored.Rounded.Chat,
                            label = appString(R.string.chat_input_placeholder),
                            onClick = { onOpenChat(chatJid) },
                            modifier = Modifier.weight(1f)
                        )

                        if (isGroup) {
                            InfoActionPill(
                                icon = Icons.Rounded.GraphicEq,
                                label = appString(R.string.contact_info_voice_chat),
                                onClick = {
                                    Toast.makeText(context, appString(R.string.contact_info_voice_chat_requires_official_whatsapp_app), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            InfoActionPill(
                                icon = Icons.Rounded.Call,
                                label = appString(R.string.ui_contact_info_audio),
                                onClick = {
                                    Toast.makeText(context, appString(R.string.contact_info_calls_require_official_whatsapp_app), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )

                            InfoActionPill(
                                icon = Icons.Rounded.Videocam,
                                label = "Video",
                                onClick = {
                                    Toast.makeText(context, appString(R.string.contact_info_calls_require_official_whatsapp_app), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Segmented Pill Tabs Header: Members / Overview, Media, Settings
            item(key = "tab_row") {
                val tabTitles = if (isGroup) listOf(appString(R.string.contact_info_members_2), appString(R.string.contact_info_media_2), appString(R.string.nav_settings)) else listOf(appString(R.string.contact_info_overview), appString(R.string.contact_info_media_2), appString(R.string.nav_settings))
                val trackBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.divider
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(WuppRadius.Large))
                        .background(colors.elevatedBar)
                        .border(0.6.dp, trackBorder, RoundedCornerShape(WuppRadius.Large))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    tabTitles.forEachIndexed { index, title ->
                        val active = selectedTab == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(
                                    if (active) colors.accentGreen.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
                                    else Color.Transparent
                                )
                                .clickable { selectedTab = index }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = title,
                                fontSize = WuppTextSize.Body,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) colors.accentGreen else colors.textSecondary
                            )
                        }
                    }
                }
            }

            // Tab Content
            when (selectedTab) {
                0 -> {
                    if (isGroup) {
                        // Group Members Tab (Image 2)
                        item(key = "members_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.appSurface)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = appString(R.string.contact_info_members, totalMembersCount),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(
                                    onClick = { isMemberSearchActive = !isMemberSearchActive },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMemberSearchActive) Icons.Rounded.Clear else Icons.Rounded.Search,
                                        contentDescription = appString(R.string.contact_info_search_members),
                                        tint = colors.textSecondary
                                    )
                                }
                            }
                            if (isMemberSearchActive) {
                                OutlinedTextField(
                                    value = memberSearchQuery,
                                    onValueChange = { memberSearchQuery = it },
                                    placeholder = { Text(stringResource(R.string.ui_contact_info_search_members), fontSize = WuppTextSize.Body) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(colors.appSurface)
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.accentGreen,
                                        unfocusedBorderColor = colors.divider,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )
                            }
                        }

                        // "You" row
                        item(key = "member_you") {
                            val ownPhone = remember(chatJid) {
                                runCatching { com.wa.beastclient.core.service.WaRealtimeService.bridgeStatus.value.ownJid.substringBefore("@") }.getOrDefault("")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.appSurface)
                                    .clickable {
                                        Toast.makeText(context, appString(R.string.contact_info_this_is_your_account), Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentGreen.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.ui_call_you),
                                        color = colors.accentGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = WuppTextSize.BodySmall
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.ui_call_you),
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.BodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (ownPhone.isNotBlank()) "+$ownPhone" else appString(R.string.contact_info_add_member_tag),
                                        color = colors.brightGreen,
                                        fontSize = WuppTextSize.BodySmall
                                    )
                                }
                                val isSelfAdmin = groupAdmins.contains("me") ||
                                    groupAdmins.any { it.contains("me@") } ||
                                    (bridgeStatus.ownJid.isNotBlank() && isGroupMemberAdmin(bridgeStatus.ownJid, bridgeStatus.ownJid, null, groupAdmins)) ||
                                    (bridgeStatus.ownLid.isNotBlank() && isGroupMemberAdmin(bridgeStatus.ownLid, bridgeStatus.ownJid, null, groupAdmins))
                                if (isSelfAdmin) {
                                    AdminBadge(colors.accentGreen, colors.brightGreen)
                                }
                            }
                        }

                        // List of other group participants
                        items(filteredMembers, key = { it }) { participantJid ->
                            val meta = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.lookupMeta(
                                participantJid,
                                participantMeta,
                                lidToPn
                            )
                            val resolved = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                                rawJidOrText = participantJid,
                                ownJid = bridgeStatus.ownJid,
                                ownLid = bridgeStatus.ownLid,
                                participantMeta = participantMeta,
                                chatsByJid = chatsByJid,
                                contactsByJid = contactsByJid,
                                lidToPn = lidToPn,
                                prefixPushWithTilde = false
                            )
                            val resolvedChatJid = resolved.canonicalJid.ifBlank { resolveMemberChatJid(participantJid, meta) }
                            val pPhone = resolved.secondaryPhone.ifBlank { resolveMemberDisplayPhone(participantJid, meta) }
                            val pName = resolved.primary
                            val isAdmin = isGroupMemberAdmin(participantJid, resolvedChatJid, meta, groupAdmins)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.appSurface)
                                    .clickable {
                                        activeMemberActionTarget = MemberActionTarget(
                                            participantJid = participantJid,
                                            chatJid = resolvedChatJid,
                                            displayName = pName,
                                            phone = pPhone,
                                            avatarPath = resolved.avatarPath ?: meta?.avatarPath
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    jid = resolvedChatJid,
                                    avatarPath = resolved.avatarPath ?: meta?.avatarPath,
                                    isGroup = false,
                                    size = 44.dp
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pName,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.BodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = pPhone.ifBlank { appString(R.string.contact_info_private_whatsapp_id) },
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.BodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isAdmin) {
                                    AdminBadge(colors.accentGreen, colors.brightGreen)
                                }
                            }
                        }

                        item(key = "members_footer") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.appSurface)
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Text(
                                    text = appString(R.string.contact_info_see_all_members, totalMembersCount),
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clickable {
                                            isMemberSearchActive = true
                                        }
                                        .padding(vertical = 6.dp)
                                )
                                Text(
                                    text = stringResource(R.string.ui_contact_info_view_member_changes),
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clickable {
                                            Toast.makeText(context, appString(R.string.contact_info_no_recent_participant_changes), Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(vertical = 6.dp)
                                )
                            }
                        }
                    } else {
                        // 1:1 Contact Overview Tab
                        item(key = "dm_overview_about") {
                            SettingsCard(
                                title = appString(R.string.ui_whats_app_settings_about),
                                subtitle = effectiveAbout.ifBlank { appString(R.string.contact_info_hey_there_i_am_using_whatsapp) },
                                icon = Icons.AutoMirrored.Rounded.Chat,
                                colors = colors,
                                onClick = {}
                            )
                        }

                        item(key = "dm_overview_phone") {
                            val phone = chatJid.substringBefore("@")
                            SettingsCard(
                                title = appString(R.string.link_mode_phone),
                                subtitle = "+$phone",
                                icon = Icons.Rounded.Call,
                                colors = colors,
                                trailing = {
                                    IconButton(onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("phone", "+$phone"))
                                        Toast.makeText(context, appString(R.string.contact_info_phone_number_copied), Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, appString(R.string.ui_git_hub_copy), tint = colors.accentGreen)
                                    }
                                },
                                onClick = {}
                            )
                        }

                        item(key = "dm_overview_media_shortcut") {
                            SettingsCard(
                                title = appString(R.string.contact_info_media_links_and_docs),
                                subtitle = appString(R.string.contact_info_media_docs_links, wallMediaItems.size, docItems.size, linkItems.size),
                                icon = Icons.Rounded.PhotoLibrary,
                                colors = colors,
                                onClick = { selectedTab = 1 }
                            )
                        }

                        item(key = "dm_overview_stealth") {
                            SettingsCard(
                                title = appString(R.string.contact_info_stealth_amp_ghost_privacy),
                                subtitle = appString(R.string.contact_info_privacy_summary, if (effectivePrivacy.sendReadReceipts) appString(R.string.contact_info_on) else appString(R.string.contact_info_off_ghost), if (effectivePrivacy.sendPlayedReceipts) appString(R.string.contact_info_on) else appString(R.string.applock_mode_off), if (effectivePrivacy.sendChatPresence) appString(R.string.contact_info_on) else appString(R.string.applock_mode_off)),
                                icon = Icons.Rounded.Shield,
                                colors = colors,
                                onClick = { showGhostPrivacySheet = true }
                            )
                        }
                    }
                }

                1 -> {
                    // Full Media, Docs & Links Wall
                    item(key = "media_wall_subtabs") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.appSurface)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val subTabs = listOf(
                                appString(R.string.contact_info_media, wallMediaItems.size),
                                appString(R.string.contact_info_docs, docItems.size),
                                appString(R.string.contact_info_links, linkItems.size)
                            )
                            subTabs.forEachIndexed { idx, label ->
                                val selected = mediaWallSubTab == idx
                                FilterChip(
                                    selected = selected,
                                    onClick = { mediaWallSubTab = idx },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = WuppTextSize.BodySmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.pillActiveBg,
                                        selectedLabelColor = colors.pillActiveText,
                                        containerColor = colors.pillInactiveBg,
                                        labelColor = colors.textSecondary
                                    )
                                )
                            }
                        }
                    }

                    when (mediaWallSubTab) {
                        0 -> {
                            if (wallMediaItems.isEmpty()) {
                                item(key = "media_wall_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .padding(horizontal = 16.dp, vertical = 22.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ui_contact_info_no_photos_or_videos_shared),
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.BodySmall
                                        )
                                    }
                                }
                            } else {
                                val rows = wallMediaItems.chunked(3)
                                items(rows, key = { row -> row.joinToString("_") { it.id } }) { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .padding(horizontal = 14.dp, vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        for (col in 0 until 3) {
                                            val itemMsg = rowItems.getOrNull(col)
                                            if (itemMsg == null) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            } else {
                                                val localFile = itemMsg.localMediaPath?.let { p ->
                                                    File(p).takeIf { it.exists() && it.length() > 0L }
                                                }
                                                val isVideo = itemMsg.msgType == "VIDEO" || itemMsg.msgType == "GIF"
                                                val isDownloading = itemMsg.id in downloadingMediaIds
                                                val thumb by produceState<ImageBitmap?>(
                                                    initialValue = null,
                                                    key1 = localFile?.absolutePath,
                                                    key2 = isVideo
                                                ) {
                                                    value = loadChatWallThumbnail(localFile?.absolutePath, isVideo)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1f)
                                                        .trackMediaOrigin(galleryOriginKey(itemMsg.id))
                                                        .clip(RoundedCornerShape(WuppRadius.Medium))
                                                        .background(colors.pillInactiveBg)
                                                        .clickable {
                                                            if (localFile != null) {
                                                                mediaViewerTarget = itemMsg
                                                            } else if (!isDownloading) {
                                                                viewModel.requestMediaDownload(itemMsg, userInitiated = true)
                                                            }
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (thumb != null) {
                                                        Image(
                                                            bitmap = thumb!!,
                                                            contentDescription = if (isVideo) appString(R.string.contact_info_video_thumbnail) else appString(R.string.contact_info_photo_thumbnail),
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.PhotoSizeSelectActual,
                                                            contentDescription = null,
                                                            tint = colors.textSecondary
                                                        )
                                                    }

                                                    if (localFile == null) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxSize()
                                                                .background(Color.Black.copy(alpha = 0.42f)),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            if (isDownloading) {
                                                                CircularProgressIndicator(
                                                                    color = Color.White,
                                                                    strokeWidth = 2.dp,
                                                                    modifier = Modifier.size(22.dp)
                                                                )
                                                            } else {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.Download,
                                                                    contentDescription = appString(R.string.contact_info_download_media),
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(24.dp)
                                                                )
                                                            }
                                                        }
                                                    } else if (isVideo) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(6.dp)
                                                                .clip(CircleShape)
                                                                .background(Color.Black.copy(alpha = 0.62f))
                                                                .padding(4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.PlayArrow,
                                                                contentDescription = appString(R.string.contact_info_video_cd),
                                                                tint = Color.White,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (docItems.isEmpty()) {
                                item(key = "docs_wall_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .padding(horizontal = 16.dp, vertical = 22.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ui_contact_info_no_documents_shared_in_this),
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.BodySmall
                                        )
                                    }
                                }
                            } else {
                                items(docItems, key = { "wall_doc_${it.id}" }) { docMsg ->
                                    val title = remember(docMsg.id, docMsg.body) {
                                        resolveDocumentTitleLine(docMsg.body).ifBlank { appString(R.string.contact_info_document) }
                                    }
                                    val extBadge = remember(title) {
                                        title.substringAfterLast('.', "")
                                            .uppercase(Locale.US)
                                            .take(4)
                                            .ifBlank { "DOC" }
                                    }
                                    val localFile = docMsg.localMediaPath?.let { p ->
                                        File(p).takeIf { it.exists() && it.length() > 0L }
                                    }
                                    val isDownloading = docMsg.id in downloadingMediaIds
                                    val sizeLabel = remember(docMsg.fileSize, localFile?.length()) {
                                        val bytes = localFile?.length() ?: docMsg.fileSize
                                        if (bytes > 0L) formatBytesCompact(bytes) else ""
                                    }
                                    val dateLabel = formatMessageClock(
                                        docMsg.timestamp,
                                        includeSeconds = false,
                                        use24Hour = use24Hour
                                    )
                                    val metaLine = listOfNotNull(
                                        sizeLabel.takeIf { it.isNotBlank() },
                                        dateLabel,
                                        if (localFile != null) appString(R.string.contact_info_tap_to_open) else if (isDownloading) appString(R.string.document_message_card_downloading) else appString(R.string.contact_info_tap_to_download)
                                    ).joinToString(" · ")

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .clickable {
                                                if (localFile != null) {
                                                    openDocumentNatively(context, docMsg, localFile) { pdfFile ->
                                                        fallbackPdfTarget = pdfFile to title
                                                    }
                                                } else if (!isDownloading) {
                                                    viewModel.requestMediaDownload(docMsg, userInitiated = true)
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                                .background(colors.pillActiveBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isDownloading) {
                                                CircularProgressIndicator(
                                                    color = colors.pillActiveText,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = extBadge,
                                                    color = colors.pillActiveText,
                                                    fontSize = WuppTextSize.Caption,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = title,
                                                color = colors.textPrimary,
                                                fontSize = WuppTextSize.BodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = metaLine,
                                                color = colors.textSecondary,
                                                fontSize = WuppTextSize.Label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (localFile == null && !isDownloading) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = appString(R.string.contact_info_download_document),
                                                tint = colors.accentGreen,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Description,
                                                contentDescription = null,
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            if (linkItems.isEmpty()) {
                                item(key = "links_wall_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .padding(horizontal = 16.dp, vertical = 22.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ui_contact_info_no_links_shared_in_this),
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.BodySmall
                                        )
                                    }
                                }
                            } else {
                                items(linkItems, key = { "${it.messageId}_${it.openUrl}" }) { link ->
                                    val dateLabel = formatMessageClock(
                                        link.timestampMs,
                                        includeSeconds = false,
                                        use24Hour = use24Hour
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.appSurface)
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(link.openUrl)).apply {
                                                            // WhatsApp chat/channel/group links open in Wupp.
                                                            if (com.wa.beastclient.core.links.WhatsAppLinks.opensInWupp(link.openUrl)) {
                                                                setPackage(context.packageName)
                                                                putExtra(com.wa.beastclient.EXTRA_FROM_INSIDE_WUPP, true)
                                                            }
                                                        }
                                                    )
                                                }.onFailure {
                                                    Toast.makeText(context, appString(R.string.contact_info_no_app_available_to_open_link), Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                                .background(colors.pillActiveBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Link,
                                                contentDescription = null,
                                                tint = colors.pillActiveText,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = link.rawUrl,
                                                color = colors.brightGreen,
                                                fontSize = WuppTextSize.Body,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${link.host} · $dateLabel",
                                                color = colors.textSecondary,
                                                fontSize = WuppTextSize.Label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (link.snippet.isNotBlank() && link.snippet != link.rawUrl) {
                                                Text(
                                                    text = link.snippet,
                                                    color = colors.textSecondary.copy(alpha = 0.8f),
                                                    fontSize = WuppTextSize.Label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "media_manage_storage") {
                        val totalBytes = remember(galleryMedia, docItems) {
                            (galleryMedia + docItems).distinctBy { it.id }.sumOf { m ->
                                m.localMediaPath?.let { p -> File(p).takeIf { it.exists() }?.length() ?: 0L } ?: 0L
                            }
                        }
                        val formattedSize = remember(totalBytes) {
                            formatBytesCompact(totalBytes)
                        }

                        SettingsCard(
                            title = appString(R.string.contact_info_manage_storage),
                            subtitle = formattedSize,
                            icon = Icons.Rounded.Folder,
                            colors = colors,
                            onClick = {
                                Toast.makeText(context, appString(R.string.contact_info_storage_used_by_this_chat, formattedSize), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    item(key = "media_visibility_card") {
                        SettingsCard(
                            title = appString(R.string.ui_contact_info_media_visibility),
                            subtitle = mediaVisibilityLabel,
                            icon = Icons.Rounded.PhotoLibrary,
                            colors = colors,
                            onClick = { showMediaVisibilityDialog = true }
                        )
                    }
                }

                2 -> {
                    // Settings Tab (Image 1)
                    item(key = "settings_header_label") {
                        Text(
                            text = stringResource(R.string.nav_settings),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    // Notifications / Mute
                    item(key = "settings_notifications") {
                        val isMuted = chat?.isMuted == true
                        SettingsCard(
                            title = appString(R.string.first_install_setup_notifications),
                            subtitle = if (isMuted) appString(R.string.per_chat_quick_controls_muted) else appString(R.string.home_filter_all),
                            icon = if (isMuted) Icons.Rounded.NotificationsOff else Icons.Rounded.Notifications,
                            colors = colors,
                            onClick = {
                                viewModel.muteChats(listOf(chatJid), !isMuted)
                            }
                        )
                    }

                    // Media visibility
                    item(key = "settings_media_visibility") {
                        SettingsCard(
                            title = appString(R.string.ui_contact_info_media_visibility),
                            subtitle = mediaVisibilityLabel,
                            icon = Icons.Rounded.PhotoSizeSelectActual,
                            colors = colors,
                            onClick = { showMediaVisibilityDialog = true }
                        )
                    }

                    // Encryption
                    item(key = "settings_encryption") {
                        SettingsCard(
                            title = appString(R.string.contact_info_encryption),
                            subtitle = appString(R.string.contact_info_messages_and_calls_are_end_to),
                            icon = Icons.Rounded.Lock,
                            colors = colors,
                            onClick = {
                                Toast.makeText(context, appString(R.string.contact_info_signals_end_to_end_encrypted_protocol), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    // Chat lock
                    item(key = "settings_chat_lock") {
                        val isLocked = chat?.isLocked == true
                        SettingsCard(
                            title = appString(R.string.contact_info_chat_lock),
                            subtitle = appString(R.string.contact_info_lock_and_hide_this_chat_on),
                            icon = Icons.Rounded.Security,
                            colors = colors,
                            trailing = {
                                WuppSwitch(
                                    checked = isLocked,
                                    onCheckedChange = { locked ->
                                        if (locked) keepOpenAfterLocking(chatJid, chat?.jid)
                                        viewModel.setChatLock(chatJid, locked)
                                    }
                                )
                            },
                            onClick = {
                                if (!isLocked) keepOpenAfterLocking(chatJid, chat?.jid)
                                viewModel.setChatLock(chatJid, !isLocked)
                            }
                        )
                    }

                    // Restricted chat
                    item(key = "settings_restricted_chat") {
                        SettingsCard(
                            title = appString(R.string.contact_info_restricted_chat),
                            subtitle = appString(R.string.applock_mode_off),
                            icon = Icons.Rounded.Shield,
                            colors = colors,
                            onClick = {
                                Toast.makeText(context, appString(R.string.contact_info_restricted_chat_is_off), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    // Translate messages
                    item(key = "settings_translate") {
                        var translateEnabled by remember { mutableStateOf(false) }
                        SettingsCard(
                            title = appString(R.string.contact_info_translate_messages),
                            subtitle = if (translateEnabled) appString(R.string.contact_info_on) else appString(R.string.applock_mode_off),
                            icon = Icons.Rounded.Translate,
                            colors = colors,
                            trailing = {
                                WuppSwitch(
                                    checked = translateEnabled,
                                    onCheckedChange = { translateEnabled = it }
                                )
                            },
                            onClick = { translateEnabled = !translateEnabled }
                        )
                    }

                    // Add to Favorites
                    item(key = "settings_favorites") {
                        val isFav = chat?.isFavorite == true
                        SettingsCard(
                            title = if (isFav) appString(R.string.chat_peek_remove_favorite) else appString(R.string.chat_peek_add_favorite),
                            subtitle = if (isFav) appString(R.string.contact_info_in_favorites_list) else appString(R.string.contact_info_not_in_favorites),
                            icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            colors = colors,
                            onClick = {
                                chat?.let { viewModel.toggleFavoriteChat(it) }
                            }
                        )
                    }

                    // Add to list
                    item(key = "settings_add_to_list") {
                        SettingsCard(
                            title = appString(R.string.contact_info_add_to_list),
                            subtitle = appString(R.string.contact_info_custom_chat_lists),
                            icon = Icons.Rounded.PlaylistAdd,
                            colors = colors,
                            onClick = {
                                Toast.makeText(context, appString(R.string.contact_info_custom_chat_lists_coming_soon), Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    // Wallpaper & sound
                    item(key = "settings_wallpaper") {
                        SettingsCard(
                            title = appString(R.string.ui_contact_info_wallpaper_sound),
                            subtitle = appString(R.string.contact_info_customize_background_wallpaper_for_this_chat),
                            icon = Icons.Rounded.Wallpaper,
                            colors = colors,
                            onClick = { showWallpaperDialog = true }
                        )
                    }

                    // Per-chat media auto-download
                    item(key = "settings_auto_download") {
                        val perChatMask = remember(stealthConfig, chatJid) {
                            StealthMatrixManager.getPerChatAutoDownloadMask(chatJid)
                        }
                        SettingsCard(
                            title = appString(R.string.ui_contact_info_media_auto_download),
                            subtitle = if (perChatMask != null)
                                appString(R.string.contact_info_custom, StealthMatrixManager.formatAutoDownloadSummary(perChatMask))
                            else
                                appString(R.string.contact_info_following_global_settings),
                            icon = Icons.Rounded.Download,
                            colors = colors,
                            onClick = { showAutoDownloadSheet = true }
                        )
                    }

                    // Privacy overrides
                    item(key = "settings_ghost_privacy") {
                        SettingsCard(
                            title = appString(R.string.contact_info_ghost_privacy_overrides),
                            subtitle = appString(R.string.contact_info_blue_ticks_audio_played_receipts_amp),
                            icon = Icons.Rounded.VisibilityOff,
                            colors = colors,
                            onClick = { showGhostPrivacySheet = true }
                        )
                    }

                    // Pin chat shortcut to Home screen
                    val pinCardChat = chat
                    if (pinCardChat != null && !pinCardChat.isLocked && !pinCardChat.jid.endsWith("@newsletter") &&
                        com.wa.beastclient.core.shortcuts.AppShortcutManager.isPinShortcutSupported(context)
                    ) {
                        item(key = "settings_add_home_shortcut") {
                            SettingsCard(
                                title = stringResource(R.string.ui_contact_info_add_shortcut),
                                subtitle = stringResource(R.string.ui_contact_info_add_shortcut_subtitle),
                                icon = Icons.Rounded.AddToHomeScreen,
                                colors = colors,
                                onClick = {
                                    val pinned = com.wa.beastclient.core.shortcuts.AppShortcutManager.requestPinChatShortcut(
                                        context = context,
                                        accountId = viewModel.activeAccountId.value,
                                        chat = pinCardChat
                                    )
                                    if (!pinned) {
                                        Toast.makeText(context, appString(R.string.contact_info_pin_shortcut_failed), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }

                    // Export chat
                    item(key = "settings_export_chat") {
                        SettingsCard(
                            title = appString(R.string.contact_info_export_chat),
                            subtitle = appString(R.string.contact_info_export_messages_as_plain_text_document),
                            icon = Icons.Rounded.Share,
                            colors = colors,
                            onClick = {
                                viewModel.exportChatToText(chatJid, context)
                            }
                        )
                    }

                    // Clear chat (red)
                    item(key = "settings_clear_chat") {
                        SettingsCard(
                            title = appString(R.string.ui_contact_info_clear_chat),
                            subtitle = appString(R.string.contact_info_permanently_delete_messages_in_this_chat),
                            icon = Icons.Rounded.Block,
                            iconTint = colors.antiDeleteRed,
                            titleColor = colors.antiDeleteRed,
                            colors = colors,
                            onClick = { showClearChatDialog = true }
                        )
                    }
                }
            }
        }
        if (scrollsUnderHeader) {
            SoftGlassHeaderEdge(infoBackdropState, height = innerPadding.calculateTopPadding())
        }
    }

    // Lightbox for avatar photo
    if (showProfilePhotoLightbox) {
        ProfilePhotoLightbox(
            jid = chatJid,
            title = chatTitle,
            avatarPath = chat?.avatarPath,
            onDismiss = { showProfilePhotoLightbox = false },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(chatJid) },
            onSaveAvatar = {
                val safeName = chatTitle.filter { it.isLetterOrDigit() || it == '_' }
                viewModel.exportMediaToGallery(chat?.avatarPath, "${safeName}_avatar.jpg", "image/jpeg")
            }
        )
    }

    // Full screen media viewer
    mediaViewerTarget?.let { target ->
        FullScreenMediaViewer(
            msg = target,
            senderDisplayName = target.senderName.ifBlank { target.senderJid.substringBefore("@") },
            gallery = galleryMedia,
            originKeyFor = { galleryOriginKey(it.id) },
            onDismiss = { mediaViewerTarget = null },
            onSaveToGallery = { item ->
                val isVideo = item.msgType == "VIDEO" || item.msgType == "GIF"
                val ext = if (isVideo) "mp4" else "png"
                val mime = item.mimeType.ifBlank { if (isVideo) "video/mp4" else "image/png" }
                viewModel.exportMediaToGallery(
                    item.localMediaPath,
                    "WA_Vault_${item.id}.$ext",
                    mime
                )
            }
        )
    }

    fallbackPdfTarget?.let { (pdfFile, pdfTitle) ->
        InAppPdfViewerDialog(
            file = pdfFile,
            title = pdfTitle,
            colors = colors,
            onDismiss = { fallbackPdfTarget = null }
        )
    }

    // Member action modal sheet
    activeMemberActionTarget?.let { target ->
        val liveMeta = participantMeta[target.participantJid] ?: participantMeta[target.chatJid]
        val pChatJid = resolveMemberChatJid(target.participantJid, liveMeta).ifBlank { target.chatJid }
        val pPhone = resolveMemberDisplayPhone(target.participantJid, liveMeta).ifBlank { target.phone }
        val pName = liveMeta?.savedName?.ifBlank { liveMeta.pushName }?.takeIf { it.isNotBlank() }
            ?: target.displayName
        val pAvatar = liveMeta?.avatarPath?.takeIf { it.isNotBlank() } ?: target.avatarPath

        ModalBottomSheet(
            onDismissRequest = { activeMemberActionTarget = null },
            containerColor = colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContactAvatar(
                        jid = pChatJid,
                        avatarPath = pAvatar,
                        isGroup = false,
                        size = 46.dp
                    )
                    Column {
                        Text(
                            text = pName,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = WuppTextSize.Title
                        )
                        Text(
                            text = pPhone.ifBlank { appString(R.string.contact_info_phone_number_hidden_by_privacy_settings) },
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall
                        )
                    }
                }

                HorizontalDivider(color = colors.divider)

                TextButton(
                    onClick = {
                        activeMemberActionTarget = null
                        onOpenChat(pChatJid)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Chat, null, tint = colors.accentGreen)
                        Text(appString(R.string.contact_info_message, pName), color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
                    }
                }

                if (pPhone.isNotBlank()) {
                    TextButton(
                        onClick = {
                            activeMemberActionTarget = null
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("phone", pPhone))
                            Toast.makeText(context, appString(R.string.contact_info_phone_number_copied), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = colors.accentGreen)
                            Text(stringResource(R.string.ui_contact_info_copy_phone_number), color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
                        }
                    }
                }

                TextButton(
                    onClick = {
                        activeMemberActionTarget = null
                        Toast.makeText(context, appString(R.string.contact_info_calls_require_official_whatsapp_app), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Call, null, tint = colors.accentGreen)
                        Text(appString(R.string.contact_info_voice_call, pName), color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
                    }
                }
            }
        }
    }

    deleteMediaSizeBytes?.let { bytes ->
        if (bytes <= 0L) {
            LaunchedEffect(bytes) {
                Toast.makeText(context, appString(R.string.storage_no_downloaded_media), Toast.LENGTH_SHORT).show()
                deleteMediaSizeBytes = null
            }
        } else {
            com.wa.beastclient.ui.components.DeleteDownloadedMediaConfirmDialog(
                sizeText = com.wa.beastclient.ui.components.formatBytesCompact(bytes),
                allChats = false,
                onConfirm = {
                    deleteMediaSizeBytes = null
                    mediaScope.launch {
                        val freed = viewModel.deleteDownloadedMedia(chatJid)
                        Toast.makeText(
                            context,
                            appString(R.string.storage_downloaded_media_deleted, com.wa.beastclient.ui.components.formatBytesCompact(freed)),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onDismiss = { deleteMediaSizeBytes = null }
            )
        }
    }

    // Clear chat dialog
    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.ui_contact_info_clear_this_chat),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.ui_contact_info_this_will_permanently_delete_all),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearChatMessages(chatJid)
                        showClearChatDialog = false
                        Toast.makeText(context, appString(R.string.contact_info_chat_cleared), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.ui_contact_info_clear_chat), color = colors.antiDeleteRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatDialog = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textPrimary)
                }
            },
            containerColor = colors.elevatedBar
        )
    }

    // Media visibility dialog
    if (showMediaVisibilityDialog) {
        AlertDialog(
            onDismissRequest = { showMediaVisibilityDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.ui_contact_info_media_visibility),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.ui_contact_info_show_newly_downloaded_media_from),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    ChatMediaVisibilitySelector(
                        selectedOverride = mediaVisibilityOverride,
                        globalDefaultVisible = stealthConfig.mediaVisibilityInGallery,
                        onSelectOverride = { chosen ->
                            viewModel.setChatMediaVisibility(chatJid, chosen)
                            showMediaVisibilityDialog = false
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showMediaVisibilityDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.textPrimary)
                }
            },
            containerColor = colors.elevatedBar
        )
    }

    // Per-Chat Wallpaper picker
    if (showWallpaperDialog) {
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
            onDismiss = { showWallpaperDialog = false },
            chatTitle = chatTitle,
            hasChatOverride = hasWallpaperOverride,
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

    // Per-chat media auto-download bottom sheet
    if (showAutoDownloadSheet) {
        val currentOverride = remember(stealthConfig, chatJid) {
            StealthMatrixManager.getPerChatAutoDownloadMask(chatJid)
        }
        val activeGlobalMask = remember(stealthConfig) {
            StealthMatrixManager.activeAutoDownloadMask(context, stealthConfig)
        }
        // Start with the override mask or the current active global mask so toggles make sense
        var photoOn by remember(currentOverride, activeGlobalMask) {
            mutableStateOf(
                currentOverride?.let { (it and StealthMatrixManager.MEDIA_PHOTO) != 0 }
                    ?: ((activeGlobalMask and StealthMatrixManager.MEDIA_PHOTO) != 0)
            )
        }
        var videoOn by remember(currentOverride, activeGlobalMask) {
            mutableStateOf(
                currentOverride?.let { (it and StealthMatrixManager.MEDIA_VIDEO) != 0 }
                    ?: ((activeGlobalMask and StealthMatrixManager.MEDIA_VIDEO) != 0)
            )
        }
        var audioOn by remember(currentOverride, activeGlobalMask) {
            mutableStateOf(
                currentOverride?.let { (it and StealthMatrixManager.MEDIA_AUDIO) != 0 }
                    ?: ((activeGlobalMask and StealthMatrixManager.MEDIA_AUDIO) != 0)
            )
        }
        var docOn by remember(currentOverride, activeGlobalMask) {
            mutableStateOf(
                currentOverride?.let { (it and StealthMatrixManager.MEDIA_DOCUMENT) != 0 }
                    ?: ((activeGlobalMask and StealthMatrixManager.MEDIA_DOCUMENT) != 0)
            )
        }

        ModalBottomSheet(onDismissRequest = { showAutoDownloadSheet = false },
            containerColor = colors.elevatedBar
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = stringResource(R.string.ui_contact_info_media_auto_download),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Title,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Text(
                    text = stringResource(R.string.ui_contact_info_override_global_auto_download_settings),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                // Photos toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ui_contact_info_photos), color = colors.textPrimary, modifier = Modifier.weight(1f))
                    WuppSwitch(
                        checked = photoOn,
                        onCheckedChange = { photoOn = it }
                    )
                }
                // Videos toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ui_contact_info_videos), color = colors.textPrimary, modifier = Modifier.weight(1f))
                    WuppSwitch(
                        checked = videoOn,
                        onCheckedChange = { videoOn = it }
                    )
                }
                // Audio toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ui_contact_info_audio), color = colors.textPrimary, modifier = Modifier.weight(1f))
                    WuppSwitch(
                        checked = audioOn,
                        onCheckedChange = { audioOn = it }
                    )
                }
                // Documents toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.ui_contact_info_documents), color = colors.textPrimary, modifier = Modifier.weight(1f))
                    WuppSwitch(
                        checked = docOn,
                        onCheckedChange = { docOn = it }
                    )
                }

                Row(modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (currentOverride != null) {
                        TextButton(
                            onClick = {
                                viewModel.setPerChatAutoDownload(chatJid, null)
                                showAutoDownloadSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.ui_contact_info_reset_to_global), color = colors.textSecondary)
                        }
                    }
                    TextButton(
                        onClick = {
                            var mask = 0
                            if (photoOn) mask = mask or StealthMatrixManager.MEDIA_PHOTO
                            if (videoOn) mask = mask or StealthMatrixManager.MEDIA_VIDEO
                            if (audioOn) mask = mask or StealthMatrixManager.MEDIA_AUDIO
                            if (docOn) mask = mask or StealthMatrixManager.MEDIA_DOCUMENT
                            viewModel.setPerChatAutoDownload(chatJid, mask)
                            showAutoDownloadSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.common_save), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    // Per-Chat Quick Controls & Privacy Overrides Sheet
    if (showGhostPrivacySheet) {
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
            onSavePrivacyOverride = { r, p, t -> viewModel.saveChatPrivacyOverride(chatJid, r, p, t) },
            onClearPrivacyOverride = { viewModel.clearChatPrivacyOverride(chatJid) },
            onSetGalleryVisibility = { viewModel.setChatMediaVisibility(chatJid, it) },
            onTogglePin = { chat?.let { viewModel.togglePinChat(it) } },
            onToggleMute = { chat?.let { viewModel.muteChats(listOf(it.jid), !it.isMuted) } },
            onToggleFavorite = { chat?.let { viewModel.toggleFavoriteChat(it) } },
            onToggleLock = {
                chat?.let {
                    if (!it.isLocked) keepOpenAfterLocking(chatJid, it.jid)
                    viewModel.setChatLock(it.jid, !it.isLocked)
                }
            },
            onOpenWallpaper = { showWallpaperDialog = true },
            onOpenChatHistory = { showChatHistorySheet = true },
            onSetHideChatNames = { enabled -> viewModel.setChatHideNames(chatJid, enabled) },
            onSetHideChatDps = { enabled -> viewModel.setChatHideDps(chatJid, enabled) },
            onSetTextDirection = { mode -> viewModel.setPerChatTextDirection(chatJid, mode) },
            onSetHideChatNamesAndDps = { enabled -> viewModel.setChatHideNamesAndDps(chatJid, enabled) },
            onSetKeepHistory = { keep -> viewModel.setChatKeepsHistory(chatJid, keep) },
            onDismiss = { showGhostPrivacySheet = false }
        )
    }

    if (showChatHistorySheet) {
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
            onJumpToChat = { targetJid -> onOpenChat(targetJid) },
            onDeleteEntry = { viewModel.deleteMessageHistoryItem(it) },
            onClearAll = { scoped -> viewModel.clearAllMessageHistory(scoped) },
            onDismiss = { showChatHistorySheet = false },
            participantMeta = participantMeta,
            contacts = allContacts,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }
}

@Composable
private fun InfoActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WuppGlassCircleButton(
            onClick = onClick,
            contentDescription = label,
            imageVector = icon,
            size = 54.dp,
            iconSize = 24.dp,
            tint = colors.accentGreen
        )
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = WuppTextSize.BodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // TalkBack already gets the name from the button.
            modifier = Modifier
                .clearAndSetSemantics { }
                .clickable(interactionSource = null, indication = null, onClick = onClick)
        )
    }
}

@Composable
private fun AdminBadge(bgColor: Color, textColor: Color) {
    Surface(
        shape = RoundedCornerShape(WuppRadius.Small),
        color = bgColor.copy(alpha = 0.18f),
        modifier = Modifier.padding(start = 8.dp)
    ) {
        Text(
            text = stringResource(R.string.ui_contact_info_group_admin),
            color = textColor,
            fontSize = WuppTextSize.Caption,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: com.wa.beastclient.ui.theme.WaColors,
    iconTint: Color = colors.accentGreen,
    titleColor: Color = colors.textPrimary,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val cardBorder = if (colors.isDark) Color.White.copy(alpha = 0.06f) else colors.divider
    Surface(
        shape = RoundedCornerShape(WuppRadius.Large),
        color = colors.elevatedBar,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.5.dp)
            .border(0.6.dp, cardBorder, RoundedCornerShape(WuppRadius.Large))
            .clip(RoundedCornerShape(WuppRadius.Large))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveIconBadge(
                icon = icon,
                contentDescription = null,
                active = true,
                tintOverride = iconTint
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = titleColor,
                    fontSize = WuppTextSize.BodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textSecondary.copy(alpha = 0.45f),
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/** Locking the chat you're looking at keeps it open until Wupp goes to the background (#649). */
private fun keepOpenAfterLocking(routeJid: String, chatJid: String?) {
    com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(routeJid)
    chatJid?.let { com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(it) }
}

/** Gallery tiles are tracked apart from the same photo's bubble in the chat. */
private fun galleryOriginKey(messageId: String): String = "gallery:$messageId"
