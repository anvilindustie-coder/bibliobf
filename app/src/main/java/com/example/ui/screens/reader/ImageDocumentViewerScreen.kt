package com.example.ui.screens.reader

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentEntity
import com.example.data.model.FlashcardDeckEntity
import com.example.data.model.FlashcardItemEntity
import com.example.data.model.QuizEntity
import com.example.data.model.QuizQuestionEntity
import com.example.ui.screens.learn.DocumentDirectTransformSheet
import com.example.ui.screens.learn.DocumentGeneratorTarget
import com.example.ui.screens.learn.FlashcardStudySessionView
import com.example.ui.theme.SlateBluePrimary
import com.example.util.HapticHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val GoldStarColor = Color(0xFFF59E0B)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ImageDocumentViewerScreen(
    document: DocumentEntity,
    imagePaths: List<String>,
    initialCorrectionIndex: Int? = null,
    repository: com.example.data.repository.BibliobfRepository? = null,
    userId: String = "student_mohamed_1",
    onNavigateBack: () -> Unit,
    onOpenAiAssistant: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val safePaths = remember(imagePaths, document.coverUrl) {
        if (imagePaths.isNotEmpty()) imagePaths else listOfNotNull(document.coverUrl)
    }

    val pageCount = safePaths.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    // Auto-record reading session & time for badges and student stats
    LaunchedEffect(document, userId) {
        if (repository != null) {
            repository.recordReadingSession(userId, document.id, 1, pageCount, durationSeconds = 15)
            while (true) {
                kotlinx.coroutines.delay(20000L)
                repository.recordReadingSession(userId, document.id, pagerState.currentPage + 1, pageCount, durationSeconds = 20)
            }
        }
    }

    var isSavingToGallery by remember { mutableStateOf(false) }
    var showOcrSheet by remember { mutableStateOf(false) }
    var showDocInfoSheet by remember { mutableStateOf(false) }
    var showDirectTransformSheet by remember { mutableStateOf(false) }
    var directTransformTarget by remember { mutableStateOf(DocumentGeneratorTarget.QUIZ) }
    var activeQuiz by remember { mutableStateOf<QuizEntity?>(null) }
    var activeQuestions by remember { mutableStateOf<List<QuizQuestionEntity>>(emptyList()) }
    var activeFlashcardDeck by remember { mutableStateOf<FlashcardDeckEntity?>(null) }
    var activeFlashcardItems by remember { mutableStateOf<List<FlashcardItemEntity>>(emptyList()) }
    var flashcardIndex by remember { mutableIntStateOf(0) }
    var isFlashcardRevealed by remember { mutableStateOf(false) }
    var userRating by remember { mutableFloatStateOf(document.rating.coerceAtLeast(4.5f)) }

    val corrections = remember(document.correctionsJson) {
        CorrectionJsonHelper.parseCorrections(document.correctionsJson)
    }
    var correctionMode by remember(document.id) {
        mutableStateOf(
            if (initialCorrectionIndex != null) CorrectionDisplayMode.SWITCHED_CORRECTION
            else CorrectionDisplayMode.SUBJECT_ONLY
        )
    }
    var activeCorrectionIndex by remember(document.id) {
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

    BackHandler(
        enabled = correctionMode == CorrectionDisplayMode.OVERLAY_CORRECTION ||
            (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && initialCorrectionIndex == null)
    ) {
        correctionMode = CorrectionDisplayMode.SUBJECT_ONLY
    }

    val ocrText = remember(document) {
        val directOcr = document.pdfSamplePagesJson.trim()
        if (directOcr.isNotBlank() && !directOcr.startsWith("[")) directOcr else {
            val kw = document.contentKeywords.trim()
            val prefix = "${document.title} ${document.subject} ${document.gradeLevel}"
            kw.removePrefix(prefix).trim().ifBlank { document.description }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = com.example.util.PdfStorageManager.formatDisplayTitle(document),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = if (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && activeCorrection != null) {
                                "Corrigé • ${activeCorrection.title}"
                            } else {
                                "Page ${pagerState.currentPage + 1} / $pageCount • ${document.subject}"
                            },
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("btn_close_image_viewer")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    if (corrections.isNotEmpty()) {
                        ReaderCorrectionAllInOneButton(
                            corrections = corrections,
                            activeMode = correctionMode,
                            activeCorrectionIndex = activeCorrectionIndex,
                            onSetMode = { mode -> correctionMode = mode },
                            onSelectCorrection = { idx ->
                                activeCorrectionIndex = idx.coerceIn(0, corrections.lastIndex)
                            },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    if (repository != null) {
                        IconButton(
                            onClick = {
                                directTransformTarget = DocumentGeneratorTarget.QUIZ
                                showDirectTransformSheet = true
                            },
                            modifier = Modifier.testTag("btn_image_viewer_transform")
                        ) {
                            Icon(
                                Icons.Filled.Psychology,
                                contentDescription = "Transformer en Quiz ou Flashcards",
                                tint = Color.White
                            )
                        }
                    }

                    // Bouton Notes & Description
                    IconButton(
                        onClick = { showDocInfoSheet = true },
                        modifier = Modifier.testTag("btn_view_doc_info")
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "Notes et description",
                            tint = Color.White
                        )
                    }

                    // Bouton Texte du document (si disponible)
                    if (ocrText.isNotBlank()) {
                        IconButton(
                            onClick = { showOcrSheet = true },
                            modifier = Modifier.testTag("btn_view_ocr_text")
                        ) {
                            Icon(
                                Icons.Outlined.Description,
                                contentDescription = "Afficher le texte du document",
                                tint = Color(0xFF38BDF8)
                            )
                        }
                    }

                    // Bouton Enregistrer dans la galerie
                    IconButton(
                        onClick = {
                            if (!isSavingToGallery && safePaths.isNotEmpty()) {
                                val targetPage = pagerState.currentPage
                                val currentPath = safePaths.getOrNull(targetPage)
                                if (currentPath != null) {
                                    isSavingToGallery = true
                                    coroutineScope.launch {
                                        val success = saveImageToPhoneGallery(
                                            context = context,
                                            imagePath = currentPath,
                                            title = "${document.title}_page_${targetPage + 1}"
                                        )
                                        isSavingToGallery = false
                                        val msg = if (success) {
                                            "Page ${targetPage + 1} enregistrée dans vos photos !"
                                        } else {
                                            "Erreur lors de l'enregistrement dans la galerie."
                                        }
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("btn_download_image_to_gallery")
                    ) {
                        if (isSavingToGallery) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "Télécharger dans les photos",
                                tint = Color.White
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0F172A),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        bottomBar = {
            if (correctionMode == CorrectionDisplayMode.SUBJECT_ONLY) {
            Surface(
                color = Color(0xFF0F172A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Previous Button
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
                            contentDescription = "Précédent",
                            tint = if (pagerState.currentPage > 0) Color.White else Color.Gray,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Indicator badge with quick info access
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.15f),
                        modifier = Modifier.clickable { showDocInfoSheet = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Page ${pagerState.currentPage + 1} / $pageCount",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                tint = GoldStarColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f", userRating),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Next Button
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
                            contentDescription = "Suivant",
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
            // Horizontal Pager with smooth left/right page scrolling
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { pageIdx ->
                val imagePath = safePaths.getOrNull(pageIdx)
                ZoomablePageImage(
                    imagePath = imagePath,
                    docId = document.id,
                    docTitle = document.title,
                    userGrade = document.gradeLevel
                )
            }

            if (correctionMode == CorrectionDisplayMode.SUBJECT_ONLY) {
                // Quick Floating Action for AI Tutor
                FloatingActionButton(
                    onClick = {
                        val prompt = "Peux-tu m'aider à comprendre et résoudre cette épreuve de ${document.subject} (${document.gradeLevel}) étape par étape ?"
                        onOpenAiAssistant(document.id, prompt)
                    },
                    containerColor = SlateBluePrimary,
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp)
                ) {
                    Icon(Icons.Filled.Psychology, contentDescription = "Tuteur", modifier = Modifier.size(24.dp))
                }
            }

            if (correctionMode == CorrectionDisplayMode.SWITCHED_CORRECTION && activeCorrection != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF020617))
                ) {
                    CorrectionContentViewer(correction = activeCorrection)
                }
            }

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
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }

    // BottomSheet : Notes & Description du document
    if (showDocInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDocInfoSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Notes & Description",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = { showDocInfoSheet = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Titre et métadonnées
                Text(
                    text = document.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${document.gradeLevel} • ${document.subject} • Année ${document.year}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = SlateBluePrimary
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Section Notes & Avis
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Note du document :", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${String.format(java.util.Locale.US, "%.1f", userRating)} / 5",
                                fontWeight = FontWeight.Bold,
                                color = GoldStarColor,
                                fontSize = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Étoiles de notation interactives
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (star in 1..5) {
                                IconButton(
                                    onClick = {
                                        userRating = star.toFloat()
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Merci pour votre note de $star étoiles !")
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (userRating >= star) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                        contentDescription = "Noter $star étoiles",
                                        tint = if (userRating >= star) GoldStarColor else Color.Gray,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Section Description
                Text(
                    text = "Description",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = document.description.ifBlank { "Aucune description détaillée n'a été ajoutée pour ce document." },
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Infos auteur & pages
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Auteur : ${document.authorName.ifBlank { "Élève BiblioBF" }}",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = true
                    )
                    Text(
                        text = "$pageCount page(s)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SlateBluePrimary
                    )
                }
            }
        }
    }

    // BottomSheet : Texte extrait du document
    if (showOcrSheet) {
        val clipboardManager = LocalClipboardManager.current
        ModalBottomSheet(
            onDismissRequest = { showOcrSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Description,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Texte du document",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = { showOcrSheet = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Fermer")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 380.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = ocrText,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(ocrText))
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("Texte copié dans le presse-papiers !")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copier", fontSize = 13.sp)
                    }

                    Button(
                        onClick = {
                            showOcrSheet = false
                            val prompt = "Peux-tu m'aider à comprendre et résoudre cette épreuve de ${document.subject} (${document.gradeLevel}) étape par étape ?"
                            onOpenAiAssistant(document.id, prompt)
                        },
                        modifier = Modifier.weight(1.3f),
                        colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Résoudre l'exercice", fontSize = 13.sp)
                    }
                }
            }
        }
    }

    if (showDirectTransformSheet && repository != null) {
        DocumentDirectTransformSheet(
            doc = document,
            initialTarget = directTransformTarget,
            preferredStartPage = pagerState.currentPage,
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

    val currentQuiz = activeQuiz
    if (currentQuiz != null && activeQuestions.isNotEmpty() && repository != null) {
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
    if (currentFlashcardDeck != null && activeFlashcardItems.isNotEmpty() && repository != null) {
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
}

/**
 * Image viewer component that allows seamless left/right swiping on the parent Pager when scale is 1f,
 * while allowing pinch-to-zoom and double-tap zoom with pan when zoomed in.
 */
@Composable
fun ZoomablePageImage(
    imagePath: String?,
    docId: String = "",
    docTitle: String = "",
    userGrade: String = ""
) {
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
                            // Two fingers: handle pinch zoom & pan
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
                            // Single finger when zoomed: pan within the zoomed image
                            val panChange = event.calculatePan()
                            val maxOffsetX = (size.width * (scale - 1f)) / 2f
                            val maxOffsetY = (size.height * (scale - 1f)) / 2f
                            offsetX = (offsetX + panChange.x).coerceIn(-maxOffsetX, maxOffsetX)
                            offsetY = (offsetY + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                            event.changes.forEach { it.consume() }
                        }
                        // When scale <= 1.05f and single finger: do NOT consume, so HorizontalPager swipes smoothly!
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (imagePath != null) {
            val pageContext = LocalContext.current
            var resolvedFile by remember(imagePath) {
                mutableStateOf(File(imagePath).takeIf { it.exists() && it.length() > 50 })
            }
            var isLoadingRemote by remember(imagePath) {
                mutableStateOf(
                    resolvedFile == null && (
                        imagePath.startsWith("firestore://", ignoreCase = true) ||
                        imagePath.startsWith("data:image", ignoreCase = true)
                    )
                )
            }
            LaunchedEffect(imagePath) {
                if (resolvedFile == null) {
                    val fetched = com.example.util.PdfThumbnailHelper.resolveRemoteMediaToFile(pageContext, imagePath)
                    if (fetched != null) {
                        resolvedFile = fetched
                    } else if (imagePath.startsWith("firestore://", ignoreCase = true)) {
                        com.example.util.AppErrorReporter.reportNonFatal(
                            context = pageContext,
                            category = "DOCUMENT",
                            title = "Page scannée inaccessible",
                            details = "path=${imagePath.take(160)}",
                            docId = docId,
                            docTitle = docTitle,
                            screen = "ImageDocumentViewer",
                            userGrade = userGrade
                        )
                    }
                    isLoadingRemote = false
                }
            }
            val model: Any = resolvedFile ?: imagePath

            if (isLoadingRemote && resolvedFile == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                AsyncImage(
                    model = model,
                    contentDescription = "Page du sujet scanné",
                    contentScale = ContentScale.Fit,
                    onError = { state ->
                        val t = state.result.throwable
                        if (t !is kotlinx.coroutines.CancellationException) {
                            com.example.util.AppErrorReporter.reportNonFatal(
                                context = pageContext,
                                category = "DOCUMENT",
                                title = "Image scannée non chargée",
                                details = "path=${imagePath.take(160)} err=${t.message ?: ""}",
                                docId = docId,
                                docTitle = docTitle,
                                screen = "ImageDocumentViewer",
                                userGrade = userGrade
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        )
                )
            }
        } else {
            Text("Page non disponible", color = Color.White)
        }

        // Reset zoom button when zoomed in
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

/**
 * Saves an image to the Android MediaStore gallery so it is visible in the phone's Photos app.
 */
suspend fun saveImageToPhoneGallery(
    context: Context,
    imagePath: String,
    title: String
): Boolean = withContext(Dispatchers.IO) {
    try {
        val resolvedFile = com.example.util.PdfThumbnailHelper.resolveRemoteMediaToFile(context, imagePath)
        val directFile = File(imagePath)
        val bitmap = when {
            resolvedFile != null && resolvedFile.exists() -> BitmapFactory.decodeFile(resolvedFile.absolutePath)
            directFile.exists() -> BitmapFactory.decodeFile(directFile.absolutePath)
            imagePath.startsWith("http://", ignoreCase = true) ||
                imagePath.startsWith("https://", ignoreCase = true) -> {
                java.net.URL(imagePath).openStream().use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
            else -> null
        }

        if (bitmap == null) return@withContext false

        val cleanTitle = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
        val filename = "BiblioBF_${cleanTitle}_${System.currentTimeMillis()}.jpg"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BiblioBF")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
                outputStream.flush()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            true
        } else {
            false
        }
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}
