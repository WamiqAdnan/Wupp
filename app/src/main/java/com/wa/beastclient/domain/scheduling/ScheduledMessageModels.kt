package com.wa.beastclient.domain.scheduling

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ScheduledRepeatType(@androidx.annotation.StringRes val labelRes: Int) {
    ONCE(R.string.scheduled_repeat_type_once_label),
    DAILY(R.string.scheduled_repeat_type_daily_label),
    WEEKLY(R.string.scheduled_repeat_type_weekly_label),
    CUSTOM_DAYS(R.string.scheduled_repeat_type_custom_days_label);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromStorageKey(key: String?): ScheduledRepeatType = when (key?.uppercase(Locale.US)) {
            "DAILY" -> DAILY
            "WEEKLY" -> WEEKLY
            "CUSTOM_DAYS" -> CUSTOM_DAYS
            else -> ONCE
        }
    }
}

enum class ScheduledStatus(@androidx.annotation.StringRes val labelRes: Int) {
    PENDING(R.string.scheduled_messages_scheduled),
    SENT(R.string.message_info_sent),
    FAILED(R.string.scheduled_messages_failed),
    PAUSED(R.string.scheduled_messages_paused);

    val label: String get() = appString(labelRes)

    companion object {
        fun fromStorageKey(key: String?): ScheduledStatus = when (key?.uppercase(Locale.US)) {
            "SENT" -> SENT
            "FAILED" -> FAILED
            "PAUSED" -> PAUSED
            else -> PENDING
        }
    }
}

data class ScheduledMessage(
    val id: String = UUID.randomUUID().toString(),
    val chatJid: String,
    val chatTitle: String = "",
    val text: String,
    val scheduledEpochMs: Long,
    val repeatType: ScheduledRepeatType = ScheduledRepeatType.ONCE,
    val customDaysOfWeek: List<Int> = emptyList(), // Calendar.SUNDAY(1) .. Calendar.SATURDAY(7)
    val status: ScheduledStatus = ScheduledStatus.PENDING,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastTriggeredAtMs: Long = 0L,
    val failureReason: String? = null,
    /** People @mentioned in [text], comma-separated JIDs (#707). */
    val mentionsCsv: String = "",
    /** Mention everyone in the group when it's sent (#707). */
    val mentionEveryone: Boolean = false,
    /**
     * Part A4.5: the WhatsApp id the current send goes out under, saved before it is sent. If the
     * app dies mid-send, the next run finds that message already queued and doesn't send a
     * second copy. Blank between sends.
     */
    val pendingMessageId: String = ""
)

/** `@all` or `@everyone` typed as its own word. */
private val EVERYONE_MENTION = Regex("(?<![\\w@])@(all|everyone)(?!\\w)", RegexOption.IGNORE_CASE)

internal fun textMentionsEveryone(text: String): Boolean = EVERYONE_MENTION.containsMatchIn(text)

/**
 * Carries @mentions into a scheduled message (#707): [wireText] is the text with picked names
 * already turned into `@number`, [pickedMentionsCsv] the JIDs picked in the composer. Mentions the
 * message already had are kept while their `@number` is still in the text. In a group, `@all` / `@everyone` (or the composer's Everyone
 * pick) mentions everyone when it's sent.
 */
internal fun ScheduledMessage.withMentions(
    wireText: String,
    pickedMentionsCsv: String = "",
    everyoneFromComposer: Boolean = false
): ScheduledMessage {
    val isGroup = chatJid.trim().endsWith("@g.us", ignoreCase = true)
    val merged = (mentionsCsv.split(',') + pickedMentionsCsv.split(','))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        // An edit that removed someone's @ stops mentioning them.
        .filter { jid -> wireText.contains("@" + jid.substringBefore("@").substringBefore(":")) }
        .joinToString(",")
    return copy(
        text = wireText,
        mentionsCsv = if (isGroup) merged else "",
        mentionEveryone = isGroup && (everyoneFromComposer || textMentionsEveryone(wireText))
    )
}

/**
 * Calculates the next trigger timestamp for a recurring scheduled message.
 * Returns null if the message is one-time or has no valid future recurrence.
 */
fun computeNextTriggerEpoch(
    baseEpochMs: Long,
    repeatType: ScheduledRepeatType,
    customDays: List<Int>,
    nowMs: Long = System.currentTimeMillis()
): Long? {
    if (repeatType == ScheduledRepeatType.ONCE) return null
    val cal = Calendar.getInstance().apply { timeInMillis = baseEpochMs }
    val targetHour = cal.get(Calendar.HOUR_OF_DAY)
    val targetMinute = cal.get(Calendar.MINUTE)
    val targetSecond = cal.get(Calendar.SECOND)

    val candidate = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, targetHour)
        set(Calendar.MINUTE, targetMinute)
        set(Calendar.SECOND, targetSecond)
        set(Calendar.MILLISECOND, 0)
    }

    return when (repeatType) {
        ScheduledRepeatType.DAILY -> {
            if (candidate.timeInMillis <= nowMs) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            candidate.timeInMillis
        }
        ScheduledRepeatType.WEEKLY -> {
            val baseDayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            candidate.set(Calendar.DAY_OF_WEEK, baseDayOfWeek)
            if (candidate.timeInMillis <= nowMs) {
                candidate.add(Calendar.WEEK_OF_YEAR, 1)
            }
            candidate.timeInMillis
        }
        ScheduledRepeatType.CUSTOM_DAYS -> {
            if (customDays.isEmpty()) return null
            val sortedDays = customDays.distinct()
            for (offset in 0..7) {
                val testCal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, targetHour)
                    set(Calendar.MINUTE, targetMinute)
                    set(Calendar.SECOND, targetSecond)
                    set(Calendar.MILLISECOND, 0)
                }
                if (testCal.timeInMillis > nowMs && testCal.get(Calendar.DAY_OF_WEEK) in sortedDays) {
                    return testCal.timeInMillis
                }
            }
            null
        }
        ScheduledRepeatType.ONCE -> null
    }
}

fun formatRecurrenceLabel(repeatType: ScheduledRepeatType, customDays: List<Int>): String = when (repeatType) {
    ScheduledRepeatType.ONCE -> appString(R.string.scheduled_repeat_type_once_label)
    ScheduledRepeatType.DAILY -> appString(R.string.scheduled_message_models_every_day)
    ScheduledRepeatType.WEEKLY -> appString(R.string.scheduled_message_models_every_week)
    ScheduledRepeatType.CUSTOM_DAYS -> {
        if (customDays.isEmpty()) appString(R.string.scheduled_repeat_type_custom_days_label)
        else {
            val dayNames = mapOf(
                Calendar.SUNDAY to appString(R.string.schedule_message_sun),
                Calendar.MONDAY to appString(R.string.schedule_message_mon),
                Calendar.TUESDAY to appString(R.string.schedule_message_tue),
                Calendar.WEDNESDAY to appString(R.string.schedule_message_wed),
                Calendar.THURSDAY to appString(R.string.schedule_message_thu),
                Calendar.FRIDAY to appString(R.string.schedule_message_fri),
                Calendar.SATURDAY to appString(R.string.schedule_message_sat)
            )
            val sorted = customDays.distinct().sorted()
            sorted.mapNotNull { dayNames[it] }.joinToString(", ")
        }
    }
}

fun formatScheduledDateTime(epochMs: Long, is24Hour: Boolean = false): String {
    if (epochMs <= 0L) return appString(R.string.scheduled_message_models_not_set)
    val pattern = if (is24Hour) "MMM d, yyyy · HH:mm" else "MMM d, yyyy · h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
}
