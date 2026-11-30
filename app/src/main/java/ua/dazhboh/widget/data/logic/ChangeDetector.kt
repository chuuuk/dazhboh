package ua.dazhboh.widget.data.logic

import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.ScheduleBundle
import java.security.MessageDigest

object ChangeDetector {
    fun computeDayHash(day: DaySchedule?): String {
        if (day == null) return ""
        val sb = StringBuilder()
        sb.append(day.date).append(":")
        day.slots.entries.sortedBy { it.key }.forEach { (time, state) ->
            sb.append(time).append("=").append(state).append(",")
        }
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(sb.toString().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun computeHash(bundle: ScheduleBundle?): String {
        if (bundle == null) return "EMPTY"
        val sb = StringBuilder()
        sb.append("emergency:").append(bundle.isEmergency).append(";")
        bundle.today?.let { today ->
            sb.append("today:").append(today.date).append(":")
            today.slots.entries.sortedBy { it.key }.forEach { (time, state) ->
                sb.append(time).append("=").append(state).append(",")
            }
            sb.append(";")
        }
        bundle.tomorrow?.let { tomorrow ->
            sb.append("tomorrow:").append(tomorrow.date).append(":")
            tomorrow.slots.entries.sortedBy { it.key }.forEach { (time, state) ->
                sb.append(time).append("=").append(state).append(",")
            }
            sb.append(";")
        }

        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(sb.toString().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
