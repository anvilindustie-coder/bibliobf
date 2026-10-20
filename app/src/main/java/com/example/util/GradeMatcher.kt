package com.example.util

import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy

object GradeMatcher {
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
                combined.contains("g2") || combined.contains("bep") || combined.contains("cap") ||
                combined.contains("pro") || combined.contains("ab3") || combined.contains("industriel") ||
                combined.contains("commercial") || combined.contains("sti") || combined.contains("stt")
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
            cat.contains("bep") || cat.contains("cap") || cat.contains("f1") || cat.contains("f2") ||
            cat.contains("f3") || cat.contains("f4") || cat.contains("g1") || cat.contains("g2")
        ) return true

        if (g.contains("technique") || g.contains("pro") || g.contains("bep") || g.contains("cap") ||
            g.contains("f1") || g.contains("f2") || g.contains("f3") || g.contains("f4") ||
            g.contains("g1") || g.contains("g2")
        ) return true

        // 2. Matière explicitement technique
        if (EducationTaxonomy.TECHNICAL_SUBJECTS.any { sub.contains(it.lowercase()) }) return true

        // 3. Mots-clés de spécialités techniques burkinabè
        val techKeywords = listOf(
            "electrotechnique", "électrotechnique", "genie mecanique", "génie mécanique",
            "genie civil", "génie civil", "dessin technique", "construction mecanique",
            "electronique", "électronique", "comptabilite", "comptabilité", "mecanique auto",
            "mécanique auto", "topographie", "energies renouvelables", "énergies renouvelables",
            "schemas electriques", "schémas électriques", "bureau d'etude", "bureau d'étude",
            "rdm", "resistance des materiaux", "automatisme", "usinage", "chaudronnerie",
            "maconnerie", "maçonnerie", "secretariat", "secrétariat", "bureautique"
        )
        return techKeywords.any { combined.contains(it) }
    }

    /**
     * Extrait la série technique spécifique de l'élève ou du document (ex: "f1", "f2", "f3", "f4", "g1", "g2", "bep", "cap")
     */
    fun extractTechnicalSeries(gradeLevel: String?, seriesOrOption: String? = null): String? {
        val text = "${gradeLevel ?: ""} ${seriesOrOption ?: ""}".lowercase()
        return when {
            Regex("\\b(f1)\\b").containsMatchIn(text) || text.contains("génie mécanique") || text.contains("genie mecanique") -> "f1"
            Regex("\\b(f2)\\b").containsMatchIn(text) || text.contains("électronique") || text.contains("electronique") -> "f2"
            Regex("\\b(f3)\\b").containsMatchIn(text) || text.contains("électrotechnique") || text.contains("electrotechnique") -> "f3"
            Regex("\\b(f4)\\b").containsMatchIn(text) || text.contains("génie civil") || text.contains("genie civil") -> "f4"
            Regex("\\b(g1)\\b").containsMatchIn(text) || text.contains("secrétariat") || text.contains("secretariat") -> "g1"
            Regex("\\b(g2)\\b").containsMatchIn(text) || text.contains("comptabilité") || text.contains("comptabilite") -> "g2"
            Regex("\\b(bep)\\b").containsMatchIn(text) -> "bep"
            Regex("\\b(cap)\\b").containsMatchIn(text) -> "cap"
            Regex("\\b(ab3)\\b").containsMatchIn(text) -> "ab3"
            Regex("\\b(bac pro|pro)\\b").containsMatchIn(text) -> "pro"
            text.contains("technique") || text.contains("technologique") -> "technique"
            else -> null
        }
    }

    /**
     * Extrait la série de l'enseignement général (A, D, C)
     */
    fun extractGeneralSeries(gradeLevel: String?, seriesOrOption: String? = null): String? {
        val text = "${gradeLevel ?: ""} ${seriesOrOption ?: ""}".uppercase()
        return when {
            text.contains("SÉRIE A") || text.contains("SERIE A") || text.contains("TERM A") ||
            text.contains("TERMINALE A") || text.contains("1ÈRE A") || text.contains("1ERE A") ||
            text.contains("2NDE A") || text.contains("LITTÉRAIRE") || text.contains("LITTERAIRE") ||
            Regex("\\b(BAC A|SERIE A|SÉRIE A)\\b").containsMatchIn(text) || text.endsWith(" A") -> "A"

            text.contains("SÉRIE D") || text.contains("SERIE D") || text.contains("TERM D") ||
            text.contains("TERMINALE D") || text.contains("1ÈRE D") || text.contains("1ERE D") ||
            text.contains("SCIENTIFIQUE D") || Regex("\\b(BAC D|SERIE D|SÉRIE D)\\b").containsMatchIn(text) ||
            text.endsWith(" D") -> "D"

            text.contains("SÉRIE C") || text.contains("SERIE C") || text.contains("TERM C") ||
            text.contains("TERMINALE C") || text.contains("1ÈRE C") || text.contains("1ERE C") ||
            text.contains("2NDE C") || text.contains("SCIENTIFIQUE C") ||
            Regex("\\b(BAC C|SERIE C|SÉRIE C)\\b").containsMatchIn(text) || text.endsWith(" C") -> "C"

            else -> null
        }
    }

    /**
     * Extrait le niveau d'étude fondamental (6e, 5e, 4e, 3e, 2nde, 1ere, tle, bep, cap)
     */
    fun extractBaseLevel(grade: String?): String? {
        if (grade.isNullOrBlank()) return null
        val g = normalizeGrade(grade)
        return when {
            Regex("\\b(6e|6eme|6|sixieme)\\b").containsMatchIn(g) || g.startsWith("6e") -> "6e"
            Regex("\\b(5e|5eme|5|cinquieme)\\b").containsMatchIn(g) || g.startsWith("5e") -> "5e"
            Regex("\\b(4e|4eme|4|quatrieme)\\b").containsMatchIn(g) || g.startsWith("4e") -> "4e"
            Regex("\\b(3e|3eme|3|troisieme|bepc)\\b").containsMatchIn(g) || g.startsWith("3e") -> "3e"
            Regex("\\b(2nde|2nd|2de|seconde)\\b").containsMatchIn(g) || g.startsWith("2nde") || g.startsWith("2nd") || g.startsWith("2de") -> "2nde"
            Regex("\\b(1ere|1e|premiere)\\b").containsMatchIn(g) || g.startsWith("1ere") || g.startsWith("1e") -> "1ere"
            Regex("\\b(tle|terminale|term|bac|baccalaureat)\\b").containsMatchIn(g) || g.startsWith("tle") || g.startsWith("terminale") -> "tle"
            Regex("\\b(bep)\\b").containsMatchIn(g) -> "bep"
            Regex("\\b(cap)\\b").containsMatchIn(g) -> "cap"
            Regex("\\b(cm2|cepe|cep)\\b").containsMatchIn(g) -> "cm2"
            else -> null
        }
    }

    /**
     * Vérification de correspondance avec prise en charge complète du document complet
     */
    fun matchesGrade(doc: DocumentEntity, userGrade: String?, userSeries: String? = null): Boolean {
        return isGradeStrictlyMatching(doc, userGrade, userSeries)
    }

    /**
     * Règle absolue : Le document DOIT impérativement appartenir à la classe de l'élève.
     * Une épreuve ou un cours de 3e ne doit JAMAIS apparaître pour un élève de Terminale,
     * et un document de Terminale ne doit JAMAIS apparaître pour un élève de 3e ou 6e.
     * De plus, la filière technique et générale sont strictement cloisonnées.
     */
    fun isGradeStrictlyMatching(
        doc: DocumentEntity,
        userGrade: String?,
        userSeries: String? = null
    ): Boolean {
        if (userGrade.isNullOrBlank()) return true

        // 1. Documents universels (ex: Romans littéraires au programme national, tous niveaux)
        val docGradeNorm = normalizeGrade(doc.gradeLevel)
        val isUniversalDoc = docGradeNorm.contains("tous") || docGradeNorm.contains("toutes") ||
                docGradeNorm.contains("tous niveaux") || docGradeNorm.contains("national")

        // Documents utiles : Ne pas suggérer aux classes en-dessous de la 2nde (6e, 5e, 4e, 3e...)
        if (isUsefulDocument(doc)) {
            if (isClassBelow2nde(userGrade)) {
                return false
            }
            return true
        }

        if (isUniversalDoc) {
            val isRoman = doc.docType.equals("Roman", ignoreCase = true) ||
                    doc.category.contains("Roman", ignoreCase = true) ||
                    doc.category in EducationTaxonomy.NOVEL_GENRES
            if (isRoman) return true
            // Si doc d'étude généraliste universel
            val userIsTech = isTechnicalStudent(userGrade, userSeries)
            if (!userIsTech && isTechnicalDocument(doc)) return false
            return true
        }

        val userLevel = extractBaseLevel(userGrade) ?: return false

        // Détection fine du niveau du document
        val docLevel = extractBaseLevel(doc.gradeLevel)
            ?: extractBaseLevel(doc.title)
            ?: extractBaseLevel(doc.category)
            ?: extractBaseLevel(doc.contentKeywords)

        // 2. Règle absolue de classe / niveau d'études
        if (docLevel != null) {
            if (userLevel != docLevel) {
                // Passerelle technique 2nde <-> BEP/CAP
                val isTechBridge = isTechnicalStudent(userGrade, userSeries) &&
                        ((userLevel == "2nde" && (docLevel == "bep" || docLevel == "cap")) ||
                         (userLevel == "tle" && docLevel == "bep"))
                if (!isTechBridge) {
                    return false
                }
            }
        } else {
            // Si le doc ne spécifie aucun niveau précis, on vérifie si le titre ou keywords mentionnent la classe
            val normUserGrade = normalizeGrade(userGrade)
            val combined = "${doc.title} ${doc.category} ${doc.contentKeywords}".lowercase()
            if (!combined.contains(normUserGrade) && !combined.contains(userLevel)) {
                return false
            }
        }

        // 3. Règle stricte de filière (Technique vs Générale)
        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)

        if (userIsTech) {
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeries = extractTechnicalSeries(doc.gradeLevel, "${doc.title} ${doc.category}")

            if (docIsTech) {
                if (userTechSeries != null && docTechSeries != null) {
                    if (userTechSeries != docTechSeries && userTechSeries != "technique" && docTechSeries != "technique") {
                        return false
                    }
                }
            } else {
                // Pour un élève technique, un doc général n'est admis que s'il s'agit d'une matière du tronc commun
                val sub = doc.subject.lowercase()
                val isCoreSubject = sub.contains("math") || sub.contains("fran") || sub.contains("anglais") ||
                        sub.contains("histoire") || sub.contains("philo") || sub.contains("physique")
                if (!isCoreSubject) return false
            }
        } else {
            // Un élève de l'enseignement général ne doit JAMAIS recevoir de documents techniques spécialisés
            if (docIsTech) return false

            // Au Lycée Général : Séries A vs Séries Scientifiques (D / C)
            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            if (userGenSeries != null) {
                val combinedDoc = "${doc.gradeLevel} ${doc.title} ${doc.category}".uppercase()
                if (userGenSeries == "A") {
                    val isForD = combinedDoc.contains("BAC D") || combinedDoc.contains("SÉRIE D") ||
                            combinedDoc.contains("SERIE D") || combinedDoc.contains("1ÈRE D") ||
                            combinedDoc.contains("TERMINALE D")
                    val isForC = combinedDoc.contains("BAC C") || combinedDoc.contains("SÉRIE C") ||
                            combinedDoc.contains("SERIE C") || combinedDoc.contains("1ÈRE C") ||
                            combinedDoc.contains("TERMINALE C")
                    if ((isForD || isForC) && !combinedDoc.contains("SÉRIE A") &&
                        !combinedDoc.contains("SERIES A") && !combinedDoc.contains("SÉRIES A")) {
                        return false
                    }
                } else if (userGenSeries == "D") {
                    val isForA = combinedDoc.contains("BAC A") || combinedDoc.contains("SÉRIE A") ||
                            combinedDoc.contains("SERIE A") || combinedDoc.contains("1ÈRE A") ||
                            combinedDoc.contains("TERMINALE A")
                    val isForC = (combinedDoc.contains("BAC C") || combinedDoc.contains("SÉRIE C") ||
                            combinedDoc.contains("SERIE C")) && !combinedDoc.contains("SÉRIE D")
                    if (isForA && !combinedDoc.contains("SÉRIE D") && !combinedDoc.contains("SERIES D") &&
                        !combinedDoc.contains("SÉRIES D")) {
                        return false
                    }
                } else if (userGenSeries == "C") {
                    val isForA = combinedDoc.contains("BAC A") || combinedDoc.contains("SÉRIE A") ||
                            combinedDoc.contains("SERIE A")
                    if (isForA && !combinedDoc.contains("SÉRIE C") && !combinedDoc.contains("SÉRIES C")) {
                        return false
                    }
                }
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
        val docLevel = extractBaseLevel(docGrade)

        // 1. Distinction stricte Technique vs Générale
        if (userIsTech) {
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeries = extractTechnicalSeries(docGrade, "$docTitle $docCategory")

            if (docIsTech) {
                // Si les deux ont une série précise (ex: F3 vs F1 ou G2), ils doivent correspondre
                if (userTechSeries != null && docTechSeries != null) {
                    if (userTechSeries != docTechSeries && userTechSeries != "technique" && docTechSeries != "technique") {
                        return false
                    }
                }
            } else {
                val sub = (docSubject ?: "").lowercase()
                val isCoreSubject = sub.contains("math") || sub.contains("fran") || sub.contains("anglais") ||
                        sub.contains("histoire") || sub.contains("philo") || sub.contains("physique")
                if (!isCoreSubject) return false
            }
        } else {
            if (docIsTech) return false

            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            val docGenSeries = extractGeneralSeries(docGrade, "$docTitle $docCategory")

            if (userGenSeries != null && docGenSeries != null && userGenSeries != docGenSeries) {
                return false
            }
        }

        // 2. Correspondance stricte de la classe / niveau scolaire
        if (userLevel != null && docLevel != null) {
            if (userLevel == docLevel) return true
            if (userIsTech && ((userLevel == "2nde" && (docLevel == "bep" || docLevel == "cap")) ||
                        (docLevel == "2nde" && (userLevel == "bep" || userLevel == "cap")) ||
                        (userLevel == "tle" && docLevel == "bep"))) {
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
        val docLevel = extractBaseLevel(doc.gradeLevel)
        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)

        // Correspondance exacte du niveau
        if (userLevel != null && docLevel != null && userLevel == docLevel) {
            score += 50
        }

        // Correspondance de la filière
        if (userIsTech && docIsTech) {
            score += 40
            val userTechSeries = extractTechnicalSeries(userGrade, userSeries)
            val docTechSeries = extractTechnicalSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userTechSeries != null && docTechSeries == userTechSeries) {
                score += 50 // Match parfait de série technique (ex: F3 pour élève F3)
            }
        } else if (!userIsTech && !docIsTech) {
            score += 30
            val userGenSeries = extractGeneralSeries(userGrade, userSeries)
            val docGenSeries = extractGeneralSeries(doc.gradeLevel, "${doc.title} ${doc.category}")
            if (userGenSeries != null && docGenSeries == userGenSeries) {
                score += 40 // Match parfait de série générale (ex: Série A ou Série D)
            }
        }

        // Centres d'intérêt / matières préférées
        val subLower = doc.subject.lowercase()
        val titleLower = doc.title.lowercase()
        if (preferredSubjects.any { subLower.contains(it) || titleLower.contains(it) }) {
            score += 35
        }

        // Priorité aux sujets d'examens et annales officielles selon l'examen préparé
        if (userLevel == "3e" && (doc.title.contains("BEPC", ignoreCase = true) || doc.category.contains("BEPC", ignoreCase = true))) {
            score += 30
        } else if (userLevel == "tle" && (doc.title.contains("BAC", ignoreCase = true) || doc.category.contains("BAC", ignoreCase = true))) {
            score += 30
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
        return grade.trim().lowercase()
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
    }
}
