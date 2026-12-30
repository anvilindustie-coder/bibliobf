package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.local.*
import com.example.data.model.*
import com.example.util.CloudUserStatsSnapshot
import com.example.util.GradeMatcher
import com.example.util.NotificationManagerHelper
import com.example.util.OcrScannerHelper
import com.example.util.PdfStorageManager
import com.example.util.PdfThumbnailHelper
import com.example.util.SmartNotificationManager
import com.example.util.UserStatsCloudPersistence
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val subjectDao: SubjectDao? = null,
    private val documentRequestDao: DocumentRequestDao? = null,
    private val documentCommentDao: DocumentCommentDao? = null,
    private val educationalVideoDao: EducationalVideoDao? = null,
    private val quizDao: QuizDao? = null,
    private val flashcardDao: FlashcardDao? = null,
    private val studyStatsDao: StudyStatsDao? = null,
    private val astuceDao: AstuceDao? = null,
    private val context: Context? = null,
    private val dailyActivityDao: DailyActivityDao? = null,
    private val firebaseService: com.example.data.firebase.FirebaseService? = null
) {
    private val resolvedFirebaseService: com.example.data.firebase.FirebaseService? by lazy {
        firebaseService ?: context?.let { com.example.data.firebase.FirebaseService(it.applicationContext) }
    }

    companion object {
        private const val TAG = "BibliobfRepository"
        private const val SYNC_COOLDOWN_MS = 180_000L
        private const val FULL_RECONCILE_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val PREF_SYNC_META = "bibliobf_firestore_sync_meta"
        private const val KEY_LAST_DOC_UPDATED_AT = "last_doc_updated_at"
        private const val KEY_LAST_FULL_RECONCILE_AT = "last_full_reconcile_at"
        private const val KEY_RATE_LIMITED_UNTIL_MS = "docs_rate_limited_until_ms"
        private const val RATE_LIMIT_PERSIST_MS = 30L * 60L * 1000L
        private const val USER_CLOUD_SYNC_INTERVAL_MS = 10 * 60 * 1000L
        private const val READING_SESSION_CLOUD_INTERVAL_MS = 3 * 60 * 1000L
        private val inMemoryDailySeconds = java.util.concurrent.ConcurrentHashMap<String, Int>()
        private val lastReadingSessionCloudSyncMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val syncMutex = Mutex()
        @Volatile
        private var lastCloudSyncAtMs: Long = 0L
        @Volatile
        private var lastSyncedCount: Int = 0
        private val SEARCH_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val SEARCH_NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
        private val SEARCH_WS_REGEX = Regex("\\s+")
        fun isTestOrJunkDocument(title: String, description: String = "", keywords: String = ""): Boolean {
            val t = title.trim().lowercase()
            val d = description.trim().lowercase()
            val k = keywords.trim().lowercase()
            val full = "$t $d $k"
            if (full.contains("sentinelle") || full.contains("grand inventeur")) return true
            if (t.contains("test document") || t.contains("bibliobf test") || t.equals("test") || t.equals("untitled")) return true
            if (title.startsWith("Doc Admin", ignoreCase = true) ||
                title.startsWith("Doc 17") || title.startsWith("Doc 18") || title.startsWith("Doc 19") ||
                (title.startsWith("Doc ") && title.substringAfter("Doc ").firstOrNull()?.isDigit() == true)
            ) {
                return true
            }
            return false
        }
    }

    init {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                documentDao.deleteTestAndJunkDocuments()
            } catch (_: Exception) {}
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
            val existing = subjectDao.getAllSubjectsDirect()
            val expectedIds = mutableSetOf<String>()
            val defaults = mutableListOf<SubjectEntity>()

            EducationTaxonomy.SUBJECTS.forEach { name ->
                val isTech = EducationTaxonomy.TECHNICAL_SUBJECTS.contains(name)
                val id = "sub_" + name.lowercase()
                    .replace("é", "e").replace("è", "e").replace("ê", "e")
                    .replace("à", "a").replace("ç", "c")
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(36)
                expectedIds.add(id)
                val targetGrades = when {
                    name in listOf(
                        "Électrotechnique", "Schéma / Auto", "Technologie",
                        "Dessin industriel", "Projet", "TP Mesures & Essais",
                        "TP Câblage Électrique", "TP Câblage Électronique"
                    ) -> "Bac Pro 1 & 2, BEP 1/2/3, F2/F3, Technique"
                    name in listOf("Droit", "Gestion", "Comptabilité & Finance", "Secrétariat & Bureautique") ->
                        "Bac Pro 1 & 2, BEP, G1/G2, Technique"
                    isTech -> "Filières Techniques (F1–F4, G1–G2, BEP, CAP, Bac Pro 1 & 2)"
                    else -> "Collège, Lycée Général & Technique (Bac Pro 1 & 2, BEP)"
                }
                defaults.add(
                    SubjectEntity(
                        id = id,
                        name = name,
                        code = EducationTaxonomy.subjectCode(name),
                        isTechnical = isTech,
                        targetGrades = targetGrades,
                        iconName = if (isTech) "Engineering" else "School",
                        colorHex = if (isTech) "#F59E0B" else "#3B82F6",
                        description = if (isTech) {
                            "Matière technique et pratique du programme officiel burkinabè."
                        } else {
                            "Matière officielle du programme scolaire burkinabè."
                        },
                        isDefault = true
                    )
                )
            }

            // Supprimer les anciennes matières par défaut obsolètes pour éviter les doublons erronés, tout en gardant les matières personnalisées
            existing.filter { it.isDefault && it.id !in expectedIds }.forEach { obsolete ->
                subjectDao.deleteSubjectById(obsolete.id)
            }
            defaults.forEach { subject ->
                subjectDao.insertSubject(subject)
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
        com.example.ui.i18n.LanguageState.saveUserLanguageBackup(context, settings.userId, settings.language)
        com.example.ui.theme.ThemeState.saveUserThemeBackup(context, settings.userId, settings.themeMode)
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
        val cleanMode = com.example.ui.theme.ThemeState.normalizeThemeMode(mode)
        userSettingsDao?.setThemeMode(userId, cleanMode)
        com.example.ui.theme.ThemeState.saveUserThemeBackup(context, userId, cleanMode)
    }

    suspend fun setLanguage(userId: String, language: String) = withContext(Dispatchers.IO) {
        val cleanLang = com.example.ui.i18n.LanguageState.normalizeSupportedCode(language)
        val existing = userSettingsDao?.getUserSettingsDirect(userId)
        if (existing == null) {
            userSettingsDao?.saveUserSettings(UserSettingsEntity(userId = userId, language = cleanLang))
        } else {
            userSettingsDao?.setLanguage(userId, cleanLang)
        }
        com.example.ui.i18n.LanguageState.saveUserLanguageBackup(context, userId, cleanLang)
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
            val dirs = listOf(
                File(context.filesDir, "downloads"),
                File(context.filesDir, "pdfs"),
                File(context.filesDir, "downloaded_pdfs")
            )
            for (dir in dirs) {
                if (dir.exists()) {
                    totalSize += getFolderSize(dir)
                }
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
    fun getAllVisibleDocuments(): Flow<List<DocumentEntity>> = documentDao.getAllVisibleDocuments().map { list ->
        list.filter { !isTestOrJunkDocument(it.title, it.description, it.contentKeywords) }
            .map { doc ->
                val resolvedTitle = com.example.util.DocumentTitleResolver.resolveDisplayTitle(doc)
                if (resolvedTitle != doc.title) doc.copy(title = resolvedTitle) else doc
            }
    }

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

    private val sessionHydratedDocIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    suspend fun ensureDocumentHydrated(docId: String): DocumentEntity? = withContext(Dispatchers.IO) {
        val local = documentDao.getDocumentByIdDirect(docId)
        if (local != null && sessionHydratedDocIds.contains(docId)) {
            return@withContext local
        }
        val hasPdfOrScanSource = local != null && (
            !local.pdfUrl.isNullOrBlank() ||
                !local.imageUrisJson.isNullOrBlank()
            )
        val hasSampleBody = local != null && local.pdfSamplePagesJson.trim().let {
            it.isNotBlank() && it != "[]" && it != "{}"
        }
        if (local != null && hasPdfOrScanSource && hasSampleBody && !local.coverUrl.isNullOrBlank()) {
            return@withContext local
        }
        val remote = resolvedFirebaseService?.fetchDocumentByIdFromFirestore(docId) ?: return@withContext local
        sessionHydratedDocIds.add(docId)
        val localDownloadsCount = interactionDao.getDownloadsCountForDocDirect(remote.id)
        val localRatingAvg = interactionDao.getAverageRating(remote.id)
        val finalDownloadCount = maxOf(remote.downloadCount, local?.downloadCount ?: 0, localDownloadsCount)
        val finalRating = if (localRatingAvg != null && localRatingAvg > 0.0) {
            (Math.round(localRatingAvg * 10.0) / 10.0).toFloat()
        } else {
            remote.rating
        }
        val merged = mergeHydratedFields(existing = local, incoming = remote).copy(
            downloadCount = finalDownloadCount,
            rating = finalRating
        )
        documentDao.insertDocuments(listOf(merged))
        merged
    }

    internal fun mergeHydratedFields(existing: DocumentEntity?, incoming: DocumentEntity): DocumentEntity {
        if (existing == null) return incoming
        return incoming.copy(
            pdfUrl = incoming.pdfUrl?.takeIf { it.isNotBlank() } ?: existing.pdfUrl,
            coverUrl = incoming.coverUrl?.takeIf { it.isNotBlank() } ?: existing.coverUrl,
            pdfSamplePagesJson = incoming.pdfSamplePagesJson.takeIf { it.isNotBlank() } ?: existing.pdfSamplePagesJson,
            imageUrisJson = incoming.imageUrisJson?.takeIf { it.isNotBlank() } ?: existing.imageUrisJson,
            correctionsJson = incoming.correctionsJson?.takeIf { it.isNotBlank() } ?: existing.correctionsJson
        )
    }

    suspend fun syncFromCloud(force: Boolean = false): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && lastCloudSyncAtMs > 0L && lastSyncedCount > 10 && (now - lastCloudSyncAtMs) < SYNC_COOLDOWN_MS) {
            return@withContext lastSyncedCount
        }
        syncMutex.withLock {
            val lockedNow = System.currentTimeMillis()
            val localPreCheck = documentDao.getAllDocumentIds().size
            if (!force && lastCloudSyncAtMs > 0L && localPreCheck > 10 && lastSyncedCount > 10 && (lockedNow - lastCloudSyncAtMs) < SYNC_COOLDOWN_MS) {
                return@withContext lastSyncedCount
            }
            try {
                Log.d(TAG, "Triggering Firebase Firestore synchronization...")
                documentDao.deleteTestAndJunkDocuments()
                com.example.data.seed.DatabaseSeeder.purgeSeededNovels(documentDao)

                val syncPrefs = context?.applicationContext?.getSharedPreferences(PREF_SYNC_META, Context.MODE_PRIVATE)
                val lastDocUpdatedAt = syncPrefs?.getLong(KEY_LAST_DOC_UPDATED_AT, 0L) ?: 0L
                val lastFullReconcileAt = syncPrefs?.getLong(KEY_LAST_FULL_RECONCILE_AT, 0L) ?: 0L
                val rateLimitedUntilMs = syncPrefs?.getLong(KEY_RATE_LIMITED_UNTIL_MS, 0L) ?: 0L
                val localDocIds = documentDao.getAllDocumentIds()

                var fireDocs: List<DocumentEntity> = emptyList()
                var hiddenIds: List<String> = emptyList()
                var usedDelta = false
                var usedGitHubCatalog = false
                var fetchSucceeded = false
                var isCompleteSnapshot = false
                var hitRateLimit = false

                // 1. STATIC GITHUB / CLOUDFLARE WORKER CATALOG FIRST (0 Firestore reads!)
                val appContext = context?.applicationContext
                var usedBundledCatalog = false
                if (appContext != null) {
                    val catalogResult = com.example.data.remote.GitHubCatalogClient.fetchCatalog(
                        context = appContext,
                        ignoreEtag = force && localDocIds.size <= 10
                    )
                    if (catalogResult.succeeded) {
                        if (catalogResult.notModified && localDocIds.size > 10) {
                            // ETag unchanged: nothing to rewrite
                            _networkErrorState.value = null
                            lastCloudSyncAtMs = System.currentTimeMillis()
                            lastSyncedCount = localDocIds.size
                            return@withContext lastSyncedCount
                        }
                        if (catalogResult.activeDocs.isNotEmpty() || catalogResult.hiddenDocIds.isNotEmpty()) {
                            usedGitHubCatalog = true
                            fetchSucceeded = true
                            isCompleteSnapshot = !catalogResult.notModified
                            fireDocs = catalogResult.activeDocs
                            hiddenIds = catalogResult.hiddenDocIds
                            val catalogMaxTs = maxOf(catalogResult.maxUpdatedAt, catalogResult.generatedAtMs)
                            if (catalogMaxTs > lastDocUpdatedAt) {
                                syncPrefs?.edit()
                                    ?.putLong(KEY_LAST_DOC_UPDATED_AT, catalogMaxTs)
                                    ?.putLong(KEY_LAST_FULL_RECONCILE_AT, System.currentTimeMillis())
                                    ?.apply()
                            }
                        }
                    }

                    // 1b. If remote catalog is unreachable (offline / private repo without relay yet)
                    // and local DB only has starter docs, hydrate immediately from bundled assets/catalog.json
                    if (!usedGitHubCatalog && localDocIds.size <= 10) {
                        val bundled = com.example.data.remote.GitHubCatalogClient.loadBundledCatalog(appContext)
                        if (bundled.succeeded && bundled.activeDocs.isNotEmpty()) {
                            usedGitHubCatalog = true
                            usedBundledCatalog = true
                            fetchSucceeded = true
                            isCompleteSnapshot = true
                            fireDocs = bundled.activeDocs
                            hiddenIds = bundled.hiddenDocIds
                            val bundledMaxTs = maxOf(bundled.maxUpdatedAt, bundled.generatedAtMs)
                            if (bundledMaxTs > lastDocUpdatedAt) {
                                syncPrefs?.edit()?.putLong(KEY_LAST_DOC_UPDATED_AT, bundledMaxTs)?.apply()
                            }
                        }
                    }
                }

                val fbService = resolvedFirebaseService
                val currentNow = System.currentTimeMillis()
                val firestoreBackedOff = currentNow < rateLimitedUntilMs ||
                    com.example.data.firebase.FirebaseService.isDocumentsQuotaBackedOff(currentNow)

                // If GitHub or bundled catalog succeeded and we want fresh docs (force or bundled seed),
                // check only cheap Firestore delta (updatedAt > catalog timestamp)
                if (usedGitHubCatalog && (force || usedBundledCatalog) && fbService != null && !firestoreBackedOff) {
                    val sinceTs = maxOf(
                        syncPrefs?.getLong(KEY_LAST_DOC_UPDATED_AT, 0L) ?: 0L,
                        lastDocUpdatedAt
                    )
                    if (sinceTs > 0L) {
                        val delta = fbService.fetchCloudDocumentsDelta(sinceTs)
                        if (delta.isRateLimited) {
                            hitRateLimit = true
                            syncPrefs?.edit()?.putLong(KEY_RATE_LIMITED_UNTIL_MS, currentNow + RATE_LIMIT_PERSIST_MS)?.apply()
                        } else if (delta.succeeded && (delta.activeDocs.isNotEmpty() || delta.hiddenDocIds.isNotEmpty())) {
                            val mergedById = LinkedHashMap<String, DocumentEntity>(fireDocs.size + delta.activeDocs.size)
                            fireDocs.forEach { mergedById[it.id] = it }
                            delta.activeDocs.forEach { mergedById[it.id] = it }
                            fireDocs = mergedById.values.toList()
                            hiddenIds = (hiddenIds + delta.hiddenDocIds).distinct()
                            if (delta.maxUpdatedAt > sinceTs) {
                                syncPrefs?.edit()?.putLong(KEY_LAST_DOC_UPDATED_AT, delta.maxUpdatedAt)?.apply()
                            }
                        }
                    }
                }

                // 2. FALLBACK TO FIRESTORE ONLY WHEN STATIC CATALOG IS NOT AVAILABLE
                if (!usedGitHubCatalog && fbService != null) {
                    if (firestoreBackedOff) {
                        hitRateLimit = true
                    } else {
                        val needsFullSync = lastDocUpdatedAt <= 0L ||
                            localDocIds.size <= 10 ||
                            (currentNow - lastFullReconcileAt) > FULL_RECONCILE_INTERVAL_MS

                        if (!needsFullSync) {
                            val delta = fbService.fetchCloudDocumentsDelta(lastDocUpdatedAt)
                            if (delta.isRateLimited) {
                                hitRateLimit = true
                                syncPrefs?.edit()?.putLong(KEY_RATE_LIMITED_UNTIL_MS, currentNow + RATE_LIMIT_PERSIST_MS)?.apply()
                            } else if (delta.succeeded) {
                                usedDelta = true
                                fetchSucceeded = true
                                isCompleteSnapshot = delta.isCompleteSnapshot
                                fireDocs = delta.activeDocs
                                hiddenIds = delta.hiddenDocIds
                                if (delta.isCompleteSnapshot && delta.maxUpdatedAt > lastDocUpdatedAt) {
                                    syncPrefs?.edit()?.putLong(KEY_LAST_DOC_UPDATED_AT, delta.maxUpdatedAt)?.apply()
                                } else if (!delta.isCompleteSnapshot) {
                                    syncPrefs?.edit()?.putLong(KEY_LAST_FULL_RECONCILE_AT, 0L)?.apply()
                                }
                            }
                        }

                        if (!usedDelta && !hitRateLimit) {
                            val full = fbService.fetchCloudDocumentsWithMeta()
                            if (full.isRateLimited) {
                                hitRateLimit = true
                                syncPrefs?.edit()?.putLong(KEY_RATE_LIMITED_UNTIL_MS, currentNow + RATE_LIMIT_PERSIST_MS)?.apply()
                            } else if (full.succeeded) {
                                fetchSucceeded = true
                                isCompleteSnapshot = full.isCompleteSnapshot
                                fireDocs = full.activeDocs
                                hiddenIds = full.hiddenDocIds
                                if (full.isCompleteSnapshot && (full.activeDocs.isNotEmpty() || full.maxUpdatedAt > 0L)) {
                                    val maxTs = maxOf(full.maxUpdatedAt, System.currentTimeMillis())
                                    syncPrefs?.edit()
                                        ?.putLong(KEY_LAST_DOC_UPDATED_AT, maxTs)
                                        ?.putLong(KEY_LAST_FULL_RECONCILE_AT, System.currentTimeMillis())
                                        ?.apply()
                                }
                            }
                        }
                    }
                }

                if (!fetchSucceeded) {
                    _networkErrorState.value = if (hitRateLimit) {
                        "Catalogue cloud temporairement saturé (réessai automatique plus tard)."
                    } else {
                        "Connexion lente ou hors-ligne."
                    }
                    // Keep cooldown active on HTTP 429 so opening/closing the app never burns quota
                    if (hitRateLimit || localDocIds.size > 10) {
                        lastCloudSyncAtMs = System.currentTimeMillis()
                    }
                    Log.w(TAG, "Cloud sync did not succeed (rateLimited=$hitRateLimit, local count=${localDocIds.size}); keeping local catalog intact.")
                    return@withContext 0
                }

                if (hiddenIds.isNotEmpty()) {
                    for (hid in hiddenIds) {
                        documentDao.deleteDocumentById(hid)
                    }
                }

                val cloudDocs = fireDocs

                if (cloudDocs.isNotEmpty()) {
                    val downloads = interactionDao.getAllDownloadsDirect()
                    val downloadedIds = downloads.mapTo(HashSet()) { it.docId }

                    if (!usedDelta && isCompleteSnapshot && cloudDocs.size >= 50) {
                        val cloudIds = cloudDocs.mapTo(HashSet()) { it.id }
                        for (localId in localDocIds) {
                            if (localId !in cloudIds && localId !in downloadedIds) {
                                documentDao.deleteDocumentById(localId)
                            }
                        }
                    }

                    val mergedDocs = cloudDocs.map { cloudDoc ->
                        val existingLocal = documentDao.getDocumentByIdDirect(cloudDoc.id)
                        val localDownloadsCount = interactionDao.getDownloadsCountForDocDirect(cloudDoc.id)
                        val localRatingAvg = interactionDao.getAverageRating(cloudDoc.id)
                        val finalDownloadCount = maxOf(
                            cloudDoc.downloadCount,
                            existingLocal?.downloadCount ?: 0,
                            localDownloadsCount
                        )
                        val finalRating = if (localRatingAvg != null && localRatingAvg > 0.0) {
                            (Math.round(localRatingAvg * 10.0) / 10.0).toFloat()
                        } else {
                            cloudDoc.rating
                        }
                        mergeHydratedFields(existing = existingLocal, incoming = cloudDoc).copy(
                            downloadCount = finalDownloadCount,
                            rating = finalRating
                        )
                    }
                    documentDao.insertDocuments(mergedDocs)
                    documentDao.deleteStarterPlaceholderDocuments()
                    reconcilePendingRequestsWithDocuments(mergedDocs)
                    Log.d(TAG, "Successfully synced ${mergedDocs.size} documents (delta=$usedDelta) to Room cache.")
                } else {
                    Log.d(TAG, "Sync complete (delta=$usedDelta, no new updates).")
                }
                _networkErrorState.value = null
                lastCloudSyncAtMs = System.currentTimeMillis()
                lastSyncedCount = if (usedDelta || cloudDocs.isEmpty()) documentDao.getAllDocumentIds().size else cloudDocs.size
                lastSyncedCount
            } catch (e: Exception) {
                val err = "Connexion lente ou hors-ligne."
                Log.w(TAG, "Cloud sync failed or offline: ${e.message}")
                _networkErrorState.value = err
                0
            }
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
        val cleanRaw = rawQuery.trim()
        val parsed = com.example.util.SmartDocumentSearch.parseQuery(cleanRaw)

        // Requête large vers Room : le filtrage intelligent (synonymes, fautes de frappe,
        // mots vides, années, cycles) est appliqué ci-dessous pour ne jamais masquer un bon résultat.
        return documentDao.searchDocuments(
            query = "",
            gradeLevel = null,
            subject = selectedSubject,
            docType = selectedDocType,
            category = selectedCategory,
            sortBy = sortBy.name
        ).map { allDocs ->
            val afterGradeFilter = if (!selectedGrade.isNullOrBlank()) {
                val matched = allDocs.filter { doc ->
                    GradeMatcher.isSameCycleOrGrade(doc, selectedGrade, null) ||
                        doc.gradeLevel.contains(selectedGrade, ignoreCase = true) ||
                        doc.category.contains(selectedGrade, ignoreCase = true)
                }
                if (cleanRaw.isNotBlank() && matched.isEmpty()) allDocs else matched
            } else {
                allDocs
            }

            if (parsed.normalized.isBlank()) {
                return@map afterGradeFilter
            }

            data class ScoredSearchDoc(val doc: DocumentEntity, val score: Int, val matchedContentCount: Int)

            val scored = afterGradeFilter.mapNotNull { doc ->
                val result = com.example.util.SmartDocumentSearch.scoreDocument(
                    doc = doc,
                    parsed = parsed,
                    selectedGrade = selectedGrade
                ) ?: return@mapNotNull null
                ScoredSearchDoc(doc, result.score, result.matchedContentCount)
            }

            scored.sortedWith(
                compareByDescending<ScoredSearchDoc> { it.matchedContentCount }
                    .thenByDescending { it.score }
                    .thenByDescending {
                        when (sortBy) {
                            SortOption.POPULAR -> it.doc.downloadCount.toLong()
                            SortOption.TOP_RATED -> (it.doc.rating * 100).toLong()
                            else -> it.doc.publicationDateMillis
                        }
                    }
            ).map { it.doc }
        }.flowOn(Dispatchers.Default)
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

        // Sync reading session to Firestore at a controlled cadence to protect daily quota
        val nowMs = System.currentTimeMillis()
        val sessionKey = "${userId}_${docId}"
        val newlyCompleted = isDone && existing?.isCompleted != true
        val lastSessionSync = lastReadingSessionCloudSyncMs[sessionKey] ?: 0L
        if (newlyCompleted || (nowMs - lastSessionSync) >= READING_SESSION_CLOUD_INTERVAL_MS) {
            lastReadingSessionCloudSyncMs[sessionKey] = nowMs
            resolvedFirebaseService?.recordReadingSession(
                userId = userId,
                docId = docId,
                pageNumber = pageNumber,
                totalPages = totalPages,
                durationSeconds = durationSeconds
            )
        }

        val activeUser = runCatching { userDao.getUserById(userId).firstOrNull() }.getOrNull()
        com.example.util.AppAnalyticsManager.recordDocumentConsultation(
            context = context,
            userId = userId,
            city = activeUser?.city,
            docId = docId,
            displayName = activeUser?.fullName,
            gradeLevel = activeUser?.gradeLevel,
            schoolName = activeUser?.schoolName
        )

        recordDailyStudyActivity(
            userId = userId,
            addedSeconds = durationSeconds.coerceAtLeast(1),
            docsReadDelta = if (existing == null) 1 else 0
        )

        // Check & update badges + persist cloud XP/streak snapshot (syncs to Firestore on completion or >=10m interval)
        checkBadgesForUser(userId)
        persistAndSyncUserStatsSnapshot(userId, forceCloudSync = newlyCompleted)
    }

    private suspend fun recordDailyStudyActivity(
        userId: String,
        addedSeconds: Int = 0,
        docsReadDelta: Int = 0,
        quizzesDelta: Int = 0,
        flashcardsDelta: Int = 0
    ) {
        val dao = dailyActivityDao ?: return
        val keyFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val dayKey = keyFormat.format(java.util.Date())
        val mapKey = "${userId}_${dayKey}"

        val prefs = context?.getSharedPreferences("bibliobf_daily_activity_secs", Context.MODE_PRIVATE)
        val prevSecs = prefs?.getInt(mapKey, inMemoryDailySeconds[mapKey] ?: 0)
            ?: (inMemoryDailySeconds[mapKey] ?: 0)
        val newTotalSecs = prevSecs + addedSeconds.coerceAtLeast(0)
        inMemoryDailySeconds[mapKey] = newTotalSecs
        prefs?.edit()?.putInt(mapKey, newTotalSecs)?.apply()

        val existing = dao.getActivityForDay(userId, dayKey)
        val computedMinutes = maxOf(existing?.minutesSpent ?: 0, newTotalSecs / 60)
        val entry = DailyActivityEntity(
            id = mapKey,
            userId = userId,
            dayKey = dayKey,
            minutesSpent = computedMinutes,
            docsReadCount = (existing?.docsReadCount ?: 0) + docsReadDelta.coerceAtLeast(0),
            quizzesCompleted = (existing?.quizzesCompleted ?: 0) + quizzesDelta.coerceAtLeast(0),
            flashcardsReviewed = (existing?.flashcardsReviewed ?: 0) + flashcardsDelta.coerceAtLeast(0),
            updatedAt = System.currentTimeMillis()
        )
        dao.insertOrUpdate(entry)
        val ctx = context
        if (ctx != null) {
            UserStatsCloudPersistence.mergeDailyActivityMap(ctx, userId, mapOf(dayKey to computedMinutes))
        }
    }

    fun getAllDailyActivitiesForUser(userId: String): Flow<List<DailyActivityEntity>> {
        return dailyActivityDao?.observeAllActivityForUser(userId) ?: flowOf(emptyList())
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
            val favs = interactionDao.getUserFavoriteDocIdsDirect(userId)
            if (context != null) {
                UserStatsCloudPersistence.saveFavoriteDocIds(context, userId, favs)
            }
            persistAndSyncUserStatsSnapshot(userId)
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
                persistAndSyncUserStatsSnapshot(userId)
                try {
                    val updated = documentDao.getDocumentByIdDirect(doc.id)
                    if (updated != null) {
                        resolvedFirebaseService?.syncDocumentDownloadCount(updated)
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
    // USER & ADMIN PUBLICATION / UPLOAD (LOCAL PERSISTENCE + FIREBASE CLOUD SYNC)
    // -------------------------------------------------------------
    private suspend fun processPendingCorrections(
        appContext: Context?,
        docId: String,
        corrections: List<PendingCorrectionUpload>,
        startIndex: Int = 0
    ): String? {
        if (corrections.isEmpty()) return null
        val processedItems = mutableListOf<DocumentCorrectionItem>()
        corrections.forEachIndexed { idx, pending ->
            val corrIndex = startIndex + idx + 1
            val corrId = "${docId}_corr_${System.currentTimeMillis().toString().takeLast(5)}_$corrIndex"
            val corrTitle = pending.title.trim().ifBlank { "Corrigé $corrIndex" }
            if (pending.isPdf) {
                val pdfBytes = pending.pdfBytes
                if (pdfBytes != null && pdfBytes.size > 4) {
                    val pageCount = if (appContext != null) {
                        PdfThumbnailHelper.getExactPageCount(appContext, pdfBytes)
                    } else 1
                    if (appContext != null) {
                        try {
                            PdfStorageManager.saveLocalPdfBytes(appContext, corrId, pdfBytes)
                        } catch (_: Exception) {}
                    }
                    var remoteUrl: String? = null
                    if (resolvedFirebaseService != null) {
                        try {
                            remoteUrl = resolvedFirebaseService?.uploadDocumentPdf(corrId, pdfBytes)?.getOrNull()
                        } catch (_: Exception) {}
                    }
                    processedItems.add(
                        DocumentCorrectionItem(
                            id = corrId,
                            title = corrTitle,
                            type = "PDF",
                            pdfUrl = remoteUrl,
                            localPdfId = corrId,
                            imagePaths = emptyList(),
                            pageCount = pageCount.coerceAtLeast(1)
                        )
                    )
                }
            } else if (pending.imageUris.isNotEmpty() && appContext != null) {
                val (_, savedPaths) = OcrScannerHelper.processImages(
                    context = appContext,
                    imageUris = pending.imageUris,
                    docId = corrId
                )
                if (savedPaths.isNotEmpty()) {
                    val resolvedPaths = mutableListOf<String>()
                    savedPaths.forEachIndexed { pageIdx, localPath ->
                        var finalPath = localPath
                        if (resolvedFirebaseService != null) {
                            try {
                                val file = File(localPath)
                                if (file.exists() && file.length() > 0) {
                                    val bytes = file.readBytes()
                                    val uploaded = resolvedFirebaseService?.uploadDocumentImage("${corrId}_p${pageIdx + 1}", bytes)?.getOrNull()
                                    if (!uploaded.isNullOrBlank()) {
                                        finalPath = uploaded
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                        resolvedPaths.add(finalPath)
                    }
                    processedItems.add(
                        DocumentCorrectionItem(
                            id = corrId,
                            title = corrTitle,
                            type = "IMAGES",
                            pdfUrl = null,
                            localPdfId = null,
                            imagePaths = if (resolvedPaths.isNotEmpty()) resolvedPaths else savedPaths,
                            pageCount = savedPaths.size.coerceAtLeast(1)
                        )
                    )
                }
            }
        }
        return CorrectionJsonHelper.serializeCorrections(processedItems)
    }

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
        fileBytes: ByteArray? = null,
        corrections: List<PendingCorrectionUpload> = emptyList()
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
            if (thumbBytes != null && thumbBytes.isNotEmpty() && resolvedFirebaseService != null) {
                val thumbResult = resolvedFirebaseService?.uploadThumbnailImage(docId, thumbBytes)
                if (thumbResult?.isSuccess == true) {
                    coverUrl = thumbResult.getOrNull()
                }
            }

            // 3. Upload du PDF principal vers Firebase Storage
            if (resolvedFirebaseService != null) {
                try {
                    val uploadResult = resolvedFirebaseService?.uploadDocumentPdf(docId, fileBytes)
                    if (uploadResult?.isSuccess == true) {
                        remotePdfUrl = uploadResult.getOrNull()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Erreur upload PDF Firebase Storage: ${e.message}")
                }
            }
        }

        val effectiveCtx = context ?: this@BibliobfRepository.context
        val correctionsJson = processPendingCorrections(effectiveCtx, docId, corrections)

        // Mettre en cache local (cacheDir/pdf_cache, sans polluer filesDir/downloads/)
        // afin que le PDF fraîchement publié s'ouvre instantanément même si l'upload cloud échoue ou est hors-ligne
        if (fileBytes != null && fileBytes.size > 50 && effectiveCtx != null) {
            try {
                val pdfCacheDir = java.io.File(effectiveCtx.cacheDir, "pdf_cache")
                if (!pdfCacheDir.exists()) pdfCacheDir.mkdirs()
                val cachedPdfFile = java.io.File(pdfCacheDir, "${PdfStorageManager.sanitizeDocId(docId)}.pdf")
                java.io.FileOutputStream(cachedPdfFile).use { out ->
                    out.write(fileBytes)
                    out.flush()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Erreur mise en cache local du PDF publié: ${e.message}")
            }
        }

        val fallbackSampleJson = org.json.JSONArray().apply {
            put(org.json.JSONObject().apply {
                put("pageNumber", 1)
                put("sectionHeader", "$subject • $gradeLevel")
                put("title", title.trim())
                put("textBody", description.trim())
                put("exercises", org.json.JSONArray())
                put("notesFooter", "Document partagé par $authorName sur BiblioBF")
            })
        }.toString()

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
            pdfSamplePagesJson = sampleContent.ifBlank { fallbackSampleJson },
            pdfUrl = remotePdfUrl,
            coverUrl = coverUrl,
            correctionsJson = correctionsJson
        )

        // Enregistre dans Room SQLite (base de données locale)
        documentDao.insertDocument(doc)

        // Attribue et actualise tous les badges (téléversement, contributions)
        syncAndRefreshBadges(userId)
        persistAndSyncUserStatsSnapshot(userId)

        // Synchronise avec Firestore
        try {
            resolvedFirebaseService?.syncDocumentToFirestore(doc)
        } catch (_: Exception) {}

        doc
    }

    /**
     * Publishes a document composed strictly of images (no PDF generation).
     * Each compressed page is uploaded to Firebase Storage and synced to Firestore
     * so all devices can consult the document and any attached corrigés.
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
        extractedOcrText: String = "",
        corrections: List<PendingCorrectionUpload> = emptyList()
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val randomSuffix = (1000..9999).random()
        val docId = "doc_scan_${System.currentTimeMillis()}_$randomSuffix"

        val syncedImageRefs = mutableListOf<String>()
        imageFilePaths.forEachIndexed { pageIdx, localPath ->
            var finalRef = localPath
            if (resolvedFirebaseService != null) {
                try {
                    val f = File(localPath)
                    if (f.exists() && f.length() > 0) {
                        val uploadedUrl = resolvedFirebaseService?.uploadDocumentImage("${docId}_p${pageIdx + 1}", f.readBytes())?.getOrNull()
                        if (!uploadedUrl.isNullOrBlank()) {
                            finalRef = uploadedUrl
                        }
                    }
                } catch (_: Exception) {}
            }
            syncedImageRefs.add(finalRef)
        }

        val effectiveFirstPage = syncedImageRefs.firstOrNull() ?: imageFilePaths.firstOrNull() ?: ""
        val effectiveRefs = if (syncedImageRefs.isNotEmpty()) syncedImageRefs else imageFilePaths
        val jsonArray = effectiveRefs.joinToString(prefix = "[\"", separator = "\",\"", postfix = "\"]") {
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

        val correctionsJson = processPendingCorrections(this@BibliobfRepository.context, docId, corrections)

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
            coverUrl = effectiveFirstPage,
            imageUrisJson = jsonArray,
            correctionsJson = correctionsJson
        )

        documentDao.insertDocument(doc)
        syncAndRefreshBadges(userId)
        persistAndSyncUserStatsSnapshot(userId)

        try {
            resolvedFirebaseService?.syncDocumentToFirestore(doc)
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

        // Sync en arrière-plan avec Firestore si disponible (patch partiel sécurisé)
        try {
            val updatedDoc = documentDao.getDocumentByIdDirect(docId)
            if (updatedDoc != null) {
                resolvedFirebaseService?.syncDocumentRating(updatedDoc)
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

        val studyStatsFlow = studyStatsDao?.getStatsForUser(userId) ?: flowOf(null)

        return combine(
            countFlow,
            usageFlow,
            studyStatsFlow,
            UserStatsCloudPersistence.snapshotVersion
        ) { counts, (pages, timeMinutes, favs), studyStats, _ ->
            val cloudSnap = UserStatsCloudPersistence.getSnapshot(context, userId)
            val reads = maxOf(counts[0], cloudSnap.documentsReadCount)
            val downloads = maxOf(counts[1], cloudSnap.documentsDownloadedCount)
            val publishedCount = maxOf(counts[2], cloudSnap.documentsPublishedCount)
            val ratingsCount = counts[3]
            val effectivePages = maxOf(pages, cloudSnap.pagesReadCount)
            val effectiveTimeMinutes = maxOf(timeMinutes, cloudSnap.readingTimeMinutes)
            val studyStreak = studyStats?.studyStreakDays ?: 0

            val computedStreak = if (reads > 0) maxOf(1, reads) else 0
            val streak = maxOf(computedStreak, studyStreak, cloudSnap.activeStreakDays)
            val readingDays = maxOf(if (reads > 0) maxOf(1, reads) else 0, streak)

            // XP Calculation calibrated as agreed:
            // 10 XP for every 10 min of reading, 15 XP per download, 50 XP per imported/published document
            val readingXp = (effectiveTimeMinutes / 10) * 10
            val downloadXp = downloads * 15
            val uploadXp = publishedCount * 50
            val totalXp = maxOf(readingXp + downloadXp + uploadXp, cloudSnap.totalXp)
            val seasonXp = totalXp

            // Level computation based on real XP (never drops below persisted level)
            val (computedLevel, computedTitle, computedNextThreshold) = when {
                totalXp >= 10000 -> Triple(5, "MAÎTRE", 20000)
                totalXp >= 5000 -> Triple(4, "EXPERT", 10000)
                totalXp >= 2500 -> Triple(3, "STUDIEUX", 5000)
                totalXp >= 1000 -> Triple(2, "INTERMÉDIAIRE", 2500)
                else -> Triple(1, "DÉBUTANT", 1000)
            }
            val effectiveLevel = maxOf(computedLevel, cloudSnap.currentLevel)
            val (levelTitle, nextThreshold) = when (effectiveLevel) {
                5 -> "MAÎTRE" to maxOf(20000, computedNextThreshold)
                4 -> "EXPERT" to maxOf(10000, computedNextThreshold)
                3 -> "STUDIEUX" to maxOf(5000, computedNextThreshold)
                2 -> "INTERMÉDIAIRE" to maxOf(2500, computedNextThreshold)
                else -> computedTitle to computedNextThreshold
            }

            // Coris Calculation: 10 base signup + 15 per published doc + 5 per share, minus spent Coris (Streak Shield)
            val shares = maxOf(getSharesCount(userId), cloudSnap.sharesCount)
            val spentCoris = context?.let { com.example.util.StreakFreezeManager.getSpentCoris(it, userId) } ?: 0
            val coris = (maxOf(10 + (publishedCount * 15) + (shares * 5), cloudSnap.corisBalance) - spentCoris).coerceAtLeast(0)

            val motivational = when {
                effectivePages >= 50 -> "Impressionnant ! Tu as déjà lu plus de $effectivePages pages. Ton examen est à portée de main."
                reads >= 3 -> "Tu as lu $reads documents ! Continue ta série de révisions."
                ratingsCount > 0 && downloads > 0 -> "Tu as téléchargé $downloads documents et noté $ratingsCount fiches !"
                downloads > 0 -> "Tu as $downloads documents téléchargés pour réviser hors connexion."
                reads > 0 -> "Bravo pour tes lectures en cours ! Continue ainsi."
                else -> "Bienvenue sur BiblioBF ! Commence ta première lecture aujourd'hui."
            }

            UserStats(
                documentsReadCount = reads,
                documentsDownloadedCount = downloads,
                documentsPublishedCount = publishedCount,
                ratingsGivenCount = ratingsCount,
                pagesReadCount = effectivePages,
                readingTimeMinutes = effectiveTimeMinutes,
                favoritesCount = favs,
                activeStreakDays = streak,
                readingDaysTotal = readingDays,
                weeklyGoalProgressPages = minOf(effectivePages, 40),
                weeklyGoalTargetPages = 40,
                motivationalMessage = motivational,
                corisBalance = coris,
                totalXp = totalXp,
                seasonXp = seasonXp,
                currentLevel = effectiveLevel,
                levelTitle = levelTitle,
                nextLevelThreshold = nextThreshold,
                userRankInLeague = 1,
                totalLeagueUsers = 1,
                sharesCount = shares
            )
        }
    }

    suspend fun persistAndSyncUserStatsSnapshot(userId: String, forceCloudSync: Boolean = false) = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext
        try {
            val reads = readingDao.getReadDocumentsCount(userId).firstOrNull() ?: 0
            val downloads = interactionDao.getDownloadCount(userId).firstOrNull() ?: 0
            val publishedCount = documentDao.getDocumentsByAuthor(userId).firstOrNull()?.size ?: 0
            val pages = readingDao.getTotalPagesRead(userId).firstOrNull() ?: 0
            val timeMinutes = (readingDao.getTotalReadingTime(userId).firstOrNull() ?: 0) / 60
            val studyStats = studyStatsDao?.getStatsForUserDirect(userId)
            val shares = getSharesCount(userId)

            val existingSnap = UserStatsCloudPersistence.getSnapshot(context, userId)
            val effReads = maxOf(reads, existingSnap.documentsReadCount)
            val effDownloads = maxOf(downloads, existingSnap.documentsDownloadedCount)
            val effPublished = maxOf(publishedCount, existingSnap.documentsPublishedCount)
            val effPages = maxOf(pages, existingSnap.pagesReadCount)
            val effTimeMin = maxOf(timeMinutes, existingSnap.readingTimeMinutes)
            val effShares = maxOf(shares, existingSnap.sharesCount)
            val effStreak = maxOf(
                if (effReads > 0) maxOf(1, effReads) else 0,
                studyStats?.studyStreakDays ?: 0,
                existingSnap.activeStreakDays
            )
            val computedXp = ((effTimeMin / 10) * 10) + (effDownloads * 15) + (effPublished * 50)
            val effXp = maxOf(computedXp, existingSnap.totalXp)
            val computedLvl = when {
                effXp >= 10000 -> 5
                effXp >= 5000 -> 4
                effXp >= 2500 -> 3
                effXp >= 1000 -> 2
                else -> 1
            }
            val effLvl = maxOf(computedLvl, existingSnap.currentLevel)
            val effCoris = maxOf(10 + (effPublished * 15) + (effShares * 5), existingSnap.corisBalance)

            val snapshot = CloudUserStatsSnapshot(
                totalXp = effXp,
                currentLevel = effLvl,
                activeStreakDays = effStreak,
                readingTimeMinutes = effTimeMin,
                documentsReadCount = effReads,
                documentsDownloadedCount = effDownloads,
                documentsPublishedCount = effPublished,
                pagesReadCount = effPages,
                quizzesCompleted = maxOf(studyStats?.quizzesCompleted ?: 0, existingSnap.quizzesCompleted),
                flashcardsMastered = maxOf(studyStats?.flashcardsMastered ?: 0, existingSnap.flashcardsMastered),
                sharesCount = effShares,
                corisBalance = effCoris
            )

            UserStatsCloudPersistence.mergeAndSaveSnapshot(context, userId, snapshot)

            // Snapshot favorites, reading progress, and daily activity locally before pushing to cloud
            val currentFavs = try {
                interactionDao.getUserFavoriteDocIdsDirect(userId)
            } catch (_: Exception) { emptyList() }
            if (currentFavs.isNotEmpty()) {
                UserStatsCloudPersistence.mergeFavoriteDocIds(context, userId, currentFavs)
            }

            val historyList = try {
                readingDao.getUserReadingHistoryDirect(userId)
                    .filter { !it.docId.startsWith("app_study_session_") }
                    .take(60)
                    .map {
                        com.example.util.CloudReadingProgressRecord(
                            docId = it.docId,
                            lastPageRead = it.lastPageRead,
                            totalPages = it.totalPages,
                            isCompleted = it.isCompleted,
                            readingTimeSeconds = it.readingTimeSeconds,
                            lastReadTimestamp = it.lastReadTimestamp
                        )
                    }
            } catch (_: Exception) { emptyList() }
            if (historyList.isNotEmpty()) {
                UserStatsCloudPersistence.mergeReadingProgressList(context, userId, historyList)
            }

            val dailyList = try {
                dailyActivityDao?.getAllActivityForUserDirect(userId).orEmpty()
                    .filter { it.dayKey.isNotBlank() && it.minutesSpent > 0 }
                    .associate { it.dayKey to it.minutesSpent }
            } catch (_: Exception) { emptyMap() }
            if (dailyList.isNotEmpty()) {
                UserStatsCloudPersistence.mergeDailyActivityMap(context, userId, dailyList)
            }

            val user = userDao.getUserDirect(userId)
            if (user != null) {
                val favs = UserStatsCloudPersistence.getFavoriteDocIds(context, userId)
                val progressList = UserStatsCloudPersistence.getReadingProgressList(context, userId)
                val dailyMap = UserStatsCloudPersistence.getDailyActivityMap(context, userId)

                val fingerprint = buildString {
                    append(user.fullName).append('|')
                    append(user.gradeLevel).append('|')
                    append(user.schoolName).append('|')
                    append(user.city).append('|')
                    append(user.seriesOrOption).append('|')
                    append(user.profilePhotoUri.orEmpty()).append('|')
                    append(snapshot.totalXp).append('|')
                    append(snapshot.currentLevel).append('|')
                    append(snapshot.activeStreakDays).append('|')
                    append(snapshot.readingTimeMinutes).append('|')
                    append(snapshot.documentsReadCount).append('|')
                    append(snapshot.documentsDownloadedCount).append('|')
                    append(snapshot.documentsPublishedCount).append('|')
                    append(snapshot.pagesReadCount).append('|')
                    append(snapshot.quizzesCompleted).append('|')
                    append(snapshot.flashcardsMastered).append('|')
                    append(snapshot.sharesCount).append('|')
                    append(snapshot.corisBalance).append('|')
                    append(favs.size).append('|')
                    append(progressList.size).append('|')
                    append(dailyMap.size).append(':').append(dailyMap.values.sum())
                }

                val isPending = UserStatsCloudPersistence.hasPendingCloudUserSync(context, userId)
                val lastFp = UserStatsCloudPersistence.getLastSyncedFingerprint(context, userId)
                val lastTs = UserStatsCloudPersistence.getLastSyncedTimestamp(context, userId)
                val elapsed = System.currentTimeMillis() - lastTs
                val shouldWriteToCloud = isPending ||
                    (fingerprint != lastFp && (forceCloudSync || elapsed >= USER_CLOUD_SYNC_INTERVAL_MS))

                if (shouldWriteToCloud) {
                    val d1Ok = try {
                        val ctx = context
                        if (ctx != null) {
                            com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(
                                context = ctx,
                                user = user,
                                explicitStats = snapshot,
                                explicitFavorites = favs,
                                explicitProgress = progressList,
                                explicitDailyActivity = dailyMap
                            )
                        } else false
                    } catch (_: Throwable) { false }

                    val fsOk = try {
                        resolvedFirebaseService?.syncUserToFirestore(
                            user = user,
                            explicitStats = snapshot,
                            explicitFavorites = favs,
                            explicitProgress = progressList,
                            explicitDailyActivity = dailyMap
                        ) == true
                    } catch (_: Throwable) { false }

                    if (d1Ok || fsOk) {
                        UserStatsCloudPersistence.recordCloudUserSynced(context, userId, fingerprint)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "persistAndSyncUserStatsSnapshot error: ${e.message}")
        }
    }

    /**
     * Restores full account state (classes, XP, Coris, reading progress, daily activity & favorites)
     * from Firebase Firestore into local Room DB upon login/startup/reconnect.
     */
    suspend fun restoreCloudUserStateToRoom(userId: String) = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext
        try {
            // 1. Pull remote profile + progress from Cloudflare D1 first (auto-merges into UserStatsCloudPersistence)
            //    Fall back to Firestore only when D1 returns null (e.g. account not yet migrated).
            val d1User = try {
                val ctx = context
                if (ctx != null) com.example.data.remote.CloudflareD1AuthClient.fetchUserById(ctx, userId)
                else null
            } catch (_: Throwable) { null }
            val fireUser = if (d1User == null) {
                try { resolvedFirebaseService?.fetchUserFromFirestore(userId) } catch (_: Throwable) { null }
            } else null

            val localUser = userDao.getUserDirect(userId)
            if (localUser != null) {
                val merged: UserEntity = listOfNotNull(d1User, fireUser).fold(localUser) { acc, remote ->
                    acc.copy(
                        gradeLevel = acc.gradeLevel.ifBlank { remote.gradeLevel }.ifBlank { "3e" },
                        schoolName = acc.schoolName.ifBlank { remote.schoolName },
                        city = acc.city.ifBlank { remote.city }.ifBlank { "Ouagadougou" },
                        seriesOrOption = acc.seriesOrOption.ifBlank { remote.seriesOrOption }.ifBlank { "Enseignement Général" },
                        preferredSubjects = acc.preferredSubjects.ifBlank { remote.preferredSubjects },
                        readingGoalPagesPerWeek = maxOf(acc.readingGoalPagesPerWeek, remote.readingGoalPagesPerWeek),
                        secretQuestion = acc.secretQuestion.ifBlank { remote.secretQuestion },
                        secretAnswerHash = acc.secretAnswerHash.ifBlank { remote.secretAnswerHash },
                        profilePhotoUri = acc.profilePhotoUri ?: remote.profilePhotoUri,
                        isProfileCompleted = acc.isProfileCompleted || remote.isProfileCompleted
                    )
                }
                if (merged != localUser) {
                    userDao.insertUser(merged)
                }
            }

            // 2. Restore favorite document IDs into Room
            val cloudFavIds = UserStatsCloudPersistence.getFavoriteDocIds(context, userId)
            if (cloudFavIds.isNotEmpty()) {
                val existingFavIds = interactionDao.getUserFavoriteDocIdsDirect(userId).toSet()
                val missing = cloudFavIds.filter { it !in existingFavIds }
                if (missing.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    interactionDao.insertFavorites(
                        missing.map { docId ->
                            FavoriteEntity(
                                id = "${userId}_$docId",
                                userId = userId,
                                docId = docId,
                                timestamp = now
                            )
                        }
                    )
                }
            }

            // 3. Restore reading progress into Room
            val cloudProgress = UserStatsCloudPersistence.getReadingProgressList(context, userId)
            for (rec in cloudProgress) {
                val existing = readingDao.getProgressDirect(userId, rec.docId)
                val mergedTime = maxOf(existing?.readingTimeSeconds ?: 0, rec.readingTimeSeconds)
                val mergedPage = maxOf(existing?.lastPageRead ?: 1, rec.lastPageRead)
                val mergedTotal = maxOf(existing?.totalPages ?: 1, rec.totalPages)
                val mergedDone = (existing?.isCompleted == true) || rec.isCompleted || mergedPage >= mergedTotal
                if (existing == null || mergedTime > existing.readingTimeSeconds || mergedPage > existing.lastPageRead || (mergedDone && !existing.isCompleted)) {
                    readingDao.saveReadingProgress(
                        ReadingProgressEntity(
                            id = "${userId}_${rec.docId}",
                            userId = userId,
                            docId = rec.docId,
                            lastPageRead = mergedPage,
                            totalPages = mergedTotal,
                            isCompleted = mergedDone,
                            lastReadTimestamp = maxOf(existing?.lastReadTimestamp ?: 0L, rec.lastReadTimestamp),
                            readingTimeSeconds = mergedTime
                        )
                    )
                }
            }

            // 4. Restore daily activity into Room
            val dailyMap = UserStatsCloudPersistence.getDailyActivityMap(context, userId)
            val dailyDao = dailyActivityDao
            if (dailyDao != null && dailyMap.isNotEmpty()) {
                for ((dayKey, mins) in dailyMap) {
                    if (dayKey.isBlank() || mins <= 0) continue
                    val existing = dailyDao.getActivityForDay(userId, dayKey)
                    if (existing == null || mins > existing.minutesSpent) {
                        dailyDao.insertOrUpdate(
                            DailyActivityEntity(
                                id = "${userId}_$dayKey",
                                userId = userId,
                                dayKey = dayKey,
                                minutesSpent = maxOf(existing?.minutesSpent ?: 0, mins),
                                docsReadCount = existing?.docsReadCount ?: 0,
                                quizzesCompleted = existing?.quizzesCompleted ?: 0,
                                flashcardsReviewed = existing?.flashcardsReviewed ?: 0,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            // 5. Restore StudyStats (quizzes, flashcards, streak)
            val snap = UserStatsCloudPersistence.getSnapshot(context, userId)
            if (snap.hasAnyProgress()) {
                val statsDao = studyStatsDao
                if (statsDao != null) {
                    val localStats = statsDao.getStatsForUserDirect(userId)
                    val mergedStats = StudyStatsEntity(
                        userId = userId,
                        flashcardsMastered = maxOf(localStats?.flashcardsMastered ?: 0, snap.flashcardsMastered),
                        quizzesCompleted = maxOf(localStats?.quizzesCompleted ?: 0, snap.quizzesCompleted),
                        totalQuestionsAnswered = localStats?.totalQuestionsAnswered ?: (snap.quizzesCompleted * 5),
                        correctAnswersCount = localStats?.correctAnswersCount ?: (snap.quizzesCompleted * 4),
                        studyStreakDays = maxOf(localStats?.studyStreakDays ?: 0, snap.activeStreakDays, 1),
                        lastStudyDateMillis = localStats?.lastStudyDateMillis ?: System.currentTimeMillis()
                    )
                    statsDao.insertOrUpdateStats(mergedStats)
                }
            }

            // 6. Ensure user_settings row preserves persisted language and theme across updates & reconnects
            val existingSettings = userSettingsDao?.getUserSettingsDirect(userId)
            val persistedLang = com.example.ui.i18n.LanguageState.getPersistedLanguageForUser(context, userId)
            val persistedTheme = com.example.ui.theme.ThemeState.getPersistedThemeModeForUser(context, userId)
            if (existingSettings == null) {
                userSettingsDao?.saveUserSettings(
                    UserSettingsEntity(
                        userId = userId,
                        language = persistedLang,
                        themeMode = persistedTheme
                    )
                )
            }

            syncAndRefreshBadges(userId, emitCelebration = false)
        } catch (e: Exception) {
            Log.w(TAG, "restoreCloudUserStateToRoom error: ${e.message}")
        }
    }

    fun getSharesCount(userId: String): Int {
        val prefs = context?.getSharedPreferences("user_engagement_prefs", Context.MODE_PRIVATE)
        val localShares = prefs?.getInt("shares_$userId", 0) ?: 0
        val cloudShares = UserStatsCloudPersistence.getSnapshot(context, userId).sharesCount
        return maxOf(localShares, cloudShares)
    }

    fun recordShareAction(userId: String): Int {
        val prefs = context?.getSharedPreferences("user_engagement_prefs", Context.MODE_PRIVATE) ?: return 0
        val newCount = getSharesCount(userId) + 1
        prefs.edit().putInt("shares_$userId", newCount).apply()
        val snap = UserStatsCloudPersistence.getSnapshot(context, userId)
        UserStatsCloudPersistence.mergeAndSaveSnapshot(
            context,
            userId,
            snap.copy(sharesCount = newCount, corisBalance = maxOf(snap.corisBalance + 5, 10 + newCount * 5))
        )
        CoroutineScope(Dispatchers.IO).launch {
            persistAndSyncUserStatsSnapshot(userId)
        }
        return newCount
    }

    suspend fun getLeagueLeaderboard(currentUser: UserEntity?): LeagueLeaderboardData = withContext(Dispatchers.IO) {
        val currentUserId = currentUser?.id ?: "student_mohamed_1"

        // Supprime tous les faux comptes de test précédemment insérés
        val fakeIds = listOf(
            "student_maimouna", "student_ibrahim", "student_fatou",
            "student_yacouba", "student_aissata", "student_abdoul", "student_salif"
        )
        fakeIds.forEach { fakeId ->
            try {
                userDao.deleteUserById(fakeId)
            } catch (_: Exception) {}
        }

        // Récupère les entrées publiques (nom, photo, classe, établissement, ville, XP réel) depuis Firestore
        val publicCloudEntries = try {
            resolvedFirebaseService?.fetchPublicLeaderboardEntriesFromFirestore() ?: emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Sync leaderboard entries error: ${e.message}")
            emptyList()
        }

        val isAdminIdOrRole: (String, String) -> Boolean = { id, role ->
            role.equals("ADMIN", ignoreCase = true) ||
                id == "admin_master_sissaogo" ||
                id.contains("admin", ignoreCase = true)
        }

        val playerById = linkedMapOf<String, LeaguePlayerSummary>()

        // 1. Vrais élèves depuis Firestore avec leur vrai totalXp distant
        publicCloudEntries
            .filter { !fakeIds.contains(it.userId) && !isAdminIdOrRole(it.userId, it.role) }
            .forEach { entry ->
                playerById[entry.userId] = LeaguePlayerSummary(
                    rank = 0,
                    userId = entry.userId,
                    fullName = entry.fullName.ifBlank { "Élève du Faso" },
                    gradeLevel = entry.gradeLevel,
                    seriesOrOption = entry.seriesOrOption,
                    schoolName = entry.schoolName,
                    city = entry.city,
                    xp = entry.totalXp.coerceAtLeast(0),
                    profilePhotoUri = entry.profilePhotoUri,
                    isCurrentUser = (entry.userId == currentUserId)
                )
            }

        // 2. Fallback/complément local pour l'utilisateur courant (et mode hors-ligne)
        val localUsers = userDao.getAllUsersDirect().filter {
            !fakeIds.contains(it.id) &&
                !isAdminIdOrRole(it.id, it.role) &&
                !it.email.contains("admin", ignoreCase = true)
        }
        val combinedLocal = if (currentUser != null &&
            !isAdminIdOrRole(currentUser.id, currentUser.role) &&
            !currentUser.email.contains("admin", ignoreCase = true) &&
            localUsers.none { it.id == currentUser.id }
        ) {
            localUsers + currentUser
        } else {
            localUsers
        }

        combinedLocal.forEach { user ->
            val readingTimeSec = readingDao.getTotalReadingTime(user.id).firstOrNull() ?: 0
            val downloads = interactionDao.getDownloadCount(user.id).firstOrNull() ?: 0
            val published = documentDao.getDocumentsByAuthor(user.id).firstOrNull()?.size ?: 0
            val readingMinutes = readingTimeSec / 60
            val localXp = ((readingMinutes / 10) * 10) + (downloads * 15) + (published * 50)
            val localCloudXp = UserStatsCloudPersistence.getSnapshot(context, user.id).totalXp
            val existingCloud = playerById[user.id]
            val xp = maxOf(localXp, localCloudXp, existingCloud?.xp ?: 0)

            playerById[user.id] = LeaguePlayerSummary(
                rank = 0,
                userId = user.id,
                fullName = user.fullName.ifBlank { existingCloud?.fullName ?: "Élève du Faso" },
                gradeLevel = user.gradeLevel.ifBlank { existingCloud?.gradeLevel.orEmpty() },
                seriesOrOption = user.seriesOrOption.ifBlank { existingCloud?.seriesOrOption.orEmpty() },
                schoolName = user.schoolName.ifBlank { existingCloud?.schoolName.orEmpty() },
                city = user.city.ifBlank { existingCloud?.city.orEmpty() },
                xp = xp,
                profilePhotoUri = user.profilePhotoUri?.takeIf { it.isNotBlank() } ?: existingCloud?.profilePhotoUri,
                isCurrentUser = (user.id == currentUserId)
            )
        }

        val summaries = playerById.values
            .sortedWith(compareByDescending<LeaguePlayerSummary> { it.xp }.thenBy { it.fullName })

        val rankedSummaries = summaries.mapIndexed { index, player ->
            val rank = index + 1
            player.copy(
                rank = rank,
                isPromoted = (rank <= 3 && summaries.size >= 4),
                isRelegated = (rank >= 38 && summaries.size >= 38)
            )
        }

        val myPlayer = rankedSummaries.find { it.isCurrentUser }
        val myRank = myPlayer?.rank ?: 1
        val myXp = myPlayer?.xp ?: 0

        val (leagueName, tier) = when {
            myXp >= 10000 -> "Ligue Diamant" to 8
            myXp >= 7500 -> "Ligue Platine" to 7
            myXp >= 5000 -> "Ligue Or" to 6
            myXp >= 3500 -> "Ligue Argent" to 5
            myXp >= 2000 -> "Ligue Bronze" to 4
            myXp >= 1000 -> "Ligue Espoir" to 3
            myXp >= 500 -> "Ligue Débutant" to 2
            else -> "Ligue des Candidats" to 1
        }

        val now = Calendar.getInstance()
        val endOfWeek = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            if (before(now)) {
                add(Calendar.WEEK_OF_YEAR, 1)
            }
        }
        val diffMillis = endOfWeek.timeInMillis - now.timeInMillis
        val days = diffMillis / (1000 * 60 * 60 * 24)
        val hours = (diffMillis / (1000 * 60 * 60)) % 24
        val timeRemainingText = "${days}j ${hours}h"

        LeagueLeaderboardData(
            leagueName = leagueName,
            currentTier = tier,
            userRank = myRank,
            totalUsers = rankedSummaries.size,
            userWeeklyXp = myXp,
            timeRemainingText = timeRemainingText,
            players = rankedSummaries
        )
    }

    val newlyUnlockedBadgeFlow = MutableStateFlow<BadgeEntity?>(null)

    fun clearNewlyUnlockedBadge() {
        newlyUnlockedBadgeFlow.value = null
    }

    fun getAllBadges(): Flow<List<BadgeEntity>> = badgeDao.getAllBadges()

    suspend fun ensureBadgesCatalog() {
        badgeDao.deleteWelcomeBadge()
        val defaultBadges = listOf(
            // Lectures (paliers plus exigeants et gratifiants)
            BadgeEntity(id = "badge_read_1", code = "FIRST_READ", title = "Premier Cap", description = "Consulter et lire 3 documents différents", iconName = "auto_stories", targetThreshold = 3),
            BadgeEntity(id = "badge_read_5", code = "READ_5", title = "Lecteur Curieux", description = "Lire 10 fiches, cours ou devoirs différents", iconName = "menu_book", targetThreshold = 10),
            BadgeEntity(id = "badge_read_15", code = "READ_15", title = "Lecteur Assidu", description = "Consulter 25 documents d'études", iconName = "school", targetThreshold = 25),
            BadgeEntity(id = "badge_read_30", code = "READ_30", title = "Savant du Faso", description = "Maîtriser 50 fiches et annales officielles", iconName = "emoji_events", targetThreshold = 50),

            // Quiz & Entraînement
            BadgeEntity(id = "badge_quiz_5", code = "QUIZ_5", title = "Esprit Vif", description = "Terminer 5 quiz pour tester vos acquis", iconName = "quiz", targetThreshold = 5),
            BadgeEntity(id = "badge_quiz_15", code = "QUIZ_15", title = "Compétiteur d'Élite", description = "Compléter 15 quiz de révision", iconName = "bolt", targetThreshold = 15),
            BadgeEntity(id = "badge_quiz_30", code = "QUIZ_30", title = "Champion des Examens", description = "Réussir 30 quiz pour préparer vos épreuves", iconName = "workspace_premium", targetThreshold = 30),

            // Téléversements & Partages
            BadgeEntity(id = "badge_upload_1", code = "FIRST_UPLOAD", title = "Premier Partage", description = "Partager 2 sujets ou documents avec la communauté", iconName = "cloud_upload", targetThreshold = 2),
            BadgeEntity(id = "badge_upload_3", code = "UPLOAD_3", title = "Contributeur Solidaire", description = "Téléverser 5 documents utiles pour vos camarades", iconName = "share", targetThreshold = 5),
            BadgeEntity(id = "badge_upload_5", code = "UPLOAD_5", title = "Pilier Communautaire", description = "Partager 10 fiches ou corrigés d'excellence", iconName = "volunteer_activism", targetThreshold = 10),

            // Temps passé sur l'application
            BadgeEntity(id = "badge_time_15m", code = "TIME_15M", title = "Échauffement Studieux", description = "Passer au moins 30 minutes à réviser", iconName = "timer", targetThreshold = 30),
            BadgeEntity(id = "badge_time_1h", code = "TIME_1H", title = "Concentration d'Or", description = "Cumuler 2 heures (120 min) d'apprentissage", iconName = "hourglass_bottom", targetThreshold = 120),
            BadgeEntity(id = "badge_time_3h", code = "TIME_3H", title = "Marathonien de l'Étude", description = "Atteindre 6 heures (360 min) de révision", iconName = "psychology", targetThreshold = 360),
            BadgeEntity(id = "badge_time_10h", code = "TIME_10H", title = "Maître du Savoir", description = "Accumuler 15 heures (900 min) d'étude sur l'app", iconName = "military_tech", targetThreshold = 900),

            // Régularité & Séries
            BadgeEntity(id = "badge_streak_3", code = "STREAK_3", title = "Discipline de Fer", description = "Étudier au moins 5 jours différents", iconName = "local_fire_department", targetThreshold = 5),
            BadgeEntity(id = "badge_streak_7", code = "STREAK_7", title = "Flamme Olympique", description = "14 jours d'assiduité scolaire exemplaire", iconName = "whatshot", targetThreshold = 14),

            // Favoris & Téléchargements
            BadgeEntity(id = "badge_fav_1", code = "FIRST_FAV", title = "Bibliothèque Choisie", description = "Ajouter 5 documents dans vos favoris", iconName = "favorite", targetThreshold = 5),
            BadgeEntity(id = "badge_dl_1", code = "FIRST_DOWNLOAD", title = "Mode Hors-Ligne", description = "Télécharger 5 documents pour réviser sans connexion", iconName = "download", targetThreshold = 5)
        )
        badgeDao.insertBadgesIgnore(defaultBadges)
        defaultBadges.forEach { badge ->
            badgeDao.updateBadgeDefinition(badge.code, badge.targetThreshold, badge.title, badge.description)
        }
    }

    suspend fun syncAndRefreshBadges(userId: String, emitCelebration: Boolean = true) = withContext(Dispatchers.IO) {
        ensureBadgesCatalog()
        badgeDao.deleteWelcomeBadge()

        val beforeUnlockedCodes = badgeDao.getAllBadgesDirect()
            .filter { it.isUnlocked }
            .map { it.code }
            .toSet()

        val readCount = readingDao.getReadDocumentsCount(userId).first()
        val totalPages = readingDao.getTotalPagesRead(userId).first() ?: 0
        val totalTimeSec = readingDao.getTotalReadingTime(userId).first() ?: 0
        val timeMinutes = (totalTimeSec / 60).coerceAtLeast(0)
        val publishedList = documentDao.getDocumentsByAuthor(userId).first()
        val publishedCount = publishedList.size

        val history = readingDao.getUserReadingHistory(userId).first()
            .filter { !it.docId.startsWith("app_study_session_") }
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

        val quizStats = try {
            studyStatsDao?.getStatsForUserDirect(userId)
        } catch (_: Exception) { null }
        val snapQuizzes = UserStatsCloudPersistence.getSnapshot(context, userId).quizzesCompleted
        val quizzesCompleted = maxOf(quizStats?.quizzesCompleted ?: 0, snapQuizzes)

        // Activate Streak Shield automatically if yesterday was missed (power cut / no data bundle)
        context?.let { ctx ->
            try {
                if (com.example.util.StreakFreezeManager.hasActiveShieldForStreak(ctx, userId)) {
                    val dayFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                    val activeDays = history.map { dayFmt.format(java.util.Date(it.lastReadTimestamp)) }.toSet()
                    val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
                    val twoDaysAgoCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -2) }
                    val yesterdayKey = dayFmt.format(yesterdayCal.time)
                    val twoDaysAgoKey = dayFmt.format(twoDaysAgoCal.time)
                    if (yesterdayKey !in activeDays && twoDaysAgoKey in activeDays) {
                        com.example.util.StreakFreezeManager.consumeOneChargeIfNeeded(ctx, userId)
                    }
                }
            } catch (_: Exception) {}
        }

        // Lectures
        badgeDao.updateBadgeProgress("FIRST_READ", readCount)
        badgeDao.updateBadgeProgress("READ_5", readCount)
        badgeDao.updateBadgeProgress("READ_10", readCount)
        badgeDao.updateBadgeProgress("READ_15", readCount)
        badgeDao.updateBadgeProgress("READ_30", readCount)
        badgeDao.updateBadgeProgress("READ_50", readCount)

        // Quiz & Entraînement
        badgeDao.updateBadgeProgress("QUIZ_5", quizzesCompleted)
        badgeDao.updateBadgeProgress("QUIZ_15", quizzesCompleted)
        badgeDao.updateBadgeProgress("QUIZ_30", quizzesCompleted)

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

        if (emitCelebration && !com.example.util.UiOverlayCoordinator.isWithinPostAuthGrace(userId)) {
            val afterBadges = badgeDao.getAllBadgesDirect()
            val newlyUnlocked = afterBadges.firstOrNull { it.isUnlocked && !beforeUnlockedCodes.contains(it.code) }
            if (newlyUnlocked != null && newlyUnlockedBadgeFlow.value == null) {
                newlyUnlockedBadgeFlow.value = newlyUnlocked
            }
        }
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
        syncAndRefreshBadges(userId, emitCelebration = false)
        persistAndSyncUserStatsSnapshot(userId, forceCloudSync = false)
    }

    fun get7DaysReadingActivity(userId: String): Flow<List<DayActivityStats>> {
        val keyFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val minCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6) }
        val minDayKey = keyFormat.format(minCal.time)
        val dailyFlow = dailyActivityDao?.observeActivitySince(userId, minDayKey) ?: flowOf(emptyList())

        return combine(readingDao.getUserReadingHistory(userId), dailyFlow) { history, dailyEntries ->
            val cal = Calendar.getInstance()
            val dayFormat = java.text.SimpleDateFormat("EEE", java.util.Locale.FRENCH)
            val dateMonthFormat = java.text.SimpleDateFormat("d MMM", java.util.Locale.FRENCH)
            val dailyByKey = dailyEntries.associateBy { it.dayKey }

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
                val legacyMinutes = (entriesForDay.sumOf { it.readingTimeSeconds.toLong() } / 60L).toInt()
                val dailyEntry = dailyByKey[key]
                val minutes = maxOf(dailyEntry?.minutesSpent ?: 0, legacyMinutes)
                val docsCount = maxOf(dailyEntry?.docsReadCount ?: 0, entriesForDay.size)

                DayActivityStats(
                    dayKey = key,
                    dayName = rawDayName,
                    dateLabel = dateLabel,
                    minutesSpent = minutes,
                    docsReadCount = docsCount,
                    isToday = key == todayKey,
                    isPeak = false,
                    quizzesCompleted = dailyEntry?.quizzesCompleted ?: 0,
                    flashcardsReviewed = dailyEntry?.flashcardsReviewed ?: 0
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
    }

    // -------------------------------------------------------------
    // NOTIFICATIONS
    // -------------------------------------------------------------
    fun getNotifications(userId: String): Flow<List<NotificationEntity>> =
        notificationDao.getNotificationsForUser(userId)

    fun getUnreadNotificationsCount(userId: String): Flow<Int> =
        notificationDao.getUnreadCount(userId)

    suspend fun markNotificationAsRead(notificationId: String) =
        notificationDao.markAsRead(notificationId)

    suspend fun markAllNotificationsAsRead(userId: String) =
        notificationDao.markAllAsRead(userId)

    suspend fun insertNotificationDirect(notification: NotificationEntity) =
        notificationDao.insertNotification(notification)

    suspend fun deleteNotification(notificationId: String) =
        notificationDao.deleteNotification(notificationId)

    suspend fun deleteAllNotificationsForUser(userId: String) =
        notificationDao.deleteAllNotificationsForUser(userId)

    suspend fun ensureInitialRealNotifications(userId: String, grade: String = "3e") = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext
        // Ne pas envoyer de notification système intempestive ("2 devoirs expirent bientôt") ni de fausses alertes à la connexion.
        // Nettoie d'éventuelles anciennes notifications fictives non lues de type "notif_hw_expire_".
        try {
            notificationDao.deleteNotification("notif_hw_expire_${userId}")
        } catch (_: Exception) {}
    }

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

            // Sync with Firestore instantly so all remote devices receive it right away
            val cloudSent = try {
                resolvedFirebaseService?.broadcastNotification(
                    targetType = targetType.uppercase(),
                    targetGrade = targetGrade,
                    targetUserId = targetUserId,
                    title = title,
                    message = message,
                    category = category,
                    targetDocId = targetDocId
                ) == true
            } catch (e: Exception) {
                Log.w(TAG, "Firestore broadcast notification sync warning: ${e.message}")
                false
            }
            if (!cloudSent) {
                return@withContext Result.failure(
                    Exception("Impossible de diffuser sur le serveur. Vérifiez votre connexion Internet.")
                )
            }

            // Determine if the current device user should receive/display this notification
            val authPrefs = context.getSharedPreferences("bibliobf_auth_prefs", Context.MODE_PRIVATE)
            val legacyPrefs = context.getSharedPreferences("bibliobf_auth", Context.MODE_PRIVATE)
            val currentSenderId = authPrefs.getString("current_user_id", null) ?: legacyPrefs.getString("current_user_id", null)
            val currentSenderUser = if (currentSenderId != null) userDao.getUserDirect(currentSenderId) else null
            val isSenderAdmin = currentSenderUser?.role.equals("ADMIN", ignoreCase = true)

            val now = System.currentTimeMillis()

            val isCurrentDeviceRecipient = !isSenderAdmin && when (targetType.uppercase()) {
                "ALL" -> true
                "GRADE" -> {
                    targetGrade.isNullOrBlank() ||
                        targetGrade.equals("Tous", ignoreCase = true) ||
                        currentSenderUser?.gradeLevel.equals(targetGrade, ignoreCase = true)
                }
                "USER" -> {
                    !targetUserId.isNullOrBlank() && currentSenderId == targetUserId
                }
                else -> false
            }

            // Only insert into local DB and show system notification if the current logged-in user is an intended recipient
            if (isCurrentDeviceRecipient && currentSenderId != null && !com.example.util.AdminPopupManager.isAdminPopupCategory(category)) {
                val notifEntity = NotificationEntity(
                    id = "notif_admin_${System.currentTimeMillis()}_${currentSenderId.takeLast(6)}",
                    userId = currentSenderId,
                    title = title,
                    message = message,
                    timestamp = now,
                    type = category,
                    targetDocId = targetDocId,
                    isRead = false
                )
                notificationDao.insertNotification(notifEntity)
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

            Result.success(if (recipients.isNotEmpty()) recipients.size else 1)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send admin notification", e)
            Result.failure(e)
        }
    }

    suspend fun syncBroadcastNotifications(context: Context, user: UserEntity?): Int = withContext(Dispatchers.IO) {
        try {
            val userGrade = user?.gradeLevel
            val userId = user?.id
            val mergedById = LinkedHashMap<String, org.json.JSONObject>()

            // 1) Primary: Cloudflare D1 (/notifications-db) — instant admin broadcasts & USER targeting
            val d1Notifs = runCatching {
                com.example.data.remote.CloudflareD1AuthClient.fetchNotifications(userGrade, userId)
            }.getOrNull()
            d1Notifs?.forEach { item ->
                val id = item.optString("id").trim()
                if (id.isNotBlank()) mergedById[id] = item
            }

            // 2) Secondary: static GitHub / Cloudflare notifications.json (if D1 unreachable or empty)
            if (d1Notifs == null || mergedById.isEmpty()) {
                val staticResult = com.example.data.remote.GitHubNotificationsClient.fetchGlobalNotifications(
                    context = context,
                    userGrade = userGrade,
                    userId = userId
                )
                if (staticResult.succeeded && !staticResult.notModified) {
                    staticResult.items.forEach { item ->
                        val id = item.optString("id").trim()
                        if (id.isNotBlank() && !mergedById.containsKey(id)) mergedById[id] = item
                    }
                }
            }

            // 3) Fallback only if D1 failed completely
            if (d1Notifs == null && mergedById.isEmpty()) {
                resolvedFirebaseService?.fetchBroadcastNotifications(userGrade, userId)?.forEach { item ->
                    val id = item.optString("id").trim()
                    if (id.isNotBlank() && !mergedById.containsKey(id)) mergedById[id] = item
                }
            }

            val cloudNotifs = mergedById.values.toList()
            var newCount = 0

            for (item in cloudNotifs) {
                val notifId = item.optString("id")

                if (notifId.isNotBlank()) {
                    val targetUserId = userId ?: "device_guest"
                    val scopedRowId = "${targetUserId}_$notifId"
                    val title = item.optString("title", "Nouvelle notification")
                    val message = item.optString("message", "")
                    val category = item.optString("category", "SYSTEM")
                    val targetDocId = item.optString("target_doc_id").takeIf { it.isNotBlank() }
                    val createdAt = item.optLong("created_at", System.currentTimeMillis())
                    val isPreInstall = SmartNotificationManager.isPreInstallTimestamp(context, createdAt)
                    val isAdminPopup = com.example.util.AdminPopupManager.isAdminPopupCategory(category)

                    if (isAdminPopup) {
                        if (!isPreInstall && !user?.role.equals("ADMIN", ignoreCase = true)) {
                            com.example.util.AdminPopupManager.enqueueIfNotDismissed(
                                context = context,
                                popup = com.example.util.AdminBroadcastPopup(
                                    id = notifId,
                                    title = title,
                                    message = message,
                                    style = com.example.util.AdminPopupManager.extractStyle(category),
                                    targetDocId = targetDocId,
                                    createdAt = createdAt
                                ),
                                userId = userId
                            )
                        }
                    }

                    val existing = notificationDao.getNotificationById(targetUserId, scopedRowId)
                        ?: notificationDao.getNotificationById(targetUserId, notifId)
                    if (existing == null) {
                        val entity = NotificationEntity(
                            id = scopedRowId,
                            userId = targetUserId,
                            title = title,
                            message = message,
                            timestamp = createdAt,
                            type = if (isAdminPopup) com.example.util.AdminPopupManager.extractStyle(category) else category,
                            targetDocId = targetDocId,
                            isRead = isPreInstall
                        )
                        notificationDao.insertNotification(entity)

                        if (isPreInstall) {
                            NotificationManagerHelper.markNotificationAsShownOnDevice(context, notifId)
                        } else {
                            newCount++
                            val alreadyShownOnDevice = NotificationManagerHelper.hasNotificationBeenShownOnDevice(context, notifId)
                            if (!alreadyShownOnDevice) {
                                if (isAdminPopup) {
                                    if (!com.example.util.AppForegroundTracker.isInForeground) {
                                        NotificationManagerHelper.sendSystemNotification(
                                            context = context,
                                            uniqueId = notifId,
                                            title = title,
                                            message = message,
                                            category = com.example.util.AdminPopupManager.extractStyle(category),
                                            targetDocId = targetDocId
                                        )
                                    } else {
                                        NotificationManagerHelper.markNotificationAsShownOnDevice(context, notifId)
                                    }
                                } else {
                                    NotificationManagerHelper.deliverNotification(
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
        resolvedFirebaseService?.deleteDocumentFromFirestore(docId)
        documentDao.deleteDocumentById(docId)
    }

    suspend fun adminImportSingleDocument(doc: DocumentEntity, pdfBytes: ByteArray? = null, context: Context? = null) = withContext(Dispatchers.IO) {
        if (context != null && pdfBytes != null && pdfBytes.isNotEmpty()) {
            PdfStorageManager.saveLocalPdfBytes(context, doc.id, pdfBytes)
        }
        documentDao.insertDocument(doc)
        reconcilePendingRequestsWithDocuments(listOf(doc))
        resolvedFirebaseService?.syncDocumentToFirestore(doc)
    }

    suspend fun adminToggleHide(docId: String, hide: Boolean) = withContext(Dispatchers.IO) {
        documentDao.toggleHideDocument(docId, hide)
        val doc = documentDao.getDocumentByIdDirect(docId)
        if (doc != null) {
            val hiddenDoc = doc.copy(isHidden = hide)
            resolvedFirebaseService?.syncDocumentToFirestore(hiddenDoc)
        }
    }

    /**
     * Reports a permanently inaccessible/corrupt document to Admin (/app-errors),
     * hides it locally so the student stops seeing a broken card, and propagates
     * the hide globally when executed by an ADMIN account.
     */
    suspend fun reportAndAutoHideBrokenDocument(
        doc: DocumentEntity,
        reason: String,
        httpCode: Int = 0,
        userId: String? = null,
        screen: String = "PdfReader"
    ) = withContext(Dispatchers.IO) {
        if (doc.id.isBlank()) return@withContext
        val appCtx = context?.applicationContext
        val user = if (!userId.isNullOrBlank()) userDao.getUserDirect(userId) else null
        val isAdminUser = user?.role.equals("ADMIN", ignoreCase = true)

        // Hide immediately locally so the broken card disappears for this user
        runCatching { documentDao.toggleHideDocument(doc.id, true) }

        // If an admin opens a dead document, hide it globally across all devices
        if (isAdminUser) {
            runCatching {
                val hiddenDoc = doc.copy(isHidden = true)
                resolvedFirebaseService?.syncDocumentToFirestore(hiddenDoc)
            }
        }

        if (appCtx != null) {
            val codeTag = if (httpCode > 0) " (HTTP $httpCode)" else ""
            val autoHideNote = if (isAdminUser) "Masqué automatiquement (local + global admin)." else "Masqué localement sur l'appareil."
            com.example.util.AppErrorReporter.reportNonFatal(
                context = appCtx,
                category = "DOCUMENT",
                title = "Document inaccessible$codeTag : ${reason.take(120)}",
                details = "docId=${doc.id}\npdfUrl=${doc.pdfUrl ?: "null"}\n$autoHideNote",
                docId = doc.id,
                docTitle = doc.title,
                screen = screen,
                userId = user?.id.orEmpty(),
                userName = user?.fullName.orEmpty(),
                userGrade = user?.gradeLevel.orEmpty().ifBlank { doc.gradeLevel }
            )
        }
    }

    suspend fun adminUpdateDocument(
        doc: DocumentEntity,
        pendingCorrections: List<PendingCorrectionUpload> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val finalDoc = if (pendingCorrections.isNotEmpty()) {
            val existingItems = CorrectionJsonHelper.parseCorrections(doc.correctionsJson)
            val newJson = processPendingCorrections(
                appContext = context,
                docId = doc.id,
                corrections = pendingCorrections,
                startIndex = existingItems.size
            )
            val newlyParsed = CorrectionJsonHelper.parseCorrections(newJson)
            val combined = existingItems + newlyParsed
            doc.copy(
                correctionsJson = if (combined.isEmpty()) null else CorrectionJsonHelper.serializeCorrections(combined)
            )
        } else {
            doc
        }
        documentDao.updateDocument(finalDoc)
        resolvedFirebaseService?.syncDocumentToFirestore(finalDoc)
    }

    suspend fun getUserByIdDirect(userId: String): UserEntity? = withContext(Dispatchers.IO) {
        if (userId.isBlank()) null else userDao.getUserDirect(userId)
    }

    suspend fun adminUpdateDocumentCoverUrl(docId: String, coverUrl: String): Boolean = withContext(Dispatchers.IO) {
        if (docId.isBlank() || coverUrl.isBlank()) return@withContext false
        documentDao.updateDocumentCoverUrl(docId, coverUrl)
        resolvedFirebaseService?.updateDocumentCoverUrl(docId, coverUrl) ?: true
    }

    suspend fun adminVerifyAndReclassify(docId: String, grade: String, subject: String, docType: String, title: String) = withContext(Dispatchers.IO) {
        documentDao.verifyAndReclassifyDocument(docId, grade, subject, docType, title)
        val updated = documentDao.getDocumentByIdDirect(docId)
        if (updated != null) {
            resolvedFirebaseService?.syncDocumentToFirestore(updated)
        }
    }

    suspend fun adminDismissReport(reportId: String) {
        interactionDao.updateReportStatus(reportId, "DISMISSED")
    }

    suspend fun adminResolveReport(reportId: String, docId: String, deleteDoc: Boolean) = withContext(Dispatchers.IO) {
        interactionDao.updateReportStatus(reportId, "RESOLVED")
        if (deleteDoc) {
            resolvedFirebaseService?.deleteDocumentFromFirestore(docId)
            documentDao.deleteDocumentById(docId)
        }
    }

    suspend fun syncUsersFromCloud(): List<UserEntity> = withContext(Dispatchers.IO) {
        val d1Profiles = try {
            val ctx = context
            if (ctx != null) com.example.data.remote.CloudflareD1AuthClient.fetchAdminUsers(ctx)
            else emptyList()
        } catch (_: Throwable) { emptyList() }
        val cloudProfiles: List<UserEntity> = if (d1Profiles.isNotEmpty()) {
            d1Profiles
        } else {
            resolvedFirebaseService?.fetchAllUsersFromFirestore() ?: emptyList()
        }
        if (cloudProfiles.isNotEmpty()) {
            userDao.insertUsers(cloudProfiles)
        }
        userDao.getAllUsersDirect()
    }

    suspend fun adminDeleteUser(userId: String) = withContext(Dispatchers.IO) {
        userDao.deleteUserById(userId)
        try {
            com.example.data.remote.CloudflareD1AuthClient.deleteUser(userId)
        } catch (_: Throwable) {}
        try {
            resolvedFirebaseService?.deleteUserFromFirestore(userId)
        } catch (_: Throwable) {}
    }

    suspend fun adminUpdateStudent(user: UserEntity) = withContext(Dispatchers.IO) {
        userDao.updateUser(user)
        try {
            val ctx = context
            if (ctx != null) com.example.data.remote.CloudflareD1AuthClient.syncUserProfile(ctx, user)
        } catch (_: Throwable) {}
        try {
            resolvedFirebaseService?.syncUserToFirestore(user)
        } catch (_: Throwable) {}
    }

    suspend fun checkDuplicate(title: String): DocumentEntity? {
        return documentDao.findDuplicateByTitle(title)
    }

    suspend fun adminMassImport(documents: List<DocumentEntity>) = withContext(Dispatchers.IO) {
        documentDao.insertDocuments(documents)
        for (doc in documents) {
            resolvedFirebaseService?.syncDocumentToFirestore(doc)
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
                val fileBytes = if (item.fileBytes.isNotEmpty()) {
                    item.fileBytes
                } else if (item.sourceUri != null) {
                    PdfStorageManager.readUriBytesBounded(context, item.sourceUri).getOrElse { ByteArray(0) }
                } else {
                    ByteArray(0)
                }

                // 1. Compute exact page count from real PDF
                val realPages = if (fileBytes.isNotEmpty()) {
                    PdfThumbnailHelper.getExactPageCount(context, fileBytes)
                } else item.pageCount.coerceAtLeast(1)

                // 2. Extract first page WebP thumbnail directly from the PDF file (Page 1)
                var coverUrl: String? = null
                var remotePdfUrl: String? = null

                if (fileBytes.isNotEmpty()) {
                    val thumbBytes = PdfThumbnailHelper.extractFirstPageWebp(context, docId, fileBytes)
                    if (thumbBytes != null && thumbBytes.isNotEmpty() && resolvedFirebaseService != null) {
                        val thumbResult = resolvedFirebaseService?.uploadThumbnailImage(docId, thumbBytes)
                        if (thumbResult?.isSuccess == true) {
                            coverUrl = thumbResult.getOrNull()
                        }
                    }

                    // 3. Upload raw PDF to Firebase Storage
                    if (resolvedFirebaseService != null) {
                        try {
                            val uploadResult = resolvedFirebaseService?.uploadDocumentPdf(docId, fileBytes)
                            if (uploadResult?.isSuccess == true) {
                                remotePdfUrl = uploadResult.getOrNull()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Erreur upload PDF batch item: ${e.message}")
                        }
                    }

                    // 4. Save local PDF file to app storage
                    PdfStorageManager.saveLocalPdfBytes(context, docId, fileBytes)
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
                    authorName = item.author.ifBlank { "Mhd Sissaogo" },
                    authorId = if (item.author.contains("sissaogo", ignoreCase = true) || item.author.contains("admin", ignoreCase = true)) "admin_master_sissaogo" else "author_${item.author.lowercase().replace(" ", "_")}",
                    downloadCount = 0,
                    readCount = 0,
                    rating = 0.0f,
                    pageCount = realPages,
                    fileSizeFormatted = item.fileSizeFormatted,
                    isVerifiedByAdmin = true,
                    isHidden = false,
                    publicationDateMillis = System.currentTimeMillis(),
                    contentKeywords = "${item.title} ${item.subject} ${item.gradeLevel} ${item.docType} ${item.category}",
                    pdfSamplePagesJson = org.json.JSONArray().apply {
                        put(org.json.JSONObject().apply {
                            put("pageNumber", 1)
                            put("sectionHeader", "${item.subject} • ${item.gradeLevel}")
                            put("title", item.title.trim())
                            put("textBody", "Document PDF original vérifié.")
                            put("exercises", org.json.JSONArray())
                            put("notesFooter", "BiblioBF")
                        })
                    }.toString(),
                    pdfUrl = remotePdfUrl,
                    coverUrl = coverUrl
                )

                documentDao.insertDocument(doc)
                resolvedFirebaseService?.syncDocumentToFirestore(doc)
                successCount++
            } catch (e: Exception) {
                Log.e(TAG, "Erreur import massif pour ${item.title}: ${e.message}")
            }
        }
        successCount
    }

    suspend fun importSharedExternalDocuments(
        context: Context,
        items: List<AdminBatchPdfItem>,
        uploaderId: String,
        uploaderName: String,
        isAdmin: Boolean,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        var successCount = 0
        val total = items.size

        for ((index, item) in items.withIndex()) {
            try {
                onProgress(index + 1, total, item.title)

                val randomSuffix = (1000..9999).random()
                val docId = "doc_shared_${System.currentTimeMillis()}_$randomSuffix"
                val fileBytes = if (item.fileBytes.isNotEmpty()) {
                    item.fileBytes
                } else if (item.sourceUri != null) {
                    PdfStorageManager.readUriBytesBounded(context, item.sourceUri).getOrElse { ByteArray(0) }
                } else {
                    ByteArray(0)
                }

                val realPages = if (fileBytes.isNotEmpty()) {
                    PdfThumbnailHelper.getExactPageCount(context, fileBytes)
                } else item.pageCount.coerceAtLeast(1)

                var coverUrl: String? = null
                var remotePdfUrl: String? = null

                if (fileBytes.isNotEmpty()) {
                    val thumbBytes = PdfThumbnailHelper.extractFirstPageWebp(context, docId, fileBytes)
                    if (thumbBytes != null && thumbBytes.isNotEmpty() && resolvedFirebaseService != null) {
                        val thumbResult = resolvedFirebaseService?.uploadThumbnailImage(docId, thumbBytes)
                        if (thumbResult?.isSuccess == true) {
                            coverUrl = thumbResult.getOrNull()
                        }
                    }

                    if (resolvedFirebaseService != null) {
                        try {
                            val uploadResult = resolvedFirebaseService?.uploadDocumentPdf(docId, fileBytes)
                            if (uploadResult?.isSuccess == true) {
                                remotePdfUrl = uploadResult.getOrNull()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Erreur upload PDF externe: ${e.message}")
                        }
                    }

                    PdfStorageManager.saveLocalPdfBytes(context, docId, fileBytes)
                }

                val isNovel = item.docType.equals("Roman", ignoreCase = true) || item.category.contains("Roman", ignoreCase = true)
                val finalAuthor = if (item.author.isNotBlank()) item.author else (if (isAdmin) "Mhd Sissaogo" else uploaderName)

                val doc = DocumentEntity(
                    id = docId,
                    title = item.title.trim(),
                    description = item.description.ifBlank {
                        if (isNovel) "Roman ${item.category} partagé et disponible sur BiblioBF."
                        else "Document scolaire certifié sur BiblioBF."
                    },
                    subject = item.subject.trim(),
                    gradeLevel = item.gradeLevel.trim(),
                    docType = item.docType.trim(),
                    category = item.category.trim(),
                    year = item.year,
                    sessionTour = "1er Tour",
                    authorName = finalAuthor,
                    authorId = if (isAdmin) "admin_master_sissaogo" else uploaderId,
                    downloadCount = 0,
                    readCount = 0,
                    rating = 0.0f,
                    pageCount = realPages,
                    fileSizeFormatted = item.fileSizeFormatted,
                    isVerifiedByAdmin = isAdmin,
                    isHidden = false,
                    publicationDateMillis = System.currentTimeMillis(),
                    contentKeywords = "${item.title} ${item.subject} ${item.gradeLevel} ${item.docType} ${item.category} $finalAuthor",
                    pdfSamplePagesJson = org.json.JSONArray().apply {
                        put(org.json.JSONObject().apply {
                            put("pageNumber", 1)
                            put("sectionHeader", "${item.subject} • ${item.gradeLevel}")
                            put("title", item.title.trim())
                            put("textBody", "Document PDF original vérifié.")
                            put("exercises", org.json.JSONArray())
                            put("notesFooter", "BiblioBF")
                        })
                    }.toString(),
                    pdfUrl = remotePdfUrl,
                    coverUrl = coverUrl
                )

                documentDao.insertDocument(doc)
                resolvedFirebaseService?.syncDocumentToFirestore(doc)
                successCount++
            } catch (e: Exception) {
                Log.e(TAG, "Erreur importation document externe pour ${item.title}: ${e.message}")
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

        // Update or create the session with readable title/preview (never leak action markers)
        val readableText = com.example.util.AiCorrectionPromptHelper.formatReadableText(text)
        val titleClean = if (!sessionTitle.isNullOrBlank()) {
            com.example.util.AiCorrectionPromptHelper.formatReadableText(sessionTitle).take(60)
        } else {
            readableText.take(60).replace("\n", " ").trim()
        }

        val session = ChatSessionEntity(
            id = sessionId,
            userId = userId,
            title = titleClean,
            previewText = readableText.take(120).replace("\n", " ").trim(),
            updatedAt = now,
            messageCount = 1
        )
        chatMessageDao.insertSession(session)
    }

    suspend fun updateChatMessageText(messageId: String, newText: String) = withContext(Dispatchers.IO) {
        chatMessageDao.updateMessageText(messageId, newText)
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

    fun getStudentDocumentRequests(studentId: String): Flow<List<DocumentRequestEntity>> =
        documentRequestDao?.getRequestsForStudent(studentId) ?: flowOf(emptyList())

    suspend fun reconcilePendingRequestsWithDocuments(docs: List<DocumentEntity>) = withContext(Dispatchers.IO) {
        if (docs.isEmpty()) return@withContext
        val pending = documentRequestDao?.getAllRequestsDirect()?.filter { it.status == "PENDING" } ?: return@withContext
        if (pending.isEmpty()) return@withContext
        for (req in pending) {
            val tokens = req.queryTitle.trim().lowercase()
                .split(Regex("\\s+"))
                .filter { it.length >= 3 }
            if (tokens.isEmpty()) continue
            val matchedDoc = docs.firstOrNull { doc ->
                val haystack = "${doc.title} ${doc.subject} ${doc.gradeLevel} ${doc.contentKeywords}".lowercase()
                tokens.count { haystack.contains(it) } >= maxOf(1, (tokens.size + 1) / 2)
            }
            if (matchedDoc != null) {
                fulfillDocumentRequest(req.id, matchedDoc.id, matchedDoc.title)
            }
        }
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
            val remoteComments = resolvedFirebaseService?.fetchDocumentComments(docId) ?: emptyList()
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

        // Sync to Firestore in background coroutine
        launch {
            try {
                resolvedFirebaseService?.postDocumentComment(comment)
            } catch (e: Exception) {
                Log.w(TAG, "Error syncing comment to Firestore: ${e.message}")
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

    suspend fun deleteDocumentComment(commentId: String, requesterUserId: String? = null) = withContext(Dispatchers.IO) {
        documentCommentDao?.deleteComment(commentId)
        launch {
            try {
                resolvedFirebaseService?.deleteDocumentComment(commentId, requesterUserId)
            } catch (e: Exception) {
                Log.w(TAG, "Error deleting comment from cloud: ${e.message}")
            }
        }
    }

    // -------------------------------------------------------------
    // EDUCATIONAL VIDEOS (ÉCOLES AU BURKINA & CURRICULUM)
    // -------------------------------------------------------------
    fun getAllEducationalVideos(): Flow<List<EducationalVideoEntity>> {
        return educationalVideoDao?.getAllVideos() ?: flowOf(emptyList())
    }

    fun getEducationalVideosByGrade(grade: String): Flow<List<EducationalVideoEntity>> {
        return educationalVideoDao?.getVideosByGrade(grade) ?: flowOf(emptyList())
    }

    fun getEducationalVideosBySubject(subject: String): Flow<List<EducationalVideoEntity>> {
        return educationalVideoDao?.getVideosBySubject(subject) ?: flowOf(emptyList())
    }

    fun getEducationalVideosByGradeAndSubject(grade: String, subject: String): Flow<List<EducationalVideoEntity>> {
        return educationalVideoDao?.getVideosByGradeAndSubject(grade, subject) ?: flowOf(emptyList())
    }

    fun searchEducationalVideos(query: String): Flow<List<EducationalVideoEntity>> {
        return educationalVideoDao?.searchVideos(query) ?: flowOf(emptyList())
    }

    suspend fun searchEducationalVideosDirect(query: String, limit: Int = 5): List<EducationalVideoEntity> = withContext(Dispatchers.IO) {
        educationalVideoDao?.searchVideosDirect(query, limit) ?: emptyList()
    }

    fun getEducationalVideoById(id: String): Flow<EducationalVideoEntity?> {
        return educationalVideoDao?.getVideoById(id) ?: flowOf(null)
    }

    suspend fun insertEducationalVideo(video: EducationalVideoEntity) = withContext(Dispatchers.IO) {
        educationalVideoDao?.insertVideo(video)
    }

    suspend fun insertEducationalVideos(videos: List<EducationalVideoEntity>) = withContext(Dispatchers.IO) {
        educationalVideoDao?.insertVideos(videos)
    }

    suspend fun incrementVideoViewCount(id: String) = withContext(Dispatchers.IO) {
        educationalVideoDao?.incrementViewCount(id)
    }

    suspend fun getEducationalVideoCount(): Int = withContext(Dispatchers.IO) {
        educationalVideoDao?.getVideoCount() ?: 0
    }

    // -------------------------------------------------------------
    // QUIZZES & ASSESSMENT
    // -------------------------------------------------------------
    fun getAllQuizzes(): Flow<List<QuizEntity>> {
        return quizDao?.getAllQuizzes() ?: flowOf(emptyList())
    }

    fun getQuizzesByGrade(grade: String): Flow<List<QuizEntity>> {
        return quizDao?.getQuizzesByGrade(grade) ?: flowOf(emptyList())
    }

    fun getQuizzesBySource(sourceId: String): Flow<List<QuizEntity>> {
        return quizDao?.getQuizzesBySource(sourceId) ?: flowOf(emptyList())
    }

    fun getQuizById(id: String): Flow<QuizEntity?> {
        return quizDao?.getQuizById(id) ?: flowOf(null)
    }

    suspend fun getQuizByIdDirect(id: String): QuizEntity? = withContext(Dispatchers.IO) {
        quizDao?.getQuizByIdDirect(id)
    }

    fun getQuestionsForQuiz(quizId: String): Flow<List<QuizQuestionEntity>> {
        return quizDao?.getQuestionsForQuiz(quizId) ?: flowOf(emptyList())
    }

    suspend fun getQuestionsForQuizDirect(quizId: String): List<QuizQuestionEntity> = withContext(Dispatchers.IO) {
        quizDao?.getQuestionsForQuizDirect(quizId) ?: emptyList()
    }

    suspend fun saveQuizWithQuestions(quiz: QuizEntity, questions: List<QuizQuestionEntity>) = withContext(Dispatchers.IO) {
        quizDao?.insertQuiz(quiz)
        quizDao?.insertQuestions(questions)
    }

    suspend fun recordQuizAttempt(userId: String, quizId: String, score: Int, totalQuestions: Int, elapsedSeconds: Int = 60) = withContext(Dispatchers.IO) {
        quizDao?.recordQuizAttempt(quizId, score)
        ensureStudyStats(userId)
        studyStatsDao?.recordQuizCompleted(userId, totalQuestions, score)
        recordDailyStudyActivity(
            userId = userId,
            addedSeconds = elapsedSeconds.coerceAtLeast(60),
            quizzesDelta = 1
        )
        persistAndSyncUserStatsSnapshot(userId)
    }

    // -------------------------------------------------------------
    // FLASHCARD DECKS
    // -------------------------------------------------------------
    fun getAllFlashcardDecks(): Flow<List<FlashcardDeckEntity>> {
        return flashcardDao?.getAllDecks() ?: flowOf(emptyList())
    }

    fun getFlashcardDecksByGrade(grade: String): Flow<List<FlashcardDeckEntity>> {
        return flashcardDao?.getDecksByGrade(grade) ?: flowOf(emptyList())
    }

    fun getFlashcardDecksBySource(sourceId: String): Flow<List<FlashcardDeckEntity>> {
        return flashcardDao?.getDecksBySource(sourceId) ?: flowOf(emptyList())
    }

    fun getFlashcardDeckById(id: String): Flow<FlashcardDeckEntity?> {
        return flashcardDao?.getDeckById(id) ?: flowOf(null)
    }

    fun getItemsForFlashcardDeck(deckId: String): Flow<List<FlashcardItemEntity>> {
        return flashcardDao?.getItemsForDeck(deckId) ?: flowOf(emptyList())
    }

    suspend fun getItemsForFlashcardDeckDirect(deckId: String): List<FlashcardItemEntity> = withContext(Dispatchers.IO) {
        flashcardDao?.getItemsForDeckDirect(deckId) ?: emptyList()
    }

    suspend fun saveDeckWithItems(deck: FlashcardDeckEntity, items: List<FlashcardItemEntity>) = withContext(Dispatchers.IO) {
        flashcardDao?.insertDeck(deck)
        flashcardDao?.insertItems(items)
    }

    suspend fun updateFlashcardMastery(userId: String, deckId: String, itemId: String, isMastered: Boolean) = withContext(Dispatchers.IO) {
        flashcardDao?.updateItemMastery(itemId, isMastered)
        val items = flashcardDao?.getItemsForDeckDirect(deckId) ?: emptyList()
        val masteredCount = items.count { it.isMastered }
        flashcardDao?.updateDeckCounts(deckId, items.size, masteredCount)
        ensureStudyStats(userId)
        val delta = if (isMastered) 1 else -1
        studyStatsDao?.updateMasteredCards(userId, delta)
        if (isMastered) {
            recordDailyStudyActivity(
                userId = userId,
                addedSeconds = 30,
                flashcardsDelta = 1
            )
        }
        persistAndSyncUserStatsSnapshot(userId)
    }

    // -------------------------------------------------------------
    // STUDY STATS (FOR PROFILE SCREEN)
    // -------------------------------------------------------------
    fun getStudyStats(userId: String): Flow<StudyStatsEntity?> {
        return studyStatsDao?.getStatsForUser(userId) ?: flowOf(null)
    }

    suspend fun getStudyStatsDirect(userId: String): StudyStatsEntity? = withContext(Dispatchers.IO) {
        studyStatsDao?.getStatsForUserDirect(userId)
    }

    suspend fun ensureStudyStats(userId: String): StudyStatsEntity = withContext(Dispatchers.IO) {
        val existing = studyStatsDao?.getStatsForUserDirect(userId)
        if (existing != null) {
            existing
        } else {
            val fresh = StudyStatsEntity(userId = userId)
            studyStatsDao?.insertOrUpdateStats(fresh)
            fresh
        }
    }

    // -------------------------------------------------------------
    // ASTUCES (RÉVISION, MÉTHODES, EXAMENS)
    // -------------------------------------------------------------
    fun getAllAstuces(): Flow<List<AstuceEntity>> {
        return astuceDao?.getAllAstuces() ?: flowOf(emptyList())
    }

    suspend fun getAllAstucesDirect(): List<AstuceEntity> = withContext(Dispatchers.IO) {
        astuceDao?.getAllAstucesDirect() ?: emptyList()
    }

    fun getAstuceById(id: String): Flow<AstuceEntity?> {
        return astuceDao?.getAstuceById(id) ?: flowOf(null)
    }

    suspend fun getAstuceByIdDirect(id: String): AstuceEntity? = withContext(Dispatchers.IO) {
        astuceDao?.getAstuceByIdDirect(id)
    }

    suspend fun saveAstuce(astuce: AstuceEntity) = withContext(Dispatchers.IO) {
        astuceDao?.insertAstuce(astuce)
    }

    suspend fun deleteAstuce(id: String) = withContext(Dispatchers.IO) {
        astuceDao?.deleteAstuceById(id)
    }

    suspend fun toggleAstuceFavorite(id: String, isFav: Boolean) = withContext(Dispatchers.IO) {
        astuceDao?.updateFavorite(id, isFav)
    }

    // -------------------------------------------------------------
    // DELETE FLASHCARDS & QUIZZES (ADMIN MANAGEMENT)
    // -------------------------------------------------------------
    suspend fun deleteFlashcardDeck(deckId: String) = withContext(Dispatchers.IO) {
        flashcardDao?.deleteItemsForDeck(deckId)
        flashcardDao?.deleteDeckById(deckId)
    }

    suspend fun deleteQuiz(quizId: String) = withContext(Dispatchers.IO) {
        quizDao?.deleteQuestionsForQuiz(quizId)
        quizDao?.deleteQuizById(quizId)
    }

    // -------------------------------------------------------------
    // BULK JSON IMPORTERS (FOR ADMIN / EXTERNAL DATA SEEDING)
    // -------------------------------------------------------------
    suspend fun importAstucesFromJson(jsonString: String): Int = withContext(Dispatchers.IO) {
        try {
            val jsonArray = org.json.JSONArray(jsonString.trim())
            val astuces = mutableListOf<AstuceEntity>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val astuce = AstuceEntity(
                    id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                    title = obj.getString("title"),
                    subtitle = obj.optString("subtitle", ""),
                    category = obj.optString("category", "Révision"),
                    gradeLevel = obj.optString("gradeLevel", "Tous"),
                    readingTimeMinutes = obj.optInt("readingTimeMinutes", 3),
                    difficultyLevel = obj.optString("difficultyLevel", "Facile"),
                    thumbnailUri = obj.optString("thumbnailUri", null),
                    pdfUri = obj.optString("pdfUri", null),
                    contentSummary = obj.optString("contentSummary", ""),
                    keyPointsJson = obj.optString("keyPointsJson", "[]"),
                    stepsJson = obj.optString("stepsJson", "[]"),
                    bonusTip = obj.optString("bonusTip", "")
                )
                astuces.add(astuce)
            }
            if (astuces.isNotEmpty()) {
                astuceDao?.insertAstuces(astuces)
            }
            astuces.size
        } catch (e: Exception) {
            android.util.Log.e("BibliobfRepository", "Erreur importAstucesFromJson: ${e.message}")
            0
        }
    }

    suspend fun importFlashcardsFromJson(jsonString: String): Int = withContext(Dispatchers.IO) {
        try {
            val jsonArray = org.json.JSONArray(jsonString.trim())
            var count = 0
            for (i in 0 until jsonArray.length()) {
                val deckObj = jsonArray.getJSONObject(i)
                val deckId = deckObj.optString("id", java.util.UUID.randomUUID().toString())
                val itemsArray = deckObj.optJSONArray("items") ?: org.json.JSONArray()
                val items = mutableListOf<FlashcardItemEntity>()
                for (j in 0 until itemsArray.length()) {
                    val itemObj = itemsArray.getJSONObject(j)
                    items.add(
                        FlashcardItemEntity(
                            id = itemObj.optString("id", java.util.UUID.randomUUID().toString()),
                            deckId = deckId,
                            question = itemObj.getString("question"),
                            answer = itemObj.getString("answer"),
                            isMastered = itemObj.optBoolean("isMastered", false)
                        )
                    )
                }
                val deck = FlashcardDeckEntity(
                    id = deckId,
                    title = deckObj.getString("title"),
                    gradeLevel = deckObj.optString("gradeLevel", "3e"),
                    subject = deckObj.optString("subject", "Mathématiques"),
                    cardCount = items.size,
                    masteredCount = 0
                )
                saveDeckWithItems(deck, items)
                count++
            }
            count
        } catch (e: Exception) {
            android.util.Log.e("BibliobfRepository", "Erreur importFlashcardsFromJson: ${e.message}")
            0
        }
    }

    suspend fun importQuizzesFromJson(jsonString: String): Int = withContext(Dispatchers.IO) {
        try {
            val jsonArray = org.json.JSONArray(jsonString.trim())
            var count = 0
            for (i in 0 until jsonArray.length()) {
                val quizObj = jsonArray.getJSONObject(i)
                val quizId = quizObj.optString("id", java.util.UUID.randomUUID().toString())
                val questionsArray = quizObj.optJSONArray("questions") ?: org.json.JSONArray()
                val questions = mutableListOf<QuizQuestionEntity>()
                for (j in 0 until questionsArray.length()) {
                    val qObj = questionsArray.getJSONObject(j)
                    questions.add(
                        QuizQuestionEntity(
                            id = qObj.optString("id", java.util.UUID.randomUUID().toString()),
                            quizId = quizId,
                            questionText = qObj.getString("questionText"),
                            optionA = qObj.getString("optionA"),
                            optionB = qObj.getString("optionB"),
                            optionC = qObj.getString("optionC"),
                            optionD = qObj.getString("optionD"),
                            correctOptionIndex = qObj.getInt("correctOptionIndex"),
                            explanation = qObj.optString("explanation", "")
                        )
                    )
                }
                val quiz = QuizEntity(
                    id = quizId,
                    title = quizObj.getString("title"),
                    gradeLevel = quizObj.optString("gradeLevel", "3e"),
                    subject = quizObj.optString("subject", "Mathématiques"),
                    totalQuestions = questions.size
                )
                saveQuizWithQuestions(quiz, questions)
                count++
            }
            count
        } catch (e: Exception) {
            android.util.Log.e("BibliobfRepository", "Erreur importQuizzesFromJson: ${e.message}")
            0
        }
    }

    fun analyzeEducationalPackageJson(jsonString: String): EducationalPackageImportResult {
        val trimmed = jsonString.trim()
        if (trimmed.isBlank()) {
            return EducationalPackageImportResult(errorMessage = "Le fichier JSON est vide.")
        }
        try {
            if (trimmed.startsWith("{")) {
                val root = org.json.JSONObject(trimmed)
                val meta = root.optJSONObject("metadata")
                val metaTitle = meta?.optString("title") ?: root.optString("title", null)
                val metaSubject = meta?.optString("subject") ?: root.optString("subject", null)
                val metaGrade = meta?.optString("gradeLevel") ?: root.optString("gradeLevel", null)
                val metaSource = meta?.optString("sourceDocument") ?: root.optString("sourceDocument", null)

                val quizzesArr = root.optJSONArray("quizzes")
                val flashcardsArr = root.optJSONArray("flashcards") ?: root.optJSONArray("cards")
                val tipsArr = root.optJSONArray("tips") ?: root.optJSONArray("astuces")

                val qCount = quizzesArr?.length() ?: 0
                val fCount = flashcardsArr?.length() ?: 0
                val aCount = tipsArr?.length() ?: 0
                val total = qCount + fCount + aCount

                return EducationalPackageImportResult(
                    quizzesCount = qCount,
                    flashcardsCount = fCount,
                    astucesCount = aCount,
                    totalCount = total,
                    metadataTitle = metaTitle,
                    metadataSubject = metaSubject,
                    metadataGradeLevel = metaGrade,
                    metadataSourceDocument = metaSource
                )
            } else if (trimmed.startsWith("[")) {
                val arr = org.json.JSONArray(trimmed)
                if (arr.length() == 0) {
                    return EducationalPackageImportResult(totalCount = 0)
                }
                val firstObj = arr.optJSONObject(0) ?: return EducationalPackageImportResult(errorMessage = "Tableau JSON invalide.")
                
                if (firstObj.has("questions") || firstObj.has("optionA")) {
                    return EducationalPackageImportResult(quizzesCount = arr.length(), totalCount = arr.length())
                } else if (firstObj.has("items") || firstObj.has("cards") || firstObj.has("answer")) {
                    return EducationalPackageImportResult(flashcardsCount = arr.length(), totalCount = arr.length())
                } else if (firstObj.has("readingTimeMinutes") || firstObj.has("contentSummary") || firstObj.has("category")) {
                    return EducationalPackageImportResult(astucesCount = arr.length(), totalCount = arr.length())
                } else {
                    return EducationalPackageImportResult(totalCount = arr.length())
                }
            } else {
                return EducationalPackageImportResult(errorMessage = "Format JSON invalide (doit être un objet ou un tableau).")
            }
        } catch (e: Exception) {
            return EducationalPackageImportResult(errorMessage = "Erreur de lecture JSON: ${e.message}")
        }
    }

    suspend fun importEducationalPackageFromJson(jsonString: String): EducationalPackageImportResult = withContext(Dispatchers.IO) {
        val trimmed = jsonString.trim()
        if (trimmed.isBlank()) {
            return@withContext EducationalPackageImportResult(errorMessage = "Le texte JSON est vide.")
        }
        try {
            var qImported = 0
            var fImported = 0
            var aImported = 0

            if (trimmed.startsWith("{")) {
                val root = org.json.JSONObject(trimmed)
                val meta = root.optJSONObject("metadata")
                val defaultTitle = meta?.optString("title") ?: root.optString("title", "Package d'apprentissage")
                val defaultSubject = meta?.optString("subject") ?: root.optString("subject", "Général")
                val defaultGrade = meta?.optString("gradeLevel") ?: root.optString("gradeLevel", "Tous")
                val defaultSource = meta?.optString("sourceDocument") ?: root.optString("sourceDocument", null)

                // Quizzes
                val quizzesArr = root.optJSONArray("quizzes")
                if (quizzesArr != null) {
                    for (i in 0 until quizzesArr.length()) {
                        val qObj = quizzesArr.getJSONObject(i)
                        val quizId = qObj.optString("id", java.util.UUID.randomUUID().toString())
                        val questionsArr = qObj.optJSONArray("questions") ?: org.json.JSONArray()
                        val questionsList = mutableListOf<QuizQuestionEntity>()
                        for (j in 0 until questionsArr.length()) {
                            val item = questionsArr.getJSONObject(j)
                            val qText = item.optString("questionText", item.optString("question", ""))
                            val optA = item.optString("optionA", "")
                            val optB = item.optString("optionB", "")
                            val optC = item.optString("optionC", "")
                            val optD = item.optString("optionD", "")
                            val correctIndex = item.optInt("correctOptionIndex", item.optInt("correctOption", 0))
                            val exp = item.optString("explanation", "")
                            if (qText.isNotBlank()) {
                                questionsList.add(
                                    QuizQuestionEntity(
                                        id = item.optString("id", java.util.UUID.randomUUID().toString()),
                                        quizId = quizId,
                                        questionText = qText,
                                        optionA = optA,
                                        optionB = optB,
                                        optionC = optC,
                                        optionD = optD,
                                        correctOptionIndex = correctIndex,
                                        explanation = exp
                                    )
                                )
                            }
                        }
                        val quizEntity = QuizEntity(
                            id = quizId,
                            title = qObj.optString("title", "$defaultTitle - Quiz ${i + 1}"),
                            gradeLevel = qObj.optString("gradeLevel", defaultGrade),
                            subject = qObj.optString("subject", defaultSubject),
                            totalQuestions = questionsList.size
                        )
                        saveQuizWithQuestions(quizEntity, questionsList)
                        qImported++
                    }
                }

                // Flashcards
                val flashcardsArr = root.optJSONArray("flashcards") ?: root.optJSONArray("cards")
                if (flashcardsArr != null) {
                    for (i in 0 until flashcardsArr.length()) {
                        val fObj = flashcardsArr.getJSONObject(i)
                        val deckId = fObj.optString("id", java.util.UUID.randomUUID().toString())
                        val itemsArr = fObj.optJSONArray("items") ?: fObj.optJSONArray("cards") ?: org.json.JSONArray()
                        val itemsList = mutableListOf<FlashcardItemEntity>()
                        for (j in 0 until itemsArr.length()) {
                            val card = itemsArr.getJSONObject(j)
                            val qText = card.optString("question", card.optString("questionText", ""))
                            val aText = card.optString("answer", card.optString("answerText", ""))
                            if (qText.isNotBlank()) {
                                itemsList.add(
                                    FlashcardItemEntity(
                                        id = card.optString("id", java.util.UUID.randomUUID().toString()),
                                        deckId = deckId,
                                        question = qText,
                                        answer = aText,
                                        isMastered = card.optBoolean("isMastered", false)
                                    )
                                )
                            }
                        }
                        val deckEntity = FlashcardDeckEntity(
                            id = deckId,
                            title = fObj.optString("title", "$defaultTitle - Flashcards ${i + 1}"),
                            gradeLevel = fObj.optString("gradeLevel", defaultGrade),
                            subject = fObj.optString("subject", defaultSubject),
                            cardCount = itemsList.size
                        )
                        saveDeckWithItems(deckEntity, itemsList)
                        fImported++
                    }
                }

                // Tips / Astuces
                val tipsArr = root.optJSONArray("tips") ?: root.optJSONArray("astuces")
                if (tipsArr != null) {
                    val astucesList = mutableListOf<AstuceEntity>()
                    for (i in 0 until tipsArr.length()) {
                        val tObj = tipsArr.getJSONObject(i)
                        astucesList.add(
                            AstuceEntity(
                                id = tObj.optString("id", java.util.UUID.randomUUID().toString()),
                                title = tObj.optString("title", "Astuce ${i + 1}"),
                                subtitle = tObj.optString("subtitle", ""),
                                category = tObj.optString("category", "Révision"),
                                gradeLevel = tObj.optString("gradeLevel", defaultGrade),
                                readingTimeMinutes = tObj.optInt("readingTimeMinutes", 3),
                                difficultyLevel = tObj.optString("difficultyLevel", "Facile"),
                                thumbnailUri = tObj.optString("thumbnailUri", tObj.optString("imageUri", null)),
                                pdfUri = tObj.optString("pdfUri", defaultSource),
                                contentSummary = tObj.optString("contentSummary", ""),
                                keyPointsJson = tObj.optString("keyPointsJson", tObj.optJSONArray("keyPoints")?.toString() ?: "[]"),
                                stepsJson = tObj.optString("stepsJson", tObj.optJSONArray("steps")?.toString() ?: "[]"),
                                bonusTip = tObj.optString("bonusTip", "")
                            )
                        )
                        aImported++
                    }
                    if (astucesList.isNotEmpty()) {
                        astuceDao?.insertAstuces(astucesList)
                    }
                }

                return@withContext EducationalPackageImportResult(
                    quizzesCount = qImported,
                    flashcardsCount = fImported,
                    astucesCount = aImported,
                    totalCount = qImported + fImported + aImported,
                    metadataTitle = defaultTitle,
                    metadataSubject = defaultSubject,
                    metadataGradeLevel = defaultGrade,
                    metadataSourceDocument = defaultSource
                )
            } else if (trimmed.startsWith("[")) {
                val arr = org.json.JSONArray(trimmed)
                if (arr.length() == 0) return@withContext EducationalPackageImportResult()
                val firstObj = arr.optJSONObject(0)
                if (firstObj != null) {
                    if (firstObj.has("questions") || firstObj.has("optionA")) {
                        qImported = importQuizzesFromJson(trimmed)
                    } else if (firstObj.has("items") || firstObj.has("cards") || firstObj.has("answer")) {
                        fImported = importFlashcardsFromJson(trimmed)
                    } else {
                        aImported = importAstucesFromJson(trimmed)
                    }
                }
                return@withContext EducationalPackageImportResult(
                    quizzesCount = qImported,
                    flashcardsCount = fImported,
                    astucesCount = aImported,
                    totalCount = qImported + fImported + aImported
                )
            } else {
                return@withContext EducationalPackageImportResult(errorMessage = "Format JSON non reconnu.")
            }
        } catch (e: Exception) {
            return@withContext EducationalPackageImportResult(errorMessage = "Erreur durant l'importation: ${e.message}")
        }
    }

    /**
     * Builds a focused, real-time catalog summary of visible documents in BiblioBF
     * ranked by relevance to the user's question and grade level, so the AI assistant
     * can search, recommend, and link real documents with [DOC_CARD:id].
     */
    suspend fun buildAiLibraryCatalogContext(
        query: String,
        userGrade: String? = null,
        maxDocs: Int = 12
    ): Pair<String, List<DocumentEntity>> = withContext(Dispatchers.IO) {
        val allDocs = try {
            documentDao.getAllVisibleDocumentsDirect()
        } catch (e: Exception) {
            emptyList()
        }
        if (allDocs.isEmpty()) return@withContext "" to emptyList()

        val qLower = query.lowercase()
        val hasLibraryIntent = listOf(
            "document", "sujet", "annale", "devoir", "corrige", "corrigé",
            "composition", "livre", "roman", "cours", "exercice", "exercices",
            "manuel", "manuels", "matiere", "matière", "revision", "révision",
            "fiche", "trouve", "cherche", "propose", "suggere", "suggère",
            "ouvre", "consulter", "disponible", "disponibles", "liste",
            "donne", "montre", "recommande", "bepc", "bac", "bep", "cap", "bacpro"
        ).any { qLower.contains(it) }
        val effectiveLimit = if (hasLibraryIntent) maxDocs.coerceAtMost(12) else maxDocs.coerceAtMost(5)

        val stopWords = setOf(
            "le", "la", "les", "de", "du", "des", "un", "une", "et", "ou", "a", "au", "aux",
            "pour", "sur", "avec", "sans", "dans", "par", "en", "ce", "cet", "cette", "ces",
            "mon", "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses", "moi", "toi", "lui",
            "est", "sont", "suis", "es", "que", "qui", "quoi", "quel", "quels", "quelle", "quelles",
            "je", "tu", "il", "elle", "nous", "vous", "ils", "elles", "on", "me", "te", "se",
            "cherche", "recherche", "trouve", "trouver", "donne", "donner", "montre", "montrer",
            "propose", "proposer", "suggere", "suggerer", "conseille", "ouvrir", "ouvre", "lire",
            "consulter", "voir", "avoir", "document", "documents", "doc", "docs", "fichier",
            "fichiers", "pdf", "svp", "merci", "bonjour", "salut", "bibliobf", "assistant"
        )

        fun normalizeForMatch(input: String): String {
            return java.text.Normalizer.normalize(input.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .trim()
        }

        val normalizedQuery = normalizeForMatch(query)
        val queryTokens = normalizedQuery.split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()

        // Also handle shorthand grade/exam aliases in user query
        val expandedTokens = buildSet {
            addAll(queryTokens)
            if (normalizedQuery.contains("maths") || normalizedQuery.contains("math")) add("mathematiques")
            if (normalizedQuery.contains("pc") || normalizedQuery.contains("physique") || normalizedQuery.contains("chimie")) {
                add("physique")
                add("chimie")
            }
            if (normalizedQuery.contains("hg") || normalizedQuery.contains("histoire") || normalizedQuery.contains("geo")) {
                add("histoire")
                add("geographie")
            }
            if (normalizedQuery.contains("philo")) add("philosophie")
            if (normalizedQuery.contains("bepc")) add("3e")
            if (normalizedQuery.contains("bac")) {
                add("terminale")
                add("bac")
            }
            if (normalizedQuery.contains("cep")) add("cm2")
            if (normalizedQuery.contains("roman") || normalizedQuery.contains("romans") || normalizedQuery.contains("litterature")) {
                add("livre")
                add("roman")
                add("francais")
            }
        }

        val normalizedUserGrade = userGrade?.let { normalizeForMatch(it) }?.takeIf { it.isNotBlank() }

        val scored = allDocs.map { doc ->
            val titleNorm = normalizeForMatch(doc.title)
            val subjectNorm = normalizeForMatch(doc.subject)
            val gradeNorm = normalizeForMatch(doc.gradeLevel)
            val typeNorm = normalizeForMatch(doc.docType)
            val categoryNorm = normalizeForMatch(doc.category)

            var score = 0
            for (token in expandedTokens) {
                if (titleNorm.contains(token)) score += 15
                if (subjectNorm.contains(token)) score += 11
                if (gradeNorm.contains(token)) score += 9
                if (typeNorm.contains(token)) score += 8
                if (categoryNorm.contains(token)) score += 8
            }

            if (normalizedUserGrade != null) {
                if (gradeNorm.contains(normalizedUserGrade) || normalizedUserGrade.contains(gradeNorm)) {
                    score += 8
                } else if (GradeMatcher.isSameCycleOrGrade(doc, userGrade, null)) {
                    score += 6
                }
            }

            Triple(doc, score, (doc.downloadCount * 2) + (doc.rating * 10).toInt())
        }.sortedWith(
            compareByDescending<Triple<DocumentEntity, Int, Int>> { it.second }
                .thenByDescending { it.third }
                .thenByDescending { it.first.publicationDateMillis }
        )

        val primaryLimit = (effectiveLimit * 2 / 3).coerceAtLeast(1)
        val primary = scored.take(primaryLimit).map { it.first }.toMutableList()
        val seenIds = primary.map { it.id }.toMutableSet()

        if (primary.size < effectiveLimit && scored.size > primaryLimit) {
            val remaining = scored.drop(primaryLimit).map { it.first }
            val byOtherGrades = remaining.groupBy { it.gradeLevel.trim().lowercase() }.values.toList()
            var idx = 0
            while (primary.size < effectiveLimit) {
                var addedInRound = false
                for (bucket in byOtherGrades) {
                    if (idx < bucket.size && primary.size < effectiveLimit) {
                        val candidate = bucket[idx]
                        if (seenIds.add(candidate.id)) {
                            primary.add(candidate)
                            addedInRound = true
                        }
                    }
                }
                if (!addedInRound) break
                idx++
            }
        }

        val catalogText = primary.joinToString("\n") { doc ->
            "- ID: ${doc.id} | Titre: ${doc.title} | Matière: ${doc.subject} | Classe: ${doc.gradeLevel} | Type: ${doc.docType}"
        }

        catalogText to primary
    }

    /**
     * Construit un index ciblé des astuces disponibles dans BiblioBF afin que l'assistant
     * puisse à la fois donner ses propres conseils et suggérer les fiches pertinentes via [ASTUCE_CARD:id].
     */
    suspend fun buildAiAstucesCatalogContext(
        query: String,
        userGrade: String? = null,
        maxAstuces: Int = 8
    ): Pair<String, List<AstuceEntity>> = withContext(Dispatchers.IO) {
        val allAstuces = try {
            val fromDb = astuceDao?.getAllAstucesDirect().orEmpty()
            if (fromDb.isNotEmpty()) fromDb else com.example.data.seed.AstucesCatalogSeeder.getAllBuiltinAstuces()
        } catch (e: Exception) {
            com.example.data.seed.AstucesCatalogSeeder.getAllBuiltinAstuces()
        }
        if (allAstuces.isEmpty()) return@withContext "" to emptyList()

        fun normalizeForMatch(input: String): String {
            return java.text.Normalizer.normalize(input.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(SEARCH_DIACRITICS_REGEX, "")
                .replace(SEARCH_NON_ALNUM_REGEX, " ")
                .trim()
        }

        val normalizedQuery = normalizeForMatch(query)
        val hasAstuceIntent = listOf(
            "astuce", "conseil", "methode", "reviser", "memoriser", "retenir",
            "fiche", "pomodoro", "procrastin", "organis", "emploi du temps",
            "sommeil", "dormir", "concentration", "telephone", "lecture",
            "notes", "absence", "cartable", "stage", "atelier", "dessin technique",
            "electrotechnique", "mecanique", "primaire", "multiplication", "ecriture",
            "devoir", "examen", "reussir", "motivation", "paresse", "suggere", "propose"
        ).any { normalizedQuery.contains(it) }

        val effectiveLimit = if (hasAstuceIntent) maxAstuces.coerceAtMost(8) else 4
        val genericMetaTokens = setOf(
            "astuce", "astuces", "conseil", "conseils", "methode", "methodes",
            "application", "bibliobf", "disponible", "disponibles", "donne",
            "suggere", "propose", "trouve", "cherche", "quelle", "quelles",
            "quels", "comment", "pour", "dans", "avec", "sur", "une", "des",
            "les", "mes", "tes", "mon", "ton", "moi", "toi", "peux", "veux",
            "avoir", "etre", "faire", "fait", "plus", "bien", "mieux", "svp",
            "sont", "est", "elle", "elles", "nous", "vous", "tout", "tous", "toutes"
        )
        val queryTokens = normalizedQuery.split(SEARCH_WS_REGEX)
            .filter { it.length >= 3 && it !in genericMetaTokens }
            .distinct()
        val normalizedUserGrade = userGrade?.let { normalizeForMatch(it) }?.takeIf { it.isNotBlank() }

        val scored = allAstuces.map { astuce ->
            val titleNorm = normalizeForMatch(astuce.title)
            val subNorm = normalizeForMatch(astuce.subtitle)
            val catNorm = normalizeForMatch(astuce.category)
            val gradeNorm = normalizeForMatch(astuce.gradeLevel)
            val summaryNorm = normalizeForMatch(astuce.contentSummary)

            var score = 0
            for (token in queryTokens) {
                if (titleNorm.contains(token)) score += 16
                if (subNorm.contains(token)) score += 10
                if (catNorm.contains(token)) score += 8
                if (summaryNorm.contains(token)) score += 7
                if (gradeNorm.contains(token)) score += 6
            }
            if (normalizedUserGrade != null && gradeNorm.contains(normalizedUserGrade)) {
                score += 4
            }
            astuce to score
        }.sortedWith(
            compareByDescending<Pair<AstuceEntity, Int>> { it.second }
                .thenByDescending { it.first.createdAt }
        )

        val hasTopicMatch = queryTokens.isNotEmpty() && scored.any { it.second >= 10 }
        val selected = if (hasAstuceIntent && hasTopicMatch) {
            scored.take(effectiveLimit).map { it.first }
        } else {
            // Représentation équilibrée en round-robin sur tous les thèmes disponibles
            val perCat = if (hasAstuceIntent) 2 else 1
            val groupedLists = scored.groupBy { it.first.category }.values.toList()
            val roundRobin = ArrayList<AstuceEntity>(effectiveLimit)
            for (round in 0 until perCat) {
                for (catList in groupedLists) {
                    if (round < catList.size && roundRobin.size < effectiveLimit) {
                        roundRobin.add(catList[round].first)
                    }
                }
            }
            roundRobin
        }

        val catalogText = selected.joinToString("\n") { a ->
            "- ID: ${a.id} | Titre: ${a.title} | Thème: ${a.category} | Niveaux: ${a.gradeLevel} | Résumé: ${a.contentSummary.take(110)}"
        }

        catalogText to selected
    }
}

data class EducationalPackageImportResult(
    val quizzesCount: Int = 0,
    val flashcardsCount: Int = 0,
    val astucesCount: Int = 0,
    val totalCount: Int = 0,
    val metadataTitle: String? = null,
    val metadataSubject: String? = null,
    val metadataGradeLevel: String? = null,
    val metadataSourceDocument: String? = null,
    val errorMessage: String? = null
)


