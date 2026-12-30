package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentCommentEntity
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import com.example.util.CloudReadingProgressRecord
import com.example.util.CloudUserStatsSnapshot
import com.example.util.NetworkHelper
import com.example.util.UserStatsCloudPersistence
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.TimeUnit

data class FirestoreSyncResult(
    val succeeded: Boolean,
    val isQuotaExceeded: Boolean = false,
    val isPermissionDenied: Boolean = false,
    val errorMessage: String? = null
)

class FirebaseService(private val context: Context) {

    companion object {
        private const val TAG = "FirebaseService"
        private const val COLLECTION_DOCUMENTS = "bibliobf_documents"
        private const val COLLECTION_USERS = "bibliobf_users"
        private const val COLLECTION_COMMENTS = "bibliobf_comments"
        private const val COLLECTION_NOTIFICATIONS = "bibliobf_notifications"
        private const val COLLECTION_READING_SESSIONS = "bibliobf_reading_sessions"
        private const val COLLECTION_FILE_CHUNKS = "bibliobf_file_chunks"
        private const val COLLECTION_APP_ERRORS = "bibliobf_app_errors"
        const val FIRESTORE_FILE_PREFIX = "firestore://file/"
        private const val CHUNK_SIZE_BYTES = 700 * 1024 // 700 Ko par chunk (sous la limite de 1 Mio Firestore)
        private const val MAX_FILE_UPLOAD_BYTES = 25 * 1024 * 1024 // 25 Mo max
        private const val DOCUMENTS_RATE_LIMIT_BACKOFF_MS = 30L * 60L * 1000L // 30 min backoff on HTTP 429
        private const val NOTIFICATIONS_RATE_LIMIT_BACKOFF_MS = 15L * 60L * 1000L // 15 min backoff on HTTP 429
        @Volatile
        private var documentsRateLimitedUntilMs: Long = 0L
        @Volatile
        private var notificationsRateLimitedUntilMs: Long = 0L

        internal fun isQuotaExceededResponse(code: Int, body: String?): Boolean {
            return code == 429 ||
                body?.contains("RESOURCE_EXHAUSTED", ignoreCase = true) == true ||
                body?.contains("Quota limit exceeded", ignoreCase = true) == true
        }

        internal fun isDocumentsQuotaBackedOff(nowMs: Long = System.currentTimeMillis()): Boolean {
            return nowMs < documentsRateLimitedUntilMs
        }

        private fun markDocumentsQuotaExceeded(nowMs: Long = System.currentTimeMillis()) {
            documentsRateLimitedUntilMs = nowMs + DOCUMENTS_RATE_LIMIT_BACKOFF_MS
        }

        internal fun isNotificationsQuotaBackedOff(nowMs: Long = System.currentTimeMillis()): Boolean {
            return nowMs < notificationsRateLimitedUntilMs
        }

        private fun markNotificationsQuotaExceeded(nowMs: Long = System.currentTimeMillis()) {
            notificationsRateLimitedUntilMs = nowMs + NOTIFICATIONS_RATE_LIMIT_BACKOFF_MS
        }
    }

    init {
        try {
            com.example.util.ensureFirebaseApp(context)
        } catch (e: Throwable) {
            Log.w(TAG, "FirebaseApp init caught: ${e.message}")
        }
    }

    private val auth: FirebaseAuth? by lazy {
        try {
            FirebaseAuth.getInstance()
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase Auth not available: ${e.message}")
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            com.example.util.ensureFirebaseApp(context)
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { "ai-studio-android-bibliobf-a83d9e6e-2b19-4d42-b4e8-4f90d8f25d53" }
            if (dbId.isNotBlank()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (_: Throwable) {
            try {
                FirebaseFirestore.getInstance()
            } catch (fallbackErr: Throwable) {
                Log.w(TAG, "Firestore not available: ${fallbackErr.message}")
                null
            }
        }
    }

    val isFirebaseAvailable: Boolean
        get() = auth != null && firestore != null

    val currentFirebaseUser: FirebaseUser?
        get() = auth?.currentUser

    // -------------------------------------------------------------
    // AUTHENTICATION (EMAIL, GOOGLE, & SIMPLE STUDENT SESSION)
    // -------------------------------------------------------------

    private fun buildFirebaseAuthPassword(rawPass: String): String {
        val clean = rawPass.trim()
        return if (clean.length >= 6) clean else "${clean}::bf2026"
    }

    suspend fun signInWithEmail(email: String, pass: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext Result.failure(Exception("Firebase Auth non disponible."))
        try {
            val authResult = withTimeoutOrNull(10_000L) {
                firebaseAuth.signInWithEmailAndPassword(email.trim().lowercase(), buildFirebaseAuthPassword(pass)).await()
            }
            if (authResult != null) {
                Result.success(authResult.user)
            } else {
                Result.failure(Exception("Délai d'attente Firebase dépassé."))
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase signIn caught: ${e.message}")
            Result.failure(Exception(e.message ?: "Erreur Firebase Auth"))
        }
    }

    suspend fun signUpWithEmail(email: String, pass: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext Result.failure(Exception("Firebase Auth non disponible."))
        try {
            val authResult = withTimeoutOrNull(10_000L) {
                firebaseAuth.createUserWithEmailAndPassword(email.trim().lowercase(), buildFirebaseAuthPassword(pass)).await()
            }
            if (authResult != null) {
                Result.success(authResult.user)
            } else {
                Result.failure(Exception("Délai d'attente Firebase dépassé."))
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Firebase signUp caught: ${e.message}")
            Result.failure(Exception(e.message ?: "Erreur Firebase Auth"))
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext Result.failure(Exception("Firebase Auth non disponible."))
        try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val authResult = withTimeoutOrNull(12_000L) {
                firebaseAuth.signInWithCredential(credential).await()
            } ?: return@withContext Result.failure(Exception("Délai d'attente Google Auth dépassé."))

            val firebaseUser = authResult.user
                ?: return@withContext Result.failure(Exception("Utilisateur Google introuvable."))
            val uid = firebaseUser.uid
            val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
            Result.success(uid to email)
        } catch (e: Throwable) {
            Log.w(TAG, "Google ID token signIn caught: ${e.message}")
            Result.failure(Exception(e.message ?: "Échec de l'authentification Google."))
        }
    }

    /**
     * Ensures a FirebaseAuth session is established best-effort for email or simple student accounts
     * without interrupting offline or slow-network logins if Email/Password is disabled in console.
     */
    suspend fun ensureFirebaseAuthSession(email: String, rawPassword: String): FirebaseUser? = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext null
        val cleanEmail = email.trim().lowercase()
        if (!cleanEmail.contains("@")) return@withContext firebaseAuth.currentUser
        val existing = firebaseAuth.currentUser
        if (existing != null && existing.email?.equals(cleanEmail, ignoreCase = true) == true) {
            return@withContext existing
        }
        val effectivePass = buildFirebaseAuthPassword(rawPassword.ifBlank { "bibliobf_sync" })
        try {
            val signInRes = withTimeoutOrNull(7_000L) {
                firebaseAuth.signInWithEmailAndPassword(cleanEmail, effectivePass).await()
            }
            if (signInRes?.user != null) return@withContext signInRes.user
        } catch (_: Throwable) {
            // Try account creation below (e.g. newly migrated simple/legacy account)
        }
        try {
            val signUpRes = withTimeoutOrNull(7_000L) {
                firebaseAuth.createUserWithEmailAndPassword(cleanEmail, effectivePass).await()
            }
            if (signUpRes?.user != null) return@withContext signUpRes.user
        } catch (e: Throwable) {
            Log.d(TAG, "FirebaseAuth background session setup skipped: ${e.message}")
        }
        firebaseAuth.currentUser
    }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (e: Exception) {
            Log.e(TAG, "Error on signOut", e)
        }
    }

    suspend fun deleteCurrentAuthUser(): Boolean = withContext(Dispatchers.IO) {
        val currentUser = auth?.currentUser ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                currentUser.delete().await()
                true
            } ?: false
        } catch (e: Throwable) {
            Log.w(TAG, "FirebaseAuth user delete warning: ${e.message}")
            false
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE CHUNKED FILE STORAGE (100% GRATUIT - PLAN SPARK)
    // Stocke PDF, vignettes, images scannées et corrigés sans Storage payant
    // -------------------------------------------------------------

    internal fun sanitizeFirestoreId(raw: String, maxLen: Int = 160): String {
        return raw.trim()
            .replace(Regex("[^a-zA-Z0-9_.@-]"), "_")
            .ifBlank { "id_${System.currentTimeMillis()}" }
            .take(maxLen)
    }

    private fun sanitizePathSegment(raw: String): String {
        return raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    private fun uploadChunkViaRest(
        chunkId: String,
        fileKey: String,
        chunkIndex: Int,
        totalChunks: Int,
        mimeType: String,
        slice: ByteArray,
        createdAt: Long
    ): Boolean {
        val cfg = resolveFirestoreRestConfig() ?: return false
        val (projectId, apiKey, dbId) = cfg
        return try {
            val encodedId = URLEncoder.encode(chunkId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_FILE_CHUNKS/$encodedId?key=$apiKey"
            val fieldsObj = JSONObject()
                .put("id", JSONObject().put("stringValue", chunkId))
                .put("fileKey", JSONObject().put("stringValue", fileKey))
                .put("chunkIndex", JSONObject().put("integerValue", chunkIndex.toString()))
                .put("totalChunks", JSONObject().put("integerValue", totalChunks.toString()))
                .put("mimeType", JSONObject().put("stringValue", mimeType))
                .put("data", JSONObject().put("bytesValue", android.util.Base64.encodeToString(slice, android.util.Base64.NO_WRAP)))
                .put("createdAt", JSONObject().put("integerValue", createdAt.toString()))
            val body = JSONObject().put("fields", fieldsObj).toString()
            val resp = executeRestRequest("PATCH", endpoint, body)
            resp != null && resp.code in 200..299
        } catch (e: Throwable) {
            Log.w(TAG, "REST chunk upload error for $chunkId: ${e.message}")
            false
        }
    }

    private suspend fun uploadChunkedBytes(
        fileKey: String,
        bytes: ByteArray,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) return@withContext Result.failure(Exception("Fichier vide."))
        if (bytes.size > MAX_FILE_UPLOAD_BYTES) {
            return@withContext Result.failure(Exception("Fichier trop volumineux (> 25 Mo)."))
        }
        try {
            val cleanKey = sanitizePathSegment(fileKey).ifBlank { "file" }.take(180)
            val cleanMime = mimeType.take(80)
            val totalChunks = ((bytes.size + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).coerceAtLeast(1)
            val now = System.currentTimeMillis()
            val db = firestore

            for (index in 0 until totalChunks) {
                val start = index * CHUNK_SIZE_BYTES
                val end = minOf(bytes.size, start + CHUNK_SIZE_BYTES)
                val slice = bytes.copyOfRange(start, end)
                val chunkId = "${cleanKey}_c$index".take(200)
                var chunkOk = uploadChunkViaRest(
                    chunkId = chunkId,
                    fileKey = cleanKey,
                    chunkIndex = index,
                    totalChunks = totalChunks,
                    mimeType = cleanMime,
                    slice = slice,
                    createdAt = now
                )
                if (!chunkOk && db != null) {
                    val payload = hashMapOf<String, Any>(
                        "id" to chunkId,
                        "fileKey" to cleanKey,
                        "chunkIndex" to index,
                        "totalChunks" to totalChunks,
                        "mimeType" to cleanMime,
                        "data" to Blob.fromBytes(slice),
                        "createdAt" to now
                    )
                    chunkOk = withTimeoutOrNull(20_000L) {
                        db.collection(COLLECTION_FILE_CHUNKS)
                            .document(chunkId)
                            .set(payload)
                            .await()
                        true
                    } == true
                }
                if (!chunkOk) {
                    return@withContext Result.failure(Exception("Délai dépassé lors de l'envoi du bloc $index/$totalChunks."))
                }
            }
            Result.success("$FIRESTORE_FILE_PREFIX$cleanKey")
        } catch (e: Throwable) {
            Log.w(TAG, "uploadChunkedBytes error for $fileKey: ${e.message}")
            Result.failure(Exception(e.message ?: "Erreur lors de l'enregistrement Firestore"))
        }
    }

    private val relayHttp11Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val relayHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun uploadToGithubRelay(
        fileName: String,
        bytes: ByteArray,
        mimeType: String
    ): String? {
        val baseUrl = BuildConfig.GITHUB_UPLOAD_RELAY_URL.trim().trimEnd('/')
        if (baseUrl.isBlank() || bytes.isEmpty()) return null
        val cleanName = sanitizePathSegment(fileName).ifBlank { "file.bin" }.take(160)
        val encodedName = URLEncoder.encode(cleanName, "UTF-8")
        val endpoint = "$baseUrl/upload?name=$encodedName"
        for (client in listOf(relayHttp11Client, relayHttpClient)) {
            try {
                val body = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
                val req = Request.Builder()
                    .url(endpoint)
                    .post(body)
                    .addHeader("X-App-Client", "BiblioBF-Android")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w(TAG, "GitHub relay upload HTTP ${resp.code} for $cleanName")
                        return null
                    }
                    val raw = resp.body?.string().orEmpty()
                    val json = JSONObject(raw)
                    val url = json.optString("url", "").trim()
                    if (url.startsWith("https://")) return url
                }
            } catch (e: Throwable) {
                Log.w(TAG, "GitHub relay upload attempt failed for $fileName: ${e.message}")
            }
        }
        return null
    }

    suspend fun uploadDocumentPdf(docId: String, fileBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        val cleanId = sanitizePathSegment(docId).removeSuffix(".pdf")
        val relayUrl = uploadToGithubRelay("$cleanId.pdf", fileBytes, "application/pdf")
        if (!relayUrl.isNullOrBlank()) {
            return@withContext Result.success(relayUrl)
        }
        uploadChunkedBytes("pdf_$cleanId", fileBytes, "application/pdf")
    }

    suspend fun uploadThumbnailImage(docId: String, imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) return@withContext Result.failure(Exception("Vignette vide."))
        val cleanId = sanitizePathSegment(docId).removePrefix("thumb_").removeSuffix(".webp")
        val relayUrl = uploadToGithubRelay("thumb_$cleanId.webp", imageBytes, "image/webp")
        if (!relayUrl.isNullOrBlank()) {
            return@withContext Result.success(relayUrl)
        }
        if (imageBytes.size <= 75_000) {
            val b64 = android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
            return@withContext Result.success("data:image/webp;base64,$b64")
        }
        uploadChunkedBytes("thumb_$cleanId", imageBytes, "image/webp")
    }

    suspend fun uploadDocumentCover(docId: String, imageBytes: ByteArray): Result<String> =
        uploadThumbnailImage(docId, imageBytes)

    suspend fun uploadDocumentImage(imageKey: String, imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = sanitizePathSegment(imageKey).removeSuffix(".jpg").removeSuffix(".jpeg")
        val relayUrl = uploadToGithubRelay("$cleanKey.jpg", imageBytes, "image/jpeg")
        if (!relayUrl.isNullOrBlank()) {
            return@withContext Result.success(relayUrl)
        }
        uploadChunkedBytes("img_$cleanKey", imageBytes, "image/jpeg")
    }

    suspend fun uploadAvatarImage(userId: String, imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) return@withContext Result.failure(Exception("Avatar vide."))
        if (imageBytes.size <= 90_000) {
            val b64 = android.util.Base64.encodeToString(imageBytes, android.util.Base64.NO_WRAP)
            return@withContext Result.success("data:image/jpeg;base64,$b64")
        }
        val cleanId = sanitizePathSegment(userId)
        uploadChunkedBytes("avatar_$cleanId", imageBytes, "image/jpeg")
    }

    suspend fun getStorageDownloadUrl(storagePath: String): String? =
        if (storagePath.startsWith(FIRESTORE_FILE_PREFIX) || storagePath.startsWith("data:")) storagePath else null

    suspend fun downloadStorageBytes(storagePath: String, maxBytes: Long = 30L * 1024L * 1024L): ByteArray? = withContext(Dispatchers.IO) {
        val raw = storagePath.trim()
        if (raw.isBlank()) return@withContext null

        if (raw.startsWith("data:", ignoreCase = true) && raw.contains("base64,")) {
            return@withContext try {
                val b64 = raw.substringAfter("base64,")
                android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            } catch (_: Throwable) {
                null
            }
        }

        val normalized = raw
            .removePrefix(FIRESTORE_FILE_PREFIX)
            .trimStart('/')
            .removePrefix("documents/")
            .removePrefix("corrections/")
        val cleanNoPdf = sanitizePathSegment(normalized.removeSuffix(".pdf"))
        val cleanExact = sanitizePathSegment(normalized)

        val candidateKeys = listOf(
            cleanExact,
            cleanNoPdf,
            "pdf_$cleanNoPdf",
            "img_$cleanNoPdf",
            "thumb_$cleanNoPdf"
        ).filter { it.isNotBlank() }.distinct()

        // 1. Direct HTTPS REST :runQuery first (immune to VPN gRPC stalls)
        fetchStorageChunksViaRest(candidateKeys, maxBytes)?.let { return@withContext it }

        // 2. Firestore gRPC SDK fallback
        val db = firestore ?: return@withContext null
        for (fileKey in candidateKeys) {
            try {
                val snapshot = withTimeoutOrNull(90_000L) {
                    db.collection(COLLECTION_FILE_CHUNKS)
                        .whereEqualTo("fileKey", fileKey)
                        .get()
                        .await()
                }
                val docs = snapshot?.documents.orEmpty()
                if (docs.isEmpty()) continue

                val sorted = docs.sortedBy { (it.get("chunkIndex") as? Number)?.toInt() ?: 0 }
                val expectedTotal = (sorted.firstOrNull()?.get("totalChunks") as? Number)?.toInt() ?: sorted.size
                if (sorted.size < expectedTotal) {
                    Log.w(TAG, "Incomplete chunked file $fileKey: ${sorted.size}/$expectedTotal")
                    continue
                }

                val out = ByteArrayOutputStream()
                var totalRead = 0L
                var aborted = false
                for ((expectedIdx, chunkDoc) in sorted.withIndex()) {
                    val idx = (chunkDoc.get("chunkIndex") as? Number)?.toInt() ?: expectedIdx
                    if (idx != expectedIdx) {
                        aborted = true
                        break
                    }
                    val blobBytes = chunkDoc.getBlob("data")?.toBytes()
                    if (blobBytes == null || blobBytes.isEmpty()) {
                        aborted = true
                        break
                    }
                    totalRead += blobBytes.size
                    if (totalRead > maxBytes) {
                        aborted = true
                        break
                    }
                    out.write(blobBytes)
                }
                if (!aborted && totalRead > 0L) {
                    return@withContext out.toByteArray()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "downloadStorageBytes chunk fetch failed for $fileKey: ${e.message}")
            }
        }
        null
    }

    private fun fetchStorageChunksViaRest(candidateKeys: List<String>, maxBytes: Long): ByteArray? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"

        for (fileKey in candidateKeys) {
            try {
                val structuredQuery = JSONObject().apply {
                    put("from", JSONArray().apply {
                        put(JSONObject().apply { put("collectionId", COLLECTION_FILE_CHUNKS) })
                    })
                    put("where", JSONObject().apply {
                        put("fieldFilter", JSONObject().apply {
                            put("field", JSONObject().apply { put("fieldPath", "fileKey") })
                            put("op", "EQUAL")
                            put("value", JSONObject().apply { put("stringValue", fileKey) })
                        })
                    })
                    put("limit", 120)
                }
                val resp = executeRestRequest(
                    method = "POST",
                    endpoint = endpoint,
                    jsonBody = JSONObject().put("structuredQuery", structuredQuery).toString(),
                    slowRead = true
                )
                    ?: continue
                if (resp.code !in 200..299) continue
                val raw = resp.body.trim()
                if (!raw.startsWith("[")) continue

                val arr = JSONArray(raw)
                data class RestChunk(val index: Int, val total: Int, val bytes: ByteArray)
                val chunks = mutableListOf<RestChunk>()
                for (i in 0 until arr.length()) {
                    val docObj = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
                    val fields = docObj.optJSONObject("fields") ?: continue
                    val idx = fields.optJSONObject("chunkIndex")?.optString("integerValue")?.toIntOrNull() ?: i
                    val total = fields.optJSONObject("totalChunks")?.optString("integerValue")?.toIntOrNull() ?: 1
                    val b64 = fields.optJSONObject("data")?.optString("bytesValue").orEmpty()
                    if (b64.isBlank()) continue
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    if (bytes.isNotEmpty()) {
                        chunks.add(RestChunk(idx, total, bytes))
                    }
                }
                if (chunks.isEmpty()) continue
                val sorted = chunks.sortedBy { it.index }
                val expectedTotal = sorted.first().total.coerceAtLeast(1)
                if (sorted.size < expectedTotal) {
                    Log.w(TAG, "Incomplete REST chunked file $fileKey: ${sorted.size}/$expectedTotal")
                    continue
                }
                val out = ByteArrayOutputStream()
                var totalRead = 0L
                var aborted = false
                for ((expectedIdx, chunk) in sorted.withIndex()) {
                    if (chunk.index != expectedIdx) {
                        aborted = true
                        break
                    }
                    totalRead += chunk.bytes.size
                    if (totalRead > maxBytes) {
                        aborted = true
                        break
                    }
                    out.write(chunk.bytes)
                }
                if (!aborted && totalRead > 0L) {
                    return out.toByteArray()
                }
            } catch (e: Throwable) {
                Log.w(TAG, "REST chunk fetch failed for $fileKey: ${e.message}")
            }
        }
        return null
    }

    private suspend fun deleteChunksByFileKey(fileKey: String) {
        val db = firestore ?: return
        try {
            val snap = withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_FILE_CHUNKS)
                    .whereEqualTo("fileKey", fileKey)
                    .get()
                    .await()
            } ?: return
            for (d in snap.documents) {
                try {
                    d.reference.delete().await()
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    suspend fun deleteDocumentStorageFiles(docId: String) = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        val cleanId = sanitizePathSegment(docId).removeSuffix(".pdf")
        deleteChunksByFileKey("pdf_$cleanId")
        deleteChunksByFileKey("thumb_$cleanId")
        deleteChunksByFileKey(cleanId)

        // Supprimer les éventuelles images scannées & corrigés liés au docId
        for (prefix in listOf("img_${cleanId}_", "pdf_${cleanId}_corr_", "img_${cleanId}_corr_")) {
            try {
                val snap = withTimeoutOrNull(6_000L) {
                    db.collection(COLLECTION_FILE_CHUNKS)
                        .whereGreaterThanOrEqualTo("fileKey", prefix)
                        .whereLessThanOrEqualTo("fileKey", "${prefix}\uf8ff")
                        .get()
                        .await()
                }
                snap?.documents?.forEach { d ->
                    try { d.reference.delete().await() } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {}
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE CLOUD DOCUMENTS & CORRECTIONS SYNC
    // -------------------------------------------------------------

    private fun patchDocumentFieldsViaRest(
        docId: String,
        fieldsMap: Map<String, Any?>,
        useUpdateMask: Boolean
    ): RestResponse? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        val cleanId = sanitizeFirestoreId(docId)
        val encodedId = URLEncoder.encode(cleanId, "UTF-8")
        val maskQuery = if (useUpdateMask && fieldsMap.isNotEmpty()) {
            "&" + fieldsMap.keys.joinToString("&") { "updateMask.fieldPaths=${URLEncoder.encode(it, "UTF-8")}" }
        } else ""
        val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_DOCUMENTS/$encodedId?key=$apiKey$maskQuery"
        val fieldsObj = JSONObject().apply {
            fieldsMap.forEach { (k, v) -> put(k, toFirestoreRestValue(v)) }
        }
        val payload = JSONObject().put("fields", fieldsObj).toString()
        return executeRestRequest("PATCH", endpoint, payload)
    }

    suspend fun syncDocumentDownloadCount(document: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(document.id)
        val patch = hashMapOf<String, Any?>(
            "downloadCount" to document.downloadCount.coerceAtLeast(0),
            "updatedAt" to System.currentTimeMillis()
        )
        val restResp = patchDocumentFieldsViaRest(cleanId, patch, useUpdateMask = true)
        if (restResp != null && restResp.code in 200..299) {
            return@withContext true
        }
        if (restResp?.code == 404) {
            return@withContext syncDocumentToFirestore(document)
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_DOCUMENTS)
                    .document(cleanId)
                    .set(patch, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun syncDocumentRating(document: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(document.id)
        val patch = hashMapOf<String, Any?>(
            "rating" to document.rating.coerceIn(0f, 5f).toDouble(),
            "updatedAt" to System.currentTimeMillis()
        )
        val restResp = patchDocumentFieldsViaRest(cleanId, patch, useUpdateMask = true)
        if (restResp != null && restResp.code in 200..299) {
            return@withContext true
        }
        if (restResp?.code == 404) {
            return@withContext syncDocumentToFirestore(document)
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_DOCUMENTS)
                    .document(cleanId)
                    .set(patch, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun updateDocumentCoverUrl(docId: String, coverUrl: String): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(docId)
        val cleanCover = coverUrl.trim().take(120_000)
        if (cleanId.isBlank() || cleanCover.isBlank()) return@withContext false
        val patch = hashMapOf<String, Any?>(
            "coverUrl" to cleanCover,
            "updatedAt" to System.currentTimeMillis()
        )
        val restResp = patchDocumentFieldsViaRest(cleanId, patch, useUpdateMask = true)
        if (restResp != null && restResp.code in 200..299) {
            return@withContext true
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_DOCUMENTS)
                    .document(cleanId)
                    .set(patch, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun syncDocumentToFirestore(document: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanId = sanitizeFirestoreId(document.id)
            val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(document.contentKeywords)
            val finalCorrections = document.correctionsJson ?: embeddedCorr
            val finalImages = document.imageUrisJson ?: embeddedImgs

            val safeTitle = document.title.trim().ifBlank { "Document BiblioBF" }.take(300)
            val docData = hashMapOf<String, Any?>(
                "id" to cleanId,
                "title" to safeTitle,
                "authorName" to document.authorName.take(200),
                "authorId" to document.authorId.take(160),
                "gradeLevel" to document.gradeLevel.take(80),
                "subject" to document.subject.take(120),
                "docType" to document.docType.take(80),
                "category" to document.category.take(120),
                "year" to document.year.coerceAtLeast(1900),
                "sessionTour" to document.sessionTour.take(80),
                "description" to document.description.take(10_000),
                "pageCount" to document.pageCount.coerceAtLeast(0),
                "durationOrCoeff" to document.durationOrCoeff.take(120),
                "fileSizeFormatted" to document.fileSizeFormatted.take(60),
                "downloadCount" to document.downloadCount.coerceAtLeast(0),
                "readCount" to document.readCount.coerceAtLeast(0),
                "rating" to document.rating.coerceIn(0f, 5f).toDouble(),
                "isVerifiedByAdmin" to document.isVerifiedByAdmin,
                "isHidden" to document.isHidden,
                "publicationDateMillis" to document.publicationDateMillis.coerceAtLeast(0L),
                "contentKeywords" to cleanKeywords.take(50_000),
                "pdfSamplePagesJson" to document.pdfSamplePagesJson.take(400_000),
                "pdfUrl" to document.pdfUrl?.take(2000),
                "coverUrl" to document.coverUrl?.take(120_000),
                "imageUrisJson" to finalImages?.take(200_000),
                "correctionsJson" to finalCorrections?.take(200_000),
                "updatedAt" to System.currentTimeMillis()
            )
            val restResp = patchDocumentFieldsViaRest(cleanId, docData, useUpdateMask = true)
            if (restResp != null && restResp.code in 200..299) {
                return@withContext true
            }
            val db = firestore ?: return@withContext false
            withTimeoutOrNull(10_000L) {
                db.collection(COLLECTION_DOCUMENTS)
                    .document(cleanId)
                    .set(docData, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing document to Firestore", e)
            false
        }
    }

    suspend fun deleteDocumentFromFirestore(docId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(docId)
        val cfg = resolveFirestoreRestConfig()
        var deletedRemote = false
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_DOCUMENTS/$encodedId?key=$apiKey"
            val resp = executeRestRequest("DELETE", endpoint)
            if (resp != null && (resp.code in 200..299 || resp.code == 404)) {
                deletedRemote = true
            }
        }
        if (!deletedRemote) {
            val db = firestore
            if (db != null) {
                try {
                    deletedRemote = withTimeoutOrNull(8_000L) {
                        db.collection(COLLECTION_DOCUMENTS).document(cleanId).delete().await()
                        true
                    } == true
                } catch (e: Exception) {
                    Log.w(TAG, "Error deleting document from Firestore: ${e.message}")
                }
            }
        }
        try {
            deleteDocumentStorageFiles(cleanId)
        } catch (_: Throwable) {}
        deletedRemote
    }

    data class DeltaDocumentsResult(
        val activeDocs: List<DocumentEntity>,
        val hiddenDocIds: List<String>,
        val maxUpdatedAt: Long,
        val succeeded: Boolean,
        val isCompleteSnapshot: Boolean = true,
        val isRateLimited: Boolean = false
    )

    private fun parseDocumentSnapshot(doc: DocumentSnapshot): Pair<DocumentEntity?, Boolean> {
        val isHidden = doc.getBoolean("isHidden") ?: false
        val id = doc.getString("id") ?: doc.id
        if (isHidden) {
            return null to true
        }
        val title = doc.getString("title")?.trim() ?: return null to false

        val desc = doc.getString("description") ?: ""
        val isTestDoc = title.contains("Test Document", ignoreCase = true) ||
            title.contains("BiblioBF Test", ignoreCase = true) ||
            title.contains("sentinelle", ignoreCase = true) ||
            desc.contains("sentinelle", ignoreCase = true) ||
            title.contains("grand inventeur", ignoreCase = true) ||
            title.startsWith("Doc Admin", ignoreCase = true) ||
            title.startsWith("Doc 17") ||
            title.startsWith("Doc 18") ||
            title.startsWith("Doc 19") ||
            (title.startsWith("Doc ") && title.substringAfter("Doc ").firstOrNull()?.isDigit() == true) ||
            title.equals("Test", ignoreCase = true) ||
            title.equals("Untitled", ignoreCase = true)
        if (isTestDoc) {
            return null to false
        }

        val author = doc.getString("authorName") ?: "Éducation Nationale BF"
        val authorId = doc.getString("authorId") ?: "cloud_admin"
        val grade = doc.getString("gradeLevel") ?: "3e"
        val subject = doc.getString("subject") ?: "Mathématiques"
        val docType = doc.getString("docType") ?: "Sujet"
        val category = doc.getString("category") ?: "Général"
        val year = (doc.get("year") as? Number)?.toInt() ?: 2025
        val sessionTour = doc.getString("sessionTour") ?: "1er Tour"
        val pages = (doc.get("pageCount") as? Number)?.toInt() ?: 4
        val durationOrCoeff = doc.getString("durationOrCoeff") ?: "Durée: 2h00 • Coeff: 3"
        val fileSize = doc.getString("fileSizeFormatted") ?: "1.5 Mo"
        val downloads = (doc.get("downloadCount") as? Number)?.toInt() ?: 0
        val reads = (doc.get("readCount") as? Number)?.toInt() ?: 0
        val rating = (doc.get("rating") as? Number)?.toFloat() ?: 0.0f
        val isVerified = doc.getBoolean("isVerifiedByAdmin") ?: true
        val pubDate = (doc.get("publicationDateMillis") as? Number)?.toLong() ?: System.currentTimeMillis()
        val rawKeywords = doc.getString("contentKeywords") ?: ""
        val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(rawKeywords)
        val pdfSampleJson = doc.getString("pdfSamplePagesJson") ?: ""
        val pdfUrl = doc.getString("pdfUrl")?.takeIf { it.isNotBlank() && it != "null" }
        val coverUrl = doc.getString("coverUrl")?.takeIf { it.isNotBlank() && it != "null" }
        val imageUrisJson = doc.getString("imageUrisJson")?.takeIf { it.isNotBlank() && it != "null" } ?: embeddedImgs
        val correctionsJson = doc.getString("correctionsJson")?.takeIf { it.isNotBlank() && it != "null" } ?: embeddedCorr

        val resolvedTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = title,
            subject = subject,
            gradeLevel = grade,
            docType = docType,
            description = desc,
            contentKeywords = cleanKeywords,
            pdfSamplePagesJson = pdfSampleJson,
            pdfUrl = pdfUrl,
            year = year
        )

        return DocumentEntity(
            id = id,
            title = resolvedTitle,
            description = desc,
            subject = subject,
            gradeLevel = grade,
            docType = docType,
            category = category,
            year = year,
            sessionTour = sessionTour,
            authorName = author,
            authorId = authorId,
            downloadCount = downloads,
            readCount = reads,
            rating = rating,
            pageCount = pages,
            durationOrCoeff = durationOrCoeff,
            fileSizeFormatted = fileSize,
            isVerifiedByAdmin = isVerified,
            isHidden = false,
            publicationDateMillis = pubDate,
            contentKeywords = cleanKeywords,
            pdfSamplePagesJson = pdfSampleJson,
            pdfUrl = pdfUrl,
            coverUrl = coverUrl,
            imageUrisJson = imageUrisJson,
            correctionsJson = correctionsJson
        ) to false
    }

    internal fun parseRestDocumentSnapshot(docObj: JSONObject): Triple<DocumentEntity?, Boolean, Long> {
        val fields = docObj.optJSONObject("fields") ?: return Triple(null, false, 0L)
        fun str(key: String): String = fields.optJSONObject(key)?.optString("stringValue") ?: ""
        fun optStr(key: String): String? {
            val s = str(key).trim()
            return s.takeIf { it.isNotBlank() && it != "null" }
        }
        fun boolVal(key: String, default: Boolean): Boolean {
            val f = fields.optJSONObject(key) ?: return default
            return if (f.has("booleanValue")) f.optBoolean("booleanValue", default) else default
        }
        fun intVal(key: String, default: Int): Int {
            val f = fields.optJSONObject(key) ?: return default
            return f.optString("integerValue").toIntOrNull()
                ?: if (f.has("doubleValue")) f.optDouble("doubleValue", default.toDouble()).toInt() else default
        }
        fun longVal(key: String, default: Long): Long {
            val f = fields.optJSONObject(key) ?: return default
            return f.optString("integerValue").toLongOrNull()
                ?: if (f.has("doubleValue")) f.optDouble("doubleValue", default.toDouble()).toLong() else default
        }
        fun floatVal(key: String, default: Float): Float {
            val f = fields.optJSONObject(key) ?: return default
            return if (f.has("doubleValue")) f.optDouble("doubleValue", default.toDouble()).toFloat()
            else f.optString("integerValue").toFloatOrNull() ?: default
        }

        val docName = docObj.optString("name", "")
        val fallbackId = docName.substringAfterLast("/").trim()
        val id = str("id").trim().ifBlank { fallbackId }
        if (id.isBlank()) return Triple(null, false, 0L)

        val updatedAt = longVal("updatedAt", 0L)
        val isHidden = boolVal("isHidden", false)
        if (isHidden) {
            return Triple(null, true, updatedAt)
        }

        val title = str("title").trim()
        if (title.isBlank()) return Triple(null, false, updatedAt)

        val desc = str("description")
        val isTestDoc = title.contains("Test Document", ignoreCase = true) ||
            title.contains("BiblioBF Test", ignoreCase = true) ||
            title.contains("sentinelle", ignoreCase = true) ||
            desc.contains("sentinelle", ignoreCase = true) ||
            title.contains("grand inventeur", ignoreCase = true) ||
            title.startsWith("Doc Admin", ignoreCase = true) ||
            title.startsWith("Doc 17") ||
            title.startsWith("Doc 18") ||
            title.startsWith("Doc 19") ||
            (title.startsWith("Doc ") && title.substringAfter("Doc ").firstOrNull()?.isDigit() == true) ||
            title.equals("Test", ignoreCase = true) ||
            title.equals("Untitled", ignoreCase = true)
        if (isTestDoc) {
            return Triple(null, false, updatedAt)
        }

        val author = optStr("authorName") ?: "Éducation Nationale BF"
        val authorId = optStr("authorId") ?: "cloud_admin"
        val grade = optStr("gradeLevel") ?: "3e"
        val subject = optStr("subject") ?: "Mathématiques"
        val docType = optStr("docType") ?: "Sujet"
        val category = optStr("category") ?: "Général"
        val year = intVal("year", 2025)
        val sessionTour = optStr("sessionTour") ?: "1er Tour"
        val pages = intVal("pageCount", 4)
        val durationOrCoeff = optStr("durationOrCoeff") ?: "Durée: 2h00 • Coeff: 3"
        val fileSize = optStr("fileSizeFormatted") ?: "1.5 Mo"
        val downloads = intVal("downloadCount", 0)
        val reads = intVal("readCount", 0)
        val rating = floatVal("rating", 0.0f)
        val isVerified = boolVal("isVerifiedByAdmin", true)
        val pubDate = longVal("publicationDateMillis", System.currentTimeMillis())
        val rawKeywords = str("contentKeywords")
        val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(rawKeywords)
        val pdfSampleJson = str("pdfSamplePagesJson")
        val pdfUrl = optStr("pdfUrl")
        val coverUrl = optStr("coverUrl")
        val imageUrisJson = optStr("imageUrisJson") ?: embeddedImgs
        val correctionsJson = optStr("correctionsJson") ?: embeddedCorr

        val resolvedTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(
            rawTitle = title,
            subject = subject,
            gradeLevel = grade,
            docType = docType,
            description = desc,
            contentKeywords = cleanKeywords,
            pdfSamplePagesJson = pdfSampleJson,
            pdfUrl = pdfUrl,
            year = year
        )

        return Triple(
            DocumentEntity(
                id = id,
                title = resolvedTitle,
                description = desc,
                subject = subject,
                gradeLevel = grade,
                docType = docType,
                category = category,
                year = year,
                sessionTour = sessionTour,
                authorName = author,
                authorId = authorId,
                downloadCount = downloads,
                readCount = reads,
                rating = rating,
                pageCount = pages,
                durationOrCoeff = durationOrCoeff,
                fileSizeFormatted = fileSize,
                isVerifiedByAdmin = isVerified,
                isHidden = false,
                publicationDateMillis = pubDate,
                contentKeywords = cleanKeywords,
                pdfSamplePagesJson = pdfSampleJson,
                pdfUrl = pdfUrl,
                coverUrl = coverUrl,
                imageUrisJson = imageUrisJson,
                correctionsJson = correctionsJson
            ),
            false,
            updatedAt
        )
    }

    internal fun lightweightDocProjectedFieldsJson(): JSONArray {
        val projectedFields = listOf(
            "id", "title", "description", "subject", "gradeLevel", "docType",
            "category", "year", "sessionTour", "authorName", "authorId",
            "downloadCount", "readCount", "rating", "pageCount",
            "durationOrCoeff", "fileSizeFormatted", "isVerifiedByAdmin",
            "isHidden", "publicationDateMillis", "contentKeywords",
            "pdfUrl", "coverUrl", "imageUrisJson", "updatedAt"
        )
        return JSONArray().apply {
            projectedFields.forEach { f -> put(JSONObject().put("fieldPath", f)) }
        }
    }

    private fun fetchCloudDocumentsLightweightViaRest(): DeltaDocumentsResult? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
            val queryLimit = 2000
            val structuredQuery = JSONObject().apply {
                put("select", JSONObject().put("fields", lightweightDocProjectedFieldsJson()))
                put("from", JSONArray().apply {
                    put(JSONObject().apply { put("collectionId", COLLECTION_DOCUMENTS) })
                })
                put("limit", queryLimit)
            }
            val bodyJson = JSONObject().put("structuredQuery", structuredQuery)
            val resp = executeRestRequest("POST", endpoint, bodyJson.toString()) ?: return null
            if (isQuotaExceededResponse(resp.code, resp.body)) {
                markDocumentsQuotaExceeded()
                Log.w(TAG, "REST lightweight documents query hit HTTP 429 quota limit; backing off 30 min")
                return DeltaDocumentsResult(emptyList(), emptyList(), 0L, succeeded = false, isCompleteSnapshot = false, isRateLimited = true)
            }
            if (resp.code !in 200..299) {
                Log.w(TAG, "REST lightweight documents query failed HTTP ${resp.code}: ${resp.body.take(200)}")
                return null
            }
            val raw = resp.body.trim()
            if (raw.isBlank() || !raw.startsWith("[")) {
                return DeltaDocumentsResult(emptyList(), emptyList(), 0L, succeeded = true, isCompleteSnapshot = true)
            }
            val arr = JSONArray(raw)
            val active = mutableListOf<DocumentEntity>()
            val hidden = mutableListOf<String>()
            var maxUpdated = 0L
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val docObj = item.optJSONObject("document") ?: continue
                val (entity, isHidden, updatedAt) = parseRestDocumentSnapshot(docObj)
                if (updatedAt > maxUpdated) maxUpdated = updatedAt
                val docId = docObj.optString("name", "").substringAfterLast("/").trim()
                if (isHidden) {
                    if (docId.isNotBlank()) hidden.add(docId)
                } else if (entity != null) {
                    active.add(entity)
                }
            }
            val complete = arr.length() < queryLimit
            DeltaDocumentsResult(active, hidden, maxUpdated, succeeded = true, isCompleteSnapshot = complete)
        } catch (e: Throwable) {
            Log.w(TAG, "REST lightweight documents fetch exception: ${e.message}")
            null
        }
    }

    private fun fetchCloudDocumentsWithMetaViaRest(): DeltaDocumentsResult? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val active = mutableListOf<DocumentEntity>()
            val hidden = mutableListOf<String>()
            var maxUpdated = 0L
            var pageToken: String? = null
            var pageCount = 0
            var completedCleanly = false

            while (pageCount < 120) {
                pageCount++
                val tokenParam = if (!pageToken.isNullOrBlank()) {
                    "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}"
                } else {
                    ""
                }
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_DOCUMENTS?pageSize=50&key=$apiKey$tokenParam"
                val resp = executeRestRequest("GET", endpoint)
                if (resp != null && isQuotaExceededResponse(resp.code, resp.body)) {
                    markDocumentsQuotaExceeded()
                    Log.w(TAG, "REST paginated docs page $pageCount hit HTTP 429 quota limit; aborting without fallback")
                    return DeltaDocumentsResult(
                        activeDocs = active,
                        hiddenDocIds = hidden,
                        maxUpdatedAt = maxUpdated,
                        succeeded = false,
                        isCompleteSnapshot = false,
                        isRateLimited = true
                    )
                }
                if (resp == null || resp.code !in 200..299) {
                    Log.w(TAG, "REST paginated docs page $pageCount failed (${resp?.code}); falling back to lightweight projection")
                    val lightweight = fetchCloudDocumentsLightweightViaRest()
                    if (lightweight?.isRateLimited == true) {
                        return lightweight
                    }
                    if (lightweight != null && lightweight.succeeded && lightweight.activeDocs.size >= active.size) {
                        return lightweight
                    }
                    return if (active.isNotEmpty() || hidden.isNotEmpty()) {
                        DeltaDocumentsResult(active, hidden, maxUpdated, succeeded = true, isCompleteSnapshot = false)
                    } else {
                        lightweight
                    }
                }
                val obj = JSONObject(resp.body)
                val docsArr = obj.optJSONArray("documents")
                if (docsArr != null) {
                    for (i in 0 until docsArr.length()) {
                        val docObj = docsArr.optJSONObject(i) ?: continue
                        val (entity, isHidden, updatedAt) = parseRestDocumentSnapshot(docObj)
                        if (updatedAt > maxUpdated) maxUpdated = updatedAt
                        val rawId = docObj.optString("name", "").substringAfterLast("/").trim()
                        if (isHidden) {
                            if (rawId.isNotBlank()) hidden.add(rawId)
                        } else if (entity != null) {
                            active.add(entity)
                        }
                    }
                }
                pageToken = obj.optString("nextPageToken", "").takeIf { it.isNotBlank() }
                if (pageToken == null) {
                    completedCleanly = true
                    break
                }
            }
            if (!completedCleanly) {
                val lightweight = fetchCloudDocumentsLightweightViaRest()
                if (lightweight != null && lightweight.succeeded && lightweight.activeDocs.size >= active.size) {
                    return lightweight
                }
            }
            DeltaDocumentsResult(active, hidden, maxUpdated, succeeded = true, isCompleteSnapshot = completedCleanly)
        } catch (e: Throwable) {
            Log.w(TAG, "REST paginated documents fetch failed: ${e.message}")
            fetchCloudDocumentsLightweightViaRest()
        }
    }

    private fun fetchCloudDocumentsDeltaViaRest(sinceMillis: Long): DeltaDocumentsResult? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val safeSince = (sinceMillis - 5_000L).coerceAtLeast(0L)
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
            val queryLimit = 500
            val structuredQuery = JSONObject().apply {
                put("from", JSONArray().apply {
                    put(JSONObject().apply { put("collectionId", COLLECTION_DOCUMENTS) })
                })
                put("where", JSONObject().apply {
                    put("fieldFilter", JSONObject().apply {
                        put("field", JSONObject().apply { put("fieldPath", "updatedAt") })
                        put("op", "GREATER_THAN")
                        put("value", JSONObject().apply { put("integerValue", safeSince.toString()) })
                    })
                })
                put("limit", queryLimit)
            }
            val bodyJson = JSONObject().put("structuredQuery", structuredQuery)
            val resp = executeRestRequest("POST", endpoint, bodyJson.toString()) ?: return null
            if (isQuotaExceededResponse(resp.code, resp.body)) {
                markDocumentsQuotaExceeded()
                Log.w(TAG, "REST delta docs query hit HTTP 429 quota limit; backing off 30 min")
                return DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, succeeded = false, isCompleteSnapshot = false, isRateLimited = true)
            }
            if (resp.code !in 200..299) {
                Log.w(TAG, "REST delta docs query failed HTTP ${resp.code}")
                return null
            }
            val raw = resp.body.trim()
            if (raw.isBlank() || !raw.startsWith("[")) {
                return DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, succeeded = true, isCompleteSnapshot = true)
            }
            val arr = JSONArray(raw)
            val active = mutableListOf<DocumentEntity>()
            val hidden = mutableListOf<String>()
            var maxUpdated = sinceMillis
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val docObj = item.optJSONObject("document") ?: continue
                val (entity, isHidden, updatedAt) = parseRestDocumentSnapshot(docObj)
                if (updatedAt > maxUpdated) maxUpdated = updatedAt
                val rawId = docObj.optString("name", "").substringAfterLast("/").trim()
                if (isHidden) {
                    if (rawId.isNotBlank()) hidden.add(rawId)
                } else if (entity != null) {
                    active.add(entity)
                }
            }
            val complete = arr.length() < queryLimit
            DeltaDocumentsResult(active, hidden, maxUpdated, succeeded = true, isCompleteSnapshot = complete)
        } catch (e: Throwable) {
            Log.w(TAG, "REST delta docs fetch exception: ${e.message}")
            null
        }
    }

    suspend fun fetchDocumentByIdFromFirestore(docId: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val cleanId = docId.trim()
        if (cleanId.isBlank()) return@withContext null

        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            try {
                val encodedId = URLEncoder.encode(cleanId, "UTF-8")
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_DOCUMENTS/$encodedId?key=$apiKey"
                val resp = executeRestRequest("GET", endpoint)
                if (resp != null && resp.code in 200..299 && resp.body.isNotBlank()) {
                    val (entity, isHidden, _) = parseRestDocumentSnapshot(JSONObject(resp.body))
                    if (!isHidden && entity != null) {
                        return@withContext entity
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "REST fetchDocumentById failed for $cleanId: ${e.message}")
            }
        }

        val db = firestore ?: return@withContext null
        try {
            val snap = withTimeoutOrNull(10_000L) {
                db.collection(COLLECTION_DOCUMENTS).document(cleanId).get().await()
            } ?: return@withContext null
            if (!snap.exists()) return@withContext null
            parseDocumentSnapshot(snap).first
        } catch (e: Exception) {
            Log.w(TAG, "SDK fetchDocumentById failed for $cleanId: ${e.message}")
            null
        }
    }

    suspend fun fetchCloudDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        fetchCloudDocumentsWithMeta().activeDocs
    }

    suspend fun fetchCloudDocumentsWithMeta(): DeltaDocumentsResult = withContext(Dispatchers.IO) {
        if (isDocumentsQuotaBackedOff()) {
            Log.w(TAG, "Skipping Firestore full documents read (active 429 quota backoff)")
            return@withContext DeltaDocumentsResult(emptyList(), emptyList(), 0L, succeeded = false, isCompleteSnapshot = false, isRateLimited = true)
        }
        // 1. Direct HTTPS REST first (HTTP/1.1 + IPv4-first + DoH, immune to VPN gRPC stalls)
        fetchCloudDocumentsWithMetaViaRest()?.let { restResult ->
            if (restResult.succeeded || restResult.isRateLimited) {
                return@withContext restResult
            }
        }

        // 2. Fallback to Firestore SDK (only when NOT rate-limited)
        val db = firestore ?: return@withContext DeltaDocumentsResult(emptyList(), emptyList(), 0L, false)
        try {
            val snapshot = withTimeoutOrNull(18_000L) {
                db.collection(COLLECTION_DOCUMENTS).get().await()
            } ?: return@withContext DeltaDocumentsResult(emptyList(), emptyList(), 0L, false)

            val active = mutableListOf<DocumentEntity>()
            val hidden = mutableListOf<String>()
            var maxUpdated = 0L
            for (doc in snapshot.documents) {
                val u = (doc.get("updatedAt") as? Number)?.toLong() ?: 0L
                if (u > maxUpdated) maxUpdated = u
                val (entity, isHidden) = parseDocumentSnapshot(doc)
                if (isHidden) {
                    hidden.add(doc.getString("id") ?: doc.id)
                } else if (entity != null) {
                    active.add(entity)
                }
            }
            DeltaDocumentsResult(active, hidden, maxUpdated, true)
        } catch (e: Exception) {
            val isQuota = isQuotaExceededResponse(0, e.message)
            if (isQuota) markDocumentsQuotaExceeded()
            Log.e(TAG, "Error fetching full Firestore documents with meta", e)
            DeltaDocumentsResult(emptyList(), emptyList(), 0L, false, isRateLimited = isQuota)
        }
    }

    suspend fun fetchCloudDocumentsDelta(sinceMillis: Long): DeltaDocumentsResult = withContext(Dispatchers.IO) {
        if (isDocumentsQuotaBackedOff()) {
            Log.w(TAG, "Skipping Firestore delta documents read (active 429 quota backoff)")
            return@withContext DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, succeeded = false, isCompleteSnapshot = false, isRateLimited = true)
        }
        // 1. Direct HTTPS REST delta query first
        fetchCloudDocumentsDeltaViaRest(sinceMillis)?.let { restDelta ->
            if (restDelta.succeeded || restDelta.isRateLimited) {
                return@withContext restDelta
            }
        }

        // 2. Fallback to Firestore SDK (only when NOT rate-limited)
        val db = firestore ?: return@withContext DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, false)
        try {
            val safeSince = (sinceMillis - 5_000L).coerceAtLeast(0L)
            val snapshot = withTimeoutOrNull(12_000L) {
                db.collection(COLLECTION_DOCUMENTS)
                    .whereGreaterThan("updatedAt", safeSince)
                    .get()
                    .await()
            } ?: return@withContext DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, false)

            val active = mutableListOf<DocumentEntity>()
            val hidden = mutableListOf<String>()
            var maxUpdated = sinceMillis
            for (doc in snapshot.documents) {
                val u = (doc.get("updatedAt") as? Number)?.toLong() ?: 0L
                if (u > maxUpdated) maxUpdated = u
                val (entity, isHidden) = parseDocumentSnapshot(doc)
                if (isHidden) {
                    hidden.add(doc.getString("id") ?: doc.id)
                } else if (entity != null) {
                    active.add(entity)
                }
            }
            DeltaDocumentsResult(active, hidden, maxUpdated, true)
        } catch (e: Exception) {
            val isQuota = isQuotaExceededResponse(0, e.message)
            if (isQuota) markDocumentsQuotaExceeded()
            Log.e(TAG, "Error fetching Firestore delta documents", e)
            DeltaDocumentsResult(emptyList(), emptyList(), sinceMillis, false, isRateLimited = isQuota)
        }
    }

    suspend fun fetchAndClassifyCloudDocuments(): List<DocumentEntity> = fetchCloudDocuments()

    // -------------------------------------------------------------
    // FIRESTORE USER ACCOUNT + XP + CORIS + PROGRESS + FAVORITES SYNC
    // -------------------------------------------------------------

    private fun parseUserDocument(doc: DocumentSnapshot, restoreProgressToLocal: Boolean = true): UserEntity {
        val uid = doc.getString("id") ?: doc.id
        val photo = doc.getString("photoUrl")

        if (restoreProgressToLocal) {
            val firestoreStats = CloudUserStatsSnapshot(
                totalXp = (doc.get("totalXp") as? Number)?.toInt() ?: 0,
                currentLevel = ((doc.get("currentLevel") as? Number)?.toInt() ?: 1).coerceAtLeast(1),
                activeStreakDays = (doc.get("activeStreakDays") as? Number)?.toInt() ?: 0,
                readingTimeMinutes = (doc.get("readingTimeMinutes") as? Number)?.toInt() ?: 0,
                documentsReadCount = (doc.get("documentsReadCount") as? Number)?.toInt() ?: 0,
                documentsDownloadedCount = (doc.get("documentsDownloadedCount") as? Number)?.toInt() ?: 0,
                documentsPublishedCount = (doc.get("documentsPublishedCount") as? Number)?.toInt() ?: 0,
                pagesReadCount = (doc.get("pagesReadCount") as? Number)?.toInt() ?: 0,
                quizzesCompleted = (doc.get("quizzesCompleted") as? Number)?.toInt() ?: 0,
                flashcardsMastered = (doc.get("flashcardsMastered") as? Number)?.toInt() ?: 0,
                sharesCount = (doc.get("sharesCount") as? Number)?.toInt() ?: 0,
                corisBalance = ((doc.get("corisBalance") as? Number)?.toInt() ?: 10).coerceAtLeast(10)
            )
            if (firestoreStats.hasAnyProgress()) {
                UserStatsCloudPersistence.mergeAndSaveSnapshot(
                    context = context,
                    userId = uid,
                    incoming = firestoreStats,
                    notifyFlow = true
                )
            }

            @Suppress("UNCHECKED_CAST")
            val favs = (doc.get("favoriteDocIds") as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { id -> id.isNotBlank() } }
                .orEmpty()
            if (favs.isNotEmpty()) {
                UserStatsCloudPersistence.mergeFavoriteDocIds(context, uid, favs)
            }

            val rprogRaw = doc.getString("readingProgressJson").orEmpty()
            val progressRecords = UserStatsCloudPersistence.parseReadingProgressJson(rprogRaw)
            if (progressRecords.isNotEmpty()) {
                UserStatsCloudPersistence.mergeReadingProgressList(context, uid, progressRecords)
            }

            @Suppress("UNCHECKED_CAST")
            val dailyRaw = doc.get("dailyActivityMap") as? Map<*, *>
            if (!dailyRaw.isNullOrEmpty()) {
                val dailyMap = linkedMapOf<String, Int>()
                dailyRaw.forEach { (k, v) ->
                    val day = k?.toString()?.trim().orEmpty()
                    val mins = (v as? Number)?.toInt() ?: 0
                    if (day.isNotBlank() && mins > 0) dailyMap[day] = mins
                }
                if (dailyMap.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeDailyActivityMap(context, uid, dailyMap)
                }
            }
        }

        return UserEntity(
            id = uid,
            email = doc.getString("email") ?: "",
            fullName = doc.getString("fullName") ?: "Élève BiblioBF",
            password = doc.getString("password") ?: "",
            gradeLevel = doc.getString("gradeLevel") ?: "3e",
            schoolName = doc.getString("schoolName") ?: "",
            city = doc.getString("city") ?: "Ouagadougou",
            seriesOrOption = doc.getString("seriesOrOption") ?: "Enseignement Général",
            preferredSubjects = doc.getString("preferredSubjects") ?: "",
            readingGoalPagesPerWeek = ((doc.get("readingGoalPagesPerWeek") as? Number)?.toInt() ?: 30).coerceAtLeast(10),
            secretQuestion = doc.getString("secretQuestion") ?: "",
            secretAnswerHash = doc.getString("secretAnswerHash") ?: "",
            role = doc.getString("role") ?: "USER",
            isVerified = doc.getBoolean("isVerified") ?: true,
            isProfileCompleted = doc.getBoolean("isProfileCompleted") ?: true,
            profilePhotoUri = if (!photo.isNullOrBlank()) photo else null,
            createdAt = (doc.get("createdAt") as? Number)?.toLong() ?: System.currentTimeMillis()
        )
    }

    private data class RestResponse(
        val code: Int,
        val body: String
    )

    private sealed class RestUsersOutcome {
        data class Success(val users: List<UserEntity>) : RestUsersOutcome()
        data class HttpError(val code: Int, val body: String) : RestUsersOutcome()
        data object NetworkError : RestUsersOutcome()
    }

    // HTTP/1.1 primary client with shared IPv4-first DNS (immune to VPN HTTP/2 & IPv6 stalls)
    private val restHttp11Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val restHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(NetworkHelper.ipv4FirstDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun resolveFirestoreRestConfig(): Triple<String, String, String>? {
        return try {
            val app = com.example.util.ensureFirebaseApp(context)
            val projectId = app?.options?.projectId?.trim()?.takeIf { it.isNotBlank() }
                ?: run {
                    val resId = context.resources.getIdentifier("project_id", "string", context.packageName)
                    if (resId != 0) context.getString(resId).trim() else ""
                }.takeIf { it.isNotBlank() } ?: com.example.util.FIREBASE_FALLBACK_PROJECT_ID

            val apiKey = com.example.util.resolveFirebaseWebApiKey(context)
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

    private fun executeRestRequest(
        method: String,
        endpoint: String,
        jsonBody: String? = null,
        slowRead: Boolean = false
    ): RestResponse? {
        val upperMethod = method.uppercase()

        fun resolveCurrentIdToken(forceRefresh: Boolean): String? {
            val user = auth?.currentUser ?: return null
            return try {
                com.google.android.gms.tasks.Tasks.await(
                    user.getIdToken(forceRefresh),
                    4L,
                    TimeUnit.SECONDS
                )?.token?.takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                null
            }
        }

        fun runAttempt(bearerToken: String?): RestResponse? {
            fun tryClient(client: OkHttpClient): RestResponse? {
                return try {
                    val builder = Request.Builder()
                        .url(endpoint)
                        .header("Accept", "application/json")
                    if (!bearerToken.isNullOrBlank()) {
                        builder.header("Authorization", "Bearer $bearerToken")
                    }
                    when (upperMethod) {
                        "POST" -> builder.post((jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        "PATCH" -> builder.patch((jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        "DELETE" -> builder.delete()
                        else -> builder.get()
                    }
                    client.newCall(builder.build()).execute().use { resp ->
                        RestResponse(resp.code, resp.body?.string().orEmpty())
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "OkHttp REST $upperMethod failed: ${e.message}")
                    null
                }
            }

            val primaryClient = if (slowRead) NetworkHelper.slowNetworkHttp11Client else restHttp11Client
            val secondaryClient = if (slowRead) NetworkHelper.slowNetworkHttpClient else restHttpClient

            // 1. HTTP/1.1 OkHttp first (avoids VPN HTTP/2 ALPN stalls, resolves IPv4 first + DoH fallback)
            tryClient(primaryClient)?.let { return it }

            // 2. Standard HTTP/2 + HTTP/1.1 OkHttp fallback
            tryClient(secondaryClient)?.let { return it }

            // 3. HttpURLConnection fallback for legacy TLS stacks (supports PATCH via X-HTTP-Method-Override)
            return try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    if (upperMethod == "PATCH") {
                        requestMethod = "POST"
                        setRequestProperty("X-HTTP-Method-Override", "PATCH")
                    } else {
                        requestMethod = upperMethod
                    }
                    connectTimeout = if (slowRead) 25_000 else 15_000
                    readTimeout = if (slowRead) 90_000 else 30_000
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    if (!bearerToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $bearerToken")
                    }
                    if (jsonBody != null && (upperMethod == "POST" || upperMethod == "PATCH")) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                    }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                conn.disconnect()
                RestResponse(code, body)
            } catch (e: Throwable) {
                Log.w(TAG, "HttpURLConnection REST $upperMethod failed: ${e.message}")
                null
            }
        }

        val initialToken = resolveCurrentIdToken(forceRefresh = false)
        val firstResp = runAttempt(initialToken) ?: return null
        if ((firstResp.code == 401 || firstResp.code == 403) && auth?.currentUser != null) {
            val refreshedToken = resolveCurrentIdToken(forceRefresh = true)
            if (!refreshedToken.isNullOrBlank() && refreshedToken != initialToken) {
                return runAttempt(refreshedToken) ?: firstResp
            }
        }
        return firstResp
    }

    private fun toFirestoreRestValue(value: Any?): JSONObject {
        return when (value) {
            null -> JSONObject().put("nullValue", JSONObject.NULL)
            is Boolean -> JSONObject().put("booleanValue", value)
            is Int -> JSONObject().put("integerValue", value.toLong().toString())
            is Long -> JSONObject().put("integerValue", value.toString())
            is Float -> JSONObject().put("doubleValue", value.toDouble())
            is Double -> JSONObject().put("doubleValue", value)
            is String -> JSONObject().put("stringValue", value)
            is List<*> -> JSONObject().put(
                "arrayValue",
                JSONObject().put(
                    "values",
                    JSONArray().apply {
                        value.forEach { item -> put(toFirestoreRestValue(item)) }
                    }
                )
            )
            is Map<*, *> -> JSONObject().put(
                "mapValue",
                JSONObject().put(
                    "fields",
                    JSONObject().apply {
                        value.forEach { (k, v) ->
                            val key = k?.toString()
                            if (!key.isNullOrBlank()) {
                                put(key, toFirestoreRestValue(v))
                            }
                        }
                    }
                )
            )
            else -> JSONObject().put("stringValue", value.toString())
        }
    }

    private fun syncUserViaRest(userId: String, userData: Map<String, Any?>): FirestoreSyncResult {
        val cfg = resolveFirestoreRestConfig()
            ?: return FirestoreSyncResult(succeeded = false, errorMessage = "Configuration Firebase REST indisponible.")
        val (projectId, apiKey, dbId) = cfg
        return try {
            val encodedId = URLEncoder.encode(userId, "UTF-8")
            val maskParams = userData.keys.joinToString("&") {
                "updateMask.fieldPaths=${URLEncoder.encode(it, "UTF-8")}"
            }
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS/$encodedId?key=$apiKey&$maskParams"
            val fieldsObj = JSONObject().apply {
                userData.forEach { (k, v) ->
                    put(k, toFirestoreRestValue(v))
                }
            }
            val payload = JSONObject().put("fields", fieldsObj).toString()
            val resp = executeRestRequest("PATCH", endpoint, payload)
                ?: return FirestoreSyncResult(succeeded = false, errorMessage = "Aucune connexion Internet.")
            when {
                resp.code in 200..299 -> FirestoreSyncResult(succeeded = true)
                resp.code == 429 || resp.body.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ->
                    FirestoreSyncResult(succeeded = false, isQuotaExceeded = true, errorMessage = "Service momentanément saturé.")
                resp.code == 403 || resp.body.contains("PERMISSION_DENIED", ignoreCase = true) ->
                    FirestoreSyncResult(succeeded = false, isPermissionDenied = true, errorMessage = "Accès temporairement indisponible.")
                else ->
                    FirestoreSyncResult(succeeded = false, errorMessage = "Connexion impossible pour le moment.")
            }
        } catch (e: Throwable) {
            FirestoreSyncResult(succeeded = false, errorMessage = e.message)
        }
    }

    suspend fun syncUserToFirestore(
        user: UserEntity,
        explicitStats: CloudUserStatsSnapshot? = null,
        explicitFavorites: List<String>? = null,
        explicitProgress: List<CloudReadingProgressRecord>? = null,
        explicitDailyActivity: Map<String, Int>? = null
    ): Boolean {
        return syncUserToFirestoreDetailed(
            user = user,
            explicitStats = explicitStats,
            explicitFavorites = explicitFavorites,
            explicitProgress = explicitProgress,
            explicitDailyActivity = explicitDailyActivity
        ).succeeded
    }

    suspend fun syncUserToFirestoreDetailed(
        user: UserEntity,
        explicitStats: CloudUserStatsSnapshot? = null,
        explicitFavorites: List<String>? = null,
        explicitProgress: List<CloudReadingProgressRecord>? = null,
        explicitDailyActivity: Map<String, Int>? = null
    ): FirestoreSyncResult = withContext(Dispatchers.IO) {
        val db = firestore
        val photo = user.profilePhotoUri
        val avatarPayload = if (!photo.isNullOrBlank()) {
            if (photo.startsWith("data:") || photo.startsWith("http")) photo
            else {
                try {
                    val f = java.io.File(photo)
                    if (f.exists() && f.length() > 0 && f.length() < 180_000L) {
                        "data:image/jpeg;base64," + android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    } else null
                } catch (_: Exception) { null }
            }
        } else null

        val stats = explicitStats ?: UserStatsCloudPersistence.getSnapshot(context, user.id)
        val favs = explicitFavorites ?: UserStatsCloudPersistence.getFavoriteDocIds(context, user.id)
        val progressList = explicitProgress ?: UserStatsCloudPersistence.getReadingProgressList(context, user.id)
        val dailyMap = explicitDailyActivity ?: UserStatsCloudPersistence.getDailyActivityMap(context, user.id)

        val safeName = user.fullName.trim().replace(Regex("\\s+"), " ").ifBlank { "Élève BiblioBF" }.take(200)
        val safeRole = user.role.trim().uppercase().let { if (it == "ADMIN") "ADMIN" else "USER" }

        val userData = hashMapOf<String, Any?>(
            "id" to user.id,
            "email" to user.email.trim().lowercase().take(254),
            "fullName" to safeName,
            "fullNameLower" to safeName.lowercase(),
            "password" to user.password.take(256),
            "gradeLevel" to user.gradeLevel.take(80),
            "schoolName" to user.schoolName.take(250),
            "city" to user.city.take(120),
            "seriesOrOption" to user.seriesOrOption.take(160),
            "preferredSubjects" to user.preferredSubjects.take(1000),
            "readingGoalPagesPerWeek" to user.readingGoalPagesPerWeek.coerceAtLeast(1),
            "secretQuestion" to user.secretQuestion.take(300),
            "secretAnswerHash" to user.secretAnswerHash.take(256),
            "role" to safeRole,
            "isVerified" to user.isVerified,
            "isProfileCompleted" to user.isProfileCompleted,
            "photoUrl" to (avatarPayload ?: "").take(300_000),
            "authUid" to auth?.currentUser?.uid,
            "createdAt" to user.createdAt.coerceAtLeast(0L),
            "updatedAt" to System.currentTimeMillis(),
            // Cloud progress & gamification fields
            "totalXp" to stats.totalXp.coerceAtLeast(0),
            "currentLevel" to stats.currentLevel.coerceAtLeast(1),
            "activeStreakDays" to stats.activeStreakDays.coerceAtLeast(0),
            "readingTimeMinutes" to stats.readingTimeMinutes.coerceAtLeast(0),
            "documentsReadCount" to stats.documentsReadCount.coerceAtLeast(0),
            "documentsDownloadedCount" to stats.documentsDownloadedCount.coerceAtLeast(0),
            "documentsPublishedCount" to stats.documentsPublishedCount.coerceAtLeast(0),
            "pagesReadCount" to stats.pagesReadCount.coerceAtLeast(0),
            "quizzesCompleted" to stats.quizzesCompleted.coerceAtLeast(0),
            "flashcardsMastered" to stats.flashcardsMastered.coerceAtLeast(0),
            "sharesCount" to stats.sharesCount.coerceAtLeast(0),
            "corisBalance" to stats.corisBalance.coerceAtLeast(0),
            "favoriteDocIds" to favs.take(2000),
            "readingProgressJson" to UserStatsCloudPersistence.serializeReadingProgressJson(progressList).take(400_000),
            "dailyActivityMap" to dailyMap
        )

        // 1. Direct HTTPS REST first (immune to AppCheck/gRPC stalls)
        val restRes = syncUserViaRest(user.id, userData)
        if (restRes.succeeded || restRes.isQuotaExceeded) {
            return@withContext restRes
        }

        // 2. Fallback to Firestore SDK if REST failed
        if (db != null) {
            try {
                val completed = withTimeoutOrNull(6_000L) {
                    db.collection(COLLECTION_USERS)
                        .document(user.id)
                        .set(userData, SetOptions.merge())
                        .await()
                    true
                }
                if (completed == true) {
                    return@withContext FirestoreSyncResult(succeeded = true)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Firestore SDK user sync fallback failed: ${e.message}")
                val fsException = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                val msg = e.message.orEmpty()
                val isQuota = fsException?.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ||
                    msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                    msg.contains("Quota", ignoreCase = true)
                if (isQuota) {
                    return@withContext FirestoreSyncResult(
                        succeeded = false,
                        isQuotaExceeded = true,
                        errorMessage = e.message
                    )
                }
                val isPerm = fsException?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                    msg.contains("PERMISSION_DENIED", ignoreCase = true)
                if (isPerm) {
                    return@withContext FirestoreSyncResult(
                        succeeded = false,
                        isPermissionDenied = true,
                        errorMessage = e.message
                    )
                }
            }
        }

        restRes
    }

    suspend fun fetchUserFromFirestore(
        identifierOrEmail: String,
        timeoutMs: Long = 10_000L
    ): UserEntity? = withContext(Dispatchers.IO) {
        val db = firestore
        val clean = identifierOrEmail.trim().replace(Regex("\\s+"), " ")
        if (clean.isBlank()) return@withContext null

        // 1. Direct HTTPS REST first (instant & immune to gRPC/AppCheck hangs)
        if (!clean.contains("@") && !clean.contains(" ")) {
            val restById = runRestFetchUserById(clean, restoreProgressToLocal = true)
            if (restById != null) return@withContext restById
        }
        val queryField = if (clean.contains("@")) "email" else "fullNameLower"
        val queryVal = clean.lowercase()
        val restList = runRestUsersNameQuery(queryField, queryVal, lightweightProjection = false, restoreProgressToLocal = true)
        if (!restList.isNullOrEmpty()) return@withContext restList.first()
        if (!clean.contains("@")) {
            val restExact = runRestUsersNameQuery("fullName", clean, lightweightProjection = false, restoreProgressToLocal = true)
            if (!restExact.isNullOrEmpty()) return@withContext restExact.first()
            val tokens = clean.lowercase().split(" ").filter { it.isNotBlank() }
            if (tokens.size >= 2) {
                val reversed = tokens.reversed().joinToString(" ")
                val restRev = runRestUsersNameQuery("fullNameLower", reversed, lightweightProjection = false, restoreProgressToLocal = true)
                if (!restRev.isNullOrEmpty()) return@withContext restRev.first()
            }
        }

        // 2. Fallback to Firestore SDK if REST failed or missed
        val sdkTimeout = timeoutMs.coerceIn(3_000L, 12_000L)
        if (db != null) {
            try {
                val docById = withTimeoutOrNull(sdkTimeout) {
                    db.collection(COLLECTION_USERS).document(clean).get().await()
                }
                val doc = when {
                    docById != null && docById.exists() -> docById
                    clean.contains("@") -> {
                        withTimeoutOrNull(sdkTimeout) {
                            db.collection(COLLECTION_USERS)
                                .whereEqualTo("email", clean.lowercase())
                                .limit(1)
                                .get()
                                .await()
                        }?.documents?.firstOrNull()
                    }
                    else -> {
                        withTimeoutOrNull(sdkTimeout) {
                            db.collection(COLLECTION_USERS)
                                .whereEqualTo("fullNameLower", clean.lowercase())
                                .limit(1)
                                .get()
                                .await()
                        }?.documents?.firstOrNull()
                            ?: withTimeoutOrNull(sdkTimeout) {
                                db.collection(COLLECTION_USERS)
                                    .whereEqualTo("fullName", clean)
                                    .limit(1)
                                    .get()
                                    .await()
                            }?.documents?.firstOrNull()
                    }
                }
                if (doc != null && doc.exists()) {
                    return@withContext parseUserDocument(doc, restoreProgressToLocal = true)
                }
            } catch (e: Exception) {
                Log.w(TAG, "SDK fetchUserFromFirestore fallback failed: ${e.message}")
            }
        }

        null
    }

    internal fun parseRestUserDocument(docObj: JSONObject, restoreProgressToLocal: Boolean = false): UserEntity? {
        val fields = docObj.optJSONObject("fields") ?: return null
        fun str(key: String): String = fields.optJSONObject(key)?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: ""
        fun boolVal(key: String, default: Boolean): Boolean {
            val f = fields.optJSONObject(key) ?: return default
            return if (f.has("booleanValue")) f.optBoolean("booleanValue", default) else default
        }
        fun intVal(key: String, default: Int): Int {
            val f = fields.optJSONObject(key) ?: return default
            return f.optString("integerValue").toIntOrNull()
                ?: if (f.has("doubleValue")) f.optDouble("doubleValue", default.toDouble()).toInt() else default
        }
        fun longVal(key: String, default: Long): Long {
            val f = fields.optJSONObject(key) ?: return default
            return f.optString("integerValue").toLongOrNull()
                ?: if (f.has("doubleValue")) f.optDouble("doubleValue", default.toDouble()).toLong() else default
        }

        val docName = docObj.optString("name", "")
        val fallbackId = docName.substringAfterLast("/").trim()
        val uid = str("id").ifBlank { fallbackId }
        if (uid.isBlank()) return null

        if (restoreProgressToLocal) {
            val firestoreStats = CloudUserStatsSnapshot(
                totalXp = intVal("totalXp", 0),
                currentLevel = intVal("currentLevel", 1).coerceAtLeast(1),
                activeStreakDays = intVal("activeStreakDays", 0),
                readingTimeMinutes = intVal("readingTimeMinutes", 0),
                documentsReadCount = intVal("documentsReadCount", 0),
                documentsDownloadedCount = intVal("documentsDownloadedCount", 0),
                documentsPublishedCount = intVal("documentsPublishedCount", 0),
                pagesReadCount = intVal("pagesReadCount", 0),
                quizzesCompleted = intVal("quizzesCompleted", 0),
                flashcardsMastered = intVal("flashcardsMastered", 0),
                sharesCount = intVal("sharesCount", 0),
                corisBalance = intVal("corisBalance", 10).coerceAtLeast(10)
            )
            if (firestoreStats.hasAnyProgress()) {
                UserStatsCloudPersistence.mergeAndSaveSnapshot(
                    context = context,
                    userId = uid,
                    incoming = firestoreStats,
                    notifyFlow = true
                )
            }

            val favArray = fields.optJSONObject("favoriteDocIds")?.optJSONObject("arrayValue")?.optJSONArray("values")
            if (favArray != null && favArray.length() > 0) {
                val favs = mutableListOf<String>()
                for (i in 0 until favArray.length()) {
                    val v = favArray.optJSONObject(i)?.optString("stringValue")?.trim().orEmpty()
                    if (v.isNotBlank()) favs.add(v)
                }
                if (favs.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeFavoriteDocIds(context, uid, favs)
                }
            }

            val rprogRaw = str("readingProgressJson")
            if (rprogRaw.isNotBlank()) {
                val progressRecords = UserStatsCloudPersistence.parseReadingProgressJson(rprogRaw)
                if (progressRecords.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeReadingProgressList(context, uid, progressRecords)
                }
            }

            val dailyFields = fields.optJSONObject("dailyActivityMap")?.optJSONObject("mapValue")?.optJSONObject("fields")
            if (dailyFields != null && dailyFields.length() > 0) {
                val dailyMap = linkedMapOf<String, Int>()
                val keys = dailyFields.keys()
                while (keys.hasNext()) {
                    val day = keys.next().trim()
                    val vObj = dailyFields.optJSONObject(day)
                    val mins = vObj?.optString("integerValue")?.toIntOrNull()
                        ?: if (vObj?.has("doubleValue") == true) vObj.optDouble("doubleValue", 0.0).toInt() else 0
                    if (day.isNotBlank() && mins > 0) dailyMap[day] = mins
                }
                if (dailyMap.isNotEmpty()) {
                    UserStatsCloudPersistence.mergeDailyActivityMap(context, uid, dailyMap)
                }
            }
        }

        val photo = str("photoUrl").takeIf { it.isNotBlank() }
        return UserEntity(
            id = uid,
            email = str("email"),
            fullName = str("fullName").ifBlank { "Élève BiblioBF" },
            password = str("password"),
            gradeLevel = str("gradeLevel").ifBlank { "3e" },
            schoolName = str("schoolName"),
            city = str("city").ifBlank { "Ouagadougou" },
            seriesOrOption = str("seriesOrOption").ifBlank { "Enseignement Général" },
            preferredSubjects = str("preferredSubjects"),
            readingGoalPagesPerWeek = longVal("readingGoalPagesPerWeek", 30L).toInt().coerceAtLeast(10),
            secretQuestion = str("secretQuestion"),
            secretAnswerHash = str("secretAnswerHash"),
            role = str("role").ifBlank { "USER" },
            isVerified = boolVal("isVerified", true),
            isProfileCompleted = boolVal("isProfileCompleted", true),
            profilePhotoUri = photo,
            createdAt = longVal("createdAt", System.currentTimeMillis())
        )
    }

    internal fun normalizeLookupText(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val noMarks = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noMarks.lowercase().replace(Regex("\\s+"), " ").trim()
    }

    internal fun matchScoreFlexibleName(
        candidateName: String,
        queryName: String,
        allowSubstring: Boolean = true
    ): Int {
        val normCandidate = normalizeLookupText(candidateName)
        val normQuery = normalizeLookupText(queryName)
        if (normCandidate.isBlank() || normQuery.isBlank()) return 0
        if (normCandidate == normQuery) return 3

        val candTokens = normCandidate.split(" ").filter { it.isNotBlank() }
        val queryTokens = normQuery.split(" ").filter { it.isNotBlank() }
        if (candTokens.isNotEmpty() && candTokens.sorted() == queryTokens.sorted()) {
            return 2
        }

        if (allowSubstring && normQuery.length >= 3) {
            if (normCandidate.contains(normQuery)) return 1
            if (queryTokens.all { qt -> candTokens.any { ct -> ct == qt || ct.startsWith(qt) } }) {
                return 1
            }
        }
        return 0
    }

    private fun runRestFetchUserById(userId: String, restoreProgressToLocal: Boolean): UserEntity? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val encodedId = URLEncoder.encode(userId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS/$encodedId?key=$apiKey"
            val resp = executeRestRequest("GET", endpoint) ?: return null
            if (resp.code !in 200..299 || resp.body.isBlank()) return null
            val obj = JSONObject(resp.body)
            parseRestUserDocument(obj, restoreProgressToLocal = restoreProgressToLocal)
        } catch (e: Throwable) {
            Log.w(TAG, "REST fetchUserById failed: ${e.message}")
            null
        }
    }

    private fun lightweightUserProjectedFieldsJson(): JSONArray {
        val projectedFields = listOf(
            "id", "email", "fullName", "fullNameLower", "password",
            "gradeLevel", "schoolName", "city", "seriesOrOption",
            "preferredSubjects", "readingGoalPagesPerWeek",
            "secretQuestion", "secretAnswerHash", "role",
            "isVerified", "isProfileCompleted", "createdAt"
        )
        return JSONArray().apply {
            projectedFields.forEach { f -> put(JSONObject().put("fieldPath", f)) }
        }
    }

    private fun runRestUsersNameQueryDetailed(
        fieldPath: String,
        value: String,
        lightweightProjection: Boolean = true,
        restoreProgressToLocal: Boolean = false
    ): RestUsersOutcome {
        val cfg = resolveFirestoreRestConfig() ?: return RestUsersOutcome.NetworkError
        val (projectId, apiKey, dbId) = cfg
        return try {
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
            val structuredQuery = JSONObject().apply {
                if (lightweightProjection) {
                    put("select", JSONObject().put("fields", lightweightUserProjectedFieldsJson()))
                }
                put("from", JSONArray().apply {
                    put(JSONObject().apply { put("collectionId", COLLECTION_USERS) })
                })
                put("where", JSONObject().apply {
                    put("fieldFilter", JSONObject().apply {
                        put("field", JSONObject().apply { put("fieldPath", fieldPath) })
                        put("op", "EQUAL")
                        put("value", JSONObject().apply { put("stringValue", value) })
                    })
                })
                put("limit", 50)
            }
            val bodyJson = JSONObject().put("structuredQuery", structuredQuery)
            val resp = executeRestRequest("POST", endpoint, bodyJson.toString())
                ?: return RestUsersOutcome.NetworkError
            if (resp.code !in 200..299) {
                Log.w(TAG, "REST user query failed HTTP ${resp.code}: ${resp.body.take(200)}")
                return RestUsersOutcome.HttpError(resp.code, resp.body)
            }
            val raw = resp.body.trim()
            if (raw.isBlank() || !raw.startsWith("[")) return RestUsersOutcome.Success(emptyList())
            val arr = JSONArray(raw)
            val out = mutableListOf<UserEntity>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val docObj = item.optJSONObject("document") ?: continue
                parseRestUserDocument(docObj, restoreProgressToLocal = restoreProgressToLocal)?.let { out.add(it) }
            }
            RestUsersOutcome.Success(out)
        } catch (e: Throwable) {
            Log.w(TAG, "REST user query exception: ${e.message}")
            RestUsersOutcome.NetworkError
        }
    }

    private fun runRestUsersNameQuery(
        fieldPath: String,
        value: String,
        lightweightProjection: Boolean = true,
        restoreProgressToLocal: Boolean = false
    ): List<UserEntity>? {
        return when (val res = runRestUsersNameQueryDetailed(fieldPath, value, lightweightProjection, restoreProgressToLocal)) {
            is RestUsersOutcome.Success -> res.users
            else -> null
        }
    }

    private fun runRestAllUsersProjectionQuery(
        lightweightProjection: Boolean = true,
        restoreProgressToLocal: Boolean = false,
        limit: Int = 500
    ): RestUsersOutcome {
        val cfg = resolveFirestoreRestConfig() ?: return RestUsersOutcome.NetworkError
        val (projectId, apiKey, dbId) = cfg
        return try {
            val maskQuery = if (lightweightProjection) {
                val fields = listOf(
                    "id", "email", "fullName", "fullNameLower", "password",
                    "gradeLevel", "schoolName", "city", "seriesOrOption",
                    "preferredSubjects", "readingGoalPagesPerWeek",
                    "secretQuestion", "secretAnswerHash", "role",
                    "isVerified", "isProfileCompleted", "createdAt"
                )
                fields.joinToString("&") { "mask.fieldPaths=${URLEncoder.encode(it, "UTF-8")}" }
            } else ""

            val allUsers = mutableListOf<UserEntity>()
            var pageToken: String? = null
            var pagesFetched = 0
            val maxPages = ((limit.coerceAtLeast(300) + 299) / 300).coerceIn(1, 20)
            var sawSuccessResponse = false

            do {
                val pageSize = minOf(300, (limit - allUsers.size).coerceAtLeast(1))
                val urlSb = StringBuilder("https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS?key=$apiKey&pageSize=$pageSize")
                if (maskQuery.isNotBlank()) {
                    urlSb.append("&").append(maskQuery)
                }
                if (!pageToken.isNullOrBlank()) {
                    urlSb.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
                }

                val resp = executeRestRequest("GET", urlSb.toString())
                    ?: return if (sawSuccessResponse) RestUsersOutcome.Success(allUsers) else RestUsersOutcome.NetworkError
                if (resp.code !in 200..299) {
                    Log.w(TAG, "REST users list page failed HTTP ${resp.code}")
                    return if (sawSuccessResponse) RestUsersOutcome.Success(allUsers) else RestUsersOutcome.HttpError(resp.code, resp.body)
                }
                sawSuccessResponse = true
                val raw = resp.body.trim()
                if (raw.isBlank() || !raw.startsWith("{")) break
                val pageObj = JSONObject(raw)
                val docsArr = pageObj.optJSONArray("documents")
                if (docsArr != null) {
                    for (i in 0 until docsArr.length()) {
                        val docObj = docsArr.optJSONObject(i) ?: continue
                        parseRestUserDocument(docObj, restoreProgressToLocal = restoreProgressToLocal)?.let { allUsers.add(it) }
                    }
                }
                pageToken = pageObj.optString("nextPageToken", "").takeIf { it.isNotBlank() }
                pagesFetched++
            } while (!pageToken.isNullOrBlank() && pagesFetched < maxPages && allUsers.size < limit)

            RestUsersOutcome.Success(allUsers)
        } catch (e: Throwable) {
            Log.w(TAG, "REST users paginated scan exception: ${e.message}")
            RestUsersOutcome.NetworkError
        }
    }

    suspend fun fetchUsersByNameDetailedFromFirestore(
        fullName: String,
        allowFuzzyMatch: Boolean = true
    ): Result<List<UserEntity>> = withContext(Dispatchers.IO) {
        val db = firestore
        val clean = fullName.trim().replace(Regex("\\s+"), " ")
        if (clean.isBlank()) return@withContext Result.success(emptyList())

        // 1. Direct HTTPS REST lookup (fuzzy/accent/order-insensitive without AppCheck/gRPC stalls)
        var lastRestFailure: RestUsersOutcome? = null

        val primaryField = if (clean.contains("@")) "email" else "fullNameLower"
        val primaryOutcome = runRestUsersNameQueryDetailed(primaryField, clean.lowercase(), lightweightProjection = true)
        when (primaryOutcome) {
            is RestUsersOutcome.Success -> {
                val directMatches = primaryOutcome.users.toMutableList()
                if (!clean.contains("@")) {
                    // Check exact-case fullName and reversed token order before full paginated scan
                    if (directMatches.isEmpty()) {
                        val exactOutcome = runRestUsersNameQueryDetailed("fullName", clean, lightweightProjection = true)
                        if (exactOutcome is RestUsersOutcome.Success && exactOutcome.users.isNotEmpty()) {
                            directMatches.addAll(exactOutcome.users)
                        }
                    }
                    val tokens = clean.lowercase().split(" ").filter { it.isNotBlank() }
                    if (directMatches.isEmpty() && tokens.size >= 2) {
                        val reversedQuery = tokens.reversed().joinToString(" ")
                        val revOutcome = runRestUsersNameQueryDetailed("fullNameLower", reversedQuery, lightweightProjection = true)
                        if (revOutcome is RestUsersOutcome.Success && revOutcome.users.isNotEmpty()) {
                            directMatches.addAll(revOutcome.users)
                        }
                    }
                }

                if (directMatches.isNotEmpty()) {
                    val prioritized = directMatches
                        .distinctBy { it.id }
                        .sortedByDescending { u ->
                            val hasRecovery = if (u.secretQuestion.isNotBlank() && u.secretAnswerHash.isNotBlank()) 10 else 0
                            hasRecovery + matchScoreFlexibleName(u.fullName, clean, allowSubstring = allowFuzzyMatch)
                        }
                    return@withContext Result.success(prioritized)
                }

                // Quota-safe guard: never scan all 5,000 Firestore user docs per login attempt.
                // Accent/order-insensitive matching is handled natively via SQL indexes in Cloudflare D1.
                return@withContext Result.success(emptyList())
            }
            is RestUsersOutcome.HttpError, is RestUsersOutcome.NetworkError -> {
                lastRestFailure = primaryOutcome
            }
        }

        // 2. Fallback to Firestore SDK only if REST could not complete
        if (db != null) {
            try {
                val lowerSnap = withTimeoutOrNull(6_000L) {
                    db.collection(COLLECTION_USERS)
                        .whereEqualTo(primaryField, clean.lowercase())
                        .limit(20)
                        .get()
                        .await()
                }
                if (lowerSnap != null) {
                    if (!lowerSnap.isEmpty) {
                        val parsed = lowerSnap.documents.mapNotNull { doc ->
                            try {
                                if (!doc.exists()) null else parseUserDocument(doc, restoreProgressToLocal = false)
                            } catch (_: Exception) {
                                null
                            }
                        }
                        return@withContext Result.success(parsed)
                    }
                    if (!clean.contains("@")) {
                        val exactSnap = withTimeoutOrNull(4_000L) {
                            db.collection(COLLECTION_USERS)
                                .whereEqualTo("fullName", clean)
                                .limit(20)
                                .get()
                                .await()
                        }
                        if (exactSnap != null) {
                            val parsed = exactSnap.documents.mapNotNull { doc ->
                                try {
                                    if (!doc.exists()) null else parseUserDocument(doc, restoreProgressToLocal = false)
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            return@withContext Result.success(parsed)
                        }
                    }
                    return@withContext Result.success(emptyList())
                }
            } catch (e: Exception) {
                Log.w(TAG, "SDK fallback fetchUsersByName failed: ${e.message}")
            }
        }

        val errMsg = when (val fail = lastRestFailure) {
            is RestUsersOutcome.HttpError -> {
                if (fail.code == 429 || fail.body.contains("RESOURCE_EXHAUSTED", ignoreCase = true)) {
                    "Service momentanément saturé. Veuillez réessayer dans quelques instants."
                } else {
                    "Connexion impossible pour le moment. Veuillez réessayer."
                }
            }
            else -> "Aucune connexion Internet ou signal trop faible. Veuillez vérifier votre connexion et réessayer."
        }
        Result.failure(Exception(errMsg))
    }

    suspend fun fetchUsersByNameFromFirestore(fullName: String): List<UserEntity> {
        return fetchUsersByNameDetailedFromFirestore(fullName).getOrDefault(emptyList())
    }

    suspend fun fetchAllUsersFromFirestore(): List<UserEntity> = withContext(Dispatchers.IO) {
        // 1. REST runQuery first (reliable over VPN & weak networks)
        val restRes = runRestAllUsersProjectionQuery(
            lightweightProjection = false,
            restoreProgressToLocal = false,
            limit = 500
        )
        if (restRes is RestUsersOutcome.Success) {
            return@withContext restRes.users
        }

        // 2. Firestore SDK fallback
        val db = firestore ?: return@withContext emptyList()
        try {
            val snapshot = withTimeoutOrNull(12_000L) {
                db.collection(COLLECTION_USERS).get().await()
            } ?: return@withContext emptyList()

            snapshot.documents.mapNotNull { doc ->
                try {
                    if (!doc.exists()) return@mapNotNull null
                    parseUserDocument(doc, restoreProgressToLocal = false)
                } catch (_: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching all users from Firestore: ${e.message}")
            emptyList()
        }
    }

    /**
     * Lightweight public projection for rankings/leagues.
     * Requests ONLY public display & grouping fields (NO email, password, or secret answers)
     * and reads real totalXp directly from each student's Firestore document.
     */
    data class PublicLeaderboardEntry(
        val userId: String,
        val fullName: String,
        val profilePhotoUri: String? = null,
        val gradeLevel: String = "",
        val seriesOrOption: String = "",
        val schoolName: String = "",
        val city: String = "",
        val role: String = "USER",
        val totalXp: Int = 0
    )

    suspend fun fetchPublicLeaderboardEntriesFromFirestore(limit: Int = 500): List<PublicLeaderboardEntry> = withContext(Dispatchers.IO) {
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            try {
                val fields = listOf(
                    "id", "fullName", "photoUrl", "gradeLevel",
                    "seriesOrOption", "schoolName", "city", "role", "totalXp"
                )
                val maskQuery = fields.joinToString("&") { "mask.fieldPaths=${URLEncoder.encode(it, "UTF-8")}" }
                val entries = mutableListOf<PublicLeaderboardEntry>()
                var pageToken: String? = null
                var pagesFetched = 0
                val maxPages = ((limit.coerceAtLeast(300) + 299) / 300).coerceIn(1, 10)
                var sawSuccess = false

                do {
                    val pageSize = minOf(300, (limit - entries.size).coerceAtLeast(1))
                    val urlSb = StringBuilder(
                        "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS?key=$apiKey&pageSize=$pageSize&$maskQuery"
                    )
                    if (!pageToken.isNullOrBlank()) {
                        urlSb.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
                    }
                    val resp = executeRestRequest("GET", urlSb.toString()) ?: break
                    if (resp.code !in 200..299) break
                    sawSuccess = true
                    val raw = resp.body.trim()
                    if (raw.isBlank() || !raw.startsWith("{")) break
                    val pageObj = JSONObject(raw)
                    val docsArr = pageObj.optJSONArray("documents")
                    if (docsArr != null) {
                        for (i in 0 until docsArr.length()) {
                            val docObj = docsArr.optJSONObject(i) ?: continue
                            val docFields = docObj.optJSONObject("fields") ?: continue
                            fun str(k: String): String =
                                docFields.optJSONObject(k)?.optString("stringValue")?.trim().orEmpty()
                            fun intVal(k: String): Int {
                                val f = docFields.optJSONObject(k) ?: return 0
                                return f.optString("integerValue").toIntOrNull()
                                    ?: if (f.has("doubleValue")) f.optDouble("doubleValue", 0.0).toInt() else 0
                            }
                            val fallbackId = docObj.optString("name", "").substringAfterLast("/").trim()
                            val uid = str("id").ifBlank { fallbackId }
                            if (uid.isBlank()) continue
                            entries.add(
                                PublicLeaderboardEntry(
                                    userId = uid,
                                    fullName = str("fullName").ifBlank { "Élève du Faso" },
                                    profilePhotoUri = str("photoUrl").takeIf { it.isNotBlank() },
                                    gradeLevel = str("gradeLevel"),
                                    seriesOrOption = str("seriesOrOption"),
                                    schoolName = str("schoolName"),
                                    city = str("city"),
                                    role = str("role").ifBlank { "USER" },
                                    totalXp = intVal("totalXp").coerceAtLeast(0)
                                )
                            )
                        }
                    }
                    pageToken = pageObj.optString("nextPageToken", "").takeIf { it.isNotBlank() }
                    pagesFetched++
                } while (!pageToken.isNullOrBlank() && pagesFetched < maxPages && entries.size < limit)

                if (sawSuccess && entries.isNotEmpty()) {
                    return@withContext entries
                }
            } catch (e: Exception) {
                Log.w(TAG, "REST leaderboard fetch error: ${e.message}")
            }
        }

        // Firestore SDK fallback
        val db = firestore ?: return@withContext emptyList()
        try {
            val snapshot = withTimeoutOrNull(12_000L) {
                db.collection(COLLECTION_USERS).get().await()
            } ?: return@withContext emptyList()

            snapshot.documents.mapNotNull { doc ->
                try {
                    if (!doc.exists()) return@mapNotNull null
                    val uid = doc.getString("id")?.takeIf { it.isNotBlank() } ?: doc.id
                    PublicLeaderboardEntry(
                        userId = uid,
                        fullName = doc.getString("fullName")?.takeIf { it.isNotBlank() } ?: "Élève du Faso",
                        profilePhotoUri = doc.getString("photoUrl")?.takeIf { it.isNotBlank() },
                        gradeLevel = doc.getString("gradeLevel").orEmpty(),
                        seriesOrOption = doc.getString("seriesOrOption").orEmpty(),
                        schoolName = doc.getString("schoolName").orEmpty(),
                        city = doc.getString("city").orEmpty(),
                        role = doc.getString("role")?.takeIf { it.isNotBlank() } ?: "USER",
                        totalXp = ((doc.get("totalXp") as? Number)?.toInt() ?: 0).coerceAtLeast(0)
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "SDK leaderboard fetch error: ${e.message}")
            emptyList()
        }
    }

    suspend fun deleteUserFromFirestore(userId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanUserId = sanitizeFirestoreId(userId)
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(cleanUserId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS/$encodedId?key=$apiKey"
            val resp = executeRestRequest("DELETE", endpoint)
            if (resp != null && (resp.code in 200..299 || resp.code == 404)) {
                return@withContext true
            }
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_USERS).document(cleanUserId).delete().await()
                true
            } == true
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting user from Firestore: ${e.message}")
            false
        }
    }

    /**
     * Checks whether a user profile exists in Firestore.
     * Returns null on network/timeout errors so the client does not erroneously sign users out offline.
     */
    suspend fun checkUserExistsInFirestore(userId: String): Boolean? = withContext(Dispatchers.IO) {
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(userId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_USERS/$encodedId?mask.fieldPaths=id&key=$apiKey"
            val resp = executeRestRequest("GET", endpoint)
            if (resp != null) {
                when (resp.code) {
                    in 200..299 -> return@withContext true
                    404 -> return@withContext false
                }
            }
        }
        val db = firestore
        if (db != null) {
            try {
                val snapshot = withTimeoutOrNull(6_000L) {
                    db.collection(COLLECTION_USERS).document(userId).get().await()
                }
                if (snapshot != null) return@withContext snapshot.exists()
            } catch (e: Exception) {
                Log.d(TAG, "SDK checkUserExistsInFirestore failed: ${e.message}")
            }
        }
        null
    }

    suspend fun updateUserRoleAndGradeInFirestore(
        userId: String,
        role: String,
        grade: String
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanUserId = sanitizeFirestoreId(userId)
        val safeRole = role.trim().uppercase().let { if (it == "ADMIN") "ADMIN" else "USER" }
        val cleanGrade = grade.trim().take(80)
        val now = System.currentTimeMillis()
        val patch = hashMapOf<String, Any?>(
            "role" to safeRole,
            "gradeLevel" to cleanGrade,
            "updatedAt" to now
        )
        if (syncUserViaRest(cleanUserId, patch).succeeded) {
            return@withContext true
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_USERS)
                    .document(cleanUserId)
                    .set(patch, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (e: Exception) {
            Log.w(TAG, "updateUserRoleAndGradeInFirestore failed: ${e.message}")
            false
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE READING SESSIONS
    // -------------------------------------------------------------

    suspend fun recordReadingSession(
        userId: String,
        docId: String,
        pageNumber: Int,
        totalPages: Int,
        durationSeconds: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (userId.isBlank() || docId.isBlank()) return@withContext false
        try {
            val cleanUserId = sanitizeFirestoreId(userId)
            val cleanDocId = sanitizeFirestoreId(docId)
            val sessionId = sanitizeFirestoreId("${cleanUserId}_$cleanDocId", maxLen = 160)
            val now = System.currentTimeMillis()
            // Primary: Cloudflare D1
            if (com.example.data.remote.CloudflareD1AuthClient.recordReadingSession(
                    id = sessionId,
                    userId = cleanUserId,
                    docId = cleanDocId,
                    pageNumber = pageNumber,
                    totalPages = totalPages,
                    durationSeconds = durationSeconds,
                    updatedAt = now
                )
            ) {
                return@withContext true
            }
            val payload = hashMapOf<String, Any?>(
                "id" to sessionId,
                "userId" to cleanUserId,
                "docId" to cleanDocId,
                "pageNumber" to pageNumber.coerceAtLeast(0),
                "totalPages" to totalPages.coerceAtLeast(1),
                "durationSeconds" to durationSeconds.coerceAtLeast(0),
                "updatedAt" to now
            )
            val cfg = resolveFirestoreRestConfig()
            if (cfg != null) {
                val (projectId, apiKey, dbId) = cfg
                val encodedId = URLEncoder.encode(sessionId, "UTF-8")
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_READING_SESSIONS/$encodedId?key=$apiKey"
                val fieldsObj = JSONObject().apply {
                    payload.forEach { (k, v) -> put(k, toFirestoreRestValue(v)) }
                }
                val resp = executeRestRequest("PATCH", endpoint, JSONObject().put("fields", fieldsObj).toString())
                if (resp != null && resp.code in 200..299) {
                    return@withContext true
                }
            }
            val db = firestore ?: return@withContext false
            withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_READING_SESSIONS)
                    .document(sessionId)
                    .set(payload, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (e: Exception) {
            Log.d(TAG, "recordReadingSession warning: ${e.message}")
            false
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE BROADCAST NOTIFICATIONS & REALTIME LISTENER
    // -------------------------------------------------------------

    suspend fun broadcastNotification(
        targetType: String,
        targetGrade: String?,
        targetUserId: String?,
        title: String,
        message: String,
        category: String,
        targetDocId: String?
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val notifId = "notif_cloud_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val cleanType = targetType.trim().uppercase().let {
                if (it == "GRADE" || it == "USER") it else "ALL"
            }
            val cleanTitle = title.trim().ifBlank { "Nouvelle notification" }.take(200)
            val cleanMessage = message.trim().ifBlank { cleanTitle }.take(2000)
            val cleanCategory = category.trim().ifBlank { "SYSTEM" }.take(80)
            val now = System.currentTimeMillis()
            val cleanGrade = targetGrade?.trim()?.takeIf { it.isNotBlank() }?.take(80)
            val cleanTargetUser = targetUserId?.trim()?.takeIf { it.isNotBlank() }?.take(160)
            val cleanTargetDoc = targetDocId?.trim()?.takeIf { it.isNotBlank() }?.take(160)
            // Primary: Cloudflare D1
            if (com.example.data.remote.CloudflareD1AuthClient.broadcastNotification(
                    id = notifId,
                    targetType = cleanType,
                    targetGrade = cleanGrade,
                    targetUserId = cleanTargetUser,
                    title = cleanTitle,
                    message = cleanMessage,
                    category = cleanCategory,
                    targetDocId = cleanTargetDoc,
                    createdAt = now
                )
            ) {
                return@withContext true
            }
            val payload = hashMapOf<String, Any?>(
                "id" to notifId,
                "targetType" to cleanType,
                "targetGrade" to cleanGrade,
                "targetUserId" to cleanTargetUser,
                "title" to cleanTitle,
                "message" to cleanMessage,
                "category" to cleanCategory,
                "targetDocId" to cleanTargetDoc,
                "createdAt" to now
            )
            val cfg = resolveFirestoreRestConfig()
            if (cfg != null) {
                val (projectId, apiKey, dbId) = cfg
                val encodedId = URLEncoder.encode(notifId, "UTF-8")
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_NOTIFICATIONS/$encodedId?key=$apiKey"
                val fieldsObj = JSONObject().apply {
                    payload.forEach { (k, v) -> put(k, toFirestoreRestValue(v)) }
                }
                val resp = executeRestRequest("PATCH", endpoint, JSONObject().put("fields", fieldsObj).toString())
                if (resp != null && resp.code in 200..299) {
                    return@withContext true
                }
            }
            val db = firestore ?: return@withContext false
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_NOTIFICATIONS)
                    .document(notifId)
                    .set(payload, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (e: Exception) {
            Log.w(TAG, "Could not send broadcast notification to Firestore: ${e.message}")
            false
        }
    }

    private fun fetchBroadcastNotificationsViaRest(userGrade: String?, userId: String?): List<JSONObject>? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val sevenDaysAgo = System.currentTimeMillis() - (7L * 24L * 3600L * 1000L)
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
            val structuredQuery = JSONObject().apply {
                put("from", JSONArray().apply {
                    put(JSONObject().apply { put("collectionId", COLLECTION_NOTIFICATIONS) })
                })
                put("where", JSONObject().apply {
                    put("fieldFilter", JSONObject().apply {
                        put("field", JSONObject().apply { put("fieldPath", "createdAt") })
                        put("op", "GREATER_THAN_OR_EQUAL")
                        put("value", JSONObject().apply { put("integerValue", sevenDaysAgo.toString()) })
                    })
                })
                put("orderBy", JSONArray().apply {
                    put(JSONObject().apply {
                        put("field", JSONObject().apply { put("fieldPath", "createdAt") })
                        put("direction", "DESCENDING")
                    })
                })
                put("limit", 30)
            }
            val resp = executeRestRequest("POST", endpoint, JSONObject().put("structuredQuery", structuredQuery).toString())
                ?: return null
            if (isQuotaExceededResponse(resp.code, resp.body)) {
                markNotificationsQuotaExceeded()
                Log.w(TAG, "REST broadcast notifications hit HTTP 429 quota limit; backing off 15 min")
                return emptyList()
            }
            if (resp.code !in 200..299) return null
            val raw = resp.body.trim()
            if (raw.isBlank() || !raw.startsWith("[")) return emptyList()

            val arr = JSONArray(raw)
            val result = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) {
                val docObj = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
                val fields = docObj.optJSONObject("fields") ?: continue
                fun str(k: String): String = fields.optJSONObject(k)?.optString("stringValue")?.trim().orEmpty()
                val docId = docObj.optString("name", "").substringAfterLast("/").trim()
                val targetType = str("targetType").ifBlank { "ALL" }.uppercase()
                val targetGrade = str("targetGrade")
                val targetUser = str("targetUserId")
                val isMatch = when (targetType) {
                    "ALL" -> true
                    "GRADE" -> targetGrade.equals("Tous", ignoreCase = true) ||
                        (!userGrade.isNullOrBlank() && targetGrade.isNotBlank() &&
                            targetGrade.equals(userGrade.trim(), ignoreCase = true))
                    "USER" -> !userId.isNullOrBlank() && targetUser.isNotBlank() && targetUser == userId.trim()
                    else -> false
                }
                if (isMatch) {
                    val createdAt = fields.optJSONObject("createdAt")?.optString("integerValue")?.toLongOrNull()
                        ?: System.currentTimeMillis()
                    result.add(
                        JSONObject().apply {
                            put("id", str("id").ifBlank { docId })
                            put("title", str("title").ifBlank { "Nouvelle notification" })
                            put("message", str("message"))
                            put("category", str("category").ifBlank { "SYSTEM" })
                            put("target_type", targetType)
                            put("target_grade", targetGrade)
                            put("target_user_id", targetUser)
                            put("target_doc_id", str("targetDocId"))
                            put("created_at", createdAt)
                        }
                    )
                }
            }
            result
        } catch (e: Throwable) {
            Log.w(TAG, "REST broadcast notifications fetch warning: ${e.message}")
            null
        }
    }

    suspend fun fetchBroadcastNotifications(userGrade: String?, userId: String?): List<JSONObject> = withContext(Dispatchers.IO) {
        // Primary: Cloudflare D1 (zero Firestore quota)
        com.example.data.remote.CloudflareD1AuthClient.fetchNotifications(userGrade, userId)
            ?.let { return@withContext it }

        if (isNotificationsQuotaBackedOff()) {
            Log.w(TAG, "Skipping Firestore broadcast notifications read (active 429 quota backoff)")
            return@withContext emptyList()
        }
        fetchBroadcastNotificationsViaRest(userGrade, userId)?.let { return@withContext it }

        if (isNotificationsQuotaBackedOff()) {
            return@withContext emptyList()
        }
        val db = firestore ?: return@withContext emptyList()
        try {
            val sevenDaysAgo = System.currentTimeMillis() - (7L * 24L * 3600L * 1000L)
            val snapshot = withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_NOTIFICATIONS)
                    .whereGreaterThanOrEqualTo("createdAt", sevenDaysAgo)
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(30)
                    .get()
                    .await()
            } ?: return@withContext emptyList()

            val result = mutableListOf<JSONObject>()
            for (doc in snapshot.documents) {
                val targetType = (doc.getString("targetType") ?: "ALL").trim().uppercase()
                val targetGrade = doc.getString("targetGrade")?.trim().orEmpty()
                val targetUser = doc.getString("targetUserId")?.trim().orEmpty()

                val isMatch = when (targetType) {
                    "ALL" -> true
                    "GRADE" -> targetGrade.equals("Tous", ignoreCase = true) ||
                        (!userGrade.isNullOrBlank() && targetGrade.isNotBlank() &&
                            targetGrade.equals(userGrade.trim(), ignoreCase = true))
                    "USER" -> !userId.isNullOrBlank() && targetUser.isNotBlank() &&
                        targetUser == userId.trim()
                    else -> false
                }
                if (isMatch) {
                    result.add(
                        JSONObject().apply {
                            put("id", doc.getString("id") ?: doc.id)
                            put("title", doc.getString("title") ?: "Nouvelle notification")
                            put("message", doc.getString("message") ?: "")
                            put("category", doc.getString("category") ?: "SYSTEM")
                            put("target_type", targetType)
                            put("target_grade", targetGrade)
                            put("target_user_id", targetUser)
                            put("target_doc_id", doc.getString("targetDocId") ?: "")
                            put("created_at", (doc.get("createdAt") as? Number)?.toLong() ?: System.currentTimeMillis())
                        }
                    )
                }
            }
            result
        } catch (e: Exception) {
            if (isQuotaExceededResponse(0, e.message)) {
                markNotificationsQuotaExceeded()
            }
            Log.w(TAG, "Error fetching Firestore broadcast notifications: ${e.message}")
            emptyList()
        }
    }

    /**
     * Subscribes to real-time Firestore broadcast notification updates.
     */
    fun listenToBroadcastNotifications(onChange: () -> Unit): ListenerRegistration? {
        val db = firestore ?: return null
        return try {
            val cutoff = System.currentTimeMillis() - (2L * 24L * 3600L * 1000L)
            var reg: ListenerRegistration? = null
            reg = db.collection(COLLECTION_NOTIFICATIONS)
                .whereGreaterThanOrEqualTo("createdAt", cutoff)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "Realtime notification listener detached after error: ${error.message}")
                        if (isQuotaExceededResponse(0, error.message)) {
                            markNotificationsQuotaExceeded()
                        }
                        runCatching { reg?.remove() }
                        return@addSnapshotListener
                    }
                    if (snapshot != null && !snapshot.isEmpty) {
                        onChange()
                    }
                }
            reg
        } catch (e: Throwable) {
            Log.w(TAG, "Could not attach Firestore notification listener: ${e.message}")
            null
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE DOCUMENT COMMENTS
    // -------------------------------------------------------------

    private fun fetchDocumentCommentsViaRest(docId: String): List<DocumentCommentEntity>? {
        val cfg = resolveFirestoreRestConfig() ?: return null
        val (projectId, apiKey, dbId) = cfg
        return try {
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
            val structuredQuery = JSONObject().apply {
                put("from", JSONArray().apply {
                    put(JSONObject().apply { put("collectionId", COLLECTION_COMMENTS) })
                })
                put("where", JSONObject().apply {
                    put("fieldFilter", JSONObject().apply {
                        put("field", JSONObject().apply { put("fieldPath", "docId") })
                        put("op", "EQUAL")
                        put("value", JSONObject().apply { put("stringValue", docId) })
                    })
                })
                put("limit", 300)
            }
            val resp = executeRestRequest("POST", endpoint, JSONObject().put("structuredQuery", structuredQuery).toString())
                ?: return null
            if (resp.code !in 200..299) return null
            val raw = resp.body.trim()
            if (raw.isBlank() || !raw.startsWith("[")) return emptyList()

            val arr = JSONArray(raw)
            val comments = mutableListOf<DocumentCommentEntity>()
            for (i in 0 until arr.length()) {
                val docObj = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
                val fields = docObj.optJSONObject("fields") ?: continue
                fun str(k: String): String = fields.optJSONObject(k)?.optString("stringValue").orEmpty()
                val text = str("text").trim()
                if (text.isBlank()) continue
                val fallbackId = docObj.optString("name", "").substringAfterLast("/").trim()
                val createdAt = fields.optJSONObject("createdAtMillis")?.optString("integerValue")?.toLongOrNull()
                    ?: System.currentTimeMillis()
                comments.add(
                    DocumentCommentEntity(
                        id = str("id").ifBlank { fallbackId },
                        docId = str("docId").ifBlank { docId },
                        userId = str("userId").ifBlank { "user" },
                        userName = str("userName").ifBlank { "Élève" },
                        userGrade = str("userGrade"),
                        text = text,
                        parentId = str("parentId").takeIf { it.isNotBlank() && it != "null" },
                        replyToUserName = str("replyToUserName").takeIf { it.isNotBlank() && it != "null" },
                        createdAtMillis = createdAt
                    )
                )
            }
            comments.sortedBy { it.createdAtMillis }
        } catch (e: Throwable) {
            Log.w(TAG, "REST fetchDocumentComments warning for $docId: ${e.message}")
            null
        }
    }

    suspend fun fetchDocumentComments(docId: String): List<DocumentCommentEntity> = withContext(Dispatchers.IO) {
        // Primary: Cloudflare D1
        com.example.data.remote.CloudflareD1AuthClient.fetchComments(docId)
            ?.let { return@withContext it }

        fetchDocumentCommentsViaRest(docId)?.let { return@withContext it }

        val db = firestore ?: return@withContext emptyList()
        try {
            val snapshot = withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_COMMENTS)
                    .whereEqualTo("docId", docId)
                    .get()
                    .await()
            } ?: return@withContext emptyList()

            snapshot.documents.mapNotNull { doc ->
                val text = doc.getString("text")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DocumentCommentEntity(
                    id = doc.getString("id") ?: doc.id,
                    docId = doc.getString("docId") ?: docId,
                    userId = doc.getString("userId") ?: "user",
                    userName = doc.getString("userName") ?: "Élève",
                    userGrade = doc.getString("userGrade") ?: "",
                    text = text,
                    parentId = doc.getString("parentId")?.takeIf { it.isNotBlank() && it != "null" },
                    replyToUserName = doc.getString("replyToUserName")?.takeIf { it.isNotBlank() && it != "null" },
                    createdAtMillis = (doc.get("createdAtMillis") as? Number)?.toLong() ?: System.currentTimeMillis()
                )
            }.sortedBy { it.createdAtMillis }
        } catch (e: Exception) {
            Log.w(TAG, "fetchDocumentComments error for $docId: ${e.message}")
            emptyList()
        }
    }

    suspend fun postDocumentComment(comment: DocumentCommentEntity): Boolean = withContext(Dispatchers.IO) {
        val cleanText = comment.text.trim().take(2000)
        if (cleanText.isBlank()) return@withContext false
        try {
            val cleanId = sanitizeFirestoreId(comment.id)
            val cleanDocId = sanitizeFirestoreId(comment.docId)
            val cleanUserId = sanitizeFirestoreId(comment.userId)
            val cleanUserName = comment.userName.trim().ifBlank { "Élève" }.take(200)
            val cleanGrade = comment.userGrade.take(80)
            val cleanParent = comment.parentId?.trim()?.takeIf { it.isNotBlank() }?.take(160)
            val cleanReplyTo = comment.replyToUserName?.trim()?.takeIf { it.isNotBlank() }?.take(200)
            val createdAt = comment.createdAtMillis.coerceAtLeast(0L)
            val normalizedComment = comment.copy(
                id = cleanId,
                docId = cleanDocId,
                userId = cleanUserId,
                userName = cleanUserName,
                userGrade = cleanGrade,
                text = cleanText,
                parentId = cleanParent,
                replyToUserName = cleanReplyTo,
                createdAtMillis = createdAt
            )
            // Primary: Cloudflare D1
            if (com.example.data.remote.CloudflareD1AuthClient.postComment(normalizedComment)) {
                return@withContext true
            }
            val payload = hashMapOf<String, Any?>(
                "id" to cleanId,
                "docId" to cleanDocId,
                "userId" to cleanUserId,
                "userName" to cleanUserName,
                "userGrade" to cleanGrade,
                "text" to cleanText,
                "parentId" to cleanParent,
                "replyToUserName" to cleanReplyTo,
                "createdAtMillis" to createdAt
            )
            val cfg = resolveFirestoreRestConfig()
            if (cfg != null) {
                val (projectId, apiKey, dbId) = cfg
                val encodedId = URLEncoder.encode(cleanId, "UTF-8")
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_COMMENTS/$encodedId?key=$apiKey"
                val fieldsObj = JSONObject().apply {
                    payload.forEach { (k, v) -> put(k, toFirestoreRestValue(v)) }
                }
                val resp = executeRestRequest("PATCH", endpoint, JSONObject().put("fields", fieldsObj).toString())
                if (resp != null && resp.code in 200..299) {
                    return@withContext true
                }
            }
            val db = firestore ?: return@withContext false
            withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_COMMENTS)
                    .document(cleanId)
                    .set(payload, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (e: Exception) {
            Log.w(TAG, "postDocumentComment error: ${e.message}")
            false
        }
    }

    suspend fun deleteDocumentComment(commentId: String, requesterUserId: String? = null): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(commentId)
        // Primary: Cloudflare D1
        if (com.example.data.remote.CloudflareD1AuthClient.deleteComment(cleanId, requesterUserId)) {
            return@withContext true
        }
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_COMMENTS/$encodedId?key=$apiKey"
            val resp = executeRestRequest("DELETE", endpoint)
            if (resp != null && (resp.code in 200..299 || resp.code == 404)) {
                return@withContext true
            }
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_COMMENTS).document(cleanId).delete().await()
                true
            } == true
        } catch (e: Exception) {
            Log.w(TAG, "deleteDocumentComment error: ${e.message}")
            false
        }
    }

    // -------------------------------------------------------------
    // APP-WIDE ERROR & CRASH TELEMETRY (ADMIN MONITORING ONLY)
    // -------------------------------------------------------------

    suspend fun reportAppError(report: com.example.util.AppErrorReport): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanId = sanitizeFirestoreId(report.id).ifBlank {
                sanitizeFirestoreId(com.example.util.AppErrorReporter.buildFingerprintId(report.category, report.title, report.docId))
            }
            val now = System.currentTimeMillis()
            var existingOccurrences = 0
            var existingCreatedAt = report.createdAt.takeIf { it > 0L } ?: now
            val normCategoryEarly = report.category.trim().uppercase().let {
                if (it in com.example.util.AppErrorReporter.ALLOWED_CATEGORIES) it else "NETWORK"
            }
            val safeTitle = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.title).ifBlank { "Anomalie" }.take(240)
            val safeDetails = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.details).take(7500)
            val safeDocId = report.docId.trim().take(150)
            val safeDocTitle = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.docTitle).take(280)
            val safeScreen = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.screen).take(110)
            val safeAppVer = report.appVersion.trim().take(55)
            val safeBrand = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.deviceBrand).take(60)
            val safeDevice = report.deviceModel.trim().take(110)
            val safeAndroid = report.androidVersion.trim().take(38)
            val safeUserId = report.userId.trim().take(120)
            val safeUserName = com.example.util.AppErrorReporter.sanitizeSensitiveText(report.userName).take(120)
            val safeGrade = report.userGrade.trim().take(75)

            // Primary: Cloudflare D1 (atomic server-side occurrences increment)
            if (com.example.data.remote.CloudflareD1AuthClient.reportAppError(
                    id = cleanId,
                    category = normCategoryEarly,
                    title = safeTitle,
                    details = safeDetails,
                    docId = safeDocId,
                    docTitle = safeDocTitle,
                    screen = safeScreen,
                    appVersion = safeAppVer,
                    deviceModel = safeDevice,
                    androidVersion = safeAndroid,
                    userGrade = safeGrade,
                    occurrences = report.occurrences.coerceAtLeast(1),
                    createdAt = existingCreatedAt,
                    deviceBrand = safeBrand,
                    userId = safeUserId,
                    userName = safeUserName
                )
            ) {
                return@withContext true
            }

            val cfg = resolveFirestoreRestConfig()
            if (cfg != null) {
                val (projectId, apiKey, dbId) = cfg
                val encodedId = URLEncoder.encode(cleanId, "UTF-8")
                val getEndpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_APP_ERRORS/$encodedId?key=$apiKey"
                val existingResp = executeRestRequest("GET", getEndpoint)
                if (existingResp != null && existingResp.code in 200..299 && existingResp.body.trim().startsWith("{")) {
                    runCatching {
                        val fields = JSONObject(existingResp.body).optJSONObject("fields")
                        existingOccurrences = fields?.optJSONObject("occurrences")?.optString("integerValue")?.toIntOrNull() ?: 1
                        val prevCreated = fields?.optJSONObject("createdAt")?.optString("integerValue")?.toLongOrNull()
                        if (prevCreated != null && prevCreated > 0L) existingCreatedAt = prevCreated
                    }
                }
            }

            val finalOccurrences = (existingOccurrences + report.occurrences.coerceAtLeast(1)).coerceAtLeast(1)
            val normCategory = report.category.trim().uppercase().let {
                if (it in com.example.util.AppErrorReporter.ALLOWED_CATEGORIES) it else "NETWORK"
            }
            val payload = hashMapOf<String, Any?>(
                "id" to cleanId,
                "category" to normCategory,
                "title" to com.example.util.AppErrorReporter.sanitizeSensitiveText(report.title).ifBlank { "Anomalie" }.take(240),
                "details" to com.example.util.AppErrorReporter.sanitizeSensitiveText(report.details).take(7500),
                "docId" to report.docId.trim().take(150),
                "docTitle" to com.example.util.AppErrorReporter.sanitizeSensitiveText(report.docTitle).take(280),
                "screen" to com.example.util.AppErrorReporter.sanitizeSensitiveText(report.screen).take(110),
                "appVersion" to safeAppVer,
                "deviceBrand" to safeBrand,
                "deviceModel" to safeDevice,
                "androidVersion" to safeAndroid,
                "userId" to safeUserId,
                "userName" to safeUserName,
                "userGrade" to safeGrade,
                "status" to "OPEN",
                "occurrences" to finalOccurrences,
                "createdAt" to existingCreatedAt.coerceAtLeast(0L),
                "updatedAt" to now
            )

            if (cfg != null) {
                val (projectId, apiKey, dbId) = cfg
                val encodedId = URLEncoder.encode(cleanId, "UTF-8")
                val patchEndpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_APP_ERRORS/$encodedId?key=$apiKey"
                val fieldsObj = JSONObject().apply {
                    payload.forEach { (k, v) -> put(k, toFirestoreRestValue(v)) }
                }
                val resp = executeRestRequest("PATCH", patchEndpoint, JSONObject().put("fields", fieldsObj).toString())
                if (resp != null && resp.code in 200..299) {
                    return@withContext true
                }
            }

            val db = firestore ?: return@withContext false
            withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_APP_ERRORS)
                    .document(cleanId)
                    .set(payload, SetOptions.merge())
                    .await()
                true
            } == true
        } catch (t: Throwable) {
            Log.d(TAG, "reportAppError skipped: ${t.message}")
            false
        }
    }

    suspend fun fetchAppErrors(limit: Int = 120): List<com.example.util.AppErrorReport> = withContext(Dispatchers.IO) {
        // Primary: Cloudflare D1
        com.example.data.remote.CloudflareD1AuthClient.fetchAppErrors(limit)
            ?.let { return@withContext it }

        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            try {
                val (projectId, apiKey, dbId) = cfg
                val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents:runQuery?key=$apiKey"
                val queryJson = JSONObject().put(
                    "structuredQuery",
                    JSONObject().apply {
                        put("from", JSONArray().put(JSONObject().put("collectionId", COLLECTION_APP_ERRORS)))
                        put("orderBy", JSONArray().put(
                            JSONObject().apply {
                                put("field", JSONObject().put("fieldPath", "updatedAt"))
                                put("direction", "DESCENDING")
                            }
                        ))
                        put("limit", limit.coerceIn(10, 300))
                    }
                ).toString()
                val resp = executeRestRequest("POST", endpoint, queryJson)
                if (resp != null && resp.code in 200..299 && resp.body.trim().startsWith("[")) {
                    val arr = JSONArray(resp.body)
                    val out = mutableListOf<com.example.util.AppErrorReport>()
                    for (i in 0 until arr.length()) {
                        val docObj = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
                        val fields = docObj.optJSONObject("fields") ?: continue
                        fun str(k: String) = fields.optJSONObject(k)?.optString("stringValue")?.trim().orEmpty()
                        fun intV(k: String, d: Int) = fields.optJSONObject(k)?.optString("integerValue")?.toIntOrNull() ?: d
                        fun longV(k: String, d: Long) = fields.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: d
                        val fallbackId = docObj.optString("name", "").substringAfterLast("/").trim()
                        val id = str("id").ifBlank { fallbackId }
                        if (id.isBlank()) continue
                        val title = str("title").ifBlank { "Anomalie" }
                        out.add(
                            com.example.util.AppErrorReport(
                                id = id,
                                category = str("category").ifBlank { "NETWORK" },
                                title = title,
                                details = str("details"),
                                docId = str("docId"),
                                docTitle = str("docTitle"),
                                screen = str("screen"),
                                appVersion = str("appVersion"),
                                deviceBrand = str("deviceBrand"),
                                deviceModel = str("deviceModel"),
                                androidVersion = str("androidVersion"),
                                userId = str("userId"),
                                userName = str("userName"),
                                userGrade = str("userGrade"),
                                status = str("status").ifBlank { "OPEN" },
                                occurrences = intV("occurrences", 1),
                                createdAt = longV("createdAt", 0L),
                                updatedAt = longV("updatedAt", 0L)
                            )
                        )
                    }
                    return@withContext out.sortedByDescending { it.updatedAt }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "REST fetchAppErrors failed: ${t.message}")
            }
        }

        val db = firestore ?: return@withContext emptyList()
        try {
            val snap = withTimeoutOrNull(8_000L) {
                db.collection(COLLECTION_APP_ERRORS)
                    .orderBy("updatedAt", Query.Direction.DESCENDING)
                    .limit(limit.toLong())
                    .get()
                    .await()
            } ?: return@withContext emptyList()
            snap.documents.mapNotNull { doc ->
                val id = doc.getString("id") ?: doc.id
                val title = doc.getString("title") ?: return@mapNotNull null
                com.example.util.AppErrorReport(
                    id = id,
                    category = doc.getString("category") ?: "NETWORK",
                    title = title,
                    details = doc.getString("details") ?: "",
                    docId = doc.getString("docId") ?: "",
                    docTitle = doc.getString("docTitle") ?: "",
                    screen = doc.getString("screen") ?: "",
                    appVersion = doc.getString("appVersion") ?: "",
                    deviceBrand = doc.getString("deviceBrand") ?: "",
                    deviceModel = doc.getString("deviceModel") ?: "",
                    androidVersion = doc.getString("androidVersion") ?: "",
                    userId = doc.getString("userId") ?: "",
                    userName = doc.getString("userName") ?: "",
                    userGrade = doc.getString("userGrade") ?: "",
                    status = doc.getString("status") ?: "OPEN",
                    occurrences = (doc.get("occurrences") as? Number)?.toInt() ?: 1,
                    createdAt = (doc.get("createdAt") as? Number)?.toLong() ?: 0L,
                    updatedAt = (doc.get("updatedAt") as? Number)?.toLong() ?: 0L
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "fetchAppErrors SDK failed: ${t.message}")
            emptyList()
        }
    }

    suspend fun updateAppErrorStatus(errorId: String, newStatus: String): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(errorId)
        val status = if (newStatus.equals("RESOLVED", ignoreCase = true)) "RESOLVED" else "OPEN"
        val now = System.currentTimeMillis()
        // Primary: Cloudflare D1
        if (com.example.data.remote.CloudflareD1AuthClient.updateAppErrorStatus(cleanId, status)) {
            return@withContext true
        }
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_APP_ERRORS/$encodedId?key=$apiKey&updateMask.fieldPaths=status&updateMask.fieldPaths=updatedAt"
            val fieldsObj = JSONObject()
                .put("status", toFirestoreRestValue(status))
                .put("updatedAt", toFirestoreRestValue(now))
            val resp = executeRestRequest("PATCH", endpoint, JSONObject().put("fields", fieldsObj).toString())
            if (resp != null && resp.code in 200..299) {
                return@withContext true
            }
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_APP_ERRORS)
                    .document(cleanId)
                    .set(mapOf("status" to status, "updatedAt" to now), SetOptions.merge())
                    .await()
                true
            } == true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun deleteAppError(errorId: String): Boolean = withContext(Dispatchers.IO) {
        val cleanId = sanitizeFirestoreId(errorId)
        // Primary: Cloudflare D1
        if (com.example.data.remote.CloudflareD1AuthClient.deleteAppError(cleanId)) {
            return@withContext true
        }
        val cfg = resolveFirestoreRestConfig()
        if (cfg != null) {
            val (projectId, apiKey, dbId) = cfg
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            val endpoint = "https://firestore.googleapis.com/v1/projects/$projectId/databases/$dbId/documents/$COLLECTION_APP_ERRORS/$encodedId?key=$apiKey"
            val resp = executeRestRequest("DELETE", endpoint)
            if (resp != null && (resp.code in 200..299 || resp.code == 404)) {
                return@withContext true
            }
        }
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(6_000L) {
                db.collection(COLLECTION_APP_ERRORS).document(cleanId).delete().await()
                true
            } == true
        } catch (_: Throwable) {
            false
        }
    }
}
