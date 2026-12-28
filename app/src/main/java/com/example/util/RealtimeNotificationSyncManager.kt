package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.NotificationEntity
import com.example.data.remote.GitHubNotificationsClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RealtimeNotificationSyncManager delivers broadcast notifications (ALL / GRADE)
 * via static GitHub / Cloudflare Worker `notifications.json` with ETag/304 caching
 * (ZERO Firestore reads!). Falls back to Firestore at most once every 30 minutes
 * when not quota-backed-off so personal USER notifications still arrive.
 */
object RealtimeNotificationSyncManager {

    private const val TAG = "RealtimeNotifSync"
    private const val STATIC_POLL_INTERVAL_MS = 180_000L
    private const val FIRESTORE_FALLBACK_INTERVAL_MS = 30L * 60L * 1000L
    private val isRunning = AtomicBoolean(false)
    private var syncJob: Job? = null
    @Volatile
    private var lastFirestoreFallbackAtMs: Long = 0L
    private val scope = CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    fun start(context: Context) {
        val appContext = context.applicationContext
        if (isRunning.compareAndSet(false, true)) {
            Log.d(TAG, "Starting Static GitHub/Cloudflare Notification Sync Engine (0 Firestore reads)...")
            startBackgroundPoll(appContext)
        }
    }

    private fun startBackgroundPoll(context: Context) {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive && isRunning.get()) {
                try {
                    checkAndDeliverNotifications(context)
                } catch (e: Exception) {
                    Log.w(TAG, "Error in notification sync cycle: ${e.message}")
                }
                delay(STATIC_POLL_INTERVAL_MS)
            }
        }
    }

    /**
     * Fetches global ALL/GRADE notifications from static `notifications.json` (0 Firestore reads),
     * falls back to Firestore rarely when unreachable or logged in for personal USER messages,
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
        val mergedById = LinkedHashMap<String, JSONObject>()

        // 1) Primary: Cloudflare D1 (/notifications-db) — instant admin broadcasts & USER targeting, 0 Firestore quota
        val d1Notifs = try {
            com.example.data.remote.CloudflareD1AuthClient.fetchNotifications(
                userGrade = userGrade,
                userId = userId
            )
        } catch (_: Throwable) {
            null
        }
        val d1Succeeded = d1Notifs != null
        d1Notifs?.forEach { item ->
            val id = item.optString("id").trim()
            if (id.isNotBlank()) mergedById[id] = item
        }

        // 2) Secondary: static GitHub / Cloudflare notifications.json (if D1 unreachable or empty)
        val staticResult = if (!d1Succeeded || mergedById.isEmpty()) {
            GitHubNotificationsClient.fetchGlobalNotifications(
                context = appContext,
                userGrade = userGrade,
                userId = userId
            )
        } else {
            null
        }
        if (staticResult != null && staticResult.succeeded && !staticResult.notModified) {
            staticResult.items.forEach { item ->
                val id = item.optString("id").trim()
                if (id.isNotBlank() && !mergedById.containsKey(id)) mergedById[id] = item
            }
        }

        // 3) Rare fallback to Firestore only if D1 failed (avoid quota burn)
        val nowMs = System.currentTimeMillis()
        val needsFirestoreFallback = !d1Succeeded &&
            (nowMs - lastFirestoreFallbackAtMs) >= FIRESTORE_FALLBACK_INTERVAL_MS &&
            !FirebaseService.isNotificationsQuotaBackedOff(nowMs)
        if (needsFirestoreFallback) {
            lastFirestoreFallbackAtMs = nowMs
            val firebase = FirebaseService(appContext)
            firebase.fetchBroadcastNotifications(userGrade = userGrade, userId = userId).forEach { item ->
                val id = item.optString("id").trim()
                if (id.isNotBlank() && !mergedById.containsKey(id)) mergedById[id] = item
            }
        }

        val notifications = mergedById.values.sortedByDescending { it.optLong("created_at", 0L) }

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

        if (currentUser?.role.equals("ADMIN", ignoreCase = true)) {
            try {
                delivered += AdminAlertMonitor.checkAndNotifyIfNeeded(appContext)
            } catch (_: Throwable) {}
        }

        return delivered
    }
}
