package com.albay.alarm.alarm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** 12 saatte bir ve ihtiyaç anında namaz vakti önbelleğini güncelleyip alarmları yeniden kurar. */
class RescheduleWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext
        val syncOk = AlarmScheduler.syncPrayerCache(app)
        AlarmScheduler.rescheduleAll(app, allowNetwork = false, triggerSyncIfMissing = false)
        return if (!syncOk && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "reschedule_alarms"
        private const val ONE_SHOT_WORK_NAME = "sync_prayer_times"

        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RescheduleWorker>(12, TimeUnit.HOURS).build(),
            )
        }

        fun enqueueOneShot(context: Context, replace: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<RescheduleWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT_WORK_NAME, policy, request)
        }
    }
}
