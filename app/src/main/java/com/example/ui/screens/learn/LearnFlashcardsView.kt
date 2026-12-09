package com.example.ui.screens.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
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
    val isDark = ThemeState.isDarkMode

    val bgColor = if (isDark) DarkGlassSurface else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryTextColor = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryTextColor = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderColorDefault = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val iconButtonBg = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9)

    val allDecks by repository.getAllFlashcardDecks().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedGradeFilter by remember { mutableStateOf("Tous") }
    var selectedSubjectFilter by remember { mutableStateOf("Tous") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchVisible by remember { mutableStateOf(false) }
    var showDocGeneratorSheet by remember { mutableStateOf(false) }

    // Active Deck Study Session
    var activeDeckForStudy by remember { mutableStateOf<FlashcardDeckEntity?>(null) }
    var activeCards by remember { mutableStateOf<List<FlashcardItemEntity>>(emptyList()) }
    var currentCardIndex by remember { mutableIntStateOf(0) }
    var isAnswerRevealed by remember { mutableStateOf(false) }

    val gradeFilters = listOf("Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BEP 1", "BEP 2", "Bac Pro 1", "Bac Pro 2")
    val subjectFilters = listOf("Tous", "Mathématiques", "Physique-Chimie", "SVT", "Français", "Histoire-Géo", "Anglais", "Philosophie", "Électrotechnique", "Informatique")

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

    val currentStudyDeck = activeDeckForStudy
    if (currentStudyDeck != null && activeCards.isNotEmpty()) {
        FlashcardStudySessionView(
            deck = currentStudyDeck,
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
                        repository.updateFlashcardMastery(userId, currentStudyDeck.id, currentCard.id, isMastered)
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
                .background(bgColor)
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
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(iconButtonBg)
                        .testTag("flashcards_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = primaryTextColor
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Flashcards",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Mémorise facilement et durablement !",
                        style = MaterialTheme.typography.bodySmall.copy(color = secondaryTextColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        HapticHelper.performClick(context)
                        isSearchVisible = !isSearchVisible
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(iconButtonBg)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Rechercher",
                        tint = primaryTextColor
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
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = cardBg,
                        unfocusedContainerColor = cardBg,
                        focusedBorderColor = Color(0xFF10B981),
                        unfocusedBorderColor = borderColorDefault
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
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
                                    if (isDark) {
                                        listOf(Color(0xFF0C4A6E), Color(0xFF065F46))
                                    } else {
                                        listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD), Color(0xFFD1FAE5))
                                    }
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
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color.White.copy(alpha = 0.14f) else Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = null,
                                    tint = if (isDark) Color(0xFF34D399) else Color(0xFF0284C7),
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(16.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Des cartes ciblées pour mieux retenir !",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else Color(0xFF0369A1),
                                        fontSize = 16.5.sp
                                    )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Révise tes cours avec des cartes recto-verso issues de tes documents.",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0C4A6E),
                                        lineHeight = 16.sp
                                    )
                                )
                            }
                        }
                    }
                }

                // Action principale : Créer des flashcards depuis le contenu réel d'un document
                item {
                    Button(
                        onClick = {
                            HapticHelper.performClick(context)
                            showDocGeneratorSheet = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF10B981),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(min = 50.dp)
                            .testTag("btn_flashcards_create_from_doc")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoStories,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Créer depuis un document",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Filters
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    color = if (isSelected) Color(0xFF0284C7) else (if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(
                                        text = if (g == "Tous") "Tous niveaux" else g,
                                        color = if (isSelected) Color.White else primaryTextColor,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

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
                                    color = if (isSelected) Color(0xFF10B981) else (if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Text(
                                        text = s,
                                        color = if (isSelected) Color.White else primaryTextColor,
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
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            shape = RoundedCornerShape(20.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, borderColorDefault),
                            shadowElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981).copy(alpha = 0.14f)),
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
                                        color = primaryTextColor
                                    )
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        HapticHelper.performClick(context)
                                        showDocGeneratorSheet = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF10B981),
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_flashcards_empty_create")
                                ) {
                                    Icon(Icons.Filled.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Choisir un document", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                } else {
                    items(filteredDecks, key = { it.id }) { deck ->
                        DeckCatalogCard(
                            deck = deck,
                            isDark = isDark,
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

    if (showDocGeneratorSheet) {
        DocumentGeneratorPickerSheet(
            targetType = DocumentGeneratorTarget.FLASHCARDS,
            repository = repository,
            userId = userId,
            userGrade = initialGrade,
            onDismiss = { showDocGeneratorSheet = false },
            onFlashcardsGenerated = { deck, items ->
                showDocGeneratorSheet = false
                activeDeckForStudy = deck
                activeCards = items
                currentCardIndex = 0
                isAnswerRevealed = false
            }
        )
    }
}

/**
 * Deck Item in Catalog List
 */
@Composable
private fun DeckCatalogCard(
    deck: FlashcardDeckEntity,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryText = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryText = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("deck_card_${deck.id}"),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderCol),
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
                    .background(if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Layers,
                    contentDescription = null,
                    tint = if (isDark) Color(0xFF34D399) else Color(0xFF059669),
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        fontSize = 15.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${deck.gradeLevel} • ${deck.subject} • ${deck.cardCount} cartes",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = secondaryText,
                        fontSize = 12.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Réviser", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val isDark = ThemeState.isDarkMode

    val bgColor = if (isDark) DarkGlassSurface else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryText = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryText = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val iconButtonBg = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(bgColor)
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 16.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackToCatalog,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = primaryText
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = primaryText
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${deck.gradeLevel} • ${deck.subject}",
                    style = MaterialTheme.typography.bodySmall.copy(color = secondaryText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Responsive Badges Row
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFEFF6FF)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = if (isDark) SkyBlueLight else Color(0xFF2563EB),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = deck.subject,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) SkyBlueLight else Color(0xFF1D4ED8),
                        maxLines = 1
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0xFF064E3B).copy(alpha = 0.55f) else Color(0xFFF0FDF4)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.BarChart,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFF34D399) else Color(0xFF16A34A),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Niveau : ${deck.gradeLevel}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF15803D),
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Progress Counter "1 / 8" and bar
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${currentIndex + 1} / ${cards.size}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (isDark) SkyBlueLight else Color(0xFF0284C7),
                trackColor = borderCol
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Flashcard
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .clickable(onClick = onToggleAnswer),
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderCol),
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isAnswerRevealed) {
                        if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
                    } else {
                        if (isDark) Color(0xFF1E3A8A) else Color(0xFFDBEAFE)
                    }
                ) {
                    Text(
                        text = if (isAnswerRevealed) "Réponse" else "Question",
                        color = if (isAnswerRevealed) {
                            if (isDark) Color(0xFF6EE7B7) else Color(0xFF059669)
                        } else {
                            if (isDark) SkyBlueLight else Color(0xFF2563EB)
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (isAnswerRevealed) currentCard.answer else currentCard.question,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            fontSize = 19.sp,
                            lineHeight = 27.sp
                        ),
                        textAlign = TextAlign.Center
                    )
                }

                Text(
                    text = if (isAnswerRevealed) "Tapez pour revoir la question" else "Tapez pour révéler la réponse",
                    fontSize = 12.sp,
                    color = secondaryText
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevCard,
                enabled = currentIndex > 0,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Précédent",
                    tint = if (currentIndex > 0) primaryText else secondaryText.copy(alpha = 0.35f)
                )
            }

            Button(
                onClick = onToggleAnswer,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDark) Color(0xFF0C4A6E) else Color(0xFFEFF6FF)
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = if (isAnswerRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = null,
                    tint = if (isDark) SkyBlueLight else Color(0xFF2563EB),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isAnswerRevealed) "Masquer" else "Voir la réponse",
                    color = if (isDark) SkyBlueLight else Color(0xFF2563EB),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onNextCard,
                enabled = currentIndex + 1 < cards.size,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Suivant",
                    tint = if (currentIndex + 1 < cards.size) primaryText else secondaryText.copy(alpha = 0.35f)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Mastery row
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(1.dp, borderCol)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onMarkMastery(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Je sais", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }

                Button(
                    onClick = { onMarkMastery(false) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("À revoir", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = onBackToCatalog,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isDark) Color(0xFF334155) else Color(0xFFEDE9FE)
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                Icons.Filled.GridView,
                contentDescription = null,
                tint = if (isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Voir toutes mes flashcards",
                color = if (isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
