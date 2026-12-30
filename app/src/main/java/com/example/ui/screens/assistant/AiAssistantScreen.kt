package com.example.ui.screens.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.ChatMessage
import com.example.data.model.AstuceEntity
import com.example.data.model.ChatSessionEntity
import com.example.data.model.DocumentEntity
import com.example.data.model.StudyStatsEntity
import com.example.data.model.UserEntity
import com.example.data.model.UserStats
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.data.seed.AstucesCatalogSeeder
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.screens.learn.AstuceCardThumbnail
import com.example.ui.screens.learn.AstuceNativeReaderView
import com.example.ui.theme.*
import com.example.util.PdfThumbnailHelper
import com.example.util.SpeechToTextManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    docId: String? = null,
    initialQuestion: String? = null,
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit,
    onNavigateToDocument: (String) -> Unit = {},
    onNavigateToReader: (String, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val fallbackUser by produceState<UserEntity?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { authRepository.getCurrentUserSync() }
    }
    val effectiveUser = currentUser ?: fallbackUser
    val userGrade = effectiveUser?.gradeLevel?.takeIf { it.isNotBlank() } ?: "3e"
    val userId = effectiveUser?.id?.takeIf { it.isNotBlank() } ?: "local_student"
    val userName = effectiveUser?.firstName?.takeIf { it.isNotBlank() }
        ?: (effectiveUser?.fullName?.split(" ")?.firstOrNull { it.isNotBlank() } ?: "Élève")

    val activeDocument by if (!docId.isNullOrBlank()) {
        repository.getDocumentById(docId).collectAsStateWithLifecycle(initialValue = null)
    } else {
        remember { mutableStateOf(null) }
    }

    val aiTutor = remember(context) { AiEducationalTutor(context) }

    // Speech-To-Text Manager
    val sttManager = remember(context) { SpeechToTextManager(context) }
    DisposableEffect(sttManager) {
        onDispose {
            sttManager.destroy()
        }
    }

    // Discussion Session ID
    var currentSessionId by remember {
        mutableStateOf("session_${System.currentTimeMillis()}_${(100..999).random()}")
    }

    var inputText by remember { mutableStateOf("") }
    
    // Transcrit automatiquement les paroles reconnues dans le champ de texte en temps réel
    LaunchedEffect(sttManager.recognizedText) {
        val recognized = sttManager.recognizedText
        if (recognized.isNotBlank()) {
            inputText = recognized
        }
    }

    var isLoading by remember { mutableStateOf(false) }
    var streamingResponse by remember { mutableStateOf<String?>(null) }
    var lastTruncatedMessageId by remember { mutableStateOf<String?>(null) }
    var activeGenerationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val onStopGeneration: () -> Unit = {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        val currentStream = streamingResponse
        if (!currentStream.isNullOrBlank() && userId.isNotEmpty()) {
            coroutineScope.launch {
                repository.saveChatMessageInSession(
                    userId = userId,
                    sessionId = currentSessionId,
                    text = currentStream,
                    isUser = false
                )
            }
        }
        streamingResponse = null
        isLoading = false
    }

    var showHistorySheet by remember { mutableStateOf(false) }
    var showClearAllConfirmation by remember { mutableStateOf(false) }
    var historySearchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Multimodal Image Attachment State
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedImageBase64 by remember { mutableStateOf<String?>(null) }
    var isPreparingImage by remember { mutableStateOf(false) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var showImageSourceDialog by remember { mutableStateOf(false) }

    // Lightbox / Fullscreen Image Dialog State
    var lightboxImageUri by remember { mutableStateOf<String?>(null) }
    var lightboxImageBase64 by remember { mutableStateOf<String?>(null) }

    // Suggestions display and variation states
    var showSuggestions by remember { mutableStateOf(true) }
    var suggestionSeed by remember { mutableIntStateOf(0) }

    // Sync speech-to-text recognized text into input
    LaunchedEffect(sttManager.recognizedText) {
        if (sttManager.recognizedText.isNotBlank()) {
            inputText = sttManager.recognizedText
        }
    }

    // Text-to-Speech (TTS) State
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var currentlySpeakingMessageId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        var textToSpeech: TextToSpeech? = null
        textToSpeech = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.language = Locale.FRENCH
            }
        }
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    if (currentlySpeakingMessageId == utteranceId) {
                        currentlySpeakingMessageId = null
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    if (currentlySpeakingMessageId == utteranceId) {
                        currentlySpeakingMessageId = null
                    }
                }
            }
        })
        tts = textToSpeech

        onDispose {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
    }

    fun toggleSpeakMessage(messageId: String, textToSpeak: String) {
        if (currentlySpeakingMessageId == messageId) {
            tts?.stop()
            currentlySpeakingMessageId = null
        } else {
            tts?.stop()
            currentlySpeakingMessageId = messageId
            val cleanSpeech = textToSpeak
                .replace(Regex("""\[(?:DOC_CARD|ASTUCE_CARD|IMAGE_SEARCH|DIAGRAM):[^\]]+\]"""), "")
                .replace(Regex("[*#_`~]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            val params = android.os.Bundle()
            tts?.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, params, messageId)
        }
    }

    fun processSelectedImageUri(uri: Uri) {
        selectedImageUri = uri
        selectedImageBitmap = null
        selectedImageBase64 = null
        isPreparingImage = true
        coroutineScope.launch(Dispatchers.IO) {
            val prepared = decodeAssistantImageForVision(context, uri)
            withContext(Dispatchers.Main) {
                if (selectedImageUri == uri) {
                    if (prepared != null) {
                        selectedImageBitmap = prepared.first
                        selectedImageBase64 = prepared.second
                    } else {
                        selectedImageUri = null
                        selectedImageBitmap = null
                        selectedImageBase64 = null
                        Toast.makeText(
                            context,
                            "Impossible de charger cette image. Veuillez réessayer.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    isPreparingImage = false
                }
            }
        }
    }

    // Launchers for Image Selection
    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            processSelectedImageUri(uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val capturedUri = pendingCameraUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        pendingCameraUriString = null
        if (success && capturedUri != null) {
            processSelectedImageUri(capturedUri)
        }
    }

    val launchCameraCapture: () -> Unit = {
        runCatching {
            val tempUri = createAssistantCameraUri(context)
            pendingCameraUriString = tempUri.toString()
            takePictureLauncher.launch(tempUri)
        }.onFailure {
            pendingCameraUriString = null
            Toast.makeText(context, "Impossible d'ouvrir l'appareil photo.", Toast.LENGTH_SHORT).show()
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            sttManager.startListening("fr-FR")
        } else {
            Toast.makeText(context, "Permission microphone nécessaire pour la dictée vocale", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "Permission caméra nécessaire pour prendre une photo", Toast.LENGTH_SHORT).show()
        }
    }

    val isDark = ThemeState.isDarkMode
    val currentLang = LanguageState.currentLanguage

    // Fetch messages for the currently active discussion session
    val dbSessionMessages by repository.getChatMessagesForSession(currentSessionId).collectAsStateWithLifecycle(initialValue = emptyList())

    // Fetch all past saved discussions for user history
    val allSavedSessions by repository.getChatSessions(userId).collectAsStateWithLifecycle(initialValue = emptyList())

    // Live visible documents index for instant card & thumbnail resolution
    val allVisibleDocs by repository.getAllVisibleDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val docsById = remember(allVisibleDocs) { allVisibleDocs.associateBy { it.id } }

    // Live astuces catalog index for instant suggestion cards & reader opening
    val allAstuces by repository.getAllAstuces().collectAsStateWithLifecycle(initialValue = emptyList())
    val astucesById = remember(allAstuces) {
        AstucesCatalogSeeder.getAllBuiltinAstuces().associateBy { it.id } + allAstuces.associateBy { it.id }
    }
    var activeAstuceForPreview by remember { mutableStateOf<AstuceEntity?>(null) }
    BackHandler(enabled = activeAstuceForPreview != null) {
        activeAstuceForPreview = null
    }

    // Student habits & recent reading stats for dynamic context-aware opening greeting
    val userStats by if (userId.isNotBlank()) {
        repository.getUserStats(userId).collectAsStateWithLifecycle(initialValue = null)
    } else {
        remember { mutableStateOf<UserStats?>(null) }
    }
    val studyStats by if (userId.isNotBlank()) {
        repository.getStudyStats(userId).collectAsStateWithLifecycle(initialValue = null)
    } else {
        remember { mutableStateOf<StudyStatsEntity?>(null) }
    }
    val readingHistory by if (userId.isNotBlank()) {
        repository.getUserReadingHistory(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    } else {
        remember { mutableStateOf(emptyList()) }
    }
    val lastReadDoc = remember(readingHistory, docsById) {
        readingHistory.maxByOrNull { it.lastReadTimestamp }?.let { docsById[it.docId] }
    }
    val welcomeSeed = remember(currentSessionId) { abs(currentSessionId.hashCode()) }
    val dynamicWelcomeText = remember(
        welcomeSeed,
        userName,
        userGrade,
        effectiveUser?.seriesOrOption,
        effectiveUser?.preferredSubjects,
        activeDocument?.id,
        lastReadDoc?.id,
        userStats?.documentsReadCount,
        userStats?.activeStreakDays,
        studyStats?.quizzesCompleted,
        currentLang
    ) {
        buildPersonalizedWelcomeMessage(
            userName = userName,
            userGrade = userGrade,
            user = effectiveUser,
            userStats = userStats,
            studyStats = studyStats,
            lastReadDoc = lastReadDoc,
            activeDocument = activeDocument,
            languageCode = currentLang,
            seed = welcomeSeed
        )
    }

    // Messages formatted for the current conversation UI
    val messages = remember(dbSessionMessages, dynamicWelcomeText) {
        if (dbSessionMessages.isEmpty()) {
            listOf(
                ChatMessage(
                    id = "welcome_msg",
                    text = dynamicWelcomeText,
                    isUser = false
                )
            )
        } else {
            dbSessionMessages.map { 
                ChatMessage(
                    id = it.id,
                    text = it.text,
                    isUser = it.isUser,
                    timestamp = it.timestamp,
                    imageUri = it.imageUri,
                    imageBase64 = it.imageBase64
                )
            }
        }
    }

    // Contextual Suggestions generated based on the active topic, grade, series, and refreshed dynamically
    val userSeries = effectiveUser?.seriesOrOption ?: ""
    val contextualSuggestions = remember(messages, userGrade, userSeries, suggestionSeed) {
        calculateContextualSuggestions(messages, userGrade, suggestionSeed, userSeries)
    }

    var initialQuestionDispatched by rememberSaveable(docId, initialQuestion) { mutableStateOf(false) }
    var cachedDocExtractedText by remember(docId) { mutableStateOf<String?>(null) }
    var cachedDocFallbackImageBase64 by remember(docId) { mutableStateOf<String?>(null) }
    var cachedDocExtractionDone by remember(docId) { mutableStateOf(false) }
    var cachedFullDocText by remember(docId) { mutableStateOf<String?>(null) }
    var cachedFullDocImages by remember(docId) { mutableStateOf<List<String>>(emptyList()) }
    var cachedFullDocTotalPages by remember(docId) { mutableIntStateOf(0) }
    var cachedFullDocDone by remember(docId) { mutableStateOf(false) }

    suspend fun resolveRealDocumentContext(
        targetDoc: DocumentEntity?,
        fullCorrectionMode: Boolean = false
    ): Triple<String?, List<String>, Int> {
        if (targetDoc == null) return Triple(null, emptyList(), 0)

        if (fullCorrectionMode) {
            if (cachedFullDocDone) {
                return Triple(cachedFullDocText, cachedFullDocImages, cachedFullDocTotalPages)
            }
            val extractedFull = runCatching {
                com.example.util.DocumentContentExtractor.extractAllPagesForCorrection(
                    context = context,
                    doc = targetDoc,
                    maxPages = 8,
                    onStatus = { status -> streamingResponse = status }
                ).getOrNull()
            }.getOrNull()

            val fullText = extractedFull?.textContent?.trim().orEmpty()
            val fullBitmaps = extractedFull?.pageBitmaps.orEmpty()
            val encodedPages = mutableListOf<String>()
            try {
                for (bmp in fullBitmaps) {
                    if (!bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                        val b64 = withContext(Dispatchers.Default) {
                            val baos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 74, baos)
                            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        }
                        encodedPages.add(b64)
                    }
                }
            } finally {
                fullBitmaps.forEach { bmp ->
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            val resolvedText = when {
                fullText.length >= 20 -> fullText.take(18_000)
                else -> parseSamplePagesTextForTutor(targetDoc.pdfSamplePagesJson).take(18_000)
                    .ifBlank { null }
            }
            val totalP = (extractedFull?.totalPages ?: targetDoc.pageCount).coerceAtLeast(encodedPages.size)
            cachedFullDocText = resolvedText
            cachedFullDocImages = encodedPages
            cachedFullDocTotalPages = totalP
            cachedFullDocDone = true
            return Triple(resolvedText, encodedPages, totalP)
        }

        if (cachedDocExtractionDone) {
            val singleList = cachedDocFallbackImageBase64?.let { listOf(it) } ?: emptyList()
            return Triple(cachedDocExtractedText, singleList, targetDoc.pageCount.coerceAtLeast(singleList.size))
        }

        // 1. Try real PDF / scanned-page extraction first (adaptive 1–2 pages, ultra-fast)
        val extractedContent = runCatching {
            com.example.util.DocumentContentExtractor.extractRealContent(
                context = context,
                doc = targetDoc,
                targetItemCount = 10,
                onStatus = { status -> streamingResponse = status }
            ).getOrNull()
        }.getOrNull()

        val extractedText = extractedContent?.textContent?.trim().orEmpty()
        var fallbackImage: String? = null
        val bitmaps = extractedContent?.pageBitmaps.orEmpty()
        if (bitmaps.isNotEmpty()) {
            try {
                // Capture page 1 image for scanned docs OR practice/exam docs that may contain schemas
                val shouldKeepImage = extractedText.length < 150 ||
                    com.example.util.AiCorrectionPromptHelper.isSubjectOrHomeworkDoc(targetDoc)
                if (shouldKeepImage) {
                    val bmp = bitmaps.first()
                    if (!bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                        fallbackImage = withContext(Dispatchers.Default) {
                            val baos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        }
                    }
                }
            } finally {
                bitmaps.forEach { bmp ->
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }

        if (extractedText.length >= 40) {
            val capped = extractedText.take(6500)
            cachedDocExtractedText = capped
            cachedDocFallbackImageBase64 = fallbackImage
            cachedDocExtractionDone = true
            return Triple(capped, fallbackImage?.let { listOf(it) } ?: emptyList(), extractedContent?.totalPages ?: targetDoc.pageCount)
        }

        // 2. Properly parse pdfSamplePagesJson (both plain text AND JSON array of page objects)
        val parsedSample = parseSamplePagesTextForTutor(targetDoc.pdfSamplePagesJson)
        if (parsedSample.isNotBlank()) {
            val capped = parsedSample.take(6500)
            cachedDocExtractedText = capped
            cachedDocFallbackImageBase64 = fallbackImage
            cachedDocExtractionDone = true
            return Triple(capped, fallbackImage?.let { listOf(it) } ?: emptyList(), targetDoc.pageCount)
        }

        // 3. Last-resort metadata fallback only when neither PDF nor sample text is available
        val meta = listOf(targetDoc.contentKeywords.trim(), targetDoc.description.trim())
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
        cachedDocExtractedText = meta
        cachedDocFallbackImageBase64 = fallbackImage
        cachedDocExtractionDone = true
        return Triple(meta, fallbackImage?.let { listOf(it) } ?: emptyList(), targetDoc.pageCount)
    }

    // Auto-send initial question reliably without cancelling on async Room/Flow emissions
    LaunchedEffect(initialQuestion, docId) {
        if (!initialQuestion.isNullOrBlank() && !initialQuestionDispatched) {
            initialQuestionDispatched = true

            // 1. Floating bubble suggestion: THE AI asks the question as an assistant bubble; student replies!
            val aiOpenerText = com.example.util.AiCorrectionPromptHelper.parseAiOpener(initialQuestion)
            if (aiOpenerText != null) {
                if (messages.none { !it.isUser && it.text == aiOpenerText }) {
                    val resolvedUser = effectiveUser ?: withContext(Dispatchers.IO) { authRepository.getCurrentUserSync() }
                    val resolvedUserId = resolvedUser?.id?.takeIf { it.isNotBlank() } ?: userId
                    withContext(Dispatchers.IO) {
                        repository.saveChatMessageInSession(
                            userId = resolvedUserId,
                            sessionId = currentSessionId,
                            text = aiOpenerText,
                            isUser = false,
                            sessionTitle = "Aide BiblioBF"
                        )
                    }
                }
                return@LaunchedEffect
            }

            // 2. Clean document action (Corrigé / Résumé / Explication): hide raw prompt from user bubble
            val docAction = com.example.util.AiCorrectionPromptHelper.parseDocAction(initialQuestion)
            if (messages.none { it.text == initialQuestion && it.isUser }) {
                isLoading = true
                val initialStatus = docAction?.let {
                    com.example.util.AiCorrectionPromptHelper.statusLabelForAction(it.kind)
                }
                streamingResponse = initialStatus ?: ""
                activeGenerationJob = coroutineScope.launch {
                    val resolvedUser = effectiveUser ?: withContext(Dispatchers.IO) { authRepository.getCurrentUserSync() }
                    val resolvedUserId = resolvedUser?.id?.takeIf { it.isNotBlank() } ?: userId
                    val resolvedGrade = resolvedUser?.gradeLevel?.takeIf { it.isNotBlank() } ?: userGrade
                    val resolvedName = resolvedUser?.firstName?.takeIf { it.isNotBlank() }
                        ?: (resolvedUser?.fullName?.split(" ")?.firstOrNull { it.isNotBlank() } ?: userName)

                    val resolvedDocId = docId?.takeIf { it.isNotBlank() } ?: docAction?.docId
                    val targetDoc = activeDocument ?: if (!resolvedDocId.isNullOrBlank()) {
                        runCatching { repository.ensureDocumentHydrated(resolvedDocId) }.getOrNull()
                            ?: repository.getDocumentByIdDirect(resolvedDocId)
                    } else null

                    val readableTitle = targetDoc?.let {
                        com.example.util.PdfStorageManager.formatDisplayTitle(it).ifBlank { it.title }
                    } ?: docAction?.docTitle.orEmpty()

                    val promptForLlm = if (docAction != null) {
                        com.example.util.AiCorrectionPromptHelper.buildInternalPrompt(docAction.kind, readableTitle)
                    } else {
                        initialQuestion
                    }

                    val sessionTitleToSave = if (docAction != null) {
                        val actionLabel = com.example.util.AiCorrectionPromptHelper.displayLabelForAction(docAction.kind)
                        if (readableTitle.isNotBlank()) "$actionLabel • $readableTitle" else actionLabel
                    } else {
                        com.example.util.AiCorrectionPromptHelper.formatReadableText(initialQuestion)
                    }

                    val saveUserMsgJob = launch(Dispatchers.IO) {
                        repository.saveChatMessageInSession(
                            userId = resolvedUserId,
                            sessionId = currentSessionId,
                            text = initialQuestion,
                            isUser = true,
                            sessionTitle = sessionTitleToSave
                        )
                    }

                    val isFullCorrection = targetDoc != null &&
                        (docAction?.kind == com.example.util.AiCorrectionPromptHelper.DocActionKind.CORRIGE ||
                            com.example.util.AiCorrectionPromptHelper.isFullCorrectionRequest(initialQuestion))

                    val (transcription, docPageImages, totalDocPages) = resolveRealDocumentContext(
                        targetDoc = targetDoc,
                        fullCorrectionMode = isFullCorrection
                    )
                    if (streamingResponse?.let {
                            it.startsWith("Lecture") || it.startsWith("Téléchargement") || it.startsWith("Analyse")
                        } == true
                    ) {
                        streamingResponse = initialStatus ?: ""
                    }

                    val needsLibraryCatalog = !isFullCorrection && docAction == null && shouldQueryLibraryCatalogForAi(promptForLlm)
                    val needsAstucesCatalog = !isFullCorrection && docAction == null && shouldQueryAstucesCatalogForAi(promptForLlm)
                    val catalogContext = if (needsLibraryCatalog) {
                        runCatching {
                            repository.buildAiLibraryCatalogContext(
                                query = promptForLlm,
                                userGrade = resolvedGrade
                            ).first
                        }.getOrNull()
                    } else null
                    val astucesContext = if (needsAstucesCatalog) {
                        runCatching {
                            repository.buildAiAstucesCatalogContext(
                                query = promptForLlm,
                                userGrade = resolvedGrade
                            ).first
                        }.getOrNull()
                    } else null

                    val accumulated = StringBuilder()
                    var lastScrollMs = 0L
                    try {
                        aiTutor.askTutorStream(
                            question = promptForLlm,
                            userGrade = resolvedGrade,
                            userName = resolvedName,
                            chatHistory = messages,
                            activeDocTitle = targetDoc?.title ?: activeDocument?.title,
                            activeSubject = targetDoc?.subject ?: activeDocument?.subject,
                            activePageContent = transcription,
                            languageCode = currentLang,
                            imageBase64 = if (isFullCorrection) null else docPageImages.firstOrNull(),
                            additionalImagesBase64 = if (isFullCorrection) docPageImages else emptyList(),
                            isFullCorrectionMode = isFullCorrection,
                            totalDocumentPages = totalDocPages,
                            availableDocumentsContext = catalogContext,
                            availableAstucesContext = astucesContext
                        ).collect { token ->
                            accumulated.append(token)
                            streamingResponse = accumulated.toString()
                            val nowMs = System.currentTimeMillis()
                            if (messages.isNotEmpty() && nowMs - lastScrollMs >= 150L) {
                                lastScrollMs = nowMs
                                listState.scrollToItem(messages.size)
                            }
                        }
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        android.util.Log.e("AiAssistantScreen", "Initial AI stream error: ${t.message}", t)
                        if (accumulated.isEmpty()) {
                            accumulated.append(aiTutor.formatAiErrorMessage(t, currentLang))
                        }
                    }

                    try {
                        saveUserMsgJob.join()
                        val (cleanFinalText, wasCut) = com.example.util.ResponseTextSanitizer.sanitizeEndOfResponse(accumulated.toString())
                        val rawToSave = if (cleanFinalText.isNotBlank()) cleanFinalText else accumulated.toString().trim()
                        val textToSave = if (catalogContext.isNullOrBlank()) {
                            stripUnsolicitedDocCardTags(rawToSave)
                        } else {
                            rawToSave
                        }
                        if (textToSave.isNotBlank()) {
                            repository.saveChatMessageInSession(
                                userId = resolvedUserId,
                                sessionId = currentSessionId,
                                text = textToSave,
                                isUser = false
                            )
                        }
                        lastTruncatedMessageId = if (wasCut) "latest_assistant" else null
                        if (messages.isNotEmpty()) {
                            launch { runCatching { listState.animateScrollToItem(messages.size) } }
                        }
                    } finally {
                        streamingResponse = null
                        isLoading = false
                        activeGenerationJob = null
                    }
                }
            }
        }
    }

    val onSendMessage: () -> Unit = {
        val canSend = (inputText.isNotBlank() || selectedImageBase64 != null) && !isLoading && !isPreparingImage
        if (canSend) {
            val q = inputText.trim()
            val sentImageBase64 = selectedImageBase64
            val sentImageUri = selectedImageUri

            inputText = ""
            selectedImageUri = null
            selectedImageBitmap = null
            selectedImageBase64 = null
            isPreparingImage = false

            keyboardController?.hide()
            focusManager.clearFocus()

            isLoading = true
            streamingResponse = ""
            activeGenerationJob = coroutineScope.launch {
                val questionToSave = if (q.isNotBlank()) {
                    if (sentImageBase64 != null) "[Photo] $q" else q
                } else {
                    "Analyse et résous cet exercice photographié"
                }

                // Persist user message and scroll concurrently so streaming starts immediately without waiting ~300ms
                val saveUserMsgJob = if (userId.isNotEmpty()) {
                    launch(Dispatchers.IO) {
                        repository.saveChatMessageInSession(
                            userId = userId,
                            sessionId = currentSessionId,
                            text = questionToSave,
                            isUser = true,
                            sessionTitle = questionToSave,
                            imageUri = sentImageUri?.toString(),
                            imageBase64 = sentImageBase64
                        )
                    }
                } else null
                launch {
                    runCatching { listState.animateScrollToItem(messages.size) }
                }

                val targetDoc = activeDocument ?: if (!docId.isNullOrBlank()) {
                    runCatching { repository.ensureDocumentHydrated(docId) }.getOrNull()
                        ?: repository.getDocumentByIdDirect(docId)
                } else null
                val effectiveQuery = q.ifBlank { questionToSave }
                val isFullCorrection = targetDoc != null &&
                    com.example.util.AiCorrectionPromptHelper.isFullCorrectionRequest(effectiveQuery)
                val (transcription, docPageImages, totalDocPages) = resolveRealDocumentContext(
                    targetDoc = targetDoc,
                    fullCorrectionMode = isFullCorrection
                )
                if (streamingResponse?.let {
                        it.startsWith("Lecture") || it.startsWith("Téléchargement") || it.startsWith("Analyse")
                    } == true
                ) {
                    streamingResponse = ""
                }

                val catalogContext = if (!isFullCorrection && shouldQueryLibraryCatalogForAi(effectiveQuery)) {
                    runCatching {
                        repository.buildAiLibraryCatalogContext(
                            query = effectiveQuery,
                            userGrade = userGrade
                        ).first
                    }.getOrNull()
                } else null
                val astucesContext = if (!isFullCorrection && shouldQueryAstucesCatalogForAi(effectiveQuery)) {
                    runCatching {
                        repository.buildAiAstucesCatalogContext(
                            query = effectiveQuery,
                            userGrade = userGrade
                        ).first
                    }.getOrNull()
                } else null

                val accumulated = StringBuilder()
                var lastScrollMs = 0L
                try {
                    aiTutor.askTutorStream(
                        question = q,
                        userGrade = userGrade,
                        userName = userName,
                        chatHistory = messages,
                        activeDocTitle = targetDoc?.title ?: activeDocument?.title,
                        activeSubject = targetDoc?.subject ?: activeDocument?.subject,
                        activePageContent = transcription,
                        languageCode = currentLang,
                        imageBase64 = sentImageBase64 ?: (if (isFullCorrection) null else docPageImages.firstOrNull()),
                        additionalImagesBase64 = if (isFullCorrection) docPageImages else emptyList(),
                        isFullCorrectionMode = isFullCorrection,
                        totalDocumentPages = totalDocPages,
                        availableDocumentsContext = catalogContext,
                        availableAstucesContext = astucesContext
                    ).collect { token ->
                        accumulated.append(token)
                        streamingResponse = accumulated.toString()
                        val nowMs = System.currentTimeMillis()
                        if (messages.isNotEmpty() && nowMs - lastScrollMs >= 150L) {
                            lastScrollMs = nowMs
                            listState.scrollToItem(messages.size)
                        }
                    }
                } catch (_: kotlinx.coroutines.CancellationException) {
                    // cancelled by user via stop button
                } catch (t: Throwable) {
                    android.util.Log.e("AiAssistantScreen", "Send AI stream error: ${t.message}", t)
                    if (accumulated.isEmpty()) {
                        accumulated.append(aiTutor.formatAiErrorMessage(t, currentLang))
                    }
                } finally {
                    try {
                        saveUserMsgJob?.join()
                        val (cleanFinalText, wasCut) = com.example.util.ResponseTextSanitizer.sanitizeEndOfResponse(accumulated.toString())
                        val rawToSave = if (cleanFinalText.isNotBlank()) cleanFinalText else accumulated.toString().trim()
                        val textToSave = if (catalogContext.isNullOrBlank()) {
                            stripUnsolicitedDocCardTags(rawToSave)
                        } else {
                            rawToSave
                        }
                        if (textToSave.isNotBlank() && userId.isNotEmpty()) {
                            repository.saveChatMessageInSession(
                                userId = userId,
                                sessionId = currentSessionId,
                                text = textToSave,
                                isUser = false
                            )
                        }
                        lastTruncatedMessageId = if (wasCut) "latest_assistant" else null
                    } catch (e: Exception) {
                        android.util.Log.e("AiAssistantScreen", "Error saving assistant response: ${e.message}")
                    } finally {
                        streamingResponse = null
                        isLoading = false
                        activeGenerationJob = null
                        if (messages.isNotEmpty()) {
                            launch { runCatching { listState.animateScrollToItem(messages.size) } }
                        }
                    }
                }
            }
        }
    }

    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                inputText = spokenText
            }
        }
    }

    val toggleVoiceDictation: () -> Unit = {
        val hasAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (hasAudioPerm) {
            if (sttManager.isListening) {
                sttManager.stopListening()
            } else {
                val started = sttManager.startListening("fr-FR")
                if (!started) {
                    try {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Parlez maintenant pour dicter votre question...")
                        }
                        speechRecognizerLauncher.launch(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, "Dictée vocale : veuillez parler clairement.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } else {
            recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF1E232E) else Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF333B48) else Color(0xFFE2E8F0)),
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Assistant BiblioBF",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color.White else Color(0xFF0F172A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("btn_assistant_back")) {
                        Icon(
                            Icons.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.testTag("btn_assistant_history")
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = "Historique des discussions passées",
                            tint = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)
                        )
                    }

                    IconButton(
                        onClick = {
                            currentSessionId = "session_${System.currentTimeMillis()}_${(100..999).random()}"
                            inputText = ""
                            selectedImageUri = null
                            selectedImageBitmap = null
                            selectedImageBase64 = null
                            isPreparingImage = false
                            Toast.makeText(context, "Nouvelle discussion commencée", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("btn_new_chat")
                    ) {
                        Icon(
                            Icons.Filled.AddComment,
                            contentDescription = "Nouvelle discussion",
                            tint = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isDark) DarkBackground else LightBackground
                )
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // SUGGESTIONS HORIZONTALES STYLE CHATGPT (S'affichent quand aucun texte n'est saisi)
                AnimatedVisibility(
                    visible = showSuggestions && inputText.isBlank() && selectedImageBase64 == null && !isLoading && contextualSuggestions.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(modifier = Modifier.width(14.dp))
                        contextualSuggestions.forEach { suggestion ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isDark) Color(0xFF1E2430) else Color(0xFFF1F5F9),
                                border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        if (!isLoading) {
                                            val cleanText = if (suggestion.contains(" ")) suggestion.substringAfter(" ") else suggestion
                                            inputText = cleanText
                                        }
                                    }
                            ) {
                                Text(
                                    text = suggestion,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                    }
                }

                // BARRE D'ENTRÉE STYLE CHATGPT : PILULE COMPACTE (~44dp) SUR UNE SEULE LIGNE PAR DÉFAUT
                val isExpandedInput = inputText.contains('\n') || inputText.length > 48 || selectedImageBase64 != null || selectedImageUri != null || isPreparingImage || sttManager.isListening
                val canSend = (inputText.isNotBlank() || selectedImageBase64 != null) && !isLoading && !isPreparingImage

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(if (isExpandedInput) 22.dp else 24.dp),
                        color = if (isDark) Color(0xFF212328) else Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF323640) else Color(0xFFE2E8F0)),
                        shadowElevation = if (isDark) 3.dp else 1.5.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            // APERÇU PHOTO JOINTE SI PRÉSENTE
                            AnimatedVisibility(visible = selectedImageUri != null || selectedImageBitmap != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.size(44.dp)) {
                                        if (selectedImageUri != null) {
                                            AsyncImage(
                                                model = selectedImageUri,
                                                contentDescription = "Image sélectionnée",
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .border(1.dp, Color(0xFF2563EB), RoundedCornerShape(10.dp))
                                                    .clickable {
                                                        lightboxImageUri = selectedImageUri.toString()
                                                        lightboxImageBase64 = null
                                                    },
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            val bmp = selectedImageBitmap
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = "Photo prise",
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .border(1.dp, Color(0xFF2563EB), RoundedCornerShape(10.dp))
                                                        .clickable {
                                                            lightboxImageUri = null
                                                            lightboxImageBase64 = selectedImageBase64
                                                        },
                                                    contentScale = ContentScale.Crop
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.75f),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(18.dp)
                                                .clickable {
                                                    selectedImageUri = null
                                                    selectedImageBitmap = null
                                                    selectedImageBase64 = null
                                                    isPreparingImage = false
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "Supprimer l'image",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(10.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isPreparingImage) "Préparation de la photo..." else "Photo jointe pour l'exercice",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }

                            // SINGLE-ROW CHATGPT CAPSULE ([ + ]  Demander à l'assistant...  [ 🎤 / ↑ / ■ ])
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = if (isExpandedInput) Alignment.Bottom else Alignment.CenterVertically
                            ) {
                                // Left Attachment (+) compact circle (no 48dp IconButton min-size bloat)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable { showImageSourceDialog = true }
                                        .testTag("btn_ai_attach_image"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "Joindre un document ou photo",
                                        tint = if (selectedImageBase64 != null) Color(0xFF38BDF8) else (if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)),
                                        modifier = Modifier.size(21.dp)
                                    )
                                }

                                // Center text field (compact single-line by default, expands smoothly if multiline)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 24.dp, max = 120.dp)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (sttManager.isListening) {
                                        WaveformAudioVisualizer(
                                            rmsDb = sttManager.rmsDb,
                                            isDark = isDark
                                        )
                                    } else {
                                        BasicTextField(
                                            value = inputText,
                                            onValueChange = { inputText = it },
                                            singleLine = false,
                                            maxLines = 5,
                                            textStyle = TextStyle(
                                                color = if (isDark) Color.White else Color(0xFF0F172A),
                                                fontSize = 15.sp,
                                                lineHeight = 20.sp
                                            ),
                                            cursorBrush = SolidColor(if (isDark) Color.White else Color(0xFF2563EB)),
                                            decorationBox = { innerTextField ->
                                                if (inputText.isEmpty() && selectedImageBase64 == null) {
                                                    Text(
                                                        text = if (activeDocument != null) "Poser une question sur le document..." else "Demander à l'assistant...",
                                                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                                        fontSize = 14.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                innerTextField()
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .verticalScroll(rememberScrollState())
                                                .testTag("ai_input_field")
                                        )
                                    }
                                }

                                // Right Dynamic Action Circle (Voice / Stop Dictation / Stop Generation / Send)
                                when {
                                    isLoading -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF2563EB),
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .clickable { onStopGeneration() }
                                                .testTag("btn_stop_ai_generation")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(11.dp)
                                                        .background(Color.White, RoundedCornerShape(2.dp))
                                                )
                                            }
                                        }
                                    }
                                    sttManager.isListening -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFFEF4444),
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .clickable { toggleVoiceDictation() }
                                                .testTag("btn_stop_voice_dictation")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.Stop,
                                                    contentDescription = "Arrêter la dictée vocale",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                    }
                                    canSend -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF2563EB),
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .clickable { onSendMessage() }
                                                .testTag("btn_send_ai_question")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.ArrowUpward,
                                                    contentDescription = "Envoyer",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF2563EB),
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .clickable { toggleVoiceDictation() }
                                                .testTag("btn_ai_voice_mode")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Filled.GraphicEq,
                                                    contentDescription = "Mode vocal",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(17.dp)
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
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
                .testTag("screen_ai_assistant")
        ) {
            if (activeDocument != null) {
                Surface(
                    color = BibliobfTeal.copy(alpha = 0.15f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, tint = BibliobfTeal, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Contexte actif : ${activeDocument?.title ?: "Document"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BibliobfTeal,
                            maxLines = 1
                        )
                    }
                }
            }

            val lastAssistantMsgId = remember(messages) {
                messages.lastOrNull { !it.isUser }?.id
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(messages, key = { _, it -> it.id }) { index, msg ->
                    val isLastAssistant = (msg.id == lastAssistantMsgId)
                    val canShowContinue = isLastAssistant && (lastTruncatedMessageId != null || com.example.util.ResponseTextSanitizer.isGenuinelyTruncated(msg.text))
                    val precedingUserPrompt = remember(messages, index) {
                        if (msg.isUser) "" else {
                            var k = index - 1
                            var found = ""
                            while (k >= 0) {
                                if (messages[k].isUser) {
                                    found = messages[k].text
                                    break
                                }
                                k--
                            }
                            found
                        }
                    }
                    val isExplicitImgReq = remember(precedingUserPrompt) {
                        AiEducationalTutor.isExplicitImageRequest(precedingUserPrompt)
                    }

                    StructuredChatBubble(
                        message = msg,
                        isDark = isDark,
                        isSpeaking = currentlySpeakingMessageId == msg.id,
                        onSpeakToggle = { toggleSpeakMessage(msg.id, msg.text) },
                        onCopy = {
                            clipboardManager.setText(AnnotatedString(msg.text))
                            Toast.makeText(context, "Texte copié !", Toast.LENGTH_SHORT).show()
                        },
                        onReport = {
                            Toast.makeText(context, AppStrings.t("ai_feedback_reported"), Toast.LENGTH_SHORT).show()
                        },
                        onImageClick = { uri, base64 ->
                            lightboxImageUri = uri
                            lightboxImageBase64 = base64
                        },
                        docsById = docsById,
                        astucesById = astucesById,
                        repository = repository,
                        onOpenDocument = onNavigateToDocument,
                        onReadDocument = { targetId -> onNavigateToReader(targetId, 1) },
                        onOpenAstuce = { targetAstuce -> activeAstuceForPreview = targetAstuce },
                        canShowContinue = canShowContinue,
                        isExplicitImageRequest = isExplicitImgReq,
                        onContinueResponse = if (canShowContinue && !isLoading) {
                            {
                                coroutineScope.launch {
                                    isLoading = true
                                    streamingResponse = ""
                                    val baseText = msg.text.trimEnd()
                                    val accumulated = StringBuilder(baseText)
                                    accumulated.append("\n\n")

                                    // Centrage immédiat sur la suite qui arrive (non bloquant)
                                    if (messages.isNotEmpty()) {
                                        launch { runCatching { listState.animateScrollToItem(messages.size - 1, scrollOffset = 300) } }
                                    }

                                    try {
                                        val lastUserQ = messages.lastOrNull { it.isUser }?.text ?: baseText.take(200)
                                        val continueTargetDoc = activeDocument ?: if (!docId.isNullOrBlank()) {
                                            runCatching { repository.ensureDocumentHydrated(docId) }.getOrNull()
                                                ?: repository.getDocumentByIdDirect(docId)
                                        } else null
                                        val isContinueFullCorrection = continueTargetDoc != null &&
                                            com.example.util.AiCorrectionPromptHelper.isFullCorrectionRequest(lastUserQ)
                                        val (contText, contImages, contTotalPages) = if (continueTargetDoc != null) {
                                            resolveRealDocumentContext(
                                                targetDoc = continueTargetDoc,
                                                fullCorrectionMode = isContinueFullCorrection
                                            )
                                        } else {
                                            Triple(null, emptyList(), 0)
                                        }
                                        val catalogContext = if (!isContinueFullCorrection && shouldQueryLibraryCatalogForAi(lastUserQ)) {
                                            runCatching {
                                                repository.buildAiLibraryCatalogContext(
                                                    query = lastUserQ,
                                                    userGrade = userGrade
                                                ).first
                                            }.getOrNull()
                                        } else null
                                        val astucesContext = if (!isContinueFullCorrection && shouldQueryAstucesCatalogForAi(lastUserQ)) {
                                            runCatching {
                                                repository.buildAiAstucesCatalogContext(
                                                    query = lastUserQ,
                                                    userGrade = userGrade
                                                ).first
                                            }.getOrNull()
                                        } else null
                                        aiTutor.continueTutorStream(
                                            previousAnswer = baseText,
                                            userGrade = userGrade,
                                            userName = userName,
                                            chatHistory = messages,
                                            languageCode = currentLang,
                                            availableDocumentsContext = catalogContext,
                                            availableAstucesContext = astucesContext,
                                            activeDocTitle = continueTargetDoc?.title,
                                            activeSubject = continueTargetDoc?.subject,
                                            activePageContent = contText,
                                            additionalImagesBase64 = if (isContinueFullCorrection) contImages else emptyList(),
                                            isFullCorrectionMode = isContinueFullCorrection,
                                            totalDocumentPages = contTotalPages
                                        ).collect { token ->
                                            accumulated.append(token)
                                            streamingResponse = accumulated.toString()
                                            // Maintien du centrage en continu sur le nouveau texte en cours d'écriture
                                            if (messages.isNotEmpty()) {
                                                listState.scrollToItem(messages.size, scrollOffset = 450)
                                            }
                                        }
                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        android.util.Log.e("AiAssistantScreen", "Continue AI stream error: ${t.message}", t)
                                        val errSummary = aiTutor.formatAiErrorMessage(t, currentLang).replace("**", "").lineSequence().firstOrNull().orEmpty()
                                        if (errSummary.isNotBlank()) {
                                            Toast.makeText(context, errSummary, Toast.LENGTH_SHORT).show()
                                        }
                                    } finally {
                                        try {
                                            val (finalContinued, stillCut) = com.example.util.ResponseTextSanitizer.sanitizeEndOfResponse(accumulated.toString())
                                            val updatedText = if (finalContinued.isNotBlank()) finalContinued else accumulated.toString().trim()
                                            if (updatedText.isNotBlank() && userId.isNotEmpty()) {
                                                repository.updateChatMessageText(msg.id, updatedText)
                                            }
                                            lastTruncatedMessageId = if (stillCut) "latest_assistant" else null
                                        } catch (e: Exception) {
                                            android.util.Log.e("AiAssistantScreen", "Error updating continued message: ${e.message}")
                                        }
                                        streamingResponse = null
                                        isLoading = false
                                    }

                                    // Centrage final sur le nouveau contenu complété
                                    if (messages.isNotEmpty()) {
                                        runCatching { listState.animateScrollToItem(messages.size - 1, scrollOffset = 400) }
                                    }
                                }
                            }
                        } else null
                    )
                }

                if (isLoading) {
                    val currentStream = streamingResponse
                    if (!currentStream.isNullOrEmpty()) {
                        item(key = "streaming_current_bubble") {
                            val streamingExplicitImgReq = remember(messages) {
                                AiEducationalTutor.isExplicitImageRequest(messages.lastOrNull { it.isUser }?.text.orEmpty())
                            }
                            StructuredChatBubble(
                                message = ChatMessage(
                                    id = "streaming_current_msg",
                                    text = "$currentStream ▌",
                                    isUser = false,
                                    isStreaming = true
                                ),
                                isDark = isDark,
                                onCopy = {
                                    clipboardManager.setText(AnnotatedString(streamingResponse ?: ""))
                                    Toast.makeText(context, "Texte copié !", Toast.LENGTH_SHORT).show()
                                },
                                onReport = {},
                                onImageClick = { uri, base64 ->
                                    lightboxImageUri = uri
                                    lightboxImageBase64 = base64
                                },
                                docsById = docsById,
                                astucesById = astucesById,
                                repository = repository,
                                onOpenDocument = onNavigateToDocument,
                                onReadDocument = { targetId -> onNavigateToReader(targetId, 1) },
                                onOpenAstuce = { targetAstuce -> activeAstuceForPreview = targetAstuce },
                                isExplicitImageRequest = streamingExplicitImgReq
                            )
                        }
                    } else {
                        item(key = "thinking_indicator_bubble") {
                            val infiniteTransition = rememberInfiniteTransition(label = "pulseDot")
                            val pulseAlpha by infiniteTransition.animateFloat(
                                initialValue = 0.35f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(600, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "pulse"
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isDark) Color(0xFF1E293B) else Color.White,
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.4f)),
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF38BDF8).copy(alpha = pulseAlpha))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "L'Assistant BiblioBF réfléchit...",
                                        fontSize = 13.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // PAST DISCUSSIONS HISTORY BOTTOM SHEET
    if (showHistorySheet) {
        val filteredPastSessions = remember(allSavedSessions, historySearchQuery) {
            if (historySearchQuery.isBlank()) {
                allSavedSessions
            } else {
                allSavedSessions.filter { 
                    it.title.contains(historySearchQuery, ignoreCase = true) ||
                    it.previewText.contains(historySearchQuery, ignoreCase = true)
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = {
                showHistorySheet = false
                historySearchQuery = ""
            },
            containerColor = if (isDark) SlateSurfaceDark else SlateSurfaceLight,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Discussions passées",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (allSavedSessions.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearAllConfirmation = true }
                            ) {
                                Text(
                                    "Tout effacer",
                                    color = Color(0xFFEF4444),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        IconButton(onClick = { showHistorySheet = false }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Fermer",
                                tint = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (allSavedSessions.isNotEmpty()) {
                    OutlinedTextField(
                        value = historySearchQuery,
                        onValueChange = { historySearchQuery = it },
                        placeholder = { Text("Rechercher dans vos discussions passées...", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            if (historySearchQuery.isNotBlank()) {
                                IconButton(onClick = { historySearchQuery = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Effacer", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    )
                }

                Button(
                    onClick = {
                        currentSessionId = "session_${System.currentTimeMillis()}_${(100..999).random()}"
                        inputText = ""
                        selectedImageUri = null
                        selectedImageBitmap = null
                        selectedImageBase64 = null
                        showHistorySheet = false
                        Toast.makeText(context, "Nouvelle discussion ouverte", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Démarrer une nouvelle discussion", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (filteredPastSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = if (isDark) DarkTextSecondary.copy(alpha = 0.5f) else LightTextSecondary.copy(alpha = 0.5f),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (historySearchQuery.isBlank()) "Aucune discussion passée enregistrée." else "Aucun résultat trouvé pour votre recherche.",
                                fontSize = 13.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredPastSessions, key = { it.id }) { session ->
                            val isCurrent = session.id == currentSessionId
                            PastSessionCard(
                                session = session,
                                isCurrent = isCurrent,
                                isDark = isDark,
                                onSelect = {
                                    currentSessionId = session.id
                                    showHistorySheet = false
                                    Toast.makeText(context, "Discussion chargée", Toast.LENGTH_SHORT).show()
                                },
                                onDelete = {
                                    coroutineScope.launch {
                                        repository.deleteChatSession(session.id)
                                        if (session.id == currentSessionId) {
                                            currentSessionId = "session_${System.currentTimeMillis()}_${(100..999).random()}"
                                        }
                                        Toast.makeText(context, "Discussion supprimée", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // CLEAR ALL CONFIRMATION DIALOG
    if (showClearAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirmation = false },
            title = {
                Text("Effacer tout l'historique ?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text("Toutes vos discussions passées avec l'assistant seront définitivement supprimées.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            repository.clearAllChatSessions(userId)
                            currentSessionId = "session_${System.currentTimeMillis()}_${(100..999).random()}"
                            showClearAllConfirmation = false
                            showHistorySheet = false
                            Toast.makeText(context, "Historique entièrement effacé", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Supprimer tout", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirmation = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    // ANIMATED LIGHTWEIGHT IMAGE SOURCE BOTTOM SHEET
    if (showImageSourceDialog) {
        ImageSourceBottomSheet(
            isDark = isDark,
            onDismiss = { showImageSourceDialog = false },
            onCameraClick = {
                showImageSourceDialog = false
                val hasCamPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.CAMERA
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED

                if (hasCamPerm) {
                    launchCameraCapture()
                } else {
                    cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                }
            },
            onGalleryClick = {
                showImageSourceDialog = false
                pickMediaLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )
    }

    // LIGHTBOX / FULLSCREEN IMAGE DIALOG
    if (lightboxImageUri != null || lightboxImageBase64 != null) {
        ImageLightboxModal(
            imageUri = lightboxImageUri,
            imageBase64 = lightboxImageBase64,
            onDismiss = {
                lightboxImageUri = null
                lightboxImageBase64 = null
            }
        )
    }

    activeAstuceForPreview?.let { previewAstuce ->
        val latestAstuce = astucesById[previewAstuce.id] ?: previewAstuce
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            AstuceNativeReaderView(
                astuce = latestAstuce,
                onBack = { activeAstuceForPreview = null },
                onToggleFavorite = { newFav ->
                    coroutineScope.launch {
                        repository.toggleAstuceFavorite(latestAstuce.id, newFav)
                        activeAstuceForPreview = latestAstuce.copy(isFavorite = newFav)
                    }
                }
            )
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageSourceBottomSheet(
    isDark: Boolean,
    onDismiss: () -> Unit,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isDark) Color(0x6638BDF8) else Color(0x33007AFF))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ajouter une photo d'exercice",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Fermer",
                        tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = "Photographiez votre devoir ou choisissez une image pour l'analyse IA",
                fontSize = 12.5.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Camera Button
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, if (isDark) Color(0x3338BDF8) else Color(0x20007AFF)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onCameraClick() }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(SlateBluePrimary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PhotoCamera,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "Appareil Photo",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                        Text(
                            "Prendre en direct",
                            fontSize = 11.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary
                        )
                    }
                }

                // Gallery Button
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, if (isDark) Color(0x3338BDF8) else Color(0x20007AFF)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onGalleryClick() }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(BibliobfTeal.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PhotoLibrary,
                                contentDescription = null,
                                tint = BibliobfTeal,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "Galerie",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                        Text(
                            "Image existante",
                            fontSize = 11.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformAudioVisualizer(
    rmsDb: Float,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val pulse1 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse1"
    )
    val pulse2 by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse2"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color(0xFFEF4444))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Écoute en cours...",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFEF4444)
        )
        Spacer(modifier = Modifier.width(12.dp))

        val baseRms = (rmsDb / 10f).coerceIn(0.2f, 1f)
        val barHeights = listOf(
            0.4f * pulse1 * baseRms,
            0.8f * pulse2 * baseRms,
            1.0f * pulse1 * baseRms,
            0.6f * pulse2 * baseRms,
            0.9f * pulse1 * baseRms,
            0.5f * pulse2 * baseRms
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(24.dp)
        ) {
            barHeights.forEach { factor ->
                val h = (24 * factor.coerceIn(0.15f, 1f)).dp
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(h)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(BibliobfTeal, ElectricBlueGlow)
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun ImageLightboxModal(
    imageUri: String?,
    imageBase64: String?,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f)),
            contentAlignment = Alignment.Center
        ) {
            val gestureModifier = Modifier
                .fillMaxWidth(0.96f)
                .wrapContentHeight()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        if (scale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
                .clip(RoundedCornerShape(16.dp))

            if (imageUri != null) {
                val lightboxContext = LocalContext.current
                val lightboxModel = remember(imageUri) {
                    if (imageUri.startsWith("http", ignoreCase = true)) {
                        ImageRequest.Builder(lightboxContext)
                            .data(imageUri)
                            .addHeader("User-Agent", "BiblioBF-Educational-App/1.0 (https://bibliobf.com; contact@bibliobf.com)")
                            .crossfade(true)
                            .build()
                    } else {
                        imageUri
                    }
                }
                AsyncImage(
                    model = lightboxModel,
                    contentDescription = "Schéma ou photo agrandie",
                    modifier = gestureModifier,
                    contentScale = ContentScale.Fit
                )
            } else if (imageBase64 != null) {
                val bitmap = remember(imageBase64) {
                    try {
                        val bytes = Base64.decode(imageBase64, Base64.NO_WRAP)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (_: Exception) { null }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Schéma ou photo agrandie",
                        modifier = gestureModifier,
                        contentScale = ContentScale.Fit
                    )
                }
            }

            // Top action bar with Zoom reset indicator & Close button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (scale > 1.1f) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.ZoomOut,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Réinitialiser (${String.format(Locale.US, "%.1fx", scale)})",
                                fontSize = 12.sp,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.White.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "Pincez pour zoomer ou double-cliquez",
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Fermer",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

internal fun calculateContextualSuggestions(
    messages: List<ChatMessage>,
    userGrade: String,
    seed: Int = 0,
    userSeries: String = ""
): List<String> {
    val gLower = userGrade.trim().lowercase()
    val sLower = userSeries.trim().lowercase()

    val isTechOrPro = gLower.contains("bep") || gLower.contains("cap") ||
        gLower.contains("bac pro") || gLower.contains("technique") ||
        sLower.contains("f1") || sLower.contains("f2") || sLower.contains("f3") ||
        sLower.contains("f4") || sLower.contains("g1") || sLower.contains("g2") ||
        sLower.contains("technique") || sLower.contains("pro")
    val isBtsOrHigher = gLower.contains("bts") || gLower.contains("licence") || gLower.contains("université")
    val isCollege = gLower in listOf("6e", "5e", "4e", "3e") || gLower.contains("collège")
    val isTeacher = gLower.contains("enseignant") || gLower.contains("professeur")

    val examLabel = when {
        gLower.contains("bep") -> "BEP"
        gLower.contains("cap") -> "CAP"
        gLower.contains("bac pro") -> "Bac Pro"
        isTechOrPro -> "Bac Technique"
        isBtsOrHigher -> "BTS"
        gLower.contains("3e") -> "BEPC"
        isCollege -> "devoirs"
        else -> "BAC"
    }

    if (messages.size <= 1) {
        val pools = when {
            isTechOrPro -> listOf(
                listOf(
                    "Trouve-moi un cours ou une annale",
                    "Donne-moi des astuces pour réussir en TP et en atelier",
                    "Calculer P = U × I et rendement électrique",
                    "Règles du cartouche et dessin technique",
                    "Bilan, TVA et comptabilité analytique",
                    "Conseils pour réussir l'examen du $examLabel"
                ),
                listOf(
                    "Résoudre un exercice d'électrotechnique / atelier",
                    "Trigonométrie et géométrie appliquées aux chantiers",
                    "Rédiger un rapport de stage ou lettre pro",
                    "Lois de Kirchhoff et circuits série / parallèle",
                    "Créer mon planning de révision $examLabel"
                ),
                listOf(
                    "Calcul de couple, vitesse et puissance mécanique",
                    "Comprendre un dossier technique pas à pas",
                    "Vocabulaire technique essentiel en anglais",
                    "Équations et proportionnalité appliquée",
                    "Gérer son temps aux épreuves pratiques"
                )
            )
            isBtsOrHigher -> listOf(
                listOf(
                    "Chercher des annales et exercices",
                    "Astuces de révision et mémorisation efficace",
                    "Méthodologie de l'étude de cas ($examLabel)",
                    "Structurer un rapport de stage / mémoire",
                    "Stratégie de révision pour les partiels"
                ),
                listOf(
                    "Analyse quantitative et statistiques appliquées",
                    "Préparer la soutenance orale efficacement",
                    "Rédaction professionnelle en anglais",
                    "Planning de révisions intensives"
                )
            )
            isTeacher -> listOf(
                listOf(
                    "Générer une fiche de cours structurée",
                    "Créer un QCM d'évaluation pour ma classe",
                    "Chercher des annales dans la bibliothèque",
                    "Suggère des astuces méthodologiques de l'app",
                    "Idées d'activités pédagogiques en classe"
                )
            )
            isCollege -> listOf(
                listOf(
                    "Trouve-moi un cours ou une annale",
                    "Donne-moi des astuces de l'application pour bien réviser",
                    if (gLower.contains("3e") || gLower.contains("4e")) "Expliquer le théorème de Thalès & Pythagore" else "Maîtriser fractions, angles et périmètres",
                    "Comprendre les bases de Physique-Chimie",
                    "Rédiger une rédaction claire et sans fautes",
                    if (gLower.contains("3e")) "Conseils pour réussir le BEPC" else "Méthode pour réussir mes compositions"
                ),
                listOf(
                    "Découvrir l'organisation de la cellule (SVT)",
                    "Circuit électrique simple et intensité",
                    "Résoudre une équation du 1er degré pas à pas",
                    "Relief, climat et hydrographie du Burkina",
                    "Organiser mon planning de devoirs"
                )
            )
            else -> listOf( // Lycée Général (2nde, 1ère, Terminale)
                listOf(
                    "Trouve-moi un cours ou une annale",
                    "Quelles astuces de l'app pour mieux mémoriser ?",
                    "Dérivées, limites et étude de fonction",
                    "Équilibrer une réaction chimique et bilan molaire",
                    "Méthode de la dissertation / commentaire",
                    "Conseils pour viser une mention au BAC"
                ),
                listOf(
                    "Comprendre la génétique et l'ADN (SVT)",
                    "Appliquer les lois de Newton pas à pas",
                    "Calculer des probabilités et suites numériques",
                    "Enjeux contemporains et géographie du Burkina",
                    "Planning efficace jusqu'au Baccalauréat"
                )
            )
        }
        val positiveSeed = (seed % pools.size + pools.size) % pools.size
        return pools[positiveSeed]
    }

    val recentText = messages.takeLast(3).joinToString(" ") { it.text }.lowercase()
    val variant = (seed % 2 + 2) % 2

    return when {
        recentText.contains("math") || recentText.contains("pythagore") || recentText.contains("thales") ||
        recentText.contains("calcul") || recentText.contains("équation") || recentText.contains("fonction") ||
        recentText.contains("dérivé") || recentText.contains("probab") || recentText.contains("géométrie") -> {
            if (variant == 0) {
                listOf(
                    "Donne-moi un exemple résolu pas à pas",
                    "Propose-moi un exercice d'entraînement",
                    "Quel piège éviter sur ce chapitre ($examLabel) ?"
                )
            } else {
                listOf(
                    "Quelles sont les formules indispensables ?",
                    "Peux-tu réexpliquer cette étape plus simplement ?",
                    "Comment vérifier mon résultat facilement ?"
                )
            }
        }

        recentText.contains("svt") || recentText.contains("génétique") || recentText.contains("cellule") ||
        recentText.contains("immun") || recentText.contains("séisme") || recentText.contains("reproduction") -> {
            if (variant == 0) {
                listOf(
                    "Décris le mécanisme étape par étape",
                    "Propose un schéma annoté récapitulatif",
                    "Quelle question type d'examen porte sur ce sujet ?"
                )
            } else {
                listOf(
                    "Explique le rôle biologique concret",
                    "Quels sont les mots-clés exigés au corrigé ?",
                    "Quelle expérience met ce phénomène en évidence ?"
                )
            }
        }

        recentText.contains("physique") || recentText.contains("chimie") || recentText.contains("électricité") ||
        recentText.contains("newton") || recentText.contains("molaire") || recentText.contains("optique") -> {
            if (variant == 0) {
                listOf(
                    "Explique la formule avec ses unités (SI)",
                    "Comment poser correctement les calculs ?",
                    "Quel est le point clé à retenir pour le devoir ?"
                )
            } else {
                listOf(
                    "Donne-moi un protocole d'expérience type",
                    "Astuce pour convertir les unités sans erreur",
                    "Propose une application numérique pour m'exercer"
                )
            }
        }

        recentText.contains("fran") || recentText.contains("texte") || recentText.contains("dissertation") ||
        recentText.contains("commentaire") || recentText.contains("roman") || recentText.contains("auteur") ||
        recentText.contains("philo") || recentText.contains("citation") -> {
            if (variant == 0) {
                listOf(
                    "Comment rédiger une bonne accroche ?",
                    "Proposer des citations d'auteurs africains",
                    "Faire un plan détaillé (Thèse, Antithèse)"
                )
            } else {
                listOf(
                    "Peux-tu analyser ce passage clé ?",
                    "Quels procédés littéraires relever en priorité ?",
                    "Comment réussir la transition entre deux parties ?"
                )
            }
        }

        recentText.contains("histoire") || recentText.contains("géographie") || recentText.contains("burkina") ||
        recentText.contains("sankara") || recentText.contains("climat") || recentText.contains("relief") ||
        recentText.contains("afrique") || recentText.contains("décolonisation") -> {
            if (variant == 0) {
                listOf(
                    "Résumer les causes et conséquences",
                    "Expliquer le relief et le climat du Burkina",
                    "Poser une question de quiz pour vérifier mes connaissances"
                )
            } else {
                listOf(
                    "Quels repères spatiaux placer sur la carte ?",
                    "Quelles sont les dates clés à mémoriser ?",
                    "Plan type pour un sujet de bac sur ce thème"
                )
            }
        }

        recentText.contains("anglais") || recentText.contains("english") || recentText.contains("grammar") -> {
            if (variant == 0) {
                listOf(
                    "Donne-moi 3 phrases d'exemple en contexte",
                    "Comment éviter les faux amis courants ?",
                    "Astuce pour la rédaction en anglais"
                )
            } else {
                listOf(
                    "Explique la règle grammaticale simplement",
                    "Propose un exercice de traduction",
                    "Vocabulaire indispensable sur ce sujet"
                )
            }
        }

        else -> {
            if (variant == 0) {
                listOf(
                    "Peux-tu m'expliquer cela avec une analogie simple ?",
                    "Donne-moi un exemple concret d'application",
                    "Quels sont les points clés à retenir ?"
                )
            } else {
                listOf(
                    "Quels chapitres sont liés à ce sujet ?",
                    "Rédige un mémo synthétique à copier",
                    "Pose-moi une question pour voir si j'ai compris"
                )
            }
        }
    }
}

@Composable
private fun PastSessionCard(
    session: ChatSessionEntity,
    isCurrent: Boolean,
    isDark: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) {
            SlateBluePrimary.copy(alpha = if (isDark) 0.25f else 0.12f)
        } else {
            if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)
        },
        border = BorderStroke(
            1.dp,
            if (isCurrent) SlateBluePrimary else (if (isDark) Color(0x3338BDF8) else Color(0x15007AFF))
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelect() }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isCurrent) SlateBluePrimary.copy(alpha = 0.2f) else (if (isDark) Color(0x2238BDF8) else Color(0x15007AFF))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.ChatBubbleOutline,
                    contentDescription = null,
                    tint = if (isCurrent) SlateBluePrimary else (if (isDark) Color(0xFF38BDF8) else SlateBluePrimary),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = com.example.util.AiCorrectionPromptHelper.formatReadableText(
                            session.title.ifBlank { "Discussion sans titre" }
                        ),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SlateBluePrimary
                        ) {
                            Text(
                                text = "En cours",
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                if (session.previewText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = com.example.util.AiCorrectionPromptHelper.formatReadableText(session.previewText),
                        fontSize = 11.5.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatSessionTime(session.updatedAt),
                    fontSize = 10.sp,
                    color = if (isDark) DarkTextSecondary.copy(alpha = 0.7f) else LightTextSecondary.copy(alpha = 0.7f)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Supprimer cette discussion",
                    tint = Color(0xFFEF4444).copy(alpha = 0.7f),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

private fun formatSessionTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    val oneDay = 24 * 60 * 60 * 1000L
    val sdfTime = SimpleDateFormat("HH:mm", Locale.FRENCH)
    val sdfDate = SimpleDateFormat("dd MMM yyyy 'à' HH:mm", Locale.FRENCH)
    val sdfDay = SimpleDateFormat("dd/MM/yyyy", Locale.FRENCH)

    val todayStr = sdfDay.format(Date(now))
    val msgDayStr = sdfDay.format(Date(timestamp))

    return when {
        todayStr == msgDayStr -> "Aujourd'hui à ${sdfTime.format(Date(timestamp))}"
        diff < 2 * oneDay -> "Hier à ${sdfTime.format(Date(timestamp))}"
        else -> sdfDate.format(Date(timestamp))
    }
}

@Composable
private fun StructuredChatBubble(
    message: ChatMessage,
    isDark: Boolean,
    isSpeaking: Boolean = false,
    onSpeakToggle: () -> Unit = {},
    onCopy: () -> Unit,
    onReport: () -> Unit,
    onImageClick: (String?, String?) -> Unit,
    docsById: Map<String, DocumentEntity> = emptyMap(),
    astucesById: Map<String, AstuceEntity> = emptyMap(),
    repository: BibliobfRepository? = null,
    onOpenDocument: (String) -> Unit = {},
    onReadDocument: (String) -> Unit = {},
    onOpenAstuce: (AstuceEntity) -> Unit = {},
    canShowContinue: Boolean = false,
    isExplicitImageRequest: Boolean = false,
    onContinueResponse: (() -> Unit)? = null
) {
    val parsedDocAction = remember(message.isUser, message.text) {
        if (message.isUser) com.example.util.AiCorrectionPromptHelper.parseDocAction(message.text) else null
    }
    if (parsedDocAction != null) {
        val actionDoc = parsedDocAction.docId?.let { docsById[it] }
        val actionLabel = com.example.util.AiCorrectionPromptHelper.displayLabelForAction(parsedDocAction.kind)
        val displayTitle = actionDoc?.let {
            com.example.util.PdfStorageManager.formatDisplayTitle(it).ifBlank { it.title }
        } ?: parsedDocAction.docTitle.ifBlank { "Document sélectionné" }
        val badgeColor = when (parsedDocAction.kind) {
            com.example.util.AiCorrectionPromptHelper.DocActionKind.CORRIGE -> Color(0xFF0284C7)
            com.example.util.AiCorrectionPromptHelper.DocActionKind.RESUME -> Color(0xFF7C3AED)
            com.example.util.AiCorrectionPromptHelper.DocActionKind.EXPLAIN -> AcademicBluePrimary
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(min = 200.dp, max = 320.dp)
                    .clickable(enabled = actionDoc != null) {
                        actionDoc?.let { onOpenDocument(it.id) }
                    }
                    .testTag("ai_doc_action_card"),
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.38f)),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val thumbUrl = actionDoc?.coverUrl?.takeIf { it.isNotBlank() }
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = displayTitle,
                            modifier = Modifier
                                .size(width = 46.dp, height = 58.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Description,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = actionLabel,
                                color = badgeColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = displayTitle,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            actionDoc?.subject?.takeIf { it.isNotBlank() },
                            actionDoc?.gradeLevel?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = meta,
                                fontSize = 11.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        if (!message.isUser) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(BibliobfTeal, BibliobfBluePrimary)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.SmartToy,
                    contentDescription = "Assistant IA",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Surface(
            modifier = Modifier.widthIn(min = 40.dp, max = 560.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (message.isUser) 16.dp else 4.dp,
                bottomEnd = if (message.isUser) 4.dp else 16.dp
            ),
            color = if (message.isUser) {
                SlateBluePrimary
            } else {
                if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF)
            },
            border = if (!message.isUser) {
                BorderStroke(1.dp, if (isDark) Color(0x3338BDF8) else Color(0x20007AFF))
            } else null,
            shadowElevation = if (message.isUser) 2.dp else 2.5.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                // USER ATTACHED IMAGE PREVIEW IN BUBBLE
                if (message.isUser && (message.imageUri != null || message.imageBase64 != null)) {
                    var uriLoadFailed by remember(message.imageUri) { mutableStateOf(false) }
                    val imageModifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable {
                            onImageClick(
                                if (uriLoadFailed) null else message.imageUri,
                                message.imageBase64
                            )
                        }

                    if (message.imageUri != null && !uriLoadFailed) {
                        AsyncImage(
                            model = message.imageUri,
                            contentDescription = "Photo jointe (cliquer pour agrandir)",
                            modifier = imageModifier,
                            contentScale = ContentScale.Crop,
                            onError = {
                                if (message.imageBase64 != null) {
                                    uriLoadFailed = true
                                }
                            }
                        )
                    } else if (message.imageBase64 != null) {
                        val bitmap = remember(message.imageBase64) {
                            try {
                                val bytes = Base64.decode(message.imageBase64, Base64.NO_WRAP)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            } catch (_: Exception) { null }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Photo jointe (cliquer pour agrandir)",
                                modifier = imageModifier,
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                SelectionContainer {
                    if (message.isUser) {
                        Text(
                            text = com.example.util.AiCorrectionPromptHelper.formatReadableText(message.text),
                            fontSize = 14.sp,
                            color = Color.White,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        RichAiTextContent(
                            rawText = message.text,
                            isDark = isDark,
                            isExplicitImageRequest = isExplicitImageRequest,
                            onImageClick = { url -> onImageClick(url, null) },
                            docsById = docsById,
                            astucesById = astucesById,
                            repository = repository,
                            onOpenDocument = onOpenDocument,
                            onReadDocument = onReadDocument,
                            onOpenAstuce = onOpenAstuce
                        )
                    }
                }

                // Petit bouton continuer discret (affiché uniquement sur la dernière réponse si elle a été coupée)
                if (!message.isUser && !message.isStreaming && canShowContinue && onContinueResponse != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            onClick = onContinueResponse,
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color(0xFF0F2642) else Color(0xFFE0F2FE),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF0284C7) else Color(0xFF38BDF8)),
                            shadowElevation = 1.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "Continuer",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
                                )
                            }
                        }
                    }
                }

                if (!message.isUser && message.text.length > 25) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onSpeakToggle,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.VolumeUp,
                                contentDescription = if (isSpeaking) "Arrêter la lecture" else "Écouter la réponse",
                                tint = if (isSpeaking) Color(0xFF10B981) else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        IconButton(
                            onClick = onReport,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Flag,
                                contentDescription = "Signaler cette réponse",
                                tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = "Copier la réponse",
                                tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PedagogicalImageCard(
    title: String,
    imageUrl: String,
    isDark: Boolean,
    candidateUrls: List<String> = emptyList(),
    isExplicitRequest: Boolean = false,
    onClick: (String) -> Unit
) {
    val initialUrls = remember(imageUrl, candidateUrls) {
        (listOf(imageUrl) + candidateUrls).filter { it.isNotBlank() }.distinct()
    }
    if (initialUrls.isEmpty()) return

    // 1. If this matches an educational diagram (Thalès, Pythagore, Dessin technique, Circuit...), render instant vector canvas!
    val detectedDiagram = remember(title, imageUrl) {
        EducationalDiagramDetector.detect("$title $imageUrl")
    }
    if (detectedDiagram != null) {
        EducationalDiagramCard(
            diagramType = detectedDiagram,
            customTitle = title,
            isDark = isDark
        )
        return
    }

    // 2. Multi-candidate photo rendering: automatically falls back across verified candidates if one host fails.
    var extraUrls by remember(initialUrls) { mutableStateOf<List<String>>(emptyList()) }
    val allUrls = remember(initialUrls, extraUrls) { (initialUrls + extraUrls).distinct() }
    var currentIdx by remember(initialUrls) { mutableIntStateOf(0) }
    var needsExtraSearch by remember(initialUrls) { mutableStateOf(false) }
    var allFailed by remember(initialUrls) { mutableStateOf(false) }
    var isLoaded by remember(initialUrls) { mutableStateOf(false) }

    LaunchedEffect(needsExtraSearch) {
        if (needsExtraSearch && isExplicitRequest) {
            val fresh = com.example.util.EducationalImageHelper.resolveImageCandidates(title, relentless = true)
            val unseen = fresh.filter { it !in allUrls }
            if (unseen.isNotEmpty()) {
                extraUrls = extraUrls + unseen
                currentIdx++
            } else {
                allFailed = true
            }
            needsExtraSearch = false
        }
    }

    if (allFailed) {
        return
    }

    val activeUrl = allUrls.getOrNull(currentIdx)
    if (activeUrl.isNullOrBlank()) return

    val context = LocalContext.current
    val imageRequest = remember(activeUrl) {
        val isGoogleOrBing = activeUrl.contains("gstatic.com") || activeUrl.contains("bing.net")
        ImageRequest.Builder(context)
            .data(activeUrl)
            .addHeader(
                "User-Agent",
                if (isGoogleOrBing) {
                    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                } else {
                    "BiblioBF-Educational-App/1.0 (https://bibliobf.com; contact@bibliobf.com)"
                }
            )
            .addHeader("Accept", "image/webp,image/png,image/jpeg,image/*,*/*;q=0.8")
            .crossfade(true)
            .build()
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
        border = if (isLoaded || isExplicitRequest) {
            BorderStroke(1.dp, if (isDark) Color(0xFF38BDF8).copy(alpha = 0.35f) else Color(0xFFBFDBFE))
        } else null,
        shadowElevation = if (isLoaded) 2.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (isLoaded || isExplicitRequest) 6.dp else 0.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = isLoaded) { onClick(activeUrl) }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (isLoaded) 160.dp else 1.dp, max = 340.dp)
                    .background(
                        if (isLoaded || isExplicitRequest) {
                            if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
                        } else Color.Transparent
                    ),
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = imageRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    loading = {
                        if (isExplicitRequest) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp,
                                    color = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                                )
                            }
                        } else {
                            // Zero-footprint loading for illustrative images so text appears instantly without lag
                            Spacer(modifier = Modifier.height(1.dp))
                        }
                    },
                    onSuccess = {
                        isLoaded = true
                    },
                    onError = {
                        if (currentIdx + 1 < allUrls.size) {
                            currentIdx++
                        } else if (isExplicitRequest && extraUrls.isEmpty() && !needsExtraSearch) {
                            needsExtraSearch = true
                        } else {
                            allFailed = true
                        }
                    }
                )
            }
            if (isLoaded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isDark) Color(0xFF1E232E) else Color(0xFFF1F5F9))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.ZoomIn,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = title.ifBlank { "Illustration (Toucher pour agrandir)" },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Agrandir",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                    )
                }
            }
        }
    }
}

@Composable
private fun VerifiedWikimediaCard(
    query: String,
    title: String,
    isDark: Boolean,
    isExplicitRequest: Boolean = false,
    onClick: (String) -> Unit
) {
    var retryTick by remember(query) { mutableIntStateOf(0) }
    var candidateUrls by remember(query) { mutableStateOf<List<String>>(emptyList()) }
    var isResolving by remember(query) { mutableStateOf(true) }

    LaunchedEffect(query, isExplicitRequest, retryTick) {
        isResolving = true
        val resolved = if (isExplicitRequest) {
            var list = com.example.util.EducationalImageHelper.resolveImageCandidates(query, relentless = true)
            if (list.isEmpty()) {
                delay(350)
                list = com.example.util.EducationalImageHelper.resolveImageCandidates(query, relentless = true)
            }
            list
        } else {
            // Illustrative photo: fast background lookup, never blocks/slows text display
            kotlinx.coroutines.withTimeoutOrNull(2500L) {
                com.example.util.EducationalImageHelper.resolveImageCandidates(query, relentless = false)
            }.orEmpty()
        }
        candidateUrls = resolved
        isResolving = false
    }

    if (candidateUrls.isNotEmpty()) {
        PedagogicalImageCard(
            title = title,
            imageUrl = candidateUrls.first(),
            candidateUrls = candidateUrls,
            isExplicitRequest = isExplicitRequest,
            isDark = isDark,
            onClick = { loadedUrl -> onClick(loadedUrl) }
        )
    } else if (isResolving && isExplicitRequest) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isDark) Color(0x1838BDF8) else Color(0x120284C7)),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Recherche sur Google Images...",
                    fontSize = 11.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                )
            }
        }
    } else if (!isResolving) {
        val detected = EducationalDiagramDetector.detect(query) ?: EducationalDiagramDetector.detect(title)
        if (detected != null) {
            EducationalDiagramCard(diagramType = detected, customTitle = title, isDark = isDark)
        } else if (isExplicitRequest) {
            // Relentless user retry option without ever showing a false internet error
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0x1A38BDF8) else Color(0x120284C7),
                border = BorderStroke(1.dp, if (isDark) Color(0x4438BDF8) else Color(0x440284C7)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { retryTick++ }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Relancer la recherche d'image",
                        tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Image introuvable pour « $title » — Toucher pour relancer",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) Color(0xFFBAE6FD) else Color(0xFF0369A1)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiDocumentThumbnailView(
    document: DocumentEntity,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var currentBitmap by remember(document.id) {
        mutableStateOf(PdfThumbnailHelper.getFromMemory(document.id))
    }
    val initialLocalThumb = remember(document.id) {
        PdfThumbnailHelper.getLocalCoverFile(context, document.id)
    }

    val firstScannedImage = remember(document.id, document.imageUrisJson) {
        val raw = document.imageUrisJson?.trim() ?: ""
        if (raw.startsWith("[")) {
            try {
                val arr = org.json.JSONArray(raw)
                if (arr.length() > 0) arr.optString(0)?.takeIf { it.isNotBlank() } else null
            } catch (_: Exception) {
                null
            }
        } else null
    }

    val directCoilUrl = remember(document.id, document.coverUrl, firstScannedImage) {
        val candidate = document.coverUrl?.trim().takeIf { !it.isNullOrBlank() } ?: firstScannedImage?.trim()
        candidate?.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true) ||
                (it.startsWith("/") && File(it).exists())
        }
    }
    var isResolvingLocal by remember(document.id) {
        mutableStateOf(currentBitmap == null && initialLocalThumb == null && directCoilUrl == null)
    }
    var coilFailed by remember(document.id, directCoilUrl) { mutableStateOf(false) }

    LaunchedEffect(document.id, document.coverUrl, document.pdfUrl, document.imageUrisJson) {
        if (currentBitmap != null) return@LaunchedEffect
        if (initialLocalThumb != null || directCoilUrl == null) {
            val bmp = withContext(Dispatchers.IO) {
                PdfThumbnailHelper.loadCoverBitmapOrCreate(context, document)
            }
            if (bmp != null) {
                currentBitmap = bmp
            }
            isResolvingLocal = false
        } else {
            withContext(Dispatchers.IO) {
                PdfThumbnailHelper.ensureCoverDownloadedAndSaved(context, document)
            }
        }
    }

    val isScanned = !document.imageUrisJson.isNullOrBlank() || document.id.startsWith("doc_scan_")

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isDark) Color(0xFF0F172A) else Color(0xFFF1F5F9))
            .border(
                1.dp,
                if (isDark) Color(0x3338BDF8) else Color(0x220F172A),
                RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        val activeBmp = currentBitmap
        when {
            activeBmp != null -> {
                Image(
                    bitmap = activeBmp.asImageBitmap(),
                    contentDescription = "Miniature de ${document.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            directCoilUrl != null && !coilFailed -> {
                val request = remember(document.id, directCoilUrl) {
                    coil.request.ImageRequest.Builder(context)
                        .data(directCoilUrl)
                        .memoryCacheKey("cover_${document.id.trim()}")
                        .diskCacheKey("cover_${document.id.trim()}")
                        .crossfade(160)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = "Miniature de ${document.title}",
                    contentScale = ContentScale.Crop,
                    onError = { coilFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
            isResolvingLocal -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(com.example.ui.components.rememberShimmerBrush(isDark))
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                if (isDark) listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                                else listOf(Color(0xFFE0F2FE), Color(0xFFF8FAFC))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isScanned) Icons.Filled.Collections else Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            tint = if (isScanned) BibliobfTeal else Color(0xFFDC2626),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = document.docType.ifBlank { "PDF" },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Format badge in bottom-start corner
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp),
            shape = RoundedCornerShape(4.dp),
            color = if (isScanned) BibliobfTeal.copy(alpha = 0.9f) else Color(0xFFDC2626).copy(alpha = 0.9f)
        ) {
            Text(
                text = if (isScanned) "SCAN" else "PDF",
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun AiSuggestedDocumentCard(
    docId: String,
    docsById: Map<String, DocumentEntity>,
    repository: BibliobfRepository?,
    isDark: Boolean,
    onOpenDocument: (String) -> Unit,
    onReadDocument: (String) -> Unit
) {
    var resolvedDoc by remember(docId, docsById[docId]) {
        mutableStateOf(docsById[docId])
    }
    var lookupFinished by remember(docId) { mutableStateOf(docsById[docId] != null) }

    LaunchedEffect(docId, docsById[docId]) {
        val fromMap = docsById[docId]
        if (fromMap != null) {
            resolvedDoc = fromMap
            lookupFinished = true
        } else if (repository != null) {
            val direct = withContext(Dispatchers.IO) {
                repository.getDocumentByIdDirect(docId)
            }
            resolvedDoc = direct
            lookupFinished = true
        } else {
            lookupFinished = true
        }
    }

    val doc = resolvedDoc
    if (doc == null) {
        if (!lookupFinished) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(72.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = SlateBluePrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Chargement du document...",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, if (isDark) Color(0x4438BDF8) else Color(0xFFCBD5E1)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpenDocument(doc.id) }
            .testTag("ai_doc_card_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiDocumentThumbnailView(
                document = doc,
                isDark = isDark,
                modifier = Modifier.size(width = 70.dp, height = 94.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = com.example.util.PdfStorageManager.formatDisplayTitle(doc.title),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) Color.White else Color(0xFF0F172A),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SlateBluePrimary.copy(alpha = if (isDark) 0.25f else 0.12f)
                    ) {
                        Text(
                            text = com.example.util.GradeMatcher.formatCompactGradeBadge(doc.gradeLevel),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF7DD3FC) else SlateBluePrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 115.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BibliobfTeal.copy(alpha = if (isDark) 0.22f else 0.12f)
                    ) {
                        Text(
                            text = doc.subject,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFF5EEAD4) else BibliobfTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 110.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "${doc.docType} • ${doc.year} • ${doc.pageCount} p.",
                    fontSize = 11.sp,
                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { onReadDocument(doc.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = SlateBluePrimary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .testTag("ai_doc_consult_${doc.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = "Consulter le document",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Consulter",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Surface(
                        onClick = { onOpenDocument(doc.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0).copy(alpha = 0.7f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .testTag("ai_doc_detail_${doc.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "Fiche du document",
                                tint = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Fiche",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFFE2E8F0) else Color(0xFF334155)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiSuggestedAstuceCard(
    astuceId: String,
    astucesById: Map<String, AstuceEntity>,
    isDark: Boolean,
    onOpenAstuce: (AstuceEntity) -> Unit
) {
    val astuce = remember(astuceId, astucesById) {
        astucesById[astuceId]
            ?: AstucesCatalogSeeder.getAllBuiltinAstuces().firstOrNull { it.id == astuceId }
    } ?: return

    val categoryMeta = remember(astuce.category) {
        com.example.data.seed.AstucesCategories.findMeta(astuce.category)
    }
    val accentColor = remember(categoryMeta) {
        Color(categoryMeta?.accentHex ?: 0xFF0284C7L)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isDark) 0.45f else 0.30f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpenAstuce(astuce) }
            .testTag("ai_astuce_card_${astuce.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AstuceCardThumbnail(
                thumbnailUri = astuce.thumbnailUri,
                categoryColor = accentColor,
                contentDescription = "Miniature de l'astuce ${astuce.title}",
                modifier = Modifier.size(76.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accentColor.copy(alpha = if (isDark) 0.25f else 0.14f)
                    ) {
                        Text(
                            text = categoryMeta?.shortTitle ?: astuce.category,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFFBAE6FD) else accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 130.dp)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${astuce.readingTimeMinutes} min",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = astuce.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) Color.White else Color(0xFF0F172A),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = astuce.subtitle.ifBlank { astuce.contentSummary },
                    fontSize = 11.5.sp,
                    color = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 15.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = astuce.gradeLevel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        onClick = { onOpenAstuce(astuce) },
                        shape = RoundedCornerShape(10.dp),
                        color = accentColor,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 36.dp)
                            .testTag("ai_astuce_open_${astuce.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = "Ouvrir l'astuce",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Lire l'astuce",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RichAiTextContent(
    rawText: String,
    isDark: Boolean,
    isExplicitImageRequest: Boolean = false,
    onImageClick: (String) -> Unit = {},
    docsById: Map<String, DocumentEntity> = emptyMap(),
    astucesById: Map<String, AstuceEntity> = emptyMap(),
    repository: BibliobfRepository? = null,
    onOpenDocument: (String) -> Unit = {},
    onReadDocument: (String) -> Unit = {},
    onOpenAstuce: (AstuceEntity) -> Unit = {}
) {
    // 1. Clean markdown formulas and extract/clean markdown images or truncated/raw Pollinations/Wikimedia URLs
    val cleanText = remember(rawText) {
        var text = rawText
            .replace("$$", "")
            .replace("$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")

        // Normalize truncated or raw markdown images
        val unclosedImgRegex = Regex("""!\[(.*?)\]\((https?://[^\s\)]+)$""")
        text = unclosedImgRegex.replace(text) { match ->
            val alt = match.groupValues[1]
            val url = match.groupValues[2].trimEnd()
            "![${if (alt.isBlank()) "Illustration pédagogique" else alt}]($url)"
        }

        // Convert standalone raw image URLs into full markdown image tags
        val rawUrlRegex = Regex("""(?<!\()(https?://[^\s\)]+\.(?:jpg|jpeg|png|webp|gif)(?:\?[^\s\)]*)?)""", RegexOption.IGNORE_CASE)
        text = rawUrlRegex.replace(text) { match ->
            val url = match.groupValues[1]
            "\n![Illustration pédagogique]($url)\n"
        }

        text
    }

    val hasExplicitImageTag = remember(cleanText) {
        cleanText.contains("[IMAGE_SEARCH:") || cleanText.contains("![")
    }

    val lines = remember(cleanText) { cleanText.lines() }
    val titleColor = if (isDark) Color(0xFF38BDF8) else SlateBluePrimary
    val formulaColor = if (isDark) Color(0xFF67E8F9) else AcademicBluePrimary
    val textColor = if (isDark) DarkTextPrimary else LightTextPrimary

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()

            if (line.isBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                i++
                continue
            }

            // 0. Hide incomplete structured tags while streaming tokens arrive
            val isIncompleteTag = (line.startsWith("[DOC_CARD:") ||
                line.startsWith("[ASTUCE_CARD:") ||
                line.startsWith("[IMAGE_SEARCH:") ||
                line.startsWith("[DIAGRAM:")) && !line.contains("]")
            if (isIncompleteTag) {
                i++
                continue
            }

            // 1. BiblioBF Suggested Document Card with Thumbnail: [DOC_CARD:docId]
            val docCardRegex = Regex("""\[DOC_CARD:([^:\]\s]+)(?::[^\]]*)?\]""")
            val docMatch = docCardRegex.find(line)
            if (docMatch != null) {
                val targetDocId = docMatch.groupValues[1].trim()
                val beforeDoc = line.substring(0, docMatch.range.first).trim()
                val afterDoc = line.substring(docMatch.range.last + 1).trim()
                if (beforeDoc.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(beforeDoc),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }
                AiSuggestedDocumentCard(
                    docId = targetDocId,
                    docsById = docsById,
                    repository = repository,
                    isDark = isDark,
                    onOpenDocument = onOpenDocument,
                    onReadDocument = onReadDocument
                )
                if (afterDoc.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(afterDoc),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }
                i++
                continue
            }

            // 1b. BiblioBF Suggested Astuce Card with Thumbnail: [ASTUCE_CARD:astuceId]
            val astuceCardRegex = Regex("""\[ASTUCE_CARD:([^:\]\s]+)(?::[^\]]*)?\]""")
            val astuceMatch = astuceCardRegex.find(line)
            if (astuceMatch != null) {
                val targetAstuceId = astuceMatch.groupValues[1].trim()
                val beforeAstuce = line.substring(0, astuceMatch.range.first).trim()
                val afterAstuce = line.substring(astuceMatch.range.last + 1).trim()
                if (beforeAstuce.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(beforeAstuce),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }
                AiSuggestedAstuceCard(
                    astuceId = targetAstuceId,
                    astucesById = astucesById,
                    isDark = isDark,
                    onOpenAstuce = onOpenAstuce
                )
                if (afterAstuce.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(afterAstuce),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }
                i++
                continue
            }

            // 2. Interactive Vector Educational Diagram: [DIAGRAM:type:title]
            val diagramRegex = Regex("""\[DIAGRAM:([a-zA-Z0-9_]+)(?::([^\]]+))?\]""")
            val diagMatch = diagramRegex.find(line)
            if (diagMatch != null) {
                val rawType = diagMatch.groupValues[1]
                val customTitle = diagMatch.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
                val detectedType = when (rawType.lowercase()) {
                    "thales", "thales_theorem" -> EducationalDiagramType.THALES
                    "pythagoras", "pythagore" -> EducationalDiagramType.PYTHAGORAS
                    "technical_drawing", "dessin_technique", "cartouche", "format_a4" -> EducationalDiagramType.TECHNICAL_DRAWING
                    "electric_circuit", "circuit" -> EducationalDiagramType.ELECTRIC_CIRCUIT
                    "optics", "lentille" -> EducationalDiagramType.OPTICS
                    "cartesian_grid", "repere", "repère" -> EducationalDiagramType.CARTESIAN_GRID
                    else -> EducationalDiagramDetector.detect(rawType) ?: EducationalDiagramType.THALES
                }
                EducationalDiagramCard(
                    diagramType = detectedType,
                    customTitle = customTitle,
                    isDark = isDark
                )
                i++
                continue
            }

            // 3. Verified Image Search: [IMAGE_SEARCH:query:title] (shown ONLY on explicit user image requests)
            val imgSearchRegex = Regex("""\[IMAGE_SEARCH:([^:\]]+)(?::([^\]]+))?\]""")
            val searchMatch = imgSearchRegex.find(line)
            if (searchMatch != null) {
                if (isExplicitImageRequest) {
                    val query = searchMatch.groupValues[1]
                    val customTitle = searchMatch.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() } ?: query
                    VerifiedWikimediaCard(
                        query = query,
                        title = customTitle,
                        isDark = isDark,
                        isExplicitRequest = true,
                        onClick = { url -> onImageClick(url) }
                    )
                }
                i++
                continue
            }

            // 3b. Markdown Pedagogical Image detection: ![alt](url) (shown ONLY on explicit user image requests)
            val imgRegex = Regex("""!\[(.*?)\]\((https?://[^\)]+)\)""")
            val imgMatch = imgRegex.find(line)
            if (imgMatch != null) {
                val alt = imgMatch.groupValues[1]
                val url = imgMatch.groupValues[2].trim()
                val before = line.substring(0, imgMatch.range.first).trim()
                val after = line.substring(imgMatch.range.last + 1).trim()
                if (before.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(before),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }

                if (isExplicitImageRequest) {
                    val detectedDiag = EducationalDiagramDetector.detect("$alt $url")
                    if (detectedDiag != null) {
                        EducationalDiagramCard(
                            diagramType = detectedDiag,
                            customTitle = if (alt.isNotBlank()) alt else detectedDiag.title,
                            isDark = isDark
                        )
                    } else {
                        PedagogicalImageCard(
                            title = if (alt.isBlank()) "Illustration" else alt,
                            imageUrl = url,
                            isExplicitRequest = true,
                            isDark = isDark,
                            onClick = { loadedUrl -> onImageClick(loadedUrl) }
                        )
                    }
                }

                if (after.isNotBlank()) {
                    Text(
                        text = buildAnnotatedText(after),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                }
                i++
                continue
            }

            val isFormula = (line.startsWith("Formule", ignoreCase = true) ||
                    line.startsWith("Équation", ignoreCase = true) ||
                    line.startsWith("Equation", ignoreCase = true) ||
                    line.matches(Regex("""^(\*\*)?([A-Za-zΔπθλσμΩ\(\)]+\s*[\(\[A-Za-z0-9\s,\)\]]*\s*=\s*.+)(\*\*)?""")) ||
                    (line.contains("=") && line.any { it in listOf('²', '³', '√', 'Δ', 'π', '×', '÷', '±', '∫', '∑') })) &&
                    line.length < 120

            when {
                isFormula -> {
                    val cleanFormula = line.replace("**", "").trim()
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0xFF0F2238) else Color(0xFFE0F2FE),
                        border = BorderStroke(1.2.dp, if (isDark) Color(0xFF0EA5E9) else Color(0xFF7DD3FC)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Functions,
                                contentDescription = "Formule",
                                tint = formulaColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = cleanFormula,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isDark) Color.White else Color(0xFF0369A1),
                                letterSpacing = 0.5.sp,
                                lineHeight = 24.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                line.startsWith("### ") -> {
                    val heading = line.removePrefix("### ").trim()
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildAnnotatedText(heading),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        lineHeight = 20.sp
                    )
                }
                line.startsWith("## ") -> {
                    val heading = line.removePrefix("## ").trim()
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 3.dp, height = 14.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(titleColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = buildAnnotatedText(heading),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = titleColor,
                            lineHeight = 22.sp
                        )
                    }
                }
                line.startsWith("# ") -> {
                    val heading = line.removePrefix("# ").trim()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = buildAnnotatedText(heading),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = titleColor,
                        lineHeight = 23.sp
                    )
                }

                line.startsWith("**") && (line.endsWith("**") || line.endsWith(":**") || line.endsWith(": **")) -> {
                    val titleClean = line.replace("**", "").trim()
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 3.dp, height = 13.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(titleColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = titleClean,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = titleColor,
                            lineHeight = 21.sp
                        )
                    }
                }

                line.startsWith("• ") || line.startsWith("- ") || (line.startsWith("* ") && !line.startsWith("**")) -> {
                    val bulletText = line.substring(2).trim()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = titleColor,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(
                            text = buildAnnotatedText(bulletText),
                            fontSize = 13.5.sp,
                            color = textColor,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Regex("""^(\d+)[\.\)]\s*(.+)""").matches(line) -> {
                    val match = Regex("""^(\d+)[\.\)]\s*(.+)""").find(line)
                    val num = match?.groupValues?.getOrNull(1) ?: "1"
                    val content = match?.groupValues?.getOrNull(2) ?: line
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = titleColor.copy(alpha = 0.14f),
                            modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                        ) {
                            Text(
                                text = "$num.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Black,
                                color = titleColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = buildAnnotatedText(content),
                            fontSize = 13.5.sp,
                            color = textColor,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                else -> {
                    Text(
                        text = buildAnnotatedText(line),
                        fontSize = 13.5.sp,
                        color = textColor,
                        lineHeight = 21.sp
                    )
                    // Safety net: ONLY trigger image lookup if user explicitly requested an image
                    if (isExplicitImageRequest && !hasExplicitImageTag && !rawText.endsWith("▌")) {
                        val photoLineMatch = Regex(
                            """^(?:voici\s+(?:une\s+)?(?:photo|image|illustration|portrait)\s+(?:de|d'|du|des)\s+|here\s+is\s+(?:a\s+)?(?:photo|picture|image)\s+of\s+)(.+?)[:.!]*$""",
                            RegexOption.IGNORE_CASE
                        ).find(line.replace("**", "").trim())
                        val subjectQuery = photoLineMatch?.groupValues?.getOrNull(1)?.trim()
                        if (!subjectQuery.isNullOrBlank() && subjectQuery.length in 2..80) {
                            VerifiedWikimediaCard(
                                query = subjectQuery,
                                title = subjectQuery,
                                isDark = isDark,
                                isExplicitRequest = true,
                                onClick = { url -> onImageClick(url) }
                            )
                        }
                    }
                }
            }
            i++
        }
    }
}

/**
 * Only query the BiblioBF library catalog when the student explicitly asks for
 * documents/subjects/books/resources OR asks for study advice requesting materials.
 * Never trigger on ordinary questions, corrections, explanations, or generic words like "donne"/"montre"/"cours".
 */
private fun shouldQueryLibraryCatalogForAi(query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isBlank()) return false
    if (com.example.util.AiCorrectionPromptHelper.isFullCorrectionRequest(q)) return false

    val explicitCatalogIntents = listOf(
        "bibliothèque", "bibliotheque", "catalogue",
        "quel document", "quels documents", "des documents", "un document",
        "trouve-moi un", "trouve moi un", "trouve-moi des", "trouve moi des",
        "cherche un ", "cherche des ", "je cherche un", "je cherche des",
        "propose-moi un", "propose moi un", "propose-moi des", "propose moi des",
        "suggère-moi", "suggere-moi", "suggère moi", "suggere moi",
        "recommande-moi", "recommande moi", "recommande un", "recommande des",
        "quel livre", "quels livres", "un livre sur", "des livres", "un roman", "des romans",
        "quels sujets", "quel sujet", "des sujets", "un sujet d", "des annales", "une annale",
        "un pdf", "des pdf", "documents disponibles", "sujets disponibles", "exercices disponibles",
        "fiches disponibles", "à télécharger", "a telecharger",
        "où trouver", "ou trouver", "as-tu un ", "as-tu des ", "y a-t-il un ", "y a-t-il des "
    )
    if (explicitCatalogIntents.any { q.contains(it) }) return true

    val asksAdvice = listOf("conseil", "conseils", "comment réviser", "comment reviser", "comment préparer", "comment preparer", "par où commencer", "par ou commencer")
        .any { q.contains(it) }
    val mentionsResourceType = listOf("sujet", "annale", "livre", "fiche", "document", "exercice", "pdf", "cours")
        .any { q.contains(it) }
    return asksAdvice && mentionsResourceType
}

private fun stripUnsolicitedDocCardTags(text: String): String {
    if (!text.contains("[DOC_CARD:")) return text
    return text
        .replace(Regex("""\[DOC_CARD:[^\]]+\]"""), "")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()
}

private fun shouldQueryAstucesCatalogForAi(query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isBlank()) return false
    if (com.example.util.AiCorrectionPromptHelper.isFullCorrectionRequest(q)) return false
    val astuceKeywords = listOf(
        "astuce", "astuces", "conseil", "conseils", "méthode", "methode",
        "mémoriser", "memoriser", "pomodoro", "organisation", "planning",
        "concentration", "procrastin", "orientation"
    )
    return astuceKeywords.any { q.contains(it) }
}

private fun buildAnnotatedText(rawText: String): AnnotatedString {
    val builder = AnnotatedString.Builder()
    val parts = rawText.split("**")

    for (i in parts.indices) {
        val part = parts[i]
        if (i % 2 == 1) {
            builder.pushStyle(
                androidx.compose.ui.text.SpanStyle(
                    fontWeight = FontWeight.ExtraBold
                )
            )
            builder.append(part)
            builder.pop()
        } else {
            builder.append(part)
        }
    }
    return builder.toAnnotatedString()
}

private fun buildPersonalizedWelcomeMessage(
    userName: String,
    userGrade: String,
    user: UserEntity?,
    userStats: UserStats?,
    studyStats: StudyStatsEntity?,
    lastReadDoc: DocumentEntity?,
    activeDocument: DocumentEntity?,
    languageCode: String,
    seed: Int
): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val preferredList = user?.preferredSubjects
        ?.split(",", ";", "/")
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    if (languageCode.equals("en", ignoreCase = true)) {
        val timeGreeting = when (hour) {
            in 5..11 -> "Good morning $userName"
            in 12..17 -> "Good afternoon $userName"
            in 18..21 -> "Good evening $userName"
            else -> "Good evening $userName"
        }
        if (activeDocument != null) {
            return "$timeGreeting! I have « ${activeDocument.title} » open with you. Would you like a summary, a clear explanation, or help solving an exercise?"
        }
        if (lastReadDoc != null && seed % 2 == 0) {
            return "$timeGreeting! How did « ${lastReadDoc.title} » go? Want to pick up where you left off or ask me something new?"
        }
        val enPrompts = listOf(
            "How are your studies going today? Ask me anything you need help with.",
            "What would you like to work on right now? I'm here to help step by step."
        )
        return "$timeGreeting! ${enPrompts[seed % enPrompts.size]}"
    }

    if (languageCode.equals("ar", ignoreCase = true)) {
        val timeGreeting = when (hour) {
            in 5..11 -> "صباح الخير يا $userName"
            in 12..17 -> "طاب يومك يا $userName"
            else -> "مساء الخير يا $userName"
        }
        if (activeDocument != null) {
            return "$timeGreeting! أنا جاهز لمساعدتك في « ${activeDocument.title} ». اطرح أي سؤال أو اطلب شرحاً مبسطاً!"
        }
        return "$timeGreeting! كيف تسير مراجعتك اليوم؟ بماذا تحب أن نبدأ الآن؟"
    }

    if (languageCode.equals("de", ignoreCase = true)) {
        val timeGreeting = when (hour) {
            in 5..11 -> "Guten Morgen $userName"
            in 12..17 -> "Guten Tag $userName"
            else -> "Guten Abend $userName"
        }
        return "$timeGreeting! Wie läuft dein Lernen heute? Wobei darf ich dir helfen?"
    }

    // French (default) — warm, natural, human greetings without repeating grade, level, or series
    val timeGreeting = when (hour) {
        in 5..8 -> listOf(
            "Bonjour $userName ! Comment tu vas ce matin ?",
            "Bonjour $userName ! Bien réveillé pour attaquer la journée ?"
        )[seed % 2]
        in 9..11 -> listOf(
            "Bonjour $userName ! Comment avancent tes révisions ce matin ?",
            "Salut $userName ! Tout se passe bien de ton côté ?"
        )[seed % 2]
        in 12..17 -> listOf(
            "Salut $userName ! Comment se passe ta journée ?",
            "Bon après-midi $userName ! Qu'est-ce qu'on fait avancer aujourd'hui ?"
        )[seed % 2]
        in 18..21 -> listOf(
            "Bonsoir $userName ! Comment s'est passée ta journée ?",
            "Bonsoir $userName ! Tu veux faire un petit point tranquille ce soir ?"
        )[seed % 2]
        else -> listOf(
            "Bonsoir $userName ! Encore debout pour travailler ?",
            "Salut $userName ! On garde les idées claires, qu'est-ce qui te bloque ?"
        )[seed % 2]
    }

    if (activeDocument != null) {
        val prompts = listOf(
            "J'ai « ${activeDocument.title} » juste avec moi. Tu veux un résumé, une explication simple ou qu'on avance sur un exercice ?",
            "On regarde « ${activeDocument.title} » ensemble ? Dis-moi directement ce que tu veux comprendre."
        )
        return "$timeGreeting\n\n${prompts[seed % prompts.size]}"
    }

    val readsCount = userStats?.documentsReadCount ?: 0
    val streakDays = maxOf(userStats?.activeStreakDays ?: 0, studyStats?.studyStreakDays ?: 0)
    val quizzesDone = studyStats?.quizzesCompleted ?: 0
    val favSubject = if (preferredList.isNotEmpty()) preferredList[seed % preferredList.size] else null

    val habitOptions = mutableListOf<String>()

    if (lastReadDoc != null) {
        habitOptions.add(
            "Tu étais sur « ${lastReadDoc.title} » récemment. Tu veux continuer dessus ou passer à tout autre chose ?"
        )
    }
    if (streakDays >= 2) {
        habitOptions.add(
            "Belle régularité, ça fait $streakDays jours que tu avances ! De quoi as-tu besoin aujourd'hui ?"
        )
    }
    if (readsCount >= 2) {
        habitOptions.add(
            "Tu tiens un bon rythme ! Un exercice qui résiste, une notion floue ou un document à trouver ?"
        )
    }
    if (quizzesDone >= 1) {
        habitOptions.add(
            "Envie de t'entraîner encore un peu ou de revoir une leçon tranquillement ?"
        )
    }
    if (favSubject != null) {
        habitOptions.add(
            "On peut revoir du $favSubject ou n'importe quel autre sujet. Dis-moi ce qui t'arrangerait là !"
        )
    }

    val genericVaried = listOf(
        "Comment puis-je t'aider aujourd'hui ? Pose ta question comme tu veux.",
        "Tu prépares un devoir ou un examen, ou tu as juste une question rapide ? Dis-moi tout.",
        "Envoie ta question, la photo d'un exercice ou le sujet que tu cherches, on regarde ça ensemble."
    )

    val combined = if (habitOptions.isNotEmpty()) habitOptions + genericVaried else genericVaried
    val selectedBody = combined[seed % combined.size]
    return "$timeGreeting\n\n$selectedBody"
}

private fun createAssistantCameraUri(context: Context): Uri {
    val tempDir = File(context.cacheDir, "camera_temp")
    if (!tempDir.exists()) tempDir.mkdirs()
    val tempFile = File(tempDir, "assistant_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        tempFile
    )
}

private fun decodeAssistantImageForVision(
    context: Context,
    uri: Uri,
    maxDim: Int = 1600,
    jpegQuality: Int = 88
): Pair<Bitmap, String>? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while ((rawW / sampleSize) >= maxDim * 2 && (rawH / sampleSize) >= maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { exStream ->
                ExifInterface(exStream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        var needsTransform = true
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> needsTransform = false
        }

        val oriented = if (needsTransform) {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }

        val finalBitmap = if (oriented.width > maxDim || oriented.height > maxDim) {
            val ratio = minOf(maxDim.toFloat() / oriented.width, maxDim.toFloat() / oriented.height)
            val targetW = (oriented.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (oriented.height * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
            if (scaled !== oriented) oriented.recycle()
            scaled
        } else {
            oriented
        }

        val out = ByteArrayOutputStream()
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
        val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        Pair(finalBitmap, base64)
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }
}

internal fun parseSamplePagesTextForTutor(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    if (!trimmed.startsWith("[")) return trimmed
    return try {
        val arr = org.json.JSONArray(trimmed)
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val item = arr.opt(i) ?: continue
            val text = when (item) {
                is org.json.JSONObject -> {
                    item.optString("textBody")
                        .ifBlank { item.optString("content") }
                        .ifBlank { item.optString("text") }
                        .trim()
                }
                is String -> item.trim()
                else -> ""
            }
            if (text.isNotBlank()) {
                val pageLabel = (item as? org.json.JSONObject)?.optInt("pageNumber", i + 1) ?: (i + 1)
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append("[Page ").append(pageLabel).append("]\n").append(text)
            }
        }
        sb.toString().trim()
    } catch (_: Throwable) {
        ""
    }
}

