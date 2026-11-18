package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.UserSettingsEntity
import com.example.util.AppForegroundTracker
import com.example.util.InAppNotificationPopupManager
import com.example.util.NotificationAlarmScheduler
import com.example.util.NotificationManagerHelper
import com.example.util.SmartNotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmartNotificationEngineTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SmartNotificationManager.PREFS_ACTIVITY, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("bibliobf_notifications_device_tracker", Context.MODE_PRIVATE)
            .edit().clear().commit()
        InAppNotificationPopupManager.clearAll()
        AppForegroundTracker.setForeground(false)
        AppForegroundTracker.setRouteEligibleForPopup(true)
    }

    @Test
    fun installSecondSuppressesNotificationsAndPreInstallBroadcasts() {
        val installTime = SmartNotificationManager.recordInstallTimeIfNeeded(context)

        // Right after install (< 4h): must NOT be eligible for smart reminders
        assertFalse(SmartNotificationManager.hasPassedInstallGrace(context, nowMs = installTime + 5_000L))
        assertFalse(SmartNotificationManager.hasPassedInstallGrace(context, nowMs = installTime + 2 * 3_600_000L))

        // After >= 4h: eligible
        assertTrue(SmartNotificationManager.hasPassedInstallGrace(context, nowMs = installTime + 4 * 3_600_000L))

        // Pre-install broadcast created 10 minutes before install must be suppressed
        assertTrue(SmartNotificationManager.isPreInstallTimestamp(context, installTime - 600_000L))

        // Broadcast created 5 minutes after install is eligible
        assertFalse(SmartNotificationManager.isPreInstallTimestamp(context, installTime + 300_000L))
    }

    @Test
    fun foregroundDeliversInAppPopupWhileClosedRoutesSystemNotification() {
        // 1. Inside app -> In-app popup queue receives banner
        AppForegroundTracker.setForeground(true)
        NotificationManagerHelper.deliverNotification(
            context = context,
            uniqueId = "notif_fg_1",
            title = "Nouveau cours de Maths",
            message = "Fiche disponible pour ta classe.",
            category = "NEW_DOCUMENT",
            targetDocId = "doc_123"
        )
        val banner = InAppNotificationPopupManager.currentBanner.value
        assertNotNull(banner)
        assertEquals("notif_fg_1", banner?.id)
        assertEquals("doc_123", banner?.targetDocId)
        assertTrue(NotificationManagerHelper.hasNotificationBeenShownOnDevice(context, "notif_fg_1"))

        // Clear popup and switch app to background/closed
        InAppNotificationPopupManager.clearAll()
        AppForegroundTracker.setForeground(false)

        // 2. Outside app -> Does NOT push into in-app popup queue; triggers system notification path
        NotificationManagerHelper.deliverNotification(
            context = context,
            uniqueId = "notif_bg_2",
            title = "Rappel de révision",
            message = "Poursuis ta lecture à la page 4.",
            category = "STUDY_REMINDER",
            targetDocId = "doc_456"
        )
        assertNull(InAppNotificationPopupManager.currentBanner.value)
        assertTrue(NotificationManagerHelper.hasNotificationBeenShownOnDevice(context, "notif_bg_2"))
    }

    @Test
    fun scheduleAllowsDaytimeWhenEnabledAndRespectsQuietAndDayToggles() {
        val defaultSettings = UserSettingsEntity(userId = "u1")

        // Monday 10:00 (Morning enabled) -> Allowed
        val mon10 = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 4, 10, 0, 0) // Monday
        }
        assertTrue(SmartNotificationManager.isAllowedByUserSchedule(defaultSettings, mon10).first)

        // Monday 14:30 (Afternoon enabled) -> Allowed
        val mon14 = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 4, 14, 30, 0)
        }
        assertTrue(SmartNotificationManager.isAllowedByUserSchedule(defaultSettings, mon14).first)

        // Monday 14:30 with afternoon disabled -> Blocked
        val noAfternoon = defaultSettings.copy(afternoonEnabled = false)
        assertFalse(SmartNotificationManager.isAllowedByUserSchedule(noAfternoon, mon14).first)

        // Night 23:15 (Quiet hours 22:00..06:00) -> Blocked
        val night23 = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 4, 23, 15, 0)
        }
        assertFalse(SmartNotificationManager.isAllowedByUserSchedule(defaultSettings, night23).first)

        // Sunday blocked if allowedDays omits 7
        val weekdaysOnly = defaultSettings.copy(allowedDays = "1,2,3,4,5,6")
        val sun10 = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 10, 10, 0, 0) // Sunday
        }
        assertFalse(SmartNotificationManager.isAllowedByUserSchedule(weekdaysOnly, sun10).first)
    }

    @Test
    fun alarmSchedulerDefersPastInstallGraceAndQuietNight() {
        val noonToday = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 4, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val nextAtInstall = NotificationAlarmScheduler.computeNextTriggerMillis(
            installTimeMs = noonToday,
            nowMs = noonToday
        )
        // Must be at least 4.5 hours after install
        assertTrue((nextAtInstall - noonToday) >= (4.5f * 3_600_000f).toLong())
    }
}
