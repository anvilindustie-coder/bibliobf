package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.NotificationEntity
import com.example.data.model.ReadingProgressEntity
import com.example.data.model.SentNotificationLogEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserSettingsEntity
import com.example.ui.components.computeRegularityStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.UUID

object SmartNotificationManager {
    private const val TAG = "SmartNotification"
    const val PREFS_ACTIVITY = "bibliobf_activity_prefs"
    const val KEY_LAST_ACTIVE = "key_last_app_active_time"
    const val KEY_PREVIOUS_SESSION_ACTIVE = "key_prev_session_active_time"
    private const val KEY_INSTALL_TIME = "key_first_install_time_ms"
    private const val KEY_LAST_DOC_WATERMARK = "key_last_doc_watermark_ms"
    private const val KEY_LAST_APPROACH = "key_last_psychological_approach"

    const val MIN_POST_INSTALL_HOURS = 4f
    const val PRE_INSTALL_TOLERANCE_MS = 120_000L

    const val CHANNEL_STUDY = "bibliobf_study_reminders"
    const val CHANNEL_MOTIVATION = "bibliobf_motivation"
    const val CHANNEL_RECOMMENDATIONS = "bibliobf_recommendations"
    const val CHANNEL_COMMUNITY = "bibliobf_community"
    const val CHANNEL_IMPORTANT = "bibliobf_important"

    /**
     * Records the first-launch / install timestamp once so fresh installs NEVER receive
     * notifications at the exact second the app is installed.
     */
    fun recordInstallTimeIfNeeded(context: Context): Long {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val existing = prefs.getLong(KEY_INSTALL_TIME, 0L)
            if (existing > 0L) {
                existing
            } else {
                val now = System.currentTimeMillis()
                prefs.edit()
                    .putLong(KEY_INSTALL_TIME, now)
                    .putLong(KEY_LAST_DOC_WATERMARK, now)
                    .apply()
                now
            }
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    fun getInstallTime(context: Context): Long {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val stored = prefs.getLong(KEY_INSTALL_TIME, 0L)
            if (stored > 0L) stored else recordInstallTimeIfNeeded(context)
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    fun isPostInstallGraceElapsed(
        installTimeMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        minHours: Float = MIN_POST_INSTALL_HOURS
    ): Boolean {
        if (installTimeMs <= 0L) return false
        val requiredMs = (minHours * 3_600_000f).toLong().coerceAtLeast(0L)
        return (nowMs - installTimeMs) >= requiredMs
    }

    fun hasPassedInstallGrace(
        context: Context,
        minHours: Float = MIN_POST_INSTALL_HOURS,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val installTime = getInstallTime(context)
        return isPostInstallGraceElapsed(installTime, nowMs, minHours)
    }

    /**
     * Returns true when a cloud notification/broadcast predates this device's app installation
     * (so it should be recorded silently in history without popping up on install).
     */
    fun isPreInstallTimestamp(
        context: Context,
        createdAtMs: Long,
        toleranceMs: Long = PRE_INSTALL_TOLERANCE_MS
    ): Boolean {
        val installTime = getInstallTime(context)
        return createdAtMs > 0L && createdAtMs < (installTime - toleranceMs)
    }

    fun getAndInitDocWatermark(context: Context): Long {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val stored = prefs.getLong(KEY_LAST_DOC_WATERMARK, 0L)
            if (stored > 0L) {
                stored
            } else {
                val installTime = getInstallTime(context)
                prefs.edit().putLong(KEY_LAST_DOC_WATERMARK, installTime).apply()
                installTime
            }
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    fun updateDocWatermark(context: Context, timestampMs: Long) {
        try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val current = prefs.getLong(KEY_LAST_DOC_WATERMARK, 0L)
            if (timestampMs > current) {
                prefs.edit().putLong(KEY_LAST_DOC_WATERMARK, timestampMs).apply()
            }
        } catch (_: Exception) {}
    }

    /**
     * Records the user's active presence in the app.
     * Called on app launch, resume, or document reading.
     */
    fun recordAppActivity(context: Context, userId: String? = null) {
        try {
            recordInstallTimeIfNeeded(context)
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastActive = prefs.getLong(KEY_LAST_ACTIVE, 0L)
            val editor = prefs.edit()
            if (lastActive > 0L && (now - lastActive) > 30 * 60 * 1000L) {
                editor.putLong(KEY_PREVIOUS_SESSION_ACTIVE, lastActive)
            }
            editor.putLong(KEY_LAST_ACTIVE, now)

            if (!userId.isNullOrBlank()) {
                val userLastKey = "${KEY_LAST_ACTIVE}_$userId"
                val userPrevKey = "${KEY_PREVIOUS_SESSION_ACTIVE}_$userId"
                val userLastActive = prefs.getLong(userLastKey, 0L)
                if (userLastActive > 0L && (now - userLastActive) > 30 * 60 * 1000L) {
                    editor.putLong(userPrevKey, userLastActive)
                }
                editor.putLong(userLastKey, now)
            }
            editor.apply()
        } catch (_: Exception) {}
    }

    private fun getLastActiveTime(context: Context): Long {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            prefs.getLong(KEY_LAST_ACTIVE, 0L)
        } catch (_: Exception) {
            0L
        }
    }

    private fun getPreviousSessionActiveTime(context: Context, userId: String? = null): Long {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val userPrev = if (!userId.isNullOrBlank()) prefs.getLong("${KEY_PREVIOUS_SESSION_ACTIVE}_$userId", 0L) else 0L
            if (userPrev > 0L) userPrev else prefs.getLong(KEY_PREVIOUS_SESSION_ACTIVE, 0L)
        } catch (_: Exception) {
            0L
        }
    }

    fun areSystemNotificationsEnabled(context: Context): Boolean {
        return try {
            val mgr = androidx.core.app.NotificationManagerCompat.from(context)
            if (!mgr.areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun getLastPsychologicalApproach(context: Context): String? {
        return try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            prefs.getString(KEY_LAST_APPROACH, null)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveLastPsychologicalApproach(context: Context, approach: String) {
        try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_LAST_APPROACH, approach).apply()
        } catch (_: Exception) {}
    }

    fun initNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val channels = listOf(
                NotificationChannel(
                    CHANNEL_STUDY,
                    "Rappels personnalisés",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Rappels de révision et reprises de lecture adaptés à votre rythme."
                    enableVibration(true)
                },
                NotificationChannel(
                    CHANNEL_MOTIVATION,
                    "Encouragements & Progression",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Suivi de série, défis du compagnon et mots d'encouragement."
                },
                NotificationChannel(
                    CHANNEL_RECOMMENDATIONS,
                    "Nouveaux documents & Suggestions",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Nouveaux cours, annales et fiches publiés pour votre classe."
                    enableVibration(true)
                },
                NotificationChannel(
                    CHANNEL_COMMUNITY,
                    "Vie scolaire & Entraide",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Actualités de la communauté éducative."
                },
                NotificationChannel(
                    CHANNEL_IMPORTANT,
                    "Informations importantes",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Informations scolaires importantes et examens."
                    enableVibration(true)
                }
            )

            channels.forEach { notificationManager.createNotificationChannel(it) }
        }
    }

    /**
     * Checks whether the current day & time respect the user's [UserSettingsEntity] preferences:
     * allowed days, night quiet hours, and enabled Morning / Afternoon / Evening slots.
     */
    fun isAllowedByUserSchedule(
        settings: UserSettingsEntity,
        now: Calendar
    ): Pair<Boolean, String?> {
        val allowedDaysSet = settings.allowedDays
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()

        if (allowedDaysSet.isNotEmpty()) {
            val dayIndex = when (now.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                Calendar.SUNDAY -> 7
                else -> 1
            }
            if (dayIndex !in allowedDaysSet) {
                return false to "Jour désactivé dans vos préférences de notification."
            }
        }

        val currentMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val quietStartMin = parseTimeToMinutes(settings.quietStart, 22 * 60)
        val quietEndMin = parseTimeToMinutes(settings.quietEnd, 6 * 60)

        if (settings.quietHoursEnabled) {
            val inQuietHours = if (quietStartMin > quietEndMin) {
                currentMinutes >= quietStartMin || currentMinutes < quietEndMin
            } else {
                currentMinutes in quietStartMin until quietEndMin
            }
            if (inQuietHours) {
                return false to "Période silencieuse nocturne (${settings.quietStart} - ${settings.quietEnd})."
            }
        }

        val morningBoundaryEnd = 12 * 60
        val afternoonBoundaryEnd = 17 * 60 + 30
        val effectiveStart = minOf(quietEndMin, 7 * 60)
        val effectiveEveningEnd = if (quietStartMin > afternoonBoundaryEnd) quietStartMin else 22 * 60

        val isMorning = currentMinutes in effectiveStart until morningBoundaryEnd
        val isAfternoon = currentMinutes in morningBoundaryEnd until afternoonBoundaryEnd
        val isEvening = currentMinutes in afternoonBoundaryEnd until effectiveEveningEnd

        val inAllowedPeriod = (isMorning && settings.morningEnabled) ||
            (isAfternoon && settings.afternoonEnabled) ||
            (isEvening && settings.eveningEnabled) ||
            (!settings.quietHoursEnabled && !isMorning && !isAfternoon && !isEvening &&
                (settings.morningEnabled || settings.afternoonEnabled || settings.eveningEnabled))

        if (!inAllowedPeriod) {
            return false to "Créneau horaire désactivé dans vos préférences."
        }

        return true to null
    }

    fun computeDailyCapAndMinInterval(settings: UserSettingsEntity): Pair<Int, Float> {
        return when (settings.frequencyMode.uppercase(Locale.US)) {
            "MINIMAL" -> 1 to 12f
            "LOW" -> 2 to 6f
            "FREQUENT" -> maxOf(settings.maxNotificationsPerDay, 4).coerceAtMost(6) to 2.5f
            else -> settings.maxNotificationsPerDay.coerceIn(1, 5) to settings.minIntervalHours.toFloat().coerceAtLeast(2.5f)
        }
    }

    /**
     * Evaluates user context (real reading history, unfinished documents, new cloud docs matching
     * grade/series/subjects, streak & Poussin milestone, weekly page goals) and delivers a
     * personalized notification:
     * - As an In-App Popup when inside the app
     * - As an Android System Notification when the app is closed or backgrounded
     */
    suspend fun evaluateAndSendSmartNotification(
        context: Context,
        userId: String? = null,
        forceTest: Boolean = false,
        forcedCategory: String? = null
    ): SmartEvalResult = withContext(Dispatchers.IO) {
        try {
            initNotificationChannels(context)
            recordInstallTimeIfNeeded(context)

            val db = BibliobfDatabase.getInstance(context)
            val userDao = db.userDao()
            val settingsDao = db.userSettingsDao()
            val logDao = db.sentNotificationLogDao()
            val readingDao = db.readingDao()
            val docDao = db.documentDao()
            val notifDao = db.notificationDao()
            val dailyActivityDao = db.dailyActivityDao()

            val activeStoredId = try {
                val authPrefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
                val legacyPrefs = context.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
                authPrefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
            } catch (_: Exception) {
                null
            }

            val targetUserId = userId ?: activeStoredId ?: return@withContext SmartEvalResult(
                sent = false,
                reason = "Aucun utilisateur connecté."
            )
            val user = userDao.getUserDirect(targetUserId) ?: return@withContext SmartEvalResult(
                sent = false,
                reason = "Utilisateur introuvable."
            )

            var settings = settingsDao.getUserSettingsDirect(targetUserId)
            if (settings == null) {
                settings = UserSettingsEntity(userId = targetUserId)
                settingsDao.saveUserSettings(settings)
            }

            if (!settings.notificationsEnabled && !forceTest) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "Notifications désactivées dans les paramètres."
                )
            }

            // Never fire at install time or right after sign-up / account reconnect
            if (!forceTest) {
                if (!hasPassedInstallGrace(context, MIN_POST_INSTALL_HOURS)) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = "Période de grâce après installation active (aucun envoi immédiat)."
                    )
                }
                if (UiOverlayCoordinator.isWithinPostAuthGrace(targetUserId)) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = "Connexion récente : attente avant le prochain rappel."
                    )
                }
            }

            val nowCal = Calendar.getInstance()
            if (!forceTest) {
                val (scheduleAllowed, scheduleReason) = isAllowedByUserSchedule(settings, nowCal)
                if (!scheduleAllowed) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = scheduleReason ?: "En dehors des créneaux autorisés."
                    )
                }
            }

            val nowMs = System.currentTimeMillis()
            val installTime = getInstallTime(context)
            val lastActiveTime = getLastActiveTime(context)
            val prevSessionActive = getPreviousSessionActiveTime(context, targetUserId)
            val effectiveLastActive = if (lastActiveTime > 0L) lastActiveTime else installTime
            val inactivityHours = ((nowMs - effectiveLastActive) / (1000f * 3600f)).coerceAtLeast(0f)
            val absenceBetweenSessionsHours = if (prevSessionActive > 0L) {
                ((nowMs - prevSessionActive) / (1000f * 3600f)).coerceAtLeast(0f)
            } else {
                0f
            }

            // Discover real newly published documents matching user's grade/subjects
            val docWatermark = getAndInitDocWatermark(context)
            val matchingNewDocs = findMatchingNewDocuments(
                docDao = docDao,
                user = user,
                sinceTimestamp = docWatermark
            )

            val (maxPerDay, minIntervalHours) = computeDailyCapAndMinInterval(settings)

            if (!forceTest) {
                val startOfDay = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis

                val sentTodayCount = logDao.countSentSince(targetUserId, startOfDay)
                if (sentTodayCount >= maxPerDay) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = "Quota journalier atteint ($sentTodayCount/$maxPerDay)."
                    )
                }

                val lastLog = logDao.getLastSentLog(targetUserId)
                if (lastLog != null) {
                    val diffHours = (nowMs - lastLog.sentAt) / (1000f * 3600f)
                    val requiredInterval = if (matchingNewDocs.isNotEmpty() && settings.recommendationsEnabled) {
                        minOf(minIntervalHours, 2.0f)
                    } else {
                        minIntervalHours
                    }
                    if (diffHours < requiredInterval) {
                        return@withContext SmartEvalResult(
                            sent = false,
                            reason = "Intervalle minimum respecté (${String.format(Locale.US, "%.1f", diffHours)}h)."
                        )
                    }
                }

                val isFirstDailyReminder = lastLog == null || ((nowMs - lastLog.sentAt) >= 8L * 3_600_000L)
                val backgroundQuietOk = !AppForegroundTracker.isInForeground && (inactivityHours >= 0.25f || isFirstDailyReminder)
                val returningForegroundOk = AppForegroundTracker.isInForeground && (absenceBetweenSessionsHours >= 3.0f || isFirstDailyReminder)

                if (matchingNewDocs.isEmpty() && !backgroundQuietOk && !returningForegroundOk) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = "L'utilisateur était récemment actif."
                    )
                }
            }

            // Build full personalization context from real local database & progress snapshots
            val readingHistory = try {
                readingDao.getUserReadingHistoryDirect(targetUserId)
            } catch (_: Exception) {
                emptyList()
            }
            val latestUnfinishedProgress = readingHistory
                .filter { !it.isCompleted && it.totalPages > 1 && it.lastPageRead < it.totalPages }
                .maxByOrNull { it.lastReadTimestamp }
            val unfinishedDoc = latestUnfinishedProgress?.let {
                try {
                    docDao.getDocumentByIdDirect(it.docId)
                } catch (_: Exception) {
                    null
                }
            }

            val statsSnapshot = UserStatsCloudPersistence.getSnapshot(context, targetUserId)
            val dailyActivities = try {
                dailyActivityDao.getAllActivityForUserDirect(targetUserId)
            } catch (_: Exception) {
                emptyList()
            }
            val regularityStats = computeRegularityStats(
                activeStreakDays = statsSnapshot.activeStreakDays,
                dailyActivities = dailyActivities,
                accountCreatedAtMillis = user.createdAt
            )

            val streakDaysVal = maxOf(statsSnapshot.activeStreakDays, regularityStats.effectiveEvolutionDays)
            val daysToNextVal = ((regularityStats.nextMilestone?.minDays ?: regularityStats.currentChallengeTargetDays) - regularityStats.effectiveEvolutionDays).coerceAtLeast(0)

            val previousApproach = getLastPsychologicalApproach(context)
            val chosenCategory = forcedCategory ?: selectPersonalizedCategory(
                settings = settings,
                hasNewDocs = matchingNewDocs.isNotEmpty(),
                hasUnfinishedDoc = unfinishedDoc != null,
                streakDays = streakDaysVal,
                daysToNextMilestone = daysToNextVal,
                inactivityHours = inactivityHours,
                previousApproach = previousApproach
            ) ?: return@withContext SmartEvalResult(
                sent = false,
                reason = "Toutes les catégories de notifications sont désactivées."
            )

            saveLastPsychologicalApproach(context, chosenCategory)

            val generatedContent = buildPersonalizedContent(
                category = chosenCategory,
                user = user,
                currentHour = nowCal.get(Calendar.HOUR_OF_DAY),
                inactivityHours = inactivityHours,
                matchingNewDocs = matchingNewDocs,
                unfinishedDoc = unfinishedDoc,
                unfinishedProgress = latestUnfinishedProgress,
                statsSnapshot = statsSnapshot,
                regularityStats = regularityStats,
                docDao = docDao
            )

            if (chosenCategory == "NEW_DOCUMENT" && matchingNewDocs.isNotEmpty()) {
                val maxDocTs = matchingNewDocs.maxOf { it.publicationDateMillis }
                updateDocWatermark(context, maxDocTs)
            }

            val uniqueNotifId = "smart_${chosenCategory.lowercase(Locale.US)}_${nowMs / 60000L}_${UUID.randomUUID().toString().take(6)}"

            val inAppNotification = NotificationEntity(
                id = uniqueNotifId,
                userId = targetUserId,
                title = generatedContent.title,
                message = generatedContent.body,
                type = mapToUiNotificationType(chosenCategory),
                timestamp = nowMs,
                isRead = false,
                targetDocId = generatedContent.targetDocId
            )
            notifDao.insertNotification(inAppNotification)

            val logEntry = SentNotificationLogEntity(
                id = UUID.randomUUID().toString(),
                userId = targetUserId,
                category = chosenCategory,
                title = generatedContent.title,
                message = generatedContent.body,
                targetDocId = generatedContent.targetDocId,
                sentAt = nowMs,
                wasOpened = false
            )
            logDao.insertLog(logEntry)

            NotificationManagerHelper.deliverNotification(
                context = context,
                uniqueId = uniqueNotifId,
                title = generatedContent.title,
                message = generatedContent.body,
                category = chosenCategory,
                targetDocId = generatedContent.targetDocId,
                forceSystem = false
            )

            return@withContext SmartEvalResult(
                sent = true,
                title = generatedContent.title,
                body = generatedContent.body,
                category = chosenCategory,
                reason = if (AppForegroundTracker.isInForeground) {
                    "Popup in-app affiché."
                } else {
                    "Notification système envoyée."
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Erreur notification: ${e.message}", e)
            return@withContext SmartEvalResult(
                sent = false,
                reason = "Erreur: ${e.message}"
            )
        }
    }

    private suspend fun findMatchingNewDocuments(
        docDao: com.example.data.local.DocumentDao,
        user: UserEntity,
        sinceTimestamp: Long
    ): List<DocumentEntity> {
        return try {
            val grade = user.gradeLevel.trim()
            val preferredSubjects = user.preferredSubjects
                .split(",", ";")
                .map { it.trim().lowercase(Locale.FRENCH) }
                .filter { it.isNotBlank() }

            docDao.getDocumentsPublishedSinceDirect(sinceTimestamp)
                .filter { doc ->
                    !doc.isHidden &&
                        doc.isVerifiedByAdmin &&
                        doc.authorId != user.id &&
                        (
                            grade.isBlank() ||
                                doc.gradeLevel.equals(grade, ignoreCase = true) ||
                                doc.gradeLevel.equals("Tous niveaux", ignoreCase = true)
                            )
                }
                .sortedByDescending { doc ->
                    val subjectMatch = preferredSubjects.any { pref ->
                        doc.subject.lowercase(Locale.FRENCH).contains(pref) ||
                            doc.title.lowercase(Locale.FRENCH).contains(pref)
                    }
                    val exactGrade = doc.gradeLevel.equals(grade, ignoreCase = true)
                    (if (subjectMatch) 10L else 0L) + (if (exactGrade) 5L else 0L) + doc.publicationDateMillis / 1_000_000L
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun selectPersonalizedCategory(
        settings: UserSettingsEntity,
        hasNewDocs: Boolean,
        hasUnfinishedDoc: Boolean,
        streakDays: Int,
        daysToNextMilestone: Int,
        inactivityHours: Float,
        previousApproach: String?
    ): String? {
        if (hasNewDocs && (settings.recommendationsEnabled || settings.importantEnabled)) {
            return "NEW_DOCUMENT"
        }

        val candidates = mutableListOf<String>()
        if (settings.studyRemindersEnabled) {
            candidates.add("STUDY_REMINDER")
            if (hasUnfinishedDoc) candidates.add("STUDY_REMINDER")
        }
        if (settings.motivationEnabled) {
            candidates.add("MOTIVATION")
            if (daysToNextMilestone in 1..2 || streakDays >= 2) {
                candidates.add("MOTIVATION")
            }
        }
        if (settings.recommendationsEnabled) {
            candidates.add("RECOMMENDATION")
        }
        if (settings.goalsEnabled) {
            candidates.add("GOALS")
        }
        if (settings.communityEnabled && inactivityHours >= 18f) {
            candidates.add("COMMUNITY")
        }
        if (settings.importantEnabled && inactivityHours >= 36f) {
            candidates.add("IMPORTANT")
        }

        if (candidates.isEmpty()) return null
        val rotated = candidates.filter { it != previousApproach }.ifEmpty { candidates }
        return rotated.random()
    }

    private suspend fun buildPersonalizedContent(
        category: String,
        user: UserEntity,
        currentHour: Int,
        inactivityHours: Float,
        matchingNewDocs: List<DocumentEntity>,
        unfinishedDoc: DocumentEntity?,
        unfinishedProgress: ReadingProgressEntity?,
        statsSnapshot: CloudUserStatsSnapshot,
        regularityStats: com.example.ui.components.RegularityStats,
        docDao: com.example.data.local.DocumentDao
    ): GeneratedMessage {
        val firstName = user.firstName
        val grade = user.gradeLevel.ifBlank { "3e" }
        val greeting = when (currentHour) {
            in 5..12 -> "Bonjour $firstName"
            in 13..17 -> "$firstName"
            else -> "Bonsoir $firstName"
        }

        val preferredSubjects = user.preferredSubjects
            .split(",", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val candidateDocs = try {
            docDao.getVerifiedDocumentsForGradeDirect(grade)
                .filter { !it.isHidden }
        } catch (_: Exception) {
            emptyList()
        }

        val recommendedDoc = candidateDocs.firstOrNull { doc ->
            preferredSubjects.any { doc.subject.contains(it, ignoreCase = true) } &&
                doc.id != unfinishedDoc?.id
        } ?: candidateDocs.firstOrNull { it.id != unfinishedDoc?.id }
            ?: candidateDocs.firstOrNull()

        return when (category) {
            "NEW_DOCUMENT" -> {
                val topDoc = matchingNewDocs.firstOrNull() ?: recommendedDoc
                val count = matchingNewDocs.size.coerceAtLeast(1)
                if (count == 1 && topDoc != null) {
                    GeneratedMessage(
                        title = "Nouveau ${topDoc.docType.lowercase(Locale.FRENCH)} en ${topDoc.subject}",
                        body = "$firstName, « ${topDoc.title} » vient d'être ajouté pour la classe de $grade.",
                        targetDocId = topDoc.id
                    )
                } else {
                    val subjectsText = matchingNewDocs
                        .map { it.subject }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(2)
                        .joinToString(" et ")
                    val suffix = if (subjectsText.isNotBlank()) " en $subjectsText" else ""
                    GeneratedMessage(
                        title = "$count nouveaux documents en $grade",
                        body = "$firstName, découvre ${topDoc?.title ?: "les dernières ressources"}$suffix ajoutées pour ta classe.",
                        targetDocId = topDoc?.id
                    )
                }
            }

            "STUDY_REMINDER" -> {
                if (unfinishedDoc != null && unfinishedProgress != null) {
                    GeneratedMessage(
                        title = "$greeting, poursuis ta lecture",
                        body = "Tu étais à la page ${unfinishedProgress.lastPageRead}/${unfinishedProgress.totalPages} de « ${unfinishedDoc.title} » (${unfinishedDoc.subject}).",
                        targetDocId = unfinishedDoc.id
                    )
                } else if (recommendedDoc != null) {
                    GeneratedMessage(
                        title = "$greeting, révise ${recommendedDoc.subject}",
                        body = "Prends 5 minutes pour consulter « ${recommendedDoc.title} » (${recommendedDoc.gradeLevel}).",
                        targetDocId = recommendedDoc.id
                    )
                } else {
                    GeneratedMessage(
                        title = "$greeting, moment de révision",
                        body = "Un court passage sur tes cours de $grade aujourd'hui consolide ta progression.",
                        targetDocId = null
                    )
                }
            }

            "MOTIVATION" -> {
                val streak = maxOf(statsSnapshot.activeStreakDays, regularityStats.effectiveEvolutionDays)
                val daysLeft = ((regularityStats.nextMilestone?.minDays ?: regularityStats.currentChallengeTargetDays) - regularityStats.effectiveEvolutionDays).coerceAtLeast(0)
                val nextTitle = regularityStats.nextMilestone?.shortTitle
                val regPct = regularityStats.regularityPercent
                when {
                    streak > 0 && nextTitle != null && daysLeft in 1..3 -> {
                        GeneratedMessage(
                            title = "Série de $streak jours — Cap sur $nextTitle",
                            body = "$firstName, plus que $daysLeft jour(s) pour atteindre le palier ${regularityStats.nextMilestone?.badgeLabel ?: ""} ! Régularité actuelle : $regPct%.",
                            targetDocId = unfinishedDoc?.id ?: recommendedDoc?.id
                        )
                    }
                    streak >= 3 -> {
                        GeneratedMessage(
                            title = "$streak jours de série active",
                            body = "Bravo $firstName ! Tu maintiens $regPct% de régularité (${statsSnapshot.totalXp} XP). Une courte lecture aujourd'hui garde ton rythme.",
                            targetDocId = unfinishedDoc?.id ?: recommendedDoc?.id
                        )
                    }
                    else -> {
                        val subjectHint = preferredSubjects.firstOrNull() ?: "tes matières clés"
                        GeneratedMessage(
                            title = "$greeting, garde l'élan",
                            body = "Commence une nouvelle série aujourd'hui en $subjectHint ($grade). Chaque page lue compte.",
                            targetDocId = recommendedDoc?.id
                        )
                    }
                }
            }

            "GOALS" -> {
                val weeklyGoal = user.readingGoalPagesPerWeek.coerceAtLeast(10)
                val pagesDone = statsSnapshot.pagesReadCount
                GeneratedMessage(
                    title = "Objectif hebdomadaire ($grade)",
                    body = "$firstName, tu as lu $pagesDone pages au total (objectif : $weeklyGoal pages/semaine). Fais avancer ton compteur aujourd'hui.",
                    targetDocId = unfinishedDoc?.id ?: recommendedDoc?.id
                )
            }

            "COMMUNITY" -> {
                GeneratedMessage(
                    title = "Ressources partagées en $grade",
                    body = "Des élèves et enseignants partagent de nouveaux sujets et corrigés pour ta filière (${user.seriesOrOption}).",
                    targetDocId = recommendedDoc?.id
                )
            }

            "IMPORTANT" -> {
                val targetName = if (grade in listOf("3e", "Terminale", "CAP", "BEP", "BAC")) {
                    "préparation d'examen ($grade)"
                } else {
                    "programme de $grade"
                }
                GeneratedMessage(
                    title = "Cap sur ta réussite en $grade",
                    body = if (inactivityHours >= 48f) {
                        "$firstName, tes documents de $targetName t'attendent pour reprendre à ton rythme."
                    } else {
                        "Révise une notion essentielle du $targetName dès que tu as 5 minutes."
                    },
                    targetDocId = recommendedDoc?.id
                )
            }

            else -> { // RECOMMENDATION
                val subjectFocus = preferredSubjects.firstOrNull() ?: recommendedDoc?.subject ?: grade
                if (recommendedDoc != null) {
                    GeneratedMessage(
                        title = "Sélection pour toi en ${recommendedDoc.subject}",
                        body = "$firstName, découvre « ${recommendedDoc.title} » adapté à ton profil $grade (${user.seriesOrOption}).",
                        targetDocId = recommendedDoc.id
                    )
                } else {
                    GeneratedMessage(
                        title = "Suggestions $subjectFocus ($grade)",
                        body = "$firstName, consulte les fiches et exercices disponibles pour progresser dans ta classe.",
                        targetDocId = null
                    )
                }
            }
        }
    }

    private fun mapToUiNotificationType(category: String): String {
        return when (category) {
            "NEW_DOCUMENT", "RECOMMENDATION" -> "RECOMMENDATION"
            "MOTIVATION", "GOALS" -> "STREAK"
            "IMPORTANT" -> "LEVEL_UPDATE"
            else -> "SYSTEM"
        }
    }

    private fun parseTimeToMinutes(timeStr: String, default: Int): Int {
        return try {
            val parts = timeStr.split(":")
            if (parts.size == 2) {
                parts[0].trim().toInt() * 60 + parts[1].trim().toInt()
            } else default
        } catch (_: Exception) {
            default
        }
    }
}

data class GeneratedMessage(
    val title: String,
    val body: String,
    val targetDocId: String? = null
)

data class SmartEvalResult(
    val sent: Boolean,
    val title: String? = null,
    val body: String? = null,
    val category: String? = null,
    val reason: String
)
