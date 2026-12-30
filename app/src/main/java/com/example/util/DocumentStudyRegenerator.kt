package com.example.util

import android.content.Context
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.AiServiceException
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.data.repository.BibliobfRepository
import kotlinx.coroutines.CancellationException

data class RegeneratedQuizResult(
    val quiz: QuizEntity,
    val questions: List<QuizQuestionEntity>,
    val pagesLabel: String,
    val cycleReset: Boolean,
    val totalPages: Int,
    val coveredCount: Int
)

data class RegeneratedFlashcardsResult(
    val deck: FlashcardDeckEntity,
    val items: List<FlashcardItemEntity>,
    val pagesLabel: String,
    val cycleReset: Boolean,
    val totalPages: Int,
    val coveredCount: Int
)

/**
 * Shared coordinator for regenerating a Quiz or Flashcard deck from strictly unvisited pages
 * of the same source document, while persisting coverage and avoiding repeated prompts.
 */
object DocumentStudyRegenerator {

    suspend fun regenerateQuizFromNextPages(
        context: Context,
        repository: BibliobfRepository,
        userId: String,
        sourceId: String,
        fallbackGrade: String,
        fallbackSubject: String,
        targetCount: Int,
        currentQuestions: List<QuizQuestionEntity>,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<RegeneratedQuizResult> {
        val tutor = AiEducationalTutor(context)
        return try {
            val doc = repository.ensureDocumentHydrated(sourceId)
                ?: repository.getDocumentByIdDirect(sourceId)
                ?: return Result.failure(
                    IllegalStateException("Document source introuvable sur cet appareil.")
                )

            val displayTitle = DocumentTitleResolver.resolveDisplayTitle(doc)
            val previouslyUsedPages = StudyPageCoverageStore.getUsedPagesOneBased(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.QUIZ
            )
            val storedPrompts = StudyPageCoverageStore.getSeenPrompts(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.QUIZ
            )
            val mergedExcluded = buildList {
                addAll(storedPrompts)
                addAll(currentQuestions.map { it.questionText })
            }.distinct()

            onProgress(0.06f, "Recherche d'autres pages...")
            val extractedResult = DocumentContentExtractor.extractRealContent(
                context = context,
                doc = doc,
                targetItemCount = targetCount.coerceIn(3, 50),
                excludedPagesOneBased = previouslyUsedPages,
                onProgress = { p, status ->
                    onProgress(p.coerceIn(0.06f, 0.44f), status)
                }
            )
            val extracted = extractedResult.getOrElse { err ->
                return Result.failure(
                    IllegalStateException(
                        tutor.sanitizeUserFacingError(
                            err.message ?: "Contenu du document inaccessible.",
                            "fr"
                        )
                    )
                )
            }

            val pagesLabel = StudyPageCoverageStore.formatPagesLabel(
                pagesOneBased = extracted.pagesUsedOneBased,
                totalPages = extracted.totalPages
            )
            val pageHint = when {
                extracted.cycleReset && pagesLabel.isNotBlank() ->
                    "$pagesLabel (nouveau cycle : privilégie des questions inédites et des notions non abordées)"
                else -> pagesLabel
            }

            onProgress(0.45f, if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des nouvelles questions...")
            val (quiz, questions) = tutor.generateQuiz(
                sourceId = doc.id,
                sourceType = extracted.sourceKind,
                title = displayTitle,
                contentOrSummary = extracted.textContent,
                grade = doc.gradeLevel.ifBlank { fallbackGrade.ifBlank { "Tous niveaux" } },
                subject = doc.subject.ifBlank { fallbackSubject.ifBlank { "Général" } },
                pageBitmaps = extracted.pageBitmaps,
                questionCount = targetCount.coerceIn(3, 50),
                segments = extracted.segments,
                excludedItems = mergedExcluded,
                coveredPagesHint = pageHint,
                onPercentProgress = { p, label ->
                    onProgress(p.coerceIn(0.45f, 0.98f), label)
                }
            )

            repository.saveQuizWithQuestions(quiz, questions)
            StudyPageCoverageStore.recordCoverage(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.QUIZ,
                pagesUsedOneBased = extracted.pagesUsedOneBased,
                totalPages = extracted.totalPages,
                newPrompts = questions.map { it.questionText },
                cycleReset = extracted.cycleReset
            )
            val summary = StudyPageCoverageStore.getCoverageSummary(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.QUIZ,
                fallbackTotalPages = extracted.totalPages
            )
            onProgress(1f, "Quiz prêt !")
            Result.success(
                RegeneratedQuizResult(
                    quiz = quiz,
                    questions = questions,
                    pagesLabel = pagesLabel,
                    cycleReset = extracted.cycleReset,
                    totalPages = summary.totalPages,
                    coveredCount = summary.coveredCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiServiceException) {
            Result.failure(
                IllegalStateException(
                    tutor.sanitizeUserFacingError(e.userFriendlyMessage.replace("**", ""), "fr")
                )
            )
        } catch (e: Exception) {
            AppErrorReporter.reportNonFatal(
                context = context,
                category = "AI",
                title = "Erreur régénération quiz (autres pages)",
                details = e.message.orEmpty(),
                docId = sourceId,
                screen = "DocumentStudyRegenerator",
                throwable = e
            )
            Result.failure(
                IllegalStateException(
                    tutor.sanitizeUserFacingError(
                        tutor.formatAiErrorMessage(e, "fr").replace("**", ""),
                        "fr"
                    )
                )
            )
        }
    }

    suspend fun regenerateFlashcardsFromNextPages(
        context: Context,
        repository: BibliobfRepository,
        userId: String,
        sourceId: String,
        fallbackGrade: String,
        fallbackSubject: String,
        targetCount: Int,
        currentCards: List<FlashcardItemEntity>,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<RegeneratedFlashcardsResult> {
        val tutor = AiEducationalTutor(context)
        return try {
            val doc = repository.ensureDocumentHydrated(sourceId)
                ?: repository.getDocumentByIdDirect(sourceId)
                ?: return Result.failure(
                    IllegalStateException("Document source introuvable sur cet appareil.")
                )

            val displayTitle = DocumentTitleResolver.resolveDisplayTitle(doc)
            val previouslyUsedPages = StudyPageCoverageStore.getUsedPagesOneBased(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.FLASHCARDS
            )
            val storedPrompts = StudyPageCoverageStore.getSeenPrompts(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.FLASHCARDS
            )
            val mergedExcluded = buildList {
                addAll(storedPrompts)
                addAll(currentCards.map { it.question })
            }.distinct()

            onProgress(0.06f, "Recherche d'autres pages...")
            val extractedResult = DocumentContentExtractor.extractRealContent(
                context = context,
                doc = doc,
                targetItemCount = targetCount.coerceIn(3, 50),
                excludedPagesOneBased = previouslyUsedPages,
                onProgress = { p, status ->
                    onProgress(p.coerceIn(0.06f, 0.44f), status)
                }
            )
            val extracted = extractedResult.getOrElse { err ->
                return Result.failure(
                    IllegalStateException(
                        tutor.sanitizeUserFacingError(
                            err.message ?: "Contenu du document inaccessible.",
                            "fr"
                        )
                    )
                )
            }

            val pagesLabel = StudyPageCoverageStore.formatPagesLabel(
                pagesOneBased = extracted.pagesUsedOneBased,
                totalPages = extracted.totalPages
            )
            val pageHint = when {
                extracted.cycleReset && pagesLabel.isNotBlank() ->
                    "$pagesLabel (nouveau cycle : privilégie des notions et cartes inédites)"
                else -> pagesLabel
            }

            onProgress(0.45f, if (pagesLabel.isNotBlank()) "Création ($pagesLabel)..." else "Création des nouvelles cartes...")
            val (deck, items) = tutor.generateFlashcards(
                sourceId = doc.id,
                title = displayTitle,
                contentOrSummary = extracted.textContent,
                grade = doc.gradeLevel.ifBlank { fallbackGrade.ifBlank { "Tous niveaux" } },
                subject = doc.subject.ifBlank { fallbackSubject.ifBlank { "Général" } },
                pageBitmaps = extracted.pageBitmaps,
                cardCount = targetCount.coerceIn(3, 50),
                segments = extracted.segments,
                excludedItems = mergedExcluded,
                coveredPagesHint = pageHint,
                onPercentProgress = { p, label ->
                    onProgress(p.coerceIn(0.45f, 0.98f), label)
                }
            )

            repository.saveDeckWithItems(deck, items)
            StudyPageCoverageStore.recordCoverage(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.FLASHCARDS,
                pagesUsedOneBased = extracted.pagesUsedOneBased,
                totalPages = extracted.totalPages,
                newPrompts = items.map { it.question },
                cycleReset = extracted.cycleReset
            )
            val summary = StudyPageCoverageStore.getCoverageSummary(
                context = context,
                userId = userId,
                sourceId = doc.id,
                mode = StudyCoverageMode.FLASHCARDS,
                fallbackTotalPages = extracted.totalPages
            )
            onProgress(1f, "Flashcards prêtes !")
            Result.success(
                RegeneratedFlashcardsResult(
                    deck = deck,
                    items = items,
                    pagesLabel = pagesLabel,
                    cycleReset = extracted.cycleReset,
                    totalPages = summary.totalPages,
                    coveredCount = summary.coveredCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiServiceException) {
            Result.failure(
                IllegalStateException(
                    tutor.sanitizeUserFacingError(e.userFriendlyMessage.replace("**", ""), "fr")
                )
            )
        } catch (e: Exception) {
            AppErrorReporter.reportNonFatal(
                context = context,
                category = "AI",
                title = "Erreur régénération flashcards (autres pages)",
                details = e.message.orEmpty(),
                docId = sourceId,
                screen = "DocumentStudyRegenerator",
                throwable = e
            )
            Result.failure(
                IllegalStateException(
                    tutor.sanitizeUserFacingError(
                        tutor.formatAiErrorMessage(e, "fr").replace("**", ""),
                        "fr"
                    )
                )
            )
        }
    }
}
