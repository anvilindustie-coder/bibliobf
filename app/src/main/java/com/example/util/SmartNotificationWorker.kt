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
                val constraints = Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()

                val workRequest = PeriodicWorkRequestBuilder<SmartNotificationWorker>(1, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    workRequest
                )
                Log.d(TAG, "Planification périodique des notifications intelligentes configurée.")
            } catch (e: Throwable) {
                Log.w(TAG, "WorkManager non disponible pour SmartNotificationWorker : ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Évaluation en arrière-plan des notifications intelligentes...")
            val result = SmartNotificationManager.evaluateAndSendSmartNotification(applicationContext)
            Log.d(TAG, "Résultat de l'évaluation : envoyé=${result.sent}, motif='${result.reason}'")
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Erreur lors du travail SmartNotificationWorker : ${e.message}")
            Result.retry()
        }
    }
}
