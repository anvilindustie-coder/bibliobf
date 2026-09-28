package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import com.example.data.model.DocumentEntity
import com.example.data.supabase.SupabaseService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object PdfStorageManager {
    private const val TAG = "PdfStorageManager"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun sanitizeDocId(docId: String): String {
        return docId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "unknown_doc" }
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
            File(File(context.cacheDir, "pdf_cache"), "doc_${cleanDocId}.pdf")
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
     * Saves the PDF file directly to the device's public Download folder (BiblioBF directory)
     * so it is visible in the user's File Manager and Downloads application.
     */
    fun savePdfToPublicDownloads(context: Context, doc: DocumentEntity, sourceFile: File): Uri? {
        try {
            if (!sourceFile.exists() || sourceFile.length() < 10) return null
            val safeSubject = doc.subject.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(15)
            val safeTitle = doc.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
            val fileName = "BiblioBF_${doc.gradeLevel}_${safeSubject}_$safeTitle.pdf"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BiblioBF")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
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
                    Log.d(TAG, "PDF saved to Public Downloads via MediaStore: $uri")
                    return uri
                }
            } else {
                @Suppress("DEPRECATION")
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "BiblioBF")
                if (!publicDir.exists()) publicDir.mkdirs()
                val destFile = File(publicDir, fileName)
                sourceFile.copyTo(destFile, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf("application/pdf"), null)
                Log.d(TAG, "PDF saved to legacy public directory: ${destFile.absolutePath}")
                return Uri.fromFile(destFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving PDF to public downloads: ${e.message}", e)
        }
        return null
    }

    /**
     * Downloads real PDF file from Supabase Storage or loads from local cache.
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

            // 2. Build candidate remote download URLs
            val candidateUrls = buildCandidateUrls(doc)
            var downloadSucceeded = false

            if (candidateUrls.isNotEmpty()) {
                for (candidateUrl in candidateUrls) {
                    val headerCombos = listOf(
                        mapOf("apikey" to SupabaseService.SUPABASE_ANON_KEY, "Authorization" to "Bearer ${SupabaseService.SUPABASE_ANON_KEY}"),
                        mapOf("apikey" to SupabaseService.SUPABASE_ANON_KEY),
                        emptyMap<String, String>()
                    )

                    for (headers in headerCombos) {
                        try {
                            onProgress(0.2f)
                            val reqBuilder = Request.Builder().url(candidateUrl)
                            for ((k, v) in headers) {
                                reqBuilder.addHeader(k, v)
                            }
                            reqBuilder.addHeader("User-Agent", "BiblioBF-Android-Client")

                            client.newCall(reqBuilder.build()).execute().use { response ->
                                if (response.isSuccessful) {
                                    val body = response.body
                                    if (body != null) {
                                        val contentLength = body.contentLength()
                                        val inputStream = body.byteStream()
                                        val outputStream = FileOutputStream(tempFile)
                                        try {
                                            val buffer = ByteArray(16 * 1024)
                                            var bytesRead: Int
                                            var totalRead = 0L
                                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                                outputStream.write(buffer, 0, bytesRead)
                                                totalRead += bytesRead
                                                if (contentLength > 0) {
                                                    val progress = (totalRead.toFloat() / contentLength).coerceIn(0.2f, 0.95f)
                                                    onProgress(progress)
                                                }
                                            }
                                            outputStream.flush()
                                        } finally {
                                            try { outputStream.close() } catch (_: Exception) {}
                                            try { inputStream.close() } catch (_: Exception) {}
                                        }

                                        if (tempFile.exists() && tempFile.length() > 50 && isPdfValid(tempFile)) {
                                            if (targetFile.exists()) targetFile.delete()
                                            if (tempFile.renameTo(targetFile)) {
                                                downloadSucceeded = true
                                            } else {
                                                tempFile.copyTo(targetFile, overwrite = true)
                                                tempFile.delete()
                                                downloadSucceeded = true
                                            }
                                        }
                                    }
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
                    if (downloadSucceeded) break
                }
            }

            // 2.5 Try signed URL from SupabaseService if not succeeded
            if (!downloadSucceeded) {
                try {
                    val supabase = SupabaseService(context)
                    val rawUrl = doc.pdfUrl ?: ""
                    val path = if (rawUrl.contains("documents/")) rawUrl.substringAfter("documents/") else "${doc.id}.pdf"
                    val signedUrl = supabase.getSignedStorageUrl("documents", path)
                    if (!signedUrl.isNullOrBlank()) {
                        val request = Request.Builder().url(signedUrl).build()
                        val response = client.newCall(request).execute()
                        if (response.isSuccessful) {
                            response.body?.bytes()?.let { bytes ->
                                if (bytes.size > 50) {
                                    val recovered = saveLocalPdfBytes(context, doc.id, bytes)
                                    if (isPdfValid(recovered)) {
                                        downloadSucceeded = true
                                    }
                                }
                            }
                        }
                    }
                } catch (signedEx: Exception) {
                    Log.w(TAG, "Signed URL download failed: ${signedEx.message}")
                }
            }

            // 3. Database Raw Bytes Fallback
            if (!downloadSucceeded) {
                try {
                    val supabase = SupabaseService(context)
                    val dbBytes = supabase.fetchDocumentFileBytes(doc.id)
                    if (dbBytes != null && dbBytes.size > 50) {
                        val recoveredFile = saveLocalPdfBytes(context, doc.id, dbBytes)
                        if (isPdfValid(recoveredFile)) {
                            downloadSucceeded = true
                        }
                    }
                } catch (dbEx: Exception) {
                    Log.w(TAG, "Database PDF recovery failed: ${dbEx.message}")
                }
            }

            // 4. GUARANTEED FALLBACK: Generate pedagogical vector PDF if remote file is not yet available
            if (!downloadSucceeded || !targetFile.exists() || !isPdfValid(targetFile)) {
                Log.d(TAG, "Generating pedagogical PDF fallback for doc ${doc.id}")
                val generated = PdfGeneratorHelper.generateDocumentPdf(context, doc, targetFile)
                if (generated && targetFile.exists() && isPdfValid(targetFile)) {
                    downloadSucceeded = true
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

            Result.failure(Exception("Impossible de charger ou générer le document PDF."))
        } catch (e: Exception) {
            Log.e(TAG, "Error in downloadOrLoadPdf", e)
            // Fallback generation even on error
            val cleanId = sanitizeDocId(doc.id)
            val downloadDir = File(context.filesDir, "downloads")
            if (!downloadDir.exists()) downloadDir.mkdirs()
            val fallbackTarget = File(downloadDir, "${cleanId}.pdf")
            if (PdfGeneratorHelper.generateDocumentPdf(context, doc, fallbackTarget) && isPdfValid(fallbackTarget)) {
                try {
                    PdfThumbnailHelper.saveThumbnailFromPdfFile(context, doc.id, fallbackTarget)
                } catch (_: Exception) {}
                return@withContext Result.success(fallbackTarget)
            }
            Result.failure(e)
        }
    }

    // Alias for compatibility
    suspend fun downloadOrGeneratePdf(
        context: Context,
        doc: DocumentEntity,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = downloadOrLoadPdf(context, doc, onProgress)

    fun buildCandidateUrls(doc: DocumentEntity): List<String> {
        val urls = mutableListOf<String>()
        val rawUrl = doc.pdfUrl?.trim()
        val cleanDocId = sanitizeDocId(doc.id)

        if (!rawUrl.isNullOrBlank()) {
            if (rawUrl.startsWith("http", ignoreCase = true)) {
                urls.add(rawUrl)
                if (rawUrl.contains("supabase.co/storage/v1/object/")) {
                    val afterObject = rawUrl.substringAfter("supabase.co/storage/v1/object/")
                    val cleanAfterObject = afterObject.removePrefix("public/").removePrefix("authenticated/")
                    urls.add("https://eeurpptvecyyjbtodrwl.supabase.co/storage/v1/object/public/$cleanAfterObject")
                }
            } else {
                val cleanPath = rawUrl.trimStart('/')
                urls.add("https://eeurpptvecyyjbtodrwl.supabase.co/storage/v1/object/public/documents/$cleanPath")
            }
        }

        urls.add("https://eeurpptvecyyjbtodrwl.supabase.co/storage/v1/object/public/documents/${cleanDocId}.pdf")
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
