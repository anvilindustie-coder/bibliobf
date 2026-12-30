package com.example.util

import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy

object GradeMatcher {

    // Precompiled Regex constants (zero per-call Regex allocations)
    private val SEGMENT_SPLIT_REGEX = Regex("""[•,;/|]+""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")

    private val TECH_F1_REGEX = Regex("""\bf1\b""")
    private val TECH_F2_REGEX = Regex("""\bf2\b""")
    private val TECH_F3_REGEX = Regex("""\bf3\b""")
    private val TECH_F4_REGEX = Regex("""\bf4\b""")
    private val TECH_G1_REGEX = Regex("""\bg1\b""")
    private val TECH_G2_REGEX = Regex("""\bg2\b""")
    private val TECH_BEP_REGEX = Regex("""\bbep\b""")
    private val TECH_CAP_REGEX = Regex("""\bcap\b""")
    private val TECH_AB3_REGEX = Regex("""\bab3\b""")
    private val TECH_PRO_REGEX = Regex("""\bbac\s*pro\b|\bpro\b""")

    private val GEN_PREFIX_A_REGEX = Regex("""\b(?:SERIE|SERIES|TERM|TERMINALE|T\.?LE|1ERE|1RE|1E|2NDE|2DE|BAC|SCIENTIFIQUE)\s+A[124]?\b""")
    private val GEN_PREFIX_C_REGEX = Regex("""\b(?:SERIE|SERIES|TERM|TERMINALE|T\.?LE|1ERE|1RE|1E|2NDE|2DE|BAC|SCIENTIFIQUE)\s+C\b""")
    private val GEN_PREFIX_D_REGEX = Regex("""\b(?:SERIE|SERIES|TERM|TERMINALE|T\.?LE|1ERE|1RE|1E|BAC|SCIENTIFIQUE)\s+D\b""")
    private val GEN_PAIR_REGEX = Regex("""\bSERIES?\s*([ACD])4?\s*(?:ET|OU|&|/|-)\s*([ACD])4?\b|\b([ACD])4?\s*(?:ET|&|/)\s*([ACD])4?\b""")

    private val LEVEL_BEP_REGEX = Regex("""\bbep\s*[1-3]?\b""")
    private val LEVEL_CAP_REGEX = Regex("""\bcap\s*[1-3]?\b""")
    private val LEVEL_6E_REGEX = Regex("""\b(?:6e|sixieme|classe\s+de\s+6)\b""")
    private val LEVEL_5E_REGEX = Regex("""\b(?:5e|cinquieme|classe\s+de\s+5)\b""")
    private val LEVEL_4E_REGEX = Regex("""\b(?:4e|quatrieme|classe\s+de\s+4)\b""")
    private val LEVEL_3E_REGEX = Regex("""\b(?:3e|troisieme|bepc|classe\s+de\s+3)\b""")
    private val LEVEL_2NDE_REGEX = Regex("""\b(?:2nde|2nd|2de|seconde|classe\s+de\s+2)\b""")
    private val LEVEL_1ERE_REGEX = Regex("""\b(?:1ere|1e|premiere|classe\s+de\s+1)\b""")
    private val LEVEL_TLE_REGEX = Regex("""\b(?:tle|terminale|term|bac|baccalaureat|classe\s+de\s+t)\b""")
    private val LEVEL_CM2_REGEX = Regex("""\b(?:cm2|cepe|cep)\b""")
    private val CYCLE_BAC_REGEX = Regex("""\bbac\b""")

    private val INFER_CAP_REGEX = Regex("""\bcap\b""")
    private val INFER_6E_REGEX = Regex("""\b(?:6e|6ème|6eme|sixième|sixieme)\b""")
    private val INFER_5E_REGEX = Regex("""\b(?:5e|5ème|5eme|cinquième|cinquieme)\b""")
    private val INFER_4E_REGEX = Regex("""\b(?:4e|4ème|4eme|quatrième|quatrieme)\b""")
    private val INFER_3E_REGEX = Regex("""\b(?:3e|3ème|3eme|troisième|troisieme|bepc)\b""")
    private val INFER_2NDE_REGEX = Regex("""\b(?:2nde|seconde|2de)\b""")
    private val INFER_1ERE_REGEX = Regex("""\b(?:1ère|1ere|première|premiere)\b""")
    private val INFER_TLE_REGEX = Regex("""\b(?:terminale|tle|baccalauréat|baccalaureat|bac|philo)\b""")
    private val INFER_CM2_REGEX = Regex("""\b(?:cm2|cep)\b""")

    // Fast bounded thread-safe caches (works identically in Android & JVM unit tests)
    private class BoundedCache<K, V>(private val maxSize: Int = 512) :
        LinkedHashMap<K, V>(maxSize, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxSize
    }

    private val normGradeCache = BoundedCache<String, String>(512)
    private val baseLevelsCache = BoundedCache<String, Set<String>>(512)
    private val techSeriesCache = BoundedCache<String, Set<String>>(512)
    private val genSeriesCache = BoundedCache<String, Set<String>>(512)
    private val cycleGroupsCache = BoundedCache<String, Set<String>>(512)

    private val TECH_KEYWORDS = listOf(
        "electrotechnique", "électrotechnique", "genie mecanique", "génie mécanique",
        "genie civil", "génie civil", "dessin technique", "dessin industriel", "construction mecanique",
        "electronique", "électronique", "comptabilite", "comptabilité", "mecanique auto",
        "mécanique auto", "topographie", "energies renouvelables", "énergies renouvelables",
        "schemas electriques", "schémas électriques", "schema / auto", "schéma / auto",
        "cablage electrique", "câblage électrique", "cablage electronique", "câblage électronique",
        "mesures & essais", "mesures et essais", "technologie", "bureau d'etude", "bureau d'étude",
        "rdm", "resistance des materiaux", "automatisme", "usinage", "chaudronnerie",
        "maconnerie", "maçonnerie", "secretariat", "secrétariat", "bureautique"
    )

    /**
     * Détermine si un profil élève appartient à une filière technique ou professionnelle.
     */
    fun isTechnicalStudent(gradeLevel: String?, seriesOrOption: String?): Boolean {
        val g = (gradeLevel ?: "").lowercase()
        val s = (seriesOrOption ?: "").lowercase()
        val combined = "$g $s"
        return combined.contains("technique") || combined.contains("technologique") ||
                combined.contains("professionnel") || combined.contains("f1") || combined.contains("f2") ||
                combined.contains("f3") || combined.contains("f4") || combined.contains("g1") ||
                combined.contains("g2") || (combined.contains("bep") && !combined.contains("bepc")) ||
                combined.contains("cap") || combined.contains("pro") || combined.contains("ab3") ||
                combined.contains("industriel") || combined.contains("commercial") ||
                combined.contains("sti") || combined.contains("stt")
    }

    /**
     * Détermine si un document relève de l'enseignement technique ou professionnel.
     */
    fun isTechnicalDocument(doc: DocumentEntity): Boolean {
        return isTechnicalDocument(
            gradeLevel = doc.gradeLevel,
            subject = doc.subject,
            category = doc.category,
            title = doc.title,
            keywords = doc.contentKeywords
        )
    }

    fun isTechnicalDocument(
        gradeLevel: String? = null,
        subject: String? = null,
        category: String? = null,
        title: String? = null,
        keywords: String? = null
    ): Boolean {
        val g = (gradeLevel ?: "").lowercase()
        val sub = (subject ?: "").lowercase()
        val cat = (category ?: "").lowercase()
        val t = (title ?: "").lowercase()
        val kw = (keywords ?: "").lowercase()
        val combined = "$g $sub $cat $t $kw"

        // 1. Catégorie ou classe technique
        if (cat.contains("technique") || cat.contains("technologique") || cat.contains("professionnel") ||
            (cat.contains("bep") && !cat.contains("bepc")) || cat.contains("cap") || cat.contains("f1") || cat.contains("f2") ||
            cat.contains("f3") || cat.contains("f4") || cat.contains("g1") || cat.contains("g2")
        ) return true

        if (g.contains("technique") || g.contains("pro") || (g.contains("bep") && !g.contains("bepc")) || g.contains("cap") ||
            g.contains("f1") || g.contains("f2") || g.contains("f3") || g.contains("f4") ||
            g.contains("g1") || g.contains("g2")
        ) return true

        // 2. Matière explicitement technique
        if (EducationTaxonomy.TECHNICAL_SUBJECTS.any { sub.contains(it.lowercase()) }) return true

        // 3. Mots-clés de spécialités techniques burkinabè
        return TECH_KEYWORDS.any { combined.contains(it) }
    }

    /**
     * Extrait TOUTES les séries techniques du libellé (ex: "F2 • F3", "BEP 1 • BEP 2")
     */
    fun extractAllTechnicalSeries(gradeLevel: String?, seriesOrOption: String? = null): Set<String> {
        val text = "${gradeLevel ?: ""} ${seriesOrOption ?: ""}".lowercase().trim()
        if (text.isBlank()) return emptySet()
        synchronized(techSeriesCache) {
            techSeriesCache[text]?.let { return it }
        }
        val found = linkedSetOf<String>()
        if (TECH_F1_REGEX.containsMatchIn(text) || text.contains("génie mécanique") || text.contains("genie mecanique")) found.add("f1")
        if (TECH_F2_REGEX.containsMatchIn(text) || text.contains("électronique") || text.contains("electronique")) found.add("f2")
        if (TECH_F3_REGEX.containsMatchIn(text) || text.contains("électrotechnique") || text.contains("electrotechnique")) found.add("f3")
        if (TECH_F4_REGEX.containsMatchIn(text) || text.contains("génie civil") || text.contains("genie civil")) found.add("f4")
        if (TECH_G1_REGEX.containsMatchIn(text) || text.contains("secrétariat") || text.contains("secretariat")) found.add("g1")
        if (TECH_G2_REGEX.containsMatchIn(text) || text.contains("comptabilité") || text.contains("comptabilite")) found.add("g2")
        if (TECH_BEP_REGEX.containsMatchIn(text) || (text.contains("bep") && !text.contains("bepc"))) found.add("bep")
        if (TECH_CAP_REGEX.containsMatchIn(text)) found.add("cap")
        if (TECH_AB3_REGEX.containsMatchIn(text)) found.add("ab3")
        if (TECH_PRO_REGEX.containsMatchIn(text)) found.add("pro")
        if (found.isEmpty() && (text.contains("technique") || text.contains("technologique"))) found.add("technique")
        val immutable = found.toSet()
        synchronized(techSeriesCache) {
            techSeriesCache[text] = immutable
        }
        return immutable
    }

    /**
     * Extrait la série technique spécifique de l'élève ou du document (ex: "f1", "f2", "f3", "f4", "g1", "g2", "bep", "cap")
     */
    fun extractTechnicalSeries(gradeLevel: String?, seriesOrOption: String? = null): String? {
        return extractAllTechnicalSeries(gradeLevel, seriesOrOption).firstOrNull()
    }

    /**
     * Extrait TOUTES les séries générales (A, C, D) présentes dans un libellé multi-classes/multi-séries
     * comme "Terminale C • Terminale D", "1ère C et D", "Séries C & D", "Série D (Scientifique)".
     */
    fun extractAllGeneralSeries(gradeLevel: String?, seriesOrOption: String? = null): Set<String> {
        val rawCombined = "${gradeLevel ?: ""} ${seriesOrOption ?: ""}".trim()
        if (rawCombined.isBlank()) return emptySet()

        synchronized(genSeriesCache) {
            genSeriesCache[rawCombined]?.let { return it }
        }

        val found = linkedSetOf<String>()

        // Analyse rapide par segments avec Regex précompilées
        val upper = java.text.Normalizer.normalize(rawCombined.uppercase(), java.text.Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
        val segments = upper.split(SEGMENT_SPLIT_REGEX)

        for (rawSeg in segments) {
            val seg = rawSeg.trim()
            if (seg.isEmpty()) continue
            if (GEN_PREFIX_A_REGEX.containsMatchIn(seg) ||
                seg.contains("LITTERAIRE") || seg.endsWith(" A") || seg.endsWith(" A4") || seg == "A" || seg == "A4"
            ) {
                found.add("A")
            }
            if (GEN_PREFIX_C_REGEX.containsMatchIn(seg) ||
                seg.endsWith(" C") || seg == "C"
            ) {
                found.add("C")
            }
            if (GEN_PREFIX_D_REGEX.containsMatchIn(seg) ||
                seg.endsWith(" D") || seg == "D"
            ) {
                found.add("D")
            }
            // Capture explicite "C et D", "C & D", "A et D", "Terminale C et D", etc.
            for (m in GEN_PAIR_REGEX.findAll(seg)) {
                for (i in 1 until m.groupValues.size) {
                    val tok = m.groupValues[i]
                    if (tok == "A" || tok == "C" || tok == "D") found.add(tok)
                }
            }
        }

        val immutable = found.toSet()
        synchronized(genSeriesCache) {
            genSeriesCache[rawCombined] = immutable
        }
        return immutable
    }

    /**
     * Extrait la série de l'enseignement général (A, D, C)
     */
    fun extractGeneralSeries(gradeLevel: String?, seriesOrOption: String? = null): String? {
        return extractAllGeneralSeries(gradeLevel, seriesOrOption).firstOrNull()
    }

    /**
     * Extrait TOUS les niveaux d'étude présents (ex: "Terminale C • Terminale D" -> {"tle"},
     * "3e • 4e" -> {"3e", "4e"}, "BEP 1 • BEP 2" -> {"bep"}).
     */
    fun extractAllBaseLevels(grade: String?): Set<String> {
        if (grade.isNullOrBlank()) return emptySet()
        synchronized(baseLevelsCache) {
            baseLevelsCache[grade]?.let { return it }
        }
        val found = linkedSetOf<String>()

        // Analyser chaque segment ainsi que l'ensemble normalisé (en limites de mots strictes \b)
        val rawSegments = grade.split(SEGMENT_SPLIT_REGEX)
        val segments = buildList(rawSegments.size + 1) {
            for (s in rawSegments) {
                val t = s.trim()
                if (t.isNotEmpty()) add(t)
            }
            add(grade)
        }
        for (seg in segments) {
            val g = normalizeGrade(seg)
            if (LEVEL_BEP_REGEX.containsMatchIn(g) && !g.contains("bepc")) found.add("bep")
            if (LEVEL_CAP_REGEX.containsMatchIn(g)) found.add("cap")
            if (g.contains("bac pro") || g.contains("bacpro") || g.contains("professionnel") ||
                g.contains("1e pro") || g.contains("2nde pro") || g.contains("terminale pro") || g.contains("tle pro")
            ) {
                found.add("bac_pro")
            }
            if (LEVEL_6E_REGEX.containsMatchIn(g)) found.add("6e")
            if (LEVEL_5E_REGEX.containsMatchIn(g)) found.add("5e")
            if (LEVEL_4E_REGEX.containsMatchIn(g)) found.add("4e")
            if (LEVEL_3E_REGEX.containsMatchIn(g)) found.add("3e")
            if (LEVEL_2NDE_REGEX.containsMatchIn(g)) found.add("2nde")
            if (LEVEL_1ERE_REGEX.containsMatchIn(g)) found.add("1ere")
            if (LEVEL_TLE_REGEX.containsMatchIn(g) &&
                !g.contains("bac pro") && !g.contains("bacpro")
            ) {
                found.add("tle")
            }
            if (LEVEL_CM2_REGEX.containsMatchIn(g)) found.add("cm2")
        }
        val immutable = found.toSet()
        synchronized(baseLevelsCache) {
            baseLevelsCache[grade] = immutable
        }
        return immutable
    }

    /**
     * Extrait le niveau d'étude fondamental (6e, 5e, 4e, 3e, 2nde, 1ere, tle, bep, cap, bac_pro)
     */
    fun extractBaseLevel(grade: String?): String? {
        return extractAllBaseLevels(grade).firstOrNull()
    }

    /**
     * Extrait TOUS les cycles scolaires associés au libellé ou aux séries.
     */
    fun extractAllCycleGroups(grade: String?, seriesOrOption: String? = null): Set<String> {
        val text = "${grade ?: ""} ${seriesOrOption ?: ""}".trim()
        if (text.isBlank()) return emptySet()
        synchronized(cycleGroupsCache) {
            cycleGroupsCache[text]?.let { return it }
        }
        val norm = normalizeGrade(text)
        if (norm.isBlank()) return emptySet()
        val cycles = linkedSetOf<String>()
        val levels = extractAllBaseLevels(grade)

        if (TECH_BEP_REGEX.containsMatchIn(norm) || "bep" in levels) cycles.add("bep")
        if ("bac_pro" in levels || norm.contains("bac pro") || norm.contains("bacpro") || norm.contains("professionnel")) {
            cycles.add("bac_pro")
        }
        if ("cap" in levels || TECH_CAP_REGEX.containsMatchIn(norm)) cycles.add("cap")
        if (isTechnicalStudent(grade, seriesOrOption)) cycles.add("tech_lycee")
        if ("2nde" in levels || "1ere" in levels || "tle" in levels || norm.contains("bac general") || CYCLE_BAC_REGEX.containsMatchIn(norm)) {
            if ("tech_lycee" !in cycles) cycles.add("bac_gen")
        }
        if ("6e" in levels || "5e" in levels || "4e" in levels || "3e" in levels) cycles.add("college")
        val immutable = cycles.toSet()
        synchronized(cycleGroupsCache) {
            cycleGroupsCache[text] = immutable
        }
        return immutable
    }

    /**
     * Regroupe les classes appartenant à un même cycle.
     */
    fun extractCycleGroup(grade: String?, seriesOrOption: String? = null): String? {
        return extractAllCycleGroups(grade, seriesOrOption).firstOrNull()
    }

    /**
     * Vérifie si un document appartient au même niveau ou cycle scolaire élargi
     * (ex: BEP 1 <-> BEP 3, Bac Pro 1 <-> Bac Pro 2, Terminale C • D <-> Terminale C).
     */
    fun isSameCycleOrGrade(doc: DocumentEntity, userGrade: String?, userSeries: String? = null): Boolean {
        if (userGrade.isNullOrBlank()) return true
        if (isGradeStrictlyMatching(doc, userGrade, userSeries)) return true

        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)
        if (!userIsTech && docIsTech) return false
        if (!userIsTech) {
            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            val docGenSeriesSet = extractAllGeneralSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userGenSeries != null && docGenSeriesSet.isNotEmpty() && userGenSeries !in docGenSeriesSet) {
                return false
            }
        }

        val userCycles = extractAllCycleGroups(userGrade, userSeries)
        if (userCycles.isEmpty()) return false

        val docCycles = extractAllCycleGroups(doc.gradeLevel, "${doc.title} ${doc.category}")
            .ifEmpty {
                inferGradeLevel(doc)?.let { extractAllCycleGroups(it, "${doc.title} ${doc.category}") } ?: emptySet()
            }
        if (docCycles.isEmpty()) return false

        if (userCycles.any { it in docCycles }) {
            return true
        }
        // Passerelle BAC Technologique <-> BAC Pro / BEP
        if (("bep" in userCycles && "bac_pro" in docCycles) ||
            ("bac_pro" in userCycles && ("bep" in docCycles || "tech_lycee" in docCycles)) ||
            ("tech_lycee" in userCycles && ("bac_pro" in docCycles || "bep" in docCycles))
        ) {
            return true
        }
        return false
    }

    /**
     * Analyse sémantique intelligente basée sur le titre, les mots-clés, la matière et la catégorie
     * pour déduire la classe scolaire à laquelle un document est destiné.
     */
    fun inferGradeLevel(doc: DocumentEntity): String? {
        val explicit = extractBaseLevel(doc.gradeLevel)
        if (explicit != null) return explicit

        val text = "${doc.title} ${doc.description} ${doc.subject} ${doc.category} ${doc.contentKeywords}".lowercase()

        return when {
            (text.contains("bep") && !text.contains("bepc")) || text.contains("brevet d'etudes") || text.contains("brevet d'études") -> "bep"
            INFER_CAP_REGEX.containsMatchIn(text) || text.contains("certificat d'aptitude") -> "cap"
            INFER_6E_REGEX.containsMatchIn(text) -> "6e"
            INFER_5E_REGEX.containsMatchIn(text) -> "5e"
            INFER_4E_REGEX.containsMatchIn(text) -> "4e"
            INFER_3E_REGEX.containsMatchIn(text) -> "3e"
            INFER_2NDE_REGEX.containsMatchIn(text) -> "2nde"
            INFER_1ERE_REGEX.containsMatchIn(text) -> "1ere"
            INFER_TLE_REGEX.containsMatchIn(text) -> "tle"
            INFER_CM2_REGEX.containsMatchIn(text) -> "cm2"

            // Mathématiques & Sciences :
            text.contains("pythagore") || text.contains("vitesse moyenne") -> "4e"
            text.contains("thalès") || text.contains("thales") || text.contains("trigonométrie") || text.contains("racine carrée") -> "3e"
            text.contains("vecteur") || text.contains("repérage du plan") || text.contains("fonction affine") -> "2nde"
            text.contains("dérivation") || text.contains("dérivée") || text.contains("polynôme") || text.contains("suite numérique") || text.contains("barycentre") -> "1ere"
            text.contains("intégrale") || text.contains("primitive") || text.contains("nombre complexe") || text.contains("probabilité continue") || text.contains("logarithme népérien") -> "tle"
            text.contains("nombre décimal") || text.contains("fraction simple") || text.contains("division euclidienne") -> "6e"
            text.contains("nombre relatif") || text.contains("symétrie centrale") -> "5e"

            // Français & Littérature :
            text.contains("conte") || text.contains("fable") || text.contains("initiation à la lecture") -> "6e"
            text.contains("roman policier") || text.contains("nouvelle réaliste") -> "4e"
            text.contains("dissertation littéraire") || text.contains("commentaire composé") -> "1ere"
            text.contains("philosophie") || text.contains("dissertation philosophique") -> "tle"

            else -> null
        }
    }

    /**
     * Vérifie intelligemment si un document utile convient au niveau de l'élève
     * en analysant son titre, sa pédagogie et ses mots-clés.
     */
    fun isUsefulDocumentSuitableForGrade(doc: DocumentEntity, userGrade: String?): Boolean {
        if (userGrade.isNullOrBlank()) return true
        val userLevel = extractBaseLevel(userGrade) ?: return true
        val text = "${doc.title} ${doc.description} ${doc.subject} ${doc.category} ${doc.contentKeywords}".lowercase()

        val docLevels = extractAllBaseLevels(doc.gradeLevel).ifEmpty {
            inferGradeLevel(doc)?.let { setOf(it) } ?: emptySet()
        }
        if (docLevels.isNotEmpty()) {
            if (userLevel in docLevels) return true
            if (userLevel in listOf("6e", "5e", "4e", "3e") && docLevels.any { it in listOf("6e", "5e", "4e", "3e") }) {
                return true
            }
            if (userLevel in listOf("6e", "5e", "4e", "3e") && docLevels.all { it in listOf("2nde", "1ere", "tle") }) {
                return false
            }
            if (userLevel in listOf("2nde", "1ere", "tle") && docLevels.all { it in listOf("6e", "5e", "4e", "3e") }) {
                return false
            }
        }

        val isLyceeOnly = text.contains("philosophie") || text.contains("dissertation") ||
                text.contains("bac") || text.contains("terminale") || text.contains("post-bac") ||
                text.contains("post bac") || text.contains("université") || text.contains("universite") ||
                text.contains("campus") || text.contains("grand oral") || text.contains("1ère") ||
                text.contains("1ere") || text.contains("dérivation") || text.contains("intégrale") ||
                text.contains("complexes")

        if (userLevel in listOf("6e", "5e", "4e", "3e")) {
            return !isLyceeOnly
        } else {
            val isCollegeOnly = text.contains("entrée en 6e") || text.contains("bepc") ||
                    text.contains("brevet") || text.contains("classe de 6")
            return !isCollegeOnly || text.contains("général") || text.contains("general")
        }
    }

    /**
     * Vérification de correspondance avec prise en charge complète du document complet
     */
    fun matchesGrade(doc: DocumentEntity, userGrade: String?, userSeries: String? = null): Boolean {
        return isGradeStrictlyMatching(doc, userGrade, userSeries)
    }

    /**
     * Règle absolue : Le document DOIT être adapté à au moins une des classes/séries ciblées (y compris multi-séries ex: "Terminale C • Terminale D").
     */
    fun isGradeStrictlyMatching(
        doc: DocumentEntity,
        userGrade: String?,
        userSeries: String? = null
    ): Boolean {
        if (userGrade.isNullOrBlank()) return true

        val docGradeNorm = normalizeGrade(doc.gradeLevel)
        if (docGradeNorm.contains("tous") || docGradeNorm.contains("toutes") || docGradeNorm.contains("national")) {
            return true
        }

        // 1. Documents utiles : analyse intelligente du titre et de la pertinence pour la classe
        if (isUsefulDocument(doc)) {
            return isUsefulDocumentSuitableForGrade(doc, userGrade)
        }

        // 2. Romans et littérature générale
        val isRoman = doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.contains("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES

        if (isRoman) {
            val docLevels = extractAllBaseLevels(doc.gradeLevel).ifEmpty {
                inferGradeLevel(doc)?.let { setOf(it) } ?: emptySet()
            }
            val userLevel = extractBaseLevel(userGrade)
            if (docLevels.isNotEmpty() && userLevel != null) {
                if (userLevel in listOf("6e", "5e") && docLevels.all { it in listOf("tle", "1ere") }) {
                    return false
                }
            }
            return true
        }

        val userLevel = extractBaseLevel(userGrade) ?: return true

        // 3. Détection multi-niveaux stricte du document (sans élargir à tout le cycle)
        val docLevels = extractAllBaseLevels(doc.gradeLevel).ifEmpty {
            inferGradeLevel(doc)?.let { setOf(it) } ?: emptySet()
        }

        if (docLevels.isNotEmpty()) {
            if (userLevel !in docLevels) {
                val isTechBridge = isTechnicalStudent(userGrade, userSeries) && docLevels.any { dl ->
                    (userLevel == "2nde" && dl in setOf("bep", "cap", "bac_pro")) ||
                        (userLevel == "tle" && dl in setOf("bep", "bac_pro")) ||
                        (userLevel == "bac_pro" && dl in setOf("bep", "tle", "1ere"))
                }
                if (!isTechBridge) {
                    return false
                }
            }
        } else {
            val text = "${doc.title} ${doc.category} ${doc.contentKeywords}".lowercase()
            val isLyceeKeywords = text.contains("bac") || text.contains("terminale") ||
                    text.contains("philosophie") || text.contains("1ère") || text.contains("1ere") ||
                    text.contains("seconde") || text.contains("2nde")

            if (userLevel in listOf("6e", "5e", "4e", "3e") && isLyceeKeywords) {
                return false
            }

            val isCollegeKeywords = text.contains("bepc") || text.contains("6e") ||
                    text.contains("5e") || text.contains("4e") || text.contains("3e")

            if (userLevel in listOf("2nde", "1ere", "tle", "bac_pro") && isCollegeKeywords && !text.contains("tous")) {
                return false
            }
        }

        // 4. Règle de filière (Technique vs Générale) — compatible multi-séries ("F2 • F3", "C • D")
        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)

        if (userIsTech) {
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeriesSet = extractAllTechnicalSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            val broadTags = setOf("bep", "cap", "pro", "technique")

            if (docIsTech) {
                if (userTechSeries != null && docTechSeriesSet.isNotEmpty() &&
                    userTechSeries !in broadTags && !docTechSeriesSet.all { it in broadTags } &&
                    userTechSeries !in docTechSeriesSet
                ) {
                    return false
                }
            } else {
                val sub = doc.subject.lowercase()
                val isCoreSubject = sub.contains("math") || sub.contains("fran") || sub.contains("anglais") ||
                        sub.contains("histoire") || sub.contains("philo") || sub.contains("physique") ||
                        sub.contains("chimie") || sub.contains("éco") || sub.contains("eco")
                if (!isCoreSubject) return false
            }
        } else {
            if (docIsTech) return false

            // Enseignement Général : accepte si la série de l'élève fait partie des séries du document (ex: "C" ou "D" dans "Terminale C • Terminale D")
            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            val docGenSeriesSet = extractAllGeneralSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userGenSeries != null && docGenSeriesSet.isNotEmpty() && userGenSeries !in docGenSeriesSet) {
                return false
            }
        }

        return true
    }

    /**
     * Vérifie si un document correspond STRICTEMENT à la classe et à la filière (technique vs générale) de l'élève.
     */
    fun matchesGrade(
        docGrade: String?,
        userGrade: String?,
        userSeries: String? = null,
        docSubject: String? = null,
        docCategory: String? = null,
        docTitle: String? = null,
        docKeywords: String? = null
    ): Boolean {
        if (docGrade.isNullOrBlank()) return true
        if (userGrade.isNullOrBlank()) return true

        val d = normalizeGrade(docGrade)
        if (d.contains("tous") || d.contains("toutes") || d.contains("tous niveaux") || d.contains("national")) return true

        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(
            gradeLevel = docGrade,
            subject = docSubject,
            category = docCategory,
            title = docTitle,
            keywords = docKeywords
        )
        val userLevel = extractBaseLevel(userGrade)
        val docLevels = extractAllBaseLevels(docGrade)

        // 1. Distinction Technique vs Générale
        if (userIsTech) {
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeriesSet = extractAllTechnicalSeries(docGrade, "$docTitle $docCategory")
            val broadTags = setOf("bep", "cap", "pro", "technique")

            if (docIsTech) {
                if (userTechSeries != null && docTechSeriesSet.isNotEmpty() &&
                    userTechSeries !in broadTags && !docTechSeriesSet.all { it in broadTags } &&
                    userTechSeries !in docTechSeriesSet
                ) {
                    return false
                }
            } else {
                val sub = (docSubject ?: "").lowercase()
                val isCoreSubject = sub.contains("math") || sub.contains("fran") || sub.contains("anglais") ||
                        sub.contains("histoire") || sub.contains("philo") || sub.contains("physique") ||
                        sub.contains("chimie") || sub.contains("éco") || sub.contains("eco")
                if (!isCoreSubject) return false
            }
        } else {
            if (docIsTech) return false

            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            val docGenSeriesSet = extractAllGeneralSeries(docGrade, "$docTitle $docCategory")

            if (userGenSeries != null && docGenSeriesSet.isNotEmpty() && userGenSeries !in docGenSeriesSet) {
                return false
            }
        }

        // 2. Correspondance par niveau ou cycle unifié
        val userCycles = extractAllCycleGroups(userGrade, userSeries)
        val docCycles = extractAllCycleGroups(docGrade, "$docTitle $docCategory")
        if (userCycles.any { it in docCycles }) {
            return true
        }

        if (userLevel != null && docLevels.isNotEmpty()) {
            if (userLevel in docLevels) return true
            if (userIsTech && docLevels.any { docLevel ->
                    (userLevel == "2nde" && docLevel in setOf("bep", "cap", "bac_pro")) ||
                        (docLevel == "2nde" && userLevel in setOf("bep", "cap", "bac_pro")) ||
                        (userLevel == "tle" && docLevel in setOf("bep", "bac_pro")) ||
                        (userLevel == "bac_pro" && docLevel in setOf("bep", "tle", "1ere"))
                }
            ) {
                return true
            }
            return false
        }

        return d.contains(normalizeGrade(userGrade)) || normalizeGrade(userGrade).contains(d)
    }

    /**
     * Calcule un score de pertinence pour classer les documents recommandés.
     */
    fun calculateRelevanceScore(
        doc: DocumentEntity,
        userGrade: String?,
        userSeries: String?,
        preferredSubjects: List<String>
    ): Int {
        var score = 0
        val userLevel = extractBaseLevel(userGrade)
        val docLevels = extractAllBaseLevels(doc.gradeLevel).ifEmpty {
            inferGradeLevel(doc)?.let { setOf(it) } ?: emptySet()
        }
        val userCycles = extractAllCycleGroups(userGrade, userSeries)
        val docCycles = extractAllCycleGroups(doc.gradeLevel, "${doc.title} ${doc.category}")
        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)

        // Correspondance exacte de la classe (gère aussi les multi-classes "Terminale C • Terminale D")
        val normUser = userGrade?.let { normalizeGrade(it) } ?: ""
        val normDocSegments = doc.gradeLevel.split(SEGMENT_SPLIT_REGEX).map { normalizeGrade(it) }.filter { it.isNotBlank() }
        val exactSegmentMatch = normUser.isNotBlank() && normDocSegments.any { seg ->
            seg == normUser || (normUser.length >= 2 && seg.contains(normUser))
        }
        if (exactSegmentMatch) {
            score += 90
        } else if (userLevel != null && userLevel in docLevels) {
            score += 65
        } else if (userCycles.any { it in docCycles }) {
            score += 45
        }

        // Bonus pour documents utiles adaptés
        if (isUsefulDocument(doc) && isUsefulDocumentSuitableForGrade(doc, userGrade)) {
            score += 35
        }

        // Correspondance de la filière (mono et multi-séries)
        val userGenSeries = extractGeneralSeries(userGrade, userSeries)
        val isLiterary = userGenSeries == "A" || (userSeries ?: "").contains("littéraire", ignoreCase = true) || (userSeries ?: "").contains("litteraire", ignoreCase = true)
        val isScientific = userGenSeries in listOf("C", "D") || (userSeries ?: "").contains("scientifique", ignoreCase = true)

        if (userIsTech && docIsTech) {
            score += 40
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeriesSet = extractAllTechnicalSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userTechSeries != null && userTechSeries in docTechSeriesSet) {
                score += 50
            }
        } else if (!userIsTech && !docIsTech) {
            score += 30
            val docGenSeriesSet = extractAllGeneralSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userGenSeries != null && userGenSeries in docGenSeriesSet) {
                score += 40
            }
        }

        // Romans et littérature : recommandés en priorité aux élèves littéraires (Série A)
        val isRoman = doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.contains("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES

        if (isRoman) {
            if (isLiterary) {
                score += 35
            } else if (isScientific) {
                score -= 85
            } else {
                score -= 40
            }
        } else if (isScientific) {
            val sub = doc.subject.lowercase()
            if (sub.contains("svt") || sub.contains("math") || sub.contains("physique") || sub.contains("chimie")) {
                score += 45
            }
        }

        // Centres d'intérêt / matières préférées
        val subLower = doc.subject.lowercase()
        val normDocSub = EducationTaxonomy.normalizeSubjectName(doc.subject).lowercase()
        val titleLower = doc.title.lowercase()
        if (preferredSubjects.any { pref ->
                val normPref = EducationTaxonomy.normalizeSubjectName(pref).lowercase()
                subLower.contains(pref) || titleLower.contains(pref) || normDocSub == normPref
            }) {
            score += 35
        }

        // Priorité aux sujets d'examens, devoirs, exercices et annales officielles
        val isPracticeDoc = OfflinePackBuilder.isPracticeOrExamDoc(doc)
        if (isPracticeDoc) {
            score += 28
            val dayOfWeek = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)
            if (dayOfWeek == java.util.Calendar.SATURDAY || dayOfWeek == java.util.Calendar.SUNDAY) {
                score += 15
            }
        }
        val combinedExamText = "${doc.title} ${doc.category}"
        when {
            userLevel == "cm2" && combinedExamText.contains("CEP", ignoreCase = true) -> score += 30
            userLevel == "3e" && combinedExamText.contains("BEPC", ignoreCase = true) -> score += 30
            userLevel == "tle" && combinedExamText.contains("BAC", ignoreCase = true) -> score += 30
            userGrade?.contains("BEP", ignoreCase = true) == true && combinedExamText.contains("BEP", ignoreCase = true) -> score += 30
            userGrade?.contains("CAP", ignoreCase = true) == true && combinedExamText.contains("CAP", ignoreCase = true) -> score += 30
        }

        // Popularité et note
        score += (doc.rating * 5).toInt()
        score += minOf(doc.downloadCount, 20)

        return score
    }

    fun isUsefulDocument(doc: DocumentEntity): Boolean {
        val text = "${doc.title} ${doc.subject} ${doc.category} ${doc.gradeLevel} ${doc.contentKeywords}".lowercase()
        return text.contains("utile") || text.contains("utiles") ||
                doc.subject.equals("Document utile", ignoreCase = true) ||
                doc.category.equals("Utile", ignoreCase = true) ||
                doc.category.equals("Documents utiles", ignoreCase = true) ||
                doc.docType.equals("Document utile", ignoreCase = true)
    }

    fun isClassBelow2nde(grade: String?): Boolean {
        if (grade.isNullOrBlank()) return false
        val base = extractBaseLevel(grade) ?: return false
        return base in listOf("6e", "5e", "4e", "3e", "cm2", "cep", "cp1", "cp2", "ce1", "ce2", "cm1")
    }

    fun normalizeGrade(grade: String): String {
        if (grade.isBlank()) return ""
        synchronized(normGradeCache) {
            normGradeCache[grade]?.let { return it }
        }
        val normalized = grade.trim().lowercase()
            .replace("è", "e")
            .replace("é", "e")
            .replace("ê", "e")
            .replace("°", "")
            .replace("ème", "e")
            .replace("eme", "e")
            .replace("ère", "ere")
            .replace("ere", "e")
            .replace("1ère", "1e")
            .replace("1ere", "1e")
            .replace("1er", "1e")
        synchronized(normGradeCache) {
            normGradeCache[grade] = normalized
        }
        return normalized
    }

    /**
     * Formate de manière compacte les libellés multi-classes (ex: "Terminale • Terminale A • Terminale D...")
     * pour les badges de cartes et noms de fichiers sans déborder ni cacher la miniature.
     */
    fun formatCompactGradeBadge(rawGrade: String?): String {
        val trimmed = rawGrade?.trim().orEmpty()
        if (trimmed.isBlank()) return "Tous"

        val segments = trimmed.split(SEGMENT_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (segments.isEmpty()) return "Tous"
        if (segments.size == 1) {
            val single = segments.first()
            return if (single.length <= 20) single else single
                .replace("Terminale", "Tle", ignoreCase = true)
                .replace("Tous niveaux", "Tous", ignoreCase = true)
                .take(20)
                .trim()
        }

        val abbreviated = segments.map { seg ->
            seg.replace("Terminale ", "Tle ", ignoreCase = true)
                .replace("Terminale", "Tle", ignoreCase = true)
                .replace("Tous niveaux", "Tous", ignoreCase = true)
                .replace("Technique", "Tech", ignoreCase = true)
        }

        val tleCount = abbreviated.count { it.startsWith("Tle") }
        val compact = if (tleCount >= 3) {
            val series = abbreviated
                .filter { it.startsWith("Tle") }
                .map { it.removePrefix("Tle").trim() }
                .filter { it.isNotBlank() }
                .distinct()
            when {
                series.size >= 3 -> "Tle ${series.take(2).joinToString("/")} (+${abbreviated.size - 2})"
                series.isNotEmpty() -> "Tle ${series.joinToString("/")} (+${abbreviated.size - series.size})"
                else -> "Tle (+${abbreviated.size - 1})"
            }
        } else {
            val first = abbreviated[0]
            val second = abbreviated.getOrNull(1)
            val remaining = abbreviated.size - 2
            when {
                abbreviated.size == 2 && "$first • $second".length <= 18 -> "$first • $second"
                abbreviated.size > 2 -> "$first (+${abbreviated.size - 1})"
                else -> "$first (+1)"
            }
        }
        return compact.take(22).trim()
    }
}
