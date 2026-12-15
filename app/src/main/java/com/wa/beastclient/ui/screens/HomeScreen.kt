package com.wa.beastclient.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.MissedVideoCall
import androidx.compose.material.icons.automirrored.rounded.PhoneCallback
import androidx.compose.material.icons.automirrored.rounded.PhoneForwarded
import androidx.compose.material.icons.automirrored.rounded.PhoneMissed
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.icons.WuppGlyphs
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import com.wa.beastclient.domain.appearance.moveNavTab
import com.wa.beastclient.ui.components.NavBarEditorDialog
import com.wa.beastclient.ui.components.setNavTabVisible
import com.wa.beastclient.domain.appearance.HomeBadgeStyle
import com.wa.beastclient.domain.appearance.HomeLayoutPreset
import com.wa.beastclient.domain.appearance.HomeNavStyle
import com.wa.beastclient.domain.appearance.HomeNewChatStyle
import com.wa.beastclient.domain.appearance.HomeSectionKind
import com.wa.beastclient.domain.appearance.HomeSurfaceTone
import com.wa.beastclient.ui.components.HomeAppearanceSheet
import com.wa.beastclient.ui.components.WuppBrandMark
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.interaction.PressInteraction
import kotlinx.coroutines.Job
import com.wa.beastclient.BuildConfig
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.extractDialablePhoneDigits
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.ui.applyLocalPins
import com.wa.beastclient.ui.withLocalPins
import com.wa.beastclient.core.update.UpdateUiState
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.domain.contacts.ContactDirectory
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.DirectoryPerson
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.domain.stealth.AntiCallMode
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.CallPipTapAction
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.ReadPopupPosition
import com.wa.beastclient.domain.stealth.ReadPopupScope
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.calling.ActiveCallFloatingBar
import com.wa.beastclient.ui.calling.CallingSetupCard
import com.wa.beastclient.ui.calling.CallingSetupDialog
import com.wa.beastclient.ui.components.AppLanguageDialog
import com.wa.beastclient.ui.components.AppLockConfigDialog
import com.wa.beastclient.ui.components.AutoDownloadNetworkDialog
import com.wa.beastclient.ui.components.BlockedContactsDialog
import com.wa.beastclient.ui.components.ChatFontSizeDialog
import com.wa.beastclient.ui.components.CompanionScopeInfoDialog
import com.wa.beastclient.ui.components.ContactQrCodeSheet
import com.wa.beastclient.ui.components.CallLogDayHeader
import com.wa.beastclient.ui.components.CallLogFilterPill
import com.wa.beastclient.ui.components.CallLogRow
import com.wa.beastclient.ui.components.callLogDayLabel
import com.wa.beastclient.ui.components.groupCallLogs
import com.wa.beastclient.ui.components.HomeWallpaperLayer
import com.wa.beastclient.ui.components.LocalHomeWallpaperOn
import com.wa.beastclient.ui.components.withEmojiFont
import androidx.compose.runtime.CompositionLocalProvider
import com.wa.beastclient.ui.components.parseCallLog
import com.wa.beastclient.ui.components.DiagnosticsLogsDialog
import com.wa.beastclient.ui.components.ExpressiveIconBadge
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedContainer
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup
import com.wa.beastclient.ui.components.ExpressiveSegmentedSliderRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedSwitchRow
import com.wa.beastclient.ui.components.SettingsGroupRadius
import com.wa.beastclient.ui.components.SettingsIconDisc
import com.wa.beastclient.ui.components.SettingsSwitch
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.wa.beastclient.ui.components.FullScreenMediaViewer
import com.wa.beastclient.ui.components.FullScreenStatusViewer
import com.wa.beastclient.ui.components.GalleryVisibilityContactsDialog
import com.wa.beastclient.ui.components.ProfileEditorDialog
import com.wa.beastclient.ui.components.SettingsBackupDialog
import com.wa.beastclient.ui.components.SettingsBackupMode
import com.wa.beastclient.ui.components.SettingsProfileHeaderCard
import com.wa.beastclient.ui.components.StatusComposerMode
import com.wa.beastclient.ui.components.StatusMediaPosterHost
import com.wa.beastclient.ui.components.TextStatusComposer
import com.wa.beastclient.ui.components.rememberStatusMediaPoster
import com.wa.beastclient.ui.components.StatusGroup
import com.wa.beastclient.ui.components.StatusViewerIdentity
import com.wa.beastclient.ui.components.StorageUsageDialog
import com.wa.beastclient.ui.components.WhatsAppAccountPrivacyDialog
import com.wa.beastclient.ui.components.buildContactStatusSummaries
import com.wa.beastclient.ui.components.formatFontScaleLabel
import com.wa.beastclient.ui.components.isOwnStatusSender
import com.wa.beastclient.ui.components.partitionOwnAndContactStatuses
import androidx.compose.material.icons.rounded.ManageAccounts
import com.wa.beastclient.ui.components.AccountSwitcherSheet
import com.wa.beastclient.ui.components.GitHubFeedbackDialog
import com.wa.beastclient.ui.components.GitHubFeedbackType
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.normalizeSenderJid
import com.wa.beastclient.ui.TOP_CHAT_PREWARM_COUNT
import com.wa.beastclient.ui.archivedThreadsFor
import com.wa.beastclient.ui.components.ChatLongPressBehavior
import com.wa.beastclient.ui.components.StatusPreview
import com.wa.beastclient.ui.components.StatusCardVideo
import com.wa.beastclient.ui.components.ChatPeekPopupOverlay
import com.wa.beastclient.ui.components.resolveChatLongPressBehavior
import com.wa.beastclient.ui.components.ChatSelectionState
import com.wa.beastclient.ui.components.DeliveryTickIcon
import com.wa.beastclient.ui.components.FloatingChatSelectionMenuOverlay
import com.wa.beastclient.ui.components.MediaVaultSheet
import com.wa.beastclient.ui.components.applyChatLongPress
import com.wa.beastclient.ui.components.applyChatTapInSelection
import com.wa.beastclient.ui.components.MessageHistorySheet
import com.wa.beastclient.ui.components.ChatListEditorSheet
import com.wa.beastclient.ui.components.PerChatQuickControlsSheet
import com.wa.beastclient.ui.components.QuickContactDialog
import com.wa.beastclient.ui.components.ReactionEmojiCustomizerDialog
import com.wa.beastclient.ui.components.StickerStudioDialog
import com.wa.beastclient.ui.components.ThemePickerDialog
import com.wa.beastclient.ui.components.ThemeSelectorGrid
import com.wa.beastclient.ui.components.WallpaperPickerDialog
import com.wa.beastclient.ui.components.WuppGlassCircleButton
import com.wa.beastclient.ui.components.WuppGlassContainer
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.components.horizontalScrollEdgeFade
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.components.describeChatWallpaper
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.components.findFragmentActivity
import com.wa.beastclient.ui.components.formatDeletedLabel
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.components.launchDeviceAuthPrompt
import com.wa.beastclient.ui.components.rememberWuppBackdropState
import com.wa.beastclient.ui.components.wuppBackdropSource
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppClockFormat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.navigation.prewarmChatOnPressDown
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.tightLetterSpacing
import com.wa.beastclient.ui.theme.WuppRadius

/**
 * Returns the bottom-bar tab IDs in the user's left-to-right order ([navTabOrder]), skipping
 * Groups and Channels when they are not split out, and omitting [hiddenNavTabs].
 */
internal fun resolveHomeTabOrder(
    separateGroupsAndChats: Boolean,
    separateChannelsTab: Boolean = false,
    hiddenNavTabs: Set<Int> = emptySet(),
    navTabOrder: List<Int> = DEFAULT_NAV_TAB_ORDER
): List<Int> {
    val full = sanitizeNavTabOrder(navTabOrder).filter { id ->
        when (id) {
            4 -> separateGroupsAndChats
            6 -> separateChannelsTab
            else -> true
        }
    }
    val filtered = full.filterNot { it in hiddenNavTabs }
    return filtered.ifEmpty { listOf(0) }
}

internal fun filterChannelsByQuery(
    channels: List<ChatEntity>,
    searchQuery: String
): List<ChatEntity> {
    val q = searchQuery.trim().lowercase()
    return if (q.isEmpty()) {
        channels
    } else {
        channels.filter {
            it.name.lowercase().contains(q) ||
                it.lastMessagePreview.lowercase().contains(q) ||
                it.aboutText.lowercase().contains(q)
        }
    }
}

internal fun resolvePagerIndexForTab(tabOrder: List<Int>, tabId: Int): Int =
    tabOrder.indexOf(tabId).let { if (it >= 0) it else 0 }

internal fun resolveTabIdForPagerIndex(tabOrder: List<Int>, pageIndex: Int): Int =
    tabOrder.getOrElse(pageIndex) { tabOrder.firstOrNull() ?: 0 }

/**
 * The page the top bar, the tab pill and the new-chat button show. During a swipe or a tab-tap
 * slide that's where the pager is heading ([targetPage]), so they change with the page instead of
 * waiting for it to settle. At rest it's the page on screen.
 */
internal fun resolveHomeChromePage(isScrollInProgress: Boolean, currentPage: Int, targetPage: Int): Int =
    if (isScrollInProgress) targetPage else currentPage

/** What the home top bar and tab pill read from the pager. */
@androidx.compose.runtime.Stable
internal class HomePagerChrome(
    /** The tab the top bar, the pill and the new-chat button show. See [resolveHomeChromePage]. */
    val chromeTab: androidx.compose.runtime.State<Int>,
    /** Page + offset while a finger swipe (or its fling) runs, else null. For the pill. */
    val livePagerPosition: () -> Float?
)

@Composable
internal fun rememberHomePagerChrome(
    pagerState: androidx.compose.foundation.pager.PagerState,
    tabOrder: List<Int>
): HomePagerChrome {
    val latestTabOrder = rememberUpdatedState(tabOrder)
    val chromeTab = remember(pagerState) {
        derivedStateOf {
            resolveTabIdForPagerIndex(
                latestTabOrder.value,
                resolveHomeChromePage(
                    isScrollInProgress = pagerState.isScrollInProgress,
                    currentPage = pagerState.currentPage,
                    targetPage = pagerState.targetPage
                )
            )
        }
    }
    // Only finger swipes (and the fling after them) move the pill with the page. A tab tap
    // slides the pager too, but there the pill already springs to the tapped tab on its own.
    val userSwiping = remember(pagerState) { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.DragInteraction.Start) userSwiping.value = true
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) userSwiping.value = false
        }
    }
    return remember(pagerState) {
        HomePagerChrome(
            chromeTab = chromeTab,
            livePagerPosition = {
                if (userSwiping.value && pagerState.isScrollInProgress) {
                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                } else {
                    null
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenChat: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit = {},
    currentTab: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    chatsListState: LazyListState = rememberLazyListState(),
    groupsListState: LazyListState = rememberLazyListState(),
    updatesListState: LazyListState = rememberLazyListState(),
    channelsListState: LazyListState = rememberLazyListState(),
    communitiesListState: LazyListState = rememberLazyListState(),
    callsListState: LazyListState = rememberLazyListState(),
    toolsListState: LazyListState = rememberLazyListState(),
    highlightTelegramInSettings: Boolean = false,
    onTelegramSettingsHighlightConsumed: () -> Unit = {},
    pendingShortcutAction: com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction? = null,
    onShortcutActionConsumed: () -> Unit = {},
    onCameraCaptured: (List<com.wa.beastclient.ui.camera.CapturedMedia>) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current

    val chats by viewModel.filteredChats.collectAsStateWithLifecycle()
    val groupsChats by viewModel.filteredGroups.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val allContacts by viewModel.allContacts.collectAsStateWithLifecycle()
    val lidToPnMap by viewModel.lidToPnMap.collectAsStateWithLifecycle()
    val contactsByJid = remember(allContacts) {
        allContacts.associateBy { com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(it.jid) }
    }
    val unsavedGroupSenders by viewModel.groupsWithUnsavedLastSender.collectAsStateWithLifecycle()
    val unsavedPrivateChats by viewModel.unsavedPrivateChats.collectAsStateWithLifecycle()
    val participantMeta by viewModel.participantMeta.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val selectedChip by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedGroupsChip by viewModel.selectedGroupsFilter.collectAsStateWithLifecycle()
    val chatLists by viewModel.chatLists.collectAsStateWithLifecycle()
    val selectedListId by viewModel.selectedListId.collectAsStateWithLifecycle()
    val selectedGroupsListId by viewModel.selectedGroupsListId.collectAsStateWithLifecycle()
    // Editor for your own chat lists (#279): Pair(list or null for a new one, opened from the Groups tab).
    var chatListEditor by remember { mutableStateOf<Pair<com.wa.beastclient.domain.lists.ChatList?, Boolean>?>(null) }
    // Open "Find by username" dialog (#98), holding what to search for; null = closed.
    var usernameLookupQuery by remember { mutableStateOf<String?>(null) }
    val searchQuery by viewModel.homeSearchQuery.collectAsStateWithLifecycle()
    val ftsHits by viewModel.ftsSearchResults.collectAsStateWithLifecycle()
    val stealth by viewModel.stealthConfig.collectAsStateWithLifecycle()
    val appLockConfig by viewModel.appLockConfig.collectAsStateWithLifecycle()
    val archivedScreenOpen by viewModel.archivedScreenOpen.collectAsStateWithLifecycle()
    val archivedChats by viewModel.archivedChats.collectAsStateWithLifecycle()
    val allArchivedThreads by viewModel.allArchivedThreads.collectAsStateWithLifecycle()
    val archivedScreenGroupFilter by viewModel.archivedScreenGroupFilter.collectAsStateWithLifecycle()
    val lockedChatsRevealed by viewModel.lockedChatsRevealed.collectAsStateWithLifecycle()
    val hiddenLockedCount by viewModel.hiddenLockedChatsCount.collectAsStateWithLifecycle()
    val hiddenLockedJids by viewModel.hiddenLockedJids.collectAsStateWithLifecycle()
    val showSeconds = LocalWuppShowSeconds.current
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val heartbeat by viewModel.heartbeatStatus.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val downloadingMediaIds by viewModel.downloadingMediaIds.collectAsStateWithLifecycle()
    val failedMediaIds by viewModel.failedMediaIds.collectAsStateWithLifecycle()
    // Once Home has been quiet for a moment, load the newest messages of the top few chats so
    // they open without a stutter. Every list change restarts the wait, so this never runs during
    // a sync burst, and it stops while the app is in the background. Local database only.
    val homeLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(chats, hiddenLockedJids, homeLifecycle) {
        val topJids = chats.asSequence()
            .map { it.jid }
            .filter { it !in hiddenLockedJids }
            .take(TOP_CHAT_PREWARM_COUNT)
            .toList()
        if (topJids.isEmpty()) return@LaunchedEffect
        homeLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(HOME_IDLE_PREWARM_DELAY_MS)
            viewModel.prewarmTopChats(topJids)
        }
    }
    val voVault by viewModel.viewOnceVault.collectAsStateWithLifecycle()
    val deletedHistory by viewModel.deletedMessagesHistory.collectAsStateWithLifecycle()
    val editedHistory by viewModel.editedMessagesHistory.collectAsStateWithLifecycle()
    val allEditsHistory by viewModel.allMessageEdits.collectAsStateWithLifecycle()
    val customStickers by viewModel.customStickers.collectAsStateWithLifecycle()
    val presenceLogs by viewModel.presenceLogs.collectAsStateWithLifecycle()
    val profileHistory by viewModel.profileHistory.collectAsStateWithLifecycle()
    val bulkResult by viewModel.bulkVerifyOutput.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // #560: open the Meta AI chat Wupp already talks to, like the official button.
    val openMetaAi: () -> Unit = {
        onOpenChat(resolveHomeMetaAiChatJid(viewModel.allChats.value, WaRealtimeService.savedActiveMetaAiJid(context)))
    }

    // One count for the tab badges and the Unread chips, the same rows the Unread chip lists.
    val homeUnreadCounts by viewModel.homeUnreadCounts.collectAsStateWithLifecycle()
    val unreadChatsCount = homeUnreadCounts.chats
    val unreadGroupsCount = homeUnreadCounts.groups

    val showChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels

    var editProfileRequestNonce by remember { mutableIntStateOf(0) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var showQuickContactPicker by remember { mutableStateOf(false) }
    var showMultiSendComposer by remember { mutableStateOf(false) }
    var showContactQrSheet by remember { mutableStateOf(false) }
    var contactQrInitialTab by remember { mutableIntStateOf(0) }
    var showHomeCrashDialog by remember { mutableStateOf(AppLogManager.hasPendingCrashNotice(context)) }
    var showHomeLogsViewer by remember { mutableStateOf(false) }
    var quickContactTarget by remember { mutableStateOf<ChatEntity?>(null) }
    val quickContactChat = remember(quickContactTarget, allChats) {
        quickContactTarget?.let { t -> allChats.firstOrNull { it.jid == t.jid } ?: t }
    }
    var activeStatusViewer by remember { mutableStateOf<StatusEntity?>(null) }
    var statusComposerInitialMode by remember { mutableStateOf<StatusComposerMode?>(null) }
    var activeVaultViewer by remember { mutableStateOf<MessageEntity?>(null) }
    var activeFeedbackType by remember { mutableStateOf<GitHubFeedbackType?>(null) }
    var showThemePickerDialog by remember { mutableStateOf(false) }
    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    var showMediaVaultSheet by remember { mutableStateOf(false) }
    var showScheduledSheet by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var editingScheduledMessage by remember { mutableStateOf<com.wa.beastclient.domain.scheduling.ScheduledMessage?>(null) }
    var scheduleDialogChatJid by remember { mutableStateOf("") }
    var scheduleDialogChatTitle by remember { mutableStateOf("") }
    var showMessageHistorySheet by remember { mutableStateOf(false) }
    var messageHistoryChatFilter by remember { mutableStateOf<String?>(null) }
    var showStickerStudioDialog by remember { mutableStateOf(false) }
    var quickControlsChatTarget by remember { mutableStateOf<ChatEntity?>(null) }
    var quickControlsWallpaperChat by remember { mutableStateOf<ChatEntity?>(null) }
    var showLockedChatsPinPrompt by remember { mutableStateOf(false) }
    var chatSelectionState by remember { mutableStateOf(ChatSelectionState()) }
    // Menus read the chat with its Wupp-only pin applied, so a chat pinned past WhatsApp's
    // 3-pin limit shows "Unpin" instead of "Pin".
    val localPins = stealth.localPinnedChats
    val liveSingleSelectedChat = remember(chatSelectionState.singleTarget, allChats, allArchivedThreads, localPins) {
        chatSelectionState.singleTarget?.let { target ->
            (allChats.firstOrNull { it.jid == target.jid }
                ?: allArchivedThreads.firstOrNull { it.jid == target.jid }
                ?: target).withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }
    }
    var selectionOverflowExpanded by remember { mutableStateOf(false) }
    var pendingDeleteJids by remember { mutableStateOf<List<String>>(emptyList()) }
    var peekChatTarget by remember { mutableStateOf<ChatEntity?>(null) }
    val peekChat = remember(peekChatTarget, allChats, allArchivedThreads, localPins) {
        peekChatTarget?.let { target ->
            (allChats.firstOrNull { it.jid == target.jid }
                ?: allArchivedThreads.firstOrNull { it.jid == target.jid }
                ?: target).withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }
    }
    var lastPeekChat by remember { mutableStateOf<ChatEntity?>(null) }
    LaunchedEffect(peekChat) {
        if (peekChat != null) lastPeekChat = peekChat
    }
    // Where each chat row sits, for the long-press menu. A plain map: rows report their spot on
    // every scroll frame, and writing that into Compose state made the whole Home screen do extra
    // work while scrolling. Only the long-pressed row's spot is kept in state, so the menu follows it.
    val rowBoundsInRoot = remember { HashMap<String, Rect>() }
    val activeRowJid = remember { mutableStateOf<String?>(null) }
    val activeRowBounds = remember { mutableStateOf<Rect?>(null) }
    val recordRowBounds: (String, Rect) -> Unit = remember {
        { jid, rect ->
            rowBoundsInRoot[jid] = rect
            if (jid == activeRowJid.value && activeRowBounds.value != rect) activeRowBounds.value = rect
        }
    }
    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var overlaySizePx by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val homeScope = rememberCoroutineScope()
    // "1 chat archived · Undo" at the bottom after archiving or unarchiving, like WhatsApp (Part C3 H5).
    val archiveSnackbar = remember { SnackbarHostState() }
    val archiveWithUndo: (List<String>, Boolean) -> Unit = { jids, archive ->
        if (jids.isNotEmpty()) {
            viewModel.archiveChats(jids, archive)
            val message = context.resources.getQuantityString(
                if (archive) R.plurals.home_chats_archived else R.plurals.home_chats_unarchived,
                jids.size,
                jids.size
            )
            val undoLabel = appString(R.string.home_archive_undo)
            homeScope.launch {
                // A newer archive replaces the bar instead of queueing behind it.
                archiveSnackbar.currentSnackbarData?.dismiss()
                val result = archiveSnackbar.showSnackbar(
                    message = message,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) viewModel.archiveChats(jids, !archive)
            }
        }
    }
    var showHomeCallingSetupDialog by remember { mutableStateOf(false) }
    var pendingHomeCall by remember { mutableStateOf<PendingHomeCallRequest?>(null) }

    val startResolvedHomeCall: (PendingHomeCallRequest) -> Unit = { req ->
        val isGroup = req.peerJid.endsWith("@g.us")
        homeScope.launch {
            val digits = if (isGroup) "" else withContext(Dispatchers.IO) {
                val direct = extractDialablePhoneDigits(req.peerJid)
                if (direct.isNotEmpty()) {
                    direct
                } else {
                    val rawJson = WaRealtimeService.resolveParticipantNamesJson(req.peerJid)
                    val entry = runCatching { JSONObject(rawJson).optJSONObject(req.peerJid) }.getOrNull()
                    val altJid = entry?.optString("altJid").orEmpty()
                    val resolvedPhone = entry?.optString("phone").orEmpty()
                    extractDialablePhoneDigits(req.peerJid, altJid, resolvedPhone)
                }
            }
            if (stealth.offlineMode) {
                Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (stealth.callBackendMode == CallBackendMode.OFF) {
                showHomeCallingSetupDialog = true
                return@launch
            }
            if (!isGroup && digits.isEmpty()) {
                Toast.makeText(context, appString(R.string.chat_unable_to_resolve_contact_phone_number), Toast.LENGTH_SHORT).show()
                return@launch
            }
            CallStateManager.startOutgoingCall(
                context = context,
                peerJid = req.peerJid,
                peerName = req.peerName,
                peerAvatarPath = req.avatarPath,
                phoneDigits = digits,
                isVideo = req.isVideo,
                isGroup = isGroup
            )
        }
    }

    val homeCallPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val req = pendingHomeCall ?: return@rememberLauncherForActivityResult
        pendingHomeCall = null
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camGranted = !req.isVideo || grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (micGranted && camGranted) {
            startResolvedHomeCall(req)
        } else {
            Toast.makeText(
                context,
                if (req.isVideo) appString(R.string.chat_microphone_amp_camera_permissions_are_required)
                else appString(R.string.chat_microphone_permission_is_required_for_voice),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val launchHomeCall: (String, String, String?, Boolean) -> Unit = { peerJid, peerName, avatarPath, isVideo ->
        if (com.wa.beastclient.core.calling.isMetaAiCallBlocked(peerJid)) {
            Toast.makeText(context, appString(R.string.chat_this_chat_doesn_t_support_whatsapp), Toast.LENGTH_SHORT).show()
        } else if (stealth.offlineMode) {
            Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
        } else if (stealth.callBackendMode == CallBackendMode.OFF) {
            showHomeCallingSetupDialog = true
        } else {
            val missing = buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
                if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.CAMERA)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            val request = PendingHomeCallRequest(peerJid, peerName, avatarPath, isVideo)
            if (missing.isEmpty()) {
                startResolvedHomeCall(request)
            } else {
                pendingHomeCall = request
                homeCallPermissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    val hostActivity = remember(context) { context.findFragmentActivity() }
    val lockedDeviceAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.setLockedChatsRevealed(true)
        }
    }
    val unlockPromptTitle = stringResource(R.string.applock_prompt_title)
    val unlockPromptSubtitle = stringResource(R.string.applock_prompt_subtitle)
    val unlockNoDeviceLock = stringResource(R.string.applock_no_device_lock)
    fun requestRevealLockedChats() {
        if (!appLockConfig.hideLockedChatsBehindLock || lockedChatsRevealed) {
            viewModel.setLockedChatsRevealed(true)
            return
        }
        when (appLockConfig.mode) {
            AppLockMode.DEVICE -> {
                val host = hostActivity
                if (host != null) {
                    launchDeviceAuthPrompt(
                        activity = host,
                        title = unlockPromptTitle,
                        subtitle = unlockPromptSubtitle,
                        cancelText = unlockNoDeviceLock,
                        keyguardFallbackLauncher = { intent -> lockedDeviceAuthLauncher.launch(intent) },
                        onAuthenticated = { viewModel.setLockedChatsRevealed(true) },
                        onErrorMessage = { msg ->
                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    )
                } else {
                    viewModel.setLockedChatsRevealed(true)
                }
            }
            AppLockMode.CUSTOM_PIN -> {
                showLockedChatsPinPrompt = true
            }
            AppLockMode.OFF -> {
                viewModel.setLockedChatsRevealed(true)
            }
        }
    }
    // #468: long-press on New chat jumps to Locked chats (after the usual unlock). Not when a
    // secret code hides them, since a long-press would give away that they exist.
    val openLockedChatsFromNewChat: () -> Unit = {
        if (!appLockConfig.hasSecretCode) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            requestRevealLockedChats()
            if (currentTab == 4 && stealth.separateGroupsAndChats) {
                viewModel.selectGroupsFilter(HomeFilterChip.LOCKED)
            } else {
                viewModel.selectFilter(HomeFilterChip.LOCKED)
            }
        }
    }

    val selectedChats = remember(chatSelectionState, allChats, chats, groupsChats, allArchivedThreads, localPins) {
        val merged = applyLocalPins(
            allChats + chats + groupsChats + allArchivedThreads,
            localPins,
            WaRealtimeService.persistedLidToPn
        ).associateBy { it.jid }
        val jids = if (chatSelectionState.multiSelectedJids.isNotEmpty()) {
            chatSelectionState.multiSelectedJids
        } else {
            chatSelectionState.singleTarget?.let { setOf(it.jid) }.orEmpty()
        }
        jids.mapNotNull { merged[it] }
    }

    LaunchedEffect(currentTab) {
        if (peekChatTarget != null) {
            peekChatTarget = null
        }
        if (chatSelectionState.hasAnySelection) {
            chatSelectionState = ChatSelectionState()
            selectionOverflowExpanded = false
        }
    }

    // Back steps out one level at a time, like WhatsApp: another tab goes to Chats first,
    // and an active search clears before the app closes. Handlers below take priority.
    BackHandler(enabled = currentTab != 0 && !archivedScreenOpen) {
        onSelectTab(0)
    }
    BackHandler(enabled = searchQuery.isNotEmpty() && !archivedScreenOpen) {
        viewModel.updateHomeSearch("")
    }

    BackHandler(enabled = archivedScreenOpen) {
        viewModel.closeArchivedScreen()
    }

    BackHandler(enabled = peekChat != null) {
        peekChatTarget = null
    }

    BackHandler(enabled = chatSelectionState.hasAnySelection) {
        chatSelectionState = ChatSelectionState()
        selectionOverflowExpanded = false
    }

    val backdropState = rememberWuppBackdropState()
    val homeAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val activeTabOrder = remember(
        stealth.separateGroupsAndChats,
        showChannelsTab,
        homeAppearance.hiddenNavTabs,
        homeAppearance.navTabOrder
    ) {
        resolveHomeTabOrder(
            separateGroupsAndChats = stealth.separateGroupsAndChats,
            separateChannelsTab = showChannelsTab,
            hiddenNavTabs = homeAppearance.hiddenNavTabs,
            navTabOrder = homeAppearance.navTabOrder
        )
    }
    LaunchedEffect(activeTabOrder, currentTab) {
        if (currentTab !in activeTabOrder) {
            onSelectTab(activeTabOrder.first())
        }
    }
    // Settings normally lives on the You tab. When that tab is hidden, the menu opens Settings
    // as its own screen instead of un-hiding the tab (#335).
    var settingsScreenOpen by rememberSaveable { mutableStateOf(false) }
    // Owned up here so the top bar and the tab pill can follow the swipe live, not just its result.
    val homePagerState = rememberPagerState(
        initialPage = resolvePagerIndexForTab(activeTabOrder, currentTab),
        pageCount = { activeTabOrder.size }
    )
    val homePagerChrome = rememberHomePagerChrome(homePagerState, activeTabOrder)
    val chromeTab by homePagerChrome.chromeTab
    val livePagerPosition = homePagerChrome.livePagerPosition
    LaunchedEffect(activeTabOrder, settingsScreenOpen) {
        if (settingsScreenOpen && 3 in activeTabOrder) {
            settingsScreenOpen = false
            onSelectTab(3)
        }
    }
    // Photo or video first, then pick the chat (#297, #384). Wupp's own camera unless turned off.
    val homeCamera = com.wa.beastclient.ui.camera.rememberWuppCameraLauncher(onCaptured = onCameraCaptured)
    val openCameraToChat: () -> Unit = { homeCamera.open() }
    com.wa.beastclient.ui.camera.WuppCameraHost(homeCamera)
    LaunchedEffect(pendingShortcutAction, activeTabOrder) {
        when (pendingShortcutAction) {
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.CAMERA -> {
                settingsScreenOpen = false
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportCameraUsed(context)
                onShortcutActionConsumed()
                openCameraToChat()
            }
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.NEW_CHAT -> {
                settingsScreenOpen = false
                showQuickContactPicker = true
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportNewChatUsed(context)
                onShortcutActionConsumed()
            }
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.SETTINGS -> {
                if (3 in activeTabOrder) {
                    settingsScreenOpen = false
                    onSelectTab(3)
                } else {
                    settingsScreenOpen = true
                }
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportSettingsUsed(context)
                onShortcutActionConsumed()
            }
            null -> Unit
        }
    }
    BackHandler(enabled = settingsScreenOpen) {
        settingsScreenOpen = false
    }
    var showNavBarEditor by remember { mutableStateOf(false) }
    if (showNavBarEditor) {
        NavBarEditorDialog(
            separateGroupsAndChats = stealth.separateGroupsAndChats,
            channelsAvailable = showChannelsTab,
            onSetSeparateGroups = { split ->
                viewModel.updateGlobalStealth { c -> c.copy(separateGroupsAndChats = split) }
            },
            onDismiss = { showNavBarEditor = false }
        )
    }
    val isReducedMotion = remember(homeAppearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, homeAppearance)
    }
    val homeAccent = homeAppearance.accentStyle.resolve(colors.isDark)
    val effectiveAppSurface = when (homeAppearance.surfaceTone) {
        HomeSurfaceTone.OLED_PURE -> if (colors.isDark) Color(0xFF000000) else colors.appSurface
        HomeSurfaceTone.ELEVATED_CARDS -> if (colors.isDark) Color(0xFF101318) else Color(0xFFF6F7FA)
        HomeSurfaceTone.ADAPTIVE -> colors.appSurface
        HomeSurfaceTone.GRADIENT -> colors.appSurface
    }
    val useSurfaceGradient = homeAppearance.surfaceTone == HomeSurfaceTone.GRADIENT
    // Subtle, theme-derived vertical gradient for the Home background: a light accent wash at the
    // top, the flat surface through the middle, and a touch deeper at the base on dark themes.
    val surfaceGradientBrush = remember(effectiveAppSurface, colors.accentGreen, colors.isDark) {
        Brush.verticalGradient(
            listOf(
                lerp(effectiveAppSurface, colors.accentGreen, if (colors.isDark) 0.09f else 0.05f),
                effectiveAppSurface,
                if (colors.isDark) lerp(effectiveAppSurface, Color.Black, 0.22f)
                else lerp(effectiveAppSurface, colors.accentGreen, 0.03f)
            )
        )
    }
    var showHomeAppearanceSheet by remember { mutableStateOf(false) }
    // With a Home wallpaper the picture runs under the top bar too, so the bar goes see-through (#461).
    val homeWallpaperOn = stealth.homeWallpaperUri.startsWith("file:")

    val wuppAccounts by com.wa.beastclient.domain.accounts.AccountManager.accounts.collectAsStateWithLifecycle()
    val activeWuppAccountId by com.wa.beastclient.domain.accounts.AccountManager.activeAccountId.collectAsStateWithLifecycle()
    // Your own name comes from what Wupp already saved for this account; nothing is fetched for it.
    val ownPushName = wuppAccounts.firstOrNull { it.id == activeWuppAccountId }?.pushName.orEmpty()
    val selfChatIdentity = remember(bridgeStatus.ownJid, bridgeStatus.ownLid, ownPushName) {
        SelfChatIdentity(bridgeStatus.ownJid, bridgeStatus.ownLid, ownPushName)
    }
    CompositionLocalProvider(
        LocalHomeWallpaperOn provides homeWallpaperOn,
        LocalUnsavedGroupSenders provides unsavedGroupSenders,
        LocalUnsavedPrivateChats provides unsavedPrivateChats,
        LocalSelfChatIdentity provides selfChatIdentity,
        LocalContactsByJid provides contactsByJid,
        LocalLidToPn provides lidToPnMap
    ) {
    Scaffold(
        containerColor = effectiveAppSurface,
        topBar = {
            val motionScheme = MaterialTheme.motionScheme
            Column(modifier = Modifier.background(if (homeWallpaperOn) Color.Transparent else colors.appSurface)) {
                val selectionTabActive = chromeTab in listOf(0, 1, 2, 4, 6)
                val topBarState = when {
                    settingsScreenOpen -> 4
                    selectionTabActive && chatSelectionState.multiSelectedJids.isNotEmpty() -> 2
                    selectionTabActive && liveSingleSelectedChat != null -> 1
                    archivedScreenOpen -> 3
                    else -> 0
                }
                AnimatedContent(
                    targetState = topBarState,
                    transitionSpec = {
                        (fadeIn(motionScheme.fastEffectsSpec()) + slideInVertically(motionScheme.fastSpatialSpec()) { -it / 4 }) togetherWith
                            (fadeOut(motionScheme.fastEffectsSpec()) + slideOutVertically(motionScheme.fastSpatialSpec()) { -it / 4 })
                    },
                    contentKey = { it },
                    label = "home_topbar_mode"
                ) { barState ->
                when (barState) {
                4 -> {
                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = { settingsScreenOpen = false },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.full_screen_status_viewer_back),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.nav_settings),
                                fontSize = WuppTextSize.Headline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    )
                }
                3 -> {
                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = { viewModel.closeArchivedScreen() },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.full_screen_status_viewer_back),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (archivedScreenGroupFilter == true) {
                                    stringResource(R.string.home_archived_groups)
                                } else {
                                    stringResource(R.string.home_archived_chats)
                                },
                                fontSize = WuppTextSize.Headline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    )
                }
                2 -> {
                    val selCount = chatSelectionState.multiSelectedJids.size
                    val allPinned = selectedChats.isNotEmpty() && selectedChats.all { it.isPinned }
                    val allMuted = selectedChats.isNotEmpty() && selectedChats.all { it.isMuted }
                    val allArchived = selectedChats.isNotEmpty() && selectedChats.all { it.isArchived }
                    val allFavorite = selectedChats.isNotEmpty() && selectedChats.all { it.isFavorite }
                    val anyUnread = selectedChats.any { it.unreadCount > 0 }
                    val targetJids = chatSelectionState.multiSelectedJids.toList()

                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = {
                                    chatSelectionState = ChatSelectionState()
                                    selectionOverflowExpanded = false
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.chat_clear_selection),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = appString(R.string.chat_selected, selCount),
                                fontSize = WuppTextSize.TitleLarge,
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        },
                        trailing = {
                            IconButton(
                                onClick = {
                                    viewModel.pinChats(targetJids, !allPinned)
                                    chatSelectionState = ChatSelectionState()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = if (allPinned) appString(R.string.unpin_message) else appString(R.string.pin_message),
                                    tint = if (allPinned) colors.brightGreen else colors.textPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    viewModel.muteChats(targetJids, !allMuted)
                                    chatSelectionState = ChatSelectionState()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (allMuted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff,
                                    contentDescription = if (allMuted) appString(R.string.chat_action_unmute) else appString(R.string.chat_action_mute),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    archiveWithUndo(targetJids.toList(), !allArchived)
                                    chatSelectionState = ChatSelectionState()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (allArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                    contentDescription = if (allArchived) appString(R.string.home_unarchive) else appString(R.string.home_archive),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = { pendingDeleteJids = targetJids },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = appString(R.string.home_delete_locally),
                                    tint = colors.antiDeleteRed,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { selectionOverflowExpanded = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = appString(R.string.home_more_actions),
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = selectionOverflowExpanded,
                                    onDismissRequest = { selectionOverflowExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(if (anyUnread) appString(R.string.chat_peek_mark_read) else appString(R.string.chat_peek_mark_unread)) },
                                        onClick = {
                                            selectionOverflowExpanded = false
                                            viewModel.setChatsUnreadLocal(targetJids, !anyUnread)
                                            chatSelectionState = ChatSelectionState()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (allFavorite) appString(R.string.chat_peek_remove_favorite) else appString(R.string.chat_peek_add_favorite)) },
                                        onClick = {
                                            selectionOverflowExpanded = false
                                            viewModel.favoriteChats(targetJids, !allFavorite)
                                            chatSelectionState = ChatSelectionState()
                                        }
                                    )
                                    if (selectedChats.size == 1) {
                                        val only = selectedChats.first()
                                        DropdownMenuItem(
                                            text = { Text(if (only.jid.endsWith("@newsletter", ignoreCase = true)) appString(R.string.home_channel_info) else appString(R.string.home_view_contact)) },
                                            onClick = {
                                                selectionOverflowExpanded = false
                                                chatSelectionState = ChatSelectionState()
                                                if (only.jid.endsWith("@newsletter", ignoreCase = true)) {
                                                    onOpenContactInfo(only.jid)
                                                } else {
                                                    quickContactTarget = only
                                                }
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_select_all)) },
                                        onClick = {
                                            selectionOverflowExpanded = false
                                            val allVisible = when (chromeTab) {
                                                1, 6 -> channels
                                                4 -> groupsChats
                                                2 -> allChats.filter { it.isGroup && !it.isCommunityParent }
                                                else -> chats
                                            }
                                            chatSelectionState = when {
                                                allVisible.size > 1 -> ChatSelectionState(
                                                    singleTarget = null,
                                                    multiSelectedJids = allVisible.map { it.jid }.toSet()
                                                )
                                                allVisible.size == 1 -> ChatSelectionState(singleTarget = allVisible.first())
                                                else -> ChatSelectionState()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
                1 -> {
                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = {
                                    chatSelectionState = ChatSelectionState()
                                    selectionOverflowExpanded = false
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.chat_clear_selection),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.ui_chat_1_selected),
                                fontSize = WuppTextSize.Headline,
                                fontWeight = FontWeight.Normal,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    )
                }
                else -> {
                val iosCircleBg = if (colors.isDark) Color(0xFF1F2024) else Color(0xFFEBEBF0)
                val showTopBarNewChat = homeAppearance.newChatButtonStyle == HomeNewChatStyle.TOP_BAR_ONLY ||
                    homeAppearance.newChatButtonStyle == HomeNewChatStyle.BOTH
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (homeWallpaperOn) Color.Transparent else effectiveAppSurface)
                        .statusBarsPadding()
                        .padding(
                            horizontal = 16.dp,
                            vertical = if (homeAppearance.layoutPreset == HomeLayoutPreset.COMPACT) 4.dp else 6.dp
                        )
                ) {
                    // Row 1: iOS circular utility bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        // Left circular control
                        Box(modifier = Modifier.align(Alignment.CenterStart)) {
                            if (chromeTab == 3) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(iosCircleBg)
                                        .clickable { showThemePickerDialog = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Palette,
                                        contentDescription = appString(R.string.theme_picker_theme),
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(iosCircleBg)
                                        .clickable { overflowExpanded = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreHoriz,
                                        contentDescription = appString(R.string.home_menu),
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_appearance_new_chat)) },
                                        leadingIcon = { Icon(Icons.Rounded.ChatBubbleOutline, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showQuickContactPicker = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_linked_devices)) },
                                        leadingIcon = { Icon(Icons.Rounded.QrCode2, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showPairingDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_switch_account)) },
                                        leadingIcon = { Icon(Icons.Rounded.ManageAccounts, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showAccountSwitcherSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_starred_messages)) },
                                        leadingIcon = { Icon(Icons.Rounded.StarOutline, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            viewModel.selectFilter(HomeFilterChip.FAVORITES)
                                            onSelectTab(0)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(R.string.home_archived_chats))
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            viewModel.openArchivedScreen(
                                                groupFilter = when (chromeTab) {
                                                    0 -> false
                                                    4 -> true
                                                    else -> null
                                                }
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.nav_settings)) },
                                        leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            if (3 in activeTabOrder) {
                                                onSelectTab(3)
                                            } else {
                                                chatSelectionState = ChatSelectionState()
                                                settingsScreenOpen = true
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_check_for_updates)) },
                                        leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            viewModel.checkForUpdates(silent = false)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_report_bug_feedback)) },
                                        leadingIcon = { Icon(Icons.Rounded.BugReport, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            activeFeedbackType = GitHubFeedbackType.BUG
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(appString(R.string.home_home_appearance, homeAppearance.layoutPreset.label)) },
                                        leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showHomeAppearanceSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(appString(R.string.home_theme, stealth.themeMode.label)) },
                                        leadingIcon = { Icon(Icons.Rounded.Palette, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showThemePickerDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_message_history)) },
                                        leadingIcon = { Icon(Icons.Rounded.History, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            messageHistoryChatFilter = null
                                            showMessageHistorySheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.multi_send_title)) },
                                        leadingIcon = { Icon(Icons.Rounded.Campaign, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showMultiSendComposer = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_chat_scheduled_messages)) },
                                        leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showScheduledSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_media_vault)) },
                                        leadingIcon = { Icon(Icons.Rounded.Shield, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showMediaVaultSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ui_home_sticker_studio)) },
                                        leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showStickerStudioDialog = true
                                        }
                                    )
                                }
                            }
                        }


                        // Right circular controls
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when (chromeTab) {
                                0, 4 -> {
                                    if (stealth.metaAiButtonPlace == StealthMatrixManager.META_AI_BUTTON_TOP && bridgeStatus.isLoggedIn) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(iosCircleBg)
                                                .clickable(onClick = openMetaAi),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = appString(R.string.home_meta_ai_button),
                                                tint = colors.textPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (!stealth.hideHomeCameraShortcut) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(iosCircleBg)
                                                .clickable(onClick = openCameraToChat),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_camera_reply),
                                                contentDescription = appString(R.string.chat_camera),
                                                tint = colors.textPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (showTopBarNewChat) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(homeAccent)
                                                .combinedClickable(
                                                    onClick = { showQuickContactPicker = true },
                                                    onLongClick = openLockedChatsFromNewChat,
                                                    onLongClickLabel = appString(R.string.home_open_locked_chats)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = appString(R.string.home_new_chat),
                                                tint = homeAccent.contrastingContentColor(),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                                5 -> {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(iosCircleBg)
                                            .clickable { showQuickContactPicker = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = appString(R.string.home_new_call),
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                                3 -> {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(iosCircleBg)
                                            .clickable { showAccountSwitcherSheet = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = appString(R.string.ui_home_switch_account),
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(iosCircleBg)
                                            .clickable { editProfileRequestNonce++ },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = appString(R.string.home_edit_profile),
                                            tint = colors.textPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Row 2: Section title — large editorial for iOS-inspired, sleek branded bar for Classic, slim for Compact.
                    // Every tab has this row, Settings too, so the bar keeps one height while swiping.
                    // Settings used to drop it, and the height change shoved the whole page up or down.
                    Spacer(modifier = Modifier.height(if (homeAppearance.layoutPreset == HomeLayoutPreset.COMPACT) 2.dp else 6.dp))
                    AnimatedContent(
                        targetState = chromeTab,
                        transitionSpec = {
                            fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS, delayMs = WuppMotion.INSTANT_MS)) togetherWith
                                fadeOut(WuppMotion.fade(WuppMotion.SHORT_MS)) using
                                androidx.compose.animation.SizeTransform(clip = false)
                        },
                        contentAlignment = Alignment.CenterStart,
                        label = "home_tab_title"
                    ) { titleTab ->
                        val titleText = when (titleTab) {
                            0 -> if (homeAppearance.layoutPreset == HomeLayoutPreset.CLASSIC) "Wupp" else stringResource(R.string.nav_chats)
                            4 -> stringResource(R.string.nav_groups)
                            1 -> stringResource(R.string.nav_updates)
                            6 -> stringResource(R.string.nav_channels)
                            2 -> stringResource(R.string.nav_communities)
                            3 -> stringResource(R.string.nav_settings)
                            else -> stringResource(R.string.nav_calls)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (homeAppearance.layoutPreset == HomeLayoutPreset.CLASSIC) {
                                WuppBrandMark(accent = homeAccent, size = 26.dp)
                            }
                            Text(
                                text = titleText,
                                color = colors.textPrimary,
                                fontSize = when (homeAppearance.layoutPreset) {
                                    HomeLayoutPreset.IOS_INSPIRED -> 32.sp
                                    HomeLayoutPreset.CLASSIC -> 24.sp
                                    HomeLayoutPreset.COMPACT -> 21.sp
                                    HomeLayoutPreset.AIRY -> 28.sp
                                    HomeLayoutPreset.CARDS -> 26.sp
                                    HomeLayoutPreset.EDITORIAL -> 34.sp
                                },
                                fontWeight = when (homeAppearance.layoutPreset) {
                                    HomeLayoutPreset.AIRY -> FontWeight.Light
                                    HomeLayoutPreset.EDITORIAL -> FontWeight.Black
                                    else -> FontWeight.ExtraBold
                                },
                                fontFamily = if (homeAppearance.layoutPreset == HomeLayoutPreset.EDITORIAL) {
                                    androidx.compose.ui.text.font.FontFamily.Serif
                                } else {
                                    null
                                },
                                letterSpacing = tightLetterSpacing(titleText, (-0.5).sp),
                                maxLines = 1
                            )
                            if (titleTab == 0) {
                                val badge = resolveTopBarConnectionBadge(
                                    connectionState = bridgeStatus.connectionState,
                                    offlineMode = stealth.offlineMode
                                )
                                val statusColor by animateColorAsState(
                                    targetValue = when (badge.tone) {
                                        TopBarStatusTone.LIVE -> colors.brightGreen
                                        TopBarStatusTone.SYNCING -> colors.warningAmber
                                        TopBarStatusTone.OFFLINE -> WuppFixedColors.Danger
                                        TopBarStatusTone.IDLE -> colors.textSecondary.copy(alpha = 0.55f)
                                    },
                                    animationSpec = motionScheme.fastEffectsSpec(),
                                    label = "top_bar_status_dot"
                                )
                                val showBadge = !stealth.hideStealthStatusBadges ||
                                    badge.tone == TopBarStatusTone.OFFLINE
                                if (showBadge) {
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(statusColor.copy(alpha = 0.14f))
                                            .then(
                                                if (bridgeStatus.isLoggedIn) {
                                                    Modifier.clickable { viewModel.toggleOfflineMode() }
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (badge.tone == TopBarStatusTone.OFFLINE) {
                                            Icon(
                                                imageVector = Icons.Rounded.Flight,
                                                contentDescription = appString(R.string.home_offline_mode),
                                                tint = statusColor,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.5.dp)
                                                    .clip(CircleShape)
                                                    .background(statusColor)
                                            )
                                        }
                                        Text(
                                            text = badge.label,
                                            color = statusColor,
                                            fontSize = WuppTextSize.Caption,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 12.sp
                                        )
                                    }
                                }
                                // #315: one tap flips between the saved Ghost and Visible profiles.
                                if (stealth.ghostProfilesEnabled && bridgeStatus.isLoggedIn) {
                                    val visibleLive = stealth.ghostProfileVisibleActive
                                    val chipTint = if (visibleLive) colors.brightGreen else colors.textSecondary
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(chipTint.copy(alpha = 0.14f))
                                            .clickable { viewModel.switchGhostProfile() }
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = WuppGlyphs.Ghost,
                                            contentDescription = appString(R.string.ghost_profiles_title),
                                            tint = chipTint,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = if (visibleLive) appString(R.string.ghost_profile_visible) else appString(R.string.ghost_profile_ghost),
                                            color = chipTint,
                                            fontSize = WuppTextSize.Caption,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 12.sp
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
            }
        },
        floatingActionButton = {
            val showFab = (chromeTab == 0 || chromeTab == 4) &&
                !archivedScreenOpen &&
                !settingsScreenOpen &&
                !chatSelectionState.hasAnySelection &&
                (homeAppearance.newChatButtonStyle == HomeNewChatStyle.FLOATING_CIRCLE ||
                    homeAppearance.newChatButtonStyle == HomeNewChatStyle.EXTENDED_PILL ||
                    homeAppearance.newChatButtonStyle == HomeNewChatStyle.BOTH)
            if (showFab) {
                val newChatFabInteraction = remember { MutableInteractionSource() }
                val onNewChatFabClick = rememberFabClickWithLongPress(
                    interactionSource = newChatFabInteraction,
                    onLongPress = openLockedChatsFromNewChat,
                    onClick = { showQuickContactPicker = true }
                )
                if (homeAppearance.newChatButtonStyle == HomeNewChatStyle.EXTENDED_PILL) {
                    ExtendedFloatingActionButton(
                        onClick = onNewChatFabClick,
                        interactionSource = newChatFabInteraction,
                        containerColor = homeAccent,
                        contentColor = homeAccent.contrastingContentColor(),
                        shape = RoundedCornerShape(WuppRadius.XLarge),
                        icon = { Icon(Icons.Rounded.Edit, contentDescription = appString(R.string.ui_home_appearance_new_chat)) },
                        text = { Text(stringResource(R.string.ui_home_appearance_new_chat), fontWeight = FontWeight.SemiBold) }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // #560: Meta AI above New chat, like WhatsApp (the place is picked in Settings).
                        if (stealth.metaAiButtonPlace == StealthMatrixManager.META_AI_BUTTON_FAB && bridgeStatus.isLoggedIn) {
                            androidx.compose.material3.SmallFloatingActionButton(
                                onClick = openMetaAi,
                                containerColor = colors.elevatedBar,
                                contentColor = colors.textPrimary,
                                shape = CircleShape
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = appString(R.string.home_meta_ai_button),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        // #384: a separate camera button above New chat (hidden with the camera shortcut setting).
                        if (!stealth.hideHomeCameraShortcut && bridgeStatus.isLoggedIn) {
                            androidx.compose.material3.SmallFloatingActionButton(
                                onClick = { openCameraToChat() },
                                containerColor = colors.elevatedBar,
                                contentColor = colors.textPrimary,
                                shape = RoundedCornerShape(WuppRadius.Large)
                            ) {
                                Icon(
                                    imageVector = WuppGlyphs.AttachCamera,
                                    contentDescription = appString(R.string.chat_camera),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        FloatingActionButton(
                            onClick = onNewChatFabClick,
                            interactionSource = newChatFabInteraction,
                            containerColor = homeAccent,
                            contentColor = homeAccent.contrastingContentColor(),
                            shape = RoundedCornerShape(WuppRadius.XLarge)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = appString(R.string.ui_home_appearance_new_chat))
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(archiveSnackbar) },
        bottomBar = {
            if (!archivedScreenOpen && !settingsScreenOpen) WuppGlassNavBar(
                currentTab = chromeTab,
                unreadChatsCount = unreadChatsCount,
                onSelectTab = onSelectTab,
                backdropState = backdropState,
                classicMode = stealth.classicFlatLook || homeAppearance.navBarStyle == HomeNavStyle.DOCKED_BAR,
                showLabels = homeAppearance.showNavLabels && homeAppearance.navBarStyle != HomeNavStyle.COMPACT_ICONS,
                compactIcons = homeAppearance.navBarStyle == HomeNavStyle.COMPACT_ICONS,
                hiddenNavTabs = homeAppearance.hiddenNavTabs,
                navTabOrder = homeAppearance.navTabOrder,
                onMoveTab = { tabId, step ->
                    HomeAppearanceManager.update { cfg ->
                        cfg.copy(navTabOrder = moveNavTab(cfg.navTabOrder, activeTabOrder, tabId, step))
                    }
                },
                onHideTab = { tabId ->
                    setNavTabVisible(tabId, visible = false) { split ->
                        viewModel.updateGlobalStealth { c -> c.copy(separateGroupsAndChats = split) }
                    }
                },
                onEditTabs = { showNavBarEditor = true },
                separateGroupsAndChats = stealth.separateGroupsAndChats,
                unreadGroupsCount = unreadGroupsCount,
                separateChannelsTab = showChannelsTab,
                chatsLabel = stringResource(R.string.nav_chats),
                groupsLabel = stringResource(R.string.nav_groups),
                updatesLabel = stringResource(R.string.nav_updates),
                channelsLabel = stringResource(R.string.nav_channels),
                communitiesLabel = stringResource(R.string.nav_communities),
                callsLabel = stringResource(R.string.nav_calls),
                youLabel = stringResource(R.string.nav_you),
                livePagerPosition = livePagerPosition,
                pagerTabOrder = activeTabOrder,
                reducedMotion = isReducedMotion
            )
        }
    ) { innerPadding ->
        val contentBottomPad = innerPadding.calculateBottomPadding() + 14.dp
        val mergedChatsByJid = remember(allChats, chats, groupsChats, allArchivedThreads) {
            (allChats + chats + groupsChats + allArchivedThreads).associateBy { it.jid }
        }
        val toggleSelection: (ChatEntity) -> Unit = { chat ->
            chatSelectionState = applyChatTapInSelection(
                state = chatSelectionState,
                target = chat,
                allChatsByJid = mergedChatsByJid
            )
            selectionOverflowExpanded = false
        }
        val handleLongClick: (ChatEntity) -> Unit = { chat ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            when (resolveChatLongPressBehavior(stealth.chatPreviewOnLongPress, chatSelectionState.hasAnySelection)) {
                ChatLongPressBehavior.PREVIEW -> peekChatTarget = chat
                ChatLongPressBehavior.SELECT -> {
                    chatSelectionState = applyChatLongPress(
                        state = chatSelectionState,
                        target = chat,
                        allChatsByJid = mergedChatsByJid
                    )
                }
            }
            selectionOverflowExpanded = false
        }
        val handleAvatarClick: (ChatEntity) -> Unit = { chat ->
            if (chatSelectionState.hasAnySelection) toggleSelection(chat) else quickContactTarget = chat
        }
        val handleChatClick: (ChatEntity) -> Unit = { chat ->
            if (chatSelectionState.hasAnySelection) {
                toggleSelection(chat)
            } else {
                // Names start loading while the chat slides in, not after it has opened.
                viewModel.prewarmChatNames(chat.jid)
                onOpenChat(chat.jid)
            }
        }
        val revealIfLockedFilter: (HomeFilterChip) -> Unit = { chip ->
            if (chip == HomeFilterChip.LOCKED &&
                appLockConfig.hideLockedChatsBehindLock &&
                !lockedChatsRevealed
            ) {
                requestRevealLockedChats()
            }
        }
        // Same Settings page for the You tab and for the stand-alone screen used while that tab is hidden.
        val settingsPage: @Composable (isActive: Boolean) -> Unit = { isActive ->
            ToolsVaultTab(
                viewModel = viewModel,
                listState = toolsListState,
                bottomPadding = contentBottomPad,
                savedHistoryCount = (deletedHistory.asSequence().map { it.id } + editedHistory.asSequence().map { it.id }).toSet().size,
                customStickerCount = customStickers.size,
                editProfileRequestNonce = editProfileRequestNonce,
                isTabActive = isActive,
                highlightTelegramInSettings = highlightTelegramInSettings,
                onTelegramHighlightConsumed = onTelegramSettingsHighlightConsumed,
                onOpenStarredChats = {
                    settingsScreenOpen = false
                    viewModel.selectFilter(HomeFilterChip.FAVORITES)
                    onSelectTab(0)
                },
                onOpenMessageHistory = {
                    messageHistoryChatFilter = null
                    showMessageHistorySheet = true
                },
                onOpenMediaVault = { showMediaVaultSheet = true },
                onOpenStickerStudio = { showStickerStudioDialog = true },
                onOpenContactQr = {
                    contactQrInitialTab = 0
                    showContactQrSheet = true
                },
                onOpenNavBarEditor = { showNavBarEditor = true },
                onOpenFeedback = { activeFeedbackType = it }
            )
        }

        // The background and wallpaper fill the whole screen, under the top bar as well;
        // only the content below starts under the bar (#461).
        val contentTopPad = innerPadding.calculateTopPadding()
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (!stealth.classicFlatLook) Modifier.wuppBackdropSource(backdropState) else Modifier)
                    .then(
                        if (useSurfaceGradient) Modifier.background(surfaceGradientBrush)
                        else Modifier.background(effectiveAppSurface)
                    )
            ) {
                // Optional picture behind the lists, darkened and blurred to taste (#388).
                if (homeWallpaperOn) {
                    HomeWallpaperLayer(stealth.homeWallpaperUri, stealth.homeWallpaperDim, stealth.homeWallpaperBlur)
                }
                val tabOrder = activeTabOrder
                val pagerState = homePagerState
                val latestTabOrder by rememberUpdatedState(tabOrder)
                val latestCurrentTab by rememberUpdatedState(currentTab)
                val latestOnSelectTab by rememberUpdatedState(onSelectTab)

                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.settledPage }
                        .distinctUntilChanged()
                        .drop(1)
                        .collect { settled ->
                            val resolvedTab = resolveTabIdForPagerIndex(latestTabOrder, settled)
                            if (resolvedTab != latestCurrentTab) {
                                latestOnSelectTab(resolvedTab)
                            }
                        }
                }

                var lastSyncedTabOrder by remember { mutableStateOf(tabOrder) }
                val tabTapReveal = remember { Animatable(1f) }
                LaunchedEffect(pagerState.isScrollInProgress) {
                    if (pagerState.isScrollInProgress && tabTapReveal.value < 1f) {
                        tabTapReveal.snapTo(1f)
                    }
                }
                LaunchedEffect(currentTab, tabOrder) {
                    val targetPage = resolvePagerIndexForTab(tabOrder, currentTab)
                    // A reorder or hidden tab moves the open page; jump there instead of sliding past other tabs.
                    val orderChanged = lastSyncedTabOrder != tabOrder
                    lastSyncedTabOrder = tabOrder
                    if (pagerState.currentPage != targetPage && pagerState.targetPage != targetPage) {
                        pagerState.scrollToPage(targetPage)
                        if (!orderChanged) {
                            // Part C3 N4: bottom tab tap crossfades with a tiny 8 dp vertical rise
                            // instead of sweeping horizontally across unrelated middle tabs.
                            tabTapReveal.snapTo(0f)
                            tabTapReveal.animateTo(
                                targetValue = 1f,
                                animationSpec = if (isReducedMotion) {
                                    WuppMotion.fade(WuppMotion.REDUCED_FADE_MS)
                                } else {
                                    WuppMotion.enter(WuppMotion.MEDIUM_MS)
                                }
                            )
                        }
                    }
                }

                Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                    ActiveCallFloatingBar()
                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        userScrollEnabled = !chatSelectionState.hasAnySelection && peekChat == null &&
                            !archivedScreenOpen && !settingsScreenOpen,
                        key = { pageIndex -> resolveTabIdForPagerIndex(tabOrder, pageIndex) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = tabTapReveal.value
                                val shiftPx = WuppMotion.TAB_SWITCH_SHIFT.toPx()
                                alpha = p
                                translationY = WuppMotion.tabSwitchOffsetPx(p, shiftPx, isReducedMotion)
                            }
                    ) { pageIndex ->
                        when (resolveTabIdForPagerIndex(tabOrder, pageIndex)) {
                            0, 4 -> {
                                val tabIndex = resolveTabIdForPagerIndex(tabOrder, pageIndex)
                                val isGroupsTab = tabIndex == 4 && stealth.separateGroupsAndChats
                                val tabGroupFilterMode: Boolean? = when {
                                    isGroupsTab -> true
                                    stealth.separateGroupsAndChats -> false
                                    else -> null
                                }
                                ChatsTabContent(
                                    chats = if (isGroupsTab) groupsChats else chats,
                                    allChats = allChats,
                                    selectedChip = if (isGroupsTab) selectedGroupsChip else selectedChip,
                                    unreadChipCount = if (isGroupsTab) unreadGroupsCount else unreadChatsCount,
                                    ftsHits = ftsHits,
                                    searchQuery = searchQuery,
                                    listState = if (isGroupsTab) groupsListState else chatsListState,
                                    searchContactMatches = if (isGroupsTab || searchQuery.isBlank()) emptyList() else remember(allContacts, allChats, searchQuery) {
                                        com.wa.beastclient.ui.searchContactsWithoutChat(allContacts, allChats.mapTo(HashSet()) { it.jid }, searchQuery)
                                    },
                                    selectedChatJids = chatSelectionState.multiSelectedJids,
                                    singleSelectedChatJid = liveSingleSelectedChat?.jid,
                                    onRowBoundsChanged = recordRowBounds,
                                    onDismissSelection = { chatSelectionState = ChatSelectionState() },
                                    bottomPadding = contentBottomPad,
                                    archivedCount = archivedThreadsFor(allArchivedThreads, tabGroupFilterMode).size,
                                    archivedUnreadCount = archivedThreadsFor(allArchivedThreads, tabGroupFilterMode).count { it.unreadCount > 0 },
                                    hiddenLockedCount = hiddenLockedCount,
                                    hideLockedBehindLock = appLockConfig.hideLockedChatsBehindLock,
                                    hasSecretCode = appLockConfig.hasSecretCode,
                                    lockedChatsRevealed = lockedChatsRevealed,
                                    compactRows = stealth.compactChatRows,
                                    homeAppearance = homeAppearance,
                                    reducedMotion = isReducedMotion,
                                    showSeconds = showSeconds,
                                    hideStealthBadges = stealth.hideStealthStatusBadges,
                                    groupFilterMode = tabGroupFilterMode,
                                    chatLists = chatLists,
                                    selectedListId = if (isGroupsTab) selectedGroupsListId else selectedListId,
                                    onSelectList = { id -> viewModel.selectChatList(id, groupsTab = isGroupsTab) },
                                    onEditList = { list -> chatListEditor = list to isGroupsTab },
                                    onSearchChange = { viewModel.updateHomeSearch(it) },
                                    heartbeat = heartbeat,
                                    bridgeStatus = bridgeStatus,
                                    onSelectChip = { chip ->
                                        revealIfLockedFilter(chip)
                                        if (isGroupsTab) viewModel.selectGroupsFilter(chip) else viewModel.selectFilter(chip)
                                    },
                                    onOpenArchived = { viewModel.openArchivedScreen(groupFilter = tabGroupFilterMode) },
                                    onRequestRevealLockedChats = { requestRevealLockedChats() },
                                    onHideRevealedLockedChats = { viewModel.setLockedChatsRevealed(false) },
                                    onResetHeartbeat = { viewModel.recordPrimaryHeartbeatNow() },
                                    onSeedShowcase = { viewModel.seedShowcaseData() },
                                    onAvatarClick = handleAvatarClick,
                                    onChatClick = handleChatClick,
                                    onChatLongClick = handleLongClick
                                )
                            }

                            1 -> UpdatesStatusTab(
                                statuses = statuses,
                                channels = channels,
                                allChats = allChats,
                                allContacts = allContacts,
                                hiddenLockedJids = hiddenLockedJids,
                                preferPhonebookNames = stealth.preferPhonebookContactNames,
                                ownJid = bridgeStatus.ownJid,
                                searchQuery = searchQuery,
                                listState = updatesListState,
                                bottomPadding = contentBottomPad,
                                verticalStatusLayout = stealth.statusVerticalLayout,
                                hideChannels = stealth.hideChannels || showChannelsTab,
                                hideMutedStatuses = stealth.hideMutedStatuses,
                                mutedStatusJids = stealth.mutedStatusJids,
                                lidToPn = lidToPnMap,
                                showSeconds = showSeconds,
                                selectedChatJids = chatSelectionState.multiSelectedJids,
                                singleSelectedChatJid = liveSingleSelectedChat?.jid,
                                onRowBoundsChanged = recordRowBounds,
                                onChannelLongClick = handleLongClick,
                                onDismissSelection = { chatSelectionState = ChatSelectionState() },
                                onSearchChange = { viewModel.updateHomeSearch(it) },
                                onOpenStatus = { activeStatusViewer = it },
                                onToggleMuteStatusSender = { rawSenderJid, currentlyMuted ->
                                    val (byJid, byUser) = buildStatusChatLookup(allChats)
                                    val canonKey = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveCanonicalJid(
                                        rawSenderJid,
                                        lidToPn = lidToPnMap
                                    ).ifBlank { normalizeStatusSenderJid(rawSenderJid) }
                                    StealthMatrixManager.setStatusSenderMuted(canonKey, !currentlyMuted)
                                    StealthMatrixManager.setStatusSenderMuted(normalizeStatusSenderJid(rawSenderJid), !currentlyMuted)
                                    if (currentlyMuted) {
                                        val matchedChat = resolveStatusSenderChat(rawSenderJid, byJid, byUser, lidToPnMap)
                                        if (matchedChat?.isMuted == true) {
                                            viewModel.muteChats(listOf(matchedChat.jid), false)
                                        }
                                    }
                                },
                                onAddStatus = { mode -> statusComposerInitialMode = mode },
                                onOpenChannel = handleChatClick,
                                cardVideosAllowed = pagerState.currentPage == pageIndex &&
                                    !pagerState.isScrollInProgress &&
                                    activeStatusViewer == null &&
                                    statusComposerInitialMode == null &&
                                    peekChat == null &&
                                    !archivedScreenOpen &&
                                    !settingsScreenOpen &&
                                    !isReducedMotion
                            )

                            6 -> ChannelsTabContent(
                                channels = channels,
                                searchQuery = searchQuery,
                                listState = channelsListState,
                                bottomPadding = contentBottomPad,
                                selectedChatJids = chatSelectionState.multiSelectedJids,
                                singleSelectedChatJid = liveSingleSelectedChat?.jid,
                                onRowBoundsChanged = recordRowBounds,
                                onChannelLongClick = handleLongClick,
                                onDismissSelection = { chatSelectionState = ChatSelectionState() },
                                onOpenChannel = handleChatClick
                            )

                            2 -> CommunitiesTab(
                                allChats = allChats,
                                listState = communitiesListState,
                                bottomPadding = contentBottomPad,
                                selectedChatJids = chatSelectionState.multiSelectedJids,
                                singleSelectedChatJid = liveSingleSelectedChat?.jid,
                                onRowBoundsChanged = recordRowBounds,
                                onGroupLongClick = handleLongClick,
                                onDismissSelection = { chatSelectionState = ChatSelectionState() },
                                onOpenGroup = handleChatClick
                            )

                            5 -> CallsTab(
                                ownJid = bridgeStatus.ownJid,
                                stealth = stealth,
                                callLogs = callLogs,
                                allChats = allChats,
                                allContacts = allContacts,
                                hiddenLockedJids = hiddenLockedJids,
                                searchQuery = searchQuery,
                                onSearchChange = { viewModel.updateHomeSearch(it) },
                                listState = callsListState,
                                bottomPadding = contentBottomPad,
                                showSeconds = showSeconds,
                                onOpenChat = onOpenChat,
                                onStartCall = launchHomeCall,
                                onNewCallClick = { showQuickContactPicker = true },
                                onOpenCallingSettings = { showHomeCallingSetupDialog = true }
                            )

                            else -> settingsPage(pagerState.settledPage == pageIndex)
                        }
                    }
                }
            }

            // These screens cover the tabs, so with a Home wallpaper they draw it again themselves,
            // full height and lined up with the one behind, instead of a plain dark fill (#507).
            val overlayBackdrop: @Composable BoxScope.() -> Unit = {
                Box(
                    Modifier
                        .matchParentSize()
                        .then(
                            if (useSurfaceGradient) Modifier.background(surfaceGradientBrush)
                            else Modifier.background(effectiveAppSurface)
                        )
                )
                if (homeWallpaperOn) {
                    HomeWallpaperLayer(stealth.homeWallpaperUri, stealth.homeWallpaperDim, stealth.homeWallpaperBlur)
                }
            }

            AnimatedVisibility(
                visible = settingsScreenOpen,
                enter = if (isReducedMotion) fadeIn() else slideInHorizontally { it } + fadeIn(),
                exit = if (isReducedMotion) fadeOut() else slideOutHorizontally { it } + fadeOut()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    overlayBackdrop()
                    Box(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                        settingsPage(true)
                    }
                }
            }

            AnimatedVisibility(
                visible = archivedScreenOpen,
                enter = if (isReducedMotion) fadeIn() else slideInHorizontally { it } + fadeIn(),
                exit = if (isReducedMotion) fadeOut() else slideOutHorizontally { it } + fadeOut()
            ) {
              Box(modifier = Modifier.fillMaxSize()) {
                overlayBackdrop()
                Box(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                ArchivedChatsContent(
                    chats = archivedChats,
                    emptyText = if (archivedScreenGroupFilter == true) {
                        stringResource(R.string.home_archived_groups_empty)
                    } else {
                        stringResource(R.string.home_archived_empty)
                    },
                    selectedChatJids = chatSelectionState.multiSelectedJids,
                    singleSelectedChatJid = liveSingleSelectedChat?.jid,
                    compactRows = stealth.compactChatRows,
                    homeAppearance = homeAppearance,
                    reducedMotion = isReducedMotion,
                    showSeconds = showSeconds,
                    hideStealthBadges = stealth.hideStealthStatusBadges,
                    background = Color.Transparent,
                    bottomPadding = contentBottomPad,
                    onRowBoundsChanged = recordRowBounds,
                    onAvatarClick = handleAvatarClick,
                    onChatClick = handleChatClick,
                    onChatLongClick = handleLongClick
                )
                }
              }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = contentTopPad)
                    .onGloballyPositioned { coords ->
                        overlayOriginInRoot = coords.positionInRoot()
                        overlaySizePx = coords.size
                    }
            ) {
                val activeSingle = if (currentTab in listOf(0, 1, 2, 4, 6) && chatSelectionState.multiSelectedJids.isEmpty()) {
                    liveSingleSelectedChat
                } else {
                    null
                }
                SideEffect {
                    val jid = activeSingle?.jid
                    if (activeRowJid.value != jid) {
                        activeRowJid.value = jid
                        activeRowBounds.value = jid?.let { rowBoundsInRoot[it] }
                    }
                }
                FloatingChatSelectionMenuOverlay(
                    targetChat = activeSingle,
                    rowBoundsInRoot = activeSingle?.let { active ->
                        activeRowBounds.value.takeIf { activeRowJid.value == active.jid } ?: rowBoundsInRoot[active.jid]
                    },
                    overlayOriginInRoot = overlayOriginInRoot,
                    overlaySizePx = overlaySizePx,
                    backdropState = backdropState,
                    classicMode = stealth.classicFlatLook,
                    onDismiss = { chatSelectionState = ChatSelectionState() },
                    onTogglePin = { viewModel.togglePinChat(it) },
                    onToggleMute = { viewModel.muteChats(listOf(it.jid), !it.isMuted) },
                    onToggleUnread = { viewModel.setChatsUnreadLocal(listOf(it.jid), it.unreadCount == 0) },
                    onToggleArchive = { archiveWithUndo(listOf(it.jid), !it.isArchived) },
                    onToggleFavorite = { viewModel.toggleFavoriteChat(it) },
                    onQuickControls = { quickControlsChatTarget = it },
                    onOpenInfo = {
                        if (it.jid.endsWith("@newsletter", ignoreCase = true)) {
                            onOpenContactInfo(it.jid)
                        } else {
                            quickContactTarget = it
                        }
                    },
                    onDeleteChat = { pendingDeleteJids = listOf(it.jid) }
                )
            }
        }
    }
    }

    quickContactChat?.let { target ->
        val cachedBio = remember(target.jid, target.aboutText, allContacts) {
            target.aboutText.takeIf { it.isNotBlank() }
                ?: allContacts.firstOrNull { it.jid == target.jid }?.aboutText.orEmpty()
        }
        QuickContactDialog(
            chat = target,
            aboutOverride = if (stealth.alwaysShowContactBio) cachedBio else "",
            onDismiss = { quickContactTarget = null },
            onOpenChat = { onOpenChat(target.jid) },
            onOpenInfo = {
                val jid = target.jid
                quickContactTarget = null
                onOpenContactInfo(jid)
            },
            onAudioCall = {
                val safeTitle = target.name.ifBlank { target.jid.substringBefore("@") }
                quickContactTarget = null
                launchHomeCall(target.jid, safeTitle, target.avatarPath, false)
            },
            onVideoCall = {
                val safeTitle = target.name.ifBlank { target.jid.substringBefore("@") }
                quickContactTarget = null
                launchHomeCall(target.jid, safeTitle, target.avatarPath, true)
            },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(target.jid) },
            onSaveAvatar = {
                val safeName = target.name.ifBlank { target.jid.substringBefore("@") }
                viewModel.exportMediaToGallery(target.avatarPath, "${safeName}_avatar.jpg", "image/jpeg")
            }
        )
    }

    if (showHomeAppearanceSheet) {
        HomeAppearanceSheet(onDismiss = { showHomeAppearanceSheet = false })
    }

    if (showLockedChatsPinPrompt) {
        var pinAttempt by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf<String?>(null) }
        val wrongMsg = stringResource(R.string.applock_wrong_pin)
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showLockedChatsPinPrompt = false },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = stringResource(R.string.applock_prompt_title),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pinAttempt,
                        onValueChange = { raw ->
                            pinErr = null
                            val clean = raw.filter { it.isDigit() }.take(8)
                            pinAttempt = clean
                            if (clean.length >= 4 && AppLockManager.verifyCustomPin(clean)) {
                                viewModel.setLockedChatsRevealed(true)
                                showLockedChatsPinPrompt = false
                            }
                        },
                        label = { Text(stringResource(R.string.applock_pin_enter_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!pinErr.isNullOrBlank()) {
                        Text(pinErr.orEmpty(), color = colors.antiDeleteRed, fontSize = WuppTextSize.Label)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showLockedChatsPinPrompt = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (AppLockManager.verifyCustomPin(pinAttempt)) {
                            viewModel.setLockedChatsRevealed(true)
                            showLockedChatsPinPrompt = false
                        } else {
                            pinErr = wrongMsg
                            pinAttempt = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(stringResource(R.string.applock_unlock_button), color = colors.accentGreen.contrastingContentColor())
                }
            }
        )
    }

    if (showMultiSendComposer) {
        val lockedAnnounce by com.wa.beastclient.core.service.WaRealtimeService.announceLockedGroups.collectAsStateWithLifecycle()
        val hiddenLocked by viewModel.hiddenLockedJids.collectAsStateWithLifecycle()
        com.wa.beastclient.ui.components.MultiSendComposerDialog(
            allChats = remember(allChats, hiddenLocked) { allChats.filter { it.jid !in hiddenLocked } },
            announceLockedGroups = lockedAnnounce,
            colors = colors,
            onDismiss = { showMultiSendComposer = false },
            onSend = { targets, text -> viewModel.sendTextToMany(targets, text) }
        )
    }

    if (showPairingDialog) {
        LinkCompanionDialog(
            bridgeStatus = bridgeStatus,
            onDismiss = { showPairingDialog = false },
            onPairPhone = { digits, cb -> viewModel.pairWithPhoneNumber(digits, cb) },
            onReconnect = { viewModel.reconnectSocket() }
        )
    }

    if (showQuickContactPicker) {
        SelectContactPage(
            ownJid = bridgeStatus.ownJid,
            ownName = ownPushName,
            chats = allChats,
            contacts = allContacts,
            onDismiss = { showQuickContactPicker = false },
            onSelectChat = { jid ->
                showQuickContactPicker = false
                onOpenChat(jid)
            },
            onOpenLinkedDevices = {
                showQuickContactPicker = false
                showPairingDialog = true
            },
            onOpenQrScanner = {
                showQuickContactPicker = false
                contactQrInitialTab = 1
                showContactQrSheet = true
            },
            onFindUsername = { initial ->
                showQuickContactPicker = false
                usernameLookupQuery = initial
            }
        )
    }

    usernameLookupQuery?.let { initial ->
        com.wa.beastclient.ui.components.UsernameLookupDialog(
            initialQuery = initial,
            onLookup = { username, key -> viewModel.findByUsername(username, key) },
            onOpenChat = { jid ->
                usernameLookupQuery = null
                onOpenChat(jid)
            },
            onDismiss = { usernameLookupQuery = null }
        )
    }

    if (showHomeLogsViewer) {
        DiagnosticsLogsDialog(
            onDismiss = {
                AppLogManager.dismissCrashNotice(context)
                showHomeLogsViewer = false
            }
        )
    }

    if (showHomeCrashDialog) {
        AlertDialog(
            onDismissRequest = {
                AppLogManager.dismissCrashNotice(context)
                showHomeCrashDialog = false
            },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = stringResource(R.string.ui_home_crash_log_captured),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.ui_home_wupp_saved_a_crash_report),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppLogManager.dismissCrashNotice(context)
                        showHomeCrashDialog = false
                        showHomeLogsViewer = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brightGreen,
                        contentColor = colors.brightGreen.contrastingContentColor()
                    )
                ) {
                    Text(stringResource(R.string.ui_home_view_share_logs))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        AppLogManager.dismissCrashNotice(context)
                        showHomeCrashDialog = false
                    }
                ) {
                    Text(stringResource(R.string.ui_home_dismiss))
                }
            }
        )
    }

    if (showContactQrSheet) {
        val ownAvatarPath = remember(bridgeStatus.ownJid, allChats) {
            val ownUser = bridgeStatus.ownJid.substringBefore("@").substringBefore(":")
            allChats.firstOrNull { ch ->
                !ch.avatarPath.isNullOrBlank() &&
                    ownUser.isNotBlank() &&
                    ch.jid.substringBefore("@").substringBefore(":") == ownUser
            }?.avatarPath
        }
        val ownDisplayChat = remember(bridgeStatus.ownJid, allChats) {
            val ownUser = bridgeStatus.ownJid.substringBefore("@").substringBefore(":")
            allChats.firstOrNull { ch ->
                ownUser.isNotBlank() && ch.jid.substringBefore("@").substringBefore(":") == ownUser
            }
        }
        ContactQrCodeSheet(
            ownJid = bridgeStatus.ownJid,
            ownName = ownDisplayChat?.name.orEmpty(),
            ownPhone = "",
            ownAvatarPath = ownAvatarPath,
            colors = colors,
            initialTab = contactQrInitialTab,
            onDismiss = { showContactQrSheet = false },
            onStartChat = { jid ->
                showContactQrSheet = false
                onOpenChat(jid)
            }
        )
    }

    if (showThemePickerDialog) {
        ThemePickerDialog(
            selectedTheme = stealth.themeMode,
            onSelectTheme = { viewModel.setThemeMode(it) },
            extraContent = {
                com.wa.beastclient.ui.components.StyleStudioSection(
                    iconPack = stealth.iconPack,
                    onSelectIconPack = { viewModel.setIconPack(it) },
                    tickStyle = stealth.tickStyle,
                    onSelectTickStyle = { viewModel.setTickStyle(it) },
                    bubbleStyle = stealth.bubbleStyle,
                    onSelectBubbleStyle = { viewModel.setBubbleStyle(it) },
                    themeMode = stealth.themeMode
                )
            },
            onDismiss = { showThemePickerDialog = false },
            selectedAccent = stealth.accentColor,
            onSelectAccent = { viewModel.setAccentColor(it) },
            followSystemTheme = stealth.followSystemTheme,
            onToggleFollowSystemTheme = { viewModel.setFollowSystemTheme(it) },
            pureBlackOled = stealth.pureBlackOled,
            onTogglePureBlackOled = { viewModel.setPureBlackOled(it) },
            dynamicMaterialYou = stealth.dynamicMaterialYou,
            onToggleDynamicMaterialYou = { viewModel.setDynamicMaterialYou(it) },
            bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
            onBubbleCornerRadiusChange = { viewModel.setBubbleCornerRadiusDp(it) },
            bubbleTails = stealth.bubbleTails,
            onToggleBubbleTails = { viewModel.setBubbleTails(it) },
            bubbleTailOnTop = stealth.bubbleTailOnTop,
            onToggleBubbleTailOnTop = { on -> viewModel.updateGlobalStealth { c -> c.copy(bubbleTailOnTop = on) } },
            customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
            customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
            onCustomBubbleColorsChange = { outArgb, inArgb -> viewModel.setCustomBubbleColors(outArgb, inArgb) },
            selectedFontStyle = stealth.fontStyle,
            hasImportedFont = stealth.customFontPath.isNotBlank(),
            onSelectFontStyle = { viewModel.setFontStyle(it) },
            onImportCustomFontUri = { viewModel.importCustomFontFromUri(it) }
        )
    }

    if (showMessageHistorySheet) {
        LaunchedEffect(deletedHistory, editedHistory) {
            val histJids = (deletedHistory + editedHistory)
                .asSequence()
                .filter { !it.isFromMe }
                .map { it.senderJid }
                .filter { it.contains("@") }
                .distinct()
                .toList()
            if (histJids.isNotEmpty()) viewModel.resolveParticipantsLocally(histJids)
        }
        MessageHistorySheet(
            deletedMessages = deletedHistory,
            editedMessages = editedHistory,
            allEdits = allEditsHistory,
            chats = allChats,
            initialChatJid = messageHistoryChatFilter,
            onJumpToChat = { targetJid -> onOpenChat(targetJid) },
            onDeleteEntry = { viewModel.deleteMessageHistoryItem(it) },
            onClearAll = { scoped -> viewModel.clearAllMessageHistory(scoped) },
            onDismiss = {
                showMessageHistorySheet = false
                messageHistoryChatFilter = null
            },
            participantMeta = participantMeta,
            contacts = allContacts,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }

    chatListEditor?.let { (editing, fromGroupsTab) ->
        val tabGroupMode: Boolean? = when {
            fromGroupsTab && stealth.separateGroupsAndChats -> true
            stealth.separateGroupsAndChats -> false
            else -> null
        }
        val pickable = remember(allChats, tabGroupMode) {
            allChats.filter {
                !it.jid.endsWith("@newsletter") &&
                    !it.jid.endsWith("@broadcast") &&
                    !it.isCommunityParent &&
                    !it.isPhantomEmptyDm() &&
                    (tabGroupMode == null || it.isGroup == tabGroupMode)
            }
        }
        ChatListEditorSheet(
            existing = editing,
            chats = pickable,
            titleFor = { chatListTitle(it) },
            avatar = { chat ->
                ContactAvatar(
                    jid = chat.jid,
                    avatarPath = chat.avatarPath,
                    isGroup = chat.isGroup,
                    size = 40.dp,
                    hideAvatar = stealth.hidesDpsIn(chat.jid)
                )
            },
            onSave = { name, jids ->
                if (editing == null) {
                    viewModel.createChatList(name, jids, groupsTab = fromGroupsTab && stealth.separateGroupsAndChats)
                } else {
                    viewModel.updateChatList(editing.id, name, jids)
                }
                chatListEditor = null
            },
            onDelete = {
                editing?.let { viewModel.deleteChatList(it.id) }
                chatListEditor = null
            },
            onDismiss = { chatListEditor = null },
            onMuteAll = editing?.let { list ->
                { muted -> viewModel.muteChatList(list.chatJids, muted) }
            }
        )
    }

    if (showMediaVaultSheet) {
        val avatarFetchProgress by com.wa.beastclient.core.service.WaRealtimeService.avatarVaultFetchProgress.collectAsStateWithLifecycle()
        val vaultContacts = remember(allChats, allContacts, contactsByJid, lidToPnMap) {
            val byCanon = LinkedHashMap<String, String>()
            val chatsByCleanJid = allChats.associateBy { com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(it.jid) }
            allChats.filter { !it.isGroup && !it.jid.endsWith("@newsletter") && !it.jid.endsWith("@broadcast") }
                .forEach { ch ->
                    val canon = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveCanonicalJid(ch.jid, lidToPn = lidToPnMap)
                    val title = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
                        jid = canon,
                        explicitName = ch.name,
                        chatsByJid = chatsByCleanJid,
                        contactsByJid = contactsByJid,
                        lidToPn = lidToPnMap
                    )
                    if (canon.isNotBlank()) byCanon.putIfAbsent(canon, title)
                }
            allContacts.forEach { ct ->
                val canon = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveCanonicalJid(ct.jid, lidToPn = lidToPnMap)
                if (canon.isNotBlank() && !canon.endsWith("@g.us") && !canon.endsWith("@newsletter") && !canon.endsWith("@broadcast")) {
                    val title = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
                        jid = canon,
                        chatsByJid = chatsByCleanJid,
                        contactsByJid = contactsByJid,
                        lidToPn = lidToPnMap
                    )
                    byCanon.putIfAbsent(canon, title)
                }
            }
            byCanon.entries.map { it.key to it.value }.sortedBy { it.second.lowercase() }
        }
        MediaVaultSheet(
            viewOnceMessages = voVault,
            statuses = statuses,
            vaultLockEnabled = stealth.vaultLockEnabled,
            appLockConfig = appLockConfig,
            onToggleVaultLock = { viewModel.setVaultLockEnabled(it) },
            onExportFileToGallery = { file, name, mime ->
                viewModel.exportMediaToGallery(file.absolutePath, name, mime)
            },
            onDismiss = { showMediaVaultSheet = false },
            availableContacts = vaultContacts,
            avatarAutoFetchEnabled = stealth.avatarVaultAutoFetchEnabled,
            avatarSelectedOnly = stealth.avatarVaultSelectedOnly,
            avatarSelectedJids = stealth.avatarVaultSelectedJids,
            avatarExcludedJids = stealth.avatarVaultExcludedJids,
            avatarFetchProgress = avatarFetchProgress,
            onToggleAvatarAutoFetch = { StealthMatrixManager.setAvatarVaultAutoFetchEnabled(it) },
            onSetAvatarSelectedOnly = { StealthMatrixManager.setAvatarVaultSelectedOnly(it) },
            onUpdateAvatarSelectedJids = { StealthMatrixManager.setAvatarVaultSelectedJids(it) },
            onUpdateAvatarExcludedJids = { StealthMatrixManager.setAvatarVaultExcludedJids(it) },
            onFetchAvatarsNow = {
                com.wa.beastclient.core.service.WaRealtimeService.triggerAppOpenAvatarVaultFetch(
                    context = context,
                    force = true
                )
            }
        )
    }

    if (showScheduledSheet) {
        com.wa.beastclient.ui.components.ScheduledMessagesSheet(
            colors = colors,
            onDismiss = { showScheduledSheet = false },
            onOpenComposer = { jid, title ->
                editingScheduledMessage = null
                scheduleDialogChatJid = jid
                scheduleDialogChatTitle = title
                showScheduleDialog = true
            },
            onEditMessage = { msg ->
                editingScheduledMessage = msg
                scheduleDialogChatJid = msg.chatJid
                scheduleDialogChatTitle = msg.chatTitle
                showScheduleDialog = true
            },
            onPauseMessage = { viewModel.pauseScheduledMessage(it) },
            onResumeMessage = { viewModel.resumeScheduledMessage(it) },
            onDeleteMessage = { viewModel.deleteScheduledMessage(it) },
            onRetryMessage = { viewModel.retryScheduledMessage(it) }
        )
    }

    if (showScheduleDialog) {
        com.wa.beastclient.ui.components.ScheduleMessageDialog(
            chatJid = scheduleDialogChatJid,
            chatTitle = scheduleDialogChatTitle,
            initialMessage = editingScheduledMessage,
            colors = colors,
            onDismiss = {
                showScheduleDialog = false
                editingScheduledMessage = null
            },
            onSave = { msg ->
                if (editingScheduledMessage != null) {
                    viewModel.updateScheduledMessage(msg)
                } else {
                    viewModel.scheduleMessage(msg)
                }
                showScheduleDialog = false
                editingScheduledMessage = null
            }
        )
    }

    if (showStickerStudioDialog) {
        StickerStudioDialog(
            canSendNow = false,
            onSaveToPack = { bmp, label, soundUri -> viewModel.saveCustomSticker(bmp, label, soundUri) },
            onDismiss = { showStickerStudioDialog = false }
        )
    }

    if (showAccountSwitcherSheet) {
        val accounts by viewModel.accounts.collectAsStateWithLifecycle()
        val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
        val isSwitchingAccount by viewModel.isSwitchingAccount.collectAsStateWithLifecycle()
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            isSwitching = isSwitchingAccount,
            onSelectAccount = { viewModel.switchAccount(it) },
            onAddAccount = { viewModel.addAndSwitchAccount(it) },
            onRenameAccount = { id, label -> viewModel.renameAccount(id, label) },
            onRemoveAccount = { viewModel.removeInactiveAccount(it) },
            onDismiss = { showAccountSwitcherSheet = false }
        )
    }

    quickControlsChatTarget?.let { target ->
        val liveTarget = remember(target.jid, allChats, localPins) {
            (allChats.firstOrNull { it.jid == target.jid } ?: target)
                .withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }
        val effectivePrivacy by remember(liveTarget.jid) {
            viewModel.observeEffectivePrivacy(liveTarget.jid)
        }.collectAsStateWithLifecycle(initialValue = null)
        val chatSavedCount = remember(deletedHistory, editedHistory, liveTarget.jid) {
            (deletedHistory.asSequence().filter { it.chatJid == liveTarget.jid }.map { it.id } +
                editedHistory.asSequence().filter { it.chatJid == liveTarget.jid }.map { it.id }).toSet().size
        }
        PerChatQuickControlsSheet(
            chat = liveTarget,
            chatJid = liveTarget.jid,
            effectivePrivacy = effectivePrivacy,
            stealthConfig = stealth,
            savedHistoryCount = chatSavedCount,
            onSavePrivacyOverride = { r, p, t -> viewModel.saveChatPrivacyOverride(liveTarget.jid, r, p, t) },
            onClearPrivacyOverride = { viewModel.clearChatPrivacyOverride(liveTarget.jid) },
            onSetGalleryVisibility = { viewModel.setChatMediaVisibility(liveTarget.jid, it) },
            onTogglePin = { viewModel.togglePinChat(liveTarget) },
            onToggleMute = { viewModel.muteChats(listOf(liveTarget.jid), !liveTarget.isMuted) },
            onToggleFavorite = { viewModel.toggleFavoriteChat(liveTarget) },
            onToggleLock = { viewModel.setChatLock(liveTarget.jid, !liveTarget.isLocked) },
            onOpenWallpaper = { quickControlsWallpaperChat = liveTarget },
            onOpenChatHistory = {
                messageHistoryChatFilter = liveTarget.jid
                showMessageHistorySheet = true
            },
            onSetHideChatNames = { enabled -> viewModel.setChatHideNames(liveTarget.jid, enabled) },
            onSetHideChatDps = { enabled -> viewModel.setChatHideDps(liveTarget.jid, enabled) },
            onSetTextDirection = { mode -> viewModel.setPerChatTextDirection(liveTarget.jid, mode) },
            onSetHideChatNamesAndDps = { enabled -> viewModel.setChatHideNamesAndDps(liveTarget.jid, enabled) },
            onSetKeepHistory = { keep -> viewModel.setChatKeepsHistory(liveTarget.jid, keep) },
            contactsByJid = contactsByJid,
            lidToPn = lidToPnMap,
            onDismiss = { quickControlsChatTarget = null }
        )
    }

    quickControlsWallpaperChat?.let { target ->
        val effectiveWp = remember(target.jid, stealth) {
            StealthMatrixManager.resolveChatWallpaper(target.jid, cfg = stealth)
        }
        val hasWpOverride = remember(target.jid, stealth) {
            StealthMatrixManager.hasChatWallpaperOverride(target.jid, cfg = stealth)
        }
        WallpaperPickerDialog(
            currentUri = stealth.chatWallpaperUri,
            currentDim = stealth.chatWallpaperDim,
            showDoodleOnPresets = stealth.chatWallpaperShowDoodle,
            currentScale = stealth.chatWallpaperScale,
            currentOffsetX = stealth.chatWallpaperOffsetX,
            currentOffsetY = stealth.chatWallpaperOffsetY,
            onSelectUri = { viewModel.setChatWallpaper(it) },
            onPickCustomImage = { viewModel.importChatWallpaperFromUri(it) },
            onDimChange = { viewModel.setChatWallpaperDim(it) },
            onToggleDoodle = { viewModel.setChatWallpaperShowDoodle(it) },
            onPositionChange = { s, ox, oy -> viewModel.setChatWallpaperPosition(s, ox, oy) },
            onDismiss = { quickControlsWallpaperChat = null },
            chatTitle = target.name.ifBlank { target.jid.substringBefore("@") },
            hasChatOverride = hasWpOverride,
            chatUri = effectiveWp.uri,
            chatDim = effectiveWp.dim,
            chatShowDoodle = effectiveWp.showDoodle,
            chatScale = effectiveWp.scale,
            chatOffsetX = effectiveWp.offsetXFraction,
            chatOffsetY = effectiveWp.offsetYFraction,
            onSelectChatUri = { viewModel.setPerChatWallpaper(target.jid, it) },
            onPickChatCustomImage = { viewModel.importPerChatWallpaperFromUri(target.jid, it) },
            onChatDimChange = { viewModel.setPerChatWallpaperDim(target.jid, it) },
            onToggleChatDoodle = { viewModel.setPerChatWallpaperShowDoodle(target.jid, it) },
            onChatPositionChange = { s, ox, oy -> viewModel.setPerChatWallpaperPosition(target.jid, s, ox, oy) },
            onResetChatToGlobal = { viewModel.clearPerChatWallpaper(target.jid) }
        )
    }

    // Like WhatsApp: the camera button opens the camera, the pencil opens a full-screen text canvas.
    val statusMediaPoster = rememberStatusMediaPoster { uri, mime -> viewModel.stageMediaForPreview(uri, mime) }
    StatusMediaPosterHost(statusMediaPoster)
    LaunchedEffect(statusComposerInitialMode) {
        if (statusComposerInitialMode == StatusComposerMode.MEDIA) {
            statusComposerInitialMode = null
            statusMediaPoster.open()
        }
    }
    if (statusComposerInitialMode == StatusComposerMode.TEXT) {
        TextStatusComposer(onDismiss = { statusComposerInitialMode = null })
    }

    activeStatusViewer?.let { st ->
        val myStatusLabel = stringResource(R.string.status_my_status)
        val lockedSenderOrder = remember(st.id) {
            val (_, initialContacts) = partitionOwnAndContactStatuses(statuses, bridgeStatus.ownJid, filterExpired = true, keepWindowMs = StealthMatrixManager.statusKeepWindowMs(stealth.statusKeepHours))
            buildContactStatusSummaries(initialContacts, com.wa.beastclient.core.service.LocallySeenStatuses.ids.value).map { it.senderKey }
        }
        val preferPhonebookStatusNames = stealth.preferPhonebookContactNames
        val statusGroups = remember(
            statuses,
            allChats,
            allContacts,
            preferPhonebookStatusNames,
            stealth.hideMutedStatuses,
            lidToPnMap,
            bridgeStatus.ownJid,
            myStatusLabel,
            st.id,
            lockedSenderOrder
        ) {
            val (chatsByJid, chatsByUser) = buildStatusChatLookup(allChats)
            val (contactsByJid, contactsByUser) = buildStatusContactLookup(allContacts)
            val (ownStatuses, contactStatuses) = partitionOwnAndContactStatuses(statuses, bridgeStatus.ownJid, filterExpired = true, keepWindowMs = StealthMatrixManager.statusKeepWindowMs(stealth.statusKeepHours))
            val viewedOwn = isOwnStatusSender(st.senderJid, bridgeStatus.ownJid)

            fun toStatusGroup(senderJid: String, items: List<StatusEntity>, isOwn: Boolean): StatusGroup {
                val sortedItems = items.sortedBy { it.timestamp }
                val senderChat = resolveStatusSenderChat(senderJid, chatsByJid, chatsByUser, lidToPnMap)
                val firstItem = sortedItems.firstOrNull()
                return StatusGroup(
                    senderJid = senderJid,
                    senderName = if (isOwn) {
                        myStatusLabel
                    } else {
                        // #568: the same saved contact name the status list shows.
                        val nameJid = firstItem?.senderJid ?: senderJid
                        val norm = normalizeStatusSenderJid(nameJid)
                        resolveStatusDisplayName(
                            senderJid = nameJid,
                            storedName = firstItem?.senderName.orEmpty(),
                            senderChat = senderChat,
                            senderContact = contactsByJid[nameJid] ?: contactsByJid[norm]
                                ?: contactsByUser[norm.substringBefore("@").trim()],
                            preferPhonebookNames = preferPhonebookStatusNames
                        )
                    },
                    senderAvatarPath = senderChat?.avatarPath,
                    items = sortedItems,
                    isOwn = isOwn
                )
            }

            if (viewedOwn) {
                val ownItems = ownStatuses.ifEmpty { listOf(st) }
                listOf(toStatusGroup(normalizeStatusSenderJid(st.senderJid), ownItems, isOwn = true))
            } else {
                val targetSenderNorm = normalizeStatusSenderJid(st.senderJid)
                val visibleContactStatuses = if (stealth.hideMutedStatuses) {
                    contactStatuses.filter { item ->
                        normalizeStatusSenderJid(item.senderJid) == targetSenderNorm ||
                            !isStatusSenderMuted(item.senderJid, chatsByJid, chatsByUser, lidToPnMap, stealth.mutedStatusJids)
                    }
                } else {
                    contactStatuses
                }
                val bySender = visibleContactStatuses.groupBy { normalizeStatusSenderJid(it.senderJid) }
                val rankBySender = lockedSenderOrder.withIndex().associate { it.value to it.index }
                val groupsList = bySender.entries
                    .sortedBy { (senderJid, _) -> rankBySender[senderJid] ?: Int.MAX_VALUE }
                    .map { (senderJid, items) ->
                        toStatusGroup(senderJid, items, isOwn = false)
                    }
                groupsList.ifEmpty {
                    listOf(toStatusGroup(targetSenderNorm, listOf(st), isOwn = false))
                }
            }
        }
        val initialGroupIdx = remember(statusGroups, st.senderJid) {
            val targetSender = normalizeStatusSenderJid(st.senderJid)
            statusGroups.indexOfFirst { it.senderJid == targetSender || it.senderJid == st.senderJid }.coerceAtLeast(0)
        }
        val initialStoryIdx = remember(statusGroups, initialGroupIdx, st.id) {
            statusGroups.getOrNull(initialGroupIdx)?.items?.indexOfFirst { it.id == st.id }?.coerceAtLeast(0) ?: 0
        }
        val viewerChatLookup = remember(allChats) { buildStatusChatLookup(allChats) }
        FullScreenStatusViewer(
            groups = statusGroups,
            initialGroupIndex = initialGroupIdx,
            initialStoryIndex = initialStoryIdx,
            downloadingStatusIds = downloadingMediaIds,
            failedStatusIds = failedMediaIds,
            onRequestDownload = { target ->
                viewModel.requestStatusMediaDownload(target, userInitiated = true)
            },
            onStatusViewed = { viewed ->
                viewModel.markStatusViewed(viewed)
            },
            onDismiss = { activeStatusViewer = null },
            onOpenSenderProfile = { senderJid ->
                if (senderJid.isNotBlank() && !isOwnStatusSender(senderJid, bridgeStatus.ownJid)) {
                    val resolved = allChats.firstOrNull { it.jid == senderJid }
                        ?: statusGroups.firstOrNull { it.senderJid == senderJid }?.let { g ->
                            ChatEntity(jid = senderJid, name = g.senderName, avatarPath = g.senderAvatarPath)
                        }
                    if (resolved != null) {
                        activeStatusViewer = null
                        quickContactTarget = resolved
                    }
                }
            },
            onSaveToGallery = { target ->
                val ext = if (target.mimeType.contains("mp4", ignoreCase = true)) "mp4" else "png"
                viewModel.exportMediaToGallery(
                    target.localMediaPath,
                    "WA_Status_${target.id}.$ext",
                    target.mimeType.ifBlank { "image/png" }
                )
            },
            onReply = { target ->
                if (target.senderJid.isNotBlank() && !isOwnStatusSender(target.senderJid, bridgeStatus.ownJid)) {
                    onOpenChat(target.senderJid)
                }
            },
            onSendReply = { target, text ->
                if (target.senderJid.isNotBlank() && !isOwnStatusSender(target.senderJid, bridgeStatus.ownJid)) {
                    viewModel.sendStatusReply(target, text)
                }
            },
            onSendReaction = { target, emoji ->
                if (target.senderJid.isNotBlank() && !isOwnStatusSender(target.senderJid, bridgeStatus.ownJid)) {
                    viewModel.sendStatusReaction(target, emoji)
                }
            },
            onAddStatus = { statusComposerInitialMode = StatusComposerMode.MEDIA },
            viewersFor = { statusId -> viewModel.observeStatusViewers(statusId) },
            viewerIdentityFor = { viewer ->
                val (byJid, byUser) = viewerChatLookup
                val chat = resolveStatusSenderChat(viewer.jid, byJid, byUser)
                val contact = allContacts.firstOrNull { it.jid == viewer.jid }
                StatusViewerIdentity(
                    name = resolveStatusDisplayName(
                        senderJid = viewer.jid,
                        storedName = viewer.storedName,
                        senderChat = chat,
                        senderContact = contact
                    ),
                    avatarPath = chat?.avatarPath
                )
            },
            isSenderMuted = { rawSenderJid ->
                val (byJid, byUser) = viewerChatLookup
                isStatusSenderMuted(rawSenderJid, byJid, byUser, lidToPnMap, stealth.mutedStatusJids)
            },
            onToggleMuteSender = { rawSenderJid, currentlyMuted ->
                val (byJid, byUser) = viewerChatLookup
                val canonKey = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveCanonicalJid(
                    rawSenderJid,
                    lidToPn = lidToPnMap
                ).ifBlank { normalizeStatusSenderJid(rawSenderJid) }
                StealthMatrixManager.setStatusSenderMuted(canonKey, !currentlyMuted)
                StealthMatrixManager.setStatusSenderMuted(normalizeStatusSenderJid(rawSenderJid), !currentlyMuted)
                if (currentlyMuted) {
                    val matchedChat = resolveStatusSenderChat(rawSenderJid, byJid, byUser, lidToPnMap)
                    if (matchedChat?.isMuted == true) {
                        viewModel.muteChats(listOf(matchedChat.jid), false)
                    }
                }
            }
        )
    }

    activeVaultViewer?.let { msg ->
        val chatName = remember(allChats, msg.chatJid, msg.senderName) {
            allChats.firstOrNull { it.jid == msg.chatJid }?.name ?: msg.senderName
        }
        FullScreenMediaViewer(
            msg = msg,
            senderDisplayName = chatName,
            onDismiss = { activeVaultViewer = null },
            onSaveToGallery = { item ->
                val ext = if (item.mimeType.contains("mp4", ignoreCase = true)) "mp4" else "png"
                viewModel.exportMediaToGallery(
                    item.localMediaPath,
                    "WA_ViewOnce_${item.id}.$ext",
                    item.mimeType.ifBlank { "image/png" }
                )
            },
            onReply = { item ->
                if (item.chatJid.isNotBlank()) {
                    onOpenChat(item.chatJid)
                }
            }
        )
    }

    activeFeedbackType?.let { fbType ->
        GitHubFeedbackDialog(
            initialType = fbType,
            onDismiss = { activeFeedbackType = null }
        )
    }

    if (pendingDeleteJids.isNotEmpty()) {
        val count = pendingDeleteJids.size
        val hasSyncableChats = pendingDeleteJids.any { !it.endsWith("@newsletter") && !it.endsWith("@broadcast") }
        var alsoDeleteOnWhatsApp by remember(pendingDeleteJids) { mutableStateOf(hasSyncableChats) }
        AlertDialog(
            onDismissRequest = { pendingDeleteJids = emptyList() },
            title = { Text(if (count == 1) appString(R.string.home_delete_this_chat) else appString(R.string.home_delete_chats, count)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (alsoDeleteOnWhatsApp && hasSyncableChats) {
                            if (count == 1) appString(R.string.home_delete_chat_sync_one) else appString(R.string.home_delete_chat_sync_many)
                        } else {
                            if (count == 1) appString(R.string.home_delete_chat_local_one) else appString(R.string.home_delete_chat_local_many)
                        }
                    )
                    if (hasSyncableChats) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { alsoDeleteOnWhatsApp = !alsoDeleteOnWhatsApp },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = alsoDeleteOnWhatsApp,
                                onCheckedChange = { alsoDeleteOnWhatsApp = it }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.ui_home_also_delete_on_whatsapp),
                                fontSize = WuppTextSize.Body,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteChats(pendingDeleteJids, syncToWhatsApp = alsoDeleteOnWhatsApp && hasSyncableChats)
                        pendingDeleteJids = emptyList()
                        chatSelectionState = ChatSelectionState()
                    }
                ) {
                    Text(stringResource(R.string.chat_peek_delete), color = colors.antiDeleteRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteJids = emptyList() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showHomeCallingSetupDialog) {
        CallingSetupDialog(
            ownJid = bridgeStatus.ownJid,
            stealth = stealth,
            onDismiss = { showHomeCallingSetupDialog = false }
        )
    }

    AnimatedVisibility(
        visible = peekChat != null,
        enter = fadeIn(animationSpec = WuppMotion.orNone(WuppMotion.fade(WuppMotion.MEDIUM_MS), isReducedMotion)),
        exit = fadeOut(animationSpec = WuppMotion.orNone(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_MS)), isReducedMotion))
    ) {
        lastPeekChat?.let { activePeek ->
            val recentPeekMessages by remember(activePeek.jid) {
                viewModel.observeRecentMessages(activePeek.jid, limit = 20)
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            ChatPeekPopupOverlay(
                chat = activePeek,
                recentMessagesDescending = recentPeekMessages,
                showSeconds = showSeconds,
                backdropState = backdropState,
                classicMode = stealth.classicFlatLook,
                contactsByJid = contactsByJid,
                lidToPn = lidToPnMap,
                onDismiss = { peekChatTarget = null },
                onOpenChat = {
                    val jid = activePeek.jid
                    peekChatTarget = null
                    onOpenChat(jid)
                },
                onToggleUnread = {
                    viewModel.setChatsUnreadLocal(listOf(activePeek.jid), activePeek.unreadCount == 0)
                },
                onTogglePin = { viewModel.togglePinChat(activePeek) },
                onToggleMute = { viewModel.muteChats(listOf(activePeek.jid), !activePeek.isMuted) },
                onToggleFavorite = { viewModel.toggleFavoriteChat(activePeek) },
                onToggleArchive = { archiveWithUndo(listOf(activePeek.jid), !activePeek.isArchived) },
                onSelectChat = {
                    chatSelectionState = ChatSelectionState(singleTarget = activePeek)
                },
                onQuickControls = {
                    peekChatTarget = null
                    quickControlsChatTarget = activePeek
                },
                onDeleteChat = {
                    peekChatTarget = null
                    pendingDeleteJids = listOf(activePeek.jid)
                }
            )
        }
    }
}

private data class PendingHomeCallRequest(
    val peerJid: String,
    val peerName: String,
    val avatarPath: String?,
    val isVideo: Boolean
)

/**
 * Material FABs only take a click. This watches the button's presses and runs [onLongPress]
 * after the usual hold time; the returned click handler then skips the tap that ends that hold.
 */
@Composable
private fun rememberFabClickWithLongPress(
    interactionSource: MutableInteractionSource,
    onLongPress: () -> Unit,
    onClick: () -> Unit
): () -> Unit {
    val holdMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val latestLongPress by rememberUpdatedState(onLongPress)
    val latestClick by rememberUpdatedState(onClick)
    val longPressFired = remember { booleanArrayOf(false) }
    LaunchedEffect(interactionSource, holdMs) {
        var holdJob: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    holdJob?.cancel()
                    longPressFired[0] = false
                    holdJob = launch {
                        delay(holdMs)
                        longPressFired[0] = true
                        latestLongPress()
                    }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> holdJob?.cancel()
            }
        }
    }
    return remember {
        {
            if (longPressFired[0]) longPressFired[0] = false else latestClick()
        }
    }
}

/** How solid the search field and small circles stay over a Home wallpaper (#461). */
private const val HOME_WALLPAPER_SURFACE_ALPHA = 0.55f

/** How long Home must sit without list changes before the top chats are pre-loaded. */
private const val HOME_IDLE_PREWARM_DELAY_MS = 1_500L

@Composable
internal fun IosInlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = appString(R.string.ui_home_appearance_search),
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val solidFill = if (colors.isDark) Color(0xFF1C1C1E) else Color(0xFFEBEBF0)
    // Let the Home wallpaper show through instead of a solid block (#461).
    val fill = if (LocalHomeWallpaperOn.current) solidFill.copy(alpha = HOME_WALLPAPER_SURFACE_ALPHA) else solidFill
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .height(40.dp)
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .background(fill)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = appString(R.string.ui_home_appearance_search),
            tint = colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.textPrimary, fontSize = WuppTextSize.Title),
            cursorBrush = SolidColor(colors.brightGreen),
            decorationBox = { innerTextField ->
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Title
                    )
                }
                innerTextField()
            },
            modifier = Modifier.weight(1f)
        )
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.textSecondary.copy(alpha = 0.28f))
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = appString(R.string.ui_home_clear_search),
                    tint = colors.appSurface,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun CallsTab(
    ownJid: String,
    stealth: GlobalStealthConfig,
    callLogs: List<MessageEntity>,
    allChats: List<ChatEntity>,
    allContacts: List<ContactEntity>,
    hiddenLockedJids: Set<String> = emptySet(),
    searchQuery: String,
    onSearchChange: (String) -> Unit = {},
    listState: LazyListState,
    bottomPadding: Dp,
    showSeconds: Boolean,
    onOpenChat: (String) -> Unit,
    onStartCall: (peerJid: String, peerName: String, avatarPath: String?, isVideo: Boolean) -> Unit,
    onNewCallClick: () -> Unit = {},
    onOpenCallingSettings: () -> Unit
) {
    val colors = LocalWaColors.current
    val use24Hour = LocalWuppUse24Hour.current
    val isCallingReady = stealth.callBackendMode != CallBackendMode.OFF
    // 0 = all, 1 = missed, 2 = favourites
    var callFilter by remember { mutableIntStateOf(0) }

    AnimatedContent(
        targetState = isCallingReady,
        transitionSpec = {
            fadeIn(animationSpec = WuppMotion.fade(WuppMotion.MEDIUM_MS)) togetherWith
                fadeOut(animationSpec = WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_MS)))
        },
        label = "calls_tab_setup_or_list"
    ) { ready ->
        if (!ready) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 16.dp,
                        top = 14.dp,
                        end = 16.dp,
                        bottom = bottomPadding + 18.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CallingSetupCard(
                    ownJid = ownJid,
                    stealth = stealth,
                    showCloseButton = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            return@AnimatedContent
        }

        val chatLookup = remember(allChats) {
            val map = HashMap<String, ChatEntity>(allChats.size * 2)
            for (ch in allChats) {
                map[ch.jid] = ch
                val bare = ch.jid.substringBefore("@").substringBefore(":")
                if (bare.isNotBlank() && bare !in map) {
                    map[bare] = ch
                }
            }
            map
        }
        val contactLookup = remember(allContacts) {
            val map = HashMap<String, ContactEntity>(allContacts.size * 2)
            for (c in allContacts) {
                map[c.jid] = c
                val bare = c.jid.substringBefore("@").substringBefore(":")
                if (bare.isNotBlank() && bare !in map) {
                    map[bare] = c
                }
            }
            map
        }

        val normalizedQuery = searchQuery.trim().lowercase()
        val queryDigits = remember(searchQuery) { searchQuery.filter { it.isDigit() } }

        val visibleLogs = remember(callLogs, hiddenLockedJids) {
            if (hiddenLockedJids.isEmpty()) callLogs
            else callLogs.filter { log ->
                val bare = log.chatJid.substringBefore("@").substringBefore(":")
                log.chatJid !in hiddenLockedJids && bare !in hiddenLockedJids
            }
        }

        val filteredLogs = remember(visibleLogs, chatLookup, contactLookup, normalizedQuery, queryDigits) {
            if (normalizedQuery.isEmpty()) visibleLogs
            else visibleLogs.filter { log ->
                val bare = log.chatJid.substringBefore("@").substringBefore(":")
                val peerName = chatLookup[log.chatJid]?.name?.ifBlank { null }
                    ?: chatLookup[bare]?.name?.ifBlank { null }
                    ?: contactLookup[log.chatJid]?.name?.ifBlank { null }
                    ?: contactLookup[bare]?.name?.ifBlank { null }
                    ?: log.senderName.ifBlank { bare }
                peerName.lowercase().contains(normalizedQuery) ||
                    log.chatJid.lowercase().contains(normalizedQuery) ||
                    (queryDigits.length >= 3 && bare.contains(queryDigits))
            }
        }

        // One entry per person (hidden-number and phone records joined). With no search, only
        // people the user knows are offered; strangers from groups show up only when searched.
        val callDirectory = remember(allChats, allContacts, hiddenLockedJids, ownJid) {
            ContactDirectory.build(
                contacts = allContacts,
                chats = allChats,
                ownJid = ownJid,
                lidToPn = HashMap(WaRealtimeService.persistedLidToPn),
                skipJid = { jid -> jid in hiddenLockedJids || jid.substringBefore("@") in hiddenLockedJids }
            ).sortedWith(contactPickerOrder)
        }
        val callableContacts = remember(callDirectory, normalizedQuery, queryDigits) {
            val narrowed = if (normalizedQuery.isEmpty()) callDirectory.filter { it.isKnown }
            else callDirectory.filter { it.matchesPickerQuery(normalizedQuery, queryDigits) }
            // No cap: the list is lazy, and people past the first 80 were simply missing.
            narrowed.map { it.toPickerChat() }
        }

        val displayedLogs = remember(filteredLogs, callFilter, chatLookup) {
            when (callFilter) {
                1 -> filteredLogs.filter { parseCallLog(it).isMissed }
                2 -> filteredLogs.filter { log ->
                    val bare = log.chatJid.substringBefore("@").substringBefore(":")
                    chatLookup[log.chatJid]?.isFavorite == true || chatLookup[bare]?.isFavorite == true
                }
                else -> filteredLogs
            }
        }
        val groupedLogs = remember(displayedLogs) { groupCallLogs(displayedLogs) }
        val callsScope = rememberCoroutineScope()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 2.dp, bottom = bottomPadding + 18.dp)
        ) {
            item(key = "calls_ios_search") {
                IosInlineSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = appString(R.string.ui_home_appearance_search)
                )
            }

            item(key = "calls_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val callFilterScroll = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            // Pills fade out before the dialpad and settings buttons instead of
                            // being cut mid-word ("Favorit"), so it's clear the row scrolls.
                            .horizontalScrollEdgeFade(callFilterScroll)
                            .horizontalScroll(callFilterScroll),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallLogFilterPill(
                            label = appString(R.string.call_log_new_call),
                            selected = false,
                            emphasized = true,
                            leading = Icons.Rounded.Call,
                            onClick = onNewCallClick
                        )
                        listOf(
                            R.string.call_log_filter_all,
                            R.string.call_log_filter_missed,
                            R.string.call_log_filter_favorites
                        ).forEachIndexed { index, labelRes ->
                            CallLogFilterPill(
                                label = appString(labelRes),
                                selected = callFilter == index,
                                onClick = { callFilter = index }
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            callsScope.launch {
                                val targetIdx = (groupedLogs.size + 4).coerceAtLeast(3)
                                runCatching { listState.animateScrollToItem(targetIdx) }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dialpad,
                            contentDescription = appString(R.string.home_filter_contacts),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onOpenCallingSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = appString(R.string.home_setup),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            if (stealth.offlineMode) {
                item(key = "calls_mode_banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.warningAmber.copy(alpha = 0.14f))
                            .border(0.8.dp, colors.warningAmber.copy(alpha = 0.45f), RoundedCornerShape(WuppRadius.Large))
                            .clickable { onOpenCallingSettings() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flight,
                            contentDescription = null,
                            tint = colors.warningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.ui_home_offline_mode_active_calls_paused),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Body,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(R.string.ui_home_mode),
                            color = colors.brightGreen,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (groupedLogs.isEmpty()) {
                item(key = "calls_recent_empty") {
                    Text(
                        text = when {
                            callFilter == 1 && normalizedQuery.isEmpty() -> appString(R.string.call_log_no_missed)
                            normalizedQuery.isNotEmpty() || callFilter != 0 -> appString(R.string.home_no_matching_call_history)
                            else -> appString(R.string.home_no_recent_calls_yet_tap_any)
                        },
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            } else {
                groupedLogs.forEachIndexed { index, group ->
                    val log = group.head
                    val dayLabel = callLogDayLabel(log.timestamp)
                    val previousDay = groupedLogs.getOrNull(index - 1)?.let { callLogDayLabel(it.head.timestamp) }
                    if (dayLabel != previousDay) {
                        item(key = "call_day_${log.id}") { CallLogDayHeader(dayLabel) }
                    }
                    item(key = "call_log_${log.id}") {
                        val bare = log.chatJid.substringBefore("@").substringBefore(":")
                        val chatMatch = chatLookup[log.chatJid] ?: chatLookup[bare]
                        val contactMatch = contactLookup[log.chatJid] ?: contactLookup[bare]
                        val displayName = chatMatch?.name?.ifBlank { null }
                            ?: contactMatch?.name?.ifBlank { null }
                            ?: log.senderName.ifBlank { bare }
                        val avatarPath = chatMatch?.avatarPath?.takeIf { it.isNotBlank() } ?: contactMatch?.avatarPath
                        CallLogRow(
                            group = group,
                            displayName = displayName,
                            timeText = formatMessageClock(log.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                            avatar = {
                                ContactAvatar(
                                    jid = log.chatJid,
                                    avatarPath = avatarPath,
                                    isGroup = log.chatJid.endsWith("@g.us"),
                                    size = 44.dp
                                )
                            },
                            onOpen = { onOpenChat(log.chatJid) },
                            onCallBack = { isVideo -> onStartCall(log.chatJid, displayName, avatarPath, isVideo) }
                        )
                    }
                }
            }

            if (callableContacts.isNotEmpty()) {
                item(key = "calls_contacts_header") {
                    Text(
                        text = stringResource(R.string.ui_home_call_a_contact),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 8.dp
                        )
                    )
                }

                items(items = callableContacts, key = { "call_contact_${it.jid}" }) { peer ->
                    val displayName = peer.name.ifBlank { peer.jid.substringBefore("@") }
                    val subtitle = peer.aboutText.ifBlank {
                        peer.jid.substringBefore("@").substringBefore(":")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onStartCall(peer.jid, displayName, peer.avatarPath, false) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContactAvatar(
                            jid = peer.jid,
                            avatarPath = peer.avatarPath,
                            isGroup = false,
                            size = 44.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Title,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.BodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { onStartCall(peer.jid, displayName, peer.avatarPath, false) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.brightGreen.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = appString(R.string.chat_voice_call),
                                    tint = colors.brightGreen,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onStartCall(peer.jid, displayName, peer.avatarPath, true) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.textSecondary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = appString(R.string.chat_video_call),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = LocalWaColors.current.pillActiveText,
    selectedTextColor = LocalWaColors.current.textPrimary,
    indicatorColor = LocalWaColors.current.pillActiveBg,
    unselectedIconColor = LocalWaColors.current.textSecondary,
    unselectedTextColor = LocalWaColors.current.textSecondary
)

/** A profile picture being loaded: [done] is false until the phone has finished looking for it. */
internal class AvatarLoad(val key: String, val jid: String, val bitmap: ImageBitmap?, val done: Boolean)

internal fun avatarCacheKey(jid: String, avatarPath: String?): String = "$jid|${avatarPath.orEmpty()}"

/** Avatars are drawn at most this many pixels across, so bigger files are shrunk while decoding. */
internal const val AVATAR_MAX_DECODE_PX = 320

/** Power-of-two shrink factor that keeps both sides at least [maxPx] (the same rule BitmapFactory uses). */
internal fun avatarSampleSize(width: Int, height: Int, maxPx: Int = AVATAR_MAX_DECODE_PX): Int {
    if (width <= 0 || height <= 0 || maxPx <= 0) return 1
    var sample = 1
    while (width / (sample * 2) >= maxPx && height / (sample * 2) >= maxPx) sample *= 2
    return sample
}

/**
 * Decoded profile pictures, kept by size (a sixteenth of the heap, at most 24 MB). Before this,
 * every avatar was decoded at full size on the main thread each time a row appeared, which
 * stalled the slide into a chat and fast scrolling.
 */
private object AvatarBitmapCache {
    private val maxKb: Int = (Runtime.getRuntime().maxMemory() / 1024L / 16L)
        .coerceIn(4L * 1024L, 24L * 1024L).toInt()
    private val cache = object : android.util.LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width.toLong() * value.height.toLong() * 4L / 1024L).toInt().coerceAtLeast(1)
    }
    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bmp: ImageBitmap) {
        cache.put(key, bmp)
    }
}

/**
 * The avatar folders, listed once and reused for a few seconds instead of listing them again
 * for every row on screen.
 */
private object AvatarDirIndex {
    private const val TTL_MS = 15_000L
    private const val MISS_REFRESH_MS = 2_000L
    private var files: List<File> = emptyList()
    private var listedAt = 0L

    @Synchronized
    fun find(context: android.content.Context, rawUser: String): File? {
        val now = android.os.SystemClock.elapsedRealtime()
        if (listedAt == 0L || now - listedAt > TTL_MS) relist(context, now)
        match(rawUser)?.let { return it }
        // A picture may have just been saved: look again, but not more than every 2 seconds.
        if (now - listedAt > MISS_REFRESH_MS) {
            relist(context, now)
            return match(rawUser)
        }
        return null
    }

    private fun relist(context: android.content.Context, now: Long) {
        files = listOf(File(context.filesDir, "media/avatars"), File(context.filesDir, "vault/avatars"))
            .filter { it.isDirectory }
            .flatMap { dir -> dir.listFiles()?.filter { it.isFile }.orEmpty() }
        listedAt = now
    }

    private fun match(rawUser: String): File? = files.firstOrNull {
        it.length() > 0L && (
            it.name.startsWith("${rawUser}_") ||
                it.name.contains("_${rawUser}_") ||
                it.name.contains("_${rawUser}.")
            )
    }
}

/** Two background threads for avatars, so a screen full of them can't crowd out other work. */
private val avatarDecodeDispatcher = Dispatchers.IO.limitedParallelism(2)

/** Finds and decodes one avatar, shrunk to [AVATAR_MAX_DECODE_PX]. Call off the main thread. */
private fun loadAvatarBitmap(context: android.content.Context, jid: String, avatarPath: String?): ImageBitmap? {
    val explicitFile = avatarPath?.takeIf { it.isNotBlank() }?.let { path ->
        File(path).takeIf { it.exists() && it.length() > 0 }
    }
    val file = explicitFile ?: run {
        val rawUser = jid.substringBefore("@").substringBefore(":")
        if (rawUser.isBlank()) null else AvatarDirIndex.find(context, rawUser)
    } ?: return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = avatarSampleSize(bounds.outWidth, bounds.outHeight)
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.also { it.prepareToDraw() }?.asImageBitmap()
    }.getOrNull()
}

/**
 * Loads an avatar off the main thread. A picture already in memory shows on the first frame;
 * while a new picture of the same person loads, the old one stays up (no flash to initials).
 */
@Composable
private fun rememberAvatarLoad(jid: String, avatarPath: String?): AvatarLoad {
    val context = LocalContext.current.applicationContext
    val key = avatarCacheKey(jid, avatarPath)
    val state = androidx.compose.runtime.produceState(
        initialValue = AvatarBitmapCache.get(key).let { AvatarLoad(key, jid, it, it != null) },
        key
    ) {
        val cached = AvatarBitmapCache.get(key)
        if (cached != null) {
            value = AvatarLoad(key, jid, cached, true)
            return@produceState
        }
        val bmp = withContext(avatarDecodeDispatcher) { loadAvatarBitmap(context, jid, avatarPath) }
        if (bmp != null) AvatarBitmapCache.put(key, bmp)
        value = AvatarLoad(key, jid, bmp, true)
    }
    val loaded = state.value
    return when {
        loaded.key == key -> loaded
        else -> {
            val cached = AvatarBitmapCache.get(key)
            when {
                cached != null -> AvatarLoad(key, jid, cached, true)
                loaded.jid == jid && loaded.bitmap != null -> AvatarLoad(key, jid, loaded.bitmap, false)
                else -> AvatarLoad(key, jid, null, false)
            }
        }
    }
}

@Composable
internal fun ContactAvatar(
    jid: String,
    avatarPath: String?,
    isGroup: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    initialChar: String? = null,
    hideAvatar: Boolean = false
) {
    val avatarLoad = if (hideAvatar) null else rememberAvatarLoad(jid = jid, avatarPath = avatarPath)
    val avatarBmp = avatarLoad?.bitmap
    val avatarLookupDone = avatarLoad?.done == true
    // Ask WhatsApp for a picture only after the phone has looked and found none, never just
    // because the local file hasn't finished decoding yet.
    LaunchedEffect(jid, avatarBmp == null, avatarLookupDone, hideAvatar) {
        if (!hideAvatar && avatarLookupDone && avatarBmp == null && jid.isNotBlank() && jid != "status@broadcast" && !jid.endsWith("@broadcast")) {
            WaRealtimeService.requestAvatarIfNeeded(jid)
        }
    }
    val palette = remember(jid, isGroup) {
        val pairs = listOf(
            Color(0xFF4A2E2B) to Color(0xFFF2998E), // Warm terracotta brown / peach (e.g. Mom)
            Color(0xFF1E3A5F) to Color(0xFF78A9FF), // Deep slate blue / sky blue (e.g. Talha)
            Color(0xFF3E2742) to Color(0xFFD7AEFB), // Plum / lavender
            Color(0xFF1B3B36) to Color(0xFF81C995), // Deep teal / sage
            Color(0xFF423824) to Color(0xFFFDD663)  // Charcoal olive / warm amber
        )
        pairs[abs(jid.substringBefore("@").hashCode()) % pairs.size]
    }
    val isDarkAvatar = LocalWaColors.current.isDark
    val showsDefaultPerson = avatarBmp == null && !isGroup && (hideAvatar || initialChar.isNullOrBlank())
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    // A real picture draws its own background. Pictures with see-through parts
                    // (Meta AI's ring) no longer sit on a coloured disc.
                    avatarBmp != null -> Color.Transparent
                    isGroup -> Color(0xFF1F353D)
                    showsDefaultPerson -> if (isDarkAvatar) DEFAULT_AVATAR_BG_DARK else DEFAULT_AVATAR_BG_LIGHT
                    else -> palette.first
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (avatarBmp != null) {
            Image(
                bitmap = avatarBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isGroup) {
            Icon(
                painter = painterResource(R.drawable.ic_avatar_community),
                contentDescription = null,
                tint = Color(0xFF99B2BD),
                modifier = Modifier.size(size * 0.54f)
            )
        } else if (!hideAvatar && !initialChar.isNullOrBlank()) {
            Text(
                text = initialChar,
                color = palette.second,
                fontSize = (size.value * 0.44f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        } else {
            // No picture: a big filled silhouette whose shoulders run off the bottom of the
            // circle, like WhatsApp's default. Drawn filled whatever icon pack is picked.
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = if (isDarkAvatar) DEFAULT_AVATAR_FG_DARK else DEFAULT_AVATAR_FG_LIGHT,
                modifier = Modifier
                    .requiredSize(size * 1.2f)
                    .offset(y = size * 0.12f)
            )
        }
    }
}

private val DEFAULT_AVATAR_BG_DARK = Color(0xFF3B4A54)
private val DEFAULT_AVATAR_FG_DARK = Color(0xFF8A979F)
private val DEFAULT_AVATAR_BG_LIGHT = Color(0xFFDFE5E7)
private val DEFAULT_AVATAR_FG_LIGHT = Color(0xFFFFFFFF)

@Composable
private fun ChatsTabContent(
    chats: List<ChatEntity>,
    allChats: List<ChatEntity>,
    selectedChip: HomeFilterChip,
    /** Same number as this tab's badge in the bottom bar. */
    unreadChipCount: Int,
    ftsHits: List<MessageEntity>,
    searchQuery: String,
    listState: LazyListState,
    searchContactMatches: List<ContactEntity> = emptyList(),
    selectedChatJids: Set<String> = emptySet(),
    singleSelectedChatJid: String? = null,
    onRowBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onDismissSelection: () -> Unit = {},
    bottomPadding: Dp = 96.dp,
    archivedCount: Int = 0,
    archivedUnreadCount: Int = 0,
    hiddenLockedCount: Int = 0,
    hideLockedBehindLock: Boolean = false,
    hasSecretCode: Boolean = false,
    lockedChatsRevealed: Boolean = false,
    compactRows: Boolean = false,
    homeAppearance: HomeAppearanceConfig = HomeAppearanceConfig(),
    reducedMotion: Boolean = false,
    showSeconds: Boolean = false,
    hideStealthBadges: Boolean = false,
    groupFilterMode: Boolean? = null,
    chatLists: List<com.wa.beastclient.domain.lists.ChatList> = emptyList(),
    selectedListId: String? = null,
    onSelectList: (String) -> Unit = {},
    onEditList: (com.wa.beastclient.domain.lists.ChatList?) -> Unit = {},
    onSearchChange: (String) -> Unit,
    heartbeat: com.wa.beastclient.domain.stealth.PrimaryHeartbeatStatus,
    bridgeStatus: com.wa.beastclient.core.service.BridgeStatus,
    onSelectChip: (HomeFilterChip) -> Unit,
    onOpenArchived: () -> Unit = {},
    onRequestRevealLockedChats: () -> Unit = {},
    onHideRevealedLockedChats: () -> Unit = {},
    onResetHeartbeat: () -> Unit,
    onSeedShowcase: () -> Unit,
    onAvatarClick: (ChatEntity) -> Unit,
    onChatClick: (ChatEntity) -> Unit,
    onChatLongClick: (ChatEntity) -> Unit
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val scope = rememberCoroutineScope()
    var showExtraFilters by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    val pullRefreshState = rememberPullToRefreshState()

    val nonCommunityChats = remember(allChats, groupFilterMode) {
        allChats.filter {
            !it.isCommunityParent &&
                !it.jid.endsWith("@newsletter") &&
                !it.isPhantomEmptyDm() &&
                !(it.name.startsWith("@") && it.lastMessagePreview.isBlank()) &&
                (groupFilterMode == null || it.isGroup == groupFilterMode)
        }
    }
    val hideLockedCurrently = (hideLockedBehindLock || hasSecretCode) && !lockedChatsRevealed
    val visibleChatsForCounts = remember(nonCommunityChats, hideLockedCurrently) {
        if (!hideLockedCurrently) nonCommunityChats
        else nonCommunityChats.filter { !it.isLocked }
    }
    val tabHiddenLockedCount = remember(nonCommunityChats, hideLockedCurrently, hiddenLockedCount) {
        if (!hideLockedCurrently) 0
        else nonCommunityChats.count { it.isLocked }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            if (!isRefreshing) {
                isRefreshing = true
                scope.launch {
                    delay(700L)
                    isRefreshing = false
                }
            }
        },
        state = pullRefreshState,
        indicator = {
            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
            PullToRefreshDefaults.LoadingIndicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                containerColor = colors.pillActiveBg,
                color = colors.brightGreen,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (singleSelectedChatJid != null && selectedChatJids.isEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissSelection
                    )
                } else Modifier
            ),
        contentPadding = PaddingValues(bottom = bottomPadding)
    ) {
        // 14-Day Primary Heartbeat countdown warning banner (>= 10 days elapsed)
        if (heartbeat.isWarningActive) {
            item(key = "heartbeat_warning") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.warningAmber.copy(alpha = 0.18f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Warning, null, tint = colors.warningAmber)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ui_home_14_day_primary_heartbeat_alert),
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = WuppTextSize.Body
                            )
                            Text(
                                text = appString(R.string.home_d_elapsed_d_h_before_meta, heartbeat.elapsedDays, heartbeat.remainingDays, heartbeat.remainingHours),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Label
                            )
                        }
                        TextButton(onClick = onResetHeartbeat) {
                            Text(stringResource(R.string.common_reset), color = colors.accentGreen, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Customizable Section Order: Search bar, Filter chips, Archived row
        homeAppearance.sectionOrder.forEach { sectionKind ->
            when (sectionKind) {
                HomeSectionKind.SEARCH_BAR -> {
                    if (homeAppearance.showSearchBar) {
                        item(key = "inline_search_bar") {
                            IosInlineSearchBar(
                                query = searchQuery,
                                onQueryChange = onSearchChange,
                                placeholder = stringResource(R.string.home_search_placeholder)
                            )
                        }
                    }
                }
                HomeSectionKind.FILTER_CHIPS -> {
                    if (homeAppearance.showFilterChips) {
                        item(key = "filter_chips") {
                            val hasLockedChats = remember(nonCommunityChats, hideLockedCurrently) {
                                !hideLockedCurrently && nonCommunityChats.any { it.isLocked }
                            }
                            val visibleChips = remember(showExtraFilters, hasLockedChats, groupFilterMode) {
                                buildList {
                                    add(HomeFilterChip.ALL)
                                    add(HomeFilterChip.UNREAD)
                                    add(HomeFilterChip.FAVORITES)
                                    if (groupFilterMode == null) add(HomeFilterChip.GROUPS)
                                    if (hasLockedChats) add(HomeFilterChip.LOCKED)
                                    if (showExtraFilters) {
                                        add(HomeFilterChip.DELETED)
                                        add(HomeFilterChip.EDITED)
                                    }
                                }
                            }
                            val chipAccent = homeAppearance.accentStyle.resolve(colors.isDark)
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(visibleChips) { chip ->
                                    val count = when (chip) {
                                        HomeFilterChip.ALL -> visibleChatsForCounts.size
                                        HomeFilterChip.UNREAD -> unreadChipCount
                                        HomeFilterChip.FAVORITES -> visibleChatsForCounts.count { it.isFavorite }
                                        HomeFilterChip.GROUPS -> visibleChatsForCounts.count { it.isGroup }
                                        HomeFilterChip.LOCKED -> nonCommunityChats.count { it.isLocked }
                                        HomeFilterChip.DELETED -> visibleChatsForCounts.count { it.hasDeletedMessages || it.lastMessageIsDeleted }
                                        HomeFilterChip.EDITED -> visibleChatsForCounts.count { it.hasEditedMessages }
                                    }
                                    val active = chip == selectedChip && selectedListId == null
                                    val isClassicUi = com.wa.beastclient.ui.theme.LocalWuppClassicUi.current
                                    val chipRadius by animateDpAsState(
                                        targetValue = if (isClassicUi) 20.dp else if (active) 12.dp else 20.dp,
                                        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastSpatialSpec(), reducedMotion),
                                        label = "filter_chip_radius_${chip.name}"
                                    )
                                    val chipBg by animateColorAsState(
                                        targetValue = if (active) chipAccent.copy(alpha = 0.18f) else Color.Transparent,
                                        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastEffectsSpec(), reducedMotion),
                                        label = "filter_chip_bg_${chip.name}"
                                    )
                                    val borderColor by animateColorAsState(
                                        targetValue = if (active) {
                                            chipAccent.copy(alpha = 0.55f)
                                        } else {
                                            colors.textSecondary.copy(alpha = 0.28f)
                                        },
                                        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastEffectsSpec(), reducedMotion),
                                        label = "filter_chip_border_${chip.name}"
                                    )
                                    val chipShape = RoundedCornerShape(chipRadius)
                                    Box(
                                        modifier = Modifier
                                            .clip(chipShape)
                                            .background(chipBg)
                                            .border(1.dp, borderColor, chipShape)
                                            .clickable { onSelectChip(chip) }
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        val baseLabel = when (chip) {
                                            HomeFilterChip.ALL -> stringResource(R.string.home_filter_all)
                                            HomeFilterChip.UNREAD -> stringResource(R.string.home_filter_unread)
                                            HomeFilterChip.FAVORITES -> stringResource(R.string.home_filter_favorites)
                                            HomeFilterChip.GROUPS -> stringResource(R.string.home_filter_groups)
                                            HomeFilterChip.LOCKED -> stringResource(R.string.home_filter_locked)
                                            HomeFilterChip.DELETED -> chip.label
                                            HomeFilterChip.EDITED -> chip.label
                                        }
                                        // Word/number order comes from the translation (Arabic puts the number first).
                                        val showCount = count > 0 && (
                                            chip == HomeFilterChip.UNREAD ||
                                                chip == HomeFilterChip.GROUPS ||
                                                chip == HomeFilterChip.LOCKED
                                            )
                                        val chipLabel = if (showCount) {
                                            stringResource(R.string.home_filter_with_count, baseLabel, count)
                                        } else {
                                            baseLabel
                                        }
                                        Text(
                                            text = chipLabel,
                                            fontSize = WuppTextSize.BodySmall,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (active) chipAccent else colors.textSecondary
                                        )
                                    }
                                }
                                // Your own lists (#279). Tap to show one; tap it again or long-press to edit.
                                items(chatLists, key = { "chat_list_${it.id}" }) { list ->
                                    val active = list.id == selectedListId
                                    val listShape = RoundedCornerShape(if (active) WuppRadius.Medium else WuppRadius.XLarge)
                                    Box(
                                        modifier = Modifier
                                            .clip(listShape)
                                            .background(if (active) chipAccent.copy(alpha = 0.18f) else Color.Transparent)
                                            .border(
                                                1.dp,
                                                if (active) chipAccent.copy(alpha = 0.55f) else colors.textSecondary.copy(alpha = 0.28f),
                                                listShape
                                            )
                                            .combinedClickable(
                                                onClick = { if (active) onEditList(list) else onSelectList(list.id) },
                                                onLongClick = { onEditList(list) },
                                                onLongClickLabel = appString(R.string.chat_lists_edit_title)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = list.name,
                                            fontSize = WuppTextSize.BodySmall,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (active) chipAccent else colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 160.dp)
                                        )
                                    }
                                }
                                if (showExtraFilters) {
                                    item(key = "new_chat_list_chip") {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(WuppRadius.XLarge))
                                                .border(1.dp, chipAccent.copy(alpha = 0.45f), RoundedCornerShape(WuppRadius.XLarge))
                                                .clickable { onEditList(null) }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.Add, null, tint = chipAccent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.chat_lists_new_chip),
                                                fontSize = WuppTextSize.BodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = chipAccent
                                            )
                                        }
                                    }
                                }
                                item(key = "filter_plus_chip") {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(WuppRadius.XLarge))
                                            .background(if (showExtraFilters) chipAccent.copy(alpha = 0.18f) else Color.Transparent)
                                            .border(
                                                1.dp,
                                                if (showExtraFilters) chipAccent.copy(alpha = 0.45f) else colors.textSecondary.copy(alpha = 0.28f),
                                                RoundedCornerShape(WuppRadius.XLarge)
                                            )
                                            .clickable { showExtraFilters = !showExtraFilters }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (showExtraFilters) Icons.Rounded.Close else Icons.Rounded.Add,
                                            contentDescription = appString(R.string.home_more_filters),
                                            tint = if (showExtraFilters) chipAccent else colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HomeSectionKind.ARCHIVED_BANNER -> {
                    if (archivedCount > 0) {
                        item(key = "archived_banner_row") {
                            val archAccent = homeAppearance.accentStyle.resolve(colors.isDark)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArchived() }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (LocalHomeWallpaperOn.current) {
                                                colors.elevatedBar.copy(alpha = HOME_WALLPAPER_SURFACE_ALPHA)
                                            } else {
                                                colors.elevatedBar
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Archive,
                                        contentDescription = null,
                                        tint = archAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = stringResource(R.string.home_archived_chats),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                // Only unread archived chats get a number; the total isn't news (#392).
                                if (archivedUnreadCount > 0) {
                                    Text(
                                        text = archivedUnreadCount.toString(),
                                        color = archAccent,
                                        fontSize = WuppTextSize.BodySmall,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = mono
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (tabHiddenLockedCount > 0 && !hasSecretCode) {
            item(key = "locked_chats_hidden_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onRequestRevealLockedChats)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.accentGreen.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_locked_chats_banner, tabHiddenLockedCount),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.home_locked_chats_unlock_action),
                            color = colors.accentGreen,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
            }
        } else if ((hideLockedBehindLock || hasSecretCode) && lockedChatsRevealed && nonCommunityChats.any { it.isLocked }) {
            item(key = "locked_chats_revealed_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onHideRevealedLockedChats)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(
                            if (hasSecretCode) R.string.home_secret_chats_unlocked_banner
                            else R.string.home_locked_chats_unlocked_banner
                        ),
                        color = colors.accentGreen,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Empty state (not while searching: contact and message matches below may still show)
        if (chats.isEmpty() && searchQuery.isBlank()) {
            item(key = "empty_state") {
                val syncingNow = bridgeStatus.connectionState == "SYNCING" || bridgeStatus.connectionState == "CONNECTING"
                Surface(
                    shape = RoundedCornerShape(WuppRadius.Sheet),
                    color = colors.elevatedBar.copy(alpha = if (colors.isDark) 0.72f else 0.94f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (syncingNow) {
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            ContainedLoadingIndicator(
                                containerColor = colors.pillActiveBg,
                                indicatorColor = colors.brightGreen,
                                modifier = Modifier.size(52.dp)
                            )
                        } else {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                active = true,
                                modifier = Modifier.size(54.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = when {
                                syncingNow -> appString(R.string.home_syncing_your_conversations)
                                bridgeStatus.connectionState == "CONNECTED" -> appString(R.string.home_empty_chats)
                                else -> appString(R.string.home_your_chats_will_appear_here)
                            },
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = WuppTextSize.TitleLarge
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.ui_home_your_synced_conversations_will_appear),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Body
                        )
                    }
                }
            }
        } else {
            items(chats, key = { it.jid }) { chat ->
                // A chat that gets a new message glides to the top (placement only, no fade-in, Part C2.7).
                Column(
                    modifier = Modifier.then(
                        if (reducedMotion) Modifier
                        else Modifier.animateItem(
                            fadeInSpec = null,
                            placementSpec = com.wa.beastclient.ui.motion.WuppMotion.springLayout(
                                androidx.compose.ui.unit.IntOffset.VisibilityThreshold
                            ),
                            fadeOutSpec = null
                        )
                    )
                ) {
                    ChatListRow(
                        chat = chat,
                        selected = chat.jid == singleSelectedChatJid || chat.jid in selectedChatJids,
                        compactRows = compactRows,
                        homeAppearance = homeAppearance,
                        reducedMotion = reducedMotion,
                        showSeconds = showSeconds,
                        hideStealthBadges = hideStealthBadges,
                        onAvatarClick = { onAvatarClick(chat) },
                        onRowClick = { onChatClick(chat) },
                        onRowLongClick = { onChatLongClick(chat) },
                        onBoundsChanged = { rect -> onRowBoundsChanged(chat.jid, rect) }
                    )
                    if (homeAppearance.showRowDividers) {
                        HorizontalDivider(
                            color = colors.divider.copy(alpha = 0.65f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = (homeAppearance.avatarSizeDp + 26).dp, end = 16.dp)
                        )
                    }
                }
            }
        }

        // Matching contacts without a chat yet, then message matches last (#394)
        if (searchContactMatches.isNotEmpty()) {
            item(key = "search_contacts_header") {
                Text(
                    text = appString(R.string.home_search_contacts_header),
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentGreen,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                )
            }
            items(searchContactMatches, key = { "search_contact_${it.jid}" }) { contact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .prewarmChatOnPressDown(contact.jid)
                        .clickable { onChatClick(ChatEntity(jid = contact.jid, name = contact.name, avatarPath = contact.avatarPath)) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactAvatar(jid = contact.jid, avatarPath = contact.avatarPath, isGroup = false, size = 42.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = contact.name,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            fontSize = WuppTextSize.BodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (contact.aboutText.isNotBlank()) {
                            Text(
                                text = contact.aboutText,
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // FTS4 Search Matches when typing search query
        if (searchQuery.trim().length >= 2 && ftsHits.isNotEmpty()) {
            item(key = "fts_header") {
                Text(
                    text = appString(R.string.home_message_matches, ftsHits.size),
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentGreen,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            items(ftsHits.take(6), key = { "fts_${it.id}" }) { hit ->
                val hitLabel = if (hit.isFromMe) {
                    "You"
                } else {
                    com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                        rawJidOrText = hit.senderJid.ifBlank { hit.chatJid },
                        explicitName = hit.senderName,
                        lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn,
                        prefixPushWithTilde = false
                    ).primary
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .prewarmChatOnPressDown(hit.chatJid)
                        .clickable { onChatClick(ChatEntity(jid = hit.chatJid, name = hitLabel)) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = hitLabel,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = WuppTextSize.Body
                        )
                        Text(
                            text = hit.body.ifBlank { hit.audioTranscript.orEmpty() },
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = formatMessageClock(hit.timestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current),
                        fontFamily = mono,
                        fontSize = WuppTextSize.Caption,
                        color = colors.textSecondary
                    )
                }
            }
        }

    }
    }
}

/**
 * WaDao.previewTextFor saves media previews in English ("📷 Photo", "🎤 Voice message (0:12)"…).
 * Show those fixed words in the app's language. Anything else (captions, real text) is left as is.
 */
internal fun localizeStoredPreview(preview: String): String {
    fun withSuffix(prefix: String, label: String): String? =
        if (preview.startsWith(prefix)) label + preview.removePrefix(prefix) else null
    return when (preview) {
        "📷 Photo" -> appString(R.string.home_photo)
        "🎥 Video" -> appString(R.string.home_video)
        "📄 Document" -> appString(R.string.home_document)
        "💟 Sticker" -> appString(R.string.home_sticker)
        "📊 Poll" -> "📊 " + appString(R.string.poll_label)
        "📍 Location" -> "📍 " + appString(R.string.chat_location)
        "📞 Voice call" -> "📞 " + appString(R.string.chat_voice_call)
        "🚫 Deleted message" -> "🚫 " + appString(R.string.chat_preview_deleted_message)
        "⏳ Waiting for this message" -> "⏳ " + appString(R.string.chat_preview_waiting_message)
        "Opened" -> appString(R.string.chat_opened, "")
        "Opened · Photo" -> appString(R.string.chat_opened, appString(R.string.chat_photo_2))
        "Opened · Video" -> appString(R.string.chat_opened, appString(R.string.chat_video))
        "Opened · Voice message" -> appString(R.string.chat_opened, appString(R.string.chat_voice_message))
        else -> if (preview.startsWith("📞 ")) {
            "📞 " + com.wa.beastclient.ui.components.localizeCallBody(preview.removePrefix("📞 ").replace(" · ", "|"))
        } else withSuffix("🎤 Voice message", appString(R.string.home_voice_message))
            ?: withSuffix("🎵 Audio", appString(R.string.home_audio))
            ?: preview
    }
}

/**
 * A chat's last-message line as text. [typing] and [typingSender] come from
 * [com.wa.beastclient.core.service.ChatLiveState]; while someone types, the line says so.
 */
internal fun resolveChatSubtitlePreview(chat: ChatEntity, typing: String = "", typingSender: String = ""): String {
    val base = chatPreviewBase(chat, typing, typingSender)
    val sender = chatPreviewSender(chat, base, typing)
    return if (sender.isNotBlank()) "$sender: $base" else base
}

/** The last message's text alone, without the group sender in front. */
private fun chatPreviewBase(chat: ChatEntity, typing: String, typingSender: String): String {
    val isViewOncePreview = chat.lastMessageType.startsWith("VIEW_ONCE") ||
        chat.lastMessagePreview.startsWith("View once")

    val fallbackPreview = when (chat.lastMessageType) {
        "PTT" -> appString(R.string.home_voice_message)
        "AUDIO" -> appString(R.string.home_audio)
        "IMAGE" -> appString(R.string.home_photo)
        "VIDEO" -> appString(R.string.home_video)
        "STICKER" -> appString(R.string.home_sticker)
        "DOCUMENT" -> appString(R.string.home_document)
        else -> ""
    }
    return when {
        typing.isNotBlank() -> com.wa.beastclient.ui.components.typingStatusLabel(
            typing,
            if (chat.isGroup) typingSender else ""
        )
        isViewOncePreview && !chat.lastMessageIsDeleted -> when {
            chat.lastMessagePreview.startsWith("Opened") -> localizeStoredPreview(chat.lastMessagePreview)
            chat.lastMessageType.endsWith("VIDEO") -> appString(R.string.chat_video_2, "")
            chat.lastMessageType.endsWith("AUDIO") || chat.lastMessageType.endsWith("PTT") -> appString(R.string.full_screen_media_viewer_voice_message)
            else -> appString(R.string.chat_photo)
        }
        chat.lastMessagePreview.isNotBlank() ->
            if (chat.lastMessageType == "TEXT" && !chat.lastMessageIsDeleted) {
                chat.lastMessagePreview
            } else {
                localizeStoredPreview(chat.lastMessagePreview)
            }
        else -> fallbackPreview
    }
}

/** The group member's name to put before the preview, or "" when none is shown. */
private fun chatPreviewSender(chat: ChatEntity, baseSubtitle: String, typing: String): String {
    val rawSender = chat.lastMessageSenderName.trim()
    val cleanSender = when {
        rawSender.isBlank() -> ""
        com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.isGroupJidLikeIdentifier(rawSender, chat.jid) -> ""
        rawSender.endsWith("@lid", ignoreCase = true) -> ""
        rawSender.endsWith("@s.whatsapp.net", ignoreCase = true) ->
            com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
                .formatIntlPhoneCompact(rawSender.substringBefore("@"))
                .ifBlank { "" }
        else -> rawSender
    }
    return if (
        chat.isGroup &&
        !chat.lastMessageFromMe &&
        typing.isBlank() &&
        cleanSender.isNotBlank() &&
        baseSubtitle.isNotBlank() &&
        !baseSubtitle.startsWith("$cleanSender:") &&
        !baseSubtitle.contains(" reacted ")
    ) {
        cleanSender
    } else {
        ""
    }
}

/** The small icon WhatsApp puts before a chat's last message in the list. */
internal enum class ChatPreviewIcon {
    VOICE, AUDIO, PHOTO, VIDEO, GIF, DOCUMENT, STICKER, LOCATION, POLL,
    CALL_IN, CALL_OUT, CALL_MISSED, VIDEO_CALL_IN, VIDEO_CALL_OUT, VIDEO_CALL_MISSED;

    val isCall: Boolean get() = ordinal >= CALL_IN.ordinal
    val isMissedCall: Boolean get() = this == CALL_MISSED || this == VIDEO_CALL_MISSED
}

/**
 * One chat row's last-message line, in parts: "~ Ali: [mic] 0:06".
 * [unsavedSender] puts "~ " before a group member you haven't saved.
 */
internal data class ChatRowPreview(
    val sender: String,
    val unsavedSender: Boolean,
    val icon: ChatPreviewIcon?,
    val text: String
)

/** Private chats with someone you haven't saved (see MainViewModel): their title gets "~ ". */
internal val LocalUnsavedPrivateChats = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

/** Groups whose last message came from someone you haven't saved (see MainViewModel). */
internal val LocalUnsavedGroupSenders = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

/** Emoji the saved previews start with ("📷 Photo"). The list draws a real icon in their place. */
private val STORED_PREVIEW_EMOJI = listOf("📷", "🎥", "📄", "💟", "📊", "📍", "📞", "🎤", "🎵")
private val VOICE_DURATION_REGEX = Regex("""\((\d+:\d{2})\)\s*$""")

internal fun stripPreviewEmoji(text: String): String {
    val t = text.trimStart()
    val hit = STORED_PREVIEW_EMOJI.firstOrNull { t.startsWith(it) } ?: return text
    return t.removePrefix(hit).trimStart()
}

internal fun resolveChatRowPreview(
    chat: ChatEntity,
    unsavedSender: Boolean = false,
    typing: String = "",
    typingSender: String = ""
): ChatRowPreview {
    val base = chatPreviewBase(chat, typing, typingSender)
    val sender = chatPreviewSender(chat, base, typing)
    // "~ " only before a WhatsApp name, never before a bare phone number.
    val tilde = unsavedSender && sender.isNotBlank() &&
        sender.firstOrNull()?.let { it == '+' || it.isDigit() } != true
    val plain = typing.isBlank() &&
        !chat.lastMessageIsDeleted &&
        !chat.lastMessageType.startsWith("VIEW_ONCE") &&
        !chat.lastMessagePreview.startsWith("View once") &&
        !chat.lastMessagePreview.startsWith("Opened") &&
        !base.contains(" reacted ")
    if (!plain) return ChatRowPreview(sender, tilde, null, base)

    val isCall = chat.lastMessageType == "CALL" || chat.lastMessagePreview.startsWith("📞 ")
    if (isCall) {
        val info = com.wa.beastclient.ui.components.parseCallLog(
            MessageEntity(
                id = chat.lastMessageId?.ifBlank { null } ?: chat.jid,
                chatJid = chat.jid,
                senderJid = "",
                isFromMe = chat.lastMessageFromMe,
                timestamp = chat.lastMessageTimestamp,
                body = chat.lastMessagePreview.removePrefix("📞").trim().replace(" · ", "|"),
                msgType = "CALL"
            )
        )
        val icon = when {
            info.isMissed && info.isVideo -> ChatPreviewIcon.VIDEO_CALL_MISSED
            info.isMissed -> ChatPreviewIcon.CALL_MISSED
            info.isVideo && info.isOutgoing -> ChatPreviewIcon.VIDEO_CALL_OUT
            info.isVideo -> ChatPreviewIcon.VIDEO_CALL_IN
            info.isOutgoing -> ChatPreviewIcon.CALL_OUT
            else -> ChatPreviewIcon.CALL_IN
        }
        // WhatsApp shows only the call's title here: "Voice call", "Missed video call".
        val title = when {
            info.isMissed && !info.title.contains("Missed", ignoreCase = true) &&
                info.title == appString(R.string.chat_video_call) -> appString(R.string.call_state_missed_video_call)
            info.isMissed && !info.title.contains("Missed", ignoreCase = true) &&
                info.title == appString(R.string.chat_voice_call) -> appString(R.string.call_state_missed_voice_call)
            else -> info.title
        }
        return ChatRowPreview(sender, tilde, icon, title)
    }

    val icon = when (chat.lastMessageType) {
        "PTT" -> ChatPreviewIcon.VOICE
        "AUDIO" -> ChatPreviewIcon.AUDIO
        "IMAGE" -> ChatPreviewIcon.PHOTO
        "VIDEO" -> ChatPreviewIcon.VIDEO
        "GIF" -> ChatPreviewIcon.GIF
        "DOCUMENT" -> ChatPreviewIcon.DOCUMENT
        "STICKER" -> ChatPreviewIcon.STICKER
        "LOCATION" -> ChatPreviewIcon.LOCATION
        "POLL" -> ChatPreviewIcon.POLL
        else -> null
    } ?: return ChatRowPreview(sender, tilde, null, base)

    val text = when (icon) {
        // WhatsApp shows just the length: "[mic] 0:06".
        ChatPreviewIcon.VOICE -> VOICE_DURATION_REGEX.find(chat.lastMessagePreview)?.groupValues?.get(1)
            ?.takeIf { it != "0:00" }
            ?: stripPreviewEmoji(appString(R.string.home_voice_message))
        ChatPreviewIcon.GIF -> stripPreviewEmoji(base).ifBlank { "GIF" }
        else -> stripPreviewEmoji(base)
    }
    return ChatRowPreview(sender, tilde, icon, text)
}

@OptIn(ExperimentalFoundationApi::class)
/**
 * Separate Archived chats screen body. Shows only archived chats, like the official app,
 * instead of mixing them into the main Home list.
 */
@Composable
private fun ArchivedChatsContent(
    chats: List<ChatEntity>,
    emptyText: String,
    selectedChatJids: Set<String>,
    singleSelectedChatJid: String?,
    compactRows: Boolean,
    homeAppearance: HomeAppearanceConfig,
    reducedMotion: Boolean,
    showSeconds: Boolean,
    hideStealthBadges: Boolean,
    background: Color,
    bottomPadding: Dp,
    onRowBoundsChanged: (String, Rect) -> Unit,
    onAvatarClick: (ChatEntity) -> Unit,
    onChatClick: (ChatEntity) -> Unit,
    onChatLongClick: (ChatEntity) -> Unit
) {
    val colors = LocalWaColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            // Swallow touches so nothing behind this screen reacts to taps or swipes.
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        if (chats.isEmpty()) {
            Text(
                text = emptyText,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = bottomPadding)
            ) {
                items(chats, key = { "archived_${it.jid}" }) { chat ->
                    Column(
                        modifier = Modifier.then(
                            if (reducedMotion) Modifier
                            else Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = com.wa.beastclient.ui.motion.WuppMotion.springLayout(
                                    androidx.compose.ui.unit.IntOffset.VisibilityThreshold
                                ),
                                fadeOutSpec = null
                            )
                        )
                    ) {
                        ChatListRow(
                            chat = chat,
                            selected = chat.jid == singleSelectedChatJid || chat.jid in selectedChatJids,
                            compactRows = compactRows,
                            homeAppearance = homeAppearance,
                            reducedMotion = reducedMotion,
                            showSeconds = showSeconds,
                            hideStealthBadges = hideStealthBadges,
                            onAvatarClick = { onAvatarClick(chat) },
                            onRowClick = { onChatClick(chat) },
                            onRowLongClick = { onChatLongClick(chat) },
                            onBoundsChanged = { rect -> onRowBoundsChanged(chat.jid, rect) }
                        )
                        if (homeAppearance.showRowDividers) {
                            HorizontalDivider(
                                color = colors.divider.copy(alpha = 0.65f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = (homeAppearance.avatarSizeDp + 26).dp, end = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val LAST_SEEN_PILL_MAX_AGE_MS = 24L * 60 * 60 * 1000

@Composable
internal fun ChatListRow(
    chat: ChatEntity,
    selected: Boolean = false,
    compactRows: Boolean = false,
    homeAppearance: HomeAppearanceConfig = HomeAppearanceConfig(),
    reducedMotion: Boolean = false,
    showSeconds: Boolean = false,
    hideStealthBadges: Boolean = false,
    onAvatarClick: () -> Unit,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit = {},
    onBoundsChanged: (Rect) -> Unit = {},
    // Typing, online, last seen, draft and @mention, from this chat's own small flow (Part A3.6).
    live: com.wa.beastclient.ui.components.ChatRowLive =
        com.wa.beastclient.ui.components.rememberChatRowLive(chat.jid, chat.isGroup).value
) {
    val draftText = live.draft
    val hasUnreadMention = live.hasUnreadMention
    val typing = live.typing
    // The unread badge pops in when a chat gets its first unread message and bumps when the count
    // goes up while the row is on screen (Part C3 H2). Rows scrolling into view don't pop.
    val badgeScale = remember(chat.jid) { Animatable(1f) }
    var lastUnreadSeen by remember(chat.jid) { mutableIntStateOf(chat.unreadCount) }
    LaunchedEffect(chat.jid, chat.unreadCount) {
        val previous = lastUnreadSeen
        lastUnreadSeen = chat.unreadCount
        if (!reducedMotion && chat.unreadCount > previous) {
            badgeScale.snapTo(unreadBadgePopStartScale(previous))
            badgeScale.animateTo(1f, WuppMotion.springPop())
        }
    }
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val homeAccent = homeAppearance.accentStyle.resolve(colors.isDark)
    val selfChat = LocalSelfChatIdentity.current
    val isSelfChat = !chat.isGroup && selfChat.isSelfChat(chat.jid)
    val rowInteraction = remember { MutableInteractionSource() }
    val cardBaseBg = if (homeAppearance.surfaceTone == HomeSurfaceTone.ELEVATED_CARDS) {
        if (colors.isDark) Color(0xFF191E26) else Color.White
    } else {
        Color.Transparent
    }
    val rowBg by animateColorAsState(
        targetValue = if (selected) homeAccent.copy(alpha = 0.16f) else cardBaseBg,
        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastEffectsSpec(), reducedMotion),
        label = "chat_row_selection_bg"
    )
    val rowRadius by animateDpAsState(
        targetValue = if (selected) 20.dp else if (homeAppearance.surfaceTone == HomeSurfaceTone.ELEVATED_CARDS) 16.dp else 14.dp,
        animationSpec = WuppMotion.orNone(MaterialTheme.motionScheme.fastSpatialSpec(), reducedMotion),
        label = "chat_row_radius"
    )
    val avatarSize = if (compactRows) minOf(46, homeAppearance.avatarSizeDp).dp else homeAppearance.avatarSizeDp.dp
    val rowVerticalPad = if (compactRows) minOf(6f, homeAppearance.rowDensity.verticalPadDp).dp else homeAppearance.rowDensity.verticalPadDp.dp
    val rowHeight = (avatarSize.value + rowVerticalPad.value * 2f + if (homeAppearance.previewMaxLines > 1) 14f else 4f).dp
    val editorialRows = homeAppearance.layoutPreset == HomeLayoutPreset.EDITORIAL
    val airyRows = homeAppearance.layoutPreset == HomeLayoutPreset.AIRY

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .prewarmChatOnPressDown(chatJid = chat.jid, enabled = !selected)
            .onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
            .then(if (reducedMotion) Modifier else Modifier.expressivePressScale(rowInteraction, pressedScale = 0.985f))
            .padding(
                horizontal = if (selected || homeAppearance.surfaceTone == HomeSurfaceTone.ELEVATED_CARDS) 8.dp else 0.dp,
                vertical = if (homeAppearance.surfaceTone == HomeSurfaceTone.ELEVATED_CARDS) 3.dp else 1.dp
            )
            .clip(RoundedCornerShape(rowRadius))
            .height(rowHeight)
            .background(rowBg)
            .then(
                if (selected) {
                    Modifier.border(
                        1.dp,
                        homeAccent.copy(alpha = 0.35f),
                        RoundedCornerShape(rowRadius)
                    )
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                interactionSource = rowInteraction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onRowClick,
                onLongClick = onRowLongClick
            )
            .padding(horizontal = if (selected) 10.dp else 14.dp, vertical = rowVerticalPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (editorialRows) {
            // Editorial rows have no avatar; a short bar marks unread chats instead.
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(avatarSize * 0.62f)
                    .clip(RoundedCornerShape(WuppRadius.XSmall))
                    .background(if (chat.unreadCount > 0 || selected) homeAccent else Color.Transparent)
            )
        }
        val avatarMorphShape = com.wa.beastclient.ui.components.rememberAvatarSelectionMorphShape(selected = selected)
        if (!editorialRows) Box(
            modifier = Modifier
                .size(avatarSize)
                .combinedClickable(
                    onClick = onAvatarClick,
                    onLongClick = onRowLongClick
                )
        ) {
            Box(modifier = Modifier.clip(avatarMorphShape)) {
                ContactAvatar(
                    jid = chat.jid,
                    avatarPath = chat.avatarPath,
                    isGroup = chat.isGroup,
                    size = avatarSize
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(colors.brightGreen)
                        .border(2.dp, colors.appSurface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = appString(R.string.home_appearance_selected),
                        tint = colors.brightGreen.contrastingContentColor(),
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else if (live.isOnline && !hideStealthBadges) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(colors.brightGreen)
                        .border(2.dp, colors.appSurface, CircleShape)
                )
            }
        }

        Spacer(modifier = Modifier.width(if (editorialRows) 10.dp else 12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (compactRows) 1.5.dp else 3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Meta AI gets a small verified mark after its name, like WhatsApp (Wupp's own
                // Material icon, not WhatsApp's artwork).
                val isMetaAiChat = !chat.isGroup &&
                    com.wa.beastclient.core.service.MetaAiJids.isMetaAi(chat.jid, chat.name)
                val contactsByJid = LocalContactsByJid.current
                val lidToPn = LocalLidToPn.current
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSelfChat) {
                            selfChatTitle(chat, selfChat)
                        } else {
                            chatListTitle(
                                chat = chat,
                                unsaved = normalizeSenderJid(chat.jid) in LocalUnsavedPrivateChats.current,
                                contactsByJid = contactsByJid,
                                lidToPn = lidToPn
                            )
                        },
                        color = colors.textPrimary,
                        fontWeight = when {
                            airyRows -> if (chat.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal
                            chat.unreadCount > 0 && homeAppearance.boldUnreadTitles -> FontWeight.Bold
                            else -> FontWeight.SemiBold
                        },
                        fontFamily = if (editorialRows) androidx.compose.ui.text.font.FontFamily.Serif else null,
                        fontSize = ((if (compactRows) 15f else 16f) * homeAppearance.titleScale).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMetaAiChat) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = appString(R.string.home_verified_badge),
                            tint = colors.blueTick,
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(16.dp)
                        )
                    }
                }
                // Room between a long name's "…" and the time, so they never touch.
                Spacer(modifier = Modifier.width(12.dp))
                // "28 minutes ago" from the last seen WhatsApp already sent for this contact (#381).
                // Shown for a day; nothing extra is asked from the server for it.
                val lastSeenNow = System.currentTimeMillis()
                val lastSeen = live.lastSeenOr(chat.lastSeen)
                if (!chat.isGroup && !live.isOnline && !hideStealthBadges &&
                    lastSeen > 0L && lastSeenNow - lastSeen in 0..LAST_SEEN_PILL_MAX_AGE_MS
                ) {
                    Text(
                        text = remember(lastSeen, lastSeenNow / 60_000L) {
                            android.text.format.DateUtils.getRelativeTimeSpanString(
                                lastSeen,
                                lastSeenNow,
                                android.text.format.DateUtils.MINUTE_IN_MILLIS,
                                android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE
                            ).toString()
                        },
                        fontSize = WuppTextSize.Caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.textSecondary.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = com.wa.beastclient.ui.components.formatChatListTime(chat.lastMessageTimestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current),
                    fontFamily = mono,
                    fontSize = WuppTextSize.Label,
                    color = if (chat.unreadCount > 0) homeAccent else colors.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isViewOncePreview = chat.lastMessageType.startsWith("VIEW_ONCE") ||
                    chat.lastMessagePreview.startsWith("View once")

                val showDraft = draftText.isNotBlank() && typing.isBlank()
                val unsavedSender = chat.jid in LocalUnsavedGroupSenders.current
                val rowPreview = remember(chat, unsavedSender, typing, live.typingSender) {
                    resolveChatRowPreview(chat, unsavedSender, typing, live.typingSender)
                }
                if (typing.isBlank() && !showDraft) {
                    if (rowPreview.icon?.isCall == true) {
                        // Calls show no ticks, like WhatsApp.
                    } else if (chat.lastMessageIsDeleted) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_sweep),
                            contentDescription = null,
                            tint = colors.antiDeleteRed,
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(14.dp)
                        )
                    } else if (chat.lastMessageFromMe) {
                        DeliveryTickIcon(
                            status = if (isSelfChat) selfChatTickStatus(chat.lastMessageStatus) else chat.lastMessageStatus,
                            mutedColor = colors.textSecondary,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    if (!chat.lastMessageIsDeleted && isViewOncePreview) {
                        Icon(
                            painter = painterResource(R.drawable.ic_view_once),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .padding(end = 5.dp)
                                .size(15.dp)
                        )
                    }
                }

                if (showDraft) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = homeAccent, fontWeight = FontWeight.Medium)) {
                                append(appString(R.string.home_draft))
                            }
                            append(draftText.replace('\n', ' ').trim())
                        },
                        color = colors.textSecondary,
                        fontSize = (13.5f * homeAppearance.subtitleScale).sp,
                        maxLines = homeAppearance.previewMaxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    // #497: the picked emoji style shows in the list too.
                    val emojiFamily = com.wa.beastclient.ui.theme.LocalWuppEmojiFontFamily.current
                    val styledSubtitle = remember(rowPreview, emojiFamily) {
                        buildAnnotatedString {
                            if (rowPreview.sender.isNotBlank()) {
                                append(if (rowPreview.unsavedSender) "~ ${rowPreview.sender}: " else "${rowPreview.sender}: ")
                            }
                            if (rowPreview.icon != null) appendInlineContent(CHAT_PREVIEW_ICON_ID, "\u200B")
                            append(rowPreview.text)
                        }.withEmojiFont(emojiFamily)
                    }
                    val previewIcon = rowPreview.icon
                    val previewFontSize = (13.5f * homeAppearance.subtitleScale).sp
                    val inlineIcons = if (previewIcon == null) emptyMap() else mapOf(
                        CHAT_PREVIEW_ICON_ID to androidx.compose.foundation.text.InlineTextContent(
                            androidx.compose.ui.text.Placeholder(
                                width = previewFontSize * 1.42f,
                                height = previewFontSize * 1.2f,
                                placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter
                            )
                        ) {
                            ChatPreviewIconGlyph(
                                icon = previewIcon,
                                tint = chatPreviewIconTint(previewIcon, chat, homeAccent, colors)
                            )
                        }
                    )
                    Text(
                        text = styledSubtitle,
                        inlineContent = inlineIcons,
                        color = when {
                            typing.isNotBlank() -> homeAccent
                            chat.lastMessageIsDeleted -> colors.antiDeleteRed
                            else -> colors.textSecondary
                        },
                        fontSize = (13.5f * homeAppearance.subtitleScale).sp,
                        maxLines = homeAppearance.previewMaxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (chat.isLocked) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = appString(R.string.home_filter_locked),
                            tint = colors.accentGreen,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (chat.isArchived) {
                        Icon(
                            imageVector = Icons.Rounded.Archive,
                            contentDescription = appString(R.string.home_archived_chats),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (chat.isMuted) {
                        Icon(
                            painter = painterResource(R.drawable.ic_notifications_off),
                            contentDescription = appString(R.string.per_chat_quick_controls_muted),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (chat.isPinned) {
                        // Wupp-only pins (#352) use the accent so they stand apart from WhatsApp pins.
                        val localPin = chat.pinOrder < 0L
                        Icon(
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = if (localPin) appString(R.string.local_pin_label) else appString(R.string.message_info_pinned),
                            tint = if (localPin) homeAccent else colors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (hasUnreadMention) {
                        Icon(
                            imageVector = Icons.Rounded.AlternateEmail,
                            contentDescription = appString(R.string.home_unread_mention),
                            tint = homeAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (chat.unreadCount > 0) {
                        when (homeAppearance.unreadBadgeStyle) {
                            HomeBadgeStyle.SOLID_PILL -> {
                                // WhatsApp's badge: a round accent dot that grows into a pill
                                // for longer counts, with plain (not mono) numbers.
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = badgeScale.value
                                            scaleY = badgeScale.value
                                        }
                                        .defaultMinSize(minWidth = 21.dp, minHeight = 21.dp)
                                        .clip(CircleShape)
                                        .background(homeAccent)
                                        .padding(horizontal = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // The number rolls: up when it grows, down when it drops.
                                    AnimatedContent(
                                        targetState = chat.unreadCount,
                                        transitionSpec = {
                                            if (reducedMotion) {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            } else {
                                                val up = targetState > initialState
                                                (slideInVertically(WuppMotion.enter(WuppMotion.SHORT_MS)) { h -> if (up) h else -h } +
                                                    fadeIn(WuppMotion.fade(WuppMotion.SHORT_MS))) togetherWith
                                                    (slideOutVertically(WuppMotion.exit(WuppMotion.SHORT_MS)) { h -> if (up) -h else h } +
                                                        fadeOut(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.SHORT_MS))))
                                            }
                                        },
                                        contentAlignment = Alignment.Center,
                                        label = "unread_count_roll"
                                    ) { count ->
                                        Text(
                                            text = if (count > 999) "999+" else count.toString(),
                                            color = homeAccent.contrastingContentColor(),
                                            fontSize = WuppTextSize.Label,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            HomeBadgeStyle.SOFT_TINT -> {
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = badgeScale.value
                                            scaleY = badgeScale.value
                                        }
                                        .clip(RoundedCornerShape(WuppRadius.Medium))
                                        .background(homeAccent.copy(alpha = 0.18f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (chat.unreadCount > 999) "999+" else chat.unreadCount.toString(),
                                        color = homeAccent,
                                        fontSize = WuppTextSize.Caption,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = mono
                                    )
                                }
                            }
                            HomeBadgeStyle.MINIMAL_DOT -> {
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            scaleX = badgeScale.value
                                            scaleY = badgeScale.value
                                        }
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(homeAccent)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val CHAT_PREVIEW_ICON_ID = "chat_preview_icon"

/**
 * Colour of the small icon before a chat's last message. A voice note is green until it's
 * played and blue after, like WhatsApp; one you sent stays grey until it's played.
 */
internal fun chatPreviewIconTint(
    icon: ChatPreviewIcon,
    chat: ChatEntity,
    accent: Color,
    colors: com.wa.beastclient.ui.theme.WaColors
): Color = when {
    icon.isMissedCall -> colors.antiDeleteRed
    icon == ChatPreviewIcon.VOICE && chat.lastMessageStatus == "PLAYED" -> colors.blueTick
    icon == ChatPreviewIcon.VOICE && !chat.lastMessageFromMe -> accent
    else -> colors.textSecondary
}

@Composable
private fun ChatPreviewIconGlyph(icon: ChatPreviewIcon, tint: Color) {
    val vector = when (icon) {
        ChatPreviewIcon.VOICE -> Icons.Rounded.Mic
        ChatPreviewIcon.AUDIO -> Icons.Rounded.Headphones
        ChatPreviewIcon.PHOTO -> Icons.Rounded.PhotoCamera
        ChatPreviewIcon.VIDEO -> Icons.Rounded.Videocam
        ChatPreviewIcon.GIF -> Icons.Rounded.Gif
        ChatPreviewIcon.DOCUMENT -> Icons.Rounded.Description
        ChatPreviewIcon.STICKER -> Icons.Rounded.EmojiEmotions
        ChatPreviewIcon.LOCATION -> Icons.Rounded.LocationOn
        ChatPreviewIcon.POLL -> Icons.Rounded.Poll
        ChatPreviewIcon.CALL_IN -> Icons.AutoMirrored.Rounded.PhoneCallback
        ChatPreviewIcon.CALL_OUT -> Icons.AutoMirrored.Rounded.PhoneForwarded
        ChatPreviewIcon.CALL_MISSED -> Icons.AutoMirrored.Rounded.PhoneMissed
        ChatPreviewIcon.VIDEO_CALL_IN, ChatPreviewIcon.VIDEO_CALL_OUT -> Icons.Rounded.Videocam
        ChatPreviewIcon.VIDEO_CALL_MISSED -> Icons.Rounded.MissedVideoCall
    }
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.CenterStart
    ) {
        // Filled like WhatsApp's; thin outlined glyphs from the icon pack get lost at text size.
        androidx.compose.material3.Icon(
            imageVector = vector,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.fillMaxHeight().aspectRatio(1f)
        )
    }
}

@Composable
private fun ChannelsTabContent(
    channels: List<ChatEntity>,
    searchQuery: String,
    listState: LazyListState,
    bottomPadding: Dp = 96.dp,
    selectedChatJids: Set<String> = emptySet(),
    singleSelectedChatJid: String? = null,
    onRowBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onChannelLongClick: (ChatEntity) -> Unit = {},
    onDismissSelection: () -> Unit = {},
    onOpenChannel: (ChatEntity) -> Unit
) {
    val colors = LocalWaColors.current
    val filteredChannels = remember(channels, searchQuery) {
        filterChannelsByQuery(channels, searchQuery)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (singleSelectedChatJid != null && selectedChatJids.isEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissSelection
                    )
                } else Modifier
            ),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + 16.dp)
    ) {
        item(key = "channels_tab_header") {
            Text(
                text = stringResource(R.string.nav_channels),
                fontWeight = FontWeight.Bold,
                fontSize = WuppTextSize.Headline,
                color = colors.textPrimary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        if (filteredChannels.isEmpty()) {
            item(key = "channels_tab_empty") {
                Text(
                    text = if (searchQuery.isBlank()) {
                        appString(R.string.ui_home_subscribed_channels_will_appear_here)
                    } else {
                        appString(R.string.home_no_channels_matching, searchQuery.trim())
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        } else {
            items(filteredChannels, key = { "channel_tab_${it.jid}" }) { ch ->
                val isSelected = ch.jid == singleSelectedChatJid || ch.jid in selectedChatJids
                ChannelListRow(
                    channel = ch,
                    selected = isSelected,
                    onClick = { onOpenChannel(ch) },
                    onLongClick = { onChannelLongClick(ch) },
                    onBoundsChanged = { rect -> onRowBoundsChanged(ch.jid, rect) }
                )
            }
        }
    }
}

@Composable
private fun UpdatesStatusTab(
    statuses: List<StatusEntity>,
    channels: List<ChatEntity>,
    allChats: List<ChatEntity>,
    allContacts: List<ContactEntity> = emptyList(),
    hiddenLockedJids: Set<String> = emptySet(),
    preferPhonebookNames: Boolean = false,
    ownJid: String = "",
    searchQuery: String,
    listState: LazyListState,
    bottomPadding: Dp = 96.dp,
    verticalStatusLayout: Boolean = false,
    hideChannels: Boolean = false,
    hideMutedStatuses: Boolean = true,
    mutedStatusJids: Set<String> = emptySet(),
    lidToPn: Map<String, String> = emptyMap(),
    showSeconds: Boolean = false,
    selectedChatJids: Set<String> = emptySet(),
    singleSelectedChatJid: String? = null,
    onRowBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onChannelLongClick: (ChatEntity) -> Unit = {},
    onDismissSelection: () -> Unit = {},
    onSearchChange: (String) -> Unit = {},
    onOpenStatus: (StatusEntity) -> Unit,
    onToggleMuteStatusSender: (String, Boolean) -> Unit = { _, _ -> },
    onAddStatus: (StatusComposerMode) -> Unit,
    onOpenChannel: (ChatEntity) -> Unit,
    /** True while this tab is the one on screen with nothing covering it. */
    cardVideosAllowed: Boolean = false
) {
    val colors = LocalWaColors.current
    val (chatsByJid, chatsByUser) = remember(allChats) { buildStatusChatLookup(allChats) }
    val (contactsByJid, contactsByUser) = remember(allContacts) { buildStatusContactLookup(allContacts) }
    val statusContext = LocalContext.current
    remember(statusContext) { com.wa.beastclient.core.service.LocallySeenStatuses.ensureLoaded(statusContext) }
    val locallySeenStatuses by com.wa.beastclient.core.service.LocallySeenStatuses.ids.collectAsStateWithLifecycle()
    val (ownStatuses, contactStatuses) = remember(statuses, ownJid) {
        partitionOwnAndContactStatuses(
            statuses,
            ownJid,
            filterExpired = true,
            keepWindowMs = com.wa.beastclient.domain.stealth.StealthMatrixManager.statusKeepWindowMs()
        )
    }
    val latestOwnStatus = remember(ownStatuses) { ownStatuses.maxByOrNull { it.timestamp } }
    val ownAvatarPath = remember(ownJid, chatsByJid, chatsByUser, lidToPn) {
        if (ownJid.isBlank()) null else resolveStatusSenderChat(ownJid, chatsByJid, chatsByUser, lidToPn)?.avatarPath
    }
    val nonLockedContactStatuses = remember(contactStatuses, hiddenLockedJids) {
        if (hiddenLockedJids.isEmpty()) contactStatuses else contactStatuses.filter { st ->
            val norm = normalizeStatusSenderJid(st.senderJid)
            val bare = norm.substringBefore("@").trim()
            st.senderJid !in hiddenLockedJids && norm !in hiddenLockedJids && bare !in hiddenLockedJids
        }
    }
    var pendingMuteTarget by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    val mutedStatusSenderCount = remember(nonLockedContactStatuses, chatsByJid, chatsByUser, lidToPn, mutedStatusJids) {
        nonLockedContactStatuses
            .asSequence()
            .filter { st -> isStatusSenderMuted(st.senderJid, chatsByJid, chatsByUser, lidToPn, mutedStatusJids) }
            .map { st -> normalizeStatusSenderJid(st.senderJid) }
            .distinct()
            .count()
    }
    val groupedStatuses = remember(
        nonLockedContactStatuses,
        allChats,
        allContacts,
        hideMutedStatuses,
        mutedStatusJids,
        lidToPn,
        preferPhonebookNames,
        searchQuery,
        locallySeenStatuses
    ) {
        val visibleStatuses = if (!hideMutedStatuses) {
            nonLockedContactStatuses
        } else {
            nonLockedContactStatuses.filterNot { st ->
                isStatusSenderMuted(st.senderJid, chatsByJid, chatsByUser, lidToPn, mutedStatusJids)
            }
        }
        val q = searchQuery.trim().lowercase()
        val summaries = buildContactStatusSummaries(visibleStatuses, locallySeenStatuses)
        if (q.isEmpty()) summaries
        else summaries.filter { summary ->
            val st = summary.representativeStatus
            val senderChat = resolveStatusSenderChat(st.senderJid, chatsByJid, chatsByUser, lidToPn)
            val norm = normalizeStatusSenderJid(st.senderJid)
            val senderContact = contactsByJid[st.senderJid] ?: contactsByJid[norm] ?: contactsByUser[norm.substringBefore("@").trim()]
            val name = resolveStatusDisplayName(st.senderJid, st.senderName, senderChat, senderContact, preferPhonebookNames)
            name.lowercase().contains(q) || summary.items.any { it.caption.lowercase().contains(q) }
        }
    }
    val filteredChannels = remember(channels, searchQuery) {
        filterChannelsByQuery(channels, searchQuery)
    }
    val iosCircleBg = if (colors.isDark) Color(0xFF1F2024) else Color(0xFFEBEBF0)

    pendingMuteTarget?.let { (targetSenderJid, targetName, currentlyMuted) ->
        AlertDialog(
            onDismissRequest = { pendingMuteTarget = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = if (currentlyMuted) {
                        "Unmute $targetName's statuses?"
                    } else {
                        "Mute $targetName's statuses?"
                    },
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = if (currentlyMuted) {
                        "New status updates from $targetName will appear in your Updates tab again."
                    } else {
                        "New status updates from $targetName will be hidden unless you tap Show Muted."
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onToggleMuteStatusSender(targetSenderJid, currentlyMuted)
                        pendingMuteTarget = null
                    }
                ) {
                    Text(
                        text = if (currentlyMuted) {
                            appString(R.string.chat_action_unmute)
                        } else {
                            appString(R.string.chat_action_mute)
                        },
                        color = colors.accentGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMuteTarget = null }) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = colors.textSecondary
                    )
                }
            }
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (singleSelectedChatJid != null && selectedChatJids.isEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissSelection
                    )
                } else Modifier
            ),
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
    ) {
        item(key = "updates_ios_search") {
            IosInlineSearchBar(
                query = searchQuery,
                onQueryChange = onSearchChange,
                placeholder = appString(R.string.ui_home_appearance_search)
            )
        }

        item(key = "updates_status_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ui_home_status),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Headline,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val toggleBg = if (hideMutedStatuses) iosCircleBg else colors.accentGreen.copy(alpha = 0.16f)
                    val toggleTint = if (hideMutedStatuses) colors.textSecondary else colors.accentGreen
                    val toggleLabel = if (hideMutedStatuses) {
                        stringResource(R.string.status_show_muted)
                    } else {
                        stringResource(R.string.status_hide_muted)
                    }
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(toggleBg)
                            .clickable {
                                StealthMatrixManager.setHideMutedStatuses(!hideMutedStatuses)
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (hideMutedStatuses) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = toggleLabel,
                            tint = toggleTint,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (mutedStatusSenderCount > 0) "$toggleLabel ($mutedStatusSenderCount)" else toggleLabel,
                            color = toggleTint,
                            fontSize = WuppTextSize.Caption,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(iosCircleBg)
                            .clickable { onAddStatus(StatusComposerMode.MEDIA) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_camera_reply),
                            contentDescription = appString(R.string.home_camera_status),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(iosCircleBg)
                            .clickable { onAddStatus(StatusComposerMode.TEXT) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = appString(R.string.home_text_status),
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (verticalStatusLayout) {
            item(key = "updates_my_status_vertical") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (latestOwnStatus != null) {
                                onOpenStatus(latestOwnStatus)
                            } else {
                                onAddStatus(StatusComposerMode.MEDIA)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(50.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .then(
                                    if (latestOwnStatus != null) {
                                        Modifier
                                            .border(2.dp, if (latestOwnStatus.isRevoked) colors.antiDeleteRed else colors.brightGreen, CircleShape)
                                            .padding(2.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                                .background(Color(0xFF4A2531)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ownJid.isNotBlank() && !ownAvatarPath.isNullOrBlank()) {
                                ContactAvatar(
                                    jid = ownJid,
                                    avatarPath = ownAvatarPath,
                                    isGroup = false,
                                    size = 44.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = Color(0xFFF48FB1),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(19.dp)
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .background(colors.brightGreen)
                                .border(2.dp, colors.appSurface, CircleShape)
                                .clickable { onAddStatus(StatusComposerMode.MEDIA) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = appString(R.string.home_add_status),
                                tint = colors.brightGreen.contrastingContentColor(),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.status_my_status),
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = WuppTextSize.Title
                        )
                        Text(
                            text = if (latestOwnStatus != null) {
                                buildString {
                                    append(formatMessageClock(latestOwnStatus.timestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current))
                                    if (latestOwnStatus.isRevoked) {
                                        append(" · ")
                                        append(
                                            formatDeletedLabel(
                                                deletedAtMs = latestOwnStatus.revokedAt,
                                                fallbackTimestampMs = latestOwnStatus.timestamp,
                                                includeSeconds = showSeconds,
                                                use24Hour = LocalWuppUse24Hour.current
                                            )
                                        )
                                    }
                                    if (ownStatuses.size > 1) {
                                        append(" · ${ownStatuses.size}")
                                    }
                                }
                            } else {
                                stringResource(R.string.status_add_update)
                            },
                            color = if (latestOwnStatus?.isRevoked == true) colors.antiDeleteRed else colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (groupedStatuses.isEmpty()) {
                item(key = "updates_status_empty_vertical") {
                    Text(
                        text = stringResource(R.string.home_empty_updates),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            } else {
                items(groupedStatuses, key = { "status_vert_${it.senderKey}" }) { summary ->
                    val st = summary.representativeStatus
                    val senderChat = resolveStatusSenderChat(st.senderJid, chatsByJid, chatsByUser, lidToPn)
                    val norm = normalizeStatusSenderJid(st.senderJid)
                    val senderContact = contactsByJid[st.senderJid] ?: contactsByJid[norm] ?: contactsByUser[norm.substringBefore("@").trim()]
                    val displayName = resolveStatusDisplayName(st.senderJid, st.senderName, senderChat, senderContact, preferPhonebookNames)
                    val senderMuted = isStatusSenderMuted(st.senderJid, chatsByJid, chatsByUser, lidToPn, mutedStatusJids)
                    val ringColor = when {
                        summary.hasRevoked -> colors.antiDeleteRed
                        summary.hasUnviewed -> colors.brightGreen
                        else -> colors.textSecondary.copy(alpha = 0.55f)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onOpenStatus(st) },
                                onLongClick = { pendingMuteTarget = Triple(st.senderJid, displayName, senderMuted) }
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .border(2.dp, ringColor, CircleShape)
                                .padding(3.dp)
                        ) {
                            ContactAvatar(
                                jid = senderChat?.jid ?: st.senderJid,
                                avatarPath = senderChat?.avatarPath,
                                isGroup = false,
                                size = 46.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = displayName,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = WuppTextSize.Title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (senderMuted) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsOff,
                                        contentDescription = appString(R.string.chat_action_mute),
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = buildString {
                                    append(formatMessageClock(st.timestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current))
                                    if (st.isRevoked) {
                                        append(" · ")
                                        append(
                                            formatDeletedLabel(
                                                deletedAtMs = st.revokedAt,
                                                fallbackTimestampMs = st.timestamp,
                                                includeSeconds = showSeconds,
                                                use24Hour = LocalWuppUse24Hour.current
                                            )
                                        )
                                    }
                                    if (st.caption.isNotBlank()) {
                                        append(" · ")
                                        append(st.caption)
                                    }
                                },
                                color = if (st.isRevoked) colors.antiDeleteRed else colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "updates_status_cards_row") {
                val rowState = rememberLazyListState()
                // Every downloaded video card that's on screen plays, muted and looping (up to
                // four at once). Off in Smooth mode, Battery Saver, reduced motion and in the
                // background; paused on its current frame while either list scrolls.
                val cardContext = LocalContext.current
                val smoothMode = com.wa.beastclient.ui.theme.LocalWuppSmoothMode.current
                val rowLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                val lifecycleState by rowLifecycle.currentStateFlow.collectAsStateWithLifecycle()
                val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
                val powerSave = remember(resumed) {
                    cardContext.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
                }
                val videosOn = cardVideosAllowed && resumed && !smoothMode && !powerSave
                val videoCardKeys = remember(groupedStatuses, latestOwnStatus) {
                    buildSet<Any> {
                        if (latestOwnStatus != null && StatusPreview.isVideo(latestOwnStatus.msgType, latestOwnStatus.mimeType)) {
                            add("add_status_card")
                        }
                        groupedStatuses.forEach { summary ->
                            val st = summary.representativeStatus
                            if (StatusPreview.isVideo(st.msgType, st.mimeType)) add("status_card_${summary.senderKey}")
                        }
                    }
                }
                val currentVideoCardKeys by rememberUpdatedState(videoCardKeys)
                val playingCardKeys by remember(rowState) {
                    derivedStateOf {
                        val info = rowState.layoutInfo
                        StatusPreview.playingCardKeys(
                            StatusPreview.cardsInView(
                                info.visibleItemsInfo.map { StatusPreview.CardSlot(it.key, it.offset, it.size) },
                                info.viewportStartOffset,
                                info.viewportEndOffset
                            ),
                            currentVideoCardKeys
                        )
                    }
                }
                val cardVideosRunning = !rowState.isScrollInProgress && !listState.isScrollInProgress
                LazyRow(
                    state = rowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "add_status_card") {
                        AddStatusStoryCard(
                            latestOwnStatus = latestOwnStatus,
                            ownJid = ownJid,
                            ownAvatarPath = ownAvatarPath,
                            onOpenOwnStatus = { latestOwnStatus?.let(onOpenStatus) },
                            onAddStatus = { onAddStatus(StatusComposerMode.MEDIA) },
                            playVideo = videosOn && "add_status_card" in playingCardKeys,
                            videoRunning = cardVideosRunning
                        )
                    }
                    items(groupedStatuses, key = { "status_card_${it.senderKey}" }) { summary ->
                        val st = summary.representativeStatus
                        val senderChat = resolveStatusSenderChat(st.senderJid, chatsByJid, chatsByUser, lidToPn)
                        val norm = normalizeStatusSenderJid(st.senderJid)
                        val senderContact = contactsByJid[st.senderJid] ?: contactsByJid[norm] ?: contactsByUser[norm.substringBefore("@").trim()]
                        val senderMuted = isStatusSenderMuted(st.senderJid, chatsByJid, chatsByUser, lidToPn, mutedStatusJids)
                        val senderTitle = resolveStatusDisplayName(st.senderJid, st.senderName, senderChat, senderContact, preferPhonebookNames)
                        StatusStoryCard(
                            status = st,
                            senderChat = senderChat,
                            senderContact = senderContact,
                            preferPhonebookNames = preferPhonebookNames,
                            hasUnviewed = summary.hasUnviewed,
                            hasRevoked = summary.hasRevoked,
                            isMuted = senderMuted,
                            onClick = { onOpenStatus(st) },
                            onLongClick = { pendingMuteTarget = Triple(st.senderJid, senderTitle, senderMuted) },
                            playVideo = videosOn && "status_card_${summary.senderKey}" in playingCardKeys,
                            videoRunning = cardVideosRunning
                        )
                    }
                }
            }
        }

        if (!hideChannels) {
            item(key = "updates_channels_header") {
                Text(
                    text = stringResource(R.string.nav_channels),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Headline,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(start = 16.dp, top = 22.dp, end = 16.dp, bottom = 6.dp)
                )
            }

            if (filteredChannels.isEmpty()) {
                item(key = "updates_channels_empty") {
                    Text(
                        text = stringResource(R.string.ui_home_subscribed_channels_will_appear_here),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            } else {
                items(filteredChannels, key = { "channel_${it.jid}" }) { ch ->
                    val isSelected = ch.jid == singleSelectedChatJid || ch.jid in selectedChatJids
                    ChannelListRow(
                        channel = ch,
                        selected = isSelected,
                        onClick = { onOpenChannel(ch) },
                        onLongClick = { onChannelLongClick(ch) },
                        onBoundsChanged = { rect -> onRowBoundsChanged(ch.jid, rect) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AddStatusStoryCard(
    latestOwnStatus: StatusEntity?,
    ownJid: String,
    ownAvatarPath: String?,
    onOpenOwnStatus: () -> Unit,
    onAddStatus: () -> Unit,
    playVideo: Boolean = false,
    videoRunning: Boolean = true
) {
    val colors = LocalWaColors.current
    val ownCardImage = rememberStatusCardImage(latestOwnStatus)
    val ownVideoFile = rememberStatusVideoFile(latestOwnStatus)
    val showOwnVideo = playVideo && ownVideoFile != null
    Box(
        modifier = Modifier
            .width(100.dp)
            .height(162.dp)
            .clip(RoundedCornerShape(WuppRadius.XLarge))
            .background(if (latestOwnStatus != null) Color(0xFF1A3438) else colors.elevatedBar)
            .border(
                width = if (latestOwnStatus != null) 1.dp else 0.5.dp,
                color = if (latestOwnStatus != null) colors.brightGreen.copy(alpha = 0.65f) else colors.textSecondary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(WuppRadius.XLarge)
            )
            .clickable {
                if (latestOwnStatus != null) onOpenOwnStatus() else onAddStatus()
            }
    ) {
        if (ownCardImage != null || showOwnVideo) {
            if (ownCardImage != null) {
                coil3.compose.AsyncImage(
                    model = ownCardImage,
                    contentDescription = stringResource(R.string.status_my_status),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (showOwnVideo && ownVideoFile != null) {
                StatusCardVideo(file = ownVideoFile, running = videoRunning, modifier = Modifier.fillMaxSize())
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        } else if (latestOwnStatus != null && latestOwnStatus.caption.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 34.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = latestOwnStatus.caption,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = WuppTextSize.Label,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = if (latestOwnStatus != null) {
                Modifier
                    .padding(8.dp)
                    .size(40.dp)
                    .align(Alignment.TopStart)
            } else {
                Modifier
                    .size(56.dp)
                    .align(Alignment.Center)
            }
        ) {
            val ringSize = if (latestOwnStatus != null) 38.dp else 54.dp
            Box(
                modifier = Modifier
                    .size(ringSize)
                    .clip(CircleShape)
                    .then(
                        if (latestOwnStatus != null) {
                            Modifier
                                .border(2.dp, if (latestOwnStatus.isRevoked) colors.antiDeleteRed else colors.brightGreen, CircleShape)
                                .padding(2.dp)
                        } else {
                            Modifier
                        }
                    )
                    .background(Color(0xFF4A2531)),
                contentAlignment = Alignment.Center
            ) {
                if (ownJid.isNotBlank() && !ownAvatarPath.isNullOrBlank()) {
                    ContactAvatar(
                        jid = ownJid,
                        avatarPath = ownAvatarPath,
                        isGroup = false,
                        size = ringSize - 4.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = Color(0xFFF48FB1),
                        modifier = Modifier.size(if (latestOwnStatus != null) 22.dp else 32.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(if (latestOwnStatus != null) 18.dp else 22.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(colors.brightGreen)
                    .border(2.dp, colors.elevatedBar, CircleShape)
                    .clickable(onClick = onAddStatus),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = appString(R.string.home_add_status),
                    tint = colors.brightGreen.contrastingContentColor(),
                    modifier = Modifier.size(if (latestOwnStatus != null) 11.dp else 14.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp, start = 8.dp, end = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (latestOwnStatus?.isRevoked == true) {
                Text(
                    text = formatDeletedLabel(
                        deletedAtMs = latestOwnStatus.revokedAt,
                        fallbackTimestampMs = latestOwnStatus.timestamp,
                        includeSeconds = LocalWuppShowSeconds.current,
                        use24Hour = LocalWuppUse24Hour.current
                    ),
                    color = Color(0xFFFF6B6B),
                    fontSize = WuppTextSize.Micro,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(Color(0xB344181A), RoundedCornerShape(WuppRadius.XSmall))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Text(
                text = if (latestOwnStatus != null) stringResource(R.string.status_my_status) else appString(R.string.home_add_status),
                color = if (latestOwnStatus != null) Color.White else colors.textPrimary,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

internal fun normalizeStatusSenderJid(rawJid: String): String {
    val trimmed = rawJid.trim()
    val atIdx = trimmed.indexOf('@')
    if (atIdx <= 0) return trimmed
    val user = trimmed.substring(0, atIdx).substringBefore(':')
    val server = trimmed.substring(atIdx + 1)
    return if (user.isNotBlank() && server.isNotBlank()) "$user@$server" else trimmed
}

private fun isPhoneLikeDisplayName(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return false
    var hasDigit = false
    for (ch in trimmed) {
        when {
            ch.isDigit() -> hasDigit = true
            ch == '+' || ch == '-' || ch == ' ' || ch == '(' || ch == ')' -> Unit
            else -> return false
        }
    }
    return hasDigit
}

private fun buildStatusChatLookup(
    allChats: List<ChatEntity>
): Pair<Map<String, ChatEntity>, Map<String, ChatEntity>> {
    val byJid = LinkedHashMap<String, ChatEntity>(allChats.size * 2)
    val byUser = LinkedHashMap<String, ChatEntity>(allChats.size)
    for (chat in allChats) {
        byJid.putIfAbsent(chat.jid, chat)
        val norm = normalizeStatusSenderJid(chat.jid)
        if (norm.isNotBlank()) byJid.putIfAbsent(norm, chat)
        val user = norm.substringBefore("@").trim()
        if (user.isNotBlank() && !chat.isGroup && !chat.jid.endsWith("@newsletter")) {
            val prev = byUser[user]
            if (prev == null || (isPhoneLikeDisplayName(prev.name) && !isPhoneLikeDisplayName(chat.name))) {
                byUser[user] = chat
            }
        }
    }
    return byJid to byUser
}

private fun resolveStatusSenderChat(
    senderJid: String,
    chatsByJid: Map<String, ChatEntity>,
    chatsByUser: Map<String, ChatEntity>,
    lidToPn: Map<String, String> = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn
): ChatEntity? = resolveStatusSenderChatWithLidMap(
    senderJid = senderJid,
    chatsByJid = chatsByJid,
    chatsByUser = chatsByUser,
    lidToPn = lidToPn
)

internal fun resolveStatusSenderChatWithLidMap(
    senderJid: String,
    chatsByJid: Map<String, ChatEntity>,
    chatsByUser: Map<String, ChatEntity>,
    lidToPn: Map<String, String> = emptyMap()
): ChatEntity? {
    val norm = normalizeStatusSenderJid(senderJid)
    val mappedPn = lidToPn[norm] ?: lidToPn[senderJid]
    return chatsByJid[senderJid]
        ?: chatsByJid[norm]
        ?: mappedPn?.let { chatsByJid[it] }
        ?: chatsByUser[norm.substringBefore("@").trim()]
        ?: mappedPn?.let { chatsByUser[it.substringBefore("@").trim()] }
}

internal fun isStatusSenderMuted(
    senderJid: String,
    chatsByJid: Map<String, ChatEntity>,
    chatsByUser: Map<String, ChatEntity>,
    lidToPn: Map<String, String> = emptyMap(),
    mutedStatusJids: Set<String> = emptySet()
): Boolean {
    if (mutedStatusJids.isNotEmpty()) {
        val norm = normalizeStatusSenderJid(senderJid).lowercase()
        val bare = norm.substringBefore("@").trim()
        val mappedPn = (lidToPn[normalizeStatusSenderJid(senderJid)] ?: lidToPn[senderJid])
            ?.let(::normalizeStatusSenderJid)?.lowercase()
        if (norm in mutedStatusJids || bare in mutedStatusJids || (mappedPn != null && mappedPn in mutedStatusJids)) {
            return true
        }
    }
    return resolveStatusSenderChatWithLidMap(
        senderJid = senderJid,
        chatsByJid = chatsByJid,
        chatsByUser = chatsByUser,
        lidToPn = lidToPn
    )?.isMuted == true
}

/**
 * The chat the Meta AI button opens (#560): the Meta AI address Wupp already routes to, then a
 * working @bot Meta AI chat, then any Meta AI chat, and otherwise a new Meta AI chat. Messages
 * sent from a new chat still go to the working address once Wupp has learned it.
 */
internal fun resolveHomeMetaAiChatJid(chats: List<ChatEntity>, activeJid: String?): String {
    val ids = com.wa.beastclient.core.service.MetaAiJids
    activeJid?.takeIf { it.isNotBlank() && !ids.isLegacy(it) }?.let { return ids.normalizeBot(it) }
    chats.firstOrNull { ids.isFreshBotJid(it.jid) && ids.isMetaAi(it.jid, it.name, activeJid) }?.let { return it.jid }
    chats.firstOrNull { ids.isMetaAi(it.jid, it.name, activeJid) }?.let { return it.jid }
    return ids.LEGACY_BOT_JID
}

/** Label for each Meta AI button place (#560). */
@Composable
private fun metaAiButtonPlaceLabel(place: String): String = stringResource(
    when (place) {
        StealthMatrixManager.META_AI_BUTTON_TOP -> R.string.settings_meta_ai_place_top
        StealthMatrixManager.META_AI_BUTTON_OFF -> R.string.settings_meta_ai_place_off
        else -> R.string.settings_meta_ai_place_fab
    }
)

/** "24 hours (WhatsApp)", "3 days", "1 week", "30 days" for the "Keep statuses for" choice (#574). */
@Composable
private fun statusKeepLabel(hours: Int): String = when {
    hours <= StealthMatrixManager.STATUS_LIFETIME_HOURS -> stringResource(R.string.settings_status_keep_default)
    else -> pluralStringResource(R.plurals.settings_status_keep_days, hours / 24, hours / 24)
}

/**
 * "Call ringtone" (#535): opens Android's ringtone picker and shows the chosen sound's name.
 * "" keeps the phone's ringtone, [StealthMatrixManager.CALL_RINGTONE_SILENT] only vibrates.
 */
@Composable
private fun CallRingtoneRow(selectedUri: String, onPicked: (String) -> Unit) {
    val context = LocalContext.current
    val defaultLabel = stringResource(R.string.settings_call_ringtone_default)
    val silentLabel = stringResource(R.string.settings_call_ringtone_silent)
    val label by androidx.compose.runtime.produceState(initialValue = defaultLabel, selectedUri, defaultLabel, silentLabel) {
        value = when (selectedUri) {
            "" -> defaultLabel
            StealthMatrixManager.CALL_RINGTONE_SILENT -> silentLabel
            else -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    android.media.RingtoneManager.getRingtone(context, android.net.Uri.parse(selectedUri))?.getTitle(context)
                }.getOrNull()
            } ?: defaultLabel
        }
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri: android.net.Uri? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI, android.net.Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            result.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        val defaultUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
        onPicked(
            when {
                uri == null -> StealthMatrixManager.CALL_RINGTONE_SILENT
                uri == defaultUri || uri == android.provider.Settings.System.DEFAULT_RINGTONE_URI -> ""
                else -> uri.toString()
            }
        )
    }
    ExpressiveSegmentedActionRow(
        icon = WuppGlyphs.CallSetup,
        title = stringResource(R.string.settings_call_ringtone_title),
        subtitle = label,
        position = ExpressiveSegmentPosition.MIDDLE,
        onClick = {
            val existing = when (selectedUri) {
                "" -> android.provider.Settings.System.DEFAULT_RINGTONE_URI
                StealthMatrixManager.CALL_RINGTONE_SILENT -> null
                else -> android.net.Uri.parse(selectedUri)
            }
            val intent = android.content.Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_RINGTONE)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, android.provider.Settings.System.DEFAULT_RINGTONE_URI)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
                putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(R.string.settings_call_ringtone_title))
            }
            runCatching { picker.launch(intent) }
        }
    )
}

/** Saved contacts by full jid, normalized jid and bare number, for status names. */
internal fun buildStatusContactLookup(
    allContacts: List<ContactEntity>
): Pair<Map<String, ContactEntity>, Map<String, ContactEntity>> {
    val byJid = HashMap<String, ContactEntity>(allContacts.size * 2)
    val byUser = HashMap<String, ContactEntity>(allContacts.size * 2)
    for (c in allContacts) {
        val norm = normalizeStatusSenderJid(c.jid)
        byJid[c.jid] = c
        byJid[norm] = c
        val user = norm.substringBefore("@").trim()
        if (user.isNotBlank()) byUser[user] = c
    }
    return byJid to byUser
}

internal fun resolveStatusDisplayName(
    senderJid: String,
    storedName: String,
    senderChat: ChatEntity?,
    senderContact: ContactEntity? = null,
    preferPhonebookNames: Boolean = false
): String {
    val chatName = senderChat?.name?.trim().orEmpty()
    val contactName = senderContact?.name?.trim().orEmpty()
    val norm = normalizeStatusSenderJid(senderJid)
    val user = norm.substringBefore("@")
    val chatUseful = chatName.isNotBlank() && chatName != senderJid && chatName != norm && chatName != user
    val contactUseful = contactName.isNotBlank() && contactName != senderJid && contactName != norm && contactName != user
    val storedClean = storedName.trim()
    val storedUseful = storedClean.isNotBlank() &&
        storedClean != "Status" &&
        storedClean != senderJid &&
        storedClean != norm &&
        storedClean != user
    return when {
        preferPhonebookNames && contactUseful && !isPhoneLikeDisplayName(contactName) -> contactName
        chatUseful && !isPhoneLikeDisplayName(chatName) -> chatName
        contactUseful && !isPhoneLikeDisplayName(contactName) -> contactName
        storedUseful && !isPhoneLikeDisplayName(storedClean) -> storedClean
        chatUseful -> chatName
        contactUseful -> contactName
        storedUseful -> storedClean
        norm.endsWith("@lid", ignoreCase = true) ->
            com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.formatUnresolvedLidLabel(norm)
        else -> user.ifBlank { "Status" }
    }
}

/** The status's downloaded video, or null for a photo, text or a video not downloaded yet. */
@Composable
private fun rememberStatusVideoFile(status: StatusEntity?): File? {
    val isVideo = status != null && StatusPreview.isVideo(status.msgType, status.mimeType)
    val path = status?.localMediaPath
    return androidx.compose.runtime.produceState<File?>(initialValue = null, path, isVideo) {
        value = if (!isVideo) null else withContext(Dispatchers.IO) { StatusPreview.downloadedVideoFile(path) }
    }.value
}

/** Small play mark on a video card that isn't playing (not downloaded yet, or playback is off). */
@Composable
private fun StatusVideoBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(15.dp)
        )
    }
}

/**
 * The picture for a status card: the downloaded photo, else the small preview WhatsApp sent with
 * the status. Looked up off the main thread; Coil then loads it at card size.
 */
@Composable
private fun rememberStatusCardImage(status: StatusEntity?): File? {
    val context = LocalContext.current
    val id = status?.id.orEmpty()
    val path = status?.localMediaPath
    val isVideo = status != null && StatusPreview.isVideo(status.msgType, status.mimeType)
    return androidx.compose.runtime.produceState<File?>(initialValue = null, id, path, isVideo) {
        value = if (id.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                StatusPreview.cardImageFile(path, isVideo, com.wa.beastclient.data.media.MediaThumbs.file(context, id))
            }
        }
    }.value
}

@Composable
private fun StatusStoryCard(
    status: StatusEntity,
    senderChat: ChatEntity?,
    senderContact: ContactEntity? = null,
    preferPhonebookNames: Boolean = false,
    hasUnviewed: Boolean,
    hasRevoked: Boolean,
    isMuted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    playVideo: Boolean = false,
    videoRunning: Boolean = true
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    // The downloaded photo, else the small preview that came with the status (always for videos).
    val cardImage = rememberStatusCardImage(status)
    val isVideo = StatusPreview.isVideo(status.msgType, status.mimeType)
    val videoFile = rememberStatusVideoFile(status)
    val showVideo = playVideo && videoFile != null
    LaunchedEffect(status.id, status.localMediaPath) {
        if (!status.msgType.equals("IMAGE", ignoreCase = true)) return@LaunchedEffect
        val downloaded = withContext(Dispatchers.IO) {
            status.localMediaPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.let { it.isFile && it.length() > 0L } == true
        }
        if (!downloaded) {
            WaRealtimeService.requestStatusMediaDownload(context, status, userInitiated = false)
        }
    }
    val displayName = resolveStatusDisplayName(
        senderJid = status.senderJid,
        storedName = status.senderName,
        senderChat = senderChat,
        senderContact = senderContact,
        preferPhonebookNames = preferPhonebookNames
    )

    Box(
        modifier = Modifier
            .width(100.dp)
            .height(162.dp)
            .clip(RoundedCornerShape(WuppRadius.XLarge))
            .background(Color(0xFF1A3438))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        if (cardImage != null) {
            coil3.compose.AsyncImage(
                model = cardImage,
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (status.caption.isNotBlank() && !showVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 34.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = status.caption,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = WuppTextSize.Label,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showVideo && videoFile != null) {
            StatusCardVideo(file = videoFile, running = videoRunning, modifier = Modifier.fillMaxSize())
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.28f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.72f)
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .padding(8.dp)
                .size(40.dp)
                .align(Alignment.TopStart)
                .clip(CircleShape)
                .border(
                    width = 2.dp,
                    color = when {
                        hasRevoked || status.isRevoked -> colors.antiDeleteRed
                        hasUnviewed -> colors.brightGreen
                        else -> colors.textSecondary.copy(alpha = 0.55f)
                    },
                    shape = CircleShape
                )
                .padding(3.dp)
        ) {
            ContactAvatar(
                jid = senderChat?.jid ?: status.senderJid,
                avatarPath = senderChat?.avatarPath,
                isGroup = false,
                size = 34.dp
            )
        }

        if (isVideo && !showVideo) {
            StatusVideoBadge(modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
        } else if (isMuted) {
            Icon(
                imageVector = Icons.Rounded.NotificationsOff,
                contentDescription = appString(R.string.chat_action_mute),
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(16.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (status.isRevoked) {
                Text(
                    text = formatDeletedLabel(
                        deletedAtMs = status.revokedAt,
                        fallbackTimestampMs = status.timestamp,
                        includeSeconds = LocalWuppShowSeconds.current,
                        use24Hour = LocalWuppUse24Hour.current
                    ),
                    color = Color(0xFFFF6B6B),
                    fontSize = WuppTextSize.Micro,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(Color(0xB344181A), RoundedCornerShape(WuppRadius.XSmall))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Text(
                text = displayName,
                color = Color.White,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelListRow(
    channel: ChatEntity,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onBoundsChanged: (Rect) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val homeAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val homeAccent = homeAppearance.accentStyle.resolve(colors.isDark)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
            .padding(horizontal = if (selected) 8.dp else 0.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(if (selected) WuppRadius.XLarge else WuppRadius.Large))
            .background(if (selected) homeAccent.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                if (selected) {
                    Modifier.border(
                        1.dp,
                        homeAccent.copy(alpha = 0.35f),
                        RoundedCornerShape(WuppRadius.XLarge)
                    )
                } else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = if (selected) 10.dp else 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(52.dp)) {
            ContactAvatar(
                jid = channel.jid,
                avatarPath = channel.avatarPath,
                isGroup = false,
                size = 52.dp
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(21.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(colors.brightGreen)
                        .border(2.dp, colors.appSurface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = appString(R.string.home_appearance_selected),
                        tint = colors.brightGreen.contrastingContentColor(),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = channel.name.ifBlank { channel.jid.substringBefore("@") },
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.Title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (channel.lastMessageTimestamp > 0L) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = com.wa.beastclient.ui.components.formatChatListTime(channel.lastMessageTimestamp, includeSeconds = LocalWuppShowSeconds.current, use24Hour = LocalWuppUse24Hour.current),
                        fontFamily = mono,
                        fontSize = WuppTextSize.Label,
                        color = if (channel.unreadCount > 0) colors.brightGreen else colors.textSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = channel.lastMessagePreview.ifBlank {
                        channel.aboutText.ifBlank { appString(R.string.home_channel_updates) }
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (channel.isPinned) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = appString(R.string.message_info_pinned),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (channel.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.brightGreen)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (channel.unreadCount > 999) "999+" else channel.unreadCount.toString(),
                                color = colors.brightGreen.contrastingContentColor(),
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Bold,
                                fontFamily = mono
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunitiesTab(
    allChats: List<ChatEntity>,
    listState: LazyListState,
    bottomPadding: Dp = 96.dp,
    selectedChatJids: Set<String> = emptySet(),
    singleSelectedChatJid: String? = null,
    onRowBoundsChanged: (String, Rect) -> Unit = { _, _ -> },
    onGroupLongClick: (ChatEntity) -> Unit = {},
    onDismissSelection: () -> Unit = {},
    onOpenGroup: (ChatEntity) -> Unit
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    var expandedCommunities by remember { mutableStateOf(setOf<String>()) }
    var showNewCommunityDialog by remember { mutableStateOf(false) }

    val groups = remember(allChats) { allChats.filter { it.isGroup } }
    val parentByJid = remember(groups) {
        groups.filter { it.isCommunityParent }.associateBy { it.jid }
    }
    val childrenByParent = remember(groups) {
        groups.filter { !it.isCommunityParent && it.parentGroupJid.isNotBlank() }
            .groupBy { it.parentGroupJid }
            .mapValues { (_, list) ->
                list.sortedWith(
                    compareByDescending<ChatEntity> { it.isDefaultSubgroup }
                        .thenByDescending { it.lastMessageTimestamp }
                        .thenBy { it.name.lowercase() }
                )
            }
    }
    val communityJids = remember(parentByJid, childrenByParent) {
        (parentByJid.keys + childrenByParent.keys).distinct().sortedByDescending { jid ->
            val parentTs = parentByJid[jid]?.lastMessageTimestamp ?: 0L
            val childTs = childrenByParent[jid]?.maxOfOrNull { it.lastMessageTimestamp } ?: 0L
            maxOf(parentTs, childTs)
        }
    }
    val standaloneGroups = remember(groups) {
        groups.filter { !it.isCommunityParent && it.parentGroupJid.isBlank() }
            .sortedWith(
                compareByDescending<ChatEntity> { it.lastMessageTimestamp }
                    .thenBy { it.name.lowercase() }
            )
    }

    if (showNewCommunityDialog) {
        val whatsappLaunchIntent = remember(context) {
            context.packageManager.getLaunchIntentForPackage("com.whatsapp")
        }
        AlertDialog(
            onDismissRequest = { showNewCommunityDialog = false },
            containerColor = colors.elevatedBar,
            title = {
                Text(appString(R.string.ui_home_new_community), color = colors.textPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = appString(R.string.home_whatsapp_only_allows_creating_new_communities),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            dismissButton = {
                TextButton(onClick = { showNewCommunityDialog = false }) {
                    Text(appString(R.string.common_close), color = colors.textSecondary)
                }
            },
            confirmButton = {
                if (whatsappLaunchIntent != null) {
                    TextButton(
                        onClick = {
                            showNewCommunityDialog = false
                            runCatching { context.startActivity(whatsappLaunchIntent) }
                        }
                    ) {
                        Text(appString(R.string.home_open_whatsapp), color = colors.accentGreen)
                    }
                }
            }
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (singleSelectedChatJid != null && selectedChatJids.isEmpty()) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissSelection
                    )
                } else Modifier
            ),
        contentPadding = PaddingValues(bottom = bottomPadding + 8.dp)
    ) {
        item(key = "new_community_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showNewCommunityDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(48.dp)) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.textSecondary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_avatar_community),
                            contentDescription = appString(R.string.ui_home_new_community),
                            tint = colors.textSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(colors.accentGreen)
                            .border(1.5.dp, colors.appSurface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = stringResource(R.string.ui_home_new_community),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.Title
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(colors.elevatedBar.copy(alpha = 0.45f))
            )
        }

        if (communityJids.isEmpty()) {
            item(key = "communities_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(colors.accentGreen.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_avatar_community),
                            contentDescription = null,
                            tint = colors.accentGreen,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.ui_home_stay_connected_with_a_community),
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = WuppTextSize.Title
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.ui_home_communities_bring_members_together_in),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                }
            }
        }

        communityJids.forEach { parentJid ->
            val parentChat = parentByJid[parentJid]
            val children = childrenByParent[parentJid].orEmpty()
            val isExpanded = parentJid in expandedCommunities
            val visibleChildren = if (isExpanded || children.size <= 3) children else children.take(3)
            val communityTitle = parentChat?.name?.takeIf {
                it.isNotBlank() && it != parentJid && it != parentJid.substringBefore("@")
            } ?: appString(R.string.glass_chrome_community)

            item(key = "comm_header_$parentJid") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val announcement = children.firstOrNull { it.isDefaultSubgroup } ?: children.firstOrNull()
                            if (announcement != null) {
                                onOpenGroup(announcement)
                            } else if (parentChat != null) {
                                onOpenGroup(parentChat)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CommunityAvatarBox(
                        avatarPath = parentChat?.avatarPath,
                        isRoundedSquare = true,
                        isAnnouncement = false,
                        sizeDp = 46
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = communityTitle,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = WuppTextSize.Title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val topic = parentChat?.aboutText.orEmpty()
                        if (topic.isNotBlank()) {
                            Text(
                                text = topic,
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = colors.textSecondary.copy(alpha = 0.14f)
                )
            }

            items(visibleChildren, key = { "comm_${parentJid}_sub_${it.jid}" }) { sub ->
                val isSelected = sub.jid == singleSelectedChatJid || sub.jid in selectedChatJids
                CommunityGroupRow(
                    chat = sub,
                    selected = isSelected,
                    onClick = { onOpenGroup(sub) },
                    onLongClick = { onGroupLongClick(sub) },
                    onBoundsChanged = { rect -> onRowBoundsChanged(sub.jid, rect) }
                )
            }

            if (children.size > 3) {
                item(key = "comm_more_$parentJid") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expandedCommunities = if (isExpanded) {
                                    expandedCommunities - parentJid
                                } else {
                                    expandedCommunities + parentJid
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = colors.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = if (isExpanded) appString(R.string.home_show_less) else appString(R.string.home_view_all, children.size),
                            color = colors.textSecondary,
                            fontWeight = FontWeight.Medium,
                            fontSize = WuppTextSize.BodyLarge
                        )
                    }
                }
            }

            item(key = "comm_sep_$parentJid") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(colors.elevatedBar.copy(alpha = 0.45f))
                )
            }
        }

        if (standaloneGroups.isNotEmpty()) {
            item(key = "standalone_groups_header") {
                Text(
                    text = stringResource(R.string.nav_groups),
                    color = colors.textSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = WuppTextSize.Body,
                    modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 6.dp)
                )
            }
            items(standaloneGroups, key = { "standalone_${it.jid}" }) { g ->
                val isSelected = g.jid == singleSelectedChatJid || g.jid in selectedChatJids
                CommunityGroupRow(
                    chat = g,
                    selected = isSelected,
                    onClick = { onOpenGroup(g) },
                    onLongClick = { onGroupLongClick(g) },
                    onBoundsChanged = { rect -> onRowBoundsChanged(g.jid, rect) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommunityGroupRow(
    chat: ChatEntity,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onBoundsChanged: (Rect) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val homeAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val homeAccent = homeAppearance.accentStyle.resolve(colors.isDark)
    val live by com.wa.beastclient.ui.components.rememberChatRowLive(chat.jid, chat.isGroup)
    val hasUnreadMention = live.hasUnreadMention
    val title = if (chat.isDefaultSubgroup && (chat.name.isBlank() || chat.name == chat.jid.substringBefore("@"))) {
        appString(R.string.home_announcements)
    } else {
        chat.name.ifBlank { chat.jid.substringBefore("@") }
    }
    val subtitle = resolveChatSubtitlePreview(chat, live.typing, live.typingSender).ifBlank {
        chat.aboutText.ifBlank { if (chat.isDefaultSubgroup) appString(R.string.home_announcements) else "" }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> onBoundsChanged(coords.boundsInRoot()) }
            .padding(horizontal = if (selected) 8.dp else 0.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(if (selected) WuppRadius.XLarge else WuppRadius.Large))
            .background(if (selected) homeAccent.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                if (selected) {
                    Modifier.border(
                        1.dp,
                        homeAccent.copy(alpha = 0.35f),
                        RoundedCornerShape(WuppRadius.XLarge)
                    )
                } else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = if (selected) 10.dp else 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(44.dp)) {
            CommunityAvatarBox(
                avatarPath = chat.avatarPath,
                isRoundedSquare = chat.isDefaultSubgroup,
                isAnnouncement = chat.isDefaultSubgroup,
                sizeDp = 44
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(colors.brightGreen)
                        .border(2.dp, colors.appSurface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = appString(R.string.home_appearance_selected),
                        tint = colors.brightGreen.contrastingContentColor(),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Medium,
                    fontSize = WuppTextSize.Title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (chat.lastMessageTimestamp > 0L) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = com.wa.beastclient.ui.components.formatChatListTime(chat.lastMessageTimestamp, includeSeconds = LocalWuppShowSeconds.current, use24Hour = LocalWuppUse24Hour.current),
                        color = if (chat.unreadCount > 0) colors.accentGreen else colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                }
            }
            if (subtitle.isNotBlank() || chat.unreadCount > 0 || hasUnreadMention) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = subtitle,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasUnreadMention) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.AlternateEmail,
                            contentDescription = appString(R.string.home_unread_mention),
                            tint = homeAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (chat.unreadCount > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(colors.accentGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chat.unreadCount.toString(),
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunityAvatarBox(
    avatarPath: String?,
    isRoundedSquare: Boolean,
    isAnnouncement: Boolean,
    sizeDp: Int
) {
    val colors = LocalWaColors.current
    val shape = if (isRoundedSquare) RoundedCornerShape(WuppRadius.Medium) else CircleShape
    val avatarBmp = remember(avatarPath) {
        avatarPath?.takeIf { it.isNotBlank() }?.let { path ->
            File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(colors.accentGreen.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        if (avatarBmp != null && !isAnnouncement) {
            Image(
                bitmap = avatarBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isAnnouncement) {
            Icon(
                imageVector = Icons.Rounded.Campaign,
                contentDescription = null,
                tint = colors.accentGreen,
                modifier = Modifier.size((sizeDp * 0.52f).dp)
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_avatar_community),
                contentDescription = null,
                tint = colors.accentGreen,
                modifier = Modifier.size((sizeDp * 0.54f).dp)
            )
        }
    }
}

/**
 * The settings pages, in the order the main list shows them. [ALL] is the main list itself.
 * Grouped like WhatsApp's own settings, with Wupp's extras on their own Stealth page.
 */
private enum class SettingsCategory(
    @androidx.annotation.StringRes val labelRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int,
    val icon: ImageVector
) {
    ALL(R.string.settings_category_all_label, R.string.settings_category_all_subtitle, WuppGlyphs.CatAll),
    ACCOUNT(R.string.settings_category_account_label, R.string.settings_page_account_sub, WuppGlyphs.CatAccount),
    PRIVACY(R.string.chat_privacy, R.string.settings_page_privacy_sub, WuppGlyphs.CatPrivacy),
    STEALTH(R.string.settings_page_stealth, R.string.settings_page_stealth_sub, WuppGlyphs.Ghost),
    CHATS(R.string.settings_page_chats, R.string.settings_page_chats_sub, WuppGlyphs.CatAppearance),
    HOME_SCREEN(R.string.settings_page_home, R.string.settings_page_home_sub, WuppGlyphs.Layout),
    NOTIFICATIONS(R.string.first_install_setup_notifications, R.string.settings_page_notifications_sub, WuppGlyphs.CatAlerts),
    CALLS(R.string.nav_calls, R.string.settings_page_calls_sub, WuppGlyphs.CatCalls),
    STORAGE(R.string.settings_page_storage, R.string.settings_page_storage_sub, WuppGlyphs.Database),
    HELP(R.string.settings_page_help, R.string.settings_page_help_sub, WuppGlyphs.Bulb),
    UPDATES(R.string.settings_page_updates, R.string.settings_page_updates_sub, WuppGlyphs.CatUpdates);

    val label: String get() = appString(labelRes)

    val subtitle: String get() = appString(subtitleRes)
}

/** Your name, about and photo at the top of Settings, with the QR code on the end, like WhatsApp. */
@Composable
internal fun SettingsProfileRow(
    ownJid: String,
    profile: OwnProfileUi,
    avatarPath: String?,
    onClick: () -> Unit,
    onQrClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val displayName = profile.pushName.ifBlank {
        profile.phone.ifBlank { appString(R.string.whats_app_settings_my_account) }
    }
    val secondLine = profile.about.ifBlank { profile.phone.takeIf { it != displayName }.orEmpty() }
    Surface(
        shape = RoundedCornerShape(SettingsGroupRadius),
        color = colors.elevatedBar,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 10.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContactAvatar(
                jid = ownJid.ifBlank { profile.ownJid },
                avatarPath = avatarPath,
                isGroup = false,
                size = 60.dp
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Headline,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (secondLine.isNotBlank()) {
                    Text(
                        text = secondLine,
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onQrClick),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.accentGreen.copy(alpha = if (colors.isDark) 0.16f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = WuppGlyphs.QuickQr,
                        contentDescription = stringResource(R.string.home_my_qr_code_amp_scan),
                        tint = colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/** One of the four shortcut tiles under the profile: starred, history, vault and stickers. */
@Composable
internal fun SettingsQuickTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    Surface(
        shape = RoundedCornerShape(WuppRadius.XLarge),
        color = colors.elevatedBar,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            SettingsIconDisc(icon = icon)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                color = colors.textPrimary,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The big Offline mode switch at the top of the Stealth page. It lights up while it's on. */
@Composable
internal fun StealthOfflineHero(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    val accent = colors.accentGreen
    val background by animateColorAsState(
        targetValue = if (checked) accent.copy(alpha = if (colors.isDark) 0.22f else 0.16f) else colors.elevatedBar,
        label = "offline_hero_bg"
    )
    Surface(
        shape = RoundedCornerShape(SettingsGroupRadius),
        color = background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(start = 18.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (checked) accent else accent.copy(alpha = if (colors.isDark) 0.16f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = WuppGlyphs.Airplane,
                    contentDescription = null,
                    tint = if (checked) accent.contrastingContentColor() else accent,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_offline_hero_title),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_offline_hero_sub),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    lineHeight = 18.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            SettingsSwitch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun ToolsVaultTab(
    viewModel: MainViewModel,
    listState: LazyListState,
    bottomPadding: Dp = 96.dp,
    savedHistoryCount: Int = 0,
    customStickerCount: Int = 0,
    editProfileRequestNonce: Int = 0,
    isTabActive: Boolean = false,
    highlightTelegramInSettings: Boolean = false,
    onTelegramHighlightConsumed: () -> Unit = {},
    onOpenStarredChats: () -> Unit = {},
    onOpenMessageHistory: () -> Unit = {},
    onOpenMediaVault: () -> Unit = {},
    onOpenStickerStudio: () -> Unit = {},
    onOpenContactQr: () -> Unit = {},
    onOpenNavBarEditor: () -> Unit = {},
    onOpenFeedback: (GitHubFeedbackType) -> Unit
) {
    val context = LocalContext.current
    val tabScope = rememberCoroutineScope()
    val colors = LocalWaColors.current
    val stealth by viewModel.stealthConfig.collectAsStateWithLifecycle()
    val appLockConfig by viewModel.appLockConfig.collectAsStateWithLifecycle()
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val isSwitchingAccount by viewModel.isSwitchingAccount.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val includePreReleases by viewModel.includePreReleases.collectAsStateWithLifecycle()
    val updatePopupEnabled by viewModel.updatePopupEnabled.collectAsStateWithLifecycle()
    var ownProfile by remember { mutableStateOf(OwnProfileUi()) }
    var selectedCategory by rememberSaveable { mutableStateOf(SettingsCategory.ALL) }
    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }

    // Switching category swaps almost every item in the list. A plain scrollToItem() can run
    // against the old items, and the list then keeps its old position against the much shorter
    // new list, which left categories opening scrolled to the bottom (#425).
    // requestScrollToItem() applies on the next layout, after the new items are in, and ignores
    // the old item keys.
    fun openCategory(category: SettingsCategory) {
        listState.requestScrollToItem(0)
        selectedCategory = category
    }

    // Leaving the You tab and coming back keeps the open settings page and its scroll spot, so you
    // can check a change on another tab and come straight back to it (#506). Only back or the
    // top-left arrow returns to the main list.
    val telegramFlashAlpha = remember { Animatable(0f) }
    var pendingTelegramFlash by remember { mutableStateOf(false) }
    LaunchedEffect(isTabActive, highlightTelegramInSettings) {
        if (isTabActive && highlightTelegramInSettings && !pendingTelegramFlash) {
            pendingTelegramFlash = true
            onTelegramHighlightConsumed()
        }
    }
    LaunchedEffect(pendingTelegramFlash) {
        if (pendingTelegramFlash) {
            selectedCategory = SettingsCategory.HELP
            settingsSearchQuery = ""
            kotlinx.coroutines.delay(180L)
            val targetIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            if (targetIdx > 0) {
                listState.animateScrollToItem(targetIdx)
            }
            kotlinx.coroutines.delay(100L)
            repeat(3) {
                telegramFlashAlpha.animateTo(1f, animationSpec = WuppMotion.fade(WuppMotion.MEDIUM_MS))
                telegramFlashAlpha.animateTo(0f, animationSpec = WuppMotion.fade(WuppMotion.LONG_MS))
            }
            pendingTelegramFlash = false
        }
    }
    var infoDialogContent by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    var showProfileEditorDialog by remember { mutableStateOf(false) }
    var showDiagnosticsLogsDialog by rememberSaveable { mutableStateOf(false) }
    var pendingViewOnceModeToggle by remember { mutableStateOf<Boolean?>(null) }
    // #349: (feature key, feature name, what to do after Continue)
    var pendingExperimental by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var settingsBackupMode by rememberSaveable { mutableStateOf<SettingsBackupMode?>(null) }
    LaunchedEffect(editProfileRequestNonce) {
        if (editProfileRequestNonce > 0) {
            showProfileEditorDialog = true
        }
    }
    var showAccountPrivacyDialog by remember { mutableStateOf(false) }
    var showBlockedContactsDialog by remember { mutableStateOf(false) }
    var showCompanionScopeDialog by remember { mutableStateOf(false) }
    var showStorageUsageDialog by remember { mutableStateOf(false) }
    var showFontSizeDialog by remember { mutableStateOf(false) }
    var editingAutoDlNetwork by remember { mutableStateOf<AutoDownloadNetwork?>(null) }
    var showGalleryContactsDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showHomeWallpaperDialog by remember { mutableStateOf(false) }
    var showEmojiStyleDialog by remember { mutableStateOf(false) }
    var showReactionDialog by remember { mutableStateOf(false) }
    var showAppLockDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showClockFormatDialog by remember { mutableStateOf(false) }
    var showVoiceTranscriptSetupDialog by remember { mutableStateOf(false) }
    var showStatusKeepDialog by remember { mutableStateOf(false) }
    var showMetaAiPlaceDialog by remember { mutableStateOf(false) }
    var showHideNotifGuide by remember { mutableStateOf(false) }
    var showCallingSetupDialog by remember { mutableStateOf(false) }
    var showAntiCallDialog by remember { mutableStateOf(false) }
    var showReadPopupScopeDialog by remember { mutableStateOf(false) }
    var showReadPopupPositionDialog by remember { mutableStateOf(false) }
    var isSyncNotifHidden by remember {
        mutableStateOf(WaRealtimeService.isRealtimeStatusNotificationHidden(context))
    }
    var isBatteryUnrestricted by remember {
        mutableStateOf(WaRealtimeService.isIgnoringBatteryOptimizations(context))
    }
    var isFullScreenCallsAllowed by remember {
        mutableStateOf(com.wa.beastclient.core.calling.FullScreenCallAccess.isAllowed(context))
    }
    var hasContactsPermission by remember {
        mutableStateOf(DeviceContactFallbackResolver.hasReadContactsPermission(context))
    }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (granted) {
            viewModel.setLocalContactFallbackEnabled(true)
        } else {
            viewModel.setLocalContactFallbackEnabled(false)
            Toast.makeText(
                context,
                appString(R.string.home_contacts_permission_not_granted_showing_server),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(bridgeStatus.isLoggedIn, bridgeStatus.connectionState) {
        viewModel.fetchOwnProfile().onSuccess { ownProfile = it }
    }

    DisposableEffect(context) {
        val lifecycleOwner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isSyncNotifHidden = WaRealtimeService.isRealtimeStatusNotificationHidden(context)
                isBatteryUnrestricted = WaRealtimeService.isIgnoringBatteryOptimizations(context)
                isFullScreenCallsAllowed = com.wa.beastclient.core.calling.FullScreenCallAccess.isAllowed(context)
                hasContactsPermission = DeviceContactFallbackResolver.hasReadContactsPermission(context)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    val normalizedQuery = settingsSearchQuery.trim().lowercase()
    val isSearching = normalizedQuery.isNotEmpty()
    fun matchesSearch(vararg fields: String): Boolean {
        if (!isSearching) return true
        return fields.any { it.lowercase().contains(normalizedQuery) }
    }
    fun showCategory(cat: SettingsCategory): Boolean =
        isSearching || selectedCategory == cat

    val updatesDotActive = updateState is UpdateUiState.UpdateAvailable || updateState is UpdateUiState.ReadyToInstall
    // How many of the "what others see" and "what Wupp keeps" switches are on, for the Stealth row.
    val stealthOnCount = listOf(
        stealth.ghostPresence,
        stealth.hideReadReceipts,
        stealth.blueTicksAfterReply,
        stealth.hidePlayedReceipts,
        stealth.hideTypingRecording,
        stealth.hideForwardedFlag,
        stealth.antiDeleteEnabled,
        stealth.disappearingImmunity,
        stealth.hideChatContactNames,
        stealth.hideChatProfilePictures
    ).count { it }
    val langSubtitle = when (stealth.appLanguage) {
        LocaleHelper.LANG_TR -> stringResource(R.string.language_turkish)
        LocaleHelper.LANG_EN -> stringResource(R.string.language_english)
        LocaleHelper.LANG_ES -> stringResource(R.string.language_spanish)
        LocaleHelper.LANG_FR -> stringResource(R.string.language_french)
        LocaleHelper.LANG_IT -> stringResource(R.string.language_italian)
        LocaleHelper.LANG_AR -> stringResource(R.string.language_arabic)
        else -> stringResource(R.string.language_system)
    }

    BackHandler(enabled = isTabActive && selectedCategory != SettingsCategory.ALL && !isSearching) {
        openCategory(SettingsCategory.ALL)
    }
    // Back while searching clears the search first, the way WhatsApp's settings search works.
    BackHandler(enabled = isTabActive && isSearching) {
        settingsSearchQuery = ""
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
        ) {
            if (!isSearching && selectedCategory != SettingsCategory.ALL) {
                // A page: a back button, then the page name in big type, like Android's own settings.
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { openCategory(SettingsCategory.ALL) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = appString(R.string.home_back_to_all_settings),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = selectedCategory.label,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.DisplayLarge,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = tightLetterSpacing(selectedCategory.label, (-0.5).sp),
                    lineHeight = 38.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 6.dp, bottom = 4.dp)
                        .semantics { heading() }
                )
            } else {
                // No big "Settings" title here: the home top bar shows it on the You tab, in the same
                // spot as every other tab's title, and the stand-alone screen has its own title bar.
                val searchShape = CircleShape
                Surface(
                    shape = searchShape,
                    color = colors.elevatedBar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .then(
                            if (isSearching) {
                                Modifier.border(1.dp, colors.accentGreen.copy(alpha = 0.55f), searchShape)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = appString(R.string.ui_home_search_settings),
                            tint = if (isSearching) colors.accentGreen else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (settingsSearchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.ui_home_search_settings),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = settingsSearchQuery,
                                onValueChange = { settingsSearchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Title
                                ),
                                cursorBrush = SolidColor(colors.accentGreen),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (isSearching) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { settingsSearchQuery = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = appString(R.string.ui_home_clear_search),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Each group shows on its own page, or anywhere while its words match the search.
        fun groupVisible(cat: SettingsCategory, vararg keywords: String): Boolean =
            showCategory(cat) && matchesSearch(*keywords)
        // Search results mix pages, so a group with no header of its own shows its page's name.
        fun groupTitle(cat: SettingsCategory, title: String = ""): String =
            if (isSearching && title.isBlank()) cat.label else title

        val showAccountMain = groupVisible(
            SettingsCategory.ACCOUNT,
            "switch", "add", "whatsapp", "account", "multi", "companion", "limits", "linked", "links", "wa.me", "open by default",
            stringResource(R.string.settings_account_limits_title), stringResource(R.string.links_settings_title)
        )
        val showAccountBackup = groupVisible(
            SettingsCategory.ACCOUNT,
            "backup", "restore", "export", "import", "json", "settings",
            stringResource(R.string.settings_backup_row_title), stringResource(R.string.settings_restore_row_title)
        )
        val showPrivacyAccount = groupVisible(
            SettingsCategory.PRIVACY,
            "privacy", "last seen", "profile photo", "about", "groups", "blocked", "contacts",
            stringResource(R.string.settings_wa_privacy_title), stringResource(R.string.settings_blocked_contacts_title)
        )
        val showPrivacyLock = groupVisible(
            SettingsCategory.PRIVACY,
            "app lock", "lock", "pin", "biometric", "fingerprint", "screenshots", "screen",
            stringResource(R.string.settings_applock_row_title), stringResource(R.string.settings_allow_screenshots_title)
        )
        val showStealthOffline = groupVisible(
            SettingsCategory.STEALTH,
            "offline", "pause sync", "disconnect", stringResource(R.string.settings_offline_hero_title)
        )
        val showStealthOthers = groupVisible(
            SettingsCategory.STEALTH,
            "ghost", "freeze last seen", "online", "outbound", "profiles", "visible", "read receipts", "blue ticks",
            "after reply", "seen", "played", "voice notes", "audio", "typing", "recording", "forwarded",
            stringResource(R.string.settings_page_stealth), stringResource(R.string.settings_group_others_see)
        )
        val showStealthKeeps = groupVisible(
            SettingsCategory.STEALTH,
            "anti-delete", "deleted", "statuses", "disappearing", "ephemeral", "immunity",
            stringResource(R.string.settings_group_wupp_keeps)
        )
        val showStealthScreen = groupVisible(
            SettingsCategory.STEALTH,
            "privacy mode", "hide contact names", "hide profile pictures", "dp", "avatar", "names",
            stringResource(R.string.settings_group_on_screen)
        )
        val showChatsTheme = groupVisible(
            SettingsCategory.CHATS,
            "theme", "dark", "light", "follow", "oled", "black", "material you", "accent", "color", "bubble", "font", "icons", "ticks",
            stringResource(R.string.settings_theme_title)
        )
        val showChatsDisplay = groupVisible(
            SettingsCategory.CHATS,
            "wallpaper", "font", "text size", "sticker", "size", "emoji", "system font", "reactions",
            stringResource(R.string.settings_group_display), stringResource(R.string.settings_wallpaper_title),
            stringResource(R.string.settings_font_size_title), stringResource(R.string.settings_reactions_title)
        )
        val showChatsBar = groupVisible(
            SettingsCategory.CHATS,
            "enter sends", "enter", "send", "camera", "attach", "sticker", "confirm", "message bar", "keyboard",
            stringResource(R.string.settings_group_message_bar)
        )
        val showChatsTime = groupVisible(
            SettingsCategory.CHATS,
            "seconds", "time format", "time", "clock", "24", "12",
            stringResource(R.string.settings_group_time)
        )
        val showChatsTranscripts = groupVisible(
            SettingsCategory.CHATS,
            "transcript", "voice", "transcribe", "whisper", "speech", "language", "audio",
            stringResource(R.string.voice_transcript_settings_title),
            stringResource(R.string.voice_transcript_language_title)
        )
        val showHomeList = groupVisible(
            SettingsCategory.HOME_SCREEN,
            "classic", "compact", "chat preview", "peek", "long press", "camera", "meta ai", "badges", "separate groups",
            "channels", "navigation bar", "bottom bar", "tabs", "customize", "wallpaper", "home",
            stringResource(R.string.settings_group_chat_list), stringResource(R.string.nav_edit_title)
        )
        val showHomeStatus = groupVisible(
            SettingsCategory.HOME_SCREEN,
            "status", "auto advance", "auto-advance", "vertical", "keep", "bio",
            stringResource(R.string.settings_group_status)
        )
        val showHomeContacts = groupVisible(
            SettingsCategory.HOME_SCREEN,
            "local contact names", "contact", "names", "fallback", "phonebook", "prefer", "refresh",
            stringResource(R.string.settings_group_contact_names)
        )
        val showHomeMotion = groupVisible(
            SettingsCategory.HOME_SCREEN,
            "smooth", "refresh rate", "fps", "speed", "fast", "slow", "lag", "animation", "hz",
            stringResource(R.string.settings_group_motion)
        )
        val showNotifBackground = groupVisible(
            SettingsCategory.NOTIFICATIONS,
            "battery", "unrestricted", "24/7", "background", "sync banner", "banner", "sync",
            stringResource(R.string.settings_group_keep_running)
        )
        val showNotifMessages = groupVisible(
            SettingsCategory.NOTIFICATIONS,
            "notifications", "dm", "group", "bundle", "stack", "preview", "vibrate", "conversation sounds",
            "chat sounds", "sound", "tone", "ringtone",
            stringResource(R.string.settings_group_messages), stringResource(R.string.settings_message_tone_title)
        )
        val showNotifRead = groupVisible(
            SettingsCategory.NOTIFICATIONS,
            "read", "pop-up", "popup", "seen", "position",
            stringResource(R.string.settings_read_popup_title)
        )
        val showCallsSetup = groupVisible(
            SettingsCategory.CALLS,
            "calling", "setup", "lock screen", "full screen", "voip", "voice", "video", "official",
            stringResource(R.string.home_in_app_calling_setup_amp_mode)
        )
        val showCallsMode = groupVisible(
            SettingsCategory.CALLS,
            "calling", "mode", "always ready", "smart warm", "backend",
            stringResource(R.string.settings_group_call_mode)
        )
        val showCallsIncoming = groupVisible(
            SettingsCategory.CALLS,
            "ring", "official", "silence", "unknown", "unsaved", "callers", "anti-call", "block",
            stringResource(R.string.settings_group_incoming_calls)
        )
        val showCallsDuring = groupVisible(
            SettingsCategory.CALLS,
            "record", "recording", "pip", "swap", "flip", "preview", "layout",
            stringResource(R.string.settings_group_during_call)
        )
        val showStorageMain = groupVisible(
            SettingsCategory.STORAGE,
            "storage", "cache", "space", "camera", "photo", "video",
            stringResource(R.string.settings_manage_storage_title), stringResource(R.string.settings_in_app_camera_title)
        )
        val showStorageAuto = groupVisible(
            SettingsCategory.STORAGE,
            "auto-download", "download", "mobile data", "wifi", "wi-fi", "roaming",
            stringResource(R.string.ui_contact_info_media_auto_download)
        )
        val showStorageGallery = groupVisible(
            SettingsCategory.STORAGE,
            "media visibility", "gallery", "hide contact media", "photos",
            stringResource(R.string.settings_group_gallery)
        )
        val showStorageSaved = groupVisible(
            SettingsCategory.STORAGE,
            "deleted", "edited", "history", "vault", "call recordings", "sticker studio", "saved",
            stringResource(R.string.home_saved_items)
        )
        val showHelp = groupVisible(
            SettingsCategory.HELP,
            "help", "bug", "feature", "feedback", "github", "telegram", "community", "group", "about",
            "log", "logs", "crash", "diagnostic", "share", "save",
            stringResource(R.string.settings_page_help)
        )
        val showUpdates = groupVisible(
            SettingsCategory.UPDATES,
            "update", "version", "pre-release", "beta", "popup", "pop-up",
            stringResource(R.string.settings_page_updates)
        )
        // App language sits right on the main list, so it only needs a group of its own in search.
        val showLanguageResult = isSearching && matchesSearch(
            "language", "lang", stringResource(R.string.settings_language_title)
        )
        val hasAnyVisibleSection = showAccountMain || showAccountBackup || showPrivacyAccount || showPrivacyLock ||
            showStealthOffline || showStealthOthers || showStealthKeeps || showStealthScreen ||
            showChatsTheme || showChatsDisplay || showChatsBar || showChatsTime || showChatsTranscripts ||
            showHomeList || showHomeStatus || showHomeContacts || showHomeMotion ||
            showNotifBackground || showNotifMessages || showNotifRead ||
            showCallsSetup || showCallsMode || showCallsIncoming || showCallsDuring ||
            showStorageMain || showStorageAuto || showStorageGallery || showStorageSaved ||
            showHelp || showUpdates || showLanguageResult

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = bottomPadding + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (!isSearching && selectedCategory == SettingsCategory.ALL) {
                item(key = "settings_profile") {
                    val ownAvatarPath = remember(bridgeStatus.ownJid, allChats) {
                        val ownUser = bridgeStatus.ownJid.substringBefore("@").substringBefore(":")
                        allChats.firstOrNull { ch ->
                            !ch.avatarPath.isNullOrBlank() &&
                                ownUser.isNotBlank() &&
                                ch.jid.substringBefore("@").substringBefore(":") == ownUser
                        }?.avatarPath
                    }
                    SettingsProfileRow(
                        ownJid = bridgeStatus.ownJid,
                        profile = ownProfile,
                        avatarPath = ownAvatarPath,
                        onClick = { showProfileEditorDialog = true },
                        onQrClick = onOpenContactQr
                    )
                }

                item(key = "settings_quick_tiles") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsQuickTile(
                            icon = WuppGlyphs.QuickStarred,
                            label = stringResource(R.string.settings_tile_starred),
                            onClick = onOpenStarredChats,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        SettingsQuickTile(
                            icon = WuppGlyphs.QuickHistory,
                            label = stringResource(R.string.settings_tile_history),
                            onClick = onOpenMessageHistory,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        SettingsQuickTile(
                            icon = WuppGlyphs.QuickVault,
                            label = stringResource(R.string.settings_tile_vault),
                            onClick = onOpenMediaVault,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        SettingsQuickTile(
                            icon = WuppGlyphs.QuickStickers,
                            label = stringResource(R.string.settings_tile_stickers),
                            onClick = onOpenStickerStudio,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }

                item(key = "settings_landing_you") {
                    ExpressiveSegmentedGroup(title = "") {
                        ExpressiveSegmentedActionRow(
                            icon = SettingsCategory.ACCOUNT.icon,
                            title = SettingsCategory.ACCOUNT.label,
                            subtitle = SettingsCategory.ACCOUNT.subtitle,
                            onClick = { openCategory(SettingsCategory.ACCOUNT) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = SettingsCategory.PRIVACY.icon,
                            title = SettingsCategory.PRIVACY.label,
                            subtitle = SettingsCategory.PRIVACY.subtitle,
                            onClick = { openCategory(SettingsCategory.PRIVACY) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = SettingsCategory.STEALTH.icon,
                            title = SettingsCategory.STEALTH.label,
                            subtitle = when {
                                stealth.offlineMode -> stringResource(R.string.settings_page_stealth_offline)
                                stealthOnCount > 0 -> pluralStringResource(R.plurals.settings_page_stealth_count, stealthOnCount, stealthOnCount)
                                else -> SettingsCategory.STEALTH.subtitle
                            },
                            onClick = { openCategory(SettingsCategory.STEALTH) }
                        )
                    }
                }

                item(key = "settings_landing_app") {
                    ExpressiveSegmentedGroup(title = "") {
                        listOf(
                            SettingsCategory.CHATS,
                            SettingsCategory.HOME_SCREEN,
                            SettingsCategory.NOTIFICATIONS,
                            SettingsCategory.CALLS,
                            SettingsCategory.STORAGE
                        ).forEach { page ->
                            ExpressiveSegmentedActionRow(
                                icon = page.icon,
                                title = page.label,
                                subtitle = page.subtitle,
                                onClick = { openCategory(page) }
                            )
                        }
                    }
                }

                item(key = "settings_landing_more") {
                    ExpressiveSegmentedGroup(title = "") {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Language,
                            title = stringResource(R.string.settings_language_title),
                            subtitle = langSubtitle,
                            onClick = { showLanguageDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = SettingsCategory.HELP.icon,
                            title = SettingsCategory.HELP.label,
                            subtitle = SettingsCategory.HELP.subtitle,
                            onClick = { openCategory(SettingsCategory.HELP) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = SettingsCategory.UPDATES.icon,
                            title = SettingsCategory.UPDATES.label,
                            subtitle = when (val st = updateState) {
                                is UpdateUiState.UpdateAvailable -> appString(R.string.home_new_update_available, st.release.tagName)
                                is UpdateUiState.ReadyToInstall -> appString(R.string.home_ready_tap_to_install, st.release.tagName)
                                else -> appString(R.string.home_installed_v, BuildConfig.VERSION_NAME)
                            },
                            showDot = updatesDotActive,
                            onClick = { openCategory(SettingsCategory.UPDATES) }
                        )
                    }
                }
            }

            if (isSearching && !hasAnyVisibleSection) {
                item(key = "patch_search_empty") {
                    ExpressiveSegmentedContainer(position = ExpressiveSegmentPosition.SINGLE) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = appString(R.string.home_no_settings_match, settingsSearchQuery),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.BodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.ui_home_clear_search),
                                color = colors.accentGreen,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(WuppRadius.Medium))
                                    .clickable { settingsSearchQuery = "" }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (showAccountMain) {
                item(key = "settings_account_main") {
                    val activeAccount = accounts.firstOrNull { it.id == activeAccountId } ?: accounts.firstOrNull()
                    val acctSubtitle = buildString {
                        if (activeAccount != null) {
                            append(activeAccount.displayTitle)
                            val phone = activeAccount.displayPhone
                            if (phone.isNotBlank()) {
                                append(" (")
                                append(phone)
                                append(")")
                            }
                            append(" · ")
                        }
                        append(if (accounts.size == 1) appString(R.string.home_1_account_tap_to_add) else appString(R.string.home_accounts, accounts.size))
                    }
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.ACCOUNT)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.AccountSwitch,
                            title = appString(R.string.home_switch_or_add_whatsapp_account),
                            subtitle = acctSubtitle,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = { showAccountSwitcherSheet = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Gauge,
                            title = stringResource(R.string.settings_account_limits_title),
                            subtitle = stringResource(R.string.settings_account_limits_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showCompanionScopeDialog = true }
                        )
                        // Re-checked each time the app comes back, e.g. from the Open by default page.
                        var linkHostCount by remember { mutableIntStateOf(com.wa.beastclient.core.links.enabledLinkHostCount(context)) }
                        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                            linkHostCount = com.wa.beastclient.core.links.enabledLinkHostCount(context)
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.LinkOpen,
                            title = stringResource(R.string.links_settings_title),
                            subtitle = when {
                                linkHostCount < 0 -> stringResource(R.string.links_settings_subtitle)
                                linkHostCount == 0 -> stringResource(R.string.links_settings_off)
                                linkHostCount < com.wa.beastclient.core.links.WhatsAppLinks.HOSTS.size ->
                                    stringResource(R.string.links_settings_partial, linkHostCount, com.wa.beastclient.core.links.WhatsAppLinks.HOSTS.size)
                                else -> stringResource(R.string.links_settings_on)
                            },
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { com.wa.beastclient.core.links.openLinkDefaultsSettings(context) }
                        )
                    }
                }
            }

            if (showAccountBackup) {
                item(key = "settings_account_backup") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.ACCOUNT, stringResource(R.string.settings_group_backup))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CloudUp,
                            title = stringResource(R.string.settings_backup_row_title),
                            subtitle = stringResource(R.string.settings_backup_row_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { settingsBackupMode = SettingsBackupMode.BACKUP }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CloudDown,
                            title = stringResource(R.string.settings_restore_row_title),
                            subtitle = stringResource(R.string.settings_restore_row_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { settingsBackupMode = SettingsBackupMode.RESTORE }
                        )
                    }
                }
            }

            if (showPrivacyAccount) {
                item(key = "settings_privacy_account") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.PRIVACY)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.PrivacyKey,
                            title = stringResource(R.string.settings_wa_privacy_title),
                            subtitle = stringResource(R.string.settings_wa_privacy_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showAccountPrivacyDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.BlockedPerson,
                            title = stringResource(R.string.settings_blocked_contacts_title),
                            subtitle = stringResource(R.string.settings_blocked_contacts_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showBlockedContactsDialog = true }
                        )
                    }
                }
            }

            if (showPrivacyLock) {
                item(key = "settings_privacy_lock") {
                    val lockSubtitle = when {
                        appLockConfig.mode == AppLockMode.DEVICE -> stringResource(R.string.settings_applock_row_subtitle_device)
                        appLockConfig.mode == AppLockMode.CUSTOM_PIN -> stringResource(R.string.settings_applock_row_subtitle_pin)
                        appLockConfig.hasSecretCode -> stringResource(R.string.settings_applock_row_subtitle_secret)
                        else -> stringResource(R.string.settings_applock_row_subtitle_off)
                    }
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.PRIVACY, stringResource(R.string.settings_group_app_lock))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Padlock,
                            title = stringResource(R.string.settings_applock_row_title),
                            subtitle = lockSubtitle,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showAppLockDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Screenshot,
                            title = stringResource(R.string.settings_allow_screenshots_title),
                            checked = appLockConfig.allowScreenshots,
                            position = if (appLockConfig.mode != AppLockMode.OFF) {
                                ExpressiveSegmentPosition.MIDDLE
                            } else {
                                ExpressiveSegmentPosition.BOTTOM
                            },
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_allow_screenshots_title) to
                                    context.getString(R.string.settings_allow_screenshots_subtitle)
                            },
                            onCheckedChange = { AppLockManager.setAllowScreenshots(it) }
                        )
                        if (appLockConfig.mode != AppLockMode.OFF) {
                            ExpressiveSegmentedActionRow(
                                icon = WuppGlyphs.LockNow,
                                title = stringResource(R.string.settings_lock_now_title),
                                subtitle = stringResource(R.string.settings_lock_now_subtitle),
                                position = ExpressiveSegmentPosition.BOTTOM,
                                onClick = { AppLockManager.lockNow() }
                            )
                        }
                    }
                }
            }

            if (showStealthOffline) {
                item(key = "settings_stealth_offline") {
                    StealthOfflineHero(
                        checked = stealth.offlineMode,
                        onCheckedChange = { viewModel.setOfflineMode(it) }
                    )
                }
            }

            if (showStealthOthers) {
                item(key = "settings_stealth_others") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STEALTH, stringResource(R.string.settings_group_others_see))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Ghost,
                            title = appString(R.string.home_ghost_mode_freeze_last_seen),
                            checked = stealth.ghostPresence,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_ghost_mode_freeze_last_seen) to
                                    appString(R.string.home_keeps_your_online_status_typing_indicator)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(ghostPresence = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.GhostSwap,
                            title = appString(R.string.ghost_profiles_title),
                            checked = stealth.ghostProfilesEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ghost_profiles_title) to
                                    appString(R.string.ghost_profiles_info)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(ghostProfilesEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.ConfirmSend,
                            title = appString(R.string.home_outbound_activity_confirmation),
                            checked = stealth.ghostOutboundGuardPrompt,
                            enabled = stealth.ghostPresence,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_outbound_activity_confirmation) to
                                    appString(R.string.home_asks_for_confirmation_before_sending_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(ghostOutboundGuardPrompt = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TickSlash,
                            title = appString(R.string.home_hide_read_receipts),
                            checked = stealth.hideReadReceipts,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_read_receipts) to
                                    (appString(R.string.home_read_incoming_messages_privately_without_sending) +
                                        "\n\n" + appString(R.string.hide_read_receipts_still_see_others))
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideReadReceipts = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.ReplyTick,
                            title = appString(R.string.home_blue_ticks_after_reply),
                            checked = stealth.blueTicksAfterReply,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_blue_ticks_after_reply) to
                                    appString(R.string.home_keep_received_messages_unread_when_opening)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(blueTicksAfterReply = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.HeadphonesSlash,
                            title = appString(R.string.home_hide_played_receipts),
                            checked = stealth.hidePlayedReceipts,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_played_receipts) to
                                    appString(R.string.home_play_voice_notes_and_audio_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hidePlayedReceipts = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TypingBubble,
                            title = appString(R.string.home_hide_typing_amp_recording),
                            checked = stealth.hideTypingRecording,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_typing_amp_recording) to
                                    appString(R.string.home_suppresses_typing_and_recording_audio_indicators)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideTypingRecording = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.Forward,
                            title = appString(R.string.home_hide_forwarded_flag),
                            checked = stealth.hideForwardedFlag,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_forwarded_flag) to
                                    appString(R.string.home_hide_forwarded_flag_info)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideForwardedFlag = it) }
                            }
                        )
                    }
                }
            }

            if (showStealthKeeps) {
                item(key = "settings_stealth_keeps") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STEALTH, stringResource(R.string.settings_group_wupp_keeps))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TrashRestore,
                            title = appString(R.string.home_anti_delete_messages_amp_statuses),
                            checked = stealth.antiDeleteEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_anti_delete_messages_amp_statuses) to
                                    appString(R.string.home_keeps_messages_media_and_statuses_even)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(antiDeleteEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Hourglass,
                            title = appString(R.string.home_disappearing_message_immunity),
                            checked = stealth.disappearingImmunity,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_disappearing_message_immunity) to
                                    appString(R.string.home_prevents_ephemeral_timers_from_expiring_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(disappearingImmunity = it) }
                            }
                        )
                        // View once isn't offered as a setting. This row only shows while it's still on from an
                        // older version, so you can turn it off and go back to standard linking.
                        if (bridgeStatus.isAndroidCompanion) {
                            ExpressiveSegmentedSwitchRow(
                                icon = WuppGlyphs.OnceRing,
                                title = appString(R.string.home_view_once_media),
                                checked = bridgeStatus.isAndroidCompanion,
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onInfoClick = {
                                    infoDialogContent = appString(R.string.home_view_once_media) to
                                        appString(R.string.home_receives_opens_and_saves_view_once)
                                },
                                onCheckedChange = { wantEnabled ->
                                    if (wantEnabled != bridgeStatus.isAndroidCompanion) {
                                        val key = com.wa.beastclient.ui.components.ExperimentalFeatures.VIEW_ONCE_LINKING
                                        if (wantEnabled && !com.wa.beastclient.ui.components.ExperimentalFeatures.hasSeen(context, key)) {
                                            pendingExperimental = Triple(key, appString(R.string.home_view_once_media)) {
                                                pendingViewOnceModeToggle = true
                                            }
                                        } else {
                                            pendingViewOnceModeToggle = wantEnabled
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (showStealthScreen) {
                item(key = "settings_stealth_screen") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STEALTH, stringResource(R.string.settings_group_on_screen))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Mask,
                            title = appString(R.string.ui_per_chat_quick_controls_hide_names_dps_in_chats),
                            checked = stealth.hideChatContactNames && stealth.hideChatProfilePictures,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_per_chat_quick_controls_hide_names_dps_in_chats) to
                                    appString(R.string.home_turns_on_both_contact_name_masking)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        hideChatContactNames = enabled,
                                        hideChatProfilePictures = enabled
                                    )
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.NameTag,
                            title = appString(R.string.home_hide_contact_names_in_chats),
                            checked = stealth.hideChatContactNames,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_contact_names_in_chats) to
                                    appString(R.string.home_replaces_contact_group_and_sender_names)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChatContactNames = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AvatarHidden,
                            title = appString(R.string.home_hide_profile_pictures_dps_in_chats),
                            checked = stealth.hideChatProfilePictures,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_profile_pictures_dps_in_chats) to
                                    appString(R.string.home_hides_contact_and_participant_profile_photos)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChatProfilePictures = it) }
                            }
                        )
                    }
                }
            }

            if (!isSearching && selectedCategory == SettingsCategory.STEALTH) {
                item(key = "settings_stealth_footer") {
                    Text(
                        text = stringResource(R.string.settings_stealth_footer),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }

            if (showChatsTheme) {
                item(key = "settings_chats_theme") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CHATS)) {
                        ExpressiveSegmentedContainer(position = ExpressiveSegmentPosition.MIDDLE) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    SettingsIconDisc(icon = WuppGlyphs.CatAppearance)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.settings_theme_title),
                                            color = colors.textPrimary,
                                            fontSize = WuppTextSize.Title,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = buildString {
                                                append(stealth.themeMode.label)
                                                append(" — ")
                                                append(stealth.themeMode.tagline)
                                                if (stealth.dynamicMaterialYou) append(" · Material You")
                                            },
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.Body
                                        )
                                    }
                                }
                                ThemeSelectorGrid(
                                    selectedTheme = stealth.themeMode,
                                    onSelectTheme = { viewModel.setThemeMode(it) },
                                    extraContent = {
                                        com.wa.beastclient.ui.components.StyleStudioSection(
                                            iconPack = stealth.iconPack,
                                            onSelectIconPack = { viewModel.setIconPack(it) },
                                            tickStyle = stealth.tickStyle,
                                            onSelectTickStyle = { viewModel.setTickStyle(it) },
                                            bubbleStyle = stealth.bubbleStyle,
                                            onSelectBubbleStyle = { viewModel.setBubbleStyle(it) },
                                            themeMode = stealth.themeMode
                                        )
                                    },
                                    selectedAccent = stealth.accentColor,
                                    onSelectAccent = { viewModel.setAccentColor(it) },
                                    followSystemTheme = stealth.followSystemTheme,
                                    onToggleFollowSystemTheme = { viewModel.setFollowSystemTheme(it) },
                                    pureBlackOled = stealth.pureBlackOled,
                                    onTogglePureBlackOled = { viewModel.setPureBlackOled(it) },
                                    dynamicMaterialYou = stealth.dynamicMaterialYou,
                                    onToggleDynamicMaterialYou = { viewModel.setDynamicMaterialYou(it) },
                                    bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
                                    onBubbleCornerRadiusChange = { viewModel.setBubbleCornerRadiusDp(it) },
                                    bubbleTails = stealth.bubbleTails,
                                    onToggleBubbleTails = { viewModel.setBubbleTails(it) },
                                    bubbleTailOnTop = stealth.bubbleTailOnTop,
                                    onToggleBubbleTailOnTop = { on -> viewModel.updateGlobalStealth { c -> c.copy(bubbleTailOnTop = on) } },
                                    customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
                                    customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
                                    onCustomBubbleColorsChange = { outArgb, inArgb -> viewModel.setCustomBubbleColors(outArgb, inArgb) },
                                    selectedFontStyle = stealth.fontStyle,
                                    hasImportedFont = stealth.customFontPath.isNotBlank(),
                                    onSelectFontStyle = { viewModel.setFontStyle(it) },
                                    onImportCustomFontUri = { viewModel.importCustomFontFromUri(it) }
                                )
                            }
                        }
                    }
                }
            }

            if (showChatsDisplay) {
                item(key = "settings_chats_display") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CHATS, stringResource(R.string.settings_group_display))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wallpaper,
                            title = stringResource(R.string.settings_wallpaper_title),
                            subtitle = describeChatWallpaper(stealth.chatWallpaperUri),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showWallpaperDialog = true }
                        )
                        ExpressiveSegmentedSliderRow(
                            icon = WuppGlyphs.FontSize,
                            title = stringResource(R.string.settings_font_size_title),
                            valueLabel = formatFontScaleLabel(stealth.chatFontScale),
                            // Same range the setting is saved with; values past it did nothing.
                            value = stealth.chatFontScale.coerceIn(0.85f, 1.25f),
                            valueRange = 0.85f..1.25f,
                            steps = 7,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onValueChange = { scale ->
                                viewModel.updateGlobalStealth { c -> c.copy(chatFontScale = scale) }
                            },
                            onClick = { showFontSizeDialog = true }
                        )
                        // #499: stickers can be made smaller (or a bit bigger) than the default.
                        ExpressiveSegmentedSliderRow(
                            icon = WuppGlyphs.AttachSticker,
                            title = stringResource(R.string.settings_sticker_size_title),
                            valueLabel = stringResource(
                                R.string.settings_sticker_size_value,
                                stealth.stickerSizeDp * 100 / com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP
                            ),
                            value = stealth.stickerSizeDp.toFloat(),
                            valueRange = com.wa.beastclient.domain.stealth.STICKER_SIZE_MIN_DP.toFloat()..
                                com.wa.beastclient.domain.stealth.STICKER_SIZE_MAX_DP.toFloat(),
                            steps = (com.wa.beastclient.domain.stealth.STICKER_SIZE_MAX_DP -
                                com.wa.beastclient.domain.stealth.STICKER_SIZE_MIN_DP) / 10 - 1,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onValueChange = { dp ->
                                viewModel.updateGlobalStealth { c -> c.copy(stickerSizeDp = dp.roundToInt()) }
                            },
                            onClick = {
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(stickerSizeDp = com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP)
                                }
                            }
                        )
                        // #497: emoji look in chats.
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ReactionAdd,
                            title = stringResource(R.string.emoji_style_title),
                            subtitle = stringResource(com.wa.beastclient.data.emoji.EmojiStyle.fromKey(stealth.emojiStyle).labelRes),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showEmojiStyleDialog = true }
                        )
                        val reactionPreview = stealth.quickReactionEmojis
                            .ifEmpty { StealthMatrixManager.DEFAULT_QUICK_REACTIONS }
                            .joinToString("  ")
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ReactionAdd,
                            title = stringResource(R.string.settings_reactions_title),
                            subtitle = reactionPreview,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showReactionDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Typeface,
                            title = stringResource(R.string.settings_system_font_title),
                            checked = stealth.useSystemFont,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_system_font_title) to
                                    context.getString(R.string.settings_system_font_subtitle)
                            },
                            onCheckedChange = { viewModel.setUseSystemFont(it) }
                        )
                    }
                }
            }

            if (showChatsBar) {
                item(key = "settings_chats_bar") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CHATS, stringResource(R.string.settings_group_message_bar))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.EnterKey,
                            title = stringResource(R.string.settings_enter_sends_title),
                            checked = stealth.enterIsSend,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_enter_sends_title) to
                                    context.getString(R.string.settings_enter_sends_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(enterIsSend = it) }
                            }
                        )
                        // #483: rearrange the message bar buttons.
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachCamera,
                            title = stringResource(R.string.settings_composer_swap_camera_title),
                            checked = stealth.composerSwapCameraAndAttach,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_composer_swap_camera_title) to
                                    context.getString(R.string.settings_composer_swap_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(composerSwapCameraAndAttach = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachGallery,
                            title = stringResource(R.string.settings_composer_attach_inside_title),
                            checked = stealth.composerAttachInsideField,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_composer_attach_inside_title) to
                                    context.getString(R.string.settings_composer_attach_inside_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(composerAttachInsideField = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.StickerCheck,
                            title = stringResource(R.string.settings_confirm_sticker_title),
                            checked = stealth.confirmStickerSend,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_confirm_sticker_title) to
                                    context.getString(R.string.settings_confirm_sticker_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(confirmStickerSend = it) }
                            }
                        )
                    }
                }
            }

            if (showChatsTime) {
                item(key = "settings_chats_time") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CHATS, stringResource(R.string.settings_group_time))) {
                        val clockFormatSubtitle = when (stealth.clockFormat) {
                            WuppClockFormat.SYSTEM -> appString(R.string.home_follow_device_clock, if (LocalWuppUse24Hour.current) WuppClockFormat.HOUR_24.label else WuppClockFormat.HOUR_12.label)
                            WuppClockFormat.HOUR_24 -> appString(R.string.home_24_hour_14_30)
                            WuppClockFormat.HOUR_12 -> appString(R.string.home_12_hour_2_30_pm)
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Clock24,
                            title = appString(R.string.ui_home_time_format),
                            subtitle = clockFormatSubtitle,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showClockFormatDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Stopwatch,
                            title = stringResource(R.string.settings_look_seconds_title),
                            checked = stealth.showSecondsInTimestamps,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_seconds_title) to
                                    context.getString(R.string.settings_look_seconds_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(showSecondsInTimestamps = it) }
                            }
                        )
                    }
                }
            }

            if (showChatsTranscripts) {
                item(key = "settings_chats_transcripts") {
                    val transcriptState by com.wa.beastclient.data.media.VoiceTranscriptionManager.state
                        .collectAsStateWithLifecycle()
                    val selectedLang = remember(transcriptState.languageCode) {
                        com.wa.beastclient.data.media.VoiceTranscriptionManager.languageForCode(
                            transcriptState.languageCode
                        )
                    }
                    val langDisplay = if (selectedLang.code == "auto") {
                        stringResource(R.string.voice_transcript_language_auto)
                    } else {
                        selectedLang.nativeName
                    }
                    val langSubtitle = if (transcriptState.isModelDownloaded) {
                        val sizeMb = (transcriptState.modelSizeBytes / (1024L * 1024L))
                            .toInt()
                            .coerceAtLeast(com.wa.beastclient.data.media.VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB)
                        stringResource(R.string.voice_transcript_language_downloaded, langDisplay, sizeMb)
                    } else {
                        stringResource(
                            R.string.voice_transcript_language_not_downloaded,
                            com.wa.beastclient.data.media.VoiceTranscriptionManager.MODEL_DISPLAY_SIZE_MB
                        )
                    }
                    ExpressiveSegmentedGroup(
                        title = groupTitle(
                            SettingsCategory.CHATS,
                            stringResource(R.string.voice_transcript_settings_title)
                        )
                    ) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachAudio,
                            title = stringResource(R.string.voice_transcript_settings_title),
                            checked = transcriptState.enabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.voice_transcript_settings_title) to
                                    context.getString(R.string.voice_transcript_settings_subtitle)
                            },
                            onCheckedChange = { enable ->
                                if (enable && !transcriptState.isModelDownloaded) {
                                    showVoiceTranscriptSetupDialog = true
                                } else {
                                    com.wa.beastclient.data.media.VoiceTranscriptionManager.setEnabled(context, enable)
                                }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Language,
                            title = stringResource(R.string.voice_transcript_language_title),
                            subtitle = langSubtitle,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { showVoiceTranscriptSetupDialog = true }
                        )
                    }
                }
            }

            if (showHomeList) {
                item(key = "settings_home_list") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.HOME_SCREEN, stringResource(R.string.settings_group_chat_list))) {
                        val navAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
                        val navOrderAll = resolveHomeTabOrder(
                            separateGroupsAndChats = stealth.separateGroupsAndChats,
                            separateChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels,
                            hiddenNavTabs = emptySet()
                        )
                        val navOrderVisible = resolveHomeTabOrder(
                            separateGroupsAndChats = stealth.separateGroupsAndChats,
                            separateChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels,
                            hiddenNavTabs = navAppearance.hiddenNavTabs
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.NavBar,
                            title = appString(R.string.nav_edit_title),
                            subtitle = appString(R.string.home_of_tabs_visible, navOrderVisible.size, navOrderAll.size),
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { onOpenNavBarEditor() }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.GroupsSplit,
                            title = stringResource(R.string.settings_look_separate_groups_title),
                            checked = stealth.separateGroupsAndChats,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_separate_groups_title) to
                                    context.getString(R.string.settings_look_separate_groups_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(separateGroupsAndChats = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.ChannelSplit,
                            title = stringResource(R.string.settings_look_separate_channels_title),
                            checked = stealth.separateChannelsTab,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_separate_channels_title) to
                                    context.getString(R.string.settings_look_separate_channels_subtitle)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        separateChannelsTab = enabled,
                                        hideChannels = if (enabled) false else c.hideChannels
                                    )
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.MegaphoneSlash,
                            title = stringResource(R.string.settings_look_hide_channels_title),
                            checked = stealth.hideChannels,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_channels_title) to
                                    context.getString(R.string.settings_look_hide_channels_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChannels = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Rows,
                            title = stringResource(R.string.settings_look_compact_rows_title),
                            checked = stealth.compactChatRows,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_compact_rows_title) to
                                    context.getString(R.string.settings_look_compact_rows_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(compactChatRows = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Peek,
                            title = appString(R.string.home_chat_preview_on_long_press),
                            checked = stealth.chatPreviewOnLongPress,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_chat_preview_on_long_press) to
                                    appString(R.string.home_long_pressing_a_chat_opens_a)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(chatPreviewOnLongPress = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.CameraSlash,
                            title = stringResource(R.string.settings_look_hide_camera_title),
                            checked = stealth.hideHomeCameraShortcut,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_camera_title) to
                                    context.getString(R.string.settings_look_hide_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideHomeCameraShortcut = it) }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.settings_look_meta_ai_button_title),
                            subtitle = metaAiButtonPlaceLabel(stealth.metaAiButtonPlace),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_meta_ai_button_title) to
                                    context.getString(R.string.settings_look_meta_ai_button_subtitle)
                            },
                            onClick = { showMetaAiPlaceDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BadgeSlash,
                            title = stringResource(R.string.settings_look_hide_badges_title),
                            checked = stealth.hideStealthStatusBadges,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_badges_title) to
                                    context.getString(R.string.settings_look_hide_badges_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideStealthStatusBadges = it) }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wallpaper,
                            title = stringResource(R.string.home_wallpaper_title),
                            subtitle = stringResource(
                                if (stealth.homeWallpaperUri.startsWith("file:")) R.string.home_wallpaper_on else R.string.home_wallpaper_none
                            ),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showHomeWallpaperDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Layout,
                            title = stringResource(R.string.settings_look_classic_ui_title),
                            checked = stealth.classicFlatLook,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_classic_ui_title) to
                                    context.getString(R.string.settings_look_classic_ui_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(classicFlatLook = it) }
                            }
                        )
                    }
                }
            }

            if (showHomeStatus) {
                item(key = "settings_home_status") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.HOME_SCREEN, stringResource(R.string.settings_group_status))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Columns,
                            title = stringResource(R.string.settings_look_vertical_status_title),
                            checked = stealth.statusVerticalLayout,
                            position = ExpressiveSegmentPosition.TOP,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_vertical_status_title) to
                                    context.getString(R.string.settings_look_vertical_status_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(statusVerticalLayout = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.StatusHold,
                            title = stringResource(R.string.settings_status_auto_advance_title),
                            checked = stealth.statusAutoAdvance,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_status_auto_advance_title) to
                                    context.getString(R.string.settings_status_auto_advance_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(statusAutoAdvance = it) }
                            }
                        )
                        // #574: keep other people's statuses longer than WhatsApp's 24 hours.
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Clock24,
                            title = stringResource(R.string.settings_status_keep_title),
                            subtitle = statusKeepLabel(stealth.statusKeepHours),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_status_keep_title) to
                                    context.getString(R.string.settings_status_keep_subtitle)
                            },
                            onClick = { showStatusKeepDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.IdCard,
                            title = stringResource(R.string.settings_look_always_bio_title),
                            checked = stealth.alwaysShowContactBio,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_always_bio_title) to
                                    context.getString(R.string.settings_look_always_bio_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(alwaysShowContactBio = it) }
                            }
                        )
                    }
                }
            }

            if (showHomeContacts) {
                item(key = "settings_home_contacts") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.HOME_SCREEN, stringResource(R.string.settings_group_contact_names))) {
                        val fallbackActive = stealth.localContactFallbackEnabled && hasContactsPermission
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AddressBook,
                            title = appString(R.string.home_local_contact_names_fallback),
                            checked = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_local_contact_names_fallback) to
                                    appString(R.string.home_reads_your_phone_s_contacts_locally)
                            },
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    if (DeviceContactFallbackResolver.hasReadContactsPermission(context)) {
                                        hasContactsPermission = true
                                        viewModel.setLocalContactFallbackEnabled(true)
                                    } else {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                } else {
                                    viewModel.setLocalContactFallbackEnabled(false)
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhonebookStar,
                            title = appString(R.string.home_prefer_phonebook_contact_names),
                            checked = stealth.preferPhonebookContactNames,
                            enabled = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_prefer_phonebook_contact_names) to
                                    appString(R.string.home_shows_the_saved_name_from_your)
                            },
                            onCheckedChange = { prefer ->
                                viewModel.setPreferPhonebookContactNames(prefer)
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.BookRefresh,
                            title = appString(R.string.home_refresh_phonebook_contacts),
                            subtitle = if (fallbackActive) {
                                appString(R.string.home_re_scan_your_device_contacts_and)
                            } else {
                                appString(R.string.home_turn_on_local_contact_names_fallback)
                            },
                            enabled = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                viewModel.syncDeviceContactFallbacks(forceRefresh = true, notifyUser = true)
                            }
                        )
                    }
                }
            }

            if (showHomeMotion) {
                item(key = "settings_home_motion") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.HOME_SCREEN, stringResource(R.string.settings_group_motion))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Gauge,
                            title = stringResource(R.string.settings_look_smooth_mode_title),
                            // Not remembered: it also follows what Wupp learned about this phone.
                            checked = com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(context, stealth.smoothMode),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_smooth_mode_title) to
                                    context.getString(R.string.settings_look_smooth_mode_subtitle)
                            },
                            onCheckedChange = {
                                val pref = if (it) {
                                    com.wa.beastclient.core.perf.DevicePerformance.SMOOTH_ON
                                } else {
                                    com.wa.beastclient.core.perf.DevicePerformance.SMOOTH_OFF
                                }
                                viewModel.updateGlobalStealth { c -> c.copy(smoothMode = pref) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.RefreshWave,
                            title = stringResource(R.string.settings_look_refresh_title),
                            checked = stealth.highRefreshRate,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_refresh_title) to
                                    context.getString(R.string.settings_look_refresh_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(highRefreshRate = it) }
                            }
                        )
                    }
                }
            }

            if (showNotifBackground) {
                item(key = "settings_notif_background") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.NOTIFICATIONS, stringResource(R.string.settings_group_keep_running))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.BatteryBolt,
                            title = appString(R.string.home_unrestricted_battery_24_7_sync),
                            subtitle = if (isBatteryUnrestricted) {
                                appString(R.string.home_allowed_android_won_t_kill_background)
                            } else {
                                appString(R.string.home_allow_unrestricted_background_use)
                            },
                            showDot = !isBatteryUnrestricted,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = {
                                WaRealtimeService.openBatteryOptimizationSettings(context)
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = if (isSyncNotifHidden) WuppGlyphs.BannerOff else WuppGlyphs.BannerOn,
                            title = if (isSyncNotifHidden) appString(R.string.home_persistent_sync_banner) else appString(R.string.home_hide_persistent_sync_banner),
                            subtitle = if (isSyncNotifHidden) {
                                appString(R.string.home_hidden_24_7_sync_amp_alerts)
                            } else {
                                appString(R.string.home_hide_constant_notification_without_breaking_sync)
                            },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                if (isSyncNotifHidden) {
                                    WaRealtimeService.openNotificationChannelSettings(
                                        context = context,
                                        channelId = WaRealtimeService.CHANNEL_ID
                                    )
                                } else {
                                    showHideNotifGuide = true
                                }
                            }
                        )
                    }
                }
            }

            if (showNotifMessages) {
                item(key = "settings_notif_messages") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.NOTIFICATIONS, stringResource(R.string.settings_group_messages))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BellDot,
                            title = stringResource(R.string.settings_notify_dm_title),
                            checked = stealth.notifyDmEnabled,
                            position = ExpressiveSegmentPosition.TOP,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_dm_title) to
                                    context.getString(R.string.settings_notify_dm_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyDmEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BellRinging,
                            title = stringResource(R.string.settings_notify_group_title),
                            checked = stealth.notifyGroupEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_group_title) to
                                    context.getString(R.string.settings_notify_group_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyGroupEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PreviewBanner,
                            title = stringResource(R.string.settings_notify_preview_title),
                            checked = stealth.notifyShowPreview,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_preview_title) to
                                    context.getString(R.string.settings_notify_preview_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyShowPreview = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.NotifyStack,
                            title = stringResource(R.string.settings_notify_group_bundle_title),
                            checked = stealth.groupMessageNotifications,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_group_bundle_title) to
                                    context.getString(R.string.settings_notify_group_bundle_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(groupMessageNotifications = it) }
                            }
                        )
                        // #535: pick the message tone and the call ringtone from the phone's sounds.
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Speaker,
                            title = stringResource(R.string.settings_message_tone_title),
                            subtitle = stringResource(R.string.settings_message_tone_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { WaRealtimeService.openMessageToneSettings(context) }
                        )
                        CallRingtoneRow(
                            selectedUri = stealth.callRingtoneUri,
                            onPicked = { picked -> viewModel.updateGlobalStealth { c -> c.copy(callRingtoneUri = picked) } }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Vibrate,
                            title = stringResource(R.string.settings_notify_vibrate_title),
                            checked = stealth.notifyVibrateEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_vibrate_title) to
                                    context.getString(R.string.settings_notify_vibrate_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyVibrateEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Speaker,
                            title = appString(R.string.home_conversation_sounds),
                            subtitle = appString(R.string.home_play_audio_effects_for_incoming_and_2),
                            checked = stealth.chatSoundsEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_conversation_sounds) to
                                    appString(R.string.home_play_audio_effects_for_incoming_and)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(chatSoundsEnabled = it) }
                            }
                        )
                    }
                }
            }

            if (showNotifRead) {
                item(key = "settings_notif_read") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.NOTIFICATIONS, stringResource(R.string.settings_read_popup_title))) {
                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.DoneAll,
                            title = stringResource(R.string.settings_read_popup_title),
                            subtitle = stealth.readPopupScope.title,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_read_popup_title) to
                                    context.getString(R.string.settings_read_popup_subtitle)
                            },
                            onClick = { showReadPopupScopeDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.SwapVert,
                            title = stringResource(R.string.settings_read_popup_position_title),
                            subtitle = stealth.readPopupPosition.title,
                            enabled = stealth.readPopupScope != ReadPopupScope.OFF,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_read_popup_position_title) to
                                    context.getString(R.string.settings_read_popup_position_subtitle)
                            },
                            onClick = { showReadPopupPositionDialog = true }
                        )
                    }
                }
            }

            if (showCallsSetup) {
                item(key = "settings_calls_setup") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CALLS)) {
                        val nativeActive = stealth.callBackendMode != CallBackendMode.OFF
                        val linkBadge = if (nativeActive) appString(R.string.home_native_voip) else appString(R.string.home_official_app)
                        val statusSummary = when {
                            stealth.offlineMode -> appString(R.string.home_paused_while_offline_mode_is_enabled)
                            !nativeActive -> appString(R.string.calling_setup_handing_off_calls_to_official_whatsapp)
                            else -> appString(R.string.home_active_backend, stealth.callBackendMode.title)
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CallSetup,
                            title = appString(R.string.home_in_app_calling_setup_amp_mode),
                            subtitle = statusSummary,
                            badgeText = linkBadge,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = { showCallingSetupDialog = true }
                        )
                        // Android 14+ can block the call screen over the lock screen; older versions always allow it.
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            ExpressiveSegmentedActionRow(
                                icon = WuppGlyphs.Padlock,
                                title = stringResource(R.string.call_full_screen_title),
                                subtitle = stringResource(
                                    if (isFullScreenCallsAllowed) R.string.call_full_screen_on else R.string.call_full_screen_off
                                ),
                                showDot = !isFullScreenCallsAllowed,
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onClick = { com.wa.beastclient.core.calling.FullScreenCallAccess.openSettings(context) }
                            )
                        }
                    }
                }
            }

            if (showCallsMode) {
                item(key = "settings_calls_mode") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CALLS, stringResource(R.string.settings_group_call_mode))) {
                        val orderedModes = listOf(CallBackendMode.ALWAYS_READY, CallBackendMode.SMART_WARM, CallBackendMode.OFF)
                        orderedModes.forEach { mode ->
                            val selected = stealth.callBackendMode == mode
                            ExpressiveSegmentedSwitchRow(
                                icon = WuppGlyphs.Switches,
                                title = mode.title,
                                subtitle = mode.subtitle,
                                checked = selected,
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        viewModel.updateGlobalStealth { c -> c.copy(callBackendMode = mode) }
                                    } else if (selected && mode != CallBackendMode.OFF) {
                                        viewModel.updateGlobalStealth { c -> c.copy(callBackendMode = CallBackendMode.OFF) }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (showCallsIncoming) {
                item(key = "settings_calls_incoming") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CALLS, stringResource(R.string.settings_group_incoming_calls))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.RingHandoff,
                            title = appString(R.string.home_let_official_whatsapp_ring_instead),
                            checked = stealth.suppressIncomingRingWhenOfficialInstalled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_let_official_whatsapp_ring_instead) to
                                    appString(R.string.home_silences_wupp_s_incoming_ringtone_and)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        suppressIncomingRingWhenOfficialInstalled = enabled,
                                        officialCallMuteConfirmed = if (enabled) false else c.officialCallMuteConfirmed
                                    )
                                }
                                com.wa.beastclient.core.calling.CallStateManager.onConfigChanged(
                                    com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value
                                )
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhoneQuestion,
                            title = appString(R.string.ui_whats_app_settings_silence_unknown_callers),
                            subtitle = appString(R.string.home_quietly_silence_unsaved_numbers_without_declining),
                            checked = stealth.antiCallMode == AntiCallMode.SILENCE_UNSAVED,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_whats_app_settings_silence_unknown_callers) to
                                    appString(R.string.home_enables_whatsapp_s_official_silence_unknown)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.setSilenceUnknownCallers(enabled)
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.PhoneShield,
                            title = appString(R.string.ui_home_anti_call_protection),
                            subtitle = stealth.antiCallMode.subtitle,
                            badgeText = stealth.antiCallMode.badgeLabel.ifBlank { null },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showAntiCallDialog = true }
                        )
                    }
                }
            }

            if (showCallsDuring) {
                item(key = "settings_calls_during") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.CALLS, stringResource(R.string.settings_group_during_call))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.PipTap,
                            title = appString(R.string.home_video_preview_tap_action),
                            subtitle = stealth.callPipTapAction.title,
                            badgeText = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) appString(R.string.home_swap) else appString(R.string.home_flip),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                val next = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) {
                                    CallPipTapAction.FLIP_CAMERA
                                } else {
                                    CallPipTapAction.SWAP_LAYOUT
                                }
                                viewModel.updateGlobalStealth { c -> c.copy(callPipTapAction = next) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Record,
                            title = appString(R.string.home_auto_record_in_app_calls),
                            checked = stealth.autoRecordCalls,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_auto_record_in_app_calls) to
                                    appString(R.string.home_automatically_saves_dual_sided_call_audio)
                            },
                            onCheckedChange = { on ->
                                val key = com.wa.beastclient.ui.components.ExperimentalFeatures.CALL_RECORDING
                                if (on && !com.wa.beastclient.ui.components.ExperimentalFeatures.hasSeen(context, key)) {
                                    pendingExperimental = Triple(key, appString(R.string.home_auto_record_in_app_calls)) {
                                        viewModel.setAutoRecordCalls(true)
                                    }
                                } else {
                                    viewModel.setAutoRecordCalls(on)
                                }
                            }
                        )
                    }
                }
            }

            if (showStorageMain) {
                item(key = "settings_storage_main") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STORAGE)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Database,
                            title = stringResource(R.string.settings_manage_storage_title),
                            subtitle = stringResource(R.string.settings_manage_storage_subtitle),
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = { showStorageUsageDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachCamera,
                            title = stringResource(R.string.settings_in_app_camera_title),
                            checked = stealth.useInAppCamera,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.settings_in_app_camera_title) to
                                    appString(R.string.settings_in_app_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(useInAppCamera = it) }
                            }
                        )
                    }
                }
            }

            if (showStorageAuto) {
                item(key = "settings_storage_auto") {
                    ExpressiveSegmentedGroup(
                        title = groupTitle(SettingsCategory.STORAGE, stringResource(R.string.ui_contact_info_media_auto_download)),
                        footer = stringResource(R.string.settings_auto_download_voice_messages_always)
                    ) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.DownloadTray,
                            title = appString(R.string.ui_contact_info_media_auto_download),
                            checked = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_contact_info_media_auto_download) to
                                    appString(R.string.home_automatically_downloads_incoming_photos_audio_videos)
                            },
                            onCheckedChange = { viewModel.setAutoDownloadEnabled(it) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Signal,
                            title = appString(R.string.home_when_using_mobile_data),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadMobileMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.MOBILE }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wifi,
                            title = appString(R.string.home_when_connected_on_wi_fi),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadWifiMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.WIFI }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Globe,
                            title = appString(R.string.home_when_roaming),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadRoamingMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.ROAMING }
                        )
                    }
                }
            }

            if (showStorageGallery) {
                item(key = "settings_storage_gallery") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STORAGE, stringResource(R.string.settings_group_gallery))) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhotoStack,
                            title = appString(R.string.ui_contact_info_media_visibility),
                            checked = stealth.mediaVisibilityInGallery,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_contact_info_media_visibility) to
                                    appString(R.string.home_shows_newly_downloaded_media_in_your)
                            },
                            onCheckedChange = { viewModel.setMediaVisibilityInGallery(it) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ImageSlash,
                            title = appString(R.string.home_hide_contact_media_from_gallery),
                            subtitle = if (!stealth.mediaVisibilityInGallery) {
                                appString(R.string.home_all_media_is_already_hidden_from)
                            } else if (stealth.hiddenGalleryJids.isEmpty()) {
                                appString(R.string.home_keep_specific_contacts_or_groups_out)
                            } else {
                                if (stealth.hiddenGalleryJids.size == 1) appString(R.string.home_one_chat_hidden) else appString(R.string.home_chats_hidden, stealth.hiddenGalleryJids.size)
                            },
                            enabled = stealth.mediaVisibilityInGallery,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { showGalleryContactsDialog = true }
                        )
                    }
                }
            }

            if (showStorageSaved) {
                item(key = "settings_storage_saved") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.STORAGE, stringResource(R.string.home_saved_items))) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.HistoryDoc,
                            title = appString(R.string.home_deleted_amp_edited_message_history),
                            subtitle = appString(R.string.home_recovered_deleted_messages_and_edit_timelines),
                            badgeText = if (savedHistoryCount > 0) "$savedHistoryCount" else null,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = onOpenMessageHistory
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Vault,
                            title = appString(R.string.home_media_vault_amp_call_recordings),
                            subtitle = appString(R.string.home_private_folders_for_view_once_statuses),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = onOpenMediaVault
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Sticker,
                            title = appString(R.string.ui_sticker_studio_sticker_studio),
                            subtitle = appString(R.string.home_create_transparent_webp_stickers),
                            badgeText = if (customStickerCount > 0) "$customStickerCount" else null,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = onOpenStickerStudio
                        )
                    }
                }
            }

            if (showHelp) {
                item(key = "settings_help") {
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.HELP)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Bug,
                            title = appString(R.string.home_report_a_bug_issue),
                            subtitle = appString(R.string.home_open_a_pre_filled_bug_report),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { onOpenFeedback(GitHubFeedbackType.BUG) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Bulb,
                            title = appString(R.string.home_request_a_feature),
                            subtitle = appString(R.string.home_suggest_improvements_on_github),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { onOpenFeedback(GitHubFeedbackType.FEATURE) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.FeedbackStar,
                            title = appString(R.string.home_give_feedback),
                            subtitle = appString(R.string.home_share_thoughts_on_github),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { onOpenFeedback(GitHubFeedbackType.FEEDBACK) }
                        )
                        val hasPendingCrash = AppLogManager.hasCrashLog(context)
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Terminal,
                            title = appString(R.string.ui_diagnostics_logs_diagnostics_crash_logs),
                            subtitle = if (hasPendingCrash) {
                                appString(R.string.home_crash_report_available_save_or_share)
                            } else if (bridgeStatus.isAndroidCompanion) {
                                appString(R.string.home_view_once_mode_active_save_logs)
                            } else {
                                appString(R.string.home_save_or_share_app_and_runtime)
                            },
                            badgeText = when {
                                hasPendingCrash -> appString(R.string.home_crash_log)
                                bridgeStatus.isAndroidCompanion -> appString(R.string.ui_full_screen_media_viewer_view_once)
                                else -> null
                            },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showDiagnosticsLogsDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CommunityRing,
                            title = appString(R.string.home_join_telegram_community),
                            subtitle = appString(R.string.home_chat_with_users_share_ideas_and),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            flashHighlightAlpha = telegramFlashAlpha.value,
                            onClick = { com.wa.beastclient.ui.components.openTelegramCommunity(context) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CodeBranch,
                            title = appString(R.string.home_github_repository),
                            subtitle = "${BuildConfig.GITHUB_REPO} · v${BuildConfig.VERSION_NAME}",
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = {
                                val repo = BuildConfig.GITHUB_REPO.trim().trim('/')
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$repo"))
                                    )
                                }
                            }
                        )
                    }
                }
            }

            if (showUpdates) {
                item(key = "settings_updates") {
                    val updateSubtitle = when (val st = updateState) {
                        is UpdateUiState.Checking -> appString(R.string.home_checking_github_releases)
                        is UpdateUiState.UpToDate -> appString(R.string.home_up_to_date_v, st.currentVersion)
                        is UpdateUiState.UpdateAvailable -> appString(R.string.home_new_update_available, st.release.tagName)
                        is UpdateUiState.Downloading -> {
                            if (st.progressPercent >= 0) appString(R.string.home_downloading_2, st.release.tagName, st.progressPercent)
                            else appString(R.string.home_downloading, st.release.tagName)
                        }
                        is UpdateUiState.ReadyToInstall -> appString(R.string.home_ready_tap_to_install, st.release.tagName)
                        is UpdateUiState.Error -> if (!st.silent) st.message else appString(R.string.home_installed_v, BuildConfig.VERSION_NAME)
                        UpdateUiState.Idle -> appString(R.string.home_installed_v, BuildConfig.VERSION_NAME)
                    }
                    ExpressiveSegmentedGroup(title = groupTitle(SettingsCategory.UPDATES)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.UpdateArrow,
                            title = appString(R.string.home_check_for_updates),
                            subtitle = updateSubtitle,
                            showDot = updatesDotActive,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = {
                                when (updateState) {
                                    is UpdateUiState.UpdateAvailable,
                                    is UpdateUiState.Downloading,
                                    is UpdateUiState.ReadyToInstall -> viewModel.openUpdatePrompt()
                                    else -> viewModel.checkForUpdates(silent = false)
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.NotifyStack,
                            title = stringResource(R.string.settings_update_popup_title),
                            subtitle = stringResource(R.string.settings_update_popup_subtitle),
                            checked = updatePopupEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onCheckedChange = { viewModel.setUpdatePopupEnabled(it) }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Flask,
                            title = appString(R.string.home_receive_pre_release_updates),
                            checked = includePreReleases,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_receive_pre_release_updates) to
                                    appString(R.string.home_tester_channel_fetches_github_pre_releases)
                            },
                            onCheckedChange = { viewModel.setIncludePreReleases(it) }
                        )
                    }
                }
            }

            if (showLanguageResult) {
                item(key = "settings_language_result") {
                    ExpressiveSegmentedGroup(title = stringResource(R.string.settings_language_title)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Language,
                            title = stringResource(R.string.settings_language_title),
                            subtitle = langSubtitle,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { showLanguageDialog = true }
                        )
                    }
                }
            }

            item(key = "patch_bottom_spacer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Wupp · v${BuildConfig.VERSION_NAME}",
                        color = colors.textSecondary.copy(alpha = 0.6f),
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    infoDialogContent?.let { (infoTitle, infoBody) ->
        AlertDialog(
            onDismissRequest = { infoDialogContent = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = infoTitle,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Title
                )
            },
            text = {
                Text(
                    text = infoBody,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { infoDialogContent = null }) {
                    Text(stringResource(R.string.ui_whats_app_settings_got_it), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    editingAutoDlNetwork?.let { net ->
        val mask = when (net) {
            AutoDownloadNetwork.MOBILE -> stealth.autoDownloadMobileMask
            AutoDownloadNetwork.WIFI -> stealth.autoDownloadWifiMask
            AutoDownloadNetwork.ROAMING -> stealth.autoDownloadRoamingMask
        }
        AutoDownloadNetworkDialog(
            network = net,
            initialMask = mask,
            onDismiss = { editingAutoDlNetwork = null },
            onConfirmMask = { updatedMask ->
                viewModel.setAutoDownloadMask(net, updatedMask)
            }
        )
    }

    if (showGalleryContactsDialog) {
        GalleryVisibilityContactsDialog(
            chats = allChats,
            hiddenJids = stealth.hiddenGalleryJids,
            onToggleHideContact = { jid, hide ->
                viewModel.setChatMediaVisibility(jid, if (hide) false else null)
            },
            onDismiss = { showGalleryContactsDialog = false }
        )
    }

    if (showProfileEditorDialog) {
        ProfileEditorDialog(
            initialProfile = ownProfile,
            onSaveName = { viewModel.saveOwnPushName(it) },
            onSaveAbout = { viewModel.saveOwnAbout(it) },
            onDismiss = {
                showProfileEditorDialog = false
                tabScope.launch { viewModel.fetchOwnProfile().onSuccess { ownProfile = it } }
            }
        )
    }

    if (showAccountPrivacyDialog) {
        WhatsAppAccountPrivacyDialog(
            initialTimerSec = stealth.defaultDisappearingSec,
            onLoadPrivacy = { viewModel.fetchAccountPrivacy() },
            onUpdateCategory = { cat, valStr -> viewModel.setAccountPrivacy(cat, valStr) },
            onUpdateDefaultTimer = { sec -> viewModel.setDefaultDisappearingTimer(sec) },
            onOpenBlockedContacts = { showBlockedContactsDialog = true },
            onDismiss = { showAccountPrivacyDialog = false }
        )
    }

    if (showBlockedContactsDialog) {
        BlockedContactsDialog(
            dmCandidates = allChats,
            onLoadBlocked = { viewModel.fetchBlockedContacts() },
            onSetBlocked = { jid, blk -> viewModel.setContactBlocked(jid, blk) },
            onDismiss = { showBlockedContactsDialog = false }
        )
    }

    if (showStorageUsageDialog) {
        StorageUsageDialog(
            onLoadStats = { viewModel.loadStorageStats() },
            onClearTempCache = { viewModel.clearTempCache() },
            onDismiss = { showStorageUsageDialog = false },
            onLoadDownloadedMediaBytes = { viewModel.downloadedMediaBytes() },
            onDeleteDownloadedMedia = { viewModel.deleteDownloadedMedia() }
        )
    }

    if (showFontSizeDialog) {
        ChatFontSizeDialog(
            currentScale = stealth.chatFontScale,
            onSelectScale = { scale -> viewModel.updateGlobalStealth { c -> c.copy(chatFontScale = scale) } },
            onDismiss = { showFontSizeDialog = false }
        )
    }

    if (showReadPopupScopeDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_read_popup_title),
            options = ReadPopupScope.entries.map { it to it.title },
            selected = stealth.readPopupScope,
            onSelect = { choice -> viewModel.updateGlobalStealth { c -> c.copy(readPopupScope = choice) } },
            onDismiss = { showReadPopupScopeDialog = false }
        )
    }

    if (showReadPopupPositionDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_read_popup_position_title),
            options = ReadPopupPosition.entries.map { it to it.title },
            selected = stealth.readPopupPosition,
            onSelect = { choice -> viewModel.updateGlobalStealth { c -> c.copy(readPopupPosition = choice) } },
            onDismiss = { showReadPopupPositionDialog = false }
        )
    }

    if (showAntiCallDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showAntiCallDialog = false },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = stringResource(R.string.ui_home_anti_call_protection),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AntiCallMode.entries.forEach { mode ->
                        val selected = stealth.antiCallMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .clickable {
                                    viewModel.setAntiCallMode(mode)
                                    showAntiCallDialog = false
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    viewModel.setAntiCallMode(mode)
                                    showAntiCallDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = mode.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAntiCallDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.brightGreen)
                }
            }
        )
    }

    if (showCompanionScopeDialog) {
        CompanionScopeInfoDialog(onDismiss = { showCompanionScopeDialog = false })
    }

    if (showDiagnosticsLogsDialog) {
        DiagnosticsLogsDialog(
            onDismiss = { showDiagnosticsLogsDialog = false }
        )
    }

    pendingExperimental?.let { (key, name, proceed) ->
        com.wa.beastclient.ui.components.ExperimentalFeatureDialog(
            featureName = name,
            onContinue = {
                com.wa.beastclient.ui.components.ExperimentalFeatures.markSeen(context, key)
                pendingExperimental = null
                proceed()
            },
            onCancel = { pendingExperimental = null }
        )
    }

    pendingViewOnceModeToggle?.let { enableViewOnce ->
        AlertDialog(
            onDismissRequest = { pendingViewOnceModeToggle = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = if (enableViewOnce) appString(R.string.home_enable_view_once_media) else appString(R.string.home_turn_off_view_once_media),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (enableViewOnce) {
                        appString(R.string.home_to_receive_and_save_view_once) +
                            appString(R.string.home_wupp_will_sign_out_this_session_2) +
                            appString(R.string.home_re_linking_uses_qr_code_only) +
                            appString(R.string.home_your_local_chats_and_saved_media) +
                            appString(R.string.home_experimental_linking_as_android_can_carry)
                    } else {
                        appString(R.string.home_turning_off_view_once_media_switches) +
                            appString(R.string.home_wupp_will_sign_out_this_session) +
                            appString(R.string.home_both_qr_code_and_phone_number)
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingViewOnceModeToggle = null
                        viewModel.relinkForViewOnceMode(enableViewOnce)
                    }
                ) {
                    Text(
                        text = if (enableViewOnce) appString(R.string.home_re_link_as_android) else appString(R.string.home_re_link_as_standard),
                        color = colors.brightGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingViewOnceModeToggle = null }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    settingsBackupMode?.let { backupMode ->
        SettingsBackupDialog(
            mode = backupMode,
            // bridgeStatus.ownJid is empty while logged out, so fall back to the account's stored JID.
            ownJid = bridgeStatus.ownJid.ifBlank {
                accounts.firstOrNull { it.id == activeAccountId }?.ownJid.orEmpty()
            },
            onDismiss = { settingsBackupMode = null },
            onLanguageChanged = {
                settingsBackupMode = null
                context.findFragmentActivity()?.recreate()
            }
        )
    }

    if (showAccountSwitcherSheet) {
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            isSwitching = isSwitchingAccount,
            onSelectAccount = { viewModel.switchAccount(it) },
            onAddAccount = { viewModel.addAndSwitchAccount(it) },
            onRenameAccount = { id, label -> viewModel.renameAccount(id, label) },
            onRemoveAccount = { viewModel.removeInactiveAccount(it) },
            onDismiss = { showAccountSwitcherSheet = false }
        )
    }

    if (showEmojiStyleDialog) {
        com.wa.beastclient.ui.components.EmojiStyleDialog(
            selectedKey = stealth.emojiStyle,
            onSelect = { key -> viewModel.updateGlobalStealth { c -> c.copy(emojiStyle = key) } },
            onDismiss = { showEmojiStyleDialog = false }
        )
    }
    if (showHomeWallpaperDialog) {
        com.wa.beastclient.ui.components.HomeWallpaperDialog(
            currentUri = stealth.homeWallpaperUri,
            dim = stealth.homeWallpaperDim,
            blurDp = stealth.homeWallpaperBlur,
            onPick = { viewModel.importHomeWallpaperFromUri(it) },
            onRemove = { viewModel.clearHomeWallpaper() },
            onDimChange = { viewModel.setHomeWallpaperDim(it) },
            onBlurChange = { viewModel.setHomeWallpaperBlur(it) },
            onDismiss = { showHomeWallpaperDialog = false }
        )
    }

    if (showWallpaperDialog) {
        WallpaperPickerDialog(
            currentUri = stealth.chatWallpaperUri,
            currentDim = stealth.chatWallpaperDim,
            showDoodleOnPresets = stealth.chatWallpaperShowDoodle,
            currentScale = stealth.chatWallpaperScale,
            currentOffsetX = stealth.chatWallpaperOffsetX,
            currentOffsetY = stealth.chatWallpaperOffsetY,
            onSelectUri = { viewModel.setChatWallpaper(it) },
            onPickCustomImage = { viewModel.importChatWallpaperFromUri(it) },
            onDimChange = { viewModel.setChatWallpaperDim(it) },
            onToggleDoodle = { viewModel.setChatWallpaperShowDoodle(it) },
            onPositionChange = { scale, ox, oy -> viewModel.setChatWallpaperPosition(scale, ox, oy) },
            onDismiss = { showWallpaperDialog = false }
        )
    }

    if (showReactionDialog) {
        ReactionEmojiCustomizerDialog(
            currentEmojis = stealth.quickReactionEmojis,
            onSave = { viewModel.setQuickReactionEmojis(it) },
            onReset = { viewModel.resetQuickReactionEmojis() },
            onDismiss = { showReactionDialog = false }
        )
    }

    if (showAppLockDialog) {
        AppLockConfigDialog(
            config = appLockConfig,
            onDismiss = { showAppLockDialog = false }
        )
    }

    if (showLanguageDialog) {
        AppLanguageDialog(
            currentLanguage = stealth.appLanguage,
            onSelectLanguage = { chosen ->
                val changed = chosen != stealth.appLanguage
                viewModel.setAppLanguage(chosen)
                if (changed) {
                    context.findFragmentActivity()?.recreate()
                }
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showMetaAiPlaceDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showMetaAiPlaceDialog = false },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textPrimary,
            title = {
                Text(
                    text = stringResource(R.string.settings_look_meta_ai_button_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StealthMatrixManager.META_AI_BUTTON_PLACES.forEach { place ->
                        val selected = place == stealth.metaAiButtonPlace
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(if (selected) colors.pillActiveBg else Color.Transparent)
                                .clickable {
                                    viewModel.updateGlobalStealth { c -> c.copy(metaAiButtonPlace = place) }
                                    showMetaAiPlaceDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = metaAiButtonPlaceLabel(place),
                                color = if (selected) colors.pillActiveText else colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = WuppTextSize.BodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = appString(R.string.home_appearance_selected),
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMetaAiPlaceDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen)
                }
            }
        )
    }

    if (showStatusKeepDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showStatusKeepDialog = false },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textPrimary,
            title = {
                Text(
                    text = stringResource(R.string.settings_status_keep_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_status_keep_subtitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                    StealthMatrixManager.STATUS_KEEP_HOURS_OPTIONS.forEach { hours ->
                        val selected = hours == stealth.statusKeepHours
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(if (selected) colors.pillActiveBg else Color.Transparent)
                                .clickable {
                                    viewModel.updateGlobalStealth { c -> c.copy(statusKeepHours = hours) }
                                    showStatusKeepDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = statusKeepLabel(hours),
                                color = if (selected) colors.pillActiveText else colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = WuppTextSize.BodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = appString(R.string.home_appearance_selected),
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStatusKeepDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen)
                }
            }
        )
    }

    if (showVoiceTranscriptSetupDialog) {
        com.wa.beastclient.ui.components.VoiceTranscriptSetupDialog(
            onDismiss = { showVoiceTranscriptSetupDialog = false }
        )
    }

    if (showClockFormatDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showClockFormatDialog = false },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textPrimary,
            title = {
                Text(
                    text = stringResource(R.string.ui_home_time_format),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WuppClockFormat.entries.forEach { option ->
                        val selected = option == stealth.clockFormat
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(if (selected) colors.pillActiveBg else Color.Transparent)
                                .clickable {
                                    viewModel.updateGlobalStealth { c -> c.copy(clockFormat = option) }
                                    showClockFormatDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    color = if (selected) colors.pillActiveText else colors.textPrimary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = WuppTextSize.BodyLarge
                                )
                                Text(
                                    text = option.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = appString(R.string.home_appearance_selected),
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showClockFormatDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen)
                }
            }
        )
    }

    if (showHideNotifGuide) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showHideNotifGuide = false },
            containerColor = colors.elevatedBar,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ui_home_hide_constant_banner),
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = WuppTextSize.TitleLarge
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ui_home_android_requires_a_background_service),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        lineHeight = 19.sp
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.appSurface)
                            .border(0.8.dp, colors.accentGreen.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.Medium))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_home_on_the_next_screen_1),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.ui_home_switch_show_notifications_off_at),
                            color = colors.accentGreen,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 18.sp
                        )
                    }
                    Text(
                        text = stringResource(R.string.ui_home_real_time_sync_stays_100),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showHideNotifGuide = false
                        WaRealtimeService.openNotificationChannelSettings(
                            context = context,
                            channelId = WaRealtimeService.CHANNEL_ID
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentGreen,
                        contentColor = colors.accentGreen.contrastingContentColor()
                    )
                ) {
                    Text(stringResource(R.string.ui_home_open_setting), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHideNotifGuide = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    if (showCallingSetupDialog) {
        CallingSetupDialog(
            ownJid = bridgeStatus.ownJid,
            stealth = stealth,
            onDismiss = { showCallingSetupDialog = false }
        )
    }
}

@Composable
private fun SelectContactPage(
    ownJid: String = "",
    ownName: String = "",
    chats: List<ChatEntity>,
    contacts: List<ContactEntity>,
    onDismiss: () -> Unit,
    onSelectChat: (String) -> Unit,
    onOpenLinkedDevices: () -> Unit,
    onOpenQrScanner: () -> Unit = {},
    onFindUsername: (String) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val pickerContext = LocalContext.current
    var query by remember { mutableStateOf("") }
    val selfChatJid = remember(ownJid) { StealthMatrixManager.canonicalSelfChatJid(ownJid) }
    val selfChatEntry = remember(selfChatJid, ownJid, ownName, chats, contacts) {
        if (selfChatJid.isBlank()) null
        else {
            val existingChat = chats.firstOrNull { StealthMatrixManager.isSelfChatJid(it.jid, ownJid) }
            val existingContact = contacts.firstOrNull { StealthMatrixManager.isSelfChatJid(it.jid, ownJid) }
            // Your own WhatsApp name first, like the Home list, so a name that wrongly landed on
            // your chat or contact row never shows as "you".
            val resolvedName = ownName.trim().takeIf { it.isNotBlank() }
                ?: existingChat?.name?.takeIf { it.isNotBlank() }
                ?: existingContact?.name?.takeIf { it.isNotBlank() }
                ?: "+${selfChatJid.substringBefore("@")}"
            val formattedTitle = if (resolvedName.contains("(You)", ignoreCase = true)) {
                resolvedName
            } else {
                "$resolvedName (You)"
            }
            ChatEntity(
                jid = existingChat?.jid?.takeIf { it.isNotBlank() } ?: selfChatJid,
                name = formattedTitle,
                avatarPath = existingChat?.avatarPath?.takeIf { it.isNotBlank() } ?: existingContact?.avatarPath,
                aboutText = appString(R.string.home_message_yourself)
            )
        }
    }
    // One entry per person (hidden-number and phone records joined). With no search, only people
    // the user knows are offered; strangers from groups show up only when searched.
    val mergedContacts = remember(chats, contacts, ownJid) {
        ContactDirectory.build(
            contacts = contacts,
            chats = chats,
            ownJid = ownJid,
            lidToPn = HashMap(WaRealtimeService.persistedLidToPn)
        ).sortedWith(contactPickerOrder)
    }
    val digitsQuery = remember(query) { query.filter { it.isDigit() } }
    // Everyone you know, A to Z, with no cap: a long list stays cheap because rows load lazily.
    // Strangers from groups only show up when searched.
    val knownCount = remember(mergedContacts) { mergedContacts.count { it.isKnown } }
    val filtered = remember(mergedContacts, query) {
        val q = query.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        val matches = if (q.isEmpty()) mergedContacts.filter { it.isKnown }
        else mergedContacts.filter { it.matchesPickerQuery(q, qDigits) }
        matches.map { it.toPickerChat() }
    }
    var searching by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // Back closes the search first, like WhatsApp, then the page.
        androidx.activity.compose.BackHandler(enabled = searching) {
            searching = false
            query = ""
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.appSurface)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    if (searching) {
                        searching = false
                        query = ""
                    } else {
                        onDismiss()
                    }
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.full_screen_status_viewer_back),
                        tint = colors.textPrimary
                    )
                }
                if (searching) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Title
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accentGreen),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .focusRequester(searchFocus),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.ui_in_app_contact_picker_search_name_or_number),
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_home_select_contact),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = androidx.compose.ui.res.pluralStringResource(
                                R.plurals.select_contact_count,
                                knownCount,
                                knownCount
                            ),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { searching = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.username_search),
                            tint = colors.textPrimary
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.select_contact_more_options),
                                tint = colors.textPrimary
                            )
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_home_linked_devices)) },
                                onClick = {
                                    showMenu = false
                                    onOpenLinkedDevices()
                                }
                            )
                        }
                    }
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .imePadding()
            ) {
                if (!searching) {
                    item(key = "new_contact_qr_row") {
                        SelectContactActionRow(
                            icon = Icons.Rounded.PersonAdd,
                            label = stringResource(R.string.ui_home_new_contact),
                            onClick = {
                                val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                    type = ContactsContract.RawContacts.CONTENT_TYPE
                                }
                                runCatching { pickerContext.startActivity(insertIntent) }.onFailure {
                                    Toast.makeText(pickerContext, appString(R.string.chat_no_contacts_app_available), Toast.LENGTH_SHORT).show()
                                }
                            },
                            trailing = {
                                IconButton(onClick = onOpenQrScanner) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCode2,
                                        contentDescription = appString(R.string.home_scan_or_show_qr_code),
                                        tint = colors.textPrimary
                                    )
                                }
                            }
                        )
                    }
                    // Find someone by their WhatsApp @username (#98).
                    item(key = "find_username_row") {
                        SelectContactActionRow(
                            icon = Icons.Rounded.AlternateEmail,
                            label = stringResource(R.string.username_find_title),
                            onClick = { onFindUsername("") }
                        )
                    }
                } else if (query.trim().startsWith("@")) {
                    item(key = "find_username_row") {
                        SelectContactActionRow(
                            icon = Icons.Rounded.AlternateEmail,
                            label = stringResource(R.string.username_find_title),
                            onClick = { onFindUsername(query.trim()) }
                        )
                    }
                }
                if (digitsQuery.length >= 6 &&
                    !StealthMatrixManager.isSelfChatJid("$digitsQuery@s.whatsapp.net", ownJid) &&
                    filtered.none { it.jid.substringBefore("@") == digitsQuery }
                ) {
                    val directJid = "$digitsQuery@s.whatsapp.net"
                    item(key = "direct_$directJid") {
                        SelectContactActionRow(
                            icon = Icons.Rounded.ChatBubbleOutline,
                            label = appString(R.string.home_start_chat_with, digitsQuery),
                            onClick = { onSelectChat(directJid) }
                        )
                    }
                }
                if (filtered.isNotEmpty() || (showSelfEntry(selfChatEntry, query) && selfChatEntry != null)) {
                    item(key = "contacts_header") {
                        Text(
                            text = stringResource(R.string.select_contact_section_whatsapp),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                        )
                    }
                }
                if (showSelfEntry(selfChatEntry, query) && selfChatEntry != null) {
                    item(key = "self_${selfChatEntry.jid}") {
                        SelectContactPersonRow(
                            chat = selfChatEntry,
                            subtitle = selfChatEntry.aboutText,
                            onClick = { onSelectChat(selfChatEntry.jid) }
                        )
                    }
                }
                items(filtered, key = { it.jid }) { c ->
                    SelectContactPersonRow(
                        chat = c,
                        subtitle = c.aboutText,
                        onClick = { onSelectChat(c.jid) }
                    )
                }
            }
        }
    }
}

/** The self row ("You") shows with no search, or when the search matches it. */
private fun showSelfEntry(entry: ChatEntity?, query: String): Boolean {
    entry ?: return false
    val q = query.trim().lowercase()
    return q.isEmpty() ||
        "message yourself".contains(q) ||
        "you".contains(q) ||
        entry.name.lowercase().contains(q) ||
        entry.jid.lowercase().contains(q)
}

/** A shortcut at the top of Select contact (New contact, Find by username), like WhatsApp's. */
@Composable
private fun SelectContactActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.accentGreen),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accentGreen.contrastingContentColor(),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** One person in Select contact: picture, name, and their about line when there is one. */
@Composable
private fun SelectContactPersonRow(chat: ChatEntity, subtitle: String, onClick: () -> Unit) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            jid = chat.jid,
            avatarPath = chat.avatarPath,
            isGroup = false,
            size = 44.dp
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chat.name.ifBlank { chat.jid.substringBefore("@") },
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LinkCompanionDialog(
    bridgeStatus: com.wa.beastclient.core.service.BridgeStatus,
    onDismiss: () -> Unit,
    onPairPhone: (String, (String) -> Unit) -> Unit,
    onReconnect: () -> Unit
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    var phoneInput by remember { mutableStateOf("") }
    var generatedCode by remember(bridgeStatus.latestPairCode) { mutableStateOf(bridgeStatus.latestPairCode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.wupp_logo),
                    contentDescription = "Wupp",
                    modifier = Modifier.size(28.dp)
                )
                Text(stringResource(R.string.ui_home_link_companion_device), color = colors.textPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = appString(R.string.home_engine, bridgeStatus.connectionState) +
                        if (bridgeStatus.ownJid.isNotBlank()) " (${bridgeStatus.ownJid})" else "",
                    color = colors.accentGreen,
                    fontFamily = mono,
                    fontSize = WuppTextSize.Label
                )
                Text(
                    text = stringResource(R.string.ui_home_enter_your_full_phone_number),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall
                )
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text(stringResource(R.string.link_mode_phone)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!generatedCode.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.pillActiveBg, RoundedCornerShape(WuppRadius.Medium))
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = appString(R.string.home_pair_code, generatedCode),
                            fontFamily = mono,
                            fontSize = WuppTextSize.TitleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.pillActiveText
                        )
                    }
                }
                if (!bridgeStatus.latestQrCode.isNullOrBlank()) {
                    Text(
                        text = appString(R.string.home_qr_token_ready, bridgeStatus.latestQrCode.take(28)),
                        fontFamily = mono,
                        fontSize = WuppTextSize.Caption,
                        color = colors.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPairPhone(phoneInput) { generatedCode = it } },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(stringResource(R.string.ui_home_get_pair_code), color = colors.accentGreen.contrastingContentColor())
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReconnect) { Text(stringResource(R.string.ui_home_reconnect)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
            }
        }
    )
}

@Composable
private fun VaultMediaPreviewDialog(
    title: String,
    subtitle: String,
    localPath: String?,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    val colors = LocalWaColors.current
    val bmp = remember(localPath) {
        localPath?.let { path ->
            File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(title, color = colors.textPrimary, fontSize = WuppTextSize.Title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                    )
                }
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onExport,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(stringResource(R.string.ui_media_vault_save_to_gallery), color = colors.accentGreen.contrastingContentColor())
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        }
    )
}

fun formatFullDateTime(
    epochMs: Long,
    use24Hour: Boolean = StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val pattern = if (use24Hour) "MMM d · HH:mm" else "MMM d · h:mm a"
    return com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs)
}

/**
 * Where the unread badge's pop starts from (Part C3 H2): small when the chat had nothing unread,
 * so the badge grows in; nearly full size for a bump when the count just goes up.
 */
internal fun unreadBadgePopStartScale(previousUnread: Int): Float = if (previousUnread <= 0) 0.4f else 0.8f

internal enum class TopBarStatusTone {
    LIVE,
    SYNCING,
    OFFLINE,
    IDLE
}

internal data class TopBarConnectionBadge(
    val label: String,
    val tone: TopBarStatusTone
)

internal fun resolveTopBarConnectionBadge(
    connectionState: String,
    offlineMode: Boolean
): TopBarConnectionBadge {
    if (offlineMode || connectionState == "OFFLINE_PAUSED") {
        return TopBarConnectionBadge(label = appString(R.string.home_offline), tone = TopBarStatusTone.OFFLINE)
    }
    return when (connectionState) {
        "CONNECTED" -> TopBarConnectionBadge(label = appString(R.string.home_live), tone = TopBarStatusTone.LIVE)
        "SYNCING" -> TopBarConnectionBadge(label = appString(R.string.home_syncing), tone = TopBarStatusTone.SYNCING)
        // Reconnecting after a network change used to fall through to "Idle" (A7.2).
        "CONNECTING", "RECONNECTING", "INITIALIZING", "REINITIALIZING" ->
            TopBarConnectionBadge(label = appString(R.string.home_connecting), tone = TopBarStatusTone.SYNCING)
        "PAIRING" -> TopBarConnectionBadge(label = appString(R.string.home_linking), tone = TopBarStatusTone.SYNCING)
        else -> TopBarConnectionBadge(label = appString(R.string.home_idle), tone = TopBarStatusTone.IDLE)
    }
}

/** A small dialog with one radio choice per option, same look as the anti-call mode picker. */
@Composable
private fun <T> SettingsChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(text = title, color = colors.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val choose = {
                        onSelect(value)
                        onDismiss()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .clickable { choose() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { choose() },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Body,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.brightGreen)
            }
        }
    )
}

/**
 * Title for a chat row. Unsaved people whose name is just their number show it formatted for
 * their country ("+91 98765 43210") instead of a raw run of digits (#395).
 */
/** Who "you" are, so the Home list can show your own chat as "Name (You)" like WhatsApp. */
internal data class SelfChatIdentity(val ownJid: String = "", val ownLid: String = "", val pushName: String = "") {
    fun isSelfChat(jid: String): Boolean =
        StealthMatrixManager.isSelfChatJid(jid, ownJid) ||
            (ownLid.isNotBlank() && StealthMatrixManager.isSelfChatJid(jid, ownLid))
}

internal val LocalSelfChatIdentity = androidx.compose.runtime.compositionLocalOf { SelfChatIdentity() }
internal val LocalContactsByJid = androidx.compose.runtime.compositionLocalOf<Map<String, ContactEntity>> { emptyMap() }
internal val LocalLidToPn = androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }

/** "Hanzala (You)". Uses your WhatsApp name when Wupp knows it, else the chat's own title. */
internal fun selfChatTitle(chat: ChatEntity, self: SelfChatIdentity): String {
    val suffix = appString(R.string.home_self_chat_title, "").trim()
    val base = self.pushName.trim().ifBlank { chatListTitle(chat) }
        .removeSuffix("(You)").let { if (suffix.isNotBlank()) it.removeSuffix(suffix) else it }.trim()
    return appString(R.string.home_self_chat_title, base)
}

/**
 * Messages to yourself never get a read receipt, so WhatsApp shows them as read once sent.
 * Still-sending messages keep their clock.
 */
internal fun selfChatTickStatus(status: String): String =
    if (com.wa.beastclient.data.db.WaDao.deliveryRank(status) >= 1) "READ" else status

/**
 * [unsaved] puts WhatsApp's "~ " before the name of someone you haven't saved, as group
 * previews already do. Never before a bare phone number, a group, or Meta AI.
 */
internal fun chatListTitle(
    chat: ChatEntity,
    unsaved: Boolean = false,
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = emptyMap()
): String {
    if (chat.isGroup) {
        return chat.name.ifBlank { chat.jid.substringBefore("@") }.ifBlank { "Group" }
    }
    val raw = if (contactsByJid.isNotEmpty() || lidToPn.isNotEmpty()) {
        val cleanJid = com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.stripDevice(chat.jid)
        com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolveDisplayName(
            jid = chat.jid,
            explicitName = chat.name,
            chatsByJid = mapOf(cleanJid to chat),
            contactsByJid = contactsByJid,
            lidToPn = lidToPn,
            isGroup = false
        )
    } else {
        chat.name.ifBlank { chat.jid.substringBefore("@") }
    }
    val looksLikeNumber = raw.isNotEmpty() && raw.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }
    val markUnsaved = unsaved && !looksLikeNumber && raw.isNotBlank() &&
        !com.wa.beastclient.core.service.MetaAiJids.isMetaAi(chat.jid, chat.name)
    if (markUnsaved) return "~ $raw"
    if (chat.jid.endsWith("@lid")) return raw
    if (!looksLikeNumber) return raw
    return com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
        .formatIntlPhoneCompact(raw)
        .ifBlank { raw }
}

/** Saved contacts first, then people with a chat, then named before bare numbers, then by name. */
private val contactPickerOrder: Comparator<DirectoryPerson> =
    compareByDescending<DirectoryPerson> { it.isSaved }
        .thenByDescending { it.hasChat }
        .thenBy { ContactDirectory.looksLikeNumber(it.name) }
        .thenBy { it.displayName.lowercase() }

/** [query] is already trimmed and lowercased; [queryDigits] holds its digits. */
private fun DirectoryPerson.matchesPickerQuery(query: String, queryDigits: String): Boolean =
    displayName.lowercase().contains(query) ||
        jid.lowercase().contains(query) ||
        (queryDigits.length >= 3 && (
            phone.filter { it.isDigit() }.contains(queryDigits) ||
                jid.substringBefore("@").contains(queryDigits)
            ))

/** Row model for the pickers, which draw chat rows. */
private fun DirectoryPerson.toPickerChat(): ChatEntity = ChatEntity(
    jid = jid,
    name = displayName,
    avatarPath = avatarPath,
    aboutText = aboutText,
    isFavorite = isSaved,
    lastMessageTimestamp = lastMessageTimestamp
)

