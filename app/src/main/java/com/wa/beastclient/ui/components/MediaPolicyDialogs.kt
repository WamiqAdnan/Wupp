package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

@Composable
fun AutoDownloadNetworkDialog(
    network: AutoDownloadNetwork,
    initialMask: Int,
    onDismiss: () -> Unit,
    onConfirmMask: (Int) -> Unit
) {
    val colors = LocalWaColors.current
    var mask by remember(network, initialMask) { mutableIntStateOf(initialMask) }

    val options = listOf(
        StealthMatrixManager.MEDIA_PHOTO to appString(R.string.ui_contact_info_photos),
        StealthMatrixManager.MEDIA_AUDIO to appString(R.string.ui_contact_info_audio),
        StealthMatrixManager.MEDIA_VIDEO to appString(R.string.ui_contact_info_videos),
        StealthMatrixManager.MEDIA_DOCUMENT to appString(R.string.ui_contact_info_documents)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        title = {
            Text(
                text = network.label,
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.TitleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { (bit, label) ->
                    val checked = (mask and bit) != 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Small))
                            .clickable {
                                mask = if (checked) mask and bit.inv() else mask or bit
                            }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { want ->
                                mask = if (want) mask or bit else mask and bit.inv()
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = colors.accentGreen,
                                checkmarkColor = colors.accentGreen.contrastingContentColor(),
                                uncheckedColor = colors.textSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirmMask(mask)
                onDismiss()
            }) {
                Text(stringResource(R.string.common_ok), color = colors.brightGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}

@Composable
fun GalleryVisibilityContactsDialog(
    chats: List<ChatEntity>,
    hiddenJids: Set<String>,
    onToggleHideContact: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    var query by remember { mutableStateOf("") }
    val filteredChats = remember(chats, query) {
        val q = query.trim().lowercase()
        chats.filter {
            !it.jid.endsWith("@newsletter") &&
                it.jid != "status@broadcast" &&
                !it.isCommunityParent &&
                (q.isEmpty() || it.name.lowercase().contains(q) || it.jid.lowercase().contains(q))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.ui_media_policy_hide_media_from_gallery),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.TitleLarge
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.ui_media_policy_turn_on_for_contacts_or),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    lineHeight = 16.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.ui_media_policy_search_contacts_or_groups)) },
                    singleLine = true,
                    shape = RoundedCornerShape(WuppRadius.Large),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filteredChats, key = { it.jid }) { chat ->
                        val isHidden = chat.jid in hiddenJids
                        val displayName = chat.name.ifBlank { chat.jid.substringBefore("@") }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .clickable { onToggleHideContact(chat.jid, !isHidden) }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(
                                jid = chat.jid,
                                avatarPath = chat.avatarPath,
                                isGroup = chat.isGroup,
                                size = 36.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isHidden) appString(R.string.media_policy_hidden_from_device_gallery) else appString(R.string.media_policy_follows_global_visibility),
                                    color = if (isHidden) colors.warningAmber else colors.textSecondary,
                                    fontSize = WuppTextSize.Label
                                )
                            }
                            Switch(
                                checked = isHidden,
                                onCheckedChange = { onToggleHideContact(chat.jid, it) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_done), color = colors.brightGreen)
            }
        }
    )
}

@Composable
fun ChatMediaVisibilitySelector(
    selectedOverride: Boolean?,
    globalDefaultVisible: Boolean,
    onSelectOverride: (Boolean?) -> Unit
) {
    val colors = LocalWaColors.current
    val options: List<Pair<Boolean?, String>> = listOf(
        null to appString(R.string.media_policy_default_value, if (globalDefaultVisible) appString(R.string.contact_info_yes) else appString(R.string.contact_info_no)),
        true to appString(R.string.media_policy_yes_show),
        false to appString(R.string.media_policy_no_hide)
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.ui_media_policy_media_visibility_gallery),
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = WuppTextSize.Body
        )
        Text(
            text = stringResource(R.string.ui_media_policy_show_newly_downloaded_media_from),
            color = colors.textSecondary,
            fontSize = WuppTextSize.Label
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                val active = selectedOverride == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(if (active) colors.pillActiveBg else colors.appSurface.copy(alpha = 0.55f))
                        .border(
                            width = if (active) 1.5.dp else 1.dp,
                            color = if (active) colors.brightGreen else colors.divider,
                            shape = RoundedCornerShape(WuppRadius.Medium)
                        )
                        .clickable { onSelectOverride(value) }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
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
    }
}
