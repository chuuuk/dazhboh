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

    @Test
    fun missingAndEmptyDates_distinguishZeroOutageFromUnrecordedAndSkipMalformedSnapshots() {
        val mon = LocalDate.of(2026, 11, 30) // zero outages (recorded)
        val tue = LocalDate.of(2026, 12, 1)  // unrecorded gap
        val wed = LocalDate.of(2026, 12, 2)  // 22:00-24:00 (120m)
        val thu = LocalDate.of(2026, 12, 3)  // unrecorded gap (breaks midnight merge with Fri!)
        val fri = LocalDate.of(2026, 12, 4)  // 00:00-02:00 (120m)
        val future = LocalDate.of(2026, 12, 5)

        val malformed = DailyScheduleSnapshot(
            addressKey = "kyiv|4.2",
            dateIso = "not-a-date",
            totalDayMinutes = 1440,
            outageWindows = listOf(OutageWindow(0, 120))
        )
        val zeroDurationDay = DailyScheduleSnapshot(
            addressKey = "kyiv|4.2",
            dateIso = tue.toString(),
            totalDayMinutes = 0,
            outageWindows = emptyList()
        )
        val snapshots = listOf(
            snap(mon),
            snap(wed, 1320 to 1440),
            snap(fri, 0 to 120),
            snap(future, 0 to 300),
            malformed,
            zeroDurationDay
        )

        // Unrecorded gap day (Tue)
        val tueReport = ScheduleStatisticsCalculator.calculateForDay(snapshots, tue, fri)
        assertFalse(tueReport.hasData)
        assertEquals("01.12.2026", tueReport.periodLabel)
        assertEquals(0, tueReport.trackedDaysCount)
        assertEquals(0, tueReport.totalOutageMinutes)
        assertEquals(0, tueReport.totalPowerOnMinutes)
        assertTrue(tueReport.daySegments.isEmpty())
        assertEquals(6, tueReport.bars.size)
        assertTrue(tueReport.bars.all { !it.hasData })

        // Week report: only Mon, Wed, Fri are valid tracked days (3 days, NOT 7 and NOT future/malformed)
        val weekReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, fri)
        assertTrue(weekReport.hasData)
        assertEquals(3, weekReport.trackedDaysCount)
        assertEquals(3, weekReport.totalSavedDaysCount)
        assertEquals(240, weekReport.totalOutageMinutes)
        assertEquals(3 * 1440 - 240, weekReport.totalPowerOnMinutes)
        // Average across 3 tracked days = 240 / 3 = 80m (not diluted by unrecorded days)
        assertEquals(80f, weekReport.averageBarOutageMinutes, 0.01f)
        // Midnight-spanning outages on Wed (22:00-24:00) and Fri (00:00-02:00) do NOT merge across missing Thu
        assertEquals(2, weekReport.windowStats.outageCount)
        assertEquals(120, weekReport.windowStats.minMinutes)
        assertEquals(120, weekReport.windowStats.maxMinutes)

        // Zero-outage recorded day (Mon) vs unrecorded day (Tue) in bars
        assertTrue(weekReport.bars[0].hasData)
        assertEquals(1440, weekReport.bars[0].powerOnMinutes)
        assertEquals(0, weekReport.bars[0].outageMinutes)
        assertFalse(weekReport.bars[1].hasData)
        assertEquals(0, weekReport.bars[1].powerOnMinutes)
        assertEquals(0, weekReport.bars[1].outageMinutes)
        assertFalse(weekReport.bars[5].hasData) // Sat (future)
    }

    @Test
    fun formatMonthDayDate_formatsCleanDdMmAndClampsOutOfRangeDays() {
        assertEquals("03.12", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2026, 12, 1), 3))
        assertEquals("15.12", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2026, 12, 1), 15))
        // Non-leap February clamps out-of-range days cleanly without throwing or showing bogus dates
        assertEquals("01.02", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2026, 2, 1), 0))
        assertEquals("28.02", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2026, 2, 1), 31))
        // Leap February
        assertEquals("29.02", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2024, 2, 1), 29))
        assertEquals("29.02", ScheduleStatisticsCalculator.formatMonthDayDate(LocalDate.of(2024, 2, 1), 31))
    }

    @Test
    fun patternSummary_hidesComparisonWhenAllTrackedDaysHaveEqualOutages() {
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 2)
        val equalZeroSnapshots = listOf(snap(day1), snap(day2))

        val weekReport = ScheduleStatisticsCalculator.calculate(equalZeroSnapshots, StatsPeriod.WEEK, day2)
        assertFalse(weekReport.weekdayPattern.hasComparison)

        val monthReport = ScheduleStatisticsCalculator.calculate(equalZeroSnapshots, StatsPeriod.MONTH, day2)
        assertFalse(monthReport.monthDayPattern.hasComparison)
    }

    @Test
    fun recalculationAcrossPeriodSwitchesAndHistoryUpdates_keepsMetricsInSync() {
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 2)

        val initial = listOf(
            snap(day1, 0 to 120),
            snap(day2, 360 to 540)
        )
        val dayInitial = ScheduleStatisticsCalculator.buildPeriodPages(initial, StatsPeriod.DAY, day2).last()
        val weekInitial = ScheduleStatisticsCalculator.buildPeriodPages(initial, StatsPeriod.WEEK, day2).last()
        val monthInitial = ScheduleStatisticsCalculator.buildPeriodPages(initial, StatsPeriod.MONTH, day2).last()

        assertEquals(180, dayInitial.totalOutageMinutes)
        assertEquals(300, weekInitial.totalOutageMinutes)
        assertEquals(300, monthInitial.totalOutageMinutes)
        assertEquals(120, weekInitial.windowStats.minMinutes)
        assertEquals(180, weekInitial.windowStats.maxMinutes)

        // Schedule for day2 updates with an additional 240m outage
        val updated = listOf(
            snap(day1, 0 to 120),
            snap(day2, 360 to 540, 900 to 1140, scheduleChangeCount = 1)
        )
        val dayUpdated = ScheduleStatisticsCalculator.buildPeriodPages(updated, StatsPeriod.DAY, day2).last()
        val weekUpdated = ScheduleStatisticsCalculator.buildPeriodPages(updated, StatsPeriod.WEEK, day2).last()
        val monthUpdated = ScheduleStatisticsCalculator.buildPeriodPages(updated, StatsPeriod.MONTH, day2).last()

        assertEquals(420, dayUpdated.totalOutageMinutes)
        assertEquals(1, dayUpdated.scheduleChangesCount)
        assertEquals(540, weekUpdated.totalOutageMinutes)
        assertEquals(540, monthUpdated.totalOutageMinutes)
        assertEquals(3, weekUpdated.windowStats.outageCount)
        assertEquals(120, weekUpdated.windowStats.minMinutes)
        assertEquals(180, weekUpdated.windowStats.avgMinutes)
        assertEquals(240, weekUpdated.windowStats.maxMinutes)
        assertEquals(420, monthUpdated.bars[1].outageMinutes)
        assertEquals(1020, monthUpdated.bars[1].powerOnMinutes)
    }

    @Test
    fun buildPeriodPages_clampsOldHistoryToMaximumPeriodBounds() {
        val today = LocalDate.of(2026, 12, 7)
        // Very old snapshot 2 years in the past should not create unbounded pages
        val snapshots = listOf(
            snap(LocalDate.of(2024, 1, 10), 60 to 180),
            snap(today, 120 to 300)
        )

        val dayPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.DAY, today)
        assertEquals(90, dayPages.size) // today - 89 .. today inclusive
        assertEquals(today.minusDays(89), dayPages.first().scopeStart)
        assertEquals(today, dayPages.last().scopeStart)

        val weekPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.WEEK, today)
        assertEquals(26, weekPages.size) // currentWeek - 25 .. currentWeek inclusive
        assertEquals(today, weekPages.last().scopeStart) // Dec 7, 2026 is Monday

        val monthPages = ScheduleStatisticsCalculator.buildPeriodPages(snapshots, StatsPeriod.MONTH, today)
        assertEquals(12, monthPages.size) // currentMonth - 11 .. currentMonth inclusive
        assertEquals(LocalDate.of(2026, 1, 1), monthPages.first().scopeStart)
        assertEquals(LocalDate.of(2026, 12, 1), monthPages.last().scopeStart)
    }

    @Test
    fun scheduleChangeDirectionIndicator_computesPowerOnDeltaMinutes() {
        val today = LocalDate.of(2026, 12, 3)
        val initialSnap = snap(today, 0 to 300, scheduleChangeCount = 0).copy(initialPowerOnMinutes = 1140)
        val latestSnap = snap(today, 0 to 200, scheduleChangeCount = 1).copy(initialPowerOnMinutes = 1140)

        val report = ScheduleStatisticsCalculator.calculate(listOf(latestSnap), StatsPeriod.DAY, today)
        assertTrue(report.hasScheduleChanges)
        assertEquals(1, report.scheduleChangesCount)
        assertEquals(100, report.powerOnDeltaMinutes)
    }

    @Test
    fun formatDuration_formatsUkAndEnglishAndClampsNegative() {
        // UK
        assertEquals("1 год 40 хв", ScheduleStatisticsCalculator.formatDuration(100, isEnglish = false))
        assertEquals("2 год", ScheduleStatisticsCalculator.formatDuration(120, isEnglish = false))
        assertEquals("30 хв", ScheduleStatisticsCalculator.formatDuration(30, isEnglish = false))
        assertEquals("0 хв", ScheduleStatisticsCalculator.formatDuration(0, isEnglish = false))
        // EN
        assertEquals("1h 40m", ScheduleStatisticsCalculator.formatDuration(100, isEnglish = true))
        assertEquals("2h", ScheduleStatisticsCalculator.formatDuration(120, isEnglish = true))
        assertEquals("30m", ScheduleStatisticsCalculator.formatDuration(30, isEnglish = true))
        // Negative input is clamped to zero
        assertEquals("0 хв", ScheduleStatisticsCalculator.formatDuration(-5, isEnglish = false))
        assertEquals("0m", ScheduleStatisticsCalculator.formatDuration(-5, isEnglish = true))
    }

    @Test
    fun periodTrend_week_exposesPreviousWeekAverageOnlyWhenHistoryExists() {
        val today = LocalDate.of(2026, 12, 3) // Thu; current week Mon Nov 30 – Sun Dec 6
        // Previous week (Mon Nov 23 – Sun Nov 29): one tracked day with 60m outage
        val prevWeekSnapshot = snap(LocalDate.of(2026, 11, 24), 0 to 60)
        // Current week: two tracked days, 120m outage each -> avg 120
        val snapshots = listOf(
            prevWeekSnapshot,
            snap(LocalDate.of(2026, 11, 30), 0 to 120),
            snap(LocalDate.of(2026, 12, 3), 600 to 720)
        )

        val weekReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, today)
        assertEquals(1, weekReport.previousPeriodTrackedDaysCount)
        assertEquals(60f, weekReport.previousPeriodAvgOutageMinutes, 0.01f)
        assertEquals(120f, weekReport.averageBarOutageMinutes, 0.01f)

        // When the previous week has no snapshots, the trend is absent (0/0)
        val noHistorySnapshots = listOf(
            snap(LocalDate.of(2026, 11, 30), 0 to 120),
            snap(LocalDate.of(2026, 12, 3), 600 to 720)
        )
        val weekNoHistory = ScheduleStatisticsCalculator.calculate(noHistorySnapshots, StatsPeriod.WEEK, today)
        assertEquals(0, weekNoHistory.previousPeriodTrackedDaysCount)
        assertEquals(0f, weekNoHistory.previousPeriodAvgOutageMinutes, 0.01f)
    }

    @Test
    fun periodTrend_month_usesPreviousMonthAverage() {
        val today = LocalDate.of(2026, 12, 15) // within December 2026
        val snapshots = listOf(
            // Previous month (November 2026): one day with 180m outage
            snap(LocalDate.of(2026, 11, 10), 0 to 180),
            // Current month (December 2026): two days, 120m + 60m -> avg 90
            snap(LocalDate.of(2026, 12, 1), 0 to 120),
            snap(LocalDate.of(2026, 12, 15), 600 to 660)
        )

        val monthReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.MONTH, today)
        assertEquals(1, monthReport.previousPeriodTrackedDaysCount)
        assertEquals(180f, monthReport.previousPeriodAvgOutageMinutes, 0.01f)
        assertEquals(90f, monthReport.averageBarOutageMinutes, 0.01f)
    }

    @Test
    fun emptyDays_unrecordedDaysHaveNoDataWhileRecordedZeroOutageDaysDo() {
        val today = LocalDate.of(2026, 12, 3)
        val snapshots = listOf(
            snap(LocalDate.of(2026, 12, 1), 0 to 120), // recorded, 120m outage
            // Dec 2 unrecorded (gap)
            snap(LocalDate.of(2026, 12, 3))              // recorded, zero outages
        )

        // Unrecorded Dec 2 -> no data, no segments, no bars with data
        val emptyDay = ScheduleStatisticsCalculator.calculateForDay(snapshots, LocalDate.of(2026, 12, 2), today)
        assertFalse(emptyDay.hasData)
        assertEquals(0, emptyDay.totalOutageMinutes)
        assertEquals(0, emptyDay.totalPowerOnMinutes)
        assertTrue(emptyDay.daySegments.isEmpty())
        assertTrue(emptyDay.bars.all { !it.hasData })

        // Recorded zero-outage Dec 3 -> has data, full day ON
        val zeroDay = ScheduleStatisticsCalculator.calculateForDay(snapshots, LocalDate.of(2026, 12, 3), today)
        assertTrue(zeroDay.hasData)
        assertEquals(0, zeroDay.totalOutageMinutes)
        assertEquals(1440, zeroDay.totalPowerOnMinutes)
        assertEquals(1, zeroDay.daySegments.size)
        assertTrue(zeroDay.daySegments[0].isPowerOn)
    }

    @Test
    fun historyJsonSerialization_roundTripsAndIncludesExpectedFields() {
        val today = LocalDate.of(2026, 12, 3)
        val snapshots = mapOf(
            "kyiv|4.2" to listOf(
                snap(today, 120 to 300, scheduleChangeCount = 2)
            )
        )

        val json = ScheduleHistoryRepository.serializeHistoryJson(snapshots)
        assertTrue(json.contains("\"version\":1"))
        assertTrue(json.contains("\"kyiv|4.2\""))
        assertTrue(json.contains("\"date\":\"2026-12-03\""))
        assertTrue(json.contains("\"dayMin\":1440"))
        assertTrue(json.contains("\"changes\":2"))
        assertTrue(json.contains("\"outages\""))

        // Round-trip deserialization preserves the snapshot exactly
        val restored = ScheduleHistoryRepository.deserializeHistoryJson(json)
        val restoredSnap = restored["kyiv|4.2"]?.singleOrNull()
        assertNotNull(restoredSnap)
        assertEquals("2026-12-03", restoredSnap!!.dateIso)
        assertEquals(1440, restoredSnap.totalDayMinutes)
        assertEquals(2, restoredSnap.scheduleChangeCount)
        assertEquals(1, restoredSnap.outageWindows.size)
        assertEquals(120, restoredSnap.outageWindows[0].startMinute)
        assertEquals(300, restoredSnap.outageWindows[0].endMinute)
    }
}
