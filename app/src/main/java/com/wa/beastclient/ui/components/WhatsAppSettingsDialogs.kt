package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.core.service.AccountPrivacyUi
import com.wa.beastclient.core.service.BlockedContactUi
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.core.service.WuppStorageStats
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import kotlinx.coroutines.launch
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.tightLetterSpacing
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

internal fun formatBytesCompact(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}

internal fun formatPrivacyValueLabel(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
    "all" -> appString(R.string.whats_app_settings_everyone)
    "contacts" -> appString(R.string.whats_app_settings_my_contacts)
    "contact_blacklist" -> appString(R.string.whats_app_settings_my_contacts_except)
    "contact_allowlist" -> appString(R.string.whats_app_settings_only_share_with)
    "match_last_seen" -> appString(R.string.whats_app_settings_same_as_last_seen)
    "known" -> appString(R.string.whats_app_settings_silence_unknown_callers)
    "none" -> appString(R.string.whats_app_settings_nobody)
    else -> raw.ifBlank { appString(R.string.whats_app_settings_my_contacts) }
}

internal fun formatDisappearingTimerLabel(seconds: Int): String = when (seconds) {
    0 -> appString(R.string.applock_mode_off)
    86_400 -> appString(R.string.pin_duration_24h)
    604_800 -> appString(R.string.pin_duration_7d)
    7_776_000 -> appString(R.string.whats_app_settings_90_days)
    else -> if (seconds > 0) "${seconds / 3600}h" else appString(R.string.applock_mode_off)
}

internal fun formatFontScaleLabel(scale: Float): String = when {
    scale <= 0.90f -> appString(R.string.whats_app_settings_small)
    scale >= 1.10f -> appString(R.string.whats_app_settings_large)
    else -> appString(R.string.whats_app_settings_medium)
}

@Composable
fun SettingsProfileHeaderCard(
    ownJid: String,
    profile: OwnProfileUi,
    avatarPath: String?,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val pillBg = if (colors.isDark) Color(0xFF1F2227) else Color(0xFFE9E9EE)
    val displayName = profile.pushName.ifBlank {
        profile.phone.ifBlank { appString(R.string.whats_app_settings_my_account) }
    }
    val aboutLabel = profile.about.ifBlank { appString(R.string.whats_app_settings_what_s_new) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.XXLarge))
            .clickable(onClick = onClick)
            .padding(top = 6.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Floating iOS-style status/about thought pill
        Surface(
            shape = CircleShape,
            color = pillBg
        ) {
            Text(
                text = aboutLabel,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(pillBg)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .size(98.dp)
                .clip(CircleShape)
                .border(2.dp, colors.accentGreen.copy(alpha = 0.42f), CircleShape)
                .padding(3.dp),
            contentAlignment = Alignment.Center
        ) {
            ContactAvatar(
                jid = ownJid.ifBlank { profile.ownJid },
                avatarPath = avatarPath,
                isGroup = false,
                size = 92.dp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = displayName,
            color = colors.textPrimary,
            fontSize = WuppTextSize.HeadlineLarge,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = tightLetterSpacing(displayName, (-0.4).sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (profile.phone.isNotBlank() && profile.phone != displayName) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = profile.phone,
                color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ProfileEditorDialog(
    initialProfile: OwnProfileUi,
    onSaveName: suspend (String) -> Result<Unit>,
    onSaveAbout: suspend (String) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val scope = rememberCoroutineScope()
    var nameDraft by remember(initialProfile.pushName) { mutableStateOf(initialProfile.pushName) }
    var aboutDraft by remember(initialProfile.about) { mutableStateOf(initialProfile.about) }
    var saving by remember { mutableStateOf(false) }

    val quickAbouts = remember {
        listOf(appString(R.string.whats_app_settings_available), appString(R.string.whats_app_settings_busy), appString(R.string.whats_app_settings_at_work), appString(R.string.whats_app_settings_in_a_meeting), appString(R.string.whats_app_settings_urgent_calls_only))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.ui_whats_app_settings_whatsapp_profile), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (initialProfile.phone.isNotBlank()) {
                    Text(
                        text = appString(R.string.whats_app_settings_phone, initialProfile.phone),
                        color = colors.accentGreen,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!initialProfile.syncSupported) {
                    Text(
                        text = stringResource(R.string.ui_whats_app_settings_server_profile_sync_requires_an),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { if (it.length <= 45) nameDraft = it },
                    label = { Text(stringResource(R.string.ui_whats_app_settings_display_name)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.brightGreen,
                        unfocusedBorderColor = colors.divider,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = aboutDraft,
                    onValueChange = { if (it.length <= 139) aboutDraft = it },
                    label = { Text(stringResource(R.string.ui_whats_app_settings_about)) },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.brightGreen,
                        unfocusedBorderColor = colors.divider,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.ui_whats_app_settings_quick_about_presets),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.SemiBold
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    quickAbouts.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .clickable { aboutDraft = preset }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = preset,
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.BodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (aboutDraft == preset) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.brightGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && initialProfile.syncSupported &&
                    (nameDraft.trim().isNotEmpty() || aboutDraft.trim().isNotEmpty()),
                onClick = {
                    saving = true
                    scope.launch {
                        val trimmedName = nameDraft.trim()
                        val trimmedAbout = aboutDraft.trim()
                        if (trimmedName.isNotEmpty() && trimmedName != initialProfile.pushName) {
                            onSaveName(trimmedName)
                        }
                        if (trimmedAbout.isNotEmpty() && trimmedAbout != initialProfile.about) {
                            onSaveAbout(trimmedAbout)
                        }
                        saving = false
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brightGreen,
                    contentColor = Color(0xFF072B17)
                )
            ) {
                Text(if (saving) appString(R.string.whats_app_settings_saving) else appString(R.string.common_save), fontWeight = FontWeight.Bold)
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
fun WhatsAppAccountPrivacyDialog(
    initialTimerSec: Int,
    onLoadPrivacy: suspend () -> Result<AccountPrivacyUi>,
    onUpdateCategory: suspend (String, String) -> Result<AccountPrivacyUi>,
    onUpdateDefaultTimer: suspend (Int) -> Result<Unit>,
    onOpenBlockedContacts: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val scope = rememberCoroutineScope()
    var state by remember {
        mutableStateOf(AccountPrivacyUi(defaultDisappearingSec = initialTimerSec))
    }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var editingCategory by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editingTimer by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onLoadPrivacy()
            .onSuccess {
                state = it
                loading = false
            }
            .onFailure {
                loadError = it.message
                loading = false
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.settings_wa_privacy_title), fontWeight = FontWeight.Bold) },
        text = {
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.brightGreen)
                }
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.appSurface)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = colors.brightGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.syncSupported) {
                                appString(R.string.whats_app_settings_synced_directly_with_your_whatsapp_account)
                            } else {
                                appString(R.string.whats_app_settings_server_privacy_controls_activate_once_connected)
                            },
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                    if (!loadError.isNullOrBlank()) {
                        Text(
                            text = loadError.orEmpty(),
                            color = colors.antiDeleteRed,
                            fontSize = WuppTextSize.Label
                        )
                    }

                    PrivacyRowItem(
                        title = appString(R.string.whats_app_settings_last_seen),
                        valueLabel = formatPrivacyValueLabel(state.lastSeen),
                        enabled = state.syncSupported,
                        onClick = { editingCategory = "last" to appString(R.string.whats_app_settings_last_seen) }
                    )
                    PrivacyRowItem(
                        title = appString(R.string.whats_app_settings_who_can_see_when_i_m),
                        valueLabel = formatPrivacyValueLabel(state.online),
                        enabled = state.syncSupported,
                        onClick = { editingCategory = "online" to appString(R.string.whats_app_settings_online_visibility) }
                    )
                    PrivacyRowItem(
                        title = appString(R.string.whats_app_settings_profile_photo),
                        valueLabel = formatPrivacyValueLabel(state.profile),
                        enabled = state.syncSupported,
                        onClick = { editingCategory = "profile" to appString(R.string.whats_app_settings_profile_photo) }
                    )
                    PrivacyRowItem(
                        title = appString(R.string.whats_app_settings_groups_who_can_add_me),
                        valueLabel = formatPrivacyValueLabel(state.groupAdd),
                        enabled = state.syncSupported,
                        onClick = { editingCategory = "groupadd" to appString(R.string.nav_groups) }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ui_whats_app_settings_account_read_receipts), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.ui_whats_app_settings_server_wide_toggle_wupp_ghost), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                        }
                        Switch(
                            checked = state.readReceipts == "all",
                            enabled = state.syncSupported,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    onUpdateCategory("readreceipts", if (checked) "all" else "none")
                                        .onSuccess { state = it }
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ui_whats_app_settings_silence_unknown_callers), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.ui_whats_app_settings_mute_calls_from_unsaved_numbers), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                        }
                        Switch(
                            checked = state.callAdd == "known",
                            enabled = state.syncSupported,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    onUpdateCategory("calladd", if (checked) "known" else "all")
                                        .onSuccess { state = it }
                                }
                            }
                        )
                    }
                    PrivacyRowItem(
                        title = appString(R.string.ui_whats_app_settings_default_message_timer),
                        valueLabel = formatDisappearingTimerLabel(state.defaultDisappearingSec),
                        enabled = true,
                        onClick = { editingTimer = true }
                    )
                    HorizontalDivider(color = colors.divider.copy(alpha = 0.5f))
                    PrivacyRowItem(
                        title = appString(R.string.whats_app_settings_blocked_contacts_2),
                        valueLabel = appString(R.string.whats_app_settings_view_amp_manage),
                        enabled = true,
                        onClick = {
                            onDismiss()
                            onOpenBlockedContacts()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_done), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
            }
        }
    )

    editingCategory?.let { (cat, label) ->
        val options = when (cat) {
            "online" -> listOf("all" to appString(R.string.whats_app_settings_everyone), "match_last_seen" to appString(R.string.whats_app_settings_same_as_last_seen))
            else -> listOf("all" to appString(R.string.whats_app_settings_everyone), "contacts" to appString(R.string.whats_app_settings_my_contacts), "none" to appString(R.string.whats_app_settings_nobody))
        }
        val currentVal = when (cat) {
            "last" -> state.lastSeen
            "online" -> state.online
            "profile" -> state.profile
            "groupadd" -> state.groupAdd
            else -> "contacts"
        }
        AlertDialog(
            onDismissRequest = { editingCategory = null },
            containerColor = colors.elevatedBar,
            title = { Text(label, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    options.forEach { (valueKey, valueTitle) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .clickable {
                                    editingCategory = null
                                    scope.launch {
                                        onUpdateCategory(cat, valueKey).onSuccess { state = it }
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentVal == valueKey,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(valueTitle, color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingCategory = null }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    if (editingTimer) {
        val timers = listOf(0, 86_400, 604_800, 7_776_000)
        AlertDialog(
            onDismissRequest = { editingTimer = false },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_whats_app_settings_default_message_timer), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    timers.forEach { sec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .clickable {
                                    editingTimer = false
                                    scope.launch {
                                        onUpdateDefaultTimer(sec).onSuccess {
                                            state = state.copy(defaultDisappearingSec = sec)
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.defaultDisappearingSec == sec,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(formatDisappearingTimerLabel(sec), color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingTimer = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun PrivacyRowItem(
    title: String,
    valueLabel: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Text(
            text = title,
            color = if (enabled) colors.textPrimary else colors.textSecondary,
            fontSize = WuppTextSize.Body,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = valueLabel,
            color = colors.accentGreen.copy(alpha = if (enabled) 1f else 0.55f),
            fontSize = WuppTextSize.BodySmall
        )
    }
}

@Composable
fun BlockedContactsDialog(
    dmCandidates: List<ChatEntity>,
    onLoadBlocked: suspend () -> Result<Pair<List<BlockedContactUi>, Boolean>>,
    onSetBlocked: suspend (String, Boolean) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val scope = rememberCoroutineScope()
    var blockedList by remember { mutableStateOf<List<BlockedContactUi>>(emptyList()) }
    var syncSupported by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showAddPicker by remember { mutableStateOf(false) }

    suspend fun refresh() {
        loading = true
        onLoadBlocked()
            .onSuccess { (list, supported) ->
                blockedList = list
                syncSupported = supported
                errorText = null
                loading = false
            }
            .onFailure {
                errorText = it.message?.takeIf { msg -> msg.isNotBlank() }
                    ?: appString(R.string.blocked_contacts_load_failed)
                loading = false
            }
    }

    LaunchedEffect(Unit) { refresh() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(appString(R.string.whats_app_settings_blocked_contacts, blockedList.size), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!syncSupported) {
                    Text(
                        text = stringResource(R.string.ui_whats_app_settings_blocked_list_sync_activates_once),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                } else if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = colors.brightGreen)
                    }
                } else {
                    if (!errorText.isNullOrBlank()) {
                        Text(errorText.orEmpty(), color = colors.antiDeleteRed, fontSize = WuppTextSize.Label)
                        TextButton(onClick = { scope.launch { refresh() } }) {
                            Text(stringResource(R.string.blocked_contacts_retry), color = colors.accentGreen, fontSize = WuppTextSize.BodySmall)
                        }
                    }
                    if (blockedList.isEmpty() && errorText.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.ui_whats_app_settings_no_blocked_contacts_on_your),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            items(blockedList, key = { it.jid }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = colors.antiDeleteRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val title = item.name.ifBlank {
                                            item.phone.ifBlank { stringResource(R.string.blocked_contacts_unknown_contact) }
                                        }
                                        Text(
                                            text = title,
                                            color = colors.textPrimary,
                                            fontSize = WuppTextSize.Body,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.phone.isNotBlank() && item.phone != title) {
                                            Text(
                                                item.phone,
                                                color = colors.textSecondary,
                                                fontSize = WuppTextSize.Label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                onSetBlocked(item.jid, false).onSuccess { refresh() }
                                            }
                                        }
                                    ) {
                                        Text(stringResource(R.string.ui_whats_app_settings_unblock), color = colors.accentGreen, fontSize = WuppTextSize.BodySmall)
                                    }
                                }
                            }
                        }
                    }
                    if (dmCandidates.isNotEmpty()) {
                        Button(
                            onClick = { showAddPicker = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.appSurface,
                                contentColor = colors.textPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.ui_whats_app_settings_block_a_contact))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.accentGreen)
            }
        }
    )

    if (showAddPicker) {
        val blockedJids = remember(blockedList) {
            blockedList.flatMap { listOf(it.jid, it.altJid) }.filter { it.isNotBlank() }.toSet()
        }
        val candidates = remember(dmCandidates, blockedJids) {
            dmCandidates.filter { !it.isGroup && !it.jid.endsWith("@newsletter") && it.jid !in blockedJids }
        }
        AlertDialog(
            onDismissRequest = { showAddPicker = false },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_whats_app_settings_select_contact_to_block), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(candidates, key = { it.jid }) { chat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showAddPicker = false
                                    scope.launch {
                                        onSetBlocked(chat.jid, true).onSuccess { refresh() }
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(jid = chat.jid, avatarPath = chat.avatarPath, isGroup = false, size = 34.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = chat.name.ifBlank { chat.jid.substringBefore("@") },
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddPicker = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
fun StorageUsageDialog(
    onLoadStats: suspend () -> WuppStorageStats,
    onClearTempCache: suspend () -> Long,
    onDismiss: () -> Unit,
    onLoadDownloadedMediaBytes: (suspend () -> Long)? = null,
    onDeleteDownloadedMedia: (suspend () -> Long)? = null
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf(WuppStorageStats()) }
    var loading by remember { mutableStateOf(true) }
    val stealthConfig by com.wa.beastclient.domain.stealth.StealthMatrixManager.config.collectAsStateWithLifecycle()
    val appLockConfig by com.wa.beastclient.domain.security.AppLockManager.config.collectAsStateWithLifecycle()
    // Same lock as Media Vault and message history (#424). Sizes are only read once unlocked.
    var unlocked by remember { mutableStateOf(!stealthConfig.storageLockEnabled) }

    // #464: downloaded chat media can be deleted while the messages stay.
    var downloadedMediaBytes by remember { mutableStateOf(0L) }
    var confirmDeleteMedia by remember { mutableStateOf(false) }

    LaunchedEffect(unlocked) {
        if (unlocked) {
            stats = onLoadStats()
            downloadedMediaBytes = onLoadDownloadedMediaBytes?.invoke() ?: 0L
            loading = false
        }
    }

    if (confirmDeleteMedia && onDeleteDownloadedMedia != null) {
        DeleteDownloadedMediaConfirmDialog(
            sizeText = formatBytesCompact(downloadedMediaBytes),
            allChats = true,
            onConfirm = {
                confirmDeleteMedia = false
                scope.launch {
                    val freed = onDeleteDownloadedMedia()
                    stats = onLoadStats()
                    downloadedMediaBytes = onLoadDownloadedMediaBytes?.invoke() ?: 0L
                    Toast.makeText(
                        context,
                        appString(R.string.storage_downloaded_media_deleted, formatBytesCompact(freed)),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { confirmDeleteMedia = false }
        )
    }

    if (!unlocked) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_whats_app_settings_storage_cache), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                PrivateLockGate(
                    title = stringResource(R.string.storage_lock_locked_title),
                    promptTitle = appString(R.string.storage_lock_prompt_title),
                    unlockLabel = stringResource(R.string.storage_lock_unlock),
                    appLockConfig = appLockConfig,
                    onUnlocked = { unlocked = true }
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_close), color = colors.textSecondary)
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(stringResource(R.string.ui_whats_app_settings_storage_cache), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.brightGreen)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrivateLockToggleRow(
                        title = stringResource(R.string.storage_lock_require_title),
                        description = stringResource(R.string.storage_lock_require_desc),
                        checked = stealthConfig.storageLockEnabled,
                        onCheckedChange = { on ->
                            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig { it.copy(storageLockEnabled = on) }
                        }
                    )
                    StorageStatRow(appString(R.string.whats_app_settings_saved_media_vault), formatBytesCompact(stats.vaultBytes))
                    StorageStatRow(appString(R.string.whats_app_settings_local_chat_database), formatBytesCompact(stats.dbBytes))
                    StorageStatRow(appString(R.string.whats_app_settings_temporary_previews_amp_cache), formatBytesCompact(stats.tempCacheBytes))
                    if (onDeleteDownloadedMedia != null) {
                        StorageStatRow(appString(R.string.storage_downloaded_chat_media), formatBytesCompact(downloadedMediaBytes))
                        OutlinedButton(
                            onClick = { confirmDeleteMedia = true },
                            enabled = downloadedMediaBytes > 0L,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, null, tint = colors.antiDeleteRed, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.storage_delete_downloaded_media),
                                color = colors.antiDeleteRed,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    HorizontalDivider(color = colors.divider.copy(alpha = 0.5f))
                    Text(
                        text = stringResource(R.string.ui_whats_app_settings_clearing_temp_cache_frees_temporary),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        val freed = onClearTempCache()
                        stats = onLoadStats()
                        Toast.makeText(
                            context,
                            appString(R.string.whats_app_settings_cleared_cache, formatBytesCompact(freed)),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brightGreen,
                    contentColor = Color(0xFF072B17)
                )
            ) {
                Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.ui_whats_app_settings_clear_temp_cache), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.textSecondary)
            }
        }
    )
}

/**
 * Asks before deleting downloaded media (#464). The messages stay; the files can be
 * downloaded again for as long as WhatsApp keeps them.
 */
@Composable
fun DeleteDownloadedMediaConfirmDialog(
    sizeText: String,
    allChats: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(
                text = stringResource(R.string.storage_delete_downloaded_media_title),
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = stringResource(
                    if (allChats) R.string.storage_delete_downloaded_media_body_all else R.string.storage_delete_downloaded_media_body_chat,
                    sizeText
                ),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.storage_delete_downloaded_media_confirm), color = colors.antiDeleteRed, fontWeight = FontWeight.Bold)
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
private fun StorageStatRow(label: String, value: String) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.textPrimary, fontSize = WuppTextSize.Body)
        Text(value, color = colors.accentGreen, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChatFontSizeDialog(
    currentScale: Float,
    onSelectScale: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val presets = listOf(
        0.85f to appString(R.string.whats_app_settings_small),
        1.0f to appString(R.string.whats_app_settings_medium_default),
        1.15f to appString(R.string.whats_app_settings_large)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(stringResource(R.string.settings_font_size_title), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (scale, label) ->
                    val selected = kotlin.math.abs(currentScale - scale) < 0.05f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .clickable {
                                onSelectScale(scale)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(label, color = colors.textPrimary, fontSize = (15f * scale).sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}

@Composable
fun CompanionScopeInfoDialog(onDismiss: () -> Unit) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        icon = { Icon(Icons.Rounded.Info, null, tint = colors.accentGreen) },
        title = { Text(stringResource(R.string.ui_whats_app_settings_linked_companion_settings_scope), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.ui_whats_app_settings_managed_directly_inside_wupp),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.ui_whats_app_settings_account_privacy_last_seen_online),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 18.sp
                )
                Text(
                    text = stringResource(R.string.ui_whats_app_settings_requires_official_whatsapp_primary_dev),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.ui_whats_app_settings_two_step_verification_pin_passkeys),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 18.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ui_whats_app_settings_got_it), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
