package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.NotificationEntity
import com.example.data.model.SentNotificationLogEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserSettingsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

object SmartNotificationManager {
    private const val TAG = "SmartNotification"
    const val PREFS_ACTIVITY = "bibliobf_activity_prefs"
    const val KEY_LAST_ACTIVE = "key_last_app_active_time"
    const val KEY_PREVIOUS_SESSION_ACTIVE = "key_prev_session_active_time"
    private const val KEY_LAST_APPROACH = "key_last_psychological_approach"

    const val CHANNEL_STUDY = "bibliobf_study_reminders"
    const val CHANNEL_MOTIVATION = "bibliobf_motivation"
    const val CHANNEL_RECOMMENDATIONS = "bibliobf_recommendations"
    const val CHANNEL_COMMUNITY = "bibliobf_community"
    const val CHANNEL_IMPORTANT = "bibliobf_important"

    /**
     * Records the user's active presence in the app.
     * Called on app launch, resume, or document reading.
     */
    fun recordAppActivity(context: Context, userId: String? = null) {
        try {
            val prefs = context.getSharedPreferences(PREFS_ACTIVITY, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastActive = prefs.getLong(KEY_LAST_ACTIVE, 0L)
            val editor = prefs.edit()
            // If more than 30 minutes since last activity, preserve previous session time
            // so WelcomeBackManager can detect long absence when the user returns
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
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Rappels stimulants et légers pour accompagner vos révisions."
                },
                NotificationChannel(
                    CHANNEL_MOTIVATION,
                    "Encouragements & Conseils",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Petits mots d'encouragement et conseils méthodologiques."
                },
                NotificationChannel(
                    CHANNEL_RECOMMENDATIONS,
                    "Suggestions de lecture",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Fiches et sujets clés recommandés pour votre niveau."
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
                    description = "Informations scolaires importantes."
                }
            )

            channels.forEach { notificationManager.createNotificationChannel(it) }
        }
    }

    /**
     * Analyzes student activity and behavior, and triggers an adaptive, psychologically
     * tailored notification to re-engage students who haven't opened the app,
     * without being intrusive or causing app uninstalls.
     */
    suspend fun evaluateAndSendSmartNotification(
        context: Context,
        userId: String? = null,
        forceTest: Boolean = false,
        forcedCategory: String? = null
    ): SmartEvalResult = withContext(Dispatchers.IO) {
        try {
            initNotificationChannels(context)
            val db = BibliobfDatabase.getInstance(context)
            val userDao = db.userDao()
            val settingsDao = db.userSettingsDao()
            val logDao = db.sentNotificationLogDao()
            val readingDao = db.readingDao()
            val docDao = db.documentDao()
            val notifDao = db.notificationDao()

            val activeStoredId = try {
                val authPrefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
                val legacyPrefs = context.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
                authPrefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
            } catch (_: Exception) {
                null
            }

            val targetUserId = userId ?: activeStoredId ?: return@withContext SmartEvalResult(
                sent = false,
                reason = "Aucun utilisateur connecté pour les rappels d'étude."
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

            // Verification 1: Master switch
            if (!settings.notificationsEnabled && !forceTest) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "Notifications désactivées dans les paramètres."
                )
            }

            val now = Calendar.getInstance()
            val currentHour = now.get(Calendar.HOUR_OF_DAY)
            val currentMinute = now.get(Calendar.MINUTE)
            val currentMinutesOfDay = currentHour * 60 + currentMinute
            val dayOfWeek = now.get(Calendar.DAY_OF_WEEK) // SUNDAY=1, MONDAY=2, ... SATURDAY=7

            // Règle 1 : Protection absolue des heures de cours (Lundi au Samedi de 07h00 à 18h00)
            val isSchoolDay = dayOfWeek in Calendar.MONDAY..Calendar.SATURDAY
            val isClassHours = isSchoolDay && (currentMinutesOfDay in (7 * 60)..(18 * 60))
            if (!forceTest && isClassHours) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "Heures de cours (du lundi au samedi de 07h à 18h) : l'élève est en classe, notification bloquée pour ne pas le perturber."
                )
            }

            // Règle 2 : Protection de la nuit et du sommeil (21h30 à 07h00)
            val isNightHours = currentMinutesOfDay >= 21 * 60 + 30 || currentMinutesOfDay < 7 * 60
            if (!forceTest && isNightHours) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "Période de repos nocturne (21h30 à 07h00) : notification silencieuse."
                )
            }

            // Calculate user absence / inactivity duration
            val lastActiveTime = getLastActiveTime(context)
            val inactivityHours = if (lastActiveTime > 0L) {
                (System.currentTimeMillis() - lastActiveTime) / (1000f * 3600f)
            } else {
                36f // Treat as moderately absent if unknown
            }

            // If user has been in the app less than 2 hours ago, don't interrupt them!
            if (!forceTest && inactivityHours < 2f) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "L'utilisateur était récemment dans l'application."
                )
            }

            // Règle 3 : Strictement 1 seule notification intelligente par jour (jamais au hasard)
            val maxAllowedToday = 1

            val startOfDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val sentTodayCount = logDao.countSentSince(targetUserId, startOfDay)
            if (!forceTest && sentTodayCount >= maxAllowedToday) {
                return@withContext SmartEvalResult(
                    sent = false,
                    reason = "Une notification de révision a déjà été envoyée aujourd'hui. Limite de 1/jour respectée."
                )
            }

            // Minimum interval check (at least 5 hours between two notifications)
            val lastLog = logDao.getLastSentLog(targetUserId)
            if (!forceTest && lastLog != null) {
                val diffHours = (System.currentTimeMillis() - lastLog.sentAt) / (1000f * 3600f)
                val requiredInterval = if (inactivityHours > 48f) 5f else 8f
                if (diffHours < requiredInterval) {
                    return@withContext SmartEvalResult(
                        sent = false,
                        reason = "Intervalle de repos respecté (${String.format(java.util.Locale.US, "%.1f", diffHours)}h)."
                    )
                }
            }

            // Select Psychological Strategy according to user absence
            val previousApproach = getLastPsychologicalApproach(context)
            val firstName = user.fullName.trim().split(" ").firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "Élève"
            val grade = user.gradeLevel.ifBlank { "3e" }

            val chosenApproach = forcedCategory ?: pickPsychologicalApproach(inactivityHours, previousApproach)
            saveLastPsychologicalApproach(context, chosenApproach)

            // Generate content for the chosen approach
            val generatedContent = generatePsychologicalContent(
                approach = chosenApproach,
                firstName = firstName,
                grade = grade,
                inactivityHours = inactivityHours,
                currentHour = currentHour,
                docDao = docDao,
                lastActiveTime = lastActiveTime
            )

            // Send Android Notification
            val notifId = (System.currentTimeMillis() % 100000).toInt()
            val channelId = when (chosenApproach) {
                "MOTIVATION", "NO_GUILT" -> CHANNEL_MOTIVATION
                "RECOMMENDATION", "CURIOSITY" -> CHANNEL_RECOMMENDATIONS
                "COMMUNITY" -> CHANNEL_COMMUNITY
                else -> CHANNEL_STUDY
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("NAVIGATE_DOC_ID", generatedContent.targetDocId)
                putExtra("NOTIFICATION_CATEGORY", chosenApproach)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(generatedContent.title)
                .setContentText(generatedContent.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(generatedContent.body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setColor(ContextCompat.getColor(context, android.R.color.holo_blue_dark))
                .build()

            try {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            } catch (e: Throwable) {
                Log.w("SmartNotification", "Notification non affichée ou permission non accordée: ${e.message}")
            }

            // Save in-app notification & log
            val inAppNotification = NotificationEntity(
                id = UUID.randomUUID().toString(),
                userId = targetUserId,
                title = generatedContent.title,
                message = generatedContent.body,
                type = chosenApproach,
                timestamp = System.currentTimeMillis(),
                isRead = false,
                targetDocId = generatedContent.targetDocId
            )
            notifDao.insertNotification(inAppNotification)

            val logEntry = SentNotificationLogEntity(
                id = UUID.randomUUID().toString(),
                userId = targetUserId,
                category = chosenApproach,
                title = generatedContent.title,
                message = generatedContent.body,
                targetDocId = generatedContent.targetDocId,
                sentAt = System.currentTimeMillis(),
                wasOpened = false
            )
            logDao.insertLog(logEntry)

            return@withContext SmartEvalResult(
                sent = true,
                title = generatedContent.title,
                body = generatedContent.body,
                category = chosenApproach,
                reason = "Notification personnalisée envoyée."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Erreur notification: ${e.message}", e)
            return@withContext SmartEvalResult(
                sent = false,
                reason = "Erreur: ${e.message}"
            )
        }
    }

    /**
     * Chooses the best psychological angle to re-engage the student based on how long they've been away,
     * ensuring rotation so the user never gets the same tone back-to-back.
     */
    private fun pickPsychologicalApproach(inactivityHours: Float, previousApproach: String?): String {
        val pool = when {
            inactivityHours in 1.5f..24f -> listOf("MICRO_STEP", "CURIOSITY", "RECOMMENDATION")
            inactivityHours in 24f..48f -> listOf("NO_GUILT", "MICRO_STEP", "PEER_MOMENTUM", "AI_HELP")
            else -> listOf("ABSENCE_REENGAGEMENT", "ABSENCE_REENGAGEMENT", "NO_GUILT", "ASPIRATION", "MICRO_STEP")
        }
        val candidates = pool.filter { it != previousApproach }.ifEmpty { pool }
        return candidates.random()
    }

    private suspend fun generatePsychologicalContent(
        approach: String,
        firstName: String,
        grade: String,
        inactivityHours: Float,
        currentHour: Int,
        docDao: com.example.data.local.DocumentDao,
        lastActiveTime: Long = 0L
    ): GeneratedMessage {
        val sampleDoc = try {
            val docs = docDao.getVerifiedDocumentsForGradeDirect(grade)
            docs.shuffled().firstOrNull()
        } catch (_: Exception) {
            null
        }

        val greeting = if (currentHour in 6..12) "Bonjour $firstName" else if (currentHour in 13..17) "$firstName" else "Bonsoir $firstName"

        // Handle specific long-absence re-engagement with actual new documents count
        if (approach == "ABSENCE_REENGAGEMENT" || inactivityHours >= 48f) {
            val sinceTime = if (lastActiveTime > 0L) lastActiveTime else (System.currentTimeMillis() - (inactivityHours * 3600 * 1000L).toLong())
            val recentDocs = try {
                docDao.getDocumentsPublishedSinceDirect(sinceTime).filter { doc ->
                    doc.gradeLevel.equals(grade, ignoreCase = true) || doc.gradeLevel == "Tous niveaux"
                }
            } catch (_: Exception) {
                emptyList()
            }

            val scannedCount = recentDocs.count { it.imageUrisJson != null || it.id.startsWith("doc_scan_") }
            val newCount = recentDocs.size
            val daysAway = (inactivityHours / 24f).toInt().coerceAtLeast(2)

            if (scannedCount > 0) {
                val topScanned = recentDocs.firstOrNull { it.imageUrisJson != null || it.id.startsWith("doc_scan_") }
                return GeneratedMessage(
                    title = "Nouveaux sujets scannés en $grade",
                    body = "$firstName, $scannedCount nouveau(x) sujet(s) et devoirs scannés sont disponibles pour ta classe. Viens t'exercer !",
                    targetDocId = topScanned?.id ?: sampleDoc?.id
                )
            } else if (newCount > 0) {
                val subjects = recentDocs.map { it.subject }.filter { it.isNotBlank() }.distinct().take(2).joinToString(" et ")
                val subjectDetail = if (subjects.isNotBlank()) " en $subjects" else ""
                return GeneratedMessage(
                    title = "Nouveaux documents pour ta classe",
                    body = "$firstName, $newCount nouveau(x) document(s)$subjectDetail ont été ajoutés pour le niveau $grade.",
                    targetDocId = recentDocs.firstOrNull()?.id ?: sampleDoc?.id
                )
            } else {
                return GeneratedMessage(
                    title = "Reprends tes révisions en $grade",
                    body = "$firstName, cela fait $daysAway jours ! Prends 5 minutes pour réviser un sujet clé et garder le rythme.",
                    targetDocId = sampleDoc?.id
                )
            }
        }

        return when (approach) {
            "MICRO_STEP" -> {
                val microMessages = listOf(
                    "Même 3 petites minutes de lecture suffisent pour garder l'esprit alerte. Prêt pour une fiche rapide de $grade ?",
                    "Pas besoin de faire de longues heures. Un coup d'œil à un résumé clé aujourd'hui, et c'est validé !",
                    "Un seul exercice résolu aujourd'hui te donne une longueur d'avance. Fais un tour rapide !"
                )
                GeneratedMessage(
                    title = "$greeting Un petit pas rapide",
                    body = microMessages.random(),
                    targetDocId = sampleDoc?.id
                )
            }

            "NO_GUILT" -> {
                val noGuiltMessages = listOf(
                    "Pas d'inquiétude si tu étais occupé ces derniers temps. BiblioBF est là dès que tu veux reprendre en douceur.",
                    "Aucune pression, chacun avance à son rythme. Viens jeter un œil quand tu as un moment libre.",
                    "La reprise se fait pas à pas. Reviens découvrir une fiche simplifiée pour ta classe de $grade."
                )
                GeneratedMessage(
                    title = "Reprends à ton rythme",
                    body = noGuiltMessages.random(),
                    targetDocId = sampleDoc?.id
                )
            }

            "CURIOSITY" -> {
                val docTitle = sampleDoc?.title ?: "Épreuve type de $grade"
                val curiosityMessages = listOf(
                    "Savais-tu qu'une astuce clé permet de gagner des points précieux en ${sampleDoc?.subject ?: "examen"} ? Découvre-la dans « $docTitle ».",
                    "Une nouvelle ressource commentée vient d'être mise en avant pour le niveau $grade.",
                    "Un exercice souvent posé aux examens vient d'être partagé. Saurais-tu le résoudre ?"
                )
                GeneratedMessage(
                    title = "Le savais-tu ?",
                    body = curiosityMessages.random(),
                    targetDocId = sampleDoc?.id
                )
            }

            "PEER_MOMENTUM" -> {
                GeneratedMessage(
                    title = "Dynamique de classe",
                    body = "Plusieurs élèves de $grade révisent actuellement leurs annales sur BiblioBF. Rejoins le mouvement !",
                    targetDocId = sampleDoc?.id
                )
            }

            "AI_HELP" -> {
                GeneratedMessage(
                    title = "Besoin d'un coup de pouce ?",
                    body = "Un problème ou un devoir difficile en cours ? Pose ta question à l'assistant pour une explication claire et bienveillante.",
                    targetDocId = sampleDoc?.id
                )
            }

            "ASPIRATION" -> {
                val aspirationMessages = listOf(
                    "Chaque notion comprise aujourd'hui construit ta réussite au diplôme. Tu en es capable $firstName !",
                    "Rappelle-toi tes objectifs pour la fin de l'année. Une petite lecture aujourd'hui fait toute la différence.",
                    "L'excellence est une habitude qui se construit un jour à la fois. Continue tes progrès !"
                )
                GeneratedMessage(
                    title = "Cap sur tes objectifs",
                    body = aspirationMessages.random(),
                    targetDocId = sampleDoc?.id
                )
            }

            else -> {
                GeneratedMessage(
                    title = "$greeting Prêt pour réviser ?",
                    body = "Découvre les sujets et résumés préparés pour la classe de $grade.",
                    targetDocId = sampleDoc?.id
                )
            }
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
