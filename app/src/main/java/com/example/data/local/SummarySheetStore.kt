package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class StudySummarySheet(
    val id: String,
    val sourceDocId: String?,
    val title: String,
    val subject: String,
    val gradeLevel: String,
    val pagesExtracted: Int,
    val markdownContent: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class SummarySection(
    val title: String,
    val lines: List<String>
)

data class SummaryMetrics(
    val generatedCount: Long = 0L,
    val successCount: Long = 0L,
    val failureCount: Long = 0L,
    val lastErrorSnippet: String = "",
    val lastUpdatedMillis: Long = 0L
)

/**
 * Lightweight offline-first persistence for ultra-light structured summary sheets
 * and simple usage/error counters surfaced in the Admin dashboard.
 */
object SummarySheetStore {
    private const val PREFS_NAME = "bibliobf_summary_sheets"
    private const val KEY_SHEETS_JSON = "saved_summary_sheets_json"
    private const val KEY_METRICS_JSON = "summary_metrics_json"
    private const val MAX_STORED_SHEETS = 80

    private val _sheetsFlow = MutableStateFlow<List<StudySummarySheet>>(emptyList())
    val sheetsFlow: StateFlow<List<StudySummarySheet>> = _sheetsFlow.asStateFlow()

    private val _metricsFlow = MutableStateFlow(SummaryMetrics())
    val metricsFlow: StateFlow<SummaryMetrics> = _metricsFlow.asStateFlow()

    @Volatile
    private var loadedForContext = false

    private fun ensureLoaded(context: Context?) {
        if (context == null) return
        if (!loadedForContext) {
            synchronized(this) {
                if (!loadedForContext) {
                    reloadFromPrefsLocked(context)
                    loadedForContext = true
                }
            }
        }
    }

    private fun reloadFromPrefsLocked(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawSheets = prefs.getString(KEY_SHEETS_JSON, "[]").orEmpty()
        _sheetsFlow.value = parseSheetsJson(rawSheets)
        val rawMetrics = prefs.getString(KEY_METRICS_JSON, "{}").orEmpty()
        _metricsFlow.value = parseMetricsJson(rawMetrics)
    }

    fun reloadFromPrefs(context: Context) {
        synchronized(this) {
            reloadFromPrefsLocked(context)
            loadedForContext = true
        }
    }

    fun getSheets(context: Context): List<StudySummarySheet> {
        ensureLoaded(context)
        return _sheetsFlow.value
    }

    fun getSheetsForDocument(context: Context, docId: String): List<StudySummarySheet> {
        ensureLoaded(context)
        return _sheetsFlow.value.filter { it.sourceDocId == docId }
    }

    fun saveSheet(context: Context, sheet: StudySummarySheet) {
        synchronized(this) {
            ensureLoaded(context)
            val updated = buildList {
                add(sheet)
                addAll(_sheetsFlow.value.filter { it.id != sheet.id })
            }.sortedByDescending { it.createdAtMillis }.take(MAX_STORED_SHEETS)

            _sheetsFlow.value = updated
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_SHEETS_JSON, serializeSheetsJson(updated)).apply()
        }
    }

    fun deleteSheet(context: Context, sheetId: String) {
        synchronized(this) {
            ensureLoaded(context)
            val updated = _sheetsFlow.value.filterNot { it.id == sheetId }
            _sheetsFlow.value = updated
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_SHEETS_JSON, serializeSheetsJson(updated)).apply()
        }
    }

    fun getMetrics(context: Context): SummaryMetrics {
        ensureLoaded(context)
        return _metricsFlow.value
    }

    fun recordSuccess(context: Context?) {
        if (context == null) return
        synchronized(this) {
            ensureLoaded(context)
            val current = _metricsFlow.value
            val next = current.copy(
                generatedCount = current.generatedCount + 1L,
                successCount = current.successCount + 1L,
                lastUpdatedMillis = System.currentTimeMillis()
            )
            persistMetricsLocked(context, next)
        }
    }

    fun recordFailure(context: Context?, errorSnippet: String) {
        if (context == null) return
        synchronized(this) {
            ensureLoaded(context)
            val current = _metricsFlow.value
            val cleanSnippet = errorSnippet.replace("\n", " ").trim().take(180)
            val next = current.copy(
                generatedCount = current.generatedCount + 1L,
                failureCount = current.failureCount + 1L,
                lastErrorSnippet = cleanSnippet,
                lastUpdatedMillis = System.currentTimeMillis()
            )
            persistMetricsLocked(context, next)
        }
    }

    private fun persistMetricsLocked(context: Context, metrics: SummaryMetrics) {
        _metricsFlow.value = metrics
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = JSONObject()
            .put("generatedCount", metrics.generatedCount)
            .put("successCount", metrics.successCount)
            .put("failureCount", metrics.failureCount)
            .put("lastErrorSnippet", metrics.lastErrorSnippet)
            .put("lastUpdatedMillis", metrics.lastUpdatedMillis)
        prefs.edit().putString(KEY_METRICS_JSON, obj.toString()).apply()
    }

    fun clearForTests(context: Context? = null) {
        synchronized(this) {
            _sheetsFlow.value = emptyList()
            _metricsFlow.value = SummaryMetrics()
            loadedForContext = false
            context?.applicationContext
                ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.clear()
                ?.commit()
        }
    }

    internal fun serializeSheetsJson(sheets: List<StudySummarySheet>): String {
        val arr = JSONArray()
        sheets.forEach { sheet ->
            arr.put(
                JSONObject()
                    .put("id", sheet.id)
                    .put("sourceDocId", sheet.sourceDocId ?: "")
                    .put("title", sheet.title)
                    .put("subject", sheet.subject)
                    .put("gradeLevel", sheet.gradeLevel)
                    .put("pagesExtracted", sheet.pagesExtracted)
                    .put("markdownContent", sheet.markdownContent)
                    .put("createdAtMillis", sheet.createdAtMillis)
            )
        }
        return arr.toString()
    }

    internal fun parseSheetsJson(raw: String): List<StudySummarySheet> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<StudySummarySheet>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val content = obj.optString("markdownContent", "").trim()
                if (id.isBlank() || content.isBlank()) continue
                val docId = obj.optString("sourceDocId", "").trim().ifBlank { null }
                list.add(
                    StudySummarySheet(
                        id = id,
                        sourceDocId = docId,
                        title = obj.optString("title", "Fiche résumé").ifBlank { "Fiche résumé" },
                        subject = obj.optString("subject", "Général").ifBlank { "Général" },
                        gradeLevel = obj.optString("gradeLevel", "Tous niveaux").ifBlank { "Tous niveaux" },
                        pagesExtracted = obj.optInt("pagesExtracted", 1).coerceAtLeast(1),
                        markdownContent = content,
                        createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                    )
                )
            }
            list.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    private fun parseMetricsJson(raw: String): SummaryMetrics {
        if (raw.isBlank()) return SummaryMetrics()
        return runCatching {
            val obj = JSONObject(raw)
            SummaryMetrics(
                generatedCount = obj.optLong("generatedCount", 0L).coerceAtLeast(0L),
                successCount = obj.optLong("successCount", 0L).coerceAtLeast(0L),
                failureCount = obj.optLong("failureCount", 0L).coerceAtLeast(0L),
                lastErrorSnippet = obj.optString("lastErrorSnippet", ""),
                lastUpdatedMillis = obj.optLong("lastUpdatedMillis", 0L)
            )
        }.getOrDefault(SummaryMetrics())
    }

    /**
     * Parses lightweight markdown-like summary text into structured sections for offline reading.
     * Tolerant of `## Heading`, `# Heading`, `### Heading`, and standalone bold heading lines.
     */
    fun parseSummarySections(rawMarkdown: String): List<SummarySection> {
        val normalized = rawMarkdown
            .replace("$$", "")
            .replace("$", "")
            .replace("\r\n", "\n")
            .trim()
        if (normalized.isBlank()) return emptyList()

        val sections = mutableListOf<SummarySection>()
        var currentTitle = "Synthèse"
        val currentLines = mutableListOf<String>()

        fun flush() {
            val cleaned = currentLines.map { it.trim() }.filter { it.isNotBlank() }
            if (cleaned.isNotEmpty()) {
                sections.add(SummarySection(title = currentTitle, lines = cleaned))
            }
            currentLines.clear()
        }

        val headingRegex = Regex("""^#{1,3}\s+(.+)$""")
        val boldOnlyHeadingRegex = Regex("""^\*\*(.{3,70})\*\*:?$""")

        normalized.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isBlank()) return@forEach

            val headingMatch = headingRegex.find(trimmed)
            val boldHeadingMatch = if (headingMatch == null) boldOnlyHeadingRegex.find(trimmed) else null

            when {
                headingMatch != null -> {
                    flush()
                    currentTitle = headingMatch.groupValues[1]
                        .replace("**", "")
                        .trim()
                        .ifBlank { "Point clé" }
                }
                boldHeadingMatch != null -> {
                    flush()
                    currentTitle = boldHeadingMatch.groupValues[1].trim()
                }
                else -> {
                    val cleanedLine = trimmed
                        .replace(Regex("""^[-*•]\s+"""), "")
                        .trim()
                    if (cleanedLine.isNotBlank()) {
                        currentLines.add(cleanedLine)
                    }
                }
            }
        }
        flush()

        if (sections.isEmpty()) {
            return listOf(
                SummarySection(
                    title = "Points essentiels",
                    lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
                )
            )
        }
        return sections
    }

    fun exportPlainText(sheet: StudySummarySheet): String {
        val header = buildString {
            appendLine(sheet.title)
            appendLine("${sheet.subject} • ${sheet.gradeLevel} • ${sheet.pagesExtracted} page(s) analysée(s)")
            appendLine()
        }
        return header + sheet.markdownContent.replace("$$", "").replace("$", "").trim()
    }
}
