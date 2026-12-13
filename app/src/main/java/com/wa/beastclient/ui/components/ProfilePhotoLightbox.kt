package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

@Composable
fun ProfilePhotoLightbox(
    jid: String,
    title: String,
    avatarPath: String?,
    onDismiss: () -> Unit,
    onRequestFullAvatar: (() -> Unit)? = null,
    onSaveAvatar: (() -> Unit)? = null
) {
    // Bounds-only decode off the main thread, tagged with the path it was read for. produceState
    // keeps its old value when the key changes, so a result for another path counts as "pending".
    val probe by produceState<Pair<String?, Pair<Int, Int>>?>(initialValue = null, avatarPath) {
        value = avatarPath to withContext(Dispatchers.IO) {
            val f = avatarPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            if (f == null) {
                0 to 0
            } else {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching { BitmapFactory.decodeFile(f.absolutePath, opts) }
                if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else 0 to 0
            }
        }
    }
    val bounds = probe?.takeIf { it.first == avatarPath }?.second
    val boundsLoaded = bounds != null
    val hasImage = (bounds?.first ?: 0) > 0 && (bounds?.second ?: 0) > 0
    val isLowResPreview = !hasImage || (bounds!!.first <= 160 && bounds.second <= 160)
    // Ask for the HD photo at most once per open, so a new file path can never trigger a repeat fetch.
    var fullAvatarRequested by remember(jid) { mutableStateOf(false) }
    LaunchedEffect(jid, avatarPath, boundsLoaded) {
        if (boundsLoaded && isLowResPreview && !fullAvatarRequested && onRequestFullAvatar != null) {
            fullAvatarRequested = true
            onRequestFullAvatar()
        }
    }

    // Path currently on screen. It only switches once the new file is known to be readable, and the
    // previous image stays as the placeholder while the new one loads, so low-res to HD never flashes black.
    var shownPath by remember { mutableStateOf<String?>(null) }
    var previousShownPath by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(avatarPath, boundsLoaded, hasImage) {
        if (!boundsLoaded) return@LaunchedEffect
        val next = if (hasImage) avatarPath else null
        if (next != shownPath) {
            previousShownPath = shownPath
            shownPath = next
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zoomState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f))
    val imageState = rememberZoomableImageState(zoomState)
    LaunchedEffect(shownPath) { zoomState.resetZoom(snap()) }
    val zoomFraction = zoomState.zoomFraction ?: 0f
    val isZoomed = zoomFraction > 0.01f

    val headerTitle = when {
        jid.endsWith("@g.us") -> appString(R.string.profile_photo_lightbox_group_icon)
        jid.endsWith("@newsletter") -> title.ifBlank { appString(R.string.profile_photo_lightbox_channel_icon) }
        else -> title.ifBlank { jid.substringBefore("@") }
    }

    val darkOrbBg = Color(0xFF14171A)
    val darkOrbBorder = Color.White.copy(alpha = 0.08f)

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
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val path = shownPath
                if (path != null) {
                    val request = remember(path, previousShownPath) {
                        ImageRequest.Builder(context)
                            .data(File(path))
                            .memoryCacheKey(path)
                            .placeholderMemoryCacheKey(previousShownPath)
                            .build()
                    }
                    ZoomableAsyncImage(
                        model = request,
                        contentDescription = headerTitle,
                        state = imageState,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (probe == null) {
                    // Black only on the very first read, so the "no photo" placeholder never flashes in.
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF12161B))
                                .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (jid.endsWith("@g.us")) Icons.Rounded.Group else Icons.Rounded.Person,
                                contentDescription = null,
                                tint = Color(0xFF8C969E),
                                modifier = Modifier.size(68.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.ui_profile_photo_lightbox_no_profile_photo),
                            color = Color(0xFF8C969E),
                            fontSize = WuppTextSize.Body
                        )
                    }
                }
            }

            // Floating Top Scrim + Circular Dark Back Chevron & Save Orb
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val backInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .expressivePressScale(backInteraction, pressedScale = 0.88f)
                        .clip(CircleShape)
                        .background(darkOrbBg)
                        .border(0.6.dp, darkOrbBorder, CircleShape)
                        .clickable(
                            interactionSource = backInteraction,
                            indication = null,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = appString(R.string.full_screen_status_viewer_back),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        color = Color.White,
                        fontSize = WuppTextSize.TitleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (jid.endsWith("@g.us") && title.isNotBlank()) {
                        Text(
                            text = title,
                            color = Color(0xFFB1B8BE),
                            fontSize = WuppTextSize.Label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (shownPath != null && onSaveAvatar != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    val saveInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .expressivePressScale(saveInteraction, pressedScale = 0.88f)
                            .clip(CircleShape)
                            .background(darkOrbBg)
                            .border(0.65.dp, darkOrbBorder, CircleShape)
                            .clickable(
                                interactionSource = saveInteraction,
                                indication = null,
                                onClick = onSaveAvatar
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = appString(R.string.profile_photo_lightbox_save_photo),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Bottom Zoom Reset Pill (shown when pinched or double-tapped)
            AnimatedVisibility(
                visible = isZoomed && shownPath != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 26.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(darkOrbBg)
                        .border(0.65.dp, darkOrbBorder, CircleShape)
                        .clickable { scope.launch { zoomState.resetZoom() } }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = appString(R.string.profile_photo_lightbox_scale_tap_to_reset, String.format(Locale.US, "%.1f", zoomState.contentTransformation.scaleMetadata.userZoom)),
                        color = Color.White,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Bottom Loading HD Photo Pill
            if (isLowResPreview && shownPath != null && onRequestFullAvatar != null && !isZoomed) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 26.dp)
                        .clip(CircleShape)
                        .background(darkOrbBg)
                        .border(0.65.dp, darkOrbBorder, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    LoadingIndicator(
                        modifier = Modifier.size(16.dp),
                        color = WuppFixedColors.Accent
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ui_profile_photo_lightbox_loading_hd_photo),
                        color = Color.White,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
