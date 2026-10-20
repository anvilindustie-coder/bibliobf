package com.example.util

import android.os.SystemClock
import android.util.Log
import com.example.data.repository.BibliobfRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Traqueur précis et optimisé du temps réel passé par l'élève dans l'application.
 * Les fiches et PDF étant consultés sans lecteur invasif, ce tracker mesure le temps
 * effectif de révision et d'utilisation au premier plan.
 *
 * - Sauvegarde par intervalles réguliers (30 secondes) pour ne perdre aucune minute
 *   même en cas de fermeture inattendue.
 * - Flushe instantanément dès que l'application passe en arrière-plan (onPause).
 * - Alimente directement les statistiques quotidiennes, le pic hebdomadaire sur 7 jours,
 *   les badges de motivation et la vue administrateur « Élèves & Temps ».
 */
object AppStudyTimeTracker {
    private const val TAG = "AppStudyTimeTracker"
    private const val INTERVAL_SECONDS = 30L

    private var sessionJob: Job? = null
    private var lastFlushUptimeMillis = 0L
    private var isTracking = false

    fun startTracking(
        scope: CoroutineScope,
        repository: BibliobfRepository,
        getCurrentUserId: () -> String?
    ) {
        if (isTracking) return
        isTracking = true
        lastFlushUptimeMillis = SystemClock.uptimeMillis()

        sessionJob?.cancel()
        sessionJob = scope.launch(Dispatchers.IO) {
            while (isActive && isTracking) {
                delay(INTERVAL_SECONDS * 1000L)
                flushInternal(repository, getCurrentUserId)
            }
        }
        Log.d(TAG, "Suivi du temps de révision applicatif démarré.")
    }

    fun flushSession(
        scope: CoroutineScope,
        repository: BibliobfRepository,
        getCurrentUserId: () -> String?
    ) {
        sessionJob?.cancel()
        sessionJob = null
        isTracking = false

        scope.launch(Dispatchers.IO) {
            flushInternal(repository, getCurrentUserId)
        }
    }

    private suspend fun flushInternal(
        repository: BibliobfRepository,
        getCurrentUserId: () -> String?
    ) {
        val now = SystemClock.uptimeMillis()
        if (lastFlushUptimeMillis == 0L) {
            lastFlushUptimeMillis = now
            return
        }

        val elapsedMs = now - lastFlushUptimeMillis
        val elapsedSeconds = (elapsedMs / 1000L).toInt()

        if (elapsedSeconds >= 5) {
            lastFlushUptimeMillis = now
            val userId = getCurrentUserId()
            if (!userId.isNullOrBlank()) {
                try {
                    repository.recordAppStudySession(userId, elapsedSeconds)
                    Log.d(TAG, "Temps de révision enregistré : +$elapsedSeconds s pour $userId")
                } catch (e: Throwable) {
                    Log.w(TAG, "Erreur enregistrement temps d'étude: ${e.message}")
                }
            }
        }
    }
}
