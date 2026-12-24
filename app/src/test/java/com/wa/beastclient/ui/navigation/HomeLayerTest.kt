package com.wa.beastclient.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.wa.beastclient.ui.motion.WuppMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The chat list stays built while a chat covers it, but asleep. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-xhdpi")
class HomeLayerTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val backStack = mutableStateListOf<NavKey>(WuppRoute.Home)
    private var built = 0
    private var alive = 0
    private var homeBacks = 0
    private var fieldFocused = false
    private lateinit var homeLifecycle: Lifecycle
    private val field = FocusRequester()

    private fun show(rtl: Boolean = false) = composeRule.setContent {
        Box(Modifier.fillMaxSize()) {
            val layer = remember { HomeLayerState() }
            HomeLayer(layer, covered = backStack.size > 1, isRtl = rtl) {
                homeLifecycle = LocalLifecycleOwner.current.lifecycle
                DisposableEffect(Unit) { built++; alive++; onDispose { alive-- } }
                BackHandler { homeBacks++ }
                Box(Modifier.fillMaxSize().clickable { WuppBackStackOps.openChat(backStack, "a@s.whatsapp.net") }) {
                    Text("Chats")
                }
                BasicTextField("", {}, Modifier.focusRequester(field).onFocusChanged { fieldFocused = it.isFocused })
            }
            NavDisplay(
                backStack = backStack,
                onBack = { WuppBackStackOps.popBack(backStack) },
                transitionSpec = { WuppMotion.push(rtl, false) },
                popTransitionSpec = { WuppMotion.pop(rtl, false) },
                predictivePopTransitionSpec = { WuppMotion.predictivePop(rtl, false) },
                entryProvider = entryProvider {
                    entry<WuppRoute.Home> { HomeSlideAnchor(layer, LocalNavAnimatedContentScope.current.transition, false) }
                    entry<WuppRoute.Chat> { Box(Modifier.fillMaxSize()) { Text("A chat") } }
                }
            )
        }
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun staysBuiltAndAsleepUnderAChat() {
        show()
        composeRule.onNodeWithText("Chats").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(Lifecycle.State.RESUMED, homeLifecycle.currentState) }

        // The empty Home entry on top of it lets the tap through.
        composeRule.onNodeWithText("Chats").performClick()
        composeRule.onNodeWithText("A chat").assertIsDisplayed()
        composeRule.onNodeWithText("Chats").assertIsNotDisplayed()
        composeRule.runOnIdle {
            assertEquals(1, alive)
            assertEquals(Lifecycle.State.CREATED, homeLifecycle.currentState)
        }

        composeRule.runOnUiThread { WuppBackStackOps.popBack(backStack) }
        composeRule.onNodeWithText("Chats").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals("the list was built again", 1, built)
            assertEquals(Lifecycle.State.RESUMED, homeLifecycle.currentState)
        }
    }

    @Test
    fun backBelongsToTheChatOnTop() {
        show()
        composeRule.waitForIdle()
        back()
        composeRule.runOnIdle { assertEquals("Home's own back handler works", 1, homeBacks) }

        composeRule.onNodeWithText("Chats").performClick()
        composeRule.onNodeWithText("A chat").assertIsDisplayed()
        back()
        composeRule.onNodeWithText("Chats").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals("Home took the chat's back press", 1, homeBacks)
            assertEquals(listOf<NavKey>(WuppRoute.Home), backStack.toList())
        }
    }

    @Test
    fun aSearchBoxLeftFocusedLetsGoOfTheKeyboard() {
        show()
        composeRule.runOnIdle { field.requestFocus() }
        composeRule.runOnIdle { assertTrue(fieldFocused) }
        composeRule.runOnUiThread { WuppBackStackOps.openChat(backStack, "a@s.whatsapp.net") }
        composeRule.onNodeWithText("A chat").assertIsDisplayed()
        composeRule.runOnIdle { assertFalse(fieldFocused) }
    }

    @Test
    fun worksRightToLeft() {
        show(rtl = true)
        composeRule.onNodeWithText("Chats").performClick()
        composeRule.onNodeWithText("Chats").assertIsNotDisplayed()
        composeRule.runOnUiThread { WuppBackStackOps.popBack(backStack) }
        composeRule.onNodeWithText("Chats").assertIsDisplayed()
    }

    @Test
    fun isLetGoWhenADialogWasOpenInIt() {
        assertTrue("in front", keepsHomeBuilt(covered = false, wasShown = false, windowFocused = false))
        assertTrue(keepsHomeBuilt(covered = true, wasShown = true, windowFocused = true))
        // The dialog would stay up over the chat.
        assertFalse(keepsHomeBuilt(covered = true, wasShown = true, windowFocused = false))
        // Started straight into a chat: no point building the list under it.
        assertFalse(keepsHomeBuilt(covered = true, wasShown = false, windowFocused = true))
    }

    @Test
    fun wakesUpInSteps() {
        assertEquals(Lifecycle.State.CREATED, homeLifecycleFor(shown = false, settled = false))
        assertEquals(Lifecycle.State.STARTED, homeLifecycleFor(shown = true, settled = false))
        assertEquals(Lifecycle.State.RESUMED, homeLifecycleFor(shown = true, settled = true))
    }
}
