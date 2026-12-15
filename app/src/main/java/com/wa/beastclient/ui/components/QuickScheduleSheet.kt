package com.wa.beastclient.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import kotlinx.coroutines.delay
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val QUICK_SCHEDULE_DAYS = 365
private const val WHEEL_VISIBLE_ROWS = 5
private const val WHEEL_LOOPS = 2_000
private val WHEEL_ROW_HEIGHT = 44.dp

/**
 * Long-press Send: pick a day and time on wheels and schedule what's typed. Repeats and other
 * recipients stay in the full schedule dialog in the attach menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickScheduleSheet(
    colors: WaColors,
    onDismiss: () -> Unit,
    onSchedule: (epochMs: Long) -> Unit
) {
    val context = LocalContext.current
    val is24Hour = remember { DateFormat.is24HourFormat(context) }
    val locale = remember { Locale.getDefault() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Start on the next full hour, or the one after when that's only a few minutes away.
    val start = remember {
        Calendar.getInstance().apply { timeInMillis = quickScheduleStartMs(timeInMillis, timeZone) }
    }
    val today = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
    }
    val startDayOffset = remember {
        val s = (start.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        }
        ((s.timeInMillis - today.timeInMillis) / 86_400_000L).toInt().coerceIn(0, QUICK_SCHEDULE_DAYS - 1)
    }

    var dayOffset by remember { mutableIntStateOf(startDayOffset) }
    var hour24 by remember { mutableIntStateOf(start.get(Calendar.HOUR_OF_DAY)) }
    var minute by remember { mutableIntStateOf(start.get(Calendar.MINUTE)) }

    // Keeps the past check fresh if the sheet stays open across a minute.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }

    val dayLabelFormat = remember {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    val timeFormat = remember {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm"), locale)
    }
    val todayLabel = stringResource(R.string.quick_schedule_today)
    fun dayLabel(offset: Int): String =
        if (offset == 0) todayLabel
        else dayLabelFormat.format((today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }.time)

    val chosen = (today.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, hour24)
        set(Calendar.MINUTE, minute)
    }
    val chosenMs = chosen.timeInMillis
    val inFuture = chosenMs > now + 30_000L
    val timeText = timeFormat.format(chosen.time)
    val buttonText = when {
        !inFuture -> stringResource(R.string.quick_schedule_pick_future)
        dayOffset == 0 -> stringResource(R.string.quick_schedule_send_today, timeText)
        else -> stringResource(R.string.quick_schedule_send_on, dayLabel(dayOffset), timeText)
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
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.quick_schedule_title),
                color = colors.textPrimary,
                fontSize = WuppTextSize.TitleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ROW_HEIGHT * WHEEL_VISIBLE_ROWS),
                contentAlignment = Alignment.Center
            ) {
                // The band behind the picked row.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(WHEEL_ROW_HEIGHT)
                        .background(colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(WuppRadius.Large))
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Wheel(
                        count = QUICK_SCHEDULE_DAYS,
                        initialIndex = startDayOffset,
                        looping = false,
                        colors = colors,
                        modifier = Modifier.weight(1.7f),
                        label = ::dayLabel,
                        onSelected = { dayOffset = it }
                    )
                    if (is24Hour) {
                        Wheel(
                            count = 24,
                            initialIndex = hour24,
                            looping = true,
                            colors = colors,
                            modifier = Modifier.weight(1f),
                            label = { String.format(locale, "%02d", it) },
                            onSelected = { hour24 = it }
                        )
                    } else {
                        // 12-hour wheel: index 0..11 shows 12, 1..11.
                        Wheel(
                            count = 12,
                            initialIndex = hour24 % 12,
                            looping = true,
                            colors = colors,
                            modifier = Modifier.weight(1f),
                            label = { String.format(locale, "%d", if (it == 0) 12 else it) },
                            onSelected = { h12 -> hour24 = h12 + if (hour24 >= 12) 12 else 0 }
                        )
                    }
                    Wheel(
                        count = 60,
                        initialIndex = minute,
                        looping = true,
                        colors = colors,
                        modifier = Modifier.weight(1f),
                        label = { String.format(locale, "%02d", it) },
                        onSelected = { minute = it }
                    )
                    if (!is24Hour) {
                        val amPm = remember { DateFormatSymbols.getInstance(locale).amPmStrings }
                        Wheel(
                            count = 2,
                            initialIndex = if (hour24 >= 12) 1 else 0,
                            looping = false,
                            colors = colors,
                            modifier = Modifier.weight(1f),
                            label = { amPm[it] },
                            onSelected = { pm -> hour24 = hour24 % 12 + if (pm == 1) 12 else 0 }
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { onSchedule(chosenMs) },
                enabled = inFuture,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brightGreen,
                    contentColor = colors.brightGreen.contrastingContentColor(),
                    disabledContainerColor = colors.textPrimary.copy(alpha = 0.10f),
                    disabledContentColor = colors.textSecondary
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .heightIn(min = 40.dp)
            ) {
                Text(
                    text = buttonText,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** One scroll wheel. Snaps to a row; the row in the middle is the picked one. */
@Composable
private fun Wheel(
    count: Int,
    initialIndex: Int,
    looping: Boolean,
    colors: WaColors,
    modifier: Modifier = Modifier,
    rowHeight: Dp = WHEEL_ROW_HEIGHT,
    label: (Int) -> String,
    onSelected: (Int) -> Unit
) {
    val total = if (looping) count * WHEEL_LOOPS else count
    val firstIndex = if (looping) (WHEEL_LOOPS / 2) * count + initialIndex else initialIndex
    val listState: LazyListState = rememberLazyListState(initialFirstVisibleItemIndex = firstIndex)
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val haptics = LocalHapticFeedback.current

    // contentPadding of two rows above and below puts item i in the middle when it's first visible.
    val centerIndex by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex + (listState.firstVisibleItemScrollOffset / rowPx).roundToInt()
        }
    }
    LaunchedEffect(listState) {
        var last = -1
        snapshotFlow { centerIndex }.collect { idx ->
            val value = (idx.coerceIn(0, total - 1)) % count
            if (last != -1 && value != last) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            last = value
            onSelected(value)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(listState),
        contentPadding = PaddingValues(vertical = rowHeight * (WHEEL_VISIBLE_ROWS / 2)),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(rowHeight * WHEEL_VISIBLE_ROWS)
    ) {
        items(total) { i ->
            val distance = abs(i - centerIndex)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .alpha(
                        when (distance) {
                            0 -> 1f
                            1 -> 0.6f
                            else -> 0.3f
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(i % count),
                    color = if (distance == 0) colors.textPrimary else colors.textSecondary,
                    fontSize = WuppTextSize.Title,
                    fontWeight = if (distance == 0) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Below this, the next full hour is too close to pick; the sheet starts an hour later. */
internal const val QUICK_SCHEDULE_MIN_LEAD_MS = 5L * 60_000L

/**
 * The time the wheels start on: the next full hour, or the one after it when the next one is
 * less than [QUICK_SCHEDULE_MIN_LEAD_MS] away (at 17:59 the sheet used to open on 18:00 and show
 * "pick a future time" instead of Send).
 */
internal fun quickScheduleStartMs(nowMs: Long, zone: java.util.TimeZone): Long {
    val cal = Calendar.getInstance(zone).apply {
        timeInMillis = nowMs
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.HOUR_OF_DAY, 1)
    }
    if (cal.timeInMillis - nowMs < QUICK_SCHEDULE_MIN_LEAD_MS) cal.add(Calendar.HOUR_OF_DAY, 1)
    return cal.timeInMillis
}
