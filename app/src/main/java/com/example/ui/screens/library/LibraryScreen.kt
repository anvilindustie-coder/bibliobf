package com.example.ui.screens.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.download.AppDownloadManager
import com.example.data.download.DownloadStatus
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.BookCoverCard
import com.example.ui.components.EmptyStateView
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.DocumentExportHelper
import com.example.util.GradeMatcher
import com.example.util.NetworkHelper
import com.example.util.PdfStorageManager
import kotlinx.coroutines.launch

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

    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }.collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf(
        AppStrings.t("library_tab_all"),
        AppStrings.t("library_tab_downloads"),
        AppStrings.t("library_tab_favorites"),
        AppStrings.t("library_tab_my_uploads")
    )

    // Filter states
    var selectedGradeFilter by remember { mutableStateOf("Ma classe") }
    var selectedSubjectFilter by remember { mutableStateOf("Toutes") }

    val downloads by repository.getAllDownloads().collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteIds by repository.getUserFavoriteDocIds(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val myUploads by repository.getDocumentsByAuthorOrName(userId, currentUser?.fullName ?: "").collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadStates by AppDownloadManager.downloadStates.collectAsStateWithLifecycle()

    // Auto-sync on screen start when online
    LaunchedEffect(isOnline) {
        if (isOnline) {
            repository.syncFromCloud()
        }
    }

    val downloadedDocs = remember(allDocs, downloads) {
        allDocs.filter { doc -> downloads.any { it.docId == doc.id } || PdfStorageManager.isPdfCached(context, doc.id) }
    }

    // Filter documents
    val filteredAllDocs = remember(allDocs, downloadedDocs, isOnline, selectedGradeFilter, selectedSubjectFilter, userGrade) {
        val baseDocs = if (!isOnline) downloadedDocs else allDocs
        baseDocs.filter { doc ->
            val matchGrade = when (selectedGradeFilter) {
                "Ma classe" -> GradeMatcher.matchesGrade(doc.gradeLevel, userGrade)
                "Tous" -> true
                else -> GradeMatcher.matchesGrade(doc.gradeLevel, selectedGradeFilter) || doc.category.contains(selectedGradeFilter, ignoreCase = true)
            }
            val matchSubject = selectedSubjectFilter == "Toutes" || doc.subject.contains(selectedSubjectFilter, ignoreCase = true)
            matchGrade && matchSubject
        }
    }

    val favoriteDocs = (if (!isOnline) downloadedDocs else allDocs).filter { doc -> favoriteIds.contains(doc.id) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Ma Bibliothèque",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (allDocs.isNotEmpty()) "${allDocs.size} documents disponibles" else "Ressources pédagogiques 🇧🇫",
                        fontSize = 11.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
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
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testTag("screen_library")
        ) {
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
                        val isSelected = selectedTab == index
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedTab = index },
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

            // Filter Chips for "Tous les cours" tab
            if (selectedTab == 0) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    // Grade Level Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Ma classe", "Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BEP 1", "BEP 2", "CAP", "Bac Pro", "BEPC", "BAC").forEach { grade ->
                            val chipLabel = if (grade == "Ma classe") "Ma classe ($userGrade)" else grade
                            FilterChip(
                                selected = selectedGradeFilter == grade,
                                onClick = { selectedGradeFilter = grade },
                                label = { Text(chipLabel, fontSize = 11.sp, fontWeight = if (selectedGradeFilter == grade) FontWeight.Bold else FontWeight.Normal) },
                                modifier = Modifier.height(30.dp)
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
                                modifier = Modifier.height(30.dp)
                            )
                        }
                    }
                }
            }

            // Tab Content
            when (selectedTab) {
                0 -> {
                    // All Documents (2-column Book Cover Grid)
                    if (filteredAllDocs.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.School,
                            title = "Aucun document trouvé",
                            description = "Modifiez vos filtres ou effectuez une recherche pour voir les cours disponibles.",
                            actionButtonText = "Actualiser",
                            onAction = {
                                coroutineScope.launch {
                                    repository.syncFromCloud()
                                }
                            }
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredAllDocs, key = { "all_${it.id}" }) { doc ->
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

                1 -> {
                    // Downloads (Offline)
                    val activeDownloads = downloadStates.filter { it.value !is DownloadStatus.Idle && it.value !is DownloadStatus.Completed }

                    if (downloadedDocs.isEmpty() && activeDownloads.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.CloudDownload,
                            title = "Aucun téléchargement hors ligne",
                            description = "Téléchargez des cours et des sujets pour pouvoir réviser même sans connexion internet."
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Active downloads section
                            if (activeDownloads.isNotEmpty()) {
                                item(span = { GridItemSpan(2) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Téléchargements en cours (${activeDownloads.size})",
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
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.OfflinePin, contentDescription = null, tint = SlateBluePrimary)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "${downloadedDocs.size} documents enregistrés hors ligne",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SlateBluePrimary
                                        )
                                    }
                                }
                            }

                            items(downloadedDocs, key = { "dl_${it.id}" }) { doc ->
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

                2 -> {
                    // Favorites (2-column Book Cover Grid)
                    if (favoriteDocs.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Filled.FavoriteBorder,
                            title = "Aucun favori pour le moment",
                            description = "Ajoutez des cours et épreuves en favoris pour les retrouver instantanément ici."
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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

                3 -> {
                    // My Uploads / Shares (2-column Book Cover Grid)
                    if (myUploads.isEmpty()) {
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
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(myUploads, key = { "my_${it.id}" }) { doc ->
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
}
