package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * #795: taps through the real touch path on a real message bubble. A tap on an @mention opens
 * that person, a long press still selects the message, and links and plain text work as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MentionTapGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val opened = mutableListOf<String>()
    private val links = mutableListOf<String>()
    private var bubbleTaps = 0
    private var bubbleLongPresses = 0

    private val msg = MessageEntity(
        id = "m795",
        chatJid = "120363044556677889@g.us",
        senderJid = "222@lid",
        isFromMe = false,
        timestamp = 1_764_870_000_000L,
        body = "Hey @111 can you book the cabin? Map https://example.com/cabin",
        msgType = "TEXT",
        mentionsCsv = "111@lid"
    )

    @OptIn(ExperimentalFoundationApi::class)
    private fun show(handled: Boolean = true) {
        RuntimeEnvironment.setQualifiers("en-w393dp-h852dp-xxhdpi")
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) { links += uri }
        }
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED, assetManager = LocalContext.current.assets) {
                CompositionLocalProvider(
                    LocalUriHandler provides uriHandler,
                    LocalMessageMentionTap provides { jid -> opened += jid; handled }
                ) {
                    // Stands in for the chat bubble: a tap and a long press of its own.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .combinedClickable(
                                onClick = { bubbleTaps++ },
                                onLongClick = { bubbleLongPresses++ }
                            )
                    ) {
                        Box(Modifier.widthIn(max = 320.dp).padding(horizontal = 9.dp, vertical = 6.dp)) {
                            InlineTimestampMessage(
                                msg = msg,
                                mentionDisplayResolver = { jid -> if (jid == "111@lid") "John Smith" else null }
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun textNode(): SemanticsNodeInteraction =
        composeRule.onNode(hasText("book the cabin", substring = true), useUnmergedTree = true)

    /** Center of the first character after [word] starts, inside the message text. */
    private fun positionOf(word: String): Offset {
        val results = mutableListOf<TextLayoutResult>()
        textNode().fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.first()
        val at = layout.layoutInput.text.text.indexOf(word)
        assertTrue("\"$word\" is shown", at >= 0)
        return layout.getBoundingBox(at + 2).center
    }

    @Test
    fun theMentionShowsTheNameAndTappingItOpensThatPerson() {
        show()
        textNode().performTouchInput { click(positionOf("@John Smith")) }
        composeRule.waitForIdle()
        assertEquals(listOf("111@lid"), opened)
        assertEquals("the bubble doesn't also take the tap", 0, bubbleTaps)
        assertEquals(0, bubbleLongPresses)
    }

    @Test
    fun aLongPressOnTheMentionStillSelectsTheMessage() {
        show()
        textNode().performTouchInput { longClick(positionOf("@John Smith")) }
        composeRule.waitForIdle()
        assertEquals(1, bubbleLongPresses)
        assertTrue("a long press opens nobody", opened.isEmpty())
    }

    @Test
    fun aTapOnPlainTextOpensNobody() {
        show()
        textNode().performTouchInput { click(positionOf("cabin?")) }
        composeRule.waitForIdle()
        assertTrue(opened.isEmpty())
        assertEquals("plain text taps still reach the bubble", 1, bubbleTaps)
    }

    @Test
    fun linksStillOpen() {
        show()
        textNode().performTouchInput { click(positionOf("https://example.com")) }
        composeRule.waitForIdle()
        assertEquals(listOf("https://example.com/cabin"), links)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun whenTheChatDoesntOpenAnyoneTheTapGoesToTheBubble() {
        // Picking messages: the chat says no, so the tap must stay a pick.
        show(handled = false)
        textNode().performTouchInput { click(positionOf("@John Smith")) }
        composeRule.waitForIdle()
        assertEquals(listOf("111@lid"), opened)
        assertEquals(1, bubbleTaps)
    }

    @Test
    fun talkBackGetsAViewActionPerMention() {
        show()
        val actions = textNode().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        val view = actions.single { it.label == "View @John Smith" }
        composeRule.runOnIdle { view.action() }
        assertEquals(listOf("111@lid"), opened)
    }
}
