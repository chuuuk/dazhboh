package ua.dazhboh.widget.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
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
import java.util.concurrent.atomic.AtomicLong

/**
 * Dynamically registered receiver for ACTION_USER_PRESENT and ACTION_SCREEN_ON.
 * When the user unlocks or wakes the phone, immediately refreshes Glance widgets from cache
 * and triggers an expedited ScheduleFetchWorker if cached data is older than 15 minutes.
 */
class ScreenUnlockReceiver : BroadcastReceiver() {

    companion object {
        private const val DEBOUNCE_MS = 60_000L
        private val lastRunElapsedMs = AtomicLong(0L)
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_USER_PRESENT && action != Intent.ACTION_SCREEN_ON) return

        val nowElapsed = SystemClock.elapsedRealtime()
        val prev = lastRunElapsedMs.get()
        if (prev != 0L && nowElapsed - prev < DEBOUNCE_MS) return
        if (!lastRunElapsedMs.compareAndSet(prev, nowElapsed)) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = UserPreferencesRepository(appCtx).settingsFlow.first()
                if (settings.isConfigured) {
                    val now = Instant.now()
                    GlanceWidgetUpdater.updateAllNow(appCtx)
                    AlarmScheduler.rescheduleAllFromCache(appCtx, now, preloadedSettings = settings)

                    if (settings.resolvedDataSourceMode != DataSourceMode.CACHE) {
                        val ageMs = now.toEpochMilli() - settings.lastFetchTimestamp
                        if (settings.lastFetchTimestamp <= 0L || ageMs >= WidgetUpdateAlarmReceiver.STALE_FETCH_THRESHOLD_MS) {
                            WorkScheduler.scheduleExpeditedFetch(appCtx, bypassCache = false)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
