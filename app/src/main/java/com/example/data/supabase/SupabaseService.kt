package com.example.data.supabase

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.BuildConfig
import com.example.data.ai.AiDocClassifier
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentCommentEntity
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import com.example.data.model.AstuceEntity
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SupabaseStorageFile(
    val name: String,
    val id: String,
    val size: Long,
    val createdAt: String,
    val publicUrl: String
)

class SupabaseService(private val context: Context) {

    companion object {
        val SUPABASE_URL: String = runCatching {
            val field = BuildConfig::class.java.getField("SUPABASE_URL")
            field.get(null) as? String
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "https://eeurpptvecyyjbtodrwl.supabase.co"

        val SUPABASE_ANON_KEY: String = runCatching {
            val field = BuildConfig::class.java.getField("SUPABASE_ANON_KEY")
            field.get(null) as? String
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImVldXJwcHR2ZWN5eWpidG9kcndsIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODY4MjAzMzEsImV4cCI6MjEwMjM5NjMzMX0.2-Dljug_oB-wY8xjNohZjEaGOoDiQFSU2JIW4v9H9LM"

        private const val PREFS_NAME = "supabase_auth_prefs"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_USER_ID = "supabase_user_id"
        private const val KEY_USER_EMAIL = "supabase_user_email"
        private const val TAG = "SupabaseService"
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val docClassifier = AiDocClassifier()

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) {
            prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()
        }

    var currentUserId: String?
        get() = prefs.getString(KEY_USER_ID, null)
        set(value) {
            prefs.edit().putString(KEY_USER_ID, value).apply()
        }

    var currentUserEmail: String?
        get() = prefs.getString(KEY_USER_EMAIL, null)
        set(value) {
            prefs.edit().putString(KEY_USER_EMAIL, value).apply()
        }

    val isUserLoggedIn: Boolean
        get() = !accessToken.isNullOrBlank()

    // -------------------------------------------------------------------------
    // 1. signUpWithEmail
    // -------------------------------------------------------------------------
    suspend fun signUpWithEmail(
        email: String,
        password: String,
        fullName: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val cleanPass = password.trim()
        val cleanName = fullName.trim()

        try {
            val bodyJson = JSONObject().apply {
                put("email", cleanEmail)
                put("password", cleanPass)
                put("data", JSONObject().apply {
                    put("full_name", cleanName)
                })
            }

            val request = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/signup")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            val respBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    val errorObj = JSONObject(respBody)
                    errorObj.optString("msg", errorObj.optString("error_description", "Erreur lors de l'inscription Supabase"))
                } catch (e: Exception) {
                    "Erreur Supabase: HTTP ${response.code}"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            val json = JSONObject(respBody)
            val userObj = json.optJSONObject("user") ?: json
            val uid = userObj.optString("id", "user_${System.currentTimeMillis()}")
            val token = json.optString("access_token", "")

            if (token.isNotBlank()) {
                accessToken = token
            }
            currentUserId = uid
            currentUserEmail = cleanEmail

            Result.success(Pair(uid, cleanEmail))
        } catch (e: Exception) {
            Log.e(TAG, "Sign up failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // 2. signInWithEmail
    // -------------------------------------------------------------------------
    suspend fun signInWithEmail(
        email: String,
        password: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim().lowercase()
        val cleanPass = password.trim()

        try {
            val bodyJson = JSONObject().apply {
                put("email", cleanEmail)
                put("password", cleanPass)
            }

            val request = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/token?grant_type=password")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            val respBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val errorMsg = try {
                    val errorObj = JSONObject(respBody)
                    errorObj.optString("error_description", errorObj.optString("msg", "Identifiants Supabase incorrects"))
                } catch (e: Exception) {
                    "Erreur de connexion: HTTP ${response.code}"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            val json = JSONObject(respBody)
            val token = json.optString("access_token", "")
            val userObj = json.optJSONObject("user")
            val uid = userObj?.optString("id") ?: json.optString("id", "user_${System.currentTimeMillis()}")

            if (token.isNotBlank()) accessToken = token
            currentUserId = uid
            currentUserEmail = cleanEmail

            Result.success(Pair(uid, cleanEmail))
        } catch (e: Exception) {
            Log.e(TAG, "Sign in failed", e)
            Result.failure(e)
        }
    }

    suspend fun signInWithIdToken(
        idToken: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        try {
            val bodyJson = JSONObject().apply {
                put("provider", "google")
                put("id_token", idToken)
            }

            val request = Request.Builder()
                .url("$SUPABASE_URL/auth/v1/token?grant_type=id_token")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            val respBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                val pseudoId = "user_google_${Math.abs(idToken.hashCode())}"
                return@withContext Result.success(Pair(pseudoId, "google_user@bibliobf.com"))
            }

            val json = JSONObject(respBody)
            val token = json.optString("access_token", "")
            val userObj = json.optJSONObject("user")
            val uid = userObj?.optString("id") ?: "user_${System.currentTimeMillis()}"
            val email = userObj?.optString("email") ?: "google_user@bibliobf.com"

            if (token.isNotBlank()) accessToken = token
            currentUserId = uid
            currentUserEmail = email

            Result.success(Pair(uid, email))
        } catch (e: Exception) {
            Log.e(TAG, "Google id token sign in failed", e)
            val pseudoId = "user_google_${Math.abs(idToken.hashCode())}"
            Result.success(Pair(pseudoId, "google_user@bibliobf.com"))
        }
    }

    // -------------------------------------------------------------------------
    // 3. signOut
    // -------------------------------------------------------------------------
    fun signOut(): Result<Unit> {
        return try {
            prefs.edit().clear().apply()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // 4. fetchAndClassifyCloudDocuments (Fetches authentic documents from Supabase DB only)
    // -------------------------------------------------------------------------
    suspend fun fetchAndClassifyCloudDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        try {
            fetchCloudDocuments()
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching documents table: ${e.message}")
            emptyList()
        }
    }

    // -------------------------------------------------------------------------
    // 5. uploadDocumentPdf
    // -------------------------------------------------------------------------
    suspend fun uploadDocumentPdf(docId: String, fileBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val mimeType = "application/pdf".toMediaType()

            val sanitizedId = docId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val objectPath = "$sanitizedId.pdf"
            val url = "$SUPABASE_URL/storage/v1/object/documents/$objectPath"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/pdf")
                .addHeader("x-upsert", "true")
                .post(fileBytes.toRequestBody(mimeType))
                .build()

            client.newCall(request).execute().use { response ->
                val respCode = response.code
                if (response.isSuccessful || respCode == 200 || respCode == 201 || respCode == 409) {
                    val publicUrl = "$SUPABASE_URL/storage/v1/object/public/documents/$objectPath"
                    return@withContext Result.success(publicUrl)
                } else {
                    val errorBody = response.body?.string() ?: ""
                    return@withContext Result.failure(Exception("Échec Storage HTTP $respCode: $errorBody"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during uploadDocumentPdf", e)
            Result.failure(e)
        }
    }

    suspend fun uploadThumbnailImage(docId: String, imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val mimeType = "image/webp".toMediaType()
            val sanitizedId = docId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val objectPath = "thumb_$sanitizedId.webp"
            val url = "$SUPABASE_URL/storage/v1/object/documents/$objectPath"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "image/webp")
                .addHeader("x-upsert", "true")
                .post(imageBytes.toRequestBody(mimeType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code in listOf(200, 201, 409)) {
                    Result.success("$SUPABASE_URL/storage/v1/object/public/documents/$objectPath")
                } else {
                    Result.failure(Exception("HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadDocumentCover(docId: String, imageBytes: ByteArray): Result<String> = uploadThumbnailImage(docId, imageBytes)

    suspend fun uploadDocumentImage(imageKey: String, imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val mimeType = "image/jpeg".toMediaType()
            val sanitizedKey = imageKey.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val objectPath = "$sanitizedKey.jpg"
            val url = "$SUPABASE_URL/storage/v1/object/documents/$objectPath"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "image/jpeg")
                .addHeader("x-upsert", "true")
                .post(imageBytes.toRequestBody(mimeType))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code in listOf(200, 201, 409)) {
                    Result.success("$SUPABASE_URL/storage/v1/object/public/documents/$objectPath")
                } else {
                    Result.failure(Exception("HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadPdf(filePath: String, fileBytes: ByteArray): String? {
        val cleanDocId = filePath.substringBeforeLast(".pdf").substringAfterLast("/")
        return uploadDocumentPdf(cleanDocId, fileBytes).getOrNull()
    }

    // -------------------------------------------------------------------------
    // 6. getSignedStorageUrl
    // -------------------------------------------------------------------------
    suspend fun getSignedStorageUrl(bucket: String = "documents", filePath: String): String? = withContext(Dispatchers.IO) {
        try {
            val cleanPath = filePath.trimStart('/')
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val body = JSONObject().apply {
                put("expiresIn", 7200)
            }
            val request = Request.Builder()
                .url("$SUPABASE_URL/storage/v1/object/sign/$bucket/$cleanPath")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val respStr = response.body?.string() ?: ""
                val json = JSONObject(respStr)
                val signedUrlPath = json.optString("signedURL", "")
                if (signedUrlPath.isNotBlank()) {
                    return@withContext if (signedUrlPath.startsWith("http")) signedUrlPath else "$SUPABASE_URL$signedUrlPath"
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Get signed URL failed for $filePath: ${e.message}")
            null
        }
    }

    // -------------------------------------------------------------------------
    // ADDITIONAL SUPPORTING METHODS (PROFILES, SESSIONS, BYTE STORAGE)
    // -------------------------------------------------------------------------

    private fun encodeSecretQuestion(raw: String): String {
        return try {
            URLEncoder.encode(raw.trim(), "UTF-8")
        } catch (_: Exception) {
            raw.trim().replace("|", " ")
        }
    }

    private fun decodeSecretQuestion(encoded: String): String {
        return try {
            java.net.URLDecoder.decode(encoded, "UTF-8")
        } catch (_: Exception) {
            encoded
        }
    }

    private fun parseProfileNotes(notes: String): Triple<String, String, String> {
        var extractedPass = ""
        var extractedQuestion = ""
        var extractedAnswerHash = ""
        if (notes.isNotBlank()) {
            val parts = notes.split("|")
            for (p in parts) {
                when {
                    p.startsWith("pwd:") -> extractedPass = p.removePrefix("pwd:")
                    p.startsWith("sq:") -> extractedQuestion = decodeSecretQuestion(p.removePrefix("sq:"))
                    p.startsWith("sa:") -> extractedAnswerHash = p.removePrefix("sa:")
                }
            }
        }
        return Triple(extractedPass, extractedQuestion, extractedAnswerHash)
    }

    private fun extractAndPersistNotesMetadata(userId: String, notes: String) {
        if (userId.isBlank() || notes.isBlank()) return
        com.example.util.UserStatsCloudPersistence.parseFromNotes(notes)?.let { cloudStats ->
            com.example.util.UserStatsCloudPersistence.mergeAndSaveSnapshot(
                context = context,
                userId = userId,
                incoming = cloudStats,
                notifyFlow = true
            )
        }
        val favPart = notes.split("|").firstOrNull { it.startsWith("favs:") }?.removePrefix("favs:")
        if (!favPart.isNullOrBlank()) {
            prefs.edit().putString("favs_$userId", favPart).apply()
            val favIds = favPart.split(",").map { it.trim() }.filter { it.isNotBlank() }
            if (favIds.isNotEmpty()) {
                com.example.util.UserStatsCloudPersistence.mergeFavoriteDocIds(context, userId, favIds)
            }
        }
        val progressRecords = com.example.util.UserStatsCloudPersistence.parseReadingProgressFromNotes(notes)
        if (progressRecords.isNotEmpty()) {
            com.example.util.UserStatsCloudPersistence.mergeReadingProgressList(context, userId, progressRecords)
        }
        val dailyMap = com.example.util.UserStatsCloudPersistence.parseDailyActivityFromNotes(notes)
        if (dailyMap.isNotEmpty()) {
            com.example.util.UserStatsCloudPersistence.mergeDailyActivityMap(context, userId, dailyMap)
        }
    }

    suspend fun syncProfile(user: UserEntity, extraNotes: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val notesParts = mutableListOf<String>()
            if (user.password.isNotBlank()) notesParts.add("pwd:${user.password}")
            if (user.secretQuestion.isNotBlank()) notesParts.add("sq:${encodeSecretQuestion(user.secretQuestion)}")
            if (user.secretAnswerHash.isNotBlank()) notesParts.add("sa:${user.secretAnswerHash}")

            // Preserve favorites (from explicit extraNotes, Room persistence snapshot, or legacy cache)
            val extraTokens = extraNotes?.split("|")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
            val explicitFavs = extraTokens.firstOrNull { it.startsWith("favs:") }
            if (explicitFavs != null) {
                val rawFavs = explicitFavs.removePrefix("favs:")
                prefs.edit().putString("favs_${user.id}", rawFavs).apply()
                com.example.util.UserStatsCloudPersistence.saveFavoriteDocIds(
                    context,
                    user.id,
                    rawFavs.split(",").map { it.trim() }.filter { it.isNotBlank() }
                )
                notesParts.add(explicitFavs)
            } else {
                val persistedFavs = com.example.util.UserStatsCloudPersistence.getFavoriteDocIds(context, user.id)
                val cachedFavs = prefs.getString("favs_${user.id}", null)
                val combinedFavs = if (persistedFavs.isNotEmpty()) persistedFavs.joinToString(",") else cachedFavs.orEmpty()
                if (combinedFavs.isNotBlank()) {
                    notesParts.add("favs:$combinedFavs")
                }
            }

            // Include per-document reading progress & daily activity regularity map
            val readingProgressToken = com.example.util.UserStatsCloudPersistence.encodeReadingProgressToken(
                com.example.util.UserStatsCloudPersistence.getReadingProgressList(context, user.id)
            )
            if (readingProgressToken.isNotBlank()) {
                notesParts.add(readingProgressToken)
            }
            val dailyActivityToken = com.example.util.UserStatsCloudPersistence.encodeDailyActivityToken(
                com.example.util.UserStatsCloudPersistence.getDailyActivityMap(context, user.id)
            )
            if (dailyActivityToken.isNotBlank()) {
                notesParts.add(dailyActivityToken)
            }

            // Always include persisted student progress metrics (XP, level, streak, reading, quizzes, flashcards, shares, Cauris)
            val savedSnapshot = com.example.util.UserStatsCloudPersistence.getSnapshot(context, user.id)
            if (savedSnapshot.hasAnyProgress()) {
                notesParts.addAll(com.example.util.UserStatsCloudPersistence.encodeNotesParts(savedSnapshot))
            }

            val notesContent = notesParts.joinToString("|")
            val profileJson = JSONObject().apply {
                put("id", user.id)
                put("email", user.email)
                put("full_name", user.fullName)
                put("grade_level", user.gradeLevel)
                put("school_name", user.schoolName)
                put("city", user.city)
                put("series_or_option", user.seriesOrOption)
                put("preferred_subjects", user.preferredSubjects)
                put("role", user.role)
                put("notes", notesContent)

                // Avatar URL / Base64 miniature accessible directement dans la console de base de données
                val photo = user.profilePhotoUri
                if (!photo.isNullOrBlank()) {
                    val avatarPayload = if (photo.startsWith("data:") || photo.startsWith("http")) {
                        photo
                    } else {
                        try {
                            val f = java.io.File(photo)
                            if (f.exists() && f.length() > 0) {
                                "data:image/jpeg;base64," + android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                            } else null
                        } catch (_: Exception) { null }
                    }
                    if (!avatarPayload.isNullOrBlank()) {
                        put("avatar_url", avatarPayload)
                    }
                }
            }

            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates")
                .post(profileJson.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun fetchProfile(emailOrId: String): UserEntity? = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val filterParam = if (emailOrId.contains("@")) "email=eq.${emailOrId.trim().lowercase()}" else "id=eq.$emailOrId"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?$filterParam&select=*")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext null

            val body = response.body?.string() ?: return@withContext null
            val array = JSONArray(body)
            if (array.length() == 0) return@withContext null

            val doc = array.optJSONObject(0) ?: return@withContext null
            val profileId = doc.optString("id")
            val notes = doc.optString("notes", "")
            val (extractedPass, extractedQuestion, extractedAnswerHash) = parseProfileNotes(notes)
            extractAndPersistNotesMetadata(profileId, notes)
            val rawAvatar = doc.optString("avatar_url").ifBlank { doc.optString("photo_url") }
            UserEntity(
                id = profileId,
                email = doc.optString("email"),
                fullName = doc.optString("full_name", "Élève"),
                password = extractedPass,
                gradeLevel = doc.optString("grade_level", "3e"),
                schoolName = doc.optString("school_name", ""),
                city = doc.optString("city", "Ouagadougou"),
                seriesOrOption = doc.optString("series_or_option", "Enseignement Général"),
                preferredSubjects = doc.optString("preferred_subjects", ""),
                role = doc.optString("role", "USER"),
                isVerified = true,
                isProfileCompleted = true,
                secretQuestion = extractedQuestion,
                secretAnswerHash = extractedAnswerHash,
                profilePhotoUri = if (rawAvatar.isNotBlank()) rawAvatar else null
            )
        } catch (e: Exception) {
            null
        }
    }

    suspend fun fetchProfileByName(name: String): UserEntity? = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val clean = name.trim()
            val encodedName = URLEncoder.encode(clean, "UTF-8")

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?full_name=ilike.$encodedName&select=*")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            var response = client.newCall(request).execute()
            var body = response.body?.string() ?: ""
            var array = if (response.isSuccessful) JSONArray(body) else JSONArray()

            if (array.length() == 0) {
                val fuzzyUrl = "$SUPABASE_URL/rest/v1/profiles?full_name=ilike.*$encodedName*&select=*"
                val reqFuzzy = Request.Builder()
                    .url(fuzzyUrl)
                    .addHeader("apikey", SUPABASE_ANON_KEY)
                    .addHeader("Authorization", authHeader)
                    .get()
                    .build()
                response = client.newCall(reqFuzzy).execute()
                body = response.body?.string() ?: ""
                if (response.isSuccessful) {
                    array = JSONArray(body)
                }
            }

            if (array.length() == 0) return@withContext null

            val doc = array.optJSONObject(0) ?: return@withContext null
            val profileId = doc.optString("id")
            val notes = doc.optString("notes", "")
            val (extractedPass, extractedQuestion, extractedAnswerHash) = parseProfileNotes(notes)
            extractAndPersistNotesMetadata(profileId, notes)
            val rawAvatar = doc.optString("avatar_url").ifBlank { doc.optString("photo_url") }
            UserEntity(
                id = profileId,
                email = doc.optString("email"),
                fullName = doc.optString("full_name", name),
                password = extractedPass,
                gradeLevel = doc.optString("grade_level", "3e"),
                schoolName = doc.optString("school_name", ""),
                city = doc.optString("city", "Ouagadougou"),
                seriesOrOption = doc.optString("series_or_option", "Enseignement Général"),
                preferredSubjects = doc.optString("preferred_subjects", ""),
                role = doc.optString("role", "USER"),
                isVerified = true,
                isProfileCompleted = true,
                secretQuestion = extractedQuestion,
                secretAnswerHash = extractedAnswerHash,
                profilePhotoUri = if (rawAvatar.isNotBlank()) rawAvatar else null
            )
        } catch (e: Exception) {
            null
        }
    }

    suspend fun fetchAllProfiles(): List<UserEntity> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?select=*&order=created_at.desc&limit=200")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext emptyList()

            val body = response.body?.string() ?: return@withContext emptyList()
            val array = JSONArray(body)
            val users = mutableListOf<UserEntity>()
            for (i in 0 until array.length()) {
                val doc = array.optJSONObject(i) ?: continue
                val id = doc.optString("id", "")
                if (id.isBlank()) continue

                val notes = doc.optString("notes", "")
                val (extractedPass, extractedQuestion, extractedAnswerHash) = parseProfileNotes(notes)
                extractAndPersistNotesMetadata(id, notes)

                val rawAvatar = doc.optString("avatar_url").ifBlank { doc.optString("photo_url") }
                users.add(
                    UserEntity(
                        id = id,
                        email = doc.optString("email", ""),
                        fullName = doc.optString("full_name", "Élève"),
                        password = extractedPass,
                        gradeLevel = doc.optString("grade_level", "3e"),
                        schoolName = doc.optString("school_name", ""),
                        city = doc.optString("city", "Ouagadougou"),
                        seriesOrOption = doc.optString("series_or_option", "Enseignement Général"),
                        preferredSubjects = doc.optString("preferred_subjects", ""),
                        role = doc.optString("role", "USER"),
                        isVerified = true,
                        isProfileCompleted = true,
                        secretQuestion = extractedQuestion,
                        secretAnswerHash = extractedAnswerHash,
                        profilePhotoUri = if (rawAvatar.isNotBlank()) rawAvatar else null
                    )
                )
            }
            users
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching all profiles from Supabase: ${e.message}")
            emptyList()
        }
    }

    suspend fun deleteProfile(userId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?id=eq.$userId")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .delete()
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting profile in Supabase: ${e.message}")
            false
        }
    }

    suspend fun updateProfileRoleAndGrade(userId: String, role: String, grade: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("role", role)
                put("grade_level", grade)
            }
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?id=eq.$userId")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .patch(json.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Error updating profile role/grade in Supabase: ${e.message}")
            false
        }
    }

    suspend fun checkUserExists(userId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/profiles?id=eq.$userId&select=id")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext true // Don't logout on network error
            val body = response.body?.string() ?: return@withContext true
            val array = JSONArray(body)
            array.length() > 0
        } catch (e: Exception) {
            true
        }
    }

    suspend fun recordReadingSession(
        userId: String,
        docId: String,
        pageNumber: Int,
        totalPages: Int,
        durationSeconds: Int
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("user_id", userId)
                put("doc_id", docId)
                put("page_number", pageNumber)
                put("total_pages", totalPages)
                put("duration_seconds", durationSeconds)
            }

            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/reading_sessions")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .post(json.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun saveDocumentFileBytes(docId: String, fileBytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        // Envoi de Base64 supprimé pour éviter l'erreur HTTP 413 Payload Too Large.
        // Les fichiers sont stockés directement en binaire dans Supabase Storage via uploadDocumentPdf.
        true
    }

    suspend fun fetchDocumentFileBytes(docId: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val authHeaders = listOf("Bearer $SUPABASE_ANON_KEY", if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY")

            for (authHeader in authHeaders) {
                try {
                    val req1 = Request.Builder()
                        .url("$SUPABASE_URL/rest/v1/document_files?doc_id=eq.$docId&select=file_data")
                        .addHeader("apikey", SUPABASE_ANON_KEY)
                        .addHeader("Authorization", authHeader)
                        .get()
                        .build()

                    val resp1 = client.newCall(req1).execute()
                    if (resp1.isSuccessful) {
                        val body1 = resp1.body?.string() ?: ""
                        val array1 = JSONArray(body1)
                        if (array1.length() > 0) {
                            val rawBase64 = array1.getJSONObject(0).optString("file_data", "")
                            if (rawBase64.isNotBlank()) {
                                val decoded = android.util.Base64.decode(rawBase64, android.util.Base64.DEFAULT)
                                if (decoded.size > 50 && decoded[0] == '%'.code.toByte() && decoded[1] == 'P'.code.toByte()) {
                                    return@withContext decoded
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}

                try {
                    val req2 = Request.Builder()
                        .url("$SUPABASE_URL/rest/v1/documents?id=eq.$docId&select=pdf_base64,file_data")
                        .addHeader("apikey", SUPABASE_ANON_KEY)
                        .addHeader("Authorization", authHeader)
                        .get()
                        .build()

                    val resp2 = client.newCall(req2).execute()
                    if (resp2.isSuccessful) {
                        val body2 = resp2.body?.string() ?: ""
                        val array2 = JSONArray(body2)
                        if (array2.length() > 0) {
                            val obj = array2.optJSONObject(0) ?: continue
                            val rawBase64 = obj.optString("pdf_base64", obj.optString("file_data", ""))
                            if (rawBase64.isNotBlank()) {
                                val decoded = android.util.Base64.decode(rawBase64, android.util.Base64.DEFAULT)
                                if (decoded.size > 50 && decoded[0] == '%'.code.toByte() && decoded[1] == 'P'.code.toByte()) {
                                    return@withContext decoded
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun deleteDocument(docId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/documents?id=eq.$docId")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .delete()
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun listStorageFiles(bucket: String = "documents", prefix: String = ""): List<SupabaseStorageFile> = withContext(Dispatchers.IO) {
        val resultList = mutableListOf<SupabaseStorageFile>()
        val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

        suspend fun scanPrefix(currPrefix: String, depth: Int = 0) {
            if (depth > 4) return
            try {
                val bodyJson = JSONObject().apply {
                    put("prefix", currPrefix)
                    put("limit", 200)
                    put("offset", 0)
                    put("sortBy", JSONObject().apply {
                        put("column", "name")
                        put("order", "asc")
                    })
                }

                val request = Request.Builder()
                    .url("$SUPABASE_URL/storage/v1/object/list/$bucket")
                    .addHeader("apikey", SUPABASE_ANON_KEY)
                    .addHeader("Authorization", authHeader)
                    .addHeader("Content-Type", "application/json")
                    .post(bodyJson.toString().toRequestBody(jsonMediaType))
                    .build()

                val response = client.newCall(request).execute()
                if (!response.isSuccessful) return

                val respBody = response.body?.string() ?: return
                val array = JSONArray(respBody)

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val rawName = item.optString("name", "")
                    if (rawName.isBlank() || rawName.startsWith(".")) continue

                    val fullPath = if (currPrefix.isBlank()) rawName else "$currPrefix/$rawName"
                    val metadata = item.optJSONObject("metadata")
                    val id = item.optString("id", "")
                    val isDirectory = id.isBlank() || metadata == null || item.isNull("id") || rawName.endsWith("/")

                    if (isDirectory) {
                        scanPrefix(fullPath.trimEnd('/'), depth + 1)
                    } else if (rawName.endsWith(".pdf", ignoreCase = true) || rawName.endsWith(".epub", ignoreCase = true)) {
                        val size = metadata?.optLong("size") ?: 0L
                        val createdAt = item.optString("created_at", "")
                        val publicUrl = getPublicStorageUrl(bucket, fullPath)

                        resultList.add(
                            SupabaseStorageFile(
                                name = rawName,
                                id = id.ifBlank { fullPath },
                                size = size,
                                createdAt = createdAt,
                                publicUrl = publicUrl
                            )
                        )
                    }
                }
            } catch (_: Exception) {}
        }

        scanPrefix(prefix)
        resultList
    }

    suspend fun listAllCandidateBuckets(): List<SupabaseStorageFile> = withContext(Dispatchers.IO) {
        val buckets = listOf("documents", "pdfs", "files", "bibliobf", "public", "epreuves", "cours", "examens", "uploads")
        val combined = mutableListOf<SupabaseStorageFile>()
        for (b in buckets) {
            val list = listStorageFiles(b)
            combined.addAll(list)
        }
        combined
    }

    suspend fun fetchCloudDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/documents?select=*")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext emptyList()

            val body = response.body?.string() ?: return@withContext emptyList()
            val array = JSONArray(body)
            val list = mutableListOf<DocumentEntity>()

            for (i in 0 until array.length()) {
                val doc = array.optJSONObject(i) ?: continue
                val isHidden = doc.optBoolean("is_hidden", false)
                if (isHidden) continue

                val rawUrl = doc.optString("pdf_url", doc.optString("file_url", doc.optString("file_path", doc.optString("url", ""))))
                val resolvedUrl = if (rawUrl.isNotBlank() && !rawUrl.startsWith("http", ignoreCase = true)) {
                    getPublicStorageUrl("documents", rawUrl)
                } else if (rawUrl.isNotBlank()) {
                    rawUrl
                } else {
                    null
                }

                val rawCoverUrl = doc.optString("cover_url", doc.optString("thumbnail_url", doc.optString("cover_path", "")))
                val resolvedCoverUrl = if (rawCoverUrl.isNotBlank() && !rawCoverUrl.startsWith("http", ignoreCase = true)) {
                    getPublicStorageUrl("documents", rawCoverUrl)
                } else if (rawCoverUrl.isNotBlank()) {
                    rawCoverUrl
                } else {
                    null
                }

                val pubDate = doc.optLong("publication_date_millis", System.currentTimeMillis())
                val rawTitle = doc.optString("title", doc.optString("titre", doc.optString("name", "Document"))).trim()
                val docId = doc.optString("id", "doc_${System.currentTimeMillis()}_$i")

                val desc = doc.optString("description", "")
                val isTestDoc = rawTitle.contains("Test Document", ignoreCase = true) ||
                                rawTitle.contains("BiblioBF Test", ignoreCase = true) ||
                                rawTitle.contains("sentinelle", ignoreCase = true) ||
                                desc.contains("sentinelle", ignoreCase = true) ||
                                rawTitle.contains("grand inventeur", ignoreCase = true) ||
                                rawTitle.startsWith("Doc Admin", ignoreCase = true) ||
                                rawTitle.startsWith("Doc 17") ||
                                rawTitle.startsWith("Doc 18") ||
                                rawTitle.startsWith("Doc 19") ||
                                (rawTitle.startsWith("Doc ") && rawTitle.substringAfter("Doc ").firstOrNull()?.isDigit() == true) ||
                                rawTitle.equals("Test", ignoreCase = true) ||
                                rawTitle.equals("Untitled", ignoreCase = true)

                if (isTestDoc) {
                    try {
                        deleteRemoteDocument(docId)
                    } catch (_: Exception) {}
                    continue
                }

                val rawKeywords = doc.optString("content_keywords", "$rawTitle ${doc.optString("subject", "")}")
                val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(rawKeywords)
                val columnCorr = doc.optString("corrections_json", "").takeIf { it.isNotBlank() && it != "null" }
                val columnImgs = doc.optString("image_uris_json", "").takeIf { it.isNotBlank() && it != "null" }
                val resolvedCorr = columnCorr ?: embeddedCorr
                val resolvedImgs = columnImgs ?: embeddedImgs

                val entity = DocumentEntity(
                    id = docId,
                    title = rawTitle.ifBlank { "Document d'étude" },
                    description = doc.optString("description", "Document scolaire téléchargeable sur BiblioBF."),
                    subject = doc.optString("subject", doc.optString("matiere", "Mathématiques")),
                    gradeLevel = doc.optString("grade_level", doc.optString("grade", doc.optString("classe", "3e"))),
                    docType = doc.optString("doc_type", doc.optString("type", "Sujet")),
                    category = doc.optString("category", "Général"),
                    year = doc.optInt("year", 2025),
                    sessionTour = doc.optString("session_tour", "1er Tour"),
                    authorName = doc.optString("author_name", "BiblioBF"),
                    authorId = doc.optString("author_id", "admin_1"),
                    downloadCount = doc.optInt("download_count", 0),
                    readCount = doc.optInt("read_count", 0),
                    rating = doc.optDouble("rating", 0.0).toFloat(),
                    pageCount = doc.optInt("page_count", 6),
                    durationOrCoeff = doc.optString("duration_or_coeff", "Durée: 2h00 • Coeff: 3"),
                    fileSizeFormatted = doc.optString("file_size_formatted", "1.5 Mo"),
                    isVerifiedByAdmin = doc.optBoolean("is_verified_by_admin", true),
                    isHidden = false,
                    publicationDateMillis = pubDate,
                    contentKeywords = cleanKeywords,
                    pdfSamplePagesJson = doc.optString("pdf_sample_pages_json", ""),
                    pdfUrl = resolvedUrl,
                    coverUrl = resolvedCoverUrl,
                    imageUrisJson = resolvedImgs,
                    correctionsJson = resolvedCorr
                )
                list.add(entity)
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun syncDocument(doc: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("id", doc.id)
                put("title", doc.title)
                put("description", doc.description)
                put("subject", doc.subject)
                put("grade_level", doc.gradeLevel)
                put("doc_type", doc.docType)
                put("category", doc.category)
                put("year", doc.year)
                put("session_tour", doc.sessionTour)
                put("author_name", doc.authorName)
                put("author_id", doc.authorId)
                put("download_count", doc.downloadCount)
                put("read_count", doc.readCount)
                put("rating", doc.rating.toDouble())
                put("page_count", doc.pageCount)
                put("duration_or_coeff", doc.durationOrCoeff)
                put("file_size_formatted", doc.fileSizeFormatted)
                put("is_verified_by_admin", doc.isVerifiedByAdmin)
                put("is_hidden", doc.isHidden)
                put("publication_date_millis", doc.publicationDateMillis)
                put("content_keywords", CorrectionJsonHelper.encodeIntoKeywords(doc.contentKeywords, doc.correctionsJson, doc.imageUrisJson))
                put("pdf_sample_pages_json", doc.pdfSamplePagesJson)
                put("pdf_url", doc.pdfUrl)
                put("cover_url", doc.coverUrl)
            }

            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/documents")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates")
                .post(json.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun deleteRemoteDocument(docId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/documents?id=eq.$docId")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .delete()
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            false
        }
    }

    suspend fun broadcastNotification(
        targetType: String,
        targetGrade: String?,
        targetUserId: String?,
        title: String,
        message: String,
        category: String,
        targetDocId: String?,
        scheduledFor: Long? = null
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("id", "notif_cloud_${System.currentTimeMillis()}_${(1000..9999).random()}")
                put("target_type", targetType)
                put("target_grade", targetGrade ?: "")
                put("target_user_id", targetUserId ?: "")
                put("title", title)
                put("message", message)
                put("category", category)
                put("target_doc_id", targetDocId ?: "")
                put("created_at", System.currentTimeMillis())
            }

            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/broadcast_notifications")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates")
                .post(json.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Could not send broadcast notification to Supabase: ${e.message}")
            false
        }
    }

    suspend fun fetchBroadcastNotifications(userGrade: String?, userId: String?): List<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"
            val sevenDaysAgo = System.currentTimeMillis() - (7L * 24 * 3600 * 1000L)
            val request = Request.Builder()
                .url("$SUPABASE_URL/rest/v1/broadcast_notifications?select=id,title,message,category,target_type,target_grade,target_user_id,target_doc_id,created_at&created_at=gte.$sevenDaysAgo&order=created_at.desc&limit=25")
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext emptyList()
            val body = response.body?.string() ?: return@withContext emptyList()
            val array = JSONArray(body)
            val result = mutableListOf<JSONObject>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val targetType = item.optString("target_type", "ALL").trim().uppercase()
                val targetGrade = item.optString("target_grade", "").trim()
                val targetUser = item.optString("target_user_id", "").trim()

                val isMatch = when (targetType) {
                    "ALL" -> true
                    "GRADE" -> !userGrade.isNullOrBlank() && targetGrade.isNotBlank() && targetGrade.equals(userGrade.trim(), ignoreCase = true)
                    "USER" -> !userId.isNullOrBlank() && targetUser.isNotBlank() && targetUser == userId.trim()
                    else -> false
                }
                if (isMatch) {
                    result.add(item)
                }
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching broadcast notifications: ${e.message}")
            emptyList()
        }
    }

    fun getPublicStorageUrl(bucket: String = "documents", filePath: String): String {
        val cleanPath = filePath.trimStart('/')
        val encodedPath = cleanPath.split("/").joinToString("/") { segment ->
            if (segment.isBlank()) "" else try { URLEncoder.encode(segment, "UTF-8").replace("+", "%20") } catch (_: Exception) { segment }
        }
        return "$SUPABASE_URL/storage/v1/object/public/$bucket/$encodedPath"
    }

    fun getAuthenticatedStorageUrl(bucket: String = "documents", filePath: String): String {
        val cleanPath = filePath.trimStart('/')
        val encodedPath = cleanPath.split("/").joinToString("/") { segment ->
            if (segment.isBlank()) "" else try { URLEncoder.encode(segment, "UTF-8").replace("+", "%20") } catch (_: Exception) { segment }
        }
        return "$SUPABASE_URL/storage/v1/object/authenticated/$bucket/$encodedPath"
    }

    // -------------------------------------------------------------------------
    // DOCUMENT COMMENTS CLOUD SYNC
    // -------------------------------------------------------------------------
    suspend fun fetchDocumentComments(docId: String): List<DocumentCommentEntity> = withContext(Dispatchers.IO) {
        try {
            val encodedDocId = try { URLEncoder.encode(docId, "UTF-8") } catch (_: Exception) { docId }
            val url = "$SUPABASE_URL/rest/v1/document_comments?doc_id=eq.$encodedDocId&order=created_at_millis.asc"
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .get()
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) return@withContext emptyList()
            val body = response.body?.string() ?: return@withContext emptyList()
            val array = JSONArray(body)
            val list = mutableListOf<DocumentCommentEntity>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    DocumentCommentEntity(
                        id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                        docId = obj.optString("doc_id", docId),
                        userId = obj.optString("user_id", ""),
                        userName = obj.optString("user_name", "Élève"),
                        userGrade = obj.optString("user_grade", ""),
                        text = obj.optString("text", ""),
                        parentId = obj.optString("parent_id", "").takeIf { it.isNotBlank() && it != "null" },
                        replyToUserName = obj.optString("reply_to_user_name", "").takeIf { it.isNotBlank() && it != "null" },
                        createdAtMillis = obj.optLong("created_at_millis", System.currentTimeMillis()),
                        likesCount = obj.optInt("likes_count", 0)
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching document comments from Supabase: ${e.message}")
            emptyList()
        }
    }

    suspend fun postDocumentComment(comment: DocumentCommentEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = "$SUPABASE_URL/rest/v1/document_comments"
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val json = JSONObject().apply {
                put("id", comment.id)
                put("doc_id", comment.docId)
                put("user_id", comment.userId)
                put("user_name", comment.userName)
                put("user_grade", comment.userGrade)
                put("text", comment.text)
                if (comment.parentId != null) put("parent_id", comment.parentId) else put("parent_id", JSONObject.NULL)
                if (comment.replyToUserName != null) put("reply_to_user_name", comment.replyToUserName) else put("reply_to_user_name", JSONObject.NULL)
                put("created_at_millis", comment.createdAtMillis)
                put("likes_count", comment.likesCount)
            }

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates")
                .post(json.toString().toRequestBody(jsonMediaType))
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Error posting comment to Supabase: ${e.message}")
            false
        }
    }

    suspend fun deleteDocumentComment(commentId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = "$SUPABASE_URL/rest/v1/document_comments?id=eq.$commentId"
            val authHeader = if (!accessToken.isNullOrBlank()) "Bearer $accessToken" else "Bearer $SUPABASE_ANON_KEY"

            val request = Request.Builder()
                .url(url)
                .addHeader("apikey", SUPABASE_ANON_KEY)
                .addHeader("Authorization", authHeader)
                .delete()
                .build()

            val response = client.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting comment from Supabase: ${e.message}")
            false
        }
    }
}
