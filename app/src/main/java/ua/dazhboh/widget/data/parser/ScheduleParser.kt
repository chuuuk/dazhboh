package ua.dazhboh.widget.data.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.ScheduleSource
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object ScheduleParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Parses the primary aggregated JSON (last-message.json / Svitlo format)
     */
    fun parsePrimaryJson(
        jsonStr: String,
        regionId: String,
        queue: String,
        now: Instant = Instant.now()
    ): ScheduleBundle {
        return try {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            val regions = root["regions"]?.jsonArray ?: return ScheduleBundle(null, null, isFormatChanged = true)

            var targetRegion: JsonObject? = null
            for (element in regions) {
                val rObj = element.jsonObject
                val cpu = rObj["cpu"]?.jsonPrimitive?.content
                if (cpu == regionId) {
                    targetRegion = rObj
                    break
                }
            }

            if (targetRegion == null) {
                DiagnosticLogStore.warn("PARSER", "parsePrimaryJson: region=$regionId not found in regions array")
                return ScheduleBundle(
                    null,
                    null,
                    sourceName = ScheduleSource.UA_MONITOR.displayName(),
                    source = ScheduleSource.UA_MONITOR
                )
            }

            val isEmergency = targetRegion["emergency"]?.jsonPrimitive?.booleanOrNull ?: false
            val scheduleObj = targetRegion["schedule"]?.jsonObject ?: run {
                DiagnosticLogStore.warn("PARSER", "parsePrimaryJson: region=$regionId has no schedule object (emergency=$isEmergency)")
                return ScheduleBundle(
                    null,
                    null,
                    isEmergency = isEmergency,
                    sourceName = ScheduleSource.UA_MONITOR.displayName(),
                    source = ScheduleSource.UA_MONITOR
                )
            }

            // Look up queue (e.g. "4.2" or "GPV4.2")
            val queueObj = findQueueObject(scheduleObj, queue)
                ?: run {
                    DiagnosticLogStore.warn(
                        "PARSER",
                        "parsePrimaryJson: queue=$queue missing in region=$regionId (available=${scheduleObj.keys.size}, emergency=$isEmergency)"
                    )
                    return ScheduleBundle(
                        null,
                        null,
                        isEmergency = isEmergency,
                        sourceName = ScheduleSource.UA_MONITOR.displayName(),
                        source = ScheduleSource.UA_MONITOR
                    )
                }

            val kyivNow = TimeUtils.nowInKyiv(now)
            val todayDate = kyivNow.toLocalDate()
            val tomorrowDate = todayDate.plusDays(1)

            val todaySchedule = parsePrimaryDay(queueObj, todayDate)
            val tomorrowSchedule = parsePrimaryDay(queueObj, tomorrowDate)

            ScheduleBundle(
                today = todaySchedule,
                tomorrow = tomorrowSchedule,
                lastUpdated = now,
                isEmergency = isEmergency,
                sourceName = ScheduleSource.UA_MONITOR.displayName(),
                source = ScheduleSource.UA_MONITOR
            )
        } catch (e: Exception) {
            DiagnosticLogStore.error("PARSER", "parsePrimaryJson error for region=$regionId, queue=$queue: ${e::class.java.simpleName}: ${e.message}")
            ScheduleBundle(null, null, isFormatChanged = true)
        }
    }

    private fun parsePrimaryDay(queueObj: JsonObject, date: LocalDate): DaySchedule? {
        val dateKey = date.format(DateTimeFormatter.ISO_LOCAL_DATE) // YYYY-MM-DD
        val dayObj = queueObj[dateKey]?.jsonObject ?: return null

        val slots = mutableMapOf<LocalTime, PowerState>()
        for ((timeStr, valueEl) in dayObj) {
            val parts = timeStr.split(":")
            if (parts.size == 2) {
                val hour = parts[0].toIntOrNull() ?: continue
                val minute = parts[1].toIntOrNull() ?: continue
                val time = LocalTime.of(hour, minute)
                val rawVal = valueEl.jsonPrimitive.intOrNull ?: 0
                val state = when (rawVal) {
                    1 -> PowerState.ON
                    2 -> PowerState.OFF
                    else -> PowerState.UNKNOWN
                }
                slots[time] = state
            }
        }
        return if (slots.isNotEmpty()) DaySchedule(date, slots) else null
    }

    private fun normalizeQueueKey(queue: String): String {
        val trimmed = queue.trim()
        return if (trimmed.startsWith("GPV", ignoreCase = true)) {
            trimmed.substring(3).trim()
        } else {
            trimmed
        }
    }

    private fun findQueueObject(container: JsonObject, queue: String): JsonObject? {
        val trimmed = queue.trim()
        val clean = normalizeQueueKey(trimmed)
        return container[clean]?.jsonObject
            ?: container["GPV$clean"]?.jsonObject
            ?: container[trimmed]?.jsonObject
            ?: container.entries.firstOrNull { (k, _) ->
                normalizeQueueKey(k).equals(clean, ignoreCase = true)
            }?.value?.jsonObject
    }

    /**
     * Checks whether the YASNO planned-outages JSON contains an entry for [queue] (with or without `GPV` prefix).
     */
    fun hasYasnoQueue(jsonStr: String, queue: String): Boolean {
        return try {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            findQueueObject(root, queue) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun parseYasnoDate(dateStr: String?, fallback: LocalDate): LocalDate {
        if (dateStr.isNullOrBlank()) return fallback
        return try {
            OffsetDateTime.parse(dateStr).atZoneSameInstant(TimeUtils.KYIV_ZONE).toLocalDate()
        } catch (_: Exception) {
            try {
                Instant.parse(dateStr).atZone(TimeUtils.KYIV_ZONE).toLocalDate()
            } catch (_: Exception) {
                try {
                    if (dateStr.length >= 10) LocalDate.parse(dateStr.substring(0, 10)) else fallback
                } catch (_: Exception) {
                    fallback
                }
            }
        }
    }

    /**
     * Parses YASNO API v2 planned-outages JSON.
     * Explicitly handles:
     * - ScheduleApplies (and legacy PlannedOutages) -> active scheduled outages (isEmergency = false)
     * - WaitingForSchedule -> schedule pending / not yet formed
     * - EmergencyShutdowns -> active emergency outages (isEmergency = true), preserving any returned slots
     */
    fun parseYasnoJson(
        jsonStr: String,
        queue: String,
        now: Instant = Instant.now()
    ): ScheduleBundle {
        return try {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            val queueObj = findQueueObject(root, queue)
                ?: run {
                    DiagnosticLogStore.warn("PARSER", "parseYasnoJson: queue=$queue not found (keys=${root.keys.size})")
                    return ScheduleBundle(null, null, sourceName = ScheduleSource.YASNO.displayName(), source = ScheduleSource.YASNO)
                }

            var isEmergency = false
            var todaySchedule: DaySchedule? = null
            var tomorrowSchedule: DaySchedule? = null

            val kyivNow = TimeUtils.nowInKyiv(now)
            val todayDate = kyivNow.toLocalDate()
            val tomorrowDate = todayDate.plusDays(1)

            // YASNO uses "today" and "tomorrow" keys (fall back to ISO dates if ever keyed by date)
            val dayPairs = listOf(
                "today" to (queueObj["today"]?.jsonObject ?: queueObj[todayDate.format(DateTimeFormatter.ISO_LOCAL_DATE)]?.jsonObject),
                "tomorrow" to (queueObj["tomorrow"]?.jsonObject ?: queueObj[tomorrowDate.format(DateTimeFormatter.ISO_LOCAL_DATE)]?.jsonObject)
            )

            for ((dayKey, dayObj) in dayPairs) {
                if (dayObj == null) continue
                val status = dayObj["status"]?.jsonPrimitive?.content ?: ""
                val slotsArray = dayObj["slots"]?.jsonArray ?: JsonArray(emptyList())

                val dateStr = dayObj["date"]?.jsonPrimitive?.content
                val fallbackDate = if (dayKey == "today") todayDate else tomorrowDate
                val parsedDate = parseYasnoDate(dateStr, fallbackDate)

                val isDayEmergency = status.equals("EmergencyShutdowns", ignoreCase = true)
                when {
                    isDayEmergency -> {
                        if (dayKey == "today" || parsedDate == todayDate) {
                            isEmergency = true
                        }
                        // Preserve slots whenever YASNO includes them alongside EmergencyShutdowns;
                        // only skip building a schedule when no slots are provided at all.
                        if (slotsArray.isEmpty()) continue
                    }
                    status.equals("WaitingForSchedule", ignoreCase = true) -> {
                        continue
                    }
                    status.equals("ScheduleApplies", ignoreCase = true) ||
                        status.equals("PlannedOutages", ignoreCase = true) ||
                        status.isBlank() -> {
                        // Active schedule applies
                    }
                    else -> {
                        if (slotsArray.isEmpty()) continue
                    }
                }

                val halfHours = IntArray(48) { 1 } // Default ON (1)

                for (slotElem in slotsArray) {
                    val slotObj = slotElem.jsonObject
                    val type = slotObj["type"]?.jsonPrimitive?.content
                    val slotStatus = if (
                        type.equals("Definite", ignoreCase = true) ||
                        type.equals("Possible", ignoreCase = true) ||
                        type.equals("Emergency", ignoreCase = true) ||
                        type.equals("Outage", ignoreCase = true)
                    ) 2 else 1
                    val startMin = (slotObj["start"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 1440)
                    val endMin = (slotObj["end"]?.jsonPrimitive?.intOrNull ?: 0).coerceIn(0, 1440)
                    if (endMin <= startMin) continue

                    val startIdx = startMin / 30
                    val endIdx = (endMin + 29) / 30
                    for (i in startIdx until endIdx) {
                        if (i in 0 until 48) {
                            halfHours[i] = slotStatus
                        }
                    }
                }

                val slots = mutableMapOf<LocalTime, PowerState>()
                for (i in 0 until 48) {
                    val h = i / 2
                    val m = if (i % 2 == 0) 0 else 30
                    val time = LocalTime.of(h, m)
                    slots[time] = when (halfHours[i]) {
                        1 -> PowerState.ON
                        2 -> PowerState.OFF
                        else -> PowerState.UNKNOWN
                    }
                }

                val schedule = DaySchedule(parsedDate, slots)
                if (parsedDate == todayDate) {
                    todaySchedule = schedule
                } else if (parsedDate == tomorrowDate) {
                    tomorrowSchedule = schedule
                }
            }

            ScheduleBundle(
                today = todaySchedule,
                tomorrow = tomorrowSchedule,
                lastUpdated = now,
                isEmergency = isEmergency,
                sourceName = ScheduleSource.YASNO.displayName(),
                source = ScheduleSource.YASNO
            )
        } catch (e: Exception) {
            DiagnosticLogStore.error("PARSER", "parseYasnoJson error for queue=$queue: ${e::class.java.simpleName}: ${e.message}")
            ScheduleBundle(null, null, isFormatChanged = true)
        }
    }

    /**
     * Parses mrkaktuz/outages-data JSON (schemaVersion 1.0, branch `data`).
     * Strictly uses `origin == "fact"` intervals for formed schedules and ignores weekly
     * `preset` templates so stale/generic presets are never served as real schedules (allowing
     * the fallback chain to query `region.primaryUrl` or local cache when `fact` is absent).
     */
    fun parseMrKaktuzJson(
        jsonStr: String,
        queue: String,
        now: Instant = Instant.now()
    ): ScheduleBundle {
        return try {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            val schedulesObj = root["schedules"]?.jsonObject
            if (schedulesObj == null) {
                if (root["fact"]?.jsonObject?.get("data") != null || root["data"]?.jsonObject != null) {
                    return parseOblenergoJson(jsonStr, queue, now)
                }
                return ScheduleBundle(null, null, isFormatChanged = true)
            }

            val statusObj = root["status"]?.jsonObject
            val statusOk = statusObj?.get("ok")?.jsonPrimitive?.booleanOrNull ?: true
            val statusCode = statusObj?.get("code")?.jsonPrimitive?.content ?: ""
            var isEmergency = statusCode.contains("emergency", ignoreCase = true)

            if (!statusOk && !isEmergency) {
                return ScheduleBundle(null, null, sourceName = ScheduleSource.BACKUP.displayName(), source = ScheduleSource.BACKUP)
            }

            val cleanQueue = normalizeQueueKey(queue)
            val queueObj = findQueueObject(schedulesObj, queue)
                ?: schedulesObj.values.firstOrNull { elem ->
                    val obj = elem as? JsonObject ?: return@firstOrNull false
                    val g = obj["group"]?.jsonPrimitive?.content
                    val sg = obj["subgroup"]?.jsonPrimitive?.content
                    g != null && sg != null && "$g.$sg" == cleanQueue
                }?.jsonObject
                ?: run {
                    DiagnosticLogStore.warn("PARSER", "parseMrKaktuzJson: queue=$queue not found (schedules=${schedulesObj.keys.size})")
                    return ScheduleBundle(null, null, sourceName = ScheduleSource.BACKUP.displayName(), source = ScheduleSource.BACKUP)
                }

            val intervalsArray = queueObj["intervals"]?.jsonArray ?: JsonArray(emptyList())

            data class ParsedInterval(
                val start: Instant,
                val end: Instant,
                val isOff: Boolean,
                val isEmergency: Boolean
            )

            val factIntervals = mutableListOf<ParsedInterval>()
            var presetSkipped = 0
            for (elem in intervalsArray) {
                val obj = elem.jsonObject
                val rawOrigin = obj["origin"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (rawOrigin.equals("preset", ignoreCase = true)) {
                    presetSkipped++
                    continue
                }

                val kind = obj["kind"]?.jsonPrimitive?.content?.trim().orEmpty()
                val type = obj["type"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (rawOrigin.isBlank() && (kind.equals("possible", ignoreCase = true) || type.equals("possible", ignoreCase = true))) {
                    presetSkipped++
                    continue
                }

                val startStr = obj["start"]?.jsonPrimitive?.content ?: continue
                val endStr = obj["end"]?.jsonPrimitive?.content ?: continue
                val startInstant = parseIsoInstant(startStr) ?: continue
                val endInstant = parseIsoInstant(endStr) ?: continue
                if (!endInstant.isAfter(startInstant)) continue

                val intervalEmergency = kind.equals("emergency", ignoreCase = true) ||
                    type.equals("emergency", ignoreCase = true)
                val isExplicitOn = kind.equals("on", ignoreCase = true) ||
                    type.equals("on", ignoreCase = true) ||
                    kind.equals("notplanned", ignoreCase = true)
                val isOff = !isExplicitOn && (
                    intervalEmergency ||
                        kind.equals("off", ignoreCase = true) ||
                        kind.equals("definite", ignoreCase = true) ||
                        type.equals("planned", ignoreCase = true)
                    )

                factIntervals.add(
                    ParsedInterval(
                        start = startInstant,
                        end = endInstant,
                        isOff = isOff,
                        isEmergency = intervalEmergency
                    )
                )
            }

            val kyivNow = TimeUtils.nowInKyiv(now)
            val todayDate = kyivNow.toLocalDate()
            val tomorrowDate = todayDate.plusDays(1)

            fun buildDayFromFact(date: LocalDate): DaySchedule? {
                val dayStart = TimeUtils.startOfDay(date).toInstant()
                val dayEnd = TimeUtils.endOfDay(date).toInstant()
                val overlapping = factIntervals.filter { it.start.isBefore(dayEnd) && it.end.isAfter(dayStart) }
                if (overlapping.isEmpty()) return null

                if (date == todayDate && overlapping.any { it.isEmergency }) {
                    isEmergency = true
                }

                val slots = mutableMapOf<LocalTime, PowerState>()
                for (i in 0 until 48) {
                    val h = i / 2
                    val m = if (i % 2 == 0) 0 else 30
                    val time = LocalTime.of(h, m)
                    val slotStart = ZonedDateTime.of(date, time, TimeUtils.KYIV_ZONE).toInstant()
                    val slotEnd = slotStart.plusSeconds(30 * 60L)
                    val isOff = overlapping.any { it.isOff && it.start.isBefore(slotEnd) && it.end.isAfter(slotStart) }
                    slots[time] = if (isOff) PowerState.OFF else PowerState.ON
                }
                return DaySchedule(date, slots)
            }

            val todaySchedule = buildDayFromFact(todayDate)
            val tomorrowSchedule = buildDayFromFact(tomorrowDate)
            if (todaySchedule == null && tomorrowSchedule == null && presetSkipped > 0) {
                DiagnosticLogStore.warn(
                    "PARSER",
                    "parseMrKaktuzJson: queue=$queue had only preset/possible intervals ($presetSkipped skipped), no confirmed fact schedule"
                )
            }

            ScheduleBundle(
                today = todaySchedule,
                tomorrow = tomorrowSchedule,
                lastUpdated = now,
                isEmergency = isEmergency,
                sourceName = ScheduleSource.BACKUP.displayName(),
                source = ScheduleSource.BACKUP
            )
        } catch (e: Exception) {
            DiagnosticLogStore.error("PARSER", "parseMrKaktuzJson error for queue=$queue: ${e::class.java.simpleName}: ${e.message}")
            ScheduleBundle(null, null, isFormatChanged = true)
        }
    }

    private fun parseIsoInstant(value: String): Instant? {
        return try {
            OffsetDateTime.parse(value).toInstant()
        } catch (_: Exception) {
            try {
                Instant.parse(value)
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(value).atZone(TimeUtils.KYIV_ZONE).toInstant()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    /**
     * Parses Oblenergo fact/data JSON (Cherkasy, Lviv, Poltava, etc.)
     */
    fun parseOblenergoJson(
        jsonStr: String,
        queue: String,
        now: Instant = Instant.now(),
        regionId: String? = null
    ): ScheduleBundle {
        return try {
            val root = json.parseToJsonElement(jsonStr).jsonObject
            val factObj = root["fact"]?.jsonObject
            val dataObj = factObj?.get("data")?.jsonObject
                ?: root["data"]?.jsonObject
                ?: return ScheduleBundle(null, null, isFormatChanged = true)

            val isPoltava = regionId == "poltavska-oblast" ||
                    root["regionId"]?.jsonPrimitive?.content.equals("Poltava", ignoreCase = true)

            val kyivNow = TimeUtils.nowInKyiv(now)
            val todayDate = kyivNow.toLocalDate()
            val tomorrowDate = todayDate.plusDays(1)

            var todaySchedule: DaySchedule? = null
            var tomorrowSchedule: DaySchedule? = null

            for ((timestampStr, queuesObjElem) in dataObj) {
                val epochSeconds = timestampStr.toLongOrNull() ?: continue
                val dayInstant = Instant.ofEpochSecond(epochSeconds)
                val scheduleDate = TimeUtils.nowInKyiv(dayInstant).toLocalDate()

                val queuesObj = queuesObjElem.jsonObject
                val gpvKey = if (queuesObj.containsKey("GPV$queue")) "GPV$queue" else queue
                val hoursObj = queuesObj[gpvKey]?.jsonObject ?: continue

                val slots = mutableMapOf<LocalTime, PowerState>()
                var prevStatus = "yes"

                for (h in 1..24) {
                    val status = hoursObj[h.toString()]?.jsonPrimitive?.content ?: "yes"
                    val hourIndex = h - 1

                    var val00 = 1
                    var val30 = 1

                    when (status) {
                        "yes" -> {
                            val00 = 1; val30 = 1
                        }
                        "no" -> {
                            val00 = 2; val30 = 2
                        }
                        "first" -> {
                            val00 = 2; val30 = 1
                        }
                        "second" -> {
                            val00 = 1; val30 = 2
                        }
                        "mfirst" -> {
                            val00 = 1; val30 = 1
                        }
                        "msecond" -> {
                            val30 = 1
                            val00 = if (isPoltava || prevStatus == "no") 2 else 1
                        }
                        else -> {
                            val00 = 1; val30 = 1
                        }
                    }

                    slots[LocalTime.of(hourIndex, 0)] = when (val00) {
                        1 -> PowerState.ON
                        2 -> PowerState.OFF
                        else -> PowerState.UNKNOWN
                    }
                    slots[LocalTime.of(hourIndex, 30)] = when (val30) {
                        1 -> PowerState.ON
                        2 -> PowerState.OFF
                        else -> PowerState.UNKNOWN
                    }
                    prevStatus = status
                }

                val daySchedule = DaySchedule(scheduleDate, slots)
                if (scheduleDate == todayDate) {
                    todaySchedule = daySchedule
                } else if (scheduleDate == tomorrowDate) {
                    tomorrowSchedule = daySchedule
                }
            }

            ScheduleBundle(
                today = todaySchedule,
                tomorrow = tomorrowSchedule,
                lastUpdated = now,
                isEmergency = false,
                sourceName = ScheduleSource.BACKUP.displayName(),
                source = ScheduleSource.BACKUP
            )
        } catch (e: Exception) {
            ScheduleBundle(null, null, isFormatChanged = true)
        }
    }
}
