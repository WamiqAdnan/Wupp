package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.settings.SettingsBackupFormat
import com.wa.beastclient.domain.settings.SettingsBackupManager
import com.wa.beastclient.domain.settings.SettingsBackupParseResult
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which half of settings backup the dialog shows. */
enum class SettingsBackupMode { BACKUP, RESTORE }

/**
 * Back up settings to a file (or copy the JSON), or restore them from a file or pasted text.
 * Everything happens on the phone.
 *
 * [ownJid] is the current WhatsApp account JID ("" if unknown). It is written into backups and
 * used to decide whether per-chat settings in a backup belong to this account.
 */
@Composable
fun SettingsBackupDialog(
    mode: SettingsBackupMode,
    ownJid: String,
    onDismiss: () -> Unit,
    onLanguageChanged: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember(context) { WaUiDatabase.getInstance(context).waDao() }

    // Kept across rotation and process death, but very large pastes are not saved (Bundle size limit).
    var pastedJson by rememberSaveable(
        saver = Saver<MutableState<String>, String>(
            save = { state -> state.value.takeIf { it.length <= 100_000 }.orEmpty() },
            restore = { mutableStateOf(it) }
        )
    ) { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var languageChanged by rememberSaveable { mutableStateOf(false) }

    // Closing by Close, back or an outside tap all land here, so a language change always restarts the app UI.
    val closeDialog = { if (languageChanged) onLanguageChanged() else onDismiss() }
    var pendingBackup by remember { mutableStateOf<SettingsBackupParseResult.Success?>(null) }
    var includeChats by rememberSaveable { mutableStateOf(true) }
    var lastBackup by remember { mutableStateOf(SettingsBackupLocations.lastBackup(context)) }
    val canUpdateLast = remember(lastBackup) { lastBackup?.let { isUriWritable(context, it.uri) } == true }

    fun toast(text: String, long: Boolean = false) {
        Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    fun checkJson(raw: String) {
        when (val result = SettingsBackupManager.preview(raw)) {
            is SettingsBackupParseResult.Success -> {
                errorText = null
                resultText = null
                pendingBackup = result
            }
            is SettingsBackupParseResult.Failure -> errorText = result.message
        }
    }

    /** Builds the JSON and writes it to [uri]. The JSON is built first so a failed export never empties an old file. */
    suspend fun writeBackup(uri: Uri): Boolean {
        val json = try {
            SettingsBackupManager.exportJson(dao, ownJid, includeChats)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        return withContext(Dispatchers.IO) { writeBytesTo(context, uri, json.toByteArray(Charsets.UTF_8)) }
    }

    val saveLauncher = rememberLauncherForActivityResult(CreateBackupDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (writeBackup(uri)) {
                val name = displayNameOf(context, uri)
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: SettingsBackupManager.DEFAULT_FILE_NAME
                val previous = SettingsBackupLocations.lastBackup(context)?.uri
                persistWritePermission(context, uri)
                SettingsBackupLocations.rememberBackup(context, uri, name)
                // Give back the grant for the old backup file so we don't pile up persisted grants.
                if (previous != null && previous != uri) releasePersistedPermission(context, previous)
                lastBackup = SettingsBackupLocations.lastBackup(context)
                toast(context.getString(R.string.backup_saved))
            } else {
                toast(context.getString(R.string.backup_save_failed))
            }
        }
    }

    fun launchSaveAs() {
        val last = lastBackup
        saveLauncher.launch(
            BackupFileRequest(
                fileName = last?.name?.takeIf { it.isNotBlank() } ?: SettingsBackupManager.DEFAULT_FILE_NAME,
                initialUri = last?.uri
            )
        )
    }

    val openLauncher = rememberLauncherForActivityResult(OpenBackupDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // The picker hint (EXTRA_INITIAL_URI) doesn't need a lasting read grant, so we don't take one.
        SettingsBackupLocations.rememberRestore(context, uri)
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val limit = SettingsBackupFormat.MAX_INPUT_CHARS + 1
                        val bytes = stream.readNBytesCompat(limit)
                        String(bytes, Charsets.UTF_8)
                    } ?: error(appString(R.string.settings_backup_couldn_t_open_the_file))
                }
            }
            text.fold(
                onSuccess = { checkJson(it) },
                onFailure = { errorText = context.getString(R.string.restore_read_failed) }
            )
        }
    }

    AlertDialog(
        onDismissRequest = closeDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        containerColor = colors.elevatedBar,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (mode == SettingsBackupMode.BACKUP) Icons.Rounded.Backup else Icons.Rounded.Restore,
                    contentDescription = null,
                    tint = colors.brightGreen
                )
                Text(
                    text = stringResource(
                        if (mode == SettingsBackupMode.BACKUP) R.string.backup_dialog_title else R.string.restore_dialog_title
                    ),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        if (mode == SettingsBackupMode.BACKUP) R.string.backup_intro else R.string.restore_intro
                    ),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 17.sp
                )

                if (mode == SettingsBackupMode.BACKUP) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.backup_include_chats_title),
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = WuppTextSize.Body
                            )
                            Text(
                                text = stringResource(R.string.backup_include_chats_note),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Label,
                                lineHeight = 16.sp
                            )
                        }
                        Switch(
                            checked = includeChats,
                            onCheckedChange = { includeChats = it },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = colors.brightGreen,
                                checkedThumbColor = colors.brightGreen.contrastingContentColor()
                            )
                        )
                    }

                    val last = lastBackup
                    if (last != null && canUpdateLast) {
                        Button(
                            onClick = {
                                scope.launch {
                                    if (writeBackup(last.uri)) {
                                        toast(context.getString(R.string.backup_updated))
                                    } else {
                                        SettingsBackupLocations.forgetBackup(context)
                                        lastBackup = null
                                        toast(context.getString(R.string.backup_last_failed), long = true)
                                        launchSaveAs()
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brightGreen,
                                contentColor = colors.brightGreen.contrastingContentColor()
                            ),
                            shape = RoundedCornerShape(WuppRadius.Medium),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Update, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(stringResource(R.string.backup_update_last), fontWeight = FontWeight.SemiBold)
                                Text(last.name, fontSize = WuppTextSize.Caption, maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = { launchSaveAs() },
                            shape = RoundedCornerShape(WuppRadius.Medium),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.backup_save_as_new), fontSize = WuppTextSize.BodySmall)
                        }
                    } else {
                        Button(
                            onClick = { launchSaveAs() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brightGreen,
                                contentColor = colors.brightGreen.contrastingContentColor()
                            ),
                            shape = RoundedCornerShape(WuppRadius.Medium),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.SaveAs, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.backup_save_as_new), fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val json = try {
                                    SettingsBackupManager.exportJson(dao, ownJid, includeChats)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    null
                                }
                                val copied = json != null && copyToClipboard(context, json)
                                toast(
                                    context.getString(
                                        if (copied) R.string.backup_json_copied else R.string.backup_copy_failed
                                    )
                                )
                            }
                        },
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.backup_copy_json), fontSize = WuppTextSize.BodySmall)
                    }
                } else {
                    Button(
                        onClick = {
                            errorText = null
                            openLauncher.launch(SettingsBackupLocations.restoreStartUri(context))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.brightGreen,
                            contentColor = colors.brightGreen.contrastingContentColor()
                        ),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.restore_choose_file), fontWeight = FontWeight.SemiBold)
                    }

                    HorizontalDivider(color = colors.divider, thickness = 0.7.dp)

                    OutlinedTextField(
                        value = pastedJson,
                        onValueChange = {
                            pastedJson = it.take(SettingsBackupFormat.MAX_INPUT_CHARS + 1)
                            errorText = null
                        },
                        label = { Text(stringResource(R.string.restore_paste_label)) },
                        placeholder = { Text("{ \"format\": \"wupp-settings\", ... }") },
                        textStyle = TextStyle(fontFamily = mono, fontSize = WuppTextSize.Caption, color = colors.textPrimary),
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp)
                    )

                    OutlinedButton(
                        onClick = { checkJson(pastedJson) },
                        enabled = pastedJson.isNotBlank(),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.restore_paste_button), fontSize = WuppTextSize.BodySmall)
                    }
                }

                resultText?.let { msg ->
                    Surface(
                        color = colors.brightGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                errorText?.let { msg ->
                    Surface(
                        color = colors.antiDeleteRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            color = colors.antiDeleteRed,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = closeDialog) {
                Text(stringResource(R.string.backup_close), color = colors.brightGreen)
            }
        }
    )

    pendingBackup?.let { backup ->
        val chatsWillApply = SettingsBackupManager.willApplyChats(backup, ownJid)
        AlertDialog(
            onDismissRequest = { pendingBackup = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = stringResource(R.string.restore_confirm_title),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            },
            text = {
                val from = buildString {
                    if (backup.appVersion.isNotBlank()) {
                        append(context.getString(R.string.restore_from_version, backup.appVersion))
                    }
                    if (backup.exportedAt.isNotBlank()) {
                        if (isNotEmpty()) append(", ")
                        append(
                            context.getString(
                                R.string.restore_saved_at,
                                backup.exportedAt.replace('T', ' ').removeSuffix("Z")
                            )
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = buildString {
                            append(
                                if (backup.chats.isNotEmpty() && chatsWillApply) {
                                    context.getString(
                                        R.string.restore_confirm_body_chats,
                                        backup.totalCount,
                                        backup.chatSettingCount
                                    )
                                } else {
                                    context.getString(R.string.restore_confirm_body, backup.totalCount)
                                }
                            )
                            if (from.isNotBlank()) append("\n\n$from")
                        },
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        lineHeight = 20.sp
                    )
                    if (backup.chats.isNotEmpty() && !chatsWillApply) {
                        Surface(
                            color = colors.antiDeleteRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(WuppRadius.Medium),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.restore_chats_skipped_warning),
                                color = colors.antiDeleteRed,
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingBackup = null
                    scope.launch {
                        val summary = withContext(NonCancellable) {
                            runCatching { SettingsBackupManager.apply(context, dao, backup, ownJid) }
                        }
                        summary.onSuccess { s ->
                            pastedJson = ""
                            // Both numbers count settings: "settings" are the global ones, "per-chat" the chat ones.
                            val chatCount = s.chatSettingsTotal
                            val lines = ArrayList<String>()
                            lines += when {
                                s.appliedCount == 0 && chatCount == 0 -> context.getString(R.string.restore_nothing)
                                chatCount > 0 -> context.getString(R.string.restore_done_chats, s.appliedCount, chatCount)
                                else -> context.getString(R.string.restore_done, s.appliedCount)
                            }
                            if (s.chatSettingsPending > 0) {
                                lines += context.getString(R.string.restore_chats_pending, s.chatSettingsPending)
                            }
                            if (s.lockedSkipped > 0) {
                                lines += context.getString(R.string.restore_locked_skipped, s.lockedSkipped)
                            }
                            if (s.chatsSkippedOtherAccount) {
                                lines += context.getString(R.string.restore_chats_skipped_toast)
                            }
                            // Toasts get cut to two lines on new Android, so the details live in the dialog.
                            resultText = lines.joinToString("\n")
                            toast(lines.first())
                            // Keep the summary on screen. The restart happens when the dialog is closed.
                            if (s.languageChanged) languageChanged = true
                        }.onFailure {
                            errorText = context.getString(R.string.restore_failed)
                        }
                    }
                }) {
                    Text(
                        stringResource(R.string.restore_replace),
                        color = colors.brightGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBackup = null }) {
                    Text(stringResource(R.string.restore_cancel), color = colors.textSecondary)
                }
            }
        )
    }
}

/** What the Save picker should suggest. */
private data class BackupFileRequest(val fileName: String, val initialUri: Uri?)

/** Save picker (ACTION_CREATE_DOCUMENT) that opens near the last backup and asks for a lasting write grant. */
private class CreateBackupDocument : ActivityResultContract<BackupFileRequest, Uri?>() {
    override fun createIntent(context: Context, input: BackupFileRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, input.fileName)
            input.initialUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

/** Open picker (ACTION_OPEN_DOCUMENT) that lists JSON and plain files from any file manager. */
private class OpenBackupDocument : ActivityResultContract<Uri?, Uri?>() {
    override fun createIntent(context: Context, input: Uri?): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "application/octet-stream")
            )
            input?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

private data class LastBackupFile(val uri: Uri, val name: String)

/**
 * Remembers where the last backup and the last restore file were, so the pickers can start there.
 * Lives in its own device-level preferences file, so it is never part of an exported backup.
 */
private object SettingsBackupLocations {
    private const val PREFS = "wupp_settings_backup_prefs"
    private const val KEY_BACKUP_URI = "last_backup_uri"
    private const val KEY_BACKUP_NAME = "last_backup_name"
    private const val KEY_RESTORE_URI = "last_restore_uri"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastBackup(context: Context): LastBackupFile? {
        val p = prefs(context)
        val uri = p.getString(KEY_BACKUP_URI, null)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) } ?: return null
        val name = p.getString(KEY_BACKUP_NAME, null).orEmpty()
        return LastBackupFile(uri, name.ifBlank { SettingsBackupManager.DEFAULT_FILE_NAME })
    }

    fun rememberBackup(context: Context, uri: Uri, name: String) {
        prefs(context).edit()
            .putString(KEY_BACKUP_URI, uri.toString())
            .putString(KEY_BACKUP_NAME, name)
            .apply()
    }

    fun forgetBackup(context: Context) {
        prefs(context).edit().remove(KEY_BACKUP_URI).remove(KEY_BACKUP_NAME).apply()
    }

    fun rememberRestore(context: Context, uri: Uri) {
        prefs(context).edit().putString(KEY_RESTORE_URI, uri.toString()).apply()
    }

    /** Last restore location, or the last backup location if nothing was restored yet. */
    fun restoreStartUri(context: Context): Uri? {
        val restore = prefs(context).getString(KEY_RESTORE_URI, null)?.takeIf { it.isNotBlank() }
        return restore?.let { Uri.parse(it) } ?: lastBackup(context)?.uri
    }
}

private fun isUriWritable(context: Context, uri: Uri): Boolean =
    runCatching {
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }.getOrDefault(false)

/** Keeps write access to a freshly saved file so "Update last backup" works after a restart. */
private fun persistWritePermission(context: Context, uri: Uri) {
    try {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    } catch (_: SecurityException) {
        // Some providers don't allow lasting grants. "Update last backup" is then hidden next time.
    } catch (_: IllegalArgumentException) {
    }
}

/** Gives back a lasting grant we no longer need. Never throws. */
private fun releasePersistedPermission(context: Context, uri: Uri) {
    try {
        context.contentResolver.releasePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    } catch (_: Exception) {
    }
}

/**
 * Writes [bytes] over the whole file. Uses "rwt" and trims the file to the written length, because
 * some providers ignore truncate mode. Falls back to a plain "wt" stream if that doesn't work.
 */
private fun writeBytesTo(context: Context, uri: Uri, bytes: ByteArray): Boolean {
    val viaDescriptor = runCatching {
        context.contentResolver.openFileDescriptor(uri, "rwt")?.use { pfd ->
            FileOutputStream(pfd.fileDescriptor).use { out ->
                out.write(bytes)
                out.flush()
                out.channel.truncate(bytes.size.toLong())
                runCatching { out.fd.sync() }
            }
            true
        } ?: false
    }.getOrDefault(false)
    if (viaDescriptor) return true
    return runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
    }.getOrDefault(false)
}

/** Copies [text] to the clipboard, marked sensitive on Android 13+ (it can hold phone numbers). Returns false on failure. */
private fun copyToClipboard(context: Context, text: String): Boolean =
    try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cm == null) {
            false
        } else {
            val clip = ClipData.newPlainText("Wupp settings", text)
            if (Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm.setPrimaryClip(clip)
            true
        }
    } catch (_: Exception) {
        false
    }

private fun displayNameOf(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()

/** Reads at most [limit] bytes. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8 * 1024)
    var total = 0
    while (total < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - total))
        if (n < 0) break
        out.write(buf, 0, n)
        total += n
    }
    return out.toByteArray()
}
