package com.wa.beastclient.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.security.AppLockConfig
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

/**
 * Lock card shown in place of private content until the user passes fingerprint, face,
 * device PIN or their Wupp PIN. Asks once on its own, then waits for the button.
 */
@Composable
fun PrivateLockGate(
    title: String,
    promptTitle: String,
    unlockLabel: String,
    appLockConfig: AppLockConfig,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalWaColors.current
    val usesWuppPin = appLockConfig.mode == AppLockMode.CUSTOM_PIN && appLockConfig.hasCustomPin
    var pinEntry by remember { mutableStateOf("") }
    var lockError by remember { mutableStateOf<String?>(null) }

    val keyguardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) onUnlocked()
    }

    fun promptDevice() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            lockError = appString(R.string.media_vault_no_biometric_device_credential_lock_available)
            return
        }
        launchDeviceAuthPrompt(
            activity = activity,
            title = promptTitle,
            subtitle = appString(R.string.private_lock_verify_identity),
            cancelText = appString(R.string.media_vault_authentication_cancelled),
            keyguardFallbackLauncher = { intent -> keyguardLauncher.launch(intent) },
            onAuthenticated = onUnlocked,
            onErrorMessage = { msg -> lockError = msg }
        )
    }

    LaunchedEffect(usesWuppPin) {
        if (!usesWuppPin) promptDevice()
    }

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
            Text(title, color = colors.textPrimary, fontSize = WuppTextSize.TitleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                text = stringResource(R.string.private_lock_verification_required),
                color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall,
                textAlign = TextAlign.Center
            )
            if (usesWuppPin) {
                OutlinedTextField(
                    value = pinEntry,
                    onValueChange = { next ->
                        val digits = next.filter { it.isDigit() }.take(8)
                        pinEntry = digits
                        if (digits.length >= 4 && AppLockManager.verifyCustomPin(digits)) {
                            lockError = null
                            onUnlocked()
                        }
                    },
                    label = { Text(stringResource(R.string.ui_media_vault_enter_wupp_pin)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(0.75f)
                )
            }
            lockError?.let { err ->
                Text(err, color = colors.antiDeleteRed, fontSize = WuppTextSize.Label, textAlign = TextAlign.Center)
            }
            Button(
                onClick = {
                    if (usesWuppPin) {
                        if (AppLockManager.verifyCustomPin(pinEntry)) {
                            lockError = null
                            onUnlocked()
                        } else {
                            lockError = appString(R.string.media_vault_incorrect_pin)
                        }
                    } else {
                        promptDevice()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Icon(Icons.Rounded.LockOpen, null, tint = colors.accentGreen.contrastingContentColor(), modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(unlockLabel, color = colors.accentGreen.contrastingContentColor())
            }
        }
    }
}

/** "Require lock" switch row, matching the one in Media Vault. */
@Composable
fun PrivateLockToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.Large))
            .background(colors.appSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.textSecondary, fontSize = WuppTextSize.Label)
        }
        WuppSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
