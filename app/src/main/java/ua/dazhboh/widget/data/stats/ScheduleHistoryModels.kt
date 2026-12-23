package ua.dazhboh.widget.data.stats

import ua.dazhboh.widget.data.logic.IntervalMerger
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import java.time.Duration
import java.time.LocalDate

/**
 * A single continuous power-outage interval within a calendar day, stored in minutes
 * elapsed since the start of that Kyiv calendar day (typically `0..1440`, or `0..1380`/`0..1500` on DST days).
 */
data class OutageWindow(
    val startMinute: Int,
    val endMinute: Int
) {
    val durationMinutes: Int
        get() = (endMinute - startMinute).coerceAtLeast(0)

    fun formatRange(): String {
        val clampedStart = startMinute.coerceAtLeast(0)
        val clampedEnd = endMinute.coerceAtLeast(clampedStart)
        val startH = (clampedStart / 60).coerceAtMost(24)
        val startM = clampedStart % 60
        val endH = (clampedEnd / 60).coerceAtMost(24)
        val endM = if (endH >= 24) 0 else clampedEnd % 60
        return "%02d:%02d–%02d:%02d".format(startH, startM, endH, endM)
    }
}

/**
 * Local daily snapshot of parsed outage intervals for a specific saved address key and ISO date.
 */
data class DailyScheduleSnapshot(
    val addressKey: String,
    val dateIso: String,
    val totalDayMinutes: Int = 1440,
    val outageWindows: List<OutageWindow> = emptyList(),
    val isEmergency: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    val scheduleChangeCount: Int = 0,
    val initialPowerOnMinutes: Int? = null
) {
    val date: LocalDate
        get() = LocalDate.parse(dateIso)

    val totalOutageMinutes: Int
        get() {
            val safeDay = totalDayMinutes.coerceAtLeast(0)
            return outageWindows.sumOf { it.durationMinutes }.coerceIn(0, safeDay)
        }

    val totalPowerOnMinutes: Int
        get() = (totalDayMinutes.coerceAtLeast(0) - totalOutageMinutes).coerceAtLeast(0)

    val initialPowerOn: Int
        get() = initialPowerOnMinutes ?: totalPowerOnMinutes

    val powerOnDeltaMinutes: Int
        get() = totalPowerOnMinutes - initialPowerOn

    companion object {
        fun buildAddressKey(regionId: String, effectiveFeedQueue: String): String {
            val cleanRegion = regionId.trim().lowercase()
            val cleanQueue = effectiveFeedQueue.trim().lowercase()
            if (cleanRegion.isBlank() || cleanQueue.isBlank()) return ""
            return "$cleanRegion|$cleanQueue"
        }

        fun fromDaySchedule(
            addressKey: String,
            day: DaySchedule,
            isEmergency: Boolean = false,
            updatedAtEpochMs: Long = 0L
        ): DailyScheduleSnapshot {
            val dayStart = TimeUtils.startOfDay(day.date).toInstant()
            val dayEnd = TimeUtils.endOfDay(day.date).toInstant()
            val dayLengthMinutes = Duration.between(dayStart, dayEnd).toMinutes().toInt()
                .takeIf { it in 1200..1600 } ?: 1440

            val merged = IntervalMerger.mergeDaySchedule(day)
            val windows = merged
                .filter { it.state == PowerState.OFF }
                .mapNotNull { interval ->
                    val startMin = Duration.between(dayStart, interval.startInstant)
                        .toMinutes().toInt().coerceIn(0, dayLengthMinutes)
                    val endMin = Duration.between(dayStart, interval.endInstant)
                        .toMinutes().toInt().coerceIn(startMin, dayLengthMinutes)
                    if (endMin > startMin) OutageWindow(startMin, endMin) else null
                }
                .sortedBy { it.startMinute }

            return DailyScheduleSnapshot(
                addressKey = addressKey,
                dateIso = day.date.toString(),
                totalDayMinutes = dayLengthMinutes,
                outageWindows = windows,
                isEmergency = isEmergency,
                updatedAtEpochMs = updatedAtEpochMs
            )
        }
    }
}
