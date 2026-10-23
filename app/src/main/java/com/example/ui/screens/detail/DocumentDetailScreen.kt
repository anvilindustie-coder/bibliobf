package com.example.ui.screens.detail

import android.content.Context
import android.content.Intent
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
import com.example.data.model.DocumentCommentEntity
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.CompactBookRowItem
import com.example.ui.components.PdfCoverView
import com.example.ui.components.StudentAvatar
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.DocumentExportHelper
import com.example.util.ExternalPdfLauncher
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
    onNavigateToAiAssistant: (String, String?) -> Unit,
    onNavigateToDetail: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"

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

    // Recommended/Related documents (same subject & level)
    val relatedDocs by repository.getRecommendedDocuments(document?.gradeLevel ?: "3e", limit = 6)
        .collectAsStateWithLifecycle(initialValue = emptyList())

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
        ExternalPdfLauncher.launchChooser(context, file, document?.title)
    }

    val isScannedDocument = remember(document) {
        ExternalPdfLauncher.isScannedDocument(document)
    }

    // Helper: Action triggered by "Lire"
    fun handleReadDocument(doc: DocumentEntity) {
        coroutineScope.launch {
            try {
                repository.recordReadingSession(userId, doc.id, 1, doc.pageCount)
            } catch (_: Exception) {}
        }

        if (isScannedDocument) {
            // Lecture interne UNIQUEMENT pour les documents scannés
            onNavigateToReader(doc.id, 1)
        } else {
            // Pour tous les fichiers PDF : ouverture HORS de l'application (choix du lecteur par l'utilisateur)
            ExternalPdfLauncher.openPdfExternally(
                context = context,
                doc = doc,
                scope = coroutineScope,
                onStatusChange = { loading: Boolean, msg: String? ->
                    isOpeningOrDownloading = loading
                    statusMessage = msg
                },
                onError = { err: String ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(err)
                    }
                }
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = document?.title ?: "Détail du document",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_detail_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .testTag("screen_document_detail")
            ) {
                // 1. PROMINENT BOOK COVER SECTION
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .width(180.dp)
                            .height(245.dp)
                            .shadow(12.dp, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .border(
                                BorderStroke(1.5.dp, if (isDark) Color(0x5538BDF8) else Color(0x330EA5E9)),
                                RoundedCornerShape(18.dp)
                            ),
                        shape = RoundedCornerShape(18.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color.White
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
                }

                // 2. ESSENTIAL DOCUMENT INFO (Title & Key Student Tags)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Only 2 essential student tags (Classe & Matière)
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailChip(label = doc.gradeLevel, color = SlateBlueContainer, textColor = SlateBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        DetailChip(label = doc.subject, color = MaterialTheme.colorScheme.surfaceVariant, textColor = MaterialTheme.colorScheme.onSurface)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3. PRIMARY ACTION BUTTONS (Directly accessible to students)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // MAIN ACTION: "LIRE"
                    Button(
                        onClick = { handleReadDocument(doc) },
                        enabled = !isOpeningOrDownloading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .shadow(4.dp, RoundedCornerShape(14.dp))
                            .testTag("btn_read_pdf"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SlateBluePrimary,
                            disabledContainerColor = SlateBluePrimary.copy(alpha = 0.6f)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isOpeningOrDownloading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = statusMessage ?: "Ouverture...",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = if (isScannedDocument) Icons.Filled.DocumentScanner else Icons.Filled.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Lire",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // DOWNLOAD PROGRESS & MANAGER CARD
                    val isActivelyDownloading = downloadStatus is DownloadStatus.Downloading
                    val isPaused = downloadStatus is DownloadStatus.Paused
                    val isFailed = downloadStatus is DownloadStatus.Failed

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
                                            val mbCur = String.format(java.util.Locale.US, "%.1f", s.bytesDownloaded.toFloat() / (1024 * 1024))
                                            val mbTot = if (s.totalBytes > 0) String.format(java.util.Locale.US, "%.1f Mo", s.totalBytes.toFloat() / (1024 * 1024)) else doc.fileSizeFormatted
                                            val speed = if (s.speedKbps > 0) " • ${s.speedKbps} Ko/s" else ""
                                            "$mbCur / $mbTot$speed"
                                        }
                                        is DownloadStatus.Paused -> {
                                            val mbCur = String.format(java.util.Locale.US, "%.1f", s.bytesDownloaded.toFloat() / (1024 * 1024))
                                            val mbTot = if (s.totalBytes > 0) String.format(java.util.Locale.US, "%.1f Mo", s.totalBytes.toFloat() / (1024 * 1024)) else doc.fileSizeFormatted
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

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (isActivelyDownloading) {
                                            IconButton(
                                                onClick = { AppDownloadManager.pauseDownload(doc.id) },
                                                modifier = Modifier.size(32.dp)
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
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Filled.PlayArrow, contentDescription = "Reprendre", modifier = Modifier.size(18.dp), tint = SlateBluePrimary)
                                            }
                                        }

                                        IconButton(
                                            onClick = { AppDownloadManager.cancelDownload(context, doc.id) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Annuler", modifier = Modifier.size(18.dp), tint = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // DOWNLOAD FOR OFFLINE BUTTON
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
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_download_offline"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isDownloadedEffective) BibliobfGreenPrimary else SlateBluePrimary
                        )
                    ) {
                        Icon(
                            imageVector = when {
                                isDownloadedEffective -> Icons.Filled.CheckCircle
                                isActivelyDownloading -> Icons.Filled.Pause
                                isPaused -> Icons.Filled.PlayArrow
                                else -> Icons.Filled.CloudDownload
                            },
                            contentDescription = null,
                            tint = if (isDownloadedEffective) BibliobfGreenPrimary else SlateBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isDownloadedEffective -> "Enregistré"
                                isActivelyDownloading -> "Pause"
                                isPaused -> "Reprendre"
                                else -> "Télécharger"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // ASK EDUCATIONAL TUTOR
                    FilledTonalButton(
                        onClick = { onNavigateToAiAssistant(doc.id, "Peux-tu m'expliquer les points clés de ce cours ?") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_ask_ai_for_doc"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(18.dp), tint = SlateBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Tuteur IA",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateBluePrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4. INTERACTIVE RATING CARD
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

                        // Auteur (with clean multi-line wrapping if long)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Auteur",
                                fontSize = 11.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = doc.authorName.ifBlank { "Non renseigné" },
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

                // 6. RELATED / ASSOCIATED DOCUMENTS (WITH COMPACT COVERS)
                val relatedFiltered = relatedDocs.filter { it.id != doc.id }
                if (relatedFiltered.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "Documents recommandés (${doc.gradeLevel})",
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
                        items(relatedFiltered) { relDoc ->
                            CompactBookRowItem(
                                document = relDoc,
                                onClick = { onNavigateToDetail(relDoc.id) }
                            )
                        }
                    }
                }

                // 7. SECTION COMMENTAIRES DU DOCUMENT (SIMPLIFIÉE & ÉPURÉE)
                Spacer(modifier = Modifier.height(28.dp))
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
                                repository.deleteDocumentComment(comment.id)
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
                            5 -> "⭐⭐⭐⭐⭐ Excellent !"
                            4 -> "⭐⭐⭐⭐ Très bon cours"
                            3 -> "⭐⭐⭐ Bon document"
                            2 -> "⭐⭐ Moyen"
                            else -> "⭐ À améliorer"
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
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
    val repliesByParent = remember(comments) { comments.filter { !it.parentId.isNullOrBlank() }.groupBy { it.parentId!! } }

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

            // Replying Banner
            if (replyingToComment != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SlateBluePrimary.copy(alpha = if (isDark) 0.2f else 0.1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Outlined.Reply,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "En réponse à ${replyingToComment.userName}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SlateBluePrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        // Cancel Reply Button (Icon-only)
                        IconButton(
                            onClick = onCancelReply,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Annuler la réponse",
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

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
                            text = if (replyingToComment != null) "Répondre à ${replyingToComment.userName}..." else "Poser une question ou donner un avis...",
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
    onReplyClick: () -> Unit,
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

            // Actions Row (Icon-only buttons: Reply and Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Reply Button (Icon-only)
                IconButton(
                    onClick = onReplyClick,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("btn_reply_comment_${comment.id}")
                ) {
                    Icon(
                        Icons.Outlined.Reply,
                        contentDescription = "Répondre au commentaire",
                        tint = SlateBluePrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Delete Button if Owner (Icon-only)
                if (isOwner) {
                    Spacer(modifier = Modifier.width(2.dp))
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
