package com.example.ui.screens.reader

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.*
import com.example.util.ExternalPdfLauncher
import com.example.util.PdfStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Screen handling document reading:
 * - Scanned image documents (devoirs, compositions, scans) are rendered internally via ImageDocumentViewerScreen.
 * - Standard PDF files are opened EXTERNALLY using the user's choice of PDF viewer application (Drive, Adobe, etc.).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    docId: String,
    initialPage: Int = 1,
    repository: BibliobfRepository,
    authRepository: AuthRepository? = null,
    onNavigateBack: () -> Unit,
    onOpenAiAssistant: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val document by repository.getDocumentById(docId).collectAsStateWithLifecycle(initialValue = null)

    // Check if this is a scanned document (images)
    val isScannedDoc = remember(document) {
        ExternalPdfLauncher.isScannedDocument(document)
    }

    val parsedImagePaths = remember(document) {
        val raw = document?.pdfSamplePagesJson?.trim() ?: ""
        if (raw.startsWith("[") && (raw.contains(".jpg") || raw.contains(".jpeg") || raw.contains("/scanned_documents/"))) {
            try {
                val array = org.json.JSONArray(raw)
                (0 until array.length()).map { array.getString(it) }.filter { it.isNotBlank() }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            val rawUris = document?.imageUrisJson?.trim() ?: ""
            if (rawUris.startsWith("[")) {
                try {
                    val array = org.json.JSONArray(rawUris)
                    (0 until array.length()).map { array.getString(it) }.filter { it.isNotBlank() }
                } catch (_: Exception) {
                    emptyList()
                }
            } else emptyList()
        }
    }

    val currentUser by authRepository?.getCurrentUserFlow()?.collectAsStateWithLifecycle(initialValue = null)
        ?: remember { mutableStateOf(null) }
    val userId = currentUser?.id ?: "student_mohamed_1"

    // 1. IF IT IS A SCANNED DOCUMENT: Display the dedicated internal image viewer
    if (isScannedDoc && document != null) {
        val safePaths = if (parsedImagePaths.isNotEmpty()) parsedImagePaths else listOfNotNull(document?.coverUrl)
        ImageDocumentViewerScreen(
            document = document!!,
            imagePaths = safePaths,
            repository = repository,
            userId = userId,
            onNavigateBack = onNavigateBack,
            onOpenAiAssistant = onOpenAiAssistant
        )
        return
    }

    // 2. FOR ALL PDF DOCUMENTS: Open externally via user's choice of app
    var isPreparingPdf by remember { mutableStateOf(true) }
    var preparingStatus by remember { mutableStateOf("Préparation du document PDF...") }
    var localFile by remember { mutableStateOf<File?>(null) }
    var hasAutoOpened by remember { mutableStateOf(false) }

    fun launchExternalChooser(file: File) {
        ExternalPdfLauncher.launchChooser(context, file, document?.title)
    }

    // Auto-record reading stats and launch external PDF viewer
    LaunchedEffect(document) {
        val doc = document ?: return@LaunchedEffect
        repository.recordReadingSession(userId, doc.id, initialPage, doc.pageCount.coerceAtLeast(1), durationSeconds = 15)

        withContext(Dispatchers.IO) {
            try {
                var file = PdfStorageManager.getLocalFile(context, doc.id)
                if (file == null || !file.exists() || file.length() < 50) {
                    withContext(Dispatchers.Main) {
                        preparingStatus = "Téléchargement du fichier PDF..."
                    }
                    val result = PdfStorageManager.downloadPdf(context, doc)
                    file = result.getOrNull()
                }

                withContext(Dispatchers.Main) {
                    isPreparingPdf = false
                    if (file != null && file.exists()) {
                        localFile = file
                        if (!hasAutoOpened) {
                            hasAutoOpened = true
                            launchExternalChooser(file)
                        }
                    } else {
                        preparingStatus = "Impossible de récupérer le document."
                        snackbarHostState.showSnackbar("Impossible de charger le document PDF.")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isPreparingPdf = false
                    preparingStatus = "Erreur : ${e.message}"
                    snackbarHostState.showSnackbar("Erreur : ${e.message}")
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = document?.title ?: "Document PDF",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Lecture externe • ${document?.gradeLevel ?: ""} ${document?.subject ?: ""}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_pdf_reader_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
                    }
                },
                actions = {
                    localFile?.let { file ->
                        IconButton(
                            onClick = { launchExternalChooser(file) },
                            modifier = Modifier.testTag("btn_open_external_pdf")
                        ) {
                            Icon(
                                Icons.Filled.OpenInNew,
                                contentDescription = "Ouvrir avec un lecteur externe",
                                tint = Color.White
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SlateBluePrimary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // PDF Icon badge
                Surface(
                    shape = CircleShape,
                    color = BibliobfRed.copy(alpha = 0.12f),
                    modifier = Modifier.size(90.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.PictureAsPdf,
                            contentDescription = null,
                            tint = BibliobfRed,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = document?.title ?: "Document PDF",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "La lecture des fichiers PDF s'effectue dans l'application externe de votre choix (Google Drive, Adobe Acrobat, WPS Office, etc.).",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(28.dp))

                if (isPreparingPdf) {
                    CircularProgressIndicator(
                        color = SlateBluePrimary,
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = preparingStatus,
                        fontSize = 13.sp,
                        color = SlateBluePrimary,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    localFile?.let { file ->
                        Button(
                            onClick = { launchExternalChooser(file) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .shadow(6.dp, RoundedCornerShape(14.dp)),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Ouvrir dans mon lecteur PDF",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Retour à la bibliothèque", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
