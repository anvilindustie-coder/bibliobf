package com.example.ui.screens.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DocumentEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.theme.SlateBluePrimary
import com.example.util.PdfStorageManager
import com.example.util.SafePdfRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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

    // Check if this is a scanned image document
    val isScannedImageDoc = remember(document) {
        val doc = document
        if (doc == null) false
        else {
            val raw = doc.pdfSamplePagesJson.trim()
            doc.docType == "Document Scanné" || (raw.startsWith("[") && (raw.contains(".jpg") || raw.contains(".jpeg") || raw.contains("/scanned_documents/")))
        }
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
        } else emptyList()
    }

    // If it's a scanned document with multi-page images, display ImageDocumentViewerScreen
    if (isScannedImageDoc && parsedImagePaths.isNotEmpty() && document != null) {
        ImageDocumentViewerScreen(
            document = document!!,
            imagePaths = parsedImagePaths,
            onNavigateBack = onNavigateBack,
            onOpenAiAssistant = onOpenAiAssistant
        )
        return
    }

    // Real in-app PDF document reader state
    var localPdfFile by remember { mutableStateOf<File?>(null) }
    var safeRenderer by remember { mutableStateOf<SafePdfRenderer?>(null) }
    var isLoadingPdf by remember { mutableStateOf(true) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var loadingError by remember { mutableStateOf<String?>(null) }

    // Load or generate PDF file for reading
    LaunchedEffect(document) {
        val doc = document ?: return@LaunchedEffect
        isLoadingPdf = true
        loadingError = null

        withContext(Dispatchers.IO) {
            try {
                // Check if already in cache
                val existing = PdfStorageManager.getLocalFile(context, doc.id)
                if (existing != null && existing.exists() && existing.length() > 50) {
                    localPdfFile = existing
                    safeRenderer = SafePdfRenderer.open(existing)
                    isLoadingPdf = false
                    return@withContext
                }

                // Download or build PDF
                val result = PdfStorageManager.downloadOrGeneratePdf(
                    context = context,
                    doc = doc,
                    onProgress = { p -> downloadProgress = p }
                )
                if (result.isSuccess) {
                    val file = result.getOrNull()
                    if (file != null && file.exists()) {
                        localPdfFile = file
                        safeRenderer = SafePdfRenderer.open(file)
                    } else {
                        loadingError = "Impossible d'ouvrir le fichier PDF."
                    }
                } else {
                    loadingError = result.exceptionOrNull()?.message ?: "Erreur lors du chargement du document."
                }
            } catch (e: Exception) {
                loadingError = e.message ?: "Erreur inattendue."
            } finally {
                isLoadingPdf = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            safeRenderer?.close()
        }
    }

    val pageCount = remember(safeRenderer) {
        safeRenderer?.pageCount?.coerceAtLeast(1) ?: (document?.pageCount?.coerceAtLeast(1) ?: 1)
    }

    val initialIdx = (initialPage - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = initialIdx, pageCount = { pageCount })

    // Prefetch adjacent pages when current page changes
    LaunchedEffect(pagerState.currentPage, safeRenderer) {
        safeRenderer?.prefetchAdjacentPages(pagerState.currentPage)
    }

    fun openExternalViewer(file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Lire avec..."))
        } catch (_: Exception) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Aucune application externe de lecture PDF trouvée.")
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
                            text = "Page ${pagerState.currentPage + 1} / $pageCount • ${document?.subject ?: ""}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_pdf_reader_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    // Action ouvrir dans un lecteur externe si souhaité
                    localPdfFile?.let { file ->
                        IconButton(
                            onClick = { openExternalViewer(file) },
                            modifier = Modifier.testTag("btn_open_external_pdf")
                        ) {
                            Icon(
                                Icons.Outlined.OpenInNew,
                                contentDescription = "Ouvrir avec une autre application",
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
        },
        bottomBar = {
            if (!isLoadingPdf && safeRenderer != null) {
                Surface(
                    color = Color(0xFF0F172A),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (pagerState.currentPage > 0) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                    }
                                }
                            },
                            enabled = pagerState.currentPage > 0
                        ) {
                            Icon(
                                Icons.Filled.ChevronLeft,
                                contentDescription = "Page précédente",
                                tint = if (pagerState.currentPage > 0) Color.White else Color.Gray,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "Page ${pagerState.currentPage + 1} sur $pageCount",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (pagerState.currentPage < pageCount - 1) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                    }
                                }
                            },
                            enabled = pagerState.currentPage < pageCount - 1
                        ) {
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = "Page suivante",
                                tint = if (pagerState.currentPage < pageCount - 1) Color.White else Color.Gray,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(Color(0xFF020617))
        ) {
            when {
                isLoadingPdf -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Chargement du document...",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (downloadProgress > 0.05f && downloadProgress < 0.95f) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.width(180.dp),
                                color = SlateBluePrimary,
                            )
                        }
                    }
                }

                loadingError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = loadingError ?: "Impossible d'afficher ce document",
                            color = Color.White,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onNavigateBack,
                            colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                        ) {
                            Text("Retourner au détail")
                        }
                    }
                }

                safeRenderer != null -> {
                    val renderer = safeRenderer!!
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIdx ->
                        PdfPageRendererView(
                            pageIndex = pageIdx,
                            safeRenderer = renderer
                        )
                    }

                    // Floating Action Button to solve with AI
                    document?.let { doc ->
                        ExtendedFloatingActionButton(
                            onClick = {
                                val prompt = "Peux-tu m'aider à comprendre et résoudre cette épreuve de ${doc.subject} (${doc.gradeLevel}) ?"
                                onOpenAiAssistant(doc.id, prompt)
                            },
                            containerColor = SlateBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 16.dp)
                                .testTag("btn_pdf_reader_ai_help")
                        ) {
                            Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Résoudre avec l'IA", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Single PDF Page component that supports rendering through SafePdfRenderer with
 * pinch-to-zoom, double-tap zoom, and smooth horizontal swipe navigation.
 */
@Composable
fun PdfPageRendererView(
    pageIndex: Int,
    safeRenderer: SafePdfRenderer
) {
    var bitmap by remember { mutableStateOf(safeRenderer.getCachedPage(pageIndex)) }
    var isLoadingPage by remember { mutableStateOf(bitmap == null) }

    LaunchedEffect(pageIndex, safeRenderer) {
        val cached = safeRenderer.getCachedPage(pageIndex)
        if (cached != null) {
            bitmap = cached
            isLoadingPage = false
        } else {
            isLoadingPage = true
            val rendered = safeRenderer.renderPage(pageIndex, targetDensityWidth = 800)
            bitmap = rendered
            isLoadingPage = false
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.2f
                        }
                    }
                )
            }
            .pointerInput(scale) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.size

                        if (pointerCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            scale = (scale * zoomChange).coerceIn(1f, 4.5f)

                            if (scale > 1.05f) {
                                val maxOffsetX = (size.width * (scale - 1f)) / 2f
                                val maxOffsetY = (size.height * (scale - 1f)) / 2f
                                offsetX = (offsetX + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                                offsetY = (offsetY + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pointerCount == 1 && scale > 1.05f) {
                            val panChange = event.calculatePan()
                            val maxOffsetX = (size.width * (scale - 1f)) / 2f
                            val maxOffsetY = (size.height * (scale - 1f)) / 2f
                            offsetX = (offsetX + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                            offsetY = (offsetY + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1} du document",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )
        } else if (isLoadingPage) {
            CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(32.dp))
        }

        if (scale > 1.05f) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                onClick = {
                    scale = 1f
                    offsetX = 0f
                    offsetY = 0f
                }
            ) {
                Icon(
                    Icons.Filled.ZoomOutMap,
                    contentDescription = "Réinitialiser le zoom",
                    tint = Color.White,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}
