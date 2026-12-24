package com.wa.beastclient.ui.components

import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.OptIn
import com.wa.beastclient.core.i18n.appString

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.snap
import androidx.media3.common.C
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.material3.indicator.ProgressSlider
import androidx.media3.ui.compose.state.rememberErrorState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.media3.common.PlayerPool
import androidx.media3.ui.compose.lifecycle.rememberPooledPlayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.ui.motion.WuppMotion
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

/** Pages shown by the lightbox: the surrounding chat media when [target] is part of it. */
internal fun resolveLightboxPages(target: ChatMessage, gallery: List<ChatMessage>): List<ChatMessage> =
    if (gallery.any { it.id == target.id }) gallery else listOf(target)

/** Photo grows from its bubble to full screen. */
internal const val MEDIA_ZOOM_OPEN_MS = 280

/** And shrinks back a little faster on close. */
internal const val MEDIA_ZOOM_CLOSE_MS = 220

/**
 * How far a photo has to be pulled up or down, as a share of the screen height, before letting
 * go closes it (Part C3 M2). A quick flick closes it from less.
 */
internal const val MEDIA_FLICK_DISMISS_RATIO = 0.15f

/**
 * How dark the black behind a photo stays while it's swiped away: clear by the time the photo
 * has moved half the screen, so the chat shows through behind it.
 */
internal fun mediaFlickBackdropAlpha(offsetFraction: Float): Float = (1f - offsetFraction * 2f).coerceIn(0f, 1f)

/** The top bar and the reply bar get out of the way as soon as a swipe starts. */
internal fun mediaFlickChromeAlpha(offsetFraction: Float): Float = (1f - offsetFraction * 6f).coerceIn(0f, 1f)

/**
 * How dark the black behind the photo is at zoom [progress] (0 = in the bubble, 1 = full screen).
 * It stays fully black over the first 40% of the way out of full screen and then eases to clear,
 * so the chat fades in behind the shrinking photo instead of popping in early. Plain linear
 * alpha dropped most of the black in the first few frames of the close.
 */
internal fun mediaZoomBackdropAlpha(progress: Float): Float {
    val t = (progress / 0.6f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * How visible the top bar and the reply bar are at zoom [progress]: they fade in over the last
 * 40% of the grow (not after it ends) and are gone by the time the photo has shrunk 40%.
 */
internal fun mediaChromeOpenGate(progress: Float): Float = ((progress - 0.6f) / 0.4f).coerceIn(0f, 1f)

/**
 * Key (message id) of the page nearest the middle of the screen, from the pager's latest layout.
 * Null before the first layout.
 */
internal fun centeredLightboxPageKey(pages: List<androidx.compose.foundation.pager.PageInfo>): String? =
    centeredPageKey(pages.map { it.key to it.offset })

/** [centeredLightboxPageKey] on plain (key, offset) pairs. */
internal fun centeredPageKey(keyOffsets: List<Pair<Any, Int>>): String? =
    keyOffsets.minByOrNull { kotlin.math.abs(it.second) }?.first as? String

internal fun resolveLightboxStartIndex(pages: List<ChatMessage>, targetId: String): Int =
    pages.indexOfFirst { it.id == targetId }.coerceAtLeast(0)

internal fun resolveLightboxPageKey(pages: List<ChatMessage>, index: Int): String =
    pages.getOrNull(index)?.id ?: "page_$index"

/** One video on screen and one sliding in; a swipe never shows more. */
private const val VIEWER_PLAYERS = 2

/** A flick this fast (dp per second) closes the photo from any distance. */
private const val MEDIA_FLICK_SPEED_DP = 900f

/** Whether letting go of a photo dragged by [dragPx] at [velocity] px/s closes it. */
internal fun mediaDragCloses(dragPx: Float, velocity: Float, heightPx: Float, density: Float): Boolean {
    if (heightPx <= 0f) return false
    // Pulled down and flicked back up means "never mind".
    val sameWay = velocity == 0f || (velocity > 0f) == (dragPx > 0f)
    val fast = kotlin.math.abs(velocity) > MEDIA_FLICK_SPEED_DP * density
    return if (fast) sameWay else kotlin.math.abs(dragPx) > heightPx * MEDIA_FLICK_DISMISS_RATIO
}

/** Shape (width / height) of an item's picture, from its preview; 0 when that isn't known. */
private fun mediaAspectOf(item: ChatMessage): Float {
    val path = item.localMediaPath?.takeIf { it.isNotBlank() } ?: return 0f
    val bitmap = com.wa.beastclient.ui.screens.cachedMediaPreviewBitmap(path, isLightboxVideo(item)) ?: return 0f
    return if (bitmap.height > 0) bitmap.width.toFloat() / bitmap.height else 0f
}

/**
 * Moves the page between its bubble ([origin], [progress] 0) and full screen (1), shifted by
 * [dragY] while it's swiped away. With no bubble it fades and shrinks a touch instead. Everything
 * is read while drawing, so a frame of the zoom never rebuilds anything.
 */
private fun Modifier.mediaZoom(
    origin: () -> Rect?,
    progress: () -> Float,
    dragY: () -> Float,
    mediaAspect: () -> Float
): Modifier = this
    .graphicsLayer {
        val p = progress()
        val from = origin()
        val pulled = if (size.height > 0f) (kotlin.math.abs(dragY()) / size.height).coerceIn(0f, 1f) else 0f
        val dragScale = 1f - pulled * 0.25f
        if (from != null) {
            val t = mediaZoomTransform(from, size.width, size.height, p, mediaAspect())
            scaleX = t.scale * dragScale
            scaleY = t.scale * dragScale
            translationX = t.translationX
            translationY = t.translationY + dragY()
        } else {
            scaleX = (0.92f + 0.08f * p) * dragScale
            scaleY = scaleX
            translationY = dragY()
            alpha = p.coerceIn(0f, 1f)
        }
    }
    .drawWithContent {
        val p = progress()
        val from = origin()
        if (from == null || p >= 1f) {
            drawContent()
        } else {
            val t = mediaZoomTransform(from, size.width, size.height, p, mediaAspect())
            val w = t.clipWidth.coerceAtMost(size.width)
            val h = t.clipHeight.coerceAtMost(size.height)
            clipRect(
                left = (size.width - w) / 2f,
                top = (size.height - h) / 2f,
                right = (size.width + w) / 2f,
                bottom = (size.height + h) / 2f
            ) { this@drawWithContent.drawContent() }
        }
    }

@OptIn(UnstableApi::class)
@Composable
fun FullScreenMediaViewer(
    msg: ChatMessage,
    senderDisplayName: String,
    onDismiss: () -> Unit,
    onSaveToGallery: (ChatMessage) -> Unit,
    onReply: ((ChatMessage) -> Unit)? = null,
    onQuickReaction: ((ChatMessage, String) -> Unit)? = null,
    /** "Add reaction" in the menu: any emoji, not only the ones under the photo. */
    onReactWithAny: ((ChatMessage) -> Unit)? = null,
    /** The reactions a photo already has, shown above the buttons; a tap calls [onOpenReactions]. */
    reactionTextFor: (ChatMessage) -> String = { "" },
    onOpenReactions: (ChatMessage) -> Unit = {},
    onMarkViewOnceSeen: ((ChatMessage) -> Unit)? = null,
    gallery: List<ChatMessage> = emptyList(),
    senderDisplayNameFor: (ChatMessage) -> String = { senderDisplayName },
    /**
     * The [trackMediaOrigin] key of a photo's bubble or tile. The photo grows out of it and shrinks
     * back into it on close, also after swiping to another one. Without a key (or when that bubble
     * isn't on screen) it fades in and out instead.
     */
    originKeyFor: (ChatMessage) -> String? = { null }
) {
    val pages = remember(msg, gallery) { resolveLightboxPages(msg, gallery) }
    val locallyMarkedSeenIds = remember { mutableStateMapOf<String, Boolean>() }
    val pagerState = rememberPagerState(
        initialPage = resolveLightboxStartIndex(pages, msg.id),
        pageCount = { pages.size }
    )
    // Grow from the bubble on open; shrink back into it on close (only while still on that photo).
    val zoomContext = androidx.compose.ui.platform.LocalContext.current
    val zoomAppearance by com.wa.beastclient.domain.appearance.HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val zoomReducedMotion = remember(zoomAppearance.reducedMotion, zoomContext) {
        com.wa.beastclient.domain.appearance.HomeAppearanceManager.isReducedMotionEffective(zoomContext, zoomAppearance)
    }
    fun originOf(item: ChatMessage): Rect? = originKeyFor(item)?.let { MediaOrigins.boundsOf(it) }
    // The bubble the photo grows out of, and later the one it goes back into.
    var zoomOrigin by remember(msg.id) { mutableStateOf(originOf(msg)) }
    // 0 = in the bubble (or faded out), 1 = full screen.
    val openProgress = remember(msg.id) { Animatable(if (zoomReducedMotion) 1f else 0f) }
    var opened by remember(msg.id) { mutableStateOf(zoomReducedMotion) }
    val playerPool = remember {
        PlayerPool(VIEWER_PLAYERS) { newVideoPlayer(zoomContext) }
    }
    DisposableEffect(playerPool) { onDispose { playerPool.release() } }
    var playersPrepared by remember(msg.id) { mutableIntStateOf(0) }
    LaunchedEffect(msg.id) {
        if (openProgress.value < 1f) {
            val initialPath = msg.localMediaPath?.takeIf { it.isNotBlank() }
            val initialIsVideo = isLightboxVideo(msg)
            if (initialPath != null) {
                WuppMotion.awaitDestinationReady(
                    isAlreadyReady = {
                        com.wa.beastclient.ui.screens.cachedMediaPreviewBitmap(initialPath, initialIsVideo) != null
                    },
                    prepare = {
                        withContext(Dispatchers.IO) {
                            com.wa.beastclient.ui.screens.prewarmMediaPreviewBitmap(initialPath, initialIsVideo)
                        }
                    }
                )
                // Building a video player takes a moment on the main thread. Do it while the
                // picture still sits in its bubble, not halfway through the zoom.
                if (initialIsVideo) {
                    withTimeoutOrNull(WuppMotion.DESTINATION_READY_TIMEOUT_MS) {
                        snapshotFlow { playersPrepared }.first { it > 0 }
                    }
                }
            }
            openProgress.animateTo(1f, tween(MEDIA_ZOOM_OPEN_MS, easing = WuppMotion.ScreenEasing))
        }
        opened = true
    }
    val zoomScope = androidx.compose.runtime.rememberCoroutineScope()
    // Which message is on screen, by id. Reading it from the page index was wrong for a frame
    // whenever the chat's photo list loaded or changed: the index still pointed at the old
    // list, so the first photo's caption (always the same one) flashed on every photo.
    var currentId by remember(msg.id) { mutableStateOf(msg.id) }
    LaunchedEffect(pagerState, msg.id) {
        snapshotFlow { centeredLightboxPageKey(pagerState.layoutInfo.visiblePagesInfo) }
            .collect { key -> if (key != null) currentId = key }
    }
    fun currentItem(): ChatMessage = pages.firstOrNull { it.id == currentId } ?: msg
    var closing by remember(msg.id) { mutableStateOf(false) }

    // The photo's own bubble stays empty while the photo is up here, so it's never seen twice.
    LaunchedEffect(currentId, closing) {
        if (!closing) MediaOrigins.openInViewer = originKeyFor(currentItem())
    }
    DisposableEffect(msg.id) { onDispose { MediaOrigins.openInViewer = null } }

    // The full screen button may have turned the screen; closing gives the phone its say back.
    val viewerActivity = androidx.activity.compose.LocalActivity.current
    DisposableEffect(viewerActivity) {
        val before = viewerActivity?.requestedOrientation
        onDispose { if (before != null && viewerActivity.requestedOrientation != before) viewerActivity.requestedOrientation = before }
    }

    // Swipe the photo up or down to close it, like WhatsApp (Part C3 M2): it follows the finger,
    // and goes back into its bubble when let go. Off while zoomed in, so a zoomed photo pans.
    val dragY = remember(msg.id) { Animatable(0f) }
    var viewerHeightPx by remember { mutableFloatStateOf(0f) }
    // How dark the black still was when a swipe let go: it only gets clearer from there.
    var backdropAtRelease by remember(msg.id) { mutableFloatStateOf(1f) }
    val dragFraction: () -> Float = {
        if (viewerHeightPx > 0f) kotlin.math.abs(dragY.value) / viewerHeightPx else 0f
    }

    /** Shrinks the photo on screen back into its own bubble, or fades it out if that's gone. */
    suspend fun close(intoBubble: Boolean = true) {
        closing = true
        zoomOrigin = if (intoBubble) originOf(currentItem()) else null
        if (zoomOrigin == null) MediaOrigins.openInViewer = null
        if (!zoomReducedMotion) {
            val spec = tween<Float>(MEDIA_ZOOM_CLOSE_MS, easing = WuppMotion.ScreenEasing)
            coroutineScope {
                launch { openProgress.animateTo(0f, spec) }
                // Without a bubble to return to, it fades where the finger left it.
                if (zoomOrigin != null) launch { dragY.animateTo(0f, spec) }
            }
        }
        if (MediaOrigins.openInViewer != null) {
            // Give the chat a frame to draw the bubble again under the photo before it goes.
            MediaOrigins.openInViewer = null
            repeat(2) { withFrameNanos { } }
        }
        onDismiss()
    }
    val requestClose: () -> Unit = { if (!closing) zoomScope.launch { close() } }
    val replyAndClose: (ChatMessage) -> Unit = { item ->
        // The keyboard moves the chat while this closes, so it fades instead of aiming at a bubble.
        if (!closing) {
            onReply?.invoke(item)
            zoomScope.launch { close(intoBubble = false) }
        }
    }
    val zoomedPageIds = remember(msg.id) { mutableStateMapOf<String, Boolean>() }
    val dragState = rememberDraggableState { delta ->
        zoomScope.launch(start = CoroutineStart.UNDISPATCHED) { dragY.snapTo(dragY.value + delta) }
    }
    var syncedInitialForGallery by remember(msg.id) { mutableStateOf(false) }
    LaunchedEffect(msg.id, pages) {
        if (!syncedInitialForGallery && gallery.any { it.id == msg.id }) {
            val targetIdx = resolveLightboxStartIndex(pages, msg.id)
            if (pagerState.currentPage != targetIdx) {
                pagerState.scrollToPage(targetIdx)
            }
            syncedInitialForGallery = true
        }
    }
    val current = pages.firstOrNull { it.id == currentId } ?: msg
    val mediaFile = remember(current.id, current.localMediaPath) {
        current.localMediaPath?.takeIf { it.isNotBlank() }?.let { path ->
            File(path).takeIf { it.exists() && it.length() > 0L }
        }
    }

    var showChrome by remember { mutableStateOf(true) }
    var showOverflow by remember { mutableStateOf(false) }
    // The bars go the moment closing starts (a short fade, not the default slow one), so they
    // never sit on top of the chat's own header while the photo shrinks back into its bubble.
    // They're built once the photo has arrived, so a dozen glass buttons don't cost the zoom a frame.
    val chromeToggleAlphaState = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showChrome && opened && !closing) 1f else 0f,
        animationSpec = WuppMotion.fade(if (closing) WuppMotion.INSTANT_MS else WuppMotion.MEDIUM_SHORT_MS),
        label = "lightbox_chrome_alpha"
    )
    val chromeOpenEnough by remember(msg.id) {
        androidx.compose.runtime.derivedStateOf { mediaChromeOpenGate(openProgress.value) > 0f }
    }
    // Not composed while invisible, so hidden buttons can't catch taps meant for the photo.
    val chromeVisible by remember(msg.id) {
        androidx.compose.runtime.derivedStateOf { showChrome && opened && !closing || chromeToggleAlphaState.value > 0.01f }
    }
    val chromeComposed = chromeVisible && chromeOpenEnough
    val chromeAlpha: () -> Float = {
        chromeToggleAlphaState.value * mediaChromeOpenGate(openProgress.value) * mediaFlickChromeAlpha(dragFraction())
    }

    val use24Hour = LocalWuppUse24Hour.current
    val formattedTime = remember(current.timestamp, use24Hour) {
        if (current.timestamp > 0L) {
            val pattern = if (use24Hour) "MMMM d, HH:mm" else "MMMM d, h:mm a"
            SimpleDateFormat(pattern, Locale.getDefault()).format(Date(current.timestamp))
        } else {
            ""
        }
    }
    val headerTitle = if (current.isFromMe) {
        com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
    } else {
        senderDisplayNameFor(current).ifBlank { current.senderName.ifBlank { com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.chat_attach_contact) } }
    }
    val currentIndex = pages.indexOfFirst { it.id == current.id }
    val positionLabel = if (pages.size > 1 && currentIndex >= 0) "${currentIndex + 1} / ${pages.size}" else ""

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // No window fade/scale and no dimming from the system: the photo's own zoom is the only
        // motion. Both used to play on top of it, which looked like a blink.
        val dialogWindow = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        remember(dialogWindow) {
            dialogWindow?.let { window ->
                window.setWindowAnimations(0)
                window.setDimAmount(0f)
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
            Unit
        }
        androidx.activity.compose.PredictiveBackHandler(enabled = !closing) { progress ->
            val startProgress = openProgress.value
            zoomOrigin = originOf(currentItem())
            try {
                progress.collect { event ->
                    openProgress.snapTo(
                        com.wa.beastclient.ui.motion.interruptibleBackProgress(startProgress, event.progress)
                    )
                }
                // On its own scope: the back handler switches off as soon as closing starts.
                zoomScope.launch { close() }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                zoomScope.launch {
                    openProgress.animateTo(
                        1f,
                        WuppMotion.orNone(WuppMotion.springGesture(), zoomReducedMotion)
                    )
                }
                throw e
            }
        }
        // Photos are recorded so the buttons over them are real glass. Videos aren't: every frame
        // would have to be drawn twice.
        val viewerBackdrop = rememberWuppBackdropState()
        val viewerDensity = LocalDensity.current
        val glassOverPhoto = !isLightboxVideo(current)
        val buttonBackdrop = viewerBackdrop.takeIf { glassOverPhoto }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewerHeightPx = it.height.toFloat() }
                // Black fades in as the photo grows, so the chat shows around it at first.
                .drawBehind {
                    val dragged = if (closing) backdropAtRelease else mediaFlickBackdropAlpha(dragFraction())
                    drawRect(Color.Black.copy(alpha = mediaZoomBackdropAlpha(openProgress.value) * dragged))
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        enabled = opened && !closing && zoomedPageIds[currentId] != true,
                        onDragStopped = { velocity ->
                            if (mediaDragCloses(dragY.value, velocity, viewerHeightPx, viewerDensity.density)) {
                                backdropAtRelease = mediaFlickBackdropAlpha(dragFraction())
                                requestClose()
                            } else {
                                zoomScope.launch {
                                    dragY.animateTo(0f, WuppMotion.orNone(WuppMotion.springGesture(), zoomReducedMotion), velocity)
                                }
                            }
                        }
                    )
                    .then(if (glassOverPhoto) Modifier.wuppBackdropSource(viewerBackdrop) else Modifier)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .mediaZoom(
                            origin = { zoomOrigin },
                            progress = { openProgress.value },
                            dragY = { dragY.value },
                            mediaAspect = { mediaAspectOf(currentItem()) }
                        ),
                    key = { index -> resolveLightboxPageKey(pages, index) }
                ) { pageIndex ->
                    val pageMsg = pages.getOrElse(pageIndex) { msg }
                    val visiblePage by remember(pageIndex) {
                        androidx.compose.runtime.derivedStateOf {
                            pagerState.settledPage == pageIndex ||
                                pagerState.layoutInfo.visiblePagesInfo.any { it.index == pageIndex }
                        }
                    }
                    MediaLightboxPage(
                        msg = pageMsg,
                        isActivePage = pagerState.settledPage == pageIndex,
                        // The next video gets ready as soon as a swipe brings it into view.
                        isVisiblePage = visiblePage,
                        // Sound starts once the picture has arrived, and stops as a swipe passes halfway.
                        playing = opened && !closing && pagerState.settledPage == pageIndex && pagerState.currentPage == pageIndex,
                        playerPool = playerPool,
                        onPlayerPrepared = { playersPrepared++ },
                        showChrome = showChrome,
                        onToggleChrome = { showChrome = !showChrome },
                        onZoomedChange = { zoomed -> zoomedPageIds[pageMsg.id] = zoomed }
                    )
                }
            }

            // Top bar: round glass buttons over the photo
            if (chromeComposed) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chromeAlpha() }
                        // Dark from the status bar down past the bar, so white text and icons
                        // stay readable on a light photo (a QR code, a document, snow).
                        .lightboxEdgeScrim(top = true)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LightboxDarkOrb(
                        onClick = requestClose,
                        backdropState = buttonBackdrop
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = appString(R.string.full_screen_status_viewer_back),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp)
                    ) {
                        Text(
                            text = headerTitle,
                            color = Color.White,
                            fontSize = WuppTextSize.Title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = listOf(formattedTime, positionLabel)
                            .filter { it.isNotBlank() }
                            .joinToString("  ·  ")
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = Color(0xFFB8C0C6),
                                fontSize = WuppTextSize.Label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (current.isDeletedBySender || current.isViewOnce) {
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (current.isDeletedBySender) {
                                    Text(
                                        text = formatDeletedLabel(
                                            deletedAtMs = current.deletedAt,
                                            fallbackTimestampMs = current.timestamp,
                                            includeSeconds = LocalWuppShowSeconds.current,
                                            use24Hour = use24Hour
                                        ),
                                        color = Color(0xFFFF6B6B),
                                        fontSize = WuppTextSize.Caption,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF3A1417))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (current.isViewOnce) {
                                    Text(
                                        text = stringResource(R.string.ui_full_screen_media_viewer_view_once),
                                        color = WuppFixedColors.Accent,
                                        fontSize = WuppTextSize.Caption,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFF0E2C1F))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (current.isViewOnce && !current.isFromMe && onMarkViewOnceSeen != null) {
                        val isMarkedSeen = current.viewOnceState == "STRIPPED" || locallyMarkedSeenIds[current.id] == true
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isMarkedSeen) Color(0xFF0E2C1F) else WuppFixedColors.PreviewButton.copy(alpha = 0.85f))
                                .border(
                                    width = 1.dp,
                                    color = if (isMarkedSeen) WuppFixedColors.Accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                                    shape = CircleShape
                                )
                                .then(
                                    if (!isMarkedSeen) {
                                        Modifier.clickable {
                                            locallyMarkedSeenIds[current.id] = true
                                            onMarkViewOnceSeen(current)
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                tint = if (isMarkedSeen) Color(0xFF4FB3E8) else WuppFixedColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isMarkedSeen) R.string.view_once_marked_as_seen else R.string.view_once_mark_as_seen
                                ),
                                color = Color.White,
                                fontSize = WuppTextSize.Caption,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (mediaFile != null) {
                        LightboxDarkOrb(
                            onClick = { onSaveToGallery(current) },
                            backdropState = buttonBackdrop
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = appString(R.string.ui_media_vault_save_to_gallery),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    if (onReply != null) {
                        LightboxDarkOrb(
                            onClick = { replyAndClose(current) },
                            backdropState = buttonBackdrop
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Reply,
                                contentDescription = appString(R.string.ui_full_screen_media_viewer_reply),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Box {
                        LightboxDarkOrb(
                            onClick = { showOverflow = true },
                            backdropState = buttonBackdrop
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = appString(R.string.full_screen_status_viewer_more),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false },
                            shape = RoundedCornerShape(WuppRadius.XLarge),
                            containerColor = WuppFixedColors.Control
                        ) {
                            if (mediaFile != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ui_full_screen_media_viewer_save_to_gallery), color = Color.White) },
                                    onClick = {
                                        showOverflow = false
                                        onSaveToGallery(current)
                                    }
                                )
                            }
                            if (onReply != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.ui_full_screen_media_viewer_reply), color = Color.White) },
                                    onClick = {
                                        showOverflow = false
                                        replyAndClose(current)
                                    }
                                )
                            }
                            if (onReactWithAny != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_add_reaction), color = Color.White) },
                                    onClick = {
                                        showOverflow = false
                                        onReactWithAny(current)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom caption + AMOLED Reply pill + Quick emoji reaction orbs.
            // Shown once the photo has finished growing, and hidden while it shrinks back.
            if (chromeComposed) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chromeAlpha() }
                        .lightboxEdgeScrim(top = false)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (current.body.isNotBlank()) {
                        Text(
                            text = current.body,
                            color = Color.White,
                            fontSize = WuppTextSize.BodyLarge,
                            lineHeight = 20.sp
                        )
                    }
                    val reactionText = reactionTextFor(current)
                    if (reactionText.isNotBlank()) {
                        Text(
                            text = reactionText,
                            color = Color.White,
                            fontSize = WuppTextSize.BodyLarge,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(WuppFixedColors.PreviewButton)
                                .clickable { onOpenReactions(current) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    if (onReply != null || onQuickReaction != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            if (onReply != null) {
                                WuppGlassMediaButton(
                                    onClick = { replyAndClose(current) },
                                    modifier = Modifier.weight(1f),
                                    size = 46.dp,
                                    wide = true,
                                    backdropState = buttonBackdrop
                                ) {
                                    Text(
                                        text = stringResource(R.string.ui_full_screen_media_viewer_reply_2),
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = WuppTextSize.BodyLarge,
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    )
                                }
                            }
                            if (onQuickReaction != null) {
                                listOf("❤️", "🙏", "👍", "😊").forEach { emoji ->
                                    LightboxDarkOrb(
                                        onClick = { onQuickReaction(current, emoji) },
                                        backdropState = buttonBackdrop
                                    ) {
                                        Text(text = emoji, fontSize = WuppTextSize.TitleLarge, maxLines = 1)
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

/**
 * Black gradient behind the viewer's top or bottom bar. Solid enough behind the bar's own text,
 * then it runs on past the bar so there's no visible edge where the photo starts.
 */
private fun Modifier.lightboxEdgeScrim(top: Boolean): Modifier = drawBehind {
    val run = 56.dp.toPx()
    val total = size.height + run
    val solidUntil = size.height / total
    val brush = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = 0.78f),
        solidUntil * 0.8f to Color.Black.copy(alpha = 0.62f),
        solidUntil to Color.Black.copy(alpha = 0.42f),
        1f to Color.Transparent,
        startY = if (top) 0f else size.height,
        endY = if (top) total else size.height - total
    )
    drawRect(
        brush = brush,
        topLeft = androidx.compose.ui.geometry.Offset(0f, if (top) 0f else -run),
        size = androidx.compose.ui.geometry.Size(size.width, total)
    )
}

/** Videos and GIFs play in their own surface, which isn't drawn into the glass. */
internal fun isLightboxVideo(msg: ChatMessage): Boolean =
    msg.mimeType.startsWith("video/", ignoreCase = true) ||
        msg.msgType.equals("VIDEO", ignoreCase = true) ||
        msg.msgType.equals("GIF", ignoreCase = true)

@Composable
private fun LightboxDarkOrb(
    onClick: () -> Unit,
    backdropState: WuppBackdropState?,
    content: @Composable () -> Unit
) {
    WuppGlassMediaButton(onClick = onClick, backdropState = backdropState) { content() }
}

@Composable
private fun MediaLightboxPage(
    msg: ChatMessage,
    isActivePage: Boolean,
    isVisiblePage: Boolean,
    playing: Boolean,
    playerPool: PlayerPool<ExoPlayer>,
    onPlayerPrepared: () -> Unit,
    showChrome: Boolean,
    onToggleChrome: () -> Unit,
    onZoomedChange: (Boolean) -> Unit = {}
) {
    val mediaFile = remember(msg.id, msg.localMediaPath) {
        msg.localMediaPath?.takeIf { it.isNotBlank() }?.let { path ->
            File(path).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val isVideo = msg.mimeType.startsWith("video/", ignoreCase = true) ||
        (msg.msgType.uppercase() == "VIDEO") ||
        (msg.msgType.uppercase() == "GIF" && mediaFile != null && !mediaFile.extension.equals("gif", ignoreCase = true) && !msg.mimeType.equals("image/gif", ignoreCase = true))
    val isImageGif = msg.mimeType.equals("image/gif", ignoreCase = true) ||
        mediaFile?.extension.equals("gif", ignoreCase = true) == true
    val isAudio = msg.msgType.uppercase() == "PTT" || msg.msgType.uppercase() == "AUDIO" ||
        msg.mimeType.startsWith("audio/", ignoreCase = true)

    when {
        isAudio && mediaFile != null -> {
            if (isActivePage) {
                AudioLightboxStage(
                    file = mediaFile,
                    durationSec = msg.durationSec,
                    label = if (msg.msgType.equals("PTT", ignoreCase = true)) appString(R.string.full_screen_media_viewer_voice_message) else appString(R.string.full_screen_media_viewer_audio_message),
                    onToggleChrome = onToggleChrome
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            }
        }

        isImageGif && mediaFile != null -> {
            ZoomableLightboxPhoto(
                file = mediaFile,
                contentDescription = msg.body,
                isActivePage = isActivePage,
                onToggleChrome = onToggleChrome,
                onZoomedChange = onZoomedChange
            )
        }

        isVideo && mediaFile != null -> {
            VideoLightboxStage(
                file = mediaFile,
                isGif = msg.msgType.equals("GIF", ignoreCase = true),
                wantsPlayer = isVisiblePage,
                playing = playing,
                playerPool = playerPool,
                onPlayerPrepared = onPlayerPrepared,
                showChrome = showChrome,
                onToggleChrome = onToggleChrome
            )
        }

        mediaFile != null -> {
            // The chat already decoded a preview of this photo. Show it on the very first frame,
            // so opening (and swiping) never flashes black while the full photo loads.
            val preview = remember(mediaFile.absolutePath) {
                com.wa.beastclient.ui.screens.cachedMediaPreviewBitmap(mediaFile.absolutePath, isVideo = false)
            }
            // Cheap bounds-only decode so unreadable files still show the placeholder.
            // Skipped when there's a preview: the file has already been read fine.
            val readable by produceState<Boolean?>(initialValue = if (preview != null) true else null, mediaFile) {
                if (value == true) return@produceState
                value = withContext(Dispatchers.IO) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    runCatching { BitmapFactory.decodeFile(mediaFile.absolutePath, bounds) }
                    bounds.outWidth > 0 && bounds.outHeight > 0
                }
            }
            when (readable) {
                null -> Box(modifier = Modifier.fillMaxSize())
                true -> ZoomableLightboxPhoto(
                    file = mediaFile,
                    contentDescription = msg.body,
                    isActivePage = isActivePage,
                    onToggleChrome = onToggleChrome,
                    placeholder = preview,
                    onZoomedChange = onZoomedChange
                )
                else -> LightboxMessagePlaceholder(msg = msg, onToggleChrome = onToggleChrome)
            }
        }

        else -> LightboxMessagePlaceholder(msg = msg, onToggleChrome = onToggleChrome)
    }
}

@Composable
private fun ZoomableLightboxPhoto(
    file: File,
    contentDescription: String,
    isActivePage: Boolean,
    onToggleChrome: () -> Unit,
    placeholder: androidx.compose.ui.graphics.ImageBitmap? = null,
    onZoomedChange: (Boolean) -> Unit = {}
) {
    val zoomState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 2f))
    val imageState = rememberZoomableImageState(zoomState)
    LaunchedEffect(isActivePage) {
        if (!isActivePage) zoomState.resetZoom(snap())
    }
    // Tells the viewer when this photo is zoomed in, so swipe-to-close steps aside for panning.
    val latestOnZoomedChange = androidx.compose.runtime.rememberUpdatedState(onZoomedChange)
    LaunchedEffect(zoomState) {
        androidx.compose.runtime.snapshotFlow { (zoomState.zoomFraction ?: 0f) > 0.01f }
            .collect { zoomed -> latestOnZoomedChange.value(zoomed) }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // Same size and spot as the full photo (both fit the screen), so the swap is invisible.
        if (placeholder != null && !imageState.isImageDisplayed) {
            LightboxPreviewStill(bitmap = placeholder)
        }
        ZoomableAsyncImage(
            model = file,
            contentDescription = contentDescription,
            state = imageState,
            contentScale = ContentScale.Fit,
            onClick = { onToggleChrome() },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** A still preview filling the page the same way the full photo will. */
@Composable
private fun LightboxPreviewStill(bitmap: androidx.compose.ui.graphics.ImageBitmap) {
    androidx.compose.foundation.Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun LightboxMessagePlaceholder(
    msg: ChatMessage,
    onToggleChrome: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onToggleChrome() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Text(
                text = if (msg.localMediaPath.isNullOrBlank()) appString(R.string.full_screen_media_viewer_downloading_media) else appString(R.string.full_screen_media_viewer_unable_to_open_media_file),
                color = Color.White,
                fontSize = WuppTextSize.BodyLarge,
                fontWeight = FontWeight.Medium
            )
            if (msg.body.isNotBlank()) {
                Text(
                    text = msg.body,
                    color = Color(0xFFB8C2C7),
                    fontSize = WuppTextSize.BodySmall
                )
            }
        }
    }
}

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
private fun VideoLightboxStage(
    file: File,
    isGif: Boolean,
    wantsPlayer: Boolean,
    playing: Boolean,
    playerPool: PlayerPool<ExoPlayer>,
    onPlayerPrepared: () -> Unit,
    showChrome: Boolean,
    onToggleChrome: () -> Unit
) {
    val path = file.absolutePath
    val still by produceState(com.wa.beastclient.ui.screens.cachedMediaPreviewBitmap(path, isVideo = true), path) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { com.wa.beastclient.ui.screens.prewarmMediaPreviewBitmap(path, isVideo = true) }
        }
    }
    val player = if (wantsPlayer) {
        rememberPooledPlayer(
            mediaItem = remember(path) { MediaItem.fromUri(Uri.fromFile(file)) },
            playerPool = playerPool,
            playerSetup = { pooled ->
                // Ready on its first frame, but quiet until this page is the one being watched.
                pooled.playWhenReady = false
                pooled.setSilent(isGif)
                pooled.repeatMode = if (isGif) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                pooled.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                pooled.prepare()
                onPlayerPrepared()
            }
        )
    } else {
        null
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome
            ),
        contentAlignment = Alignment.Center
    ) {
        AspectFitVideoSurface(player = player, still = still, modifier = Modifier.fillMaxSize())
        if (player != null) {
            VideoLightboxControls(player = player, playing = playing, showChrome = showChrome)
        }
    }
}

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
private fun BoxScope.VideoLightboxControls(player: ExoPlayer, playing: Boolean, showChrome: Boolean) {
    var started by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player, playing) {
        if (playing) {
            player.play()
            started = true
        } else {
            player.pause()
        }
    }
    PauseInBackground(player)
    KeepScreenOnWhilePlaying(player)
    if (!started || !playing) return

    val playPauseState = rememberPlayPauseButtonState(player)
    val errorState = rememberErrorState(player)
    val progressState = rememberProgressStateWithTickInterval(player, 200L)
    val showPlay = playPauseState.showPlay
    val playbackFailed = errorState.error != null
    val durationMs = progressState.durationMs

    AnimatedVisibility(
        visible = showChrome || showPlay,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.56f))
                .clickable { playPauseState.onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (!showPlay) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = when {
                    playbackFailed -> appString(R.string.full_screen_media_viewer_retry_playback)
                    !showPlay -> appString(R.string.full_screen_media_viewer_pause)
                    else -> appString(R.string.full_screen_media_viewer_play)
                },
                tint = Color.White,
                modifier = Modifier.size(34.dp)
            )
        }
    }
    if (playbackFailed) {
        Text(
            text = stringResource(R.string.ui_full_screen_media_viewer_video_couldn_t_play_tap),
            color = Color.White,
            modifier = Modifier.align(Alignment.Center).offset(y = 52.dp)
        )
    }
    AnimatedVisibility(
        visible = !playbackFailed && durationMs > 0L && durationMs != C.TIME_UNSET && (showChrome || showPlay),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 92.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                ProgressSlider(
                    player = player,
                    colors = SliderDefaults.colors(
                        thumbColor = WuppFixedColors.Accent,
                        activeTrackColor = WuppFixedColors.Accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    )
                )
            }
            FullScreenButton()
        }
    }
}

/** Turns the screen sideways for a wide video, also when the phone's rotation is locked, and back. */
@Composable
private fun FullScreenButton() {
    val activity = androidx.activity.compose.LocalActivity.current ?: return
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable {
                activity.requestedOrientation = if (landscape) {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (landscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            contentDescription = stringResource(
                if (landscape) R.string.full_screen_media_viewer_exit_full_screen else R.string.full_screen_media_viewer_full_screen
            ),
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
    }
}

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
private fun AudioLightboxStage(
    file: File,
    durationSec: Int,
    label: String,
    onToggleChrome: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(file.absolutePath) {
        newVideoPlayer(context).apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    val playPauseState = rememberPlayPauseButtonState(player)
    val errorState = rememberErrorState(player)
    val progressState = rememberProgressStateWithTickInterval(player, 1000L)
    val showPlay = playPauseState.showPlay
    val playbackFailed = errorState.error != null
    val playerDurationMs = progressState.durationMs
    val durationKnown = playerDurationMs > 0L && playerDurationMs != C.TIME_UNSET
    val durationMs = if (durationKnown) playerDurationMs else durationSec.coerceAtLeast(0) * 1000L
    val positionMs = progressState.currentPositionMs

    PauseInBackground(player)

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                    player.playWhenReady = false
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    fun formatSec(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(total / 60L, total % 60L)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onToggleChrome),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(WuppFixedColors.Control),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = appString(R.string.full_screen_media_viewer_voice_message),
                    tint = WuppFixedColors.Accent,
                    modifier = Modifier.size(56.dp)
                )
            }
            Text(
                text = if (playbackFailed) appString(R.string.full_screen_media_viewer_audio_couldn_t_play_tap_play) else label,
                color = Color.White,
                fontSize = WuppTextSize.Title,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(WuppFixedColors.Accent)
                    .clickable { playPauseState.onClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (!showPlay) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = when {
                        playbackFailed -> appString(R.string.full_screen_media_viewer_retry_playback)
                        !showPlay -> appString(R.string.full_screen_media_viewer_pause)
                        else -> appString(R.string.full_screen_media_viewer_play)
                    },
                    tint = WuppFixedColors.OnAccent,
                    modifier = Modifier.size(36.dp)
                )
            }
            if (durationKnown && !playbackFailed) {
                ProgressSlider(
                    player = player,
                    colors = SliderDefaults.colors(
                        thumbColor = WuppFixedColors.Accent,
                        activeTrackColor = WuppFixedColors.Accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                    )
                )
            } else {
                // Same height as the slider so the time text doesn't jump when it appears.
                Spacer(modifier = Modifier.fillMaxWidth().height(44.dp))
            }
            Text(
                text = "${formatSec(positionMs)} / ${formatSec(durationMs)}",
                color = Color(0xFFD0D6DA),
                fontSize = WuppTextSize.BodySmall
            )
        }
    }
}
