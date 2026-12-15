package com.wa.beastclient.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.UploadProgress
import com.wa.beastclient.ui.motion.WuppMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/**
 * Part A6.5: the round button in the middle of a photo or video you are sending, like
 * WhatsApp. While it uploads: a ring that fills as the bytes go up (spinning until the first
 * bytes are counted), with an X that stops it. Once stopped or not sent: an upload arrow that
 * sends it again.
 */
@Composable
fun UploadStateOverlay(
    messageId: String,
    notSent: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp
) {
    val progress by remember(messageId) {
        UploadProgress.byMessageId.map { it[messageId] }.distinctUntilChanged()
    }.collectAsState(initial = UploadProgress.byMessageId.value[messageId])
    val shown by animateFloatAsState(
        targetValue = progress ?: 0f,
        animationSpec = tween(durationMillis = WuppMotion.MEDIUM_MS),
        label = "uploadProgress"
    )
    val label = if (notSent) appString(R.string.chat_retry_upload) else appString(R.string.chat_cancel_upload)
    val state = progress?.takeIf { !notSent }?.let {
        appString(R.string.chat_upload_percent, (it * 100f).roundToInt().coerceIn(0, 100))
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.50f))
            .clickable(role = Role.Button, onClickLabel = label) {
                if (notSent) onRetry() else onCancel()
            }
            .semantics {
                contentDescription = label
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center
    ) {
        if (notSent) {
            Icon(
                imageVector = Icons.Rounded.Upload,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.5f)
            )
        } else {
            val ring = Modifier.fillMaxSize().padding(4.dp)
            if (progress == null) {
                CircularProgressIndicator(modifier = ring, color = Color.White, strokeWidth = 2.5.dp)
            } else {
                CircularProgressIndicator(
                    progress = { shown },
                    modifier = ring,
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.24f),
                    strokeWidth = 2.5.dp
                )
            }
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.42f)
            )
        }
    }
}
