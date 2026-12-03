package ua.dazhboh.widget

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ua.dazhboh.widget.alarms.AlarmScheduler
import ua.dazhboh.widget.data.diagnostics.DiagnosticLogStore
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.data.stats.ScheduleHistoryStore
import ua.dazhboh.widget.notifications.NotificationHelper
import ua.dazhboh.widget.receivers.ScreenUnlockReceiver
import ua.dazhboh.widget.ui.ScheduleSyncBridge
import ua.dazhboh.widget.widget.GlanceWidgetUpdater
import ua.dazhboh.widget.work.WorkScheduler

class DazhbohApp : Application() {

    private val screenUnlockReceiver = ScreenUnlockReceiver()
    private var lastNightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate() {
        super.onCreate()
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        DiagnosticLogStore.init(this)
        ScheduleHistoryStore.init(this)
        DiagnosticLogStore.info("APP", "Dazhboh v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) started")
        NotificationHelper.createChannels(this)

        // Register dynamic receiver for unlock / screen-on freshness checks (required on Android 8+)
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenUnlockReceiver,
                screenFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }

        ScheduleSyncBridge.onWidgetRedraw = { app ->
            GlanceWidgetUpdater.updateAllAsync(app)
        }

        ScheduleSyncBridge.onManualRefresh = { app ->
            WorkScheduler.scheduleOneTime(app, bypassCache = true)
        }

        ScheduleSyncBridge.onSettingsSaved = { app, saveResult ->
            CoroutineScope(Dispatchers.IO).launch {
                val settings = UserPreferencesRepository(app).settingsFlow.first()
                NotificationHelper.createChannels(app, settings.language)
                val isCacheOnly = settings.resolvedDataSourceMode == DataSourceMode.CACHE
                if (!settings.isConfigured) {
                    WorkScheduler.cancelAll(app)
                    AlarmScheduler.cancelAllAlarms(app)
                } else if (saveResult.addressChanged) {
                    AlarmScheduler.cancelAllAlarms(app)
                    if (isCacheOnly) WorkScheduler.cancelPeriodic(app) else WorkScheduler.schedulePeriodic(app)
                    WorkScheduler.scheduleOneTime(app, bypassCache = true)
                    AlarmScheduler.scheduleRedrawAlarm(app)
                    AlarmScheduler.scheduleHeartbeatAlarm(app)
                } else if (saveResult.sourceModeChanged) {
                    if (isCacheOnly) WorkScheduler.cancelPeriodic(app) else WorkScheduler.schedulePeriodic(app)
                    WorkScheduler.scheduleOneTime(app, bypassCache = true)
                    AlarmScheduler.rescheduleAllFromCache(app, preloadedSettings = settings)
                } else {
                    if (isCacheOnly) WorkScheduler.cancelPeriodic(app) else WorkScheduler.schedulePeriodic(app)
                    AlarmScheduler.rescheduleAllFromCache(app, preloadedSettings = settings)
                }
                GlanceWidgetUpdater.updateAllNow(app)
            }
        }

        // Update notification channels & restore periodic jobs + alarms ONLY if already configured
        CoroutineScope(Dispatchers.IO).launch {
            val settings = runCatching {
                UserPreferencesRepository(this@DazhbohApp).settingsFlow.first()
            }.getOrNull() ?: return@launch

            NotificationHelper.createChannels(this@DazhbohApp, settings.language)

            if (settings.isConfigured) {
                ScheduleHistoryStore.seedFromCachedSettings(settings)
                if (settings.resolvedDataSourceMode == DataSourceMode.CACHE) {
                    WorkScheduler.cancelPeriodic(this@DazhbohApp)
                } else {
                    WorkScheduler.schedulePeriodic(this@DazhbohApp)
                }
                AlarmScheduler.rescheduleAllFromCache(this@DazhbohApp, preloadedSettings = settings)
                GlanceWidgetUpdater.updateAllNow(this@DazhbohApp)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val newNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (newNightMode != lastNightMode) {
            lastNightMode = newNightMode
            GlanceWidgetUpdater.updateAllAsync(this)
        }
    }
}
