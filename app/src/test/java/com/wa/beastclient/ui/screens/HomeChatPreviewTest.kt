package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Holds a real chat on the real Home screen with the chat preview turned on. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-xhdpi")
class HomeChatPreviewTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After
    fun previewOff() = StealthMatrixManager.updateConfig { it.copy(chatPreviewOnLongPress = false) }

    private fun waitFor(text: String) = composeRule.waitUntil("'$text' never showed up", 10_000) {
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun holdSara(preview: Boolean = true) {
        val now = System.currentTimeMillis()
        runBlocking {
            val dao = WaUiDatabase.getInstance(app).waDao()
            listOf("Sara Malik" to "See you at 7", "Omar" to "Thanks!", "Family" to "Dinner on Sunday").forEachIndexed { i, (name, text) ->
                val jid = "1555010000$i@s.whatsapp.net"
                dao.upsertChat(ChatEntity(jid = jid, name = name, lastMessageTimestamp = now - i * 60_000L, lastMessagePreview = text))
                dao.upsertMessage(
                    MessageEntity(
                        id = "m$i", chatJid = jid, senderJid = jid, senderName = name,
                        timestamp = now - i * 60_000L, body = text, deliveryStatus = "READ"
                    )
                )
            }
        }
        StealthMatrixManager.init(app)
        StealthMatrixManager.updateConfig { it.copy(chatPreviewOnLongPress = preview) }
        val viewModel = MainViewModel(app)
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED, assetManager = LocalContext.current.assets) {
                HomeScreen(viewModel = viewModel, onOpenChat = {})
            }
        }
        waitFor("Sara Malik")
        composeRule.onAllNodesWithText("Sara Malik").onFirst().performTouchInput { longClick() }
        waitFor("Mute notifications")
        composeRule.waitForIdle()
    }

    @Test
    fun holdingAChatShowsThePreviewWithTheMessageStyleMenu() {
        holdSara()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/home_chat_preview.png")
        listOf("Open", "Pin chat", "Mute notifications", "Delete", "Info", "More").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
    }

    @Test
    fun withThePreviewOffTheMenuOpensOnTheRow() {
        holdSara(preview = false)
        waitFor("1 selected")
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNodeWithText("Select").assertDoesNotExist()
    }

    @Test
    fun selectShowsTheTopBarAndNoSecondMenu() {
        holdSara()
        composeRule.onNodeWithText("More").performClick()
        composeRule.onNodeWithText("Select").performClick()
        waitFor("1 selected")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Mute notifications").assertDoesNotExist()
        composeRule.onAllNodesWithText("Omar").onFirst().performClick()
        waitFor("2 selected")
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/home_chat_selected.png")
    }
}
