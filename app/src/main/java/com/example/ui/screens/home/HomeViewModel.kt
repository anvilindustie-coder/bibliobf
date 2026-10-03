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

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val isOnlineFlow: Flow<Boolean> = NetworkHelper.observeNetwork(context)

    // Combine de manière réactive toutes les données locales Room et l'état réseau
    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.getCurrentUserFlow().catch { emit(null) },
        repository.getAllVisibleDocuments().catch { emit(emptyList<DocumentEntity>()) },
        repository.getAllDownloads().catch { emit(emptyList<DownloadEntity>()) },
        isOnlineFlow,
        repository.networkErrorState
    ) { user: UserEntity?, rawDocs: List<DocumentEntity>, downloads: List<DownloadEntity>, isOnline: Boolean, networkError: String? ->
        val allDocs = rawDocs.filter { doc ->
            val t = doc.title.trim()
            val isTest = t.contains("Test Document", ignoreCase = true) ||
                         t.contains("BiblioBF Test", ignoreCase = true) ||
                         t.startsWith("Doc 17") ||
                         t.startsWith("Doc 18") ||
                         t.startsWith("Doc 19") ||
                         (t.startsWith("Doc ") && t.substringAfter("Doc ").firstOrNull()?.isDigit() == true) ||
                         t.equals("Test", ignoreCase = true) ||
                         t.equals("Untitled", ignoreCase = true)
            !isTest
        }
        val userGrade = user?.gradeLevel ?: "3e"
        val userSeries = user?.seriesOrOption ?: "Enseignement Général"
        val isTechnicalStudent = GradeMatcher.isTechnicalStudent(userGrade, userSeries)
        val techSeriesCode = GradeMatcher.extractTechnicalSeries(userGrade, userSeries)
        val downloadedDocIds = downloads.map { it.docId }.toSet()
        val downloadedDocsList = allDocs.filter { it.id in downloadedDocIds }

        // Matières préférées / Centres d'intérêt de l'utilisateur
        val preferredSubjects = user?.preferredSubjects?.split(",", ";", "/")
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() } ?: emptyList()

        if (!isOnline) {
            // MODE HORS-LIGNE : Documents téléchargés par l'utilisateur pour sa classe
            val offlineGradeDocs = downloadedDocsList.filter { GradeMatcher.isGradeStrictlyMatching(it, userGrade, userSeries) }
            val displayDocs = if (offlineGradeDocs.isNotEmpty()) offlineGradeDocs else downloadedDocsList

            val offlineRecommended = offlineGradeDocs
                .sortedByDescending { GradeMatcher.calculateRelevanceScore(it, userGrade, userSeries, preferredSubjects) }
                .take(20)

            // Les plus téléchargés / les mieux notés de sa classe
            val offlinePopular = offlineGradeDocs
                .sortedWith(
                    compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating }
                ).take(15)

            val offlineScannedAndExam = offlineGradeDocs.filter {
                it.imageUrisJson != null ||
                it.id.startsWith("doc_scan_") ||
                it.docType in listOf("Devoir", "Composition", "Examen Blanc", "Sujet", "Sujet d'examen") ||
                it.category in listOf("BEPC", "BAC", "BAC Général", "BAC Technologique", "Composition", "Concours", "Devoirs & Compositions", "BEP", "CAP")
            }.sortedByDescending { it.publicationDateMillis }

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = if (offlineRecommended.isNotEmpty()) offlineRecommended else displayDocs,
                popularDocs = offlinePopular,
                recentDocs = if (offlineGradeDocs.isNotEmpty()) offlineGradeDocs else displayDocs,
                interestDocs = if (offlineRecommended.isNotEmpty()) offlineRecommended else displayDocs,
                examDocs = offlineGradeDocs.filter { 
                    it.category.contains("Examen", ignoreCase = true) || 
                    it.category.contains("Sujet", ignoreCase = true) || 
                    it.docType.contains("Examen", ignoreCase = true) || 
                    it.docType.contains("Sujet", ignoreCase = true) || 
                    it.title.contains("BEPC", ignoreCase = true) || 
                    it.title.contains("BAC", ignoreCase = true) ||
                    it.title.contains("BEP", ignoreCase = true) ||
                    it.title.contains("CAP", ignoreCase = true)
                },
                scannedAndExamDocs = offlineScannedAndExam,
                downloadedDocs = downloadedDocsList,
                isOnline = false,
                unreadNotifsCount = 0,
                activeReadingProgress = null,
                activeDocument = null,
                isSyncing = false,
                syncError = null
            )
        } else {
            // MODE EN LIGNE :
            // Sélection STRICTEMENT réservée à la classe, la filière (technique vs générale) et la série de l'élève
            val exactMatchedDocs = allDocs.filter { GradeMatcher.isGradeStrictlyMatching(it, userGrade, userSeries) }
            val matchedDocs = if (exactMatchedDocs.isNotEmpty()) {
                exactMatchedDocs
            } else {
                // Secours intelligent : si la classe exacte n'a pas encore de document spécifique,
                // afficher les documents du même cycle scolaire (Lycée vs Collège vs Technique)
                val userLevel = GradeMatcher.extractBaseLevel(userGrade)
                allDocs.filter { doc ->
                    val docLevel = GradeMatcher.extractBaseLevel(doc.gradeLevel)
                    if (isTechnicalStudent) {
                        GradeMatcher.isTechnicalDocument(doc)
                    } else if (GradeMatcher.isTechnicalDocument(doc)) {
                        false
                    } else if (userLevel in listOf("6e", "5e", "4e", "3e")) {
                        docLevel in listOf("6e", "5e", "4e", "3e")
                    } else {
                        docLevel in listOf("2nde", "1ere", "tle")
                    }
                }
            }

            // 1. Recommandations personnalisées STRICTES pour sa classe (aucun document d'une autre classe) :
            val recommended = matchedDocs
                .sortedByDescending { GradeMatcher.calculateRelevanceScore(it, userGrade, userSeries, preferredSubjects) }
                .take(25)

            // 2. Les plus consultés et mieux notés de SA classe :
            val popular = matchedDocs
                .sortedWith(
                    compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating }
                )
                .take(15)

            // 3. Dernières publications de SA classe :
            val recent = matchedDocs
                .sortedByDescending { it.publicationDateMillis }
                .take(20)

            // 4. Documents selon les centres d'intérêt de SA classe :
            val interestDocs = if (preferredSubjects.isNotEmpty()) {
                val matched = matchedDocs.filter { doc ->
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

            // 5. Annales & examens adaptés STRICTEMENT à sa classe :
            val exams = matchedDocs.filter {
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
            }.sortedByDescending { it.publicationDateMillis }.take(20)

            // 6. Sujets scannés récents & devoirs des lycées de SA classe :
            val scannedAndExam = matchedDocs.filter { doc ->
                doc.imageUrisJson != null ||
                doc.id.startsWith("doc_scan_") ||
                doc.docType in listOf("Devoir", "Composition", "Examen Blanc", "Sujet", "Sujet d'examen") ||
                doc.category in listOf("BEPC", "BAC", "BAC Général", "BAC Technologique", "Composition", "Concours", "Devoirs & Compositions", "BEP", "CAP")
            }.sortedByDescending { it.publicationDateMillis }.take(25)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = recommended,
                popularDocs = popular,
                recentDocs = recent,
                interestDocs = interestDocs,
                examDocs = exams,
                scannedAndExamDocs = scannedAndExam,
                downloadedDocs = downloadedDocsList,
                isOnline = true,
                unreadNotifsCount = 0,
                activeReadingProgress = null,
                activeDocument = null,
                isSyncing = _isSyncing.value,
                syncError = networkError
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState.Loading
    )

    fun triggerCloudSync() {
        viewModelScope.launch {
            if (NetworkHelper.isOnline(context)) {
                _isSyncing.value = true
                try {
                    repository.syncFromCloud()
                } finally {
                    _isSyncing.value = false
                }
            }
        }
    }
}
