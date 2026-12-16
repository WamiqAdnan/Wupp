package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle as OutlinedAccountCircle
import androidx.compose.material.icons.outlined.Call as OutlinedCall
import androidx.compose.material.icons.outlined.Campaign as OutlinedCampaign
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DataUsage as OutlinedDataUsage
import androidx.compose.material.icons.outlined.Groups as OutlinedGroups
import androidx.compose.material.icons.outlined.Hub as OutlinedHub
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.AlertDialog
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableColumn
import com.wa.beastclient.R
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.appearance.mergeNavTabSubset
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

/** Filled icon shown for a selected bottom bar tab and the tab editor. */
internal fun navTabIcon(tabId: Int): ImageVector = when (tabId) {
    4 -> Icons.Rounded.Groups
    1 -> Icons.Rounded.DataUsage
    6 -> Icons.Rounded.Campaign
    2 -> Icons.Rounded.Hub
    5 -> Icons.Rounded.Call
    3 -> Icons.Rounded.AccountCircle
    else -> Icons.Rounded.ChatBubble
}

/** Outlined icon shown for an unselected bottom bar tab (Part C3 N4). */
internal fun navTabOutlinedIcon(tabId: Int): ImageVector = when (tabId) {
    4 -> Icons.Outlined.OutlinedGroups
    1 -> Icons.Outlined.OutlinedDataUsage
    6 -> Icons.Outlined.OutlinedCampaign
    2 -> Icons.Outlined.OutlinedHub
    5 -> Icons.Outlined.OutlinedCall
    3 -> Icons.Outlined.OutlinedAccountCircle
    else -> Icons.Outlined.ChatBubbleOutline
}

@Composable
internal fun navTabLabel(tabId: Int): String = when (tabId) {
    4 -> stringResource(R.string.nav_groups)
    1 -> stringResource(R.string.nav_updates)
    6 -> stringResource(R.string.nav_channels)
    2 -> stringResource(R.string.nav_communities)
    5 -> stringResource(R.string.nav_calls)
    3 -> stringResource(R.string.nav_you)
    else -> stringResource(R.string.nav_chats)
}

/**
 * Shows or hides one bottom bar tab. The Groups tab only exists while chats and groups are
 * split, and the Channels tab only while channels have their own tab, so showing or hiding
 * those also flips that setting through [onSetSeparateGroups] or [onSetSeparateChannels].
 * A hidden Channels tab puts channels back under Updates, like WhatsApp.
 */
fun setNavTabVisible(
    tabId: Int,
    visible: Boolean,
    onSetSeparateGroups: (Boolean) -> Unit,
    onSetSeparateChannels: (Boolean) -> Unit
) {
    when (tabId) {
        4 -> onSetSeparateGroups(visible)
        6 -> onSetSeparateChannels(visible)
    }
    HomeAppearanceManager.update { cfg ->
        cfg.copy(hiddenNavTabs = if (visible) cfg.hiddenNavTabs - tabId else cfg.hiddenNavTabs + tabId)
    }
}

private val EditorRowHeight = 52.dp
private val EditorRowGap = 4.dp

/**
 * Editor for the bottom navigation bar: drag the handle on the left of a row to reorder
 * tabs, and use the switch to show or hide a tab. Changes apply to the bar right away.
 * It is the one place to choose tabs: Groups and Channels are switched on here too.
 * [channelsAvailable] is false only while channels are hidden altogether.
 */
@Composable
fun NavBarEditorDialog(
    separateGroupsAndChats: Boolean,
    separateChannelsTab: Boolean,
    channelsAvailable: Boolean,
    onSetSeparateGroups: (Boolean) -> Unit,
    onSetSeparateChannels: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val haptics = LocalHapticFeedback.current
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()

    val savedRows = sanitizeNavTabOrder(appearance.navTabOrder).filter { it != 6 || channelsAvailable }
    var rows by remember { mutableStateOf(savedRows) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(savedRows) {
        if (!dragging) rows = savedRows
    }

    fun isVisible(tabId: Int): Boolean = when (tabId) {
        4 -> separateGroupsAndChats && 4 !in appearance.hiddenNavTabs
        6 -> separateChannelsTab && 6 !in appearance.hiddenNavTabs
        else -> tabId !in appearance.hiddenNavTabs
    }

    val visibleCount = rows.count { isVisible(it) }

    fun commitRows() {
        val finalRows = rows
        HomeAppearanceManager.update { cfg -> cfg.copy(navTabOrder = mergeNavTabSubset(cfg.navTabOrder, finalRows)) }
    }

    fun moveRow(tabId: Int, step: Int): Boolean {
        val from = rows.indexOf(tabId)
        val to = from + step
        if (from < 0 || to !in rows.indices) return false
        rows = rows.toMutableList().also { it[from] = it[to]; it[to] = tabId }
        return true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(stringResource(R.string.nav_edit_title), color = colors.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.nav_edit_hint),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall
                )
                Spacer(Modifier.height(10.dp))
                ReorderableColumn(
                    list = rows,
                    onSettle = { from, to ->
                        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
                        commitRows()
                    },
                    verticalArrangement = Arrangement.spacedBy(EditorRowGap),
                    onMove = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                ) { _, tabId, isDragging ->
                    // The library keeps each drag tied to its row until it settles, and the `dragging` guard
                    // above stops saved-order updates from swapping the list mid-drag (#389).
                    key(tabId) {
                        ReorderableItem {
                            val label = navTabLabel(tabId)
                            val visible = isVisible(tabId)
                            val moveUpLabel = stringResource(R.string.nav_edit_move_up)
                            val moveDownLabel = stringResource(R.string.nav_edit_move_down)
                            val handleLabel = stringResource(R.string.nav_edit_reorder_handle, label)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(EditorRowHeight)
                                    .graphicsLayer {
                                        shadowElevation = if (isDragging) 8.dp.toPx() else 0f
                                        shape = RoundedCornerShape(WuppRadius.Large)
                                    }
                                    .clip(RoundedCornerShape(WuppRadius.Large))
                                    .background(
                                        if (isDragging) colors.appSurface else colors.appSurface.copy(alpha = 0.55f)
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(48.dp)
                                        .fillMaxHeight()
                                        .semantics {
                                            contentDescription = handleLabel
                                            customActions = listOf(
                                                CustomAccessibilityAction(moveUpLabel) {
                                                    moveRow(tabId, -1).also { if (it) commitRows() }
                                                },
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    moveRow(tabId, 1).also { if (it) commitRows() }
                                                }
                                            )
                                        }
                                        .draggableHandle(
                                            onDragStarted = {
                                                dragging = true
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragStopped = { dragging = false }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = null,
                                        tint = if (isDragging) colors.accentGreen else colors.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .toggleable(
                                        value = visible,
                                        enabled = !(visible && visibleCount <= 1),
                                        role = Role.Switch,
                                        onValueChange = { checked ->
                                            setNavTabVisible(tabId, checked, onSetSeparateGroups, onSetSeparateChannels)
                                        }
                                    )
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = navTabIcon(tabId),
                                    contentDescription = null,
                                    tint = if (visible) colors.textPrimary else colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = label,
                                    color = if (visible) colors.textPrimary else colors.textSecondary,
                                    fontSize = WuppTextSize.BodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = visible,
                                    enabled = !(visible && visibleCount <= 1),
                                    onCheckedChange = null,
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = colors.accentGreen,
                                        checkedThumbColor = Color.White
                                    )
                                )
                            }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    HomeAppearanceManager.update { cfg ->
                        cfg.copy(hiddenNavTabs = emptySet(), navTabOrder = sanitizeNavTabOrder(emptyList()))
                    }
                }
            ) {
                Text(stringResource(R.string.nav_edit_restore), color = colors.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.nav_edit_done), color = colors.accentGreen)
            }
        }
    )
}
