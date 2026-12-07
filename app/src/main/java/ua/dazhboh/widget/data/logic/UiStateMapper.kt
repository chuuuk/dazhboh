package ua.dazhboh.widget.data.logic

import ua.dazhboh.widget.data.model.Countdown
import ua.dazhboh.widget.data.model.DisplayInterval
import ua.dazhboh.widget.data.model.NextInfo
import ua.dazhboh.widget.data.model.Palettes
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.State
import ua.dazhboh.widget.data.model.StripSegment
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.model.WidgetUiState
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

data class UiStrings(
    val noSchedule: String = "Графіка ще немає",
    val formatChanged: String = "Джерело змінило формат",
    val countdownToOff: String = "до вимкнення",
    val countdownToOn: String = "до увімкнення",
    val countdownToEndOfDay: String = "до кінця доби",
    val todayPrefix: String = "Сьогодні",
    val tomorrowPrefix: String = "Завтра",
    val notPublished: String = "Графік не сформований",
    val allDayOn: String = "світло весь день",
    val allDayOff: String = "без світла весь день",
    val isEnglish: Boolean = false
) {
    fun formatDuration(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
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

    fun formatOutageTotal(totalMinutes: Int, includeZero: Boolean = false): String {
        val safeMinutes = totalMinutes.coerceAtLeast(0)
        if (safeMinutes == 0 && !includeZero) return ""
        val h = safeMinutes / 60
        val m = safeMinutes % 60
        return if (isEnglish) {
            when {
                m == 0 -> "Outages: ${h}h"
                m == 30 -> "Outages: ${h}.5h"
                h > 0 -> "Outages: ${h}h ${m}m"
                else -> "Outages: ${m}m"
            }
        } else {
            when {
                m == 0 -> "Без світла: $h год"
                m == 30 -> "Без світла: $h,5 год"
                h > 0 -> "Без світла: $h год $m хв"
                else -> "Без світла: $m хв"
            }
        }
    }

    companion object {
        val UK = UiStrings()
        val EN = UiStrings(
            noSchedule = "No schedule yet",
            formatChanged = "Source changed format",
            countdownToOff = "until power off",
            countdownToOn = "until power on",
            countdownToEndOfDay = "until end of day",
            todayPrefix = "Today",
            tomorrowPrefix = "Tomorrow",
            notPublished = "Schedule not formed",
            allDayOn = "power all day",
            allDayOff = "no power all day",
            isEnglish = true
        )
    }
}

object UiStateMapper {

    fun mapToUiState(
        schedule: ScheduleBundle?,
        emergency: Boolean,
        now: Instant,
        zone: ZoneId = TimeUtils.KYIV_ZONE,
        isConfigured: Boolean = true,
        isStale: Boolean = false,
        queueName: String = "",
        strings: UiStrings = UiStrings.UK,
        themeMode: WidgetThemeMode = WidgetThemeMode.DYNAMIC,
        isSystemDark: Boolean = false
    ): WidgetUiState {
        if (!isConfigured) {
            val kind = State.NOT_CONFIGURED
            return WidgetUiState(
                kind = kind,
                palette = Palettes.resolvePalette(themeMode, kind, isSystemDark),
                current = null,
                next = NextInfo.NotPublished,
                countdown = null,
                progress = 0f,
                dayStrip = emptyList(),
                markerFraction = 0f,
                markerTimeLabel = TimeUtils.formatKyivTime(now),
                todayLine = strings.noSchedule,
                tomorrowLine = "",
                updatedAt = TimeUtils.formatKyivTime(now),
                stale = false,
                queueLabel = queueName,
                themeShell = Palettes.resolveShell(themeMode, kind, isSystemDark)
            )
        }

        val resolvedSourceName = when {
            schedule?.source != null -> schedule.source.displayName(strings.isEnglish)
            !schedule?.sourceName.isNullOrBlank() -> schedule?.sourceName.orEmpty()
            else -> ""
        }

        if (schedule == null || !schedule.hasScheduleData()) {
            val isEmergencyOnly = emergency || schedule?.isEmergency == true
            val kind = when {
                isEmergencyOnly -> State.EMERGENCY
                schedule?.isFormatChanged == true -> State.UNKNOWN
                else -> State.NO_DATA
            }
            return WidgetUiState(
                kind = kind,
                palette = Palettes.resolvePalette(themeMode, kind, isSystemDark),
                current = null,
                next = NextInfo.NotPublished,
                countdown = null,
                progress = 0f,
                dayStrip = emptyList(),
                markerFraction = 0f,
                markerTimeLabel = TimeUtils.formatKyivTime(now),
                todayLine = if (schedule?.isFormatChanged == true) strings.formatChanged else strings.noSchedule,
                tomorrowLine = "",
                updatedAt = schedule?.lastUpdated?.let { TimeUtils.formatKyivTime(it) } ?: TimeUtils.formatKyivTime(now),
                stale = isStale,
                queueLabel = queueName,
                sourceName = resolvedSourceName,
                themeShell = Palettes.resolveShell(themeMode, kind, isSystemDark)
            )
        }

        val kyivNow = now.atZone(zone)
        val todayDate = kyivNow.toLocalDate()
        val tomorrowDate = todayDate.plusDays(1)

        // Handle midnight rollover defensively if a cached ScheduleBundle was not re-parsed yet:
        // yesterday's tomorrow becomes today, and the new tomorrow is unformed (null).
        val effectiveToday = when {
            schedule.today?.date == todayDate -> schedule.today
            schedule.tomorrow?.date == todayDate -> schedule.tomorrow
            else -> schedule.today
        }
        val effectiveTomorrow = when {
            schedule.tomorrow?.date == tomorrowDate -> schedule.tomorrow
            schedule.tomorrow != null && schedule.tomorrow.date == todayDate -> null
            else -> schedule.tomorrow
        }

        val todayIntervals = IntervalMerger.mergeDaySchedule(effectiveToday)
        val tomorrowIntervals = IntervalMerger.mergeDaySchedule(effectiveTomorrow)

        // Find current interval (interval containing now)
        var currentInterval: DisplayInterval? = null
        var currentIndex = -1
        for (i in todayIntervals.indices) {
            val interval = todayIntervals[i]
            val contains = !now.isBefore(interval.startInstant) && now.isBefore(interval.endInstant)
            if (contains) {
                currentInterval = interval
                currentIndex = i
                break
            }
        }

        // If now is at the very boundary of end of day, take the last interval
        if (currentInterval == null && todayIntervals.isNotEmpty()) {
            val last = todayIntervals.last()
            if (!now.isBefore(last.startInstant)) {
                currentInterval = last
                currentIndex = todayIntervals.size - 1
            } else if (now.isBefore(todayIntervals.first().startInstant)) {
                currentInterval = todayIntervals.first()
                currentIndex = 0
            }
        }

        // Determine next interval
        val nextInfo: NextInfo = if (currentIndex != -1 && currentIndex + 1 < todayIntervals.size) {
            val nxt = todayIntervals[currentIndex + 1]
            NextInfo.Interval(nxt.state, nxt.start, nxt.end, nxt.isAllDay)
        } else if (tomorrowIntervals.isNotEmpty()) {
            val nxt = tomorrowIntervals.first()
            NextInfo.Interval(nxt.state, nxt.start, nxt.end, nxt.isAllDay)
        } else {
            NextInfo.NotPublished
        }

        // Kind & Emergency override
        val isEmergencyActive = emergency || schedule.isEmergency
        val baseState = when (currentInterval?.state) {
            PowerState.ON -> State.ON
            PowerState.OFF -> State.OFF
            PowerState.UNKNOWN -> State.UNKNOWN
            null -> State.NO_DATA
        }
        val kind = if (isEmergencyActive) State.EMERGENCY else baseState
        val themeShell = Palettes.resolveShell(themeMode, kind, isSystemDark)
        val palette = Palettes.resolvePalette(themeMode, kind, isSystemDark)

        // Countdown calculation: next REAL state change
        val countdown: Countdown? = if (isEmergencyActive) {
            null // In EMERGENCY countdown is replaced by "Графіки не діють"
        } else if (currentInterval != null) {
            var targetChangeInstant: Instant? = null
            val curState = currentInterval.state

            // Check remaining intervals today
            if (currentIndex != -1) {
                for (i in (currentIndex + 1) until todayIntervals.size) {
                    if (todayIntervals[i].state != curState) {
                        targetChangeInstant = todayIntervals[i].startInstant
                        break
                    }
                }
            }

            // If not found in today's intervals, check tomorrow
            if (targetChangeInstant == null && tomorrowIntervals.isNotEmpty()) {
                for (tInterval in tomorrowIntervals) {
                    if (tInterval.state != curState) {
                        targetChangeInstant = tInterval.startInstant
                        break
                    }
                }
            }

            val label: String
            val targetInstant: Instant

            if (targetChangeInstant != null) {
                targetInstant = targetChangeInstant
                label = if (curState == PowerState.ON) strings.countdownToOff else strings.countdownToOn
            } else {
                // No state change is known (stays in current state until end of day and tomorrow is all same or unpublished)
                targetInstant = TimeUtils.endOfDay(todayDate).toInstant()
                label = strings.countdownToEndOfDay
            }

            val remainingSeconds = Duration.between(now, targetInstant).seconds
            val nonNegativeSeconds = max(0L, remainingSeconds)
            // Round UP to whole minutes
            val totalMinutes = (nonNegativeSeconds + 59) / 60
            val hours = (totalMinutes / 60).toInt()
            val minutes = (totalMinutes % 60).toInt()
            Countdown(hours, minutes, label)
        } else {
            null
        }

        // Progress calculation
        val progress: Float = if (currentInterval != null) {
            val totalSeconds = Duration.between(currentInterval.startInstant, currentInterval.endInstant).seconds
            val elapsedSeconds = Duration.between(currentInterval.startInstant, now).seconds
            if (totalSeconds > 0) {
                (elapsedSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        } else {
            0f
        }

        // 24-hour timeline strip calculation
        val startOfToday = TimeUtils.startOfDay(todayDate)
        val dayDurationMin = max(1L, TimeUtils.dayDurationMinutes(todayDate))
        val currentMinuteFromStart = Duration.between(startOfToday, kyivNow).toMinutes()
        val markerFraction = (currentMinuteFromStart.toFloat() / dayDurationMin.toFloat()).coerceIn(0f, 1f)
        val markerTimeLabel = TimeUtils.formatKyivTime(now)

        val dayStrip = mutableListOf<StripSegment>()
        for (interval in todayIntervals) {
            val startMin = max(0L, Duration.between(startOfToday.toInstant(), interval.startInstant).toMinutes()).toInt()
            val endMin = min(dayDurationMin, Duration.between(startOfToday.toInstant(), interval.endInstant).toMinutes()).toInt()
            val durationMin = max(0L, Duration.between(interval.startInstant, interval.endInstant).toMinutes()).toInt()
            val isPast = !now.isBefore(interval.endInstant)
            val isCurrent = !now.isBefore(interval.startInstant) && now.isBefore(interval.endInstant)
            dayStrip.add(
                StripSegment(
                    startMinute = startMin,
                    endMinute = endMin,
                    state = interval.state,
                    isPast = isPast,
                    isCurrent = isCurrent,
                    formattedRange = interval.formatRange(),
                    durationMinutes = durationMin,
                    formattedDuration = strings.formatDuration(durationMin)
                )
            )
        }

        // Tomorrow's 24-hour timeline strip (only when tomorrow's schedule is officially formed)
        val hasFormedTomorrow = effectiveTomorrow != null &&
                tomorrowIntervals.any { it.state == PowerState.ON || it.state == PowerState.OFF }
        val tomorrowTimelineSegments = if (hasFormedTomorrow) {
            val startOfTomorrow = TimeUtils.startOfDay(tomorrowDate)
            val tomorrowDurationMin = max(1L, TimeUtils.dayDurationMinutes(tomorrowDate))
            tomorrowIntervals.map { interval ->
                val startMin = max(0L, Duration.between(startOfTomorrow.toInstant(), interval.startInstant).toMinutes()).toInt()
                val endMin = min(tomorrowDurationMin, Duration.between(startOfTomorrow.toInstant(), interval.endInstant).toMinutes()).toInt()
                val durationMin = max(0L, Duration.between(interval.startInstant, interval.endInstant).toMinutes()).toInt()
                StripSegment(
                    startMinute = startMin,
                    endMinute = endMin,
                    state = interval.state,
                    isPast = false,
                    isCurrent = false,
                    formattedRange = interval.formatRange(),
                    durationMinutes = durationMin,
                    formattedDuration = strings.formatDuration(durationMin)
                )
            }
        } else {
            emptyList()
        }

        // Total scheduled outage minutes for today and tomorrow (when formed)
        val todayOutageMinutes = dayStrip
            .filter { it.state == PowerState.OFF }
            .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(0) }
        val todayOutageLabel = strings.formatOutageTotal(todayOutageMinutes)

        val tomorrowOutageMinutes = if (hasFormedTomorrow) {
            tomorrowTimelineSegments
                .filter { it.state == PowerState.OFF }
                .sumOf { (it.endMinute - it.startMinute).coerceAtLeast(0) }
        } else {
            0
        }
        val tomorrowOutageLabel = if (hasFormedTomorrow) {
            strings.formatOutageTotal(tomorrowOutageMinutes, includeZero = true)
        } else {
            ""
        }

        // Text lines for today and tomorrow (hide tomorrow line completely until formed)
        val todayLine = formatDayLine(strings.todayPrefix, todayIntervals, strings)
        val tomorrowLine = if (!hasFormedTomorrow) {
            ""
        } else {
            formatDayLine(strings.tomorrowPrefix, tomorrowIntervals, strings)
        }

        val updatedAt = schedule.lastUpdated?.let { TimeUtils.formatKyivTime(it) } ?: TimeUtils.formatKyivTime(now)

        return WidgetUiState(
            kind = kind,
            palette = palette,
            current = currentInterval,
            next = nextInfo,
            countdown = countdown,
            progress = progress,
            dayStrip = dayStrip,
            tomorrowTimelineSegments = tomorrowTimelineSegments,
            markerFraction = markerFraction,
            markerTimeLabel = markerTimeLabel,
            todayLine = todayLine,
            tomorrowLine = tomorrowLine,
            todayOutageMinutes = todayOutageMinutes,
            todayOutageLabel = todayOutageLabel,
            tomorrowOutageMinutes = tomorrowOutageMinutes,
            tomorrowOutageLabel = tomorrowOutageLabel,
            updatedAt = updatedAt,
            stale = isStale,
            queueLabel = queueName,
            sourceName = resolvedSourceName,
            themeShell = themeShell
        )
    }

    private fun formatDayLine(prefix: String, intervals: List<DisplayInterval>, strings: UiStrings): String {
        if (intervals.isEmpty()) return "$prefix: ${strings.noSchedule}"
        val offIntervals = intervals.filter { it.state == PowerState.OFF }
        val onIntervals = intervals.filter { it.state == PowerState.ON }

        return when {
            offIntervals.isEmpty() && onIntervals.isNotEmpty() -> "$prefix: ${strings.allDayOn}"
            onIntervals.isEmpty() && offIntervals.isNotEmpty() -> "$prefix: ${strings.allDayOff}"
            offIntervals.isEmpty() -> "$prefix: ${strings.noSchedule}"
            else -> {
                val ranges = offIntervals.joinToString(", ") { it.formatRange() }
                "$prefix: $ranges"
            }
        }
    }
}
