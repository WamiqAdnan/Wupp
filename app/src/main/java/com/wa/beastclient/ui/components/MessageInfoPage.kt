package com.wa.beastclient.ui.components

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.GroupReceiptEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.ui.ResolvedParticipantUi
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Message info as its own full-screen page, like WhatsApp: the message itself on the chat
 * wallpaper at the top, then when it was read and delivered. Slides in from the side and
 * follows the back gesture, like any other screen in the app.
 *
 * [wallpaper] and [bubble] come from the chat, so the message looks exactly as it does there.
 */
@Composable
internal fun MessageInfoPage(
    msg: ChatMessage,
    isGroup: Boolean,
    groupReceipts: List<GroupReceiptEntity>,
    showSeconds: Boolean,
    use24Hour: Boolean,
    onDismiss: () -> Unit,
    wallpaper: @Composable (Modifier) -> Unit,
    bubble: @Composable () -> Unit,
    mono: FontFamily = FontFamily.Monospace,
    participantMeta: Map<String, ResolvedParticipantUi> = emptyMap(),
    chatsByJid: Map<String, ChatEntity> = emptyMap(),
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    senderPushByJid: Map<String, String> = emptyMap(),
    ownJid: String = "",
    ownLid: String = "",
    isDestinationReady: Boolean = true
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val colors = LocalWaColors.current
        val context = LocalContext.current
        val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
        val reducedMotion = remember(appearance.reducedMotion, context) {
            HomeAppearanceManager.isReducedMotionEffective(context, appearance)
        }
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                // A page, not a pop-up: nothing dims the chat while it slides in or out.
                window.setDimAmount(0f)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !colors.isDark
                    isAppearanceLightNavigationBars = !colors.isDark
                }
            }
        }

        // 1 = off the trailing edge, 0 = fully shown. The back gesture drags it directly.
        val slide = remember { Animatable(1f) }
        var isPredictiveBack by remember { mutableStateOf(false) }
        val latestReady by androidx.compose.runtime.rememberUpdatedState(isDestinationReady)
        val scope = rememberCoroutineScope()
        LaunchedEffect(Unit) {
            WuppMotion.awaitDestinationReady(
                isAlreadyReady = { latestReady },
                prepare = {
                    androidx.compose.runtime.snapshotFlow { latestReady }.first { it }
                }
            )
            slide.animateTo(
                targetValue = 0f,
                animationSpec = if (reducedMotion) WuppMotion.reducedFadeEnterSpec() else WuppMotion.screenSpec()
            )
        }
        val close: () -> Unit = {
            scope.launch {
                isPredictiveBack = false
                slide.animateTo(
                    targetValue = 1f,
                    animationSpec = if (reducedMotion) WuppMotion.reducedFadeExitSpec() else WuppMotion.screenPopSpec()
                )
                onDismiss()
            }
        }
        PredictiveBackHandler { progress ->
            var receivedProgress = false
            var lastProgress = slide.value
            var lastTimeNanos = System.nanoTime()
            var velocityPerSec = 0f
            try {
                progress.collect { event ->
                    if (!receivedProgress) {
                        receivedProgress = true
                        isPredictiveBack = true
                    }
                    val now = System.nanoTime()
                    val dtSec = (now - lastTimeNanos) / 1_000_000_000f
                    if (dtSec > 0.001f) {
                        velocityPerSec = (event.progress - lastProgress) / dtSec
                        lastTimeNanos = now
                        lastProgress = event.progress
                    }
                    slide.snapTo(event.progress)
                }
                if (reducedMotion) {
                    slide.animateTo(1f, WuppMotion.reducedFadeExitSpec())
                } else if (receivedProgress) {
                    // Carry finger release velocity smoothly into springGesture (Part C3 N3).
                    slide.animateTo(
                        targetValue = 1f,
                        animationSpec = WuppMotion.springGesture(),
                        initialVelocity = velocityPerSec.coerceAtLeast(0f)
                    )
                } else {
                    slide.animateTo(1f, WuppMotion.screenPopSpec())
                }
                onDismiss()
            } catch (e: CancellationException) {
                val cancelVelocity = velocityPerSec.coerceAtMost(0f)
                scope.launch {
                    if (reducedMotion) {
                        slide.animateTo(0f, WuppMotion.reducedFadeEnterSpec())
                    } else {
                        slide.animateTo(
                            targetValue = 0f,
                            animationSpec = WuppMotion.springGesture(),
                            initialVelocity = cancelVelocity
                        )
                    }
                    isPredictiveBack = false
                }
                throw e
            }
        }

        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = constraints.maxWidth.toFloat()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = slide.value
                        if (reducedMotion) {
                            alpha = (1f - p).coerceIn(0f, 1f)
                            translationX = 0f
                            scaleX = 1f
                            scaleY = 1f
                            shape = RectangleShape
                            clip = false
                        } else {
                            alpha = 1f
                            translationX = p * widthPx * if (isRtl) -1f else 1f
                            val backProgress = if (isPredictiveBack) p else 0f
                            val scale = WuppMotion.predictiveBackScale(backProgress, reducedMotion)
                            scaleX = scale
                            scaleY = scale
                            val cornerFraction = WuppMotion.predictiveBackCornerFraction(backProgress, reducedMotion)
                            if (cornerFraction > 0.001f) {
                                shape = RoundedCornerShape(WuppMotion.PREDICTIVE_BACK_CORNER_RADIUS * cornerFraction)
                                clip = true
                            } else {
                                shape = RectangleShape
                                clip = false
                            }
                        }
                    }
                    .background(colors.appSurface)
            ) {
                MessageInfoContent(
                    msg = msg,
                    isGroup = isGroup,
                    groupReceipts = groupReceipts,
                    showSeconds = showSeconds,
                    use24Hour = use24Hour,
                    onBack = close,
                    wallpaper = wallpaper,
                    bubble = bubble,
                    mono = mono,
                    participantMeta = participantMeta,
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    senderPushByJid = senderPushByJid,
                    ownJid = ownJid,
                    ownLid = ownLid
                )
            }
        }
    }
}

/** The page itself, without the window and motion (also used by screenshot tests). */
@Composable
internal fun MessageInfoContent(
    msg: ChatMessage,
    isGroup: Boolean,
    groupReceipts: List<GroupReceiptEntity>,
    showSeconds: Boolean,
    use24Hour: Boolean,
    onBack: () -> Unit,
    wallpaper: @Composable (Modifier) -> Unit,
    bubble: @Composable () -> Unit,
    mono: FontFamily = FontFamily.Monospace,
    participantMeta: Map<String, ResolvedParticipantUi> = emptyMap(),
    chatsByJid: Map<String, ChatEntity> = emptyMap(),
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    senderPushByJid: Map<String, String> = emptyMap(),
    ownJid: String = "",
    ownLid: String = ""
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val rank = WaDao.deliveryRank(msg.deliveryStatus)
    val isVoice = msg.msgType.uppercase() in setOf("PTT", "AUDIO")
    val lidToPn = WaRealtimeService.persistedLidToPn
    val dividerColor = colors.textSecondary.copy(alpha = 0.14f)
    val now = remember { System.currentTimeMillis() }
    fun whenText(ms: Long): String =
        formatInfoDateTime(ms, nowMs = now, includeSeconds = showSeconds, use24Hour = use24Hour)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Top bar and the message, on the chat's own wallpaper.
        Box(modifier = Modifier.fillMaxWidth()) {
            wallpaper(Modifier.matchParentSize())
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(64.dp)
                        .padding(start = 4.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = appString(R.string.full_screen_status_viewer_back),
                            tint = colors.textPrimary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.ui_message_info_message_info),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Headline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(color = dividerColor)
                Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
                    bubble()
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (msg.isFromMe && !isGroup) {
            // Same order as WhatsApp: the furthest step first.
            if (isVoice) {
                InfoStatusRow(
                    icon = { Icon(Icons.Rounded.Mic, null, tint = colors.blueTick, modifier = Modifier.size(18.dp)) },
                    label = stringResource(R.string.message_info_played),
                    value = reachedText(msg.playedAt, rank >= 4, ::whenText)
                )
                InfoDivider(dividerColor)
            }
            InfoStatusRow(
                icon = { DeliveryTickIcon(status = "READ", mutedColor = colors.textSecondary) },
                label = stringResource(R.string.message_info_read),
                value = reachedText(msg.readAt, rank >= 3, ::whenText)
            )
            InfoDivider(dividerColor)
            InfoStatusRow(
                icon = { DeliveryTickIcon(status = "DELIVERED", mutedColor = colors.textSecondary) },
                label = stringResource(R.string.message_info_delivered),
                value = reachedText(msg.deliveredAt, rank >= 2, ::whenText)
            )
        } else if (msg.isFromMe) {
            val receipts = ParticipantDisplayResolver.deduplicateGroupReceipts(
                receipts = groupReceipts,
                participantMeta = participantMeta,
                lidToPn = lidToPn,
                ownJid = ownJid,
                ownLid = ownLid
            )
            // Each person shows once, under the furthest step they reached.
            val played = receipts.filter { WaDao.deliveryRank(it.status) >= 4 }
            val read = receipts.filter { WaDao.deliveryRank(it.status) == 3 }
            val delivered = receipts.filter { WaDao.deliveryRank(it.status) == 2 }
            val sections = buildList {
                if (isVoice) add(Triple(R.string.message_info_played_by, "PLAYED", played))
                add(Triple(R.string.message_info_read_by, "READ", if (isVoice) read else read + played))
                add(Triple(R.string.message_info_delivered_to, "DELIVERED", delivered))
            }
            sections.forEachIndexed { index, (titleRes, status, people) ->
                if (index > 0) InfoDivider(dividerColor)
                InfoStatusRow(
                    icon = {
                        if (status == "PLAYED") {
                            Icon(Icons.Rounded.Mic, null, tint = colors.blueTick, modifier = Modifier.size(18.dp))
                        } else {
                            DeliveryTickIcon(status = status, mutedColor = colors.textSecondary)
                        }
                    },
                    label = stringResource(titleRes),
                    value = if (people.isEmpty()) NOT_YET else null
                )
                people.sortedByDescending { it.timestamp }.forEach { r ->
                    val person = ParticipantDisplayResolver.resolve(
                        rawJidOrText = r.participantJid,
                        explicitName = r.participantName,
                        isSelf = false,
                        ownJid = ownJid,
                        ownLid = ownLid,
                        participantMeta = participantMeta,
                        chatsByJid = chatsByJid,
                        contactsByJid = contactsByJid,
                        senderPushByJid = senderPushByJid,
                        lidToPn = lidToPn,
                        prefixPushWithTilde = false
                    )
                    InfoPersonRow(
                        jid = r.participantJid,
                        avatarPath = person.avatarPath,
                        name = person.primary,
                        value = whenText(r.timestamp)
                    )
                }
            }
        } else {
            InfoStatusRow(
                icon = null,
                label = stringResource(R.string.message_info_received),
                value = whenText(msg.timestamp)
            )
        }

        if (msg.isEdited) {
            InfoDivider(dividerColor)
            InfoStatusRow(
                icon = { Icon(Icons.Rounded.Edit, null, tint = colors.textSecondary, modifier = Modifier.size(17.dp)) },
                label = stringResource(R.string.ui_chat_peek_popup_edited),
                value = if (msg.editedAt > 0L) whenText(msg.editedAt) else null
            )
        }
        if (msg.isDeletedBySender) {
            InfoDivider(dividerColor)
            InfoStatusRow(
                icon = { DeletedMark(description = "") },
                label = stringResource(R.string.message_history_deleted),
                value = if (msg.deletedAt > 0L) whenText(msg.deletedAt) else null
            )
        }

        // For bug reports: tap to copy. Kept small and last.
        Spacer(Modifier.height(20.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    clipboard.setText(AnnotatedString(msg.id))
                    Toast.makeText(context, appString(R.string.message_info_message_id_copied), Toast.LENGTH_SHORT).show()
                }
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Text(
                text = stringResource(R.string.ui_message_info_message_id),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label
            )
            Text(
                text = msg.id,
                color = colors.textSecondary.copy(alpha = 0.8f),
                fontFamily = mono,
                fontSize = WuppTextSize.Label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

/** Shown where a step hasn't happened yet. */
private const val NOT_YET = "—"

/** The time a step happened; just the label (null) when it happened but no time was saved. */
private fun reachedText(atMs: Long, reached: Boolean, format: (Long) -> String): String? = when {
    atMs > 0L -> format(atMs)
    reached -> null
    else -> NOT_YET
}

@Composable
private fun InfoStatusRow(
    icon: (@Composable () -> Unit)?,
    label: String,
    value: String?
) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Box(modifier = Modifier.width(22.dp), contentAlignment = Alignment.CenterStart) { icon() }
                Spacer(Modifier.width(8.dp))
            }
            Text(text = label, color = colors.textPrimary, fontSize = WuppTextSize.TitleLarge)
        }
        if (value != null) {
            Spacer(Modifier.height(2.dp))
            Text(text = value, color = colors.textSecondary, fontSize = WuppTextSize.BodyLarge)
        }
    }
}

@Composable
private fun InfoPersonRow(jid: String, avatarPath: String?, name: String, value: String) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ContactAvatar(jid = jid, avatarPath = avatarPath, isGroup = false, size = 42.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = colors.textPrimary,
                fontSize = WuppTextSize.Title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = value, color = colors.textSecondary, fontSize = WuppTextSize.Body)
        }
    }
}

@Composable
private fun InfoDivider(color: androidx.compose.ui.graphics.Color) {
    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = color)
}

/**
 * "Today, 7:13 PM", "Yesterday, 7:13 PM", "Monday, 7:13 PM" within a week, then the date.
 * Same day words as the chat list.
 */
internal fun formatInfoDateTime(
    epochMs: Long,
    nowMs: Long,
    includeSeconds: Boolean,
    use24Hour: Boolean
): String {
    if (epochMs <= 0L) return ""
    val ms = if (epochMs < 10_000_000_000L) epochMs * 1000L else epochMs
    val clock = formatMessageClock(ms, includeSeconds = includeSeconds, use24Hour = use24Hour)
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val dayMs = 24L * 60L * 60L * 1000L
    val startOfDay = today.timeInMillis
    val day = when {
        ms >= startOfDay -> appString(R.string.chat_today)
        ms >= startOfDay - dayMs -> appString(R.string.chat_yesterday)
        ms >= startOfDay - 6 * dayMs -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(ms))
        then.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
            SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMMd"), Locale.getDefault()).format(Date(ms))
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault()).format(Date(ms))
    }
    return appString(R.string.message_info_day_time, day, clock)
}

internal fun formatMessageDateTime(
    epochMs: Long,
    showSeconds: Boolean,
    use24Hour: Boolean
): String {
    if (epochMs <= 0L) return ""
    val normalizedMs = if (epochMs < 10_000_000_000L) epochMs * 1000L else epochMs
    val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(normalizedMs))
    val clockStr = formatMessageClock(normalizedMs, includeSeconds = showSeconds, use24Hour = use24Hour)
    return if (clockStr.isNotBlank()) "$dateStr · $clockStr" else dateStr
}
