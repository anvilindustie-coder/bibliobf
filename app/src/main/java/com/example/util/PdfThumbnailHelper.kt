package com.example.util

import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Log
import android.util.LruCache
import com.example.data.firebase.FirebaseService
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object PdfThumbnailHelper {
    private const val TAG = "PdfThumbnailHelper"
    private const val THUMB_WIDTH = 400

    // Cache mémoire pour affichage instantané sans relecture disque
    private val memoryCache = LruCache<String, Bitmap>(30)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun getFromMemory(docId: String): Bitmap? = memoryCache.get(docId.trim())
    fun putInMemory(docId: String, bitmap: Bitmap) { memoryCache.put(docId.trim(), bitmap) }

    fun clearCoverCache(context: Context, docId: String) {
        try {
            val cleanId = docId.trim()
            val rawId = cleanId.removePrefix("doc_")
            memoryCache.remove(cleanId)
            memoryCache.remove(rawId)
            val candidates = listOf(
                File(File(context.filesDir, "covers"), "cover_${cleanId}.webp"),
                File(File(context.filesDir, "covers"), "cover_${rawId}.webp"),
                File(File(context.filesDir, "covers"), "thumb_${cleanId}.webp"),
                File(File(context.filesDir, "covers"), "thumb_${rawId}.webp"),
                File(File(context.cacheDir, "pdf_thumbnails"), "thumb_${cleanId}.webp"),
                File(File(context.cacheDir, "pdf_thumbnails"), "thumb_${rawId}.webp"),
                File(File(context.cacheDir, "pdf_thumbnails"), "cover_${cleanId}.webp")
            )
            for (candidate in candidates) {
                if (candidate.exists()) {
                    candidate.delete()
                }
            }
        } catch (_: Exception) {}
    }

    private const val MAX_THUMB_PDF_BYTES = 6L * 1024L * 1024L

    private val generatingMutex = kotlinx.coroutines.sync.Mutex()
    private val renderSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val activeGenerations = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Recherche le fichier image local de couverture déjà stocké sur l'appareil.
     */
    fun getLocalCoverFile(context: Context, docId: String): File? {
        val cleanId = docId.trim()
        val rawId = cleanId.removePrefix("doc_")
        val candidates = listOf(
            File(File(context.filesDir, "covers"), "cover_${cleanId}.webp"),
            File(File(context.filesDir, "covers"), "cover_${rawId}.webp"),
            File(File(context.filesDir, "covers"), "thumb_${cleanId}.webp"),
            File(File(context.filesDir, "covers"), "thumb_${rawId}.webp"),
            File(File(context.cacheDir, "pdf_thumbnails"), "thumb_${cleanId}.webp"),
            File(File(context.cacheDir, "pdf_thumbnails"), "thumb_${rawId}.webp"),
            File(File(context.cacheDir, "pdf_thumbnails"), "cover_${cleanId}.webp")
        )
        for (candidate in candidates) {
            if (candidate.exists() && candidate.isFile && candidate.length() > 50) {
                return candidate
            }
        }
        return null
    }

    /**
     * Sauvegarde une image Bitmap en tant que vignette locale permanente et en cache.
     */
    fun saveBitmapToLocalCovers(context: Context, docId: String, bitmap: Bitmap): File? {
        return try {
            val cleanId = docId.trim()
            putInMemory(cleanId, bitmap)

            val permanentDir = File(context.filesDir, "covers")
            if (!permanentDir.exists()) permanentDir.mkdirs()
            val permanentFile = File(permanentDir, "cover_${cleanId}.webp")

            val cacheDir = File(context.cacheDir, "pdf_thumbnails")
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val cacheFile = File(cacheDir, "thumb_${cleanId}.webp")

            FileOutputStream(permanentFile).use { out ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
                } else {
                    @Suppress("DEPRECATION")
                    bitmap.compress(Bitmap.CompressFormat.WEBP, 85, out)
                }
                out.flush()
            }

            try {
                FileOutputStream(cacheFile).use { out ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
                    } else {
                        @Suppress("DEPRECATION")
                        bitmap.compress(Bitmap.CompressFormat.WEBP, 85, out)
                    }
                    out.flush()
                }
            } catch (_: Exception) {}

            if (permanentFile.exists() && permanentFile.length() > 50) permanentFile else null
        } catch (e: Exception) {
            Log.w(TAG, "Erreur sauvegarde bitmap couverture: ${e.message}")
            null
        }
    }

    /**
     * Extrait et sauvegarde la vignette depuis un fichier PDF local.
     */
    fun saveThumbnailFromPdfFile(context: Context, docId: String, pdfFile: File): File? {
        if (!pdfFile.exists() || !pdfFile.isFile || pdfFile.length() < 100) return null
        val bitmap = renderFirstPage(pdfFile) ?: return null
        return saveBitmapToLocalCovers(context, docId, bitmap)
    }

    /**
     * Télécharge la couverture distante ou l'extrait du PDF local pour garantir sa présence hors-ligne.
     */
    suspend fun ensureCoverDownloadedAndSaved(context: Context, doc: DocumentEntity): File? = withContext(Dispatchers.IO) {
        val docId = doc.id.trim()

        // 1. Déjà existant localement ?
        val existing = getLocalCoverFile(context, docId)
        if (existing != null && existing.exists() && existing.length() > 50) {
            return@withContext existing
        }

        if (!activeGenerations.add(docId)) {
            // Déjà en cours de traitement par une autre coroutine
            return@withContext existing ?: getLocalCoverFile(context, docId)
        }

        try {
            return@withContext renderSemaphore.withPermit {
                // Re-check after acquiring permit
                getLocalCoverFile(context, docId)?.let { cached ->
                    if (cached.exists() && cached.length() > 50) return@withPermit cached
                }

                // 2. Si URL/chemin de couverture disponible
                val coverUrl = doc.coverUrl?.trim()
                if (!coverUrl.isNullOrBlank()) {
                    if (coverUrl.startsWith("data:image", ignoreCase = true) && coverUrl.contains("base64,")) {
                        try {
                            val b64 = coverUrl.substringAfter("base64,")
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            if (bytes.size > 50) {
                                val permanentDir = File(context.filesDir, "covers")
                                if (!permanentDir.exists()) permanentDir.mkdirs()
                                val permanentFile = File(permanentDir, "cover_${docId}.webp")
                                FileOutputStream(permanentFile).use { it.write(bytes); it.flush() }
                                if (permanentFile.exists() && permanentFile.length() > 50) {
                                    return@withPermit permanentFile
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d(TAG, "Décodage coverUrl Base64 échoué: ${e.message}")
                        }
                    } else if (coverUrl.startsWith(FirebaseService.FIRESTORE_FILE_PREFIX, ignoreCase = true)) {
                        try {
                            val bytes = FirebaseService(context).downloadStorageBytes(coverUrl)
                            if (bytes != null && bytes.size > 50) {
                                val permanentDir = File(context.filesDir, "covers")
                                if (!permanentDir.exists()) permanentDir.mkdirs()
                                val permanentFile = File(permanentDir, "cover_${docId}.webp")
                                FileOutputStream(permanentFile).use { it.write(bytes); it.flush() }
                                if (permanentFile.exists() && permanentFile.length() > 50) {
                                    return@withPermit permanentFile
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d(TAG, "Téléchargement coverUrl Firestore échoué: ${e.message}")
                        }
                    } else if (!coverUrl.startsWith("http", ignoreCase = true)) {
                        val localCover = File(coverUrl)
                        if (localCover.exists() && localCover.length() > 50) {
                            return@withPermit localCover
                        }
                    } else {
                        try {
                            val req = Request.Builder().url(coverUrl).build()
                            httpClient.newCall(req).execute().use { resp ->
                                if (resp.isSuccessful) {
                                    val bytes = resp.body?.bytes()
                                    if (bytes != null && bytes.size > 50) {
                                        val permanentDir = File(context.filesDir, "covers")
                                        if (!permanentDir.exists()) permanentDir.mkdirs()
                                        val permanentFile = File(permanentDir, "cover_${docId}.webp")
                                        FileOutputStream(permanentFile).use { it.write(bytes); it.flush() }
                                        if (permanentFile.exists() && permanentFile.length() > 50) {
                                            return@withPermit permanentFile
                                        }
                                    }
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d(TAG, "Téléchargement direct coverUrl non disponible: ${e.message}")
                        }
                    }
                }

                // 3. Extraction depuis le fichier PDF local existant
                val localPdf = PdfStorageManager.getLocalFile(context, docId)
                if (localPdf != null && localPdf.exists() && localPdf.isFile && localPdf.length() > 100) {
                    val generatedFile = saveThumbnailFromPdfFile(context, docId, localPdf)
                    if (generatedFile != null && generatedFile.exists()) return@withPermit generatedFile
                }

                // 4. Si fichier distant disponible en ligne, télécharger en streaming (max 6 Mo) pour extraire la page 1 sans saturer la RAM
                val fileUrl = doc.pdfUrl?.trim()
                if (!fileUrl.isNullOrBlank() && fileUrl.startsWith("http", ignoreCase = true)) {
                    val tempPdf = File(context.cacheDir, "temp_thumb_${docId.hashCode()}_${System.nanoTime()}.pdf")
                    try {
                        val req = Request.Builder().url(fileUrl).build()
                        httpClient.newCall(req).execute().use { resp ->
                            val body = resp.body
                            val contentLen = body?.contentLength() ?: -1L
                            if (resp.isSuccessful && body != null && (contentLen <= 0L || contentLen <= MAX_THUMB_PDF_BYTES)) {
                                var totalCopied = 0L
                                var withinLimit = true
                                body.byteStream().use { input ->
                                    FileOutputStream(tempPdf).use { output ->
                                        val buf = ByteArray(16 * 1024)
                                        var read: Int
                                        while (input.read(buf).also { read = it } != -1) {
                                            totalCopied += read
                                            if (totalCopied > MAX_THUMB_PDF_BYTES) {
                                                withinLimit = false
                                                break
                                            }
                                            output.write(buf, 0, read)
                                        }
                                        output.flush()
                                    }
                                }
                                if (withinLimit && totalCopied > 100 && PdfStorageManager.isPdfValid(tempPdf)) {
                                    val generatedFile = saveThumbnailFromPdfFile(context, docId, tempPdf)
                                    if (generatedFile != null && generatedFile.exists()) {
                                        return@withPermit generatedFile
                                    }
                                }
                            }
                        }
                    } catch (e: Throwable) {
                        Log.d(TAG, "Extraction page 1 depuis URL distante non disponible: ${e.message}")
                    } finally {
                        if (tempPdf.exists()) tempPdf.delete()
                    }
                }

                getLocalCoverFile(context, docId)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "ensureCoverDownloadedAndSaved safe error: ${e.message}")
            return@withContext getLocalCoverFile(context, docId)
        } finally {
            activeGenerations.remove(docId)
        }
    }

    /**
     * Résout n'importe quelle référence média (fichier local, firestore://file/..., data:image/..., http...)
     * vers un fichier local permanent pour un affichage rapide et hors-ligne.
     */
    suspend fun resolveRemoteMediaToFile(
        context: Context,
        ref: String?,
        cacheSubDir: String = "scanned_media"
    ): File? = withContext(Dispatchers.IO) {
        val clean = ref?.trim() ?: return@withContext null
        if (clean.isBlank()) return@withContext null

        val directFile = File(clean)
        if (clean.startsWith("/") && directFile.exists() && directFile.length() > 50) {
            return@withContext directFile
        }

        val mediaDir = File(context.filesDir, cacheSubDir).apply {
            if (!exists()) mkdirs()
        }
        val safeName = if (clean.startsWith("data:", ignoreCase = true)) {
            "b64_${clean.length}_${clean.hashCode().toUInt()}"
        } else {
            clean
                .removePrefix(FirebaseService.FIRESTORE_FILE_PREFIX)
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .takeLast(80)
                .ifBlank { "media_${clean.hashCode().toUInt()}" }
        }
        val ext = if (clean.contains("webp", ignoreCase = true)) ".webp" else ".jpg"
        val cachedFile = File(mediaDir, if (safeName.endsWith(ext)) safeName else "$safeName$ext")
        if (cachedFile.exists() && cachedFile.length() > 50) {
            return@withContext cachedFile
        }

        try {
            val bytes: ByteArray? = when {
                clean.startsWith("data:image", ignoreCase = true) && clean.contains("base64,") -> {
                    Base64.decode(clean.substringAfter("base64,"), Base64.DEFAULT)
                }
                clean.startsWith(FirebaseService.FIRESTORE_FILE_PREFIX, ignoreCase = true) -> {
                    FirebaseService(context).downloadStorageBytes(clean)
                }
                clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true) -> {
                    httpClient.newCall(Request.Builder().url(clean).build()).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.bytes() else null
                    }
                }
                else -> null
            }
            if (bytes != null && bytes.size > 50) {
                FileOutputStream(cachedFile).use { it.write(bytes); it.flush() }
                if (cachedFile.exists() && cachedFile.length() > 50) return@withContext cachedFile
            }
        } catch (e: Throwable) {
            Log.w(TAG, "resolveRemoteMediaToFile warning for $clean: ${e.message}")
        }
        null
    }

    /**
     * Alias utilisé par les vues Compose pour récupérer ou extraire la couverture réelle.
     */
    suspend fun getOrCreateThumbnailFile(context: Context, doc: DocumentEntity): File? =
        ensureCoverDownloadedAndSaved(context, doc)

    /**
     * Ne précharge plus en masse pour économiser la mémoire et la bande passante.
     */
    fun preloadThumbnails(context: Context, docs: List<DocumentEntity>) {
        // Déchargé : chargement à la demande uniquement pour préserver la mémoire
    }

    /**
     * Génère la vignette WebP de la 1ère page d'un PDF à partir de ses octets.
     */
    suspend fun extractFirstPageWebp(context: Context, docId: String, pdfBytes: ByteArray): ByteArray? = withContext(Dispatchers.IO) {
        if (pdfBytes.size < 50) return@withContext null
        val tempPdf = File(context.cacheDir, "temp_render_${docId.hashCode()}_${System.nanoTime()}.pdf")
        try {
            FileOutputStream(tempPdf).use { it.write(pdfBytes); it.flush() }
            val thumbBytes = renderFileToWebp(tempPdf)
            
            if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                val permanentDir = File(context.filesDir, "covers")
                if (!permanentDir.exists()) permanentDir.mkdirs()
                val localFile = File(permanentDir, "cover_${docId.trim()}.webp")
                FileOutputStream(localFile).use { it.write(thumbBytes); it.flush() }
            }
            thumbBytes
        } catch (e: Throwable) {
            Log.e(TAG, "Erreur extraction vignette: ${e.message}")
            null
        } finally {
            if (tempPdf.exists()) tempPdf.delete()
        }
    }

    /**
     * Rendu natif de la page 0 en ARGB_8888 (seul format supporté par PdfRenderer).
     */
    fun renderFileToWebp(pdfFile: File): ByteArray? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        var bitmap: Bitmap? = null
        val out = ByteArrayOutputStream()

        return try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) return null

            page = renderer.openPage(0)
            val pw = page.width.coerceAtLeast(1)
            val ph = page.height.coerceAtLeast(1)

            val targetWidth = THUMB_WIDTH
            val targetHeight = ((targetWidth.toFloat() / pw.toFloat()) * ph).toInt().coerceIn(400, 600)

            bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
            } else {
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, 85, out)
            }
            out.toByteArray()
        } catch (e: Throwable) {
            Log.e(TAG, "Erreur PdfRenderer: ${e.message}")
            null
        } finally {
            try { page?.close() } catch (_: Throwable) {}
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
            try { bitmap?.recycle() } catch (_: Throwable) {}
        }
    }

    fun renderFirstPage(pdfFile: File): Bitmap? {
        if (!pdfFile.exists() || !pdfFile.isFile || pdfFile.length() < 50) return null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null

        return try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY) ?: return null
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) return null

            page = renderer.openPage(0)
            val pageWidth = page.width.coerceAtLeast(1)
            val pageHeight = page.height.coerceAtLeast(1)

            val targetWidth = THUMB_WIDTH
            val targetHeight = ((targetWidth.toFloat() / pageWidth.toFloat()) * pageHeight).toInt().coerceIn(400, 600)

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (e: Throwable) {
            Log.w(TAG, "Rendu page 0 indisponible pour ${pdfFile.name}: ${e.message}")
            null
        } finally {
            try { page?.close() } catch (_: Throwable) {}
            try { renderer?.close() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    suspend fun generateThumbnailBytesFromPdfBytes(context: Context, pdfBytes: ByteArray): ByteArray? =
        extractFirstPageWebp(context, "temp_${System.currentTimeMillis()}", pdfBytes)

    suspend fun generateThumbnailBytes(context: Context, pdfBytes: ByteArray): ByteArray? =
        generateThumbnailBytesFromPdfBytes(context, pdfBytes)

    suspend fun getExactPageCountFromUri(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext 1
            val renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            renderer.close()
            pfd.close()
            count.coerceAtLeast(1)
        } catch (_: Throwable) {
            1
        }
    }

    suspend fun getExactPageCount(context: Context, pdfBytes: ByteArray): Int = withContext(Dispatchers.IO) {
        if (pdfBytes.size < 50) return@withContext 1
        val tempPdf = File(context.cacheDir, "temp_count_${System.currentTimeMillis()}.pdf")
        try {
            FileOutputStream(tempPdf).use { it.write(pdfBytes); it.flush() }
            val pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            renderer.close()
            pfd.close()
            count.coerceAtLeast(1)
        } catch (e: Exception) {
            1
        } finally {
            if (tempPdf.exists()) tempPdf.delete()
        }
    }
}

