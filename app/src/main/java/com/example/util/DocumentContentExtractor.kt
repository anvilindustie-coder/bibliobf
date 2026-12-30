package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

data class ExtractedDocumentContent(
    val textContent: String,
    val pageBitmaps: List<Bitmap>,
    val pagesAnalysed: Int,
    val sourceKind: String,
    val segments: List<String> = emptyList(),
    val pagesUsedOneBased: List<Int> = emptyList(),
    val totalPages: Int = 0,
    val cycleReset: Boolean = false
)

/**
 * Extracts authentic, verifiable document content (real PDF pages, scanned page photos,
 * or verified embedded lesson text) for Quiz & Flashcards generation.
 * Strictly refuses synthetic metadata-only fallback PDFs or metadata fields (title/description).
 */
object DocumentContentExtractor {
    private const val TAG = "DocContentExtractor"

    enum class ExtractionFailureReason {
        OFFLINE,
        DOWNLOAD_FAILED,
        PDF_UNREADABLE
    }

    internal fun buildUnavailableContentMessage(
        isOnline: Boolean,
        reason: ExtractionFailureReason = if (isOnline) ExtractionFailureReason.DOWNLOAD_FAILED else ExtractionFailureReason.OFFLINE
    ): String {
        return when (reason) {
            ExtractionFailureReason.OFFLINE ->
                "Connexion Internet requise pour lire ce document. Active le Wi-Fi ou les données mobiles puis réessaie."
            ExtractionFailureReason.PDF_UNREADABLE ->
                "Ce fichier PDF est protégé ou illisible pour l'analyse automatique. Essaie un autre document."
            ExtractionFailureReason.DOWNLOAD_FAILED ->
                "Impossible de télécharger le contenu réel de ce document sur le réseau actuel (connexion lente ou fichier indisponible). Réessaie dans un instant."
        }
    }

    /**
     * Adaptive minimal page limit:
     * - Small quiz/flashcards (<= 10 items) or short docs: 1 to 2 pages max.
     * - Medium/large docs (11..25 items or >= 10 pages with > 10 items): up to 5 pages max.
     * - Very large docs (>= 15 pages) with large quiz/deck (> 25 items): up to 10 pages max.
     */
    internal fun computeAdaptivePageLimit(totalPages: Int, targetItemCount: Int): Int {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safeTarget = targetItemCount.coerceIn(1, 50)
        val desiredMax = when {
            safeTarget <= 10 -> 2
            safeTarget <= 25 -> if (safeTotal >= 6) 5 else 2
            safeTotal >= 15 -> 10
            safeTotal >= 6 -> 5
            else -> 2
        }
        return desiredMax.coerceAtMost(safeTotal)
    }

    suspend fun extractRealContent(
        context: Context,
        doc: DocumentEntity,
        preferredStartPage: Int = 0,
        targetItemCount: Int = 10,
        excludedPagesOneBased: Set<Int> = emptySet(),
        onStatus: (String) -> Unit = {},
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<ExtractedDocumentContent> = withContext(Dispatchers.IO) {
        fun report(progress: Float, label: String) {
            onStatus(label)
            onProgress(progress.coerceIn(0f, 1f), label)
        }
        var hadValidLocalPdf = false
        var localPdfWasUnreadable = false
        try {
            currentCoroutineContext().ensureActive()
            val isScanned = ExternalPdfLauncher.isScannedDocument(doc)

            if (isScanned) {
                report(0.08f, "Lecture des pages...")
                val scannedResult = extractFromScannedDocument(
                    context = context,
                    doc = doc,
                    targetItemCount = targetItemCount,
                    excludedPagesOneBased = excludedPagesOneBased,
                    onProgress = ::report
                )
                if (scannedResult != null) {
                    return@withContext Result.success(scannedResult)
                }
            }

            currentCoroutineContext().ensureActive()
            // Try genuine PDF (local or remote — never synthetic metadata fallback)
            report(0.10f, "Téléchargement du document...")
            var pdfFile = PdfStorageManager.downloadRealPdfOnly(
                context = context,
                doc = doc,
                onProgress = { dlProgress ->
                    val mapped = 0.10f + (dlProgress.coerceIn(0f, 1f) * 0.08f)
                    report(mapped, "Téléchargement du document...")
                }
            )
            if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                Log.w(TAG, "Local file for ${doc.id} is synthetic metadata fallback; purging cache and fetching remote real PDF")
                runCatching {
                    PdfStorageManager.deleteCachedPdf(context, doc.id)
                    if (pdfFile.exists()) pdfFile.delete()
                }
                pdfFile = PdfStorageManager.downloadRealPdfOnly(
                    context = context,
                    doc = doc,
                    ignoreExistingLocalFile = true,
                    onProgress = { dlProgress ->
                        val mapped = 0.10f + (dlProgress.coerceIn(0f, 1f) * 0.08f)
                        report(mapped, "Téléchargement du document...")
                    }
                )
                if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                    runCatching {
                        PdfStorageManager.deleteCachedPdf(context, doc.id)
                        if (pdfFile.exists()) pdfFile.delete()
                    }
                    pdfFile = null
                }
            }

            if (pdfFile != null && pdfFile.exists() && PdfStorageManager.isPdfValid(pdfFile)) {
                hadValidLocalPdf = true
                report(0.18f, "Analyse du document...")
                val pdfExtracted = extractFromRealPdfFile(
                    pdfFile = pdfFile,
                    preferredStartPage = preferredStartPage,
                    targetItemCount = targetItemCount,
                    excludedPagesOneBased = excludedPagesOneBased,
                    onProgress = ::report
                )
                if (pdfExtracted != null) {
                    return@withContext Result.success(pdfExtracted)
                }
                localPdfWasUnreadable = true
            }

            // Secondary path if scanned doc also had plain OCR text in pdfSamplePagesJson
            if (isScanned) {
                val rawSample = doc.pdfSamplePagesJson.trim()
                if (rawSample.isNotBlank() &&
                    !rawSample.startsWith("[") &&
                    !rawSample.startsWith("{") &&
                    rawSample != doc.description.trim() &&
                    countWords(rawSample) >= 20
                ) {
                    val clipped = rawSample.take(45_000)
                    return@withContext Result.success(
                        ExtractedDocumentContent(
                            textContent = clipped.take(12_000),
                            pageBitmaps = emptyList(),
                            pagesAnalysed = doc.pageCount.coerceAtLeast(1),
                            sourceKind = "OCR",
                            segments = splitRawTextIntoSegments(clipped),
                            pagesUsedOneBased = listOf(1),
                            totalPages = doc.pageCount.coerceAtLeast(1)
                        )
                    )
                }
            }

            // Genuine embedded prose body (explicitly rejects wrapper metadata & description clones)
            val cleanSampleBody = QuizEligibilityHelper.extractCleanSampleBodyText(
                pdfSamplePagesJson = doc.pdfSamplePagesJson,
                description = doc.description
            ).trim()
            if (cleanSampleBody.length >= 120 && countWords(cleanSampleBody) >= 20) {
                val clipped = cleanSampleBody.take(45_000)
                return@withContext Result.success(
                    ExtractedDocumentContent(
                        textContent = clipped.take(12_000),
                        pageBitmaps = emptyList(),
                        pagesAnalysed = 1,
                        sourceKind = "TEXT",
                        segments = splitRawTextIntoSegments(clipped),
                        pagesUsedOneBased = listOf(1),
                        totalPages = 1
                    )
                )
            }

            val isOnline = NetworkHelper.isOnline(context)
            val failureReason = when {
                localPdfWasUnreadable || hadValidLocalPdf -> ExtractionFailureReason.PDF_UNREADABLE
                !isOnline -> ExtractionFailureReason.OFFLINE
                else -> ExtractionFailureReason.DOWNLOAD_FAILED
            }

            AppErrorReporter.reportNonFatal(
                context = context,
                category = "DOCUMENT",
                title = "Contenu du document non extractible ($failureReason)",
                details = "docType=${doc.docType}, pdfUrl=${doc.pdfUrl ?: "null"}, hadValidLocalPdf=$hadValidLocalPdf",
                docId = doc.id,
                docTitle = doc.title,
                screen = "DocContentExtractor",
                userGrade = doc.gradeLevel
            )
            Result.failure(
                IllegalStateException(
                    buildUnavailableContentMessage(isOnline, failureReason)
                )
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "extractRealContent failed for ${doc.id}: ${e.message}")
            val isOnline = NetworkHelper.isOnline(context)
            val failureReason = when {
                localPdfWasUnreadable || hadValidLocalPdf -> ExtractionFailureReason.PDF_UNREADABLE
                !isOnline -> ExtractionFailureReason.OFFLINE
                else -> ExtractionFailureReason.DOWNLOAD_FAILED
            }
            AppErrorReporter.reportNonFatal(
                context = context,
                category = "DOCUMENT",
                title = "Exception extraction document : ${e.javaClass.simpleName}",
                details = e.message ?: "",
                docId = doc.id,
                docTitle = doc.title,
                screen = "DocContentExtractor",
                userGrade = doc.gradeLevel
            )
            Result.failure(
                IllegalStateException(
                    buildUnavailableContentMessage(isOnline, failureReason)
                )
            )
        }
    }

    /**
     * Full-document visual extraction for AI subject correction:
     * captures ALL pages (up to [maxPages]) as clear page Bitmaps AND runs per-page OCR
     * without stopping early, so every question, schema, diagram, table, and graph is seen.
     */
    suspend fun extractAllPagesForCorrection(
        context: Context,
        doc: DocumentEntity,
        maxPages: Int = 8,
        onStatus: (String) -> Unit = {}
    ): Result<ExtractedDocumentContent> = withContext(Dispatchers.IO) {
        val safeMax = maxPages.coerceIn(1, 10)
        var hadValidLocalPdf = false
        var localPdfWasUnreadable = false
        try {
            currentCoroutineContext().ensureActive()
            val isScanned = ExternalPdfLauncher.isScannedDocument(doc)

            if (isScanned) {
                val rawPaths = collectScannedImageSources(doc)
                if (rawPaths.isNotEmpty()) {
                    val totalPages = rawPaths.size
                    val limit = totalPages.coerceAtMost(safeMax)
                    val firebase = FirebaseService(context)
                    val bitmaps = mutableListOf<Bitmap>()
                    val ocrTexts = mutableListOf<String>()
                    val scannedPages = mutableListOf<Int>()

                    for (pageIdx in 0 until limit) {
                        currentCoroutineContext().ensureActive()
                        onStatus("Analyse visuelle page ${pageIdx + 1}/$limit...")
                        val bmp = loadImageBitmap(context, firebase, rawPaths[pageIdx]) ?: continue
                        scannedPages.add(pageIdx + 1)
                        val ocr = OcrScannerHelper.extractTextFromBitmap(bmp)
                        if (ocr.isNotBlank()) {
                            ocrTexts.add("--- Page ${pageIdx + 1} / $totalPages ---\n$ocr")
                        }
                        val scaled = downscaleForVision(bmp, maxDim = 1024)
                        bitmaps.add(scaled)
                        if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
                    }

                    if (bitmaps.isNotEmpty() || ocrTexts.isNotEmpty()) {
                        return@withContext Result.success(
                            ExtractedDocumentContent(
                                textContent = ocrTexts.joinToString("\n\n").take(24_000).trim(),
                                pageBitmaps = bitmaps,
                                pagesAnalysed = scannedPages.size.coerceAtLeast(bitmaps.size),
                                sourceKind = "SCANNED_FULL",
                                segments = emptyList(),
                                pagesUsedOneBased = scannedPages,
                                totalPages = totalPages
                            )
                        )
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            onStatus("Téléchargement du sujet...")
            var pdfFile = PdfStorageManager.downloadRealPdfOnly(context = context, doc = doc)
            if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                runCatching {
                    PdfStorageManager.deleteCachedPdf(context, doc.id)
                    if (pdfFile.exists()) pdfFile.delete()
                }
                pdfFile = PdfStorageManager.downloadRealPdfOnly(
                    context = context,
                    doc = doc,
                    ignoreExistingLocalFile = true
                )
                if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                    runCatching {
                        PdfStorageManager.deleteCachedPdf(context, doc.id)
                        if (pdfFile.exists()) pdfFile.delete()
                    }
                    pdfFile = null
                }
            }

            if (pdfFile != null && pdfFile.exists() && PdfStorageManager.isPdfValid(pdfFile)) {
                hadValidLocalPdf = true
                var renderer: SafePdfRenderer? = null
                try {
                    renderer = SafePdfRenderer.open(pdfFile)
                    if (renderer != null && renderer.pageCount > 0) {
                        val totalPages = renderer.pageCount
                        val limit = totalPages.coerceAtMost(safeMax)
                        val bitmaps = mutableListOf<Bitmap>()
                        val textChunks = mutableListOf<String>()
                        val scannedPages = mutableListOf<Int>()

                        for (pageIdx in 0 until limit) {
                            currentCoroutineContext().ensureActive()
                            onStatus("Analyse visuelle page ${pageIdx + 1}/$limit...")
                            val bmp = renderer.renderPage(pageIdx, targetDensityWidth = 960, cacheResult = false)
                                ?: continue
                            scannedPages.add(pageIdx + 1)
                            val pageText = OcrScannerHelper.extractTextFromBitmap(bmp)
                            if (pageText.isNotBlank()) {
                                textChunks.add("--- Page ${pageIdx + 1} / $totalPages ---\n$pageText")
                            }
                            val scaled = downscaleForVision(bmp, maxDim = 1024)
                            bitmaps.add(scaled)
                            if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
                        }

                        if (bitmaps.isNotEmpty() || textChunks.isNotEmpty()) {
                            return@withContext Result.success(
                                ExtractedDocumentContent(
                                    textContent = textChunks.joinToString("\n\n").take(24_000).trim(),
                                    pageBitmaps = bitmaps,
                                    pagesAnalysed = scannedPages.size.coerceAtLeast(bitmaps.size),
                                    sourceKind = "PDF_FULL",
                                    segments = emptyList(),
                                    pagesUsedOneBased = scannedPages,
                                    totalPages = totalPages
                                )
                            )
                        }
                        localPdfWasUnreadable = true
                    } else {
                        localPdfWasUnreadable = true
                    }
                } finally {
                    try { renderer?.close() } catch (_: Exception) {}
                }
            }

            // Secondary fallback to clean embedded prose body if no PDF/images could be loaded
            val cleanSampleBody = QuizEligibilityHelper.extractCleanSampleBodyText(
                pdfSamplePagesJson = doc.pdfSamplePagesJson,
                description = doc.description
            ).trim()
            if (cleanSampleBody.length >= 120 && countWords(cleanSampleBody) >= 20) {
                return@withContext Result.success(
                    ExtractedDocumentContent(
                        textContent = cleanSampleBody.take(24_000),
                        pageBitmaps = emptyList(),
                        pagesAnalysed = 1,
                        sourceKind = "TEXT",
                        pagesUsedOneBased = listOf(1),
                        totalPages = 1
                    )
                )
            }

            val isOnline = NetworkHelper.isOnline(context)
            val failureReason = when {
                localPdfWasUnreadable || hadValidLocalPdf -> ExtractionFailureReason.PDF_UNREADABLE
                !isOnline -> ExtractionFailureReason.OFFLINE
                else -> ExtractionFailureReason.DOWNLOAD_FAILED
            }
            Result.failure(IllegalStateException(buildUnavailableContentMessage(isOnline, failureReason)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "extractAllPagesForCorrection failed for ${doc.id}: ${e.message}")
            val isOnline = NetworkHelper.isOnline(context)
            val failureReason = when {
                localPdfWasUnreadable || hadValidLocalPdf -> ExtractionFailureReason.PDF_UNREADABLE
                !isOnline -> ExtractionFailureReason.OFFLINE
                else -> ExtractionFailureReason.DOWNLOAD_FAILED
            }
            Result.failure(IllegalStateException(buildUnavailableContentMessage(isOnline, failureReason)))
        }
    }

    private suspend fun isSyntheticMetadataFallbackPdf(file: File): Boolean {
        if (!file.exists() || file.length() > 140_000L) return false
        var renderer: SafePdfRenderer? = null
        return try {
            renderer = SafePdfRenderer.open(file) ?: return false
            if (renderer.pageCount <= 0 || renderer.pageCount > 2) return false
            val firstBmp = renderer.renderPage(0, targetDensityWidth = 720, cacheResult = false) ?: return false
            val text = try {
                OcrScannerHelper.extractTextFromBitmap(firstBmp)
            } finally {
                if (!firstBmp.isRecycled) firstBmp.recycle()
            }
            val norm = text.lowercase()
            (norm.contains("bibliothèque scolaire") || norm.contains("bibliotheque scolaire") || norm.contains("bibliobf")) &&
                (norm.contains("objectifs pédagogiques") || norm.contains("objectifs pedagogiques") || norm.contains("présentation du document"))
        } catch (_: Exception) {
            false
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
        }
    }

    private suspend fun extractFromRealPdfFile(
        pdfFile: File,
        preferredStartPage: Int,
        targetItemCount: Int,
        excludedPagesOneBased: Set<Int> = emptySet(),
        onProgress: (Float, String) -> Unit
    ): ExtractedDocumentContent? {
        var renderer: SafePdfRenderer? = null
        return try {
            renderer = SafePdfRenderer.open(pdfFile) ?: return null
            val totalPages = renderer.pageCount
            if (totalPages <= 0) return null

            val maxPagesToScan = computeAdaptivePageLimit(totalPages, targetItemCount)
            val maxVisionBitmaps = if (targetItemCount <= 10) 2 else 3
            val sufficientChars = when {
                targetItemCount <= 10 -> 1_200
                targetItemCount <= 25 -> 2_800
                else -> 5_500
            }

            val plan = StudyPageCoverageStore.planNextPageIndices(
                totalPages = totalPages,
                maxPagesToScan = maxPagesToScan,
                excludedPagesOneBased = excludedPagesOneBased,
                preferredStartPage = if (excludedPagesOneBased.isEmpty()) preferredStartPage else -1
            )
            val representativeIndices = plan.selectedIndicesZeroBased

            val bitmapsForVision = mutableListOf<Bitmap>()
            val textChunks = mutableListOf<String>()
            val actuallyScannedOneBased = mutableListOf<Int>()
            var totalChars = 0

            for ((idxPosition, pageIdx) in representativeIndices.withIndex()) {
                currentCoroutineContext().ensureActive()
                val frac = 0.18f + (0.24f * (idxPosition + 1).toFloat() / representativeIndices.size.coerceAtLeast(1))
                onProgress(frac, "Lecture page ${pageIdx + 1}/$totalPages (${idxPosition + 1}/${representativeIndices.size})...")
                val bmp = renderer.renderPage(pageIdx, targetDensityWidth = 720, cacheResult = false) ?: continue
                actuallyScannedOneBased.add(pageIdx + 1)
                val pageText = OcrScannerHelper.extractTextFromBitmap(bmp)
                if (pageText.isNotBlank()) {
                    textChunks.add("--- Page ${pageIdx + 1} ---\n$pageText")
                    totalChars += pageText.length
                }
                if (bitmapsForVision.size < maxVisionBitmaps) {
                    val scaled = downscaleForVision(bmp, maxDim = 800)
                    bitmapsForVision.add(scaled)
                    if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
                } else {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                if (totalChars >= sufficientChars && bitmapsForVision.isNotEmpty()) break
            }

            val fullText = textChunks.joinToString("\n\n").take(45_000).trim()
            val combinedText = fullText.take(12_000).trim()
            val hasEnoughText = combinedText.length >= 90 && countWords(combinedText) >= 15
            if (bitmapsForVision.isEmpty() && !hasEnoughText) {
                return null
            }

            val segments = if (textChunks.isNotEmpty()) {
                splitChunksIntoSegments(textChunks)
            } else {
                emptyList()
            }

            val recordedPages = actuallyScannedOneBased.ifEmpty { representativeIndices.map { it + 1 } }

            ExtractedDocumentContent(
                textContent = combinedText,
                pageBitmaps = bitmapsForVision,
                pagesAnalysed = recordedPages.size,
                sourceKind = "PDF",
                segments = segments,
                pagesUsedOneBased = recordedPages.distinct().sorted(),
                totalPages = totalPages,
                cycleReset = plan.cycleReset
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "extractFromRealPdfFile error: ${e.message}")
            null
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
        }
    }

    private suspend fun extractFromScannedDocument(
        context: Context,
        doc: DocumentEntity,
        targetItemCount: Int,
        excludedPagesOneBased: Set<Int> = emptySet(),
        onProgress: (Float, String) -> Unit
    ): ExtractedDocumentContent? {
        val rawPaths = collectScannedImageSources(doc)
        if (rawPaths.isEmpty()) return null

        val totalPages = rawPaths.size
        val maxImagesToScan = computeAdaptivePageLimit(totalPages, targetItemCount)
        val maxVisionBitmaps = if (targetItemCount <= 10) 2 else 3
        val sufficientChars = when {
            targetItemCount <= 10 -> 1_200
            targetItemCount <= 25 -> 2_800
            else -> 5_500
        }
        val plan = StudyPageCoverageStore.planNextPageIndices(
            totalPages = totalPages,
            maxPagesToScan = maxImagesToScan,
            excludedPagesOneBased = excludedPagesOneBased
        )
        val selectedIndices = plan.selectedIndicesZeroBased
        val firebase = FirebaseService(context)
        val bitmaps = mutableListOf<Bitmap>()
        val ocrTexts = mutableListOf<String>()
        val actuallyScannedOneBased = mutableListOf<Int>()
        var totalChars = 0

        for ((position, pageIdx) in selectedIndices.withIndex()) {
            val rawPath = rawPaths.getOrNull(pageIdx) ?: continue
            currentCoroutineContext().ensureActive()
            val frac = 0.12f + (0.30f * (position + 1).toFloat() / selectedIndices.size.coerceAtLeast(1))
            onProgress(frac, "Lecture page ${pageIdx + 1}/$totalPages (${position + 1}/${selectedIndices.size})...")
            val bmp = loadImageBitmap(context, firebase, rawPath) ?: continue
            actuallyScannedOneBased.add(pageIdx + 1)
            val ocr = OcrScannerHelper.extractTextFromBitmap(bmp)
            if (ocr.isNotBlank()) {
                ocrTexts.add("--- Page ${pageIdx + 1} ---\n$ocr")
                totalChars += ocr.length
            }
            if (bitmaps.size < maxVisionBitmaps) {
                val scaled = downscaleForVision(bmp, maxDim = 800)
                bitmaps.add(scaled)
                if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
            } else {
                if (!bmp.isRecycled) bmp.recycle()
            }
            if (totalChars >= sufficientChars && bitmaps.isNotEmpty()) break
        }

        if (bitmaps.isEmpty() && ocrTexts.isEmpty()) return null

        // If doc.pdfSamplePagesJson already contains clean plain-text OCR from upload, merge it
        val sampleText = doc.pdfSamplePagesJson.trim()
        val extraOcr = if (sampleText.isNotBlank() &&
            !sampleText.startsWith("[") &&
            !sampleText.startsWith("{") &&
            sampleText != doc.description.trim()
        ) sampleText else ""

        val segments = when {
            ocrTexts.isNotEmpty() -> splitChunksIntoSegments(ocrTexts)
            extraOcr.isNotBlank() -> splitRawTextIntoSegments(extraOcr.take(45_000))
            else -> emptyList()
        }

        val mergedText = when {
            ocrTexts.isNotEmpty() -> ocrTexts.joinToString("\n\n")
            extraOcr.isNotBlank() -> extraOcr
            else -> ""
        }.take(12_000).trim()

        val recordedPages = actuallyScannedOneBased.ifEmpty { selectedIndices.map { it + 1 } }

        return ExtractedDocumentContent(
            textContent = mergedText,
            pageBitmaps = bitmaps,
            pagesAnalysed = recordedPages.size.coerceAtLeast(bitmaps.size),
            sourceKind = "SCANNED",
            segments = segments,
            pagesUsedOneBased = recordedPages.distinct().sorted(),
            totalPages = totalPages,
            cycleReset = plan.cycleReset
        )
    }

    private fun splitChunksIntoSegments(
        chunks: List<String>,
        maxCharsPerSegment: Int = 7500,
        totalLimit: Int = 45_000
    ): List<String> {
        if (chunks.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var overallChars = 0

        for (rawChunk in chunks) {
            val chunk = rawChunk.trim()
            if (chunk.isBlank()) continue
            val remainingOverall = totalLimit - overallChars
            if (remainingOverall <= 0) break
            val safeChunk = if (chunk.length > remainingOverall) chunk.take(remainingOverall) else chunk

            if (current.isNotEmpty() && current.length + safeChunk.length + 2 > maxCharsPerSegment) {
                result.add(current.toString().trim())
                current.setLength(0)
            }
            if (safeChunk.length > maxCharsPerSegment) {
                splitRawTextIntoSegments(safeChunk, maxCharsPerSegment, safeChunk.length).forEach { sub ->
                    result.add(sub)
                }
            } else {
                if (current.isNotEmpty()) current.append("\n\n")
                current.append(safeChunk)
            }
            overallChars += safeChunk.length
        }
        if (current.isNotEmpty()) {
            result.add(current.toString().trim())
        }
        return result.filter { it.isNotBlank() }
    }

    private fun splitRawTextIntoSegments(
        raw: String,
        maxCharsPerSegment: Int = 7500,
        totalLimit: Int = 45_000
    ): List<String> {
        val clipped = raw.trim().take(totalLimit)
        if (clipped.isBlank()) return emptyList()
        if (clipped.length <= maxCharsPerSegment) return listOf(clipped)

        val result = mutableListOf<String>()
        var cursor = 0
        while (cursor < clipped.length) {
            val endLimit = (cursor + maxCharsPerSegment).coerceAtMost(clipped.length)
            if (endLimit == clipped.length) {
                result.add(clipped.substring(cursor).trim())
                break
            }
            val splitAt = clipped.lastIndexOf('\n', endLimit).takeIf { it > cursor + (maxCharsPerSegment / 2) }
                ?: clipped.lastIndexOf(' ', endLimit).takeIf { it > cursor + (maxCharsPerSegment / 2) }
                ?: endLimit
            result.add(clipped.substring(cursor, splitAt).trim())
            cursor = splitAt
            while (cursor < clipped.length && clipped[cursor].isWhitespace()) cursor++
        }
        return result.filter { it.isNotBlank() }
    }

    private fun collectScannedImageSources(doc: DocumentEntity): List<String> {
        val sources = mutableListOf<String>()
        fun parseJsonOrRaw(raw: String?) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) return
            if (trimmed.startsWith("[")) {
                try {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i, "").trim()
                        if (item.isNotBlank() && isImageSourceCandidate(item)) {
                            sources.add(item)
                        }
                    }
                } catch (_: Exception) {}
            } else if (isImageSourceCandidate(trimmed)) {
                sources.add(trimmed)
            }
        }
        parseJsonOrRaw(doc.imageUrisJson)
        parseJsonOrRaw(doc.pdfSamplePagesJson)
        if (sources.isEmpty() && !doc.coverUrl.isNullOrBlank()) {
            sources.add(doc.coverUrl.trim())
        }
        return sources.distinct()
    }

    private fun isImageSourceCandidate(value: String): Boolean {
        return value.startsWith("http", ignoreCase = true) ||
            value.startsWith("/") ||
            value.startsWith("file:", ignoreCase = true) ||
            value.startsWith("data:image", ignoreCase = true) ||
            value.contains(".jpg", ignoreCase = true) ||
            value.contains(".jpeg", ignoreCase = true) ||
            value.contains(".png", ignoreCase = true) ||
            value.contains(".webp", ignoreCase = true) ||
            value.startsWith("firestore://", ignoreCase = true) ||
            value.startsWith("img_", ignoreCase = true) ||
            value.startsWith("scan_", ignoreCase = true)
    }

    private suspend fun loadImageBitmap(
        context: Context,
        firebase: FirebaseService,
        source: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            when {
                source.startsWith("data:image", ignoreCase = true) -> {
                    val base64Part = source.substringAfter("base64,", "")
                    if (base64Part.isBlank()) return@withContext null
                    val bytes = Base64.decode(base64Part, Base64.DEFAULT)
                    decodeBytesSampled(bytes, maxDim = 1280)
                }
                source.startsWith("file://", ignoreCase = true) -> {
                    val file = File(source.removePrefix("file://"))
                    if (file.exists()) decodeFileSampled(file.absolutePath, maxDim = 1280) else null
                }
                source.startsWith("/") -> {
                    val file = File(source)
                    if (file.exists()) decodeFileSampled(file.absolutePath, maxDim = 1280) else null
                }
                source.startsWith("http", ignoreCase = true) -> {
                    val bytes = NetworkHelper.downloadBytesResilient(
                        url = source,
                        userAgent = "BiblioBF-Android-Client"
                    )
                    if (bytes != null && bytes.isNotEmpty()) {
                        decodeBytesSampled(bytes, maxDim = 1280)
                    } else null
                }
                else -> {
                    val bytes = firebase.downloadStorageBytes(source)
                    if (bytes != null && bytes.isNotEmpty()) {
                        decodeBytesSampled(bytes, maxDim = 1280)
                    } else null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "loadImageBitmap failed for $source: ${e.message}")
            null
        }
    }

    private fun computeInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var inSample = 1
        var halfW = rawW / 2
        var halfH = rawH / 2
        while ((halfW / inSample) >= maxDim || (halfH / inSample) >= maxDim) {
            inSample *= 2
        }
        return inSample.coerceAtLeast(1)
    }

    private fun decodeBytesSampled(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeFileSampled(path: String, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun downscaleForVision(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun countWords(text: String): Int {
        return text.trim().split(Regex("\\s+")).count { it.length >= 2 }
    }
}
