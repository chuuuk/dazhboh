package ua.dazhboh.widget.data.logic

import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.DisplayInterval
import ua.dazhboh.widget.data.model.PowerState
import java.time.LocalDate
import java.time.LocalTime

object IntervalMerger {

    fun mergeDaySchedule(schedule: DaySchedule?): List<DisplayInterval> {
        if (schedule == null || schedule.slots.isEmpty()) return emptyList()

        val date = schedule.date
        // Sort slots chronologically
        val sortedSlots = schedule.slots.entries.sortedBy { it.key }
        if (sortedSlots.isEmpty()) return emptyList()

        val result = mutableListOf<DisplayInterval>()

        var currentStart = sortedSlots.first().key
        var currentState = sortedSlots.first().value
        var lastSlotTime = currentStart

        for (i in 1 until sortedSlots.size) {
            val entry = sortedSlots[i]
            val time = entry.key
            val state = entry.value

            if (state != currentState) {
                // Interval ended at 'time'
                val startInst = TimeUtils.toInstantStart(date, currentStart)
                val endInst = TimeUtils.toInstant(date, time)
                result.add(
                    DisplayInterval(
                        state = currentState,
                        start = currentStart,
                        end = time,
                        startInstant = startInst,
                        endInstant = endInst,
                        isAllDay = false
                    )
                )
                currentStart = time
                currentState = state
            }
            lastSlotTime = time
        }

        // Close the final interval ending at end of day (24:00 / midnight)
        val startInst = TimeUtils.toInstantStart(date, currentStart)
        val endInst = TimeUtils.endOfDay(date).toInstant()
        val isAllDay = (result.isEmpty() && currentStart == LocalTime.MIDNIGHT)

        result.add(
            DisplayInterval(
                state = currentState,
                start = currentStart,
                end = LocalTime.MIDNIGHT,
                startInstant = startInst,
                endInstant = endInst,
                isAllDay = isAllDay
            )
        )

        return result
    }
}
