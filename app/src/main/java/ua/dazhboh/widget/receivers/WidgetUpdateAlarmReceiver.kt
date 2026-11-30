package ua.dazhboh.widget.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ua.dazhboh.widget.alarms.AlarmScheduler
import ua.dazhboh.widget.data.model.DataSourceMode
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.widget.GlanceWidgetUpdater
import ua.dazhboh.widget.work.WorkScheduler
import java.time.Instant

class WidgetUpdateAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REDRAW = "ua.dazhboh.widget.ACTION_WIDGET_REDRAW"
        const val ACTION_HEARTBEAT = "ua.dazhboh.widget.ACTION_WIDGET_HEARTBEAT"
        const val ACTION_BOUNDARY = "ua.dazhboh.widget.ACTION_INTERVAL_BOUNDARY"
        const val STALE_FETCH_THRESHOLD_MS = 15 * 60 * 1000L
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext

        val wakeLock = runCatching {
            val pm = appCtx.getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Dazhboh:WidgetHeartbeatLock")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = Instant.now()
                // 1. Immediately re-evaluate cached schedule for now and update all 3 widget providers
                GlanceWidgetUpdater.updateAllNow(appCtx)

                // 2. If configured and cache is older than 15 minutes, enqueue an expedited network fetch
                val settings = UserPreferencesRepository(appCtx).settingsFlow.first()
                if (settings.isConfigured) {
                    if (settings.resolvedDataSourceMode != DataSourceMode.CACHE) {
                        val ageMs = now.toEpochMilli() - settings.lastFetchTimestamp
                        if (settings.lastFetchTimestamp <= 0L || ageMs >= STALE_FETCH_THRESHOLD_MS) {
                            WorkScheduler.scheduleExpeditedFetch(appCtx, bypassCache = false)
                        }
                    }
                    // 3. Re-arm 5m redraw, 15m heartbeat, boundary, and reminder alarms
                    AlarmScheduler.rescheduleAllFromCache(appCtx, now, preloadedSettings = settings)
                } else {
                    AlarmScheduler.cancelAllAlarms(appCtx)
                }
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                pendingResult.finish()
            }
        }
    }
}
