package com.example.util

import android.content.Context
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Private, device-local spaced-repetition scheduler (J+1 -> J+3 -> J+7 -> maîtrisé)
 * for missed quiz questions and "À revoir" flashcards.
 * Zero Room schema migrations required; strictly keyed per userId.
 */
object SpacedRepetitionStore {
    private const val PREFS_NAME = "bibliobf_srs_v1"
    private const val KEY_QUIZ_PREFIX = "srs_quiz_"
    private const val KEY_CARD_PREFIX = "srs_card_"
    private const val MAX_ITEMS_PER_USER = 120

    private val INTERVAL_DAYS = longArrayOf(1L, 3L, 7L)

    data class QuizReviewEntry(
        val key: String,
        val subject: String,
        val quizTitle: String,
        val questionText: String,
        val optionA: String,
        val optionB: String,
        val optionC: String,
        val optionD: String,
        val correctOptionIndex: Int,
        val explanation: String,
        val stage: Int, // 0 = J+1, 1 = J+3, 2 = J+7
        val nextReviewAt: Long,
        val missCount: Int
    )

    data class FlashcardReviewEntry(
        val key: String,
        val subject: String,
        val deckTitle: String,
        val question: String,
        val answer: String,
        val stage: Int,
        val nextReviewAt: Long,
        val missCount: Int
    )

    private fun normalizeKey(text: String): String {
        return text.trim().lowercase().replace(Regex("\\s+"), " ").take(140)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------
    // QUIZ ERRORS
    // ---------------------------------------------------------------------

    @Synchronized
    fun recordQuizMiss(
        context: Context,
        userId: String,
        quizTitle: String,
        subject: String,
        question: QuizQuestionEntity,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (userId.isBlank() || question.questionText.isBlank()) return
        val key = normalizeKey(question.questionText)
        val entries = loadQuizEntries(context, userId).toMutableList()
        val idx = entries.indexOfFirst { it.key == key }
        val nextAt = nowMillis + TimeUnit.DAYS.toMillis(INTERVAL_DAYS[0])
        val updated = QuizReviewEntry(
            key = key,
            subject = subject.ifBlank { "Général" },
            quizTitle = quizTitle.ifBlank { "Quiz" },
            questionText = question.questionText,
            optionA = question.optionA,
            optionB = question.optionB,
            optionC = question.optionC,
            optionD = question.optionD,
            correctOptionIndex = question.correctOptionIndex.coerceIn(0, 3),
            explanation = question.explanation,
            stage = 0,
            nextReviewAt = nextAt,
            missCount = if (idx >= 0) entries[idx].missCount + 1 else 1
        )
        if (idx >= 0) {
            entries[idx] = updated
        } else {
            entries.add(0, updated)
        }
        saveQuizEntries(context, userId, entries.take(MAX_ITEMS_PER_USER))
    }

    @Synchronized
    fun recordQuizHit(
        context: Context,
        userId: String,
        questionText: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (userId.isBlank() || questionText.isBlank()) return
        val key = normalizeKey(questionText)
        val entries = loadQuizEntries(context, userId).toMutableList()
        val idx = entries.indexOfFirst { it.key == key }
        if (idx < 0) return
        val current = entries[idx]
        val nextStage = current.stage + 1
        if (nextStage >= INTERVAL_DAYS.size) {
            entries.removeAt(idx) // Graduated after J+1 -> J+3 -> J+7
        } else {
            entries[idx] = current.copy(
                stage = nextStage,
                nextReviewAt = nowMillis + TimeUnit.DAYS.toMillis(INTERVAL_DAYS[nextStage])
            )
        }
        saveQuizEntries(context, userId, entries)
    }

    fun loadQuizEntries(context: Context, userId: String): List<QuizReviewEntry> {
        if (userId.isBlank()) return emptyList()
        val raw = prefs(context).getString(KEY_QUIZ_PREFIX + userId, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        QuizReviewEntry(
                            key = o.optString("k"),
                            subject = o.optString("s", "Général"),
                            quizTitle = o.optString("t", "Quiz"),
                            questionText = o.optString("q"),
                            optionA = o.optString("a"),
                            optionB = o.optString("b"),
                            optionC = o.optString("c"),
                            optionD = o.optString("d"),
                            correctOptionIndex = o.optInt("ci", 0).coerceIn(0, 3),
                            explanation = o.optString("ex"),
                            stage = o.optInt("st", 0).coerceIn(0, 2),
                            nextReviewAt = o.optLong("nr", 0L),
                            missCount = o.optInt("mc", 1)
                        )
                    )
                }
            }.filter { it.questionText.isNotBlank() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveQuizEntries(context: Context, userId: String, entries: List<QuizReviewEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("k", e.key)
                    put("s", e.subject)
                    put("t", e.quizTitle)
                    put("q", e.questionText)
                    put("a", e.optionA)
                    put("b", e.optionB)
                    put("c", e.optionC)
                    put("d", e.optionD)
                    put("ci", e.correctOptionIndex)
                    put("ex", e.explanation)
                    put("st", e.stage)
                    put("nr", e.nextReviewAt)
                    put("mc", e.missCount)
                }
            )
        }
        prefs(context).edit().putString(KEY_QUIZ_PREFIX + userId, arr.toString()).apply()
    }

    fun getDueQuizEntries(
        context: Context,
        userId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<QuizReviewEntry> = loadQuizEntries(context, userId).filter { it.nextReviewAt <= nowMillis }

    fun buildQuizReviewSession(
        context: Context,
        userId: String,
        gradeLevel: String,
        includeUpcoming: Boolean = true,
        maxQuestions: Int = 12
    ): Pair<QuizEntity, List<QuizQuestionEntity>>? {
        val now = System.currentTimeMillis()
        val all = loadQuizEntries(context, userId)
        val due = all.filter { it.nextReviewAt <= now }.sortedBy { it.nextReviewAt }
        val chosen = when {
            due.isNotEmpty() -> due.take(maxQuestions)
            includeUpcoming && all.isNotEmpty() -> all.sortedBy { it.nextReviewAt }.take(maxQuestions)
            else -> return null
        }
        val mainSubject = chosen.groupingBy { it.subject }.eachCount().maxByOrNull { it.value }?.key ?: "Révision"
        val quizId = "srs_quiz_${UUID.randomUUID()}"
        val quiz = QuizEntity(
            id = quizId,
            sourceId = null,
            title = "Révision de mes erreurs",
            gradeLevel = gradeLevel,
            subject = mainSubject,
            totalQuestions = chosen.size
        )
        val questions = chosen.map { e ->
            QuizQuestionEntity(
                id = "srs_q_${UUID.randomUUID()}",
                quizId = quizId,
                questionText = e.questionText,
                optionA = e.optionA,
                optionB = e.optionB,
                optionC = e.optionC,
                optionD = e.optionD,
                correctOptionIndex = e.correctOptionIndex,
                explanation = e.explanation
            )
        }
        return quiz to questions
    }

    // ---------------------------------------------------------------------
    // FLASHCARD ERRORS
    // ---------------------------------------------------------------------

    @Synchronized
    fun recordFlashcardMiss(
        context: Context,
        userId: String,
        deckTitle: String,
        subject: String,
        card: FlashcardItemEntity,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (userId.isBlank() || card.question.isBlank()) return
        val key = normalizeKey(card.question)
        val entries = loadFlashcardEntries(context, userId).toMutableList()
        val idx = entries.indexOfFirst { it.key == key }
        val nextAt = nowMillis + TimeUnit.DAYS.toMillis(INTERVAL_DAYS[0])
        val updated = FlashcardReviewEntry(
            key = key,
            subject = subject.ifBlank { "Général" },
            deckTitle = deckTitle.ifBlank { "Flashcards" },
            question = card.question,
            answer = card.answer,
            stage = 0,
            nextReviewAt = nextAt,
            missCount = if (idx >= 0) entries[idx].missCount + 1 else 1
        )
        if (idx >= 0) {
            entries[idx] = updated
        } else {
            entries.add(0, updated)
        }
        saveFlashcardEntries(context, userId, entries.take(MAX_ITEMS_PER_USER))
    }

    @Synchronized
    fun recordFlashcardHit(
        context: Context,
        userId: String,
        questionText: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (userId.isBlank() || questionText.isBlank()) return
        val key = normalizeKey(questionText)
        val entries = loadFlashcardEntries(context, userId).toMutableList()
        val idx = entries.indexOfFirst { it.key == key }
        if (idx < 0) return
        val current = entries[idx]
        val nextStage = current.stage + 1
        if (nextStage >= INTERVAL_DAYS.size) {
            entries.removeAt(idx)
        } else {
            entries[idx] = current.copy(
                stage = nextStage,
                nextReviewAt = nowMillis + TimeUnit.DAYS.toMillis(INTERVAL_DAYS[nextStage])
            )
        }
        saveFlashcardEntries(context, userId, entries)
    }

    fun loadFlashcardEntries(context: Context, userId: String): List<FlashcardReviewEntry> {
        if (userId.isBlank()) return emptyList()
        val raw = prefs(context).getString(KEY_CARD_PREFIX + userId, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        FlashcardReviewEntry(
                            key = o.optString("k"),
                            subject = o.optString("s", "Général"),
                            deckTitle = o.optString("t", "Flashcards"),
                            question = o.optString("q"),
                            answer = o.optString("a"),
                            stage = o.optInt("st", 0).coerceIn(0, 2),
                            nextReviewAt = o.optLong("nr", 0L),
                            missCount = o.optInt("mc", 1)
                        )
                    )
                }
            }.filter { it.question.isNotBlank() && it.answer.isNotBlank() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveFlashcardEntries(context: Context, userId: String, entries: List<FlashcardReviewEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("k", e.key)
                    put("s", e.subject)
                    put("t", e.deckTitle)
                    put("q", e.question)
                    put("a", e.answer)
                    put("st", e.stage)
                    put("nr", e.nextReviewAt)
                    put("mc", e.missCount)
                }
            )
        }
        prefs(context).edit().putString(KEY_CARD_PREFIX + userId, arr.toString()).apply()
    }

    fun getDueFlashcardEntries(
        context: Context,
        userId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<FlashcardReviewEntry> = loadFlashcardEntries(context, userId).filter { it.nextReviewAt <= nowMillis }

    fun buildFlashcardReviewSession(
        context: Context,
        userId: String,
        gradeLevel: String,
        includeUpcoming: Boolean = true,
        maxCards: Int = 15
    ): Pair<FlashcardDeckEntity, List<FlashcardItemEntity>>? {
        val now = System.currentTimeMillis()
        val all = loadFlashcardEntries(context, userId)
        val due = all.filter { it.nextReviewAt <= now }.sortedBy { it.nextReviewAt }
        val chosen = when {
            due.isNotEmpty() -> due.take(maxCards)
            includeUpcoming && all.isNotEmpty() -> all.sortedBy { it.nextReviewAt }.take(maxCards)
            else -> return null
        }
        val mainSubject = chosen.groupingBy { it.subject }.eachCount().maxByOrNull { it.value }?.key ?: "Révision"
        val deckId = "srs_deck_${UUID.randomUUID()}"
        val deck = FlashcardDeckEntity(
            id = deckId,
            sourceId = null,
            title = "Cartes à revoir",
            gradeLevel = gradeLevel,
            subject = mainSubject,
            cardCount = chosen.size
        )
        val items = chosen.map { e ->
            FlashcardItemEntity(
                id = "srs_c_${UUID.randomUUID()}",
                deckId = deckId,
                question = e.question,
                answer = e.answer,
                isMastered = false
            )
        }
        return deck to items
    }

    fun getTotalDueCount(context: Context, userId: String): Int {
        val now = System.currentTimeMillis()
        return getDueQuizEntries(context, userId, now).size +
            getDueFlashcardEntries(context, userId, now).size
    }

    fun nextStageLabel(stage: Int): String = when (stage) {
        0 -> "J+1"
        1 -> "J+3"
        else -> "J+7"
    }
}
