package ua.dazhboh.widget.data.logic

import java.time.LocalTime

object DndHelper {
    fun isInDndWindow(
        currentTime: LocalTime,
        startTime: LocalTime,
        endTime: LocalTime
    ): Boolean {
        if (startTime == endTime) return false
        return if (startTime < endTime) {
            currentTime >= startTime && currentTime < endTime
        } else {
            currentTime >= startTime || currentTime < endTime
        }
    }
}
