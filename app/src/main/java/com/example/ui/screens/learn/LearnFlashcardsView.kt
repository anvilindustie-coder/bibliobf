package com.example.ui.screens.learn

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.AudioHapticFeedbackHelper
import com.example.util.DocumentStudyRegenerator
import com.example.util.HapticHelper
import com.example.util.StudyCoverageMode
import com.example.util.StudyPageCoverageStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

    var selectedSubjectFilter by remember { mutableStateOf("Tous") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchVisible by remember { mutableStateOf(false) }
    var showDocGeneratorSheet by remember { mutableStateOf(false) }

    // Active Deck Study Session
    var activeDeckForStudy by remember { mutableStateOf<FlashcardDeckEntity?>(null) }
    var activeCards by remember { mutableStateOf<List<FlashcardItemEntity>>(emptyList()) }
    var currentCardIndex by remember { mutableIntStateOf(0) }
    var isAnswerRevealed by remember { mutableStateOf(false) }
    var isDeckFinished by remember { mutableStateOf(false) }
    var masteredCardIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var reviewLaterCardIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Page-rotating flashcards regeneration state
    var isRegeneratingDeck by remember { mutableStateOf(false) }
    var regenDeckProgress by remember { mutableFloatStateOf(0f) }
    var regenDeckStatus by remember { mutableStateOf("") }
    var regenDeckError by remember { mutableStateOf<String?>(null) }
    var regenDeckJob by remember { mutableStateOf<Job?>(null) }
    var regenCoverageVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            regenDeckJob?.cancel()
        }
    }

    fun startStudyDeck(deck: FlashcardDeckEntity, items: List<FlashcardItemEntity>) {
        activeDeckForStudy = deck
        activeCards = items
        currentCardIndex = 0
        isAnswerRevealed = false
        isDeckFinished = false
        masteredCardIds = emptySet()
        reviewLaterCardIds = emptySet()
        regenDeckError = null
        regenDeckStatus = ""
        regenDeckProgress = 0f
    }

    fun triggerRegenerateNextPages(deck: FlashcardDeckEntity, currentItems: List<FlashcardItemEntity>) {
        val docId = deck.sourceId?.takeIf { it.isNotBlank() } ?: return
        if (isRegeneratingDeck) return
        HapticHelper.performClick(context)
        isRegeneratingDeck = true
        regenDeckProgress = 0.06f
        regenDeckStatus = "Recherche d'autres pages..."
        regenDeckError = null

        regenDeckJob = coroutineScope.launch {
            try {
                val res = DocumentStudyRegenerator.regenerateFlashcardsFromNextPages(
                    context = context,
                    repository = repository,
                    userId = userId,
                    sourceId = docId,
                    fallbackGrade = deck.gradeLevel.ifBlank { initialGrade },
                    fallbackSubject = deck.subject.ifBlank { "Général" },
                    targetCount = currentItems.size.coerceIn(3, 50),
                    currentCards = currentItems,
                    onProgress = { progress, status ->
                        regenDeckProgress = progress.coerceIn(0f, 1f)
                        regenDeckStatus = status
                    }
                )
                isRegeneratingDeck = false
                regenDeckJob = null
                res.onSuccess { generated ->
                    regenCoverageVersion++
                    HapticHelper.performSuccess(context)
                    val toastMsg = when {
                        generated.cycleReset && generated.pagesLabel.isNotBlank() ->
                            "Nouveau cycle : ${generated.pagesLabel}"
                        generated.pagesLabel.isNotBlank() ->
                            "Nouvelles cartes (${generated.pagesLabel})"
                        else -> "Nouvelles cartes prêtes !"
                    }
                    Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                    startStudyDeck(generated.deck, generated.items)
                }.onFailure { err ->
                    HapticHelper.performError(context)
                    regenDeckError = err.message ?: "Impossible de régénérer les flashcards pour le moment."
                }
            } catch (e: CancellationException) {
                isRegeneratingDeck = false
                regenDeckJob = null
                throw e
            }
        }
    }

    val subjectFilters = listOf("Tous", "Mathématiques", "Physique-Chimie", "SVT", "Français", "Histoire-Géo", "Anglais", "Philosophie", "Électrotechnique", "Informatique")

    val filteredDecks = remember(allDecks, selectedSubjectFilter, searchQuery) {
        allDecks.filter { deck ->
            val matchesSubject = selectedSubjectFilter == "Tous" || deck.subject.equals(selectedSubjectFilter, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() || deck.title.contains(searchQuery, ignoreCase = true)
            matchesSubject && matchesSearch
        }
    }

    // Intercept Back button during sheet or active study
    BackHandler(enabled = isRegeneratingDeck || showDocGeneratorSheet || activeDeckForStudy != null) {
        when {
            isRegeneratingDeck -> {
                regenDeckJob?.cancel()
                regenDeckJob = null
                isRegeneratingDeck = false
                regenDeckStatus = ""
                regenDeckProgress = 0f
            }
            showDocGeneratorSheet -> showDocGeneratorSheet = false
            else -> activeDeckForStudy = null
        }
    }

    val currentStudyDeck = activeDeckForStudy
    if (currentStudyDeck != null && activeCards.isNotEmpty()) {
        val sourceDocId = currentStudyDeck.sourceId?.takeIf { it.isNotBlank() }
        val coverageSummary = remember(sourceDocId, userId, regenCoverageVersion, isDeckFinished) {
            if (sourceDocId != null) {
                StudyPageCoverageStore.getCoverageSummary(
                    context = context,
                    userId = userId,
                    sourceId = sourceDocId,
                    mode = StudyCoverageMode.FLASHCARDS
                )
            } else null
        }
        FlashcardStudySessionView(
            deck = currentStudyDeck,
            cards = activeCards,
            currentIndex = currentCardIndex,
            isAnswerRevealed = isAnswerRevealed,
            onToggleAnswer = {
                HapticHelper.performCardFlip(context)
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
                } else {
                    isDeckFinished = true
                    HapticHelper.performReward(context)
                }
            },
            onMarkMastery = { isMastered ->
                val currentCard = activeCards.getOrNull(currentCardIndex)
                if (currentCard != null) {
                    if (isMastered) {
                        masteredCardIds = masteredCardIds + currentCard.id
                        reviewLaterCardIds = reviewLaterCardIds - currentCard.id
                        com.example.util.SpacedRepetitionStore.recordFlashcardHit(context, userId, currentCard.question)
                    } else {
                        reviewLaterCardIds = reviewLaterCardIds + currentCard.id
                        masteredCardIds = masteredCardIds - currentCard.id
                        com.example.util.SpacedRepetitionStore.recordFlashcardMiss(
                            context, userId, currentStudyDeck.title, currentStudyDeck.subject, currentCard
                        )
                    }
                    coroutineScope.launch {
                        repository.updateFlashcardMastery(userId, currentStudyDeck.id, currentCard.id, isMastered)
                    }
                }
                if (currentCardIndex + 1 < activeCards.size) {
                    if (isMastered) HapticHelper.performSuccess(context)
                    else HapticHelper.performClick(context)
                    currentCardIndex++
                    isAnswerRevealed = false
                } else {
                    isDeckFinished = true
                    HapticHelper.performReward(context)
                }
            },
            onBackToCatalog = {
                activeDeckForStudy = null
                isDeckFinished = false
            },
            isDeckFinished = isDeckFinished,
            masteredCount = masteredCardIds.size,
            reviewLaterCount = reviewLaterCardIds.size,
            onRestartDeck = {
                HapticHelper.performClick(context)
                startStudyDeck(currentStudyDeck, activeCards)
            },
            onRegenerateNextPages = if (sourceDocId != null) {
                { triggerRegenerateNextPages(currentStudyDeck, activeCards) }
            } else null,
            isRegenerating = isRegeneratingDeck,
            regenerateLabel = if (coverageSummary?.allPagesCovered == true) {
                "Nouveau cycle de cartes"
            } else {
                "Nouvelles cartes (autres pages)"
            },
            coverageInfo = coverageSummary?.formatBadgeText(),
            regenerateProgress = regenDeckProgress,
            regenerateStatus = regenDeckStatus,
            regenerateError = regenDeckError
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

                // Spaced-repetition flashcard review card (J+1 -> J+3 -> J+7)
                item {
                    val srsCardsAll = remember(userId, activeDeckForStudy) {
                        com.example.util.SpacedRepetitionStore.loadFlashcardEntries(context, userId)
                    }
                    val srsCardsDue = remember(srsCardsAll) {
                        val now = System.currentTimeMillis()
                        srsCardsAll.filter { it.nextReviewAt <= now }
                    }
                    if (srsCardsAll.isNotEmpty()) {
                        val isDue = srsCardsDue.isNotEmpty()
                        val accent = if (isDue) Color(0xFFF59E0B) else Color(0xFF10B981)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = accent.copy(alpha = if (isDark) 0.16f else 0.10f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("srs_flashcards_review_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isDue) {
                                            "${srsCardsDue.size} carte${if (srsCardsDue.size > 1) "s" else ""} à revoir aujourd'hui"
                                        } else {
                                            "Révision espacée (${srsCardsAll.size})"
                                        },
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isDue) "Rappel J+1 / J+3 / J+7 pour mémoriser durablement"
                                        else "Cartes programmées (tu peux anticiper)",
                                        fontSize = 11.5.sp,
                                        color = secondaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        val session = com.example.util.SpacedRepetitionStore.buildFlashcardReviewSession(
                                            context = context,
                                            userId = userId,
                                            gradeLevel = initialGrade,
                                            includeUpcoming = true
                                        )
                                        if (session != null) {
                                            HapticHelper.performClick(context)
                                            startStudyDeck(session.first, session.second)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Réviser", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                                }
                            }
                        }
                    }
                }

                // Filters (Matières uniquement, plus de restriction de classe)
                item {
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
                                    text = "Vous n'avez pas encore créé de flashcards",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = primaryTextColor
                                    ),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Générez un paquet de cartes mémo pour mémoriser vos définitions et théorèmes !",
                                    fontSize = 12.5.sp,
                                    color = secondaryTextColor,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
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
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Créer mes cartes",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
                                        startStudyDeck(deck, items)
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
                startStudyDeck(deck, items)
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
                    text = "${deck.subject} • ${deck.cardCount} cartes",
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
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Réviser",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlashcardStudySessionView(
    deck: FlashcardDeckEntity,
    cards: List<FlashcardItemEntity>,
    currentIndex: Int,
    isAnswerRevealed: Boolean,
    onToggleAnswer: () -> Unit,
    onPrevCard: () -> Unit,
    onNextCard: () -> Unit,
    onMarkMastery: (Boolean) -> Unit,
    onBackToCatalog: () -> Unit,
    backButtonLabel: String = "Voir toutes mes flashcards",
    isDeckFinished: Boolean = false,
    masteredCount: Int = 0,
    reviewLaterCount: Int = 0,
    onRestartDeck: (() -> Unit)? = null,
    onRegenerateNextPages: (() -> Unit)? = null,
    isRegenerating: Boolean = false,
    regenerateLabel: String? = null,
    coverageInfo: String? = null,
    regenerateProgress: Float = 0f,
    regenerateStatus: String? = null,
    regenerateError: String? = null
) {
    val safeIndex = currentIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
    val currentCard = cards.getOrNull(safeIndex) ?: return
    val progress = (safeIndex + 1).toFloat() / cards.size.toFloat()
    val isDark = ThemeState.isDarkMode

    val bgColor = if (isDark) DarkGlassSurface else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryText = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryText = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val iconButtonBg = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9)

    val context = LocalContext.current
    var isSoundMuted by remember { mutableStateOf(AudioHapticFeedbackHelper.isMuted(context)) }
    LaunchedEffect(Unit) {
        AudioHapticFeedbackHelper.ensureInitialized(context)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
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
                    text = deck.subject,
                    style = MaterialTheme.typography.bodySmall.copy(color = secondaryText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    isSoundMuted = !isSoundMuted
                    AudioHapticFeedbackHelper.setMuted(context, isSoundMuted)
                    if (!isSoundMuted) HapticHelper.performClick(context)
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
                    .testTag("flashcard_sound_toggle")
            ) {
                Icon(
                    imageVector = if (isSoundMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                    contentDescription = if (isSoundMuted) "Activer le son" else "Couper le son",
                    tint = if (isSoundMuted) secondaryText else (if (isDark) SkyBlueLight else Color(0xFF0284C7)),
                    modifier = Modifier.size(20.dp)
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
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (isDeckFinished) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("flashcards_completion_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981).copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Paquet terminé !",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            ),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Tu as parcouru les ${cards.size} cartes de ce paquet.",
                            fontSize = 13.5.sp,
                            color = secondaryText,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC))
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "$masteredCount",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981),
                                    fontSize = 19.sp
                                )
                                Text("Maîtrisées", fontSize = 11.5.sp, color = secondaryText)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "$reviewLaterCount",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFEF4444),
                                    fontSize = 19.sp
                                )
                                Text("À revoir", fontSize = 11.5.sp, color = secondaryText)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${cards.size}",
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) SkyBlueLight else Color(0xFF0284C7),
                                    fontSize = 19.sp
                                )
                                Text("Cartes", fontSize = 11.5.sp, color = secondaryText)
                            }
                        }

                        if (!coverageInfo.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoStories,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = coverageInfo,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF10B981),
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }

                        if (onRegenerateNextPages != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            if (isRegenerating) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF10B981).copy(alpha = if (isDark) 0.16f else 0.08f),
                                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("flashcards_regen_progress_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color(0xFF10B981)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = regenerateStatus?.takeIf { it.isNotBlank() } ?: "Préparation d'autres pages...",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${(regenerateProgress * 100).toInt().coerceIn(0, 100)}%",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF10B981)
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { regenerateProgress.coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = Color(0xFF10B981),
                                            trackColor = borderCol
                                        )
                                    }
                                }
                            } else {
                                if (!regenerateError.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFEF4444).copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp)
                                    ) {
                                        Text(
                                            text = regenerateError,
                                            fontSize = 12.sp,
                                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                                Button(
                                    onClick = onRegenerateNextPages,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("flashcards_regenerate_next_pages_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = regenerateLabel ?: "Nouvelles cartes (autres pages)",
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (onRestartDeck != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onRestartDeck,
                                enabled = !isRegenerating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("flashcards_restart_same_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Revoir ce paquet",
                                    color = primaryText,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onBackToCatalog,
                            enabled = !isRegenerating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) Color(0xFF334155) else Color(0xFFEDE9FE)
                            ),
                            shape = RoundedCornerShape(14.dp),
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
                                text = backButtonLabel,
                                color = if (isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            return@Column
        }

        // Progress Counter "1 / 8" and bar
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${safeIndex + 1} / ${cards.size}",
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

        // Flashcard with swipe gestures (right = Je sais, left = À revoir)
        val swipeScope = rememberCoroutineScope()
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val cardWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val thresholdPx = cardWidthPx * 0.28f
            val swipeX = remember(safeIndex, deck.id) { Animatable(0f) }
            var isSwipingOut by remember(safeIndex, deck.id) { mutableStateOf(false) }

            val dragFraction = (swipeX.value / thresholdPx).coerceIn(-1f, 1f)
            val knownAccent = Color(0xFF10B981)
            val reviewAccent = Color(0xFFEF4444)
            val dynamicBorder = when {
                dragFraction > 0.06f -> lerp(borderCol, knownAccent, dragFraction)
                dragFraction < -0.06f -> lerp(borderCol, reviewAccent, -dragFraction)
                else -> borderCol
            }
            val dynamicBg = when {
                dragFraction > 0.06f -> lerp(cardBg, knownAccent.copy(alpha = if (isDark) 0.26f else 0.14f), dragFraction * 0.65f)
                dragFraction < -0.06f -> lerp(cardBg, reviewAccent.copy(alpha = if (isDark) 0.26f else 0.14f), (-dragFraction) * 0.65f)
                else -> cardBg
            }

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = swipeX.value
                        rotationZ = (swipeX.value / cardWidthPx) * 11f
                        val scaleDown = 1f - (abs(dragFraction) * 0.03f)
                        scaleX = scaleDown
                        scaleY = scaleDown
                    }
                    .pointerInput(safeIndex, deck.id, isSwipingOut) {
                        if (isSwipingOut) return@pointerInput
                        val velocityTracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                swipeScope.launch { swipeX.stop() }
                            },
                            onDragCancel = {
                                swipeScope.launch {
                                    swipeX.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.56f, stiffness = 460f)
                                    )
                                }
                            },
                            onDragEnd = {
                                val vx = velocityTracker.calculateVelocity().x
                                val shouldMarkKnown = swipeX.value > thresholdPx || vx > 900f
                                val shouldMarkReview = swipeX.value < -thresholdPx || vx < -900f
                                if (shouldMarkKnown || shouldMarkReview) {
                                    isSwipingOut = true
                                    val exitTarget = if (shouldMarkKnown) cardWidthPx * 1.25f else -cardWidthPx * 1.25f
                                    swipeScope.launch {
                                        swipeX.animateTo(exitTarget, tween(180))
                                        onMarkMastery(shouldMarkKnown)
                                    }
                                } else {
                                    swipeScope.launch {
                                        swipeX.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.52f, stiffness = 460f)
                                        )
                                    }
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val next = swipeX.value + dragAmount
                                swipeScope.launch { swipeX.snapTo(next) }
                                velocityTracker.addPosition(change.uptimeMillis, Offset(next, 0f))
                            }
                        )
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(enabled = !isSwipingOut, onClick = onToggleAnswer),
                shape = RoundedCornerShape(24.dp),
                color = dynamicBg,
                border = BorderStroke(if (abs(dragFraction) > 0.1f) 2.dp else 1.dp, dynamicBorder),
                shadowElevation = 3.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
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
                            text = if (isAnswerRevealed) "Taper pour retourner • Glisser pour classer" else "Taper pour révéler • Glisser pour classer",
                            fontSize = 11.5.sp,
                            color = secondaryText,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Live swipe direction pill indicator
                    if (abs(dragFraction) > 0.14f) {
                        val isRight = dragFraction > 0f
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isRight) knownAccent else reviewAccent,
                            modifier = Modifier
                                .align(if (isRight) Alignment.TopStart else Alignment.TopEnd)
                                .padding(16.dp)
                                .graphicsLayer {
                                    alpha = ((abs(dragFraction) - 0.12f) / 0.5f).coerceIn(0f, 1f)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRight) Icons.Filled.Check else Icons.Filled.Replay,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isRight) "Je sais" else "À revoir",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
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
                enabled = safeIndex > 0,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Précédent",
                    tint = if (safeIndex > 0) primaryText else secondaryText.copy(alpha = 0.35f)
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
                enabled = safeIndex + 1 < cards.size || onRestartDeck != null,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconButtonBg)
            ) {
                Icon(
                    imageVector = if (safeIndex + 1 < cards.size) {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    } else {
                        Icons.Default.Check
                    },
                    contentDescription = if (safeIndex + 1 < cards.size) "Suivant" else "Terminer le paquet",
                    tint = if (safeIndex + 1 < cards.size || onRestartDeck != null) {
                        primaryText
                    } else {
                        secondaryText.copy(alpha = 0.35f)
                    }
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
                        .testTag("flashcard_mark_known_button")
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
                        .testTag("flashcard_mark_review_button")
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
                text = backButtonLabel,
                color = if (isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    }
}
