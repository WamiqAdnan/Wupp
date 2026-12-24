package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.theme.WuppChatColors
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.OutboxStatus
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.displayCopy
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.domain.contacts.MemberLabelStore
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.components.ContactMessageCard
import com.wa.beastclient.ui.components.DocumentMessageCard
import com.wa.beastclient.ui.components.InlineGif
import com.wa.beastclient.ui.components.InlineTimestampMessage
import com.wa.beastclient.ui.components.MediaBubbleSizing
import com.wa.beastclient.ui.components.MessageMetaCluster
import com.wa.beastclient.ui.components.QuotedPreview
import com.wa.beastclient.ui.components.UploadStateOverlay
import com.wa.beastclient.ui.components.VoiceNoteBubble
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.components.resolveMentionsInText
import com.wa.beastclient.ui.components.trackMediaOrigin
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.LocalScreenSettled
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.motion.awaitScreenSettled
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppBubbleRadiusDp
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Who wrote it, above a message in a group: name, number, admin shield and member label. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BubbleSenderLine(
    msg: ChatMessage,
    senderDisplay: SenderDisplayInfo?,
    senderPrimary: String,
    cleanSenderJid: String,
    isSenderAdmin: Boolean,
    isMediaCard: Boolean,
    isDocCard: Boolean,
    isSelectionMode: Boolean,
    hideContactNames: Boolean,
    hideProfilePictures: Boolean,
    onClickSenderAvatar: () -> Unit
) {
    val colors = LocalWaColors.current
    val palette = WuppChatColors.SenderNames
    val colorKey = senderDisplay?.keyForColor?.takeIf {
        it.isNotBlank() && it != "participant" && it != "group"
    } ?: cleanSenderJid.takeIf { it.isNotBlank() } ?: msg.senderName.ifBlank { msg.id }
    val c = palette[abs(colorKey.hashCode()) % palette.size]
    val resolvedPrimary = StealthMatrixManager.maskGroupSenderIfHidden(senderPrimary, hideContactNames)
    val resolvedPhone = if (hideContactNames) "" else senderDisplay?.secondaryPhone.orEmpty()
    Row(
        modifier = Modifier
            .then(
                if (!isSelectionMode && !hideProfilePictures) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClickSenderAvatar
                    )
                } else {
                    Modifier
                }
            )
            .then(
                when {
                    isMediaCard -> Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    isDocCard -> Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                    else -> Modifier.padding(bottom = 2.dp)
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = resolvedPrimary,
            color = c,
            fontWeight = FontWeight.SemiBold,
            fontSize = WuppTextSize.BodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (isSenderAdmin || senderDisplay?.keyForColor == "admin") {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = appString(R.string.chat_group_admin),
                tint = colors.accentGreen,
                modifier = Modifier.size(12.5.dp)
            )
        }
        if (resolvedPhone.isNotBlank()) {
            Text(
                text = resolvedPhone,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Caption,
                maxLines = 1
            )
        }
    }
    // Member label the person set for this group, e.g. "Moderator" (#403).
    val labelContext = LocalContext.current
    val labelVersion by MemberLabelStore.version.collectAsStateWithLifecycle()
    val memberLabel = remember(msg.chatJid, cleanSenderJid, msg.senderJid, labelVersion, hideContactNames) {
        if (hideContactNames) "" else MemberLabelStore.labelFor(
            labelContext,
            msg.chatJid,
            listOfNotNull(
                cleanSenderJid,
                msg.senderJid,
                WaRealtimeService.persistedLidToPn[cleanSenderJid]
            )
        )
    }
    if (memberLabel.isNotBlank()) {
        Text(
            text = memberLabel,
            color = c,
            fontSize = WuppTextSize.Caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(bottom = 3.dp)
                .clip(RoundedCornerShape(WuppRadius.Small))
                .background(c.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

/** The message this one replies to: a colored bar, name, text and a small picture. A tap goes to it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BubbleQuote(
    msg: ChatMessage,
    isChannel: Boolean,
    channelDisplayName: String,
    quotedDisplay: SenderDisplayInfo?,
    quotedMentionsCsv: String,
    quotedMediaPath: String?,
    quotedMsgType: String?,
    quotedIsViewOnce: Boolean,
    quotedDurationSec: Int,
    mentionDisplayResolver: ((String) -> String?)?,
    isMediaCard: Boolean,
    isSelectionMode: Boolean,
    hideContactNames: Boolean,
    onToggleSelect: () -> Unit,
    onClickQuoted: (String) -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalWaColors.current
    val rawQuoted = msg.quotedSender.orEmpty()
    val rawQPrimary = quotedDisplay?.primary?.takeIf { it.isNotBlank() } ?: when {
        isChannel && (rawQuoted.isBlank() || rawQuoted == msg.chatJid || rawQuoted.endsWith("@newsletter")) ->
            channelDisplayName.ifBlank { appString(R.string.chat_channel) }
        rawQuoted.endsWith("@newsletter") ->
            channelDisplayName.ifBlank { rawQuoted.substringBefore("@") }
        rawQuoted.contains("@") -> rawQuoted.substringBefore("@")
        rawQuoted.isNotBlank() -> rawQuoted
        else -> appString(R.string.chat_quoted_message)
    }
    val qPrimary = if (hideContactNames && rawQPrimary != com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)) appString(R.string.chat_member) else rawQPrimary
    val qPhone = if (hideContactNames) "" else quotedDisplay?.secondaryPhone.orEmpty()
    val qAccent = when {
        isChannel || qPrimary == com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you) -> colors.brightGreen
        else -> WuppChatColors.SenderNames[abs((quotedDisplay?.keyForColor ?: rawQuoted).hashCode()) % 4]
    }
    // Type from the stored quoted message, else from the reply itself (#481).
    val qTypeUpper = QuotedPreview.type(quotedMsgType, msg.quotedType, msg.quotedBody)
    val qIsVisualMedia = qTypeUpper == "IMAGE" || qTypeUpper == "VIDEO" || qTypeUpper == "GIF" || qTypeUpper == "STICKER"
    val hasQuotedThumb = !quotedIsViewOnce && !quotedMediaPath.isNullOrBlank() && qIsVisualMedia
    // Not downloaded (or not stored here): the small preview that came with it.
    val quotedPreviewId = msg.quotedId?.trim().orEmpty()
    val usePreviewThumb = !hasQuotedThumb && !quotedIsViewOnce && qTypeUpper != "STICKER" && qIsVisualMedia
    val quotedThumbContext = LocalContext.current
    val quotedThumbBmp by produceState<ImageBitmap?>(
        initialValue = when {
            hasQuotedThumb -> cachedQuotedThumbnailBitmap(quotedMediaPath, qTypeUpper == "VIDEO")
            usePreviewThumb -> MediaThumbs.cachedSharp(quotedPreviewId)
            else -> null
        },
        quotedMediaPath,
        qTypeUpper,
        quotedIsViewOnce,
        quotedPreviewId
    ) {
        value = when {
            hasQuotedThumb -> withContext(Dispatchers.IO) {
                decodeQuotedThumbnailBitmap(quotedMediaPath, qTypeUpper == "VIDEO")
            }
            usePreviewThumb -> withContext(Dispatchers.IO) {
                MediaThumbs.loadSharp(quotedThumbContext, quotedPreviewId)
            }
            else -> null
        }
    }
    val durationSuffix = if (quotedDurationSec > 0) " (${formatVideoDuration(quotedDurationSec)})" else ""
    val mediaTypeFallback = when (qTypeUpper) {
        "IMAGE" -> appString(R.string.chat_photo)
        "VIDEO" -> appString(R.string.chat_video_2, durationSuffix)
        "PTT", "AUDIO" -> appString(R.string.chat_voice_message_2, durationSuffix)
        "DOCUMENT" -> appString(R.string.contact_info_document)
        "STICKER" -> appString(R.string.ui_chat_sticker)
        "GIF" -> "GIF"
        else -> ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(min = 148.dp)
            .padding(
                start = if (isMediaCard) 3.dp else 0.dp,
                end = if (isMediaCard) 3.dp else 0.dp,
                bottom = 5.dp
            )
            .height(IntrinsicSize.Min)
            .heightIn(min = 46.dp, max = 56.dp)
            .clip(RoundedCornerShape(WuppRadius.Small))
            .background(colors.quotedBg)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else {
                        val targetId = msg.quotedId?.trim().orEmpty()
                        if (targetId.isNotEmpty()) {
                            onClickQuoted(targetId)
                        }
                    }
                },
                onLongClick = onLongPress
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(qAccent)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.5.dp, vertical = 5.5.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = qPrimary,
                    color = qAccent,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.BodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (qPhone.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = qPhone,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Caption,
                        maxLines = 1
                    )
                }
            }
            // An old stored "Photo" placeholder shows as the translated label instead.
            val quotedText = QuotedPreview.text(msg.quotedBody, qTypeUpper)
            val resolvedQuotedBody = if (quotedMentionsCsv.isNotBlank() && mentionDisplayResolver != null) {
                resolveMentionsInText(quotedText, quotedMentionsCsv, mentionDisplayResolver)
            } else {
                quotedText
            }
            val displayQuotedText = resolvedQuotedBody.ifBlank {
                mediaTypeFallback.ifBlank { appString(R.string.chat_input_placeholder) }
            }
            val quotedTint = if (colors.isDark) WuppChatColors.QuoteTextDark else colors.textSecondary
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                when {
                    quotedIsViewOnce -> {
                        Icon(
                            painter = painterResource(R.drawable.ic_view_once),
                            contentDescription = null,
                            tint = quotedTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    qTypeUpper == "VIDEO" || qTypeUpper == "GIF" -> {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = quotedTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    qTypeUpper == "PTT" || qTypeUpper == "AUDIO" -> {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = quotedTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    qTypeUpper == "IMAGE" -> {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = quotedTint,
                            modifier = Modifier.size(13.5.dp)
                        )
                    }
                }
                Text(
                    text = displayQuotedText,
                    color = quotedTint,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 16.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (quotedThumbBmp != null) {
            Box(
                modifier = Modifier.size(50.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = quotedThumbBmp!!,
                    contentDescription = mediaTypeFallback.ifBlank { appString(R.string.chat_quoted_media) },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (qTypeUpper == "VIDEO") {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(WuppChatColors.QuotePlayDisc),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

/** A view-once photo, video or voice message that can be opened here. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.ViewOnceBody(
    msg: ChatMessage,
    effectiveOutgoing: Boolean,
    hasVaultFile: Boolean,
    isViewOnceOpened: Boolean,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean,
    onToggleSelect: () -> Unit,
    handleViewOnceTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val voLabel = when (msg.msgType.uppercase()) {
        "VIDEO" -> "Video"
        "PTT", "AUDIO" -> appString(R.string.full_screen_media_viewer_voice_message)
        "IMAGE" -> appString(R.string.chat_photo)
        else -> "View once"
    }
    val tintColor = when {
        isViewOnceOpened -> colors.textSecondary
        effectiveOutgoing -> colors.textPrimary
        else -> colors.brightGreen
    }
    val subLabel = when {
        hasVaultFile && isViewOnceOpened ->
            appString(R.string.view_once_marked_seen_tap_to_view)
        hasVaultFile && (msg.msgType == "PTT" || msg.msgType == "AUDIO") ->
            appString(R.string.chat_tap_to_play, formatVideoDuration(msg.durationSec))
        hasVaultFile -> appString(R.string.chat_saved_in_gallery_tap_to_view)
        isDownloadingMedia -> appString(R.string.document_message_card_downloading)
        !mediaDownloadError.isNullOrBlank() -> mediaDownloadError
        msg.durationSec > 0 -> appString(R.string.chat_tap_to_download, formatVideoDuration(msg.durationSec))
        else -> appString(R.string.contact_info_tap_to_download)
    }
    Row(
        modifier = Modifier
            .widthIn(min = 195.dp)
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) onToggleSelect() else handleViewOnceTap()
                },
                onLongClick = onLongPress
            )
            .padding(horizontal = 2.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tintColor.copy(alpha = 0.16f))
                .border(0.65.dp, tintColor.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isDownloadingMedia && !hasVaultFile) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = tintColor,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_view_once),
                    contentDescription = appString(R.string.chat_view_once, voLabel),
                    tint = tintColor,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = voLabel,
                color = tintColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.BodyLarge
            )
            Text(
                text = subLabel,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!hasVaultFile && !isDownloadingMedia) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = appString(R.string.chat_download_view_once),
                tint = tintColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
    Spacer(modifier = Modifier.height(3.dp))
    Row(modifier = Modifier.align(Alignment.End)) {
        MessageMetaCluster(
            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
            isEdited = msg.isEdited,
            isEphemeral = msg.isEphemeral,
            isDeleted = msg.isDeletedBySender,
            deletedAtMs = msg.deletedAt,
            isFromMe = msg.isFromMe,
            deliveryStatus = msg.deliveryStatus,
            isPinned = msg.isPinned
        )
    }
}

/** A voice message or an audio file. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VoiceBody(
    msg: ChatMessage,
    isGroup: Boolean,
    senderDisplay: SenderDisplayInfo?,
    senderAvatarPath: String?,
    ownAvatarJid: String,
    ownAvatarPath: String?,
    ghostPlayedActive: Boolean,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean,
    hideProfilePictures: Boolean,
    onClickSenderAvatar: () -> Unit,
    onManualSendPlayedReceipt: () -> Unit,
    onAutoRequestDownload: () -> Unit,
    onRequestDownload: () -> Unit,
    onRequestTranscribe: (() -> Unit)?,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val hasAudioFile = remember(msg.localMediaPath) {
        !msg.localMediaPath.isNullOrBlank() &&
            File(msg.localMediaPath).let { it.exists() && it.length() > 0L }
    }
    val transcriptState by com.wa.beastclient.data.media.VoiceTranscriptionManager.state
        .collectAsStateWithLifecycle()
    LaunchedEffect(msg.id, hasAudioFile) {
        if (!hasAudioFile && !isDownloadingMedia && mediaDownloadError == null) {
            onAutoRequestDownload()
        }
    }
    Box {
        VoiceNoteBubble(
            msg = msg,
            ghostPlayedActive = ghostPlayedActive,
            onManualSendPlayedReceipt = onManualSendPlayedReceipt,
            onRequestDownload = onRequestDownload,
            isDownloadingMedia = isDownloadingMedia,
            mediaDownloadError = mediaDownloadError,
            avatarJid = when {
                msg.isFromMe -> ownAvatarJid
                isGroup -> msg.senderJid
                else -> msg.chatJid
            },
            avatarPath = if (msg.isFromMe) ownAvatarPath else senderAvatarPath,
            hideAvatar = hideProfilePictures,
            onClickAvatar = if (msg.isFromMe || isSelectionMode) null else onClickSenderAvatar,
            resolvedSenderLabel = senderDisplay?.primary,
            transcriptEnabled = transcriptState.isReady,
            isTranscribing = msg.id in transcriptState.activeMessageIds,
            transcriptError = transcriptState.failedMessageIds[msg.id],
            onRequestTranscribe = onRequestTranscribe
        )
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSelect,
                        onLongClick = onLongPress
                    )
            )
        }
    }
}

/** Photos and videos sent together, with their caption. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumBody(
    msg: ChatMessage,
    album: List<ChatMessage>,
    albumCaption: String,
    mentionDisplayResolver: ((String) -> String?)?,
    isSelectionMode: Boolean,
    isAlbumItemDownloading: (String) -> Boolean,
    onOpenAlbumItem: (ChatMessage) -> Unit,
    onDownloadAlbumItem: (ChatMessage, Boolean) -> Unit,
    onOpenAlbum: () -> Unit,
    onCancelAlbumItemUpload: (ChatMessage) -> Unit,
    onRetryAlbumItemUpload: (ChatMessage) -> Unit,
    onToggleSelect: () -> Unit,
    onLongPressAlbum: () -> Unit
) {
    Column {
        MediaAlbumGrid(
            items = album,
            newest = msg,
            isSelectionMode = isSelectionMode,
            isItemDownloading = isAlbumItemDownloading,
            onOpenItem = onOpenAlbumItem,
            onDownloadItem = onDownloadAlbumItem,
            onOpenAlbum = onOpenAlbum,
            onToggleSelect = onToggleSelect,
            onLongPress = onLongPressAlbum,
            showTime = albumCaption.isBlank(),
            onCancelItemUpload = onCancelAlbumItemUpload,
            onRetryItemUpload = onRetryAlbumItemUpload
        )
        // The caption goes under the whole album, with the time, like WhatsApp (#622).
        if (albumCaption.isNotBlank()) {
            Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                InlineTimestampMessage(
                    // The caption may come from another photo in the album: only load more text when it's this one's.
                    msg = msg.displayCopy(
                        body = albumCaption,
                        isBodyCut = msg.isBodyCut && msg.body == albumCaption
                    ),
                    mentionDisplayResolver = mentionDisplayResolver
                )
            }
        }
    }
}

/** One photo, video or GIF, with its caption. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PhotoOrVideoBody(
    msg: ChatMessage,
    isChannel: Boolean,
    isBareMedia: Boolean,
    outlineBubbles: Boolean,
    mentionDisplayResolver: ((String) -> String?)?,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean,
    onAutoRequestDownload: () -> Unit,
    onRequestDownload: () -> Unit,
    onOpenMedia: () -> Unit,
    onCancelUpload: () -> Unit,
    onRetryUpload: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val localFile = remember(msg.localMediaPath) {
        msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
            File(p).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val isImageGif = msg.mimeType.equals("image/gif", ignoreCase = true) ||
        localFile?.extension.equals("gif", ignoreCase = true) == true
    val isVideo = !isImageGif && (
        msg.msgType == "VIDEO" ||
            msg.msgType == "GIF" ||
            msg.mimeType.startsWith("video/", ignoreCase = true)
        )
    val isPureVideo = msg.msgType == "VIDEO" ||
        (msg.mimeType.startsWith("video/", ignoreCase = true) && msg.msgType != "GIF")
    // Part A6.5: your own photo or video on its way up, or not sent.
    val showUploadState = msg.isFromMe && !isSelectionMode &&
        (msg.deliveryStatus == OutboxStatus.PENDING || msg.deliveryStatus == OutboxStatus.FAILED)
    // Cached previews show at once and at their real size when a bubble scrolls
    // back in; before, every bubble re-decoded its photo (or re-extracted a video
    // frame) each time it appeared, and jumped in size when that finished.
    val previewKey = if (localFile != null && !isImageGif) {
        mediaPreviewCacheKey(localFile.absolutePath, isVideo)
    } else {
        null
    }
    val mediaScreenSettled = LocalScreenSettled.current
    val previewMeta by produceState(
        initialValue = previewKey?.let { MediaPreviewCache.get(it) },
        key1 = localFile?.absolutePath,
        key2 = isVideo,
        key3 = isImageGif
    ) {
        value = if (localFile == null || isImageGif || previewKey == null) {
            null
        } else {
            MediaPreviewCache.get(previewKey) ?: run {
                // A photo that isn't cached yet decodes after the chat has slid in,
                // so the slide doesn't stutter. Its box already has the right size.
                awaitScreenSettled(mediaScreenSettled)
                withContext(Dispatchers.IO) {
                    loadMediaPreviewMeta(localFile.absolutePath, isVideo)
                }
            }
        }
    }
    LaunchedEffect(msg.id, localFile != null) {
        // Never auto-request full VIDEO on scroll so large videos never auto-download
        if (localFile == null && !isPureVideo && !isDownloadingMedia && mediaDownloadError == null) {
            onAutoRequestDownload()
        }
    }
    val loadedBmp = previewMeta?.bitmap
    // The small preview that came with the message, softly blurred, shown until the
    // real picture is here: before download, and while a downloaded one decodes (#481).
    val thumbContext = LocalContext.current
    val needsPreviewThumb = loadedBmp == null && !(localFile != null && isImageGif)
    val previewThumb by produceState(
        initialValue = if (needsPreviewThumb) MediaThumbs.cachedBlurred(msg.id) else null,
        msg.id,
        needsPreviewThumb
    ) {
        if (needsPreviewThumb && value == null) {
            value = withContext(Dispatchers.IO) { MediaThumbs.loadBlurred(thumbContext, msg.id) }
        }
    }
    val origW = previewMeta?.origWidth?.takeIf { it > 0 } ?: (loadedBmp?.width ?: 0)
    val origH = previewMeta?.origHeight?.takeIf { it > 0 } ?: (loadedBmp?.height ?: 0)
    // Shape for the box, best first: the decoded file, the size the sender
    // reported, then the embedded preview (same shape, just tiny). The last one
    // covers messages that came without a size, so their box doesn't jump (A6.1).
    val (shapeW, shapeH) = inlineMediaShape(
        decodedW = origW, decodedH = origH,
        reportedW = msg.mediaWidth, reportedH = msg.mediaHeight,
        thumbW = previewThumb?.width ?: 0, thumbH = previewThumb?.height ?: 0
    )
    val mediaRatio = if (shapeW > 0 && shapeH > 0) {
        (shapeW.toFloat() / shapeH.toFloat()).coerceIn(0.45f, 2.2f)
    } else {
        null
    }
    // Official WhatsApp HD thresholds: videos >= 720p, photos >= 2000px longest side
    // Also "HD" when WhatsApp sent an HD copy (hidden as a duplicate, #412), and judged from the
    // size the sender reported, so the badge shows before download too.
    val hdCheckW = if (origW > 0 && origH > 0) origW else msg.mediaWidth
    val hdCheckH = if (origW > 0 && origH > 0) origH else msg.mediaHeight
    val isHdMedia = (msg.hasHdCopy && !isImageGif) || if (hdCheckW > 0 && hdCheckH > 0) {
        val minSide = minOf(hdCheckW, hdCheckH)
        val maxSide = maxOf(hdCheckW, hdCheckH)
        if (isPureVideo) (minSide >= 720 || maxSide >= 1280)
        else if (!isVideo && !isImageGif) maxSide >= 2000
        else false
    } else {
        false
    }
    // Real shape inside a max box: uses the decoded file when we have it, else the
    // size the sender reported, so the bubble is right before download and doesn't jump.
    val mediaScreenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val (mediaWidthDp, mediaHeightDp) = if (isChannel) {
        null to (mediaRatio?.let { (340f / it).coerceIn(170f, 340f).dp } ?: 220.dp)
    } else {
        val fitted = MediaBubbleSizing.fit(
            mediaWidth = shapeW,
            mediaHeight = shapeH,
            maxWidthDp = MediaBubbleSizing.maxWidthFor(mediaScreenWidthDp)
        )
        fitted.widthDp.dp to fitted.heightDp.dp
    }
    // Image corners follow the bubble: inset by the thin edge, or flush when the
    // outline style draws no frame around a bare photo.
    val bubbleRadiusDp = LocalWuppBubbleRadiusDp.current.toFloat()
    val mediaCornerRadius = when {
        isChannel -> WuppRadius.Medium
        outlineBubbles && isBareMedia -> bubbleRadiusDp.dp
        else -> (bubbleRadiusDp - 3f).coerceAtLeast(4f).dp
    }
    val mediaBoxSizeMod = if (mediaWidthDp != null) {
        Modifier.width(mediaWidthDp).height(mediaHeightDp)
    } else {
        Modifier.fillMaxWidth().height(mediaHeightDp)
    }
    Box(
        modifier = mediaBoxSizeMod
            // So the full-screen viewer can grow out of this bubble.
            .trackMediaOrigin(msg.id)
            .clip(RoundedCornerShape(mediaCornerRadius))
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else if (localFile != null) {
                        onOpenMedia()
                    } else {
                        onRequestDownload()
                    }
                },
                onLongClick = onLongPress
            )
    ) {
        if (localFile != null) {
            if (isImageGif) {
                coil3.compose.AsyncImage(
                    model = localFile,
                    contentDescription = msg.body.ifBlank { "GIF" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (loadedBmp != null) {
                // The real picture fades in over the blurred preview, like
                // WhatsApp. One already in memory (scrolling back) shows at once.
                val sharpAlpha = remember(msg.id) {
                    androidx.compose.animation.core.Animatable(if (previewThumb == null) 1f else 0f)
                }
                LaunchedEffect(msg.id) {
                    sharpAlpha.animateTo(
                        1f,
                        tween(durationMillis = WuppMotion.MEDIUM_MS, easing = WuppMotion.StandardEasing)
                    )
                }
                if (sharpAlpha.value < 1f) {
                    previewThumb?.let { thumb ->
                        Image(
                            bitmap = thumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Image(
                    bitmap = loadedBmp,
                    contentDescription = msg.body,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = sharpAlpha.value }
                )
            } else if (previewThumb != null) {
                Image(
                    bitmap = previewThumb!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                WuppChatColors.PhotoWaiting
                            )
                        )
                )
            }
            val isGif = isVideo && !isPureVideo
            if (isGif && !showUploadState) {
                InlineGif(
                    file = localFile,
                    canReplay = !isSelectionMode,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Soft bottom gradient scrim for legible HD badge, duration, and timestamp
            if (isVideo || isHdMedia || msg.body.isBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        )
                )
            }
            if (isPureVideo && !showUploadState) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.50f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = appString(R.string.chat_play_video),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            if (isHdMedia || (isPureVideo && msg.durationSec > 0)) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isHdMedia) {
                        HdMediaBadge()
                    }
                    if (isPureVideo && msg.durationSec > 0) {
                        Text(
                            text = formatVideoDuration(msg.durationSec),
                            color = Color.White,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            val thumb = previewThumb
            val sizeLabel = formatMediaSizeLabel(msg.fileSize)
            val typeLabel = if (isVideo) appString(R.string.chat_video_2, "") else appString(R.string.chat_photo)
            val stateLabel = when {
                isDownloadingMedia -> if (sizeLabel.isNotBlank()) appString(R.string.chat_downloading, sizeLabel) else appString(R.string.document_message_card_downloading)
                mediaDownloadError != null -> appString(R.string.chat_tap_to_retry, sizeLabel)
                else -> typeLabel + sizeLabel
            }
            val showRetryColor = mediaDownloadError != null && !isDownloadingMedia
            val downloadIcon = if (isVideo || msg.fileSize > 0) Icons.Rounded.Download else Icons.Rounded.Image
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.quotedBg),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    // Blurred preview with a compact download pill on top (#481).
                    Image(
                        bitmap = thumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.10f))
                    )
                    val pillLabel = when {
                        isDownloadingMedia || mediaDownloadError != null -> stateLabel
                        sizeLabel.isNotBlank() -> sizeLabel.removePrefix(" · ")
                        else -> typeLabel
                    }
                    if (!showUploadState) Row(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f))
                            .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isDownloadingMedia) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = downloadIcon,
                                contentDescription = appString(R.string.chat_doc_download, msg.msgType),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = pillLabel,
                            color = if (showRetryColor) WuppChatColors.Retry else Color.White,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (!showUploadState) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(WuppChatColors.PhotoDisc),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDownloadingMedia) {
                                CircularProgressIndicator(
                                    color = colors.accentGreen,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(
                                    imageVector = downloadIcon,
                                    contentDescription = appString(R.string.chat_doc_download, msg.msgType),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Text(
                            text = stateLabel,
                            color = if (showRetryColor) WuppChatColors.Retry else colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall
                        )
                    }
                }
                if (isVideo && msg.durationSec > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = 7.dp)
                    ) {
                        Text(
                            text = formatVideoDuration(msg.durationSec),
                            color = Color.White,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
        if (msg.body.isBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = 6.dp)
            ) {
                MessageMetaCluster(
                    timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                    isEdited = msg.isEdited,
                    isEphemeral = msg.isEphemeral,
                    isDeleted = msg.isDeletedBySender,
                    deletedAtMs = msg.deletedAt,
                    isFromMe = msg.isFromMe,
                    deliveryStatus = msg.deliveryStatus,
                    tintOverride = Color.White.copy(alpha = 0.94f),
                    isPinned = msg.isPinned,
                    compact = true
                )
            }
        }
        if (showUploadState) {
            UploadStateOverlay(
                messageId = msg.id,
                notSent = msg.deliveryStatus == OutboxStatus.FAILED,
                onCancel = onCancelUpload,
                onRetry = onRetryUpload,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
    if (msg.body.isNotBlank()) {
        Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
            InlineTimestampMessage(
                msg = msg,
                mentionDisplayResolver = mentionDisplayResolver
            )
        }
    }
}

/** A poll with its live votes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.PollBody(
    msg: ChatMessage,
    effectiveOutgoing: Boolean,
    isSelectionMode: Boolean,
    pollVoterName: (com.wa.beastclient.data.db.PollVoteEntity) -> String,
    onPollVote: ((List<String>) -> Unit)?,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val context = LocalContext.current
    val pollDao = remember { com.wa.beastclient.data.db.WaUiDatabase.getInstance(context).waDao() }
    val poll by remember(msg.id) { pollDao.observePoll(msg.id) }.collectAsStateWithLifecycle(initialValue = null)
    val pollVotes by remember(msg.id) { pollDao.observePollVotes(msg.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
    Box {
        com.wa.beastclient.ui.components.PollMessageCard(
            question = msg.body,
            poll = poll,
            votes = pollVotes,
            isFromMe = effectiveOutgoing,
            canVote = onPollVote != null && !isSelectionMode && poll != null,
            voterName = pollVoterName,
            onVote = { picked -> onPollVote?.invoke(picked) },
            onLongClick = onLongPress,
            onBlockedTap = { if (isSelectionMode) onToggleSelect() }
        )
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSelect,
                        onLongClick = onLongPress
                    )
            )
        }
    }
    Row(
        modifier = Modifier
            .align(Alignment.End)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        MessageMetaCluster(
            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
            isEdited = msg.isEdited,
            isEphemeral = msg.isEphemeral,
            isDeleted = msg.isDeletedBySender,
            deletedAtMs = msg.deletedAt,
            isFromMe = msg.isFromMe,
            deliveryStatus = msg.deliveryStatus,
            isPinned = msg.isPinned
        )
    }
}

/** A business message with buttons, a list or cards. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BusinessBody(
    msg: ChatMessage,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean,
    onAutoRequestDownload: () -> Unit,
    onRequestDownload: () -> Unit,
    onOpenMedia: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val card = remember(msg.interactiveJson, msg.body) {
        com.wa.beastclient.ui.components.parseInteractiveCard(msg.interactiveJson)
            ?: com.wa.beastclient.ui.components.InteractiveCard(body = msg.body)
    }
    com.wa.beastclient.ui.components.InteractiveMessageCard(
        msg = msg,
        card = card,
        isSelectionMode = isSelectionMode,
        isDownloading = isDownloadingMedia,
        downloadError = mediaDownloadError,
        onRequestDownload = onRequestDownload,
        onAutoRequestDownload = onAutoRequestDownload,
        onOpenPicture = onOpenMedia,
        onToggleSelect = onToggleSelect,
        onLongClick = onLongPress,
        metaCluster = {
            MessageMetaCluster(
                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                isEdited = msg.isEdited,
                isEphemeral = msg.isEphemeral,
                isDeleted = msg.isDeletedBySender,
                deletedAtMs = msg.deletedAt,
                isFromMe = msg.isFromMe,
                deliveryStatus = msg.deliveryStatus,
                isPinned = msg.isPinned
            )
        }
    )
}

/** A shared contact. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.ContactBody(
    msg: ChatMessage,
    isSelectionMode: Boolean,
    onNavigateToChat: (String) -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    Box {
        ContactMessageCard(
            msg = msg,
            colors = colors,
            onLongClick = onLongPress,
            onMessageClick = { phone ->
                if (isSelectionMode) {
                    onToggleSelect()
                } else {
                    val digits = phone.filter { it.isDigit() }
                    if (digits.isNotBlank()) {
                        val targetJid = "$digits@s.whatsapp.net"
                        onNavigateToChat(targetJid)
                    }
                }
            }
        )
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSelect,
                        onLongClick = onLongPress
                    )
            )
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier
            .align(Alignment.End)
            .padding(horizontal = 4.dp)
    ) {
        MessageMetaCluster(
            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
            isEdited = msg.isEdited,
            isEphemeral = msg.isEphemeral,
            isDeleted = msg.isDeletedBySender,
            deletedAtMs = msg.deletedAt,
            isFromMe = msg.isFromMe,
            deliveryStatus = msg.deliveryStatus,
            isPinned = msg.isPinned
        )
    }
}

/** A file: PDF, Office, archive and so on. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.DocumentBody(
    msg: ChatMessage,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean,
    onAutoRequestDownload: () -> Unit,
    onRequestDownload: () -> Unit,
    onOpenDocument: () -> Unit,
    onSaveDocument: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val localDocFile = remember(msg.localMediaPath) {
        msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
            File(p).takeIf { it.exists() && it.length() > 0L }
        }
    }
    LaunchedEffect(msg.id, localDocFile != null) {
        if (localDocFile == null && !isDownloadingMedia && mediaDownloadError == null) {
            onAutoRequestDownload()
        }
    }
    DocumentMessageCard(
        msg = msg,
        localFile = localDocFile,
        colors = colors,
        isDownloading = isDownloadingMedia,
        errorMsg = mediaDownloadError,
        onClick = {
            if (isSelectionMode) onToggleSelect()
            else if (localDocFile != null) onOpenDocument()
            else onRequestDownload()
        },
        onLongClick = onLongPress,
        onSaveToDownloads = if (localDocFile != null && !isSelectionMode) onSaveDocument else null
    )
    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier
            .align(Alignment.End)
            .padding(horizontal = 4.dp)
    ) {
        MessageMetaCluster(
            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
            isEdited = msg.isEdited,
            isEphemeral = msg.isEphemeral,
            isDeleted = msg.isDeletedBySender,
            deletedAtMs = msg.deletedAt,
            isFromMe = msg.isFromMe,
            deliveryStatus = msg.deliveryStatus,
            isPinned = msg.isPinned
        )
    }
}

/** Stands in for a message that couldn't be decrypted yet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.WaitingBody(
    msg: ChatMessage
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    Row(
        modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = msg.body.ifBlank { appString(R.string.chat_waiting_for_this_message_this_may) },
            color = colors.textSecondary,
            fontStyle = FontStyle.Italic,
            fontSize = WuppTextSize.Body,
            lineHeight = 18.sp
        )
    }
    Spacer(modifier = Modifier.height(3.dp))
    Row(modifier = Modifier.align(Alignment.End)) {
        MessageMetaCluster(
            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
            isEdited = false,
            isEphemeral = msg.isEphemeral,
            isDeleted = msg.isDeletedBySender,
            deletedAtMs = msg.deletedAt,
            isFromMe = msg.isFromMe,
            deliveryStatus = msg.deliveryStatus,
            isPinned = msg.isPinned
        )
    }
}

/** The reactions, overlapping the bottom of the bubble. A tap shows who reacted. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReactionPill(
    resolvedReactionText: String,
    isSelectionMode: Boolean,
    onClickReaction: (() -> Unit)?
) {
    val colors = LocalWaColors.current
    val reactInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .offset(y = (-6).dp)
            .padding(horizontal = 8.dp)
            .expressivePressScale(reactInteraction, pressedScale = 0.88f)
            .clip(CircleShape)
            .background(if (colors.isDark) WuppChatColors.ReactionPillDark else colors.elevatedBar)
            .border(1.4.dp, colors.chatCanvas, CircleShape)
            .then(
                if (onClickReaction != null && !isSelectionMode) {
                    Modifier.clickable(
                        interactionSource = reactInteraction,
                        indication = null,
                        onClick = onClickReaction
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = resolvedReactionText,
            color = colors.textPrimary,
            fontSize = WuppTextSize.BodyLarge
        )
    }
}

/** The round forward button beside a photo or video. */
@Composable
internal fun QuickForwardButton(onQuickForward: () -> Unit, modifier: Modifier) {
    val colors = LocalWaColors.current
    Box(
        modifier = modifier
            .size(QUICK_FORWARD_BUTTON_DP.dp)
            .clip(CircleShape)
            .background(if (colors.isDark) WuppChatColors.ForwardButtonDark else WuppChatColors.ForwardButtonLight)
            .clickable(onClick = onQuickForward),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Forward,
            contentDescription = appString(R.string.chat_forward_media),
            tint = if (colors.isDark) Color.White else colors.textPrimary,
            modifier = Modifier.size(21.dp)
        )
    }
}
