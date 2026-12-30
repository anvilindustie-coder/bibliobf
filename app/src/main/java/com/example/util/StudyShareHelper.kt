package com.example.util

import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * Launches crisp, WhatsApp-ready share intents for quiz scores and league rankings.
 * Keep messages respectful, motivating, and grounded in Burkina Faso school goals.
 */
object StudyShareHelper {
    private const val PLAY_STORE_URL =
        "https://play.google.com/store/apps/details?id=com.mhdsissaogo.bibliobf.com"

    fun shareQuizScore(
        context: Context,
        quizTitle: String,
        scoreOn20Text: String,
        mentionText: String,
        correctCount: Int,
        totalQuestions: Int,
        gradeLevel: String
    ) {
        val safeTitle = quizTitle.removePrefix("Quiz : ").trim().ifBlank { "ce quiz" }
        val message = buildString {
            appendLine("J'ai obtenu $scoreOn20Text/20 (mention $mentionText, $correctCount/$totalQuestions) sur « $safeTitle ».")
            appendLine("Essaie de faire mieux sur BiblioBF :")
            append(PLAY_STORE_URL)
        }
        launchTextShare(context, message, "Partager mon score")
    }

    fun shareQuizPercentScore(
        context: Context,
        quizTitle: String,
        percent: Int,
        correctCount: Int,
        totalQuestions: Int,
        gradeLevel: String
    ) {
        val noteOn20 = (percent / 100.0) * 20.0
        val scoreText = String.format(java.util.Locale.FRANCE, "%.1f", noteOn20)
        val mention = when {
            noteOn20 >= 16.0 -> "Très Bien"
            noteOn20 >= 14.0 -> "Bien"
            noteOn20 >= 12.0 -> "Assez Bien"
            noteOn20 >= 10.0 -> "Passable"
            else -> "À renforcer"
        }
        shareQuizScore(
            context = context,
            quizTitle = quizTitle,
            scoreOn20Text = scoreText,
            mentionText = mention,
            correctCount = correctCount,
            totalQuestions = totalQuestions,
            gradeLevel = gradeLevel
        )
    }

    fun shareLeagueRank(
        context: Context,
        rank: Int,
        leagueName: String,
        scopeLabel: String,
        weeklyXp: Int
    ) {
        val message = buildString {
            if (rank > 0) {
                appendLine("Je suis #$rank ($scopeLabel) en $leagueName avec $weeklyXp XP cette semaine sur BiblioBF.")
            } else {
                appendLine("Je révise mes cours et examens en $leagueName sur BiblioBF ($weeklyXp XP).")
            }
            appendLine("Rejoins tes camarades pour réviser ensemble :")
            append(PLAY_STORE_URL)
        }
        launchTextShare(context, message, "Partager mon classement")
    }

    private fun launchTextShare(context: Context, text: String, chooserTitle: String) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Aucune application de partage disponible.", Toast.LENGTH_SHORT).show()
        }
    }
}
