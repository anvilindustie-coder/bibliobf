package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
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
    val playStoreUrl: String
)

object AppUpdateChecker {
    private const val TAG = "AppUpdateChecker"
    private const val COLLECTION_META = "bibliobf_meta"
    private const val DOCUMENT_VERSION = "app_version"
    private const val PREFS_NAME = "bibliobf_app_updates"
    private const val KEY_DISMISSED_VERSION = "dismissed_version_code"
    private const val KEY_DISMISSED_AT = "dismissed_at_ms"
    private const val DISMISS_COOLDOWN_MS = 12 * 60 * 60 * 1000L // 12 heures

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
        nowMillis: Long
    ): Boolean {
        if (remoteCode <= currentCode) return false
        if (dismissedVersionCode >= remoteCode && (nowMillis - dismissedAtMillis) < DISMISS_COOLDOWN_MS) {
            return false
        }
        return true
    }

    private fun resolveFirestore(context: Context): FirebaseFirestore? {
        return try {
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }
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
            val apiKey = app?.options?.apiKey?.trim()?.takeIf { it.isNotBlank() }
                ?: FIREBASE_FALLBACK_API_KEY
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53" }
            Triple(projectId, apiKey, dbId)
        } catch (_: Throwable) {
            Triple(
                FIREBASE_FALLBACK_PROJECT_ID,
                FIREBASE_FALLBACK_API_KEY,
                "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53"
            )
        }
    }

    private fun executeRestGet(endpoint: String): String? {
        for (client in listOf(restClient, restHttp11Client)) {
            try {
                val req = Request.Builder().url(endpoint).get().build()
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
            }
            val code = conn.responseCode
            val body = if (code in 200..299) conn.inputStream?.bufferedReader()?.use { it.readText() } else null
            conn.disconnect()
            body
        } catch (_: Throwable) {
            null
        }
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
            val url = fields.optJSONObject("playStoreUrl")?.optString("stringValue")
                ?.takeIf { it.isNotBlank() } ?: "https://play.google.com/store/apps/details?id=${context.packageName}"

            AppUpdateInfo(
                hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                latestVersionCode = remoteCode,
                latestVersionName = remoteName,
                releaseNotes = notes,
                playStoreUrl = url
            )
        } catch (e: Throwable) {
            Log.w(TAG, "REST parse warning: ${e.message}")
            null
        }
    }

    suspend fun checkForUpdate(context: Context): AppUpdateInfo = withContext(Dispatchers.IO) {
        val defaultUrl = "https://play.google.com/store/apps/details?id=${context.packageName}"
        val defaultInfo = AppUpdateInfo(
            hasUpdate = false,
            latestVersionCode = BuildConfig.VERSION_CODE,
            latestVersionName = BuildConfig.VERSION_NAME,
            releaseNotes = "",
            playStoreUrl = defaultUrl
        )
        if (!NetworkHelper.isOnline(context)) return@withContext defaultInfo

        var fetched: AppUpdateInfo? = null
        try {
            val db = resolveFirestore(context)
            val snapshot = if (db != null) {
                withTimeoutOrNull(4_500L) {
                    db.collection(COLLECTION_META).document(DOCUMENT_VERSION).get().await()
                }
            } else null

            if (snapshot != null && snapshot.exists()) {
                val remoteCode = (snapshot.get("latestVersionCode") as? Number)?.toInt()
                    ?: BuildConfig.VERSION_CODE
                val remoteName = snapshot.getString("latestVersionName")?.takeIf { it.isNotBlank() }
                    ?: "1.0.$remoteCode"
                val notes = snapshot.getString("releaseNotes")?.takeIf { it.isNotBlank() }
                    ?: "Nouvelles améliorations et corrections."
                val url = snapshot.getString("playStoreUrl")?.takeIf { it.isNotBlank() }
                    ?: defaultUrl

                fetched = AppUpdateInfo(
                    hasUpdate = remoteCode > BuildConfig.VERSION_CODE,
                    latestVersionCode = remoteCode,
                    latestVersionName = remoteName,
                    releaseNotes = notes,
                    playStoreUrl = url
                )
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firestore update check warning: ${e.message}")
        }

        val resolved = fetched ?: fetchViaRest(context) ?: return@withContext defaultInfo
        if (!resolved.hasUpdate) {
            return@withContext resolved.copy(hasUpdate = false)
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
        val shouldShowDialog = evaluateShouldPrompt(
            remoteCode = resolved.latestVersionCode,
            currentCode = BuildConfig.VERSION_CODE,
            dismissedVersionCode = dismissedVersion,
            dismissedAtMillis = dismissedAt,
            nowMillis = System.currentTimeMillis()
        )

        resolved.copy(hasUpdate = shouldShowDialog)
    }

    fun markUpdatePromptDismissed(context: Context, versionCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_DISMISSED_VERSION, versionCode)
            .putLong(KEY_DISMISSED_AT, System.currentTimeMillis())
            .apply()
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
                withTimeoutOrNull(5_000L) {
                    db.collection(COLLECTION_META).document(DOCUMENT_VERSION)
                        .set(data, SetOptions.merge())
                        .await()
                    true
                } == true
            } else false
            if (ok) return@withContext Result.success(Unit)
        } catch (e: Throwable) {
            Log.w(TAG, "SDK publish version warning: ${e.message}")
        }

        // REST fallback
        val (projectId, apiKey, dbId) = resolveRestConfig(context)
            ?: return@withContext Result.failure(Exception("Aucune connexion Internet."))
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_META/$DOCUMENT_VERSION?key=$apiKey"
        val fields = JSONObject()
            .put("latestVersionCode", JSONObject().put("integerValue", latestVersionCode.toString()))
            .put("latestVersionName", JSONObject().put("stringValue", cleanName))
            .put("releaseNotes", JSONObject().put("stringValue", cleanNotes))
            .put("playStoreUrl", JSONObject().put("stringValue", playUrl))
            .put("updatedAt", JSONObject().put("integerValue", now.toString()))
        val body = JSONObject().put("fields", fields).toString()

        for (client in listOf(restClient, restHttp11Client)) {
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .patch(body.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) return@withContext Result.success(Unit)
                }
            } catch (_: Throwable) {
            }
        }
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
            conn.disconnect()
            if (code in 200..299) return@withContext Result.success(Unit)
        } catch (_: Throwable) {
        }

        Result.failure(Exception("Aucune connexion Internet. Veuillez réessayer."))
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
