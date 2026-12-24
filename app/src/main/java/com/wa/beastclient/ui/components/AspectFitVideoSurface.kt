package com.wa.beastclient.ui.components

import androidx.annotation.OptIn
import android.media.MediaMetadataRetriever
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.state.rememberPresentationState
import com.wa.beastclient.ui.motion.WuppMotion
import java.io.File

internal data class ProbedVideoMeta(
    val aspectRatio: Float?,
    val durationSec: Int
)

/**
 * Computes the effective display aspect ratio (width / height) accounting for container rotation
 * (90 or 270 degrees) and non-square pixel aspect ratio ([pixelWidthHeightRatio]).
 */
internal fun computeVideoDisplayRatio(
    width: Int,
    height: Int,
    rotationDegrees: Int = 0,
    pixelWidthHeightRatio: Float = 1f
): Float? {
    if (width <= 0 || height <= 0) return null
    val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
    val rotated = normalizedRotation == 90 || normalizedRotation == 270
    val effectiveW = if (rotated) height.toFloat() else width.toFloat() * pixelWidthHeightRatio.coerceIn(0.5f, 2f)
    val effectiveH = if (rotated) width.toFloat() * pixelWidthHeightRatio.coerceIn(0.5f, 2f) else height.toFloat()
    if (effectiveH <= 0f) return null
    return (effectiveW / effectiveH).coerceIn(0.25f, 4f)
}

internal fun probeVideoMetadata(file: File): ProbedVideoMeta {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val durSec = if (durMs > 0L) ((durMs + 500L) / 1000L).toInt().coerceAtLeast(1) else 0
        ProbedVideoMeta(
            aspectRatio = computeVideoDisplayRatio(width = w, height = h, rotationDegrees = rot),
            durationSec = durSec
        )
    } catch (_: Throwable) {
        ProbedVideoMeta(aspectRatio = null, durationSec = 0)
    } finally {
        runCatching { retriever.release() }
    }
}

/**
 * Renders [player] fitted to the video's true aspect ratio inside the available box, using the
 * official media3 Compose [ContentFrame]. A TextureView is used on purpose: it behaves inside
 * dialogs and animated containers where a SurfaceView would punch through or flicker.
 *
 * [still] (the video's preview picture) shows until the first frame is drawn, and the video then
 * fades in over it. Media3's own cover is plain black, which made every video open as a black box.
 */
@OptIn(UnstableApi::class)
@Composable
fun AspectFitVideoSurface(
    player: Player?,
    modifier: Modifier = Modifier,
    still: ImageBitmap? = null
) {
    Box(modifier) {
        if (still != null) {
            Image(
                bitmap = still,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (player != null) {
            val presentation = rememberPresentationState(player)
            val alpha = animateFloatAsState(
                targetValue = if (presentation.coverSurface) 0f else 1f,
                animationSpec = WuppMotion.fade(WuppMotion.SHORT_MS),
                label = "video_first_frame"
            )
            ContentFrame(
                player,
                Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value },
                SURFACE_TYPE_TEXTURE_VIEW,
                ContentScale.Fit,
                false
            ) {}
        }
    }
}
