package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PushPin
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult

import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppChatFontScale
import com.wa.beastclient.ui.theme.LocalWuppChatTextDirection
import com.wa.beastclient.ui.theme.LocalWuppEmojiFontFamily
import com.wa.beastclient.domain.stealth.ChatTextDirection
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource

/** A message that couldn't be sent (same red as the call screen's hang-up). */
internal val NotSentRed = WuppFixedColors.Danger

private const val DELETED_MARK_FADE_MS = 220

fun formatDeletedLabel(
    deletedAtMs: Long,
    fallbackTimestampMs: Long,
    includeSeconds: Boolean,
    use24Hour: Boolean
): String {
    val effectiveMs = deletedAtMs.takeIf { it > 0L } ?: fallbackTimestampMs
    val clock = formatMessageClock(effectiveMs, includeSeconds = includeSeconds, use24Hour = use24Hour)
    return if (clock.isNotBlank()) appString(R.string.inline_timestamp_message_deleted, clock) else appString(R.string.message_history_deleted)
}

@Composable
fun DeletedTimestampBadge(
    deletedAtMs: Long,
    fallbackTimestampMs: Long,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    Row(
        modifier = modifier
            .background(colors.antiDeleteRed.copy(alpha = 0.16f), RoundedCornerShape(WuppRadius.Small))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_delete_sweep),
            contentDescription = appString(R.string.inline_timestamp_message_anti_deleted),
            tint = colors.antiDeleteRed,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = formatDeletedLabel(
                deletedAtMs = deletedAtMs,
                fallbackTimestampMs = fallbackTimestampMs,
                includeSeconds = showSeconds,
                use24Hour = use24Hour
            ),
            color = colors.antiDeleteRed,
            fontSize = WuppTextSize.Caption,
            fontWeight = FontWeight.SemiBold,
            fontFamily = mono,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * WhatsApp-accurate message body layout that inspects TextLayoutResult.getLineRight(lastLine)
 * to tuck the timestamp, Edited label, and vector delivery ticks cleanly into the final line.
 * Messages kept by anti-delete show their original content with a small red mark by the time.
 */
/**
 * Collapsing of long texts with "Read more" (#473). Given only inside the chat list; elsewhere
 * (message info, previews) texts show whole. Each tap opens the next part of a very long
 * message, like WhatsApp (#581).
 */
@androidx.compose.runtime.Stable
class ReadMoreState(
    /** How many times "Read more" was tapped on this message. */
    val openedSteps: (messageId: String) -> Int,
    val expand: (messageId: String) -> Unit,
    val canCollapse: (ChatMessage) -> Boolean
)

val LocalReadMore = androidx.compose.runtime.staticCompositionLocalOf<ReadMoreState?> { null }

/**
 * Loads the whole text of a message by id (Part A3.4). Chat rows carry only the start of very long
 * texts; a bubble asks for the rest once the reader opens past that start.
 */
val LocalFullMessageText = androidx.compose.runtime.staticCompositionLocalOf<(suspend (messageId: String) -> String?)?> { null }

/** A long text first shows about this many characters, then "Read more". */
internal const val READ_MORE_CHARS = 450

/** ...or this many lines, whichever comes first (#558, #581). */
internal const val READ_MORE_LINES = 10

/** Each "Read more" opens about this many more characters... */
internal const val READ_MORE_STEP_CHARS = 2500

/** ...or this many more lines, whichever comes first. */
internal const val READ_MORE_STEP_LINES = 60

/** Only collapse when it hides a real amount of text: this many characters... */
private const val READ_MORE_MIN_HIDDEN = 120

/** ...or this many lines. */
private const val READ_MORE_MIN_HIDDEN_LINES = 3

/** Marks the "Read more" span among a message's links. */
internal const val READ_MORE_LINK = "wupp:read_more"

/**
 * The start of [text] to show before "Read more" after it was tapped [openedSteps] times, or
 * null when the rest is short enough to show whole. The first part is about [READ_MORE_CHARS]
 * characters or [READ_MORE_LINES] lines; each tap opens about [READ_MORE_STEP_CHARS] characters
 * or [READ_MORE_STEP_LINES] lines more. It cuts at a line end or a space, never inside an emoji.
 */
internal fun readMoreCut(text: String, openedSteps: Int = 0): String? {
    val step = openedSteps.coerceAtLeast(0)
    val charLimit = READ_MORE_CHARS + step * READ_MORE_STEP_CHARS
    val lineLimit = READ_MORE_LINES + step * READ_MORE_STEP_LINES
    var cut = text.length
    var breaks = 0
    for (i in text.indices) {
        if (text[i] != '\n') continue
        breaks++
        if (breaks == lineLimit) {
            cut = i
            break
        }
    }
    if (cut > charLimit) {
        var atSpace = (charLimit downTo (charLimit - 80).coerceAtLeast(1)).firstOrNull { text[it].isWhitespace() } ?: charLimit
        if (Character.isHighSurrogate(text[atSpace - 1])) atSpace -= 1
        cut = atSpace
    }
    if (cut >= text.length) return null
    val hidden = text.substring(cut)
    val hiddenLines = hidden.count { it == '\n' }
    if (hidden.trim().length < READ_MORE_MIN_HIDDEN && hiddenLines < READ_MORE_MIN_HIDDEN_LINES) return null
    return text.substring(0, cut).trimEnd().takeIf { it.isNotEmpty() }
}

@Composable
fun InlineTimestampMessage(
    msg: ChatMessage,
    modifier: Modifier = Modifier,
    mentionDisplayResolver: ((String) -> String?)? = null,
    /** The bubble behind this message is hidden, so the time and ticks get their own small pill. */
    bareEmoji: Boolean = false
) {
    val colors = LocalWaColors.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val fontScale = LocalWuppChatFontScale.current
    val chatTextDirection = LocalWuppChatTextDirection.current
    val forcedRtl = chatTextDirection == ChatTextDirection.RTL
    var lastLayout: TextLayoutResult? = null
    // Survives recompositions so the tap handler never reads a stale layout.
    val linkLayout = androidx.compose.runtime.remember { arrayOfNulls<TextLayoutResult>(1) }

    // A chat row holds only the start of a very long text. Fetch the rest once it's needed:
    // after the first "Read more", or right away where the text isn't collapsed.
    val readMoreForCut = LocalReadMore.current
    val fullTextLoader = LocalFullMessageText.current
    val needsWholeText = msg.isBodyCut && fullTextLoader != null && (
        readMoreForCut == null || !readMoreForCut.canCollapse(msg) || readMoreForCut.openedSteps(msg.id) > 0
        )
    val wholeText by androidx.compose.runtime.produceState<String?>(null, msg.id, needsWholeText) {
        if (needsWholeText) value = runCatching { fullTextLoader(msg.id) }.getOrNull()
    }
    val sourceText = wholeText?.takeIf { it.length >= msg.body.length } ?: msg.body
    // #723/#724: keep the names we put in, so a name with spaces ("@John Smith") is colored whole.
    val resolvedMentions = if (msg.mentionsCsv.isNotBlank() && mentionDisplayResolver != null) {
        resolveMentions(sourceText, msg.mentionsCsv, mentionDisplayResolver)
    } else {
        ResolvedMentions(sourceText, emptyList())
    }
    val displayText = resolvedMentions.text
    val mentionTokens = resolvedMentions.tokens
    val mentionJids = resolvedMentions.jids
    val timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour)
    val linkColor = colors.accentGreen
    val codeBg = colors.elevatedBar.copy(alpha = 0.65f)
    // #497: the emoji style picked in Settings, applied to just the emoji.
    val emojiFamily = LocalWuppEmojiFontFamily.current
    // Long texts in the chat show their start and "Read more", like WhatsApp.
    val readMore = LocalReadMore.current
    val shortText = if (readMore != null && readMore.canCollapse(msg)) {
        readMoreCut(displayText, readMore.openedSteps(msg.id))
    } else {
        null
    }
    val readMoreLabel = stringResource(R.string.chat_read_more)
    val styledText = androidx.compose.runtime.remember(displayText, shortText, msg.mentionsCsv, mentionTokens, mentionJids, linkColor, codeBg, emojiFamily, readMoreLabel) {
        val body = formatWhatsAppBody(
            text = shortText ?: displayText,
            linkColor = linkColor,
            codeBg = codeBg,
            highlightMentions = msg.mentionsCsv.isNotBlank(),
            mentionTokens = mentionTokens,
            mentionJids = mentionJids
        )
        if (shortText == null) {
            body.withEmojiFont(emojiFamily)
        } else {
            buildAnnotatedString {
                append(body)
                append("… ")
                pushStringAnnotation(MESSAGE_URL_TAG, READ_MORE_LINK)
                withStyle(SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)) { append(readMoreLabel) }
                pop()
            }.withEmojiFont(emojiFamily)
        }
    }

    // A text of one to three emoji and nothing else is drawn big, like WhatsApp.
    val jumboCount = androidx.compose.runtime.remember(displayText, msg.msgType, msg.isDeletedBySender, msg.linkUrl) {
        if (msg.msgType == "TEXT" && !msg.isDeletedBySender && msg.linkUrl.isBlank()) {
            jumboEmojiCount(displayText)
        } else {
            0
        }
    }

    if (bareEmoji && jumboCount > 0) {
        Column(modifier = modifier, horizontalAlignment = Alignment.End) {
            Text(
                text = displayText.trim(),
                fontFamily = emojiFamily,
                fontSize = (jumboEmojiFontSizeSp(jumboCount) * fontScale).sp,
                lineHeight = (jumboEmojiFontSizeSp(jumboCount) * 1.2f * fontScale).sp
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(WuppRadius.Small))
                    .background(if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                MessageMetaCluster(
                    timeText = timeText,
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
        return
    }

    Column(modifier = modifier) {
        if (msg.linkUrl.isNotBlank() && (msg.linkTitle.isNotBlank() || msg.linkDescription.isNotBlank())) {
            LinkPreviewCard(
                url = msg.linkUrl,
                title = msg.linkTitle,
                description = msg.linkDescription,
                thumbnail = rememberLinkThumb(msg.linkThumbPath),
                modifier = Modifier.padding(bottom = 5.dp)
            )
        }

        if (displayText.isNotEmpty()) {
            Layout(
                modifier = if (forcedRtl) Modifier.fillMaxWidth() else Modifier,
                content = {
                    Text(
                        text = styledText,
                        color = colors.textPrimary,
                        fontSize = if (jumboCount > 0) (jumboEmojiFontSizeSp(jumboCount) * fontScale).sp else (15.5f * fontScale).sp,
                        lineHeight = if (jumboCount > 0) (jumboEmojiFontSizeSp(jumboCount) * 1.2f * fontScale).sp else (20.5f * fontScale).sp,
                        // Auto: pick LTR/RTL from the message's own first strong character.
                        // Right-to-left / Left-to-right: the chat's setting wins, which also
                        // moves the lines to that side inside the bubble.
                        style = LocalTextStyle.current.copy(textDirection = chatTextDirection.toComposeTextDirection()),
                        onTextLayout = {
                            lastLayout = it
                            linkLayout[0] = it
                        },
                        modifier = Modifier.messageLinks(
                            text = styledText,
                            layout = { linkLayout[0] },
                            onReadMore = readMore?.let { r -> { r.expand(msg.id) } }
                        )
                    )
                    MessageMetaCluster(
                        timeText = timeText,
                        isEdited = msg.isEdited,
                        isEphemeral = msg.isEphemeral,
                        isDeleted = msg.isDeletedBySender,
                        deletedAtMs = msg.deletedAt,
                        isFromMe = msg.isFromMe,
                        deliveryStatus = msg.deliveryStatus,
                        isPinned = msg.isPinned
                    )
                }
            ) { measurables, constraints ->
                val gapPx = 8.dp.roundToPx()
                val verticalDropGap = 2.dp.roundToPx()
                // Like WhatsApp: a little room above the text, and the time a little below the
                // last line instead of level with it.
                val topInset = 2.5.dp.roundToPx()
                val sameLineDrop = 3.dp.roundToPx()
                val textPlaceable = measurables[0].measure(
                    Constraints(maxWidth = constraints.maxWidth)
                )
                val metaPlaceable = measurables[1].measure(
                    Constraints(maxWidth = constraints.maxWidth)
                )

                val layoutRes = lastLayout
                val lastLineIdx = (layoutRes?.lineCount ?: 1) - 1

                if (forcedRtl) {
                    // Forced right-to-left: text hugs the right edge of the bubble even when the
                    // bubble is wider than the text, and the time and ticks sit on the left.
                    val lastLineW = if (layoutRes != null && lastLineIdx >= 0) {
                        (layoutRes.getLineRight(lastLineIdx) - layoutRes.getLineLeft(lastLineIdx)).roundToInt()
                    } else {
                        textPlaceable.width
                    }
                    val tuckW = lastLineW + gapPx + metaPlaceable.width
                    val baseW = (if (tuckW <= constraints.maxWidth) max(textPlaceable.width, tuckW) else max(textPlaceable.width, metaPlaceable.width))
                        .coerceAtMost(constraints.maxWidth)
                    val layoutW = max(baseW, constraints.minWidth).coerceAtMost(constraints.maxWidth)
                    val textX = layoutW - textPlaceable.width
                    val lastLineLeft = if (layoutRes != null && lastLineIdx >= 0) {
                        layoutRes.getLineLeft(lastLineIdx).roundToInt()
                    } else {
                        0
                    }
                    val tuck = textX + lastLineLeft >= metaPlaceable.width + gapPx
                    val textBottom = topInset + textPlaceable.height
                    val metaYr = if (tuck) {
                        (textBottom - metaPlaceable.height + sameLineDrop).coerceAtLeast(0)
                    } else {
                        textBottom + verticalDropGap
                    }
                    val h = max(textBottom, metaYr + metaPlaceable.height)
                    return@Layout layout(layoutW, h) {
                        textPlaceable.place(textX, topInset)
                        metaPlaceable.place(0, metaYr)
                    }
                }
                val lastLineRight = if (layoutRes != null && lastLineIdx >= 0) {
                    layoutRes.getLineRight(lastLineIdx).roundToInt()
                } else {
                    textPlaceable.width
                }

                val canTuckSameLine =
                    lastLineRight + gapPx + metaPlaceable.width <= constraints.maxWidth
                val totalWidth: Int
                val totalHeight: Int
                val metaX: Int
                val metaY: Int

                if (canTuckSameLine) {
                    totalWidth = max(textPlaceable.width, lastLineRight + gapPx + metaPlaceable.width)
                        .coerceAtMost(constraints.maxWidth)
                    metaX = totalWidth - metaPlaceable.width
                    metaY = (topInset + textPlaceable.height - metaPlaceable.height + sameLineDrop).coerceAtLeast(0)
                    totalHeight = max(topInset + textPlaceable.height, metaY + metaPlaceable.height)
                } else {
                    totalWidth = max(textPlaceable.width, metaPlaceable.width)
                        .coerceAtMost(constraints.maxWidth)
                    totalHeight = topInset + textPlaceable.height + verticalDropGap + metaPlaceable.height
                    metaX = totalWidth - metaPlaceable.width
                    metaY = topInset + textPlaceable.height + verticalDropGap
                }

                layout(totalWidth, totalHeight) {
                    textPlaceable.placeRelative(0, topInset)
                    metaPlaceable.placeRelative(metaX, metaY)
                }
            }
        } else {
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MessageMetaCluster(
                    timeText = timeText,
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
    }
}

@Composable
fun MessageMetaCluster(
    timeText: String,
    isEdited: Boolean,
    isEphemeral: Boolean,
    isFromMe: Boolean,
    deliveryStatus: String,
    tintOverride: Color? = null,
    isPinned: Boolean = false,
    /** Deleted by the sender but kept by anti-delete: a small red mark before the time. */
    isDeleted: Boolean = false,
    deletedAtMs: Long = 0L,
    /** Kept for the time drawn over photos and videos; it uses the same size now. */
    compact: Boolean = false
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val secondary = tintOverride ?: if (isFromMe && colors.isDark) {
        Color.White.copy(alpha = 0.66f)
    } else {
        colors.textSecondary
    }
    val tickMuted = tintOverride ?: if (isFromMe && colors.isDark) {
        Color.White.copy(alpha = 0.88f)
    } else {
        colors.textSecondary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = appString(R.string.message_info_pinned),
                modifier = Modifier.size(11.5.dp),
                tint = secondary
            )
        }
        if (isEphemeral) {
            Text(
                text = "⏳",
                fontSize = WuppTextSize.Caption,
                color = colors.accentGreen
            )
        }
        if (isEdited) {
            Text(
                text = stringResource(R.string.ui_chat_peek_popup_edited),
                fontSize = WuppTextSize.Caption,
                lineHeight = 13.sp,
                color = secondary
            )
        }
        // Alpha-only fade so message bubbles never animate layout width inside the list (Part C2.8).
        AnimatedVisibility(
            visible = isDeleted,
            enter = fadeIn(com.wa.beastclient.ui.motion.WuppMotion.fade(com.wa.beastclient.ui.motion.WuppMotion.SHORT_MS)),
            exit = fadeOut(com.wa.beastclient.ui.motion.WuppMotion.exit(com.wa.beastclient.ui.motion.WuppMotion.SHORT_MS))
        ) {
            val use24Hour = LocalWuppUse24Hour.current
            val showSeconds = LocalWuppShowSeconds.current
            DeletedMark(
                description = formatDeletedLabel(
                    deletedAtMs = deletedAtMs,
                    fallbackTimestampMs = 0L,
                    includeSeconds = showSeconds,
                    use24Hour = use24Hour
                )
            )
        }
        Text(
            text = timeText,
            fontSize = WuppTextSize.Caption,
            // Own line height, not the 24sp body default, so no empty space under the time.
            lineHeight = 13.sp,
            color = secondary
        )
        if (isFromMe) {
            DeliveryTickIcon(status = deliveryStatus, mutedColor = tickMuted)
        }
    }
}

/** Red of the deleted mark, the same in every theme so it always reads as "deleted". */
private val DeletedMarkRed = Color(0xFFFF344D)

/**
 * "No" sign beside the time: a thick red ring with a slash from bottom-left to top-right,
 * see-through between them. Ring and slash are each about a fifth of the width.
 */
@Composable
internal fun DeletedMark(description: String) {
    Canvas(
        modifier = Modifier
            .padding(end = 1.5.dp)
            .size(12.dp)
            .semantics { contentDescription = description }
    ) {
        val r = size.minDimension / 2f
        val stroke = r * 0.45f
        val ringR = r - stroke / 2f
        drawCircle(color = DeletedMarkRed, radius = ringR, style = Stroke(width = stroke))
        val d = ringR * 0.7071f
        drawLine(
            color = DeletedMarkRed,
            start = Offset(center.x - d, center.y + d),
            end = Offset(center.x + d, center.y - d),
            strokeWidth = stroke
        )
    }
}

@Composable
fun DeliveryTickIcon(
    status: String,
    mutedColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    if (status.equals(com.wa.beastclient.core.service.OutboxStatus.FAILED, ignoreCase = true)) {
        // Not sent: same mark in every tick style, so it never reads as "waiting".
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = stringResource(R.string.message_not_sent),
            tint = NotSentRed,
            modifier = modifier.size(width = 17.dp, height = 13.dp)
        )
        return
    }
    val tickStyle = com.wa.beastclient.ui.theme.LocalWuppTickStyle.current
    if (tickStyle != com.wa.beastclient.ui.theme.WuppTickStyle.CLASSIC &&
        tickStyle != com.wa.beastclient.ui.theme.WuppTickStyle.AUTO
    ) {
        val level = receiptLevelOf(status)
        // Grey to blue fades in when a message is read, instead of switching at once.
        val glyphTint by animateColorAsState(
            targetValue = if (level == ReceiptLevel.READ) colors.blueTick else mutedColor,
            animationSpec = tween(TICK_COLOR_FADE_MS),
            label = "tick_tint"
        )
        ReceiptGlyph(
            level = level,
            style = tickStyle,
            tint = glyphTint,
            description = status,
            modifier = modifier
        )
        return
    }
    val (resId, tint) = when (status.uppercase()) {
        "READ", "PLAYED" -> R.drawable.ic_msg_delivered to colors.blueTick
        "DELIVERED" -> R.drawable.ic_msg_delivered to mutedColor
        "SENT", "LOCAL_SENT" -> R.drawable.ic_msg_sent to mutedColor
        else -> R.drawable.ic_msg_pending to mutedColor
    }
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(TICK_COLOR_FADE_MS),
        label = "tick_tint"
    )
    // The tick glyphs fill the middle of a square icon. Cropping the empty top and bottom keeps
    // their real shape at WhatsApp's size instead of squashing them flat.
    Image(
        painter = painterResource(resId),
        contentDescription = status,
        colorFilter = ColorFilter.tint(animatedTint),
        contentScale = if (resId == R.drawable.ic_msg_pending) androidx.compose.ui.layout.ContentScale.Fit
        else androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier.size(width = 18.dp, height = 12.dp)
    )
}

/** How long ticks take to turn blue when a message is read. */
internal const val TICK_COLOR_FADE_MS = 250

fun formatMessageClock(
    epochMs: Long,
    includeSeconds: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value.showSecondsInTimestamps,
    use24Hour: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val pattern = when {
        use24Hour && includeSeconds -> "HH:mm:ss"
        use24Hour -> "HH:mm"
        includeSeconds -> "h:mm:ss a"
        else -> "h:mm a"
    }
    return com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs)
}

/**
 * How many calendar days ago [epochMs] was: 0 = today, 1 = yesterday, and so on (#200).
 * Never negative, so a clock slightly ahead of ours still reads as today.
 */
internal fun calendarDaysAgo(
    epochMs: Long,
    nowMs: Long,
    zone: java.util.TimeZone = java.util.TimeZone.getDefault()
): Int {
    fun dayIndex(ms: Long): Long = Math.floorDiv(ms + zone.getOffset(ms), 86_400_000L)
    return (dayIndex(nowMs) - dayIndex(epochMs)).coerceAtLeast(0L).coerceAtMost(100_000L).toInt()
}

/**
 * The time on the right of a chat row, like WhatsApp: the clock for today, "Yesterday", the day
 * name for the past week ("Wednesday"), then a short date ("12/1/26", in the phone's own order).
 */
fun formatChatListTime(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    includeSeconds: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value.showSecondsInTimestamps,
    use24Hour: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val days = calendarDaysAgo(epochMs, nowMs)
    return when {
        days == 0 -> formatMessageClock(epochMs, includeSeconds = includeSeconds, use24Hour = use24Hour)
        days == 1 -> com.wa.beastclient.core.i18n.appString(R.string.chat_yesterday)
        days < 7 -> com.wa.beastclient.core.i18n.DateFormatCache.format("EEEE", epochMs)
        else -> {
            val locale = Locale.getDefault()
            val pattern = (java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, locale) as? java.text.SimpleDateFormat)
                ?.toPattern() ?: "d/M/yy"
            com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs, locale)
        }
    }
}

/** "today at 9:12 am", "yesterday at 9:12 am", "Mon at 9:12 am" or "3 Nov at 9:12 am" (#200). */
fun formatLastSeenWhen(
    epochMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    includeSeconds: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value.showSecondsInTimestamps,
    use24Hour: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val clock = formatMessageClock(epochMs, includeSeconds = includeSeconds, use24Hour = use24Hour)
    val days = calendarDaysAgo(epochMs, nowMs)
    return when {
        days == 0 -> com.wa.beastclient.core.i18n.appString(R.string.last_seen_today_at, clock)
        days == 1 -> com.wa.beastclient.core.i18n.appString(R.string.last_seen_yesterday_at, clock)
        days < 7 -> com.wa.beastclient.core.i18n.appString(
            R.string.last_seen_date_at,
            com.wa.beastclient.core.i18n.DateFormatCache.format("EEE", epochMs),
            clock
        )
        else -> {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMM")
            com.wa.beastclient.core.i18n.appString(
                R.string.last_seen_date_at,
                com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs),
                clock
            )
        }
    }
}

private val WA_URL_REGEX = Regex("""(?:https?://|www\.)[^\s<>\]\[()"']+""")

/** International numbers like "+92 304 5476244" or "+1 (555) 123-4567" (#356). */
private val WA_PHONE_REGEX = Regex("""(?<![\w+])\+\d[\d \-()]{5,20}\d(?!\w)""")

/** Link target prefix for phone numbers; the digits follow it. */
internal const val MESSAGE_PHONE_PREFIX = "wupp-phone:"

/** Phone numbers in [text] with 7 to 15 digits, as (range, digits). */
internal fun findPhoneLinks(text: String): List<Pair<IntRange, String>> =
    WA_PHONE_REGEX.findAll(text).mapNotNull { m ->
        val digits = m.value.filter { it.isDigit() }
        if (digits.length in 7..15) m.range to digits else null
    }.toList()

/**
 * Message text with mentions swapped for names, plus each `@token` that is a real mention.
 * [jids] says who each token is, so a tap on it can open that person (#795). A name that two
 * different people resolve to is left out, so a tap never opens the wrong person.
 */
internal data class ResolvedMentions(
    val text: String,
    val tokens: List<String>,
    val jids: Map<String, String> = emptyMap()
)

/**
 * Replaces raw `@<jid_user>` placeholders in message text using resolved display names from [mentionsCsv].
 */
internal fun resolveMentionsInText(
    text: String,
    mentionsCsv: String,
    resolveName: (String) -> String?
): String = resolveMentions(text, mentionsCsv, resolveName).text

/**
 * Same as [resolveMentionsInText], and also returns the `@Name` tokens it knows are mentions
 * (longest first), so the highlight can cover names with spaces, like "@John Smith" (#723).
 */
internal fun resolveMentions(
    text: String,
    mentionsCsv: String,
    resolveName: (String) -> String?
): ResolvedMentions {
    if (text.isBlank() || mentionsCsv.isBlank() || !text.contains('@')) return ResolvedMentions(text, emptyList())
    var result = text
    val tokens = LinkedHashSet<String>()
    val seenUsers = HashSet<String>()
    val jids = HashMap<String, String>()
    val ambiguous = HashSet<String>()
    fun noteJid(token: String, jid: String) {
        // @everyone (the group's own jid) isn't a person, so it gets no tap.
        if (jid.endsWith("@g.us", ignoreCase = true)) return
        val known = jids[token]
        if (known == null) jids[token] = jid else if (known != jid) ambiguous += token
    }
    for (rawJid in mentionsCsv.split(',')) {
        val cleanJid = rawJid.trim()
        if (cleanJid.isBlank()) continue
        val bareUser = cleanJid.substringBefore("@").substringBefore(":").trim()
        if (bareUser.isBlank() || !seenUsers.add(bareUser)) continue
        val pattern = Regex("""(?<![\w])@${Regex.escape(bareUser)}(?![\w])""")
        if (!pattern.containsMatchIn(result)) continue
        val resolved = if (cleanJid.endsWith("@g.us", ignoreCase = true)) {
            "everyone"
        } else {
            resolveName(cleanJid)?.trim().orEmpty()
        }
        if (resolved.isBlank() || resolved == bareUser) {
            tokens += "@$bareUser"
            noteJid("@$bareUser", cleanJid)
            continue
        }
        result = pattern.replace(result) { "@$resolved" }
        tokens += "@$resolved"
        noteJid("@$resolved", cleanJid)
    }
    ambiguous.forEach { jids.remove(it) }
    return ResolvedMentions(result, tokens.sortedByDescending { it.length }, jids)
}

/**
 * Length of the known mention at [index] in [text] (which holds an `@`), or 0. A token only counts
 * when a letter or digit doesn't follow it, so "@Ali" never takes the start of "@Alina".
 */
internal fun knownMentionLengthAt(text: String, index: Int, tokens: List<String>): Int {
    for (token in tokens) {
        if (token.length < 2 || !text.startsWith(token, index)) continue
        val after = index + token.length
        if (after < text.length && text[after].isLetterOrDigit()) continue
        return token.length
    }
    return 0
}

/** Ranges of the known mentions in [text]; [tokens] come longest first. */
internal fun knownMentionRanges(text: String, tokens: List<String>): List<IntRange> {
    if (tokens.isEmpty()) return emptyList()
    val ranges = ArrayList<IntRange>()
    var i = text.indexOf('@')
    while (i >= 0) {
        val prevOk = i == 0 || isMentionLead(text[i - 1])
        val len = if (prevOk) knownMentionLengthAt(text, i, tokens) else 0
        if (len > 0) {
            ranges += i until i + len
            i = text.indexOf('@', i + len)
        } else {
            i = text.indexOf('@', i + 1)
        }
    }
    return ranges
}

private fun isMentionLead(ch: Char): Boolean = ch.isWhitespace() || ch in "([{\"'*_"

/**
 * Formats WhatsApp inline markdown (*bold*, _italic_, ~strikethrough~, `mono`, ```code```)
 * while highlighting clickable URLs and @mentions in WhatsApp accent green.
 */
fun formatWhatsAppBody(
    text: String,
    linkColor: Color,
    codeBg: Color,
    highlightMentions: Boolean = false,
    mentionTokens: List<String> = emptyList(),
    /** Who each token in [mentionTokens] is; those mentions get a [MESSAGE_MENTION_TAG] for taps. */
    mentionJids: Map<String, String> = emptyMap()
): AnnotatedString {
    if (text.isEmpty()) return AnnotatedString("")
    val tokens = if (highlightMentions) mentionTokens else emptyList()
    val jids = if (highlightMentions) mentionJids else emptyMap()
    return buildAnnotatedString {
        var pos = 0
        // URLs first; phone numbers only where they don't sit inside a URL. A mention shown as a
        // phone number ("@+92 300 1234567") stays a mention, not a phone link.
        val mentionRanges = knownMentionRanges(text, tokens)
        val urlRanges = WA_URL_REGEX.findAll(text).map { it.range to it.value }.toList()
        val phoneRanges = findPhoneLinks(text)
            .filter { (range, _) -> urlRanges.none { (u, _) -> range.first <= u.last && u.first <= range.last } }
            .filter { (range, _) -> mentionRanges.none { m -> range.first <= m.last && m.first <= range.last } }
            .map { (range, digits) -> range to "$MESSAGE_PHONE_PREFIX$digits" }
        val linkMatches = (urlRanges.map { (r, v) -> Triple(r, v, false) } + phoneRanges.map { (r, t) -> Triple(r, t, true) })
            .sortedBy { it.first.first }
        for ((range, value, isPhone) in linkMatches) {
            if (range.first < pos) continue
            if (range.first > pos) {
                appendFormattedSegment(
                    this,
                    text.substring(pos, range.first),
                    codeBg,
                    mentionColor = if (highlightMentions) linkColor else null,
                    mentionTokens = tokens,
                    mentionJids = jids
                )
            }
            val matchText = text.substring(range)
            val rawUrl = if (isPhone) matchText else matchText.trimEnd('.', ',', ';', ')', '!')
            val trailing = matchText.substring(rawUrl.length)
            val targetUrl = when {
                isPhone -> value
                rawUrl.startsWith("http", ignoreCase = true) -> rawUrl
                else -> "https://$rawUrl"
            }
            // Plain tagged range (not a Compose link) so long-press on the text still reaches the
            // bubble. Taps are handled by messageLinkTaps().
            val tagIndex = pushStringAnnotation(MESSAGE_URL_TAG, targetUrl)
            withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                append(rawUrl)
            }
            pop(tagIndex)
            if (trailing.isNotEmpty()) {
                append(trailing)
            }
            pos = range.last + 1
        }
        if (pos < text.length) {
            appendFormattedSegment(
                this,
                text.substring(pos),
                codeBg,
                mentionColor = if (highlightMentions) linkColor else null,
                mentionTokens = tokens,
                mentionJids = jids
            )
        }
    }
}

private fun appendFormattedSegment(
    builder: AnnotatedString.Builder,
    segment: String,
    codeBg: Color,
    mentionColor: Color? = null,
    mentionTokens: List<String> = emptyList(),
    mentionJids: Map<String, String> = emptyMap()
) {
    var i = 0
    val n = segment.length
    while (i < n) {
        if (segment.startsWith("```", i)) {
            val end = segment.indexOf("```", i + 3)
            if (end > i + 3) {
                val content = segment.substring(i + 3, end)
                builder.withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                    append(content)
                }
                i = end + 3
                continue
            }
        }
        val ch = segment[i]
        if (mentionColor != null && ch == '@') {
            val prevOk = i == 0 || isMentionLead(segment[i - 1])
            val knownLength = if (prevOk) knownMentionLengthAt(segment, i, mentionTokens) else 0
            if (knownLength > 0) {
                // #795: tag the mention with who it is, so a tap opens that person. Like links, a
                // plain tagged range, so a long press still reaches the bubble.
                val jid = mentionJids[segment.substring(i, i + knownLength)]
                val tagIndex = jid?.let { builder.pushStringAnnotation(MESSAGE_MENTION_TAG, it) }
                builder.withStyle(SpanStyle(color = mentionColor, fontWeight = FontWeight.SemiBold)) {
                    append(segment, i, i + knownLength)
                }
                tagIndex?.let { builder.pop(it) }
                i += knownLength
                continue
            }
            if (prevOk && i + 1 < n && !segment[i + 1].isWhitespace()) {
                var end = i + 1
                if (segment[end] == '+') {
                    // Phone mention like `@+92 300 1234567`
                    while (end < n && (segment[end].isDigit() || segment[end] in "+-() " && (end + 1 < n && segment[end + 1].isDigit() || segment[end] != ' '))) {
                        if (segment[end] == ' ' && end + 1 < n && !segment[end + 1].isDigit()) break
                        end++
                    }
                } else {
                    while (end < n && !segment[end].isWhitespace() && segment[end] !in ",.!?;:)]}\"'") {
                        end++
                    }
                }
                if (end > i + 1) {
                    val token = segment.substring(i, end)
                    builder.withStyle(SpanStyle(color = mentionColor, fontWeight = FontWeight.SemiBold)) {
                        append(token)
                    }
                    i = end
                    continue
                }
            }
        }
        if (ch == '*' || ch == '_' || ch == '~' || ch == '`') {
            val prevOk = i == 0 || !segment[i - 1].isLetterOrDigit()
            val end = if (prevOk) segment.indexOf(ch, i + 1) else -1
            val validSpan = end > i + 1 &&
                segment[i + 1] != ' ' &&
                segment[end - 1] != ' ' &&
                (ch == '`' || !segment.substring(i + 1, end).contains('\n'))
            if (validSpan) {
                val inner = segment.substring(i + 1, end)
                val style = when (ch) {
                    '*' -> SpanStyle(fontWeight = FontWeight.Bold)
                    '_' -> SpanStyle(fontStyle = FontStyle.Italic)
                    '~' -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    else -> SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)
                }
                builder.withStyle(style) {
                    append(inner)
                }
                i = end + 1
                continue
            }
        }
        builder.append(ch)
        i++
    }
}

/** Maps the per-chat choice to a Compose text direction. Auto picks it from the text itself. */
internal fun ChatTextDirection.toComposeTextDirection(): TextDirection = when (this) {
    ChatTextDirection.RTL -> TextDirection.Rtl
    ChatTextDirection.LTR -> TextDirection.Ltr
    ChatTextDirection.AUTO -> TextDirection.Content
}
