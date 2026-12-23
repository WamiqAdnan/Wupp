package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.core.appicon.AppIcon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app icon picker (#675), and the icons as launchers draw them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class AppIconPickerScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var picked by mutableStateOf(AppIcon.CLASSIC)

    private fun show(mode: WuppThemeMode, locale: String, fontScale: Float = 1f) {
        RuntimeEnvironment.setQualifiers("$locale-w360dp-h640dp-xxhdpi")
        RuntimeEnvironment.setFontScale(fontScale)
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
                Box(Modifier.background(LocalWaColors.current.appSurface).padding(16.dp)) {
                    ExpressiveSegmentedGroup(
                        title = stringResource(R.string.app_icon_title),
                        footer = stringResource(R.string.app_icon_note)
                    ) {
                        ExpressiveSegmentedContainer(position = ExpressiveSegmentPosition.MIDDLE) {
                            AppIconPicker(
                                selected = picked,
                                onSelect = { picked = it },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun shoot(name: String) =
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/app_icon_picker_$name.png")

    @Test
    fun aTapPicksTheIcon() {
        show(WuppThemeMode.AMOLED, "en")
        composeRule.onNodeWithText("W Classic").assertIsSelected()
        composeRule.onNodeWithText("Parrot").performClick()
        composeRule.onNodeWithText("Parrot").assertIsSelected()
        assertEquals(AppIcon.PARROT, picked)
        shoot("dark")
    }

    @Test
    fun light() {
        show(WuppThemeMode.LIGHT, "en")
        shoot("light")
    }

    @Test
    fun arabicRunsRightToLeft() {
        show(WuppThemeMode.AMOLED, "ar")
        shoot("arabic")
    }

    @Test
    fun longNamesInLargeText() {
        show(WuppThemeMode.LIGHT, "fr", fontScale = 1.3f)
        shoot("french_large")
    }

    /** Row 1: launcher icons. Row 2: themed icons, where only the monochrome layer shows. */
    @Test
    fun launcherIcons() {
        RuntimeEnvironment.setQualifiers("xxhdpi")
        val context = RuntimeEnvironment.getApplication()
        val cell = 200
        val sheet = Bitmap.createBitmap(cell * AppIcon.entries.size, cell * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(0xFF33424A.toInt()) }
        AppIcon.entries.forEachIndexed { i, icon ->
            val entry = context.packageManager.getActivityInfo(
                icon.component(context),
                android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
            )
            val drawable = context.getDrawable(entry.icon) as AdaptiveIconDrawable
            val left = i * cell + 20
            drawable.setBounds(left, 20, left + 160, 180)
            drawable.draw(canvas)

            val themed = drawable.monochrome
            assertNotNull("$icon has no themed icon", themed)
            val tinted = AdaptiveIconDrawable(
                android.graphics.drawable.ColorDrawable(0xFFCFE3DA.toInt()),
                themed!!.mutate().apply { setTint(Color.rgb(0x1F, 0x44, 0x37)) }
            )
            tinted.setBounds(left, cell + 20, left + 160, cell + 180)
            tinted.draw(canvas)
        }
        sheet.captureRoboImage("build/outputs/roborazzi/app_icon_launcher_sheet.png")
    }
}
