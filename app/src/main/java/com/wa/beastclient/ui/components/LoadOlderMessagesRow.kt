package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.service.OlderHistoryExhausted
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.core.service.shouldAutoLoadOlder
import com.wa.beastclient.core.service.WaRealtimeService.Companion.OlderMessagesResult
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OLDER_MESSAGES_WAIT_MS = 25_000L

/**
 * Shown above the oldest loaded message (#428). Asks our phone for older messages; they arrive
 * as a normal history batch and slide in above. It asks by itself once each time the row
 * scrolls into view, but only after you've scrolled the chat yourself ([userScrolled]), so just
 * opening a short chat sends nothing (Part A5). The button stays for asking again.
 */
@Composable
fun LoadOlderMessagesRow(chatJid: String, userScrolled: Boolean = false) {
    val context = LocalContext.current
    val colors = LocalWaColors.current
    val scope = rememberCoroutineScope()
    val dao = remember { WaUiDatabase.getInstance(context.applicationContext).waDao() }
    val oldestTs by remember(chatJid) { dao.observeOldestTimestamp(chatJid) }.collectAsStateWithLifecycle(initialValue = null)
    var loading by remember(chatJid) { mutableStateOf(false) }
    var oldestWhenAsked by remember(chatJid) { mutableStateOf<Long?>(null) }
    var noteRes by remember(chatJid) { mutableStateOf<Int?>(null) }

    // Older messages landed: stop waiting.
    LaunchedEffect(oldestTs, loading) {
        val asked = oldestWhenAsked
        val now = oldestTs
        if (loading && asked != null && now != null && now < asked) {
            loading = false
            noteRes = null
            OlderHistoryExhausted.clear(chatJid)
        }
    }
    // The phone can be offline or have nothing older; don't spin forever.
    LaunchedEffect(loading) {
        if (loading) {
            delay(OLDER_MESSAGES_WAIT_MS)
            if (loading) {
                loading = false
                noteRes = R.string.chat_load_older_none
                OlderHistoryExhausted.mark(chatJid)
            }
        }
    }

    fun ask(automatic: Boolean) {
        noteRes = null
        scope.launch {
            when (WaRealtimeService.requestOlderMessages(context.applicationContext, chatJid)) {
                OlderMessagesResult.REQUESTED -> {
                    oldestWhenAsked = oldestTs ?: Long.MAX_VALUE
                    loading = true
                }
                // An automatic ask that's held back or can't go out stays quiet; the button is there.
                OlderMessagesResult.COOLDOWN -> if (!automatic) noteRes = R.string.chat_load_older_wait
                OlderMessagesResult.OFFLINE -> if (!automatic) noteRes = R.string.chat_load_older_offline
                OlderMessagesResult.NOTHING_TO_ANCHOR -> if (!automatic) noteRes = R.string.chat_load_older_none
                OlderMessagesResult.FAILED -> noteRes = R.string.chat_load_older_failed
            }
        }
    }

    // Reached the top after scrolling: ask once, like WhatsApp loading more as you scroll up.
    // Runs again only when the row leaves and comes back into view.
    LaunchedEffect(chatJid, userScrolled) {
        if (shouldAutoLoadOlder(userScrolled, loading, OlderHistoryExhausted.contains(chatJid))) {
            ask(automatic = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = colors.accentGreen, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.chat_load_older_loading), color = colors.textSecondary, fontSize = WuppTextSize.Label)
            }
        } else {
            FilledTonalButton(
                onClick = {
                    OlderHistoryExhausted.clear(chatJid)
                    ask(automatic = false)
                },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.elevatedBar, contentColor = colors.textPrimary)
            ) {
                Icon(Icons.Rounded.History, null, tint = colors.accentGreen, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.chat_load_older),
                    fontSize = WuppTextSize.BodySmall,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
        noteRes?.let { res ->
            Text(
                text = stringResource(res),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp).padding(horizontal = 16.dp)
            )
        }
    }
}
