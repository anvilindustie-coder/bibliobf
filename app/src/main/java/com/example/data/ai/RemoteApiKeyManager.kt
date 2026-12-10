package com.example.data.ai

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.util.FIREBASE_FALLBACK_API_KEY
import com.example.util.FIREBASE_FALLBACK_PROJECT_ID
import com.example.util.NetworkHelper
import com.example.util.ensureFirebaseApp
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages Gemini / Vertex Express API keys with:
 * 1) Zero-latency synchronous reads from memory + SharedPreferences (<1 ms).
 * 2) Non-blocking background sync from GitHub (api-keys.json / raw URL) and Firestore (`bibliobf_meta/ai_config`)
 *    so keys can be updated remotely at any time without rebuilding or updating the APK.
 * 3) Automatic instant failover & cooldowns on 401/403/429 responses.
 */
object RemoteApiKeyManager {

    private const val TAG = "RemoteApiKeyMgr"
    private const val PREFS_NAME = "bibliobf_remote_ai_keys"
    private const val KEY_CACHED_REMOTE_KEYS = "cached_remote_keys_json"
    private const val KEY_CUSTOM_GITHUB_URL = "custom_github_api_config_url"
    private const val KEY_LAST_REFRESH_AT = "last_refresh_at_ms"

    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOC_AI_CONFIG = "ai_config"
    private const val DEFAULT_FIRESTORE_DB_ID = "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"

    private const val REFRESH_COOLDOWN_MS = 30L * 60L * 1000L // 30 minutes
    private const val RATE_LIMIT_COOLDOWN_MS = 60L * 1000L // 60 seconds for HTTP 429
    private const val NETWORK_TIMEOUT_SEC = 4L

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()

    @Volatile
    private var memoryRemoteKeys: List<String>? = null

    @Volatile
    private var memoryCustomUrl: String? = null

    private val rejectedSessionKeys = ConcurrentHashMap.newKeySet<String>()
    private val rateLimitedUntilMs = ConcurrentHashMap<String, Long>()

    data class KeyHealthInfo(
        val rawKey: String,
        val maskedPreview: String,
        val providerLabel: String,
        val status: KeyStatus
    )

    enum class KeyStatus {
        ACTIVE,
        COOLDOWN_429,
        REJECTED
    }

    private val fastHttpClient: OkHttpClient by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(NETWORK_TIMEOUT_SEC, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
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
        val remoteConfigUrl: String? = null
    )

    internal fun parseRemoteKeysPayload(rawBody: String, depth: Int = 0): ParsedRemoteConfig {
        val trimmed = rawBody.trim()
        if (trimmed.isBlank() || depth > 2) return ParsedRemoteConfig(emptyList())

        val collected = LinkedHashSet<String>()
        var nextUrl: String? = null

        // 1) JSON array: ["key1", "key2"]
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

        // 2) JSON object: { "keys": [...], "apiKeys": [...], "keys_b64": "...", "remoteConfigUrl": "..." }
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

        // 3) Plain text lines / comma-separated fallback
        collected.addAll(splitAndFilterKeys(trimmed))
        return ParsedRemoteConfig(collected.toList(), nextUrl)
    }

    internal fun parseFirestoreAiConfigDocument(docJson: JSONObject): ParsedRemoteConfig {
        val fields = docJson.optJSONObject("fields") ?: return ParsedRemoteConfig(emptyList())
        val collected = LinkedHashSet<String>()

        fun extractArrayOrString(fieldName: String) {
            val fieldObj = fields.optJSONObject(fieldName) ?: return
            val str = fieldObj.optString("stringValue", "").trim()
            if (str.isNotEmpty()) {
                if (str.startsWith("[") || str.startsWith("{")) {
                    collected.addAll(parseRemoteKeysPayload(str).keys)
                } else {
                    collected.addAll(splitAndFilterKeys(str))
                }
            }
            val arrValues = fieldObj.optJSONObject("arrayValue")?.optJSONArray("values")
            if (arrValues != null) {
                for (i in 0 until arrValues.length()) {
                    val v = arrValues.optJSONObject(i)?.optString("stringValue", "")?.trim().orEmpty()
                    if (isUsableApiKey(v)) collected.add(v)
                }
            }
        }

        extractArrayOrString("apiKeys")
        extractArrayOrString("keys")
        extractArrayOrString("geminiApiKeys")
        extractArrayOrString("primaryKey")
        extractArrayOrString("backupKey")

        val remoteUrl = fields.optJSONObject("remoteConfigUrl")
            ?.optString("stringValue", "")
            ?.trim()
            ?.takeIf { it.startsWith("https://") }

        return ParsedRemoteConfig(collected.toList(), remoteUrl)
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

    /**
     * Returns all candidate keys ordered by health and freshness (<1ms, zero network I/O):
     * - Healthy remote keys (GitHub / Firestore)
     * - Healthy BuildConfig key(s)
     * - Keys currently in 429 cooldown (last resort if no healthy key remains)
     * Rejected (401/403) keys are excluded for this session.
     */
    fun getOrderedCandidateKeys(
        context: Context?,
        nowMillis: Long = System.currentTimeMillis()
    ): List<String> {
        val remoteKeys = readCachedRemoteKeys(context)
        val buildKeys = splitAndFilterKeys(BuildConfig.GEMINI_API_KEY)

        val combined = LinkedHashSet<String>()
        // Remote keys come first so live GitHub/Firestore edits override stale baked keys immediately
        combined.addAll(remoteKeys)
        combined.addAll(buildKeys)

        val healthy = mutableListOf<String>()
        val coolingDown = mutableListOf<String>()

        for (key in combined) {
            if (rejectedSessionKeys.contains(key)) continue
            val blockedUntil = rateLimitedUntilMs[key] ?: 0L
            if (blockedUntil > nowMillis) {
                coolingDown.add(key)
            } else {
                healthy.add(key)
            }
        }
        return healthy + coolingDown
    }

    fun getKeyHealthStatus(
        context: Context?,
        nowMillis: Long = System.currentTimeMillis()
    ): List<KeyHealthInfo> {
        val remoteKeys = readCachedRemoteKeys(context)
        val buildKeys = splitAndFilterKeys(BuildConfig.GEMINI_API_KEY)
        val allKeys = (remoteKeys + buildKeys).distinct()

        return allKeys.map { key ->
            val masked = if (key.length > 12) {
                "${key.take(6)}...${key.takeLast(4)}"
            } else {
                "***${key.takeLast(4)}"
            }
            val provider = if (key.startsWith("AQ.")) "Vertex Express" else "Gemini AI"
            val status = when {
                rejectedSessionKeys.contains(key) -> KeyStatus.REJECTED
                (rateLimitedUntilMs[key] ?: 0L) > nowMillis -> KeyStatus.COOLDOWN_429
                else -> KeyStatus.ACTIVE
            }
            KeyHealthInfo(
                rawKey = key,
                maskedPreview = masked,
                providerLabel = provider,
                status = status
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
        memoryCustomUrl = null
    }

    fun prefetchIfNeeded(context: Context?) {
        if (context == null) return
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_LAST_REFRESH_AT, 0L)
        val now = System.currentTimeMillis()
        if (now - lastAt < REFRESH_COOLDOWN_MS && !memoryRemoteKeys.isNullOrEmpty()) {
            return
        }
        triggerBackgroundRefresh(appCtx, force = false)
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

    /**
     * Immediately fetches remote keys (GitHub + Firestore) with a short timeout.
     * Called ONLY on demand when existing keys are exhausted or invalid, or from Admin UI.
     */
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

            // 1) Fetch from configured GitHub raw / relay URL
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

            // 2) Fetch from Firestore `bibliobf_meta/ai_config` via lightweight REST (immune to gRPC hangs)
            val firestoreCfg = fetchFromFirestoreRest(context)
            if (firestoreCfg != null) {
                receivedAuthoritativeResponse = true
                if (firestoreCfg.keys.isNotEmpty()) {
                    collected.addAll(firestoreCfg.keys)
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

            // Update timestamp regardless of emptiness so we don't spam offline/404 endpoints every second
            val editor = prefs.edit().putLong(KEY_LAST_REFRESH_AT, System.currentTimeMillis())

            val mergedList = collected.toList()
            if (mergedList.isNotEmpty() || receivedAuthoritativeResponse) {
                val jsonArr = JSONArray().apply { mergedList.forEach { put(it) } }.toString()
                editor.putString(KEY_CACHED_REMOTE_KEYS, jsonArr)
                memoryRemoteKeys = mergedList

                // Any newly introduced key shouldn't remain blocked if list rotated remotely
                val newlyAdded = mergedList.filter { it !in previousKeys }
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
            val apiKey = app?.options?.apiKey?.trim()?.takeIf { it.isNotBlank() }
                ?: FIREBASE_FALLBACK_API_KEY
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            Triple(projectId, apiKey, dbId)
        } catch (_: Throwable) {
            Triple(FIREBASE_FALLBACK_PROJECT_ID, FIREBASE_FALLBACK_API_KEY, DEFAULT_FIRESTORE_DB_ID)
        }
    }

    private fun fetchFromFirestoreRest(context: Context): ParsedRemoteConfig? {
        val (projectId, apiKey, dbId) = resolveFirestoreRestConfig(context) ?: return null
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_CONFIG?key=$apiKey"
        val raw = fetchUrlText(endpoint) ?: return null
        return runCatching {
            parseFirestoreAiConfigDocument(JSONObject(raw))
        }.getOrNull()
    }

    /**
     * Allows the admin to save API keys or a custom GitHub raw URL directly to Firestore `bibliobf_meta/ai_config`
     * so every installed user app picks it up automatically without an APK update.
     */
    suspend fun publishCloudAiConfig(
        context: Context,
        rawKeysInput: String,
        remoteConfigUrl: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cleanKeys = splitAndFilterKeys(rawKeysInput)
        val cleanUrl = remoteConfigUrl.trim()
        if (cleanKeys.isEmpty() && !cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(Exception("Ajoutez au moins une clé API valide ou une URL HTTPS (api-keys.json)."))
        }

        // Apply immediately on this device too
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val arrJson = JSONArray().apply { cleanKeys.forEach { put(it) } }.toString()
        editor.putString(KEY_CACHED_REMOTE_KEYS, arrJson)
        memoryRemoteKeys = cleanKeys
        clearSessionHealth()
        editor.putString(KEY_CUSTOM_GITHUB_URL, cleanUrl)
        memoryCustomUrl = cleanUrl.ifBlank { BuildConfig.GITHUB_API_CONFIG_URL.trim() }
        editor.putLong(KEY_LAST_REFRESH_AT, System.currentTimeMillis())
        editor.apply()

        val now = System.currentTimeMillis()
        val data = mapOf(
            "apiKeys" to cleanKeys,
            "remoteConfigUrl" to cleanUrl,
            "updatedAt" to now
        )

        // 1) Try Firestore SDK
        try {
            val dbId = try {
                appCtx.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { DEFAULT_FIRESTORE_DB_ID }
            val db = FirebaseFirestore.getInstance(dbId)
            val ok = withTimeoutOrNull(5_000L) {
                db.collection(COLLECTION_META).document(DOC_AI_CONFIG)
                    .set(data, SetOptions.merge())
                    .await()
                true
            } == true
            if (ok) {
                if (cleanUrl.startsWith("https://")) forceRefreshNow(appCtx)
                return@withContext Result.success(getOrderedCandidateKeys(appCtx).size)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firestore SDK ai_config write failed: ${e.message}")
        }

        // 2) REST PATCH fallback
        val (projectId, apiKey, dbId) = resolveFirestoreRestConfig(appCtx)
            ?: return@withContext Result.failure(Exception("Configuration Firestore indisponible."))
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOC_AI_CONFIG?key=$apiKey"
        val valuesArr = JSONArray().apply {
            cleanKeys.forEach { k -> put(JSONObject().put("stringValue", k)) }
        }
        val fields = JSONObject()
            .put("apiKeys", JSONObject().put("arrayValue", JSONObject().put("values", valuesArr)))
            .put("remoteConfigUrl", JSONObject().put("stringValue", cleanUrl))
            .put("updatedAt", JSONObject().put("integerValue", now.toString()))
        val body = JSONObject().put("fields", fields).toString()

        try {
            val req = Request.Builder()
                .url(endpoint)
                .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                .build()
            fastHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    if (cleanUrl.startsWith("https://")) forceRefreshNow(appCtx)
                    return@withContext Result.success(getOrderedCandidateKeys(appCtx).size)
                }
            }
        } catch (_: Throwable) {
        }

        try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                if (cleanUrl.startsWith("https://")) forceRefreshNow(appCtx)
                return@withContext Result.success(getOrderedCandidateKeys(appCtx).size)
            }
        } catch (_: Throwable) {
        }

        Result.failure(Exception("Enregistré sur cet appareil, mais échec d'envoi vers Firestore (vérifiez les règles ou la connexion)."))
    }
}
