package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.local.*
import com.example.data.model.*
import com.example.data.supabase.SupabaseService
import com.example.util.NotificationManagerHelper
import com.example.util.PdfStorageManager
import com.example.util.PdfThumbnailHelper
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BibliobfRepository(
    private val documentDao: DocumentDao,
    private val readingDao: ReadingDao,
    private val interactionDao: InteractionDao,
    private val badgeDao: BadgeDao,
    private val notificationDao: NotificationDao,
    private val userDao: UserDao,
    private val chatMessageDao: ChatMessageDao,
    private val userSettingsDao: UserSettingsDao? = null,
    private val sentNotificationLogDao: SentNotificationLogDao? = null,
    private val supabaseService: SupabaseService? = null,
    private val subjectDao: SubjectDao? = null,
    private val documentRequestDao: DocumentRequestDao? = null,
    private val documentCommentDao: DocumentCommentDao? = null
) {
    companion object {
        private const val TAG = "BibliobfRepository"
    }

    init {
        CoroutineScope(Dispatchers.IO).launch {
            seedDefaultSubjects()
        }
    }

    // -------------------------------------------------------------
    // SUBJECTS & CURRICULUM MANAGEMENT
    // -------------------------------------------------------------
    fun getAllSubjects(): Flow<List<SubjectEntity>> {
        return subjectDao?.getAllSubjects() ?: flowOf(emptyList())
    }

    suspend fun getAllSubjectsDirect(): List<SubjectEntity> = withContext(Dispatchers.IO) {
        subjectDao?.getAllSubjectsDirect() ?: emptyList()
    }

    suspend fun insertSubject(subject: SubjectEntity) = withContext(Dispatchers.IO) {
        subjectDao?.insertSubject(subject)
    }

    suspend fun deleteSubject(subjectId: String) = withContext(Dispatchers.IO) {
        subjectDao?.deleteSubjectById(subjectId)
    }

    suspend fun seedDefaultSubjects() = withContext(Dispatchers.IO) {
        try {
            if (subjectDao == null) return@withContext
            val count = subjectDao.getSubjectCount()
            if (count == 0) {
                val defaults = mutableListOf<SubjectEntity>()
                // General subjects
                EducationTaxonomy.SUBJECTS.forEach { name ->
                    val isTech = EducationTaxonomy.TECHNICAL_SUBJECTS.contains(name)
                    val id = "sub_" + name.lowercase().replace(Regex("[^a-z0-9]"), "_").take(30)
                    defaults.add(
                        SubjectEntity(
                            id = id,
                            name = name,
                            code = name.take(4).uppercase(),
                            isTechnical = isTech,
                            targetGrades = if (isTech) "Filières Techniques (F1, F2, F3, F4, G1, G2, BEP, CAP)" else "Toutes les classes",
                            iconName = if (isTech) "Engineering" else "School",
                            colorHex = if (isTech) "#F59E0B" else "#3B82F6",
                            description = if (isTech) "Matière technique spécialisée pour lycées et collèges professionnels BF." else "Matière officielle du programme scolaire burkinabè.",
                            isDefault = true
                        )
                    )
                }
                subjectDao.insertSubjectsIgnore(defaults)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erreur initialisation matières : ${e.message}")
        }
    }

    // -------------------------------------------------------------
    // USER SETTINGS & NOTIFICATIONS PREFERENCES
    // -------------------------------------------------------------
    fun getUserSettings(userId: String): Flow<UserSettingsEntity?> {
        return userSettingsDao?.getUserSettings(userId) ?: flowOf(null)
    }

    suspend fun getUserSettingsDirect(userId: String): UserSettingsEntity? {
        return userSettingsDao?.getUserSettingsDirect(userId)
    }

    suspend fun saveUserSettings(settings: UserSettingsEntity) = withContext(Dispatchers.IO) {
        userSettingsDao?.saveUserSettings(settings)
    }

    suspend fun setNotificationsEnabled(userId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        userSettingsDao?.setNotificationsEnabled(userId, enabled)
    }

    suspend fun setTextSize(userId: String, size: String) = withContext(Dispatchers.IO) {
        userSettingsDao?.setTextSize(userId, size)
    }

    suspend fun setHighContrast(userId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        userSettingsDao?.setHighContrast(userId, enabled)
    }

    suspend fun setReduceAnimations(userId: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        userSettingsDao?.setReduceAnimations(userId, enabled)
    }

    suspend fun setThemeMode(userId: String, mode: String) = withContext(Dispatchers.IO) {
        userSettingsDao?.setThemeMode(userId, mode)
    }

    suspend fun setLanguage(userId: String, language: String) = withContext(Dispatchers.IO) {
        userSettingsDao?.setLanguage(userId, language)
    }

    fun getNotificationLogs(userId: String): Flow<List<SentNotificationLogEntity>> {
        return sentNotificationLogDao?.getRecentLogs(userId) ?: flowOf(emptyList())
    }

    // -------------------------------------------------------------
    // STORAGE & CACHE MANAGEMENT
    // -------------------------------------------------------------
    suspend fun calculateCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        var totalSize = 0L
        try {
            val cacheDir = context.cacheDir
            if (cacheDir != null && cacheDir.exists()) {
                totalSize += getFolderSize(cacheDir)
            }
            val thumbsDir = File(context.filesDir, "pdf_thumbnails")
            if (thumbsDir.exists()) {
                totalSize += getFolderSize(thumbsDir)
            }
            val coversDir = File(context.filesDir, "covers")
            if (coversDir.exists()) {
                totalSize += getFolderSize(coversDir)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erreur calcul taille cache : ${e.message}")
        }
        totalSize
    }

    suspend fun calculateDownloadedDocsSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        var totalSize = 0L
        try {
            val pdfsDir = File(context.filesDir, "downloaded_pdfs")
            if (pdfsDir.exists()) {
                totalSize += getFolderSize(pdfsDir)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Erreur calcul taille documents : ${e.message}")
        }
        totalSize
    }

    suspend fun clearCache(context: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            val cacheDir = context.cacheDir
            if (cacheDir != null && cacheDir.exists()) {
                cacheDir.deleteRecursively()
                cacheDir.mkdirs()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Erreur vidage cache : ${e.message}")
            false
        }
    }

    private fun getFolderSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var size = 0L
        file.listFiles()?.forEach { child ->
            size += getFolderSize(child)
        }
        return size
    }

    private val _networkErrorState = MutableStateFlow<String?>(null)
    val networkErrorState: StateFlow<String?> = _networkErrorState.asStateFlow()

    fun clearNetworkError() {
        _networkErrorState.value = null
    }

    // -------------------------------------------------------------
    // DOCUMENTS & RECOMMENDATIONS
    // -------------------------------------------------------------
    fun getAllVisibleDocuments(): Flow<List<DocumentEntity>> = documentDao.getAllVisibleDocuments()

    fun getRecommendedDocuments(gradeLevel: String, limit: Int = 10): Flow<List<DocumentEntity>> {
        return documentDao.getRecommendedForGrade(gradeLevel, limit)
    }

    fun getDocumentsForUserInterests(
        gradeLevel: String,
        preferredSubjects: String,
        limit: Int = 8
    ): Flow<List<DocumentEntity>> {
        return getAllVisibleDocuments().map { allDocs ->
            val subjectsList = preferredSubjects.split(",", ";", "/").map { it.trim().lowercase() }.filter { it.isNotBlank() }
            val gradeFiltered = allDocs.filter { 
                it.gradeLevel.equals(gradeLevel, ignoreCase = true) || 
                it.gradeLevel.contains(gradeLevel.take(2), ignoreCase = true) ||
                (gradeLevel.startsWith("T") && it.gradeLevel.startsWith("T"))
            }
            
            if (subjectsList.isEmpty()) {
                gradeFiltered.take(limit)
            } else {
                val matched = gradeFiltered.filter { doc ->
                    subjectsList.any { sub -> doc.subject.lowercase().contains(sub) || doc.title.lowercase().contains(sub) }
                }
                if (matched.isNotEmpty()) {
                    matched.take(limit)
                } else {
                    gradeFiltered.take(limit)
                }
            }
        }
    }

    fun getRecentDocuments(limit: Int = 10): Flow<List<DocumentEntity>> {
        return documentDao.getRecentDocuments(limit)
    }

    fun getDocumentById(docId: String): Flow<DocumentEntity?> = documentDao.getDocumentById(docId)

    suspend fun getDocumentByIdDirect(docId: String): DocumentEntity? = documentDao.getDocumentByIdDirect(docId)

    fun getDocumentsByAuthor(authorId: String): Flow<List<DocumentEntity>> = documentDao.getDocumentsByAuthor(authorId)

    fun getDocumentsByAuthorOrName(authorId: String, authorName: String): Flow<List<DocumentEntity>> = 
        documentDao.getDocumentsByAuthorOrName(authorId, authorName)

    suspend fun syncFromCloud(): Int = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Triggering cloud synchronization from Supabase...")
            // Always purge legacy seed/mock/test documents from Room local DB
            documentDao.deleteTestAndJunkDocuments()
            com.example.data.seed.DatabaseSeeder.purgeSeededNovels(documentDao)

            val cloudDocs = supabaseService?.fetchAndClassifyCloudDocuments() ?: emptyList()
            val downloads = interactionDao.getAllDownloadsDirect()
            val downloadedIds = downloads.map { it.docId }.toSet()
            val cloudIds = cloudDocs.map { it.id }.toSet()

            // Reconcile: remove local documents that are no longer in cloud AND not downloaded by user
            val localDocIds = documentDao.getAllDocumentIds()
            for (localId in localDocIds) {
                if (localId !in cloudIds && localId !in downloadedIds) {
                    documentDao.deleteDocumentById(localId)
                }
            }

            if (cloudDocs.isNotEmpty()) {
                val mergedDocs = cloudDocs.map { cloudDoc ->
                    val localDoc = documentDao.getDocumentByIdDirect(cloudDoc.id)
                    val localDownloadsCount = interactionDao.getDownloadsCountForDocDirect(cloudDoc.id)
                    val localRatingAvg = interactionDao.getAverageRating(cloudDoc.id)
                    val finalDownloadCount = maxOf(
                        cloudDoc.downloadCount,
                        localDownloadsCount
                    )
                    val finalRating = if (localRatingAvg != null && localRatingAvg > 0.0) {
                        (Math.round(localRatingAvg * 10.0) / 10.0).toFloat()
                    } else {
                        cloudDoc.rating
                    }
                    cloudDoc.copy(
                        downloadCount = finalDownloadCount,
                        rating = finalRating
                    )
                }
                documentDao.insertDocuments(mergedDocs)
                Log.d(TAG, "Successfully upserted ${mergedDocs.size} documents from Supabase to Room cache.")
            }
            _networkErrorState.value = null
            cloudDocs.size
        } catch (e: Exception) {
            val err = "Aucune connexion Internet. Mode hors-ligne actif."
            Log.w(TAG, "Cloud sync failed or offline: ${e.message}")
            _networkErrorState.value = err
            0
        }
    }

    suspend fun cleanOrphanedCaches(context: Context) = withContext(Dispatchers.IO) {
        try {
            val validIds = documentDao.getAllDocumentIds().toSet()
            PdfStorageManager.cleanOrphanedCachedPdfs(context, validIds)
        } catch (e: Exception) {
            Log.w(TAG, "Error cleaning orphaned caches: ${e.message}")
        }
    }

    // -------------------------------------------------------------
    // SMART NATURAL LANGUAGE SEARCH & FILTERS
    // -------------------------------------------------------------
    // RECENT SCANNED & EXAM DOCUMENTS (DEVOIRS, COMPOSITIONS, ANNALES)
    // -------------------------------------------------------------
    fun getRecentScannedAndExamDocuments(limit: Int = 20): Flow<List<DocumentEntity>> {
        return documentDao.getRecentScannedAndExamDocuments(limit)
    }

    // -------------------------------------------------------------
    // SEARCH WITH MULTI-CRITERIA (RECENT FIRST & INSTANT AUTO-MATCHING)
    // -------------------------------------------------------------
    fun searchDocuments(
        rawQuery: String,
        selectedGrade: String? = null,
        selectedSubject: String? = null,
        selectedDocType: String? = null,
        selectedCategory: String? = null,
        sortBy: SortOption = SortOption.RECENT
    ): Flow<List<DocumentEntity>> {
        var deducedGrade = selectedGrade
        var deducedSubject = selectedSubject
        var deducedType = selectedDocType
        val cleanQuery = rawQuery.trim().lowercase()

        val isUsefulSearch = cleanQuery.contains("utile") || cleanQuery.contains("utiles")

        if (deducedGrade == null && !isUsefulSearch) {
            when {
                cleanQuery.contains("troisième") || cleanQuery.contains("troisieme") || cleanQuery.contains(" 3e") || cleanQuery.startsWith("3e") -> deducedGrade = "3e"
                cleanQuery.contains("terminale") || cleanQuery.contains(" tle") || cleanQuery.startsWith("tle") -> deducedGrade = "Terminale"
                cleanQuery.contains("première") || cleanQuery.contains("premiere") || cleanQuery.contains(" 1ère") || cleanQuery.contains(" 1ere") -> deducedGrade = "1ère"
                cleanQuery.contains("seconde") || cleanQuery.contains(" 2nde") || cleanQuery.contains(" 2nd") -> deducedGrade = "2nde"
                cleanQuery.contains("quatrième") || cleanQuery.contains("quatrieme") || cleanQuery.contains(" 4e") -> deducedGrade = "4e"
                cleanQuery.contains("cinquième") || cleanQuery.contains("cinquieme") || cleanQuery.contains(" 5e") -> deducedGrade = "5e"
                cleanQuery.contains("sixième") || cleanQuery.contains("sixieme") || cleanQuery.contains(" 6e") -> deducedGrade = "6e"
                cleanQuery.contains("bepc") -> deducedGrade = "3e"
                cleanQuery.contains("bac") -> deducedGrade = "Terminale"
                cleanQuery.contains("cep") || cleanQuery.contains("cm2") -> deducedGrade = "CM2"
            }
        }

        if (deducedSubject == null && !isUsefulSearch) {
            when {
                cleanQuery.contains("math") || cleanQuery.contains("équation") || cleanQuery.contains("equation") || cleanQuery.contains("fraction") || cleanQuery.contains("géométrie") -> deducedSubject = "Mathématiques"
                cleanQuery.contains("français") || cleanQuery.contains("francais") || cleanQuery.contains("rédaction") || cleanQuery.contains("grammaire") -> deducedSubject = "Français"
                cleanQuery.contains("svt") || cleanQuery.contains("biologie") || cleanQuery.contains("reproduction") -> deducedSubject = "SVT (Sciences de la Vie et de la Terre)"
                cleanQuery.contains("physique") || cleanQuery.contains("chimie") || cleanQuery.contains("pc") || cleanQuery.contains("électricité") -> deducedSubject = "Physique-Chimie (PC)"
                cleanQuery.contains("histoire") || cleanQuery.contains("géo") || cleanQuery.contains("geographie") -> deducedSubject = "Histoire-Géographie"
                cleanQuery.contains("philo") || cleanQuery.contains("philosophie") -> deducedSubject = "Philosophie"
                cleanQuery.contains("anglais") || cleanQuery.contains("english") -> deducedSubject = "Anglais"
            }
        }

        if (deducedType == null) {
            when {
                cleanQuery.contains("corrigé") || cleanQuery.contains("corrige") || cleanQuery.contains("solution") -> deducedType = "Corrigé"
                cleanQuery.contains("sujet") || cleanQuery.contains("épreuve") || cleanQuery.contains("epreuve") -> deducedType = "Sujet"
                cleanQuery.contains("cours") || cleanQuery.contains("leçon") || cleanQuery.contains("fiche") -> deducedType = "Cours"
                cleanQuery.contains("exercice") || cleanQuery.contains("exos") -> deducedType = "Exercices"
                cleanQuery.contains("devoir") -> deducedType = "Devoir"
                cleanQuery.contains("composition") || cleanQuery.contains("compo") -> deducedType = "Composition"
                cleanQuery.contains("blanc") -> deducedType = "Examen Blanc"
            }
        }

        val finalSearchToken = if (rawQuery.isBlank()) "" else rawQuery.trim()

        return documentDao.searchDocuments(
            query = finalSearchToken,
            gradeLevel = deducedGrade,
            subject = deducedSubject,
            docType = deducedType,
            category = selectedCategory,
            sortBy = sortBy.name
        )
    }

    // -------------------------------------------------------------
    // READING, PROGRESS & OFFLINE RESUME
    // -------------------------------------------------------------
    fun getReadingProgress(userId: String, docId: String): Flow<ReadingProgressEntity?> {
        return readingDao.getProgressForDocument(userId, docId)
    }

    suspend fun recordReadingSession(userId: String, docId: String, pageNumber: Int, totalPages: Int, durationSeconds: Int = 30) {
        val existing = readingDao.getProgressDirect(userId, docId)
        val newTime = (existing?.readingTimeSeconds ?: 0) + durationSeconds
        val maxPage = maxOf(existing?.lastPageRead ?: 1, pageNumber)
        val isDone = maxPage >= totalPages

        val progress = ReadingProgressEntity(
            id = "${userId}_${docId}",
            userId = userId,
            docId = docId,
            lastPageRead = pageNumber,
            totalPages = totalPages,
            isCompleted = isDone,
            lastReadTimestamp = System.currentTimeMillis(),
            readingTimeSeconds = newTime
        )
        readingDao.saveReadingProgress(progress)
        documentDao.incrementReadCount(docId)

        // Sync reading session to Supabase in background
        supabaseService?.recordReadingSession(
            userId = userId,
            docId = docId,
            pageNumber = pageNumber,
            totalPages = totalPages,
            durationSeconds = durationSeconds
        )

        // Check & update badges for real user achievement
        checkBadgesForUser(userId)
    }

    // -------------------------------------------------------------
    // BOOKMARKS & HIGHLIGHTS
    // -------------------------------------------------------------
    fun getBookmarksForDoc(userId: String, docId: String): Flow<List<BookmarkEntity>> =
        interactionDao.getBookmarksForDoc(userId, docId)

    suspend fun toggleBookmark(userId: String, docId: String, pageNumber: Int, title: String = "Page $pageNumber") {
        val id = "${userId}_${docId}_$pageNumber"
        val existingList = interactionDao.getBookmarksForDoc(userId, docId).first()
        val exists = existingList.any { it.pageNumber == pageNumber }
        if (exists) {
            interactionDao.deleteBookmark(userId, docId, pageNumber)
        } else {
            interactionDao.insertBookmark(
                BookmarkEntity(
                    id = id,
                    userId = userId,
                    docId = docId,
                    pageNumber = pageNumber,
                    title = title,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun getHighlightsForDoc(userId: String, docId: String): Flow<List<HighlightEntity>> =
        interactionDao.getHighlightsForDoc(userId, docId)

    suspend fun addHighlight(userId: String, docId: String, pageNumber: Int, text: String, colorHex: String, note: String = "") {
        interactionDao.insertHighlight(
            HighlightEntity(
                id = "hl_${System.currentTimeMillis()}",
                userId = userId,
                docId = docId,
                pageNumber = pageNumber,
                selectedText = text,
                colorHex = colorHex,
                note = note,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    // -------------------------------------------------------------
    // FAVORITES
    // -------------------------------------------------------------
    fun isFavorite(userId: String, docId: String): Flow<Boolean> = interactionDao.isFavorite(userId, docId)

    fun getUserFavoriteDocIds(userId: String): Flow<List<String>> = interactionDao.getUserFavoriteDocIds(userId)

    suspend fun toggleFavorite(userId: String, docId: String) {
        val isFav = interactionDao.isFavorite(userId, docId).first()
        if (isFav) {
            interactionDao.removeFavorite(userId, docId)
        } else {
            interactionDao.addFavorite(
                FavoriteEntity(
                    id = "${userId}_$docId",
                    userId = userId,
                    docId = docId,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
        syncFavoritesToCloud(userId)
        syncAndRefreshBadges(userId)
    }

    private suspend fun syncFavoritesToCloud(userId: String) = withContext(Dispatchers.IO) {
        try {
            val user = userDao.getUserDirect(userId) ?: return@withContext
            val favs = interactionDao.getUserFavoriteDocIdsDirect(userId)
            val notes = if (user.password.isNotBlank()) "pwd:${user.password}|favs:${favs.joinToString(",")}" else "favs:${favs.joinToString(",")}"
            supabaseService?.syncProfile(user, extraNotes = notes)
        } catch (e: Exception) {
            Log.w(TAG, "Sync favorites to cloud failed: ${e.message}")
        }
    }

    // -------------------------------------------------------------
    // DOWNLOADS (OFFLINE ACCESS)
    // -------------------------------------------------------------
    fun isDownloaded(userId: String, docId: String): Flow<Boolean> = interactionDao.isDownloaded(userId, docId)

    fun getUserDownloads(userId: String): Flow<List<DownloadEntity>> = interactionDao.getUserDownloads(userId)

    fun getAllDownloads(): Flow<List<DownloadEntity>> = interactionDao.getAllDownloads()

    suspend fun downloadDocument(
        context: Context,
        userId: String,
        doc: DocumentEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val pdfResult = PdfStorageManager.downloadPdf(context, doc, onProgress)
                if (pdfResult.isFailure) {
                    return@withContext Result.failure(pdfResult.exceptionOrNull() ?: Exception("Échec du téléchargement"))
                }
                val file = pdfResult.getOrThrow()
                
                // Télécharger / Sauvegarder impérativement la couverture locale conjointe
                try {
                    PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, doc)
                } catch (coverErr: Exception) {
                    Log.w(TAG, "Erreur enregistrement couverture lors du téléchargement: ${coverErr.message}")
                }

                val sizeFormatted = if (file.length() > 1024 * 1024) {
                    String.format(java.util.Locale.US, "%.1f Mo", file.length().toFloat() / (1024 * 1024))
                } else {
                    "${file.length() / 1024} Ko"
                }

                interactionDao.recordDownload(
                    DownloadEntity(
                        id = "${userId}_${doc.id}",
                        userId = userId,
                        docId = doc.id,
                        localFilePath = file.absolutePath,
                        fileSizeFormatted = sizeFormatted,
                        downloadedAt = System.currentTimeMillis()
                    )
                )
                documentDao.incrementDownloadCount(doc.id)
                syncAndRefreshBadges(userId)
                try {
                    val updated = documentDao.getDocumentByIdDirect(doc.id)
                    if (updated != null) {
                        supabaseService?.syncDocument(updated)
                    }
                } catch (_: Exception) {}
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun removeDownload(context: Context, userId: String, docId: String) {
        withContext(Dispatchers.IO) {
            try {
                com.example.data.download.AppDownloadManager.cancelDownload(context, docId)
                val file = PdfStorageManager.getLocalFile(context, docId)
                file?.delete()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            interactionDao.deleteDownload(userId, docId)
        }
    }

    // -------------------------------------------------------------
    // USER & ADMIN PUBLICATION / UPLOAD (LOCAL PERSISTENCE + SUPABASE STORAGE & DB SYNC)
    // -------------------------------------------------------------
    suspend fun publishDocument(
        context: Context? = null,
        userId: String,
        authorName: String,
        title: String,
        description: String,
        gradeLevel: String,
        subject: String,
        docType: String,
        category: String,
        year: Int,
        sampleContent: String = "",
        fileName: String? = null,
        fileBytes: ByteArray? = null
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val randomSuffix = (1000..9999).random()
        val docId = "doc_${System.currentTimeMillis()}_$randomSuffix"
        var realPageCount = 1

        val sizeFormatted = if (fileBytes != null) {
            if (fileBytes.size > 1024 * 1024) {
                String.format(java.util.Locale.US, "%.1f Mo", fileBytes.size.toFloat() / (1024 * 1024))
            } else {
                "${fileBytes.size / 1024} Ko"
            }
        } else "1.5 Mo"

        // 1. Calcul du nombre réel de pages
        if (context != null && fileBytes != null) {
            realPageCount = PdfThumbnailHelper.getExactPageCount(context, fileBytes)
        }

        // 2. Génération et upload de la vignette WebP (Page 1)
        var coverUrl: String? = null
        var remotePdfUrl: String? = null

        if (context != null && fileBytes != null) {
            val thumbBytes = PdfThumbnailHelper.extractFirstPageWebp(context, docId, fileBytes)
            if (thumbBytes != null && thumbBytes.isNotEmpty() && supabaseService != null) {
                val thumbResult = supabaseService.uploadThumbnailImage(docId, thumbBytes)
                if (thumbResult.isSuccess) {
                    coverUrl = thumbResult.getOrNull()
                }
            }

            // 3. Upload du PDF principal vers Supabase Storage
            if (supabaseService != null) {
                try {
                    val uploadResult = supabaseService.uploadDocumentPdf(docId, fileBytes)
                    if (uploadResult.isSuccess) {
                        remotePdfUrl = uploadResult.getOrNull()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Erreur upload PDF: ${e.message}")
                }
            }
        }

        if (remotePdfUrl == null && supabaseService != null) {
            remotePdfUrl = supabaseService.getPublicStorageUrl("documents", "$docId.pdf")
        }
        if (coverUrl == null && supabaseService != null) {
            coverUrl = supabaseService.getPublicStorageUrl("documents", "thumb_$docId.webp")
        }

        // ⚠️ PAS de duplication du PDF dans context.filesDir/downloads/ !
        val doc = DocumentEntity(
            id = docId,
            title = title.trim(),
            description = description.trim(),
            subject = subject,
            gradeLevel = gradeLevel,
            docType = docType,
            category = category,
            year = year,
            sessionTour = "Unique",
            authorName = authorName,
            authorId = userId,
            downloadCount = 0,
            readCount = 0,
            rating = 0.0f,
            pageCount = realPageCount,
            fileSizeFormatted = sizeFormatted,
            isVerifiedByAdmin = true,
            isHidden = false,
            publicationDateMillis = System.currentTimeMillis(),
            contentKeywords = "$title $subject $gradeLevel $category $docType $authorName",
            pdfSamplePagesJson = sampleContent.ifBlank {
                """[{"pageNumber": 1, "sectionHeader": "$subject • $gradeLevel", "title": "$title", "textBody": "$description", "exercises": [], "notesFooter": "Document partagé par $authorName sur BiblioBF"}]"""
            },
            pdfUrl = remotePdfUrl,
            coverUrl = coverUrl
        )

        // Enregistre dans Room SQLite (base de données locale)
        documentDao.insertDocument(doc)

        // Attribue et actualise tous les badges (téléversement, contributions)
        syncAndRefreshBadges(userId)

        // Synchronise avec Supabase DB (table documents)
        try {
            supabaseService?.syncDocument(doc)
        } catch (_: Exception) {}

        doc
    }

    /**
     * Publishes a document composed strictly of images (no PDF generation).
     * The first image is stored as the cover page.
     * All page file paths are saved locally and synced in imageUrisJson for multi-page viewing, zooming, and downloading.
     */
    suspend fun publishScannedImageDocument(
        userId: String,
        authorName: String,
        title: String,
        description: String,
        gradeLevel: String,
        subject: String,
        docType: String,
        category: String,
        year: Int,
        imageFilePaths: List<String>,
        extractedOcrText: String = ""
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val randomSuffix = (1000..9999).random()
        val docId = "doc_scan_${System.currentTimeMillis()}_$randomSuffix"
        val firstPage = imageFilePaths.firstOrNull() ?: ""

        val jsonArray = imageFilePaths.joinToString(prefix = "[\"", separator = "\",\"", postfix = "\"]") {
            it.replace("\"", "\\\"")
        }

        val totalBytes = imageFilePaths.sumOf { path ->
            val f = java.io.File(path)
            if (f.exists()) f.length() else 0L
        }
        val sizeFormatted = if (totalBytes > 1024 * 1024) {
            String.format(java.util.Locale.US, "%.1f Mo", totalBytes.toFloat() / (1024 * 1024))
        } else {
            "${(totalBytes / 1024).coerceAtLeast(1)} Ko"
        }

        val doc = DocumentEntity(
            id = docId,
            title = title.trim().ifBlank { "Sujet scanné - $subject $gradeLevel" },
            description = description.trim().ifBlank { "Document numérisé (${imageFilePaths.size} pages). Contenu extrait automatiquement par OCR." },
            subject = subject,
            gradeLevel = gradeLevel,
            docType = docType,
            category = category,
            year = year,
            sessionTour = "Unique",
            authorName = authorName,
            authorId = userId,
            downloadCount = 0,
            readCount = 0,
            rating = 0.0f,
            pageCount = imageFilePaths.size.coerceAtLeast(1),
            fileSizeFormatted = sizeFormatted,
            isVerifiedByAdmin = true,
            isHidden = false,
            publicationDateMillis = System.currentTimeMillis(),
            contentKeywords = "$title $subject $gradeLevel $category $docType $authorName $extractedOcrText",
            pdfSamplePagesJson = extractedOcrText,
            pdfUrl = null,
            coverUrl = firstPage,
            imageUrisJson = jsonArray
        )

        documentDao.insertDocument(doc)
        syncAndRefreshBadges(userId)

        try {
            supabaseService?.syncDocument(doc)
        } catch (_: Exception) {}

        doc
    }

    // -------------------------------------------------------------
    // REPORT DOCUMENT
    // -------------------------------------------------------------
    suspend fun reportDocument(userId: String, docId: String, docTitle: String, reason: String, details: String) {
        val reporterUser = userDao.getUserDirect(userId)
        val reporterName = reporterUser?.fullName ?: "Utilisateur ($userId)"
        val doc = documentDao.getDocumentByIdDirect(docId)
        val publisherId = doc?.authorId ?: ""
        val publisherName = doc?.authorName ?: "Auteur inconnu"

        val report = ReportEntity(
            id = "rep_${System.currentTimeMillis()}",
            docId = docId,
            docTitle = doc?.title ?: docTitle,
            reporterUserId = userId,
            reporterUserName = reporterName,
            publisherId = publisherId,
            publisherName = publisherName,
            reason = reason,
            details = details,
            timestamp = System.currentTimeMillis(),
            status = "PENDING"
        )
        interactionDao.insertReport(report)
        documentDao.incrementReportCount(docId)
    }

    // -------------------------------------------------------------
    // RATINGS (EVALUATIONS JUSQU'À 5 ÉTOILES)
    // -------------------------------------------------------------
    fun getUserRating(userId: String, docId: String): Flow<Int?> =
        interactionDao.getUserRating(userId, docId)

    suspend fun rateDocument(userId: String, docId: String, stars: Int): Float = withContext(Dispatchers.IO) {
        val clamped = stars.coerceIn(1, 5)
        val ratingEntity = DocumentRatingEntity(
            id = "${userId}_$docId",
            userId = userId,
            docId = docId,
            rating = clamped,
            timestamp = System.currentTimeMillis()
        )
        interactionDao.insertRating(ratingEntity)

        // Calcul de la nouvelle note moyenne du document
        val avg = interactionDao.getAverageRating(docId)
        val newDocRating = if (avg != null && avg > 0.0) {
            (Math.round(avg * 10.0) / 10.0).toFloat()
        } else {
            clamped.toFloat()
        }

        documentDao.updateRating(docId, newDocRating)

        // Sync en arrière-plan avec Supabase si disponible
        try {
            val updatedDoc = documentDao.getDocumentByIdDirect(docId)
            if (updatedDoc != null) {
                supabaseService?.syncDocument(updatedDoc)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sync note cloud ignorée: ${e.message}")
        }

        newDocRating
    }

    fun getUserReadingHistory(userId: String): Flow<List<ReadingProgressEntity>> =
        readingDao.getUserReadingHistory(userId)

    // -------------------------------------------------------------
    // REAL STATS & GAMIFICATION
    // -------------------------------------------------------------
    fun getUserStats(userId: String): Flow<UserStats> {
        val countFlow = combine(
            readingDao.getReadDocumentsCount(userId),
            interactionDao.getDownloadCount(userId),
            documentDao.getDocumentsByAuthor(userId),
            interactionDao.getUserRatingsCount(userId)
        ) { reads, downloads, published, ratings ->
            listOf(reads, downloads, published.size, ratings)
        }

        val usageFlow = combine(
            readingDao.getTotalPagesRead(userId),
            readingDao.getTotalReadingTime(userId),
            interactionDao.getFavoriteCount(userId)
        ) { totalPages, totalTimeSec, favs ->
            Triple(totalPages ?: 0, (totalTimeSec ?: 0) / 60, favs)
        }

        return combine(countFlow, usageFlow) { counts, (pages, timeMinutes, favs) ->
            val reads = counts[0]
            val downloads = counts[1]
            val publishedCount = counts[2]
            val ratingsCount = counts[3]

            val streak = if (reads > 0) maxOf(1, reads) else 0
            val readingDays = if (reads > 0) maxOf(1, reads) else 0

            val motivational = when {
                pages >= 50 -> "Impressionnant ! Tu as déjà lu plus de $pages pages. Ton examen est à portée de main."
                reads >= 3 -> "Tu as lu $reads documents ! Continue ta série de révisions."
                ratingsCount > 0 && downloads > 0 -> "Tu as téléchargé $downloads documents et noté $ratingsCount fiches !"
                downloads > 0 -> "Tu as $downloads documents téléchargés pour réviser hors connexion."
                reads > 0 -> "Bravo pour tes lectures en cours ! Continue ainsi."
                else -> "Bienvenue sur Bibliobf ! Commence ta première lecture aujourd'hui."
            }

            UserStats(
                documentsReadCount = reads,
                documentsDownloadedCount = downloads,
                documentsPublishedCount = publishedCount,
                ratingsGivenCount = ratingsCount,
                pagesReadCount = pages,
                readingTimeMinutes = timeMinutes,
                favoritesCount = favs,
                activeStreakDays = streak,
                readingDaysTotal = readingDays,
                weeklyGoalProgressPages = minOf(pages, 40),
                weeklyGoalTargetPages = 40,
                motivationalMessage = motivational
            )
        }
    }

    fun getAllBadges(): Flow<List<BadgeEntity>> = badgeDao.getAllBadges()

    suspend fun ensureBadgesCatalog() {
        val defaultBadges = listOf(
            // Bienvenue & Profil
            BadgeEntity(id = "badge_welcome", code = "WELCOME_BF", title = "Bienvenue au Faso", description = "Compte élève actif sur BiblioBF", iconName = "verified", isUnlocked = true, unlockedAt = System.currentTimeMillis(), targetThreshold = 1, currentProgress = 1),

            // Lectures
            BadgeEntity(id = "badge_read_1", code = "FIRST_READ", title = "Premier Pas", description = "Consulter et lire votre 1er document", iconName = "auto_stories", targetThreshold = 1),
            BadgeEntity(id = "badge_read_5", code = "READ_5", title = "Lecteur Curieux", description = "Lire 5 fiches ou devoirs différents", iconName = "menu_book", targetThreshold = 5),
            BadgeEntity(id = "badge_read_15", code = "READ_15", title = "Lecteur Assidu", description = "Consulter 15 documents d'études", iconName = "school", targetThreshold = 15),
            BadgeEntity(id = "badge_read_30", code = "READ_30", title = "Savant du Faso", description = "Maîtriser 30 fiches et annales officielles", iconName = "emoji_events", targetThreshold = 30),

            // Téléversements & Partages
            BadgeEntity(id = "badge_upload_1", code = "FIRST_UPLOAD", title = "Premier Partage", description = "Partager 1 sujet ou document avec la communauté", iconName = "cloud_upload", targetThreshold = 1),
            BadgeEntity(id = "badge_upload_3", code = "UPLOAD_3", title = "Contributeur Solidaire", description = "Téléverser 3 documents utiles pour vos camarades", iconName = "share", targetThreshold = 3),
            BadgeEntity(id = "badge_upload_5", code = "UPLOAD_5", title = "Pilier Communautaire", description = "Partager 5 fiches ou corrigés d'excellence", iconName = "volunteer_activism", targetThreshold = 5),

            // Temps passé sur l'application
            BadgeEntity(id = "badge_time_15m", code = "TIME_15M", title = "Échauffement Studieux", description = "Passer au moins 15 minutes à réviser", iconName = "timer", targetThreshold = 15),
            BadgeEntity(id = "badge_time_1h", code = "TIME_1H", title = "Concentration d'Or", description = "Cumuler 1 heure (60 min) d'apprentissage", iconName = "hourglass_bottom", targetThreshold = 60),
            BadgeEntity(id = "badge_time_3h", code = "TIME_3H", title = "Marathonien de l'Étude", description = "Atteindre 3 heures (180 min) de révision", iconName = "psychology", targetThreshold = 180),
            BadgeEntity(id = "badge_time_10h", code = "TIME_10H", title = "Maître du Savoir", description = "Accumuler 10 heures (600 min) d'étude sur l'app", iconName = "military_tech", targetThreshold = 600),

            // Régularité & Séries
            BadgeEntity(id = "badge_streak_3", code = "STREAK_3", title = "Discipline de Fer", description = "Étudier au moins 3 jours différents", iconName = "local_fire_department", targetThreshold = 3),
            BadgeEntity(id = "badge_streak_7", code = "STREAK_7", title = "Flamme Olympique", description = "7 jours d'assiduité scolaire exemplaire", iconName = "whatshot", targetThreshold = 7),

            // Favoris & Téléchargements
            BadgeEntity(id = "badge_fav_1", code = "FIRST_FAV", title = "Coup de Cœur", description = "Ajouter 1 document dans vos favoris", iconName = "favorite", targetThreshold = 1),
            BadgeEntity(id = "badge_dl_1", code = "FIRST_DOWNLOAD", title = "Mode Hors-Ligne", description = "Télécharger 1 document pour réviser sans connexion", iconName = "download", targetThreshold = 1)
        )
        badgeDao.insertBadgesIgnore(defaultBadges)
    }

    suspend fun syncAndRefreshBadges(userId: String) = withContext(Dispatchers.IO) {
        ensureBadgesCatalog()

        val readCount = readingDao.getReadDocumentsCount(userId).first()
        val totalPages = readingDao.getTotalPagesRead(userId).first() ?: 0
        val totalTimeSec = readingDao.getTotalReadingTime(userId).first() ?: 0
        val timeMinutes = (totalTimeSec / 60).coerceAtLeast(0)
        val publishedList = documentDao.getDocumentsByAuthor(userId).first()
        val publishedCount = publishedList.size

        val history = readingDao.getUserReadingHistory(userId).first()
        val activeDaysCount = history.map {
            val cal = Calendar.getInstance().apply { timeInMillis = it.lastReadTimestamp }
            "${cal.get(Calendar.YEAR)}_${cal.get(Calendar.DAY_OF_YEAR)}"
        }.distinct().size.coerceAtLeast(if (readCount > 0) 1 else 0)

        val favCount = try {
            interactionDao.getUserFavoriteDocIdsDirect(userId).size
        } catch (_: Exception) { 0 }

        val downloadCount = try {
            interactionDao.getUserDownloadsCountDirect(userId)
        } catch (_: Exception) { 0 }

        // Compte élève actif (toujours débloqué pour un élève inscrit)
        badgeDao.updateBadgeProgress("WELCOME_BF", 1)

        // Lectures
        badgeDao.updateBadgeProgress("FIRST_READ", readCount)
        badgeDao.updateBadgeProgress("READ_5", readCount)
        badgeDao.updateBadgeProgress("READ_10", readCount)
        badgeDao.updateBadgeProgress("READ_15", readCount)
        badgeDao.updateBadgeProgress("READ_30", readCount)
        badgeDao.updateBadgeProgress("READ_50", readCount)

        // Téléversements & partages
        badgeDao.updateBadgeProgress("FIRST_UPLOAD", publishedCount)
        badgeDao.updateBadgeProgress("UPLOAD_3", publishedCount)
        badgeDao.updateBadgeProgress("UPLOAD_5", publishedCount)

        // Temps passé
        badgeDao.updateBadgeProgress("TIME_15M", timeMinutes)
        badgeDao.updateBadgeProgress("TIME_1H", timeMinutes)
        badgeDao.updateBadgeProgress("TIME_3H", timeMinutes)
        badgeDao.updateBadgeProgress("TIME_10H", timeMinutes)

        // Séries & interactions
        badgeDao.updateBadgeProgress("STREAK_3", activeDaysCount)
        badgeDao.updateBadgeProgress("STREAK_7", activeDaysCount)
        badgeDao.updateBadgeProgress("PAGES_100", totalPages)
        badgeDao.updateBadgeProgress("FIRST_FAV", favCount)
        badgeDao.updateBadgeProgress("FIRST_DOWNLOAD", downloadCount)
    }

    private suspend fun checkBadgesForUser(userId: String) {
        syncAndRefreshBadges(userId)
    }

    /**
     * Enregistre le temps réel passé par l'élève dans l'application (temps d'étude et de révision).
     * Comptabilisé jour par jour pour alimenter les statistiques réelles, le pic hebdomadaire,
     * les badges d'assiduité et la section admin « Élèves & Temps ».
     */
    suspend fun recordAppStudySession(userId: String, elapsedSeconds: Int) = withContext(Dispatchers.IO) {
        if (elapsedSeconds <= 0 || userId.isBlank()) return@withContext
        val dayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val docSessionId = "app_study_session_$dayKey"
        val existing = readingDao.getProgressDirect(userId, docSessionId)
        val now = System.currentTimeMillis()
        if (existing != null) {
            val updated = existing.copy(
                readingTimeSeconds = existing.readingTimeSeconds + elapsedSeconds,
                lastReadTimestamp = now
            )
            readingDao.saveReadingProgress(updated)
        } else {
            val newProgress = com.example.data.model.ReadingProgressEntity(
                id = "study_${userId}_$dayKey",
                userId = userId,
                docId = docSessionId,
                lastPageRead = 1,
                totalPages = 1,
                isCompleted = true,
                lastReadTimestamp = now,
                readingTimeSeconds = elapsedSeconds
            )
            readingDao.saveReadingProgress(newProgress)
        }
        syncAndRefreshBadges(userId)
    }

    fun get7DaysReadingActivity(userId: String): Flow<List<DayActivityStats>> =
        readingDao.getUserReadingHistory(userId).map { history ->
            val cal = Calendar.getInstance()
            val dayFormat = java.text.SimpleDateFormat("EEE", java.util.Locale.FRENCH)
            val dateMonthFormat = java.text.SimpleDateFormat("d MMM", java.util.Locale.FRENCH)
            val keyFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)

            val todayKey = keyFormat.format(cal.time)
            val last7Days = (6 downTo 0).map { daysAgo ->
                val dayCal = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, -daysAgo)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val startOfDay: Long = dayCal.timeInMillis
                val endOfDay: Long = startOfDay + 86400000L - 1L
                val key = keyFormat.format(dayCal.time)
                val rawDayName = dayFormat.format(dayCal.time).replace(".", "").replaceFirstChar { it.uppercase() }
                val dateLabel = dateMonthFormat.format(dayCal.time)

                val entriesForDay = history.filter { it.lastReadTimestamp >= startOfDay && it.lastReadTimestamp <= endOfDay }
                val minutes = (entriesForDay.sumOf { it.readingTimeSeconds.toLong() } / 60L).toInt()
                val docsCount = entriesForDay.size

                DayActivityStats(
                    dayKey = key,
                    dayName = rawDayName,
                    dateLabel = dateLabel,
                    minutesSpent = minutes,
                    docsReadCount = docsCount,
                    isToday = key == todayKey,
                    isPeak = false
                )
            }

            val maxMinutes = last7Days.maxOfOrNull { it.minutesSpent } ?: 0
            val peakDayKey = if (maxMinutes > 0) {
                last7Days.filter { it.minutesSpent == maxMinutes }.lastOrNull()?.dayKey
            } else null

            last7Days.map { day ->
                day.copy(isPeak = day.dayKey == peakDayKey)
            }
        }

    // -------------------------------------------------------------
    // NOTIFICATIONS
    // -------------------------------------------------------------
    fun getNotifications(userId: String): Flow<List<NotificationEntity>> =
        notificationDao.getNotificationsForUser(userId)

    fun getUnreadNotificationsCount(userId: String): Flow<Int> =
        notificationDao.getUnreadCount(userId)

    suspend fun markAllNotificationsAsRead(userId: String) =
        notificationDao.markAllAsRead(userId)

    suspend fun insertNotificationDirect(notification: NotificationEntity) =
        notificationDao.insertNotification(notification)

    // -------------------------------------------------------------
    // ADMIN SPACE & MULTI-USER CLOUD MANAGEMENT
    // -------------------------------------------------------------
    fun getAdminAllDocuments(): Flow<List<DocumentEntity>> = documentDao.getAdminAllDocuments()

    fun getAdminDocumentsToVerify(): Flow<List<DocumentEntity>> = documentDao.getAdminDocumentsToVerify()

    fun getAdminReportedDocuments(): Flow<List<DocumentEntity>> = documentDao.getAdminReportedDocuments()

    fun getAdminReports(): Flow<List<ReportEntity>> = interactionDao.getAllReports()

    fun getAdminOverviewStats(): Flow<AdminOverviewStats> {
        val flow1 = combine(
            userDao.getUserCount(),
            documentDao.getTotalDocumentsCount(),
            interactionDao.getTotalDownloadsCountAllUsers(),
            documentDao.getTotalDownloadsCount(),
            readingDao.getTotalReadCountAllUsers()
        ) { users, docs, downloads, docDownloads, reads ->
            val totalDl = maxOf((docDownloads ?: 0).toLong(), downloads.toLong())
            listOf(users.toLong(), docs.toLong(), totalDl, reads.toLong())
        }

        val flow2 = combine(
            readingDao.getTotalReadingTimeAllUsers(),
            interactionDao.getPendingReportsCount(),
            documentDao.getHiddenDocumentsCount(),
            readingDao.getActiveReadersCount()
        ) { totalTime, reports, hidden, activeReaders ->
            listOf(totalTime, reports.toLong(), hidden.toLong(), activeReaders.toLong())
        }

        return combine(flow1, flow2) { l1, l2 ->
            AdminOverviewStats(
                totalUsers = l1[0].toInt(),
                activeUsers = l2[3].toInt(),
                totalDocuments = l1[1].toInt(),
                totalPublishedByUser = 0,
                totalDownloads = l1[2].toInt(),
                totalReads = l1[3].toInt(),
                totalTimeSpentSeconds = l2[0],
                pendingReportsCount = l2[1].toInt(),
                uncertainClassificationCount = 0,
                hiddenDocumentsCount = l2[2].toInt()
            )
        }
    }

    fun getAdminUsersSummaryList(): Flow<List<AdminUserSummary>> {
        return combine(
            userDao.getAllUsers(),
            readingDao.getAllReadingProgress(),
            interactionDao.getAllDownloads(),
            documentDao.getAdminAllDocuments()
        ) { users, progressList, downloadsList, docsList ->
            val progressByUser = progressList.groupBy { it.userId }
            val downloadsByUser = downloadsList.groupBy { it.userId }
            val uploadsByUser = docsList.groupBy { it.authorId }

            users.map { user ->
                val userProgress = progressByUser[user.id] ?: emptyList()
                val userDownloads = downloadsByUser[user.id] ?: emptyList()
                val userUploads = uploadsByUser[user.id] ?: emptyList()
                val totalTime = userProgress.sumOf { it.readingTimeSeconds }
                val readCount = userProgress.size
                val downloadCount = userDownloads.size
                val uploadCount = userUploads.size
                val lastActive = userProgress.maxOfOrNull { it.lastReadTimestamp } ?: user.createdAt

                AdminUserSummary(
                    user = user,
                    totalReadingTimeSeconds = totalTime,
                    readDocumentsCount = readCount,
                    downloadsCount = downloadCount,
                    uploadsCount = uploadCount,
                    sharesCount = downloadCount,
                    lastActiveTimestamp = lastActive
                )
            }
        }
    }

    suspend fun adminSendTargetedNotification(
        context: Context,
        targetType: String, // "ALL", "GRADE", "USER"
        targetGrade: String?, // e.g. "3e", "Terminale"
        targetUserId: String?, // specific user id
        title: String,
        message: String,
        category: String = "SYSTEM",
        targetDocId: String? = null,
        scheduledFor: Long? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val allUsers = userDao.getAllUsersDirect()
            val recipients: List<UserEntity> = when (targetType.uppercase()) {
                "ALL" -> allUsers
                "GRADE" -> {
                    if (targetGrade.isNullOrBlank() || targetGrade == "Tous") {
                        allUsers
                    } else {
                        allUsers.filter { it.gradeLevel.equals(targetGrade, ignoreCase = true) }
                    }
                }
                "USER" -> {
                    allUsers.filter { it.id == targetUserId }
                }
                else -> allUsers
            }

            if (recipients.isEmpty()) {
                return@withContext Result.failure(Exception("Aucun élève trouvé pour cette cible."))
            }

            val now = System.currentTimeMillis()
            val isScheduledFuture = scheduledFor != null && scheduledFor > now

            val notifEntities = recipients.map { user ->
                NotificationEntity(
                    id = "notif_admin_${System.currentTimeMillis()}_${user.id.takeLast(6)}",
                    userId = user.id,
                    title = title,
                    message = message,
                    timestamp = if (isScheduledFuture) scheduledFor!! else now,
                    type = category,
                    targetDocId = targetDocId,
                    isRead = false
                )
            }

            // If immediate, insert in local DB and trigger notification directly
            if (!isScheduledFuture) {
                notificationDao.insertNotifications(notifEntities)
                try {
                    NotificationManagerHelper.sendSystemNotification(
                        context = context,
                        title = title,
                        message = message,
                        category = category,
                        targetDocId = targetDocId
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Notification system warning: ${e.message}")
                }
            }

            // Sync with Supabase cloud if configured (stores scheduled_for if future)
            try {
                supabaseService?.broadcastNotification(
                    targetType = targetType,
                    targetGrade = targetGrade,
                    targetUserId = targetUserId,
                    title = title,
                    message = message,
                    category = category,
                    targetDocId = targetDocId,
                    scheduledFor = scheduledFor
                )
            } catch (e: Exception) {
                Log.w(TAG, "Supabase broadcast notification sync warning: ${e.message}")
            }

            Result.success(recipients.size)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send admin notification", e)
            Result.failure(e)
        }
    }

    suspend fun syncBroadcastNotifications(context: Context, user: UserEntity): Int = withContext(Dispatchers.IO) {
        try {
            val cloudNotifs = supabaseService?.fetchBroadcastNotifications(user.gradeLevel, user.id) ?: emptyList()
            var newCount = 0
            val now = System.currentTimeMillis()

            for (item in cloudNotifs) {
                val notifId = item.optString("id")
                val scheduledFor = item.optLong("scheduled_for", 0L)

                // Règle de programmation : si le message est programmé pour le futur, on ne l'affiche pas encore !
                if (scheduledFor > 0L && scheduledFor > now) {
                    continue
                }

                if (notifId.isNotBlank()) {
                    val existing = notificationDao.getNotificationById(user.id, notifId)
                    if (existing == null) {
                        val title = item.optString("title", "Nouvelle notification")
                        val message = item.optString("message", "")
                        val category = item.optString("category", "SYSTEM")
                        val targetDocId = item.optString("target_doc_id").takeIf { it.isNotBlank() }
                        val createdAt = item.optLong("created_at", System.currentTimeMillis())

                        val entity = NotificationEntity(
                            id = notifId,
                            userId = user.id,
                            title = title,
                            message = message,
                            timestamp = createdAt,
                            type = category,
                            targetDocId = targetDocId,
                            isRead = false
                        )
                        notificationDao.insertNotification(entity)
                        newCount++

                        val alreadyShownOnDevice = NotificationManagerHelper.hasNotificationBeenShownOnDevice(context, notifId)
                        if (!alreadyShownOnDevice) {
                            NotificationManagerHelper.sendSystemNotification(
                                context = context,
                                uniqueId = notifId,
                                title = title,
                                message = message,
                                category = category,
                                targetDocId = targetDocId
                            )
                        }
                    }
                }
            }
            newCount
        } catch (e: Exception) {
            Log.w(TAG, "Sync broadcast notifications warning: ${e.message}")
            0
        }
    }

    suspend fun adminDeleteDocument(docId: String, context: Context? = null) = withContext(Dispatchers.IO) {
        if (context != null) {
            try {
                PdfStorageManager.deleteCachedPdf(context, docId)
                PdfThumbnailHelper.clearCoverCache(context, docId)
            } catch (e: Exception) {
                Log.e(TAG, "Error cleaning files for doc $docId", e)
            }
        }
        supabaseService?.deleteDocument(docId)
        documentDao.deleteDocumentById(docId)
    }

    suspend fun adminImportSingleDocument(doc: DocumentEntity, pdfBytes: ByteArray? = null, context: Context? = null) = withContext(Dispatchers.IO) {
        if (context != null && pdfBytes != null && pdfBytes.isNotEmpty()) {
            PdfStorageManager.saveLocalPdfBytes(context, doc.id, pdfBytes)
        }
        documentDao.insertDocument(doc)
        supabaseService?.syncDocument(doc)
    }

    suspend fun adminToggleHide(docId: String, hide: Boolean) = withContext(Dispatchers.IO) {
        documentDao.toggleHideDocument(docId, hide)
        val doc = documentDao.getDocumentByIdDirect(docId)
        if (doc != null) {
            supabaseService?.syncDocument(doc.copy(isHidden = hide))
        }
    }

    suspend fun adminUpdateDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        documentDao.updateDocument(doc)
        supabaseService?.syncDocument(doc)
    }

    suspend fun adminVerifyAndReclassify(docId: String, grade: String, subject: String, docType: String, title: String) = withContext(Dispatchers.IO) {
        documentDao.verifyAndReclassifyDocument(docId, grade, subject, docType, title)
        val updated = documentDao.getDocumentByIdDirect(docId)
        if (updated != null) {
            supabaseService?.syncDocument(updated)
        }
    }

    suspend fun adminDismissReport(reportId: String) {
        interactionDao.updateReportStatus(reportId, "DISMISSED")
    }

    suspend fun adminResolveReport(reportId: String, docId: String, deleteDoc: Boolean) = withContext(Dispatchers.IO) {
        interactionDao.updateReportStatus(reportId, "RESOLVED")
        if (deleteDoc) {
            supabaseService?.deleteDocument(docId)
            documentDao.deleteDocumentById(docId)
        }
    }

    suspend fun syncUsersFromCloud(): List<UserEntity> = withContext(Dispatchers.IO) {
        val cloudProfiles: List<UserEntity> = supabaseService?.fetchAllProfiles() ?: emptyList()
        if (cloudProfiles.isNotEmpty()) {
            userDao.insertUsers(cloudProfiles)
        }
        userDao.getAllUsersDirect()
    }

    suspend fun adminDeleteUser(userId: String) = withContext(Dispatchers.IO) {
        userDao.deleteUserById(userId)
        supabaseService?.deleteProfile(userId)
    }

    suspend fun adminUpdateStudent(user: UserEntity) = withContext(Dispatchers.IO) {
        userDao.updateUser(user)
        supabaseService?.syncProfile(user)
    }

    suspend fun checkDuplicate(title: String): DocumentEntity? {
        return documentDao.findDuplicateByTitle(title)
    }

    suspend fun adminMassImport(documents: List<DocumentEntity>) = withContext(Dispatchers.IO) {
        documentDao.insertDocuments(documents)
        for (doc in documents) {
            supabaseService?.syncDocument(doc)
        }
    }

    suspend fun adminMassImportRealPdfItems(
        items: List<AdminBatchPdfItem>,
        context: Context,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        var successCount = 0
        val total = items.size

        for ((index, item) in items.withIndex()) {
            try {
                onProgress(index + 1, total, item.title)

                val randomSuffix = (1000..9999).random()
                val docId = "doc_admin_${System.currentTimeMillis()}_$randomSuffix"
                val fileBytes = item.fileBytes

                // 1. Compute exact page count from real PDF
                val realPages = if (fileBytes.isNotEmpty()) {
                    PdfThumbnailHelper.getExactPageCount(context, fileBytes)
                } else item.pageCount.coerceAtLeast(1)

                // 2. Extract first page WebP thumbnail directly from the PDF file (Page 1)
                var coverUrl: String? = null
                var remotePdfUrl: String? = null

                if (fileBytes.isNotEmpty()) {
                    val thumbBytes = PdfThumbnailHelper.extractFirstPageWebp(context, docId, fileBytes)
                    if (thumbBytes != null && thumbBytes.isNotEmpty() && supabaseService != null) {
                        val thumbResult = supabaseService.uploadThumbnailImage(docId, thumbBytes)
                        if (thumbResult.isSuccess) {
                            coverUrl = thumbResult.getOrNull()
                        }
                    }

                    // 3. Upload raw PDF to Supabase Storage
                    if (supabaseService != null) {
                        try {
                            val uploadResult = supabaseService.uploadDocumentPdf(docId, fileBytes)
                            if (uploadResult.isSuccess) {
                                remotePdfUrl = uploadResult.getOrNull()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Erreur upload PDF batch item: ${e.message}")
                        }
                    }

                    // 4. Save local PDF file to app storage
                    PdfStorageManager.saveLocalPdfBytes(context, docId, fileBytes)
                }

                if (remotePdfUrl == null && supabaseService != null) {
                    remotePdfUrl = supabaseService.getPublicStorageUrl("documents", "$docId.pdf")
                }
                if (coverUrl == null && supabaseService != null) {
                    coverUrl = supabaseService.getPublicStorageUrl("documents", "thumb_$docId.webp")
                }

                val doc = DocumentEntity(
                    id = docId,
                    title = item.title.trim(),
                    description = item.description.ifBlank { "Épreuve officielle certifiée par l'administrateur BiblioBF." },
                    subject = item.subject.trim(),
                    gradeLevel = item.gradeLevel.trim(),
                    docType = item.docType.trim(),
                    category = item.category.trim(),
                    year = item.year,
                    sessionTour = "1er Tour",
                    authorName = "Direction BiblioBF",
                    authorId = "admin_master_sissaogo",
                    downloadCount = 0,
                    readCount = 0,
                    rating = 0.0f,
                    pageCount = realPages,
                    fileSizeFormatted = item.fileSizeFormatted,
                    isVerifiedByAdmin = true,
                    isHidden = false,
                    publicationDateMillis = System.currentTimeMillis(),
                    contentKeywords = "${item.title} ${item.subject} ${item.gradeLevel} ${item.docType} ${item.category}",
                    pdfSamplePagesJson = """[{"pageNumber": 1, "sectionHeader": "${item.subject} • ${item.gradeLevel}", "title": "${item.title}", "textBody": "Document PDF original vérifié.", "exercises": [], "notesFooter": "BiblioBF"}]""",
                    pdfUrl = remotePdfUrl,
                    coverUrl = coverUrl
                )

                documentDao.insertDocument(doc)
                supabaseService?.syncDocument(doc)
                successCount++
            } catch (e: Exception) {
                Log.e(TAG, "Erreur import massif pour ${item.title}: ${e.message}")
            }
        }
        successCount
    }

    // -------------------------------------------------------------
    // AI TUTOR MULTI-SESSION CHAT HISTORY
    // -------------------------------------------------------------
    fun getChatSessions(userId: String): Flow<List<ChatSessionEntity>> =
        chatMessageDao.getSessionsForUser(userId)

    fun getChatMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>> =
        chatMessageDao.getMessagesForSession(sessionId)

    suspend fun getChatMessagesForSessionDirect(sessionId: String): List<ChatMessageEntity> =
        chatMessageDao.getMessagesForSessionDirect(sessionId)

    suspend fun saveChatMessageInSession(
        userId: String,
        sessionId: String,
        text: String,
        isUser: Boolean,
        sessionTitle: String? = null,
        imageUri: String? = null,
        imageBase64: String? = null
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val msg = ChatMessageEntity(
            id = "chat_${now}_${(0..1000).random()}",
            sessionId = sessionId,
            userId = userId,
            text = text,
            isUser = isUser,
            timestamp = now,
            imageUri = imageUri,
            imageBase64 = imageBase64
        )
        chatMessageDao.insertMessage(msg)

        // Update or create the session
        val titleClean = if (!sessionTitle.isNullOrBlank()) {
            sessionTitle.take(60)
        } else {
            text.take(60).replace("\n", " ").trim()
        }

        val session = ChatSessionEntity(
            id = sessionId,
            userId = userId,
            title = titleClean,
            previewText = text.take(120).replace("\n", " ").trim(),
            updatedAt = now,
            messageCount = 1
        )
        chatMessageDao.insertSession(session)
    }

    suspend fun deleteChatSession(sessionId: String) = withContext(Dispatchers.IO) {
        chatMessageDao.deleteMessagesForSession(sessionId)
        chatMessageDao.deleteSession(sessionId)
    }

    suspend fun clearAllChatSessions(userId: String) = withContext(Dispatchers.IO) {
        chatMessageDao.clearSessionsForUser(userId)
        chatMessageDao.clearHistoryForUser(userId)
    }

    fun getChatHistory(userId: String): Flow<List<ChatMessageEntity>> =
        chatMessageDao.getMessagesForUser(userId)

    suspend fun addChatMessage(userId: String, text: String, isUser: Boolean) {
        val msg = ChatMessageEntity(
            id = "chat_${System.currentTimeMillis()}_${(0..1000).random()}",
            sessionId = "default",
            userId = userId,
            text = text,
            isUser = isUser
        )
        chatMessageDao.insertMessage(msg)
    }

    suspend fun clearChatHistory(userId: String) {
        chatMessageDao.clearHistoryForUser(userId)
    }

    // -------------------------------------------------------------
    // STUDENT MISSING DOCUMENT REQUESTS & ADMIN ALERTS
    // -------------------------------------------------------------
    suspend fun requestMissingDocument(
        queryTitle: String,
        studentId: String,
        studentName: String,
        studentGrade: String
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanTitle = queryTitle.trim()
        if (cleanTitle.isBlank()) return@withContext false

        val reqId = "req_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}"
        val request = DocumentRequestEntity(
            id = reqId,
            queryTitle = cleanTitle,
            studentId = studentId,
            studentName = studentName.ifBlank { "Élève ($studentGrade)" },
            studentGrade = studentGrade.ifBlank { "Non renseignée" },
            requestedAt = System.currentTimeMillis(),
            status = "PENDING"
        )
        documentRequestDao?.insertRequest(request)

        // Notify admin exclusively (NOT the student!)
        val notifId = "admin_notif_${System.currentTimeMillis()}_${(100..999).random()}"
        val adminNotification = NotificationEntity(
            id = notifId,
            userId = "admin",
            title = "Nouvelle demande de document",
            message = "${request.studentName} ($studentGrade) a demandé : « $cleanTitle »",
            type = "ADMIN_REQUEST",
            timestamp = System.currentTimeMillis(),
            isRead = false,
            targetDocId = null
        )
        notificationDao.insertNotification(adminNotification)

        // Also notify all users registered with role ADMIN
        val adminUsers = userDao.getAllUsersDirect().filter { it.role.equals("ADMIN", ignoreCase = true) }
        for (adminUser in adminUsers) {
            notificationDao.insertNotification(
                adminNotification.copy(
                    id = "admin_notif_${adminUser.id}_${System.currentTimeMillis()}",
                    userId = adminUser.id
                )
            )
        }

        true
    }

    fun getAllDocumentRequests(): Flow<List<DocumentRequestEntity>> =
        documentRequestDao?.getAllRequests() ?: flowOf(emptyList())

    suspend fun getAllDocumentRequestsDirect(): List<DocumentRequestEntity> = withContext(Dispatchers.IO) {
        documentRequestDao?.getAllRequestsDirect() ?: emptyList()
    }

    fun getPendingDocumentRequests(): Flow<List<DocumentRequestEntity>> =
        documentRequestDao?.getPendingRequests() ?: flowOf(emptyList())

    fun getPendingDocumentRequestsCount(): Flow<Int> =
        documentRequestDao?.getPendingCount() ?: flowOf(0)

    fun getTopRequestedDocuments(limit: Int = 5): Flow<List<TopSearchStat>> =
        documentRequestDao?.getTopRequestedQueries(limit) ?: flowOf(emptyList())

    suspend fun fulfillDocumentRequest(requestId: String, docId: String, docTitle: String) = withContext(Dispatchers.IO) {
        documentRequestDao?.markRequestFulfilled(requestId, docId, docTitle)

        // Find request to notify the student that the document is now available!
        val req = documentRequestDao?.getAllRequestsDirect()?.firstOrNull { it.id == requestId }
        if (req != null) {
            val studentNotif = NotificationEntity(
                id = "doc_avail_${System.currentTimeMillis()}_${(100..999).random()}",
                userId = req.studentId,
                title = "Document disponible !",
                message = "Le document « $docTitle » que vous avez demandé est maintenant disponible dans la bibliothèque.",
                type = "DOCUMENT_AVAILABLE",
                timestamp = System.currentTimeMillis(),
                isRead = false,
                targetDocId = docId
            )
            notificationDao.insertNotification(studentNotif)
        }
    }

    suspend fun getUnnotifiedFulfilledRequestsForStudent(studentId: String): List<DocumentRequestEntity> = withContext(Dispatchers.IO) {
        documentRequestDao?.getUnnotifiedFulfilledRequests(studentId) ?: emptyList()
    }

    suspend fun markRequestNotified(requestId: String) = withContext(Dispatchers.IO) {
        documentRequestDao?.markRequestNotified(requestId)
    }

    suspend fun deleteDocumentRequest(requestId: String) = withContext(Dispatchers.IO) {
        documentRequestDao?.deleteRequestById(requestId)
    }

    // -------------------------------------------------------------
    // DOCUMENT COMMENTS & NOTIFICATIONS
    // -------------------------------------------------------------
    fun getDocumentComments(docId: String): Flow<List<DocumentCommentEntity>> {
        return documentCommentDao?.getCommentsForDocument(docId) ?: flowOf(emptyList())
    }

    suspend fun syncCommentsFromCloud(docId: String) = withContext(Dispatchers.IO) {
        try {
            val remoteComments = supabaseService?.fetchDocumentComments(docId) ?: emptyList()
            if (remoteComments.isNotEmpty()) {
                documentCommentDao?.insertComments(remoteComments)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed syncing comments for doc $docId: ${e.message}")
        }
    }

    suspend fun addDocumentComment(
        docId: String,
        userId: String,
        userName: String,
        userGrade: String,
        text: String,
        parentId: String? = null,
        replyToUserName: String? = null,
        parentCommentAuthorId: String? = null,
        documentTitle: String? = null,
        documentUploaderId: String? = null
    ): DocumentCommentEntity = withContext(Dispatchers.IO) {
        val comment = DocumentCommentEntity(
            id = "cmt_${System.currentTimeMillis()}_${(100..999).random()}",
            docId = docId,
            userId = userId,
            userName = userName,
            userGrade = userGrade,
            text = text.trim(),
            parentId = parentId,
            replyToUserName = replyToUserName,
            createdAtMillis = System.currentTimeMillis()
        )
        documentCommentDao?.insertComment(comment)

        // Sync to Supabase in background coroutine
        launch {
            try {
                supabaseService?.postDocumentComment(comment)
            } catch (e: Exception) {
                Log.w(TAG, "Error syncing comment to Supabase: ${e.message}")
            }
        }

        // Automatic notification for the recipient (author of doc or author of parent comment)
        val recipientUserId = when {
            !parentCommentAuthorId.isNullOrBlank() && parentCommentAuthorId != userId -> parentCommentAuthorId
            !documentUploaderId.isNullOrBlank() && documentUploaderId != userId -> documentUploaderId
            else -> null
        }

        if (recipientUserId != null) {
            val isReply = !parentId.isNullOrBlank()
            val notifTitle = if (isReply) "Nouvelle réponse" else "Nouveau commentaire"
            val docName = documentTitle?.takeIf { it.isNotBlank() } ?: "votre document"
            val preview = if (text.length > 50) text.take(47) + "..." else text
            val notifMessage = if (isReply) {
                "$userName a répondu à votre commentaire : « $preview »"
            } else {
                "$userName a commenté « $docName » : « $preview »"
            }

            val notif = NotificationEntity(
                id = "notif_cmt_${System.currentTimeMillis()}_${(100..999).random()}",
                userId = recipientUserId,
                title = notifTitle,
                message = notifMessage,
                type = "DOCUMENT_COMMENT",
                timestamp = System.currentTimeMillis(),
                isRead = false,
                targetDocId = docId
            )
            notificationDao.insertNotification(notif)
        }

        comment
    }

    suspend fun deleteDocumentComment(commentId: String) = withContext(Dispatchers.IO) {
        documentCommentDao?.deleteComment(commentId)
        launch {
            try {
                supabaseService?.deleteDocumentComment(commentId)
            } catch (e: Exception) {
                Log.w(TAG, "Error deleting comment from Supabase: ${e.message}")
            }
        }
    }
}
