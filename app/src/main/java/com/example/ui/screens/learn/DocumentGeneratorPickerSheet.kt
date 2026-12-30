package com.example.ui.screens.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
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
import com.example.data.ai.AiEducationalTutor
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.AppErrorReporter
import com.example.util.DocumentContentExtractor
import com.example.util.DocumentTitleResolver
import com.example.util.ExternalPdfLauncher
import com.example.util.GradeMatcher
import com.example.util.HapticHelper
import com.example.util.NetworkHelper
import com.example.util.PdfStorageManager
import com.example.util.StudyCoverageMode
import com.example.util.StudyPageCoverageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer

enum class DocumentGeneratorTarget {
    QUIZ,
    FLASHCARDS
}

private enum class PickerDocFilter(val label: String, val tag: String) {
    ALL("Tous", "picker_filter_all"),
    READ("Lus", "picker_filter_read"),
    FAVORITES("Favoris", "picker_filter_favorites"),
    DOWNLOADS("Téléchargements", "picker_filter_downloads")
}

private val PICKER_DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

private fun normalizePickerQuery(input: String): String {
    return Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        .replace(PICKER_DIACRITICS_REGEX, "")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

internal fun isNovelForLearningPicker(doc: DocumentEntity): Boolean {
    val normTitle = normalizePickerQuery(doc.title)
    val normType = doc.docType.trim().lowercase()
    val normCat = doc.category.trim().lowercase()
    val normSubj = doc.subject.trim().lowercase()
    val normGrade = doc.gradeLevel.trim().lowercase()
    if (normType == "roman" || "roman" in normCat || doc.category in EducationTaxonomy.NOVEL_GENRES) {
        return true
    }
    if (normTitle.startsWith("roman ") || " le roman" in normTitle || "theme le roman" in normTitle) {
        return true
    }
    // Littérature tagged "Tous niveaux" (typically leisure novels like Batouala / Le Horla)
    return (normSubj == "littérature" || normSubj == "litterature") &&
        (normGrade == "tous niveaux" || normGrade.isBlank()) &&
        normType !in setOf("cours", "sujet", "devoir", "composition", "exercices", "fiche", "corrigé")
}

internal fun scoreDocumentForLearningPicker(
    doc: DocumentEntity,
    userGrade: String,
    userSeries: String,
    preferredSubjects: List<String>,
    recentSubjects: Set<String>,
    downloadedDocIds: Set<String>,
    readDocIds: Set<String>,
    favoriteDocIds: Set<String>
): Int {
    var score = 0
    val isAllLevels = doc.gradeLevel.equals("Tous niveaux", ignoreCase = true)
    if (!isAllLevels && GradeMatcher.isGradeStrictlyMatching(doc, userGrade, userSeries.ifBlank { null })) {
        score += 1000
    } else if (!isAllLevels && userGrade.isNotBlank() && doc.gradeLevel.contains(userGrade, ignoreCase = true)) {
        score += 650
    }

    val subjNorm = normalizePickerQuery(doc.subject)
    val titleNorm = normalizePickerQuery(doc.title)
    val keywordsNorm = normalizePickerQuery(doc.contentKeywords)

    if (preferredSubjects.any { pref ->
            pref.isNotBlank() && (subjNorm.contains(pref) || pref.contains(subjNorm) || titleNorm.contains(pref))
        }
    ) {
        score += 450
    }

    if (subjNorm.isNotBlank() && subjNorm in recentSubjects) {
        score += 320
    }

    val cleanSeries = normalizePickerQuery(userSeries)
    if (cleanSeries.isNotBlank() && cleanSeries != "enseignement general" && cleanSeries != "general") {
        if (titleNorm.contains(cleanSeries) || keywordsNorm.contains(cleanSeries) ||
            normalizePickerQuery(doc.gradeLevel).contains(cleanSeries)
        ) {
            score += 280
        }
    }

    if (doc.id in downloadedDocIds) score += 220
    if (doc.id in readDocIds) score += 180
    if (doc.id in favoriteDocIds) score += 150

    val dtLower = doc.docType.lowercase()
    val catLower = doc.category.lowercase()
    score += when {
        dtLower in setOf("cours", "fiche", "manuel") -> 185
        dtLower in setOf("sujet", "examen", "examen blanc", "annales", "sujet d'examen") ||
            "bepc" in catLower || "bac" in catLower || "examen" in catLower -> 170
        dtLower in setOf("devoir", "composition", "exercices", "td", "tp", "corrigé") -> 155
        dtLower == "livre" && !isNovelForLearningPicker(doc) -> 120
        else -> 0
    }

    if (isNovelForLearningPicker(doc)) {
        score -= 2500
    }

    score += (doc.rating * 10).toInt().coerceIn(0, 50)
    score += doc.downloadCount.coerceIn(0, 50)
    score += doc.readCount.coerceIn(0, 40)
    return score
}

internal fun filterAndRankGeneratorPickerDocs(
    allDocs: List<DocumentEntity>,
    filterName: String,
    normalizedQuery: String,
    userGrade: String,
    userSeries: String,
    preferredSubjectsRaw: String,
    readDocIds: Set<String>,
    readTimestamps: Map<String, Long>,
    favoriteDocIds: Set<String>,
    downloadedDocIds: Set<String>
): List<DocumentEntity> {
    val preferredSubjects = preferredSubjectsRaw
        .split(",", ";", "/")
        .map { normalizePickerQuery(it) }
        .filter { it.isNotBlank() }

    val recentSubjects = allDocs
        .asSequence()
        .filter { it.id in readDocIds && it.subject.isNotBlank() }
        .map { normalizePickerQuery(it.subject) }
        .filter { it.isNotBlank() }
        .toSet()

    val scoped = when (filterName) {
        "READ" -> allDocs
            .filter { it.id in readDocIds }
            .sortedByDescending { readTimestamps[it.id] ?: 0L }
        "FAVORITES" -> allDocs.filter { it.id in favoriteDocIds }
        "DOWNLOADS" -> allDocs.filter { it.id in downloadedDocIds }
        else -> {
            if (normalizedQuery.isNotBlank()) {
                allDocs
            } else {
                // Keep novels out of default academic suggestions unless the student actually read/favorited them
                val educational = allDocs.filter { doc ->
                    !isNovelForLearningPicker(doc) || doc.id in readDocIds || doc.id in favoriteDocIds
                }
                educational.ifEmpty { allDocs }
            }
        }
    }

    val queryMatched = if (normalizedQuery.isBlank()) {
        scoped
    } else {
        val tokens = normalizedQuery.split(" ").filter { it.isNotBlank() }
        scoped.filter { doc ->
            val resolvedTitle = DocumentTitleResolver.resolveDisplayTitle(doc)
            val haystack = normalizePickerQuery(
                "$resolvedTitle ${doc.subject} ${doc.gradeLevel} ${doc.docType} ${doc.category} ${doc.year} ${doc.contentKeywords}"
            )
            tokens.all { tok ->
                haystack.contains(tok) ||
                    (tok in listOf("math", "maths") && haystack.contains("mathematique")) ||
                    (tok == "pc" && (haystack.contains("physique") || haystack.contains("chimie"))) ||
                    (tok == "philo" && haystack.contains("philosophie"))
            }
        }
    }

    if (filterName == "READ") {
        return queryMatched
    }

    val scoreCache = HashMap<String, Int>(queryMatched.size)
    queryMatched.forEach { doc ->
        scoreCache[doc.id] = scoreDocumentForLearningPicker(
            doc = doc,
            userGrade = userGrade,
            userSeries = userSeries,
            preferredSubjects = preferredSubjects,
            recentSubjects = recentSubjects,
            downloadedDocIds = downloadedDocIds,
            readDocIds = readDocIds,
            favoriteDocIds = favoriteDocIds
        )
    }

    return queryMatched.sortedWith(
        compareByDescending<DocumentEntity> { scoreCache[it.id] ?: 0 }
            .thenByDescending { it.publicationDateMillis }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentGeneratorPickerSheet(
    targetType: DocumentGeneratorTarget,
    repository: BibliobfRepository,
    userId: String,
    userGrade: String,
    onDismiss: () -> Unit,
    onQuizGenerated: (QuizEntity, List<QuizQuestionEntity>) -> Unit = { _, _ -> },
    onFlashcardsGenerated: (FlashcardDeckEntity, List<FlashcardItemEntity>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode

    val sheetBg = if (isDark) DarkGlassSurface else Color(0xFFF8FAFC)
    val cardBg = if (isDark) Color(0xFF1E293B) else Color.White
    val primaryText = if (isDark) DarkTextPrimary else Color(0xFF0F172A)
    val secondaryText = if (isDark) DarkTextSecondary else Color(0xFF64748B)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val accentColor = if (targetType == DocumentGeneratorTarget.QUIZ) {
        if (isDark) SkyBlueLight else Color(0xFF0284C7)
    } else {
        Color(0xFF10B981)
    }
    val accentOnColor = if (targetType == DocumentGeneratorTarget.QUIZ && isDark) Color(0xFF0F172A) else Color.White

    val rawDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val readingHistory by repository.getUserReadingHistory(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteIdsList by repository.getUserFavoriteDocIds(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadsList by repository.getAllDownloads().collectAsStateWithLifecycle(initialValue = emptyList())

    val allDocs = remember(rawDocs) {
        rawDocs.filter { !BibliobfRepository.isTestOrJunkDocument(it.title, it.description, it.contentKeywords) }
    }

    LaunchedEffect(allDocs.isEmpty()) {
        if (allDocs.isEmpty() && NetworkHelper.isOnline(context)) {
            repository.syncFromCloud()
        }
    }

    val cachedDocIds by produceState(initialValue = emptySet<String>(), downloadsList, allDocs) {
        value = withContext(Dispatchers.IO) {
            val fromFiles = PdfStorageManager.getAllCachedDocIds(context)
            val fromDb = downloadsList.map { it.docId }
            (fromFiles + fromDb).toSet()
        }
    }

    val readTimestamps = remember(readingHistory) {
        readingHistory.associate { it.docId to it.lastReadTimestamp }
    }
    val readDocIds = remember(readingHistory) {
        readingHistory.mapTo(HashSet()) { it.docId }
    }
    val favoriteDocIds = remember(favoriteIdsList) { favoriteIdsList.toHashSet() }
    val downloadedDocIds = remember(allDocs, cachedDocIds) {
        allDocs.filter { doc ->
            val rawId = doc.id.removePrefix("doc_")
            doc.id in cachedDocIds || rawId in cachedDocIds
        }.mapTo(HashSet()) { it.id }
    }

    val userProfile by produceState<UserEntity?>(initialValue = null, userId) {
        value = repository.getUserByIdDirect(userId)
    }
    val effectiveGrade = userProfile?.gradeLevel?.takeIf { it.isNotBlank() } ?: userGrade
    val userSeries = userProfile?.seriesOrOption.orEmpty()
    val preferredSubjectsRaw = userProfile?.preferredSubjects.orEmpty()

    var activeFilter by remember { mutableStateOf(PickerDocFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    val itemCountOptions = remember { listOf(5, 10, 20, 30, 50) }
    var selectedItemCount by remember {
        mutableIntStateOf(if (targetType == DocumentGeneratorTarget.QUIZ) 10 else 10)
    }
    var isCustomCount by remember { mutableStateOf(false) }
    var customCountInput by remember { mutableStateOf("") }
    var userDirective by remember { mutableStateOf("") }

    val effectiveItemCount = remember(selectedItemCount, isCustomCount, customCountInput) {
        if (isCustomCount) {
            (customCountInput.toIntOrNull() ?: selectedItemCount).coerceIn(3, 50)
        } else {
            selectedItemCount
        }
    }

    var isGenerating by remember { mutableStateOf(false) }
    var generationProgress by remember { mutableFloatStateOf(0f) }
    var generatingDocTitle by remember { mutableStateOf("") }
    var generationStatus by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastFailedDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    val animatedGenerationProgress by animateFloatAsState(
        targetValue = generationProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "picker_generation_progress"
    )

    val normalizedQuery = remember(searchQuery) { normalizePickerQuery(searchQuery) }

    fun cancelGeneration() {
        generationJob?.cancel()
        generationJob = null
        isGenerating = false
        generationProgress = 0f
        generationStatus = ""
    }

    DisposableEffect(Unit) {
        onDispose {
            generationJob?.cancel()
        }
    }

    BackHandler(enabled = isGenerating) {
        cancelGeneration()
    }

    val filteredDocs by remember(
        allDocs,
        activeFilter,
        readDocIds,
        readTimestamps,
        favoriteDocIds,
        downloadedDocIds,
        normalizedQuery,
        effectiveGrade,
        userSeries,
        preferredSubjectsRaw
    ) {
        derivedStateOf {
            filterAndRankGeneratorPickerDocs(
                allDocs = allDocs,
                filterName = activeFilter.name,
                normalizedQuery = normalizedQuery,
                userGrade = effectiveGrade,
                userSeries = userSeries,
                preferredSubjectsRaw = preferredSubjectsRaw,
                readDocIds = readDocIds,
                readTimestamps = readTimestamps,
                favoriteDocIds = favoriteDocIds,
                downloadedDocIds = downloadedDocIds
            )
        }
    }

    fun launchGeneration(doc: DocumentEntity) {
        if (isGenerating) return
        HapticHelper.performClick(context)
        val displayTitle = DocumentTitleResolver.resolveDisplayTitle(doc)
        isGenerating = true
        generationProgress = 0.05f
        generatingDocTitle = displayTitle
        generationStatus = "Préparation du document..."
        errorMessage = null
        lastFailedDoc = null

        generationJob = coroutineScope.launch {
            val tutor = AiEducationalTutor(context)
            try {
                val hydratedDoc = repository.ensureDocumentHydrated(doc.id) ?: doc
                val coverageMode = if (targetType == DocumentGeneratorTarget.QUIZ) {
                    StudyCoverageMode.QUIZ
                } else {
                    StudyCoverageMode.FLASHCARDS
                }
                val excludedPages = StudyPageCoverageStore.getUsedPagesOneBased(
                    context = context,
                    userId = userId,
                    sourceId = hydratedDoc.id,
                    mode = coverageMode
                )
                val excludedPrompts = StudyPageCoverageStore.getSeenPrompts(
                    context = context,
                    userId = userId,
                    sourceId = hydratedDoc.id,
                    mode = coverageMode
                )
                val extractedResult = DocumentContentExtractor.extractRealContent(
                    context = context,
                    doc = hydratedDoc,
                    targetItemCount = effectiveItemCount,
                    excludedPagesOneBased = excludedPages,
                    onProgress = { progress, status ->
                        generationProgress = progress.coerceIn(0.05f, 0.44f)
                        generationStatus = status
                    }
                )

                val extracted = extractedResult.getOrElse { err ->
                    throw IllegalStateException(
                        err.message ?: "Contenu du document inaccessible."
                    )
                }

                val pagesLabel = StudyPageCoverageStore.formatPagesLabel(
                    pagesOneBased = extracted.pagesUsedOneBased,
                    totalPages = extracted.totalPages
                )
                val pageHint = if (extracted.cycleReset && pagesLabel.isNotBlank()) {
                    "$pagesLabel (nouveau cycle : privilégie des éléments inédits)"
                } else {
                    pagesLabel
                }

                if (targetType == DocumentGeneratorTarget.QUIZ) {
                    generationProgress = 0.45f
                    generationStatus = if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des questions..."
                    val (quiz, questions) = tutor.generateQuiz(
                        sourceId = hydratedDoc.id,
                        sourceType = extracted.sourceKind,
                        title = displayTitle,
                        contentOrSummary = extracted.textContent,
                        grade = hydratedDoc.gradeLevel.ifBlank { userGrade },
                        subject = hydratedDoc.subject.ifBlank { "Général" },
                        pageBitmaps = extracted.pageBitmaps,
                        questionCount = effectiveItemCount,
                        userDirective = userDirective,
                        segments = extracted.segments,
                        excludedItems = excludedPrompts,
                        coveredPagesHint = pageHint,
                        onPercentProgress = { progress, label ->
                            generationProgress = progress.coerceIn(0.45f, 0.98f)
                            generationStatus = label
                        }
                    )
                    repository.saveQuizWithQuestions(quiz, questions)
                    StudyPageCoverageStore.recordCoverage(
                        context = context,
                        userId = userId,
                        sourceId = hydratedDoc.id,
                        mode = StudyCoverageMode.QUIZ,
                        pagesUsedOneBased = extracted.pagesUsedOneBased,
                        totalPages = extracted.totalPages,
                        newPrompts = questions.map { it.questionText },
                        cycleReset = extracted.cycleReset
                    )
                    generationProgress = 1f
                    HapticHelper.performSuccess(context)
                    isGenerating = false
                    generationJob = null
                    onQuizGenerated(quiz, questions)
                } else {
                    generationProgress = 0.45f
                    generationStatus = if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des cartes..."
                    val (deck, items) = tutor.generateFlashcards(
                        sourceId = hydratedDoc.id,
                        title = displayTitle,
                        contentOrSummary = extracted.textContent,
                        grade = hydratedDoc.gradeLevel.ifBlank { userGrade },
                        subject = hydratedDoc.subject.ifBlank { "Général" },
                        pageBitmaps = extracted.pageBitmaps,
                        cardCount = effectiveItemCount,
                        userDirective = userDirective,
                        segments = extracted.segments,
                        excludedItems = excludedPrompts,
                        coveredPagesHint = pageHint,
                        onPercentProgress = { progress, label ->
                            generationProgress = progress.coerceIn(0.45f, 0.98f)
                            generationStatus = label
                        }
                    )
                    repository.saveDeckWithItems(deck, items)
                    StudyPageCoverageStore.recordCoverage(
                        context = context,
                        userId = userId,
                        sourceId = hydratedDoc.id,
                        mode = StudyCoverageMode.FLASHCARDS,
                        pagesUsedOneBased = extracted.pagesUsedOneBased,
                        totalPages = extracted.totalPages,
                        newPrompts = items.map { it.question },
                        cycleReset = extracted.cycleReset
                    )
                    generationProgress = 1f
                    HapticHelper.performSuccess(context)
                    isGenerating = false
                    generationJob = null
                    onFlashcardsGenerated(deck, items)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                throw e
            } catch (e: com.example.data.ai.AiServiceException) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                lastFailedDoc = doc
                errorMessage = tutor.sanitizeUserFacingError(e.userFriendlyMessage.replace("**", ""), "fr")
            } catch (e: Exception) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                lastFailedDoc = doc
                val rawMsg = e.message.orEmpty()
                if (rawMsg.contains("n'est pas accessible", ignoreCase = true) ||
                    rawMsg.contains("contient pas assez", ignoreCase = true) ||
                    rawMsg.contains("Contenu réel", ignoreCase = true) ||
                    rawMsg.contains("Impossible de télécharger", ignoreCase = true) ||
                    rawMsg.contains("Impossible de lire", ignoreCase = true) ||
                    rawMsg.contains("protégé ou illisible", ignoreCase = true) ||
                    rawMsg.contains("fichier PDF est", ignoreCase = true) ||
                    rawMsg.contains("Connexion Internet requise", ignoreCase = true)
                ) {
                    errorMessage = tutor.sanitizeUserFacingError(rawMsg, "fr")
                } else {
                    AppErrorReporter.reportNonFatal(
                        context = context,
                        category = "AI",
                        title = "Erreur génération ${targetType.name}",
                        details = rawMsg,
                        docId = doc.id,
                        docTitle = displayTitle,
                        screen = "DocumentGeneratorPickerSheet",
                        userGrade = effectiveGrade,
                        throwable = e
                    )
                    errorMessage = tutor.sanitizeUserFacingError(
                        tutor.formatAiErrorMessage(e, "fr").replace("**", ""),
                        "fr"
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (isGenerating) cancelGeneration()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        modifier = Modifier.testTag("doc_generator_picker_sheet")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (targetType == DocumentGeneratorTarget.QUIZ) {
                                "Créer un quiz"
                            } else {
                                "Créer des flashcards"
                            },
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (effectiveGrade.isNotBlank()) {
                                "Suggérés pour ta classe ($effectiveGrade) et tes matières"
                            } else {
                                "Choisis un document pour continuer"
                            },
                            fontSize = 12.sp,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isGenerating) cancelGeneration()
                            onDismiss()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .testTag("picker_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer",
                            tint = primaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Rechercher un document...", fontSize = 13.5.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Effacer", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = cardBg,
                        unfocusedContainerColor = cardBg,
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = borderCol
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("picker_search_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Responsive source filters: Tous, Lus, Favoris, Téléchargements
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PickerDocFilter.entries.forEach { filter ->
                        val selected = activeFilter == filter
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) accentColor else cardBg,
                            border = BorderStroke(1.dp, if (selected) accentColor else borderCol),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(enabled = !isGenerating) {
                                    HapticHelper.performClick(context)
                                    activeFilter = filter
                                }
                                .testTag(filter.tag)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = filter.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accentOnColor else primaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Extended count selector (5, 10, 20, 30, 50 + Custom)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val unitLabel = if (targetType == DocumentGeneratorTarget.QUIZ) "questions" else "cartes"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Nombre :",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemCountOptions.forEach { countVal ->
                                val selected = !isCustomCount && selectedItemCount == countVal
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) accentColor.copy(alpha = 0.16f) else cardBg,
                                    border = BorderStroke(1.dp, if (selected) accentColor else borderCol),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !isGenerating) {
                                            HapticHelper.performClick(context)
                                            isCustomCount = false
                                            selectedItemCount = countVal
                                        }
                                ) {
                                    Text(
                                        text = "$countVal",
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) accentColor else primaryText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            // Custom Count Chip
                            val customSelected = isCustomCount
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (customSelected) accentColor.copy(alpha = 0.16f) else cardBg,
                                border = BorderStroke(1.dp, if (customSelected) accentColor else borderCol),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isGenerating) {
                                        HapticHelper.performClick(context)
                                        isCustomCount = true
                                    }
                            ) {
                                Text(
                                    text = if (isCustomCount && customCountInput.isNotBlank()) "$effectiveItemCount $unitLabel" else "Autre...",
                                    fontSize = 12.sp,
                                    fontWeight = if (customSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (customSelected) accentColor else primaryText,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (isCustomCount) {
                        OutlinedTextField(
                            value = customCountInput,
                            onValueChange = { input ->
                                if (input.all { it.isDigit() } && input.length <= 2) {
                                    customCountInput = input
                                }
                            },
                            placeholder = { Text("Nombre exact (ex : 25, max 50)") },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = borderCol
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp)
                                .testTag("input_generator_custom_count")
                        )
                    }

                    // User directive input
                    OutlinedTextField(
                        value = userDirective,
                        onValueChange = { userDirective = it },
                        placeholder = { Text("Directive (ex : Questions difficiles, focus calculs...)") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            if (userDirective.isNotBlank()) {
                                IconButton(onClick = { userDirective = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Effacer", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = borderCol
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .testTag("input_generator_directive")
                    )
                }

                // Inline Generation Progress with LinearProgressIndicator + % + Annuler
                AnimatedVisibility(visible = isGenerating) {
                    val percentInt = (animatedGenerationProgress * 100).toInt().coerceIn(0, 100)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = accentColor.copy(alpha = if (isDark) 0.16f else 0.10f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .testTag("picker_generation_progress_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = accentColor
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = generatingDocTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = generationStatus.ifBlank { "Préparation..." },
                                        fontSize = 12.sp,
                                        color = accentColor,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "$percentInt%",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accentColor
                                )
                            }

                            LinearProgressIndicator(
                                progress = { animatedGenerationProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accentColor,
                                trackColor = borderCol.copy(alpha = 0.6f)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = { cancelGeneration() },
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_picker_cancel_generation")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = null,
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Annuler",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFEF4444),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Inline Error Banner with Retry
                errorMessage?.let { errMsg ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF450A0A) else Color(0xFFFEF2F2),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = errMsg,
                                fontSize = 12.sp,
                                color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                modifier = Modifier.weight(1f)
                            )
                            lastFailedDoc?.let { retryDoc ->
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(
                                    onClick = { launchGeneration(retryDoc) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Réessayer", fontWeight = FontWeight.Bold, color = Color(0xFFEF4444))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Document List
                if (filteredDocs.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, borderCol),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Aucun document trouvé",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = primaryText
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(filteredDocs, key = { it.id }) { doc ->
                            val displayTitle = remember(doc.id, doc.title, doc.subject, doc.gradeLevel, doc.docType) {
                                DocumentTitleResolver.resolveDisplayTitle(doc)
                            }
                            val isDownloaded = doc.id in downloadedDocIds
                            val isRead = doc.id in readDocIds
                            val isScanned = ExternalPdfLauncher.isScannedDocument(doc)

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, borderCol),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = !isGenerating) { launchGeneration(doc) }
                                    .testTag("picker_doc_card_${doc.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(accentColor.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isScanned) Icons.Outlined.PhotoLibrary else Icons.Filled.PictureAsPdf,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayTitle,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = primaryText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (doc.gradeLevel.isNotBlank()) {
                                                PickerTagChip(doc.gradeLevel, accentColor, isDark)
                                            }
                                            if (doc.subject.isNotBlank()) {
                                                PickerTagChip(doc.subject, secondaryText, isDark, neutral = true)
                                            }
                                            if (isDownloaded) {
                                                PickerTagChip("Hors-ligne", Color(0xFF10B981), isDark)
                                            } else if (isRead) {
                                                PickerTagChip("Lu", Color(0xFF6366F1), isDark)
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Button(
                                        onClick = { launchGeneration(doc) },
                                        enabled = !isGenerating,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accentColor,
                                            contentColor = accentOnColor
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_pick_doc_${doc.id}")
                                    ) {
                                        Text(
                                            text = "Créer",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerTagChip(
    text: String,
    tint: Color,
    isDark: Boolean,
    neutral: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (neutral) {
            if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9)
        } else {
            tint.copy(alpha = if (isDark) 0.2f else 0.12f)
        }
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (neutral && isDark) DarkTextSecondary else tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
