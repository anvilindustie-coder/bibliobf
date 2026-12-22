package com.example.data.remote

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.DocumentCommentEntity
import com.example.data.model.UserEntity
import com.example.util.AppErrorReport
import com.example.util.CloudReadingProgressRecord
import com.example.util.CloudUserStatsSnapshot
import com.example.util.NetworkHelper
import com.example.util.UserStatsCloudPersistence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed class D1AuthResult<out T> {
    data class Success<T>(val data: T, val existing: Boolean = false) : D1AuthResult<T>()
    data class NotFound(val message: String = "") : D1AuthResult<Nothing>()
    data class WrongCredentials(val message: String = "") : D1AuthResult<Nothing>()
    data class NoSecretQuestion(val message: String = "") : D1AuthResult<Nothing>()
    data class Unavailable(val httpCode: Int = 0, val message: String = "") : D1AuthResult<Nothing>()
}

data class D1AiConfigPayload(
    val keys: List<String>,
    val disabledKeys: Set<String>,
    val remoteConfigUrl: String,
    val updatedAt: Long,
    val etag: String? = null,
    val notModified: Boolean = false
)

data class D1AppMetaPayload(
    val id: String,
    val data: JSONObject,
    val updatedAt: Long,
    val etag: String? = null,
    val notModified: Boolean = false
)

/**
 * Primary zero-Firestore-quota client backed by Cloudflare D1 via the BiblioBF Worker.
 * Handles user auth, multi-device profile/progress sync, and private instant AI API key sync.
 */
object CloudflareD1AuthClient {
    private const val TAG = "CloudflareD1Auth"
    private const val APP_CLIENT_HEADER = "BiblioBF-Android"
    private const val DEFAULT_RELAY_URL = "https://bibliobf-upload.anvilindustie.workers.dev"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var lastAiConfigEtag: String? = null

    private val metaEtags = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun resolveAdminKey(): String = try {
        BuildConfig.ADMIN_SYNC_KEY.trim()
    } catch (_: Throwable) {
        ""
    }

    private val client: OkHttpClient by lazy {
        NetworkHelper.vpnResilientHttp11Client.newBuilder()
            .connectTimeout(8L, TimeUnit.SECONDS)
            .readTimeout(10L, TimeUnit.SECONDS)
            .writeTimeout(10L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    internal fun resolveBaseUrl(): String {
        val configured = BuildConfig.GITHUB_UPLOAD_RELAY_URL.trim().trimEnd('/')
        return if (configured.startsWith("https://")) configured else DEFAULT_RELAY_URL
    }

    private fun buildUserPayload(
        context: Context,
        user: UserEntity,
        explicitStats: CloudUserStatsSnapshot? = null,
        explicitFavorites: List<String>? = null,
        explicitProgress: List<CloudReadingProgressRecord>? = null,
        explicitDailyActivity: Map<String, Int>? = null,
        clearPhoto: Boolean = false
    ): JSONObject {
        val photo = user.profilePhotoUri
        val avatarPayload = if (!photo.isNullOrBlank()) {
            if (photo.startsWith("data:") || photo.startsWith("http")) photo
            else {
                try {
                    val f = File(photo)
                    if (f.exists() && f.length() in 1L..179_999L) {
                        "data:image/jpeg;base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
                    } else ""
                } catch (_: Throwable) {
                    ""
                }
            }
        } else ""

        val stats = explicitStats ?: UserStatsCloudPersistence.getSnapshot(context, user.id)
        val favs = explicitFavorites ?: UserStatsCloudPersistence.getFavoriteDocIds(context, user.id)
        val progressList = explicitProgress ?: UserStatsCloudPersistence.getReadingProgressList(context, user.id)
        val dailyMap = explicitDailyActivity ?: UserStatsCloudPersistence.getDailyActivityMap(context, user.id)

        return JSONObject().apply {
            put("id", user.id)
            put("email", user.email.trim().lowercase())
            put("fullName", user.fullName.trim().replace(Regex("\\s+"), " "))
            put("passwordHash", user.password.take(256))
            put("gradeLevel", user.gradeLevel.ifBlank { "3e" })
            put("schoolName", user.schoolName)
            put("city", user.city.ifBlank { "Ouagadougou" })
            put("seriesOrOption", user.seriesOrOption.ifBlank { "Enseignement Général" })
            put("preferredSubjects", user.preferredSubjects)
            put("readingGoalPagesPerWeek", user.readingGoalPagesPerWeek.coerceAtLeast(1))
            put("secretQuestion", user.secretQuestion)
            put("secretAnswerHash", user.secretAnswerHash)
            put("isVerified", user.isVerified)
            put("isProfileCompleted", user.isProfileCompleted)
            put("photoUrl", avatarPayload.take(300_000))
            if (clearPhoto) put("clearPhoto", true)
            put("createdAt", user.createdAt.coerceAtLeast(0L))
            put("totalXp", stats.totalXp.coerceAtLeast(0))
            put("currentLevel", stats.currentLevel.coerceAtLeast(1))
            put("activeStreakDays", stats.activeStreakDays.coerceAtLeast(0))
            put("readingTimeMinutes", stats.readingTimeMinutes.coerceAtLeast(0))
            put("documentsReadCount", stats.documentsReadCount.coerceAtLeast(0))
            put("documentsDownloadedCount", stats.documentsDownloadedCount.coerceAtLeast(0))
            put("documentsPublishedCount", stats.documentsPublishedCount.coerceAtLeast(0))
            put("pagesReadCount", stats.pagesReadCount.coerceAtLeast(0))
            put("quizzesCompleted", stats.quizzesCompleted.coerceAtLeast(0))
            put("flashcardsMastered", stats.flashcardsMastered.coerceAtLeast(0))
            put("sharesCount", stats.sharesCount.coerceAtLeast(0))
            put("corisBalance", stats.corisBalance.coerceAtLeast(10))
            put("favoriteDocIds", JSONArray().apply { favs.take(2000).forEach { put(it) } })
            put(
                "readingProgressJson",
                UserStatsCloudPersistence.serializeReadingProgressJson(progressList).take(400_000)
            )
            put("dailyActivityMap", JSONObject().apply {
                dailyMap.forEach { (k, v) ->
                    if (k.isNotBlank() && v > 0) put(k, v)
                }
            })
        }
    }

    private fun parseUserDto(
        context: Context,
        obj: JSONObject,
        localPasswordHash: String = "",
        restoreProgressToLocal: Boolean = true
    ): UserEntity? {
        val uid = obj.optString("id").trim()
        if (uid.isBlank()) return null

        if (restoreProgressToLocal) {
            val stats = CloudUserStatsSnapshot(
                totalXp = obj.optInt("totalXp", 0),
                currentLevel = obj.optInt("currentLevel", 1).coerceAtLeast(1),
                activeStreakDays = obj.optInt("activeStreakDays", 0),
                readingTimeMinutes = obj.optInt("readingTimeMinutes", 0),
                documentsReadCount = obj.optInt("documentsReadCount", 0),
                documentsDownloadedCount = obj.optInt("documentsDownloadedCount", 0),
                documentsPublishedCount = obj.optInt("documentsPublishedCount", 0),
                pagesReadCount = obj.optInt("pagesReadCount", 0),
                quizzesCompleted = obj.optInt("quizzesCompleted", 0),
                flashcardsMastered = obj.optInt("flashcardsMastered", 0),
                sharesCount = obj.optInt("sharesCount", 0),
                corisBalance = obj.optInt("corisBalance", 10).coerceAtLeast(10)
            )
            if (stats.hasAnyProgress()) {
                UserStatsCloudPersistence.mergeAndSaveSnapshot(
                    context = context,
                    userId = uid,
                    incoming = stats,
                    notifyFlow = true
                )
            }

            val favArr = obj.optJSONArray("favoriteDocIds")
            if (favArr != null && favArr.length() > 0) {
                val favs = buildList {
                    for (i in 0 until favArr.length()) {
                        val v = favArr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
                if (favs.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeFavoriteDocIds(context, uid, favs)
                }
            }

            val rprog = obj.optString("readingProgressJson", "")
            if (rprog.isNotBlank()) {
                val records = UserStatsCloudPersistence.parseReadingProgressJson(rprog)
                if (records.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeReadingProgressList(context, uid, records)
                }
            }

            val dailyObj = obj.optJSONObject("dailyActivityMap")
            if (dailyObj != null && dailyObj.length() > 0) {
                val map = linkedMapOf<String, Int>()
                val keys = dailyObj.keys()
                while (keys.hasNext()) {
                    val day = keys.next().trim()
                    val mins = dailyObj.optInt(day, 0)
                    if (day.isNotBlank() && mins > 0) map[day] = mins
                }
                if (map.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeDailyActivityMap(context, uid, map)
                }
            }
        }

        val remotePhoto = obj.optString("photoUrl").takeIf { it.isNotBlank() }
        return UserEntity(
            id = uid,
            email = obj.optString("email"),
            fullName = obj.optString("fullName").ifBlank { "Élève BiblioBF" },
            password = localPasswordHash,
            gradeLevel = obj.optString("gradeLevel").ifBlank { "3e" },
            schoolName = obj.optString("schoolName"),
            city = obj.optString("city").ifBlank { "Ouagadougou" },
            seriesOrOption = obj.optString("seriesOrOption").ifBlank { "Enseignement Général" },
            preferredSubjects = obj.optString("preferredSubjects"),
            readingGoalPagesPerWeek = obj.optInt("readingGoalPagesPerWeek", 30).coerceAtLeast(10),
            secretQuestion = obj.optString("secretQuestion"),
            secretAnswerHash = "",
            role = if (obj.optString("role").equals("ADMIN", ignoreCase = true)) "ADMIN" else "USER",
            isVerified = obj.optBoolean("isVerified", true),
            isProfileCompleted = obj.optBoolean("isProfileCompleted", true),
            profilePhotoUri = remotePhoto,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun postJson(path: String, body: JSONObject, includeAdminKey: Boolean = false): Pair<Int, String>? {
        return try {
            val rb = Request.Builder()
                .url("${resolveBaseUrl()}$path")
                .header("X-App-Client", APP_CLIENT_HEADER)
                .header("Accept", "application/json")
            if (includeAdminKey) {
                val adminKey = resolveAdminKey()
                if (adminKey.isNotBlank()) rb.header("X-Admin-Key", adminKey)
            }
            val req = rb
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(req).execute().use { resp ->
                resp.code to resp.body?.string().orEmpty()
            }
        } catch (t: Throwable) {
            Log.d(TAG, "D1 POST $path failed: ${t.message}")
            null
        }
    }

    private fun getRaw(
        path: String,
        ifNoneMatch: String? = null,
        includeAdminKey: Boolean = false
    ): Triple<Int, String, String?>? {
        return try {
            val rb = Request.Builder()
                .url("${resolveBaseUrl()}$path")
                .header("X-App-Client", APP_CLIENT_HEADER)
                .header("Accept", "application/json")
            if (!ifNoneMatch.isNullOrBlank()) {
                rb.header("If-None-Match", ifNoneMatch)
            }
            if (includeAdminKey) {
                val adminKey = resolveAdminKey()
                if (adminKey.isNotBlank()) rb.header("X-Admin-Key", adminKey)
            }
            client.newCall(rb.build()).execute().use { resp ->
                Triple(resp.code, resp.body?.string().orEmpty(), resp.header("ETag"))
            }
        } catch (t: Throwable) {
            Log.d(TAG, "D1 GET $path failed: ${t.message}")
            null
        }
    }

    suspend fun signUp(
        context: Context,
        user: UserEntity,
        passwordPlain: String
    ): D1AuthResult<UserEntity> = withContext(Dispatchers.IO) {
        val payload = buildUserPayload(context, user).apply {
            put("passwordPlain", passwordPlain.take(128))
        }
        val res = postJson("/auth/signup", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        val (code, body) = res
        if (code in 200..299) {
            return@withContext runCatching {
                val obj = JSONObject(body)
                val userObj = obj.optJSONObject("user") ?: error("missing user")
                val parsed = parseUserDto(context, userObj, localPasswordHash = user.password)
                    ?: error("invalid user")
                D1AuthResult.Success(parsed, existing = obj.optBoolean("existing", false))
            }.getOrElse { D1AuthResult.Unavailable(code, it.message.orEmpty()) }
        }
        D1AuthResult.Unavailable(code, body.take(180))
    }

    suspend fun login(
        context: Context,
        identifier: String,
        passwordHash: String,
        passwordPlain: String
    ): D1AuthResult<UserEntity> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("identifier", identifier)
            put("passwordHash", passwordHash)
            put("passwordPlain", passwordPlain.take(128))
        }
        val res = postJson("/auth/login", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        val (code, body) = res
        when (code) {
            in 200..299 -> runCatching {
                val obj = JSONObject(body)
                val userObj = obj.optJSONObject("user") ?: error("missing user")
                val parsed = parseUserDto(context, userObj, localPasswordHash = passwordHash)
                    ?: error("invalid user")
                D1AuthResult.Success(parsed)
            }.getOrElse { D1AuthResult.Unavailable(code, it.message.orEmpty()) }
            401 -> D1AuthResult.WrongCredentials()
            404 -> {
                val reason = runCatching { JSONObject(body).optString("reason") }.getOrDefault("")
                if (reason == "NOT_FOUND") D1AuthResult.NotFound()
                else D1AuthResult.Unavailable(code, body.take(180))
            }
            else -> D1AuthResult.Unavailable(code, body.take(180))
        }
    }

    suspend fun googleAuth(
        context: Context,
        uid: String,
        email: String,
        fullName: String,
        photoUrl: String?
    ): D1AuthResult<UserEntity> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("id", uid)
            put("email", email)
            put("fullName", fullName)
            put("photoUrl", photoUrl.orEmpty())
            put("isVerified", true)
            put("isProfileCompleted", false)
        }
        val res = postJson("/auth/google", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        val (code, body) = res
        if (code in 200..299) {
            return@withContext runCatching {
                val obj = JSONObject(body)
                val userObj = obj.optJSONObject("user") ?: error("missing user")
                val parsed = parseUserDto(context, userObj, localPasswordHash = "")
                    ?: error("invalid user")
                D1AuthResult.Success(parsed, existing = obj.optBoolean("existing", false))
            }.getOrElse { D1AuthResult.Unavailable(code, it.message.orEmpty()) }
        }
        D1AuthResult.Unavailable(code, body.take(180))
    }

    suspend fun lookupSecretQuestion(fullName: String): D1AuthResult<UserEntity> = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("fullName", fullName)
        val res = postJson("/auth/reset-lookup", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        val (code, body) = res
        when (code) {
            in 200..299 -> runCatching {
                val userObj = JSONObject(body).optJSONObject("user") ?: error("missing user")
                val entity = UserEntity(
                    id = userObj.optString("id"),
                    email = "",
                    fullName = userObj.optString("fullName").ifBlank { fullName },
                    gradeLevel = userObj.optString("gradeLevel").ifBlank { "3e" },
                    secretQuestion = userObj.optString("secretQuestion"),
                    secretAnswerHash = ""
                )
                if (entity.id.isBlank() || entity.secretQuestion.isBlank()) error("invalid reset user")
                D1AuthResult.Success(entity)
            }.getOrElse { D1AuthResult.Unavailable(code, it.message.orEmpty()) }
            404 -> {
                val reason = runCatching { JSONObject(body).optString("reason") }.getOrDefault("")
                when (reason) {
                    "NO_SECRET_QUESTION" -> D1AuthResult.NoSecretQuestion()
                    "NOT_FOUND" -> D1AuthResult.NotFound()
                    else -> D1AuthResult.Unavailable(code, body.take(180))
                }
            }
            else -> D1AuthResult.Unavailable(code, body.take(180))
        }
    }

    suspend fun resetPasswordWithSecretAnswer(
        context: Context,
        userId: String,
        secretAnswerHash: String,
        newPasswordHash: String
    ): D1AuthResult<UserEntity> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("userId", userId)
            put("secretAnswerHash", secretAnswerHash)
            put("newPasswordHash", newPasswordHash)
        }
        val res = postJson("/auth/reset-password", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        val (code, body) = res
        when (code) {
            in 200..299 -> runCatching {
                val userObj = JSONObject(body).optJSONObject("user") ?: error("missing user")
                val parsed = parseUserDto(context, userObj, localPasswordHash = newPasswordHash)
                    ?: error("invalid user")
                D1AuthResult.Success(parsed)
            }.getOrElse { D1AuthResult.Unavailable(code, it.message.orEmpty()) }
            401 -> D1AuthResult.WrongCredentials()
            404 -> D1AuthResult.NotFound()
            else -> D1AuthResult.Unavailable(code, body.take(180))
        }
    }

    suspend fun changePassword(
        userId: String,
        currentPasswordHash: String,
        currentPasswordPlain: String,
        newPasswordHash: String
    ): D1AuthResult<Unit> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("userId", userId)
            put("currentPasswordHash", currentPasswordHash)
            put("currentPasswordPlain", currentPasswordPlain.take(128))
            put("newPasswordHash", newPasswordHash)
        }
        val res = postJson("/auth/change-password", payload)
            ?: return@withContext D1AuthResult.Unavailable(0, "network")
        when (res.first) {
            in 200..299 -> D1AuthResult.Success(Unit)
            401 -> D1AuthResult.WrongCredentials()
            404 -> D1AuthResult.NotFound()
            else -> D1AuthResult.Unavailable(res.first, res.second.take(180))
        }
    }

    suspend fun updateSecretRecovery(
        userId: String,
        secretQuestion: String,
        secretAnswerHash: String
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("userId", userId)
            put("secretQuestion", secretQuestion)
            put("secretAnswerHash", secretAnswerHash)
        }
        val res = postJson("/auth/secret-recovery", payload) ?: return@withContext false
        res.first in 200..299
    }

    suspend fun fetchUserById(context: Context, userId: String): UserEntity? = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(userId, "UTF-8")
        val res = getRaw("/auth/user?id=$encoded") ?: return@withContext null
        if (res.first !in 200..299 || res.second.isBlank()) return@withContext null
        runCatching {
            val userObj = JSONObject(res.second).optJSONObject("user") ?: return@runCatching null
            parseUserDto(context, userObj, restoreProgressToLocal = true)
        }.getOrNull()
    }

    suspend fun syncUserProfile(
        context: Context,
        user: UserEntity,
        explicitStats: CloudUserStatsSnapshot? = null,
        explicitFavorites: List<String>? = null,
        explicitProgress: List<CloudReadingProgressRecord>? = null,
        explicitDailyActivity: Map<String, Int>? = null,
        clearPhoto: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = buildUserPayload(
            context = context,
            user = user,
            explicitStats = explicitStats,
            explicitFavorites = explicitFavorites,
            explicitProgress = explicitProgress,
            explicitDailyActivity = explicitDailyActivity,
            clearPhoto = clearPhoto
        )
        val res = postJson("/auth/profile", payload) ?: return@withContext false
        res.first in 200..299
    }

    suspend fun fetchAdminUsers(context: Context): List<UserEntity> = withContext(Dispatchers.IO) {
        val res = getRaw("/auth/users", includeAdminKey = true) ?: return@withContext emptyList()
        if (res.first !in 200..299 || res.second.isBlank()) return@withContext emptyList()
        runCatching {
            val arr = JSONObject(res.second).optJSONArray("users") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val entity = parseUserDto(context, obj, restoreProgressToLocal = false)
                    if (entity != null) add(entity)
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteUser(userId: String): Boolean = withContext(Dispatchers.IO) {
        val res = postJson("/auth/delete", JSONObject().put("userId", userId)) ?: return@withContext false
        res.first in 200..299
    }

    fun fetchAiConfig(forceIgnoreEtag: Boolean = false): D1AiConfigPayload? {
        val etagToSend = if (forceIgnoreEtag) null else lastAiConfigEtag
        val res = getRaw("/ai-config", ifNoneMatch = etagToSend) ?: return null
        val (code, body, newEtag) = res
        if (code == 304) {
            return D1AiConfigPayload(
                keys = emptyList(),
                disabledKeys = emptySet(),
                remoteConfigUrl = "",
                updatedAt = 0L,
                etag = etagToSend,
                notModified = true
            )
        }
        if (code !in 200..299 || body.isBlank()) return null
        return runCatching {
            val obj = JSONObject(body)
            val keysArr = obj.optJSONArray("apiKeys")
            val keys = buildList {
                if (keysArr != null) {
                    for (i in 0 until keysArr.length()) {
                        val k = keysArr.optString(i).trim()
                        if (k.isNotBlank()) add(k)
                    }
                }
            }
            val disArr = obj.optJSONArray("disabledKeys")
            val disabled = LinkedHashSet<String>()
            if (disArr != null) {
                for (i in 0 until disArr.length()) {
                    val k = disArr.optString(i).trim()
                    if (k.isNotBlank()) disabled.add(k)
                }
            }
            if (!newEtag.isNullOrBlank()) lastAiConfigEtag = newEtag
            D1AiConfigPayload(
                keys = keys,
                disabledKeys = disabled,
                remoteConfigUrl = obj.optString("remoteConfigUrl").trim(),
                updatedAt = obj.optLong("updatedAt", 0L),
                etag = newEtag,
                notModified = false
            )
        }.getOrNull()
    }

    fun publishAiConfig(
        cleanKeys: List<String>,
        disabledKeys: Set<String>,
        remoteConfigUrl: String,
        updatedAt: Long
    ): Result<Unit> {
        val payload = JSONObject().apply {
            put("apiKeys", JSONArray().apply { cleanKeys.forEach { put(it) } })
            put("disabledKeys", JSONArray().apply { disabledKeys.forEach { put(it) } })
            put("remoteConfigUrl", remoteConfigUrl)
            put("updatedBy", "admin")
            put("updatedAt", updatedAt)
        }
        val res = postJson("/ai-config", payload, includeAdminKey = true)
            ?: return Result.failure(IllegalStateException("Serveur D1 injoignable (réseau)."))
        val (code, body) = res
        return if (code in 200..299) {
            lastAiConfigEtag = null
            Result.success(Unit)
        } else {
            val detail = runCatching { JSONObject(body).optString("error") }.getOrDefault(body.take(140))
            Result.failure(IllegalStateException("Cloud D1 HTTP $code : $detail"))
        }
    }

    fun fetchAppMeta(metaKey: String, forceIgnoreEtag: Boolean = false): D1AppMetaPayload? {
        val cleanKey = metaKey.trim()
        if (cleanKey.isBlank()) return null
        val etagToSend = if (forceIgnoreEtag) null else metaEtags[cleanKey]
        val res = getRaw("/meta/$cleanKey", ifNoneMatch = etagToSend) ?: return null
        val (code, body, newEtag) = res
        if (code == 304) {
            return D1AppMetaPayload(
                id = cleanKey,
                data = JSONObject(),
                updatedAt = 0L,
                etag = etagToSend,
                notModified = true
            )
        }
        if (code !in 200..299 || body.isBlank()) return null
        return runCatching {
            val obj = JSONObject(body)
            val dataObj = obj.optJSONObject("data") ?: JSONObject()
            if (!newEtag.isNullOrBlank()) metaEtags[cleanKey] = newEtag
            D1AppMetaPayload(
                id = cleanKey,
                data = dataObj,
                updatedAt = obj.optLong("updatedAt", 0L),
                etag = newEtag,
                notModified = false
            )
        }.getOrNull()
    }

    fun publishAppMeta(
        metaKey: String,
        data: JSONObject,
        includeAdminKey: Boolean = true
    ): Result<Long> {
        val cleanKey = metaKey.trim()
        if (cleanKey.isBlank()) return Result.failure(IllegalArgumentException("Clé meta vide."))
        val payload = JSONObject().put("data", data)
        val res = postJson("/meta/$cleanKey", payload, includeAdminKey = includeAdminKey)
            ?: return Result.failure(IllegalStateException("Serveur D1 injoignable (réseau)."))
        val (code, body) = res
        return if (code in 200..299) {
            metaEtags.remove(cleanKey)
            val updatedAt = runCatching { JSONObject(body).optLong("updatedAt", System.currentTimeMillis()) }
                .getOrDefault(System.currentTimeMillis())
            Result.success(updatedAt)
        } else {
            val detail = runCatching { JSONObject(body).optString("error") }.getOrDefault(body.take(140))
            Result.failure(IllegalStateException("Cloud D1 HTTP $code : $detail"))
        }
    }

    // -------------------------------------------------------------
    // COMMENTS (D1)
    // -------------------------------------------------------------

    fun fetchComments(docId: String): List<DocumentCommentEntity>? {
        val cleanDocId = docId.trim()
        if (cleanDocId.isBlank()) return null
        val encoded = URLEncoder.encode(cleanDocId, "UTF-8")
        val res = getRaw("/comments?docId=$encoded") ?: return null
        if (res.first !in 200..299 || res.second.isBlank()) return null
        return runCatching {
            val arr = JSONObject(res.second).optJSONArray("comments") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val text = o.optString("text").trim()
                    if (text.isBlank()) continue
                    add(
                        DocumentCommentEntity(
                            id = o.optString("id"),
                            docId = o.optString("docId").ifBlank { cleanDocId },
                            userId = o.optString("userId").ifBlank { "user" },
                            userName = o.optString("userName").ifBlank { "Élève" },
                            userGrade = o.optString("userGrade"),
                            text = text,
                            parentId = o.optString("parentId").takeIf { it.isNotBlank() && it != "null" },
                            replyToUserName = o.optString("replyToUserName").takeIf { it.isNotBlank() && it != "null" },
                            createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }.sortedBy { it.createdAtMillis }
        }.getOrNull()
    }

    fun postComment(comment: DocumentCommentEntity): Boolean {
        val payload = JSONObject().apply {
            put("id", comment.id)
            put("docId", comment.docId)
            put("userId", comment.userId)
            put("userName", comment.userName)
            put("userGrade", comment.userGrade)
            put("text", comment.text.trim().take(2000))
            if (!comment.parentId.isNullOrBlank()) put("parentId", comment.parentId)
            if (!comment.replyToUserName.isNullOrBlank()) put("replyToUserName", comment.replyToUserName)
            put("createdAtMillis", comment.createdAtMillis.coerceAtLeast(0L))
        }
        val res = postJson("/comments", payload) ?: return false
        return res.first in 200..299
    }

    fun deleteComment(commentId: String, requesterUserId: String? = null): Boolean {
        val payload = JSONObject().apply {
            put("id", commentId.trim())
            if (!requesterUserId.isNullOrBlank()) put("userId", requesterUserId.trim())
        }
        val res = postJson("/comments/delete", payload, includeAdminKey = true) ?: return false
        return res.first in 200..299
    }

    // -------------------------------------------------------------
    // NOTIFICATIONS (D1)
    // -------------------------------------------------------------

    fun fetchNotifications(userGrade: String?, userId: String?): List<JSONObject>? {
        val qGrade = URLEncoder.encode(userGrade.orEmpty().trim(), "UTF-8")
        val qUser = URLEncoder.encode(userId.orEmpty().trim(), "UTF-8")
        val res = getRaw("/notifications-db?grade=$qGrade&userId=$qUser") ?: return null
        if (res.first !in 200..299 || res.second.isBlank()) return null
        return runCatching {
            val arr = JSONObject(res.second).optJSONArray("notifications") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        JSONObject().apply {
                            put("id", o.optString("id"))
                            put("title", o.optString("title").ifBlank { "Nouvelle notification" })
                            put("message", o.optString("message"))
                            put("category", o.optString("category").ifBlank { "SYSTEM" })
                            put("target_type", o.optString("target_type").ifBlank { "ALL" })
                            put("target_grade", o.optString("target_grade"))
                            put("target_user_id", o.optString("target_user_id"))
                            put("target_doc_id", o.optString("target_doc_id"))
                            put("created_at", o.optLong("created_at", System.currentTimeMillis()))
                        }
                    )
                }
            }
        }.getOrNull()
    }

    fun broadcastNotification(
        id: String,
        targetType: String,
        targetGrade: String?,
        targetUserId: String?,
        title: String,
        message: String,
        category: String,
        targetDocId: String?,
        createdAt: Long
    ): Boolean {
        val payload = JSONObject().apply {
            put("id", id)
            put("targetType", targetType)
            if (!targetGrade.isNullOrBlank()) put("targetGrade", targetGrade)
            if (!targetUserId.isNullOrBlank()) put("targetUserId", targetUserId)
            put("title", title)
            put("message", message)
            put("category", category)
            if (!targetDocId.isNullOrBlank()) put("targetDocId", targetDocId)
            put("createdAt", createdAt)
        }
        val res = postJson("/notifications-db", payload, includeAdminKey = true) ?: return false
        return res.first in 200..299
    }

    // -------------------------------------------------------------
    // READING SESSIONS (D1)
    // -------------------------------------------------------------

    fun recordReadingSession(
        id: String,
        userId: String,
        docId: String,
        pageNumber: Int,
        totalPages: Int,
        durationSeconds: Int,
        updatedAt: Long
    ): Boolean {
        val payload = JSONObject().apply {
            put("id", id)
            put("userId", userId)
            put("docId", docId)
            put("pageNumber", pageNumber.coerceAtLeast(0))
            put("totalPages", totalPages.coerceAtLeast(1))
            put("durationSeconds", durationSeconds.coerceAtLeast(0))
            put("updatedAt", updatedAt)
        }
        val res = postJson("/reading-sessions", payload) ?: return false
        return res.first in 200..299
    }

    // -------------------------------------------------------------
    // APP ERRORS TELEMETRY (D1)
    // -------------------------------------------------------------

    fun reportAppError(
        id: String,
        category: String,
        title: String,
        details: String,
        docId: String,
        docTitle: String,
        screen: String,
        appVersion: String,
        deviceModel: String,
        androidVersion: String,
        userGrade: String,
        occurrences: Int,
        createdAt: Long,
        deviceBrand: String = "",
        userId: String = "",
        userName: String = ""
    ): Boolean {
        val payload = JSONObject().apply {
            put("id", id)
            put("category", category)
            put("title", title)
            put("details", details)
            put("docId", docId)
            put("docTitle", docTitle)
            put("screen", screen)
            put("appVersion", appVersion)
            put("deviceBrand", deviceBrand)
            put("deviceModel", deviceModel)
            put("androidVersion", androidVersion)
            put("userId", userId)
            put("userName", userName)
            put("userGrade", userGrade)
            put("occurrences", occurrences.coerceAtLeast(1))
            put("createdAt", createdAt.coerceAtLeast(0L))
        }
        val res = postJson("/app-errors", payload) ?: return false
        return res.first in 200..299
    }

    fun fetchAppErrors(limit: Int = 120): List<AppErrorReport>? {
        val safeLimit = limit.coerceIn(10, 300)
        val res = getRaw("/app-errors?limit=$safeLimit", includeAdminKey = true) ?: return null
        if (res.first !in 200..299 || res.second.isBlank()) return null
        return runCatching {
            val arr = JSONObject(res.second).optJSONArray("errors") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    add(
                        AppErrorReport(
                            id = id,
                            category = o.optString("category").ifBlank { "NETWORK" },
                            title = o.optString("title").ifBlank { "Anomalie" },
                            details = o.optString("details"),
                            docId = o.optString("docId"),
                            docTitle = o.optString("docTitle"),
                            screen = o.optString("screen"),
                            appVersion = o.optString("appVersion"),
                            deviceBrand = o.optString("deviceBrand"),
                            deviceModel = o.optString("deviceModel"),
                            androidVersion = o.optString("androidVersion"),
                            userId = o.optString("userId"),
                            userName = o.optString("userName"),
                            userGrade = o.optString("userGrade"),
                            status = o.optString("status").ifBlank { "OPEN" },
                            occurrences = o.optInt("occurrences", 1).coerceAtLeast(1),
                            createdAt = o.optLong("createdAt", 0L),
                            updatedAt = o.optLong("updatedAt", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrNull()
    }

    fun updateAppErrorStatus(errorId: String, newStatus: String): Boolean {
        val payload = JSONObject().apply {
            put("id", errorId.trim())
            put("status", newStatus.trim().uppercase())
        }
        val res = postJson("/app-errors/status", payload, includeAdminKey = true) ?: return false
        return res.first in 200..299
    }

    fun deleteAppError(errorId: String): Boolean {
        val payload = JSONObject().put("id", errorId.trim())
        val res = postJson("/app-errors/delete", payload, includeAdminKey = true) ?: return false
        return res.first in 200..299
    }
}
