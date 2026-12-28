package com.example.ui.screens.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.screens.learn.DocumentDirectTransformSheet
import com.example.ui.screens.learn.DocumentGeneratorTarget
import com.example.ui.screens.learn.FlashcardStudySessionView
import com.example.ui.theme.*
import com.example.util.ExternalPdfLauncher
import com.example.util.HapticHelper
import com.example.util.PdfStorageManager
import com.example.util.RobustPdfRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.abs

private sealed interface PdfReaderUiState {
    data class Loading(val status: String, val progress: Float? = null) : PdfReaderUiState
    data class Ready(val file: File, val renderer: RobustPdfRenderer, val pageCount: Int) : PdfReaderUiState
    data class Error(val message: String, val file: File? = null) : PdfReaderUiState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    docId: String,
    initialPage: Int = 1,
    initialCorrectionIndex: Int? = null,
    repository: BibliobfRepository,
    authRepository: AuthRepository? = null,
    onNavigateBack: () -> Unit,
    onOpenAiAssistant: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isDark = ThemeState.isDarkMode

    val observedDocument by repository.getDocumentById(docId).collectAsStateWithLifecycle(initialValue = null)
    var resolvedDocument by remember(docId) { mutableStateOf<DocumentEntity?>(null) }
    var documentLookupFinished by remember(docId) { mutableStateOf(false) }

    LaunchedEffect(observedDocument) {
        if (observedDocument != null) {
            resolvedDocument = observedDocument
            documentLookupFinished = true
        }
    }

    // Hydratation complète si le document provient d'une synchro allégée ou manque encore en cache local
    LaunchedEffect(docId) {
        val hydrated = withContext(Dispatchers.IO) {
            repository.ensureDocumentHydrated(docId)
                ?: run {
                    try {
                        repository.syncFromCloud()
                    } catch (_: Exception) {}
                    repository.ensureDocumentHydrated(docId) ?: repository.getDocumentByIdDirect(docId)
                }
        }
        if (hydrated != null) {
            resolvedDocument = hydrated
        }
        documentLookupFinished = true
    }

    val document = resolvedDocument ?: observedDocument
    val currentUser by (authRepository?.getCurrentUserFlow() ?: kotlinx.coroutines.flow.flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"

    // Documents scannés (images) -> visionneuse d'images dédiée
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

    if (isScannedDoc && parsedImagePaths.isNotEmpty() && document != null) {
        ImageDocumentViewerScreen(
            document = document,
            imagePaths = parsedImagePaths,
            initialCorrectionIndex = initialCorrectionIndex,
            repository = repository,
            userId = userId,
            onNavigateBack = onNavigateBack,
            onOpenAiAssistant = onOpenAiAssistant
        )
        return
    }

    val corrections = remember(document?.correctionsJson) {
        CorrectionJsonHelper.parseCorrections(document?.correctionsJson)
    }
    var correctionMode by remember(docId) {
        mutableStateOf(
            if (initialCorrectionIndex != null) CorrectionDisplayMode.SWITCHED_CORRECTION
            else CorrectionDisplayMode.SUBJECT_ONLY
        )
    }
    var activeCorrectionIndex by remember(docId) {
        mutableIntStateOf((initialCorrectionIndex ?: 0).coerceAtLeast(0))
    }
    LaunchedEffect(corrections, initialCorrectionIndex) {
        if (corrections.isEmpty()) {
            correctionMode = CorrectionDisplayMode.SUBJECT_ONLY
            activeCorrectionIndex = 0
        } else {
            activeCorrectionIndex = activeCorrectionIndex.coerceIn(0, corrections.lastIndex)
        }
    }
    val activeCorrection = corrections.getOrNull(activeCorrectionIndex)

    // États du lecteur PDF interne
    var readerState by remember(docId) {
        mutableStateOf<PdfReaderUiState>(PdfReaderUiState.Loading("Préparation du document PDF..."))
    }
    var activeRenderer by remember { mutableStateOf<RobustPdfRenderer?>(null) }
    var localFile by remember { mutableStateOf<File?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    // Quiz / Flashcards direct generation
    var activeQuiz by remember { mutableStateOf<com.example.data.model.QuizEntity?>(null) }
    var activeQuestions by remember { mutableStateOf<List<com.example.data.model.QuizQuestionEntity>>(emptyList()) }
    var activeFlashcardDeck by remember { mutableStateOf<com.example.data.model.FlashcardDeckEntity?>(null) }
    var activeFlashcardItems by remember { mutableStateOf<List<com.example.data.model.FlashcardItemEntity>>(emptyList()) }
    var flashcardIndex by remember { mutableIntStateOf(0) }
    var isFlashcardRevealed by remember { mutableStateOf(false) }
    var showDirectTransformSheet by remember { mutableStateOf(false) }
    var directTransformTarget by remember { mutableStateOf(DocumentGeneratorTarget.QUIZ) }

    fun launchExternalChooser(file: File) {
        ExternalPdfLauncher.launchChooser(context, file, document?.title, document)
    }

    // Chargement et validation du fichier PDF + création du moteur RobustPdfRenderer
    LaunchedEffect(document?.id, documentLookupFinished, reloadNonce) {
        val doc = document
        if (doc == null) {
            if (documentLookupFinished) {
                readerState = PdfReaderUiState.Error("Document introuvable dans la bibliothèque.")
            } else {
                readerState = PdfReaderUiState.Loading("Recherche du document...")
            }
            return@LaunchedEffect
        }

        if (ExternalPdfLauncher.isScannedDocument(doc)) return@LaunchedEffect

        // Fermer proprement un éventuel moteur précédent
        activeRenderer?.close()
        activeRenderer = null
        readerState = PdfReaderUiState.Loading("Préparation du document PDF...")

        withContext(Dispatchers.IO) {
            try {
                var file = PdfStorageManager.getLocalFile(context, doc.id)
                var downloadResult: Result<File>? = null
                if (file == null || !file.exists() || !PdfStorageManager.isPdfValid(file)) {
                    withContext(Dispatchers.Main) {
                        readerState = PdfReaderUiState.Loading("Téléchargement du document...", 0.1f)
                    }
                    var lastUiUpdateMs = 0L
                    var lastUiProgress = -1f
                    val result = PdfStorageManager.downloadOrLoadPdf(context, doc) { progress ->
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastUiUpdateMs >= 150L || kotlin.math.abs(progress - lastUiProgress) >= 0.03f || progress >= 0.99f) {
                            lastUiUpdateMs = now
                            lastUiProgress = progress
                            coroutineScope.launch(Dispatchers.Main) {
                                val current = readerState
                                if (current is PdfReaderUiState.Loading) {
                                    readerState = current.copy(
                                        status = "Téléchargement du document...",
                                        progress = progress
                                    )
                                }
                            }
                        }
                    }
                    downloadResult = result
                    file = result.getOrNull()
                }

                if (file == null || !file.exists()) {
                    val failureEx = downloadResult?.exceptionOrNull()
                    if (failureEx is com.example.util.PdfPermanentlyUnavailableException) {
                        repository.reportAndAutoHideBrokenDocument(
                            doc = doc,
                            reason = "Fichier PDF supprimé ou introuvable",
                            httpCode = failureEx.httpCode,
                            userId = userId,
                            screen = "PdfReader"
                        )
                        withContext(Dispatchers.Main) {
                            readerState = PdfReaderUiState.Error(
                                "Ce document n'est plus disponible. Il a été signalé à l'équipe et masqué de votre bibliothèque."
                            )
                        }
                    } else {
                        com.example.util.AppErrorReporter.reportNonFatal(
                            context = context,
                            category = "DOCUMENT",
                            title = "Fichier PDF introuvable ou téléchargement échoué",
                            details = "pdfUrl=${doc.pdfUrl ?: "null"}",
                            docId = doc.id,
                            docTitle = doc.title,
                            screen = "PdfReader",
                            userId = userId.orEmpty(),
                            userGrade = doc.gradeLevel
                        )
                        withContext(Dispatchers.Main) {
                            readerState = PdfReaderUiState.Error("Le fichier PDF n'est pas disponible pour le moment.")
                        }
                    }
                    return@withContext
                }

                var renderer = RobustPdfRenderer(file)
                if (renderer.pageCount <= 0) {
                    // Fichier local corrompu malgré l'en-tête : purger et reconstruire proprement
                    renderer.close()
                    PdfStorageManager.deleteCachedPdf(context, doc.id)
                    withContext(Dispatchers.Main) {
                        readerState = PdfReaderUiState.Loading("Récupération du document...", 0.5f)
                    }
                    val retryResult = PdfStorageManager.downloadOrLoadPdf(context, doc)
                    val refreshedFile = retryResult.getOrNull()
                    if (refreshedFile != null && refreshedFile.exists()) {
                        file = refreshedFile
                        renderer = RobustPdfRenderer(refreshedFile)
                    }
                }

                if (renderer.pageCount > 0) {
                    withContext(Dispatchers.Main) {
                        localFile = file
                        activeRenderer = renderer
                        readerState = PdfReaderUiState.Ready(
                            file = file,
                            renderer = renderer,
                            pageCount = renderer.pageCount
                        )
                    }
                } else {
                    renderer.close()
                    repository.reportAndAutoHideBrokenDocument(
                        doc = doc,
                        reason = "PDF illisible (0 page rendue, taille=${file.length()} o)",
                        userId = userId,
                        screen = "PdfReader"
                    )
                    withContext(Dispatchers.Main) {
                        localFile = file
                        readerState = PdfReaderUiState.Error(
                            message = "Ce document est corrompu. Il a été signalé à l'équipe et masqué de votre bibliothèque.",
                            file = file
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.example.util.AppErrorReporter.reportNonFatal(
                    context = context,
                    category = "DOCUMENT",
                    title = "Erreur ouverture PDF : ${e.javaClass.simpleName}",
                    details = "${e.message}\npdfUrl=${doc.pdfUrl ?: "null"}",
                    docId = doc.id,
                    docTitle = doc.title,
                    screen = "PdfReader",
                    userId = userId.orEmpty(),
                    userGrade = doc.gradeLevel
                )
                withContext(Dispatchers.Main) {
                    readerState = PdfReaderUiState.Error(
                        message = "Impossible d'ouvrir ce document pour le moment. Vérifiez votre connexion et réessayez.",
                        file = localFile
                    )
                }
            }
        }
    }

    DisposableEffect(docId) {
        onDispose {
            activeRenderer?.close()
            activeRenderer = null
        }
    }

    // États de l'interface du lecteur (contrôles, zoom, navigation rapide)
    var showControls by remember { mutableStateOf(true) }
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = with(LocalDensity.current) {
        if (topBarHeightPx > 0) topBarHeightPx.toDp() else 88.dp
    }
    val bottomNavBarPaddingDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var targetScale by remember { mutableFloatStateOf(1f) }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = 500f),
        label = "pdf_zoom_scale"
    )
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    var showJumpDialog by remember { mutableStateOf(false) }

    val isCorrectionOverlayActive = correctionMode == CorrectionDisplayMode.OVERLAY_CORRECTION ||
        (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && initialCorrectionIndex == null)

    BackHandler(
        enabled = showJumpDialog || showDirectTransformSheet || activeQuiz != null || isCorrectionOverlayActive
    ) {
        when {
            showJumpDialog -> showJumpDialog = false
            showDirectTransformSheet -> showDirectTransformSheet = false
            activeQuiz != null -> activeQuiz = null
            isCorrectionOverlayActive -> correctionMode = CorrectionDisplayMode.SUBJECT_ONLY
        }
    }

    val readyState = readerState as? PdfReaderUiState.Ready
    val totalPages = readyState?.pageCount ?: 0

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (initialPage - 1).coerceAtLeast(0)
    )

    // Assurer le saut vers initialPage lorsque le moteur est prêt
    LaunchedEffect(readyState) {
        if (readyState != null && initialPage > 1) {
            val targetIdx = (initialPage - 1).coerceIn(0, readyState.pageCount - 1)
            listState.scrollToItem(targetIdx)
        }
    }

    // Calcul précis de la page courante (la plus proche du centre de l'écran)
    val currentPageIndex by remember(totalPages) {
        derivedStateOf {
            if (totalPages <= 0) 0
            else {
                val visible = listState.layoutInfo.visibleItemsInfo.filter { it.index in 0 until totalPages }
                if (visible.isEmpty()) {
                    listState.firstVisibleItemIndex.coerceIn(0, totalPages - 1)
                } else {
                    val viewportCenter = (listState.layoutInfo.viewportStartOffset + listState.layoutInfo.viewportEndOffset) / 2
                    visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }?.index
                        ?.coerceIn(0, totalPages - 1)
                        ?: 0
                }
            }
        }
    }

    // Enregistrement automatique de la progression de lecture
    LaunchedEffect(document?.id, totalPages, userId) {
        val doc = document ?: return@LaunchedEffect
        if (totalPages <= 0) return@LaunchedEffect
        repository.recordReadingSession(
            userId = userId,
            docId = doc.id,
            pageNumber = (currentPageIndex + 1).coerceIn(1, totalPages),
            totalPages = totalPages,
            durationSeconds = 5
        )
        while (true) {
            delay(15_000L)
            repository.recordReadingSession(
                userId = userId,
                docId = doc.id,
                pageNumber = (currentPageIndex + 1).coerceIn(1, totalPages),
                totalPages = totalPages,
                durationSeconds = 15
            )
        }
    }

    val readerBgColor = if (isDark) Color(0xFF0B1120) else Color(0xFFE2E8F0)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBgColor)
            .testTag("screen_pdf_reader")
    ) {
        // -----------------------------------------------------------------
        // 1. CONTENU PRINCIPAL (Chargement / Pages PDF / Erreur)
        // -----------------------------------------------------------------
        when (val state = readerState) {
            is PdfReaderUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = if (isDark) ElectricBlueGlow else SlateBluePrimary,
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = state.status,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    state.progress?.let { p ->
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { p.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .width(220.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = SlateBluePrimary
                        )
                    }
                }
            }

            is PdfReaderUiState.Error -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = BibliobfRed.copy(alpha = 0.12f),
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = BibliobfRed,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = com.example.util.PdfStorageManager.formatDisplayTitle(document?.title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { reloadNonce++ },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Réessayer")
                        }
                        state.file?.let { file ->
                            OutlinedButton(
                                onClick = { launchExternalChooser(file) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Externe")
                            }
                        }
                    }
                }
            }

            is PdfReaderUiState.Ready -> {
                val renderer = state.renderer
                val pageCount = state.pageCount

                // Cache réactif léger pour les pages dans et autour du viewport
                val renderedBitmaps = remember(renderer) { mutableStateMapOf<Int, Bitmap>() }
                val dynamicRatios = remember(renderer) { mutableStateMapOf<Int, Float>() }

                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize()
                ) {
                    val density = LocalDensity.current
                    val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                    val targetRenderWidthPx = with(density) { maxWidth.roundToPx() }.coerceIn(540, 1120)

                    // Coordinateur unique de rendu prioritaire sur la fenêtre visible (annule les pages survolées au scroll rapide)
                    LaunchedEffect(renderer, pageCount, targetRenderWidthPx) {
                        snapshotFlow {
                            listState.layoutInfo.visibleItemsInfo
                                .map { it.index }
                                .filter { it in 0 until pageCount }
                        }
                            .distinctUntilChanged()
                            .collectLatest { visibleIndices ->
                                if (visibleIndices.isEmpty()) return@collectLatest

                                // Laisser le fling rapide se stabiliser brièvement avant d'engager le rendu natif
                                if (listState.isScrollInProgress) {
                                    delay(35L)
                                }

                                val minVisible = visibleIndices.minOrNull() ?: 0
                                val maxVisible = visibleIndices.maxOrNull() ?: 0

                                // Garder la map d'état légère (les bitmaps récents restent dans le LruCache du moteur)
                                val keepStart = (minVisible - 8).coerceAtLeast(0)
                                val keepEnd = (maxVisible + 8).coerceAtMost(pageCount - 1)
                                renderedBitmaps.keys.toList().forEach { key ->
                                    if (key !in keepStart..keepEnd) {
                                        renderedBitmaps.remove(key)
                                    }
                                }

                                // Ordre de priorité : pages visibles d'abord, puis ±2 pages adjacentes
                                val preloadBefore = (minVisible - 1 downTo (minVisible - 2).coerceAtLeast(0)).toList()
                                val preloadAfter = ((maxVisible + 1)..(maxVisible + 2).coerceAtMost(pageCount - 1)).toList()
                                val renderQueue = (visibleIndices + preloadAfter + preloadBefore).distinct()

                                for (pageIdx in renderQueue) {
                                    ensureActive()
                                    val cached = renderer.getCachedBitmap(pageIdx)
                                    if (cached != null && !cached.isRecycled) {
                                        renderedBitmaps[pageIdx] = cached
                                        dynamicRatios[pageIdx] = renderer.getPageAspectRatio(pageIdx)
                                        continue
                                    }

                                    val bm = renderer.renderPage(pageIdx, targetRenderWidthPx)
                                    ensureActive()
                                    if (bm != null && !bm.isRecycled) {
                                        renderedBitmaps[pageIdx] = bm
                                        dynamicRatios[pageIdx] = renderer.getPageAspectRatio(pageIdx)
                                    }
                                }
                            }
                    }

                    // Détecteur de gestes sans conflit avec le défilement vertical natif de LazyColumn
                    val gestureModifier = Modifier
                        .fillMaxSize()
                        .pointerInput(containerWidthPx, containerHeightPx) {
                            detectTapGestures(
                                onTap = { showControls = !showControls },
                                onDoubleTap = { tapOffset ->
                                    if (targetScale > 1.15f) {
                                        targetScale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        val nextScale = 2.0f
                                        targetScale = nextScale
                                        val maxPanX = (containerWidthPx * (nextScale - 1f)) / 2f
                                        offsetX = ((containerWidthPx / 2f - tapOffset.x) * 0.85f)
                                            .coerceIn(-maxPanX, maxPanX)
                                        offsetY = 0f
                                    }
                                }
                            )
                        }
                        .pointerInput(containerWidthPx, containerHeightPx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val newScale = (targetScale * zoomChange).coerceIn(1f, 3.5f)
                                        targetScale = newScale
                                        if (newScale > 1.02f) {
                                            val maxX = (containerWidthPx * (newScale - 1f)) / 2f
                                            val maxY = (containerHeightPx * (newScale - 1f)) / 2f
                                            offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                            offsetY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                        event.changes.forEach { it.consume() }
                                    } else if (pressedCount == 1 && targetScale > 1.05f) {
                                        val panChange = event.calculatePan()
                                        // Pan horizontal fluide quand zoomé tout en laissant LazyColumn défiler verticalement
                                        if (abs(panChange.x) > abs(panChange.y) * 1.15f) {
                                            val maxX = (containerWidthPx * (targetScale - 1f)) / 2f
                                            offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }

                    Box(modifier = gestureModifier) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                },
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = topBarHeightDp + 12.dp,
                                bottom = 104.dp + bottomNavBarPaddingDp
                            ),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            items(
                                count = pageCount,
                                key = { pageIndex -> pageIndex }
                            ) { pageIndex ->
                                val aspectRatio = dynamicRatios[pageIndex]
                                    ?: renderer.getPageAspectRatio(pageIndex)
                                val bitmap = renderedBitmaps[pageIndex]
                                    ?: renderer.getCachedBitmap(pageIndex)

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 760.dp)
                                        .aspectRatio(aspectRatio),
                                    shape = RoundedCornerShape(10.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        if (bitmap != null && !bitmap.isRecycled) {
                                            Image(
                                                bitmap = bitmap.asImageBitmap(),
                                                contentDescription = "Page ${pageIndex + 1} sur $pageCount",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Fit
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .padding(16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(26.dp),
                                                    strokeWidth = 2.5.dp,
                                                    color = SlateBluePrimary
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Text(
                                                    text = "Page ${pageIndex + 1}",
                                                    fontSize = 12.sp,
                                                    color = Color(0xFF64748B)
                                                )
                                            }
                                        }

                                        // Discret badge de numéro de page en bas à droite de chaque feuille
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0x990F172A),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = "${pageIndex + 1} / $pageCount",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Carte de fin de document (Quiz + Assistant IA)
                            item(key = "end_of_document_card") {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 760.dp)
                                        .padding(vertical = 8.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Fin du document",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Transformez ce document en Quiz ou en Flashcards, ou demandez des explications à l'assistant.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        @OptIn(ExperimentalLayoutApi::class)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (document != null) {
                                                Button(
                                                    onClick = {
                                                        directTransformTarget = DocumentGeneratorTarget.QUIZ
                                                        showDirectTransformSheet = true
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("btn_end_reading_quiz")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Psychology,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Quiz")
                                                }
                                                FilledTonalButton(
                                                    onClick = {
                                                        directTransformTarget = DocumentGeneratorTarget.FLASHCARDS
                                                        showDirectTransformSheet = true
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("btn_end_reading_flashcards")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Layers,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Flashcards")
                                                }
                                            }
                                            document?.let { doc ->
                                                OutlinedButton(
                                                    onClick = {
                                                        onOpenAiAssistant(
                                                            doc.id,
                                                            "Résume-moi les points clés de « ${com.example.util.PdfStorageManager.formatDisplayTitle(doc)} »."
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.AutoAwesome,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Assistant")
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

        // -----------------------------------------------------------------
        // 1b. CORRIGÉ EN PLEIN ÉCRAN (MODE BASCULER — PRÉSERVE LA POSITION DU SUJET)
        // -----------------------------------------------------------------
        if (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && activeCorrection != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF020617))
                    .padding(top = topBarHeightDp)
            ) {
                CorrectionContentViewer(correction = activeCorrection)
            }
        }

        // -----------------------------------------------------------------
        // 2. BARRE SUPÉRIEURE FLOTTANTE (Retour, Titre, Corrigé In-One, Assistant IA, Quiz, Externe)
        // -----------------------------------------------------------------
        AnimatedVisibility(
            visible = showControls || readerState !is PdfReaderUiState.Ready || correctionMode != CorrectionDisplayMode.SUBJECT_ONLY,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color(0xEB0F172A),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { topBarHeightPx = it.height }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            com.example.util.HapticHelper.performClick(context)
                            onNavigateBack()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_pdf_reader_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = Color.White
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                        val subtitle = if (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && activeCorrection != null) {
                            "Corrigé • ${activeCorrection.title}"
                        } else {
                            buildString {
                                if (totalPages > 0) {
                                    append("Page ${currentPageIndex + 1} / $totalPages")
                                }
                                val meta = listOfNotNull(
                                    document?.gradeLevel?.takeIf { it.isNotBlank() }?.let { com.example.util.GradeMatcher.formatCompactGradeBadge(it) },
                                    document?.subject?.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(meta)
                                }
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }

                    // Petit bouton tout-en-un pour le(s) corrigé(s)
                    if (corrections.isNotEmpty()) {
                        ReaderCorrectionAllInOneButton(
                            corrections = corrections,
                            activeMode = correctionMode,
                            activeCorrectionIndex = activeCorrectionIndex,
                            onSetMode = { mode ->
                                correctionMode = mode
                                showControls = true
                            },
                            onSelectCorrection = { idx ->
                                activeCorrectionIndex = idx.coerceIn(0, corrections.lastIndex)
                            },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }

                    // Bouton Assistant
                    document?.let { doc ->
                        IconButton(
                            onClick = {
                                val pageNum = if (totalPages > 0) currentPageIndex + 1 else 1
                                onOpenAiAssistant(
                                    doc.id,
                                    "Aide-moi à comprendre « ${com.example.util.PdfStorageManager.formatDisplayTitle(doc)} » (page $pageNum)."
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("btn_reader_ai")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Demander à l'Assistant",
                                tint = Color(0xFF38BDF8)
                            )
                        }
                    }

                    // Bouton Transformer en Quiz / Flashcards (disponible pour tout document)
                    if (document != null) {
                        IconButton(
                            onClick = {
                                directTransformTarget = DocumentGeneratorTarget.QUIZ
                                showDirectTransformSheet = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("btn_reader_quiz")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = "Transformer en Quiz ou Flashcards",
                                tint = Color.White
                            )
                        }
                    }

                    // Bouton Ouvrir en externe
                    localFile?.let { file ->
                        IconButton(
                            onClick = { launchExternalChooser(file) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("btn_open_external_pdf")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Ouvrir avec une application externe",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // -----------------------------------------------------------------
        // 3. PILULE DE CONTRÔLE FLOTTANTE EN BAS (Page X/N, Saut de page, Zoom)
        // -----------------------------------------------------------------
        AnimatedVisibility(
            visible = showControls && readyState != null && totalPages > 0 && correctionMode == CorrectionDisplayMode.SUBJECT_ONLY,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xEB0F172A),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Indicateur & Saut rapide de page
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showJumpDialog = true }
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("btn_jump_to_page"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FindInPage,
                            contentDescription = "Aller à une page",
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Page ${currentPageIndex + 1} / $totalPages",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    VerticalDivider(
                        modifier = Modifier.height(22.dp),
                        color = Color.White.copy(alpha = 0.18f)
                    )

                    // Zoom -
                    IconButton(
                        onClick = {
                            val next = (targetScale - 0.35f).coerceAtLeast(1f)
                            targetScale = next
                            if (next <= 1.02f) {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        },
                        enabled = targetScale > 1.05f,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_zoom_out")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomOut,
                            contentDescription = "Dézoomer",
                            tint = if (targetScale > 1.05f) Color.White else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Pourcentage de zoom (clic pour réinitialiser à 100%)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                targetScale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            }
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                            .testTag("btn_zoom_reset"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${(scale * 100).toInt()}%",
                            color = if (scale > 1.05f) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.85f),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    // Zoom +
                    IconButton(
                        onClick = {
                            targetScale = (targetScale + 0.35f).coerceAtMost(3.5f)
                        },
                        enabled = targetScale < 3.45f,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_zoom_in")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomIn,
                            contentDescription = "Zoomer",
                            tint = if (targetScale < 3.45f) Color.White else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // -----------------------------------------------------------------
        // 3b. PANNEAU SUPERPOSÉ DU CORRIGÉ (PAR-DESSUS LE SUJET)
        // -----------------------------------------------------------------
        if (correctionMode == CorrectionDisplayMode.OVERLAY_CORRECTION && corrections.isNotEmpty()) {
            ReaderCorrectionOverlayPanel(
                corrections = corrections,
                activeIndex = activeCorrectionIndex,
                onSelectCorrection = { idx ->
                    activeCorrectionIndex = idx.coerceIn(0, corrections.lastIndex)
                },
                onSwitchFullScreen = {
                    correctionMode = CorrectionDisplayMode.SWITCHED_CORRECTION
                },
                onClose = {
                    correctionMode = CorrectionDisplayMode.SUBJECT_ONLY
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }

        // -----------------------------------------------------------------
        // 4. SNACKBAR HOST
        // -----------------------------------------------------------------
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 78.dp)
        )

        // -----------------------------------------------------------------
        // 5. DIALOGUE SAUT DE PAGE RAPIDE
        // -----------------------------------------------------------------
        if (showJumpDialog && totalPages > 0) {
            var sliderPage by remember(currentPageIndex, totalPages) {
                mutableFloatStateOf((currentPageIndex + 1).toFloat())
            }
            var pageInputText by remember(currentPageIndex) {
                mutableStateOf((currentPageIndex + 1).toString())
            }

            AlertDialog(
                onDismissRequest = { showJumpDialog = false },
                title = {
                    Text(
                        text = "Aller à la page",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Page sélectionnée : ${sliderPage.toInt()} sur $totalPages",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SlateBluePrimary
                        )
                        if (totalPages > 1) {
                            Slider(
                                value = sliderPage,
                                onValueChange = { value ->
                                    val clamped = value.toInt().coerceIn(1, totalPages)
                                    sliderPage = clamped.toFloat()
                                    pageInputText = clamped.toString()
                                },
                                valueRange = 1f..totalPages.toFloat(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = pageInputText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }
                                pageInputText = digits
                                digits.toIntOrNull()?.let { parsed ->
                                    sliderPage = parsed.coerceIn(1, totalPages).toFloat()
                                }
                            },
                            label = { Text("Numéro de page (1 - $totalPages)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val targetPage = (pageInputText.toIntOrNull() ?: sliderPage.toInt())
                                .coerceIn(1, totalPages)
                            showJumpDialog = false
                            targetScale = 1f
                            offsetX = 0f
                            offsetY = 0f
                            coroutineScope.launch {
                                listState.animateScrollToItem(targetPage - 1)
                            }
                        },
                        modifier = Modifier.testTag("btn_confirm_jump_page")
                    ) {
                        Text("Aller")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showJumpDialog = false }) {
                        Text("Annuler")
                    }
                }
            )
        }

        // -----------------------------------------------------------------
        // 6. QUIZ INTERACTIF
        // -----------------------------------------------------------------
        val currentQuiz = activeQuiz
        if (currentQuiz != null && activeQuestions.isNotEmpty()) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { activeQuiz = null },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .wrapContentHeight(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    com.example.ui.components.InteractiveQuizView(
                        quiz = currentQuiz,
                        questions = activeQuestions,
                        onQuizCompleted = { score, total ->
                            coroutineScope.launch {
                                repository.recordQuizAttempt(userId, currentQuiz.id, score, total)
                            }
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
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    FlashcardStudySessionView(
                        deck = currentFlashcardDeck,
                        cards = activeFlashcardItems,
                        currentIndex = flashcardIndex.coerceIn(0, activeFlashcardItems.lastIndex),
                        isAnswerRevealed = isFlashcardRevealed,
                        onToggleAnswer = {
                            HapticHelper.performClick(context)
                            isFlashcardRevealed = !isFlashcardRevealed
                        },
                        onPrevCard = {
                            if (flashcardIndex > 0) {
                                HapticHelper.performClick(context)
                                flashcardIndex--
                                isFlashcardRevealed = false
                            }
                        },
                        onNextCard = {
                            if (flashcardIndex + 1 < activeFlashcardItems.size) {
                                HapticHelper.performClick(context)
                                flashcardIndex++
                                isFlashcardRevealed = false
                            }
                        },
                        onMarkMastery = { isMastered ->
                            HapticHelper.performClick(context)
                            val card = activeFlashcardItems.getOrNull(flashcardIndex)
                            if (card != null) {
                                coroutineScope.launch {
                                    repository.updateFlashcardMastery(userId, currentFlashcardDeck.id, card.id, isMastered)
                                }
                            }
                            if (flashcardIndex + 1 < activeFlashcardItems.size) {
                                flashcardIndex++
                                isFlashcardRevealed = false
                            }
                        },
                        onBackToCatalog = { activeFlashcardDeck = null },
                        backButtonLabel = "Fermer"
                    )
                }
            }
        }

        // -----------------------------------------------------------------
        // 7. FEUILLE DE TRANSFORMATION DIRECTE (QUIZ / FLASHCARDS)
        // -----------------------------------------------------------------
        if (showDirectTransformSheet && document != null) {
            DocumentDirectTransformSheet(
                doc = document,
                initialTarget = directTransformTarget,
                preferredStartPage = currentPageIndex,
                repository = repository,
                onDismiss = { showDirectTransformSheet = false },
                onQuizCreatedWithQuestions = { quiz, questions ->
                    showDirectTransformSheet = false
                    if (questions.isNotEmpty()) {
                        activeQuiz = quiz
                        activeQuestions = questions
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
                            snackbarHostState.showSnackbar("Flashcards enregistrées dans Révisions (${deck.cardCount} cartes) !")
                        }
                    }
                }
            )
        }
    }
}
