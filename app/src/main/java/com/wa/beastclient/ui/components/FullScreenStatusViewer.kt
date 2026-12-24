package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.wa.beastclient.R
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.motion.GESTURE_FLING_VELOCITY_DP_PER_SEC
import com.wa.beastclient.ui.motion.settleGesture
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import androidx.annotation.OptIn
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.PlayerPool
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.lifecycle.rememberPooledPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

data class StatusGroup(
    val senderJid: String,
    val senderName: String,
    val senderAvatarPath: String?,
    val items: List<StatusEntity>,
    val isOwn: Boolean = false
)

internal data class ContactStatusGroupSummary(
    val senderKey: String,
    val representativeStatus: StatusEntity,
    val items: List<StatusEntity>,
    val hasUnviewed: Boolean,
    val hasRevoked: Boolean,
    val latestTimestamp: Long
)

internal fun buildContactStatusSummaries(
    contactStatuses: List<StatusEntity>,
    /** Statuses watched in Wupp without sending a receipt (#568); they count as seen here. */
    locallySeen: Set<String> = emptySet()
): List<ContactStatusGroupSummary> {
    fun StatusEntity.seen() = isViewed || id in locallySeen
    if (contactStatuses.isEmpty()) return emptyList()
    return contactStatuses
        .groupBy { canonicalStatusGroupJid(it.senderJid) }
        .entries
        .mapNotNull { (senderKey, groupItems) ->
            if (groupItems.isEmpty()) return@mapNotNull null
            val ordered = groupItems.sortedBy { it.timestamp }
            val representative = ordered.firstOrNull { !it.seen() } ?: ordered.last()
            ContactStatusGroupSummary(
                senderKey = senderKey,
                representativeStatus = representative,
                items = ordered,
                hasUnviewed = ordered.any { !it.seen() },
                hasRevoked = ordered.any { it.isRevoked },
                latestTimestamp = ordered.maxOf { it.timestamp }
            )
        }
        .sortedWith(
            compareByDescending<ContactStatusGroupSummary> { it.hasUnviewed }
                .thenByDescending { it.latestTimestamp }
        )
}

internal fun normalizedStatusUser(raw: String): String =
    raw.trim().substringBefore("@").substringBefore(":").lowercase(Locale.ROOT)

internal fun canonicalStatusGroupJid(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    val user = clean.substringBefore("@").substringBefore(":")
    val domain = clean.substringAfter("@", "")
    return if (domain.isNotEmpty()) "$user@$domain" else user
}

internal fun isOwnStatusSender(senderJid: String, ownJid: String): Boolean {
    val senderUser = normalizedStatusUser(senderJid)
    if (senderUser.isEmpty()) return false
    if (senderUser == "me") return true
    val ownUser = normalizedStatusUser(ownJid)
    return ownUser.isNotEmpty() && senderUser == ownUser
}

internal fun isStatusMediaType(msgType: String, mimeType: String): Boolean {
    val upper = msgType.trim().uppercase(Locale.ROOT)
    return upper in setOf("IMAGE", "VIDEO", "AUDIO", "PTT") ||
        mimeType.startsWith("image/", ignoreCase = true) ||
        mimeType.startsWith("video/", ignoreCase = true) ||
        mimeType.startsWith("audio/", ignoreCase = true)
}

const val STATUS_EXPIRATION_WINDOW_MILLIS: Long = 86_400_000L // 24 hours

internal fun partitionOwnAndContactStatuses(
    statuses: List<StatusEntity>,
    ownJid: String,
    filterExpired: Boolean = false,
    now: Long = System.currentTimeMillis(),
    /** How long other people's statuses are kept (#574); yours always go after 24 hours. */
    keepWindowMs: Long = STATUS_EXPIRATION_WINDOW_MILLIS
): Pair<List<StatusEntity>, List<StatusEntity>> {
    val ownCutoff = if (filterExpired) now - STATUS_EXPIRATION_WINDOW_MILLIS else 0L
    val othersCutoff = if (filterExpired) now - maxOf(keepWindowMs, STATUS_EXPIRATION_WINDOW_MILLIS) else 0L
    val own = ArrayList<StatusEntity>()
    val others = ArrayList<StatusEntity>()
    statuses.forEach { st ->
        if (isOwnStatusSender(st.senderJid, ownJid)) {
            if (!filterExpired || st.timestamp >= ownCutoff) own.add(st)
        } else {
            if (!filterExpired || st.timestamp >= othersCutoff) others.add(st)
        }
    }
    return own to others
}

internal fun resolveStatusQuoteFallback(status: StatusEntity): String {
    return status.caption.ifBlank {
        when (status.msgType.uppercase()) {
            "VIDEO" -> appString(R.string.full_screen_status_viewer_video_status)
            "IMAGE" -> appString(R.string.full_screen_status_viewer_photo_status)
            "AUDIO" -> appString(R.string.full_screen_status_viewer_voice_status)
            else -> "Status"
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun FullScreenStatusViewer(
    groups: List<StatusGroup>,
    initialGroupIndex: Int = 0,
    initialStoryIndex: Int = 0,
    downloadingStatusIds: Set<String> = emptySet(),
    failedStatusIds: Map<String, String> = emptyMap(),
    onRequestDownload: (StatusEntity) -> Unit = {},
    onStatusViewed: (StatusEntity) -> Unit = {},
    onDismiss: () -> Unit,
    onSaveToGallery: (StatusEntity) -> Unit,
    onReply: ((StatusEntity) -> Unit)? = null,
    onSendReply: ((StatusEntity, String) -> Unit)? = null,
    onSendReaction: ((StatusEntity, String) -> Unit)? = null,
    onAddStatus: (() -> Unit)? = null,
    viewersFor: ((String) -> kotlinx.coroutines.flow.Flow<List<StatusViewer>>)? = null,
    viewerIdentityFor: (StatusViewer) -> StatusViewerIdentity = { StatusViewerIdentity(it.jid.substringBefore("@"), null) },
    onOpenSenderProfile: ((senderJid: String) -> Unit)? = null,
    isSenderMuted: (String) -> Boolean = { false },
    onToggleMuteSender: ((senderJid: String, currentlyMuted: Boolean) -> Unit)? = null
) {
    val nonEmptyGroups = remember(groups) { groups.filter { it.items.isNotEmpty() } }
    if (nonEmptyGroups.isEmpty()) {
        onDismiss()
        return
    }

    val clampedInitialGroup = initialGroupIndex.coerceIn(0, nonEmptyGroups.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = clampedInitialGroup,
        pageCount = { nonEmptyGroups.size }
    )
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val reducedMotion = remember(appearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, appearance)
    }
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    val flingVelocityPx = remember(density) { with(density) { GESTURE_FLING_VELOCITY_DP_PER_SEC.dp.toPx() } }
    val verticalDragOffset = remember { Animatable(0f) }
    // The status on screen and the one sliding in.
    val playerPool = remember { PlayerPool(2) { newVideoPlayer(context) } }
    DisposableEffect(playerPool) {
        onDispose {
            playerPool.release()
            StatusPhotos.clear()
        }
    }

    val storyIndices = remember(clampedInitialGroup, initialStoryIndex) {
        mutableStateMapOf<String, Int>().apply {
            val initialSender = nonEmptyGroups[clampedInitialGroup].senderJid
            this[initialSender] = initialStoryIndex.coerceIn(
                0,
                nonEmptyGroups[clampedInitialGroup].items.lastIndex
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Read while drawing, so pulling a status down never rebuilds it.
                .drawBehind {
                    val dragFraction = (verticalDragOffset.value / 720f).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = (1f - dragFraction * 0.65f).coerceIn(0.25f, 1f)))
                }
                .pointerInput(dismissThresholdPx, flingVelocityPx, reducedMotion) {
                    val touchSlop = viewConfiguration.touchSlop
                    val velocityTracker = VelocityTracker()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        velocityTracker.resetTracking()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var totalDx = 0f
                        var totalDy = 0f
                        var isDismissDrag = false
                        var dragY = 0f
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (isDismissDrag) {
                                    change.consume()
                                }
                                break
                            }
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y
                            if (!isDismissDrag) {
                                if (totalDy > touchSlop && totalDy > abs(totalDx) * 1.25f) {
                                    isDismissDrag = true
                                    dragY = verticalDragOffset.value
                                    scope.launch { verticalDragOffset.stop() }
                                } else if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                                    // Horizontal swipe owns the gesture (pager/tap zones)
                                    break
                                }
                            }
                            if (isDismissDrag) {
                                change.consume()
                                dragY = (dragY + delta.y).coerceAtLeast(0f)
                                val targetY = dragY
                                scope.launch { verticalDragOffset.snapTo(targetY) }
                            }
                        }
                        if (isDismissDrag) {
                            val velocityY = velocityTracker.calculateVelocity().y
                            val shouldDismiss = dragY >= dismissThresholdPx ||
                                (dragY > 0f && velocityY >= flingVelocityPx)
                            if (shouldDismiss) {
                                scope.launch {
                                    verticalDragOffset.settleGesture(
                                        targetValue = size.height.toFloat().coerceAtLeast(dismissThresholdPx * 2f),
                                        velocityPxPerSec = velocityY,
                                        reducedMotion = reducedMotion
                                    )
                                    onDismiss()
                                }
                            } else {
                                scope.launch {
                                    verticalDragOffset.settleGesture(
                                        targetValue = 0f,
                                        velocityPxPerSec = velocityY,
                                        reducedMotion = reducedMotion
                                    )
                                }
                            }
                        }
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val frac = (verticalDragOffset.value / 720f).coerceIn(0f, 1f)
                        translationY = verticalDragOffset.value
                        val scale = 1f - frac * 0.12f
                        scaleX = scale
                        scaleY = scale
                        if (frac > 0f) {
                            shape = RoundedCornerShape((frac * 24f).dp)
                            clip = true
                        }
                    }
                    .background(Color.Black)
            ) { page ->
                val group = nonEmptyGroups[page]
                val storyIndex = (storyIndices[group.senderJid] ?: 0).coerceIn(0, group.items.lastIndex)
                val isPageActive = pagerState.currentPage == page && !pagerState.isScrollInProgress

                val isPageVisible by remember(page) {
                    derivedStateOf {
                        pagerState.currentPage == page || pagerState.layoutInfo.visiblePagesInfo.any {
                            it.index == page && it.offset > -pagerState.layoutInfo.pageSize && it.offset < pagerState.layoutInfo.pageSize
                        }
                    }
                }

                StatusGroupPage(
                    playerPool = playerPool,
                    isPageVisible = isPageVisible,
                    group = group,
                    storyIndex = storyIndex,
                    isPageActive = isPageActive,
                    allowSingleGroupHorizontalSwipe = nonEmptyGroups.size == 1 && group.items.size > 1,
                    downloadingStatusIds = downloadingStatusIds,
                    failedStatusIds = failedStatusIds,
                    onRequestDownload = onRequestDownload,
                    onStatusViewed = onStatusViewed,
                    onAdvanceNext = {
                        if (storyIndex < group.items.lastIndex) {
                            storyIndices[group.senderJid] = storyIndex + 1
                        } else if (page < nonEmptyGroups.lastIndex) {
                            scope.launch {
                                pagerState.animateScrollToPage(page + 1)
                            }
                        } else {
                            onDismiss()
                        }
                    },
                    onStepPrevious = { resetCurrentProgress ->
                        if (storyIndex > 0) {
                            storyIndices[group.senderJid] = storyIndex - 1
                        } else if (page > 0) {
                            val prevGroup = nonEmptyGroups[page - 1]
                            storyIndices[prevGroup.senderJid] = prevGroup.items.lastIndex
                            scope.launch {
                                pagerState.animateScrollToPage(page - 1)
                            }
                        } else {
                            resetCurrentProgress()
                        }
                    },
                    onDismiss = onDismiss,
                    onSaveToGallery = onSaveToGallery,
                    onReply = onReply,
                    onSendReply = onSendReply,
                    onSendReaction = onSendReaction,
                    onAddStatus = onAddStatus,
                    viewersFor = viewersFor,
                    viewerIdentityFor = viewerIdentityFor,
                    onOpenSenderProfile = onOpenSenderProfile,
                    isSenderMuted = isSenderMuted,
                    onToggleMuteSender = onToggleMuteSender
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun StatusGroupPage(
    playerPool: PlayerPool<ExoPlayer>,
    isPageVisible: Boolean,
    group: StatusGroup,
    storyIndex: Int,
    isPageActive: Boolean,
    allowSingleGroupHorizontalSwipe: Boolean,
    downloadingStatusIds: Set<String>,
    failedStatusIds: Map<String, String>,
    onRequestDownload: (StatusEntity) -> Unit,
    onStatusViewed: (StatusEntity) -> Unit,
    onAdvanceNext: () -> Unit,
    onStepPrevious: (resetProgress: () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSaveToGallery: (StatusEntity) -> Unit,
    onReply: ((StatusEntity) -> Unit)?,
    onSendReply: ((StatusEntity, String) -> Unit)?,
    onSendReaction: ((StatusEntity, String) -> Unit)?,
    onAddStatus: (() -> Unit)?,
    viewersFor: ((String) -> kotlinx.coroutines.flow.Flow<List<StatusViewer>>)?,
    viewerIdentityFor: (StatusViewer) -> StatusViewerIdentity,
    onOpenSenderProfile: ((senderJid: String) -> Unit)? = null,
    isSenderMuted: (String) -> Boolean = { false },
    onToggleMuteSender: ((senderJid: String, currentlyMuted: Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val statuses = group.items
    val current = statuses[storyIndex.coerceIn(0, statuses.lastIndex)]
    // Moves every frame. Only the bar reads it, while drawing, so nothing else runs along.
    val progress = remember(current.id, storyIndex) { mutableFloatStateOf(0f) }
    var isPressed by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var isReplying by remember(current.id) { mutableStateOf(false) }
    var replyText by remember(current.id) { mutableStateOf("") }
    var liked by remember(current.id) { mutableStateOf(false) }

    var showViewers by remember(current.id) { mutableStateOf(false) }
    val viewers by remember(current.id, viewersFor, group.isOwn) {
        if (group.isOwn) viewersFor?.invoke(current.id) ?: kotlinx.coroutines.flow.flowOf(emptyList())
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val isPaused = !isPageActive || isPressed || showOverflow || isReplying || showViewers
    // #363: with auto-advance off, a status stays on screen until you tap or swipe.
    val autoAdvance by remember {
        com.wa.beastclient.domain.stealth.StealthMatrixManager.config
    }.collectAsStateWithLifecycle()
    val advanceWhenDone = autoAdvance.statusAutoAdvance

    val mediaFile = remember(current.id, current.localMediaPath) {
        current.localMediaPath?.takeIf { it.isNotBlank() }?.let { path ->
            File(path).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val isVideo = current.msgType.uppercase() == "VIDEO" || current.mimeType.startsWith("video/", ignoreCase = true)
    val isMediaStatus = isStatusMediaType(current.msgType, current.mimeType)
    val photoPath = mediaFile?.absolutePath?.takeIf { !isVideo }
    var bitmap by remember(photoPath) { mutableStateOf(photoPath?.let(StatusPhotos::cached)) }
    var photoUnreadable by remember(photoPath) { mutableStateOf(false) }
    LaunchedEffect(photoPath) {
        if (photoPath != null && bitmap == null) {
            bitmap = StatusPhotos.load(photoPath)
            photoUnreadable = bitmap == null
        }
    }
    // The next photo is decoded while this one is being watched, so a tap shows it at once.
    val nextPhotoPath = statuses.getOrNull(storyIndex + 1)
        ?.takeIf { !it.msgType.equals("VIDEO", ignoreCase = true) && !it.mimeType.startsWith("video/", ignoreCase = true) }
        ?.localMediaPath?.takeIf { it.isNotBlank() }
    LaunchedEffect(nextPhotoPath, isPageActive) {
        if (isPageActive && nextPhotoPath != null) StatusPhotos.load(nextPhotoPath)
    }
    val isDownloading = downloadingStatusIds.contains(current.id)
    val failedReason = failedStatusIds[current.id]
    val isMediaPending = isMediaStatus && (mediaFile == null || photoUnreadable)
    // On the phone already, just not decoded yet: a blurred preview for a moment, no spinner.
    val isPhotoDecoding = !isVideo && mediaFile != null && bitmap == null && !photoUnreadable
    // The small preview that came with the status, softly blurred, behind the spinner while the
    // status downloads (like WhatsApp). Read from the phone only.
    val viewerContext = LocalContext.current
    val pendingPreview by androidx.compose.runtime.produceState(
        initialValue = com.wa.beastclient.data.media.MediaThumbs.cachedBlurred(current.id),
        current.id,
        isMediaPending || isPhotoDecoding
    ) {
        value = if (!isMediaPending && !isPhotoDecoding) {
            null
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.wa.beastclient.data.media.MediaThumbs.loadBlurred(viewerContext, current.id)
            }
        }
    }

    var markedViewedLocally by remember(current.id) { mutableStateOf(current.isViewed) }
    LaunchedEffect(current.isViewed) {
        if (current.isViewed) {
            markedViewedLocally = true
        }
    }

    // #568: grey ring once watched. Local only; the "seen" receipt still waits for Mark as viewed.
    LaunchedEffect(current.id, isPageActive) {
        if (isPageActive) com.wa.beastclient.core.service.LocallySeenStatuses.markSeen(viewerContext, current.id)
    }

    LaunchedEffect(current.id, isPageActive, isMediaPending) {
        if (isPageActive && isMediaPending && !isDownloading && failedReason == null) {
            onRequestDownload(current)
        }
    }

    LaunchedEffect(current.id, storyIndex, isPaused, isVideo, isMediaPending, isPhotoDecoding) {
        if (isPaused || isVideo || isMediaPending || isPhotoDecoding) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (progress.floatValue < 1f) {
            val now = withFrameNanos { it }
            progress.floatValue = statusProgressAfter(progress.floatValue, now - last)
            last = now
        }
        if (advanceWhenDone) onAdvanceNext()
    }

    val statusScope = rememberCoroutineScope()
    val statusDensity = LocalDensity.current
    val statusSwipeThresholdPx = remember(statusDensity) { with(statusDensity) { 72.dp.toPx() } }
    val statusFlingVelocityPx = remember(statusDensity) {
        with(statusDensity) { GESTURE_FLING_VELOCITY_DP_PER_SEC.dp.toPx() }
    }
    val statusAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val statusReducedMotion = remember(statusAppearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, statusAppearance)
    }
    val singleGroupDragX = remember(current.id) { Animatable(0f) }

    val singleGroupSwipeModifier = if (allowSingleGroupHorizontalSwipe) {
        Modifier
            .graphicsLayer { translationX = singleGroupDragX.value }
            .pointerInput(current.id, storyIndex, statuses.size, statusReducedMotion) {
                val velocityTracker = VelocityTracker()
                var dragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragX = singleGroupDragX.value
                        velocityTracker.resetTracking()
                        statusScope.launch { singleGroupDragX.stop() }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        dragX += dragAmount
                        val target = dragX
                        statusScope.launch { singleGroupDragX.snapTo(target) }
                    },
                    onDragEnd = {
                        val velocityX = velocityTracker.calculateVelocity().x
                        if (dragX < -statusSwipeThresholdPx || (dragX < 0f && velocityX <= -statusFlingVelocityPx)) {
                            statusScope.launch { singleGroupDragX.snapTo(0f) }
                            onAdvanceNext()
                        } else if (dragX > statusSwipeThresholdPx || (dragX > 0f && velocityX >= statusFlingVelocityPx)) {
                            statusScope.launch { singleGroupDragX.snapTo(0f) }
                            onStepPrevious { progress.floatValue = 0f }
                        } else {
                            statusScope.launch {
                                singleGroupDragX.settleGesture(0f, velocityX, statusReducedMotion)
                            }
                        }
                    },
                    onDragCancel = {
                        statusScope.launch {
                            singleGroupDragX.settleGesture(0f, 0f, statusReducedMotion)
                        }
                    }
                )
            }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Story Media / Text Canvas + Tap & Hold Gestures
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(singleGroupSwipeModifier)
                .pointerInput(current.id, storyIndex, statuses.size) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            tryAwaitRelease()
                            isPressed = false
                        },
                        onTap = { offset ->
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            if (offset.x < width * 0.30f) {
                                onStepPrevious { progress.floatValue = 0f }
                            } else {
                                onAdvanceNext()
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (isVideo && mediaFile != null) {
                key(current.id) {
                    StatusVideoPlayer(
                        file = mediaFile,
                        playerPool = playerPool,
                        wantsPlayer = isPageVisible,
                        isPaused = isPaused,
                        onProgress = { progress.floatValue = it },
                        onEnded = { if (advanceWhenDone) onAdvanceNext() }
                    )
                }
            } else if (bitmap != null) {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = current.caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isMediaStatus) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(WuppFixedColors.Surface),
                    contentAlignment = Alignment.Center
                ) {
                    pendingPreview?.let { preview ->
                        Image(
                            bitmap = preview,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Keeps the spinner and its text readable on a bright picture.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f))
                        )
                    }
                    if (!isPhotoDecoding) Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 28.dp)
                    ) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                color = WuppFixedColors.Accent,
                                strokeWidth = 2.8.dp,
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = stringResource(R.string.status_loading_media),
                                color = Color(0xFFD0D6DA),
                                fontSize = WuppTextSize.Body,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                    .background(WuppFixedColors.Control)
                                    .clickable { onRequestDownload(current) }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = WuppFixedColors.Accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = failedReason ?: stringResource(R.string.status_tap_to_retry),
                                    color = Color.White,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1F384A)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = current.caption.ifBlank { appString(R.string.full_screen_status_viewer_status_update) },
                        color = Color.White,
                        fontSize = WuppTextSize.HeadlineLarge,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 28.dp)
                    )
                }
            }
        }

        // Top Segmented Progress Bars + Header
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                statuses.forEachIndexed { idx, _ ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(WuppRadius.XSmall))
                            .background(Color.White.copy(alpha = 0.34f))
                            .drawBehind {
                                val fraction = when {
                                    idx < storyIndex -> 1f
                                    idx == storyIndex -> progress.floatValue.coerceIn(0f, 1f)
                                    else -> 0f
                                }
                                val filled = size.width * fraction
                                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - filled else 0f
                                drawRect(Color.White, topLeft = Offset(left, 0f), size = Size(filled, size.height))
                            }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = appString(R.string.full_screen_status_viewer_back),
                        tint = Color.White
                    )
                }
                val senderTapEnabled = !group.isOwn && onOpenSenderProfile != null
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(WuppRadius.XLarge))
                        .then(
                            if (senderTapEnabled) {
                                Modifier.clickable { onOpenSenderProfile(current.senderJid) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactAvatar(
                        jid = current.senderJid,
                        avatarPath = group.senderAvatarPath,
                        isGroup = false,
                        size = 38.dp
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp)
                    ) {
                        val headerTitle = if (group.isOwn) {
                            stringResource(R.string.status_my_status)
                        } else {
                            group.senderName.ifBlank { current.senderName }
                        }
                        Text(
                            text = headerTitle,
                            color = Color.White,
                            fontSize = WuppTextSize.Title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatStatusRelativeTime(current.timestamp, LocalWuppUse24Hour.current),
                            color = Color(0xFFD0D6DA),
                            fontSize = WuppTextSize.Label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!group.isOwn) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(WuppRadius.XLarge))
                            .background(
                                if (markedViewedLocally) WuppFixedColors.Accent.copy(alpha = 0.22f)
                                else WuppFixedColors.Control.copy(alpha = 0.85f)
                            )
                            .clickable {
                                if (!markedViewedLocally) {
                                    markedViewedLocally = true
                                    onStatusViewed(current)
                                } else {
                                    Toast.makeText(context, appString(R.string.full_screen_status_viewer_already_marked_as_viewed), Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (markedViewedLocally) Icons.Rounded.DoneAll else Icons.Rounded.Visibility,
                            contentDescription = if (markedViewedLocally) appString(R.string.full_screen_status_viewer_viewed) else appString(R.string.ui_full_screen_status_viewer_mark_as_viewed),
                            tint = if (markedViewedLocally) WuppFixedColors.Accent else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (markedViewedLocally) appString(R.string.full_screen_status_viewer_viewed) else appString(R.string.full_screen_status_viewer_mark_viewed),
                            color = if (markedViewedLocally) WuppFixedColors.Accent else Color.White,
                            fontSize = WuppTextSize.Label,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = appString(R.string.full_screen_status_viewer_more),
                            tint = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false },
                        containerColor = Color(0xFF243137)
                    ) {
                        if (!group.isOwn && !markedViewedLocally) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_full_screen_status_viewer_mark_as_viewed), color = Color.White) },
                                onClick = {
                                    showOverflow = false
                                    markedViewedLocally = true
                                    onStatusViewed(current)
                                }
                            )
                        }
                        if (mediaFile != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_full_screen_media_viewer_save_to_gallery), color = Color.White) },
                                onClick = {
                                    showOverflow = false
                                    onSaveToGallery(current)
                                }
                            )
                        }
                        if (group.isOwn && onAddStatus != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.status_composer_title), color = Color.White) },
                                onClick = {
                                    showOverflow = false
                                    onDismiss()
                                    onAddStatus()
                                }
                            )
                        }
                        if (!group.isOwn && onReply != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ui_full_screen_status_viewer_open_chat), color = Color.White) },
                                onClick = {
                                    showOverflow = false
                                    onReply(current)
                                    onDismiss()
                                }
                            )
                        }
                        if (!group.isOwn && onToggleMuteSender != null) {
                            val senderMuted = isSenderMuted(group.senderJid)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (senderMuted) "Unmute statuses" else "Mute statuses",
                                        color = Color.White
                                    )
                                },
                                onClick = {
                                    showOverflow = false
                                    onToggleMuteSender(group.senderJid, senderMuted)
                                    if (!senderMuted) onDismiss()
                                }
                            )
                        }
                    }
                }
            }
            if (current.isRevoked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 52.dp, end = 16.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDeletedLabel(
                            deletedAtMs = current.revokedAt,
                            fallbackTimestampMs = current.timestamp,
                            includeSeconds = LocalWuppShowSeconds.current,
                            use24Hour = LocalWuppUse24Hour.current
                        ),
                        color = Color(0xFFFF6B6B),
                        fontSize = WuppTextSize.Caption,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(Color(0xD944181A), RoundedCornerShape(WuppRadius.Small))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Bottom Caption + Reply Pill (for contacts) or My Status Footer (for own status)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isMediaStatus && current.caption.isNotBlank()) {
                Text(
                    text = current.caption,
                    color = Color.White,
                    fontSize = WuppTextSize.BodyLarge,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (group.isOwn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (viewersFor != null) {
                        StatusViewersPill(count = viewers.size, onClick = { showViewers = true })
                        if (showViewers) {
                            StatusViewersSheet(
                                viewers = viewers,
                                identityFor = viewerIdentityFor,
                                onDismiss = { showViewers = false }
                            )
                        }
                    }
                    if (onAddStatus != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                .background(WuppFixedColors.Control.copy(alpha = 0.92f))
                                .clickable {
                                    onDismiss()
                                    onAddStatus()
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = WuppFixedColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.status_composer_title),
                                color = Color.White,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                if (isReplying) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // WhatsApp's quick reactions. Like WhatsApp, each one goes to the author as a
                        // reply to this status, so it shows in your chat with them.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            com.wa.beastclient.core.service.StatusReactions.QUICK.forEach { emoji ->
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (onSendReply != null) {
                                                onSendReply(current, emoji)
                                            } else {
                                                onReply?.invoke(current)
                                            }
                                            isReplying = false
                                            replyText = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = emoji, fontSize = WuppTextSize.Headline)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isReplying = false
                                    replyText = ""
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(WuppFixedColors.Control.copy(alpha = 0.92f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = appString(R.string.full_screen_status_viewer_cancel_reply),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            BasicTextField(
                                value = replyText,
                                onValueChange = { replyText = it },
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = WuppTextSize.BodyLarge
                                ),
                                cursorBrush = SolidColor(WuppFixedColors.Accent),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                    .background(WuppFixedColors.Control.copy(alpha = 0.92f))
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (replyText.isEmpty()) {
                                            Text(
                                                text = appString(R.string.full_screen_status_viewer_reply_to, group.senderName.ifBlank { appString(R.string.full_screen_status_viewer_status_lower) }),
                                                color = Color(0xFF8A979F),
                                                fontSize = WuppTextSize.BodyLarge
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )

                            IconButton(
                                onClick = {
                                    if (replyText.isNotBlank()) {
                                        val textToSend = replyText.trim()
                                        if (onSendReply != null) {
                                            onSendReply(current, textToSend)
                                        } else {
                                            onReply?.invoke(current)
                                        }
                                        isReplying = false
                                        replyText = ""
                                    }
                                },
                                enabled = replyText.isNotBlank(),
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (replyText.isNotBlank()) WuppFixedColors.Accent
                                        else WuppFixedColors.Control.copy(alpha = 0.7f)
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = appString(R.string.full_screen_status_viewer_send_status_reply),
                                    tint = if (replyText.isNotBlank()) WuppFixedColors.OnAccent else Color(0xFF8A979F),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(WuppRadius.XXLarge))
                                .background(WuppFixedColors.Control.copy(alpha = 0.92f))
                                .clickable {
                                    isReplying = true
                                }
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = stringResource(R.string.ui_full_screen_media_viewer_reply),
                                color = Color(0xFFD0D6DA),
                                fontSize = WuppTextSize.BodyLarge
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(WuppFixedColors.Control.copy(alpha = 0.92f))
                                .clickable {
                                    // WhatsApp's status like: a green heart only the author sees.
                                    // Tapping again takes it back.
                                    liked = !liked
                                    val emoji = if (liked) com.wa.beastclient.core.service.StatusReactions.LIKE else ""
                                    onSendReaction?.invoke(current, emoji)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = appString(R.string.full_screen_status_viewer_like_status),
                                tint = if (liked) WuppFixedColors.Accent else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** How long a photo or text status stays before the next one. */
private const val STATUS_PHOTO_NANOS = 5_500_000_000L

/** A gap between two frames longer than this means the app was away, not that you were watching. */
private const val STATUS_LONGEST_FRAME_NANOS = 100_000_000L

/** Where the bar is [elapsedNanos] after the last frame. Time spent in another app doesn't count. */
internal fun statusProgressAfter(progress: Float, elapsedNanos: Long): Float =
    (progress + elapsedNanos.coerceIn(0L, STATUS_LONGEST_FRAME_NANOS).toFloat() / STATUS_PHOTO_NANOS).coerceIn(0f, 1f)

/** The last few status photos, decoded off the main thread. */
internal object StatusPhotos {
    private val photos = android.util.LruCache<String, ImageBitmap>(3)

    fun cached(path: String): ImageBitmap? = photos.get(path)

    /** The photo at [path], or null if it can't be read. */
    suspend fun load(path: String): ImageBitmap? = cached(path) ?: withContext(Dispatchers.IO) {
        runCatching {
            decodeBoundedBitmap(path)?.also { it.prepareToDraw() }?.asImageBitmap()
        }.getOrNull()?.also { photos.put(path, it) }
    }

    fun clear() = photos.evictAll()
}

@OptIn(UnstableApi::class)
@Composable
private fun StatusVideoPlayer(
    file: File,
    playerPool: PlayerPool<ExoPlayer>,
    wantsPlayer: Boolean,
    isPaused: Boolean,
    onProgress: (Float) -> Unit,
    onEnded: () -> Unit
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
                pooled.playWhenReady = false
                pooled.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                pooled.prepare()
            }
        )
    } else {
        null
    }
    AspectFitVideoSurface(player = player, still = still, modifier = Modifier.fillMaxSize())
    if (player == null) return

    val latestPaused by rememberUpdatedState(isPaused)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestOnProgress by rememberUpdatedState(onProgress)
    LaunchedEffect(player, isPaused) {
        if (isPaused) player.pause() else player.play()
    }
    PauseInBackground(player)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (!latestPaused) player.play() }
    KeepScreenOnWhilePlaying(player)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) latestOnEnded()
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player, isPaused) {
        while (!isPaused) {
            withFrameNanos { }
            val total = player.duration
            if (total > 0L) {
                latestOnProgress((player.currentPosition.coerceAtLeast(0L).toFloat() / total).coerceIn(0f, 1f))
            }
        }
    }
}

private fun formatStatusRelativeTime(
    epochMs: Long,
    use24Hour: Boolean = com.wa.beastclient.domain.stealth.StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val diffMin = ((System.currentTimeMillis() - epochMs) / 60_000L).coerceAtLeast(0L)
    val timePat = if (use24Hour) "HH:mm" else "h:mm a"
    return when {
        diffMin < 1L -> appString(R.string.full_screen_status_viewer_just_now)
        diffMin == 1L -> appString(R.string.full_screen_status_viewer_1_minute_ago)
        diffMin < 60L -> appString(R.string.full_screen_status_viewer_minutes_ago, diffMin)
        diffMin < 24 * 60L -> appString(R.string.full_screen_status_viewer_today) + SimpleDateFormat(timePat, Locale.getDefault()).format(Date(epochMs))
        else -> SimpleDateFormat("MMM d, $timePat", Locale.getDefault()).format(Date(epochMs))
    }
}
