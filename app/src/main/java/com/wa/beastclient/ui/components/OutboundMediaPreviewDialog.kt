package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CropRotate
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.wa.beastclient.R
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.ui.motion.WuppMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

data class StagedOutboundMedia(
    val file: File,
    val mimeType: String,
    val isVideo: Boolean,
    val durationSec: Int,
    val fileSize: Long
)

/**
 * Full-screen AMOLED media pre-send editor:
 * - Left circular X close button; right uniform circular toolbar (Download, HD, Crop/Rotate, Stickers, Aa, Pen)
 * - Clean centered overlay status text when toggling View Once or HD quality
 * - Subtle floating Filters pill above the caption bar for photos
 * - Bottom dark caption capsule with integrated crisp-white (1) View-Once toggle on the right
 * - Recipient pill bottom-left + circular green Send FAB bottom-right
 */
@Composable
fun OutboundMediaPreviewDialog(
    stagedItems: List<StagedOutboundMedia>,
    recipientLabel: String,
    initialCaption: String,
    initialQualityMode: OutboundQualityMode,
    onDismiss: () -> Unit,
    onSendBatch: (items: List<Pair<StagedOutboundMedia, String>>, qualityMode: OutboundQualityMode, isViewOnce: Boolean) -> Unit,
    /** Opens the camera again to add more photos or videos; they come back as new [stagedItems]. */
    onAddMore: (() -> Unit)? = null,
    /** Shows the view-once button. Off for a status, which can't be view once. */
    allowViewOnce: Boolean = true,
    /** Shows a spinner while the caller sends and keeps the dialog open, like a status post. */
    isSending: Boolean = false
) {
    if (stagedItems.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRendering by remember { mutableStateOf(false) }

    val activeItems = remember { stagedItems.toMutableStateList() }
    var selectedIndex by remember { mutableIntStateOf(0) }
    // Items added later (the add-more button) join the ones already here, keeping their
    // captions and edits, and the first new one is shown.
    val seenPaths = remember { stagedItems.map { it.file.absolutePath }.toMutableSet() }
    LaunchedEffect(stagedItems) {
        val added = stagedItems.filter { seenPaths.add(it.file.absolutePath) }
        if (added.isNotEmpty()) {
            activeItems.addAll(added)
            selectedIndex = activeItems.size - added.size
        }
    }
    val safeIndex = selectedIndex.coerceIn(0, (activeItems.size - 1).coerceAtLeast(0))
    val staged = activeItems.getOrElse(safeIndex) { stagedItems.first() }
    val captionsByPath = remember {
        mutableStateMapOf<String, String>().apply {
            if (stagedItems.isNotEmpty() && initialCaption.isNotBlank()) {
                put(stagedItems.first().file.absolutePath, initialCaption)
            }
        }
    }
    val caption = captionsByPath[staged.file.absolutePath].orEmpty()
    var isViewOnce by remember { mutableStateOf(false) }
    var qualityMode by remember {
        mutableStateOf(
            if (staged.isVideo && initialQualityMode == OutboundQualityMode.ORIGINAL) {
                OutboundQualityMode.HD
            } else {
                initialQualityMode
            }
        )
    }

    // Transient centered status notice (e.g. "Media set to view once", "HD quality enabled")
    var statusNoticeText by remember(staged.file.absolutePath) { mutableStateOf<String?>(null) }
    var statusNoticeSeq by remember(staged.file.absolutePath) { mutableIntStateOf(0) }
    LaunchedEffect(statusNoticeSeq) {
        if (statusNoticeSeq > 0) {
            delay(2_200L)
            statusNoticeText = null
        }
    }
    val showStatusNotice: (String) -> Unit = { msg ->
        statusNoticeText = msg
        statusNoticeSeq += 1
    }

    // Photo Editing States
    var rotationAngle by remember(staged.file.absolutePath) { mutableIntStateOf(0) }
    var activeFilter by remember(staged.file.absolutePath) { mutableStateOf(PhotoFilterPreset.NORMAL) }
    var isPenActive by remember(staged.file.absolutePath) { mutableStateOf(false) }
    var activeColor by remember(staged.file.absolutePath) { mutableStateOf(EDITOR_PALETTE_COLORS.first()) }
    val strokes = remember(staged.file.absolutePath) { mutableStateListOf<DoodleStroke>() }
    val textOverlays = remember(staged.file.absolutePath) { mutableStateListOf<TextOverlayItem>() }
    val stickerOverlays = remember(staged.file.absolutePath) { mutableStateListOf<StickerOverlayItem>() }
    val undoStack = remember(staged.file.absolutePath) { mutableStateListOf<UndoAction>() }

    var showFilterBar by remember(staged.file.absolutePath) { mutableStateOf(false) }
    var showTextInputDialog by remember(staged.file.absolutePath) { mutableStateOf(false) }
    var showEmojiSheet by remember(staged.file.absolutePath) { mutableStateOf(false) }

    // Shrunk for the screen and decoded off the main thread: a 200 MP photo at full size crashed
    // Android's drawing ("trying to draw too large bitmap"). Sending still uses the original file.
    val previewBitmapState = produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        staged.file.absolutePath,
        staged.isVideo
    ) {
        value = if (!staged.isVideo) {
            withContext(Dispatchers.IO) {
                runCatching { decodeBoundedBitmap(staged.file.absolutePath)?.asImageBitmap() }.getOrNull()
            }
        } else {
            null
        }
    }
    val previewBitmap = previewBitmapState.value

    val player = remember(staged.file.absolutePath, staged.isVideo) {
        if (staged.isVideo) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.fromFile(staged.file)))
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
                playWhenReady = true
            }
        } else {
            null
        }
    }
    var isPlaying by remember(player) { mutableStateOf(true) }

    DisposableEffect(player) {
        if (player != null) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }
            }
            player.addListener(listener)
            onDispose {
                player.removeListener(listener)
                player.release()
            }
        } else {
            onDispose { }
        }
    }

    val hasPhotoEdits = !staged.isVideo && (
        rotationAngle % 360 != 0 ||
            activeFilter != PhotoFilterPreset.NORMAL ||
            strokes.isNotEmpty() ||
            textOverlays.isNotEmpty() ||
            stickerOverlays.isNotEmpty()
        )

    val handleSendAction: () -> Unit = {
        if (!isRendering && activeItems.isNotEmpty()) {
            if (hasPhotoEdits) {
                isRendering = true
                scope.launch {
                    val editedFile = runCatching {
                        renderEditedPhotoToFile(
                            context = context,
                            sourceFile = staged.file,
                            rotationAngle = rotationAngle,
                            filter = activeFilter,
                            strokes = strokes.toList(),
                            textOverlays = textOverlays.toList(),
                            stickerOverlays = stickerOverlays.toList()
                        )
                    }.getOrDefault(staged.file)
                    isRendering = false
                    val payload = activeItems.mapIndexed { idx, item ->
                        val itemCaption = captionsByPath[item.file.absolutePath].orEmpty().trim()
                        val finalItem = if (idx == safeIndex && editedFile != item.file) {
                            item.copy(file = editedFile, fileSize = editedFile.length())
                        } else {
                            item
                        }
                        finalItem to itemCaption
                    }
                    onSendBatch(payload, qualityMode, isViewOnce)
                }
            } else {
                val payload = activeItems.map { item ->
                    item to captionsByPath[item.file.absolutePath].orEmpty().trim()
                }
                onSendBatch(payload, qualityMode, isViewOnce)
            }
        }
    }

    val handleSaveCopy: () -> Unit = {
        if (!isRendering) {
            scope.launch {
                val targetFile = if (hasPhotoEdits) {
                    isRendering = true
                    val rendered = runCatching {
                        renderEditedPhotoToFile(
                            context = context,
                            sourceFile = staged.file,
                            rotationAngle = rotationAngle,
                            filter = activeFilter,
                            strokes = strokes.toList(),
                            textOverlays = textOverlays.toList(),
                            stickerOverlays = stickerOverlays.toList()
                        )
                    }.getOrDefault(staged.file)
                    isRendering = false
                    rendered
                } else {
                    staged.file
                }
                val saved = saveStagedPreviewToGallery(context, targetFile, staged.mimeType, staged.isVideo)
                showStatusNotice(if (saved) appString(R.string.outbound_media_preview_saved_to_gallery) else appString(R.string.outbound_media_preview_could_not_save_copy))
            }
        }
    }

    // #348: crop happens in its own step. Any drawing, text or filter is baked in first, and the
    // cropped copy replaces this item (its caption moves with it).
    var cropSourceFile by remember { mutableStateOf<File?>(null) }
    val openCropEditor: () -> Unit = {
        if (!isRendering && !staged.isVideo) {
            scope.launch {
                val source = if (hasPhotoEdits) {
                    isRendering = true
                    val rendered = runCatching {
                        renderEditedPhotoToFile(
                            context = context,
                            sourceFile = staged.file,
                            rotationAngle = rotationAngle,
                            filter = activeFilter,
                            strokes = strokes.toList(),
                            textOverlays = textOverlays.toList(),
                            stickerOverlays = stickerOverlays.toList()
                        )
                    }.getOrDefault(staged.file)
                    isRendering = false
                    rendered
                } else {
                    staged.file
                }
                cropSourceFile = source
            }
        }
    }
    cropSourceFile?.let { source ->
        PhotoCropDialog(
            sourceFile = source,
            onCancel = { cropSourceFile = null },
            onDone = { cropped ->
                cropSourceFile = null
                val idx = safeIndex
                val current = activeItems.getOrNull(idx)
                if (current != null) {
                    val movedCaption = captionsByPath.remove(current.file.absolutePath)
                    activeItems[idx] = current.copy(file = cropped, mimeType = "image/jpeg", fileSize = cropped.length())
                    if (movedCaption != null) captionsByPath[cropped.absolutePath] = movedCaption
                }
            }
        )
    }

    // WhatsApp's preview: flat dark discs with no outline.
    val darkOrbBg = WuppFixedColors.PreviewButton
    val darkOrbBorder = Color.Transparent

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
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // 1. Center Stage (Video Player or Interactive Photo Canvas)
            if (staged.isVideo && player != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 62.dp, bottom = 122.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (player.isPlaying) player.pause() else player.play()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AspectFitVideoSurface(
                        player = player,
                        modifier = Modifier.fillMaxSize()
                    )
                    AnimatedVisibility(
                        visible = !isPlaying,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Color(0xB8101419))
                                .border(0.75.dp, Color.White.copy(alpha = 0.20f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = appString(R.string.outbound_media_preview_play_preview),
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
            } else if (staged.mimeType.equals("image/gif", ignoreCase = true) && !hasPhotoEdits && !isPenActive) {
                // Moves as it will in the chat. Drawing on it or turning it makes it a photo.
                AsyncImage(
                    model = staged.file,
                    contentDescription = "GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (previewBitmap != null) {
                PhotoEditorCanvas(
                    bitmap = previewBitmap,
                    rotationAngle = rotationAngle,
                    filter = activeFilter,
                    isPenActive = isPenActive,
                    activeColor = activeColor,
                    strokes = strokes,
                    onAddStroke = { stroke ->
                        strokes.add(stroke)
                        undoStack.add(UndoAction.AddStroke(stroke))
                    },
                    textOverlays = textOverlays,
                    onUpdateTextPosition = { item, x, y ->
                        item.normX = x
                        item.normY = y
                    },
                    onDeleteText = { item ->
                        textOverlays.remove(item)
                        undoStack.removeAll { it is UndoAction.AddText && it.item.id == item.id }
                    },
                    stickerOverlays = stickerOverlays,
                    onUpdateStickerPosition = { item, x, y ->
                        item.normX = x
                        item.normY = y
                    },
                    onDeleteSticker = { item ->
                        stickerOverlays.remove(item)
                        undoStack.removeAll { it is UndoAction.AddSticker && it.item.id == item.id }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 62.dp, bottom = 122.dp)
                )
            }

            // 2. Vertical Floating Color Palette (When Pen mode is active)
            if (isPenActive && !staged.isVideo) {
                PhotoEditorColorPalette(
                    selectedColor = activeColor,
                    onColorSelected = { activeColor = it },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp)
                )
            }

            // 3. Subtle Floating Filters Pill / Filter Bar above caption capsule (for photos)
            if (!staged.isVideo) {
                if (showFilterBar) {
                    PhotoEditorFilterBar(
                        selectedFilter = activeFilter,
                        onFilterSelected = { activeFilter = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 132.dp)
                    )
                } else {
                    val filterInteraction = remember { MutableInteractionSource() }
                    val filterActive = activeFilter != PhotoFilterPreset.NORMAL
                    // Like WhatsApp: a small up arrow over a flat dark pill. Tapping either, or
                    // swiping up on them, opens the filters.
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 140.dp)
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    if (dragAmount < -6f) {
                                        change.consume()
                                        showFilterBar = true
                                    }
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .size(28.dp)
                                .clickable(
                                    interactionSource = filterInteraction,
                                    indication = null
                                ) { showFilterBar = true }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .expressivePressScale(filterInteraction, pressedScale = 0.94f)
                                .clip(CircleShape)
                                .background(WuppFixedColors.PreviewButton)
                                .clickable(
                                    interactionSource = filterInteraction,
                                    indication = null
                                ) { showFilterBar = true }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = appString(R.string.outbound_media_preview_filters),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (filterActive) appString(R.string.outbound_media_preview_filter, activeFilter.label) else appString(R.string.outbound_media_preview_filters),
                                color = Color.White,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 4. Clean Centered Overlay Notice ("Media set to view once", "HD quality enabled")
            AnimatedVisibility(
                visible = statusNoticeText != null,
                enter = fadeIn(WuppMotion.fade(WuppMotion.MEDIUM_MS)),
                exit = fadeOut(WuppMotion.fade(WuppMotion.exitMs(WuppMotion.MEDIUM_MS))),
                modifier = Modifier.align(Alignment.Center)
            ) {
                statusNoticeText?.let { notice ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = notice,
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = WuppTextSize.Body,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f
                                )
                            )
                        )
                    }
                }
            }

            // 5. Top Action Toolbar: Left X + Right 6 Uniform Circular Orbs (Download, HD, Rotate, Stickers, Aa, Pen)
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.80f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PreviewGlassOrbButton(
                    onClick = onDismiss,
                    bgColor = darkOrbBg,
                    borderColor = darkOrbBorder
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = appString(R.string.common_close),
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // Undo button (only appears when there are photo edits)
                    if (!staged.isVideo && undoStack.isNotEmpty()) {
                        PreviewGlassOrbButton(
                            onClick = {
                                val lastAction = undoStack.removeLastOrNull()
                                if (lastAction != null) {
                                    applyUndoAction(lastAction, strokes, textOverlays, stickerOverlays)
                                }
                            },
                            bgColor = darkOrbBg,
                            borderColor = darkOrbBorder
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = appString(R.string.ui_sticker_studio_undo),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Download / Save copy button (matches ↓ icon in top toolbar)
                    PreviewGlassOrbButton(
                        onClick = handleSaveCopy,
                        bgColor = darkOrbBg,
                        borderColor = darkOrbBorder
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = appString(R.string.outbound_media_preview_save_copy),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Monochrome Boxed HD / RAW / SD Quality Orb
                    val isHdActive = qualityMode != OutboundQualityMode.STANDARD
                    val qualityBadgeLabel = when {
                        staged.isVideo -> "HD"
                        qualityMode == OutboundQualityMode.ORIGINAL -> "RAW"
                        else -> "HD"
                    }
                    // Off, WhatsApp greys the HD mark and darkens its disc.
                    val hdColor = if (isHdActive) Color.White else Color.White.copy(alpha = 0.40f)
                    PreviewGlassOrbButton(
                        onClick = {
                            if (!staged.isVideo) {
                                qualityMode = when (qualityMode) {
                                    OutboundQualityMode.STANDARD -> OutboundQualityMode.HD
                                    OutboundQualityMode.HD -> if (isViewOnce) OutboundQualityMode.STANDARD else OutboundQualityMode.ORIGINAL
                                    OutboundQualityMode.ORIGINAL,
                                    OutboundQualityMode.STICKER,
                                    OutboundQualityMode.GIF -> OutboundQualityMode.STANDARD
                                }
                                showStatusNotice(
                                    when (qualityMode) {
                                        OutboundQualityMode.HD -> appString(R.string.outbound_media_preview_photo_set_to_hd_quality)
                                        OutboundQualityMode.ORIGINAL -> appString(R.string.outbound_media_preview_photo_set_to_original_quality)
                                        else -> appString(R.string.outbound_media_preview_photo_set_to_standard_quality)
                                    }
                                )
                            }
                        },
                        enabled = !staged.isVideo,
                        bgColor = if (isHdActive) darkOrbBg else WuppFixedColors.PreviewButtonOff,
                        borderColor = darkOrbBorder
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(WuppRadius.XSmall))
                                .border(
                                    width = 1.25.dp,
                                    color = hdColor,
                                    shape = RoundedCornerShape(WuppRadius.XSmall)
                                )
                                .padding(horizontal = 3.5.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = qualityBadgeLabel,
                                color = hdColor,
                                fontSize = if (qualityBadgeLabel.length > 2) 8.sp else 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.2).sp
                            )
                        }
                    }

                    if (!staged.isVideo) {
                        // Crop / Rotate 90°
                        val isRotated = rotationAngle % 360 != 0
                        PreviewGlassOrbButton(
                            onClick = openCropEditor,
                            bgColor = darkOrbBg,
                            borderColor = if (isRotated) Color.White.copy(alpha = 0.28f) else darkOrbBorder
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CropRotate,
                                contentDescription = appString(R.string.outbound_media_preview_crop_and_rotate),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // Stickers / Emoji Tool
                        val hasStickers = stickerOverlays.isNotEmpty()
                        PreviewGlassOrbButton(
                            onClick = { showEmojiSheet = true },
                            bgColor = darkOrbBg,
                            borderColor = if (hasStickers) Color.White.copy(alpha = 0.28f) else darkOrbBorder
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EmojiEmotions,
                                contentDescription = appString(R.string.chat_sticker_panel_title),
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        // Text Overlay Tool (Aa)
                        val hasText = textOverlays.isNotEmpty()
                        PreviewGlassOrbButton(
                            onClick = { showTextInputDialog = true },
                            bgColor = darkOrbBg,
                            borderColor = if (hasText) Color.White.copy(alpha = 0.28f) else darkOrbBorder
                        ) {
                            Text(
                                text = stringResource(R.string.ui_outbound_media_preview_aa),
                                color = Color.White,
                                fontSize = WuppTextSize.Title,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.3).sp
                            )
                        }

                        // Pen / Doodle Drawing Tool
                        PreviewGlassOrbButton(
                            onClick = {
                                isPenActive = !isPenActive
                                if (isPenActive) showFilterBar = false
                            },
                            bgColor = if (isPenActive) Color.White else darkOrbBg,
                            borderColor = if (isPenActive) Color.White else darkOrbBorder
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = appString(R.string.outbound_media_preview_draw),
                                tint = if (isPenActive) Color.Black else Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // 6. Bottom 2-Row Controls:
            //    Row 1: Full-width dark AMOLED caption capsule with crisp white (1) View-Once button inside right edge
            //    Row 2: Subtle dark recipient pill on left + circular green Send button on right
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))
                        )
                    )
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Row 1: Caption capsule + integrated (1) View Once button
                Row(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp, max = 112.dp)
                        .clip(RoundedCornerShape(WuppRadius.Sheet))
                        .background(WuppFixedColors.PreviewCaption)
                        .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = if (onAddMore != null) stringResource(R.string.chat_media_add_more) else null,
                        tint = Color.White.copy(alpha = if (onAddMore != null) 1f else 0.42f),
                        modifier = Modifier
                            .then(
                                if (onAddMore != null) {
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable(onClick = onAddMore)
                                        .padding(4.dp)
                                } else Modifier
                            )
                            .size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (caption.isEmpty()) {
                            Text(
                                text = stringResource(R.string.chat_media_add_caption),
                                color = Color.White,
                                fontSize = WuppTextSize.Title
                            )
                        }
                        BasicTextField(
                            value = caption,
                            onValueChange = { captionsByPath[staged.file.absolutePath] = it },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = WuppTextSize.Title,
                                lineHeight = 20.sp
                            ),
                            cursorBrush = SolidColor(WuppFixedColors.Accent),
                            maxLines = 4,
                            // #570: the keyboard's action key sends, and so does Enter on a
                            // watch or hardware keyboard (Shift+Enter still adds a line).
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                                imeAction = androidx.compose.ui.text.input.ImeAction.Send
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSend = { handleSendAction() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onPreviewKeyEvent { event ->
                                    if (isHardwareEnterToSend(event)) {
                                        handleSendAction()
                                        true
                                    } else {
                                        false
                                    }
                                }
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))

                    // Integrated View-Once (1) button inside right end of caption capsule
                    if (allowViewOnce) {
                        val voInteraction = remember { MutableInteractionSource() }
                        val voBg by animateColorAsState(
                            targetValue = if (isViewOnce) Color.White else Color.Transparent,
                            animationSpec = WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS),
                            label = "view_once_bg"
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .expressivePressScale(voInteraction, pressedScale = 0.88f)
                                .clip(CircleShape)
                                .background(voBg)
                                .clickable(
                                    interactionSource = voInteraction,
                                    indication = null
                                ) {
                                    isViewOnce = !isViewOnce
                                    if (isViewOnce && qualityMode == OutboundQualityMode.ORIGINAL) {
                                        qualityMode = OutboundQualityMode.HD
                                    }
                                    showStatusNotice(
                                        if (isViewOnce) appString(R.string.outbound_media_preview_media_set_to_view_once) else appString(R.string.outbound_media_preview_view_once_turned_off)
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isViewOnce) {
                                Text(
                                    text = "1",
                                    color = Color(0xFF0A0D10),
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_view_once),
                                    contentDescription = com.wa.beastclient.core.i18n.appString(R.string.chat_view_once, ""),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                if (activeItems.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        itemsIndexed(activeItems, key = { idx, item -> "${item.file.absolutePath}_$idx" }) { idx, item ->
                            val isSelected = idx == safeIndex
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(WuppRadius.Medium))
                                    .border(
                                        width = if (isSelected) 2.dp else 0.75.dp,
                                        color = if (isSelected) WuppFixedColors.Accent else Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(WuppRadius.Medium)
                                    )
                                    .clickable { selectedIndex = idx }
                            ) {
                                AsyncImage(
                                    model = item.file,
                                    contentDescription = appString(R.string.outbound_media_preview_selected_media, idx + 1),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isSelected && activeItems.size > 1) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .clickable {
                                                activeItems.removeAt(idx)
                                                selectedIndex = selectedIndex.coerceIn(0, (activeItems.size - 1).coerceAtLeast(0))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = appString(R.string.outbound_media_preview_remove_item),
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Row 2: chat name (left) and Send (right) on a full-width dark bar, like WhatsApp.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WuppFixedColors.PreviewBar)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (recipientLabel.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(WuppFixedColors.PreviewChip)
                                .padding(horizontal = 15.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = recipientLabel,
                                color = WuppFixedColors.PreviewChipText,
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    val sendInteraction = remember { MutableInteractionSource() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeItems.size > 1) {
                            Text(
                                text = appString(R.string.media_vault_items, activeItems.size),
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .expressivePressScale(sendInteraction, pressedScale = 0.90f)
                                .clip(CircleShape)
                                .background(WuppFixedColors.Accent)
                                .clickable(
                                    interactionSource = sendInteraction,
                                    indication = null
                                ) { handleSendAction() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = appString(R.string.chat_sticker_send),
                                tint = WuppFixedColors.PreviewBar,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // 7. Text Overlay Input Modal
            if (showTextInputDialog) {
                PhotoEditorTextInputDialog(
                    onDismiss = { showTextInputDialog = false },
                    onConfirm = { txt, col ->
                        val item = TextOverlayItem(text = txt, color = col, normX = 0.25f, normY = 0.45f)
                        textOverlays.add(item)
                        undoStack.add(UndoAction.AddText(item))
                        showTextInputDialog = false
                    }
                )
            }

            // 8. Sticker / Emoji Picker Sheet
            if (showEmojiSheet) {
                PhotoEditorEmojiSheet(
                    onDismiss = { showEmojiSheet = false },
                    onEmojiSelected = { emoji ->
                        val item = StickerOverlayItem(emoji = emoji, normX = 0.45f, normY = 0.45f)
                        stickerOverlays.add(item)
                        undoStack.add(UndoAction.AddSticker(item))
                    }
                )
            }

            // 9. Background Rendering Indicator
            if (isRendering || isSending) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.68f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = WuppFixedColors.Accent,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}

private suspend fun saveStagedPreviewToGallery(
    context: Context,
    file: File,
    mimeType: String,
    isVideo: Boolean
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val ext = file.extension.ifBlank { if (isVideo) "mp4" else "jpg" }
        val displayName = "WUPP_${System.currentTimeMillis()}.$ext"
        val resolvedMime = mimeType.ifBlank { if (isVideo) "video/mp4" else "image/jpeg" }
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (isVideo) "${Environment.DIRECTORY_MOVIES}/Wupp" else "${Environment.DIRECTORY_PICTURES}/Wupp"
                )
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return@runCatching false
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        } ?: return@runCatching false
        true
    }.getOrDefault(false)
}

@Composable
private fun PreviewGlassOrbButton(
    onClick: () -> Unit,
    bgColor: Color,
    borderColor: Color,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(41.dp)
            .expressivePressScale(interactionSource, pressedScale = 0.88f)
            .clip(CircleShape)
            .background(bgColor)
            .border(0.6.dp, borderColor, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Enter (not Shift+Enter) pressed on a hardware or watch keyboard (#570). */
internal fun isHardwareEnterToSend(event: androidx.compose.ui.input.key.KeyEvent): Boolean {
    val key = event.key
    return event.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
        (key == androidx.compose.ui.input.key.Key.Enter || key == androidx.compose.ui.input.key.Key.NumPadEnter) &&
        !event.isShiftPressed &&
        // Holding Enter repeats the key; send once.
        event.nativeKeyEvent.repeatCount == 0
}
