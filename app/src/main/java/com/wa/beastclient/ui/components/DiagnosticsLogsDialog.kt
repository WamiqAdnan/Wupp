package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.contrastingContentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

@Composable
fun DiagnosticsLogsDialog(
    onDismiss: () -> Unit,
    onLogsCleared: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var refreshNonce by remember { mutableIntStateOf(0) }
    var previewText by remember { mutableStateOf(appString(R.string.diagnostics_logs_loading_logs)) }
    var hasCrash by remember { mutableStateOf(false) }
    val isAndroidMode = remember(context) { WaRealtimeService.isAndroidCompanionEnabled(context) }
    var expVersionInput by remember(isAndroidMode) {
        mutableStateOf(
            if (isAndroidMode) WaRealtimeService.readAndroidCompanionVersion(context) else ""
        )
    }

    LaunchedEffect(refreshNonce) {
        val (text, crashExists) = withContext(Dispatchers.IO) {
            AppLogManager.readLogPreview(context, maxLines = 180) to AppLogManager.hasCrashLog(context)
        }
        previewText = text
        hasCrash = crashExists
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        AppLogManager.writeReportToStream(context, stream).getOrThrow()
                    } ?: error(appString(R.string.diagnostics_logs_unable_to_open_destination_file))
                }
            }
            Toast.makeText(
                context,
                result.fold(
                    onSuccess = { appString(R.string.diagnostics_logs_saved_log_file_successfully) },
                    onFailure = { err -> err.message ?: appString(R.string.diagnostics_logs_save_failed) }
                ),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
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
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = if (hasCrash) colors.antiDeleteRed else colors.brightGreen
                )
                Text(
                    text = stringResource(R.string.ui_diagnostics_logs_diagnostics_crash_logs),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasCrash) {
                    Surface(
                        color = colors.antiDeleteRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.ui_diagnostics_logs_crash_log_recorded_from_a),
                            color = colors.antiDeleteRed,
                            fontSize = WuppTextSize.Label,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.ui_diagnostics_logs_app_voice_recorder_call_and),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                }

                if (isAndroidMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = expVersionInput,
                            onValueChange = { expVersionInput = it },
                            singleLine = true,
                            label = { Text(appString(R.string.diagnostics_logs_view_once_app_version), fontSize = WuppTextSize.Caption) },
                            placeholder = { Text("2.26.48.5", fontSize = WuppTextSize.BodySmall) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                focusedBorderColor = colors.brightGreen,
                                unfocusedBorderColor = colors.divider,
                                focusedLabelColor = colors.brightGreen,
                                unfocusedLabelColor = colors.textSecondary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                WaRealtimeService
                                    .updateAndroidCompanionVersionAndReconnect(context, expVersionInput)
                                    .onSuccess { ver ->
                                        expVersionInput = ver
                                        refreshNonce++
                                        Toast.makeText(context, appString(R.string.diagnostics_logs_version_set_to_reconnecting, ver), Toast.LENGTH_SHORT).show()
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message ?: appString(R.string.diagnostics_logs_invalid_version), Toast.LENGTH_SHORT).show()
                                    }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.brightGreen,
                                contentColor = colors.brightGreen.contrastingContentColor()
                            ),
                            shape = RoundedCornerShape(WuppRadius.Medium)
                        ) {
                            Text(appString(R.string.diagnostics_logs_apply), fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 300.dp)
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(if (colors.isDark) Color(0xFF0C1013) else colors.appSurface)
                        .border(0.7.dp, colors.divider, RoundedCornerShape(WuppRadius.Medium))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = previewText,
                        color = colors.textPrimary,
                        fontFamily = mono,
                        fontSize = WuppTextSize.Caption,
                        lineHeight = 14.sp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    AppLogManager.saveLogsToDownloads(context)
                                }
                                res.onSuccess { path ->
                                    AppLogManager.dismissCrashNotice(context)
                                    Toast.makeText(context, appString(R.string.media_vault_saved_to, path), Toast.LENGTH_LONG).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: appString(R.string.diagnostics_logs_unable_to_save), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.common_save), fontSize = WuppTextSize.BodySmall)
                    }
                    OutlinedButton(
                        onClick = {
                            saveAsLauncher.launch(AppLogManager.suggestedLogFileName())
                        },
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_diagnostics_logs_save_as), fontSize = WuppTextSize.BodySmall)
                    }
                }

                Button(
                    onClick = {
                        scope.launch {
                            val shareIntent = withContext(Dispatchers.IO) {
                                AppLogManager.buildShareLogsIntent(context)
                            }
                            if (shareIntent != null) {
                                AppLogManager.dismissCrashNotice(context)
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, appString(R.string.diagnostics_logs_share_wupp_logs)))
                                }.onFailure {
                                    Toast.makeText(context, appString(R.string.diagnostics_logs_no_app_available_to_share_file), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, appString(R.string.diagnostics_logs_unable_to_create_shareable_log_file), Toast.LENGTH_SHORT).show()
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
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.ui_diagnostics_logs_share_log_file), fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.brightGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                AppLogManager.clearLogs(context)
                onLogsCleared()
                refreshNonce++
                Toast.makeText(context, appString(R.string.diagnostics_logs_logs_cleared), Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.antiDeleteRed, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.ui_diagnostics_logs_clear), color = colors.antiDeleteRed)
            }
        }
    )
}
