package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.data.model.DocumentEntity
import com.example.data.model.UserEntity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class FirebaseService(private val context: Context) {

    init {
        try {
            if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
                com.google.firebase.FirebaseApp.initializeApp(context)
            }
        } catch (e: Throwable) {
            Log.w("FirebaseService", "FirebaseApp init caught: ${e.message}")
        }
    }

    private val auth: FirebaseAuth? by lazy {
        try {
            FirebaseAuth.getInstance()
        } catch (e: Throwable) {
            Log.w("FirebaseService", "Firebase Auth not available or initialized: ${e.message}")
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            FirebaseFirestore.getInstance()
        } catch (e: Throwable) {
            Log.w("FirebaseService", "Firestore not available or initialized: ${e.message}")
            null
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
            val authResult = withTimeoutOrNull(4000L) {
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
            val authResult = withTimeoutOrNull(4000L) {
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
    // FIRESTORE CLOUD STORAGE & SYNC
    // -------------------------------------------------------------

    suspend fun syncDocumentToFirestore(document: DocumentEntity): Boolean = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext false
        try {
            val docData = hashMapOf(
                "id" to document.id,
                "title" to document.title,
                "authorName" to document.authorName,
                "gradeLevel" to document.gradeLevel,
                "subject" to document.subject,
                "docType" to document.docType,
                "category" to document.category,
                "year" to document.year,
                "sessionTour" to document.sessionTour,
                "description" to document.description,
                "pageCount" to document.pageCount,
                "fileSizeFormatted" to document.fileSizeFormatted,
                "downloadCount" to document.downloadCount,
                "readCount" to document.readCount,
                "rating" to document.rating,
                "isVerifiedByAdmin" to document.isVerifiedByAdmin,
                "isHidden" to document.isHidden,
                "publicationDateMillis" to document.publicationDateMillis,
                "pdfSamplePagesJson" to document.pdfSamplePagesJson,
                "correctionsJson" to document.correctionsJson
            )
            db.collection("bibliobf_documents")
                .document(document.id)
                .set(docData, SetOptions.merge())
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error syncing document to Firestore", e)
            false
        }
    }

    suspend fun fetchCloudDocuments(): List<DocumentEntity> = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext emptyList()
        try {
            val snapshot = withTimeoutOrNull(3000L) { db.collection("bibliobf_documents").get().await() }
            snapshot?.documents?.mapNotNull { doc ->
                val id = doc.getString("id") ?: doc.id
                val title = doc.getString("title") ?: return@mapNotNull null
                val author = doc.getString("authorName") ?: "Éducation Nationale BF"
                val grade = doc.getString("gradeLevel") ?: "3e"
                val subject = doc.getString("subject") ?: "Mathématiques"
                val docType = doc.getString("docType") ?: "Sujet"
                val category = doc.getString("category") ?: "BEPC"
                val year = doc.getLong("year")?.toInt() ?: 2025
                val sessionTour = doc.getString("sessionTour") ?: "1er Tour"
                val desc = doc.getString("description") ?: ""
                val pages = doc.getLong("pageCount")?.toInt() ?: 4
                val fileSize = doc.getString("fileSizeFormatted") ?: "1.5 Mo"
                val downloads = doc.getLong("downloadCount")?.toInt() ?: 0
                val reads = doc.getLong("readCount")?.toInt() ?: 0
                val rating = doc.getDouble("rating")?.toFloat() ?: 0.0f
                val isVerified = doc.getBoolean("isVerifiedByAdmin") ?: true
                val isHidden = doc.getBoolean("isHidden") ?: false
                val pubDate = doc.getLong("publicationDateMillis") ?: System.currentTimeMillis()
                val pdfSampleJson = doc.getString("pdfSamplePagesJson") ?: ""
                val correctionsJson = doc.getString("correctionsJson")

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
                    authorId = "cloud_admin",
                    downloadCount = downloads,
                    readCount = reads,
                    rating = rating,
                    pageCount = pages,
                    fileSizeFormatted = fileSize,
                    isVerifiedByAdmin = isVerified,
                    isHidden = isHidden,
                    publicationDateMillis = pubDate,
                    pdfSamplePagesJson = pdfSampleJson,
                    correctionsJson = correctionsJson
                )
            } ?: emptyList()
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error fetching Firestore documents", e)
            emptyList()
        }
    }

    suspend fun syncUserToFirestore(user: UserEntity): Boolean = withContext(Dispatchers.IO) {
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

            val userData = hashMapOf(
                "id" to user.id,
                "email" to user.email,
                "fullName" to user.fullName,
                "gradeLevel" to user.gradeLevel,
                "schoolName" to user.schoolName,
                "city" to user.city,
                "seriesOrOption" to user.seriesOrOption,
                "preferredSubjects" to user.preferredSubjects,
                "role" to user.role,
                "isVerified" to user.isVerified,
                "isProfileCompleted" to user.isProfileCompleted,
                "photoUrl" to (avatarPayload ?: ""),
                "createdAt" to user.createdAt
            )
            db.collection("bibliobf_users")
                .document(user.id)
                .set(userData, SetOptions.merge())
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error syncing user to Firestore", e)
            false
        }
    }

    suspend fun fetchUserFromFirestore(emailOrId: String): UserEntity? = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext null
        try {
            // Check direct document ID or query by email
            val docById = withTimeoutOrNull(3000L) { db.collection("bibliobf_users").document(emailOrId).get().await() }
            val doc = if (docById != null && docById.exists()) {
                docById
            } else {
                val query = withTimeoutOrNull(3000L) { db.collection("bibliobf_users").whereEqualTo("email", emailOrId.trim().lowercase()).get().await() }
                query?.documents?.firstOrNull()
            }

            if (doc != null && doc.exists()) {
                val photo = doc.getString("photoUrl")
                UserEntity(
                    id = doc.getString("id") ?: doc.id,
                    email = doc.getString("email") ?: emailOrId,
                    fullName = doc.getString("fullName") ?: "Élève BiblioBF",
                    gradeLevel = doc.getString("gradeLevel") ?: "3e",
                    schoolName = doc.getString("schoolName") ?: "",
                    city = doc.getString("city") ?: "Ouagadougou",
                    seriesOrOption = doc.getString("seriesOrOption") ?: "Enseignement Général",
                    preferredSubjects = doc.getString("preferredSubjects") ?: "",
                    role = doc.getString("role") ?: "USER",
                    isVerified = doc.getBoolean("isVerified") ?: true,
                    isProfileCompleted = doc.getBoolean("isProfileCompleted") ?: true,
                    profilePhotoUri = if (!photo.isNullOrBlank()) photo else null,
                    createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error fetching user from Firestore", e)
            null
        }
    }
}
