package com.wa.beastclient.ui.screens

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.MessageReactionEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * #810: photos sent together share one bubble, but each one takes its own reaction and shows it.
 * Real touches on the whole chat screen, with a real database behind it.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-xhdpi")
class AlbumReactionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val dao get() = WaUiDatabase.getInstance(app).waDao()
    private lateinit var ui: ChatScreenState

    private val inDialog = hasAnyAncestor(isDialog())
    private val inBar = hasAnyAncestor(isPopup())
    private val longPressable = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)

    /** A chat holding one album of [count] photos: "[name]0" is the oldest, the last one the newest. */
    private fun openChatWithAlbum(name: String, count: Int, reactions: List<Triple<Int, String, String>> = emptyList()) {
        // Its own number per test: they may share one database.
        val sara = "1555020${name.sumOf { it.code }}@s.whatsapp.net"
        val now = System.currentTimeMillis()
        runBlocking {
            dao.upsertChat(ChatEntity(jid = sara, name = "Sara Malik", lastMessageTimestamp = now, lastMessagePreview = "Photo"))
            repeat(count) { i ->
                dao.upsertMessage(
                    MessageEntity(
                        id = "$name$i", chatJid = sara, senderJid = sara, senderName = "Sara",
                        timestamp = now - (count - i) * 1_000L, body = "", msgType = "IMAGE", mimeType = "image/png",
                        deliveryStatus = "READ", mediaWidth = 128, mediaHeight = 64,
                        localMediaPath = picture("$name$i", i), albumParentId = "album-$name"
                    )
                )
            }
            reactions.forEach { (photo, who, emoji) ->
                dao.applyReaction("$name$photo", who.ifEmpty { sara }, emoji, now)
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
        // Some pop-ups animate for as long as they're open, so the clock moves by hand from here.
        composeRule.mainClock.autoAdvance = false
        eventually("the album never showed up") { count(longPressable) >= minOf(count, 4) }
    }

    private fun picture(name: String, i: Int): String = File(folder.root, "$name.png").apply {
        val bitmap = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(COLORS[i % COLORS.size])
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.path

    private fun nodes(matcher: SemanticsMatcher): SemanticsNodeInteractionCollection = composeRule.onAllNodes(matcher)

    private fun count(matcher: SemanticsMatcher) = nodes(matcher).fetchSemanticsNodes().size

    private fun eventually(problem: String, done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (System.nanoTime() < end) {
            composeRule.mainClock.advanceTimeBy(50)
            // Lets the main thread run too: saving a reaction comes back to it.
            composeRule.waitForIdle()
            if (done()) return
            Thread.sleep(5)
        }
        assertTrue(problem, done())
    }

    private fun tap(matcher: SemanticsMatcher) {
        nodes(matcher).onFirst().performClick()
    }

    private fun mine(id: String): String? = runBlocking { dao.getMyReaction(id) }

    private fun openAlbumPage(count: Int) {
        tap(hasText("+${count - 4}"))
        eventually("the album page never opened") { count(hasText("$count photos and videos")) == 1 }
        eventually("the album page is empty") { count(longPressable and inDialog) >= 3 }
    }

    private fun longPressPhoto(index: Int) {
        nodes(longPressable and inDialog)[index].performTouchInput { longClick() }
        eventually("no reaction bar after a long press") { count(hasContentDescription("More reactions")) == 1 }
    }

    @Test
    fun theAlbumAddsUpTheReactionsOnAllItsPhotosAndOpensThePageThatSplitsThem() {
        // Neither is on the newest photo, the only one whose reactions used to show.
        openChatWithAlbum(
            "sum", 3,
            reactions = listOf(Triple(0, "", "❤️"), Triple(1, MessageReactionEntity.ME_ACTOR, "😂"))
        )
        eventually("the album doesn't show its reactions") { count(hasText("❤️😂 2")) == 1 }
        captureScreenRoboImage("build/outputs/roborazzi/album_reactions_chat.png")

        tap(hasText("❤️😂 2"))
        eventually("the album page never opened") { count(hasText("3 photos and videos")) == 1 }
        eventually("a photo doesn't show its own reaction") {
            count(hasText("❤️") and inDialog) == 1 && count(hasText("😂") and inDialog) == 1
        }
        captureScreenRoboImage("build/outputs/roborazzi/album_reactions_page.png")

        tap(hasText("❤️") and inDialog)
        eventually("a photo's reactions don't open") { count(hasText("1 reaction")) == 1 }
        composeRule.runOnIdle { assertEquals("sum0", ui.reactionDetailsTarget?.id) }
    }

    @Test
    fun aLongPressOnTheAlbumPageReactsToThatPhotoOnly() {
        openChatWithAlbum("one", 5)
        openAlbumPage(5)
        longPressPhoto(2)
        captureScreenRoboImage("build/outputs/roborazzi/album_reactions_bar.png")
        tap(hasText("👍") and inBar)
        eventually("the reaction wasn't kept") { mine("one2") == "👍" }
        listOf("one0", "one1", "one3", "one4").forEach { assertNull(it, mine(it)) }
        eventually("the photo doesn't show the reaction") { count(hasText("👍") and inDialog) == 1 }
        assertEquals("the bar closes", 0, count(hasContentDescription("More reactions")))

        // The same emoji again takes it back, like on any message.
        longPressPhoto(2)
        tap(hasText("👍") and inBar)
        eventually("the reaction wasn't taken back") { mine("one2") == null }
        eventually("the photo still shows it") { count(hasText("👍")) == 0 }
    }

    @Test
    fun theLastEmojiInTheBarOpensAllOfThemForThatPhoto() {
        openChatWithAlbum("any", 5)
        openAlbumPage(5)
        longPressPhoto(1)
        tap(hasContentDescription("More reactions"))
        eventually("the full emoji list never opened") { count(hasText("React with any emoji")) == 1 }
        composeRule.runOnIdle { assertEquals("any1", ui.mediaReactionPickerTarget?.id) }
    }

    @Test
    fun aPhotoInFullScreenShowsItsReaction() {
        openChatWithAlbum("full", 5)
        openAlbumPage(5)
        nodes(longPressable and inDialog)[0].performClick()
        eventually("the photo never opened") { count(hasText("🙏")) == 1 }
        tap(hasText("👍"))
        eventually("the reaction wasn't kept") { mine("full0") == "👍" }
        // The button, the pill above it, and the pill on the album page behind.
        eventually("the photo doesn't show the reaction") { count(hasText("👍") and inDialog) == 3 }
        captureScreenRoboImage("build/outputs/roborazzi/album_reactions_full_screen.png")

        tap(hasContentDescription("More") and inDialog)
        eventually("no 'Add reaction' in the menu") { count(hasText("Add reaction")) == 1 }
        tap(hasText("Add reaction"))
        eventually("the full emoji list never opened") { count(hasText("React with any emoji")) == 1 }
        composeRule.runOnIdle { assertEquals("full0", ui.mediaReactionPickerTarget?.id) }
    }

    @Test
    fun theReactionBarStaysOnScreen() {
        val place = OnPhotoPosition(gapPx = 16, topPx = 60)
        val window = IntSize(1_000, 2_000)
        val bar = IntSize(700, 100)
        fun at(top: Int, bottom: Int) =
            place.calculatePosition(IntRect(20, top, 980, bottom), window, LayoutDirection.Ltr, bar)

        assertEquals("on the photo, at its top", IntOffset(150, 1_016), at(1_000, 1_500))
        assertEquals("the top of the photo is scrolled away", IntOffset(150, 60), at(-900, 1_100))
        assertEquals("only the top of the photo shows", IntOffset(150, 1_884), at(1_950, 2_400))
        assertEquals(
            "a bar as wide as the phone starts at the edge",
            16,
            place.calculatePosition(IntRect(20, 500, 980, 900), window, LayoutDirection.Rtl, IntSize(990, 100)).x
        )
    }

    private companion object {
        val COLORS = intArrayOf(0xFF7986CB.toInt(), 0xFF4DB6AC.toInt(), 0xFFFFB74D.toInt(), 0xFFE57373.toInt(), 0xFF9575CD.toInt())
    }
}
