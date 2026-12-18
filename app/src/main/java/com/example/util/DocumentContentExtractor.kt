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
    val segments: List<String> = emptyList()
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
                val scannedResult = extractFromScannedDocument(context, doc, targetItemCount, ::report)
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
                val pdfExtracted = extractFromRealPdfFile(pdfFile, preferredStartPage, targetItemCount, ::report)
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
                            segments = splitRawTextIntoSegments(clipped)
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
                        segments = splitRawTextIntoSegments(clipped)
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
        onProgress: (Float, String) -> Unit
    ): ExtractedDocumentContent? {
        var renderer: SafePdfRenderer? = null
        return try {
            renderer = SafePdfRenderer.open(pdfFile) ?: return null
            val totalPages = renderer.pageCount
            if (totalPages <= 0) return null

            val lastIdx = totalPages - 1
            val maxPagesToScan = computeAdaptivePageLimit(totalPages, targetItemCount)
            val maxVisionBitmaps = if (targetItemCount <= 10) 2 else 3
            val sufficientChars = when {
                targetItemCount <= 10 -> 1_200
                targetItemCount <= 25 -> 2_800
                else -> 5_500
            }

            val representativeIndices = buildList {
                if (preferredStartPage in 0..lastIdx) add(preferredStartPage)
                when {
                    totalPages <= maxPagesToScan -> {
                        for (i in 0 until totalPages) add(i)
                    }
                    maxPagesToScan == 1 -> {
                        add(0)
                    }
                    maxPagesToScan == 2 -> {
                        val start = if (preferredStartPage in 0..lastIdx) preferredStartPage else 0
                        val second = if (start + 1 <= lastIdx) start + 1 else (start - 1).coerceAtLeast(0)
                        add(start)
                        add(second)
                    }
                    else -> {
                        val step = totalPages.toDouble() / maxPagesToScan.toDouble()
                        for (k in 0 until maxPagesToScan) {
                            val p = (k * step).toInt().coerceIn(0, lastIdx)
                            add(p)
                        }
                        add(lastIdx)
                    }
                }
            }.distinct().take(maxPagesToScan)

            val bitmapsForVision = mutableListOf<Bitmap>()
            val textChunks = mutableListOf<String>()
            var totalChars = 0

            for ((idxPosition, pageIdx) in representativeIndices.withIndex()) {
                currentCoroutineContext().ensureActive()
                val frac = 0.18f + (0.24f * (idxPosition + 1).toFloat() / representativeIndices.size.coerceAtLeast(1))
                onProgress(frac, "Lecture rapide (${idxPosition + 1}/${representativeIndices.size})...")
                val bmp = renderer.renderPage(pageIdx, targetDensityWidth = 720, cacheResult = false) ?: continue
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

            ExtractedDocumentContent(
                textContent = combinedText,
                pageBitmaps = bitmapsForVision,
                pagesAnalysed = representativeIndices.size,
                sourceKind = "PDF",
                segments = segments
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
        onProgress: (Float, String) -> Unit
    ): ExtractedDocumentContent? {
        val rawPaths = collectScannedImageSources(doc)
        if (rawPaths.isEmpty()) return null

        val maxImagesToScan = computeAdaptivePageLimit(rawPaths.size, targetItemCount)
        val maxVisionBitmaps = if (targetItemCount <= 10) 2 else 3
        val sufficientChars = when {
            targetItemCount <= 10 -> 1_200
            targetItemCount <= 25 -> 2_800
            else -> 5_500
        }
        val pathsToScan = rawPaths.take(maxImagesToScan)
        val firebase = FirebaseService(context)
        val bitmaps = mutableListOf<Bitmap>()
        val ocrTexts = mutableListOf<String>()
        var totalChars = 0

        for ((index, rawPath) in pathsToScan.withIndex()) {
            currentCoroutineContext().ensureActive()
            val frac = 0.12f + (0.30f * (index + 1).toFloat() / pathsToScan.size.coerceAtLeast(1))
            onProgress(frac, "Lecture rapide (${index + 1}/${pathsToScan.size})...")
            val bmp = loadImageBitmap(context, firebase, rawPath) ?: continue
            val ocr = OcrScannerHelper.extractTextFromBitmap(bmp)
            if (ocr.isNotBlank()) {
                ocrTexts.add("--- Page ${index + 1} ---\n$ocr")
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

        return ExtractedDocumentContent(
            textContent = mergedText,
            pageBitmaps = bitmaps,
            pagesAnalysed = pathsToScan.size.coerceAtLeast(bitmaps.size),
            sourceKind = "SCANNED",
            segments = segments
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
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
                source.startsWith("file://", ignoreCase = true) -> {
                    val file = File(source.removePrefix("file://"))
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }
                source.startsWith("/") -> {
                    val file = File(source)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                }
                source.startsWith("http", ignoreCase = true) -> {
                    val bytes = NetworkHelper.downloadBytesResilient(
                        url = source,
                        userAgent = "BiblioBF-Android-Client"
                    )
                    if (bytes != null && bytes.isNotEmpty()) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } else null
                }
                else -> {
                    val bytes = firebase.downloadStorageBytes(source)
                    if (bytes != null && bytes.isNotEmpty()) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } else null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "loadImageBitmap failed for $source: ${e.message}")
            null
        }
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
