package com.example.util

import com.example.data.model.DocumentEntity
import org.json.JSONArray
import java.net.URLDecoder
import java.text.Normalizer

/**
 * Resolves generic or unhelpful document titles (such as "Fiche d'exercices", "Cours", "Document")
 * into clear, informative educational titles using actual document headings, topics, filenames,
 * subject, grade level, and year.
 */
object DocumentTitleResolver {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val EXT_SUFFIX_REGEX = Regex("""\.(pdf|jpe?g|png|webp)$""", RegexOption.IGNORE_CASE)
    private val PAREN_GRADE_REGEX = Regex("""\((?:6e|5e|4e|3e|2nde|1[eè]re|tle|terminale|bep\s*\d*|cap\s*\d*|bac\s*pro\s*\d*|bts\s*\d*|[^)]{1,18})\)""", RegexOption.IGNORE_CASE)
    private val DOC_ID_REGEX = Regex("""^(?:doc|scan|file|img|pdf)[_-]?\d+(?:[_-][a-z0-9]+)*$""", RegexOption.IGNORE_CASE)
    private val UUID_LIKE_REGEX = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""", RegexOption.IGNORE_CASE)

    private val GENERIC_EXACT_TITLES = setOf(
        "fiche",
        "fiche d'exercice",
        "fiche d'exercices",
        "fiche d exercice",
        "fiche d exercices",
        "fiche de cours",
        "fiche de revision",
        "fiche de revisions",
        "fiche de td",
        "fiche de tp",
        "fiche pedagogique",
        "fiche pratique",
        "serie d'exercice",
        "serie d'exercices",
        "serie d exercice",
        "serie d exercices",
        "travaux diriges",
        "travaux pratiques",
        "exercice",
        "exercices",
        "exercice d'application",
        "exercices d'application",
        "cours",
        "cours complet",
        "resume de cours",
        "resume",
        "synthese",
        "lecon",
        "chapitre",
        "sujet",
        "sujet d'examen",
        "sujet de devoir",
        "devoir",
        "devoir surveille",
        "devoir de maison",
        "composition",
        "evaluation",
        "interrogation",
        "epreuve",
        "examen",
        "examen blanc",
        "corrige",
        "corrige type",
        "correction",
        "document",
        "document utile",
        "document scanne",
        "nouveau document",
        "sans titre",
        "untitled",
        "td",
        "tp"
    )

    private val GENERIC_PREFIX_REGEX = Regex(
        """^(?:fiche(?:\s+d['’]?\s*exercices?|\s+de\s+(?:cours|revisions?|td|tp))?|serie\s+d['’]?\s*exercices?|travaux\s+(?:diriges|pratiques)|exercices?|cours(?:\s+complet)?|resume(?:\s+de\s+cours)?|sujet|devoir(?:\s+surveille)?|composition|epreuve|corrige(?:\s+type)?|document(?:\s+utile|\s+scanne)?|sans\s+titre|td|tp)(?:\s*(?:n[°o]?|#)?\s*\d+)?$"""
    )

    private val BOILERPLATE_LINE_MARKERS = listOf(
        "burkina faso",
        "unite - progres",
        "unité - progrès",
        "ministere",
        "ministère",
        "bibliobf",
        "document partag",
        "analyse ocr",
        "sujet ajout",
        "fiche ajout",
        "duree :",
        "durée :",
        "coefficient",
        "coeff :",
        "annee scolaire",
        "année scolaire"
    )

    private val TOPIC_CATALOG: List<Pair<String, String>> = listOf(
        "theoreme de thales" to "Théorème de Thalès",
        "thales" to "Théorème de Thalès",
        "theoreme de pythagore" to "Théorème de Pythagore",
        "pythagore" to "Théorème de Pythagore",
        "trigonometrie" to "Trigonométrie",
        "probabilite" to "Probabilités",
        "statistique" to "Statistiques",
        "inequation" to "Équations et Inéquations",
        "equation" to "Équations",
        "polynome" to "Polynômes",
        "fonction derivee" to "Fonctions Dérivées",
        "derivee" to "Dérivation et Fonctions",
        "logarithme" to "Logarithmes",
        "exponentielle" to "Fonctions Exponentielles",
        "integrale" to "Calcul Intégral",
        "suite numerique" to "Suites Numériques",
        "nombre complexe" to "Nombres Complexes",
        "geometrie dans l'espace" to "Géométrie dans l'Espace",
        "geometrie" to "Géométrie",
        "vecteur" to "Calcul Vectoriel",
        "arithmetique" to "Arithmétique",
        "electricite" to "Électricité",
        "circuit electrique" to "Circuits Électriques",
        "optique" to "Optique",
        "lentille" to "Optique et Lentilles",
        "mecanique" to "Mécanique",
        "cinematique" to "Cinématique",
        "dynamique" to "Dynamique",
        "solution aqueuse" to "Solutions Aqueuses",
        "acide" to "Acides et Bases",
        "oxydoreduction" to "Oxydoréduction",
        "chimie organique" to "Chimie Organique",
        "cinetique chimique" to "Cinétique Chimique",
        "photosynthese" to "Photosynthèse",
        "genetique" to "Génétique",
        "immunologie" to "Immunologie",
        "reproduction" to "Reproduction",
        "cellule" to "Biologie Cellulaire",
        "nerveux" to "Système Nerveux",
        "dissertation" to "Méthodologie de la Dissertation",
        "commentaire compose" to "Commentaire Composé",
        "contraction de texte" to "Contraction de Texte",
        "grammaire" to "Grammaire et Orthographe",
        "conjugaison" to "Conjugaison",
        "decolonisation" to "Décolonisation",
        "guerre froide" to "Guerre Froide",
        "guerre mondiale" to "Guerres Mondiales",
        "demographie" to "Démographie",
        "climat" to "Climatologie",
        "conscience" to "Conscience et Inconscient",
        "liberte" to "La Liberté",
        "algorithme" to "Algorithmique",
        "grafcet" to "GRAFCET et Automatismes",
        "triphase" to "Systèmes Triphasés",
        "transformateur" to "Transformateurs",
        "comptabilite" to "Comptabilité Générale"
    )

    private fun normalizeAscii(value: String): String {
        return Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .replace("’", "'")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun cleanSubjectForTitle(rawSubject: String): String {
        val trimmed = rawSubject.trim()
        if (trimmed.isBlank()) return ""
        val withoutCode = trimmed
            .replace(Regex("""\s*\((?:MTHS|PC|SVT|FR|HG|ANG|EC|EPS|Sciences de la Vie et de la Terre)\)\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return when {
            trimmed.startsWith("SVT", ignoreCase = true) -> "SVT"
            withoutCode.equals("Document utile", ignoreCase = true) -> ""
            else -> withoutCode.ifBlank { trimmed }
        }
    }

    fun isGenericTitle(rawTitle: String?): Boolean {
        val cleaned = rawTitle.orEmpty()
            .replace(EXT_SUFFIX_REGEX, "")
            .trim()
        if (cleaned.length < 4) return true
        if (DOC_ID_REGEX.matches(cleaned) || UUID_LIKE_REGEX.matches(cleaned)) return true

        val withoutGrade = cleaned
            .replace(PAREN_GRADE_REGEX, "")
            .replace(Regex("""(?:[-•:…]|\.{2,})+\s*$"""), "")
            .trim()
        val norm = normalizeAscii(withoutGrade)
        if (norm.isBlank() || norm.length < 4) return true
        if (norm in GENERIC_EXACT_TITLES) return true
        if (GENERIC_PREFIX_REGEX.matches(norm)) return true

        // Catch truncated/partial variants like "fiche d'exer" or "fiche de cou"
        if (Regex("""^fiche\s+d['’]?\s*(?:exer\w*|cou\w*|rev\w*)?$""").matches(norm)) return true
        return false
    }

    fun resolveDisplayTitle(doc: DocumentEntity): String {
        return resolveDisplayTitle(
            rawTitle = doc.title,
            subject = doc.subject,
            gradeLevel = doc.gradeLevel,
            docType = doc.docType,
            description = doc.description,
            contentKeywords = doc.contentKeywords,
            pdfSamplePagesJson = doc.pdfSamplePagesJson,
            pdfUrl = doc.pdfUrl,
            year = doc.year
        )
    }

    fun resolveDisplayTitle(
        rawTitle: String?,
        subject: String = "",
        gradeLevel: String = "",
        docType: String = "",
        description: String = "",
        contentKeywords: String = "",
        pdfSamplePagesJson: String = "",
        pdfUrl: String? = null,
        year: Int = 0
    ): String {
        val cleanedRaw = rawTitle.orEmpty()
            .replace(EXT_SUFFIX_REGEX, "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (!isGenericTitle(cleanedRaw)) {
            return cleanedRaw
        }

        val cleanSubject = cleanSubjectForTitle(subject)
        val cleanType = normalizeDocTypeLabel(docType, cleanedRaw)
        val compactGrade = gradeLevel.trim()
            .takeIf { it.isNotBlank() && !it.equals("Tous", ignoreCase = true) }
            ?.let { GradeMatcher.formatCompactGradeBadge(it) }
            .orEmpty()

        // 1. Try authentic internal heading/title from sample pages JSON
        val sampleHeading = extractHeadingFromSamplePages(pdfSamplePagesJson, description)
        if (!sampleHeading.isNullOrBlank() && !isGenericTitle(sampleHeading)) {
            return formatResolvedCandidate(
                candidate = sampleHeading,
                cleanType = cleanType,
                cleanSubject = cleanSubject,
                compactGrade = compactGrade
            )
        }

        // 2. Try clean readable filename from pdfUrl (e.g. "Cours_Theoreme_Thales_3e.pdf")
        val urlHeading = extractHeadingFromUrl(pdfUrl)
        if (!urlHeading.isNullOrBlank() && !isGenericTitle(urlHeading)) {
            return formatResolvedCandidate(
                candidate = urlHeading,
                cleanType = cleanType,
                cleanSubject = cleanSubject,
                compactGrade = compactGrade
            )
        }

        // 3. Extract topic or chapter from description / contentKeywords
        val topic = extractTopicFromMetadata(description, contentKeywords)

        val base = buildString {
            if (cleanSubject.isNotBlank()) {
                append(cleanType)
                append(" de ")
                append(cleanSubject)
            } else {
                append(cleanType)
            }
            if (!topic.isNullOrBlank() && !contains(topic, ignoreCase = true)) {
                append(" — ")
                append(topic)
            }
        }.trim()

        val withGrade = if (compactGrade.isNotBlank() && !base.contains(compactGrade, ignoreCase = true)) {
            "$base ($compactGrade)"
        } else {
            base
        }

        val needsYear = year in 2015..2035 &&
            (cleanType.contains("Sujet", ignoreCase = true) ||
                cleanType.contains("Devoir", ignoreCase = true) ||
                cleanType.contains("Examen", ignoreCase = true) ||
                cleanType.contains("Corrigé", ignoreCase = true)) &&
            !withGrade.contains(year.toString())

        return if (needsYear) "$withGrade • $year" else withGrade
    }

    private fun normalizeDocTypeLabel(docType: String, rawTitle: String): String {
        val typeNorm = normalizeAscii(docType)
        val rawNorm = normalizeAscii(rawTitle)
        return when {
            rawNorm.contains("td") || typeNorm.contains("travaux diriges") -> "TD"
            rawNorm.contains("tp") || typeNorm.contains("travaux pratiques") -> "TP"
            typeNorm.contains("exercice") || rawNorm.contains("exercice") || rawNorm.contains("exer") -> "Exercices"
            typeNorm.contains("cours") || rawNorm.contains("cours") || rawNorm.contains("lecon") -> "Cours"
            typeNorm.contains("corrige") || rawNorm.contains("corrige") -> "Corrigé"
            typeNorm.contains("devoir") || rawNorm.contains("devoir") -> "Devoir"
            typeNorm.contains("composition") || rawNorm.contains("composition") -> "Composition"
            typeNorm.contains("examen") || rawNorm.contains("examen") -> "Examen"
            typeNorm.contains("fiche") || rawNorm.contains("fiche") -> "Fiche"
            typeNorm.contains("resume") || typeNorm.contains("synthese") || rawNorm.contains("resume") -> "Résumé"
            typeNorm.contains("sujet") || rawNorm.contains("sujet") -> "Sujet"
            docType.isNotBlank() -> docType.trim()
            else -> "Document"
        }
    }

    private fun formatResolvedCandidate(
        candidate: String,
        cleanType: String,
        cleanSubject: String,
        compactGrade: String
    ): String {
        var result = candidate.trim().take(85)
        if (cleanSubject.isNotBlank() &&
            !result.contains(cleanSubject, ignoreCase = true) &&
            result.length < 48
        ) {
            result = "$cleanSubject — $result"
        } else if (cleanType.isNotBlank() &&
            !result.contains(cleanType, ignoreCase = true) &&
            !result.contains("Cours", ignoreCase = true) &&
            !result.contains("Exercice", ignoreCase = true) &&
            !result.contains("Devoir", ignoreCase = true) &&
            !result.contains("Sujet", ignoreCase = true) &&
            result.length < 42
        ) {
            result = "$cleanType : $result"
        }
        if (compactGrade.isNotBlank() &&
            !result.contains(compactGrade, ignoreCase = true) &&
            result.length < 68
        ) {
            result = "$result ($compactGrade)"
        }
        return result.trim()
    }

    private fun extractHeadingFromSamplePages(sampleJson: String, description: String): String? {
        val trimmed = sampleJson.trim()
        if (!trimmed.startsWith("[")) return null
        return try {
            val arr = JSONArray(trimmed)
            val descTrim = description.trim()
            for (i in 0 until minOf(arr.length(), 3)) {
                val obj = arr.optJSONObject(i) ?: continue
                val pageTitle = obj.optString("title", "").trim()
                if (pageTitle.length in 6..80 && !isGenericTitle(pageTitle) && !isBoilerplateLine(pageTitle)) {
                    return pageTitle
                }
                val textBody = obj.optString("textBody", "").trim()
                if (textBody.isNotBlank() && textBody != descTrim) {
                    val candidate = textBody.lines()
                        .map { it.trim().trim('•', '-', '*', ':') }
                        .firstOrNull { line ->
                            line.length in 8..72 &&
                                !isGenericTitle(line) &&
                                !isBoilerplateLine(line) &&
                                line.any { it.isLetter() } &&
                                !line.startsWith("http", ignoreCase = true)
                        }
                    if (candidate != null) return candidate
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractHeadingFromUrl(pdfUrl: String?): String? {
        val raw = pdfUrl?.trim().orEmpty()
        if (!raw.startsWith("http", ignoreCase = true)) return null
        return try {
            val pathPart = raw.substringBefore('?').substringAfterLast('/')
            val decoded = URLDecoder.decode(pathPart, "UTF-8")
                .replace(EXT_SUFFIX_REGEX, "")
                .replace('_', ' ')
                .replace('-', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (decoded.length !in 6..80) return null
            if (UUID_LIKE_REGEX.matches(decoded) || DOC_ID_REGEX.matches(decoded)) return null
            // Reject purely numeric timestamps or opaque storage tokens
            val letterRatio = decoded.count { it.isLetter() }.toFloat() / decoded.length.toFloat()
            if (letterRatio < 0.55f) return null
            if (isGenericTitle(decoded) || isBoilerplateLine(decoded)) return null
            decoded.split(" ").joinToString(" ") { tok ->
                if (tok.length <= 4 && tok.all { it.isUpperCase() }) tok
                else tok.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTopicFromMetadata(description: String, contentKeywords: String): String? {
        val explicitRegex = Regex("""(?i)(?:chapitre|th[eè]me|le[cç]on|titre|notion)\s*[:\-]\s*([^\n.;|]{5,55})""")
        explicitRegex.find(description)?.groupValues?.getOrNull(1)?.trim()?.let { candidate ->
            if (!isGenericTitle(candidate) && !isBoilerplateLine(candidate)) {
                return candidate.replaceFirstChar { it.uppercase() }
            }
        }

        val combinedNorm = normalizeAscii("$description\n$contentKeywords")
        for ((needle, label) in TOPIC_CATALOG) {
            if (combinedNorm.contains(needle)) {
                return label
            }
        }
        return null
    }

    private fun isBoilerplateLine(line: String): Boolean {
        val norm = normalizeAscii(line)
        return BOILERPLATE_LINE_MARKERS.any { norm.contains(it) }
    }
}
