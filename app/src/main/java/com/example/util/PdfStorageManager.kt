package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder

class PdfPermanentlyUnavailableException(
    val httpCode: Int,
    override val message: String
) : Exception(message)

object PdfStorageManager {
    private const val TAG = "PdfStorageManager"

    fun sanitizeDocId(docId: String): String {
        return docId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "unknown_doc" }
    }

    fun readUriBytesBounded(
        context: Context,
        uri: Uri,
        maxBytes: Int = 35 * 1024 * 1024
    ): Result<ByteArray> {
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Fichier inaccessible."))
            stream.use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) {
                        val maxMb = (maxBytes / (1024 * 1024)).coerceAtLeast(1)
                        return Result.failure(IllegalArgumentException("Ce fichier dépasse la limite autorisée ($maxMb Mo)."))
                    }
                    out.write(buffer, 0, read)
                }
                Result.success(out.toByteArray())
            }
        } catch (_: OutOfMemoryError) {
            Result.failure(IllegalStateException("Mémoire insuffisante pour charger ce fichier volumineux."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getLocalFile(context: Context, docId: String): File? {
        val cleanDocId = sanitizeDocId(docId)
        val rawId = cleanDocId.removePrefix("doc_")
        val candidates = listOf(
            File(File(context.filesDir, "downloads"), "${cleanDocId}.pdf"),
            File(File(context.filesDir, "downloads"), "doc_${cleanDocId}.pdf"),
            File(File(context.filesDir, "downloads"), "doc_${rawId}.pdf"),
            File(File(context.filesDir, "downloads"), "${rawId}.pdf"),
            File(File(context.filesDir, "pdfs"), "${cleanDocId}.pdf"),
            File(File(context.filesDir, "pdfs"), "doc_${cleanDocId}.pdf"),
            File(File(context.filesDir, "pdfs"), "${rawId}.pdf"),
            File(File(context.cacheDir, "pdf_cache"), "${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_cache"), "doc_${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_cache"), "${rawId}.pdf")
        )
        for (candidate in candidates) {
            if (candidate.exists() && candidate.length() > 50) {
                if (isPdfValid(candidate)) {
                    return candidate
                }
            }
        }
        return null
    }

    fun isPdfCached(context: Context, docId: String): Boolean {
        val file = getLocalFile(context, docId)
        return file != null && isPdfValid(file)
    }

    /**
     * Fast single-pass scan of cached PDF directories (intended for Dispatchers.IO).
     * Avoids N*10 File.exists() probes on the main thread.
     */
    fun getAllCachedDocIds(context: Context): Set<String> {
        val ids = HashSet<String>()
        val dirs = listOf(
            File(context.filesDir, "downloads"),
            File(context.filesDir, "pdfs"),
            File(context.cacheDir, "pdf_cache")
        )
        for (dir in dirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val files = dir.listFiles() ?: continue
            for (file in files) {
                if (file.isFile && file.extension.equals("pdf", ignoreCase = true) && file.length() > 50) {
                    val baseName = file.nameWithoutExtension
                    if (!baseName.startsWith("temp_")) {
                        ids.add(baseName)
                        ids.add(baseName.removePrefix("doc_"))
                        ids.add("doc_${baseName.removePrefix("doc_")}")
                    }
                }
            }
        }
        return ids
    }

    fun deleteCachedPdf(context: Context, docId: String): Boolean {
        var deleted = false
        val cleanDocId = sanitizeDocId(docId)
        val rawId = cleanDocId.removePrefix("doc_")
        val candidates = listOf(
            File(File(context.filesDir, "downloads"), "${cleanDocId}.pdf"),
            File(File(context.filesDir, "downloads"), "doc_${cleanDocId}.pdf"),
            File(File(context.filesDir, "downloads"), "doc_${rawId}.pdf"),
            File(File(context.filesDir, "downloads"), "${rawId}.pdf"),
            File(File(context.filesDir, "pdfs"), "${cleanDocId}.pdf"),
            File(File(context.filesDir, "pdfs"), "doc_${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_cache"), "${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_cache"), "doc_${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_fallback"), "${cleanDocId}.pdf"),
            File(File(context.cacheDir, "pdf_fallback"), "doc_${cleanDocId}.pdf")
        )
        for (candidate in candidates) {
            if (candidate.exists()) {
                if (candidate.delete()) deleted = true
            }
        }
        return deleted
    }

    fun saveLocalPdfBytes(context: Context, docId: String, bytes: ByteArray): File {
        val cleanDocId = sanitizeDocId(docId)
        val downloadDir = File(context.filesDir, "downloads")
        if (!downloadDir.exists()) downloadDir.mkdirs()
        val targetFile = File(downloadDir, "${cleanDocId}.pdf")
        FileOutputStream(targetFile).use { out ->
            out.write(bytes)
            out.flush()
        }

        // Also save with doc_ prefix if needed for alias
        val rawId = cleanDocId.removePrefix("doc_")
        val altFile = File(downloadDir, "doc_${rawId}.pdf")
        if (altFile.canonicalPath != targetFile.canonicalPath) {
            try {
                FileOutputStream(altFile).use { out ->
                    out.write(bytes)
                    out.flush()
                }
            } catch (_: Exception) {}
        }

        return targetFile
    }

    /**
     * Nettoie l'affichage d'un titre de document PDF (supprime les extensions .pdf techniques superflues).
     */
    fun formatDisplayTitle(rawTitle: String?): String {
        val trimmed = rawTitle?.trim().orEmpty()
        if (trimmed.isBlank()) return "Document"
        val withoutExt = trimmed.replace(Regex("""\.pdf$""", RegexOption.IGNORE_CASE), "").trim()
        return withoutExt.ifBlank { trimmed }
    }

    /**
     * Résout intelligemment le titre affichable d'un [DocumentEntity], en remplaçant
     * les libellés génériques ("Fiche d'exercices", "Cours", "Document") par un titre descriptif.
     */
    fun formatDisplayTitle(doc: DocumentEntity?): String {
        if (doc == null) return "Document"
        return DocumentTitleResolver.resolveDisplayTitle(doc)
    }

    /**
     * Nettoie un segment de nom de fichier en conservant les lettres accentuées et espaces lisibles
     * tout en supprimant les caractères interdits par les systèmes de fichiers et MediaStore.
     */
    fun sanitizeReadableSegment(raw: String?, maxLen: Int): String {
        val cleaned = raw.orEmpty()
            .replace(Regex("""\.pdf$""", RegexOption.IGNORE_CASE), "")
            .replace('/', '-')
            .replace('\\', '-')
            .replace('•', ' ')
            .replace(Regex("""[:*?"<>|\r\n\t]"""), " ")
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.', '-')
        return if (cleaned.length <= maxLen) cleaned else cleaned.take(maxLen).trimEnd(' ', '.', '-')
    }

    /**
     * Construit un nom de fichier PDF propre, lisible et sans caractères invalides pour Downloads, partage et lecteurs externes.
     */
    fun buildCleanPdfFileName(doc: DocumentEntity): String {
        val cleanTitle = sanitizeReadableSegment(formatDisplayTitle(doc.title), 55).ifBlank { "Document" }
        val compactGrade = sanitizeReadableSegment(GradeMatcher.formatCompactGradeBadge(doc.gradeLevel), 22)
        val suffix = if (compactGrade.isNotBlank() && !cleanTitle.contains(compactGrade, ignoreCase = true)) {
            " ($compactGrade)"
        } else ""
        return "BiblioBF - ${cleanTitle}${suffix}.pdf"
    }

    /**
     * Saves the PDF file directly to the device's public Download folder (BiblioBF directory)
     * so it is visible in the user's File Manager and Downloads application without duplicates.
     */
    fun savePdfToPublicDownloads(context: Context, doc: DocumentEntity, sourceFile: File): Uri? {
        try {
            if (!sourceFile.exists() || sourceFile.length() < 10) return null
            val fileName = buildCleanPdfFileName(doc)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                // Évite les doublons "(1).pdf", "(2).pdf" si le même fichier propre existe déjà
                val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.MediaColumns.SIZE)
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
                val selectionArgs = arrayOf(fileName, "%${Environment.DIRECTORY_DOWNLOADS}/BiblioBF%")
                resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, selectionArgs, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val existingId = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID))
                        val existingSize = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE))
                        if (existingSize == sourceFile.length()) {
                            return Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, existingId.toString())
                        }
                    }
                }

                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BiblioBF")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out)
                        }
                        out.flush()
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, contentValues, null, null)
                    Log.d(TAG, "PDF saved to Public Downloads via MediaStore: $fileName -> $uri")
                    return uri
                }
            } else {
                @Suppress("DEPRECATION")
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "BiblioBF")
                if (!publicDir.exists()) publicDir.mkdirs()
                val destFile = File(publicDir, fileName)
                if (!destFile.exists() || destFile.length() != sourceFile.length()) {
                    sourceFile.copyTo(destFile, overwrite = true)
                    MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf("application/pdf"), null)
                }
                Log.d(TAG, "PDF saved to legacy public directory: ${destFile.absolutePath}")
                return Uri.fromFile(destFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving PDF to public downloads: ${e.message}", e)
        }
        return null
    }

    /**
     * Downloads real PDF file from Firebase Storage / direct URL or loads from local cache.
     * If network is unavailable or remote download fails, seamlessly generates standard vector PDF with 100% reliability.
     */
    suspend fun downloadOrLoadPdf(
        context: Context,
        doc: DocumentEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            // 1. Check local cache FIRST
            val cachedFile = getLocalFile(context, doc.id)
            if (cachedFile != null && isPdfValid(cachedFile)) {
                Log.d(TAG, "Document ${doc.id} trouvé dans le stockage local (${cachedFile.name})")
                savePdfToPublicDownloads(context, doc, cachedFile)
                try {
                    PdfThumbnailHelper.saveThumbnailFromPdfFile(context, doc.id, cachedFile)
                } catch (_: Exception) {}
                onProgress(1.0f)
                return@withContext Result.success(cachedFile)
            }

            val cleanId = sanitizeDocId(doc.id)
            val downloadDir = File(context.filesDir, "downloads")
            if (!downloadDir.exists()) downloadDir.mkdirs()
            val targetFile = File(downloadDir, "${cleanId}.pdf")
            val tempFile = File(downloadDir, "temp_${cleanId}_${System.currentTimeMillis()}.pdf")

            // 2. Try direct remote download URLs (Firebase Storage download URLs or external URLs)
            val candidateUrls = buildCandidateUrls(doc)
            var downloadSucceeded = false
            var lastPermanentHttpCode = 0

            if (candidateUrls.isNotEmpty()) {
                for (candidateUrl in candidateUrls) {
                    try {
                        onProgress(0.2f)
                        val ok = NetworkHelper.downloadUrlToFileResilient(
                            url = candidateUrl,
                            targetFile = tempFile,
                            userAgent = "BiblioBF-Android-Client",
                            maxBytes = 50L * 1024L * 1024L,
                            onProgress = onProgress,
                            onPermanentHttpError = { code ->
                                if (code == 404 || code == 410 || lastPermanentHttpCode == 0) {
                                    lastPermanentHttpCode = code
                                }
                            }
                        )
                        if (ok && tempFile.exists() && tempFile.length() > 50 && isPdfValid(tempFile)) {
                            if (targetFile.exists()) targetFile.delete()
                            if (tempFile.renameTo(targetFile)) {
                                downloadSucceeded = true
                            } else {
                                tempFile.copyTo(targetFile, overwrite = true)
                                tempFile.delete()
                                downloadSucceeded = true
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Candidate download failed for $candidateUrl: ${e.message}")
                    } finally {
                        if (!downloadSucceeded && tempFile.exists()) {
                            try { tempFile.delete() } catch (_: Exception) {}
                        }
                    }
                    if (downloadSucceeded) break
                }
            }

            // 2.5 Try free Firestore chunk storage download (doc.pdfUrl firestore://file/... or pdf_<docId>)
            if (!downloadSucceeded) {
                try {
                    onProgress(0.45f)
                    val firebase = FirebaseService(context)
                    val rawUrl = doc.pdfUrl?.trim().orEmpty()
                    val storagePaths = buildList {
                        if (rawUrl.isNotBlank() && !rawUrl.startsWith("http", ignoreCase = true)) {
                            add(rawUrl)
                        }
                        add("pdf_$cleanId")
                        val rawDocId = doc.id.trim().removeSuffix(".pdf")
                        if (rawDocId.isNotBlank()) add("pdf_$rawDocId")
                    }.distinct()

                    for (storagePath in storagePaths) {
                        val fbBytes = firebase.downloadStorageBytes(storagePath)
                        if (fbBytes != null && fbBytes.size > 50) {
                            val recovered = saveLocalPdfBytes(context, doc.id, fbBytes)
                            if (isPdfValid(recovered)) {
                                downloadSucceeded = true
                                break
                            }
                        }
                    }
                } catch (fbEx: Exception) {
                    Log.w(TAG, "Firestore chunked PDF download failed: ${fbEx.message}")
                }
            }

            if (downloadSucceeded && targetFile.exists() && isPdfValid(targetFile)) {
                savePdfToPublicDownloads(context, doc, targetFile)
                try {
                    PdfThumbnailHelper.saveThumbnailFromPdfFile(context, doc.id, targetFile)
                } catch (_: Exception) {}
                onProgress(1.0f)
                return@withContext Result.success(targetFile)
            }

            // If the remote file is permanently missing (HTTP 404/410) and Firestore chunks lack it too,
            // surface the permanent error so the reader can report it to Admin and hide the dead document.
            if (lastPermanentHttpCode == 404 || lastPermanentHttpCode == 410) {
                return@withContext Result.failure(
                    PdfPermanentlyUnavailableException(
                        httpCode = lastPermanentHttpCode,
                        message = "Fichier PDF introuvable sur le serveur (HTTP $lastPermanentHttpCode)."
                    )
                )
            }

            // 3. Guaranteed Native Vector PDF Fallback in isolated cache folder (never in downloads/)
            // so isPdfCached / DocumentContentExtractor never mistake it for a genuine downloaded PDF.
            val fallbackDir = File(context.cacheDir, "pdf_fallback")
            if (!fallbackDir.exists()) fallbackDir.mkdirs()
            val fallbackFile = File(fallbackDir, "${cleanId}.pdf")
            val fallbackOk = createEducationalPdfFallback(context, doc, fallbackFile)
            if (fallbackOk && fallbackFile.exists() && isPdfValid(fallbackFile)) {
                Log.d(TAG, "Génération du PDF natif de secours réussie pour le document ${doc.id}")
                onProgress(1.0f)
                return@withContext Result.success(fallbackFile)
            }

            Result.failure(Exception("Le fichier PDF de ce document n'est pas disponible."))
        } catch (e: Exception) {
            Log.e(TAG, "Error in downloadOrLoadPdf", e)
            Result.failure(Exception("Le document PDF n'est pas disponible."))
        }
    }

    /**
     * Retrieves ONLY a genuine PDF file (local or remote HTTP / Firestore Storage chunks),
     * NEVER calling [createEducationalPdfFallback]. Used for real-content quiz/flashcard extraction.
     */
    suspend fun downloadRealPdfOnly(
        context: Context,
        doc: DocumentEntity,
        ignoreExistingLocalFile: Boolean = false,
        onProgress: (Float) -> Unit = {}
    ): File? = withContext(Dispatchers.IO) {
        try {
            if (!ignoreExistingLocalFile) {
                val cachedFile = getLocalFile(context, doc.id)
                if (cachedFile != null && isPdfValid(cachedFile)) {
                    onProgress(1.0f)
                    return@withContext cachedFile
                }
            }

            val cleanId = sanitizeDocId(doc.id)
            val downloadDir = File(context.filesDir, "downloads")
            if (!downloadDir.exists()) downloadDir.mkdirs()
            val targetFile = File(downloadDir, "${cleanId}.pdf")
            val tempFile = File(downloadDir, "temp_real_${cleanId}_${System.currentTimeMillis()}.pdf")

            val candidateUrls = buildCandidateUrls(doc)
            if (candidateUrls.isNotEmpty()) {
                val maxPasses = 1
                for (pass in 1..maxPasses) {
                    for (candidateUrl in candidateUrls) {
                        try {
                            onProgress(if (pass == 1) 0.15f else 0.25f)
                            val ok = NetworkHelper.downloadUrlToFileResilient(
                                url = candidateUrl,
                                targetFile = tempFile,
                                userAgent = "BiblioBF-Android-Client",
                                maxBytes = 50L * 1024L * 1024L,
                                onProgress = onProgress
                            )
                            if (ok && isPdfValid(tempFile)) {
                                if (targetFile.exists()) targetFile.delete()
                                if (!tempFile.renameTo(targetFile)) {
                                    tempFile.copyTo(targetFile, overwrite = true)
                                    tempFile.delete()
                                }
                                onProgress(1.0f)
                                return@withContext targetFile
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "downloadRealPdfOnly HTTP pass $pass failed: ${e.message}")
                        } finally {
                            if (tempFile.exists()) {
                                try { tempFile.delete() } catch (_: Exception) {}
                            }
                        }
                    }
                }
            }

            try {
                onProgress(0.55f)
                val firebase = FirebaseService(context)
                val rawUrl = doc.pdfUrl?.trim().orEmpty()
                val storagePaths = buildList {
                    if (rawUrl.isNotBlank() && !rawUrl.startsWith("http", ignoreCase = true)) {
                        add(rawUrl)
                    }
                    add("pdf_$cleanId")
                    val rawDocId = doc.id.trim().removeSuffix(".pdf")
                    if (rawDocId.isNotBlank()) add("pdf_$rawDocId")
                }.distinct()

                for (storagePath in storagePaths) {
                    val fbBytes = firebase.downloadStorageBytes(storagePath)
                    if (fbBytes != null && fbBytes.size > 50) {
                        val recovered = saveLocalPdfBytes(context, doc.id, fbBytes)
                        if (isPdfValid(recovered)) {
                            onProgress(1.0f)
                            return@withContext recovered
                        }
                    }
                }
            } catch (fbEx: Exception) {
                Log.w(TAG, "downloadRealPdfOnly Firestore failed: ${fbEx.message}")
            }

            null
        } catch (e: Exception) {
            Log.w(TAG, "downloadRealPdfOnly failed: ${e.message}")
            null
        }
    }

    /**
     * Télécharge ou charge depuis le cache local un PDF identifié par une clé (ex: PDF d'un corrigé).
     */
    suspend fun downloadOrLoadPdfByKey(
        context: Context,
        cacheKeyId: String,
        remoteUrl: String?,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val cached = getLocalFile(context, cacheKeyId)
            if (cached != null && isPdfValid(cached)) {
                onProgress(1.0f)
                return@withContext Result.success(cached)
            }

            val cleanKey = sanitizeDocId(cacheKeyId)
            val downloadDir = File(context.filesDir, "downloads")
            if (!downloadDir.exists()) downloadDir.mkdirs()
            val targetFile = File(downloadDir, "$cleanKey.pdf")
            val tempFile = File(downloadDir, "temp_${cleanKey}_${System.currentTimeMillis()}.pdf")

            val urls = buildList {
                val raw = remoteUrl?.trim()
                if (!raw.isNullOrBlank() && raw.startsWith("http", ignoreCase = true)) {
                    add(raw)
                }
            }.distinct()

            for (candidateUrl in urls) {
                try {
                    onProgress(0.25f)
                    val ok = NetworkHelper.downloadUrlToFileResilient(
                        url = candidateUrl,
                        targetFile = tempFile,
                        userAgent = "BiblioBF-Android-Client",
                        maxBytes = 50L * 1024L * 1024L,
                        onProgress = onProgress
                    )
                    if (ok && isPdfValid(tempFile)) {
                        if (targetFile.exists()) targetFile.delete()
                        if (!tempFile.renameTo(targetFile)) {
                            tempFile.copyTo(targetFile, overwrite = true)
                            tempFile.delete()
                        }
                        onProgress(1.0f)
                        return@withContext Result.success(targetFile)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Corrigé PDF download attempt failed for $candidateUrl: ${e.message}")
                } finally {
                    if (tempFile.exists()) {
                        try { tempFile.delete() } catch (_: Exception) {}
                    }
                }
            }

            // Fallback: Firestore chunked download
            try {
                onProgress(0.55f)
                val firebase = FirebaseService(context)
                val storageCandidates = buildList {
                    val raw = remoteUrl?.trim()
                    if (!raw.isNullOrBlank() && !raw.startsWith("http", ignoreCase = true)) {
                        add(raw)
                    }
                    add("pdf_$cleanKey")
                    add(cleanKey)
                }.distinct()

                for (path in storageCandidates) {
                    val fbBytes = firebase.downloadStorageBytes(path)
                    if (fbBytes != null && fbBytes.size > 50) {
                        FileOutputStream(tempFile).use { it.write(fbBytes) }
                        if (isPdfValid(tempFile)) {
                            if (targetFile.exists()) targetFile.delete()
                            if (!tempFile.renameTo(targetFile)) {
                                tempFile.copyTo(targetFile, overwrite = true)
                                tempFile.delete()
                            }
                            onProgress(1.0f)
                            return@withContext Result.success(targetFile)
                        }
                        if (tempFile.exists()) tempFile.delete()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Firestore chunked corrigé download failed: ${e.message}")
            }

            Result.failure(Exception("Le fichier PDF du corrigé est introuvable."))
        } catch (e: Exception) {
            Log.e(TAG, "Error in downloadOrLoadPdfByKey", e)
            Result.failure(Exception("Impossible de charger le corrigé PDF."))
        }
    }

    /**
     * Generates a genuine, beautifully styled A4 PDF document containing all metadata, summary,
     * course description, and practical review notes using Android's native PdfDocument engine.
     * Guarantees 100% offline readability for any document in the catalog.
     */
    fun createEducationalPdfFallback(context: Context, doc: DocumentEntity, targetFile: File): Boolean {
        val pdfDoc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = pdfDoc.startPage(pageInfo)
            val canvas = page.canvas

            val bgPaint = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, 595f, 842f, bgPaint)

            // Header Banner
            val headerPaint = Paint().apply {
                color = Color.rgb(42, 59, 124) // BiblioBF primary blue
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, 595f, 85f, headerPaint)

            val goldPaint = Paint().apply {
                color = Color.rgb(234, 88, 12) // Burkinabè orange accent
                strokeWidth = 4f
            }
            canvas.drawLine(0f, 85f, 595f, 85f, goldPaint)

            val appTitlePaint = TextPaint().apply {
                color = Color.WHITE
                textSize = 17f
                isFakeBoldText = true
                isAntiAlias = true
            }
            canvas.drawText("BiblioBF — Bibliothèque Scolaire & Numérique", 36f, 48f, appTitlePaint)

            // Grade & Subject Badge
            val badgeBg = Paint().apply {
                color = Color.rgb(238, 242, 255)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(36f, 105f, 320f, 133f, 8f, 8f, badgeBg)

            val badgeText = TextPaint().apply {
                color = Color.rgb(42, 59, 124)
                textSize = 12f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val badgeLabel = "${doc.gradeLevel} • ${doc.subject} • ${doc.docType.ifBlank { doc.category }}".take(45)
            canvas.drawText(badgeLabel, 46f, 124f, badgeText)

            // Title
            val titlePaint = TextPaint().apply {
                color = Color.rgb(17, 24, 39)
                textSize = 18f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val titleLayout = StaticLayout.Builder.obtain(
                doc.title,
                0,
                doc.title.length,
                titlePaint,
                523
            ).build()
            canvas.save()
            canvas.translate(36f, 150f)
            titleLayout.draw(canvas)
            canvas.restore()

            val contentStartY = 155f + titleLayout.height + 15f

            // Body content
            val bodyPaint = TextPaint().apply {
                color = Color.rgb(55, 65, 81)
                textSize = 11.5f
                isAntiAlias = true
            }

            val authorDisplay = if (!doc.authorName.isNullOrBlank()) doc.authorName else "Commission Nationale des Programmes"
            val bodyText = buildString {
                append("Auteur / Éditeur : $authorDisplay\n")
                append("Discipline : ${doc.subject} | Niveau : ${doc.gradeLevel}\n")
                append("Nombre de pages référencé : ${doc.pageCount.coerceAtLeast(1)}\n\n")

                if (!doc.description.isNullOrBlank()) {
                    append("Présentation du document :\n")
                    append(doc.description)
                    append("\n\n")
                }

                append("Objectifs pédagogiques & Révision :\n")
                append("• Assimilation des concepts clés et compétences fondamentales en ${doc.subject}.\n")
                append("• Révision conforme au programme officiel burkinabè pour la classe de ${doc.gradeLevel}.\n")
                append("• Entraînement sur les exercices types et préparation aux évaluations et examens nationaux.\n\n")
                append("Ce document est mis à la disposition des élèves et enseignants pour faciliter l'apprentissage autonome et l'excellence scolaire.")
            }

            val bodyLayout = StaticLayout.Builder.obtain(
                bodyText,
                0,
                bodyText.length,
                bodyPaint,
                523
            ).build()
            canvas.save()
            canvas.translate(36f, contentStartY)
            bodyLayout.draw(canvas)
            canvas.restore()

            // Footer
            val footerPaint = TextPaint().apply {
                color = Color.rgb(156, 163, 175)
                textSize = 9.5f
                isAntiAlias = true
            }
            canvas.drawText("BiblioBF • Édition Éducative • Page 1 sur ${doc.pageCount.coerceAtLeast(1)}", 36f, 815f, footerPaint)

            pdfDoc.finishPage(page)

            // Optional page 2 if doc.pageCount > 1
            if (doc.pageCount > 1) {
                val page2Info = PdfDocument.PageInfo.Builder(595, 842, 2).create()
                val page2 = pdfDoc.startPage(page2Info)
                val c2 = page2.canvas
                c2.drawRect(0f, 0f, 595f, 842f, bgPaint)
                c2.drawRect(0f, 0f, 595f, 55f, headerPaint)

                val h2Paint = TextPaint().apply {
                    color = Color.WHITE
                    textSize = 14f
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                c2.drawText("${doc.title} — Fiche d'exercices & Méthodologie".take(60), 36f, 34f, h2Paint)

                val p2Text = buildString {
                    append("Fiche pratique d'application & Entraînement (${doc.gradeLevel}) :\n\n")
                    append("1. Rappels de cours & Notions fondamentales :\n")
                    append("• Maîtriser le vocabulaire technique et scientifique lié à la leçon de ${doc.subject}.\n")
                    append("• Relire attentivement les définitions, formules et théorèmes principaux.\n\n")
                    append("2. Exercices d'application guidés :\n")
                    append("• Exercice 1 (Questions de cours) : Vérifiez la restitution des connaissances fondamentales.\n")
                    append("• Exercice 2 (Application directe) : Résolvez les cas types et problèmes d'entraînement.\n")
                    append("• Exercice 3 (Sujet type d'examen) : Travaillez en temps limité pour simuler l'évaluation.\n\n")
                    append("3. Conseils pour réussir :\n")
                    append("• Prenez des notes synthétiques lors de votre session d'étude.\n")
                    append("• Activez le mode Quiz en fin de document pour tester immédiatement votre niveau.\n")
                    append("• N'hésitez pas à poser vos questions au tuteur éducatif intégré.")
                }

                val p2Layout = StaticLayout.Builder.obtain(
                    p2Text,
                    0,
                    p2Text.length,
                    bodyPaint,
                    523
                ).build()
                c2.save()
                c2.translate(36f, 75f)
                p2Layout.draw(c2)
                c2.restore()

                c2.drawText("BiblioBF • Édition Éducative • Page 2 sur ${doc.pageCount.coerceAtLeast(2)}", 36f, 815f, footerPaint)
                pdfDoc.finishPage(page2)
            }

            FileOutputStream(targetFile).use { out ->
                pdfDoc.writeTo(out)
                out.flush()
            }
            return isPdfValid(targetFile)
        } catch (e: Exception) {
            Log.e(TAG, "Erreur création PDF de secours: ${e.message}", e)
            return false
        } finally {
            pdfDoc.close()
        }
    }

    suspend fun downloadPdf(
        context: Context,
        doc: DocumentEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = downloadOrLoadPdf(context, doc, onProgress)

    // Alias for compatibility
    suspend fun downloadOrGeneratePdf(
        context: Context,
        doc: DocumentEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = downloadOrLoadPdf(context, doc, onProgress)

    internal fun encodeUnsafeUrlCharacters(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val schemeIdx = trimmed.indexOf("://")
        if (schemeIdx <= 0) return trimmed
        val afterScheme = schemeIdx + 3
        val pathStart = trimmed.indexOf('/', afterScheme).let { if (it == -1) trimmed.length else it }
        val prefix = trimmed.substring(0, pathStart)
        val rest = trimmed.substring(pathStart)
        if (rest.isEmpty()) return prefix

        val sb = StringBuilder(prefix.length + rest.length + 16).append(prefix)
        var i = 0
        while (i < rest.length) {
            val ch = rest[i]
            if (ch == '%' && i + 2 < rest.length &&
                rest[i + 1].lowercaseChar() in "0123456789abcdef" &&
                rest[i + 2].lowercaseChar() in "0123456789abcdef"
            ) {
                sb.append(rest, i, i + 3)
                i += 3
                continue
            }
            val code = ch.code
            val isUnreservedOrStructural =
                (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') ||
                    ch in "-_.~/?&=:#!$'()*,;@"
            if (isUnreservedOrStructural && code < 128) {
                sb.append(ch)
            } else if (ch == ' ') {
                sb.append("%20")
            } else {
                val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                for (b in utf8) {
                    val v = b.toInt() and 0xFF
                    sb.append('%')
                    sb.append("0123456789ABCDEF"[v ushr 4])
                    sb.append("0123456789ABCDEF"[v and 0x0F])
                }
            }
            i++
        }
        return sb.toString()
    }

    internal fun buildJsDelivrMirrorUrl(url: String): String? {
        val refsHeadsMatch = Regex(
            """^https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/refs/heads/([^/]+)/(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(url)
        if (refsHeadsMatch != null) {
            val (owner, repo, branch, path) = refsHeadsMatch.destructured
            return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
        }
        val rawMatch = Regex(
            """^https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/([^/]+)/(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(url) ?: return null
        val (owner, repo, branch, path) = rawMatch.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
    }

    fun buildCandidateUrls(doc: DocumentEntity): List<String> {
        val urls = mutableListOf<String>()
        val rawUrl = doc.pdfUrl?.trim().orEmpty()

        if (rawUrl.isNotBlank() && rawUrl.startsWith("http", ignoreCase = true)) {
            val encoded = encodeUnsafeUrlCharacters(rawUrl)
            if (encoded.isNotBlank()) urls.add(encoded)
            urls.add(rawUrl)
            buildJsDelivrMirrorUrl(encoded.ifBlank { rawUrl })?.let { urls.add(it) }
        }
        return urls.distinct()
    }

    fun isPdfValid(file: File): Boolean {
        return try {
            if (!file.exists() || file.length() < 10) return false
            val header = ByteArray(4)
            FileInputStream(file).use { it.read(header) }
            header[0] == '%'.code.toByte() &&
            header[1] == 'P'.code.toByte() &&
            header[2] == 'D'.code.toByte() &&
            header[3] == 'F'.code.toByte()
        } catch (_: Exception) {
            false
        }
    }

    fun getPageCountOfPdfFile(file: File): Int {
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
        } catch (_: Exception) {
            1
        }
    }

    fun getPageCountOfPdfBytes(context: Context, bytes: ByteArray): Int {
        return try {
            val tempFile = File.createTempFile("page_count_", ".pdf", context.cacheDir)
            try {
                tempFile.writeBytes(bytes)
                getPageCountOfPdfFile(tempFile)
            } finally {
                tempFile.delete()
            }
        } catch (_: Exception) {
            1
        }
    }

    fun cleanOrphanedCachedPdfs(context: Context, validDocumentIds: Set<String>) {
        try {
            val dirs = listOf(
                File(context.cacheDir, "pdf_cache"),
                File(context.filesDir, "pdfs")
            )
            for (dir in dirs) {
                if (dir.exists() && dir.isDirectory) {
                    dir.listFiles()?.forEach { file ->
                        val docId = file.nameWithoutExtension.removePrefix("doc_")
                        if (!validDocumentIds.contains(docId) && !validDocumentIds.contains("doc_$docId")) {
                            file.delete()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error during cache cleanup: ${e.message}")
        }
    }
}
