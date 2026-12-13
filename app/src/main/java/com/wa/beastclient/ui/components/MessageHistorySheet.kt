package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEditEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

enum class MessageHistoryFilter(@androidx.annotation.StringRes val labelRes: Int) {
    ALL(R.string.home_filter_all),
    DELETED(R.string.message_history_deleted),
    EDITED(R.string.ui_chat_peek_popup_edited);

    val label: String get() = appString(labelRes)
}

internal data class HistoryEventEntry(
    val message: ChatMessage,
    val edits: List<MessageEditEntity>,
    val eventTimestampMs: Long
)

internal fun buildMessageHistoryEntries(
    deletedMessages: List<ChatMessage>,
    editedMessages: List<ChatMessage>,
    editsByMessageId: Map<String, List<MessageEditEntity>>,
    filter: MessageHistoryFilter,
    query: String,
    chatNamesByJid: Map<String, String>,
    chatJidFilter: String? = null
): List<HistoryEventEntry> {
    val combinedById = LinkedHashMap<String, ChatMessage>()
    if (filter != MessageHistoryFilter.EDITED) {
        deletedMessages.forEach { combinedById[it.id] = it }
    }
    if (filter != MessageHistoryFilter.DELETED) {
        editedMessages.forEach { combinedById.putIfAbsent(it.id, it) }
    }
    val needle = query.trim().lowercase()
    return combinedById.values
        .asSequence()
        .filter { msg -> chatJidFilter.isNullOrBlank() || msg.chatJid == chatJidFilter }
        .map { msg ->
            val edits = editsByMessageId[msg.id].orEmpty().sortedByDescending { it.editedAt }
            val eventTs = maxOf(msg.deletedAt, msg.editedAt, msg.timestamp)
            HistoryEventEntry(msg, edits, eventTs)
        }
        .filter { entry ->
            if (needle.isEmpty()) return@filter true
            val msg = entry.message
            val chatTitle = chatNamesByJid[msg.chatJid].orEmpty()
            msg.body.contains(needle, ignoreCase = true) ||
                msg.senderName.contains(needle, ignoreCase = true) ||
                chatTitle.contains(needle, ignoreCase = true) ||
                entry.edits.any { it.oldText.contains(needle, ignoreCase = true) }
        }
        .sortedByDescending { it.eventTimestampMs }
        .toList()
}

private fun formatHistoryTimestamp(epochMs: Long, includeSeconds: Boolean, use24Hour: Boolean): String {
    if (epochMs <= 0L) return ""
    val pattern = when {
        use24Hour && includeSeconds -> "MMM d, HH:mm:ss"
        use24Hour -> "MMM d, HH:mm"
        includeSeconds -> "MMM d, h:mm:ss a"
        else -> "MMM d, h:mm a"
    }
    return com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs)
}

/**
 * Searchable timeline of locally recovered deleted messages and multi-revision edit histories.
 * Runs 100% on local Room data with zero WhatsApp server traffic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageHistorySheet(
    deletedMessages: List<ChatMessage>,
    editedMessages: List<ChatMessage>,
    allEdits: List<MessageEditEntity>,
    chats: List<ChatEntity>,
    initialChatJid: String? = null,
    initialFilter: MessageHistoryFilter = MessageHistoryFilter.ALL,
    onJumpToChat: (String) -> Unit,
    onDeleteEntry: (ChatMessage) -> Unit = {},
    onClearAll: (scopedChatJid: String?) -> Unit = {},
    onDismiss: () -> Unit,
    participantMeta: Map<String, com.wa.beastclient.ui.ResolvedParticipantUi> = emptyMap(),
    contacts: List<com.wa.beastclient.data.db.ContactEntity> = emptyList(),
    ownJid: String = "",
    ownLid: String = ""
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var filter by remember(initialFilter) { mutableStateOf(initialFilter) }
    var searchQuery by remember { mutableStateOf("") }
    var scopedChatJid by remember(initialChatJid) { mutableStateOf(initialChatJid) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val expandedEditCardIds = remember { mutableStateMapOf<String, Boolean>() }
    val stealthConfig by com.wa.beastclient.domain.stealth.StealthMatrixManager.config.collectAsStateWithLifecycle()
    val appLockConfig by com.wa.beastclient.domain.security.AppLockManager.config.collectAsStateWithLifecycle()
    // Checked once when the sheet opens, so turning the lock on here doesn't lock you out mid-read (#422).
    var unlocked by remember { mutableStateOf(!stealthConfig.historyLockEnabled) }

    val chatsByJid = remember(chats) { chats.associateBy { it.jid } }
    val contactsByJid = remember(contacts) { contacts.associateBy { it.jid } }
    val lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn
    val chatNamesByJid = remember(chats, contactsByJid, participantMeta) {
        chats.associate { ch ->
            val resolved = if (ch.isGroup || ch.jid.endsWith("@g.us") || ch.jid.endsWith("@newsletter")) {
                ch.name.ifBlank { ch.jid.substringBefore("@") }
            } else {
                com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                    rawJidOrText = ch.jid,
                    explicitName = ch.name,
                    ownJid = ownJid,
                    ownLid = ownLid,
                    participantMeta = participantMeta,
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    lidToPn = lidToPn,
                    prefixPushWithTilde = false
                ).primary
            }
            ch.jid to resolved
        }
    }
    val editsByMessageId = remember(allEdits) {
        allEdits.groupBy { it.messageId }
    }
    val entries = remember(deletedMessages, editedMessages, editsByMessageId, filter, searchQuery, chatNamesByJid, scopedChatJid) {
        buildMessageHistoryEntries(
            deletedMessages = deletedMessages,
            editedMessages = editedMessages,
            editsByMessageId = editsByMessageId,
            filter = filter,
            query = searchQuery,
            chatNamesByJid = chatNamesByJid,
            chatJidFilter = scopedChatJid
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
                .fillMaxHeight(0.88f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.History, null, tint = colors.accentGreen, modifier = Modifier.size(22.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.ui_message_history_message_history),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.TitleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.ui_message_history_deleted_edited_messages_saved_on),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (unlocked && entries.isNotEmpty()) {
                        TextButton(onClick = { showClearConfirm = true }) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = appString(R.string.message_history_clear_history),
                                tint = colors.antiDeleteRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.ui_diagnostics_logs_clear),
                                color = colors.antiDeleteRed,
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, appString(R.string.common_close), tint = colors.textSecondary)
                    }
                }
            }

            if (!unlocked) {
                PrivateLockGate(
                    title = stringResource(R.string.history_lock_locked_title),
                    promptTitle = appString(R.string.history_lock_prompt_title),
                    unlockLabel = stringResource(R.string.history_lock_unlock),
                    appLockConfig = appLockConfig,
                    onUnlocked = { unlocked = true }
                )
                return@Column
            }

            // #562: the lock options scroll away with the list instead of taking half the sheet.
            val lockOptions: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrivateLockToggleRow(
                        title = stringResource(R.string.history_lock_require_title),
                        description = stringResource(R.string.history_lock_require_desc),
                        checked = stealthConfig.historyLockEnabled,
                        onCheckedChange = { on ->
                            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig { it.copy(historyLockEnabled = on) }
                        }
                    )
                    PrivateLockToggleRow(
                        title = stringResource(R.string.history_clear_on_close_title),
                        description = stringResource(R.string.history_clear_on_close_desc),
                        checked = stealthConfig.historyClearOnClose,
                        onCheckedChange = { on ->
                            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig { it.copy(historyClearOnClose = on) }
                        }
                    )
                }
            }

            if (!scopedChatJid.isNullOrBlank()) {
                val scopedTitle = chatNamesByJid[scopedChatJid] ?: scopedChatJid!!.substringBefore("@")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(colors.pillActiveBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = appString(R.string.message_history_showing_only, scopedTitle),
                        color = colors.pillActiveText,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { scopedChatJid = null }) {
                        Text(stringResource(R.string.ui_message_history_show_all_chats), color = colors.accentGreen, fontSize = WuppTextSize.Label)
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = colors.textSecondary) },
                placeholder = { Text(stringResource(R.string.ui_message_history_search_deleted_edited_or_sender), fontSize = WuppTextSize.Body) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentGreen,
                    unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                ),
                shape = RoundedCornerShape(WuppRadius.Large),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MessageHistoryFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = {
                            val count = when (option) {
                                MessageHistoryFilter.ALL -> entries.size
                                MessageHistoryFilter.DELETED -> deletedMessages.count { scopedChatJid == null || it.chatJid == scopedChatJid }
                                MessageHistoryFilter.EDITED -> editedMessages.count { scopedChatJid == null || it.chatJid == scopedChatJid }
                            }
                            Text("${option.label} ($count)", fontSize = WuppTextSize.Label)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.pillActiveBg,
                            selectedLabelColor = colors.pillActiveText
                        )
                    )
                }
            }

            if (entries.isEmpty()) {
                lockOptions()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.History, null, tint = colors.textSecondary.copy(alpha = 0.45f), modifier = Modifier.size(44.dp))
                        Text(stringResource(R.string.ui_message_history_no_recovered_deleted_or_edited), color = colors.textSecondary, fontSize = WuppTextSize.Body)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "history_lock_options") { lockOptions() }
                    items(entries, key = { it.message.id }) { entry ->
                        val msg = entry.message
                        val chatTitle = chatNamesByJid[msg.chatJid]
                            ?: com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                                rawJidOrText = msg.chatJid,
                                ownJid = ownJid,
                                ownLid = ownLid,
                                participantMeta = participantMeta,
                                chatsByJid = chatsByJid,
                                contactsByJid = contactsByJid,
                                lidToPn = lidToPn,
                                prefixPushWithTilde = false
                            ).primary
                        val senderLabel = if (msg.isFromMe) {
                            com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
                        } else {
                            com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                                rawJidOrText = msg.senderJid,
                                explicitName = msg.senderName,
                                isSelf = false,
                                ownJid = ownJid,
                                ownLid = ownLid,
                                participantMeta = participantMeta,
                                chatsByJid = chatsByJid,
                                contactsByJid = contactsByJid,
                                lidToPn = lidToPn,
                                prefixPushWithTilde = false
                            ).primary
                        }
                        val isExpanded = expandedEditCardIds[msg.id] ?: false
                        val thumb by produceState<ImageBitmap?>(initialValue = null, msg.localMediaPath) {
                            value = withContext(Dispatchers.IO) {
                                val path = msg.localMediaPath ?: return@withContext null
                                val f = File(path)
                                if (!f.exists() || f.length() <= 0L) return@withContext null
                                BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
                            }
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = colors.appSurface),
                            shape = RoundedCornerShape(WuppRadius.Large)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chatTitle,
                                            color = colors.textPrimary,
                                            fontSize = WuppTextSize.BodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$senderLabel · ${formatHistoryTimestamp(entry.eventTimestampMs, showSeconds, use24Hour)}",
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.Label
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (msg.isDeletedBySender) {
                                            HistoryStatusPill(appString(R.string.message_history_deleted), colors.antiDeleteRed)
                                        }
                                        if (msg.isEdited) {
                                            HistoryStatusPill(appString(R.string.ui_chat_peek_popup_edited), colors.accentGreen)
                                        }
                                    }
                                }

                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb!!,
                                        contentDescription = appString(R.string.message_history_preserved_media),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(WuppRadius.Medium))
                                    )
                                }

                                if (msg.body.isNotBlank()) {
                                    Text(
                                        text = msg.body,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Body,
                                        lineHeight = 19.sp
                                    )
                                } else if (thumb == null) {
                                    Text(
                                        text = appString(R.string.message_history_media_preserved, msg.msgType),
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.BodySmall
                                    )
                                }

                                if (entry.edits.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(WuppRadius.Medium))
                                            .background(colors.pillInactiveBg)
                                            .clickable { expandedEditCardIds[msg.id] = !isExpanded }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.Edit, null, tint = colors.accentGreen, modifier = Modifier.size(15.dp))
                                            Text(
                                                text = if (entry.edits.size == 1) appString(R.string.message_history_1_earlier_version) else appString(R.string.message_history_earlier_versions, entry.edits.size),
                                                color = colors.textPrimary,
                                                fontSize = WuppTextSize.BodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                                .background(colors.elevatedBar)
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            entry.edits.forEachIndexed { idx, rev ->
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = appString(R.string.message_history_revision, entry.edits.size - idx, formatHistoryTimestamp(rev.editedAt, showSeconds, use24Hour)),
                                                        color = colors.textSecondary,
                                                        fontSize = WuppTextSize.Caption,
                                                        fontFamily = mono
                                                    )
                                                    Text(
                                                        text = rev.oldText,
                                                        color = colors.textPrimary,
                                                        fontSize = WuppTextSize.BodySmall
                                                    )
                                                }
                                                if (idx < entry.edits.lastIndex) {
                                                    HorizontalDivider(color = colors.divider.copy(alpha = 0.5f))
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = { onDeleteEntry(msg) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = appString(R.string.message_history_delete_history_entry),
                                            modifier = Modifier.size(16.dp),
                                            tint = colors.antiDeleteRed
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.chat_peek_delete),
                                            color = colors.antiDeleteRed,
                                            fontSize = WuppTextSize.BodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onJumpToChat(msg.chatJid)
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp), tint = colors.accentGreen)
                                        Spacer(Modifier.width(5.dp))
                                        Text(stringResource(R.string.ui_message_history_show_in_chat), color = colors.accentGreen, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = if (scopedChatJid.isNullOrBlank()) appString(R.string.message_history_clear_message_history) else appString(R.string.message_history_clear_chat_history),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.ui_message_history_this_removes_saved_deleted_and),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll(scopedChatJid)
                    }
                ) {
                    Text(stringResource(R.string.ui_message_history_clear_all), color = colors.antiDeleteRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun HistoryStatusPill(label: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(WuppRadius.Small),
        color = tint.copy(alpha = 0.16f)
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = WuppTextSize.Caption,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
