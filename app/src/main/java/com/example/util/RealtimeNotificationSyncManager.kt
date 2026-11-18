package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.local.BibliobfDatabase
import com.example.data.model.NotificationEntity
import com.example.data.supabase.SupabaseService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RealtimeNotificationSyncManager ensures that broadcast notifications sent by the administrator
 * reach the recipient devices within seconds, even if the phone is locked or the app was closed.
 */
object RealtimeNotificationSyncManager {

    private const val TAG = "RealtimeNotifSync"
    private val isRunning = AtomicBoolean(false)
    private val isSocketOpening = AtomicBoolean(false)
    private var syncJob: Job? = null
    private var retryJob: Job? = null
    private var webSocket: WebSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    private val wsClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    fun start(context: Context) {
        val appContext = context.applicationContext
        if (isRunning.compareAndSet(false, true)) {
            Log.d(TAG, "Starting Realtime Notification Sync Engine...")
            startWebSocketListener(appContext)
            startFastPollingLoop(appContext)
        }
    }

    private fun startWebSocketListener(context: Context) {
        if (!isSocketOpening.compareAndSet(false, true)) return
        try {
            webSocket?.close(1000, "reconnecting")
            webSocket = null

            val url = "${SupabaseService.SUPABASE_URL.replace("http://", "ws://").replace("https://", "wss://")}/realtime/v1/websocket?apikey=${SupabaseService.SUPABASE_ANON_KEY}&vsn=1.0.0"
            val request = Request.Builder().url(url).build()

            webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    isSocketOpening.set(false)
                    Log.d(TAG, "Supabase Realtime WebSocket connected. Subscribing to broadcast_notifications...")
                    val joinMessage = JSONObject().apply {
                        put("topic", "realtime:public:broadcast_notifications")
                        put("event", "phx_join")
                        put("payload", JSONObject())
                        put("ref", "1")
                    }
                    webSocket.send(joinMessage.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val json = JSONObject(text)
                        val event = json.optString("event")
                        if (event.equals("INSERT", ignoreCase = true) || event.equals("broadcast", ignoreCase = true)) {
                            Log.d(TAG, "Realtime notification event received over WebSocket! Triggering immediate check.")
                            scope.launch {
                                checkAndDeliverNotifications(context)
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Error handling websocket message: ${e.message}")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    isSocketOpening.set(false)
                    Log.w(TAG, "Realtime WebSocket disconnected: ${t.message}. Fast polling fallback active.")
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(15000L)
                        if (isRunning.get()) {
                            startWebSocketListener(context)
                        }
                    }
                }
            })
        } catch (e: Exception) {
            isSocketOpening.set(false)
            Log.w(TAG, "Could not initialize Supabase Realtime WebSocket: ${e.message}")
        }
    }

    private fun startFastPollingLoop(context: Context) {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive && isRunning.get()) {
                try {
                    checkAndDeliverNotifications(context)
                } catch (e: Exception) {
                    Log.w(TAG, "Error in notification sync cycle: ${e.message}")
                }
                delay(6000L)
            }
        }
    }

    /**
     * Executes immediate fetch from Supabase broadcast_notifications table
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
        val supabase = SupabaseService(appContext)
        val notifications = supabase.fetchBroadcastNotifications(userGrade = userGrade, userId = userId)

        for (item in notifications) {
            val notifId = item.optString("id")
            if (notifId.isBlank()) continue

            val alreadyShown = NotificationManagerHelper.hasNotificationBeenShownOnDevice(appContext, notifId)
            if (!alreadyShown) {
                val title = item.optString("title", "Nouvelle notification")
                val message = item.optString("message", "")
                val category = item.optString("category", "SYSTEM")
                val targetDocId = item.optString("target_doc_id").takeIf { it.isNotBlank() }
                val createdAt = item.optLong("created_at", System.currentTimeMillis())

                val isPreInstall = SmartNotificationManager.isPreInstallTimestamp(appContext, createdAt)
                val targetSaveUserId = userId ?: "device_guest"

                val entity = NotificationEntity(
                    id = notifId,
                    userId = targetSaveUserId,
                    title = title,
                    message = message,
                    timestamp = createdAt,
                    type = category,
                    targetDocId = targetDocId,
                    isRead = isPreInstall
                )
                try {
                    db.notificationDao().insertNotification(entity)
                } catch (_: Exception) {}

                if (isPreInstall) {
                    NotificationManagerHelper.markNotificationAsShownOnDevice(appContext, notifId)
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
