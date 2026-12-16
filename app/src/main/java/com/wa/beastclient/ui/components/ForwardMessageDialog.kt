package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

internal fun filterForwardTargetChats(
    allChats: List<ChatEntity>,
    announceLockedGroups: Set<String>,
    query: String,
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = emptyMap()
): List<ChatEntity> {
    val cleanQuery = query.trim().lowercase()
    val chatsByJid = if (cleanQuery.isBlank() || (contactsByJid.isEmpty() && lidToPn.isEmpty())) {
        emptyMap()
    } else {
        allChats.associateBy { ParticipantDisplayResolver.stripDevice(it.jid) }
    }
    return allChats
        .asSequence()
        .filter { chat ->
            !chat.isCommunityParent &&
                chat.jid != "status@broadcast" &&
                !chat.jid.endsWith("@newsletter") &&
                !chat.jid.endsWith("@broadcast") &&
                !(chat.isGroup && announceLockedGroups.contains(chat.jid))
        }
        .filter { chat ->
            if (cleanQuery.isBlank()) {
                true
            } else {
                val resolvedTitle = ParticipantDisplayResolver.resolveDisplayName(
                    jid = chat.jid,
                    explicitName = chat.name,
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    lidToPn = lidToPn,
                    isGroup = chat.isGroup
                ).lowercase()
                chat.name.lowercase().contains(cleanQuery) ||
                    resolvedTitle.contains(cleanQuery) ||
                    chat.jid.substringBefore("@").lowercase().contains(cleanQuery)
            }
        }
        .sortedByDescending { it.lastMessageTimestamp }
        .toList()
}

@Composable
fun ForwardMessageDialog(
    allChats: List<ChatEntity>,
    announceLockedGroups: Set<String>,
    currentChatJid: String,
    colors: WaColors,
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = emptyMap(),
    /** 1 for a message forwarded many times, like WhatsApp. */
    maxRecipients: Int = WaRealtimeService.MAX_FORWARD_RECIPIENTS,
    onDismiss: () -> Unit,
    onConfirmForward: (List<String>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val selectedJids = remember { mutableStateListOf<String>() }
    val chatsByJid = remember(allChats) {
        allChats.associateBy { ParticipantDisplayResolver.stripDevice(it.jid) }
    }
    val filteredChats = remember(allChats, announceLockedGroups, searchQuery, contactsByJid, lidToPn) {
        filterForwardTargetChats(allChats, announceLockedGroups, searchQuery, contactsByJid, lidToPn)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ui_forward_message_forward_to),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${selectedJids.size}/$maxRecipients",
                    color = if (selectedJids.isNotEmpty()) colors.accentGreen else colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.ui_forward_message_search_chats_or_groups), fontSize = WuppTextSize.Body) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(WuppRadius.Large),
                    modifier = Modifier.fillMaxWidth()
                )
                if (maxRecipients == 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.forward_many_times_one_chat),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (filteredChats.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.ui_forward_message_no_matching_chats),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Body
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(filteredChats, key = { it.jid }) { chat ->
                            val isSelected = selectedJids.contains(chat.jid)
                            val displayTitle = ParticipantDisplayResolver.resolveDisplayName(
                                jid = chat.jid,
                                explicitName = chat.name,
                                chatsByJid = chatsByJid,
                                contactsByJid = contactsByJid,
                                lidToPn = lidToPn,
                                isGroup = chat.isGroup
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WuppRadius.Medium))
                                    .background(
                                        if (isSelected) colors.accentGreen.copy(alpha = 0.12f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        if (isSelected) {
                                            selectedJids.remove(chat.jid)
                                        } else if (maxRecipients == 1) {
                                            // One chat at a time: picking another one swaps it.
                                            selectedJids.clear()
                                            selectedJids.add(chat.jid)
                                        } else if (selectedJids.size < maxRecipients) {
                                            selectedJids.add(chat.jid)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    jid = chat.jid,
                                    avatarPath = chat.avatarPath,
                                    isGroup = chat.isGroup,
                                    size = 38.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayTitle,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.BodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = when {
                                        chat.jid == currentChatJid -> appString(R.string.forward_message_current_chat)
                                        chat.isGroup -> appString(R.string.chat_peek_group_badge)
                                        else -> "Chat"
                                    }
                                    Text(
                                        text = sub,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Label,
                                        maxLines = 1
                                    )
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.accentGreen),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = appString(R.string.home_appearance_selected),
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
        },
        confirmButton = {
            Button(
                onClick = { onConfirmForward(selectedJids.toList()) },
                enabled = selectedJids.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(
                    text = if (selectedJids.isEmpty()) appString(R.string.chat_sticker_send) else appString(R.string.forward_message_send, selectedJids.size),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}
