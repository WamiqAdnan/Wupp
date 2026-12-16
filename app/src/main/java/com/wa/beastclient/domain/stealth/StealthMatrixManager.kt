package com.wa.beastclient.domain.stealth

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.format.DateFormat
import com.wa.beastclient.data.db.PrivacyRuleEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.settings.MapBackedPreferences
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.icons.WuppIconPack
import com.wa.beastclient.ui.theme.WuppAccentColor
import com.wa.beastclient.ui.theme.WuppBubbleStyle
import com.wa.beastclient.ui.theme.WuppClockFormat
import com.wa.beastclient.ui.theme.WuppFontStyle
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.colorsForTheme
import com.wa.beastclient.ui.theme.WuppTickStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject
import java.text.BreakIterator
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class AutoDownloadNetwork(@androidx.annotation.StringRes val labelRes: Int) {
    MOBILE(R.string.home_when_using_mobile_data),
    WIFI(R.string.home_when_connected_on_wi_fi),
    ROAMING(R.string.home_when_roaming);

    val label: String get() = appString(labelRes)
}

enum class CallBackendMode(val storageKey: String, @androidx.annotation.StringRes val titleRes: Int, @androidx.annotation.StringRes val subtitleRes: Int) {
    OFF("OFF", R.string.call_backend_mode_off_title, R.string.call_backend_mode_off_subtitle),
    SMART_WARM(
        "SMART_WARM",
        R.string.call_backend_mode_smart_warm_title,
        R.string.call_backend_mode_smart_warm_subtitle
    ),
    ALWAYS_READY(
        "ALWAYS_READY",
        R.string.call_backend_mode_always_ready_title,
        R.string.call_backend_mode_always_ready_subtitle
    );

    val title: String get() = appString(titleRes)

    val subtitle: String get() = appString(subtitleRes)

    companion object {
        fun fromStorageKey(raw: String?): CallBackendMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: ALWAYS_READY
    }
}

/** Where the "has read your message" pop-up shows: 1:1 chats, groups, both, or nowhere. */
enum class ReadPopupScope(
    val storageKey: String,
    @androidx.annotation.StringRes val titleRes: Int
) {
    BOTH("BOTH", R.string.settings_read_popup_scope_both),
    CHATS("CHATS", R.string.settings_read_popup_scope_chats),
    GROUPS("GROUPS", R.string.settings_read_popup_scope_groups),
    OFF("OFF", R.string.settings_read_popup_scope_off);

    val title: String get() = appString(titleRes)

    fun allows(isGroup: Boolean): Boolean = when (this) {
        BOTH -> true
        CHATS -> !isGroup
        GROUPS -> isGroup
        OFF -> false
    }

    companion object {
        fun fromStorageKey(raw: String?): ReadPopupScope =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: BOTH
    }
}

/** Whether the "has read your message" pop-up sits at the bottom or the top of the chat. */
enum class ReadPopupPosition(
    val storageKey: String,
    @androidx.annotation.StringRes val titleRes: Int
) {
    BOTTOM("BOTTOM", R.string.settings_read_popup_position_bottom),
    TOP("TOP", R.string.settings_read_popup_position_top);

    val title: String get() = appString(titleRes)

    companion object {
        fun fromStorageKey(raw: String?): ReadPopupPosition =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: BOTTOM
    }
}

enum class AntiCallMode(
    val storageKey: String,
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int,
    @androidx.annotation.StringRes val badgeLabelRes: Int
) {
    OFF("OFF", R.string.anti_call_mode_off_title, R.string.anti_call_mode_off_subtitle, R.string.anti_call_mode_off_badgelabel),
    SILENCE_UNSAVED(
        "SILENCE_UNSAVED",
        R.string.ui_whats_app_settings_silence_unknown_callers,
        R.string.anti_call_mode_silence_unsaved_subtitle,
        R.string.anti_call_mode_silence_unsaved_badgelabel
    ),
    SILENCE_ALL(
        "SILENCE_ALL",
        R.string.anti_call_mode_silence_all_title,
        R.string.anti_call_mode_silence_all_subtitle,
        R.string.anti_call_mode_silence_all_badgelabel
    ),
    REJECT_ALL(
        "REJECT_ALL",
        R.string.anti_call_mode_reject_all_title,
        R.string.anti_call_mode_reject_all_subtitle,
        R.string.anti_call_mode_reject_all_badgelabel
    ),
    REJECT_UNSAVED(
        "REJECT_UNSAVED",
        R.string.anti_call_mode_reject_unsaved_title,
        R.string.anti_call_mode_reject_unsaved_subtitle,
        R.string.anti_call_mode_reject_unsaved_badgelabel
    );

    val title: String get() = appString(titleRes)

    val subtitle: String get() = appString(subtitleRes)

    val badgeLabel: String get() = appString(badgeLabelRes)

    companion object {
        fun fromStorageKey(raw: String?): AntiCallMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: OFF
    }
}

enum class CallPipTapAction(
    val storageKey: String,
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val subtitleRes: Int
) {
    SWAP_LAYOUT(
        "SWAP_LAYOUT",
        R.string.call_pip_tap_action_swap_layout_title,
        R.string.call_pip_tap_action_swap_layout_subtitle
    ),
    FLIP_CAMERA(
        "FLIP_CAMERA",
        R.string.call_pip_tap_action_flip_camera_title,
        R.string.call_pip_tap_action_flip_camera_subtitle
    );

    val title: String get() = appString(titleRes)

    val subtitle: String get() = appString(subtitleRes)

    companion object {
        fun fromStorageKey(raw: String?): CallPipTapAction =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: SWAP_LAYOUT
    }
}

data class ChatWallpaperOverride(
    val uri: String = "",
    val dim: Float = 0.28f,
    val showDoodle: Boolean = true,
    val scale: Float = 1f,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f
)

/** Sticker size range in chats, in dp (#499). The default matches the old fixed size. */
const val STICKER_SIZE_MIN_DP = 90
const val STICKER_SIZE_DEFAULT_DP = 150
const val STICKER_SIZE_MAX_DP = 200

data class GlobalStealthConfig(
    val ghostPresence: Boolean = true,
    val ghostOutboundGuardPrompt: Boolean = false,
    val hideReadReceipts: Boolean = false,
    val blueTicksAfterReply: Boolean = false,
    val hidePlayedReceipts: Boolean = true,
    val hideTypingRecording: Boolean = true,
    val antiDeleteEnabled: Boolean = true,
    val disappearingImmunity: Boolean = true,
    /** Messages forwarded from Wupp go out as new messages, without WhatsApp's "Forwarded" label. */
    val hideForwardedFlag: Boolean = false,
    val themeMode: WuppThemeMode = WuppThemeMode.AMOLED,
    val accentColor: WuppAccentColor = WuppAccentColor.DEFAULT,
    val useSystemFont: Boolean = false,
    val quickReactionEmojis: List<String> = StealthMatrixManager.DEFAULT_QUICK_REACTIONS,
    val classicFlatLook: Boolean = false,
    /** Smooth mode: "auto" (on for lower-end phones), "on" or "off". See DevicePerformance. */
    val smoothMode: String = "auto",
    val statusVerticalLayout: Boolean = false,
    val alwaysShowContactBio: Boolean = true,
    val compactChatRows: Boolean = false,
    val showSecondsInTimestamps: Boolean = false,
    val highRefreshRate: Boolean = true,
    val clockFormat: WuppClockFormat = WuppClockFormat.SYSTEM,
    val hideHomeCameraShortcut: Boolean = false,
    /** Where the Meta AI button sits on Chats (#560): [META_AI_BUTTON_FAB], [META_AI_BUTTON_TOP] or [META_AI_BUTTON_OFF]. */
    val metaAiButtonPlace: String = StealthMatrixManager.META_AI_BUTTON_FAB,
    /** Take photos and videos inside Wupp (CameraX). Off = hand off to the phone's camera app. */
    val useInAppCamera: Boolean = true,
    val offlineMode: Boolean = false,
    val hideStealthStatusBadges: Boolean = false,
    val separateGroupsAndChats: Boolean = false,
    val separateChannelsTab: Boolean = false,
    val hideChannels: Boolean = false,
    val enterIsSend: Boolean = false,
    val chatFontScale: Float = 1.0f,
    /** How big stickers show in chats, in dp (#499). */
    val stickerSizeDp: Int = STICKER_SIZE_DEFAULT_DP,
    /** Emoji look in chats: an [com.wa.beastclient.data.emoji.EmojiStyle] key (#497). */
    val emojiStyle: String = "system",
    /** Chip the Chats tab opens on: ALL, UNREAD, FAVORITES or "list:<id>" (#537). */
    val defaultHomeFilter: String = "ALL",
    /** How long other people's statuses stay in Wupp, in hours (#574). Your own still go at 24. */
    val statusKeepHours: Int = StealthMatrixManager.STATUS_LIFETIME_HOURS,
    /** Emojis added to the big reaction grid with "Add to list" (#456), newest first. */
    val savedReactionEmojis: List<String> = emptyList(),
    /** Incoming call ringtone (#535): "" = the phone's ringtone, "silent", or a sound uri. */
    val callRingtoneUri: String = "",
    /** Composer: camera on the left, attach (+) on the right (#483). */
    val composerSwapCameraAndAttach: Boolean = false,
    /** Composer: attach (+) sits inside the message field, next to the sticker button (#483). */
    val composerAttachInsideField: Boolean = false,
    /** Adds a Privacy tile to the attach menu that opens this chat's privacy controls (#768). */
    val privacyInAttachMenu: Boolean = false,
    val notifyDmEnabled: Boolean = true,
    val notifyGroupEnabled: Boolean = true,
    val notifyShowPreview: Boolean = true,
    val notifyVibrateEnabled: Boolean = true,
    val defaultDisappearingSec: Int = 0,
    val appLanguage: String = LocaleHelper.LANG_SYSTEM,
    val chatWallpaperUri: String = "",
    val chatWallpaperDim: Float = 0.28f,
    val chatWallpaperShowDoodle: Boolean = true,
    val chatWallpaperScale: Float = 1f,
    val chatWallpaperOffsetX: Float = 0f,
    val chatWallpaperOffsetY: Float = 0f,
    val perChatWallpapers: Map<String, ChatWallpaperOverride> = emptyMap(),
    val perChatAutoDownload: Map<String, Int> = emptyMap(),
    val perChatTextDirection: Map<String, ChatTextDirection> = emptyMap(),
    val autoDownloadEnabled: Boolean = true,
    val autoDownloadMobileMask: Int = StealthMatrixManager.MEDIA_ALL,
    val autoDownloadWifiMask: Int = StealthMatrixManager.MEDIA_ALL,
    val autoDownloadRoamingMask: Int = StealthMatrixManager.MEDIA_NONE,
    val mediaVisibilityInGallery: Boolean = true,
    val hiddenGalleryJids: Set<String> = emptySet(),
    val visibleGalleryJids: Set<String> = emptySet(),
    val primaryLastSeenEpochMs: Long = System.currentTimeMillis(),
    val callBackendMode: CallBackendMode = CallBackendMode.ALWAYS_READY,
    val callPipTapAction: CallPipTapAction = CallPipTapAction.SWAP_LAYOUT,
    val suppressIncomingRingWhenOfficialInstalled: Boolean = false,
    val officialCallMuteConfirmed: Boolean = false,
    val antiCallMode: AntiCallMode = AntiCallMode.OFF,
    val pureBlackOled: Boolean = false,
    /** Switch between a light and a dark theme with the phone's own dark mode. */
    val followSystemTheme: Boolean = false,
    val dynamicMaterialYou: Boolean = false,
    val fontStyle: WuppFontStyle = WuppFontStyle.ROBO_CLEAN,
    val customFontPath: String = "",
    val bubbleCornerRadiusDp: Int = 15,
    val bubbleTails: Boolean = true,
    /** Tail on the first bubble's top corner (WhatsApp style) instead of the last bubble's bottom (#481). */
    val bubbleTailOnTop: Boolean = false,
    val bubbleStyle: WuppBubbleStyle = WuppBubbleStyle.AUTO,
    val tickStyle: WuppTickStyle = WuppTickStyle.AUTO,
    val iconPack: WuppIconPack = WuppIconPack.AUTO,
    val customOutgoingBubbleArgb: Long = 0L,
    val customIncomingBubbleArgb: Long = 0L,
    val vaultLockEnabled: Boolean = false,
    /** Ask for fingerprint, face or PIN before showing deleted and edited messages (#422). */
    val historyLockEnabled: Boolean = false,
    /** Clear deleted and edited messages each time Wupp is closed and opened again (#272). */
    val historyClearOnClose: Boolean = false,
    /** Ask for fingerprint, face or PIN before opening Storage & cache (#424). */
    val storageLockEnabled: Boolean = false,
    val autoRecordCalls: Boolean = false,
    val chatSoundsEnabled: Boolean = true,
    val readPopupScope: ReadPopupScope = ReadPopupScope.BOTH,
    val readPopupPosition: ReadPopupPosition = ReadPopupPosition.BOTTOM,
    val localContactFallbackEnabled: Boolean = true,
    val preferPhonebookContactNames: Boolean = false,
    val hideChatContactNames: Boolean = false,
    val hideChatProfilePictures: Boolean = false,
    val chatPreviewOnLongPress: Boolean = false,
    /** Statuses move on by themselves; off = each one stays until you tap (#363). */
    val statusAutoAdvance: Boolean = true,
    /** Hide statuses from muted chats on the Updates tab and status viewer. */
    val hideMutedStatuses: Boolean = true,
    /** Normalized JIDs whose status updates are explicitly muted in Wupp. */
    val mutedStatusJids: Set<String> = emptySet(),
    /** Auto-archive contact profile pictures into the Media Vault on app open. */
    val avatarVaultAutoFetchEnabled: Boolean = true,
    /** When true, only selected contacts' profile pictures are auto-fetched on app open. */
    val avatarVaultSelectedOnly: Boolean = false,
    /** Canonical JIDs of contacts selected for avatar vault auto-fetch when selected-only is active. */
    val avatarVaultSelectedJids: Set<String> = emptySet(),
    /** Canonical JIDs of contacts excluded from avatar vault auto-fetch and live change archiving. */
    val avatarVaultExcludedJids: Set<String> = emptySet(),
    /** Ask before a tapped sticker is sent (#267). */
    val confirmStickerSend: Boolean = false,
    /** Bundle chat notifications under one summary, like the official app (#351). */
    val groupMessageNotifications: Boolean = true,
    /** Shows the Ghost/Visible quick switch on the Chats screen (#315). */
    val ghostProfilesEnabled: Boolean = false,
    /** Which saved privacy profile is live: false = Ghost, true = Visible (#315). */
    val ghostProfileVisibleActive: Boolean = false,
    val ghostProfileGhostMask: Int = GhostProfiles.DEFAULT_GHOST_MASK,
    val ghostProfileVisibleMask: Int = GhostProfiles.DEFAULT_VISIBLE_MASK,
    /** Extra pins kept only in Wupp once WhatsApp's 3 synced pins are used. jid -> pinned at (#352). */
    val localPinnedChats: Map<String, Long> = emptyMap(),
    /** Chats where names are hidden even with the global switch off (#388). */
    val perChatHideNames: Set<String> = emptySet(),
    /** Chats where profile pictures are hidden even with the global switch off (#388). */
    val perChatHideDps: Set<String> = emptySet(),
    /** Chats left out of Message History: deletes and edits there behave like WhatsApp (#403). */
    val historyExcludedChats: Set<String> = emptySet(),
    /** Picture behind the Home lists ("file:" path in app storage), empty for none (#388). */
    val homeWallpaperUri: String = "",
    /** How much the Home wallpaper is darkened, 0..0.8. */
    val homeWallpaperDim: Float = 0.35f,
    /** Home wallpaper blur in dp, 0..24 (Android 12+). */
    val homeWallpaperBlur: Float = 0f
) {
    fun hidesNamesIn(chatJid: String): Boolean = hideChatContactNames || chatJid in perChatHideNames
    fun hidesDpsIn(chatJid: String): Boolean = hideChatProfilePictures || chatJid in perChatHideDps
    /** Keeps deleted and edited messages for this chat (Message History). */
    fun keepsHistoryFor(chatJid: String): Boolean = antiDeleteEnabled && chatJid !in historyExcludedChats
}

/**
 * Two saved sets of the main privacy switches you can flip between in one tap (#315).
 * Switching saves the live switches into the profile you leave and loads the other one, so
 * changes made in Settings while a profile is live are remembered for that profile.
 */
object GhostProfiles {
    const val GHOST = 1
    const val GUARD_PROMPT = 2
    const val HIDE_READ = 4
    const val HIDE_PLAYED = 8
    const val HIDE_TYPING = 16
    const val DEFAULT_GHOST_MASK = GHOST or HIDE_READ or HIDE_PLAYED or HIDE_TYPING
    const val DEFAULT_VISIBLE_MASK = 0

    fun maskOf(c: GlobalStealthConfig): Int =
        (if (c.ghostPresence) GHOST else 0) or
            (if (c.ghostOutboundGuardPrompt) GUARD_PROMPT else 0) or
            (if (c.hideReadReceipts) HIDE_READ else 0) or
            (if (c.hidePlayedReceipts) HIDE_PLAYED else 0) or
            (if (c.hideTypingRecording) HIDE_TYPING else 0)

    fun applyMask(c: GlobalStealthConfig, mask: Int): GlobalStealthConfig = c.copy(
        ghostPresence = mask and GHOST != 0,
        ghostOutboundGuardPrompt = mask and GUARD_PROMPT != 0,
        hideReadReceipts = mask and HIDE_READ != 0,
        hidePlayedReceipts = mask and HIDE_PLAYED != 0,
        hideTypingRecording = mask and HIDE_TYPING != 0
    )

    fun switch(c: GlobalStealthConfig): GlobalStealthConfig {
        val live = maskOf(c)
        return if (c.ghostProfileVisibleActive) {
            applyMask(c, c.ghostProfileGhostMask).copy(ghostProfileVisibleActive = false, ghostProfileVisibleMask = live)
        } else {
            applyMask(c, c.ghostProfileVisibleMask).copy(ghostProfileVisibleActive = true, ghostProfileGhostMask = live)
        }
    }

    internal fun encodeLocalPins(pins: Map<String, Long>): String =
        pins.entries.joinToString("\n") { (jid, at) -> "${jid.replace("\n", "")}|$at" }

    internal fun decodeLocalPins(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.lineSequence().mapNotNull { line ->
            val jid = line.substringBeforeLast('|', "").trim()
            val at = line.substringAfterLast('|', "").trim().toLongOrNull()
            if (jid.isEmpty() || at == null) null else jid to at
        }.toMap()
    }
}

data class EffectiveChatPrivacy(
    val sendReadReceipts: Boolean,
    val sendPlayedReceipts: Boolean,
    val sendChatPresence: Boolean,
    val hasCustomOverride: Boolean
)

data class PrimaryHeartbeatStatus(
    val lastPrimarySeenMs: Long,
    val elapsedDays: Int,
    val remainingDays: Int,
    val remainingHours: Long,
    val isWarningActive: Boolean,
    val isExpiredRisk: Boolean
)

/**
 * Manages Global & per-chat Ghost/Stealth rules, auto-download & gallery visibility rules,
 * Error 463 unsaved-number outbound guard, and Meta's 14-day primary phone companion heartbeat reminder.
 */
object StealthMatrixManager {
    const val MEDIA_NONE = 0
    const val MEDIA_PHOTO = 1
    const val MEDIA_AUDIO = 2
    const val MEDIA_VIDEO = 4
    const val MEDIA_DOCUMENT = 8
    const val MEDIA_ALL = MEDIA_PHOTO or MEDIA_AUDIO or MEDIA_VIDEO or MEDIA_DOCUMENT

    /** What a new account downloads on mobile data, like WhatsApp: photos only. */
    const val NEW_ACCOUNT_MOBILE_AUTO_DL = MEDIA_PHOTO

    private const val PREFS_NAME = "wa_stealth_prefs"
    private const val KEY_GHOST_PRESENCE = "ghost_presence"
    private const val KEY_HIDE_READ = "hide_read_receipts"
    private const val KEY_BLUE_TICKS_AFTER_REPLY = "blue_ticks_after_reply"
    private const val KEY_HIDE_PLAYED = "hide_played_receipts"
    private const val KEY_HIDE_TYPING = "hide_typing_recording"
    private const val KEY_ANTI_DELETE = "anti_delete_enabled"
    private const val KEY_GHOST_GUARD_PROMPT = "ghost_outbound_guard_prompt"
    private const val KEY_DISAPPEARING_IMMUNITY = "disappearing_immunity"
    private const val KEY_HIDE_FORWARDED_FLAG = "hide_forwarded_flag"
    private const val KEY_DARK_THEME = "dark_theme"
    private const val KEY_THEME_MODE = "app_theme_mode"
    private const val KEY_ACCENT_COLOR = "app_accent_color"
    private const val KEY_CHAT_WALLPAPER_URI = "chat_wallpaper_uri"
    private const val KEY_CHAT_WALLPAPER_DIM = "chat_wallpaper_dim"
    private const val KEY_CHAT_WALLPAPER_DOODLE = "chat_wallpaper_doodle"
    private const val KEY_CHAT_WALLPAPER_SCALE = "chat_wallpaper_scale"
    private const val KEY_CHAT_WALLPAPER_OFFSET_X = "chat_wallpaper_offset_x"
    private const val KEY_CHAT_WALLPAPER_OFFSET_Y = "chat_wallpaper_offset_y"
    private const val KEY_CHAT_WALLPAPER_OVERRIDES = "chat_wallpaper_overrides_json"
    private const val KEY_PER_CHAT_AUTO_DL = "per_chat_auto_dl_json"
    private const val KEY_PER_CHAT_TEXT_DIR = "per_chat_text_direction_json"
    private const val KEY_USE_SYSTEM_FONT = "use_system_font"
    private const val KEY_QUICK_REACTIONS = "quick_reaction_emojis_json"
    private const val KEY_CLASSIC_LOOK = "classic_whatsapp_look"
    private const val KEY_SMOOTH_MODE = "smooth_mode"
    private const val KEY_STATUS_VERTICAL = "status_vertical_layout"
    private const val KEY_ALWAYS_SHOW_BIO = "always_show_contact_bio"
    private const val KEY_COMPACT_CHAT_ROWS = "compact_chat_rows"
    private const val KEY_SHOW_SECONDS_TIME = "show_seconds_timestamps"
    private const val KEY_HIGH_REFRESH_RATE = "high_refresh_rate"
    private const val KEY_CLOCK_FORMAT = "clock_format_mode"
    private const val KEY_HIDE_HOME_CAMERA = "hide_home_camera_shortcut"
    private const val KEY_SHOW_HOME_META_AI = "show_home_meta_ai_button"
    private const val KEY_META_AI_BUTTON_PLACE = "meta_ai_button_place"
    const val META_AI_BUTTON_FAB = "fab"
    const val META_AI_BUTTON_TOP = "top"
    const val META_AI_BUTTON_OFF = "off"
    val META_AI_BUTTON_PLACES = listOf(META_AI_BUTTON_FAB, META_AI_BUTTON_TOP, META_AI_BUTTON_OFF)
    private const val KEY_USE_IN_APP_CAMERA = "use_in_app_camera"
    private const val KEY_OFFLINE_MODE = "offline_mode"
    private const val KEY_HIDE_STEALTH_BADGES = "hide_stealth_status_badges"
    private const val KEY_SEPARATE_GROUPS_CHATS = "separate_groups_chats"
    private const val KEY_SEPARATE_CHANNELS_TAB = "separate_channels_tab"
    private const val KEY_HIDE_CHANNELS = "hide_channels"
    private const val KEY_ENTER_IS_SEND = "enter_is_send"
    private const val KEY_CHAT_FONT_SCALE = "chat_font_scale"
    private const val KEY_STICKER_SIZE_DP = "sticker_size_dp"
    private const val KEY_EMOJI_STYLE = "emoji_style"
    private const val KEY_DEFAULT_HOME_FILTER = "default_home_filter"
    private const val KEY_STATUS_KEEP_HOURS = "status_keep_hours"
    private const val KEY_SAVED_REACTION_EMOJIS = "saved_reaction_emojis_json"
    private const val KEY_CALL_RINGTONE_URI = "call_ringtone_uri"
    const val CALL_RINGTONE_SILENT = "silent"

    /** A status lives 24 hours on WhatsApp. */
    const val STATUS_LIFETIME_HOURS = 24
    /** Choices for "Keep statuses for" (#574): a day, 3 days, a week, 30 days. */
    val STATUS_KEEP_HOURS_OPTIONS = listOf(24, 72, 168, 720)
    /** At most this many emojis can be added to the reaction grid (#456). */
    const val MAX_SAVED_REACTION_EMOJIS = 40

    /** How long other people's statuses are kept and shown, in milliseconds. */
    fun statusKeepWindowMs(hours: Int = config.value.statusKeepHours): Long =
        hours.coerceIn(STATUS_LIFETIME_HOURS, STATUS_KEEP_HOURS_OPTIONS.last()) * 3_600_000L

    /** [emoji] added to the front of [current], without duplicates, capped (#456). */
    internal fun withSavedReactionEmoji(current: List<String>, emoji: String): List<String> {
        val clean = emoji.trim()
        if (clean.isEmpty()) return current
        return (listOf(clean) + current.filter { it != clean }).take(MAX_SAVED_REACTION_EMOJIS)
    }

    internal fun encodeSavedReactionEmojis(list: List<String>): String {
        val arr = JSONArray()
        list.take(MAX_SAVED_REACTION_EMOJIS).forEach { arr.put(it) }
        return arr.toString()
    }

    internal fun decodeSavedReactionEmojis(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty() && item !in this) add(item)
                }
            }.take(MAX_SAVED_REACTION_EMOJIS)
        }.getOrDefault(emptyList())
    }
    private const val KEY_COMPOSER_SWAP_CAMERA_ATTACH = "composer_swap_camera_attach"
    private const val KEY_COMPOSER_ATTACH_INSIDE = "composer_attach_inside_field"
    private const val KEY_PRIVACY_IN_ATTACH_MENU = "privacy_in_attach_menu"
    private const val KEY_NOTIFY_DM = "notify_dm_enabled"
    private const val KEY_NOTIFY_GROUP = "notify_group_enabled"
    private const val KEY_NOTIFY_PREVIEW = "notify_show_preview"
    private const val KEY_NOTIFY_VIBRATE = "notify_vibrate_enabled"
    private const val KEY_DEFAULT_DISAPPEARING_SEC = "default_disappearing_sec"
    private const val KEY_APP_LANGUAGE = "app_language"

    val DEFAULT_QUICK_REACTIONS: List<String> = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "😊")
    private const val KEY_AUTO_DL_ENABLED = "auto_download_enabled"
    private const val KEY_AUTO_DL_MOBILE = "auto_download_mobile_mask"
    private const val KEY_AUTO_DL_WIFI = "auto_download_wifi_mask"
    private const val KEY_AUTO_DL_ROAMING = "auto_download_roaming_mask"
    private const val KEY_MEDIA_VISIBILITY = "media_visibility_gallery"
    private const val KEY_HIDDEN_GALLERY_JIDS = "hidden_gallery_jids"
    private const val KEY_VISIBLE_GALLERY_JIDS = "visible_gallery_jids"
    private const val KEY_PRIMARY_HEARTBEAT_MS = "primary_last_seen_ms"
    private const val KEY_CALL_BACKEND_MODE = "call_backend_mode"
    private const val KEY_CALL_PIP_TAP_ACTION = "call_pip_tap_action"
    private const val KEY_SUPPRESS_RING_WITH_OFFICIAL = "suppress_ring_with_official"
    private const val KEY_OFFICIAL_CALL_MUTE_CONFIRMED = "official_call_mute_confirmed"
    private const val KEY_ANTI_CALL_MODE = "anti_call_mode"
    private const val KEY_PURE_BLACK_OLED = "pure_black_oled"
    private const val KEY_FOLLOW_SYSTEM_THEME = "follow_system_theme"
    private const val KEY_DYNAMIC_MATERIAL_YOU = "dynamic_material_you"
    private const val KEY_FONT_STYLE = "font_style"
    private const val KEY_CUSTOM_FONT_PATH = "custom_font_path"
    private const val KEY_BUBBLE_CORNER_RADIUS_DP = "bubble_corner_radius_dp"
    private const val KEY_BUBBLE_TAILS = "bubble_tails"
    private const val KEY_BUBBLE_TAIL_ON_TOP = "bubble_tail_on_top"
    private const val KEY_BUBBLE_STYLE = "bubble_style"
    private const val KEY_TICK_STYLE = "tick_style"
    private const val KEY_ICON_PACK = "icon_pack"
    private const val KEY_CUSTOM_OUTGOING_BUBBLE_ARGB = "custom_outgoing_bubble_argb"
    private const val KEY_CUSTOM_INCOMING_BUBBLE_ARGB = "custom_incoming_bubble_argb"
    private const val KEY_VAULT_LOCK_ENABLED = "vault_lock_enabled"
    private const val KEY_HISTORY_LOCK_ENABLED = "history_lock_enabled"
    private const val KEY_HISTORY_CLEAR_ON_CLOSE = "history_clear_on_close"
    private const val KEY_STORAGE_LOCK_ENABLED = "storage_lock_enabled"
    private const val KEY_AUTO_RECORD_CALLS = "auto_record_calls"
    private const val KEY_CHAT_SOUNDS_ENABLED = "chat_sounds_enabled"
    private const val KEY_STATUS_AUTO_ADVANCE = "status_auto_advance"
    private const val KEY_HIDE_MUTED_STATUSES = "hide_muted_statuses"
    private const val KEY_MUTED_STATUS_JIDS = "muted_status_jids"
    private const val KEY_AVATAR_VAULT_AUTO_FETCH = "avatar_vault_auto_fetch_enabled"
    private const val KEY_AVATAR_VAULT_SELECTED_ONLY = "avatar_vault_selected_only"
    private const val KEY_AVATAR_VAULT_SELECTED_JIDS = "avatar_vault_selected_jids"
    private const val KEY_AVATAR_VAULT_EXCLUDED_JIDS = "avatar_vault_excluded_jids"
    private const val KEY_CONFIRM_STICKER_SEND = "confirm_sticker_send"
    private const val KEY_GROUP_MESSAGE_NOTIFICATIONS = "group_message_notifications"
    private const val KEY_GHOST_PROFILES_ENABLED = "ghost_profiles_enabled"
    private const val KEY_GHOST_PROFILE_VISIBLE_ACTIVE = "ghost_profile_visible_active"
    private const val KEY_GHOST_PROFILE_GHOST_MASK = "ghost_profile_ghost_mask"
    private const val KEY_GHOST_PROFILE_VISIBLE_MASK = "ghost_profile_visible_mask"
    private const val KEY_LOCAL_PINNED_CHATS = "local_pinned_chats"
    private const val KEY_PER_CHAT_HIDE_NAMES = "per_chat_hide_names"
    private const val KEY_PER_CHAT_HIDE_DPS = "per_chat_hide_dps"
    private const val KEY_HISTORY_EXCLUDED_CHATS = "history_excluded_chats"
    private const val KEY_HOME_WALLPAPER_URI = "home_wallpaper_uri"
    private const val KEY_HOME_WALLPAPER_DIM = "home_wallpaper_dim"
    private const val KEY_HOME_WALLPAPER_BLUR = "home_wallpaper_blur"
    private const val KEY_READ_POPUP_SCOPE = "read_popup_scope"
    private const val KEY_READ_POPUP_POSITION = "read_popup_position"
    private const val KEY_LOCAL_CONTACT_FALLBACK = "local_contact_fallback_enabled"
    private const val KEY_PREFER_PHONEBOOK_NAMES = "prefer_phonebook_contact_names"
    private const val KEY_HIDE_CHAT_CONTACT_NAMES = "hide_chat_contact_names"
    private const val KEY_HIDE_CHAT_PROFILE_PICTURES = "hide_chat_profile_pictures"
    private const val KEY_CHAT_PREVIEW_ON_LONG_PRESS = "chat_preview_on_long_press"

    private const val FOURTEEN_DAYS_MS = 14L * 24L * 60L * 60L * 1000L
    private const val WARNING_THRESHOLD_DAYS = 10

    private lateinit var prefs: SharedPreferences
    private val _config = MutableStateFlow(GlobalStealthConfig())
    val config: StateFlow<GlobalStealthConfig> = _config.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var appContextRef: Context? = null

    fun resolveUse24Hour(clockFormat: WuppClockFormat, systemIs24Hour: Boolean): Boolean = when (clockFormat) {
        WuppClockFormat.SYSTEM -> systemIs24Hour
        WuppClockFormat.HOUR_24 -> true
        WuppClockFormat.HOUR_12 -> false
    }

    fun is24HourEnabled(
        context: Context,
        clockFormat: WuppClockFormat = _config.value.clockFormat
    ): Boolean = resolveUse24Hour(clockFormat, DateFormat.is24HourFormat(context))

    fun defaultUse24Hour(): Boolean = resolveUse24Hour(
        _config.value.clockFormat,
        appContextRef?.let { DateFormat.is24HourFormat(it) } ?: false
    )

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            reloadLocked(context)
            initialized = true
        }
    }

    fun reloadForActiveAccount(context: Context) {
        synchronized(this) {
            reloadLocked(context)
            initialized = true
        }
    }

    private fun reloadLocked(context: Context) {
        AccountManager.init(context)
        appContextRef = context.applicationContext
        prefs = AccountManager.getScopedPreferences(context, PREFS_NAME)
        val now = System.currentTimeMillis()
        if (!prefs.contains(KEY_PRIMARY_HEARTBEAT_MS)) {
            // A brand-new account starts on WhatsApp's defaults: photos only on mobile data
            // (A6.2). Accounts from before keep what they had.
            val edit = prefs.edit().putLong(KEY_PRIMARY_HEARTBEAT_MS, now)
            if (!prefs.contains(KEY_AUTO_DL_MOBILE)) edit.putInt(KEY_AUTO_DL_MOBILE, NEW_ACCOUNT_MOBILE_AUTO_DL)
            edit.apply()
        }
        val loaded = readConfigFromPrefs(prefs, now)
        // Language is app-wide; carry it across accounts (and migrate older installs once).
        val globalLang = LocaleHelper.storedGlobalLanguage(context)
        _config.value = if (globalLang != null) {
            loaded.copy(appLanguage = globalLang)
        } else {
            LocaleHelper.saveGlobalLanguage(context, loaded.appLanguage)
            loaded
        }
    }

    private fun readConfigFromPrefs(prefs: SharedPreferences, now: Long): GlobalStealthConfig =
        GlobalStealthConfig(
            ghostPresence = prefs.getBoolean(KEY_GHOST_PRESENCE, true),
            hideReadReceipts = prefs.getBoolean(KEY_HIDE_READ, false),
            blueTicksAfterReply = prefs.getBoolean(KEY_BLUE_TICKS_AFTER_REPLY, false),
            hidePlayedReceipts = prefs.getBoolean(KEY_HIDE_PLAYED, true),
            hideTypingRecording = prefs.getBoolean(KEY_HIDE_TYPING, true),
            antiDeleteEnabled = prefs.getBoolean(KEY_ANTI_DELETE, true),
            ghostOutboundGuardPrompt = prefs.getBoolean(KEY_GHOST_GUARD_PROMPT, false),
            disappearingImmunity = prefs.getBoolean(KEY_DISAPPEARING_IMMUNITY, true),
            hideForwardedFlag = prefs.getBoolean(KEY_HIDE_FORWARDED_FLAG, false),
            themeMode = WuppThemeMode.fromStorageKey(
                prefs.getString(KEY_THEME_MODE, null),
                prefs.getBoolean(KEY_DARK_THEME, true)
            ),
            accentColor = WuppAccentColor.fromStorageKey(prefs.getString(KEY_ACCENT_COLOR, null)),
            useSystemFont = prefs.getBoolean(KEY_USE_SYSTEM_FONT, false),
            quickReactionEmojis = parseQuickReactions(prefs.getString(KEY_QUICK_REACTIONS, null)),
            classicFlatLook = prefs.getBoolean(KEY_CLASSIC_LOOK, false),
            smoothMode = prefs.getString(KEY_SMOOTH_MODE, null) ?: "auto",
            statusVerticalLayout = prefs.getBoolean(KEY_STATUS_VERTICAL, false),
            alwaysShowContactBio = prefs.getBoolean(KEY_ALWAYS_SHOW_BIO, true),
            compactChatRows = prefs.getBoolean(KEY_COMPACT_CHAT_ROWS, false),
            showSecondsInTimestamps = prefs.getBoolean(KEY_SHOW_SECONDS_TIME, false),
            highRefreshRate = prefs.getBoolean(KEY_HIGH_REFRESH_RATE, true),
            clockFormat = WuppClockFormat.fromStorageKey(prefs.getString(KEY_CLOCK_FORMAT, null)),
            hideHomeCameraShortcut = prefs.getBoolean(KEY_HIDE_HOME_CAMERA, false),
            // Older builds only had an on/off switch; "off" there stays off.
            metaAiButtonPlace = prefs.getString(KEY_META_AI_BUTTON_PLACE, null)
                ?.takeIf { it in META_AI_BUTTON_PLACES }
                ?: if (prefs.getBoolean(KEY_SHOW_HOME_META_AI, true)) META_AI_BUTTON_FAB else META_AI_BUTTON_OFF,
            useInAppCamera = prefs.getBoolean(KEY_USE_IN_APP_CAMERA, true),
            offlineMode = prefs.getBoolean(KEY_OFFLINE_MODE, false),
            hideStealthStatusBadges = prefs.getBoolean(KEY_HIDE_STEALTH_BADGES, false),
            separateGroupsAndChats = prefs.getBoolean(KEY_SEPARATE_GROUPS_CHATS, false),
            separateChannelsTab = prefs.getBoolean(KEY_SEPARATE_CHANNELS_TAB, false),
            hideChannels = prefs.getBoolean(KEY_HIDE_CHANNELS, false),
            enterIsSend = prefs.getBoolean(KEY_ENTER_IS_SEND, false),
            chatFontScale = prefs.getFloat(KEY_CHAT_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.25f),
            stickerSizeDp = prefs.getInt(KEY_STICKER_SIZE_DP, STICKER_SIZE_DEFAULT_DP)
                .coerceIn(STICKER_SIZE_MIN_DP, STICKER_SIZE_MAX_DP),
            emojiStyle = prefs.getString(KEY_EMOJI_STYLE, "system").orEmpty().ifBlank { "system" },
            defaultHomeFilter = prefs.getString(KEY_DEFAULT_HOME_FILTER, "ALL").orEmpty().ifBlank { "ALL" },
            statusKeepHours = prefs.getInt(KEY_STATUS_KEEP_HOURS, STATUS_LIFETIME_HOURS)
                .takeIf { it in STATUS_KEEP_HOURS_OPTIONS } ?: STATUS_LIFETIME_HOURS,
            savedReactionEmojis = decodeSavedReactionEmojis(prefs.getString(KEY_SAVED_REACTION_EMOJIS, null)),
            callRingtoneUri = prefs.getString(KEY_CALL_RINGTONE_URI, "").orEmpty(),
            composerSwapCameraAndAttach = prefs.getBoolean(KEY_COMPOSER_SWAP_CAMERA_ATTACH, false),
            composerAttachInsideField = prefs.getBoolean(KEY_COMPOSER_ATTACH_INSIDE, false),
            privacyInAttachMenu = prefs.getBoolean(KEY_PRIVACY_IN_ATTACH_MENU, false),
            notifyDmEnabled = prefs.getBoolean(KEY_NOTIFY_DM, true),
            notifyGroupEnabled = prefs.getBoolean(KEY_NOTIFY_GROUP, true),
            notifyShowPreview = prefs.getBoolean(KEY_NOTIFY_PREVIEW, true),
            notifyVibrateEnabled = prefs.getBoolean(KEY_NOTIFY_VIBRATE, true),
            defaultDisappearingSec = prefs.getInt(KEY_DEFAULT_DISAPPEARING_SEC, 0).coerceAtLeast(0),
            appLanguage = prefs.getString(KEY_APP_LANGUAGE, LocaleHelper.LANG_SYSTEM) ?: LocaleHelper.LANG_SYSTEM,
            chatWallpaperUri = prefs.getString(KEY_CHAT_WALLPAPER_URI, "") ?: "",
            chatWallpaperDim = prefs.getFloat(KEY_CHAT_WALLPAPER_DIM, 0.28f),
            chatWallpaperShowDoodle = prefs.getBoolean(KEY_CHAT_WALLPAPER_DOODLE, true),
            chatWallpaperScale = prefs.getFloat(KEY_CHAT_WALLPAPER_SCALE, 1f).coerceIn(1f, 3f),
            chatWallpaperOffsetX = prefs.getFloat(KEY_CHAT_WALLPAPER_OFFSET_X, 0f).coerceIn(-1f, 1f),
            chatWallpaperOffsetY = prefs.getFloat(KEY_CHAT_WALLPAPER_OFFSET_Y, 0f).coerceIn(-1f, 1f),
            perChatWallpapers = parsePerChatWallpapers(prefs.getString(KEY_CHAT_WALLPAPER_OVERRIDES, null)),
            perChatAutoDownload = parsePerChatAutoDownload(prefs.getString(KEY_PER_CHAT_AUTO_DL, null)),
            perChatTextDirection = parsePerChatTextDirection(prefs.getString(KEY_PER_CHAT_TEXT_DIR, null)),
            autoDownloadEnabled = prefs.getBoolean(KEY_AUTO_DL_ENABLED, true),
            autoDownloadMobileMask = prefs.getInt(KEY_AUTO_DL_MOBILE, MEDIA_ALL),
            autoDownloadWifiMask = prefs.getInt(KEY_AUTO_DL_WIFI, MEDIA_ALL),
            autoDownloadRoamingMask = prefs.getInt(KEY_AUTO_DL_ROAMING, MEDIA_NONE),
            mediaVisibilityInGallery = prefs.getBoolean(KEY_MEDIA_VISIBILITY, true),
            hiddenGalleryJids = prefs.getStringSet(KEY_HIDDEN_GALLERY_JIDS, emptySet())?.toSet() ?: emptySet(),
            visibleGalleryJids = prefs.getStringSet(KEY_VISIBLE_GALLERY_JIDS, emptySet())?.toSet() ?: emptySet(),
            primaryLastSeenEpochMs = prefs.getLong(KEY_PRIMARY_HEARTBEAT_MS, now),
            callBackendMode = CallBackendMode.fromStorageKey(prefs.getString(KEY_CALL_BACKEND_MODE, null)),
            callPipTapAction = CallPipTapAction.fromStorageKey(prefs.getString(KEY_CALL_PIP_TAP_ACTION, null)),
            suppressIncomingRingWhenOfficialInstalled = prefs.getBoolean(KEY_SUPPRESS_RING_WITH_OFFICIAL, false),
            officialCallMuteConfirmed = prefs.getBoolean(KEY_OFFICIAL_CALL_MUTE_CONFIRMED, false),
            antiCallMode = AntiCallMode.fromStorageKey(prefs.getString(KEY_ANTI_CALL_MODE, null)),
            pureBlackOled = prefs.getBoolean(KEY_PURE_BLACK_OLED, false),
            followSystemTheme = prefs.getBoolean(KEY_FOLLOW_SYSTEM_THEME, false),
            dynamicMaterialYou = prefs.getBoolean(KEY_DYNAMIC_MATERIAL_YOU, false),
            fontStyle = WuppFontStyle.fromStorageKey(
                prefs.getString(KEY_FONT_STYLE, null),
                prefs.getBoolean(KEY_USE_SYSTEM_FONT, false)
            ),
            customFontPath = prefs.getString(KEY_CUSTOM_FONT_PATH, "") ?: "",
            bubbleCornerRadiusDp = prefs.getInt(KEY_BUBBLE_CORNER_RADIUS_DP, 15).coerceIn(4, 24),
            bubbleTails = prefs.getBoolean(KEY_BUBBLE_TAILS, true),
            bubbleTailOnTop = prefs.getBoolean(KEY_BUBBLE_TAIL_ON_TOP, false),
            bubbleStyle = WuppBubbleStyle.fromStorageKey(prefs.getString(KEY_BUBBLE_STYLE, null)),
            tickStyle = WuppTickStyle.fromStorageKey(prefs.getString(KEY_TICK_STYLE, null)),
            iconPack = WuppIconPack.fromStorageKey(prefs.getString(KEY_ICON_PACK, null)),
            customOutgoingBubbleArgb = prefs.getLong(KEY_CUSTOM_OUTGOING_BUBBLE_ARGB, 0L),
            customIncomingBubbleArgb = prefs.getLong(KEY_CUSTOM_INCOMING_BUBBLE_ARGB, 0L),
            vaultLockEnabled = prefs.getBoolean(KEY_VAULT_LOCK_ENABLED, false),
            historyLockEnabled = prefs.getBoolean(KEY_HISTORY_LOCK_ENABLED, false),
            historyClearOnClose = prefs.getBoolean(KEY_HISTORY_CLEAR_ON_CLOSE, false),
            storageLockEnabled = prefs.getBoolean(KEY_STORAGE_LOCK_ENABLED, false),
            autoRecordCalls = prefs.getBoolean(KEY_AUTO_RECORD_CALLS, false),
            chatSoundsEnabled = prefs.getBoolean(KEY_CHAT_SOUNDS_ENABLED, true),
            readPopupScope = ReadPopupScope.fromStorageKey(prefs.getString(KEY_READ_POPUP_SCOPE, null)),
            readPopupPosition = ReadPopupPosition.fromStorageKey(prefs.getString(KEY_READ_POPUP_POSITION, null)),
            localContactFallbackEnabled = prefs.getBoolean(KEY_LOCAL_CONTACT_FALLBACK, true),
            preferPhonebookContactNames = prefs.getBoolean(KEY_PREFER_PHONEBOOK_NAMES, false),
            hideChatContactNames = prefs.getBoolean(KEY_HIDE_CHAT_CONTACT_NAMES, false),
            hideChatProfilePictures = prefs.getBoolean(KEY_HIDE_CHAT_PROFILE_PICTURES, false),
            chatPreviewOnLongPress = prefs.getBoolean(KEY_CHAT_PREVIEW_ON_LONG_PRESS, false),
            statusAutoAdvance = prefs.getBoolean(KEY_STATUS_AUTO_ADVANCE, true),
            hideMutedStatuses = prefs.getBoolean(KEY_HIDE_MUTED_STATUSES, true),
            mutedStatusJids = prefs.getStringSet(KEY_MUTED_STATUS_JIDS, emptySet())?.toSet() ?: emptySet(),
            avatarVaultAutoFetchEnabled = prefs.getBoolean(KEY_AVATAR_VAULT_AUTO_FETCH, true),
            avatarVaultSelectedOnly = prefs.getBoolean(KEY_AVATAR_VAULT_SELECTED_ONLY, false),
            avatarVaultSelectedJids = prefs.getStringSet(KEY_AVATAR_VAULT_SELECTED_JIDS, emptySet())?.toSet() ?: emptySet(),
            avatarVaultExcludedJids = prefs.getStringSet(KEY_AVATAR_VAULT_EXCLUDED_JIDS, emptySet())?.toSet() ?: emptySet(),
            confirmStickerSend = prefs.getBoolean(KEY_CONFIRM_STICKER_SEND, false),
            groupMessageNotifications = prefs.getBoolean(KEY_GROUP_MESSAGE_NOTIFICATIONS, true),
            ghostProfilesEnabled = prefs.getBoolean(KEY_GHOST_PROFILES_ENABLED, false),
            ghostProfileVisibleActive = prefs.getBoolean(KEY_GHOST_PROFILE_VISIBLE_ACTIVE, false),
            ghostProfileGhostMask = prefs.getInt(KEY_GHOST_PROFILE_GHOST_MASK, GhostProfiles.DEFAULT_GHOST_MASK),
            ghostProfileVisibleMask = prefs.getInt(KEY_GHOST_PROFILE_VISIBLE_MASK, GhostProfiles.DEFAULT_VISIBLE_MASK),
            localPinnedChats = GhostProfiles.decodeLocalPins(prefs.getString(KEY_LOCAL_PINNED_CHATS, null)),
            perChatHideNames = prefs.getStringSet(KEY_PER_CHAT_HIDE_NAMES, emptySet())?.toSet() ?: emptySet(),
            perChatHideDps = prefs.getStringSet(KEY_PER_CHAT_HIDE_DPS, emptySet())?.toSet() ?: emptySet(),
            historyExcludedChats = prefs.getStringSet(KEY_HISTORY_EXCLUDED_CHATS, emptySet())?.toSet() ?: emptySet(),
            homeWallpaperUri = prefs.getString(KEY_HOME_WALLPAPER_URI, "").orEmpty(),
            homeWallpaperDim = prefs.getFloat(KEY_HOME_WALLPAPER_DIM, 0.35f).coerceIn(0f, 0.8f),
            homeWallpaperBlur = prefs.getFloat(KEY_HOME_WALLPAPER_BLUR, 0f).coerceIn(0f, 24f)
        )

    fun updateConfig(transform: (GlobalStealthConfig) -> GlobalStealthConfig) {
        val previousLanguage = _config.value.appLanguage
        val updated = transform(_config.value)
        _config.value = updated
        if (updated.appLanguage != previousLanguage) {
            appContextRef?.let { LocaleHelper.saveGlobalLanguage(it, updated.appLanguage) }
        }
        if (::prefs.isInitialized) {
            writeConfig(prefs.edit(), updated).apply()
        }
    }

    fun setHideMutedStatuses(hide: Boolean) = updateConfig { it.copy(hideMutedStatuses = hide) }

    fun setStatusSenderMuted(senderKey: String, muted: Boolean) {
        val clean = senderKey.trim().substringBefore(":").lowercase()
        if (clean.isBlank()) return
        updateConfig { cfg ->
            val next = cfg.mutedStatusJids.toMutableSet()
            if (muted) next.add(clean) else next.remove(clean)
            cfg.copy(mutedStatusJids = next)
        }
    }

    fun setAvatarVaultAutoFetchEnabled(enabled: Boolean) =
        updateConfig { it.copy(avatarVaultAutoFetchEnabled = enabled) }

    fun setAvatarVaultSelectedOnly(selectedOnly: Boolean) =
        updateConfig { it.copy(avatarVaultSelectedOnly = selectedOnly) }

    fun setAvatarVaultSelectedJids(jids: Set<String>) =
        updateConfig { it.copy(avatarVaultSelectedJids = jids.toSet()) }

    fun setAvatarVaultExcludedJids(jids: Set<String>) =
        updateConfig { it.copy(avatarVaultExcludedJids = jids.toSet()) }

    private fun writeConfig(editor: SharedPreferences.Editor, updated: GlobalStealthConfig): SharedPreferences.Editor =
            editor
                .putBoolean(KEY_GHOST_PRESENCE, updated.ghostPresence)
                .putBoolean(KEY_HIDE_READ, updated.hideReadReceipts)
                .putBoolean(KEY_BLUE_TICKS_AFTER_REPLY, updated.blueTicksAfterReply)
                .putBoolean(KEY_HIDE_PLAYED, updated.hidePlayedReceipts)
                .putBoolean(KEY_HIDE_TYPING, updated.hideTypingRecording)
                .putBoolean(KEY_ANTI_DELETE, updated.antiDeleteEnabled)
                .putBoolean(KEY_GHOST_GUARD_PROMPT, updated.ghostOutboundGuardPrompt)
                .putBoolean(KEY_DISAPPEARING_IMMUNITY, updated.disappearingImmunity)
                .putBoolean(KEY_HIDE_FORWARDED_FLAG, updated.hideForwardedFlag)
                .putString(KEY_THEME_MODE, updated.themeMode.storageKey)
                .putString(KEY_ACCENT_COLOR, updated.accentColor.storageKey)
                .putBoolean(
                    KEY_DARK_THEME,
                    colorsForTheme(updated.themeMode).isDark
                )
                .putBoolean(KEY_USE_SYSTEM_FONT, updated.useSystemFont)
                .putString(KEY_QUICK_REACTIONS, encodeQuickReactions(updated.quickReactionEmojis))
                .putBoolean(KEY_CLASSIC_LOOK, updated.classicFlatLook)
                .putString(KEY_SMOOTH_MODE, updated.smoothMode)
                .putBoolean(KEY_STATUS_VERTICAL, updated.statusVerticalLayout)
                .putBoolean(KEY_ALWAYS_SHOW_BIO, updated.alwaysShowContactBio)
                .putBoolean(KEY_COMPACT_CHAT_ROWS, updated.compactChatRows)
                .putBoolean(KEY_SHOW_SECONDS_TIME, updated.showSecondsInTimestamps)
                .putBoolean(KEY_HIGH_REFRESH_RATE, updated.highRefreshRate)
                .putString(KEY_CLOCK_FORMAT, updated.clockFormat.storageKey)
                .putBoolean(KEY_HIDE_HOME_CAMERA, updated.hideHomeCameraShortcut)
                .putString(KEY_META_AI_BUTTON_PLACE, updated.metaAiButtonPlace)
                .putBoolean(KEY_USE_IN_APP_CAMERA, updated.useInAppCamera)
                .putBoolean(KEY_OFFLINE_MODE, updated.offlineMode)
                .putBoolean(KEY_HIDE_STEALTH_BADGES, updated.hideStealthStatusBadges)
                .putBoolean(KEY_SEPARATE_GROUPS_CHATS, updated.separateGroupsAndChats)
                .putBoolean(KEY_SEPARATE_CHANNELS_TAB, updated.separateChannelsTab)
                .putBoolean(KEY_HIDE_CHANNELS, updated.hideChannels)
                .putBoolean(KEY_ENTER_IS_SEND, updated.enterIsSend)
                .putFloat(KEY_CHAT_FONT_SCALE, updated.chatFontScale.coerceIn(0.85f, 1.25f))
                .putInt(KEY_STICKER_SIZE_DP, updated.stickerSizeDp.coerceIn(STICKER_SIZE_MIN_DP, STICKER_SIZE_MAX_DP))
                .putString(KEY_EMOJI_STYLE, updated.emojiStyle)
                .putString(KEY_DEFAULT_HOME_FILTER, updated.defaultHomeFilter)
                .putInt(KEY_STATUS_KEEP_HOURS, updated.statusKeepHours)
                .putString(KEY_SAVED_REACTION_EMOJIS, encodeSavedReactionEmojis(updated.savedReactionEmojis))
                .putString(KEY_CALL_RINGTONE_URI, updated.callRingtoneUri)
                .putBoolean(KEY_COMPOSER_SWAP_CAMERA_ATTACH, updated.composerSwapCameraAndAttach)
                .putBoolean(KEY_COMPOSER_ATTACH_INSIDE, updated.composerAttachInsideField)
                .putBoolean(KEY_PRIVACY_IN_ATTACH_MENU, updated.privacyInAttachMenu)
                .putBoolean(KEY_NOTIFY_DM, updated.notifyDmEnabled)
                .putBoolean(KEY_NOTIFY_GROUP, updated.notifyGroupEnabled)
                .putBoolean(KEY_NOTIFY_PREVIEW, updated.notifyShowPreview)
                .putBoolean(KEY_NOTIFY_VIBRATE, updated.notifyVibrateEnabled)
                .putInt(KEY_DEFAULT_DISAPPEARING_SEC, updated.defaultDisappearingSec.coerceAtLeast(0))
                .putString(KEY_APP_LANGUAGE, updated.appLanguage)
                .putString(KEY_CHAT_WALLPAPER_URI, updated.chatWallpaperUri)
                .putFloat(KEY_CHAT_WALLPAPER_DIM, updated.chatWallpaperDim)
                .putBoolean(KEY_CHAT_WALLPAPER_DOODLE, updated.chatWallpaperShowDoodle)
                .putFloat(KEY_CHAT_WALLPAPER_SCALE, updated.chatWallpaperScale)
                .putFloat(KEY_CHAT_WALLPAPER_OFFSET_X, updated.chatWallpaperOffsetX)
                .putFloat(KEY_CHAT_WALLPAPER_OFFSET_Y, updated.chatWallpaperOffsetY)
                .putString(KEY_CHAT_WALLPAPER_OVERRIDES, encodePerChatWallpapers(updated.perChatWallpapers))
                .putString(KEY_PER_CHAT_AUTO_DL, encodePerChatAutoDownload(updated.perChatAutoDownload))
                .putString(KEY_PER_CHAT_TEXT_DIR, encodePerChatTextDirection(updated.perChatTextDirection))
                .putBoolean(KEY_AUTO_DL_ENABLED, updated.autoDownloadEnabled)
                .putInt(KEY_AUTO_DL_MOBILE, updated.autoDownloadMobileMask)
                .putInt(KEY_AUTO_DL_WIFI, updated.autoDownloadWifiMask)
                .putInt(KEY_AUTO_DL_ROAMING, updated.autoDownloadRoamingMask)
                .putBoolean(KEY_MEDIA_VISIBILITY, updated.mediaVisibilityInGallery)
                .putStringSet(KEY_HIDDEN_GALLERY_JIDS, updated.hiddenGalleryJids.toSet())
                .putStringSet(KEY_VISIBLE_GALLERY_JIDS, updated.visibleGalleryJids.toSet())
                .putLong(KEY_PRIMARY_HEARTBEAT_MS, updated.primaryLastSeenEpochMs)
                .putString(KEY_CALL_BACKEND_MODE, updated.callBackendMode.storageKey)
                .putString(KEY_CALL_PIP_TAP_ACTION, updated.callPipTapAction.storageKey)
                .putBoolean(KEY_SUPPRESS_RING_WITH_OFFICIAL, updated.suppressIncomingRingWhenOfficialInstalled)
                .putBoolean(KEY_OFFICIAL_CALL_MUTE_CONFIRMED, updated.officialCallMuteConfirmed)
                .putString(KEY_ANTI_CALL_MODE, updated.antiCallMode.storageKey)
                .putBoolean(KEY_PURE_BLACK_OLED, updated.pureBlackOled)
                .putBoolean(KEY_FOLLOW_SYSTEM_THEME, updated.followSystemTheme)
                .putBoolean(KEY_DYNAMIC_MATERIAL_YOU, updated.dynamicMaterialYou)
                .putString(KEY_FONT_STYLE, updated.fontStyle.storageKey)
                .putString(KEY_CUSTOM_FONT_PATH, updated.customFontPath)
                .putInt(KEY_BUBBLE_CORNER_RADIUS_DP, updated.bubbleCornerRadiusDp.coerceIn(4, 24))
                .putBoolean(KEY_BUBBLE_TAILS, updated.bubbleTails)
                .putBoolean(KEY_BUBBLE_TAIL_ON_TOP, updated.bubbleTailOnTop)
                .putString(KEY_BUBBLE_STYLE, updated.bubbleStyle.storageKey)
                .putString(KEY_TICK_STYLE, updated.tickStyle.storageKey)
                .putString(KEY_ICON_PACK, updated.iconPack.storageKey)
                .putLong(KEY_CUSTOM_OUTGOING_BUBBLE_ARGB, updated.customOutgoingBubbleArgb)
                .putLong(KEY_CUSTOM_INCOMING_BUBBLE_ARGB, updated.customIncomingBubbleArgb)
                .putBoolean(KEY_VAULT_LOCK_ENABLED, updated.vaultLockEnabled)
                .putBoolean(KEY_HISTORY_LOCK_ENABLED, updated.historyLockEnabled)
                .putBoolean(KEY_HISTORY_CLEAR_ON_CLOSE, updated.historyClearOnClose)
                .putBoolean(KEY_STORAGE_LOCK_ENABLED, updated.storageLockEnabled)
                .putBoolean(KEY_AUTO_RECORD_CALLS, updated.autoRecordCalls)
                .putBoolean(KEY_CHAT_SOUNDS_ENABLED, updated.chatSoundsEnabled)
                .putString(KEY_READ_POPUP_SCOPE, updated.readPopupScope.storageKey)
                .putString(KEY_READ_POPUP_POSITION, updated.readPopupPosition.storageKey)
                .putBoolean(KEY_LOCAL_CONTACT_FALLBACK, updated.localContactFallbackEnabled)
                .putBoolean(KEY_PREFER_PHONEBOOK_NAMES, updated.preferPhonebookContactNames)
                .putBoolean(KEY_HIDE_CHAT_CONTACT_NAMES, updated.hideChatContactNames)
                .putBoolean(KEY_HIDE_CHAT_PROFILE_PICTURES, updated.hideChatProfilePictures)
                .putBoolean(KEY_CHAT_PREVIEW_ON_LONG_PRESS, updated.chatPreviewOnLongPress)
                .putBoolean(KEY_STATUS_AUTO_ADVANCE, updated.statusAutoAdvance)
                .putBoolean(KEY_HIDE_MUTED_STATUSES, updated.hideMutedStatuses)
                .putStringSet(KEY_MUTED_STATUS_JIDS, updated.mutedStatusJids.toSet())
                .putBoolean(KEY_AVATAR_VAULT_AUTO_FETCH, updated.avatarVaultAutoFetchEnabled)
                .putBoolean(KEY_AVATAR_VAULT_SELECTED_ONLY, updated.avatarVaultSelectedOnly)
                .putStringSet(KEY_AVATAR_VAULT_SELECTED_JIDS, updated.avatarVaultSelectedJids.toSet())
                .putStringSet(KEY_AVATAR_VAULT_EXCLUDED_JIDS, updated.avatarVaultExcludedJids.toSet())
                .putBoolean(KEY_CONFIRM_STICKER_SEND, updated.confirmStickerSend)
                .putBoolean(KEY_GROUP_MESSAGE_NOTIFICATIONS, updated.groupMessageNotifications)
                .putBoolean(KEY_GHOST_PROFILES_ENABLED, updated.ghostProfilesEnabled)
                .putBoolean(KEY_GHOST_PROFILE_VISIBLE_ACTIVE, updated.ghostProfileVisibleActive)
                .putInt(KEY_GHOST_PROFILE_GHOST_MASK, updated.ghostProfileGhostMask)
                .putInt(KEY_GHOST_PROFILE_VISIBLE_MASK, updated.ghostProfileVisibleMask)
                .putString(KEY_LOCAL_PINNED_CHATS, GhostProfiles.encodeLocalPins(updated.localPinnedChats))
                .putStringSet(KEY_PER_CHAT_HIDE_NAMES, updated.perChatHideNames.toSet())
                .putStringSet(KEY_PER_CHAT_HIDE_DPS, updated.perChatHideDps.toSet())
                .putStringSet(KEY_HISTORY_EXCLUDED_CHATS, updated.historyExcludedChats.toSet())
                .putString(KEY_HOME_WALLPAPER_URI, updated.homeWallpaperUri)
                .putFloat(KEY_HOME_WALLPAPER_DIM, updated.homeWallpaperDim.coerceIn(0f, 0.8f))
                .putFloat(KEY_HOME_WALLPAPER_BLUR, updated.homeWallpaperBlur.coerceIn(0f, 24f))

    /**
     * Keys left out of settings export/import. They point at files or chats on this phone,
     * are derived from other keys, or are internal bookkeeping, so copying them is unsafe or useless.
     */
    private val NON_PORTABLE_KEYS: Set<String> = setOf(
        KEY_DARK_THEME,
        KEY_CHAT_WALLPAPER_URI,
        KEY_CHAT_WALLPAPER_SCALE,
        KEY_CHAT_WALLPAPER_OFFSET_X,
        KEY_CHAT_WALLPAPER_OFFSET_Y,
        KEY_CHAT_WALLPAPER_OVERRIDES,
        KEY_PER_CHAT_AUTO_DL,
        KEY_PER_CHAT_TEXT_DIR,
        KEY_HIDDEN_GALLERY_JIDS,
        KEY_VISIBLE_GALLERY_JIDS,
        KEY_PRIMARY_HEARTBEAT_MS,
        KEY_OFFICIAL_CALL_MUTE_CONFIRMED,
        KEY_CUSTOM_FONT_PATH,
        KEY_VAULT_LOCK_ENABLED,
        KEY_HISTORY_LOCK_ENABLED,
        KEY_STORAGE_LOCK_ENABLED,
        // Pins are per chat on this phone; importing an older file used to silently unpin chats.
        KEY_LOCAL_PINNED_CHATS,
        KEY_PER_CHAT_HIDE_NAMES,
        KEY_PER_CHAT_HIDE_DPS,
        KEY_HISTORY_EXCLUDED_CHATS,
        KEY_HOME_WALLPAPER_URI
    )

    /** Current settings as typed key/value pairs that are safe to export. */
    fun exportPortableSettings(): Map<String, Any> {
        val all = MapBackedPreferences()
        writeConfig(all.edit(), _config.value).apply()
        return all.snapshot()
            .filterKeys { it !in NON_PORTABLE_KEYS }
            .filterValues { it is Boolean || it is Int || it is Long || it is Float || it is String }
            .mapValues { it.value!! }
            .toSortedMap()
    }

    /**
     * Applies imported settings on top of the current ones. Unknown keys, non-portable keys and
     * values of the wrong type are skipped. Values go through the same parsing and clamping as
     * normal app start, so bad input falls back to safe defaults.
     *
     * @return how many settings were applied.
     */
    fun importPortableSettings(values: Map<String, Any?>): Int {
        val current = _config.value
        val merged = MapBackedPreferences()
        writeConfig(merged.edit(), current).apply()
        val base = merged.snapshot()
        val editor = merged.edit()
        var applied = 0
        values.forEach { (key, raw) ->
            if (key in NON_PORTABLE_KEYS) return@forEach
            val existing = base[key] ?: return@forEach
            val coerced: Any = coercePortableValue(existing, raw) ?: return@forEach
            when (coerced) {
                is Boolean -> editor.putBoolean(key, coerced)
                is Int -> editor.putInt(key, coerced)
                is Long -> editor.putLong(key, coerced)
                is Float -> editor.putFloat(key, coerced)
                is String -> editor.putString(key, coerced)
            }
            applied++
        }
        editor.apply()
        if (applied == 0) return 0

        var parsed = readConfigFromPrefs(merged, System.currentTimeMillis())
        if (parsed.fontStyle == WuppFontStyle.CUSTOM && parsed.customFontPath.isBlank()) {
            // The imported font file is not on this phone; keep the current font instead.
            parsed = parsed.copy(fontStyle = current.fontStyle, useSystemFont = current.useSystemFont)
        }
        if (parsed.appLanguage != LocaleHelper.LANG_SYSTEM && parsed.appLanguage !in LocaleHelper.SUPPORTED_LANGUAGES) {
            parsed = parsed.copy(appLanguage = current.appLanguage)
        }
        updateConfig { parsed }
        return applied
    }

    /** Converts an imported JSON value to the same type as the stored setting, or null if it does not fit. */
    private fun coercePortableValue(existing: Any, raw: Any?): Any? = when (existing) {
        is Boolean -> raw as? Boolean
        is Int -> (raw as? Number)?.let { n ->
            val d = n.toDouble()
            if (d % 1.0 == 0.0 && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) d.toInt() else null
        }
        is Long -> (raw as? Number)?.let { n ->
            val d = n.toDouble()
            if (n is Long || n is Int) n.toLong() else if (d % 1.0 == 0.0) d.toLong() else null
        }
        is Float -> (raw as? Number)?.toFloat()?.takeIf { it.isFinite() }
        is String -> raw as? String
        else -> null
    }

    fun maskChatTitleIfHidden(
        rawTitle: String,
        isGroup: Boolean,
        isChannel: Boolean,
        hideNames: Boolean
    ): String {
        if (!hideNames) return rawTitle
        return when {
            isChannel -> appString(R.string.stealth_matrix_private_channel)
            isGroup -> appString(R.string.stealth_matrix_private_group)
            else -> appString(R.string.stealth_matrix_private_chat)
        }
    }

    fun maskGroupSenderIfHidden(rawName: String, hideNames: Boolean): String =
        if (hideNames) appString(R.string.chat_member) else rawName

    fun currentAutoDownloadNetwork(context: Context): AutoDownloadNetwork {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return AutoDownloadNetwork.WIFI
        val active = cm.activeNetwork ?: return AutoDownloadNetwork.WIFI
        val caps = cm.getNetworkCapabilities(active) ?: return AutoDownloadNetwork.WIFI
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) {
            return AutoDownloadNetwork.WIFI
        }
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            return if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)) {
                AutoDownloadNetwork.ROAMING
            } else {
                AutoDownloadNetwork.MOBILE
            }
        }
        return AutoDownloadNetwork.WIFI
    }

    fun activeAutoDownloadMask(
        context: Context? = null,
        cfg: GlobalStealthConfig = _config.value,
        chatJid: String = ""
    ): Int {
        if (chatJid.isNotBlank()) {
            val override = cfg.perChatAutoDownload[chatJid]
            if (override != null) return override
        }
        if (!cfg.autoDownloadEnabled) return MEDIA_NONE
        if (context == null) return cfg.autoDownloadWifiMask
        return when (currentAutoDownloadNetwork(context)) {
            AutoDownloadNetwork.WIFI -> cfg.autoDownloadWifiMask
            AutoDownloadNetwork.MOBILE -> cfg.autoDownloadMobileMask
            AutoDownloadNetwork.ROAMING -> cfg.autoDownloadRoamingMask
        }
    }

    fun isAutoDownloadAllowed(
        context: Context? = null,
        msgType: String,
        mimeType: String = "",
        cfg: GlobalStealthConfig = _config.value,
        chatJid: String = ""
    ): Boolean {
        val upperType = msgType.uppercase()
        // Voice messages always download, like WhatsApp (A6.2): only a chat's own rule or
        // switching auto-download off altogether stops them.
        if (upperType == "PTT") {
            val override = if (chatJid.isNotBlank()) cfg.perChatAutoDownload[chatJid] else null
            return if (override != null) (override and MEDIA_AUDIO) != 0 else cfg.autoDownloadEnabled
        }
        val mask = activeAutoDownloadMask(context, cfg, chatJid)
        if (mask == MEDIA_NONE) return false
        val bit = when {
            upperType == "PTT" || upperType == "AUDIO" || mimeType.startsWith(
                "audio/",
                ignoreCase = true
            ) -> MEDIA_AUDIO

            upperType == "VIDEO" || mimeType.startsWith("video/", ignoreCase = true) -> MEDIA_VIDEO
            upperType == "DOCUMENT" -> MEDIA_DOCUMENT
            else -> MEDIA_PHOTO
        }
        return (mask and bit) != 0
    }

    fun formatAutoDownloadSummary(mask: Int): String {
        if (mask == MEDIA_NONE) return appString(R.string.stealth_matrix_no_media)
        if ((mask and MEDIA_ALL) == MEDIA_ALL) return appString(R.string.stealth_matrix_all_media)
        val parts = mutableListOf<String>()
        if ((mask and MEDIA_PHOTO) != 0) parts += appString(R.string.ui_contact_info_photos)
        if ((mask and MEDIA_AUDIO) != 0) parts += appString(R.string.ui_contact_info_audio)
        if ((mask and MEDIA_VIDEO) != 0) parts += appString(R.string.ui_contact_info_videos)
        if ((mask and MEDIA_DOCUMENT) != 0) parts += appString(R.string.ui_contact_info_documents)
        return if (parts.isEmpty()) appString(R.string.stealth_matrix_no_media) else parts.joinToString(", ")
    }

    fun getChatGalleryOverride(chatJid: String, cfg: GlobalStealthConfig = _config.value): Boolean? = when (chatJid) {
        in cfg.hiddenGalleryJids -> false
        in cfg.visibleGalleryJids -> true
        else -> null
    }

    fun setChatGalleryVisibility(chatJid: String, visibleOverride: Boolean?) {
        if (chatJid.isBlank()) return
        updateConfig { cfg ->
            val hidden = cfg.hiddenGalleryJids.toMutableSet()
            val visible = cfg.visibleGalleryJids.toMutableSet()
            when (visibleOverride) {
                true -> {
                    hidden.remove(chatJid)
                    visible.add(chatJid)
                }

                false -> {
                    visible.remove(chatJid)
                    hidden.add(chatJid)
                }

                null -> {
                    hidden.remove(chatJid)
                    visible.remove(chatJid)
                }
            }
            cfg.copy(hiddenGalleryJids = hidden, visibleGalleryJids = visible)
        }
    }

    /**
     * Applies per-chat auto-download masks and gallery overrides from a settings backup in one write.
     * [galleryVisible]: true = visible, false = hidden. Local only.
     */
    fun importPerChatOverrides(autoDownload: Map<String, Int>, galleryVisible: Map<String, Boolean>) {
        if (autoDownload.isEmpty() && galleryVisible.isEmpty()) return
        updateConfig { cfg ->
            val dl = cfg.perChatAutoDownload.toMutableMap()
            autoDownload.forEach { (jid, mask) -> if (jid.isNotBlank()) dl[jid] = mask.coerceIn(MEDIA_NONE, MEDIA_ALL) }
            val hidden = cfg.hiddenGalleryJids.toMutableSet()
            val visible = cfg.visibleGalleryJids.toMutableSet()
            galleryVisible.forEach { (jid, show) ->
                if (jid.isBlank()) return@forEach
                if (show) {
                    hidden.remove(jid)
                    visible.add(jid)
                } else {
                    visible.remove(jid)
                    hidden.add(jid)
                }
            }
            cfg.copy(perChatAutoDownload = dl, hiddenGalleryJids = hidden, visibleGalleryJids = visible)
        }
        autoDownload.forEach { (jid, mask) ->
            runCatching {
                com.wa.bridge.whatsbridge.Whatsbridge.setChatAutoDownload(jid, mask.coerceIn(MEDIA_NONE, MEDIA_ALL))
            }
        }
    }

    fun shouldShowChatMediaInGallery(
        chatJid: String,
        altChatJid: String = "",
        cfg: GlobalStealthConfig = _config.value
    ): Boolean {
        val override = getChatGalleryOverride(chatJid, cfg)
            ?: altChatJid.takeIf { it.isNotBlank() }?.let { getChatGalleryOverride(it, cfg) }
        return override ?: cfg.mediaVisibilityInGallery
    }

    fun recordPrimaryHeartbeat(timestampMs: Long = System.currentTimeMillis()) {
        updateConfig { it.copy(primaryLastSeenEpochMs = timestampMs) }
    }

    fun computeHeartbeatStatus(cfg: GlobalStealthConfig = _config.value): PrimaryHeartbeatStatus {
        val now = System.currentTimeMillis()
        val elapsedMs = max(0L, now - cfg.primaryLastSeenEpochMs)
        val elapsedDays = TimeUnit.MILLISECONDS.toDays(elapsedMs).toInt()
        val remainingMs = max(0L, FOURTEEN_DAYS_MS - elapsedMs)
        val remainingDays = TimeUnit.MILLISECONDS.toDays(remainingMs).toInt()
        val remainingHours = TimeUnit.MILLISECONDS.toHours(remainingMs)
        return PrimaryHeartbeatStatus(
            lastPrimarySeenMs = cfg.primaryLastSeenEpochMs,
            elapsedDays = elapsedDays,
            remainingDays = remainingDays,
            remainingHours = remainingHours,
            isWarningActive = elapsedDays >= WARNING_THRESHOLD_DAYS,
            isExpiredRisk = elapsedMs >= FOURTEEN_DAYS_MS
        )
    }

    fun observeEffectivePrivacy(dao: WaDao, chatJid: String): Flow<EffectiveChatPrivacy> {
        return combine(config, dao.observePrivacyRule(chatJid)) { cfg, rule ->
            resolvePrivacy(cfg, rule)
        }
    }

    suspend fun getEffectivePrivacy(dao: WaDao, chatJid: String): EffectiveChatPrivacy {
        val rule = dao.getPrivacyRuleOnce(chatJid)
        return resolvePrivacy(_config.value, rule)
    }

    suspend fun setChatPrivacyOverride(
        dao: WaDao,
        chatJid: String,
        sendReadReceipts: Boolean,
        sendPlayedReceipts: Boolean,
        sendChatPresence: Boolean
    ) {
        dao.upsertPrivacyRule(
            PrivacyRuleEntity(
                jid = chatJid,
                sendReadReceipts = sendReadReceipts,
                sendPlayedReceipts = sendPlayedReceipts,
                sendChatPresence = sendChatPresence
            )
        )
    }

    suspend fun clearChatPrivacyOverride(dao: WaDao, chatJid: String) {
        dao.deletePrivacyRule(chatJid)
    }

    fun hasChatWallpaperOverride(
        chatJid: String,
        altChatJid: String = "",
        cfg: GlobalStealthConfig = _config.value
    ): Boolean {
        if (chatJid.isNotBlank() && cfg.perChatWallpapers.containsKey(chatJid)) return true
        return altChatJid.isNotBlank() && cfg.perChatWallpapers.containsKey(altChatJid)
    }

    fun resolveChatWallpaper(
        chatJid: String,
        altChatJid: String = "",
        cfg: GlobalStealthConfig = _config.value
    ): ChatWallpaperOverride {
        val direct = cfg.perChatWallpapers[chatJid]
            ?: altChatJid.takeIf { it.isNotBlank() }?.let { cfg.perChatWallpapers[it] }
        if (direct != null) return direct
        return ChatWallpaperOverride(
            uri = cfg.chatWallpaperUri,
            dim = cfg.chatWallpaperDim,
            showDoodle = cfg.chatWallpaperShowDoodle,
            scale = cfg.chatWallpaperScale,
            offsetXFraction = cfg.chatWallpaperOffsetX,
            offsetYFraction = cfg.chatWallpaperOffsetY
        )
    }

    fun setChatWallpaperOverride(
        chatJid: String,
        transform: (ChatWallpaperOverride) -> ChatWallpaperOverride
    ) {
        if (chatJid.isBlank()) return
        updateConfig { cfg ->
            val current = cfg.perChatWallpapers[chatJid] ?: ChatWallpaperOverride(
                uri = cfg.chatWallpaperUri,
                dim = cfg.chatWallpaperDim,
                showDoodle = cfg.chatWallpaperShowDoodle,
                scale = cfg.chatWallpaperScale,
                offsetXFraction = cfg.chatWallpaperOffsetX,
                offsetYFraction = cfg.chatWallpaperOffsetY
            )
            val updated = transform(current)
            val nextMap = cfg.perChatWallpapers.toMutableMap()
            nextMap[chatJid] = updated
            cfg.copy(perChatWallpapers = nextMap)
        }
    }

    fun clearChatWallpaperOverride(chatJid: String, altChatJid: String = "") {
        updateConfig { cfg ->
            val nextMap = cfg.perChatWallpapers.toMutableMap()
            var changed = nextMap.remove(chatJid) != null
            if (altChatJid.isNotBlank() && nextMap.remove(altChatJid) != null) {
                changed = true
            }
            if (!changed) cfg else cfg.copy(perChatWallpapers = nextMap)
        }
    }

    fun referencedWallpaperFilePaths(cfg: GlobalStealthConfig = _config.value): Set<String> {
        val paths = mutableSetOf<String>()
        if (cfg.chatWallpaperUri.startsWith("file:")) {
            paths.add(cfg.chatWallpaperUri.removePrefix("file:"))
        }
        if (cfg.homeWallpaperUri.startsWith("file:")) {
            paths.add(cfg.homeWallpaperUri.removePrefix("file:"))
        }
        cfg.perChatWallpapers.values.forEach { entry ->
            if (entry.uri.startsWith("file:")) {
                paths.add(entry.uri.removePrefix("file:"))
            }
        }
        return paths
    }

    private fun parsePerChatWallpapers(rawJson: String?): Map<String, ChatWallpaperOverride> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(rawJson)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val jid = keys.next()
                    val item = obj.optJSONObject(jid) ?: continue
                    put(
                        jid,
                        ChatWallpaperOverride(
                            uri = item.optString("uri", ""),
                            dim = item.optDouble("dim", 0.28).toFloat().coerceIn(0f, 0.75f),
                            showDoodle = item.optBoolean("showDoodle", true),
                            scale = item.optDouble("scale", 1.0).toFloat().coerceIn(1f, 3f),
                            offsetXFraction = item.optDouble("offsetX", 0.0).toFloat().coerceIn(-1f, 1f),
                            offsetYFraction = item.optDouble("offsetY", 0.0).toFloat().coerceIn(-1f, 1f)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodePerChatWallpapers(map: Map<String, ChatWallpaperOverride>): String {
        if (map.isEmpty()) return ""
        val root = JSONObject()
        map.forEach { (jid, entry) ->
            root.put(
                jid,
                JSONObject()
                    .put("uri", entry.uri)
                    .put("dim", entry.dim.toDouble())
                    .put("showDoodle", entry.showDoodle)
                    .put("scale", entry.scale.toDouble())
                    .put("offsetX", entry.offsetXFraction.toDouble())
                    .put("offsetY", entry.offsetYFraction.toDouble())
            )
        }
        return root.toString()
    }

    // Per-chat auto-download overrides
    fun getPerChatAutoDownloadMask(chatJid: String): Int? =
        _config.value.perChatAutoDownload[chatJid]

    fun getPerChatAutoDownloadJson(cfg: GlobalStealthConfig = _config.value): String =
        encodePerChatAutoDownload(cfg.perChatAutoDownload)

    fun setPerChatAutoDownload(chatJid: String, mask: Int?) {
        if (chatJid.isBlank()) return
        updateConfig { cfg ->
            val next = cfg.perChatAutoDownload.toMutableMap()
            if (mask == null) next.remove(chatJid) else next[chatJid] = mask
            cfg.copy(perChatAutoDownload = next)
        }
        runCatching {
            com.wa.bridge.whatsbridge.Whatsbridge.setChatAutoDownload(chatJid, mask ?: -1)
        }
    }

    fun getPerChatTextDirection(chatJid: String, cfg: GlobalStealthConfig = _config.value): ChatTextDirection =
        cfg.perChatTextDirection[chatJid] ?: ChatTextDirection.AUTO

    fun setPerChatTextDirection(chatJid: String, mode: ChatTextDirection) {
        if (chatJid.isBlank()) return
        updateConfig { cfg ->
            val next = cfg.perChatTextDirection.toMutableMap()
            if (mode == ChatTextDirection.AUTO) next.remove(chatJid) else next[chatJid] = mode
            cfg.copy(perChatTextDirection = next)
        }
    }

    private val PER_CHAT_AUTO_DL_REGEX = Regex(""""([^"]+)":\s*(-?\d+)""")

    private fun parsePerChatAutoDownload(rawJson: String?): Map<String, Int> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            PER_CHAT_AUTO_DL_REGEX.findAll(rawJson).associate { match ->
                match.groupValues[1] to match.groupValues[2].toInt()
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodePerChatAutoDownload(map: Map<String, Int>): String {
        if (map.isEmpty()) return ""
        return map.entries.joinToString(separator = ",", prefix = "{", postfix = "}") { (jid, mask) ->
            val escaped = jid.replace("\\", "\\\\").replace("\"", "\\\"")
            "\"$escaped\":$mask"
        }
    }

    fun extractFirstGrapheme(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val bi = BreakIterator.getCharacterInstance()
        bi.setText(trimmed)
        val start = bi.first()
        val end = bi.next()
        return if (start != BreakIterator.DONE && end != BreakIterator.DONE) {
            trimmed.substring(start, end)
        } else {
            trimmed.take(2)
        }
    }

    fun sanitizeQuickReactions(raw: List<String>): List<String> {
        val clean = raw.mapNotNull { candidate ->
            extractFirstGrapheme(candidate).takeIf { it.isNotBlank() }
        }.distinct().take(7)
        return if (clean.isEmpty()) DEFAULT_QUICK_REACTIONS else clean
    }

    private fun parseQuickReactions(rawJson: String?): List<String> {
        if (rawJson.isNullOrBlank()) return DEFAULT_QUICK_REACTIONS
        return runCatching {
            val arr = JSONArray(rawJson)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "")
                    if (item.isNotBlank()) add(item)
                }
            }
            sanitizeQuickReactions(parsed)
        }.getOrDefault(DEFAULT_QUICK_REACTIONS)
    }

    private fun encodeQuickReactions(list: List<String>): String {
        val arr = JSONArray()
        sanitizeQuickReactions(list).forEach { arr.put(it) }
        return arr.toString()
    }

    private fun resolvePrivacy(
        cfg: GlobalStealthConfig,
        rule: PrivacyRuleEntity?
    ): EffectiveChatPrivacy {
        if (rule != null) {
            return EffectiveChatPrivacy(
                sendReadReceipts = rule.sendReadReceipts,
                sendPlayedReceipts = rule.sendPlayedReceipts,
                sendChatPresence = rule.sendChatPresence,
                hasCustomOverride = true
            )
        }
        return EffectiveChatPrivacy(
            sendReadReceipts = !cfg.hideReadReceipts && !cfg.blueTicksAfterReply,
            sendPlayedReceipts = !cfg.hidePlayedReceipts,
            sendChatPresence = !cfg.hideTypingRecording,
            hasCustomOverride = false
        )
    }

    /**
     * Returns true when an outbound reply/message should first flush unread incoming
     * read receipts ("blue ticks after reply") for [chatJid].
     */
    fun shouldSendBlueTicksOnReply(
        blueTicksAfterReply: Boolean,
        offlineMode: Boolean,
        chatJid: String,
        ownJid: String,
        effectiveSendReadReceipts: Boolean
    ): Boolean {
        if (!blueTicksAfterReply || offlineMode) return false
        if (chatJid.isBlank() || chatJid.endsWith("@newsletter") || chatJid == "status@broadcast") return false
        if (isSelfChatJid(chatJid, ownJid)) return false
        return !effectiveSendReadReceipts
    }

    /** Normalizes the account's own JID into a direct-message chat JID (`<phone>@s.whatsapp.net`). */
    fun canonicalSelfChatJid(ownJid: String): String {
        val bare = ownJid.trim().substringBefore("@").substringBefore(":")
        return if (bare.isBlank()) "" else "$bare@s.whatsapp.net"
    }

    /** Returns true when [chatJid] targets the user's own account ("Message yourself"). */
    fun isSelfChatJid(chatJid: String, ownJid: String): Boolean {
        if (chatJid.isBlank() || ownJid.isBlank()) return false
        if (chatJid.endsWith("@g.us") || chatJid.endsWith("@newsletter") || chatJid == "status@broadcast" || chatJid.endsWith(
                "@broadcast"
            )
        ) {
            return false
        }
        val chatUser = chatJid.trim().substringBefore("@").substringBefore(":")
        val ownUser = ownJid.trim().substringBefore("@").substringBefore(":")
        return chatUser.isNotBlank() && chatUser == ownUser
    }

    /**
     * Pure policy helper for Error 463 cold-start guard: returns true if the chat is a group/
     * channel/self-chat, has prior synced or alias message history, or belongs to a saved contact.
     */
    internal fun isKnownOrPriorHistoryChat(
        chatJid: String,
        ownJid: String = "",
        messageCount: Int = 0,
        aliasMessageCount: Int = 0,
        hasChatHistoryTimestamp: Boolean = false,
        isContactSaved: Boolean = false,
        isPhonebookSaved: Boolean = false
    ): Boolean {
        if (chatJid.endsWith("@g.us") ||
            chatJid == "status@broadcast" ||
            chatJid.endsWith("@newsletter") ||
            isSelfChatJid(chatJid, ownJid)
        ) {
            return true
        }
        return messageCount > 0 ||
            aliasMessageCount > 0 ||
            hasChatHistoryTimestamp ||
            isContactSaved ||
            isPhonebookSaved
    }

    /**
     * Error 463 Ban Guard: Returns true when outbound messaging to [chatJid] is safe without a
     * cold-start confirmation prompt (saved contact, device phonebook match, existing chat/alias
     * history, group, channel, or self-chat).
     */
    suspend fun canInitiateOutboundMessage(
        dao: WaDao,
        chatJid: String,
        ownJid: String = "",
        context: Context? = null,
        aliasJids: List<String> = emptyList()
    ): Boolean {
        if (chatJid.endsWith("@g.us") ||
            chatJid == "status@broadcast" ||
            chatJid.endsWith("@newsletter") ||
            isSelfChatJid(chatJid, ownJid)
        ) {
            return true
        }
        val msgCount = dao.countMessagesInChat(chatJid)
        var aliasMsgCount = 0
        for (alias in aliasJids) {
            if (alias.isNotBlank() && alias != chatJid) {
                aliasMsgCount += dao.countMessagesInChat(alias)
                if (aliasMsgCount > 0) break
            }
        }
        val chat = dao.getChat(chatJid)
        val contact = dao.getContact(chatJid) ?: aliasJids.firstNotNullOfOrNull { a ->
            if (a.isNotBlank() && a != chatJid) dao.getContact(a) else null
        }
        val hasChatHistoryTs = (chat?.lastMessageTimestamp ?: 0L) > 0L
        val isPhonebookSaved = context?.let { ctx ->
            val alt = aliasJids.firstOrNull { it.isNotBlank() && it != chatJid }.orEmpty()
            com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver.hasSavedPhonebookContact(
                ctx,
                chatJid,
                alt
            )
        } ?: false

        return isKnownOrPriorHistoryChat(
            chatJid = chatJid,
            ownJid = ownJid,
            messageCount = msgCount,
            aliasMessageCount = aliasMsgCount,
            hasChatHistoryTimestamp = hasChatHistoryTs,
            isContactSaved = contact?.isSaved == true,
            isPhonebookSaved = isPhonebookSaved
        )
    }
}
