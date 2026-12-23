package ua.dazhboh.widget.data.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

enum class StatsPeriod {
    DAY,
    WEEK,
    MONTH
}

enum class RelativeDayTag {
    NONE,
    TODAY,
    YESTERDAY
}

data class WindowDurationStats(
    val outageCount: Int = 0,
    val minMinutes: Int? = null,
    val avgMinutes: Int? = null,
    val maxMinutes: Int? = null
) {
    val hasOutages: Boolean
        get() = outageCount > 0 && minMinutes != null && avgMinutes != null && maxMinutes != null
}

data class PatternRankInsight(
    val key: Int, // DayOfWeek.value (1..7) for weekdays, or dayOfMonth (1..31)
    val avgOutageMinutes: Int,
    val totalOutageMinutes: Int,
    val sampleDays: Int
)

data class PatternSummary(
    val leastOutage: PatternRankInsight? = null,
    val mostOutage: PatternRankInsight? = null,
    val buckets: List<PatternRankInsight> = emptyList()
) {
    val hasComparison: Boolean
        get() = leastOutage != null &&
            mostOutage != null &&
            buckets.size >= 2 &&
            mostOutage.avgOutageMinutes > leastOutage.avgOutageMinutes
}

/**
 * A single continuous segment of a calendar day (`Power ON` or `Power OFF`),
 * used to render widget-style interactive Day segments and popover callouts.
 */
data class DaySegmentItem(
    val id: String,
    val date: LocalDate,
    val startMinute: Int,
    val endMinute: Int,
    val isPowerOn: Boolean
) {
    val durationMinutes: Int
        get() = (endMinute - startMinute).coerceAtLeast(0)

    fun formatRange(): String = OutageWindow(startMinute, endMinute).formatRange()

    fun formatCompactLabel(): String {
        val sH = (startMinute / 60).coerceIn(0, 24)
        val sM = startMinute % 60
        val eH = (endMinute / 60).coerceIn(0, 24)
        val eM = if (eH >= 24) 0 else endMinute % 60
        return if (sM == 0 && eM == 0) {
            "%02d–%02d".format(sH, eH)
        } else {
            "%02d:%02d".format(sH, sM)
        }
    }

    fun formatStartHourLabel(): String {
        val sH = (startMinute / 60).coerceIn(0, 24)
        val sM = startMinute % 60
        return if (sM == 0) "%02d".format(sH) else "%02d:%02d".format(sH, sM)
    }
}

/**
 * A single clickable bar in the statistics chart:
 * - DAY mode: a contiguous Power ON / Power OFF segment of the selected day
 * - WEEK mode: a calendar day (`Mon`..`Sun`) with paired power-on & power-off values
 * - MONTH mode: a calendar day (`1`..`31`) with slim paired power-on & power-off values
 */
data class StatsBarItem(
    val id: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val shortLabel: String,
    val fullDateLabel: String,
    val outageMinutes: Int,
    val powerOnMinutes: Int,
    val totalMinutes: Int,
    val outageCount: Int,
    val windowStats: WindowDurationStats,
    val intervals: List<BarIntervalEntry>,
    val trackedDaysInBar: Int,
    val hasData: Boolean,
    val isToday: Boolean
) {
    val isMultiDay: Boolean
        get() = startDate != endDate
}

data class BarIntervalEntry(
    val date: LocalDate,
    val window: OutageWindow
) {
    fun formatRange(): String = window.formatRange()
}

data class ScheduleStatisticsReport(
    val period: StatsPeriod,
    val pageId: String,
    val periodLabel: String,
    val relativeDayTag: RelativeDayTag = RelativeDayTag.NONE,
    val scopeStart: LocalDate,
    val scopeEnd: LocalDate,
    val referenceDate: LocalDate,
    val totalOutageMinutes: Int,
    val totalPowerOnMinutes: Int,
    val totalTrackedMinutes: Int,
    val powerOnPercent: Float,
    val powerOffPercent: Float,
    val trackedDaysCount: Int,
    val totalSavedDaysCount: Int,
    val scheduleChangesCount: Int = 0,
    val powerOnDeltaMinutes: Int = 0,
    val previousPeriodTrackedDaysCount: Int = 0,
    val previousPeriodAvgOutageMinutes: Float = 0f,
    val windowStats: WindowDurationStats,
    val dayIntervals: List<BarIntervalEntry> = emptyList(),
    val daySegments: List<DaySegmentItem> = emptyList(),
    val weekdayPattern: PatternSummary,
    val monthDayPattern: PatternSummary,
    val bars: List<StatsBarItem>,
    val maxBarOutageMinutes: Int,
    val maxBarScaleMinutes: Int = 1440,
    val averageBarOutageMinutes: Float,
    val defaultSelectedBarIndex: Int
) {
    val hasData: Boolean
        get() = trackedDaysCount > 0

    val hasScheduleChanges: Boolean
        get() = scheduleChangesCount > 0
}

/**
 * Pure domain statistics engine over local [DailyScheduleSnapshot] history,
 * supporting swipeable Day, Week, and Month pages with consistent per-period summaries.
 */
object ScheduleStatisticsCalculator {

    private val DAY_MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val FULL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /**
     * Convenience entry point returning the latest (current) page for [period].
     */
    fun calculate(
        allSnapshots: List<DailyScheduleSnapshot>,
        period: StatsPeriod,
        today: LocalDate,
        isEnglish: Boolean = false
    ): ScheduleStatisticsReport {
        val byDate = indexHistoricalSnapshots(allSnapshots, today)
        return when (period) {
            StatsPeriod.DAY -> calculateForDay(byDate, today, today, isEnglish)
            StatsPeriod.WEEK -> {
                val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                calculateForWeek(byDate, weekStart, today, isEnglish)
            }
            StatsPeriod.MONTH -> calculateForMonth(byDate, YearMonth.from(today), today, isEnglish)
        }
    }

    /**
     * Builds the ordered list of swipeable pages (oldest -> newest, with the current period last)
     * for horizontal browsing across days, weeks, or months.
     */
    fun buildPeriodPages(
        allSnapshots: List<DailyScheduleSnapshot>,
        period: StatsPeriod,
        today: LocalDate,
        isEnglish: Boolean = false
    ): List<ScheduleStatisticsReport> {
        val byDate = indexHistoricalSnapshots(allSnapshots, today)
        val earliestSaved = byDate.keys.minOrNull()

        return when (period) {
            StatsPeriod.DAY -> {
                val defaultStart = today.minusDays(6)
                val rawStart = if (earliestSaved != null && earliestSaved.isBefore(defaultStart)) {
                    earliestSaved
                } else {
                    defaultStart
                }
                val start = if (rawStart.isBefore(today.minusDays(89))) today.minusDays(89) else rawStart
                val pages = mutableListOf<ScheduleStatisticsReport>()
                var d = start
                while (!d.isAfter(today)) {
                    pages.add(calculateForDay(byDate, d, today, isEnglish))
                    d = d.plusDays(1)
                }
                pages
            }

            StatsPeriod.WEEK -> {
                val currentWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val defaultStart = currentWeekStart.minusWeeks(3)
                val earliestWeek = earliestSaved?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val rawStart = if (earliestWeek != null && earliestWeek.isBefore(defaultStart)) {
                    earliestWeek
                } else {
                    defaultStart
                }
                val start = if (rawStart.isBefore(currentWeekStart.minusWeeks(25))) {
                    currentWeekStart.minusWeeks(25)
                } else {
                    rawStart
                }
                val pages = mutableListOf<ScheduleStatisticsReport>()
                var ws = start
                while (!ws.isAfter(currentWeekStart)) {
                    pages.add(calculateForWeek(byDate, ws, today, isEnglish))
                    ws = ws.plusWeeks(1)
                }
                pages
            }

            StatsPeriod.MONTH -> {
                val currentMonth = YearMonth.from(today)
                val defaultStart = currentMonth.minusMonths(2)
                val earliestMonth = earliestSaved?.let { YearMonth.from(it) }
                val rawStart = if (earliestMonth != null && earliestMonth.isBefore(defaultStart)) {
                    earliestMonth
                } else {
                    defaultStart
                }
                val start = if (rawStart.isBefore(currentMonth.minusMonths(11))) {
                    currentMonth.minusMonths(11)
                } else {
                    rawStart
                }
                val pages = mutableListOf<ScheduleStatisticsReport>()
                var ym = start
                while (!ym.isAfter(currentMonth)) {
                    pages.add(calculateForMonth(byDate, ym, today, isEnglish))
                    ym = ym.plusMonths(1)
                }
                pages
            }
        }
    }

    fun calculateForDay(
        allSnapshots: List<DailyScheduleSnapshot>,
        targetDate: LocalDate,
        today: LocalDate,
        isEnglish: Boolean = false
    ): ScheduleStatisticsReport = calculateForDay(
        byDate = indexHistoricalSnapshots(allSnapshots, today),
        targetDate = targetDate,
        today = today,
        isEnglish = isEnglish
    )

    fun calculateForWeek(
        allSnapshots: List<DailyScheduleSnapshot>,
        weekStartMonday: LocalDate,
        today: LocalDate,
        isEnglish: Boolean = false
    ): ScheduleStatisticsReport = calculateForWeek(
        byDate = indexHistoricalSnapshots(allSnapshots, today),
        weekStartMonday = weekStartMonday.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
        today = today,
        isEnglish = isEnglish
    )

    fun calculateForMonth(
        allSnapshots: List<DailyScheduleSnapshot>,
        yearMonth: YearMonth,
        today: LocalDate,
        isEnglish: Boolean = false
    ): ScheduleStatisticsReport = calculateForMonth(
        byDate = indexHistoricalSnapshots(allSnapshots, today),
        yearMonth = yearMonth,
        today = today,
        isEnglish = isEnglish
    )

    private fun indexHistoricalSnapshots(
        allSnapshots: List<DailyScheduleSnapshot>,
        today: LocalDate
    ): LinkedHashMap<LocalDate, DailyScheduleSnapshot> {
        val byDate = LinkedHashMap<LocalDate, DailyScheduleSnapshot>()
        val ordered = allSnapshots.sortedWith(
            compareBy<DailyScheduleSnapshot> { it.dateIso }.thenBy { it.updatedAtEpochMs }
        )
        for (snap in ordered) {
            if (snap.totalDayMinutes <= 0) continue
            val d = runCatching { snap.date }.getOrNull() ?: continue
            if (!d.isAfter(today)) {
                byDate[d] = snap
            }
        }
        return byDate
    }

    private fun calculateForDay(
        byDate: Map<LocalDate, DailyScheduleSnapshot>,
        targetDate: LocalDate,
        today: LocalDate,
        isEnglish: Boolean
    ): ScheduleStatisticsReport {
        val snap = byDate[targetDate]
        val scoped = listOfNotNull(snap)
        val totalTracked = snap?.totalDayMinutes ?: 0
        val totalOutage = snap?.totalOutageMinutes ?: 0
        val totalPowerOn = (totalTracked - totalOutage).coerceAtLeast(0)
        val powerOffPct = if (totalTracked > 0) (totalOutage * 100f) / totalTracked else 0f
        val powerOnPct = if (totalTracked > 0) (100f - powerOffPct).coerceIn(0f, 100f) else 0f
        val windowStats = computeWindowDurationStats(scoped)
        val dayIntervals = snap?.outageWindows
            ?.filter { it.durationMinutes > 0 }
            ?.sortedBy { it.startMinute }
            ?.map { BarIntervalEntry(date = targetDate, window = it) }
            .orEmpty()

        // Contiguous Power ON / Power OFF segments spanning the full day (00:00..24:00)
        val daySegments = buildDaySegments(targetDate, snap)
        val bars = buildDaySegmentBars(targetDate, daySegments, today)
        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val maxBarOutage = maxOf(bars.maxOfOrNull { it.outageMinutes } ?: 0, 240)
        val maxSegmentScale = maxOf(daySegments.maxOfOrNull { it.durationMinutes } ?: 0, 240)

        val relTag = when (targetDate) {
            today -> RelativeDayTag.TODAY
            today.minusDays(1) -> RelativeDayTag.YESTERDAY
            else -> RelativeDayTag.NONE
        }

        val defaultSelected = bars.indexOfLast { it.outageMinutes > 0 }.takeIf { it >= 0 }
            ?: (bars.size - 1).coerceAtLeast(0)

        return ScheduleStatisticsReport(
            period = StatsPeriod.DAY,
            pageId = "day_$targetDate",
            periodLabel = targetDate.format(FULL_DATE_FMT),
            relativeDayTag = relTag,
            scopeStart = targetDate,
            scopeEnd = targetDate,
            referenceDate = today,
            totalOutageMinutes = totalOutage,
            totalPowerOnMinutes = totalPowerOn,
            totalTrackedMinutes = totalTracked,
            powerOnPercent = powerOnPct,
            powerOffPercent = powerOffPct,
            trackedDaysCount = scoped.size,
            totalSavedDaysCount = byDate.size,
            scheduleChangesCount = snap?.scheduleChangeCount ?: 0,
            powerOnDeltaMinutes = snap?.powerOnDeltaMinutes ?: 0,
            windowStats = windowStats,
            dayIntervals = dayIntervals,
            daySegments = daySegments,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
            maxBarScaleMinutes = maxSegmentScale,
            averageBarOutageMinutes = avgBarOutage,
            defaultSelectedBarIndex = defaultSelected
        )
    }

    private fun calculateForWeek(
        byDate: Map<LocalDate, DailyScheduleSnapshot>,
        weekStartMonday: LocalDate,
        today: LocalDate,
        isEnglish: Boolean
    ): ScheduleStatisticsReport {
        val weekEndSunday = weekStartMonday.plusDays(6)
        val scoped = (0L..6L).mapNotNull { offset ->
            val d = weekStartMonday.plusDays(offset)
            if (!d.isAfter(today)) byDate[d] else null
        }

        val totalTracked = scoped.sumOf { it.totalDayMinutes }
        val totalOutage = scoped.sumOf { it.totalOutageMinutes }
        val totalPowerOn = (totalTracked - totalOutage).coerceAtLeast(0)
        val powerOffPct = if (totalTracked > 0) (totalOutage * 100f) / totalTracked else 0f
        val powerOnPct = if (totalTracked > 0) (100f - powerOffPct).coerceIn(0f, 100f) else 0f
        val windowStats = computeWindowDurationStats(scoped)

        val bars = (0L..6L).map { offset ->
            val d = weekStartMonday.plusDays(offset)
            buildSingleDayBar(
                date = d,
                snapshot = if (!d.isAfter(today)) byDate[d] else null,
                today = today,
                isEnglish = isEnglish
            )
        }
        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val maxBarOutage = maxOf(bars.maxOfOrNull { it.outageMinutes } ?: 0, 240)
        val maxPairedScale = maxOf(
            bars.maxOfOrNull { maxOf(it.powerOnMinutes, it.outageMinutes) } ?: 0,
            1440
        )
        val defaultSelected = bars.indexOfLast { it.isToday && it.hasData }.takeIf { it >= 0 }
            ?: bars.indexOfLast { it.hasData }.takeIf { it >= 0 }
            ?: 0

        val prevWeekStart = weekStartMonday.minusWeeks(1)
        val prevScoped = (0L..6L).mapNotNull { offset ->
            val d = prevWeekStart.plusDays(offset)
            if (!d.isAfter(today)) byDate[d] else null
        }
        val prevTracked = prevScoped.size
        val prevTotalOutage = prevScoped.sumOf { it.totalOutageMinutes }
        val prevAvgOutage = if (prevTracked > 0) prevTotalOutage.toFloat() / prevTracked else 0f

        val periodLabel = "${weekStartMonday.format(DAY_MONTH_FMT)}–${weekEndSunday.format(DAY_MONTH_FMT)}"

        return ScheduleStatisticsReport(
            period = StatsPeriod.WEEK,
            pageId = "week_$weekStartMonday",
            periodLabel = periodLabel,
            relativeDayTag = RelativeDayTag.NONE,
            scopeStart = weekStartMonday,
            scopeEnd = weekEndSunday,
            referenceDate = today,
            totalOutageMinutes = totalOutage,
            totalPowerOnMinutes = totalPowerOn,
            totalTrackedMinutes = totalTracked,
            powerOnPercent = powerOnPct,
            powerOffPercent = powerOffPct,
            trackedDaysCount = scoped.size,
            totalSavedDaysCount = byDate.size,
            scheduleChangesCount = scoped.sumOf { it.scheduleChangeCount },
            previousPeriodTrackedDaysCount = prevTracked,
            previousPeriodAvgOutageMinutes = prevAvgOutage,
            windowStats = windowStats,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
            maxBarScaleMinutes = maxPairedScale,
            averageBarOutageMinutes = avgBarOutage,
            defaultSelectedBarIndex = defaultSelected
        )
    }

    private fun calculateForMonth(
        byDate: Map<LocalDate, DailyScheduleSnapshot>,
        yearMonth: YearMonth,
        today: LocalDate,
        isEnglish: Boolean
    ): ScheduleStatisticsReport {
        val monthStart = yearMonth.atDay(1)
        val monthEnd = yearMonth.atEndOfMonth()
        val length = yearMonth.lengthOfMonth()

        val scoped = (1..length).mapNotNull { dom ->
            val d = yearMonth.atDay(dom)
            if (!d.isAfter(today)) byDate[d] else null
        }

        val prevMonth = yearMonth.minusMonths(1)
        val prevLength = prevMonth.lengthOfMonth()
        val prevScoped = (1..prevLength).mapNotNull { dom ->
            val d = prevMonth.atDay(dom)
            if (!d.isAfter(today)) byDate[d] else null
        }
        val prevTracked = prevScoped.size
        val prevTotalOutage = prevScoped.sumOf { it.totalOutageMinutes }
        val prevAvgOutage = if (prevTracked > 0) prevTotalOutage.toFloat() / prevTracked else 0f

        val totalTracked = scoped.sumOf { it.totalDayMinutes }
        val totalOutage = scoped.sumOf { it.totalOutageMinutes }
        val totalPowerOn = (totalTracked - totalOutage).coerceAtLeast(0)
        val powerOffPct = if (totalTracked > 0) (totalOutage * 100f) / totalTracked else 0f
        val powerOnPct = if (totalTracked > 0) (100f - powerOffPct).coerceIn(0f, 100f) else 0f
        val windowStats = computeWindowDurationStats(scoped)

        // One slim paired (power-on / power-off) bar entry per calendar day in the month (1..28/31)
        val bars = (1..length).map { dom ->
            val d = yearMonth.atDay(dom)
            buildSingleDayBar(
                date = d,
                snapshot = if (!d.isAfter(today)) byDate[d] else null,
                today = today,
                isEnglish = isEnglish,
                shortLabelOverride = dom.toString()
            )
        }
        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val maxBarOutage = maxOf(bars.maxOfOrNull { it.outageMinutes } ?: 0, 240)
        val maxPairedScale = maxOf(
            bars.maxOfOrNull { maxOf(it.powerOnMinutes, it.outageMinutes) } ?: 0,
            1440
        )
        val defaultSelected = bars.indexOfLast { it.isToday && it.hasData }.takeIf { it >= 0 }
            ?: bars.indexOfLast { it.hasData }.takeIf { it >= 0 }
            ?: 0

        return ScheduleStatisticsReport(
            period = StatsPeriod.MONTH,
            pageId = "month_$yearMonth",
            periodLabel = formatMonthYear(yearMonth, isEnglish),
            relativeDayTag = RelativeDayTag.NONE,
            scopeStart = monthStart,
            scopeEnd = monthEnd,
            referenceDate = today,
            totalOutageMinutes = totalOutage,
            totalPowerOnMinutes = totalPowerOn,
            totalTrackedMinutes = totalTracked,
            powerOnPercent = powerOnPct,
            powerOffPercent = powerOffPct,
            trackedDaysCount = scoped.size,
            totalSavedDaysCount = byDate.size,
            scheduleChangesCount = scoped.sumOf { it.scheduleChangeCount },
            previousPeriodTrackedDaysCount = prevTracked,
            previousPeriodAvgOutageMinutes = prevAvgOutage,
            windowStats = windowStats,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
            maxBarScaleMinutes = maxPairedScale,
            averageBarOutageMinutes = avgBarOutage,
            defaultSelectedBarIndex = defaultSelected
        )
    }

    /**
     * Splits a day's snapshot into contiguous alternating Power ON and Power OFF segments
     * spanning `0..totalDayMinutes`.
     */
    fun buildDaySegments(
        date: LocalDate,
        snapshot: DailyScheduleSnapshot?
    ): List<DaySegmentItem> {
        if (snapshot == null) return emptyList()
        val dayLen = snapshot.totalDayMinutes.coerceAtLeast(1)
        val rawWindows = snapshot.outageWindows
            .mapNotNull { w ->
                val s = w.startMinute.coerceIn(0, dayLen)
                val e = w.endMinute.coerceIn(s, dayLen)
                if (e > s) OutageWindow(s, e) else null
            }
            .sortedBy { it.startMinute }

        // Merge overlapping or contiguous outage windows cleanly
        val mergedOff = mutableListOf<OutageWindow>()
        for (w in rawWindows) {
            val prev = mergedOff.lastOrNull()
            if (prev != null && w.startMinute <= prev.endMinute) {
                mergedOff[mergedOff.lastIndex] = OutageWindow(prev.startMinute, maxOf(prev.endMinute, w.endMinute))
            } else {
                mergedOff.add(w)
            }
        }

        val result = mutableListOf<DaySegmentItem>()
        var cursor = 0
        var segIdx = 0
        for (off in mergedOff) {
            if (off.startMinute > cursor) {
                result.add(
                    DaySegmentItem(
                        id = "${date}_seg_${segIdx++}",
                        date = date,
                        startMinute = cursor,
                        endMinute = off.startMinute,
                        isPowerOn = true
                    )
                )
            }
            result.add(
                DaySegmentItem(
                    id = "${date}_seg_${segIdx++}",
                    date = date,
                    startMinute = off.startMinute,
                    endMinute = off.endMinute,
                    isPowerOn = false
                )
            )
            cursor = off.endMinute
        }
        if (cursor < dayLen) {
            result.add(
                DaySegmentItem(
                    id = "${date}_seg_${segIdx++}",
                    date = date,
                    startMinute = cursor,
                    endMinute = dayLen,
                    isPowerOn = true
                )
            )
        }
        return result
    }

    private fun buildDaySegmentBars(
        date: LocalDate,
        segments: List<DaySegmentItem>,
        today: LocalDate
    ): List<StatsBarItem> {
        if (segments.isEmpty()) {
            // Balanced 6-slot placeholder when this day has no saved history yet
            return (0 until 6).map { blockIdx ->
                val startH = blockIdx * 4
                val endH = (blockIdx + 1) * 4
                StatsBarItem(
                    id = "${date}_empty_$blockIdx",
                    startDate = date,
                    endDate = date,
                    shortLabel = "%02d–%02d".format(startH, endH),
                    fullDateLabel = "${date.format(DAY_MONTH_FMT)} · %02d:00–%02d:00".format(startH, endH),
                    outageMinutes = 0,
                    powerOnMinutes = 0,
                    totalMinutes = 0,
                    outageCount = 0,
                    windowStats = WindowDurationStats(),
                    intervals = emptyList(),
                    trackedDaysInBar = 0,
                    hasData = false,
                    isToday = date == today
                )
            }
        }

        return segments.map { seg ->
            val dur = seg.durationMinutes
            val outageMin = if (seg.isPowerOn) 0 else dur
            val powerOnMin = if (seg.isPowerOn) dur else 0
            val offIntervals = if (seg.isPowerOn) {
                emptyList()
            } else {
                listOf(BarIntervalEntry(date = date, window = OutageWindow(seg.startMinute, seg.endMinute)))
            }
            StatsBarItem(
                id = seg.id,
                startDate = date,
                endDate = date,
                shortLabel = seg.formatCompactLabel(),
                fullDateLabel = seg.formatRange(),
                outageMinutes = outageMin,
                powerOnMinutes = powerOnMin,
                totalMinutes = dur,
                outageCount = if (seg.isPowerOn) 0 else 1,
                windowStats = if (seg.isPowerOn) {
                    WindowDurationStats()
                } else {
                    WindowDurationStats(outageCount = 1, minMinutes = dur, avgMinutes = dur, maxMinutes = dur)
                },
                intervals = offIntervals,
                trackedDaysInBar = 1,
                hasData = true,
                isToday = date == today
            )
        }
    }

    /**
     * Computes min, average, and max single outage window duration across [snapshots],
     * automatically merging midnight-spanning windows across consecutive calendar days
     * (e.g. `22:00–24:00` on Day D followed by `00:00–02:00` on Day D+1 → single 240-min window).
     */
    fun computeWindowDurationStats(snapshots: List<DailyScheduleSnapshot>): WindowDurationStats {
        if (snapshots.isEmpty()) return WindowDurationStats()

        val sorted = snapshots
            .mapNotNull { snap ->
                if (snap.totalDayMinutes <= 0) return@mapNotNull null
                val d = runCatching { snap.date }.getOrNull() ?: return@mapNotNull null
                d to snap
            }
            .sortedBy { it.first }
        val continuousDurations = mutableListOf<Int>()

        var pendingCarryDate: LocalDate? = null
        var pendingCarryDuration = 0

        for ((date, snap) in sorted) {
            val validWindows = snap.outageWindows
                .filter { it.durationMinutes > 0 }
                .sortedBy { it.startMinute }

            if (pendingCarryDate != null && date != pendingCarryDate.plusDays(1)) {
                continuousDurations.add(pendingCarryDuration)
                pendingCarryDate = null
                pendingCarryDuration = 0
            }

            if (validWindows.isEmpty()) {
                if (pendingCarryDate != null) {
                    continuousDurations.add(pendingCarryDuration)
                    pendingCarryDate = null
                    pendingCarryDuration = 0
                }
                continue
            }

            for ((index, window) in validWindows.withIndex()) {
                val dur = window.durationMinutes
                val isFirstOfDay = index == 0
                val isLastOfDay = index == validWindows.lastIndex
                val startsAtMidnight = window.startMinute == 0
                val endsAtMidnight = window.endMinute >= snap.totalDayMinutes

                var effectiveDur = dur
                if (isFirstOfDay && startsAtMidnight && pendingCarryDate != null) {
                    effectiveDur += pendingCarryDuration
                    pendingCarryDate = null
                    pendingCarryDuration = 0
                } else if (isFirstOfDay && pendingCarryDate != null) {
                    continuousDurations.add(pendingCarryDuration)
                    pendingCarryDate = null
                    pendingCarryDuration = 0
                }

                if (isLastOfDay && endsAtMidnight) {
                    pendingCarryDate = date
                    pendingCarryDuration = effectiveDur
                } else {
                    continuousDurations.add(effectiveDur)
                }
            }
        }

        if (pendingCarryDate != null && pendingCarryDuration > 0) {
            continuousDurations.add(pendingCarryDuration)
        }

        if (continuousDurations.isEmpty()) return WindowDurationStats()

        val minMin = continuousDurations.min()
        val maxMin = continuousDurations.max()
        val avgMin = (continuousDurations.sum().toDouble() / continuousDurations.size.toDouble()).roundToInt()

        return WindowDurationStats(
            outageCount = continuousDurations.size,
            minMinutes = minMin,
            avgMinutes = avgMin,
            maxMinutes = maxMin
        )
    }

    fun computeWeekdayPattern(snapshots: List<DailyScheduleSnapshot>): PatternSummary {
        val valid = snapshots.mapNotNull { snap ->
            if (snap.totalDayMinutes <= 0) return@mapNotNull null
            val d = runCatching { snap.date }.getOrNull() ?: return@mapNotNull null
            d to snap
        }
        if (valid.isEmpty()) return PatternSummary()
        val grouped = valid.groupBy { it.first.dayOfWeek.value }
        val buckets = grouped.entries
            .sortedBy { it.key }
            .map { (dayNum, list) ->
                val total = list.sumOf { it.second.totalOutageMinutes }
                val avg = (total.toDouble() / list.size.toDouble()).roundToInt()
                PatternRankInsight(
                    key = dayNum,
                    avgOutageMinutes = avg,
                    totalOutageMinutes = total,
                    sampleDays = list.size
                )
            }
        val least = buckets.minWithOrNull(compareBy<PatternRankInsight> { it.avgOutageMinutes }.thenBy { it.key })
        val most = buckets.maxWithOrNull(compareBy<PatternRankInsight> { it.avgOutageMinutes }.thenByDescending { -it.key })
        return PatternSummary(leastOutage = least, mostOutage = most, buckets = buckets)
    }

    fun computeMonthDayPattern(snapshots: List<DailyScheduleSnapshot>): PatternSummary {
        val valid = snapshots.mapNotNull { snap ->
            if (snap.totalDayMinutes <= 0) return@mapNotNull null
            val d = runCatching { snap.date }.getOrNull() ?: return@mapNotNull null
            d to snap
        }
        if (valid.isEmpty()) return PatternSummary()
        val grouped = valid.groupBy { it.first.dayOfMonth }
        val buckets = grouped.entries
            .sortedBy { it.key }
            .map { (dayOfMonth, list) ->
                val total = list.sumOf { it.second.totalOutageMinutes }
                val avg = (total.toDouble() / list.size.toDouble()).roundToInt()
                PatternRankInsight(
                    key = dayOfMonth,
                    avgOutageMinutes = avg,
                    totalOutageMinutes = total,
                    sampleDays = list.size
                )
            }
        val least = buckets.minWithOrNull(compareBy<PatternRankInsight> { it.avgOutageMinutes }.thenBy { it.key })
        val most = buckets.maxWithOrNull(compareBy<PatternRankInsight> { it.avgOutageMinutes }.thenByDescending { -it.key })
        return PatternSummary(leastOutage = least, mostOutage = most, buckets = buckets)
    }

    private fun buildSingleDayBar(
        date: LocalDate,
        snapshot: DailyScheduleSnapshot?,
        today: LocalDate,
        isEnglish: Boolean,
        shortLabelOverride: String? = null
    ): StatsBarItem {
        val shortLabel = shortLabelOverride ?: shortWeekdayLabel(date.dayOfWeek, isEnglish)
        val fullDate = date.format(FULL_DATE_FMT)
        if (snapshot == null) {
            return StatsBarItem(
                id = date.toString(),
                startDate = date,
                endDate = date,
                shortLabel = shortLabel,
                fullDateLabel = fullDate,
                outageMinutes = 0,
                powerOnMinutes = 0,
                totalMinutes = 0,
                outageCount = 0,
                windowStats = WindowDurationStats(),
                intervals = emptyList(),
                trackedDaysInBar = 0,
                hasData = false,
                isToday = date == today
            )
        }

        val validWindows = snapshot.outageWindows
            .filter { it.durationMinutes > 0 }
            .sortedBy { it.startMinute }
        val stats = computeWindowDurationStats(listOf(snapshot))
        return StatsBarItem(
            id = date.toString(),
            startDate = date,
            endDate = date,
            shortLabel = shortLabel,
            fullDateLabel = fullDate,
            outageMinutes = snapshot.totalOutageMinutes,
            powerOnMinutes = snapshot.totalPowerOnMinutes,
            totalMinutes = snapshot.totalDayMinutes,
            outageCount = stats.outageCount,
            windowStats = stats,
            intervals = validWindows.map { BarIntervalEntry(date = date, window = it) },
            trackedDaysInBar = 1,
            hasData = true,
            isToday = date == today
        )
    }

    fun formatMonthYear(yearMonth: YearMonth, isEnglish: Boolean): String {
        val monthName = if (isEnglish) {
            when (yearMonth.monthValue) {
                1 -> "January"
                2 -> "February"
                3 -> "March"
                4 -> "April"
                5 -> "May"
                6 -> "June"
                7 -> "July"
                8 -> "August"
                9 -> "September"
                10 -> "October"
                11 -> "November"
                else -> "December"
            }
        } else {
            when (yearMonth.monthValue) {
                1 -> "Січень"
                2 -> "Лютий"
                3 -> "Березень"
                4 -> "Квітень"
                5 -> "Травень"
                6 -> "Червень"
                7 -> "Липень"
                8 -> "Серпень"
                9 -> "Вересень"
                10 -> "Жовтень"
                11 -> "Листопад"
                else -> "Грудень"
            }
        }
        return "$monthName ${yearMonth.year}"
    }

    fun shortWeekdayLabel(dayOfWeek: DayOfWeek, isEnglish: Boolean): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> if (isEnglish) "Mon" else "Пн"
        DayOfWeek.TUESDAY -> if (isEnglish) "Tue" else "Вт"
        DayOfWeek.WEDNESDAY -> if (isEnglish) "Wed" else "Ср"
        DayOfWeek.THURSDAY -> if (isEnglish) "Thu" else "Чт"
        DayOfWeek.FRIDAY -> if (isEnglish) "Fri" else "Пт"
        DayOfWeek.SATURDAY -> if (isEnglish) "Sat" else "Сб"
        DayOfWeek.SUNDAY -> if (isEnglish) "Sun" else "Нд"
    }

    fun shortWeekdayLabel(dayValue: Int, isEnglish: Boolean): String =
        shortWeekdayLabel(DayOfWeek.of(dayValue.coerceIn(1, 7)), isEnglish)

    /**
     * Formats a day-of-month within [scopeStart]'s month cleanly as `dd.MM`
     * (clamping out-of-range days to valid calendar bounds, with no ordinal suffixes).
     */
    fun formatMonthDayDate(scopeStart: LocalDate, dayOfMonth: Int): String {
        val ym = YearMonth.from(scopeStart)
        val clampedDay = dayOfMonth.coerceIn(1, ym.lengthOfMonth())
        return ym.atDay(clampedDay).format(DAY_MONTH_FMT)
    }

    fun formatDuration(minutes: Int, isEnglish: Boolean): String {
        val safe = minutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return if (isEnglish) {
            when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        } else {
            when {
                h > 0 && m > 0 -> "$h год $m хв"
                h > 0 -> "$h год"
                else -> "$m хв"
            }
        }
    }

    fun formatCompactHours(minutes: Int, isEnglish: Boolean): String {
        val hours = minutes.coerceAtLeast(0) / 60.0
        val rounded = (hours * 10.0).roundToInt() / 10.0
        val text = if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            "%.1f".format(java.util.Locale.US, rounded)
        }
        return if (isEnglish) "${text}h" else "$text год"
    }
}
