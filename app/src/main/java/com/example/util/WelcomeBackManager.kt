package com.example.util

import android.content.Context
import android.content.SharedPreferences
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WelcomeBackSummary(
    val daysAbsent: Int,
    val newDocsCount: Int,
    val scannedDocsCount: Int,
    val recentSubjectNames: List<String>,
    val sampleNewDocuments: List<DocumentEntity>
)

object WelcomeBackManager {

    private const val PREFS_ACTIVITY = "bibliobf_activity_prefs"
    private const val KEY_LAST_ACTIVE = "key_last_app_active_time"
    private const val KEY_PREVIOUS_SESSION_ACTIVE = "key_prev_session_active_time"
    private const val KEY_LAST_WELCOME_SHOWN = "key_last_welcome_shown_time"

    // Minimum absence threshold in days to trigger the welcome back popup
    const val MIN_ABSENCE_DAYS_FOR_WELCOME = 3

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)

    private fun userKey(base: String, userId: String?): String =
        if (userId.isNullOrBlank()) base else "${base}_${userId}"

    /**
     * Marks an explicit fresh login or registration so reconnect/sign-up never immediately
     * displays a Welcome Back / XP popup.
     */
    fun markUserSessionStarted(context: Context, userId: String) {
        if (userId.isBlank()) return
        try {
            val now = System.currentTimeMillis()
            prefs(context).edit()
                .putLong(userKey(KEY_LAST_ACTIVE, userId), now)
                .putLong(userKey(KEY_LAST_WELCOME_SHOWN, userId), now)
                .remove(userKey(KEY_PREVIOUS_SESSION_ACTIVE, userId))
                .putLong(KEY_LAST_ACTIVE, now)
                .putLong(KEY_LAST_WELCOME_SHOWN, now)
                .remove(KEY_PREVIOUS_SESSION_ACTIVE)
                .apply()
        } catch (_: Exception) {}
    }

    /**
     * Checks if the student has returned passively after an absence of 3+ days (for their own account)
     * and retrieves a summary of new documents published during their absence.
     */
    suspend fun evaluateWelcomeBack(
        context: Context,
        user: UserEntity?
    ): WelcomeBackSummary? = withContext(Dispatchers.IO) {
        try {
            if (user == null || user.id.isBlank()) return@withContext null
            if (UiOverlayCoordinator.isWithinPostAuthGrace(user.id)) return@withContext null

            val prefs = prefs(context)
            val prevSessionTime = prefs.getLong(userKey(KEY_PREVIOUS_SESSION_ACTIVE, user.id), 0L)
            val lastActiveTime = if (prevSessionTime > 0L) prevSessionTime else prefs.getLong(userKey(KEY_LAST_ACTIVE, user.id), 0L)
            if (lastActiveTime <= 0L) return@withContext null

            val now = System.currentTimeMillis()
            val diffMillis = now - lastActiveTime
            val daysAbsent = (diffMillis / (1000L * 3600L * 24L)).toInt()

            if (daysAbsent < MIN_ABSENCE_DAYS_FOR_WELCOME) {
                return@withContext null
            }

            // Avoid showing multiple times on the same day
            val lastWelcomeShown = prefs.getLong(userKey(KEY_LAST_WELCOME_SHOWN, user.id), 0L)
            val hoursSinceLastWelcome = (now - lastWelcomeShown) / (1000L * 3600L)
            if (hoursSinceLastWelcome < 20) {
                return@withContext null
            }

            val db = BibliobfDatabase.getInstance(context)
            val docDao = db.documentDao()

            // Fetch documents added during absence
            val allNewDocs = docDao.getDocumentsPublishedSinceDirect(lastActiveTime)
            val userGrade = user.gradeLevel
            val userSeries = user.seriesOrOption

            val gradeFilteredDocs = if (userGrade.isNotBlank()) {
                allNewDocs.filter { doc ->
                    GradeMatcher.matchesGrade(doc, userGrade, userSeries) || doc.gradeLevel.equals(userGrade, ignoreCase = true)
                }
            } else {
                allNewDocs
            }

            val docsToUse = if (gradeFilteredDocs.isNotEmpty()) gradeFilteredDocs else allNewDocs
            val scannedCount = docsToUse.count { it.imageUrisJson != null || it.id.startsWith("doc_scan_") }
            val subjects = docsToUse.map { it.subject }.filter { it.isNotBlank() }.distinct().take(3)

            WelcomeBackSummary(
                daysAbsent = daysAbsent,
                newDocsCount = docsToUse.size,
                scannedDocsCount = scannedCount,
                recentSubjectNames = subjects,
                sampleNewDocuments = docsToUse.take(5)
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Marks that the welcome-back dialog was displayed to avoid repetitive popups.
     */
    fun markWelcomeBackDisplayed(context: Context, userId: String? = null) {
        val now = System.currentTimeMillis()
        val editor = prefs(context).edit()
            .putLong(KEY_LAST_WELCOME_SHOWN, now)
            .remove(KEY_PREVIOUS_SESSION_ACTIVE)
        if (!userId.isNullOrBlank()) {
            editor
                .putLong(userKey(KEY_LAST_WELCOME_SHOWN, userId), now)
                .remove(userKey(KEY_PREVIOUS_SESSION_ACTIVE, userId))
        }
        editor.apply()
    }
}
