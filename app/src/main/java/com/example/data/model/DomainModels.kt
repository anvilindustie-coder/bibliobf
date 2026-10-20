package com.example.data.model

data class UserStats(
    val documentsReadCount: Int = 0,
    val documentsDownloadedCount: Int = 0,
    val documentsPublishedCount: Int = 0,
    val ratingsGivenCount: Int = 0,
    val pagesReadCount: Int = 0,
    val readingTimeMinutes: Int = 0,
    val favoritesCount: Int = 0,
    val activeStreakDays: Int = 1,
    val readingDaysTotal: Int = 1,
    val weeklyGoalProgressPages: Int = 0,
    val weeklyGoalTargetPages: Int = 30,
    val motivationalMessage: String = "Bienvenue sur Bibliobf ! Commence ta première lecture aujourd'hui."
)

data class DayActivityStats(
    val dayKey: String, // e.g. "2026-09-27"
    val dayName: String, // "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"
    val dateLabel: String, // "27 Sept"
    val minutesSpent: Int, // Temps en minutes
    val docsReadCount: Int, // Nombre de docs consultés
    val isToday: Boolean,
    val isPeak: Boolean = false // Jour de pic d'activité de la semaine
)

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
    val fileBytes: ByteArray,
    var title: String,
    var subject: String,
    var gradeLevel: String,
    var docType: String,
    var category: String,
    var year: Int,
    var description: String = "",
    val pageCount: Int = 1,
    val fileSizeFormatted: String = "1.5 Mo"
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
        "2nde A", "2nde C", "2nde Technique", "2nde Pro", "2nde AB3",
        "1ère A", "1ère D", "1ère C", "1ère F1", "1ère F2", "1ère F3", "1ère F4", "1ère G1", "1ère G2", "1ère Technique", "1ère Pro",
        "Terminale A", "Terminale D", "Terminale C", "Terminale F1", "Terminale F2", "Terminale F3", "Terminale F4", "Terminale G1", "Terminale G2", "Terminale Technique", "Terminale Pro",
        "BEP 1", "BEP 2",
        "CAP 1", "CAP 2", "CAP 3",
        "Bac Pro", "BTS 1", "BTS 2", "Licence"
    )

    val TECHNICAL_SERIES = listOf(
        "Série F1 (Génie Mécanique / Construction)",
        "Série F2 (Électronique)",
        "Série F3 (Électrotechnique / Énergie)",
        "Série F4 (Génie Civil / Bâtiment)",
        "Série G1 (Secrétariat & Bureautique)",
        "Série G2 (Comptabilité & Gestion)",
        "BEP Électrotechnique",
        "BEP Mécanique Automobile",
        "BEP Construction / Bâtiment",
        "BEP Comptabilité & Gestion",
        "CAP Mécanique / Électricité / Maçonnerie"
    )

    val SUBJECTS = listOf(
        "Mathématiques",
        "Français",
        "SVT (Sciences de la Vie et de la Terre)",
        "Physique-Chimie (PC)",
        "Histoire-Géographie",
        "Anglais",
        "Philosophie",
        "Allemand",
        "Économie & Gestion",
        "Informatique",
        "Éducation Civique",
        "Électrotechnique & Schémas",
        "Électronique & Systèmes",
        "Construction & Génie Mécanique",
        "Génie Civil & Bâtiment",
        "Dessin Technique & DAO",
        "Comptabilité & Finance",
        "Secrétariat & Communication",
        "Économie d'Entreprise & Droit",
        "Mécanique Automobile",
        "Topographie & Travaux Publics",
        "Énergies Renouvelables",
        "EPS"
    )

    val TECHNICAL_SUBJECTS = listOf(
        "Électrotechnique & Schémas",
        "Électronique & Systèmes",
        "Construction & Génie Mécanique",
        "Génie Civil & Bâtiment",
        "Dessin Technique & DAO",
        "Comptabilité & Finance",
        "Secrétariat & Communication",
        "Économie d'Entreprise & Droit",
        "Mécanique Automobile",
        "Topographie & Travaux Publics",
        "Énergies Renouvelables"
    )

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
