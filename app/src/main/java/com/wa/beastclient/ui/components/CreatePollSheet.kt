package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

/** WhatsApp's limits for a poll. */
internal const val POLL_MAX_OPTIONS = 12
internal const val POLL_MAX_TEXT = 255

/**
 * Cleans what was typed into a poll: trims, drops blank options and checks the rules
 * (a question, 2 to 12 different options). Returns the options to send, or null if it isn't ready.
 */
internal fun readyPollOptions(question: String, options: List<String>): List<String>? {
    if (question.isBlank()) return null
    val cleaned = options.map { it.trim() }.filter { it.isNotEmpty() }
    if (cleaned.size !in 2..POLL_MAX_OPTIONS) return null
    if (cleaned.toSet().size != cleaned.size) return null
    return cleaned
}

/** Option fields to show: always one empty field at the end, until the limit is reached. */
internal fun withTrailingEmptyOption(options: List<String>): List<String> {
    val trimmedTail = options.dropLastWhile { it.isBlank() }
    val base = if (trimmedTail.size < 2) trimmedTail + List(2 - trimmedTail.size) { "" } else trimmedTail
    return if (base.size < POLL_MAX_OPTIONS && base.last().isNotBlank()) base + "" else base
}

/** Make a poll (#443): question, up to 12 options, and whether people can pick more than one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePollSheet(
    onSend: (question: String, options: List<String>, multipleAnswers: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var question by rememberSaveable { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var multiple by rememberSaveable { mutableStateOf(true) }

    val ready = readyPollOptions(question, options)
    val hasDuplicates = options.map { it.trim() }.filter { it.isNotEmpty() }.let { it.toSet().size != it.size }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accentGreen,
        unfocusedBorderColor = colors.divider,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.elevatedBar
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.poll_create_title),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.common_close), tint = colors.textSecondary)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { if (it.length <= POLL_MAX_TEXT) question = it },
                    label = { Text(stringResource(R.string.poll_question_label)) },
                    placeholder = { Text(stringResource(R.string.poll_question_hint)) },
                    colors = fieldColors,
                    shape = RoundedCornerShape(WuppRadius.Large),
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.poll_options_label),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.SemiBold
                )
                options.forEachIndexed { index, value ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { text ->
                            if (text.length <= POLL_MAX_TEXT && !text.contains('\n')) {
                                options[index] = text
                                val next = withTrailingEmptyOption(options.toList())
                                if (next != options.toList()) {
                                    options.clear()
                                    options.addAll(next)
                                }
                            }
                        },
                        placeholder = { Text(stringResource(R.string.poll_option_hint, index + 1)) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(WuppRadius.Medium),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (hasDuplicates) {
                    Text(stringResource(R.string.poll_duplicate_options), color = colors.antiDeleteRed, fontSize = WuppTextSize.Label)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.poll_allow_multiple),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.Body,
                    modifier = Modifier.weight(1f)
                )
                WuppSwitch(
                    checked = multiple,
                    onCheckedChange = { multiple = it }
                )
            }

            Button(
                onClick = { ready?.let { onSend(question.trim(), it, multiple) } },
                enabled = ready != null,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Text(stringResource(R.string.poll_send), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
