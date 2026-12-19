package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.util.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fetches global broadcast notifications (`notifications.json`) from GitHub raw CDN
 * or the Cloudflare Worker relay with ZERO Firestore reads.
 *
 * Strictly serves public `ALL` and `GRADE` notifications (never private `USER` messages).
 * Supports HTTP ETag (`If-None-Match` / `304 Not Modified`) for minimal mobile bandwidth.
 */
object GitHubNotificationsClient {

    private const val TAG = "GitHubNotifClient"
    private const val PREFS_NAME = "bibliobf_github_notif_prefs"
    private const val KEY_CUSTOM_URL = "custom_notifications_url"
    private const val KEY_LAST_ETAG = "last_notif_etag"
    private const val KEY_LAST_ETAG_URL = "last_notif_etag_url"
    private const val KEY_LAST_WORKING_URL = "last_notif_working_url"
    private const val KEY_LAST_SUCCESS_AT_MS = "last_notif_success_at_ms"
    private const val DEFAULT_MAX_AGE_MS = 30L * 24L * 3600L * 1000L

    private val http11Client by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val httpClient by lazy {
        NetworkHelper.vpnResilientHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    data class NotificationsFetchResult(
        val items: List<JSONObject> = emptyList(),
        val sourceUrl: String? = null,
        val notModified: Boolean = false,
        val succeeded: Boolean = false
    )

    internal fun buildCandidateUrls(
        customUrl: String?,
        githubApiConfigUrl: String?,
        githubRelayUrl: String?
    ): List<String> {
        val candidates = LinkedHashSet<String>()

        fun addIfHttps(raw: String?) {
            val clean = raw?.trim().orEmpty()
            if (clean.startsWith("https://")) {
                candidates.add(clean)
            }
        }

        addIfHttps(customUrl)

        val relayBase = githubRelayUrl?.trim()?.trimEnd('/').orEmpty()
        if (relayBase.startsWith("https://")) {
            candidates.add("$relayBase/notifications.json")
            candidates.add("$relayBase/notifications")
        }

        val apiCfg = githubApiConfigUrl?.trim().orEmpty()
        if (apiCfg.startsWith("https://")) {
            val cleanBase = apiCfg.substringBefore("?").substringBefore("#")
            val derived = when {
                cleanBase.endsWith("/api-keys.json", ignoreCase = true) ->
                    cleanBase.substring(0, cleanBase.length - "/api-keys.json".length) + "/notifications.json"
                cleanBase.endsWith("/notifications.json", ignoreCase = true) ->
                    cleanBase
                else ->
                    cleanBase.substringBeforeLast("/", "") + "/notifications.json"
            }
            if (derived.startsWith("https://")) {
                candidates.add(derived)
            }
        }

        return candidates.toList()
    }

    internal fun parseAndFilterNotificationsJson(
        rawJson: String,
        userGrade: String?,
        userId: String?,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        sourceUrl: String? = null
    ): NotificationsFetchResult {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return NotificationsFetchResult(succeeded = false)
        return try {
            val arr: JSONArray = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    if (!root.has("notifications") && !root.has("schemaVersion")) {
                        return NotificationsFetchResult(succeeded = false)
                    }
                    root.optJSONArray("notifications") ?: JSONArray()
                }
                else -> return NotificationsFetchResult(succeeded = false)
            }

            val cutoffMs = if (maxAgeMs > 0L) nowMs - maxAgeMs else 0L
            val matched = mutableListOf<JSONObject>()
            val seenIds = HashSet<String>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isBlank() || !seenIds.add(id)) continue

                val createdAt = obj.optLong("createdAt", obj.optLong("created_at", 0L))
                if (createdAt <= 0L || (cutoffMs > 0L && createdAt < cutoffMs)) continue

                val targetType = obj.optString("targetType", obj.optString("target_type", "ALL"))
                    .trim().uppercase()
                val targetGrade = obj.optString("targetGrade", obj.optString("target_grade", "")).trim()
                val targetUser = obj.optString("targetUserId", obj.optString("target_user_id", "")).trim()

                val isMatch = when (targetType) {
                    "ALL" -> true
                    "GRADE" -> targetGrade.equals("Tous", ignoreCase = true) ||
                        (!userGrade.isNullOrBlank() && targetGrade.isNotBlank() &&
                            targetGrade.equals(userGrade.trim(), ignoreCase = true))
                    "USER" -> !userId.isNullOrBlank() && targetUser.isNotBlank() &&
                        targetUser == userId.trim()
                    else -> false
                }
                if (!isMatch) continue

                matched.add(
                    JSONObject().apply {
                        put("id", id)
                        put("title", obj.optString("title", "Nouvelle notification").trim().ifBlank { "Nouvelle notification" })
                        put("message", obj.optString("message", "").trim())
                        put("category", obj.optString("category", "SYSTEM").trim().ifBlank { "SYSTEM" })
                        put("target_type", targetType)
                        put("target_grade", targetGrade)
                        put("target_user_id", targetUser)
                        put("target_doc_id", obj.optString("targetDocId", obj.optString("target_doc_id", "")).trim())
                        put("created_at", createdAt)
                    }
                )
            }

            NotificationsFetchResult(
                items = matched.sortedByDescending { it.optLong("created_at", 0L) },
                sourceUrl = sourceUrl,
                notModified = false,
                succeeded = true
            )
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to parse notifications.json from $sourceUrl: ${e.message}")
            NotificationsFetchResult(succeeded = false)
        }
    }

    suspend fun fetchGlobalNotifications(
        context: Context,
        userGrade: String?,
        userId: String?,
        ignoreEtag: Boolean = false
    ): NotificationsFetchResult = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val customUrl = prefs.getString(KEY_CUSTOM_URL, null)
        val lastWorkingUrl = prefs.getString(KEY_LAST_WORKING_URL, null)
        val lastEtag = prefs.getString(KEY_LAST_ETAG, null)?.takeIf { it.isNotBlank() }
        val lastEtagUrl = prefs.getString(KEY_LAST_ETAG_URL, null)?.takeIf { it.isNotBlank() }

        val baseCandidates = buildCandidateUrls(
            customUrl = customUrl,
            githubApiConfigUrl = BuildConfig.GITHUB_API_CONFIG_URL,
            githubRelayUrl = BuildConfig.GITHUB_UPLOAD_RELAY_URL
        )
        if (baseCandidates.isEmpty()) {
            return@withContext NotificationsFetchResult(succeeded = false)
        }

        val orderedCandidates = buildList {
            if (!lastWorkingUrl.isNullOrBlank() && lastWorkingUrl in baseCandidates) {
                add(lastWorkingUrl)
            }
            baseCandidates.forEach { if (it !in this) add(it) }
        }

        for (url in orderedCandidates) {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BiblioBF-Android/1.0")
            if (!ignoreEtag && lastEtag != null && url == lastEtagUrl) {
                reqBuilder.header("If-None-Match", lastEtag)
            }
            val request = reqBuilder.build()

            for (client in listOf(http11Client, httpClient)) {
                try {
                    client.newCall(request).execute().use { resp ->
                        if (resp.code == 304) {
                            prefs.edit()
                                .putLong(KEY_LAST_SUCCESS_AT_MS, System.currentTimeMillis())
                                .putString(KEY_LAST_WORKING_URL, url)
                                .apply()
                            Log.d(TAG, "Static notifications.json 304 Not Modified ($url)")
                            return@withContext NotificationsFetchResult(
                                sourceUrl = url,
                                notModified = true,
                                succeeded = true
                            )
                        }
                        if (resp.code in 200..299) {
                            val body = resp.body?.string().orEmpty()
                            val parsed = parseAndFilterNotificationsJson(
                                rawJson = body,
                                userGrade = userGrade,
                                userId = userId,
                                sourceUrl = url
                            )
                            if (parsed.succeeded) {
                                val newEtag = resp.header("ETag")?.trim().orEmpty()
                                val editor = prefs.edit()
                                    .putLong(KEY_LAST_SUCCESS_AT_MS, System.currentTimeMillis())
                                    .putString(KEY_LAST_WORKING_URL, url)
                                if (newEtag.isNotBlank()) {
                                    editor.putString(KEY_LAST_ETAG, newEtag)
                                        .putString(KEY_LAST_ETAG_URL, url)
                                }
                                editor.apply()
                                Log.d(TAG, "Loaded ${parsed.items.size} static notifications from $url (0 Firestore reads)")
                                return@withContext parsed
                            }
                        } else {
                            Log.d(TAG, "Notifications candidate $url returned HTTP ${resp.code}")
                            if (resp.code in listOf(401, 403, 404, 410)) {
                                break
                            }
                        }
                    }
                } catch (e: Throwable) {
                    Log.d(TAG, "Notifications fetch failed for $url: ${e.message}")
                }
            }
        }

        NotificationsFetchResult(succeeded = false)
    }
}
