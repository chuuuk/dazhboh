package ua.dazhboh.widget.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ua.dazhboh.widget.R
import ua.dazhboh.widget.data.logic.DndHelper
import ua.dazhboh.widget.data.logic.TimeUtils
import ua.dazhboh.widget.data.prefs.AppSettings
import ua.dazhboh.widget.ui.LocaleHelper
import ua.dazhboh.widget.ui.MainActivity
import java.time.Instant
import java.time.LocalTime

enum class TestNotificationStatus {
    SENT,
    SENT_SILENT,
    SUPPRESSED_BY_DND,
    PERMISSION_DENIED
}

enum class DndDeliveryMode {
    NORMAL,
    SILENT,
    SUPPRESS
}

object NotificationHelper {
    private const val CHANNEL_SCHEDULE = "dazhboh_schedule"
    private const val CHANNEL_REMINDERS = "dazhboh_reminders"
    const val CHANNEL_ID_SILENT = "dazhboh_silent_alerts"

    private const val NOTIF_ID_SCHEDULE = 1001
    private const val NOTIF_ID_EMERGENCY = 1002
    private const val NOTIF_ID_REMINDER = 1003
    private const val NOTIF_ID_TEST_REMINDER = 1004
    private const val NOTIF_ID_SCHEDULE_TOMORROW = 1005

    fun createChannels(context: Context, languageCode: String = "system") {
        val localized = LocaleHelper.getLocalizedContext(context, languageCode)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val scheduleChannel = NotificationChannel(
            CHANNEL_SCHEDULE,
            localized.getString(R.string.notif_channel_schedule),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = localized.getString(R.string.notif_channel_schedule_desc)
        }

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            localized.getString(R.string.notif_channel_reminders),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = localized.getString(R.string.notif_channel_reminders_desc)
        }

        val silentChannel = NotificationChannel(
            CHANNEL_ID_SILENT,
            localized.getString(R.string.notif_channel_silent),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localized.getString(R.string.notif_channel_silent_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
        }

        nm.createNotificationChannel(scheduleChannel)
        nm.createNotificationChannel(remindersChannel)
        nm.createNotificationChannel(silentChannel)
    }

    fun isSuppressedByDnd(settings: AppSettings, now: Instant = Instant.now()): Boolean {
        if (!settings.dndEnabled) return false
        val kyivTime = TimeUtils.nowInKyiv(now).toLocalTime()
        val start = parseLocalTime(settings.dndStartTime, LocalTime.of(23, 0))
        val end = parseLocalTime(settings.dndEndTime, LocalTime.of(7, 0))
        return DndHelper.isInDndWindow(kyivTime, start, end)
    }

    fun resolveDndMode(settings: AppSettings, now: Instant = Instant.now()): DndDeliveryMode {
        if (!isSuppressedByDnd(settings, now)) return DndDeliveryMode.NORMAL
        return if (settings.dndSilentMode) DndDeliveryMode.SILENT else DndDeliveryMode.SUPPRESS
    }

    fun notifyScheduleUpdated(
        context: Context,
        settings: AppSettings,
        outageRangesText: String,
        isTomorrow: Boolean = false,
        now: Instant = Instant.now()
    ) {
        if (!settings.notifyScheduleChanges) return
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        val body = localized.getString(R.string.notif_schedule_updated, outageRangesText)
        postNotification(
            context = context,
            channelId = if (mode == DndDeliveryMode.SILENT) CHANNEL_ID_SILENT else CHANNEL_SCHEDULE,
            notifId = if (isTomorrow) NOTIF_ID_SCHEDULE_TOMORROW else NOTIF_ID_SCHEDULE,
            title = buildTitle(localized, settings),
            body = body,
            silent = mode == DndDeliveryMode.SILENT
        )
    }

    fun notifyScheduleCancelled(
        context: Context,
        settings: AppSettings,
        now: Instant = Instant.now()
    ) {
        if (!settings.notifyScheduleChanges) return
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        postNotification(
            context = context,
            channelId = if (mode == DndDeliveryMode.SILENT) CHANNEL_ID_SILENT else CHANNEL_SCHEDULE,
            notifId = NOTIF_ID_SCHEDULE,
            title = buildTitle(localized, settings),
            body = localized.getString(R.string.notif_schedule_cancelled),
            silent = mode == DndDeliveryMode.SILENT
        )
    }

    fun notifyEmergencyStarted(
        context: Context,
        settings: AppSettings,
        now: Instant = Instant.now()
    ) {
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        postNotification(
            context = context,
            channelId = if (mode == DndDeliveryMode.SILENT) CHANNEL_ID_SILENT else CHANNEL_SCHEDULE,
            notifId = NOTIF_ID_EMERGENCY,
            title = buildTitle(localized, settings),
            body = localized.getString(R.string.notif_emergency_started),
            silent = mode == DndDeliveryMode.SILENT
        )
    }

    fun notifyEmergencyEnded(
        context: Context,
        settings: AppSettings,
        now: Instant = Instant.now()
    ) {
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        postNotification(
            context = context,
            channelId = if (mode == DndDeliveryMode.SILENT) CHANNEL_ID_SILENT else CHANNEL_SCHEDULE,
            notifId = NOTIF_ID_EMERGENCY,
            title = buildTitle(localized, settings),
            body = localized.getString(R.string.notif_emergency_ended),
            silent = mode == DndDeliveryMode.SILENT
        )
    }

    fun notifyReminder(
        context: Context,
        settings: AppSettings,
        isPowerOff: Boolean,
        minutesBefore: Int,
        untilTime: String,
        now: Instant = Instant.now()
    ) {
        if (!settings.notifyReminders) return
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        val resId = if (isPowerOff) R.string.notif_reminder_off else R.string.notif_reminder_on
        val body = localized.getString(resId, minutesBefore, untilTime)
        postNotification(
            context = context,
            channelId = if (mode == DndDeliveryMode.SILENT) CHANNEL_ID_SILENT else CHANNEL_REMINDERS,
            notifId = NOTIF_ID_REMINDER,
            title = buildTitle(localized, settings),
            body = body,
            silent = mode == DndDeliveryMode.SILENT
        )
    }

    fun sendTestReminder(
        context: Context,
        settings: AppSettings,
        now: Instant = Instant.now()
    ): TestNotificationStatus {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return TestNotificationStatus.PERMISSION_DENIED
        val mode = resolveDndMode(settings, now)
        if (mode == DndDeliveryMode.SUPPRESS) return TestNotificationStatus.SUPPRESSED_BY_DND

        createChannels(context, settings.language)
        val localized = LocaleHelper.getLocalizedContext(context, settings.language)
        val minutes = settings.reminderMinutes.coerceAtLeast(5)
        val body = localized.getString(R.string.notif_reminder_off, minutes, "16:30")
        val isSilent = mode == DndDeliveryMode.SILENT
        val posted = postNotification(
            context = context,
            channelId = if (isSilent) CHANNEL_ID_SILENT else CHANNEL_REMINDERS,
            notifId = NOTIF_ID_TEST_REMINDER,
            title = buildTitle(localized, settings),
            body = body,
            silent = isSilent
        )
        return when {
            !posted -> TestNotificationStatus.PERMISSION_DENIED
            isSilent -> TestNotificationStatus.SENT_SILENT
            else -> TestNotificationStatus.SENT
        }
    }

    private fun buildTitle(localized: Context, settings: AppSettings): String {
        val appName = localized.getString(R.string.app_name)
        return if (settings.name.isNotBlank()) "$appName · ${settings.name}" else appName
    }

    private fun postNotification(
        context: Context,
        channelId: String,
        notifId: Int,
        title: String,
        body: String,
        silent: Boolean = false
    ): Boolean {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val priority = when {
            silent -> NotificationCompat.PRIORITY_LOW
            channelId == CHANNEL_REMINDERS -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_bulb_yellow)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setSilent(silent)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        return runCatching {
            nm.notify(notifId, notification)
            true
        }.getOrDefault(false)
    }

    private fun parseLocalTime(str: String, fallback: LocalTime): LocalTime {
        val parts = str.split(":")
        if (parts.size != 2) return fallback
        val h = parts[0].toIntOrNull() ?: return fallback
        val m = parts[1].toIntOrNull() ?: return fallback
        return runCatching { LocalTime.of(h, m) }.getOrDefault(fallback)
    }
}
