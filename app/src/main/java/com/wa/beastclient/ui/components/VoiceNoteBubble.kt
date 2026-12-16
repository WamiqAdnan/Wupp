package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatMessage
import com.wa.beastclient.data.media.VoiceNotePlaybackManager
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.data.media.VoiceWaveform

private const val VOICE_WAVEFORM_BARS = 42

/** Shown until a real waveform is known: an even row of dots, never a made-up shape. */
private val FLAT_WAVEFORM = List(VOICE_WAVEFORM_BARS) { 0f }

// One 46 dp row, like WhatsApp's: picture, play button and waveform side by side, with the
// length and the time tucked under the waveform. The middle of the wave sits 21 dp from the top.
private val VOICE_ROW_HEIGHT = 46.dp
private val VOICE_AVATAR_SIZE = 46.dp
private val VOICE_PLAY_SIZE = 34.dp
private val VOICE_WAVE_TOP = 6.dp
private val VOICE_WAVE_HEIGHT = 30.dp
private val VOICE_PLAY_TOP = VOICE_WAVE_TOP + VOICE_WAVE_HEIGHT / 2 - VOICE_PLAY_SIZE / 2

/**
 * Voice message bubble, laid out like WhatsApp's:
 * - Sent: your picture with a mic badge, then play, then the waveform. Received: play, the
 *   waveform, then the sender's picture. A music file shows a headphones disc instead.
 * - While the note plays, the picture turns into the 1×/1.5×/2× speed pill.
 * - The mic and the dot turn blue once the note is played. Until then they are green on a note
 *   you got and grey on a note you sent.
 * - The dot moves on every screen frame. Tap or drag the waveform to seek.
 */
@Composable
fun VoiceNoteBubble(
    msg: ChatMessage,
    ghostPlayedActive: Boolean,
    onManualSendPlayedReceipt: () -> Unit,
    onRequestDownload: () -> Unit = {},
    isDownloadingMedia: Boolean = false,
    mediaDownloadError: String? = null,
    modifier: Modifier = Modifier,
    /** Whose picture to show: yours on a note you sent, the sender's on one you got. */
    avatarJid: String = "",
    avatarPath: String? = null,
    /** Stealth "hide profile pictures": show the plain placeholder instead. */
    hideAvatar: Boolean = false,
    onClickAvatar: (() -> Unit)? = null,
    resolvedSenderLabel: String? = null,
    transcriptEnabled: Boolean = false,
    isTranscribing: Boolean = false,
    transcriptError: String? = null,
    onRequestTranscribe: (() -> Unit)? = null
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val context = LocalContext.current

    // The sender's own waveform (from the message) when there is one. Otherwise build it once
    // from the downloaded audio, the same way WhatsApp does, and save it.
    val trustedWaveform = remember(msg.waveformCsv) {
        msg.waveformCsv.takeIf { VoiceWaveform.isTrusted(it) }?.let { VoiceWaveform.parse(it) }
    }

    val mediaFileExists = remember(msg.localMediaPath) {
        !msg.localMediaPath.isNullOrBlank() &&
            File(msg.localMediaPath).let { it.exists() && it.length() > 0L }
    }

    val peaks by produceState(
        initialValue = trustedWaveform?.let { VoiceWaveform.toBars(it, VOICE_WAVEFORM_BARS) }
            ?: FLAT_WAVEFORM,
        key1 = trustedWaveform,
        key2 = msg.localMediaPath,
        key3 = mediaFileExists
    ) {
        if (trustedWaveform != null) {
            value = VoiceWaveform.toBars(trustedWaveform, VOICE_WAVEFORM_BARS)
            return@produceState
        }
        val path = msg.localMediaPath
        if (!mediaFileExists || path.isNullOrBlank()) {
            value = FLAT_WAVEFORM
            return@produceState
        }
        val built = withContext(VoiceWaveform.decodeDispatcher) { VoiceWaveform.fromFile(File(path)) }
        if (built == null) {
            value = FLAT_WAVEFORM
            return@produceState
        }
        value = VoiceWaveform.toBars(built, VOICE_WAVEFORM_BARS)
        withContext(Dispatchers.IO) {
            runCatching {
                WaUiDatabase.getInstance(context).waDao().updateWaveform(msg.id, built.joinToString(","))
            }
        }
    }

    val playbackState by VoiceNotePlaybackManager.state.collectAsStateWithLifecycle()
    val isThisActive = playbackState.activeMessageId == msg.id
    val isPlaying = isThisActive && playbackState.isPlaying

    var isScrubbing by remember(msg.id) { mutableStateOf(false) }
    var scrubFraction by remember(msg.id) { mutableFloatStateOf(0f) }
    var isDownloading by remember(msg.id) { mutableStateOf(false) }
    var autoPlayOnDownload by remember(msg.id) { mutableStateOf(false) }
    val speedIndex = playbackState.speedIndex

    val senderLabel = remember(msg.isFromMe, msg.senderName, msg.senderJid, resolvedSenderLabel) {
        if (msg.isFromMe) {
            com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
        } else {
            resolvedSenderLabel?.removePrefix("~ ")?.trim()?.takeIf { it.isNotBlank() }
                ?: com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                    rawJidOrText = msg.senderJid,
                    explicitName = msg.senderName,
                    lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn,
                    prefixPushWithTilde = false
                ).primary
        }
    }

    LaunchedEffect(mediaFileExists, autoPlayOnDownload) {
        if (mediaFileExists) {
            isDownloading = false
            if (autoPlayOnDownload && !msg.localMediaPath.isNullOrBlank()) {
                autoPlayOnDownload = false
                VoiceNotePlaybackManager.play(
                    context = context,
                    messageId = msg.id,
                    chatJid = msg.chatJid,
                    senderLabel = senderLabel,
                    filePath = msg.localMediaPath.orEmpty(),
                    durationHintSec = msg.durationSec,
                    initialSeekFraction = scrubFraction
                )
                if (!msg.isFromMe && msg.deliveryStatus != "PLAYED" && !ghostPlayedActive) {
                    onManualSendPlayedReceipt()
                }
            }
        }
    }

    val effectiveDownloading = !mediaFileExists && (isDownloading || isDownloadingMedia)

    LaunchedEffect(mediaDownloadError, isDownloadingMedia) {
        if (!mediaDownloadError.isNullOrBlank() && !isDownloadingMedia) {
            isDownloading = false
            autoPlayOnDownload = false
        }
    }

    LaunchedEffect(isDownloading, mediaFileExists) {
        if (isDownloading && !mediaFileExists) {
            delay(15_000L)
            isDownloading = false
            autoPlayOnDownload = false
        }
    }

    // The length in the text. The dot uses the player's exact length (see dotDurationMs); the text
    // keeps the larger of that and the message's own seconds, so it reads the same as before.
    val totalDurationSec = remember(msg.durationSec, isThisActive, playbackState.durationMs) {
        val playerSec = if (isThisActive && playbackState.durationMs > 0L) {
            (max(playbackState.durationMs, msg.durationSec * 1000L) / 1000L).toInt()
        } else 0
        max(1, if (playerSec > 0) playerSec else msg.durationSec)
    }

    val playbackFraction = if (isScrubbing) {
        scrubFraction
    } else if (isThisActive) {
        val durMs = playbackState.durationMs.takeIf { it > 0L } ?: (totalDurationSec * 1000L)
        VoiceNotePlaybackManager.computePlaybackFraction(playbackState.currentPositionMs, durMs)
    } else {
        scrubFraction
    }

    val currentSec = if (isScrubbing) {
        (totalDurationSec * scrubFraction).toInt()
    } else if (isThisActive) {
        (playbackState.currentPositionMs / 1000L).toInt()
    } else {
        (totalDurationSec * scrubFraction).toInt()
    }

    LaunchedEffect(isThisActive, playbackState.isEnded) {
        if (isThisActive && playbackState.isEnded) {
            scrubFraction = 0f
        }
    }

    val showSeconds = LocalWuppShowSeconds.current
    val bubbleSurfaceColor = if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble
    val showSpeedPill = isPlaying || isScrubbing || playbackFraction > 0.005f
    val isMusicFile = msg.msgType == "AUDIO"
    val isPlayed = msg.deliveryStatus.equals("PLAYED", ignoreCase = true)
    val onDarkOutgoing = msg.isFromMe && colors.isDark
    val neutralTint = if (onDarkOutgoing) Color.White.copy(alpha = 0.66f) else colors.textSecondary
    // Blue once played. Before that, green on a note you got (not played yet, or Ghost mode held
    // the receipt back) and grey on a note you sent.
    val playedTint = when {
        isPlayed -> colors.blueTick
        msg.isFromMe -> neutralTint
        else -> colors.accentGreen
    }

    // Where the dot is while this note plays, moved on every screen frame. Only the drawing reads
    // it, so each frame redraws the waveform and nothing else.
    val liveDotMs = remember(msg.id) { mutableDoubleStateOf(-1.0) }
    val dotDurationMs = if (isThisActive && playbackState.durationMs > 0L) {
        playbackState.durationMs
    } else {
        totalDurationSec * 1000L
    }
    val latestDotDurationMs by rememberUpdatedState(dotDurationMs)
    val runFrameClock = isPlaying && !isScrubbing
    LaunchedEffect(msg.id, runFrameClock, playbackState.seekSerial) {
        liveDotMs.doubleValue = -1.0
        if (!runFrameClock) return@LaunchedEffect
        // Runs until a pause, a seek, the end or a drag restarts this effect. It never quits by
        // itself: a note just tapped says "playing" a few frames before the player really moves,
        // and quitting there left the dot to the time text's 4 jumps a second (see VoiceDotClock).
        val clock = VoiceNotePlaybackManager.VoiceDotClock()
        while (true) {
            val frameNanos = withFrameNanos { it }
            liveDotMs.doubleValue = clock.onFrame(
                frameNanos = frameNanos,
                rawPlayerMs = VoiceNotePlaybackManager.livePositionMs(msg.id),
                speed = VoiceNotePlaybackManager.speedForIndex(VoiceNotePlaybackManager.state.value.speedIndex),
                durationMs = latestDotDurationMs
            )
        }
    }

    val speedPill: @Composable (Modifier) -> Unit = { pillModifier ->
        val speedInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = pillModifier
                .expressivePressScale(speedInteraction, pressedScale = 0.90f)
                .clip(CircleShape)
                .background(if (colors.isDark) Color.Black.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.08f))
                .height(26.dp)
                .width(42.dp)
                .clickable(
                    interactionSource = speedInteraction,
                    indication = null
                ) {
                    VoiceNotePlaybackManager.cycleSpeed()
                }
                .semantics { contentDescription = appString(R.string.voice_note_bubble_playback_speed_tap_to_change) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (speedIndex) {
                    1 -> "1.5×"
                    2 -> "2×"
                    else -> "1×"
                },
                fontSize = WuppTextSize.Label,
                fontWeight = FontWeight.SemiBold,
                fontFamily = mono,
                color = colors.textPrimary,
                maxLines = 1
            )
        }
    }

    // The picture (or the headphones disc for a music file) with its mic badge. While the note
    // plays it fades into the speed pill. The slot keeps its size, so nothing around it moves.
    val avatarSlot: @Composable () -> Unit = {
        val morph by animateFloatAsState(
            targetValue = if (showSpeedPill) 1f else 0f,
            animationSpec = WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS),
            label = "voiceAvatarToSpeed"
        )
        Box(modifier = Modifier.size(VOICE_AVATAR_SIZE), contentAlignment = Alignment.Center) {
            if (morph < 1f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            alpha = 1f - morph
                            val scale = 1f - 0.25f * morph
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    if (isMusicFile) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(CircleShape)
                                .background(WuppFixedColors.MusicFile),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    } else {
                        val canOpenProfile = onClickAvatar != null && !hideAvatar && !showSpeedPill
                        ContactAvatar(
                            jid = avatarJid,
                            avatarPath = if (hideAvatar) null else avatarPath,
                            isGroup = false,
                            size = VOICE_AVATAR_SIZE,
                            hideAvatar = hideAvatar,
                            modifier = if (canOpenProfile) {
                                Modifier
                                    .clip(CircleShape)
                                    .clickable { onClickAvatar() }
                            } else {
                                Modifier
                            }
                        )
                        // Filled whatever icon pack is picked, like WhatsApp's badge.
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = appString(
                                if (isPlayed) R.string.voice_note_bubble_played else R.string.voice_note_bubble_not_played
                            ),
                            tint = playedTint,
                            modifier = Modifier
                                .align(if (msg.isFromMe) Alignment.BottomEnd else Alignment.BottomStart)
                                .offset(x = if (msg.isFromMe) 5.dp else (-5).dp, y = 2.dp)
                                .size(20.dp)
                        )
                    }
                }
            }
            if (morph > 0f) {
                speedPill(
                    Modifier.graphicsLayer {
                        alpha = morph
                        val scale = 0.7f + 0.3f * morph
                        scaleX = scale
                        scaleY = scale
                    }
                )
            }
        }
    }

    val playButtonSlot: @Composable () -> Unit = {
        val playInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .padding(top = VOICE_PLAY_TOP)
                .size(VOICE_PLAY_SIZE)
                .expressivePressScale(playInteraction, pressedScale = 0.86f)
                .clip(CircleShape)
                .clickable(
                    interactionSource = playInteraction,
                    indication = null
                ) {
                    if (mediaFileExists && !msg.localMediaPath.isNullOrBlank()) {
                        VoiceNotePlaybackManager.togglePlayPause(
                            context = context,
                            messageId = msg.id,
                            chatJid = msg.chatJid,
                            senderLabel = senderLabel,
                            filePath = msg.localMediaPath.orEmpty(),
                            durationHintSec = msg.durationSec,
                            initialSeekFraction = scrubFraction,
                            onStartedPlaying = {
                                if (!msg.isFromMe && msg.deliveryStatus != "PLAYED" && !ghostPlayedActive) {
                                    onManualSendPlayedReceipt()
                                }
                            }
                        )
                    } else {
                        isDownloading = true
                        autoPlayOnDownload = true
                        onRequestDownload()
                    }
                }
                .semantics {
                    contentDescription = when {
                        effectiveDownloading -> appString(R.string.voice_note_bubble_downloading_voice_message)
                        isPlaying -> appString(R.string.voice_note_bubble_pause_voice_message)
                        !mediaFileExists -> appString(R.string.voice_note_bubble_download_voice_message)
                        else -> appString(R.string.voice_note_bubble_play_voice_message)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (effectiveDownloading) {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                LoadingIndicator(
                    modifier = Modifier.size(22.dp),
                    color = colors.textPrimary
                )
            } else {
                // A solid triangle like WhatsApp's, drawn filled whatever icon pack is picked.
                androidx.compose.material3.Icon(
                    imageVector = when {
                        isPlaying -> Icons.Rounded.Pause
                        !mediaFileExists -> Icons.Rounded.Download
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = null,
                    tint = if (onDarkOutgoing) {
                        Color.White.copy(alpha = 0.90f)
                    } else {
                        colors.textSecondary.copy(alpha = 0.95f)
                    },
                    modifier = Modifier.size(if (!mediaFileExists) 24.dp else 32.dp)
                )
            }
        }
    }

    val activeBarColor = if (onDarkOutgoing) {
        Color.White.copy(alpha = 0.94f)
    } else {
        colors.textPrimary.copy(alpha = 0.85f)
    }
    val inactiveBarColor = if (onDarkOutgoing) {
        Color.White.copy(alpha = 0.34f)
    } else {
        colors.textSecondary.copy(alpha = 0.38f)
    }

    Column(
        modifier = modifier
            .widthIn(min = 240.dp, max = 290.dp)
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .height(VOICE_ROW_HEIGHT)
        ) {
            if (msg.isFromMe) {
                avatarSlot()
                Spacer(modifier = Modifier.width(6.dp))
            }
            playButtonSlot()
            Spacer(modifier = Modifier.width(2.dp))

            // Waveform with the dot, and under it the length (start) and the time and ticks (end).
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Canvas(
                    modifier = Modifier
                        .padding(top = VOICE_WAVE_TOP)
                        .fillMaxWidth()
                        .height(VOICE_WAVE_HEIGHT)
                        .semantics {
                            contentDescription = appString(R.string.voice_note_bubble_voice_message_playback_position)
                            progressBarRangeInfo = ProgressBarRangeInfo(playbackFraction, 0f..1f)
                            setProgress { target ->
                                if (mediaFileExists) {
                                    val fraction = target.coerceIn(0f, 1f)
                                    scrubFraction = fraction
                                    if (isThisActive) {
                                        VoiceNotePlaybackManager.seekToFraction(msg.id, fraction)
                                    }
                                    true
                                } else false
                            }
                        }
                        .pointerInput(msg.id, isThisActive, peaks, totalDurationSec) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                scrubFraction = frac
                                if (isThisActive) {
                                    VoiceNotePlaybackManager.seekToFraction(msg.id, frac)
                                }
                            }
                        }
                        .pointerInput(msg.id, isThisActive, peaks, totalDurationSec) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    isScrubbing = true
                                    scrubFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    scrubFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                },
                                onDragEnd = {
                                    if (isThisActive) {
                                        VoiceNotePlaybackManager.seekToFraction(msg.id, scrubFraction)
                                    }
                                    isScrubbing = false
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                }
                            )
                        }
                ) {
                    val liveMs = liveDotMs.doubleValue
                    val fraction = when {
                        isScrubbing -> scrubFraction
                        liveMs >= 0.0 && dotDurationMs > 0L ->
                            (liveMs / dotDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
                        else -> playbackFraction
                    }
                    val thumbRadius = (if (isScrubbing) 7.dp else 6.dp).toPx()
                    val padH = thumbRadius
                    val trackW = (size.width - padH * 2f).coerceAtLeast(1f)
                    val barCount = peaks.size.coerceAtLeast(1)
                    val slotW = trackW / barCount
                    val barW = (slotW * 0.52f).coerceIn(1.9.dp.toPx(), 2.6.dp.toPx())
                    val minBarH = 2.6.dp.toPx()
                    val maxBarH = (size.height * 0.70f).coerceAtLeast(minBarH)
                    val centerY = size.height / 2f

                    peaks.forEachIndexed { idx, normAmp ->
                        val ratio = (idx + 0.5f) / barCount.toFloat()
                        val clamped = normAmp.coerceIn(0f, 1f)
                        val barH = minBarH + clamped * (maxBarH - minBarH)
                        val x = padH + idx * slotW + (slotW - barW) / 2f
                        val active = ratio <= fraction && (fraction > 0f || isPlaying || isScrubbing)
                        drawRoundRect(
                            color = if (active) activeBarColor else inactiveBarColor,
                            topLeft = Offset(x, centerY - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }

                    val thumbX = (padH + trackW * fraction).coerceIn(padH, size.width - padH)
                    drawCircle(
                        color = bubbleSurfaceColor,
                        radius = thumbRadius + 1.dp.toPx(),
                        center = Offset(thumbX, centerY)
                    )
                    drawCircle(
                        color = playedTint,
                        radius = thumbRadius,
                        center = Offset(thumbX, centerY)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val shownSec = if (isPlaying || isScrubbing || currentSec > 0) currentSec else totalDurationSec
                    Text(
                        text = "%d:%02d".format(shownSec / 60, shownSec % 60),
                        fontSize = WuppTextSize.Caption,
                        lineHeight = WuppTextSize.Caption,
                        color = if (isScrubbing) colors.textPrimary else neutralTint,
                        fontWeight = if (isScrubbing) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    MessageMetaCluster(
                        timeText = formatMessageClock(
                            msg.timestamp,
                            includeSeconds = showSeconds,
                            use24Hour = LocalWuppUse24Hour.current
                        ),
                        isEdited = msg.isEdited,
                        isEphemeral = msg.isEphemeral,
                        isDeleted = msg.isDeletedBySender,
                        deletedAtMs = msg.deletedAt,
                        isFromMe = msg.isFromMe,
                        deliveryStatus = msg.deliveryStatus
                    )
                }
            }

            if (!msg.isFromMe) {
                // Wider here: the mic badge sits on this side of the picture, next to the time.
                Spacer(modifier = Modifier.width(14.dp))
                avatarSlot()
            }
        }

        // Official-WhatsApp-style inline voice note transcript below the waveform row.
        val transcriptText = msg.audioTranscript?.trim().orEmpty()
        val showTranscriptBlock = isTranscribing ||
            transcriptText.isNotEmpty() ||
            !transcriptError.isNullOrBlank() ||
            (transcriptEnabled && mediaFileExists && onRequestTranscribe != null)

        if (showTranscriptBlock) {
            val dividerColor = if (msg.isFromMe && colors.isDark) {
                Color.White.copy(alpha = 0.14f)
            } else {
                colors.divider.copy(alpha = 0.55f)
            }
            val mutedColor = if (msg.isFromMe && colors.isDark) {
                Color.White.copy(alpha = 0.72f)
            } else {
                colors.textSecondary
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(thickness = 0.5.dp, color = dividerColor)
            Spacer(modifier = Modifier.height(5.dp))

            when {
                isTranscribing -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                        LoadingIndicator(
                            modifier = Modifier.size(14.dp),
                            color = mutedColor
                        )
                        Text(
                            text = appString(R.string.voice_transcript_transcribing),
                            fontSize = WuppTextSize.BodySmall,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                transcriptText.isNotEmpty() -> {
                    var expanded by remember(msg.id, transcriptText) { mutableStateOf(false) }
                    var hasOverflow by remember(msg.id, transcriptText) { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = hasOverflow || expanded) { expanded = !expanded }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = transcriptText,
                            fontSize = WuppTextSize.Body,
                            lineHeight = 19.sp,
                            color = if (msg.isFromMe && colors.isDark) {
                                Color.White.copy(alpha = 0.94f)
                            } else {
                                colors.textPrimary
                            },
                            maxLines = if (expanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layout ->
                                if (!expanded && layout.hasVisualOverflow) {
                                    hasOverflow = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (hasOverflow || expanded) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (expanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = appString(
                                    if (expanded) R.string.voice_transcript_collapse
                                    else R.string.voice_transcript_expand
                                ),
                                tint = mutedColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                !transcriptError.isNullOrBlank() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = onRequestTranscribe != null) {
                                onRequestTranscribe?.invoke()
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = appString(R.string.voice_transcript_unavailable),
                            fontSize = WuppTextSize.BodySmall,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (onRequestTranscribe != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = appString(R.string.blocked_contacts_retry),
                                fontSize = WuppTextSize.BodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accentGreen
                            )
                        }
                    }
                }

                transcriptEnabled && mediaFileExists && onRequestTranscribe != null -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRequestTranscribe() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Subtitles,
                            contentDescription = null,
                            tint = mutedColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = appString(R.string.voice_transcript_action),
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
