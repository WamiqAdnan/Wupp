package com.wa.beastclient.ui.components

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/** The schedule sheet opens on a time you can actually send at. */
class QuickScheduleStartTimeTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(hour: Int, minute: Int, second: Int = 0): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 15, hour, minute, second)
        }.timeInMillis

    @Test
    fun opensOnTheNextFullHour() {
        assertEquals(at(18, 0), quickScheduleStartMs(at(17, 20), utc))
    }

    @Test
    fun skipsAnHourThatIsOnlySecondsAway() {
        assertEquals(at(19, 0), quickScheduleStartMs(at(17, 59, 35), utc))
        assertEquals(at(19, 0), quickScheduleStartMs(at(17, 56), utc))
    }

    @Test
    fun rollsOverMidnight() {
        val next = quickScheduleStartMs(at(23, 58), utc)
        val cal = Calendar.getInstance(utc).apply { timeInMillis = next }
        assertEquals(16, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(1, cal.get(Calendar.HOUR_OF_DAY))
    }
}
