package com.example.util

import com.example.data.model.DocumentEntity
import java.text.Normalizer
import kotlin.math.abs

/**
 * Unified intelligent document search engine for BiblioBF (SearchScreen, LibraryScreen,
 * Repository & AI Assistant recommendations).
 *
 * Handles:
 * - Accent, punctuation, ligature, and case normalization
 * - Natural French filler/stopword stripping ("je cherche les anal de pc" -> ["anal", "pc"])
 * - Rich Francophone & Burkina Faso academic abbreviations/synonyms
 * - Simple plural/stem matching
 * - Fast bounded Levenshtein fuzzy matching for typos
 * - Weighted relevance ranking (exact phrase > all terms matched > field weights > year > grade)
 */
object SmartDocumentSearch {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val WS_REGEX = Regex("\\s+")
    private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")

    private val STOP_WORDS = setOf(
        "le", "la", "les", "de", "du", "des", "un", "une", "et", "ou", "a", "au", "aux",
        "pour", "sur", "avec", "sans", "dans", "par", "en", "ce", "cet", "cette", "ces",
        "mon", "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses", "utile", "utiles",
        "je", "tu", "il", "elle", "on", "nous", "vous", "veux", "voudrais", "cherche",
        "recherche", "trouve", "trouver", "donne", "donner", "moi", "stp", "svp",
        "plait", "besoin", "avoir", "est", "que", "qui", "quoi", "quel", "quelle",
        "quels", "quelles", "peux", "pouvez", "fais", "faire", "liste", "voir", "plus",
        "tout", "tous", "toute", "toutes", "pdf", "doc", "docs", "document", "documents"
    )

    private val GRADE_KEYWORDS = setOf(
        "6e", "6em", "6eme", "sixieme", "5e", "5em", "5eme", "cinquieme",
        "4e", "4em", "4eme", "quatrieme", "3e", "3em", "3eme", "troisieme",
        "2nd", "2nde", "2e", "seconde", "1er", "1ere", "1e", "premiere",
        "tle", "term", "terminale", "bep", "bep1", "bep2", "bep3", "cap",
        "pro", "bacpro", "bac", "bepc", "cep", "cm2", "general", "technique",
        "classe", "serie", "1", "2", "3", "a", "a4", "c", "d", "f1", "f2", "f3", "f4", "g1", "g2", "g3"
    )

    private val SYNONYMS: Map<String, Set<String>> = mapOf(
        // Annales / examens / sujets
        "anal" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "anale" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "anales" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "annal" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "annale" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "annales" to setOf("annale", "annales", "sujet", "epreuve", "examen"),
        "suj" to setOf("sujet", "epreuve", "examen", "annales"),
        "sujet" to setOf("sujet", "epreuve", "examen", "annales"),
        "sujets" to setOf("sujet", "epreuve", "examen", "annales"),
        "epr" to setOf("epreuve", "sujet", "examen", "annales"),
        "epreuve" to setOf("epreuve", "sujet", "examen", "annales"),
        "epreuves" to setOf("epreuve", "sujet", "examen", "annales"),
        "exam" to setOf("examen", "sujet", "epreuve", "annales"),
        "exams" to setOf("examen", "sujet", "epreuve", "annales"),
        "examen" to setOf("examen", "sujet", "epreuve", "annales"),
        "examens" to setOf("examen", "sujet", "epreuve", "annales"),
        "blanc" to setOf("examen", "blanc", "composition", "devoir"),
        // Corrigés
        "corr" to setOf("corrige", "corriges", "correction", "solution"),
        "corig" to setOf("corrige", "corriges", "correction", "solution"),
        "corige" to setOf("corrige", "corriges", "correction", "solution"),
        "coriges" to setOf("corrige", "corriges", "correction", "solution"),
        "corrig" to setOf("corrige", "corriges", "correction", "solution"),
        "corrige" to setOf("corrige", "corriges", "correction", "solution"),
        "corriges" to setOf("corrige", "corriges", "correction", "solution"),
        "correction" to setOf("corrige", "corriges", "correction", "solution"),
        "sol" to setOf("solution", "corrige", "correction"),
        "solution" to setOf("solution", "corrige", "correction"),
        "solutions" to setOf("solution", "corrige", "correction"),
        "reponse" to setOf("corrige", "correction", "solution", "reponse"),
        "reponses" to setOf("corrige", "correction", "solution", "reponse"),
        // Devoirs / compositions / exercices
        "compo" to setOf("composition", "devoir", "examen"),
        "compos" to setOf("composition", "devoir", "examen"),
        "composition" to setOf("composition", "devoir", "examen"),
        "dev" to setOf("devoir", "composition", "controle", "evaluation"),
        "devo" to setOf("devoir", "composition"),
        "devoir" to setOf("devoir", "composition", "controle"),
        "devoirs" to setOf("devoir", "composition", "controle"),
        "interro" to setOf("devoir", "controle", "evaluation"),
        "controle" to setOf("devoir", "controle", "evaluation"),
        "eval" to setOf("evaluation", "devoir", "composition"),
        "exo" to setOf("exercice", "exercices", "td"),
        "exos" to setOf("exercice", "exercices", "td"),
        "exrc" to setOf("exercice", "exercices"),
        "exercice" to setOf("exercice", "exercices", "td"),
        "exercices" to setOf("exercice", "exercices", "td"),
        "td" to setOf("td", "exercice", "exercices", "travaux"),
        "tp" to setOf("tp", "travaux", "pratiques", "atelier"),
        // Cours / fiches / manuels / romans
        "cour" to setOf("cours", "lecon", "manuel", "fiche"),
        "cours" to setOf("cours", "lecon", "manuel", "fiche"),
        "lecon" to setOf("lecon", "cours", "chapitre"),
        "lecons" to setOf("lecon", "cours", "chapitre"),
        "chap" to setOf("chapitre", "cours", "lecon"),
        "resume" to setOf("resume", "fiche", "synthese", "cours"),
        "fiche" to setOf("fiche", "resume", "cours", "synthese"),
        "fiches" to setOf("fiche", "resume", "cours", "synthese"),
        "manuel" to setOf("manuel", "livre", "cours"),
        "roman" to setOf("roman", "livre", "litterature", "lecture", "conte"),
        "romans" to setOf("roman", "livre", "litterature", "lecture", "conte"),
        "conte" to setOf("conte", "roman", "litterature", "lecture"),
        "bouquin" to setOf("livre", "roman", "manuel"),
        "oeuvre" to setOf("roman", "litterature", "livre"),
        // Matières scolaires
        "math" to setOf("mathematique", "mathematiques", "math", "maths"),
        "maths" to setOf("mathematique", "mathematiques", "math", "maths"),
        "mathematik" to setOf("mathematique", "mathematiques"),
        "matematik" to setOf("mathematique", "mathematiques"),
        "pc" to setOf("physique", "chimie", "pc"),
        "phys" to setOf("physique", "pc"),
        "phy" to setOf("physique", "pc"),
        "physik" to setOf("physique", "chimie"),
        "fisik" to setOf("physique", "chimie"),
        "chim" to setOf("chimie", "physique", "pc"),
        "hg" to setOf("histoire", "geographie"),
        "hist" to setOf("histoire", "geographie"),
        "histoir" to setOf("histoire"),
        "geo" to setOf("geographie", "histoire"),
        "geog" to setOf("geographie"),
        "geografi" to setOf("geographie"),
        "svt" to setOf("svt", "biologie", "sciences", "naturelles", "terre"),
        "bio" to setOf("biologie", "svt"),
        "biologie" to setOf("biologie", "svt"),
        "fr" to setOf("francais", "redaction", "dissertation", "commentaire", "grammaire", "litterature"),
        "franc" to setOf("francais"),
        "fransais" to setOf("francais"),
        "redac" to setOf("redaction", "francais", "expression"),
        "dissert" to setOf("dissertation", "philosophie", "francais"),
        "philo" to setOf("philosophie"),
        "filo" to setOf("philosophie"),
        "philosofi" to setOf("philosophie"),
        "ang" to setOf("anglais", "english"),
        "angl" to setOf("anglais", "english"),
        "english" to setOf("anglais", "english"),
        "all" to setOf("allemand", "deutsch"),
        "allem" to setOf("allemand", "deutsch"),
        "esp" to setOf("espagnol"),
        "espagn" to setOf("espagnol"),
        "eco" to setOf("economie", "gestion", "ses"),
        "compta" to setOf("comptabilite", "bilan", "gestion", "commerce"),
        "comptabilite" to setOf("comptabilite", "bilan", "gestion"),
        "gest" to setOf("gestion", "economie", "comptabilite"),
        "info" to setOf("informatique", "algorithme", "programmation", "tice"),
        "inform" to setOf("informatique", "tice"),
        "informatik" to setOf("informatique"),
        "algo" to setOf("algorithme", "informatique"),
        // Filières techniques / pro
        "elec" to setOf("electrotechnique", "electricite", "electronique"),
        "electro" to setOf("electrotechnique", "electricite", "electronique"),
        "electrotech" to setOf("electrotechnique", "electricite"),
        "electrotec" to setOf("electrotechnique", "electricite"),
        "eletrotech" to setOf("electrotechnique", "electricite"),
        "electronik" to setOf("electronique"),
        "meca" to setOf("mecanique", "fabrication"),
        "mecanik" to setOf("mecanique"),
        "dessin" to setOf("dessin", "technique", "industriel", "cao", "dao"),
        "gc" to setOf("genie", "civil", "batiment", "construction"),
        "bat" to setOf("batiment", "construction", "genie"),
        "constr" to setOf("construction", "batiment"),
        // Classes & examens
        "bepc" to setOf("bepc", "3e", "troisieme", "brevet"),
        "brevet" to setOf("bepc", "3e"),
        "cep" to setOf("cep", "cm2"),
        "bac" to setOf("bac", "baccalaureat", "terminale", "tle"),
        "tle" to setOf("terminale", "tle", "bac"),
        "term" to setOf("terminale", "tle", "bac"),
        "1er" to setOf("1ere", "premiere"),
        "1e" to setOf("1ere", "premiere"),
        "prem" to setOf("premiere", "1ere"),
        "2nd" to setOf("2nde", "seconde"),
        "2e" to setOf("2nde", "seconde"),
        "3em" to setOf("3e", "troisieme"),
        "3eme" to setOf("3e", "troisieme"),
        "4em" to setOf("4e", "quatrieme"),
        "4eme" to setOf("4e", "quatrieme"),
        "5em" to setOf("5e", "cinquieme"),
        "5eme" to setOf("5e", "cinquieme"),
        "6em" to setOf("6e", "sixieme"),
        "6eme" to setOf("6e", "sixieme")
    )

    data class ParsedQuery(
        val raw: String,
        val normalized: String,
        val contentTokens: List<String>,
        val gradeTokens: List<String>,
        val years: List<Int>,
        val deducedGrade: String?
    )

    data class MatchScore(
        val score: Int,
        val matchedContentCount: Int,
        val totalContentTokens: Int
    )

    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val lowered = input.lowercase()
            .replace("œ", "oe")
            .replace("æ", "ae")
            .replace("'", " ")
            .replace("’", " ")
        return Normalizer.normalize(lowered, Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(WS_REGEX, " ")
            .trim()
    }

    fun parseQuery(rawQuery: String): ParsedQuery {
        val cleanRaw = rawQuery.trim()
        val norm = normalize(cleanRaw)
        if (norm.isBlank()) {
            return ParsedQuery(cleanRaw, "", emptyList(), emptyList(), emptyList(), null)
        }

        val years = YEAR_REGEX.findAll(norm)
            .mapNotNull { it.value.toIntOrNull() }
            .distinct()
            .toList()

        val rawTokens = norm.split(" ")
            .filter { tok ->
                tok.isNotBlank() &&
                    tok !in STOP_WORDS &&
                    (tok.length >= 2 || tok in setOf("1", "2", "3", "a", "c", "d"))
            }
            .distinct()

        val deducedGrade = when {
            norm.contains("bac pro") || norm.contains("bacpro") -> "Bac Pro"
            norm.contains("bac general") -> "BAC Général"
            norm.contains("bep 3") || norm.contains("bep3") -> "BEP 3"
            norm.contains("bep 2") || norm.contains("bep2") -> "BEP 2"
            norm.contains("bep 1") || norm.contains("bep1") ||
                (Regex("\\bbep\\b").containsMatchIn(norm) && !norm.contains("bepc")) -> "BEP 1"
            Regex("\\bcap\\b").containsMatchIn(norm) -> "CAP"
            Regex("\\b(3e|3em|3eme|troisieme|bepc)\\b").containsMatchIn(norm) -> "3e"
            Regex("\\b(tle|term|terminale)\\b").containsMatchIn(norm) -> "Terminale"
            Regex("\\b(1ere|1er|1e|premiere)\\b").containsMatchIn(norm) -> "1ère"
            Regex("\\b(2nde|2nd|2e|seconde)\\b").containsMatchIn(norm) -> "2nde"
            Regex("\\b(4e|4em|4eme|quatrieme)\\b").containsMatchIn(norm) -> "4e"
            Regex("\\b(5e|5em|5eme|cinquieme)\\b").containsMatchIn(norm) -> "5e"
            Regex("\\b(6e|6em|6eme|sixieme)\\b").containsMatchIn(norm) -> "6e"
            Regex("\\bbac\\b").containsMatchIn(norm) -> "BAC Général"
            Regex("\\b(cep|cm2)\\b").containsMatchIn(norm) -> "CM2"
            else -> null
        }

        val yearStrings = years.map { it.toString() }.toSet()
        val gradeTokens = rawTokens.filter { it in GRADE_KEYWORDS }
        val contentTokens = rawTokens.filter { it !in GRADE_KEYWORDS && it !in yearStrings }

        return ParsedQuery(
            raw = cleanRaw,
            normalized = norm,
            contentTokens = contentTokens,
            gradeTokens = gradeTokens,
            years = years,
            deducedGrade = deducedGrade
        )
    }

    private fun stem(token: String): String {
        return when {
            token.length >= 6 && token.endsWith("es") -> token.dropLast(2)
            token.length >= 5 && token.endsWith("s") -> token.dropLast(1)
            token.length >= 5 && token.endsWith("x") -> token.dropLast(1)
            token.length >= 6 && token.endsWith("er") -> token.dropLast(2)
            else -> token
        }
    }

    private fun expandToken(token: String): Set<String> {
        val out = LinkedHashSet<String>()
        out.add(token)
        val st = stem(token)
        if (st.length >= 3) out.add(st)
        SYNONYMS[token]?.let { out.addAll(it) }
        SYNONYMS[st]?.let { out.addAll(it) }
        return out
    }

    /**
     * Bounded Levenshtein distance returning maxDist + 1 immediately when exceeded.
     */
    private fun boundedEditDistance(a: String, b: String, maxDist: Int): Int {
        if (abs(a.length - b.length) > maxDist) return maxDist + 1
        if (a == b) return 0
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = curr[0]
            val chA = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (chA == b[j - 1]) 0 else 1
                val v = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return maxDist + 1
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return prev[b.length]
    }

    /**
     * Returns match quality multiplier:
     * 100 = exact / direct token / synonym match
     * 70  = fuzzy typo match
     * 0   = no match
     */
    private fun fieldMatchQuality(
        expandedTerms: Set<String>,
        rawToken: String,
        fieldNorm: String,
        fieldWords: List<String>
    ): Int {
        if (fieldNorm.isBlank()) return 0
        for (term in expandedTerms) {
            if (term.length <= 2) {
                if (fieldWords.any { it == term }) return 100
            } else {
                if (fieldNorm.contains(term)) return 100
            }
        }
        // Fuzzy match only for tokens >= 4 chars (typos like "mathematik", "corige", "histoir")
        if (rawToken.length >= 4) {
            val maxDist = if (rawToken.length >= 6) 2 else 1
            for (w in fieldWords) {
                if (w.length < 3 || abs(w.length - rawToken.length) > maxDist) continue
                // Quick first-char/length guard keeps fuzzy matching super fast
                if (w[0] == rawToken[0] || abs(w.length - rawToken.length) <= 1) {
                    if (boundedEditDistance(rawToken, w, maxDist) <= maxDist) {
                        return 70
                    }
                }
            }
        }
        return 0
    }

    /**
     * Scores a document against a pre-parsed query, or returns null if it does not match.
     */
    fun scoreDocument(
        doc: DocumentEntity,
        parsed: ParsedQuery,
        selectedGrade: String? = null
    ): MatchScore? {
        if (parsed.normalized.isBlank()) return MatchScore(0, 0, 0)

        val titleNorm = normalize(doc.title)
        val subjectNorm = normalize(doc.subject)
        val gradeNorm = normalize(doc.gradeLevel)
        val typeNorm = normalize(doc.docType)
        val categoryNorm = normalize(doc.category)
        val descNorm = normalize(doc.description)
        val kwNorm = normalize(doc.contentKeywords)
        val authorNorm = normalize(doc.authorName)
        val yearStr = if (doc.year > 0) doc.year.toString() else ""

        val titleWords = titleNorm.split(" ").filter { it.isNotBlank() }
        val subjectWords = subjectNorm.split(" ").filter { it.isNotBlank() }
        val typeCatNorm = "$typeNorm $categoryNorm"
        val typeCatWords = typeCatNorm.split(" ").filter { it.isNotBlank() }
        val metaNorm = "$kwNorm $descNorm $authorNorm $yearStr"
        val metaWords = metaNorm.split(" ").filter { it.isNotBlank() }
        val gradeTitleNorm = "$gradeNorm $titleNorm"
        val gradeTitleWords = gradeTitleNorm.split(" ").filter { it.isNotBlank() }
        val fullNorm = "$titleNorm $subjectNorm $gradeNorm $typeCatNorm $metaNorm"

        var totalScore = 0
        var matchedContent = 0

        if (parsed.normalized.length >= 3 && titleNorm.contains(parsed.normalized)) {
            totalScore += 220
        } else if (parsed.normalized.length >= 4 && fullNorm.contains(parsed.normalized)) {
            totalScore += 110
        }

        for (tok in parsed.contentTokens) {
            val expanded = expandToken(tok)
            val qTitle = fieldMatchQuality(expanded, tok, titleNorm, titleWords)
            val qSubject = fieldMatchQuality(expanded, tok, subjectNorm, subjectWords)
            val qTypeCat = fieldMatchQuality(expanded, tok, typeCatNorm, typeCatWords)
            val qMeta = fieldMatchQuality(expanded, tok, metaNorm, metaWords)

            val best = maxOf(qTitle, qSubject, qTypeCat, qMeta)
            if (best > 0) {
                matchedContent++
                if (qTitle > 0) totalScore += (60 * qTitle) / 100
                if (qSubject > 0) totalScore += (48 * qSubject) / 100
                if (qTypeCat > 0) totalScore += (36 * qTypeCat) / 100
                if (qMeta > 0) totalScore += (20 * qMeta) / 100
            }
        }

        // All meaningful content tokens matched -> huge precision bonus
        if (parsed.contentTokens.isNotEmpty() && matchedContent == parsed.contentTokens.size) {
            totalScore += 140
        }

        var matchedGradeToken = 0
        for (tok in parsed.gradeTokens) {
            val expanded = expandToken(tok)
            val q = fieldMatchQuality(expanded, tok, gradeTitleNorm, gradeTitleWords)
            if (q > 0) {
                matchedGradeToken++
                totalScore += (34 * q) / 100
            }
        }

        var matchedYear = false
        for (yr in parsed.years) {
            val yrStr = yr.toString()
            if (doc.year == yr || titleNorm.contains(yrStr)) {
                matchedYear = true
                totalScore += 55
            } else if (fullNorm.contains(yrStr)) {
                matchedYear = true
                totalScore += 25
            }
        }

        val matchesDeducedCycle = parsed.deducedGrade != null &&
            GradeMatcher.isSameCycleOrGrade(doc, parsed.deducedGrade, null)
        if (parsed.deducedGrade != null) {
            val targetNorm = normalize(parsed.deducedGrade)
            if (gradeNorm.contains(targetNorm) || (gradeNorm.isNotBlank() && targetNorm.contains(gradeNorm))) {
                totalScore += 45
            } else if (matchesDeducedCycle) {
                totalScore += 28
            }
        }

        if (!selectedGrade.isNullOrBlank()) {
            val selNorm = normalize(selectedGrade)
            if (gradeNorm.contains(selNorm)) totalScore += 40
            else if (GradeMatcher.isSameCycleOrGrade(doc, selectedGrade, null)) totalScore += 24
        }

        val isMatch = when {
            parsed.contentTokens.isNotEmpty() -> matchedContent > 0
            parsed.years.isNotEmpty() -> matchedYear || matchedGradeToken > 0 || matchesDeducedCycle
            else -> matchedGradeToken > 0 || matchesDeducedCycle || fullNorm.contains(parsed.normalized)
        }

        return if (isMatch) {
            MatchScore(
                score = totalScore,
                matchedContentCount = matchedContent,
                totalContentTokens = parsed.contentTokens.size
            )
        } else {
            null
        }
    }

    fun matches(doc: DocumentEntity, rawQuery: String): Boolean {
        val parsed = parseQuery(rawQuery)
        if (parsed.normalized.isBlank()) return true
        return scoreDocument(doc, parsed) != null
    }
}
