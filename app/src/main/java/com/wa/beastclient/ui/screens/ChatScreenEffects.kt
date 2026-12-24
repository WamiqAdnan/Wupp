package com.wa.beastclient.ui.screens

import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.lifecycle.LifecycleOwner
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.paging.compose.LazyPagingItems
import com.wa.beastclient.core.linkpreview.LinkPreviewData
import com.wa.beastclient.core.linkpreview.LinkPreviewFetcher
import com.wa.beastclient.core.service.CHAT_STATE_RESEND_MS
import com.wa.beastclient.core.service.CHAT_STATE_TYPING_IDLE_MS
import com.wa.beastclient.core.service.ChatStateActivity
import com.wa.beastclient.core.service.ChatStatePacer
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.MessageRow
import com.wa.beastclient.domain.stealth.EffectiveChatPrivacy
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.ui.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

/** Tells the app which chat is on screen, and clears the unread line on leaving. */
@Composable
internal fun OpenChatEffect(
    chatJid: String,
    viewModel: MainViewModel,
    isAppLocked: Boolean,
    lifecycleOwner: LifecycleOwner
) {
    DisposableEffect(chatJid, lifecycleOwner, isAppLocked) {
        fun syncActiveVisibility() {
            val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (isResumed && !isAppLocked) {
                viewModel.setActiveChat(chatJid)
            } else {
                viewModel.setActiveChat(null)
            }
        }
        syncActiveVisibility()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (!isAppLocked) viewModel.setActiveChat(chatJid)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> viewModel.setActiveChat(null)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setActiveChat(null)
        }
    }
    DisposableEffect(chatJid) {
        onDispose {
            viewModel.clearUnreadDivider(chatJid)
        }
    }
}

/** Shows the "read" pop-up when a recent message of yours gets read, and hides it again. */
@Composable
internal fun ReadPopupEffect(
    chatJid: String,
    chat: ChatEntity?,
    ui: ChatScreenState,
    isChannel: Boolean,
    stealthConfig: GlobalStealthConfig,
    loadedSnapshot: List<ChatMessage>
) {
    val prevOutgoingStatusById = remember(chatJid) { mutableStateMapOf<String, String>() }

    LaunchedEffect(chatJid, loadedSnapshot) {
        if (isChannel || loadedSnapshot.isEmpty()) return@LaunchedEffect
        val outgoing = loadedSnapshot.filter { it.isFromMe }
        if (!ui.statusTrackerSeeded) {
            outgoing.forEach { m -> prevOutgoingStatusById[m.id] = m.deliveryStatus }
            ui.statusTrackerSeeded = true
            return@LaunchedEffect
        }
        val nowMs = System.currentTimeMillis()
        var newlyReadMsg: ChatMessage? = null
        outgoing.forEach { m ->
            val prev = prevOutgoingStatusById[m.id]
            val curr = m.deliveryStatus
            if (prev != null &&
                !prev.equals("READ", ignoreCase = true) &&
                !prev.equals("PLAYED", ignoreCase = true) &&
                curr.equals("READ", ignoreCase = true) &&
                (nowMs - m.timestamp) <= 7_200_000L
            ) {
                newlyReadMsg = m
            }
            prevOutgoingStatusById[m.id] = curr
        }
        // Settings → Notifications → Read Pop-up: chats, groups, both or off.
        val popupAllowedHere = stealthConfig.readPopupScope.allows(
            isGroup = chat?.isGroup == true || chatJid.endsWith("@g.us")
        )
        if (newlyReadMsg != null && popupAllowedHere && (nowMs - ui.lastReadToastAtMs) >= 12_000L) {
            ui.lastReadToastAtMs = nowMs
            val title = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
            ui.readReceiptBannerTitle = title
        }
    }

    LaunchedEffect(ui.readReceiptBannerTitle) {
        if (ui.readReceiptBannerTitle != null) {
            delay(2600L)
            ui.readReceiptBannerTitle = null
        }
    }
}

/** Looks up the names of the people in the loaded messages, on the phone only. */
@Composable
internal fun NamesInViewEffect(
    chatJid: String,
    viewModel: MainViewModel,
    loadedMessagesById: Map<String, ChatMessage>,
    pagedItems: LazyPagingItems<MessageRow>
) {
    LaunchedEffect(chatJid, pagedItems.itemCount) {
        val snap = pagedItems.itemSnapshotList.items
        val jids = linkedSetOf<String>()
        val quotedIds = linkedSetOf<String>()
        for (m in snap) {
            if (m.senderJid.contains("@")) jids += m.senderJid
            val q = m.quotedSender?.trim().orEmpty()
            if (q.contains("@")) jids += q
            if (m.mentionsCsv.isNotBlank()) {
                m.mentionsCsv.split(',').forEach { mj ->
                    val cleanM = mj.trim()
                    if (cleanM.contains("@")) jids += cleanM
                }
            }
            val qid = m.quotedId?.trim().orEmpty()
            if (qid.isNotBlank() && !loadedMessagesById.containsKey(qid)) {
                quotedIds += qid
            }
        }
        if (jids.isNotEmpty()) viewModel.resolveParticipantsLocally(jids)
        if (quotedIds.isNotEmpty()) viewModel.resolveQuotedSendersLocally(quotedIds)
    }
}

/** Keeps the unsent text, also when the app goes to the background. */
@Composable
internal fun SaveDraftEffect(
    chatJid: String,
    viewModel: MainViewModel,
    ui: ChatScreenState,
    lifecycleOwner: LifecycleOwner
) {
    val latestDraftText by androidx.compose.runtime.rememberUpdatedState(ui.draftValue.text)
    LaunchedEffect(chatJid, ui.draftValue.text) {
        viewModel.saveChatDraft(chatJid, ui.draftValue.text)
    }
    DisposableEffect(chatJid, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.saveChatDraft(chatJid, latestDraftText)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.saveChatDraft(chatJid, latestDraftText)
        }
    }
}

/**
 * Link preview for the first link in the draft, or null. Fetched from the website itself after a
 * short pause in typing; the user can remove it before sending.
 */
@Composable
internal fun rememberDraftLinkPreview(ui: ChatScreenState): LinkPreviewData? {
    // Derived, so typing a letter that doesn't change the link doesn't run the chat again.
    val draftLinkUrl by remember(ui) { derivedStateOf { LinkPreviewFetcher.firstUrl(ui.draftValue.text) } }
    LaunchedEffect(draftLinkUrl, ui.dismissedLinkUrl) {
        val url = draftLinkUrl
        if (ui.draftLinkPreview?.url != url) ui.draftLinkPreview = null
        if (url == null || url == ui.dismissedLinkUrl) {
            ui.draftLinkPreview = null
            return@LaunchedEffect
        }
        delay(700)
        ui.draftLinkPreview = LinkPreviewFetcher.fetch(url)
    }
    return ui.draftLinkPreview?.takeIf {
        it.url == draftLinkUrl && draftLinkUrl != ui.dismissedLinkUrl
    }
}

/** Longest the emoji panel waits for the keyboard to finish opening over it. */
private const val KEYBOARD_RISE_TIMEOUT_MS = 1_000L

/** Closes the emoji and attachment panels when the keyboard comes up or you record. */
@Composable
internal fun DockEffects(
    ui: ChatScreenState,
    canSendOutbound: Boolean,
    isGroupComposerBlocked: Boolean,
    isRecordingVoice: Boolean,
    keyboardController: SoftwareKeyboardController?,
    draftInteractionSource: MutableInteractionSource,
    keyboard: KeyboardSpace
) {
    LaunchedEffect(ui.holdDockForIme) {
        if (!ui.holdDockForIme) return@LaunchedEffect
        // Wait for the keyboard to start, then keep the panel's space under it until it's all the
        // way up. Letting go on its first frame dropped the message box and lifted it again.
        val started = withTimeoutOrNull(320L) { snapshotFlow { keyboard.px > 0 }.first { it } } != null
        if (started) {
            withTimeoutOrNull(KEYBOARD_RISE_TIMEOUT_MS) { snapshotFlow { keyboard.settled }.first { it } }
        }
        ui.holdDockForIme = false
    }
    LaunchedEffect(draftInteractionSource) {
        draftInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                if (ui.showAttachTray) {
                    ui.showAttachTray = false
                }
                if (ui.showEmojiPicker) {
                    ui.holdDockForIme = true
                    ui.showEmojiPicker = false
                    keyboardController?.show()
                }
            }
        }
    }
    LaunchedEffect(isRecordingVoice, isGroupComposerBlocked, canSendOutbound) {
        if (isRecordingVoice || isGroupComposerBlocked || !canSendOutbound) {
            ui.showAttachTray = false
            ui.showEmojiPicker = false
            ui.holdDockForIme = false
        }
    }
}

/** Tells the other person you are typing or recording (Part A5). */
@Composable
internal fun TypingStateEffects(
    chatJid: String,
    viewModel: MainViewModel,
    ui: ChatScreenState,
    stealthConfig: GlobalStealthConfig,
    effectivePrivacy: EffectiveChatPrivacy?,
    isRecordingVoice: Boolean,
    isVoiceRecordingPaused: Boolean
) {
    // Typing / recording state for the other person (Part A5): "typing" on the first keystroke,
    // again every 5 s while you keep going, "paused" 2.5 s after the last key, on send and on leave.
    val chatStatePacer = remember(chatJid) { ChatStatePacer() }
    // A saved draft shown when the chat opens isn't typing; only a real change to it is.
    val draftAtOpen = remember(chatJid) { ui.draftValue.text }
    if (!ui.typedThisVisit && ui.draftValue.text != draftAtOpen) ui.typedThisVisit = true
    val canSendChatState = !stealthConfig.offlineMode &&
        !stealthConfig.ghostPresence &&
        (effectivePrivacy?.sendChatPresence ?: !stealthConfig.hideTypingRecording)
    val chatStateActivity = when {
        isRecordingVoice && !isVoiceRecordingPaused -> ChatStateActivity.RECORDING
        !isRecordingVoice && ui.typedThisVisit && ui.draftValue.text.isNotEmpty() -> ChatStateActivity.TYPING
        else -> ChatStateActivity.IDLE
    }
    val sendChatState: (ChatStateActivity?) -> Unit = { state ->
        when (state) {
            null -> Unit
            ChatStateActivity.IDLE -> viewModel.sendChatPresence(chatJid, isComposing = false, isAudio = false)
            ChatStateActivity.TYPING -> viewModel.sendChatPresence(chatJid, isComposing = true, isAudio = false)
            ChatStateActivity.RECORDING -> viewModel.sendChatPresence(chatJid, isComposing = true, isAudio = true)
        }
    }
    LaunchedEffect(chatJid, ui.draftValue.text, chatStateActivity, canSendChatState) {
        if (!canSendChatState) {
            chatStatePacer.reset()
            return@LaunchedEffect
        }
        sendChatState(chatStatePacer.onActivity(chatStateActivity, System.currentTimeMillis()))
        when (chatStateActivity) {
            // Each keystroke restarts this wait, so "paused" goes out 2.5 s after the last one.
            ChatStateActivity.TYPING -> {
                delay(CHAT_STATE_TYPING_IDLE_MS)
                sendChatState(chatStatePacer.onActivity(ChatStateActivity.IDLE, System.currentTimeMillis()))
            }
            // A long recording keeps "recording audio" showing.
            ChatStateActivity.RECORDING -> while (isActive) {
                delay(CHAT_STATE_RESEND_MS)
                sendChatState(chatStatePacer.onActivity(ChatStateActivity.RECORDING, System.currentTimeMillis()))
            }
            ChatStateActivity.IDLE -> Unit
        }
    }
    // Leaving the chat clears "typing" for the other person right away.
    DisposableEffect(chatJid) {
        onDispose {
            sendChatState(chatStatePacer.onActivity(ChatStateActivity.IDLE, System.currentTimeMillis()))
        }
    }
}

/** What the back button closes first. */
@Composable
internal fun ChatBackHandlers(ui: ChatScreenState) {
    BackHandler(enabled = ui.showAttachTray) {
        ui.showAttachTray = false
    }

    BackHandler(enabled = ui.showEmojiPicker) {
        if (ui.isDockExpanded) {
            ui.isDockExpanded = false
        } else {
            ui.showEmojiPicker = false
            ui.holdDockForIme = false
        }
    }

    BackHandler(enabled = ui.showSearchInChat) {
        ui.showSearchInChat = false
        ui.inChatQuery = ""
    }

    BackHandler(enabled = ui.selectedMessages.isNotEmpty()) {
        ui.selectedMessages = emptyMap()
    }

    BackHandler(enabled = ui.actionMenuTarget != null) {
        ui.actionMenuTarget = null
        ui.showMoreReactionEmojis = false
        ui.showSelectionOverflow = false
    }
}
