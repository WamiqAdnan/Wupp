package com.wa.beastclient.ui.navigation

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Verifies Part C3 N1 press-down prewarm: inside a scrollable LazyColumn, touching a chat row
 * fires prewarm immediately on finger-down (before finger-up and before clickable's 100 ms
 * TapIndicationDelay) without consuming the click.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ChatPrewarmOnPressDownTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun prewarmsImmediatelyOnFingerDownInsideLazyColumnWithoutBlockingClick() {
        val prewarmed = mutableListOf<String>()
        var clicked = false
        val jid = "15550001234@s.whatsapp.net"

        composeRule.setContent {
            CompositionLocalProvider(LocalChatPrewarm provides { prewarmed += it }) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .testTag("chat_row")
                                .prewarmChatOnPressDown(jid)
                                .clickable { clicked = true }
                        )
                    }
                }
            }
        }

        // Finger down ONLY — prewarm must fire immediately before finger lifts.
        composeRule.onNodeWithTag("chat_row").performTouchInput {
            down(center)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(jid), prewarmed)
        assertFalse("Click must not have fired before finger lifts", clicked)

        // Finger lifts — click still fires normally.
        composeRule.onNodeWithTag("chat_row").performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Click must still fire after press-down prewarm", clicked)
    }

    @Test
    fun disabledPrewarmDoesNotFireOnFingerDown() {
        val prewarmed = mutableListOf<String>()
        val jid = "15550005678@s.whatsapp.net"

        composeRule.setContent {
            CompositionLocalProvider(LocalChatPrewarm provides { prewarmed += it }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("disabled_row")
                        .prewarmChatOnPressDown(jid, enabled = false)
                )
            }
        }

        composeRule.onNodeWithTag("disabled_row").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()
        assertTrue(prewarmed.isEmpty())
    }
}
