package com.example.ui.screens.learn

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.AiServiceException
import com.example.data.model.DocumentEntity
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.AppErrorReporter
import com.example.util.DocumentContentExtractor
import com.example.util.DocumentTitleResolver
import com.example.util.HapticHelper
import kotlinx.coroutines.CancellationException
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
    onDeckCreated: (FlashcardDeckEntity) -> Unit = {}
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
    var statusText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }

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

    fun triggerGeneration() {
        if (isGenerating) return
        HapticHelper.performClick(context)
        isGenerating = true
        errorMessage = null
        statusText = "Préparation et extraction OCR..."

        coroutineScope.launch {
            val tutor = AiEducationalTutor(context)
            try {
                val hydratedDoc = repository.ensureDocumentHydrated(doc.id) ?: doc
                val extractedResult = DocumentContentExtractor.extractRealContent(
                    context = context,
                    doc = hydratedDoc,
                    preferredStartPage = preferredStartPage
                ) { progress ->
                    statusText = progress
                }

                val extracted = extractedResult.getOrElse { err ->
                    throw IllegalStateException(err.message ?: "Contenu du document inaccessible pour l'OCR.")
                }

                if (currentTarget == DocumentGeneratorTarget.QUIZ) {
                    statusText = "Génération des questions par l'IA..."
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
                        onProgress = { statusText = it }
                    )
                    repository.saveQuizWithQuestions(quiz, questions)
                    HapticHelper.performSuccess(context)
                    isGenerating = false
                    successMessage = "Quiz de ${questions.size} questions créé avec succès !"
                    onQuizCreated(quiz)
                    onQuizCreatedWithQuestions(quiz, questions)
                } else {
                    statusText = "Génération des flashcards par l'IA..."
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
                        onProgress = { statusText = it }
                    )
                    repository.saveDeckWithItems(deck, items)
                    HapticHelper.performSuccess(context)
                    isGenerating = false
                    successMessage = "Deck de ${items.size} flashcards créé avec succès !"
                    onDeckCreated(deck)
                }
            } catch (e: CancellationException) {
                isGenerating = false
                throw e
            } catch (e: AiServiceException) {
                isGenerating = false
                errorMessage = e.userFriendlyMessage.replace("**", "")
            } catch (e: Exception) {
                isGenerating = false
                val msg = e.message.orEmpty()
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
                errorMessage = tutor.formatAiErrorMessage(e, "fr").replace("**", "")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = sheetBg,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        modifier = Modifier.testTag("sheet_direct_transform_document")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: title and document icon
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
                        text = "Transformer en ${if (currentTarget == DocumentGeneratorTarget.QUIZ) "Quiz" else "Flashcards"}",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        color = primaryText
                    )
                    Text(
                        text = displayTitle,
                        fontSize = 12.5.sp,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                Row(modifier = Modifier.padding(4.dp)) {
                    Surface(
                        onClick = { if (!isGenerating) currentTarget = DocumentGeneratorTarget.QUIZ },
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentTarget == DocumentGeneratorTarget.QUIZ) SlateBluePrimary else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = null,
                                tint = if (currentTarget == DocumentGeneratorTarget.QUIZ) Color.White else primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Quiz",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (currentTarget == DocumentGeneratorTarget.QUIZ) Color.White else primaryText
                            )
                        }
                    }

                    Surface(
                        onClick = { if (!isGenerating) currentTarget = DocumentGeneratorTarget.FLASHCARDS },
                        shape = RoundedCornerShape(10.dp),
                        color = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) BibliobfGreen else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = null,
                                tint = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) Color.White else primaryText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Flashcards",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (currentTarget == DocumentGeneratorTarget.FLASHCARDS) Color.White else primaryText
                            )
                        }
                    }
                }
            }

            // Number of questions / flashcards
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val unitLabel = if (currentTarget == DocumentGeneratorTarget.QUIZ) "questions" else "cartes"
                Text(
                    text = "Nombre de $unitLabel :",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = secondaryText
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    countPresets.forEach { presetVal ->
                        val selected = !isCustomCount && selectedCount == presetVal
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) accentColor.copy(alpha = 0.16f) else cardBg,
                            border = BorderStroke(1.dp, if (selected) accentColor else borderCol),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isGenerating) {
                                    HapticHelper.performClick(context)
                                    isCustomCount = false
                                    selectedCount = presetVal
                                }
                        ) {
                            Text(
                                text = "$presetVal",
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) accentColor else primaryText,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Autre
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCustomCount) accentColor.copy(alpha = 0.16f) else cardBg,
                        border = BorderStroke(1.dp, if (isCustomCount) accentColor else borderCol),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isGenerating) {
                                HapticHelper.performClick(context)
                                isCustomCount = true
                            }
                    ) {
                        Text(
                            text = if (isCustomCount && customCountInput.isNotBlank()) "$effectiveCount $unitLabel" else "Autre...",
                            fontSize = 12.5.sp,
                            fontWeight = if (isCustomCount) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCustomCount) accentColor else primaryText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = borderCol
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                    )
                }
            }

            // User Directive input
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Consigne pour l'IA (optionnelle) :",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = secondaryText
                )
                OutlinedTextField(
                    value = userDirective,
                    onValueChange = { userDirective = it },
                    placeholder = { Text("Ex : Insister sur les théorèmes, questions de calcul...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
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
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Status & Progress Indicator
            if (isGenerating) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentColor.copy(alpha = if (isDark) 0.16f else 0.10f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = accentColor
                        )
                        Text(
                            text = statusText.ifBlank { "Traitement par l'IA..." },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText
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
                            color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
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
                        Icon(Icons.Filled.Check, contentDescription = null, tint = BibliobfGreen, modifier = Modifier.size(18.dp))
                        Text(
                            text = successMessage!!,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
                        )
                    }
                }
            }

            // Launch Action Button
            Button(
                onClick = { triggerGeneration() },
                enabled = !isGenerating,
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
                    text = if (currentTarget == DocumentGeneratorTarget.QUIZ) "Générer le Quiz ($effectiveCount QCM)" else "Générer les Flashcards ($effectiveCount cartes)",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
