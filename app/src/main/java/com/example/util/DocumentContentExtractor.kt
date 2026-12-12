package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

data class ExtractedDocumentContent(
    val textContent: String,
    val pageBitmaps: List<Bitmap>,
    val pagesAnalysed: Int,
    val sourceKind: String
)

/**
 * Extracts authentic, verifiable document content (real PDF pages, scanned page photos,
 * or verified embedded lesson text) for Quiz & Flashcards generation.
 * Strictly refuses synthetic metadata-only fallback PDFs or metadata fields (title/description).
 */
object DocumentContentExtractor {
    private const val TAG = "DocContentExtractor"

    suspend fun extractRealContent(
        context: Context,
        doc: DocumentEntity,
        preferredStartPage: Int = 0,
        onStatus: (String) -> Unit = {}
    ): Result<ExtractedDocumentContent> = withContext(Dispatchers.IO) {
        try {
            val isScanned = ExternalPdfLauncher.isScannedDocument(doc)

            if (isScanned) {
                onStatus("Lecture des pages scannées...")
                val scannedResult = extractFromScannedDocument(context, doc)
                if (scannedResult != null) {
                    return@withContext Result.success(scannedResult)
                }
            }

            // Try genuine PDF (local or remote — never synthetic metadata fallback)
            onStatus("Chargement du document...")
            var pdfFile = PdfStorageManager.downloadRealPdfOnly(context, doc)
            if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                Log.w(TAG, "Local file for ${doc.id} is synthetic metadata fallback; attempting remote real PDF fetch")
                pdfFile = PdfStorageManager.downloadRealPdfOnly(
                    context = context,
                    doc = doc,
                    ignoreExistingLocalFile = true
                )
                if (pdfFile != null && isSyntheticMetadataFallbackPdf(pdfFile)) {
                    pdfFile = null
                }
            }

            if (pdfFile != null && pdfFile.exists() && PdfStorageManager.isPdfValid(pdfFile)) {
                onStatus("Analyse des pages du PDF...")
                val pdfExtracted = extractFromRealPdfFile(pdfFile, preferredStartPage)
                if (pdfExtracted != null) {
                    return@withContext Result.success(pdfExtracted)
                }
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
                    return@withContext Result.success(
                        ExtractedDocumentContent(
                            textContent = rawSample.take(5500),
                            pageBitmaps = emptyList(),
                            pagesAnalysed = doc.pageCount.coerceAtLeast(1),
                            sourceKind = "OCR"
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
                return@withContext Result.success(
                    ExtractedDocumentContent(
                        textContent = cleanSampleBody.take(5500),
                        pageBitmaps = emptyList(),
                        pagesAnalysed = 1,
                        sourceKind = "TEXT"
                    )
                )
            }

            AppErrorReporter.reportNonFatal(
                context = context,
                category = "DOCUMENT",
                title = "Contenu du document non extractible",
                details = "docType=${doc.docType}, pdfUrl=${doc.pdfUrl ?: "null"}",
                docId = doc.id,
                docTitle = doc.title,
                screen = "DocContentExtractor",
                userGrade = doc.gradeLevel
            )
            Result.failure(
                IllegalStateException(
                    "Le contenu réel de ce document n'est pas accessible pour le moment. Télécharge le document ou vérifie ta connexion Internet."
                )
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "extractRealContent failed for ${doc.id}: ${e.message}")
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
                    "Impossible de lire le contenu du document pour le moment."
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
            val firstBmp = renderer.renderPage(0, targetDensityWidth = 720) ?: return false
            val text = OcrScannerHelper.extractTextFromBitmap(firstBmp)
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
        preferredStartPage: Int
    ): ExtractedDocumentContent? {
        var renderer: SafePdfRenderer? = null
        return try {
            renderer = SafePdfRenderer.open(pdfFile) ?: return null
            val totalPages = renderer.pageCount
            if (totalPages <= 0) return null

            val lastIdx = totalPages - 1
            val representativeIndices = buildList {
                if (preferredStartPage in 0..lastIdx) add(preferredStartPage)
                when {
                    totalPages <= 6 -> {
                        for (i in 0 until totalPages) add(i)
                    }
                    else -> {
                        add(0)
                        add(1)
                        add(totalPages / 3)
                        add(totalPages / 2)
                        add((2 * totalPages) / 3)
                        add(lastIdx)
                    }
                }
            }.distinct().take(6)

            val bitmapsForVision = mutableListOf<Bitmap>()
            val textChunks = mutableListOf<String>()
            var totalChars = 0

            for ((idxPosition, pageIdx) in representativeIndices.withIndex()) {
                val bmp = renderer.renderPage(pageIdx, targetDensityWidth = 900) ?: continue
                val pageText = OcrScannerHelper.extractTextFromBitmap(bmp)
                if (pageText.isNotBlank()) {
                    textChunks.add("--- Page ${pageIdx + 1} ---\n$pageText")
                    totalChars += pageText.length
                }
                if (idxPosition < 3) {
                    bitmapsForVision.add(downscaleForVision(bmp, maxDim = 960))
                }
                if (totalChars >= 5500 && bitmapsForVision.size >= 3) break
            }

            val combinedText = textChunks.joinToString("\n\n").take(5800).trim()
            val hasEnoughText = combinedText.length >= 90 && countWords(combinedText) >= 15
            if (bitmapsForVision.isEmpty() && !hasEnoughText) {
                return null
            }

            ExtractedDocumentContent(
                textContent = combinedText,
                pageBitmaps = bitmapsForVision,
                pagesAnalysed = representativeIndices.size,
                sourceKind = "PDF"
            )
        } catch (e: Exception) {
            Log.w(TAG, "extractFromRealPdfFile error: ${e.message}")
            null
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
        }
    }

    private suspend fun extractFromScannedDocument(
        context: Context,
        doc: DocumentEntity
    ): ExtractedDocumentContent? {
        val rawPaths = collectScannedImageSources(doc)
        if (rawPaths.isEmpty()) return null

        val firebase = FirebaseService(context)
        val bitmaps = mutableListOf<Bitmap>()
        val ocrTexts = mutableListOf<String>()

        for ((index, rawPath) in rawPaths.take(4).withIndex()) {
            val bmp = loadImageBitmap(context, firebase, rawPath) ?: continue
            val scaled = downscaleForVision(bmp, maxDim = 960)
            bitmaps.add(scaled)
            val ocr = OcrScannerHelper.extractTextFromBitmap(scaled)
            if (ocr.isNotBlank()) {
                ocrTexts.add("--- Page ${index + 1} ---\n$ocr")
            }
        }

        if (bitmaps.isEmpty()) return null

        // If doc.pdfSamplePagesJson already contains clean plain-text OCR from upload, merge it
        val sampleText = doc.pdfSamplePagesJson.trim()
        val extraOcr = if (sampleText.isNotBlank() &&
            !sampleText.startsWith("[") &&
            !sampleText.startsWith("{") &&
            sampleText != doc.description.trim()
        ) sampleText else ""

        val mergedText = buildString {
            if (ocrTexts.isNotEmpty()) {
                append(ocrTexts.joinToString("\n\n"))
            } else if (extraOcr.isNotBlank()) {
                append(extraOcr)
            }
        }.take(5800).trim()

        return ExtractedDocumentContent(
            textContent = mergedText,
            pageBitmaps = bitmaps,
            pagesAnalysed = bitmaps.size,
            sourceKind = "SCANNED"
        )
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
