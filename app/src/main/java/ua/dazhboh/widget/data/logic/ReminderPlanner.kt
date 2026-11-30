package ua.dazhboh.widget.data.logic

import ua.dazhboh.widget.data.model.DisplayInterval
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import java.time.Instant
import java.time.LocalTime

data class PlannedReminder(
    val triggerInstant: Instant,
    val changeInstant: Instant,
    val isPowerOff: Boolean,
    val untilTime: String
)

object ReminderPlanner {

    /**
     * Finds the next REAL power state transition (ON -> OFF or OFF -> ON) across today and tomorrow
     * whose trigger time (changeInstant - reminderMinutes) is still strictly after [now].
     * - Ignores midnight boundaries where state does not actually change.
     * - Works even when [ScheduleBundle.isEmergency] is true, using the reference schedule intervals.
     */
    fun findNextReminder(
        bundle: ScheduleBundle?,
        now: Instant,
        reminderMinutes: Int
    ): PlannedReminder? {
        if (bundle == null) return null
        val allIntervals = IntervalMerger.mergeDaySchedule(bundle.today) +
                IntervalMerger.mergeDaySchedule(bundle.tomorrow)
        if (allIntervals.isEmpty()) return null

        val currentIdx = allIntervals.indexOfFirst {
            !now.isBefore(it.startInstant) && now.isBefore(it.endInstant)
        }

        val leadSeconds = reminderMinutes.coerceAtLeast(1) * 60L
        val startIdx = if (currentIdx >= 0) currentIdx + 1 else 0
        var prevState: PowerState? = if (currentIdx >= 0) allIntervals[currentIdx].state else null

        for (i in startIdx until allIntervals.size) {
            val candidate = allIntervals[i]
            val isRealChange = (candidate.state == PowerState.ON || candidate.state == PowerState.OFF) &&
                    (prevState == null || candidate.state != prevState)
            prevState = candidate.state

            if (isRealChange) {
                val triggerInstant = candidate.startInstant.minusSeconds(leadSeconds)
                if (triggerInstant.isAfter(now)) {
                    return PlannedReminder(
                        triggerInstant = triggerInstant,
                        changeInstant = candidate.startInstant,
                        isPowerOff = candidate.state == PowerState.OFF,
                        untilTime = formatEndTime(candidate)
                    )
                }
            }
        }
        return null
    }

    private fun formatEndTime(interval: DisplayInterval): String {
        if (interval.isAllDay) return "24:00"
        return if (interval.end == LocalTime.MIDNIGHT) {
            "00:00"
        } else {
            "%02d:%02d".format(interval.end.hour, interval.end.minute)
        }
    }
}
