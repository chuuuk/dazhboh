package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ua.dazhboh.widget.data.logic.ChangeDetector
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import java.time.LocalDate
import java.time.LocalTime

class ChangeDetectorTest {

    @Test
    fun testDeterministicHash() {
        val date = LocalDate.of(2026, 11, 20)
        val slots1 = mapOf(LocalTime.of(0, 0) to PowerState.ON, LocalTime.of(0, 30) to PowerState.OFF)
        val bundle1 = ScheduleBundle(DaySchedule(date, slots1), null, isEmergency = false)

        val slots2 = mapOf(LocalTime.of(0, 0) to PowerState.ON, LocalTime.of(0, 30) to PowerState.OFF)
        val bundle2 = ScheduleBundle(DaySchedule(date, slots2), null, isEmergency = false)

        assertEquals(ChangeDetector.computeHash(bundle1), ChangeDetector.computeHash(bundle2))
    }

    @Test
    fun testHashChangesOnSlotChange() {
        val date = LocalDate.of(2026, 11, 20)
        val slots1 = mapOf(LocalTime.of(0, 0) to PowerState.ON, LocalTime.of(0, 30) to PowerState.OFF)
        val bundle1 = ScheduleBundle(DaySchedule(date, slots1), null, isEmergency = false)

        val slots2 = mapOf(LocalTime.of(0, 0) to PowerState.ON, LocalTime.of(0, 30) to PowerState.ON)
        val bundle2 = ScheduleBundle(DaySchedule(date, slots2), null, isEmergency = false)

        assertNotEquals(ChangeDetector.computeHash(bundle1), ChangeDetector.computeHash(bundle2))
    }

    @Test
    fun testHashChangesOnEmergencyChange() {
        val date = LocalDate.of(2026, 11, 20)
        val slots = mapOf(LocalTime.of(0, 0) to PowerState.ON)
        val bundle1 = ScheduleBundle(DaySchedule(date, slots), null, isEmergency = false)
        val bundle2 = ScheduleBundle(DaySchedule(date, slots), null, isEmergency = true)

        assertNotEquals(ChangeDetector.computeHash(bundle1), ChangeDetector.computeHash(bundle2))
    }
}
