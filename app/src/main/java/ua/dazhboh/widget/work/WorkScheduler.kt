package ua.dazhboh.widget.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WorkScheduler {

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<ScheduleFetchWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            ScheduleFetchWorker.PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /**
     * One-time manual or settings-triggered refresh. Deliberately omits NetworkType.CONNECTED so
     * Cache-only mode and offline refreshes execute immediately instead of hanging in ENQUEUED.
     */
    fun scheduleOneTime(context: Context, bypassCache: Boolean = true) {
        val input = Data.Builder()
            .putBoolean(ScheduleFetchWorker.KEY_BYPASS_CACHE, bypassCache)
            .build()

        val request = OneTimeWorkRequestBuilder<ScheduleFetchWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(input)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            ScheduleFetchWorker.ONE_TIME_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(ScheduleFetchWorker.PERIODIC_WORK_NAME)
    }

    /**
     * High-priority expedited background fetch triggered by 15-minute heartbeat alarms or
     * screen-unlock freshness checks when the cached schedule is older than 15 minutes.
     */
    fun scheduleExpeditedFetch(context: Context, bypassCache: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val input = Data.Builder()
            .putBoolean(ScheduleFetchWorker.KEY_BYPASS_CACHE, bypassCache)
            .build()

        val request = OneTimeWorkRequestBuilder<ScheduleFetchWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(input)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            ScheduleFetchWorker.HEARTBEAT_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelAll(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(ScheduleFetchWorker.PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(ScheduleFetchWorker.ONE_TIME_WORK_NAME)
        wm.cancelUniqueWork(ScheduleFetchWorker.HEARTBEAT_WORK_NAME)
    }
}
