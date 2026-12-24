package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

internal data class ChatSelectionState(
    val singleTarget: ChatEntity? = null,
    val multiSelectedJids: Set<String> = emptySet()
) {
    val hasAnySelection: Boolean
        get() = singleTarget != null || multiSelectedJids.isNotEmpty()

    val selectedCount: Int
        get() = when {
            multiSelectedJids.isNotEmpty() -> multiSelectedJids.size
            singleTarget != null -> 1
            else -> 0
        }

    fun isSelected(jid: String): Boolean =
        singleTarget?.jid == jid || jid in multiSelectedJids
}

internal fun applyChatLongPress(
    state: ChatSelectionState,
    target: ChatEntity,
    allChatsByJid: Map<String, ChatEntity> = emptyMap()
): ChatSelectionState {
    if (!state.hasAnySelection) {
        return ChatSelectionState(singleTarget = target, multiSelectedJids = emptySet())
    }
    return applyChatTapInSelection(state = state, target = target, allChatsByJid = allChatsByJid)
}

internal fun applyChatTapInSelection(
    state: ChatSelectionState,
    target: ChatEntity,
    allChatsByJid: Map<String, ChatEntity> = emptyMap()
): ChatSelectionState {
    if (state.multiSelectedJids.isNotEmpty()) {
        val next = if (target.jid in state.multiSelectedJids) {
            state.multiSelectedJids - target.jid
        } else {
            state.multiSelectedJids + target.jid
        }
        return when {
            next.isEmpty() -> ChatSelectionState()
            next.size == 1 -> {
                val remaining = allChatsByJid[next.first()]
                if (remaining != null) {
                    ChatSelectionState(singleTarget = remaining, multiSelectedJids = emptySet())
                } else {
                    ChatSelectionState(singleTarget = null, multiSelectedJids = next)
                }
            }
            else -> ChatSelectionState(singleTarget = null, multiSelectedJids = next)
        }
    }

    val single = state.singleTarget
    if (single != null) {
        return if (single.jid == target.jid) {
            ChatSelectionState()
        } else {
            ChatSelectionState(
                singleTarget = null,
                multiSelectedJids = linkedSetOf(single.jid, target.jid)
            )
        }
    }

    return state
}

internal enum class ChatContextMenuAction {
    PIN_UNPIN,
    MUTE_UNMUTE,
    MARK_UNREAD_READ,
    ARCHIVE_UNARCHIVE,
    FAVORITE_UNFAVORITE,
    QUICK_CONTROLS,
    SELECT,
    INFO,
    DELETE
}

internal data class ChatContextMenuLayout(
    val primaryActions: List<ChatContextMenuAction>,
    val moreActions: List<ChatContextMenuAction>
)

/** [canSelect] is for the chat preview: without it, the long press has already selected the chat. */
internal fun resolveChatContextMenuLayout(chat: ChatEntity, canSelect: Boolean = false): ChatContextMenuLayout {
    val isChannel = chat.jid.endsWith("@newsletter", ignoreCase = true)
    val primary = listOf(
        ChatContextMenuAction.PIN_UNPIN,
        ChatContextMenuAction.MUTE_UNMUTE,
        ChatContextMenuAction.MARK_UNREAD_READ,
        ChatContextMenuAction.DELETE,
        ChatContextMenuAction.INFO
    )
    val more = buildList {
        add(ChatContextMenuAction.ARCHIVE_UNARCHIVE)
        add(ChatContextMenuAction.FAVORITE_UNFAVORITE)
        if (!isChannel) {
            add(ChatContextMenuAction.QUICK_CONTROLS)
        }
        if (canSelect) {
            add(ChatContextMenuAction.SELECT)
        }
    }
    return ChatContextMenuLayout(primaryActions = primary, moreActions = more)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingChatSelectionMenuOverlay(
    targetChat: ChatEntity?,
    rowBoundsInRoot: Rect?,
    overlayOriginInRoot: Offset,
    overlaySizePx: IntSize,
    backdropState: WuppBackdropState?,
    classicMode: Boolean = LocalWuppClassicUi.current,
    onDismiss: () -> Unit,
    onAction: (ChatEntity, ChatContextMenuAction) -> Unit
) {
    val colors = LocalWaColors.current
    val density = LocalDensity.current
    var lastTarget by remember { mutableStateOf<ChatEntity?>(null) }

    LaunchedEffect(targetChat) {
        if (targetChat != null) lastTarget = targetChat
    }

    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = targetChat != null,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(motion.fastEffectsSpec()),
        exit = fadeOut(motion.fastEffectsSpec())
    ) {
        val target = targetChat ?: lastTarget
        var menuSizePx by remember(target?.jid) { mutableStateOf(IntSize.Zero) }

        // Dim the list so the menu reads clearly, keeping the long-pressed chat bright. Only
        // draws: taps and scrolls still pass through to multi-select more rows directly.
        val scrimHoleRadiusPx = with(density) { 16.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .popupFocusScrim(
                    color = Color.Black.copy(alpha = resolvePopupScrimAlpha(colors.isDark)),
                    holeCornerRadiusPx = scrimHoleRadiusPx
                ) {
                    rowBoundsInRoot?.translate(-overlayOriginInRoot.x, -overlayOriginInRoot.y)
                }
        ) {
            if (target != null) {
                val overlayW = overlaySizePx.width
                val overlayH = overlaySizePx.height
                val marginPx = with(density) { 14.dp.roundToPx() }
                val gapPx = with(density) { 8.dp.roundToPx() }
                val topSafePx = with(density) { 8.dp.roundToPx() }
                val bottomSafePx = with(density) { 14.dp.roundToPx() }

                val rTop = if (rowBoundsInRoot != null && overlayH > 0) {
                    (rowBoundsInRoot.top - overlayOriginInRoot.y).toInt()
                } else {
                    (overlayH * 0.22f).toInt()
                }
                val rBottom = if (rowBoundsInRoot != null && overlayH > 0) {
                    (rowBoundsInRoot.bottom - overlayOriginInRoot.y).toInt()
                } else {
                    (overlayH * 0.34f).toInt()
                }

                val estMenuW = if (menuSizePx.width > 0) menuSizePx.width else with(density) { 222.dp.roundToPx() }
                val estMenuH = if (menuSizePx.height > 0) menuSizePx.height else with(density) { 336.dp.roundToPx() }
                val maxMenuY = (overlayH - bottomSafePx - estMenuH).coerceAtLeast(topSafePx)
                val maxMenuX = (overlayW - marginPx - estMenuW).coerceAtLeast(marginPx)

                val roomBelow = overlayH - bottomSafePx - (rBottom + gapPx)
                val roomAbove = rTop - topSafePx - gapPx
                val menuY = when {
                    roomBelow >= estMenuH -> (rBottom + gapPx).coerceIn(topSafePx, maxMenuY)
                    roomAbove >= estMenuH -> (rTop - gapPx - estMenuH).coerceIn(topSafePx, maxMenuY)
                    else -> (rBottom + gapPx).coerceIn(topSafePx, maxMenuY)
                }
                val menuX = with(density) { 16.dp.roundToPx() }.coerceIn(marginPx, maxMenuX)

                val maxMenuHeightDp = with(density) {
                    (overlayH - topSafePx - bottomSafePx)
                        .coerceAtLeast(220.dp.roundToPx())
                        .toDp()
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(menuX, menuY) }
                        .onSizeChanged { menuSizePx = it }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .animateEnterExit(
                            enter = scaleIn(
                                animationSpec = motion.fastSpatialSpec(),
                                initialScale = 0.88f
                            ),
                            exit = scaleOut(
                                animationSpec = motion.fastEffectsSpec(),
                                targetScale = 0.92f
                            )
                        )
                ) {
                    ChatContextMenuCard(
                        chat = target,
                        maxHeight = maxMenuHeightDp,
                        backdropState = backdropState,
                        classicMode = classicMode,
                        onAction = { action ->
                            onDismiss()
                            onAction(target, action)
                        }
                    )
                }
            }
        }
    }
}

/**
 * The long-press menu of a chat, in the look of the message menu. The same one opens on a chat
 * row and under the chat preview.
 */
@Composable
internal fun ChatContextMenuCard(
    chat: ChatEntity,
    maxHeight: Dp,
    backdropState: WuppBackdropState?,
    classicMode: Boolean,
    onAction: (ChatContextMenuAction) -> Unit,
    modifier: Modifier = Modifier,
    canSelect: Boolean = false
) {
    val colors = LocalWaColors.current
    var showOverflow by remember(chat.jid) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    // On a small screen the extra rows open below the edge; follow them so "More" visibly does something.
    LaunchedEffect(showOverflow, scroll.maxValue) {
        if (showOverflow) scroll.animateScrollTo(scroll.maxValue)
    }
    // Blur is only real when the backdrop is live (not in Smooth mode), whatever the
    // Android version (#485).
    val hasLiveGlass = !classicMode && backdropState?.live == true
    val textColor = if (colors.isDark) Color(0xFFF3F5F7) else colors.textPrimary
    val deleteRed = if (colors.isDark) Color(0xFFD92626) else Color(0xFFD32F2F)
    val shape = RoundedCornerShape(WuppRadius.Sheet)
    val layout = remember(chat.jid, canSelect) { resolveChatContextMenuLayout(chat, canSelect) }

    WuppGlassContainer(
        modifier = modifier.width(222.dp),
        shape = shape,
        colors = colors,
        elevation = 16.dp,
        backdropState = backdropState,
        blurRadius = 18.dp,
        refractionHeight = 10.dp,
        refractionAmount = 20.dp,
        surfaceTintOverride = if (colors.isDark) Color(0xFF2B2E33) else Color(0xFFF8FAFC),
        surfaceAlphaOverride = resolvePopupGlassAlpha(colors.isDark, liveBlur = hasLiveGlass),
        rimAlpha = glassRimAlpha(colors.isDark),
        classicMode = classicMode
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .border(
                    width = 0.55.dp,
                    color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f),
                    shape = shape
                )
                .verticalScroll(scroll)
                .padding(vertical = 10.dp)
        ) {
            layout.primaryActions.forEach { action ->
                ChatContextMenuRow(
                    chat = chat,
                    action = action,
                    label = chatActionLabel(chat, action),
                    tint = if (action == ChatContextMenuAction.DELETE) deleteRed else textColor,
                    onClick = { onAction(action) }
                )
            }
            ChatContextMenuRow(
                chat = chat,
                action = null,
                label = appString(
                    if (showOverflow) R.string.chat_context_selection_menu_less else R.string.full_screen_status_viewer_more
                ),
                tint = textColor,
                onClick = { showOverflow = !showOverflow }
            )
            AnimatedVisibility(visible = showOverflow) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.12f) else colors.divider,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    layout.moreActions.forEach { action ->
                        ChatContextMenuRow(
                            chat = chat,
                            action = action,
                            label = chatActionLabel(chat, action),
                            tint = if (action == ChatContextMenuAction.QUICK_CONTROLS) colors.accentGreen else textColor,
                            verticalPadding = 11.5.dp,
                            iconSize = 21.dp,
                            onClick = { onAction(action) }
                        )
                    }
                }
            }
        }
    }
}

/** One row of the menu. No [action] means the "More" row. */
@Composable
private fun ChatContextMenuRow(
    chat: ChatEntity,
    action: ChatContextMenuAction?,
    label: String,
    tint: Color,
    verticalPadding: Dp = 12.5.dp,
    iconSize: Dp = 22.dp,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 20.dp, top = verticalPadding, bottom = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ChatContextActionGlyph(
            action = action,
            chat = chat,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
        Text(
            text = label,
            color = tint,
            fontSize = WuppTextSize.Title,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun chatActionLabel(chat: ChatEntity, action: ChatContextMenuAction): String = when (action) {
    ChatContextMenuAction.PIN_UNPIN -> stringResource(
        if (chat.isPinned) R.string.chat_action_unpin else R.string.chat_action_pin
    )
    ChatContextMenuAction.MUTE_UNMUTE -> stringResource(
        if (chat.isMuted) R.string.chat_action_unmute else R.string.chat_action_mute
    )
    ChatContextMenuAction.MARK_UNREAD_READ -> stringResource(
        if (chat.unreadCount > 0) R.string.chat_peek_mark_read else R.string.chat_peek_mark_unread
    )
    ChatContextMenuAction.ARCHIVE_UNARCHIVE -> stringResource(
        if (chat.isArchived) R.string.chat_action_unarchive else R.string.chat_action_archive
    )
    ChatContextMenuAction.FAVORITE_UNFAVORITE -> stringResource(
        if (chat.isFavorite) R.string.chat_peek_remove_favorite else R.string.chat_peek_add_favorite
    )
    ChatContextMenuAction.QUICK_CONTROLS -> appString(R.string.chat_context_selection_menu_quick_controls)
    ChatContextMenuAction.SELECT -> stringResource(R.string.chat_peek_select)
    ChatContextMenuAction.INFO -> appString(R.string.chat_context_selection_menu_info)
    ChatContextMenuAction.DELETE -> stringResource(R.string.chat_peek_delete)
}

@Composable
private fun ChatContextActionGlyph(
    action: ChatContextMenuAction?,
    chat: ChatEntity,
    tint: Color,
    modifier: Modifier = Modifier
) {
    when (action) {
        ChatContextMenuAction.DELETE -> {
            Canvas(modifier = modifier) {
                val w = size.width
                val h = size.height
                val sw = (w * 0.075f).coerceAtLeast(1.45f)
                val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.18f, h * 0.26f),
                    end = Offset(w * 0.82f, h * 0.26f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                val handle = Path().apply {
                    moveTo(w * 0.38f, h * 0.26f)
                    lineTo(w * 0.38f, h * 0.18f)
                    quadraticTo(w * 0.38f, h * 0.14f, w * 0.43f, h * 0.14f)
                    lineTo(w * 0.57f, h * 0.14f)
                    quadraticTo(w * 0.62f, h * 0.14f, w * 0.62f, h * 0.18f)
                    lineTo(w * 0.62f, h * 0.26f)
                }
                drawPath(path = handle, color = tint, style = stroke)
                val bin = Path().apply {
                    moveTo(w * 0.26f, h * 0.26f)
                    lineTo(w * 0.30f, h * 0.80f)
                    quadraticTo(w * 0.31f, h * 0.86f, w * 0.37f, h * 0.86f)
                    lineTo(w * 0.63f, h * 0.86f)
                    quadraticTo(w * 0.69f, h * 0.86f, w * 0.70f, h * 0.80f)
                    lineTo(w * 0.74f, h * 0.26f)
                }
                drawPath(path = bin, color = tint, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.43f, h * 0.40f),
                    end = Offset(w * 0.44f, h * 0.73f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.57f, h * 0.40f),
                    end = Offset(w * 0.56f, h * 0.73f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
        }
        ChatContextMenuAction.INFO -> {
            Canvas(modifier = modifier) {
                val w = size.width
                val h = size.height
                val sw = (w * 0.075f).coerceAtLeast(1.45f)
                val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawCircle(
                    color = tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    radius = sw * 0.58f,
                    center = Offset(w * 0.50f, h * 0.34f)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.50f, h * 0.46f),
                    end = Offset(w * 0.50f, h * 0.69f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
        }
        null -> {
            Canvas(modifier = modifier) {
                val w = size.width
                val h = size.height
                val sw = (w * 0.075f).coerceAtLeast(1.45f)
                val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawCircle(
                    color = tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = stroke
                )
                val dotR = sw * 0.65f
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.34f, h * 0.50f))
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.50f, h * 0.50f))
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.66f, h * 0.50f))
            }
        }
        ChatContextMenuAction.PIN_UNPIN -> Icon(
            imageVector = Icons.Rounded.PushPin,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.MUTE_UNMUTE -> Icon(
            imageVector = if (chat.isMuted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.MARK_UNREAD_READ -> Icon(
            imageVector = if (chat.unreadCount > 0) Icons.Rounded.MarkChatRead else Icons.Rounded.MarkChatUnread,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.ARCHIVE_UNARCHIVE -> Icon(
            imageVector = if (chat.isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.FAVORITE_UNFAVORITE -> Icon(
            imageVector = if (chat.isFavorite) Icons.Rounded.StarOutline else Icons.Rounded.Star,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.QUICK_CONTROLS -> Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
        ChatContextMenuAction.SELECT -> Icon(
            imageVector = Icons.Rounded.CheckCircleOutline,
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
    }
}
