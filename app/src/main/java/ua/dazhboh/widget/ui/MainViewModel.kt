package ua.dazhboh.widget.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.dazhboh.widget.BuildConfig
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.update.ApkInstallLaunchResult
import ua.dazhboh.widget.data.update.ApkInstaller
import ua.dazhboh.widget.data.update.AppUpdateUiState
import ua.dazhboh.widget.data.update.GitHubUpdateChecker
import ua.dazhboh.widget.data.update.UpdateCheckResult
import ua.dazhboh.widget.data.RegionRepository
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.logic.ChangeDetector
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.logic.UiStateMapper
import ua.dazhboh.widget.data.logic.UiStrings
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.RegionSource
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.model.WidgetThemeMode
import ua.dazhboh.widget.data.model.WidgetUiState
import ua.dazhboh.widget.data.network.ScheduleRepository
import ua.dazhboh.widget.data.network.SettingsSnapshotScheduleCache
import ua.dazhboh.widget.data.network.YasnoAddressLookupClient
import ua.dazhboh.widget.data.network.YasnoAddressOption
import ua.dazhboh.widget.data.network.YasnoRegionOption
import ua.dazhboh.widget.data.network.YasnoResolvedGroup
import ua.dazhboh.widget.data.network.YasnoScheduleDataSource
import ua.dazhboh.widget.data.network.YasnoSettlementOption
import ua.dazhboh.widget.data.parser.ScheduleParser
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.data.prefs.SaveSettingsResult
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.data.stats.DailyScheduleSnapshot
import ua.dazhboh.widget.data.stats.ScheduleHistoryStore
import ua.dazhboh.widget.data.stats.ScheduleStatisticsCalculator
import ua.dazhboh.widget.data.stats.ScheduleStatisticsReport
import ua.dazhboh.widget.data.stats.StatsPeriod
import ua.dazhboh.widget.work.ScheduleFetchWorker
import java.time.Instant
import java.time.LocalDate

object ManualRegionDefaults {
    private val DNEM_EXTENDED_QUEUES: List<String> = (7..18).map { "$it.1" }
    private val KYIV_QUEUES: List<String> = (1..60).map { "$it.1" }

    /**
     * Returns all supported regions without excluding any oblast or city.
     */
    fun manualRegions(regions: List<RegionSource>): List<RegionSource> = regions

    /**
     * Resolves the region shown in the manual dropdown:
     * - Returns `null` on fresh launch when no region or address has been chosen yet (placeholder state).
     * - Otherwise returns the region matching [activeRegionId] (synced from manual pick or address lookup).
     */
    fun resolveInitialManualRegion(
        regions: List<RegionSource>,
        activeRegionId: String,
        hasResolvedAddress: Boolean = false
    ): RegionSource? {
        if (activeRegionId.isBlank()) return null
        return manualRegions(regions).firstOrNull { it.id == activeRegionId }
    }

    /**
     * Returns the queue/group set for [region]:
     * - Dnipropetrovsk Oblast / Dnipro DNEM: classic `1.1–6.2` plus DTEK DNEM groups `7.1–18.1`
     * - Kyiv: `1.1–60.1`
     * - Standard regions: `region.queues` (`1.1–6.2`)
     * Always ensures a non-blank [activeQueue] is present in the returned list.
     */
    fun queuesForRegion(
        region: RegionSource?,
        activeQueue: String = ""
    ): List<String> {
        if (region == null) return emptyList()
        val base = when (region.id) {
            "dnipropetrovska-oblast", "dnipro-dnem" ->
                (region.queues + DNEM_EXTENDED_QUEUES).distinct()
            "kyiv" ->
                if (region.queues.size >= 60) region.queues else (region.queues + KYIV_QUEUES).distinct()
            else -> region.queues
        }
        val cleanActive = activeQueue.trim()
        return if (cleanActive.isNotBlank() && cleanActive !in base) {
            base + cleanActive
        } else {
            base
        }
    }

    fun isQueueActive(
        displayedRegion: RegionSource?,
        queue: String,
        activeRegionId: String,
        activeQueue: String
    ): Boolean = displayedRegion != null &&
        displayedRegion.id == activeRegionId &&
        activeQueue.isNotBlank() &&
        queue == activeQueue
}

data class AddressLookupUiState(
    val expanded: Boolean = false,
    val isLoadingTarget: Boolean = false,
    val catalogReady: Boolean = false,
    val yasnoRegionId: Int? = null,
    val yasnoDsoId: Int? = null,
    val yasnoDsoName: String = "",
    val hasCities: Boolean = true,
    val cityQuery: String = "",
    val settlementSuggestions: List<YasnoSettlementOption> = emptyList(),
    val selectedSettlement: YasnoSettlementOption? = null,
    val isLoadingCities: Boolean = false,
    val streetQuery: String = "",
    val streetSuggestions: List<YasnoAddressOption> = emptyList(),
    val selectedStreet: YasnoAddressOption? = null,
    val isLoadingStreets: Boolean = false,
    val houseQuery: String = "",
    val houseSuggestions: List<YasnoAddressOption> = emptyList(),
    val selectedHouse: YasnoAddressOption? = null,
    val isLoadingHouses: Boolean = false,
    val isResolvingGroup: Boolean = false,
    val resolvedGroup: YasnoResolvedGroup? = null,
    val error: String? = null
)

data class FormDraftState(
    val name: String = "",
    val regionId: String = "",
    val queue: String = "",
    val resolvedFeedQueue: String = "",
    val resolvedFeedSummary: String = "",
    val notifyChanges: Boolean = true,
    val notifyReminders: Boolean = true,
    val reminderMinutes: Int = 15,
    val dndEnabled: Boolean = true,
    val dndStart: String = "23:00",
    val dndEnd: String = "07:00",
    val dndSilentMode: Boolean = false,
    val language: String = "system",
    val widgetThemeMode: WidgetThemeMode = WidgetThemeMode.DYNAMIC,
    val dataSourceMode: DataSourceMode = DataSourceMode.AUTO
) {
    val isSaveEnabled: Boolean
        get() = name.isNotBlank() && regionId.isNotBlank() && queue.isNotBlank()

    val effectiveFeedQueue: String
        get() = resolvedFeedQueue.trim().ifBlank { queue }

    /**
     * Applies a resolved Yasno address-lookup group to this draft:
     * - resolves [regionId] directly from the Yasno target (no top-level region picker needed)
     * - sets active display & feed group (`8.1`) across the app and widgets
     * - sets formatted [resolvedFeedSummary]
     * - automatically selects [DataSourceMode.YASNO]
     */
    fun withResolvedAddressGroup(
        resolved: YasnoResolvedGroup,
        summary: String,
        resolvedRegionId: String = resolved.appRegionId
    ): FormDraftState = copy(
        regionId = resolvedRegionId,
        queue = resolved.queueKey,
        resolvedFeedQueue = resolved.queueKey,
        resolvedFeedSummary = summary,
        dataSourceMode = DataSourceMode.YASNO
    )

    /**
     * Switches cleanly to a manually selected region and queue, clearing
     * any address-resolved override and reverting auto-forced YASNO mode to AUTO.
     */
    fun withManualSelection(
        manualRegionId: String,
        manualQueue: String
    ): FormDraftState {
        val wasAddressResolved = resolvedFeedQueue.isNotBlank()
        val nextMode = when {
            dataSourceMode == DataSourceMode.YASNO && !YasnoScheduleDataSource.isRegionSupported(manualRegionId) ->
                DataSourceMode.AUTO
            dataSourceMode == DataSourceMode.YASNO && wasAddressResolved ->
                DataSourceMode.AUTO
            else -> dataSourceMode
        }
        return copy(
            regionId = manualRegionId,
            queue = manualQueue,
            resolvedFeedQueue = "",
            resolvedFeedSummary = "",
            dataSourceMode = nextMode
        )
    }
}

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val draft: FormDraftState = FormDraftState(),
    val addressLookup: AddressLookupUiState = AddressLookupUiState(),
    val regions: List<RegionSource> = emptyList(),
    val widgetUiState: WidgetUiState = ScheduleCacheHelper.buildUiState(AppSettings(), Instant.now()),
    val previewWidgetUiState: WidgetUiState? = null,
    val isPreviewMode: Boolean = false,
    val isPreviewLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val formattedUpdatedAt: String = "",
    val formattedSourceUpdatedAt: String = "",
    val appUpdate: AppUpdateUiState = AppUpdateUiState.Idle,
    val showUpdateDialog: Boolean = false,
    val statsPeriod: StatsPeriod = StatsPeriod.WEEK,
    val statisticsPages: List<ScheduleStatisticsReport> = ScheduleStatisticsCalculator.buildPeriodPages(
        allSnapshots = emptyList(),
        period = StatsPeriod.WEEK,
        today = LocalDate.now(TimeUtils.KYIV_ZONE)
    )
) {
    val displayedWidgetUiState: WidgetUiState
        get() = if (isPreviewMode && previewWidgetUiState != null) previewWidgetUiState else widgetUiState

    val hasUnsavedChanges: Boolean
        get() = draft.name.trim() != settings.name ||
                draft.regionId != settings.regionId ||
                draft.queue != settings.queue ||
                draft.resolvedFeedQueue.trim() != settings.resolvedFeedQueue.trim() ||
                draft.notifyChanges != settings.notifyScheduleChanges ||
                draft.notifyReminders != settings.notifyReminders ||
                draft.reminderMinutes != settings.reminderMinutes ||
                draft.dndEnabled != settings.dndEnabled ||
                draft.dndStart != settings.dndStartTime ||
                draft.dndEnd != settings.dndEndTime ||
                draft.dndSilentMode != settings.dndSilentMode ||
                draft.language != settings.language ||
                draft.widgetThemeMode != settings.resolvedWidgetThemeMode ||
                draft.dataSourceMode != settings.resolvedDataSourceMode

    val isLocationSavedAndClean: Boolean
        get() = settings.isConfigured &&
                draft.name.trim() == settings.name &&
                draft.regionId == settings.regionId &&
                draft.queue == settings.queue &&
                draft.resolvedFeedQueue.trim() == settings.resolvedFeedQueue.trim()
}

/**
 * Bridge invoked by MainViewModel so background sync & widget redraw stay decoupled.
 */
object ScheduleSyncBridge {
    var onSettingsSaved: ((Application, SaveSettingsResult) -> Unit)? = null
    var onManualRefresh: ((Application) -> Unit)? = null
    var onWidgetRedraw: ((Application) -> Unit)? = null
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = UserPreferencesRepository(application)
    private val scheduleRepository = ScheduleRepository.createDefault(
        context = application,
        localCache = SettingsSnapshotScheduleCache(settingsProvider = { prefsRepo.settingsFlow.first() })
    )
    private val addressLookupClient = YasnoAddressLookupClient()
    private val updateChecker = GitHubUpdateChecker()
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastSilentUpdateCheckElapsedMs: Long = 0L
    private var cachedYasnoRegions: List<YasnoRegionOption>? = null
    private var addressCityJob: Job? = null
    private var addressStreetJob: Job? = null
    private var addressHouseJob: Job? = null
    private var addressGroupJob: Job? = null

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var draftInitialized = false
    private var lastStatsDate: LocalDate? = null
    private var isSystemDarkMode: Boolean =
        (application.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    // In-memory cache for instant live queue/region preview (never persisted until Save)
    private var cachedPrimaryRawJson: String? = null
    private val inMemoryRegionCache = mutableMapOf<String, Triple<String, String, ScheduleSource?>>() // regionId -> (rawJson, format, source)
    private var previewFetchJob: Job? = null

    init {
        loadRegions()
        observeSettings()
        observeScheduleHistory()
        observeManualRefreshWork()
        startClockTicker()
        checkForAppUpdate(silent = true)
    }

    private fun observeScheduleHistory() {
        viewModelScope.launch {
            ScheduleHistoryStore.observeAllSnapshots().collect {
                recomputeStatistics()
            }
        }
    }

    private fun recomputeStatistics(
        settingsOverride: AppSettings? = null,
        languageOverride: String? = null,
        periodOverride: StatsPeriod? = null
    ) {
        val current = _uiState.value
        val settings = settingsOverride ?: current.settings
        val language = languageOverride ?: current.draft.language
        val period = periodOverride ?: current.statsPeriod
        val isEn = LocaleHelper.isEnglish(getApplication(), language)
        val today = LocalDate.now(TimeUtils.KYIV_ZONE)
        lastStatsDate = today
        val snapshots = if (settings.isConfigured) {
            ScheduleHistoryStore.getSnapshotsForSettings(settings)
        } else {
            emptyList()
        }
        val pages = ScheduleStatisticsCalculator.buildPeriodPages(
            allSnapshots = snapshots,
            period = period,
            today = today,
            isEnglish = isEn
        )
        _uiState.update { state ->
            if (state.statisticsPages == pages && state.statsPeriod == period) {
                state
            } else {
                state.copy(statsPeriod = period, statisticsPages = pages)
            }
        }
    }

    fun onStatsPeriodChange(period: StatsPeriod) {
        if (_uiState.value.statsPeriod == period) return
        recomputeStatistics(periodOverride = period)
    }

    fun clearStatisticsHistory() {
        val s = _uiState.value.settings
        if (!s.isConfigured) return
        ScheduleHistoryStore.clearForAddress(s.regionId, s.effectiveFeedQueue)
        recomputeStatistics()
    }

    private fun observeManualRefreshWork() {
        viewModelScope.launch {
            WorkManager.getInstance(getApplication())
                .getWorkInfosForUniqueWorkFlow(ScheduleFetchWorker.ONE_TIME_WORK_NAME)
                .collect { infos ->
                    val running = infos.any {
                        it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                    }
                    _uiState.update { current ->
                        if (current.isRefreshing == running) current else current.copy(isRefreshing = running)
                    }
                }
        }
    }

    private fun loadRegions() {
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = try {
                getApplication<Application>().assets.open("sources.json").use {
                    RegionRepository.parseSources(it)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to parse assets/sources.json", e)
                emptyList()
            }
            _uiState.update { it.copy(regions = loaded) }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            prefsRepo.settingsFlow.distinctUntilChanged().collect { settings ->
                // Seed in-memory preview cache from persisted JSON so switching queues/regions is instant
                if (settings.cachedScheduleJson.isNotBlank()) {
                    if (settings.cachedSourceFormat == "svitlo") {
                        cachedPrimaryRawJson = settings.cachedScheduleJson
                    }
                    if (settings.regionId.isNotBlank()) {
                        val src = ScheduleSource.fromKey(settings.cachedSourceName.ifBlank { settings.cachedSourceFormat })
                        inMemoryRegionCache[settings.regionId] =
                            Triple(settings.cachedScheduleJson, settings.cachedSourceFormat, src)
                    }
                }

                val now = Instant.now()
                if (settings.isConfigured && settings.cachedScheduleJson.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        ScheduleHistoryStore.seedFromCachedSettings(settings, now)
                    }
                }
                val updatedStr = if (settings.lastFetchTimestamp > 0L) {
                    TimeUtils.formatKyivDate(Instant.ofEpochMilli(settings.lastFetchTimestamp))
                } else {
                    ""
                }
                val sourceUpdatedStr = if (settings.lastFetchTimestamp > 0L) {
                    TimeUtils.formatKyivDate(Instant.ofEpochMilli(settings.lastFetchTimestamp))
                } else {
                    val latestChange = ScheduleHistoryStore.getSnapshotsForSettings(settings).maxByOrNull { it.updatedAtEpochMs }?.updatedAtEpochMs ?: 0L
                    if (latestChange > 0L) TimeUtils.formatKyivDate(Instant.ofEpochMilli(latestChange)) else ""
                }
                _uiState.update { current ->
                    val nextDraft = if (!draftInitialized) {
                        draftInitialized = true
                        FormDraftState(
                            name = settings.name,
                            regionId = settings.regionId,
                            queue = settings.queue,
                            resolvedFeedQueue = settings.resolvedFeedQueue,
                            resolvedFeedSummary = settings.resolvedFeedSummary,
                            notifyChanges = settings.notifyScheduleChanges,
                            notifyReminders = settings.notifyReminders,
                            reminderMinutes = settings.reminderMinutes,
                            dndEnabled = settings.dndEnabled,
                            dndStart = settings.dndStartTime,
                            dndEnd = settings.dndEndTime,
                            dndSilentMode = settings.dndSilentMode,
                            language = settings.language,
                            widgetThemeMode = settings.resolvedWidgetThemeMode,
                            dataSourceMode = settings.resolvedDataSourceMode
                        )
                    } else {
                        // Never overwrite unsaved user drafts when DataStore emits updates
                        current.draft
                    }
                    val strings = resolveUiStrings(nextDraft.language)
                    val widgetState = ScheduleCacheHelper.buildUiState(
                        settings = settings,
                        now = now,
                        strings = strings,
                        themeMode = nextDraft.widgetThemeMode,
                        isSystemDark = isSystemDarkMode
                    )
                    val stillPreview = computeIsPreviewMode(settings, nextDraft)
                    val updatedPreview = if (stillPreview) {
                        buildPreviewFromMemory(
                            regionId = nextDraft.regionId,
                            feedQueue = nextDraft.effectiveFeedQueue,
                            displayQueue = nextDraft.queue,
                            now = now,
                            strings = strings,
                            themeMode = nextDraft.widgetThemeMode
                        ) ?: current.previewWidgetUiState
                    } else {
                        null
                    }
                    current.copy(
                        settings = settings,
                        draft = nextDraft,
                        widgetUiState = widgetState,
                        isPreviewMode = stillPreview,
                        previewWidgetUiState = updatedPreview,
                        formattedUpdatedAt = updatedStr,
                        formattedSourceUpdatedAt = sourceUpdatedStr,
                        errorMessage = settings.lastError.takeIf { err -> err.isNotBlank() }
                    )
                }
                recomputeStatistics(settingsOverride = settings)
            }
        }
    }

    private fun startClockTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                val s = _uiState.value
                if (s.settings.isConfigured || s.isPreviewMode) {
                    recomputeUiState()
                }
            }
        }
    }

    fun recomputeUiState() {
        val state = _uiState.value
        val now = Instant.now()
        val strings = resolveUiStrings(state.draft.language)
        val widgetState = ScheduleCacheHelper.buildUiState(
            settings = state.settings,
            now = now,
            strings = strings,
            themeMode = state.draft.widgetThemeMode,
            isSystemDark = isSystemDarkMode
        )
        val previewState = if (state.isPreviewMode) {
            buildPreviewFromMemory(
                regionId = state.draft.regionId,
                feedQueue = state.draft.effectiveFeedQueue,
                displayQueue = state.draft.queue,
                now = now,
                strings = strings,
                themeMode = state.draft.widgetThemeMode
            ) ?: state.previewWidgetUiState
        } else {
            null
        }
        _uiState.update { current ->
            if (current.widgetUiState == widgetState && current.previewWidgetUiState == previewState) {
                current
            } else {
                current.copy(
                    widgetUiState = widgetState,
                    previewWidgetUiState = previewState
                )
            }
        }
        val today = LocalDate.now(TimeUtils.KYIV_ZONE)
        if (lastStatsDate != today) {
            recomputeStatistics()
        }
    }

    fun onSystemDarkModeChanged(isDark: Boolean) {
        if (isSystemDarkMode == isDark) return
        isSystemDarkMode = isDark
        recomputeUiState()
    }

    // --- Draft field editors (preserved across language switches & recompositions) ---

    fun onNameChange(value: String) {
        _uiState.update { it.copy(draft = it.draft.copy(name = value)) }
    }

    fun onRegionSelect(region: RegionSource) {
        previewFetchJob?.cancel()
        cancelAddressLookupJobs()
        _uiState.update { current ->
            if (region.id == current.draft.regionId) {
                current
            } else {
                val updatedDraft = current.draft.withManualSelection(
                    manualRegionId = region.id,
                    manualQueue = ""
                )
                current.copy(
                    draft = updatedDraft,
                    addressLookup = AddressLookupUiState(),
                    isPreviewMode = false,
                    previewWidgetUiState = null,
                    isPreviewLoading = false
                )
            }
        }
    }

    fun onManualQueueSelect(region: RegionSource, queue: String) {
        previewFetchJob?.cancel()
        cancelAddressLookupJobs()
        _uiState.update { current ->
            val isSameResolvedQueue = region.id == current.draft.regionId &&
                current.draft.resolvedFeedQueue.isNotBlank() &&
                queue == current.draft.resolvedFeedQueue
            if (isSameResolvedQueue) {
                current
            } else {
                val updatedDraft = current.draft.withManualSelection(
                    manualRegionId = region.id,
                    manualQueue = queue
                )
                val nextLookup = if (region.id != current.draft.regionId) {
                    AddressLookupUiState()
                } else {
                    current.addressLookup.copy(
                        selectedHouse = null,
                        houseQuery = "",
                        resolvedGroup = null
                    )
                }
                current.copy(
                    draft = updatedDraft,
                    addressLookup = nextLookup
                )
            }
        }
        triggerPreviewIfNeeded()
    }

    fun onQueueSelect(queue: String) {
        _uiState.update { current ->
            val updatedDraft = current.draft.copy(queue = queue)
            current.copy(draft = updatedDraft)
        }
        triggerPreviewIfNeeded()
    }

    fun clearResolvedFeedQueue() {
        _uiState.update { current ->
            current.copy(
                draft = current.draft.copy(
                    resolvedFeedQueue = "",
                    resolvedFeedSummary = ""
                ),
                addressLookup = current.addressLookup.copy(
                    selectedHouse = null,
                    houseQuery = "",
                    resolvedGroup = null
                )
            )
        }
        triggerPreviewIfNeeded()
    }

    fun toggleAddressLookup() {
        val current = _uiState.value

        if (current.addressLookup.expanded) {
            cancelAddressLookupJobs()
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(expanded = false)) }
            return
        }

        _uiState.update {
            it.copy(
                addressLookup = AddressLookupUiState(
                    expanded = true,
                    isLoadingTarget = true
                )
            )
        }

        viewModelScope.launch {
            val regionsResult = cachedYasnoRegions?.let { Result.success(it) }
                ?: addressLookupClient.fetchRegions().onSuccess { cachedYasnoRegions = it }

            if (!_uiState.value.addressLookup.expanded) return@launch

            if (regionsResult.isFailure) {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(
                        addressLookup = it.addressLookup.copy(
                            isLoadingTarget = false,
                            catalogReady = false,
                            error = errText
                        )
                    )
                }
                return@launch
            }

            val regions = regionsResult.getOrThrow()
            val latestState = _uiState.value
            val isEn = LocaleHelper.isEnglish(getApplication(), latestState.draft.language)
            val savedSettings = latestState.settings
            val activeRegionId = latestState.draft.regionId
            val hasResolved = latestState.draft.resolvedFeedQueue.isNotBlank() &&
                YasnoScheduleDataSource.isRegionSupported(activeRegionId)

            val restoredTarget = if (hasResolved) {
                YasnoAddressLookupClient.resolveTargetForAppRegion(activeRegionId, regions)
            } else null

            val yasnoRegion = restoredTarget?.first
            val yasnoDso = restoredTarget?.second
            val dsoDisplayName = if (yasnoDso != null) {
                YasnoAddressLookupClient.friendlyDsoName(yasnoDso.id, yasnoDso.name, isEn)
            } else ""

            val canRestoreSavedSteps = restoredTarget != null && savedSettings.regionId == activeRegionId
            val restoredSettlement = if (canRestoreSavedSteps && yasnoRegion != null && yasnoDso != null) {
                if (!yasnoRegion.hasCities) {
                    val cityLabel = if (isEn && yasnoRegion.id == 25) "Kyiv" else yasnoRegion.name.ifBlank { "Київ" }
                    YasnoSettlementOption(
                        cityId = null,
                        value = cityLabel,
                        cityName = cityLabel,
                        yasnoRegionId = yasnoRegion.id,
                        yasnoDsoId = yasnoDso.id,
                        dsoName = dsoDisplayName,
                        appRegionId = activeRegionId,
                        hasCities = false
                    )
                } else if (savedSettings.addressCityId > 0 && savedSettings.addressCityName.isNotBlank()) {
                    YasnoSettlementOption(
                        cityId = savedSettings.addressCityId,
                        value = savedSettings.addressCityName,
                        cityName = savedSettings.addressCityName,
                        yasnoRegionId = yasnoRegion.id,
                        yasnoDsoId = yasnoDso.id,
                        dsoName = dsoDisplayName,
                        appRegionId = activeRegionId,
                        hasCities = true
                    )
                } else null
            } else null

            val restoredStreet = if (canRestoreSavedSteps && restoredSettlement != null &&
                savedSettings.addressStreetId > 0 && savedSettings.addressStreetName.isNotBlank()
            ) {
                YasnoAddressOption(savedSettings.addressStreetId, savedSettings.addressStreetName)
            } else null

            val restoredHouse = if (canRestoreSavedSteps && restoredStreet != null &&
                savedSettings.addressHouseId > 0 && savedSettings.addressHouseName.isNotBlank()
            ) {
                YasnoAddressOption(savedSettings.addressHouseId, savedSettings.addressHouseName)
            } else null

            val restoredGroup = if (hasResolved && yasnoRegion != null && yasnoDso != null) {
                val parts = latestState.draft.resolvedFeedQueue.split(".")
                val grp = parts.getOrNull(0)?.toIntOrNull()
                val sub = parts.getOrNull(1)?.toIntOrNull()
                if (grp != null && sub != null) {
                    YasnoResolvedGroup(
                        group = grp,
                        subgroup = sub,
                        dsoName = dsoDisplayName,
                        regionId = yasnoRegion.id,
                        dsoId = yasnoDso.id
                    )
                } else null
            } else null

            _uiState.update {
                it.copy(
                    addressLookup = it.addressLookup.copy(
                        isLoadingTarget = false,
                        catalogReady = true,
                        yasnoRegionId = yasnoRegion?.id,
                        yasnoDsoId = yasnoDso?.id,
                        yasnoDsoName = dsoDisplayName,
                        hasCities = yasnoRegion?.hasCities ?: true,
                        cityQuery = restoredSettlement?.value.orEmpty(),
                        selectedSettlement = restoredSettlement,
                        streetQuery = restoredStreet?.value.orEmpty(),
                        selectedStreet = restoredStreet,
                        houseQuery = restoredHouse?.value.orEmpty(),
                        selectedHouse = restoredHouse,
                        resolvedGroup = restoredGroup,
                        error = null
                    )
                )
            }
        }
    }

    fun onAddressCityQueryChange(query: String) {
        addressCityJob?.cancel()
        addressStreetJob?.cancel()
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()

        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    cityQuery = query,
                    selectedSettlement = null,
                    yasnoRegionId = null,
                    yasnoDsoId = null,
                    yasnoDsoName = "",
                    settlementSuggestions = if (query.isBlank()) emptyList() else it.addressLookup.settlementSuggestions,
                    streetQuery = "",
                    streetSuggestions = emptyList(),
                    selectedStreet = null,
                    houseQuery = "",
                    houseSuggestions = emptyList(),
                    selectedHouse = null,
                    resolvedGroup = null,
                    error = null
                )
            )
        }

        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(isLoadingCities = false, settlementSuggestions = emptyList())) }
            return
        }

        addressCityJob = viewModelScope.launch {
            delay(250L)
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(isLoadingCities = true, error = null)) }
            val regions = cachedYasnoRegions
                ?: addressLookupClient.fetchRegions().onSuccess { cachedYasnoRegions = it }.getOrNull()
            if (regions.isNullOrEmpty()) {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(addressLookup = it.addressLookup.copy(isLoadingCities = false, error = errText))
                }
                return@launch
            }

            val isEn = LocaleHelper.isEnglish(getApplication(), _uiState.value.draft.language)
            val result = addressLookupClient.searchSettlements(regions, trimmed, isEn)
            if (_uiState.value.addressLookup.cityQuery.trim() != trimmed) return@launch
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        addressLookup = it.addressLookup.copy(
                            isLoadingCities = false,
                            settlementSuggestions = result.getOrThrow().take(12),
                            error = null
                        )
                    )
                }
            } else {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(addressLookup = it.addressLookup.copy(isLoadingCities = false, error = errText))
                }
            }
        }
    }

    fun selectAddressSettlement(settlement: YasnoSettlementOption) {
        addressCityJob?.cancel()
        addressStreetJob?.cancel()
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()
        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    cityQuery = settlement.value,
                    selectedSettlement = settlement,
                    settlementSuggestions = emptyList(),
                    yasnoRegionId = settlement.yasnoRegionId,
                    yasnoDsoId = settlement.yasnoDsoId,
                    yasnoDsoName = settlement.dsoName,
                    hasCities = settlement.hasCities,
                    isLoadingCities = false,
                    streetQuery = "",
                    streetSuggestions = emptyList(),
                    selectedStreet = null,
                    houseQuery = "",
                    houseSuggestions = emptyList(),
                    selectedHouse = null,
                    resolvedGroup = null,
                    error = null
                )
            )
        }
        viewModelScope.launch {
            prefsRepo.saveAddressLookupStep(
                cityId = settlement.cityId ?: 0,
                cityName = settlement.cityName
            )
        }
    }

    fun onAddressStreetQueryChange(query: String) {
        addressStreetJob?.cancel()
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()

        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    streetQuery = query,
                    selectedStreet = null,
                    streetSuggestions = if (query.isBlank()) emptyList() else it.addressLookup.streetSuggestions,
                    houseQuery = "",
                    houseSuggestions = emptyList(),
                    selectedHouse = null,
                    resolvedGroup = null,
                    error = null
                )
            )
        }

        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(isLoadingStreets = false, streetSuggestions = emptyList())) }
            return
        }

        val lookup = _uiState.value.addressLookup
        val yasnoRegionId = lookup.yasnoRegionId ?: return
        val yasnoDsoId = lookup.yasnoDsoId ?: return
        val cityId = if (lookup.hasCities) lookup.selectedSettlement?.cityId ?: return else null

        addressStreetJob = viewModelScope.launch {
            delay(250L)
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(isLoadingStreets = true, error = null)) }
            val result = addressLookupClient.searchStreets(yasnoRegionId, yasnoDsoId, cityId, trimmed)
            if (_uiState.value.addressLookup.streetQuery.trim() != trimmed) return@launch
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        addressLookup = it.addressLookup.copy(
                            isLoadingStreets = false,
                            streetSuggestions = result.getOrThrow().take(12),
                            error = null
                        )
                    )
                }
            } else {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(addressLookup = it.addressLookup.copy(isLoadingStreets = false, error = errText))
                }
            }
        }
    }

    fun selectAddressStreet(street: YasnoAddressOption) {
        addressStreetJob?.cancel()
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()
        val selectedSettlement = _uiState.value.addressLookup.selectedSettlement
        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    streetQuery = street.value,
                    selectedStreet = street,
                    streetSuggestions = emptyList(),
                    isLoadingStreets = false,
                    houseQuery = "",
                    houseSuggestions = emptyList(),
                    selectedHouse = null,
                    resolvedGroup = null,
                    error = null
                )
            )
        }
        viewModelScope.launch {
            prefsRepo.saveAddressLookupStep(
                cityId = selectedSettlement?.cityId ?: 0,
                cityName = selectedSettlement?.cityName.orEmpty(),
                streetId = street.id,
                streetName = street.value
            )
        }
        // Automatically load available houses for the selected street
        fetchHousesForStreet(street.id, "")
    }

    fun onAddressHouseQueryChange(query: String) {
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()
        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    houseQuery = query,
                    selectedHouse = null,
                    resolvedGroup = null,
                    error = null
                )
            )
        }
        val streetId = _uiState.value.addressLookup.selectedStreet?.id ?: return
        fetchHousesForStreet(streetId, query.trim(), debounceMs = 200L)
    }

    private fun fetchHousesForStreet(streetId: Int, query: String, debounceMs: Long = 0L) {
        val lookup = _uiState.value.addressLookup
        val yasnoRegionId = lookup.yasnoRegionId ?: return
        val yasnoDsoId = lookup.yasnoDsoId ?: return
        val cityId = if (lookup.hasCities) lookup.selectedSettlement?.cityId ?: return else null

        addressHouseJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            _uiState.update { it.copy(addressLookup = it.addressLookup.copy(isLoadingHouses = true, error = null)) }
            val result = addressLookupClient.searchHouses(yasnoRegionId, yasnoDsoId, cityId, streetId, query)
            if (_uiState.value.addressLookup.selectedStreet?.id != streetId) return@launch
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        addressLookup = it.addressLookup.copy(
                            isLoadingHouses = false,
                            houseSuggestions = result.getOrThrow().take(24),
                            error = null
                        )
                    )
                }
            } else {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(addressLookup = it.addressLookup.copy(isLoadingHouses = false, error = errText))
                }
            }
        }
    }

    fun selectAddressHouse(house: YasnoAddressOption) {
        addressGroupJob?.cancel()
        val lookup = _uiState.value.addressLookup
        val yasnoRegionId = lookup.yasnoRegionId ?: return
        val yasnoDsoId = lookup.yasnoDsoId ?: return
        val cityId = if (lookup.hasCities) lookup.selectedSettlement?.cityId ?: return else null
        val streetId = lookup.selectedStreet?.id ?: return

        _uiState.update {
            it.copy(
                addressLookup = it.addressLookup.copy(
                    houseQuery = house.value,
                    selectedHouse = house,
                    isResolvingGroup = true,
                    resolvedGroup = null,
                    error = null
                )
            )
        }

        addressGroupJob = viewModelScope.launch {
            prefsRepo.saveAddressLookupStep(
                cityId = lookup.selectedSettlement?.cityId ?: 0,
                cityName = lookup.selectedSettlement?.cityName.orEmpty(),
                streetId = streetId,
                streetName = lookup.selectedStreet.value,
                houseId = house.id,
                houseName = house.value
            )
            val result = addressLookupClient.resolveGroup(
                regionId = yasnoRegionId,
                dsoId = yasnoDsoId,
                dsoName = lookup.yasnoDsoName,
                cityId = cityId,
                streetId = streetId,
                houseId = house.id
            )
            if (_uiState.value.addressLookup.selectedHouse?.id != house.id) return@launch
            if (result.isSuccess) {
                val resolved = result.getOrThrow()
                _uiState.update {
                    it.copy(
                        addressLookup = it.addressLookup.copy(
                            isResolvingGroup = false,
                            resolvedGroup = resolved,
                            error = null
                        )
                    )
                }
                // Automatically apply & persist resolved region/DSO + group and switch data source to YASNO
                applyResolvedAddressGroup(resolved)
            } else {
                val errText = LocaleHelper.getString(getApplication(), R.string.addr_lookup_error, _uiState.value.draft.language)
                _uiState.update {
                    it.copy(addressLookup = it.addressLookup.copy(isResolvingGroup = false, error = errText))
                }
            }
        }
    }

    fun applyResolvedAddressGroup(resolvedOverride: YasnoResolvedGroup? = null) {
        val app = getApplication<Application>()
        val state = _uiState.value
        val resolved = resolvedOverride ?: state.addressLookup.resolvedGroup ?: return
        val isEn = LocaleHelper.isEnglish(app, state.draft.language)
        val dsoDisplayName = YasnoAddressLookupClient.friendlyDsoName(resolved.dsoId, resolved.dsoName, isEn)
        val normalizedResolved = resolved.copy(dsoName = dsoDisplayName)
        val summary = YasnoAddressLookupClient.formatResolvedStatusText(
            queueKey = normalizedResolved.queueKey,
            dsoName = dsoDisplayName,
            isEnglish = isEn
        )
        val updatedDraft = state.draft.withResolvedAddressGroup(normalizedResolved, summary)
        val lookup = state.addressLookup

        DiagnosticLogStore.info(
            "UI",
            "Auto-applied address lookup: region=${updatedDraft.regionId}, queue=${updatedDraft.queue}, resolvedFeedQueue=${normalizedResolved.queueKey}, mode=${updatedDraft.dataSourceMode.key} ($summary)"
        )

        cachedPrimaryRawJson = null
        inMemoryRegionCache.clear()

        _uiState.update { current ->
            current.copy(
                draft = updatedDraft,
                addressLookup = current.addressLookup.copy(resolvedGroup = normalizedResolved)
            )
        }

        viewModelScope.launch {
            val saveResult = prefsRepo.saveResolvedAddressSelection(
                regionId = updatedDraft.regionId,
                displayQueue = updatedDraft.queue,
                resolvedFeedQueue = updatedDraft.resolvedFeedQueue,
                resolvedFeedSummary = updatedDraft.resolvedFeedSummary,
                cityId = lookup.selectedSettlement?.cityId ?: 0,
                cityName = lookup.selectedSettlement?.cityName.orEmpty(),
                streetId = lookup.selectedStreet?.id ?: 0,
                streetName = lookup.selectedStreet?.value.orEmpty(),
                houseId = lookup.selectedHouse?.id ?: 0,
                houseName = lookup.selectedHouse?.value.orEmpty(),
                autoSelectYasno = true
            )

            val isConfiguredNow = state.settings.name.isNotBlank() &&
                updatedDraft.regionId.isNotBlank() &&
                updatedDraft.queue.isNotBlank()
            if (isConfiguredNow) {
                val hook = ScheduleSyncBridge.onSettingsSaved
                if (hook != null) {
                    if (saveResult.shouldRefresh) {
                        _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
                    }
                    hook.invoke(app, saveResult)
                } else {
                    ScheduleSyncBridge.onWidgetRedraw?.invoke(app)
                    if (saveResult.shouldRefresh) {
                        performDirectFetch(bypassCache = true)
                    }
                }
            } else {
                triggerPreviewIfNeeded()
            }
        }
    }

    private fun cancelAddressLookupJobs() {
        addressCityJob?.cancel()
        addressStreetJob?.cancel()
        addressHouseJob?.cancel()
        addressGroupJob?.cancel()
    }

    fun resetPreview() {
        previewFetchJob?.cancel()
        _uiState.update { current ->
            val s = current.settings
            val restoredDraft = current.draft.copy(
                name = s.name,
                regionId = s.regionId,
                queue = s.queue,
                resolvedFeedQueue = s.resolvedFeedQueue,
                resolvedFeedSummary = s.resolvedFeedSummary
            )
            current.copy(
                draft = restoredDraft,
                isPreviewMode = false,
                previewWidgetUiState = null,
                isPreviewLoading = false
            )
        }
    }

    /**
     * Reverts ALL unsaved draft fields (location, notifications, DND, language) and preview state
     * back to the persisted DataStore values.
     */
    fun resetAllDrafts() {
        previewFetchJob?.cancel()
        cancelAddressLookupJobs()
        _uiState.update { current ->
            val s = current.settings
            val restoredDraft = FormDraftState(
                name = s.name,
                regionId = s.regionId,
                queue = s.queue,
                resolvedFeedQueue = s.resolvedFeedQueue,
                resolvedFeedSummary = s.resolvedFeedSummary,
                notifyChanges = s.notifyScheduleChanges,
                notifyReminders = s.notifyReminders,
                reminderMinutes = s.reminderMinutes,
                dndEnabled = s.dndEnabled,
                dndStart = s.dndStartTime,
                dndEnd = s.dndEndTime,
                dndSilentMode = s.dndSilentMode,
                language = s.language,
                widgetThemeMode = s.resolvedWidgetThemeMode,
                dataSourceMode = s.resolvedDataSourceMode
            )
            val now = Instant.now()
            val strings = resolveUiStrings(s.language)
            current.copy(
                draft = restoredDraft,
                addressLookup = AddressLookupUiState(),
                widgetUiState = ScheduleCacheHelper.buildUiState(
                    settings = s,
                    now = now,
                    strings = strings,
                    themeMode = s.resolvedWidgetThemeMode,
                    isSystemDark = isSystemDarkMode
                ),
                isPreviewMode = false,
                previewWidgetUiState = null,
                isPreviewLoading = false
            )
        }
        recomputeStatistics(languageOverride = _uiState.value.settings.language)
    }

    fun onNotifyChangesChange(enabled: Boolean) {
        _uiState.update { it.copy(draft = it.draft.copy(notifyChanges = enabled)) }
    }

    fun onNotifyRemindersChange(enabled: Boolean) {
        _uiState.update { it.copy(draft = it.draft.copy(notifyReminders = enabled)) }
    }

    fun onReminderMinutesChange(minutes: Int) {
        _uiState.update { it.copy(draft = it.draft.copy(reminderMinutes = minutes)) }
    }

    fun onDndEnabledChange(enabled: Boolean) {
        _uiState.update { it.copy(draft = it.draft.copy(dndEnabled = enabled)) }
    }

    fun onDndStartChange(time: String) {
        _uiState.update { it.copy(draft = it.draft.copy(dndStart = time)) }
    }

    fun onDndEndChange(time: String) {
        _uiState.update { it.copy(draft = it.draft.copy(dndEnd = time)) }
    }

    fun onDndSilentModeChange(enabled: Boolean) {
        _uiState.update { it.copy(draft = it.draft.copy(dndSilentMode = enabled)) }
    }

    fun onDataSourceModeChange(mode: DataSourceMode) {
        cachedPrimaryRawJson = null
        inMemoryRegionCache.clear()
        _uiState.update { it.copy(draft = it.draft.copy(dataSourceMode = mode)) }
        if (_uiState.value.isPreviewMode) {
            triggerPreviewIfNeeded()
        }
    }

    /**
     * Switches language dynamically in Compose without Activity.recreate().
     * Preserves all unsaved form fields; committed to DataStore & widgets on Save (or reverted on Reset).
     */
    fun onLanguageChange(language: String) {
        _uiState.update { current ->
            val updatedDraft = current.draft.copy(language = language)
            val strings = resolveUiStrings(language)
            val now = Instant.now()
            val updatedWidgetState = ScheduleCacheHelper.buildUiState(
                settings = current.settings,
                now = now,
                strings = strings,
                themeMode = updatedDraft.widgetThemeMode,
                isSystemDark = isSystemDarkMode
            )
            val updatedPreview = if (current.isPreviewMode) {
                buildPreviewFromMemory(
                    regionId = updatedDraft.regionId,
                    feedQueue = updatedDraft.effectiveFeedQueue,
                    displayQueue = updatedDraft.queue,
                    now = now,
                    strings = strings,
                    themeMode = updatedDraft.widgetThemeMode
                ) ?: current.previewWidgetUiState
            } else {
                null
            }
            current.copy(
                draft = updatedDraft,
                widgetUiState = updatedWidgetState,
                previewWidgetUiState = updatedPreview
            )
        }
        recomputeStatistics(languageOverride = language)
    }

    /**
     * Previews widget theme changes live on the top dashboard card without persisting until Save.
     */
    fun onWidgetThemeModeChange(mode: WidgetThemeMode) {
        _uiState.update { current ->
            val updatedDraft = current.draft.copy(widgetThemeMode = mode)
            val strings = resolveUiStrings(updatedDraft.language)
            val now = Instant.now()
            val updatedWidgetState = ScheduleCacheHelper.buildUiState(
                settings = current.settings,
                now = now,
                strings = strings,
                themeMode = mode,
                isSystemDark = isSystemDarkMode
            )
            val updatedPreview = if (current.isPreviewMode) {
                buildPreviewFromMemory(
                    regionId = updatedDraft.regionId,
                    feedQueue = updatedDraft.effectiveFeedQueue,
                    displayQueue = updatedDraft.queue,
                    now = now,
                    strings = strings,
                    themeMode = mode
                ) ?: current.previewWidgetUiState
            } else {
                null
            }
            current.copy(
                draft = updatedDraft,
                widgetUiState = updatedWidgetState,
                previewWidgetUiState = updatedPreview
            )
        }
    }

    fun refreshNow() {
        val app = getApplication<Application>()
        val settings = _uiState.value.settings
        if (!settings.isConfigured) return

        DiagnosticLogStore.info(
            "UI",
            "Manual refresh requested (region=${settings.regionId}, queue=${settings.queue}, feedQueue=${settings.effectiveFeedQueue}, mode=${settings.resolvedDataSourceMode.key})"
        )

        val hook = ScheduleSyncBridge.onManualRefresh
        if (hook != null) {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            hook.invoke(app)
            return
        }

        viewModelScope.launch {
            performDirectFetch(bypassCache = true)
        }
    }

    fun saveCurrentDraft() {
        val app = getApplication<Application>()
        val d = _uiState.value.draft
        if (!d.isSaveEnabled) return

        previewFetchJob?.cancel()
        viewModelScope.launch {
            val saveResult = prefsRepo.saveAllSettings(
                name = d.name,
                regionId = d.regionId,
                queue = d.queue,
                notifyChanges = d.notifyChanges,
                notifyReminders = d.notifyReminders,
                reminderMinutes = d.reminderMinutes,
                dndEnabled = d.dndEnabled,
                dndStart = d.dndStart,
                dndEnd = d.dndEnd,
                dndSilentMode = d.dndSilentMode,
                language = d.language,
                widgetThemeMode = d.widgetThemeMode.key,
                dataSourceMode = d.dataSourceMode.key,
                resolvedFeedQueue = d.resolvedFeedQueue,
                resolvedFeedSummary = d.resolvedFeedSummary
            )

            DiagnosticLogStore.info(
                "UI",
                "Settings saved (region=${d.regionId}, queue=${d.queue}, feedQueue=${d.effectiveFeedQueue}, mode=${d.dataSourceMode.key}, theme=${d.widgetThemeMode.key}, addressChanged=${saveResult.addressChanged}, sourceChanged=${saveResult.sourceModeChanged})"
            )

            _uiState.update {
                it.copy(
                    draft = it.draft.copy(name = d.name.trim()),
                    isPreviewMode = false,
                    previewWidgetUiState = null,
                    isPreviewLoading = false
                )
            }

            val hook = ScheduleSyncBridge.onSettingsSaved
            if (hook != null) {
                if (saveResult.shouldRefresh) {
                    _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
                }
                hook.invoke(app, saveResult)
            } else {
                ScheduleSyncBridge.onWidgetRedraw?.invoke(app)
                if (saveResult.shouldRefresh) {
                    performDirectFetch(bypassCache = true)
                }
            }
        }
    }

    private fun computeIsPreviewMode(settings: AppSettings, draft: FormDraftState): Boolean {
        if (draft.regionId.isBlank() || draft.queue.isBlank()) return false
        if (!settings.isConfigured) return true
        return draft.regionId != settings.regionId ||
            draft.queue != settings.queue ||
            draft.resolvedFeedQueue.trim() != settings.resolvedFeedQueue.trim()
    }

    private fun triggerPreviewIfNeeded() {
        previewFetchJob?.cancel()
        val state = _uiState.value
        val draft = state.draft
        val settings = state.settings

        if (!computeIsPreviewMode(settings, draft)) {
            _uiState.update {
                it.copy(
                    isPreviewMode = false,
                    previewWidgetUiState = null,
                    isPreviewLoading = false
                )
            }
            return
        }

        val now = Instant.now()
        val strings = resolveUiStrings(draft.language)
        val feedQueue = draft.effectiveFeedQueue

        // Instant in-memory preview if JSON is already cached (e.g. switching queues 1.1 -> 1.2 -> 2.1)
        val instantPreview = buildPreviewFromMemory(
            regionId = draft.regionId,
            feedQueue = feedQueue,
            displayQueue = draft.queue,
            now = now,
            strings = strings,
            themeMode = draft.widgetThemeMode
        )
        if (instantPreview != null) {
            _uiState.update {
                it.copy(
                    isPreviewMode = true,
                    previewWidgetUiState = instantPreview,
                    isPreviewLoading = false
                )
            }
            return
        }

        // Otherwise fetch into memory ONLY (do NOT touch DataStore, widgets, or alarms)
        val region = state.regions.find { it.id == draft.regionId } ?: return
        _uiState.update { it.copy(isPreviewMode = true, isPreviewLoading = true) }

        previewFetchJob = viewModelScope.launch {
            val fetchNow = Instant.now()
            val result = withContext(Dispatchers.IO) {
                scheduleRepository.fetchSchedule(
                    region = region,
                    queue = feedQueue,
                    now = fetchNow,
                    persistToCache = false,
                    mode = draft.dataSourceMode
                )
            }
            val latest = _uiState.value
            if (latest.draft.regionId != draft.regionId ||
                latest.draft.queue != draft.queue ||
                latest.draft.effectiveFeedQueue != feedQueue
            ) {
                return@launch
            }
            val latestStrings = resolveUiStrings(latest.draft.language)

            if (result.isSuccess) {
                val fetched = result.getOrThrow()
                if (fetched.rawJson.isNotBlank()) {
                    if (fetched.sourceFormat == "svitlo") {
                        cachedPrimaryRawJson = fetched.rawJson
                    }
                    inMemoryRegionCache[draft.regionId] = Triple(fetched.rawJson, fetched.sourceFormat, fetched.source)
                }
                val previewUi = UiStateMapper.mapToUiState(
                    schedule = fetched.bundle,
                    emergency = fetched.bundle.isEmergency,
                    now = fetchNow,
                    isConfigured = true,
                    isStale = false,
                    queueName = draft.queue,
                    strings = latestStrings,
                    themeMode = latest.draft.widgetThemeMode,
                    isSystemDark = isSystemDarkMode
                )
                _uiState.update {
                    it.copy(
                        isPreviewMode = true,
                        previewWidgetUiState = previewUi,
                        isPreviewLoading = false
                    )
                }
            } else {
                DiagnosticLogStore.warn(
                    "UI",
                    "Preview fetch failed for region=${draft.regionId}, queue=${draft.queue}, feedQueue=$feedQueue (mode=${draft.dataSourceMode.key}): ${result.exceptionOrNull()?.message}"
                )
                val noDataState = UiStateMapper.mapToUiState(
                    schedule = null,
                    emergency = false,
                    now = fetchNow,
                    isConfigured = true,
                    isStale = false,
                    queueName = draft.queue,
                    strings = latestStrings,
                    themeMode = latest.draft.widgetThemeMode,
                    isSystemDark = isSystemDarkMode
                )
                _uiState.update {
                    it.copy(
                        isPreviewMode = true,
                        previewWidgetUiState = noDataState,
                        isPreviewLoading = false
                    )
                }
            }
        }
    }

    private fun buildPreviewFromMemory(
        regionId: String,
        feedQueue: String,
        displayQueue: String,
        now: Instant,
        strings: UiStrings,
        themeMode: WidgetThemeMode = _uiState.value.draft.widgetThemeMode
    ): WidgetUiState? {
        val triple = inMemoryRegionCache[regionId]
            ?: cachedPrimaryRawJson?.let { Triple(it, "svitlo", ScheduleSource.UA_MONITOR) }
            ?: return null

        val (rawJson, format, cachedSource) = triple
        val parsed: ScheduleBundle = when (format) {
            "yasno" -> ScheduleParser.parseYasnoJson(rawJson, feedQueue, now)
            "mrkaktuz" -> ScheduleParser.parseMrKaktuzJson(rawJson, feedQueue, now)
            "oblenergo" -> ScheduleParser.parseOblenergoJson(rawJson, feedQueue, now, regionId)
            else -> ScheduleParser.parsePrimaryJson(rawJson, regionId, feedQueue, now)
        }
        if (!parsed.hasScheduleData()) return null
        val bundle = if (cachedSource != null) {
            parsed.copy(source = cachedSource, sourceName = cachedSource.displayName(strings.isEnglish))
        } else {
            parsed
        }
        return UiStateMapper.mapToUiState(
            schedule = bundle,
            emergency = bundle.isEmergency,
            now = now,
            isConfigured = true,
            isStale = false,
            queueName = displayQueue,
            strings = strings,
            themeMode = themeMode,
            isSystemDark = isSystemDarkMode
        )
    }

    private suspend fun performDirectFetch(bypassCache: Boolean) {
        val app = getApplication<Application>()
        val settings = prefsRepo.settingsFlow.first()
        if (!settings.isConfigured) return

        val region = _uiState.value.regions.find { it.id == settings.regionId } ?: return
        _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }

        val now = Instant.now()
        val sourceMode = settings.resolvedDataSourceMode
        val feedQueue = settings.effectiveFeedQueue
        val result = withContext(Dispatchers.IO) {
            scheduleRepository.fetchSchedule(
                region = region,
                queue = feedQueue,
                now = now,
                persistToCache = false,
                mode = sourceMode
            )
        }

        if (result.isSuccess) {
            val fetched = result.getOrThrow()
            if (fetched.source == ScheduleSource.CACHE) {
                if (sourceMode == DataSourceMode.CACHE) {
                    prefsRepo.markUsingCache("")
                } else {
                    val errMsg = LocaleHelper.getString(app, R.string.error_network, settings.language)
                    prefsRepo.markUsingCache(errMsg)
                }
            } else {
                val bundle = fetched.bundle
                if (bundle.isFormatChanged) {
                    prefsRepo.markFormatChanged(LocaleHelper.getString(app, R.string.format_changed, settings.language))
                } else if (bundle.hasScheduleData()) {
                    prefsRepo.saveScheduleCache(
                        json = fetched.rawJson,
                        sourceFormat = fetched.sourceFormat,
                        sourceName = fetched.source.key,
                        etag = fetched.etag,
                        hash = ChangeDetector.computeHash(bundle),
                        todayDate = bundle.today?.date?.toString() ?: "",
                        todayHash = ChangeDetector.computeDayHash(bundle.today),
                        tomorrowDate = bundle.tomorrow?.date?.toString() ?: "",
                        tomorrowHash = ChangeDetector.computeDayHash(bundle.tomorrow),
                        timestamp = now.toEpochMilli(),
                        emergency = bundle.isEmergency,
                        hadSchedule = bundle.today != null
                    )
                    ScheduleHistoryStore.recordBundle(
                        regionId = settings.regionId,
                        effectiveFeedQueue = feedQueue,
                        bundle = bundle,
                        now = now
                    )
                } else {
                    DiagnosticLogStore.warn(
                        "UI",
                        "Skipped saving empty schedule payload for region=${settings.regionId}, feedQueue=$feedQueue"
                    )
                }
            }
            ScheduleSyncBridge.onWidgetRedraw?.invoke(app)
        } else {
            DiagnosticLogStore.error(
                "UI",
                "Direct fetch failed for region=${settings.regionId}, queue=${settings.queue}, feedQueue=$feedQueue (mode=${sourceMode.key}): ${result.exceptionOrNull()?.message}"
            )
            val errRes = if (sourceMode == DataSourceMode.CACHE) R.string.error_cache_empty else R.string.error_network
            val errMsg = LocaleHelper.getString(app, errRes, settings.language)
            prefsRepo.setLastError(errMsg)
        }

        _uiState.update { it.copy(isRefreshing = false) }
    }

    // --- In-App Update (GitHub Releases API) ---

    private fun hasActiveInternet(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }

    fun onAppResumed() {
        recomputeUiState()
        recomputeStatistics()
        onResumeCheckInstallPermission()
        val current = _uiState.value.appUpdate
        val busyOrReady = updateCheckJob?.isActive == true ||
            current is AppUpdateUiState.Checking ||
            current is AppUpdateUiState.Downloading ||
            current is AppUpdateUiState.ReadyToInstall ||
            current is AppUpdateUiState.NeedsInstallPermission
        val nowElapsed = SystemClock.elapsedRealtime()
        val withinCooldown = lastSilentUpdateCheckElapsedMs > 0L &&
            (nowElapsed - lastSilentUpdateCheckElapsedMs) < MIN_SILENT_UPDATE_CHECK_INTERVAL_MS
        if (!busyOrReady && !withinCooldown && hasActiveInternet()) {
            checkForAppUpdate(silent = true)
        }
    }

    fun onUpdateSettingsButtonClick() {
        when (val current = _uiState.value.appUpdate) {
            is AppUpdateUiState.Available -> {
                if (current.release.hasApkAsset) {
                    downloadAndInstallUpdate()
                } else {
                    openUpdateDialog()
                }
            }
            is AppUpdateUiState.Downloading -> openUpdateDialog()
            is AppUpdateUiState.ReadyToInstall -> triggerInstallForDownloadedApk()
            is AppUpdateUiState.NeedsInstallPermission -> openUpdateDialog()
            is AppUpdateUiState.Error -> {
                if (current.release?.hasApkAsset == true) {
                    downloadAndInstallUpdate()
                } else {
                    checkForAppUpdate(silent = false)
                }
            }
            AppUpdateUiState.Checking -> Unit
            AppUpdateUiState.Idle,
            is AppUpdateUiState.UpToDate -> checkForAppUpdate(silent = false)
        }
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        if (_uiState.value.appUpdate is AppUpdateUiState.Downloading) return
        if (!hasActiveInternet()) {
            if (!silent) {
                val offlineMsg = LocaleHelper.getString(
                    getApplication(),
                    R.string.update_offline_error,
                    _uiState.value.draft.language
                )
                _uiState.update {
                    it.copy(
                        appUpdate = AppUpdateUiState.Error(offlineMsg),
                        showUpdateDialog = true
                    )
                }
            }
            return
        }

        updateCheckJob?.cancel()
        if (silent) {
            lastSilentUpdateCheckElapsedMs = SystemClock.elapsedRealtime()
        } else {
            _uiState.update {
                it.copy(
                    appUpdate = AppUpdateUiState.Checking,
                    showUpdateDialog = true
                )
            }
        }
        updateCheckJob = viewModelScope.launch {
            when (val result = updateChecker.checkForUpdate(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            appUpdate = AppUpdateUiState.Available(result.release),
                            showUpdateDialog = if (!silent) true else it.showUpdateDialog
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update { current ->
                        current.copy(
                            appUpdate = AppUpdateUiState.UpToDate(result.currentVersion),
                            showUpdateDialog = if (!silent) true else current.showUpdateDialog
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    if (!silent) {
                        _uiState.update {
                            it.copy(
                                appUpdate = AppUpdateUiState.Error(result.message),
                                showUpdateDialog = true
                            )
                        }
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = true) }
    }

    fun dismissUpdateDialog() {
        _uiState.update { current ->
            val resetState = when (val st = current.appUpdate) {
                is AppUpdateUiState.Error -> if (st.release == null) AppUpdateUiState.Idle else st
                else -> st
            }
            current.copy(showUpdateDialog = false, appUpdate = resetState)
        }
    }

    fun downloadAndInstallUpdate() {
        val currentState = _uiState.value.appUpdate
        val release = when (currentState) {
            is AppUpdateUiState.Available -> currentState.release
            is AppUpdateUiState.Error -> currentState.release
            is AppUpdateUiState.ReadyToInstall -> {
                triggerInstallForDownloadedApk()
                return
            }
            is AppUpdateUiState.NeedsInstallPermission -> {
                triggerInstallForDownloadedApk()
                return
            }
            else -> null
        } ?: return

        if (!release.hasApkAsset) return

        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                appUpdate = AppUpdateUiState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes
                ),
                showUpdateDialog = true
            )
        }

        val app = getApplication<Application>()
        updateDownloadJob = viewModelScope.launch {
            val result = updateChecker.downloadApk(
                release = release,
                cacheDir = app.cacheDir,
                onProgress = { downloaded, total ->
                    _uiState.update { current ->
                        if (current.appUpdate is AppUpdateUiState.Downloading) {
                            current.copy(
                                appUpdate = AppUpdateUiState.Downloading(
                                    release = release,
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
            )

            result.onSuccess { apkFile ->
                _uiState.update {
                    it.copy(appUpdate = AppUpdateUiState.ReadyToInstall(release, apkFile))
                }
                launchApkInstaller(release, apkFile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        appUpdate = AppUpdateUiState.Error(
                            message = err.message ?: err::class.java.simpleName,
                            release = release
                        )
                    )
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { current ->
            val next = when (val st = current.appUpdate) {
                is AppUpdateUiState.Downloading -> AppUpdateUiState.Available(st.release)
                else -> st
            }
            current.copy(appUpdate = next)
        }
    }

    fun triggerInstallForDownloadedApk() {
        when (val state = _uiState.value.appUpdate) {
            is AppUpdateUiState.ReadyToInstall -> launchApkInstaller(state.release, state.apkFile)
            is AppUpdateUiState.NeedsInstallPermission -> launchApkInstaller(state.release, state.apkFile)
            else -> Unit
        }
    }

    fun onResumeCheckInstallPermission() {
        val state = _uiState.value.appUpdate
        if (state is AppUpdateUiState.NeedsInstallPermission &&
            ApkInstaller.canRequestPackageInstalls(getApplication())
        ) {
            launchApkInstaller(state.release, state.apkFile)
        }
    }

    private fun launchApkInstaller(release: ua.dazhboh.widget.data.update.GitHubReleaseInfo, apkFile: java.io.File) {
        val app = getApplication<Application>()
        when (val launchResult = ApkInstaller.installApkOrRequestPermission(app, apkFile)) {
            ApkInstallLaunchResult.Launched -> {
                _uiState.update {
                    it.copy(appUpdate = AppUpdateUiState.ReadyToInstall(release, apkFile))
                }
            }
            ApkInstallLaunchResult.PermissionRequired -> {
                _uiState.update {
                    it.copy(
                        appUpdate = AppUpdateUiState.NeedsInstallPermission(release, apkFile),
                        showUpdateDialog = true
                    )
                }
            }
            is ApkInstallLaunchResult.Failed -> {
                _uiState.update {
                    it.copy(
                        appUpdate = AppUpdateUiState.Error(launchResult.message, release),
                        showUpdateDialog = true
                    )
                }
            }
        }
    }

    private fun resolveUiStrings(languageCode: String): UiStrings {
        val isEn = LocaleHelper.isEnglish(getApplication(), languageCode)
        return if (isEn) UiStrings.EN else UiStrings.UK
    }

    companion object {
        private const val MIN_SILENT_UPDATE_CHECK_INTERVAL_MS = 60_000L
    }
}
