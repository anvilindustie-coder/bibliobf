package com.example.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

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

data class CloudReadingProgressRecord(
    val docId: String,
    val lastPageRead: Int,
    val totalPages: Int,
    val isCompleted: Boolean,
    val lastReadTimestamp: Long,
    val readingTimeSeconds: Int
)

/**
 * Persists and merges student XP, level, streak, quizzes, flashcards, reading minutes, Cauris,
 * favorites, per-document reading progress, and daily activity regularity
 * locally and across Firebase Firestore so nothing is ever lost on reconnect.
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

    // -------------------------------------------------------------
    // CLOUD SYNC THROTTLING & PENDING USER REGISTRATION QUEUE
    // -------------------------------------------------------------
    fun markPendingCloudUserSync(context: Context?, userId: String, pending: Boolean) {
        if (context == null || userId.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("${userId}_pending_cloud_sync", pending)
            .apply()
    }

    fun hasPendingCloudUserSync(context: Context?, userId: String): Boolean {
        if (context == null || userId.isBlank()) return false
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("${userId}_pending_cloud_sync", false)
    }

    fun getLastSyncedFingerprint(context: Context?, userId: String): String {
        if (context == null || userId.isBlank()) return ""
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("${userId}_last_sync_fp", "")
            .orEmpty()
    }

    fun getLastSyncedTimestamp(context: Context?, userId: String): Long {
        if (context == null || userId.isBlank()) return 0L
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong("${userId}_last_sync_ts", 0L)
    }

    fun recordCloudUserSynced(context: Context?, userId: String, fingerprint: String) {
        if (context == null || userId.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("${userId}_pending_cloud_sync", false)
            .putString("${userId}_last_sync_fp", fingerprint)
            .putLong("${userId}_last_sync_ts", System.currentTimeMillis())
            .apply()
    }

    // -------------------------------------------------------------
    // FAVORITES PERSISTENCE
    // -------------------------------------------------------------
    fun getFavoriteDocIds(context: Context?, userId: String): List<String> {
        if (context == null || userId.isBlank()) return emptyList()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("${userId}_favs", "").orEmpty()
        return raw.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    fun saveFavoriteDocIds(context: Context?, userId: String, docIds: List<String>) {
        if (context == null || userId.isBlank()) return
        val clean = docIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("${userId}_favs", clean.joinToString(","))
            .apply()
    }

    fun mergeFavoriteDocIds(context: Context?, userId: String, incoming: List<String>): List<String> {
        val current = getFavoriteDocIds(context, userId)
        val merged = (current + incoming).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        saveFavoriteDocIds(context, userId, merged)
        return merged
    }

    // -------------------------------------------------------------
    // PER-DOCUMENT READING PROGRESS PERSISTENCE
    // -------------------------------------------------------------
    fun getReadingProgressList(context: Context?, userId: String): List<CloudReadingProgressRecord> {
        if (context == null || userId.isBlank()) return emptyList()
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("${userId}_rprog", "")
            .orEmpty()
        return parseReadingProgressJson(raw)
    }

    fun saveReadingProgressList(context: Context?, userId: String, records: List<CloudReadingProgressRecord>) {
        if (context == null || userId.isBlank()) return
        val bounded = records
            .filter { it.docId.isNotBlank() && !it.docId.startsWith("app_study_session_") }
            .sortedByDescending { it.lastReadTimestamp }
            .take(60)
        val encoded = serializeReadingProgressJson(bounded)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("${userId}_rprog", encoded)
            .apply()
    }

    fun mergeReadingProgressList(
        context: Context?,
        userId: String,
        incoming: List<CloudReadingProgressRecord>
    ): List<CloudReadingProgressRecord> {
        val mergedMap = linkedMapOf<String, CloudReadingProgressRecord>()
        (getReadingProgressList(context, userId) + incoming).forEach { rec ->
            if (rec.docId.isBlank() || rec.docId.startsWith("app_study_session_")) return@forEach
            val prev = mergedMap[rec.docId]
            mergedMap[rec.docId] = if (prev == null) {
                rec
            } else {
                CloudReadingProgressRecord(
                    docId = rec.docId,
                    lastPageRead = maxOf(prev.lastPageRead, rec.lastPageRead),
                    totalPages = maxOf(prev.totalPages, rec.totalPages).coerceAtLeast(1),
                    isCompleted = prev.isCompleted || rec.isCompleted,
                    lastReadTimestamp = maxOf(prev.lastReadTimestamp, rec.lastReadTimestamp),
                    readingTimeSeconds = maxOf(prev.readingTimeSeconds, rec.readingTimeSeconds)
                )
            }
        }
        val merged = mergedMap.values.sortedByDescending { it.lastReadTimestamp }.take(60)
        saveReadingProgressList(context, userId, merged)
        return merged
    }

    // -------------------------------------------------------------
    // DAILY ACTIVITY PERSISTENCE (FOR REGULARITY % & STREAKS)
    // -------------------------------------------------------------
    fun getDailyActivityMap(context: Context?, userId: String): Map<String, Int> {
        if (context == null || userId.isBlank()) return emptyMap()
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("${userId}_dact", "")
            .orEmpty()
        return parseDailyActivityToken(raw)
    }

    fun saveDailyActivityMap(context: Context?, userId: String, activity: Map<String, Int>) {
        if (context == null || userId.isBlank()) return
        val recent = activity.entries
            .filter { it.key.isNotBlank() && it.value > 0 }
            .sortedByDescending { it.key }
            .take(45)
        val encoded = recent.joinToString(",") { "${it.key}=${it.value}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("${userId}_dact", encoded)
            .apply()
    }

    fun mergeDailyActivityMap(context: Context?, userId: String, incoming: Map<String, Int>): Map<String, Int> {
        val current = getDailyActivityMap(context, userId).toMutableMap()
        incoming.forEach { (day, mins) ->
            if (day.isNotBlank() && mins > 0) {
                current[day] = maxOf(current[day] ?: 0, mins)
            }
        }
        saveDailyActivityMap(context, userId, current)
        return current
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

    fun serializeReadingProgressJson(records: List<CloudReadingProgressRecord>): String {
        if (records.isEmpty()) return ""
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(JSONObject().apply {
                put("d", rec.docId)
                put("p", rec.lastPageRead)
                put("t", rec.totalPages)
                put("c", rec.isCompleted)
                put("ts", rec.lastReadTimestamp)
                put("s", rec.readingTimeSeconds)
            })
        }
        return arr.toString()
    }

    fun parseReadingProgressJson(raw: String): List<CloudReadingProgressRecord> {
        if (raw.isBlank() || !raw.startsWith("[")) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<CloudReadingProgressRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val docId = obj.optString("d", "").trim()
                if (docId.isBlank()) continue
                result.add(
                    CloudReadingProgressRecord(
                        docId = docId,
                        lastPageRead = obj.optInt("p", 1).coerceAtLeast(1),
                        totalPages = obj.optInt("t", 1).coerceAtLeast(1),
                        isCompleted = obj.optBoolean("c", false),
                        lastReadTimestamp = obj.optLong("ts", System.currentTimeMillis()),
                        readingTimeSeconds = obj.optInt("s", 0).coerceAtLeast(0)
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeReadingProgressToken(records: List<CloudReadingProgressRecord>): String {
        val json = serializeReadingProgressJson(records)
        if (json.isBlank()) return ""
        val b64 = android.util.Base64.encodeToString(json.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        return "rprog:$b64"
    }

    fun parseReadingProgressFromNotes(notes: String): List<CloudReadingProgressRecord> {
        val token = notes.split("|").firstOrNull { it.trim().startsWith("rprog:") }?.trim() ?: return emptyList()
        val b64 = token.removePrefix("rprog:").trim()
        if (b64.isBlank()) return emptyList()
        return try {
            val json = String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
            parseReadingProgressJson(json)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeDailyActivityToken(activity: Map<String, Int>): String {
        val recent = activity.entries
            .filter { it.key.isNotBlank() && it.value > 0 }
            .sortedByDescending { it.key }
            .take(30)
        if (recent.isEmpty()) return ""
        return "dact:" + recent.joinToString(",") { "${it.key}=${it.value}" }
    }

    fun parseDailyActivityToken(raw: String): Map<String, Int> {
        if (raw.isBlank()) return emptyMap()
        val clean = raw.removePrefix("dact:").trim()
        val result = linkedMapOf<String, Int>()
        clean.split(",").forEach { pair ->
            val kv = pair.split("=")
            if (kv.size == 2) {
                val day = kv[0].trim()
                val mins = kv[1].trim().toIntOrNull() ?: 0
                if (day.isNotBlank() && mins > 0) {
                    result[day] = mins
                }
            }
        }
        return result
    }

    fun parseDailyActivityFromNotes(notes: String): Map<String, Int> {
        val token = notes.split("|").firstOrNull { it.trim().startsWith("dact:") }?.trim() ?: return emptyMap()
        return parseDailyActivityToken(token)
    }
}
