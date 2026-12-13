package com.wa.beastclient.ui.components

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.wa.beastclient.ui.motion.WuppMotion
import java.io.File

/**
 * A downloaded status video playing on its Updates card: muted, looping, cropped to the card.
 *
 * It fades in over the still preview once its first frame is drawn, so there's no black flash.
 * [running] false pauses it on the current frame (while the list scrolls). The sound track is
 * switched off, so it never takes audio focus or stops music. If the phone can't start one more
 * video decoder, the card simply keeps its still preview. Plays a file already on the phone.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun StatusCardVideo(file: File, running: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val path = file.absolutePath
    var firstFrameShown by remember(path) { mutableStateOf(false) }
    var failed by remember(path) { mutableStateOf(false) }
    val player = remember(path) {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
                setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                prepare()
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameShown = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, running, failed) {
        player.playWhenReady = running && !failed
    }
    if (failed) return
    val alpha by animateFloatAsState(
        targetValue = if (firstFrameShown) 1f else 0f,
        animationSpec = WuppMotion.fade(WuppMotion.MEDIUM_MS),
        label = "status_card_video_fade"
    )
    // Empty shutter: the still preview underneath shows until the first frame.
    ContentFrame(
        player,
        modifier.graphicsLayer { this.alpha = alpha },
        SURFACE_TYPE_TEXTURE_VIEW,
        ContentScale.Crop,
        false
    ) {}
}
