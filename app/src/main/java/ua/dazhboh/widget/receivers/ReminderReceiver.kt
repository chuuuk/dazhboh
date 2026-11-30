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
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.notifications.NotificationHelper
import java.time.Instant

class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REMINDER = "ua.dazhboh.widget.ACTION_POWER_REMINDER"
        const val EXTRA_IS_POWER_OFF = "extra_is_power_off"
        const val EXTRA_MINUTES_BEFORE = "extra_minutes_before"
        const val EXTRA_UNTIL_TIME = "extra_until_time"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val isPowerOff = intent?.getBooleanExtra(EXTRA_IS_POWER_OFF, true) ?: true
        val minutesBefore = intent?.getIntExtra(EXTRA_MINUTES_BEFORE, 15) ?: 15
        val untilTime = intent?.getStringExtra(EXTRA_UNTIL_TIME) ?: "00:00"

        val wakeLock = runCatching {
            val pm = appCtx.getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Dazhboh:ReminderWakeLock")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = UserPreferencesRepository(appCtx).settingsFlow.first()
                val now = Instant.now()
                if (settings.isConfigured && settings.notifyReminders) {
                    NotificationHelper.createChannels(appCtx, settings.language)
                    NotificationHelper.notifyReminder(
                        context = appCtx,
                        settings = settings,
                        isPowerOff = isPowerOff,
                        minutesBefore = minutesBefore,
                        untilTime = untilTime,
                        now = now
                    )
                }
                // Schedule the next upcoming reminder past this trigger window
                AlarmScheduler.rescheduleAllFromCache(appCtx, now.plusSeconds(65))
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                pendingResult.finish()
            }
        }
    }
}
