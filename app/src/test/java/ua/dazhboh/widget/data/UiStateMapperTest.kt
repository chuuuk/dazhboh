package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.logic.UiStateMapper
import ua.dazhboh.widget.data.logic.UiStrings
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.Palettes
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.State
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

class UiStateMapperTest {

    private fun createDay(date: LocalDate, intervals: List<Pair<IntRange, PowerState>>): DaySchedule {
        val slots = mutableMapOf<LocalTime, PowerState>()
        for (i in 0 until 48) {
            val h = i / 2
            val m = if (i % 2 == 0) 0 else 30
            val matching = intervals.firstOrNull { i in it.first }?.second ?: PowerState.ON
            slots[LocalTime.of(h, m)] = matching
        }
        return DaySchedule(date, slots)
    }

    @Test
    fun testEndOfDaySameStateTomorrow() {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)

        // Today: 00:00-23:30 OFF, 23:30-00:00 ON (slot 47 is ON)
        val todaySched = createDay(today, listOf(0..46 to PowerState.OFF, 47..47 to PowerState.ON))
        // Tomorrow: all-day ON (0..47 ON)
        val tomorrowSched = createDay(tomorrow, listOf(0..47 to PowerState.ON))

        val bundle = ScheduleBundle(todaySched, tomorrowSched)
        val now = ZonedDateTime.of(2026, 11, 20, 23, 54, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val uiState = UiStateMapper.mapToUiState(bundle, emergency = false, now = now)

        assertEquals(State.ON, uiState.kind)
        assertEquals(Palettes.ON, uiState.palette)
        assertEquals("23:30–00:00", uiState.current?.formatRange())
        assertTrue(uiState.next is NextInfo.Interval)
        val next = uiState.next as NextInfo.Interval
        assertEquals("00:00–24:00", next.formatRange())
        assertEquals(PowerState.ON, next.state)

        assertNotNull(uiState.countdown)
        assertEquals("до кінця доби", uiState.countdown?.label)
        assertEquals("6 хв", uiState.countdown?.formatTime())
        // 24 minutes elapsed out of 30: 24/30 = 0.8f
        assertEquals(0.8f, uiState.progress, 0.05f)
    }

    @Test
    fun testTomorrowNotPublished() {
        val today = LocalDate.of(2026, 11, 20)
        // Today: 00:00-16:30 OFF (slots 0..32), 16:30-00:00 ON (slots 33..47)
        val todaySched = createDay(today, listOf(0..32 to PowerState.OFF, 33..47 to PowerState.ON))
        val bundle = ScheduleBundle(todaySched, tomorrow = null)

        val now = ZonedDateTime.of(2026, 11, 20, 18, 10, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val uiState = UiStateMapper.mapToUiState(bundle, emergency = false, now = now)

        assertEquals(State.ON, uiState.kind)
        assertEquals("16:30–00:00", uiState.current?.formatRange())
        assertTrue(uiState.next is NextInfo.NotPublished)

        assertNotNull(uiState.countdown)
        assertEquals("до кінця доби", uiState.countdown?.label)
        assertEquals("5 год 50 хв", uiState.countdown?.formatTime())
        // 16:30 to 18:10 is 100 minutes out of 450 minutes (16:30 to 24:00 is 7.5h = 450m)
        // 100 / 450 = ~0.222f
        assertEquals(0.22f, uiState.progress, 0.03f)
    }

    @Test
    fun testCountdownRoundingAndHoursFormatting() {
        val today = LocalDate.of(2026, 11, 20)
        // 00:00-12:30 ON (slots 0..24), 12:30-16:30 OFF (slots 25..32), 16:30-00:00 ON
        val todaySched = createDay(today, listOf(0..24 to PowerState.ON, 25..32 to PowerState.OFF, 33..47 to PowerState.ON))
        val bundle = ScheduleBundle(todaySched, null)

        // Case 1: now at 10:30, current is ON until 12:30 (exactly 2h left) -> "2 год 0 хв", "до вимкнення"
        val now1 = ZonedDateTime.of(2026, 11, 20, 10, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val ui1 = UiStateMapper.mapToUiState(bundle, emergency = false, now = now1)
        assertEquals("до вимкнення", ui1.countdown?.label)
        assertEquals("2 год 0 хв", ui1.countdown?.formatTime())

        // Case 2: now at 15:43:30, current is OFF until 16:30 (46 min left when rounded UP) -> "46 хв", "до увімкнення"
        val now2 = ZonedDateTime.of(2026, 11, 20, 15, 43, 30, 0, TimeUtils.KYIV_ZONE).toInstant()
        val ui2 = UiStateMapper.mapToUiState(bundle, emergency = false, now = now2)
        assertEquals(State.OFF, ui2.kind)
        assertEquals("до увімкнення", ui2.countdown?.label)
        assertEquals("47 хв", ui2.countdown?.formatTime())
    }

    @Test
    fun testProgressBoundaries() {
        val today = LocalDate.of(2026, 11, 20)
        val todaySched = createDay(today, listOf(0..23 to PowerState.ON, 24..47 to PowerState.OFF))
        val bundle = ScheduleBundle(todaySched, null)

        // At exact start of interval (00:00)
        val startNow = ZonedDateTime.of(2026, 11, 20, 0, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val uiStart = UiStateMapper.mapToUiState(bundle, emergency = false, now = startNow)
        assertEquals(0f, uiStart.progress, 0.001f)

        // At 11:59:59 (almost end)
        val endNow = ZonedDateTime.of(2026, 11, 20, 11, 59, 59, 0, TimeUtils.KYIV_ZONE).toInstant()
        val uiEnd = UiStateMapper.mapToUiState(bundle, emergency = false, now = endNow)
        assertTrue(uiEnd.progress > 0.99f)
    }

    @Test
    fun testEmergencyOverride() {
        val today = LocalDate.of(2026, 11, 20)
        val todaySched = createDay(today, listOf(0..47 to PowerState.ON))
        val bundle = ScheduleBundle(todaySched, null, isEmergency = true)

        val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val uiState = UiStateMapper.mapToUiState(bundle, emergency = true, now = now)

        assertEquals(State.EMERGENCY, uiState.kind)
        assertEquals(Palettes.EMERGENCY, uiState.palette)
        assertNull("In emergency countdown must be null", uiState.countdown)
    }

    @Test
    fun testNotConfiguredAndNoData() {
        val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val notConfigured = UiStateMapper.mapToUiState(null, emergency = false, now = now, isConfigured = false)
        assertEquals(State.NOT_CONFIGURED, notConfigured.kind)

        val noData = UiStateMapper.mapToUiState(null, emergency = false, now = now, isConfigured = true)
        assertEquals(State.NO_DATA, noData.kind)
    }

    @Test
    fun testStripPillsPastFadedFutureSaturated() {
        val today = LocalDate.of(2026, 11, 20)
        // 00:00-06:00 OFF, 06:00-12:30 ON, 12:30-18:00 OFF, 18:00-24:00 ON
        val todaySched = createDay(
            today,
            listOf(0..11 to PowerState.OFF, 12..24 to PowerState.ON, 25..35 to PowerState.OFF, 36..47 to PowerState.ON)
        )
        val bundle = ScheduleBundle(todaySched, null)

        val now = ZonedDateTime.of(2026, 11, 20, 10, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val uiState = UiStateMapper.mapToUiState(bundle, emergency = false, now = now)

        assertEquals(4, uiState.dayStrip.size)
        // First interval (00:00-06:00) is in past -> isPast = true
        assertTrue(uiState.dayStrip[0].isPast)
        assertFalse(uiState.dayStrip[0].isCurrent)

        // Second interval (06:00-12:30) contains 10:30 -> isCurrent = true, isPast = false
        assertFalse(uiState.dayStrip[1].isPast)
        assertTrue(uiState.dayStrip[1].isCurrent)

        // Third and fourth intervals are future -> isPast = false, isCurrent = false
        assertFalse(uiState.dayStrip[2].isPast)
        assertFalse(uiState.dayStrip[2].isCurrent)
        assertFalse(uiState.dayStrip[3].isPast)
        assertFalse(uiState.dayStrip[3].isCurrent)

        // Marker label
        assertEquals("10:30", uiState.markerTimeLabel)
    }

    @Test
    fun testTomorrowTimelineSegmentsPopulatedWhenFormed() {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)

        val todaySched = createDay(today, listOf(0..47 to PowerState.ON))
        // Tomorrow: 00:00-01:30 OFF (0..2), 01:30-08:00 ON (3..15), 08:00-15:30 OFF (16..30), 15:30-24:00 ON (31..47)
        val tomorrowSched = createDay(
            tomorrow,
            listOf(
                0..2 to PowerState.OFF,
                3..15 to PowerState.ON,
                16..30 to PowerState.OFF,
                31..47 to PowerState.ON
            )
        )
        val bundle = ScheduleBundle(todaySched, tomorrowSched)
        val now = ZonedDateTime.of(2026, 11, 20, 19, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val uiState = UiStateMapper.mapToUiState(bundle, emergency = false, now = now)

        assertEquals(4, uiState.tomorrowTimelineSegments.size)
        assertEquals(0, uiState.tomorrowTimelineSegments.first().startMinute)
        assertEquals(1440, uiState.tomorrowTimelineSegments.last().endMinute)
        assertEquals(PowerState.OFF, uiState.tomorrowTimelineSegments[0].state)
        assertEquals("00:00–01:30", uiState.tomorrowTimelineSegments[0].formattedRange)
        assertEquals(PowerState.ON, uiState.tomorrowTimelineSegments[1].state)
        assertEquals("01:30–08:00", uiState.tomorrowTimelineSegments[1].formattedRange)
        assertEquals(PowerState.OFF, uiState.tomorrowTimelineSegments[2].state)
        assertEquals("08:00–15:30", uiState.tomorrowTimelineSegments[2].formattedRange)
        assertEquals(PowerState.ON, uiState.tomorrowTimelineSegments[3].state)
        assertEquals("15:30–00:00", uiState.tomorrowTimelineSegments[3].formattedRange)
        assertTrue(uiState.tomorrowTimelineSegments.all { !it.isPast && !it.isCurrent })
    }

    @Test
    fun testTomorrowTimelineSegmentsAllDayOnSingleGreenSegment() {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)

        val todaySched = createDay(today, listOf(0..11 to PowerState.OFF, 12..47 to PowerState.ON))
        val tomorrowSched = createDay(tomorrow, listOf(0..47 to PowerState.ON))
        val bundle = ScheduleBundle(todaySched, tomorrowSched)
        val now = ZonedDateTime.of(2026, 11, 20, 14, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val uiState = UiStateMapper.mapToUiState(bundle, emergency = false, now = now)

        assertEquals(1, uiState.tomorrowTimelineSegments.size)
        val seg = uiState.tomorrowTimelineSegments.single()
        assertEquals(0, seg.startMinute)
        assertEquals(1440, seg.endMinute)
        assertEquals(PowerState.ON, seg.state)
        assertEquals("00:00–24:00", seg.formattedRange)
        assertFalse(seg.isPast)
        assertFalse(seg.isCurrent)
    }

    @Test
    fun testTomorrowTimelineSegmentsEmptyWhenUnformedOrAfterMidnightRollover() {
        val yesterday = LocalDate.of(2026, 11, 20)
        val today = LocalDate.of(2026, 11, 21)

        // Case 1: Tomorrow is null (unformed)
        val unformedBundle = ScheduleBundle(createDay(yesterday, listOf(0..47 to PowerState.ON)), tomorrow = null)
        val beforeMidnight = ZonedDateTime.of(2026, 11, 20, 22, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val unformedState = UiStateMapper.mapToUiState(unformedBundle, emergency = false, now = beforeMidnight)
        assertTrue(unformedState.tomorrowTimelineSegments.isEmpty())

        // Case 2: Tomorrow has only UNKNOWN slots (not officially formed)
        val unknownTomorrow = createDay(today, listOf(0..47 to PowerState.UNKNOWN))
        val unknownBundle = ScheduleBundle(createDay(yesterday, listOf(0..47 to PowerState.ON)), tomorrow = unknownTomorrow)
        val unknownState = UiStateMapper.mapToUiState(unknownBundle, emergency = false, now = beforeMidnight)
        assertTrue(unknownState.tomorrowTimelineSegments.isEmpty())

        // Case 3: After midnight rollover, yesterday's tomorrow becomes today and new tomorrow isn't formed
        val preRolloverBundle = ScheduleBundle(
            today = createDay(yesterday, listOf(0..47 to PowerState.ON)),
            tomorrow = createDay(today, listOf(0..15 to PowerState.OFF, 16..47 to PowerState.ON))
        )
        val afterMidnight = ZonedDateTime.of(2026, 11, 21, 0, 5, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val rolledOverState = UiStateMapper.mapToUiState(preRolloverBundle, emergency = false, now = afterMidnight)
        assertEquals(State.OFF, rolledOverState.kind)
        assertEquals(2, rolledOverState.dayStrip.size)
        assertTrue(rolledOverState.tomorrowTimelineSegments.isEmpty())
        assertEquals("", rolledOverState.tomorrowLine)
    }

    @Test
    fun testDailyOutageDurationCounterFormattingAndVisibility() {
        val today = LocalDate.of(2026, 11, 20)
        val now = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        // Whole hours: 13h OFF (26 half-hour slots: 0..11 = 6h, 18..31 = 7h)
        val sched13h = createDay(today, listOf(0..11 to PowerState.OFF, 18..31 to PowerState.OFF))
        val uk13 = UiStateMapper.mapToUiState(ScheduleBundle(sched13h, null), false, now, strings = UiStrings.UK)
        val en13 = UiStateMapper.mapToUiState(ScheduleBundle(sched13h, null), false, now, strings = UiStrings.EN)
        assertEquals(780, uk13.todayOutageMinutes)
        assertEquals("Без світла: 13 год", uk13.todayOutageLabel)
        assertEquals("Outages: 13h", en13.todayOutageLabel)

        // Half-hours: 13.5h OFF (27 half-hour slots: 0..11 = 6h, 18..32 = 7.5h)
        val sched135h = createDay(today, listOf(0..11 to PowerState.OFF, 18..32 to PowerState.OFF))
        val uk135 = UiStateMapper.mapToUiState(ScheduleBundle(sched135h, null), false, now, strings = UiStrings.UK)
        val en135 = UiStateMapper.mapToUiState(ScheduleBundle(sched135h, null), false, now, strings = UiStrings.EN)
        assertEquals(810, uk135.todayOutageMinutes)
        assertEquals("Без світла: 13,5 год", uk135.todayOutageLabel)
        assertEquals("Outages: 13.5h", en135.todayOutageLabel)

        // Non-half-hour minutes formatting helper check (13h 20m = 800 min)
        assertEquals("Без світла: 13 год 20 хв", UiStrings.UK.formatOutageTotal(800))
        assertEquals("Outages: 13h 20m", UiStrings.EN.formatOutageTotal(800))

        // 0 minutes OFF (power all day) -> hidden (blank)
        val schedAllOn = createDay(today, listOf(0..47 to PowerState.ON))
        val allOnState = UiStateMapper.mapToUiState(ScheduleBundle(schedAllOn, null), false, now)
        assertEquals(0, allOnState.todayOutageMinutes)
        assertEquals("", allOnState.todayOutageLabel)

        // No schedule -> hidden (blank)
        val noDataState = UiStateMapper.mapToUiState(null, false, now)
        assertEquals(0, noDataState.todayOutageMinutes)
        assertEquals("", noDataState.todayOutageLabel)
        assertEquals(0, noDataState.tomorrowOutageMinutes)
        assertEquals("", noDataState.tomorrowOutageLabel)
    }

    @Test
    fun testTomorrowOutageDurationLabelIncludesZeroHoursWhenFormed() {
        val today = LocalDate.of(2026, 11, 20)
        val tomorrow = LocalDate.of(2026, 11, 21)
        val now = ZonedDateTime.of(2026, 11, 20, 18, 0, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val todaySched = createDay(today, listOf(0..11 to PowerState.OFF))

        // Tomorrow formed with 6.5h OFF (13 half-hour slots: 0..12)
        val tomorrowWithOutages = createDay(tomorrow, listOf(0..12 to PowerState.OFF))
        val ukWith = UiStateMapper.mapToUiState(ScheduleBundle(todaySched, tomorrowWithOutages), false, now, strings = UiStrings.UK)
        val enWith = UiStateMapper.mapToUiState(ScheduleBundle(todaySched, tomorrowWithOutages), false, now, strings = UiStrings.EN)
        assertEquals(390, ukWith.tomorrowOutageMinutes)
        assertEquals("Без світла: 6,5 год", ukWith.tomorrowOutageLabel)
        assertEquals("Outages: 6.5h", enWith.tomorrowOutageLabel)

        // Tomorrow formed with 0h OFF (all day ON) -> explicitly shows "0 год" / "0h"
        val tomorrowAllOn = createDay(tomorrow, listOf(0..47 to PowerState.ON))
        val ukZero = UiStateMapper.mapToUiState(ScheduleBundle(todaySched, tomorrowAllOn), false, now, strings = UiStrings.UK)
        val enZero = UiStateMapper.mapToUiState(ScheduleBundle(todaySched, tomorrowAllOn), false, now, strings = UiStrings.EN)
        assertEquals(0, ukZero.tomorrowOutageMinutes)
        assertEquals("Без світла: 0 год", ukZero.tomorrowOutageLabel)
        assertEquals("Outages: 0h", enZero.tomorrowOutageLabel)

        // Tomorrow unformed (null) -> blank
        val unformed = UiStateMapper.mapToUiState(ScheduleBundle(todaySched, null), false, now, strings = UiStrings.UK)
        assertEquals(0, unformed.tomorrowOutageMinutes)
        assertEquals("", unformed.tomorrowOutageLabel)
    }

    @Test
    fun testEmergencyWithSchedulePreservesIntervalsAndEmptyEmergencyShowsNoSchedule() {
        val today = LocalDate.of(2026, 11, 26)
        // 13:00-20:00 OFF (slots 26..39), 20:00-22:00 ON (slots 40..43), 22:00-24:00 OFF (slots 44..47)
        val todaySched = createDay(
            today,
            listOf(26..39 to PowerState.OFF, 44..47 to PowerState.OFF)
        )
        val now = ZonedDateTime.of(2026, 11, 26, 15, 44, 0, 0, TimeUtils.KYIV_ZONE).toInstant()

        val withSchedule = UiStateMapper.mapToUiState(
            schedule = ScheduleBundle(todaySched, null, isEmergency = true),
            emergency = true,
            now = now,
            strings = UiStrings.UK
        )
        assertEquals(State.EMERGENCY, withSchedule.kind)
        assertEquals(Palettes.EMERGENCY, withSchedule.palette)
        assertNotNull(withSchedule.current)
        assertEquals("13:00–20:00", withSchedule.current?.formatRange())
        assertTrue(withSchedule.next is NextInfo.Interval)
        assertEquals("20:00–22:00", (withSchedule.next as NextInfo.Interval).formatRange())
        assertTrue(withSchedule.dayStrip.isNotEmpty())
        assertFalse(withSchedule.todayLine.contains("Графіка ще немає"))
        assertTrue(withSchedule.todayLine.contains("13:00–20:00"))

        val withoutSchedule = UiStateMapper.mapToUiState(
            schedule = ScheduleBundle(null, null, isEmergency = true),
            emergency = true,
            now = now,
            strings = UiStrings.UK
        )
        assertEquals(State.EMERGENCY, withoutSchedule.kind)
        assertNull(withoutSchedule.current)
        assertTrue(withoutSchedule.dayStrip.isEmpty())
        assertEquals("Графіка ще немає", withoutSchedule.todayLine)
    }

    @Test
    fun testWidget2x2UiStateFieldsForNormalOutageAndEmergency() {
        val today = LocalDate.of(2026, 11, 26)
        // 05:00-08:00 OFF (10..15), 13:00-20:00 OFF (26..39), 22:00-24:00 OFF (44..47)
        val day = createDay(
            today,
            listOf(10..15 to PowerState.OFF, 26..39 to PowerState.OFF, 44..47 to PowerState.OFF)
        )
        val bundle = ScheduleBundle(today = day, tomorrow = null, lastUpdated = ZonedDateTime.of(2026, 11, 26, 16, 8, 0, 0, TimeUtils.KYIV_ZONE).toInstant())

        // Normal (Power ON) at 10:30
        val at1030 = ZonedDateTime.of(2026, 11, 26, 10, 30, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val normalUi = UiStateMapper.mapToUiState(bundle, emergency = false, now = at1030, queueName = "4.2")
        assertEquals(State.ON, normalUi.kind)
        assertEquals("08:00–13:00", normalUi.current?.formatRange())
        assertTrue(normalUi.next is NextInfo.Interval)
        assertEquals("13:00–20:00", (normalUi.next as NextInfo.Interval).formatRange())
        assertNotNull(normalUi.countdown)
        assertEquals("2 год 30 хв", normalUi.countdown?.formatTime())
        assertEquals(0.5f, normalUi.progress, 0.02f)
        assertEquals("16:08", normalUi.updatedAt)

        // Outage (Power OFF) at 16:08
        val at1608 = ZonedDateTime.of(2026, 11, 26, 16, 8, 0, 0, TimeUtils.KYIV_ZONE).toInstant()
        val outageUi = UiStateMapper.mapToUiState(bundle, emergency = false, now = at1608, queueName = "4.2")
        assertEquals(State.OFF, outageUi.kind)
        assertEquals("13:00–20:00", outageUi.current?.formatRange())
        assertTrue(outageUi.next is NextInfo.Interval)
        assertEquals("20:00–22:00", (outageUi.next as NextInfo.Interval).formatRange())
        assertNotNull(outageUi.countdown)
        assertEquals("3 год 52 хв", outageUi.countdown?.formatTime())
        assertTrue(outageUi.progress in 0.4f..0.5f)

        // Emergency WITH schedule at 16:08 -> renders emergency banner + active intervals + progress
        val emergencyUi = UiStateMapper.mapToUiState(bundle.copy(isEmergency = true), emergency = true, now = at1608, queueName = "4.2")
        assertEquals(State.EMERGENCY, emergencyUi.kind)
        assertEquals("13:00–20:00", emergencyUi.current?.formatRange())
        assertTrue(emergencyUi.next is NextInfo.Interval)
        assertEquals("20:00–22:00", (emergencyUi.next as NextInfo.Interval).formatRange())
        assertNull(emergencyUi.countdown)
        assertTrue(emergencyUi.dayStrip.isNotEmpty())
        assertEquals("16:08", emergencyUi.updatedAt)
    }
}
