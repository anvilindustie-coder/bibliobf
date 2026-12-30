package com.example.ui.screens.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.AiServiceException
import com.example.data.model.DocumentEntity
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.AppErrorReporter
import com.example.util.DocumentContentExtractor
import com.example.util.DocumentTitleResolver
import com.example.util.HapticHelper
import com.example.util.StudyCoverageMode
import com.example.util.StudyPageCoverageStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentDirectTransformSheet(
    doc: DocumentEntity,
    initialTarget: DocumentGeneratorTarget = DocumentGeneratorTarget.QUIZ,
    preferredStartPage: Int = 0,
    repository: BibliobfRepository,
    onDismiss: () -> Unit,
    onQuizCreated: (QuizEntity) -> Unit = {},
    onQuizCreatedWithQuestions: (QuizEntity, List<QuizQuestionEntity>) -> Unit = { _, _ -> },
    onDeckCreated: (FlashcardDeckEntity) -> Unit = {},
    onDeckCreatedWithItems: (FlashcardDeckEntity, List<FlashcardItemEntity>) -> Unit = { _, _ -> },
    userId: String = "default"
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode

    var currentTarget by remember { mutableStateOf(initialTarget) }
    val countPresets = remember { listOf(5, 10, 20, 30, 50) }
    var selectedCount by remember { mutableIntStateOf(10) }
    var isCustomCount by remember { mutableStateOf(false) }
    var customCountInput by remember { mutableStateOf("") }
    var userDirective by remember { mutableStateOf("") }

    var isGenerating by remember { mutableStateOf(false) }
    var generationProgress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var generationJob by remember { mutableStateOf<Job?>(null) }

    val animatedProgress by animateFloatAsState(
        targetValue = generationProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "direct_transform_progress"
    )

    val effectiveCount = remember(selectedCount, isCustomCount, customCountInput) {
        if (isCustomCount) {
            (customCountInput.toIntOrNull() ?: selectedCount).coerceIn(3, 50)
        } else {
            selectedCount
        }
    }

    val displayTitle = remember(doc) { DocumentTitleResolver.resolveDisplayTitle(doc) }
    val accentColor = if (currentTarget == DocumentGeneratorTarget.QUIZ) SlateBluePrimary else BibliobfGreen
    val sheetBg = if (isDark) Color(0xFF0F172A) else Color.White
    val cardBg = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
    val borderCol = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    fun cancelGeneration() {
        generationJob?.cancel()
        generationJob = null
        isGenerating = false
        generationProgress = 0f
        statusText = ""
    }

    DisposableEffect(Unit) {
        onDispose {
            generationJob?.cancel()
        }
    }

    BackHandler(enabled = isGenerating) {
        cancelGeneration()
    }

    fun triggerGeneration() {
        if (isGenerating) return
        HapticHelper.performClick(context)
        isGenerating = true
        generationProgress = 0.05f
        errorMessage = null
        successMessage = null
        statusText = "Préparation du document..."

        generationJob = coroutineScope.launch {
            val tutor = AiEducationalTutor(context)
            try {
                val hydratedDoc = repository.ensureDocumentHydrated(doc.id) ?: doc
                val coverageMode = if (currentTarget == DocumentGeneratorTarget.QUIZ) {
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
                    preferredStartPage = preferredStartPage,
                    targetItemCount = effectiveCount,
                    excludedPagesOneBased = excludedPages,
                    onProgress = { progress, label ->
                        generationProgress = progress.coerceIn(0.05f, 0.44f)
                        statusText = label
                    }
                )

                val extracted = extractedResult.getOrElse { err ->
                    throw IllegalStateException(err.message ?: "Contenu du document inaccessible.")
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

                if (currentTarget == DocumentGeneratorTarget.QUIZ) {
                    generationProgress = 0.45f
                    statusText = if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des questions..."
                    val (quiz, questions) = tutor.generateQuiz(
                        sourceId = hydratedDoc.id,
                        sourceType = extracted.sourceKind,
                        title = displayTitle,
                        contentOrSummary = extracted.textContent,
                        grade = hydratedDoc.gradeLevel.ifBlank { "Tous niveaux" },
                        subject = hydratedDoc.subject.ifBlank { "Général" },
                        pageBitmaps = extracted.pageBitmaps,
                        questionCount = effectiveCount,
                        userDirective = userDirective,
                        segments = extracted.segments,
                        excludedItems = excludedPrompts,
                        coveredPagesHint = pageHint,
                        onPercentProgress = { progress, label ->
                            generationProgress = progress.coerceIn(0.45f, 0.98f)
                            statusText = label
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
                    successMessage = if (pagesLabel.isNotBlank()) {
                        "Quiz de ${questions.size} questions créé ($pagesLabel) !"
                    } else {
                        "Quiz de ${questions.size} questions créé avec succès !"
                    }
                    onQuizCreated(quiz)
                    onQuizCreatedWithQuestions(quiz, questions)
                } else {
                    generationProgress = 0.45f
                    statusText = if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des cartes..."
                    val (deck, items) = tutor.generateFlashcards(
                        sourceId = hydratedDoc.id,
                        title = displayTitle,
                        contentOrSummary = extracted.textContent,
                        grade = hydratedDoc.gradeLevel.ifBlank { "Tous niveaux" },
                        subject = hydratedDoc.subject.ifBlank { "Général" },
                        pageBitmaps = extracted.pageBitmaps,
                        cardCount = effectiveCount,
                        userDirective = userDirective,
                        segments = extracted.segments,
                        excludedItems = excludedPrompts,
                        coveredPagesHint = pageHint,
                        onPercentProgress = { progress, label ->
                            generationProgress = progress.coerceIn(0.45f, 0.98f)
                            statusText = label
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
                    successMessage = if (pagesLabel.isNotBlank()) {
                        "Paquet de ${items.size} cartes créé ($pagesLabel) !"
                    } else {
                        "Paquet de ${items.size} cartes créé avec succès !"
                    }
                    onDeckCreated(deck)
                    onDeckCreatedWithItems(deck, items)
                }
            } catch (e: CancellationException) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                throw e
            } catch (e: AiServiceException) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                errorMessage = tutor.sanitizeUserFacingError(e.userFriendlyMessage.replace("**", ""), "fr")
            } catch (e: Exception) {
                isGenerating = false
                generationJob = null
                generationProgress = 0f
                val msg = e.message.orEmpty()
                if (msg.contains("n'est pas accessible", ignoreCase = true) ||
                    msg.contains("contient pas assez", ignoreCase = true) ||
                    msg.contains("Contenu réel", ignoreCase = true) ||
                    msg.contains("Impossible de télécharger", ignoreCase = true) ||
                    msg.contains("Impossible de lire", ignoreCase = true) ||
                    msg.contains("protégé ou illisible", ignoreCase = true) ||
                    msg.contains("fichier PDF est", ignoreCase = true) ||
                    msg.contains("Connexion Internet requise", ignoreCase = true)
                ) {
                    errorMessage = tutor.sanitizeUserFacingError(msg, "fr")
                } else {
                    AppErrorReporter.reportNonFatal(
                        context = context,
                        category = "AI",
                        title = "Erreur transformation document",
                        details = msg,
                        docId = doc.id,
                        docTitle = displayTitle,
                        screen = "DocumentDirectTransformSheet",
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
        modifier = Modifier.testTag("sheet_direct_transform_document")
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header: title, document icon & close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (currentTarget == DocumentGeneratorTarget.QUIZ) Icons.Filled.Psychology else Icons.Filled.Layers,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (currentTarget == DocumentGeneratorTarget.QUIZ) "Créer un Quiz" else "Créer des Flashcards",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayTitle,
                            fontSize = 12.5.sp,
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
                            .testTag("btn_close_direct_transform")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer",
                            tint = primaryText
                        )
                    }
                }

                // Segmented toggle: Quiz / Flashcards
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, borderCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = { if (!isGenerating) currentTarget = DocumentGeneratorTarget.QUIZ },
                            shape = RoundedCornerShape(10.dp),
                            color = if (currentTarget == DocumentGeneratorTarget.QUIZ) SlateBluePrimary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("tab_direct_quiz")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Psychology,
                                    contentDescription = null,
                                    tint = if (currentTarget == DocumentGeneratorTarget.QUIZ) Color.White else primaryText,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Quiz",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (currentTarget == DocumentGeneratorTarget.QUIZ) Color.White else primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = { if (!isGenerating) currentTarget = DocumentGeneratorTarget.FLASHCARDS },
                            shape = RoundedCornerShape(10.dp),
                            color = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) BibliobfGreen else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("tab_direct_flashcards")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = null,
                                    tint = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) Color.White else primaryText,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Flashcards",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) Color.White else primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Number of questions / flashcards
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val unitLabel = if (currentTarget == DocumentGeneratorTarget.QUIZ) "questions" else "cartes"
                    Text(
                        text = "Nombre de $unitLabel",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        countPresets.forEach { presetVal ->
                            val selected = !isCustomCount && selectedCount == presetVal
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) accentColor.copy(alpha = 0.16f) else cardBg,
                                border = BorderStroke(1.dp, if (selected) accentColor else borderCol),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !isGenerating) {
                                        HapticHelper.performClick(context)
                                        isCustomCount = false
                                        selectedCount = presetVal
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "$presetVal",
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) accentColor else primaryText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCustomCount) accentColor.copy(alpha = 0.16f) else cardBg,
                            border = BorderStroke(1.dp, if (isCustomCount) accentColor else borderCol),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isGenerating) {
                                    HapticHelper.performClick(context)
                                    isCustomCount = true
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = if (isCustomCount && customCountInput.isNotBlank()) "$effectiveCount $unitLabel" else "Autre...",
                                    fontSize = 13.sp,
                                    fontWeight = if (isCustomCount) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCustomCount) accentColor else primaryText,
                                    maxLines = 1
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
                            placeholder = { Text("Nombre exact (3 à 50)") },
                            singleLine = true,
                            enabled = !isGenerating,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = borderCol
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        )
                    }
                }

                // User Directive input
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Précision (optionnelle)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryText
                    )
                    OutlinedTextField(
                        value = userDirective,
                        onValueChange = { userDirective = it },
                        placeholder = { Text("Ex : Théorèmes clés, exercices...") },
                        enabled = !isGenerating,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (userDirective.isNotBlank() && !isGenerating) {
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Real Progress Indicator Card
                AnimatedVisibility(visible = isGenerating) {
                    val percentInt = (animatedProgress * 100).toInt().coerceIn(0, 100)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = accentColor.copy(alpha = if (isDark) 0.14f else 0.08f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_transform_progress_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accentColor
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = statusText.ifBlank { "Préparation en cours..." },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryText,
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
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accentColor,
                                trackColor = borderCol.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                // Error banner
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BibliobfRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                            Text(
                                text = errorMessage!!,
                                fontSize = 12.5.sp,
                                color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Success banner
                if (!successMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BibliobfGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = BibliobfGreen, modifier = Modifier.size(18.dp))
                            Text(
                                text = successMessage!!,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
                            )
                        }
                    }
                }

                // Launch / Cancel Action Button Row
                if (isGenerating) {
                    OutlinedButton(
                        onClick = { cancelGeneration() },
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_cancel_direct_transform")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = BibliobfRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Annuler",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = BibliobfRed,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = { triggerGeneration() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_launch_document_direct_transform"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (currentTarget == DocumentGeneratorTarget.QUIZ) {
                                "Créer ($effectiveCount QCM)"
                            } else {
                                "Créer ($effectiveCount cartes)"
                            },
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
