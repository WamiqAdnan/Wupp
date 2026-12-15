package com.wa.beastclient.ui.calling

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallUiState
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.components.DoodleBackground
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.motion.GESTURE_FLING_VELOCITY_DP_PER_SEC
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.motion.settleGesture
import com.wa.beastclient.ui.screens.ContactAvatar
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlin.math.abs
import kotlinx.coroutines.launch

/** How far the thumb must travel, as a share of its track, to answer or decline. */
internal const val CALL_SLIDE_TRIGGER = 0.6f

/** Minimum travel fraction needed for a fast flick to commit answer or decline. */
internal const val CALL_SLIDE_FLING_MIN_FRACTION = 0.25f

/** What a finished slide does. [offsetFraction] runs from -1 (decline) to 1 (answer), in reading direction. */
internal enum class CallSlideResult { ANSWER, DECLINE, NONE }

internal fun resolveCallSlide(
    offsetFraction: Float,
    forwardVelocityPx: Float = 0f,
    flingVelocityPx: Float = Float.MAX_VALUE
): CallSlideResult = when {
    offsetFraction >= CALL_SLIDE_TRIGGER ||
        (offsetFraction >= CALL_SLIDE_FLING_MIN_FRACTION && forwardVelocityPx >= flingVelocityPx) ->
        CallSlideResult.ANSWER
    offsetFraction <= -CALL_SLIDE_TRIGGER ||
        (offsetFraction <= -CALL_SLIDE_FLING_MIN_FRACTION && forwardVelocityPx <= -flingVelocityPx) ->
        CallSlideResult.DECLINE
    else -> CallSlideResult.NONE
}

private val CallScreenBase = WuppFixedColors.Surface
private val CallSecondaryText = Color(0xFFAEBAC1)
private val CallControlSurface = Color(0xFF1F2C33)
private val AcceptGreen = Color(0xFF1DAA61)
private val DeclineRed = Color(0xFFEA0038)

/**
 * Incoming call while the phone is locked: caller name and number at the top, a large photo,
 * a Message button and one bar to slide right to answer or left to decline. Big targets you
 * can't hit by accident in a pocket, and nothing else to tap.
 *
 * Always dark, on Wupp's own doodle pattern.
 */
@Composable
internal fun LockScreenIncomingCall(
    state: CallUiState,
    onAnswer: (audioOnly: Boolean) -> Unit,
    onDecline: () -> Unit,
    onOpenOfficialWa: () -> Unit,
    onMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mono = LocalWaMonoFamily.current
    val baseColors = LocalWaColors.current
    val darkColors = remember(baseColors) {
        baseColors.copy(
            isDark = true,
            chatCanvas = CallScreenBase,
            doodleColor = Color(0xFFCBD5E1),
            doodleTintAlpha = 0.06f
        )
    }
    CompositionLocalProvider(LocalWaColors provides darkColors) {
        DoodleBackground(
            modifier = modifier.fillMaxSize(),
            wallpaperUriOverride = "",
            showDoodleOverride = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(64.dp))
                Text(
                    text = state.peerName.ifBlank { stringResource(R.string.call_incoming_call) },
                    color = Color.White,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        contentDescription = null,
                        tint = CallSecondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    val subtitle = when {
                        state.isGroup && state.senderName.isNotBlank() ->
                            stringResource(R.string.call_started_by, state.senderName)
                        state.peerPhoneDigits.isNotBlank() -> "\u2066+${state.peerPhoneDigits}\u2069" // keep "+digits" left to right in RTL
                        else -> state.statusText
                    }
                    Text(
                        text = subtitle,
                        color = CallSecondaryText,
                        fontSize = WuppTextSize.Title,
                        fontFamily = if (state.peerPhoneDigits.isNotBlank() && !state.isGroup) mono else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    ContactAvatar(
                        jid = state.peerJid.ifBlank { "call" },
                        avatarPath = state.peerAvatarPath,
                        isGroup = state.isGroup,
                        size = 220.dp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CallPillButton(
                        icon = Icons.AutoMirrored.Rounded.Chat,
                        label = stringResource(R.string.call_message),
                        onClick = onMessage
                    )
                    if (state.canAnswerInApp && state.isVideo) {
                        CallPillButton(
                            icon = Icons.Rounded.Call,
                            label = stringResource(R.string.ui_call_answer_audio_only),
                            onClick = { onAnswer(true) }
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
                CallSlideBar(
                    answerLabel = if (state.canAnswerInApp) {
                        stringResource(R.string.call_slide_to_accept)
                    } else {
                        stringResource(R.string.ui_call_open_in_official_app)
                    },
                    declineLabel = stringResource(R.string.call_decline),
                    answerIcon = if (state.isVideo && state.canAnswerInApp) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    onAnswer = { if (state.canAnswerInApp) onAnswer(false) else onOpenOfficialWa() },
                    onDecline = onDecline
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun CallPillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .widthIn(max = 220.dp)
            .clip(RoundedCornerShape(WuppRadius.Sheet))
            .background(CallControlSurface.copy(alpha = 0.92f))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = WuppTextSize.Body,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * One bar: decline at the start, "slide to accept" at the end, a round thumb in the middle.
 * Slide it most of the way to either side. A tap only nudges it, to show it moves.
 */
@Composable
private fun CallSlideBar(
    answerLabel: String,
    declineLabel: String,
    answerIcon: ImageVector,
    onAnswer: () -> Unit,
    onDecline: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    val latestAnswer by rememberUpdatedState(onAnswer)
    val latestDecline by rememberUpdatedState(onDecline)
    val thumbSize = 76.dp
    val barHeight = 92.dp

    // A gentle side-to-side hint while nobody touches it.
    val hint = rememberInfiniteTransition(label = "slideHint")
    val hintShift by hint.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WuppMotion.HINT_LOOP_MS), RepeatMode.Reverse),
        label = "slideHintShift"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(barHeight / 2))
            .background(CallControlSurface.copy(alpha = 0.92f))
            .testTag("call_slide_bar"),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val travelPx = with(density) { ((maxWidth - thumbSize) / 2 - 8.dp).toPx() }.coerceAtLeast(1f)
        val fraction = offset.value / travelPx
        val dir = if (isRtl) -1f else 1f

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = declineLabel,
                color = Color.White.copy(alpha = (1f + fraction.coerceAtMost(0f)).coerceIn(0.3f, 1f)),
                fontSize = WuppTextSize.Title,
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(thumbSize + 16.dp))
            Text(
                text = answerLabel,
                color = Color.White.copy(alpha = (1f - fraction.coerceAtLeast(0f)).coerceIn(0.3f, 1f)),
                fontSize = WuppTextSize.Title,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        val thumbColor = when {
            fraction >= CALL_SLIDE_TRIGGER -> AcceptGreen
            fraction <= -CALL_SLIDE_TRIGGER -> DeclineRed
            else -> Color.White
        }
        val iconTint = if (thumbColor == Color.White) {
            if (fraction < -0.2f) DeclineRed else AcceptGreen
        } else {
            Color.White
        }
        val restingNudge = if (offset.value == 0f && !settled) with(density) { (hintShift * 6.dp.toPx()) } else 0f
        val context = LocalContext.current
        val appearance by HomeAppearanceManager.config.collectAsState()
        val reducedMotion = remember(appearance.reducedMotion, context) {
            HomeAppearanceManager.isReducedMotionEffective(context, appearance)
        }
        val flingVelocityPx = remember(density) {
            with(density) { GESTURE_FLING_VELOCITY_DP_PER_SEC.dp.toPx() }
        }
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = (offset.value + restingNudge) * dir }
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
                .semantics {
                    contentDescription = answerLabel
                    customActions = listOf(
                        CustomAccessibilityAction(answerLabel) { latestAnswer(); true },
                        CustomAccessibilityAction(declineLabel) { latestDecline(); true }
                    )
                }
                .pointerInput(travelPx, isRtl, flingVelocityPx, reducedMotion) {
                    var crossed = false
                    var dragOffset = 0f
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragOffset = offset.value
                            crossed = abs(dragOffset / travelPx) >= CALL_SLIDE_TRIGGER
                            velocityTracker.resetTracking()
                            scope.launch { offset.stop() }
                        },
                        onDragEnd = {
                            val forwardVelocity = velocityTracker.calculateVelocity().x * dir
                            when (resolveCallSlide(dragOffset / travelPx, forwardVelocity, flingVelocityPx)) {
                                CallSlideResult.ANSWER -> {
                                    settled = true
                                    scope.launch { offset.settleGesture(travelPx, forwardVelocity, reducedMotion) }
                                    latestAnswer()
                                }
                                CallSlideResult.DECLINE -> {
                                    settled = true
                                    scope.launch { offset.settleGesture(-travelPx, forwardVelocity, reducedMotion) }
                                    latestDecline()
                                }
                                CallSlideResult.NONE -> scope.launch {
                                    offset.settleGesture(0f, forwardVelocity, reducedMotion)
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offset.settleGesture(0f, 0f, reducedMotion) }
                        }
                    ) { change, dragAmount ->
                        if (settled) return@detectHorizontalDragGestures
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        dragOffset = (dragOffset + dragAmount * dir).coerceIn(-travelPx, travelPx)
                        val target = dragOffset
                        scope.launch { offset.snapTo(target) }
                        val past = abs(target / travelPx) >= CALL_SLIDE_TRIGGER
                        if (past != crossed) {
                            crossed = past
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
                .clickable {
                    // A tap shows that it slides, instead of doing anything by accident.
                    if (settled) return@clickable
                    scope.launch {
                        offset.animateTo(
                            travelPx * 0.25f,
                            WuppMotion.orNone(WuppMotion.move(WuppMotion.MEDIUM_SHORT_MS), reducedMotion)
                        )
                        offset.settleGesture(0f, 0f, reducedMotion)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = answerIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}
