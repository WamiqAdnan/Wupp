package com.wa.beastclient.ui.screens

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Opens the whole chat screen on a real database, the way a tap on a chat does (#825). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-xhdpi")
class ChatScreenOpensTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val sara = "15550100001@s.whatsapp.net"
    private lateinit var ui: ChatScreenState

    private fun message(id: String, body: String) = MessageEntity(
        id = id, chatJid = sara, senderJid = sara, senderName = "Sara",
        timestamp = System.currentTimeMillis(), body = body, deliveryStatus = "READ"
    )

    private fun open(): MainViewModel {
        runBlocking {
            val dao = WaUiDatabase.getInstance(app).waDao()
            dao.upsertChat(ChatEntity(jid = sara, name = "Sara Malik", lastMessageTimestamp = 2_000, lastMessagePreview = "See you at 7"))
            listOf("Dinner tonight?", "Booked a table", "See you at 7").forEachIndexed { i, text ->
                dao.upsertMessage(
                    message("m$i", text).copy(isFromMe = i == 1, timestamp = System.currentTimeMillis() - (10 - i) * 60_000L)
                )
            }
        }
        val viewModel = MainViewModel(app)
        viewModel.saveChatDraft(sara, "")
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED, assetManager = LocalContext.current.assets) {
                ui = rememberChatScreenState(sara, viewModel)
                ChatScreen(chatJid = sara, viewModel = viewModel, onBack = {}, ui = ui)
            }
        }
        waitFor("See you at 7")
        return viewModel
    }

    private fun waitFor(text: String) = composeRule.waitUntil("'$text' never showed up", 10_000) {
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun aChatOpensAndShowsItsMessages() {
        open()
        listOf("Sara Malik", "Dinner tonight?", "Booked a table").forEach(::waitFor)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/chat_screen_open.png")
    }

    @Test
    fun typingFillsTheMessageBoxAndIsKeptAsDraft() {
        val viewModel = open()
        composeRule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("On my way")
        composeRule.onNode(hasSetTextAction() and hasText("On my way")).assertExists()
        composeRule.waitUntil(5_000) { viewModel.getChatDraft(sara) == "On my way" }
    }

    @Test
    fun longPressOpensTheMessageMenu() {
        open()
        composeRule.onNodeWithText("Dinner tonight?", substring = true).performTouchInput { longClick() }
        waitFor("Reply")
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/chat_screen_menu.png")
    }

    /**
     * Not here: scheduling, editing, forwarding and picking a contact. They have a text field in a
     * dialog, which never settles under Robolectric, even one in an empty dialog.
     */
    @Test
    fun popupsOpenAndClose() {
        open()
        composeRule.mainClock.autoAdvance = false
        val text = message("m0", "Dinner tonight?")
        val sticker = text.copy(msgType = "STICKER")
        val call = text.copy(msgType = "CALL", body = "Missed voice call")
        val photo = File(folder.root, "photo.png").apply {
            val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val picture = text.copy(msgType = "IMAGE", localMediaPath = photo.path)
        val person = ParticipantPopupTarget(sara, "Sara Malik", null, "+1 555 0100001", "", false)

        popup("privacy sheet", { ui.showGhostOverrideSheet = true }) { ui.showGhostOverrideSheet = false }
        popup("sticker maker", { ui.showStickerStudioDialog = true }) { ui.showStickerStudioDialog = false }
        popup("sticker", { ui.activeStickerActionMsg = sticker }) { ui.activeStickerActionMsg = null }
        popup("history", { ui.showChatHistorySheet = true }) { ui.showChatHistorySheet = false }
        popup("wallpaper", { ui.showWallpaperDialog = true }) { ui.showWallpaperDialog = false }
        popup("quick schedule", { ui.showQuickSchedule = true }) { ui.showQuickSchedule = false }
        popup("scheduled list", { ui.showScheduledSheet = true }) { ui.showScheduledSheet = false }
        popup("announcement replies", { ui.announcementThreadTarget = text }) { ui.announcementThreadTarget = null }
        popup("call back", { ui.callBackConfirmIsVideo = false }) { ui.callBackConfirmIsVideo = null }
        popup("reactions", { ui.reactionDetailsTarget = text }) { ui.reactionDetailsTarget = null }
        popup("edit history", { ui.editHistoryTarget = text }) { ui.editHistoryTarget = null }
        popup("message info", { ui.groupReceiptsTarget = text }) { ui.groupReceiptsTarget = null }
        popup("chat photo", { ui.showProfilePhotoLightbox = true }) { ui.showProfilePhotoLightbox = false }
        popup("poll", { ui.showCreatePollDialog = true }) { ui.showCreatePollDialog = false }
        popup("location", { ui.showShareLocationSheet = true }) { ui.showShareLocationSheet = false }
        popup("call actions", { ui.callMessageActionTarget = call }) { ui.callMessageActionTarget = null }
        popup("call details", { ui.callInfoDialogTarget = call }) { ui.callInfoDialogTarget = null }
        popup("person", { ui.participantPopupTarget = person }) { ui.participantPopupTarget = null }
        popup("person's photo", { ui.participantAvatarTarget = Triple(sara, "Sara", null) }) { ui.participantAvatarTarget = null }
        popup("view once", { ui.pendingViewOnceSheetTarget = picture }) { ui.pendingViewOnceSheetTarget = null }
        popup("photo", { ui.mediaLightboxTarget = picture }) { ui.mediaLightboxTarget = null }
        popup("ghost mode question", { ui.pendingGhostGuardAction = {} }) { ui.pendingGhostGuardAction = null }
        popup("sticker question", { ui.pendingStickerConfirm = PendingStickerConfirm(photo) }) { ui.pendingStickerConfirm = null }
        popup("new number question", { ui.pendingColdStartAction = {} }) { ui.pendingColdStartAction = null }
        popup("new number call", { ui.pendingColdCallVideo = false }) { ui.pendingColdCallVideo = null }
        popup("call setup", { ui.showCallingSetupDialog = true }) { ui.showCallingSetupDialog = false }
        popup("delete", { ui.deleteConfirmTarget = text }) { ui.deleteConfirmTarget = null }
        popup("pin", { ui.pinDurationDialogTarget = text }) { ui.pinDurationDialogTarget = null }
        popup("delete several", { ui.deleteConfirmTargets = listOf(text, picture) }) { ui.deleteConfirmTargets = emptyList() }
    }

    /** Opens a pop-up, waits until something new can be read on screen, and closes it again. */
    private fun popup(name: String, show: () -> Unit, hide: () -> Unit) {
        val before = labels()
        composeRule.runOnUiThread(show)
        assertTrue("$name didn't open", within5Seconds { (labels() - before).isNotEmpty() })
        composeRule.runOnUiThread(hide)
        assertTrue("$name didn't close", within5Seconds { (labels() - before).isEmpty() })
    }

    /** Moves the clock by hand: some pop-ups animate for as long as they're open, so they're never idle. */
    private fun within5Seconds(done: () -> Boolean): Boolean {
        repeat(100) {
            composeRule.mainClock.advanceTimeBy(50)
            if (done()) return true
            Thread.sleep(5)
        }
        return false
    }

    private fun labels(): Set<String> =
        composeRule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.toSet()
}
