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

    fun sendSystemNotification(
        context: Context,
        notificationId: Int = (1..9999).random(),
        title: String,
        message: String,
        category: String = "SYSTEM",
        targetDocId: String? = null
    ) {
        createNotificationChannel(context)

        val isUrgent = category == "URGENT" || category == "EXAM_ALERT"
        val activeChannelId = if (isUrgent) CHANNEL_URGENT_ID else CHANNEL_ID

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            if (!targetDocId.isNullOrBlank()) {
                putExtra("EXTRA_TARGET_DOC_ID", targetDocId)
            }
            putExtra("EXTRA_NOTIF_CATEGORY", category)
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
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
                notify(notificationId, builder.build())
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
        val sampleReminders = listOf(
            NotificationEntity(
                id = "notif_study_1",
                userId = userId,
                title = " C'est l'heure de réviser !",
                message = "Prenez 15 minutes aujourd'hui pour lire un cours ou réviser un sujet du BEPC / BAC sur BiblioBF.",
                timestamp = System.currentTimeMillis() - 3600000,
                type = "STUDY_REMINDER",
                isRead = false
            ),
            NotificationEntity(
                id = "notif_study_2",
                userId = userId,
                title = " Entraînement Mathématiques & SVT",
                message = "De nouvelles annales et corrigés détaillés sont disponibles pour votre classe.",
                timestamp = System.currentTimeMillis() - 7200000,
                type = "RECOMMENDATION",
                isRead = false
            ),
            NotificationEntity(
                id = "notif_study_3",
                userId = userId,
                title = " Préparez vos examens officiels",
                message = "Testez vos connaissances avec les sujets d'examens blancs et le tuteur d'apprentissage.",
                timestamp = System.currentTimeMillis() - 86400000,
                type = "EXAM_ALERT",
                isRead = true
            )
        )

        try {
            for (notif in sampleReminders) {
                repository.insertNotificationDirect(notif)
            }
        } catch (e: Exception) {
            // Ignored
        }
    }
}
