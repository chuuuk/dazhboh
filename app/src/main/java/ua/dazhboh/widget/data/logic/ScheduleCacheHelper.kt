package ua.dazhboh.widget.data.logic

import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.model.WidgetUiState
import ua.dazhboh.widget.data.parser.ScheduleParser
import ua.dazhboh.widget.data.prefs.AppSettings
import java.time.Duration
import java.time.Instant

object ScheduleCacheHelper {
    private const val STALE_THRESHOLD_MINUTES = 30L

    fun parseCachedBundle(settings: AppSettings, now: Instant): ScheduleBundle? {
        if (settings.cachedScheduleJson.isBlank()) {
            return if (settings.isFormatChanged) {
                ScheduleBundle(today = null, tomorrow = null, lastUpdated = null, isFormatChanged = true)
            } else {
                null
            }
        }
        val feedQueue = settings.effectiveFeedQueue
        val parsed = when (settings.cachedSourceFormat) {
            "yasno" -> ScheduleParser.parseYasnoJson(settings.cachedScheduleJson, feedQueue, now)
            "mrkaktuz" -> ScheduleParser.parseMrKaktuzJson(settings.cachedScheduleJson, feedQueue, now)
            "oblenergo" -> ScheduleParser.parseOblenergoJson(settings.cachedScheduleJson, feedQueue, now, settings.regionId)
            else -> ScheduleParser.parsePrimaryJson(settings.cachedScheduleJson, settings.regionId, feedQueue, now)
        }
        val lastUpdated = if (settings.lastFetchTimestamp > 0L) Instant.ofEpochMilli(settings.lastFetchTimestamp) else now
        val resolvedSource = ScheduleSource.fromKey(settings.cachedSourceName.ifBlank { settings.cachedSourceFormat })
            ?: parsed.source
        return parsed.copy(
            lastUpdated = lastUpdated,
            isEmergency = parsed.isEmergency || settings.isEmergency,
            isFormatChanged = settings.isFormatChanged || parsed.isFormatChanged,
            source = resolvedSource,
            sourceName = resolvedSource?.displayName() ?: parsed.sourceName
        )
    }

    fun isCacheStale(settings: AppSettings, now: Instant): Boolean {
        if (settings.lastFetchTimestamp <= 0L) return false
        val age = Duration.between(Instant.ofEpochMilli(settings.lastFetchTimestamp), now)
        return age.toMinutes() >= STALE_THRESHOLD_MINUTES
    }

    fun buildUiState(
        settings: AppSettings,
        now: Instant,
        strings: UiStrings = UiStrings.UK,
        themeMode: WidgetThemeMode = settings.resolvedWidgetThemeMode,
        isSystemDark: Boolean = false
    ): WidgetUiState {
        if (!settings.isConfigured) {
            return UiStateMapper.mapToUiState(
                schedule = null,
                emergency = false,
                now = now,
                isConfigured = false,
                isStale = false,
                queueName = "",
                strings = strings,
                themeMode = themeMode,
                isSystemDark = isSystemDark
            )
        }
        val bundle = parseCachedBundle(settings, now)
        val stale = isCacheStale(settings, now)
        val uiState = UiStateMapper.mapToUiState(
            schedule = bundle,
            emergency = settings.isEmergency,
            now = now,
            isConfigured = true,
            isStale = stale,
            queueName = settings.queue,
            strings = strings,
            themeMode = themeMode,
            isSystemDark = isSystemDark
        )
        return if (settings.isFormatChanged && bundle?.today != null) {
            // Keep cached data visible, but indicate format issue if needed via stale/footer
            uiState
        } else {
            uiState
        }
    }
}
