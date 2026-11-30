package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import java.time.LocalDate
import java.time.LocalTime

class DstAndRolloverTest {

    @Test
    fun testDstTransitions() {
        // In 2026, European/Kyiv DST change:
        // Spring: Sunday 29 March 2026 (23 hours = 1380 min)
        // Autumn: Sunday 25 October 2026 (25 hours = 1500 min)
        val springDst = LocalDate.of(2026, 3, 29)
        val autumnDst = LocalDate.of(2026, 10, 25)
        val normalDay = LocalDate.of(2026, 11, 20)

        assertEquals(1380L, TimeUtils.dayDurationMinutes(springDst))
        assertEquals(1500L, TimeUtils.dayDurationMinutes(autumnDst))
        assertEquals(1440L, TimeUtils.dayDurationMinutes(normalDay))
    }

    @Test
    fun testDateKeyedCacheRollover() {
        val yesterday = LocalDate.of(2026, 11, 19)
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)

        val schedYesterday = DaySchedule(yesterday, mapOf(LocalTime.of(0, 0) to PowerState.ON))
        val schedToday = DaySchedule(today, mapOf(LocalTime.of(0, 0) to PowerState.OFF))

        // Bundle stored yesterday had today as 'tomorrow'
        val cachedFromYesterday = ScheduleBundle(today = schedYesterday, tomorrow = schedToday)

        // Function that rolls over cache after midnight
        fun rolloverCache(bundle: ScheduleBundle, currentDate: LocalDate): ScheduleBundle {
            val validToday = if (bundle.today?.date == currentDate) {
                bundle.today
            } else if (bundle.tomorrow?.date == currentDate) {
                bundle.tomorrow
            } else {
                null
            }

            val validTomorrow = if (bundle.tomorrow?.date == currentDate.plusDays(1)) {
                bundle.tomorrow
            } else {
                null
            }

            return ScheduleBundle(
                today = validToday,
                tomorrow = validTomorrow,
                lastUpdated = bundle.lastUpdated,
                isEmergency = bundle.isEmergency
            )
        }

        val rolledOver = rolloverCache(cachedFromYesterday, today)
        assertNotNull(rolledOver.today)
        assertEquals(today, rolledOver.today?.date)
        assertEquals(PowerState.OFF, rolledOver.today?.slots?.get(LocalTime.of(0, 0)))
        assertNull("Tomorrow is not yet published in rolled over bundle", rolledOver.tomorrow)
    }
}
