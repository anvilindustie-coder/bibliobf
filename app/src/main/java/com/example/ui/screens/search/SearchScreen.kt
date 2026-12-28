package com.example.ui.screens.search

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.model.SortOption
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.DocumentCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.SkeletonSearchList
import com.example.ui.theme.*
import com.example.util.GradeMatcher
import com.example.util.PdfThumbnailHelper
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: BibliobfRepository,
    authRepository: com.example.data.repository.AuthRepository? = null,
    initialQuery: String? = null,
    initialGrade: String? = null,
    initialSubject: String? = null,
    initialDocType: String? = null,
    initialCategory: String? = null,
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToReader: (String, Int) -> Unit
) {
    val currentUser by (authRepository?.getCurrentUserFlow() ?: kotlinx.coroutines.flow.flowOf(null)).collectAsStateWithLifecycle(initialValue = null)
    val studentId = currentUser?.id ?: "student_guest"
    val studentName = currentUser?.fullName ?: "Élève"
    val isAdmin = currentUser?.role.equals("ADMIN", ignoreCase = true)
    val userGrade = currentUser?.gradeLevel?.trim() ?: ""
    val userSeries = currentUser?.seriesOrOption ?: "Enseignement Général"

    var searchQuery by remember(initialQuery) { mutableStateOf(initialQuery ?: "") }
    var selectedGrade by remember(initialGrade) { mutableStateOf<String?>(initialGrade) }
    var selectedSubject by remember(initialSubject) { mutableStateOf<String?>(initialSubject) }
    var selectedDocType by remember(initialDocType) { mutableStateOf<String?>(initialDocType) }
    var selectedCategory by remember(initialCategory) { mutableStateOf<String?>(initialCategory) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    var sortBy by remember { mutableStateOf(SortOption.RECENT) }
    var isRequestingDoc by remember { mutableStateOf(false) }
    var requestedQuerySent by remember { mutableStateOf<String?>(null) }

    val subjectsFromDb by repository.getAllSubjects().collectAsStateWithLifecycle(initialValue = emptyList())
    val allSubjectOptions = remember(subjectsFromDb) {
        (subjectsFromDb.map { it.name } + EducationTaxonomy.SUBJECTS).distinct()
    }

    val matchingVideos by repository.searchEducationalVideos(searchQuery).collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedVideoForPlayback by remember { mutableStateOf<com.example.data.model.EducationalVideoEntity?>(null) }

    val studentRequests by repository.getStudentDocumentRequests(studentId).collectAsStateWithLifecycle(initialValue = emptyList())
    var showMyRequestsSheet by remember { mutableStateOf(false) }

    var showFilterSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var activeTab by remember(initialDocType) {
        mutableStateOf(
            when (initialDocType) {
                "Sujet" -> "Sujets"
                "Corrigé" -> "Corrigés"
                "Cours" -> "Cours"
                "Devoir" -> "Devoirs & Compo"
                "Roman" -> "Romans"
                else -> "Tous"
            }
        )
    }
    val isDark = ThemeState.isDarkMode

    val effectiveDocType = when (activeTab) {
        "Sujets" -> "Sujet"
        "Corrigés" -> "Corrigé"
        "Cours" -> "Cours"
        "Devoirs & Compo" -> "Devoir"
        "Romans" -> "Roman"
        else -> selectedDocType
    }

    val isOnline by remember(context) { com.example.util.NetworkHelper.observeNetwork(context) }
        .collectAsStateWithLifecycle(initialValue = remember { com.example.util.NetworkHelper.isOnline(context) })
    val allDownloads by repository.getAllDownloads().collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadedDocIds = remember(allDownloads) { allDownloads.map { it.docId }.toSet() }

    val rawSearchResultsRaw by repository.searchDocuments(
        rawQuery = searchQuery,
        selectedGrade = selectedGrade,
        selectedSubject = selectedSubject,
        selectedDocType = effectiveDocType,
        selectedCategory = selectedCategory,
        sortBy = sortBy
    ).collectAsStateWithLifecycle(initialValue = null)

    val searchState by produceState(
        initialValue = emptyList<DocumentEntity>() to true,
        rawSearchResultsRaw,
        searchQuery,
        isOnline,
        downloadedDocIds,
        activeTab,
        selectedGrade,
        currentUser,
        sortBy
    ) {
        val rawDocs = rawSearchResultsRaw
        if (rawDocs == null) {
            value = value.first to true
            return@produceState
        }
        value = value.first to true
        val resolved = withContext(Dispatchers.Default) {
            var base = rawDocs.filter { doc ->
                !BibliobfRepository.isTestOrJunkDocument(doc.title, doc.description, doc.contentKeywords)
            }

            fun isNovelDoc(doc: DocumentEntity): Boolean {
                val dt = doc.docType.lowercase()
                val cat = doc.category.lowercase()
                val sub = doc.subject.lowercase()
                val title = doc.title.lowercase()
                return dt == "roman" || dt == "livre" || dt == "livre scolaire" ||
                       cat == "roman" || EducationTaxonomy.NOVEL_GENRES.any { cat.contains(it.lowercase()) } ||
                       sub == "littérature" || sub == "lecture" || sub == "roman" ||
                       title.contains("roman") || title.contains("conte")
            }

            val manualGrade = selectedGrade
            if (!manualGrade.isNullOrBlank()) {
                val gradeFiltered = base.filter { doc ->
                    GradeMatcher.isSameCycleOrGrade(doc, manualGrade, userSeries) ||
                        doc.gradeLevel.contains(manualGrade, ignoreCase = true) ||
                        doc.category.contains(manualGrade, ignoreCase = true)
                }
                base = if (searchQuery.isNotBlank() && gradeFiltered.isEmpty()) base else gradeFiltered
            }

            val tabFiltered = when (activeTab) {
                "Sujets Scannés", "Scannés" -> base.filter { it.imageUrisJson != null || it.id.startsWith("doc_scan_") || it.docType in listOf("Devoir", "Composition", "Examen Blanc") }
                "Devoirs & Compo" -> base.filter { it.docType in listOf("Devoir", "Composition", "Examen Blanc") || it.category in listOf("Composition", "Devoir") }
                "Romans" -> base.filter { isNovelDoc(it) }
                "Sujets" -> base.filter { it.docType in listOf("Sujet", "Sujet d'examen") }
                "Corrigés" -> base.filter { it.docType in listOf("Corrigé", "Corrigé détaillé") }
                "Cours" -> base.filter { it.docType in listOf("Cours", "Cours complet") }
                else -> base
            }

            val preferredSubs = currentUser?.preferredSubjects?.split(",", ";")?.map { it.trim().lowercase() }?.filter { it.isNotBlank() } ?: emptyList()
            val userSchool = currentUser?.schoolName?.trim()
            val activeTargetGrade = selectedGrade ?: userGrade
            val normTargetGrade = GradeMatcher.normalizeGrade(activeTargetGrade)
            val parsedQuery = com.example.util.SmartDocumentSearch.parseQuery(searchQuery)
            val hasActiveQuery = parsedQuery.normalized.isNotBlank()

            data class ScoredSearchItem(
                val doc: DocumentEntity,
                val matchedContent: Int,
                val queryScore: Int,
                val tier: Int,
                val relevance: Int
            )

            tabFiltered.map { doc ->
                val match = if (hasActiveQuery) {
                    com.example.util.SmartDocumentSearch.scoreDocument(doc, parsedQuery, selectedGrade)
                } else {
                    null
                }
                val tier = if (activeTargetGrade.isBlank()) {
                    0
                } else {
                    val normDocGrade = GradeMatcher.normalizeGrade(doc.gradeLevel)
                    when {
                        normTargetGrade.isNotBlank() && (normDocGrade == normTargetGrade || normDocGrade.contains(normTargetGrade)) -> 200
                        GradeMatcher.isSameCycleOrGrade(doc, activeTargetGrade, userSeries) -> 120
                        else -> 0
                    }
                }
                val relevance = GradeMatcher.calculateRelevanceScore(doc, activeTargetGrade, userSeries, preferredSubs) +
                    (if (!userSchool.isNullOrBlank() && doc.title.contains(userSchool, ignoreCase = true)) 40 else 0)
                ScoredSearchItem(
                    doc = doc,
                    matchedContent = match?.matchedContentCount ?: 0,
                    queryScore = match?.score ?: 0,
                    tier = tier,
                    relevance = relevance
                )
            }.sortedWith(
                if (hasActiveQuery) {
                    compareByDescending<ScoredSearchItem> { it.matchedContent }
                        .thenByDescending { it.queryScore }
                        .thenByDescending { it.tier }
                        .thenByDescending { it.relevance }
                        .thenByDescending {
                            when (sortBy) {
                                SortOption.POPULAR -> (it.doc.readCount + it.doc.downloadCount * 3).toLong()
                                SortOption.TOP_RATED -> (it.doc.rating * 100).toLong()
                                SortOption.RECENT -> it.doc.publicationDateMillis
                                else -> it.doc.publicationDateMillis
                            }
                        }
                } else {
                    compareByDescending<ScoredSearchItem> { it.tier }
                        .thenByDescending { it.relevance }
                        .thenByDescending {
                            when (sortBy) {
                                SortOption.POPULAR -> (it.doc.readCount + it.doc.downloadCount * 3).toLong()
                                SortOption.TOP_RATED -> (it.doc.rating * 100).toLong()
                                SortOption.RECENT -> it.doc.publicationDateMillis
                                else -> it.doc.publicationDateMillis
                            }
                        }
                }
            ).map { it.doc }
        }
        value = resolved to false
    }
    val searchResults = searchState.first
    val isSearchLoading = searchState.second

    LaunchedEffect(searchQuery, isSearchLoading) {
        val trimmed = searchQuery.trim()
        if (trimmed.length >= 3 && !isSearchLoading) {
            delay(1300L)
            withContext(Dispatchers.IO) {
                com.example.util.AppAnalyticsManager.recordSearchQuery(
                    context = context,
                    rawQuery = trimmed,
                    resultsCount = searchResults.size
                )
            }
        }
    }

    LiquidGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0x44FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_back")
                        ) {
                            Icon(
                                Icons.Filled.ArrowBack,
                                contentDescription = "Retour",
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(
                            text = "Recherche & Filtres",
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ElectricBluePrimary.copy(alpha = 0.15f))
                            .border(1.dp, ElectricBlueGlow.copy(alpha = 0.4f), CircleShape)
                            .testTag("btn_filter_sheet")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Filtres avancés",
                            tint = ElectricBlueGlow,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testTag("screen_search"),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // -------------------------------------------------------------
                // SEARCH INPUT BAR (COMPACT & SLEEK)
                // -------------------------------------------------------------
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0x551E293B) else Color(0xEEFFFFFF),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                        shadowElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    fontSize = 13.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(ElectricBlueGlow),
                                decorationBox = { innerTextField ->
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = "Rechercher devoir, sujet, lycée (ex: Kaya, Zinda)...",
                                                fontSize = 12.5.sp,
                                                color = if (isDark) DarkTextTertiary else LightTextTertiary
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("search_text_input")
                            )
                            if (searchQuery.isNotBlank()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Effacer",
                                        tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Banner alert when offline
                if (!isOnline) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFEF4444).copy(alpha = if (isDark) 0.18f else 0.10f),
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = com.example.ui.i18n.AppStrings.t("no_internet_title"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFDC2626)
                                    )
                                    Text(
                                        text = if (allDownloads.isNotEmpty())
                                            "${com.example.ui.i18n.AppStrings.t("no_internet_search_desc")} (${allDownloads.size} ${com.example.ui.i18n.AppStrings.t("home_offline_section_title").lowercase()})"
                                        else
                                            com.example.ui.i18n.AppStrings.t("no_internet_search_desc"),
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // FILTRES SUR UNE SEULE LIGNE HORIZONTALE COMPACTE
                // -------------------------------------------------------------
                item {
                    val activeFilterCount = (if (selectedGrade != null) 1 else 0) +
                        (if (selectedSubject != null) 1 else 0) +
                        (if (selectedCategory != null) 1 else 0) +
                        (if (activeTab != "Tous" && activeTab != "Tous les romans") 1 else 0)

                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Bouton Filtres avec badge
                        item {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showFilterSheet = true }
                                    .testTag("chip_open_filters"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (activeFilterCount > 0) ElectricBluePrimary.copy(alpha = 0.2f) else (if (isDark) Color(0x331E293B) else Color(0x99FFFFFF)),
                                border = BorderStroke(1.dp, if (activeFilterCount > 0) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Tune,
                                        contentDescription = "Filtres",
                                        tint = if (activeFilterCount > 0) ElectricBlueGlow else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (activeFilterCount > 0) "Filtres ($activeFilterCount)" else "Filtres",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (activeFilterCount > 0) FontWeight.Bold else FontWeight.Medium,
                                        color = if (activeFilterCount > 0) ElectricBlueGlow else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                    )
                                }
                            }
                        }

                        // 1b. Suivi des demandes de documents de l'élève
                        item {
                            val hasFulfilled = studentRequests.any { it.status == "FULFILLED" }
                            val hasPending = studentRequests.any { it.status == "PENDING" }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showMyRequestsSheet = true }
                                    .testTag("chip_my_doc_requests"),
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    hasFulfilled -> Color(0xFF10B981).copy(alpha = if (isDark) 0.22f else 0.14f)
                                    hasPending -> Color(0xFFF59E0B).copy(alpha = if (isDark) 0.20f else 0.12f)
                                    else -> if (isDark) Color(0x331E293B) else Color(0x99FFFFFF)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        hasFulfilled -> Color(0xFF10B981).copy(alpha = 0.6f)
                                        hasPending -> Color(0xFFF59E0B).copy(alpha = 0.55f)
                                        else -> if (isDark) DarkGlassBorder else LightGlassBorder
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (hasFulfilled) Icons.Filled.CheckCircle else Icons.Filled.Inbox,
                                        contentDescription = "Mes demandes",
                                        tint = when {
                                            hasFulfilled -> Color(0xFF10B981)
                                            hasPending -> Color(0xFFF59E0B)
                                            else -> if (isDark) DarkTextSecondary else LightTextSecondary
                                        },
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (studentRequests.isNotEmpty()) "Mes demandes (${studentRequests.size})" else "Mes demandes",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (studentRequests.isNotEmpty()) FontWeight.Bold else FontWeight.Medium,
                                        color = if (hasFulfilled) Color(0xFF10B981)
                                        else if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                }
                            }
                        }

                        // 2. Options de catégories / types
                        val tabOptions = listOf("Tous", "Sujets", "Corrigés", "Cours", "Devoirs & Compo", "Scannés", "Romans")

                        items(tabOptions) { tab ->
                            val isSelected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        activeTab = tab
                                    }
                                    .testTag("tab_$tab"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0x221E293B) else Color(0x80FFFFFF)),
                                border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder))
                            ) {
                                Text(
                                    text = tab,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                )
                            }
                        }

                        // 3. Dropdowns rapides (Niveau, Matière, Examen)
                        item {
                            QuickDropdownChip(
                                label = selectedGrade ?: "Niveau ▾",
                                isSelected = selectedGrade != null,
                                onClick = { showFilterSheet = true }
                            )
                        }
                        item {
                            QuickDropdownChip(
                                label = selectedSubject ?: "Matière ▾",
                                isSelected = selectedSubject != null,
                                onClick = { showFilterSheet = true }
                            )
                        }
                        item {
                            QuickDropdownChip(
                                label = selectedCategory ?: "Examen ▾",
                                isSelected = selectedCategory != null,
                                onClick = { showFilterSheet = true }
                            )
                        }

                        // 4. Bouton Réinitialiser si des filtres sont actifs
                        if (activeFilterCount > 0 || searchQuery.isNotBlank()) {
                            item {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            searchQuery = ""
                                            selectedGrade = null
                                            selectedSubject = null
                                            selectedDocType = null
                                            selectedCategory = null
                                            selectedYear = null
                                            activeTab = "Tous"
                                        }
                                        .testTag("btn_reset_filters_row"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = BibliobfRed.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.35f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Effacer filtres",
                                            tint = BibliobfRed,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = "Effacer",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = BibliobfRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // COMPTEUR VISIBLE UNIQUEMENT POUR ADMIN & TRI INTELLIGENT
                // -------------------------------------------------------------
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = if (isAdmin) 6.dp else 2.dp),
                        horizontalArrangement = if (isAdmin) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Supprimé pour les utilisateurs normaux : visible UNIQUEMENT pour l'administrateur
                        if (isAdmin) {
                            Text(
                                text = "${searchResults.size} document${if (searchResults.size > 1) "s" else ""} disponible${if (searchResults.size > 1) "s" else ""}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow
                            )
                        }

                        // Tri avec mise en avant de la classe de l'élève
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDark) Color(0x221E293B) else Color(0x15000000),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    sortBy = when (sortBy) {
                                        SortOption.RECENT -> SortOption.POPULAR
                                        SortOption.POPULAR -> SortOption.TOP_RATED
                                        SortOption.TOP_RATED -> SortOption.RECENT
                                        else -> SortOption.RECENT
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (sortBy) {
                                        SortOption.POPULAR -> "Plus populaires"
                                        SortOption.TOP_RATED -> "Mieux notés"
                                        SortOption.RECENT -> if (userGrade.isNotBlank()) "Pour ma classe ($userGrade)" else "Plus récents"
                                        else -> "Pour ma classe"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ElectricBlueGlow
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.Filled.SwapVert,
                                    contentDescription = "Trier",
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // RESULTS LIST, SKELETON LOADER, OR EMPTY STATE
                // -------------------------------------------------------------
                if (isSearchLoading && searchResults.isEmpty()) {
                    item {
                        SkeletonSearchList(isDark = isDark)
                    }
                } else if (searchResults.isEmpty()) {
                    item {
                        if (!isOnline) {
                            EmptyStateView(
                                icon = Icons.Filled.CloudOff,
                                title = com.example.ui.i18n.AppStrings.t("no_internet_title"),
                                description = if (allDownloads.isNotEmpty()) {
                                    "${com.example.ui.i18n.AppStrings.t("no_internet_search_desc")} Aucun de tes documents téléchargés ne correspond à ces critères."
                                } else {
                                    com.example.ui.i18n.AppStrings.t("no_internet_desc")
                                },
                                actionButtonText = if (allDownloads.isNotEmpty()) com.example.ui.i18n.AppStrings.t("btn_view_downloads") else com.example.ui.i18n.AppStrings.t("action_retry"),
                                onAction = {
                                    if (allDownloads.isNotEmpty()) {
                                        searchQuery = ""
                                        selectedGrade = null
                                        selectedSubject = null
                                        selectedDocType = null
                                        selectedCategory = null
                                        activeTab = "Tous"
                                    } else {
                                        coroutineScope.launch {
                                            if (com.example.util.NetworkHelper.canReachServer(context)) {
                                                repository.syncFromCloud()
                                            }
                                        }
                                    }
                                }
                            )
                        } else if (searchQuery.isNotBlank()) {
                            val cleanQuery = searchQuery.trim()
                            val hasAlreadyRequested = requestedQuerySent == cleanQuery.lowercase()

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isDark) Color(0xFF1E293B) else Color.White
                                    ),
                                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(CircleShape)
                                                .background(ElectricBluePrimary.copy(alpha = 0.15f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.MenuBook,
                                                contentDescription = null,
                                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))

                                        Text(
                                            text = "Ce document n'est pas encore disponible",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )

                                        Spacer(modifier = Modifier.height(6.dp))

                                        Text(
                                            text = "Aucun résultat pour « $cleanQuery ». Cliquez sur le bouton ci-dessous pour transmettre votre requête à l'équipe pédagogique.",
                                            fontSize = 12.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            lineHeight = 17.sp
                                        )

                                        Spacer(modifier = Modifier.height(18.dp))

                                        Button(
                                            onClick = {
                                                if (!hasAlreadyRequested && !isRequestingDoc) {
                                                    isRequestingDoc = true
                                                    coroutineScope.launch {
                                                        val studentGrade = currentUser?.gradeLevel ?: selectedGrade ?: "Non renseignée"
                                                        val ok = repository.requestMissingDocument(
                                                            queryTitle = cleanQuery,
                                                            studentId = studentId,
                                                            studentName = studentName,
                                                            studentGrade = studentGrade
                                                        )
                                                        isRequestingDoc = false
                                                        if (ok) {
                                                            requestedQuerySent = cleanQuery.lowercase()
                                                            snackbarHostState.showSnackbar(
                                                                message = "Le document demandé sera disponible bientôt.",
                                                                duration = SnackbarDuration.Short
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (hasAlreadyRequested) Color(0xFF10B981) else AcademicBluePrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("btn_request_missing_document"),
                                            enabled = !isRequestingDoc
                                        ) {
                                            if (isRequestingDoc) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    color = Color.White,
                                                    strokeWidth = 2.dp
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Envoi de la requête...",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            } else if (hasAlreadyRequested) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Demande envoyée",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Filled.Send,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Demander ce document",
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                TextButton(
                                    onClick = {
                                        searchQuery = ""
                                        selectedGrade = null
                                        selectedSubject = null
                                        selectedDocType = null
                                        selectedCategory = null
                                        selectedYear = null
                                        activeTab = "Tous"
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Réinitialiser les filtres",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                    )
                                }
                            }
                        } else {
                            EmptyStateView(
                                icon = Icons.Filled.SearchOff,
                                title = com.example.ui.i18n.AppStrings.t("search_no_results"),
                                description = com.example.ui.i18n.AppStrings.t("search_no_results_desc"),
                                actionButtonText = "Réinitialiser les filtres",
                                onAction = {
                                    searchQuery = ""
                                    selectedGrade = null
                                    selectedSubject = null
                                    selectedDocType = null
                                    selectedCategory = null
                                    selectedYear = null
                                    activeTab = "Tous"
                                }
                            )
                        }
                    }
                } else {
                    if (searchQuery.isNotBlank() && matchingVideos.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Cours Vidéos (${matchingVideos.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Text(
                                        text = "Écoles au Burkina",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(matchingVideos, key = { it.id }) { vid ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isDark) DarkGlassSurface else Color.White,
                                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                                            modifier = Modifier
                                                .width(220.dp)
                                                .clickable {
                                                    com.example.util.HapticHelper.performClick(context)
                                                    selectedVideoForPlayback = vid
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(80.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                ) {
                                                    coil.compose.AsyncImage(
                                                        model = vid.thumbnailUrl,
                                                        contentDescription = vid.title,
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = Color.Black.copy(alpha = 0.6f),
                                                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                                    ) {
                                                        Text(
                                                            text = vid.durationText,
                                                            fontSize = 10.sp,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = vid.title,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                    maxLines = 2,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = "${vid.gradeLevel} • ${vid.subject}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }

                    items(searchResults, key = { it.id }) { doc ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                            DocumentCard(
                                document = doc,
                                onClick = { onNavigateToDetail(doc.id) },
                                onQuickRead = { onNavigateToReader(doc.id, 1) }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedVideoForPlayback?.let { vid ->
        com.example.ui.components.InAppVideoPlayerDialog(
            video = vid,
            onDismiss = { selectedVideoForPlayback = null },
            onLaunchQuiz = { selectedVideoForPlayback = null },
            onLaunchFlashcards = { selectedVideoForPlayback = null }
        )
    }

    // -------------------------------------------------------------
    // BOTTOM SHEET FOR FILTERS
    // -------------------------------------------------------------
    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = if (isDark) DarkCardBg else Color(0xFFF1F5F9)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Filtrer les documents", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (isDark) DarkTextPrimary else LightTextPrimary)
                    TextButton(onClick = {
                        selectedGrade = null
                        selectedSubject = null
                        selectedDocType = null
                        selectedCategory = null
                    }) {
                        Text("Effacer tout", color = BibliobfRed)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Grade selector
                Text("Classe / Niveau", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (isDark) DarkTextPrimary else LightTextPrimary)
                LazyRow(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(EducationTaxonomy.GRADE_LEVELS) { grade ->
                        FilterChip(
                            selected = selectedGrade == grade,
                            onClick = { selectedGrade = if (selectedGrade == grade) null else grade },
                            label = { Text(grade) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricBluePrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Subject selector
                Text("Matière", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (isDark) DarkTextPrimary else LightTextPrimary)
                LazyRow(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(allSubjectOptions) { subject ->
                        FilterChip(
                            selected = selectedSubject == subject,
                            onClick = { selectedSubject = if (selectedSubject == subject) null else subject },
                            label = { Text(subject) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricBluePrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Category selector
                Text("Examen / Catégorie", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (isDark) DarkTextPrimary else LightTextPrimary)
                LazyRow(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(EducationTaxonomy.EXAM_CATEGORIES) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricBluePrimary,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { showFilterSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Appliquer les filtres", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }

    // -------------------------------------------------------------
    // BOTTOM SHEET : SUIVI DES DEMANDES DE DOCUMENTS DE L'ÉLÈVE
    // -------------------------------------------------------------
    if (showMyRequestsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMyRequestsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = if (isDark) DarkCardBg else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = "Mes demandes de documents",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Suis l'ajout des cours et sujets que tu as demandés",
                            fontSize = 12.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                    IconButton(onClick = { showMyRequestsSheet = false }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer",
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (studentRequests.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LibraryBooks,
                                contentDescription = null,
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Aucune demande en cours",
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Si ta recherche ne donne aucun résultat, appuie sur « Demander ce document ».",
                                fontSize = 12.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(studentRequests, key = { it.id }) { req ->
                            com.example.ui.screens.notifications.DocumentRequestStatusCard(
                                request = req,
                                isDark = isDark,
                                onOpenDocument = {
                                    val docId = req.fulfilledDocId
                                    if (!docId.isNullOrBlank()) {
                                        showMyRequestsSheet = false
                                        coroutineScope.launch { repository.markRequestNotified(req.id) }
                                        onNavigateToDetail(docId)
                                    }
                                },
                                onDelete = {
                                    coroutineScope.launch {
                                        repository.deleteDocumentRequest(req.id)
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

@Composable
private fun FilterChipRemovable(text: String, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ElectricBluePrimary.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
        modifier = Modifier.clip(RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ElectricBlueGlow)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Supprimer",
                tint = ElectricBlueGlow,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onRemove)
            )
        }
    }
}

@Composable
private fun QuickDropdownChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val isDark = ThemeState.isDarkMode

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) ElectricBluePrimary.copy(alpha = 0.2f) else (if (isDark) Color(0x331E293B) else Color(0x99FFFFFF)),
        border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow.copy(alpha = 0.5f) else (if (isDark) DarkGlassBorder else LightGlassBorder)),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) ElectricBlueGlow else (if (isDark) DarkTextPrimary else LightTextPrimary)
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = if (isSelected) ElectricBlueGlow else (if (isDark) DarkTextSecondary else LightTextSecondary),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
