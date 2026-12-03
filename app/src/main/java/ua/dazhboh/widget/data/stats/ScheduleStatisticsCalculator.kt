package ua.dazhboh.widget.data.stats

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class StatsPeriod {
    DAY,
    WEEK,
    MONTH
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
 * A single clickable bar in the statistics chart (1 day in DAY/WEEK, or a 5-day bucket in MONTH),
 * containing all drill-down details shown in the Selected Bar Detail Card.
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
    val referenceDate: LocalDate,
    val totalOutageMinutes: Int,
    val totalPowerOnMinutes: Int,
    val totalTrackedMinutes: Int,
    val powerOnPercent: Float,
    val powerOffPercent: Float,
    val trackedDaysCount: Int,
    val totalSavedDaysCount: Int,
    val windowStats: WindowDurationStats,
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
 * Pure domain statistics engine over local [DailyScheduleSnapshot] history.
 */
object ScheduleStatisticsCalculator {

    private val DAY_MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
    private val FULL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun calculate(
        allSnapshots: List<DailyScheduleSnapshot>,
        period: StatsPeriod,
        today: LocalDate,
        isEnglish: Boolean = false
    ): ScheduleStatisticsReport {
        // Deduplicate & sort chronologically; ignore future dates beyond today for historical stats
        val byDate = LinkedHashMap<LocalDate, DailyScheduleSnapshot>()
        for (snap in allSnapshots.sortedBy { it.dateIso }) {
            val d = runCatching { snap.date }.getOrNull() ?: continue
            if (!d.isAfter(today)) {
                byDate[d] = snap
            }
        }
        val historicalSnapshots = byDate.values.toList()

        val (scopeStart, scopeEnd) = when (period) {
            StatsPeriod.DAY -> today to today
            StatsPeriod.WEEK -> today.minusDays(6) to today
            StatsPeriod.MONTH -> today.minusDays(29) to today
        }

        val scopedSnapshots = historicalSnapshots.filter { snap ->
            val d = snap.date
            !d.isBefore(scopeStart) && !d.isAfter(scopeEnd)
        }

        val totalTrackedMinutes = scopedSnapshots.sumOf { it.totalDayMinutes }
        val totalOutageMinutes = scopedSnapshots.sumOf { it.totalOutageMinutes }
        val totalPowerOnMinutes = (totalTrackedMinutes - totalOutageMinutes).coerceAtLeast(0)

        val powerOffPercent = if (totalTrackedMinutes > 0) {
            (totalOutageMinutes * 100f) / totalTrackedMinutes.toFloat()
        } else {
            0f
        }
        val powerOnPercent = if (totalTrackedMinutes > 0) {
            (100f - powerOffPercent).coerceIn(0f, 100f)
        } else {
            0f
        }

        val windowStats = computeWindowDurationStats(scopedSnapshots)

        // Pattern analysis uses the active period's snapshots (or full saved history when viewing single Day)
        val patternSource = if (period == StatsPeriod.DAY && historicalSnapshots.size > scopedSnapshots.size) {
            historicalSnapshots
        } else {
            scopedSnapshots
        }
        val weekdayPattern = computeWeekdayPattern(patternSource)
        val monthDayPattern = computeMonthDayPattern(patternSource)

        val bars = buildBars(
            period = period,
            today = today,
            byDate = byDate,
            isEnglish = isEnglish
        )

        val barsWithData = bars.filter { it.hasData }
        val avgBarOutage = if (barsWithData.isNotEmpty()) {
            barsWithData.sumOf { it.outageMinutes }.toFloat() / barsWithData.size.toFloat()
        } else {
            0f
        }
        val rawMaxBar = bars.maxOfOrNull { it.outageMinutes } ?: 0
        val minChartScale = when (period) {
            StatsPeriod.DAY -> 240
            StatsPeriod.WEEK -> 240
            StatsPeriod.MONTH -> 480
        }
        val maxBarOutage = maxOf(rawMaxBar, minChartScale)

        val defaultSelected = bars.indexOfLast { it.isToday && it.hasData }
            .takeIf { it >= 0 }
            ?: bars.indexOfLast { it.hasData }.takeIf { it >= 0 }
            ?: (bars.size - 1).coerceAtLeast(0)

        return ScheduleStatisticsReport(
            period = period,
            referenceDate = today,
            totalOutageMinutes = totalOutageMinutes,
            totalPowerOnMinutes = totalPowerOnMinutes,
            totalTrackedMinutes = totalTrackedMinutes,
            powerOnPercent = powerOnPercent,
            powerOffPercent = powerOffPercent,
            trackedDaysCount = scopedSnapshots.size,
            totalSavedDaysCount = historicalSnapshots.size,
            windowStats = windowStats,
            weekdayPattern = weekdayPattern,
            monthDayPattern = monthDayPattern,
            bars = bars,
            maxBarOutageMinutes = maxBarOutage,
            averageBarOutageMinutes = avgBarOutage,
            defaultSelectedBarIndex = defaultSelected
        )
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

            // If this snapshot is NOT the exact next day after a midnight-ending window, flush pending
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

    private fun buildBars(
        period: StatsPeriod,
        today: LocalDate,
        byDate: Map<LocalDate, DailyScheduleSnapshot>,
        isEnglish: Boolean
    ): List<StatsBarItem> = when (period) {
        StatsPeriod.DAY -> {
            listOf(buildSingleDayBar(today, byDate[today], today, isEnglish, useDateAsShortLabel = true))
        }
        StatsPeriod.WEEK -> {
            (6L downTo 0L).map { offset ->
                val d = today.minusDays(offset)
                buildSingleDayBar(d, byDate[d], today, isEnglish, useDateAsShortLabel = false)
            }
        }
        StatsPeriod.MONTH -> {
            // 6 contiguous 5-day buckets covering the last 30 days ending on today
            val startOf30 = today.minusDays(29)
            (0 until 6).map { bucketIdx ->
                val bStart = startOf30.plusDays(bucketIdx * 5L)
                val bEnd = bStart.plusDays(4L)
                val snaps = (0L..4L).mapNotNull { delta -> byDate[bStart.plusDays(delta)] }
                buildBucketBar(
                    bucketIdx = bucketIdx,
                    startDate = bStart,
                    endDate = bEnd,
                    snapshots = snaps,
                    today = today
                )
            }
        }
    }

    private fun buildSingleDayBar(
        date: LocalDate,
        snapshot: DailyScheduleSnapshot?,
        today: LocalDate,
        isEnglish: Boolean,
        useDateAsShortLabel: Boolean
    ): StatsBarItem {
        val shortLabel = if (useDateAsShortLabel) {
            date.format(DAY_MONTH_FMT)
        } else {
            shortWeekdayLabel(date.dayOfWeek, isEnglish)
        }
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
        bucketIdx: Int,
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
                id = "month_bucket_$bucketIdx",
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
            id = "month_bucket_$bucketIdx",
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
