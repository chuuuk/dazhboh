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
        addressKey: String = "kyiv|4.2",
        scheduleChangeCount: Int = 0
    ): DailyScheduleSnapshot = DailyScheduleSnapshot(
        addressKey = addressKey,
        dateIso = date.toString(),
        totalDayMinutes = 1440,
        outageWindows = windows.map { OutageWindow(it.first, it.second) },
        scheduleChangeCount = scheduleChangeCount
    )

    @Test
    fun dayMode_buildsContiguousPowerOnAndOffSegmentsAndStaticSummary() {
        val today = LocalDate.of(2026, 12, 3)
        // 02:00-06:00 (240m) and 12:30-15:00 (150m) -> total 390m off, 1050m on, 2 outages, 2 schedule changes
        val snapshots = listOf(
            snap(today, 120 to 360, 750 to 900, scheduleChangeCount = 2)
        )

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.DAY, today)

        assertTrue(report.hasData)
        assertEquals(RelativeDayTag.TODAY, report.relativeDayTag)
        assertEquals("03.12.2026", report.periodLabel)
        assertEquals(1, report.trackedDaysCount)
        assertEquals(390, report.totalOutageMinutes)
        assertEquals(1050, report.totalPowerOnMinutes)
        assertEquals(1440, report.totalTrackedMinutes)
        assertEquals(2, report.windowStats.outageCount)
        assertEquals(150, report.windowStats.minMinutes)
        assertEquals(195, report.windowStats.avgMinutes)
        assertEquals(240, report.windowStats.maxMinutes)
        assertTrue(report.hasScheduleChanges)
        assertEquals(2, report.scheduleChangesCount)
        assertEquals(listOf("02:00–06:00", "12:30–15:00"), report.dayIntervals.map { it.formatRange() })

        // Contiguous ON / OFF day segments for widget-style callouts:
        // 00:00-02:00 ON (120m), 02:00-06:00 OFF (240m), 06:00-12:30 ON (390m), 12:30-15:00 OFF (150m), 15:00-24:00 ON (540m)
        assertEquals(5, report.daySegments.size)
        assertEquals(5, report.bars.size)
        assertTrue(report.daySegments[0].isPowerOn)
        assertEquals("00:00–02:00", report.daySegments[0].formatRange())
        assertEquals(120, report.daySegments[0].durationMinutes)

        assertFalse(report.daySegments[1].isPowerOn)
        assertEquals("02:00–06:00", report.daySegments[1].formatRange())
        assertEquals(240, report.daySegments[1].durationMinutes)

        assertTrue(report.daySegments[2].isPowerOn)
        assertEquals("06:00–12:30", report.daySegments[2].formatRange())
        assertEquals(390, report.daySegments[2].durationMinutes)

        assertFalse(report.daySegments[3].isPowerOn)
        assertEquals("12:30–15:00", report.daySegments[3].formatRange())
        assertEquals(150, report.daySegments[3].durationMinutes)

        assertTrue(report.daySegments[4].isPowerOn)
        assertEquals("15:00–24:00", report.daySegments[4].formatRange())
        assertEquals(540, report.daySegments[4].durationMinutes)
        assertEquals(1440, report.daySegments.sumOf { it.durationMinutes })
    }

    @Test
    fun zeroOutageDay_producesFullDayPowerOnSegmentAndNoScheduleChanges() {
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
        assertFalse(report.hasScheduleChanges)
        assertEquals(0, report.scheduleChangesCount)

        assertEquals(1, report.daySegments.size)
        assertTrue(report.daySegments[0].isPowerOn)
        assertEquals("00:00–24:00", report.daySegments[0].formatRange())
        assertEquals(1440, report.daySegments[0].durationMinutes)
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
    fun pairedWeekAndMonthBars_provideExactPowerOnAndPowerOffMinutesPerDay() {
        val mon = LocalDate.of(2026, 11, 30)
        val tue = LocalDate.of(2026, 12, 1)
        val wed = LocalDate.of(2026, 12, 2)
        val thu = LocalDate.of(2026, 12, 3)

        val snapshots = listOf(
            snap(mon, 0 to 120),             // 120m off, 1320m on
            snap(tue, 0 to 240, 600 to 840), // 480m off, 960m on
            snap(wed, 300 to 540),           // 240m off, 1200m on
            snap(thu, 600 to 660)            // 60m off, 1380m on
        )

        // Week mode: 7 calendar days with side-by-side green/red bar data
        val weekReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, thu)
        assertEquals("30.11–06.12", weekReport.periodLabel)
        assertEquals(7, weekReport.bars.size)
        assertEquals(1440, weekReport.maxBarScaleMinutes)
        assertEquals(1320, weekReport.bars[0].powerOnMinutes)
        assertEquals(120, weekReport.bars[0].outageMinutes)
        assertEquals(960, weekReport.bars[1].powerOnMinutes)
        assertEquals(480, weekReport.bars[1].outageMinutes)
        assertFalse(weekReport.bars[4].hasData) // Fri (future)
        assertTrue(weekReport.weekdayPattern.hasComparison)
        assertEquals(DayOfWeek.THURSDAY.value, weekReport.weekdayPattern.leastOutage?.key)
        assertEquals(60, weekReport.weekdayPattern.leastOutage?.avgOutageMinutes)
        assertEquals(DayOfWeek.TUESDAY.value, weekReport.weekdayPattern.mostOutage?.key)
        assertEquals(480, weekReport.weekdayPattern.mostOutage?.avgOutageMinutes)

        // Month mode: all 31 calendar days of December 2026 with slim paired bar entries
        val decReport = ScheduleStatisticsCalculator.calculateForMonth(snapshots, YearMonth.of(2026, 12), thu, isEnglish = false)
        assertEquals("Грудень 2026", decReport.periodLabel)
        assertEquals(31, decReport.bars.size)
        assertEquals(1440, decReport.maxBarScaleMinutes)
        assertEquals("1", decReport.bars[0].shortLabel)
        assertEquals(960, decReport.bars[0].powerOnMinutes)
        assertEquals(480, decReport.bars[0].outageMinutes)
        assertEquals("2", decReport.bars[1].shortLabel)
        assertEquals(1200, decReport.bars[1].powerOnMinutes)
        assertEquals(240, decReport.bars[1].outageMinutes)
        assertEquals("3", decReport.bars[2].shortLabel)
        assertEquals(1380, decReport.bars[2].powerOnMinutes)
        assertEquals(60, decReport.bars[2].outageMinutes)
        assertFalse(decReport.bars[3].hasData) // Dec 4 (future)
        assertEquals("31", decReport.bars[30].shortLabel)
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

        // Month pages: Oct (31d) -> Nov (30d) -> Dec (31d) in chronological order
        val monthPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.MONTH, today, isEnglish = true)
        assertEquals(3, monthPages.size)
        assertEquals("October 2026", monthPages[0].periodLabel)
        assertEquals(31, monthPages[0].bars.size)
        assertEquals(240, monthPages[0].totalOutageMinutes)
        assertEquals("November 2026", monthPages[1].periodLabel)
        assertEquals(30, monthPages[1].bars.size)
        assertEquals(360, monthPages[1].totalOutageMinutes)
        assertEquals("December 2026", monthPages[2].periodLabel)
        assertEquals(31, monthPages[2].bars.size)
        assertEquals(240 + 390, monthPages[2].totalOutageMinutes)
    }

    @Test
    fun historyRepository_logsScheduleChangesAndPersistsAcrossDiskReload() {
        val file = File(tempFolder.newFolder("hist"), "schedule_history.json")
        val repo1 = ScheduleHistoryRepository(persistenceFile = file, asyncPersist = false)

        val today = LocalDate.of(2026, 12, 3)
        fun makeBundle(offRange: IntRange): ScheduleBundle {
            val slots = mutableMapOf<LocalTime, PowerState>()
            for (i in 0 until 48) {
                val t = LocalTime.of(i / 2, if (i % 2 == 0) 0 else 30)
                slots[t] = if (i in offRange) PowerState.OFF else PowerState.ON
            }
            return ScheduleBundle(
                today = DaySchedule(today, slots),
                tomorrow = null,
                lastUpdated = Instant.now()
            )
        }

        // Initial save -> 0 changes logged
        repo1.recordBundle("dnipropetrovska-oblast", "4.2", makeBundle(4..11))
        val key = DailyScheduleSnapshot.buildAddressKey("dnipropetrovska-oblast", "4.2")
        assertEquals(0, repo1.getSnapshots(key).first().scheduleChangeCount)

        // Identical refresh -> still 0 changes logged
        repo1.recordBundle("dnipropetrovska-oblast", "4.2", makeBundle(4..11))
        assertEquals(0, repo1.getSnapshots(key).first().scheduleChangeCount)

        // Schedule changes (02:00-06:00 -> 04:00-08:00) -> 1 change logged
        repo1.recordBundle("dnipropetrovska-oblast", "4.2", makeBundle(8..15))
        assertEquals(1, repo1.getSnapshots(key).first().scheduleChangeCount)

        // Reload from disk and verify snapshot + scheduleChangeCount survived persistence
        val repo2 = ScheduleHistoryRepository(persistenceFile = file, asyncPersist = false)
        val reloaded = repo2.getSnapshots(key)

        assertEquals(1, reloaded.size)
        assertEquals(today.toString(), reloaded.first().dateIso)
        assertEquals(240, reloaded.first().totalOutageMinutes)
        assertEquals(1, reloaded.first().scheduleChangeCount)
        assertNotNull(reloaded.first().outageWindows.firstOrNull())
        assertEquals("04:00–08:00", reloaded.first().outageWindows.first().formatRange())
    }
}
