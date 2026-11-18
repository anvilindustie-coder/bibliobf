package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.supabase.SupabaseService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Shared background cloud sync + notification evaluation runner used by both
 * [SmartNotificationWorker] (WorkManager) and [ScheduledNotificationReceiver] (AlarmManager).
 * Ensures new cloud documents and broadcasts are fetched and evaluated even when the app is closed.
 */
object BackgroundNotificationSyncHelper {
    private const val TAG = "BgNotifSyncHelper"

    suspend fun syncAndEvaluate(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        try {
            SmartNotificationManager.recordInstallTimeIfNeeded(appContext)
            val db = BibliobfDatabase.getInstance(appContext)
            val supabase = SupabaseService(appContext)
            val firebase = FirebaseService(appContext)

            // Fetch newly published documents from Supabase & Firestore quietly
            val supaDocs = try {
                supabase.fetchAndClassifyCloudDocuments()
            } catch (_: Throwable) {
                emptyList()
            }
            val fireDocs = try {
                firebase.fetchCloudDocuments()
            } catch (_: Throwable) {
                emptyList()
            }
            val combined = (supaDocs + fireDocs).distinctBy { it.id }
            if (combined.isNotEmpty()) {
                try {
                    db.documentDao().insertDocuments(combined)
                } catch (_: Throwable) {}
            }

            // Deliver any new admin broadcasts / fulfilled requests
            try {
                RealtimeNotificationSyncManager.checkAndDeliverNotifications(appContext)
            } catch (_: Throwable) {}

            // Evaluate personalized smart notification
            val result = SmartNotificationManager.evaluateAndSendSmartNotification(appContext)
            Log.d(TAG, "Background evaluation complete: sent=${result.sent}, reason='${result.reason}'")
        } catch (e: Throwable) {
            Log.w(TAG, "Background notification check warning: ${e.message}")
        }
    }
}

/**
 * Play-Policy compliant inexact Doze-safe alarm scheduler (`setAndAllowWhileIdle` only,
 * zero SCHEDULE_EXACT_ALARM usage) so closed-app notifications fire reliably across OEMs
 * while never firing immediately after app install.
 */
object NotificationAlarmScheduler {
    private const val TAG = "NotifAlarmScheduler"
    private const val REQUEST_CODE = 40771
    private const val ACTION_SCHEDULED_NOTIF_CHECK = "com.example.bibliobf.ACTION_SCHEDULED_NOTIF_CHECK"
    private const val DEFAULT_INTERVAL_MS = 2L * 60L * 60L * 1000L // 2 hours
    private const val MIN_DELAY_MS = 45L * 60L * 1000L // 45 minutes

    fun computeNextTriggerMillis(
        installTimeMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val earliestAfterInstall = installTimeMs + ((SmartNotificationManager.MIN_POST_INSTALL_HOURS + 0.5f) * 3_600_000f).toLong()
        val candidate = Calendar.getInstance().apply {
            timeInMillis = nowMs + DEFAULT_INTERVAL_MS
        }
        val hour = candidate.get(Calendar.HOUR_OF_DAY)
        if (hour >= 22 || hour < 7) {
            if (hour >= 22) {
                candidate.add(Calendar.DAY_OF_YEAR, 1)
            }
            candidate.set(Calendar.HOUR_OF_DAY, 7)
            candidate.set(Calendar.MINUTE, 30)
            candidate.set(Calendar.SECOND, 0)
            candidate.set(Calendar.MILLISECOND, 0)
        }
        return maxOf(candidate.timeInMillis, maxOf(nowMs + MIN_DELAY_MS, earliestAfterInstall))
    }

    fun scheduleNextAlarm(context: Context) {
        try {
            val appContext = context.applicationContext
            val installTime = SmartNotificationManager.recordInstallTimeIfNeeded(appContext)
            val triggerAt = computeNextTriggerMillis(installTime)

            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(appContext, ScheduledNotificationReceiver::class.java).apply {
                action = ACTION_SCHEDULED_NOTIF_CHECK
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
            Log.d(TAG, "Next background notification check scheduled in ${(triggerAt - System.currentTimeMillis()) / 60000L} min")
        } catch (e: Throwable) {
            Log.w(TAG, "Could not schedule Doze-safe alarm: ${e.message}")
        }
    }
}

class ScheduledNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                BackgroundNotificationSyncHelper.syncAndEvaluate(appContext)
            } catch (e: Throwable) {
                Log.w("ScheduledNotifRx", "Receiver sync error: ${e.message}")
            } finally {
                NotificationAlarmScheduler.scheduleNextAlarm(appContext)
                pendingResult.finish()
            }
        }
    }
}
