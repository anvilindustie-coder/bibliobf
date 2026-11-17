package com.example.data.model

data class UserStats(
    val documentsReadCount: Int = 0,
    val documentsDownloadedCount: Int = 0,
    val documentsPublishedCount: Int = 0,
    val ratingsGivenCount: Int = 0,
    val pagesReadCount: Int = 0,
    val readingTimeMinutes: Int = 0,
    val favoritesCount: Int = 0,
    val activeStreakDays: Int = 0,
    val readingDaysTotal: Int = 0,
    val weeklyGoalProgressPages: Int = 0,
    val weeklyGoalTargetPages: Int = 30,
    val motivationalMessage: String = "Bienvenue sur Bibliobf ! Commence ta première lecture aujourd'hui.",
    val corisBalance: Int = 10,
    val totalXp: Int = 0,
    val seasonXp: Int = 0,
    val currentLevel: Int = 1,
    val levelTitle: String = "DÉBUTANT",
    val nextLevelThreshold: Int = 1000,
    val userRankInLeague: Int = 1,
    val totalLeagueUsers: Int = 1,
    val sharesCount: Int = 0
)

data class LeaguePlayerSummary(
    val rank: Int,
    val userId: String,
    val fullName: String,
    val gradeLevel: String = "",
    val seriesOrOption: String = "",
    val schoolName: String = "",
    val city: String = "Ouagadougou",
    val xp: Int = 0,
    val profilePhotoUri: String? = null,
    val isCurrentUser: Boolean = false,
    val isPromoted: Boolean = false,
    val isRelegated: Boolean = false
)

data class LeagueLeaderboardData(
    val leagueName: String = "Ligue des Candidats",
    val currentTier: Int = 1, // T1 to T8
    val userRank: Int = 1,
    val totalUsers: Int = 1,
    val userWeeklyXp: Int = 0,
    val timeRemainingText: String = "3j 6h",
    val players: List<LeaguePlayerSummary> = emptyList()
)

data class DayActivityStats(
    val dayKey: String, // e.g. "2026-09-27"
    val dayName: String, // "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"
    val dateLabel: String, // "27 Sept"
    val minutesSpent: Int, // Temps en minutes
    val docsReadCount: Int, // Nombre de docs consultés
    val isToday: Boolean,
    val isPeak: Boolean = false, // Jour de pic d'activité de la semaine
    val quizzesCompleted: Int = 0,
    val flashcardsReviewed: Int = 0
)

object SecretQuestionCatalog {
    val PREDEFINED_QUESTIONS = listOf(
        "Quel est le nom de votre école primaire ?",
        "Dans quelle ville ou village êtes-vous né(e) ?",
        "Quel est votre plat préféré ?",
        "Quel est le prénom de votre meilleur(e) ami(e) ?",
        "Quelle est votre matière scolaire préférée ?",
        "Quel est le nom de votre premier animal ou surnom d'enfance ?"
    )
}

data class AdminOverviewStats(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val totalDocuments: Int = 0,
    val totalPublishedByUser: Int = 0,
    val totalDownloads: Int = 0,
    val totalReads: Int = 0,
    val totalTimeSpentSeconds: Long = 0L,
    val pendingReportsCount: Int = 0,
    val uncertainClassificationCount: Int = 0,
    val hiddenDocumentsCount: Int = 0
)

data class AdminUserSummary(
    val user: UserEntity,
    val totalReadingTimeSeconds: Int = 0,
    val readDocumentsCount: Int = 0,
    val downloadsCount: Int = 0,
    val uploadsCount: Int = 0,
    val sharesCount: Int = 0,
    val lastActiveTimestamp: Long = 0L
) {
    val activityScore: Int
        get() = (totalReadingTimeSeconds / 60) * 2 + (readDocumentsCount * 5) + (uploadsCount * 25) + (downloadsCount * 3) + (sharesCount * 4)
}

data class AdminBatchPdfItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val originalFileName: String,
    val fileBytes: ByteArray = ByteArray(0),
    val sourceUri: android.net.Uri? = null,
    var title: String,
    var subject: String,
    var gradeLevel: String,
    var docType: String,
    var category: String,
    var year: Int,
    var description: String = "",
    val pageCount: Int = 1,
    val fileSizeFormatted: String = "1.5 Mo",
    var author: String = "Mhd Sissaogo"
)

data class SearchFilter(
    val query: String = "",
    val gradeLevel: String? = null, // e.g. "3e", null = All
    val subject: String? = null, // e.g. "Mathématiques", null = All
    val docType: String? = null, // "Sujet", "Corrigé", "Cours", "Exercices", "Devoir", "Fiche", null = All
    val category: String? = null, // "BEPC", "BAC", null = All
    val year: Int? = null,
    val sortBy: SortOption = SortOption.POPULAR
)

enum class SortOption {
    RECENT,
    POPULAR,
    TOP_RATED,
    DOWNLOADS
}

data class PdfPageContent(
    val pageNumber: Int,
    val sectionHeader: String,
    val title: String,
    val textBody: String,
    val exercises: List<PdfExercise> = emptyList(),
    val notesFooter: String = ""
)

data class PdfExercise(
    val number: String,
    val points: String,
    val instructions: String,
    val questions: List<String> = emptyList(),
    val solutionPreview: String? = null
)

// Pre-defined Burkina Faso Education Taxonomy
object EducationTaxonomy {
    val GRADE_LEVELS = listOf(
        "6e", "5e", "4e", "3e",
        "2nde A", "2nde C", "2nde Technique", "2nde AB3",
        "1ère A", "1ère D", "1ère C", "1ère F1", "1ère F2", "1ère F3", "1ère F4", "1ère G1", "1ère G2", "1ère Technique",
        "Terminale A", "Terminale D", "Terminale C", "Terminale F1", "Terminale F2", "Terminale F3", "Terminale F4", "Terminale G1", "Terminale G2", "Terminale Technique",
        "BAC Général",
        "BEP 1", "BEP 2", "BEP 3",
        "CAP 1", "CAP 2", "CAP 3",
        "Bac Pro 1", "Bac Pro 2",
        "BTS 1", "BTS 2", "Licence"
    )

    val TECHNICAL_SERIES = listOf(
        "Électrotechnique / Énergie (F3 / BEP / Bac Pro)",
        "Électronique & Systèmes (F2 / BEP / Bac Pro)",
        "Série F1 (Génie Mécanique / Construction)",
        "Série F4 (Génie Civil / Bâtiment)",
        "Série G1 (Secrétariat & Bureautique)",
        "Série G2 (Comptabilité & Gestion)",
        "Mécanique Automobile (BEP / CAP / Bac Pro)",
        "Enseignement Technique (Tronc commun)"
    )

    val GENERAL_SERIES = listOf(
        "Enseignement Général",
        "Série A (Littéraire)",
        "Série D (Scientifique)",
        "Série C (Maths & Sciences)"
    )

    val ALL_SERIES_OPTIONS = GENERAL_SERIES + TECHNICAL_SERIES

    val GENERAL_SUBJECTS = listOf(
        "Mathématiques (MTHS)",
        "Français (FR)",
        "Physique-Chimie (PC)",
        "SVT (Sciences de la Vie et de la Terre)",
        "Histoire-Géographie (HG)",
        "Anglais (ANG)",
        "Philosophie",
        "Allemand",
        "Éducation Civique (EC)",
        "Économie",
        "Informatique",
        "EPS"
    )

    val TECHNICAL_SUBJECTS = listOf(
        "Électrotechnique",
        "Schéma / Auto",
        "Technologie",
        "Dessin industriel",
        "Projet",
        "TP Mesures & Essais",
        "TP Câblage Électrique",
        "TP Câblage Électronique",
        "Droit",
        "Gestion",
        "Construction & Génie Mécanique",
        "Mécanique Automobile",
        "Génie Civil & Bâtiment",
        "Topographie & Travaux Publics",
        "Électronique & Systèmes",
        "Comptabilité & Finance",
        "Secrétariat & Bureautique",
        "Économie d'Entreprise",
        "Énergies Renouvelables"
    )

    val SUBJECTS = (TECHNICAL_SUBJECTS + GENERAL_SUBJECTS).distinct()

    fun getSeriesOptionsForGrade(grade: String?): List<String> {
        val g = (grade ?: "").trim().lowercase()
        return when {
            g.contains("f3") -> listOf("Électrotechnique / Énergie (F3 / BEP / Bac Pro)") + TECHNICAL_SERIES
            g.contains("f2") -> listOf("Électronique & Systèmes (F2 / BEP / Bac Pro)") + TECHNICAL_SERIES
            g.contains("f1") -> listOf("Série F1 (Génie Mécanique / Construction)") + TECHNICAL_SERIES
            g.contains("f4") -> listOf("Série F4 (Génie Civil / Bâtiment)") + TECHNICAL_SERIES
            g.contains("g1") || g.contains("ab3") -> listOf("Série G1 (Secrétariat & Bureautique)") + TECHNICAL_SERIES
            g.contains("g2") -> listOf("Série G2 (Comptabilité & Gestion)") + TECHNICAL_SERIES
            g.contains("bac pro") || g.contains("bep") || g.contains("cap") || g.contains("technique") || g.contains("bts") ->
                TECHNICAL_SERIES.distinct()
            g in listOf("6e", "5e", "4e", "3e") -> listOf("Enseignement Général")
            g.endsWith(" a") || g.contains("2nde a") || g.contains("1ère a") || g.contains("terminale a") ->
                listOf("Série A (Littéraire)", "Enseignement Général")
            g.endsWith(" d") || g.contains("1ère d") || g.contains("terminale d") ->
                listOf("Série D (Scientifique)", "Enseignement Général")
            g.endsWith(" c") || g.contains("2nde c") || g.contains("1ère c") || g.contains("terminale c") ->
                listOf("Série C (Maths & Sciences)", "Enseignement Général")
            else -> GENERAL_SERIES
        }.distinct()
    }

    fun inferDefaultSeriesForGrade(grade: String?): String {
        return getSeriesOptionsForGrade(grade).firstOrNull() ?: "Enseignement Général"
    }

    /**
     * Retourne exactement les matières adaptées à la classe et à la série/option de l'élève.
     */
    fun getSubjectsForProfile(gradeLevel: String?, seriesOrOption: String?): List<String> {
        val g = (gradeLevel ?: "").lowercase()
        val s = (seriesOrOption ?: "").lowercase()
        val combined = "$g $s"

        val isTech = combined.contains("technique") || combined.contains("pro") ||
            (combined.contains("bep") && !combined.contains("bepc")) ||
            combined.contains("cap") || combined.contains("bts") || combined.contains("ab3") ||
            combined.contains("f1") || combined.contains("f2") || combined.contains("f3") ||
            combined.contains("f4") || combined.contains("g1") || combined.contains("g2") ||
            combined.contains("électro") || combined.contains("electro") ||
            combined.contains("mécanique") || combined.contains("mecanique") ||
            combined.contains("génie civil") || combined.contains("genie civil") ||
            combined.contains("comptabil") || combined.contains("secrétariat") || combined.contains("secretariat")

        if (isTech) {
            val commonTech = listOf(
                "Mathématiques (MTHS)",
                "Physique-Chimie (PC)",
                "Français (FR)",
                "Anglais (ANG)",
                "Histoire-Géographie (HG)",
                "Éducation Civique (EC)",
                "Informatique",
                "EPS"
            )
            val specialty: List<String> = when {
                combined.contains("f4") || combined.contains("génie civil") || combined.contains("genie civil") || combined.contains("bâtiment") || combined.contains("batiment") ->
                    listOf(
                        "Génie Civil & Bâtiment",
                        "Topographie & Travaux Publics",
                        "Dessin industriel",
                        "Technologie",
                        "Projet",
                        "Droit",
                        "Gestion"
                    )
                combined.contains("f1") || combined.contains("génie mécanique") || combined.contains("genie mecanique") || combined.contains("mécanique auto") || combined.contains("mecanique auto") ->
                    listOf(
                        "Construction & Génie Mécanique",
                        "Mécanique Automobile",
                        "Dessin industriel",
                        "Technologie",
                        "Projet",
                        "TP Mesures & Essais",
                        "Droit",
                        "Gestion"
                    )
                combined.contains("g1") || combined.contains("secrétariat") || combined.contains("secretariat") || combined.contains("bureautique") || combined.contains("ab3") ->
                    listOf(
                        "Secrétariat & Bureautique",
                        "Gestion",
                        "Droit",
                        "Économie d'Entreprise",
                        "Projet"
                    )
                combined.contains("g2") || combined.contains("comptabil") ->
                    listOf(
                        "Comptabilité & Finance",
                        "Gestion",
                        "Droit",
                        "Économie d'Entreprise",
                        "Projet"
                    )
                combined.contains("f2") || combined.contains("électronique") || combined.contains("electronique") ->
                    listOf(
                        "Électronique & Systèmes",
                        "Schéma / Auto",
                        "Électrotechnique",
                        "Technologie",
                        "Dessin industriel",
                        "Projet",
                        "TP Mesures & Essais",
                        "TP Câblage Électronique",
                        "TP Câblage Électrique",
                        "Droit",
                        "Gestion"
                    )
                else -> // Électrotechnique / F3 / Énergie / Bac Pro 1 & 2 / BEP par défaut
                    listOf(
                        "Électrotechnique",
                        "Schéma / Auto",
                        "Technologie",
                        "Dessin industriel",
                        "Projet",
                        "TP Mesures & Essais",
                        "TP Câblage Électrique",
                        "TP Câblage Électronique",
                        "Droit",
                        "Gestion"
                    )
            }
            return if (combined.contains("g1") || combined.contains("g2") || combined.contains("secrétariat") || combined.contains("comptabil")) {
                (specialty + commonTech.filter { it != "Physique-Chimie (PC)" }).distinct()
            } else {
                (specialty + commonTech).distinct()
            }
        }

        // Enseignement Général
        return when {
            g in listOf("6e", "5e", "4e", "3e") -> listOf(
                "Mathématiques (MTHS)",
                "Français (FR)",
                "SVT (Sciences de la Vie et de la Terre)",
                "Physique-Chimie (PC)",
                "Histoire-Géographie (HG)",
                "Anglais (ANG)",
                "Allemand",
                "Éducation Civique (EC)",
                "Informatique",
                "EPS"
            )
            combined.contains("série a") || combined.contains("serie a") || combined.contains("littéraire") || g.endsWith(" a") -> listOf(
                "Français (FR)",
                "Philosophie",
                "Histoire-Géographie (HG)",
                "Anglais (ANG)",
                "Allemand",
                "Mathématiques (MTHS)",
                "SVT (Sciences de la Vie et de la Terre)",
                "Éducation Civique (EC)",
                "Informatique",
                "EPS"
            )
            combined.contains("série c") || combined.contains("serie c") || combined.contains("série d") || combined.contains("serie d") ||
                combined.contains("scientifique") || g.endsWith(" c") || g.endsWith(" d") -> listOf(
                "Mathématiques (MTHS)",
                "Physique-Chimie (PC)",
                "SVT (Sciences de la Vie et de la Terre)",
                "Français (FR)",
                "Philosophie",
                "Histoire-Géographie (HG)",
                "Anglais (ANG)",
                "Informatique",
                "EPS"
            )
            else -> GENERAL_SUBJECTS
        }
    }

    fun normalizeSubjectName(raw: String): String {
        val trimmed = raw.trim()
        return when (trimmed.lowercase()) {
            "mathématiques", "mathematiques", "maths", "math", "mths", "mathématiques (mths)" -> "Mathématiques (MTHS)"
            "français", "francais", "fr", "français (fr)" -> "Français (FR)"
            "physique-chimie", "physique chimie", "pc", "physique-chimie (pc)", "physique chimie (pc)" -> "Physique-Chimie (PC)"
            "histoire-géographie", "histoire-geographie", "histoire géographie", "hg", "histoire-géographie (hg)" -> "Histoire-Géographie (HG)"
            "anglais", "ang", "anglais (ang)" -> "Anglais (ANG)"
            "éducation civique", "education civique", "ec", "éducation civique (ec)", "education civique (ec)" -> "Éducation Civique (EC)"
            "svt", "svt (sciences de la vie et de la terre)" -> "SVT (Sciences de la Vie et de la Terre)"
            "électrotechnique & schémas", "electrotechnique & schemas", "électrotechnique", "electrotechnique" -> "Électrotechnique"
            "schéma / auto", "schema / auto", "schéma", "schema", "schéma / automatisme" -> "Schéma / Auto"
            "dessin technique & dao", "dessin industriel", "dessin technique" -> "Dessin industriel"
            "mesures & essais", "mesures&essaie", "mesures et essais", "tp mesures & essais" -> "TP Mesures & Essais"
            "câblage électrique", "cablage electrique", "tp câblage électrique" -> "TP Câblage Électrique"
            "câblage électronique", "cablage electronique", "tp câblage électronique" -> "TP Câblage Électronique"
            "économie d'entreprise & droit", "droit" -> "Droit"
            "économie & gestion", "gestion" -> "Gestion"
            "secrétariat & communication", "secrétariat & bureautique" -> "Secrétariat & Bureautique"
            else -> trimmed
        }
    }

    fun subjectCode(name: String): String {
        return when (normalizeSubjectName(name)) {
            "Mathématiques (MTHS)" -> "MTHS"
            "Français (FR)" -> "FR"
            "Physique-Chimie (PC)" -> "PC"
            "Histoire-Géographie (HG)" -> "HG"
            "Anglais (ANG)" -> "ANG"
            "Éducation Civique (EC)" -> "EC"
            "SVT (Sciences de la Vie et de la Terre)" -> "SVT"
            "Électrotechnique" -> "ELEC"
            "Schéma / Auto" -> "SCHM"
            "Technologie" -> "TECH"
            "Dessin industriel" -> "DESS"
            "Projet" -> "PROJ"
            "TP Mesures & Essais" -> "TP-ME"
            "TP Câblage Électrique" -> "TP-EL"
            "TP Câblage Électronique" -> "TP-EC"
            "Droit" -> "DROIT"
            "Gestion" -> "GEST"
            "Informatique" -> "INFO"
            "EPS" -> "EPS"
            else -> name.take(4).uppercase()
        }
    }

    val DOC_TYPES = listOf(
        "Sujet d'examen",
        "Corrigé détaillé",
        "Cours complet",
        "Exercices & Devoirs",
        "Examen Blanc",
        "Fiche de révision",
        "Livre scolaire"
    )

    val EXAM_CATEGORIES = listOf(
        "BEPC",
        "BAC Général",
        "BAC Technologique",
        "BAC Professionnel",
        "BEP",
        "CAP",
        "BTS",
        "Composition",
        "Concours Directs"
    )

    val NOVEL_GENRES = listOf(
        "Tous genres",
        "Classique africain",
        "Roman burkinabè",
        "Aventure & Action",
        "Drame & Société",
        "Policier & Enquête",
        "Romance & Jeunesse",
        "Contes & Légendes",
        "Science-Fiction & Fantastique",
        "Développement personnel",
        "Philosophie & Pensée",
        "Poésie & Théâtre"
    )
}
