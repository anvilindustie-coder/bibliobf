package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val hasUpdate: Boolean,
    val latestVersionCode: Int,
    val latestVersionName: String,
    val releaseNotes: String,
    val playStoreUrl: String,
    val updatedAtMillis: Long = 0L
)

object AppUpdateChecker {
    private const val TAG = "AppUpdateChecker"
    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOCUMENT_VERSION = "app_version"
    private const val PREFS_NAME = "bibliobf_app_updates"
    private const val KEY_DISMISSED_VERSION = "dismissed_version_code"
    private const val KEY_DISMISSED_AT = "dismissed_at_ms"
    private const val KEY_DISMISSED_UPDATED_AT = "dismissed_updated_at_ms"
    private const val DISMISS_COOLDOWN_MS = 12 * 60 * 60 * 1000L // 12 heures

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _liveUpdateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val liveUpdateInfo: StateFlow<AppUpdateInfo?> = _liveUpdateInfo.asStateFlow()

    @Volatile
    private var realtimeListener: ListenerRegistration? = null

    @Volatile
    private var d1AuthoritativeActive: Boolean = false

    @Volatile
    private var lastCheckAttemptMs: Long = 0L

    private val restClient by lazy {
        OkHttpClient.Builder()
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val restHttp11Client by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    internal fun evaluateShouldPrompt(
        remoteCode: Int,
        currentCode: Int,
        dismissedVersionCode: Int,
        dismissedAtMillis: Long,
        nowMillis: Long,
        remoteUpdatedAtMillis: Long = 0L,
        dismissedUpdatedAtMillis: Long = 0L
    ): Boolean {
        if (remoteCode <= currentCode) return false
        // If admin explicitly republished/updated the version notice after the user dismissed it, prompt again
        if (remoteUpdatedAtMillis > 0L && remoteUpdatedAtMillis > dismissedUpdatedAtMillis) {
            return true
        }
        if (dismissedVersionCode >= remoteCode && (nowMillis - dismissedAtMillis) < DISMISS_COOLDOWN_MS) {
            return false
        }
        return true
    }

    private fun resolveFirestore(context: Context): FirebaseFirestore? {
        return try {
            ensureFirebaseApp(context)
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53" }
            if (dbId.isNotBlank()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                null
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firestore resolve warning: ${e.message}")
            null
        }
    }

    private fun resolveRestConfig(context: Context): Triple<String, String, String>? {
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
            }.ifBlank { "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53" }
            Triple(projectId, apiKey, dbId)
        } catch (_: Throwable) {
            null
        }
    }

    private fun executeRestGet(endpoint: String): String? {
        for (client in listOf(restHttp11Client, restClient)) {
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return resp.body?.string()
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream?.bufferedReader()?.use { it.readText() } else null
            conn.disconnect()
            body
        } catch (_: Throwable) {
            null
        }
    }

    private fun sanitizePlayStoreUrl(rawUrl: String?, packageName: String): String {
        val defaultUrl = "https://play.google.com/store/apps/details?id=$packageName"
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isBlank() || !clean.startsWith("https://play.google.com/")) {
            return defaultUrl
        }
        val idMatch = Regex("""[?&]id=([^&]+)""").find(clean)?.groupValues?.getOrNull(1)
        if (idMatch.isNullOrBlank() || (idMatch.contains("bibliobf", ignoreCase = true) && idMatch != packageName)) {
            return defaultUrl
        }
        return clean
    }

    private fun fetchViaD1(context: Context, forceIgnoreEtag: Boolean = false): AppUpdateInfo? {
        val meta = runCatching {
            com.example.data.remote.CloudflareD1AuthClient.fetchAppMeta(
                metaKey = DOCUMENT_VERSION,
                forceIgnoreEtag = forceIgnoreEtag
            )
        }.getOrNull() ?: return null

        d1AuthoritativeActive = true
        runCatching { realtimeListener?.remove() }
        realtimeListener = null

        if (meta.notModified) {
            return _liveUpdateInfo.value ?: AppUpdateInfo(
                hasUpdate = false,
                latestVersionCode = BuildConfig.VERSION_CODE,
                latestVersionName = BuildConfig.VERSION_NAME,
                releaseNotes = "",
                playStoreUrl = "https://play.google.com/store/apps/details?id=${context.packageName}"
            )
        }

        val data = meta.data
        val remoteCode = data.optInt("latestVersionCode", -1)
        if (remoteCode <= 0) return null
        val remoteName = data.optString("latestVersionName").trim()
            .takeIf { it.isNotBlank() } ?: "1.0.$remoteCode"
        val notes = data.optString("releaseNotes").trim()
            .takeIf { it.isNotBlank() } ?: "Nouvelles améliorations et corrections."
        val url = sanitizePlayStoreUrl(data.optString("playStoreUrl"), context.packageName)
        val updatedAt = data.optLong("updatedAt", meta.updatedAt)

        return AppUpdateInfo(
            hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
            latestVersionCode = remoteCode,
            latestVersionName = remoteName,
            releaseNotes = notes,
            playStoreUrl = url,
            updatedAtMillis = updatedAt
        )
    }

    private fun fetchViaRest(context: Context): AppUpdateInfo? {
        val (projectId, apiKey, dbId) = resolveRestConfig(context) ?: return null
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOCUMENT_VERSION?key=$apiKey"
        val raw = executeRestGet(endpoint) ?: return null
        return try {
            val json = JSONObject(raw)
            val fields = json.optJSONObject("fields") ?: return null
            val codeObj = fields.optJSONObject("latestVersionCode") ?: return null
            val remoteCode = codeObj.optString("integerValue").toIntOrNull()
                ?: codeObj.optInt("integerValue", -1)
            if (remoteCode <= 0) return null

            val remoteName = fields.optJSONObject("latestVersionName")?.optString("stringValue")
                ?.takeIf { it.isNotBlank() } ?: "1.0.$remoteCode"
            val notes = fields.optJSONObject("releaseNotes")?.optString("stringValue")
                ?.takeIf { it.isNotBlank() } ?: "Nouvelles améliorations et corrections."
            val url = sanitizePlayStoreUrl(
                fields.optJSONObject("playStoreUrl")?.optString("stringValue"),
                context.packageName
            )
            val updatedAt = fields.optJSONObject("updatedAt")?.optString("integerValue")?.toLongOrNull()
                ?: fields.optJSONObject("updatedAt")?.optLong("integerValue", 0L)
                ?: 0L

            AppUpdateInfo(
                hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                latestVersionCode = remoteCode,
                latestVersionName = remoteName,
                releaseNotes = notes,
                playStoreUrl = url,
                updatedAtMillis = updatedAt
            )
        } catch (e: Throwable) {
            Log.w(TAG, "REST parse warning: ${e.message}")
            null
        }
    }

    private suspend fun fetchViaSdkServer(context: Context): AppUpdateInfo? {
        val defaultUrl = "https://play.google.com/store/apps/details?id=${context.packageName}"
        return try {
            val db = resolveFirestore(context) ?: return null
            val snapshot = withTimeoutOrNull(4_500L) {
                db.collection(COLLECTION_META).document(DOCUMENT_VERSION)
                    .get(Source.SERVER)
                    .await()
            }
            if (snapshot != null && snapshot.exists()) {
                val remoteCode = (snapshot.get("latestVersionCode") as? Number)?.toInt()
                    ?: return null
                val remoteName = snapshot.getString("latestVersionName")?.takeIf { it.isNotBlank() }
                    ?: "1.0.$remoteCode"
                val notes = snapshot.getString("releaseNotes")?.takeIf { it.isNotBlank() }
                    ?: "Nouvelles améliorations et corrections."
                val url = sanitizePlayStoreUrl(snapshot.getString("playStoreUrl"), context.packageName)
                val updatedAt = (snapshot.get("updatedAt") as? Number)?.toLong() ?: 0L

                AppUpdateInfo(
                    hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                    latestVersionCode = remoteCode,
                    latestVersionName = remoteName,
                    releaseNotes = notes,
                    playStoreUrl = url,
                    updatedAtMillis = updatedAt
                )
            } else {
                null
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firestore SERVER update check warning: ${e.message}")
            null
        }
    }

    private fun evaluateAndPublish(context: Context, resolved: AppUpdateInfo): AppUpdateInfo {
        if (!resolved.hasUpdate || resolved.latestVersionCode <= BuildConfig.VERSION_CODE) {
            _liveUpdateInfo.value = null
            return resolved.copy(hasUpdate = false)
        }

        // Send at most ONE unobtrusive system notification for this newer version
        try {
            NotificationManagerHelper.sendPlayStoreUpdateNotification(
                context = context,
                versionCode = resolved.latestVersionCode,
                versionName = resolved.latestVersionName,
                releaseNotes = resolved.releaseNotes,
                playStoreUrl = resolved.playStoreUrl
            )
        } catch (_: Throwable) {
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dismissedVersion = prefs.getInt(KEY_DISMISSED_VERSION, 0)
        val dismissedAt = prefs.getLong(KEY_DISMISSED_AT, 0L)
        val dismissedUpdatedAt = prefs.getLong(KEY_DISMISSED_UPDATED_AT, 0L)
        val shouldShowDialog = evaluateShouldPrompt(
            remoteCode = resolved.latestVersionCode,
            currentCode = BuildConfig.VERSION_CODE,
            dismissedVersionCode = dismissedVersion,
            dismissedAtMillis = dismissedAt,
            nowMillis = System.currentTimeMillis(),
            remoteUpdatedAtMillis = resolved.updatedAtMillis,
            dismissedUpdatedAtMillis = dismissedUpdatedAt
        )

        val finalInfo = resolved.copy(hasUpdate = shouldShowDialog)
        _liveUpdateInfo.value = if (shouldShowDialog) finalInfo else null
        return finalInfo
    }

    fun startRealtimeListener(context: Context) {
        if (d1AuthoritativeActive) return
        if (realtimeListener != null) return
        val appCtx = context.applicationContext ?: context
        runCatching {
            val db = resolveFirestore(appCtx) ?: return
            realtimeListener = db.collection(COLLECTION_META).document(DOCUMENT_VERSION)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        runCatching { realtimeListener?.remove() }
                        realtimeListener = null
                        return@addSnapshotListener
                    }
                    if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                    // Ignore stale local-only cache emits on startup; wait for server-synced or live update
                    if (snapshot.metadata.isFromCache) return@addSnapshotListener
                    val remoteCode = (snapshot.get("latestVersionCode") as? Number)?.toInt() ?: return@addSnapshotListener
                    val defaultUrl = "https://play.google.com/store/apps/details?id=${appCtx.packageName}"
                    val remoteName = snapshot.getString("latestVersionName")?.takeIf { it.isNotBlank() }
                        ?: "1.0.$remoteCode"
                    val notes = snapshot.getString("releaseNotes")?.takeIf { it.isNotBlank() }
                        ?: "Nouvelles améliorations et corrections."
                    val url = sanitizePlayStoreUrl(snapshot.getString("playStoreUrl"), appCtx.packageName)
                    val updatedAt = (snapshot.get("updatedAt") as? Number)?.toLong() ?: 0L

                    val resolved = AppUpdateInfo(
                        hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                        latestVersionCode = remoteCode,
                        latestVersionName = remoteName,
                        releaseNotes = notes,
                        playStoreUrl = url,
                        updatedAtMillis = updatedAt
                    )
                    evaluateAndPublish(appCtx, resolved)
                }
        }.onFailure { e ->
            Log.d(TAG, "Realtime update listener deferred: ${e.message}")
        }
    }

    suspend fun fetchPublishedVersionStatus(context: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        if (!NetworkHelper.isOnline(context)) return@withContext null
        val d1Info = fetchViaD1(context, forceIgnoreEtag = true)
        if (d1AuthoritativeActive) return@withContext d1Info
        fetchViaRest(context) ?: fetchViaSdkServer(context)
    }

    suspend fun checkForUpdate(context: Context, forceNetwork: Boolean = false): AppUpdateInfo = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext ?: context
        val defaultUrl = "https://play.google.com/store/apps/details?id=${appCtx.packageName}"
        val defaultInfo = AppUpdateInfo(
            hasUpdate = false,
            latestVersionCode = BuildConfig.VERSION_CODE,
            latestVersionName = BuildConfig.VERSION_NAME,
            releaseNotes = "",
            playStoreUrl = defaultUrl
        )
        if (!NetworkHelper.isOnline(appCtx)) return@withContext defaultInfo

        val now = System.currentTimeMillis()
        if (!forceNetwork && (now - lastCheckAttemptMs) < 15_000L && _liveUpdateInfo.value != null) {
            return@withContext _liveUpdateInfo.value ?: defaultInfo
        }
        lastCheckAttemptMs = now

        // 1. Primary: Cloudflare D1 (/meta/app_version) — zero Firestore quota
        val d1Resolved = fetchViaD1(appCtx, forceIgnoreEtag = forceNetwork)
        if (d1AuthoritativeActive) {
            return@withContext if (d1Resolved != null && d1Resolved.latestVersionCode > 0) {
                evaluateAndPublish(appCtx, d1Resolved)
            } else {
                defaultInfo
            }
        }

        // 2. Fallback: Firestore listener + REST/SDK while D1 Worker isn't deployed yet
        startRealtimeListener(appCtx)
        val resolved = fetchViaRest(appCtx) ?: fetchViaSdkServer(appCtx) ?: return@withContext defaultInfo
        evaluateAndPublish(appCtx, resolved)
    }

    fun triggerBackgroundCheck(context: Context, forceNetwork: Boolean = false) {
        val appCtx = context.applicationContext ?: context
        backgroundScope.launch {
            runCatching { checkForUpdate(appCtx, forceNetwork = forceNetwork) }
        }
    }

    fun markUpdatePromptDismissed(context: Context, versionCode: Int, updatedAtMillis: Long = 0L) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_DISMISSED_VERSION, versionCode)
            .putLong(KEY_DISMISSED_AT, System.currentTimeMillis())
            .putLong(KEY_DISMISSED_UPDATED_AT, updatedAtMillis)
            .apply()
        _liveUpdateInfo.value = null
    }

    fun clearActivePrompt() {
        _liveUpdateInfo.value = null
    }

    private fun parseFirestoreRestError(rawBody: String?, httpCode: Int): String {
        if (!rawBody.isNullOrBlank()) {
            try {
                val errObj = JSONObject(rawBody).optJSONObject("error")
                val msg = errObj?.optString("message")?.trim().orEmpty()
                val status = errObj?.optString("status")?.trim().orEmpty()
                if (status == "PERMISSION_DENIED" || httpCode == 403) {
                    return "Accès refusé par Firestore (règles de sécurité à déployer)."
                }
                if (msg.isNotBlank()) return "Erreur serveur ($httpCode) : $msg"
            } catch (_: Throwable) {
            }
        }
        return if (httpCode == 403) {
            "Accès refusé par Firestore (403). Vérifiez le déploiement des règles."
        } else {
            "Erreur serveur HTTP $httpCode lors de la publication."
        }
    }

    suspend fun publishPlayStoreVersion(
        context: Context,
        latestVersionCode: Int,
        latestVersionName: String,
        releaseNotes: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = latestVersionName.trim().take(40)
        if (latestVersionCode < 1 || cleanName.isBlank()) {
            return@withContext Result.failure(Exception("Code et nom de version invalides."))
        }
        val cleanNotes = releaseNotes.trim().ifBlank { "Nouvelles améliorations et corrections." }.take(2000)
        val playUrl = "https://play.google.com/store/apps/details?id=${context.packageName}"
        val now = System.currentTimeMillis()

        // 0. Primary: Cloudflare D1 (/meta/app_version) — instant edge cache purge, zero Firestore quota
        val d1Payload = JSONObject()
            .put("latestVersionCode", latestVersionCode)
            .put("latestVersionName", cleanName)
            .put("releaseNotes", cleanNotes)
            .put("playStoreUrl", playUrl)
            .put("updatedAt", now)
        val d1Result = runCatching {
            com.example.data.remote.CloudflareD1AuthClient.publishAppMeta(DOCUMENT_VERSION, d1Payload)
        }.getOrNull()
        if (d1Result != null && d1Result.isSuccess) {
            d1AuthoritativeActive = true
            runCatching { realtimeListener?.remove() }
            realtimeListener = null
            // Best-effort mirror to Firestore without blocking success
            runCatching {
                val db = resolveFirestore(context)
                if (db != null) {
                    withTimeoutOrNull(4_000L) {
                        db.collection(COLLECTION_META).document(DOCUMENT_VERSION)
                            .set(
                                mapOf(
                                    "latestVersionCode" to latestVersionCode,
                                    "latestVersionName" to cleanName,
                                    "releaseNotes" to cleanNotes,
                                    "playStoreUrl" to playUrl,
                                    "updatedAt" to now
                                ),
                                SetOptions.merge()
                            ).await()
                    }
                }
            }
            return@withContext Result.success(Unit)
        }

        // 1. Direct REST PATCH fallback so success guarantees immediate server commit
        var restServerError: String? = null
        val cfg = resolveRestConfig(context)
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOCUMENT_VERSION?key=$apiKey"
            val fields = JSONObject()
                .put("latestVersionCode", JSONObject().put("integerValue", latestVersionCode.toString()))
                .put("latestVersionName", JSONObject().put("stringValue", cleanName))
                .put("releaseNotes", JSONObject().put("stringValue", cleanNotes))
                .put("playStoreUrl", JSONObject().put("stringValue", playUrl))
                .put("updatedAt", JSONObject().put("integerValue", now.toString()))
            val body = JSONObject().put("fields", fields).toString()

            for (client in listOf(restHttp11Client, restClient)) {
                try {
                    val req = Request.Builder()
                        .url(endpoint)
                        .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val respBody = resp.body?.string()
                        if (resp.isSuccessful) {
                            return@withContext Result.success(Unit)
                        } else if (resp.code in 400..499) {
                            restServerError = parseFirestoreRestError(respBody, resp.code)
                            Log.w(TAG, "REST publish rejected (${resp.code}): $respBody")
                        }
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "REST publish transport warning: ${e.message}")
                }
            }
            if (restServerError == null) {
                try {
                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("X-HTTP-Method-Override", "PATCH")
                        connectTimeout = 10_000
                        readTimeout = 12_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    }
                    val code = conn.responseCode
                    val errText = if (code !in 200..299) conn.errorStream?.bufferedReader()?.use { it.readText() } else null
                    conn.disconnect()
                    if (code in 200..299) return@withContext Result.success(Unit)
                    if (code in 400..499) {
                        restServerError = parseFirestoreRestError(errText, code)
                    }
                } catch (_: Throwable) {
                }
            }
        }

        if (restServerError != null) {
            return@withContext Result.failure(Exception(restServerError))
        }

        // 2. Fallback to Firestore SDK
        val data = mapOf(
            "latestVersionCode" to latestVersionCode,
            "latestVersionName" to cleanName,
            "releaseNotes" to cleanNotes,
            "playStoreUrl" to playUrl,
            "updatedAt" to now
        )
        try {
            val db = resolveFirestore(context)
            val ok = if (db != null) {
                withTimeoutOrNull(6_000L) {
                    db.collection(COLLECTION_META).document(DOCUMENT_VERSION)
                        .set(data, SetOptions.merge())
                        .await()
                    true
                } == true
            } else false
            if (ok) return@withContext Result.success(Unit)
        } catch (e: Throwable) {
            Log.w(TAG, "SDK publish version warning: ${e.message}")
            return@withContext Result.failure(Exception("Erreur Firestore : ${e.message ?: "échec d'enregistrement"}"))
        }

        Result.failure(Exception("Impossible de joindre le serveur Firestore. Vérifiez votre connexion."))
    }

    fun openPlayStore(context: Context, url: String) {
        try {
            val pkg = context.packageName
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Throwable) {
                Log.w(TAG, "Could not open Play Store: ${e.message}")
            }
        }
    }
}
