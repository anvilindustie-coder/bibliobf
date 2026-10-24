package com.example.ui.screens.assistant

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.ai.AiEducationalTutor
import com.example.data.ai.ChatMessage
import com.example.data.model.ChatSessionEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.*
import com.example.util.SpeechToTextManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    docId: String? = null,
    initialQuestion: String? = null,
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userGrade = currentUser?.gradeLevel ?: "3e"
    val userId = currentUser?.id ?: ""
    val userName = currentUser?.firstName?.takeIf { it.isNotBlank() }
        ?: (currentUser?.fullName?.split(" ")?.firstOrNull { it.isNotBlank() } ?: "Élève")

    val activeDocument by if (!docId.isNullOrBlank()) {
        repository.getDocumentById(docId).collectAsStateWithLifecycle(initialValue = null)
    } else {
        remember { mutableStateOf(null) }
    }

    val aiTutor = remember { AiEducationalTutor() }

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
    var isLoading by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showClearAllConfirmation by remember { mutableStateOf(false) }
    var historySearchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Multimodal Image Attachment State
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedImageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedImageBase64 by remember { mutableStateOf<String?>(null) }
    var showImageSourceDialog by remember { mutableStateOf(false) }

    // Lightbox / Fullscreen Image Dialog State
    var lightboxImageUri by remember { mutableStateOf<String?>(null) }
    var lightboxImageBase64 by remember { mutableStateOf<String?>(null) }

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
                .replace(Regex("[*#_`~]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            val params = android.os.Bundle()
            tts?.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, params, messageId)
        }
    }

    // Launchers for Image Selection
    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            selectedImageBitmap = null
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val stream = context.contentResolver.openInputStream(uri)
                    val bmp = BitmapFactory.decodeStream(stream)
                    stream?.close()
                    if (bmp != null) {
                        val maxDim = 1560
                        val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                            val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                            Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt(), (bmp.height * ratio).toInt(), true)
                        } else bmp
                        val out = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        selectedImageBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    }
                } catch (_: Exception) {
                    selectedImageBase64 = null
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            selectedImageBitmap = bitmap
            selectedImageUri = null
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val maxDim = 1560
                val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                    val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                    Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt(), (bitmap.height * ratio).toInt(), true)
                } else bitmap
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                selectedImageBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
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
            takePictureLauncher.launch(null)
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

    // Messages formatted for the current conversation UI
    val messages = remember(dbSessionMessages, currentUser, currentLang) {
        if (dbSessionMessages.isEmpty()) {
            listOf(
                ChatMessage(
                    id = "welcome_msg",
                    text = AppStrings.t("ai_welcome_msg_personalized", userName),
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

    // Contextual Suggestions generated based on the active topic
    val contextualSuggestions = remember(messages, userGrade) {
        calculateContextualSuggestions(messages, userGrade)
    }

    // Auto-send initial question if passed from document reader or detail
    LaunchedEffect(initialQuestion, userId, currentSessionId, activeDocument) {
        if (!initialQuestion.isNullOrBlank() && userId.isNotEmpty()) {
            if (messages.none { it.text == initialQuestion && it.isUser }) {
                repository.saveChatMessageInSession(
                    userId = userId,
                    sessionId = currentSessionId,
                    text = initialQuestion,
                    isUser = true,
                    sessionTitle = initialQuestion
                )
                isLoading = true
                coroutineScope.launch {
                    val targetDoc = activeDocument ?: if (!docId.isNullOrBlank()) repository.getDocumentByIdDirect(docId) else null
                    val transcription = targetDoc?.let { doc ->
                        val rawOcr = doc.pdfSamplePagesJson.trim()
                        if (rawOcr.isNotBlank() && !rawOcr.startsWith("[")) rawOcr else {
                            doc.contentKeywords.trim().takeIf { it.isNotBlank() } ?: doc.description
                        }
                    }

                    val answer = aiTutor.askTutor(
                        question = initialQuestion,
                        userGrade = userGrade,
                        userName = userName,
                        chatHistory = messages,
                        activeDocTitle = targetDoc?.title ?: activeDocument?.title,
                        activeSubject = targetDoc?.subject ?: activeDocument?.subject,
                        activePageContent = transcription,
                        languageCode = currentLang
                    )
                    repository.saveChatMessageInSession(
                        userId = userId,
                        sessionId = currentSessionId,
                        text = answer,
                        isUser = false
                    )
                    isLoading = false
                    if (messages.isNotEmpty()) {
                        listState.animateScrollToItem(messages.size - 1)
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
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
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Assistant BiblioBF",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BibliobfTeal.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        "Tuteur",
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BibliobfTeal
                                    )
                                }
                            }
                            Text(
                                "Classe : $userGrade • Programme National",
                                fontSize = 11.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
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
                            tint = SlateBluePrimary
                        )
                    }

                    IconButton(
                        onClick = {
                            currentSessionId = "session_${System.currentTimeMillis()}_${(100..999).random()}"
                            inputText = ""
                            selectedImageUri = null
                            selectedImageBitmap = null
                            selectedImageBase64 = null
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
            // FLOATING GLASS INPUT CONTAINER
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = if (isDark) Color(0xEE1E293B) else Color(0xEEFFFFFF),
                    border = BorderStroke(1.5.dp, ElectricBlueGlow.copy(alpha = 0.35f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        // CONTEXTUAL SUGGESTIONS
                        AnimatedVisibility(
                            visible = contextualSuggestions.isNotEmpty(),
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                contextualSuggestions.forEach { suggestion ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = BibliobfTeal.copy(alpha = if (isDark) 0.22f else 0.12f),
                                        border = BorderStroke(1.dp, BibliobfTeal.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (!isLoading) {
                                                    val cleanText = if (suggestion.contains(" ")) suggestion.substringAfter(" ") else suggestion
                                                    inputText = cleanText
                                                }
                                            }
                                    ) {
                                        Text(
                                            text = suggestion,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isDark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
                                        )
                                    }
                                }
                            }
                        }

                        // ATTACHED IMAGE PREVIEW
                        AnimatedVisibility(visible = selectedImageUri != null || selectedImageBitmap != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(52.dp)) {
                                    if (selectedImageUri != null) {
                                        AsyncImage(
                                            model = selectedImageUri,
                                            contentDescription = "Image sélectionnée",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .border(1.5.dp, SlateBluePrimary, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    lightboxImageUri = selectedImageUri.toString()
                                                    lightboxImageBase64 = null
                                                },
                                            contentScale = ContentScale.Crop
                                        )
                                    } else if (selectedImageBitmap != null) {
                                        Image(
                                            bitmap = selectedImageBitmap!!.asImageBitmap(),
                                            contentDescription = "Photo prise",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .border(1.5.dp, SlateBluePrimary, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    lightboxImageUri = null
                                                    lightboxImageBase64 = selectedImageBase64
                                                },
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.75f),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(20.dp)
                                            .clickable {
                                                selectedImageUri = null
                                                selectedImageBitmap = null
                                                selectedImageBase64 = null
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Supprimer l'image",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Photo jointe (cliquer pour agrandir)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                        }

                        // INPUT ROW
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Photo Button
                            IconButton(
                                onClick = { showImageSourceDialog = true },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selectedImageBase64 != null) SlateBluePrimary.copy(alpha = 0.25f)
                                        else (if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9))
                                    )
                                    .testTag("btn_ai_attach_image")
                            ) {
                                Icon(
                                    Icons.Filled.AddPhotoAlternate,
                                    contentDescription = "Joindre une photo",
                                    tint = if (selectedImageBase64 != null) SlateBluePrimary else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            // Speech-to-Text Button
                            IconButton(
                                onClick = {
                                    val hasAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.RECORD_AUDIO
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

                                    if (hasAudioPerm) {
                                        if (sttManager.isListening) {
                                            sttManager.stopListening()
                                        } else {
                                            sttManager.startListening("fr-FR")
                                        }
                                    } else {
                                        recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (sttManager.isListening) Color(0xFFEF4444).copy(alpha = 0.2f)
                                        else (if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9))
                                    )
                                    .testTag("btn_ai_voice_dictation")
                            ) {
                                Icon(
                                    imageVector = if (sttManager.isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                    contentDescription = if (sttManager.isListening) "Arrêter la dictée" else "Dictée vocale",
                                    tint = if (sttManager.isListening) Color(0xFFEF4444) else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            // Center: TextField or Waveform
                            Box(modifier = Modifier.weight(1f)) {
                                if (sttManager.isListening) {
                                    WaveformAudioVisualizer(
                                        rmsDb = sttManager.rmsDb,
                                        isDark = isDark
                                    )
                                } else {
                                    TextField(
                                        value = inputText,
                                        onValueChange = { inputText = it },
                                        placeholder = {
                                            Text(
                                                if (selectedImageBase64 != null) "Précise ta question sur la photo..." else "Pose ta question ou dicte-la...",
                                                fontSize = 12.5.sp
                                            )
                                        },
                                        singleLine = false,
                                        maxLines = 4,
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = Color.Transparent,
                                            unfocusedContainerColor = Color.Transparent,
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_input_field")
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            // Send Button
                            val canSend = (inputText.isNotBlank() || selectedImageBase64 != null) && !isLoading
                            IconButton(
                                onClick = {
                                    if (canSend) {
                                        val q = inputText.trim()
                                        val sentImageBase64 = selectedImageBase64
                                        val sentImageUri = selectedImageUri

                                        inputText = ""
                                        selectedImageUri = null
                                        selectedImageBitmap = null
                                        selectedImageBase64 = null

                                        keyboardController?.hide()
                                        focusManager.clearFocus()

                                        coroutineScope.launch {
                                            val questionToSave = if (q.isNotBlank()) {
                                                if (sentImageBase64 != null) "[Photo] $q" else q
                                            } else {
                                                "Analyse et résous cet exercice photographié"
                                            }

                                            if (userId.isNotEmpty()) {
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
                                            isLoading = true
                                            listState.animateScrollToItem(messages.size)
                                            val targetDoc = activeDocument ?: if (!docId.isNullOrBlank()) repository.getDocumentByIdDirect(docId) else null
                                            val transcription = targetDoc?.let { doc ->
                                                val rawOcr = doc.pdfSamplePagesJson.trim()
                                                if (rawOcr.isNotBlank() && !rawOcr.startsWith("[")) rawOcr else {
                                                    doc.contentKeywords.trim().takeIf { it.isNotBlank() } ?: doc.description
                                                }
                                            }
                                            val answer = aiTutor.askTutor(
                                                question = q,
                                                userGrade = userGrade,
                                                userName = userName,
                                                chatHistory = messages,
                                                activeDocTitle = targetDoc?.title ?: activeDocument?.title,
                                                activeSubject = targetDoc?.subject ?: activeDocument?.subject,
                                                activePageContent = transcription,
                                                languageCode = currentLang,
                                                imageBase64 = sentImageBase64
                                            )
                                            if (userId.isNotEmpty()) {
                                                repository.saveChatMessageInSession(
                                                    userId = userId,
                                                    sessionId = currentSessionId,
                                                    text = answer,
                                                    isUser = false
                                                )
                                            }
                                            isLoading = false
                                            listState.animateScrollToItem(messages.size)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (canSend) SlateBluePrimary else Color.Gray.copy(alpha = 0.35f))
                                    .testTag("btn_send_ai_question"),
                                enabled = canSend
                            ) {
                                Icon(
                                    Icons.Filled.Send,
                                    contentDescription = "Envoyer",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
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

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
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
                        }
                    )
                }

                if (isLoading) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color.White,
                            border = BorderStroke(1.dp, BibliobfTeal.copy(alpha = 0.3f)),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = BibliobfTeal,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "L'Assistant BiblioBF prépare votre réponse...",
                                    fontSize = 12.5.sp,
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
                    takePictureLauncher.launch(null)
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
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            if (imageUri != null) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = "Agrandissement photo",
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .wrapContentHeight()
                        .clip(RoundedCornerShape(16.dp)),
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
                        contentDescription = "Agrandissement photo",
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .wrapContentHeight()
                            .clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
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

private fun calculateContextualSuggestions(
    messages: List<ChatMessage>,
    userGrade: String
): List<String> {
    if (messages.size <= 1) {
        return listOf(
            "📐 Expliquer le théorème de Pythagore",
            "📝 Méthode de la dissertation en Français",
            "🇧🇫 Grandes dates de l'histoire du Burkina",
            "🧪 Équilibrer une équation en chimie",
            "🎯 5 conseils pour réussir le BEPC / BAC"
        )
    }

    val recentText = messages.takeLast(3).joinToString(" ") { it.text }.lowercase()

    return when {
        recentText.contains("math") || recentText.contains("pythagore") || recentText.contains("thales") ||
        recentText.contains("calcul") || recentText.contains("équation") || recentText.contains("fonction") -> listOf(
            "💡 Peux-tu me donner un exemple corrigé ?",
            "📝 Donne-moi un exercice à résoudre",
            "🎓 Quel piège éviter sur ce chapitre au BEPC/BAC ?"
        )

        recentText.contains("fran") || recentText.contains("texte") || recentText.contains("dissertation") ||
        recentText.contains("commentaire") || recentText.contains("roman") || recentText.contains("auteur") -> listOf(
            "✍️ Comment rédiger une bonne accroche ?",
            "📚 Proposer des citations d'auteurs africains",
            "📝 Faire un plan détaillé (Thèse, Antithèse)"
        )

        recentText.contains("histoire") || recentText.contains("géographie") || recentText.contains("burkina") ||
        recentText.contains("sankara") || recentText.contains("climat") || recentText.contains("relief") -> listOf(
            "🇧🇫 Résumer les causes et conséquences",
            "🌍 Expliquer le relief et le climat du Burkina",
            "📝 Poser une question de quiz pour vérifier mes connaissances"
        )

        recentText.contains("physique") || recentText.contains("chimie") || recentText.contains("électricité") ||
        recentText.contains("svt") || recentText.contains("cellule") || recentText.contains("réaction") -> listOf(
            "🧪 Expliquer la formule étape par étape",
            "📝 Proposer un schéma ou une expérience type",
            "🎯 Quel est le point clé à retenir pour le devoir ?"
        )

        else -> listOf(
            "💡 Peux-tu m'expliquer cela plus en détail ?",
            "📝 Donne-moi un exemple concret d'application",
            "🎯 Quels sont les points clés à retenir ?"
        )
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
                        text = session.title.ifBlank { "Discussion sans titre" },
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
                        text = session.previewText,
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
    onImageClick: (String?, String?) -> Unit
) {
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
                    val imageModifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable {
                            onImageClick(message.imageUri, message.imageBase64)
                        }

                    if (message.imageUri != null) {
                        AsyncImage(
                            model = message.imageUri,
                            contentDescription = "Photo jointe (cliquer pour agrandir)",
                            modifier = imageModifier,
                            contentScale = ContentScale.Crop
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
                            text = message.text,
                            fontSize = 14.sp,
                            color = Color.White,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        RichAiTextContent(
                            rawText = message.text,
                            isDark = isDark
                        )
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
private fun RichAiTextContent(
    rawText: String,
    isDark: Boolean
) {
    val cleanText = remember(rawText) {
        rawText
            .replace("$$", "")
            .replace("$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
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
                }
            }
            i++
        }
    }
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
