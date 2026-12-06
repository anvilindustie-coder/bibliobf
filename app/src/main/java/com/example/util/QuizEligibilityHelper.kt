package com.example.util

import com.example.data.model.DocumentEntity
import org.json.JSONArray
import java.text.Normalizer

/**
 * Determines which educational documents can be transformed into comprehension quizzes
 * (strictly lesson/study materials such as Cours, Fiches, Livres — NEVER Sujets, Devoirs,
 * Examens, Exercices, Corrigés, or Romans) and extracts clean body prose without metadata.
 */
object QuizEligibilityHelper {

    private val excludedKeywords = listOf(
        "sujet",
        "devoir",
        "examen",
        "corrige",
        "exercice",
        "composition",
        "concours",
        "annale",
        "epreuve",
        "roman",
        "document utile",
        "travaux diriges",
        "travaux pratiques"
    )

    private val excludedShortTokens = setOf("td", "tp", "qcm", "bepc", "bac", "cep", "bep", "cap", "bts")

    private val allowedDocTypes = listOf(
        "cours",
        "fiche",
        "livre",
        "manuel",
        "resume",
        "synthese",
        "lecon",
        "chapitre",
        "guide",
        "support"
    )

    fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }

    fun isDocumentEligibleForQuiz(doc: DocumentEntity?): Boolean {
        if (doc == null) return false
        return isEligibleMetadata(docType = doc.docType, title = doc.title)
    }

    fun isEligibleMetadata(docType: String, title: String): Boolean {
        val typeNorm = normalize(docType)
        val titleNorm = normalize(title)
        if (typeNorm.isBlank()) return false

        // 1. Block any exam/assignment/exercise/correction/novel docType
        if (excludedKeywords.any { typeNorm.contains(it) }) return false
        val typeTokens = typeNorm.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        if (typeTokens.any { it in excludedShortTokens }) return false

        // 2. Require docType to belong to actual study/lesson content
        val hasAllowedType = allowedDocTypes.any { typeNorm.contains(it) }
        if (!hasAllowedType) return false

        // 3. Even if mislabeled, block titles clearly denoting a test/subject/homework/exercise sheet
        val titleTokens = titleNorm.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        if (excludedKeywords.any { titleNorm.contains(it) }) return false
        if (titleTokens.any { it == "td" || it == "tp" }) return false

        return true
    }

    /**
     * Extracts only genuine lesson body prose from [pdfSamplePagesJson], ignoring
     * wrapper metadata, image file paths, and auto-generated fallback summaries.
     */
    fun extractCleanSampleBodyText(pdfSamplePagesJson: String, description: String = ""): String {
        val raw = pdfSamplePagesJson.trim()
        if (raw.isBlank()) return ""
        val descNorm = description.trim()

        if (raw.startsWith("[")) {
            return try {
                val arr = JSONArray(raw)
                val extracted = StringBuilder()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj != null) {
                        val pageParts = mutableListOf<String>()
                        val title = obj.optString("title", "").trim()
                        val header = obj.optString("sectionHeader", "").trim()
                        val textBody = obj.optString("textBody", "").trim()
                        val isAutoPlaceholder = descNorm.isNotBlank() && textBody == descNorm
                        if (title.isNotBlank() && title != descNorm) pageParts.add(title)
                        if (header.isNotBlank() && header != descNorm) pageParts.add(header)
                        if (textBody.isNotBlank() && !isAutoPlaceholder) pageParts.add(textBody)

                        val exercises = obj.optJSONArray("exercises")
                        if (exercises != null) {
                            for (eIdx in 0 until exercises.length()) {
                                val ex = exercises.optJSONObject(eIdx) ?: continue
                                val instr = ex.optString("instructions", "").trim()
                                val sol = ex.optString("solutionPreview", "").trim()
                                if (instr.isNotBlank()) pageParts.add(instr)
                                val questions = ex.optJSONArray("questions")
                                if (questions != null) {
                                    for (qIdx in 0 until questions.length()) {
                                        val q = questions.optString(qIdx, "").trim()
                                        if (q.isNotBlank()) pageParts.add(q)
                                    }
                                }
                                if (sol.isNotBlank()) pageParts.add(sol)
                            }
                        }

                        val combinedPage = pageParts.joinToString("\n").trim()
                        if (combinedPage.length >= 60 && combinedPage != descNorm) {
                            extracted.append(combinedPage).append("\n\n")
                        }
                    } else {
                        val str = arr.optString(i, "").trim()
                        val looksLikeFileOrUrl = str.startsWith("http", ignoreCase = true) ||
                            str.startsWith("/") ||
                            str.endsWith(".jpg", ignoreCase = true) ||
                            str.endsWith(".jpeg", ignoreCase = true) ||
                            str.endsWith(".png", ignoreCase = true) ||
                            str.endsWith(".webp", ignoreCase = true)
                        if (str.length >= 60 && !looksLikeFileOrUrl) {
                            extracted.append(str).append("\n\n")
                        }
                    }
                }
                extracted.toString().trim()
            } catch (_: Exception) {
                ""
            }
        }

        if (raw.startsWith("{") || raw.contains("/scanned_documents/") || raw.startsWith("http", ignoreCase = true)) {
            return ""
        }

        return if (raw != descNorm && raw.length >= 80) raw else ""
    }
}
