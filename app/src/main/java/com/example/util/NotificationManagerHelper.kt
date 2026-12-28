package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.NotificationEntity
import com.example.data.repository.BibliobfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object NotificationManagerHelper {

    const val CHANNEL_ID = "bibliobf_reminders"
    const val CHANNEL_URGENT_ID = "bibliobf_urgent_alerts"
    const val CHANNEL_ADMIN_ID = "bibliobf_admin_alerts"
    private const val CHANNEL_NAME = "Rappels & Révisions BiblioBF"
    private const val CHANNEL_URGENT_NAME = "Alertes Examens & Directives Urgentes"
    private const val CHANNEL_ADMIN_NAME = "Alertes Admin & Technique BiblioBF"
    private const val CHANNEL_DESC = "Notifications d'encouragement aux révisions et annales d'examens"
    private const val CHANNEL_URGENT_DESC = "Alertes officielles d'examens et messages urgents"
    private const val CHANNEL_ADMIN_DESC = "Alertes réservées à l'administrateur (erreurs, quotas IA, pannes)"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val standardChannel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_DESC
                enableLights(true)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                vibrationPattern = longArrayOf(0, 400, 200, 400)
            }
            val urgentChannel = NotificationChannel(CHANNEL_URGENT_ID, CHANNEL_URGENT_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_URGENT_DESC
                enableLights(true)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                vibrationPattern = longArrayOf(0, 600, 200, 600)
            }
            val adminChannel = NotificationChannel(CHANNEL_ADMIN_ID, CHANNEL_ADMIN_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_ADMIN_DESC
                enableLights(true)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                vibrationPattern = longArrayOf(0, 350, 150, 350)
            }
            notificationManager.createNotificationChannel(standardChannel)
            notificationManager.createNotificationChannel(urgentChannel)
            notificationManager.createNotificationChannel(adminChannel)
        }
    }

    private const val TAG = "NotificationManagerHelper"
    private const val PREFS_NOTIFICATIONS = "bibliobf_notifications_device_tracker"
    private const val KEY_SHOWN_NOTIFS = "shown_system_notification_ids"

    fun hasNotificationBeenShownOnDevice(context: Context, notifId: String): Boolean {
        if (notifId.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NOTIFICATIONS, Context.MODE_PRIVATE)
        val shownSet = prefs.getStringSet(KEY_SHOWN_NOTIFS, emptySet()) ?: emptySet()
        return shownSet.contains(notifId)
    }

    fun markNotificationAsShownOnDevice(context: Context, notifId: String) {
        if (notifId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NOTIFICATIONS, Context.MODE_PRIVATE)
        val shownSet = prefs.getStringSet(KEY_SHOWN_NOTIFS, emptySet())?.toMutableSet() ?: mutableSetOf()
        shownSet.add(notifId)
        // Keep set bounded to last 500 notifications so it never grows indefinitely
        if (shownSet.size > 500) {
            val trimmed = shownSet.toList().takeLast(300).toSet()
            prefs.edit().putStringSet(KEY_SHOWN_NOTIFS, trimmed).apply()
        } else {
            prefs.edit().putStringSet(KEY_SHOWN_NOTIFS, shownSet).apply()
        }
    }

    fun sendSystemNotification(
        context: Context,
        notificationId: Int = (1..9999).random(),
        uniqueId: String? = null,
        title: String,
        message: String,
        category: String = "SYSTEM",
        targetDocId: String? = null
    ) {
        // If uniqueId is provided, enforce strict once-per-device delivery
        if (!uniqueId.isNullOrBlank() && hasNotificationBeenShownOnDevice(context, uniqueId)) {
            android.util.Log.d(TAG, "Notification $uniqueId has already been displayed on this device. Skipping duplicate.")
            return
        }

        createNotificationChannel(context)

        // Wake screen if phone is locked so notification pops up immediately
        try {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            val wakeLock = powerManager?.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP or
                android.os.PowerManager.ON_AFTER_RELEASE,
                "Bibliobf:NotificationWakeLock"
            )
            wakeLock?.acquire(3500L)
        } catch (_: Exception) {}

        val isUrgent = category == "URGENT" || category == "EXAM_ALERT"
        val isAdminAlert = category == "ADMIN_ALERT"
        val activeChannelId = when {
            isAdminAlert -> CHANNEL_ADMIN_ID
            isUrgent -> CHANNEL_URGENT_ID
            else -> CHANNEL_ID
        }
        val finalNotificationId = if (!uniqueId.isNullOrBlank()) {
            kotlin.math.abs(uniqueId.hashCode()) % 100000
        } else {
            notificationId
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            if (!targetDocId.isNullOrBlank()) {
                putExtra("EXTRA_TARGET_DOC_ID", targetDocId)
            }
            putExtra("EXTRA_NOTIF_CATEGORY", category)
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context,
            finalNotificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, activeChannelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(if (isAdminAlert) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(
                when {
                    isAdminAlert -> NotificationCompat.CATEGORY_ERROR
                    isUrgent -> NotificationCompat.CATEGORY_ALARM
                    else -> NotificationCompat.CATEGORY_MESSAGE
                }
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0, 450, 200, 450))

        try {
            with(NotificationManagerCompat.from(context)) {
                notify(finalNotificationId, builder.build())
            }
            if (!uniqueId.isNullOrBlank()) {
                markNotificationAsShownOnDevice(context, uniqueId)
            }
        } catch (e: SecurityException) {
            // Permission not granted or restricted
        }
    }

    fun sendPlayStoreUpdateNotification(
        context: Context,
        versionCode: Int,
        versionName: String,
        releaseNotes: String,
        playStoreUrl: String
    ) {
        val uniqueId = "playstore_update_v$versionCode"
        if (hasNotificationBeenShownOnDevice(context, uniqueId)) {
            return
        }

        createNotificationChannel(context)

        val pkg = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val webIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(playStoreUrl)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val launchIntent = try {
            if (marketIntent.resolveActivity(context.packageManager) != null) marketIntent else webIntent
        } catch (_: Throwable) {
            webIntent
        }

        val notifId = kotlin.math.abs(uniqueId.hashCode()) % 100000
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val body = if (releaseNotes.isNotBlank()) {
            "La version $versionName est disponible sur Google Play. $releaseNotes"
        } else {
            "La version $versionName de BiblioBF est disponible sur Google Play."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Mise à jour BiblioBF $versionName")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            with(NotificationManagerCompat.from(context)) {
                notify(notifId, builder.build())
            }
            markNotificationAsShownOnDevice(context, uniqueId)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted
        }
    }

    /**
     * Routes a notification cleanly:
     * - When the user is actively inside the app: displays an in-app floating popup banner.
     * - When the app is closed or backgrounded (or [forceSystem] is true): displays an Android system notification.
     */
    fun deliverNotification(
        context: Context,
        uniqueId: String,
        title: String,
        message: String,
        category: String = "SYSTEM",
        targetDocId: String? = null,
        forceSystem: Boolean = false
    ) {
        if (uniqueId.isNotBlank() && hasNotificationBeenShownOnDevice(context, uniqueId) && !forceSystem) {
            return
        }

        if (!forceSystem && AppForegroundTracker.canShowInAppPopup) {
            InAppNotificationPopupManager.enqueueBanner(
                InAppNotificationBanner(
                    id = uniqueId.ifBlank { "inapp_${System.currentTimeMillis()}" },
                    title = title,
                    message = message,
                    category = category,
                    targetDocId = targetDocId
                )
            )
            if (uniqueId.isNotBlank()) {
                markNotificationAsShownOnDevice(context, uniqueId)
            }
        } else {
            sendSystemNotification(
                context = context,
                uniqueId = uniqueId.takeIf { it.isNotBlank() && !forceSystem },
                title = title,
                message = message,
                category = category,
                targetDocId = targetDocId
            )
        }
    }

    /**
     * Strictly Admin-only notification helper for errors, quota limits, or outages.
     * Never emits anything when [isAdmin] is false.
     */
    fun sendAdminAlertNotification(
        context: Context,
        isAdmin: Boolean,
        uniqueId: String,
        title: String,
        message: String
    ) {
        if (!isAdmin) return
        deliverNotification(
            context = context,
            uniqueId = uniqueId,
            title = title,
            message = message,
            category = "ADMIN_ALERT",
            targetDocId = null,
            forceSystem = !AppForegroundTracker.canShowInAppPopup
        )
    }

    /**
     * Clears any queued in-app banners and cancels active Admin system notifications
     * so Admin details can never appear to another user signing in on the same device.
     */
    fun clearAdminNotifications(context: Context) {
        InAppNotificationPopupManager.clearAll()
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.activeNotifications?.forEach { sbn ->
                    if (sbn.notification.channelId == CHANNEL_ADMIN_ID) {
                        manager.cancel(sbn.tag, sbn.id)
                    }
                }
            } else {
                manager.cancelAll()
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Seeds initial study reminders and triggers a welcoming study notification.
     */
    suspend fun setupInitialStudyReminders(
        context: Context,
        repository: BibliobfRepository,
        userId: String
    ) = withContext(Dispatchers.IO) {
        // No automatic or fake notifications injected; only real broadcast notifications are displayed.
    }
}
