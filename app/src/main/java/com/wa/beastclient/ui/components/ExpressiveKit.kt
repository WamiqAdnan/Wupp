package com.wa.beastclient.ui.components

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.graphics.shapes.toPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.ui.motion.WuppMotion
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

enum class ExpressiveSegmentPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

/** Outer corners of a settings group and inner corners between its rows. */
val SettingsGroupRadius = 22.dp
val SettingsRowRadius = 6.dp

/**
 * Rows inside a group all get small corners. The group clips itself to [SettingsGroupRadius],
 * so its first and last rows get the big outer corners on their own, whatever their position
 * says. That lets rows move between groups or hide without breaking the shape.
 */
fun expressiveSegmentShape(position: ExpressiveSegmentPosition): RoundedCornerShape = when (position) {
    ExpressiveSegmentPosition.SINGLE -> RoundedCornerShape(SettingsGroupRadius)
    else -> RoundedCornerShape(SettingsRowRadius)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.985f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expressive_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A titled block of settings rows. Rows sit 2dp apart as separate tiles, with no lines between
 * them. A blank [title] leaves the header out.
 */
@Composable
fun ExpressiveSegmentedGroup(
    title: String,
    modifier: Modifier = Modifier,
    footer: String = "",
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalWaColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                color = colors.accentGreen,
                fontSize = WuppTextSize.Body,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .semantics { heading() }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SettingsGroupRadius)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
        if (footer.isNotBlank()) {
            Text(
                text = footer,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Label,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)
            )
        }
    }
}

/** Soft accent circle behind a settings icon. Grey when the setting is off. */
@Composable
fun SettingsIconDisc(
    icon: ImageVector,
    active: Boolean = true,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color? = null
) {
    val colors = LocalWaColors.current
    val accent = tint ?: colors.accentGreen
    val background by animateColorAsState(
        targetValue = if (active) {
            accent.copy(alpha = if (colors.isDark) 0.16f else 0.12f)
        } else {
            colors.textSecondary.copy(alpha = if (colors.isDark) 0.14f else 0.10f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "settings_disc_bg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) accent else colors.textSecondary,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "settings_disc_tint"
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveIconBadge(
    icon: ImageVector,
    contentDescription: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
    tintOverride: Color? = null
) {
    val colors = LocalWaColors.current
    val iconTint by animateColorAsState(
        targetValue = when {
            tintOverride != null -> tintOverride
            active -> colors.accentGreen
            else -> colors.textSecondary
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "badge_tint"
    )
    // A bare glyph reads lighter than a tinted tile on every row.
    Box(
        modifier = modifier.size(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(21.dp)
        )
    }
}

/**
 * Clean iOS/MB-inspired pill toggle switch with smooth spring thumb glide.
 */
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            colors.brightGreen
        } else if (colors.isDark) {
            Color.White.copy(alpha = 0.18f)
        } else {
            Color(0xFFCBD5E1)
        },
        animationSpec = WuppMotion.springLayout(),
        label = "pill_switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        animationSpec = WuppMotion.springGesture(),
        label = "pill_switch_thumb"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .shadow(
                    elevation = 2.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.25f)
                )
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** The standard Material switch, in the app's accent color. */
@Composable
fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean = true
) {
    val colors = LocalWaColors.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.accentGreen.contrastingContentColor(),
            checkedTrackColor = colors.accentGreen,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = if (colors.isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f),
            uncheckedBorderColor = colors.textSecondary.copy(alpha = 0.7f),
            disabledCheckedTrackColor = colors.accentGreen.copy(alpha = 0.4f),
            disabledCheckedThumbColor = colors.accentGreen.contrastingContentColor().copy(alpha = 0.8f),
            disabledUncheckedThumbColor = colors.textSecondary.copy(alpha = 0.5f),
            disabledUncheckedTrackColor = Color.Transparent,
            disabledUncheckedBorderColor = colors.textSecondary.copy(alpha = 0.35f)
        )
    )
}

@Composable
fun ExpressiveSegmentedContainer(
    position: ExpressiveSegmentPosition,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = LocalWaColors.current
    val shape = expressiveSegmentShape(position)
    val containerColor = if (highlighted) {
        colors.accentGreen.copy(alpha = if (colors.isDark) 0.16f else 0.12f)
    } else {
        colors.elevatedBar
    }
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsRowText(
    title: String,
    subtitle: String,
    onInfoClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = WuppTextSize.Title,
                fontWeight = FontWeight.Medium,
                lineHeight = 21.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (onInfoClick != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onInfoClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = appString(R.string.expressive_kit_info_about, title),
                        tint = colors.textSecondary.copy(alpha = 0.55f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = WuppTextSize.Body,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegmentedSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    position: ExpressiveSegmentPosition = ExpressiveSegmentPosition.MIDDLE,
    enabled: Boolean = true,
    onInfoClick: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }

    ExpressiveSegmentedContainer(
        position = position,
        modifier = Modifier
            .then(if (enabled) Modifier.expressivePressScale(interactionSource) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onValueChange = onCheckedChange
                )
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconDisc(icon = icon, active = checked && enabled)
            Spacer(modifier = Modifier.width(16.dp))
            SettingsRowText(
                title = title,
                subtitle = subtitle,
                onInfoClick = onInfoClick,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            // The whole row toggles, so the switch itself only shows the state.
            SettingsSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegmentedActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    badgeText: String? = null,
    position: ExpressiveSegmentPosition = ExpressiveSegmentPosition.MIDDLE,
    enabled: Boolean = true,
    flashHighlightAlpha: Float = 0f,
    showDot: Boolean = false,
    onInfoClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val clampedFlash = flashHighlightAlpha.coerceIn(0f, 1f)

    ExpressiveSegmentedContainer(
        position = position,
        modifier = Modifier
            .then(if (enabled) Modifier.expressivePressScale(interactionSource) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(
                    if (clampedFlash > 0.005f) {
                        Modifier.background(colors.accentGreen.copy(alpha = 0.26f * clampedFlash))
                    } else {
                        Modifier
                    }
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClick
                )
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconDisc(icon = icon, active = enabled)
            Spacer(modifier = Modifier.width(16.dp))
            SettingsRowText(
                title = title,
                subtitle = subtitle,
                onInfoClick = onInfoClick,
                modifier = Modifier.weight(1f)
            )
            // A short value on the end, like "Native VoIP" or a count. Plain text, no pill.
            if (!badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = badgeText,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 112.dp)
                )
            }
            if (showDot) {
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(SettingsAttentionDot)
                )
            }
        }
    }
}

/** Marks something that wants a tap, like a new version or a missing permission. */
val SettingsAttentionDot = Color(0xFFEF4444)

@Composable
fun ExpressiveSegmentedSliderRow(
    icon: ImageVector,
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0,
    position: ExpressiveSegmentPosition = ExpressiveSegmentPosition.MIDDLE,
    onClick: (() -> Unit)? = null
) {
    val colors = LocalWaColors.current
    ExpressiveSegmentedContainer(position = position) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconDisc(icon = icon)
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Title,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = valueLabel,
                    color = colors.accentGreen,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            androidx.compose.material3.Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = colors.accentGreen,
                    activeTrackColor = colors.accentGreen,
                    inactiveTrackColor = colors.pillInactiveBg
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 56.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun expressiveTileShape(index: Int): Shape = when (index % 4) {
    0 -> MaterialShapes.Cookie9Sided.toShape()
    1 -> MaterialShapes.Sunny.toShape()
    2 -> MaterialShapes.Clover4Leaf.toShape()
    else -> MaterialShapes.SoftBurst.toShape()
}

internal fun clampMorphProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

/**
 * Compose [Shape] backed by `androidx.graphics.shapes.Morph` for smooth M3 Expressive
 * polygon morphing (normalized `[0..1]` MaterialShapes coordinates scaled to layout bounds).
 */
class MorphPolygonShape(
    private val morph: androidx.graphics.shapes.Morph,
    private val progress: Float
) : Shape {
    private val matrix = android.graphics.Matrix()

    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val androidPath = morph.toPath(progress = clampMorphProgress(progress))
        matrix.reset()
        matrix.setScale(size.width, size.height)
        androidPath.transform(matrix)
        return androidx.compose.ui.graphics.Outline.Generic(
            androidx.compose.ui.graphics.Path().apply {
                addPath(androidPath.asComposePath())
            }
        )
    }
}

@Composable
fun rememberExpressiveMorphShape(
    start: androidx.graphics.shapes.RoundedPolygon,
    end: androidx.graphics.shapes.RoundedPolygon,
    progress: Float
): Shape {
    val morph = remember(start, end) { androidx.graphics.shapes.Morph(start, end) }
    val clamped = clampMorphProgress(progress)
    return remember(morph, clamped) { MorphPolygonShape(morph, clamped) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberAvatarSelectionMorphShape(selected: Boolean): Shape {
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "avatar_selection_morph"
    )
    return rememberExpressiveMorphShape(
        start = MaterialShapes.Circle,
        end = MaterialShapes.Cookie9Sided,
        progress = progress
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberFabMorphShape(
    active: Boolean,
    endPolygon: androidx.graphics.shapes.RoundedPolygon = MaterialShapes.SoftBurst
): Shape {
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "fab_morph"
    )
    return rememberExpressiveMorphShape(
        start = MaterialShapes.Circle,
        end = endPolygon,
        progress = progress
    )
}

