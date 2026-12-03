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
        get() = leastOutage != null && mostOutage != null && buckets.size >= 2
}

/**
 * A single clickable bar in the statistics chart:
 * - DAY mode: a 4-hour block of the selected day (`00–04` .. `20–24`)
 * - WEEK mode: a calendar day (`Mon`..`Sun`) of the selected week
 * - MONTH mode: a 5-day calendar bucket (`1–5` .. `26–31`) of the selected month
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
    val windowStats: WindowDurationStats,
    val dayIntervals: List<BarIntervalEntry> = emptyList(),
    val weekdayPattern: PatternSummary,
    val monthDayPattern: PatternSummary,
    val bars: List<StatsBarItem>,
    val maxBarOutageMinutes: Int,
    val averageBarOutageMinutes: Float,
    val defaultSelectedBarIndex: Int
) {
    val hasData: Boolean
        get() = trackedDaysCount > 0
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
        for (snap in allSnapshots.sortedBy { it.dateIso }) {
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

        // 6 four-hour time-of-day bars (00–04 .. 20–24) for the active day
        val bars = buildDayTimeBlockBars(targetDate, snap, today)
        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val maxBarOutage = maxOf(bars.maxOfOrNull { it.outageMinutes } ?: 0, 240)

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
            windowStats = windowStats,
            dayIntervals = dayIntervals,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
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
        val defaultSelected = bars.indexOfLast { it.isToday && it.hasData }.takeIf { it >= 0 }
            ?: bars.indexOfLast { it.hasData }.takeIf { it >= 0 }
            ?: 0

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
            windowStats = windowStats,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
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

        val totalTracked = scoped.sumOf { it.totalDayMinutes }
        val totalOutage = scoped.sumOf { it.totalOutageMinutes }
        val totalPowerOn = (totalTracked - totalOutage).coerceAtLeast(0)
        val powerOffPct = if (totalTracked > 0) (totalOutage * 100f) / totalTracked else 0f
        val powerOnPct = if (totalTracked > 0) (100f - powerOffPct).coerceIn(0f, 100f) else 0f
        val windowStats = computeWindowDurationStats(scoped)

        // 6 calendar buckets covering the full month: 1–5, 6–10, 11–15, 16–20, 21–25, 26–end
        val bucketRanges = listOf(
            1 to 5,
            6 to 10,
            11 to 15,
            16 to 20,
            21 to 25,
            26 to length
        )
        val bars = bucketRanges.mapIndexed { idx, (startDom, endDom) ->
            val bStart = yearMonth.atDay(startDom)
            val bEnd = yearMonth.atDay(endDom)
            val snaps = (startDom..endDom).mapNotNull { dom ->
                val d = yearMonth.atDay(dom)
                if (!d.isAfter(today)) byDate[d] else null
            }
            buildBucketBar(
                id = "month_${yearMonth}_b$idx",
                startDate = bStart,
                endDate = bEnd,
                snapshots = snaps,
                today = today
            )
        }
        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val maxBarOutage = maxOf(bars.maxOfOrNull { it.outageMinutes } ?: 0, 480)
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
            windowStats = windowStats,
            weekdayPattern = computeWeekdayPattern(scoped),
            monthDayPattern = computeMonthDayPattern(scoped),
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
            averageBarOutageMinutes = avgBarOutage,
            defaultSelectedBarIndex = defaultSelected
        )
    }

    private fun buildDayTimeBlockBars(
        date: LocalDate,
        snapshot: DailyScheduleSnapshot?,
        today: LocalDate
    ): List<StatsBarItem> {
        val validWindows = snapshot?.outageWindows
            ?.filter { it.durationMinutes > 0 }
            ?.sortedBy { it.startMinute }
            .orEmpty()

        return (0 until 6).map { blockIdx ->
            val blockStartMin = blockIdx * 240
            val blockEndMin = (blockIdx + 1) * 240
            val startH = blockIdx * 4
            val endH = (blockIdx + 1) * 4
            val shortLabel = "%02d–%02d".format(startH, endH)
            val fullLabel = "${date.format(DAY_MONTH_FMT)} · %02d:00–%02d:00".format(startH, endH)

            if (snapshot == null) {
                StatsBarItem(
                    id = "${date}_block_$blockIdx",
                    startDate = date,
                    endDate = date,
                    shortLabel = shortLabel,
                    fullDateLabel = fullLabel,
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
            } else {
                val overlapping = validWindows.mapNotNull { w ->
                    val s = maxOf(w.startMinute, blockStartMin)
                    val e = minOf(w.endMinute, blockEndMin)
                    if (e > s) w to (e - s) else null
                }
                val blockOutageMin = overlapping.sumOf { it.second }.coerceIn(0, 240)
                val blockOnMin = (240 - blockOutageMin).coerceAtLeast(0)
                val fullMatchingWindows = overlapping.map { it.first }
                val blockDurations = fullMatchingWindows.map { it.durationMinutes }
                val blockWindowStats = if (blockDurations.isEmpty()) {
                    WindowDurationStats()
                } else {
                    WindowDurationStats(
                        outageCount = blockDurations.size,
                        minMinutes = blockDurations.min(),
                        avgMinutes = (blockDurations.sum().toDouble() / blockDurations.size).roundToInt(),
                        maxMinutes = blockDurations.max()
                    )
                }

                StatsBarItem(
                    id = "${date}_block_$blockIdx",
                    startDate = date,
                    endDate = date,
                    shortLabel = shortLabel,
                    fullDateLabel = fullLabel,
                    outageMinutes = blockOutageMin,
                    powerOnMinutes = blockOnMin,
                    totalMinutes = 240,
                    outageCount = fullMatchingWindows.size,
                    windowStats = blockWindowStats,
                    intervals = fullMatchingWindows.map { BarIntervalEntry(date = date, window = it) },
                    trackedDaysInBar = 1,
                    hasData = true,
                    isToday = date == today
                )
            }
        }
    }

    /**
     * Computes min, average, and max single outage window duration across [snapshots],
     * automatically merging midnight-spanning windows across consecutive calendar days
     * (e.g. `22:00–24:00` on Day D followed by `00:00–02:00` on Day D+1 → single 240-min window).
     */
    fun computeWindowDurationStats(snapshots: List<DailyScheduleSnapshot>): WindowDurationStats {
        if (snapshots.isEmpty()) return WindowDurationStats()

        val sorted = snapshots.sortedBy { it.dateIso }
        val continuousDurations = mutableListOf<Int>()

        var pendingCarryDate: LocalDate? = null
        var pendingCarryDuration = 0

        for (snap in sorted) {
            val date = snap.date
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
        if (snapshots.isEmpty()) return PatternSummary()
        val grouped = snapshots.groupBy { it.date.dayOfWeek.value }
        val buckets = grouped.entries
            .sortedBy { it.key }
            .map { (dayNum, list) ->
                val total = list.sumOf { it.totalOutageMinutes }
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
        if (snapshots.isEmpty()) return PatternSummary()
        val grouped = snapshots.groupBy { it.date.dayOfMonth }
        val buckets = grouped.entries
            .sortedBy { it.key }
            .map { (dayOfMonth, list) ->
                val total = list.sumOf { it.totalOutageMinutes }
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
        isEnglish: Boolean
    ): StatsBarItem {
        val shortLabel = shortWeekdayLabel(date.dayOfWeek, isEnglish)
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

    private fun buildBucketBar(
        id: String,
        startDate: LocalDate,
        endDate: LocalDate,
        snapshots: List<DailyScheduleSnapshot>,
        today: LocalDate
    ): StatsBarItem {
        val shortLabel = "${startDate.dayOfMonth}–${endDate.dayOfMonth}"
        val fullDate = "${startDate.format(DAY_MONTH_FMT)}–${endDate.format(DAY_MONTH_FMT)}"
        val containsToday = !today.isBefore(startDate) && !today.isAfter(endDate)

        if (snapshots.isEmpty()) {
            return StatsBarItem(
                id = id,
                startDate = startDate,
                endDate = endDate,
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
                isToday = containsToday
            )
        }

        val sorted = snapshots.sortedBy { it.dateIso }
        val totalMin = sorted.sumOf { it.totalDayMinutes }
        val outageMin = sorted.sumOf { it.totalOutageMinutes }
        val onMin = (totalMin - outageMin).coerceAtLeast(0)
        val stats = computeWindowDurationStats(sorted)
        val intervals = sorted.flatMap { snap ->
            snap.outageWindows
                .filter { it.durationMinutes > 0 }
                .sortedBy { it.startMinute }
                .map { BarIntervalEntry(date = snap.date, window = it) }
        }

        return StatsBarItem(
            id = id,
            startDate = startDate,
            endDate = endDate,
            shortLabel = shortLabel,
            fullDateLabel = fullDate,
            outageMinutes = outageMin,
            powerOnMinutes = onMin,
            totalMinutes = totalMin,
            outageCount = stats.outageCount,
            windowStats = stats,
            intervals = intervals,
            trackedDaysInBar = sorted.size,
            hasData = true,
            isToday = containsToday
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
