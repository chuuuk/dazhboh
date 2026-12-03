package ua.dazhboh.widget.work

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import ua.dazhboh.widget.R
import ua.dazhboh.widget.alarms.AlarmScheduler
import ua.dazhboh.widget.data.RegionRepository
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.logic.ChangeDetector
import ua.dazhboh.widget.data.logic.IntervalMerger
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.model.DaySchedule
import ua.dazhboh.widget.data.model.PowerState
import ua.dazhboh.widget.data.model.ScheduleSource
import ua.dazhboh.widget.data.network.ScheduleRepository
import ua.dazhboh.widget.data.network.SettingsSnapshotScheduleCache
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.data.stats.ScheduleHistoryStore
import ua.dazhboh.widget.notifications.NotificationHelper
import ua.dazhboh.widget.ui.LocaleHelper
import ua.dazhboh.widget.widget.GlanceWidgetUpdater
import java.time.Instant
import java.time.LocalTime

class ScheduleFetchWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val PERIODIC_WORK_NAME = "dazhboh_periodic_fetch"
        const val ONE_TIME_WORK_NAME = "dazhboh_manual_fetch"
        const val HEARTBEAT_WORK_NAME = "dazhboh_heartbeat_fetch"
        const val KEY_BYPASS_CACHE = "bypass_cache"
        private const val FOREGROUND_NOTIF_ID = 1099
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        NotificationHelper.createChannels(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, NotificationHelper.CHANNEL_ID_SILENT)
            .setSmallIcon(R.drawable.ic_bulb_yellow)
            .setContentTitle(applicationContext.getString(R.string.app_name))
            .setContentText(applicationContext.getString(R.string.btn_refresh))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOngoing(true)
            .build()
        return ForegroundInfo(FOREGROUND_NOTIF_ID, notification)
    }

    override suspend fun doWork(): Result {
        return try {
            val prefsRepo = UserPreferencesRepository(applicationContext)
            val settings = prefsRepo.settingsFlow.first()

            // Do not fetch until name, region and queue are saved
            if (!settings.isConfigured) {
                return Result.success()
            }

            val regions = applicationContext.assets.open("sources.json").use {
                RegionRepository.parseSources(it)
            }
            val region = regions.find { it.id == settings.regionId }
                ?: return Result.success()

            val now = Instant.now()
            val sourceMode = settings.resolvedDataSourceMode
            val feedQueue = settings.effectiveFeedQueue
            val repository = ScheduleRepository.createDefault(
                context = applicationContext,
                localCache = SettingsSnapshotScheduleCache(settingsProvider = { settings })
            )

            val fetchResult = repository.fetchSchedule(
                region = region,
                queue = feedQueue,
                now = now,
                persistToCache = false,
                mode = sourceMode
            )

            if (fetchResult.isFailure) {
                DiagnosticLogStore.error(
                    "WORKER",
                    "Worker fetch failed (attempt=$runAttemptCount, mode=${sourceMode.key}, region=${settings.regionId}, queue=${settings.queue}, feedQueue=$feedQueue): ${fetchResult.exceptionOrNull()?.message}"
                )
                val errRes = if (sourceMode == DataSourceMode.CACHE) {
                    R.string.error_cache_empty
                } else {
                    R.string.error_network
                }
                val errMsg = LocaleHelper.getString(applicationContext, errRes, settings.language)
                prefsRepo.setLastError(errMsg)
                GlanceWidgetUpdater.updateAllNow(applicationContext)
                return if (sourceMode == DataSourceMode.CACHE) {
                    Result.success()
                } else if (runAttemptCount < 3) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }

            val fetched = fetchResult.getOrThrow()

            // Local Cache result: intentional in CACHE mode, or offline fallback for network modes
            if (fetched.source == ScheduleSource.CACHE) {
                if (sourceMode == DataSourceMode.CACHE) {
                    prefsRepo.markUsingCache("")
                    GlanceWidgetUpdater.updateAllNow(applicationContext)
                    AlarmScheduler.rescheduleAllFromCache(applicationContext, now, preloadedSettings = settings)
                    return Result.success()
                }
                val errMsg = LocaleHelper.getString(applicationContext, R.string.error_network, settings.language)
                prefsRepo.markUsingCache(errMsg)
                GlanceWidgetUpdater.updateAllNow(applicationContext)
                AlarmScheduler.rescheduleAllFromCache(applicationContext, now, preloadedSettings = settings)
                return if (runAttemptCount < 3) Result.retry() else Result.failure()
            }

            val bundle = fetched.bundle
            if (bundle.isFormatChanged) {
                // Keep cached schedule intact, mark format changed
                val fmtMsg = LocaleHelper.getString(applicationContext, R.string.format_changed, settings.language)
                prefsRepo.markFormatChanged(fmtMsg)
                GlanceWidgetUpdater.updateAllNow(applicationContext)
                return Result.success()
            }
            if (!bundle.hasScheduleData()) {
                DiagnosticLogStore.warn(
                    "WORKER",
                    "Ignoring empty schedule payload for region=${settings.regionId}, feedQueue=$feedQueue to protect cache"
                )
                return Result.success()
            }

            val newHash = ChangeDetector.computeHash(bundle)
            val newTodayDate = bundle.today?.date?.toString() ?: ""
            val newTodayHash = ChangeDetector.computeDayHash(bundle.today)
            val newTomorrowDate = bundle.tomorrow?.date?.toString() ?: ""
            val newTomorrowHash = ChangeDetector.computeDayHash(bundle.tomorrow)
            val hasTodaySchedule = bundle.today != null

            // Notifications (ONLY after baseline is established; baseline first fetch never notifies)
            if (settings.baselineEstablished) {
                // 1. Emergency transitions
                if (!settings.isEmergency && bundle.isEmergency) {
                    NotificationHelper.notifyEmergencyStarted(applicationContext, settings, now)
                } else if (settings.isEmergency && !bundle.isEmergency) {
                    NotificationHelper.notifyEmergencyEnded(applicationContext, settings, now)
                }

                // 2. Schedule cancelled or per-day schedule updated / newly published
                if (settings.hadSchedulePreviously && !hasTodaySchedule && !bundle.isEmergency) {
                    NotificationHelper.notifyScheduleCancelled(applicationContext, settings, now)
                } else if (settings.notifyScheduleChanges) {
                    // 3. Per-day hash comparison (handles midnight rollover gracefully)
                    val prevHashForToday = when (newTodayDate) {
                        settings.cachedTodayDate -> settings.cachedTodayHash
                        settings.cachedTomorrowDate -> settings.cachedTomorrowHash
                        else -> ""
                    }
                    val prevHashForTomorrow = when (newTomorrowDate) {
                        settings.cachedTomorrowDate -> settings.cachedTomorrowHash
                        settings.cachedTodayDate -> settings.cachedTodayHash
                        else -> ""
                    }

                    val todayChanged = newTodayHash.isNotBlank() && newTodayHash != prevHashForToday
                    val tomorrowChanged = newTomorrowHash.isNotBlank() && newTomorrowHash != prevHashForTomorrow

                    if (todayChanged && bundle.today != null) {
                        NotificationHelper.notifyScheduleUpdated(
                            context = applicationContext,
                            settings = settings,
                            outageRangesText = formatOutagesForNotification(bundle.today, settings.language),
                            isTomorrow = false,
                            now = now
                        )
                    }
                    if (tomorrowChanged && bundle.tomorrow != null) {
                        NotificationHelper.notifyScheduleUpdated(
                            context = applicationContext,
                            settings = settings,
                            outageRangesText = formatOutagesForNotification(bundle.tomorrow, settings.language),
                            isTomorrow = true,
                            now = now
                        )
                    }
                }
            }

            prefsRepo.saveScheduleCache(
                json = fetched.rawJson,
                sourceFormat = fetched.sourceFormat,
                sourceName = fetched.source.key,
                etag = fetched.etag,
                hash = newHash,
                todayDate = newTodayDate,
                todayHash = newTodayHash,
                tomorrowDate = newTomorrowDate,
                tomorrowHash = newTomorrowHash,
                timestamp = now.toEpochMilli(),
                emergency = bundle.isEmergency,
                hadSchedule = hasTodaySchedule
            )
            ScheduleHistoryStore.recordBundle(
                regionId = settings.regionId,
                effectiveFeedQueue = feedQueue,
                bundle = bundle,
                now = now
            )

            // Update widget & reschedule all alarms with fresh data
            val updatedSettings = prefsRepo.settingsFlow.first()
            GlanceWidgetUpdater.updateAllNow(applicationContext)
            AlarmScheduler.scheduleRedrawAlarm(applicationContext, now)
            AlarmScheduler.scheduleHeartbeatAlarm(applicationContext, now)
            AlarmScheduler.scheduleBoundaryAlarm(applicationContext, bundle, now)
            AlarmScheduler.scheduleNextReminder(applicationContext, bundle, updatedSettings, now)

            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun formatOutagesForNotification(day: DaySchedule, languageCode: String): String {
        val intervals = IntervalMerger.mergeDaySchedule(day)
        val offIntervals = intervals.filter { it.state == PowerState.OFF }
        if (offIntervals.isEmpty()) {
            return LocaleHelper.getString(applicationContext, R.string.all_day_on, languageCode)
        }
        return offIntervals.joinToString("; ") { interval ->
            if (interval.isAllDay) {
                "00:00-24:00"
            } else {
                val endStr = if (interval.end == LocalTime.MIDNIGHT) "00:00" else "%02d:%02d".format(interval.end.hour, interval.end.minute)
                "%02d:%02d-%s".format(interval.start.hour, interval.start.minute, endStr)
            }
        }
    }
}
