package com.example.ui.screens.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DocumentEntity
import com.example.data.model.DownloadEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.model.ReadingProgressEntity
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.util.GradeMatcher
import com.example.util.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface HomeUiState {
    object Loading : HomeUiState
    data class Success(
        val currentUser: UserEntity?,
        val recommendedDocs: List<DocumentEntity>,
        val popularDocs: List<DocumentEntity> = emptyList(),
        val recentDocs: List<DocumentEntity>,
        val interestDocs: List<DocumentEntity>,
        val examDocs: List<DocumentEntity>,
        val scannedAndExamDocs: List<DocumentEntity> = emptyList(),
        val downloadedDocs: List<DocumentEntity>,
        val tabPourToiDocs: List<DocumentEntity> = emptyList(),
        val tabExamDocs: List<DocumentEntity> = emptyList(),
        val tabScannedDocs: List<DocumentEntity> = emptyList(),
        val tabCoursesDocs: List<DocumentEntity> = emptyList(),
        val tabTopRatedDocs: List<DocumentEntity> = emptyList(),
        val tabNovelDocs: List<DocumentEntity> = emptyList(),
        val isOnline: Boolean,
        val unreadNotifsCount: Int,
        val activeReadingProgress: ReadingProgressEntity?,
        val activeDocument: DocumentEntity?,
        val isSyncing: Boolean,
        val isDocumentsLoading: Boolean = false,
        val syncError: String?,
        val totalAvailableDocsCount: Int = 0
    ) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

class HomeViewModel(
    private val repository: BibliobfRepository,
    private val authRepository: AuthRepository,
    private val context: Context
) : ViewModel() {

    companion object {
        @Volatile
        private var cachedSuccessByUser: Pair<String?, HomeUiState.Success>? = null

        fun clearCachedState() {
            cachedSuccessByUser = null
        }
    }

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _hasCompletedInitialSync = MutableStateFlow(false)
    private val _refreshSeed = MutableStateFlow(System.currentTimeMillis())

    init {
        viewModelScope.launch {
            if (NetworkHelper.isOnline(context)) {
                _isSyncing.value = true
                try {
                    repository.syncFromCloud(force = false)
                } catch (_: Throwable) {
                } finally {
                    _isSyncing.value = false
                    _hasCompletedInitialSync.value = true
                }
            } else {
                _hasCompletedInitialSync.value = true
            }
        }
    }

    private val isOnlineFlow: Flow<Boolean> = NetworkHelper.observeNetwork(context)
    private val syncAndSeedFlow = combine<Any?, SyncMeta>(
        isOnlineFlow,
        _refreshSeed,
        _isSyncing,
        _isRefreshing,
        _hasCompletedInitialSync,
        repository.networkErrorState
    ) { values: Array<Any?> ->
        val isOnline = values[0] as Boolean
        val seed = values[1] as Long
        val syncing = values[2] as Boolean
        val refreshing = values[3] as Boolean
        val initialDone = values[4] as Boolean
        val err = values[5] as String?
        SyncMeta(isOnline, seed, syncing, refreshing, initialDone, err)
    }

    private data class SyncMeta(
        val isOnline: Boolean,
        val refreshSeed: Long,
        val isSyncing: Boolean,
        val isRefreshing: Boolean,
        val hasCompletedInitialSync: Boolean,
        val networkError: String?
    )

    // Combine de manière réactive toutes les données locales Room et l'état réseau (entièrement sur Dispatchers.Default)
    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.getCurrentUserFlow().catch { emit(null) },
        repository.getAllVisibleDocuments().catch { emit(emptyList<DocumentEntity>()) },
        repository.getAllDownloads().catch { emit(emptyList<DownloadEntity>()) },
        syncAndSeedFlow
    ) { user: UserEntity?, rawDocs: List<DocumentEntity>, downloads: List<DownloadEntity>, syncMeta: SyncMeta ->
        val isOnline = syncMeta.isOnline
        val refreshSeed = syncMeta.refreshSeed
        val networkError = syncMeta.networkError
        val allDocs = rawDocs.filter { doc ->
            !doc.id.startsWith("starter_") &&
                !BibliobfRepository.isTestOrJunkDocument(doc.title, doc.description, doc.contentKeywords)
        }
        val random = java.util.Random(refreshSeed)
        val userGrade = user?.gradeLevel ?: "3e"
        val userSeries = user?.seriesOrOption ?: "Enseignement Général"
        val downloadedDocIds = downloads.mapTo(HashSet()) { it.docId }
        val downloadedDocsList = allDocs.filter { it.id in downloadedDocIds }

        val preferredSubjects = user?.preferredSubjects?.split(",", ";", "/")
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() } ?: emptyList()

        fun isRomanDoc(doc: DocumentEntity): Boolean {
            return doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.contains("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES
        }

        fun rotateWithinBands(
            docs: List<DocumentEntity>,
            bandSize: Int = 6,
            keepFirstCount: Int = 0
        ): List<DocumentEntity> {
            if (docs.size <= 2) return docs
            val pinned = if (keepFirstCount > 0) docs.take(keepFirstCount) else emptyList()
            val rest = if (keepFirstCount > 0) docs.drop(keepFirstCount) else docs
            val rotated = ArrayList<DocumentEntity>(docs.size)
            rotated.addAll(pinned)
            var idx = 0
            while (idx < rest.size) {
                val end = minOf(idx + bandSize, rest.size)
                val band = rest.subList(idx, end).toMutableList()
                band.shuffle(random)
                rotated.addAll(band)
                idx = end
            }
            return rotated
        }

        if (!isOnline) {
            val offlineGradeDocs = downloadedDocsList.filter { GradeMatcher.isGradeStrictlyMatching(it, userGrade, userSeries) }
            val displayDocs = if (offlineGradeDocs.isNotEmpty()) offlineGradeDocs else downloadedDocsList
            val offlineScoreMap = displayDocs.associate { it.id to GradeMatcher.calculateRelevanceScore(it, userGrade, userSeries, preferredSubjects) }

            val offlineScored = offlineGradeDocs.sortedByDescending { offlineScoreMap[it.id] ?: 0 }
            val offlineGroups = offlineScored.groupBy { it.subject.ifBlank { "Autre" } }
            val offlineDiverse = ArrayList<DocumentEntity>(offlineScored.size)
            val offlineDiverseIds = HashSet<String>()
            for (round in 0 until 4) {
                for ((_, docsInSub) in offlineGroups) {
                    if (round < docsInSub.size) {
                        val d = docsInSub[round]
                        offlineDiverse.add(d)
                        offlineDiverseIds.add(d.id)
                    }
                }
            }
            val offlineRemaining = offlineScored.filter { it.id !in offlineDiverseIds }
            val offlineRecommended = rotateWithinBands((offlineDiverse + offlineRemaining), bandSize = 5).take(20)

            val offlinePopular = rotateWithinBands(
                offlineGradeDocs.sortedWith(compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating }),
                bandSize = 5
            ).take(15)

            val offlineScannedAndExam = rotateWithinBands(
                offlineGradeDocs.filter {
                    it.imageUrisJson != null ||
                    it.id.startsWith("doc_scan_") ||
                    it.docType in listOf("Devoir", "Composition", "Examen Blanc", "Sujet", "Sujet d'examen") ||
                    it.category in listOf("BEPC", "BAC", "BAC Général", "BAC Technologique", "Composition", "Concours", "Devoirs & Compositions", "BEP", "CAP")
                }.sortedByDescending { it.publicationDateMillis },
                bandSize = 5
            )

            val offlineExams = rotateWithinBands(
                offlineGradeDocs.filter {
                    it.category.contains("Examen", ignoreCase = true) ||
                    it.category.contains("Sujet", ignoreCase = true) ||
                    it.docType.contains("Examen", ignoreCase = true) ||
                    it.docType.contains("Sujet", ignoreCase = true) ||
                    it.title.contains("BEPC", ignoreCase = true) ||
                    it.title.contains("BAC", ignoreCase = true) ||
                    it.title.contains("BEP", ignoreCase = true) ||
                    it.title.contains("CAP", ignoreCase = true)
                },
                bandSize = 5
            )

            val finalRec = if (offlineRecommended.isNotEmpty()) offlineRecommended else rotateWithinBands(displayDocs, bandSize = 5)
            val finalRecSorted = rotateWithinBands(displayDocs.sortedByDescending { offlineScoreMap[it.id] ?: 0 }, bandSize = 6)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = finalRec,
                popularDocs = offlinePopular,
                recentDocs = if (offlineGradeDocs.isNotEmpty()) rotateWithinBands(offlineGradeDocs, bandSize = 5) else rotateWithinBands(displayDocs, bandSize = 5),
                interestDocs = finalRec,
                examDocs = offlineExams,
                scannedAndExamDocs = offlineScannedAndExam,
                downloadedDocs = downloadedDocsList,
                tabPourToiDocs = finalRecSorted.take(24),
                tabExamDocs = offlineExams.take(24),
                tabScannedDocs = offlineScannedAndExam.take(24),
                tabCoursesDocs = rotateWithinBands(
                    displayDocs.filter {
                        it.docType in listOf("Cours", "Exercices", "Fiche", "Livre", "Manuel") ||
                        it.category in listOf("Cours", "Leçon", "Exercices", "Général")
                    },
                    bandSize = 6
                ).take(24),
                tabTopRatedDocs = rotateWithinBands(
                    displayDocs.sortedWith(compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.downloadCount }),
                    bandSize = 6
                ).take(24),
                tabNovelDocs = rotateWithinBands(displayDocs.filter { isRomanDoc(it) }, bandSize = 6).take(24),
                isOnline = false,
                unreadNotifsCount = 0,
                activeReadingProgress = null,
                activeDocument = null,
                isSyncing = false,
                isDocumentsLoading = false,
                syncError = null,
                totalAvailableDocsCount = downloadedDocsList.size
            )
        } else {
            // MODE EN LIGNE : Pré-calcul en O(N) avec Maps/Sets pour éviter tout recalcul dans les tris
            val exactMatchedIds = HashSet<String>()
            val cycleMatchedIds = HashSet<String>()
            val exactMatchedDocs = ArrayList<DocumentEntity>()
            val cycleMatchedDocs = ArrayList<DocumentEntity>()
            val otherClassDocs = ArrayList<DocumentEntity>()
            val relevanceMap = HashMap<String, Int>(allDocs.size * 2)

            for (doc in allDocs) {
                relevanceMap[doc.id] = GradeMatcher.calculateRelevanceScore(doc, userGrade, userSeries, preferredSubjects)
                when {
                    GradeMatcher.isGradeStrictlyMatching(doc, userGrade, userSeries) -> {
                        exactMatchedIds.add(doc.id)
                        cycleMatchedIds.add(doc.id)
                        exactMatchedDocs.add(doc)
                    }
                    GradeMatcher.isSameCycleOrGrade(doc, userGrade, userSeries) -> {
                        cycleMatchedIds.add(doc.id)
                        cycleMatchedDocs.add(doc)
                    }
                    else -> otherClassDocs.add(doc)
                }
            }

            fun gradeTier(doc: DocumentEntity): Int = when {
                doc.id in exactMatchedIds -> 2
                doc.id in cycleMatchedIds -> 1
                else -> 0
            }

            val priorityClassPool = if (exactMatchedDocs.isNotEmpty() || cycleMatchedDocs.isNotEmpty()) {
                exactMatchedDocs + cycleMatchedDocs
            } else {
                allDocs
            }
            val classEducationalDocs = priorityClassPool.filter { !isRomanDoc(it) }
            val targetClassDocs = if (classEducationalDocs.isNotEmpty()) classEducationalDocs else priorityClassPool

            val scoredDocs = targetClassDocs.sortedByDescending { relevanceMap[it.id] ?: 0 }

            val subjectGroups = scoredDocs.groupBy { it.subject.ifBlank { "Autre" } }
            val balancedDiverseDocs = ArrayList<DocumentEntity>(scoredDocs.size)
            val balancedIds = HashSet<String>()
            for (round in 0 until 4) {
                for ((_, docsInSub) in subjectGroups) {
                    if (round < docsInSub.size) {
                        val d = docsInSub[round]
                        balancedDiverseDocs.add(d)
                        balancedIds.add(d.id)
                    }
                }
            }
            val remainingDocs = scoredDocs.filter { it.id !in balancedIds }
            val fullDiverseList = balancedDiverseDocs + remainingDocs

            val rotationSeed = (refreshSeed xor (refreshSeed ushr 17)).toInt().let { if (it < 0) -it else it }
            val shift = if (fullDiverseList.size > 1) (rotationSeed % fullDiverseList.size) else 0
            val rotatedPriority = if (fullDiverseList.size > 2) {
                val windowSize = minOf(fullDiverseList.size, 18)
                val frontWindow = (fullDiverseList.drop(shift) + fullDiverseList.take(shift)).take(windowSize)
                val remainder = fullDiverseList.filter { doc -> frontWindow.none { it.id == doc.id } }
                rotateWithinBands(frontWindow, bandSize = 6) + remainder
            } else {
                fullDiverseList
            }
            val otherEducationalDocs = otherClassDocs
                .filter { !isRomanDoc(it) }
                .sortedWith(
                    compareByDescending<DocumentEntity> { relevanceMap[it.id] ?: 0 }
                        .thenByDescending { it.downloadCount }
                )
            val recommended = rotateWithinBands(
                (rotatedPriority + otherEducationalDocs).distinctBy { it.id }.take(40),
                bandSize = 6
            )

            val allOrderedPool = (targetClassDocs + otherClassDocs).distinctBy { it.id }

            val popular = rotateWithinBands(
                (targetClassDocs + otherEducationalDocs)
                    .distinctBy { it.id }
                    .sortedWith(
                        compareByDescending<DocumentEntity> { gradeTier(it) }
                            .thenByDescending { it.downloadCount }
                            .thenByDescending { it.rating }
                    )
                    .take(25),
                bandSize = 6
            )

            val recent = rotateWithinBands(
                allOrderedPool
                    .sortedWith(
                        compareByDescending<DocumentEntity> { gradeTier(it) }
                            .thenByDescending { it.publicationDateMillis }
                    )
                    .take(30),
                bandSize = 6
            )

            val interestDocs = if (preferredSubjects.isNotEmpty()) {
                val matched = allOrderedPool.filter { doc ->
                    preferredSubjects.any { sub ->
                        doc.subject.lowercase().contains(sub) ||
                        doc.title.lowercase().contains(sub) ||
                        doc.contentKeywords.lowercase().contains(sub)
                    }
                }
                if (matched.isNotEmpty()) matched else recommended
            } else {
                recommended
            }

            val exams = allOrderedPool.filter {
                it.category.contains("Examen", ignoreCase = true) ||
                it.category.contains("Sujet", ignoreCase = true) ||
                it.category.contains("BEPC", ignoreCase = true) ||
                it.category.contains("BAC", ignoreCase = true) ||
                it.category.contains("BEP", ignoreCase = true) ||
                it.category.contains("CAP", ignoreCase = true) ||
                it.title.contains("BEPC", ignoreCase = true) ||
                it.title.contains("BAC", ignoreCase = true) ||
                it.title.contains("BEP", ignoreCase = true) ||
                it.title.contains("CAP", ignoreCase = true) ||
                it.docType.contains("Examen", ignoreCase = true) ||
                it.docType.contains("Sujet", ignoreCase = true)
            }.sortedWith(
                compareByDescending<DocumentEntity> { gradeTier(it) }
                    .thenByDescending { it.publicationDateMillis }
            ).take(30)

            val scannedAndExam = allOrderedPool.filter { doc ->
                doc.imageUrisJson != null ||
                doc.id.startsWith("doc_scan_") ||
                doc.docType in listOf("Devoir", "Composition", "Examen Blanc", "Sujet", "Sujet d'examen") ||
                doc.category in listOf("BEPC", "BAC", "BAC Général", "BAC Technologique", "BAC Professionnel", "Composition", "Concours", "Devoirs & Compositions", "BEP", "CAP")
            }.sortedWith(
                compareByDescending<DocumentEntity> { gradeTier(it) }
                    .thenByDescending { it.publicationDateMillis }
            ).take(35)

            // Onglets Home précalculés en arrière-plan (zéro calcul sur le thread UI)
            val allCatalogDocs = (allOrderedPool + downloadedDocsList).distinctBy { it.id }
            val hasNovelReadingHistory = recent.any { isRomanDoc(it) } ||
                preferredSubjects.any { it.contains("roman") || it.contains("littérat") || it.contains("lecture") }
            val recentSubjectNames = recent.mapTo(HashSet()) { it.subject.lowercase() }

            val pourToiCandidates = allCatalogDocs.filter { doc ->
                !(isRomanDoc(doc) && !hasNovelReadingHistory)
            }.ifEmpty { allCatalogDocs }

            fun isGenericAllLevels(doc: DocumentEntity): Boolean {
                val g = GradeMatcher.normalizeGrade(doc.gradeLevel)
                return g.isBlank() || g.contains("tous") || g.contains("toutes") || g.contains("national")
            }

            fun scorePourToi(doc: DocumentEntity): Float {
                var s = (relevanceMap[doc.id] ?: 0).toFloat()
                val subjLower = doc.subject.lowercase()
                if (preferredSubjects.any { subjLower.contains(it) || it.contains(subjLower) }) s += 20f
                if (subjLower in recentSubjectNames) s += 15f
                if (doc.docType in listOf("Examen", "Sujet", "Annales", "Cours", "Devoir", "Fiche")) s += 10f
                s += (doc.rating * 2f) + (doc.downloadCount.coerceAtMost(50) * 0.1f)
                return s
            }

            val pourToiStrictClass = rotateWithinBands(
                pourToiCandidates.filter { it.id in exactMatchedIds && !isGenericAllLevels(it) }
                    .sortedByDescending(::scorePourToi),
                bandSize = 6
            )
            val pourToiAllLevels = rotateWithinBands(
                pourToiCandidates.filter { it.id in exactMatchedIds && isGenericAllLevels(it) }
                    .sortedByDescending(::scorePourToi),
                bandSize = 6
            )
            val pourToiCycle = rotateWithinBands(
                pourToiCandidates.filter { it.id !in exactMatchedIds && it.id in cycleMatchedIds }
                    .sortedByDescending(::scorePourToi),
                bandSize = 6
            )
            val pourToiOther = rotateWithinBands(
                pourToiCandidates.filter { it.id !in exactMatchedIds && it.id !in cycleMatchedIds }
                    .sortedByDescending(::scorePourToi),
                bandSize = 6
            )
            val tabPourToi = (pourToiStrictClass + pourToiAllLevels + pourToiCycle + pourToiOther).take(24)

            val examList = allCatalogDocs.filter { doc ->
                doc.category.contains("Examen", ignoreCase = true) ||
                doc.category.contains("Sujet", ignoreCase = true) ||
                doc.category.contains("BEPC", ignoreCase = true) ||
                doc.category.contains("BAC", ignoreCase = true) ||
                doc.category.contains("Composition", ignoreCase = true) ||
                doc.docType in listOf("Sujet", "Examen", "Devoir", "Composition", "Corrigé")
            }
            val tabExam = rotateWithinBands(examList, bandSize = 8).take(24)

            val scannedList = allCatalogDocs.filter { doc ->
                doc.imageUrisJson != null ||
                doc.id.startsWith("doc_scan_") ||
                doc.docType in listOf("Devoir", "Composition", "Examen Blanc")
            }.sortedByDescending { it.publicationDateMillis }
            val tabScanned = rotateWithinBands(scannedList, bandSize = 8).take(24)

            val coursesList = allCatalogDocs.filter { doc ->
                doc.docType in listOf("Cours", "Exercices", "Fiche", "Livre", "Manuel") ||
                doc.category in listOf("Cours", "Leçon", "Exercices", "Général")
            }
            val tabCourses = rotateWithinBands(coursesList, bandSize = 8).take(24)

            val tabTopRated = rotateWithinBands(
                allCatalogDocs.sortedWith(compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.downloadCount }),
                bandSize = 8
            ).take(24)

            val tabNovel = rotateWithinBands(allCatalogDocs.filter { isRomanDoc(it) }, bandSize = 8).take(24)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = recommended.take(20),
                popularDocs = popular,
                recentDocs = recent,
                interestDocs = rotateWithinBands(interestDocs, bandSize = 6),
                examDocs = rotateWithinBands(exams, bandSize = 6),
                scannedAndExamDocs = rotateWithinBands(scannedAndExam, bandSize = 6),
                downloadedDocs = downloadedDocsList,
                tabPourToiDocs = tabPourToi,
                tabExamDocs = tabExam,
                tabScannedDocs = tabScanned,
                tabCoursesDocs = tabCourses,
                tabTopRatedDocs = tabTopRated,
                tabNovelDocs = tabNovel,
                isOnline = true,
                unreadNotifsCount = 0,
                activeReadingProgress = null,
                activeDocument = null,
                isSyncing = syncMeta.isSyncing || syncMeta.isRefreshing,
                isDocumentsLoading = allCatalogDocs.isEmpty() && (syncMeta.isSyncing || syncMeta.isRefreshing || !syncMeta.hasCompletedInitialSync),
                syncError = networkError,
                totalAvailableDocsCount = allCatalogDocs.size
            )
        }
    }.flowOn(Dispatchers.Default)
    .onEach { state ->
        cachedSuccessByUser = state.currentUser?.id to state
    }
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = cachedSuccessByUser?.takeIf { it.first == authRepository.currentUserId.value }?.second ?: HomeUiState.Loading
    )

    fun refreshHomeContent() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _refreshSeed.value = maxOf(System.currentTimeMillis(), _refreshSeed.value + 1L)
            try {
                if (NetworkHelper.isOnline(context)) {
                    repository.syncFromCloud(force = true)
                }
            } finally {
                _hasCompletedInitialSync.value = true
                kotlinx.coroutines.delay(450)
                _isRefreshing.value = false
            }
        }
    }

    fun triggerCloudSync(force: Boolean = false) {
        viewModelScope.launch {
            if (NetworkHelper.isOnline(context)) {
                _isSyncing.value = true
                try {
                    repository.syncFromCloud(force = force)
                } finally {
                    _hasCompletedInitialSync.value = true
                    _isSyncing.value = false
                }
            } else {
                _hasCompletedInitialSync.value = true
            }
        }
    }
}
