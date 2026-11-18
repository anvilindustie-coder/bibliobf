package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import com.example.util.CloudReadingProgressRecord
import com.example.util.CloudUserStatsSnapshot
import com.example.util.UserStatsCloudPersistence
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class FirebaseService(private val context: Context) {

    init {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
        } catch (e: Throwable) {
            Log.w("FirebaseService", "FirebaseApp init caught: ${e.message}")
        }
    }

    private val auth: FirebaseAuth? by lazy {
        try {
            FirebaseAuth.getInstance()
        } catch (e: Throwable) {
            Log.w("FirebaseService", "Firebase Auth not available: ${e.message}")
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            val dbId = try {
                context.applicationContext.getString(R.string.firestore_database_id).trim()
            } catch (_: Throwable) {
                ""
            }
            if (dbId.isNotBlank()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (e: Throwable) {
            try {
                FirebaseFirestore.getInstance()
            } catch (fallbackErr: Throwable) {
                Log.w("FirebaseService", "Firestore not available: ${fallbackErr.message}")
                null
            }
        }
    }

    val isFirebaseAvailable: Boolean
        get() = auth != null && firestore != null

    val currentFirebaseUser: FirebaseUser?
        get() = auth?.currentUser

    // -------------------------------------------------------------
    // AUTHENTICATION
    // -------------------------------------------------------------

    suspend fun signInWithEmail(email: String, pass: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext Result.failure(Exception("Firebase Auth non disponible."))
        try {
            val authResult = withTimeoutOrNull(8000L) {
                firebaseAuth.signInWithEmailAndPassword(email.trim(), pass).await()
            }
            if (authResult != null) {
                Result.success(authResult.user)
            } else {
                Result.failure(Exception("Délai d'attente Firebase dépassé."))
            }
        } catch (e: Throwable) {
            Log.w("FirebaseService", "Firebase signIn caught: ${e.message}")
            Result.failure(Exception(e.message ?: "Erreur Firebase Auth"))
        }
    }

    suspend fun signUpWithEmail(email: String, pass: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        val firebaseAuth = auth ?: return@withContext Result.failure(Exception("Firebase Auth non disponible."))
        try {
            val authResult = withTimeoutOrNull(8000L) {
                firebaseAuth.createUserWithEmailAndPassword(email.trim(), pass).await()
            }
            if (authResult != null) {
                Result.success(authResult.user)
            } else {
                Result.failure(Exception("Délai d'attente Firebase dépassé."))
            }
        } catch (e: Throwable) {
            Log.w("FirebaseService", "Firebase signUp caught: ${e.message}")
            Result.failure(Exception(e.message ?: "Erreur Firebase Auth"))
        }
    }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error on signOut", e)
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE CLOUD DOCUMENTS & CORRECTIONS SYNC
    // -------------------------------------------------------------

    suspend fun syncDocumentToFirestore(document: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext false
        try {
            val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(document.contentKeywords)
            val finalCorrections = document.correctionsJson ?: embeddedCorr
            val finalImages = document.imageUrisJson ?: embeddedImgs

            val docData = hashMapOf<String, Any?>(
                "id" to document.id,
                "title" to document.title,
                "authorName" to document.authorName,
                "authorId" to document.authorId,
                "gradeLevel" to document.gradeLevel,
                "subject" to document.subject,
                "docType" to document.docType,
                "category" to document.category,
                "year" to document.year,
                "sessionTour" to document.sessionTour,
                "description" to document.description,
                "pageCount" to document.pageCount,
                "durationOrCoeff" to document.durationOrCoeff,
                "fileSizeFormatted" to document.fileSizeFormatted,
                "downloadCount" to document.downloadCount,
                "readCount" to document.readCount,
                "rating" to document.rating,
                "isVerifiedByAdmin" to document.isVerifiedByAdmin,
                "isHidden" to document.isHidden,
                "publicationDateMillis" to document.publicationDateMillis,
                "contentKeywords" to cleanKeywords,
                "pdfSamplePagesJson" to document.pdfSamplePagesJson,
                "pdfUrl" to document.pdfUrl,
                "coverUrl" to document.coverUrl,
                "imageUrisJson" to finalImages,
                "correctionsJson" to finalCorrections,
                "updatedAt" to System.currentTimeMillis()
            )
            withTimeoutOrNull(8000L) {
                db.collection("bibliobf_documents")
                    .document(document.id)
                    .set(docData, SetOptions.merge())
                    .await()
            }
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error syncing document to Firestore", e)
            false
        }
    }

    suspend fun deleteDocumentFromFirestore(docId: String): Boolean = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext false
        try {
            withTimeoutOrNull(6000L) {
                db.collection("bibliobf_documents").document(docId).delete().await()
            }
            true
        } catch (e: Exception) {
            Log.w("FirebaseService", "Error deleting document from Firestore: ${e.message}")
            false
        }
    }

    suspend fun fetchCloudDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext emptyList()
        try {
            val snapshot = withTimeoutOrNull(8000L) {
                db.collection("bibliobf_documents").get().await()
            }
            snapshot?.documents?.mapNotNull { doc ->
                val isHidden = doc.getBoolean("isHidden") ?: false
                if (isHidden) return@mapNotNull null

                val id = doc.getString("id") ?: doc.id
                val title = doc.getString("title") ?: return@mapNotNull null
                val author = doc.getString("authorName") ?: "Éducation Nationale BF"
                val authorId = doc.getString("authorId") ?: "cloud_admin"
                val grade = doc.getString("gradeLevel") ?: "3e"
                val subject = doc.getString("subject") ?: "Mathématiques"
                val docType = doc.getString("docType") ?: "Sujet"
                val category = doc.getString("category") ?: "Général"
                val year = doc.getLong("year")?.toInt() ?: 2025
                val sessionTour = doc.getString("sessionTour") ?: "1er Tour"
                val desc = doc.getString("description") ?: ""
                val pages = doc.getLong("pageCount")?.toInt() ?: 4
                val durationOrCoeff = doc.getString("durationOrCoeff") ?: "Durée: 2h00 • Coeff: 3"
                val fileSize = doc.getString("fileSizeFormatted") ?: "1.5 Mo"
                val downloads = doc.getLong("downloadCount")?.toInt() ?: 0
                val reads = doc.getLong("readCount")?.toInt() ?: 0
                val rating = doc.getDouble("rating")?.toFloat() ?: 0.0f
                val isVerified = doc.getBoolean("isVerifiedByAdmin") ?: true
                val pubDate = doc.getLong("publicationDateMillis") ?: System.currentTimeMillis()
                val rawKeywords = doc.getString("contentKeywords") ?: ""
                val (cleanKeywords, embeddedCorr, embeddedImgs) = CorrectionJsonHelper.extractAllFromKeywords(rawKeywords)
                val pdfSampleJson = doc.getString("pdfSamplePagesJson") ?: ""
                val pdfUrl = doc.getString("pdfUrl")?.takeIf { it.isNotBlank() && it != "null" }
                val coverUrl = doc.getString("coverUrl")?.takeIf { it.isNotBlank() && it != "null" }
                val imageUrisJson = doc.getString("imageUrisJson")?.takeIf { it.isNotBlank() && it != "null" } ?: embeddedImgs
                val correctionsJson = doc.getString("correctionsJson")?.takeIf { it.isNotBlank() && it != "null" } ?: embeddedCorr

                DocumentEntity(
                    id = id,
                    title = title,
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
                )
            } ?: emptyList()
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error fetching Firestore documents", e)
            emptyList()
        }
    }

    // -------------------------------------------------------------
    // FIRESTORE USER ACCOUNT + XP + CORIS + PROGRESS + FAVORITES SYNC
    // -------------------------------------------------------------

    suspend fun syncUserToFirestore(
        user: UserEntity,
        explicitStats: CloudUserStatsSnapshot? = null,
        explicitFavorites: List<String>? = null,
        explicitProgress: List<CloudReadingProgressRecord>? = null,
        explicitDailyActivity: Map<String, Int>? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext false
        try {
            val photo = user.profilePhotoUri
            val avatarPayload = if (!photo.isNullOrBlank()) {
                if (photo.startsWith("data:") || photo.startsWith("http")) photo
                else {
                    try {
                        val f = java.io.File(photo)
                        if (f.exists() && f.length() > 0) {
                            "data:image/jpeg;base64," + android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                        } else null
                    } catch (_: Exception) { null }
                }
            } else null

            val stats = explicitStats ?: UserStatsCloudPersistence.getSnapshot(context, user.id)
            val favs = explicitFavorites ?: UserStatsCloudPersistence.getFavoriteDocIds(context, user.id)
            val progressList = explicitProgress ?: UserStatsCloudPersistence.getReadingProgressList(context, user.id)
            val dailyMap = explicitDailyActivity ?: UserStatsCloudPersistence.getDailyActivityMap(context, user.id)

            val userData = hashMapOf<String, Any?>(
                "id" to user.id,
                "email" to user.email.trim().lowercase(),
                "fullName" to user.fullName,
                "fullNameLower" to user.fullName.trim().lowercase(),
                "password" to user.password,
                "gradeLevel" to user.gradeLevel,
                "schoolName" to user.schoolName,
                "city" to user.city,
                "seriesOrOption" to user.seriesOrOption,
                "preferredSubjects" to user.preferredSubjects,
                "readingGoalPagesPerWeek" to user.readingGoalPagesPerWeek,
                "secretQuestion" to user.secretQuestion,
                "secretAnswerHash" to user.secretAnswerHash,
                "role" to user.role,
                "isVerified" to user.isVerified,
                "isProfileCompleted" to user.isProfileCompleted,
                "photoUrl" to (avatarPayload ?: ""),
                "createdAt" to user.createdAt,
                "updatedAt" to System.currentTimeMillis(),
                // Cloud progress & gamification fields
                "totalXp" to stats.totalXp,
                "currentLevel" to stats.currentLevel,
                "activeStreakDays" to stats.activeStreakDays,
                "readingTimeMinutes" to stats.readingTimeMinutes,
                "documentsReadCount" to stats.documentsReadCount,
                "documentsDownloadedCount" to stats.documentsDownloadedCount,
                "documentsPublishedCount" to stats.documentsPublishedCount,
                "pagesReadCount" to stats.pagesReadCount,
                "quizzesCompleted" to stats.quizzesCompleted,
                "flashcardsMastered" to stats.flashcardsMastered,
                "sharesCount" to stats.sharesCount,
                "corisBalance" to stats.corisBalance,
                "favoriteDocIds" to favs,
                "readingProgressJson" to UserStatsCloudPersistence.serializeReadingProgressJson(progressList),
                "dailyActivityMap" to dailyMap
            )
            withTimeoutOrNull(8000L) {
                db.collection("bibliobf_users")
                    .document(user.id)
                    .set(userData, SetOptions.merge())
                    .await()
            }
            true
        } catch (e: Exception) {
            Log.d("FirebaseService", "Firestore sync skipped or permission restricted: ${e.message}")
            false
        }
    }

    suspend fun fetchUserFromFirestore(identifierOrEmail: String): UserEntity? = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext null
        val clean = identifierOrEmail.trim()
        if (clean.isBlank()) return@withContext null
        try {
            val docById = withTimeoutOrNull(6000L) {
                db.collection("bibliobf_users").document(clean).get().await()
            }
            val doc = when {
                docById != null && docById.exists() -> docById
                clean.contains("@") -> {
                    val query = withTimeoutOrNull(6000L) {
                        db.collection("bibliobf_users")
                            .whereEqualTo("email", clean.lowercase())
                            .limit(1)
                            .get()
                            .await()
                    }
                    query?.documents?.firstOrNull()
                }
                else -> {
                    val queryLower = withTimeoutOrNull(6000L) {
                        db.collection("bibliobf_users")
                            .whereEqualTo("fullNameLower", clean.lowercase())
                            .limit(1)
                            .get()
                            .await()
                    }
                    queryLower?.documents?.firstOrNull()
                        ?: withTimeoutOrNull(6000L) {
                            db.collection("bibliobf_users")
                                .whereEqualTo("fullName", clean)
                                .limit(1)
                                .get()
                                .await()
                        }?.documents?.firstOrNull()
                }
            } ?: return@withContext null

            if (!doc.exists()) return@withContext null

            val uid = doc.getString("id") ?: doc.id
            val photo = doc.getString("photoUrl")

            // Restore and merge full stats, favorites, reading progress & daily activity
            val firestoreStats = CloudUserStatsSnapshot(
                totalXp = doc.getLong("totalXp")?.toInt() ?: 0,
                currentLevel = (doc.getLong("currentLevel")?.toInt() ?: 1).coerceAtLeast(1),
                activeStreakDays = doc.getLong("activeStreakDays")?.toInt() ?: 0,
                readingTimeMinutes = doc.getLong("readingTimeMinutes")?.toInt() ?: 0,
                documentsReadCount = doc.getLong("documentsReadCount")?.toInt() ?: 0,
                documentsDownloadedCount = doc.getLong("documentsDownloadedCount")?.toInt() ?: 0,
                documentsPublishedCount = doc.getLong("documentsPublishedCount")?.toInt() ?: 0,
                pagesReadCount = doc.getLong("pagesReadCount")?.toInt() ?: 0,
                quizzesCompleted = doc.getLong("quizzesCompleted")?.toInt() ?: 0,
                flashcardsMastered = doc.getLong("flashcardsMastered")?.toInt() ?: 0,
                sharesCount = doc.getLong("sharesCount")?.toInt() ?: 0,
                corisBalance = (doc.getLong("corisBalance")?.toInt() ?: 10).coerceAtLeast(10)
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

            UserEntity(
                id = uid,
                email = doc.getString("email") ?: "",
                fullName = doc.getString("fullName") ?: "Élève BiblioBF",
                password = doc.getString("password") ?: "",
                gradeLevel = doc.getString("gradeLevel") ?: "3e",
                schoolName = doc.getString("schoolName") ?: "",
                city = doc.getString("city") ?: "Ouagadougou",
                seriesOrOption = doc.getString("seriesOrOption") ?: "Enseignement Général",
                preferredSubjects = doc.getString("preferredSubjects") ?: "",
                readingGoalPagesPerWeek = (doc.getLong("readingGoalPagesPerWeek")?.toInt() ?: 30).coerceAtLeast(10),
                secretQuestion = doc.getString("secretQuestion") ?: "",
                secretAnswerHash = doc.getString("secretAnswerHash") ?: "",
                role = doc.getString("role") ?: "USER",
                isVerified = doc.getBoolean("isVerified") ?: true,
                isProfileCompleted = doc.getBoolean("isProfileCompleted") ?: true,
                profilePhotoUri = if (!photo.isNullOrBlank()) photo else null,
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
            )
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error fetching user from Firestore", e)
            null
        }
    }
}
