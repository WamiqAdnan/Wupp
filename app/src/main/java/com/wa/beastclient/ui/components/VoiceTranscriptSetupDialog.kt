package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.data.media.TranscriptModelDownloadState
import com.wa.beastclient.data.media.VoiceTranscriptionManager
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen "Transcript language" setup & language picker matching official WhatsApp's
 * Voice Message Transcripts setup screen.
 */
@Composable
fun VoiceTranscriptSetupDialog(
    onDismiss: () -> Unit,
    onSetupReady: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val state by VoiceTranscriptionManager.state.collectAsStateWithLifecycle()
    val deviceCode = remember { VoiceTranscriptionManager.resolveDeviceLanguageCode(Locale.getDefault()) }
    val languages = remember { VoiceTranscriptionManager.orderedLanguages(Locale.getDefault()) }
    var selectedCode by remember(state.languageCode) { mutableStateOf(state.languageCode) }
    val downloadState = state.downloadState
    val isDownloading = downloadState is TranscriptModelDownloadState.Downloading

    Dialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.appSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar: Close X + "Transcript language"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (isDownloading) VoiceTranscriptionManager.cancelModelDownload()
                            onDismiss()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.voice_transcript_language_title),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Headline,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.divider.copy(alpha = 0.6f)
                )

                // Language radio list
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(top = 18.dp, bottom = 16.dp)
                ) {
                    item(key = "subtitle") {
                        Text(
                            text = stringResource(R.string.voice_transcript_language_prompt),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Body,
                            lineHeight = 20.sp,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    items(languages, key = { it.code }) { lang ->
                        val isSelected = selectedCode == lang.code
                        val isDeviceLang = lang.code == deviceCode
                        val primaryLabel = if (lang.code == "auto") {
                            stringResource(R.string.voice_transcript_language_auto)
                        } else {
                            lang.nativeName
                        }
                        val secondaryLabel = when {
                            isDeviceLang -> stringResource(R.string.voice_transcript_device_language)
                            lang.code == "auto" -> stringResource(R.string.voice_transcript_language_auto_subtitle)
                            lang.nativeName == lang.englishName -> null
                            else -> lang.englishName
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isDownloading) {
                                    selectedCode = lang.code
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = if (!isDownloading) {
                                    { selectedCode = lang.code }
                                } else null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colors.accentGreen,
                                    unselectedColor = colors.textSecondary
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = primaryLabel,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Title,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!secondaryLabel.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = secondaryLabel,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Body,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom action area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.appSurface)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (downloadState) {
                        is TranscriptModelDownloadState.Downloading -> {
                            val pct = (downloadState.progress * 100f).roundToInt().coerceIn(0, 100)
                            val doneMb = (downloadState.downloadedBytes / (1024L * 1024L)).toInt()
                            val totalMb = (downloadState.totalBytes / (1024L * 1024L))
                                .toInt()
                                .coerceAtLeast(VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.voice_transcript_downloading_percent, pct),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.voice_transcript_download_mb, doneMb, totalMb),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.BodySmall
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { downloadState.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = colors.accentGreen,
                                trackColor = colors.divider.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = { VoiceTranscriptionManager.cancelModelDownload() }
                            ) {
                                Text(
                                    text = stringResource(R.string.common_cancel),
                                    color = colors.textSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        is TranscriptModelDownloadState.Error -> {
                            Text(
                                text = stringResource(R.string.voice_transcript_download_failed),
                                color = colors.antiDeleteRed,
                                fontSize = WuppTextSize.BodySmall,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            Button(
                                onClick = {
                                    VoiceTranscriptionManager.startModelDownload(
                                        context = context,
                                        selectedLanguageCode = selectedCode,
                                        onComplete = {
                                            onSetupReady()
                                            onDismiss()
                                        }
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentGreen,
                                    contentColor = if (colors.isDark) WuppFixedColors.OnAccent else Color.White
                                )
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.voice_transcript_retry_setup,
                                        VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB
                                    ),
                                    fontSize = WuppTextSize.BodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        TranscriptModelDownloadState.Idle -> {
                            if (state.isModelDownloaded) {
                                Button(
                                    onClick = {
                                        VoiceTranscriptionManager.setLanguage(context, selectedCode)
                                        VoiceTranscriptionManager.setEnabled(context, true)
                                        onSetupReady()
                                        onDismiss()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentGreen,
                                        contentColor = if (colors.isDark) WuppFixedColors.OnAccent else Color.White
                                    )
                                ) {
                                    Text(
                                        text = stringResource(R.string.common_save),
                                        fontSize = WuppTextSize.BodyLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(
                                    onClick = {
                                        VoiceTranscriptionManager.deleteModel(context)
                                        onDismiss()
                                    }
                                ) {
                                    val sizeMb = (state.modelSizeBytes / (1024L * 1024L))
                                        .toInt()
                                        .coerceAtLeast(VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB)
                                    Text(
                                        text = stringResource(R.string.voice_transcript_remove_model, sizeMb),
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.BodySmall
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        VoiceTranscriptionManager.startModelDownload(
                                            context = context,
                                            selectedLanguageCode = selectedCode,
                                            onComplete = {
                                                onSetupReady()
                                                onDismiss()
                                            }
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentGreen,
                                        contentColor = if (colors.isDark) WuppFixedColors.OnAccent else Color.White
                                    )
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.voice_transcript_setup_now_mb,
                                            VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB
                                        ),
                                        fontSize = WuppTextSize.BodyLarge,
                                        fontWeight = FontWeight.SemiBold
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
