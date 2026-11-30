package ua.dazhboh.widget.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ua.dazhboh.widget.alarms.AlarmScheduler
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.widget.GlanceWidgetUpdater
import ua.dazhboh.widget.work.WorkScheduler
import java.time.Instant

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                action == Intent.ACTION_TIME_CHANGED ||
                action == Intent.ACTION_TIMEZONE_CHANGED
        if (!supported) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = UserPreferencesRepository(appCtx).settingsFlow.first()
                if (settings.isConfigured) {
                    val now = Instant.now()
                    WorkScheduler.schedulePeriodic(appCtx)
                    AlarmScheduler.rescheduleAllFromCache(appCtx, now)
                    GlanceWidgetUpdater.updateAllNow(appCtx)

                    val ageMs = now.toEpochMilli() - settings.lastFetchTimestamp
                    if (settings.lastFetchTimestamp <= 0L || ageMs >= WidgetUpdateAlarmReceiver.STALE_FETCH_THRESHOLD_MS) {
                        WorkScheduler.scheduleExpeditedFetch(appCtx, bypassCache = false)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
