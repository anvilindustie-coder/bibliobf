package com.example.data.download

import android.content.Context
import android.util.Log
import com.example.data.firebase.FirebaseService
import com.example.data.local.BibliobfDatabase
import com.example.data.model.DocumentEntity
import com.example.data.model.DownloadEntity
import com.example.util.NetworkHelper
import com.example.util.PdfStorageManager
import com.example.util.PdfThumbnailHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface DownloadStatus {
    object Idle : DownloadStatus
    data class Downloading(
        val progress: Float, // 0.0 to 1.0
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val speedKbps: Long = 0,
        val isResuming: Boolean = false
    ) : DownloadStatus
    object Completed : DownloadStatus
    data class Paused(val progress: Float, val bytesDownloaded: Long, val totalBytes: Long) : DownloadStatus
    data class Failed(val message: String, val canResume: Boolean) : DownloadStatus
}

object AppDownloadManager {
    private const val TAG = "AppDownloadManager"

    private val http11Client = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .dns(NetworkHelper.ipv4FirstDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val client = OkHttpClient.Builder()
        .dns(NetworkHelper.ipv4FirstDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val downloadScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _downloadStates = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val downloadStates: StateFlow<Map<String, DownloadStatus>> = _downloadStates.asStateFlow()

    fun getStatus(docId: String): DownloadStatus {
        return _downloadStates.value[docId] ?: DownloadStatus.Idle
    }

    fun formatSpeed(speedKbps: Long): String {
        return when {
            speedKbps <= 0L -> "Calcul..."
            speedKbps >= 1024L -> String.format(java.util.Locale.US, "%.1f Mo/s", speedKbps / 1024f)
            else -> "$speedKbps Ko/s"
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f Mo", safe / (1024f * 1024f))
            safe >= 1024L -> "${safe / 1024L} Ko"
            else -> "$safe o"
        }
    }

    private fun updateStatus(docId: String, status: DownloadStatus) {
        val current = _downloadStates.value.toMutableMap()
        if (status is DownloadStatus.Idle) {
            current.remove(docId)
        } else {
            current[docId] = status
        }
        _downloadStates.value = current
    }

    private fun parseEstimatedBytes(formatted: String): Long {
        return try {
            val lower = formatted.lowercase().trim()
            val num = Regex("[0-9.]+").find(lower)?.value?.toDoubleOrNull() ?: 2.0
            if (lower.contains("mo") || lower.contains("mb")) {
                (num * 1024 * 1024).toLong()
            } else if (lower.contains("ko") || lower.contains("kb")) {
                (num * 1024).toLong()
            } else {
                2 * 1024 * 1024L
            }
        } catch (_: Exception) {
            2 * 1024 * 1024L
        }
    }

    /**
     * Démarre ou reprend un téléchargement avec support de la persistance locale et reprise.
     */
    fun startDownload(
        context: Context,
        userId: String,
        doc: DocumentEntity,
        onComplete: (Boolean) -> Unit = {}
    ) {
        // Annuler tout job existant pour ce doc avant de lancer
        activeJobs[doc.id]?.cancel()

        val cleanUserId = userId.ifBlank { "default_student" }
        val estimatedTotalBytes = parseEstimatedBytes(doc.fileSizeFormatted)

        val job = downloadScope.launch {
            try {
                val db = BibliobfDatabase.getInstance(context)

                // 1. Vérifier si déjà présent en local
                val existing = PdfStorageManager.getLocalFile(context, doc.id)
                if (existing != null && PdfStorageManager.isPdfValid(existing)) {
                    val sizeFormatted = if (existing.length() > 1024 * 1024) {
                        String.format(java.util.Locale.US, "%.1f Mo", existing.length().toFloat() / (1024 * 1024))
                    } else {
                        "${(existing.length() / 1024).coerceAtLeast(1)} Ko"
                    }

                    db.interactionDao().recordDownload(
                        DownloadEntity(
                            id = "${cleanUserId}_${doc.id}",
                            userId = cleanUserId,
                            docId = doc.id,
                            localFilePath = existing.absolutePath,
                            fileSizeFormatted = sizeFormatted,
                            downloadedAt = System.currentTimeMillis()
                        )
                    )
                    db.documentDao().incrementDownloadCount(doc.id)

                    try {
                        PdfStorageManager.savePdfToPublicDownloads(context, doc, existing)
                        PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, doc)
                    } catch (_: Exception) {}

                    updateStatus(doc.id, DownloadStatus.Completed)
                    onComplete(true)
                    return@launch
                }

                val cleanDocId = PdfStorageManager.sanitizeDocId(doc.id)
                val downloadDir = File(context.filesDir, "downloads")
                if (!downloadDir.exists()) downloadDir.mkdirs()
                val targetFile = File(downloadDir, "${cleanDocId}.pdf")
                val partialFile = File(downloadDir, "part_${cleanDocId}.tmp")

                var existingBytes = if (partialFile.exists()) partialFile.length() else 0L
                val isResuming = existingBytes > 0

                val initialProgress = if (existingBytes > 0 && estimatedTotalBytes > 0) {
                    (existingBytes.toFloat() / estimatedTotalBytes).coerceIn(0f, 0.95f)
                } else 0.05f

                updateStatus(
                    doc.id,
                    DownloadStatus.Downloading(
                        progress = initialProgress,
                        bytesDownloaded = existingBytes,
                        totalBytes = estimatedTotalBytes,
                        isResuming = isResuming
                    )
                )

                val candidateUrls = PdfStorageManager.buildCandidateUrls(doc)
                var success = false

                if (candidateUrls.isNotEmpty()) {
                    for (candidateUrl in candidateUrls) {
                        if (!isActive) break

                        existingBytes = if (partialFile.exists()) partialFile.length() else 0L

                        val reqBuilder = Request.Builder().url(candidateUrl)
                        reqBuilder.addHeader("User-Agent", "BiblioBF-Downloader/2.0")

                        if (existingBytes > 0) {
                            reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                        }

                        try {
                            val activeClient = if (candidateUrl.contains("workers.dev", ignoreCase = true) || candidateUrl.contains("github", ignoreCase = true)) {
                                http11Client
                            } else {
                                client
                            }
                            activeClient.newCall(reqBuilder.build()).execute().use { response ->
                                val responseCode = response.code

                                if (response.isSuccessful || responseCode == 206) {
                                    val body = response.body
                                    if (body != null) {
                                        val contentLength = body.contentLength()
                                        val totalExpected = if (responseCode == 206 && contentLength > 0) {
                                            existingBytes + contentLength
                                        } else if (contentLength > 0) {
                                            existingBytes = 0L
                                            if (partialFile.exists()) partialFile.delete()
                                            contentLength
                                        } else {
                                            estimatedTotalBytes
                                        }

                                        val inputStream = body.byteStream()
                                        val raf = RandomAccessFile(partialFile, "rw")
                                        raf.seek(existingBytes)

                                        val buffer = ByteArray(16 * 1024)
                                        var downloadedNow = existingBytes
                                        val startTime = System.currentTimeMillis()
                                        var lastTime = startTime
                                        var lastBytes = downloadedNow
                                        var latestSpeedKbps = 0L

                                        try {
                                            var bytesRead = inputStream.read(buffer)
                                            while (isActive && bytesRead != -1) {
                                                raf.write(buffer, 0, bytesRead)
                                                downloadedNow += bytesRead

                                                val currentTime = System.currentTimeMillis()
                                                val deltaTime = currentTime - lastTime
                                                if (deltaTime >= 120) {
                                                    val instantSpeed = (((downloadedNow - lastBytes) * 1000L) / (deltaTime.coerceAtLeast(1L) * 1024L)).coerceAtLeast(1L)
                                                    latestSpeedKbps = if (latestSpeedKbps == 0L) instantSpeed else ((latestSpeedKbps * 3L + instantSpeed * 2L) / 5L)
                                                    val prog = if (totalExpected > 0) {
                                                        (downloadedNow.toFloat() / totalExpected).coerceIn(0f, 0.99f)
                                                    } else 0.5f

                                                    updateStatus(
                                                        doc.id,
                                                        DownloadStatus.Downloading(
                                                            progress = prog,
                                                            bytesDownloaded = downloadedNow,
                                                            totalBytes = if (totalExpected > 0) totalExpected else estimatedTotalBytes,
                                                            speedKbps = latestSpeedKbps,
                                                            isResuming = isResuming
                                                        )
                                                    )
                                                    lastTime = currentTime
                                                    lastBytes = downloadedNow
                                                }

                                                bytesRead = inputStream.read(buffer)
                                            }
                                            if (isActive && downloadedNow > existingBytes) {
                                                val totalElapsed = (System.currentTimeMillis() - startTime).coerceAtLeast(40L)
                                                val avgSpeed = (((downloadedNow - existingBytes) * 1000L) / (totalElapsed * 1024L)).coerceAtLeast(1L)
                                                updateStatus(
                                                    doc.id,
                                                    DownloadStatus.Downloading(
                                                        progress = 0.99f,
                                                        bytesDownloaded = downloadedNow,
                                                        totalBytes = if (totalExpected > 0) totalExpected else downloadedNow,
                                                        speedKbps = if (latestSpeedKbps > 0L) latestSpeedKbps else avgSpeed,
                                                        isResuming = isResuming
                                                    )
                                                )
                                            }
                                        } finally {
                                            try { raf.close() } catch (_: Exception) {}
                                            try { inputStream.close() } catch (_: Exception) {}
                                        }

                                        if (!isActive) {
                                            val currentLen = if (partialFile.exists()) partialFile.length() else 0L
                                            updateStatus(
                                                doc.id,
                                                DownloadStatus.Paused(
                                                    progress = if (totalExpected > 0) (currentLen.toFloat() / totalExpected).coerceIn(0f, 1f) else 0f,
                                                    bytesDownloaded = currentLen,
                                                    totalBytes = totalExpected
                                                )
                                            )
                                            return@launch
                                        }

                                        if (partialFile.exists() && partialFile.length() > 50 && PdfStorageManager.isPdfValid(partialFile)) {
                                            if (targetFile.exists()) targetFile.delete()
                                            if (partialFile.renameTo(targetFile)) {
                                                success = true
                                            } else {
                                                partialFile.copyTo(targetFile, overwrite = true)
                                                partialFile.delete()
                                                success = true
                                            }
                                            break
                                        } else {
                                            // Non-PDF response (e.g. 404 HTML error page) - clear partial
                                            if (partialFile.exists()) partialFile.delete()
                                        }
                                    }
                                } else {
                                    // HTTP error (404, 403, 500)
                                    if (partialFile.exists()) partialFile.delete()
                                }
                            }
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            Log.w(TAG, "Échec tentative téléchargement URL: ${e.message}")
                            if (partialFile.exists()) partialFile.delete()
                        }
                    }
                }

                // Fallback Firestore chunked download (plan gratuit Spark) if HTTP URL download didn't succeed
                if (!success && isActive) {
                    try {
                        val firebase = FirebaseService(context)
                        val rawUrl = doc.pdfUrl?.trim().orEmpty()
                        val storagePaths = buildList {
                            if (rawUrl.isNotBlank() && !rawUrl.startsWith("http", ignoreCase = true)) {
                                add(rawUrl)
                            }
                            add("pdf_$cleanDocId")
                            val rawDocId = doc.id.trim().removeSuffix(".pdf")
                            if (rawDocId.isNotBlank()) add("pdf_$rawDocId")
                        }.distinct()

                        for (storagePath in storagePaths) {
                            val fbBytes = firebase.downloadStorageBytes(storagePath)
                            if (fbBytes != null && fbBytes.size > 50) {
                                val saved = PdfStorageManager.saveLocalPdfBytes(context, doc.id, fbBytes)
                                if (PdfStorageManager.isPdfValid(saved)) {
                                    if (saved.canonicalPath != targetFile.canonicalPath) {
                                        saved.copyTo(targetFile, overwrite = true)
                                    }
                                    success = true
                                    break
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Firestore chunked download fallback failed: ${e.message}")
                    }
                }

                // Si le téléchargement réseau n'a pas abouti, marquer comme échoué sans générer de faux document
                if (!success || !targetFile.exists() || !PdfStorageManager.isPdfValid(targetFile)) {
                    updateStatus(
                        doc.id,
                        DownloadStatus.Failed(
                            message = "Ce document n'est pas disponible pour le moment.",
                            canResume = false
                        )
                    )
                    onComplete(false)
                    return@launch
                }

                val finalTarget = targetFile
                if (finalTarget.exists() && finalTarget.length() > 50) {
                    val sizeFormatted = if (finalTarget.length() > 1024 * 1024) {
                        String.format(java.util.Locale.US, "%.1f Mo", finalTarget.length().toFloat() / (1024 * 1024))
                    } else {
                        "${(finalTarget.length() / 1024).coerceAtLeast(1)} Ko"
                    }

                    db.interactionDao().recordDownload(
                        DownloadEntity(
                            id = "${cleanUserId}_${doc.id}",
                            userId = cleanUserId,
                            docId = doc.id,
                            localFilePath = finalTarget.absolutePath,
                            fileSizeFormatted = sizeFormatted,
                            downloadedAt = System.currentTimeMillis()
                        )
                    )
                    db.documentDao().incrementDownloadCount(doc.id)

                    // Synchroniser uniquement le compteur de téléchargements vers Firestore sans écraser les autres champs
                    try {
                        val updated = db.documentDao().getDocumentByIdDirect(doc.id)
                        if (updated != null) {
                            FirebaseService(context).syncDocumentDownloadCount(updated)
                        }
                    } catch (_: Exception) {}

                    // Sauvegarde dans le dossier public et couverture
                    try {
                        PdfStorageManager.savePdfToPublicDownloads(context, doc, finalTarget)
                        PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, doc)
                    } catch (_: Exception) {}

                    updateStatus(doc.id, DownloadStatus.Completed)
                    onComplete(true)
                } else {
                    val canResume = partialFile.exists() && partialFile.length() > 0
                    updateStatus(
                        doc.id,
                        DownloadStatus.Failed(
                            message = "Échec du téléchargement. Veuillez vérifier votre connexion.",
                            canResume = canResume
                        )
                    )
                    onComplete(false)
                }
            } catch (e: CancellationException) {
                // Annulé
            } catch (e: Exception) {
                updateStatus(doc.id, DownloadStatus.Failed("Échec du téléchargement. Veuillez vérifier votre connexion.", canResume = true))
                onComplete(false)
            } finally {
                activeJobs.remove(doc.id)
            }
        }

        activeJobs[doc.id] = job
    }

    fun pauseDownload(docId: String) {
        val job = activeJobs[docId]
        if (job != null && job.isActive) {
            job.cancel()
        }
    }

    fun cancelDownload(context: Context, docId: String) {
        val job = activeJobs[docId]
        if (job != null) {
            job.cancel()
            activeJobs.remove(docId)
        }
        val cleanDocId = PdfStorageManager.sanitizeDocId(docId)
        val partialFile = File(File(context.filesDir, "downloads"), "part_${cleanDocId}.tmp")
        if (partialFile.exists()) {
            partialFile.delete()
        }
        updateStatus(docId, DownloadStatus.Idle)
    }
}
