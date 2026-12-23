package com.wa.beastclient.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.core.appicon.AppIcon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

private const val ICONS_PER_ROW = 5
private val PreviewSize = 48.dp

/** All launcher icons at a glance; a tap switches to one (#675). */
@Composable
fun AppIconPicker(
    selected: AppIcon,
    onSelect: (AppIcon) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AppIcon.entries.chunked(ICONS_PER_ROW).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { icon ->
                    AppIconChoice(
                        icon = icon,
                        selected = icon == selected,
                        onClick = { onSelect(icon) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(ICONS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AppIconChoice(
    icon: AppIcon,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .border(
                    width = 2.dp,
                    color = if (selected) colors.accentGreen else Color.Transparent,
                    shape = RoundedCornerShape(WuppRadius.Large)
                )
                .padding(4.dp)
        ) {
            AppIconPreview(icon, PreviewSize)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(icon.label),
            color = if (selected) colors.accentGreen else colors.textSecondary,
            // One line that shrinks to fit, so a long name in large text never breaks mid-word.
            autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = WuppTextSize.Caption, stepSize = 0.25.sp),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The icon as a launcher shows it: the middle 72 of the 108 dp its layers are drawn on. */
@Composable
private fun AppIconPreview(icon: AppIcon, size: Dp) {
    val shape = RoundedCornerShape(WuppRadius.Medium)
    Box(
        modifier = Modifier
            .size(size)
            // A thin edge keeps the dark icons visible on dark themes, and the white one on light.
            .border(1.dp, LocalWaColors.current.textSecondary.copy(alpha = 0.28f), shape)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        listOf(icon.background, icon.foreground).forEach { layer ->
            Image(
                painter = painterResource(layer),
                contentDescription = null,
                modifier = Modifier.requiredSize(size * 1.5f)
            )
        }
    }
}
