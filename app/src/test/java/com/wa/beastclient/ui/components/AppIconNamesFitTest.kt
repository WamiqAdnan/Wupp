package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.wa.beastclient.core.appicon.AppIcon
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every icon name fits under its icon on a narrow phone, in each app language and in large text. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class AppIconNamesFitTest(private val locale: String, private val fontScale: Float) {
    @get:Rule
    val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}_fontScale={1}")
        fun params(): List<Array<Any>> = listOf("en", "ar", "es", "fr", "it", "tr").flatMap { lang ->
            listOf(arrayOf<Any>(lang, 1f), arrayOf<Any>(lang, 1.5f))
        }
    }

    @Test
    fun namesAreNeverCutOff() {
        RuntimeEnvironment.setQualifiers("$locale-w320dp-h640dp-xxhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        val names = AppIcon.entries.map { RuntimeEnvironment.getApplication().getString(it.label) }
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.LIGHT, assetManager = LocalContext.current.assets) {
                // 320 dp screen, less the page and card padding around the picker.
                Box(Modifier.width(272.dp)) { AppIconPicker(selected = AppIcon.CLASSIC, onSelect = {}) }
            }
        }
        names.forEach { name ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(name).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("\"$name\" is cut off", layouts.single().hasVisualOverflow)
        }
    }
}
