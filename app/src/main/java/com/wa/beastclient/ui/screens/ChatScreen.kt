package com.wa.beastclient.ui.screens

import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.ui.components.WuppBackdropState
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.icons.WuppGlyphs
import com.wa.beastclient.ui.components.InlineGif
import com.wa.beastclient.ui.components.TypingBubble
import com.wa.beastclient.ui.components.MediaOrigins
import com.wa.beastclient.ui.components.MediaAlbum
import com.wa.beastclient.ui.components.trackMediaOrigin
import com.wa.beastclient.ui.components.typingKindOf
import com.wa.beastclient.ui.components.typingStatusLabel
import com.wa.beastclient.ui.motion.LocalScreenSettled
import com.wa.beastclient.ui.motion.awaitScreenSettled
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.extractDialablePhoneDigits
import com.wa.beastclient.core.calling.isColdCallBlocked
import com.wa.beastclient.core.linkpreview.LinkPreviewData
import com.wa.beastclient.core.linkpreview.LinkPreviewFetcher
import com.wa.beastclient.core.service.CHAT_STATE_RESEND_MS
import com.wa.beastclient.core.service.CHAT_STATE_TYPING_IDLE_MS
import com.wa.beastclient.core.service.ChatStateActivity
import com.wa.beastclient.core.service.ChatStatePacer
import com.wa.beastclient.core.service.OutboxStatus
import com.wa.beastclient.ui.components.UploadStateOverlay
import com.wa.beastclient.core.service.READ_RECEIPT_MIN_VISIBLE_FRACTION
import com.wa.beastclient.core.service.READ_RECEIPT_MIN_VISIBLE_MS
import com.wa.beastclient.core.service.ReadReceiptBatcher
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.core.service.needsReadReceipt
import com.wa.beastclient.ui.components.NotSentRed
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.db.MessageRow
import com.wa.beastclient.data.db.displayCopy
import com.wa.beastclient.data.db.MessageReactionEntity
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.ui.components.CallBackConfirmSheet
import com.wa.beastclient.ui.components.MediaBubbleSizing
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.data.media.StickerSoundPlayer
import com.wa.beastclient.data.media.isStickerMatchedByFavoriteKeys
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.MemberLabelStore
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.ReadPopupPosition
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.GroupMembersUi
import com.wa.beastclient.ui.QuotedSenderMeta
import com.wa.beastclient.ui.ResolvedParticipantUi
import com.wa.beastclient.ui.components.LoadOlderMessagesRow
import com.wa.beastclient.ui.components.LinkPreviewCard
import com.wa.beastclient.ui.components.rememberLinkThumb
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.calling.ActiveCallFloatingBar
import com.wa.beastclient.ui.calling.CallingSetupDialog
import com.wa.beastclient.ui.components.KeyboardImageReceiver
import com.wa.beastclient.ui.components.AnimatedStickerImage
import com.wa.beastclient.ui.components.ChatEmojiPickerDock
import com.wa.beastclient.ui.components.ReactionQuickAddDialog
import com.wa.beastclient.ui.components.DocumentMessageCard
import com.wa.beastclient.ui.components.DoodleBackground
import com.wa.beastclient.ui.components.ForwardMessageDialog
import com.wa.beastclient.ui.components.FullScreenMediaViewer
import com.wa.beastclient.ui.components.InAppPdfViewerDialog
import com.wa.beastclient.ui.components.InlineTimestampMessage
import com.wa.beastclient.ui.components.LocalReadMore
import com.wa.beastclient.ui.components.ReadMoreState
import com.wa.beastclient.ui.components.jumboEmojiCount
import com.wa.beastclient.ui.components.LocationMessageCard
import com.wa.beastclient.ui.components.MessageHistorySheet
import com.wa.beastclient.ui.components.ShareLocationSheet
import com.wa.beastclient.ui.components.clipboardImage
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import com.wa.beastclient.ui.components.openLocationInMaps
import com.wa.beastclient.ui.components.parseLocationPayload
import com.wa.beastclient.ui.components.MessageMetaCluster
import com.wa.beastclient.ui.components.maxMenuHeightPx
import com.wa.beastclient.ui.components.placeMessageMenu
import com.wa.beastclient.ui.components.OutboundMediaPreviewDialog
import com.wa.beastclient.ui.components.PerChatQuickControlsSheet
import com.wa.beastclient.ui.components.PinDurationDialog
import com.wa.beastclient.ui.components.PinnedMessageBanner
import com.wa.beastclient.ui.components.QuotedPreview
import com.wa.beastclient.ui.components.ProfilePhotoLightbox
import com.wa.beastclient.ui.components.StagedOutboundMedia
import com.wa.beastclient.ui.components.StickerStudioDialog
import com.wa.beastclient.ui.components.SwipeToReplyBox
import com.wa.beastclient.ui.components.VoiceNoteBubble
import com.wa.beastclient.ui.components.WallpaperPickerDialog
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.graphics.TransformOrigin
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.components.TypingDots
import com.wa.beastclient.ui.components.styledBubbleShape
import com.wa.beastclient.ui.components.clipBubble
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.components.CallMessageCard
import com.wa.beastclient.ui.components.parseCallLog
import com.wa.beastclient.ui.components.GlassButtonSize
import com.wa.beastclient.ui.components.GlassCapsuleAction
import com.wa.beastclient.ui.components.WuppGlassBackButton
import com.wa.beastclient.ui.components.WuppGlassBottomBar
import com.wa.beastclient.ui.components.WuppGlassCapsule
import com.wa.beastclient.ui.components.WuppGlassCircleButton
import com.wa.beastclient.ui.components.WuppGlassContainer
import com.wa.beastclient.ui.components.WuppGlassField
import com.wa.beastclient.ui.components.WuppGlassHoldButton
import com.wa.beastclient.ui.components.WuppGlassMenu
import com.wa.beastclient.ui.components.WuppGlassPanel
import com.wa.beastclient.ui.components.WuppGlassTintedCircle
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.components.glassRimAlpha
import com.wa.beastclient.ui.components.HeaderFadeBelow
import com.wa.beastclient.ui.components.SoftGlassBarEdge
import com.wa.beastclient.ui.components.SoftGlassHeaderEdge
import com.wa.beastclient.ui.components.headerStatusColor
import com.wa.beastclient.ui.components.scrollEdgeFade
import com.wa.beastclient.ui.components.wuppBackdropSource
import com.wa.beastclient.ui.components.buildDocumentExportFileName
import com.wa.beastclient.ui.components.deleteBeforeSelection
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.components.resolveMentionsInText
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.withMentions
import com.wa.beastclient.ui.components.QuickScheduleSheet
import com.wa.beastclient.ui.components.ScheduleMessageDialog
import com.wa.beastclient.ui.components.ScheduledMessagesSheet
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.components.formatLastSeenWhen
import com.wa.beastclient.ui.components.insertTextAtSelection
import com.wa.beastclient.ui.components.isDocumentMessage
import com.wa.beastclient.ui.components.openDocumentNatively
import com.wa.beastclient.ui.components.popupFocusScrim
import com.wa.beastclient.ui.components.rememberWuppBackdropState
import com.wa.beastclient.ui.components.resolvePopupGlassAlpha
import com.wa.beastclient.ui.components.resolvePopupScrimAlpha
import com.wa.beastclient.ui.components.resolveDocumentDisplayName
import com.wa.beastclient.ui.components.resolveDocumentMimeType
import com.wa.beastclient.ui.components.ContactMessageCard
import com.wa.beastclient.ui.components.ContactSharingHelper
import com.wa.beastclient.ui.components.InAppContactPickerSheet
import com.wa.beastclient.ui.components.MessageInfoPage
import com.wa.beastclient.ui.components.SendContactPreviewDialog
import com.wa.beastclient.ui.components.SharedContactPreview
import com.wa.beastclient.ui.components.isContactMessage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppStickerSizeDp
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppBubbleRadiusDp
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.animation.SizeTransform
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.LayoutDirection
import com.wa.beastclient.ui.components.VOICE_LEVEL_BARS
import com.wa.beastclient.ui.components.VOICE_LEVEL_SAMPLE_MS
import com.wa.beastclient.ui.components.VoiceHoldEnd
import com.wa.beastclient.ui.components.VoiceHoldHandlers
import com.wa.beastclient.ui.components.VoiceHoldLockDistance
import com.wa.beastclient.ui.components.VoiceHoldMicOverlay
import com.wa.beastclient.ui.components.VoiceHoldState
import com.wa.beastclient.ui.components.VoiceHoldStrip
import com.wa.beastclient.ui.components.VoiceHoldTip
import com.wa.beastclient.ui.components.shouldSendHeldVoice
import com.wa.beastclient.ui.components.voiceHoldCancelDistancePx
import com.wa.beastclient.ui.components.voiceHoldGesture

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun ChatScreen(
    chatJid: String,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenContactInfo: (String) -> Unit = {},
    onNavigateToChat: (String) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val context = LocalContext.current
    val chatAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val chatReducedMotion = remember(chatAppearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, chatAppearance)
    }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val isAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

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

    // Start from the copy the chat list already has, so the header shows the real name and
    // status on the first frame (no blank-then-jump while the database answers).
    val chat by remember(chatJid) { viewModel.observeChat(chatJid) }
        .collectAsStateWithLifecycle(initialValue = remember(chatJid) { viewModel.cachedChat(chatJid) })
    val contact by remember(chatJid) { viewModel.observeContact(chatJid) }.collectAsStateWithLifecycle(initialValue = null)
    val pinnedMessages by remember(chatJid) { viewModel.observePinnedMessages(chatJid) }.collectAsStateWithLifecycle(initialValue = emptyList())
    var pinDurationDialogTarget by remember(chatJid) { mutableStateOf<ChatMessage?>(null) }
    val isChannel = chatJid.endsWith("@newsletter")
    // Channels you own or admin get a message box for text posts and polls. Photos, videos,
    // voice notes and stickers can't be posted to a channel from Wupp yet.
    val channelsYouPostIn by remember { WaRealtimeService.channelsYouPostIn(context.applicationContext) }
        .collectAsStateWithLifecycle()
    val canPostInChannel = isChannel && chatJid in channelsYouPostIn
    // Typing, online and last seen for this chat only, from memory (Part A3.6). Read through
    // derived states, so a change redraws the header and the typing bubble, not the screen.
    // The bubble under the newest message and the header line both use who's typing.
    val presenceState = com.wa.beastclient.ui.components.rememberChatPresence(chatJid, chatJid.endsWith("@g.us"))
    val typingKindState = remember(chatJid) { derivedStateOf { typingKindOf(presenceState.value.typing) } }
    val typingSenderNameState = remember(chatJid) { derivedStateOf { presenceState.value.typingSender } }
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    // Both start from what's already known, so an admin-only group opens with "Only admins can
    // send messages" on its first frame. It used to open with a working message bar and swap it
    // out half a second later.
    val isGroupAnnounceLocked by remember(chatJid) { viewModel.isGroupAnnounceLocked(chatJid) }
        .collectAsStateWithLifecycle(initialValue = remember(chatJid) { viewModel.isGroupAnnounceLockedNow(chatJid) })
    // Members and admins come from Room (Part A3.11); opening the group only asks WhatsApp when
    // the saved list is missing, stale or old.
    val groupMembersUi by remember(chatJid) { viewModel.groupMembers(chatJid) }
        .collectAsStateWithLifecycle(initialValue = GroupMembersUi())
    val groupAdminJids = groupMembersUi.admins
    LaunchedEffect(chatJid, bridgeStatus.connectionState) {
        if (chatJid.endsWith("@g.us")) viewModel.refreshGroupMembers(chatJid)
    }
    // Ask for this contact's online / last seen while the chat is open (#289).
    LaunchedEffect(chatJid, bridgeStatus.connectionState) {
        if (bridgeStatus.connectionState == "CONNECTED") {
            com.wa.beastclient.core.service.WaRealtimeService.subscribePresenceForChat(chatJid, bridgeStatus.ownJid)
        }
    }
    val isSelfGroupAdmin = remember(groupAdminJids, bridgeStatus.ownJid, bridgeStatus.ownLid) {
        isSelfInGroupAdminSet(groupAdminJids, bridgeStatus.ownJid) ||
            (bridgeStatus.ownLid.isNotBlank() && isSelfInGroupAdminSet(groupAdminJids, bridgeStatus.ownLid))
    }
    // Wait for Room before deciding, so admins never see the "only admins" bar flash.
    val isGroupComposerBlocked = isGroupAnnounceLocked && groupMembersUi.loaded && !isSelfGroupAdmin
    // Community announcement groups: members can only reply, and WhatsApp shows those replies as
    // a thread under the announcement instead of in the chat (#395).
    val threadsEnabled = chatJid.endsWith("@g.us") && isGroupAnnounceLocked &&
        chat?.isDefaultSubgroup == true && groupAdminJids.isNotEmpty()
    val quotedReplies by remember(chatJid, threadsEnabled) {
        if (threadsEnabled) viewModel.observeQuotedReplies(chatJid) else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val isAdminJid: (String) -> Boolean = { raw ->
        val jid = ParticipantDisplayResolver.stripDevice(raw)
        val alt = WaRealtimeService.persistedLidToPn[jid]
        jid.isNotBlank() && groupAdminJids.any { admin ->
            val a = ParticipantDisplayResolver.stripDevice(admin)
            a == jid || (alt != null && a == alt) || WaRealtimeService.persistedLidToPn[a] == jid
        }
    }
    val isAdminSender: (ChatMessage) -> Boolean = { m ->
        if (m.isFromMe) isSelfGroupAdmin else isAdminJid(m.senderJid)
    }
    // Only member replies to an admin's post fold away; a reply to a reply stays in the chat,
    // so nothing ends up hidden under a message that is itself hidden.
    val isAnnouncementReply: (ChatMessage) -> Boolean = { m ->
        threadsEnabled && !m.quotedId.isNullOrBlank() && !isAdminSender(m) &&
            isAdminJid(m.quotedSender.orEmpty())
    }
    val announcementReplies = remember(quotedReplies, groupAdminJids, threadsEnabled) {
        if (!threadsEnabled) emptyMap()
        else quotedReplies.filter { isAnnouncementReply(it) }.groupBy { it.quotedId.orEmpty() }
    }
    var announcementThreadTarget by remember(chatJid) { mutableStateOf<ChatMessage?>(null) }
    val effectivePrivacy by remember(chatJid) { viewModel.observeEffectivePrivacy(chatJid) }.collectAsStateWithLifecycle(initialValue = null)
    val stealthConfig by viewModel.stealthConfig.collectAsStateWithLifecycle()
    // #481: the tail goes on the first bubble of a run when it sits at the top (WhatsApp style),
    // on the last one when it sits at the bottom.
    val tailRowFor: (Boolean, Boolean) -> Boolean = { first, last -> if (stealthConfig.bubbleTailOnTop) first else last }
    val chatTextDirection = stealthConfig.perChatTextDirection[chatJid] ?: com.wa.beastclient.domain.stealth.ChatTextDirection.AUTO
    val effectiveWallpaper = remember(chatJid, stealthConfig) {
        StealthMatrixManager.resolveChatWallpaper(chatJid, cfg = stealthConfig)
    }
    val hasChatWallpaperOverride = remember(chatJid, stealthConfig) {
        StealthMatrixManager.hasChatWallpaperOverride(chatJid, cfg = stealthConfig)
    }
    val isKnownChatOrContact by remember(chatJid) { viewModel.canInitiateOutbound(chatJid) }.collectAsStateWithLifecycle(initialValue = true)
    var coldStartConfirmed by remember(chatJid) { mutableStateOf(false) }
    val coldStartWarningActive = !isChannel && !isGroupComposerBlocked && !isKnownChatOrContact && !coldStartConfirmed
    val canSendOutbound = true
    val allowUnsavedColdStartFlag = !isKnownChatOrContact || coldStartConfirmed
    var pendingGhostGuardAction by remember(chatJid) { mutableStateOf<(() -> Unit)?>(null) }
    var ghostGuardDontAskAgain by remember(chatJid) { mutableStateOf(false) }
    var pendingStickerConfirm by remember(chatJid) { mutableStateOf<PendingStickerConfirm?>(null) }
    var pendingColdStartAction by remember(chatJid) { mutableStateOf<(() -> Unit)?>(null) }
    val runWithGhostGuardOnly: (() -> Unit) -> Unit = { action ->
        if (stealthConfig.ghostPresence && stealthConfig.ghostOutboundGuardPrompt) {
            pendingGhostGuardAction = action
        } else {
            action()
        }
    }
    val runWithOutboundGuard: (() -> Unit) -> Unit = { action ->
        val afterGhost: () -> Unit = {
            if (coldStartWarningActive) {
                pendingColdStartAction = action
            } else {
                action()
            }
        }
        runWithGhostGuardOnly(afterGhost)
    }
    // Declared here (not further down) so stickers can be sent as a reply too.
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    fun sendStickerWithConfirm(
        file: File,
        soundPath: String = "",
        soundMimeType: String = "",
        soundDurationSec: Int = 0,
        source: ChatMessage? = null
    ) {
        if (stealthConfig.confirmStickerSend) {
            pendingStickerConfirm = PendingStickerConfirm(file, soundPath, soundMimeType, soundDurationSec, source)
        } else {
            runWithOutboundGuard {
                viewModel.sendSticker(
                    chatJid,
                    file,
                    allowUnsavedColdStart = allowUnsavedColdStartFlag,
                    quoted = replyTarget,
                    soundPath = soundPath,
                    soundMimeType = soundMimeType,
                    soundDurationSec = soundDurationSec,
                    source = source
                )
                replyTarget = null
            }
        }
    }
    val isRecordingVoice by viewModel.isRecordingVoice.collectAsStateWithLifecycle()
    val isVoiceRecordingPaused by viewModel.isVoiceRecordingPaused.collectAsStateWithLifecycle()
    val downloadingMediaIds by viewModel.downloadingMediaIds.collectAsStateWithLifecycle()
    val failedMediaIds by viewModel.failedMediaIds.collectAsStateWithLifecycle()
    val chatReactionCounts by remember(chatJid) { viewModel.observeChatReactionCounts(chatJid) }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    val pagedItems = remember(chatJid) { viewModel.pagedMessages(chatJid) }.collectAsLazyPagingItems()
    var showCallingSetupDialog by remember(chatJid) { mutableStateOf(false) }
    var pendingSetupOfficialFallbackDigits by remember(chatJid) { mutableStateOf("") }
    var pendingColdCallVideo by remember(chatJid) { mutableStateOf<Boolean?>(null) }
    var pendingPermissionCallIsVideo by remember(chatJid) { mutableStateOf<Boolean?>(null) }
    var pendingParticipantCall by remember(chatJid) { mutableStateOf<Pair<ParticipantPopupTarget, Boolean>?>(null) }

    val resolvePhoneDigitsForJid: suspend (String) -> String = { targetJid ->
        withContext(Dispatchers.IO) {
            val direct = extractDialablePhoneDigits(targetJid)
            if (direct.isNotEmpty()) {
                direct
            } else {
                val rawJson = WaRealtimeService.resolveParticipantNamesJson(targetJid)
                val entry = runCatching { JSONObject(rawJson).optJSONObject(targetJid) }.getOrNull()
                val altJid = entry?.optString("altJid").orEmpty()
                val resolvedPhone = entry?.optString("phone").orEmpty()
                extractDialablePhoneDigits(targetJid, altJid, resolvedPhone)
            }
        }
    }

    val resolvePhoneDigitsForChat: suspend () -> String = { resolvePhoneDigitsForJid(chatJid) }

    val launchPeerCallFlow: (String, String, String?, Boolean, Boolean) -> Unit =
        { peerJid, peerName, peerAvatarPath, isGroupPeer, isVideo ->
            scope.launch {
                val digits = if (isGroupPeer) "" else resolvePhoneDigitsForJid(peerJid)
                if (stealthConfig.offlineMode) {
                    Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (stealthConfig.callBackendMode == CallBackendMode.OFF) {
                    pendingSetupOfficialFallbackDigits = digits
                    showCallingSetupDialog = true
                    return@launch
                }
                if (!isGroupPeer && digits.isEmpty()) {
                    Toast.makeText(context, appString(R.string.chat_unable_to_resolve_contact_phone_number), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                CallStateManager.startOutgoingCall(
                    context = context,
                    peerJid = peerJid,
                    peerName = peerName,
                    peerAvatarPath = peerAvatarPath,
                    phoneDigits = digits,
                    isVideo = isVideo,
                    isGroup = isGroupPeer
                )
            }
        }

    val launchOutgoingCallFlow: (Boolean) -> Unit = { isVideo ->
        val displayTitle = chat?.name?.ifBlank { chatJid.substringBefore("@") }
            ?: chatJid.substringBefore("@")
        val isGroup = chatJid.endsWith("@g.us")
        launchPeerCallFlow(chatJid, displayTitle, chat?.avatarPath, isGroup, isVideo)
    }

    val proceedWithGuardsAndCall: (Boolean) -> Unit = { isVideo ->
        val participantCall = pendingParticipantCall
        if (participantCall != null) {
            pendingParticipantCall = null
            runWithGhostGuardOnly {
                launchPeerCallFlow(
                    participantCall.first.jid,
                    participantCall.first.name,
                    participantCall.first.avatarPath,
                    false,
                    participantCall.second
                )
            }
        } else {
            runWithGhostGuardOnly {
                if (isColdCallBlocked(contact?.isSaved == true, pagedItems.itemCount, chatJid.endsWith("@g.us"))) {
                    pendingColdCallVideo = isVideo
                } else {
                    launchOutgoingCallFlow(isVideo)
                }
            }
        }
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val requestedVideo = pendingPermissionCallIsVideo ?: pendingParticipantCall?.second ?: false
        pendingPermissionCallIsVideo = null
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camGranted = !requestedVideo || grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (micGranted && camGranted) {
            proceedWithGuardsAndCall(requestedVideo)
        } else {
            pendingParticipantCall = null
            Toast.makeText(
                context,
                if (requestedVideo) appString(R.string.chat_microphone_amp_camera_permissions_are_required)
                else appString(R.string.chat_microphone_permission_is_required_for_voice),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val initiateCallFor: (ParticipantPopupTarget?, Boolean) -> Unit = { participantTarget, isVideo ->
        val targetJid = participantTarget?.jid ?: chatJid
        if (com.wa.beastclient.core.calling.isMetaAiCallBlocked(targetJid)) {
            Toast.makeText(context, appString(R.string.chat_this_chat_doesn_t_support_whatsapp), Toast.LENGTH_SHORT).show()
        } else if (stealthConfig.offlineMode) {
            Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
        } else if (stealthConfig.callBackendMode == CallBackendMode.OFF) {
            scope.launch {
                pendingSetupOfficialFallbackDigits = if (targetJid.endsWith("@g.us")) "" else resolvePhoneDigitsForJid(targetJid)
                showCallingSetupDialog = true
            }
        } else {
            pendingParticipantCall = participantTarget?.let { it to isVideo }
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
            if (missing.isEmpty()) {
                proceedWithGuardsAndCall(isVideo)
            } else {
                pendingPermissionCallIsVideo = isVideo
                callPermissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    val initiateCall: (Boolean) -> Unit = { isVideo ->
        initiateCallFor(null, isVideo)
    }
    // Tapping a call in the chat asks first (voice or video) instead of calling straight away.
    var callBackConfirmIsVideo by remember(chatJid) { mutableStateOf<Boolean?>(null) }
    val listState = remember(chatJid) { LazyListState() }
    val reloadPlaceKeeper = remember(listState, pagedItems) { ReloadPlaceKeeper(listState, pagedItems) { it.id } }
    // Set once you drag the chat yourself; jumps to a reply or to the bottom don't count. The
    // "load older from phone" row only asks by itself after this (Part A5).
    var userScrolledChat by remember(chatJid) { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions
            .first { it is androidx.compose.foundation.interaction.DragInteraction.Start }
        userScrolledChat = true
    }
    // Decode photo/video previews a few rows ahead of the scroll, so they appear instantly
    // and already at their real size instead of popping in.
    val screenSettled = LocalScreenSettled.current
    LaunchedEffect(listState, pagedItems) {
        // Not during the slide-in: the slide comes first, read-ahead after.
        awaitScreenSettled(screenSettled)
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) -1L else (visible.first().index.toLong() shl 32) or visible.last().index.toLong()
        }
            .collectLatest { packed ->
                if (packed < 0L) return@collectLatest
                prefetchMediaPreviews(pagedItems, (packed ushr 32).toInt(), (packed and 0xFFFFFFFFL).toInt())
            }
    }
    var scrollToBottomPending by remember(chatJid) { mutableStateOf(false) }
    var highlightedMessageId by remember(chatJid) { mutableStateOf<String?>(null) }
    var activeJumpJob by remember(chatJid) { mutableStateOf<Job?>(null) }
    val quotedNotFoundLabel = stringResource(R.string.chat_quoted_not_found)

    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(1500L)
            highlightedMessageId = null
        }
    }

    // Keyset paging (Part A3.5): a message that isn't loaded yet is reached by loading the stretch
    // around it in one read, instead of paging through everything newer first.
    val waitUntilLoaded: suspend (String) -> Int = { id ->
        withTimeoutOrNull(JUMP_LOAD_TIMEOUT_MS) {
            snapshotFlow { findLoadedQuotedItemIndex(pagedItems.itemSnapshotList, id) }.first { it >= 0 }
        } ?: -1
    }
    val loadAroundAndFind: suspend (String) -> Int = { id ->
        if (viewModel.showChatAround(chatJid, id)) waitUntilLoaded(id) else -1
    }
    // After a jump the list can hold an older stretch of the chat. Going to the newest message
    // then loads the newest page first; at the newest end it just scrolls.
    val scrollToNewest: suspend () -> Unit = {
        if (pagedItems.itemCount == 0 || pagedItems.loadState.prepend.endOfPaginationReached) {
            listState.animateScrollToItem(0)
        } else {
            viewModel.showNewestMessages(chatJid)
            withTimeoutOrNull(JUMP_LOAD_TIMEOUT_MS) {
                snapshotFlow {
                    pagedItems.loadState.refresh is LoadState.NotLoading &&
                        pagedItems.loadState.prepend.endOfPaginationReached
                }.first { it }
            }
            listState.scrollToItem(0)
        }
    }

    val jumpToQuotedMessage: (String) -> Unit = { rawQuotedId ->
        val qid = rawQuotedId.trim()
        if (qid.isNotEmpty()) {
            activeJumpJob?.cancel()
            activeJumpJob = scope.launch {
                val immediateIdx = findLoadedQuotedItemIndex(pagedItems.itemSnapshotList, qid)
                if (immediateIdx >= 0) {
                    if (abs(immediateIdx - listState.firstVisibleItemIndex) <= 35) {
                        listState.animateScrollToItem(immediateIdx)
                    } else {
                        listState.scrollToItem(immediateIdx)
                    }
                    highlightedMessageId = qid
                    return@launch
                }
                // Far away, so no animation: the list lands on it, like WhatsApp.
                val foundIdx = loadAroundAndFind(qid)
                if (foundIdx >= 0) {
                    listState.scrollToItem(foundIdx)
                    highlightedMessageId = qid
                } else {
                    Toast.makeText(context, quotedNotFoundLabel, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val unreadMentionsByChat by viewModel.unreadMentionsByChat.collectAsStateWithLifecycle()
    val unreadMentionsForChat = remember(unreadMentionsByChat, chatJid) {
        unreadMentionsByChat[chatJid].orEmpty()
    }
    val jumpToMentionMessage: (String) -> Unit = { rawMentionId ->
        val mid = rawMentionId.trim()
        if (mid.isNotEmpty()) {
            activeJumpJob?.cancel()
            activeJumpJob = scope.launch {
                val immediateIdx = findLoadedQuotedItemIndex(pagedItems.itemSnapshotList, mid)
                if (immediateIdx >= 0) {
                    if (abs(immediateIdx - listState.firstVisibleItemIndex) <= 35) {
                        listState.animateScrollToItem(immediateIdx)
                    } else {
                        listState.scrollToItem(immediateIdx)
                    }
                    highlightedMessageId = mid
                    viewModel.markMentionSeen(chatJid, mid)
                    return@launch
                }
                val foundIdx = loadAroundAndFind(mid)
                if (foundIdx >= 0) {
                    listState.scrollToItem(foundIdx)
                    highlightedMessageId = mid
                }
                viewModel.markMentionSeen(chatJid, mid)
            }
        }
    }
    LaunchedEffect(chatJid, unreadMentionsForChat, listState) {
        if (unreadMentionsForChat.isEmpty()) return@LaunchedEffect
        val pendingIds = unreadMentionsForChat.mapTo(HashSet()) { it.messageId }
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
        }.collect { visibleKeys ->
            val seen = visibleKeys.filter { it in pendingIds }
            if (seen.isNotEmpty()) {
                viewModel.markMentionsSeen(chatJid, seen)
            }
        }
    }
    val activeUnreadDivider by viewModel.activeUnreadDivider.collectAsStateWithLifecycle()
    // The "N unread messages" line. The service works it out with a database query after the
    // chat opens, which landed a moment after the messages and pushed them down. The first page
    // of messages already holds the answer (same rule), so it's there on the first frame, and
    // the service's copy takes over once it arrives.
    val unreadBeforeOpen = remember(chatJid) { viewModel.cachedChat(chatJid)?.unreadCount ?: 0 }
    // A plain holder, not state: it's filled while this frame is built and read right after.
    val localUnreadDivider = remember(chatJid) { arrayOfNulls<com.wa.beastclient.core.service.UnreadDividerState>(1) }
    if (localUnreadDivider[0] == null && unreadBeforeOpen > 0 && pagedItems.itemCount > 0) {
        localUnreadDivider[0] = localUnreadDividerFrom(chatJid, unreadBeforeOpen, pagedItems.itemSnapshotList.items)
    }
    val chatUnreadDivider = activeUnreadDivider?.takeIf { it.chatJid == chatJid } ?: localUnreadDivider[0]
    var didScrollToUnreadDivider by remember(chatJid) { mutableStateOf(false) }
    val unreadAroundRequested = remember(chatJid) { booleanArrayOf(false) }
    LaunchedEffect(chatJid, chatUnreadDivider?.firstUnreadMessageId, pagedItems.itemCount) {
        val divider = chatUnreadDivider ?: return@LaunchedEffect
        if (didScrollToUnreadDivider || pagedItems.itemCount <= 0) return@LaunchedEffect
        if (unreadMentionsForChat.isNotEmpty()) {
            didScrollToUnreadDivider = true
            return@LaunchedEffect
        }
        val targetId = divider.firstUnreadMessageId
        var foundIdx = findLoadedQuotedItemIndex(pagedItems.itemSnapshotList, targetId)
        if (foundIdx < 0) {
            // More unread than the first page holds: load around the first unread message
            // (Part A3.5). Asked once; if this effect restarts meanwhile it just waits for it.
            foundIdx = if (unreadAroundRequested[0]) {
                waitUntilLoaded(targetId)
            } else {
                unreadAroundRequested[0] = true
                loadAroundAndFind(targetId)
            }
        }
        didScrollToUnreadDivider = true
        if (foundIdx >= 0) {
            listState.scrollToItem(foundIdx)
        }
    }
    var initialUnreadCount by remember(chatJid) { mutableStateOf<Int?>(null) }
    LaunchedEffect(chatJid, chat?.unreadCount) {
        if (initialUnreadCount == null && chat != null) {
            initialUnreadCount = chat?.unreadCount ?: 0
        }
    }
    var lastLatestMsgId by remember(chatJid) { mutableStateOf<String?>(null) }
    var latestVisibleMsg: ChatMessage? = null
    val latestPeekCount = minOf(pagedItems.itemCount, 8)
    for (idx in 0 until latestPeekCount) {
        val candidate = pagedItems.peek(idx)
        if (candidate != null && !isHiddenPlaceholderMessage(candidate)) {
            latestVisibleMsg = candidate
            break
        }
    }
    // Put the list at the unread spot while the first frame with messages is being built, so
    // the chat never draws at the newest message and then jumps up a frame later (the blink
    // when opening a chat with unread messages). The effect below still runs and lands on the
    // same item, so nothing moves twice.
    val initialPositionApplied = remember(chatJid) { booleanArrayOf(false) }
    if (!initialPositionApplied[0] && lastLatestMsgId == null && latestVisibleMsg != null && pagedItems.itemCount > 0) {
        initialPositionApplied[0] = true
        if (unreadMentionsForChat.isEmpty()) {
            val target = initialOpenScrollTarget(
                hasUnreadDivider = chatUnreadDivider != null,
                dividerIndex = chatUnreadDivider?.let {
                    findLoadedQuotedItemIndex(pagedItems.itemSnapshotList, it.firstUnreadMessageId)
                } ?: -1,
                unreadCount = chatUnreadDivider?.unreadCount ?: chat?.unreadCount ?: 0,
                itemCount = pagedItems.itemCount
            )
            if (target != null && target > 0) listState.requestScrollToItem(target)
        }
    }
    // Whether the loaded stretch reached the newest message when the effect below last ran.
    val timelineWasAtNewest = remember(chatJid) { booleanArrayOf(true) }
    LaunchedEffect(chatJid, latestVisibleMsg?.id, pagedItems.itemCount) {
        val newest = latestVisibleMsg ?: return@LaunchedEffect
        val prevId = lastLatestMsgId
        lastLatestMsgId = newest.id
        val atNewest = pagedItems.loadState.prepend.endOfPaginationReached
        val wasAtNewest = timelineWasAtNewest[0]
        timelineWasAtNewest[0] = atNewest
        if (prevId == null) {
            val firstUnreadMention = unreadMentionsForChat.firstOrNull()
            val unread = chatUnreadDivider?.unreadCount ?: initialUnreadCount ?: chat?.unreadCount ?: 0
            if (firstUnreadMention != null && pagedItems.itemCount > 0) {
                jumpToMentionMessage(firstUnreadMention.messageId)
            } else if (chatUnreadDivider != null && pagedItems.itemCount > 0) {
                val immediateIdx = findLoadedQuotedItemIndex(
                    pagedItems.itemSnapshotList,
                    chatUnreadDivider.firstUnreadMessageId
                )
                if (immediateIdx >= 0) {
                    didScrollToUnreadDivider = true
                    listState.scrollToItem(immediateIdx)
                }
            } else if (unread > 1 && pagedItems.itemCount > 0) {
                val targetIndex = (unread - 1).coerceIn(0, pagedItems.itemCount - 1)
                listState.scrollToItem(targetIndex)
            } else if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                listState.scrollToItem(0)
            }
            scrollToBottomPending = false
        } else if (newest.id != prevId && atNewest && wasAtNewest) {
            // Only a message landing at the newest end counts. After a jump the list holds an
            // older stretch, and newer pages loading in below it aren't new messages (Part A3.5).
            // Near the newest messages, and not reading inside a long one: someone who scrolled
            // up into a long Meta AI answer isn't pulled back down when another message lands.
            val nearBottom = isNearNewestMessages(
                firstIndex = listState.firstVisibleItemIndex,
                firstOffset = listState.firstVisibleItemScrollOffset,
                viewportHeight = listState.layoutInfo.viewportSize.height
            )
            if (scrollToBottomPending || newest.isFromMe || nearBottom) {
                scrollToBottomPending = false
                listState.animateScrollToItem(0)
            }
        }
    }
    // Keep the reading position while a message changes height, e.g. Meta AI typing a long
    // answer (#415, #473). At the newest line the list follows the answer; scrolled up even a
    // little, what you're reading stays still. Rows report their height while being measured
    // and the correction is drawn in that same frame, then scrolled here. Purely local.
    val isBotChat = remember(chatJid) {
        chatJid.endsWith("@bot", ignoreCase = true) || com.wa.beastclient.core.service.MetaAiJids.isLegacy(chatJid)
    }
    val isMetaAiChat = isBotChat || com.wa.beastclient.core.service.MetaAiJids.isMetaAi(chatJid, chat?.name)
    val readingPinnedSlopPx = with(LocalDensity.current) { 4.dp.roundToPx() }
    val readingKeeper = remember(listState, readingPinnedSlopPx) {
        ReadingPositionKeeper(listState, pinnedSlopPx = readingPinnedSlopPx)
    }
    LaunchedEffect(readingKeeper) {
        snapshotFlow { readingKeeper.shiftPx }.collect { shift ->
            if (shift != 0f) readingKeeper.settle()
        }
    }
    // Long texts open in place with "Read more"; the message's top stays where you were
    // reading. Meta AI's own answers show whole, like WhatsApp, so you can read them as typed.
    // A very long text opens step by step: each "Read more" shows the next part (#581).
    val expandedLongTexts = remember(chatJid) { mutableStateMapOf<String, Int>() }
    val readMore = remember(readingKeeper, isBotChat, expandedLongTexts) {
        ReadMoreState(
            openedSteps = { id -> expandedLongTexts[id] ?: 0 },
            expand = { id ->
                readingKeeper.keepTopOf(id)
                expandedLongTexts[id] = (expandedLongTexts[id] ?: 0) + 1
            },
            canCollapse = { m -> !(isBotChat && !m.isFromMe) }
        )
    }
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val unreadChatsCount = remember(allChats, stealthConfig.separateGroupsAndChats, chatJid) {
        allChats.count {
            !it.isCommunityParent &&
                !it.jid.endsWith("@newsletter") &&
                it.jid != chatJid &&
                (!stealthConfig.separateGroupsAndChats || !it.isGroup) &&
                !it.isLocked &&
                it.unreadCount > 0
        }
    }
    val participantMeta by viewModel.participantMeta.collectAsStateWithLifecycle()
    val quotedMsgMeta by viewModel.quotedMsgMeta.collectAsStateWithLifecycle()
    val allContacts by viewModel.allContacts.collectAsStateWithLifecycle()
    val lidToPnMap by viewModel.lidToPnMap.collectAsStateWithLifecycle()
    val forwardProgress by viewModel.forwardProgress.collectAsStateWithLifecycle()
    val chatsByJid = remember(allChats) {
        allChats.associateBy { ParticipantDisplayResolver.stripDevice(it.jid) }
    }
    // Your own picture, for the voice notes you send.
    val ownAvatarJid = remember(bridgeStatus.ownJid) { ParticipantDisplayResolver.stripDevice(bridgeStatus.ownJid) }
    val ownAvatarPath = remember(ownAvatarJid, chatsByJid) {
        ownAvatarJid.takeIf { it.isNotBlank() }?.let { chatsByJid[it]?.avatarPath?.takeIf { p -> p.isNotBlank() } }
    }
    val contactsByJid = remember(allContacts) {
        allContacts.associateBy { ParticipantDisplayResolver.stripDevice(it.jid) }
    }
    val loadedSnapshot = pagedItems.itemSnapshotList.items
    val loadedMessagesById = remember(loadedSnapshot) { loadedSnapshot.associateBy { it.id } }
    val prevOutgoingStatusById = remember(chatJid) { mutableStateMapOf<String, String>() }
    var statusTrackerSeeded by remember(chatJid) { mutableStateOf(false) }
    var lastReadToastAtMs by remember(chatJid) { mutableLongStateOf(0L) }
    var readReceiptBannerTitle by remember(chatJid) { mutableStateOf<String?>(null) }

    LaunchedEffect(chatJid, loadedSnapshot) {
        if (isChannel || loadedSnapshot.isEmpty()) return@LaunchedEffect
        val outgoing = loadedSnapshot.filter { it.isFromMe }
        if (!statusTrackerSeeded) {
            outgoing.forEach { m -> prevOutgoingStatusById[m.id] = m.deliveryStatus }
            statusTrackerSeeded = true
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
        if (newlyReadMsg != null && popupAllowedHere && (nowMs - lastReadToastAtMs) >= 12_000L) {
            lastReadToastAtMs = nowMs
            val title = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
            readReceiptBannerTitle = title
        }
    }

    LaunchedEffect(readReceiptBannerTitle) {
        if (readReceiptBannerTitle != null) {
            delay(2600L)
            readReceiptBannerTitle = null
        }
    }

    val senderPushByJid = remember(loadedSnapshot) {
        buildMap {
            for (m in loadedSnapshot) {
                val sJid = m.senderJid.trim()
                val sName = m.senderName.trim()
                if (sJid.isNotBlank() && isMeaningfulDisplayName(sName, sJid) && !containsKey(sJid)) {
                    put(sJid, sName)
                }
            }
        }
    }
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

    val initialDraft = remember(chatJid) { viewModel.getChatDraft(chatJid) }
    var draftValue by rememberSaveable(chatJid, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                text = initialDraft,
                selection = TextRange(initialDraft.length)
            )
        )
    }
    val latestDraftText by androidx.compose.runtime.rememberUpdatedState(draftValue.text)
    LaunchedEffect(chatJid, draftValue.text) {
        viewModel.saveChatDraft(chatJid, draftValue.text)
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
    var ghostMentionEveryone by remember { mutableStateOf(false) }
    // Where the message box sits on screen, so the @mention list can line up with it (#766).
    var composerPillLeftPx by remember { mutableStateOf(0f) }
    var composerPillRightPx by remember { mutableStateOf(0f) }
    // Link preview for the first link in the draft. Fetched from the website itself
    // after a short pause in typing; the user can remove it before sending.
    val draftLinkUrl = remember(draftValue.text) { LinkPreviewFetcher.firstUrl(draftValue.text) }
    var draftLinkPreview by remember(chatJid) { mutableStateOf<LinkPreviewData?>(null) }
    var dismissedLinkUrl by remember(chatJid) { mutableStateOf<String?>(null) }
    LaunchedEffect(draftLinkUrl, dismissedLinkUrl) {
        if (draftLinkPreview?.url != draftLinkUrl) draftLinkPreview = null
        if (draftLinkUrl == null || draftLinkUrl == dismissedLinkUrl) {
            draftLinkPreview = null
            return@LaunchedEffect
        }
        delay(700)
        draftLinkPreview = LinkPreviewFetcher.fetch(draftLinkUrl)
    }
    val activeDraftLinkPreview = draftLinkPreview?.takeIf {
        it.url == draftLinkUrl && draftLinkUrl != dismissedLinkUrl
    }
    val isGroupThread = chat?.isGroup == true || chatJid.endsWith("@g.us")
    val pendingMentions = remember(chatJid) { mutableMapOf<String, String>() }
    val groupMembers = groupMembersUi.members
    val activeMentionQuery = remember(draftValue, isGroupThread) {
        if (isGroupThread) extractActiveMentionQuery(draftValue.text, draftValue.selection.end) else null
    }
    LaunchedEffect(groupMembers) {
        if (isGroupThread && groupMembers.isNotEmpty()) viewModel.resolveParticipantsLocally(groupMembers)
    }
    var qualityMode by remember { mutableStateOf(OutboundQualityMode.HD) }
    var showAttachTray by remember { mutableStateOf(false) }
    var showEmojiPicker by remember(chatJid) { mutableStateOf(false) }
    var holdDockForIme by remember(chatJid) { mutableStateOf(false) }
    val recentStickers by viewModel.recentStickers.collectAsStateWithLifecycle()
    val favoriteStickers by viewModel.favoriteStickers.collectAsStateWithLifecycle()
    val favoriteStickerKeys by viewModel.favoriteStickerKeys.collectAsStateWithLifecycle()
    val cuppyStickers by viewModel.cuppyStickers.collectAsStateWithLifecycle()
    val customStickers by viewModel.customStickers.collectAsStateWithLifecycle()
    val deletedHistory by viewModel.deletedMessagesHistory.collectAsStateWithLifecycle()
    val editedHistory by viewModel.editedMessagesHistory.collectAsStateWithLifecycle()
    val allEditsHistory by viewModel.allMessageEdits.collectAsStateWithLifecycle()
    var isDockExpanded by rememberSaveable(chatJid) { mutableStateOf(false) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val draftFocusRequester = remember { FocusRequester() }
    val draftInteractionSource = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val maxLandscapeDockDp = (LocalConfiguration.current.screenHeightDp * 0.48f).dp
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeExclusivePx = (imeBottomPx - navBarBottomPx).coerceAtLeast(0)
    val imeExclusiveDp = with(density) { imeExclusivePx.toDp() }
    val uiPrefs = remember(context) {
        context.getSharedPreferences("wupp_ui_prefs", Context.MODE_PRIVATE)
    }
    var rememberedKeyboardDp by remember {
        mutableStateOf(uiPrefs.getFloat("cached_ime_height_dp", 296f).coerceIn(220f, 420f).dp)
    }
    LaunchedEffect(showEmojiPicker) {
        if (!showEmojiPicker) {
            isDockExpanded = false
        }
    }

    val imeTargetBottomPx = WindowInsets.imeAnimationTarget.getBottom(density)
    LaunchedEffect(imeExclusivePx, imeTargetBottomPx) {
        // Only remember the height once the keyboard has finished opening. While it opens or
        // closes the inset changes every frame, and the closing frames used to overwrite the
        // real height with a small one, so the emoji/sticker dock opened too short.
        if (imeBottomPx != imeTargetBottomPx) return@LaunchedEffect
        val minImePx = with(density) { 120.dp.toPx() }
        if (imeExclusivePx > minImePx) {
            val measured = with(density) { imeExclusivePx.toDp().value }.coerceIn(220f, 420f)
            if (abs(measured - rememberedKeyboardDp.value) > 4f) {
                rememberedKeyboardDp = measured.dp
                uiPrefs.edit().putFloat("cached_ime_height_dp", measured).apply()
            }
        }
    }
    LaunchedEffect(holdDockForIme, imeExclusivePx) {
        if (holdDockForIme) {
            if (imeExclusivePx > 0) {
                holdDockForIme = false
            } else {
                delay(320L)
                holdDockForIme = false
            }
        }
    }
    LaunchedEffect(draftInteractionSource) {
        draftInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                if (showAttachTray) {
                    showAttachTray = false
                }
                if (showEmojiPicker) {
                    holdDockForIme = true
                    showEmojiPicker = false
                    keyboardController?.show()
                }
            }
        }
    }
    LaunchedEffect(isRecordingVoice, isGroupComposerBlocked, canSendOutbound) {
        if (isRecordingVoice || isGroupComposerBlocked || !canSendOutbound) {
            showAttachTray = false
            showEmojiPicker = false
            holdDockForIme = false
        }
    }
    // Typing / recording state for the other person (Part A5): "typing" on the first keystroke,
    // again every 5 s while you keep going, "paused" 2.5 s after the last key, on send and on leave.
    val chatStatePacer = remember(chatJid) { ChatStatePacer() }
    // A saved draft shown when the chat opens isn't typing; only a real change to it is.
    val draftAtOpen = remember(chatJid) { draftValue.text }
    var typedThisVisit by remember(chatJid) { mutableStateOf(false) }
    if (!typedThisVisit && draftValue.text != draftAtOpen) typedThisVisit = true
    val canSendChatState = !stealthConfig.offlineMode &&
        !stealthConfig.ghostPresence &&
        (effectivePrivacy?.sendChatPresence ?: !stealthConfig.hideTypingRecording)
    val chatStateActivity = when {
        isRecordingVoice && !isVoiceRecordingPaused -> ChatStateActivity.RECORDING
        !isRecordingVoice && typedThisVisit && draftValue.text.isNotEmpty() -> ChatStateActivity.TYPING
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
    LaunchedEffect(chatJid, draftValue.text, chatStateActivity, canSendChatState) {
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

    var showSearchInChat by remember { mutableStateOf(false) }
    var inChatQuery by remember { mutableStateOf("") }
    var inChatMatches by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var showOverflow by remember { mutableStateOf(false) }
    var showSelectionOverflow by remember { mutableStateOf(false) }

    var showGhostOverrideSheet by remember { mutableStateOf(false) }
    var showStickerStudioDialog by remember { mutableStateOf(false) }
    var showChatHistorySheet by remember { mutableStateOf(false) }
    var editHistoryTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var reactionDetailsTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var groupReceiptsTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var actionMenuTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showMoreReactionEmojis by remember { mutableStateOf(false) }
    var showReactionEmojiInput by remember { mutableStateOf(false) }
    var editMessageDialogTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var mediaLightboxTarget by remember { mutableStateOf<ChatMessage?>(null) }
    // The album page (all photos and videos of one album), by message id.
    var albumPageIds by remember(chatJid) { mutableStateOf<List<String>?>(null) }
    var pendingViewOnceSheetTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var activeStickerActionMsg by remember { mutableStateOf<ChatMessage?>(null) }
    var pdfViewerTarget by remember { mutableStateOf<Pair<File, String>?>(null) }
    var pendingOutboundPreviews by remember { mutableStateOf<List<StagedOutboundMedia>>(emptyList()) }
    // The camera was opened from the preview to add more items to it.
    var addingToPreview by remember { mutableStateOf(false) }
    var showProfilePhotoLightbox by remember { mutableStateOf(false) }
    var participantAvatarTarget by remember { mutableStateOf<Triple<String, String, String?>?>(null) }
    var participantPopupTarget by remember { mutableStateOf<ParticipantPopupTarget?>(null) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showShareLocationSheet by remember { mutableStateOf(false) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var callMessageActionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var callInfoDialogTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showQuickSchedule by remember { mutableStateOf(false) }
    var showScheduledSheet by remember { mutableStateOf(false) }
    var editingScheduledMessage by remember { mutableStateOf<ScheduledMessage?>(null) }
    // Multi-selection: keyed by message id so toggling is O(1).
    var selectedMessages by remember(chatJid) { mutableStateOf<Map<String, ChatMessage>>(emptyMap()) }
    // Bulk delete/forward targets (populated when the user triggers the action from multi-select bar).
    var deleteConfirmTargets by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var forwardTargets by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }

    BackHandler(enabled = showAttachTray) {
        showAttachTray = false
    }

    BackHandler(enabled = showEmojiPicker) {
        if (isDockExpanded) {
            isDockExpanded = false
        } else {
            showEmojiPicker = false
            holdDockForIme = false
        }
    }

    BackHandler(enabled = showSearchInChat) {
        showSearchInChat = false
        inChatQuery = ""
    }

    BackHandler(enabled = selectedMessages.isNotEmpty()) {
        selectedMessages = emptyMap()
    }

    BackHandler(enabled = actionMenuTarget != null) {
        actionMenuTarget = null
        showMoreReactionEmojis = false
        showSelectionOverflow = false
    }

    val toggleMessageSelection: (ChatMessage) -> Unit = { tapped ->
        showMoreReactionEmojis = false
        showSelectionOverflow = false
        val single = actionMenuTarget
        when {
            selectedMessages.isNotEmpty() -> {
                val next = if (selectedMessages.containsKey(tapped.id)) {
                    selectedMessages - tapped.id
                } else {
                    selectedMessages + (tapped.id to tapped)
                }
                if (next.size == 1) {
                    actionMenuTarget = next.values.first()
                    selectedMessages = emptyMap()
                } else {
                    selectedMessages = next
                }
            }
            single != null -> {
                if (single.id == tapped.id) {
                    actionMenuTarget = null
                } else {
                    selectedMessages = linkedMapOf(single.id to single, tapped.id to tapped)
                    actionMenuTarget = null
                }
            }
            else -> {
                actionMenuTarget = tapped
            }
        }
    }
    // Long-press on an album selects all of it, like WhatsApp; again clears it.
    val toggleAlbumSelection: (List<ChatMessage>) -> Unit = { items ->
        showMoreReactionEmojis = false
        showSelectionOverflow = false
        val allSelected = items.all { selectedMessages.containsKey(it.id) }
        if (allSelected) {
            val next = selectedMessages - items.map { it.id }.toSet()
            if (next.size == 1) {
                actionMenuTarget = next.values.first()
                selectedMessages = emptyMap()
            } else {
                selectedMessages = next
            }
        } else {
            val base = LinkedHashMap(selectedMessages)
            actionMenuTarget?.let { base[it.id] = it }
            actionMenuTarget = null
            items.forEach { base[it.id] = it }
            selectedMessages = base
        }
    }

    fun handlePickedAttachment(uri: Uri, fallbackMime: String) {
        val mime = context.contentResolver.getType(uri) ?: fallbackMime
        showAttachTray = false
        if (mime.startsWith("image/", ignoreCase = true) || mime.startsWith("video/", ignoreCase = true)) {
            scope.launch {
                val staged = viewModel.stageMediaForPreview(uri, mime)
                if (staged != null) {
                    pendingOutboundPreviews = listOf(staged)
                }
            }
        } else {
            runWithOutboundGuard {
                scrollToBottomPending = true
                viewModel.sendPickedMedia(
                    chatJid = chatJid,
                    uri = uri,
                    mimeType = mime,
                    caption = draftValue.text.trim(),
                    qualityMode = qualityMode,
                    allowUnsavedColdStart = allowUnsavedColdStartFlag,
                    quoted = replyTarget
                )
                replyTarget = null
                draftValue = TextFieldValue("")
                viewModel.saveChatDraft(chatJid, "")
                scope.launch { scrollToNewest() }
            }
        }
    }

    // Issue #305: images pasted or inserted from the keyboard open the same preview as gallery picks.
    fun handleKeyboardImage(uri: Uri, mime: String, release: () -> Unit) {
        showAttachTray = false
        scope.launch {
            try {
                when {
                    // Keyboard stickers come as WebP: send them as real stickers (#300).
                    mime.equals("image/webp", ignoreCase = true) -> {
                        viewModel.sendKeyboardSticker(chatJid, uri, quoted = replyTarget)
                        replyTarget = null
                    }
                    // Keyboard GIFs offered as MP4 go out as real looping GIFs.
                    mime.equals("video/mp4", ignoreCase = true) -> {
                        viewModel.sendKeyboardGifMp4(chatJid, uri, quoted = replyTarget)
                        replyTarget = null
                    }
                    else -> {
                        val staged = viewModel.stageMediaForPreview(uri, mime)
                        if (staged != null) {
                            pendingOutboundPreviews = listOf(staged)
                        }
                    }
                }
            } finally {
                release()
            }
        }
    }

    val pickVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.size == 1) {
            handlePickedAttachment(uris.first(), "image/jpeg")
        } else if (uris.size > 1) {
            showAttachTray = false
            scope.launch {
                val batch = viewModel.stageMultipleMediaForPreview(uris, "image/jpeg")
                if (batch.isNotEmpty()) {
                    pendingOutboundPreviews = batch
                }
            }
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            handlePickedAttachment(uri, "application/octet-stream")
        }
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            handlePickedAttachment(uri, "audio/mpeg")
        }
    }

    // Camera (#294): tap for a photo, hold the camera button or tile for a video. Wupp's own camera
    // opens unless it's turned off in Settings. Results go to the usual preview (editor, caption, HD).
    val chatCamera = com.wa.beastclient.ui.camera.rememberWuppCameraLauncher(allowVideo = true, maxPickItems = 10) { media ->
        // Opened from the preview's add-more button: what was taken or picked joins the photos
        // already in the preview, to go out together.
        if (addingToPreview && pendingOutboundPreviews.isNotEmpty()) {
            addingToPreview = false
            if (media.isNotEmpty()) {
                scope.launch {
                    val more = media.mapNotNull { viewModel.stageMediaForPreview(it.uri, it.mimeType) }
                    if (more.isNotEmpty() && pendingOutboundPreviews.isNotEmpty()) {
                        pendingOutboundPreviews = pendingOutboundPreviews + more
                    }
                }
            }
            return@rememberWuppCameraLauncher
        }
        addingToPreview = false
        if (media.size == 1) {
            handlePickedAttachment(media.first().uri, media.first().mimeType)
        } else if (media.isNotEmpty()) {
            showAttachTray = false
            scope.launch {
                val batch = viewModel.stageMultipleMediaForPreview(media.map { it.uri }, "image/jpeg")
                if (batch.isNotEmpty()) {
                    pendingOutboundPreviews = batch
                }
            }
        }
    }

    fun openCameraOrRequestPermission(video: Boolean = false) {
        showAttachTray = false
        // Only the phone's camera app needs the "hold for video" tip; Wupp's camera shows its own.
        if (!video && !StealthMatrixManager.config.value.useInAppCamera) maybeShowHoldForVideoHint(context)
        chatCamera.open(startWithVideo = video)
    }

    var showInAppContactPicker by remember { mutableStateOf(false) }
    var pendingShareContact by remember { mutableStateOf<SharedContactPreview?>(null) }

    val contactPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission state automatically updates InAppContactPickerSheet
    }

    val pickStickerVisualLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runWithOutboundGuard {
                viewModel.sendStickerFromUri(chatJid, uri, allowUnsavedColdStart = allowUnsavedColdStartFlag)
            }
        }
    }

    // Hold the mic to record (Part D4.6). A tap only shows the tip, like WhatsApp. TalkBack's
    // double-tap still starts hands-free recording, since holding and sliding is hard there.
    val voiceHold = remember(chatJid) { VoiceHoldState() }
    var micPermStartsHandsFree by remember { mutableStateOf(false) }
    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (micPermStartsHandsFree) {
                runWithOutboundGuard {
                    viewModel.toggleVoiceRecording(chatJid, true, allowUnsavedColdStart = allowUnsavedColdStartFlag)
                }
            } else {
                // Permission was asked for by a hold; now hold again to record.
                voiceHold.tipVisible = true
            }
        } else {
            Toast.makeText(context, appString(R.string.chat_microphone_permission_required_to_record_voice), Toast.LENGTH_SHORT).show()
        }
        micPermStartsHandsFree = false
    }

    LaunchedEffect(inChatQuery, showSearchInChat) {
        inChatMatches = if (showSearchInChat && inChatQuery.trim().length >= 2) {
            viewModel.searchInChat(chatJid, inChatQuery)
        } else emptyList()
    }

    val wallpaperBackdropState = rememberWuppBackdropState()
    val overlayDensity = LocalDensity.current
    var bottomOverlayPx by remember { mutableIntStateOf(0) }
    // The @mention list floats over the messages, as in WhatsApp, so the chat doesn't jump up.
    var mentionListPx by remember { mutableIntStateOf(0) }
    val composerOnlyPx = (bottomOverlayPx - mentionListPx).coerceAtLeast(0)
    val bottomOverlayInsetDp = if (composerOnlyPx > 0) with(overlayDensity) { composerOnlyPx.toDp() } else 58.dp
    val messageBoundsInRoot = remember(chatJid) { mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }
    // Each bubble's own shape, so the long-press dim hugs the bubble instead of a plain rounded box (#704).
    val messageShapesById = remember(chatJid) { HashMap<String, androidx.compose.ui.graphics.Shape>() }
    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var overlaySizePx by remember { mutableStateOf(IntSize.Zero) }

    // Replying should put the cursor in the message box and bring up the keyboard.
    val replyWindowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val startReplyTo: (ChatMessage) -> Unit = { target ->
        replyTarget = target
        if (!isRecordingVoice) {
            holdDockForIme = showEmojiPicker || showAttachTray
            showAttachTray = false
            showEmojiPicker = false
            scope.launch {
                // Replying from the full-screen viewer: wait until it is closed and the chat
                // window has focus again, otherwise the keyboard request is dropped.
                withTimeoutOrNull(1500L) {
                    snapshotFlow { mediaLightboxTarget == null && replyWindowInfo.isWindowFocused }
                        .first { it }
                }
                androidx.compose.runtime.withFrameNanos { }
                runCatching { draftFocusRequester.requestFocus() }
                keyboardController?.show()
            }
        }
    }

    // Chat rows carry only the start of very long texts (Part A3.4). Anything that uses the text
    // itself (copy, select, edit, edit history) gets the whole stored message first.
    val withWholeMessage: (ChatMessage, (ChatMessage) -> Unit) -> Unit = { m, block ->
        if (!m.isBodyCut) block(m) else scope.launch { block(viewModel.loadFullMessage(m) ?: m) }
    }
    val withWholeMessages: (List<ChatMessage>, (List<ChatMessage>) -> Unit) -> Unit = { ms, block ->
        if (ms.none { it.isBodyCut }) {
            block(ms)
        } else {
            scope.launch { block(ms.map { m -> if (m.isBodyCut) viewModel.loadFullMessage(m) ?: m else m }) }
        }
    }
    val fullMessageTextLoader: suspend (String) -> String? = remember(viewModel) {
        val loader: suspend (String) -> String? = { id -> viewModel.loadFullMessageText(id) }
        loader
    }

    // #795: a tap on an @mention in a group opens that person's sheet (message, call, info),
    // the same sheet a tap on a sender's name opens, like WhatsApp. While picking messages the
    // tap stays a pick, and your own mention opens nothing; then it returns false.
    val mentionTapNow: (String) -> Boolean = { mentionJid ->
        val picking = actionMenuTarget != null || selectedMessages.isNotEmpty()
        if (picking || chat?.isGroup != true || isChannel) {
            false
        } else {
            val info = ParticipantDisplayResolver.resolve(
                rawJidOrText = mentionJid,
                ownJid = bridgeStatus.ownJid,
                ownLid = bridgeStatus.ownLid,
                participantMeta = participantMeta,
                chatsByJid = chatsByJid,
                contactsByJid = contactsByJid,
                senderPushByJid = senderPushByJid,
                lidToPn = WaRealtimeService.persistedLidToPn,
                prefixPushWithTilde = false
            )
            val isSelf = info.isSelf || StealthMatrixManager.isSelfChatJid(mentionJid, bridgeStatus.ownJid)
            if (!isSelf) {
                participantPopupTarget = ParticipantPopupTarget(
                    jid = info.canonicalJid.ifBlank { mentionJid },
                    name = info.primary.removePrefix("~ ").trim().ifBlank { mentionJid.substringBefore("@") },
                    avatarPath = info.avatarPath?.takeIf { it.isNotBlank() },
                    phoneDisplay = info.secondaryPhone,
                    altJid = info.altJid
                )
            }
            !isSelf
        }
    }
    val latestMentionTap = rememberUpdatedState(mentionTapNow)
    // Stable, so providing it never redraws the whole message list; it always runs the latest one.
    val openMentionedPerson: (String) -> Boolean = remember { { jid -> latestMentionTap.value(jid) } }

    var selectTextTarget by remember(chatJid) { mutableStateOf<ChatMessage?>(null) }
    selectTextTarget?.let { target ->
        val selectableText = target.body.ifBlank { target.audioTranscript.orEmpty() }
        com.wa.beastclient.ui.components.SelectMessageTextSheet(
            text = selectableText,
            onCopyAll = {
                clipboard.setText(AnnotatedString(selectableText))
                Toast.makeText(context, appString(R.string.chat_message_copied), Toast.LENGTH_SHORT).show()
                selectTextTarget = null
            },
            onDismiss = { selectTextTarget = null }
        )
    }

    var pendingTranscribeSetupTarget by remember(chatJid) { mutableStateOf<ChatMessage?>(null) }
    val requestTranscribeVoiceNote: (ChatMessage) -> Unit = { target ->
        val transcriptState = com.wa.beastclient.data.media.VoiceTranscriptionManager.state.value
        if (!transcriptState.isModelDownloaded) {
            pendingTranscribeSetupTarget = target
        } else {
            val path = target.localMediaPath
            val fileReady = !path.isNullOrBlank() && File(path).let { it.exists() && it.length() > 0L }
            if (fileReady) {
                com.wa.beastclient.data.media.VoiceTranscriptionManager.transcribeMessage(
                    context = context,
                    messageId = target.id,
                    localMediaPath = path
                )
            } else {
                Toast.makeText(
                    context,
                    appString(R.string.voice_note_bubble_downloading_voice_message),
                    Toast.LENGTH_SHORT
                ).show()
                viewModel.requestMediaDownload(target, userInitiated = true)
            }
        }
    }
    pendingTranscribeSetupTarget?.let { pendingTarget ->
        com.wa.beastclient.ui.components.VoiceTranscriptSetupDialog(
            onDismiss = { pendingTranscribeSetupTarget = null },
            onSetupReady = {
                val path = pendingTarget.localMediaPath
                val fileReady = !path.isNullOrBlank() && File(path).let { it.exists() && it.length() > 0L }
                if (fileReady) {
                    com.wa.beastclient.data.media.VoiceTranscriptionManager.transcribeMessage(
                        context = context,
                        messageId = pendingTarget.id,
                        localMediaPath = path
                    )
                } else {
                    viewModel.requestMediaDownload(pendingTarget, userInitiated = true)
                }
                pendingTranscribeSetupTarget = null
            }
        )
    }

    val triggerSingleMessageAction: (ChatMessage, Boolean, SelectionBarAction) -> Unit = { selectedMsg, isSelectedDoc, action ->
        showSelectionOverflow = false
        when (action) {
            SelectionBarAction.REPLY -> {
                startReplyTo(selectedMsg)
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.FORWARD -> {
                val upper = selectedMsg.msgType.uppercase()
                val localReady = upper == "TEXT" || selectedMsg.localMediaPath
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::File)
                    ?.let { it.exists() && it.length() > 0L } == true
                if (localReady) {
                    forwardTarget = selectedMsg
                } else {
                    Toast.makeText(context, appString(R.string.chat_downloading_media_before_forwarding), Toast.LENGTH_SHORT).show()
                    viewModel.requestMediaDownload(selectedMsg, userInitiated = true)
                }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.PIN_UNPIN -> {
                actionMenuTarget = null
                showMoreReactionEmojis = false
                if (selectedMsg.isPinned) {
                    viewModel.unpinMessage(chatJid, selectedMsg)
                } else {
                    pinDurationDialogTarget = selectedMsg
                }
            }
            SelectionBarAction.EDIT -> {
                withWholeMessage(selectedMsg) { editMessageDialogTarget = it }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.COPY -> {
                withWholeMessage(selectedMsg) { whole ->
                    val copyText = whole.body.ifBlank { whole.audioTranscript.orEmpty() }
                    clipboard.setText(AnnotatedString(copyText))
                    Toast.makeText(context, appString(R.string.chat_message_copied), Toast.LENGTH_SHORT).show()
                }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.TRANSCRIBE -> {
                requestTranscribeVoiceNote(selectedMsg)
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.SAVE_MEDIA -> {
                val mediaPath = selectedMsg.localMediaPath
                if (!mediaPath.isNullOrBlank()) {
                    val targetFile = File(mediaPath)
                    val exportName = if (isSelectedDoc) {
                        buildDocumentExportFileName(selectedMsg, targetFile)
                    } else {
                        "WA_${selectedMsg.msgType}_${selectedMsg.id}.${targetFile.extension.ifBlank { "bin" }}"
                    }
                    val exportMime = if (isSelectedDoc) {
                        resolveDocumentMimeType(selectedMsg, targetFile)
                    } else {
                        selectedMsg.mimeType
                    }
                    viewModel.exportMediaToGallery(mediaPath, exportName, exportMime)
                }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.MESSAGE_INFO -> {
                withWholeMessage(selectedMsg) { groupReceiptsTarget = it }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.EDIT_HISTORY -> {
                withWholeMessage(selectedMsg) { editHistoryTarget = it }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.OPEN_DOCUMENT -> {
                val mediaPath = selectedMsg.localMediaPath
                if (!mediaPath.isNullOrBlank()) {
                    val docFile = File(mediaPath)
                    if (docFile.exists()) {
                        openDocumentNatively(context, selectedMsg, docFile) { pdfFile ->
                            pdfViewerTarget = pdfFile to resolveDocumentDisplayName(
                                selectedMsg,
                                resolveDocumentMimeType(selectedMsg, pdfFile),
                                pdfFile
                            )
                        }
                    } else {
                        viewModel.requestMediaDownload(selectedMsg, userInitiated = true)
                    }
                }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.SELECT_TEXT -> {
                withWholeMessage(selectedMsg) { selectTextTarget = it }
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.MARK_READ_UP_TO -> {
                viewModel.markReadUpToExplicitly(selectedMsg)
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
            SelectionBarAction.DELETE -> {
                deleteConfirmTarget = selectedMsg
                actionMenuTarget = null
                showMoreReactionEmojis = false
            }
        }
    }

    val iconForSingleAction: (SelectionBarAction) -> androidx.compose.ui.graphics.vector.ImageVector = { action ->
        when (action) {
            SelectionBarAction.REPLY -> Icons.AutoMirrored.Rounded.Reply
            SelectionBarAction.FORWARD -> Icons.AutoMirrored.Rounded.Forward
            SelectionBarAction.PIN_UNPIN -> Icons.Rounded.PushPin
            SelectionBarAction.EDIT -> Icons.Rounded.Edit
            SelectionBarAction.COPY -> Icons.Rounded.ContentCopy
            SelectionBarAction.TRANSCRIBE -> Icons.Rounded.Subtitles
            SelectionBarAction.SAVE_MEDIA -> Icons.Rounded.Download
            SelectionBarAction.MESSAGE_INFO -> Icons.Rounded.Info
            SelectionBarAction.EDIT_HISTORY -> Icons.Rounded.History
            SelectionBarAction.OPEN_DOCUMENT -> Icons.Rounded.Description
            SelectionBarAction.SELECT_TEXT -> Icons.Rounded.TextFields
            SelectionBarAction.MARK_READ_UP_TO -> Icons.Rounded.DoneAll
            SelectionBarAction.DELETE -> Icons.Rounded.Delete
        }
    }

    val labelForSingleAction: (ChatMessage, Boolean, SelectionBarAction) -> String = { selectedMsg, isSelectedDoc, action ->
        when (action) {
            SelectionBarAction.REPLY -> appString(R.string.ui_full_screen_media_viewer_reply)
            SelectionBarAction.FORWARD -> appString(R.string.chat_forward)
            SelectionBarAction.PIN_UNPIN -> if (selectedMsg.isPinned) {
                context.getString(R.string.unpin_message)
            } else {
                context.getString(R.string.pin_message)
            }
            SelectionBarAction.EDIT -> appString(R.string.scheduled_messages_edit)
            SelectionBarAction.COPY -> appString(R.string.ui_git_hub_copy)
            SelectionBarAction.TRANSCRIBE -> appString(R.string.voice_transcript_action)
            SelectionBarAction.SAVE_MEDIA -> if (isSelectedDoc) {
                context.getString(R.string.chat_doc_save_downloads)
            } else {
                appString(R.string.ui_media_vault_save_to_gallery)
            }
            SelectionBarAction.MESSAGE_INFO -> appString(R.string.ui_message_info_message_info)
            SelectionBarAction.EDIT_HISTORY -> appString(R.string.chat_edit_history)
            SelectionBarAction.OPEN_DOCUMENT -> context.getString(R.string.chat_doc_open_with)
            SelectionBarAction.SELECT_TEXT -> appString(R.string.chat_select_text)
            SelectionBarAction.MARK_READ_UP_TO -> appString(R.string.chat_mark_read_up_to_here)
            SelectionBarAction.DELETE -> appString(R.string.chat_peek_delete)
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.wa.beastclient.ui.theme.LocalWuppChatTextDirection provides chatTextDirection
    ) {
    Scaffold(
        containerColor = colors.chatCanvas,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            val topMotion = MaterialTheme.motionScheme
            val floatingBars = barsFloat(wallpaperBackdropState, stealthConfig)
            val statusColor = headerStatusColor(colors, onGlass = floatingBars)
            val activeColor = headerStatusColor(colors, onGlass = floatingBars, active = true)
            Column {
                // Determine which top-bar state we're in:
                // 0 = normal, 1 = single-message action, 2 = multi-select
                val topBarState = when {
                    selectedMessages.isNotEmpty() -> 2
                    actionMenuTarget != null -> 1
                    else -> 0
                }
                AnimatedContent(
                    targetState = topBarState,
                    transitionSpec = {
                        (fadeIn(topMotion.fastEffectsSpec()) + slideInVertically(topMotion.fastSpatialSpec()) { -it / 4 }) togetherWith
                            (fadeOut(topMotion.fastEffectsSpec()) + slideOutVertically(topMotion.fastSpatialSpec()) { -it / 4 }) using
                            // The header's blur and the buttons' shadows reach past its bounds.
                            SizeTransform(clip = false)
                    },
                    contentKey = { it },
                    label = "chat_topbar_transition"
                ) { barState ->
                    when (barState) {
                    2 -> {
                        // Multi-select bar: back on its own glass, the actions share another.
                        val selCount = selectedMessages.size
                        WuppGlassTopBar(
                            backdropState = wallpaperBackdropState,
                            classicMode = stealthConfig.classicFlatLook,
                            showBottomDivider = false,
                            floating = floatingBars,
                            height = 56.dp,
                            leading = {
                                WuppGlassBackButton(
                                    onClick = { selectedMessages = emptyMap() },
                                    contentDescription = appString(R.string.chat_clear_selection),
                                    backdropState = wallpaperBackdropState,
                                    classicMode = stealthConfig.classicFlatLook
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = appString(R.string.chat_selected, selCount),
                                    fontSize = WuppTextSize.TitleLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.textPrimary
                                )
                            },
                            trailing = {
                                val msgs = selectedMessages.values.toList()
                                val hasText = msgs.any { it.body.isNotBlank() }
                                val canFwd = msgs.all { com.wa.beastclient.core.service.WaRealtimeService.isForwardableMessageType(it) }
                                WuppGlassCapsule(
                                    backdropState = wallpaperBackdropState,
                                    classicMode = stealthConfig.classicFlatLook
                                ) {
                                    if (hasText) {
                                        GlassCapsuleAction(
                                            onClick = {
                                                withWholeMessages(msgs) { whole ->
                                                    val text = whole.sortedBy { it.timestamp }
                                                        .joinToString("\n") { it.body }
                                                    clipboard.setText(AnnotatedString(text))
                                                    Toast.makeText(context, if (whole.size == 1) appString(R.string.chat_one_message_copied) else appString(R.string.chat_messages_copied, whole.size), Toast.LENGTH_SHORT).show()
                                                }
                                                selectedMessages = emptyMap()
                                            },
                                            contentDescription = appString(R.string.ui_git_hub_copy),
                                            imageVector = Icons.Rounded.ContentCopy,
                                            iconSize = 21.dp
                                        )
                                    }
                                    if (canFwd) {
                                        GlassCapsuleAction(
                                            onClick = {
                                                forwardTargets = msgs.sortedBy { it.timestamp }
                                                selectedMessages = emptyMap()
                                            },
                                            contentDescription = appString(R.string.chat_forward),
                                            imageVector = Icons.AutoMirrored.Rounded.Forward
                                        )
                                    }
                                    GlassCapsuleAction(
                                        onClick = {
                                            deleteConfirmTargets = msgs.sortedBy { it.timestamp }
                                            selectedMessages = emptyMap()
                                        },
                                        contentDescription = appString(R.string.chat_peek_delete),
                                        imageVector = Icons.Rounded.Delete,
                                        tint = colors.antiDeleteRed
                                    )
                                }
                            }
                        )
                    }
                    1 -> {
                    WuppGlassTopBar(
                        backdropState = wallpaperBackdropState,
                        classicMode = stealthConfig.classicFlatLook,
                        showBottomDivider = false,
                        floating = floatingBars,
                        height = 56.dp,
                        leading = {
                            WuppGlassBackButton(
                                onClick = {
                                    actionMenuTarget = null
                                    showMoreReactionEmojis = false
                                    showSelectionOverflow = false
                                },
                                contentDescription = appString(R.string.chat_clear_selection),
                                backdropState = wallpaperBackdropState,
                                classicMode = stealthConfig.classicFlatLook
                            )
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
                    0 -> {
                    WuppGlassTopBar(
                        backdropState = wallpaperBackdropState,
                        classicMode = stealthConfig.classicFlatLook,
                        showBottomDivider = false,
                        floating = floatingBars,
                        height = 56.dp,
                        leading = {
                            WuppGlassBackButton(
                                onClick = onBack,
                                contentDescription = appString(R.string.full_screen_status_viewer_back),
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                iconSize = 28.dp,
                                badge = when {
                                    unreadChatsCount > 99 -> "99+"
                                    unreadChatsCount > 0 -> unreadChatsCount.toString()
                                    else -> ""
                                },
                                backdropState = wallpaperBackdropState,
                                classicMode = stealthConfig.classicFlatLook
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(
                                    start = 4.dp,
                                    // Clear of the glass on the right: three buttons, two in a
                                    // channel, one for bots.
                                    end = when {
                                        isChannel -> 88.dp
                                        isBotChat -> 52.dp
                                        else -> 125.dp
                                    }
                                )
                            ) {
                                Box(
                                    modifier = Modifier.clickable {
                                        if (stealthConfig.hidesDpsIn(chatJid)) {
                                            Toast.makeText(
                                                context,
                                                appString(R.string.chat_profile_pictures_hidden_in_privacy_mode),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            showProfilePhotoLightbox = true
                                        }
                                    }
                                ) {
                                    ContactAvatar(
                                        jid = chatJid,
                                        avatarPath = if (stealthConfig.hidesDpsIn(chatJid)) null else chat?.avatarPath,
                                        isGroup = chat?.isGroup == true,
                                        size = 38.dp,
                                        initialChar = if (stealthConfig.hidesDpsIn(chatJid) || stealthConfig.hidesNamesIn(chatJid)) {
                                            null
                                        } else {
                                            extractAvatarInitialChar(chat?.name.orEmpty())
                                        },
                                        hideAvatar = stealthConfig.hidesDpsIn(chatJid)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clickable { onOpenContactInfo(chatJid) }
                                ) {
                                    val isSelfChat = remember(chatJid, bridgeStatus.ownJid) {
                                        StealthMatrixManager.isSelfChatJid(chatJid, bridgeStatus.ownJid)
                                    }
                                    val displayChatTitle = remember(
                                        chat?.name,
                                        chat?.isGroup,
                                        chatJid,
                                        isSelfChat,
                                        isChannel,
                                        chatsByJid,
                                        contactsByJid,
                                        lidToPnMap,
                                        stealthConfig.hidesNamesIn(chatJid)
                                    ) {
                                        val base = ParticipantDisplayResolver.resolveDisplayName(
                                            jid = chatJid,
                                            explicitName = chat?.name.orEmpty(),
                                            chatsByJid = chatsByJid,
                                            contactsByJid = contactsByJid,
                                            lidToPn = lidToPnMap,
                                            isGroup = chat?.isGroup == true
                                        )
                                        val rawTitle = if (isSelfChat && !base.contains("(You)", ignoreCase = true)) "$base (You)" else base
                                        StealthMatrixManager.maskChatTitleIfHidden(
                                            rawTitle = rawTitle,
                                            isGroup = chat?.isGroup == true,
                                            isChannel = isChannel,
                                            hideNames = stealthConfig.hidesNamesIn(chatJid)
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = displayChatTitle,
                                            color = colors.textPrimary,
                                            fontSize = WuppTextSize.Title,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        // Same small verified mark as on Home (Wupp's own Material icon).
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
                                    val effectiveAbout = remember(chat?.aboutText, contact?.aboutText) {
                                        chat?.aboutText?.takeIf { it.isNotBlank() } ?: contact?.aboutText.orEmpty()
                                    }
                                    // Only this group's own members. participantMeta is a cache shared by every chat
                                    // you open, so listing all of it showed people from other groups and from
                                    // private chats you had visited.
                                    // Built off the UI thread: big groups have hundreds of members, and this
                                    // re-runs whenever any chat or name changes. The old text stays shown meanwhile.
                                    val headerIsGroup = chat?.isGroup == true
                                    val headerHidesNames = stealthConfig.hidesNamesIn(chatJid)
                                    val buildGroupMembersSubtitle: () -> String = {
                                        val members = groupMembers
                                            .map { ParticipantDisplayResolver.stripDevice(it) }
                                            .filter { it.isNotBlank() }
                                            .distinct()
                                        // Index members' alternate ids once instead of scanning participantMeta per member.
                                        val metaByAlt = HashMap<String, ResolvedParticipantUi>()
                                        participantMeta.values.forEach { m ->
                                            if (m.altJid.isNotEmpty()) metaByAlt.putIfAbsent(m.altJid, m)
                                        }
                                        fun metaFor(jid: String): ResolvedParticipantUi? =
                                            participantMeta[jid] ?: metaByAlt[jid]
                                        fun isSelfMember(jid: String): Boolean {
                                            val meta = metaFor(jid)
                                            return meta?.isSelf == true ||
                                                ParticipantDisplayResolver.isSelfParticipant(
                                                    rawJid = jid,
                                                    altJid = meta?.altJid.orEmpty(),
                                                    ownJid = bridgeStatus.ownJid,
                                                    ownLid = bridgeStatus.ownLid,
                                                    lidToPn = WaRealtimeService.persistedLidToPn
                                                )
                                        }
                                        if (!headerIsGroup || isChannel || members.isEmpty()) {
                                            ""
                                        } else if (headerHidesNames) {
                                            appString(R.string.chat_participants, members.size)
                                        } else {
                                            val others = members
                                                .asSequence()
                                                .filter { !isSelfMember(it) }
                                                .map { jid ->
                                                    val p = metaFor(jid)
                                                    resolveSenderDisplayInfo(
                                                        rawJidOrText = jid,
                                                        explicitName = p?.let { it.savedName.ifBlank { it.pushName } }.orEmpty(),
                                                        isSelf = false,
                                                        participantMeta = participantMeta,
                                                        chatsByJid = chatsByJid,
                                                        contactsByJid = contactsByJid,
                                                        lidToPn = lidToPnMap,
                                                        senderPushByJid = senderPushByJid
                                                    ).primary.trim()
                                                }
                                                // Full names, one per member: two people can share a first
                                                // name or even a whole name, so names are never merged. The
                                                // header scrolls, so every member is listed.
                                                // Like WhatsApp: saved contacts first, then unsaved people
                                                // by their WhatsApp name ("~ Name"), then bare numbers.
                                                .filter { it.isNotBlank() && !it.startsWith("~ User") }
                                                .sortedWith(
                                                    compareBy<String>(
                                                        { name ->
                                                            when {
                                                                name.startsWith("~") -> 1
                                                                name.startsWith("+") -> 2
                                                                else -> 0
                                                            }
                                                        },
                                                        { it.lowercase(Locale.getDefault()) }
                                                    )
                                                )
                                                .toList()
                                            val hasSelf = members.any { isSelfMember(it) }
                                            val allNames = if (hasSelf) others + appString(R.string.ui_call_you) else others
                                            allNames.joinToString(", ")
                                        }
                                    }
                                    // Last built line for this group, so reopening it shows the names at once.
                                    val groupMembersSubtitle by produceState(
                                        initialValue = remember(chatJid) { GroupSubtitleCache.get(chatJid).orEmpty() },
                                        headerIsGroup,
                                        headerHidesNames,
                                        isChannel,
                                        groupMembers,
                                        participantMeta,
                                        chatsByJid,
                                        contactsByJid,
                                        lidToPnMap,
                                        senderPushByJid,
                                        bridgeStatus.ownJid,
                                        bridgeStatus.ownLid
                                    ) {
                                        val built = withContext(Dispatchers.Default) { buildGroupMembersSubtitle() }
                                        // Don't swap a known line for a blank one while members are still loading.
                                        if (built.isNotBlank() || value.isBlank()) value = built
                                        if (built.isNotBlank()) GroupSubtitleCache.put(chatJid, built)
                                    }
                                    // Groups and channels always have a second line. Keep its space from the
                                    // first frame so the name doesn't sit centred and then jump up.
                                    val reserveSubtitleLine = isChannel || chatJid.endsWith("@g.us")
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val livePresence = presenceState.value
                                        val presence = livePresence.typing
                                        val lastSeen = livePresence.lastSeenOr(chat?.lastSeen ?: 0L)
                                        if (presence.isNotBlank()) {
                                            TypingDots(
                                                color = activeColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = typingStatusLabel(presence, typingSenderNameState.value),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = WuppTextSize.BodySmall,
                                                color = activeColor
                                            )
                                        } else {
                                            val sub = when {
                                                isChannel -> appString(R.string.chat_public_channel)
                                                chat?.isGroup == true && groupMembersSubtitle.isNotBlank() -> groupMembersSubtitle
                                                livePresence.isOnline -> stringResource(R.string.chat_status_online)
                                                // #789: WhatsApp only sends online / last seen to people who show as
                                                // online themselves, so with Ghost Mode on nothing ever arrives. Say
                                                // why instead of an old last seen or a blank line.
                                                showsGhostLastSeenHint(
                                                    ghostModeOn = stealthConfig.ghostPresence,
                                                    chatJid = chatJid,
                                                    ownJid = bridgeStatus.ownJid
                                                ) -> stringResource(R.string.chat_last_seen_hidden_ghost)
                                                lastSeen > 0L -> appString(
                                                    R.string.chat_last_seen,
                                                    formatLastSeenWhen(lastSeen, includeSeconds = showSeconds, use24Hour = use24Hour)
                                                )
                                                effectiveAbout.isNotBlank() -> effectiveAbout
                                                else -> ""
                                            }
                                            if (sub.isBlank() && reserveSubtitleLine) {
                                                Text(
                                                    text = " ",
                                                    fontSize = WuppTextSize.BodySmall,
                                                    maxLines = 1
                                                )
                                            } else if (sub.isNotBlank()) {
                                                // Too long for the space next to the call buttons (e.g. "last seen
                                                // today at 9:12 AM"): scroll sideways like WhatsApp instead of
                                                // cutting it off, and keep going (the default stops after 3 passes)
                                                // with a pause between passes. Short text that fits doesn't move.
                                                // Soft edges only when it really scrolls, so short text isn't faded.
                                                var subBoxWidthPx by remember { mutableIntStateOf(0) }
                                                var subTextWidthPx by remember { mutableIntStateOf(0) }
                                                val subScrolls = subBoxWidthPx > 0 && subTextWidthPx > subBoxWidthPx
                                                Text(
                                                    text = sub,
                                                    fontSize = WuppTextSize.BodySmall,
                                                    color = if (livePresence.isOnline && !isChannel && chat?.isGroup != true) activeColor else statusColor,
                                                    maxLines = 1,
                                                    onTextLayout = { subTextWidthPx = it.size.width },
                                                    modifier = Modifier
                                                        .onSizeChanged { subBoxWidthPx = it.width }
                                                        .marqueeEdgeFade(enabled = subScrolls)
                                                        .basicMarquee(
                                                            iterations = Int.MAX_VALUE,
                                                            initialDelayMillis = 1_200,
                                                            repeatDelayMillis = 2_000,
                                                            // The default gap is a third of the space, which read as a blank hole.
                                                            spacing = androidx.compose.foundation.MarqueeSpacing(28.dp)
                                                        )
                                                )
                                            }
                                        }
                                    }
                                    if (stealthConfig.alwaysShowContactBio &&
                                        !stealthConfig.hidesNamesIn(chatJid) &&
                                        effectiveAbout.isNotBlank() &&
                                        !isChannel &&
                                        !chatJid.endsWith("@g.us") &&
                                        presenceState.value.let { it.isOnline || it.lastSeenOr(chat?.lastSeen ?: 0L) > 0L || it.typing.isNotBlank() }
                                    ) {
                                        Text(
                                            text = effectiveAbout,
                                            fontSize = WuppTextSize.Caption,
                                            color = statusColor.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        },
                        trailing = {
                            WuppGlassCapsule(
                                backdropState = wallpaperBackdropState,
                                classicMode = stealthConfig.classicFlatLook
                            ) {
                                if (isChannel) {
                                    val isMuted = chat?.isMuted == true
                                    GlassCapsuleAction(
                                        onClick = { viewModel.toggleChannelMute(chatJid, isMuted) },
                                        contentDescription = if (isMuted) appString(R.string.chat_unmute_channel) else appString(R.string.chat_mute_channel),
                                        imageVector = if (isMuted) Icons.Rounded.NotificationsOff else Icons.Rounded.Notifications
                                    )
                                } else if (!isBotChat) {
                                    // Bots like Meta AI can't take WhatsApp calls, so no call buttons.
                                    GlassCapsuleAction(
                                        onClick = { initiateCall(true) },
                                        contentDescription = appString(R.string.chat_video_call),
                                        imageVector = Icons.Rounded.Videocam,
                                        iconSize = 24.dp
                                    )
                                    GlassCapsuleAction(
                                        onClick = { initiateCall(false) },
                                        contentDescription = appString(R.string.chat_voice_call),
                                        imageVector = Icons.Rounded.Call
                                    )
                                }
                                Box {
                                    GlassCapsuleAction(
                                        onClick = { showOverflow = true },
                                        contentDescription = appString(R.string.full_screen_status_viewer_more),
                                        imageVector = Icons.Rounded.MoreVert
                                    )
                                    WuppGlassMenu(
                                        expanded = showOverflow,
                                        onDismissRequest = { showOverflow = false },
                                        backdropState = wallpaperBackdropState,
                                        classicMode = stealthConfig.classicFlatLook
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_chat_quick_controls_privacy)) },
                                            leadingIcon = { Icon(Icons.Rounded.Shield, null) },
                                            onClick = {
                                                showOverflow = false
                                                showGhostOverrideSheet = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_chat_view_contact_info)) },
                                            leadingIcon = { Icon(Icons.Rounded.Person, null) },
                                            onClick = {
                                                showOverflow = false
                                                onOpenContactInfo(chatJid)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_home_appearance_search)) },
                                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                            onClick = {
                                                showOverflow = false
                                                showSearchInChat = !showSearchInChat
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.chat_peek_mark_read)) },
                                            leadingIcon = { Icon(Icons.Rounded.Visibility, null) },
                                            onClick = {
                                                showOverflow = false
                                                viewModel.markChatReadExplicitly(chatJid)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (chat?.isPinned == true) stringResource(R.string.chat_action_unpin)
                                                    else stringResource(R.string.chat_action_pin)
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Rounded.PushPin, null) },
                                            onClick = {
                                                showOverflow = false
                                                chat?.let { viewModel.togglePinChat(it) }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (chat?.isMuted == true) stringResource(R.string.chat_action_unmute)
                                                    else stringResource(R.string.chat_action_mute)
                                                )
                                            },
                                            leadingIcon = { Icon(if (chat?.isMuted == true) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff, null) },
                                            onClick = {
                                                showOverflow = false
                                                viewModel.muteChats(listOf(chatJid), chat?.isMuted != true)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (chat?.isFavorite == true) appString(R.string.chat_peek_remove_favorite) else appString(R.string.chat_peek_add_favorite)) },
                                            leadingIcon = { Icon(if (chat?.isFavorite == true) Icons.Rounded.Star else Icons.Rounded.StarBorder, null) },
                                            onClick = {
                                                showOverflow = false
                                                chat?.let { viewModel.toggleFavoriteChat(it) }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_chat_chat_wallpaper)) },
                                            leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                            onClick = {
                                                showOverflow = false
                                                showWallpaperDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_chat_scheduled_messages)) },
                                            leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                                            onClick = {
                                                showOverflow = false
                                                showScheduledSheet = true
                                            }
                                        )
                                        val privacyModeBothActive = stealthConfig.hidesNamesIn(chatJid) &&
                                            stealthConfig.hidesDpsIn(chatJid)
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (privacyModeBothActive) appString(R.string.chat_show_names_amp_dps)
                                                    else appString(R.string.chat_hide_names_amp_dps)
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    if (privacyModeBothActive) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                                    null
                                                )
                                            },
                                            onClick = {
                                                showOverflow = false
                                                val next = !privacyModeBothActive
                                                // Only this chat (#388). If the global switch is what hides
                                                // them, showing them here turns that switch off.
                                                viewModel.setChatHideNamesAndDps(chatJid, next)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                    } // end 0 ->
                } // end when(barState)
                } // end AnimatedContent

                AnimatedVisibility(visible = showSearchInChat && actionMenuTarget == null) {
                    var inChatMatchIndex by remember(inChatMatches) { mutableStateOf(0) }
                    LaunchedEffect(inChatMatches, inChatMatchIndex) {
                        inChatMatches.getOrNull(inChatMatchIndex)?.let { match ->
                            jumpToQuotedMessage(match.id)
                        }
                    }
                    WuppGlassPanel(
                        backdropState = wallpaperBackdropState,
                        classicMode = stealthConfig.classicFlatLook,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            OutlinedTextField(
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                value = inChatQuery,
                                onValueChange = { inChatQuery = it },
                                placeholder = { Text(stringResource(R.string.ui_chat_search_messages_or_voice_transcripts)) },
                                singleLine = true,
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (inChatMatches.isNotEmpty()) {
                                            IconButton(
                                                enabled = inChatMatchIndex < inChatMatches.lastIndex,
                                                onClick = {
                                                    if (inChatMatchIndex < inChatMatches.lastIndex) {
                                                        inChatMatchIndex += 1
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Rounded.KeyboardArrowUp, appString(R.string.chat_older_match))
                                            }
                                            IconButton(
                                                enabled = inChatMatchIndex > 0,
                                                onClick = {
                                                    if (inChatMatchIndex > 0) {
                                                        inChatMatchIndex -= 1
                                                    }
                                                }
                                            ) {
                                                Icon(Icons.Rounded.KeyboardArrowDown, appString(R.string.chat_newer_match))
                                            }
                                        }
                                        IconButton(onClick = { showSearchInChat = false; inChatQuery = "" }) {
                                            Icon(Icons.Rounded.Close, appString(R.string.common_close))
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (inChatMatches.isNotEmpty()) {
                                val currentMatch = inChatMatches.getOrElse(inChatMatchIndex) { inChatMatches.first() }
                                val snippet = currentMatch.body.ifBlank { currentMatch.audioTranscript.orEmpty() }
                                Text(
                                    text = "${inChatMatchIndex + 1} / ${inChatMatches.size} · \"$snippet\"",
                                    fontSize = WuppTextSize.Label,
                                    color = colors.accentGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                                )
                            } else if (inChatQuery.trim().length >= 2) {
                                Text(
                                    text = stringResource(R.string.ui_chat_no_matches_found),
                                    fontSize = WuppTextSize.Label,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = pinnedMessages.isNotEmpty() && actionMenuTarget == null,
                    enter = fadeIn(topMotion.fastEffectsSpec()) + expandVertically(topMotion.fastSpatialSpec()),
                    exit = fadeOut(topMotion.fastEffectsSpec()) + shrinkVertically(topMotion.fastSpatialSpec())
                ) {
                    PinnedMessageBanner(
                        pinnedMessages = pinnedMessages,
                        colors = colors,
                        backdropState = wallpaperBackdropState,
                        classicMode = stealthConfig.classicFlatLook,
                        onMessageClick = { targetMsg ->
                            jumpToQuotedMessage(targetMsg.id)
                        },
                        onUnpinClick = { targetMsg ->
                            viewModel.unpinMessage(chatJid, targetMsg)
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        val topBarInsetDp = innerPadding.calculateTopPadding()
        val floatingBars = barsFloat(wallpaperBackdropState, stealthConfig)
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (!stealthConfig.classicFlatLook) {
                            Modifier.wuppBackdropSource(wallpaperBackdropState)
                        } else {
                            Modifier
                        }
                    )
            ) {
                DoodleBackground(
                    wallpaperUriOverride = effectiveWallpaper.uri,
                    wallpaperDimOverride = effectiveWallpaper.dim,
                    showDoodleOverride = effectiveWallpaper.showDoodle,
                    wallpaperScaleOverride = effectiveWallpaper.scale,
                    wallpaperOffsetXOverride = effectiveWallpaper.offsetXFraction,
                    wallpaperOffsetYOverride = effectiveWallpaper.offsetYFraction,
                    backdropState = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (actionMenuTarget != null && selectedMessages.isEmpty()) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    actionMenuTarget = null
                                    showMoreReactionEmojis = false
                                    showSelectionOverflow = false
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    CompositionLocalProvider(
                        LocalReadMore provides readMore,
                        com.wa.beastclient.ui.components.LocalFullMessageText provides fullMessageTextLoader,
                        com.wa.beastclient.ui.components.LocalMessageMentionTap provides openMentionedPerson
                    ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .imePadding()
                            .navigationBarsPadding()
                            .then(
                                if (floatingBars) {
                                    // ChatGlassEdges blurs what runs on under the bars.
                                    Modifier
                                } else {
                                    // No blur: messages stop at the header's bottom edge and the
                                    // message bar's top edge, so they never run behind the text.
                                    Modifier.scrollEdgeFade(
                                        topEdge = { topBarInsetDp },
                                        bottomEdge = { bottomOverlayInsetDp },
                                        softEdges = !stealthConfig.classicFlatLook && !com.wa.beastclient.ui.theme.LocalWuppSmoothMode.current
                                    )
                                }
                            )
                            .keepPlaceOnReload(reloadPlaceKeeper)
                            .drawReadingShift(readingKeeper),
                        reverseLayout = true,
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            // Clear of the fade, so the first message never starts half see-through.
                            top = topBarInsetDp + if (floatingBars) HeaderFadeBelow else 18.dp,
                            bottom = bottomOverlayInsetDp + 8.dp
                        )
                    ) {
                    items(
                        count = pagedItems.itemCount,
                        // Keyset pages never repeat a message (Part A3.5), so the id is the key.
                        key = { index -> pagedItems.peek(index)?.id ?: "paged_slot_$index" },
                        contentType = { index -> messageRowContentType(pagedItems.peek(index)) }
                    ) { index ->
                        val pagedMsg = pagedItems[index] ?: return@items
                        // Meta AI types its answer as a run of edits; that isn't an "Edited"
                        // message. Answers saved before this fix still carry the flag.
                        val msg = if (isBotChat && pagedMsg.isEdited && !pagedMsg.isFromMe) {
                            pagedMsg.copy(isEdited = false)
                        } else {
                            pagedMsg
                        }
                        if (isHiddenPlaceholderMessage(msg) || isAnnouncementReply(msg)) {
                            return@items
                        }
                        // Photos and videos sent together: the newest one draws the whole album,
                        // the others draw nothing.
                        val albumRun = MediaAlbum.runAt(
                            index = index,
                            count = pagedItems.itemCount,
                            peek = { pagedItems.peek(it) },
                            skip = { isHiddenPlaceholderMessage(it) || isAnnouncementReply(it) }
                        )
                        if (albumRun != null && albumRun.newestIndex != index) {
                            return@items
                        }
                        val albumItems = albumRun?.items.orEmpty()
                        // Remember: reverseLayout=true -> index + 1 is visually ABOVE index
                        // (for an album, above its oldest item).
                        var nextVisibleIdx = (albumRun?.oldestIndex ?: index) + 1
                        var above: ChatMessage? = null
                        // True when the message above isn't loaded yet. Then we can't tell the day,
                        // so no date pill is drawn (it used to show a wrong extra one mid-day).
                        var aboveNotLoaded = false
                        while (nextVisibleIdx < pagedItems.itemCount) {
                            val candidate = pagedItems.peek(nextVisibleIdx)
                            if (candidate == null) {
                                aboveNotLoaded = true
                                break
                            }
                            if (!isHiddenPlaceholderMessage(candidate) && !isAnnouncementReply(candidate)) {
                                above = candidate
                                break
                            }
                            nextVisibleIdx++
                        }
                        val showDateHeader = !aboveNotLoaded &&
                            (above == null || !isSameCalendarDay(msg.timestamp, above.timestamp))
                        val msgSenderKey = msg.senderJid.takeIf {
                            it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, msg.chatJid)
                        } ?: msg.senderName.trim()
                        val aboveSenderKey = above?.let { a ->
                            a.senderJid.takeIf {
                                it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, a.chatJid)
                            } ?: a.senderName.trim()
                        }.orEmpty()
                        val isFirstInCluster = above == null ||
                            showDateHeader ||
                            above.isFromMe != msg.isFromMe ||
                            (msgSenderKey.isBlank() && aboveSenderKey.isNotBlank()) ||
                            aboveSenderKey != msgSenderKey
                        var prevVisibleIdx = index - 1
                        var below: ChatMessage? = null
                        while (prevVisibleIdx >= 0) {
                            val candidate = pagedItems.peek(prevVisibleIdx)
                            if (candidate != null && !isHiddenPlaceholderMessage(candidate) && !isAnnouncementReply(candidate)) {
                                below = candidate
                                break
                            }
                            prevVisibleIdx--
                        }
                        val belowSenderKey = below?.let { b ->
                            b.senderJid.takeIf {
                                it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, b.chatJid)
                            } ?: b.senderName.trim()
                        }.orEmpty()
                        val isLastInCluster = below == null ||
                            !isSameCalendarDay(msg.timestamp, below.timestamp) ||
                            below.msgType == "SYSTEM" ||
                            below.isFromMe != msg.isFromMe ||
                            (msgSenderKey.isBlank() && belowSenderKey.isNotBlank()) ||
                            belowSenderKey != msgSenderKey
                        val isSelected = actionMenuTarget?.id == msg.id || selectedMessages.containsKey(msg.id) ||
                            albumItems.any { selectedMessages.containsKey(it.id) }
                        val isHighlighted = highlightedMessageId == msg.id
                        val rowBgColor by animateColorAsState(
                            targetValue = when {
                                isHighlighted -> colors.brightGreen.copy(alpha = 0.24f)
                                isSelected -> colors.brightGreen.copy(alpha = 0.16f)
                                else -> Color.Transparent
                            },
                            animationSpec = WuppMotion.fade(WuppMotion.LONG_MS),
                            label = "msg_row_highlight_bg"
                        )
                        // Someone else's message not read yet owes a read receipt. It goes out once
                        // the row has been on screen a moment with the app in front (Part A5).
                        val owedReadReceipts = albumItems.ifEmpty { listOf(msg) }.filter {
                            needsReadReceipt(it.isFromMe, it.id, it.deliveryStatus, it.msgType)
                        }

                        Column(
                            modifier = Modifier
                                .reportRowHeight(readingKeeper, msg.id, index)
                                .then(
                                    if (owedReadReceipts.isEmpty()) Modifier
                                    else Modifier.onVisibilityChanged(
                                        minDurationMs = READ_RECEIPT_MIN_VISIBLE_MS,
                                        minFractionVisible = READ_RECEIPT_MIN_VISIBLE_FRACTION
                                    ) { visible ->
                                        if (visible) {
                                            owedReadReceipts.forEach {
                                                ReadReceiptBatcher.onMessageSeen(context, chatJid, it.id, it.senderJid)
                                            }
                                        }
                                    }
                                )
                                // Lists animate placement only: no per-item fade-ins while scrolling (Part C2.7).
                                .then(
                                    if (chatReducedMotion) Modifier
                                    else Modifier.animateItem(
                                        fadeInSpec = null,
                                        placementSpec = WuppMotion.springLayout(IntOffset.VisibilityThreshold),
                                        fadeOutSpec = null
                                    )
                                )
                                .fillMaxWidth()
                                // Read while drawing, so the highlight fade only redraws the row.
                                .drawBehind { drawRect(rowBgColor) }
                        ) {
                            if (showDateHeader && msg.timestamp > 0L) {
                                DateHeaderPill(timestamp = msg.timestamp)
                            }
                            val unreadDividerForMsg = chatUnreadDivider?.takeIf { it.firstUnreadMessageId == msg.id }
                            if (unreadDividerForMsg != null) {
                                UnreadMessagesDividerPill(unreadCount = unreadDividerForMsg.unreadCount)
                            }
                            Spacer(modifier = Modifier.height(if (isFirstInCluster || showDateHeader || unreadDividerForMsg != null) 5.dp else 1.5.dp))

                            if (msg.msgType == "SYSTEM") {
                                SystemNoticePill(text = msg.body)
                            } else {
                                val channelDisplayName = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
                                val isGroupChat = chat?.isGroup == true && !isChannel
                                val senderMeta = participantMeta[msg.senderJid]
                                val altJid = senderMeta?.altJid.orEmpty()
                                val senderAvatarPath = senderMeta?.avatarPath?.takeIf { it.isNotBlank() }
                                    ?: chatsByJid[msg.senderJid]?.avatarPath?.takeIf { it.isNotBlank() }
                                    ?: altJid.takeIf { it.isNotBlank() }?.let { chatsByJid[it]?.avatarPath?.takeIf { p -> p.isNotBlank() } }
                                    ?: if (!isGroupChat && !msg.isFromMe) chat?.avatarPath?.takeIf { it.isNotBlank() } else null
                                val senderDisplay = resolveSenderDisplayInfo(
                                    rawJidOrText = msg.senderJid,
                                    explicitName = msg.senderName,
                                    isSelf = msg.isFromMe || senderMeta?.isSelf == true,
                                    participantMeta = participantMeta,
                                    chatsByJid = chatsByJid,
                                    contactsByJid = contactsByJid,
                                    lidToPn = lidToPnMap,
                                    senderPushByJid = senderPushByJid,
                                    isGroupAnnounceLocked = isGroupComposerBlocked
                                )
                                val quotedDisplay = if (!msg.quotedId.isNullOrBlank()) {
                                    resolveQuotedBannerSender(
                                        msg = msg,
                                        isChannel = isChannel,
                                        channelDisplayName = channelDisplayName,
                                        loadedMessagesById = loadedMessagesById,
                                        quotedMsgMeta = quotedMsgMeta,
                                        participantMeta = participantMeta,
                                        chatsByJid = chatsByJid,
                                        contactsByJid = contactsByJid,
                                        lidToPn = lidToPnMap,
                                        senderPushByJid = senderPushByJid
                                    )
                                } else null
                                val quotedEntity = msg.quotedId?.let { loadedMessagesById[it] }
                                val quotedMentionsCsv = quotedEntity?.mentionsCsv.orEmpty()
                                val quotedMediaPath = quotedEntity?.localMediaPath
                                val quotedMsgType = quotedEntity?.msgType
                                val quotedIsViewOnce = quotedEntity?.isViewOnce == true
                                val quotedDurationSec = quotedEntity?.durationSec ?: 0
                                val isVoiceOrMediaMsg = msg.msgType == "PTT" || msg.msgType == "AUDIO" ||
                                    msg.msgType == "IMAGE" || msg.msgType == "VIDEO" || msg.msgType == "GIF"
                                val showSenderForRow = isFirstInCluster || (
                                    isGroupChat &&
                                        !msg.isFromMe &&
                                        isVoiceOrMediaMsg &&
                                        above.msgType != msg.msgType
                                    )
                                val mentionDisplayResolver: ((String) -> String?)? =
                                    if (isGroupChat) {
                                        { mentionJid: String ->
                                            val cleanMention = mentionJid.trim()
                                            if (cleanMention.endsWith("@g.us", ignoreCase = true)) {
                                                "everyone"
                                            } else {
                                                val bareDigits = cleanMention.substringBefore("@").substringBefore(":")
                                                val directMeta = participantMeta[cleanMention]
                                                    ?: participantMeta["$bareDigits@s.whatsapp.net"]
                                                    ?: participantMeta["$bareDigits@lid"]
                                                    ?: participantMeta.values.firstOrNull { meta ->
                                                        meta.altJid.substringBefore("@").substringBefore(":") == bareDigits
                                                    }
                                                val isSelfMention = directMeta?.isSelf == true ||
                                                    ParticipantDisplayResolver.isSelfParticipant(
                                                        rawJid = cleanMention,
                                                        altJid = directMeta?.altJid.orEmpty(),
                                                        ownJid = bridgeStatus.ownJid,
                                                        ownLid = bridgeStatus.ownLid,
                                                        lidToPn = WaRealtimeService.persistedLidToPn
                                                    ) ||
                                                    StealthMatrixManager.isSelfChatJid(cleanMention, bridgeStatus.ownJid) ||
                                                    (directMeta?.altJid?.let {
                                                        StealthMatrixManager.isSelfChatJid(it, bridgeStatus.ownJid)
                                                    } == true)
                                                if (isSelfMention) {
                                                    com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
                                                } else {
                                                    val effectiveJid = directMeta?.jid ?: cleanMention
                                                    val resolvedInfo = ParticipantDisplayResolver.resolve(
                                                        rawJidOrText = effectiveJid,
                                                        explicitName = "",
                                                        isSelf = false,
                                                        ownJid = bridgeStatus.ownJid,
                                                        ownLid = bridgeStatus.ownLid,
                                                        participantMeta = participantMeta,
                                                        chatsByJid = chatsByJid,
                                                        contactsByJid = contactsByJid,
                                                        senderPushByJid = senderPushByJid,
                                                        lidToPn = WaRealtimeService.persistedLidToPn,
                                                        prefixPushWithTilde = false
                                                    )
                                                    val candidate = resolvedInfo.primary.removePrefix("~ ").trim()
                                                    val resolved = candidate.takeIf {
                                                        it.isNotBlank() &&
                                                            !it.startsWith("User ·") &&
                                                            it != bareDigits &&
                                                            !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it)
                                                    } ?: chatsByJid[cleanMention]?.name?.takeIf {
                                                        it.isNotBlank() && it != bareDigits
                                                    } ?: senderPushByJid[cleanMention]?.takeIf {
                                                        it.isNotBlank() && it != bareDigits
                                                    }
                                                    resolved
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    }
                                val pollVoterName: (com.wa.beastclient.data.db.PollVoteEntity) -> String = { vote ->
                                    if (vote.voter == com.wa.beastclient.data.db.PollVoteEntity.ME) {
                                        appString(R.string.ui_call_you)
                                    } else {
                                        mentionDisplayResolver?.invoke(vote.voterJid)
                                            ?: (if (!isGroupChat) chat?.name?.takeIf { it.isNotBlank() } else null)
                                            ?: vote.voterJid.substringBefore("@")
                                    }
                                }
                                val onPollVote: ((List<String>) -> Unit)? = if (isChannel) null else { picked ->
                                    viewModel.votePoll(msg.id, picked)
                                }
                                val isAdminSender = (isGroupChat && isGroupAnnounceLocked && !msg.isFromMe) ||
                                    senderDisplay.keyForColor == "admin"
                                val clickAvatar: () -> Unit = {
                                    if (isGroupChat && !msg.isFromMe) {
                                        val cleanName = senderDisplay.primary.removePrefix("~ ").trim()
                                            .ifBlank { msg.senderJid.substringBefore("@") }
                                        val resolvedAltJid = altJid.takeIf { it.isNotBlank() }
                                            ?: senderDisplay.secondaryPhone.takeIf { it.isNotBlank() }
                                        participantPopupTarget = ParticipantPopupTarget(
                                            jid = msg.senderJid,
                                            name = cleanName,
                                            avatarPath = senderAvatarPath,
                                            phoneDisplay = senderDisplay.secondaryPhone,
                                            altJid = resolvedAltJid.orEmpty(),
                                            isAdmin = isAdminSender
                                        )
                                    } else {
                                        participantAvatarTarget = Triple(
                                            msg.senderJid,
                                            senderDisplay.primary,
                                            senderAvatarPath
                                        )
                                    }
                                }
                                val badgeText = remember(msg.reactionSummary, chatReactionCounts[msg.id]) {
                                    formatReactionBadgeSummary(
                                        legacySummary = msg.reactionSummary,
                                        counts = chatReactionCounts[msg.id].orEmpty()
                                    )
                                }
                                val handleOpenDocument: () -> Unit = {
                                    val docFile = msg.localMediaPath?.takeIf { it.isNotBlank() }?.let(::File)
                                    if (docFile != null && docFile.exists() && docFile.length() > 0L) {
                                        openDocumentNatively(context, msg, docFile) { pdfFile ->
                                            pdfViewerTarget = pdfFile to resolveDocumentDisplayName(
                                                msg,
                                                resolveDocumentMimeType(msg, pdfFile),
                                                pdfFile
                                            )
                                        }
                                    } else {
                                        viewModel.requestMediaDownload(msg, userInitiated = true)
                                    }
                                }
                                val handleSaveDocument: () -> Unit = {
                                    val docFile = msg.localMediaPath?.takeIf { it.isNotBlank() }?.let(::File)
                                    if (docFile != null && docFile.exists() && docFile.length() > 0L) {
                                        viewModel.exportMediaToGallery(
                                            localPath = docFile.absolutePath,
                                            displayName = buildDocumentExportFileName(msg, docFile),
                                            mimeType = resolveDocumentMimeType(msg, docFile)
                                        )
                                    } else {
                                        viewModel.requestMediaDownload(msg, userInitiated = true)
                                    }
                                }
                                val isInSelectionMode = actionMenuTarget != null || selectedMessages.isNotEmpty()
                                val isMsgSelected = actionMenuTarget?.id == msg.id || selectedMessages.containsKey(msg.id) ||
                                    albumItems.any { selectedMessages.containsKey(it.id) }
                                val reportBubbleBounds: (androidx.compose.ui.geometry.Rect, androidx.compose.ui.graphics.Shape) -> Unit = { rect, bubbleShape ->
                                    messageShapesById[msg.id] = bubbleShape
                                    messageBoundsInRoot[msg.id] = rect
                                }
                                val handleQuickForward: (() -> Unit)? = when {
                                    albumItems.isNotEmpty() -> if (albumItems.all { hasLocalMediaFile(it) }) {
                                        { forwardTargets = albumItems }
                                    } else null
                                    com.wa.beastclient.core.service.WaRealtimeService.isForwardableMessageType(msg) -> {
                                        { forwardTarget = msg }
                                    }
                                    else -> null
                                }
                                if (isChannel || isGroupComposerBlocked) {
                                    MessageBubbleRow(
                                        msg = msg,
                                        isGroup = isGroupChat,
                                        isChannel = isChannel,
                                        channelDisplayName = channelDisplayName,
                                        showTail = if (isChannel) false else tailRowFor(isFirstInCluster, isLastInCluster) && stealthConfig.bubbleTails,
                                        tailOnTop = stealthConfig.bubbleTailOnTop,
                                        isFirstInCluster = isFirstInCluster,
                                        isLastInCluster = isLastInCluster,
                                        showSenderHeader = if (isChannel) false else showSenderForRow,
                                        isSenderAdmin = isGroupChat && isGroupAnnounceLocked && !msg.isFromMe,
                                        senderDisplay = senderDisplay,
                                        senderAvatarPath = senderAvatarPath,
                                        ownAvatarJid = ownAvatarJid,
                                        ownAvatarPath = ownAvatarPath,
                                        quotedDisplay = quotedDisplay,
                                        quotedMentionsCsv = quotedMentionsCsv,
                                        quotedMediaPath = quotedMediaPath,
                                        quotedMsgType = quotedMsgType,
                                        quotedIsViewOnce = quotedIsViewOnce,
                                        quotedDurationSec = quotedDurationSec,
                                        mentionDisplayResolver = mentionDisplayResolver,
                                        onClickSenderAvatar = clickAvatar,
                                        ghostPlayedActive = playedReceiptsBlocked(effectivePrivacy?.sendPlayedReceipts),
                                        isDownloadingMedia = downloadingMediaIds.contains(msg.id),
                                        mediaDownloadError = failedMediaIds[msg.id],
                                        isSelectionMode = isInSelectionMode,
                                        isSelected = isMsgSelected,
                                        onToggleSelect = { toggleMessageSelection(msg) },
                                        onBubbleBoundsChanged = reportBubbleBounds,
                                        onQuickForward = handleQuickForward,
                                        onClickReaction = { reactionDetailsTarget = msg },
                                        reactionBadgeText = badgeText,
                                        onClickEditBadge = { withWholeMessage(msg) { editHistoryTarget = it } },
                                        onClickQuoted = jumpToQuotedMessage,
                                        onManualSendPlayedReceipt = { viewModel.markAudioPlayedExplicitly(msg) },
                                        onAutoRequestDownload = { viewModel.requestMediaDownload(msg, userInitiated = false) },
                                        onRequestDownload = { viewModel.requestMediaDownload(msg, userInitiated = true) },
                                        onPromptViewOnceDownload = { pendingViewOnceSheetTarget = msg },
                                        onOpenMedia = {
                                            mediaLightboxTarget = msg
                                        },
                                        onOpenSticker = { activeStickerActionMsg = msg },
                                        onOpenDocument = handleOpenDocument,
                                        onSaveDocument = handleSaveDocument,
                                        onCallBackMessage = { isVideoCall -> callBackConfirmIsVideo = isVideoCall },
                                        onLongClickCallMessage = {
                                            if (isInSelectionMode) toggleMessageSelection(msg)
                                            else callMessageActionTarget = msg
                                        },
                                        onLongPress = { toggleMessageSelection(msg) },
                                        onNavigateToChat = onNavigateToChat,
                                        hideContactNames = stealthConfig.hidesNamesIn(chatJid),
                                        hideProfilePictures = stealthConfig.hidesDpsIn(chatJid),
                                        pollVoterName = pollVoterName,
                                        onPollVote = onPollVote,
                                        album = albumItems,
                                        isAlbumItemDownloading = { id -> downloadingMediaIds.contains(id) },
                                        onOpenAlbumItem = { item -> mediaLightboxTarget = item },
                                        onDownloadAlbumItem = { item, user -> viewModel.requestMediaDownload(item, userInitiated = user) },
                                        onOpenAlbum = { albumPageIds = albumItems.map { it.id } },
                                        onLongPressAlbum = { toggleAlbumSelection(albumItems) },
                                        onRequestTranscribe = { requestTranscribeVoiceNote(msg) },
                                        onCancelUpload = { viewModel.cancelUpload(msg.id) },
                                        onRetryUpload = { viewModel.retryUnsentMessage(msg.id) },
                                        onCancelAlbumItemUpload = { item -> viewModel.cancelUpload(item.id) },
                                        onRetryAlbumItemUpload = { item -> viewModel.retryUnsentMessage(item.id) }
                                    )
                                } else {
                                    SwipeToReplyBox(onReply = { startReplyTo(msg) }) {
                                        MessageBubbleRow(
                                            msg = msg,
                                            isGroup = chat?.isGroup == true,
                                            isChannel = false,
                                            channelDisplayName = channelDisplayName,
                                            showTail = tailRowFor(isFirstInCluster, isLastInCluster) && stealthConfig.bubbleTails,
                                            tailOnTop = stealthConfig.bubbleTailOnTop,
                                            isFirstInCluster = isFirstInCluster,
                                            isLastInCluster = isLastInCluster,
                                            showSenderHeader = showSenderForRow,
                                            senderDisplay = senderDisplay,
                                            senderAvatarPath = senderAvatarPath,
                                            ownAvatarJid = ownAvatarJid,
                                            ownAvatarPath = ownAvatarPath,
                                            quotedDisplay = quotedDisplay,
                                            quotedMentionsCsv = quotedMentionsCsv,
                                            quotedMediaPath = quotedMediaPath,
                                            quotedMsgType = quotedMsgType,
                                            quotedIsViewOnce = quotedIsViewOnce,
                                            quotedDurationSec = quotedDurationSec,
                                            mentionDisplayResolver = mentionDisplayResolver,
                                            onClickSenderAvatar = clickAvatar,
                                            ghostPlayedActive = playedReceiptsBlocked(effectivePrivacy?.sendPlayedReceipts),
                                            isDownloadingMedia = downloadingMediaIds.contains(msg.id),
                                            mediaDownloadError = failedMediaIds[msg.id],
                                            isSelectionMode = isInSelectionMode,
                                            isSelected = isMsgSelected,
                                            onToggleSelect = { toggleMessageSelection(msg) },
                                            onBubbleBoundsChanged = reportBubbleBounds,
                                            onQuickForward = handleQuickForward,
                                            onClickReaction = { reactionDetailsTarget = msg },
                                            reactionBadgeText = badgeText,
                                            onClickEditBadge = { withWholeMessage(msg) { editHistoryTarget = it } },
                                            onClickQuoted = jumpToQuotedMessage,
                                            onManualSendPlayedReceipt = { viewModel.markAudioPlayedExplicitly(msg) },
                                            onAutoRequestDownload = { viewModel.requestMediaDownload(msg, userInitiated = false) },
                                            onRequestDownload = { viewModel.requestMediaDownload(msg, userInitiated = true) },
                                            onPromptViewOnceDownload = { pendingViewOnceSheetTarget = msg },
                                            onOpenMedia = {
                                                mediaLightboxTarget = msg
                                            },
                                            onOpenSticker = { activeStickerActionMsg = msg },
                                            onOpenDocument = handleOpenDocument,
                                            onSaveDocument = handleSaveDocument,
                                            onCallBackMessage = { isVideoCall -> callBackConfirmIsVideo = isVideoCall },
                                            onLongClickCallMessage = {
                                                if (isInSelectionMode) toggleMessageSelection(msg)
                                                else callMessageActionTarget = msg
                                            },
                                            onLongPress = { toggleMessageSelection(msg) },
                                            onNavigateToChat = onNavigateToChat,
                                            hideContactNames = stealthConfig.hidesNamesIn(chatJid),
                                            hideProfilePictures = stealthConfig.hidesDpsIn(chatJid),
                                            pollVoterName = pollVoterName,
                                            onPollVote = onPollVote,
                                            album = albumItems,
                                            isAlbumItemDownloading = { id -> downloadingMediaIds.contains(id) },
                                            onOpenAlbumItem = { item -> mediaLightboxTarget = item },
                                            onDownloadAlbumItem = { item, user -> viewModel.requestMediaDownload(item, userInitiated = user) },
                                            onOpenAlbum = { albumPageIds = albumItems.map { it.id } },
                                            onLongPressAlbum = { toggleAlbumSelection(albumItems) },
                                            onRequestTranscribe = { requestTranscribeVoiceNote(msg) },
                                            onCancelUpload = { viewModel.cancelUpload(msg.id) },
                                            onRetryUpload = { viewModel.retryUnsentMessage(msg.id) },
                                            onCancelAlbumItemUpload = { item -> viewModel.cancelUpload(item.id) },
                                            onRetryAlbumItemUpload = { item -> viewModel.retryUnsentMessage(item.id) }
                                        )
                                    }
                                }
                                // Turned down several times while connected: one tap sends it again.
                                if (msg.isFromMe && msg.deliveryStatus == OutboxStatus.FAILED) {
                                    NotSentRetryPill(onClick = { viewModel.retryUnsentMessage(msg.id) })
                                } else if (
                                    msg.isFromMe &&
                                    msg.deliveryStatus == OutboxStatus.PENDING &&
                                    (bridgeStatus.connectionState != "CONNECTED" || stealthConfig.offlineMode)
                                ) {
                                    WaitingForConnectionPill()
                                }
                                // Member replies to a community announcement fold under it (#395).
                                val threadReplies = announcementReplies[msg.id].orEmpty()
                                if (threadReplies.isNotEmpty()) {
                                    AnnouncementRepliesPill(
                                        replies = threadReplies,
                                        alignEnd = msg.isFromMe,
                                        // Line up with the bubble, past the sender avatar column.
                                        startInset = if (!msg.isFromMe && chat?.isGroup == true) 34.dp else 0.dp,
                                        onClick = { announcementThreadTarget = msg }
                                    )
                                }
                            }
                            // Three dots under the newest message while they type.
                            if (index == 0 && !isChannel) {
                                TypingBubble(
                                    kind = typingKindState.value,
                                    senderName = typingSenderNameState.value
                                )
                            }
                        }
                    }
                    // Top of the chat: ask the phone for older messages (#428).
                    if (!isChannel && pagedItems.itemCount > 0 &&
                        pagedItems.loadState.append.endOfPaginationReached
                    ) {
                        item(key = "load_older_messages", contentType = "load_older") {
                            LoadOlderMessagesRow(chatJid, userScrolled = userScrolledChat)
                        }
                    }
                }
                    }
                }
                }

                if (floatingBars) {
                    ChatGlassEdges(
                        backdropState = wallpaperBackdropState,
                        headerHeight = topBarInsetDp,
                        barHeight = if (composerOnlyPx > 0) bottomOverlayInsetDp else 0.dp
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .navigationBarsPadding()
                ) {
                    Spacer(modifier = Modifier.height(topBarInsetDp))
                    ActiveCallFloatingBar()
                    // Error 463 Ban Guard Warning Banner on genuinely unsaved zero-history chats (non-blocking)
                    if (coldStartWarningActive) {
                        val warnAmber = Color(0xFFFFB020)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(warnAmber.copy(alpha = 0.14f))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Warning, null, tint = warnAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ui_chat_unsaved_number_0_prior_messages),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Label,
                                lineHeight = 16.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { coldStartConfirmed = true }
                            ) {
                                Text(
                                    text = stringResource(R.string.ui_calling_setup_allow),
                                    color = warnAmber,
                                    fontSize = WuppTextSize.Label,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val showScrollToBottom by remember(listState, pagedItems) {
                        derivedStateOf {
                            isFarFromNewestMessages(
                                firstIndex = listState.firstVisibleItemIndex,
                                firstOffset = listState.firstVisibleItemScrollOffset,
                                viewportHeight = listState.layoutInfo.viewportSize.height
                            ) || (
                                // After a jump back in time the newest messages aren't loaded yet.
                                pagedItems.itemCount > 0 &&
                                    pagedItems.loadState.refresh is LoadState.NotLoading &&
                                    !pagedItems.loadState.prepend.endOfPaginationReached
                                )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                overlayOriginInRoot = coords.positionInRoot()
                                overlaySizePx = coords.size
                            }
                    ) {
                    // Floating date: while scrolling, the day of the topmost message stays visible
                    // at the top and fades out shortly after the list stops.
                    val topVisibleTimestamp by remember(listState, pagedItems) {
                        derivedStateOf {
                            val top = listState.layoutInfo.visibleItemsInfo.maxByOrNull { it.index }
                            // The "load older" row sits past the last message; use the message under it.
                            val idx = top?.index?.coerceAtMost(pagedItems.itemCount - 1) ?: -1
                            if (idx < 0) 0L else pagedItems.peek(idx)?.timestamp ?: 0L
                        }
                    }
                    var showFloatingDate by remember { mutableStateOf(false) }
                    LaunchedEffect(listState.isScrollInProgress) {
                        if (listState.isScrollInProgress) {
                            showFloatingDate = true
                        } else {
                            delay(1200)
                            showFloatingDate = false
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFloatingDate && topVisibleTimestamp > 0L && actionMenuTarget == null,
                        // Fades out slower than it came in on purpose: it leaves on its own once
                        // scrolling stops, so a soft exit reads calmer than a quick one.
                        enter = fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS)),
                        exit = fadeOut(WuppMotion.fade(WuppMotion.LONG_MS)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            // Clear of the header, past the edge where messages fade out.
                            .padding(top = 10.dp)
                    ) {
                        DateHeaderPill(timestamp = topVisibleTimestamp)
                    }

                // Bubble-Anchored Emoji Reaction Pill + Floating Liquid Glass Context Menu Column
                var lastReactionTarget by remember { mutableStateOf<ChatMessage?>(null) }
                LaunchedEffect(actionMenuTarget) {
                    if (actionMenuTarget != null) {
                        lastReactionTarget = actionMenuTarget
                    } else {
                        showReactionEmojiInput = false
                    }
                }
                val reactionMotion = MaterialTheme.motionScheme
                androidx.compose.animation.AnimatedVisibility(
                    visible = actionMenuTarget != null && selectedMessages.isEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(reactionMotion.fastEffectsSpec()),
                    exit = fadeOut(reactionMotion.fastEffectsSpec())
                ) {
                    val target = actionMenuTarget ?: lastReactionTarget
                    var pillSizePx by remember(target?.id) { mutableStateOf(IntSize.Zero) }
                    var reactionRowWidthPx by remember(target?.id) { mutableIntStateOf(0) }
                    var menuSizePx by remember(target?.id) { mutableStateOf(IntSize.Zero) }

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Dim the chat so the menu reads clearly over busy messages, but keep the
                        // long-pressed message bright. Only draws: taps and scrolls still pass
                        // through, so more messages can be selected directly.
                        val scrimHoleRadiusPx = with(overlayDensity) { 18.dp.toPx() }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .popupFocusScrim(
                                    color = Color.Black.copy(alpha = resolvePopupScrimAlpha(colors.isDark)),
                                    holeCornerRadiusPx = scrimHoleRadiusPx,
                                    holeShape = { target?.let { messageShapesById[it.id] } }
                                ) {
                                    target?.let { messageBoundsInRoot[it.id] }
                                        ?.translate(-overlayOriginInRoot.x, -overlayOriginInRoot.y)
                                }
                        )

                        if (target != null) {
                            val overlayW = overlaySizePx.width
                            val overlayH = overlaySizePx.height
                            val marginPx = with(overlayDensity) { 12.dp.roundToPx() }
                            val gapPx = with(overlayDensity) { 8.dp.roundToPx() }
                            val topSafePx = with(overlayDensity) { 6.dp.roundToPx() }
                            val bottomSafePx = with(overlayDensity) { 10.dp.roundToPx() }

                            val bubbleRect = messageBoundsInRoot[target.id]
                            val bTop = if (bubbleRect != null && overlayH > 0) {
                                (bubbleRect.top - overlayOriginInRoot.y).toInt()
                            } else {
                                (overlayH * 0.28f).toInt()
                            }
                            val bBottom = if (bubbleRect != null && overlayH > 0) {
                                (bubbleRect.bottom - overlayOriginInRoot.y).toInt()
                            } else {
                                (overlayH * 0.42f).toInt()
                            }
                            val bLeft = if (bubbleRect != null && overlayW > 0) {
                                (bubbleRect.left - overlayOriginInRoot.x).toInt()
                            } else {
                                marginPx
                            }
                            val bRight = if (bubbleRect != null && overlayW > 0) {
                                (bubbleRect.right - overlayOriginInRoot.x).toInt()
                            } else {
                                (overlayW - marginPx).coerceAtLeast(marginPx)
                            }

                            val estPillW = if (pillSizePx.width > 0) pillSizePx.width else with(overlayDensity) { 332.dp.roundToPx() }
                            val estPillH = if (pillSizePx.height > 0) pillSizePx.height else with(overlayDensity) { 54.dp.roundToPx() }
                            val estMenuW = if (menuSizePx.width > 0) menuSizePx.width else with(overlayDensity) { 196.dp.roundToPx() }
                            val estMenuH = if (menuSizePx.height > 0) menuSizePx.height else with(overlayDensity) { 356.dp.roundToPx() }

                            // Reaction bar and menu are placed together so they never overlap.
                            val placement = placeMessageMenu(
                                overlayH = overlayH,
                                bubbleTop = bTop,
                                bubbleBottom = bBottom,
                                pillH = estPillH,
                                menuH = if (showMoreReactionEmojis) 0 else estMenuH,
                                gap = gapPx,
                                topSafe = topSafePx,
                                bottomSafe = bottomSafePx
                            )
                            val pillY = placement.pillY
                            val menuY = placement.menuY

                            val isOutgoingTarget = target.isFromMe && !isChannel
                            val maxPillX = (overlayW - marginPx - estPillW).coerceAtLeast(marginPx)
                            val pillX = if (isOutgoingTarget) {
                                (bRight - estPillW).coerceIn(marginPx, maxPillX)
                            } else {
                                bLeft.coerceIn(marginPx, maxPillX)
                            }
                            val maxMenuX = (overlayW - marginPx - estMenuW).coerceAtLeast(marginPx)
                            val menuX = if (isOutgoingTarget) {
                                (bRight - estMenuW).coerceIn(marginPx, maxMenuX)
                            } else {
                                bLeft.coerceIn(marginPx, maxMenuX)
                            }

                            // Blur is only real when the backdrop is live: Smooth mode (on by itself on
                            // lower-end phones) turns it off on any Android version (#485).
                            val hasLiveGlass = !stealthConfig.classicFlatLook && wallpaperBackdropState.live
                            val popupGlassTint = if (colors.isDark) Color(0xFF2B2E33) else Color(0xFFF8FAFC)
                            val popupGlassAlpha = resolvePopupGlassAlpha(colors.isDark, liveBlur = hasLiveGlass)

                            // 1. Anchored Floating Frosted Emoji Reaction Pill
                            val reactionOrigin = TransformOrigin(
                                pivotFractionX = if (isOutgoingTarget) 0.85f else 0.15f,
                                pivotFractionY = if (pillY < bTop) 1f else 0f
                            )
                            Column(
                                horizontalAlignment = if (isOutgoingTarget) Alignment.End else Alignment.Start,
                                modifier = Modifier
                                    .offset { IntOffset(pillX, pillY) }
                                    .onSizeChanged { pillSizePx = it }
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {}
                                    .animateEnterExit(
                                        enter = WuppMotion.growFromOriginEnter(
                                            transformOrigin = reactionOrigin,
                                            durationMs = WuppMotion.MEDIUM_MS,
                                            reducedMotion = chatReducedMotion
                                        ),
                                        exit = WuppMotion.shrinkToOriginExit(
                                            transformOrigin = reactionOrigin,
                                            enterMs = WuppMotion.MEDIUM_MS,
                                            reducedMotion = chatReducedMotion
                                        )
                                    )
                            ) {
                                WuppGlassContainer(
                                    shape = CircleShape,
                                    colors = colors,
                                    elevation = 14.dp,
                                    backdropState = wallpaperBackdropState,
                                    blurRadius = 16.dp,
                                    refractionHeight = 10.dp,
                                    refractionAmount = 18.dp,
                                    chromaticAberration = false,
                                    surfaceTintOverride = popupGlassTint,
                                    surfaceAlphaOverride = popupGlassAlpha,
                                    rimAlpha = glassRimAlpha(colors.isDark),
                                    classicMode = stealthConfig.classicFlatLook,
                                    modifier = Modifier.onSizeChanged { reactionRowWidthPx = it.width }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .border(
                                                width = 0.55.dp,
                                                color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f),
                                                shape = CircleShape
                                            )
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        val activeReactions = stealthConfig.quickReactionEmojis.ifEmpty {
                                            StealthMatrixManager.DEFAULT_QUICK_REACTIONS
                                        }
                                        val myReaction by remember(target.id) {
                                            viewModel.observeMyReaction(target.id)
                                        }.collectAsStateWithLifecycle(initialValue = null)
                                        activeReactions.forEach { emoji ->
                                            val isCurrent = myReaction == emoji
                                            val emojiInteraction = remember(emoji) { MutableInteractionSource() }
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .expressivePressScale(emojiInteraction, pressedScale = 0.80f)
                                                    .clip(CircleShape)
                                                    .background(if (isCurrent) colors.brightGreen.copy(alpha = 0.24f) else Color.Transparent)
                                                    .clickable(
                                                        interactionSource = emojiInteraction,
                                                        indication = null
                                                    ) {
                                                        runWithOutboundGuard {
                                                            viewModel.sendReaction(chatJid, target, emoji)
                                                        }
                                                        actionMenuTarget = null
                                                        showMoreReactionEmojis = false
                                                        showSelectionOverflow = false
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(text = emoji, fontSize = WuppTextSize.Display)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(2.dp))
                                        val moreInteraction = remember { MutableInteractionSource() }
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .expressivePressScale(moreInteraction, pressedScale = 0.84f)
                                                .clip(CircleShape)
                                                .background(
                                                    if (colors.isDark) Color.White.copy(alpha = 0.34f)
                                                    else Color.Black.copy(alpha = 0.14f)
                                                )
                                                .clickable(
                                                    interactionSource = moreInteraction,
                                                    indication = null
                                                ) { showMoreReactionEmojis = !showMoreReactionEmojis },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (showMoreReactionEmojis) Icons.Rounded.Close else Icons.Rounded.Add,
                                                contentDescription = appString(R.string.chat_more_reactions),
                                                tint = if (colors.isDark) Color(0xFF14171A) else colors.textPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                val moreReactionsOrigin = TransformOrigin(
                                    pivotFractionX = if (isOutgoingTarget) 0.85f else 0.15f,
                                    pivotFractionY = 0f
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = showMoreReactionEmojis,
                                    enter = WuppMotion.growFromOriginEnter(
                                        transformOrigin = moreReactionsOrigin,
                                        durationMs = WuppMotion.MEDIUM_MS,
                                        reducedMotion = chatReducedMotion
                                    ),
                                    exit = WuppMotion.shrinkToOriginExit(
                                        transformOrigin = moreReactionsOrigin,
                                        enterMs = WuppMotion.MEDIUM_MS,
                                        reducedMotion = chatReducedMotion
                                    )
                                ) {
                                    // Compact grid, as wide as the reaction bar above it. The last cell opens
                                    // "react with any emoji", so every row is full and nothing sits empty.
                                    val panelWidth = with(overlayDensity) {
                                        maxOf(reactionRowWidthPx.toDp(), REACTION_PANEL_MIN_WIDTH)
                                    }
                                    val panelShape = RoundedCornerShape(WuppRadius.XLarge)
                                    WuppGlassContainer(
                                        shape = panelShape,
                                        colors = colors,
                                        elevation = 14.dp,
                                        backdropState = wallpaperBackdropState,
                                        blurRadius = 16.dp,
                                        refractionHeight = 10.dp,
                                        refractionAmount = 18.dp,
                                        surfaceTintOverride = popupGlassTint,
                                        surfaceAlphaOverride = resolvePopupGlassAlpha(colors.isDark, liveBlur = hasLiveGlass, dense = true),
                                        rimAlpha = glassRimAlpha(colors.isDark),
                                        classicMode = stealthConfig.classicFlatLook,
                                        modifier = Modifier
                                            .padding(top = 6.dp)
                                            .width(panelWidth)
                                    ) {
                                        // #456: emojis you added come first; long-press one to take it off.
                                        val savedReactionEmojis = stealthConfig.savedReactionEmojis
                                        val gridRows = remember(savedReactionEmojis) {
                                            (savedReactionEmojis + EXTRA_REACTION_EMOJIS.filter { it !in savedReactionEmojis } + "")
                                                .chunked(REACTION_PANEL_COLUMNS)
                                        }
                                        Column(
                                            modifier = Modifier
                                                .border(
                                                    width = 0.55.dp,
                                                    color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f),
                                                    shape = panelShape
                                                )
                                                .heightIn(max = 172.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            gridRows.forEach { rowEmojis ->
                                                Row(modifier = Modifier.fillMaxWidth()) {
                                                    rowEmojis.forEach { emoji ->
                                                        val cellInteraction = remember(emoji) { MutableInteractionSource() }
                                                        val isAnyEmojiCell = emoji.isEmpty()
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(38.dp)
                                                                .expressivePressScale(cellInteraction, pressedScale = 0.80f)
                                                                .clip(CircleShape)
                                                                .combinedClickable(
                                                                    interactionSource = cellInteraction,
                                                                    indication = null,
                                                                    onLongClick = if (emoji in savedReactionEmojis) {
                                                                        { viewModel.removeSavedReactionEmoji(emoji) }
                                                                    } else {
                                                                        null
                                                                    }
                                                                ) {
                                                                    if (isAnyEmojiCell) {
                                                                        showReactionEmojiInput = true
                                                                    } else {
                                                                        runWithOutboundGuard {
                                                                            viewModel.sendReaction(chatJid, target, emoji)
                                                                        }
                                                                        actionMenuTarget = null
                                                                        showMoreReactionEmojis = false
                                                                        showSelectionOverflow = false
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            if (isAnyEmojiCell) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(30.dp)
                                                                        .clip(CircleShape)
                                                                        .background(
                                                                            if (colors.isDark) Color.White.copy(alpha = 0.14f)
                                                                            else Color.Black.copy(alpha = 0.08f)
                                                                        ),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Rounded.Add,
                                                                        contentDescription = appString(R.string.reaction_quick_add_react_with_any_emoji),
                                                                        tint = if (colors.isDark) Color(0xFFF3F5F7) else colors.textPrimary,
                                                                        modifier = Modifier.size(18.dp)
                                                                    )
                                                                }
                                                            } else {
                                                                Text(text = emoji, fontSize = WuppTextSize.Headline)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (showReactionEmojiInput) {
                                ReactionQuickAddDialog(
                                    onPick = { emoji ->
                                        runWithOutboundGuard {
                                            viewModel.sendReaction(chatJid, target, emoji)
                                        }
                                        showReactionEmojiInput = false
                                        actionMenuTarget = null
                                        showMoreReactionEmojis = false
                                        showSelectionOverflow = false
                                    },
                                    onDismiss = { showReactionEmojiInput = false },
                                    onAddToList = { emoji ->
                                        viewModel.addSavedReactionEmoji(emoji)
                                        showReactionEmojiInput = false
                                    }
                                )
                            }

                            // 2. Anchored Floating Translucent Liquid Glass Message Options Column
                            if (!showMoreReactionEmojis) {
                                val isTargetDoc = remember(
                                    target.id,
                                    target.msgType,
                                    target.mimeType,
                                    target.body,
                                    target.isViewOnce,
                                    target.isDeletedBySender
                                ) {
                                    !target.localMediaPath.isNullOrBlank() && isDocumentMessage(target)
                                }
                                val (primaryActions, moreActions) = remember(
                                    target.id,
                                    target.isFromMe,
                                    target.msgType,
                                    target.body,
                                    target.localMediaPath,
                                    target.isPinned,
                                    target.isEdited,
                                    isChannel,
                                    isGroupAnnounceLocked,
                                    isTargetDoc
                                ) {
                                    resolveFloatingContextActions(
                                        msg = target,
                                        isChannel = isChannel,
                                        isGroupAnnounceLocked = isGroupComposerBlocked,
                                        isDocument = isTargetDoc
                                    )
                                }
                                val maxMenuHeightDp = with(overlayDensity) {
                                    maxMenuHeightPx(overlayH, estPillH, gapPx, topSafePx, bottomSafePx).toDp()
                                }
                                val menuTextColor = if (colors.isDark) Color(0xFFF3F5F7) else colors.textPrimary
                                val menuDeleteRed = if (colors.isDark) Color(0xFFD92626) else Color(0xFFD32F2F)
                                val menuShape = RoundedCornerShape(WuppRadius.Sheet)

                                val menuOrigin = TransformOrigin(
                                    pivotFractionX = if (isOutgoingTarget) 0.85f else 0.15f,
                                    pivotFractionY = if (menuY >= bBottom) 0f else 1f
                                )
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(menuX, menuY) }
                                        .onSizeChanged { menuSizePx = it }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {}
                                        .animateEnterExit(
                                            enter = WuppMotion.growFromOriginEnter(
                                                transformOrigin = menuOrigin,
                                                durationMs = WuppMotion.MEDIUM_MS,
                                                reducedMotion = chatReducedMotion
                                            ),
                                            exit = WuppMotion.shrinkToOriginExit(
                                                transformOrigin = menuOrigin,
                                                enterMs = WuppMotion.MEDIUM_MS,
                                                reducedMotion = chatReducedMotion
                                            )
                                        )
                                ) {
                                    WuppGlassContainer(
                                        modifier = Modifier.width(196.dp),
                                        shape = menuShape,
                                        colors = colors,
                                        elevation = 16.dp,
                                        backdropState = wallpaperBackdropState,
                                        blurRadius = 18.dp,
                                        refractionHeight = 10.dp,
                                        refractionAmount = 20.dp,
                                        surfaceTintOverride = popupGlassTint,
                                        surfaceAlphaOverride = popupGlassAlpha,
                                        rimAlpha = glassRimAlpha(colors.isDark),
                                        classicMode = stealthConfig.classicFlatLook
                                    ) {
                                        val menuScrollState = rememberScrollState()
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = maxMenuHeightDp)
                                                .border(
                                                    width = 0.55.dp,
                                                    color = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.45f),
                                                    shape = menuShape
                                                )
                                                .verticalScroll(menuScrollState)
                                                .padding(vertical = 10.dp)
                                        ) {
                                            primaryActions.forEach { action ->
                                                val isDelete = action == SelectionBarAction.DELETE
                                                val itemTint = if (isDelete) menuDeleteRed else menuTextColor
                                                val itemLabel = if (action == SelectionBarAction.MESSAGE_INFO) {
                                                    appString(R.string.chat_context_selection_menu_info)
                                                } else {
                                                    labelForSingleAction(target, isTargetDoc, action)
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            triggerSingleMessageAction(target, isTargetDoc, action)
                                                        }
                                                        .padding(start = 18.dp, end = 20.dp, top = 12.5.dp, bottom = 12.5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                                ) {
                                                    ContextMenuActionGlyph(
                                                        action = action,
                                                        tint = itemTint,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                    Text(
                                                        text = itemLabel,
                                                        color = itemTint,
                                                        fontSize = WuppTextSize.Title,
                                                        fontWeight = FontWeight.Normal,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Expandable "More" row (Pin/Unpin, Save to Gallery, Open Doc, Edit History, Select)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showSelectionOverflow = !showSelectionOverflow }
                                                    .padding(start = 18.dp, end = 20.dp, top = 12.5.dp, bottom = 12.5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                ContextMenuActionGlyph(
                                                    action = null,
                                                    tint = menuTextColor,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Text(
                                                    text = if (showSelectionOverflow) appString(R.string.chat_context_selection_menu_less) else appString(R.string.full_screen_status_viewer_more),
                                                    color = menuTextColor,
                                                    fontSize = WuppTextSize.Title,
                                                    fontWeight = FontWeight.Normal
                                                )
                                            }

                                            androidx.compose.animation.AnimatedVisibility(visible = showSelectionOverflow) {
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    HorizontalDivider(
                                                        thickness = 0.5.dp,
                                                        color = if (colors.isDark) Color.White.copy(alpha = 0.12f) else colors.divider,
                                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                                    )
                                                    moreActions.forEach { action ->
                                                        val itemTint = if (action == SelectionBarAction.PIN_UNPIN && target.isPinned) {
                                                            colors.accentGreen
                                                        } else {
                                                            menuTextColor
                                                        }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable {
                                                                    triggerSingleMessageAction(target, isTargetDoc, action)
                                                                }
                                                                .padding(start = 18.dp, end = 20.dp, top = 11.5.dp, bottom = 11.5.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = iconForSingleAction(action),
                                                                contentDescription = null,
                                                                tint = itemTint,
                                                                modifier = Modifier.size(21.dp)
                                                            )
                                                            Text(
                                                                text = labelForSingleAction(target, isTargetDoc, action),
                                                                color = itemTint,
                                                                fontSize = WuppTextSize.Title,
                                                                fontWeight = FontWeight.Normal,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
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
                }

                // Settings → Notifications → Pop-up Position: bottom (default) or top.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = forwardProgress != null,
                        enter = WuppMotion.dropFromTopEnter(WuppMotion.MEDIUM_MS, chatReducedMotion),
                        exit = WuppMotion.liftToTopExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                    ) {
                        val fp = forwardProgress
                        if (fp != null) {
                            val toastBg = if (colors.isDark) Color(0xED15181C) else Color(0xF5FFFFFF)
                            val toastBorder = if (colors.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                    .background(toastBg)
                                    .border(0.65.dp, toastBorder, RoundedCornerShape(WuppRadius.XXLarge))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = colors.accentGreen,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = stringResource(R.string.forwarding_progress_toast, fp.sent, fp.total),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                val readPopupOnTop = stealthConfig.readPopupPosition == ReadPopupPosition.TOP
                Box(
                    modifier = Modifier
                        .align(if (readPopupOnTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = readReceiptBannerTitle != null && actionMenuTarget == null,
                        // Slides in from the edge it sits on and leaves back toward that edge faster.
                        enter = if (readPopupOnTop) {
                            WuppMotion.dropFromTopEnter(WuppMotion.MEDIUM_MS, chatReducedMotion)
                        } else {
                            WuppMotion.riseFromBottomEnter(WuppMotion.MEDIUM_MS, chatReducedMotion)
                        },
                        exit = if (readPopupOnTop) {
                            WuppMotion.liftToTopExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                        } else {
                            WuppMotion.sinkToBottomExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                        }
                    ) {
                        val toastBg = if (colors.isDark) Color(0xED15181C) else Color(0xF5FFFFFF)
                        val toastBorder = if (colors.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                .background(toastBg)
                                .border(0.65.dp, toastBorder, RoundedCornerShape(WuppRadius.XXLarge))
                                .padding(start = 10.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.wupp_logo),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                            )
                            Column {
                                Text(
                                    text = readReceiptBannerTitle.orEmpty(),
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.ui_chat_has_read_your_message),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                val showMentionJumpOrb = unreadMentionsForChat.isNotEmpty() && actionMenuTarget == null
                val showScrollOrb = showScrollToBottom && actionMenuTarget == null
                if (showMentionJumpOrb || showScrollOrb) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showMentionJumpOrb) {
                            Box(
                                modifier = Modifier.size(46.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                WuppGlassCircleButton(
                                    onClick = {
                                        val nextTarget = unreadMentionsForChat.firstOrNull()
                                        if (nextTarget != null) {
                                            jumpToMentionMessage(nextTarget.messageId)
                                        }
                                    },
                                    contentDescription = appString(R.string.chat_jump_to_unread_mention),
                                    imageVector = Icons.Rounded.AlternateEmail,
                                    size = GlassButtonSize,
                                    tint = colors.accentGreen,
                                    backdropState = wallpaperBackdropState,
                                    classicMode = stealthConfig.classicFlatLook
                                )
                                if (unreadMentionsForChat.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .clip(RoundedCornerShape(WuppRadius.Small))
                                            .background(colors.brightGreen)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (unreadMentionsForChat.size > 99) "99+" else unreadMentionsForChat.size.toString(),
                                            color = colors.brightGreen.contrastingContentColor(),
                                            fontSize = WuppTextSize.Micro,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        if (showScrollOrb) {
                            WuppGlassCircleButton(
                                onClick = { scope.launch { scrollToNewest() } },
                                contentDescription = appString(R.string.chat_scroll_to_latest_message),
                                imageVector = Icons.Rounded.KeyboardDoubleArrowDown,
                                size = GlassButtonSize,
                                iconSize = 21.dp,
                                backdropState = wallpaperBackdropState,
                                classicMode = stealthConfig.classicFlatLook
                            )
                        }
                    }
                }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { bottomOverlayPx = it.height }
                ) {
                if (isGroupComposerBlocked && !isChannel) {
                    Surface(
                        color = if (floatingBars) Color.Transparent else colors.appSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.chat_announce_only_hint),
                                color = if (floatingBars) colors.textPrimary else colors.textSecondary,
                                fontSize = WuppTextSize.Body
                            )
                        }
                    }
                } else if (!isChannel || canPostInChannel) {

                // Live Voice Recording Elapsed Timer (ticks cleanly while active & not paused)
                var recordingElapsedSec by remember(chatJid) { mutableIntStateOf(0) }
                var voiceViewOnceEnabled by remember(chatJid) { mutableStateOf(false) }
                LaunchedEffect(isRecordingVoice) {
                    if (!isRecordingVoice) {
                        recordingElapsedSec = 0
                        voiceViewOnceEnabled = false
                        voiceHold.settling = false
                    }
                }
                // The real mic level for the waveform, newest last (Part D4.6).
                val voiceLevels = remember(chatJid) { mutableStateListOf<Float>() }
                LaunchedEffect(isRecordingVoice, isVoiceRecordingPaused) {
                    if (!isRecordingVoice) {
                        voiceLevels.clear()
                    } else if (!isVoiceRecordingPaused) {
                        while (true) {
                            voiceLevels.add(viewModel.currentVoiceLevel())
                            if (voiceLevels.size > VOICE_LEVEL_BARS) voiceLevels.removeAt(0)
                            delay(VOICE_LEVEL_SAMPLE_MS)
                        }
                    }
                }

                // Hold the mic to record, slide toward the start to cancel, slide up to lock (D4.6, K6-K8).
                val voiceHoldHaptic = LocalHapticFeedback.current
                val voiceHoldRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                val voiceHoldScreenWidthDp = LocalConfiguration.current.screenWidthDp
                val voiceHoldCancelPx = with(density) { voiceHoldCancelDistancePx(voiceHoldScreenWidthDp.dp.toPx(), this.density) }
                val voiceHoldLockPx = with(density) { VoiceHoldLockDistance.toPx() }
                val startHandsFreeVoice: () -> Unit = {
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        runWithOutboundGuard {
                            if (!isRecordingVoice) {
                                viewModel.toggleVoiceRecording(chatJid, true, allowUnsavedColdStart = allowUnsavedColdStartFlag)
                            }
                        }
                    } else {
                        micPermStartsHandsFree = true
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                val sendHeldVoice: () -> Unit = {
                    scrollToBottomPending = true
                    viewModel.toggleVoiceRecording(
                        chatJid = chatJid,
                        hasRecordPermission = true,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag,
                        isViewOnce = false,
                        quoted = replyTarget
                    )
                    replyTarget = null
                    scope.launch { scrollToNewest() }
                }
                val voiceHoldHandlers = rememberUpdatedState(
                    VoiceHoldHandlers(
                        onTap = { voiceHold.tipVisible = true },
                        onHoldStart = start@{
                            voiceHold.tipVisible = false
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!hasMic) {
                                micPermStartsHandsFree = false
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@start false
                            }
                            // A guard that asks first (ghost mode, a brand-new chat) can't run mid-hold:
                            // ask, then record hands-free once they say yes.
                            val asksFirst = (stealthConfig.ghostPresence && stealthConfig.ghostOutboundGuardPrompt) ||
                                coldStartWarningActive
                            if (asksFirst) {
                                startHandsFreeVoice()
                                return@start false
                            }
                            val started = viewModel.beginHeldVoiceRecording()
                            if (started) voiceHoldHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            started
                        },
                        onHoldEnd = { end, heldMs ->
                            when (end) {
                                VoiceHoldEnd.RELEASE -> if (shouldSendHeldVoice(heldMs)) {
                                    sendHeldVoice()
                                } else {
                                    viewModel.cancelVoiceRecording()
                                    voiceHold.tipVisible = true
                                }
                                VoiceHoldEnd.CANCEL -> {
                                    voiceHoldHaptic.performHapticFeedback(HapticFeedbackType.Reject)
                                    viewModel.cancelVoiceRecording()
                                }
                                VoiceHoldEnd.LOCK -> voiceHoldHaptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                VoiceHoldEnd.ABORT -> viewModel.cancelVoiceRecording()
                            }
                        }
                    )
                )
                LaunchedEffect(isRecordingVoice, isVoiceRecordingPaused) {
                    if (isRecordingVoice && !isVoiceRecordingPaused) {
                        while (true) {
                            delay(1_000L)
                            recordingElapsedSec += 1
                        }
                    }
                }

                // Chat Composer Area:
                // - When recording: Full 2-row Voice Note Recorder card (Row 1: timer + tall live scrolling waveform + View Once toggle; Row 2: Red Trash, Pause/Resume pill, Green Send)
                // - Normal: (+) Attach left + Unified Capsule (Embedded Quote Preview w/ thumbnail + Message left + Emoji/Sticker inside right) + Camera & Mic (or Send) right
                // While you hold the mic the normal bar stays (the finger is on its mic); the
                // hands-free card only comes in once you lock. Not clipped, so the big mic and
                // the lock pill can spill above the bar.
                AnimatedContent(
                    targetState = isRecordingVoice && !voiceHold.holding && !voiceHold.settling,
                    transitionSpec = {
                        (fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS)) togetherWith
                            fadeOut(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_SHORT_MS)))) using
                            SizeTransform(clip = false)
                    },
                    label = "composer_voice_mode"
                ) { recording ->
                    if (recording) {
                        val infiniteWave = rememberInfiniteTransition(label = "voice_rec_wave")
                        val animatedDotPulse by infiniteWave.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = WuppMotion.RECORDING_DOT_MS, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "voice_rec_dot"
                        )
                        val dotPulse = if (isVoiceRecordingPaused) 0.45f else animatedDotPulse
                        WuppGlassContainer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            colors = colors,
                            shape = RoundedCornerShape(WuppRadius.XXLarge),
                            elevation = 14.dp,
                            backdropState = wallpaperBackdropState,
                            classicMode = stealthConfig.classicFlatLook
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Row 1: Pulsing dot + 18sp timer + tall 40dp live scrolling waveform + View Once toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(colors.antiDeleteRed.copy(alpha = dotPulse))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "%d:%02d".format(recordingElapsedSec / 60, recordingElapsedSec % 60),
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.TitleLarge,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = LocalWaMonoFamily.current
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Canvas(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                    ) {
                                        // Your real voice level: the newest bar at the end, older
                                        // ones moving toward the start, flat bars before you speak.
                                        val bars = VOICE_LEVEL_BARS
                                        val slotW = size.width / bars
                                        val barW = (slotW * 0.54f).coerceIn(2.2.dp.toPx(), 3.2.dp.toPx())
                                        val centerY = size.height / 2f
                                        val maxH = size.height * 0.86f
                                        val levels = voiceLevels.toList()
                                        val rtl = layoutDirection == LayoutDirection.Rtl
                                        for (i in 0 until bars) {
                                            val levelIndex = levels.size - bars + i
                                            val level = if (levelIndex >= 0) levels[levelIndex] else 0f
                                            val barH = (maxH * (0.08f + level * 0.92f)).coerceAtLeast(3.dp.toPx())
                                            val slot = if (rtl) bars - 1 - i else i
                                            val x = slot * slotW + (slotW - barW) / 2f
                                            drawRoundRect(
                                                color = if (isVoiceRecordingPaused) {
                                                    colors.textSecondary.copy(alpha = 0.42f)
                                                } else {
                                                    colors.textSecondary.copy(alpha = 0.45f + level * 0.50f)
                                                },
                                                topLeft = Offset(x, centerY - barH / 2f),
                                                size = Size(barW, barH),
                                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    val voVoiceInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .expressivePressScale(voVoiceInteraction, pressedScale = 0.88f)
                                            .clip(CircleShape)
                                            .background(
                                                if (voiceViewOnceEnabled) colors.brightGreen
                                                else Color.Transparent
                                            )
                                            .border(
                                                1.dp,
                                                if (voiceViewOnceEnabled) colors.brightGreen else colors.textSecondary.copy(alpha = 0.45f),
                                                CircleShape
                                            )
                                            .clickable(
                                                interactionSource = voVoiceInteraction,
                                                indication = null
                                            ) {
                                                voiceViewOnceEnabled = !voiceViewOnceEnabled
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_view_once),
                                            contentDescription = if (voiceViewOnceEnabled) appString(R.string.chat_view_once_enabled) else appString(R.string.chat_enable_view_once),
                                            tint = if (voiceViewOnceEnabled) colors.brightGreen.contrastingContentColor() else colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Row 2: Red Trash (Discard) | Center Pause/Resume Pill | Green Send Orb
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val trashInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .expressivePressScale(trashInteraction, pressedScale = 0.88f)
                                            .clip(CircleShape)
                                            .background(colors.antiDeleteRed.copy(alpha = 0.14f))
                                            .clickable(
                                                interactionSource = trashInteraction,
                                                indication = null
                                            ) { viewModel.cancelVoiceRecording() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = appString(R.string.chat_discard_voice_note),
                                            tint = colors.antiDeleteRed,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    val pauseInteraction = remember { MutableInteractionSource() }
                                    val pauseTint = if (isVoiceRecordingPaused) colors.brightGreen else colors.textPrimary
                                    val pauseBg = if (isVoiceRecordingPaused) {
                                        colors.brightGreen.copy(alpha = 0.15f)
                                    } else {
                                        colors.pillInactiveBg
                                    }
                                    Row(
                                        modifier = Modifier
                                            .height(42.dp)
                                            .expressivePressScale(pauseInteraction, pressedScale = 0.92f)
                                            .clip(CircleShape)
                                            .background(pauseBg)
                                            .border(
                                                1.dp,
                                                if (isVoiceRecordingPaused) colors.brightGreen.copy(alpha = 0.55f)
                                                else colors.textSecondary.copy(alpha = 0.25f),
                                                CircleShape
                                            )
                                            .clickable(
                                                interactionSource = pauseInteraction,
                                                indication = null
                                            ) { viewModel.pauseOrResumeVoiceRecording() }
                                            .padding(horizontal = 20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isVoiceRecordingPaused) Icons.Rounded.Mic else Icons.Rounded.Pause,
                                            contentDescription = if (isVoiceRecordingPaused) appString(R.string.chat_resume_recording) else appString(R.string.chat_pause_recording),
                                            tint = if (isVoiceRecordingPaused) colors.brightGreen else colors.antiDeleteRed,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = if (isVoiceRecordingPaused) appString(R.string.scheduled_messages_resume) else appString(R.string.full_screen_media_viewer_pause),
                                            color = pauseTint,
                                            fontSize = WuppTextSize.BodyLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    val sendVoiceInteraction = remember { MutableInteractionSource() }
                                    val voiceSendShape = com.wa.beastclient.ui.components.rememberFabMorphShape(
                                        active = !isVoiceRecordingPaused,
                                        endPolygon = androidx.compose.material3.MaterialShapes.Clover4Leaf
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .expressivePressScale(sendVoiceInteraction, pressedScale = 0.88f)
                                            .clip(voiceSendShape)
                                            .background(colors.brightGreen)
                                            .clickable(
                                                interactionSource = sendVoiceInteraction,
                                                indication = null
                                            ) {
                                                scrollToBottomPending = true
                                                viewModel.toggleVoiceRecording(
                                                    chatJid = chatJid,
                                                    hasRecordPermission = true,
                                                    allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                                    isViewOnce = voiceViewOnceEnabled,
                                                    quoted = replyTarget
                                                )
                                                replyTarget = null
                                                scope.launch { scrollToNewest() }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = appString(R.string.chat_send_voice_note),
                                            tint = colors.brightGreen.contrastingContentColor(),
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // A Column, not the content's default stacking: the @mention list sits on top of
                        // the message bar, like WhatsApp, instead of drawing over it.
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val hasDraftText = draftValue.text.isNotBlank()
                            // The message box's fill; the @mention list uses it too, like WhatsApp.
                            // In Dark that's #20272B, the theme's raised surface.
                            val composerPillColor = if (colors.isDark) colors.elevatedBar else Color(0xFFE9EDF0)
                            DisposableEffect(Unit) { onDispose { mentionListPx = 0 } }
                            AnimatedVisibility(
                                visible = isGroupThread && activeMentionQuery != null,
                                modifier = Modifier.onSizeChanged { mentionListPx = it.height },
                                enter = WuppMotion.riseFromBottomEnter(WuppMotion.MEDIUM_MS, chatReducedMotion),
                                exit = WuppMotion.sinkToBottomExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                            ) {
                                val mQuery = activeMentionQuery
                                if (mQuery != null) {
                                    val ownBare = bridgeStatus.ownJid.substringBefore("@").substringBefore(":")
                                    val queryLower = mQuery.query.trim().lowercase()
                                    val candidateMembers = remember(groupMembers, participantMeta, chatsByJid, contactsByJid, senderPushByJid, queryLower, ownBare) {
                                        groupMembers
                                            .distinct()
                                            .filter { mJid ->
                                                val bare = mJid.substringBefore("@").substringBefore(":")
                                                ownBare.isBlank() || bare != ownBare
                                            }
                                            .map { mJid ->
                                                val info = resolveSenderDisplayInfo(
                                                    rawJidOrText = mJid,
                                                    explicitName = "",
                                                    isSelf = false,
                                                    participantMeta = participantMeta,
                                                    chatsByJid = chatsByJid,
                                                    senderPushByJid = senderPushByJid
                                                )
                                                val display = info.primary.removePrefix("~ ").trim()
                                                    .ifBlank { mJid.substringBefore("@") }
                                                // WhatsApp shows each member's About under the name. Only
                                                // what's already saved on the phone; nothing is fetched.
                                                val phoneJid = info.secondaryPhone.filter { it.isDigit() }
                                                    .takeIf { it.isNotEmpty() }?.let { "$it@s.whatsapp.net" }
                                                val about = listOfNotNull(
                                                    chatsByJid[mJid]?.aboutText,
                                                    contactsByJid[ParticipantDisplayResolver.stripDevice(mJid)]?.aboutText,
                                                    phoneJid?.let { chatsByJid[it]?.aboutText },
                                                    phoneJid?.let { contactsByJid[it]?.aboutText }
                                                ).map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                                                MentionCandidate(mJid, display, info.secondaryPhone, about)
                                            }
                                            .filter { m ->
                                                queryLower.isEmpty() ||
                                                    m.display.lowercase().contains(queryLower) ||
                                                    m.phone.lowercase().contains(queryLower) ||
                                                    m.jid.substringBefore("@").contains(queryLower)
                                            }
                                            // A to Z like WhatsApp; bare numbers go after named people.
                                            .sortedWith(mentionCandidateOrder)
                                            .take(20)
                                    }
                                    // #766: WhatsApp's "@all". Anyone up to 32 members, admins above that.
                                    val showAllRow = "all".startsWith(queryLower) &&
                                        com.wa.beastclient.core.service.canMentionAll(groupMembers.size, isSelfGroupAdmin)
                                    if (showAllRow || candidateMembers.isNotEmpty()) {
                                        // Sits right on top of the message box, as wide as it, like WhatsApp.
                                        val listDensity = LocalDensity.current
                                        var listBoxLeftPx by remember { mutableStateOf(0f) }
                                        var listBoxRightPx by remember { mutableStateOf(0f) }
                                        val anchored = composerPillRightPx > composerPillLeftPx && listBoxRightPx > listBoxLeftPx
                                        val startInset = if (anchored) {
                                            with(listDensity) { (composerPillLeftPx - listBoxLeftPx).coerceAtLeast(0f).toDp() }
                                        } else 8.dp
                                        val endInset = if (anchored) {
                                            with(listDensity) { (listBoxRightPx - composerPillRightPx).coerceAtLeast(0f).toDp() }
                                        } else 52.dp
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onGloballyPositioned { c ->
                                                    val b = c.boundsInRoot()
                                                    listBoxLeftPx = b.left
                                                    listBoxRightPx = b.right
                                                }
                                                .padding(start = startInset, end = endInset, bottom = 6.dp)
                                        ) {
                                        WuppGlassPanel(
                                            backdropState = wallpaperBackdropState,
                                            classicMode = stealthConfig.classicFlatLook,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = MENTION_LIST_MAX_HEIGHT)
                                        ) {
                                            LazyColumn(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentPadding = PaddingValues(vertical = 6.dp)
                                            ) {
                                                if (showAllRow) {
                                                    item(key = "mention_all") {
                                                        MentionPickerRow(
                                                            title = stringResource(R.string.chat_mention_all_title),
                                                            subtitle = stringResource(R.string.chat_mention_all_subtitle),
                                                            onClick = {
                                                                val (newText, newCursor) = applyMentionSelection(
                                                                    text = draftValue.text,
                                                                    startIndex = mQuery.startIndex,
                                                                    cursorIndex = draftValue.selection.end,
                                                                    displayName = MENTION_ALL_TOKEN
                                                                )
                                                                draftValue = TextFieldValue(newText, TextRange(newCursor))
                                                            }
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.size(MENTION_ROW_AVATAR),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Outlined.Group,
                                                                    contentDescription = null,
                                                                    tint = colors.textSecondary,
                                                                    modifier = Modifier.size(MENTION_ALL_ICON)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                items(candidateMembers, key = { it.jid }) { member ->
                                                    val mJid = member.jid
                                                    val display = member.display
                                                    MentionPickerRow(
                                                        title = display,
                                                        subtitle = member.about.ifBlank { member.phone },
                                                        onClick = {
                                                            val (newText, newCursor) = applyMentionSelection(
                                                                text = draftValue.text,
                                                                startIndex = mQuery.startIndex,
                                                                cursorIndex = draftValue.selection.end,
                                                                displayName = display
                                                            )
                                                            pendingMentions["@$display"] = mJid
                                                            draftValue = TextFieldValue(newText, TextRange(newCursor))
                                                        }
                                                    ) {
                                                        ContactAvatar(
                                                            jid = mJid,
                                                            avatarPath = chatsByJid[mJid]?.avatarPath,
                                                            isGroup = false,
                                                            size = MENTION_ROW_AVATAR
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                            }
                            WuppGlassBottomBar(
                                backdropState = wallpaperBackdropState,
                                classicMode = stealthConfig.classicFlatLook,
                                fadeBottom = !showAttachTray && !showEmojiPicker,
                                floating = floatingBars
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // #483: the attach (+) and camera buttons can trade places, and the
                                    // attach button can move inside the message field.
                                    val swapCameraAndAttach = stealthConfig.composerSwapCameraAndAttach
                                    val attachInsideField = stealthConfig.composerAttachInsideField
                                    // (+) / keyboard toggle for the attachment tray.
                                    val attachButton: @Composable (modifier: Modifier, insideField: Boolean) -> Unit = { modifier, insideField ->
                                        val attachIcon = if (showAttachTray) Icons.Rounded.Keyboard else Icons.Rounded.Add
                                        val attachLabel = when {
                                            isChannel -> appString(R.string.poll_label)
                                            showAttachTray -> appString(R.string.chat_show_keyboard)
                                            else -> appString(R.string.chat_attach)
                                        }
                                        val onAttach: () -> Unit = {
                                            if (isChannel) {
                                                // A poll is the only thing besides text a channel post can be here.
                                                showCreatePollDialog = true
                                            } else if (showAttachTray) {
                                                showAttachTray = false
                                                draftFocusRequester.requestFocus()
                                                keyboardController?.show()
                                            } else {
                                                showEmojiPicker = false
                                                holdDockForIme = false
                                                keyboardController?.hide()
                                                showAttachTray = true
                                            }
                                        }
                                        if (insideField || stealthConfig.classicFlatLook) {
                                            val attachInteraction = remember { MutableInteractionSource() }
                                            val idleIconSize = if (insideField) 22.dp else 28.dp
                                            Box(
                                                modifier = modifier
                                                    .size(if (insideField) 34.dp else GlassButtonSize)
                                                    .expressivePressScale(attachInteraction, pressedScale = 0.88f)
                                                    .clip(CircleShape)
                                                    .clickable(
                                                        interactionSource = attachInteraction,
                                                        indication = null,
                                                        onClick = onAttach
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = attachIcon,
                                                    contentDescription = attachLabel,
                                                    tint = colors.textPrimary,
                                                    modifier = Modifier.size(if (showAttachTray) idleIconSize - 4.dp else idleIconSize)
                                                )
                                            }
                                        } else {
                                            WuppGlassCircleButton(
                                                onClick = onAttach,
                                                contentDescription = attachLabel,
                                                modifier = modifier,
                                                imageVector = attachIcon,
                                                size = GlassButtonSize,
                                                iconSize = if (showAttachTray) 22.dp else 26.dp,
                                                backdropState = wallpaperBackdropState,
                                                classicMode = false
                                            )
                                        }
                                    }
                                    // Camera: tap for a photo, hold for a video.
                                    val cameraButton: @Composable (Modifier) -> Unit = { modifier ->
                                        WuppGlassHoldButton(
                                            onClick = { openCameraOrRequestPermission() },
                                            onLongClick = { openCameraOrRequestPermission(video = true) },
                                            modifier = modifier,
                                            backdropState = wallpaperBackdropState,
                                            classicMode = stealthConfig.classicFlatLook
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PhotoCamera,
                                                contentDescription = appString(R.string.chat_camera_photo_or_video),
                                                tint = colors.textPrimary,
                                                modifier = Modifier.size(23.dp)
                                            )
                                        }
                                    }

                                    // Far left: (+) by default, the camera when swapped, nothing when (+) is inside the field.
                                    // Hidden while you hold the mic, like WhatsApp; they keep their place.
                                    val voiceHoldChromeAlpha = if (voiceHold.holding) 0f else 1f
                                    when {
                                        isChannel -> attachButton(Modifier, false)
                                        swapCameraAndAttach -> cameraButton(Modifier.alpha(voiceHoldChromeAlpha))
                                        !attachInsideField -> attachButton(Modifier.alpha(voiceHoldChromeAlpha), false)
                                    }

                                    // Middle: the message box (quoted reply on top, then the text and the sticker icon).
                                    val pillShape = RoundedCornerShape(if (replyTarget != null) WuppRadius.XLarge else WuppRadius.XXLarge)
                                    WuppGlassField(
                                        shape = pillShape,
                                        flatColor = composerPillColor,
                                        backdropState = wallpaperBackdropState,
                                        classicMode = stealthConfig.classicFlatLook,
                                        modifier = Modifier
                                            .weight(1f)
                                            .onGloballyPositioned { c ->
                                                val b = c.boundsInRoot()
                                                composerPillLeftPx = b.left
                                                composerPillRightPx = b.right
                                            }
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            // Embedded Quoted Reply Preview inside top of capsule
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = replyTarget != null,
                                                enter = WuppMotion.riseFromBottomEnter(WuppMotion.MEDIUM_MS, chatReducedMotion),
                                                exit = WuppMotion.sinkToBottomExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                                            ) {
                                                replyTarget?.let { rep ->
                                                    val repTypeUpper = rep.msgType.uppercase()
                                                    val repHasThumb = !rep.localMediaPath.isNullOrBlank() &&
                                                        (repTypeUpper == "IMAGE" || repTypeUpper == "VIDEO" || repTypeUpper == "GIF" || repTypeUpper == "STICKER")
                                                    val repThumbBmp by produceState<ImageBitmap?>(
                                                        initialValue = null,
                                                        key1 = rep.localMediaPath,
                                                        key2 = repTypeUpper
                                                    ) {
                                                        value = if (repHasThumb) {
                                                            withContext(Dispatchers.IO) {
                                                                decodeQuotedThumbnailBitmap(rep.localMediaPath!!, repTypeUpper == "VIDEO")
                                                            }
                                                        } else null
                                                    }
                                                    val replyPreviewText = rep.body.ifBlank {
                                                        when (repTypeUpper) {
                                                            "IMAGE" -> appString(R.string.chat_photo)
                                                            "VIDEO" -> "Video"
                                                            "PTT", "AUDIO" -> appString(R.string.full_screen_media_viewer_voice_message)
                                                            "DOCUMENT" -> appString(R.string.contact_info_document)
                                                            "STICKER" -> appString(R.string.ui_chat_sticker)
                                                            "GIF" -> "GIF"
                                                            else -> rep.msgType
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(IntrinsicSize.Min)
                                                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                                                .background(colors.quotedBg),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .width(3.5.dp)
                                                                    .fillMaxHeight()
                                                                    .background(colors.brightGreen)
                                                            )
                                                            Column(
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .padding(start = 9.dp, end = 28.dp, top = 6.dp, bottom = 6.dp),
                                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (rep.isFromMe) "You" else rep.senderName.ifBlank { rep.senderJid.substringBefore("@") },
                                                                    color = colors.brightGreen,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    fontSize = WuppTextSize.Label,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                                Text(
                                                                    text = replyPreviewText,
                                                                    color = colors.textSecondary,
                                                                    fontSize = WuppTextSize.BodySmall,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            if (repThumbBmp != null) {
                                                                Image(
                                                                    bitmap = repThumbBmp!!,
                                                                    contentDescription = replyPreviewText,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier
                                                                        .width(50.dp)
                                                                        .fillMaxHeight()
                                                                        .sizeIn(minHeight = 50.dp)
                                                                )
                                                            }
                                                        }
                                                        // Top-right translucent circular close badge
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .padding(4.dp)
                                                                .size(21.dp)
                                                                .clip(CircleShape)
                                                                .background(Color.Black.copy(alpha = 0.56f))
                                                                .clickable { replyTarget = null },
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = appString(R.string.chat_cancel_reply),
                                                                tint = Color.White,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = activeDraftLinkPreview != null,
                                                enter = WuppMotion.riseFromBottomEnter(WuppMotion.MEDIUM_MS, chatReducedMotion),
                                                exit = WuppMotion.sinkToBottomExit(WuppMotion.MEDIUM_MS, chatReducedMotion)
                                            ) {
                                                activeDraftLinkPreview?.let { lp ->
                                                    LinkPreviewCard(
                                                        url = lp.url,
                                                        title = lp.title,
                                                        description = lp.description,
                                                        thumbnail = rememberLinkThumb(lp.thumbJpeg),
                                                        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                                                        onDismiss = { dismissedLinkUrl = lp.url }
                                                    )
                                                }
                                            }

                                            // Text Entry Row: Message input LEFT + Sticker/Emoji icon INSIDE RIGHT
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 40.dp)
                                                    .padding(start = 14.dp, end = 5.dp, top = 2.dp, bottom = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (ghostMentionEveryone && chat?.isGroup == true) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(colors.pillActiveBg)
                                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(stringResource(R.string.ui_chat_all), color = colors.pillActiveText, fontSize = WuppTextSize.Caption, fontWeight = FontWeight.Bold)
                                                    }
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                }
                                                Box(modifier = Modifier.weight(1f).padding(vertical = 5.dp)) {
                                                    if (draftValue.text.isEmpty()) {
                                                        Text(
                                                            text = stringResource(R.string.chat_input_placeholder),
                                                            color = colors.textSecondary,
                                                            fontSize = WuppTextSize.Title,
                                                            // Follow the chat's text direction (right edge for RTL).
                                                            style = TextStyle(
                                                                textDirection = when (chatTextDirection) {
                                                                    com.wa.beastclient.domain.stealth.ChatTextDirection.RTL -> TextDirection.Rtl
                                                                    com.wa.beastclient.domain.stealth.ChatTextDirection.LTR -> TextDirection.Ltr
                                                                    else -> TextDirection.Content
                                                                }
                                                            ),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                    val sendCurrentDraft: () -> Unit = {
                                                        if (draftValue.text.isNotBlank()) {
                                                            runWithOutboundGuard {
                                                                scrollToBottomPending = true
                                                                val (wireText, explicitCsv) = buildOutboundMentionPayload(
                                                                    draftValue.text,
                                                                    pendingMentions
                                                                )
                                                                viewModel.sendText(
                                                                    chatJid = chatJid,
                                                                    text = wireText,
                                                                    quoted = replyTarget,
                                                                    ghostMentionEveryone = ghostMentionEveryone,
                                                                    allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                                                    explicitMentionsCsv = explicitCsv,
                                                                    linkPreview = activeDraftLinkPreview
                                                                )
                                                                draftValue = TextFieldValue("")
                                                                draftLinkPreview = null
                                                                dismissedLinkUrl = null
                                                                pendingMentions.clear()
                                                                viewModel.saveChatDraft(chatJid, "")
                                                                replyTarget = null
                                                                ghostMentionEveryone = false
                                                                scope.launch { scrollToNewest() }
                                                            }
                                                        }
                                                    }
                                                    KeyboardImageReceiver(
                                                        enabled = canSendOutbound && !isChannel,
                                                        onImage = { uri, mime, release -> handleKeyboardImage(uri, mime, release) }
                                                    ) {
                                                        BasicTextField(
                                                            value = draftValue,
                                                            onValueChange = { draftValue = it },
                                                            enabled = true,
                                                            interactionSource = draftInteractionSource,
                                                            textStyle = TextStyle(
                                                                color = colors.textPrimary,
                                                                fontSize = WuppTextSize.Title,
                                                                lineHeight = 20.5.sp,
                                                                // Pick LTR/RTL from the first strong character so
                                                                // Arabic, Hebrew, Persian, Urdu, etc. type right-to-left.
                                                                textDirection = when (chatTextDirection) {
                                                                    com.wa.beastclient.domain.stealth.ChatTextDirection.RTL -> TextDirection.Rtl
                                                                    com.wa.beastclient.domain.stealth.ChatTextDirection.LTR -> TextDirection.Ltr
                                                                    else -> TextDirection.Content
                                                                }
                                                            ),
                                                            cursorBrush = SolidColor(colors.brightGreen),
                                                            // #724: picked people show in color while you type, like WhatsApp.
                                                            visualTransformation = com.wa.beastclient.ui.components.MentionHighlightTransformation(
                                                                tokens = composerMentionTokens(
                                                                    picked = pendingMentions.keys,
                                                                    allowMentionAll = chatJid.endsWith("@g.us") &&
                                                                        com.wa.beastclient.core.service.canMentionAll(groupMembers.size, isSelfGroupAdmin)
                                                                ),
                                                                color = colors.accentGreen
                                                            ),
                                                            maxLines = 6,
                                                            keyboardOptions = KeyboardOptions(
                                                                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                                                                imeAction = if (stealthConfig.enterIsSend) ImeAction.Send else ImeAction.Default
                                                            ),
                                                            keyboardActions = KeyboardActions(
                                                                onSend = { sendCurrentDraft() }
                                                            ),
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .appendTextContextMenuComponents {
                                                                    if (clipboardImage(context) != null) {
                                                                        item(
                                                                            key = "wupp_paste_image",
                                                                            label = context.getString(R.string.chat_paste_image)
                                                                        ) {
                                                                            clipboardImage(context)?.let { (uri, mime) ->
                                                                                handleKeyboardImage(uri, mime) {}
                                                                            }
                                                                            close()
                                                                        }
                                                                    }
                                                                }
                                                                .focusRequester(draftFocusRequester)
                                                        )
                                                    }
                                                }
                                                if (attachInsideField && !isChannel) {
                                                    attachButton(Modifier, true)
                                                }
                                                // Stickers and GIFs can't go to a channel; the keyboard's emoji still can.
                                                if (!isChannel) IconButton(
                                                    enabled = canSendOutbound,
                                                    onClick = {
                                                        if (showEmojiPicker) {
                                                            holdDockForIme = true
                                                            showEmojiPicker = false
                                                            draftFocusRequester.requestFocus()
                                                            keyboardController?.show()
                                                        } else {
                                                            showAttachTray = false
                                                            holdDockForIme = false
                                                            showEmojiPicker = true
                                                            keyboardController?.hide()
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    if (showEmojiPicker) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Keyboard,
                                                            contentDescription = stringResource(R.string.chat_switch_to_keyboard),
                                                            tint = colors.brightGreen,
                                                            modifier = Modifier.size(21.dp)
                                                        )
                                                    } else {
                                                        ComposerStickerIcon(
                                                            tint = colors.textPrimary.copy(alpha = 0.86f),
                                                            modifier = Modifier.size(21.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        // While you hold the mic: timer and "Slide to cancel" over the field.
                                        if (voiceHold.holding) {
                                            VoiceHoldStrip(
                                                state = voiceHold,
                                                elapsedSec = recordingElapsedSec,
                                                isRtl = voiceHoldRtl,
                                                cancelDistancePx = voiceHoldCancelPx,
                                                modifier = Modifier
                                                    .matchParentSize()
                                                    .background(composerPillColor)
                                            )
                                        }
                                    }

                                    // Far right: camera and mic when empty, a green send button when typing.
                                    val fabMotion = MaterialTheme.motionScheme
                                    AnimatedContent(
                                        targetState = hasDraftText,
                                        transitionSpec = {
                                            (scaleIn(
                                                animationSpec = fabMotion.fastSpatialSpec(),
                                                initialScale = 0.78f
                                            ) + fadeIn(fabMotion.fastEffectsSpec())) togetherWith
                                                (scaleOut(
                                                    animationSpec = fabMotion.fastEffectsSpec(),
                                                    targetScale = 0.78f
                                                ) + fadeOut(fabMotion.fastEffectsSpec())) using
                                                SizeTransform(clip = false)
                                        },
                                        label = "composer_right_actions"
                                    ) { typing ->
                                        if (typing) {
                                            val sendInteraction = remember { MutableInteractionSource() }
                                            val sendPressed by sendInteraction.collectIsPressedAsState()
                                            val sendMorphShape = com.wa.beastclient.ui.components.rememberFabMorphShape(
                                                active = sendPressed,
                                                endPolygon = androidx.compose.material3.MaterialShapes.SoftBurst
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(GlassButtonSize)
                                                    .expressivePressScale(sendInteraction, pressedScale = 0.88f)
                                                    .clip(sendMorphShape)
                                                    .background(if (canSendOutbound) colors.brightGreen else colors.textSecondary)
                                                    .combinedClickable(
                                                        enabled = canSendOutbound,
                                                        interactionSource = sendInteraction,
                                                        indication = null,
                                                        onClick = {
                                                            runWithOutboundGuard {
                                                                scrollToBottomPending = true
                                                                val (wireText, explicitCsv) = buildOutboundMentionPayload(
                                                                    draftValue.text,
                                                                    pendingMentions
                                                                )
                                                                viewModel.sendText(
                                                                    chatJid = chatJid,
                                                                    text = wireText,
                                                                    quoted = replyTarget,
                                                                    ghostMentionEveryone = ghostMentionEveryone,
                                                                    allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                                                    explicitMentionsCsv = explicitCsv,
                                                                    linkPreview = activeDraftLinkPreview
                                                                )
                                                                draftValue = TextFieldValue("")
                                                                draftLinkPreview = null
                                                                dismissedLinkUrl = null
                                                                pendingMentions.clear()
                                                                viewModel.saveChatDraft(chatJid, "")
                                                                replyTarget = null
                                                                ghostMentionEveryone = false
                                                                scope.launch { scrollToNewest() }
                                                            }
                                                        },
                                                        onLongClick = {
                                                            // Typed something: pick a day and time on wheels for it.
                                                            // Channel posts can't be scheduled from Wupp.
                                                            if (!isChannel) {
                                                                editingScheduledMessage = null
                                                                if (draftValue.text.isNotBlank()) showQuickSchedule = true
                                                                else showScheduleDialog = true
                                                            }
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                                    contentDescription = appString(R.string.chat_sticker_send),
                                                    tint = if (canSendOutbound) colors.brightGreen.contrastingContentColor() else Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else if (!isChannel) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                // Next to the mic: the camera by default, (+) when swapped.
                                                when {
                                                    !swapCameraAndAttach -> cameraButton(Modifier.alpha(voiceHoldChromeAlpha))
                                                    !attachInsideField -> attachButton(Modifier.alpha(voiceHoldChromeAlpha), false)
                                                }
                                                val micInteraction = remember { MutableInteractionSource() }
                                                val recordVoiceLabel = stringResource(R.string.chat_record_voice_note)
                                                // Hold to record, let go to send, slide to cancel, slide up to lock.
                                                // Scheduling, which used to be on a long press here, is in the (+) tray.
                                                Box(
                                                    modifier = Modifier
                                                        .size(GlassButtonSize)
                                                        .semantics {
                                                            role = Role.Button
                                                            contentDescription = recordVoiceLabel
                                                            if (canSendOutbound) {
                                                                onClick(label = recordVoiceLabel) {
                                                                    startHandsFreeVoice()
                                                                    true
                                                                }
                                                            }
                                                        }
                                                        .voiceHoldGesture(
                                                            state = voiceHold,
                                                            enabled = canSendOutbound,
                                                            isRtl = voiceHoldRtl,
                                                            cancelDistancePx = voiceHoldCancelPx,
                                                            lockDistancePx = voiceHoldLockPx,
                                                            interactionSource = micInteraction,
                                                            handlers = { voiceHoldHandlers.value }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    val micModifier = Modifier
                                                        .matchParentSize()
                                                        .expressivePressScale(micInteraction, pressedScale = 0.88f)
                                                        .graphicsLayer { alpha = if (voiceHold.holding) 0f else 1f }
                                                    val micIcon: @Composable (Color) -> Unit = { tint ->
                                                        Icon(
                                                            imageVector = Icons.Rounded.Mic,
                                                            contentDescription = null,
                                                            tint = tint,
                                                            modifier = Modifier.size(23.dp)
                                                        )
                                                    }
                                                    if (stealthConfig.classicFlatLook) {
                                                        Box(modifier = micModifier, contentAlignment = Alignment.Center) {
                                                            micIcon(if (canSendOutbound) colors.textPrimary else colors.textSecondary)
                                                        }
                                                    } else {
                                                        // Green glass like the send button it turns into.
                                                        val micFill = if (canSendOutbound) colors.brightGreen else colors.textSecondary
                                                        WuppGlassTintedCircle(
                                                            color = micFill,
                                                            modifier = micModifier,
                                                            backdropState = wallpaperBackdropState
                                                        ) { micIcon(micFill.contrastingContentColor()) }
                                                    }
                                                    if (voiceHold.holding) {
                                                        VoiceHoldMicOverlay(
                                                            state = voiceHold,
                                                            isRtl = voiceHoldRtl,
                                                            cancelDistancePx = voiceHoldCancelPx,
                                                            lockDistancePx = voiceHoldLockPx
                                                        )
                                                    }
                                                    VoiceHoldTip(voiceHold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Sleek Dark Attachment Sheet docked directly beneath the composer
                val trayMotion = MaterialTheme.motionScheme
                androidx.compose.animation.AnimatedVisibility(
                    visible = showAttachTray && !isRecordingVoice,
                    enter = WuppMotion.riseFromBottomEnter(WuppMotion.LONG_MS, chatReducedMotion),
                    exit = WuppMotion.sinkToBottomExit(WuppMotion.LONG_MS, chatReducedMotion)
                ) {
                    val sheetBg = if (colors.isDark) Color(0xFF0A0C0E) else colors.appSurface
                    val tileBg = if (colors.isDark) Color(0xFF161A1D) else Color(0xFFF0F3F6)
                    val tileBorder = if (colors.isDark) Color(0xFF23282D) else Color(0xFFE1E6EB)
                    val labelColor = if (colors.isDark) Color(0xFFB8C0C7) else colors.textSecondary

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(sheetBg)
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        // Top row: three quick tools, a round button with its name underneath.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Pill 1: Schedule message
                            ComposerQuickPill(
                                icon = Icons.Rounded.Schedule,
                                iconTint = AttachTint.Schedule,
                                label = appString(R.string.chat_schedule_nmessage),
                                pillBg = tileBg,
                                pillBorder = tileBorder,
                                labelColor = labelColor,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showAttachTray = false
                                    editingScheduledMessage = null
                                    showScheduleDialog = true
                                }
                            )
                            // Pill 2: Media Quality toggle (HD / Original / Standard)
                            val qualityShort = when (qualityMode) {
                                OutboundQualityMode.HD -> appString(R.string.chat_hd_quality)
                                OutboundQualityMode.ORIGINAL -> appString(R.string.chat_quality_original_short)
                                OutboundQualityMode.STANDARD -> appString(R.string.chat_quality_standard_short)
                                else -> qualityMode.label
                            }
                            val qualityTint = if (qualityMode == OutboundQualityMode.STANDARD) AttachTint.Idle else AttachTint.Quality
                            ComposerQuickPill(
                                icon = Icons.Rounded.HighQuality,
                                iconTint = qualityTint,
                                label = qualityShort,
                                pillBg = tileBg,
                                pillBorder = if (qualityMode != OutboundQualityMode.STANDARD) qualityTint.copy(alpha = 0.45f) else tileBorder,
                                labelColor = labelColor,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    qualityMode = when (qualityMode) {
                                        OutboundQualityMode.HD -> OutboundQualityMode.ORIGINAL
                                        OutboundQualityMode.ORIGINAL -> OutboundQualityMode.STANDARD
                                        else -> OutboundQualityMode.HD
                                    }
                                    Toast.makeText(context, appString(R.string.chat_media_quality, qualityMode.label), Toast.LENGTH_SHORT).show()
                                }
                            )
                            // Pill 3: Group @everyone silent mention OR Scheduled list
                            if (chat?.isGroup == true) {
                                ComposerQuickPill(
                                    icon = Icons.Rounded.AlternateEmail,
                                    iconTint = if (ghostMentionEveryone) colors.accentGreen else AttachTint.Idle,
                                    label = appString(R.string.chat_silent_everyone),
                                    pillBg = tileBg,
                                    pillBorder = if (ghostMentionEveryone) colors.accentGreen.copy(alpha = 0.50f) else tileBorder,
                                    labelColor = labelColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = { ghostMentionEveryone = !ghostMentionEveryone }
                                )
                            } else {
                                ComposerQuickPill(
                                    icon = Icons.Rounded.EventNote,
                                    iconTint = AttachTint.Scheduled,
                                    label = appString(R.string.chat_scheduled_nqueue),
                                    pillBg = tileBg,
                                    pillBorder = tileBorder,
                                    labelColor = labelColor,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        showAttachTray = false
                                        showScheduledSheet = true
                                    }
                                )
                            }
                        }

                        // Attachments: four per row, each with its own color.
                        val attachItems = listOf(
                            ComposerAttachItem(WuppGlyphs.AttachGallery, appString(R.string.chat_gallery), AttachTint.Gallery) {
                                showAttachTray = false
                                AppLockManager.suspendNextBackgroundLock()
                                pickVisualMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            ComposerAttachItem(
                                WuppGlyphs.AttachCamera,
                                appString(R.string.chat_camera),
                                AttachTint.Camera,
                                onLongClick = { openCameraOrRequestPermission(video = true) }
                            ) { openCameraOrRequestPermission() },
                            ComposerAttachItem(WuppGlyphs.AttachDocument, appString(R.string.contact_info_document), AttachTint.Document) {
                                showAttachTray = false
                                AppLockManager.suspendNextBackgroundLock()
                                pickMediaLauncher.launch("*/*")
                            },
                            ComposerAttachItem(WuppGlyphs.AttachLocation, appString(R.string.chat_location), AttachTint.Location) {
                                showAttachTray = false
                                showShareLocationSheet = true
                            },
                            ComposerAttachItem(WuppGlyphs.AttachContact, appString(R.string.chat_attach_contact), AttachTint.Contact) {
                                showAttachTray = false
                                showInAppContactPicker = true
                            },
                            ComposerAttachItem(WuppGlyphs.AttachPoll, appString(R.string.poll_label), AttachTint.Poll) {
                                showAttachTray = false
                                showCreatePollDialog = true
                            },
                            ComposerAttachItem(WuppGlyphs.AttachAudio, appString(R.string.ui_contact_info_audio), AttachTint.Audio) {
                                showAttachTray = false
                                AppLockManager.suspendNextBackgroundLock()
                                pickAudioLauncher.launch("audio/*")
                            }
                            // Stickers open from the emoji button; this chat's wallpaper and privacy
                            // live in the chat menu (and the chat list's long-press), like WhatsApp.
                        ) + listOfNotNull(
                            // Optional shortcut to this chat's privacy controls (#768), off by default.
                            if (stealthConfig.privacyInAttachMenu) {
                                ComposerAttachItem(WuppGlyphs.AttachPrivacy, appString(R.string.chat_privacy), AttachTint.Privacy) {
                                    showAttachTray = false
                                    showGhostOverrideSheet = true
                                }
                            } else null
                        )
                        attachItems.chunked(ATTACH_TILES_PER_ROW).forEach { rowItems ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                rowItems.forEach { item ->
                                    ComposerAttachTile(
                                        icon = item.icon,
                                        iconTint = item.tint,
                                        label = item.label,
                                        tileBg = tileBg,
                                        tileBorder = tileBorder,
                                        labelColor = labelColor,
                                        modifier = Modifier.weight(1f),
                                        onLongClick = item.onLongClick,
                                        onClick = item.onClick
                                    )
                                }
                                repeat(ATTACH_TILES_PER_ROW - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Native Keyboard-Height Emoji & Sticker Dock (with WhatsApp vertical stretch expansion)
                val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
                val standardDockDp = minOf(rememberedKeyboardDp, maxLandscapeDockDp)
                val expandedDockDp = (screenHeightDp * 0.72f).coerceIn(460.dp, 640.dp)
                val desiredDockDp = if (isDockExpanded) expandedDockDp else standardDockDp
                val targetDockDp = if (showEmojiPicker || holdDockForIme) {
                    (desiredDockDp - imeExclusiveDp).coerceAtLeast(0.dp)
                } else {
                    0.dp
                }
                val animatedDockDp by animateDpAsState(
                    targetValue = targetDockDp,
                    // Snaps while the keyboard is taking over, so the two never fight over the space.
                    animationSpec = if (imeExclusivePx > 0 || holdDockForIme) {
                        WuppMotion.none()
                    } else {
                        WuppMotion.move(WuppMotion.MEDIUM_MS)
                    },
                    label = "emoji_dock_height"
                )
                if (showEmojiPicker || animatedDockDp > 0.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(animatedDockDp)
                            .clipToBounds()
                    ) {
                        if (showEmojiPicker) {
                            val recentGifs by viewModel.recentGifs.collectAsStateWithLifecycle()
                            ChatEmojiPickerDock(
                                dockHeight = desiredDockDp,
                                colors = colors,
                                isExpanded = isDockExpanded,
                                onToggleExpand = { isDockExpanded = !isDockExpanded },
                                onExpand = { isDockExpanded = true },
                                onCollapse = { isDockExpanded = false },
                                onDismiss = {
                                    showEmojiPicker = false
                                    isDockExpanded = false
                                },
                                onEmojiSelected = { emoji ->
                                    draftValue = insertTextAtSelection(draftValue, emoji)
                                },
                                onBackspace = {
                                    draftValue = deleteBeforeSelection(draftValue)
                                },
                                recentGifs = recentGifs,
                                onGifSelected = { gif ->
                                    runWithOutboundGuard {
                                        viewModel.sendGifMessage(
                                            chatJid,
                                            File(gif.localMediaPath.orEmpty()),
                                            durationSec = gif.durationSec,
                                            allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                            quoted = replyTarget,
                                            source = gif
                                        )
                                        replyTarget = null
                                    }
                                },
                                recentStickers = recentStickers,
                                favoriteStickers = favoriteStickers,
                                favoriteStickerKeys = favoriteStickerKeys,
                                cuppyStickers = cuppyStickers,
                                customStickers = customStickers,
                                onStickerSelected = { stickerMsg ->
                                    val path = stickerMsg.localMediaPath
                                    if (!path.isNullOrBlank()) {
                                        val file = File(path)
                                        if (file.exists() && file.length() > 0L) {
                                            val (soundPath, soundMime, soundDur) = viewModel.resolveStickerSoundForSend(stickerMsg)
                                            sendStickerWithConfirm(
                                                file = file,
                                                soundPath = soundPath.orEmpty(),
                                                soundMimeType = soundMime.orEmpty(),
                                                soundDurationSec = soundDur,
                                                source = stickerMsg
                                            )
                                        }
                                    }
                                },
                                onSendBuiltinSticker = { builtinSticker ->
                                    sendStickerWithConfirm(builtinSticker.file)
                                },
                                onSendCustomSticker = { customSticker ->
                                    val file = File(customSticker.filePath)
                                    if (file.exists() && file.length() > 0L) {
                                        sendStickerWithConfirm(
                                            file = file,
                                            soundPath = customSticker.soundPath,
                                            soundMimeType = customSticker.soundMimeType,
                                            soundDurationSec = customSticker.soundDurationSec
                                        )
                                    }
                                },
                                onDeleteCustomSticker = { customSticker ->
                                    viewModel.deleteCustomSticker(customSticker.id)
                                },
                                onToggleFavorite = { stickerMsg ->
                                    viewModel.toggleFavoriteSticker(stickerMsg)
                                },
                                onCreateSticker = {
                                    showStickerStudioDialog = true
                                },
                                onStickerTabShown = { viewModel.fetchSyncedFavoriteStickers() }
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

    // Per-Chat Quick Controls & Privacy Sheet
    if (showGhostOverrideSheet) {
        val chatSavedCount = remember(deletedHistory, editedHistory, chatJid) {
            (deletedHistory.asSequence().filter { it.chatJid == chatJid }.map { it.id } +
                editedHistory.asSequence().filter { it.chatJid == chatJid }.map { it.id }).toSet().size
        }
        PerChatQuickControlsSheet(
            chat = chat,
            chatJid = chatJid,
            effectivePrivacy = effectivePrivacy,
            stealthConfig = stealthConfig,
            savedHistoryCount = chatSavedCount,
            onSavePrivacyOverride = { sendRead, sendPlayed, sendTyping ->
                viewModel.saveChatPrivacyOverride(chatJid, sendRead, sendPlayed, sendTyping)
            },
            onClearPrivacyOverride = { viewModel.clearChatPrivacyOverride(chatJid) },
            onSetGalleryVisibility = { overrideVisible ->
                viewModel.setChatMediaVisibility(chatJid, overrideVisible)
            },
            onTogglePin = { chat?.let { viewModel.togglePinChat(it) } },
            onToggleMute = { chat?.let { viewModel.muteChats(listOf(it.jid), !it.isMuted) } },
            onToggleFavorite = { chat?.let { viewModel.toggleFavoriteChat(it) } },
            onToggleLock = {
                chat?.let {
                    // Locking the chat you're in keeps it open until Wupp goes to the background (#649).
                    if (!it.isLocked) {
                        com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(chatJid)
                        com.wa.beastclient.domain.security.AppLockManager.markChatUnlocked(it.jid)
                    }
                    viewModel.setChatLock(it.jid, !it.isLocked)
                }
            },
            onOpenWallpaper = { showWallpaperDialog = true },
            onOpenChatHistory = { showChatHistorySheet = true },
            onSetHideChatNames = { enabled -> viewModel.setChatHideNames(chatJid, enabled) },
            onSetHideChatDps = { enabled -> viewModel.setChatHideDps(chatJid, enabled) },
            onSetTextDirection = { mode -> viewModel.setPerChatTextDirection(chatJid, mode) },
            onSetHideChatNamesAndDps = { enabled -> viewModel.setChatHideNamesAndDps(chatJid, enabled) },
            onSetKeepHistory = { keep -> viewModel.setChatKeepsHistory(chatJid, keep) },
            contactsByJid = contactsByJid,
            lidToPn = lidToPnMap,
            onDismiss = { showGhostOverrideSheet = false }
        )
    }

    if (showStickerStudioDialog) {
        StickerStudioDialog(
            canSendNow = canSendOutbound,
            onSaveToPack = { bmp, label, soundUri -> viewModel.saveCustomSticker(bmp, label, soundUri) },
            onSaveAndSend = { bmp, label, soundUri ->
                runWithOutboundGuard {
                    viewModel.saveCustomStickerAndSend(
                        chatJid = chatJid,
                        bitmap = bmp,
                        label = label,
                        soundUri = soundUri,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag,
                        quoted = replyTarget
                    )
                    replyTarget = null
                }
            },
            onDismiss = { showStickerStudioDialog = false }
        )
    }

    activeStickerActionMsg?.let { stickerMsg ->
        val file = stickerMsg.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        val isFav = isStickerMatchedByFavoriteKeys(
            sha256 = stickerMsg.mediaSha256,
            localPath = stickerMsg.localMediaPath,
            messageId = stickerMsg.id,
            favoriteKeys = favoriteStickerKeys
        )

        AlertDialog(
            onDismissRequest = { activeStickerActionMsg = null },
            title = {
                Text(
                    text = stringResource(R.string.ui_chat_sticker),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (file != null) {
                        AnimatedStickerImage(
                            file = file,
                            contentDescription = appString(R.string.chat_sticker_preview),
                            maxDecodeDimPx = 512,
                            modifier = Modifier.size(160.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.toggleFavoriteSticker(stickerMsg)
                            activeStickerActionMsg = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.pillActiveBg,
                            contentColor = colors.brightGreen
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = null,
                            tint = if (isFav) colors.brightGreen else colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isFav) appString(R.string.chat_peek_remove_favorite) else appString(R.string.chat_peek_add_favorite),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeStickerActionMsg = null }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (showChatHistorySheet) {
        LaunchedEffect(deletedHistory, editedHistory) {
            val histJids = (deletedHistory + editedHistory)
                .asSequence()
                .filter { it.chatJid == chatJid && !it.isFromMe }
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
            initialChatJid = chatJid,
            onJumpToChat = { targetJid ->
                if (targetJid != chatJid) onOpenContactInfo(targetJid)
            },
            onDeleteEntry = { viewModel.deleteMessageHistoryItem(it) },
            onClearAll = { scoped -> viewModel.clearAllMessageHistory(scoped) },
            onDismiss = { showChatHistorySheet = false },
            participantMeta = participantMeta,
            contacts = allContacts,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }

    if (showWallpaperDialog) {
        val chatTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        WallpaperPickerDialog(
            currentUri = stealthConfig.chatWallpaperUri,
            currentDim = stealthConfig.chatWallpaperDim,
            showDoodleOnPresets = stealthConfig.chatWallpaperShowDoodle,
            currentScale = stealthConfig.chatWallpaperScale,
            currentOffsetX = stealthConfig.chatWallpaperOffsetX,
            currentOffsetY = stealthConfig.chatWallpaperOffsetY,
            onSelectUri = { viewModel.setChatWallpaper(it) },
            onPickCustomImage = { viewModel.importChatWallpaperFromUri(it) },
            onDimChange = { viewModel.setChatWallpaperDim(it) },
            onToggleDoodle = { viewModel.setChatWallpaperShowDoodle(it) },
            onPositionChange = { scale, ox, oy -> viewModel.setChatWallpaperPosition(scale, ox, oy) },
            onDismiss = { showWallpaperDialog = false },
            chatTitle = chatTitle,
            hasChatOverride = hasChatWallpaperOverride,
            chatUri = effectiveWallpaper.uri,
            chatDim = effectiveWallpaper.dim,
            chatShowDoodle = effectiveWallpaper.showDoodle,
            chatScale = effectiveWallpaper.scale,
            chatOffsetX = effectiveWallpaper.offsetXFraction,
            chatOffsetY = effectiveWallpaper.offsetYFraction,
            onSelectChatUri = { viewModel.setPerChatWallpaper(chatJid, it) },
            onPickChatCustomImage = { viewModel.importPerChatWallpaperFromUri(chatJid, it) },
            onChatDimChange = { viewModel.setPerChatWallpaperDim(chatJid, it) },
            onToggleChatDoodle = { viewModel.setPerChatWallpaperShowDoodle(chatJid, it) },
            onChatPositionChange = { scale, ox, oy -> viewModel.setPerChatWallpaperPosition(chatJid, scale, ox, oy) },
            onResetChatToGlobal = { viewModel.clearPerChatWallpaper(chatJid) }
        )
    }

    if (showScheduleDialog) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ScheduleMessageDialog(
            chatJid = chatJid,
            chatTitle = resolvedTitle,
            initialMessage = editingScheduledMessage,
            initialText = if (editingScheduledMessage == null) draftValue.text else "",
            colors = colors,
            onDismiss = {
                showScheduleDialog = false
                editingScheduledMessage = null
            },
            onSave = { typed ->
                // #707: keep @mentions picked in the composer, and @all / @everyone in groups.
                val fromDraft = editingScheduledMessage == null
                val (wireText, pickedCsv) = buildOutboundMentionPayload(
                    typed.text,
                    if (fromDraft) pendingMentions else emptyMap()
                )
                val msg = typed.withMentions(
                    wireText = wireText,
                    pickedMentionsCsv = pickedCsv,
                    everyoneFromComposer = fromDraft && ghostMentionEveryone
                )
                if (editingScheduledMessage != null) {
                    viewModel.updateScheduledMessage(msg)
                } else {
                    viewModel.scheduleMessage(msg)
                    if (draftValue.text.isNotBlank() && draftValue.text == typed.text) {
                        draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                        pendingMentions.clear()
                        ghostMentionEveryone = false
                    }
                }
                showScheduleDialog = false
                editingScheduledMessage = null
            }
        )
    }

    if (showQuickSchedule) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        QuickScheduleSheet(
            colors = colors,
            onDismiss = { showQuickSchedule = false },
            onSchedule = { epochMs ->
                val text = draftValue.text.trim()
                if (text.isNotEmpty()) {
                    // #707: send the @mentions picked in the composer, like the Send button does.
                    val (wireText, pickedCsv) = buildOutboundMentionPayload(text, pendingMentions)
                    viewModel.scheduleMessage(
                        com.wa.beastclient.domain.scheduling.ScheduledMessage(
                            chatJid = chatJid,
                            chatTitle = resolvedTitle,
                            text = text,
                            scheduledEpochMs = epochMs
                        ).withMentions(
                            wireText = wireText,
                            pickedMentionsCsv = pickedCsv,
                            everyoneFromComposer = ghostMentionEveryone
                        )
                    )
                    pendingMentions.clear()
                    ghostMentionEveryone = false
                    draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                    viewModel.saveChatDraft(chatJid, "")
                    Toast.makeText(
                        context,
                        appString(
                            R.string.quick_schedule_done,
                            android.text.format.DateUtils.formatDateTime(
                                context,
                                epochMs,
                                android.text.format.DateUtils.FORMAT_SHOW_DATE or
                                    android.text.format.DateUtils.FORMAT_SHOW_TIME or
                                    android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                            )
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                showQuickSchedule = false
            }
        )
    }

    if (showScheduledSheet) {
        val resolvedTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ScheduledMessagesSheet(
            filterChatJid = chatJid,
            filterChatTitle = resolvedTitle,
            colors = colors,
            onDismiss = { showScheduledSheet = false },
            onOpenComposer = { _, _ ->
                editingScheduledMessage = null
                showScheduleDialog = true
            },
            onEditMessage = { msg ->
                editingScheduledMessage = msg
                showScheduleDialog = true
            },
            onPauseMessage = { viewModel.pauseScheduledMessage(it) },
            onResumeMessage = { viewModel.resumeScheduledMessage(it) },
            onDeleteMessage = { viewModel.deleteScheduledMessage(it) },
            onRetryMessage = { viewModel.retryScheduledMessage(it) }
        )
    }

    if (showInAppContactPicker) {
        val allContactsList by viewModel.allContacts.collectAsStateWithLifecycle(initialValue = emptyList())
        val allChatsList by viewModel.allChats.collectAsStateWithLifecycle(initialValue = emptyList())
        val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
        InAppContactPickerSheet(
            colors = colors,
            contacts = allContactsList,
            chats = allChatsList,
            ownJid = bridgeStatus.ownJid,
            onRequestPermission = {
                contactPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            onDismiss = { showInAppContactPicker = false },
            onContactSelected = { preview ->
                showInAppContactPicker = false
                pendingShareContact = preview
            }
        )
    }

    pendingShareContact?.let { contact ->
        SendContactPreviewDialog(
            contact = contact,
            colors = colors,
            onDismiss = { pendingShareContact = null },
            onSend = { confirmedContact ->
                pendingShareContact = null
                runWithOutboundGuard {
                    scrollToBottomPending = true
                    val phones = if (confirmedContact.allPhones.isNotEmpty()) {
                        val chosen = confirmedContact.allPhones.firstOrNull { it.first == confirmedContact.phoneNumber }
                        val rest = confirmedContact.allPhones.filter { it.first != confirmedContact.phoneNumber }
                        if (chosen != null) listOf(chosen) + rest else confirmedContact.allPhones
                    } else if (confirmedContact.phoneNumber.isNotBlank()) {
                        listOf(confirmedContact.phoneNumber to confirmedContact.phoneTypeLabel)
                    } else {
                        emptyList()
                    }
                    val vcard = ContactSharingHelper.buildVCard(confirmedContact.displayName, phones)
                    viewModel.sendContact(
                        chatJid = chatJid,
                        displayName = confirmedContact.displayName,
                        phoneNumber = confirmedContact.phoneNumber,
                        vcard = vcard,
                        quoted = replyTarget,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag
                    )
                    replyTarget = null
                    draftValue = androidx.compose.ui.text.input.TextFieldValue("")
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }

    // Replies to a community announcement (#395). Local only: these messages are already synced.
    announcementThreadTarget?.let { root ->
        val replies = announcementReplies[root.id].orEmpty().sortedBy { it.timestamp }
        val threadUse24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
        ModalBottomSheet(
            onDismissRequest = { announcementThreadTarget = null },
            containerColor = if (colors.isDark) Color(0xFF121518) else colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.announcement_replies_count, replies.size, replies.size),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = root.body.ifBlank { appString(R.string.chat_quoted_message) },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(colors.textSecondary.copy(alpha = 0.10f))
                        .padding(10.dp)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(replies.size, key = { replies[it].id }) { i ->
                        val r = replies[i]
                        val who = if (r.isFromMe) {
                            appString(R.string.ui_call_you)
                        } else if (stealthConfig.hidesNamesIn(chatJid)) {
                            appString(R.string.chat_member)
                        } else {
                            resolveSenderDisplayInfo(
                                rawJidOrText = r.senderJid,
                                explicitName = r.senderName,
                                isSelf = false,
                                participantMeta = participantMeta,
                                chatsByJid = chatsByJid,
                                senderPushByJid = senderPushByJid
                            ).primary.ifBlank { r.senderName.ifBlank { appString(R.string.chat_member) } }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Large))
                                .background(if (colors.isDark) Color(0xFF1E2327) else colors.pillInactiveBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = who,
                                    color = colors.brightGreen,
                                    fontSize = WuppTextSize.BodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatMessageClock(r.timestamp, includeSeconds = false, use24Hour = threadUse24h),
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Caption
                                )
                            }
                            Text(
                                text = r.body.ifBlank { threadReplyFallbackText(r) },
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body
                            )
                        }
                    }
                }
            }
        }
    }

    // Message Reactions Details Sheet ("Who reacted" — 100% local Room DB, zero extra server calls)
    callBackConfirmIsVideo?.let { preferVideo ->
        val hideNames = stealthConfig.hidesNamesIn(chatJid)
        val hideDps = stealthConfig.hidesDpsIn(chatJid)
        val sheetName = remember(chat?.name, chatJid, hideNames) {
            StealthMatrixManager.maskChatTitleIfHidden(
                rawTitle = chat?.name?.ifBlank { chatJid.substringBefore("@") } ?: chatJid.substringBefore("@"),
                isGroup = chat?.isGroup == true,
                isChannel = isChannel,
                hideNames = hideNames
            )
        }
        CallBackConfirmSheet(
            name = sheetName,
            preferVideo = preferVideo,
            avatar = {
                ContactAvatar(
                    jid = chatJid,
                    avatarPath = if (hideDps) null else chat?.avatarPath,
                    isGroup = chat?.isGroup == true,
                    size = 64.dp,
                    initialChar = if (hideDps || hideNames) null else extractAvatarInitialChar(chat?.name.orEmpty()),
                    hideAvatar = hideDps
                )
            },
            onCall = { isVideo ->
                callBackConfirmIsVideo = null
                initiateCall(isVideo)
            },
            onDismiss = { callBackConfirmIsVideo = null }
        )
    }

    reactionDetailsTarget?.let { target ->
        // Wait for the first read of the reactor list (a quick local query) before showing the
        // sheet, so it opens at its real height instead of growing after it has slid up.
        val loadedReactions by remember(target.id) {
            viewModel.observeReactionsFor(target.id)
        }.collectAsStateWithLifecycle<List<MessageReactionEntity>?>(initialValue = null)
        val storedReactions = loadedReactions ?: return@let
        val effectiveReactions = remember(storedReactions, target.reactionSummary, participantMeta, bridgeStatus.ownJid, bridgeStatus.ownLid) {
            if (storedReactions.isNotEmpty()) {
                ParticipantDisplayResolver.deduplicateReactions(
                    reactions = storedReactions,
                    participantMeta = participantMeta,
                    lidToPn = WaRealtimeService.persistedLidToPn,
                    ownJid = bridgeStatus.ownJid,
                    ownLid = bridgeStatus.ownLid
                )
            } else {
                target.reactionSummary
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                    .mapIndexed { idx, emoji ->
                        MessageReactionEntity(
                            messageId = target.id,
                            actor = "${MessageReactionEntity.LEGACY_PREFIX}$idx:$emoji",
                            emoji = emoji,
                            updatedAt = 0L
                        )
                    }
            }
        }
        LaunchedEffect(target.id, storedReactions) {
            val actorJids = storedReactions
                .asSequence()
                .map { it.actor.trim() }
                .filter {
                    it.contains("@") &&
                        it != MessageReactionEntity.ME_ACTOR &&
                        !it.startsWith(MessageReactionEntity.LEGACY_PREFIX)
                }
                .distinct()
                .toList()
            if (actorJids.isNotEmpty()) {
                viewModel.resolveParticipantsLocally(actorJids, forceRefreshUnresolved = true)
            }
        }
        val groupedCounts = remember(effectiveReactions) {
            effectiveReactions.groupingBy { it.emoji }.eachCount().entries.toList()
        }
        var selectedEmojiFilter by remember(target.id) { mutableStateOf<String?>(null) }
        var showSheetQuickReact by remember(target.id) { mutableStateOf(false) }
        val visibleReactions = remember(effectiveReactions, selectedEmojiFilter) {
            val f = selectedEmojiFilter
            if (f == null) effectiveReactions else effectiveReactions.filter { it.emoji == f }
        }
        LaunchedEffect(effectiveReactions.size) {
            if (selectedEmojiFilter != null && effectiveReactions.none { it.emoji == selectedEmojiFilter }) {
                selectedEmojiFilter = null
            }
        }
        val sheetBg = if (colors.isDark) Color(0xFF121518) else colors.elevatedBar
        val chipBg = if (colors.isDark) Color(0xFF252A2E) else colors.pillInactiveBg
        val chipSelectedBg = if (colors.isDark) Color(0xFF353C42) else colors.pillActiveBg

        // The reactor list loads a moment after the sheet opens, so a half-open first stop
        // would leave it cut off. Open straight to full content height, like WhatsApp.
        ModalBottomSheet(
            onDismissRequest = { reactionDetailsTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = sheetBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val totalCount = effectiveReactions.size
                Text(
                    text = if (totalCount == 1) appString(R.string.chat_1_reaction) else appString(R.string.chat_reactions, totalCount),
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quick-react toggle chip (add or switch your own reaction)
                    if (!isChannel && !isGroupComposerBlocked) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .widthIn(min = 58.dp)
                                .clip(CircleShape)
                                .background(if (showSheetQuickReact) chipSelectedBg else chipBg)
                                .clickable { showSheetQuickReact = !showSheetQuickReact }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddReaction,
                                contentDescription = appString(R.string.chat_add_reaction),
                                tint = colors.textPrimary.copy(alpha = 0.88f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (groupedCounts.size > 1) {
                        val isAll = selectedEmojiFilter == null
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (isAll) chipSelectedBg else chipBg)
                                .clickable { selectedEmojiFilter = null }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = appString(R.string.chat_all, totalCount),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }

                    groupedCounts.forEach { (emoji, count) ->
                        val selected = selectedEmojiFilter == emoji || (groupedCounts.size == 1 && selectedEmojiFilter == null)
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (selected) chipSelectedBg else chipBg)
                                .clickable {
                                    selectedEmojiFilter = if (selectedEmojiFilter == emoji) null else emoji
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(text = emoji, fontSize = WuppTextSize.TitleLarge)
                            Text(
                                text = count.toString(),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(visible = showSheetQuickReact) {
                    val quickList = stealthConfig.quickReactionEmojis.ifEmpty {
                        StealthMatrixManager.DEFAULT_QUICK_REACTIONS
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.XLarge))
                            .background(chipBg)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickList.forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = WuppTextSize.HeadlineLarge,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        runWithOutboundGuard {
                                            viewModel.sendReaction(chatJid, target, emoji)
                                        }
                                        showSheetQuickReact = false
                                    }
                                    .padding(6.dp)
                            )
                        }
                    }
                }

                if (visibleReactions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_chat_no_reactions_yet),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        visibleReactions.forEach { item ->
                            val isLegacy = item.actor.startsWith(MessageReactionEntity.LEGACY_PREFIX)
                            val reactorInfo = if (!isLegacy) {
                                ParticipantDisplayResolver.resolve(
                                    rawJidOrText = item.actor,
                                    explicitName = "",
                                    isSelf = item.actor == MessageReactionEntity.ME_ACTOR,
                                    ownJid = bridgeStatus.ownJid,
                                    ownLid = bridgeStatus.ownLid,
                                    participantMeta = participantMeta,
                                    chatsByJid = chatsByJid,
                                    contactsByJid = contactsByJid,
                                    senderPushByJid = senderPushByJid,
                                    lidToPn = WaRealtimeService.persistedLidToPn,
                                    prefixPushWithTilde = false
                                )
                            } else null
                            val isMe = item.actor == MessageReactionEntity.ME_ACTOR || reactorInfo?.isSelf == true
                            val altJid = reactorInfo?.altJid.orEmpty()
                            val reactorAvatar = when {
                                isMe -> bridgeStatus.ownJid.takeIf { it.isNotBlank() }?.let { chatsByJid[it]?.avatarPath }
                                isLegacy -> null
                                else -> reactorInfo?.avatarPath?.takeIf { it.isNotBlank() }
                                    ?: if (chat?.isGroup != true) chat?.avatarPath?.takeIf { it.isNotBlank() } else null
                            }
                            val reactorName = when {
                                isMe -> com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
                                isLegacy -> if (chat?.isGroup != true) {
                                    chat?.name?.takeIf { it.isNotBlank() } ?: com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_attach_contact)
                                } else {
                                    "Participant"
                                }
                                else -> reactorInfo?.primary?.ifBlank { com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member) } ?: com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WuppRadius.Large))
                                    .then(
                                        when {
                                            isMe && !isChannel && !isGroupComposerBlocked -> Modifier.clickable {
                                                runWithOutboundGuard {
                                                    viewModel.sendReaction(chatJid, target, "")
                                                }
                                                if (effectiveReactions.size <= 1) {
                                                    reactionDetailsTarget = null
                                                }
                                            }
                                            !isMe && !isLegacy && chat?.isGroup == true && !isChannel -> Modifier.clickable {
                                                reactionDetailsTarget = null
                                                participantPopupTarget = ParticipantPopupTarget(
                                                    jid = reactorInfo?.canonicalJid?.ifBlank { item.actor } ?: item.actor,
                                                    name = reactorName,
                                                    avatarPath = reactorAvatar,
                                                    phoneDisplay = reactorInfo?.secondaryPhone.orEmpty(),
                                                    altJid = altJid,
                                                    isAdmin = false
                                                )
                                            }
                                            else -> Modifier
                                        }
                                    )
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    jid = if (isMe) bridgeStatus.ownJid else if (isLegacy) "" else item.actor,
                                    avatarPath = reactorAvatar,
                                    isGroup = false,
                                    size = 44.dp,
                                    initialChar = extractAvatarInitialChar(reactorName)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = reactorName,
                                        color = colors.textPrimary,
                                        fontSize = WuppTextSize.Title,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isMe && !isChannel && !isGroupComposerBlocked) {
                                        Text(
                                            text = stringResource(R.string.ui_chat_tap_to_remove),
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.BodySmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = item.emoji,
                                    fontSize = WuppTextSize.HeadlineLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Unlimited Edit History Bottom Sheet
    editHistoryTarget?.let { target ->
        val edits by viewModel.observeEdits(target.id).collectAsStateWithLifecycle(initialValue = emptyList())
        ModalBottomSheet(
            onDismissRequest = { editHistoryTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.ui_chat_unlimited_edit_history),
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge
                )
                Card(colors = CardDefaults.cardColors(containerColor = colors.pillActiveBg)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(appString(R.string.chat_current_version, formatMessageClock(target.editedAt, includeSeconds = showSeconds, use24Hour = use24Hour)), fontSize = WuppTextSize.Label, fontWeight = FontWeight.Bold, color = colors.pillActiveText)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(target.body, color = colors.textPrimary, fontSize = WuppTextSize.Body)
                    }
                }
                if (edits.isEmpty()) {
                    Text(stringResource(R.string.ui_chat_no_prior_revisions_recorded_yet), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                } else {
                    edits.forEachIndexed { idx, rev ->
                        Card(colors = CardDefaults.cardColors(containerColor = colors.pillInactiveBg)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = appString(R.string.message_history_revision, edits.size - idx, formatMessageClock(rev.editedAt, includeSeconds = showSeconds, use24Hour = use24Hour)),
                                    fontSize = WuppTextSize.Caption,
                                    fontFamily = mono,
                                    color = colors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(rev.oldText, color = colors.textPrimary, fontSize = WuppTextSize.Body)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Message info page (DMs & groups)
    groupReceiptsTarget?.let { target ->
        val rawReceipts by viewModel.observeGroupReceipts(target.id).collectAsStateWithLifecycle(initialValue = null)
        val receipts = rawReceipts.orEmpty()
        val receiptsLoaded = rawReceipts != null
        LaunchedEffect(target.id, receipts) {
            val jidsToResolve = buildSet {
                if (target.senderJid.contains("@")) add(target.senderJid)
                receipts.forEach { r ->
                    if (r.participantJid.contains("@")) add(r.participantJid)
                }
            }
            if (jidsToResolve.isNotEmpty()) {
                viewModel.resolveParticipantsLocally(jidsToResolve, forceRefreshUnresolved = true)
            }
        }
        val infoIsGroup = chat?.isGroup == true || chatJid.endsWith("@g.us")
        MessageInfoPage(
            msg = target,
            isGroup = infoIsGroup,
            groupReceipts = receipts,
            mono = mono,
            showSeconds = showSeconds,
            use24Hour = use24Hour,
            onDismiss = { groupReceiptsTarget = null },
            isDestinationReady = !infoIsGroup || receiptsLoaded,
            wallpaper = { mod ->
                DoodleBackground(
                    wallpaperUriOverride = effectiveWallpaper.uri,
                    wallpaperDimOverride = effectiveWallpaper.dim,
                    showDoodleOverride = effectiveWallpaper.showDoodle,
                    wallpaperScaleOverride = effectiveWallpaper.scale,
                    wallpaperOffsetXOverride = effectiveWallpaper.offsetXFraction,
                    wallpaperOffsetYOverride = effectiveWallpaper.offsetYFraction,
                    backdropState = null,
                    modifier = mod
                ) {}
            },
            bubble = {
                // The real bubble, read-only: taps do nothing and playing a voice note here
                // never sends a played receipt.
                MessageBubbleRow(
                    msg = target,
                    isGroup = infoIsGroup,
                    showTail = stealthConfig.bubbleTails,
                    showSenderHeader = false,
                    tailOnTop = stealthConfig.bubbleTailOnTop,
                    ghostPlayedActive = true,
                    onClickEditBadge = {},
                    onManualSendPlayedReceipt = {},
                    onOpenMedia = {},
                    onLongPress = {},
                    hideContactNames = stealthConfig.hidesNamesIn(chatJid),
                    hideProfilePictures = stealthConfig.hidesDpsIn(chatJid),
                    ownAvatarJid = ownAvatarJid,
                    ownAvatarPath = ownAvatarPath
                )
            },
            participantMeta = participantMeta,
            chatsByJid = chatsByJid,
            contactsByJid = contactsByJid,
            senderPushByJid = senderPushByJid,
            ownJid = bridgeStatus.ownJid,
            ownLid = bridgeStatus.ownLid
        )
    }

    // Edit Message Text Dialog
    editMessageDialogTarget?.let { target ->
        var newBody by remember(target.id) { mutableStateOf(target.body) }
        AlertDialog(
            onDismissRequest = { editMessageDialogTarget = null },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(R.string.ui_chat_edit_message), color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newBody,
                    onValueChange = { newBody = it },
                    // Lines up like the message box: the chat's direction, or from the text itself
                    // (Arabic, Hebrew... right to left) on Auto (#624).
                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                        textDirection = editTextDirection(chatTextDirection)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editMessage(chatJid, target.id, newBody)
                        editMessageDialogTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
                ) {
                    Text(stringResource(R.string.ui_chat_save_edit), color = colors.accentGreen.contrastingContentColor())
                }
            },
            dismissButton = {
                TextButton(onClick = { editMessageDialogTarget = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    if (showProfilePhotoLightbox) {
        val avatarTitle = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        ProfilePhotoLightbox(
            jid = chatJid,
            title = avatarTitle,
            avatarPath = chat?.avatarPath,
            onDismiss = { showProfilePhotoLightbox = false },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(chatJid) },
            onSaveAvatar = {
                viewModel.exportMediaToGallery(chat?.avatarPath, "${avatarTitle}_avatar.jpg", "image/jpeg")
            }
        )
    }

    if (showCreatePollDialog) {
        com.wa.beastclient.ui.components.CreatePollSheet(
            onSend = { question, options, multiple ->
                showCreatePollDialog = false
                viewModel.sendPoll(chatJid, question, options, multiple)
            },
            onDismiss = { showCreatePollDialog = false }
        )
    }

    if (showShareLocationSheet) {
        ShareLocationSheet(
            colors = colors,
            onDismiss = { showShareLocationSheet = false },
            onSendLocation = { lat, lng, name, address ->
                showShareLocationSheet = false
                runWithOutboundGuard {
                    val allowUnsaved = !isKnownChatOrContact && coldStartConfirmed
                    scrollToBottomPending = true
                    viewModel.sendLocationMessage(
                        chatJid = chatJid,
                        latitude = lat,
                        longitude = lng,
                        name = name,
                        address = address,
                        quoted = replyTarget,
                        allowUnsavedColdStart = allowUnsaved
                    )
                    replyTarget = null
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }

    callMessageActionTarget?.let { callMsg ->
        val defaultVideo = resolveCallMessageIsVideo(callMsg.body)
        ModalBottomSheet(
            onDismissRequest = { callMessageActionTarget = null },
            containerColor = if (colors.isDark) Color(0xFF14181B) else colors.elevatedBar
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = callMsg.body.substringBefore("|").ifBlank { appString(R.string.call_call) },
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                ActionSheetRow(
                    title = if (defaultVideo) appString(R.string.chat_video_call_back) else appString(R.string.chat_voice_call_back),
                    icon = if (defaultVideo) Icons.Rounded.Videocam else Icons.Rounded.Call
                ) {
                    callMessageActionTarget = null
                    initiateCall(defaultVideo)
                }
                ActionSheetRow(
                    title = if (defaultVideo) appString(R.string.chat_voice_call_instead) else appString(R.string.chat_video_call_instead),
                    icon = if (defaultVideo) Icons.Rounded.Call else Icons.Rounded.Videocam
                ) {
                    callMessageActionTarget = null
                    initiateCall(!defaultVideo)
                }
                ActionSheetRow(
                    title = appString(R.string.chat_view_call_info),
                    icon = Icons.Rounded.Info
                ) {
                    callMessageActionTarget = null
                    callInfoDialogTarget = callMsg
                }
                ActionSheetRow(
                    title = appString(R.string.chat_delete_from_chat),
                    icon = Icons.Rounded.Delete
                ) {
                    callMessageActionTarget = null
                    deleteConfirmTarget = callMsg
                }
            }
        }
    }

    callInfoDialogTarget?.let { callMsg ->
        val parts = callMsg.body.split("|", limit = 2)
        val title = parts.getOrNull(0)?.ifBlank { appString(R.string.chat_voice_call) } ?: appString(R.string.chat_voice_call)
        val subtitle = parts.getOrNull(1)?.ifBlank {
            when {
                callMsg.durationSec in 1..59 -> appString(R.string.chat_sec, callMsg.durationSec)
                callMsg.durationSec >= 60 -> appString(R.string.chat_min, (callMsg.durationSec + 30) / 60)
                else -> "No answer"
            }
        } ?: "No answer"
        val formattedTime = remember(callMsg.timestamp) {
            SimpleDateFormat("MMM d, yyyy · h:mm:ss a", Locale.getDefault()).format(Date(callMsg.timestamp))
        }
        AlertDialog(
            onDismissRequest = { callInfoDialogTarget = null },
            containerColor = colors.elevatedBar,
            title = { Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (callMsg.isFromMe) appString(R.string.chat_direction_outgoing) else appString(R.string.chat_direction_incoming),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Body
                    )
                    Text(
                        text = appString(R.string.chat_status, subtitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                    Text(
                        text = appString(R.string.chat_time, formattedTime),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val isVideo = resolveCallMessageIsVideo(callMsg.body)
                        callInfoDialogTarget = null
                        initiateCall(isVideo)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brightGreen,
                        contentColor = colors.brightGreen.contrastingContentColor()
                    )
                ) {
                    Text(stringResource(R.string.ui_chat_call_back))
                }
            },
            dismissButton = {
                TextButton(onClick = { callInfoDialogTarget = null }) {
                    Text(stringResource(R.string.common_close))
                }
            }
        )
    }

    participantPopupTarget?.let { popup ->
        var resolvedDigits by remember(popup.jid, popup.altJid, popup.phoneDisplay) {
            mutableStateOf(
                extractDialablePhoneDigits(popup.jid, popup.altJid, popup.phoneDisplay)
            )
        }
        LaunchedEffect(popup.jid) {
            if (resolvedDigits.isEmpty()) {
                resolvedDigits = resolvePhoneDigitsForJid(popup.jid)
            }
        }
        val formattedPhone = remember(resolvedDigits, popup.phoneDisplay) {
            when {
                resolvedDigits.isNotEmpty() -> "+$resolvedDigits"
                popup.phoneDisplay.isNotBlank() -> popup.phoneDisplay
                else -> popup.jid.substringBefore("@")
            }
        }
        val resolveDirectChatJid: () -> String = {
            when {
                popup.altJid.endsWith("@s.whatsapp.net", ignoreCase = true) -> popup.altJid
                resolvedDigits.isNotEmpty() -> "$resolvedDigits@s.whatsapp.net"
                else -> popup.jid
            }
        }
        GroupParticipantActionSheet(
            target = popup,
            formattedPhone = formattedPhone,
            onDismiss = { participantPopupTarget = null },
            onCall = {
                participantPopupTarget = null
                initiateCallFor(popup, false)
            },
            onVideoCall = {
                participantPopupTarget = null
                initiateCallFor(popup, true)
            },
            onMessage = {
                val dmJid = resolveDirectChatJid()
                participantPopupTarget = null
                onNavigateToChat(dmJid)
            },
            onSaveContact = {
                participantPopupTarget = null
                val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                    type = ContactsContract.RawContacts.CONTENT_TYPE
                    putExtra(ContactsContract.Intents.Insert.NAME, popup.name)
                    if (resolvedDigits.isNotEmpty()) {
                        putExtra(ContactsContract.Intents.Insert.PHONE, "+$resolvedDigits")
                    }
                }
                runCatching { context.startActivity(insertIntent) }.onFailure {
                    Toast.makeText(context, appString(R.string.chat_no_contacts_app_available), Toast.LENGTH_SHORT).show()
                }
            },
            onViewProfilePhoto = {
                participantPopupTarget = null
                participantAvatarTarget = Triple(popup.jid, popup.name, popup.avatarPath)
            },
            onOpenContactInfo = {
                val infoJid = resolveDirectChatJid()
                participantPopupTarget = null
                onOpenContactInfo(infoJid)
            }
        )
    }

    participantAvatarTarget?.let { (pJid, pName, pPath) ->
        ProfilePhotoLightbox(
            jid = pJid,
            title = pName.ifBlank { pJid.substringBefore("@") },
            avatarPath = pPath,
            onDismiss = { participantAvatarTarget = null },
            onRequestFullAvatar = { viewModel.requestFullProfilePicture(pJid) },
            onSaveAvatar = {
                viewModel.exportMediaToGallery(pPath, "${pName.ifBlank { pJid.substringBefore("@") }}_avatar.jpg", "image/jpeg")
            }
        )
    }

    pendingViewOnceSheetTarget?.let { target ->
        val isStub = com.wa.beastclient.core.service.WaRealtimeService.isViewOnceStubWithoutKeys(target)
        val kindLabel = when (target.msgType.uppercase()) {
            "VIDEO" -> appString(R.string.chat_view_once_video)
            "PTT", "AUDIO" -> appString(R.string.chat_view_once_voice_message)
            else -> appString(R.string.chat_view_once_photo)
        }
        AlertDialog(
            onDismissRequest = { pendingViewOnceSheetTarget = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = kindLabel,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = if (isStub) {
                        appString(R.string.chat_whatsapp_did_not_include_decryption_keys)
                    } else {
                        appString(R.string.view_once_download_without_seen)
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.downloadViewOnce(target)
                        pendingViewOnceSheetTarget = null
                    }
                ) {
                    Text(
                        text = appString(R.string.view_once_download_only),
                        color = colors.brightGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingViewOnceSheetTarget = null }) {
                    Text(text = stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    albumPageIds?.let { ids ->
        val items = ids.mapNotNull { id -> loadedMessagesById[id] }
        if (items.isEmpty()) {
            albumPageIds = null
        } else {
            val first = items.first()
            MediaAlbumPage(
                items = items,
                title = if (first.isFromMe) appString(R.string.ui_call_you) else resolveSenderDisplayInfo(
                    rawJidOrText = first.senderJid,
                    explicitName = first.senderName,
                    isSelf = false,
                    participantMeta = participantMeta,
                    chatsByJid = chatsByJid,
                    senderPushByJid = senderPushByJid
                ).primary.ifBlank { chat?.name.orEmpty() },
                isItemDownloading = { id -> downloadingMediaIds.contains(id) },
                onOpenItem = { item -> mediaLightboxTarget = item },
                onDownloadItem = { item -> viewModel.requestMediaDownload(item, userInitiated = true) },
                onDismiss = { albumPageIds = null }
            )
        }
    }

    // Full-screen Media / View Once Lightbox
    mediaLightboxTarget?.let { target ->
        val liveTarget = loadedMessagesById[target.id] ?: target
        val galleryItems by remember(chatJid, liveTarget.isViewOnce) {
            if (liveTarget.isViewOnce) kotlinx.coroutines.flow.flowOf(emptyList())
            else viewModel.observeChatGalleryMedia(chatJid)
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val resolveSenderLabel: (ChatMessage) -> String = { item ->
            if (item.isFromMe) {
                "You"
            } else if (chat?.isGroup == true) {
                resolveSenderDisplayInfo(
                    rawJidOrText = item.senderJid,
                    explicitName = item.senderName,
                    isSelf = false,
                    participantMeta = participantMeta,
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    lidToPn = lidToPnMap,
                    senderPushByJid = senderPushByJid
                ).primary.takeIf {
                    it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, chatJid)
                } ?: chat?.name?.takeIf { it.isNotBlank() }.orEmpty().ifBlank { com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_member) }
            } else {
                ParticipantDisplayResolver.resolveDisplayName(
                    jid = item.senderJid.ifBlank { chatJid },
                    explicitName = item.senderName.ifBlank { chat?.name.orEmpty() },
                    chatsByJid = chatsByJid,
                    contactsByJid = contactsByJid,
                    lidToPn = lidToPnMap,
                    isGroup = false
                )
            }
        }
        FullScreenMediaViewer(
            msg = liveTarget,
            senderDisplayName = resolveSenderLabel(liveTarget),
            originBounds = remember(liveTarget.id) { MediaOrigins.boundsOf(liveTarget.id) },
            onDismiss = { mediaLightboxTarget = null },
            onSaveToGallery = { item ->
                val (ext, fallbackMime) = when {
                    item.mimeType.contains("mp4", ignoreCase = true) || item.msgType == "VIDEO" ->
                        "mp4" to "video/mp4"
                    item.msgType == "PTT" || item.msgType == "AUDIO" || item.mimeType.startsWith("audio/", ignoreCase = true) ->
                        (if (item.mimeType.contains("m4a", ignoreCase = true) || item.mimeType.contains("mp4", ignoreCase = true)) "m4a" else "ogg") to "audio/ogg"
                    else -> "png" to "image/png"
                }
                val mime = item.mimeType.ifBlank { fallbackMime }
                viewModel.exportMediaToGallery(
                    item.localMediaPath,
                    "WA_Vault_${item.id}.$ext",
                    mime
                )
            },
            onReply = if (isChannel || isGroupComposerBlocked) null else {
                { item -> startReplyTo(item) }
            },
            onQuickReaction = if (isChannel) null else {
                { item, emoji ->
                    runWithOutboundGuard {
                        viewModel.sendReaction(chatJid, item, emoji)
                    }
                }
            },
            onMarkViewOnceSeen = { item ->
                viewModel.markViewOnceOpened(item)
                mediaLightboxTarget = item.displayCopy(viewOnceState = "STRIPPED", deliveryStatus = "PLAYED")
                Toast.makeText(context, appString(R.string.view_once_marked_seen_toast), Toast.LENGTH_SHORT).show()
            },
            gallery = galleryItems,
            senderDisplayNameFor = resolveSenderLabel
        )
    }

    pdfViewerTarget?.let { (file, title) ->
        InAppPdfViewerDialog(
            file = file,
            title = title,
            colors = colors,
            onDismiss = { pdfViewerTarget = null }
        )
    }

    com.wa.beastclient.ui.camera.WuppCameraHost(chatCamera)

    // Part A4.3: a video that needs converting starts while the preview is open.
    LaunchedEffect(pendingOutboundPreviews) {
        if (pendingOutboundPreviews.isNotEmpty()) viewModel.startEarlyMediaPrep(pendingOutboundPreviews)
    }

    if (pendingOutboundPreviews.isNotEmpty()) {
        val recipientLabel = chat?.name?.takeIf { it.isNotBlank() } ?: chatJid.substringBefore("@")
        OutboundMediaPreviewDialog(
            stagedItems = pendingOutboundPreviews,
            recipientLabel = recipientLabel,
            initialCaption = draftValue.text.trim(),
            initialQualityMode = qualityMode,
            onDismiss = {
                pendingOutboundPreviews = emptyList()
                addingToPreview = false
                viewModel.dropEarlyMediaPrep()
            },
            onAddMore = {
                addingToPreview = true
                chatCamera.open(startWithVideo = false)
            },
            onSendBatch = { items, chosenQuality, isViewOnce ->
                pendingOutboundPreviews = emptyList()
                addingToPreview = false
                qualityMode = chosenQuality
                runWithOutboundGuard {
                    scrollToBottomPending = true
                    viewModel.sendStagedMediaBatch(
                        chatJid = chatJid,
                        items = items,
                        qualityMode = chosenQuality,
                        isViewOnce = isViewOnce,
                        allowUnsavedColdStart = allowUnsavedColdStartFlag,
                        quoted = replyTarget
                    )
                    replyTarget = null
                    draftValue = TextFieldValue("")
                    viewModel.saveChatDraft(chatJid, "")
                    scope.launch { scrollToNewest() }
                }
            }
        )
    }

    pendingGhostGuardAction?.let { pendingAction ->
        AlertDialog(
            onDismissRequest = { pendingGhostGuardAction = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_send_in_ghost_mode), fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.ui_chat_ghost_mode_is_active_wupp),
                        fontSize = WuppTextSize.Body
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    // #390: stop asking for every message; it can be turned back on in Privacy settings.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .clickable { ghostGuardDontAskAgain = !ghostGuardDontAskAgain }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = ghostGuardDontAskAgain,
                            onCheckedChange = { ghostGuardDontAskAgain = it }
                        )
                        Text(
                            stringResource(R.string.ghost_guard_dont_show_again),
                            fontSize = WuppTextSize.Body,
                            color = colors.textPrimary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val act = pendingGhostGuardAction
                        pendingGhostGuardAction = null
                        if (ghostGuardDontAskAgain) {
                            ghostGuardDontAskAgain = false
                            viewModel.updateGlobalStealth { c -> c.copy(ghostOutboundGuardPrompt = false) }
                            Toast.makeText(context, appString(R.string.ghost_guard_turned_off_hint), Toast.LENGTH_LONG).show()
                        }
                        act?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_send_anyway), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingGhostGuardAction = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    pendingStickerConfirm?.let { pending ->
        // #267: preview the sticker before it goes out.
        AlertDialog(
            onDismissRequest = { pendingStickerConfirm = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            title = { Text(stringResource(R.string.sticker_confirm_title), fontWeight = FontWeight.SemiBold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AnimatedStickerImage(
                        file = pending.file,
                        contentDescription = appString(R.string.ui_chat_sticker),
                        maxDecodeDimPx = 320,
                        modifier = Modifier.size(150.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingStickerConfirm = null
                        runWithOutboundGuard {
                            viewModel.sendSticker(
                                chatJid,
                                pending.file,
                                allowUnsavedColdStart = allowUnsavedColdStartFlag,
                                quoted = replyTarget,
                                soundPath = pending.soundPath,
                                soundMimeType = pending.soundMimeType,
                                soundDurationSec = pending.soundDurationSec,
                                source = pending.source
                            )
                            replyTarget = null
                        }
                    }
                ) {
                    Text(stringResource(R.string.common_send), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingStickerConfirm = null }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    pendingColdStartAction?.let {
        AlertDialog(
            onDismissRequest = { pendingColdStartAction = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_unsaved_number_warning), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    stringResource(R.string.ui_chat_this_number_isn_t_saved),
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val act = pendingColdStartAction
                        pendingColdStartAction = null
                        coldStartConfirmed = true
                        act?.invoke()
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_send_anyway_2), color = colors.brightGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingColdStartAction = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    pendingColdCallVideo?.let { targetIsVideo ->
        AlertDialog(
            onDismissRequest = { pendingColdCallVideo = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(stringResource(R.string.ui_chat_cold_call_safety_warning), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    stringResource(R.string.ui_chat_this_number_isn_t_saved_2),
                    fontSize = WuppTextSize.Body
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingColdCallVideo = null
                        launchOutgoingCallFlow(targetIsVideo)
                    }
                ) {
                    Text(stringResource(R.string.ui_chat_place_call_anyway), color = colors.antiDeleteRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingColdCallVideo = null }
                ) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    if (showCallingSetupDialog) {
        CallingSetupDialog(
            ownJid = bridgeStatus.ownJid,
            stealth = stealthConfig,
            onDismiss = { showCallingSetupDialog = false },
            onCallViaOfficialApp = {
                showCallingSetupDialog = false
                CallStateManager.openOfficialWhatsApp(context, pendingSetupOfficialFallbackDigits)
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        val mode = resolveMessageDeleteDialogMode(target)
        val dialogTitle = when (mode) {
            MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED -> stringResource(R.string.chat_delete_captured_title)
            MessageDeleteDialogMode.DELETE_FOR_ME_INCOMING,
            MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS -> stringResource(R.string.chat_delete_dialog_title)
        }
        val dialogBody = when (mode) {
            MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED -> stringResource(R.string.chat_delete_captured_body)
            MessageDeleteDialogMode.DELETE_FOR_ME_INCOMING -> stringResource(R.string.chat_delete_incoming_body)
            MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS -> stringResource(R.string.chat_delete_outgoing_body)
        }
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(dialogTitle, fontWeight = FontWeight.SemiBold) },
            text = { Text(dialogBody, fontSize = WuppTextSize.Body) },
            confirmButton = {
                if (mode == MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = {
                                viewModel.revokeMessageForEveryone(chatJid, target.id)
                                deleteConfirmTarget = null
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.chat_delete_for_everyone),
                                color = colors.antiDeleteRed,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = {
                                viewModel.deleteMessageFromDevice(target.id)
                                deleteConfirmTarget = null
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.chat_delete_for_me),
                                color = colors.accentGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = { deleteConfirmTarget = null }) {
                            Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                        }
                    }
                } else {
                    TextButton(
                        onClick = {
                            viewModel.deleteMessageFromDevice(target.id)
                            deleteConfirmTarget = null
                        }
                    ) {
                        Text(
                            text = if (mode == MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED) {
                                stringResource(R.string.chat_delete_from_device)
                            } else {
                                stringResource(R.string.chat_delete_for_me)
                            },
                            color = colors.antiDeleteRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = if (mode == MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS) {
                null
            } else {
                {
                    TextButton(onClick = { deleteConfirmTarget = null }) {
                        Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                    }
                }
            }
        )
    }

    pinDurationDialogTarget?.let { target ->
        PinDurationDialog(
            onDismiss = { pinDurationDialogTarget = null },
            onConfirm = { durationSec ->
                viewModel.pinMessage(chatJid, target, durationSec)
                pinDurationDialogTarget = null
            },
            colors = colors
        )
    }

    forwardTarget?.let { target ->
        val lockedGroups by com.wa.beastclient.core.service.WaRealtimeService.announceLockedGroups.collectAsStateWithLifecycle()
        ForwardMessageDialog(
            allChats = allChats,
            announceLockedGroups = lockedGroups,
            currentChatJid = chatJid,
            colors = colors,
            contactsByJid = contactsByJid,
            lidToPn = lidToPnMap,
            maxRecipients = WaRealtimeService.forwardRecipientLimit(listOf(target)),
            onDismiss = { forwardTarget = null },
            onConfirmForward = { targetJids ->
                viewModel.forwardMessage(target, targetJids)
                forwardTarget = null
            }
        )
    }

    // Bulk-forward dialog (from multi-select)
    if (forwardTargets.isNotEmpty()) {
        val lockedGroups by com.wa.beastclient.core.service.WaRealtimeService.announceLockedGroups.collectAsStateWithLifecycle()
        ForwardMessageDialog(
            allChats = allChats,
            announceLockedGroups = lockedGroups,
            currentChatJid = chatJid,
            colors = colors,
            contactsByJid = contactsByJid,
            lidToPn = lidToPnMap,
            maxRecipients = WaRealtimeService.forwardRecipientLimit(forwardTargets),
            onDismiss = { forwardTargets = emptyList() },
            onConfirmForward = { targetJids ->
                viewModel.forwardMessages(forwardTargets, targetJids)
                forwardTargets = emptyList()
            }
        )
    }

    // Bulk-delete dialog (from multi-select)
    if (deleteConfirmTargets.isNotEmpty()) {
        val hasOutgoing = deleteConfirmTargets.any { it.isFromMe && !it.isDeletedBySender }
        AlertDialog(
            onDismissRequest = { deleteConfirmTargets = emptyList() },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text(if (deleteConfirmTargets.size == 1) appString(R.string.chat_delete_one_message_title) else appString(R.string.chat_delete_messages_title, deleteConfirmTargets.size), fontWeight = FontWeight.SemiBold) },
            text = { Text(stringResource(R.string.ui_chat_choose_how_to_delete_the), fontSize = WuppTextSize.Body) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
                    if (hasOutgoing) {
                        TextButton(onClick = {
                            val outgoing = deleteConfirmTargets.filter { it.isFromMe && !it.isDeletedBySender }
                            viewModel.revokeMessagesForEveryone(chatJid, outgoing.map { it.id })
                            val others = deleteConfirmTargets.filter { !it.isFromMe || it.isDeletedBySender }
                            if (others.isNotEmpty()) viewModel.deleteMessagesFromDevice(others.map { it.id })
                            deleteConfirmTargets = emptyList()
                        }) {
                            Text(text = stringResource(R.string.chat_delete_for_everyone), color = colors.antiDeleteRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    TextButton(onClick = {
                        viewModel.deleteMessagesFromDevice(deleteConfirmTargets.map { it.id })
                        deleteConfirmTargets = emptyList()
                    }) {
                        Text(text = stringResource(R.string.chat_delete_for_me), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { deleteConfirmTargets = emptyList() }) {
                        Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                    }
                }
            },
            dismissButton = null
        )
    }
}

internal fun findLoadedQuotedItemIndex(
    items: List<ChatMessage?>,
    quotedId: String
): Int {
    val cleanId = quotedId.trim()
    if (cleanId.isEmpty()) return -1
    return items.indexOfFirst { it != null && it.id == cleanId }
}

internal enum class MessageDeleteDialogMode {
    PERMANENT_DELETE_CAPTURED,
    DELETE_FOR_ME_INCOMING,
    DELETE_OUTGOING_OPTIONS
}

internal fun resolveMessageDeleteDialogMode(msg: ChatMessage): MessageDeleteDialogMode = when {
    msg.isDeletedBySender -> MessageDeleteDialogMode.PERMANENT_DELETE_CAPTURED
    msg.isFromMe -> MessageDeleteDialogMode.DELETE_OUTGOING_OPTIONS
    else -> MessageDeleteDialogMode.DELETE_FOR_ME_INCOMING
}

internal enum class SelectionBarAction {
    REPLY,
    FORWARD,
    PIN_UNPIN,
    EDIT,
    TRANSCRIBE,
    SAVE_MEDIA,
    COPY,
    MESSAGE_INFO,
    EDIT_HISTORY,
    OPEN_DOCUMENT,
    /** Opens the text in a sheet where any part of it can be selected and copied (#465). */
    SELECT_TEXT,
    /** Sends read receipts for this message and everything before it (#768). */
    MARK_READ_UP_TO,
    DELETE
}

internal data class SelectionBarLayout(
    val directActions: List<SelectionBarAction>,
    val overflowActions: List<SelectionBarAction>
)

internal fun resolveSelectionBarLayout(
    msg: ChatMessage,
    isChannel: Boolean,
    isGroupAnnounceLocked: Boolean,
    isGroup: Boolean,
    isDocument: Boolean,
    maxDirectWithoutOverflow: Int = 6
): SelectionBarLayout {
    val isVoiceNote = (msg.msgType == "PTT" || msg.msgType == "AUDIO") && !msg.isDeletedBySender
    val hasCopyableText = msg.body.isNotBlank() || !msg.audioTranscript.isNullOrBlank()
    val available = buildList {
        if (!isChannel && !isGroupAnnounceLocked) add(SelectionBarAction.REPLY)
        if (com.wa.beastclient.core.service.WaRealtimeService.isForwardableMessageType(msg)) {
            add(SelectionBarAction.FORWARD)
        }
        if (isVoiceNote && msg.audioTranscript.isNullOrBlank()) {
            add(SelectionBarAction.TRANSCRIBE)
        }
        add(SelectionBarAction.MESSAGE_INFO)
        add(SelectionBarAction.PIN_UNPIN)
        if (msg.isFromMe && msg.msgType == "TEXT") add(SelectionBarAction.EDIT)
        if (!msg.localMediaPath.isNullOrBlank()) {
            add(SelectionBarAction.SAVE_MEDIA)
        }
        if (hasCopyableText) add(SelectionBarAction.COPY)
        if (!msg.localMediaPath.isNullOrBlank() && isDocument) {
            add(SelectionBarAction.OPEN_DOCUMENT)
        }
        if (msg.isEdited) add(SelectionBarAction.EDIT_HISTORY)
        add(SelectionBarAction.DELETE)
    }

    if (available.size <= maxDirectWithoutOverflow) {
        return SelectionBarLayout(directActions = available, overflowActions = emptyList())
    }

    // Reserve one slot for the overflow button while keeping Delete always directly reachable.
    val nonDelete = available.filter { it != SelectionBarAction.DELETE }
    val directNonDeleteCount = (maxDirectWithoutOverflow - 2).coerceAtLeast(1)
    val direct = nonDelete.take(directNonDeleteCount) + SelectionBarAction.DELETE
    val overflow = nonDelete.drop(directNonDeleteCount)
    return SelectionBarLayout(directActions = direct, overflowActions = overflow)
}

/** "Mark read up to here" fits messages from others in chats and groups, not channels (#768). */
internal fun canMarkReadUpTo(msg: ChatMessage, isChannel: Boolean): Boolean =
    !msg.isFromMe && !isChannel && msg.msgType != "SYSTEM" && msg.id.isNotBlank()

internal fun resolveFloatingContextActions(
    msg: ChatMessage,
    isChannel: Boolean,
    isGroupAnnounceLocked: Boolean,
    isDocument: Boolean
): Pair<List<SelectionBarAction>, List<SelectionBarAction>> {
    val isVoiceNote = (msg.msgType == "PTT" || msg.msgType == "AUDIO") && !msg.isDeletedBySender
    val hasCopyableText = msg.body.isNotBlank() || !msg.audioTranscript.isNullOrBlank()
    val primary = buildList {
        if (!isChannel && !isGroupAnnounceLocked) add(SelectionBarAction.REPLY)
        if (com.wa.beastclient.core.service.WaRealtimeService.isForwardableMessageType(msg)) {
            add(SelectionBarAction.FORWARD)
        }
        if (isVoiceNote && msg.audioTranscript.isNullOrBlank()) {
            add(SelectionBarAction.TRANSCRIBE)
        }
        if (hasCopyableText) add(SelectionBarAction.COPY)
        if (msg.isFromMe && msg.msgType == "TEXT") add(SelectionBarAction.EDIT)
        add(SelectionBarAction.DELETE)
        add(SelectionBarAction.MESSAGE_INFO)
    }
    val secondary = buildList {
        add(SelectionBarAction.PIN_UNPIN)
        if (!msg.localMediaPath.isNullOrBlank()) {
            add(SelectionBarAction.SAVE_MEDIA)
        }
        if (!msg.localMediaPath.isNullOrBlank() && isDocument) {
            add(SelectionBarAction.OPEN_DOCUMENT)
        }
        if (msg.isEdited) add(SelectionBarAction.EDIT_HISTORY)
        if (hasCopyableText) add(SelectionBarAction.SELECT_TEXT)
        if (canMarkReadUpTo(msg, isChannel)) add(SelectionBarAction.MARK_READ_UP_TO)
    }
    return primary to secondary
}

@Composable
private fun ActionSheetRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = colors.accentGreen, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(title, color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MessageBubbleRow(
    msg: ChatMessage,
    isGroup: Boolean,
    isChannel: Boolean = false,
    channelDisplayName: String = "",
    showTail: Boolean,
    showSenderHeader: Boolean = showTail,
    isFirstInCluster: Boolean = true,
    isLastInCluster: Boolean = showTail,
    tailOnTop: Boolean = false,
    isSenderAdmin: Boolean = false,
    senderDisplay: SenderDisplayInfo? = null,
    senderAvatarPath: String? = null,
    /** Your own picture, shown on the voice notes you send. */
    ownAvatarJid: String = "",
    ownAvatarPath: String? = null,
    quotedDisplay: SenderDisplayInfo? = null,
    quotedMentionsCsv: String = "",
    quotedMediaPath: String? = null,
    quotedMsgType: String? = null,
    quotedIsViewOnce: Boolean = false,
    quotedDurationSec: Int = 0,
    mentionDisplayResolver: ((String) -> String?)? = null,
    onClickSenderAvatar: () -> Unit = {},
    ghostPlayedActive: Boolean,
    isDownloadingMedia: Boolean = false,
    mediaDownloadError: String? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onBubbleBoundsChanged: ((androidx.compose.ui.geometry.Rect, androidx.compose.ui.graphics.Shape) -> Unit)? = null,
    onQuickForward: (() -> Unit)? = null,
    onClickReaction: (() -> Unit)? = null,
    reactionBadgeText: String = msg.reactionSummary,
    onClickEditBadge: () -> Unit,
    onClickQuoted: (String) -> Unit = {},
    onManualSendPlayedReceipt: () -> Unit,
    onAutoRequestDownload: () -> Unit = {},
    onRequestDownload: () -> Unit = {},
    onPromptViewOnceDownload: () -> Unit = onRequestDownload,
    onOpenMedia: () -> Unit,
    onOpenSticker: () -> Unit = {},
    onOpenDocument: () -> Unit = {},
    onSaveDocument: () -> Unit = {},
    onCallBackMessage: (Boolean) -> Unit = {},
    onLongClickCallMessage: (() -> Unit)? = null,
    onLongPress: () -> Unit,
    onNavigateToChat: (String) -> Unit = {},
    hideContactNames: Boolean = false,
    hideProfilePictures: Boolean = false,
    pollVoterName: (com.wa.beastclient.data.db.PollVoteEntity) -> String = { it.voterJid.substringBefore("@") },
    onPollVote: ((List<String>) -> Unit)? = null,
    // Photos and videos sent together, oldest first; drawn as one 2×2 grid when not empty.
    album: List<ChatMessage> = emptyList(),
    isAlbumItemDownloading: (String) -> Boolean = { false },
    onOpenAlbumItem: (ChatMessage) -> Unit = {},
    onDownloadAlbumItem: (ChatMessage, Boolean) -> Unit = { _, _ -> },
    onOpenAlbum: () -> Unit = {},
    onLongPressAlbum: () -> Unit = onLongPress,
    onRequestTranscribe: (() -> Unit)? = null,
    /** Part A6.5: the X on a photo or video being sent. */
    onCancelUpload: () -> Unit = {},
    /** Part A6.5: the upload arrow on a photo or video that wasn't sent. */
    onRetryUpload: () -> Unit = {},
    onCancelAlbumItemUpload: (ChatMessage) -> Unit = {},
    onRetryAlbumItemUpload: (ChatMessage) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val context = LocalContext.current
    val effectiveOutgoing = msg.isFromMe && !isChannel
    val isSticker = msg.msgType == "STICKER" && !msg.isDeletedBySender
    val isMediaCard = (msg.msgType == "IMAGE" || msg.msgType == "VIDEO" || msg.msgType == "GIF") &&
        !msg.isViewOnce &&
        msg.msgType != "VIEW_ONCE_STRIPPED" &&
        !msg.isDeletedBySender
    // A photo/video with nothing else in the bubble (no caption, reply or group sender name).
    // It is drawn without a frame: no outline, and its corners follow the bubble.
    val albumCaption = remember(album) { MediaAlbum.caption(album) }
    val isBareMedia = isMediaCard && !isChannel &&
        (if (album.isNotEmpty()) albumCaption.isBlank() else msg.body.isBlank()) &&
        msg.quotedId.isNullOrBlank() &&
        !(isGroup && !effectiveOutgoing && showSenderHeader)
    // One to three emoji and nothing else: drawn big with no bubble behind them, like WhatsApp.
    // In groups the sender name sits above them with no bubble, as for stickers. A reply keeps
    // the bubble so the quoted message has a card (the emoji are still big).
    val isBareJumboEmoji = !isChannel &&
        msg.msgType == "TEXT" &&
        !msg.isDeletedBySender &&
        msg.quotedId.isNullOrBlank() &&
        msg.linkUrl.isBlank() &&
        msg.mentionsCsv.isBlank() &&
        remember(msg.body) { jumboEmojiCount(msg.body) > 0 }
    val bubbleStyle = com.wa.beastclient.ui.theme.LocalWuppBubbleStyle.current
    val classicBubbles = bubbleStyle == com.wa.beastclient.ui.theme.WuppBubbleStyle.CLASSIC ||
        bubbleStyle == com.wa.beastclient.ui.theme.WuppBubbleStyle.AUTO
    val outlineBubbles = bubbleStyle == com.wa.beastclient.ui.theme.WuppBubbleStyle.OUTLINE && !isSticker && !isBareJumboEmoji && !isChannel
    // Only the classic style draws a tail; the others keep the same footprint without one.
    val drawTail = showTail && classicBubbles
    val bubbleColor = when {
        isSticker || isBareJumboEmoji -> Color.Transparent
        outlineBubbles && isBareMedia -> Color.Transparent
        outlineBubbles -> colors.chatCanvas.copy(alpha = 0.88f)
        effectiveOutgoing -> colors.outgoingBubble
        else -> colors.incomingBubble
    }
    val bubbleBorderColor = when {
        !outlineBubbles || isBareMedia -> Color.Transparent
        effectiveOutgoing -> colors.accentGreen.copy(alpha = 0.75f)
        else -> colors.textSecondary.copy(alpha = 0.38f)
    }
    val shape = when {
        isSticker || isBareJumboEmoji -> RoundedCornerShape(0.dp)
        isChannel -> RoundedCornerShape(WuppRadius.Medium)
        else -> styledBubbleShape(
            style = bubbleStyle,
            isFromMe = effectiveOutgoing,
            showTail = drawTail,
            isFirstInCluster = isFirstInCluster,
            isLastInCluster = isLastInCluster,
            cornerRadiusDp = LocalWuppBubbleRadiusDp.current,
            tailOnTop = tailOnTop
        )
    }

    val hasVaultFile = remember(msg.localMediaPath) {
        !msg.localMediaPath.isNullOrBlank() &&
            File(msg.localMediaPath).let { it.exists() && it.length() > 0L }
    }
    val isViewOnceOpened = msg.viewOnceState == "STRIPPED" ||
        (msg.msgType == "VIEW_ONCE_STRIPPED" && msg.viewOnceState != "AVAILABLE")
    // Standard mode never downloads view-once media; it's opened in the official app instead.
    val viewOnceBridgeStatus by WaRealtimeService.bridgeStatus.collectAsStateWithLifecycle()
    val viewOnceDownloadAllowed = WaRealtimeService.isViewOnceDownloadAllowed(viewOnceBridgeStatus.isAndroidCompanion)
    val handleViewOnceTap: () -> Unit = {
        when {
            hasVaultFile -> onOpenMedia()
            !isViewOnceOpened && !viewOnceDownloadAllowed -> {
                if (!com.wa.beastclient.core.calling.OfficialWhatsAppHelper.openChat(context, msg.chatJid)) {
                    Toast.makeText(
                        context,
                        appString(R.string.chat_official_whatsapp_not_installed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            !isViewOnceOpened && isDownloadingMedia -> Toast.makeText(
                context,
                appString(R.string.chat_downloading_view_once_media),
                Toast.LENGTH_SHORT
            ).show()
            !isViewOnceOpened -> onPromptViewOnceDownload()
            else -> Toast.makeText(
                context,
                appString(R.string.chat_already_opened_on_phone),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val isDocCard = remember(msg.id, msg.msgType, msg.mimeType, msg.body, msg.isViewOnce, msg.isDeletedBySender) {
        isDocumentMessage(msg)
    }
    val isContactCard = remember(msg.id, msg.msgType, msg.isDeletedBySender) {
        isContactMessage(msg)
    }
    val parsedLocation = remember(msg.id, msg.msgType, msg.body, msg.mimeType, msg.isDeletedBySender) {
        if (msg.msgType == "LOCATION" && !msg.isDeletedBySender) {
            parseLocationPayload(msg.body, msg.mimeType)
        } else {
            null
        }
    }
    val isLocationCard = parsedLocation != null

    val tailOffsetDp = 5.5.dp
    val sideStartPad = when {
        isSticker -> 0.dp
        isBareJumboEmoji -> 2.dp
        isMediaCard || isLocationCard -> if (!isChannel && drawTail && !effectiveOutgoing) 8.5.dp else 3.dp
        isDocCard || isContactCard -> if (!isChannel && drawTail && !effectiveOutgoing) 11.5.dp else 6.dp
        else -> if (!isChannel && drawTail && !effectiveOutgoing) 15.5.dp else 10.dp
    }
    val sideEndPad = when {
        isSticker -> 0.dp
        isBareJumboEmoji -> 2.dp
        isMediaCard || isLocationCard -> if (!isChannel && drawTail && effectiveOutgoing) 8.5.dp else 3.dp
        isDocCard || isContactCard -> if (!isChannel && drawTail && effectiveOutgoing) 11.5.dp else 6.dp
        else -> if (!isChannel && drawTail && effectiveOutgoing) 15.5.dp else 10.dp
    }
    val topBottomPad = when {
        isSticker -> 0.dp
        isBareJumboEmoji -> 2.dp
        isMediaCard || isLocationCard -> 3.dp
        isDocCard || isContactCard -> 5.dp
        else -> 6.dp
    }
    val stickerSizeDp = LocalWuppStickerSizeDp.current
    val bubbleMaxW = when {
        isSticker -> (stickerSizeDp + 10).dp
        isMediaCard -> (MediaBubbleSizing.MAX_WIDTH_DP + 8f).dp
        isLocationCard -> 276.dp
        isContactCard -> 270.dp
        isDocCard -> 285.dp
        else -> 305.dp
    }
    val showGroupGutter = isGroup && !effectiveOutgoing
    // Forward button beside a downloaded photo or video (an album passes it only when all of it is).
    val showQuickForward = isMediaCard && (hasVaultFile || album.isNotEmpty()) &&
        onQuickForward != null && !isSelectionMode && !isChannel
    // The button sits in the row's side margin; without this it was squeezed out on narrow phones.
    val quickForwardRoom = if (showQuickForward) QUICK_FORWARD_BUTTON_DP.dp + 8.dp else 0.dp
    val nonTailStartAlign = if (classicBubbles && !isChannel && !isSticker && !isBareJumboEmoji && !effectiveOutgoing && !showTail) tailOffsetDp else 0.dp
    val nonTailEndAlign = if (classicBubbles && !isChannel && !isSticker && !isBareJumboEmoji && effectiveOutgoing && !showTail) tailOffsetDp else 0.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelectionMode) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSelect
                    )
                } else Modifier
            )
            .padding(
                start = when {
                    isChannel -> 4.dp
                    effectiveOutgoing -> (52.dp - quickForwardRoom).coerceAtLeast(0.dp)
                    else -> nonTailStartAlign
                },
                end = when {
                    isChannel -> 4.dp
                    effectiveOutgoing -> nonTailEndAlign
                    showGroupGutter -> (34.dp - quickForwardRoom).coerceAtLeast(0.dp)
                    else -> (48.dp - quickForwardRoom).coerceAtLeast(0.dp)
                }
            ),
        horizontalArrangement = when {
            isChannel -> Arrangement.Center
            effectiveOutgoing -> Arrangement.End
            else -> Arrangement.Start
        },
        verticalAlignment = Alignment.Top
    ) {
        if (showGroupGutter) {
            if (showSenderHeader) {
                val resolvedPrimary = senderDisplay?.primary ?: msg.senderName
                val showInitials = !hideProfilePictures && !hideContactNames &&
                    resolvedPrimary != "~ Member" && resolvedPrimary != "Group Admin"
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp, end = 6.dp)
                        .then(
                            if (!hideProfilePictures) {
                                Modifier.clickable {
                                    if (isSelectionMode) onToggleSelect() else onClickSenderAvatar()
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    ContactAvatar(
                        jid = msg.senderJid,
                        avatarPath = if (hideProfilePictures) null else senderAvatarPath,
                        isGroup = false,
                        size = 28.dp,
                        initialChar = if (showInitials) extractAvatarInitialChar(resolvedPrimary) else null,
                        hideAvatar = hideProfilePictures
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(34.dp))
            }
        }
        if (effectiveOutgoing && showQuickForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(end = 8.dp)
                    .size(QUICK_FORWARD_BUTTON_DP.dp)
                    .clip(CircleShape)
                    .background(if (colors.isDark) Color(0xD41F2428) else Color(0xE0FFFFFF))
                    .clickable(onClick = onQuickForward),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Forward,
                    contentDescription = appString(R.string.chat_forward_media),
                    tint = if (colors.isDark) Color.White else colors.textPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Column(
            // Measured after the forward button, so the bubble narrows a little rather than
            // pushing the button off a narrow screen.
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (effectiveOutgoing) Alignment.End else Alignment.Start
        ) {
        Box(
            modifier = Modifier
                .then(if (isChannel) Modifier.fillMaxWidth().widthIn(max = 390.dp) else Modifier.widthIn(max = bubbleMaxW))
                .onGloballyPositioned { coords ->
                    onBubbleBoundsChanged?.invoke(coords.boundsInRoot(), shape)
                }
                // Not clip(shape): touches far down a tall bubble with a tail or uneven corners missed (#559).
                .clipBubble(shape)
                .background(bubbleColor)
                .then(if (outlineBubbles && !isBareMedia) Modifier.border(1.2.dp, bubbleBorderColor, shape) else Modifier)
                .combinedClickable(
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelect()
                            return@combinedClickable
                        }
                        when {
                            msg.isEdited -> onClickEditBadge()
                            msg.isViewOnce || msg.msgType == "VIEW_ONCE_STRIPPED" || msg.viewOnceState == "STRIPPED" -> handleViewOnceTap()
                        isDocCard -> if (hasVaultFile) onOpenDocument() else onRequestDownload()
                        // A business message opens its picture only from the picture itself.
                        !msg.localMediaPath.isNullOrBlank() && msg.msgType != "PTT" && msg.msgType != "AUDIO" &&
                            msg.msgType != "INTERACTIVE" -> onOpenMedia()
                        msg.msgType == "IMAGE" || msg.msgType == "VIDEO" || msg.msgType == "GIF" -> onRequestDownload()
                    }
                },
                onLongClick = if (album.isNotEmpty()) onLongPressAlbum else onLongPress
            )
            .padding(start = sideStartPad, end = sideEndPad, top = topBottomPad, bottom = topBottomPad)
        ) {
            val useTightIntrinsicWidth = !msg.quotedId.isNullOrBlank() &&
                !isChannel && !isMediaCard && !isDocCard && !isContactCard &&
                msg.msgType != "PTT" && msg.msgType != "AUDIO"
            // Forced right-to-left text needs the bubble to size itself first so short text can
            // sit on the right edge of a wider bubble (media, quotes, headers).
            val useRtlIntrinsicWidth = !useTightIntrinsicWidth && !isContactCard &&
                msg.msgType != "PTT" && msg.msgType != "AUDIO" &&
                com.wa.beastclient.ui.theme.LocalWuppChatTextDirection.current ==
                com.wa.beastclient.domain.stealth.ChatTextDirection.RTL
            Column(
                modifier = if (useTightIntrinsicWidth || useRtlIntrinsicWidth) Modifier.width(IntrinsicSize.Max) else Modifier
            ) {
                // Sender color label in Groups
                val cleanSenderJid = msg.senderJid.takeIf {
                    it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, msg.chatJid)
                }.orEmpty()
                val senderPrimary = senderDisplay?.primary
                    ?.takeIf { it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, msg.chatJid) }
                    ?: msg.senderName.takeIf {
                        it.isNotBlank() && !DeviceContactFallbackResolver.isGroupJidLikeIdentifier(it, msg.chatJid)
                    }
                    ?: cleanSenderJid.substringBefore("@").takeIf { it.isNotBlank() }
                    ?: "~ Member"
                if (isGroup && !effectiveOutgoing && showSenderHeader && senderPrimary.isNotBlank()) {
                    val palette = listOf(Color(0xFF4FB3E8), Color(0xFFFFB74D), Color(0xFF7CE8A5), Color(0xFFF48FB1))
                    val colorKey = senderDisplay?.keyForColor?.takeIf {
                        it.isNotBlank() && it != "participant" && it != "group"
                    } ?: cleanSenderJid.takeIf { it.isNotBlank() } ?: msg.senderName.ifBlank { msg.id }
                    val c = palette[abs(colorKey.hashCode()) % palette.size]
                    val resolvedPrimary = StealthMatrixManager.maskGroupSenderIfHidden(senderPrimary, hideContactNames)
                    val resolvedPhone = if (hideContactNames) "" else senderDisplay?.secondaryPhone.orEmpty()
                    Row(
                        modifier = Modifier
                            .then(
                                if (!isSelectionMode && !hideProfilePictures) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onClickSenderAvatar
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                when {
                                    isMediaCard -> Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    isDocCard -> Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                                    else -> Modifier.padding(bottom = 2.dp)
                                }
                            ),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = resolvedPrimary,
                            color = c,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = WuppTextSize.BodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isSenderAdmin || senderDisplay?.keyForColor == "admin") {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = appString(R.string.chat_group_admin),
                                tint = colors.accentGreen,
                                modifier = Modifier.size(12.5.dp)
                            )
                        }
                        if (resolvedPhone.isNotBlank()) {
                            Text(
                                text = resolvedPhone,
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Caption,
                                maxLines = 1
                            )
                        }
                    }
                    // Member label the person set for this group, e.g. "Moderator" (#403).
                    val labelContext = LocalContext.current
                    val labelVersion by MemberLabelStore.version.collectAsStateWithLifecycle()
                    val memberLabel = remember(msg.chatJid, cleanSenderJid, msg.senderJid, labelVersion, hideContactNames) {
                        if (hideContactNames) "" else MemberLabelStore.labelFor(
                            labelContext,
                            msg.chatJid,
                            listOfNotNull(
                                cleanSenderJid,
                                msg.senderJid,
                                WaRealtimeService.persistedLidToPn[cleanSenderJid]
                            )
                        )
                    }
                    if (memberLabel.isNotBlank()) {
                        Text(
                            text = memberLabel,
                            color = c,
                            fontSize = WuppTextSize.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(bottom = 3.dp)
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .background(c.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }

                val tagLabelModifier = when {
                    isMediaCard -> Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    isDocCard -> Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                    else -> Modifier.padding(top = 1.dp, bottom = 4.dp)
                }
                // "Broadcast" on a message the sender sent through their broadcast list.
                if (msg.isBroadcast && !msg.isFromMe && !msg.isDeletedBySender) {
                    MessageTagLabel(
                        icon = Icons.Rounded.Campaign,
                        text = stringResource(R.string.chat_broadcast_message),
                        modifier = tagLabelModifier
                    )
                }
                // "Forwarded" above the message, like WhatsApp; 5 forwards or more reads "Forwarded many times".
                if (msg.isForwarded && !msg.isDeletedBySender) {
                    MessageTagLabel(
                        icon = Icons.AutoMirrored.Rounded.Forward,
                        text = stringResource(
                            if (WaRealtimeService.isFrequentlyForwarded(msg)) R.string.chat_forwarded_many_times
                            else R.string.chat_forwarded
                        ),
                        modifier = tagLabelModifier
                    )
                }

                // Quoted Context Banner with full-height accent bar + media glyph + 50dp square thumbnail
                if (!msg.quotedId.isNullOrBlank()) {
                    val rawQuoted = msg.quotedSender.orEmpty()
                    val rawQPrimary = quotedDisplay?.primary?.takeIf { it.isNotBlank() } ?: when {
                        isChannel && (rawQuoted.isBlank() || rawQuoted == msg.chatJid || rawQuoted.endsWith("@newsletter")) ->
                            channelDisplayName.ifBlank { appString(R.string.chat_channel) }
                        rawQuoted.endsWith("@newsletter") ->
                            channelDisplayName.ifBlank { rawQuoted.substringBefore("@") }
                        rawQuoted.contains("@") -> rawQuoted.substringBefore("@")
                        rawQuoted.isNotBlank() -> rawQuoted
                        else -> appString(R.string.chat_quoted_message)
                    }
                    val qPrimary = if (hideContactNames && rawQPrimary != com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)) appString(R.string.chat_member) else rawQPrimary
                    val qPhone = if (hideContactNames) "" else quotedDisplay?.secondaryPhone.orEmpty()
                    val qAccent = when {
                        isChannel || qPrimary == com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you) -> colors.brightGreen
                        else -> listOf(
                            Color(0xFF4FB3E8),
                            Color(0xFFFFB74D),
                            Color(0xFF7CE8A5),
                            Color(0xFFF48FB1)
                        )[abs((quotedDisplay?.keyForColor ?: rawQuoted).hashCode()) % 4]
                    }
                    // Type from the stored quoted message, else from the reply itself (#481).
                    val qTypeUpper = QuotedPreview.type(quotedMsgType, msg.quotedType, msg.quotedBody)
                    val qIsVisualMedia = qTypeUpper == "IMAGE" || qTypeUpper == "VIDEO" || qTypeUpper == "GIF" || qTypeUpper == "STICKER"
                    val hasQuotedThumb = !quotedIsViewOnce && !quotedMediaPath.isNullOrBlank() && qIsVisualMedia
                    // Not downloaded (or not stored here): the small preview that came with it.
                    val quotedPreviewId = msg.quotedId?.trim().orEmpty()
                    val usePreviewThumb = !hasQuotedThumb && !quotedIsViewOnce && qTypeUpper != "STICKER" && qIsVisualMedia
                    val quotedThumbContext = LocalContext.current
                    val quotedThumbBmp by produceState<ImageBitmap?>(
                        initialValue = if (usePreviewThumb) MediaThumbs.cachedSharp(quotedPreviewId) else null,
                        quotedMediaPath,
                        qTypeUpper,
                        quotedIsViewOnce,
                        quotedPreviewId
                    ) {
                        value = when {
                            hasQuotedThumb -> withContext(Dispatchers.IO) {
                                decodeQuotedThumbnailBitmap(quotedMediaPath, qTypeUpper == "VIDEO")
                            }
                            usePreviewThumb -> withContext(Dispatchers.IO) {
                                MediaThumbs.loadSharp(quotedThumbContext, quotedPreviewId)
                            }
                            else -> null
                        }
                    }
                    val durationSuffix = if (quotedDurationSec > 0) " (${formatVideoDuration(quotedDurationSec)})" else ""
                    val mediaTypeFallback = when (qTypeUpper) {
                        "IMAGE" -> appString(R.string.chat_photo)
                        "VIDEO" -> appString(R.string.chat_video_2, durationSuffix)
                        "PTT", "AUDIO" -> appString(R.string.chat_voice_message_2, durationSuffix)
                        "DOCUMENT" -> appString(R.string.contact_info_document)
                        "STICKER" -> appString(R.string.ui_chat_sticker)
                        "GIF" -> "GIF"
                        else -> ""
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(min = 148.dp)
                            .padding(
                                start = if (isMediaCard) 3.dp else 0.dp,
                                end = if (isMediaCard) 3.dp else 0.dp,
                                bottom = 5.dp
                            )
                            .height(IntrinsicSize.Min)
                            .heightIn(min = 46.dp, max = 56.dp)
                            .clip(RoundedCornerShape(WuppRadius.Small))
                            .background(colors.quotedBg)
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) {
                                        onToggleSelect()
                                    } else {
                                        val targetId = msg.quotedId?.trim().orEmpty()
                                        if (targetId.isNotEmpty()) {
                                            onClickQuoted(targetId)
                                        }
                                    }
                                },
                                onLongClick = onLongPress
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(qAccent)
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.5.dp, vertical = 5.5.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = qPrimary,
                                    color = qAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = WuppTextSize.BodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (qPhone.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = qPhone,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Caption,
                                        maxLines = 1
                                    )
                                }
                            }
                            // An old stored "Photo" placeholder shows as the translated label instead.
                            val quotedText = QuotedPreview.text(msg.quotedBody, qTypeUpper)
                            val resolvedQuotedBody = if (quotedMentionsCsv.isNotBlank() && mentionDisplayResolver != null) {
                                resolveMentionsInText(quotedText, quotedMentionsCsv, mentionDisplayResolver)
                            } else {
                                quotedText
                            }
                            val displayQuotedText = resolvedQuotedBody.ifBlank {
                                mediaTypeFallback.ifBlank { appString(R.string.chat_input_placeholder) }
                            }
                            val quotedTint = if (colors.isDark) Color(0xFFBDC5CC) else colors.textSecondary
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                when {
                                    quotedIsViewOnce -> {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_view_once),
                                            contentDescription = null,
                                            tint = quotedTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    qTypeUpper == "VIDEO" || qTypeUpper == "GIF" -> {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = null,
                                            tint = quotedTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    qTypeUpper == "PTT" || qTypeUpper == "AUDIO" -> {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = null,
                                            tint = quotedTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    qTypeUpper == "IMAGE" -> {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoCamera,
                                            contentDescription = null,
                                            tint = quotedTint,
                                            modifier = Modifier.size(13.5.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = displayQuotedText,
                                    color = quotedTint,
                                    fontSize = WuppTextSize.BodySmall,
                                    lineHeight = 16.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (quotedThumbBmp != null) {
                            Box(
                                modifier = Modifier.size(50.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = quotedThumbBmp!!,
                                    contentDescription = mediaTypeFallback.ifBlank { appString(R.string.chat_quoted_media) },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (qTypeUpper == "VIDEO") {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x9912171B)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                when {
                    // Already opened / stripped View-Once with no local file: one slim line, like WhatsApp.
                    isViewOnceOpened && !hasVaultFile -> {
                        ViewOnceSlimRow(
                            text = appString(R.string.chat_opened, ""),
                            iconTint = colors.textSecondary,
                            textColor = colors.textSecondary,
                            italic = true,
                            contentDescription = appString(R.string.chat_view_once_opened),
                            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                            msg = msg,
                            onClick = { if (isSelectionMode) onToggleSelect() else handleViewOnceTap() },
                            onLongClick = onLongPress
                        )
                    }

                    // Not opened, standard mode: can't be opened here. Points to the official app.
                    msg.isViewOnce && !viewOnceDownloadAllowed && !hasVaultFile -> {
                        val voKind = when (msg.msgType.uppercase()) {
                            "VIDEO" -> appString(R.string.chat_video)
                            "PTT", "AUDIO" -> appString(R.string.chat_voice_message)
                            "IMAGE" -> appString(R.string.chat_photo)
                            else -> ""
                        }
                        ViewOnceSlimRow(
                            text = appString(R.string.chat_view_once_open_in_official_whatsapp),
                            iconTint = if (effectiveOutgoing) colors.textPrimary else colors.brightGreen,
                            textColor = colors.textPrimary,
                            italic = false,
                            contentDescription = appString(R.string.chat_view_once, voKind),
                            timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                            msg = msg,
                            onClick = { if (isSelectionMode) onToggleSelect() else handleViewOnceTap() },
                            onLongClick = onLongPress
                        )
                    }

                    // Active (or locally retained) View-Once (Photo, Video, Voice message)
                    msg.isViewOnce -> {
                        val voLabel = when (msg.msgType.uppercase()) {
                            "VIDEO" -> "Video"
                            "PTT", "AUDIO" -> appString(R.string.full_screen_media_viewer_voice_message)
                            "IMAGE" -> appString(R.string.chat_photo)
                            else -> "View once"
                        }
                        val tintColor = when {
                            isViewOnceOpened -> colors.textSecondary
                            effectiveOutgoing -> colors.textPrimary
                            else -> colors.brightGreen
                        }
                        val subLabel = when {
                            hasVaultFile && isViewOnceOpened ->
                                appString(R.string.view_once_marked_seen_tap_to_view)
                            hasVaultFile && (msg.msgType == "PTT" || msg.msgType == "AUDIO") ->
                                appString(R.string.chat_tap_to_play, formatVideoDuration(msg.durationSec))
                            hasVaultFile -> appString(R.string.chat_saved_in_gallery_tap_to_view)
                            isDownloadingMedia -> appString(R.string.document_message_card_downloading)
                            !mediaDownloadError.isNullOrBlank() -> mediaDownloadError
                            msg.durationSec > 0 -> appString(R.string.chat_tap_to_download, formatVideoDuration(msg.durationSec))
                            else -> appString(R.string.contact_info_tap_to_download)
                        }
                        Row(
                            modifier = Modifier
                                .widthIn(min = 195.dp)
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) onToggleSelect() else handleViewOnceTap()
                                    },
                                    onLongClick = onLongPress
                                )
                                .padding(horizontal = 2.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(tintColor.copy(alpha = 0.16f))
                                    .border(0.65.dp, tintColor.copy(alpha = 0.34f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isDownloadingMedia && !hasVaultFile) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = tintColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_view_once),
                                        contentDescription = appString(R.string.chat_view_once, voLabel),
                                        tint = tintColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = voLabel,
                                    color = tintColor,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = WuppTextSize.BodyLarge
                                )
                                Text(
                                    text = subLabel,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!hasVaultFile && !isDownloadingMedia) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = appString(R.string.chat_download_view_once),
                                    tint = tintColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(modifier = Modifier.align(Alignment.End)) {
                            MessageMetaCluster(
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                isEdited = msg.isEdited,
                                isEphemeral = msg.isEphemeral,
                                isDeleted = msg.isDeletedBySender,
                                deletedAtMs = msg.deletedAt,
                                isFromMe = msg.isFromMe,
                                deliveryStatus = msg.deliveryStatus,
                                isPinned = msg.isPinned
                            )
                        }
                    }

                    // Voice Note (PTT) / Audio
                    msg.msgType == "PTT" || msg.msgType == "AUDIO" -> {
                        val hasAudioFile = remember(msg.localMediaPath) {
                            !msg.localMediaPath.isNullOrBlank() &&
                                File(msg.localMediaPath).let { it.exists() && it.length() > 0L }
                        }
                        val transcriptState by com.wa.beastclient.data.media.VoiceTranscriptionManager.state
                            .collectAsStateWithLifecycle()
                        LaunchedEffect(msg.id, hasAudioFile) {
                            if (!hasAudioFile && !isDownloadingMedia && mediaDownloadError == null) {
                                onAutoRequestDownload()
                            }
                        }
                        Box {
                            VoiceNoteBubble(
                                msg = msg,
                                ghostPlayedActive = ghostPlayedActive,
                                onManualSendPlayedReceipt = onManualSendPlayedReceipt,
                                onRequestDownload = onRequestDownload,
                                isDownloadingMedia = isDownloadingMedia,
                                mediaDownloadError = mediaDownloadError,
                                avatarJid = when {
                                    msg.isFromMe -> ownAvatarJid
                                    isGroup -> msg.senderJid
                                    else -> msg.chatJid
                                },
                                avatarPath = if (msg.isFromMe) ownAvatarPath else senderAvatarPath,
                                hideAvatar = hideProfilePictures,
                                onClickAvatar = if (msg.isFromMe || isSelectionMode) null else onClickSenderAvatar,
                                resolvedSenderLabel = senderDisplay?.primary,
                                transcriptEnabled = transcriptState.isReady,
                                isTranscribing = msg.id in transcriptState.activeMessageIds,
                                transcriptError = transcriptState.failedMessageIds[msg.id],
                                onRequestTranscribe = onRequestTranscribe
                            )
                            if (isSelectionMode) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onToggleSelect,
                                            onLongClick = onLongPress
                                        )
                                )
                            }
                        }
                    }

                    // Call entry: what happened, and a tap to call back the same way
                    msg.msgType == "CALL" -> {
                        val callInfo = remember(msg.id, msg.body, msg.durationSec, msg.isFromMe) { parseCallLog(msg) }
                        // One layer with the time inline, and no ticks: a call isn't a delivered message.
                        Box(modifier = Modifier.widthIn(min = 210.dp, max = 260.dp)) {
                            CallMessageCard(
                                info = callInfo,
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                onClick = {
                                    if (isSelectionMode) onToggleSelect()
                                    else onCallBackMessage(callInfo.isVideo)
                                },
                                onLongClick = {
                                    if (isSelectionMode) onLongPress()
                                    else (onLongClickCallMessage ?: onLongPress).invoke()
                                }
                            )
                        }
                    }

                    // Photo / Video / GIF (auto-download images/GIFs; videos stay tap-to-download)
                    album.isNotEmpty() -> {
                        Column {
                            MediaAlbumGrid(
                                items = album,
                                newest = msg,
                                isSelectionMode = isSelectionMode,
                                isItemDownloading = isAlbumItemDownloading,
                                onOpenItem = onOpenAlbumItem,
                                onDownloadItem = onDownloadAlbumItem,
                                onOpenAlbum = onOpenAlbum,
                                onToggleSelect = onToggleSelect,
                                onLongPress = onLongPressAlbum,
                                showTime = albumCaption.isBlank(),
                                onCancelItemUpload = onCancelAlbumItemUpload,
                                onRetryItemUpload = onRetryAlbumItemUpload
                            )
                            // The caption goes under the whole album, with the time, like WhatsApp (#622).
                            if (albumCaption.isNotBlank()) {
                                Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                                    InlineTimestampMessage(
                                        // The caption may come from another photo in the album: only load more text when it's this one's.
                                        msg = msg.displayCopy(
                                            body = albumCaption,
                                            isBodyCut = msg.isBodyCut && msg.body == albumCaption
                                        ),
                                        mentionDisplayResolver = mentionDisplayResolver
                                    )
                                }
                            }
                        }
                    }
                    msg.msgType == "IMAGE" || msg.msgType == "VIDEO" || msg.msgType == "GIF" -> {
                        val localFile = remember(msg.localMediaPath) {
                            msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
                                File(p).takeIf { it.exists() && it.length() > 0L }
                            }
                        }
                        val isImageGif = msg.mimeType.equals("image/gif", ignoreCase = true) ||
                            localFile?.extension.equals("gif", ignoreCase = true) == true
                        val isVideo = !isImageGif && (
                            msg.msgType == "VIDEO" ||
                                msg.msgType == "GIF" ||
                                msg.mimeType.startsWith("video/", ignoreCase = true)
                            )
                        val isPureVideo = msg.msgType == "VIDEO" ||
                            (msg.mimeType.startsWith("video/", ignoreCase = true) && msg.msgType != "GIF")
                        // Part A6.5: your own photo or video on its way up, or not sent.
                        val showUploadState = msg.isFromMe && !isSelectionMode &&
                            (msg.deliveryStatus == OutboxStatus.PENDING || msg.deliveryStatus == OutboxStatus.FAILED)
                        // Cached previews show at once and at their real size when a bubble scrolls
                        // back in; before, every bubble re-decoded its photo (or re-extracted a video
                        // frame) each time it appeared, and jumped in size when that finished.
                        val previewKey = if (localFile != null && !isImageGif) {
                            mediaPreviewCacheKey(localFile.absolutePath, isVideo)
                        } else {
                            null
                        }
                        val mediaScreenSettled = LocalScreenSettled.current
                        val previewMeta by produceState(
                            initialValue = previewKey?.let { MediaPreviewCache.get(it) },
                            key1 = localFile?.absolutePath,
                            key2 = isVideo,
                            key3 = isImageGif
                        ) {
                            value = if (localFile == null || isImageGif || previewKey == null) {
                                null
                            } else {
                                MediaPreviewCache.get(previewKey) ?: run {
                                    // A photo that isn't cached yet decodes after the chat has slid in,
                                    // so the slide doesn't stutter. Its box already has the right size.
                                    awaitScreenSettled(mediaScreenSettled)
                                    withContext(Dispatchers.IO) {
                                        loadMediaPreviewMeta(localFile.absolutePath, isVideo)
                                    }
                                }
                            }
                        }
                        LaunchedEffect(msg.id, localFile != null) {
                            // Never auto-request full VIDEO on scroll so large videos never auto-download
                            if (localFile == null && !isPureVideo && !isDownloadingMedia && mediaDownloadError == null) {
                                onAutoRequestDownload()
                            }
                        }
                        val loadedBmp = previewMeta?.bitmap
                        // The small preview that came with the message, softly blurred, shown until the
                        // real picture is here: before download, and while a downloaded one decodes (#481).
                        val thumbContext = LocalContext.current
                        val needsPreviewThumb = loadedBmp == null && !(localFile != null && isImageGif)
                        val previewThumb by produceState(
                            initialValue = if (needsPreviewThumb) MediaThumbs.cachedBlurred(msg.id) else null,
                            msg.id,
                            needsPreviewThumb
                        ) {
                            if (needsPreviewThumb && value == null) {
                                value = withContext(Dispatchers.IO) { MediaThumbs.loadBlurred(thumbContext, msg.id) }
                            }
                        }
                        val origW = previewMeta?.origWidth?.takeIf { it > 0 } ?: (loadedBmp?.width ?: 0)
                        val origH = previewMeta?.origHeight?.takeIf { it > 0 } ?: (loadedBmp?.height ?: 0)
                        // Shape for the box, best first: the decoded file, the size the sender
                        // reported, then the embedded preview (same shape, just tiny). The last one
                        // covers messages that came without a size, so their box doesn't jump (A6.1).
                        val (shapeW, shapeH) = inlineMediaShape(
                            decodedW = origW, decodedH = origH,
                            reportedW = msg.mediaWidth, reportedH = msg.mediaHeight,
                            thumbW = previewThumb?.width ?: 0, thumbH = previewThumb?.height ?: 0
                        )
                        val mediaRatio = if (shapeW > 0 && shapeH > 0) {
                            (shapeW.toFloat() / shapeH.toFloat()).coerceIn(0.45f, 2.2f)
                        } else {
                            null
                        }
                        // Official WhatsApp HD thresholds: videos >= 720p, photos >= 2000px longest side
                        // Also "HD" when WhatsApp sent an HD copy (hidden as a duplicate, #412), and judged from the
                        // size the sender reported, so the badge shows before download too.
                        val hdCheckW = if (origW > 0 && origH > 0) origW else msg.mediaWidth
                        val hdCheckH = if (origW > 0 && origH > 0) origH else msg.mediaHeight
                        val isHdMedia = (msg.hasHdCopy && !isImageGif) || if (hdCheckW > 0 && hdCheckH > 0) {
                            val minSide = minOf(hdCheckW, hdCheckH)
                            val maxSide = maxOf(hdCheckW, hdCheckH)
                            if (isPureVideo) (minSide >= 720 || maxSide >= 1280)
                            else if (!isVideo && !isImageGif) maxSide >= 2000
                            else false
                        } else {
                            false
                        }
                        // Real shape inside a max box: uses the decoded file when we have it, else the
                        // size the sender reported, so the bubble is right before download and doesn't jump.
                        val mediaScreenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
                        val (mediaWidthDp, mediaHeightDp) = if (isChannel) {
                            null to (mediaRatio?.let { (340f / it).coerceIn(170f, 340f).dp } ?: 220.dp)
                        } else {
                            val fitted = MediaBubbleSizing.fit(
                                mediaWidth = shapeW,
                                mediaHeight = shapeH,
                                maxWidthDp = MediaBubbleSizing.maxWidthFor(mediaScreenWidthDp)
                            )
                            fitted.widthDp.dp to fitted.heightDp.dp
                        }
                        // Image corners follow the bubble: inset by the thin edge, or flush when the
                        // outline style draws no frame around a bare photo.
                        val bubbleRadiusDp = LocalWuppBubbleRadiusDp.current.toFloat()
                        val mediaCornerRadius = when {
                            isChannel -> WuppRadius.Medium
                            outlineBubbles && isBareMedia -> bubbleRadiusDp.dp
                            else -> (bubbleRadiusDp - 3f).coerceAtLeast(4f).dp
                        }
                        val mediaBoxSizeMod = if (mediaWidthDp != null) {
                            Modifier.width(mediaWidthDp).height(mediaHeightDp)
                        } else {
                            Modifier.fillMaxWidth().height(mediaHeightDp)
                        }
                        Box(
                            modifier = mediaBoxSizeMod
                                // So the full-screen viewer can grow out of this bubble.
                                .trackMediaOrigin(msg.id)
                                .clip(RoundedCornerShape(mediaCornerRadius))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) {
                                            onToggleSelect()
                                        } else if (localFile != null) {
                                            onOpenMedia()
                                        } else {
                                            onRequestDownload()
                                        }
                                    },
                                    onLongClick = onLongPress
                                )
                        ) {
                            if (localFile != null) {
                                if (isImageGif) {
                                    coil3.compose.AsyncImage(
                                        model = localFile,
                                        contentDescription = msg.body.ifBlank { "GIF" },
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (loadedBmp != null) {
                                    // The real picture fades in over the blurred preview, like
                                    // WhatsApp. One already in memory (scrolling back) shows at once.
                                    val sharpAlpha = remember(msg.id) {
                                        androidx.compose.animation.core.Animatable(if (previewThumb == null) 1f else 0f)
                                    }
                                    LaunchedEffect(msg.id) {
                                        sharpAlpha.animateTo(
                                            1f,
                                            tween(durationMillis = WuppMotion.MEDIUM_MS, easing = WuppMotion.StandardEasing)
                                        )
                                    }
                                    if (sharpAlpha.value < 1f) {
                                        previewThumb?.let { thumb ->
                                            Image(
                                                bitmap = thumb,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Image(
                                        bitmap = loadedBmp,
                                        contentDescription = msg.body,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = sharpAlpha.value }
                                    )
                                } else if (previewThumb != null) {
                                    Image(
                                        bitmap = previewThumb!!,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color(0xFF1A2228), Color(0xFF0E1418))
                                                )
                                            )
                                    )
                                }
                                val isGif = isVideo && !isPureVideo
                                if (isGif && !showUploadState) {
                                    InlineGif(
                                        file = localFile,
                                        canReplay = !isSelectionMode,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                // Soft bottom gradient scrim for legible HD badge, duration, and timestamp
                                if (isVideo || isHdMedia || msg.body.isBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                                                )
                                            )
                                    )
                                }
                                if (isPureVideo && !showUploadState) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.50f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = appString(R.string.chat_play_video),
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                if (isHdMedia || (isPureVideo && msg.durationSec > 0)) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 8.dp, bottom = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isHdMedia) {
                                            HdMediaBadge()
                                        }
                                        if (isPureVideo && msg.durationSec > 0) {
                                            Text(
                                                text = formatVideoDuration(msg.durationSec),
                                                color = Color.White,
                                                fontSize = WuppTextSize.BodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            } else {
                                val thumb = previewThumb
                                val sizeLabel = formatMediaSizeLabel(msg.fileSize)
                                val typeLabel = if (isVideo) appString(R.string.chat_video_2, "") else appString(R.string.chat_photo)
                                val stateLabel = when {
                                    isDownloadingMedia -> if (sizeLabel.isNotBlank()) appString(R.string.chat_downloading, sizeLabel) else appString(R.string.document_message_card_downloading)
                                    mediaDownloadError != null -> appString(R.string.chat_tap_to_retry, sizeLabel)
                                    else -> typeLabel + sizeLabel
                                }
                                val showRetryColor = mediaDownloadError != null && !isDownloadingMedia
                                val downloadIcon = if (isVideo || msg.fileSize > 0) Icons.Rounded.Download else Icons.Rounded.Image
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colors.quotedBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (thumb != null) {
                                        // Blurred preview with a compact download pill on top (#481).
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.10f))
                                        )
                                        val pillLabel = when {
                                            isDownloadingMedia || mediaDownloadError != null -> stateLabel
                                            sizeLabel.isNotBlank() -> sizeLabel.removePrefix(" · ")
                                            else -> typeLabel
                                        }
                                        if (!showUploadState) Row(
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.58f))
                                                .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (isDownloadingMedia) {
                                                CircularProgressIndicator(
                                                    color = Color.White,
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = downloadIcon,
                                                    contentDescription = appString(R.string.chat_doc_download, msg.msgType),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Text(
                                                text = pillLabel,
                                                color = if (showRetryColor) Color(0xFFFFB74D) else Color.White,
                                                fontSize = WuppTextSize.BodySmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else if (!showUploadState) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x73000000)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isDownloadingMedia) {
                                                    CircularProgressIndicator(
                                                        color = colors.accentGreen,
                                                        modifier = Modifier.size(28.dp),
                                                        strokeWidth = 2.5.dp
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = downloadIcon,
                                                        contentDescription = appString(R.string.chat_doc_download, msg.msgType),
                                                        tint = Color.White,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = stateLabel,
                                                color = if (showRetryColor) Color(0xFFFFB74D) else colors.textSecondary,
                                                fontSize = WuppTextSize.BodySmall
                                            )
                                        }
                                    }
                                    if (isVideo && msg.durationSec > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(start = 8.dp, bottom = 7.dp)
                                        ) {
                                            Text(
                                                text = formatVideoDuration(msg.durationSec),
                                                color = Color.White,
                                                fontSize = WuppTextSize.BodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                            if (msg.body.isBlank()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 8.dp, bottom = 6.dp)
                                ) {
                                    MessageMetaCluster(
                                        timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                        isEdited = msg.isEdited,
                                        isEphemeral = msg.isEphemeral,
                                        isDeleted = msg.isDeletedBySender,
                                        deletedAtMs = msg.deletedAt,
                                        isFromMe = msg.isFromMe,
                                        deliveryStatus = msg.deliveryStatus,
                                        tintOverride = Color.White.copy(alpha = 0.94f),
                                        isPinned = msg.isPinned,
                                        compact = true
                                    )
                                }
                            }
                            if (showUploadState) {
                                UploadStateOverlay(
                                    messageId = msg.id,
                                    notSent = msg.deliveryStatus == OutboxStatus.FAILED,
                                    onCancel = onCancelUpload,
                                    onRetry = onRetryUpload,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                        if (msg.body.isNotBlank()) {
                            Box(modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)) {
                                InlineTimestampMessage(
                                    msg = msg,
                                    mentionDisplayResolver = mentionDisplayResolver
                                )
                            }
                        }
                    }

                    // Location card (WhatsApp-style map preview + place name + address + tap to open Maps)
                    parsedLocation != null -> {
                        LocationMessageCard(
                            msg = msg,
                            payload = parsedLocation,
                            colors = colors,
                            onClick = {
                                if (isSelectionMode) onToggleSelect()
                                else openLocationInMaps(context, parsedLocation)
                            },
                            onLongClick = onLongPress,
                            metaCluster = {
                                MessageMetaCluster(
                                    timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                    isEdited = msg.isEdited,
                                    isEphemeral = msg.isEphemeral,
                                    isDeleted = msg.isDeletedBySender,
                                    deletedAtMs = msg.deletedAt,
                                    isFromMe = msg.isFromMe,
                                    deliveryStatus = msg.deliveryStatus,
                                    isPinned = msg.isPinned
                                )
                            }
                        )
                    }

                    // Poll (#443): options with live vote counts; tap to vote.
                    msg.msgType == "POLL" && !msg.isDeletedBySender -> {
                        val pollDao = remember { com.wa.beastclient.data.db.WaUiDatabase.getInstance(context).waDao() }
                        val poll by remember(msg.id) { pollDao.observePoll(msg.id) }.collectAsStateWithLifecycle(initialValue = null)
                        val pollVotes by remember(msg.id) { pollDao.observePollVotes(msg.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
                        Box {
                            com.wa.beastclient.ui.components.PollMessageCard(
                                question = msg.body,
                                poll = poll,
                                votes = pollVotes,
                                isFromMe = effectiveOutgoing,
                                canVote = onPollVote != null && !isSelectionMode && poll != null,
                                voterName = pollVoterName,
                                onVote = { picked -> onPollVote?.invoke(picked) },
                                onLongClick = onLongPress,
                                onBlockedTap = { if (isSelectionMode) onToggleSelect() }
                            )
                            if (isSelectionMode) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onToggleSelect,
                                            onLongClick = onLongPress
                                        )
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            MessageMetaCluster(
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                isEdited = msg.isEdited,
                                isEphemeral = msg.isEphemeral,
                                isDeleted = msg.isDeletedBySender,
                                deletedAtMs = msg.deletedAt,
                                isFromMe = msg.isFromMe,
                                deliveryStatus = msg.deliveryStatus,
                                isPinned = msg.isPinned
                            )
                        }
                    }

                    // Business message with buttons, a list or cards (banks, shops, deliveries).
                    msg.msgType == "INTERACTIVE" && !msg.isDeletedBySender -> {
                        val card = remember(msg.interactiveJson, msg.body) {
                            com.wa.beastclient.ui.components.parseInteractiveCard(msg.interactiveJson)
                                ?: com.wa.beastclient.ui.components.InteractiveCard(body = msg.body)
                        }
                        com.wa.beastclient.ui.components.InteractiveMessageCard(
                            msg = msg,
                            card = card,
                            isSelectionMode = isSelectionMode,
                            isDownloading = isDownloadingMedia,
                            downloadError = mediaDownloadError,
                            onRequestDownload = onRequestDownload,
                            onAutoRequestDownload = onAutoRequestDownload,
                            onOpenPicture = onOpenMedia,
                            onToggleSelect = onToggleSelect,
                            onLongClick = onLongPress,
                            metaCluster = {
                                MessageMetaCluster(
                                    timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                    isEdited = msg.isEdited,
                                    isEphemeral = msg.isEphemeral,
                                    isDeleted = msg.isDeletedBySender,
                                    deletedAtMs = msg.deletedAt,
                                    isFromMe = msg.isFromMe,
                                    deliveryStatus = msg.deliveryStatus,
                                    isPinned = msg.isPinned
                                )
                            }
                        )
                    }

                    // Contact card (vCard attachment)
                    isContactCard -> {
                        Box {
                            ContactMessageCard(
                                msg = msg,
                                colors = colors,
                                onLongClick = onLongPress,
                                onMessageClick = { phone ->
                                    if (isSelectionMode) {
                                        onToggleSelect()
                                    } else {
                                        val digits = phone.filter { it.isDigit() }
                                        if (digits.isNotBlank()) {
                                            val targetJid = "$digits@s.whatsapp.net"
                                            onNavigateToChat(targetJid)
                                        }
                                    }
                                }
                            )
                            if (isSelectionMode) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onToggleSelect,
                                            onLongClick = onLongPress
                                        )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = 4.dp)
                        ) {
                            MessageMetaCluster(
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                isEdited = msg.isEdited,
                                isEphemeral = msg.isEphemeral,
                                isDeleted = msg.isDeletedBySender,
                                deletedAtMs = msg.deletedAt,
                                isFromMe = msg.isFromMe,
                                deliveryStatus = msg.deliveryStatus,
                                isPinned = msg.isPinned
                            )
                        }
                    }

                    // Documents (PDFs, Office files, archives, etc.)
                    isDocCard -> {
                        val localDocFile = remember(msg.localMediaPath) {
                            msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
                                File(p).takeIf { it.exists() && it.length() > 0L }
                            }
                        }
                        LaunchedEffect(msg.id, localDocFile != null) {
                            if (localDocFile == null && !isDownloadingMedia && mediaDownloadError == null) {
                                onAutoRequestDownload()
                            }
                        }
                        DocumentMessageCard(
                            msg = msg,
                            localFile = localDocFile,
                            colors = colors,
                            isDownloading = isDownloadingMedia,
                            errorMsg = mediaDownloadError,
                            onClick = {
                                if (isSelectionMode) onToggleSelect()
                                else if (localDocFile != null) onOpenDocument()
                                else onRequestDownload()
                            },
                            onLongClick = onLongPress,
                            onSaveToDownloads = if (localDocFile != null && !isSelectionMode) onSaveDocument else null
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = 4.dp)
                        ) {
                            MessageMetaCluster(
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                isEdited = msg.isEdited,
                                isEphemeral = msg.isEphemeral,
                                isDeleted = msg.isDeletedBySender,
                                deletedAtMs = msg.deletedAt,
                                isFromMe = msg.isFromMe,
                                deliveryStatus = msg.deliveryStatus,
                                isPinned = msg.isPinned
                            )
                        }
                    }

                    // Sticker message (transparent borderless, WebP render, floating timestamp pill)
                    msg.msgType == "STICKER" -> {
                        StickerMessageBubbleItem(
                            msg = msg,
                            showSeconds = showSeconds,
                            isDownloadingMedia = isDownloadingMedia,
                            mediaDownloadError = mediaDownloadError,
                            isSelectionMode = isSelectionMode,
                            onToggleSelect = onToggleSelect,
                            onAutoRequestDownload = onAutoRequestDownload,
                            onRequestDownload = onRequestDownload,
                            onOpenSticker = onOpenSticker,
                            onLongPress = onLongPress
                        )
                    }

                    // Undecryptable placeholder (only shown when sender retry & phone peer-sync timed out)
                    msg.msgType == "UNDECRYPTABLE" && !msg.isDeletedBySender -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = msg.body.ifBlank { appString(R.string.chat_waiting_for_this_message_this_may) },
                                color = colors.textSecondary,
                                fontStyle = FontStyle.Italic,
                                fontSize = WuppTextSize.Body,
                                lineHeight = 18.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(modifier = Modifier.align(Alignment.End)) {
                            MessageMetaCluster(
                                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                                isEdited = false,
                                isEphemeral = msg.isEphemeral,
                                isDeleted = msg.isDeletedBySender,
                                deletedAtMs = msg.deletedAt,
                                isFromMe = msg.isFromMe,
                                deliveryStatus = msg.deliveryStatus,
                                isPinned = msg.isPinned
                            )
                        }
                    }

                    // Standard Text, Sticker, or Anti-Deleted text bubble
                    else -> {
                        InlineTimestampMessage(
                            msg = msg,
                            mentionDisplayResolver = mentionDisplayResolver,
                            bareEmoji = isBareJumboEmoji
                        )
                    }
                }
            }
        }
        // Clickable overlapping Reaction pill underneath the bubble/card
        val resolvedReactionText = reactionBadgeText.ifBlank { msg.reactionSummary }
        if (resolvedReactionText.isNotBlank()) {
            val reactInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .offset(y = (-6).dp)
                    .padding(horizontal = 8.dp)
                    .expressivePressScale(reactInteraction, pressedScale = 0.88f)
                    .clip(CircleShape)
                    .background(if (colors.isDark) Color(0xFF23282C) else colors.elevatedBar)
                    .border(1.4.dp, colors.chatCanvas, CircleShape)
                    .then(
                        if (onClickReaction != null && !isSelectionMode) {
                            Modifier.clickable(
                                interactionSource = reactInteraction,
                                indication = null,
                                onClick = onClickReaction
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = resolvedReactionText,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.BodyLarge
                )
            }
        }
        }
        if (!effectiveOutgoing && showQuickForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(start = 8.dp)
                    .size(QUICK_FORWARD_BUTTON_DP.dp)
                    .clip(CircleShape)
                    .background(if (colors.isDark) Color(0xD41F2428) else Color(0xE0FFFFFF))
                    .clickable(onClick = onQuickForward),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Forward,
                    contentDescription = appString(R.string.chat_forward_media),
                    tint = if (colors.isDark) Color.White else colors.textPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun MessageTagLabel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    // A bit brighter than secondary text, on a soft rounded background, so it reads at a glance.
    val tint = androidx.compose.ui.graphics.lerp(colors.textSecondary, colors.textPrimary, 0.35f)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(WuppRadius.Small))
            .background(colors.textPrimary.copy(alpha = 0.08f))
            .padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            color = tint,
            fontSize = WuppTextSize.BodySmall,
            fontStyle = FontStyle.Italic,
            maxLines = 1
        )
    }
}

private fun isHiddenPlaceholderMessage(msg: ChatMessage): Boolean {
    return msg.msgType == "UNKNOWN" &&
        msg.body.isBlank() &&
        msg.localMediaPath.isNullOrBlank() &&
        !msg.isViewOnce &&
        !msg.isDeletedBySender
}

private fun isSameCalendarDay(ts1: Long, ts2: Long): Boolean {
    if (ts1 <= 0L || ts2 <= 0L) return false
    // Runs for every chat row while scrolling: compare local day numbers instead of building
    // two Calendars per row.
    val zone = java.util.TimeZone.getDefault()
    return Math.floorDiv(ts1 + zone.getOffset(ts1), 86_400_000L) ==
        Math.floorDiv(ts2 + zone.getOffset(ts2), 86_400_000L)
}

private fun formatChatDateHeader(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val yesterday = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    return when {
        target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> appString(R.string.chat_today)
        target.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> appString(R.string.chat_yesterday)
        else -> com.wa.beastclient.core.i18n.DateFormatCache.format("MMMM d, yyyy", timestamp)
    }
}

@Composable
internal fun DateHeaderPill(timestamp: Long) {
    val colors = LocalWaColors.current
    // Solid enough to read over any bubble it floats above, with brighter text.
    val pillBg = if (colors.isDark) Color(0xFA1B2127) else Color(0xFAECF2F6)
    val pillBorder = if (colors.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBg)
                .border(0.65.dp, pillBorder, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = formatChatDateHeader(timestamp),
                color = colors.textPrimary.copy(alpha = 0.88f),
                fontSize = WuppTextSize.Label,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun UnreadMessagesDividerPill(unreadCount: Int) {
    val colors = LocalWaColors.current
    val bandBg = if (colors.isDark) Color(0x4D0C1317) else Color(0x33D9E6EE)
    val pillBg = if (colors.isDark) Color(0xEB151E24) else Color(0xF5FFFFFF)
    val pillBorder = if (colors.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(bandBg)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBg)
                .border(0.7.dp, pillBorder, CircleShape)
                .padding(horizontal = 16.dp, vertical = 5.dp)
        ) {
            Text(
                text = WaRealtimeService.formatUnreadDividerLabel(unreadCount),
                color = colors.textPrimary,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ComposerStickerIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = w * 0.12f
        val left = pad
        val top = pad
        val right = w - pad
        val bottom = h - pad
        val r = (right - left) * 0.26f
        val fold = (right - left) * 0.34f
        val stroke = Stroke(
            width = (w * 0.085f).coerceAtLeast(1.5f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val outline = Path().apply {
            moveTo(left + r, top)
            lineTo(right - r, top)
            quadraticTo(right, top, right, top + r)
            lineTo(right, bottom - fold)
            lineTo(right - fold, bottom)
            lineTo(left + r, bottom)
            quadraticTo(left, bottom, left, bottom - r)
            lineTo(left, top + r)
            quadraticTo(left, top, left + r, top)
            close()
        }
        drawPath(path = outline, color = tint, style = stroke)
        val curl = Path().apply {
            moveTo(right - fold, bottom)
            lineTo(right - fold, bottom - fold * 0.72f)
            quadraticTo(right - fold, bottom - fold, right - fold * 0.72f, bottom - fold)
            lineTo(right, bottom - fold)
        }
        drawPath(path = curl, color = tint, style = stroke)
    }
}

@Composable
private fun ContextMenuActionGlyph(
    action: SelectionBarAction?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = (w * 0.075f).coerceAtLeast(1.45f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (action) {
            SelectionBarAction.REPLY -> {
                // Hollow outlined curved reply arrow pointing left
                val p = Path().apply {
                    moveTo(w * 0.42f, h * 0.20f)
                    lineTo(w * 0.14f, h * 0.45f)
                    lineTo(w * 0.42f, h * 0.70f)
                    lineTo(w * 0.42f, h * 0.54f)
                    cubicTo(w * 0.64f, h * 0.54f, w * 0.78f, h * 0.62f, w * 0.87f, h * 0.79f)
                    cubicTo(w * 0.86f, h * 0.50f, w * 0.68f, h * 0.36f, w * 0.42f, h * 0.36f)
                    close()
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            SelectionBarAction.FORWARD -> {
                // Hollow outlined curved forward arrow pointing right
                val p = Path().apply {
                    moveTo(w * 0.58f, h * 0.20f)
                    lineTo(w * 0.86f, h * 0.45f)
                    lineTo(w * 0.58f, h * 0.70f)
                    lineTo(w * 0.58f, h * 0.54f)
                    cubicTo(w * 0.36f, h * 0.54f, w * 0.22f, h * 0.62f, w * 0.13f, h * 0.79f)
                    cubicTo(w * 0.14f, h * 0.50f, w * 0.32f, h * 0.36f, w * 0.58f, h * 0.36f)
                    close()
                }
                drawPath(path = p, color = tint, style = stroke)
            }
            SelectionBarAction.COPY -> {
                // Two crisp overlapping outlined pages
                val cr = CornerRadius(w * 0.10f, h * 0.10f)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.28f),
                    size = Size(w * 0.52f, h * 0.58f),
                    cornerRadius = cr,
                    style = stroke
                )
                val back = Path().apply {
                    moveTo(w * 0.32f, h * 0.28f)
                    lineTo(w * 0.32f, h * 0.20f)
                    quadraticTo(w * 0.32f, h * 0.13f, w * 0.39f, h * 0.13f)
                    lineTo(w * 0.75f, h * 0.13f)
                    quadraticTo(w * 0.82f, h * 0.13f, w * 0.82f, h * 0.20f)
                    lineTo(w * 0.82f, h * 0.64f)
                    quadraticTo(w * 0.82f, h * 0.71f, w * 0.75f, h * 0.71f)
                    lineTo(w * 0.70f, h * 0.71f)
                }
                drawPath(path = back, color = tint, style = stroke)
            }
            SelectionBarAction.EDIT -> {
                // Slim hollow diagonal pencil
                val body = Path().apply {
                    moveTo(w * 0.18f, h * 0.82f)
                    lineTo(w * 0.24f, h * 0.62f)
                    lineTo(w * 0.68f, h * 0.18f)
                    quadraticTo(w * 0.74f, h * 0.12f, w * 0.80f, h * 0.18f)
                    lineTo(w * 0.82f, h * 0.20f)
                    quadraticTo(w * 0.88f, h * 0.26f, w * 0.82f, h * 0.32f)
                    lineTo(w * 0.38f, h * 0.76f)
                    close()
                }
                drawPath(path = body, color = tint, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.59f, h * 0.27f),
                    end = Offset(w * 0.73f, h * 0.41f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
            SelectionBarAction.DELETE -> {
                // Crisp hollow trash bin with top handle, lid bar, tapered body, and 2 vertical ribs
                drawLine(
                    color = tint,
                    start = Offset(w * 0.18f, h * 0.26f),
                    end = Offset(w * 0.82f, h * 0.26f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                val handle = Path().apply {
                    moveTo(w * 0.38f, h * 0.26f)
                    lineTo(w * 0.38f, h * 0.18f)
                    quadraticTo(w * 0.38f, h * 0.14f, w * 0.43f, h * 0.14f)
                    lineTo(w * 0.57f, h * 0.14f)
                    quadraticTo(w * 0.62f, h * 0.14f, w * 0.62f, h * 0.18f)
                    lineTo(w * 0.62f, h * 0.26f)
                }
                drawPath(path = handle, color = tint, style = stroke)
                val bin = Path().apply {
                    moveTo(w * 0.26f, h * 0.26f)
                    lineTo(w * 0.30f, h * 0.80f)
                    quadraticTo(w * 0.31f, h * 0.86f, w * 0.37f, h * 0.86f)
                    lineTo(w * 0.63f, h * 0.86f)
                    quadraticTo(w * 0.69f, h * 0.86f, w * 0.70f, h * 0.80f)
                    lineTo(w * 0.74f, h * 0.26f)
                }
                drawPath(path = bin, color = tint, style = stroke)
                drawLine(
                    color = tint,
                    start = Offset(w * 0.43f, h * 0.40f),
                    end = Offset(w * 0.44f, h * 0.73f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.57f, h * 0.40f),
                    end = Offset(w * 0.56f, h * 0.73f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
            SelectionBarAction.MESSAGE_INFO -> {
                // Crisp outlined info circle with dot + vertical stem
                drawCircle(
                    color = tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = stroke
                )
                drawCircle(
                    color = tint,
                    radius = sw * 0.58f,
                    center = Offset(w * 0.50f, h * 0.34f)
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.50f, h * 0.46f),
                    end = Offset(w * 0.50f, h * 0.69f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }
            else -> {
                // Outlined circle with 3 crisp centered dots ("More")
                drawCircle(
                    color = tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = stroke
                )
                val dotR = sw * 0.62f
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.34f, h * 0.50f))
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.50f, h * 0.50f))
                drawCircle(color = tint, radius = dotR, center = Offset(w * 0.66f, h * 0.50f))
            }
        }
    }
}

@Composable
private fun SystemNoticePill(text: String) {
    if (text.isBlank()) return
    val colors = LocalWaColors.current
    val pillBg = if (colors.isDark) Color(0xE60F1318) else Color(0xF0ECF2F6)
    val pillBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(WuppRadius.Large))
                .background(pillBg)
                .border(0.65.dp, pillBorder, RoundedCornerShape(WuppRadius.Large))
                .padding(horizontal = 13.dp, vertical = 6.dp)
        ) {
            Text(
                text = text,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label
            )
        }
    }
}

/** How long a jump waits for the stretch around its target to load (Part A3.5). */
private const val JUMP_LOAD_TIMEOUT_MS = 4_000L

@Composable
private fun HdMediaBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(WuppRadius.XSmall))
            .background(Color.White.copy(alpha = 0.94f))
            .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.ui_chat_hd),
            color = Color(0xFF121619),
            fontSize = WuppTextSize.Micro,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 11.sp
        )
    }
}

private const val ATTACH_TILES_PER_ROW = 4

/** Icon colors for the attach tray. Bright enough for dark and light themes. */
private object AttachTint {
    val Gallery = Color(0xFF22C55E)
    val Camera = Color(0xFFF43F5E)
    val Document = Color(0xFF8B5CF6)
    val Location = Color(0xFF10B981)
    val Contact = Color(0xFF0EA5E9)
    val Poll = Color(0xFFF59E0B)
    val Audio = Color(0xFFF97316)
    val Schedule = Color(0xFF6366F1)
    val Privacy = Schedule
    val Quality = Color(0xFF22C55E)
    val Scheduled = Color(0xFF0EA5E9)
    val Idle = Color(0xFF8A939B)
}

/** Reaction panel: 7 columns, 41 emojis plus the "any emoji" cell = 6 full rows. */
private const val REACTION_PANEL_COLUMNS = 7
private val REACTION_PANEL_MIN_WIDTH = 270.dp
private val EXTRA_REACTION_EMOJIS = listOf(
    "😍", "🔥", "👏", "🎉", "💯", "🤣", "🥳",
    "🤝", "🙌", "✨", "👀", "🫡", "😭", "😡",
    "👌", "✅", "💔", "🤔", "😅", "😎", "🥰",
    "😘", "🤗", "🫶", "😏", "😴", "🤯", "🥶",
    "😤", "🙈", "💀", "🤡", "👻", "🎯", "⚡",
    "🫢", "🫣", "😬", "🙃", "😇", "🤩"
)

private class ComposerAttachItem(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String,
    val tint: Color,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit
)

/** A quick tool in the attach tray: a wide round button with the icon, its name underneath. */
@Composable
private fun ComposerQuickPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    pillBg: Color,
    pillBorder: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val oneLine = label.replace('\n', ' ').trim()
    Column(
        modifier = modifier
            .expressivePressScale(interaction, pressedScale = 0.95f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(38.dp)
                .clip(CircleShape)
                .background(pillBg)
                .border(0.8.dp, pillBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = oneLine,
            color = labelColor,
            fontSize = WuppTextSize.BodySmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ComposerAttachTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    label: String,
    tileBg: Color,
    tileBorder: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .expressivePressScale(interaction, pressedScale = 0.92f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(WuppRadius.XLarge))
                .background(tileBg)
                .border(0.5.dp, tileBorder.copy(alpha = 0.6f), RoundedCornerShape(WuppRadius.XLarge)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            text = label,
            color = labelColor,
            fontSize = WuppTextSize.BodySmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class MediaPreviewMeta(
    val bitmap: ImageBitmap?,
    val origWidth: Int,
    val origHeight: Int
)

private fun mediaPreviewCacheKey(path: String, isVideo: Boolean): String =
    if (isVideo) "v|$path" else "i|$path"

/**
 * Decoded photo and video previews for chat bubbles, kept in memory by size.
 *
 * Budget: an eighth of the app's heap, capped at 64 MB. That's roughly 10–20 full-width
 * previews, enough to scroll back and forth through a screenful of media without decoding
 * anything twice.
 */
private object MediaPreviewCache {
    private val maxKb: Int = (Runtime.getRuntime().maxMemory() / 1024L / 8L)
        .coerceIn(8L * 1024L, 64L * 1024L).toInt()

    private val cache = object : android.util.LruCache<String, MediaPreviewMeta>(maxKb) {
        override fun sizeOf(key: String, value: MediaPreviewMeta): Int {
            val bmp = value.bitmap ?: return 1
            return (bmp.width.toLong() * bmp.height.toLong() * 4L / 1024L).toInt().coerceAtLeast(1)
        }
    }

    fun get(key: String): MediaPreviewMeta? = cache.get(key)

    fun put(key: String, meta: MediaPreviewMeta) {
        // Only cache real previews; a failed decode should be retried next time.
        if (meta.bitmap != null) cache.put(key, meta)
    }
}

/**
 * Where a chat should open: the unread divider when it's loaded, else enough rows up to show
 * the unread messages, else the newest message (0). Null means "leave it", for a divider
 * that isn't loaded yet (the slower search after the first frame handles that one).
 */
internal fun initialOpenScrollTarget(
    hasUnreadDivider: Boolean,
    dividerIndex: Int,
    unreadCount: Int,
    itemCount: Int
): Int? = when {
    itemCount <= 0 -> null
    hasUnreadDivider -> dividerIndex.takeIf { it in 0 until itemCount }
    unreadCount > 1 -> (unreadCount - 1).coerceIn(0, itemCount - 1)
    else -> 0
}

/**
 * The unread line worked out from the loaded messages ([newestFirst], as the chat list holds
 * them), with the same rule as the service's database query. Null when not enough messages are
 * loaded yet to tell; the service's answer is used then.
 */
internal fun localUnreadDividerFrom(
    chatJid: String,
    unreadCount: Int,
    newestFirst: List<ChatMessage>
): com.wa.beastclient.core.service.UnreadDividerState? {
    if (unreadCount <= 0) return null
    val needed = unreadCount.coerceAtMost(500)
    val ids = newestFirst.asSequence()
        .filter { countsTowardUnreadDivider(it) }
        .map { it.id }
        .distinct()
        .take(needed)
        .toList()
    if (ids.size < needed) return null
    return WaRealtimeService.resolveUnreadDividerState(chatJid, unreadCount, ids)
}

/** Mirrors the filter of WaDao.getRecentVisibleIncomingIds. */
internal fun countsTowardUnreadDivider(m: ChatMessage): Boolean =
    !m.isFromMe &&
        m.msgType != "SYSTEM" &&
        !(m.msgType == "UNKNOWN" &&
            m.body.isEmpty() &&
            m.localMediaPath.isNullOrEmpty() &&
            !m.isViewOnce &&
            !m.isDeletedBySender)

/**
 * Soft edges for a sideways-scrolling line: names fade out before the call buttons instead of
 * being cut off, and fade in from the avatar side. The start fade never goes fully clear, so the
 * first letter is still readable while the line rests at its start.
 */
private fun Modifier.marqueeEdgeFade(enabled: Boolean): Modifier = if (!enabled) this else this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val startFade = 10.dp.toPx().coerceAtMost(size.width / 4f)
        val endFade = 18.dp.toPx().coerceAtMost(size.width / 4f)
        val leftWidth = if (rtl) endFade else startFade
        val rightWidth = if (rtl) startFade else endFade
        val leftFrom = if (rtl) 0f else 0.25f
        val rightTo = if (rtl) 0.25f else 0f
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.Black.copy(alpha = leftFrom), Color.Black),
                startX = 0f,
                endX = leftWidth
            ),
            size = androidx.compose.ui.geometry.Size(leftWidth, size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.Black, Color.Black.copy(alpha = rightTo)),
                startX = size.width - rightWidth,
                endX = size.width
            ),
            topLeft = androidx.compose.ui.geometry.Offset(size.width - rightWidth, 0f),
            size = androidx.compose.ui.geometry.Size(rightWidth, size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
    }

/** A group's member line ("Ali, Sara, You"), kept while the app runs so reopening the group shows it at once. */
internal object GroupSubtitleCache {
    private val cache = android.util.LruCache<String, String>(64)
    fun get(chatJid: String): String? = cache.get(chatJid)
    fun put(chatJid: String, line: String) {
        cache.put(chatJid, line)
    }
}

/**
 * The chat's already-decoded preview of a photo or video, or null if it isn't in memory.
 * Never decodes, so it's safe on the main thread. The media viewer uses it to show the
 * picture on its first frame instead of a black page.
 */
internal fun cachedMediaPreviewBitmap(path: String, isVideo: Boolean): ImageBitmap? =
    MediaPreviewCache.get(mediaPreviewCacheKey(path, isVideo))?.bitmap

/** Decodes and caches a preview bitmap off the main thread so a media viewer opens ready (Part C2.5). */
internal fun prewarmMediaPreviewBitmap(path: String, isVideo: Boolean): ImageBitmap? =
    runCatching { loadMediaPreviewMeta(path, isVideo).bitmap }.getOrNull()

/** Decodes a preview (on the caller's thread, so call it off main) and caches it. */
private fun loadMediaPreviewMeta(path: String, isVideo: Boolean): MediaPreviewMeta {
    val key = mediaPreviewCacheKey(path, isVideo)
    MediaPreviewCache.get(key)?.let { return it }
    val meta = if (isVideo) extractVideoPreviewMeta(path) else decodeImagePreviewMeta(path)
    MediaPreviewCache.put(key, meta)
    return meta
}

/** One background thread for prefetching, so it never competes with on-screen decodes. */
private val mediaPrefetchDispatcher = Dispatchers.IO.limitedParallelism(1)

/**
 * Decodes photo and video previews for the few rows just off screen, so they're ready (and the
 * right size) by the time they scroll in. Only files already on the phone; nothing is downloaded.
 */
private suspend fun prefetchMediaPreviews(
    items: LazyPagingItems<MessageRow>,
    firstVisible: Int,
    lastVisible: Int
) {
    val count = items.itemCount
    if (count == 0) return
    // reverseLayout: higher indices are older messages, above the screen. Look further that way
    // (scrolling up through history) and a little the other way.
    val indices = ((lastVisible + 1)..(lastVisible + 6)) + ((firstVisible - 1) downTo (firstVisible - 2))
    val wanted = ArrayList<Pair<String, Boolean>>(8)
    for (i in indices) {
        if (i < 0 || i >= count) continue
        val msg = items.peek(i) ?: continue
        if (msg.isViewOnce) continue
        if (msg.msgType != "IMAGE" && msg.msgType != "VIDEO" && msg.msgType != "GIF") continue
        val path = msg.localMediaPath?.takeIf { it.isNotBlank() } ?: continue
        val isImageGif = msg.mimeType.equals("image/gif", ignoreCase = true) ||
            path.endsWith(".gif", ignoreCase = true)
        if (isImageGif) continue
        val isVideo = msg.msgType == "VIDEO" || msg.msgType == "GIF" ||
            msg.mimeType.startsWith("video/", ignoreCase = true)
        val absolute = File(path).absolutePath
        if (MediaPreviewCache.get(mediaPreviewCacheKey(absolute, isVideo)) == null) {
            wanted += absolute to isVideo
        }
    }
    if (wanted.isEmpty()) return
    withContext(mediaPrefetchDispatcher) {
        for ((path, isVideo) in wanted) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) return@withContext
            val file = File(path)
            if (!file.exists() || file.length() <= 0L) continue
            runCatching { loadMediaPreviewMeta(path, isVideo) }
        }
    }
}

private fun ensureSoftwareBitmap(bmp: Bitmap): Bitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE) {
        val copy = runCatching { bmp.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        if (copy != null) {
            bmp.recycle()
            return copy
        }
    }
    return bmp
}

private fun isMostlyBlackFrame(bmp: Bitmap): Boolean {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE) {
        return false
    }
    var totalLum = 0L
    var maxLum = 0L
    var samples = 0
    for (gx in 1..4) {
        val x = ((w * gx) / 5).coerceIn(0, w - 1)
        for (gy in 1..4) {
            val y = ((h * gy) / 5).coerceIn(0, h - 1)
            val px = bmp.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val lum = (r * 3L + g * 6L + b) / 10L
            totalLum += lum
            if (lum > maxLum) maxLum = lum
            samples++
        }
    }
    return samples == 0 || ((totalLum / samples) < 12L && maxLum < 26L)
}

private fun decodeVideoFrameSafe(
    retriever: MediaMetadataRetriever,
    timeUs: Long,
    option: Int
): Bitmap? {
    val raw = runCatching {
        when {
            // The BitmapParams overload is Android 11+; Android 9 and 10 use the plain one below.
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val params = MediaMetadataRetriever.BitmapParams().apply {
                    preferredConfig = Bitmap.Config.ARGB_8888
                }
                retriever.getScaledFrameAtTime(timeUs, option, 720, 720, params)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> {
                retriever.getScaledFrameAtTime(timeUs, option, 720, 720)
            }
            else -> {
                retriever.getFrameAtTime(timeUs, option)
            }
        }
    }.getOrNull() ?: runCatching {
        retriever.getFrameAtTime(timeUs, option)
    }.getOrNull() ?: return null
    return ensureSoftwareBitmap(raw)
}

private fun extractVideoPreviewMeta(path: String): MediaPreviewMeta {
    val retriever = MediaMetadataRetriever()
    var origW = 0
    var origH = 0
    return try {
        retriever.setDataSource(path)
        val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val swapped = (rot % 180) != 0
        origW = if (swapped) rawH else rawW
        origH = if (swapped) rawW else rawH
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val maxUs = ((durationMs - 120L).coerceAtLeast(0L)) * 1_000L

        var fallback: Bitmap? = null
        var chosen: Bitmap? = null

        // 1. Fast sync check first (instant on normal videos whose keyframe isn't black)
        val fastFrame = decodeVideoFrameSafe(
            retriever,
            minOf(500_000L, maxUs),
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        )
        if (fastFrame != null) {
            if (!isMostlyBlackFrame(fastFrame)) {
                chosen = fastFrame
            } else {
                fallback = fastFrame
            }
        }

        // 2. If keyframe was black/null (common on short phone videos with a single black GOP at t=0),
        //    probe exact non-keyframes with OPTION_CLOSEST across the video timeline.
        if (chosen == null) {
            val probeUs = linkedSetOf<Long>()
            probeUs.add(minOf(400_000L, maxUs))
            probeUs.add(minOf(1_100_000L, maxUs))
            if (durationMs > 1_500L) {
                probeUs.add((durationMs * 330L).coerceAtMost(maxUs))
                probeUs.add((durationMs * 500L).coerceAtMost(maxUs))
                probeUs.add((durationMs * 700L).coerceAtMost(maxUs))
            }
            probeUs.add(0L)
            for (tUs in probeUs) {
                val frame = decodeVideoFrameSafe(retriever, tUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                if (!isMostlyBlackFrame(frame)) {
                    chosen = frame
                    break
                }
                if (fallback == null) {
                    fallback = frame
                } else {
                    frame.recycle()
                }
            }
        }

        // 3. Fallback to Android ThumbnailUtils on API 29+ if retriever couldn't decode a frame
        if (chosen == null && fallback == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val thumb = runCatching {
                ThumbnailUtils.createVideoThumbnail(File(path), android.util.Size(720, 720), null)
            }.getOrNull()?.let(::ensureSoftwareBitmap)
            if (thumb != null) {
                chosen = thumb
            }
        }

        val raw = chosen ?: fallback ?: retriever.frameAtTime?.let(::ensureSoftwareBitmap)
        if (chosen != null && fallback != null && fallback !== chosen) {
            fallback.recycle()
        }
        val finalBmp = raw?.let { bmp ->
            val maxSide = maxOf(bmp.width, bmp.height)
            if (maxSide <= 720) bmp
            else {
                val scale = 720f / maxSide.toFloat()
                val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
                if (scaled !== bmp) bmp.recycle()
                scaled
            }
        }
        val resolvedW = origW.takeIf { it > 0 } ?: (finalBmp?.width ?: 0)
        val resolvedH = origH.takeIf { it > 0 } ?: (finalBmp?.height ?: 0)
        MediaPreviewMeta(finalBmp?.asImageBitmap(), resolvedW, resolvedH)
    } catch (_: Throwable) {
        MediaPreviewMeta(null, origW, origH)
    } finally {
        runCatching { retriever.release() }
    }
}

private fun decodeImagePreviewMeta(path: String): MediaPreviewMeta {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val rawW = bounds.outWidth.coerceAtLeast(0)
        val rawH = bounds.outHeight.coerceAtLeast(0)
        val exifOrientation = runCatching {
            android.media.ExifInterface(path).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (exifOrientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val swapped = degrees == 90f || degrees == 270f
        val origW = if (swapped) rawH else rawW
        val origH = if (swapped) rawW else rawH
        var sample = 1
        while (rawW / sample > 1080 || rawH / sample > 1080) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeFile(path, opts)
        if (bmp != null && degrees != 0f) {
            val matrix = android.graphics.Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated
        }
        MediaPreviewMeta(
            bitmap = bmp?.asImageBitmap(),
            origWidth = origW.takeIf { it > 0 } ?: (bmp?.width ?: 0),
            origHeight = origH.takeIf { it > 0 } ?: (bmp?.height ?: 0)
        )
    }.getOrElse { MediaPreviewMeta(null, 0, 0) }
}

private fun decodeQuotedThumbnailBitmap(path: String, isVideo: Boolean): ImageBitmap? {
    val file = File(path)
    if (!file.exists() || file.length() <= 0L) return null
    return runCatching {
        if (isVideo) {
            extractVideoPreviewMeta(path).bitmap
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 180 || bounds.outHeight / sample > 180) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
        }
    }.getOrNull()
}

private fun formatMediaSizeLabel(bytes: Long): String {
    if (bytes <= 0L) return ""
    return if (bytes >= 1024L * 1024L) {
        String.format(Locale.US, " · %.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
    } else {
        " · ${maxOf(1L, bytes / 1024L)} KB"
    }
}

private fun formatVideoDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val mins = s / 60
    val rem = s % 60
    return String.format(Locale.US, "%d:%02d", mins, rem)
}

internal data class SenderDisplayInfo(
    val primary: String,
    val secondaryPhone: String = "",
    val keyForColor: String = primary
)

private fun isMeaningfulDisplayName(candidate: String?, jid: String = ""): Boolean {
    val t = candidate?.trim().orEmpty()
    if (t.isBlank() || t.contains("@")) return false
    val bare = t.removePrefix("+").replace(" ", "").replace("-", "")
    if (bare.isNotEmpty() && bare.all { it.isDigit() }) {
        val jidUser = jid.substringBefore("@")
        if (bare == jidUser || bare.length >= 7) return false
    }
    return true
}

private fun formatIntlPhone(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    if (digits.isBlank()) return ""
    // Same layout as the chat list (the old copy cut 3-digit country codes, #395).
    return DeviceContactFallbackResolver.formatIntlPhoneCompact(digits).ifBlank { "+$digits" }
}

private fun extractAvatarInitialChar(displayName: String): String? {
    val cleaned = displayName.removePrefix("~").trim()
    if (cleaned.isBlank() || cleaned.startsWith("+")) return null
    val cp = cleaned.codePointAt(0)
    if (Character.isDigit(cp)) return null
    return String(Character.toChars(cp)).uppercase(Locale.getDefault())
}

private fun resolveSenderDisplayInfo(
    rawJidOrText: String,
    explicitName: String,
    isSelf: Boolean,
    participantMeta: Map<String, ResolvedParticipantUi>,
    chatsByJid: Map<String, ChatEntity>,
    senderPushByJid: Map<String, String>,
    isGroupAnnounceLocked: Boolean = false,
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = WaRealtimeService.persistedLidToPn
): SenderDisplayInfo {
    if (isSelf) return SenderDisplayInfo(primary = com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you), keyForColor = rawJidOrText)
    val jid = ParticipantDisplayResolver.stripDevice(rawJidOrText)
    if (jid.endsWith("@g.us", ignoreCase = true) ||
        DeviceContactFallbackResolver.isGroupJidLikeIdentifier(jid)
    ) {
        return SenderDisplayInfo(primary = "", keyForColor = jid.ifBlank { "group" })
    }
    val meta = ParticipantDisplayResolver.lookupMeta(jid, participantMeta, lidToPn)
    val canonicalJid = ParticipantDisplayResolver.resolveCanonicalJid(jid, meta, lidToPn)
    val altJid = ParticipantDisplayResolver.resolveAltJid(jid, canonicalJid, meta, lidToPn)
    val chatMatch = chatsByJid[canonicalJid]
        ?: chatsByJid[jid]
        ?: altJid.takeIf { it.isNotBlank() }?.let { chatsByJid[it] }
    val contactMatch = contactsByJid[canonicalJid]
        ?: contactsByJid[jid]
        ?: altJid.takeIf { it.isNotBlank() }?.let { contactsByJid[it] }

    val savedName = sequenceOf(
        meta?.savedName,
        contactMatch?.takeIf { it.isSaved }?.name
    ).firstOrNull { !it.isNullOrBlank() && isMeaningfulDisplayName(it, canonicalJid) && isMeaningfulDisplayName(it, jid) }.orEmpty()
    val pushName = sequenceOf(
        explicitName.takeIf { isMeaningfulDisplayName(it, canonicalJid) && isMeaningfulDisplayName(it, jid) },
        meta?.pushName?.takeIf { isMeaningfulDisplayName(it, canonicalJid) && isMeaningfulDisplayName(it, jid) },
        senderPushByJid[canonicalJid]?.takeIf { isMeaningfulDisplayName(it, canonicalJid) },
        senderPushByJid[jid]?.takeIf { isMeaningfulDisplayName(it, jid) },
        altJid.takeIf { it.isNotBlank() }?.let { senderPushByJid[it]?.takeIf { n -> isMeaningfulDisplayName(n, it) } },
        contactMatch?.name?.takeIf { isMeaningfulDisplayName(it, canonicalJid) && isMeaningfulDisplayName(it, jid) },
        chatMatch?.name?.takeIf { isMeaningfulDisplayName(it, canonicalJid) && isMeaningfulDisplayName(it, jid) }
    ).firstOrNull().orEmpty()

    val rawPhone = when {
        !meta?.phone.isNullOrBlank() -> meta.phone
        canonicalJid.endsWith("@s.whatsapp.net") -> canonicalJid.substringBefore("@")
        jid.endsWith("@s.whatsapp.net") -> jid.substringBefore("@")
        altJid.endsWith("@s.whatsapp.net") -> altJid.substringBefore("@")
        else -> {
            val bare = jid.removePrefix("+")
            if (jid.all { it.isDigit() || it == '+' } && bare.length in 7..13 && !jid.endsWith("@lid")) bare else ""
        }
    }
    val formattedPhone = formatIntlPhone(rawPhone)
    val colorKeyBase = canonicalJid.ifBlank { jid }

    return when {
        savedName.isNotBlank() ->
            SenderDisplayInfo(primary = savedName, keyForColor = colorKeyBase.ifBlank { savedName })
        pushName.isNotBlank() ->
            SenderDisplayInfo(primary = "~ $pushName", secondaryPhone = formattedPhone, keyForColor = colorKeyBase.ifBlank { pushName })
        formattedPhone.isNotBlank() ->
            SenderDisplayInfo(primary = formattedPhone, keyForColor = colorKeyBase.ifBlank { formattedPhone })
        jid.endsWith("@lid") || canonicalJid.endsWith("@lid") -> {
            val tail = jid.substringBefore("@").takeLast(4)
            SenderDisplayInfo(primary = if (tail.isNotBlank()) "~ User · …$tail" else "~ User", keyForColor = colorKeyBase)
        }
        jid.contains("@") ->
            SenderDisplayInfo(primary = jid.substringBefore("@"), keyForColor = colorKeyBase)
        jid.isNotBlank() ->
            SenderDisplayInfo(primary = jid, keyForColor = colorKeyBase)
        else ->
            SenderDisplayInfo(
                primary = if (isGroupAnnounceLocked) "Group Admin" else "~ Member",
                keyForColor = if (isGroupAnnounceLocked) "admin" else "participant"
            )
    }
}

private fun resolveQuotedBannerSender(
    msg: ChatMessage,
    isChannel: Boolean,
    channelDisplayName: String,
    loadedMessagesById: Map<String, ChatMessage>,
    quotedMsgMeta: Map<String, QuotedSenderMeta>,
    participantMeta: Map<String, ResolvedParticipantUi>,
    chatsByJid: Map<String, ChatEntity>,
    senderPushByJid: Map<String, String>,
    contactsByJid: Map<String, ContactEntity> = emptyMap(),
    lidToPn: Map<String, String> = WaRealtimeService.persistedLidToPn
): SenderDisplayInfo {
    val rawQuoted = msg.quotedSender.orEmpty().trim()
    if (isChannel && (rawQuoted.isBlank() || rawQuoted == msg.chatJid || rawQuoted.endsWith("@newsletter"))) {
        return SenderDisplayInfo(primary = channelDisplayName.ifBlank { appString(R.string.chat_channel) }, keyForColor = msg.chatJid)
    }
    if (rawQuoted.endsWith("@newsletter")) {
        return SenderDisplayInfo(primary = channelDisplayName.ifBlank { rawQuoted.substringBefore("@") }, keyForColor = rawQuoted)
    }

    val quotedId = msg.quotedId.orEmpty()
    val loadedQ = loadedMessagesById[quotedId]
    val cachedQ = quotedMsgMeta[quotedId]
    val qFromMe = loadedQ?.isFromMe ?: cachedQ?.isFromMe ?: false
    val qSenderJidFromMsg = loadedQ?.senderJid ?: cachedQ?.senderJid.orEmpty()
    val qSenderNameFromMsg = loadedQ?.senderName ?: cachedQ?.senderName.orEmpty()

    val chosenJid = when {
        qSenderJidFromMsg.endsWith("@s.whatsapp.net") -> qSenderJidFromMsg
        rawQuoted.endsWith("@s.whatsapp.net") -> rawQuoted
        qSenderJidFromMsg.contains("@") -> qSenderJidFromMsg
        rawQuoted.isNotBlank() -> rawQuoted
        else -> qSenderJidFromMsg
    }
    val explicitName = if (isMeaningfulDisplayName(qSenderNameFromMsg, chosenJid)) {
        qSenderNameFromMsg
    } else if (!rawQuoted.contains("@") && isMeaningfulDisplayName(rawQuoted, chosenJid)) {
        rawQuoted
    } else ""

    val isSelf = qFromMe || participantMeta[chosenJid]?.isSelf == true || participantMeta[rawQuoted]?.isSelf == true
    return resolveSenderDisplayInfo(
        rawJidOrText = chosenJid,
        explicitName = explicitName,
        isSelf = isSelf,
        participantMeta = participantMeta,
        chatsByJid = chatsByJid,
        senderPushByJid = senderPushByJid,
        contactsByJid = contactsByJid,
        lidToPn = lidToPn
    )
}

/**
 * Speaker button on a sticker that has a sound (#403). The sound is fetched only when tapped,
 * then plays once. Tapping again while it plays stops it.
 */
/**
 * A view-once message as one slim line, like WhatsApp: the "1" ring, a short label, and the time
 * on the same line. Used for "Opened" and for "Open in official WhatsApp".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ViewOnceSlimRow(
    text: String,
    iconTint: Color,
    textColor: Color,
    italic: Boolean,
    contentDescription: String,
    timeText: String,
    msg: ChatMessage,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_view_once),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            color = textColor,
            fontSize = WuppTextSize.Body,
            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.align(Alignment.Bottom)) {
            MessageMetaCluster(
                timeText = timeText,
                isEdited = false,
                isEphemeral = msg.isEphemeral,
                isDeleted = msg.isDeletedBySender,
                deletedAtMs = msg.deletedAt,
                isFromMe = msg.isFromMe,
                deliveryStatus = msg.deliveryStatus,
                isPinned = msg.isPinned
            )
        }
    }
}

@Composable
private fun StickerSoundButton(msg: ChatMessage, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val playingId by StickerSoundPlayer.playingId.collectAsStateWithLifecycle()
    val soundPaths by WaRealtimeService.stickerSoundPaths.collectAsStateWithLifecycle()
    val downloadingIds by WaRealtimeService.downloadingMediaIds.collectAsStateWithLifecycle()
    val failedIds by WaRealtimeService.failedMediaIds.collectAsStateWithLifecycle()
    val soundId = remember(msg.id) { WaRealtimeService.stickerSoundId(msg.id) }
    val soundPath = soundPaths[msg.id]
    val isPlaying = playingId == msg.id
    val isFetching = soundId in downloadingIds
    var playWhenReady by remember(msg.id) { mutableStateOf(false) }

    // Play as soon as the sound the user asked for arrives; give up if it fails.
    LaunchedEffect(playWhenReady, soundPath, soundId in failedIds) {
        if (!playWhenReady) return@LaunchedEffect
        if (soundPath != null) {
            playWhenReady = false
            StickerSoundPlayer.play(context, msg.id, soundPath)
        } else if (soundId in failedIds) {
            playWhenReady = false
        }
    }
    // Stop when this bubble leaves the screen.
    DisposableEffect(msg.id) {
        onDispose { StickerSoundPlayer.stopIfPlaying(msg.id) }
    }

    val label = appString(if (isPlaying) R.string.chat_sticker_sound_stop else R.string.chat_sticker_sound_play)
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClickLabel = label) {
                when {
                    isPlaying -> StickerSoundPlayer.stop()
                    soundPath != null && File(soundPath).exists() ->
                        StickerSoundPlayer.play(context, msg.id, soundPath)
                    else -> {
                        playWhenReady = true
                        WaRealtimeService.requestStickerSoundDownload(context, msg)
                    }
                }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        if (isFetching && playWhenReady) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = Color.White,
                strokeWidth = 1.5.dp
            )
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun StickerMessageBubbleItem(
    msg: ChatMessage,
    showSeconds: Boolean,
    isDownloadingMedia: Boolean,
    mediaDownloadError: String?,
    isSelectionMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onAutoRequestDownload: () -> Unit,
    onRequestDownload: () -> Unit,
    onOpenSticker: () -> Unit = {},
    onLongPress: () -> Unit
) {
    val localFile = remember(msg.localMediaPath) {
        msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
            File(p).takeIf { it.exists() && it.length() > 0L }
        }
    }
    var replayNonce by remember(msg.id) { mutableStateOf(0) }
    // Size picked in Settings > Chats (#499); placeholders scale with it.
    val stickerDp = LocalWuppStickerSizeDp.current
    val placeholderDp = (stickerDp * 14 / 15).dp

    LaunchedEffect(msg.id, localFile != null) {
        if (localFile == null && !isDownloadingMedia && mediaDownloadError == null) {
            onAutoRequestDownload()
        }
    }

    Box(
        modifier = Modifier
            .sizeIn(
                minWidth = (stickerDp * 4 / 5).dp,
                minHeight = (stickerDp * 4 / 5).dp,
                maxWidth = (stickerDp + 10).dp,
                maxHeight = (stickerDp + 10).dp
            )
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else if (localFile == null) {
                        onRequestDownload()
                    } else {
                        replayNonce++
                        onOpenSticker()
                    }
                },
                onLongClick = onLongPress
            )
    ) {
        if (localFile != null) {
            AnimatedStickerImage(
                file = localFile,
                contentDescription = appString(R.string.ui_chat_sticker),
                maxDecodeDimPx = 512,
                replayNonce = replayNonce,
                modifier = Modifier
                    .size(stickerDp.dp)
                    .align(Alignment.Center),
                placeholder = {
                    Box(
                        modifier = Modifier
                            .size(placeholderDp)
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(Color.Black.copy(alpha = 0.08f))
                    )
                }
            )
        } else if (isDownloadingMedia) {
            Box(
                modifier = Modifier
                    .size(placeholderDp)
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = Color.White.copy(alpha = 0.8f),
                    strokeWidth = 2.5.dp
                )
            }
        } else {
            // Placeholder / tap to download, over the sticker's own small preview when it came with one (#403).
            val stickerCtx = LocalContext.current
            val previewBitmap = remember(msg.id) {
                runCatching {
                    val f = stickerPreviewFile(stickerCtx, msg.id)
                    if (f.exists() && f.length() > 0L) android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
                }.getOrNull()
            }
            Box(
                modifier = Modifier
                    .size(placeholderDp)
                    .clip(RoundedCornerShape(WuppRadius.Medium))
                    .background(Color.Black.copy(alpha = 0.15f))
                    .align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_sticker),
                        contentDescription = appString(R.string.chat_download_sticker),
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (mediaDownloadError != null) appString(R.string.scheduled_messages_retry) else appString(R.string.chat_tap_to_load),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = WuppTextSize.Caption
                    )
                    // Size before downloading, like WhatsApp (#403).
                    if (msg.fileSize > 0L && mediaDownloadError == null) {
                        val stickerContext = LocalContext.current
                        Text(
                            text = remember(msg.fileSize) {
                                android.text.format.Formatter.formatShortFileSize(stickerContext, msg.fileSize)
                            },
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = WuppTextSize.Caption
                        )
                    }
                }
            }
        }

        // Stickers that carry a sound get a speaker button, muted until tapped (#403).
        if (msg.durationSec > 0 && !isSelectionMode) {
            StickerSoundButton(
                msg = msg,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 4.dp, top = 4.dp)
            )
        }

        // WhatsApp-style floating dark timestamp pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 4.dp, bottom = 4.dp)
                .clip(RoundedCornerShape(WuppRadius.Small))
                .background(Color(0x66000000))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            MessageMetaCluster(
                timeText = formatMessageClock(msg.timestamp, includeSeconds = showSeconds, use24Hour = LocalWuppUse24Hour.current),
                isEdited = msg.isEdited,
                isEphemeral = msg.isEphemeral,
                isDeleted = msg.isDeletedBySender,
                deletedAtMs = msg.deletedAt,
                isFromMe = msg.isFromMe,
                deliveryStatus = msg.deliveryStatus,
                isPinned = msg.isPinned,
                tintOverride = Color.White.copy(alpha = 0.92f)
            )
        }
    }
}

private data class ParticipantPopupTarget(
    val jid: String,
    val name: String,
    val avatarPath: String?,
    val phoneDisplay: String = "",
    val altJid: String = "",
    val isAdmin: Boolean = false
)

internal fun resolveCallMessageIsVideo(callBody: String): Boolean =
    callBody.substringBefore("|").contains("Video", ignoreCase = true)

internal fun formatReactionBadgeSummary(
    legacySummary: String,
    counts: List<Pair<String, Int>>
): String {
    if (counts.isEmpty()) return legacySummary
    val emojis = counts.map { it.first }.filter { it.isNotBlank() }.distinct()
    if (emojis.isEmpty()) return legacySummary
    val total = counts.sumOf { it.second }
    return if (total > 1) "${emojis.joinToString("")} $total" else emojis.joinToString(" ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupParticipantActionSheet(
    target: ParticipantPopupTarget,
    formattedPhone: String,
    onDismiss: () -> Unit,
    onCall: () -> Unit,
    onVideoCall: () -> Unit,
    onMessage: () -> Unit,
    onSaveContact: () -> Unit,
    onViewProfilePhoto: () -> Unit,
    onOpenContactInfo: () -> Unit
) {
    val colors = LocalWaColors.current
    val sheetBg = if (colors.isDark) Color(0xFF14181B) else colors.elevatedBar
    val cardBg = if (colors.isDark) Color(0xFF1F2428) else colors.appSurface
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onViewProfilePhoto)
            ) {
                ContactAvatar(
                    jid = target.jid,
                    avatarPath = target.avatarPath,
                    isGroup = false,
                    size = 76.dp,
                    initialChar = extractAvatarInitialChar(target.name)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = target.name.ifBlank { target.jid.substringBefore("@") },
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Headline,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (target.isAdmin) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = appString(R.string.chat_group_admin),
                        tint = colors.accentGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (formattedPhone.isNotBlank() && formattedPhone != target.name) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formattedPhone,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                ParticipantQuickActionButton(
                    icon = Icons.Rounded.Call,
                    label = appString(R.string.call_call),
                    onClick = onCall
                )
                ParticipantQuickActionButton(
                    icon = Icons.Rounded.Videocam,
                    label = "Video",
                    onClick = onVideoCall
                )
                ParticipantQuickActionButton(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    label = appString(R.string.chat_input_placeholder),
                    onClick = onMessage
                )
                ParticipantQuickActionButton(
                    icon = Icons.Rounded.PersonAdd,
                    label = appString(R.string.common_save),
                    onClick = onSaveContact
                )
                ParticipantQuickActionButton(
                    icon = Icons.Rounded.Person,
                    label = appString(R.string.chat_photo),
                    onClick = onViewProfilePhoto
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(cardBg)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenContactInfo)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = stringResource(R.string.ui_chat_contact_info),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Title,
                        fontWeight = FontWeight.Medium
                    )
                }
                HorizontalDivider(color = colors.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = stringResource(R.string.common_close),
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Title,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun ParticipantQuickActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    Column(
        modifier = Modifier
            .widthIn(min = 56.dp)
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(colors.brightGreen.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = colors.brightGreen,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = WuppTextSize.Label,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

internal data class ActiveMentionQuery(
    val startIndex: Int,
    val query: String
)

internal fun extractActiveMentionQuery(text: String, cursorIndex: Int): ActiveMentionQuery? {
    val safeCursor = cursorIndex.coerceIn(0, text.length)
    var i = safeCursor - 1
    while (i >= 0) {
        val ch = text[i]
        if (ch == '\n') return null
        if (ch == '@') {
            val prevOk = i == 0 || text[i - 1].isWhitespace()
            if (!prevOk) return null
            val q = text.substring(i + 1, safeCursor)
            return if (q.length <= 30) ActiveMentionQuery(i, q) else null
        }
        if (safeCursor - i > 32) return null
        i--
    }
    return null
}

/**
 * The chat header says "Last seen hidden in Ghost Mode" for a person's chat while Ghost Mode is on
 * (#789). WhatsApp sends someone's online and last seen only to people who show as online
 * themselves, and Ghost Mode never does. Not for groups, channels or your own chat.
 */
internal fun showsGhostLastSeenHint(ghostModeOn: Boolean, chatJid: String, ownJid: String): Boolean =
    ghostModeOn && com.wa.beastclient.core.service.isPresenceSubscribable(chatJid, ownJid)

/** What the "all" row puts in the message: WhatsApp's own "@all" token (#766). */
internal const val MENTION_ALL_TOKEN = "all"
/** Sizes measured from WhatsApp's list: 40dp pictures in 56dp rows. */
private val MENTION_ROW_AVATAR = 40.dp
private val MENTION_ALL_ICON = 24.dp
/** About five and a half rows, as in WhatsApp; the rest scroll. */
private val MENTION_LIST_MAX_HEIGHT = 320.dp

/** On live glass, messages run on under the header and the message bar, into a blur that builds up. */
private fun barsFloat(backdropState: WuppBackdropState, config: GlobalStealthConfig): Boolean =
    backdropState.live && !config.classicFlatLook

/** The blur behind the chat's header and message bar. [barHeight] is 0 where you can't write, as in a channel. */
@Composable
private fun ChatGlassEdges(backdropState: WuppBackdropState, headerHeight: Dp, barHeight: Dp) {
    Box(modifier = Modifier.fillMaxSize()) {
        SoftGlassHeaderEdge(backdropState, height = headerHeight)
        if (barHeight > 0.dp) {
            Box(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
                SoftGlassBarEdge(
                    backdropState = backdropState,
                    height = barHeight,
                    below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

/** One person in the @mention list. */
internal data class MentionCandidate(
    val jid: String,
    val display: String,
    val phone: String,
    val about: String
)

/** A to Z, ignoring case; entries that are only a number come after named people. */
internal val mentionCandidateOrder: Comparator<MentionCandidate> = compareBy<MentionCandidate>(
    { m -> m.display.none { it.isLetter() } },
    { m -> m.display.lowercase() }
).thenBy { it.jid }

/** One row of the @mention list: picture or icon, name, and a line under it (About, number). */
@Composable
private fun MentionPickerRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = WuppTextSize.BodyLarge,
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
    }
}

internal fun applyMentionSelection(
    text: String,
    startIndex: Int,
    cursorIndex: Int,
    displayName: String
): Pair<String, Int> {
    val safeStart = startIndex.coerceIn(0, text.length)
    val safeEnd = cursorIndex.coerceIn(safeStart, text.length)
    val insertion = "@${displayName.trim()} "
    val updated = buildString {
        append(text.substring(0, safeStart))
        append(insertion)
        append(text.substring(safeEnd))
    }
    return updated to (safeStart + insertion.length)
}

/** `@Name` tokens to color in the message box: the people picked from the list, and "@all" where allowed. */
internal fun composerMentionTokens(picked: Collection<String>, allowMentionAll: Boolean): List<String> {
    val tokens = picked.map { it.trim() }.filter { it.length > 1 }.toMutableList()
    if (allowMentionAll) tokens += "@$MENTION_ALL_TOKEN"
    return tokens.distinct().sortedByDescending { it.length }
}

internal fun buildOutboundMentionPayload(
    text: String,
    selectedMentions: Map<String, String>
): Pair<String, String> {
    if (selectedMentions.isEmpty() || !text.contains('@')) return text to ""
    var wireText = text
    val mentionedJids = linkedSetOf<String>()
    // Longest name first, and only where no letter or digit follows, so "@Ali" never eats the
    // start of "@Alina" and "@John" never cuts "@John Smith" short (#724).
    val ordered = selectedMentions.entries
        .map { (token, jid) -> token.trim() to jid.trim() }
        .filter { (token, jid) -> token.length > 1 && jid.isNotBlank() }
        .sortedByDescending { (token, _) -> token.length }
    for ((token, jid) in ordered) {
        val bareUser = jid.substringBefore("@").substringBefore(":")
        if (bareUser.isBlank()) continue
        val pattern = Regex("""(?<![\p{L}\p{N}])${Regex.escape(token)}(?![\p{L}\p{N}])""")
        if (!pattern.containsMatchIn(wireText)) continue
        wireText = pattern.replace(wireText) { "@$bareUser" }
        mentionedJids.add(jid)
    }
    return wireText to mentionedJids.joinToString(",")
}

internal fun isSelfInGroupAdminSet(adminJids: Set<String>, ownJid: String): Boolean {
    val cleanOwn = ownJid.trim().substringBefore("@").substringBefore(":")
    if (cleanOwn.isBlank() || adminJids.isEmpty()) return false
    return adminJids.any { admin ->
        val cleanAdmin = admin.trim().substringBefore("@").substringBefore(":")
        admin.equals(ownJid, ignoreCase = true) || (cleanAdmin.isNotBlank() && cleanAdmin == cleanOwn)
    }
}

/** Shows "hold for video" the first two times someone takes a photo, so the gesture is findable. */
private fun maybeShowHoldForVideoHint(context: android.content.Context) {
    val prefs = context.getSharedPreferences("wupp_hints", android.content.Context.MODE_PRIVATE)
    val shown = prefs.getInt("camera_hold_video_hint", 0)
    if (shown >= 2) return
    prefs.edit().putInt("camera_hold_video_hint", shown + 1).apply()
    Toast.makeText(context, appString(R.string.chat_camera_hold_for_video_hint), Toast.LENGTH_SHORT).show()
}

/** Text for a thread reply with no body (photo, sticker...). */
private fun threadReplyFallbackText(msg: ChatMessage): String = when (msg.msgType) {
    "IMAGE" -> appString(R.string.home_photo)
    "VIDEO" -> appString(R.string.home_video)
    "STICKER" -> appString(R.string.home_sticker)
    "PTT" -> appString(R.string.home_voice_message)
    "AUDIO" -> appString(R.string.home_audio)
    "DOCUMENT" -> appString(R.string.home_document)
    else -> appString(R.string.chat_quoted_message)
}

/** "5 replies" under a community announcement (#395). */
@Composable
private fun AnnouncementRepliesPill(
    replies: List<ChatMessage>,
    alignEnd: Boolean,
    startInset: Dp,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    // Who replied, newest first, one face per person (#481), like the reply bar under a post
    // in WhatsApp and Telegram.
    val faces = remember(replies) {
        replies.sortedByDescending { it.timestamp }
            .distinctBy { it.senderJid.ifBlank { it.senderName } }
            .take(ANNOUNCEMENT_REPLY_FACES)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startInset, top = 3.dp, bottom = 2.dp),
        contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .clip(CircleShape)
                .background(if (colors.isDark) Color(0xE61E2327) else Color(0xF0FFFFFF))
                .border(0.6.dp, colors.textSecondary.copy(alpha = 0.25f), CircleShape)
                .clickable(onClick = onClick)
                .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box {
                faces.forEachIndexed { i, reply ->
                    ContactAvatar(
                        jid = reply.senderJid,
                        avatarPath = null,
                        isGroup = false,
                        size = 20.dp,
                        initialChar = reply.senderName.trim().take(1).ifBlank { null },
                        modifier = Modifier
                            .padding(start = (i * 13).dp)
                            .zIndex((faces.size - i).toFloat())
                            .border(1.dp, if (colors.isDark) Color(0xFF1E2327) else Color.White, CircleShape)
                    )
                }
            }
            Text(
                text = pluralStringResource(R.plurals.announcement_replies_count, replies.size, replies.size),
                color = colors.accentGreen,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private const val ANNOUNCEMENT_REPLY_FACES = 3

@Composable
private fun NotSentRetryPill(onClick: () -> Unit) {
    val colors = LocalWaColors.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .clip(CircleShape)
                .background(if (colors.isDark) Color(0xE61E2327) else Color(0xF0FFFFFF))
                .border(0.6.dp, NotSentRed.copy(alpha = 0.45f), CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = NotSentRed,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.message_not_sent_tap_to_retry),
                color = NotSentRed,
                fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun WaitingForConnectionPill() {
    val colors = LocalWaColors.current
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .clip(CircleShape)
                .background(if (colors.isDark) Color(0xCC1E2327) else Color(0xE6FFFFFF))
                .border(0.6.dp, colors.divider.copy(alpha = 0.7f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.message_waiting_for_connection),
                color = colors.textSecondary,
                fontSize = WuppTextSize.Caption,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** Where the bridge keeps a sticker's small preview (same name rule as its file names). */
private fun stickerPreviewFile(context: android.content.Context, messageId: String): java.io.File =
    MediaThumbs.stickerFile(context, messageId)

/**
 * True when a played receipt must not go out. While the chat's privacy settings are still
 * loading ([sendPlayed] is null) it stays blocked, so a voice note started in that first
 * moment can never send a played receipt you turned off.
 */
internal fun playedReceiptsBlocked(sendPlayed: Boolean?): Boolean = sendPlayed != true

/** Size of the round forward button beside photos and videos (WhatsApp's is about this big). */
private const val QUICK_FORWARD_BUTTON_DP = 36

private fun hasLocalMediaFile(m: ChatMessage): Boolean =
    !m.localMediaPath.isNullOrBlank() && File(m.localMediaPath).let { it.exists() && it.length() > 0L }

/**
 * Photos and videos sent together, as one bubble: a 2×2 grid like WhatsApp, with "+N" on the
 * last tile when there are more. Tapping a tile opens it full screen; "+N" opens the album page.
 */
@Composable
private fun MediaAlbumGrid(
    items: List<ChatMessage>,
    newest: ChatMessage,
    isSelectionMode: Boolean,
    isItemDownloading: (String) -> Boolean,
    onOpenItem: (ChatMessage) -> Unit,
    onDownloadItem: (ChatMessage, Boolean) -> Unit,
    onOpenAlbum: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    showTime: Boolean = true,
    onCancelItemUpload: (ChatMessage) -> Unit = {},
    onRetryItemUpload: (ChatMessage) -> Unit = {}
) {
    val showSeconds = LocalWuppShowSeconds.current
    val use24Hour = LocalWuppUse24Hour.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val gap = 3.dp
    val gridWidth = MediaBubbleSizing.maxWidthFor(screenWidthDp).dp
    val tileSize = (gridWidth - gap) / 2
    val cornerRadius = (LocalWuppBubbleRadiusDp.current.toFloat() - 3f).coerceAtLeast(4f).dp
    val shown = items.take(MediaAlbum.GRID_TILES)
    val extra = MediaAlbum.hiddenCount(items.size)
    // Rows of tiles, keeping the album square: two stacked, three as one wide and two below,
    // four or more as a 2×2 grid.
    val rows = when (shown.size) {
        2 -> shown.map { listOf(it) }
        3 -> listOf(shown.take(1), shown.drop(1))
        else -> shown.chunked(2)
    }
    Box(
        modifier = Modifier
            .width(gridWidth)
            .clip(RoundedCornerShape(cornerRadius))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            var tileIdx = 0
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { item ->
                        val isPlusTile = extra > 0 && tileIdx == MediaAlbum.GRID_TILES - 1
                        tileIdx++
                        MediaAlbumTile(
                            item = item,
                            size = tileSize,
                            modifier = Modifier.size(if (row.size == 1) gridWidth else tileSize, tileSize),
                            plusCount = if (isPlusTile) extra else 0,
                            isDownloading = isItemDownloading(item.id),
                            onClick = {
                                when {
                                    isSelectionMode -> onToggleSelect()
                                    isPlusTile -> onOpenAlbum()
                                    !item.localMediaPath.isNullOrBlank() -> onOpenItem(item)
                                    else -> onDownloadItem(item, true)
                                }
                            },
                            onLongPress = onLongPress,
                            onAutoDownload = { onDownloadItem(item, false) },
                            // The "+N" tile stays a door to the album page.
                            showUploadState = !isPlusTile && !isSelectionMode && item.isFromMe &&
                                (item.deliveryStatus == OutboxStatus.PENDING || item.deliveryStatus == OutboxStatus.FAILED),
                            onCancelUpload = { onCancelItemUpload(item) },
                            onRetryUpload = { onRetryItemUpload(item) }
                        )
                    }
                }
            }
        }
        // The time of the newest item, over the last tile (under the caption when there is one).
        if (showTime) Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 6.dp)
        ) {
            MessageMetaCluster(
                timeText = formatMessageClock(newest.timestamp, includeSeconds = showSeconds, use24Hour = use24Hour),
                isEdited = false,
                isEphemeral = newest.isEphemeral,
                isFromMe = newest.isFromMe,
                deliveryStatus = newest.deliveryStatus,
                tintOverride = Color.White.copy(alpha = 0.94f),
                isPinned = newest.isPinned,
                compact = true
            )
        }
    }
}

/** One square tile of an album: the picture, or its blurred preview with a download button. */
@Composable
private fun MediaAlbumTile(
    item: ChatMessage,
    size: androidx.compose.ui.unit.Dp,
    plusCount: Int,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onAutoDownload: () -> Unit,
    modifier: Modifier = Modifier.size(size),
    /** Part A6.5: shows this photo's upload, with X, while it is being sent. */
    showUploadState: Boolean = false,
    onCancelUpload: () -> Unit = {},
    onRetryUpload: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    val isVideo = item.msgType == "VIDEO" || item.mimeType.startsWith("video/", ignoreCase = true)
    val localFile = remember(item.localMediaPath) {
        item.localMediaPath?.takeIf { it.isNotBlank() }?.let { p ->
            File(p).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val previewKey = localFile?.let { mediaPreviewCacheKey(it.absolutePath, isVideo) }
    val settled = LocalScreenSettled.current
    val preview by produceState(
        initialValue = previewKey?.let { MediaPreviewCache.get(it)?.bitmap },
        key1 = localFile?.absolutePath,
        key2 = isVideo
    ) {
        if (localFile != null && previewKey != null && value == null) {
            awaitScreenSettled(settled)
            value = withContext(Dispatchers.IO) { loadMediaPreviewMeta(localFile.absolutePath, isVideo).bitmap }
        }
    }
    val thumbContext = LocalContext.current
    val needsThumb = preview == null
    val thumb by produceState(
        initialValue = if (needsThumb) MediaThumbs.cachedBlurred(item.id) else null,
        item.id,
        needsThumb
    ) {
        if (needsThumb && value == null) {
            value = withContext(Dispatchers.IO) { MediaThumbs.loadBlurred(thumbContext, item.id) }
        }
    }
    // Photos fetch on their own like a single photo does; videos wait for a tap.
    LaunchedEffect(item.id, localFile != null) {
        if (localFile == null && !isVideo && !isDownloading) onAutoDownload()
    }
    Box(
        modifier = modifier
            .trackMediaOrigin(item.id)
            .background(colors.quotedBg)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        contentAlignment = Alignment.Center
    ) {
        val picture = preview ?: thumb
        if (picture != null) {
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (plusCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+$plusCount",
                    color = Color.White,
                    fontSize = WuppTextSize.DisplayLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            return@Box
        }
        if (showUploadState) {
            UploadStateOverlay(
                messageId = item.id,
                notSent = item.deliveryStatus == OutboxStatus.FAILED,
                onCancel = onCancelUpload,
                onRetry = onRetryUpload,
                size = 40.dp
            )
        } else if (localFile == null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = appString(R.string.chat_doc_download, item.msgType),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        } else if (isVideo) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = appString(R.string.chat_play_video),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        if (isVideo && item.durationSec > 0) {
            Text(
                text = formatVideoDuration(item.durationSec),
                color = Color.White,
                fontSize = WuppTextSize.Caption,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 5.dp)
            )
        }
    }
}

/** Every photo and video of one album, full width, like WhatsApp's album page. */
@Composable
private fun MediaAlbumPage(
    items: List<ChatMessage>,
    title: String,
    isItemDownloading: (String) -> Boolean,
    onOpenItem: (ChatMessage) -> Unit,
    onDownloadItem: (ChatMessage) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.chatCanvas)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = appString(R.string.full_screen_status_viewer_back),
                        tint = colors.textPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.Title,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = appString(R.string.chat_album_items, items.size),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall
                    )
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(count = items.size, key = { items[it].id }) { i ->
                    val item = items[i]
                    val ratio = if (item.mediaWidth > 0 && item.mediaHeight > 0) {
                        (item.mediaWidth.toFloat() / item.mediaHeight).coerceIn(0.5f, 2f)
                    } else 1f
                    MediaAlbumTile(
                        item = item,
                        size = 0.dp,
                        plusCount = 0,
                        isDownloading = isItemDownloading(item.id),
                        onClick = {
                            if (!item.localMediaPath.isNullOrBlank()) onOpenItem(item) else onDownloadItem(item)
                        },
                        onLongPress = {},
                        onAutoDownload = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(WuppRadius.Small))
                    )
                }
            }
        }
    }
}

private data class PendingStickerConfirm(
    val file: File,
    val soundPath: String = "",
    val soundMimeType: String = "",
    val soundDurationSec: Int = 0,
    val source: ChatMessage? = null
)

/** How the edit window lines up text for the chat's direction; Auto follows the text itself. */
internal fun editTextDirection(mode: com.wa.beastclient.domain.stealth.ChatTextDirection): TextDirection =
    when (mode) {
        com.wa.beastclient.domain.stealth.ChatTextDirection.RTL -> TextDirection.Rtl
        com.wa.beastclient.domain.stealth.ChatTextDirection.LTR -> TextDirection.Ltr
        else -> TextDirection.Content
    }

/**
 * Width and height to shape a photo or video bubble by (A6.1): the decoded file when there is
 * one, else the size the sender reported, else the small preview that came inside the message.
 * (0, 0) when none is known.
 */
internal fun inlineMediaShape(
    decodedW: Int,
    decodedH: Int,
    reportedW: Int,
    reportedH: Int,
    thumbW: Int,
    thumbH: Int
): Pair<Int, Int> = when {
    decodedW > 0 && decodedH > 0 -> decodedW to decodedH
    reportedW > 0 && reportedH > 0 -> reportedW to reportedH
    thumbW > 0 && thumbH > 0 -> thumbW to thumbH
    else -> 0 to 0
}
