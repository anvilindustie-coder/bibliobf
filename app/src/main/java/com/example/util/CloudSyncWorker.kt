package com.example.util

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.repository.BibliobfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class CloudSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val WORK_NAME = "BibliobfCloudSyncWork"
        private const val TAG = "CloudSyncWorker"

        fun schedulePeriodicSync(context: Context) {
            try {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val syncRequest = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                    .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    syncRequest
                )
            } catch (e: Throwable) {
                Log.w(TAG, "WorkManager non initialisé ou indisponible : ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Démarrage de la synchronisation automatique en arrière-plan...")
            val db = BibliobfDatabase.getInstance(applicationContext)
            val firebase = FirebaseService(applicationContext)
            val repo = BibliobfRepository(
                documentDao = db.documentDao(),
                readingDao = db.readingDao(),
                interactionDao = db.interactionDao(),
                badgeDao = db.badgeDao(),
                notificationDao = db.notificationDao(),
                userDao = db.userDao(),
                chatMessageDao = db.chatMessageDao(),
                userSettingsDao = db.userSettingsDao(),
                sentNotificationLogDao = db.sentNotificationLogDao(),
                subjectDao = db.subjectDao(),
                documentRequestDao = db.documentRequestDao(),
                documentCommentDao = db.documentCommentDao(),
                context = applicationContext,
                dailyActivityDao = db.dailyActivityDao(),
                firebaseService = firebase
            )

            val syncedCount = repo.syncFromCloud()
            val activeStoredId = try {
                val authPrefs = applicationContext.getSharedPreferences("bibliobf_auth_prefs", android.content.Context.MODE_PRIVATE)
                val legacyPrefs = applicationContext.getSharedPreferences("bibliobf_auth", android.content.Context.MODE_PRIVATE)
                authPrefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
            } catch (_: Exception) {
                null
            }
            val activeUser = if (!activeStoredId.isNullOrBlank()) db.userDao().getUserDirect(activeStoredId) else null
            repo.syncBroadcastNotifications(applicationContext, activeUser)
            if (activeUser?.role.equals("ADMIN", ignoreCase = true)) {
                AdminAlertMonitor.checkAndNotifyIfNeeded(applicationContext)
            }
            Log.d(TAG, "Synchronisation terminée avec succès : $syncedCount documents et notifications vérifiées.")
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Échec de la synchronisation en arrière-plan : ${e.message}")
            Result.retry()
        }
    }
}
