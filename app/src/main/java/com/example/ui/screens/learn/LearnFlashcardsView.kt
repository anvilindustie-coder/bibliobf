package com.example.ui.screens.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Search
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
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.HapticHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnFlashcardsView(
    repository: BibliobfRepository,
    userId: String,
    initialGrade: String = "3e",
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val allDecks by repository.getAllFlashcardDecks().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedGradeFilter by remember { mutableStateOf("Tous") }
    var selectedSubjectFilter by remember { mutableStateOf("Tous") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchVisible by remember { mutableStateOf(false) }

    // Active Deck Study Session
    var activeDeckForStudy by remember { mutableStateOf<FlashcardDeckEntity?>(null) }
    var activeCards by remember { mutableStateOf<List<FlashcardItemEntity>>(emptyList()) }
    var currentCardIndex by remember { mutableIntStateOf(0) }
    var isAnswerRevealed by remember { mutableStateOf(false) }

    val gradeFilters = listOf("Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale")
    val subjectFilters = listOf("Tous", "Mathématiques", "Physique-Chimie", "SVT", "Français", "Histoire-Géo", "Anglais", "Philosophie")

    val filteredDecks = remember(allDecks, selectedGradeFilter, selectedSubjectFilter, searchQuery) {
        allDecks.filter { deck ->
            val matchesGrade = selectedGradeFilter == "Tous" || deck.gradeLevel.equals(selectedGradeFilter, ignoreCase = true)
            val matchesSubject = selectedSubjectFilter == "Tous" || deck.subject.equals(selectedSubjectFilter, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() || deck.title.contains(searchQuery, ignoreCase = true)
            matchesGrade && matchesSubject && matchesSearch
        }
    }

    // Intercept Back button during active study
    BackHandler(enabled = activeDeckForStudy != null) {
        activeDeckForStudy = null
    }

    if (activeDeckForStudy != null && activeCards.isNotEmpty()) {
        // Flashcard Study Screen (faithfully reproducing file_0000000093cc8210b40ee153811be6e3_46ad0b00.png)
        FlashcardStudySessionView(
            deck = activeDeckForStudy!!,
            cards = activeCards,
            currentIndex = currentCardIndex,
            isAnswerRevealed = isAnswerRevealed,
            onToggleAnswer = {
                HapticHelper.performClick(context)
                isAnswerRevealed = !isAnswerRevealed
            },
            onPrevCard = {
                if (currentCardIndex > 0) {
                    HapticHelper.performClick(context)
                    currentCardIndex--
                    isAnswerRevealed = false
                }
            },
            onNextCard = {
                if (currentCardIndex + 1 < activeCards.size) {
                    HapticHelper.performClick(context)
                    currentCardIndex++
                    isAnswerRevealed = false
                }
            },
            onMarkMastery = { isMastered ->
                HapticHelper.performClick(context)
                val currentCard = activeCards.getOrNull(currentCardIndex)
                if (currentCard != null) {
                    coroutineScope.launch {
                        repository.updateFlashcardMastery(userId, activeDeckForStudy!!.id, currentCard.id, isMastered)
                    }
                }
                if (currentCardIndex + 1 < activeCards.size) {
                    currentCardIndex++
                    isAnswerRevealed = false
                }
            },
            onBackToCatalog = {
                activeDeckForStudy = null
            }
        )
    } else {
        // Flashcards Catalog List Screen
        Column(
            modifier = modifier
                .fillMaxSize()
                .statusBarsPadding()
                .background(if (ThemeState.isDarkMode) DarkGlassSurface else Color(0xFFF8FAFC))
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        HapticHelper.performClick(context)
                        onBack()
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F5F9))
                        .testTag("flashcards_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = Color(0xFF1E293B)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Flashcards",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                    )
                    Text(
                        text = "Mémorise facilement et durablement !",
                        style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF64748B))
                    )
                }

                IconButton(
                    onClick = {
                        HapticHelper.performClick(context)
                        isSearchVisible = !isSearchVisible
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F5F9))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Rechercher",
                        tint = Color(0xFF1E293B)
                    )
                }
            }

            // Search bar
            AnimatedVisibility(visible = isSearchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Rechercher un paquet de cartes...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Banner
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD), Color(0xFFD1FAE5))
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = null,
                                    tint = Color(0xFF0284C7),
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Des cartes intelligentes pour mieux retenir !",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0369A1),
                                        fontSize = 17.sp
                                    )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Révise tes cours en quelques minutes avec la répétition active.",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = Color(0xFF0C4A6E),
                                        lineHeight = 16.sp
                                    )
                                )
                            }
                        }
                    }
                }

                // Filters
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Grade chips
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(gradeFilters) { g ->
                                val isSelected = selectedGradeFilter == g
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable {
                                            HapticHelper.performClick(context)
                                            selectedGradeFilter = g
                                        },
                                    color = if (isSelected) Color(0xFF0284C7) else Color(0xFFE2E8F0),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(
                                        text = if (g == "Tous") "Tous niveaux" else g,
                                        color = if (isSelected) Color.White else Color(0xFF334155),
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        // Subject chips
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(subjectFilters) { s ->
                                val isSelected = selectedSubjectFilter == s
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable {
                                            HapticHelper.performClick(context)
                                            selectedSubjectFilter = s
                                        },
                                    color = if (isSelected) Color(0xFF10B981) else Color(0xFFE2E8F0),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(
                                        text = s,
                                        color = if (isSelected) Color.White else Color(0xFF334155),
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Decks list or Empty State
                if (filteredDecks.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = Color.White,
                            shadowElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981).copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Layers,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Aucun paquet de flashcards",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1E293B)
                                    )
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Les paquets de flashcards ajoutés depuis l'administration ou importés via un fichier JSON apparaîtront ici pour tous les élèves.",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = Color(0xFF64748B),
                                        lineHeight = 18.sp
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(filteredDecks, key = { it.id }) { deck ->
                        DeckCatalogCard(
                            deck = deck,
                            onClick = {
                                HapticHelper.performClick(context)
                                coroutineScope.launch {
                                    val items = repository.getItemsForFlashcardDeckDirect(deck.id)
                                    if (items.isNotEmpty()) {
                                        activeDeckForStudy = deck
                                        activeCards = items
                                        currentCardIndex = 0
                                        isAnswerRevealed = false
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Deck Item in Catalog List
 */
@Composable
private fun DeckCatalogCard(
    deck: FlashcardDeckEntity,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("deck_card_${deck.id}"),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFD1FAE5)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = null,
                    tint = Color(0xFF059669),
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A),
                        fontSize = 15.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${deck.gradeLevel} • ${deck.subject} • ${deck.cardCount} cartes",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = Color(0xFF64748B),
                        fontSize = 12.sp
                    )
                )
            }

            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Réviser", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

/**
 * Flashcard Study Screen reproducing file_0000000093cc8210b40ee153811be6e3_46ad0b00.png
 */
@Composable
private fun FlashcardStudySessionView(
    deck: FlashcardDeckEntity,
    cards: List<FlashcardItemEntity>,
    currentIndex: Int,
    isAnswerRevealed: Boolean,
    onToggleAnswer: () -> Unit,
    onPrevCard: () -> Unit,
    onNextCard: () -> Unit,
    onMarkMastery: (Boolean) -> Unit,
    onBackToCatalog: () -> Unit
) {
    val currentCard = cards.getOrNull(currentIndex) ?: return
    val progress = (currentIndex + 1).toFloat() / cards.size.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(if (ThemeState.isDarkMode) DarkGlassSurface else Color(0xFFF8FAFC))
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 24.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackToCatalog,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF1F5F9))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = Color(0xFF1E293B)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Flashcards",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                )
                Text(
                    text = "Mémorise facilement et durablement !",
                    style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF64748B))
                )
            }

            IconButton(
                onClick = { /* bookmark deck */ },
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF1F5F9))
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkBorder,
                    contentDescription = "Favori",
                    tint = Color(0xFF1E293B)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD), Color(0xFFD1FAE5))
                    )
                )
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = Color(0xFF0284C7),
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = "Des cartes intelligentes pour mieux retenir !",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0369A1)
                        )
                    )
                    Text(
                        text = "Générées à partir de vos cours.",
                        style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF0C4A6E))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Badges row: 📖 Mathématiques | 📊 Niveau : Tous | ⏱ ~ 15 min
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFEFF6FF),
                modifier = Modifier.weight(1.2f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = deck.subject, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1D4ED8), maxLines = 1)
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFF0FDF4),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.BarChart, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Niveau : ${deck.gradeLevel}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF15803D), maxLines = 1)
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFFAF5FF),
                modifier = Modifier.weight(0.9f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.AccessTime, contentDescription = null, tint = Color(0xFF9333EA), modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "~ 15 min", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF7E22CE))
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Progress Counter "1 / 10" and bar
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${currentIndex + 1} / ${cards.size}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = Color(0xFF0284C7),
                trackColor = Color(0xFFE2E8F0)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Flashcard (Big White Box)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onToggleAnswer),
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Badge: Question or Réponse
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isAnswerRevealed) Color(0xFFD1FAE5) else Color(0xFFDBEAFE)
                ) {
                    Text(
                        text = if (isAnswerRevealed) "Réponse" else "Question",
                        color = if (isAnswerRevealed) Color(0xFF059669) else Color(0xFF2563EB),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                // Center Text: Question or Answer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (isAnswerRevealed) currentCard.answer else currentCard.question,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            fontSize = 20.sp,
                            lineHeight = 28.sp
                        ),
                        textAlign = TextAlign.Center
                    )
                }

                // Hint
                Text(
                    text = if (isAnswerRevealed) "Tapez pour revoir la question" else "Tapez pour révéler la réponse",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Controls: (<) circle | 👁 "Voir la réponse" | (>) circle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevCard,
                enabled = currentIndex > 0,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF1F5F9))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Précédent",
                    tint = if (currentIndex > 0) Color(0xFF1E293B) else Color(0xFFCBD5E1)
                )
            }

            Button(
                onClick = onToggleAnswer,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEFF6FF)),
                modifier = Modifier.height(46.dp)
            ) {
                Icon(
                    imageVector = if (isAnswerRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = null,
                    tint = Color(0xFF2563EB),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isAnswerRevealed) "Masquer la réponse" else "Voir la réponse",
                    color = Color(0xFF2563EB),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            IconButton(
                onClick = onNextCard,
                enabled = currentIndex + 1 < cards.size,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF1F5F9))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Suivant",
                    tint = if (currentIndex + 1 < cards.size) Color(0xFF1E293B) else Color(0xFFCBD5E1)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Mode d'apprentissage Card with "Je sais" and "Je ne sais pas"
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFFF8FAFC),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🏆", fontSize = 20.sp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mode d'apprentissage",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            fontSize = 13.sp
                        )
                    )
                    Text(
                        text = "Indique si tu connais la réponse pour suivre ta progression.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color(0xFF64748B),
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // "Je sais" (green check)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onMarkMastery(true) }
                        .padding(horizontal = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Je sais", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Je sais", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                }

                Spacer(modifier = Modifier.width(8.dp))

                // "Je ne sais pas" (red cross)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onMarkMastery(false) }
                        .padding(horizontal = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Je ne sais pas", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Je ne sais pas", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444))
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Bottom Button: "Voir toutes mes flashcards >"
        Button(
            onClick = onBackToCatalog,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEDE9FE)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Filled.GridView, contentDescription = null, tint = Color(0xFF7C3AED), modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Voir toutes mes flashcards",
                color = Color(0xFF7C3AED),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF7C3AED), modifier = Modifier.size(16.dp))
        }
    }
}
