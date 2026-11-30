package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.dazhboh.widget.data.logic.ChangeDetector
import ua.dazhboh.widget.data.logic.ReminderPlanner
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class ReminderPlannerTest {

    private fun buildDay(date: LocalDate, offHours: List<IntRange>): DaySchedule {
        val slots = mutableMapOf<LocalTime, PowerState>()
        for (i in 0 until 48) {
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val isOff = offHours.any { range -> i in range }
            slots[LocalTime.of(h, m)] = if (isOff) PowerState.OFF else PowerState.ON
        }
        return DaySchedule(date, slots)
    }

    @Test
    fun testSchedulesPreOutageReminder15MinAhead() {
        val today = LocalDate.of(2026, 11, 20)
        // OFF: 12:30 (slot 25) .. 16:30 (slot 32 inclusive -> ends 16:30)
        val bundle = ScheduleBundle(buildDay(today, listOf(25..32)), null, isEmergency = false)
        val now = ZonedDateTime.of(2026, 11, 20, 11, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val planned = ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15)
        assertNotNull(planned)
        assertTrue(planned!!.isPowerOff)
        assertEquals(
            ZonedDateTime.of(2026, 11, 20, 12, 15, 0, 0, TimeUtils.KYIV_ZONE).toInstant(),
            planned.triggerInstant
        )
        assertEquals("16:30", planned.untilTime)
    }

    @Test
    fun testSchedulesPrePowerOnReminder15MinAhead() {
        val today = LocalDate.of(2026, 11, 20)
        // OFF: 12:30..16:30, then ON: 16:30..00:00
        val bundle = ScheduleBundle(buildDay(today, listOf(25..32)), null, isEmergency = false)
        val now = ZonedDateTime.of(2026, 11, 20, 14, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val planned = ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15)
        assertNotNull(planned)
        assertFalse(planned!!.isPowerOff)
        assertEquals(
            ZonedDateTime.of(2026, 11, 20, 16, 15, 0, 0, TimeUtils.KYIV_ZONE).toInstant(),
            planned.triggerInstant
        )
        assertEquals("00:00", planned.untilTime)
    }

    @Test
    fun testSchedulesReminderEvenDuringEmergencyWithReferenceSchedule() {
        val today = LocalDate.of(2026, 11, 20)
        val bundle = ScheduleBundle(buildDay(today, listOf(25..32)), null, isEmergency = true)
        val now = ZonedDateTime.of(2026, 11, 20, 11, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val planned = ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15)
        assertNotNull(planned)
        assertTrue(planned!!.isPowerOff)
        assertEquals(
            ZonedDateTime.of(2026, 11, 20, 12, 15, 0, 0, TimeUtils.KYIV_ZONE).toInstant(),
            planned.triggerInstant
        )
    }

    @Test
    fun testSkipsMidnightWhenPowerStateDoesNotChangeAcrossMidnight() {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)
        // Today: 16:30..00:00 ON. Tomorrow: 00:00..02:00 ON, 02:00..06:00 OFF (slots 4..11)
        val bundle = ScheduleBundle(
            today = buildDay(today, listOf(25..32)),
            tomorrow = buildDay(tomorrow, listOf(4..11))
        )
        val now = ZonedDateTime.of(2026, 11, 20, 23, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val planned = ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15)
        assertNotNull(planned)
        assertTrue(planned!!.isPowerOff)
        // Must skip 00:00 (ON -> ON) and fire at 01:45 for 02:00 OFF
        assertEquals(
            ZonedDateTime.of(2026, 11, 21, 1, 45, 0, 0, TimeUtils.KYIV_ZONE).toInstant(),
            planned.triggerInstant
        )
        assertEquals("06:00", planned.untilTime)
    }

    @Test
    fun testSkipsPastLeadWindowToNextTransition() {
        val today = LocalDate.of(2026, 11, 20)
        // OFF 12:30..16:30; now is 12:20 so 12:15 trigger already passed -> next is 16:15 (ON)
        val bundle = ScheduleBundle(buildDay(today, listOf(25..32)), null)
        val now = ZonedDateTime.of(2026, 11, 20, 12, 20, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val planned = ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15)
        assertNotNull(planned)
        assertFalse(planned!!.isPowerOff)
        assertEquals(
            ZonedDateTime.of(2026, 11, 20, 16, 15, 0, 0, TimeUtils.KYIV_ZONE).toInstant(),
            planned.triggerInstant
        )
    }

    @Test
    fun testReturnsNullWhenNoFutureStateChange() {
        val today = LocalDate.of(2026, 11, 20)
        val bundle = ScheduleBundle(buildDay(today, emptyList()), null)
        val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        assertNull(ReminderPlanner.findNextReminder(bundle, now, reminderMinutes = 15))
    }

    @Test
    fun testPerDayHashDetectsTomorrowAppearanceAndChanges() {
        val tomorrow = LocalDate.of(2026, 11, 21)
        val emptyHash = ChangeDetector.computeDayHash(null)
        val day1Hash = ChangeDetector.computeDayHash(buildDay(tomorrow, listOf(4..11)))
        val day2Hash = ChangeDetector.computeDayHash(buildDay(tomorrow, listOf(6..13)))

        assertEquals("", emptyHash)
        assertNotEquals(emptyHash, day1Hash)
        assertNotEquals(day1Hash, day2Hash)
    }
}
