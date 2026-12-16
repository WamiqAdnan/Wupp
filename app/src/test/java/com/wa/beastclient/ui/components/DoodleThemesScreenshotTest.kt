package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The chat doodle in Light, Dark and AMOLED (B6). Screenshots go to
 * app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DoodleThemesScreenshotTest(private val mode: WuppThemeMode) {

    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(
            arrayOf<Any>(WuppThemeMode.LIGHT),
            arrayOf<Any>(WuppThemeMode.DARK),
            arrayOf<Any>(WuppThemeMode.AMOLED)
        )
    }

    @Test
    fun doodleShowsInEveryMainTheme() {
        RuntimeEnvironment.setQualifiers("en-w360dp-h720dp-xxhdpi")
        // Rendered up front, as the app does at start, so the first frame has it.
        DoodleTiles.get(3f)
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                DoodleBackground(
                    modifier = Modifier.fillMaxSize(),
                    wallpaperUriOverride = "",
                    wallpaperDimOverride = 0f,
                    showDoodleOverride = true
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
                    ) {
                        Box(
                            Modifier
                                .background(colors.incomingBubble, RoundedCornerShape(WuppRadius.Large))
                                .padding(10.dp)
                        ) { Text("Hey, are we still on for tonight?", color = colors.textPrimary) }
                        Box(
                            Modifier
                                .align(Alignment.End)
                                .background(colors.outgoingBubble, RoundedCornerShape(WuppRadius.Large))
                                .padding(10.dp)
                        ) { Text("Yes! See you at 8", color = colors.textPrimary) }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/chat_doodle_${mode.storageKey}.png")
    }
}
