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
import ua.dazhboh.widget.data.stats.ScheduleHistoryRepository
import ua.dazhboh.widget.data.stats.ScheduleStatisticsCalculator
import ua.dazhboh.widget.data.stats.StatsPeriod
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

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
    fun singleDayTotalsAndPercentages_computedAccurately() {
        val today = LocalDate.of(2026, 12, 3)
        // 02:00-06:00 (240m) and 12:30-16:30 (240m) => 480m off, 960m on (66.7% on, 33.3% off)
        val snapshots = listOf(snap(today, 120 to 360, 750 to 990))

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.DAY, today)

        assertTrue(report.hasData)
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
        assertEquals("8 год", ScheduleStatisticsCalculator.formatDuration(report.totalOutageMinutes, isEnglish = false))
        assertEquals("16h", ScheduleStatisticsCalculator.formatDuration(report.totalPowerOnMinutes, isEnglish = true))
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
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 2)
        val day3 = LocalDate.of(2026, 12, 3)

        // Day 1: 08:00-09:30 (90m) and 22:00-24:00 (120m)
        // Day 2: 00:00-02:30 (150m -> merges with Day 1 to single 270m window!) and 14:00-17:00 (180m)
        // Day 3: 0 outages
        val snapshots = listOf(
            snap(day1, 480 to 570, 1320 to 1440),
            snap(day2, 0 to 150, 840 to 1020),
            snap(day3)
        )

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, day3)

        // Total outage minutes = 90 + 120 + 150 + 180 = 540m across 3 tracked days (4320m total)
        assertEquals(540, report.totalOutageMinutes)
        assertEquals(4320 - 540, report.totalPowerOnMinutes)
        // Continuous outage windows: 90m, 270m (midnight-spanning!), 180m -> count=3, min=90, avg=180, max=270
        assertEquals(3, report.windowStats.outageCount)
        assertEquals(90, report.windowStats.minMinutes)
        assertEquals(180, report.windowStats.avgMinutes)
        assertEquals(270, report.windowStats.maxMinutes)
    }

    @Test
    fun weekdayAndMonthDayPatterns_identifyLeastAndMostOutageDays() {
        // 2026-11-30 (Mon): 120m
        // 2026-12-01 (Tue): 480m  <- most outages (both Tue & day 1)
        // 2026-12-02 (Wed): 240m
        // 2026-12-03 (Thu): 60m   <- least outages (both Thu & day 3)
        val mon = LocalDate.of(2026, 11, 30)
        val tue = LocalDate.of(2026, 12, 1)
        val wed = LocalDate.of(2026, 12, 2)
        val thu = LocalDate.of(2026, 12, 3)

        val snapshots = listOf(
            snap(mon, 0 to 120),
            snap(tue, 0 to 240, 600 to 840),
            snap(wed, 300 to 540),
            snap(thu, 600 to 660)
        )

        val report = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, thu)

        assertTrue(report.weekdayPattern.hasComparison)
        assertEquals(DayOfWeek.THURSDAY.value, report.weekdayPattern.leastOutage?.key)
        assertEquals(60, report.weekdayPattern.leastOutage?.avgOutageMinutes)
        assertEquals(DayOfWeek.TUESDAY.value, report.weekdayPattern.mostOutage?.key)
        assertEquals(480, report.weekdayPattern.mostOutage?.avgOutageMinutes)

        assertTrue(report.monthDayPattern.hasComparison)
        assertEquals(3, report.monthDayPattern.leastOutage?.key)
        assertEquals(1, report.monthDayPattern.mostOutage?.key)
    }

    @Test
    fun perBarDetailExtraction_exposesExactIntervalsAndPreSelectsToday() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val today = LocalDate.of(2026, 12, 3)

        val snapshots = listOf(
            snap(d1, 120 to 300),
            snap(d2, 600 to 840),
            snap(today, 60 to 240, 900 to 1110)
        )

        val weekReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.WEEK, today, isEnglish = false)
        assertEquals(7, weekReport.bars.size)
        assertEquals(6, weekReport.defaultSelectedBarIndex)

        val todayBar = weekReport.bars[weekReport.defaultSelectedBarIndex]
        assertTrue(todayBar.isToday)
        assertTrue(todayBar.hasData)
        assertEquals("03.12.2026", todayBar.fullDateLabel)
        assertEquals(390, todayBar.outageMinutes)
        assertEquals(1050, todayBar.powerOnMinutes)
        assertEquals(2, todayBar.outageCount)
        assertEquals(180, todayBar.windowStats.minMinutes)
        assertEquals(210, todayBar.windowStats.maxMinutes)
        assertEquals(listOf("01:00–04:00", "15:00–18:30"), todayBar.intervals.map { it.formatRange() })

        val monthReport = ScheduleStatisticsCalculator.calculate(snapshots, StatsPeriod.MONTH, today, isEnglish = true)
        assertEquals(6, monthReport.bars.size)
        val latestBucket = monthReport.bars[monthReport.defaultSelectedBarIndex]
        assertTrue(latestBucket.isToday)
        assertEquals(3, latestBucket.trackedDaysInBar)
        assertEquals(180 + 240 + 390, latestBucket.outageMinutes)
        assertEquals(4, latestBucket.intervals.size)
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
