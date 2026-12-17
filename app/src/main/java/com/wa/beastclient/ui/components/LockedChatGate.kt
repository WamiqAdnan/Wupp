package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.security.AppLockConfig
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor

/** Whether a chat may open right now, needs unlocking first, or we can't tell yet. */
internal enum class LockedChatAccess { OPEN, LOCKED, UNKNOWN }

private fun bareUser(jid: String): String = jid.substringBefore("@").substringBefore(":")

/**
 * #649: a locked chat that is hidden from the list must not open from anywhere else either
 * (New chat, search, a link, a notification, contact info) until the user unlocks it.
 *
 * [lockedChatJids] is null while the list of locked chats is still loading. [aliasOf] gives the
 * other address of the same person (phone number vs. LID), so either form matches.
 */
internal fun lockedChatAccess(
    chatJid: String,
    lockedChatJids: Set<String>?,
    unlockedChats: Set<String>,
    cfg: AppLockConfig,
    revealed: Boolean,
    aliasOf: (String) -> String? = { null }
): LockedChatAccess {
    if (!AppLockManager.shouldHideLockedChats(cfg, revealed)) return LockedChatAccess.OPEN
    // With no App Lock and no secret code, the Home list shows locked chats with one tap, so
    // asking here would add nothing.
    if (cfg.mode == AppLockMode.OFF && !cfg.hasSecretCode) return LockedChatAccess.OPEN
    if (lockedChatJids == null) return LockedChatAccess.UNKNOWN
    val clean = chatJid.trim()
    if (clean.isEmpty() || lockedChatJids.isEmpty()) return LockedChatAccess.OPEN
    val forms = buildSet {
        add(clean)
        bareUser(clean).takeIf { it.isNotBlank() }?.let(::add)
        aliasOf(clean)?.trim()?.takeIf { it.isNotBlank() }?.let { alt ->
            add(alt)
            bareUser(alt).takeIf { it.isNotBlank() }?.let(::add)
        }
    }
    val lockedForms = buildSet {
        for (jid in lockedChatJids) {
            add(jid)
            bareUser(jid).takeIf { it.isNotBlank() }?.let(::add)
        }
    }
    if (forms.none { it in lockedForms }) return LockedChatAccess.OPEN
    val unlockedForms = unlockedChats.flatMapTo(HashSet()) { listOf(it, bareUser(it)) }
    return if (forms.any { it in unlockedForms }) LockedChatAccess.OPEN else LockedChatAccess.LOCKED
}

/**
 * Shows [content] only when the chat may open. A locked, hidden chat first asks for the same
 * unlock as the Locked chats list: fingerprint or device PIN, your Wupp PIN, or the secret code.
 */
@Composable
fun LockedChatGate(
    chatJid: String,
    lockedChatJids: Set<String>?,
    unlockedChats: Set<String>,
    appLockConfig: AppLockConfig,
    lockedChatsRevealed: Boolean,
    aliasOf: (String) -> String?,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val access = lockedChatAccess(chatJid, lockedChatJids, unlockedChats, appLockConfig, lockedChatsRevealed, aliasOf)
    // Once open, the chat stays open on this screen: picking a photo or locking the chat from inside
    // shouldn't throw you out of it. App Lock still covers Wupp when it comes back.
    val opened = remember(chatJid) { booleanArrayOf(false) }
    if (access == LockedChatAccess.OPEN) opened[0] = true
    when {
        opened[0] -> content()
        // Only for the first moment after a cold start; plain screen, nothing from the chat.
        access == LockedChatAccess.UNKNOWN -> Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface))
        else -> LockedChatScreen(
            appLockConfig = appLockConfig,
            onBack = onBack,
            onUnlocked = { AppLockManager.markChatUnlocked(chatJid) }
        )
    }
}

@Composable
private fun LockedChatScreen(
    appLockConfig: AppLockConfig,
    onBack: () -> Unit,
    onUnlocked: () -> Unit
) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.appSurface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.full_screen_status_viewer_back),
                    tint = colors.textPrimary
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (appLockConfig.mode == AppLockMode.OFF) {
                // Only a secret code hides locked chats, so that's what opens this one.
                SecretCodeCard()
            } else {
                PrivateLockGate(
                    title = stringResource(R.string.locked_chat_gate_title),
                    promptTitle = stringResource(R.string.applock_prompt_title),
                    unlockLabel = stringResource(R.string.locked_chat_gate_unlock),
                    appLockConfig = appLockConfig,
                    onUnlocked = onUnlocked
                )
            }
        }
    }
}

@Composable
private fun SecretCodeCard() {
    val colors = LocalWaColors.current
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    fun tryCode() {
        // A match shows every locked chat until Wupp goes to the background, like the search box.
        wrong = !AppLockManager.verifySecretCode(code)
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
            Text(
                text = stringResource(R.string.locked_chat_gate_title),
                color = colors.textPrimary,
                fontSize = WuppTextSize.TitleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            OutlinedTextField(
                value = code,
                onValueChange = {
                    code = it.take(32)
                    wrong = false
                },
                label = { Text(stringResource(R.string.locked_chat_gate_secret_code_label)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { tryCode() }),
                singleLine = true,
                isError = wrong,
                modifier = Modifier.fillMaxWidth()
            )
            if (wrong) {
                Text(
                    text = stringResource(R.string.locked_chat_gate_wrong_code),
                    color = colors.antiDeleteRed,
                    fontSize = WuppTextSize.Label,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = { tryCode() },
                enabled = code.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(
                    text = stringResource(R.string.locked_chat_gate_unlock),
                    color = colors.accentGreen.contrastingContentColor()
                )
            }
        }
    }
}
