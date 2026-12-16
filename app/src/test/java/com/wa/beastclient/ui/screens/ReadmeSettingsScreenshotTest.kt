package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup
import com.wa.beastclient.ui.components.ExpressiveSegmentedSliderRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedSwitchRow
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.icons.WuppGlyphs
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * README screenshots of Settings: the real setting rows, icons and labels from the app,
 * section by section, in the dark theme. No account involved.
 *
 * Refresh with:
 *   gradle :app:testDebugUnitTest --tests "*ReadmeSettingsScreenshotTest" -Proborazzi.record=true
 * then copy app/build/outputs/roborazzi/readme_settings_*.png into assets/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ReadmeSettingsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun phoneSize() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h891dp-xxhdpi")
    }

    private enum class Chip(val label: Int, val icon: ImageVector, val tint: Color?) {
        ALL(R.string.settings_category_all_label, WuppGlyphs.CatAll, null),
        PRIVACY(R.string.chat_privacy, WuppGlyphs.CatPrivacy, Color(0xFF38BDF8)),
        CALLS(R.string.nav_calls, WuppGlyphs.CatCalls, Color(0xFF10B981)),
        APPEARANCE(R.string.settings_category_appearance_label, WuppGlyphs.CatAppearance, Color(0xFFA855F7)),
        UPDATES(R.string.settings_category_updates_label, WuppGlyphs.CatUpdates, Color(0xFF06B6D4))
    }

    /** Settings header, search, category chips and the nav bar, around one section. */
    @Composable
    private fun SettingsFrame(selected: Chip, content: @Composable ColumnScope.() -> Unit) {
        val colors = LocalWaColors.current
        Box(modifier = Modifier.fillMaxSize().background(colors.appSurface)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.height(36.dp))
                Text(
                    stringResource(R.string.nav_settings),
                    color = colors.textPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                IosInlineSearchBar(query = "", onQueryChange = {}, placeholder = "Search settings")
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // The chip strip scrolls in the app; show the picked chip first, then its neighbours.
                    (listOf(selected) + Chip.entries.filter { it != selected }).take(3).forEach { chip ->
                        val tint = chip.tint ?: colors.accentGreen
                        val on = chip == selected
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (on) tint.copy(alpha = 0.16f) else Color.Transparent)
                                .border(1.dp, if (on) tint.copy(alpha = 0.55f) else colors.textSecondary.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(chip.icon, null, tint = if (on) tint else colors.textSecondary, modifier = Modifier.size(16.dp))
                            Text(stringResource(chip.label), color = if (on) tint else colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Column(modifier = Modifier.padding(horizontal = 16.dp), content = content)
            }
            WuppGlassNavBar(currentTab = 3, unreadChatsCount = 3, onSelectTab = {}, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }

    private fun shoot(name: String, selected: Chip, content: @Composable ColumnScope.() -> Unit) {
        composeRule.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED, assetManager = LocalContext.current.assets) {
                SettingsFrame(selected, content)
            }
        }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/readme_settings_$name.png")
    }

    @Composable
    private fun Switch(icon: ImageVector, title: Int, on: Boolean, pos: ExpressiveSegmentPosition = ExpressiveSegmentPosition.MIDDLE, subtitle: Int = 0) =
        ExpressiveSegmentedSwitchRow(
            icon = icon,
            title = stringResource(title),
            subtitle = if (subtitle != 0) stringResource(subtitle) else "",
            checked = on,
            onCheckedChange = {},
            position = pos,
            onInfoClick = {}
        )

    @Composable
    private fun Action(icon: ImageVector, title: Int, pos: ExpressiveSegmentPosition = ExpressiveSegmentPosition.MIDDLE, subtitle: String = "", badge: String? = null) =
        ExpressiveSegmentedActionRow(icon = icon, title = stringResource(title), subtitle = subtitle, badgeText = badge, position = pos, onClick = {})

    @Test
    fun privacy() = shoot("privacy", Chip.PRIVACY) {
        ExpressiveSegmentedGroup(title = stringResource(R.string.home_privacy_stealth_amp_security)) {
            Switch(WuppGlyphs.Airplane, R.string.home_offline_mode_pause_sync, false, ExpressiveSegmentPosition.TOP)
            Switch(WuppGlyphs.Ghost, R.string.home_ghost_mode_freeze_last_seen, true)
            Switch(WuppGlyphs.GhostSwap, R.string.ghost_profiles_title, false)
            Switch(WuppGlyphs.TickSlash, R.string.home_hide_read_receipts, true)
            Switch(WuppGlyphs.ReplyTick, R.string.home_blue_ticks_after_reply, true)
            Switch(WuppGlyphs.HeadphonesSlash, R.string.home_hide_played_receipts, true)
            Switch(WuppGlyphs.TypingBubble, R.string.home_hide_typing_amp_recording, true)
            Switch(WuppGlyphs.TrashRestore, R.string.home_anti_delete_messages_amp_statuses, true)
            Switch(WuppGlyphs.Hourglass, R.string.home_disappearing_message_immunity, false)
            Switch(Icons.AutoMirrored.Rounded.Forward, R.string.home_hide_forwarded_flag, false)
            Switch(WuppGlyphs.NameTag, R.string.home_hide_contact_names_in_chats, false, ExpressiveSegmentPosition.BOTTOM)
        }
    }

    @Test
    fun calls() = shoot("calls", Chip.CALLS) {
        ExpressiveSegmentedGroup(title = stringResource(R.string.nav_calls)) {
            Action(WuppGlyphs.CallSetup, R.string.home_in_app_calling_setup_amp_mode, ExpressiveSegmentPosition.TOP, badge = "Native VoIP")
            Switch(WuppGlyphs.Switches, R.string.call_backend_mode_smart_warm_title, true, subtitle = R.string.call_backend_mode_smart_warm_subtitle)
            Switch(WuppGlyphs.Switches, R.string.call_backend_mode_always_ready_title, false, subtitle = R.string.call_backend_mode_always_ready_subtitle)
            Switch(WuppGlyphs.RingHandoff, R.string.home_let_official_whatsapp_ring_instead, false)
            Switch(
                WuppGlyphs.PhoneQuestion,
                R.string.ui_whats_app_settings_silence_unknown_callers,
                true,
                subtitle = R.string.home_quietly_silence_unsaved_numbers_without_declining
            )
            Action(WuppGlyphs.PhoneShield, R.string.ui_home_anti_call_protection)
            Action(WuppGlyphs.PipTap, R.string.home_video_preview_tap_action)
            Switch(WuppGlyphs.Record, R.string.home_auto_record_in_app_calls, false, ExpressiveSegmentPosition.BOTTOM)
        }
    }

    @Test
    fun appearance() = shoot("appearance", Chip.APPEARANCE) {
        ExpressiveSegmentedGroup(title = stringResource(R.string.settings_section_appearance)) {
            Action(WuppGlyphs.Wallpaper, R.string.settings_wallpaper_title, ExpressiveSegmentPosition.TOP)
            Action(WuppGlyphs.Wallpaper, R.string.home_wallpaper_title, subtitle = stringResource(R.string.home_wallpaper_on))
            ExpressiveSegmentedSliderRow(
                icon = WuppGlyphs.FontSize,
                title = stringResource(R.string.settings_font_size_title),
                valueLabel = stringResource(R.string.whats_app_settings_medium),
                value = 1f,
                valueRange = 0.85f..1.25f,
                steps = 7,
                onValueChange = {}
            )
            ExpressiveSegmentedSliderRow(
                icon = WuppGlyphs.AttachSticker,
                title = stringResource(R.string.settings_sticker_size_title),
                valueLabel = stringResource(R.string.settings_sticker_size_value, 80),
                value = 120f,
                valueRange = 90f..200f,
                steps = 10,
                onValueChange = {}
            )
            Action(WuppGlyphs.ReactionAdd, R.string.emoji_style_title, subtitle = stringResource(R.string.emoji_style_noto))
            Switch(WuppGlyphs.EnterKey, R.string.settings_enter_sends_title, false)
            Switch(WuppGlyphs.AttachCamera, R.string.settings_composer_swap_camera_title, true)
            Switch(WuppGlyphs.AttachGallery, R.string.settings_composer_attach_inside_title, false)
            Action(WuppGlyphs.ReactionAdd, R.string.settings_reactions_title)
            Action(WuppGlyphs.Language, R.string.settings_language_title, ExpressiveSegmentPosition.BOTTOM)
        }
    }

    @Test
    fun updates() = shoot("updates", Chip.UPDATES) {
        ExpressiveSegmentedGroup(title = stringResource(R.string.home_updates_amp_github_support)) {
            Action(WuppGlyphs.UpdateArrow, R.string.home_check_for_updates, ExpressiveSegmentPosition.TOP)
            Switch(WuppGlyphs.Flask, R.string.home_receive_pre_release_updates, true)
            Action(WuppGlyphs.CloudUp, R.string.settings_backup_row_title, subtitle = stringResource(R.string.settings_backup_row_subtitle))
            Action(WuppGlyphs.CloudDown, R.string.settings_restore_row_title, subtitle = stringResource(R.string.settings_restore_row_subtitle))
            Action(WuppGlyphs.FeedbackStar, R.string.home_give_feedback, subtitle = stringResource(R.string.settings_help_feedback_sub))
            Action(WuppGlyphs.CommunityRing, R.string.home_join_telegram_community, subtitle = stringResource(R.string.home_chat_with_users_share_ideas_and))
            Action(WuppGlyphs.CodeBranch, R.string.home_github_repository, ExpressiveSegmentPosition.BOTTOM)
        }
    }
}
