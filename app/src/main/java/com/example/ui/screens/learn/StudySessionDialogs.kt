package com.example.ui.screens.learn

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.InteractiveQuizView
import com.example.util.DocumentStudyRegenerator
import com.example.util.HapticHelper
import com.example.util.StudyCoverageMode
import com.example.util.StudyPageCoverageStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Wraps [InteractiveQuizView] with shared page-rotating regeneration state,
 * coverage badge display, and immediate swap to the newly generated quiz.
 */
@Composable
fun DocumentQuizSessionContent(
    quiz: QuizEntity,
    questions: List<QuizQuestionEntity>,
    repository: BibliobfRepository,
    userId: String,
    onQuizUpdated: (QuizEntity, List<QuizQuestionEntity>) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isRegenerating by remember { mutableStateOf(false) }
    var regenProgress by remember { mutableFloatStateOf(0f) }
    var regenStatus by remember { mutableStateOf("") }
    var regenError by remember { mutableStateOf<String?>(null) }
    var regenJob by remember { mutableStateOf<Job?>(null) }
    var coverageVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            regenJob?.cancel()
        }
    }

    val sourceDocId = quiz.sourceId?.takeIf { it.isNotBlank() }
    val coverageSummary = remember(sourceDocId, userId, coverageVersion, quiz.id) {
        if (sourceDocId != null) {
            StudyPageCoverageStore.getCoverageSummary(
                context = context,
                userId = userId,
                sourceId = sourceDocId,
                mode = StudyCoverageMode.QUIZ
            )
        } else null
    }

    InteractiveQuizView(
        quiz = quiz,
        questions = questions,
        userId = userId,
        onQuizCompleted = { score, total ->
            coroutineScope.launch {
                repository.recordQuizAttempt(userId, quiz.id, score, total)
            }
        },
        onClose = {
            regenJob?.cancel()
            onClose()
        },
        onRegenerateNextPages = if (sourceDocId != null) {
            {
                if (!isRegenerating) {
                    isRegenerating = true
                    regenProgress = 0.06f
                    regenStatus = "Recherche d'autres pages..."
                    regenError = null
                    regenJob = coroutineScope.launch {
                        try {
                            val res = DocumentStudyRegenerator.regenerateQuizFromNextPages(
                                context = context,
                                repository = repository,
                                userId = userId,
                                sourceId = sourceDocId,
                                fallbackGrade = quiz.gradeLevel,
                                fallbackSubject = quiz.subject,
                                targetCount = questions.size.coerceIn(3, 50),
                                currentQuestions = questions,
                                onProgress = { p, s ->
                                    regenProgress = p.coerceIn(0f, 1f)
                                    regenStatus = s
                                }
                            )
                            isRegenerating = false
                            regenJob = null
                            res.onSuccess { generated ->
                                coverageVersion++
                                HapticHelper.performSuccess(context)
                                val toastMsg = when {
                                    generated.cycleReset && generated.pagesLabel.isNotBlank() ->
                                        "Nouveau cycle : ${generated.pagesLabel}"
                                    generated.pagesLabel.isNotBlank() ->
                                        "Nouvelles questions (${generated.pagesLabel})"
                                    else -> "Nouvelles questions prêtes !"
                                }
                                Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                                onQuizUpdated(generated.quiz, generated.questions)
                            }.onFailure { err ->
                                HapticHelper.performError(context)
                                regenError = err.message ?: "Impossible de régénérer le quiz."
                            }
                        } catch (e: CancellationException) {
                            isRegenerating = false
                            regenJob = null
                            throw e
                        }
                    }
                }
            }
        } else null,
        isRegenerating = isRegenerating,
        regenerateLabel = if (coverageSummary?.allPagesCovered == true) {
            "Nouveau cycle de questions"
        } else {
            "Nouvelles questions (autres pages)"
        },
        coverageInfo = coverageSummary?.formatBadgeText(),
        regenerateProgress = regenProgress,
        regenerateStatus = regenStatus,
        regenerateError = regenError
    )
}

/**
 * Wraps [FlashcardStudySessionView] with completion summary tracking,
 * coverage badge display, and page-rotating deck regeneration.
 */
@Composable
fun DocumentFlashcardSessionContent(
    deck: FlashcardDeckEntity,
    cards: List<FlashcardItemEntity>,
    repository: BibliobfRepository,
    userId: String,
    onDeckUpdated: (FlashcardDeckEntity, List<FlashcardItemEntity>) -> Unit,
    onClose: () -> Unit,
    backButtonLabel: String = "Fermer"
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var currentIndex by remember(deck.id) { mutableIntStateOf(0) }
    var isAnswerRevealed by remember(deck.id) { mutableStateOf(false) }
    var isDeckFinished by remember(deck.id) { mutableStateOf(false) }
    var masteredIds by remember(deck.id) { mutableStateOf<Set<String>>(emptySet()) }
    var reviewLaterIds by remember(deck.id) { mutableStateOf<Set<String>>(emptySet()) }

    var isRegenerating by remember { mutableStateOf(false) }
    var regenProgress by remember { mutableFloatStateOf(0f) }
    var regenStatus by remember { mutableStateOf("") }
    var regenError by remember { mutableStateOf<String?>(null) }
    var regenJob by remember { mutableStateOf<Job?>(null) }
    var coverageVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            regenJob?.cancel()
        }
    }

    val sourceDocId = deck.sourceId?.takeIf { it.isNotBlank() }
    val coverageSummary = remember(sourceDocId, userId, coverageVersion, isDeckFinished, deck.id) {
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
        deck = deck,
        cards = cards,
        currentIndex = currentIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0)),
        isAnswerRevealed = isAnswerRevealed,
        onToggleAnswer = {
            HapticHelper.performCardFlip(context)
            isAnswerRevealed = !isAnswerRevealed
        },
        onPrevCard = {
            if (currentIndex > 0) {
                HapticHelper.performClick(context)
                currentIndex--
                isAnswerRevealed = false
            }
        },
        onNextCard = {
            if (currentIndex + 1 < cards.size) {
                HapticHelper.performClick(context)
                currentIndex++
                isAnswerRevealed = false
            } else {
                isDeckFinished = true
                HapticHelper.performReward(context)
            }
        },
        onMarkMastery = { isMastered ->
            val card = cards.getOrNull(currentIndex)
            if (card != null) {
                if (isMastered) {
                    masteredIds = masteredIds + card.id
                    reviewLaterIds = reviewLaterIds - card.id
                    com.example.util.SpacedRepetitionStore.recordFlashcardHit(context, userId, card.question)
                } else {
                    reviewLaterIds = reviewLaterIds + card.id
                    masteredIds = masteredIds - card.id
                    com.example.util.SpacedRepetitionStore.recordFlashcardMiss(
                        context, userId, deck.title, deck.subject, card
                    )
                }
                coroutineScope.launch {
                    repository.updateFlashcardMastery(userId, deck.id, card.id, isMastered)
                }
            }
            if (currentIndex + 1 < cards.size) {
                if (isMastered) HapticHelper.performSuccess(context)
                else HapticHelper.performClick(context)
                currentIndex++
                isAnswerRevealed = false
            } else {
                isDeckFinished = true
                HapticHelper.performReward(context)
            }
        },
        onBackToCatalog = {
            regenJob?.cancel()
            onClose()
        },
        backButtonLabel = backButtonLabel,
        isDeckFinished = isDeckFinished,
        masteredCount = masteredIds.size,
        reviewLaterCount = reviewLaterIds.size,
        onRestartDeck = {
            HapticHelper.performClick(context)
            currentIndex = 0
            isAnswerRevealed = false
            isDeckFinished = false
            masteredIds = emptySet()
            reviewLaterIds = emptySet()
            regenError = null
        },
        onRegenerateNextPages = if (sourceDocId != null) {
            {
                if (!isRegenerating) {
                    isRegenerating = true
                    regenProgress = 0.06f
                    regenStatus = "Recherche d'autres pages..."
                    regenError = null
                    regenJob = coroutineScope.launch {
                        try {
                            val res = DocumentStudyRegenerator.regenerateFlashcardsFromNextPages(
                                context = context,
                                repository = repository,
                                userId = userId,
                                sourceId = sourceDocId,
                                fallbackGrade = deck.gradeLevel,
                                fallbackSubject = deck.subject,
                                targetCount = cards.size.coerceIn(3, 50),
                                currentCards = cards,
                                onProgress = { p, s ->
                                    regenProgress = p.coerceIn(0f, 1f)
                                    regenStatus = s
                                }
                            )
                            isRegenerating = false
                            regenJob = null
                            res.onSuccess { generated ->
                                coverageVersion++
                                HapticHelper.performSuccess(context)
                                val toastMsg = when {
                                    generated.cycleReset && generated.pagesLabel.isNotBlank() ->
                                        "Nouveau cycle : ${generated.pagesLabel}"
                                    generated.pagesLabel.isNotBlank() ->
                                        "Nouvelles cartes (${generated.pagesLabel})"
                                    else -> "Nouvelles cartes prêtes !"
                                }
                                Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
                                onDeckUpdated(generated.deck, generated.items)
                            }.onFailure { err ->
                                HapticHelper.performError(context)
                                regenError = err.message ?: "Impossible de régénérer les flashcards."
                            }
                        } catch (e: CancellationException) {
                            isRegenerating = false
                            regenJob = null
                            throw e
                        }
                    }
                }
            }
        } else null,
        isRegenerating = isRegenerating,
        regenerateLabel = if (coverageSummary?.allPagesCovered == true) {
            "Nouveau cycle de cartes"
        } else {
            "Nouvelles cartes (autres pages)"
        },
        coverageInfo = coverageSummary?.formatBadgeText(),
        regenerateProgress = regenProgress,
        regenerateStatus = regenStatus,
        regenerateError = regenError
    )
}
