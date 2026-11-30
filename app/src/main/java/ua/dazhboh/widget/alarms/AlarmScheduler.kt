package ua.dazhboh.widget.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.first
import ua.dazhboh.widget.data.logic.IntervalMerger
import ua.dazhboh.widget.data.logic.ReminderPlanner
import ua.dazhboh.widget.data.logic.ScheduleCacheHelper
import ua.dazhboh.widget.data.model.ScheduleBundle
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.data.prefs.UserPreferencesRepository
import ua.dazhboh.widget.receivers.ReminderReceiver
import ua.dazhboh.widget.receivers.WidgetUpdateAlarmReceiver
import java.time.Instant

object AlarmScheduler {
    private const val PREFS_NAME = "dazhboh_alarm_state"
    private const val KEY_LAST_REMINDER_REQ_CODE = "last_reminder_req_code"

    private const val REQ_REDRAW = 2001
    private const val REQ_BOUNDARY = 2002
    private const val REQ_HEARTBEAT = 2004
    private const val REQ_REMINDER_BASE = 3000

    private const val REDRAW_INTERVAL_MS = 5 * 60 * 1000L
    private const val HEARTBEAT_INTERVAL_MS = 15 * 60 * 1000L

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    /**
     * Inexact 5-minute widget redraw using setAndAllowWhileIdle.
     */
    fun scheduleRedrawAlarm(context: Context, now: Instant = Instant.now()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = redrawPendingIntent(context, create = true) ?: return
        val triggerAt = now.toEpochMilli() + REDRAW_INTERVAL_MS
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    /**
     * Rolling 15-minute heartbeat alarm (exact when permitted, else setAndAllowWhileIdle)
     * to break through OEM Doze/Standby throttling on ColorOS/Android 15+.
     */
    fun scheduleHeartbeatAlarm(context: Context, now: Instant = Instant.now()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = heartbeatPendingIntent(context, create = true) ?: return
        val triggerAt = now.toEpochMilli() + HEARTBEAT_INTERVAL_MS
        scheduleExactOrFallback(am, context, triggerAt, pi)
    }

    /**
     * Exact alarm at the next interval boundary (Kyiv-based Instant) so the widget flips promptly.
     */
    fun scheduleBoundaryAlarm(
        context: Context,
        bundle: ScheduleBundle?,
        now: Instant = Instant.now()
    ) {
        cancelBoundaryAlarm(context)
        if (bundle == null) return

        val intervals = IntervalMerger.mergeDaySchedule(bundle.today) +
                IntervalMerger.mergeDaySchedule(bundle.tomorrow)
        val nextBoundary = intervals
            .map { it.endInstant }
            .firstOrNull { it.isAfter(now) }
            ?: return

        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = boundaryPendingIntent(context, create = true) ?: return
        scheduleExactOrFallback(am, context, nextBoundary.toEpochMilli(), pi)
    }

    /**
     * Schedules an exact alarm N minutes before the next REAL state change (ON <-> OFF)
     * computed in Europe/Kyiv Instants.
     */
    fun scheduleNextReminder(
        context: Context,
        bundle: ScheduleBundle?,
        settings: AppSettings,
        now: Instant = Instant.now()
    ) {
        cancelReminderAlarm(context)
        if (!settings.isConfigured || !settings.notifyReminders) return

        val planned = ReminderPlanner.findNextReminder(bundle, now, settings.reminderMinutes) ?: return
        val reqCode = computeReminderRequestCode(planned.changeInstant, planned.isPowerOff)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
            putExtra(ReminderReceiver.EXTRA_IS_POWER_OFF, planned.isPowerOff)
            putExtra(ReminderReceiver.EXTRA_MINUTES_BEFORE, settings.reminderMinutes)
            putExtra(ReminderReceiver.EXTRA_UNTIL_TIME, planned.untilTime)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        saveLastReminderRequestCode(context, reqCode)
        scheduleExactOrFallback(am, context, planned.triggerInstant.toEpochMilli(), pi)
    }

    suspend fun rescheduleAllFromCache(
        context: Context,
        now: Instant = Instant.now(),
        preloadedSettings: AppSettings? = null
    ) {
        val settings = preloadedSettings ?: UserPreferencesRepository(context).settingsFlow.first()
        if (!settings.isConfigured) {
            cancelAllAlarms(context)
            return
        }
        scheduleRedrawAlarm(context, now)
        scheduleHeartbeatAlarm(context, now)
        val bundle = ScheduleCacheHelper.parseCachedBundle(settings, now)
        scheduleBoundaryAlarm(context, bundle, now)
        scheduleNextReminder(context, bundle, settings, now)
    }

    fun cancelAllAlarms(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        redrawPendingIntent(context, create = false)?.let { am.cancel(it) }
        heartbeatPendingIntent(context, create = false)?.let { am.cancel(it) }
        cancelBoundaryAlarm(context)
        cancelReminderAlarm(context)
    }

    private fun cancelBoundaryAlarm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        boundaryPendingIntent(context, create = false)?.let { am.cancel(it) }
    }

    private fun cancelReminderAlarm(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastReqCode = prefs.getInt(KEY_LAST_REMINDER_REQ_CODE, -1)
        if (lastReqCode != -1) {
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderReceiver.ACTION_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                context,
                lastReqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
            )
            pi?.let { am.cancel(it) }
        }
        val legacyIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_REMINDER
        }
        PendingIntent.getBroadcast(
            context,
            2003,
            legacyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )?.let { am.cancel(it) }
    }

    private fun computeReminderRequestCode(changeInstant: Instant, isPowerOff: Boolean): Int {
        val minuteBucket = ((changeInstant.epochSecond / 60L) % 100_000L).toInt()
        return REQ_REMINDER_BASE + minuteBucket * 2 + if (isPowerOff) 1 else 0
    }

    private fun saveLastReminderRequestCode(context: Context, reqCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LAST_REMINDER_REQ_CODE, reqCode)
            .apply()
    }

    private fun scheduleExactOrFallback(
        am: AlarmManager,
        context: Context,
        triggerAtMillis: Long,
        pi: PendingIntent
    ) {
        runCatching {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }.onFailure {
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
    }

    private fun redrawPendingIntent(context: Context, create: Boolean): PendingIntent? {
        val intent = Intent(context, WidgetUpdateAlarmReceiver::class.java).apply {
            action = WidgetUpdateAlarmReceiver.ACTION_REDRAW
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
                if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, REQ_REDRAW, intent, flags)
    }

    private fun heartbeatPendingIntent(context: Context, create: Boolean): PendingIntent? {
        val intent = Intent(context, WidgetUpdateAlarmReceiver::class.java).apply {
            action = WidgetUpdateAlarmReceiver.ACTION_HEARTBEAT
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
                if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, REQ_HEARTBEAT, intent, flags)
    }

    private fun boundaryPendingIntent(context: Context, create: Boolean): PendingIntent? {
        val intent = Intent(context, WidgetUpdateAlarmReceiver::class.java).apply {
            action = WidgetUpdateAlarmReceiver.ACTION_BOUNDARY
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
                if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, REQ_BOUNDARY, intent, flags)
    }
}
