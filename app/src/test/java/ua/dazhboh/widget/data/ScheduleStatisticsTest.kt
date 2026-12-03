package ua.dazhboh.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.stats.DailyScheduleSnapshot
import ua.dazhboh.widget.data.stats.OutageWindow
import ua.dazhboh.widget.data.stats.RelativeDayTag
import ua.dazhboh.widget.data.stats.ScheduleHistoryRepository
import ua.dazhboh.widget.data.stats.ScheduleStatisticsCalculator
import ua.dazhboh.widget.data.stats.StatsPeriod
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class ScheduleStatisticsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun snap(
        date: LocalDate,
        vararg windows: Pair<Int, Int>,
        addressKey: String = "kyiv|4.2"
    ): DailyScheduleSnapshot = DailyScheduleSnapshot(
        addressKey = addressKey,
        dateIso = date.toString(),
        totalDayMinutes = 1440,
        outageWindows = windows.map { OutageWindow(it.first, it.second) }
    )

    @Test
    fun singleDayTotalsAndTimeBlockBars_computedAccurately() {
        val today = LocalDate.of(2026, 12, 3)
        // 02:00-06:00 (240m: 120m in 00-04, 120m in 04-08) and 12:30-16:30 (240m: 210m in 12-16, 30m in 16-20)
        val snapshots = listOf(snap(today, 120 to 360, 750 to 990))

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.DAY, today)

        assertTrue(report.hasData)
        assertEquals(RelativeDayTag.TODAY, report.relativeDayTag)
        assertEquals("03.12.2026", report.periodLabel)
        assertEquals(1, report.trackedDaysCount)
        assertEquals(480, report.totalOutageMinutes)
        assertEquals(960, report.totalPowerOnMinutes)
        assertEquals(1440, report.totalTrackedMinutes)
        assertEquals(33.33f, report.powerOffPercent, 0.1f)
        assertEquals(66.67f, report.powerOnPercent, 0.1f)
        assertEquals(2, report.windowStats.outageCount)
        assertEquals(240, report.windowStats.minMinutes)
        assertEquals(240, report.windowStats.avgMinutes)
        assertEquals(240, report.windowStats.maxMinutes)
        assertEquals(listOf("02:00–06:00", "12:30–16:30"), report.dayIntervals.map { it.formatRange() })

        // Day chart has 6 four-hour blocks (00-04 .. 20-24)
        assertEquals(6, report.bars.size)
        assertEquals(120, report.bars[0].outageMinutes)
        assertEquals(120, report.bars[1].outageMinutes)
        assertEquals(0, report.bars[2].outageMinutes)
        assertEquals(210, report.bars[3].outageMinutes)
        assertEquals(30, report.bars[4].outageMinutes)
        assertEquals(0, report.bars[5].outageMinutes)
    }

    @Test
    fun zeroOutageDay_handlesGracefullyWithoutCrashing() {
        val today = LocalDate.of(2026, 12, 3)
        val snapshots = listOf(snap(today))

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.DAY, today)

        assertTrue(report.hasData)
        assertEquals(0, report.totalOutageMinutes)
        assertEquals(1440, report.totalPowerOnMinutes)
        assertEquals(100f, report.powerOnPercent, 0.01f)
        assertEquals(0f, report.powerOffPercent, 0.01f)
        assertFalse(report.windowStats.hasOutages)
        assertEquals(0, report.windowStats.outageCount)
        assertNull(report.windowStats.minMinutes)
        assertNull(report.windowStats.avgMinutes)
        assertNull(report.windowStats.maxMinutes)
    }

    @Test
    fun windowDurationStats_mergesMidnightSpanningOutagesAcrossConsecutiveDays() {
        val day1 = LocalDate.of(2026, 12, 1) // Tue
        val day2 = LocalDate.of(2026, 12, 2) // Wed
        val day3 = LocalDate.of(2026, 12, 3) // Thu

        // Day 1: 08:00-09:30 (90m) and 22:00-24:00 (120m)
        // Day 2: 00:00-02:30 (150m -> merges with Day 1 to single 270m window!) and 14:00-17:00 (180m)
        // Day 3: 0 outages
        val snapshots = listOf(
            snap(day1, 480 to 570, 1320 to 1440),
            snap(day2, 0 to 150, 840 to 1020),
            snap(day3)
        )

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, day3)

        assertEquals(540, report.totalOutageMinutes)
        assertEquals(4320 - 540, report.totalPowerOnMinutes)
        assertEquals(3, report.windowStats.outageCount)
        assertEquals(90, report.windowStats.minMinutes)
        assertEquals(180, report.windowStats.avgMinutes)
        assertEquals(270, report.windowStats.maxMinutes)
    }

    @Test
    fun weekdayAndMonthDayPatterns_identifyLeastAndMostOutageDays() {
        val mon = LocalDate.of(2026, 11, 30)
        val tue = LocalDate.of(2026, 12, 1)
        val wed = LocalDate.of(2026, 12, 2)
        val thu = LocalDate.of(2026, 12, 3)

        val snapshots = listOf(
            snap(mon, 0 to 120),
            snap(tue, 0 to 240, 600 to 840), // 480m
            snap(wed, 300 to 540),           // 240m
            snap(thu, 600 to 660)            // 60m
        )

        val weekReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, thu)
        assertEquals("30.11–06.12", weekReport.periodLabel)
        assertTrue(weekReport.weekdayPattern.hasComparison)
        assertEquals(DayOfWeek.THURSDAY.value, weekReport.weekdayPattern.leastOutage?.key)
        assertEquals(60, weekReport.weekdayPattern.leastOutage?.avgOutageMinutes)
        assertEquals(DayOfWeek.TUESDAY.value, weekReport.weekdayPattern.mostOutage?.key)
        assertEquals(480, weekReport.weekdayPattern.mostOutage?.avgOutageMinutes)

        val decReport = ScheduleStatisticsCalculator.calculateForMonth(snapshots, YearMonth.of(2026, 12), thu, isEnglish = false)
        assertEquals("Грудень 2026", decReport.periodLabel)
        assertTrue(decReport.monthDayPattern.hasComparison)
        assertEquals(3, decReport.monthDayPattern.leastOutage?.key)
        assertEquals(1, decReport.monthDayPattern.mostOutage?.key)
    }

    @Test
    fun buildPeriodPages_supportsHorizontalSwipeNavigationAcrossDaysWeeksAndMonths() {
        val octDay = LocalDate.of(2026, 10, 15)
        val novDay = LocalDate.of(2026, 11, 24)
        val yesterday = LocalDate.of(2026, 12, 2)
        val today = LocalDate.of(2026, 12, 3)

        val snapshots = listOf(
            snap(octDay, 60 to 300),
            snap(novDay, 120 to 480),
            snap(yesterday, 300 to 540),
            snap(today, 60 to 240, 900 to 1110)
        )

        // Day pages: chronological oldest -> newest with Today/Yesterday tags on last two pages
        val dayPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.DAY, today)
        assertTrue(dayPages.size >= 7)
        val lastDay = dayPages.last()
        val prevDay = dayPages[dayPages.lastIndex - 1]
        assertEquals(today, lastDay.scopeStart)
        assertEquals(RelativeDayTag.TODAY, lastDay.relativeDayTag)
        assertEquals(390, lastDay.totalOutageMinutes)
        assertEquals(yesterday, prevDay.scopeStart)
        assertEquals(RelativeDayTag.YESTERDAY, prevDay.relativeDayTag)
        assertEquals(240, prevDay.totalOutageMinutes)

        // Week pages: swipe back to previous week containing Nov 24
        val weekPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.WEEK, today)
        assertTrue(weekPages.size >= 4)
        assertEquals("30.11–06.12", weekPages.last().periodLabel)
        assertEquals(240 + 390, weekPages.last().totalOutageMinutes)
        val novWeek = weekPages.firstOrNull { !novDay.isBefore(it.scopeStart) && !novDay.isAfter(it.scopeEnd) }
        assertNotNull(novWeek)
        assertEquals(360, novWeek!!.totalOutageMinutes)

        // Month pages: Oct -> Nov -> Dec in chronological order
        val monthPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.MONTH, today, isEnglish = true)
        assertEquals(3, monthPages.size)
        assertEquals("October 2026", monthPages[0].periodLabel)
        assertEquals(240, monthPages[0].totalOutageMinutes)
        assertEquals("November 2026", monthPages[1].periodLabel)
        assertEquals(360, monthPages[1].totalOutageMinutes)
        assertEquals("December 2026", monthPages[2].periodLabel)
        assertEquals(240 + 390, monthPages[2].totalOutageMinutes)
        assertEquals(6, monthPages[2].bars.size)
    }

    @Test
    fun historyRepository_persistsAndReloadsSnapshotsFromDisk() {
        val file = File(tempFolder.newFolder("hist"), "schedule_history.json")
        val repo1 = ScheduleHistoryRepository(persistenceFile = file, asyncPersist = false)

        val today = LocalDate.of(2026, 12, 3)
        val slots = mutableMapOf<LocalTime, PowerState>()
        for (i in 0 until 48) {
            val t = LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)
            slots[t] = if (i in 4..11) PowerState.OFF else PowerState.ON // 02:00-06:00 OFF
        }
        val bundle = ScheduleBundle(
            today = DaySchedule(today, slots),
            tomorrow = null,
            lastUpdated = Instant.now()
        )
        repo1.recordBundle("dnipropetrovska-oblast", "4.2", bundle)

        val repo2 = ScheduleHistoryRepository(persistenceFile = file, asyncPersist = false)
        val key = DailyScheduleSnapshot.buildAddressKey("dnipropetrovska-oblast", "4.2")
        val reloaded = repo2.getSnapshots(key)

        assertEquals(1, reloaded.size)
        assertEquals(today.toString(), reloaded.first().dateIso)
        assertEquals(240, reloaded.first().totalOutageMinutes)
        assertNotNull(reloaded.first().outageWindows.firstOrNull())
        assertEquals("02:00–06:00", reloaded.first().outageWindows.first().formatRange())
    }
}
