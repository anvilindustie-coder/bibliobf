package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.NotificationEntity
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RealtimeNotificationSyncManager ensures that broadcast notifications sent by the administrator
 * reach the recipient devices within seconds via Firestore real-time snapshot listeners,
 * even if the phone is locked or the app was closed.
 */
object RealtimeNotificationSyncManager {

    private const val TAG = "RealtimeNotifSync"
    private val isRunning = AtomicBoolean(false)
    private var syncJob: Job? = null
    private var firestoreListener: ListenerRegistration? = null
    private val scope = CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    fun start(context: Context) {
        val appContext = context.applicationContext
        if (isRunning.compareAndSet(false, true)) {
            Log.d(TAG, "Starting Firebase Realtime Notification Sync Engine...")
            startFirestoreListener(appContext)
            startBackgroundPollFallback(appContext)
        }
    }

    private fun startFirestoreListener(context: Context) {
        try {
            firestoreListener?.remove()
            val firebase = FirebaseService(context)
            firestoreListener = firebase.listenToBroadcastNotifications {
                Log.d(TAG, "Firestore broadcast notification update received! Triggering check.")
                scope.launch {
                    try {
                        checkAndDeliverNotifications(context)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error handling Firestore notification update: ${e.message}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not initialize Firestore notification listener: ${e.message}")
        }
    }

    private fun startBackgroundPollFallback(context: Context) {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive && isRunning.get()) {
                try {
                    checkAndDeliverNotifications(context)
                } catch (e: Exception) {
                    Log.w(TAG, "Error in notification sync cycle: ${e.message}")
                }
                delay(45_000L)
            }
        }
    }

    /**
     * Executes immediate fetch from Firebase Firestore bibliobf_notifications collection
     * and checks locally fulfilled student document requests.
     */
    suspend fun checkAndDeliverNotifications(context: Context): Int {
        val appContext = context.applicationContext
        val db = try {
            BibliobfDatabase.getInstance(appContext)
        } catch (e: Exception) {
            return 0
        }

        val authPrefs: SharedPreferences = appContext.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
        val legacyPrefs: SharedPreferences = appContext.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
        val currentUserId = authPrefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
        val currentUser = if (!currentUserId.isNullOrBlank()) db.userDao().getUserDirect(currentUserId) else null

        val userGrade = currentUser?.gradeLevel
        val userId = currentUser?.id

        var delivered = 0
        val firebase = FirebaseService(appContext)
        val notifications = firebase.fetchBroadcastNotifications(userGrade = userGrade, userId = userId)

        for (item in notifications) {
            val notifId = item.optString("id")
            if (notifId.isBlank()) continue

            val title = item.optString("title", "Nouvelle notification")
            val message = item.optString("message", "")
            val category = item.optString("category", "SYSTEM")
            val targetDocId = item.optString("target_doc_id").takeIf { it.isNotBlank() }
            val createdAt = item.optLong("created_at", System.currentTimeMillis())

            val isPreInstall = SmartNotificationManager.isPreInstallTimestamp(appContext, createdAt)
            val isAdminPopup = AdminPopupManager.isAdminPopupCategory(category)
            val targetSaveUserId = userId ?: "device_guest"
            val scopedRowId = "${targetSaveUserId}_$notifId"

            if (isAdminPopup && !isPreInstall && !currentUser?.role.equals("ADMIN", ignoreCase = true)) {
                AdminPopupManager.enqueueIfNotDismissed(
                    context = appContext,
                    popup = AdminBroadcastPopup(
                        id = notifId,
                        title = title,
                        message = message,
                        style = AdminPopupManager.extractStyle(category),
                        targetDocId = targetDocId,
                        createdAt = createdAt
                    ),
                    userId = userId
                )
            }

            val existing = db.notificationDao().getNotificationById(targetSaveUserId, scopedRowId)
                ?: db.notificationDao().getNotificationById(targetSaveUserId, notifId)
            if (existing == null) {
                val entity = NotificationEntity(
                    id = scopedRowId,
                    userId = targetSaveUserId,
                    title = title,
                    message = message,
                    timestamp = createdAt,
                    type = if (isAdminPopup) AdminPopupManager.extractStyle(category) else category,
                    targetDocId = targetDocId,
                    isRead = isPreInstall
                )
                try {
                    db.notificationDao().insertNotification(entity)
                } catch (_: Exception) {}
            }

            val alreadyShown = NotificationManagerHelper.hasNotificationBeenShownOnDevice(appContext, notifId)
            if (!alreadyShown) {
                if (isPreInstall) {
                    NotificationManagerHelper.markNotificationAsShownOnDevice(appContext, notifId)
                } else if (isAdminPopup) {
                    if (!AppForegroundTracker.isInForeground) {
                        NotificationManagerHelper.sendSystemNotification(
                            context = appContext,
                            uniqueId = notifId,
                            title = title,
                            message = message,
                            category = AdminPopupManager.extractStyle(category),
                            targetDocId = targetDocId
                        )
                    } else {
                        NotificationManagerHelper.markNotificationAsShownOnDevice(appContext, notifId)
                    }
                    delivered++
                } else {
                    NotificationManagerHelper.deliverNotification(
                        context = appContext,
                        uniqueId = notifId,
                        title = title,
                        message = message,
                        category = category,
                        targetDocId = targetDocId
                    )
                    delivered++
                }
            }
        }

        // Check unnotified fulfilled document requests for the current student
        if (!userId.isNullOrBlank()) {
            try {
                val unnotifiedFulfilled = db.documentRequestDao().getUnnotifiedFulfilledRequests(userId)
                for (req in unnotifiedFulfilled) {
                    val notifKey = "req_fulfilled_${req.id}"
                    if (!NotificationManagerHelper.hasNotificationBeenShownOnDevice(appContext, notifKey)) {
                        val docTitle = req.fulfilledDocTitle?.takeIf { it.isNotBlank() } ?: req.queryTitle
                        val title = "Document demandé disponible"
                        val message = "« $docTitle » est maintenant prêt dans BiblioBF."
                        val entity = NotificationEntity(
                            id = notifKey,
                            userId = userId,
                            title = title,
                            message = message,
                            timestamp = System.currentTimeMillis(),
                            type = "RECOMMENDATION",
                            targetDocId = req.fulfilledDocId,
                            isRead = false
                        )
                        try {
                            db.notificationDao().insertNotification(entity)
                        } catch (_: Exception) {}

                        NotificationManagerHelper.deliverNotification(
                            context = appContext,
                            uniqueId = notifKey,
                            title = title,
                            message = message,
                            category = "RECOMMENDATION",
                            targetDocId = req.fulfilledDocId
                        )
                        delivered++
                    }
                }
            } catch (_: Exception) {}
        }

        return delivered
    }
}
