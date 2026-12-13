package com.wa.beastclient.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.data.emoji.EmojiFontManager
import com.wa.beastclient.data.emoji.EmojiStyle
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.launch

private const val EMOJI_PREVIEW = "😀 😂 😍 👍 🎉 ❤️ 🔥"

/**
 * Pick how emoji look in chats (#497): the phone's own, an open-licensed set downloaded on
 * demand, or a font the user imports. Fonts only switch once they're fully on the phone.
 */
@Composable
fun EmojiStyleDialog(
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fontVersion by EmojiFontManager.fontVersion.collectAsState()
    val progress = remember { mutableStateMapOf<EmojiStyle, Float>() }
    var errorText by remember { mutableStateOf<String?>(null) }
    val failedText = stringResource(R.string.emoji_style_download_failed)
    val importFailedText = stringResource(R.string.emoji_style_import_failed)

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                EmojiFontManager.importCustom(context, uri)
                    .onSuccess { onSelect(EmojiStyle.CUSTOM.key) }
                    .onFailure { errorText = importFailedText }
            }
        }
    }

    fun choose(style: EmojiStyle) {
        errorText = null
        when {
            EmojiFontManager.isReady(context, style) -> onSelect(style.key)
            style == EmojiStyle.CUSTOM -> importLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream"))
            style.isDownloadable && style !in progress -> {
                progress[style] = 0f
                scope.launch {
                    EmojiFontManager.download(context, style) { p -> progress[style] = p }
                        .onSuccess { onSelect(style.key) }
                        .onFailure { errorText = failedText }
                    progress.remove(style)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(stringResource(R.string.emoji_style_title), color = colors.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EmojiStyle.entries.forEach { style ->
                    val ready = remember(style, fontVersion) { EmojiFontManager.isReady(context, style) }
                    val previewFamily = remember(style, fontVersion, ready) {
                        if (!ready || style == EmojiStyle.SYSTEM) {
                            null
                        } else {
                            EmojiFontManager.fileFor(context, style)?.let { file ->
                                runCatching { FontFamily(androidx.compose.ui.text.font.Font(file)) }.getOrNull()
                            }
                        }
                    }
                    val selected = style.key == selectedKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { choose(style) })
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = colors.accentGreen)
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(stringResource(style.labelRes), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
                            val sub = when {
                                style in progress -> stringResource(R.string.emoji_style_downloading)
                                style == EmojiStyle.CUSTOM && !ready -> stringResource(R.string.emoji_style_custom_hint)
                                style.isDownloadable && !ready ->
                                    stringResource(R.string.emoji_style_download_size, formatBytesCompact(style.sizeBytes))
                                else -> null
                            }
                            if (sub != null) {
                                Text(sub, color = colors.textSecondary, fontSize = WuppTextSize.Label)
                            }
                            if (ready || style == EmojiStyle.SYSTEM) {
                                Text(EMOJI_PREVIEW, fontFamily = previewFamily, fontSize = WuppTextSize.TitleLarge, maxLines = 1)
                            }
                            progress[style]?.let { p ->
                                LinearProgressIndicator(
                                    progress = { p },
                                    color = colors.accentGreen,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                )
                            }
                            if (style.creditRes != 0) {
                                Text(stringResource(style.creditRes), color = colors.textSecondary.copy(alpha = 0.75f), fontSize = WuppTextSize.Caption)
                            }
                        }
                        // Downloaded or imported fonts that aren't in use can be removed to free space.
                        if (ready && !selected && style != EmojiStyle.SYSTEM) {
                            IconButton(onClick = { EmojiFontManager.delete(context, style) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.emoji_style_remove), tint = colors.textSecondary)
                            }
                        }
                    }
                }
                if (selectedKey == EmojiStyle.CUSTOM.key) {
                    Text(
                        text = stringResource(R.string.emoji_style_import_other),
                        color = colors.accentGreen,
                        fontSize = WuppTextSize.Body,
                        modifier = Modifier
                            .clip(RoundedCornerShape(WuppRadius.Small))
                            .clickable { importLauncher.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream")) }
                            .padding(6.dp)
                    )
                }
                errorText?.let { Text(it, color = colors.antiDeleteRed, fontSize = WuppTextSize.Label) }
                Text(stringResource(R.string.emoji_style_note), color = colors.textSecondary, fontSize = WuppTextSize.Label)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.accentGreen)
            }
        }
    )
}
