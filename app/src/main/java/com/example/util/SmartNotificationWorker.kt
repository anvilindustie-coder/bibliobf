package com.example.util

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class SmartNotificationWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val WORK_NAME = "BibliobfSmartNotificationWork"
        private const val TAG = "SmartNotificationWorker"

        fun schedulePeriodicCheck(context: Context) {
            try {
                SmartNotificationManager.recordInstallTimeIfNeeded(context)

                // No battery-not-low restriction so background study reminders still arrive reliably;
                // 30-minute initial delay prevents triggering at installation time.
                val constraints = Constraints.Builder().build()

                val workRequest = PeriodicWorkRequestBuilder<SmartNotificationWorker>(30, TimeUnit.MINUTES)
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    workRequest
                )
                NotificationAlarmScheduler.scheduleNextAlarm(context)
                Log.d(TAG, "Planification périodique des notifications intelligentes configurée.")
            } catch (e: Throwable) {
                Log.w(TAG, "WorkManager non disponible pour SmartNotificationWorker : ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            BackgroundNotificationSyncHelper.syncAndEvaluate(applicationContext)
            NotificationAlarmScheduler.scheduleNextAlarm(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Erreur dans SmartNotificationWorker: ${e.message}")
            Result.retry()
        }
    }
}
