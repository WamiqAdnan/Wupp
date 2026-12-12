package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.app.Activity
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.domain.security.AppLockConfig
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

private sealed interface VaultFolderTarget {
    data object Root : VaultFolderTarget
    data object ViewOnce : VaultFolderTarget
    data object Statuses : VaultFolderTarget
    data object CallRecordings : VaultFolderTarget
    data object Avatars : VaultFolderTarget
    data class Custom(val folderName: String) : VaultFolderTarget
}

private enum class AvatarContactPickerMode {
    SELECTED,
    EXCLUDED
}

private data class VaultFileItem(
    val title: String,
    val subtitle: String,
    val file: File,
    val mimeType: String,
    val timestampMs: Long
)

private fun guessVaultMimeType(file: File): String = when (file.extension.lowercase()) {
    "png" -> "image/png"
    "webp" -> "image/webp"
    "mp4", "mkv" -> "video/mp4"
    "wav" -> "audio/wav"
    "ogg", "opus" -> "audio/ogg"
    "m4a" -> "audio/mp4"
    else -> "image/jpeg"
}

private fun formatFileBytes(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatVaultDate(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(epochMs))
}

/**
 * Locked Media Vault sheet organizing View Once captures, Saved Statuses, Call Recordings,
 * Saved Avatars, and user custom folders behind device biometrics or Wupp PIN.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaVaultSheet(
    viewOnceMessages: List<MessageEntity>,
    statuses: List<StatusEntity>,
    vaultLockEnabled: Boolean,
    appLockConfig: AppLockConfig,
    onToggleVaultLock: (Boolean) -> Unit,
    onExportFileToGallery: (File, String, String) -> Unit,
    onDismiss: () -> Unit,
    availableContacts: List<Pair<String, String>> = emptyList(),
    avatarAutoFetchEnabled: Boolean = true,
    avatarSelectedOnly: Boolean = false,
    avatarSelectedJids: Set<String> = emptySet(),
    avatarExcludedJids: Set<String> = emptySet(),
    avatarFetchProgress: String? = null,
    onToggleAvatarAutoFetch: (Boolean) -> Unit = {},
    onSetAvatarSelectedOnly: (Boolean) -> Unit = {},
    onUpdateAvatarSelectedJids: (Set<String>) -> Unit = {},
    onUpdateAvatarExcludedJids: (Set<String>) -> Unit = {},
    onFetchAvatarsNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var unlocked by remember(vaultLockEnabled) { mutableStateOf(!vaultLockEnabled) }
    var lockError by remember { mutableStateOf<String?>(null) }
    var pinEntry by remember { mutableStateOf("") }

    var activeFolder by remember { mutableStateOf<VaultFolderTarget>(VaultFolderTarget.Root) }
    var folderRefreshTick by remember { mutableIntStateOf(0) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var avatarPickerMode by remember { mutableStateOf<AvatarContactPickerMode?>(null) }
    var avatarPickerSearch by remember { mutableStateOf("") }
    var previewMediaItem by remember { mutableStateOf<VaultFileItem?>(null) }

    LaunchedEffect(avatarFetchProgress) {
        folderRefreshTick++
    }

    LaunchedEffect(activeFolder) {
        if (activeFolder == VaultFolderTarget.Avatars) {
            val pruned = withContext(Dispatchers.IO) {
                EagerMediaVault.pruneLowResAvatarsInVault(context)
            }
            if (pruned > 0) folderRefreshTick++
        }
    }

    // Inline audio playback state for Call Recordings folder
    var activeAudioPath by remember { mutableStateOf<String?>(null) }
    var isAudioPlaying by remember { mutableStateOf(false) }
    val mediaPlayer = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            }
        }
    }

    val keyguardLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            unlocked = true
            lockError = null
        }
    }

    val importCustomLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val customTarget = activeFolder as? VaultFolderTarget.Custom ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val dir = EagerMediaVault.createCustomVaultFolder(context, customTarget.folderName)
                val imported = EagerMediaVault.importUriToVaultFolder(context, uri, dir)
                if (imported != null) {
                    folderRefreshTick++
                    Toast.makeText(context, appString(R.string.media_vault_saved_to, customTarget.folderName), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun triggerUnlockPrompt() {
        val activity = context.findFragmentActivity()
        if (appLockConfig.mode == AppLockMode.CUSTOM_PIN && appLockConfig.hasCustomPin) {
            // Inline PIN field already handles custom PIN directly.
            return
        }
        if (activity != null) {
            launchDeviceAuthPrompt(
                activity = activity,
                title = appString(R.string.media_vault_unlock_media_vault),
                subtitle = appString(R.string.media_vault_verify_identity_to_view_private_vault),
                cancelText = appString(R.string.media_vault_authentication_cancelled),
                keyguardFallbackLauncher = { intent -> keyguardLauncher.launch(intent) },
                onAuthenticated = {
                    unlocked = true
                    lockError = null
                },
                onErrorMessage = { msg -> lockError = msg }
            )
        } else {
            lockError = appString(R.string.media_vault_no_biometric_device_credential_lock_available)
        }
    }

    LaunchedEffect(vaultLockEnabled, unlocked) {
        if (vaultLockEnabled && !unlocked && appLockConfig.mode != AppLockMode.CUSTOM_PIN) {
            triggerUnlockPrompt()
        }
    }

    val customFolders = remember(folderRefreshTick) { EagerMediaVault.listCustomVaultFolders(context) }
    val callRecordFiles = remember(folderRefreshTick) {
        EagerMediaVault.callRecordingsVaultDir(context)
            .listFiles()
            ?.filter { it.isFile && it.length() > 44L }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }
    val avatarFiles = remember(folderRefreshTick) {
        EagerMediaVault.avatarVaultDir(context)
            .listFiles()
            ?.filter { it.isFile && it.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }
    val statusMediaItems = remember(statuses, folderRefreshTick) {
        val fromDb = statuses.mapNotNull { st ->
            val f = st.localMediaPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L } ?: return@mapNotNull null
            VaultFileItem(
                title = st.senderName.ifBlank { st.senderJid.substringBefore("@") },
                subtitle = (if (st.isRevoked) appString(R.string.media_vault_revoked) else "") + formatVaultDate(st.timestamp),
                file = f,
                mimeType = guessVaultMimeType(f),
                timestampMs = st.timestamp
            )
        }
        val knownPaths = fromDb.mapTo(HashSet()) { it.file.absolutePath }
        val extraFiles = EagerMediaVault.statusVaultDir(context)
            .listFiles()
            ?.filter { it.isFile && it.length() > 0L && !knownPaths.contains(it.absolutePath) }
            ?.map { f ->
                VaultFileItem(
                    title = f.nameWithoutExtension,
                    subtitle = formatVaultDate(f.lastModified()),
                    file = f,
                    mimeType = guessVaultMimeType(f),
                    timestampMs = f.lastModified()
                )
            }
            .orEmpty()
        (fromDb + extraFiles).sortedByDescending { it.timestampMs }
    }
    val viewOnceItems = remember(viewOnceMessages, folderRefreshTick) {
        val fromDb = viewOnceMessages.mapNotNull { msg ->
            val f = msg.localMediaPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L } ?: return@mapNotNull null
            VaultFileItem(
                title = msg.senderName.ifBlank { msg.chatJid.substringBefore("@") },
                subtitle = formatVaultDate(msg.timestamp),
                file = f,
                mimeType = msg.mimeType.ifBlank { guessVaultMimeType(f) },
                timestampMs = msg.timestamp
            )
        }
        val knownPaths = fromDb.mapTo(HashSet()) { it.file.absolutePath }
        val extraFiles = EagerMediaVault.viewOnceVaultDir(context)
            .listFiles()
            ?.filter { it.isFile && it.length() > 0L && !knownPaths.contains(it.absolutePath) }
            ?.map { f ->
                VaultFileItem(
                    title = f.nameWithoutExtension,
                    subtitle = formatVaultDate(f.lastModified()),
                    file = f,
                    mimeType = guessVaultMimeType(f),
                    timestampMs = f.lastModified()
                )
            }
            .orEmpty()
        (fromDb + extraFiles).sortedByDescending { it.timestampMs }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activeFolder != VaultFolderTarget.Root && unlocked) {
                        IconButton(onClick = { activeFolder = VaultFolderTarget.Root }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, appString(R.string.ui_media_vault_folders), tint = colors.textPrimary)
                        }
                    } else {
                        Icon(Icons.Rounded.Shield, null, tint = colors.accentGreen, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        val headerTitle = when (val target = activeFolder) {
                            VaultFolderTarget.Root -> appString(R.string.media_vault_media_vault)
                            VaultFolderTarget.ViewOnce -> appString(R.string.media_vault_view_once_saves)
                            VaultFolderTarget.Statuses -> appString(R.string.media_vault_saved_statuses)
                            VaultFolderTarget.CallRecordings -> appString(R.string.media_vault_call_recordings)
                            VaultFolderTarget.Avatars -> appString(R.string.media_vault_saved_avatars)
                            is VaultFolderTarget.Custom -> target.folderName
                        }
                        Text(headerTitle, color = colors.textPrimary, fontSize = WuppTextSize.TitleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (!unlocked) appString(R.string.media_vault_locked_private_storage) else appString(R.string.media_vault_stored_offline_on_your_device),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, appString(R.string.common_close), tint = colors.textSecondary)
                }
            }

            if (!unlocked) {
                // Vault Lock Gate
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.appSurface),
                    shape = RoundedCornerShape(WuppRadius.XLarge),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(colors.pillActiveBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Lock, null, tint = colors.accentGreen, modifier = Modifier.size(28.dp))
                        }
                        Text(stringResource(R.string.ui_media_vault_media_vault_locked), color = colors.textPrimary, fontSize = WuppTextSize.TitleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = stringResource(R.string.ui_media_vault_biometric_or_pin_verification_required),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall
                        )
                        if (appLockConfig.mode == AppLockMode.CUSTOM_PIN && appLockConfig.hasCustomPin) {
                            OutlinedTextField(
                                value = pinEntry,
                                onValueChange = { next ->
                                    val digits = next.filter { it.isDigit() }.take(8)
                                    pinEntry = digits
                                    if (digits.length >= 4 && AppLockManager.verifyCustomPin(digits)) {
                                        unlocked = true
                                        lockError = null
                                    }
                                },
                                label = { Text(stringResource(R.string.ui_media_vault_enter_wupp_pin)) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(0.75f)
                            )
                        }
                        lockError?.let { err ->
                            Text(err, color = colors.antiDeleteRed, fontSize = WuppTextSize.Label)
                        }
                        Button(
                            onClick = {
                                if (appLockConfig.mode == AppLockMode.CUSTOM_PIN && appLockConfig.hasCustomPin) {
                                    if (AppLockManager.verifyCustomPin(pinEntry)) {
                                        unlocked = true
                                        lockError = null
                                    } else {
                                        lockError = appString(R.string.media_vault_incorrect_pin)
                                    }
                                } else {
                                    triggerUnlockPrompt()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                        ) {
                            Icon(Icons.Rounded.LockOpen, null, tint = colors.accentGreen.contrastingContentColor(), modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.ui_media_vault_unlock_vault), color = colors.accentGreen.contrastingContentColor())
                        }
                    }
                }
            } else {
                // Vault Lock Toggle Bar inside Root
                if (activeFolder == VaultFolderTarget.Root) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.appSurface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ui_media_vault_require_lock_to_open_vault), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.ui_media_vault_protects_saved_view_once_statuses), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                        }
                        Switch(
                            checked = vaultLockEnabled,
                            onCheckedChange = onToggleVaultLock,
                            colors = SwitchDefaults.colors(checkedTrackColor = colors.accentGreen, checkedThumbColor = Color.White)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.ui_media_vault_folders), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showCreateFolderDialog = true }) {
                            Icon(Icons.Rounded.CreateNewFolder, null, tint = colors.accentGreen, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(stringResource(R.string.ui_media_vault_new_folder), color = colors.accentGreen, fontSize = WuppTextSize.BodySmall)
                        }
                    }

                    val folderCards = buildList {
                        add(Triple(appString(R.string.media_vault_statuses), appString(R.string.media_vault_items, statusMediaItems.size), Icons.Rounded.AutoStories to VaultFolderTarget.Statuses))
                        add(Triple(appString(R.string.media_vault_saved_avatars), appString(R.string.media_vault_photos, avatarFiles.size), Icons.Rounded.Face to VaultFolderTarget.Avatars))
                        add(Triple(appString(R.string.ui_full_screen_media_viewer_view_once), appString(R.string.media_vault_items, viewOnceItems.size), Icons.Rounded.VisibilityOff to VaultFolderTarget.ViewOnce))
                        add(Triple(appString(R.string.media_vault_call_recordings), appString(R.string.media_vault_calls, callRecordFiles.size), Icons.Rounded.Call to VaultFolderTarget.CallRecordings))
                        customFolders.forEach { dir ->
                            val count = dir.listFiles()?.count { it.isFile } ?: 0
                            add(Triple(dir.name, appString(R.string.media_vault_files, count), Icons.Rounded.Folder to VaultFolderTarget.Custom(dir.name)))
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(folderCards) { (title, countLabel, iconAndTarget) ->
                            val (icon, target) = iconAndTarget
                            Card(
                                colors = CardDefaults.cardColors(containerColor = colors.appSurface),
                                shape = RoundedCornerShape(WuppRadius.Large),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeFolder = target }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(WuppRadius.Medium))
                                            .background(colors.pillActiveBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(icon, null, tint = colors.accentGreen, modifier = Modifier.size(20.dp))
                                    }
                                    Text(
                                        text = title,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = WuppTextSize.BodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(countLabel, color = colors.textSecondary, fontSize = WuppTextSize.Label)
                                }
                            }
                        }
                    }
                } else if (activeFolder == VaultFolderTarget.CallRecordings) {
                    // Call Recordings List with Inline WAV Player
                    if (callRecordFiles.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.ui_media_vault_no_recorded_calls_yet_tap), color = colors.textSecondary, fontSize = WuppTextSize.Body)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(callRecordFiles, key = { it.absolutePath }) { file ->
                                val isThisPlaying = activeAudioPath == file.absolutePath && isAudioPlaying
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = colors.appSurface),
                                    shape = RoundedCornerShape(WuppRadius.Large)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                if (isThisPlaying) {
                                                    runCatching { mediaPlayer.pause() }
                                                    isAudioPlaying = false
                                                } else {
                                                    runCatching {
                                                        mediaPlayer.reset()
                                                        mediaPlayer.setDataSource(file.absolutePath)
                                                        mediaPlayer.setOnCompletionListener { isAudioPlaying = false }
                                                        mediaPlayer.prepare()
                                                        mediaPlayer.start()
                                                        activeAudioPath = file.absolutePath
                                                        isAudioPlaying = true
                                                    }.onFailure {
                                                        Toast.makeText(context, appString(R.string.media_vault_unable_to_play_recording), Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(colors.pillActiveBg)
                                        ) {
                                            Icon(
                                                imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = appString(R.string.media_vault_play_call_recording),
                                                tint = colors.accentGreen
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.nameWithoutExtension.removePrefix("call_"),
                                                color = colors.textPrimary,
                                                fontSize = WuppTextSize.Body,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${formatVaultDate(file.lastModified())} · ${formatFileBytes(file.length())}",
                                                color = colors.textSecondary,
                                                fontSize = WuppTextSize.Label,
                                                fontFamily = mono
                                            )
                                        }
                                        IconButton(onClick = { onExportFileToGallery(file, file.name, "audio/wav") }) {
                                            Icon(Icons.Rounded.Download, appString(R.string.chat_doc_save_downloads), tint = colors.accentGreen)
                                        }
                                        IconButton(onClick = {
                                            if (activeAudioPath == file.absolutePath) {
                                                runCatching { mediaPlayer.stop() }
                                                isAudioPlaying = false
                                                activeAudioPath = null
                                            }
                                            file.delete()
                                            folderRefreshTick++
                                        }) {
                                            Icon(Icons.Rounded.DeleteOutline, appString(R.string.media_vault_delete_recording), tint = colors.antiDeleteRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Media Grid for ViewOnce, Statuses, Avatars, or Custom Folder
                    val customFolder = activeFolder as? VaultFolderTarget.Custom
                    if (activeFolder == VaultFolderTarget.Avatars) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Large))
                                .background(colors.appSurface)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Fetch pictures on app open",
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Body,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Archives old & new profile photos in Vault",
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Label
                                    )
                                }
                                Switch(
                                    checked = avatarAutoFetchEnabled,
                                    onCheckedChange = onToggleAvatarAutoFetch,
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = colors.accentGreen,
                                        checkedThumbColor = Color.White
                                    )
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = !avatarSelectedOnly,
                                    onClick = { onSetAvatarSelectedOnly(false) },
                                    label = { Text("All contacts", fontSize = WuppTextSize.Label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.pillActiveBg,
                                        selectedLabelColor = colors.accentGreen
                                    )
                                )
                                FilterChip(
                                    selected = avatarSelectedOnly,
                                    onClick = {
                                        onSetAvatarSelectedOnly(true)
                                        avatarPickerSearch = ""
                                        avatarPickerMode = AvatarContactPickerMode.SELECTED
                                    },
                                    label = {
                                        Text(
                                            text = "Selected (${avatarSelectedJids.size})",
                                            fontSize = WuppTextSize.Label
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.pillActiveBg,
                                        selectedLabelColor = colors.accentGreen
                                    )
                                )
                                FilterChip(
                                    selected = avatarExcludedJids.isNotEmpty(),
                                    onClick = {
                                        avatarPickerSearch = ""
                                        avatarPickerMode = AvatarContactPickerMode.EXCLUDED
                                    },
                                    label = {
                                        Text(
                                            text = "Excluded (${avatarExcludedJids.size})",
                                            fontSize = WuppTextSize.Label
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.antiDeleteRed.copy(alpha = 0.16f),
                                        selectedLabelColor = colors.antiDeleteRed
                                    )
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = onFetchAvatarsNow,
                                    enabled = avatarFetchProgress == null
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = avatarFetchProgress ?: "Fetch now",
                                        fontSize = WuppTextSize.Label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (customFolder != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    importCustomLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(stringResource(R.string.ui_media_vault_import_media), fontSize = WuppTextSize.BodySmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    EagerMediaVault.deleteCustomVaultFolder(context, customFolder.folderName)
                                    activeFolder = VaultFolderTarget.Root
                                    folderRefreshTick++
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, null, tint = colors.antiDeleteRed, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.ui_media_vault_delete_folder), color = colors.antiDeleteRed, fontSize = WuppTextSize.BodySmall)
                            }
                        }
                    }

                    val gridItems: List<VaultFileItem> = when (activeFolder) {
                        VaultFolderTarget.ViewOnce -> viewOnceItems
                        VaultFolderTarget.Statuses -> statusMediaItems
                        VaultFolderTarget.Avatars -> avatarFiles.map { f ->
                            VaultFileItem(
                                title = EagerMediaVault.parseAvatarVaultDisplayTitle(f),
                                subtitle = formatVaultDate(f.lastModified()),
                                file = f,
                                mimeType = guessVaultMimeType(f),
                                timestampMs = f.lastModified()
                            )
                        }
                        is VaultFolderTarget.Custom -> EagerMediaVault.createCustomVaultFolder(context, customFolder!!.folderName)
                            .listFiles()
                            ?.filter { it.isFile && it.length() > 0L }
                            ?.sortedByDescending { it.lastModified() }
                            ?.map { f ->
                                VaultFileItem(
                                    title = f.nameWithoutExtension,
                                    subtitle = formatVaultDate(f.lastModified()),
                                    file = f,
                                    mimeType = guessVaultMimeType(f),
                                    timestampMs = f.lastModified()
                                )
                            }
                            .orEmpty()
                        else -> emptyList()
                    }

                    if (gridItems.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.ui_media_vault_this_folder_is_empty), color = colors.textSecondary, fontSize = WuppTextSize.Body)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(gridItems, key = { it.file.absolutePath }) { item ->
                                val thumb by produceState<ImageBitmap?>(initialValue = null, item.file.absolutePath) {
                                    value = withContext(Dispatchers.IO) {
                                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                                        BitmapFactory.decodeFile(item.file.absolutePath, opts)?.asImageBitmap()
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(WuppRadius.Medium))
                                        .background(colors.appSurface)
                                        .border(0.7.dp, colors.divider, RoundedCornerShape(WuppRadius.Medium))
                                        .clickable { previewMediaItem = item },
                                    contentAlignment = Alignment.BottomStart
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb!!,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0x99000000))
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = item.title,
                                            color = Color.White,
                                            fontSize = WuppTextSize.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    avatarPickerMode?.let { mode ->
        val isExcludeMode = mode == AvatarContactPickerMode.EXCLUDED
        val activeSet = if (isExcludeMode) avatarExcludedJids else avatarSelectedJids
        val onUpdateSet: (Set<String>) -> Unit = if (isExcludeMode) {
            onUpdateAvatarExcludedJids
        } else {
            onUpdateAvatarSelectedJids
        }
        val query = avatarPickerSearch.trim().lowercase()
        val filteredContacts = remember(availableContacts, query) {
            if (query.isBlank()) availableContacts
            else availableContacts.filter { (jid, name) ->
                name.lowercase().contains(query) || jid.substringBefore("@").contains(query)
            }
        }
        AlertDialog(
            onDismissRequest = { avatarPickerMode = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = if (isExcludeMode) {
                        "Exclude contacts (${activeSet.size})"
                    } else {
                        "Select contacts (${activeSet.size})"
                    },
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = avatarPickerSearch,
                        onValueChange = { avatarPickerSearch = it },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = colors.textSecondary) },
                        placeholder = { Text("Search contacts") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                    ) {
                        items(filteredContacts, key = { it.first }) { (jid, name) ->
                            val checked = jid in activeSet
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = activeSet.toMutableSet()
                                        if (checked) next.remove(jid) else next.add(jid)
                                        onUpdateSet(next)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        val next = activeSet.toMutableSet()
                                        if (isChecked) next.add(jid) else next.remove(jid)
                                        onUpdateSet(next)
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = name,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Body,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = jid.substringBefore("@"),
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Label,
                                        fontFamily = mono
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { avatarPickerMode = null },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(
                        text = "Done",
                        color = colors.accentGreen.contrastingContentColor()
                    )
                }
            },
            dismissButton = {
                if (activeSet.isNotEmpty()) {
                    TextButton(onClick = { onUpdateSet(emptySet()) }) {
                        Text("Clear", color = colors.textSecondary)
                    }
                }
            }
        )
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_media_vault_create_vault_folder), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it.take(36) },
                    label = { Text(stringResource(R.string.ui_media_vault_folder_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            EagerMediaVault.createCustomVaultFolder(context, newFolderName)
                            newFolderName = ""
                            folderRefreshTick++
                            showCreateFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(stringResource(R.string.ui_media_vault_create), color = colors.accentGreen.contrastingContentColor())
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    previewMediaItem?.let { item ->
        val fullBmp by produceState<ImageBitmap?>(initialValue = null, item.file.absolutePath) {
            value = withContext(Dispatchers.IO) {
                decodeBoundedBitmap(item.file.absolutePath)?.asImageBitmap()
            }
        }
        AlertDialog(
            onDismissRequest = { previewMediaItem = null },
            containerColor = colors.elevatedBar,
            title = { Text(item.title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = WuppTextSize.Title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fullBmp?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = item.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(290.dp)
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                        )
                    }
                    Text("${item.subtitle} · ${formatFileBytes(item.file.length())}", color = colors.textSecondary, fontSize = WuppTextSize.Label)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onExportFileToGallery(item.file, item.file.name, item.mimeType)
                        previewMediaItem = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(stringResource(R.string.ui_media_vault_save_to_gallery), color = colors.accentGreen.contrastingContentColor())
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            item.file.delete()
                            previewMediaItem = null
                            folderRefreshTick++
                        }
                    ) {
                        Text(stringResource(R.string.chat_peek_delete), color = colors.antiDeleteRed)
                    }
                    TextButton(onClick = { previewMediaItem = null }) { Text(stringResource(R.string.common_close)) }
                }
            }
        )
    }
}
