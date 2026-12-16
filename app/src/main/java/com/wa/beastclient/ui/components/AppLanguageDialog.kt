package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius

@Composable
fun AppLanguageDialog(
    currentLanguage: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val options = listOf(
        LocaleHelper.LANG_SYSTEM to stringResource(R.string.language_system),
        LocaleHelper.LANG_EN to stringResource(R.string.language_english),
        LocaleHelper.LANG_TR to stringResource(R.string.language_turkish),
        LocaleHelper.LANG_ES to stringResource(R.string.language_spanish),
        LocaleHelper.LANG_FR to stringResource(R.string.language_french),
        LocaleHelper.LANG_IT to stringResource(R.string.language_italian),
        LocaleHelper.LANG_AR to stringResource(R.string.language_arabic)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textPrimary,
        title = {
            Text(
                text = stringResource(R.string.language_dialog_title),
                fontWeight = FontWeight.Bold,
                fontSize = WuppTextSize.TitleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (code, label) ->
                    val selected = currentLanguage == code
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(
                                if (selected) colors.accentGreen.copy(alpha = 0.16f)
                                else colors.pillInactiveBg
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.accentGreen else colors.divider,
                                shape = RoundedCornerShape(WuppRadius.Medium)
                            )
                            .clickable {
                                onSelectLanguage(code)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            color = if (selected) colors.accentGreen else colors.textPrimary,
                            fontSize = WuppTextSize.Body,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accentGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}
