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

object DocumentExportHelper {

    fun exportDocument(context: Context, doc: DocumentEntity) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                Toast.makeText(context, "Préparation du fichier PDF...", Toast.LENGTH_SHORT).show()

                val localPdf = withContext(Dispatchers.IO) {
                    var file = PdfStorageManager.getLocalFile(context, doc.id)
                    if (file == null || !file.exists()) {
                        val result = PdfStorageManager.downloadPdf(context, doc) {}
                        file = result.getOrNull()
                    }
                    file
                }

                if (localPdf == null || !localPdf.exists()) {
                    Toast.makeText(context, "Impossible de préparer le fichier PDF pour l'export.", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                // Copy to clean export name
                val exportDir = File(context.cacheDir, "exports")
                if (!exportDir.exists()) exportDir.mkdirs()

                val safeTitle = doc.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(35)
                val exportFile = File(exportDir, "BiblioBF_${doc.gradeLevel}_${doc.subject}_$safeTitle.pdf")
                localPdf.copyTo(exportFile, overwrite = true)

                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    exportFile
                )

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "BiblioBF : ${doc.title}")
                    putExtra(Intent.EXTRA_TEXT, "Voici le document PDF '${doc.title}' (${doc.gradeLevel} - ${doc.subject}) partagé depuis BiblioBF.")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                val chooser = Intent.createChooser(shareIntent, "Partager / Exporter le PDF vers...")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)

            } catch (e: Exception) {
                Toast.makeText(context, "Erreur lors de l'exportation : ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportMultipleDocuments(context: Context, docs: List<DocumentEntity>) {
        if (docs.isEmpty()) return
        if (docs.size == 1) {
            exportDocument(context, docs.first())
            return
        }

        CoroutineScope(Dispatchers.Main).launch {
            try {
                Toast.makeText(context, "Préparation de ${docs.size} fichiers...", Toast.LENGTH_SHORT).show()

                val uris = withContext(Dispatchers.IO) {
                    val exportDir = File(context.cacheDir, "exports")
                    if (!exportDir.exists()) exportDir.mkdirs()

                    val resultUris = ArrayList<Uri>()
                    for (doc in docs) {
                        var file = PdfStorageManager.getLocalFile(context, doc.id)
                        if (file == null || !file.exists()) {
                            val res = PdfStorageManager.downloadPdf(context, doc) {}
                            file = res.getOrNull()
                        }
                        if (file != null && file.exists()) {
                            val safeTitle = doc.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(30)
                            val exportFile = File(exportDir, "BiblioBF_${doc.gradeLevel}_${safeTitle}_${doc.id.takeLast(4)}.pdf")
                            file.copyTo(exportFile, overwrite = true)
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                exportFile
                            )
                            resultUris.add(uri)
                        }
                    }
                    resultUris
                }

                if (uris.isEmpty()) {
                    Toast.makeText(context, "Aucun fichier n'a pu être préparé pour le partage.", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/pdf"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    putExtra(Intent.EXTRA_SUBJECT, "BiblioBF : ${docs.size} documents partagés")
                    putExtra(Intent.EXTRA_TEXT, "Voici ${docs.size} documents partagés depuis l'application BiblioBF.")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                    val first = uris.first()
                    val clip = android.content.ClipData.newUri(context.contentResolver, "BiblioBF Documents", first)
                    for (idx in 1 until uris.size) {
                        clip.addItem(android.content.ClipData.Item(uris[idx]))
                    }
                    clipData = clip
                }

                val chooser = Intent.createChooser(shareIntent, "Partager ${uris.size} documents vers...")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(chooser)
            } catch (e: Exception) {
                Toast.makeText(context, "Erreur lors du partage : ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
