package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.ScheduledRepeatType
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WaColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleMessageDialog(
    chatJid: String,
    chatTitle: String,
    initialMessage: ScheduledMessage? = null,
    initialText: String = "",
    colors: WaColors,
    onDismiss: () -> Unit,
    onSave: (ScheduledMessage) -> Unit
) {
    val context = LocalContext.current
    val is24Hour = remember { DateFormat.is24HourFormat(context) }

    var text by remember { mutableStateOf(initialMessage?.text ?: initialText) }
    var targetRecipient by remember { mutableStateOf(initialMessage?.chatJid ?: chatJid) }
    var repeatType by remember { mutableStateOf(initialMessage?.repeatType ?: ScheduledRepeatType.ONCE) }
    var selectedDays by remember { mutableStateOf(initialMessage?.customDaysOfWeek?.toSet() ?: emptySet()) }

    val initialCalendar = remember {
        Calendar.getInstance().apply {
            if (initialMessage != null && initialMessage.scheduledEpochMs > System.currentTimeMillis()) {
                timeInMillis = initialMessage.scheduledEpochMs
            } else {
                // Default to 1 hour from now, rounded to next 5 minutes
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, (get(Calendar.MINUTE) / 5) * 5)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
    }

    var scheduledYear by remember { mutableIntStateOf(initialCalendar.get(Calendar.YEAR)) }
    var scheduledMonth by remember { mutableIntStateOf(initialCalendar.get(Calendar.MONTH)) }
    var scheduledDay by remember { mutableIntStateOf(initialCalendar.get(Calendar.DAY_OF_MONTH)) }
    var scheduledHour by remember { mutableIntStateOf(initialCalendar.get(Calendar.HOUR_OF_DAY)) }
    var scheduledMinute by remember { mutableIntStateOf(initialCalendar.get(Calendar.MINUTE)) }

    val formattedDate = remember(scheduledYear, scheduledMonth, scheduledDay) {
        val c = Calendar.getInstance().apply {
            set(scheduledYear, scheduledMonth, scheduledDay)
        }
        SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(c.time)
    }

    val formattedTime = remember(scheduledHour, scheduledMinute) {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, scheduledHour)
            set(Calendar.MINUTE, scheduledMinute)
        }
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        SimpleDateFormat(pattern, Locale.getDefault()).format(c.time)
    }

    val daysOfWeek = remember {
        listOf(
            Calendar.SUNDAY to appString(R.string.schedule_message_sun),
            Calendar.MONDAY to appString(R.string.schedule_message_mon),
            Calendar.TUESDAY to appString(R.string.schedule_message_tue),
            Calendar.WEDNESDAY to appString(R.string.schedule_message_wed),
            Calendar.THURSDAY to appString(R.string.schedule_message_thu),
            Calendar.FRIDAY to appString(R.string.schedule_message_fri),
            Calendar.SATURDAY to appString(R.string.schedule_message_sat)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        shape = RoundedCornerShape(WuppRadius.XLarge),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = colors.accentGreen,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (initialMessage != null) appString(R.string.schedule_message_edit_scheduled_message) else appString(R.string.schedule_message_schedule_message),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (chatTitle.isNotBlank()) {
                    Text(
                        text = appString(R.string.schedule_message_to, chatTitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                } else if (chatJid.isBlank()) {
                    OutlinedTextField(
                        value = targetRecipient,
                        onValueChange = { targetRecipient = it },
                        label = { Text(stringResource(R.string.ui_schedule_message_recipient_phone_number_or_jid)) },
                        placeholder = { Text("+1234567890") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accentGreen,
                            unfocusedBorderColor = colors.textSecondary.copy(alpha = 0.3f),
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                }

                // Message Text Field
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.ui_schedule_message_message_text)) },
                    placeholder = { Text(stringResource(R.string.ui_schedule_message_type_a_message_to_send)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentGreen,
                        unfocusedBorderColor = colors.textSecondary.copy(alpha = 0.3f),
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )

                // Date & Time Selectors
                Text(
                    text = stringResource(R.string.ui_schedule_message_date_time),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Date picker button
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    scheduledYear = y
                                    scheduledMonth = m
                                    scheduledDay = d
                                },
                                scheduledYear,
                                scheduledMonth,
                                scheduledDay
                            ).apply {
                                datePicker.minDate = System.currentTimeMillis() - 1000L
                            }.show()
                        },
                        modifier = Modifier.weight(1.3f),
                        shape = RoundedCornerShape(WuppRadius.Medium)
                    ) {
                        Icon(
                            Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.accentGreen
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = formattedDate,
                            fontSize = WuppTextSize.Label,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                    }

                    // Time picker button
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, min ->
                                    scheduledHour = h
                                    scheduledMinute = min
                                },
                                scheduledHour,
                                scheduledMinute,
                                is24Hour
                            ).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(WuppRadius.Medium)
                    ) {
                        Icon(
                            Icons.Rounded.AccessTime,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.accentGreen
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = formattedTime,
                            fontSize = WuppTextSize.Label,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }

                // Repeat Type
                Text(
                    text = stringResource(R.string.ui_schedule_message_repeat),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduledRepeatType.values().forEach { type ->
                        val selected = repeatType == type
                        FilterChip(
                            selected = selected,
                            onClick = { repeatType = type },
                            label = { Text(type.label, fontSize = WuppTextSize.Label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentGreen,
                                selectedLabelColor = colors.accentGreen.contrastingContentColor()
                            )
                        )
                    }
                }

                // Custom Days Selector if CUSTOM_DAYS
                if (repeatType == ScheduledRepeatType.CUSTOM_DAYS) {
                    Text(
                        text = stringResource(R.string.ui_schedule_message_repeat_on_days),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        daysOfWeek.forEach { (calDay, label) ->
                            val isDaySelected = selectedDays.contains(calDay)
                            FilterChip(
                                selected = isDaySelected,
                                onClick = {
                                    selectedDays = if (isDaySelected) {
                                        selectedDays - calDay
                                    } else {
                                        selectedDays + calDay
                                    }
                                },
                                label = { Text(label, fontSize = WuppTextSize.Caption) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentGreen,
                                    selectedLabelColor = colors.accentGreen.contrastingContentColor()
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (text.isBlank()) return@TextButton
                    val cleanRecipient = targetRecipient.trim()
                    val resolvedJid = if (cleanRecipient.contains("@")) {
                        cleanRecipient
                    } else {
                        val digits = cleanRecipient.filter { it.isDigit() }
                        if (digits.isNotBlank()) "$digits@s.whatsapp.net" else ""
                    }
                    if (resolvedJid.isBlank()) return@TextButton

                    val finalCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, scheduledYear)
                        set(Calendar.MONTH, scheduledMonth)
                        set(Calendar.DAY_OF_MONTH, scheduledDay)
                        set(Calendar.HOUR_OF_DAY, scheduledHour)
                        set(Calendar.MINUTE, scheduledMinute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val scheduledMs = finalCal.timeInMillis
                    val item = (initialMessage ?: ScheduledMessage(
                        chatJid = resolvedJid,
                        chatTitle = if (chatTitle.isNotBlank()) chatTitle else resolvedJid.substringBefore("@"),
                        text = text.trim(),
                        scheduledEpochMs = scheduledMs
                    )).copy(
                        chatJid = resolvedJid,
                        chatTitle = if (chatTitle.isNotBlank()) chatTitle else resolvedJid.substringBefore("@"),
                        text = text.trim(),
                        scheduledEpochMs = scheduledMs,
                        repeatType = repeatType,
                        customDaysOfWeek = if (repeatType == ScheduledRepeatType.CUSTOM_DAYS) selectedDays.toList() else emptyList(),
                        status = com.wa.beastclient.domain.scheduling.ScheduledStatus.PENDING,
                        failureReason = null
                    )
                    onSave(item)
                    onDismiss()
                },
                enabled = text.isNotBlank() && targetRecipient.isNotBlank() && (repeatType != ScheduledRepeatType.CUSTOM_DAYS || selectedDays.isNotEmpty())
            ) {
                Text(
                    text = if (initialMessage != null) appString(R.string.schedule_message_update) else appString(R.string.ui_scheduled_messages_schedule),
                    color = colors.accentGreen,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
            }
        }
    )
}
