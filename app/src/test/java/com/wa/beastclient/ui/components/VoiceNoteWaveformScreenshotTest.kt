package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Voice notes with a sender's 64-value waveform (drawn as sent), and one with an old made-up
 * waveform and no file (an even row of dots until the real one is known). Received, sent,
 * played and a music file, in dark, light and right-to-left, each one slim row tall.
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class VoiceNoteWaveformScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Speech-like: words with short pauses between them, peak-scaled to 100 like a phone sends. */
    private fun speech(seed: Int): String = List(64) { i ->
        val word = abs(sin((i + seed) * 0.55)) * abs(sin((i + seed) * 0.13 + 1.0))
        val pause = (i + seed) % 11 == 0
        if (pause) 0 else (20 + word * 80).toInt().coerceIn(0, 100)
    }.joinToString(",")

    private fun voice(
        id: String,
        fromMe: Boolean,
        waveform: String,
        seconds: Int,
        status: String = "DELIVERED",
        type: String = "PTT"
    ) = MessageEntity(
        id = id,
        chatJid = "1@g.us",
        senderJid = "2@s.whatsapp.net",
        isFromMe = fromMe,
        timestamp = 1_765_800_000_000L,
        msgType = type,
        durationSec = seconds,
        waveformCsv = waveform,
        deliveryStatus = status
    )

    private val rows = listOf(
        voice("a", false, speech(0), 11),
        voice("b", false, speech(5), 6, status = "PLAYED"),
        voice("c", true, speech(9), 12, status = "READ"),
        voice("d", true, speech(3), 7, status = "PLAYED"),
        voice("music", false, speech(7), 184, type = "AUDIO"),
        voice("legacy", false, List(40) { 55 + it % 4 }.joinToString(","), 4)
    )

    private fun render(mode: WuppThemeMode) {
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.chatCanvas)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rows.forEach { msg ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = if (msg.isFromMe) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            // Same padding as a real voice bubble in the chat (10 dp sides, 6 dp top and bottom).
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .widthIn(max = 280.dp)
                            ) {
                                VoiceNoteBubble(
                                    msg = msg,
                                    ghostPlayedActive = false,
                                    onManualSendPlayedReceipt = {},
                                    avatarJid = msg.senderJid,
                                    modifier = Modifier.testTag("voice_${msg.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun waveforms() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h700dp-xxhdpi")
        render(WuppThemeMode.AMOLED)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/voice_note_waveforms.png")
    }

    @Test
    fun waveformsLight() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h700dp-xxhdpi")
        render(WuppThemeMode.LIGHT)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/voice_note_waveforms_light.png")
    }

    private fun assertSlim() {
        rows.forEach { msg ->
            val bounds = composeRule.onNodeWithTag("voice_${msg.id}").getBoundsInRoot()
            val height = bounds.bottom - bounds.top
            assertTrue("voice ${msg.id} is $height tall", height > 40.dp && height <= 48.5.dp)
        }
    }

    /** One slim row like WhatsApp's: 46 dp of content plus 1 dp above and below, no taller. */
    @Test
    fun voiceBubbleStaysOneSlimRow() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h700dp-xxhdpi")
        render(WuppThemeMode.AMOLED)
        assertSlim()
    }

    /** The right-to-left layout must not lose the waveform or overflow the bubble. */
    @Test
    fun waveformsRtl() {
        RuntimeEnvironment.setQualifiers("ar-w411dp-h700dp-xxhdpi")
        render(WuppThemeMode.AMOLED)
        assertSlim()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/voice_note_waveforms_rtl.png")
    }
}
