package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.components.LocalReadMore
import com.wa.beastclient.ui.components.ReadMoreState
import com.wa.beastclient.ui.theme.LocalWuppBubbleStyle
import com.wa.beastclient.ui.theme.WuppBubbleStyle
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * #559: a long press anywhere on a message taller than the screen selects it, the last line too.
 * #623: "Read more" low down on a very long message keeps opening it.
 *
 * Both used to miss once the touch was more than a few thousand pixels down the bubble: a shape
 * with a tail or uneven corners was also used to test every touch, and that test gives wrong
 * answers that far down. Real touches on the real bubble, in the bottom-anchored chat list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TallBubbleGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val longPresses = mutableListOf<String>()
    private lateinit var opened: SnapshotStateMap<String, Int>
    private lateinit var listState: LazyListState

    private fun message(id: String, lines: Int, fromMe: Boolean = true) = MessageEntity(
        id = id,
        chatJid = "1@s.whatsapp.net",
        senderJid = if (fromMe) "me@s.whatsapp.net" else "1@s.whatsapp.net",
        isFromMe = fromMe,
        timestamp = 1_764_870_000_000L,
        body = "Story $id\n\n" + (1..lines).joinToString("\n") { "$it. Cows are gentle animals that live on farms." },
        msgType = "TEXT",
        deliveryStatus = "READ"
    )

    private fun show(
        msg: MessageEntity,
        foldLongText: Boolean = false,
        style: WuppBubbleStyle = WuppBubbleStyle.CLASSIC,
        joinedToOthers: Boolean = false
    ) {
        RuntimeEnvironment.setQualifiers("en-w393dp-h852dp-xxhdpi")
        composeRule.setContent {
            listState = rememberLazyListState()
            opened = remember { mutableStateMapOf() }
            val readMore = remember {
                ReadMoreState(
                    openedSteps = { opened[it] ?: 0 },
                    expand = { opened[it] = (opened[it] ?: 0) + 1 },
                    canCollapse = { foldLongText }
                )
            }
            WuppTheme(themeMode = WuppThemeMode.AMOLED, assetManager = LocalContext.current.assets) {
                CompositionLocalProvider(LocalReadMore provides readMore, LocalWuppBubbleStyle provides style) {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 70.dp)
                    ) {
                        item(key = msg.id) {
                            MessageBubbleRow(
                                msg = msg,
                                isGroup = false,
                                showTail = true,
                                isFirstInCluster = !joinedToOthers,
                                isLastInCluster = !joinedToOthers,
                                ghostPlayedActive = false,
                                onClickEditBadge = {},
                                onManualSendPlayedReceipt = {},
                                onOpenMedia = {},
                                onLongPress = { longPresses += msg.id }
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun textNode(id: String): SemanticsNodeInteraction = composeRule.onNode(
        hasText("Story $id", substring = true) and
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
        useUnmergedTree = true
    )

    private fun layoutOf(id: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        textNode(id).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first()
    }

    private fun shownText(id: String) = layoutOf(id).layoutInput.text.text

    /** [local] is a point in the text; touch input counts from the part of it on screen. */
    private fun onScreen(id: String, local: Offset): Offset {
        val node = textNode(id).fetchSemanticsNode()
        return local + (node.positionInRoot - node.boundsInRoot.topLeft)
    }

    /** Scrolls so the bottom of the message sits at the bottom of the chat, as when it's the newest. */
    private fun toNewest() {
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(0) } }
        composeRule.waitForIdle()
    }

    private fun longPressLine(id: String, line: Int) {
        val layout = layoutOf(id)
        val at = Offset(layout.getLineLeft(line) + 30f, (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f)
        textNode(id).performTouchInput { longClick(onScreen(id, at)) }
        composeRule.waitForIdle()
    }

    @Test
    fun aLongPressOnTheLastLineOfATallMessageSelectsIt() {
        show(message("own", lines = 150))
        toNewest()
        val layout = layoutOf("own")
        assertTrue("the bubble is far taller than the screen", layout.size.height > 10_000)
        longPressLine("own", layout.lineCount - 1)
        assertEquals(listOf("own"), longPresses)
    }

    @Test
    fun aLongPressOnTheLastLineOfATallReceivedMessageSelectsIt() {
        show(message("theirs", lines = 150, fromMe = false))
        toNewest()
        longPressLine("theirs", layoutOf("theirs").lineCount - 1)
        assertEquals(listOf("theirs"), longPresses)
    }

    @Test
    fun aLongPressOnTheFirstLineStillSelectsIt() {
        show(message("top", lines = 150))
        // Scrolled all the way up to the start of the message.
        composeRule.runOnIdle { runBlocking { listState.scrollToItem(0, scrollOffset = 100_000) } }
        composeRule.waitForIdle()
        longPressLine("top", 0)
        assertEquals(listOf("top"), longPresses)
    }

    @Test
    fun readMoreKeepsOpeningAVeryLongMessageToTheEnd() {
        show(message("cow", lines = 500), foldLongText = true)
        readToTheEnd("cow")
    }

    @Test
    fun aLeafBubbleTakesTouchesToItsLastLine() {
        show(message("leaf", lines = 500), foldLongText = true, style = WuppBubbleStyle.LEAF)
        readToTheEnd("leaf")
        longPressLine("leaf", layoutOf("leaf").lineCount - 1)
        assertEquals(listOf("leaf"), longPresses)
    }

    @Test
    fun aStackBubbleJoinedToOthersTakesTouchesToItsLastLine() {
        show(
            message("stack", lines = 500, fromMe = false),
            foldLongText = true,
            style = WuppBubbleStyle.STACK,
            joinedToOthers = true
        )
        readToTheEnd("stack")
        longPressLine("stack", layoutOf("stack").lineCount - 1)
        assertEquals(listOf("stack"), longPresses)
    }

    /** Taps "Read more" on a 500-line message until the whole text shows, then goes to its end. */
    private fun readToTheEnd(id: String) {
        var taps = 0
        var shown = shownText(id).length
        while (shownText(id).contains("Read more")) {
            toNewest()
            val layout = layoutOf(id)
            val at = layout.layoutInput.text.text.lastIndexOf("Read more")
            textNode(id).performTouchInput { click(onScreen(id, layout.getBoundingBox(at + 2).center)) }
            composeRule.waitForIdle()
            taps++
            val now = shownText(id).length
            assertTrue("tap $taps opens more ($shown -> $now)", now > shown)
            shown = now
            assertTrue("stops after a sane number of taps", taps < 15)
        }
        assertTrue(shownText(id).contains("500. Cows are gentle"))
        assertTrue("needed several steps", taps >= 3)
        toNewest()
    }
}
