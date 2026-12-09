package com.example.ui.screens.upload

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.example.util.DocumentEdgeCropper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.ai.AiDocClassifier
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.OcrAnalysisResult
import com.example.util.OcrScannerHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private fun Context.findActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) {
            return currentContext
        }
        currentContext = currentContext.baseContext
    }
    return null
}

enum class UploadSourceType {
    PDF_FILE,
    CAMERA_OCR_IMAGES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    defaultIsRoman: Boolean = false,
    initialScanMode: Boolean = false
) {
    val coroutineScope = rememberCoroutineScope()
    val isDark = ThemeState.isDarkMode
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"
    val authorName = if (currentUser?.role == "ADMIN" || currentUser?.id?.contains("admin", ignoreCase = true) == true) {
        "Mhd Sissaogo"
    } else {
        currentUser?.fullName?.ifBlank { "Élève BiblioBF" } ?: "Élève BiblioBF"
    }

    val subjectsFromDb by repository.getAllSubjects().collectAsStateWithLifecycle(initialValue = emptyList())
    val allSubjectOptions = remember(subjectsFromDb) {
        (subjectsFromDb.map { it.name } + EducationTaxonomy.SUBJECTS).distinct()
    }

    var isRomanMode by remember { mutableStateOf(defaultIsRoman) }
    var uploadSourceType by remember {
        mutableStateOf(if (initialScanMode) UploadSourceType.CAMERA_OCR_IMAGES else UploadSourceType.PDF_FILE)
    }

    var title by remember { mutableStateOf("") }
    var novelAuthor by remember { mutableStateOf("") }
    var schoolOrigin by remember { mutableStateOf(currentUser?.schoolName ?: "") }
    var description by remember { mutableStateOf("") }
    val selectedGrades = remember {
        mutableStateListOf<String>().apply {
            val initial = currentUser?.gradeLevel?.trim().orEmpty()
            if (initial.isNotBlank()) add(initial)
        }
    }
    val selectedGrade by remember {
        derivedStateOf { selectedGrades.joinToString(" • ") }
    }
    var hasManuallyEditedTitle by remember { mutableStateOf(false) }
    var hasManuallyEditedGrades by remember { mutableStateOf(false) }
    var hasManuallyEditedSubject by remember { mutableStateOf(false) }
    var hasManuallyEditedSchool by remember { mutableStateOf(false) }

    var selectedSubject by remember { mutableStateOf("") }
    var selectedDocType by remember { mutableStateOf("Sujet") }
    var selectedCategory by remember { mutableStateOf("BEPC") }
    var selectedNovelGenre by remember { mutableStateOf("Classique africain") }
    var selectedNovelTarget by remember { mutableStateOf("Recommandé élèves littéraires (Série A)") }
    var selectedYear by remember { mutableIntStateOf(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) }

    // Multi-PDF batch state for multiple documents selection/sharing
    val batchUploadList = remember { mutableStateListOf<com.example.data.model.AdminBatchPdfItem>() }
    var isProcessingBatch by remember { mutableStateOf(false) }
    var batchProgressCurrent by remember { mutableIntStateOf(0) }
    var batchProgressTotal by remember { mutableIntStateOf(0) }

    // PDF state
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var selectedFileBytes by remember { mutableStateOf<ByteArray?>(null) }

    // Scanned Images State
    val scannedImageUris = remember { mutableStateListOf<Uri>() }
    var isOcrAnalyzing by remember { mutableStateOf(false) }
    var ocrAnalysisResult by remember { mutableStateOf<OcrAnalysisResult?>(null) }
    var temporaryCameraUri by remember { mutableStateOf<Uri?>(null) }
    var isUploading by remember { mutableStateOf(false) }

    // Corrigés associés (PDF et/ou photos caméra/galerie, multiple au choix)
    val attachedCorrections = remember { mutableStateListOf<com.example.data.model.PendingCorrectionUpload>() }
    var activeCorrectionAppendId by remember { mutableStateOf<String?>(null) }
    var tempCorrectionCameraUri by remember { mutableStateOf<Uri?>(null) }

    val classifier = remember { AiDocClassifier() }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    fun applyDetectedGrades(detectedList: List<String>, fallbackSingle: String = "") {
        val rawCandidates = if (detectedList.isNotEmpty()) {
            detectedList
        } else if (fallbackSingle.isNotBlank()) {
            fallbackSingle.split("•").map { it.trim() }.filter { it.isNotBlank() }
        } else emptyList()

        if (rawCandidates.isEmpty()) return
        val canonical = rawCandidates.map { candidate ->
            EducationTaxonomy.GRADE_LEVELS.firstOrNull { it.equals(candidate, ignoreCase = true) } ?: candidate
        }.distinct()
        selectedGrades.clear()
        selectedGrades.addAll(canonical)
    }

    fun applyDetectedSubject(rawSubject: String) {
        if (rawSubject.isBlank()) return
        val matched = allSubjectOptions.firstOrNull { it.equals(rawSubject, ignoreCase = true) }
            ?: allSubjectOptions.firstOrNull {
                it.startsWith(rawSubject.substringBefore("(").trim(), ignoreCase = true)
            }
            ?: rawSubject
        selectedSubject = matched
    }

    // Sync default grade with user profile if not yet set
    LaunchedEffect(currentUser) {
        if (!hasManuallyEditedGrades && selectedGrades.isEmpty() && !currentUser?.gradeLevel.isNullOrBlank()) {
            applyDetectedGrades(emptyList(), currentUser?.gradeLevel ?: "")
        }
        if (!hasManuallyEditedSchool && schoolOrigin.isBlank() && !currentUser?.schoolName.isNullOrBlank()) {
            schoolOrigin = currentUser?.schoolName ?: ""
        }
    }

    fun processSingleUri(uri: Uri) {
        selectedFileUri = uri
        hasManuallyEditedTitle = false
        hasManuallyEditedGrades = false
        hasManuallyEditedSubject = false
        hasManuallyEditedSchool = false
        isOcrAnalyzing = true

        coroutineScope.launch(Dispatchers.IO) {
            try {
                var name = "Document.pdf"
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && cursor.moveToFirst()) {
                        name = cursor.getString(nameIndex) ?: name
                    }
                }
                val bytes = com.example.util.PdfStorageManager.readUriBytesBounded(
                    context = context,
                    uri = uri,
                    maxBytes = 35 * 1024 * 1024
                ).getOrElse { err ->
                    throw Exception(err.message ?: "Fichier inaccessible ou trop volumineux.")
                }
                if (bytes.size < 4) {
                    throw Exception("Fichier inaccessible ou vide.")
                }
                val isValidPdf = bytes[0] == '%'.code.toByte() &&
                        bytes[1] == 'P'.code.toByte() &&
                        bytes[2] == 'D'.code.toByte() &&
                        bytes[3] == 'F'.code.toByte()
                if (!isValidPdf) {
                    throw Exception("Le fichier sélectionné n'est pas un document PDF valide.")
                }

                withContext(Dispatchers.Main) {
                    selectedFileName = name
                    selectedFileBytes = bytes
                }

                if (!isRomanMode) {
                    val fileAnalysis = classifier.analyzeDocument(name, userGrade = currentUser?.gradeLevel)
                    withContext(Dispatchers.Main) {
                        if (!hasManuallyEditedTitle && title.isBlank()) title = fileAnalysis.title
                        if (!hasManuallyEditedGrades) {
                            applyDetectedGrades(fileAnalysis.gradeLevels, fileAnalysis.gradeLevel)
                        }
                        if (!hasManuallyEditedSubject && fileAnalysis.subject.isNotBlank() && fileAnalysis.subject != "Document utile") {
                            applyDetectedSubject(fileAnalysis.subject)
                        }
                        if (!hasManuallyEditedSchool && fileAnalysis.schoolName.isNotBlank()) {
                            schoolOrigin = fileAnalysis.schoolName
                        }
                        if (fileAnalysis.docType.isNotBlank()) selectedDocType = fileAnalysis.docType
                        if (fileAnalysis.category.isNotBlank()) selectedCategory = fileAnalysis.category
                        selectedYear = fileAnalysis.year
                    }

                    val tempPdf = File(context.cacheDir, "temp_upload_${System.currentTimeMillis()}.pdf")
                    val pdfOcrResult = try {
                        FileOutputStream(tempPdf).use { it.write(bytes) }
                        OcrScannerHelper.processPdfFile(context, tempPdf)
                    } finally {
                        try { tempPdf.delete() } catch (_: Exception) {}
                    }

                    withContext(Dispatchers.Main) {
                        ocrAnalysisResult = pdfOcrResult
                        if (!hasManuallyEditedTitle && pdfOcrResult.suggestedTitle.isNotBlank()) {
                            title = pdfOcrResult.suggestedTitle
                        }
                        if (!hasManuallyEditedGrades &&
                            (pdfOcrResult.suggestedGrades.isNotEmpty() || pdfOcrResult.suggestedGrade.isNotBlank())
                        ) {
                            applyDetectedGrades(pdfOcrResult.suggestedGrades, pdfOcrResult.suggestedGrade)
                        }
                        if (!hasManuallyEditedSubject && pdfOcrResult.suggestedSubject.isNotBlank()) {
                            applyDetectedSubject(pdfOcrResult.suggestedSubject)
                        }
                        if (!hasManuallyEditedSchool && pdfOcrResult.suggestedSchool.isNotBlank()) {
                            schoolOrigin = pdfOcrResult.suggestedSchool
                        }
                        if (pdfOcrResult.suggestedDocType.isNotBlank()) {
                            selectedDocType = pdfOcrResult.suggestedDocType
                        }
                        if (pdfOcrResult.suggestedCategory.isNotBlank()) {
                            selectedCategory = pdfOcrResult.suggestedCategory
                        }
                        if (pdfOcrResult.suggestedYear > 0) {
                            selectedYear = pdfOcrResult.suggestedYear
                        }
                        if (description.isBlank() && pdfOcrResult.suggestedDescription.isNotBlank()) {
                            description = pdfOcrResult.suggestedDescription
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (!hasManuallyEditedTitle && title.isBlank()) {
                            title = name.removeSuffix(".pdf").removeSuffix(".PDF").replace("_", " ").replace("-", " ").trim()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    selectedFileName = null
                    selectedFileBytes = null
                    selectedFileUri = null
                    snackbarHostState.showSnackbar(e.message ?: "Erreur de lecture du PDF.")
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isOcrAnalyzing = false
                }
            }
        }
    }

    fun processMultipleUris(uris: List<Uri>) {
        if (uris.size == 1) {
            batchUploadList.clear()
            processSingleUri(uris.first())
            return
        }

        coroutineScope.launch(Dispatchers.IO) {
            val newItems = mutableListOf<com.example.data.model.AdminBatchPdfItem>()
            for (uri in uris) {
                try {
                    var name = "Document_${System.currentTimeMillis()}.pdf"
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1 && cursor.moveToFirst()) {
                            name = cursor.getString(nameIndex) ?: name
                        }
                    }
                    val bytes = com.example.util.PdfStorageManager.readUriBytesBounded(
                        context = context,
                        uri = uri,
                        maxBytes = 40 * 1024 * 1024
                    ).getOrElse { ByteArray(0) }
                    val isValidPdf = bytes.size >= 4 &&
                            bytes[0] == '%'.code.toByte() &&
                            bytes[1] == 'P'.code.toByte() &&
                            bytes[2] == 'D'.code.toByte() &&
                            bytes[3] == 'F'.code.toByte()

                    if (bytes.size in 51..(40 * 1024 * 1024) && isValidPdf) {
                        val cleanName = name.removeSuffix(".pdf").removeSuffix(".PDF")
                        val classified = classifier.analyzeDocument(cleanName, userGrade = currentUser?.gradeLevel)
                        val pageCount = com.example.util.PdfThumbnailHelper.getExactPageCount(context, bytes)
                        val sizeMb = bytes.size / (1024.0 * 1024.0)
                        val sizeFormatted = if (sizeMb >= 1.0) String.format(java.util.Locale.US, "%.1f Mo", sizeMb) else "${bytes.size / 1024} Ko"

                        newItems.add(
                            com.example.data.model.AdminBatchPdfItem(
                                originalFileName = name,
                                fileBytes = bytes,
                                title = cleanName.replace("_", " ").replace("-", " "),
                                subject = if (classified.subject.isNotBlank()) classified.subject else "Document utile",
                                gradeLevel = if (classified.gradeLevel.isNotBlank()) classified.gradeLevel else (currentUser?.gradeLevel ?: "Tous niveaux"),
                                docType = classified.docType,
                                category = classified.category,
                                year = classified.year,
                                description = "Document partagé sur BiblioBF.",
                                pageCount = pageCount,
                                fileSizeFormatted = sizeFormatted
                            )
                        )
                    }
                } catch (e: Exception) {
                    android.util.Log.e("UploadScreen", "Erreur lecture PDF: ${e.message}")
                }
            }

            withContext(Dispatchers.Main) {
                if (newItems.isNotEmpty()) {
                    batchUploadList.addAll(newItems)
                    snackbarHostState.showSnackbar("${newItems.size} documents prêts à être vérifiés et publiés !")
                }
            }
        }
    }



    val multiPdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            processMultipleUris(uris)
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            batchUploadList.clear()
            processSingleUri(it)
        }
    }

    // Helper function to create a temporary camera photo URI
    fun createTempCameraUri(ctx: Context): Uri {
        val tempDir = File(ctx.cacheDir, "camera_temp")
        if (!tempDir.exists()) tempDir.mkdirs()
        val tempFile = File(tempDir, "scan_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        return FileProvider.getUriForFile(
            ctx,
            "${ctx.packageName}.fileprovider",
            tempFile
        )
    }

    // Function to run offline ML Kit OCR on all captured images silently in background
    fun runOcrOnScannedImages() {
        if (scannedImageUris.isEmpty()) return
        isOcrAnalyzing = true
        coroutineScope.launch {
            try {
                val tempId = "temp_${System.currentTimeMillis()}"
                val (result, _) = OcrScannerHelper.processImages(
                    context = context,
                    imageUris = scannedImageUris.toList(),
                    docId = tempId
                )
                ocrAnalysisResult = result

                // Auto-fill form fields only when genuinely detected from text (respecting manual user edits)
                if (!hasManuallyEditedTitle && result.suggestedTitle.isNotBlank()) {
                    title = result.suggestedTitle
                }
                if (!hasManuallyEditedGrades &&
                    (result.suggestedGrades.isNotEmpty() || result.suggestedGrade.isNotBlank())
                ) {
                    applyDetectedGrades(result.suggestedGrades, result.suggestedGrade)
                }
                if (!hasManuallyEditedSubject && result.suggestedSubject.isNotBlank()) {
                    applyDetectedSubject(result.suggestedSubject)
                }
                if (result.suggestedDocType.isNotBlank()) {
                    selectedDocType = result.suggestedDocType
                }
                if (result.suggestedCategory.isNotBlank()) {
                    selectedCategory = result.suggestedCategory
                }
                if (!hasManuallyEditedSchool && result.suggestedSchool.isNotBlank()) {
                    schoolOrigin = result.suggestedSchool
                } else if (!hasManuallyEditedSchool && schoolOrigin.isBlank() && !currentUser?.schoolName.isNullOrBlank()) {
                    schoolOrigin = currentUser?.schoolName ?: ""
                }
                if (result.suggestedYear > 0) {
                    selectedYear = result.suggestedYear
                }

                // Use the intelligent, template-free summary derived from actual topics
                if (description.isBlank() && result.suggestedDescription.isNotBlank()) {
                    description = result.suggestedDescription
                }
            } catch (_: Exception) {
            } finally {
                isOcrAnalyzing = false
            }
        }
    }

    // ML Kit Document Scanner with real-time edge detection & automatic page cropping
    val scannerOptions = remember {
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
    }
    val scannerClient = remember { GmsDocumentScanning.getClient(scannerOptions) }

    val documentScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pages.isNotEmpty()) {
                uploadSourceType = UploadSourceType.CAMERA_OCR_IMAGES
                scannedImageUris.addAll(pages)
                runOcrOnScannedImages()
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("${pages.size} page(s) numérisée(s) avec détection des bordures !")
                }
            }
            val pdfUri = scanResult?.pdf?.uri
            if (pdfUri != null && selectedFileBytes == null) {
                val bytes = com.example.util.PdfStorageManager.readUriBytesBounded(
                    context = context,
                    uri = pdfUri,
                    maxBytes = 35 * 1024 * 1024
                ).getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    selectedFileBytes = bytes
                    selectedFileName = "Sujet_Numerise_${System.currentTimeMillis()}.pdf"
                }
            }
        }
    }

    // Direct camera launcher with auto-crop for paper document edges
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val capturedUri = temporaryCameraUri
        if (success && capturedUri != null) {
            coroutineScope.launch {
                val croppedUri = DocumentEdgeCropper.autoDetectAndCrop(context, capturedUri)
                scannedImageUris.add(croppedUri)
                runOcrOnScannedImages()
                snackbarHostState.showSnackbar("Document capturé et bordures ajustées !")
            }
        }
    }

    fun launchDirectCameraSafely() {
        runCatching {
            val uri = createTempCameraUri(context)
            temporaryCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Impossible d'ouvrir l'appareil photo sur cet appareil.")
            }
        }
    }

    fun launchSmartDocumentScanner() {
        val activity = context.findActivity()
        if (activity != null) {
            scannerClient.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    runCatching {
                        documentScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }.onFailure {
                        launchDirectCameraSafely()
                    }
                }
                .addOnFailureListener {
                    launchDirectCameraSafely()
                }
        } else {
            launchDirectCameraSafely()
        }
    }

    // Camera permission launcher
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            launchSmartDocumentScanner()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("L'autorisation caméra est nécessaire pour scanner automatiquement les documents.")
            }
        }
    }

    // Multi-image picker launcher
    val multiImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scannedImageUris.addAll(uris)
            runOcrOnScannedImages()
        }
    }

    // --- Corrigés launchers (PDF, Scanner, Caméra, Galerie) ---
    fun appendOrAddCorrectionImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appendId = activeCorrectionAppendId
        activeCorrectionAppendId = null
        if (appendId != null) {
            val idx = attachedCorrections.indexOfFirst { it.id == appendId }
            if (idx >= 0) {
                val existing = attachedCorrections[idx]
                attachedCorrections[idx] = existing.copy(imageUris = existing.imageUris + uris)
                return
            }
        }
        val nextNum = attachedCorrections.size + 1
        attachedCorrections.add(
            com.example.data.model.PendingCorrectionUpload(
                id = "pending_corr_${System.currentTimeMillis()}_${(100..999).random()}",
                title = "Corrigé $nextNum",
                isPdf = false,
                imageUris = uris
            )
        )
    }

    val correctionPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch(Dispatchers.IO) {
            try {
                var name = "Corrige.pdf"
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1 && cursor.moveToFirst()) {
                        name = cursor.getString(nameIndex) ?: name
                    }
                }
                val bytesRes = com.example.util.PdfStorageManager.readUriBytesBounded(
                    context = context,
                    uri = uri,
                    maxBytes = 35 * 1024 * 1024
                )
                val bytes = bytesRes.getOrNull()
                val isValidPdf = bytes != null && bytes.size >= 4 &&
                    bytes[0] == '%'.code.toByte() &&
                    bytes[1] == 'P'.code.toByte() &&
                    bytes[2] == 'D'.code.toByte() &&
                    bytes[3] == 'F'.code.toByte()
                if (!isValidPdf || bytes == null) {
                    withContext(Dispatchers.Main) {
                        snackbarHostState.showSnackbar(
                            bytesRes.exceptionOrNull()?.message ?: "Le corrigé sélectionné n'est pas un PDF valide."
                        )
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    val nextNum = attachedCorrections.size + 1
                    val cleanTitle = name.removeSuffix(".pdf").removeSuffix(".PDF")
                        .replace("_", " ").replace("-", " ").trim()
                    attachedCorrections.add(
                        com.example.data.model.PendingCorrectionUpload(
                            id = "pending_corr_${System.currentTimeMillis()}_${(100..999).random()}",
                            title = cleanTitle.ifBlank { "Corrigé $nextNum" },
                            isPdf = true,
                            pdfFileName = name,
                            pdfBytes = bytes
                        )
                    )
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    snackbarHostState.showSnackbar("Impossible de lire le fichier PDF du corrigé.")
                }
            }
        }
    }

    val correctionMultiImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        appendOrAddCorrectionImages(uris)
    }

    val correctionCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val camUri = tempCorrectionCameraUri
        if (success && camUri != null) {
            coroutineScope.launch {
                val cropped = DocumentEdgeCropper.autoDetectAndCrop(context, camUri)
                appendOrAddCorrectionImages(listOf(cropped))
            }
        } else {
            activeCorrectionAppendId = null
        }
    }

    val correctionScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pages.isNotEmpty()) {
                appendOrAddCorrectionImages(pages)
            } else {
                activeCorrectionAppendId = null
            }
        } else {
            activeCorrectionAppendId = null
        }
    }

    fun launchCorrectionCameraSafely() {
        runCatching {
            val uri = createTempCameraUri(context)
            tempCorrectionCameraUri = uri
            correctionCameraLauncher.launch(uri)
        }.onFailure {
            activeCorrectionAppendId = null
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Impossible d'ouvrir l'appareil photo pour le corrigé.")
            }
        }
    }

    fun launchCorrectionScanner() {
        val activity = context.findActivity()
        if (activity != null) {
            scannerClient.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    runCatching {
                        correctionScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }.onFailure {
                        launchCorrectionCameraSafely()
                    }
                }
                .addOnFailureListener {
                    launchCorrectionCameraSafely()
                }
        } else {
            launchCorrectionCameraSafely()
        }
    }

    val correctionCameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            launchCorrectionScanner()
        } else {
            activeCorrectionAppendId = null
            coroutineScope.launch {
                snackbarHostState.showSnackbar("L'autorisation caméra est nécessaire pour scanner un corrigé.")
            }
        }
    }

    // Trigger scanner on launch if initialScanMode requested and list is empty
    LaunchedEffect(initialScanMode) {
        if (initialScanMode && scannedImageUris.isEmpty()) {
            val hasCameraPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (hasCameraPermission) {
                launchSmartDocumentScanner()
            } else {
                cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        "Publier", 
                        fontWeight = FontWeight.ExtraBold
                    ) 
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_upload_back")) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .testTag("screen_upload")
        ) {
            // Category selector toggle (Document Scolaire vs Roman / Œuvre Littéraire)
            Text(
                text = "Type",
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (!isRomanMode) SlateBluePrimary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { isRomanMode = false }
                        .testTag("tab_upload_scolaire")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.School,
                            contentDescription = null,
                            tint = if (!isRomanMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Scolaire",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!isRomanMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isRomanMode) BibliobfGreenPrimary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { isRomanMode = true }
                        .testTag("tab_upload_roman")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.AutoStories,
                            contentDescription = null,
                            tint = if (isRomanMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Roman",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRomanMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // SOURCE SELECTION: SCANNER vs FICHIER PDF
            Text(
                text = "Méthode",
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Option A: Scanner
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) AcademicBluePrimary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.5.dp,
                        if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) AcademicBluePrimary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { uploadSourceType = UploadSourceType.CAMERA_OCR_IMAGES }
                        .testTag("tab_source_ocr_camera")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.DocumentScanner,
                            contentDescription = null,
                            tint = if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) AcademicBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Scanner",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) AcademicBluePrimary else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Option B: Fichier PDF
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (uploadSourceType == UploadSourceType.PDF_FILE) SlateBluePrimary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.5.dp,
                        if (uploadSourceType == UploadSourceType.PDF_FILE) SlateBluePrimary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { uploadSourceType = UploadSourceType.PDF_FILE }
                        .testTag("tab_source_pdf_file")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = if (uploadSourceType == UploadSourceType.PDF_FILE) SlateBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Fichier",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (uploadSourceType == UploadSourceType.PDF_FILE) SlateBluePrimary else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // RENDER ACTIVE SOURCE PICKER
            if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) {
                // ==========================================
                // SECTION SCANNER / GALERIE (BOUTONS DU SUJET)
                // ==========================================
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("box_select_camera_ocr"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (scannedImageUris.isNotEmpty()) {
                            if (isDark) Color(0xFF172554).copy(alpha = 0.35f) else Color(0xFFEFF6FF)
                        } else MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Boutons d'action du sujet : Scanner et Galerie
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Bouton Scanner
                            Button(
                                onClick = {
                                    val hasCameraPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.CAMERA
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (hasCameraPermission) {
                                        launchSmartDocumentScanner()
                                    } else {
                                        cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AcademicBluePrimary),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_smart_scanner")
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scanner", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            // Bouton Galerie
                            OutlinedButton(
                                onClick = {
                                    multiImagePickerLauncher.launch("image/*")
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_pick_gallery_scan")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Galerie", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                // ==========================================
                // SECTION FICHIER PDF TRADITIONNEL
                // ==========================================
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            pdfPickerLauncher.launch("application/pdf")
                        }
                        .testTag("box_select_pdf"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selectedFileName != null) {
                            if (isRomanMode) Color(0xFFDCFCE7) else BibliobfGreenContainer
                        } else MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (selectedFileName != null) Icons.Filled.CheckCircle else Icons.Filled.UploadFile,
                            contentDescription = null,
                            tint = if (isRomanMode) Color(0xFF166534) else BibliobfGreenPrimary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = selectedFileName ?: if (isRomanMode) "Sélectionner le PDF du roman / extrait" else "Appuie pour sélectionner un fichier PDF",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (selectedFileName != null) {
                                if (isOcrAnalyzing) "Analyse automatique du contenu en cours..." else "Fichier prêt à être publié !"
                            } else "Formats supportés : PDF numérisé ou tapé (Max 35 Mo)",
                            fontSize = 12.sp,
                            color = if (isOcrAnalyzing) AcademicBluePrimary else TextSecondary
                        )
                    }
                }
            }

            // BOUTONS DU CORRIGÉ : JUSTE SOUS LES BOUTONS DU SUJET, AVANT LES APERÇUS ET LES CHAMPS
            if (!isRomanMode) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_upload_corrections"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (attachedCorrections.isNotEmpty()) {
                            if (isDark) Color(0xFF172554).copy(alpha = 0.45f) else Color(0xFFF0F9FF)
                        } else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (attachedCorrections.isNotEmpty()) AcademicBluePrimary.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FactCheck,
                                contentDescription = null,
                                tint = AcademicBluePrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Joindre un corrigé (optionnel)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Scannez ou importez le corrigé pour l'attacher à ce sujet",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { correctionPdfLauncher.launch("application/pdf") },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_add_correction_pdf")
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("+ PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    activeCorrectionAppendId = null
                                    val hasCam = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.CAMERA
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (hasCam) {
                                        launchCorrectionScanner()
                                    } else {
                                        correctionCameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_add_correction_scanner")
                            ) {
                                Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("+ Scanner", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    activeCorrectionAppendId = null
                                    correctionMultiImageLauncher.launch("image/*")
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_add_correction_gallery")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("+ Galerie", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }

                        if (attachedCorrections.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                attachedCorrections.forEachIndexed { idx, item ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (item.isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Collections,
                                                    contentDescription = null,
                                                    tint = if (item.isPdf) BibliobfRed else AcademicBluePrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                OutlinedTextField(
                                                    value = item.title,
                                                    onValueChange = { updatedTitle ->
                                                        attachedCorrections[idx] = item.copy(title = updatedTitle)
                                                    },
                                                    label = { Text("Nom du corrigé ${idx + 1}", fontSize = 11.sp) },
                                                    singleLine = true,
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                IconButton(
                                                    onClick = { attachedCorrections.removeAt(idx) },
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("btn_remove_correction_$idx")
                                                ) {
                                                    Icon(
                                                        Icons.Filled.DeleteOutline,
                                                        contentDescription = "Retirer ce corrigé",
                                                        tint = BibliobfRed
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                val infoText = if (item.isPdf) {
                                                    val ko = ((item.pdfBytes?.size ?: 0) / 1024).coerceAtLeast(1)
                                                    "${item.pdfFileName ?: "Corrigé.pdf"} • $ko Ko"
                                                } else {
                                                    "${item.imageUris.size} photo(s) jointe(s)"
                                                }
                                                Text(
                                                    text = infoText,
                                                    fontSize = 11.5.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (!item.isPdf) {
                                                    TextButton(
                                                        onClick = {
                                                            activeCorrectionAppendId = item.id
                                                            correctionMultiImageLauncher.launch("image/*")
                                                        },
                                                        modifier = Modifier.heightIn(min = 36.dp)
                                                    ) {
                                                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(15.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("+ Photos", fontSize = 11.5.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES && scannedImageUris.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${scannedImageUris.size} page(s) numérisée(s) • La 1ère page servira de couverture",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AcademicBluePrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            scannedImageUris.forEachIndexed { index, uri ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 84.dp, height = 110.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(uri)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Page ${index + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(bottomEnd = 6.dp),
                                        modifier = Modifier.align(Alignment.TopStart)
                                    ) {
                                        Text(
                                            text = "P.${index + 1}",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scannedImageUris.removeAt(index)
                                            runOcrOnScannedImages()
                                        },
                                        modifier = Modifier
                                            .size(24.dp)
                                            .align(Alignment.TopEnd)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Supprimer",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }

                                    Surface(
                                        color = Color.Black.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(topStart = 6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .clickable {
                                                coroutineScope.launch {
                                                    val cropped = DocumentEdgeCropper.autoDetectAndCrop(context, uri)
                                                    if (cropped != uri) {
                                                        scannedImageUris[index] = cropped
                                                        runOcrOnScannedImages()
                                                        snackbarHostState.showSnackbar("Page ${index + 1} recadrée aux contours du document !")
                                                    } else {
                                                        snackbarHostState.showSnackbar("Bordures de la page ${index + 1} déjà ajustées.")
                                                    }
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.Crop,
                                                contentDescription = "Recadrer",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                "Bords",
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isOcrAnalyzing) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = AcademicBluePrimary
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isRomanMode) {
                // ==========================================
                // SECTION ROMAN : SANS CLASSE NI MATIÈRE
                // ==========================================
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titre du roman / Œuvre *") },
                    placeholder = { Text("Ex: Une si longue lettre, Crépuscule des temps anciens...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_novel_title"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = novelAuthor,
                    onValueChange = { novelAuthor = it },
                    label = { Text("Auteur de l'œuvre / Écrivain *") },
                    placeholder = { Text("Ex: Mariama Bâ, Nazi Boni, Amadou Kourouma, ou ton nom d'auteur") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_novel_author"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text("Genre littéraire *", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EducationTaxonomy.NOVEL_GENRES.filter { it != "Tous genres" }.forEach { genre ->
                        FilterChip(
                            selected = selectedNovelGenre == genre,
                            onClick = { selectedNovelGenre = genre },
                            label = { Text(genre) },
                            leadingIcon = if (selectedNovelGenre == genre) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Recommandation & Public visé", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Recommandé Série A (Littéraire)",
                        "Coup de cœur élèves",
                        "Au programme officiel",
                        "Pour tous les lecteurs",
                        "Jeunesse & Collège"
                    ).forEach { target ->
                        FilterChip(
                            selected = selectedNovelTarget == target,
                            onClick = { selectedNovelTarget = target },
                            label = { Text(target) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Avis littéraire & Résumé (Pourquoi tu le recommandes ?)") },
                    placeholder = { Text("Donne envie à tes camarades de lire ce roman en décrivant l'histoire, les thèmes et ce qui t'a touché...") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_novel_desc"),
                    minLines = 4,
                    shape = RoundedCornerShape(12.dp)
                )

            } else {
                // ==========================================
                // SECTION SCOLAIRE : AVEC CLASSE ET MATIÈRE
                // ==========================================
                OutlinedTextField(
                    value = title,
                    onValueChange = { newTitle ->
                        hasManuallyEditedTitle = true
                        title = newTitle
                        if (!hasManuallyEditedGrades) {
                            val titleGrades = OcrScannerHelper.extractGradesFromTitle(newTitle, selectedGrades.toList())
                            if (titleGrades.isNotEmpty()) {
                                applyDetectedGrades(titleGrades)
                            }
                        }
                        if (!hasManuallyEditedSubject) {
                            val titleSubject = OcrScannerHelper.detectSubjectInNormalizedText(
                                OcrScannerHelper.normalizeAsciiLower(newTitle)
                            )
                            if (titleSubject.isNotBlank()) {
                                applyDetectedSubject(titleSubject)
                            }
                        }
                    },
                    label = { Text("Titre du document *") },
                    placeholder = { Text("Ex: Devoir de Mathématiques C et D 2025") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_doc_title"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Multi-select Grade & Series Chips
                Text("Classe(s) / Série(s) *", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    text = if (selectedGrades.size > 1) {
                        "${selectedGrades.size} sélectionnées : ${selectedGrades.joinToString(" • ")}"
                    } else {
                        "Sélection multiple possible (ex : Terminale C et D)"
                    },
                    fontSize = 11.5.sp,
                    color = if (selectedGrades.size > 1) AcademicBluePrimary else (if (isDark) DarkTextSecondary else LightTextSecondary)
                )
                val gradeChipOptions = remember(selectedGrades.toList()) {
                    (EducationTaxonomy.GRADE_LEVELS + selectedGrades).distinct()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gradeChipOptions.forEach { grade ->
                        val isSelected = grade in selectedGrades
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                hasManuallyEditedGrades = true
                                if (isSelected) {
                                    selectedGrades.remove(grade)
                                } else {
                                    selectedGrades.add(grade)
                                }
                            },
                            label = { Text(grade) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Subject Chips
                Text("Matière *", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allSubjectOptions.forEach { subject ->
                        FilterChip(
                            selected = selectedSubject == subject,
                            onClick = {
                                hasManuallyEditedSubject = true
                                selectedSubject = subject
                            },
                            label = { Text(subject) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Doc Type Chips
                Text("Type de document *", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EducationTaxonomy.DOC_TYPES.forEach { type ->
                        FilterChip(
                            selected = selectedDocType == type,
                            onClick = { selectedDocType = type },
                            label = { Text(type) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description & Chapitres abordés (optionnel)") },
                    placeholder = { Text("Ex: Contient des exercices sur le calcul fractionnaire et les fonctions.") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = schoolOrigin,
                    onValueChange = {
                        hasManuallyEditedSchool = true
                        schoolOrigin = it
                    },
                    label = { Text("Établissement") },
                    placeholder = { Text("Nom de l'établissement (auto-détecté si présent)") },
                    leadingIcon = {
                        Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_upload_school"),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Submit Button
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0x221E293B) else Color(0x12007AFF),
                border = BorderStroke(0.6.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = SlateBluePrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = AppStrings.t("upload_ugc_notice"),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    if (title.isBlank()) {
                        coroutineScope.launch {
                            val msg = if (isRomanMode) "Veuillez renseigner le titre du roman." else "Veuillez renseigner un titre pour le document."
                            snackbarHostState.showSnackbar(msg)
                        }
                        return@Button
                    }

                    if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) {
                        if (scannedImageUris.isEmpty()) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Veuillez prendre au moins une photo ou importer une image du sujet.")
                            }
                            return@Button
                        }
                    } else {
                        if (selectedFileName == null || selectedFileBytes == null) {
                            coroutineScope.launch {
                                val msg = if (isRomanMode) "Veuillez sélectionner le fichier PDF du roman." else "Veuillez sélectionner un fichier PDF à publier."
                                snackbarHostState.showSnackbar(msg)
                            }
                            return@Button
                        }
                    }

                    // Snapshot values before immediately navigating away
                    val finalSubject = if (isRomanMode) "Littérature" else selectedSubject.ifBlank { "Document utile" }
                    val finalGrade = if (isRomanMode) "Tous niveaux" else selectedGrade.ifBlank {
                        currentUser?.gradeLevel?.ifBlank { "Tous niveaux" } ?: "Tous niveaux"
                    }
                    val finalDocType = if (isRomanMode) "Roman" else selectedDocType
                    val finalCategory = if (isRomanMode) selectedNovelGenre else selectedCategory
                    val finalAuthor = if (isRomanMode) novelAuthor.ifBlank { "Auteur inconnu" } else authorName
                    val schoolPrefix = if (schoolOrigin.isNotBlank()) " • Établissement: ${schoolOrigin.trim()}" else ""
                    val finalDesc = if (isRomanMode) {
                        description.ifBlank { "Roman $selectedNovelGenre ($selectedNovelTarget) partagé et recommandé sur BiblioBF." }
                    } else {
                        (description.ifBlank { "Document pédagogique pour $finalGrade en $finalSubject." }) + schoolPrefix
                    }
                    val currentTitle = title.trim()
                    val currentYear = selectedYear
                    val currentSchool = schoolOrigin.trim()
                    val currentOcrAnalysis = ocrAnalysisResult
                    val currentScannedUris = scannedImageUris.toList()
                    val currentFileName = selectedFileName
                    val currentFileBytes = selectedFileBytes
                    val currentCorrections = attachedCorrections.toList()
                    val isCamSource = uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES
                    val isRoman = isRomanMode
                    val appContext = context.applicationContext

                    // Feedback instantané & retour fluide vers l'accueil sans bloquer l'utilisateur
                    val toastMsg = if (isRoman) "Publication du roman en cours en arrière-plan..." else "Publication du document en cours..."
                    Toast.makeText(appContext, toastMsg, Toast.LENGTH_SHORT).show()
                    onNavigateBack()

                    // Traitement d'enregistrement et synchronisation en arrière-plan sur scope supervisé
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            if (isCamSource) {
                                val docGenId = "doc_scan_${System.currentTimeMillis()}_${(1000..9999).random()}"
                                val (analysis, savedPaths) = OcrScannerHelper.processImages(
                                    context = appContext,
                                    imageUris = currentScannedUris,
                                    docId = docGenId
                                )
                                if (savedPaths.isNotEmpty()) {
                                    val extraKeywords = "$currentSchool ${analysis.fullExtractedText}"
                                    repository.publishScannedImageDocument(
                                        userId = userId,
                                        authorName = finalAuthor,
                                        title = currentTitle,
                                        description = finalDesc,
                                        gradeLevel = finalGrade,
                                        subject = finalSubject,
                                        docType = finalDocType,
                                        category = finalCategory,
                                        year = currentYear,
                                        imageFilePaths = savedPaths,
                                        extractedOcrText = extraKeywords,
                                        corrections = currentCorrections
                                    )
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(appContext, "Document scanné publié avec succès !", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(appContext, "Impossible de traiter les images sélectionnées.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                repository.publishDocument(
                                    context = appContext,
                                    userId = userId,
                                    authorName = finalAuthor,
                                    title = currentTitle,
                                    description = finalDesc,
                                    gradeLevel = finalGrade,
                                    subject = finalSubject,
                                    docType = finalDocType,
                                    category = finalCategory,
                                    year = currentYear,
                                    sampleContent = "$currentSchool ${currentOcrAnalysis?.fullExtractedText ?: ""}",
                                    fileName = currentFileName,
                                    fileBytes = currentFileBytes,
                                    corrections = currentCorrections
                                )
                                withContext(Dispatchers.Main) {
                                    val successToast = if (isRoman) "Roman publié avec succès !" else "Document publié avec succès !"
                                    Toast.makeText(appContext, successToast, Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("UploadScreen", "Erreur publication en tâche de fond: ${e.message}", e)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(
                                    appContext,
                                    "Échec de publication : ${e.message ?: "Erreur lors de l'envoi"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("btn_submit_publish_doc"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) AcademicBluePrimary else (if (isRomanMode) BibliobfGreenPrimary else SlateBluePrimary)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    if (uploadSourceType == UploadSourceType.CAMERA_OCR_IMAGES) Icons.Filled.PhotoCamera else (if (isRomanMode) Icons.Filled.AutoStories else Icons.Filled.CloudUpload), 
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Publier", 
                    fontSize = 15.sp, 
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
