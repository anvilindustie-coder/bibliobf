package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d("BootCompletedReceiver", "Received broadcast: $action")
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            try {
                // Ensure notification channels exist
                NotificationManagerHelper.createNotificationChannel(context)

                // Start instant realtime notification listening
                RealtimeNotificationSyncManager.start(context)

                // Schedule background workers as fallback
                CloudSyncWorker.schedulePeriodicSync(context)
                SmartNotificationWorker.schedulePeriodicCheck(context)
                Log.d("BootCompletedReceiver", "Notification services successfully initialized on boot.")
            } catch (e: Exception) {
                Log.w("BootCompletedReceiver", "Error initializing on boot: ${e.message}")
            }
        }
    }
}
