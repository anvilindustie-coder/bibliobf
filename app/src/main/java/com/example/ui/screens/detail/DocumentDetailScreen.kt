package com.example.ui.screens.detail

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.download.AppDownloadManager
import com.example.data.download.DownloadStatus
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentCommentEntity
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.CompactBookRowItem
import com.example.ui.components.PdfCoverView
import com.example.ui.components.StudentAvatar
import com.example.ui.i18n.AppStrings
import com.example.ui.screens.learn.DocumentDirectTransformSheet
import com.example.ui.screens.learn.DocumentGeneratorTarget
import com.example.ui.theme.*
import com.example.data.model.EducationTaxonomy
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.ui.screens.learn.FlashcardStudySessionView
import com.example.util.DocumentExportHelper
import com.example.util.ExternalPdfLauncher
import com.example.util.GradeMatcher
import com.example.util.HapticHelper
import com.example.util.PdfStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentDetailScreen(
    docId: String,
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit,
    onNavigateToReader: (String, Int) -> Unit = { _, _ -> },
    onNavigateToCorrection: (String, Int) -> Unit = { _, _ -> },
    onNavigateToAiAssistant: (String, String?) -> Unit,
    onNavigateToDetail: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"

    LaunchedEffect(docId) {
        withContext(Dispatchers.IO) {
            repository.ensureDocumentHydrated(docId)
        }
    }

    val document by repository.getDocumentById(docId).collectAsStateWithLifecycle(initialValue = null)
    val isFavorite by repository.isFavorite(userId, docId).collectAsStateWithLifecycle(initialValue = false)
    val isDownloaded by repository.isDownloaded(userId, docId).collectAsStateWithLifecycle(initialValue = false)
    val downloadStates by AppDownloadManager.downloadStates.collectAsStateWithLifecycle()
    val downloadStatus = downloadStates[docId] ?: DownloadStatus.Idle
    val isDownloadedLocal = remember(document, downloadStatus) {
        PdfStorageManager.isPdfCached(context, docId)
    }
    val userRating by repository.getUserRating(userId, docId).collectAsStateWithLifecycle(initialValue = null)
    var showRatingDialog by remember { mutableStateOf(false) }
    var selectedRatingDialogStars by remember { mutableIntStateOf(5) }
    val isImageDoc = remember(document?.imageUrisJson, document?.coverUrl) {
        val json = document?.imageUrisJson
        !json.isNullOrBlank() || (!document?.coverUrl.isNullOrBlank() && (document?.pdfUrl.isNullOrBlank() || document?.coverUrl?.startsWith("/data/") == true))
    }
    val isDownloadedEffective = isDownloaded || isDownloadedLocal || (downloadStatus is DownloadStatus.Completed) || isImageDoc

    var isOpeningOrDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingReadAfterDownload by remember(docId) { mutableStateOf(false) }
    val parsedCorrections = remember(document?.correctionsJson) {
        CorrectionJsonHelper.parseCorrections(document?.correctionsJson)
    }
    var showCorrectionChooserSheet by remember { mutableStateOf(false) }
    var showDirectTransformSheet by remember { mutableStateOf(false) }
    var directTransformTarget by remember { mutableStateOf(DocumentGeneratorTarget.QUIZ) }
    var activeQuiz by remember { mutableStateOf<QuizEntity?>(null) }
    var activeQuestions by remember { mutableStateOf<List<QuizQuestionEntity>>(emptyList()) }
    var activeFlashcardDeck by remember { mutableStateOf<FlashcardDeckEntity?>(null) }
    var activeFlashcardItems by remember { mutableStateOf<List<FlashcardItemEntity>>(emptyList()) }
    var flashcardIndex by remember { mutableIntStateOf(0) }
    var isFlashcardRevealed by remember { mutableStateOf(false) }

    // Intelligent subject-first recommendations (prioritizing same subject & grade, avoiding roman dominance for STEM)
    val allVisibleDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val intelligentRelatedDocs = remember(document, allVisibleDocs) {
        val currentDoc = document ?: return@remember emptyList<DocumentEntity>()
        val otherDocs = allVisibleDocs.filter { it.id != currentDoc.id && !it.isHidden }
        val isNovel = currentDoc.docType.equals("Roman", ignoreCase = true) ||
                currentDoc.category.contains("Roman", ignoreCase = true) ||
                currentDoc.category in EducationTaxonomy.NOVEL_GENRES

        if (isNovel) {
            otherDocs.filter {
                it.docType.equals("Roman", ignoreCase = true) ||
                it.category.contains("Roman", ignoreCase = true) ||
                it.category in EducationTaxonomy.NOVEL_GENRES
            }.take(8)
        } else {
            // Pour un cours / devoir / épreuve (ex: SVT, Maths, PC, HG...) :
            // Priorité 1 : MÊME MATIÈRE de la MÊME CLASSE (aucun roman)
            val sameSubjectAndGrade = otherDocs.filter { doc ->
                !doc.docType.equals("Roman", ignoreCase = true) &&
                !doc.category.contains("Roman", ignoreCase = true) &&
                doc.subject.equals(currentDoc.subject, ignoreCase = true) &&
                GradeMatcher.isGradeStrictlyMatching(doc, currentDoc.gradeLevel)
            }

            // Priorité 2 : MÊME MATIÈRE dans d'autres classes
            val sameSubjectOtherGrades = otherDocs.filter { doc ->
                !doc.docType.equals("Roman", ignoreCase = true) &&
                !doc.category.contains("Roman", ignoreCase = true) &&
                doc.subject.equals(currentDoc.subject, ignoreCase = true) &&
                doc !in sameSubjectAndGrade
            }

            // Priorité 3 : AUTRES MATIÈRES de la MÊME CLASSE (Maths, PC, HG... pas de romans)
            val sameGradeOtherSubjects = otherDocs.filter { doc ->
                !doc.docType.equals("Roman", ignoreCase = true) &&
                !doc.category.contains("Roman", ignoreCase = true) &&
                !doc.subject.equals(currentDoc.subject, ignoreCase = true) &&
                GradeMatcher.isGradeStrictlyMatching(doc, currentDoc.gradeLevel)
            }

            val list = mutableListOf<DocumentEntity>()
            list.addAll(sameSubjectAndGrade)
            if (list.size < 6) {
                list.addAll(sameSubjectOtherGrades.take(6 - list.size))
            }
            if (list.size < 6) {
                list.addAll(sameGradeOtherSubjects.take(6 - list.size))
            }
            list.take(8)
        }
    }

    // Document Comments & Discussions (1-level nesting)
    val comments by repository.getDocumentComments(docId).collectAsStateWithLifecycle(initialValue = emptyList())
    var commentInputText by remember { mutableStateOf("") }
    var replyingToComment by remember { mutableStateOf<DocumentCommentEntity?>(null) }
    var isPostingComment by remember { mutableStateOf(false) }

    LaunchedEffect(docId) {
        repository.syncCommentsFromCloud(docId)
    }

    var showReportDialog by remember { mutableStateOf(false) }
    var reportReason by remember { mutableStateOf("Contenu à vérifier") }
    var reportDetails by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    val isDark = ThemeState.isDarkMode

    // Helper: Launch the external PDF reader app via FileProvider if desired
    fun openPdfWithExternalApp(file: File) {
        ExternalPdfLauncher.launchChooser(context, file, document?.title, document)
    }

    val isScannedDocument = remember(document) {
        ExternalPdfLauncher.isScannedDocument(document)
    }

    // Automatically open internal reader once download-before-read completes
    LaunchedEffect(downloadStatus, pendingReadAfterDownload, document?.id) {
        if (!pendingReadAfterDownload) return@LaunchedEffect
        val doc = document ?: return@LaunchedEffect
        when (downloadStatus) {
            is DownloadStatus.Completed -> {
                pendingReadAfterDownload = false
                try {
                    repository.recordReadingSession(userId, doc.id, 1, doc.pageCount)
                } catch (_: Exception) {}
                onNavigateToReader(doc.id, 1)
            }
            is DownloadStatus.Failed -> {
                pendingReadAfterDownload = false
                snackbarHostState.showSnackbar(downloadStatus.message)
            }
            else -> Unit
        }
    }

    BackHandler(enabled = pendingReadAfterDownload || isOpeningOrDownloading || showDirectTransformSheet) {
        when {
            showDirectTransformSheet -> showDirectTransformSheet = false
            pendingReadAfterDownload -> {
                pendingReadAfterDownload = false
                AppDownloadManager.cancelDownload(context, docId)
            }
            isOpeningOrDownloading -> {
                isOpeningOrDownloading = false
                downloadProgress = 0f
            }
        }
    }

    // Helper: Action to open document in an external reader app (e.g., Adobe Acrobat, Google Drive)
    fun openDocumentExternally(doc: DocumentEntity) {
        ExternalPdfLauncher.openPdfExternally(
            context = context,
            doc = doc,
            scope = coroutineScope,
            onStatusChange = { loading: Boolean, msg: String? ->
                isOpeningOrDownloading = loading
                statusMessage = msg
            },
            onProgress = { p ->
                downloadProgress = p
            },
            onError = { err: String ->
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(err)
                }
            }
        )
    }

    // Helper: Action triggered by "Lire" -> Download PDF first with progress + speed, then open internal reader
    fun handleReadDocument(doc: DocumentEntity) {
        coroutineScope.launch {
            val readyLocally = withContext(Dispatchers.IO) {
                isScannedDocument || PdfStorageManager.isPdfCached(context, doc.id)
            }
            if (readyLocally) {
                try {
                    repository.recordReadingSession(userId, doc.id, 1, doc.pageCount)
                } catch (_: Exception) {}
                onNavigateToReader(doc.id, 1)
            } else {
                pendingReadAfterDownload = true
                AppDownloadManager.startDownload(context, userId, doc)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = document?.title ?: "Détail du document",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_detail_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    // Open in external reader app (optional)
                    IconButton(
                        onClick = {
                            document?.let { doc -> openDocumentExternally(doc) }
                        },
                        modifier = Modifier.testTag("btn_detail_open_external")
                    ) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = "Ouvrir dans un lecteur externe",
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }

                    // Share / Export button
                    IconButton(
                        onClick = {
                            document?.let { doc ->
                                DocumentExportHelper.exportDocument(context, doc)
                            }
                        },
                        modifier = Modifier.testTag("btn_detail_export")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Exporter", tint = SlateBluePrimary)
                    }

                    // Favorite button
                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                repository.toggleFavorite(userId, docId)
                                snackbarHostState.showSnackbar(
                                    if (!isFavorite) "Ajouté à vos favoris" else "Retiré des favoris"
                                )
                            }
                        },
                        modifier = Modifier.testTag("btn_favorite_toggle")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favori",
                            tint = if (isFavorite) BibliobfRed else (if (isDark) DarkTextSecondary else LightTextSecondary)
                        )
                    }

                    // Report button
                    IconButton(
                        onClick = { showReportDialog = true },
                        modifier = Modifier.testTag("btn_report_doc")
                    ) {
                        Icon(
                            Icons.Outlined.Flag,
                            contentDescription = "Signaler",
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { paddingValues ->
        if (document == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SlateBluePrimary)
            }
        } else {
            val doc = document ?: return@Scaffold
            val detailScrollState = rememberScrollState()
            LaunchedEffect(detailScrollState) {
                androidx.compose.runtime.snapshotFlow { detailScrollState.value / 180 }
                    .collect { bucket ->
                        if (bucket > 0 && detailScrollState.isScrollInProgress) {
                            com.example.ui.components.FloatingAiBubbleState.notifyScrollActivity("detail")
                        }
                    }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues)
                    .imePadding()
                    .verticalScroll(detailScrollState)
                    .testTag("screen_document_detail")
            ) {
                // 1. HERO HEADER CARD (Cover + Title + Key Badges)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = if (isDark) Color(0xFF1E293B).copy(alpha = 0.72f) else Color.White,
                    border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                    shadowElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = if (isDark) {
                                        listOf(SlateBluePrimary.copy(alpha = 0.14f), Color.Transparent)
                                    } else {
                                        listOf(SlateBluePrimary.copy(alpha = 0.08f), Color.Transparent)
                                    }
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(156.dp)
                                .height(216.dp)
                                .shadow(12.dp, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .border(
                                    BorderStroke(1.5.dp, if (isDark) Color(0x5538BDF8) else Color(0x330EA5E9)),
                                    RoundedCornerShape(16.dp)
                                ),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDark) Color(0xFF0F172A) else Color.White
                        ) {
                            PdfCoverView(
                                document = doc,
                                modifier = Modifier.fillMaxSize(),
                                isFavorite = isFavorite,
                                onToggleFavorite = {
                                    coroutineScope.launch {
                                        repository.toggleFavorite(userId, docId)
                                    }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = com.example.util.PdfStorageManager.formatDisplayTitle(doc),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DetailChip(
                                label = com.example.util.GradeMatcher.formatCompactGradeBadge(doc.gradeLevel),
                                color = SlateBlueContainer,
                                textColor = SlateBluePrimary
                            )
                            if (doc.subject.isNotBlank()) {
                                DetailChip(
                                    label = doc.subject,
                                    color = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9),
                                    textColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (doc.pageCount > 0) {
                                DetailChip(
                                    label = "${doc.pageCount} p.",
                                    color = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9),
                                    textColor = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                            if (doc.fileSizeFormatted.isNotBlank()) {
                                DetailChip(
                                    label = doc.fileSizeFormatted,
                                    color = if (isDark) Color(0xFF334155) else Color(0xFFF1F5F9),
                                    textColor = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 3. PRIMARY ACTION BUTTONS (Directly accessible to students)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val activeReadingDownload = pendingReadAfterDownload && (downloadStatus is DownloadStatus.Downloading)
                    val activeReadingStatus = downloadStatus as? DownloadStatus.Downloading
                    val isActivelyDownloading = downloadStatus is DownloadStatus.Downloading
                    val isPaused = downloadStatus is DownloadStatus.Paused
                    val isFailed = downloadStatus is DownloadStatus.Failed

                    // ROW 1 (TOP): LIRE | TÉLÉCHARGER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { handleReadDocument(doc) },
                            enabled = !isOpeningOrDownloading && !pendingReadAfterDownload,
                            modifier = Modifier
                                .weight(1.1f)
                                .heightIn(min = 48.dp)
                                .shadow(3.dp, RoundedCornerShape(16.dp))
                                .testTag("btn_read_pdf"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SlateBluePrimary,
                                disabledContainerColor = SlateBluePrimary.copy(alpha = 0.72f)
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (isOpeningOrDownloading || pendingReadAfterDownload) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(17.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val btnStatusText = when {
                                    activeReadingDownload && activeReadingStatus != null -> {
                                        val pct = (activeReadingStatus.progress * 100).toInt().coerceIn(0, 100)
                                        "$pct%"
                                    }
                                    pendingReadAfterDownload -> "Préparation"
                                    else -> statusMessage ?: "Ouverture"
                                }
                                Text(
                                    text = btnStatusText,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(
                                    imageVector = if (isScannedDocument) Icons.Filled.DocumentScanner else Icons.Filled.MenuBook,
                                    contentDescription = "Lire le document",
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Lire",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    if (isImageDoc) {
                                        snackbarHostState.showSnackbar("Document disponible hors ligne.")
                                    } else if (isDownloadedEffective) {
                                        repository.removeDownload(context, userId, doc.id)
                                        snackbarHostState.showSnackbar("Document retiré du stockage.")
                                    } else if (isActivelyDownloading) {
                                        AppDownloadManager.pauseDownload(doc.id)
                                    } else if (isPaused || isFailed) {
                                        AppDownloadManager.startDownload(context, userId, doc) { success ->
                                            if (success) {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("Document enregistré hors ligne !")
                                                }
                                            }
                                        }
                                    } else {
                                        AppDownloadManager.startDownload(context, userId, doc) { success ->
                                            coroutineScope.launch {
                                                if (success) {
                                                    snackbarHostState.showSnackbar("Document enregistré hors ligne !")
                                                } else {
                                                    snackbarHostState.showSnackbar("Erreur de téléchargement.")
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_download_offline"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isDownloadedEffective) BibliobfGreenPrimary.copy(alpha = 0.55f)
                                else SlateBluePrimary.copy(alpha = 0.45f)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isDownloadedEffective) {
                                    BibliobfGreenPrimary.copy(alpha = if (isDark) 0.16f else 0.08f)
                                } else {
                                    SlateBluePrimary.copy(alpha = if (isDark) 0.12f else 0.05f)
                                },
                                contentColor = if (isDownloadedEffective) {
                                    if (isDark) Color(0xFF6EE7B7) else BibliobfGreenPrimary
                                } else {
                                    if (isDark) SkyBlueLight else SlateBluePrimary
                                }
                            )
                        ) {
                            Icon(
                                imageVector = when {
                                    isDownloadedEffective -> Icons.Filled.CheckCircle
                                    isActivelyDownloading -> Icons.Filled.Pause
                                    isPaused -> Icons.Filled.PlayArrow
                                    else -> Icons.Filled.CloudDownload
                                },
                                contentDescription = "Télécharger pour lecture hors ligne",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isDownloadedEffective -> "Enregistré"
                                    isActivelyDownloading -> "Pause"
                                    isPaused -> "Reprendre"
                                    else -> "Télécharger"
                                },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // DOWNLOAD PROGRESS & MANAGER CARD (shown only while downloading/paused/failed)
                    AnimatedVisibility(visible = isActivelyDownloading || isPaused || isFailed) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    isFailed -> if (isDark) Color(0xFF3B1E1E) else Color(0xFFFEE2E2)
                                    isPaused -> if (isDark) Color(0xFF2C281E) else Color(0xFFFEF3C7)
                                    else -> SlateBlueContainer
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isFailed -> Color(0xFFEF4444)
                                    isPaused -> Color(0xFFF59E0B)
                                    else -> SlateBluePrimary.copy(alpha = 0.3f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = when {
                                                isFailed -> Icons.Filled.ErrorOutline
                                                isPaused -> Icons.Filled.PauseCircleOutline
                                                else -> Icons.Filled.CloudDownload
                                            },
                                            contentDescription = null,
                                            tint = when {
                                                isFailed -> Color(0xFFDC2626)
                                                isPaused -> Color(0xFFD97706)
                                                else -> SlateBluePrimary
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = when (val s = downloadStatus) {
                                                is DownloadStatus.Downloading -> if (s.isResuming) "Reprise..." else "Téléchargement..."
                                                is DownloadStatus.Paused -> "En pause"
                                                is DownloadStatus.Failed -> "Interrompu"
                                                else -> "Téléchargement"
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                isFailed -> Color(0xFFDC2626)
                                                isPaused -> Color(0xFFD97706)
                                                else -> SlateBluePrimary
                                            }
                                        )
                                    }

                                    Text(
                                        text = when (val s = downloadStatus) {
                                            is DownloadStatus.Downloading -> "${(s.progress * 100).toInt()}%"
                                            is DownloadStatus.Paused -> "${(s.progress * 100).toInt()}%"
                                            else -> ""
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = when {
                                            isFailed -> Color(0xFFDC2626)
                                            isPaused -> Color(0xFFD97706)
                                            else -> SlateBluePrimary
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                val currentProgress = when (val s = downloadStatus) {
                                    is DownloadStatus.Downloading -> s.progress
                                    is DownloadStatus.Paused -> s.progress
                                    else -> 0f
                                }

                                LinearProgressIndicator(
                                    progress = { currentProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .testTag("progress_pdf_download"),
                                    color = when {
                                        isFailed -> Color(0xFFDC2626)
                                        isPaused -> Color(0xFFD97706)
                                        else -> SlateBluePrimary
                                    },
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val detailText = when (val s = downloadStatus) {
                                        is DownloadStatus.Downloading -> {
                                            val mbCur = AppDownloadManager.formatBytes(s.bytesDownloaded)
                                            val mbTot = if (s.totalBytes > 0) AppDownloadManager.formatBytes(s.totalBytes) else doc.fileSizeFormatted
                                            val speed = if (s.speedKbps > 0) " • ${AppDownloadManager.formatSpeed(s.speedKbps)}" else ""
                                            "$mbCur / $mbTot$speed"
                                        }
                                        is DownloadStatus.Paused -> {
                                            val mbCur = AppDownloadManager.formatBytes(s.bytesDownloaded)
                                            val mbTot = if (s.totalBytes > 0) AppDownloadManager.formatBytes(s.totalBytes) else doc.fileSizeFormatted
                                            "$mbCur / $mbTot"
                                        }
                                        is DownloadStatus.Failed -> s.message
                                        else -> ""
                                    }

                                    Text(
                                        text = detailText,
                                        fontSize = 11.5.sp,
                                        color = if (isDark) DarkTextSecondary else Color(0xFF64748B),
                                        modifier = Modifier.weight(1f)
                                    )

                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (isActivelyDownloading) {
                                            IconButton(
                                                onClick = { AppDownloadManager.pauseDownload(doc.id) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Filled.Pause, contentDescription = "Mettre en pause", modifier = Modifier.size(18.dp))
                                            }
                                        } else if (isPaused || isFailed) {
                                            IconButton(
                                                onClick = {
                                                    AppDownloadManager.startDownload(context, userId, doc) { success ->
                                                        if (success) {
                                                            coroutineScope.launch {
                                                                snackbarHostState.showSnackbar("Téléchargement terminé !")
                                                            }
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Filled.PlayArrow, contentDescription = "Reprendre", modifier = Modifier.size(18.dp), tint = SlateBluePrimary)
                                            }
                                        }

                                        IconButton(
                                            onClick = { AppDownloadManager.cancelDownload(context, doc.id) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Annuler", modifier = Modifier.size(18.dp), tint = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // AFFICHER LE CORRIGÉ (officiel si joint, sinon redirection vers l'IA pour les sujets/exercices)
                    if (parsedCorrections.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = {
                                if (parsedCorrections.size == 1) {
                                    onNavigateToCorrection(doc.id, 0)
                                } else {
                                    showCorrectionChooserSheet = true
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_show_correction"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isDark) Color(0xFF064E3B) else BibliobfGreenContainer,
                                contentColor = if (isDark) Color(0xFFA7F3D0) else BibliobfGreenPrimary
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FactCheck,
                                contentDescription = "Afficher le corrigé",
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (parsedCorrections.size == 1) {
                                    "Afficher le corrigé"
                                } else {
                                    "Afficher le corrigé (${parsedCorrections.size})"
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (com.example.util.AiCorrectionPromptHelper.isSubjectOrHomeworkDoc(doc)) {
                        FilledTonalButton(
                            onClick = {
                                onNavigateToAiAssistant(
                                    doc.id,
                                    com.example.util.AiCorrectionPromptHelper.buildFullCorrectionPrompt(doc)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("btn_show_correction_ai"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isDark) Color(0xFF0C4A6E) else SkyBlueContainer,
                                contentColor = if (isDark) SkyBlueLight else SkyBlueOnContainer
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Obtenir le corrigé avec l'assistant",
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Corrigé",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (showCorrectionChooserSheet && parsedCorrections.isNotEmpty()) {
                        ModalBottomSheet(
                            onDismissRequest = { showCorrectionChooserSheet = false },
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Choisir un corrigé",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                parsedCorrections.forEachIndexed { idx, corr ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                showCorrectionChooserSheet = false
                                                onNavigateToCorrection(doc.id, idx)
                                            }
                                            .testTag("item_choose_correction_$idx")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (corr.isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Collections,
                                                contentDescription = null,
                                                tint = if (corr.isPdf) BibliobfRed else AcademicBluePrimary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = corr.title,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = if (corr.isPdf) "PDF • ${corr.effectivePageCount} page(s)" else "Photos • ${corr.effectivePageCount} page(s)",
                                                    fontSize = 12.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Filled.ChevronRight,
                                                contentDescription = null,
                                                tint = SlateBluePrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ROW 2 (MIDDLE): ASSISTANT | RÉSUMÉ (both extract real document content in AI Tutor)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onNavigateToAiAssistant(
                                    doc.id,
                                    com.example.util.AiCorrectionPromptHelper.buildExplainPrompt(doc)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_ask_ai_for_doc"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AcademicBluePrimary.copy(alpha = if (isDark) 0.22f else 0.12f),
                                contentColor = if (isDark) SkyBlueLight else AcademicBluePrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Ouvrir l'assistant sur ce document",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Assistant",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                onNavigateToAiAssistant(
                                    doc.id,
                                    com.example.util.AiCorrectionPromptHelper.buildSummaryPrompt(doc)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_detail_summary"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFF7C3AED).copy(alpha = if (isDark) 0.22f else 0.10f),
                                contentColor = if (isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Summarize,
                                contentDescription = "Résumer ce document",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Résumé",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // ROW 3 (BOTTOM): QUIZ | FLASHCARDS (compact balanced row)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                directTransformTarget = DocumentGeneratorTarget.QUIZ
                                showDirectTransformSheet = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_detail_create_quiz"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            border = BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFFD97706).copy(alpha = if (isDark) 0.15f else 0.06f),
                                contentColor = if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = "Transformer en Quiz",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Quiz",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                directTransformTarget = DocumentGeneratorTarget.FLASHCARDS
                                showDirectTransformSheet = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_detail_create_flashcards"),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = BibliobfGreen.copy(alpha = if (isDark) 0.15f else 0.06f),
                                contentColor = if (isDark) Color(0xFF6EE7B7) else BibliobfGreen
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = "Transformer en Flashcards",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Flashcards",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))


                // 5. DESCRIPTION CARD (if present)
                if (doc.description.isNotBlank()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Description",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = doc.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                lineHeight = 20.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // 6. TECHNICAL & SECONDARY INFORMATIONS CARD (Placed at bottom, vertically arranged without horizontal crowding)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Informations",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        // Auteur (Affichage propre: Mhd Sissaogo pour l'admin, nom réel pour les autres auteurs)
                        val authorDisplay = remember(doc.authorName, doc.authorId) {
                            val rawAuthor = doc.authorName.trim()
                            val authorId = doc.authorId.trim().lowercase()
                            when {
                                authorId.contains("admin") || rawAuthor.contains("admin", ignoreCase = true) ||
                                rawAuthor.equals("moi", ignoreCase = true) || rawAuthor.equals("Direction BiblioBF", ignoreCase = true) ||
                                rawAuthor.isBlank() || rawAuthor.equals("Non renseigné", ignoreCase = true) ||
                                rawAuthor.equals("Éducation Nationale BF", ignoreCase = true) -> "Mhd Sissaogo"
                                else -> rawAuthor
                            }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Auteur",
                                fontSize = 11.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = authorDisplay,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                softWrap = true
                            )
                        }

                        // Année
                        if (doc.year > 0) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Année",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${doc.year}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Pages
                        if (doc.pageCount > 0) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Nombre de pages",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${doc.pageCount} pages",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Taille du fichier
                        if (doc.fileSizeFormatted.isNotBlank()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Taille",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = doc.fileSizeFormatted,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Téléchargements
                        if (doc.downloadCount > 0) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Téléchargements",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${doc.downloadCount}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // 7. SECTION COMMENTAIRES DU DOCUMENT (Suit directement les informations du document)
                Spacer(modifier = Modifier.height(22.dp))
                DocumentCommentsSection(
                    comments = comments,
                    currentUserId = userId,
                    currentUserName = currentUser?.fullName ?: "Élève",
                    currentUserGrade = currentUser?.gradeLevel ?: document?.gradeLevel,
                    commentInputText = commentInputText,
                    onCommentInputTextChange = { commentInputText = it },
                    replyingToComment = replyingToComment,
                    onStartReply = { replyingToComment = it },
                    onCancelReply = { replyingToComment = null },
                    isPosting = isPostingComment,
                    onSendComment = { text, parentComment ->
                        if (text.isNotBlank()) {
                            isPostingComment = true
                            coroutineScope.launch {
                                try {
                                    repository.addDocumentComment(
                                        docId = docId,
                                        userId = userId,
                                        userName = currentUser?.fullName ?: "Élève",
                                        userGrade = currentUser?.gradeLevel ?: document?.gradeLevel ?: "3e",
                                        text = text.trim(),
                                        parentId = parentComment?.id,
                                        replyToUserName = parentComment?.userName,
                                        parentCommentAuthorId = parentComment?.userId,
                                        documentTitle = document?.title ?: "Document",
                                        documentUploaderId = document?.authorId
                                    )
                                    commentInputText = ""
                                    replyingToComment = null
                                    snackbarHostState.showSnackbar("Commentaire publié !")
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Erreur lors de l'envoi : ${e.localizedMessage}")
                                } finally {
                                    isPostingComment = false
                                }
                            }
                        }
                    },
                    onDeleteComment = { comment ->
                        coroutineScope.launch {
                            try {
                                repository.deleteDocumentComment(comment.id, comment.userId)
                                snackbarHostState.showSnackbar("Commentaire supprimé")
                            } catch (_: Exception) {}
                        }
                    },
                    onRefresh = {
                        coroutineScope.launch {
                            repository.syncCommentsFromCloud(docId)
                        }
                    },
                    isDark = isDark
                )

                // 8. INTERACTIVE RATING CARD (Placed after comments)
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("card_interactive_rating"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (userRating != null) BibliobfYellow.copy(alpha = 0.5f)
                        else if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (doc.rating > 0f) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = null,
                                    tint = if (doc.rating > 0f) BibliobfYellow else (if (isDark) DarkTextTertiary else LightTextTertiary),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Évaluation",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (doc.rating > 0f) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BibliobfYellow.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = String.format(java.util.Locale.US, "%.1f / 5", doc.rating),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = if (isDark) Color(0xFFFDE047) else Color(0xFFB45309),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 5 INTERACTIVE STARS
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val activeStars = userRating ?: 0
                            for (star in 1..5) {
                                val isSelected = star <= activeStars
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            repository.rateDocument(userId, doc.id, star)
                                            val msg = AppStrings.t("detail_rating_saved").format(star)
                                            snackbarHostState.showSnackbar(msg)
                                        }
                                    },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("btn_star_$star")
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                        contentDescription = "Noter $star sur 5",
                                        tint = if (isSelected) BibliobfYellow else if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 9. DOCUMENTS RECOMMANDÉS INTELLIGENTS (Priorité à la même matière et même classe)
                if (intelligentRelatedDocs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    val isNovel = doc.docType.equals("Roman", ignoreCase = true) ||
                            doc.category.contains("Roman", ignoreCase = true) ||
                            doc.category in EducationTaxonomy.NOVEL_GENRES
                    val recTitle = when {
                        isNovel -> "Autres romans recommandés"
                        intelligentRelatedDocs.any { it.subject.equals(doc.subject, ignoreCase = true) } ->
                            "Autres documents de ${doc.subject} (${doc.gradeLevel})"
                        else -> "Documents recommandés (${doc.gradeLevel})"
                    }

                    Text(
                        text = recTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(intelligentRelatedDocs) { relDoc ->
                            CompactBookRowItem(
                                document = relDoc,
                                onClick = { onNavigateToDetail(relDoc.id) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(40.dp))
            }
        }
    }

    // Report Dialog
    if (showReportDialog) {
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Signaler ce document", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Pourquoi souhaitez-vous signaler ce document ?", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))

                    listOf(
                        "Mauvaise classe / niveau",
                        "Mauvaise matière / catégorie",
                        "Document incomplet ou illisible",
                        "Erreur dans le corrigé",
                        "Doublon",
                        "Autre"
                    ).forEach { reason ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { reportReason = reason }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = reportReason == reason,
                                onClick = { reportReason = reason }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(reason, fontSize = 13.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reportDetails,
                        onValueChange = { reportDetails = it },
                        label = { Text("Précisions (optionnel)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            repository.reportDocument(userId, docId, document?.title ?: "", reportReason, reportDetails)
                            showReportDialog = false
                            snackbarHostState.showSnackbar("Signalement envoyé à l'équipe pédagogique. Merci !")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text("Envoyer le signalement")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    // Rating Dialog
    if (showRatingDialog) {
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            icon = {
                Icon(Icons.Filled.Star, contentDescription = null, tint = BibliobfYellow, modifier = Modifier.size(36.dp))
            },
            title = {
                Text(
                    text = AppStrings.t("detail_rate_document"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = AppStrings.t("detail_rate_instruction"),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (star in 1..5) {
                            val isSelected = star <= selectedRatingDialogStars
                            IconButton(
                                onClick = { selectedRatingDialogStars = star },
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("dialog_star_$star")
                            ) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                    contentDescription = "$star étoiles",
                                    tint = if (isSelected) BibliobfYellow else if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = when (selectedRatingDialogStars) {
                            5 -> "Excellent !"
                            4 -> "Très bon cours"
                            3 -> "Bon document"
                            2 -> "Moyen"
                            else -> "À améliorer"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = BibliobfYellow
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            repository.rateDocument(userId, docId, selectedRatingDialogStars)
                            showRatingDialog = false
                            val msg = AppStrings.t("detail_rating_saved").format(selectedRatingDialogStars)
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                ) {
                    Text(AppStrings.t("action_save"), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRatingDialog = false }) {
                    Text(AppStrings.t("action_cancel"))
                }
            }
        )
    }

    // Download Progress Dialog (Download-before-Read OR External Reader) with live % & internet speed
    if (pendingReadAfterDownload || isOpeningOrDownloading) {
        val activeDownload = downloadStatus as? DownloadStatus.Downloading
        val effectiveProgress = when {
            pendingReadAfterDownload && activeDownload != null -> activeDownload.progress
            pendingReadAfterDownload -> 0.05f
            else -> downloadProgress
        }
        val effectiveStatusMsg = when {
            pendingReadAfterDownload && activeDownload?.isResuming == true -> "Reprise du téléchargement..."
            pendingReadAfterDownload -> "Téléchargement avant lecture..."
            else -> statusMessage ?: "Téléchargement du document..."
        }
        val notice = if (pendingReadAfterDownload) {
            "Le document s'ouvrira automatiquement dès la fin du téléchargement."
        } else {
            "Vous pourrez choisir votre lecteur externe dès la fin du téléchargement."
        }
        com.example.ui.components.PdfDownloadProgressDialog(
            documentTitle = document?.title ?: "Document PDF",
            progress = effectiveProgress,
            statusMessage = effectiveStatusMsg,
            bytesDownloaded = activeDownload?.bytesDownloaded ?: 0L,
            totalBytes = activeDownload?.totalBytes ?: 0L,
            speedKbps = activeDownload?.speedKbps ?: 0L,
            noticeText = notice,
            onCancel = {
                if (pendingReadAfterDownload) {
                    pendingReadAfterDownload = false
                    AppDownloadManager.cancelDownload(context, docId)
                } else {
                    isOpeningOrDownloading = false
                    downloadProgress = 0f
                }
            }
        )
    }

    if (showDirectTransformSheet && document != null) {
        DocumentDirectTransformSheet(
            doc = document!!,
            initialTarget = directTransformTarget,
            repository = repository,
            userId = userId,
            onDismiss = { showDirectTransformSheet = false },
            onQuizCreatedWithQuestions = { quiz, questions ->
                showDirectTransformSheet = false
                if (questions.isNotEmpty()) {
                    activeQuiz = quiz
                    activeQuestions = questions
                } else {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Quiz créé et enregistré avec succès !")
                    }
                }
            },
            onDeckCreatedWithItems = { deck, items ->
                showDirectTransformSheet = false
                if (items.isNotEmpty()) {
                    activeFlashcardDeck = deck
                    activeFlashcardItems = items
                    flashcardIndex = 0
                    isFlashcardRevealed = false
                } else {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Flashcards créées et enregistrées avec succès !")
                    }
                }
            }
        )
    }

    val currentQuiz = activeQuiz
    if (currentQuiz != null && activeQuestions.isNotEmpty()) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { activeQuiz = null },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                com.example.ui.screens.learn.DocumentQuizSessionContent(
                    quiz = currentQuiz,
                    questions = activeQuestions,
                    repository = repository,
                    userId = userId,
                    onQuizUpdated = { newQuiz, newQuestions ->
                        activeQuiz = newQuiz
                        activeQuestions = newQuestions
                    },
                    onClose = { activeQuiz = null }
                )
            }
        }
    }

    val currentFlashcardDeck = activeFlashcardDeck
    if (currentFlashcardDeck != null && activeFlashcardItems.isNotEmpty()) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { activeFlashcardDeck = null },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface
            ) {
                com.example.ui.screens.learn.DocumentFlashcardSessionContent(
                    deck = currentFlashcardDeck,
                    cards = activeFlashcardItems,
                    repository = repository,
                    userId = userId,
                    onDeckUpdated = { newDeck, newItems ->
                        activeFlashcardDeck = newDeck
                        activeFlashcardItems = newItems
                        flashcardIndex = 0
                        isFlashcardRevealed = false
                    },
                    onClose = { activeFlashcardDeck = null },
                    backButtonLabel = "Fermer"
                )
            }
        }
    }
}

@Composable
private fun DetailChip(label: String, color: Color, textColor: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
private fun DocumentCommentsSection(
    comments: List<DocumentCommentEntity>,
    currentUserId: String,
    currentUserName: String,
    currentUserGrade: String?,
    commentInputText: String,
    onCommentInputTextChange: (String) -> Unit,
    replyingToComment: DocumentCommentEntity?,
    onStartReply: (DocumentCommentEntity) -> Unit,
    onCancelReply: () -> Unit,
    isPosting: Boolean,
    onSendComment: (String, DocumentCommentEntity?) -> Unit,
    onDeleteComment: (DocumentCommentEntity) -> Unit,
    onRefresh: () -> Unit,
    isDark: Boolean
) {
    val rootComments = remember(comments) { comments.filter { it.parentId.isNullOrBlank() } }
    val repliesByParent = remember(comments) { comments.filter { !it.parentId.isNullOrBlank() }.groupBy { it.parentId.orEmpty() } }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("section_document_comments"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF1E293B).copy(alpha = 0.85f) else Color(0xFFF8FAFC)
        ),
        border = BorderStroke(
            1.dp,
            if (isDark) Color(0x2238BDF8) else Color(0x15000000)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header with Count & Refresh (Icon-only)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(SlateBluePrimary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Forum,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Commentaires",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SlateBluePrimary.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "${comments.size}",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateBluePrimary
                        )
                    }
                }

                // Refresh Button (Icon-only)
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .testTag("btn_refresh_comments")
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "Actualiser les commentaires",
                        tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Input Bar (Icon-only Send Button)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StudentAvatar(
                    photoUri = null,
                    fullName = currentUserName,
                    size = 32.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = commentInputText,
                    onValueChange = onCommentInputTextChange,
                    placeholder = {
                        Text(
                            text = "Poser une question ou donner un avis...",
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input_comment_text"),
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SlateBluePrimary,
                        unfocusedBorderColor = if (isDark) Color(0x33FFFFFF) else Color(0x22000000)
                    ),
                    singleLine = false,
                    maxLines = 3
                )
                Spacer(modifier = Modifier.width(8.dp))
                // Send Button (Icon-only)
                IconButton(
                    onClick = { onSendComment(commentInputText, replyingToComment) },
                    enabled = commentInputText.isNotBlank() && !isPosting,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (commentInputText.isNotBlank() && !isPosting) SlateBluePrimary else Color.Gray.copy(alpha = 0.35f)
                        )
                        .testTag("btn_send_comment")
                ) {
                    if (isPosting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            Icons.Filled.Send,
                            contentDescription = "Publier le commentaire",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Comments List
            if (rootComments.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDark) Color(0x22000000) else Color(0x08000000),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Aucun commentaire pour l'instant. Soyez le premier à poser une question ou donner votre avis !",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextTertiary else LightTextTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rootComments.forEach { rootComment ->
                        val replies = repliesByParent[rootComment.id] ?: emptyList()

                        CommentItemCard(
                            comment = rootComment,
                            currentUserId = currentUserId,
                            isReply = false,
                            onReplyClick = { onStartReply(rootComment) },
                            onDeleteClick = { onDeleteComment(rootComment) },
                            isDark = isDark
                        )

                        // 1-Level Nested Replies
                        if (replies.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .padding(start = 28.dp)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                replies.forEach { replyComment ->
                                    CommentItemCard(
                                        comment = replyComment,
                                        currentUserId = currentUserId,
                                        isReply = true,
                                        onReplyClick = { onStartReply(rootComment) },
                                        onDeleteClick = { onDeleteComment(replyComment) },
                                        isDark = isDark
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItemCard(
    comment: DocumentCommentEntity,
    currentUserId: String,
    isReply: Boolean,
    onReplyClick: () -> Unit = {},
    onDeleteClick: () -> Unit,
    isDark: Boolean
) {
    val isOwner = comment.userId == currentUserId

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isReply) {
            if (isDark) Color(0xFF0F172A) else Color(0xFFF1F5F9)
        } else {
            if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF)
        },
        border = BorderStroke(
            1.dp,
            if (isDark) Color(0x2238BDF8) else Color(0x12000000)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // User Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StudentAvatar(
                        photoUri = null,
                        fullName = comment.userName,
                        size = if (isReply) 26.dp else 30.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = comment.userName,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isReply) 12.5.sp else 13.5.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!comment.userGrade.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BibliobfTeal.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = comment.userGrade,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = BibliobfTeal
                                    )
                                }
                            }
                        }

                        if (isReply && !comment.replyToUserName.isNullOrBlank()) {
                            Text(
                                text = "Réponse à @${comment.replyToUserName}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = SlateBluePrimary
                            )
                        }
                    }
                }

                // Time
                Text(
                    text = formatCommentTime(comment.createdAtMillis),
                    fontSize = 11.sp,
                    color = if (isDark) DarkTextTertiary else LightTextTertiary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Comment Content
            Text(
                text = comment.text,
                fontSize = if (isReply) 12.5.sp else 13.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                lineHeight = 18.sp
            )

            // Actions Row (Delete button if owner)
            if (isOwner) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("btn_delete_comment_${comment.id}")
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Supprimer le commentaire",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatCommentTime(millis: Long): String {
    val diff = System.currentTimeMillis() - millis
    return when {
        diff < 60_000L -> "À l'instant"
        diff < 3600_000L -> "${diff / 60_000L} min"
        diff < 86400_000L -> "${diff / 3600_000L} h"
        else -> {
            val sdf = SimpleDateFormat("dd/MM/yy", Locale.FRANCE)
            sdf.format(Date(millis))
        }
    }
}
