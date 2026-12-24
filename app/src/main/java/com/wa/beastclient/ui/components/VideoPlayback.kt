package com.wa.beastclient.ui.components

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer

private val videoAudioAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build()

/**
 * A player for videos people watch with sound: the chat viewer, statuses and the send preview.
 * Other music pauses while it plays, and it pauses itself when headphones are pulled out.
 */
@OptIn(UnstableApi::class)
internal fun newVideoPlayer(context: Context): ExoPlayer =
    ExoPlayer.Builder(
        context.applicationContext,
        DefaultRenderersFactory(context.applicationContext).setEnableDecoderFallback(true)
    )
        .setAudioAttributes(videoAudioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()

/** A clip without sound (a GIF) leaves other music alone; anything else takes over the speaker. */
internal fun ExoPlayer.setSilent(silent: Boolean) {
    volume = if (silent) 0f else 1f
    setAudioAttributes(videoAudioAttributes, !silent)
}

/**
 * Who wants the screen on, per window. While swiping, the video going out and the one coming in
 * share a window, and the first one stopping must not switch the screen off under the second.
 */
internal class ScreenOnHolders {
    private val holders = HashSet<Any>()

    /** Adds or drops [holder]; returns whether anyone still wants the screen on. */
    fun set(holder: Any, wants: Boolean): Boolean {
        if (wants) holders += holder else holders -= holder
        return holders.isNotEmpty()
    }
}

private val screenOnHolders = java.util.WeakHashMap<android.view.View, ScreenOnHolders>()

/** Keeps the screen from turning off while [player] is playing. */
@Composable
internal fun KeepScreenOnWhilePlaying(player: Player) {
    val view = LocalView.current
    DisposableEffect(player, view) {
        val holders = screenOnHolders.getOrPut(view) { ScreenOnHolders() }
        fun update(wants: Boolean) {
            view.keepScreenOn = holders.set(player, wants)
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                update(keepsScreenOn(player.playWhenReady, player.playbackState))
            }
        }
        update(keepsScreenOn(player.playWhenReady, player.playbackState))
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            update(false)
        }
    }
}

/** On while playing or buffering; off when paused, finished or failed. */
internal fun keepsScreenOn(playWhenReady: Boolean, playbackState: Int): Boolean =
    playWhenReady && (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

/** Leaving the app pauses the video, so it never plays on with sound in the background. */
@Composable
internal fun PauseInBackground(player: Player) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
}
