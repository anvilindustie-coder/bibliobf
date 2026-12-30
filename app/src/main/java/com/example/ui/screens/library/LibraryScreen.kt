package com.example.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.download.AppDownloadManager
import com.example.data.download.DownloadStatus
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.BookCoverCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SkeletonLibraryGrid
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.DocumentExportHelper
import com.example.util.GradeMatcher
import com.example.util.AdaptiveOfflinePack
import com.example.util.NetworkHelper
import com.example.util.OfflinePackBuilder
import com.example.util.OfflineStorageHelper
import com.example.util.PdfStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LIB_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val LIB_NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]")
private val LIB_WS_REGEX = Regex("\\s+")

private fun normalizeLibText(input: String): String {
    return java.text.Normalizer.normalize(input.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(LIB_DIACRITICS_REGEX, "")
        .replace(LIB_NON_ALNUM_REGEX, " ")
        .replace(LIB_WS_REGEX, " ")
        .trim()
}

private fun matchesLibQuery(doc: com.example.data.model.DocumentEntity, query: String): Boolean {
    return com.example.util.SmartDocumentSearch.matches(doc, query)
}

@Composable
fun LibraryScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToReader: (String, Int) -> Unit = { _, _ -> },
    onNavigateToUpload: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"
    val userGrade = currentUser?.gradeLevel ?: "3e"
    val isDark = ThemeState.isDarkMode
    val snackbarHostState = remember { SnackbarHostState() }
    var isSyncing by remember { mutableStateOf(false) }

    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }.collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))

    val downloadsRaw by repository.getAllDownloads().collectAsStateWithLifecycle(initialValue = null)
    val favoriteIdsRaw by repository.getUserFavoriteDocIds(userId).collectAsStateWithLifecycle(initialValue = null)
    val allDocsRaw by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = null)
    val myUploadsRaw by repository.getDocumentsByAuthorOrName(userId, currentUser?.fullName ?: "").collectAsStateWithLifecycle(initialValue = null)
    val downloads = downloadsRaw ?: emptyList()
    val favoriteIds = favoriteIdsRaw ?: emptyList()
    val allDocs = allDocsRaw ?: emptyList()
    val myUploads = myUploadsRaw ?: emptyList()
    val downloadStates by AppDownloadManager.downloadStates.collectAsStateWithLifecycle()
    val readingHistory by repository.getUserReadingHistory(userId).collectAsStateWithLifecycle(initialValue = emptyList())

    val downloadedDocsState by produceState(
        initialValue = emptyList<com.example.data.model.DocumentEntity>() to true,
        allDocsRaw,
        downloadsRaw
    ) {
        val docs = allDocsRaw
        val dls = downloadsRaw
        if (docs == null || dls == null) {
            value = value.first to true
        } else {
            value = value.first to true
            val resolved = withContext(Dispatchers.IO) {
                val dbIds = dls.mapTo(HashSet()) { it.docId }
                val cachedIds = PdfStorageManager.getAllCachedDocIds(context)
                docs.filter { doc ->
                    val rawId = doc.id.removePrefix("doc_")
                    doc.id in dbIds || doc.id in cachedIds || rawId in cachedIds
                }
            }
            value = resolved to false
        }
    }
    val downloadedDocs = downloadedDocsState.first
    val isDownloadedLoading = downloadedDocsState.second

    // Analyse comportementale de l'élève (matières favorites, lectures réelles, appétence pour les romans)
    val userPreferredSubjects = remember(currentUser?.preferredSubjects) {
        currentUser?.preferredSubjects?.split(",", ";")?.map { it.trim().lowercase() }?.filter { it.isNotBlank() } ?: emptyList()
    }
    val readDocIds = remember(readingHistory) { readingHistory.mapTo(HashSet()) { it.docId } }
    val userReadDocs = remember(allDocs, readDocIds) { allDocs.filter { it.id in readDocIds } }
    val hasNovelReadingInterest = remember(userReadDocs, userPreferredSubjects) {
        userReadDocs.any {
            it.docType.equals("Roman", ignoreCase = true) ||
            it.category.equals("Roman", ignoreCase = true) ||
            it.category in com.example.data.model.EducationTaxonomy.NOVEL_GENRES
        } || userPreferredSubjects.any { it.contains("roman") || it.contains("littérat") || it.contains("lecture") }
    }

    // When offline, do NOT show the "All documents" tab, show Downloads first!
    val tabKeys = remember(isOnline) {
        if (!isOnline) {
            listOf("downloads", "favorites", "my_uploads")
        } else {
            listOf("all", "downloads", "favorites", "my_uploads")
        }
    }

    var selectedTabKey by remember(isOnline) {
        mutableStateOf(if (!isOnline) "downloads" else "all")
    }

    LaunchedEffect(isOnline) {
        if (!isOnline && selectedTabKey == "all") {
            selectedTabKey = "downloads"
        }
    }

    // Multi-selection state for downloaded documents
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedDocIds = remember { mutableStateListOf<String>() }
    var docToDeleteSingle by remember { mutableStateOf<com.example.data.model.DocumentEntity?>(null) }
    var showBulkDeleteConfirmDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = isSelectionMode) {
        selectedDocIds.clear()
        isSelectionMode = false
    }

    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val tabTitles = tabKeys.map { key ->
        when (key) {
            "all" -> AppStrings.t("library_tab_all")
            "downloads" -> AppStrings.t("library_tab_downloads")
            "favorites" -> AppStrings.t("library_tab_favorites")
            "my_uploads" -> AppStrings.t("library_tab_my_uploads")
            else -> ""
        }
    }

    // Filter states
    var selectedGradeFilter by remember { mutableStateOf("Ma classe") }
    var selectedSubjectFilter by remember { mutableStateOf("Toutes") }
    var selectedTypeFilter by remember { mutableStateOf("Tous") }

    // Auto-sync on screen start when online
    LaunchedEffect(isOnline) {
        if (isOnline) {
            isSyncing = true
            try {
                repository.syncFromCloud()
            } finally {
                isSyncing = false
            }
        }
    }

    // Calcul de pertinence, filtrage et recherche entièrement sur Dispatchers.Default (zéro ANR)
    val userSeries = currentUser?.seriesOrOption
    val query = remember(searchQuery) { normalizeLibText(searchQuery) }

    val tab0State by produceState(
        initialValue = emptyList<com.example.data.model.DocumentEntity>() to true,
        allDocsRaw,
        downloadedDocsState,
        isOnline,
        selectedGradeFilter,
        selectedSubjectFilter,
        selectedTypeFilter,
        userGrade,
        userSeries,
        hasNovelReadingInterest,
        userPreferredSubjects,
        userReadDocs,
        query
    ) {
        val rawAll = allDocsRaw
        if ((isOnline && rawAll == null) || (!isOnline && isDownloadedLoading)) {
            value = value.first to true
            return@produceState
        }
        value = value.first to true
        val computed = withContext(Dispatchers.Default) {
            val baseDocs = if (!isOnline) downloadedDocs else (rawAll ?: emptyList())
            val filtered = baseDocs.filter { doc ->
                val matchGrade = when (selectedGradeFilter) {
                    "Ma classe", "Tous" -> true
                    else -> GradeMatcher.isSameCycleOrGrade(doc, selectedGradeFilter, userSeries) ||
                            doc.gradeLevel.contains(selectedGradeFilter, ignoreCase = true) ||
                            doc.category.contains(selectedGradeFilter, ignoreCase = true)
                }
                val matchSubject = selectedSubjectFilter == "Toutes" || doc.subject.contains(selectedSubjectFilter, ignoreCase = true)
                val matchType = when (selectedTypeFilter) {
                    "Romans" -> doc.docType.equals("Roman", ignoreCase = true) || doc.category.contains("Roman", ignoreCase = true) || doc.category in com.example.data.model.EducationTaxonomy.NOVEL_GENRES
                    "Sujets" -> doc.docType.contains("Sujet", ignoreCase = true) || doc.docType.contains("Examen", ignoreCase = true) || doc.docType.contains("Corrigé", ignoreCase = true) || doc.category.contains("BEPC", ignoreCase = true) || doc.category.contains("BAC", ignoreCase = true) || doc.category.contains("Examen", ignoreCase = true) || doc.category.contains("Concours", ignoreCase = true)
                    "Cours" -> !doc.docType.equals("Roman", ignoreCase = true) && (doc.docType.contains("Cours", ignoreCase = true) || doc.docType.contains("Livre", ignoreCase = true) || doc.docType.contains("Manuel", ignoreCase = true) || doc.category.contains("Cours", ignoreCase = true) || doc.category.contains("Leçon", ignoreCase = true))
                    "Exercices" -> doc.docType.contains("Exercice", ignoreCase = true) || doc.docType.contains("Fiche", ignoreCase = true) || doc.docType.contains("TD", ignoreCase = true) || doc.docType.contains("TP", ignoreCase = true)
                    "Devoirs" -> doc.docType.contains("Devoir", ignoreCase = true) || doc.docType.contains("Composition", ignoreCase = true) || doc.category.contains("Composition", ignoreCase = true) || doc.category.contains("Devoir", ignoreCase = true)
                    else -> true
                }
                matchGrade && matchSubject && matchType
            }

            val activeGradeRef = if (selectedGradeFilter == "Ma classe") userGrade else if (selectedGradeFilter == "Tous") "" else selectedGradeFilter
            val normActiveGrade = GradeMatcher.normalizeGrade(activeGradeRef)
            val readSubjects = userReadDocs.mapTo(HashSet()) { it.subject.lowercase() }

            // Pré-calcul du score 1 fois par document au lieu de 2*N*log(N) appels
            val scoredList = filtered.map { doc ->
                var score = 0f
                val titleLower = doc.title.lowercase()
                val subjectLower = doc.subject.lowercase()
                val normDocGrade = GradeMatcher.normalizeGrade(doc.gradeLevel)

                if (activeGradeRef.isNotBlank()) {
                    when {
                        normActiveGrade.isNotBlank() && (normDocGrade == normActiveGrade || normDocGrade.contains(normActiveGrade)) -> score += 120f
                        GradeMatcher.isSameCycleOrGrade(doc, activeGradeRef, userSeries) -> score += 80f
                    }
                }

                if (userGrade.contains("3e", ignoreCase = true) && (titleLower.contains("bepc") || titleLower.contains("brevet") || titleLower.contains("3e"))) score += 25f
                if (userGrade.contains("Terminale", ignoreCase = true) && (titleLower.contains("bac") || titleLower.contains("terminale"))) score += 25f
                if (userGrade.contains("1ère", ignoreCase = true) && (titleLower.contains("1ère") || titleLower.contains("première"))) score += 20f

                if (doc.docType.contains("Corrigé", ignoreCase = true) || titleLower.contains("corrigé")) score += 20f
                if (doc.docType in listOf("Examen", "Sujet", "Annales", "Devoir", "Composition")) score += 15f
                if (doc.docType in listOf("Cours", "Fiche")) score += 10f

                if (userPreferredSubjects.any { subjectLower.contains(it) || it.contains(subjectLower) }) score += 20f
                if (readSubjects.contains(subjectLower)) score += 15f

                val isNovel = doc.docType.equals("Roman", ignoreCase = true) ||
                    doc.category.equals("Roman", ignoreCase = true) ||
                    doc.category in com.example.data.model.EducationTaxonomy.NOVEL_GENRES
                if (isNovel && !hasNovelReadingInterest && selectedSubjectFilter == "Toutes") {
                    score -= 25f
                }

                score += (doc.rating * 2f) + (doc.downloadCount.coerceAtMost(50) * 0.1f)
                doc to score
            }.sortedByDescending { it.second }.map { it.first }

            val finalDocs = if (query.isNotBlank()) {
                val parsedLib = com.example.util.SmartDocumentSearch.parseQuery(searchQuery)
                val scopedMatches = scoredList.mapNotNull { doc ->
                    val m = com.example.util.SmartDocumentSearch.scoreDocument(doc, parsedLib)
                        ?: return@mapNotNull null
                    Triple(doc, m.matchedContentCount, m.score)
                }.sortedWith(
                    compareByDescending<Triple<com.example.data.model.DocumentEntity, Int, Int>> { it.second }
                        .thenByDescending { it.third }
                ).map { it.first }

                val normUserG = GradeMatcher.normalizeGrade(userGrade)
                val allMatches = baseDocs.mapNotNull { doc ->
                    val m = com.example.util.SmartDocumentSearch.scoreDocument(doc, parsedLib)
                        ?: return@mapNotNull null
                    val tier = when {
                        userGrade.isNotBlank() && normUserG.isNotBlank() && GradeMatcher.normalizeGrade(doc.gradeLevel).contains(normUserG) -> 2
                        userGrade.isNotBlank() && GradeMatcher.isSameCycleOrGrade(doc, userGrade, userSeries) -> 1
                        else -> 0
                    }
                    Triple(doc, m.matchedContentCount, m.score + tier * 25)
                }.sortedWith(
                    compareByDescending<Triple<com.example.data.model.DocumentEntity, Int, Int>> { it.second }
                        .thenByDescending { it.third }
                ).map { it.first }

                if (scopedMatches.isNotEmpty()) {
                    val seenIds = scopedMatches.mapTo(HashSet()) { it.id }
                    scopedMatches + allMatches.filter { it.id !in seenIds }
                } else {
                    allMatches
                }
            } else {
                if (!isOnline && scoredList.isEmpty()) downloadedDocs else scoredList
            }
            finalDocs to false
        }
        value = computed
    }
    val displayDocsForTab0 = tab0State.first
    val isComputingTab0 = tab0State.second

    val favoriteDocsState by produceState(
        initialValue = emptyList<com.example.data.model.DocumentEntity>() to true,
        allDocsRaw,
        favoriteIdsRaw,
        downloadedDocsState,
        isOnline,
        query
    ) {
        val rawAll = allDocsRaw
        val rawFavs = favoriteIdsRaw
        if (rawFavs == null || (isOnline && rawAll == null) || (!isOnline && isDownloadedLoading)) {
            value = value.first to true
            return@produceState
        }
        value = value.first to true
        val resolved = withContext(Dispatchers.Default) {
            val favSet = rawFavs.toHashSet()
            val base = (if (!isOnline) downloadedDocs else (rawAll ?: emptyList())).filter { it.id in favSet }
            if (query.isBlank()) base else base.filter { matchesLibQuery(it, query) }
        }
        value = resolved to false
    }
    val favoriteDocs = favoriteDocsState.first
    val isFavoritesLoading = favoriteDocsState.second

    val downloadedDocsFilteredState by produceState(
        initialValue = emptyList<com.example.data.model.DocumentEntity>() to true,
        downloadedDocsState,
        query
    ) {
        if (isDownloadedLoading) {
            value = value.first to true
            return@produceState
        }
        value = value.first to true
        val resolved = withContext(Dispatchers.Default) {
            if (query.isBlank()) downloadedDocs else downloadedDocs.filter { matchesLibQuery(it, query) }
        }
        value = resolved to false
    }
    val downloadedDocsFiltered = downloadedDocsFilteredState.first
    val isDownloadsFilteredLoading = downloadedDocsFilteredState.second

    val myUploadsFilteredState by produceState(
        initialValue = emptyList<com.example.data.model.DocumentEntity>() to true,
        myUploadsRaw,
        query
    ) {
        val rawUploads = myUploadsRaw
        if (rawUploads == null) {
            value = value.first to true
            return@produceState
        }
        value = value.first to true
        val resolved = withContext(Dispatchers.Default) {
            if (query.isBlank()) rawUploads else rawUploads.filter { matchesLibQuery(it, query) }
        }
        value = resolved to false
    }
    val myUploadsFiltered = myUploadsFilteredState.first
    val isMyUploadsLoading = myUploadsFilteredState.second

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (isSelectionMode) {
                // Contextual Selection Action Bar
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    selectedDocIds.clear()
                                    isSelectionMode = false
                                }
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Fermer la sélection",
                                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${selectedDocIds.size} sélectionné${if (selectedDocIds.size > 1) "s" else ""}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Select All / Deselect All
                            IconButton(
                                onClick = {
                                    if (selectedDocIds.size == downloadedDocs.size) {
                                        selectedDocIds.clear()
                                    } else {
                                        selectedDocIds.clear()
                                        selectedDocIds.addAll(downloadedDocs.map { it.id })
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (selectedDocIds.size == downloadedDocs.size && downloadedDocs.isNotEmpty()) Icons.Filled.Deselect else Icons.Filled.SelectAll,
                                    contentDescription = "Tout sélectionner",
                                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary
                                )
                            }

                            // Share Action
                            IconButton(
                                onClick = {
                                    val docsToShare = downloadedDocs.filter { selectedDocIds.contains(it.id) }
                                    DocumentExportHelper.exportMultipleDocuments(context, docsToShare)
                                },
                                enabled = selectedDocIds.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Partager",
                                    tint = if (selectedDocIds.isNotEmpty()) (if (isDark) SkyBlueLight else AcademicBluePrimary) else Color.Gray
                                )
                            }

                            // Delete Action
                            IconButton(
                                onClick = { showBulkDeleteConfirmDialog = true },
                                enabled = selectedDocIds.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Supprimer",
                                    tint = if (selectedDocIds.isNotEmpty()) Color(0xFFEF4444) else Color.Gray
                                )
                            }
                        }
                    }
                }
            } else if (isSearchActive) {
                // Barre de recherche directe dans la bibliothèque
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    color = MaterialTheme.colorScheme.background,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                isSearchActive = false
                                searchQuery = ""
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Fermer la recherche",
                                tint = SlateBluePrimary
                            )
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Rechercher dans la bibliothèque...", fontSize = 13.5.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_library_search"),
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Effacer", modifier = Modifier.size(18.dp))
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SlateBluePrimary,
                                unfocusedBorderColor = if (isDark) Color(0x33FFFFFF) else Color(0x22000000)
                            )
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (!isOnline) AppStrings.t("library_offline_mode") else AppStrings.t("library_title"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1
                        )
                        Text(
                            text = if (!isOnline) "Consultation hors connexion" else "Ressources pédagogiques du Burkina Faso",
                            fontSize = 11.5.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            maxLines = 1
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Bouton Recherche directe dans la bibliothèque
                        IconButton(
                            onClick = { isSearchActive = true },
                            modifier = Modifier.testTag("btn_library_search")
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Rechercher",
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        IconButton(
                            onClick = onNavigateToUpload,
                            modifier = Modifier.testTag("btn_library_add")
                        ) {
                            Icon(
                                Icons.Filled.AddCircle,
                                contentDescription = "Ajouter un document",
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
                .testTag("screen_library")
        ) {
            // Offline banner alert when not connected
            if (!isOnline) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFEF4444).copy(alpha = if (isDark) 0.16f else 0.10f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mode hors-ligne • Documents disponibles sans connexion",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626)
                        )
                    }
                }
            }

            // Tab Selector
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    tabTitles.forEachIndexed { index, title ->
                        val tabKey = tabKeys[index]
                        val isSelected = selectedTabKey == tabKey
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedTabKey = tabKey },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) SlateBluePrimary else Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            val allGridState = rememberLazyGridState()
            val isAllGridAtTop by remember {
                derivedStateOf {
                    allGridState.firstVisibleItemIndex == 0 && allGridState.firstVisibleItemScrollOffset <= 12
                }
            }

            LaunchedEffect(allGridState) {
                androidx.compose.runtime.snapshotFlow { allGridState.firstVisibleItemIndex }
                    .collect { idx ->
                        if (idx > 0 && allGridState.isScrollInProgress) {
                            com.example.ui.components.FloatingAiBubbleState.notifyScrollActivity("library")
                        }
                    }
            }

            LaunchedEffect(selectedGradeFilter, selectedSubjectFilter, selectedTypeFilter, query) {
                if (allGridState.firstVisibleItemIndex > 0 || allGridState.firstVisibleItemScrollOffset > 0) {
                    allGridState.scrollToItem(0)
                }
            }

            // Secondary Filter Chips for "Tout" tab: expanded at top, auto-collapsed with smooth animation on scroll
            AnimatedVisibility(
                visible = selectedTabKey == "all" && isAllGridAtTop,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top
                ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(animationSpec = tween(durationMillis = 160))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    // Grade Level Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Ma classe", "Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BEP 1", "BEP 2", "Bac Pro 1", "Bac Pro 2", "Bac Pro", "CAP", "BEPC", "BAC").forEach { grade ->
                            val chipLabel = if (grade == "Ma classe") "Ma classe ($userGrade)" else grade
                            FilterChip(
                                selected = selectedGradeFilter == grade,
                                onClick = { selectedGradeFilter = grade },
                                label = { Text(chipLabel, fontSize = 11.sp, fontWeight = if (selectedGradeFilter == grade) FontWeight.Bold else FontWeight.Normal) },
                                modifier = Modifier.heightIn(min = 32.dp)
                            )
                        }
                    }

                    // Subject Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Toutes", "Mathématiques", "Physique-Chimie", "SVT", "Français", "Histoire-Géographie", "Philosophie", "Anglais").forEach { subj ->
                            FilterChip(
                                selected = selectedSubjectFilter == subj,
                                onClick = { selectedSubjectFilter = subj },
                                label = { Text(subj, fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 32.dp)
                            )
                        }
                    }

                    // Type Filter Chips (Romans, Sujets, Cours, Exercices, Devoirs)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Tous types", "Romans", "Sujets", "Cours", "Exercices", "Devoirs").forEach { typeName ->
                            val isSelected = (selectedTypeFilter == "Tous" && typeName == "Tous types") || selectedTypeFilter == typeName
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedTypeFilter = if (typeName == "Tous types") "Tous" else typeName },
                                label = { Text(typeName, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                modifier = Modifier.heightIn(min = 32.dp)
                            )
                        }
                    }
                }
            }

            // Tab Content
            when (selectedTabKey) {
                "all" -> {
                    // All Documents
                    if (!isOnline) {
                        EmptyStateView(
                            icon = Icons.Filled.CloudOff,
                            title = AppStrings.t("no_internet_title"),
                            description = "Tu es actuellement en mode hors-ligne. L'ensemble des documents en ligne nécessite une connexion Internet active.",
                            actionButtonText = AppStrings.t("btn_view_downloads"),
                            onAction = {
                                selectedTabKey = "downloads"
                            }
                        )
                    } else if (allDocsRaw == null || (allDocs.isEmpty() && isSyncing) || (isComputingTab0 && displayDocsForTab0.isEmpty())) {
                        SkeletonLibraryGrid(isDark = isDark)
                    } else if (displayDocsForTab0.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.School,
                            title = AppStrings.t("search_no_results"),
                            description = AppStrings.t("search_no_results_desc"),
                            actionButtonText = AppStrings.t("action_retry"),
                            onAction = {
                                coroutineScope.launch {
                                    isSyncing = true
                                    repository.syncFromCloud(force = true)
                                    isSyncing = false
                                }
                            }
                        )
                    } else {
                        LazyVerticalGrid(
                            state = allGridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(displayDocsForTab0, key = { "all_${it.id}" }) { doc ->
                                val isFav = favoriteIds.contains(doc.id)
                                BookCoverCard(
                                    document = doc,
                                    onClick = { onNavigateToDetail(doc.id) },
                                    isFavorite = isFav,
                                    onToggleFavorite = {
                                        coroutineScope.launch {
                                            repository.toggleFavorite(userId, doc.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                "downloads" -> {
                    // Downloads (Offline) + Adaptive Offline Packs when online
                    val activeDownloads = downloadStates.filter { it.value !is DownloadStatus.Idle && it.value !is DownloadStatus.Completed }
                    val downloadedIdSet = remember(downloadedDocs) {
                        buildSet {
                            downloadedDocs.forEach { d ->
                                add(d.id)
                                add(d.id.removePrefix("doc_"))
                            }
                        }
                    }
                    val adaptivePacks = remember(allDocs, downloadedIdSet, userGrade, userSeries, isOnline) {
                        if (!isOnline) {
                            emptyList()
                        } else {
                            OfflinePackBuilder.buildPacks(
                                allDocs = allDocs,
                                downloadedDocIds = downloadedIdSet,
                                userGrade = userGrade,
                                userSeries = userSeries
                            )
                        }
                    }
                    var wifiOnlyPacks by remember { mutableStateOf(OfflineStorageHelper.isWifiOnlyPacks(context)) }
                    var storageVersion by remember { mutableIntStateOf(0) }
                    val storageStats by produceState(
                        initialValue = 0L to 0L,
                        storageVersion,
                        downloadedIdSet,
                        activeDownloads.size
                    ) {
                        value = withContext(Dispatchers.IO) {
                            val total = OfflineStorageHelper.computeTotalOfflineBytes(context)
                            val temp = OfflineStorageHelper.computeTemporaryCacheBytes(context, downloadedIdSet)
                            total to temp
                        }
                    }
                    val totalOfflineBytes = storageStats.first
                    val tempCacheBytes = storageStats.second

                    if ((isDownloadedLoading || isDownloadsFilteredLoading) && downloadedDocsFiltered.isEmpty() && activeDownloads.isEmpty() && adaptivePacks.isEmpty()) {
                        SkeletonLibraryGrid(isDark = isDark)
                    } else if (downloadedDocsFiltered.isEmpty() && activeDownloads.isEmpty() && adaptivePacks.isEmpty() && totalOfflineBytes == 0L) {
                        EmptyStateView(
                            icon = Icons.Filled.CloudDownload,
                            title = AppStrings.t("library_empty_downloads"),
                            description = AppStrings.t("library_empty_downloads_desc")
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Adaptive Offline Packs section (online only)
                            if (isOnline && adaptivePacks.isNotEmpty()) {
                                item(span = { GridItemSpan(2) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.OfflineBolt,
                                                    contentDescription = null,
                                                    tint = SlateBluePrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Packs hors-ligne",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                            }
                                            Text(
                                                text = "Selon ton programme",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            lazyRowItems(adaptivePacks, key = { it.id }) { pack ->
                                                AdaptiveOfflinePackCard(
                                                    pack = pack,
                                                    isDark = isDark,
                                                    onDownloadPack = {
                                                        if (wifiOnlyPacks && !OfflineStorageHelper.isOnWifi(context)) {
                                                            coroutineScope.launch {
                                                                snackbarHostState.showSnackbar(
                                                                    "Connecte-toi en Wi-Fi ou désactive « Wi-Fi uniquement »."
                                                                )
                                                            }
                                                            return@AdaptiveOfflinePackCard
                                                        }
                                                        pack.docsToDownload.forEach { doc ->
                                                            AppDownloadManager.startDownload(context, userId, doc)
                                                        }
                                                        storageVersion++
                                                        val count = pack.docsToDownload.size
                                                        coroutineScope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                "$count document${if (count > 1) "s" else ""} ajouté${if (count > 1) "s" else ""} aux téléchargements."
                                                            )
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Offline storage hygiene & Wi-Fi-only pack control
                            item(span = { GridItemSpan(2) }) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("offline_storage_card"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isDark) DarkGlassSurface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Storage,
                                                    contentDescription = null,
                                                    tint = SlateBluePrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = "Stockage hors-ligne",
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = buildString {
                                                            append(OfflineStorageHelper.formatBytes(totalOfflineBytes))
                                                            append(" utilisés")
                                                            if (tempCacheBytes > 0L) {
                                                                append(" · ")
                                                                append(OfflineStorageHelper.formatBytes(tempCacheBytes))
                                                                append(" en cache")
                                                            }
                                                        },
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            TextButton(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        val freed = withContext(Dispatchers.IO) {
                                                            OfflineStorageHelper.clearTemporaryCache(context, downloadedIdSet)
                                                        }
                                                        storageVersion++
                                                        snackbarHostState.showSnackbar(
                                                            if (freed > 0L) {
                                                                "${OfflineStorageHelper.formatBytes(freed)} libérés (documents enregistrés conservés)."
                                                            } else {
                                                                "Aucun cache temporaire à nettoyer."
                                                            }
                                                        )
                                                    }
                                                },
                                                enabled = tempCacheBytes > 0L && !isDownloadedLoading,
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("btn_clean_temp_cache")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteSweep,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Nettoyer",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Wifi,
                                                    contentDescription = null,
                                                    tint = if (wifiOnlyPacks) SlateBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = "Packs en Wi-Fi uniquement",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "Protège ton forfait mobile",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Switch(
                                                checked = wifiOnlyPacks,
                                                onCheckedChange = { checked ->
                                                    wifiOnlyPacks = checked
                                                    OfflineStorageHelper.setWifiOnlyPacks(context, checked)
                                                },
                                                modifier = Modifier.testTag("switch_wifi_only_packs")
                                            )
                                        }
                                    }
                                }
                            }

                            // Active downloads section
                            if (activeDownloads.isNotEmpty()) {
                                item(span = { GridItemSpan(2) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Téléchargements en cours",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = SlateBluePrimary
                                        )
                                        activeDownloads.forEach { (docId, status) ->
                                            val targetDoc = allDocs.find { it.id == docId }
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = CardDefaults.cardColors(containerColor = SlateBlueContainer),
                                                border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.3f))
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = targetDoc?.title ?: "Document $docId",
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 13.sp,
                                                            color = SlateBluePrimary,
                                                            maxLines = 1,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = when (status) {
                                                                is DownloadStatus.Downloading -> "${(status.progress * 100).toInt()}%"
                                                                is DownloadStatus.Paused -> "En pause"
                                                                is DownloadStatus.Failed -> "Erreur"
                                                                else -> ""
                                                            },
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.sp,
                                                            color = SlateBluePrimary
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    LinearProgressIndicator(
                                                        progress = {
                                                            when (status) {
                                                                is DownloadStatus.Downloading -> status.progress
                                                                is DownloadStatus.Paused -> status.progress
                                                                else -> 0f
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(6.dp)
                                                            .clip(RoundedCornerShape(3.dp)),
                                                        color = SlateBluePrimary,
                                                        trackColor = Color.White.copy(alpha = 0.5f)
                                                    )
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.End,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (status is DownloadStatus.Downloading) {
                                                            TextButton(onClick = { AppDownloadManager.pauseDownload(docId) }) {
                                                                Text("Pause", fontSize = 11.sp)
                                                            }
                                                        } else if (targetDoc != null) {
                                                            TextButton(onClick = {
                                                                AppDownloadManager.startDownload(context, userId, targetDoc)
                                                            }) {
                                                                Text("Reprendre", fontSize = 11.sp, color = SlateBluePrimary)
                                                            }
                                                        }
                                                        TextButton(onClick = { AppDownloadManager.cancelDownload(context, docId) }) {
                                                            Text("Annuler", fontSize = 11.sp, color = Color.Gray)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(span = { GridItemSpan(2) }) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = SlateBlueContainer)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.OfflinePin, contentDescription = null, tint = SlateBluePrimary)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                val totalGradePractice = remember(allDocs, userGrade, userSeries) {
                                                    allDocs.count {
                                                        !it.isHidden &&
                                                            OfflinePackBuilder.isPracticeOrExamDoc(it) &&
                                                            GradeMatcher.isGradeStrictlyMatching(it, userGrade, userSeries)
                                                    }
                                                }
                                                val savedGradePractice = remember(downloadedDocs, userGrade, userSeries) {
                                                    downloadedDocs.count {
                                                        OfflinePackBuilder.isPracticeOrExamDoc(it) &&
                                                            GradeMatcher.isGradeStrictlyMatching(it, userGrade, userSeries)
                                                    }
                                                }
                                                Text(
                                                    text = "Documents enregistrés hors ligne",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SlateBluePrimary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val readinessText = if (totalGradePractice > 0 && isOnline) {
                                                    "$savedGradePractice/$totalGradePractice sujets prêts hors-ligne"
                                                } else if (downloadedDocs.isNotEmpty()) {
                                                    "${downloadedDocs.size} document${if (downloadedDocs.size > 1) "s" else ""} prêt${if (downloadedDocs.size > 1) "s" else ""} sans Internet"
                                                } else {
                                                    null
                                                }
                                                if (readinessText != null) {
                                                    Text(
                                                        text = readinessText,
                                                        fontSize = 10.5.sp,
                                                        color = SlateBluePrimary.copy(alpha = 0.85f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        if (!isSelectionMode && downloadedDocs.isNotEmpty()) {
                                            TextButton(
                                                onClick = {
                                                    isSelectionMode = true
                                                    selectedDocIds.clear()
                                                }
                                            ) {
                                                Text(
                                                    text = "Sélectionner",
                                                    fontSize = 11.sp,
                                                    color = SlateBluePrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    softWrap = false,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            items(downloadedDocsFiltered, key = { "dl_${it.id}" }) { doc ->
                                val isFav = favoriteIds.contains(doc.id)
                                val isSelected = selectedDocIds.contains(doc.id)
                                BookCoverCard(
                                    document = doc,
                                    onClick = {
                                        if (isSelectionMode) {
                                            if (isSelected) {
                                                selectedDocIds.remove(doc.id)
                                                if (selectedDocIds.isEmpty()) isSelectionMode = false
                                            } else {
                                                selectedDocIds.add(doc.id)
                                            }
                                        } else {
                                            onNavigateToDetail(doc.id)
                                        }
                                    },
                                    onLongClick = {
                                        isSelectionMode = true
                                        if (!selectedDocIds.contains(doc.id)) {
                                            selectedDocIds.add(doc.id)
                                        } else {
                                            selectedDocIds.remove(doc.id)
                                            if (selectedDocIds.isEmpty()) isSelectionMode = false
                                        }
                                    },
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    isFavorite = isFav,
                                    onToggleFavorite = {
                                        coroutineScope.launch {
                                            repository.toggleFavorite(userId, doc.id)
                                        }
                                    },
                                    onDeleteDownload = {
                                        docToDeleteSingle = doc
                                    }
                                )
                            }
                        }
                    }
                }

                "favorites" -> {
                    // Favorites (2-column Book Cover Grid)
                    if (isFavoritesLoading && favoriteDocs.isEmpty()) {
                        SkeletonLibraryGrid(isDark = isDark)
                    } else if (favoriteDocs.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.FavoriteBorder,
                            title = "Aucun favori pour le moment",
                            description = "Ajoutez des cours et épreuves en favoris pour les retrouver instantanément ici."
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(favoriteDocs, key = { "fav_${it.id}" }) { doc ->
                                BookCoverCard(
                                    document = doc,
                                    onClick = { onNavigateToDetail(doc.id) },
                                    isFavorite = true,
                                    onToggleFavorite = {
                                        coroutineScope.launch {
                                            repository.toggleFavorite(userId, doc.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                "my_uploads" -> {
                    // My Uploads / Shares (2-column Book Cover Grid)
                    if (isMyUploadsLoading && myUploadsFiltered.isEmpty()) {
                        SkeletonLibraryGrid(isDark = isDark)
                    } else if (myUploadsFiltered.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.CloudUpload,
                            title = "Vous n'avez publié aucun document",
                            description = "Partagez vos devoirs, cours et résumés avec les élèves de tout le Burkina Faso !",
                            actionButtonText = "Publier un document",
                            onAction = onNavigateToUpload
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(myUploadsFiltered, key = { "my_${it.id}" }) { doc ->
                                val isFav = favoriteIds.contains(doc.id)
                                BookCoverCard(
                                    document = doc,
                                    onClick = { onNavigateToDetail(doc.id) },
                                    isFavorite = isFav,
                                    onToggleFavorite = {
                                        coroutineScope.launch {
                                            repository.toggleFavorite(userId, doc.id)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirmation dialog for single download deletion
    docToDeleteSingle?.let { target ->
        AlertDialog(
            onDismissRequest = { docToDeleteSingle = null },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
            title = { Text("Supprimer le document ?", fontWeight = FontWeight.Bold) },
            text = { Text("Voulez-vous supprimer \"${target.title}\" de vos téléchargements hors-ligne ?") },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            repository.removeDownload(context, userId, target.id)
                            docToDeleteSingle = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { docToDeleteSingle = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    // Confirmation dialog for bulk download deletion
    if (showBulkDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirmDialog = false },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
            title = { Text("Supprimer la sélection ?", fontWeight = FontWeight.Bold) },
            text = { Text("Voulez-vous supprimer ces ${selectedDocIds.size} documents de vos téléchargements hors-ligne ?") },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = selectedDocIds.toList()
                        coroutineScope.launch {
                            toDelete.forEach { id ->
                                repository.removeDownload(context, userId, id)
                            }
                            selectedDocIds.clear()
                            isSelectionMode = false
                            showBulkDeleteConfirmDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Supprimer tout", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirmDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }
}

@Composable
private fun AdaptiveOfflinePackCard(
    pack: AdaptiveOfflinePack,
    isDark: Boolean,
    onDownloadPack: () -> Unit
) {
    val containerColor = if (pack.isPriority) {
        if (isDark) SlateBluePrimary.copy(alpha = 0.2f) else SlateBlueContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.7f)
    }
    val borderColor = if (pack.isPriority) {
        SlateBluePrimary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    }

    Card(
        modifier = Modifier
            .width(220.dp)
            .testTag("offline_pack_card_${pack.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pack.isPriority) SlateBluePrimary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = pack.subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (pack.newDocsCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "+${pack.newDocsCount}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF34D399) else Color(0xFF047857),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = pack.estimatedSizeLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FilledTonalButton(
                    onClick = onDownloadPack,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_download_pack_${pack.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Tout (${pack.docsToDownload.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

