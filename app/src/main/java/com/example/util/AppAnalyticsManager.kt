package com.example.util

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.AdminUserSummary
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Collecte 100% réelle des métriques applicatives côté élève (silencieuse) :
 * - Ouvertures quotidiennes de l'application (`dailyOpens`)
 * - Consultations quotidiennes de documents (`dailyConsultations`)
 * - Activité réelle par ville (`cityStats`)
 * - Calcul de rétention réelle J+1 / J+3 / J+7 / J+14 / J+30 et actifs 7j
 *
 * Synchronisé par deltas incrémentaux vers `bibliobf_meta/app_analytics`.
 */
object AppAnalyticsManager {

    private const val TAG = "AppAnalyticsMgr"
    private const val PREFS_NAME = "bibliobf_app_analytics"
    private const val KEY_LOCAL_SNAPSHOT = "local_analytics_json"
    private const val KEY_UNSYNCED_DELTAS = "unsynced_analytics_json"
    private const val KEY_CLOUD_SNAPSHOT = "cloud_analytics_json"
    private const val KEY_HAS_RECORDED_NEW_OPEN = "has_recorded_new_open_v1"

    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOC_APP_ANALYTICS = "app_analytics"
    private const val DEFAULT_FIRESTORE_DB_ID = "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"

    private const val OPEN_SESSION_COOLDOWN_MS = 15L * 60L * 1000L // 15 minutes
    private const val CONSULTATION_DEDUP_MS = 3L * 60L * 1000L // 3 minutes par document
    private const val SEARCH_DEDUP_MS = 10L * 60L * 1000L // 10 minutes par requête
    private const val CLOUD_SYNC_COOLDOWN_MS = 25L * 1000L
    private const val MAX_RETAINED_DAYS = 35
    private const val MAX_RETAINED_CITIES = 60
    private const val MAX_RETAINED_QUERIES = 40
    private const val MAX_RETAINED_DOC_READS = 50
    private const val MAX_RETAINED_USER_ACTIVITY = 120

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val stateLock = Any()

    @Volatile
    private var lastOpenRecordedAtMs: Long = 0L

    @Volatile
    private var lastCloudSyncAtMs: Long = 0L

    private val recentDocConsultationsMs = ConcurrentHashMap<String, Long>()
    private val recentSearchQueriesMs = ConcurrentHashMap<String, Long>()

    private val httpClient: OkHttpClient by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    data class CityCounter(
        val opens: Long = 0L,
        val consultations: Long = 0L
    )

    data class SearchQueryStat(
        val query: String,
        val count: Long = 0L,
        val zeroResultCount: Long = 0L
    )

    data class UserActivityRecord(
        val userId: String,
        val displayName: String = "",
        val gradeLevel: String = "",
        val city: String = "",
        val schoolName: String = "",
        val firstOpenAt: Long = 0L,
        val lastOpenAt: Long = 0L,
        val openCount: Long = 0L,
        val lastConsultAt: Long = 0L,
        val consultCount: Long = 0L,
        val newOpenDayKey: String = "",
        val lastOpenDayKey: String = "",
        val lastConsultDayKey: String = ""
    )

    data class AnalyticsSnapshot(
        val totalOpens: Long = 0L,
        val totalNewOpens: Long = 0L,
        val totalConsultations: Long = 0L,
        val dailyOpens: Map<String, Long> = emptyMap(),
        val dailyNewOpens: Map<String, Long> = emptyMap(),
        val dailyConsultations: Map<String, Long> = emptyMap(),
        val cityStats: Map<String, CityCounter> = emptyMap(),
        val searchQueries: Map<String, SearchQueryStat> = emptyMap(),
        val docReads: Map<String, Long> = emptyMap(),
        val userActivity: Map<String, UserActivityRecord> = emptyMap(),
        val updatedAt: Long = 0L,
        val isCloudMerged: Boolean = false
    )

    data class DailyPoint(
        val dayKey: String,
        val shortLabel: String,
        val count: Long
    )

    data class RetentionStep(
        val label: String,
        val percent: Float,
        val retainedCount: Int,
        val eligibleCount: Int
    )

    data class RetentionReport(
        val day1Percent: Float = 0f,
        val day7Percent: Float = 0f,
        val weeklyActivePercent: Float = 0f,
        val retainedD1Count: Int = 0,
        val eligibleD1Count: Int = 0,
        val retainedD7Count: Int = 0,
        val eligibleD7Count: Int = 0,
        val active7dCount: Int = 0,
        val totalUsers: Int = 0,
        val curve: List<RetentionStep> = emptyList()
    )

    data class CityActivityItem(
        val cityName: String,
        val studentsCount: Int,
        val opensCount: Long,
        val consultationsCount: Long,
        val readingTimeSeconds: Long
    ) {
        val totalEngagementScore: Long
            get() = opensCount + consultationsCount * 2L + studentsCount * 3L
    }

    data class AdminAnalyticsReport(
        val totalOpens: Long,
        val totalNewOpens: Long,
        val totalConsultations: Long,
        val opensToday: Long,
        val newOpensToday: Long,
        val consultationsToday: Long,
        val opens14Days: List<DailyPoint>,
        val newOpens14Days: List<DailyPoint>,
        val consultations14Days: List<DailyPoint>,
        val retention: RetentionReport,
        val cityLeaderboard: List<CityActivityItem>,
        val topSearchQueries: List<SearchQueryStat>,
        val docReadsOverlay: Map<String, Long>,
        val userActivityMap: Map<String, UserActivityRecord> = emptyMap(),
        val updatedAt: Long,
        val isCloudSynced: Boolean
    )

    internal fun formatDayKey(millis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(millis))
    }

    internal fun parseDayKeyToEpochDay(dayKey: String): Long? {
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = fmt.parse(dayKey.trim()) ?: return@runCatching null
            parsed.time / 86_400_000L
        }.getOrNull()
    }

    internal fun normalizeCityName(rawCity: String?): String {
        val clean = rawCity?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        if (clean.isBlank()) return "Non renseignée"
        val lower = clean.lowercase(Locale.FRENCH)
        return when {
            lower == "ouaga" || lower.contains("ouagadougou") -> "Ouagadougou"
            lower == "bobo" || lower.contains("bobo-dioulasso") || lower.contains("bobo dioulasso") -> "Bobo-Dioulasso"
            lower.contains("koudougou") -> "Koudougou"
            lower.contains("ouahigouya") -> "Ouahigouya"
            lower.contains("banfora") -> "Banfora"
            lower.contains("kaya") -> "Kaya"
            lower.contains("tenkodogo") -> "Tenkodogo"
            lower.contains("fada") -> "Fada N'Gourma"
            lower.contains("dédougou") || lower.contains("dedougou") -> "Dédougou"
            lower.contains("koupéla") || lower.contains("koupela") -> "Koupéla"
            lower.contains("manga") -> "Manga"
            lower.contains("ziniaré") || lower.contains("ziniare") -> "Ziniaré"
            lower.contains("dori") -> "Dori"
            lower.contains("gaoua") -> "Gaoua"
            lower.contains("pouytenga") -> "Pouytenga"
            lower.contains("houndé") || lower.contains("hounde") -> "Houndé"
            else -> clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString() }.take(40)
        }
    }

    fun recordAppOpen(
        context: Context?,
        userId: String? = null,
        city: String? = null,
        displayName: String? = null,
        gradeLevel: String? = null,
        schoolName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appCtx = context?.applicationContext ?: context ?: return
        val hasProfileDetails = !userId.isNullOrBlank()
        if (lastOpenRecordedAtMs > 0L && (nowMillis - lastOpenRecordedAtMs) < OPEN_SESSION_COOLDOWN_MS) {
            // If we just got a real signed-in user within cooldown, still attach their profile timestamp once without inflating totals
            if (!hasProfileDetails) return
            val existingRecord = getCurrentSnapshot(appCtx).userActivity[userId!!.trim()]
            if (existingRecord != null && existingRecord.lastOpenAt > 0L && (nowMillis - existingRecord.lastOpenAt) < OPEN_SESSION_COOLDOWN_MS) {
                return
            }
            val dayKey = formatDayKey(nowMillis)
            val normalizedCity = normalizeCityName(city)
            synchronized(stateLock) {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val local = parseSnapshotJson(prefs.getString(KEY_LOCAL_SNAPSHOT, "").orEmpty(), false)
                val unsynced = parseSnapshotJson(prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty(), false)
                val nextLocal = incrementSnapshot(
                    base = local,
                    dayKey = dayKey,
                    city = normalizedCity,
                    openDelta = 0L,
                    newOpenDelta = 0L,
                    consultDelta = 0L,
                    docId = null,
                    nowMillis = nowMillis,
                    userId = userId,
                    displayName = displayName,
                    gradeLevel = gradeLevel,
                    schoolName = schoolName,
                    touchOpenUser = true
                )
                val nextUnsynced = incrementSnapshot(
                    base = unsynced,
                    dayKey = dayKey,
                    city = normalizedCity,
                    openDelta = 0L,
                    newOpenDelta = 0L,
                    consultDelta = 0L,
                    docId = null,
                    nowMillis = nowMillis,
                    userId = userId,
                    displayName = displayName,
                    gradeLevel = gradeLevel,
                    schoolName = schoolName,
                    touchOpenUser = true
                )
                prefs.edit()
                    .putString(KEY_LOCAL_SNAPSHOT, serializeSnapshot(nextLocal).toString())
                    .putString(KEY_UNSYNCED_DELTAS, serializeSnapshot(nextUnsynced).toString())
                    .apply()
            }
            scheduleBackgroundSync(appCtx, nowMillis)
            return
        }
        lastOpenRecordedAtMs = nowMillis
        val dayKey = formatDayKey(nowMillis)
        val normalizedCity = normalizeCityName(city)

        synchronized(stateLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val isNewOpen = !prefs.getBoolean(KEY_HAS_RECORDED_NEW_OPEN, false)
            val newOpenDelta = if (isNewOpen) 1L else 0L
            val local = parseSnapshotJson(prefs.getString(KEY_LOCAL_SNAPSHOT, "").orEmpty(), false)
            val unsynced = parseSnapshotJson(prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty(), false)

            val nextLocal = incrementSnapshot(
                base = local,
                dayKey = dayKey,
                city = normalizedCity,
                openDelta = 1L,
                newOpenDelta = newOpenDelta,
                consultDelta = 0L,
                docId = null,
                nowMillis = nowMillis,
                userId = userId,
                displayName = displayName,
                gradeLevel = gradeLevel,
                schoolName = schoolName,
                touchOpenUser = true,
                isNewOpenUser = isNewOpen
            )
            val nextUnsynced = incrementSnapshot(
                base = unsynced,
                dayKey = dayKey,
                city = normalizedCity,
                openDelta = 1L,
                newOpenDelta = newOpenDelta,
                consultDelta = 0L,
                docId = null,
                nowMillis = nowMillis,
                userId = userId,
                displayName = displayName,
                gradeLevel = gradeLevel,
                schoolName = schoolName,
                touchOpenUser = true,
                isNewOpenUser = isNewOpen
            )

            prefs.edit()
                .putBoolean(KEY_HAS_RECORDED_NEW_OPEN, true)
                .putString(KEY_LOCAL_SNAPSHOT, serializeSnapshot(nextLocal).toString())
                .putString(KEY_UNSYNCED_DELTAS, serializeSnapshot(nextUnsynced).toString())
                .apply()
        }

        scheduleBackgroundSync(appCtx, nowMillis)
    }

    fun recordDocumentConsultation(
        context: Context?,
        userId: String?,
        city: String?,
        docId: String,
        displayName: String? = null,
        gradeLevel: String? = null,
        schoolName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appCtx = context?.applicationContext ?: context ?: return
        val cleanDocId = docId.trim().take(120)
        if (cleanDocId.isBlank()) return
        val dedupKey = "${userId.orEmpty()}_$cleanDocId"
        val lastAt = recentDocConsultationsMs[dedupKey] ?: 0L
        if (lastAt > 0L && (nowMillis - lastAt) < CONSULTATION_DEDUP_MS) {
            return
        }
        recentDocConsultationsMs[dedupKey] = nowMillis

        val dayKey = formatDayKey(nowMillis)
        val normalizedCity = normalizeCityName(city)

        synchronized(stateLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val local = parseSnapshotJson(prefs.getString(KEY_LOCAL_SNAPSHOT, "").orEmpty(), false)
            val unsynced = parseSnapshotJson(prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty(), false)

            val nextLocal = incrementSnapshot(
                base = local,
                dayKey = dayKey,
                city = normalizedCity,
                openDelta = 0L,
                newOpenDelta = 0L,
                consultDelta = 1L,
                docId = cleanDocId,
                nowMillis = nowMillis,
                userId = userId,
                displayName = displayName,
                gradeLevel = gradeLevel,
                schoolName = schoolName,
                touchConsultUser = true
            )
            val nextUnsynced = incrementSnapshot(
                base = unsynced,
                dayKey = dayKey,
                city = normalizedCity,
                openDelta = 0L,
                newOpenDelta = 0L,
                consultDelta = 1L,
                docId = cleanDocId,
                nowMillis = nowMillis,
                userId = userId,
                displayName = displayName,
                gradeLevel = gradeLevel,
                schoolName = schoolName,
                touchConsultUser = true
            )

            prefs.edit()
                .putString(KEY_LOCAL_SNAPSHOT, serializeSnapshot(nextLocal).toString())
                .putString(KEY_UNSYNCED_DELTAS, serializeSnapshot(nextUnsynced).toString())
                .apply()
        }

        scheduleBackgroundSync(appCtx, nowMillis)
    }

    fun recordSearchQuery(
        context: Context?,
        rawQuery: String,
        resultsCount: Int,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appCtx = context?.applicationContext ?: context ?: return
        val cleaned = rawQuery.trim().replace(Regex("\\s+"), " ").take(64)
        if (cleaned.length < 3) return
        val normKey = java.text.Normalizer.normalize(cleaned.lowercase(Locale.FRENCH), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (normKey.length < 3) return

        val lastAt = recentSearchQueriesMs[normKey] ?: 0L
        if (lastAt > 0L && (nowMillis - lastAt) < SEARCH_DEDUP_MS) {
            return
        }
        recentSearchQueriesMs[normKey] = nowMillis
        val zeroDelta = if (resultsCount <= 0) 1L else 0L

        synchronized(stateLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val local = parseSnapshotJson(prefs.getString(KEY_LOCAL_SNAPSHOT, "").orEmpty(), false)
            val unsynced = parseSnapshotJson(prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty(), false)

            val nextLocal = incrementSearchSnapshot(local, normKey, cleaned, zeroDelta, nowMillis)
            val nextUnsynced = incrementSearchSnapshot(unsynced, normKey, cleaned, zeroDelta, nowMillis)

            prefs.edit()
                .putString(KEY_LOCAL_SNAPSHOT, serializeSnapshot(nextLocal).toString())
                .putString(KEY_UNSYNCED_DELTAS, serializeSnapshot(nextUnsynced).toString())
                .apply()
        }

        scheduleBackgroundSync(appCtx, nowMillis)
    }

    private fun scheduleBackgroundSync(context: Context, nowMillis: Long) {
        if (nowMillis - lastCloudSyncAtMs >= CLOUD_SYNC_COOLDOWN_MS) {
            lastCloudSyncAtMs = nowMillis
            backgroundScope.launch {
                runCatching { syncCloudAnalyticsInternal(context) }
            }
        }
    }

    fun getCurrentSnapshot(context: Context?): AnalyticsSnapshot {
        val appCtx = context?.applicationContext ?: context ?: return AnalyticsSnapshot()
        synchronized(stateLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cloudRaw = prefs.getString(KEY_CLOUD_SNAPSHOT, "").orEmpty()
            val localRaw = prefs.getString(KEY_LOCAL_SNAPSHOT, "").orEmpty()
            val unsyncedRaw = prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty()
            return if (cloudRaw.isNotBlank()) {
                val cloud = parseSnapshotJson(cloudRaw, isCloudMerged = true)
                val unsynced = parseSnapshotJson(unsyncedRaw, isCloudMerged = false)
                mergeSnapshots(cloud, unsynced).copy(isCloudMerged = true)
            } else {
                parseSnapshotJson(localRaw, isCloudMerged = false)
            }
        }
    }

    suspend fun refreshCloudAnalytics(context: Context?): AnalyticsSnapshot = withContext(Dispatchers.IO) {
        val appCtx = context?.applicationContext ?: context ?: return@withContext AnalyticsSnapshot()
        syncCloudAnalyticsInternal(appCtx)
        getCurrentSnapshot(appCtx)
    }

    private fun hasPendingDeltas(snapshot: AnalyticsSnapshot): Boolean {
        return snapshot.totalOpens > 0L ||
            snapshot.totalNewOpens > 0L ||
            snapshot.totalConsultations > 0L ||
            snapshot.searchQueries.isNotEmpty() ||
            snapshot.docReads.isNotEmpty() ||
            snapshot.userActivity.isNotEmpty()
    }

    private suspend fun syncCloudAnalyticsInternal(context: Context) {
        syncMutex.withLock {
            if (!NetworkHelper.isOnline(context)) return

            // 1. Primary: Cloudflare D1 /meta/app_analytics (zero Firestore quota)
            val d1Meta = runCatching {
                com.example.data.remote.CloudflareD1AuthClient.fetchAppMeta(DOC_APP_ANALYTICS, forceIgnoreEtag = true)
            }.getOrNull()
            val d1Snapshot = d1Meta?.let { meta ->
                runCatching {
                    val d = meta.data
                    AnalyticsSnapshot(
                        totalOpens = d.optLong("totalOpens", 0L),
                        totalNewOpens = d.optLong("totalNewOpens", 0L),
                        totalConsultations = d.optLong("totalConsultations", 0L),
                        dailyOpens = parseLongMapJson(d.optString("dailyOpensJson", "{}")),
                        dailyNewOpens = parseLongMapJson(d.optString("dailyNewOpensJson", "{}")),
                        dailyConsultations = parseLongMapJson(d.optString("dailyConsultationsJson", "{}")),
                        cityStats = parseCityMapJson(d.optString("cityStatsJson", "{}")),
                        searchQueries = parseSearchQueriesJson(d.optString("searchQueriesJson", "{}")),
                        docReads = parseLongMapJson(d.optString("docReadsJson", "{}")),
                        userActivity = parseUserActivityJson(d.optString("userActivityJson", "{}")),
                        updatedAt = d.optLong("updatedAt", meta.updatedAt),
                        isCloudMerged = true
                    )
                }.getOrNull()
            }

            val fsCfg = if (d1Snapshot == null) resolveFirestoreRestConfig(context) else null
            val endpoint = fsCfg?.let { (projectId, apiKey, dbId) ->
                "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_APP_ANALYTICS?key=$apiKey"
            }

            val cloudSnapshot = d1Snapshot ?: endpoint?.let { ep ->
                runCatching {
                    val req = Request.Builder()
                        .url(ep)
                        .get()
                        .header("Accept", "application/json")
                        .header("Cache-Control", "no-cache")
                        .build()
                    val raw = httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    } ?: return@runCatching null
                    val fields = JSONObject(raw).optJSONObject("fields") ?: return@runCatching null
                    val totalOpens = fields.optJSONObject("totalOpens")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val totalNewOpens = fields.optJSONObject("totalNewOpens")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val totalConsults = fields.optJSONObject("totalConsultations")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val updatedAt = fields.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val dailyOpensJson = fields.optJSONObject("dailyOpensJson")?.optString("stringValue").orEmpty()
                    val dailyNewOpensJson = fields.optJSONObject("dailyNewOpensJson")?.optString("stringValue").orEmpty()
                    val dailyConsultsJson = fields.optJSONObject("dailyConsultationsJson")?.optString("stringValue").orEmpty()
                    val cityStatsJson = fields.optJSONObject("cityStatsJson")?.optString("stringValue").orEmpty()
                    val searchQueriesJson = fields.optJSONObject("searchQueriesJson")?.optString("stringValue").orEmpty()
                    val docReadsJson = fields.optJSONObject("docReadsJson")?.optString("stringValue").orEmpty()
                    val userActivityJson = fields.optJSONObject("userActivityJson")?.optString("stringValue").orEmpty()
                    AnalyticsSnapshot(
                        totalOpens = totalOpens,
                        totalNewOpens = totalNewOpens,
                        totalConsultations = totalConsults,
                        dailyOpens = parseLongMapJson(dailyOpensJson),
                        dailyNewOpens = parseLongMapJson(dailyNewOpensJson),
                        dailyConsultations = parseLongMapJson(dailyConsultsJson),
                        cityStats = parseCityMapJson(cityStatsJson),
                        searchQueries = parseSearchQueriesJson(searchQueriesJson),
                        docReads = parseLongMapJson(docReadsJson),
                        userActivity = parseUserActivityJson(userActivityJson),
                        updatedAt = updatedAt,
                        isCloudMerged = true
                    )
                }.getOrNull()
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val unsyncedToPush: AnalyticsSnapshot
            val mergedForCloud: AnalyticsSnapshot
            synchronized(stateLock) {
                unsyncedToPush = parseSnapshotJson(prefs.getString(KEY_UNSYNCED_DELTAS, "").orEmpty(), false)
                val base = cloudSnapshot ?: parseSnapshotJson(prefs.getString(KEY_CLOUD_SNAPSHOT, "").orEmpty(), true)
                mergedForCloud = if (hasPendingDeltas(unsyncedToPush)) {
                    mergeSnapshots(base, unsyncedToPush).copy(isCloudMerged = true)
                } else {
                    base.copy(isCloudMerged = true)
                }
                prefs.edit().putString(KEY_CLOUD_SNAPSHOT, serializeSnapshot(mergedForCloud).toString()).apply()
            }

            if (!hasPendingDeltas(unsyncedToPush)) {
                return
            }

            val trimmed = pruneSnapshot(mergedForCloud)
            val now = System.currentTimeMillis()
            val dailyOpensStr = serializeLongMap(trimmed.dailyOpens).toString().take(24_000)
            val dailyNewOpensStr = serializeLongMap(trimmed.dailyNewOpens).toString().take(24_000)
            val dailyConsultsStr = serializeLongMap(trimmed.dailyConsultations).toString().take(24_000)
            val cityStatsStr = serializeCityMap(trimmed.cityStats).toString().take(24_000)
            val searchQueriesStr = serializeSearchQueries(trimmed.searchQueries).toString().take(24_000)
            val docReadsStr = serializeLongMap(trimmed.docReads).toString().take(24_000)
            val userActivityStr = serializeUserActivity(trimmed.userActivity).toString()

            // Primary write: Cloudflare D1
            val d1Data = JSONObject()
                .put("totalOpens", trimmed.totalOpens)
                .put("totalNewOpens", trimmed.totalNewOpens)
                .put("totalConsultations", trimmed.totalConsultations)
                .put("dailyOpensJson", dailyOpensStr)
                .put("dailyNewOpensJson", dailyNewOpensStr)
                .put("dailyConsultationsJson", dailyConsultsStr)
                .put("cityStatsJson", cityStatsStr)
                .put("searchQueriesJson", searchQueriesStr)
                .put("docReadsJson", docReadsStr)
                .put("userActivityJson", userActivityStr)
                .put("updatedAt", now)
            var pushed = runCatching {
                com.example.data.remote.CloudflareD1AuthClient
                    .publishAppMeta(DOC_APP_ANALYTICS, d1Data, includeAdminKey = false)
                    .isSuccess
            }.getOrDefault(false)

            // Fallback write: Firestore REST / SDK (only if D1 unavailable)
            if (!pushed) {
                val cfg = fsCfg ?: resolveFirestoreRestConfig(context)
                if (cfg != null) {
                    val (projectId, apiKey, dbId) = cfg
                    val fallbackEp = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_APP_ANALYTICS?key=$apiKey"
                    val restFields = JSONObject()
                        .put("totalOpens", JSONObject().put("integerValue", trimmed.totalOpens.toString()))
                        .put("totalNewOpens", JSONObject().put("integerValue", trimmed.totalNewOpens.toString()))
                        .put("totalConsultations", JSONObject().put("integerValue", trimmed.totalConsultations.toString()))
                        .put("dailyOpensJson", JSONObject().put("stringValue", dailyOpensStr))
                        .put("dailyNewOpensJson", JSONObject().put("stringValue", dailyNewOpensStr))
                        .put("dailyConsultationsJson", JSONObject().put("stringValue", dailyConsultsStr))
                        .put("cityStatsJson", JSONObject().put("stringValue", cityStatsStr))
                        .put("searchQueriesJson", JSONObject().put("stringValue", searchQueriesStr))
                        .put("docReadsJson", JSONObject().put("stringValue", docReadsStr))
                        .put("userActivityJson", JSONObject().put("stringValue", userActivityStr))
                        .put("updatedAt", JSONObject().put("integerValue", now.toString()))
                    val body = JSONObject().put("fields", restFields).toString()

                    pushed = runCatching {
                        val req = Request.Builder()
                            .url(fallbackEp)
                            .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                            .build()
                        httpClient.newCall(req).execute().use { it.isSuccessful }
                    }.getOrDefault(false)

                    if (!pushed) {
                        pushed = runCatching {
                            val db = FirebaseFirestore.getInstance(dbId)
                            withTimeoutOrNull(5_000L) {
                                db.collection(COLLECTION_META).document(DOC_APP_ANALYTICS)
                                    .set(
                                        mapOf(
                                            "totalOpens" to trimmed.totalOpens,
                                            "totalNewOpens" to trimmed.totalNewOpens,
                                            "totalConsultations" to trimmed.totalConsultations,
                                            "dailyOpensJson" to dailyOpensStr,
                                            "dailyNewOpensJson" to dailyNewOpensStr,
                                            "dailyConsultationsJson" to dailyConsultsStr,
                                            "cityStatsJson" to cityStatsStr,
                                            "searchQueriesJson" to searchQueriesStr,
                                            "docReadsJson" to docReadsStr,
                                            "userActivityJson" to userActivityStr,
                                            "updatedAt" to now
                                        ),
                                        SetOptions.merge()
                                    ).await()
                                true
                            } == true
                        }.getOrDefault(false)
                    }
                }
            }

            if (pushed) {
                synchronized(stateLock) {
                    prefs.edit()
                        .remove(KEY_UNSYNCED_DELTAS)
                        .putString(KEY_CLOUD_SNAPSHOT, serializeSnapshot(trimmed.copy(updatedAt = now, isCloudMerged = true)).toString())
                        .apply()
                }
            }
        }
    }

    internal fun incrementSnapshot(
        base: AnalyticsSnapshot,
        dayKey: String,
        city: String,
        openDelta: Long,
        newOpenDelta: Long = 0L,
        consultDelta: Long,
        docId: String? = null,
        nowMillis: Long,
        userId: String? = null,
        displayName: String? = null,
        gradeLevel: String? = null,
        schoolName: String? = null,
        touchOpenUser: Boolean = false,
        isNewOpenUser: Boolean = false,
        touchConsultUser: Boolean = false
    ): AnalyticsSnapshot {
        val nextOpens = base.dailyOpens.toMutableMap()
        if (openDelta != 0L) {
            nextOpens[dayKey] = (nextOpens[dayKey] ?: 0L) + openDelta
        }
        val nextNewOpens = base.dailyNewOpens.toMutableMap()
        if (newOpenDelta != 0L) {
            nextNewOpens[dayKey] = (nextNewOpens[dayKey] ?: 0L) + newOpenDelta
        }
        val nextConsults = base.dailyConsultations.toMutableMap()
        if (consultDelta != 0L) {
            nextConsults[dayKey] = (nextConsults[dayKey] ?: 0L) + consultDelta
        }
        val nextCities = base.cityStats.toMutableMap()
        if (openDelta != 0L || consultDelta != 0L) {
            val prevCity = nextCities[city] ?: CityCounter()
            nextCities[city] = CityCounter(
                opens = prevCity.opens + openDelta,
                consultations = prevCity.consultations + consultDelta
            )
        }
        val nextDocReads = base.docReads.toMutableMap()
        if (!docId.isNullOrBlank() && consultDelta > 0L) {
            nextDocReads[docId] = (nextDocReads[docId] ?: 0L) + consultDelta
        }
        val nextUserActivity = base.userActivity.toMutableMap()
        val cleanUid = userId?.trim().orEmpty()
        if (cleanUid.isNotBlank() && (touchOpenUser || touchConsultUser)) {
            val prev = nextUserActivity[cleanUid] ?: UserActivityRecord(userId = cleanUid)
            val safeName = displayName?.trim()?.take(48).orEmpty().ifBlank { prev.displayName }
            val safeGrade = gradeLevel?.trim()?.take(24).orEmpty().ifBlank { prev.gradeLevel }
            val safeCity = city.takeIf { it.isNotBlank() && it != "Non renseignée" } ?: prev.city
            val safeSchool = schoolName?.trim()?.take(60).orEmpty().ifBlank { prev.schoolName }
            val updated = prev.copy(
                displayName = safeName,
                gradeLevel = safeGrade,
                city = safeCity,
                schoolName = safeSchool,
                firstOpenAt = when {
                    prev.firstOpenAt > 0L -> minOf(prev.firstOpenAt, nowMillis)
                    touchOpenUser || touchConsultUser -> nowMillis
                    else -> 0L
                },
                lastOpenAt = if (touchOpenUser) maxOf(prev.lastOpenAt, nowMillis) else prev.lastOpenAt,
                openCount = if (touchOpenUser && openDelta > 0L) prev.openCount + openDelta else if (touchOpenUser && prev.openCount == 0L) 1L else prev.openCount,
                lastConsultAt = if (touchConsultUser) maxOf(prev.lastConsultAt, nowMillis) else prev.lastConsultAt,
                consultCount = if (touchConsultUser) prev.consultCount + consultDelta.coerceAtLeast(1L) else prev.consultCount,
                newOpenDayKey = when {
                    prev.newOpenDayKey.isNotBlank() -> prev.newOpenDayKey
                    isNewOpenUser || touchOpenUser -> dayKey
                    else -> ""
                },
                lastOpenDayKey = if (touchOpenUser) dayKey else prev.lastOpenDayKey,
                lastConsultDayKey = if (touchConsultUser) dayKey else prev.lastConsultDayKey
            )
            nextUserActivity[cleanUid] = updated
        }
        return pruneSnapshot(
            base.copy(
                totalOpens = base.totalOpens + openDelta,
                totalNewOpens = base.totalNewOpens + newOpenDelta,
                totalConsultations = base.totalConsultations + consultDelta,
                dailyOpens = nextOpens,
                dailyNewOpens = nextNewOpens,
                dailyConsultations = nextConsults,
                cityStats = nextCities,
                docReads = nextDocReads,
                userActivity = nextUserActivity,
                updatedAt = nowMillis
            )
        )
    }

    internal fun incrementSearchSnapshot(
        base: AnalyticsSnapshot,
        normKey: String,
        displayQuery: String,
        zeroResultDelta: Long,
        nowMillis: Long
    ): AnalyticsSnapshot {
        val nextQueries = base.searchQueries.toMutableMap()
        val prev = nextQueries[normKey]
        nextQueries[normKey] = SearchQueryStat(
            query = prev?.query?.takeIf { it.isNotBlank() } ?: displayQuery,
            count = (prev?.count ?: 0L) + 1L,
            zeroResultCount = (prev?.zeroResultCount ?: 0L) + zeroResultDelta
        )
        return pruneSnapshot(
            base.copy(
                searchQueries = nextQueries,
                updatedAt = nowMillis
            )
        )
    }

    internal fun mergeSnapshots(base: AnalyticsSnapshot, delta: AnalyticsSnapshot): AnalyticsSnapshot {
        val mergedOpens = base.dailyOpens.toMutableMap()
        delta.dailyOpens.forEach { (k, v) -> mergedOpens[k] = (mergedOpens[k] ?: 0L) + v }

        val mergedNewOpens = base.dailyNewOpens.toMutableMap()
        delta.dailyNewOpens.forEach { (k, v) -> mergedNewOpens[k] = (mergedNewOpens[k] ?: 0L) + v }

        val mergedConsults = base.dailyConsultations.toMutableMap()
        delta.dailyConsultations.forEach { (k, v) -> mergedConsults[k] = (mergedConsults[k] ?: 0L) + v }

        val mergedCities = base.cityStats.toMutableMap()
        delta.cityStats.forEach { (k, v) ->
            val prev = mergedCities[k] ?: CityCounter()
            mergedCities[k] = CityCounter(prev.opens + v.opens, prev.consultations + v.consultations)
        }

        val mergedQueries = base.searchQueries.toMutableMap()
        delta.searchQueries.forEach { (k, v) ->
            val prev = mergedQueries[k]
            mergedQueries[k] = SearchQueryStat(
                query = prev?.query?.takeIf { it.isNotBlank() } ?: v.query,
                count = (prev?.count ?: 0L) + v.count,
                zeroResultCount = (prev?.zeroResultCount ?: 0L) + v.zeroResultCount
            )
        }

        val mergedDocReads = base.docReads.toMutableMap()
        delta.docReads.forEach { (k, v) -> mergedDocReads[k] = (mergedDocReads[k] ?: 0L) + v }

        val mergedUserActivity = base.userActivity.toMutableMap()
        delta.userActivity.forEach { (uid, incoming) ->
            val prev = mergedUserActivity[uid]
            mergedUserActivity[uid] = if (prev == null) {
                incoming
            } else {
                val firstOpen = when {
                    prev.firstOpenAt > 0L && incoming.firstOpenAt > 0L -> minOf(prev.firstOpenAt, incoming.firstOpenAt)
                    else -> maxOf(prev.firstOpenAt, incoming.firstOpenAt)
                }
                UserActivityRecord(
                    userId = uid,
                    displayName = incoming.displayName.ifBlank { prev.displayName },
                    gradeLevel = incoming.gradeLevel.ifBlank { prev.gradeLevel },
                    city = incoming.city.ifBlank { prev.city },
                    schoolName = incoming.schoolName.ifBlank { prev.schoolName },
                    firstOpenAt = firstOpen,
                    lastOpenAt = maxOf(prev.lastOpenAt, incoming.lastOpenAt),
                    openCount = prev.openCount + incoming.openCount,
                    lastConsultAt = maxOf(prev.lastConsultAt, incoming.lastConsultAt),
                    consultCount = prev.consultCount + incoming.consultCount,
                    newOpenDayKey = when {
                        prev.newOpenDayKey.isNotBlank() && incoming.newOpenDayKey.isNotBlank() ->
                            minOf(prev.newOpenDayKey, incoming.newOpenDayKey)
                        else -> prev.newOpenDayKey.ifBlank { incoming.newOpenDayKey }
                    },
                    lastOpenDayKey = maxOf(prev.lastOpenDayKey, incoming.lastOpenDayKey),
                    lastConsultDayKey = maxOf(prev.lastConsultDayKey, incoming.lastConsultDayKey)
                )
            }
        }

        return pruneSnapshot(
            AnalyticsSnapshot(
                totalOpens = base.totalOpens + delta.totalOpens,
                totalNewOpens = base.totalNewOpens + delta.totalNewOpens,
                totalConsultations = base.totalConsultations + delta.totalConsultations,
                dailyOpens = mergedOpens,
                dailyNewOpens = mergedNewOpens,
                dailyConsultations = mergedConsults,
                cityStats = mergedCities,
                searchQueries = mergedQueries,
                docReads = mergedDocReads,
                userActivity = mergedUserActivity,
                updatedAt = maxOf(base.updatedAt, delta.updatedAt),
                isCloudMerged = base.isCloudMerged || delta.isCloudMerged
            )
        )
    }

    private fun pruneSnapshot(snapshot: AnalyticsSnapshot): AnalyticsSnapshot {
        val sortedOpenKeys = snapshot.dailyOpens.keys.sortedDescending().take(MAX_RETAINED_DAYS).toHashSet()
        val sortedNewOpenKeys = snapshot.dailyNewOpens.keys.sortedDescending().take(MAX_RETAINED_DAYS).toHashSet()
        val sortedConsultKeys = snapshot.dailyConsultations.keys.sortedDescending().take(MAX_RETAINED_DAYS).toHashSet()
        val topCities = snapshot.cityStats.entries
            .sortedByDescending { it.value.opens + it.value.consultations }
            .take(MAX_RETAINED_CITIES)
            .associate { it.key to it.value }
        val topQueries = snapshot.searchQueries.entries
            .sortedByDescending { it.value.count }
            .take(MAX_RETAINED_QUERIES)
            .associate { it.key to it.value }
        val topDocReads = snapshot.docReads.entries
            .sortedByDescending { it.value }
            .take(MAX_RETAINED_DOC_READS)
            .associate { it.key to it.value }
        val recentUsers = snapshot.userActivity.entries
            .sortedByDescending { maxOf(it.value.lastOpenAt, it.value.lastConsultAt, it.value.firstOpenAt) }
            .take(MAX_RETAINED_USER_ACTIVITY)
            .associate { it.key to it.value }
        return snapshot.copy(
            dailyOpens = snapshot.dailyOpens.filterKeys { it in sortedOpenKeys },
            dailyNewOpens = snapshot.dailyNewOpens.filterKeys { it in sortedNewOpenKeys },
            dailyConsultations = snapshot.dailyConsultations.filterKeys { it in sortedConsultKeys },
            cityStats = topCities,
            searchQueries = topQueries,
            docReads = topDocReads,
            userActivity = recentUsers
        )
    }

    /**
     * Construit le rapport analytique complet (14 derniers jours, nouvelles ouvertures, rétention,
     * classement par ville, documents recherchés et lectures).
     */
    fun buildAdminAnalyticsReport(
        snapshot: AnalyticsSnapshot,
        userSummaries: List<AdminUserSummary>,
        nowMillis: Long = System.currentTimeMillis(),
        context: Context? = null,
        dailyActivityByUser: Map<String, Map<String, Int>> = emptyMap()
    ): AdminAnalyticsReport {
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortFmt = SimpleDateFormat("dd/MM", Locale.FRENCH)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }

        val dayKeys = mutableListOf<Pair<String, String>>() // (yyyy-MM-dd, dd/MM)
        for (offset in 13 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            dayKeys.add(dayFmt.format(c.time) to shortFmt.format(c.time))
        }

        val resolvedDailyByUser = LinkedHashMap<String, Map<String, Int>>()
        for (summary in userSummaries) {
            val uid = summary.user.id
            val daily = dailyActivityByUser[uid]
                ?: if (context != null) UserStatsCloudPersistence.getDailyActivityMap(context, uid) else emptyMap()
            resolvedDailyByUser[uid] = daily
        }

        // Compter les utilisateurs actifs par jour depuis dailyActivityMap (renforce l'historique réel)
        val activeReadersByDay = HashMap<String, Long>()
        resolvedDailyByUser.values.forEach { daily ->
            daily.forEach { (dKey, minsOrSecs) ->
                if (minsOrSecs > 0) {
                    activeReadersByDay[dKey] = (activeReadersByDay[dKey] ?: 0L) + 1L
                }
            }
        }

        val opens14 = dayKeys.map { (key, label) ->
            val count = maxOf(snapshot.dailyOpens[key] ?: 0L, activeReadersByDay[key] ?: 0L)
            DailyPoint(dayKey = key, shortLabel = label, count = count)
        }
        val newOpens14 = dayKeys.map { (key, label) ->
            DailyPoint(dayKey = key, shortLabel = label, count = snapshot.dailyNewOpens[key] ?: 0L)
        }
        val consults14 = dayKeys.map { (key, label) ->
            val count = maxOf(snapshot.dailyConsultations[key] ?: 0L, activeReadersByDay[key] ?: 0L)
            DailyPoint(dayKey = key, shortLabel = label, count = count)
        }

        val retention = computeRetentionReport(
            userSummaries = userSummaries,
            nowMillis = nowMillis,
            dailyActivityByUser = resolvedDailyByUser,
            userActivityByUser = snapshot.userActivity
        )

        // Classement par ville : fusionne élèves inscrits + sessions réelles + ouvertures/consultations live
        val cityAcc = LinkedHashMap<String, MutableCityAcc>()
        for (summary in userSummaries) {
            val cityName = normalizeCityName(summary.user.city)
            val acc = cityAcc.getOrPut(cityName) { MutableCityAcc() }
            acc.studentsCount += 1
            acc.readingSeconds += summary.totalReadingTimeSeconds.toLong()
            acc.readsFromProfiles += summary.readDocumentsCount.toLong()
        }
        snapshot.cityStats.forEach { (rawCity, counter) ->
            val cityName = normalizeCityName(rawCity)
            val acc = cityAcc.getOrPut(cityName) { MutableCityAcc() }
            acc.opensCount += counter.opens
            acc.consultationsCount += counter.consultations
        }

        val cityLeaderboard = cityAcc.entries.map { (cityName, acc) ->
            CityActivityItem(
                cityName = cityName,
                studentsCount = acc.studentsCount,
                opensCount = maxOf(acc.opensCount, acc.studentsCount.toLong()),
                consultationsCount = maxOf(acc.consultationsCount, acc.readsFromProfiles),
                readingTimeSeconds = acc.readingSeconds
            )
        }.sortedWith(
            compareByDescending<CityActivityItem> { it.totalEngagementScore }
                .thenByDescending { it.studentsCount }
        )

        val totalReadsFloor = userSummaries.sumOf { it.readDocumentsCount.toLong() }
        val totalOpensFinal = maxOf(snapshot.totalOpens, userSummaries.size.toLong())
        val totalNewOpensFinal = maxOf(snapshot.totalNewOpens, snapshot.dailyNewOpens.values.sum())
        val totalConsultsFinal = maxOf(snapshot.totalConsultations, totalReadsFloor)
        val topQueries = snapshot.searchQueries.values
            .sortedWith(compareByDescending<SearchQueryStat> { it.count }.thenByDescending { it.zeroResultCount })
            .take(25)

        return AdminAnalyticsReport(
            totalOpens = totalOpensFinal,
            totalNewOpens = totalNewOpensFinal,
            totalConsultations = totalConsultsFinal,
            opensToday = opens14.lastOrNull()?.count ?: 0L,
            newOpensToday = newOpens14.lastOrNull()?.count ?: 0L,
            consultationsToday = consults14.lastOrNull()?.count ?: 0L,
            opens14Days = opens14,
            newOpens14Days = newOpens14,
            consultations14Days = consults14,
            retention = retention,
            cityLeaderboard = cityLeaderboard,
            topSearchQueries = topQueries,
            docReadsOverlay = snapshot.docReads,
            userActivityMap = snapshot.userActivity,
            updatedAt = snapshot.updatedAt,
            isCloudSynced = snapshot.isCloudMerged
        )
    }

    internal fun computeRetentionReport(
        userSummaries: List<AdminUserSummary>,
        nowMillis: Long = System.currentTimeMillis(),
        dailyActivityByUser: Map<String, Map<String, Int>> = emptyMap(),
        userActivityByUser: Map<String, UserActivityRecord> = emptyMap()
    ): RetentionReport {
        val total = userSummaries.size
        if (total == 0) {
            return RetentionReport(
                curve = listOf(
                    RetentionStep("J0", 0f, 0, 0),
                    RetentionStep("J+1", 0f, 0, 0),
                    RetentionStep("J+3", 0f, 0, 0),
                    RetentionStep("J+7", 0f, 0, 0),
                    RetentionStep("J+14", 0f, 0, 0),
                    RetentionStep("J+30", 0f, 0, 0)
                )
            )
        }

        val todayEpochDay = parseDayKeyToEpochDay(formatDayKey(nowMillis)) ?: (nowMillis / 86_400_000L)
        val thresholds = listOf(1, 3, 7, 14, 30)
        val eligibleCounts = IntArray(thresholds.size)
        val retainedCounts = IntArray(thresholds.size)
        var activeLast7d = 0

        for (summary in userSummaries) {
            val u = summary.user
            val liveAct = userActivityByUser[u.id]
            val createdMs = if (u.createdAt > 0L) u.createdAt else nowMillis
            val regEpochDay = parseDayKeyToEpochDay(formatDayKey(createdMs)) ?: (createdMs / 86_400_000L)
            val ageDays = (todayEpochDay - regEpochDay).coerceAtLeast(0L)

            val dailyMap = dailyActivityByUser[u.id].orEmpty()
            val activeEpochDays = dailyMap
                .filterValues { it > 0 }
                .keys
                .mapNotNull(::parseDayKeyToEpochDay)
                .toMutableSet()

            val effectiveLastActive = maxOf(
                summary.lastActiveTimestamp,
                liveAct?.lastOpenAt ?: 0L,
                liveAct?.lastConsultAt ?: 0L
            )
            if (effectiveLastActive > 0L) {
                parseDayKeyToEpochDay(formatDayKey(effectiveLastActive))?.let { activeEpochDays.add(it) }
            }
            liveAct?.lastOpenDayKey?.takeIf { it.isNotBlank() }?.let { parseDayKeyToEpochDay(it)?.let(activeEpochDays::add) }
            liveAct?.lastConsultDayKey?.takeIf { it.isNotBlank() }?.let { parseDayKeyToEpochDay(it)?.let(activeEpochDays::add) }

            if (activeEpochDays.any { (todayEpochDay - it) in 0L..6L } ||
                (effectiveLastActive > 0L && (nowMillis - effectiveLastActive) in 0L..(7L * 86_400_000L))
            ) {
                activeLast7d += 1
            }

            thresholds.forEachIndexed { idx, minDayOffset ->
                if (ageDays >= minDayOffset.toLong()) {
                    eligibleCounts[idx] += 1
                    val wasRetained = activeEpochDays.any { (it - regEpochDay) >= minDayOffset.toLong() }
                    if (wasRetained) {
                        retainedCounts[idx] += 1
                    }
                }
            }
        }

        fun pct(ret: Int, elig: Int): Float =
            if (elig <= 0) 0f else ((ret.toFloat() / elig.toFloat()) * 100f).coerceIn(0f, 100f)

        val d1Pct = pct(retainedCounts[0], eligibleCounts[0])
        val d7Pct = pct(retainedCounts[2], eligibleCounts[2])
        val wauPct = pct(activeLast7d, total)

        val curve = buildList {
            add(RetentionStep("J0", 100f, total, total))
            thresholds.forEachIndexed { idx, day ->
                add(
                    RetentionStep(
                        label = "J+$day",
                        percent = pct(retainedCounts[idx], eligibleCounts[idx]),
                        retainedCount = retainedCounts[idx],
                        eligibleCount = eligibleCounts[idx]
                    )
                )
            }
        }

        return RetentionReport(
            day1Percent = d1Pct,
            day7Percent = d7Pct,
            weeklyActivePercent = wauPct,
            retainedD1Count = retainedCounts[0],
            eligibleD1Count = eligibleCounts[0],
            retainedD7Count = retainedCounts[2],
            eligibleD7Count = eligibleCounts[2],
            active7dCount = activeLast7d,
            totalUsers = total,
            curve = curve
        )
    }

    private data class MutableCityAcc(
        var studentsCount: Int = 0,
        var opensCount: Long = 0L,
        var consultationsCount: Long = 0L,
        var readingSeconds: Long = 0L,
        var readsFromProfiles: Long = 0L
    )

    private fun parseLongMapJson(raw: String): Map<String, Long> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (k.isNotBlank() && v > 0L) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun parseCityMapJson(raw: String): Map<String, CityCounter> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, CityCounter>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val cObj = obj.optJSONObject(k) ?: continue
                map[k] = CityCounter(
                    opens = cObj.optLong("o", 0L),
                    consultations = cObj.optLong("c", 0L)
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun parseSearchQueriesJson(raw: String): Map<String, SearchQueryStat> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, SearchQueryStat>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val qObj = obj.optJSONObject(k) ?: continue
                val display = qObj.optString("q", k).trim().ifBlank { k }
                val count = qObj.optLong("c", 0L)
                val zero = qObj.optLong("z", 0L)
                if (k.isNotBlank() && count > 0L) {
                    map[k] = SearchQueryStat(query = display, count = count, zeroResultCount = zero)
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun serializeLongMap(map: Map<String, Long>): JSONObject {
        return JSONObject().apply {
            map.forEach { (k, v) -> put(k, v) }
        }
    }

    private fun serializeCityMap(map: Map<String, CityCounter>): JSONObject {
        return JSONObject().apply {
            map.forEach { (city, c) ->
                put(city, JSONObject().put("o", c.opens).put("c", c.consultations))
            }
        }
    }

    private fun serializeSearchQueries(map: Map<String, SearchQueryStat>): JSONObject {
        return JSONObject().apply {
            map.forEach { (key, stat) ->
                put(
                    key,
                    JSONObject()
                        .put("q", stat.query)
                        .put("c", stat.count)
                        .put("z", stat.zeroResultCount)
                )
            }
        }
    }

    private fun parseUserActivityJson(raw: String): Map<String, UserActivityRecord> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, UserActivityRecord>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val uid = keys.next().trim()
                if (uid.isBlank()) continue
                val uObj = obj.optJSONObject(uid) ?: continue
                map[uid] = UserActivityRecord(
                    userId = uid,
                    displayName = uObj.optString("n", "").trim(),
                    gradeLevel = uObj.optString("g", "").trim(),
                    city = uObj.optString("c", "").trim(),
                    schoolName = uObj.optString("s", "").trim(),
                    firstOpenAt = uObj.optLong("fo", 0L),
                    lastOpenAt = uObj.optLong("lo", 0L),
                    openCount = uObj.optLong("oc", 0L),
                    lastConsultAt = uObj.optLong("lc", 0L),
                    consultCount = uObj.optLong("cc", 0L),
                    newOpenDayKey = uObj.optString("nd", "").trim(),
                    lastOpenDayKey = uObj.optString("od", "").trim(),
                    lastConsultDayKey = uObj.optString("cd", "").trim()
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun serializeUserActivity(map: Map<String, UserActivityRecord>): JSONObject {
        return JSONObject().apply {
            map.forEach { (uid, rec) ->
                if (uid.isBlank()) return@forEach
                put(
                    uid,
                    JSONObject()
                        .put("n", rec.displayName)
                        .put("g", rec.gradeLevel)
                        .put("c", rec.city)
                        .put("s", rec.schoolName)
                        .put("fo", rec.firstOpenAt)
                        .put("lo", rec.lastOpenAt)
                        .put("oc", rec.openCount)
                        .put("lc", rec.lastConsultAt)
                        .put("cc", rec.consultCount)
                        .put("nd", rec.newOpenDayKey)
                        .put("od", rec.lastOpenDayKey)
                        .put("cd", rec.lastConsultDayKey)
                )
            }
        }
    }

    internal fun parseSnapshotJson(raw: String, isCloudMerged: Boolean): AnalyticsSnapshot {
        if (raw.isBlank()) return AnalyticsSnapshot(isCloudMerged = isCloudMerged)
        return runCatching {
            val obj = JSONObject(raw)
            AnalyticsSnapshot(
                totalOpens = obj.optLong("totalOpens", 0L),
                totalNewOpens = obj.optLong("totalNewOpens", 0L),
                totalConsultations = obj.optLong("totalConsultations", 0L),
                dailyOpens = parseLongMapJson(obj.optString("dailyOpensJson", "")),
                dailyNewOpens = parseLongMapJson(obj.optString("dailyNewOpensJson", "")),
                dailyConsultations = parseLongMapJson(obj.optString("dailyConsultationsJson", "")),
                cityStats = parseCityMapJson(obj.optString("cityStatsJson", "")),
                searchQueries = parseSearchQueriesJson(obj.optString("searchQueriesJson", "")),
                docReads = parseLongMapJson(obj.optString("docReadsJson", "")),
                userActivity = parseUserActivityJson(obj.optString("userActivityJson", "")),
                updatedAt = obj.optLong("updatedAt", 0L),
                isCloudMerged = isCloudMerged
            )
        }.getOrDefault(AnalyticsSnapshot(isCloudMerged = isCloudMerged))
    }

    internal fun serializeSnapshot(snapshot: AnalyticsSnapshot): JSONObject {
        return JSONObject().apply {
            put("totalOpens", snapshot.totalOpens)
            put("totalNewOpens", snapshot.totalNewOpens)
            put("totalConsultations", snapshot.totalConsultations)
            put("dailyOpensJson", serializeLongMap(snapshot.dailyOpens).toString())
            put("dailyNewOpensJson", serializeLongMap(snapshot.dailyNewOpens).toString())
            put("dailyConsultationsJson", serializeLongMap(snapshot.dailyConsultations).toString())
            put("cityStatsJson", serializeCityMap(snapshot.cityStats).toString())
            put("searchQueriesJson", serializeSearchQueries(snapshot.searchQueries).toString())
            put("docReadsJson", serializeLongMap(snapshot.docReads).toString())
            put("userActivityJson", serializeUserActivity(snapshot.userActivity).toString())
            put("updatedAt", snapshot.updatedAt)
        }
    }

    private fun resolveFirestoreRestConfig(context: Context): Triple<String, String, String>? {
        return try {
            val app = ensureFirebaseApp(context)
            val projectId = app?.options?.projectId?.trim()?.takeIf { it.isNotBlank() }
                ?: FIREBASE_FALLBACK_PROJECT_ID
            val apiKey = resolveFirebaseWebApiKey(context)
            if (apiKey.isBlank()) return null
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            Triple(projectId, apiKey, dbId)
        } catch (_: Throwable) {
            null
        }
    }

    internal fun clearInMemoryStateForTests() {
        lastOpenRecordedAtMs = 0L
        lastCloudSyncAtMs = 0L
        recentDocConsultationsMs.clear()
        recentSearchQueriesMs.clear()
    }
}
