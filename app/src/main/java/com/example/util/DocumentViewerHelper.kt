package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.DocumentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object DocumentViewerHelper {

    fun openPdfExternally(context: Context, doc: DocumentEntity) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                Toast.makeText(context, "Ouverture du document PDF...", Toast.LENGTH_SHORT).show()

                val localPdf = withContext(Dispatchers.IO) {
                    var file = PdfStorageManager.getLocalFile(context, doc.id)
                    if (file == null || !file.exists()) {
                        val result = PdfStorageManager.downloadPdf(context, doc) {}
                        file = result.getOrNull()
                    }
                    file
                }

                if (localPdf == null || !localPdf.exists()) {
                    Toast.makeText(context, "Impossible de charger le fichier PDF.", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val exportDir = File(context.cacheDir, "external_view")
                if (!exportDir.exists()) exportDir.mkdirs()

                val safeTitle = doc.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(35)
                val viewFile = File(exportDir, "BiblioBF_${doc.gradeLevel}_$safeTitle.pdf")
                localPdf.copyTo(viewFile, overwrite = true)

                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    viewFile
                )

                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                val chooser = Intent.createChooser(intent, "Ouvrir le PDF avec...")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)

            } catch (e: Exception) {
                Toast.makeText(context, "Erreur d'ouverture externe : ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
