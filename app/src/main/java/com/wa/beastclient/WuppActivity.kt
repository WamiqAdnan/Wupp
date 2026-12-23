package com.wa.beastclient

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.ui.motion.LocalScreenSettled
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.motion.isSettledOnScreen
import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wa.beastclient.core.calling.CallPhase
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.OfficialWhatsAppHelper
import com.wa.beastclient.core.calling.shouldPromptOfficialCallCoexistence
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.core.update.WuppUpdater
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.calling.OfficialWhatsAppCoexistenceDialog
import com.wa.beastclient.ui.components.AppLockOverlay
import com.wa.beastclient.ui.components.AppUpdateDialog
import com.wa.beastclient.ui.components.PREF_TELEGRAM_COMMUNITY_PROMPTED
import com.wa.beastclient.ui.components.PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE
import com.wa.beastclient.ui.components.TelegramCommunityDialog
import com.wa.beastclient.ui.components.openTelegramCommunity
import com.wa.beastclient.ui.components.shouldHighlightTelegramInSettings
import com.wa.beastclient.ui.components.shouldPromptTelegramCommunity
import com.wa.beastclient.ui.screens.ChatScreen
import com.wa.beastclient.ui.screens.ContactInfoScreen
import com.wa.beastclient.ui.screens.FirstInstallSetupScreen
import com.wa.beastclient.ui.screens.HomeScreen
import com.wa.beastclient.ui.screens.LinkDeviceScreen
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.components.ForwardMessageDialog
import com.wa.bridge.whatsbridge.Whatsbridge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.wa.beastclient.core.shortcuts.AppShortcutManager
import com.wa.beastclient.ui.navigation.WuppBackStackOps
import com.wa.beastclient.ui.navigation.WuppRoute
import com.wa.beastclient.ui.navigation.navPushedScreenChrome
import com.wa.beastclient.ui.navigation.navUnderneathDim
import com.wa.beastclient.ui.theme.WuppRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Set on links Wupp opens from its own screens, so the chat opens on top and Back returns. */
const val EXTRA_FROM_INSIDE_WUPP = "wupp_from_inside_app"

data class IncomingShareData(
    val text: String? = null,
    val uris: List<android.net.Uri> = emptyList(),
    val mimeType: String? = null
)

open class WuppActivity : FragmentActivity() {
    private val pendingOpenChatJid = MutableStateFlow<String?>(null)
    private val pendingOpenChatAccountId = MutableStateFlow<String?>(null)
    /** True when the pending chat was asked for from inside Wupp, so it opens on top (Back returns). */
    private val pendingOpenChatOnTop = MutableStateFlow(false)
    private val pendingShortcutAction = MutableStateFlow<AppShortcutManager.StaticShortcutAction?>(null)
    private val pendingShareData = MutableStateFlow<IncomingShareData?>(null)
    private val pendingInviteLink = MutableStateFlow<com.wa.beastclient.core.links.WhatsAppLink?>(null)

    /**
     * Opens WhatsApp web links in Wupp (#138): chat links open the chat with the text as a draft,
     * text-only links go to the share picker, and links Wupp can't handle yet are passed on.
     */
    private fun handleWhatsAppLinkIntent(targetIntent: Intent?): Boolean {
        if (targetIntent?.action != Intent.ACTION_VIEW) return false
        val url = targetIntent.dataString ?: return false
        val link = com.wa.beastclient.core.links.WhatsAppLinks.parse(url) ?: return false
        val fromInsideWupp = targetIntent.getBooleanExtra(EXTRA_FROM_INSIDE_WUPP, false)
        targetIntent.removeExtra(EXTRA_FROM_INSIDE_WUPP)
        targetIntent.action = Intent.ACTION_MAIN
        targetIntent.data = null
        when (link) {
            is com.wa.beastclient.core.links.WhatsAppLink.OpenChat -> {
                if (link.text.isNotBlank() &&
                    com.wa.beastclient.domain.drafts.ChatDraftManager.getDraft(link.jid).isBlank()
                ) {
                    com.wa.beastclient.domain.drafts.ChatDraftManager.saveDraft(link.jid, link.text)
                }
                pendingOpenChatOnTop.value = fromInsideWupp
                pendingOpenChatJid.value = link.jid
                pendingOpenChatAccountId.value = null
            }
            is com.wa.beastclient.core.links.WhatsAppLink.ShareText ->
                pendingShareData.value = IncomingShareData(text = link.text, mimeType = "text/plain")
            // Channel and group links open in Wupp: a dialog shows what it is, then Follow / Join.
            is com.wa.beastclient.core.links.WhatsAppLink.Channel,
            is com.wa.beastclient.core.links.WhatsAppLink.GroupInvite -> {
                pendingOpenChatOnTop.value = fromInsideWupp
                pendingInviteLink.value = link
            }
            is com.wa.beastclient.core.links.WhatsAppLink.HandOff -> handOffLink(url)
        }
        return true
    }

    /** Passes a link Wupp can't open to official WhatsApp, or a browser, never back to Wupp. */
    private fun handOffLink(url: String) {
        val uri = android.net.Uri.parse(url)
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val opened = runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
            }.isSuccess
            if (opened) {
                android.widget.Toast.makeText(this, appString(R.string.links_opened_in_whatsapp), android.widget.Toast.LENGTH_SHORT).show()
                return
            }
        }
        runCatching {
            val chooser = Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), null).apply {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(this@WuppActivity, WuppActivity::class.java)))
            }
            startActivity(chooser)
        }.onFailure {
            android.widget.Toast.makeText(this, appString(R.string.links_cannot_open), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleShortcutAndChatIntent(targetIntent: Intent?) {
        if (targetIntent == null) return
        if (handleWhatsAppLinkIntent(targetIntent)) return
        val openJid = targetIntent.getStringExtra("open_chat_jid")?.takeIf { it.isNotBlank() }
        if (openJid != null) {
            pendingOpenChatOnTop.value = false
            pendingOpenChatJid.value = openJid
            pendingOpenChatAccountId.value = targetIntent
                .getStringExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID)
                ?.takeIf { it.isNotBlank() }
            targetIntent.removeExtra("open_chat_jid")
            targetIntent.removeExtra(AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID)
            return
        }
        AppShortcutManager.parseStaticShortcutAction(targetIntent)?.let { action ->
            pendingShortcutAction.value = action
            targetIntent.action = Intent.ACTION_MAIN
        }
    }

    private fun handleIncomingShareIntent(targetIntent: Intent?) {
        val share = com.wa.beastclient.core.links.readIncomingShare(targetIntent, ownPackage = packageName) ?: return
        if (share.isEmpty) {
            // Say so instead of opening Wupp as if nothing was shared.
            android.widget.Toast.makeText(this, appString(R.string.share_nothing_readable), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        pendingShareData.value = IncomingShareData(text = share.text, uris = share.uris, mimeType = share.mimeType)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onResume() {
        super.onResume()
        com.wa.beastclient.ui.theme.applyHighRefreshRate(
            this,
            StealthMatrixManager.config.value.highRefreshRate
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.wa.beastclient.core.perf.FrameJankMonitor.attach(this)
        val perfContext = applicationContext
        // Smooth mode on "auto" turns itself on when scrolling stays slow with the glass blur (#571).
        com.wa.beastclient.core.perf.FrameJankMonitor.onSlowScrolling = {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (com.wa.beastclient.core.perf.DevicePerformance.rememberSlowPhone(perfContext)) {
                    com.wa.beastclient.core.logging.AppLogManager.log(
                        "INFO",
                        "FrameJank",
                        "Scrolling stayed slow with the glass blur on, so Smooth mode is now on"
                    )
                    android.widget.Toast.makeText(
                        perfContext,
                        perfContext.getString(R.string.smooth_mode_auto_enabled),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        enableEdgeToEdge()
        handleShortcutAndChatIntent(intent)
        handleIncomingShareIntent(intent)

        val setupPrefs = getSharedPreferences("wupp_setup_prefs", Context.MODE_PRIVATE)
        val initialSetupDone = setupPrefs.getBoolean("setup_completed_v1", false)
        CallStateManager.init(applicationContext)
        if (initialSetupDone) {
            // Stored chats show at once for an account that was linked last time; the engine
            // starts alongside and confirms it (A9.4).
            WaRealtimeService.seedStatusFromCache(this)
        }
        if (initialSetupDone && Whatsbridge.isNativeLoaded) {
            WaRealtimeService.ensureStarted(this)
        }
        if (initialSetupDone) {
            com.wa.beastclient.domain.stealth.HistorySessionCleaner.onUiCreated(
                this,
                freshStart = savedInstanceState == null,
                scope = lifecycleScope
            )
        }

        setContent {
            val isNativeLoaded = remember { Whatsbridge.isNativeLoaded }
            if (!isNativeLoaded) {
                WuppTheme(
                    themeMode = com.wa.beastclient.ui.theme.WuppThemeMode.AMOLED,
                    assetManager = assets
                ) {
                    val colors = LocalWaColors.current
                    Box(modifier = Modifier.fillMaxSize().background(colors.appSurface), contentAlignment = Alignment.Center) {
                        AlertDialog(
                            onDismissRequest = { finish() },
                            containerColor = colors.elevatedBar,
                            title = { Text(appString(R.string.main_unsupported_architecture), color = colors.textPrimary) },
                            text = {
                                Text(
                                    appString(R.string.main_this_device_runs_a_32_bit),
                                    color = colors.textSecondary
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { finish() }) {
                                    Text(appString(R.string.main_exit), color = colors.accentGreen)
                                }
                            }
                        )
                    }
                }
                return@setContent
            }
            val vm: MainViewModel = viewModel()
            val stealth by vm.stealthConfig.collectAsStateWithLifecycle()
            val emojiFontNonce by com.wa.beastclient.data.emoji.EmojiFontManager.fontVersion.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(stealth.highRefreshRate) {
                com.wa.beastclient.ui.theme.applyHighRefreshRate(this@WuppActivity, stealth.highRefreshRate)
            }
            val appLockConfig by vm.appLockConfig.collectAsStateWithLifecycle()
            val isAppLocked by vm.isAppLocked.collectAsStateWithLifecycle()
            val bridgeStatus by vm.bridgeStatus.collectAsStateWithLifecycle()
            val allChats by vm.allChats.collectAsStateWithLifecycle()
            val accounts by vm.accounts.collectAsStateWithLifecycle()
            val activeAccountId by vm.activeAccountId.collectAsStateWithLifecycle()
            val accountGeneration by vm.accountGeneration.collectAsStateWithLifecycle()
            val isSwitchingAccount by vm.isSwitchingAccount.collectAsStateWithLifecycle()
            val callUiState by CallStateManager.uiState.collectAsStateWithLifecycle()
            val updateState by vm.updateState.collectAsStateWithLifecycle()
            val showUpdatePrompt by vm.showUpdatePrompt.collectAsStateWithLifecycle()
            var setupDone by remember { mutableStateOf(initialSetupDone) }
            val backStack = rememberNavBackStack(WuppRoute.Home)
            var lastAccountGeneration by rememberSaveable {
                mutableLongStateOf(accountGeneration)
            }
            // Tell the slow-frame log which screen is showing.
            val perfScreen = com.wa.beastclient.ui.navigation.perfScreenLabel(backStack.lastOrNull())
            LaunchedEffect(perfScreen) {
                com.wa.beastclient.core.perf.FrameJankMonitor.screen = perfScreen
            }
            val currentChatJid = WuppBackStackOps.activeChatJid(backStack)
            val requestedChatJid by pendingOpenChatJid.collectAsStateWithLifecycle()
            val requestedChatAccountId by pendingOpenChatAccountId.collectAsStateWithLifecycle()
            val requestedShortcutAction by pendingShortcutAction.collectAsStateWithLifecycle()
            var officialCoexistenceDismissed by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_OFFICIAL_COEXISTENCE_PROMPTED, false))
            }
            val installedOfficialPkg = remember(setupDone, bridgeStatus.isLoggedIn) {
                OfficialWhatsAppHelper.findInstalledPackage(this@WuppActivity)
            }
            val showOfficialCoexistenceDialog = shouldPromptOfficialCallCoexistence(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                isAppLocked = isAppLocked,
                alreadyPrompted = officialCoexistenceDismissed,
                officialAppInstalled = installedOfficialPkg != null,
                // The old "muted" choice only covered calls; the prompt now covers messages too,
                // so it shows once more whatever was picked before (any choice marks it as seen).
                officialMuteConfirmed = false,
                suppressWhenOfficialInstalled = stealth.suppressIncomingRingWhenOfficialInstalled
            )
            // Ask for the lock-screen call permission only when Wupp rings for calls itself, and
            // never on top of the WhatsApp-on-this-phone or update prompts.
            val wuppRingsForCalls = stealth.callBackendMode != CallBackendMode.OFF &&
                !(stealth.suppressIncomingRingWhenOfficialInstalled && installedOfficialPkg != null)
            var fullScreenCallsPromptClosed by remember { mutableStateOf(false) }
            val fullScreenCallsPromptWanted = remember(wuppRingsForCalls, fullScreenCallsPromptClosed) {
                com.wa.beastclient.core.calling.shouldAskForFullScreenCalls(
                    callingEnabled = wuppRingsForCalls,
                    allowed = com.wa.beastclient.core.calling.FullScreenCallAccess.isAllowed(this@WuppActivity),
                    dismissed = fullScreenCallsPromptClosed ||
                        com.wa.beastclient.core.calling.FullScreenCallAccess.isPromptDismissed(this@WuppActivity)
                )
            }
            val showFullScreenCallsPrompt = fullScreenCallsPromptWanted && setupDone && bridgeStatus.isLoggedIn &&
                !isAppLocked && !showOfficialCoexistenceDialog && !showUpdatePrompt
            var telegramCommunityDismissed by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, false))
            }
            var telegramSettingsHighlightDone by remember {
                mutableStateOf(setupPrefs.getBoolean(PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE, false))
            }
            val highlightTelegramInSettings = shouldHighlightTelegramInSettings(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                alreadyHighlighted = telegramSettingsHighlightDone
            )
            val canShowTelegramCommunity = shouldPromptTelegramCommunity(
                setupDone = setupDone,
                isLoggedIn = bridgeStatus.isLoggedIn,
                isAppLocked = isAppLocked,
                alreadyPrompted = telegramCommunityDismissed,
                hasActiveChatOpen = WuppBackStackOps.hasActiveConversationRoute(backStack),
                isCallActive = callUiState.phase != CallPhase.IDLE,
                hasHigherPriorityDialog = showOfficialCoexistenceDialog || showUpdatePrompt || showFullScreenCallsPrompt
            )
            var telegramPromptReady by remember { mutableStateOf(false) }
            LaunchedEffect(canShowTelegramCommunity) {
                if (canShowTelegramCommunity) {
                    kotlinx.coroutines.delay(350L)
                    telegramPromptReady = true
                } else {
                    telegramPromptReady = false
                }
            }

            LaunchedEffect(accountGeneration) {
                WuppBackStackOps.resetToHomeOnAccountGenerationChange(
                    backStack,
                    lastAccountGeneration,
                    accountGeneration
                )
                lastAccountGeneration = accountGeneration
            }

            LaunchedEffect(appLockConfig) {
                AppLockManager.applyWindowSecureFlag(this@WuppActivity, appLockConfig)
            }

            val appLockActive = appLockConfig.mode != com.wa.beastclient.domain.security.AppLockMode.OFF
            LaunchedEffect(allChats, bridgeStatus.isLoggedIn, appLockActive, activeAccountId) {
                kotlinx.coroutines.delay(250L)
                withContext(Dispatchers.IO) {
                    AppShortcutManager.syncDynamicShortcuts(
                        context = this@WuppActivity,
                        accountId = activeAccountId,
                        chats = allChats,
                        isLoggedIn = bridgeStatus.isLoggedIn,
                        appLockEnabled = appLockActive
                    )
                }
            }

            LaunchedEffect(currentChatJid, activeAccountId) {
                val jid = currentChatJid
                if (!jid.isNullOrBlank()) {
                    AppShortcutManager.reportChatOpened(this@WuppActivity, activeAccountId, jid)
                }
            }

            LaunchedEffect(requestedShortcutAction, setupDone, bridgeStatus.isLoggedIn, isAppLocked) {
                if (requestedShortcutAction != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    WuppBackStackOps.resetToHome(backStack)
                }
            }

            LaunchedEffect(stealth.offlineMode, stealth.callBackendMode) {
                CallStateManager.onConfigChanged(stealth)
            }

            LaunchedEffect(
                requestedChatJid,
                requestedChatAccountId,
                activeAccountId,
                accounts,
                isSwitchingAccount,
                setupDone,
                bridgeStatus.isLoggedIn,
                isAppLocked
            ) {
                val target = requestedChatJid
                if (!target.isNullOrBlank() && setupDone && !isAppLocked) {
                    val targetAccount = requestedChatAccountId
                    if (!targetAccount.isNullOrBlank() &&
                        targetAccount != activeAccountId &&
                        accounts.any { it.id == targetAccount }
                    ) {
                        if (!isSwitchingAccount) {
                            vm.switchAccount(targetAccount)
                        }
                        return@LaunchedEffect
                    }
                    if (!bridgeStatus.isLoggedIn) return@LaunchedEffect
                    val chat = vm.observeChat(target).first()
                    if (vm.isAppLocked.value || pendingOpenChatJid.value != target) return@LaunchedEffect
                    val hidden = AppLockManager.shouldSuppressAlertsForChat(
                        chatIsLocked = chat?.isLocked == true,
                        cfg = vm.appLockConfig.value,
                        revealed = vm.lockedChatsRevealed.value
                    )
                    if (hidden) {
                        WuppBackStackOps.resetToHome(backStack)
                        android.widget.Toast.makeText(
                            this@WuppActivity,
                            appString(R.string.main_unlock_locked_chats_to_open_this),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else if (pendingOpenChatOnTop.value) {
                        WuppBackStackOps.pushChat(backStack, target)
                    } else {
                        WuppBackStackOps.openChat(backStack, target)
                    }
                    pendingOpenChatOnTop.value = false
                    pendingOpenChatJid.value = null
                    pendingOpenChatAccountId.value = null
                }
            }

            LaunchedEffect(intent?.getBooleanExtra("open_update_prompt", false)) {
                if (intent?.getBooleanExtra("open_update_prompt", false) == true) {
                    intent?.removeExtra("open_update_prompt")
                    vm.openUpdatePrompt()
                }
            }

            val smoothModeOn = com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(this, stealth.smoothMode)
            androidx.compose.runtime.SideEffect {
                com.wa.beastclient.core.perf.FrameJankMonitor.watchForSlowScrolling =
                    com.wa.beastclient.core.perf.DevicePerformance.shouldWatchForSlowScrolling(stealth.smoothMode, smoothModeOn)
            }
            WuppTheme(
                themeMode = stealth.themeMode,
                followSystemTheme = stealth.followSystemTheme,
                accentColor = stealth.accentColor,
                pureBlackOled = stealth.pureBlackOled,
                dynamicColors = stealth.dynamicMaterialYou,
                useSystemFont = stealth.useSystemFont,
                fontStyle = stealth.fontStyle,
                customFontPath = stealth.customFontPath,
                bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
                customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
                customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
                showSecondsInTimestamps = stealth.showSecondsInTimestamps,
                use24HourFormat = StealthMatrixManager.is24HourEnabled(this, stealth.clockFormat),
                chatFontScale = stealth.chatFontScale,
                stickerSizeDp = stealth.stickerSizeDp,
                emojiFontPath = remember(stealth.emojiStyle, emojiFontNonce) {
                    com.wa.beastclient.data.emoji.EmojiFontManager.activeFontPath(this, stealth.emojiStyle)
                },
                classicUi = stealth.classicFlatLook,
                smoothMode = smoothModeOn,
                iconPack = stealth.iconPack,
                tickStyle = stealth.tickStyle,
                bubbleStyle = stealth.bubbleStyle,
                assetManager = assets
            ) {
                val isRtlLayout = androidx.compose.ui.platform.LocalLayoutDirection.current ==
                    androidx.compose.ui.unit.LayoutDirection.Rtl
                val navAppearance by com.wa.beastclient.domain.appearance.HomeAppearanceManager.config.collectAsStateWithLifecycle()
                val reducedMotionNav = remember(navAppearance.reducedMotion) {
                    com.wa.beastclient.domain.appearance.HomeAppearanceManager.isReducedMotionEffective(this@WuppActivity, navAppearance)
                }

                Box(modifier = Modifier.fillMaxSize()) {

                    if (!setupDone) {
                    FirstInstallSetupScreen(
                        onCompleteSetup = {
                            setupPrefs.edit().putBoolean("setup_completed_v1", true).apply()
                            setupDone = true
                            WaRealtimeService.ensureStarted(this@WuppActivity)
                        }
                    )
                } else if (!bridgeStatus.engineReady && !bridgeStatus.identityFromCache) {
                    val colors = LocalWaColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.appSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Image(
                                painter = painterResource(R.drawable.wupp_logo),
                                contentDescription = "Wupp",
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(WuppRadius.XXLarge))
                            )
                            Spacer(modifier = Modifier.height(22.dp))
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            ContainedLoadingIndicator(
                                containerColor = colors.pillActiveBg,
                                indicatorColor = colors.brightGreen,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                } else if (!bridgeStatus.isLoggedIn) {
                    LinkDeviceScreen(
                        bridgeStatus = bridgeStatus,
                        onPairPhone = { phone, onCode -> vm.pairWithPhoneNumber(phone, onCode) },
                        onRefreshConnection = { vm.reconnectSocket() },
                        onSelectAndroidCompanion = { vm.setUnlinkedConnectionMode(it) },
                        accounts = accounts,
                        activeAccountId = activeAccountId,
                        isSwitchingAccount = isSwitchingAccount,
                        onSwitchAccount = { vm.switchAccount(it) },
                        onAddAccount = { vm.addAndSwitchAccount(it) },
                        onRenameAccount = { id, label -> vm.renameAccount(id, label) },
                        onRemoveAccount = { vm.removeInactiveAccount(it) }
                    )
                } else {
                    if (showFullScreenCallsPrompt) {
                        FullScreenCallsPrompt(onClose = { fullScreenCallsPromptClosed = true })
                    }
                    key(activeAccountId, accountGeneration) {
                        var homeTab by rememberSaveable { mutableIntStateOf(0) }
                        val chatsListState = rememberLazyListState()
                        val groupsListState = rememberLazyListState()
                        val updatesListState = rememberLazyListState()
                        val communitiesListState = rememberLazyListState()
                        val callsListState = rememberLazyListState()
                        val toolsListState = rememberLazyListState()

                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                        NavDisplay(
                            backStack = backStack,
                            onBack = {
                                if (!isAppLocked) {
                                    WuppBackStackOps.popBack(backStack)
                                }
                            },
                            // Plain side slide, like a stock Android app (see WuppMotion).
                            transitionSpec = { WuppMotion.push(isRtlLayout, reducedMotionNav) },
                            popTransitionSpec = { WuppMotion.pop(isRtlLayout, reducedMotionNav) },
                            // Follows the finger evenly, so a chat never looks gone before you let go (#573).
                            predictivePopTransitionSpec = { WuppMotion.predictivePop(isRtlLayout, reducedMotionNav) },
                            entryProvider = entryProvider {
                                entry<WuppRoute.Home> {
                                    val homeNavTransition = androidx.navigation3.ui.LocalNavAnimatedContentScope.current.transition
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        com.wa.beastclient.ui.navigation.LocalChatPrewarm provides remember(vm) { { jid: String -> vm.prewarmChat(jid) } }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .navUnderneathDim(homeNavTransition, reducedMotionNav)
                                        ) {
                                            HomeScreen(
                                                viewModel = vm,
                                                onOpenChat = { jid -> WuppBackStackOps.openChat(backStack, jid) },
                                                onOpenContactInfo = { jid -> WuppBackStackOps.openContactInfo(backStack, jid) },
                                                currentTab = homeTab,
                                                onSelectTab = { homeTab = it },
                                                chatsListState = chatsListState,
                                                groupsListState = groupsListState,
                                                updatesListState = updatesListState,
                                                communitiesListState = communitiesListState,
                                                callsListState = callsListState,
                                                toolsListState = toolsListState,
                                                highlightTelegramInSettings = highlightTelegramInSettings,
                                                onTelegramSettingsHighlightConsumed = {
                                                    setupPrefs.edit()
                                                        .putBoolean(PREF_TELEGRAM_SETTINGS_HIGHLIGHT_DONE, true)
                                                        .apply()
                                                    telegramSettingsHighlightDone = true
                                                },
                                                pendingShortcutAction = requestedShortcutAction.takeIf { !isAppLocked },
                                                onShortcutActionConsumed = { pendingShortcutAction.value = null },
                                                onCameraCaptured = { media ->
                                                    // Photo or video first, then the usual "send to" picker (#297, #384).
                                                    if (media.isNotEmpty()) {
                                                        pendingShareData.value = IncomingShareData(
                                                            uris = media.map { it.uri },
                                                            mimeType = media.first().mimeType
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                                entry<WuppRoute.Chat> { route ->
                                    // Photo decoding and read-ahead wait until the chat has slid in.
                                    val chatNavTransition = androidx.navigation3.ui.LocalNavAnimatedContentScope.current.transition
                                    val chatSettled: () -> Boolean = remember(chatNavTransition) {
                                        { chatNavTransition.isSettledOnScreen() }
                                    }
                                    // Frames while the chat slides in are logged as "chat-open".
                                    LaunchedEffect(chatNavTransition) {
                                        androidx.compose.runtime.snapshotFlow {
                                            chatNavTransition.targetState == androidx.compose.animation.EnterExitState.Visible &&
                                                chatNavTransition.currentState != androidx.compose.animation.EnterExitState.Visible
                                        }.collect { com.wa.beastclient.core.perf.FrameJankMonitor.opening = it }
                                    }
                                    androidx.compose.runtime.DisposableEffect(chatNavTransition) {
                                        onDispose { com.wa.beastclient.core.perf.FrameJankMonitor.opening = false }
                                    }
                                    androidx.compose.runtime.CompositionLocalProvider(LocalScreenSettled provides chatSettled) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .navPushedScreenChrome(
                                                    transition = chatNavTransition,
                                                    isRtl = isRtlLayout,
                                                    reducedMotion = reducedMotionNav
                                                )
                                        ) {
                                            LockedChatGateFor(vm, route.chatJid, onBack = { WuppBackStackOps.popBack(backStack) }) {
                                                ChatScreen(
                                                    chatJid = route.chatJid,
                                                    viewModel = vm,
                                                    onBack = { WuppBackStackOps.popBack(backStack) },
                                                    onOpenContactInfo = { jid -> WuppBackStackOps.openContactInfo(backStack, jid) },
                                                    onNavigateToChat = { jid -> WuppBackStackOps.pushChat(backStack, jid) }
                                                )
                                            }
                                        }
                                    }
                                }
                                entry<WuppRoute.ContactInfo> { route ->
                                    val contactInfoTransition = androidx.navigation3.ui.LocalNavAnimatedContentScope.current.transition
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .navPushedScreenChrome(
                                                transition = contactInfoTransition,
                                                isRtl = isRtlLayout,
                                                reducedMotion = reducedMotionNav
                                            )
                                    ) {
                                        LockedChatGateFor(vm, route.chatJid, onBack = { WuppBackStackOps.popBack(backStack) }) {
                                            ContactInfoScreen(
                                                chatJid = route.chatJid,
                                                viewModel = vm,
                                                onBack = { WuppBackStackOps.popBack(backStack) },
                                                onOpenChat = { jid -> WuppBackStackOps.pushChat(backStack, jid) }
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                if (showOfficialCoexistenceDialog && installedOfficialPkg != null) {
                    OfficialWhatsAppCoexistenceDialog(
                        officialPkg = installedOfficialPkg,
                        stealth = stealth,
                        onDismiss = {
                            setupPrefs.edit().putBoolean(PREF_OFFICIAL_COEXISTENCE_PROMPTED, true).apply()
                            officialCoexistenceDismissed = true
                        }
                    )
                }

                if (showUpdatePrompt && setupDone && !isAppLocked) {
                    AppUpdateDialog(
                        state = updateState,
                        onDownload = { release -> vm.downloadUpdate(release) },
                        onDownloadToDevice = { release, apkPath -> vm.downloadUpdateToDevice(release, apkPath) },
                        onInstall = { apkFile -> vm.installDownloadedApk(apkFile) },
                        onInstallExternal = { apkFile -> vm.installExternalApkFallback(apkFile) },
                        onSkipVersion = { vm.dismissUpdatePrompt(skipVersion = false) },
                        onDismiss = { vm.dismissUpdatePrompt(skipVersion = false) }
                    )
                }

                if (canShowTelegramCommunity && telegramPromptReady) {
                    TelegramCommunityDialog(
                        onJoin = {
                            setupPrefs.edit().putBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, true).apply()
                            telegramCommunityDismissed = true
                            openTelegramCommunity(this@WuppActivity)
                        },
                        onDismiss = {
                            setupPrefs.edit().putBoolean(PREF_TELEGRAM_COMMUNITY_PROMPTED, true).apply()
                            telegramCommunityDismissed = true
                        }
                    )
                }

                if (setupDone && isAppLocked) {
                    AppLockOverlay(config = appLockConfig)
                }

                val inviteLink by pendingInviteLink.collectAsStateWithLifecycle()
                val inviteTarget = when (val l = inviteLink) {
                    is com.wa.beastclient.core.links.WhatsAppLink.Channel ->
                        Triple(com.wa.beastclient.ui.INVITE_KIND_CHANNEL, l.code, l.url)
                    is com.wa.beastclient.core.links.WhatsAppLink.GroupInvite ->
                        Triple(com.wa.beastclient.ui.INVITE_KIND_GROUP, l.code, l.url)
                    else -> null
                }
                if (inviteTarget != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    val (inviteKind, inviteCode, inviteUrl) = inviteTarget
                    com.wa.beastclient.ui.components.InviteLinkDialog(
                        kind = inviteKind,
                        code = inviteCode,
                        resolve = vm::resolveInviteLink,
                        join = vm::joinInviteLink,
                        onOpenChat = { jid ->
                            pendingInviteLink.value = null
                            pendingOpenChatJid.value = jid
                            pendingOpenChatAccountId.value = null
                        },
                        onOpenInWhatsApp = {
                            pendingInviteLink.value = null
                            handOffLink(inviteUrl)
                        },
                        onDismiss = { pendingInviteLink.value = null }
                    )
                }

                val shareData by pendingShareData.collectAsStateWithLifecycle()
                if (shareData != null && setupDone && bridgeStatus.isLoggedIn && !isAppLocked) {
                    val allChatsList by vm.allChats.collectAsStateWithLifecycle()
                    val hiddenLockedJids by vm.hiddenLockedJids.collectAsStateWithLifecycle()
                    val shareableChats = remember(allChatsList, hiddenLockedJids) {
                        if (hiddenLockedJids.isEmpty()) allChatsList
                        else allChatsList.filter { it.jid !in hiddenLockedJids && it.jid.substringBefore("@").substringBefore(":") !in hiddenLockedJids }
                    }
                    val colors = LocalWaColors.current
                    ForwardMessageDialog(
                        allChats = shareableChats,
                        announceLockedGroups = emptySet(),
                        currentChatJid = "",
                        colors = colors,
                        onDismiss = { pendingShareData.value = null },
                        onConfirmForward = { targetJids ->
                            val data = shareData
                            pendingShareData.value = null
                            if (data != null && targetJids.isNotEmpty()) {
                                if (data.uris.isNotEmpty()) {
                                    lifecycleScope.launch {
                                        for (u in data.uris) {
                                            val perUriMime = runCatching { contentResolver.getType(u) }
                                                .getOrNull()
                                                ?.takeIf { it.isNotBlank() }
                                                ?: data.mimeType
                                            val staged = vm.stageMediaForPreview(u, perUriMime) ?: continue
                                            vm.sendStagedMediaToChats(
                                                targets = targetJids,
                                                staged = staged,
                                                caption = data.text.orEmpty(),
                                                qualityMode = com.wa.beastclient.data.media.OutboundQualityMode.STANDARD
                                            )
                                        }
                                    }
                                } else if (!data.text.isNullOrBlank()) {
                                    for (targetJid in targetJids) {
                                        vm.sendText(
                                            chatJid = targetJid,
                                            text = data.text,
                                            quoted = null,
                                            ghostMentionEveryone = false
                                        )
                                    }
                                }
                                WuppBackStackOps.openChat(backStack, targetJids.first())
                            }
                        }
                    )
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_update_prompt", false)) {
            WuppUpdater.openPromptDialog()
        }
        handleShortcutAndChatIntent(intent)
        handleIncomingShareIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
        WaRealtimeService.isUiForeground = true
        CallStateManager.onAppForegroundChanged(true)
        val setupDone = getSharedPreferences("wupp_setup_prefs", Context.MODE_PRIVATE)
            .getBoolean("setup_completed_v1", false)
        if (setupDone && Whatsbridge.isNativeLoaded) {
            WaRealtimeService.ensureStarted(this)
            WaRealtimeService.triggerAppOpenAvatarVaultFetch(this, force = false)
            lifecycleScope.launch {
                WuppUpdater.onAppOpened(this@WuppActivity)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        AppLockManager.onAppBackgrounded()
        WaRealtimeService.isUiForeground = false
        CallStateManager.onAppForegroundChanged(false)
        WuppUpdater.onAppBackgrounded()
        com.wa.beastclient.domain.stealth.HistorySessionCleaner.markUiStopped(this)
    }
}

/**
 * Asks once to allow the call screen over the lock screen. Android 14+ can block it, and then an
 * incoming call while the phone is locked only shows a notification.
 */
@Composable
private fun FullScreenCallsPrompt(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalWaColors.current
    val close = {
        com.wa.beastclient.core.calling.FullScreenCallAccess.dismissPrompt(context)
        onClose()
    }
    AlertDialog(
        onDismissRequest = close,
        containerColor = colors.elevatedBar,
        title = {
            Text(
                androidx.compose.ui.res.stringResource(R.string.call_full_screen_prompt_title),
                color = colors.textPrimary
            )
        },
        text = {
            Text(
                androidx.compose.ui.res.stringResource(R.string.call_full_screen_prompt_body),
                color = colors.textSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = {
                close()
                com.wa.beastclient.core.calling.FullScreenCallAccess.openSettings(context)
            }) {
                Text(
                    androidx.compose.ui.res.stringResource(R.string.call_full_screen_allow),
                    color = colors.accentGreen
                )
            }
        },
        dismissButton = {
            TextButton(onClick = close) {
                Text(
                    androidx.compose.ui.res.stringResource(R.string.call_full_screen_not_now),
                    color = colors.textSecondary
                )
            }
        }
    )
}

/** Seen-flag for the "WhatsApp is on this phone too" prompt. v2 added message notifications. */
private const val PREF_OFFICIAL_COEXISTENCE_PROMPTED = "official_call_coexistence_prompted_v2"

/** #649: a hidden locked chat asks to be unlocked first, however it was opened. */
@androidx.compose.runtime.Composable
private fun LockedChatGateFor(
    vm: com.wa.beastclient.ui.MainViewModel,
    chatJid: String,
    onBack: () -> Unit,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    val lockedJids by vm.lockedChatJids.collectAsStateWithLifecycle()
    val unlocked by vm.unlockedChats.collectAsStateWithLifecycle()
    val lockCfg by vm.appLockConfig.collectAsStateWithLifecycle()
    val revealed by vm.lockedChatsRevealed.collectAsStateWithLifecycle()
    com.wa.beastclient.ui.components.LockedChatGate(
        chatJid = chatJid,
        lockedChatJids = lockedJids,
        unlockedChats = unlocked,
        appLockConfig = lockCfg,
        lockedChatsRevealed = revealed,
        aliasOf = ::lockedChatAlias,
        onBack = onBack,
        content = content
    )
}

/** The same person's other address: LID to phone number, or phone number to LID. */
private fun lockedChatAlias(jid: String): String? {
    val map = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn
    return map[jid] ?: map.entries.firstOrNull { it.value == jid }?.key
}
