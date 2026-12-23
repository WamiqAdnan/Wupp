package com.wa.beastclient.ui.components

import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWuppSmoothMode
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

/** Each playing GIF holds a video decoder, and phones only have a few. The rest wait their turn. */
private val gifSlots = Semaphore(3)

private const val GIF_PLAY_MS = 12_000L

/**
 * A GIF playing in its chat bubble, over the still preview. WhatsApp GIFs are short MP4s without
 * sound, so this loops one for a while when it comes on screen, then rests on a GIF button that
 * plays it again (#816, #819). Smooth mode, reduced motion and Battery Saver leave it resting.
 */
@Composable
internal fun InlineGif(file: File, canReplay: Boolean, modifier: Modifier = Modifier) {
    val path = file.absolutePath
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val smoothMode = LocalWuppSmoothMode.current
    val autoPlay = remember(resumed, smoothMode, appearance.reducedMotion) {
        !smoothMode &&
            !HomeAppearanceManager.isReducedMotionEffective(context, appearance) &&
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true
    }
    var onScreen by remember(path) { mutableStateOf(false) }
    var replays by remember(path) { mutableIntStateOf(0) }
    var playing by remember(path) { mutableStateOf(false) }

    LaunchedEffect(path, onScreen, resumed, replays) {
        if (!onScreen || !resumed || (!autoPlay && replays == 0)) return@LaunchedEffect
        gifSlots.withPermit {
            playing = true
            try {
                delay(GIF_PLAY_MS)
            } finally {
                playing = false
            }
        }
    }

    Box(
        modifier = modifier.onVisibilityChanged(minDurationMs = 200L, minFractionVisible = 0.5f) { visible ->
            onScreen = visible
            if (!visible) replays = 0
        },
        contentAlignment = Alignment.Center
    ) {
        if (playing) {
            SilentLoopVideo(file = file, running = true, modifier = Modifier.fillMaxSize())
        } else {
            val playLabel = stringResource(R.string.chat_play_gif)
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.50f))
                    .then(if (canReplay) Modifier.clickable(onClickLabel = playLabel) { replays++ } else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text("GIF", color = Color.White, fontSize = WuppTextSize.BodyLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}
