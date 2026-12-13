package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.wa.beastclient.core.logging.AppLogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.BuildConfig
import com.wa.beastclient.R
import com.wa.beastclient.core.update.AppReleaseInfo
import com.wa.beastclient.core.update.UpdateUiState
import com.wa.beastclient.core.update.WuppUpdater
import com.wa.beastclient.ui.theme.LocalWaColors
import java.io.File
import java.net.URLEncoder
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource

enum class GitHubFeedbackType(
    val label: String,
    val templateFile: String,
    val githubLabel: String,
    val defaultTitlePrefix: String,
    val placeholder: String
) {
    BUG(
        label = appString(R.string.git_hub_bug),
        templateFile = "bug_report.yml",
        githubLabel = "bug",
        defaultTitlePrefix = "[Bug] ",
        placeholder = appString(R.string.git_hub_what_broke_and_what_did_you)
    ),
    FEATURE(
        label = appString(R.string.git_hub_feature),
        templateFile = "feature_request.yml",
        githubLabel = "enhancement",
        defaultTitlePrefix = "[Feature] ",
        placeholder = appString(R.string.git_hub_describe_the_feature_how_it_should)
    ),
    FEEDBACK(
        label = appString(R.string.git_hub_feedback),
        templateFile = "feedback.yml",
        githubLabel = "feedback",
        defaultTitlePrefix = "[Feedback] ",
        placeholder = appString(R.string.git_hub_share_ui_ux_thoughts_performance_feedback)
    )
}

@Composable
fun GitHubFeedbackDialog(
    initialType: GitHubFeedbackType,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var selectedType by remember(initialType) { mutableStateOf(initialType) }
    var titleText by remember { mutableStateOf("") }
    var detailsText by remember { mutableStateOf("") }
    var includeDiagnostics by remember { mutableStateOf(true) }

    val diagnosticsBlock = remember {
        buildString {
            appendLine("---")
            appendLine("**Environment**")
            appendLine("- App: Wupp v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("- Repo: `${BuildConfig.GITHUB_REPO}`")
            appendLine("- Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            append("- Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        }
    }

    fun buildFullBody(): String {
        val core = detailsText.trim().ifBlank { "_Describe details here..._" }
        return if (includeDiagnostics) "$core\n\n$diagnosticsBlock" else core
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when (selectedType) {
                        GitHubFeedbackType.BUG -> Icons.Rounded.BugReport
                        GitHubFeedbackType.FEATURE -> Icons.Rounded.Lightbulb
                        GitHubFeedbackType.FEEDBACK -> Icons.Rounded.ChatBubbleOutline
                    },
                    contentDescription = null,
                    tint = colors.accentGreen,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ui_git_hub_send_to_github),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.TitleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GitHubFeedbackType.entries.forEach { type ->
                        val selected = selectedType == type
                        FilterChip(
                            selected = selected,
                            onClick = { selectedType = type },
                            label = { Text(type.label, fontSize = WuppTextSize.Label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentGreen.copy(alpha = 0.22f),
                                selectedLabelColor = colors.accentGreen
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text(stringResource(R.string.ui_git_hub_summary)) },
                    placeholder = { Text(appString(R.string.git_hub_short_title_for, selectedType.label.lowercase())) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = detailsText,
                    onValueChange = { detailsText = it },
                    label = { Text(stringResource(R.string.ui_git_hub_details)) },
                    placeholder = { Text(selectedType.placeholder, fontSize = WuppTextSize.Label) },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .clickable { includeDiagnostics = !includeDiagnostics }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeDiagnostics,
                        onCheckedChange = { includeDiagnostics = it },
                        colors = CheckboxDefaults.colors(checkedColor = colors.accentGreen)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.ui_git_hub_attach_wupp_device_info),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}",
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Caption
                        )
                    }
                }

                // A GitHub link can't carry files, so offer the log file separately (#98).
                if (selectedType == GitHubFeedbackType.BUG) {
                    val scope = rememberCoroutineScope()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.appSurface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.git_hub_logs_title),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.git_hub_logs_desc),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Caption
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val shareIntent = withContext(Dispatchers.IO) {
                                        AppLogManager.buildShareLogsIntent(context)
                                    }
                                    if (shareIntent == null) {
                                        Toast.makeText(context, appString(R.string.diagnostics_logs_unable_to_create_shareable_log_file), Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, appString(R.string.diagnostics_logs_share_wupp_logs)))
                                    }.onFailure {
                                        Toast.makeText(context, appString(R.string.diagnostics_logs_no_app_available_to_share_file), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = colors.accentGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.ui_diagnostics_logs_share_log_file), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = if (titleText.isBlank()) {
                        selectedType.defaultTitlePrefix.trim()
                    } else if (titleText.trim().startsWith("[")) {
                        titleText.trim()
                    } else {
                        "${selectedType.defaultTitlePrefix}${titleText.trim()}"
                    }
                    val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8")
                    val encodedBody = URLEncoder.encode(buildFullBody(), "UTF-8")
                    val repo = BuildConfig.GITHUB_REPO.trim().trim('/')
                    val issueUrl = "https://github.com/$repo/issues/new" +
                        "?template=${selectedType.templateFile}" +
                        "&labels=${selectedType.githubLabel}" +
                        "&title=$encodedTitle" +
                        "&body=$encodedBody"

                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(issueUrl)))
                        onDismiss()
                    }.onFailure {
                        Toast.makeText(context, appString(R.string.git_hub_could_not_open_browser), Toast.LENGTH_SHORT).show()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGreen,
                    contentColor = WuppFixedColors.OnAccent
                )
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.ui_git_hub_open_github), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        val markdown = buildString {
                            appendLine("## ${selectedType.defaultTitlePrefix}${titleText.trim()}")
                            appendLine()
                            appendLine(buildFullBody())
                        }
                        clipboard.setText(AnnotatedString(markdown))
                        Toast.makeText(context, appString(R.string.git_hub_copied_report_to_clipboard), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.ui_git_hub_copy))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateDialog(
    state: UpdateUiState,
    onDownload: (AppReleaseInfo) -> Unit,
    onDownloadToDevice: ((AppReleaseInfo, String?) -> Unit)? = null,
    onInstall: (File) -> Unit,
    onInstallExternal: (File) -> Unit = {},
    onSkipVersion: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current

    val release: AppReleaseInfo = when (state) {
        is UpdateUiState.UpdateAvailable -> state.release
        is UpdateUiState.Downloading -> state.release
        is UpdateUiState.ReadyToInstall -> state.release
        is UpdateUiState.Error -> state.release ?: return
        else -> return
    }

    val isDownloading = state is UpdateUiState.Downloading
    val isReady = state is UpdateUiState.ReadyToInstall || (state is UpdateUiState.Error && !state.apkPath.isNullOrBlank())
    val apkSizeLabel = remember(release.apkSizeBytes) {
        WuppUpdater.formatByteSize(release.apkSizeBytes)
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val parsedChangelog = remember(release.changelog) { parseReleaseNotesLines(release.changelog) }
    val showReleaseTitle = remember(release.title, release.tagName, release.versionName) {
        val t = release.title.trim()
        t.isNotBlank() &&
            !t.equals(release.tagName, ignoreCase = true) &&
            !t.equals(release.versionName, ignoreCase = true) &&
            !t.equals("v${release.versionName}", ignoreCase = true)
    }
    val apkDisplayName = release.apkFileName?.takeIf { it.isNotBlank() } ?: "Wupp-${release.versionName}.apk"
    val apkMetaSubtitle = buildString {
        append(context.packageName)
        if (apkSizeLabel.isNotBlank()) {
            append(" · ")
            append(apkSizeLabel)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.appSurface,
        contentColor = colors.textPrimary,
        shape = RoundedCornerShape(topStart = WuppRadius.Sheet, topEnd = WuppRadius.Sheet),
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = colors.textSecondary.copy(alpha = 0.45f))
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            // Circular Wupp app badge matching reference sheet
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.elevatedBar)
                    .border(0.75.dp, colors.textSecondary.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.wupp_logo),
                    contentDescription = "Wupp",
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (isReady) appString(R.string.git_hub_update_ready_to_install) else appString(R.string.git_hub_update_available),
                color = colors.textPrimary,
                fontSize = WuppTextSize.Headline,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Rounded changelog card: "What changed on X.Y.Z"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WuppRadius.XLarge))
                    .background(colors.elevatedBar)
                    .border(0.6.dp, colors.textSecondary.copy(alpha = 0.14f), RoundedCornerShape(WuppRadius.XLarge))
                    .padding(18.dp)
            ) {
                Text(
                    text = appString(R.string.git_hub_what_changed_on, release.versionName),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Headline,
                    fontWeight = FontWeight.Bold
                )
                if (showReleaseTitle) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = release.title,
                        color = colors.textPrimary.copy(alpha = 0.9f),
                        fontSize = WuppTextSize.BodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = colors.textSecondary.copy(alpha = 0.22f))
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.ui_git_hub_what_s_new),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Title,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 210.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    parsedChangelog.forEach { line ->
                        when (line.kind) {
                            ChangelogLineKind.HEADING -> {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = line.text,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            ChangelogLineKind.BULLET -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "•",
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Body,
                                        modifier = Modifier.padding(start = 4.dp, end = 8.dp)
                                    )
                                    Text(
                                        text = line.text,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Body,
                                        lineHeight = 19.sp
                                    )
                                }
                            }
                            ChangelogLineKind.TEXT -> {
                                Text(
                                    text = line.text,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Body,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.ui_git_hub_to_be_installed),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
            )

            // Package asset preview card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WuppRadius.XLarge))
                    .background(colors.elevatedBar)
                    .border(0.6.dp, colors.textSecondary.copy(alpha = 0.14f), RoundedCornerShape(WuppRadius.XLarge))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(colors.chatCanvas),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.wupp_logo),
                        contentDescription = null,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(WuppRadius.Small))
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = apkDisplayName,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.BodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = apkMetaSubtitle,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (state is UpdateUiState.Downloading) {
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.progressPercent >= 0) {
                        LinearProgressIndicator(
                            progress = { state.progressPercent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(WuppRadius.XSmall)),
                            color = colors.accentGreen,
                            trackColor = colors.elevatedBar
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(WuppRadius.XSmall)),
                            color = colors.accentGreen,
                            trackColor = colors.elevatedBar
                        )
                    }
                    val dlText = buildString {
                        append(appString(R.string.git_hub_downloading_update))
                        if (state.progressPercent >= 0) append(" ${state.progressPercent}%")
                        val done = WuppUpdater.formatByteSize(state.downloadedBytes)
                        val tot = WuppUpdater.formatByteSize(state.totalBytes)
                        if (done.isNotBlank() && tot.isNotBlank()) append(" · $done / $tot")
                    }
                    Text(
                        text = dlText,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Primary CTA pill ("Install here" / "Install now" / "Retry download" / "Download in background")
            when (state) {
                is UpdateUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.antiDeleteRed.copy(alpha = 0.14f))
                            .border(0.8.dp, colors.antiDeleteRed.copy(alpha = 0.38f), RoundedCornerShape(WuppRadius.Large))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = state.message,
                            color = colors.antiDeleteRed,
                            fontSize = WuppTextSize.BodySmall,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    val readyFile = state.apkPath?.let { File(it) }?.takeIf { it.exists() }
                    if (readyFile != null) {
                        Button(
                            onClick = { onInstall(readyFile) },
                            shape = RoundedCornerShape(WuppRadius.Sheet),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentGreen,
                                contentColor = WuppFixedColors.OnAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_git_hub_try_system_installer),
                                fontSize = WuppTextSize.BodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onInstallExternal(readyFile) },
                            shape = RoundedCornerShape(WuppRadius.Sheet),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.elevatedBar,
                                contentColor = colors.textPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_git_hub_open_with_external_installer),
                                fontSize = WuppTextSize.BodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else if (!release.apkDownloadUrl.isNullOrBlank()) {
                        Button(
                            onClick = { onDownload(release) },
                            shape = RoundedCornerShape(WuppRadius.Sheet),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentGreen,
                                contentColor = WuppFixedColors.OnAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_git_hub_retry_download),
                                fontSize = WuppTextSize.BodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                is UpdateUiState.ReadyToInstall -> {
                    Button(
                        onClick = { onInstall(File(state.apkPath)) },
                        shape = RoundedCornerShape(WuppRadius.Sheet),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = WuppFixedColors.OnAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_git_hub_install_now),
                            fontSize = WuppTextSize.BodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                is UpdateUiState.Downloading -> {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(WuppRadius.Sheet),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.elevatedBar,
                            contentColor = colors.textPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_git_hub_download_in_background),
                            fontSize = WuppTextSize.BodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                else -> {
                    Button(
                        onClick = {
                            if (!release.apkDownloadUrl.isNullOrBlank()) {
                                onDownload(release)
                            } else if (release.htmlUrl.isNotBlank()) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                                }
                                onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(WuppRadius.Sheet),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentGreen,
                            contentColor = WuppFixedColors.OnAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(
                            text = if (!release.apkDownloadUrl.isNullOrBlank()) appString(R.string.git_hub_install_here) else appString(R.string.git_hub_view_release),
                            fontSize = WuppTextSize.BodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (!isDownloading && (isReady || !release.apkDownloadUrl.isNullOrBlank())) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.ui_git_hub_if_google_play_protect_shows),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    lineHeight = 16.sp
                )
            }

            if (onDownloadToDevice != null && !isDownloading && !release.apkDownloadUrl.isNullOrBlank()) {
                val cachedPath = when (state) {
                    is UpdateUiState.ReadyToInstall -> state.apkPath
                    is UpdateUiState.Error -> state.apkPath
                    else -> null
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onDownloadToDevice(release, cachedPath) },
                    shape = RoundedCornerShape(WuppRadius.Sheet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ui_git_hub_download_to_device),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.BodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (release.htmlUrl.isNotBlank() && !isDownloading) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(WuppRadius.Sheet),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.elevatedBar,
                        contentColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ui_git_hub_open_the_web),
                        fontSize = WuppTextSize.BodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private enum class ChangelogLineKind { HEADING, BULLET, TEXT }

private data class ChangelogLine(val kind: ChangelogLineKind, val text: String)

private fun parseReleaseNotesLines(raw: String): List<ChangelogLine> {
    val lines = raw.lines()
    val out = ArrayList<ChangelogLine>(lines.size)
    for (original in lines) {
        val trimmed = original.trim()
        if (trimmed.isBlank() || trimmed == "---" || trimmed == "***") continue
        val cleanMarkdown = trimmed
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .trim()
        when {
            trimmed.startsWith("#") -> {
                val headingText = cleanMarkdown.trimStart('#').trim()
                if (headingText.isNotBlank() && !headingText.equals("What's new", ignoreCase = true)) {
                    out += ChangelogLine(ChangelogLineKind.HEADING, headingText)
                }
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                val itemText = cleanMarkdown.drop(1).trim()
                if (itemText.isNotBlank()) {
                    out += ChangelogLine(ChangelogLineKind.BULLET, itemText)
                }
            }
            else -> {
                out += ChangelogLine(ChangelogLineKind.TEXT, cleanMarkdown)
            }
        }
    }
    return if (out.isEmpty()) listOf(ChangelogLine(ChangelogLineKind.TEXT, raw.trim())) else out
}
