package com.example.data.ai

import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy

data class ClassificationResult(
    val title: String,
    val subject: String,
    val gradeLevel: String,
    val docType: String,
    val category: String,
    val year: Int,
    val sessionTour: String,
    val durationOrCoeff: String,
    val isUncertain: Boolean,
    val confidenceScore: Float,
    val keywords: String
)

class AiDocClassifier {

    fun analyzeDocument(
        fileName: String,
        contentSample: String = ""
    ): ClassificationResult {
        val rawName = fileName.replace(".pdf", "", ignoreCase = true)
            .replace("_", " ")
            .replace("-", " ")
            .replace(".", " ")

        val combinedText = "$rawName $contentSample".lowercase()

        // 1. Year Detection (2015 to 2026)
        val yearRegex = """(20[1-2][0-9])""".toRegex()
        val yearMatch = yearRegex.find(combinedText)?.value?.toIntOrNull() ?: 2025

        // 2. Session / Tour / Period Detection
        var sessionTour = "Session Normale"
        when {
            combinedText.contains("1er tour") || combinedText.contains("premier tour") || combinedText.contains("1 tour") || combinedText.contains("tour 1") -> sessionTour = "1er Tour"
            combinedText.contains("2e tour") || combinedText.contains("2nd tour") || combinedText.contains("second tour") || combinedText.contains("2eme tour") || combinedText.contains("tour 2") -> sessionTour = "2nd Tour"
            combinedText.contains("trimestre 1") || combinedText.contains("trim 1") || combinedText.contains("t1") -> sessionTour = "Trimestre 1"
            combinedText.contains("trimestre 2") || combinedText.contains("trim 2") || combinedText.contains("t2") -> sessionTour = "Trimestre 2"
            combinedText.contains("trimestre 3") || combinedText.contains("trim 3") || combinedText.contains("t3") -> sessionTour = "Trimestre 3"
            combinedText.contains("remplacement") || combinedText.contains("session de remplacement") -> sessionTour = "Session de Remplacement"
            combinedText.contains("blanc") -> sessionTour = "Examen Blanc"
        }

        // 3. Grade Level & Series Detection
        var grade = "3e"
        var gradeConfidence = 0.5f

        when {
            combinedText.contains("tle d") || combinedText.contains("terminale d") -> {
                grade = "Terminale D"
                gradeConfidence = 0.98f
            }
            combinedText.contains("tle c") || combinedText.contains("terminale c") -> {
                grade = "Terminale C"
                gradeConfidence = 0.98f
            }
            combinedText.contains("tle a") || combinedText.contains("terminale a") || combinedText.contains("tle a4") -> {
                grade = "Terminale A"
                gradeConfidence = 0.98f
            }
            combinedText.contains("terminale") || combinedText.contains("tle") || combinedText.contains("bac") -> {
                grade = "Terminale"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere d") || combinedText.contains("1ère d") || combinedText.contains("premiere d") || combinedText.contains("première d") -> {
                grade = "1ère D"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere c") || combinedText.contains("1ère c") || combinedText.contains("premiere c") || combinedText.contains("première c") -> {
                grade = "1ère C"
                gradeConfidence = 0.95f
            }
            combinedText.contains("1ere a") || combinedText.contains("1ère a") || combinedText.contains("premiere a") || combinedText.contains("première a") -> {
                grade = "1ère A"
                gradeConfidence = 0.95f
            }
            combinedText.contains("premiere") || combinedText.contains("première") || combinedText.contains("1ere") || combinedText.contains("1ère") -> {
                grade = "1ère"
                gradeConfidence = 0.9f
            }
            combinedText.contains("2nde c") || combinedText.contains("seconde c") -> {
                grade = "2nde C"
                gradeConfidence = 0.95f
            }
            combinedText.contains("2nde a") || combinedText.contains("seconde a") -> {
                grade = "2nde A"
                gradeConfidence = 0.95f
            }
            combinedText.contains("seconde") || combinedText.contains("2nde") || combinedText.contains("2nd") -> {
                grade = "2nde"
                gradeConfidence = 0.9f
            }
            combinedText.contains("troisieme") || combinedText.contains("troisième") || combinedText.contains(" 3e") || combinedText.startsWith("3e") || combinedText.contains("bepc") -> {
                grade = "3e"
                gradeConfidence = 0.98f
            }
            combinedText.contains("quatrieme") || combinedText.contains("quatrième") || combinedText.contains(" 4e") || combinedText.startsWith("4e") -> {
                grade = "4e"
                gradeConfidence = 0.9f
            }
            combinedText.contains("cinquieme") || combinedText.contains("cinquième") || combinedText.contains(" 5e") || combinedText.startsWith("5e") -> {
                grade = "5e"
                gradeConfidence = 0.9f
            }
            combinedText.contains("sixieme") || combinedText.contains("sixième") || combinedText.contains(" 6e") || combinedText.startsWith("6e") -> {
                grade = "6e"
                gradeConfidence = 0.9f
            }
            combinedText.contains("cep") || combinedText.contains("cm2") -> {
                grade = "CM2 / CEP"
                gradeConfidence = 0.95f
            }
            combinedText.contains("cap") -> {
                grade = "CAP"
                gradeConfidence = 0.9f
            }
            combinedText.contains("bep") -> {
                grade = "BEP"
                gradeConfidence = 0.9f
            }
            combinedText.contains("bts") || combinedText.contains("licence") || combinedText.contains("universite") || combinedText.contains("université") -> {
                grade = "Université"
                gradeConfidence = 0.9f
            }
        }

        // 4. Subject Detection
        var subject = "Mathématiques"
        var subjectConfidence = 0.5f

        when {
            combinedText.contains("math") || combinedText.contains("algebre") || combinedText.contains("algébre") || combinedText.contains("géométrie") || combinedText.contains("geometrie") || combinedText.contains("equation") || combinedText.contains("équation") || combinedText.contains("fraction") || combinedText.contains("polynome") || combinedText.contains("thales") || combinedText.contains("thalès") || combinedText.contains("pythagore") || combinedText.contains("probabilite") || combinedText.contains("intégrale") || combinedText.contains("derivee") -> {
                subject = "Mathématiques"
                subjectConfidence = 0.98f
            }
            combinedText.contains("physique") || combinedText.contains("chimie") || combinedText.contains("pc") || combinedText.contains("electricite") || combinedText.contains("électricité") || combinedText.contains("loi ohm") || combinedText.contains("mouvement") || combinedText.contains("cinematique") || combinedText.contains("optique") || combinedText.contains("mecanique") || combinedText.contains("mécanique") || combinedText.contains("solution aqueuse") -> {
                subject = "Physique-Chimie (PC)"
                subjectConfidence = 0.98f
            }
            combinedText.contains("svt") || combinedText.contains("biologie") || combinedText.contains("geologie") || combinedText.contains("géologie") || combinedText.contains("reproduction") || combinedText.contains("cellule") || combinedText.contains("genetique") || combinedText.contains("génétique") || combinedText.contains("immunologie") || combinedText.contains("tectonique") || combinedText.contains("photosynthese") -> {
                subject = "SVT (Sciences de la Vie et de la Terre)"
                subjectConfidence = 0.98f
            }
            combinedText.contains("francais") || combinedText.contains("français") || combinedText.contains("grammaire") || combinedText.contains("redaction") || combinedText.contains("rédaction") || combinedText.contains("dictee") || combinedText.contains("dictée") || combinedText.contains("litterature") || combinedText.contains("littérature") || combinedText.contains("texte suivi de questions") || combinedText.contains("commentaire compose") || combinedText.contains("dissertation litteraire") -> {
                subject = "Français"
                subjectConfidence = 0.98f
            }
            combinedText.contains("histoire") || combinedText.contains("geographie") || combinedText.contains("géographie") || combinedText.contains(" hg") || combinedText.contains("decolonisation") || combinedText.contains("burkina faso") || combinedText.contains("premiere guerre") || combinedText.contains("seconde guerre") -> {
                subject = "Histoire-Géographie"
                subjectConfidence = 0.98f
            }
            combinedText.contains("philo") || combinedText.contains("philosophie") || combinedText.contains("descartes") || combinedText.contains("kant") || combinedText.contains("conscience") || combinedText.contains("liberte") || combinedText.contains("autrui") || combinedText.contains("verite") -> {
                subject = "Philosophie"
                subjectConfidence = 0.98f
            }
            combinedText.contains("anglais") || combinedText.contains("english") || combinedText.contains("vocabulary") || combinedText.contains("reading comprehension") || combinedText.contains("grammar test") -> {
                subject = "Anglais"
                subjectConfidence = 0.98f
            }
            combinedText.contains("allemand") || combinedText.contains("deutsch") -> {
                subject = "Allemand"
                subjectConfidence = 0.95f
            }
            combinedText.contains("economie") || combinedText.contains("économie") || combinedText.contains("ses") || combinedText.contains("comptabilite") || combinedText.contains("gestion") -> {
                subject = "Économie & SES"
                subjectConfidence = 0.95f
            }
            combinedText.contains("informatique") || combinedText.contains("info") || combinedText.contains("algorithme") || combinedText.contains("bureautique") || combinedText.contains("tic") -> {
                subject = "Informatique"
                subjectConfidence = 0.95f
            }
            combinedText.contains("eps") || combinedText.contains("sport") || combinedText.contains("education physique") -> {
                subject = "EPS"
                subjectConfidence = 0.9f
            }
        }

        // 5. Document Type Detection
        var docType = "Sujet d'examen"
        when {
            combinedText.contains("corrige") || combinedText.contains("corrigé") || combinedText.contains("solution") || combinedText.contains("bareme") || combinedText.contains("barème") || combinedText.contains("corrigé-type") -> docType = "Corrigé"
            combinedText.contains("cours") || combinedText.contains("leçon") || combinedText.contains("lecon") || combinedText.contains("chapitre") || combinedText.contains("manuel") -> docType = "Cours"
            combinedText.contains("exercice") || combinedText.contains("exos") || combinedText.contains("travaux pratiques") || combinedText.contains("tp") || combinedText.contains("td") -> docType = "Exercices"
            combinedText.contains("devoir") || combinedText.contains("composition") || combinedText.contains("evaluation") || combinedText.contains("évaluation") || combinedText.contains("interrogation") -> docType = "Devoir"
            combinedText.contains("blanc") -> docType = "Examen Blanc"
            combinedText.contains("fiche") || combinedText.contains("synthese") || combinedText.contains("synthèse") || combinedText.contains("formulaire") -> docType = "Fiche"
        }

        // 6. Category
        var category = "Général"
        when {
            combinedText.contains("bepc") -> category = "BEPC"
            combinedText.contains("bac") -> {
                category = when {
                    combinedText.contains("bac d") || grade.contains("D") -> "BAC D"
                    combinedText.contains("bac c") || grade.contains("C") -> "BAC C"
                    combinedText.contains("bac a") || grade.contains("A") -> "BAC A"
                    combinedText.contains("pro") || combinedText.contains("technique") -> "BAC Technique"
                    else -> "BAC Général"
                }
            }
            combinedText.contains("cep") -> category = "CEP"
            combinedText.contains("composition") || combinedText.contains("devoir") -> category = "Évaluation Trimestrielle"
            combinedText.contains("concours") -> category = "Concours Directs"
            combinedText.contains("bep") -> category = "BEP"
            combinedText.contains("cap") -> category = "CAP"
            combinedText.contains("bts") -> category = "BTS"
            docType == "Cours" || docType == "Fiche" -> category = "Cours & Résumés"
        }

        // 7. Duration and Coeff estimation
        val durationOrCoeff = when {
            grade.contains("Terminale") && subject == "Mathématiques" -> "Durée: 4h00 • Coeff: 5"
            grade.contains("Terminale") && subject == "Physique-Chimie (PC)" -> "Durée: 3h00 • Coeff: 4"
            grade.contains("Terminale") && subject == "SVT (Sciences de la Vie et de la Terre)" -> "Durée: 3h00 • Coeff: 4"
            grade.contains("Terminale") && subject == "Philosophie" -> "Durée: 4h00 • Coeff: 3"
            grade == "3e" && subject == "Mathématiques" -> "Durée: 2h00 • Coeff: 3"
            grade == "3e" && subject == "Physique-Chimie (PC)" -> "Durée: 1h30 • Coeff: 2"
            grade == "3e" && subject == "SVT (Sciences de la Vie et de la Terre)" -> "Durée: 1h30 • Coeff: 2"
            grade == "3e" && subject == "Français" -> "Durée: 2h00 • Coeff: 3"
            grade == "3e" && subject == "Histoire-Géographie" -> "Durée: 1h30 • Coeff: 2"
            grade == "3e" && subject == "Anglais" -> "Durée: 1h30 • Coeff: 2"
            else -> "Durée: 2h00 • Coeff: 3"
        }

        // 8. Clean Human-Readable Title Generation
        val tokens = rawName.split(" ").filter { it.isNotBlank() }
        val capitalizedTokens = tokens.map { tok ->
            val lower = tok.lowercase()
            when {
                lower in listOf("bepc", "bac", "cep", "cap", "bep", "bts", "pc", "svt", "eps", "td", "tp") -> lower.uppercase()
                lower in listOf("de", "du", "des", "la", "le", "les", "et", "en", "d'", "l'") -> lower
                else -> tok.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

        var candidateTitle = capitalizedTokens.joinToString(" ")
        if (candidateTitle.length < 6 || candidateTitle.equals("Document", ignoreCase = true)) {
            candidateTitle = "$category $yearMatch • $subject ($docType $sessionTour)"
        }

        val isUncertain = (gradeConfidence < 0.75f || subjectConfidence < 0.75f)

        return ClassificationResult(
            title = candidateTitle,
            subject = subject,
            gradeLevel = grade,
            docType = docType,
            category = category,
            year = yearMatch,
            sessionTour = sessionTour,
            durationOrCoeff = durationOrCoeff,
            isUncertain = isUncertain,
            confidenceScore = (gradeConfidence + subjectConfidence) / 2f,
            keywords = "$candidateTitle $subject $grade $docType $category $yearMatch $sessionTour"
        )
    }
}
