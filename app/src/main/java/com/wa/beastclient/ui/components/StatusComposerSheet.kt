package com.wa.beastclient.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.media.OutboundQualityMode
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.ui.camera.WuppCameraHost
import com.wa.beastclient.ui.camera.WuppCameraLauncher
import com.wa.beastclient.ui.camera.rememberWuppCameraLauncher
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StatusComposerMode {
    TEXT,
    MEDIA
}

/** Our own set of status backgrounds; the pencil button picks one at random, the palette cycles. */
private val STATUS_BG_PALETTE = listOf(
    0xFF1F384A, 0xFF1B5E20, 0xFF4A2545, 0xFF6B3A26, 0xFF283593, 0xFF263238, 0xFF8E24AA,
    0xFFC2185B, 0xFF00796B, 0xFFEF6C00, 0xFF5D4037, 0xFF3949AB, 0xFF558B2F, 0xFF00838F
).map { Color(it) }

/**
 * Fonts the T button cycles through. [protoValue] is the status font WhatsApp shows to the people
 * who see it; here we preview it with the closest built-in Android font (no bundled font files).
 */
private class StatusFont(val protoValue: Int, val family: FontFamily, val weight: FontWeight)

private val STATUS_FONTS = listOf(
    StatusFont(0, FontFamily.SansSerif, FontWeight.Normal), // SYSTEM
    StatusFont(6, FontFamily.SansSerif, FontWeight.Bold), // SYSTEM_BOLD
    StatusFont(2, FontFamily.Cursive, FontWeight.Normal), // FB_SCRIPT
    StatusFont(8, FontFamily.Serif, FontWeight.Bold), // CALISTOGA_REGULAR
    StatusFont(10, FontFamily.Monospace, FontWeight.Bold), // COURIERPRIME_BOLD
    StatusFont(9, FontFamily.SansSerif, FontWeight.ExtraBold) // EXO2_EXTRABOLD
)

private const val STATUS_TEXT_MAX = 700
private val STATUS_SEND_GREEN = WuppFixedColors.Accent

/**
 * Text status, like WhatsApp: a full-screen colour canvas you type straight onto, with font and
 * colour buttons at the top and the send button bottom-right once there's text (#496).
 */
@Composable
fun TextStatusComposer(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        TextStatusCanvas(onDismiss = onDismiss)
    }
}

/** The canvas itself, outside the dialog so screenshot tests can draw it. */
@Composable
internal fun TextStatusCanvas(
    onDismiss: () -> Unit,
    initialText: String = "",
    initialColorIndex: Int = -1,
    initialFontIndex: Int = 0,
    autoFocus: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(initialText) }
    var colorIndex by rememberSaveable {
        mutableIntStateOf(initialColorIndex.takeIf { it in STATUS_BG_PALETTE.indices } ?: STATUS_BG_PALETTE.indices.random())
    }
    var fontIndex by rememberSaveable { mutableIntStateOf(initialFontIndex.coerceIn(0, STATUS_FONTS.size - 1)) }
    var posting by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val background by animateColorAsState(STATUS_BG_PALETTE[colorIndex], WuppMotion.fade(WuppMotion.MEDIUM_MS), label = "status_bg")
    val font = STATUS_FONTS[fontIndex]
    val canPost = text.isNotBlank() && !posting

    val myStatus = stringResource(R.string.status_my_status)
    val audienceNote = stringResource(R.string.status_post_audience_note)
    val noWaFallback = stringResource(R.string.status_composer_no_wa_fallback)
    val changeFont = stringResource(R.string.status_text_change_font)
    val sendLabel = stringResource(R.string.common_send)

    // Bigger letters for a short status, smaller as it grows, so it always fits the screen.
    val fontSize = when {
        text.length < 40 -> 34.sp
        text.length < 100 -> 28.sp
        text.length < 220 -> 22.sp
        else -> 18.sp
    }
    val textStyle = TextStyle(
        color = Color.White,
        fontSize = fontSize,
        lineHeight = fontSize * 1.25f,
        fontFamily = font.family,
        fontWeight = font.weight,
        textAlign = TextAlign.Center
    )

    fun post() {
        if (!canPost) return
        posting = true
        scope.launch {
            val result = WaRealtimeService.postStatus(
                context = context,
                text = text,
                backgroundArgb = STATUS_BG_PALETTE[colorIndex].toArgb(),
                sourceFile = null,
                mimeType = "",
                caption = "",
                fontType = font.protoValue
            )
            posting = false
            result.onSuccess { count ->
                Toast.makeText(
                    context,
                    context.resources.getQuantityString(R.plurals.status_posted_to, count, count),
                    Toast.LENGTH_SHORT
                ).show()
                onDismiss()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.status_post_failed),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // Back does nothing while it's posting, so the result isn't lost.
    BackHandler(enabled = posting) {}
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .systemBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusCanvasButton(
                description = stringResource(R.string.common_close),
                onClick = { if (!posting) onDismiss() }
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.weight(1f))
            StatusCanvasButton(
                description = changeFont,
                onClick = { fontIndex = (fontIndex + 1) % STATUS_FONTS.size }
            ) {
                Text(
                    text = "T",
                    color = Color.White,
                    fontSize = WuppTextSize.HeadlineLarge,
                    fontFamily = font.family,
                    fontWeight = font.weight
                )
            }
            StatusCanvasButton(
                description = stringResource(R.string.status_text_change_color),
                onClick = { colorIndex = (colorIndex + 1) % STATUS_BG_PALETTE.size }
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Box {
                StatusCanvasButton(
                    description = stringResource(R.string.select_contact_more_options),
                    onClick = { showMenu = true }
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    // Wupp extra: hand the text to official WhatsApp to post instead.
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.status_post_share_instead)) },
                        enabled = text.isNotBlank() && !posting,
                        onClick = {
                            showMenu = false
                            scope.launch {
                                if (!launchWhatsAppTextStatusShare(context, text.trim())) {
                                    Toast.makeText(context, noWaFallback, Toast.LENGTH_SHORT).show()
                                }
                                onDismiss()
                            }
                        }
                    )
                }
            }
        }

        BasicTextField(
            value = text,
            onValueChange = { if (it.length <= STATUS_TEXT_MAX) text = it },
            textStyle = textStyle,
            cursorBrush = SolidColor(Color.White),
            enabled = !posting,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 76.dp)
                .focusRequester(focusRequester),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.status_composer_placeholder),
                            style = textStyle.copy(color = Color.White.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    inner()
                }
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Who sees it is set on the phone, so tapping the pill explains that.
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable { Toast.makeText(context, audienceNote, Toast.LENGTH_LONG).show() }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(
                    text = myStatus,
                    color = Color.White,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(
                visible = text.isNotBlank() || posting,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(STATUS_SEND_GREEN)
                        .semantics { contentDescription = sendLabel }
                        .clickable(enabled = canPost, role = Role.Button) { post() },
                    contentAlignment = Alignment.Center
                ) {
                    if (posting) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }

    LaunchedEffect(autoFocus) {
        if (!autoFocus) return@LaunchedEffect
        delay(150)
        runCatching { focusRequester.requestFocus() }
    }
}

@Composable
private fun StatusCanvasButton(
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Photo or video status, like WhatsApp: the camera opens straight away (with its gallery strip),
 * then the usual media editor with a caption and "My status" as the recipient.
 */
@Stable
class StatusMediaPoster internal constructor(
    internal val camera: WuppCameraLauncher,
    internal val staged: MutableState<StagedOutboundMedia?>
) {
    fun open() = camera.open()
}

@Composable
fun rememberStatusMediaPoster(
    stageMedia: suspend (Uri, String) -> StagedOutboundMedia?
): StatusMediaPoster {
    val scope = rememberCoroutineScope()
    val latestStage by rememberUpdatedState(stageMedia)
    val staged = remember { mutableStateOf<StagedOutboundMedia?>(null) }
    val camera = rememberWuppCameraLauncher(allowVideo = true, maxPickItems = 1) { media ->
        media.firstOrNull()?.let { picked ->
            scope.launch { staged.value = latestStage(picked.uri, picked.mimeType) }
        }
    }
    return remember(camera) { StatusMediaPoster(camera, staged) }
}

@Composable
fun StatusMediaPosterHost(poster: StatusMediaPoster) {
    WuppCameraHost(poster.camera)
    val item = poster.staged.value ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var posting by remember(item) { mutableStateOf(false) }
    val items = remember(item) { listOf(item) }
    OutboundMediaPreviewDialog(
        stagedItems = items,
        recipientLabel = stringResource(R.string.status_my_status),
        initialCaption = "",
        initialQualityMode = OutboundQualityMode.HD,
        onDismiss = { if (!posting) poster.staged.value = null },
        onSendBatch = send@{ batch, quality, _ ->
            val (media, caption) = batch.firstOrNull() ?: return@send
            if (!posting) {
                posting = true
                scope.launch {
                    val result = WaRealtimeService.postStatus(
                        context = context,
                        text = "",
                        backgroundArgb = 0,
                        sourceFile = media.file,
                        mimeType = media.mimeType,
                        caption = caption,
                        quality = quality
                    )
                    posting = false
                    result.onSuccess { count ->
                        Toast.makeText(
                            context,
                            context.resources.getQuantityString(R.plurals.status_posted_to, count, count),
                            Toast.LENGTH_SHORT
                        ).show()
                        poster.staged.value = null
                    }.onFailure { err ->
                        // The editor stays open so the photo and caption aren't lost.
                        Toast.makeText(
                            context,
                            err.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.status_post_failed),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        },
        allowViewOnce = false,
        isSending = posting
    )
}


private suspend fun launchWhatsAppTextStatusShare(context: Context, text: String): Boolean =
    withContext(Dispatchers.Main) {
        val base = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startWhatsAppShareIntent(context, base)
    }


private fun startWhatsAppShareIntent(context: Context, baseIntent: Intent): Boolean {
    AppLockManager.suspendNextBackgroundLock()
    for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        try {
            val targeted = Intent(baseIntent).setPackage(pkg)
            context.startActivity(targeted)
            return true
        } catch (_: ActivityNotFoundException) {
            // Try next WhatsApp package or chooser
        }
    }
    runCatching {
        context.startActivity(Intent.createChooser(baseIntent, context.getString(R.string.status_composer_title)))
    }
    return false
}

