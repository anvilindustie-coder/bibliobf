package com.example.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class StudyCoverageMode(val key: String) {
    QUIZ("QUIZ"),
    FLASHCARDS("FLASHCARDS")
}

data class StudyPageCoverageSummary(
    val coveredPages: Set<Int>,
    val totalPages: Int,
    val cycleCount: Int
) {
    val coveredCount: Int get() = coveredPages.size
    val hasKnownTotal: Boolean get() = totalPages > 0
    val allPagesCovered: Boolean get() = totalPages > 0 && coveredPages.size >= totalPages
    val remainingCount: Int get() = (totalPages - coveredPages.size).coerceAtLeast(0)

    fun formatBadgeText(): String? {
        if (coveredPages.isEmpty()) return null
        return if (totalPages > 0) {
            if (allPagesCovered) {
                "Toutes les pages couvertes ($totalPages / $totalPages)"
            } else {
                "Pages déjà couvertes : $coveredCount / $totalPages"
            }
        } else {
            val plural = if (coveredCount > 1) "pages déjà couvertes" else "page déjà couverte"
            "$coveredCount $plural"
        }
    }
}

data class PageSelectionPlan(
    val selectedIndicesZeroBased: List<Int>,
    val cycleReset: Boolean,
    val effectiveExcludedOneBased: Set<Int>
)

/**
 * Persists per-(user, document, mode) covered PDF/scanned pages and previously generated
 * question/card prompts so regenerating quizzes or flashcards moves to other pages
 * and avoids repeating old questions without modifying the Room database schema.
 */
object StudyPageCoverageStore {
    private const val PREFS_NAME = "study_page_coverage_prefs"
    private const val MAX_SEEN_PROMPTS = 60
    private const val MAX_PROMPT_SNIPPET_LENGTH = 110

    private fun buildPrefKey(userId: String, sourceId: String, mode: StudyCoverageMode): String {
        val safeUser = userId.trim().ifBlank { "default" }
        val safeDoc = sourceId.trim()
        return "cov_${safeUser}_${mode.key}_$safeDoc"
    }

    private fun loadJson(context: Context, userId: String, sourceId: String, mode: StudyCoverageMode): JSONObject {
        if (sourceId.isBlank()) return JSONObject()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(buildPrefKey(userId, sourceId, mode), null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun saveJson(
        context: Context,
        userId: String,
        sourceId: String,
        mode: StudyCoverageMode,
        obj: JSONObject
    ) {
        if (sourceId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(buildPrefKey(userId, sourceId, mode), obj.toString()).apply()
    }

    fun getUsedPagesOneBased(
        context: Context,
        userId: String,
        sourceId: String?,
        mode: StudyCoverageMode
    ): Set<Int> {
        if (sourceId.isNullOrBlank()) return emptySet()
        val obj = loadJson(context, userId, sourceId, mode)
        val arr = obj.optJSONArray("usedPages") ?: return emptySet()
        val out = LinkedHashSet<Int>()
        for (i in 0 until arr.length()) {
            val p = arr.optInt(i, -1)
            if (p > 0) out.add(p)
        }
        return out
    }

    fun getSeenPrompts(
        context: Context,
        userId: String,
        sourceId: String?,
        mode: StudyCoverageMode
    ): List<String> {
        if (sourceId.isNullOrBlank()) return emptyList()
        val obj = loadJson(context, userId, sourceId, mode)
        val arr = obj.optJSONArray("seenPrompts") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }

    fun getCoverageSummary(
        context: Context,
        userId: String,
        sourceId: String?,
        mode: StudyCoverageMode,
        fallbackTotalPages: Int = 0
    ): StudyPageCoverageSummary {
        if (sourceId.isNullOrBlank()) {
            return StudyPageCoverageSummary(emptySet(), fallbackTotalPages.coerceAtLeast(0), 0)
        }
        val obj = loadJson(context, userId, sourceId, mode)
        val used = getUsedPagesOneBased(context, userId, sourceId, mode)
        val storedTotal = obj.optInt("totalPages", 0)
        val total = maxOf(storedTotal, fallbackTotalPages).coerceAtLeast(0)
        val cycle = obj.optInt("cycleCount", if (used.isNotEmpty()) 1 else 0)
        return StudyPageCoverageSummary(
            coveredPages = used,
            totalPages = total,
            cycleCount = cycle
        )
    }

    /**
     * Picks strictly unvisited 0-based page indices whenever any remain.
     * When all pages have already been visited, signals [PageSelectionPlan.cycleReset] = true
     * and returns indices for a fresh cycle starting at page 0 (or [preferredStartPage]).
     */
    fun planNextPageIndices(
        totalPages: Int,
        maxPagesToScan: Int,
        excludedPagesOneBased: Set<Int>,
        preferredStartPage: Int = -1
    ): PageSelectionPlan {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safeLimit = maxPagesToScan.coerceIn(1, safeTotal)
        val allIndices = (0 until safeTotal).toList()
        val validExcluded = excludedPagesOneBased.filter { it in 1..safeTotal }.toSet()
        val unvisited = allIndices.filter { (it + 1) !in validExcluded }

        val (candidates, cycleReset, effectiveExcluded) = if (unvisited.isNotEmpty()) {
            Triple(unvisited, false, validExcluded)
        } else {
            // Every page has been visited: start a fresh cycle cleanly
            Triple(allIndices, validExcluded.isNotEmpty(), emptySet())
        }

        val selected = buildList {
            if (preferredStartPage in candidates) {
                add(preferredStartPage)
            }
            if (candidates.size <= safeLimit) {
                addAll(candidates)
            } else if (safeLimit == 1) {
                add(candidates.first())
            } else if (safeLimit == 2) {
                val startIdx = if (preferredStartPage in candidates) {
                    candidates.indexOf(preferredStartPage)
                } else {
                    0
                }
                add(candidates[startIdx])
                val secondIdx = if (startIdx + 1 < candidates.size) startIdx + 1 else (startIdx - 1).coerceAtLeast(0)
                add(candidates[secondIdx])
            } else {
                // Take evenly spread unvisited pages so regeneration covers fresh material broadly
                val step = (candidates.size - 1).toDouble() / (safeLimit - 1).coerceAtLeast(1).toDouble()
                for (k in 0 until safeLimit) {
                    val pos = (k * step).toInt().coerceIn(0, candidates.lastIndex)
                    add(candidates[pos])
                }
                // Fill sequentially if rounding collapsed any positions
                if (size < safeLimit) {
                    for (idx in candidates) {
                        if (size >= safeLimit) break
                        add(idx)
                    }
                }
            }
        }.distinct().take(safeLimit)

        return PageSelectionPlan(
            selectedIndicesZeroBased = selected,
            cycleReset = cycleReset,
            effectiveExcludedOneBased = effectiveExcluded
        )
    }

    fun recordCoverage(
        context: Context,
        userId: String,
        sourceId: String?,
        mode: StudyCoverageMode,
        pagesUsedOneBased: List<Int>,
        totalPages: Int,
        newPrompts: List<String>,
        cycleReset: Boolean = false
    ) {
        if (sourceId.isNullOrBlank()) return
        val existing = loadJson(context, userId, sourceId, mode)
        val mergedPages = if (cycleReset) {
            LinkedHashSet()
        } else {
            getUsedPagesOneBased(context, userId, sourceId, mode).toCollection(LinkedHashSet())
        }
        pagesUsedOneBased.filter { it > 0 }.forEach { mergedPages.add(it) }

        val prevTotal = existing.optInt("totalPages", 0)
        val safeTotal = if (totalPages > 0) maxOf(totalPages, mergedPages.maxOrNull() ?: 0) else prevTotal

        val prevCycle = existing.optInt("cycleCount", 0)
        val nextCycle = when {
            cycleReset -> prevCycle + 1
            prevCycle == 0 && mergedPages.isNotEmpty() -> 1
            else -> prevCycle
        }

        val promptList = getSeenPrompts(context, userId, sourceId, mode).toMutableList()
        val existingNormalized = promptList.map { normalizePromptKey(it) }.toHashSet()
        for (raw in newPrompts) {
            val cleaned = raw.trim().replace(Regex("\\s+"), " ").take(MAX_PROMPT_SNIPPET_LENGTH)
            if (cleaned.length < 8) continue
            val norm = normalizePromptKey(cleaned)
            if (norm.isNotBlank() && existingNormalized.add(norm)) {
                promptList.add(cleaned)
            }
        }
        val cappedPrompts = if (promptList.size > MAX_SEEN_PROMPTS) {
            promptList.takeLast(MAX_SEEN_PROMPTS)
        } else {
            promptList
        }

        val out = JSONObject().apply {
            put("usedPages", JSONArray(mergedPages.sorted()))
            put("totalPages", safeTotal)
            put("cycleCount", nextCycle)
            put("updatedAt", System.currentTimeMillis())
            put("seenPrompts", JSONArray(cappedPrompts))
        }
        saveJson(context, userId, sourceId, mode, out)
    }

    fun formatPagesLabel(pagesOneBased: List<Int>, totalPages: Int): String {
        val sorted = pagesUsedSorted(pagesOneBased)
        if (sorted.isEmpty()) return ""
        val rangeText = formatCompactPageRanges(sorted)
        val prefix = if (sorted.size == 1) "page" else "pages"
        return if (totalPages > 0) {
            "$prefix $rangeText sur $totalPages"
        } else {
            "$prefix $rangeText"
        }
    }

    private fun pagesUsedSorted(pages: List<Int>): List<Int> =
        pages.filter { it > 0 }.distinct().sorted()

    private fun formatCompactPageRanges(sorted: List<Int>): String {
        if (sorted.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var start = sorted.first()
        var prev = start
        for (i in 1 until sorted.size) {
            val current = sorted[i]
            if (current == prev + 1) {
                prev = current
            } else {
                parts.add(if (start == prev) "$start" else "$start–$prev")
                start = current
                prev = current
            }
        }
        parts.add(if (start == prev) "$start" else "$start–$prev")
        return parts.joinToString(", ")
    }

    fun normalizePromptKey(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9àâéèêëîïôöùûüç]"), "")
}
