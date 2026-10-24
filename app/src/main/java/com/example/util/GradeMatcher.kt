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
            Regex("\\b(6e|6eme|sixieme)\\b").containsMatchIn(g) || g.startsWith("6e") || g.contains("classe de 6") -> "6e"
            Regex("\\b(5e|5eme|cinquieme)\\b").containsMatchIn(g) || g.startsWith("5e") || g.contains("classe de 5") -> "5e"
            Regex("\\b(4e|4eme|quatrieme)\\b").containsMatchIn(g) || g.startsWith("4e") || g.contains("classe de 4") -> "4e"
            Regex("\\b(3e|3eme|troisieme|bepc)\\b").containsMatchIn(g) || g.startsWith("3e") || g.contains("classe de 3") -> "3e"
            Regex("\\b(2nde|2nd|2de|seconde)\\b").containsMatchIn(g) || g.startsWith("2nde") || g.startsWith("2nd") || g.startsWith("2de") || g.contains("classe de 2") -> "2nde"
            Regex("\\b(1ere|1e|premiere)\\b").containsMatchIn(g) || g.startsWith("1ere") || g.startsWith("1e") || g.contains("classe de 1") -> "1ere"
            Regex("\\b(tle|terminale|term|bac|baccalaureat)\\b").containsMatchIn(g) || g.startsWith("tle") || g.startsWith("terminale") || g.contains("classe de t") -> "tle"
            Regex("\\b(bep)\\b").containsMatchIn(g) -> "bep"
            Regex("\\b(cap)\\b").containsMatchIn(g) -> "cap"
            Regex("\\b(cm2|cepe|cep)\\b").containsMatchIn(g) -> "cm2"
            else -> null
        }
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
            text.contains("6e") || text.contains("6ème") || text.contains("6eme") || text.contains("sixième") || text.contains("sixieme") || text.contains("classe de 6") -> "6e"
            text.contains("5e") || text.contains("5ème") || text.contains("5eme") || text.contains("cinquième") || text.contains("cinquieme") || text.contains("classe de 5") -> "5e"
            text.contains("4e") || text.contains("4ème") || text.contains("4eme") || text.contains("quatrième") || text.contains("quatrieme") || text.contains("classe de 4") -> "4e"
            text.contains("3e") || text.contains("3ème") || text.contains("3eme") || text.contains("troisième") || text.contains("troisieme") || text.contains("bepc") || text.contains("classe de 3") -> "3e"
            text.contains("2nde") || text.contains("seconde") || text.contains("2de") || text.contains("classe de 2") -> "2nde"
            text.contains("1ère") || text.contains("1ere") || text.contains("première") || text.contains("premiere") || text.contains("classe de 1") -> "1ere"
            text.contains("terminale") || text.contains("tle") || text.contains("baccalauréat") || text.contains("baccalaureat") || text.contains("bac ") || text.endsWith("bac") || text.contains("philo") -> "tle"
            text.contains("bep") -> "bep"
            text.contains("cap") -> "cap"
            text.contains("cm2") || text.contains("cep") -> "cm2"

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

        val docLevel = inferGradeLevel(doc)
        if (docLevel != null) {
            if (docLevel == userLevel) return true
            // Si le doc convient au cycle collège en général
            if (userLevel in listOf("6e", "5e", "4e", "3e") && docLevel in listOf("6e", "5e", "4e", "3e")) {
                return true
            }
            // Si le doc est pour le lycée et l'élève est au collège
            if (userLevel in listOf("6e", "5e", "4e", "3e") && docLevel in listOf("2nde", "1ere", "tle")) {
                return false
            }
            // Si le doc est pour le collège et l'élève est au lycée
            if (userLevel in listOf("2nde", "1ere", "tle") && docLevel in listOf("6e", "5e", "4e", "3e")) {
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
     * Règle absolue : Le document DOIT impérativement être adapté à la classe de l'élève.
     * Un document de Terminale ne doit pas apparaître pour un élève de 6e ou 3e.
     * Pour les 6e, tous les types de documents (devoirs, cours, exercices, romans, fiches utiles)
     * adaptés à la 6e ou au collège sont proposés.
     */
    fun isGradeStrictlyMatching(
        doc: DocumentEntity,
        userGrade: String?,
        userSeries: String? = null
    ): Boolean {
        if (userGrade.isNullOrBlank()) return true

        // 1. Documents utiles : analyse intelligente du titre et de la pertinence pour la classe
        if (isUsefulDocument(doc)) {
            return isUsefulDocumentSuitableForGrade(doc, userGrade)
        }

        // 2. Romans et littérature générale
        val docGradeNorm = normalizeGrade(doc.gradeLevel)
        val isRoman = doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.contains("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES

        if (isRoman) {
            val docLevel = inferGradeLevel(doc)
            val userLevel = extractBaseLevel(userGrade)
            // Si le roman a un niveau strict explicite (ex: roman philosophique Terminale)
            if (docLevel != null && userLevel != null) {
                if (userLevel in listOf("6e", "5e") && docLevel in listOf("tle", "1ere")) {
                    return false
                }
            }
            return true
        }

        val userLevel = extractBaseLevel(userGrade) ?: return true

        // 3. Détection intelligente du niveau du document
        val docLevel = inferGradeLevel(doc)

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
            // Si aucun niveau n'est détecté, vérifier qu'il ne contient pas d'indices d'un autre cycle
            val text = "${doc.title} ${doc.category} ${doc.contentKeywords}".lowercase()
            val isLyceeKeywords = text.contains("bac") || text.contains("terminale") ||
                    text.contains("philosophie") || text.contains("1ère") || text.contains("1ere") ||
                    text.contains("seconde") || text.contains("2nde")

            if (userLevel in listOf("6e", "5e", "4e", "3e") && isLyceeKeywords) {
                return false
            }

            val isCollegeKeywords = text.contains("bepc") || text.contains("6e") ||
                    text.contains("5e") || text.contains("4e") || text.contains("3e")

            if (userLevel in listOf("2nde", "1ere", "tle") && isCollegeKeywords && !text.contains("tous")) {
                return false
            }
        }

        // 4. Règle stricte de filière (Technique vs Générale)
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
                val sub = doc.subject.lowercase()
                val isCoreSubject = sub.contains("math") || sub.contains("fran") || sub.contains("anglais") ||
                        sub.contains("histoire") || sub.contains("philo") || sub.contains("physique")
                if (!isCoreSubject) return false
            }
        } else {
            if (docIsTech) return false
        }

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
        val docLevel = inferGradeLevel(doc)
        val userIsTech = isTechnicalStudent(userGrade, userSeries)
        val docIsTech = isTechnicalDocument(doc)

        // Correspondance exacte du niveau
        if (userLevel != null && docLevel != null && userLevel == docLevel) {
            score += 60
        }

        // Bonus pour documents utiles adaptés
        if (isUsefulDocument(doc) && isUsefulDocumentSuitableForGrade(doc, userGrade)) {
            score += 35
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
