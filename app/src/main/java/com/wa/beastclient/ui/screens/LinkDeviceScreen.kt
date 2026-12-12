package com.wa.beastclient.ui.screens

import com.wa.beastclient.core.i18n.appString

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.wa.beastclient.R
import com.wa.beastclient.core.service.BridgeStatus
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.WuppAccount
import com.wa.beastclient.ui.components.AccountSwitcherSheet
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinkDeviceScreen(
    bridgeStatus: BridgeStatus,
    onPairPhone: (String, (String) -> Unit) -> Unit,
    onRefreshConnection: () -> Unit,
    onSelectAndroidCompanion: (Boolean) -> Unit = {},
    accounts: List<WuppAccount> = emptyList(),
    activeAccountId: String = AccountManager.DEFAULT_ACCOUNT_ID,
    isSwitchingAccount: Boolean = false,
    onSwitchAccount: (String) -> Unit = {},
    onAddAccount: (String) -> Unit = {},
    onRenameAccount: (String, String) -> Unit = { _, _ -> },
    onRemoveAccount: (String) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showAccountSwitcherSheet by remember { mutableStateOf(false) }

    // 0 = QR code, 1 = Phone number (Web mode only)
    var selectedMode by rememberSaveable { mutableIntStateOf(0) }
    var phoneInput by rememberSaveable { mutableStateOf("") }
    var requestedCode by rememberSaveable { mutableStateOf<String?>(null) }
    var awaitingCode by remember { mutableStateOf(false) }

    val isAndroidMode = bridgeStatus.isAndroidCompanion
    LaunchedEffect(isAndroidMode) {
        if (isAndroidMode) {
            selectedMode = 0
            requestedCode = null
            awaitingCode = false
        }
    }

    val activePairCode = requestedCode?.takeIf { it.isNotBlank() }
        ?: bridgeStatus.latestPairCode?.takeIf { it.isNotBlank() }

    val qrBitmap = remember(bridgeStatus.latestQrCode) {
        bridgeStatus.latestQrCode?.takeIf { it.isNotBlank() }?.let { generateQrImage(it, 520) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.appSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (accounts.size > 1) {
                val activeAcc = accounts.firstOrNull { it.id == activeAccountId }
                Row(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(100))
                        .background(colors.elevatedBar)
                        .border(1.dp, colors.divider, RoundedCornerShape(100))
                        .clickable(enabled = !isSwitchingAccount) { showAccountSwitcherSheet = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ManageAccounts,
                        contentDescription = null,
                        tint = colors.brightGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = appString(R.string.link_device_account_switch, activeAcc?.displayTitle ?: appString(R.string.settings_category_account_label), accounts.size),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))

            Image(
                painter = painterResource(R.drawable.wupp_logo),
                contentDescription = "Wupp",
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(WuppRadius.Large))
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.link_title),
                color = colors.textPrimary,
                fontSize = WuppTextSize.HeadlineLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.link_subtitle),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WuppRadius.Medium))
                    .background(colors.brightGreen.copy(alpha = 0.12f))
                    .border(1.dp, colors.brightGreen.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.Medium))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = colors.brightGreen,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.link_companion_notice),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Clean segmented pill control (QR code vs Phone number — standard linking by default)
            val segBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else colors.divider
            if (!isAndroidMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Large))
                        .background(colors.elevatedBar)
                        .border(0.65.dp, segBorder, RoundedCornerShape(WuppRadius.Large))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val modes = listOf(
                        Triple(0, Icons.Rounded.QrCode2, stringResource(R.string.link_mode_qr)),
                        Triple(1, Icons.Rounded.PhoneAndroid, stringResource(R.string.link_mode_phone))
                    )
                    modes.forEach { (idx, icon, label) ->
                        val active = selectedMode == idx
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(
                                    if (active) colors.accentGreen.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
                                    else Color.Transparent
                                )
                                .clickable { selectedMode = idx }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (active) colors.accentGreen else colors.textSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                color = if (active) colors.accentGreen else colors.textSecondary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (bridgeStatus.hasPendingModeMigration) {
                    TextButton(
                        enabled = !isSwitchingAccount,
                        onClick = { onSelectAndroidCompanion(true) }
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.elevatedBar)
                            .border(0.65.dp, segBorder, RoundedCornerShape(WuppRadius.Large))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = appString(R.string.link_device_view_once_mode_scan_qr_to),
                            color = colors.accentGreen,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    TextButton(
                        enabled = !isSwitchingAccount,
                        onClick = { onSelectAndroidCompanion(false) }
                    ) {
                        Text(
                            text = appString(R.string.link_device_cancel_and_use_standard_linking),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            val effectiveMode = if (isAndroidMode) 0 else selectedMode
            AnimatedContent(
                targetState = effectiveMode,
                label = "link_mode"
            ) { mode ->
                if (mode == 0) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(246.dp)
                                .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                .background(Color.White)
                                .border(1.dp, colors.divider, RoundedCornerShape(WuppRadius.XXLarge))
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = appString(R.string.link_device_whatsapp_link_qr_code),
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (bridgeStatus.connectionState == "QR_EXPIRED") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = Color(0xFF0FA58A),
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = appString(R.string.link_device_qr_code_expired),
                                        color = Color(0xFF111B21),
                                        fontSize = WuppTextSize.Body,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = appString(R.string.link_device_tap_reload_qr_below_to_generate),
                                        color = Color(0xFF54656F),
                                        fontSize = WuppTextSize.Label,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 16.sp
                                    )
                                }
                            } else if (!bridgeStatus.lastError.isNullOrBlank()) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = Color(0xFFD93025),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = if (bridgeStatus.connectionState == "LOGGED_OUT") {
                                            appString(R.string.link_device_couldn_t_finish_linking)
                                        } else {
                                            appString(R.string.link_device_couldn_t_load_qr_code)
                                        },
                                        color = Color(0xFF111B21),
                                        fontSize = WuppTextSize.Body,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = bridgeStatus.lastError,
                                        color = Color(0xFF54656F),
                                        fontSize = WuppTextSize.Label,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 16.sp
                                    )
                                }
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ContainedLoadingIndicator(
                                        containerColor = Color(0xFFE7F8F2),
                                        indicatorColor = Color(0xFF0FA58A),
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = if (bridgeStatus.connectionState == "CONNECTED" || bridgeStatus.connectionState == "PAIRED") {
                                            appString(R.string.link_device_finishing_link)
                                        } else {
                                            appString(R.string.link_device_generating_qr_code)
                                        },
                                        color = Color(0xFF3D4A52),
                                        fontSize = WuppTextSize.BodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        TextButton(onClick = onRefreshConnection) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.accentGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.ui_link_device_reload_qr),
                                color = colors.accentGreen,
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        StepInstructionsCard(
                            steps = listOf(
                                appString(R.string.link_device_1_open_whatsapp_on_your_primary),
                                appString(R.string.link_device_2_tap_menu_or_settings_gt),
                                appString(R.string.link_device_3_point_your_phone_camera_at)
                            )
                        )

                        if (!isAndroidMode) {
                            Spacer(modifier = Modifier.height(10.dp))

                            TextButton(onClick = { selectedMode = 1 }) {
                                Text(
                                    text = stringResource(R.string.ui_link_device_on_this_same_phone_link),
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.XLarge))
                                .background(colors.elevatedBar)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_link_device_enter_your_phone_number),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Title,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.ui_link_device_include_your_full_country_code),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                                lineHeight = 18.sp
                            )

                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                label = { Text(stringResource(R.string.link_mode_phone)) },
                                placeholder = { Text("+92 300 1234567") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accentGreen,
                                    unfocusedBorderColor = colors.divider,
                                    focusedLabelColor = colors.accentGreen,
                                    cursorColor = colors.accentGreen,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    awaitingCode = true
                                    onPairPhone(phoneInput) { code ->
                                        awaitingCode = false
                                        if (code.isNotBlank()) {
                                            requestedCode = code
                                        }
                                    }
                                },
                                enabled = phoneInput.count { it.isDigit() } >= 7 && !awaitingCode,
                                shape = RoundedCornerShape(WuppRadius.XXLarge),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentGreen,
                                    contentColor = colors.accentGreen.contrastingContentColor()
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                if (awaitingCode) {
                                    LoadingIndicator(
                                        color = colors.accentGreen.contrastingContentColor(),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = stringResource(R.string.ui_link_device_get_linking_code),
                                    fontSize = WuppTextSize.BodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (!activePairCode.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            val formattedCode = activePairCode.trim().replace("-", "")
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WuppRadius.XLarge))
                                    .background(colors.pillActiveBg)
                                    .border(1.dp, colors.accentGreen.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.XLarge))
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.ui_link_device_enter_code_on_whatsapp),
                                    color = colors.pillActiveText,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (formattedCode.length == 8) {
                                        "${formattedCode.substring(0, 4)} - ${formattedCode.substring(4)}"
                                    } else {
                                        activePairCode
                                    },
                                    color = colors.textPrimary,
                                    fontFamily = mono,
                                    fontSize = WuppTextSize.Display,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(WuppRadius.Large))
                                        .background(colors.appSurface.copy(alpha = 0.6f))
                                        .clickable {
                                            clipboard.setText(AnnotatedString(activePairCode))
                                            Toast.makeText(context, appString(R.string.link_device_linking_code_copied), Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = appString(R.string.link_device_copy_linking_code),
                                            tint = colors.accentGreen,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.ui_link_device_copy_code),
                                            color = colors.accentGreen,
                                            fontSize = WuppTextSize.BodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        StepInstructionsCard(
                            steps = listOf(
                                appString(R.string.link_device_1_tap_the_enter_code_to),
                                appString(R.string.link_device_2_or_open_whatsapp_gt_linked),
                                appString(R.string.link_device_3_enter_the_8_character_code)
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(14.dp))

            var showLinkDiagnostics by remember { mutableStateOf(false) }
            var showDebugDeveloper by remember { mutableStateOf(false) }
            if (isAndroidMode || !bridgeStatus.lastError.isNullOrBlank() || bridgeStatus.connectionState == "QR_EXPIRED") {
                TextButton(onClick = { showLinkDiagnostics = true }) {
                    Text(
                        text = appString(R.string.link_device_view_diagnostics),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
            if (com.wa.beastclient.core.perf.DebugDeveloperTools.isAvailable) {
                TextButton(onClick = { showDebugDeveloper = true }) {
                    Text(
                        text = "Developer: Seed test DB",
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
            if (showLinkDiagnostics) {
                com.wa.beastclient.ui.components.DiagnosticsLogsDialog(
                    onDismiss = { showLinkDiagnostics = false }
                )
            }
            if (showDebugDeveloper) {
                com.wa.beastclient.core.perf.DebugDeveloperDialog(
                    isLinked = false,
                    onDismiss = { showDebugDeveloper = false }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(R.string.ui_link_device_end_to_end_encrypted_stored),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label
                )
            }
        }
    }

    if (showAccountSwitcherSheet) {
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            isSwitching = isSwitchingAccount,
            onSelectAccount = onSwitchAccount,
            onAddAccount = onAddAccount,
            onRenameAccount = onRenameAccount,
            onRemoveAccount = onRemoveAccount,
            onDismiss = { showAccountSwitcherSheet = false }
        )
    }
}

@Composable
private fun StepInstructionsCard(steps: List<String>) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.Large))
            .background(colors.elevatedBar.copy(alpha = 0.7f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEach { line ->
            Text(
                text = line,
                color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall,
                lineHeight = 18.sp
            )
        }
    }
}

private fun generateQrImage(content: String, sizePx: Int): ImageBitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(matrix.width * matrix.height)
        val fg = AndroidColor.rgb(17, 27, 33)
        val bg = AndroidColor.WHITE
        for (y in 0 until matrix.height) {
            val offset = y * matrix.width
            for (x in 0 until matrix.width) {
                pixels[offset + x] = if (matrix.get(x, y)) fg else bg
            }
        }
        Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
        }.asImageBitmap()
    }.getOrNull()
}
