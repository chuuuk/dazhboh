package ua.dazhboh.widget.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.model.WidgetThemeMode

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dazhboh_prefs")

data class SaveSettingsResult(
    val addressChanged: Boolean,
    val sourceModeChanged: Boolean
) {
    val shouldRefresh: Boolean
        get() = addressChanged || sourceModeChanged
}

data class AppSettings(
    val name: String = "",
    val regionId: String = "",
    val queue: String = "",
    val resolvedFeedQueue: String = "",
    val resolvedFeedSummary: String = "",
    val addressCityId: Int = 0,
    val addressCityName: String = "",
    val addressStreetId: Int = 0,
    val addressStreetName: String = "",
    val addressHouseId: Int = 0,
    val addressHouseName: String = "",
    val notifyScheduleChanges: Boolean = true,
    val notifyReminders: Boolean = true,
    val reminderMinutes: Int = 15,
    val dndEnabled: Boolean = true,
    val dndStartTime: String = "23:00",
    val dndEndTime: String = "07:00",
    val dndSilentMode: Boolean = false,
    val language: String = "system",
    val widgetThemeMode: String = WidgetThemeMode.DYNAMIC.key,
    val dataSourceMode: String = DataSourceMode.AUTO.key,
    val cachedScheduleJson: String = "",
    val cachedSourceFormat: String = "svitlo",
    val cachedSourceName: String = "",
    val cachedEtag: String = "",
    val cachedScheduleHash: String = "",
    val cachedTodayDate: String = "",
    val cachedTodayHash: String = "",
    val cachedTomorrowDate: String = "",
    val cachedTomorrowHash: String = "",
    val lastFetchTimestamp: Long = 0L,
    val isEmergency: Boolean = false,
    val isFormatChanged: Boolean = false,
    val baselineEstablished: Boolean = false,
    val hadSchedulePreviously: Boolean = false,
    val lastError: String = ""
) {
    val isConfigured: Boolean
        get() = name.isNotBlank() && regionId.isNotBlank() && queue.isNotBlank()

    val effectiveFeedQueue: String
        get() = resolvedFeedQueue.trim().ifBlank { queue }

    val resolvedDataSourceMode: DataSourceMode
        get() = DataSourceMode.fromKey(dataSourceMode)

    val resolvedWidgetThemeMode: WidgetThemeMode
        get() = WidgetThemeMode.fromKey(widgetThemeMode)
}

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.dataStore)

    private object Keys {
        val NAME = stringPreferencesKey("address_name")
        val REGION_ID = stringPreferencesKey("region_id")
        val QUEUE = stringPreferencesKey("queue")
        val RESOLVED_FEED_QUEUE = stringPreferencesKey("resolved_feed_queue")
        val RESOLVED_FEED_SUMMARY = stringPreferencesKey("resolved_feed_summary")
        val ADDRESS_CITY_ID = intPreferencesKey("address_city_id")
        val ADDRESS_CITY_NAME = stringPreferencesKey("address_city_name")
        val ADDRESS_STREET_ID = intPreferencesKey("address_street_id")
        val ADDRESS_STREET_NAME = stringPreferencesKey("address_street_name")
        val ADDRESS_HOUSE_ID = intPreferencesKey("address_house_id")
        val ADDRESS_HOUSE_NAME = stringPreferencesKey("address_house_name")
        val NOTIFY_CHANGES = booleanPreferencesKey("notify_schedule_changes")
        val NOTIFY_REMINDERS = booleanPreferencesKey("notify_reminders")
        val REMINDER_MINUTES = intPreferencesKey("reminder_minutes")
        val DND_ENABLED = booleanPreferencesKey("dnd_enabled")
        val DND_START = stringPreferencesKey("dnd_start_time")
        val DND_END = stringPreferencesKey("dnd_end_time")
        val DND_SILENT_MODE = booleanPreferencesKey("dnd_silent_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val WIDGET_THEME_MODE = stringPreferencesKey("widget_theme_mode")
        val DATA_SOURCE_MODE = stringPreferencesKey("data_source_mode")
        val CACHED_JSON = stringPreferencesKey("cached_schedule_json")
        val CACHED_SOURCE_FORMAT = stringPreferencesKey("cached_source_format")
        val CACHED_SOURCE_NAME = stringPreferencesKey("cached_source_name")
        val CACHED_ETAG = stringPreferencesKey("cached_etag")
        val CACHED_HASH = stringPreferencesKey("cached_schedule_hash")
        val CACHED_TODAY_DATE = stringPreferencesKey("cached_today_date")
        val CACHED_TODAY_HASH = stringPreferencesKey("cached_today_hash")
        val CACHED_TOMORROW_DATE = stringPreferencesKey("cached_tomorrow_date")
        val CACHED_TOMORROW_HASH = stringPreferencesKey("cached_tomorrow_hash")
        val LAST_FETCH_TS = longPreferencesKey("last_fetch_timestamp")
        val IS_EMERGENCY = booleanPreferencesKey("is_emergency")
        val IS_FORMAT_CHANGED = booleanPreferencesKey("is_format_changed")
        val BASELINE_ESTABLISHED = booleanPreferencesKey("baseline_established")
        val HAD_SCHEDULE_PREV = booleanPreferencesKey("had_schedule_prev")
        val LAST_ERROR = stringPreferencesKey("last_error")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            name = prefs[Keys.NAME] ?: "",
            regionId = prefs[Keys.REGION_ID] ?: "",
            queue = prefs[Keys.QUEUE] ?: "",
            resolvedFeedQueue = prefs[Keys.RESOLVED_FEED_QUEUE] ?: "",
            resolvedFeedSummary = prefs[Keys.RESOLVED_FEED_SUMMARY] ?: "",
            addressCityId = prefs[Keys.ADDRESS_CITY_ID] ?: 0,
            addressCityName = prefs[Keys.ADDRESS_CITY_NAME] ?: "",
            addressStreetId = prefs[Keys.ADDRESS_STREET_ID] ?: 0,
            addressStreetName = prefs[Keys.ADDRESS_STREET_NAME] ?: "",
            addressHouseId = prefs[Keys.ADDRESS_HOUSE_ID] ?: 0,
            addressHouseName = prefs[Keys.ADDRESS_HOUSE_NAME] ?: "",
            notifyScheduleChanges = prefs[Keys.NOTIFY_CHANGES] ?: true,
            notifyReminders = prefs[Keys.NOTIFY_REMINDERS] ?: true,
            reminderMinutes = prefs[Keys.REMINDER_MINUTES] ?: 15,
            dndEnabled = prefs[Keys.DND_ENABLED] ?: true,
            dndStartTime = prefs[Keys.DND_START] ?: "23:00",
            dndEndTime = prefs[Keys.DND_END] ?: "07:00",
            dndSilentMode = prefs[Keys.DND_SILENT_MODE] ?: false,
            language = prefs[Keys.LANGUAGE] ?: "system",
            widgetThemeMode = WidgetThemeMode.fromKey(prefs[Keys.WIDGET_THEME_MODE]).key,
            dataSourceMode = DataSourceMode.fromKey(prefs[Keys.DATA_SOURCE_MODE]).key,
            cachedScheduleJson = prefs[Keys.CACHED_JSON] ?: "",
            cachedSourceFormat = prefs[Keys.CACHED_SOURCE_FORMAT] ?: "svitlo",
            cachedSourceName = prefs[Keys.CACHED_SOURCE_NAME] ?: "",
            cachedEtag = prefs[Keys.CACHED_ETAG] ?: "",
            cachedScheduleHash = prefs[Keys.CACHED_HASH] ?: "",
            cachedTodayDate = prefs[Keys.CACHED_TODAY_DATE] ?: "",
            cachedTodayHash = prefs[Keys.CACHED_TODAY_HASH] ?: "",
            cachedTomorrowDate = prefs[Keys.CACHED_TOMORROW_DATE] ?: "",
            cachedTomorrowHash = prefs[Keys.CACHED_TOMORROW_HASH] ?: "",
            lastFetchTimestamp = prefs[Keys.LAST_FETCH_TS] ?: 0L,
            isEmergency = prefs[Keys.IS_EMERGENCY] ?: false,
            isFormatChanged = prefs[Keys.IS_FORMAT_CHANGED] ?: false,
            baselineEstablished = prefs[Keys.BASELINE_ESTABLISHED] ?: false,
            hadSchedulePreviously = prefs[Keys.HAD_SCHEDULE_PREV] ?: false,
            lastError = prefs[Keys.LAST_ERROR] ?: ""
        )
    }

    /**
     * Saves all user settings. Preserves local cache when only the data source mode changes
     * so Cache mode and offline fallback continue working seamlessly.
     */
    suspend fun saveAllSettings(
        name: String,
        regionId: String,
        queue: String,
        notifyChanges: Boolean,
        notifyReminders: Boolean,
        reminderMinutes: Int,
        dndEnabled: Boolean,
        dndStart: String,
        dndEnd: String,
        dndSilentMode: Boolean = false,
        language: String,
        widgetThemeMode: String = WidgetThemeMode.DYNAMIC.key,
        dataSourceMode: String = DataSourceMode.AUTO.key,
        resolvedFeedQueue: String = "",
        resolvedFeedSummary: String = ""
    ): SaveSettingsResult {
        val normalizedMode = DataSourceMode.fromKey(dataSourceMode).key
        val normalizedThemeMode = WidgetThemeMode.fromKey(widgetThemeMode).key
        val cleanResolvedQueue = resolvedFeedQueue.trim()
        val cleanResolvedSummary = if (cleanResolvedQueue.isNotBlank()) resolvedFeedSummary.trim() else ""
        var addressChanged = false
        var sourceModeChanged = false
        dataStore.edit { prefs ->
            val oldRegion = prefs[Keys.REGION_ID] ?: ""
            val oldQueue = prefs[Keys.QUEUE] ?: ""
            val oldResolvedQueue = prefs[Keys.RESOLVED_FEED_QUEUE] ?: ""
            val oldMode = DataSourceMode.fromKey(prefs[Keys.DATA_SOURCE_MODE]).key
            if (oldRegion != regionId || oldQueue != queue || oldResolvedQueue != cleanResolvedQueue) {
                addressChanged = true
                prefs[Keys.CACHED_JSON] = ""
                prefs[Keys.CACHED_SOURCE_FORMAT] = "svitlo"
                prefs[Keys.CACHED_SOURCE_NAME] = ""
                prefs[Keys.CACHED_ETAG] = ""
                prefs[Keys.CACHED_HASH] = ""
                prefs[Keys.CACHED_TODAY_DATE] = ""
                prefs[Keys.CACHED_TODAY_HASH] = ""
                prefs[Keys.CACHED_TOMORROW_DATE] = ""
                prefs[Keys.CACHED_TOMORROW_HASH] = ""
                prefs[Keys.LAST_FETCH_TS] = 0L
                prefs[Keys.IS_EMERGENCY] = false
                prefs[Keys.IS_FORMAT_CHANGED] = false
                prefs[Keys.BASELINE_ESTABLISHED] = false
                prefs[Keys.HAD_SCHEDULE_PREV] = false
                prefs[Keys.LAST_ERROR] = ""
            }
            if (oldRegion != regionId || cleanResolvedQueue.isBlank()) {
                prefs[Keys.ADDRESS_CITY_ID] = 0
                prefs[Keys.ADDRESS_CITY_NAME] = ""
                prefs[Keys.ADDRESS_STREET_ID] = 0
                prefs[Keys.ADDRESS_STREET_NAME] = ""
                prefs[Keys.ADDRESS_HOUSE_ID] = 0
                prefs[Keys.ADDRESS_HOUSE_NAME] = ""
            }
            if (oldMode != normalizedMode) {
                sourceModeChanged = true
                prefs[Keys.LAST_ERROR] = ""
            }
            prefs[Keys.NAME] = name.trim()
            prefs[Keys.REGION_ID] = regionId
            prefs[Keys.QUEUE] = queue
            prefs[Keys.RESOLVED_FEED_QUEUE] = cleanResolvedQueue
            prefs[Keys.RESOLVED_FEED_SUMMARY] = cleanResolvedSummary
            prefs[Keys.NOTIFY_CHANGES] = notifyChanges
            prefs[Keys.NOTIFY_REMINDERS] = notifyReminders
            prefs[Keys.REMINDER_MINUTES] = reminderMinutes
            prefs[Keys.DND_ENABLED] = dndEnabled
            prefs[Keys.DND_START] = dndStart
            prefs[Keys.DND_END] = dndEnd
            prefs[Keys.DND_SILENT_MODE] = dndSilentMode
            prefs[Keys.LANGUAGE] = language
            prefs[Keys.WIDGET_THEME_MODE] = normalizedThemeMode
            prefs[Keys.DATA_SOURCE_MODE] = normalizedMode
        }
        return SaveSettingsResult(
            addressChanged = addressChanged,
            sourceModeChanged = sourceModeChanged
        )
    }

    /**
     * Persists intermediate address lookup step progress (settlement, street, house)
     * so selections are remembered step-by-step without extra manual save taps.
     */
    suspend fun saveAddressLookupStep(
        cityId: Int = 0,
        cityName: String = "",
        streetId: Int = 0,
        streetName: String = "",
        houseId: Int = 0,
        houseName: String = ""
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.ADDRESS_CITY_ID] = cityId
            prefs[Keys.ADDRESS_CITY_NAME] = cityName.trim()
            prefs[Keys.ADDRESS_STREET_ID] = streetId
            prefs[Keys.ADDRESS_STREET_NAME] = streetName.trim()
            prefs[Keys.ADDRESS_HOUSE_ID] = houseId
            prefs[Keys.ADDRESS_HOUSE_NAME] = houseName.trim()
        }
    }

    /**
     * Persists a resolved Yasno address-lookup queue selection immediately and switches
     * the data source mode to [DataSourceMode.YASNO] when [autoSelectYasno] is true.
     */
    suspend fun saveResolvedAddressSelection(
        regionId: String,
        displayQueue: String,
        resolvedFeedQueue: String,
        resolvedFeedSummary: String,
        cityId: Int = 0,
        cityName: String = "",
        streetId: Int = 0,
        streetName: String = "",
        houseId: Int = 0,
        houseName: String = "",
        autoSelectYasno: Boolean = true
    ): SaveSettingsResult {
        val cleanResolvedQueue = resolvedFeedQueue.trim()
        val cleanResolvedSummary = if (cleanResolvedQueue.isNotBlank()) resolvedFeedSummary.trim() else ""
        var addressChanged = false
        var sourceModeChanged = false
        dataStore.edit { prefs ->
            val oldRegion = prefs[Keys.REGION_ID] ?: ""
            val oldQueue = prefs[Keys.QUEUE] ?: ""
            val oldResolvedQueue = prefs[Keys.RESOLVED_FEED_QUEUE] ?: ""
            val oldMode = DataSourceMode.fromKey(prefs[Keys.DATA_SOURCE_MODE]).key
            val targetMode = if (autoSelectYasno) DataSourceMode.YASNO.key else oldMode

            if (oldRegion != regionId || oldQueue != displayQueue || oldResolvedQueue != cleanResolvedQueue) {
                addressChanged = true
                prefs[Keys.CACHED_JSON] = ""
                prefs[Keys.CACHED_SOURCE_FORMAT] = "svitlo"
                prefs[Keys.CACHED_SOURCE_NAME] = ""
                prefs[Keys.CACHED_ETAG] = ""
                prefs[Keys.CACHED_HASH] = ""
                prefs[Keys.CACHED_TODAY_DATE] = ""
                prefs[Keys.CACHED_TODAY_HASH] = ""
                prefs[Keys.CACHED_TOMORROW_DATE] = ""
                prefs[Keys.CACHED_TOMORROW_HASH] = ""
                prefs[Keys.LAST_FETCH_TS] = 0L
                prefs[Keys.IS_EMERGENCY] = false
                prefs[Keys.IS_FORMAT_CHANGED] = false
                prefs[Keys.BASELINE_ESTABLISHED] = false
                prefs[Keys.HAD_SCHEDULE_PREV] = false
                prefs[Keys.LAST_ERROR] = ""
            }
            if (oldMode != targetMode) {
                sourceModeChanged = true
                prefs[Keys.LAST_ERROR] = ""
            }

            prefs[Keys.REGION_ID] = regionId
            prefs[Keys.QUEUE] = displayQueue
            prefs[Keys.RESOLVED_FEED_QUEUE] = cleanResolvedQueue
            prefs[Keys.RESOLVED_FEED_SUMMARY] = cleanResolvedSummary
            prefs[Keys.ADDRESS_CITY_ID] = cityId
            prefs[Keys.ADDRESS_CITY_NAME] = cityName.trim()
            prefs[Keys.ADDRESS_STREET_ID] = streetId
            prefs[Keys.ADDRESS_STREET_NAME] = streetName.trim()
            prefs[Keys.ADDRESS_HOUSE_ID] = houseId
            prefs[Keys.ADDRESS_HOUSE_NAME] = houseName.trim()
            prefs[Keys.DATA_SOURCE_MODE] = targetMode
        }
        return SaveSettingsResult(
            addressChanged = addressChanged,
            sourceModeChanged = sourceModeChanged
        )
    }

    suspend fun saveLocation(name: String, regionId: String, queue: String) {
        dataStore.edit { prefs ->
            val oldRegion = prefs[Keys.REGION_ID] ?: ""
            val oldQueue = prefs[Keys.QUEUE] ?: ""
            if (oldRegion != regionId || oldQueue != queue) {
                if (oldRegion != regionId) {
                    prefs[Keys.RESOLVED_FEED_QUEUE] = ""
                    prefs[Keys.RESOLVED_FEED_SUMMARY] = ""
                    prefs[Keys.ADDRESS_CITY_ID] = 0
                    prefs[Keys.ADDRESS_CITY_NAME] = ""
                    prefs[Keys.ADDRESS_STREET_ID] = 0
                    prefs[Keys.ADDRESS_STREET_NAME] = ""
                    prefs[Keys.ADDRESS_HOUSE_ID] = 0
                    prefs[Keys.ADDRESS_HOUSE_NAME] = ""
                }
                prefs[Keys.CACHED_JSON] = ""
                prefs[Keys.CACHED_SOURCE_FORMAT] = "svitlo"
                prefs[Keys.CACHED_SOURCE_NAME] = ""
                prefs[Keys.CACHED_ETAG] = ""
                prefs[Keys.CACHED_HASH] = ""
                prefs[Keys.CACHED_TODAY_DATE] = ""
                prefs[Keys.CACHED_TODAY_HASH] = ""
                prefs[Keys.CACHED_TOMORROW_DATE] = ""
                prefs[Keys.CACHED_TOMORROW_HASH] = ""
                prefs[Keys.LAST_FETCH_TS] = 0L
                prefs[Keys.IS_EMERGENCY] = false
                prefs[Keys.IS_FORMAT_CHANGED] = false
                prefs[Keys.BASELINE_ESTABLISHED] = false
                prefs[Keys.HAD_SCHEDULE_PREV] = false
                prefs[Keys.LAST_ERROR] = ""
            }
            prefs[Keys.NAME] = name
            prefs[Keys.REGION_ID] = regionId
            prefs[Keys.QUEUE] = queue
        }
    }

    suspend fun updateNotificationSettings(
        notifyChanges: Boolean,
        notifyReminders: Boolean,
        reminderMinutes: Int,
        dndEnabled: Boolean,
        dndStart: String,
        dndEnd: String,
        dndSilentMode: Boolean = false
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.NOTIFY_CHANGES] = notifyChanges
            prefs[Keys.NOTIFY_REMINDERS] = notifyReminders
            prefs[Keys.REMINDER_MINUTES] = reminderMinutes
            prefs[Keys.DND_ENABLED] = dndEnabled
            prefs[Keys.DND_START] = dndStart
            prefs[Keys.DND_END] = dndEnd
            prefs[Keys.DND_SILENT_MODE] = dndSilentMode
        }
    }

    suspend fun setLanguage(language: String) {
        dataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language
        }
    }

    suspend fun setWidgetThemeMode(mode: WidgetThemeMode) {
        dataStore.edit { prefs ->
            prefs[Keys.WIDGET_THEME_MODE] = mode.key
        }
    }

    suspend fun setDataSourceMode(mode: DataSourceMode) {
        dataStore.edit { prefs ->
            prefs[Keys.DATA_SOURCE_MODE] = mode.key
        }
    }

    suspend fun saveScheduleCache(
        json: String,
        sourceFormat: String,
        sourceName: String = sourceFormat,
        etag: String?,
        hash: String,
        todayDate: String,
        todayHash: String,
        tomorrowDate: String,
        tomorrowHash: String,
        timestamp: Long,
        emergency: Boolean,
        hadSchedule: Boolean
    ) {
        dataStore.edit { prefs ->
            val incomingHasSchedule = todayDate.isNotBlank() || tomorrowDate.isNotBlank()
            val existingHasSchedule = !prefs[Keys.CACHED_JSON].isNullOrBlank() &&
                (!prefs[Keys.CACHED_TODAY_DATE].isNullOrBlank() || !prefs[Keys.CACHED_TOMORROW_DATE].isNullOrBlank())
            if (!incomingHasSchedule && existingHasSchedule) {
                DiagnosticLogStore.warn(
                    "CACHE",
                    "Blocked overwriting valid cached schedule with empty payload (source=$sourceName/$sourceFormat)"
                )
                return@edit
            }
            prefs[Keys.CACHED_JSON] = json
            prefs[Keys.CACHED_SOURCE_FORMAT] = sourceFormat
            prefs[Keys.CACHED_SOURCE_NAME] = sourceName
            if (etag != null) prefs[Keys.CACHED_ETAG] = etag
            prefs[Keys.CACHED_HASH] = hash
            prefs[Keys.CACHED_TODAY_DATE] = todayDate
            prefs[Keys.CACHED_TODAY_HASH] = todayHash
            prefs[Keys.CACHED_TOMORROW_DATE] = tomorrowDate
            prefs[Keys.CACHED_TOMORROW_HASH] = tomorrowHash
            prefs[Keys.LAST_FETCH_TS] = timestamp
            prefs[Keys.IS_EMERGENCY] = emergency
            prefs[Keys.IS_FORMAT_CHANGED] = false
            prefs[Keys.BASELINE_ESTABLISHED] = true
            prefs[Keys.HAD_SCHEDULE_PREV] = hadSchedule
            prefs[Keys.LAST_ERROR] = ""
        }
    }

    suspend fun markUsingCache(error: String = "") {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_SOURCE_NAME] = ScheduleSource.CACHE.key
            prefs[Keys.LAST_ERROR] = error
        }
    }

    suspend fun touchFetchTimestamp(timestamp: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_FETCH_TS] = timestamp
            prefs[Keys.IS_FORMAT_CHANGED] = false
            prefs[Keys.LAST_ERROR] = ""
        }
    }

    suspend fun markFormatChanged(error: String = "Джерело змінило формат") {
        dataStore.edit { prefs ->
            prefs[Keys.IS_FORMAT_CHANGED] = true
            prefs[Keys.LAST_ERROR] = error
        }
    }

    suspend fun setLastError(error: String) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_ERROR] = error
        }
    }

    suspend fun clearCache() {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_JSON] = ""
            prefs[Keys.CACHED_SOURCE_FORMAT] = "svitlo"
            prefs[Keys.CACHED_SOURCE_NAME] = ""
            prefs[Keys.CACHED_ETAG] = ""
            prefs[Keys.CACHED_HASH] = ""
            prefs[Keys.CACHED_TODAY_DATE] = ""
            prefs[Keys.CACHED_TODAY_HASH] = ""
            prefs[Keys.CACHED_TOMORROW_DATE] = ""
            prefs[Keys.CACHED_TOMORROW_HASH] = ""
            prefs[Keys.LAST_FETCH_TS] = 0L
            prefs[Keys.IS_EMERGENCY] = false
            prefs[Keys.IS_FORMAT_CHANGED] = false
            prefs[Keys.BASELINE_ESTABLISHED] = false
            prefs[Keys.HAD_SCHEDULE_PREV] = false
            prefs[Keys.LAST_ERROR] = ""
        }
    }
}
