package com.example.ui.screens.novels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.BookCoverCard
import com.example.ui.theme.*
import com.example.util.NetworkHelper
import com.example.util.PdfStorageManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovelsScreen(
    repository: BibliobfRepository,
    authRepository: com.example.data.repository.AuthRepository? = null,
    initialGenre: String? = null,
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToReader: (String) -> Unit,
    onNavigateToUploadNovel: () -> Unit
) {
    val context = LocalContext.current
    val currentUser by authRepository?.getCurrentUserFlow()?.collectAsStateWithLifecycle(initialValue = null)
        ?: remember { mutableStateOf(null) }
    val userId = currentUser?.id ?: "student_mohamed_1"

    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }
        .collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))

    val allDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadedDocs by repository.getUserDownloads(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val favoritesList by repository.getUserFavoriteDocIds(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites = remember(favoritesList) { favoritesList.toSet() }
    val downloadedDocIds = remember(downloadedDocs) { downloadedDocs.map { it.docId }.toSet() }
    val coroutineScope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedGenre by remember { mutableStateOf(initialGenre?.ifBlank { "Tous genres" } ?: "Tous genres") }
    var isRetryingSync by remember { mutableStateOf(false) }

    // Filter documents to strictly keep novels and literary works only.
    // When offline, only expose novels genuinely saved on device.
    val allNovels = remember(allDocs, isOnline, downloadedDocIds) {
        allDocs.filter { doc ->
            val isNovel = doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.equals("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES
            if (!isNovel) return@filter false
            if (isOnline) {
                true
            } else {
                doc.id in downloadedDocIds || PdfStorageManager.getLocalFile(context, doc.id) != null
            }
        }
    }

    // Filtered novels based on search query and selected genre
    val filteredNovels = remember(allNovels, searchQuery, selectedGenre) {
        allNovels.filter { novel ->
            val matchesGenre = if (selectedGenre == "Tous genres") true else {
                novel.category.equals(selectedGenre, ignoreCase = true) ||
                novel.contentKeywords.contains(selectedGenre, ignoreCase = true) ||
                novel.description.contains(selectedGenre, ignoreCase = true)
            }

            val matchesSearch = if (searchQuery.isBlank()) true else {
                novel.title.contains(searchQuery, ignoreCase = true) ||
                novel.authorName.contains(searchQuery, ignoreCase = true) ||
                novel.description.contains(searchQuery, ignoreCase = true) ||
                novel.contentKeywords.contains(searchQuery, ignoreCase = true)
            }

            matchesGenre && matchesSearch
        }
    }

    val chunkedNovels = remember(filteredNovels) { filteredNovels.chunked(2) }

    // Novels recommended by series A / literary students
    val literaryRecommended = remember(allNovels) {
        allNovels.filter {
            it.sessionTour.contains("Série A", ignoreCase = true) ||
            it.sessionTour.contains("Élèves", ignoreCase = true) ||
            it.description.contains("Série A", ignoreCase = true) ||
            it.rating >= 4.8f
        }
    }

    // Classics & Burkina heritage
    val classicsAndHeritage = remember(allNovels) {
        allNovels.filter {
            it.category.contains("Classique", ignoreCase = true) ||
            it.category.contains("burkinabè", ignoreCase = true) ||
            it.authorName in listOf("Mariama Bâ", "Nazi Boni", "Norbert Zongo", "Ahmadou Kourouma", "Camara Laye")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Romans & Littérature",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Lectures pour tous les goûts • Faso & Monde",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_novels_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToUploadNovel, modifier = Modifier.testTag("btn_propose_novel_top")) {
                        Icon(Icons.Filled.AddComment, contentDescription = "Proposer un roman", tint = BibliobfGreenPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
                .testTag("screen_novels"),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            if (!isOnline && allNovels.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 32.dp)
                            .testTag("card_novels_no_internet"),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444).copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = "Aucune connexion Internet",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Aucune connexion Internet",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Impossible de charger les romans sans connexion Internet. Active le Wi-Fi ou les données mobiles puis réessaie.",
                                fontSize = 13.5.sp,
                                color = TextSecondary,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        isRetryingSync = true
                                        try {
                                            if (NetworkHelper.checkRealInternetAccess() || NetworkHelper.isOnline(context)) {
                                                repository.syncFromCloud(force = true)
                                            }
                                        } finally {
                                            isRetryingSync = false
                                        }
                                    }
                                },
                                enabled = !isRetryingSync,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreenPrimary),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_novels_retry_connection")
                            ) {
                                if (isRetryingSync) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isRetryingSync) "Vérification..." else "Réessayer",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            if (!isOnline && allNovels.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("banner_novels_offline"),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WifiOff,
                                contentDescription = "Hors-ligne",
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Aucune connexion Internet — seuls les romans déjà téléchargés s'affichent.",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // 1. Hero Header Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF0F172A),
                                    Color(0xFF1E293B),
                                    Color(0xFF15803D)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = Color(0xFF22C55E).copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "NOUVEAU SUR BIBLIOBF",
                                    color = Color(0xFF4ADE80),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${allNovels.size} romans disponibles",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 11.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "L'Espace Roman & Lecture Plaisir",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            lineHeight = 24.sp
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Des classiques africains, des romans d'aventure, des polars, des récits de société et des œuvres recommandées par les élèves littéraires de séries A du Faso.",
                            fontSize = 12.sp,
                            color = Color(0xFFCBD5E1),
                            lineHeight = 17.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                modifier = Modifier.clickable { onNavigateToUploadNovel() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.Share,
                                        contentDescription = null,
                                        tint = Color(0xFF0F172A),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Recommander une œuvre",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Rechercher un roman, un auteur, un genre...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Effacer")
                            }
                        }
                    } else null,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedIndicatorColor = BibliobfGreenPrimary,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("input_novels_search")
                )
            }

            // 3. Genre Filter Chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EducationTaxonomy.NOVEL_GENRES.forEach { genre ->
                        FilterChip(
                            selected = selectedGenre == genre,
                            onClick = { selectedGenre = genre },
                            label = { Text(genre, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BibliobfGreenContainer,
                                selectedLabelColor = BibliobfGreenPrimary
                            ),
                            leadingIcon = if (selectedGenre == genre) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null
                        )
                    }
                }
            }

            // If no search and "Tous genres", show organized showcase sections
            if (searchQuery.isBlank() && selectedGenre == "Tous genres") {
                // 4. Section: Recommandés par les Élèves Littéraires (Séries A)
                if (literaryRecommended.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.ThumbUp,
                                        contentDescription = null,
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Recommandés par les Séries A",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                Text(
                                    text = "Coups de cœur",
                                    fontSize = 12.sp,
                                    color = BibliobfGreenPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(literaryRecommended, key = { it.id }) { novel ->
                                    BookCoverCard(
                                        document = novel,
                                        isFavorite = novel.id in favorites,
                                        onClick = { onNavigateToDetail(novel.id) },
                                        onToggleFavorite = {
                                            coroutineScope.launch {
                                                repository.toggleFavorite(userId, novel.id)
                                            }
                                        },
                                        modifier = Modifier.width(160.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Section: Grands Classiques Africains & Patrimoine Burkinabè
                if (classicsAndHeritage.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(top = 20.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.BookmarkBorder,
                                        contentDescription = null,
                                        tint = SlateBluePrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Classiques & Patrimoine Africain",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(classicsAndHeritage, key = { it.id }) { novel ->
                                    BookCoverCard(
                                        document = novel,
                                        isFavorite = novel.id in favorites,
                                        onClick = { onNavigateToDetail(novel.id) },
                                        onToggleFavorite = {
                                            coroutineScope.launch {
                                                repository.toggleFavorite(userId, novel.id)
                                            }
                                        },
                                        modifier = Modifier.width(160.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Section: All / Filtered Novels Grid or List
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedGenre == "Tous genres") "Tous les romans (${filteredNovels.size})" else "$selectedGenre (${filteredNovels.size})",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            if (filteredNovels.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            if (!isOnline) Icons.Filled.WifiOff else Icons.Filled.SearchOff,
                            contentDescription = null,
                            tint = if (!isOnline) Color(0xFFEF4444) else TextSecondary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (!isOnline) "Aucune connexion Internet" else "Aucun roman trouvé",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (!isOnline) {
                                "Connecte-toi à Internet pour consulter les romans de cette catégorie."
                            } else {
                                "Sois le premier élève à proposer ou recommander un roman pour cette catégorie !"
                            },
                            fontSize = 13.sp,
                            color = TextSecondary,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        if (isOnline) {
                            Button(
                                onClick = onNavigateToUploadNovel,
                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreenPrimary)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Publier ce roman")
                            }
                        } else {
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        isRetryingSync = true
                                        try {
                                            if (NetworkHelper.checkRealInternetAccess() || NetworkHelper.isOnline(context)) {
                                                repository.syncFromCloud(force = true)
                                            }
                                        } finally {
                                            isRetryingSync = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreenPrimary)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Réessayer")
                            }
                        }
                    }
                }
            } else {
                items(chunkedNovels, key = { pair -> "novel_row_${pair.first().id}" }) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (novel in pair) {
                            Box(modifier = Modifier.weight(1f)) {
                                BookCoverCard(
                                    document = novel,
                                    isFavorite = novel.id in favorites,
                                    onClick = { onNavigateToDetail(novel.id) },
                                    onToggleFavorite = {
                                        coroutineScope.launch {
                                            repository.toggleFavorite(userId, novel.id)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
