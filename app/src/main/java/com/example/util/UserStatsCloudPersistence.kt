package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CloudUserStatsSnapshot(
    val totalXp: Int = 0,
    val currentLevel: Int = 1,
    val activeStreakDays: Int = 0,
    val readingTimeMinutes: Int = 0,
    val documentsReadCount: Int = 0,
    val documentsDownloadedCount: Int = 0,
    val documentsPublishedCount: Int = 0,
    val pagesReadCount: Int = 0,
    val quizzesCompleted: Int = 0,
    val flashcardsMastered: Int = 0,
    val sharesCount: Int = 0,
    val corisBalance: Int = 10
) {
    fun hasAnyProgress(): Boolean =
        totalXp > 0 || currentLevel > 1 || activeStreakDays > 0 ||
            readingTimeMinutes > 0 || documentsReadCount > 0 ||
            documentsDownloadedCount > 0 || documentsPublishedCount > 0 ||
            pagesReadCount > 0 || quizzesCompleted > 0 ||
            flashcardsMastered > 0 || sharesCount > 0 || corisBalance > 10

    fun mergeMax(other: CloudUserStatsSnapshot): CloudUserStatsSnapshot {
        return CloudUserStatsSnapshot(
            totalXp = maxOf(totalXp, other.totalXp),
            currentLevel = maxOf(currentLevel, other.currentLevel),
            activeStreakDays = maxOf(activeStreakDays, other.activeStreakDays),
            readingTimeMinutes = maxOf(readingTimeMinutes, other.readingTimeMinutes),
            documentsReadCount = maxOf(documentsReadCount, other.documentsReadCount),
            documentsDownloadedCount = maxOf(documentsDownloadedCount, other.documentsDownloadedCount),
            documentsPublishedCount = maxOf(documentsPublishedCount, other.documentsPublishedCount),
            pagesReadCount = maxOf(pagesReadCount, other.pagesReadCount),
            quizzesCompleted = maxOf(quizzesCompleted, other.quizzesCompleted),
            flashcardsMastered = maxOf(flashcardsMastered, other.flashcardsMastered),
            sharesCount = maxOf(sharesCount, other.sharesCount),
            corisBalance = maxOf(corisBalance, other.corisBalance)
        )
    }
}

/**
 * Persists and merges student XP, level, streak, quizzes, flashcards, reading minutes, and Cauris
 * locally and inside Supabase profile notes so progress never resets after sign-out or reconnect.
 */
object UserStatsCloudPersistence {
    private const val PREFS_NAME = "bibliobf_user_stats_snapshot"

    private val _snapshotVersion = MutableStateFlow(0L)
    val snapshotVersion: StateFlow<Long> = _snapshotVersion.asStateFlow()

    fun getSnapshot(context: Context?, userId: String): CloudUserStatsSnapshot {
        if (context == null || userId.isBlank()) return CloudUserStatsSnapshot()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = "${userId}_"
        return CloudUserStatsSnapshot(
            totalXp = prefs.getInt("${p}xp", 0),
            currentLevel = prefs.getInt("${p}lvl", 1).coerceAtLeast(1),
            activeStreakDays = prefs.getInt("${p}strk", 0),
            readingTimeMinutes = prefs.getInt("${p}mins", 0),
            documentsReadCount = prefs.getInt("${p}rd", 0),
            documentsDownloadedCount = prefs.getInt("${p}dl", 0),
            documentsPublishedCount = prefs.getInt("${p}pub", 0),
            pagesReadCount = prefs.getInt("${p}pg", 0),
            quizzesCompleted = prefs.getInt("${p}qz", 0),
            flashcardsMastered = prefs.getInt("${p}fc", 0),
            sharesCount = prefs.getInt("${p}sh", 0),
            corisBalance = prefs.getInt("${p}coris", 10).coerceAtLeast(10)
        )
    }

    fun mergeAndSaveSnapshot(
        context: Context?,
        userId: String,
        incoming: CloudUserStatsSnapshot,
        notifyFlow: Boolean = true
    ): CloudUserStatsSnapshot {
        if (context == null || userId.isBlank()) return incoming
        val current = getSnapshot(context, userId)
        val merged = current.mergeMax(incoming)
        if (merged != current) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val p = "${userId}_"
            prefs.edit()
                .putInt("${p}xp", merged.totalXp)
                .putInt("${p}lvl", merged.currentLevel)
                .putInt("${p}strk", merged.activeStreakDays)
                .putInt("${p}mins", merged.readingTimeMinutes)
                .putInt("${p}rd", merged.documentsReadCount)
                .putInt("${p}dl", merged.documentsDownloadedCount)
                .putInt("${p}pub", merged.documentsPublishedCount)
                .putInt("${p}pg", merged.pagesReadCount)
                .putInt("${p}qz", merged.quizzesCompleted)
                .putInt("${p}fc", merged.flashcardsMastered)
                .putInt("${p}sh", merged.sharesCount)
                .putInt("${p}coris", merged.corisBalance)
                .apply()

            // Also keep share counter synchronized in user_engagement_prefs
            val engagementPrefs = context.getSharedPreferences("user_engagement_prefs", Context.MODE_PRIVATE)
            val existingShares = engagementPrefs.getInt("shares_$userId", 0)
            if (merged.sharesCount > existingShares) {
                engagementPrefs.edit().putInt("shares_$userId", merged.sharesCount).apply()
            }

            if (notifyFlow) {
                _snapshotVersion.value = System.nanoTime()
            }
        }
        return merged
    }

    fun encodeNotesParts(snapshot: CloudUserStatsSnapshot): List<String> {
        val parts = mutableListOf<String>()
        if (snapshot.totalXp > 0) parts.add("xp:${snapshot.totalXp}")
        if (snapshot.currentLevel > 1) parts.add("lvl:${snapshot.currentLevel}")
        if (snapshot.activeStreakDays > 0) parts.add("strk:${snapshot.activeStreakDays}")
        if (snapshot.readingTimeMinutes > 0) parts.add("mins:${snapshot.readingTimeMinutes}")
        if (snapshot.documentsReadCount > 0) parts.add("rd:${snapshot.documentsReadCount}")
        if (snapshot.documentsDownloadedCount > 0) parts.add("dl:${snapshot.documentsDownloadedCount}")
        if (snapshot.documentsPublishedCount > 0) parts.add("pub:${snapshot.documentsPublishedCount}")
        if (snapshot.pagesReadCount > 0) parts.add("pg:${snapshot.pagesReadCount}")
        if (snapshot.quizzesCompleted > 0) parts.add("qz:${snapshot.quizzesCompleted}")
        if (snapshot.flashcardsMastered > 0) parts.add("fc:${snapshot.flashcardsMastered}")
        if (snapshot.sharesCount > 0) parts.add("sh:${snapshot.sharesCount}")
        if (snapshot.corisBalance > 10) parts.add("coris:${snapshot.corisBalance}")
        return parts
    }

    fun parseFromNotes(notes: String): CloudUserStatsSnapshot? {
        if (notes.isBlank()) return null
        var xp = 0
        var lvl = 1
        var strk = 0
        var mins = 0
        var rd = 0
        var dl = 0
        var pub = 0
        var pg = 0
        var qz = 0
        var fc = 0
        var sh = 0
        var coris = 10
        var foundAny = false

        notes.split("|").forEach { token ->
            val clean = token.trim()
            when {
                clean.startsWith("xp:") -> {
                    xp = clean.removePrefix("xp:").toIntOrNull() ?: xp
                    foundAny = true
                }
                clean.startsWith("lvl:") -> {
                    lvl = (clean.removePrefix("lvl:").toIntOrNull() ?: lvl).coerceAtLeast(1)
                    foundAny = true
                }
                clean.startsWith("strk:") -> {
                    strk = clean.removePrefix("strk:").toIntOrNull() ?: strk
                    foundAny = true
                }
                clean.startsWith("mins:") -> {
                    mins = clean.removePrefix("mins:").toIntOrNull() ?: mins
                    foundAny = true
                }
                clean.startsWith("rd:") -> {
                    rd = clean.removePrefix("rd:").toIntOrNull() ?: rd
                    foundAny = true
                }
                clean.startsWith("dl:") -> {
                    dl = clean.removePrefix("dl:").toIntOrNull() ?: dl
                    foundAny = true
                }
                clean.startsWith("pub:") -> {
                    pub = clean.removePrefix("pub:").toIntOrNull() ?: pub
                    foundAny = true
                }
                clean.startsWith("pg:") -> {
                    pg = clean.removePrefix("pg:").toIntOrNull() ?: pg
                    foundAny = true
                }
                clean.startsWith("qz:") -> {
                    qz = clean.removePrefix("qz:").toIntOrNull() ?: qz
                    foundAny = true
                }
                clean.startsWith("fc:") -> {
                    fc = clean.removePrefix("fc:").toIntOrNull() ?: fc
                    foundAny = true
                }
                clean.startsWith("sh:") -> {
                    sh = clean.removePrefix("sh:").toIntOrNull() ?: sh
                    foundAny = true
                }
                clean.startsWith("coris:") -> {
                    coris = (clean.removePrefix("coris:").toIntOrNull() ?: coris).coerceAtLeast(10)
                    foundAny = true
                }
            }
        }
        return if (foundAny) {
            CloudUserStatsSnapshot(
                totalXp = xp,
                currentLevel = lvl,
                activeStreakDays = strk,
                readingTimeMinutes = mins,
                documentsReadCount = rd,
                documentsDownloadedCount = dl,
                documentsPublishedCount = pub,
                pagesReadCount = pg,
                quizzesCompleted = qz,
                flashcardsMastered = fc,
                sharesCount = sh,
                corisBalance = coris
            )
        } else null
    }
}
