package com.example.data.ai

import com.example.util.OcrScannerHelper

data class ClassificationResult(
    val title: String,
    val subject: String,
    val gradeLevel: String,
    val gradeLevels: List<String> = emptyList(),
    val docType: String,
    val category: String,
    val year: Int,
    val sessionTour: String,
    val durationOrCoeff: String,
    val isUncertain: Boolean,
    val confidenceScore: Float,
    val keywords: String,
    val schoolName: String = ""
)

class AiDocClassifier {

    fun analyzeDocument(
        fileName: String,
        contentSample: String = "",
        userGrade: String? = null
    ): ClassificationResult {
        val rawName = fileName.replace(".pdf", "", ignoreCase = true)
            .replace(".jpg", "", ignoreCase = true)
            .replace(".jpeg", "", ignoreCase = true)
            .replace(".png", "", ignoreCase = true)
            .replace("_", " ")
            .replace("-", " ")
            .replace(".", " ")

        val rawCombined = if (contentSample.isBlank()) rawName else "$rawName\n$contentSample"
        val normalizedCombined = OcrScannerHelper.normalizeAsciiLower(rawCombined)
        val headerSample = OcrScannerHelper.normalizeAsciiLower(
            rawName + "\n" + contentSample.lines().take(15).joinToString("\n")
        )

        fun hasWord(pattern: String, text: String = normalizedCombined): Boolean =
            Regex("""\b(?:$pattern)\b""").containsMatchIn(text)

        // 1. Year Detection (2015 to 2039, fallback to current calendar year from phone)
        val currentPhoneYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val yearRegex = """\b(20[1-3][0-9])\b""".toRegex()
        val yearMatch = yearRegex.find(normalizedCombined)?.value?.toIntOrNull() ?: currentPhoneYear

        // 2. Session / Tour / Period Detection
        var sessionTour = "Session Normale"
        when {
            hasWord("1er\\s+tour|premier\\s+tour|tour\\s+1") -> sessionTour = "1er Tour"
            hasWord("2e\\s+tour|2nd\\s+tour|second\\s+tour|2eme\\s+tour|tour\\s+2") -> sessionTour = "2nd Tour"
            hasWord("trimestre\\s+1|trim\\s+1|1er\\s+trimestre|t1") -> sessionTour = "Trimestre 1"
            hasWord("trimestre\\s+2|trim\\s+2|2eme\\s+trimestre|t2") -> sessionTour = "Trimestre 2"
            hasWord("trimestre\\s+3|trim\\s+3|3eme\\s+trimestre|t3") -> sessionTour = "Trimestre 3"
            hasWord("remplacement|session\\s+de\\s+remplacement") -> sessionTour = "Session de Remplacement"
            hasWord("examen\\s+blanc|bepc\\s+blanc|bac\\s+blanc|blanc") -> sessionTour = "Examen Blanc"
        }

        // 3. Accurate Multi-Class & Multi-Series Detection (word boundaries — no "est le" -> "Terminale" bugs!)
        val detectedGrades = OcrScannerHelper.extractGradesFromText(
            rawText = rawCombined,
            fallbackBaseGrade = userGrade
        )
        val grade: String
        val gradeConfidence: Float
        if (detectedGrades.isNotEmpty()) {
            grade = detectedGrades.joinToString(" • ")
            gradeConfidence = 0.96f
        } else {
            grade = userGrade?.takeIf { it.isNotBlank() } ?: ""
            gradeConfidence = if (grade.isNotBlank()) 0.65f else 0.0f
        }

        // 4. School / Établissement extraction
        val detectedSchool = OcrScannerHelper.extractSchoolFromText(rawCombined)

        // 5. Accurate Subject Detection (header/filename priority + strict word boundaries)
        var subject = OcrScannerHelper.detectSubjectInNormalizedText(headerSample)
        if (subject.isBlank()) {
            subject = OcrScannerHelper.detectSubjectInNormalizedText(normalizedCombined)
        }
        val subjectConfidence = if (subject.isNotBlank()) 0.96f else 0.4f
        if (subject.isBlank()) {
            subject = "Document utile"
        }

        // 6. Document Type Detection (strict boundaries: no "http" -> "tp" or "std" -> "td")
        var docType = "Sujet"
        when {
            hasWord("corriges?|solutions?|baremes?|corriges?-types?", headerSample) || hasWord("corriges?-types?") -> docType = "Corrigé"
            hasWord("cours|lecons?|chapitres?|manuels?|resume\\s+de\\s+cours", headerSample) -> docType = "Cours"
            hasWord("exercices?|exos|travaux\\s+pratiques|travaux\\s+diriges|tp|td|fiche\\s+d'exercices", headerSample) ||
                hasWord("travaux\\s+diriges|fiche\\s+d'exercices|serie\\s+d'exercices") -> docType = "Exercices"
            hasWord("devoirs?|compositions?|evaluations?|interrogations?", headerSample) ||
                hasWord("devoir\\s+surveille|devoir\\s+de|composition") -> docType = "Devoir"
            hasWord("examen\\s+blanc|bepc\\s+blanc|bac\\s+blanc") -> docType = "Examen Blanc"
            hasWord("fiches?|syntheses?|formulaires?", headerSample) -> docType = "Fiche"
            subject == "Document utile" -> docType = "Document utile"
        }

        // 7. Category Detection (strict boundaries: no "bepc" -> "bep" or "capable" -> "cap")
        var category = if (subject == "Document utile") "Utile" else "Général"
        when {
            hasWord("bepc") || detectedGrades.any { it == "3e" } -> category = "BEPC"
            detectedGrades.any { Regex("""F[1-4]|G[1-2]|Technique""").containsMatchIn(it) } ||
                hasWord("technologique") -> category = "BAC Technologique"
            detectedGrades.any { it.startsWith("Bac Pro") } || hasWord("bac\\s*pro|professionnel") -> category = "BAC Professionnel"
            detectedGrades.any { it.startsWith("BEP") } || hasWord("bep") -> category = "BEP"
            detectedGrades.any { it.startsWith("CAP") } || hasWord("cap") -> category = "CAP"
            detectedGrades.any { it.startsWith("BTS") } || hasWord("bts") -> category = "BTS"
            detectedGrades.any { it.startsWith("Terminale") } || hasWord("bac|baccalaureat") -> category = "BAC Général"
            hasWord("composition|devoir") -> category = "Composition"
            hasWord("concours") -> category = "Concours Directs"
            hasWord("utiles?") -> category = "Utile"
        }

        // 8. Duration and Coeff estimation
        val durationOrCoeff = when {
            grade.contains("Terminale") && (subject.contains("Math") || subject.contains("Électro") || subject.contains("Mécanique") || subject.contains("Génie")) -> "Durée: 4h00 • Coeff: 5"
            grade.contains("Terminale") && (subject.contains("PC") || subject.contains("SVT") || subject.contains("Compta")) -> "Durée: 3h00 • Coeff: 4"
            grade.contains("Terminale") && subject.contains("Philo") -> "Durée: 4h00 • Coeff: 3"
            grade == "3e" && subject.contains("Math") -> "Durée: 2h00 • Coeff: 3"
            grade == "3e" && (subject.contains("PC") || subject.contains("SVT") || subject.contains("Histoire")) -> "Durée: 1h30 • Coeff: 2"
            grade == "3e" && subject.contains("Français") -> "Durée: 2h00 • Coeff: 3"
            else -> "Durée: 2h00 • Coeff: 3"
        }

        // 9. Clean Title Generation
        val tokens = rawName.split(" ").filter { it.isNotBlank() }
        val capitalizedTokens = tokens.map { tok ->
            val lower = tok.lowercase()
            when {
                lower in listOf("bepc", "bac", "cep", "cap", "bep", "bts", "pc", "svt", "eps", "td", "tp", "f1", "f2", "f3", "f4", "g1", "g2", "c", "d", "a") -> lower.uppercase()
                lower in listOf("de", "du", "des", "la", "le", "les", "et", "en", "d'", "l'") -> lower
                else -> tok.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

        var candidateTitle = capitalizedTokens.joinToString(" ")
        if (candidateTitle.length < 5 || candidateTitle.equals("Document", ignoreCase = true)) {
            candidateTitle = when {
                subject.isNotBlank() && grade.isNotBlank() && subject != "Document utile" -> "$subject • $grade ($yearMatch)"
                subject.isNotBlank() && subject != "Document utile" -> "$subject ($yearMatch)"
                rawName.isNotBlank() -> rawName
                else -> "Document utile ($yearMatch)"
            }
        }

        val isUncertain = (gradeConfidence < 0.75f || subjectConfidence < 0.75f)

        return ClassificationResult(
            title = candidateTitle,
            subject = subject,
            gradeLevel = grade,
            gradeLevels = detectedGrades,
            docType = docType,
            category = category,
            year = yearMatch,
            sessionTour = sessionTour,
            durationOrCoeff = durationOrCoeff,
            isUncertain = isUncertain,
            confidenceScore = (gradeConfidence + subjectConfidence) / 2f,
            keywords = "$candidateTitle $subject $grade $docType $category $yearMatch $sessionTour $detectedSchool".trim(),
            schoolName = detectedSchool
        )
    }
}

