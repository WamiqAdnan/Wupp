package com.wa.beastclient.ui.screens

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone

/** Draws every kind of message, so a change to the bubble's parts (#825) shows up as a picture. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class EveryBubbleScreenshotTest(private val look: String) {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf("dark", "light", "selecting").map { arrayOf<Any>(it) }

        private const val NOW = 1_796_392_800_000L
        private const val GROUP = "120363000000000001@g.us"
        private const val SARA = "15550100001@s.whatsapp.net"
    }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        RuntimeEnvironment.setQualifiers("en-w411dp-h2200dp-xhdpi")
    }

    private fun msg(id: String, type: String, body: String = "", fromMe: Boolean = false) = MessageEntity(
        id = id, chatJid = GROUP, senderJid = if (fromMe) "15550100009@s.whatsapp.net" else SARA,
        senderName = "Sara", isFromMe = fromMe, timestamp = NOW, body = body, msgType = type, deliveryStatus = "READ"
    )

    private fun picture(): String {
        val file = File(folder.root, "photo.png")
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3F7FBF.toInt()) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.path
    }

    @Test
    fun texts() = draw(
        "texts",
        listOf(
            msg("t1", "TEXT", "Hello from Sara"),
            msg("t2", "TEXT", "Sent by me", fromMe = true),
            msg("t3", "TEXT", "A reply").copy(quotedId = "t1", quotedSender = SARA, quotedBody = "Hello from Sara"),
            msg("t4", "TEXT", "My reply", fromMe = true).copy(quotedId = "p1", quotedSender = SARA, quotedBody = "", quotedType = "IMAGE"),
            msg("t5", "TEXT", "Passed on").copy(isForwarded = true),
            msg("t6", "TEXT", "With reactions").copy(reactionSummary = "👍 2"),
            msg("t7", "TEXT", "Taken back").copy(isDeletedBySender = true, deletedAt = NOW),
            msg("t8", "TEXT", "Changed", fromMe = true).copy(isEdited = true, isPinned = true),
            msg("t9", "UNDECRYPTABLE"),
            msg("t10", "TEXT", "🎉")
        ),
        expect = listOf("A reply", "My reply", "Passed on", "With reactions")
    )

    @Test
    fun media() {
        val photo = picture()
        draw(
            "media",
            listOf(
                msg("m1", "IMAGE", "Not downloaded yet").copy(mediaWidth = 400, mediaHeight = 300, fileSize = 120_000),
                msg("m2", "IMAGE", "On the phone", fromMe = true).copy(mediaWidth = 64, mediaHeight = 48, localMediaPath = photo),
                msg("m3", "VIDEO").copy(mediaWidth = 400, mediaHeight = 300, durationSec = 65, fileSize = 2_400_000),
                msg("m4", "GIF", fromMe = true).copy(mediaWidth = 300, mediaHeight = 200),
                msg("m5", "PTT").copy(durationSec = 12, waveformCsv = "3,9,20,31,18,7,25,30,12,5"),
                msg("m6", "PTT", fromMe = true).copy(durationSec = 4),
                msg("m7", "IMAGE").copy(isViewOnce = true, viewOnceState = "AVAILABLE"),
                msg("m8", "VIDEO").copy(isViewOnce = true, viewOnceState = "STRIPPED"),
                msg("m9", "IMAGE", fromMe = true).copy(isViewOnce = true, viewOnceState = "AVAILABLE", localMediaPath = photo),
                msg("m10", "STICKER")
            ),
            expect = listOf("Not downloaded yet", "On the phone")
        )
    }

    @Test
    fun cards() {
        val photo = picture()
        val album = List(4) { msg("a$it", "IMAGE", if (it == 0) "Four at once" else "").copy(mediaWidth = 64, mediaHeight = 48, localMediaPath = photo) }
        draw(
            "cards",
            listOf(
                msg("c1", "LOCATION", "51.50740, -0.12780 (The café — Main Street 1)"),
                msg("c2", "POLL", "Pizza or pasta?"),
                msg("c3", "INTERACTIVE", "Your parcel is on its way"),
                msg("c4", "CONTACT", "BEGIN:VCARD\nVERSION:3.0\nFN:Omar Khan\nTEL;type=CELL;waid=15550100002:+1 555 0100002\nEND:VCARD"),
                msg("c5", "DOCUMENT", "invoice.pdf", fromMe = true).copy(mimeType = "application/pdf", fileSize = 88_000),
                msg("c6", "CALL", "Missed voice call"),
                album.last()
            ),
            album = album,
            expect = listOf("Pizza or pasta?", "Your parcel is on its way", "Omar Khan")
        )
    }

    private fun draw(name: String, messages: List<MessageEntity>, album: List<MessageEntity> = emptyList(), expect: List<String>) {
        val selecting = look == "selecting"
        composeRule.setContent {
            WuppTheme(
                themeMode = if (look == "light") WuppThemeMode.LIGHT else WuppThemeMode.AMOLED,
                assetManager = LocalContext.current.assets
            ) {
                Box(modifier = Modifier.fillMaxSize().background(LocalWaColors.current.chatCanvas)) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        messages.forEach { m ->
                            MessageBubbleRow(
                                msg = m,
                                isGroup = true,
                                showTail = true,
                                isSenderAdmin = m.id == "t1",
                                senderDisplay = SenderDisplayInfo("Sara", "+1 555 0100001"),
                                quotedDisplay = SenderDisplayInfo("Sara"),
                                ghostPlayedActive = false,
                                isSelectionMode = selecting,
                                isSelected = selecting && m.isFromMe,
                                onQuickForward = {},
                                onClickEditBadge = {},
                                onManualSendPlayedReceipt = {},
                                onOpenMedia = {},
                                onLongPress = {},
                                album = if (m.id == album.lastOrNull()?.id) album else emptyList()
                            )
                        }
                    }
                }
            }
        }
        // Pictures are read in the background.
        repeat(6) {
            composeRule.waitForIdle()
            Thread.sleep(150)
        }
        expect.forEach { composeRule.onAllNodesWithText(it, substring = true).assertCountEquals(1) }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/bubbles_${name}_$look.png")
    }
}
