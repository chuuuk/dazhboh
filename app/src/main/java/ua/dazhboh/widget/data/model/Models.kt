package ua.dazhboh.widget.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

enum class PowerState {
    ON,
    OFF,
    UNKNOWN
}

enum class State {
    ON,
    OFF,
    EMERGENCY,
    UNKNOWN,
    NO_DATA,
    NOT_CONFIGURED
}

enum class DataSourceMode(val key: String) {
    AUTO("auto"),
    UA_MONITOR("ua_monitor"),
    YASNO("yasno"),
    BACKUP("backup"),
    CACHE("cache");

    companion object {
        fun fromKey(key: String?): DataSourceMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AUTO
    }
}

enum class WidgetThemeMode(val key: String) {
    DYNAMIC("dynamic"),
    GRAY("gray"),
    YELLOW("yellow"),
    BLUE("blue"),
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?): WidgetThemeMode =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: DYNAMIC
    }
}

enum class WidgetThemeShell {
    YELLOW,
    BLUE,
    GRAY
}

enum class ScheduleSource(val key: String) {
    YASNO("yasno"),
    UA_MONITOR("ua_monitor"),
    BACKUP("backup"),
    CACHE("cache");

    fun displayName(isEnglish: Boolean = false): String = when (this) {
        YASNO -> "YASNO"
        UA_MONITOR -> "UA Monitor"
        BACKUP -> if (isEnglish) "Backup" else "Резерв"
        CACHE -> if (isEnglish) "Cache" else "Кеш"
    }

    companion object {
        fun fromKey(key: String?): ScheduleSource? = when (key?.lowercase()) {
            "yasno" -> YASNO
            "ua_monitor", "uamonitor", "svitlo" -> UA_MONITOR
            "backup", "mrkaktuz", "oblenergo", "github" -> BACKUP
            "cache" -> CACHE
            else -> null
        }
    }
}

data class DaySchedule(
    val date: LocalDate,
    val slots: Map<LocalTime, PowerState>
)

data class ScheduleBundle(
    val today: DaySchedule?,
    val tomorrow: DaySchedule?,
    val lastUpdated: Instant? = null,
    val isEmergency: Boolean = false,
    val isFormatChanged: Boolean = false,
    val sourceName: String = "",
    val source: ScheduleSource? = null
) {
    val lastUpdatedEpochMs: Long
        get() = lastUpdated?.toEpochMilli() ?: 0L

    fun hasScheduleData(): Boolean =
        (today?.slots?.isNotEmpty() == true) || (tomorrow?.slots?.isNotEmpty() == true)

    fun hasUsableData(): Boolean = hasScheduleData() || isEmergency
}

data class RegionSource(
    val id: String,
    val name: String,
    val nameEn: String,
    val primaryUrl: String,
    val backupUrl: String?,
    val format: String,
    val queues: List<String>
)

data class DisplayInterval(
    val state: PowerState,
    val start: LocalTime,
    val end: LocalTime,
    val startInstant: Instant,
    val endInstant: Instant,
    val isAllDay: Boolean = false
) {
    fun formatRange(): String {
        return if (isAllDay) {
            "00:00–24:00"
        } else {
            val endStr = if (end == LocalTime.MIDNIGHT) "00:00" else "%02d:%02d".format(end.hour, end.minute)
            "%02d:%02d–%s".format(start.hour, start.minute, endStr)
        }
    }
}

sealed interface NextInfo {
    data class Interval(
        val state: PowerState,
        val start: LocalTime,
        val end: LocalTime,
        val isAllDay: Boolean = false
    ) : NextInfo {
        fun formatRange(): String {
            return if (isAllDay) {
                "00:00–24:00"
            } else {
                val endStr = if (end == LocalTime.MIDNIGHT) "00:00" else "%02d:%02d".format(end.hour, end.minute)
                "%02d:%02d–%s".format(start.hour, start.minute, endStr)
            }
        }
    }

    object NotPublished : NextInfo
}

data class Countdown(
    val hours: Int,
    val minutes: Int,
    val label: String
) {
    fun formatTime(): String {
        return if (hours > 0) {
            "$hours год $minutes хв"
        } else {
            "$minutes хв"
        }
    }
}

data class StripSegment(
    val startMinute: Int,
    val endMinute: Int,
    val state: PowerState,
    val isPast: Boolean,
    val isCurrent: Boolean,
    val formattedRange: String = "",
    val durationMinutes: Int = (endMinute - startMinute).coerceAtLeast(0),
    val formattedDuration: String = ""
)

data class Palette(
    val cardBg: Long,
    val cardBorder: Long,
    val text: Long,
    val muted: Long,
    val capsuleBg: Long,
    val capsuleText: Long,
    val capsuleDot: Long,
    val bulbColor: Long,
    val bulbHalo: Long,
    val bulbRing: Long,
    val bulbBase: Long,
    val barFill: Long,
    val barTrack: Long,
    val thumbBorder: Long,
    val countdownColor: Long
)

data class WidgetUiState(
    val kind: State,
    val palette: Palette,
    val current: DisplayInterval?,
    val next: NextInfo,
    val countdown: Countdown?,
    val progress: Float,
    val dayStrip: List<StripSegment>,
    val tomorrowTimelineSegments: List<StripSegment> = emptyList(),
    val markerFraction: Float,
    val markerTimeLabel: String,
    val todayLine: String,
    val tomorrowLine: String,
    val todayOutageMinutes: Int = 0,
    val todayOutageLabel: String = "",
    val tomorrowOutageMinutes: Int = 0,
    val tomorrowOutageLabel: String = "",
    val updatedAt: String,
    val stale: Boolean,
    val queueLabel: String = "",
    val sourceName: String = "",
    val themeShell: WidgetThemeShell = WidgetThemeShell.GRAY
)
