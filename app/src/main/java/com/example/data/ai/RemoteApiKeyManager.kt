package com.example.data.ai

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.util.AppErrorReporter
import com.example.util.FIREBASE_FALLBACK_PROJECT_ID
import com.example.util.resolveFirebaseWebApiKey
import com.example.util.NetworkHelper
import com.example.util.ensureFirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Manages Gemini / Vertex Express API keys with:
 * 1) Zero-latency synchronous reads from memory + SharedPreferences (<1 ms).
 * 2) Non-blocking background sync from GitHub (api-keys.json / raw URL) and Firestore (`bibliobf_meta/ai_config`).
 * 3) Automatic failover, per-key working endpoint caching, and request/quota telemetry (`bibliobf_meta/ai_stats`).
 */
object RemoteApiKeyManager {

    private const val TAG = "RemoteApiKeyMgr"
    private const val PREFS_NAME = "bibliobf_remote_ai_keys"
    private const val KEY_CACHED_REMOTE_KEYS = "cached_remote_keys_json"
    private const val KEY_DISABLED_REMOTE_KEYS = "disabled_remote_keys_json"
    private const val KEY_CUSTOM_GITHUB_URL = "custom_github_api_config_url"
    private const val KEY_LAST_REFRESH_AT = "last_refresh_at_ms"
    private const val KEY_LOCAL_TELEMETRY_JSON = "local_ai_telemetry_json"
    private const val KEY_UNSYNCED_DELTAS_JSON = "unsynced_ai_deltas_json"
    private const val KEY_CLOUD_TELEMETRY_JSON = "cloud_ai_telemetry_json"
    private const val KEY_WORKING_ROUTE_PREFIX = "working_route_"

    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOC_AI_CONFIG = "ai_config"
    private const val DOC_AI_STATS = "ai_stats"
    private const val DEFAULT_FIRESTORE_DB_ID = "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"

    private const val REFRESH_COOLDOWN_MS = 2L * 60L * 1000L // 2 minutes for automatic REST fallback sync
    private const val RATE_LIMIT_COOLDOWN_MS = 60L * 1000L // 60 seconds for HTTP 429
    private const val TRANSIENT_FAILURE_COOLDOWN_MS = 20L * 1000L // 20 seconds for timeout / 5xx
    private const val STATS_SYNC_COOLDOWN_MS = 20L * 1000L
    private const val NETWORK_TIMEOUT_SEC = 8L

    const val ENDPOINT_VERTEX_V1 = "https://aiplatform.googleapis.com/v1/publishers/google/models"
    const val ENDPOINT_VERTEX_V1BETA1 = "https://aiplatform.googleapis.com/v1beta1/publishers/google/models"
    const val ENDPOINT_GEMINI_V1BETA = "https://generativelanguage.googleapis.com/v1beta/models"

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val statsSyncMutex = Mutex()
    private val telemetryLock = Any()

    @Volatile
    private var memoryRemoteKeys: List<String>? = null

    @Volatile
    private var memoryDisabledKeys: Set<String>? = null

    @Volatile
    private var memoryCustomUrl: String? = null

    @Volatile
    private var lastStatsSyncAttemptMs: Long = 0L

    @Volatile
    private var hasPerformedColdStartRefresh: Boolean = false

    @Volatile
    private var aiConfigListener: ListenerRegistration? = null

    @Volatile
    private var d1AuthoritativeActive: Boolean = false

    private val _configVersionFlow = MutableStateFlow(0L)
    val configVersionFlow: StateFlow<Long> = _configVersionFlow.asStateFlow()

    enum class CloudSyncState {
        IDLE,
        SYNCED,
        OFFLINE_LOCAL_ONLY,
        CLOUD_ERROR
    }

    data class CloudSyncStatus(
        val state: CloudSyncState = CloudSyncState.IDLE,
        val lastSyncedAtMs: Long = 0L,
        val lastError: String? = null,
        val cloudKeysCount: Int = 0
    )

    private val _cloudSyncStatusFlow = MutableStateFlow(CloudSyncStatus())
    val cloudSyncStatusFlow: StateFlow<CloudSyncStatus> = _cloudSyncStatusFlow.asStateFlow()

    private val rejectedSessionKeys = ConcurrentHashMap.newKeySet<String>()
    private val rateLimitedUntilMs = ConcurrentHashMap<String, Long>()
    private val memoryWorkingRoutes = ConcurrentHashMap<String, Pair<String, String>>() // keyHash -> (baseUrl, model)
    private val lastLatencyMsByKey = ConcurrentHashMap<String, Long>()
    private val roundRobinCursor = AtomicInteger(0)

    data class AiKeyMetrics(
        val keyId: String = "",
        val maskedPreview: String = "",
        val providerLabel: String = "",
        val requests: Long = 0L,
        val successes: Long = 0L,
        val quota429s: Long = 0L,
        val authErrors: Long = 0L,
        val otherErrors: Long = 0L,
        val lastHttpCode: Int = 0,
        val lastEndpointLabel: String = "",
        val lastModel: String = "",
        val lastDiagnostic: String = "",
        val lastUsedAt: Long = 0L,
        val lastSuccessAt: Long = 0L
    )

    data class AiTelemetrySummary(
        val totalRequests: Long = 0L,
        val totalSuccesses: Long = 0L,
        val totalQuota429s: Long = 0L,
        val totalErrors: Long = 0L,
        val perKeyMetrics: List<AiKeyMetrics> = emptyList(),
        val updatedAt: Long = 0L,
        val isCloudMerged: Boolean = false
    )

    data class KeyHealthInfo(
        val rawKey: String,
        val maskedPreview: String,
        val providerLabel: String,
        val status: KeyStatus,
        val isEnabled: Boolean = true,
        val isBuiltInFallback: Boolean = false,
        val metrics: AiKeyMetrics = AiKeyMetrics()
    )

    data class KeyDiagnosticResult(
        val keyId: String,
        val maskedPreview: String,
        val providerLabel: String,
        val working: Boolean,
        val httpCode: Int,
        val endpointLabel: String,
        val modelName: String,
        val latencyMs: Long,
        val diagnosticMessage: String
    )

    enum class KeyStatus {
        ACTIVE,
        COOLDOWN_429,
        REJECTED,
        DISABLED
    }

    private val fastHttpClient: OkHttpClient by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    internal fun keyHashId(apiKey: String): String {
        val clean = apiKey.trim()
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.digest(clean.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(16)
        } catch (_: Throwable) {
            clean.hashCode().toUInt().toString(16)
        }
    }

    fun maskKeyPreview(apiKey: String): String {
        val clean = apiKey.trim()
        return if (clean.length > 12) {
            "${clean.take(6)}...${clean.takeLast(4)}"
        } else {
            "***${clean.takeLast(4)}"
        }
    }

    fun endpointLabel(baseUrl: String): String = when {
        baseUrl.contains("aiplatform.googleapis.com/v1beta1") -> "Vertex v1beta1"
        baseUrl.contains("aiplatform.googleapis.com/v1") -> "Vertex v1"
        baseUrl.contains("generativelanguage.googleapis.com") -> "Gemini v1beta"
        else -> "REST"
    }

    internal fun isUsableApiKey(candidate: String?): Boolean {
        val v = candidate?.trim().orEmpty()
        if (v.length < 16) return false
        val u = v.uppercase()
        return u != "YOUR_GEMINI_API_KEY" &&
            u != "GEMINI_API_KEY_DEFAULT_VALUE" &&
            u != "YOUR_PRIMARY_GEMINI_API_KEY" &&
            u != "YOUR_BACKUP_GEMINI_API_KEY" &&
            u != "NULL" &&
            u != "UNDEFINED" &&
            !u.startsWith("YOUR_") &&
            !u.startsWith("REPLACE_") &&
            !u.startsWith("EXEMPLE") &&
            !u.startsWith("EXAMPLE") &&
            !u.startsWith("CHANGEZ") &&
            !v.contains(" ")
    }

    internal fun splitAndFilterKeys(rawText: String?): List<String> {
        if (rawText.isNullOrBlank()) return emptyList()
        return rawText
            .split(',', ';', '\n', '\r')
            .asSequence()
            .map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
            .filter(::isUsableApiKey)
            .distinct()
            .toList()
    }

    data class ParsedRemoteConfig(
        val keys: List<String>,
        val remoteConfigUrl: String? = null,
        val disabledKeys: Set<String> = emptySet(),
        val hasDisabledField: Boolean = false
    )

    internal fun parseRemoteKeysPayload(rawBody: String, depth: Int = 0): ParsedRemoteConfig {
        val trimmed = rawBody.trim()
        if (trimmed.isBlank() || depth > 2) return ParsedRemoteConfig(emptyList())

        val collected = LinkedHashSet<String>()
        var nextUrl: String? = null

        if (trimmed.startsWith("[")) {
            runCatching {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (isUsableApiKey(item)) collected.add(item)
                }
            }
            return ParsedRemoteConfig(collected.toList())
        }

        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                val urlCandidate = listOf("remoteConfigUrl", "github_api_config_url", "configUrl")
                    .firstNotNullOfOrNull { field ->
                        obj.optString(field, "").trim().takeIf { it.startsWith("https://") }
                    }
                if (urlCandidate != null) nextUrl = urlCandidate

                val arrayFieldNames = listOf("keys", "apiKeys", "gemini_api_keys", "api_keys")
                for (field in arrayFieldNames) {
                    val arr = obj.optJSONArray(field)
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i, "").trim()
                            if (isUsableApiKey(item)) collected.add(item)
                        }
                    } else {
                        val strVal = obj.optString(field, "").trim()
                        if (strVal.isNotEmpty()) collected.addAll(splitAndFilterKeys(strVal))
                    }
                }

                val singleFieldNames = listOf("apiKey", "gemini_api_key", "primaryKey", "backupKey", "fallbackKey", "key")
                for (field in singleFieldNames) {
                    val v = obj.optString(field, "").trim()
                    if (v.isNotEmpty()) collected.addAll(splitAndFilterKeys(v))
                }

                val b64Field = obj.optString("keys_b64", "").trim()
                if (b64Field.isNotEmpty()) {
                    runCatching {
                        val decoded = String(Base64.decode(b64Field, Base64.DEFAULT), Charsets.UTF_8)
                        val nested = parseRemoteKeysPayload(decoded, depth + 1)
                        collected.addAll(nested.keys)
                    }
                }
            }
            if (collected.isNotEmpty() || nextUrl != null) {
                return ParsedRemoteConfig(collected.toList(), nextUrl)
            }
        }

        collected.addAll(splitAndFilterKeys(trimmed))
        return ParsedRemoteConfig(collected.toList(), nextUrl)
    }

    internal fun parseFirestoreAiConfigDocument(docJson: JSONObject): ParsedRemoteConfig {
        val fields = docJson.optJSONObject("fields") ?: return ParsedRemoteConfig(emptyList())
        val collected = LinkedHashSet<String>()

        fun extractArrayOrString(fieldName: String, into: MutableSet<String>) {
            val fieldObj = fields.optJSONObject(fieldName) ?: return
            val str = fieldObj.optString("stringValue", "").trim()
            if (str.isNotEmpty()) {
                if (str.startsWith("[") || str.startsWith("{")) {
                    into.addAll(parseRemoteKeysPayload(str).keys)
                } else {
                    into.addAll(splitAndFilterKeys(str))
                }
            }
            val arrValues = fieldObj.optJSONObject("arrayValue")?.optJSONArray("values")
            if (arrValues != null) {
                for (i in 0 until arrValues.length()) {
                    val v = arrValues.optJSONObject(i)?.optString("stringValue", "")?.trim().orEmpty()
                    if (isUsableApiKey(v)) into.add(v)
                }
            }
        }

        extractArrayOrString("apiKeys", collected)
        extractArrayOrString("keys", collected)
        extractArrayOrString("geminiApiKeys", collected)
        extractArrayOrString("primaryKey", collected)
        extractArrayOrString("backupKey", collected)

        val disabled = LinkedHashSet<String>()
        val hasDisabled = fields.has("disabledKeys")
        if (hasDisabled) {
            extractArrayOrString("disabledKeys", disabled)
        }

        val remoteUrl = fields.optJSONObject("remoteConfigUrl")
            ?.optString("stringValue", "")
            ?.trim()
            ?.takeIf { it.startsWith("https://") }

        return ParsedRemoteConfig(collected.toList(), remoteUrl, disabled, hasDisabled)
    }

    private fun readCachedRemoteKeys(context: Context?): List<String> {
        memoryRemoteKeys?.let { return it }
        if (context == null) return emptyList()
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_REMOTE_KEYS, "").orEmpty()
        val parsed = parseRemoteKeysPayload(raw).keys
        memoryRemoteKeys = parsed
        return parsed
    }

    internal fun readDisabledKeys(context: Context?): Set<String> {
        memoryDisabledKeys?.let { return it }
        if (context == null) return emptySet()
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DISABLED_REMOTE_KEYS, "").orEmpty()
        val parsed = splitAndFilterKeys(
            if (raw.startsWith("[")) {
                runCatching {
                    val arr = JSONArray(raw)
                    (0 until arr.length()).joinToString("\n") { arr.optString(it, "") }
                }.getOrDefault(raw)
            } else raw
        ).toSet()
        memoryDisabledKeys = parsed
        return parsed
    }

    private fun persistDisabledKeys(context: Context?, disabled: Set<String>) {
        val clean = disabled.map { it.trim() }.filter(::isUsableApiKey).toSet()
        memoryDisabledKeys = clean
        val appCtx = context?.applicationContext ?: context ?: return
        val jsonArr = JSONArray().apply { clean.forEach { put(it) } }.toString()
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DISABLED_REMOTE_KEYS, jsonArr)
            .apply()
    }

    fun isKeyDisabled(context: Context?, rawKey: String): Boolean {
        val clean = rawKey.trim()
        if (clean.isBlank()) return false
        return readDisabledKeys(context).contains(clean)
    }

    fun getCustomGithubConfigUrl(context: Context?): String {
        memoryCustomUrl?.let { return it }
        val builtIn = BuildConfig.GITHUB_API_CONFIG_URL.trim()
        if (context == null) return builtIn
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CUSTOM_GITHUB_URL, "").orEmpty().trim()
        val resolved = saved.ifBlank { builtIn }
        memoryCustomUrl = resolved
        return resolved
    }

    fun setCustomGithubConfigUrl(context: Context, url: String) {
        val clean = url.trim()
        memoryCustomUrl = clean.ifBlank { BuildConfig.GITHUB_API_CONFIG_URL.trim() }
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_CUSTOM_GITHUB_URL, clean)
            .apply()
    }

    fun getWorkingRouteForKey(context: Context?, apiKey: String): Pair<String, String>? {
        val hash = keyHashId(apiKey)
        memoryWorkingRoutes[hash]?.let { return it }
        val appCtx = context?.applicationContext ?: context ?: return null
        val saved = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("$KEY_WORKING_ROUTE_PREFIX$hash", null)
            ?.trim()
            ?: return null
        val parts = saved.split("|")
        if (parts.size == 2 && parts[0].startsWith("https://") && parts[1].isNotBlank()) {
            val pair = parts[0] to parts[1]
            memoryWorkingRoutes[hash] = pair
            return pair
        }
        return null
    }

    fun rememberWorkingRouteForKey(context: Context?, apiKey: String, baseUrl: String, modelName: String) {
        if (apiKey.isBlank() || !baseUrl.startsWith("https://") || modelName.isBlank()) return
        val hash = keyHashId(apiKey)
        val pair = baseUrl.trim() to modelName.trim()
        memoryWorkingRoutes[hash] = pair
        val appCtx = context?.applicationContext ?: context ?: return
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("$KEY_WORKING_ROUTE_PREFIX$hash", "${pair.first}|${pair.second}")
            .apply()
    }

    private fun <T> rotateByCursor(items: List<T>, offset: Int): List<T> {
        if (items.size <= 1) return items
        val shift = ((offset % items.size) + items.size) % items.size
        if (shift == 0) return items
        return items.subList(shift, items.size) + items.subList(0, shift)
    }

    fun getOrderedCandidateKeys(
        context: Context?,
        nowMillis: Long = System.currentTimeMillis(),
        advanceRoundRobin: Boolean = false
    ): List<String> {
        val remoteKeys = readCachedRemoteKeys(context)
        val buildKeys = splitAndFilterKeys(BuildConfig.GEMINI_API_KEY)
        val disabled = readDisabledKeys(context)

        val combined = LinkedHashSet<String>()
        combined.addAll(buildKeys)
        combined.addAll(remoteKeys)

        val metricsById = getTelemetrySummary(context).perKeyMetrics.associateBy { it.keyId }

        val verifiedHealthy = mutableListOf<String>()
        val untestedHealthy = mutableListOf<String>()
        val coolingDown = mutableListOf<String>()

        for (key in combined) {
            if (disabled.contains(key)) continue
            if (rejectedSessionKeys.contains(key)) continue
            val blockedUntil = rateLimitedUntilMs[key] ?: 0L
            if (blockedUntil > nowMillis) {
                coolingDown.add(key)
            } else {
                val hasWorkingRoute = getWorkingRouteForKey(context, key) != null
                val metric = metricsById[keyHashId(key)]
                val hasCleanHistory = metric != null && metric.successes > 0L && metric.lastHttpCode in listOf(0, 200)
                if (hasWorkingRoute || hasCleanHistory) {
                    verifiedHealthy.add(key)
                } else {
                    untestedHealthy.add(key)
                }
            }
        }

        // Order within healthy tiers by round-robin when dispatching real calls so load spreads evenly across all keys
        val orderedVerified = if (advanceRoundRobin && verifiedHealthy.size > 1) {
            val idx = roundRobinCursor.getAndIncrement()
            rotateByCursor(verifiedHealthy, idx)
        } else {
            verifiedHealthy
        }
        val orderedUntested = if (advanceRoundRobin && untestedHealthy.size > 1) {
            val idx = roundRobinCursor.getAndIncrement()
            rotateByCursor(untestedHealthy, idx)
        } else {
            untestedHealthy
        }
        val orderedCooling = coolingDown.sortedBy { rateLimitedUntilMs[it] ?: 0L }
        return orderedVerified + orderedUntested + orderedCooling
    }

    fun getLastLatencyMs(apiKey: String): Long? = lastLatencyMsByKey[apiKey.trim()]

    fun recordKeyLatency(apiKey: String, latencyMs: Long) {
        if (apiKey.isNotBlank() && latencyMs > 0L) {
            lastLatencyMsByKey[apiKey.trim()] = latencyMs
        }
    }

    fun getAllConfiguredKeys(context: Context?): List<String> {
        val remoteKeys = readCachedRemoteKeys(context)
        val buildKeys = splitAndFilterKeys(BuildConfig.GEMINI_API_KEY)
        return (buildKeys + remoteKeys).distinct()
    }

    fun getKeyHealthStatus(
        context: Context?,
        nowMillis: Long = System.currentTimeMillis()
    ): List<KeyHealthInfo> {
        val remoteKeys = readCachedRemoteKeys(context).toSet()
        val buildKeys = splitAndFilterKeys(BuildConfig.GEMINI_API_KEY).toSet()
        val allKeys = getAllConfiguredKeys(context)
        val disabled = readDisabledKeys(context)
        val metricsById = getTelemetrySummary(context).perKeyMetrics.associateBy { it.keyId }

        return allKeys.map { key ->
            val keyId = keyHashId(key)
            val masked = maskKeyPreview(key)
            val provider = if (key.startsWith("AQ.")) "Vertex Express" else "Gemini AI"
            val enabled = !disabled.contains(key)
            val status = when {
                !enabled -> KeyStatus.DISABLED
                rejectedSessionKeys.contains(key) -> KeyStatus.REJECTED
                (rateLimitedUntilMs[key] ?: 0L) > nowMillis -> KeyStatus.COOLDOWN_429
                else -> KeyStatus.ACTIVE
            }
            val metric = metricsById[keyId] ?: AiKeyMetrics(
                keyId = keyId,
                maskedPreview = masked,
                providerLabel = provider
            )
            KeyHealthInfo(
                rawKey = key,
                maskedPreview = masked,
                providerLabel = provider,
                status = status,
                isEnabled = enabled,
                isBuiltInFallback = key in buildKeys && key !in remoteKeys,
                metrics = metric
            )
        }
    }

    fun clearSessionHealth() {
        rejectedSessionKeys.clear()
        rateLimitedUntilMs.clear()
    }

    fun markKeyFailed(
        context: Context?,
        apiKey: String,
        httpCode: Int,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (apiKey.isBlank()) return
        when (httpCode) {
            401, 403 -> {
                rejectedSessionKeys.add(apiKey)
                Log.w(TAG, "Marked key ...${apiKey.takeLast(4)} as rejected (HTTP $httpCode)")
                triggerBackgroundRefresh(context, force = true)
            }
            429 -> {
                rateLimitedUntilMs[apiKey] = nowMillis + RATE_LIMIT_COOLDOWN_MS
                Log.w(TAG, "Cooling down key ...${apiKey.takeLast(4)} for 60s (HTTP 429)")
            }
            408, 500, 502, 503, 504 -> {
                rateLimitedUntilMs[apiKey] = nowMillis + TRANSIENT_FAILURE_COOLDOWN_MS
                Log.w(TAG, "Short cooldown (20s) for key ...${apiKey.takeLast(4)} (HTTP $httpCode)")
            }
        }
    }

    fun markKeySucceeded(apiKey: String) {
        rejectedSessionKeys.remove(apiKey)
        rateLimitedUntilMs.remove(apiKey)
    }

    internal fun clearSessionHealthForTests() {
        rejectedSessionKeys.clear()
        rateLimitedUntilMs.clear()
        memoryRemoteKeys = null
        memoryDisabledKeys = null
        memoryCustomUrl = null
        memoryWorkingRoutes.clear()
        lastLatencyMsByKey.clear()
        roundRobinCursor.set(0)
        lastStatsSyncAttemptMs = 0L
    }

    // -------------------------------------------------------------
    // REQUEST & QUOTA TELEMETRY (LOCAL + CLOUD MERGE FOR ADMIN)
    // -------------------------------------------------------------

    private fun parseTelemetrySummaryJson(raw: String, isCloudMerged: Boolean): AiTelemetrySummary {
        if (raw.isBlank()) return AiTelemetrySummary(isCloudMerged = isCloudMerged)
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("perKeyMetrics") ?: JSONArray()
            val list = mutableListOf<AiKeyMetrics>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(
                    AiKeyMetrics(
                        keyId = item.optString("keyId", ""),
                        maskedPreview = item.optString("maskedPreview", ""),
                        providerLabel = item.optString("providerLabel", ""),
                        requests = item.optLong("requests", 0L),
                        successes = item.optLong("successes", 0L),
                        quota429s = item.optLong("quota429s", 0L),
                        authErrors = item.optLong("authErrors", 0L),
                        otherErrors = item.optLong("otherErrors", 0L),
                        lastHttpCode = item.optInt("lastHttpCode", 0),
                        lastEndpointLabel = item.optString("lastEndpointLabel", ""),
                        lastModel = item.optString("lastModel", ""),
                        lastDiagnostic = item.optString("lastDiagnostic", ""),
                        lastUsedAt = item.optLong("lastUsedAt", 0L),
                        lastSuccessAt = item.optLong("lastSuccessAt", 0L)
                    )
                )
            }
            AiTelemetrySummary(
                totalRequests = obj.optLong("totalRequests", 0L),
                totalSuccesses = obj.optLong("totalSuccesses", 0L),
                totalQuota429s = obj.optLong("totalQuota429s", 0L),
                totalErrors = obj.optLong("totalErrors", 0L),
                perKeyMetrics = list,
                updatedAt = obj.optLong("updatedAt", 0L),
                isCloudMerged = isCloudMerged
            )
        }.getOrDefault(AiTelemetrySummary(isCloudMerged = isCloudMerged))
    }

    private fun serializeTelemetrySummary(summary: AiTelemetrySummary): JSONObject {
        val arr = JSONArray()
        summary.perKeyMetrics.forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("keyId", m.keyId)
                    put("maskedPreview", m.maskedPreview)
                    put("providerLabel", m.providerLabel)
                    put("requests", m.requests)
                    put("successes", m.successes)
                    put("quota429s", m.quota429s)
                    put("authErrors", m.authErrors)
                    put("otherErrors", m.otherErrors)
                    put("lastHttpCode", m.lastHttpCode)
                    put("lastEndpointLabel", m.lastEndpointLabel)
                    put("lastModel", m.lastModel)
                    put("lastDiagnostic", m.lastDiagnostic)
                    put("lastUsedAt", m.lastUsedAt)
                    put("lastSuccessAt", m.lastSuccessAt)
                }
            )
        }
        return JSONObject().apply {
            put("totalRequests", summary.totalRequests)
            put("totalSuccesses", summary.totalSuccesses)
            put("totalQuota429s", summary.totalQuota429s)
            put("totalErrors", summary.totalErrors)
            put("perKeyMetrics", arr)
            put("updatedAt", summary.updatedAt)
        }
    }

    private fun mergeSummaries(base: AiTelemetrySummary, delta: AiTelemetrySummary): AiTelemetrySummary {
        val mergedMap = LinkedHashMap<String, AiKeyMetrics>()
        for (m in base.perKeyMetrics) {
            if (m.keyId.isNotBlank()) mergedMap[m.keyId] = m
        }
        for (d in delta.perKeyMetrics) {
            if (d.keyId.isBlank()) continue
            val prev = mergedMap[d.keyId]
            if (prev == null) {
                mergedMap[d.keyId] = d
            } else {
                val useDeltaMeta = d.lastUsedAt >= prev.lastUsedAt
                mergedMap[d.keyId] = AiKeyMetrics(
                    keyId = prev.keyId,
                    maskedPreview = d.maskedPreview.ifBlank { prev.maskedPreview },
                    providerLabel = d.providerLabel.ifBlank { prev.providerLabel },
                    requests = prev.requests + d.requests,
                    successes = prev.successes + d.successes,
                    quota429s = prev.quota429s + d.quota429s,
                    authErrors = prev.authErrors + d.authErrors,
                    otherErrors = prev.otherErrors + d.otherErrors,
                    lastHttpCode = if (useDeltaMeta && d.lastHttpCode != 0) d.lastHttpCode else prev.lastHttpCode,
                    lastEndpointLabel = if (useDeltaMeta && d.lastEndpointLabel.isNotBlank()) d.lastEndpointLabel else prev.lastEndpointLabel,
                    lastModel = if (useDeltaMeta && d.lastModel.isNotBlank()) d.lastModel else prev.lastModel,
                    lastDiagnostic = if (useDeltaMeta && d.lastDiagnostic.isNotBlank()) d.lastDiagnostic else prev.lastDiagnostic,
                    lastUsedAt = maxOf(prev.lastUsedAt, d.lastUsedAt),
                    lastSuccessAt = maxOf(prev.lastSuccessAt, d.lastSuccessAt)
                )
            }
        }
        return AiTelemetrySummary(
            totalRequests = base.totalRequests + delta.totalRequests,
            totalSuccesses = base.totalSuccesses + delta.totalSuccesses,
            totalQuota429s = base.totalQuota429s + delta.totalQuota429s,
            totalErrors = base.totalErrors + delta.totalErrors,
            perKeyMetrics = mergedMap.values.toList(),
            updatedAt = maxOf(base.updatedAt, delta.updatedAt, System.currentTimeMillis()),
            isCloudMerged = base.isCloudMerged || delta.isCloudMerged
        )
    }

    private fun applyAttemptToSummary(
        summary: AiTelemetrySummary,
        apiKey: String,
        httpCode: Int,
        endpointLabel: String,
        modelName: String,
        succeeded: Boolean,
        diagnostic: String,
        now: Long
    ): AiTelemetrySummary {
        val isFirebaseAiLogic = apiKey == "firebase_ai_logic"
        val keyId = if (isFirebaseAiLogic) "firebase_ai_logic" else keyHashId(apiKey)
        val masked = if (isFirebaseAiLogic) "Service IA Google" else maskKeyPreview(apiKey)
        val provider = when {
            isFirebaseAiLogic -> "Firebase AI Logic"
            apiKey.trim().startsWith("AQ.") -> "Vertex Express"
            else -> "Gemini AI"
        }
        val cleanDiag = AppErrorReporter.sanitizeSensitiveText(diagnostic).take(200)
        val is429 = !succeeded && httpCode == 429
        val isAuth = !succeeded && (httpCode == 401 || httpCode == 403)
        val isOther = !succeeded && !is429 && !isAuth

        val list = summary.perKeyMetrics.toMutableList()
        val idx = list.indexOfFirst { it.keyId == keyId }
        val prev = if (idx >= 0) list[idx] else AiKeyMetrics(keyId = keyId, maskedPreview = masked, providerLabel = provider)
        val updatedMetric = prev.copy(
            maskedPreview = masked,
            providerLabel = provider,
            requests = prev.requests + 1L,
            successes = prev.successes + if (succeeded) 1L else 0L,
            quota429s = prev.quota429s + if (is429) 1L else 0L,
            authErrors = prev.authErrors + if (isAuth) 1L else 0L,
            otherErrors = prev.otherErrors + if (isOther) 1L else 0L,
            lastHttpCode = if (httpCode > 0) httpCode else prev.lastHttpCode,
            lastEndpointLabel = endpointLabel.ifBlank { prev.lastEndpointLabel },
            lastModel = modelName.ifBlank { prev.lastModel },
            lastDiagnostic = if (succeeded) "OK ($endpointLabel • $modelName)" else cleanDiag.ifBlank { prev.lastDiagnostic },
            lastUsedAt = now,
            lastSuccessAt = if (succeeded) now else prev.lastSuccessAt
        )
        if (idx >= 0) list[idx] = updatedMetric else list.add(updatedMetric)

        return summary.copy(
            totalRequests = summary.totalRequests + 1L,
            totalSuccesses = summary.totalSuccesses + if (succeeded) 1L else 0L,
            totalQuota429s = summary.totalQuota429s + if (is429) 1L else 0L,
            totalErrors = summary.totalErrors + if (!succeeded && !is429) 1L else 0L,
            perKeyMetrics = list,
            updatedAt = now
        )
    }

    fun recordAttemptResult(
        context: Context?,
        apiKey: String,
        httpCode: Int,
        endpointLabel: String,
        modelName: String,
        succeeded: Boolean,
        diagnostic: String = ""
    ) {
        if (apiKey.isBlank()) return
        val appCtx = context?.applicationContext ?: context ?: return
        val now = System.currentTimeMillis()
        synchronized(telemetryLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val local = parseTelemetrySummaryJson(prefs.getString(KEY_LOCAL_TELEMETRY_JSON, "").orEmpty(), false)
            val unsynced = parseTelemetrySummaryJson(prefs.getString(KEY_UNSYNCED_DELTAS_JSON, "").orEmpty(), false)

            val nextLocal = applyAttemptToSummary(local, apiKey, httpCode, endpointLabel, modelName, succeeded, diagnostic, now)
            val nextUnsynced = applyAttemptToSummary(unsynced, apiKey, httpCode, endpointLabel, modelName, succeeded, diagnostic, now)

            prefs.edit()
                .putString(KEY_LOCAL_TELEMETRY_JSON, serializeTelemetrySummary(nextLocal).toString())
                .putString(KEY_UNSYNCED_DELTAS_JSON, serializeTelemetrySummary(nextUnsynced).toString())
                .apply()
        }
        if (now - lastStatsSyncAttemptMs >= STATS_SYNC_COOLDOWN_MS) {
            lastStatsSyncAttemptMs = now
            backgroundScope.launch {
                runCatching { syncCloudAiStatsInternal(appCtx) }
            }
        }
    }

    fun getTelemetrySummary(context: Context?): AiTelemetrySummary {
        val appCtx = context?.applicationContext ?: context ?: return AiTelemetrySummary()
        synchronized(telemetryLock) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cloudRaw = prefs.getString(KEY_CLOUD_TELEMETRY_JSON, "").orEmpty()
            val localRaw = prefs.getString(KEY_LOCAL_TELEMETRY_JSON, "").orEmpty()
            val unsyncedRaw = prefs.getString(KEY_UNSYNCED_DELTAS_JSON, "").orEmpty()
            return if (cloudRaw.isNotBlank()) {
                val cloud = parseTelemetrySummaryJson(cloudRaw, isCloudMerged = true)
                val unsynced = parseTelemetrySummaryJson(unsyncedRaw, isCloudMerged = false)
                mergeSummaries(cloud, unsynced).copy(isCloudMerged = true)
            } else {
                parseTelemetrySummaryJson(localRaw, isCloudMerged = false)
            }
        }
    }

    suspend fun refreshCloudAiStats(context: Context?): AiTelemetrySummary = withContext(Dispatchers.IO) {
        val appCtx = context?.applicationContext ?: context ?: return@withContext AiTelemetrySummary()
        syncCloudAiStatsInternal(appCtx)
        getTelemetrySummary(appCtx)
    }

    private suspend fun syncCloudAiStatsInternal(context: Context) {
        statsSyncMutex.withLock {
            if (!NetworkHelper.isOnline(context)) return

            // 1. Primary: Cloudflare D1 /meta/ai_stats (zero Firestore quota)
            val d1Meta = runCatching {
                com.example.data.remote.CloudflareD1AuthClient.fetchAppMeta(DOC_AI_STATS, forceIgnoreEtag = true)
            }.getOrNull()
            val d1Snapshot = d1Meta?.let { meta ->
                runCatching {
                    val d = meta.data
                    val totalReq = d.optLong("totalRequests", 0L)
                    val totalOk = d.optLong("totalSuccesses", 0L)
                    val total429 = d.optLong("totalQuota429s", 0L)
                    val totalErr = d.optLong("totalErrors", 0L)
                    val updated = d.optLong("updatedAt", meta.updatedAt)
                    val perKeyJson = d.optString("keyMetricsJson", "[]")
                    val wrapper = JSONObject().apply {
                        put("totalRequests", totalReq)
                        put("totalSuccesses", totalOk)
                        put("totalQuota429s", total429)
                        put("totalErrors", totalErr)
                        put("updatedAt", updated)
                        put("perKeyMetrics", runCatching { JSONArray(perKeyJson) }.getOrDefault(JSONArray()))
                    }
                    parseTelemetrySummaryJson(wrapper.toString(), isCloudMerged = true)
                }.getOrNull()
            }

            val fsCfg = if (d1Snapshot == null) resolveFirestoreRestConfig(context) else null
            val endpoint = fsCfg?.let { (projectId, apiKey, dbId) ->
                "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_STATS?key=$apiKey"
            }

            val cloudSnapshot = d1Snapshot ?: endpoint?.let { ep ->
                runCatching {
                    val raw = fetchUrlText(ep) ?: return@runCatching null
                    val fields = JSONObject(raw).optJSONObject("fields") ?: return@runCatching null
                    val totalReq = fields.optJSONObject("totalRequests")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val totalOk = fields.optJSONObject("totalSuccesses")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val total429 = fields.optJSONObject("totalQuota429s")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val totalErr = fields.optJSONObject("totalErrors")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val updated = fields.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull() ?: 0L
                    val perKeyJson = fields.optJSONObject("keyMetricsJson")?.optString("stringValue").orEmpty()
                    val wrapper = JSONObject().apply {
                        put("totalRequests", totalReq)
                        put("totalSuccesses", totalOk)
                        put("totalQuota429s", total429)
                        put("totalErrors", totalErr)
                        put("updatedAt", updated)
                        put("perKeyMetrics", runCatching { JSONArray(perKeyJson) }.getOrDefault(JSONArray()))
                    }
                    parseTelemetrySummaryJson(wrapper.toString(), isCloudMerged = true)
                }.getOrNull()
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val unsyncedToPush: AiTelemetrySummary
            val mergedForCloud: AiTelemetrySummary
            synchronized(telemetryLock) {
                unsyncedToPush = parseTelemetrySummaryJson(prefs.getString(KEY_UNSYNCED_DELTAS_JSON, "").orEmpty(), false)
                val base = cloudSnapshot ?: parseTelemetrySummaryJson(prefs.getString(KEY_CLOUD_TELEMETRY_JSON, "").orEmpty(), true)
                mergedForCloud = if (unsyncedToPush.totalRequests > 0L) {
                    mergeSummaries(base, unsyncedToPush).copy(isCloudMerged = true)
                } else {
                    base.copy(isCloudMerged = true)
                }
                prefs.edit().putString(KEY_CLOUD_TELEMETRY_JSON, serializeTelemetrySummary(mergedForCloud).toString()).apply()
            }

            if (unsyncedToPush.totalRequests <= 0L) return

            val serialized = serializeTelemetrySummary(mergedForCloud)
            val perKeyArrStr = serialized.optJSONArray("perKeyMetrics")?.toString().orEmpty().take(48_000)
            val now = System.currentTimeMillis()

            // Primary write: Cloudflare D1
            val d1Data = JSONObject()
                .put("totalRequests", mergedForCloud.totalRequests)
                .put("totalSuccesses", mergedForCloud.totalSuccesses)
                .put("totalQuota429s", mergedForCloud.totalQuota429s)
                .put("totalErrors", mergedForCloud.totalErrors)
                .put("keyMetricsJson", perKeyArrStr)
                .put("updatedAt", now)
            var pushed = runCatching {
                com.example.data.remote.CloudflareD1AuthClient
                    .publishAppMeta(DOC_AI_STATS, d1Data, includeAdminKey = false)
                    .isSuccess
            }.getOrDefault(false)

            // Fallback write: Firestore REST (only if D1 worker route not yet deployed/reachable)
            if (!pushed) {
                val fallbackEp = endpoint ?: resolveFirestoreRestConfig(context)?.let { (projectId, apiKey, dbId) ->
                    "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_STATS?key=$apiKey"
                }
                if (fallbackEp != null) {
                    val fields = JSONObject()
                        .put("totalRequests", JSONObject().put("integerValue", mergedForCloud.totalRequests.toString()))
                        .put("totalSuccesses", JSONObject().put("integerValue", mergedForCloud.totalSuccesses.toString()))
                        .put("totalQuota429s", JSONObject().put("integerValue", mergedForCloud.totalQuota429s.toString()))
                        .put("totalErrors", JSONObject().put("integerValue", mergedForCloud.totalErrors.toString()))
                        .put("keyMetricsJson", JSONObject().put("stringValue", perKeyArrStr))
                        .put("updatedAt", JSONObject().put("integerValue", now.toString()))
                    val body = JSONObject().put("fields", fields).toString()
                    pushed = runCatching {
                        val req = Request.Builder()
                            .url(fallbackEp)
                            .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                            .build()
                        fastHttpClient.newCall(req).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                }
            }

            if (pushed) {
                synchronized(telemetryLock) {
                    prefs.edit()
                        .remove(KEY_UNSYNCED_DELTAS_JSON)
                        .putString(KEY_CLOUD_TELEMETRY_JSON, serializeTelemetrySummary(mergedForCloud.copy(updatedAt = now)).toString())
                        .apply()
                }
            }
        }
    }

    /**
     * Tests every configured key live in Admin dashboard across candidate endpoints
     * (`aiplatform v1`, `aiplatform v1beta1`, `generativelanguage v1beta`) and caches
     * the working route immediately so student chat uses the fastest valid endpoint.
     */
    suspend fun diagnoseAllKeys(context: Context): List<KeyDiagnosticResult> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val disabled = readDisabledKeys(appCtx)
        val keys = getAllConfiguredKeys(appCtx).filter { it !in disabled }
        if (keys.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(6)
        coroutineScope {
            keys.map { key ->
                async {
                    semaphore.withPermit {
                        diagnoseSingleKey(appCtx, key)
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun diagnoseSingleKey(context: Context, rawKey: String): KeyDiagnosticResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val cleanKey = rawKey.trim()
        val keyId = keyHashId(cleanKey)
        val masked = maskKeyPreview(cleanKey)
        val provider = if (cleanKey.startsWith("AQ.")) "Vertex Express" else "Gemini AI"

        val probePayload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", "OK")))
                )
            )
            put("generationConfig", JSONObject().put("maxOutputTokens", 4).put("temperature", 0.0))
        }.toString()

        val cachedRoute = getWorkingRouteForKey(appCtx, cleanKey)
        val baseCandidates = buildList {
            cachedRoute?.first?.let { add(it) }
            add(ENDPOINT_GEMINI_V1BETA)
            add(ENDPOINT_VERTEX_V1)
            if (cleanKey.startsWith("AQ.")) {
                add(ENDPOINT_VERTEX_V1BETA1)
            }
        }.distinct()

        val modelCandidates = buildList {
            cachedRoute?.second?.let { add(it) }
            add("gemini-flash-lite-latest")
            add("gemini-2.5-flash-lite")
            add("gemini-2.5-flash")
            add("gemini-2.0-flash")
        }.distinct()

        val startMs = System.currentTimeMillis()
        var foundWorking = false
        var bestCode = 0
        var bestEndpoint = endpointLabel(baseCandidates.first())
        var bestModel = modelCandidates.first()
        var bestMsg = "Aucune réponse"

        outer@ for (baseUrl in baseCandidates) {
            val epLabel = endpointLabel(baseUrl)
            for (model in modelCandidates) {
                val url = "$baseUrl/$model:generateContent"
                try {
                    val req = Request.Builder()
                        .url(url)
                        .post(probePayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .header("x-goog-api-key", cleanKey)
                        .build()
                    fastHttpClient.newCall(req).execute().use { resp ->
                        val respCode = resp.code
                        if (resp.isSuccessful) {
                            bestCode = respCode
                            bestEndpoint = epLabel
                            bestModel = model
                            foundWorking = true
                            bestMsg = "Opérationnelle ($epLabel • $model)"
                            markKeySucceeded(cleanKey)
                            recordKeyLatency(cleanKey, (System.currentTimeMillis() - startMs).coerceAtLeast(1L))
                            rememberWorkingRouteForKey(appCtx, cleanKey, baseUrl, model)
                            recordAttemptResult(appCtx, cleanKey, respCode, epLabel, model, true, bestMsg)
                            break@outer
                        } else {
                            val errBody = resp.body?.string().orEmpty()
                            val apiErrMsg = runCatching {
                                JSONObject(errBody).optJSONObject("error")?.optString("message", "").orEmpty()
                            }.getOrDefault("")
                            val errDetail = "HTTP $respCode: ${apiErrMsg.ifBlank { resp.message }.take(140)}"
                            if (respCode == 429) {
                                bestCode = 429
                                bestEndpoint = epLabel
                                bestModel = model
                                bestMsg = errDetail
                                markKeyFailed(appCtx, cleanKey, 429)
                                recordAttemptResult(appCtx, cleanKey, 429, epLabel, model, false, bestMsg)
                                break@outer
                            }
                            // Preserve non-404 errors as most informative if no model succeeds
                            if (bestCode == 0 || respCode != 404) {
                                bestCode = respCode
                                bestEndpoint = epLabel
                                bestModel = model
                                bestMsg = errDetail
                            }
                            if (respCode == 401 || respCode == 403) {
                                // Clé non autorisée sur cet endpoint -> essayer l'endpoint suivant
                                continue@outer
                            }
                        }
                    }
                } catch (t: Throwable) {
                    if (bestCode == 0) {
                        bestMsg = t.message?.take(120) ?: "Erreur réseau"
                    }
                }
            }
        }

        if (!foundWorking && bestCode != 429) {
            if (bestCode == 401 || bestCode == 403) {
                markKeyFailed(appCtx, cleanKey, bestCode)
            }
            recordAttemptResult(appCtx, cleanKey, bestCode, bestEndpoint, bestModel, false, bestMsg)
        }

        KeyDiagnosticResult(
            keyId = keyId,
            maskedPreview = masked,
            providerLabel = provider,
            working = foundWorking,
            httpCode = bestCode,
            endpointLabel = bestEndpoint,
            modelName = bestModel,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            diagnosticMessage = bestMsg
        )
    }

    fun prefetchIfNeeded(context: Context?) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        startRealtimeConfigListener(appCtx)
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_LAST_REFRESH_AT, 0L)
        val now = System.currentTimeMillis()
        val forceColdStart = !hasPerformedColdStartRefresh
        if (!forceColdStart && (now - lastAt) < REFRESH_COOLDOWN_MS && !memoryRemoteKeys.isNullOrEmpty()) {
            return
        }
        hasPerformedColdStartRefresh = true
        triggerBackgroundRefresh(appCtx, force = forceColdStart)
    }

    fun startRealtimeConfigListener(context: Context?) {
        if (context == null || aiConfigListener != null || d1AuthoritativeActive) return
        val appCtx = context.applicationContext ?: context
        runCatching {
            ensureFirebaseApp(appCtx)
            val dbId = try {
                appCtx.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            val db = FirebaseFirestore.getInstance(dbId)
            aiConfigListener = db.collection(COLLECTION_META).document(DOC_AI_CONFIG)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Realtime ai_config listener error: ${error.message}")
                        if (!d1AuthoritativeActive) {
                            _cloudSyncStatusFlow.value = CloudSyncStatus(
                                state = CloudSyncState.CLOUD_ERROR,
                                lastError = "Synchronisation secondaire temporairement indisponible"
                            )
                        }
                        runCatching { aiConfigListener?.remove() }
                        aiConfigListener = null
                        return@addSnapshotListener
                    }
                    if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    val keysRaw = snapshot.get("apiKeys")
                    val collected = LinkedHashSet<String>()
                    when (keysRaw) {
                        is List<*> -> keysRaw.mapNotNull { it?.toString()?.trim() }
                            .filter(::isUsableApiKey)
                            .forEach { collected.add(it) }
                        is String -> collected.addAll(parseRemoteKeysPayload(keysRaw).keys)
                    }
                    val disabledRaw = snapshot.get("disabledKeys")
                    val remoteDisabled = when (disabledRaw) {
                        is List<*> -> disabledRaw.mapNotNull { it?.toString()?.trim() }
                            .filter(::isUsableApiKey)
                            .toSet()
                        is String -> splitAndFilterKeys(disabledRaw).toSet()
                        else -> null
                    }
                    val remoteUrl = snapshot.getString("remoteConfigUrl")?.trim().orEmpty()
                    val previous = readCachedRemoteKeys(appCtx)
                    val previousDisabled = readDisabledKeys(appCtx)
                    val merged = collected.toList()
                    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val editor = prefs.edit().putLong(KEY_LAST_REFRESH_AT, System.currentTimeMillis())
                    var changed = false
                    if (merged != previous) {
                        val jsonArr = JSONArray().apply { merged.forEach { put(it) } }.toString()
                        editor.putString(KEY_CACHED_REMOTE_KEYS, jsonArr)
                        memoryRemoteKeys = merged
                        merged.filter { it !in previous }.forEach { newKey ->
                            rejectedSessionKeys.remove(newKey)
                            rateLimitedUntilMs.remove(newKey)
                        }
                        changed = true
                    }
                    if (remoteDisabled != null && remoteDisabled != previousDisabled) {
                        val disabledArr = JSONArray().apply { remoteDisabled.forEach { put(it) } }.toString()
                        editor.putString(KEY_DISABLED_REMOTE_KEYS, disabledArr)
                        memoryDisabledKeys = remoteDisabled
                        changed = true
                    }
                    _cloudSyncStatusFlow.value = CloudSyncStatus(
                        state = CloudSyncState.SYNCED,
                        lastSyncedAtMs = System.currentTimeMillis(),
                        lastError = null,
                        cloudKeysCount = merged.size
                    )
                    if (changed) {
                        _configVersionFlow.value = System.currentTimeMillis()
                    }
                    if (remoteUrl.startsWith("https://")) {
                        editor.putString(KEY_CUSTOM_GITHUB_URL, remoteUrl)
                        memoryCustomUrl = remoteUrl
                    }
                    editor.apply()
                    if (remoteUrl.startsWith("https://")) {
                        triggerBackgroundRefresh(appCtx, force = true)
                    }
                }
        }.onFailure { e ->
            Log.d(TAG, "Realtime ai_config listener deferred: ${e.message}")
        }
    }

    suspend fun refreshIfStale(context: Context?): List<String> = withContext(Dispatchers.IO) {
        if (context == null) return@withContext emptyList()
        val appCtx = context.applicationContext ?: context
        refreshKeysInternal(appCtx, force = false)
    }

    private fun triggerBackgroundRefresh(context: Context?, force: Boolean) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        backgroundScope.launch {
            runCatching {
                refreshKeysInternal(appCtx, force = force)
            }
        }
    }

    suspend fun forceRefreshNow(context: Context?): List<String> = withContext(Dispatchers.IO) {
        if (context == null) return@withContext emptyList()
        val appCtx = context.applicationContext ?: context
        withTimeoutOrNull(4_500L) {
            refreshKeysInternal(appCtx, force = true)
        } ?: getOrderedCandidateKeys(appCtx)
    }

    private suspend fun refreshKeysInternal(context: Context, force: Boolean): List<String> {
        return refreshMutex.withLock {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastAt = prefs.getLong(KEY_LAST_REFRESH_AT, 0L)
            if (!force && (now - lastAt) < REFRESH_COOLDOWN_MS && memoryRemoteKeys != null) {
                return@withLock memoryRemoteKeys.orEmpty()
            }
            if (!NetworkHelper.isOnline(context)) {
                return@withLock readCachedRemoteKeys(context)
            }

            val previousKeys = readCachedRemoteKeys(context)
            val collected = LinkedHashSet<String>()
            var discoveredConfigUrl: String? = null
            var receivedAuthoritativeResponse = false
            var d1HasKeys = false

            // 1. Primary source: Cloudflare D1 private config (/ai-config) — zero Firestore quota & instant invalidation!
            val d1Cfg = runCatching {
                com.example.data.remote.CloudflareD1AuthClient.fetchAiConfig(forceIgnoreEtag = force)
            }.getOrNull()
            if (d1Cfg != null) {
                d1AuthoritativeActive = true
                runCatching { aiConfigListener?.remove() }
                aiConfigListener = null
                if (d1Cfg.notModified && !previousKeys.isEmpty()) {
                    prefs.edit().putLong(KEY_LAST_REFRESH_AT, System.currentTimeMillis()).apply()
                    _cloudSyncStatusFlow.value = CloudSyncStatus(
                        state = CloudSyncState.SYNCED,
                        lastSyncedAtMs = System.currentTimeMillis(),
                        lastError = null,
                        cloudKeysCount = previousKeys.size
                    )
                    return@withLock previousKeys
                }
                if (!d1Cfg.notModified) {
                    receivedAuthoritativeResponse = true
                    if (d1Cfg.keys.isNotEmpty()) {
                        collected.addAll(d1Cfg.keys)
                        d1HasKeys = true
                    }
                    if (d1Cfg.keys.isNotEmpty() || d1Cfg.disabledKeys.isNotEmpty() || d1Cfg.updatedAt > 0L) {
                        val previousDisabled = readDisabledKeys(context)
                        if (d1Cfg.disabledKeys != previousDisabled) {
                            persistDisabledKeys(context, d1Cfg.disabledKeys)
                            _configVersionFlow.value = System.currentTimeMillis()
                        }
                    }
                    if (d1Cfg.remoteConfigUrl.startsWith("https://")) {
                        discoveredConfigUrl = d1Cfg.remoteConfigUrl
                    }
                    if (d1HasKeys || d1Cfg.updatedAt > 0L) {
                        _cloudSyncStatusFlow.value = CloudSyncStatus(
                            state = CloudSyncState.SYNCED,
                            lastSyncedAtMs = System.currentTimeMillis(),
                            lastError = null,
                            cloudKeysCount = d1Cfg.keys.size
                        )
                    }
                }
            }

            // 2. Fallback sources ONLY if D1 is not yet populated or unreachable
            if (!d1HasKeys) {
                val candidateUrls = LinkedHashSet<String>()
                val primaryUrl = getCustomGithubConfigUrl(context)
                if (primaryUrl.startsWith("https://")) {
                    candidateUrls.add(primaryUrl)
                }
                val relayBase = BuildConfig.GITHUB_UPLOAD_RELAY_URL.trim().trimEnd('/')
                if (relayBase.startsWith("https://")) {
                    candidateUrls.add("$relayBase/api-keys.json")
                }

                for (url in candidateUrls) {
                    val body = fetchUrlText(url) ?: continue
                    val parsed = parseRemoteKeysPayload(body)
                    if (parsed.keys.isNotEmpty()) {
                        collected.addAll(parsed.keys)
                    }
                    if (!parsed.remoteConfigUrl.isNullOrBlank()) {
                        discoveredConfigUrl = parsed.remoteConfigUrl
                    }
                }

                val firestoreCfg = fetchFromFirestoreRest(context)
                if (firestoreCfg != null) {
                    receivedAuthoritativeResponse = true
                    if (firestoreCfg.keys.isNotEmpty()) {
                        collected.addAll(firestoreCfg.keys)
                    }
                    if (firestoreCfg.hasDisabledField) {
                        persistDisabledKeys(context, firestoreCfg.disabledKeys)
                    }
                    val fsUrl = firestoreCfg.remoteConfigUrl
                    if (!fsUrl.isNullOrBlank() && fsUrl != primaryUrl && fsUrl.startsWith("https://")) {
                        discoveredConfigUrl = fsUrl
                        if (fsUrl !in candidateUrls) {
                            val extraBody = fetchUrlText(fsUrl)
                            if (extraBody != null) {
                                collected.addAll(parseRemoteKeysPayload(extraBody).keys)
                            }
                        }
                    }
                }
            }

            val editor = prefs.edit().putLong(KEY_LAST_REFRESH_AT, System.currentTimeMillis())

            val mergedList = collected.toList()
            if (mergedList.isNotEmpty() || (receivedAuthoritativeResponse && (!d1AuthoritativeActive || d1Cfg?.updatedAt ?: 0L > 0L))) {
                val jsonArr = JSONArray().apply { mergedList.forEach { put(it) } }.toString()
                editor.putString(KEY_CACHED_REMOTE_KEYS, jsonArr)
                memoryRemoteKeys = mergedList

                val newlyAdded = mergedList.filter { it !in previousKeys }
                if (newlyAdded.isNotEmpty() || mergedList != previousKeys) {
                    _configVersionFlow.value = System.currentTimeMillis()
                }
                newlyAdded.forEach { newKey ->
                    rejectedSessionKeys.remove(newKey)
                    rateLimitedUntilMs.remove(newKey)
                }
            }

            if (!discoveredConfigUrl.isNullOrBlank() &&
                prefs.getString(KEY_CUSTOM_GITHUB_URL, "").isNullOrBlank()
            ) {
                editor.putString(KEY_CUSTOM_GITHUB_URL, discoveredConfigUrl)
                memoryCustomUrl = discoveredConfigUrl
            }
            editor.apply()

            if (mergedList.isNotEmpty()) mergedList else previousKeys
        }
    }

    private fun fetchUrlText(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json, text/plain, */*")
                .header("Cache-Control", "no-cache")
                .build()
            fastHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    resp.body?.string()
                } else {
                    null
                }
            }
        } catch (e: Throwable) {
            Log.d(TAG, "Remote fetch skipped for $url: ${e.message}")
            null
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

    private fun fetchFromFirestoreRest(context: Context): ParsedRemoteConfig? {
        val (projectId, apiKey, dbId) = resolveFirestoreRestConfig(context) ?: return null
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_CONFIG?key=$apiKey"
        return fetchFromFirestoreRestAtUrl(endpoint)
    }

    internal fun fetchFromFirestoreRestAtUrl(endpoint: String): ParsedRemoteConfig? {
        return try {
            val req = Request.Builder()
                .url(endpoint)
                .get()
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()
            fastHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty()
                    val parsed = parseFirestoreAiConfigDocument(JSONObject(raw))
                    _cloudSyncStatusFlow.value = CloudSyncStatus(
                        state = CloudSyncState.SYNCED,
                        lastSyncedAtMs = System.currentTimeMillis(),
                        lastError = null,
                        cloudKeysCount = parsed.keys.size
                    )
                    parsed
                } else {
                    if (resp.code == 401 || resp.code == 403) {
                        _cloudSyncStatusFlow.value = CloudSyncStatus(
                            state = CloudSyncState.CLOUD_ERROR,
                            lastError = "Firestore HTTP ${resp.code} (vérifiez firestore.rules)"
                        )
                    } else if (resp.code == 429) {
                        _cloudSyncStatusFlow.value = CloudSyncStatus(
                            state = CloudSyncState.CLOUD_ERROR,
                            lastError = "Quota Firestore temporairement saturé (HTTP 429) — api-keys.json GitHub reste actif."
                        )
                    }
                    null
                }
            }
        } catch (e: Throwable) {
            Log.d(TAG, "Firestore REST fetch skipped: ${e.message}")
            null
        }
    }

    internal fun buildFirestoreAiConfigDocumentJson(
        cleanKeys: List<String>,
        disabledKeys: Set<String>,
        remoteConfigUrl: String,
        updatedAt: Long
    ): JSONObject {
        fun stringArrayValue(items: Iterable<String>): JSONObject {
            val vals = JSONArray()
            items.forEach { item ->
                vals.put(JSONObject().put("stringValue", item))
            }
            return JSONObject().put("arrayValue", JSONObject().put("values", vals))
        }
        val fields = JSONObject()
            .put("apiKeys", stringArrayValue(cleanKeys))
            .put("disabledKeys", stringArrayValue(disabledKeys))
            .put("remoteConfigUrl", JSONObject().put("stringValue", remoteConfigUrl))
            .put("updatedAt", JSONObject().put("integerValue", updatedAt.toString()))
        return JSONObject().put("fields", fields)
    }

    internal fun patchAiConfigToFirestoreRestUrl(
        endpoint: String,
        cleanKeys: List<String>,
        disabledKeys: Set<String>,
        remoteConfigUrl: String,
        updatedAt: Long
    ): Result<Unit> {
        return try {
            val payload = buildFirestoreAiConfigDocumentJson(
                cleanKeys = cleanKeys,
                disabledKeys = disabledKeys,
                remoteConfigUrl = remoteConfigUrl,
                updatedAt = updatedAt
            ).toString()
            val req = Request.Builder()
                .url(endpoint)
                .patch(payload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                .header("Accept", "application/json")
                .build()
            fastHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val body = resp.body?.string().orEmpty().take(180)
                    Result.failure(IllegalStateException("Firestore HTTP ${resp.code}: $body"))
                }
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun setKeyEnabled(
        context: Context,
        rawKey: String,
        enabled: Boolean
    ): Result<Int> {
        val clean = rawKey.trim()
        if (!isUsableApiKey(clean)) {
            return Result.failure(IllegalArgumentException("Clé API invalide."))
        }
        val currentDisabled = readDisabledKeys(context).toMutableSet()
        if (enabled) {
            currentDisabled.remove(clean)
            rejectedSessionKeys.remove(clean)
            rateLimitedUntilMs.remove(clean)
        } else {
            currentDisabled.add(clean)
        }
        val remoteKeys = readCachedRemoteKeys(context)
        return publishCloudAiConfigInternal(
            context = context,
            cleanKeys = remoteKeys,
            disabledKeys = currentDisabled,
            remoteConfigUrl = getCustomGithubConfigUrl(context),
            allowEmptyRemoteKeys = true
        )
    }

    suspend fun deleteConfiguredKey(
        context: Context,
        rawKey: String
    ): Result<Int> {
        val clean = rawKey.trim()
        val remoteKeys = readCachedRemoteKeys(context).toMutableList()
        remoteKeys.removeAll { it == clean }
        val currentDisabled = readDisabledKeys(context).toMutableSet()
        val builtInKey = try {
            com.example.BuildConfig.GEMINI_API_KEY.trim()
        } catch (_: Throwable) {
            ""
        }
        if (builtInKey.isNotBlank() && clean == builtInKey) {
            // Clé intégrée dans BuildConfig : on la désactive côté Cloud pour bloquer son utilisation
            currentDisabled.add(clean)
        } else {
            // Clé distante ou déjà désactivée : suppression complète de la liste active et désactivée
            currentDisabled.remove(clean)
        }
        rejectedSessionKeys.remove(clean)
        rateLimitedUntilMs.remove(clean)
        return publishCloudAiConfigInternal(
            context = context,
            cleanKeys = remoteKeys,
            disabledKeys = currentDisabled,
            remoteConfigUrl = getCustomGithubConfigUrl(context),
            allowEmptyRemoteKeys = true
        )
    }

    suspend fun addConfiguredKey(
        context: Context,
        rawKeyInput: String
    ): Result<Int> {
        val added = splitAndFilterKeys(rawKeyInput)
        if (added.isEmpty()) {
            return Result.failure(IllegalArgumentException("Clé API invalide (longueur ou format incorrect)."))
        }
        val merged = (readCachedRemoteKeys(context) + added).distinct()
        val disabled = readDisabledKeys(context).toMutableSet().apply { removeAll(added.toSet()) }
        added.forEach {
            rejectedSessionKeys.remove(it)
            rateLimitedUntilMs.remove(it)
        }
        return publishCloudAiConfigInternal(
            context = context,
            cleanKeys = merged,
            disabledKeys = disabled,
            remoteConfigUrl = getCustomGithubConfigUrl(context),
            allowEmptyRemoteKeys = true
        )
    }

    suspend fun publishCloudAiConfig(
        context: Context,
        rawKeysInput: String,
        remoteConfigUrl: String
    ): Result<Int> {
        val cleanKeys = splitAndFilterKeys(rawKeysInput)
        val existingDisabled = readDisabledKeys(context).filter { it in cleanKeys }.toSet()
        return publishCloudAiConfigInternal(
            context = context,
            cleanKeys = cleanKeys,
            disabledKeys = existingDisabled,
            remoteConfigUrl = remoteConfigUrl,
            allowEmptyRemoteKeys = false
        )
    }

    suspend fun syncRemoteConfigUrlNow(
        context: Context,
        urlInput: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cleanUrl = urlInput.trim()
        if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("L'URL distante doit commencer par https://"))
        }
        val appCtx = context.applicationContext ?: context
        setCustomGithubConfigUrl(appCtx, cleanUrl)
        if (cleanUrl.isBlank()) {
            publishCloudAiConfigInternal(
                context = appCtx,
                cleanKeys = readCachedRemoteKeys(appCtx),
                disabledKeys = readDisabledKeys(appCtx),
                remoteConfigUrl = "",
                allowEmptyRemoteKeys = true
            )
            return@withContext Result.success(getOrderedCandidateKeys(appCtx).size)
        }
        if (!NetworkHelper.isOnline(appCtx)) {
            return@withContext Result.failure(IllegalStateException("URL enregistrée, mais appareil hors ligne pour synchroniser."))
        }
        val body = fetchUrlText(cleanUrl)
            ?: return@withContext Result.failure(IllegalStateException("Impossible de joindre l'URL distante configurée."))
        val parsed = parseRemoteKeysPayload(body)
        val merged = (readCachedRemoteKeys(appCtx) + parsed.keys).distinct()
        val disabled = readDisabledKeys(appCtx).toMutableSet().apply { removeAll(parsed.keys.toSet()) }
        parsed.keys.forEach { k ->
            rejectedSessionKeys.remove(k)
            rateLimitedUntilMs.remove(k)
        }
        publishCloudAiConfigInternal(
            context = appCtx,
            cleanKeys = merged,
            disabledKeys = disabled,
            remoteConfigUrl = cleanUrl,
            allowEmptyRemoteKeys = true
        )
        Result.success(parsed.keys.size)
    }

    suspend fun republishAndVerifyCloudConfig(context: Context): Result<CloudSyncStatus> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        if (!NetworkHelper.isOnline(appCtx)) {
            val status = CloudSyncStatus(
                state = CloudSyncState.OFFLINE_LOCAL_ONLY,
                lastError = "Appareil hors ligne : impossible de publier vers le Cloud."
            )
            _cloudSyncStatusFlow.value = status
            return@withContext Result.failure(IllegalStateException(status.lastError))
        }
        publishCloudAiConfigInternal(
            context = appCtx,
            cleanKeys = readCachedRemoteKeys(appCtx),
            disabledKeys = readDisabledKeys(appCtx),
            remoteConfigUrl = getCustomGithubConfigUrl(appCtx),
            allowEmptyRemoteKeys = true
        )
        val d1Verified = runCatching {
            com.example.data.remote.CloudflareD1AuthClient.fetchAiConfig(forceIgnoreEtag = true)
        }.getOrNull()
        if (d1Verified != null && !d1Verified.notModified) {
            d1AuthoritativeActive = true
            val verifiedStatus = CloudSyncStatus(
                state = CloudSyncState.SYNCED,
                lastSyncedAtMs = System.currentTimeMillis(),
                lastError = null,
                cloudKeysCount = d1Verified.keys.size
            )
            _cloudSyncStatusFlow.value = verifiedStatus
            return@withContext Result.success(verifiedStatus)
        }
        val verified = fetchFromFirestoreRest(appCtx)
        val currentStatus = _cloudSyncStatusFlow.value
        if (currentStatus.state == CloudSyncState.SYNCED && verified != null) {
            Result.success(currentStatus)
        } else {
            Result.failure(
                IllegalStateException(
                    currentStatus.lastError ?: "Impossible de confirmer la lecture dans le Cloud (D1 / Firestore)."
                )
            )
        }
    }

    private suspend fun publishCloudAiConfigInternal(
        context: Context,
        cleanKeys: List<String>,
        disabledKeys: Set<String>,
        remoteConfigUrl: String,
        allowEmptyRemoteKeys: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cleanUrl = remoteConfigUrl.trim()
        if (!allowEmptyRemoteKeys && cleanKeys.isEmpty() && !cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(Exception("Ajoutez au moins une clé API valide ou une URL HTTPS (api-keys.json)."))
        }

        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val arrJson = JSONArray().apply { cleanKeys.forEach { put(it) } }.toString()
        editor.putString(KEY_CACHED_REMOTE_KEYS, arrJson)
        memoryRemoteKeys = cleanKeys
        persistDisabledKeys(appCtx, disabledKeys)
        clearSessionHealth()
        editor.putString(KEY_CUSTOM_GITHUB_URL, cleanUrl)
        memoryCustomUrl = cleanUrl.ifBlank { BuildConfig.GITHUB_API_CONFIG_URL.trim() }
        val now = System.currentTimeMillis()
        editor.putLong(KEY_LAST_REFRESH_AT, now)
        editor.apply()
        _configVersionFlow.value = now

        if (!NetworkHelper.isOnline(appCtx)) {
            _cloudSyncStatusFlow.value = CloudSyncStatus(
                state = CloudSyncState.OFFLINE_LOCAL_ONLY,
                lastSyncedAtMs = _cloudSyncStatusFlow.value.lastSyncedAtMs,
                lastError = "Enregistré sur cet appareil (hors ligne — en attente de réseau).",
                cloudKeysCount = cleanKeys.size
            )
            return@withContext Result.success(getOrderedCandidateKeys(appCtx).size)
        }

        // 1. Primary publish to Cloudflare D1 (instant sync to all phones, zero Firestore quota!)
        val d1PublishRes = runCatching {
            com.example.data.remote.CloudflareD1AuthClient.publishAiConfig(
                cleanKeys = cleanKeys,
                disabledKeys = disabledKeys,
                remoteConfigUrl = cleanUrl,
                updatedAt = now
            )
        }.getOrElse { Result.failure(it) }
        val d1Succeeded = d1PublishRes.isSuccess
        if (d1Succeeded) {
            d1AuthoritativeActive = true
            runCatching { aiConfigListener?.remove() }
            aiConfigListener = null
        }

        val disabledList = disabledKeys.toList()
        val data = mapOf(
            "apiKeys" to cleanKeys,
            "disabledKeys" to disabledList,
            "remoteConfigUrl" to cleanUrl,
            "updatedAt" to now
        )

        var sdkError: Throwable? = null
        val sdkSucceeded = try {
            ensureFirebaseApp(appCtx)
            val dbId = try {
                appCtx.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            val db = FirebaseFirestore.getInstance(dbId)
            val completed = withTimeoutOrNull(4_000L) {
                db.collection(COLLECTION_META).document(DOC_AI_CONFIG)
                    .set(data)
                    .await()
                true
            }
            completed == true
        } catch (t: Throwable) {
            sdkError = t
            false
        }

        var fsSucceeded = sdkSucceeded
        var cloudErrorMsg: String? = d1PublishRes.exceptionOrNull()?.message ?: sdkError?.message

        if (!fsSucceeded && !d1Succeeded) {
            val restCfg = resolveFirestoreRestConfig(appCtx)
            if (restCfg != null) {
                val (projectId, apiKey, dbId) = restCfg
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_CONFIG?key=$apiKey"
                val restRes = patchAiConfigToFirestoreRestUrl(
                    endpoint = endpoint,
                    cleanKeys = cleanKeys,
                    disabledKeys = disabledKeys,
                    remoteConfigUrl = cleanUrl,
                    updatedAt = now
                )
                if (restRes.isSuccess) {
                    fsSucceeded = true
                    cloudErrorMsg = null
                } else {
                    cloudErrorMsg = listOfNotNull(
                        d1PublishRes.exceptionOrNull()?.message,
                        restRes.exceptionOrNull()?.message
                    ).joinToString(" | ").ifBlank { cloudErrorMsg }
                }
            }
        }

        if (d1Succeeded || fsSucceeded) {
            _cloudSyncStatusFlow.value = CloudSyncStatus(
                state = CloudSyncState.SYNCED,
                lastSyncedAtMs = now,
                lastError = null,
                cloudKeysCount = cleanKeys.size
            )
        } else {
            Log.w(TAG, "Cloud ai_config publish failed: $cloudErrorMsg")
            _cloudSyncStatusFlow.value = CloudSyncStatus(
                state = CloudSyncState.CLOUD_ERROR,
                lastSyncedAtMs = _cloudSyncStatusFlow.value.lastSyncedAtMs,
                lastError = cloudErrorMsg?.take(180) ?: "Échec de publication vers le Cloud.",
                cloudKeysCount = cleanKeys.size
            )
        }

        Result.success(getOrderedCandidateKeys(appCtx).size)
    }
}
