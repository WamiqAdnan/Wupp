package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatTextdirectionLToR
import androidx.compose.material.icons.rounded.FormatTextdirectionRToL
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.R
import com.wa.beastclient.domain.stealth.ChatTextDirection
import com.wa.beastclient.domain.stealth.EffectiveChatPrivacy
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource

/**
 * Unified Watusi-style Per-Chat Quick Controls sheet organizing receipts, typing visibility,
 * pin/mute/favorite/lock toggles, gallery visibility, wallpaper, and saved chat history in one place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerChatQuickControlsSheet(
    chat: ChatEntity?,
    chatJid: String,
    effectivePrivacy: EffectiveChatPrivacy?,
    stealthConfig: GlobalStealthConfig,
    savedHistoryCount: Int = 0,
    onSavePrivacyOverride: (sendRead: Boolean, sendPlayed: Boolean, sendTyping: Boolean) -> Unit,
    onClearPrivacyOverride: () -> Unit,
    onSetGalleryVisibility: (Boolean?) -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLock: () -> Unit,
    onOpenWallpaper: (() -> Unit)? = null,
    onOpenChatHistory: (() -> Unit)? = null,
    onSetHideChatNames: ((Boolean) -> Unit)? = null,
    onSetHideChatDps: ((Boolean) -> Unit)? = null,
    onSetHideChatNamesAndDps: ((Boolean) -> Unit)? = null,
    onSetTextDirection: ((ChatTextDirection) -> Unit)? = null,
    onSetKeepHistory: ((Boolean) -> Unit)? = null,
    contactsByJid: Map<String, com.wa.beastclient.data.db.ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = emptyMap(),
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sendRead by remember(effectivePrivacy) { mutableStateOf(effectivePrivacy?.sendReadReceipts ?: false) }
    var sendPlayed by remember(effectivePrivacy) { mutableStateOf(effectivePrivacy?.sendPlayedReceipts ?: false) }
    var sendTyping by remember(effectivePrivacy) { mutableStateOf(effectivePrivacy?.sendChatPresence ?: false) }

    val displayName = remember(chat, chatJid, contactsByJid, lidToPn) {
        val cleanJid = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(chatJid)
        com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
            jid = chatJid,
            explicitName = chat?.name.orEmpty(),
            chatsByJid = if (chat != null) mapOf(cleanJid to chat) else emptyMap(),
            contactsByJid = contactsByJid,
            lidToPn = lidToPn,
            isGroup = chat?.isGroup == true
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.elevatedBar
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Contact Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ContactAvatar(
                    jid = chatJid,
                    avatarPath = chat?.avatarPath,
                    isGroup = chat?.isGroup == true,
                    size = 44.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (effectivePrivacy?.hasCustomOverride == true) {
                            appString(R.string.per_chat_quick_controls_quick_controls_custom_privacy_active)
                        } else {
                            appString(R.string.per_chat_quick_controls_quick_controls_using_global_stealth_defaults)
                        },
                        color = if (effectivePrivacy?.hasCustomOverride == true) colors.accentGreen else colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            }

            // One-tap Thread Action Chips
            if (chat != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickControlTile(
                        icon = Icons.Rounded.PushPin,
                        label = if (chat.isPinned) appString(R.string.message_info_pinned) else appString(R.string.pin_message),
                        active = chat.isPinned,
                        onClick = onTogglePin,
                        modifier = Modifier.weight(1f)
                    )
                    QuickControlTile(
                        icon = if (chat.isMuted) Icons.Rounded.NotificationsOff else Icons.Rounded.Notifications,
                        label = if (chat.isMuted) appString(R.string.per_chat_quick_controls_muted) else appString(R.string.per_chat_quick_controls_mute),
                        active = chat.isMuted,
                        onClick = onToggleMute,
                        modifier = Modifier.weight(1f)
                    )
                    QuickControlTile(
                        icon = if (chat.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = if (chat.isFavorite) appString(R.string.per_chat_quick_controls_starred) else appString(R.string.per_chat_quick_controls_fav),
                        active = chat.isFavorite,
                        onClick = onToggleFavorite,
                        modifier = Modifier.weight(1f)
                    )
                    QuickControlTile(
                        icon = if (chat.isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        label = if (chat.isLocked) appString(R.string.home_filter_locked) else appString(R.string.per_chat_quick_controls_lock),
                        active = chat.isLocked,
                        onClick = onToggleLock,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(color = colors.divider)

            // Per-Chat Privacy Toggles
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Shield, null, tint = colors.accentGreen, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.ui_per_chat_quick_controls_privacy_for_this_chat),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_per_chat_quick_controls_send_read_receipts_blue_ticks), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                Switch(
                    checked = sendRead,
                    onCheckedChange = { sendRead = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_per_chat_quick_controls_send_audio_played_receipts), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                Switch(
                    checked = sendPlayed,
                    onCheckedChange = { sendPlayed = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_per_chat_quick_controls_send_live_typing_recording), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                Switch(
                    checked = sendTyping,
                    onCheckedChange = { sendTyping = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                )
            }

            if (onSetHideChatNamesAndDps != null || onSetHideChatNames != null || onSetHideChatDps != null) {
                HorizontalDivider(color = colors.divider)
                Text(
                    text = stringResource(R.string.ui_per_chat_quick_controls_chat_screen_privacy),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (onSetHideChatNamesAndDps != null) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_per_chat_quick_controls_hide_names_dps_in_chats), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                        Switch(
                            checked = stealthConfig.hidesNamesIn(chatJid) && stealthConfig.hidesDpsIn(chatJid),
                            onCheckedChange = onSetHideChatNamesAndDps,
                            colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                        )
                    }
                }
                if (onSetHideChatNames != null) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_per_chat_quick_controls_hide_contact_names), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                        Switch(
                            checked = stealthConfig.hidesNamesIn(chatJid),
                            onCheckedChange = onSetHideChatNames,
                            colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                        )
                    }
                }
                if (onSetHideChatDps != null) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_per_chat_quick_controls_hide_profile_pictures_dps), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                        Switch(
                            checked = stealthConfig.hidesDpsIn(chatJid),
                            onCheckedChange = onSetHideChatDps,
                            colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                        )
                    }
                }
            }

            if (onSetKeepHistory != null && stealthConfig.antiDeleteEnabled) {
                HorizontalDivider(color = colors.divider)
                // Turn off for groups where bots keep editing or deleting (#403).
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.per_chat_keep_history_title), color = colors.textPrimary, fontSize = WuppTextSize.Body)
                        Text(stringResource(R.string.per_chat_keep_history_subtitle), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                    }
                    Switch(
                        checked = stealthConfig.keepsHistoryFor(chatJid),
                        onCheckedChange = onSetKeepHistory,
                        colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                    )
                }
            }

            if (onSetTextDirection != null) {
                HorizontalDivider(color = colors.divider)
                val currentDirection = StealthMatrixManager.getPerChatTextDirection(chatJid, stealthConfig)
                Text(
                    text = stringResource(R.string.chat_text_direction_title),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.chat_text_direction_hint),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickControlTile(
                        icon = Icons.Rounded.Translate,
                        label = stringResource(R.string.chat_text_direction_auto),
                        active = currentDirection == ChatTextDirection.AUTO,
                        onClick = { onSetTextDirection(ChatTextDirection.AUTO) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickControlTile(
                        icon = Icons.Rounded.FormatTextdirectionRToL,
                        label = stringResource(R.string.chat_text_direction_rtl),
                        active = currentDirection == ChatTextDirection.RTL,
                        onClick = { onSetTextDirection(ChatTextDirection.RTL) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickControlTile(
                        icon = Icons.Rounded.FormatTextdirectionLToR,
                        label = stringResource(R.string.chat_text_direction_ltr),
                        active = currentDirection == ChatTextDirection.LTR,
                        onClick = { onSetTextDirection(ChatTextDirection.LTR) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(color = colors.divider)

            ChatMediaVisibilitySelector(
                selectedOverride = StealthMatrixManager.getChatGalleryOverride(chatJid, stealthConfig),
                globalDefaultVisible = stealthConfig.mediaVisibilityInGallery,
                onSelectOverride = onSetGalleryVisibility
            )

            // Shortcuts to Saved Chat History & Per-Chat Wallpaper
            if (onOpenWallpaper != null || onOpenChatHistory != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onOpenWallpaper != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenWallpaper()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Wallpaper, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(stringResource(R.string.ui_per_chat_quick_controls_wallpaper), fontSize = WuppTextSize.BodySmall)
                        }
                    }
                    if (onOpenChatHistory != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenChatHistory()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.History, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(appString(R.string.per_chat_quick_controls_saved, savedHistoryCount), fontSize = WuppTextSize.BodySmall)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onClearPrivacyOverride()
                        onSetGalleryVisibility(null)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.ui_per_chat_quick_controls_use_global_default), fontSize = WuppTextSize.BodySmall)
                }
                Button(
                    onClick = {
                        onSavePrivacyOverride(sendRead, sendPlayed, sendTyping)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.ui_per_chat_quick_controls_save_controls), color = colors.accentGreen.contrastingContentColor(), fontSize = WuppTextSize.BodySmall)
                }
            }
        }
    }
}

@Composable
private fun QuickControlTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(WuppRadius.Large))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(WuppRadius.Large),
        color = if (active) colors.pillActiveBg else colors.appSurface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) colors.accentGreen else colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = if (active) colors.pillActiveText else colors.textPrimary,
                fontSize = WuppTextSize.Label,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
