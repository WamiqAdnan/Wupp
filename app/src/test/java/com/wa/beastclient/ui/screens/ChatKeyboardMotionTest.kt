package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The emoji panel and the keyboard trading places without the message box jumping. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w411dp-h891dp-mdpi")
class ChatKeyboardMotionTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class Bottom(px: Int) : WindowInsets {
        var px by mutableIntStateOf(px)
        override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getTop(density: Density) = 0
        override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getBottom(density: Density) = px
    }

    private val ime = Bottom(0)
    private val imeTarget = Bottom(0)
    private val keyboard = KeyboardSpace(ime, imeTarget, Bottom(0), Density(1f))
    private val ui = ChatScreenState(mutableStateOf(TextFieldValue("")), mutableStateOf(false))
    private var dockPx = -1

    private fun show() = composeRule.setContent {
        DockEffects(ui, true, false, false, null, MutableInteractionSource(), keyboard)
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.onSizeChanged { dockPx = it.height }) {
                EmojiDockSpace(ui, keyboard, desiredHeight = 300.dp) { Box(Modifier.fillMaxWidth().height(300.dp)) }
            }
        }
    }

    private fun moveKeyboard(px: Int) {
        composeRule.runOnUiThread { ime.px = px }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    @Test
    fun switchingToTheKeyboardKeepsTheMessageBoxStill() {
        ui.showEmojiPicker = true
        show()
        composeRule.runOnIdle { assertEquals(300, dockPx) }

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            ui.holdDockForIme = true
            ui.showEmojiPicker = false
            imeTarget.px = 300
        }
        for (px in listOf(1, 60, 140, 220, 299)) {
            moveKeyboard(px)
            assertEquals("panel and keyboard at $px", 300, dockPx + px)
            assertTrue("let go too early at $px", ui.holdDockForIme)
        }
        moveKeyboard(300)
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
        assertFalse(ui.holdDockForIme)
        assertEquals(0, dockPx)
    }

    @Test
    fun aKeyboardThatNeverComesLetsGoOfTheSpace() {
        ui.showEmojiPicker = true
        show()
        composeRule.runOnUiThread {
            ui.holdDockForIme = true
            ui.showEmojiPicker = false
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.runOnIdle {
            assertFalse(ui.holdDockForIme)
            assertEquals(0, dockPx)
        }
    }

    @Test
    fun thePanelMakesRoomForTheKeyboard() {
        assertEquals(300, emojiDockTargetPx(open = true, desiredPx = 300, keyboardPx = 0))
        assertEquals(100, emojiDockTargetPx(open = true, desiredPx = 300, keyboardPx = 200))
        assertEquals("a taller keyboard", 0, emojiDockTargetPx(open = true, desiredPx = 300, keyboardPx = 400))
        assertEquals(0, emojiDockTargetPx(open = false, desiredPx = 300, keyboardPx = 0))
    }
}
