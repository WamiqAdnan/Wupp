package com.wa.beastclient.ui.components


import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

internal fun isHiddenPeekPlaceholder(msg: ChatMessage): Boolean =
    msg.msgType == "UNKNOWN" &&
        msg.body.isBlank() &&
        msg.localMediaPath.isNullOrBlank() &&
        !msg.isViewOnce &&
        !msg.isDeletedBySender

/**
 * Converts DAO descending messages into chronological order for the peek timeline,
 * dropping invisible protocol placeholder rows.
 */
internal fun orderMessagesForPeek(
    messagesDescending: List<ChatMessage>,
    maxMessages: Int = 20
): List<ChatMessage> = messagesDescending
    .asSequence()
    .filterNot(::isHiddenPeekPlaceholder)
    .take(maxMessages.coerceAtLeast(0))
    .toList()
    .asReversed()

/**
 * Resolves a concise display label for incoming group messages inside the peek preview.
 */
internal fun resolvePeekSenderLabel(
    msg: ChatMessage,
    isGroupChat: Boolean,
    participantMeta: Map<String, com.wa.beastclient.ui.ResolvedParticipantUi> = emptyMap(),
    chatsByJid: Map<String, ChatEntity> = emptyMap(),
    contactsByJid: Map<String, com.wa.beastclient.data.db.ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn
): String? {
    if (msg.isFromMe || !isGroupChat) return null
    val cleanJid = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(msg.senderJid)
    if (msg.senderName.isNotBlank() &&
        com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.isUsableDisplayName(msg.senderName, cleanJid)
    ) {
        return msg.senderName.trim()
    }
    if (participantMeta.isNotEmpty() || chatsByJid.isNotEmpty() || contactsByJid.isNotEmpty() || cleanJid.endsWith("@lid", ignoreCase = true)) {
        val resolved = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
            rawJidOrText = cleanJid,
            explicitName = msg.senderName,
            isSelf = false,
            participantMeta = participantMeta,
            chatsByJid = chatsByJid,
            contactsByJid = contactsByJid,
            lidToPn = lidToPn,
            prefixPushWithTilde = false
        ).primary
        if (resolved.isNotBlank()) return resolved
        return com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
            jid = cleanJid,
            explicitName = msg.senderName,
            chatsByJid = chatsByJid,
            contactsByJid = contactsByJid,
            lidToPn = lidToPn
        ).takeIf { it.isNotBlank() }
    }
    return cleanJid.substringBefore("@").takeIf { it.isNotBlank() }
}

/**
 * Resolves consistent display text for a message inside the peek popup.
 */
internal fun resolvePeekMessageText(msg: ChatMessage): String =
    WaDao.previewTextFor(msg).trim()

private fun decodePeekThumbnail(path: String?): ImageBitmap? {
    val file = path?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    val targetPx = 420
    while (bounds.outWidth / sampleSize > targetPx || bounds.outHeight / sampleSize > targetPx) {
        sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.asImageBitmap()
}

/** How tall the preview stays while "More" is open; the menu scrolls if that leaves it short of room. */
private val PEEK_CARD_MIN_HEIGHT = 190.dp

/**
 * A chat's last messages with its long-press menu under them, opened by holding a chat row.
 * Reads only local messages and never sends read receipts or presence updates.
 */
@Composable
internal fun AnimatedVisibilityScope.ChatPeekPopupOverlay(
    chat: ChatEntity,
    recentMessagesDescending: List<ChatMessage>,
    showSeconds: Boolean,
    backdropState: WuppBackdropState?,
    classicMode: Boolean = LocalWuppClassicUi.current,
    contactsByJid: Map<String, com.wa.beastclient.data.db.ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = emptyMap(),
    onDismiss: () -> Unit,
    onOpenChat: () -> Unit,
    onAction: (ChatContextMenuAction) -> Unit
) {
    val colors = LocalWaColors.current
    val reducedMotion = rememberReducedMotion()
    val timeline = remember(recentMessagesDescending) {
        orderMessagesForPeek(recentMessagesDescending, maxMessages = 20)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = resolvePopupScrimAlpha(colors.isDark)))
            // Not clickable(): that is a button to screen readers, and it would swallow everything in it.
            .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        val gap = 8.dp
        val maxMenuHeight = maxOf(maxHeight - PEEK_CARD_MIN_HEIGHT - gap, maxHeight / 2)
        // The menu grows out of the corner it hangs from, like the message menu does.
        val menuOrigin = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 0.85f else 0.15f, 0f)

        Column(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            ChatPeekPreviewCard(
                chat = chat,
                messages = timeline,
                showSeconds = showSeconds,
                backdropState = backdropState,
                classicMode = classicMode,
                contactsByJid = contactsByJid,
                lidToPn = lidToPn,
                onOpenChat = onOpenChat,
                modifier = popupPart(TransformOrigin.Center, reducedMotion)
                    .fillMaxWidth()
                    .heightIn(min = PEEK_CARD_MIN_HEIGHT, max = 360.dp)
                    .weight(1f, fill = false)
            )

            ChatContextMenuCard(
                chat = chat,
                maxHeight = maxMenuHeight,
                backdropState = backdropState,
                classicMode = classicMode,
                canSelect = true,
                onAction = { action ->
                    onDismiss()
                    onAction(action)
                },
                modifier = popupPart(menuOrigin, reducedMotion)
            )
        }
    }
}

/** Comes and goes like the message menu. A tap between its buttons does nothing; one beside it closes the preview. */
private fun AnimatedVisibilityScope.popupPart(origin: TransformOrigin, reducedMotion: Boolean): Modifier =
    Modifier
        .animateEnterExit(
            enter = WuppMotion.growFromOriginEnter(origin, reducedMotion = reducedMotion),
            exit = WuppMotion.shrinkToOriginExit(origin, reducedMotion = reducedMotion)
        )
        .pointerInput(Unit) { detectTapGestures {} }

@Composable
private fun ChatPeekPreviewCard(
    chat: ChatEntity,
    messages: List<ChatMessage>,
    showSeconds: Boolean,
    backdropState: WuppBackdropState?,
    classicMode: Boolean,
    contactsByJid: Map<String, com.wa.beastclient.data.db.ContactEntity>,
    lidToPn: Map<String, String>,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val shape = RoundedCornerShape(WuppRadius.XXLarge)
    val rimColor = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.72f)
    val listState = rememberLazyListState()

    LaunchedEffect(chat.jid, messages.size) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    // Typing and online come from memory, not the chat row (Part A3.6).
    val presence by rememberChatPresence(chat.jid, chat.isGroup)
    val subtitle = when {
        // Typing state is stored as "typing..." / "recording audio..."; show it in the app's language.
        presence.typing.isNotBlank() -> typingStatusLabel(presence.typing, presence.typingSender)
        presence.isOnline -> stringResource(R.string.chat_status_online)
        chat.isGroup -> stringResource(R.string.chat_peek_group_badge)
        else -> ""
    }

    Column(
        modifier = modifier
            .shadow(elevation = 22.dp, shape = shape, clip = false)
            .clip(shape)
            .background(colors.chatCanvas.copy(alpha = if (classicMode) 1f else 0.96f))
            .border(width = 1.dp, color = rimColor, shape = shape)
    ) {
        WuppGlassContainer(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenChat),
            colors = colors,
            shape = RoundedCornerShape(topStart = WuppRadius.XXLarge, topEnd = WuppRadius.XXLarge),
            elevation = 0.dp,
            backdropState = backdropState,
            blurRadius = 10.dp,
            refractionHeight = 10.dp,
            refractionAmount = 18.dp,
            classicMode = classicMode
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ContactAvatar(
                    jid = chat.jid,
                    avatarPath = chat.avatarPath,
                    isGroup = chat.isGroup,
                    size = 36.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    val chatTitle = remember(chat.jid, chat.name, chat.isGroup, contactsByJid, lidToPn) {
                        val cleanJid = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(chat.jid)
                        com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
                            jid = chat.jid,
                            explicitName = chat.name,
                            chatsByJid = mapOf(cleanJid to chat),
                            contactsByJid = contactsByJid,
                            lidToPn = lidToPn,
                            isGroup = chat.isGroup
                        )
                    }
                    Text(
                        text = chatTitle,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Title,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = if (presence.isOnline || presence.typing.isNotBlank()) colors.brightGreen else colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (chat.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.brightGreen)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chat.unreadCount.toString(),
                            color = WuppFixedColors.OnAccent,
                            fontSize = WuppTextSize.Caption,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(WuppRadius.Large))
                        .background(colors.pillActiveBg.copy(alpha = 0.85f))
                        .clickable(onClick = onOpenChat)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chat_peek_open),
                        color = colors.pillActiveText,
                        fontSize = WuppTextSize.Label,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.pillActiveText,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = colors.divider.copy(alpha = 0.6f))

        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clickable(onClick = onOpenChat),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.chat_no_messages),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            }
        } else {
            LazyColumn(
                state = listState,
                // Newest at the bottom, also while "More" makes the preview shorter.
                reverseLayout = true,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items = messages.asReversed(), key = { it.id }) { msg ->
                    ChatPeekMessageBubble(
                        msg = msg,
                        isGroupChat = chat.isGroup,
                        showSeconds = showSeconds,
                        contactsByJid = contactsByJid,
                        lidToPn = lidToPn,
                        onClick = onOpenChat
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatPeekMessageBubble(
    msg: ChatMessage,
    isGroupChat: Boolean,
    showSeconds: Boolean,
    contactsByJid: Map<String, com.wa.beastclient.data.db.ContactEntity>,
    lidToPn: Map<String, String>,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val bubbleShape = RoundedCornerShape(
        topStart = if (msg.isFromMe) WuppRadius.Large else WuppRadius.XSmall,
        topEnd = if (msg.isFromMe) WuppRadius.XSmall else WuppRadius.Large,
        bottomStart = WuppRadius.Large,
        bottomEnd = WuppRadius.Large
    )
    val bubbleColor = if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble
    val senderLabel = remember(msg.id, msg.senderName, msg.senderJid, msg.isFromMe, isGroupChat, contactsByJid, lidToPn) {
        resolvePeekSenderLabel(
            msg = msg,
            isGroupChat = isGroupChat,
            contactsByJid = contactsByJid,
            lidToPn = lidToPn
        )
    }
    val displayText = remember(
        msg.id,
        msg.body,
        msg.msgType,
        msg.isDeletedBySender,
        msg.isViewOnce,
        msg.viewOnceState,
        msg.durationSec,
        msg.localMediaPath
    ) {
        resolvePeekMessageText(msg)
    }
    val formattedBody = remember(displayText, colors.accentGreen, colors.quotedBg) {
        formatWhatsAppBody(displayText, linkColor = colors.accentGreen, codeBg = colors.quotedBg)
    }
    val shouldLoadImage = !msg.isViewOnce &&
        !msg.isDeletedBySender &&
        (msg.msgType == "IMAGE" || msg.msgType == "STICKER") &&
        !msg.localMediaPath.isNullOrBlank()
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, key1 = msg.id, key2 = msg.localMediaPath, key3 = shouldLoadImage) {
        value = if (shouldLoadImage) {
            withContext(Dispatchers.IO) { decodePeekThumbnail(msg.localMediaPath) }
        } else {
            null
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.isFromMe) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 276.dp)
                .clip(bubbleShape)
                .background(bubbleColor)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (!senderLabel.isNullOrBlank()) {
                Text(
                    text = senderLabel,
                    color = colors.brightGreen,
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // A reply to a photo, voice note... without a caption shows a translated label (#481).
            val quotedType = if (msg.quotedId.isNullOrBlank()) "" else QuotedPreview.type(null, msg.quotedType, msg.quotedBody)
            val quoted = QuotedPreview.text(msg.quotedBody, quotedType).ifBlank {
                QuotedPreview.labelRes(quotedType)?.let { stringResource(it) }.orEmpty()
            }
            if (quoted.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Small))
                        .background(colors.quotedBg)
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(18.dp)
                            .background(colors.brightGreen, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = quoted,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            thumbnail?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = msg.msgType,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 128.dp)
                        .clip(RoundedCornerShape(WuppRadius.Small))
                )
            }

            if (msg.isDeletedBySender) {
                DeletedTimestampBadge(
                    deletedAtMs = msg.deletedAt,
                    fallbackTimestampMs = msg.timestamp,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            if (displayText.isNotBlank() && !(thumbnail != null && msg.body.isBlank())) {
                val peekLinkLayout = remember { arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(1) }
                Text(
                    text = formattedBody,
                    color = if (msg.isDeletedBySender) colors.antiDeleteRed else colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    lineHeight = 18.sp,
                    fontStyle = if (msg.isDeletedBySender) FontStyle.Italic else FontStyle.Normal,
                    onTextLayout = { peekLinkLayout[0] = it },
                    modifier = Modifier.messageLinks(text = formattedBody, layout = { peekLinkLayout[0] })
                )
            }

            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (msg.reactionSummary.isNotBlank()) {
                    Text(
                        text = msg.reactionSummary,
                        fontSize = WuppTextSize.Caption,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.quotedBg)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                if (msg.isEdited) {
                    Text(
                        text = stringResource(R.string.ui_chat_peek_popup_edited),
                        fontSize = WuppTextSize.Micro,
                        color = colors.textSecondary
                    )
                }
                Text(
                    text = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current),
                    fontSize = WuppTextSize.Micro,
                    color = colors.textSecondary
                )
                if (msg.isFromMe) {
                    DeliveryTickIcon(status = msg.deliveryStatus, mutedColor = colors.textSecondary)
                }
            }
        }
    }
}

internal enum class ChatLongPressBehavior {
    PREVIEW,
    SELECT
}

internal fun resolveChatLongPressBehavior(
    chatPreviewOnLongPress: Boolean,
    hasAnySelection: Boolean
): ChatLongPressBehavior =
    if (chatPreviewOnLongPress && !hasAnySelection) {
        ChatLongPressBehavior.PREVIEW
    } else {
        ChatLongPressBehavior.SELECT
    }
