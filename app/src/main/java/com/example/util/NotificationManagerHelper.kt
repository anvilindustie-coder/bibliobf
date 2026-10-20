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
    private const val CHANNEL_NAME = "Rappels & Révisions BiblioBF"
    private const val CHANNEL_URGENT_NAME = "Alertes Examens & Directives Urgentes"
    private const val CHANNEL_DESC = "Notifications d'encouragement aux révisions et annales d'examens"
    private const val CHANNEL_URGENT_DESC = "Alertes officielles d'examens et messages urgents"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val standardChannel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = CHANNEL_DESC
                enableLights(true)
                enableVibration(true)
            }
            val urgentChannel = NotificationChannel(CHANNEL_URGENT_ID, CHANNEL_URGENT_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_URGENT_DESC
                enableLights(true)
                enableVibration(true)
            }
            notificationManager.createNotificationChannel(standardChannel)
            notificationManager.createNotificationChannel(urgentChannel)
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

        val isUrgent = category == "URGENT" || category == "EXAM_ALERT"
        val activeChannelId = if (isUrgent) CHANNEL_URGENT_ID else CHANNEL_ID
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
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)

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
