package com.example.ui.screens.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.DocumentEntity
import com.example.data.model.DownloadEntity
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
        val downloadedDocIds = downloads.map { it.docId }.toSet()
        val downloadedDocsList = allDocs.filter { it.id in downloadedDocIds }

        // Matières préférées / Centres d'intérêt de l'utilisateur
        val preferredSubjects = user?.preferredSubjects?.split(",", ";", "/")
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() } ?: emptyList()

        if (!isOnline) {
            // MODE HORS-LIGNE : Documents téléchargés par l'utilisateur
            val offlineGradeDocs = downloadedDocsList.filter { GradeMatcher.matchesGrade(it.gradeLevel, userGrade) }
            val displayDocs = if (offlineGradeDocs.isNotEmpty()) offlineGradeDocs else downloadedDocsList

            val offlineRecommended = if (preferredSubjects.isNotEmpty()) {
                val (priority, others) = displayDocs.partition { doc ->
                    preferredSubjects.any { sub ->
                        doc.subject.lowercase().contains(sub) ||
                        doc.title.lowercase().contains(sub) ||
                        doc.contentKeywords.lowercase().contains(sub)
                    }
                }
                priority + others
            } else {
                displayDocs
            }

            // Les plus téléchargés : Uniquement si téléchargements réels (> 0)
            val offlinePopular = displayDocs
                .filter { it.downloadCount > 0 }
                .sortedWith(
                    compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating }
                ).take(15)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = offlineRecommended,
                popularDocs = offlinePopular,
                recentDocs = displayDocs,
                interestDocs = offlineRecommended,
                examDocs = displayDocs.filter { 
                    it.category.contains("Examen", ignoreCase = true) || 
                    it.docType.contains("Examen", ignoreCase = true) || 
                    it.title.contains("BEPC", ignoreCase = true) || 
                    it.title.contains("BAC", ignoreCase = true) 
                },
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
            // Sélection des documents pour la classe de l'élève (sans masquer les autres matières)
            val gradeDocs = allDocs.filter { GradeMatcher.matchesGrade(it.gradeLevel, userGrade) }
            val classAvailableDocs = if (gradeDocs.isNotEmpty()) gradeDocs else allDocs

            // 1. Recommandations pour la classe :
            // Les documents correspondant aux matières d'intérêt sont placés en premier (prioritaires),
            // mais l'ensemble des documents de la classe restent accessibles et suggérés !
            val recommended = if (preferredSubjects.isNotEmpty()) {
                val (priorityDocs, otherDocs) = classAvailableDocs.partition { doc ->
                    preferredSubjects.any { sub ->
                        doc.subject.lowercase().contains(sub) ||
                        doc.title.lowercase().contains(sub) ||
                        doc.contentKeywords.lowercase().contains(sub)
                    }
                }
                priorityDocs + otherDocs
            } else {
                classAvailableDocs
            }

            // 2. Les plus téléchargés :
            // STRICTEMENT les documents ayant un compteur de téléchargement réel (downloadCount > 0) !
            // Si aucun document n'a de téléchargements, la liste est vide et la section ne s'affiche pas.
            val popular = classAvailableDocs
                .filter { it.downloadCount > 0 }
                .sortedWith(
                    compareByDescending<DocumentEntity> { it.downloadCount }.thenByDescending { it.rating }
                )
                .take(15)

            // 3. Dernières publications de la classe :
            val recent = classAvailableDocs
                .sortedByDescending { it.publicationDateMillis }
                .take(15)

            // 4. Documents selon les centres d'intérêt spécifiques
            val interestDocs = if (preferredSubjects.isNotEmpty()) {
                val matched = classAvailableDocs.filter { doc ->
                    preferredSubjects.any { sub ->
                        doc.subject.lowercase().contains(sub) ||
                        doc.title.lowercase().contains(sub) ||
                        doc.contentKeywords.lowercase().contains(sub)
                    }
                }
                if (matched.isNotEmpty()) matched else classAvailableDocs
            } else {
                classAvailableDocs
            }

            // 5. Annales & examens
            val exams = classAvailableDocs.filter {
                it.category.contains("Examen", ignoreCase = true) ||
                it.category.contains("Sujet", ignoreCase = true) ||
                it.title.contains("BEPC", ignoreCase = true) ||
                it.title.contains("BAC", ignoreCase = true) ||
                it.docType.contains("Examen", ignoreCase = true)
            }.take(15)

            HomeUiState.Success(
                currentUser = user,
                recommendedDocs = recommended,
                popularDocs = popular,
                recentDocs = recent,
                interestDocs = interestDocs,
                examDocs = exams,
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
