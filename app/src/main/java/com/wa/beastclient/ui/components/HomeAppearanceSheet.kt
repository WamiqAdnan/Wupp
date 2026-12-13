package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import sh.calvin.reorderable.ReorderableColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.domain.appearance.HomeAccentStyle
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.appearance.HomeBadgeStyle
import com.wa.beastclient.domain.appearance.HomeLayoutPreset
import com.wa.beastclient.domain.appearance.HomeNavStyle
import com.wa.beastclient.domain.appearance.HomeNewChatStyle
import com.wa.beastclient.domain.appearance.HomeRowDensity
import com.wa.beastclient.domain.appearance.HomeSectionKind
import com.wa.beastclient.domain.appearance.HomeSurfaceTone
import com.wa.beastclient.domain.appearance.moveSectionInOrder
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.ui.motion.WuppMotion

/**
 * Original geometric Wupp rounded emblem (squircle + twin rounded wave stroke).
 */
@Composable
fun WuppBrandMark(
    accent: Color,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.30f
        drawRoundRect(
            color = accent.copy(alpha = 0.16f),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.50f),
            topLeft = Offset(0.75f, 0.75f),
            size = Size(w - 1.5f, h - 1.5f),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = w * 0.06f)
        )
        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.36f)
            lineTo(w * 0.37f, h * 0.66f)
            lineTo(w * 0.50f, h * 0.42f)
            lineTo(w * 0.63f, h * 0.66f)
            lineTo(w * 0.76f, h * 0.36f)
        }
        drawPath(
            path = path,
            color = accent,
            style = Stroke(
                width = w * 0.105f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeAppearanceSheet(
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val cfg by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember { mutableIntStateOf(0) }
    val categories = listOf(appString(R.string.home_appearance_layout), appString(R.string.home_appearance_colors), appString(R.string.home_appearance_type), appString(R.string.home_appearance_rows), appString(R.string.home_appearance_order), appString(R.string.home_appearance_nav_amp), appString(R.string.home_appearance_motion))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.elevatedBar
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WuppBrandMark(
                        accent = cfg.accentStyle.resolve(colors.isDark),
                        size = 28.dp
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.ui_home_appearance_home_appearance),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.TitleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = appString(R.string.home_appearance_preset_live_preview, cfg.layoutPreset.label),
                            color = colors.textSecondary,
                            fontSize = WuppTextSize.Label
                        )
                    }
                }
                OutlinedButton(
                    onClick = { HomeAppearanceManager.resetCurrentLayout() },
                    shape = RoundedCornerShape(WuppRadius.Large)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(stringResource(R.string.common_reset), fontSize = WuppTextSize.BodySmall)
                }
            }

            // Live Mini Preview
            HomeAppearanceLivePreview(cfg = cfg)

            // Category Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEachIndexed { idx, label ->
                    val active = selectedCategory == idx
                    val accent = cfg.accentStyle.resolve(colors.isDark)
                    val bg by animateColorAsState(
                        targetValue = if (active) accent.copy(alpha = 0.20f) else colors.appSurface,
                        animationSpec = WuppMotion.orNone(WuppMotion.fade(WuppMotion.MEDIUM_SHORT_MS), cfg.reducedMotion),
                        label = "cat_bg_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(WuppRadius.Large))
                            .background(bg)
                            .border(
                                1.dp,
                                if (active) accent else colors.divider,
                                RoundedCornerShape(WuppRadius.Large)
                            )
                            .clickable { selectedCategory = idx }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) accent else colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }

            // Control Panel
            Surface(
                shape = RoundedCornerShape(WuppRadius.XLarge),
                color = colors.appSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedCategory) {
                        0 -> LayoutPresetControls(cfg = cfg)
                        1 -> ColorControls(cfg = cfg)
                        2 -> TypographyControls(cfg = cfg)
                        3 -> ChatRowControls(cfg = cfg)
                        4 -> SectionOrderControls(cfg = cfg)
                        5 -> NavAndNewChatControls(cfg = cfg)
                        else -> MotionControls(cfg = cfg)
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(WuppRadius.Large),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cfg.accentStyle.resolve(colors.isDark),
                    contentColor = cfg.accentStyle.resolve(colors.isDark).contrastingContentColor()
                )
            ) {
                Text(stringResource(R.string.common_done), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HomeAppearanceLivePreview(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)
    val previewSurface = when (cfg.surfaceTone) {
        HomeSurfaceTone.OLED_PURE -> if (colors.isDark) Color(0xFF000000) else colors.appSurface
        HomeSurfaceTone.ELEVATED_CARDS -> if (colors.isDark) Color(0xFF14181F) else Color(0xFFF6F7FA)
        HomeSurfaceTone.ADAPTIVE -> colors.appSurface
        HomeSurfaceTone.GRADIENT -> colors.appSurface
    }
    val rowBg = if (cfg.surfaceTone == HomeSurfaceTone.ELEVATED_CARDS) {
        if (colors.isDark) Color(0xFF1C222B) else Color.White
    } else {
        Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.XXLarge))
            .background(previewSurface)
            .border(1.dp, colors.divider, RoundedCornerShape(WuppRadius.XXLarge))
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Mini Top Bar matching selected preset
            when (cfg.layoutPreset) {
                HomeLayoutPreset.IOS_INSPIRED,
                HomeLayoutPreset.AIRY,
                HomeLayoutPreset.CARDS,
                HomeLayoutPreset.EDITORIAL -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.nav_chats),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.TitleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (cfg.newChatButtonStyle == HomeNewChatStyle.TOP_BAR_ONLY ||
                            cfg.newChatButtonStyle == HomeNewChatStyle.BOTH
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = accent.contrastingContentColor(),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                HomeLayoutPreset.CLASSIC -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WuppBrandMark(accent = accent, size = 20.dp)
                            Text(
                                text = "Wupp",
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Title,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (cfg.newChatButtonStyle == HomeNewChatStyle.TOP_BAR_ONLY ||
                            cfg.newChatButtonStyle == HomeNewChatStyle.BOTH
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                HomeLayoutPreset.COMPACT -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = stringResource(R.string.nav_chats),
                                color = colors.textPrimary,
                                fontSize = WuppTextSize.Body,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (cfg.newChatButtonStyle == HomeNewChatStyle.TOP_BAR_ONLY ||
                            cfg.newChatButtonStyle == HomeNewChatStyle.BOTH
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // Dynamic Section Order preview
            cfg.sectionOrder.forEach { sec ->
                when (sec) {
                    HomeSectionKind.SEARCH_BAR -> if (cfg.showSearchBar) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(colors.elevatedBar)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(stringResource(R.string.ui_home_appearance_search), color = colors.textSecondary, fontSize = WuppTextSize.Caption)
                        }
                    }
                    HomeSectionKind.FILTER_CHIPS -> if (cfg.showFilterChips) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(appString(R.string.home_filter_all) to true, appString(R.string.home_appearance_unread_3) to false, appString(R.string.nav_groups) to false).forEach { (lbl, act) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(WuppRadius.Medium))
                                        .background(if (act) accent.copy(alpha = 0.18f) else Color.Transparent)
                                        .border(
                                            0.8.dp,
                                            if (act) accent else colors.divider,
                                            RoundedCornerShape(WuppRadius.Medium)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = lbl,
                                        color = if (act) accent else colors.textSecondary,
                                        fontSize = WuppTextSize.Micro,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                    HomeSectionKind.ARCHIVED_BANNER -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = stringResource(R.string.home_archived_chats),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.Micro,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Sample Chat Rows
            PreviewSampleRow(
                name = "Amina Noor",
                preview = appString(R.string.home_appearance_draft_let_s_meet_at_5pm),
                time = "14:22",
                unread = 2,
                cfg = cfg,
                accent = accent,
                rowBg = rowBg,
                isDraft = true
            )
            if (cfg.showRowDividers) {
                HorizontalDivider(color = colors.divider)
            }
            PreviewSampleRow(
                name = "Design Crew",
                preview = appString(R.string.home_appearance_sara_uploaded_the_new_rounded_icons),
                time = "13:40",
                unread = 0,
                cfg = cfg,
                accent = accent,
                rowBg = rowBg,
                isDraft = false
            )

            // Mini Bottom Bar
            val barShape = when (cfg.navBarStyle) {
                HomeNavStyle.FLOATING_PILL -> RoundedCornerShape(WuppRadius.Large)
                HomeNavStyle.DOCKED_BAR -> RoundedCornerShape(WuppRadius.Small)
                HomeNavStyle.COMPACT_ICONS -> RoundedCornerShape(WuppRadius.Medium)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(barShape)
                    .background(colors.elevatedBar)
                    .border(0.7.dp, colors.divider, barShape)
                    .padding(vertical = if (cfg.navBarStyle == HomeNavStyle.COMPACT_ICONS) 5.dp else 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val navItems = listOf(
                    Icons.Rounded.ChatBubbleOutline to appString(R.string.nav_chats),
                    Icons.Rounded.Explore to appString(R.string.nav_updates),
                    Icons.Rounded.Groups to appString(R.string.nav_groups),
                    Icons.Rounded.Call to appString(R.string.nav_calls),
                    Icons.Rounded.Person to appString(R.string.nav_you)
                )
                navItems.forEachIndexed { idx, (icon, label) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (idx == 0) accent else colors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        if (cfg.showNavLabels && cfg.navBarStyle != HomeNavStyle.COMPACT_ICONS) {
                            Text(
                                text = label,
                                color = if (idx == 0) accent else colors.textSecondary,
                                fontSize = WuppTextSize.Micro
                            )
                        }
                    }
                }
            }
        }

        // Floating New-Chat preview badge
        if (cfg.newChatButtonStyle == HomeNewChatStyle.FLOATING_CIRCLE ||
            cfg.newChatButtonStyle == HomeNewChatStyle.EXTENDED_PILL ||
            cfg.newChatButtonStyle == HomeNewChatStyle.BOTH
        ) {
            val isExtended = cfg.newChatButtonStyle == HomeNewChatStyle.EXTENDED_PILL
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 36.dp)
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(accent)
                    .padding(horizontal = if (isExtended) 9.dp else 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = accent.contrastingContentColor(),
                    modifier = Modifier.size(12.dp)
                )
                if (isExtended) {
                    Text(
                        text = stringResource(R.string.ui_home_appearance_new_chat),
                        color = accent.contrastingContentColor(),
                        fontSize = WuppTextSize.Micro,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewSampleRow(
    name: String,
    preview: String,
    time: String,
    unread: Int,
    cfg: HomeAppearanceConfig,
    accent: Color,
    rowBg: Color,
    isDraft: Boolean
) {
    val colors = LocalWaColors.current
    val avatarScale = (cfg.avatarSizeDp * 0.62f).dp
    val vPad = (cfg.rowDensity.verticalPadDp * 0.42f).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .background(rowBg)
            .padding(horizontal = 6.dp, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(avatarScale)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.20f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.take(1),
                color = accent,
                fontSize = WuppTextSize.Caption,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = name,
                    color = colors.textPrimary,
                    fontSize = (12.5f * cfg.titleScale).sp,
                    fontWeight = if (unread > 0 && cfg.boldUnreadTitles) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = time,
                    color = if (unread > 0) accent else colors.textSecondary,
                    fontSize = WuppTextSize.Micro
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = preview,
                    color = if (isDraft) accent else colors.textSecondary,
                    fontSize = (10.5f * cfg.subtitleScale).sp,
                    maxLines = cfg.previewMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (unread > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    when (cfg.unreadBadgeStyle) {
                        HomeBadgeStyle.SOLID_PILL -> Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .background(accent)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = unread.toString(),
                                color = accent.contrastingContentColor(),
                                fontSize = WuppTextSize.Micro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HomeBadgeStyle.SOFT_TINT -> Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(WuppRadius.Small))
                                .background(accent.copy(alpha = 0.18f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = unread.toString(),
                                color = accent,
                                fontSize = WuppTextSize.Micro,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HomeBadgeStyle.MINIMAL_DOT -> Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutPresetControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)
    Text(
        text = stringResource(R.string.ui_home_appearance_choose_a_home_layout),
        color = colors.textPrimary,
        fontSize = WuppTextSize.Body,
        fontWeight = FontWeight.SemiBold
    )
    HomeLayoutPreset.entries.forEach { preset ->
        val selected = cfg.layoutPreset == preset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WuppRadius.Large))
                .background(if (selected) accent.copy(alpha = 0.14f) else colors.elevatedBar)
                .border(
                    1.2.dp,
                    if (selected) accent else colors.divider,
                    RoundedCornerShape(WuppRadius.Large)
                )
                .clickable { HomeAppearanceManager.applyLayoutPreset(preset) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preset.label,
                    color = if (selected) accent else colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = preset.subtitle,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = appString(R.string.home_appearance_selected),
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ColorControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val activeAccent = cfg.accentStyle.resolve(colors.isDark)
    Text(stringResource(R.string.ui_home_appearance_accent_tint), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeAccentStyle.entries.forEach { style ->
            val swatch = style.resolve(colors.isDark)
            val selected = cfg.accentStyle == style
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        if (selected) 2.5.dp else 1.dp,
                        if (selected) colors.textPrimary else Color.Transparent,
                        CircleShape
                    )
                    .clickable { HomeAppearanceManager.update { it.copy(accentStyle = style) } },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = style.label,
                        tint = swatch.contrastingContentColor(),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    Text(stringResource(R.string.ui_home_appearance_unread_badge), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeBadgeStyle.entries.map { it to it.label },
        selected = cfg.unreadBadgeStyle,
        accent = activeAccent,
        onSelect = { style -> HomeAppearanceManager.update { it.copy(unreadBadgeStyle = style) } }
    )

    Text(stringResource(R.string.ui_home_appearance_surface_tone), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeSurfaceTone.entries.map { it to it.label },
        selected = cfg.surfaceTone,
        accent = activeAccent,
        onSelect = { tone -> HomeAppearanceManager.update { it.copy(surfaceTone = tone) } }
    )
}

@Composable
private fun TypographyControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.ui_home_appearance_chat_title_size), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
        Text("${(cfg.titleScale * 100).toInt()}%", color = accent, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = cfg.titleScale,
        onValueChange = { v -> HomeAppearanceManager.update { it.copy(titleScale = v) } },
        valueRange = 0.85f..1.20f,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.ui_home_appearance_message_preview_size), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
        Text("${(cfg.subtitleScale * 100).toInt()}%", color = accent, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = cfg.subtitleScale,
        onValueChange = { v -> HomeAppearanceManager.update { it.copy(subtitleScale = v) } },
        valueRange = 0.85f..1.15f,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
    )

    ToggleRow(
        title = appString(R.string.home_appearance_bold_unread_chat_names),
        subtitle = appString(R.string.home_appearance_makes_unread_chats_stand_out_faster),
        checked = cfg.boldUnreadTitles,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(boldUnreadTitles = checked) } }
    )
}

@Composable
private fun ChatRowControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)

    Text(stringResource(R.string.ui_home_appearance_row_spacing), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeRowDensity.entries.map { it to it.label },
        selected = cfg.rowDensity,
        accent = accent,
        onSelect = { density -> HomeAppearanceManager.update { it.copy(rowDensity = density) } }
    )

    Text(stringResource(R.string.ui_home_appearance_avatar_size), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = listOf(42 to appString(R.string.whats_app_settings_small), 48 to appString(R.string.whats_app_settings_medium), 54 to appString(R.string.whats_app_settings_large)),
        selected = cfg.avatarSizeDp,
        accent = accent,
        onSelect = { size -> HomeAppearanceManager.update { it.copy(avatarSizeDp = size) } }
    )

    Text(stringResource(R.string.ui_home_appearance_preview_lines), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = listOf(1 to appString(R.string.home_appearance_1_line), 2 to appString(R.string.home_appearance_2_lines)),
        selected = cfg.previewMaxLines,
        accent = accent,
        onSelect = { lines -> HomeAppearanceManager.update { it.copy(previewMaxLines = lines) } }
    )

    ToggleRow(
        title = appString(R.string.home_appearance_subtle_row_dividers),
        subtitle = appString(R.string.home_appearance_show_thin_separators_between_chats),
        checked = cfg.showRowDividers,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(showRowDividers = checked) } }
    )
}

@Composable
private fun SectionOrderControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)

    Text(stringResource(R.string.ui_home_appearance_section_order), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    var order by remember { mutableStateOf(cfg.sectionOrder) }
    var dragging by remember { mutableStateOf(false) }
    // Follow saved changes (arrows, restore) but never swap the list out from under an active drag.
    LaunchedEffect(cfg.sectionOrder) {
        if (!dragging) order = cfg.sectionOrder
    }
    ReorderableColumn(
        list = order,
        onSettle = { from, to ->
            val next = order.toMutableList().apply { add(to, removeAt(from)) }
            order = next
            HomeAppearanceManager.update { it.copy(sectionOrder = next) }
        },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { idx, section, isDragging ->
        key(section) {
            ReorderableItem {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            shadowElevation = if (isDragging) 8.dp.toPx() else 0f
                            shape = RoundedCornerShape(WuppRadius.Medium)
                        }
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(colors.elevatedBar)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .draggableHandle(
                                onDragStarted = { dragging = true },
                                onDragStopped = { dragging = false }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DragHandle,
                            contentDescription = null,
                            tint = if (isDragging) accent else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = "${idx + 1}. ${section.label}",
                        color = colors.textPrimary,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = idx > 0 && !dragging,
                        onClick = {
                            HomeAppearanceManager.update {
                                it.copy(sectionOrder = moveSectionInOrder(it.sectionOrder, section, -1))
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = appString(R.string.nav_edit_move_up),
                            tint = if (idx > 0) accent else colors.textSecondary.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        enabled = idx < order.lastIndex && !dragging,
                        onClick = {
                            HomeAppearanceManager.update {
                                it.copy(sectionOrder = moveSectionInOrder(it.sectionOrder, section, 1))
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = appString(R.string.nav_edit_move_down),
                            tint = if (idx < order.lastIndex) accent else colors.textSecondary.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    ToggleRow(
        title = appString(R.string.home_appearance_show_search_bar),
        subtitle = appString(R.string.home_appearance_keep_inline_search_visible_at_the),
        checked = cfg.showSearchBar,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(showSearchBar = checked) } }
    )
    ToggleRow(
        title = appString(R.string.home_appearance_show_filter_chips),
        subtitle = appString(R.string.home_appearance_all_unread_favorites_and_groups),
        checked = cfg.showFilterChips,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(showFilterChips = checked) } }
    )
    if (cfg.showFilterChips) {
        DefaultHomeFilterPicker(accent)
    }
}

/** "Chats opens on": the chip or list picked here is selected when Wupp starts (#537). */
@Composable
private fun DefaultHomeFilterPicker(accent: Color) {
    val colors = LocalWaColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val stealth by com.wa.beastclient.domain.stealth.StealthMatrixManager.config.collectAsStateWithLifecycle()
    val lists by remember(context) { com.wa.beastclient.domain.lists.ChatListStore.observe(context) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val options = com.wa.beastclient.ui.DEFAULT_FILTER_CHIPS.map { it.name to stringResource(it.labelRes) } +
        lists.map { com.wa.beastclient.ui.DEFAULT_FILTER_LIST_PREFIX + it.id to it.name }
    // A list that was deleted shows as All, which is what Wupp opens on then.
    val selected = stealth.defaultHomeFilter.takeIf { key -> options.any { it.first == key } }
        ?: com.wa.beastclient.ui.HomeFilterChip.ALL.name
    Text(
        stringResource(R.string.home_appearance_default_filter_title),
        color = colors.textPrimary,
        fontSize = WuppTextSize.Body,
        fontWeight = FontWeight.SemiBold
    )
    ChoiceChipRow(
        options = options,
        selected = selected,
        accent = accent,
        onSelect = { key ->
            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig { it.copy(defaultHomeFilter = key) }
        }
    )
}

@Composable
private fun NavAndNewChatControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)

    Text(stringResource(R.string.ui_home_appearance_navigation_bar), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeNavStyle.entries.map { it to it.label },
        selected = cfg.navBarStyle,
        accent = accent,
        onSelect = { style -> HomeAppearanceManager.update { it.copy(navBarStyle = style) } }
    )

    ToggleRow(
        title = appString(R.string.home_appearance_show_tab_labels),
        subtitle = appString(R.string.home_appearance_display_text_under_navigation_icons),
        checked = cfg.showNavLabels,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(showNavLabels = checked) } }
    )

    Text(stringResource(R.string.ui_home_appearance_new_chat_button), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeNewChatStyle.entries.map { it to it.label },
        selected = cfg.newChatButtonStyle,
        accent = accent,
        onSelect = { style -> HomeAppearanceManager.update { it.copy(newChatButtonStyle = style) } }
    )
}

@Composable
private fun MotionControls(cfg: HomeAppearanceConfig) {
    val accent = cfg.accentStyle.resolve(LocalWaColors.current.isDark)
    ToggleRow(
        title = appString(R.string.home_appearance_reduced_motion),
        subtitle = appString(R.string.home_appearance_minimize_tab_badge_and_row_transitions),
        checked = cfg.reducedMotion,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(reducedMotion = checked) } }
    )
}

@Composable
private fun <T> ChoiceChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    accent: Color,
    onSelect: (T) -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(if (isSelected) accent.copy(alpha = 0.18f) else colors.elevatedBar)
                    .border(
                        1.dp,
                        if (isSelected) accent else colors.divider,
                        RoundedCornerShape(WuppRadius.Large)
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    color = if (isSelected) accent else colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = colors.textSecondary, fontSize = WuppTextSize.Label)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = accent.contrastingContentColor(), checkedTrackColor = accent)
        )
    }
}
