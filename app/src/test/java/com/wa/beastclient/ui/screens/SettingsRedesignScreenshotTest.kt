package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup
import com.wa.beastclient.ui.components.ExpressiveSegmentedSliderRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedSwitchRow
import com.wa.beastclient.ui.icons.WuppGlyphs
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Rule
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of the redesigned Settings, built from the same rows and hero the app uses:
 * the main list, the Stealth page and the Chats page, in dark and light, plus Arabic (right to left).
 * Recorded on every CI run into app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SettingsRedesignScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun shoot(name: String, mode: WuppThemeMode, locale: String = "en", page: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("$locale-w411dp-h891dp-xxhdpi")
        composeRule.setContent {
            WuppTheme(themeMode = mode, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.appSurface)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    page()
                }
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/settings_$name.png")
    }

    @Composable
    private fun PageTitle(res: Int) {
        Text(
            text = stringResource(res),
            color = LocalWaColors.current.textPrimary,
            fontSize = WuppTextSize.DisplayLarge,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 38.sp,
            modifier = Modifier.padding(start = 4.dp, top = 6.dp)
        )
    }

    @Composable
    private fun MainList() {
        SettingsProfileRow(
            ownJid = "",
            profile = OwnProfileUi(pushName = "Alex Morgan", about = "Busy building things", phone = "+1 555 0100"),
            avatarPath = null,
            onClick = {},
            onQrClick = {}
        )
        ExpressiveSegmentedGroup(title = "") {
            Entry(WuppGlyphs.CatAccount, R.string.settings_category_account_label, stringResource(R.string.settings_page_account_sub))
            Entry(WuppGlyphs.CatPrivacy, R.string.chat_privacy, stringResource(R.string.settings_page_privacy_sub))
            Entry(WuppGlyphs.Ghost, R.string.settings_page_stealth, pluralStringResource(R.plurals.settings_page_stealth_count, 3, 3))
        }
        ExpressiveSegmentedGroup(title = "") {
            Entry(WuppGlyphs.CatAppearance, R.string.settings_page_chats, stringResource(R.string.settings_page_chats_sub))
            Entry(WuppGlyphs.Layout, R.string.settings_page_home, stringResource(R.string.settings_page_home_sub))
            Entry(WuppGlyphs.CatAlerts, R.string.first_install_setup_notifications, stringResource(R.string.settings_page_notifications_sub))
            Entry(WuppGlyphs.CatCalls, R.string.nav_calls, stringResource(R.string.settings_page_calls_sub))
            Entry(WuppGlyphs.Database, R.string.settings_page_storage, stringResource(R.string.settings_page_storage_sub))
        }
        ExpressiveSegmentedGroup(title = "") {
            Entry(WuppGlyphs.Language, R.string.settings_language_title, stringResource(R.string.language_system))
            Entry(WuppGlyphs.Bulb, R.string.settings_page_help, stringResource(R.string.settings_page_help_sub))
            Entry(
                WuppGlyphs.CatUpdates,
                R.string.settings_page_updates,
                stringResource(R.string.home_new_update_available, "v1.1.3-pre.3"),
                dot = true
            )
        }
    }

    @Composable
    private fun Entry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, subtitle: String, dot: Boolean = false) {
        ExpressiveSegmentedActionRow(
            icon = icon,
            title = stringResource(title),
            subtitle = subtitle,
            showDot = dot,
            onClick = {}
        )
    }

    @Composable
    private fun Switch(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, on: Boolean) {
        ExpressiveSegmentedSwitchRow(
            icon = icon,
            title = stringResource(title),
            checked = on,
            onCheckedChange = {},
            onInfoClick = {}
        )
    }

    @Composable
    private fun StealthPage() {
        PageTitle(R.string.settings_page_stealth)
        StealthOfflineHero(checked = false, onCheckedChange = {})
        ExpressiveSegmentedGroup(title = stringResource(R.string.settings_group_others_see)) {
            Switch(WuppGlyphs.Ghost, R.string.home_ghost_mode_freeze_last_seen, true)
            Switch(WuppGlyphs.TickSlash, R.string.home_hide_read_receipts, true)
            Switch(WuppGlyphs.ReplyTick, R.string.home_blue_ticks_after_reply, false)
            Switch(WuppGlyphs.HeadphonesSlash, R.string.home_hide_played_receipts, false)
            Switch(WuppGlyphs.TypingBubble, R.string.home_hide_typing_amp_recording, true)
        }
        ExpressiveSegmentedGroup(title = stringResource(R.string.settings_group_wupp_keeps)) {
            Switch(WuppGlyphs.TrashRestore, R.string.home_anti_delete_messages_amp_statuses, true)
            Switch(WuppGlyphs.Hourglass, R.string.home_disappearing_message_immunity, false)
        }
        Text(
            text = stringResource(R.string.settings_stealth_footer),
            color = LocalWaColors.current.textSecondary,
            fontSize = WuppTextSize.BodySmall,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }

    @Composable
    private fun ChatsPage() {
        PageTitle(R.string.settings_page_chats)
        ExpressiveSegmentedGroup(title = stringResource(R.string.settings_group_display)) {
            Entry(WuppGlyphs.Wallpaper, R.string.settings_wallpaper_title, stringResource(R.string.home_wallpaper_none))
            ExpressiveSegmentedSliderRow(
                icon = WuppGlyphs.FontSize,
                title = stringResource(R.string.settings_font_size_title),
                valueLabel = stringResource(R.string.whats_app_settings_medium),
                value = 1f,
                valueRange = 0.85f..1.25f,
                steps = 7,
                onValueChange = {}
            )
            Entry(WuppGlyphs.ReactionAdd, R.string.settings_reactions_title, "👍  ❤️  😂  😮  😢  🙏")
            Switch(WuppGlyphs.Typeface, R.string.settings_system_font_title, false)
        }
        ExpressiveSegmentedGroup(title = stringResource(R.string.settings_group_message_bar)) {
            Switch(WuppGlyphs.EnterKey, R.string.settings_enter_sends_title, false)
            Switch(WuppGlyphs.AttachCamera, R.string.settings_composer_swap_camera_title, true)
            Switch(WuppGlyphs.StickerCheck, R.string.settings_confirm_sticker_title, true)
        }
    }

    @Test
    fun mainListDark() = shoot("1_main_dark", WuppThemeMode.AMOLED) { MainList() }

    @Test
    fun mainListLight() = shoot("1_main_light", WuppThemeMode.LIGHT) { MainList() }

    @Test
    fun mainListArabic() = shoot("1_main_ar_dark", WuppThemeMode.AMOLED, locale = "ar") { MainList() }

    @Test
    fun stealthDark() = shoot("2_stealth_dark", WuppThemeMode.AMOLED) { StealthPage() }

    @Test
    fun stealthLight() = shoot("2_stealth_light", WuppThemeMode.LIGHT) { StealthPage() }

    @Test
    fun chatsDark() = shoot("3_chats_dark", WuppThemeMode.AMOLED) { ChatsPage() }

    @Test
    fun chatsLight() = shoot("3_chats_light", WuppThemeMode.LIGHT) { ChatsPage() }
}
