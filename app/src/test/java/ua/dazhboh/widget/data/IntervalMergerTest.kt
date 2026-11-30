package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.dazhboh.widget.data.logic.IntervalMerger
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import java.time.LocalDate
import java.time.LocalTime

class IntervalMergerTest {

    @Test
    fun testAllDayInterval() {
        val date = LocalDate.of(2026, 11, 20)
        val slots = mutableMapOf<LocalTime, PowerState>()
        for (i in 0 until 48) {
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            slots[LocalTime.of(h, m)] = PowerState.ON
        }
        val daySchedule = DaySchedule(date, slots)
        val intervals = IntervalMerger.mergeDaySchedule(daySchedule)

        assertEquals(1, intervals.size)
        val first = intervals.first()
        assertTrue(first.isAllDay)
        assertEquals("00:00–24:00", first.formatRange())
        assertEquals(PowerState.ON, first.state)
    }

    @Test
    fun testMultipleIntervalsAndEndOfDay() {
        val date = LocalDate.of(2026, 11, 20)
        val slots = mutableMapOf<LocalTime, PowerState>()
        // 00:00 to 06:00 ON (12 half-hours: 0 to 11)
        // 06:00 to 12:30 OFF (13 half-hours: 12 to 24)
        // 12:30 to 24:00 ON (23 half-hours: 25 to 47)
        for (i in 0 until 48) {
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val state = when {
                i < 12 -> PowerState.ON
                i < 25 -> PowerState.OFF
                else -> PowerState.ON
            }
            slots[LocalTime.of(h, m)] = state
        }
        val intervals = IntervalMerger.mergeDaySchedule(DaySchedule(date, slots))
        assertEquals(3, intervals.size)

        assertEquals("00:00–06:00", intervals[0].formatRange())
        assertEquals(PowerState.ON, intervals[0].state)

        assertEquals("06:00–12:30", intervals[1].formatRange())
        assertEquals(PowerState.OFF, intervals[1].state)

        assertEquals("12:30–00:00", intervals[2].formatRange())
        assertEquals(PowerState.ON, intervals[2].state)
    }
}
