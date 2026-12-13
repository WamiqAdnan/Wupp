package com.wa.beastclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.OfficialWhatsAppHelper
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.calling.OfficialWhatsAppCallCoexistenceSection
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

private data class SetupPermissionSnapshot(
    val notificationsGranted: Boolean,
    val mediaGranted: Boolean,
    val micGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val officialWhatsAppPkg: String?
) {
    val allRuntimeGranted: Boolean
        get() = notificationsGranted && mediaGranted && micGranted

    val allReady: Boolean
        get() = allRuntimeGranted && batteryUnrestricted
}

private fun readSetupSnapshot(context: Context): SetupPermissionSnapshot {
    val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

    val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryOk = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    return SetupPermissionSnapshot(
        notificationsGranted = notifGranted,
        mediaGranted = mediaGranted,
        micGranted = micGranted,
        batteryUnrestricted = batteryOk,
        officialWhatsAppPkg = OfficialWhatsAppHelper.findInstalledPackage(context)
    )
}

private fun missingRuntimePermissions(snapshot: SetupPermissionSnapshot): List<String> {
    val missing = mutableListOf<String>()
    if (!snapshot.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        missing.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (!snapshot.mediaGranted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            missing.add(Manifest.permission.READ_MEDIA_IMAGES)
            missing.add(Manifest.permission.READ_MEDIA_VIDEO)
            missing.add(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            missing.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    if (!snapshot.micGranted) {
        missing.add(Manifest.permission.RECORD_AUDIO)
    }
    return missing
}

private fun openBatteryOptimizationPrompt(context: Context) {
    WaRealtimeService.openBatteryOptimizationSettings(context)
}

private fun openAppPermissionSettings(context: Context) {
    runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    }
}

@Composable
fun FirstInstallSetupScreen(
    onCompleteSetup: () -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    remember(context) { StealthMatrixManager.init(context); true }
    val stealth by StealthMatrixManager.config.collectAsStateWithLifecycle()
    var refreshTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner == null) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snapshot = remember(refreshTick) { readSetupSnapshot(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
    }

    val mediaPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(18.dp))

                Image(
                    painter = painterResource(R.drawable.wupp_logo),
                    contentDescription = appString(R.string.first_install_setup_wupp_logo),
                    modifier = Modifier.size(88.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.setup_welcome_title),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Display,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.setup_welcome_subtitle),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Large))
                        .background(colors.brightGreen.copy(alpha = 0.12f))
                        .border(1.dp, colors.brightGreen.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.Large))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colors.brightGreen,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.ui_first_install_setup_install_alongside_whatsapp_don_t),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.ui_first_install_setup_wupp_works_as_a_linked),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            lineHeight = 17.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val setupCardBorder = if (colors.isDark) Color.White.copy(alpha = 0.07f) else colors.divider
                Surface(
                    shape = RoundedCornerShape(WuppRadius.XLarge),
                    color = colors.elevatedBar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.65.dp, setupCardBorder, RoundedCornerShape(WuppRadius.XLarge))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SetupChecklistRow(
                            icon = Icons.Rounded.Notifications,
                            title = appString(R.string.first_install_setup_notifications),
                            subtitle = appString(R.string.first_install_setup_show_new_message_alerts_you_can),
                            granted = snapshot.notificationsGranted,
                            actionLabel = appString(R.string.ui_calling_setup_allow),
                            onActionClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                } else {
                                    refreshTick++
                                }
                            }
                        )
                        HorizontalDivider(color = colors.divider)
                        SetupChecklistRow(
                            icon = Icons.Rounded.PermMedia,
                            title = appString(R.string.first_install_setup_photos_videos_amp_audio),
                            subtitle = appString(R.string.first_install_setup_view_send_and_save_media_and),
                            granted = snapshot.mediaGranted,
                            actionLabel = appString(R.string.ui_calling_setup_allow),
                            onActionClick = { permissionLauncher.launch(mediaPermissions) }
                        )
                        HorizontalDivider(color = colors.divider)
                        SetupChecklistRow(
                            icon = Icons.Rounded.Mic,
                            title = appString(R.string.first_install_setup_microphone),
                            subtitle = appString(R.string.first_install_setup_record_and_send_voice_notes_in),
                            granted = snapshot.micGranted,
                            actionLabel = appString(R.string.ui_calling_setup_allow),
                            onActionClick = {
                                permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                            }
                        )
                        HorizontalDivider(color = colors.divider)
                        SetupChecklistRow(
                            icon = Icons.Rounded.BatteryChargingFull,
                            title = appString(R.string.first_install_setup_background_running),
                            subtitle = appString(R.string.first_install_setup_disable_battery_restrictions_so_messages_sync),
                            granted = snapshot.batteryUnrestricted,
                            actionLabel = appString(R.string.first_install_setup_enable),
                            onActionClick = { openBatteryOptimizationPrompt(context) }
                        )
                    }
                }

                if (snapshot.officialWhatsAppPkg != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    OfficialWhatsAppCallCoexistenceSection(
                        officialPkg = snapshot.officialWhatsAppPkg,
                        stealth = stealth
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!snapshot.allRuntimeGranted) {
                    Text(
                        text = stringResource(R.string.ui_first_install_setup_denied_a_prompt_by_mistake),
                        color = colors.accentGreen,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(WuppRadius.Small))
                            .clickable { openAppPermissionSettings(context) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val missing = missingRuntimePermissions(snapshot)
                val primaryLabel = when {
                    missing.isNotEmpty() -> appString(R.string.first_install_setup_grant_permissions, missing.size)
                    !snapshot.batteryUnrestricted -> appString(R.string.first_install_setup_allow_background_running)
                    else -> appString(R.string.first_install_setup_continue_to_wupp)
                }

                Button(
                    onClick = {
                        when {
                            missing.isNotEmpty() -> permissionLauncher.launch(missing.toTypedArray())
                            !snapshot.batteryUnrestricted -> openBatteryOptimizationPrompt(context)
                            else -> onCompleteSetup()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brightGreen,
                        contentColor = WuppFixedColors.OnAccent
                    ),
                    shape = RoundedCornerShape(WuppRadius.XXLarge),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = primaryLabel,
                        fontSize = WuppTextSize.Title,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                TextButton(onClick = onCompleteSetup) {
                    Text(
                        text = if (snapshot.allReady) appString(R.string.first_install_setup_enter_wupp) else appString(R.string.first_install_setup_continue_anyway),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !granted, onClick = onActionClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (granted) colors.pillActiveBg else colors.quotedBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (granted) colors.brightGreen else colors.textSecondary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = WuppTextSize.BodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall,
                lineHeight = 16.sp
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = appString(R.string.first_install_setup_granted),
                tint = colors.brightGreen,
                modifier = Modifier.size(24.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(colors.brightGreen.copy(alpha = 0.16f))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = colors.brightGreen,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
