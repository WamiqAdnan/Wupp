package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Holding a chat with the preview on shows the message-style menu under the preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-xhdpi")
class ChatPeekMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val chat = ChatEntity(jid = "15550100001@s.whatsapp.net", name = "Sara Malik", unreadCount = 2)
    private val picked = mutableListOf<ChatContextMenuAction>()
    private var open by mutableStateOf(true)

    private fun show(mode: WuppThemeMode = WuppThemeMode.AMOLED) {
        val texts = List(14) { "Message number ${it + 1}" }
        val messages = texts.mapIndexed { i, text ->
            MessageEntity(
                id = "m$i", chatJid = chat.jid, senderJid = chat.jid, senderName = "Sara", isFromMe = i % 3 == 1,
                timestamp = 1_766_000_000_000L + i * 60_000L, body = text, deliveryStatus = "READ"
            )
        }.reversed()
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                val backdrop = rememberWuppBackdropState()
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().wuppBackdropSource(backdrop).background(colors.appSurface)) {
                        repeat(16) { Text("Chat in the list $it", color = colors.textPrimary, modifier = Modifier.padding(16.dp)) }
                    }
                    AnimatedVisibility(visible = open) {
                        ChatPeekPopupOverlay(
                            chat = chat, recentMessagesDescending = messages, showSeconds = false, backdropState = backdrop,
                            classicMode = false, onDismiss = { open = false }, onOpenChat = {}, onAction = { picked += it }
                        )
                    }
                }
            }
        }
    }

    private fun shot(name: String) = composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/peek_menu_$name.png")
    private fun row(text: String) = composeRule.onNodeWithText(text)

    @Test
    fun menuHasTheSameRowsAsTheChatMenu() {
        show()
        listOf("Pin chat", "Mute notifications", "Mark as read", "Delete", "Info", "More").forEach { row(it).assertIsDisplayed() }
        listOf("Archive locally", "Select").forEach { row(it).assertDoesNotExist() }
        composeRule.onNodeWithText("Message number 14", substring = true).assertIsDisplayed()
        shot("dark")
        row("More").performClick()
        listOf("Less", "Archive locally", "Add to Favorites", "Quick controls", "Select").forEach { row(it).assertIsDisplayed() }
        // The preview got shorter, and still shows the newest message.
        composeRule.onNodeWithText("Message number 14", substring = true).assertIsDisplayed()
        shot("dark_more")
    }

    @Test
    fun aRowClosesThePreviewAndRunsOnce() {
        show(WuppThemeMode.LIGHT)
        shot("light")
        row("Mute notifications").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(ChatContextMenuAction.MUTE_UNMUTE), picked)
        row("Mute notifications").assertDoesNotExist()
    }

    @Test
    fun tapsBesideTheMenuCloseItAndTapsInsideDont() {
        show()
        val screen = composeRule.onRoot().fetchSemanticsNode().size
        val delete = row("Delete").fetchSemanticsNode().boundsInRoot
        // The rounded edge above the first row belongs to the menu.
        composeRule.onRoot().performTouchInput { click(Offset(delete.center.x, row("Pin chat").fetchSemanticsNode().boundsInRoot.top - 6f)) }
        composeRule.waitForIdle()
        row("Delete").assertIsDisplayed()
        composeRule.onRoot().performTouchInput { click(Offset(screen.width - 60f, delete.center.y)) }
        composeRule.waitForIdle()
        row("Delete").assertDoesNotExist()
        assertEquals(emptyList<ChatContextMenuAction>(), picked)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h533dp-xhdpi")
    fun everyRowCanBeReachedOnASmallPhone() {
        show()
        row("More").performScrollTo().performClick()
        // The new rows come into view by themselves.
        row("Select").assertIsDisplayed()
        shot("small_more")
        row("Pin chat").performScrollTo().assertIsDisplayed()
        row("Select").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf(ChatContextMenuAction.SELECT), picked)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w411dp-h891dp-xhdpi")
    fun menuHangsFromTheOtherSideInArabic() {
        show()
        val more = row("More").fetchSemanticsNode()
        assertTrue("menu isn't on the right", more.boundsInRoot.center.x > composeRule.onRoot().fetchSemanticsNode().size.width / 2f)
        shot("arabic")
    }
}
