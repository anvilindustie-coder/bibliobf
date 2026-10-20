package com.example.util

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

data class PromotionProposal(
    val academicYearStart: Int,
    val academicYearLabel: String,
    val currentGrade: String,
    val proposedGrade: String,
    val proposedSeries: String,
    val alternatives: List<PromotionOption> = emptyList()
)

data class PromotionOption(
    val grade: String,
    val series: String,
    val label: String
)

object AcademicProgressionManager {

    private const val PREFS_NAME = "bibliobf_academic_progression"
    private const val KEY_LAST_PROMPTED_YEAR = "last_prompted_academic_year_"
    private const val KEY_LAST_CONFIRMED_YEAR = "last_confirmed_academic_year_"
    private const val KEY_DISMISSED_UNTIL = "promotion_dismissed_until_"

    /**
     * Determines the start year of the current Burkinabè academic year.
     * The school year runs from September/October (month index >= 8) of year Y to July/August of year Y+1.
     * Example: September 2026 to July 2027 is the academic year 2026-2027 (start year 2026).
     */
    fun getCurrentAcademicYearStart(calendar: Calendar = Calendar.getInstance()): Int {
        val month = calendar.get(Calendar.MONTH) // 0-based: JAN=0, SEP=8, OCT=9
        val year = calendar.get(Calendar.YEAR)
        return if (month >= Calendar.SEPTEMBER) year else year - 1
    }

    fun getAcademicYearLabel(startYear: Int = getCurrentAcademicYearStart()): String {
        return "$startYear-${startYear + 1}"
    }

    /**
     * Calculates the next logical class and educational track based on the Burkina Faso cursus.
     */
    fun getNextGradeProposal(currentGrade: String, currentSeries: String? = null): PromotionProposal? {
        val cleanGrade = currentGrade.trim()
        val cleanSeries = currentSeries?.trim() ?: "Enseignement Général"
        val yearStart = getCurrentAcademicYearStart()
        val yearLabel = getAcademicYearLabel(yearStart)

        val normalized = cleanGrade.lowercase()
            .replace("ème", "e")
            .replace("eme", "e")
            .replace("ère", "ere")
            .replace("1ère", "1ere")

        return when {
            // Collège général
            normalized == "6e" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "6e",
                proposedGrade = "5e",
                proposedSeries = "Enseignement Général"
            )
            normalized == "5e" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "5e",
                proposedGrade = "4e",
                proposedSeries = "Enseignement Général"
            )
            normalized == "4e" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "4e",
                proposedGrade = "3e",
                proposedSeries = "Enseignement Général"
            )
            normalized == "3e" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "3e",
                proposedGrade = "2nde A",
                proposedSeries = "Série Littéraire (A)",
                alternatives = listOf(
                    PromotionOption("2nde A", "Série Littéraire (A)", "2nde A (Littéraire)"),
                    PromotionOption("2nde C", "Série Scientifique (C)", "2nde C (Scientifique)"),
                    PromotionOption("2nde Technique", "Enseignement Technique", "2nde Technique")
                )
            )

            // Lycée : 2nde
            normalized.contains("2nde a") || (normalized.contains("2nde") && cleanSeries.contains("A", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "2nde A",
                proposedGrade = "1ère A",
                proposedSeries = "Série Littéraire (A)"
            )
            normalized.contains("2nde c") || (normalized.contains("2nde") && cleanSeries.contains("C", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "2nde C",
                proposedGrade = "1ère D",
                proposedSeries = "Série Scientifique (D)",
                alternatives = listOf(
                    PromotionOption("1ère D", "Série Scientifique (D)", "1ère D (Biologie/SVT)"),
                    PromotionOption("1ère C", "Série Scientifique (C)", "1ère C (Maths pures)")
                )
            )
            normalized.contains("2nde tech") || (normalized.contains("2nde") && cleanSeries.contains("Tech", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "2nde Technique",
                proposedGrade = "1ère F3",
                proposedSeries = "Série F3 (Électrotechnique)",
                alternatives = listOf(
                    PromotionOption("1ère F3", "Série F3 (Électrotechnique)", "1ère F3 (Électrotechnique)"),
                    PromotionOption("1ère F1", "Série F1 (Génie Mécanique)", "1ère F1 (Génie Méc.)"),
                    PromotionOption("1ère G2", "Série G2 (Comptabilité)", "1ère G2 (Comptabilité)")
                )
            )
            normalized == "2nde" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "2nde",
                proposedGrade = "1ère A",
                proposedSeries = "Série Littéraire (A)",
                alternatives = listOf(
                    PromotionOption("1ère A", "Série Littéraire (A)", "1ère A (Littéraire)"),
                    PromotionOption("1ère D", "Série Scientifique (D)", "1ère D (Scientifique)")
                )
            )

            // Lycée : 1ères générales
            normalized.contains("1ere a") || (normalized.contains("1ere") && cleanSeries.contains("A", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère A",
                proposedGrade = "Terminale A",
                proposedSeries = "Série Littéraire (A)"
            )
            normalized.contains("1ere d") || (normalized.contains("1ere") && cleanSeries.contains("D", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère D",
                proposedGrade = "Terminale D",
                proposedSeries = "Série Scientifique (D)"
            )
            normalized.contains("1ere c") || (normalized.contains("1ere") && cleanSeries.contains("C", ignoreCase = true)) -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère C",
                proposedGrade = "Terminale C",
                proposedSeries = "Série Scientifique (C)"
            )

            // Lycée : 1ères techniques (F1, F2, F3, F4, G1, G2)
            normalized.contains("f1") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère F1",
                proposedGrade = "Terminale F1",
                proposedSeries = "Série F1 (Génie Mécanique)"
            )
            normalized.contains("f2") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère F2",
                proposedGrade = "Terminale F2",
                proposedSeries = "Série F2 (Électronique)"
            )
            normalized.contains("f3") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère F3",
                proposedGrade = "Terminale F3",
                proposedSeries = "Série F3 (Électrotechnique)"
            )
            normalized.contains("f4") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère F4",
                proposedGrade = "Terminale F4",
                proposedSeries = "Série F4 (Génie Civil & Bâtiment)"
            )
            normalized.contains("g1") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère G1",
                proposedGrade = "Terminale G1",
                proposedSeries = "Série G1 (Secrétariat & Bureautique)"
            )
            normalized.contains("g2") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère G2",
                proposedGrade = "Terminale G2",
                proposedSeries = "Série G2 (Comptabilité & Gestion)"
            )
            normalized == "1ere" || normalized == "1ère" -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = "1ère",
                proposedGrade = "Terminale",
                proposedSeries = "Enseignement Général"
            )

            // Lycée : Terminale -> Bachelier / Concours & Supérieur
            normalized.startsWith("terminale") || normalized.startsWith("tle") -> PromotionProposal(
                academicYearStart = yearStart,
                academicYearLabel = yearLabel,
                currentGrade = cleanGrade,
                proposedGrade = "Bachelier / Concours",
                proposedSeries = "Enseignement Supérieur & Concours Directs"
            )

            // Primaire (écoles de base)
            normalized == "cm1" -> PromotionProposal(yearStart, yearLabel, "CM1", "CM2", "Primaire")
            normalized == "cm2" -> PromotionProposal(yearStart, yearLabel, "CM2", "6e", "Collège Général")
            normalized == "ce2" -> PromotionProposal(yearStart, yearLabel, "CE2", "CM1", "Primaire")
            normalized == "ce1" -> PromotionProposal(yearStart, yearLabel, "CE1", "CE2", "Primaire")
            normalized == "cp2" -> PromotionProposal(yearStart, yearLabel, "CP2", "CE1", "Primaire")
            normalized == "cp1" -> PromotionProposal(yearStart, yearLabel, "CP1", "CP2", "Primaire")

            else -> null
        }
    }

    /**
     * Checks if the student is eligible for an automatic promotion prompt upon launching the app.
     * Evaluates academic year, rentrée timing, and previous confirmation history.
     * Brand new accounts (created in the current academic year or within 30 days) are NEVER prompted.
     */
    fun checkPendingPromotion(context: Context, user: UserEntity?): PromotionProposal? {
        if (user == null || user.gradeLevel.isBlank()) return null

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentYearStart = getCurrentAcademicYearStart()

        // Check if user already confirmed or was evaluated for this academic year
        val lastConfirmedYear = prefs.getInt("$KEY_LAST_CONFIRMED_YEAR${user.id}", 0)
        if (lastConfirmedYear >= currentYearStart) {
            return null
        }

        // Start timestamp of current Burkinabè academic year (September 1st of currentYearStart)
        val cal = Calendar.getInstance().apply {
            set(currentYearStart, Calendar.SEPTEMBER, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val currentAcademicYearStartMillis = cal.timeInMillis

        // If the account was created in the current academic year (or within the last 30 days),
        // or if it's the first time seeing this account, this is a newly registered user who just
        // selected their grade -> do NOT prompt for grade promotion!
        val isNewAccount = user.createdAt >= currentAcademicYearStartMillis ||
                           (System.currentTimeMillis() - user.createdAt) < (30L * 24 * 3600 * 1000L) ||
                           (lastConfirmedYear == 0 && (user.createdAt == 0L || System.currentTimeMillis() - user.createdAt < 90L * 24 * 3600 * 1000L))

        if (isNewAccount) {
            prefs.edit()
                .putInt("$KEY_LAST_CONFIRMED_YEAR${user.id}", currentYearStart)
                .putInt("$KEY_LAST_PROMPTED_YEAR${user.id}", currentYearStart)
                .apply()
            return null
        }

        // Check temporary snooze/dismissal (e.g. dismissed within the last 5 days)
        val dismissedUntil = prefs.getLong("$KEY_DISMISSED_UNTIL${user.id}", 0L)
        if (System.currentTimeMillis() < dismissedUntil) {
            return null
        }

        return getNextGradeProposal(user.gradeLevel, user.seriesOrOption)
    }

    /**
     * Initializes a newly created or configured user account to prevent promotion prompts.
     */
    fun markAccountInitialized(context: Context, userId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentYearStart = getCurrentAcademicYearStart()
        prefs.edit()
            .putInt("$KEY_LAST_CONFIRMED_YEAR$userId", currentYearStart)
            .putInt("$KEY_LAST_PROMPTED_YEAR$userId", currentYearStart)
            .apply()
    }

    /**
     * Confirms promotion to the new grade: updates local Room database, cloud profile,
     * and sets confirmation flag for this academic year.
     */
    suspend fun confirmPromotion(
        context: Context,
        user: UserEntity,
        newGrade: String,
        newSeries: String? = null,
        authRepository: AuthRepository
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val finalSeries = newSeries ?: when {
                newGrade.contains("A", ignoreCase = true) -> "Série Littéraire (A)"
                newGrade.contains("D", ignoreCase = true) -> "Série Scientifique (D)"
                newGrade.contains("C", ignoreCase = true) -> "Série Scientifique (C)"
                newGrade.contains("F3", ignoreCase = true) -> "Série F3 (Électrotechnique)"
                newGrade.contains("F1", ignoreCase = true) -> "Série F1 (Génie Mécanique)"
                newGrade.contains("G2", ignoreCase = true) -> "Série G2 (Comptabilité & Gestion)"
                newGrade.contains("G1", ignoreCase = true) -> "Série G1 (Secrétariat & Bureautique)"
                newGrade in listOf("6e", "5e", "4e", "3e") -> "Enseignement Général"
                else -> user.seriesOrOption
            }

            val result = authRepository.updateProfile(
                gradeLevel = newGrade,
                seriesOrOption = finalSeries
            )

            if (result.isSuccess) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val currentYearStart = getCurrentAcademicYearStart()
                prefs.edit()
                    .putInt("$KEY_LAST_CONFIRMED_YEAR${user.id}", currentYearStart)
                    .putInt("$KEY_LAST_PROMPTED_YEAR${user.id}", currentYearStart)
                    .apply()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Postpones the promotion dialog (e.g. for 5 days) if the student chooses to decide later.
     */
    fun dismissPromotionForNow(context: Context, userId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val snoozeMillis = System.currentTimeMillis() + (5L * 24 * 3600 * 1000L) // 5 days
        prefs.edit().putLong("$KEY_DISMISSED_UNTIL$userId", snoozeMillis).apply()
    }
}
