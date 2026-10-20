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
import com.example.data.model.EducationTaxonomy
import com.example.data.model.SortOption
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.DocumentCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.SkeletonSearchList
import com.example.ui.theme.*
import com.example.util.PdfThumbnailHelper
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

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

    // Dialog state for filters
    var showFilterSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var isSyncing by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "search_sync_spin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_angle_search"
    )

    // Tab state: "Tous", "Sujets Scannés", "Devoirs & Compo", "Sujets", "Corrigés", "Cours"
    var activeTab by remember(initialDocType) {
        mutableStateOf(
            when (initialDocType) {
                "Sujet" -> "Sujets"
                "Corrigé" -> "Corrigés"
                "Cours" -> "Cours"
                "Devoir" -> "Devoirs & Compo"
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
        else -> selectedDocType
    }

    val isOnline by com.example.util.NetworkHelper.observeNetwork(context).collectAsStateWithLifecycle(
        initialValue = com.example.util.NetworkHelper.isOnline(context)
    )
    val allDownloads by repository.getAllDownloads().collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadedDocIds = remember(allDownloads) { allDownloads.map { it.docId }.toSet() }

    val rawSearchResults by repository.searchDocuments(
        rawQuery = searchQuery,
        selectedGrade = selectedGrade,
        selectedSubject = selectedSubject,
        selectedDocType = effectiveDocType,
        selectedCategory = selectedCategory,
        sortBy = sortBy
    ).collectAsStateWithLifecycle(initialValue = emptyList())

    val searchResults = remember(rawSearchResults, isOnline, downloadedDocIds, activeTab) {
        val base = if (!isOnline) {
            // Mode hors-ligne : UNIQUEMENT les documents téléchargés
            rawSearchResults.filter { it.id in downloadedDocIds }
        } else {
            rawSearchResults
        }
        val tabFiltered = if (activeTab == "Sujets Scannés") {
            base.filter { it.imageUrisJson != null || it.id.startsWith("doc_scan_") || it.docType in listOf("Devoir", "Composition", "Examen Blanc") }
        } else if (activeTab == "Devoirs & Compo") {
            base.filter { it.docType in listOf("Devoir", "Composition", "Examen Blanc") || it.category in listOf("Composition", "Devoir") }
        } else {
            base
        }
        tabFiltered.filter { doc ->
            val title = doc.title.trim()
            val isTest = title.contains("Test Document", ignoreCase = true) ||
                         title.contains("BiblioBF Test", ignoreCase = true) ||
                         title.startsWith("Doc 17") ||
                         title.startsWith("Doc 18") ||
                         title.startsWith("Doc 19") ||
                         (title.startsWith("Doc ") && title.substringAfter("Doc ").firstOrNull()?.isDigit() == true) ||
                         title.equals("Test", ignoreCase = true) ||
                         title.equals("Untitled", ignoreCase = true)
            !isTest
        }
    }

    LaunchedEffect(isOnline) {
        if (isOnline) {
            repository.syncFromCloud()
        }
    }

    LaunchedEffect(searchResults) {
        if (searchResults.isNotEmpty()) {
            PdfThumbnailHelper.preloadThumbnails(context, searchResults)
        }
    }

    LiquidGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0x44FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_back")
                        ) {
                            Icon(
                                Icons.Filled.ArrowBack,
                                contentDescription = "Retour",
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Text(
                            "Recherche & Filtres",
                            fontWeight = FontWeight.Black,
                            fontSize = 19.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Refresh button
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    isSyncing = true
                                    repository.syncFromCloud()
                                    isSyncing = false
                                }
                            },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0x33FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_refresh_search")
                        ) {
                            Icon(
                                Icons.Filled.Sync,
                                contentDescription = "Rafraîchir",
                                tint = if (isSyncing) ElectricBlueGlow else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                modifier = Modifier
                                    .size(18.dp)
                                    .rotate(if (isSyncing) spinAngle else 0f)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(ElectricBluePrimary.copy(alpha = 0.2f))
                                .border(1.dp, ElectricBlueGlow.copy(alpha = 0.5f), CircleShape)
                                .testTag("btn_filter_sheet")
                        ) {
                            Icon(Icons.Filled.FilterList, contentDescription = "Filtres avancés", tint = ElectricBlueGlow)
                        }
                    }
                }
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testTag("screen_search"),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                // -------------------------------------------------------------
                // SEARCH INPUT BAR
                // -------------------------------------------------------------
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .border(
                                1.dp,
                                Brush.horizontalGradient(listOf(ElectricBlueGlow.copy(alpha = 0.6f), ElectricBluePrimary.copy(alpha = 0.3f))),
                                RoundedCornerShape(20.dp)
                            ),
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDark) Color(0x401E293B) else Color(0xCCFFFFFF),
                        shadowElevation = 3.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Rechercher devoir, sujet, lycée (ex: Kaya, Zinda, 3e, BAC)...", fontSize = 13.sp, color = if (isDark) DarkTextTertiary else LightTextTertiary) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    unfocusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("search_text_input")
                            )
                            if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Effacer", tint = if (isDark) DarkTextSecondary else LightTextSecondary)
                                }
                            }
                        }
                    }
                }

                // Banner alert when offline / mobile data without connection
                if (!isOnline) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFEF4444).copy(alpha = if (isDark) 0.18f else 0.10f),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudOff,
                                    contentDescription = null,
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(9.dp))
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
                // QUICK SUGGESTIONS: SCHOOLS & EXAM SHORTCUTS
                // -------------------------------------------------------------
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Scannés" to "doc_scan",
                            "Lycée Kaya" to "Kaya",
                            "Lycée Zinda" to "Zinda",
                            "Lycée Bogodogo" to "Bogodogo",
                            "Lycée Montaigne" to "Montaigne",
                            "BEPC (3e)" to "BEPC",
                            "BAC (Terminale)" to "BAC",
                            "Devoirs" to "Devoir",
                            "Compositions" to "Composition"
                        ).forEach { (label, queryToken) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) Color(0x221E293B) else Color(0xFFF1F5F9),
                                border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else Color(0xFFCBD5E1)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (queryToken == "doc_scan") {
                                            activeTab = "Sujets Scannés"
                                        } else if (queryToken == "BEPC") {
                                            selectedGrade = "3e"
                                            searchQuery = "BEPC"
                                        } else if (queryToken == "BAC") {
                                            selectedGrade = "Terminale"
                                            searchQuery = "BAC"
                                        } else {
                                            searchQuery = queryToken
                                        }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // TABS: Tous, Sujets Scannés, Devoirs & Compo, Sujets, Corrigés, Cours
                // -------------------------------------------------------------
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Tous", "Sujets Scannés", "Devoirs & Compo", "Sujets", "Corrigés", "Cours").forEach { tab ->
                            val isSelected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { activeTab = tab }
                                    .testTag("tab_$tab"),
                                color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0x331E293B) else Color(0x99FFFFFF)),
                                border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder)),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    text = tab,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // ACTIVE FILTER CHIPS & RESET
                // -------------------------------------------------------------
                item {
                    val hasFilters = selectedGrade != null || selectedSubject != null || selectedCategory != null || selectedYear != null || searchQuery.isNotBlank()
                    if (hasFilters) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Filtres actifs",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                            Text(
                                text = "Réinitialiser",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow,
                                modifier = Modifier
                                    .clickable {
                                        searchQuery = ""
                                        selectedGrade = null
                                        selectedSubject = null
                                        selectedDocType = null
                                        selectedCategory = null
                                        selectedYear = null
                                        activeTab = "Tous"
                                    }
                                    .testTag("btn_reset_filters")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (selectedGrade != null) {
                                FilterChipRemovable(
                                    text = "Niveau: $selectedGrade",
                                    onRemove = { selectedGrade = null }
                                )
                            }
                            if (selectedSubject != null) {
                                FilterChipRemovable(
                                    text = "Matière: $selectedSubject",
                                    onRemove = { selectedSubject = null }
                                )
                            }
                            if (selectedCategory != null) {
                                FilterChipRemovable(
                                    text = selectedCategory ?: "",
                                    onRemove = { selectedCategory = null }
                                )
                            }
                            if (selectedYear != null) {
                                FilterChipRemovable(
                                    text = "Année: $selectedYear",
                                    onRemove = { selectedYear = null }
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // QUICK DROPDOWN FILTER CHIPS
                // -------------------------------------------------------------
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickDropdownChip(
                            label = selectedGrade ?: "Niveau/Classe",
                            isSelected = selectedGrade != null,
                            onClick = { showFilterSheet = true }
                        )
                        QuickDropdownChip(
                            label = selectedSubject ?: "Matière",
                            isSelected = selectedSubject != null,
                            onClick = { showFilterSheet = true }
                        )
                        QuickDropdownChip(
                            label = selectedCategory ?: "Examen/Catégorie",
                            isSelected = selectedCategory != null,
                            onClick = { showFilterSheet = true }
                        )
                    }
                }

                // -------------------------------------------------------------
                // RESULTS COUNT & SORT ROW
                // -------------------------------------------------------------
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${searchResults.size} document${if (searchResults.size > 1) "s" else ""} trouvé${if (searchResults.size > 1) "s" else ""}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                sortBy = when (sortBy) {
                                    SortOption.POPULAR -> SortOption.RECENT
                                    SortOption.RECENT -> SortOption.TOP_RATED
                                    SortOption.TOP_RATED -> SortOption.POPULAR
                                    else -> SortOption.POPULAR
                                }
                            }
                        ) {
                            Text(
                                text = when (sortBy) {
                                    SortOption.POPULAR -> "Plus populaires"
                                    SortOption.RECENT -> "Plus récents"
                                    SortOption.TOP_RATED -> "Mieux notés"
                                    else -> "Populaires"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ElectricBlueGlow
                            )
                            Icon(
                                imageVector = Icons.Filled.SwapVert,
                                contentDescription = "Trier",
                                tint = ElectricBlueGlow,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // -------------------------------------------------------------
                // RESULTS LIST, SKELETON LOADER, OR EMPTY STATE
                // -------------------------------------------------------------
                if (isSyncing) {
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
                                    "${com.example.ui.i18n.AppStrings.t("no_internet_search_desc")} Aucun de tes ${allDownloads.size} documents téléchargés ne correspond à ces critères."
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
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Appliquer les filtres", fontWeight = FontWeight.Bold, color = Color.White)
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
