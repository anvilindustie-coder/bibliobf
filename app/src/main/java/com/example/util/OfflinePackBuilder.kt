package com.example.util

import com.example.data.model.DocumentEntity
import java.util.Locale

data class AdaptiveOfflinePack(
    val id: String,
    val title: String,
    val subtitle: String,
    val docsToDownload: List<DocumentEntity>,
    val estimatedSizeLabel: String,
    val newDocsCount: Int,
    val isPriority: Boolean = false
)

/**
 * Dynamically builds downloadable offline packs adapted to the student's class, series,
 * and newly arrived documents not yet saved on the device.
 */
object OfflinePackBuilder {
    private const val NEW_WINDOW_MS = 21L * 24L * 3600L * 1000L
    private const val MAX_DOCS_PER_PACK = 8

    fun isPracticeOrExamDoc(doc: DocumentEntity): Boolean {
        val dt = doc.docType.lowercase(Locale.FRENCH)
        val cat = doc.category.lowercase(Locale.FRENCH)
        val title = doc.title.lowercase(Locale.FRENCH)
        return dt in setOf("sujet", "devoir", "composition", "exercices", "examen blanc", "sujet d'examen", "td", "tp", "corrigé") ||
            cat.contains("examen") ||
            cat.contains("sujet") ||
            cat.contains("devoir") ||
            cat.contains("composition") ||
            cat.contains("bepc") ||
            cat.contains("bac") ||
            cat.contains("bep") ||
            cat.contains("cap") ||
            cat.contains("exercice") ||
            title.contains("bepc") ||
            title.contains("bac ") ||
            title.contains("devoir") ||
            title.contains("exercice") ||
            title.contains("sujet") ||
            title.contains("corrig")
    }

    fun buildPacks(
        allDocs: List<DocumentEntity>,
        downloadedDocIds: Set<String>,
        userGrade: String,
        userSeries: String?,
        nowMs: Long = System.currentTimeMillis()
    ): List<AdaptiveOfflinePack> {
        val matchingGradeDocs = allDocs.filter { doc ->
            !doc.isHidden &&
                doc.pdfUrl.orEmpty().isNotBlank() &&
                GradeMatcher.isGradeStrictlyMatching(doc, userGrade, userSeries)
        }
        val basePool = if (matchingGradeDocs.isNotEmpty()) {
            matchingGradeDocs
        } else {
            allDocs.filter { doc ->
                !doc.isHidden &&
                    doc.pdfUrl.orEmpty().isNotBlank() &&
                    GradeMatcher.isSameCycleOrGrade(doc, userGrade, userSeries)
            }
        }

        val missingDocs = basePool.filter { doc ->
            val rawId = doc.id.removePrefix("doc_")
            doc.id !in downloadedDocIds && rawId !in downloadedDocIds
        }
        if (missingDocs.isEmpty()) return emptyList()

        val packs = mutableListOf<AdaptiveOfflinePack>()

        // 1. Adaptive "Nouveaux arrivés" pack (always reflects newly added docs not yet downloaded)
        val recentNewDocs = missingDocs
            .filter { it.publicationDateMillis > 0L && (nowMs - it.publicationDateMillis) <= NEW_WINDOW_MS }
            .sortedByDescending { it.publicationDateMillis }
            .take(MAX_DOCS_PER_PACK)
            .ifEmpty {
                missingDocs.sortedByDescending { it.publicationDateMillis }.take(4)
            }
        if (recentNewDocs.isNotEmpty()) {
            val freshCount = recentNewDocs.count {
                it.publicationDateMillis > 0L && (nowMs - it.publicationDateMillis) <= NEW_WINDOW_MS
            }.takeIf { it > 0 } ?: recentNewDocs.size
            packs.add(
                AdaptiveOfflinePack(
                    id = "pack_new_arrivals",
                    title = "Nouveaux documents",
                    subtitle = "$freshCount nouveau${if (freshCount > 1) "x" else ""} • $userGrade",
                    docsToDownload = recentNewDocs,
                    estimatedSizeLabel = estimateTotalSizeLabel(recentNewDocs),
                    newDocsCount = freshCount,
                    isPriority = true
                )
            )
        }

        // 2. Priority "Sujets & Exercices" exam-prep pack
        val examDocs = missingDocs
            .filter { isPracticeOrExamDoc(it) }
            .sortedByDescending { it.publicationDateMillis }
            .take(MAX_DOCS_PER_PACK)
        if (examDocs.isNotEmpty()) {
            val examLabel = when {
                userGrade.contains("3e", ignoreCase = true) -> "Pack BEPC • Sujets"
                userGrade.contains("Tle", ignoreCase = true) || userGrade.contains("Term", ignoreCase = true) -> "Pack BAC • Sujets"
                userGrade.contains("CM2", ignoreCase = true) -> "Pack CEP • Sujets"
                else -> "Sujets & Exercices"
            }
            val freshInExam = examDocs.count {
                it.publicationDateMillis > 0L && (nowMs - it.publicationDateMillis) <= NEW_WINDOW_MS
            }
            packs.add(
                AdaptiveOfflinePack(
                    id = "pack_exams_practice",
                    title = examLabel,
                    subtitle = "${examDocs.size} doc${if (examDocs.size > 1) "s" else ""}${if (freshInExam > 0) " • $freshInExam nouv." else ""}",
                    docsToDownload = examDocs,
                    estimatedSizeLabel = estimateTotalSizeLabel(examDocs),
                    newDocsCount = freshInExam,
                    isPriority = true
                )
            )
        }

        // 3. Per-subject adaptive packs (up to 4 strongest subjects with missing docs)
        val bySubject = missingDocs
            .filter { it.subject.isNotBlank() && !it.subject.equals("Autre", ignoreCase = true) }
            .groupBy { it.subject.trim() }
            .entries
            .sortedByDescending { it.value.size }
            .take(4)

        for ((subject, docs) in bySubject) {
            val packDocs = docs
                .sortedWith(
                    compareByDescending<DocumentEntity> { isPracticeOrExamDoc(it) }
                        .thenByDescending { it.publicationDateMillis }
                )
                .take(MAX_DOCS_PER_PACK)
            if (packDocs.size < 2 && packs.size >= 3) continue
            val freshCount = packDocs.count {
                it.publicationDateMillis > 0L && (nowMs - it.publicationDateMillis) <= NEW_WINDOW_MS
            }
            packs.add(
                AdaptiveOfflinePack(
                    id = "pack_subj_${subject.lowercase(Locale.ROOT).replace(" ", "_")}",
                    title = "Pack $subject",
                    subtitle = "${packDocs.size} doc${if (packDocs.size > 1) "s" else ""}${if (freshCount > 0) " • $freshCount nouv." else ""}",
                    docsToDownload = packDocs,
                    estimatedSizeLabel = estimateTotalSizeLabel(packDocs),
                    newDocsCount = freshCount
                )
            )
        }

        return packs
    }

    private fun estimateTotalSizeLabel(docs: List<DocumentEntity>): String {
        var totalKb = 0.0
        for (doc in docs) {
            val raw = doc.fileSizeFormatted.trim().lowercase(Locale.ROOT).replace(",", ".")
            val num = Regex("""(\d+(?:\.\d+)?)""").find(raw)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            totalKb += when {
                num != null && raw.contains("mo") -> num * 1024.0
                num != null && raw.contains("mb") -> num * 1024.0
                num != null && (raw.contains("ko") || raw.contains("kb")) -> num
                else -> (doc.pageCount.coerceIn(1, 25) * 140.0)
            }
        }
        return if (totalKb >= 1024.0) {
            String.format(Locale.FRANCE, "~%.1f Mo", totalKb / 1024.0)
        } else {
            "~${totalKb.toInt().coerceAtLeast(100)} Ko"
        }
    }
}
