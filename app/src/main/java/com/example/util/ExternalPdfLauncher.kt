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
        val hasScannedJson = raw.startsWith("[") && (raw.contains(".jpg") || raw.contains(".jpeg") || raw.contains("/scanned_documents/"))
        val hasScannedType = doc.docType.contains("Scanné", ignoreCase = true) || doc.category.contains("Scanné", ignoreCase = true)
        val hasImageUris = !doc.imageUrisJson.isNullOrBlank()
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
        onError: (String) -> Unit = {}
    ) {
        scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                onStatusChange(true, "Préparation du document PDF...")
            }
            try {
                var file = PdfStorageManager.getLocalFile(context, doc.id)
                if (file == null || !file.exists() || file.length() < 50) {
                    withContext(Dispatchers.Main) {
                        onStatusChange(true, "Téléchargement du document PDF...")
                    }
                    val result = PdfStorageManager.downloadPdf(context, doc)
                    file = result.getOrNull()
                }

                withContext(Dispatchers.Main) {
                    onStatusChange(false, null)
                    if (file != null && file.exists() && PdfStorageManager.isPdfValid(file)) {
                        launchChooser(context, file, doc.title)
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
     * Launches the system Intent Chooser for a PDF file with read permission.
     */
    fun launchChooser(context: Context, file: File, title: String? = null) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooserTitle = if (!title.isNullOrBlank()) "Ouvrir « $title » avec..." else "Ouvrir le PDF avec..."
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
