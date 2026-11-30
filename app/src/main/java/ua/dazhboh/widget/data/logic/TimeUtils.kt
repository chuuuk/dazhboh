package ua.dazhboh.widget.data.logic

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object TimeUtils {
    val KYIV_ZONE: ZoneId = ZoneId.of("Europe/Kyiv")

    fun nowInKyiv(instant: Instant): ZonedDateTime {
        return instant.atZone(KYIV_ZONE)
    }

    fun startOfDay(date: LocalDate): ZonedDateTime {
        return date.atStartOfDay(KYIV_ZONE)
    }

    fun endOfDay(date: LocalDate): ZonedDateTime {
        return date.plusDays(1).atStartOfDay(KYIV_ZONE)
    }

    fun dayDuration(date: LocalDate): Duration {
        return Duration.between(startOfDay(date), endOfDay(date))
    }

    fun dayDurationMinutes(date: LocalDate): Long {
        return dayDuration(date).toMinutes()
    }

    fun toInstant(date: LocalDate, time: LocalTime): Instant {
        return if (time == LocalTime.MIDNIGHT) {
            // End of day instant (start of next day)
            endOfDay(date).toInstant()
        } else {
            ZonedDateTime.of(date, time, KYIV_ZONE).toInstant()
        }
    }

    fun toInstantStart(date: LocalDate, time: LocalTime): Instant {
        return ZonedDateTime.of(date, time, KYIV_ZONE).toInstant()
    }

    fun formatKyivTime(instant: Instant): String {
        val zdt = nowInKyiv(instant)
        return "%02d:%02d".format(zdt.hour, zdt.minute)
    }

    fun formatKyivDate(instant: Instant): String {
        val zdt = nowInKyiv(instant)
        return "%02d.%02d %02d:%02d".format(zdt.dayOfMonth, zdt.monthValue, zdt.hour, zdt.minute)
    }
}
