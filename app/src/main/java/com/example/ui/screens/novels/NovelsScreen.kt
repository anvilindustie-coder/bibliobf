package com.example.ui.screens.novels

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.BookCoverCard
import com.example.ui.components.CompactBookRowItem
import com.example.ui.theme.*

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
    val currentUser by authRepository?.getCurrentUserFlow()?.collectAsStateWithLifecycle(initialValue = null)
        ?: remember { mutableStateOf(null) }
    val userId = currentUser?.id ?: "student_mohamed_1"

    val allDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val favoritesList by repository.getUserFavoriteDocIds(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites = remember(favoritesList) { favoritesList.toSet() }
    val coroutineScope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedGenre by remember { mutableStateOf(initialGenre?.ifBlank { "Tous genres" } ?: "Tous genres") }

    // Filter documents to strictly keep novels and literary works only
    val allNovels = remember(allDocs) {
        allDocs.filter { doc ->
            doc.docType.equals("Roman", ignoreCase = true) ||
            doc.category.equals("Roman", ignoreCase = true) ||
            doc.category in EducationTaxonomy.NOVEL_GENRES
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
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Retour")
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
                            Icons.Filled.SearchOff,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Aucun roman trouvé",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sois le premier élève à proposer ou recommander un roman pour cette catégorie !",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onNavigateToUploadNovel,
                            colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreenPrimary)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Publier ce roman")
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
