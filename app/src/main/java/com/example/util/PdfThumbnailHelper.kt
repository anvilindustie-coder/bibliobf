package com.example.util

import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object PdfThumbnailHelper {
    private const val TAG = "PdfThumbnailHelper"
    private const val THUMB_WIDTH = 400

    // Cache mémoire pour affichage instantané sans relecture disque ni flash Coil
    private val memoryCache = LruCache<String, Bitmap>(48)
    private val failedCoverTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val FAILED_COVER_RETRY_MS = 5L * 60L * 1000L

    private fun writeBytesAtomically(targetFile: File, bytes: ByteArray): Boolean {
        return try {
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tempFile = File(parent, "${targetFile.name}.${System.nanoTime()}.tmp")
            FileOutputStream(tempFile).use { out ->
                out.write(bytes)
                out.flush()
            }
            if (targetFile.exists()) targetFile.delete()
            val renamed = tempFile.renameTo(targetFile)
            if (!renamed) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile.exists() && targetFile.length() > 50
        } catch (e: Throwable) {
            Log.w(TAG, "writeBytesAtomically error: ${e.message}")
            false
        }
    }

    private fun decodeBoundedBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.size <= 50) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > THUMB_WIDTH * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeBoundedBitmap(file: File): Bitmap? {
        if (!file.exists() || !file.isFile || file.length() <= 50) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > THUMB_WIDTH * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun isValidImageBytes(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.size <= 50) return false
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun getFromMemory(docId: String): Bitmap? = memoryCache.get(docId.trim())
    fun putInMemory(docId: String, bitmap: Bitmap) { memoryCache.put(docId.trim(), bitmap) }

    fun clearCoverCache(context: Context, docId: String) {
        try {
            val cleanId = docId.trim()
            val rawId = cleanId.removePrefix("doc_")
            memoryCache.remove(cleanId)
            memoryCache.remove(rawId)
            failedCoverTimestamps.remove(cleanId)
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

    private const val MAX_COVER_IMAGE_BYTES = 2L * 1024L * 1024L

    private val generatingMutex = kotlinx.coroutines.sync.Mutex()
    private val renderSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val activeGenerations = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val deadCoverReported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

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

            val out = ByteArrayOutputStream()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
            } else {
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, 85, out)
            }
            val bytes = out.toByteArray()
            if (bytes.size <= 50) return null

            writeBytesAtomically(permanentFile, bytes)
            runCatching { writeBytesAtomically(cacheFile, bytes) }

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
     * Charge le Bitmap directement depuis le cache mémoire / disque ou le résout sans scintillement.
     */
    suspend fun loadCoverBitmapOrCreate(context: Context, doc: DocumentEntity): Bitmap? = withContext(Dispatchers.IO) {
        val cleanId = doc.id.trim()
        getFromMemory(cleanId)?.let { return@withContext it }

        val localFile = getLocalCoverFile(context, cleanId)
        if (localFile != null) {
            decodeBoundedBitmap(localFile)?.let { bmp ->
                putInMemory(cleanId, bmp)
                return@withContext bmp
            }
        }

        val resolved = ensureCoverDownloadedAndSaved(context, doc)
        getFromMemory(cleanId)?.let { return@withContext it }
        if (resolved != null && resolved.exists()) {
            decodeBoundedBitmap(resolved)?.let { bmp ->
                putInMemory(cleanId, bmp)
                return@withContext bmp
            }
        }
        null
    }

    /**
     * Télécharge la couverture distante ou l'extrait du PDF local pour garantir sa présence hors-ligne.
     */
    suspend fun ensureCoverDownloadedAndSaved(context: Context, doc: DocumentEntity): File? = withContext(Dispatchers.IO) {
        val docId = doc.id.trim()

        // 1. Déjà existant localement ?
        val existing = getLocalCoverFile(context, docId)
        if (existing != null && existing.exists() && existing.length() > 50) {
            if (getFromMemory(docId) == null) {
                decodeBoundedBitmap(existing)?.let { putInMemory(docId, it) }
            }
            return@withContext existing
        }

        val lastFailAt = failedCoverTimestamps[docId] ?: 0L
        if (lastFailAt > 0L && (System.currentTimeMillis() - lastFailAt) < FAILED_COVER_RETRY_MS) {
            return@withContext null
        }

        if (!activeGenerations.add(docId)) {
            return@withContext existing ?: getLocalCoverFile(context, docId)
        }

        try {
            return@withContext renderSemaphore.withPermit {
                getLocalCoverFile(context, docId)?.let { cached ->
                    if (cached.exists() && cached.length() > 50) {
                        if (getFromMemory(docId) == null) {
                            decodeBoundedBitmap(cached)?.let { putInMemory(docId, it) }
                        }
                        return@withPermit cached
                    }
                }

                // 2. Si URL/chemin de couverture disponible
                val coverUrl = doc.coverUrl?.trim()
                if (!coverUrl.isNullOrBlank()) {
                    if (coverUrl.startsWith("data:image", ignoreCase = true) && coverUrl.contains("base64,")) {
                        try {
                            val b64 = coverUrl.substringAfter("base64,")
                            val bytes = Base64.decode(b64, Base64.DEFAULT)
                            if (isValidImageBytes(bytes)) {
                                decodeBoundedBitmap(bytes)?.let { putInMemory(docId, it) }
                                val permanentFile = File(File(context.filesDir, "covers"), "cover_${docId}.webp")
                                if (writeBytesAtomically(permanentFile, bytes)) {
                                    failedCoverTimestamps.remove(docId)
                                    return@withPermit permanentFile
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d(TAG, "Décodage coverUrl Base64 échoué: ${e.message}")
                        }
                    } else if (coverUrl.startsWith(FirebaseService.FIRESTORE_FILE_PREFIX, ignoreCase = true)) {
                        try {
                            val bytes = FirebaseService(context).downloadStorageBytes(coverUrl)
                            if (isValidImageBytes(bytes) && bytes != null) {
                                decodeBoundedBitmap(bytes)?.let { putInMemory(docId, it) }
                                val permanentFile = File(File(context.filesDir, "covers"), "cover_${docId}.webp")
                                if (writeBytesAtomically(permanentFile, bytes)) {
                                    failedCoverTimestamps.remove(docId)
                                    return@withPermit permanentFile
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d(TAG, "Téléchargement coverUrl Firestore échoué: ${e.message}")
                        }
                    } else if (!coverUrl.startsWith("http", ignoreCase = true)) {
                        val localCover = File(coverUrl)
                        if (localCover.exists() && localCover.length() > 50) {
                            decodeBoundedBitmap(localCover)?.let { putInMemory(docId, it) }
                            failedCoverTimestamps.remove(docId)
                            return@withPermit localCover
                        }
                    } else {
                        try {
                            val bytes = NetworkHelper.downloadBytesResilient(
                                url = coverUrl,
                                userAgent = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
                                maxBytes = MAX_COVER_IMAGE_BYTES
                            )
                            if (isValidImageBytes(bytes) && bytes != null) {
                                decodeBoundedBitmap(bytes)?.let { putInMemory(docId, it) }
                                val permanentFile = File(File(context.filesDir, "covers"), "cover_${docId}.webp")
                                if (writeBytesAtomically(permanentFile, bytes)) {
                                    failedCoverTimestamps.remove(docId)
                                    return@withPermit permanentFile
                                }
                            } else if (deadCoverReported.add(docId)) {
                                AppErrorReporter.reportNonFatal(
                                    context = context,
                                    category = "THUMBNAIL",
                                    title = "Miniature distante invalide ou expirée",
                                    details = "coverUrl inaccessible (${coverUrl.take(120)})",
                                    docId = docId,
                                    docTitle = doc.title,
                                    screen = "ThumbnailLoader"
                                )
                            }
                        } catch (e: Throwable) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            Log.d(TAG, "Téléchargement direct coverUrl non disponible: ${e.message}")
                            if (deadCoverReported.add(docId)) {
                                AppErrorReporter.reportNonFatal(
                                    context = context,
                                    category = "THUMBNAIL",
                                    title = "Erreur chargement miniature",
                                    details = coverUrl.take(120),
                                    docId = docId,
                                    docTitle = doc.title,
                                    screen = "ThumbnailLoader",
                                    throwable = e
                                )
                            }
                        }
                    }
                }

                // 3. Extraction légère uniquement depuis le fichier PDF déjà présent sur l'appareil
                val localPdf = PdfStorageManager.getLocalFile(context, docId)
                if (localPdf != null && localPdf.exists() && localPdf.isFile && localPdf.length() > 100) {
                    val generatedFile = saveThumbnailFromPdfFile(context, docId, localPdf)
                    if (generatedFile != null && generatedFile.exists()) {
                        failedCoverTimestamps.remove(docId)
                        return@withPermit generatedFile
                    }
                }

                // 4. Fallback pour les documents scannés : utiliser la 1ère image de imageUrisJson
                val rawScanJson = doc.imageUrisJson?.trim().orEmpty()
                if (rawScanJson.startsWith("[")) {
                    val firstScanRef = try {
                        val arr = JSONArray(rawScanJson)
                        (0 until arr.length()).firstNotNullOfOrNull { idx ->
                            arr.optString(idx, "").trim().takeIf { it.isNotBlank() }
                        }
                    } catch (_: Throwable) {
                        null
                    }
                    if (!firstScanRef.isNullOrBlank()) {
                        val mediaFile = resolveRemoteMediaToFile(context, firstScanRef)
                        if (mediaFile != null && mediaFile.exists()) {
                            val bmp = decodeBoundedBitmap(mediaFile)
                            if (bmp != null) {
                                val saved = saveBitmapToLocalCovers(context, docId, bmp)
                                if (saved != null && saved.exists()) {
                                    failedCoverTimestamps.remove(docId)
                                    return@withPermit saved
                                }
                            }
                        }
                    }
                }

                val finalExisting = getLocalCoverFile(context, docId)
                if (finalExisting == null) {
                    failedCoverTimestamps[docId] = System.currentTimeMillis()
                }
                finalExisting
            }
        } catch (e: Throwable) {
            Log.w(TAG, "ensureCoverDownloadedAndSaved safe error: ${e.message}")
            failedCoverTimestamps[docId] = System.currentTimeMillis()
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
                    NetworkHelper.downloadBytesResilient(clean)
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

    fun isCoverOnGithubOrRelay(coverUrl: String?): Boolean {
        val url = coverUrl?.trim()?.lowercase().orEmpty()
        return url.startsWith("https://") &&
            (url.contains("github") || url.contains("workers.dev"))
    }

    private fun compressBitmapToWebpBytes(bitmap: Bitmap): ByteArray {
        val scaled = if (bitmap.width > THUMB_WIDTH && bitmap.width > 0 && bitmap.height > 0) {
            val targetH = ((THUMB_WIDTH.toFloat() / bitmap.width.toFloat()) * bitmap.height)
                .toInt().coerceIn(200, 700)
            Bitmap.createScaledBitmap(bitmap, THUMB_WIDTH, targetH, true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, out)
        } else {
            @Suppress("DEPRECATION")
            scaled.compress(Bitmap.CompressFormat.WEBP, 85, out)
        }
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    /**
     * Outil Admin : extrait la miniature WebP légère d'un document (depuis coverUrl existante,
     * cache local, PDF distant ou 1ère page scannée), la téléverse sur GitHub via le relais,
     * puis met à jour `coverUrl` dans Room + Firestore.
     */
    suspend fun repairAndUploadThumbnailForAdmin(
        context: Context,
        doc: DocumentEntity,
        firebaseService: FirebaseService,
        repository: com.example.data.repository.BibliobfRepository
    ): Result<String> = withContext(Dispatchers.IO) {
        val docId = doc.id.trim()
        try {
            val currentCover = doc.coverUrl?.trim().orEmpty()
            var candidateWebp: ByteArray? = null

            // 1. Si une image existe déjà via HTTP (ex: ancien Supabase), Firestore ou Base64
            if (currentCover.isNotBlank()) {
                val existingFile = resolveRemoteMediaToFile(context, currentCover, "covers_tmp")
                if (existingFile != null && existingFile.exists()) {
                    val rawBytes = existingFile.readBytes()
                    if (isValidImageBytes(rawBytes)) {
                        if (isCoverOnGithubOrRelay(currentCover)) {
                            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)?.let { bmp ->
                                saveBitmapToLocalCovers(context, docId, bmp)
                            }
                            return@withContext Result.success(currentCover)
                        }
                        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                        if (bmp != null) {
                            candidateWebp = compressBitmapToWebpBytes(bmp)
                            bmp.recycle()
                        }
                    }
                }
            }

            // 2. Fichier de couverture déjà généré localement
            if (candidateWebp == null) {
                val localCover = getLocalCoverFile(context, docId)
                if (localCover != null && localCover.exists()) {
                    val bytes = localCover.readBytes()
                    if (isValidImageBytes(bytes)) {
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            candidateWebp = compressBitmapToWebpBytes(bmp)
                            bmp.recycle()
                        }
                    }
                }
            }

            // 3. PDF local ou téléchargé côté Admin uniquement
            if (candidateWebp == null && !doc.pdfUrl.isNullOrBlank()) {
                val pdfFile = PdfStorageManager.getLocalFile(context, docId)
                    ?: PdfStorageManager.downloadRealPdfOnly(context, doc)
                if (pdfFile != null && pdfFile.exists() && PdfStorageManager.isPdfValid(pdfFile)) {
                    candidateWebp = renderFileToWebp(pdfFile)
                }
            }

            // 4. Documents scannés : 1ère page
            if (candidateWebp == null && !doc.imageUrisJson.isNullOrBlank()) {
                val firstRef = runCatching {
                    val arr = JSONArray(doc.imageUrisJson)
                    (0 until arr.length()).firstNotNullOfOrNull { idx ->
                        arr.optString(idx, "").trim().takeIf { it.isNotBlank() }
                    }
                }.getOrNull()
                if (!firstRef.isNullOrBlank()) {
                    val mediaFile = resolveRemoteMediaToFile(context, firstRef)
                    if (mediaFile != null && mediaFile.exists()) {
                        val bmp = BitmapFactory.decodeFile(mediaFile.absolutePath)
                        if (bmp != null) {
                            candidateWebp = compressBitmapToWebpBytes(bmp)
                            bmp.recycle()
                        }
                    }
                }
            }

            val finalBytes = candidateWebp
                ?: return@withContext Result.failure(IllegalStateException("Impossible d'extraire la page 1 pour ce document."))

            val uploadRes = firebaseService.uploadThumbnailImage(docId, finalBytes)
            val newUrl = uploadRes.getOrElse { err ->
                return@withContext Result.failure(err)
            }

            repository.adminUpdateDocumentCoverUrl(docId, newUrl)
            BitmapFactory.decodeByteArray(finalBytes, 0, finalBytes.size)?.let { bmp ->
                saveBitmapToLocalCovers(context, docId, bmp)
            }
            Result.success(newUrl)
        } catch (t: Throwable) {
            Result.failure(t)
        }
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

