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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.download.AppDownloadManager
import com.example.data.download.DownloadStatus
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.CompactBookRowItem
import com.example.ui.components.PdfCoverView
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.DocumentExportHelper
import com.example.util.ExternalPdfLauncher
import com.example.util.PdfStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
                // 1. PROMINENT BOOK COVER SECTION (Centered, high-contrast, beautiful frame)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .width(180.dp)
                            .height(245.dp)
                            .shadow(16.dp, RoundedCornerShape(18.dp))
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

                // 2. DOCUMENT INFO & BADGES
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
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Badges Row (Niveau, Matière, Année, Type)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailChip(label = doc.gradeLevel, color = SlateBlueContainer, textColor = SlateBluePrimary)
                        Spacer(modifier = Modifier.width(6.dp))
                        DetailChip(label = doc.subject, color = MaterialTheme.colorScheme.surfaceVariant, textColor = MaterialTheme.colorScheme.onSurface)
                        Spacer(modifier = Modifier.width(6.dp))
                        DetailChip(label = "${doc.year}", color = BibliobfYellowContainer, textColor = BibliobfYellowDark)
                        Spacer(modifier = Modifier.width(6.dp))
                        DetailChip(label = doc.category, color = SlateBluePrimary.copy(alpha = 0.15f), textColor = SlateBluePrimary)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Auteur / Ministère : ${doc.authorName}",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3. STATS BAR (Notes, Téléchargements, Pages, Taille)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatItem(
                            icon = if (doc.rating > 0f) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            label = if (doc.rating > 0f) String.format(java.util.Locale.US, "%.1f / 5", doc.rating) else "Non noté",
                            sublabel = AppStrings.t("detail_rating"),
                            tint = if (doc.rating > 0f) BibliobfYellow else (if (isDark) DarkTextTertiary else LightTextTertiary),
                            onClick = {
                                selectedRatingDialogStars = userRating ?: 5
                                showRatingDialog = true
                            },
                            modifier = Modifier.testTag("stat_item_rating")
                        )
                        StatItem(icon = Icons.Filled.FileDownload, label = "${doc.downloadCount}", sublabel = "Téléchargements", tint = SlateBluePrimary)
                        StatItem(icon = Icons.Filled.MenuBook, label = "${doc.pageCount} pages", sublabel = "Volume", tint = SlateBluePrimary)
                        StatItem(icon = Icons.Filled.Storage, label = doc.fileSizeFormatted, sublabel = "Taille", tint = if (isDark) DarkTextSecondary else LightTextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 4. PRIMARY ACTION BUTTONS
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // MAIN ACTION: "LIRE LE DOCUMENT" (DIRECT EXTERNAL VIEWER OPENING)
                    Button(
                        onClick = { handleReadDocument(doc) },
                        enabled = !isOpeningOrDownloading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .shadow(8.dp, RoundedCornerShape(16.dp))
                            .testTag("btn_read_pdf"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SlateBluePrimary,
                            disabledContainerColor = SlateBluePrimary.copy(alpha = 0.6f)
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        if (isOpeningOrDownloading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = statusMessage ?: "Ouverture du lecteur PDF...",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        } else {
                            if (isScannedDocument) {
                                Icon(
                                    imageVector = Icons.Filled.DocumentScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Lire le document scanné",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Ouvrir avec mon lecteur PDF",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isScannedDocument) {
                            "Lecture intégrée dans l'application pour les documents numérisés"
                        } else {
                            "S'ouvre dans votre application préférée (Google Drive, Adobe Acrobat, etc.)"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                    )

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
                                                is DownloadStatus.Downloading -> if (s.isResuming) "Reprise du téléchargement..." else "Téléchargement en cours..."
                                                is DownloadStatus.Paused -> "Téléchargement en pause"
                                                is DownloadStatus.Failed -> "Téléchargement interrompu"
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
                                            "$mbCur / $mbTot sauvegardés"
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
                                                                snackbarHostState.showSnackbar("Téléchargement terminé avec succès !")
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
                                    snackbarHostState.showSnackbar("Ce document numérisé est déjà disponible hors ligne sur votre appareil.")
                                } else if (isDownloadedEffective) {
                                    repository.removeDownload(context, userId, doc.id)
                                    snackbarHostState.showSnackbar("Document retiré du stockage hors ligne.")
                                } else if (isActivelyDownloading) {
                                    AppDownloadManager.pauseDownload(doc.id)
                                } else if (isPaused || isFailed) {
                                    AppDownloadManager.startDownload(context, userId, doc) { success ->
                                        if (success) {
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar("Document prêt pour la révision hors ligne !")
                                            }
                                        }
                                    }
                                } else {
                                    AppDownloadManager.startDownload(context, userId, doc) { success ->
                                        coroutineScope.launch {
                                            if (success) {
                                                snackbarHostState.showSnackbar("Document prêt pour la révision hors ligne !")
                                            } else {
                                                snackbarHostState.showSnackbar("Erreur lors du téléchargement. Vous pourrez reprendre ultérieurement.")
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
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
                                else -> Icons.Filled.FileDownload
                            },
                            contentDescription = null,
                            tint = if (isDownloadedEffective) BibliobfGreenPrimary else SlateBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isDownloadedEffective -> "Disponible hors connexion"
                                isActivelyDownloading -> "Mettre en pause le téléchargement"
                                isPaused -> "Reprendre le téléchargement (${doc.fileSizeFormatted})"
                                else -> "Sauvegarder hors ligne (${doc.fileSizeFormatted})"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // ASK EDUCATIONAL TUTOR
                    FilledTonalButton(
                        onClick = { onNavigateToAiAssistant(doc.id, "Peux-tu m'expliquer les points clés de ce cours ?") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("btn_ask_ai_for_doc"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(18.dp), tint = SlateBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Poser une question au tuteur sur ce sujet",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateBluePrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4 bis. INTERACTIVE RATING CARD (JUSQU'À 5 ÉTOILES)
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
                            .padding(16.dp),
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
                                    text = AppStrings.t("detail_rate_document"),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (doc.rating > 0f) BibliobfYellow.copy(alpha = 0.15f) else (if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0))
                            ) {
                                Text(
                                    text = if (doc.rating > 0f) String.format(java.util.Locale.US, "%.1f / 5", doc.rating) else "Aucun avis",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp,
                                    color = if (doc.rating > 0f) (if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)) else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = if (userRating != null) {
                                AppStrings.t("detail_your_rating").format(userRating)
                            } else {
                                AppStrings.t("detail_not_rated_yet")
                            },
                            fontSize = 12.5.sp,
                            color = if (userRating != null) BibliobfYellow else if (isDark) DarkTextSecondary else LightTextSecondary,
                            fontWeight = if (userRating != null) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center
                        )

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
                                        .size(44.dp)
                                        .testTag("btn_star_$star")
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                        contentDescription = "Noter $star sur 5",
                                        tint = if (isSelected) BibliobfYellow else if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // 5. DESCRIPTION CARD
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "À propos de ce document",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = doc.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            lineHeight = 21.sp
                        )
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
private fun StatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    sublabel: String,
    tint: Color,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) {
            modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(4.dp)
        } else {
            modifier.padding(4.dp)
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Text(sublabel, fontSize = 10.5.sp, color = if (ThemeState.isDarkMode) DarkTextSecondary else LightTextSecondary)
    }
}
