package com.example.util

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object ExternalPdfLauncher {

    /**
     * Identifies if a document is a scanned document (images scannées)
     * which must be read inside the app, vs a standard PDF document
     * which must be opened in an external PDF reader chosen by the user.
     */
    fun isScannedDocument(doc: DocumentEntity?): Boolean {
        if (doc == null) return false
        val raw = doc.pdfSamplePagesJson.trim()
        val hasScannedJson = raw.startsWith("[") && (raw.contains(".jpg", ignoreCase = true) ||
            raw.contains(".jpeg", ignoreCase = true) || raw.contains(".png", ignoreCase = true) ||
            raw.contains("/scanned_documents/", ignoreCase = true))

        val rawImages = doc.imageUrisJson?.trim() ?: ""
        val hasImageUris = if (rawImages.startsWith("[")) {
            try {
                val arr = org.json.JSONArray(rawImages)
                (0 until arr.length()).any { arr.optString(it).isNotBlank() }
            } catch (_: Exception) {
                false
            }
        } else {
            rawImages.isNotBlank() && !rawImages.equals("null", ignoreCase = true)
        }

        val hasScannedType = (doc.docType.contains("Scanné", ignoreCase = true) ||
            doc.category.contains("Scanné", ignoreCase = true)) && doc.pdfUrl.isNullOrBlank()
        return hasScannedType || hasScannedJson || hasImageUris
    }

    /**
     * Prepares and opens a PDF file outside the app using the Android system Intent Chooser,
     * so that the user can choose their preferred PDF reader (Google Drive, Adobe Acrobat, etc.).
     */
    fun openPdfExternally(
        context: Context,
        doc: DocumentEntity,
        scope: CoroutineScope,
        onStatusChange: (Boolean, String?) -> Unit = { _, _ -> },
        onProgress: (Float) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                onStatusChange(true, "Préparation du document PDF...")
                onProgress(0.05f)
            }
            try {
                var file = PdfStorageManager.getLocalFile(context, doc.id)
                if (file == null || !file.exists() || file.length() < 50) {
                    withContext(Dispatchers.Main) {
                        onStatusChange(true, "Téléchargement du document PDF...")
                        onProgress(0.15f)
                    }
                    val result = PdfStorageManager.downloadPdf(context, doc) { progressVal ->
                        scope.launch(Dispatchers.Main) {
                            onProgress(progressVal)
                        }
                    }
                    file = result.getOrNull()
                }

                withContext(Dispatchers.Main) {
                    onProgress(1.0f)
                    onStatusChange(false, null)
                    if (file != null && file.exists() && PdfStorageManager.isPdfValid(file)) {
                        launchChooser(context, file, doc.title, doc)
                    } else {
                        onError("Ce document PDF n'est pas disponible pour le moment.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onStatusChange(false, null)
                    onError("Erreur d'ouverture : ${e.message}")
                }
            }
        }
    }

    /**
     * Launches the system Intent Chooser for a PDF file with a clean readable filename and read permission.
     */
    fun launchChooser(
        context: Context,
        file: File,
        title: String? = null,
        doc: DocumentEntity? = null
    ) {
        try {
            val stagedFile = try {
                val exportDir = File(context.cacheDir, "exports")
                if (!exportDir.exists()) exportDir.mkdirs()
                val cleanName = if (doc != null) {
                    PdfStorageManager.buildCleanPdfFileName(doc)
                } else {
                    val safeTitle = PdfStorageManager.sanitizeReadableSegment(title, 60).ifBlank { "Document" }
                    "BiblioBF - $safeTitle.pdf"
                }
                val cleanTarget = File(exportDir, cleanName)
                if (!cleanTarget.exists() || cleanTarget.length() != file.length()) {
                    file.copyTo(cleanTarget, overwrite = true)
                }
                cleanTarget
            } catch (_: Exception) {
                file
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                stagedFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                if (!title.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TITLE, PdfStorageManager.formatDisplayTitle(title))
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val displayTitle = title?.let { PdfStorageManager.formatDisplayTitle(it) }
            val chooserTitle = if (!displayTitle.isNullOrBlank()) "Ouvrir « $displayTitle » avec..." else "Ouvrir le PDF avec..."
            val chooser = Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Aucune application de lecture PDF trouvée. Veuillez installer un lecteur PDF (ex: Google Drive, Adobe Acrobat, WPS Office).",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
