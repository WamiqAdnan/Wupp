package com.wa.beastclient.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What a stored call entry means, read once from its "Title|Subtitle" body. */
data class CallLogInfo(
    val title: String,
    val subtitle: String,
    val isVideo: Boolean,
    val isMissed: Boolean,
    val isOutgoing: Boolean
)

private val MISSED_WORDS = listOf("No answer", "Missed", "Declined", "Do Not Disturb", "Unknown caller")

/**
 * Call entries are saved as fixed English text ("Video call|Answered elsewhere", "22 sec"...).
 * These are the phrases we know, so they can be shown in the app's language (#407).
 */
private val CALL_PHRASES: Map<String, Int> = mapOf(
    "voice call" to R.string.chat_voice_call,
    "video call" to R.string.chat_video_call,
    "missed voice call" to R.string.call_state_missed_voice_call,
    "missed video call" to R.string.call_state_missed_video_call,
    "missed group voice call" to R.string.call_text_missed_group_voice,
    "missed group video call" to R.string.call_text_missed_group_video,
    "silenced voice call" to R.string.call_text_silenced_voice,
    "silenced video call" to R.string.call_text_silenced_video,
    "tap to call back" to R.string.call_state_tap_to_call_back,
    "tap to join" to R.string.call_text_tap_to_join,
    "unknown caller" to R.string.call_text_unknown_caller,
    "while in \"do not disturb\"" to R.string.call_text_dnd,
    "no answer" to R.string.call_text_no_answer,
    "declined" to R.string.call_text_declined,
    "answered elsewhere" to R.string.call_state_answered_elsewhere,
    "answered" to R.string.call_text_answered,
    "missed" to R.string.call_text_missed,
    "incoming call" to R.string.call_text_incoming,
    "ended" to R.string.call_state_ended,
    "blocked by anti-call" to R.string.call_state_blocked_by_anti_call
)

private val SEC_RE = Regex("""^(\d+) sec$""")
private val MIN_RE = Regex("""^(\d+) min$""")
private val MIN_SEC_RE = Regex("""^(\d+) min (\d+) sec$""")
private val HR_RE = Regex("""^(\d+) hr$""")
private val HR_MIN_RE = Regex("""^(\d+) hr (\d+) min$""")

/** One saved call phrase ("Video call", "3 min 5 sec"...) in the app's language. Unknown text is kept. */
fun localizeCallText(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return raw
    CALL_PHRASES[t.lowercase()]?.let { return appString(it) }
    SEC_RE.matchEntire(t)?.let { return appString(R.string.chat_sec, it.groupValues[1]) }
    MIN_RE.matchEntire(t)?.let { return appString(R.string.chat_min, it.groupValues[1]) }
    MIN_SEC_RE.matchEntire(t)?.let { return appString(R.string.wa_realtime_min_sec, it.groupValues[1], it.groupValues[2]) }
    HR_RE.matchEntire(t)?.let { return appString(R.string.call_text_hr, it.groupValues[1]) }
    HR_MIN_RE.matchEntire(t)?.let { return appString(R.string.call_text_hr_min, it.groupValues[1], it.groupValues[2]) }
    return raw
}

/** A saved "Title|Subtitle" call body as one translated line, e.g. "Görüntülü arama · 22 sn". */
fun localizeCallBody(body: String): String =
    body.split("|").filter { it.isNotBlank() }.joinToString(" · ") { localizeCallText(it) }

fun parseCallLog(msg: ChatMessage): CallLogInfo {
    val parts = msg.body.split("|", limit = 2)
    val rawTitle = parts.getOrNull(0)?.ifBlank { null } ?: "Voice call"
    val rawSubtitle = parts.getOrNull(1)?.ifBlank { null } ?: when {
        msg.durationSec in 1..59 -> "${msg.durationSec} sec"
        msg.durationSec >= 60 -> "${(msg.durationSec + 30) / 60} min"
        else -> "No answer"
    }
    // Older entries were saved already translated, so check both English and the app language.
    val localizedMissed = listOf(
        R.string.call_state_missed_voice_call, R.string.call_state_missed_video_call,
        R.string.call_text_missed_group_voice, R.string.call_text_missed_group_video,
        R.string.call_text_silenced_voice, R.string.call_text_silenced_video
    ).map { appString(it) }
    val missedText = rawTitle.contains("Missed", ignoreCase = true) ||
        rawTitle.contains("Silenced", ignoreCase = true) ||
        rawTitle in localizedMissed ||
        MISSED_WORDS.any { rawSubtitle.contains(it, ignoreCase = true) } ||
        rawSubtitle == appString(R.string.call_text_no_answer) ||
        rawSubtitle == appString(R.string.call_text_declined)
    val isVideo = rawTitle.contains("Video", ignoreCase = true) ||
        rawTitle == appString(R.string.chat_video_call) ||
        rawTitle == appString(R.string.call_state_missed_video_call) ||
        rawTitle == appString(R.string.call_text_missed_group_video) ||
        rawTitle == appString(R.string.call_text_silenced_video)
    return CallLogInfo(
        title = localizeCallText(rawTitle),
        subtitle = localizeCallText(rawSubtitle),
        isVideo = isVideo,
        isMissed = missedText && !msg.isFromMe,
        isOutgoing = msg.isFromMe
    )
}

/** A run of calls with one person, of one kind, on one day. Shown as a single row. */
data class CallLogGroup(val head: ChatMessage, val info: CallLogInfo, val count: Int)

/** Merges back-to-back calls with the same person and outcome, newest first. */
fun groupCallLogs(logs: List<ChatMessage>): List<CallLogGroup> {
    val out = ArrayList<CallLogGroup>(logs.size)
    for (log in logs) {
        val info = parseCallLog(log)
        val last = out.lastOrNull()
        if (last != null &&
            last.head.chatJid == log.chatJid &&
            last.info.isMissed == info.isMissed &&
            last.info.isVideo == info.isVideo &&
            last.info.isOutgoing == info.isOutgoing &&
            isSameDay(last.head.timestamp, log.timestamp)
        ) {
            out[out.lastIndex] = last.copy(count = last.count + 1)
        } else {
            out += CallLogGroup(log, info, 1)
        }
    }
    return out
}

private fun isSameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

/** "Today", "Yesterday", or a short date for older calls. */
fun callLogDayLabel(epochMs: Long, now: Long = System.currentTimeMillis()): String = when {
    isSameDay(epochMs, now) -> appString(R.string.call_log_today)
    isSameDay(epochMs, now - 86_400_000L) -> appString(R.string.call_log_yesterday)
    else -> com.wa.beastclient.core.i18n.DateFormatCache.format("EEEE, d MMM", epochMs)
}

fun callDirectionIcon(info: CallLogInfo): ImageVector = when {
    info.isMissed -> Icons.AutoMirrored.Rounded.CallMissed
    info.isOutgoing -> Icons.AutoMirrored.Rounded.CallMade
    else -> Icons.AutoMirrored.Rounded.CallReceived
}

@Composable
fun CallLogDayHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        color = LocalWaColors.current.textSecondary,
        fontSize = WuppTextSize.BodySmall,
        fontWeight = FontWeight.Medium,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
    )
}

/**
 * One line in the Calls tab: who, what happened and when, with a single call-back button
 * that repeats the same kind of call.
 */
@Composable
fun CallLogRow(
    group: CallLogGroup,
    displayName: String,
    timeText: String,
    avatar: @Composable () -> Unit,
    onOpen: () -> Unit,
    onCallBack: (isVideo: Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    val info = group.info
    val accent = if (info.isMissed) colors.antiDeleteRed else colors.textSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        avatar()
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = displayName,
                    color = if (info.isMissed) colors.antiDeleteRed else colors.textPrimary,
                    fontSize = WuppTextSize.BodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (group.count > 1) {
                    Text(
                        text = " (${group.count})",
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = callDirectionIcon(info),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                if (info.isVideo) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = appString(R.string.chat_video_call),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = info.subtitle,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = timeText,
            color = colors.textSecondary,
            fontSize = WuppTextSize.Label,
            modifier = Modifier.padding(start = 8.dp)
        )
        Box(
            modifier = Modifier
                .padding(start = 4.dp)
                .size(40.dp)
                .clip(CircleShape)
                .clickable { onCallBack(info.isVideo) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (info.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                contentDescription = appString(R.string.call_log_call_back),
                tint = colors.accentGreen,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Filter pill for the Calls tab header. */
@Composable
fun CallLogFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leading: ImageVector? = null,
    emphasized: Boolean = false
) {
    val colors = LocalWaColors.current
    val shape = CircleShape
    val bg = when {
        emphasized -> colors.accentGreen
        selected -> colors.pillActiveBg
        else -> Color.Transparent
    }
    val fg = when {
        emphasized -> colors.accentGreen.contrastingContentColor()
        selected -> colors.pillActiveText
        else -> colors.textSecondary
    }
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .then(if (!selected && !emphasized) Modifier.border(0.8.dp, colors.divider, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        }
        Text(text = label, color = fg, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Medium)
    }
}

/**
 * A call in the chat: direction icon, call type, what happened and the time on one line.
 * One layer, sized like a text message. Tapping it asks before calling back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallMessageCard(
    info: CallLogInfo,
    timeText: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val tone = if (info.isMissed) colors.antiDeleteRed else colors.accentGreen
    val metaColor = if (info.isOutgoing && colors.isDark) Color.White.copy(alpha = 0.72f) else colors.textSecondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = appString(R.string.call_log_call_back),
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tone.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = callDirectionIcon(info),
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = info.title,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(5.dp))
                Icon(
                    imageVector = if (info.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = metaColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = info.subtitle,
                    color = if (info.isMissed) colors.antiDeleteRed.copy(alpha = 0.85f) else metaColor,
                    fontSize = WuppTextSize.Label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = timeText,
                    color = metaColor,
                    fontSize = WuppTextSize.Caption,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Asks before calling back from a call in the chat, instead of calling on tap. The button for
 * the same kind of call as the one tapped comes first and is highlighted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallBackConfirmSheet(
    name: String,
    preferVideo: Boolean,
    avatar: @Composable () -> Unit,
    onCall: (isVideo: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (colors.isDark) Color(0xFF121518) else colors.elevatedBar
    ) {
        CallBackSheetContent(name = name, preferVideo = preferVideo, avatar = avatar, onCall = onCall)
    }
}

/** What the call-back sheet shows: photo, name, and the two call buttons. */
@Composable
internal fun CallBackSheetContent(
    name: String,
    preferVideo: Boolean,
    avatar: @Composable () -> Unit,
    onCall: (isVideo: Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        avatar()
        Text(
            text = name,
            color = colors.textPrimary,
            fontSize = WuppTextSize.TitleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            listOf(preferVideo, !preferVideo).forEach { isVideo ->
                CallBackSheetButton(
                    isVideo = isVideo,
                    primary = isVideo == preferVideo,
                    onClick = { onCall(isVideo) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CallBackSheetButton(
    isVideo: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val bg = if (primary) colors.accentGreen else colors.accentGreen.copy(alpha = 0.14f)
    val fg = if (primary) colors.accentGreen.contrastingContentColor() else colors.accentGreen
    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(WuppRadius.Large))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = appString(if (isVideo) R.string.chat_video_call else R.string.chat_voice_call),
            color = fg,
            fontSize = WuppTextSize.Body,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
