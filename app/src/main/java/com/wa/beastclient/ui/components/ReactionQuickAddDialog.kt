package com.wa.beastclient.ui.components

import android.view.ContextThemeWrapper
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.emoji2.emojipicker.EmojiPickerView
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.core.i18n.appString

/**
 * The "+" in the reaction grid: a sheet with the full emoji set (categories, recents and skin
 * tones from AndroidX's emoji picker, the same one the composer uses), like WhatsApp (#698).
 * Tapping an emoji reacts with it. With "Add to list" on, it also stays in the reaction grid
 * for next time (#456).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReactionQuickAddDialog(
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    /** #456: keep the emoji in the reaction grid for next time. Null hides the toggle. */
    onAddToList: ((String) -> Unit)? = null
) {
    val colors = LocalWaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var addToList by rememberSaveable { mutableStateOf(false) }
    val latestOnPick by rememberUpdatedState(onPick)
    val latestOnAddToList by rememberUpdatedState(onAddToList)
    val latestAddToList by rememberUpdatedState(addToList)
    val pick: (String) -> Unit = remember {
        { emoji ->
            if (emoji.isNotBlank()) {
                if (latestAddToList) latestOnAddToList?.invoke(emoji)
                latestOnPick(emoji)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.elevatedBar
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = appString(R.string.reaction_quick_add_react_with_any_emoji),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Title,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (onAddToList != null) {
                    FilterChip(
                        selected = addToList,
                        onClick = { addToList = !addToList },
                        label = { Text(appString(R.string.reaction_quick_add_add_to_list)) },
                        leadingIcon = if (addToList) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colors.pillInactiveBg,
                            labelColor = colors.textPrimary,
                            selectedContainerColor = colors.pillActiveBg,
                            selectedLabelColor = colors.pillActiveText,
                            selectedLeadingIconColor = colors.pillActiveText
                        )
                    )
                }
            }
            key(colors.isDark) {
                val themeRes = if (colors.isDark) {
                    R.style.ThemeOverlay_Wupp_EmojiPicker_Dark
                } else {
                    R.style.ThemeOverlay_Wupp_EmojiPicker_Light
                }
                val sheetBg = colors.elevatedBar.toArgb()
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    factory = { ctx ->
                        EmojiPickerView(ContextThemeWrapper(ctx, themeRes)).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(sheetBg)
                            emojiGridColumns = 8
                            setOnEmojiPickedListener { item -> pick(item.emoji) }
                        }
                    },
                    update = { picker -> picker.setBackgroundColor(sheetBg) }
                )
            }
        }
    }
}
