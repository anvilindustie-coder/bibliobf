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
        val syncError: String?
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

    private val _refreshSeed = MutableStateFlow(0L)

    private val isOnlineFlow: Flow<Boolean> = NetworkHelper.observeNetwork(context)
    private val onlineWithSeedFlow = combine(isOnlineFlow, _refreshSeed) { isOnline, seed -> isOnline to seed }

    // Combine de manière réactive toutes les données locales Room et l'état réseau (entièrement sur Dispatchers.Default)
    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.getCurrentUserFlow().catch { emit(null) },
        repository.getAllVisibleDocuments().catch { emit(emptyList<DocumentEntity>()) },
        repository.getAllDownloads().catch { emit(emptyList<DownloadEntity>()) },
        onlineWithSeedFlow,
        repository.networkErrorState
    ) { user: UserEntity?, rawDocs: List<DocumentEntity>, downloads: List<DownloadEntity>, (isOnline, refreshSeed), networkError: String? ->
        val allDocs = rawDocs.filter { doc ->
            !BibliobfRepository.isTestOrJunkDocument(doc.title, doc.description, doc.contentKeywords)
        }
        val random = if (refreshSeed > 0L) java.util.Random(refreshSeed) else null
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
            val offlineRecommended = (offlineDiverse + offlineRemaining).take(20)

            val offlinePopular = offlineGradeDocs
                .sortedWith(compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating })
                .take(15)

            val offlineScannedAndExam = offlineGradeDocs.filter {
                it.imageUrisJson != null ||
                it.id.startsWith("doc_scan_") ||
                it.docType in listOf("Devoir", "Composition", "Examen Blanc", "Sujet", "Sujet d'examen") ||
                it.category in listOf("BEPC", "BAC", "BAC Général", "BAC Technologique", "Composition", "Concours", "Devoirs & Compositions", "BEP", "CAP")
            }.sortedByDescending { it.publicationDateMillis }

            val offlineExams = offlineGradeDocs.filter {
                it.category.contains("Examen", ignoreCase = true) ||
                it.category.contains("Sujet", ignoreCase = true) ||
                it.docType.contains("Examen", ignoreCase = true) ||
                it.docType.contains("Sujet", ignoreCase = true) ||
                it.title.contains("BEPC", ignoreCase = true) ||
                it.title.contains("BAC", ignoreCase = true) ||
                it.title.contains("BEP", ignoreCase = true) ||
                it.title.contains("CAP", ignoreCase = true)
            }

            val finalRec = if (offlineRecommended.isNotEmpty()) offlineRecommended else displayDocs
            val finalRecSorted = displayDocs.sortedByDescending { offlineScoreMap[it.id] ?: 0 }

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = finalRec,
                popularDocs = offlinePopular,
                recentDocs = if (offlineGradeDocs.isNotEmpty()) offlineGradeDocs else displayDocs,
                interestDocs = finalRec,
                examDocs = offlineExams,
                scannedAndExamDocs = offlineScannedAndExam,
                downloadedDocs = downloadedDocsList,
                tabPourToiDocs = finalRecSorted.take(24),
                tabExamDocs = offlineExams.take(24),
                tabScannedDocs = offlineScannedAndExam.take(24),
                tabCoursesDocs = displayDocs.filter {
                    it.docType in listOf("Cours", "Exercices", "Fiche", "Livre", "Manuel") ||
                    it.category in listOf("Cours", "Leçon", "Exercices", "Général")
                }.take(24),
                tabTopRatedDocs = displayDocs.sortedWith(compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.downloadCount }).take(24),
                tabNovelDocs = displayDocs.filter { isRomanDoc(it) }.take(24),
                isOnline = false,
                unreadNotifsCount = 0,
                activeReadingProgress = null,
                activeDocument = null,
                isSyncing = false,
                syncError = null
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

            val rotationSeed = (System.currentTimeMillis() / (1000 * 60 * 30)).toInt()
            val shift = if (fullDiverseList.isNotEmpty()) (rotationSeed % minOf(fullDiverseList.size, 5)) else 0
            val rotatedPriority = if (fullDiverseList.size > 5) {
                fullDiverseList.drop(shift) + fullDiverseList.take(shift)
            } else {
                fullDiverseList
            }
            val otherEducationalDocs = otherClassDocs
                .filter { !isRomanDoc(it) }
                .sortedWith(
                    compareByDescending<DocumentEntity> { relevanceMap[it.id] ?: 0 }
                        .thenByDescending { it.downloadCount }
                )
            val recommended = (rotatedPriority + otherEducationalDocs).distinctBy { it.id }.take(40)

            val allOrderedPool = (targetClassDocs + otherClassDocs).distinctBy { it.id }

            val popular = (targetClassDocs + otherEducationalDocs)
                .distinctBy { it.id }
                .sortedWith(
                    compareByDescending<DocumentEntity> { gradeTier(it) }
                        .thenByDescending { it.downloadCount }
                        .thenByDescending { it.rating }
                )
                .take(25)

            val recent = allOrderedPool
                .sortedWith(
                    compareByDescending<DocumentEntity> { gradeTier(it) }
                        .thenByDescending { it.publicationDateMillis }
                )
                .take(30)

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
            val allCatalogDocs = (recommended + popular + recent + scannedAndExam + downloadedDocsList).distinctBy { it.id }
            val hasNovelReadingHistory = recent.any { isRomanDoc(it) } ||
                preferredSubjects.any { it.contains("roman") || it.contains("littérat") || it.contains("lecture") }
            val recentSubjectNames = recent.mapTo(HashSet()) { it.subject.lowercase() }

            val pourToiCandidates = allCatalogDocs.filter { doc ->
                !(isRomanDoc(doc) && !hasNovelReadingHistory)
            }.ifEmpty { allCatalogDocs }

            val tabPourToi = pourToiCandidates.map { doc ->
                var s = if (doc.id in cycleMatchedIds) 100f else 0f
                s += (relevanceMap[doc.id] ?: 0).toFloat()
                val subjLower = doc.subject.lowercase()
                if (preferredSubjects.any { subjLower.contains(it) || it.contains(subjLower) }) s += 20f
                if (subjLower in recentSubjectNames) s += 15f
                if (doc.docType in listOf("Examen", "Sujet", "Annales", "Cours", "Devoir", "Fiche")) s += 10f
                s += (doc.rating * 2f) + (doc.downloadCount.coerceAtMost(50) * 0.1f)
                doc to s
            }.sortedByDescending { it.second }.map { it.first }.let { list ->
                if (random != null && list.size > 6) {
                    val anchor = list.take(3)
                    val rotated = list.drop(3).shuffled(random)
                    (anchor + rotated).take(24)
                } else {
                    list.take(24)
                }
            }

            val examList = allCatalogDocs.filter { doc ->
                doc.category.contains("Examen", ignoreCase = true) ||
                doc.category.contains("Sujet", ignoreCase = true) ||
                doc.category.contains("BEPC", ignoreCase = true) ||
                doc.category.contains("BAC", ignoreCase = true) ||
                doc.category.contains("Composition", ignoreCase = true) ||
                doc.docType in listOf("Sujet", "Examen", "Devoir", "Composition", "Corrigé")
            }
            val tabExam = if (random != null && examList.size > 6) {
                examList.shuffled(random).take(24)
            } else {
                examList.take(24)
            }

            val scannedList = allCatalogDocs.filter { doc ->
                doc.imageUrisJson != null ||
                doc.id.startsWith("doc_scan_") ||
                doc.docType in listOf("Devoir", "Composition", "Examen Blanc")
            }.sortedByDescending { it.publicationDateMillis }
            val tabScanned = if (random != null && scannedList.size > 6) {
                scannedList.shuffled(random).take(24)
            } else {
                scannedList.take(24)
            }

            val coursesList = allCatalogDocs.filter { doc ->
                doc.docType in listOf("Cours", "Exercices", "Fiche", "Livre", "Manuel") ||
                doc.category in listOf("Cours", "Leçon", "Exercices", "Général")
            }
            val tabCourses = if (random != null && coursesList.size > 6) {
                coursesList.shuffled(random).take(24)
            } else {
                coursesList.take(24)
            }

            val tabTopRated = allCatalogDocs
                .sortedWith(compareByDescending<DocumentEntity> { it.rating }.thenByDescending { it.downloadCount })
                .take(24)

            val tabNovel = allCatalogDocs.filter { isRomanDoc(it) }.take(24)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = if (random != null && recommended.size > 6) recommended.shuffled(random).take(20) else recommended,
                popularDocs = popular,
                recentDocs = recent,
                interestDocs = interestDocs,
                examDocs = exams,
                scannedAndExamDocs = scannedAndExam,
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
                isSyncing = _isSyncing.value,
                syncError = networkError
            )
        }
    }.flowOn(Dispatchers.Default)
    .onEach { state ->
        if (state is HomeUiState.Success) {
            cachedSuccessByUser = state.currentUser?.id to state
        }
    }
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.Lazily,
        initialValue = cachedSuccessByUser?.takeIf { it.first == authRepository.currentUserId.value }?.second ?: HomeUiState.Loading
    )

    fun refreshHomeContent() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _refreshSeed.value = System.currentTimeMillis()
            try {
                if (NetworkHelper.isOnline(context)) {
                    repository.syncFromCloud(force = true)
                }
            } finally {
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
                    _isSyncing.value = false
                }
            }
        }
    }
}
