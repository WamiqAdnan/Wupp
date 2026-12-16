package com.wa.beastclient.domain.appearance

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HomeLayoutPreset(val key: String, @androidx.annotation.StringRes val labelRes: Int, @androidx.annotation.StringRes val subtitleRes: Int) {
    CLASSIC("classic", R.string.home_layout_preset_classic_label, R.string.home_layout_preset_classic_subtitle),
    IOS_INSPIRED("ios_inspired", R.string.home_layout_preset_ios_inspired_label, R.string.home_layout_preset_ios_inspired_subtitle),
    COMPACT("compact", R.string.home_layout_preset_compact_label, R.string.home_layout_preset_compact_subtitle),
    AIRY("airy", R.string.home_layout_preset_airy_label, R.string.home_layout_preset_airy_subtitle),
    CARDS("cards", R.string.home_layout_preset_cards_label, R.string.home_layout_preset_cards_subtitle),
    EDITORIAL("editorial", R.string.home_layout_preset_editorial_label, R.string.home_layout_preset_editorial_subtitle);

    val subtitle: String get() = appString(subtitleRes)

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeLayoutPreset =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: IOS_INSPIRED
    }
}

enum class HomeAccentStyle(val key: String, @androidx.annotation.StringRes val labelRes: Int, val darkColor: Color, val lightColor: Color) {
    EMERALD("emerald", R.string.home_accent_style_emerald_label, Color(0xFF21C063), Color(0xFF128C4A)),
    OCEAN("ocean", R.string.home_accent_style_ocean_label, Color(0xFF38BDF8), Color(0xFF0284C7)),
    VIOLET("violet", R.string.home_accent_style_violet_label, Color(0xFFA78BFA), Color(0xFF7C3AED)),
    AMBER("amber", R.string.home_accent_style_amber_label, Color(0xFFFBBF24), Color(0xFFD97706)),
    CORAL("coral", R.string.home_accent_style_coral_label, Color(0xFFFB7185), Color(0xFFE11D48));

    val label: String get() = appString(labelRes)

    fun resolve(isDark: Boolean): Color = if (isDark) darkColor else lightColor

    companion object {
        fun fromKey(raw: String?): HomeAccentStyle =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: EMERALD
    }
}

enum class HomeBadgeStyle(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    SOLID_PILL("solid_pill", R.string.home_badge_style_solid_pill_label),
    SOFT_TINT("soft_tint", R.string.home_badge_style_soft_tint_label),
    MINIMAL_DOT("minimal_dot", R.string.home_badge_style_minimal_dot_label);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeBadgeStyle =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SOLID_PILL
    }
}

enum class HomeSurfaceTone(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    ADAPTIVE("adaptive", R.string.home_surface_tone_adaptive_label),
    OLED_PURE("oled_pure", R.string.home_surface_tone_oled_pure_label),
    ELEVATED_CARDS("elevated_cards", R.string.home_surface_tone_elevated_cards_label),
    GRADIENT("gradient", R.string.home_surface_tone_gradient_label);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeSurfaceTone =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: ADAPTIVE
    }
}

enum class HomeRowDensity(val key: String, @androidx.annotation.StringRes val labelRes: Int, val verticalPadDp: Float) {
    COZY("cozy", R.string.home_row_density_cozy_label, 13f),
    STANDARD("standard", R.string.home_row_density_standard_label, 9.5f),
    COMPACT("compact", R.string.home_layout_preset_compact_label, 6f);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeRowDensity =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: STANDARD
    }
}

enum class HomeSectionKind(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    SEARCH_BAR("search_bar", R.string.home_section_kind_search_bar_label),
    FILTER_CHIPS("filter_chips", R.string.home_section_kind_filter_chips_label),
    ARCHIVED_BANNER("archived_banner", R.string.home_section_kind_archived_banner_label);

    val label: String get() = appString(labelRes)

    companion object {
        val DEFAULT_ORDER = listOf(SEARCH_BAR, FILTER_CHIPS, ARCHIVED_BANNER)

        fun fromKey(raw: String?): HomeSectionKind? =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) }
    }
}

enum class HomeNavStyle(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    FLOATING_PILL("floating_pill", R.string.home_nav_style_floating_pill_label),
    DOCKED_BAR("docked_bar", R.string.home_nav_style_docked_bar_label),
    COMPACT_ICONS("compact_icons", R.string.home_nav_style_compact_icons_label);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeNavStyle =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: FLOATING_PILL
    }
}

enum class HomeNewChatStyle(val key: String, @androidx.annotation.StringRes val labelRes: Int) {
    TOP_BAR_ONLY("top_bar_only", R.string.home_new_chat_style_top_bar_only_label),
    FLOATING_CIRCLE("floating_circle", R.string.home_new_chat_style_floating_circle_label),
    EXTENDED_PILL("extended_pill", R.string.home_new_chat_style_extended_pill_label),
    BOTH("both", R.string.home_new_chat_style_both_label);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromKey(raw: String?): HomeNewChatStyle =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: TOP_BAR_ONLY
    }
}

data class HomeAppearanceConfig(
    val layoutPreset: HomeLayoutPreset = HomeLayoutPreset.IOS_INSPIRED,
    val accentStyle: HomeAccentStyle = HomeAccentStyle.EMERALD,
    val unreadBadgeStyle: HomeBadgeStyle = HomeBadgeStyle.SOLID_PILL,
    val surfaceTone: HomeSurfaceTone = HomeSurfaceTone.ADAPTIVE,
    val titleScale: Float = 1.0f,
    val subtitleScale: Float = 1.0f,
    val boldUnreadTitles: Boolean = true,
    val rowDensity: HomeRowDensity = HomeRowDensity.STANDARD,
    val avatarSizeDp: Int = 48,
    val showRowDividers: Boolean = false,
    val previewMaxLines: Int = 1,
    val sectionOrder: List<HomeSectionKind> = HomeSectionKind.DEFAULT_ORDER,
    val showSearchBar: Boolean = true,
    val showFilterChips: Boolean = true,
    val navBarStyle: HomeNavStyle = HomeNavStyle.FLOATING_PILL,
    val showNavLabels: Boolean = true,
    val newChatButtonStyle: HomeNewChatStyle = HomeNewChatStyle.TOP_BAR_ONLY,
    val reducedMotion: Boolean = false,
    val hiddenNavTabs: Set<Int> = emptySet(),
    val navTabOrder: List<Int> = DEFAULT_NAV_TAB_ORDER
)

fun presetDefaultsFor(layout: HomeLayoutPreset): HomeAppearanceConfig = when (layout) {
    HomeLayoutPreset.CLASSIC -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.CLASSIC,
        accentStyle = HomeAccentStyle.EMERALD,
        unreadBadgeStyle = HomeBadgeStyle.SOLID_PILL,
        surfaceTone = HomeSurfaceTone.ADAPTIVE,
        titleScale = 1.0f,
        subtitleScale = 1.0f,
        boldUnreadTitles = true,
        rowDensity = HomeRowDensity.STANDARD,
        avatarSizeDp = 48,
        showRowDividers = true,
        previewMaxLines = 1,
        sectionOrder = listOf(
            HomeSectionKind.SEARCH_BAR,
            HomeSectionKind.FILTER_CHIPS,
            HomeSectionKind.ARCHIVED_BANNER
        ),
        showSearchBar = true,
        showFilterChips = true,
        navBarStyle = HomeNavStyle.DOCKED_BAR,
        showNavLabels = true,
        newChatButtonStyle = HomeNewChatStyle.FLOATING_CIRCLE,
        reducedMotion = false
    )

    HomeLayoutPreset.IOS_INSPIRED -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.IOS_INSPIRED,
        accentStyle = HomeAccentStyle.EMERALD,
        unreadBadgeStyle = HomeBadgeStyle.SOLID_PILL,
        surfaceTone = HomeSurfaceTone.ADAPTIVE,
        titleScale = 1.0f,
        subtitleScale = 1.0f,
        boldUnreadTitles = true,
        rowDensity = HomeRowDensity.COZY,
        avatarSizeDp = 50,
        showRowDividers = false,
        previewMaxLines = 1,
        sectionOrder = listOf(
            HomeSectionKind.SEARCH_BAR,
            HomeSectionKind.FILTER_CHIPS,
            HomeSectionKind.ARCHIVED_BANNER
        ),
        showSearchBar = true,
        showFilterChips = true,
        navBarStyle = HomeNavStyle.FLOATING_PILL,
        showNavLabels = true,
        newChatButtonStyle = HomeNewChatStyle.TOP_BAR_ONLY,
        reducedMotion = false
    )

    HomeLayoutPreset.COMPACT -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.COMPACT,
        accentStyle = HomeAccentStyle.EMERALD,
        unreadBadgeStyle = HomeBadgeStyle.SOFT_TINT,
        surfaceTone = HomeSurfaceTone.OLED_PURE,
        titleScale = 0.92f,
        subtitleScale = 0.92f,
        boldUnreadTitles = true,
        rowDensity = HomeRowDensity.COMPACT,
        avatarSizeDp = 42,
        showRowDividers = false,
        previewMaxLines = 1,
        sectionOrder = listOf(
            HomeSectionKind.FILTER_CHIPS,
            HomeSectionKind.SEARCH_BAR,
            HomeSectionKind.ARCHIVED_BANNER
        ),
        showSearchBar = true,
        showFilterChips = true,
        navBarStyle = HomeNavStyle.COMPACT_ICONS,
        showNavLabels = false,
        newChatButtonStyle = HomeNewChatStyle.TOP_BAR_ONLY,
        reducedMotion = false
    )

    HomeLayoutPreset.AIRY -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.AIRY,
        unreadBadgeStyle = HomeBadgeStyle.MINIMAL_DOT,
        surfaceTone = HomeSurfaceTone.ADAPTIVE,
        boldUnreadTitles = false,
        rowDensity = HomeRowDensity.COZY,
        avatarSizeDp = 40,
        showRowDividers = false,
        showFilterChips = false,
        navBarStyle = HomeNavStyle.COMPACT_ICONS,
        showNavLabels = false,
        newChatButtonStyle = HomeNewChatStyle.FLOATING_CIRCLE
    )

    HomeLayoutPreset.CARDS -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.CARDS,
        unreadBadgeStyle = HomeBadgeStyle.SOFT_TINT,
        surfaceTone = HomeSurfaceTone.ELEVATED_CARDS,
        rowDensity = HomeRowDensity.STANDARD,
        avatarSizeDp = 46,
        showRowDividers = false,
        previewMaxLines = 2,
        navBarStyle = HomeNavStyle.FLOATING_PILL,
        newChatButtonStyle = HomeNewChatStyle.EXTENDED_PILL
    )

    HomeLayoutPreset.EDITORIAL -> HomeAppearanceConfig(
        layoutPreset = HomeLayoutPreset.EDITORIAL,
        unreadBadgeStyle = HomeBadgeStyle.SOLID_PILL,
        surfaceTone = HomeSurfaceTone.ADAPTIVE,
        titleScale = 1.1f,
        rowDensity = HomeRowDensity.STANDARD,
        showRowDividers = true,
        previewMaxLines = 1,
        navBarStyle = HomeNavStyle.DOCKED_BAR,
        showNavLabels = true,
        newChatButtonStyle = HomeNewChatStyle.TOP_BAR_ONLY
    )
}

internal fun sanitizeSectionOrder(rawOrder: List<HomeSectionKind>): List<HomeSectionKind> {
    val deduped = rawOrder.distinct().toMutableList()
    for (kind in HomeSectionKind.DEFAULT_ORDER) {
        if (kind !in deduped) deduped.add(kind)
    }
    return deduped
}

internal fun moveSectionInOrder(
    order: List<HomeSectionKind>,
    kind: HomeSectionKind,
    delta: Int
): List<HomeSectionKind> {
    val clean = sanitizeSectionOrder(order).toMutableList()
    val idx = clean.indexOf(kind)
    if (idx < 0) return clean
    val target = (idx + delta).coerceIn(0, clean.lastIndex)
    if (target == idx) return clean
    clean.removeAt(idx)
    clean.add(target, kind)
    return clean
}

internal val VALID_NAV_TAB_IDS = setOf(0, 4, 1, 6, 2, 5, 3)

/** Bottom bar tab IDs in their default left-to-right order: Chats, Groups, Updates, Channels, Communities, Calls, You. */
val DEFAULT_NAV_TAB_ORDER: List<Int> = listOf(0, 4, 1, 6, 2, 5, 3)

/** Keeps known tab IDs once each, in the saved order, and appends any missing ones in default order. */
internal fun sanitizeNavTabOrder(raw: List<Int>): List<Int> {
    val clean = LinkedHashSet<Int>()
    raw.forEach { if (it in VALID_NAV_TAB_IDS) clean.add(it) }
    DEFAULT_NAV_TAB_ORDER.forEach { clean.add(it) }
    return clean.toList()
}

/**
 * Moves [tabId] one step past its visible neighbour ([step] = -1 earlier, +1 later) and
 * returns the new full order. Tabs that are hidden or unavailable keep their slots.
 */
internal fun moveNavTab(order: List<Int>, visible: List<Int>, tabId: Int, step: Int): List<Int> {
    val from = visible.indexOf(tabId)
    val neighbour = visible.getOrNull(from + step)
    if (from < 0 || neighbour == null) return sanitizeNavTabOrder(order)
    val full = sanitizeNavTabOrder(order).toMutableList()
    val a = full.indexOf(tabId)
    val b = full.indexOf(neighbour)
    full[a] = neighbour
    full[b] = tabId
    return full
}

/**
 * Writes a reordered subset of tabs (e.g. the rows shown in the editor) back into the full
 * order. The subset reuses the slots its tabs held, so tabs outside it do not move.
 */
internal fun mergeNavTabSubset(order: List<Int>, reorderedSubset: List<Int>): List<Int> {
    val full = sanitizeNavTabOrder(order).toMutableList()
    val subset = reorderedSubset.filter { it in full }.distinct()
    val slots = full.indices.filter { full[it] in subset }
    if (slots.size != subset.size) return full
    slots.forEachIndexed { i, slot -> full[slot] = subset[i] }
    return full
}

internal fun sanitizeHiddenNavTabs(raw: Set<Int>): Set<Int> {
    val filtered = raw.filterTo(LinkedHashSet()) { it in VALID_NAV_TAB_IDS }
    // Never allow every tab to be hidden; keep Chats (0) visible if all valid IDs were hidden.
    if (filtered.containsAll(VALID_NAV_TAB_IDS)) {
        filtered.remove(0)
    }
    return filtered
}

internal fun serializeHomeAppearance(config: HomeAppearanceConfig): String {
    val orderStr = sanitizeSectionOrder(config.sectionOrder).joinToString(",") { it.key }
    val hiddenTabsStr = sanitizeHiddenNavTabs(config.hiddenNavTabs).sorted().joinToString(",")
    val navOrderStr = sanitizeNavTabOrder(config.navTabOrder).joinToString(",")
    return buildString {
        appendLine("layoutPreset=${config.layoutPreset.key}")
        appendLine("accentStyle=${config.accentStyle.key}")
        appendLine("unreadBadgeStyle=${config.unreadBadgeStyle.key}")
        appendLine("surfaceTone=${config.surfaceTone.key}")
        appendLine("titleScale=${config.titleScale}")
        appendLine("subtitleScale=${config.subtitleScale}")
        appendLine("boldUnreadTitles=${config.boldUnreadTitles}")
        appendLine("rowDensity=${config.rowDensity.key}")
        appendLine("avatarSizeDp=${config.avatarSizeDp}")
        appendLine("showRowDividers=${config.showRowDividers}")
        appendLine("previewMaxLines=${config.previewMaxLines}")
        appendLine("sectionOrder=$orderStr")
        appendLine("showSearchBar=${config.showSearchBar}")
        appendLine("showFilterChips=${config.showFilterChips}")
        appendLine("navBarStyle=${config.navBarStyle.key}")
        appendLine("showNavLabels=${config.showNavLabels}")
        appendLine("newChatButtonStyle=${config.newChatButtonStyle.key}")
        appendLine("reducedMotion=${config.reducedMotion}")
        appendLine("hiddenNavTabs=$hiddenTabsStr")
        append("navTabOrder=$navOrderStr")
    }
}

/** Home layout as plain key/value pairs, for settings export. */
internal fun homeAppearanceToMap(config: HomeAppearanceConfig): Map<String, String> =
    serializeHomeAppearance(config).lineSequence()
        .mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
        }
        .toMap()

/** Builds a Home layout from imported key/value pairs. Missing or bad values fall back to preset defaults. */
internal fun homeAppearanceFromMap(map: Map<String, String>): HomeAppearanceConfig =
    deserializeHomeAppearance(
        map.entries
            .filter { (k, v) -> k.isNotBlank() && '=' !in k && '\n' !in k && '\n' !in v }
            .joinToString("\n") { (k, v) -> "$k=$v" }
    )

internal fun deserializeHomeAppearance(raw: String?): HomeAppearanceConfig {
    if (raw.isNullOrBlank()) return HomeAppearanceConfig()
    return runCatching {
        val map = raw.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
            }
            .toMap()
        val preset = HomeLayoutPreset.fromKey(map["layoutPreset"])
        val base = presetDefaultsFor(preset)
        val parsedOrder = map["sectionOrder"]
            ?.split(',')
            ?.mapNotNull { HomeSectionKind.fromKey(it.trim()) }
            .orEmpty()
        val parsedHiddenTabs = map["hiddenNavTabs"]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.toSet()
            ?: emptySet()
        val parsedNavOrder = map["navTabOrder"]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            .orEmpty()
        base.copy(
            accentStyle = HomeAccentStyle.fromKey(map["accentStyle"] ?: base.accentStyle.key),
            unreadBadgeStyle = HomeBadgeStyle.fromKey(map["unreadBadgeStyle"] ?: base.unreadBadgeStyle.key),
            surfaceTone = HomeSurfaceTone.fromKey(map["surfaceTone"] ?: base.surfaceTone.key),
            titleScale = map["titleScale"]?.toFloatOrNull()?.coerceIn(0.85f, 1.20f) ?: base.titleScale,
            subtitleScale = map["subtitleScale"]?.toFloatOrNull()?.coerceIn(0.85f, 1.15f) ?: base.subtitleScale,
            boldUnreadTitles = map["boldUnreadTitles"]?.toBooleanStrictOrNull() ?: base.boldUnreadTitles,
            rowDensity = HomeRowDensity.fromKey(map["rowDensity"] ?: base.rowDensity.key),
            avatarSizeDp = map["avatarSizeDp"]?.toIntOrNull()?.coerceIn(38, 58) ?: base.avatarSizeDp,
            showRowDividers = map["showRowDividers"]?.toBooleanStrictOrNull() ?: base.showRowDividers,
            previewMaxLines = map["previewMaxLines"]?.toIntOrNull()?.coerceIn(1, 2) ?: base.previewMaxLines,
            sectionOrder = sanitizeSectionOrder(if (parsedOrder.isEmpty()) base.sectionOrder else parsedOrder),
            showSearchBar = map["showSearchBar"]?.toBooleanStrictOrNull() ?: base.showSearchBar,
            showFilterChips = map["showFilterChips"]?.toBooleanStrictOrNull() ?: base.showFilterChips,
            navBarStyle = HomeNavStyle.fromKey(map["navBarStyle"] ?: base.navBarStyle.key),
            showNavLabels = map["showNavLabels"]?.toBooleanStrictOrNull() ?: base.showNavLabels,
            newChatButtonStyle = HomeNewChatStyle.fromKey(map["newChatButtonStyle"] ?: base.newChatButtonStyle.key),
            reducedMotion = map["reducedMotion"]?.toBooleanStrictOrNull() ?: base.reducedMotion,
            hiddenNavTabs = sanitizeHiddenNavTabs(parsedHiddenTabs),
            navTabOrder = sanitizeNavTabOrder(parsedNavOrder)
        )
    }.getOrDefault(HomeAppearanceConfig())
}

/**
 * Persists Home Screen layout presets and visual customization preferences.
 */
object HomeAppearanceManager {
    private const val PREFS_NAME = "wupp_home_appearance"
    private const val KEY_CONFIG_JSON = "home_appearance_json"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _config = MutableStateFlow(HomeAppearanceConfig())
    val config: StateFlow<HomeAppearanceConfig> = _config.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        val raw = prefs?.getString(KEY_CONFIG_JSON, null)
        _config.value = deserializeHomeAppearance(raw)
    }

    fun update(transform: (HomeAppearanceConfig) -> HomeAppearanceConfig) {
        val next = transform(_config.value).let {
            it.copy(
                titleScale = it.titleScale.coerceIn(0.85f, 1.20f),
                subtitleScale = it.subtitleScale.coerceIn(0.85f, 1.15f),
                avatarSizeDp = it.avatarSizeDp.coerceIn(38, 58),
                previewMaxLines = it.previewMaxLines.coerceIn(1, 2),
                sectionOrder = sanitizeSectionOrder(it.sectionOrder),
                hiddenNavTabs = sanitizeHiddenNavTabs(it.hiddenNavTabs),
                navTabOrder = sanitizeNavTabOrder(it.navTabOrder)
            )
        }
        _config.value = next
        prefs?.edit()?.putString(KEY_CONFIG_JSON, serializeHomeAppearance(next))?.apply()
    }

    fun exportPortable(): Map<String, String> = homeAppearanceToMap(_config.value)

    /**
     * Replaces the Home layout with an imported one.
     * @return how many of the imported keys were recognized.
     */
    fun importPortable(map: Map<String, String>): Int {
        val known = homeAppearanceToMap(HomeAppearanceConfig()).keys
        val recognized = map.filterKeys { it in known }
        if (recognized.isEmpty()) return 0
        val imported = homeAppearanceFromMap(recognized)
        update { imported }
        return recognized.size
    }

    fun applyLayoutPreset(preset: HomeLayoutPreset) {
        val defaults = presetDefaultsFor(preset)
        update { cur -> defaults.copy(hiddenNavTabs = cur.hiddenNavTabs, navTabOrder = cur.navTabOrder) }
    }

    fun resetCurrentLayout() {
        applyLayoutPreset(_config.value.layoutPreset)
    }

    fun isReducedMotionEffective(context: Context, cfg: HomeAppearanceConfig = _config.value): Boolean {
        if (cfg.reducedMotion) return true
        val animScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
        }.getOrDefault(1.0f)
        return animScale <= 0f
    }
}
