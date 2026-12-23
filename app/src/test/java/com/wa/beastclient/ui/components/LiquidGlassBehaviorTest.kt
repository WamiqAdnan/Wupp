package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The glass buttons and the switch still do what plain ones do: taps, holds, drags and TalkBack. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class LiquidGlassBehaviorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(classic: Boolean = false, rtl: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.LIGHT, classicUi = classic, assetManager = LocalContext.current.assets) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) { content() }
            }
        }
    }

    @Composable
    private fun Toggle(start: Boolean = false, accept: Boolean = true, asked: (Boolean) -> Unit = {}) {
        var on by remember { mutableStateOf(start) }
        WuppSwitch(
            checked = on,
            onCheckedChange = {
                asked(it)
                if (accept) on = it
            },
            modifier = Modifier.testTag("switch")
        )
    }

    @Test
    fun tapTurnsTheSwitchOnAndOff() {
        show { Toggle() }
        val switch = composeRule.onNodeWithTag("switch")
        switch.assertIsOff().performClick()
        switch.assertIsOn().performClick()
        switch.assertIsOff()
        switch.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
    }

    @Test
    fun slidingTheThumbTurnsItOnOnce() {
        val asked = mutableListOf<Boolean>()
        show { Toggle { asked += it } }
        composeRule.onNodeWithTag("switch")
            .performTouchInput { swipe(centerLeft + Offset(6f, 0f), centerRight - Offset(2f, 0f), durationMillis = 200) }
            .assertIsOn()
        assertEquals(listOf(true), asked)
    }

    @Test
    fun slidingIsMirroredInRightToLeft() {
        show(rtl = true) { Toggle() }
        composeRule.onNodeWithTag("switch")
            .performTouchInput { swipe(centerRight - Offset(6f, 0f), centerLeft + Offset(2f, 0f), durationMillis = 200) }
            .assertIsOn()
    }

    @Test
    fun aRefusedChangeStaysOff() {
        val asked = mutableListOf<Boolean>()
        show { Toggle(accept = false) { asked += it } }
        composeRule.onNodeWithTag("switch")
            .performTouchInput { swipe(centerLeft + Offset(6f, 0f), centerRight - Offset(2f, 0f), durationMillis = 200) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("switch").assertIsOff()
        assertEquals(listOf(true), asked)
    }

    @Test
    fun disabledAndDisplayOnlySwitchesIgnoreTouches() {
        val asked = mutableListOf<Boolean>()
        show {
            WuppSwitch(checked = true, onCheckedChange = { asked += it }, enabled = false, modifier = Modifier.testTag("off-limits"))
            Box(Modifier.testTag("row")) { WuppSwitch(checked = true, onCheckedChange = null) }
        }
        composeRule.onNodeWithTag("off-limits").assertIsNotEnabled().performTouchInput { click() }
        // With no handler the row is what TalkBack and touches talk to, not the switch.
        composeRule.onNodeWithTag("row", useUnmergedTree = true).assert(isToggleable().not())
        assertEquals(emptyList<Boolean>(), asked)
    }

    @Test
    fun classicKeepsAWorkingSwitch() {
        show(classic = true) { Toggle() }
        composeRule.onNodeWithTag("switch").performClick().assertIsOn()
    }

    private fun sliderWorks(classic: Boolean, rtl: Boolean) {
        var value by mutableStateOf(10f)
        val finished = mutableListOf<Float>()
        show(classic, rtl) {
            WuppSlider(
                value = value,
                onValueChange = { value = it },
                onValueChangeFinished = { finished += value },
                valueRange = 10f..20f,
                steps = 9,
                modifier = Modifier.testTag("slider")
            )
        }
        val slider = composeRule.onNodeWithTag("slider")
        slider.assertRangeInfoEquals(ProgressBarRangeInfo(10f, 10f..20f, 9))
        slider.performTouchInput {
            val (from, to) = if (rtl) centerRight to centerLeft else centerLeft to centerRight
            swipe(from + (to - from) * 0.06f, to, durationMillis = 300)
        }
        composeRule.waitForIdle()
        assertEquals(20f, value, 0.01f)
        assertEquals("finished once, with the last value", listOf(20f), finished)

        // TalkBack's volume-key steps, landing on whole numbers.
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(14.2f) }
        composeRule.waitForIdle()
        assertEquals(14f, value, 0.01f)
    }

    @Test
    fun sliderDragsAndSteps() = sliderWorks(classic = false, rtl = false)

    @Test
    fun sliderIsMirroredInRightToLeft() = sliderWorks(classic = false, rtl = true)

    @Test
    fun classicSliderDragsAndSteps() = sliderWorks(classic = true, rtl = false)

    @Test
    fun glassMenuOpensAndItsRowsWork() = menuWorks(classic = false)

    @Test
    fun classicMenuOpensAndItsRowsWork() = menuWorks(classic = true)

    private fun menuWorks(classic: Boolean) {
        var open by mutableStateOf(true)
        var picked = 0
        show(classic) {
            val glass = rememberWuppBackdropState()
            Box(if (classic) Modifier else Modifier.wuppBackdropSource(glass)) { Text("Chat") }
            Box {
                WuppGlassMenu(expanded = open, onDismissRequest = { open = false }, backdropState = glass) {
                    DropdownMenuItem(
                        text = { Text("Wallpaper") },
                        onClick = {
                            picked++
                            open = false
                        }
                    )
                }
            }
        }
        composeRule.onNodeWithText("Wallpaper").performClick()
        composeRule.onNodeWithText("Wallpaper").assertDoesNotExist()
        assertEquals(1, picked)
    }

    @Test
    fun buttonsAnswerTapsAndHolds() {
        val calls = mutableListOf<String>()
        show {
            androidx.compose.foundation.layout.Column {
                WuppGlassBackButton({ calls += "back" }, "Back", badge = "3")
                WuppGlassCapsule {
                    GlassCapsuleAction({ calls += "video" }, "Video call", Icons.Rounded.Videocam)
                    GlassCapsuleAction({ calls += "voice" }, "Voice call", Icons.Rounded.Call)
                }
                WuppGlassHoldButton({ calls += "photo" }, { calls += "film" }, Modifier.testTag("camera")) { Text("c") }
                WuppGlassCircleButton({ calls += "round" }, "Round", imageVector = Icons.Rounded.Call)
                WuppGlassCircleButton({ calls += "never" }, "Disabled", imageVector = Icons.Rounded.Call, enabled = false)
                WuppGlassMediaButton({ calls += "media" }, Modifier.testTag("media")) { Text("m") }
            }
        }
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Video call").performClick()
        composeRule.onNodeWithContentDescription("Voice call").performClick()
        composeRule.onNodeWithTag("camera").performTouchInput { click() }
        composeRule.onNodeWithTag("camera").performTouchInput { longClick() }
        composeRule.onNodeWithContentDescription("Round").performClick()
        composeRule.onNodeWithContentDescription("Disabled").performTouchInput { click() }
        composeRule.onNodeWithTag("media").performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(listOf("back", "video", "voice", "photo", "film", "round", "media"), calls)
    }
}
