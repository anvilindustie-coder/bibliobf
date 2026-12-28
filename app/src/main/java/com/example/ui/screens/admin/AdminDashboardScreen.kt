package com.example.ui.screens.admin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.AiDocClassifier
import com.example.data.model.AdminBatchPdfItem
import com.example.data.model.AdminOverviewStats
import com.example.data.model.AdminUserSummary
import com.example.data.model.CorrectionJsonHelper
import com.example.data.model.DocumentCorrectionItem
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.model.PendingCorrectionUpload
import com.example.data.model.SubjectEntity
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.StudentAvatar
import com.example.ui.theme.*
import com.example.util.DocumentEdgeCropper
import com.example.util.ExternalPdfLauncher
import com.example.util.PdfThumbnailHelper
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminDashboardScreen(
    repository: BibliobfRepository,
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToPersonalAccount: () -> Unit = onNavigateBack,
    onSignOut: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val stats by repository.getAdminOverviewStats().collectAsStateWithLifecycle(initialValue = AdminOverviewStats())
    val userSummaries by repository.getAdminUsersSummaryList().collectAsStateWithLifecycle(initialValue = emptyList())
    val reports by repository.getAdminReports().collectAsStateWithLifecycle(initialValue = emptyList())
    val allDocs by repository.getAdminAllDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val allSubjectsList by repository.getAllSubjects().collectAsStateWithLifecycle(initialValue = emptyList())

    val availableSubjectNames = remember(allSubjectsList) {
        (allSubjectsList.map { it.name } + EducationTaxonomy.SUBJECTS).distinct().sorted()
    }

    val allDocumentRequests by repository.getAllDocumentRequests().collectAsStateWithLifecycle(initialValue = emptyList())
    val pendingRequestsCount by repository.getPendingDocumentRequestsCount().collectAsStateWithLifecycle(initialValue = 0)
    val topRequestedDocs by repository.getTopRequestedDocuments(5).collectAsStateWithLifecycle(initialValue = emptyList())

    // --- Document Requests Management State ---
    var requestFilterStatus by remember { mutableStateOf("ALL") } // "ALL", "PENDING", "FULFILLED"
    var requestSearchQuery by remember { mutableStateOf("") }
    var requestToFulfill by remember { mutableStateOf<com.example.data.model.DocumentRequestEntity?>(null) }
    var selectedFulfillDocId by remember { mutableStateOf<String?>(null) }
    var isFulfillingRequest by remember { mutableStateOf(false) }
    var requestToDelete by remember { mutableStateOf<com.example.data.model.DocumentRequestEntity?>(null) }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf(
        "Vue d'ensemble",
        "Demandes reçues",
        "Élèves & Temps",
        "Notifications",
        "APIs IA & Quota",
        "Erreurs App",
        "Documents",
        "Import Massif PDF",
        "Matières & Séries",
        "Signalements",
        "Outils d'Apprentissage",
        "Établissements"
    )
    val firebaseService = remember(context) { com.example.data.firebase.FirebaseService(context) }

    // --- App Errors & Crash Telemetry State ---
    var appErrorsList by remember { mutableStateOf<List<com.example.util.AppErrorReport>>(emptyList()) }
    var isLoadingAppErrors by remember { mutableStateOf(false) }
    var appErrorCategoryFilter by remember { mutableStateOf("ALL") }
    var appErrorStatusFilter by remember { mutableStateOf("OPEN") }
    var expandedErrorIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val openErrorsCount = remember(appErrorsList) { appErrorsList.count { !it.status.equals("RESOLVED", ignoreCase = true) } }

    // --- App Analytics (Opens, Consultations, Retention, Cities) ---
    var analyticsSnapshot by remember {
        mutableStateOf(com.example.util.AppAnalyticsManager.getCurrentSnapshot(context))
    }
    var isLoadingAnalytics by remember { mutableStateOf(false) }
    var activePeopleFilter by remember { mutableStateOf<AdminPeopleFilter?>(null) }
    var selectedSchoolCity by remember { mutableStateOf<String?>(null) }
    val analyticsReport = remember(analyticsSnapshot, userSummaries) {
        com.example.util.AppAnalyticsManager.buildAdminAnalyticsReport(
            snapshot = analyticsSnapshot,
            userSummaries = userSummaries,
            context = context
        )
    }

    // --- Admin Thumbnail Batch Repair State ---
    var isRepairingThumbnails by remember { mutableStateOf(false) }
    var thumbRepairCurrent by remember { mutableIntStateOf(0) }
    var thumbRepairTotal by remember { mutableIntStateOf(0) }
    var thumbRepairSucceeded by remember { mutableIntStateOf(0) }
    var thumbRepairCurrentTitle by remember { mutableStateOf("") }
    val docsNeedingThumbRepair = remember(allDocs) {
        allDocs.filter { !PdfThumbnailHelper.isCoverOnGithubOrRelay(it.coverUrl) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val classifier = remember { AiDocClassifier() }
    val isDark = ThemeState.isDarkMode

    // --- Logout Confirmation Dialog ---
    var showLogoutDialog by remember { mutableStateOf(false) }

    // --- Search & Filter for Users tab ---
    var userSearchQuery by remember { mutableStateOf("") }
    var selectedUserGradeFilter by remember { mutableStateOf("Tous") }
    var selectedUserCityFilter by remember { mutableStateOf("Toutes") }
    var showUserFilters by remember { mutableStateOf(false) }
    var userSortBy by remember { mutableStateOf("SCORE") } // "SCORE", "TIME", "UPLOADS", "READS", "SHARES", "RECENT"
    var userForDetails by remember { mutableStateOf<AdminUserSummary?>(null) }
    var userToEdit by remember { mutableStateOf<UserEntity?>(null) }
    var userToDelete by remember { mutableStateOf<UserEntity?>(null) }
    var isDeletingUser by remember { mutableStateOf(false) }

    // --- Search and filter state for documents tab ---
    var searchQuery by remember { mutableStateOf("") }
    var selectedGradeFilter by remember { mutableStateOf("Tous") }
    var selectedDocTypeFilter by remember { mutableStateOf("Tous") }
    var documentToDelete by remember { mutableStateOf<DocumentEntity?>(null) }
    var documentToEdit by remember { mutableStateOf<DocumentEntity?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var isSavingDocEdit by remember { mutableStateOf(false) }

    // --- Notification & Popup Center State ---
    var notifDeliveryMode by remember { mutableStateOf("NOTIFICATION") } // "NOTIFICATION", "POPUP"
    var notifTargetType by remember { mutableStateOf("ALL") } // "ALL", "GRADE", "USER"
    var notifTargetGrade by remember { mutableStateOf("3e") }
    var notifTargetUser by remember { mutableStateOf<UserEntity?>(null) }
    var notifUserSearchQuery by remember { mutableStateOf("") }
    var notifCategory by remember { mutableStateOf("SYSTEM") } // "SYSTEM", "EXAM_ALERT", "STUDY_REMINDER", "RECOMMENDATION", "URGENT"
    var notifTitle by remember { mutableStateOf("") }
    var notifMessage by remember { mutableStateOf("") }
    var notifSelectedDocId by remember { mutableStateOf<String?>(null) }
    var isSendingNotification by remember { mutableStateOf(false) }
    var isScheduledNotif by remember { mutableStateOf(false) }
    var scheduledPreset by remember { mutableStateOf("TONIGHT_1830") }

    // --- Subject Management State ---
    var subjectSearchQuery by remember { mutableStateOf("") }
    var selectedSubjectFilter by remember { mutableStateOf("Tous") } // "Tous", "Technique", "Général"
    var showAddSubjectForm by remember { mutableStateOf(false) }
    var newSubjectName by remember { mutableStateOf("") }
    var newSubjectCode by remember { mutableStateOf("") }
    var newSubjectIsTech by remember { mutableStateOf(false) }
    val newSubjectTargetGrades = remember { mutableStateListOf<String>() }
    var newSubjectDescription by remember { mutableStateOf("") }
    var subjectToDelete by remember { mutableStateOf<SubjectEntity?>(null) }
    var isSavingSubject by remember { mutableStateOf(false) }

    // --- Mass Real PDF Import State ---
    val batchList = remember { mutableStateListOf<AdminBatchPdfItem>() }
    var isProcessingBatchImport by remember { mutableStateOf(false) }
    var batchProgressCurrent by remember { mutableIntStateOf(0) }
    var batchProgressTotal by remember { mutableIntStateOf(0) }
    var batchCurrentDocName by remember { mutableStateOf("") }

    // Multi-PDF file picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            coroutineScope.launch(Dispatchers.IO) {
                val newItems = mutableListOf<AdminBatchPdfItem>()
                for (uri in uris) {
                    try {
                        var fileName = "Document_${System.currentTimeMillis()}.pdf"
                        var fileSize = 0L
                        if (uri.scheme == "content") {
                            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (nameIndex != -1 && cursor.moveToFirst()) {
                                    fileName = cursor.getString(nameIndex) ?: fileName
                                }
                                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (sizeIndex != -1 && cursor.moveToFirst()) {
                                    fileSize = cursor.getLong(sizeIndex)
                                }
                            }
                        } else {
                            fileName = uri.path?.substringAfterLast('/') ?: fileName
                        }

                        val header = ByteArray(4)
                        val isValidPdf = try {
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                val readCount = stream.read(header, 0, 4)
                                readCount == 4 &&
                                        header[0] == '%'.code.toByte() &&
                                        header[1] == 'P'.code.toByte() &&
                                        header[2] == 'D'.code.toByte() &&
                                        header[3] == 'F'.code.toByte()
                            } ?: false
                        } catch (_: Throwable) {
                            false
                        }

                        if (isValidPdf) {
                            val cleanName = fileName.removeSuffix(".pdf").removeSuffix(".PDF")
                            val classified = classifier.analyzeDocument(cleanName)
                            val pageCount = PdfThumbnailHelper.getExactPageCountFromUri(context, uri)
                            val sizeMb = fileSize / (1024.0 * 1024.0)
                            val sizeFormatted = if (sizeMb >= 1.0) String.format(Locale.US, "%.1f Mo", sizeMb) else "${(fileSize / 1024).coerceAtLeast(1)} Ko"

                            newItems.add(
                                AdminBatchPdfItem(
                                    originalFileName = fileName,
                                    fileBytes = ByteArray(0),
                                    sourceUri = uri,
                                    title = cleanName.replace("_", " ").replace("-", " "),
                                    subject = classified.subject,
                                    gradeLevel = classified.gradeLevel,
                                    docType = classified.docType,
                                    category = if (classified.gradeLevel.startsWith("3")) "BEPC" else if (classified.gradeLevel.startsWith("T") || classified.gradeLevel.startsWith("1")) "BAC" else "Secondaire",
                                    year = classified.year,
                                    description = "Document officiel PDF certifié par l'administrateur BiblioBF.",
                                    pageCount = pageCount,
                                    fileSizeFormatted = sizeFormatted
                                )
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("AdminBatch", "Erreur lecture PDF: ${e.message}")
                    }
                }

                withContext(Dispatchers.Main) {
                    batchList.addAll(newItems)
                    snackbarHostState.showSnackbar("${newItems.size} document(s) PDF chargé(s) et classé(s) individuellement !")
                }
            }
        }
    }

    // Refresh users, stats, AI stats, analytics & app error reports in PARALLEL on entry
    LaunchedEffect(Unit) {
        launch {
            isLoadingAnalytics = true
            try {
                analyticsSnapshot = com.example.util.AppAnalyticsManager.refreshCloudAnalytics(context)
            } catch (_: Exception) {
            } finally {
                isLoadingAnalytics = false
            }
        }
        launch {
            try {
                repository.syncUsersFromCloud()
            } catch (_: Exception) {}
        }
        launch {
            try {
                repository.syncFromCloud()
            } catch (_: Exception) {}
        }
        launch {
            try {
                isLoadingAppErrors = true
                appErrorsList = firebaseService.fetchAppErrors(120)
            } catch (_: Exception) {
            } finally {
                isLoadingAppErrors = false
            }
        }
        launch {
            try {
                com.example.data.ai.RemoteApiKeyManager.refreshCloudAiStats(context)
            } catch (_: Exception) {}
        }
    }

    val availableUserCities = remember(userSummaries) {
        val counts = mutableMapOf<String, Int>()
        userSummaries.forEach { s ->
            val raw = s.user.city.trim()
            val norm = if (raw.isBlank()) "Non renseignée" else com.example.util.AppAnalyticsManager.normalizeCityName(raw)
            counts[norm] = (counts[norm] ?: 0) + 1
        }
        listOf("Toutes") + counts.entries
            .sortedByDescending { it.value }
            .map { it.key }
    }

    // Filtered & Ranked Users
    val filteredUsers = remember(userSummaries, userSearchQuery, selectedUserGradeFilter, selectedUserCityFilter, userSortBy) {
        val filtered = userSummaries.filter { summary ->
            val u = summary.user
            val matchesQuery = userSearchQuery.isBlank() ||
                    u.fullName.contains(userSearchQuery, ignoreCase = true) ||
                    u.email.contains(userSearchQuery, ignoreCase = true) ||
                    u.schoolName.contains(userSearchQuery, ignoreCase = true) ||
                    u.city.contains(userSearchQuery, ignoreCase = true)
            val matchesGrade = selectedUserGradeFilter == "Tous" || u.gradeLevel.equals(selectedUserGradeFilter, ignoreCase = true)
            val userNormCity = if (u.city.isBlank()) "Non renseignée" else com.example.util.AppAnalyticsManager.normalizeCityName(u.city)
            val matchesCity = selectedUserCityFilter == "Toutes" || userNormCity.equals(selectedUserCityFilter, ignoreCase = true)
            matchesQuery && matchesGrade && matchesCity
        }
        when (userSortBy) {
            "SCORE" -> filtered.sortedByDescending { it.activityScore }
            "TIME" -> filtered.sortedByDescending { it.totalReadingTimeSeconds }
            "UPLOADS" -> filtered.sortedByDescending { it.uploadsCount }
            "READS" -> filtered.sortedByDescending { it.readDocumentsCount }
            "SHARES" -> filtered.sortedByDescending { it.downloadsCount }
            "RECENT" -> filtered.sortedByDescending { it.user.createdAt }
            "OLDEST" -> filtered.sortedBy { it.user.createdAt }
            "NAME_ASC" -> filtered.sortedBy { it.user.fullName.lowercase(Locale.FRENCH) }
            "GRADE" -> filtered.sortedWith(
                compareBy<AdminUserSummary> { it.user.gradeLevel.lowercase(Locale.FRENCH) }
                    .thenBy { it.user.fullName.lowercase(Locale.FRENCH) }
            )
            "ROLE" -> filtered.sortedWith(
                compareBy<AdminUserSummary> { if (it.user.role.equals("ADMIN", ignoreCase = true)) 0 else 1 }
                    .thenByDescending { it.activityScore }
            )
            else -> filtered.sortedByDescending { it.activityScore }
        }
    }

    // Classification helpers for detailed document breakdown
    fun isNovelDoc(doc: DocumentEntity): Boolean {
        return doc.docType.equals("Roman", ignoreCase = true) ||
                doc.category.contains("Roman", ignoreCase = true) ||
                doc.category in EducationTaxonomy.NOVEL_GENRES
    }

    fun isExamDoc(doc: DocumentEntity): Boolean {
        return doc.docType.contains("Sujet", ignoreCase = true) ||
                doc.docType.contains("Examen", ignoreCase = true) ||
                doc.docType.contains("Corrigé", ignoreCase = true) ||
                doc.category.contains("BEPC", ignoreCase = true) ||
                doc.category.contains("BAC", ignoreCase = true) ||
                doc.category.contains("Examen", ignoreCase = true) ||
                doc.category.contains("Concours", ignoreCase = true)
    }

    fun isCourseDoc(doc: DocumentEntity): Boolean {
        return !isNovelDoc(doc) && (
            doc.docType.contains("Cours", ignoreCase = true) ||
            doc.docType.contains("Livre", ignoreCase = true) ||
            doc.docType.contains("Manuel", ignoreCase = true) ||
            doc.category.contains("Cours", ignoreCase = true) ||
            doc.category.contains("Leçon", ignoreCase = true)
        )
    }

    fun isExerciseDoc(doc: DocumentEntity): Boolean {
        return doc.docType.contains("Exercice", ignoreCase = true) ||
                doc.docType.contains("Fiche", ignoreCase = true) ||
                doc.docType.contains("TD", ignoreCase = true) ||
                doc.docType.contains("TP", ignoreCase = true)
    }

    fun isHomeworkDoc(doc: DocumentEntity): Boolean {
        return doc.docType.contains("Devoir", ignoreCase = true) ||
                doc.docType.contains("Composition", ignoreCase = true) ||
                doc.category.contains("Composition", ignoreCase = true) ||
                doc.category.contains("Devoir", ignoreCase = true)
    }

    fun isScannedDoc(doc: DocumentEntity): Boolean {
        return ExternalPdfLauncher.isScannedDocument(doc)
    }

    val novelDocsCount = remember(allDocs) { allDocs.count { isNovelDoc(it) } }
    val examDocsCount = remember(allDocs) { allDocs.count { isExamDoc(it) } }
    val courseDocsCount = remember(allDocs) { allDocs.count { isCourseDoc(it) } }
    val exerciseDocsCount = remember(allDocs) { allDocs.count { isExerciseDoc(it) } }
    val homeworkDocsCount = remember(allDocs) { allDocs.count { isHomeworkDoc(it) } }
    val scannedDocsCount = remember(allDocs) { allDocs.count { isScannedDoc(it) } }

    // Filtered Documents
    val filteredDocs = remember(allDocs, searchQuery, selectedGradeFilter, selectedDocTypeFilter) {
        allDocs.filter { doc ->
            val matchesQuery = searchQuery.isBlank() ||
                    doc.title.contains(searchQuery, ignoreCase = true) ||
                    doc.subject.contains(searchQuery, ignoreCase = true) ||
                    doc.gradeLevel.contains(searchQuery, ignoreCase = true)
            val matchesGrade = selectedGradeFilter == "Tous" || doc.gradeLevel.equals(selectedGradeFilter, ignoreCase = true)
            val matchesType = when (selectedDocTypeFilter) {
                "Romans" -> isNovelDoc(doc)
                "Sujets" -> isExamDoc(doc)
                "Cours" -> isCourseDoc(doc)
                "Exercices" -> isExerciseDoc(doc)
                "Devoirs" -> isHomeworkDoc(doc)
                "Scannés" -> isScannedDoc(doc)
                else -> true
            }
            matchesQuery && matchesGrade && matchesType
        }
    }

    LiquidGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
            topBar = {
                Surface(
                    color = if (isDark) Color(0xCC0F172A) else Color(0xECFFFFFF),
                    border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                    shadowElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onNavigateBack,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                    .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                    .testTag("btn_admin_back")
                            ) {
                                Icon(
                                    Icons.Filled.ArrowBack,
                                    contentDescription = "Retour",
                                    tint = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = BibliobfPurple,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Espace Admin",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Supervision, APIs IA & Catalogue",
                                    fontSize = 11.5.sp,
                                    color = ElectricBlueGlow,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch {
                                            repository.syncUsersFromCloud()
                                            val docCount = repository.syncFromCloud()
                                            appErrorsList = firebaseService.fetchAppErrors(120)
                                            com.example.data.ai.RemoteApiKeyManager.forceRefreshNow(context)
                                            com.example.data.ai.RemoteApiKeyManager.refreshCloudAiStats(context)
                                            analyticsSnapshot = com.example.util.AppAnalyticsManager.refreshCloudAnalytics(context)
                                            com.example.data.model.RemoteSchoolsManager.refreshIfNeeded(context, force = true)
                                            snackbarHostState.showSnackbar("Synchronisé ($docCount documents, ${appErrorsList.size} erreurs).")
                                        }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                        .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                        .testTag("btn_admin_sync")
                                ) {
                                    Icon(
                                        Icons.Filled.Sync,
                                        contentDescription = "Actualiser",
                                        tint = ElectricBlueGlow,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { showLogoutDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(BibliobfRed.copy(alpha = 0.14f))
                                        .border(1.dp, BibliobfRed.copy(alpha = 0.55f), CircleShape)
                                        .testTag("btn_admin_logout")
                                ) {
                                    Icon(
                                        Icons.Filled.Logout,
                                        contentDescription = "Se déconnecter",
                                        tint = BibliobfRed,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ElectricBluePrimary.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onNavigateToPersonalAccount() }
                                    .testTag("btn_admin_personal_space")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.School, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Mon Espace",
                                        color = ElectricBlueGlow,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (pendingRequestsCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BibliobfRed.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedTab = 1 }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "$pendingRequestsCount demande(s)",
                                            color = BibliobfRed,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            if (openErrorsCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BibliobfOrange.copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, BibliobfOrange.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { selectedTab = 5 }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.BugReport, contentDescription = null, tint = BibliobfOrange, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "$openErrorsCount erreur(s)",
                                            color = BibliobfOrange,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BibliobfPurple.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, BibliobfPurple.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedTab = 4 }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.VpnKey, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "APIs IA",
                                        color = BibliobfPurple,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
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
                    .padding(paddingValues)
            ) {
                // Horizontal Tabs Bar (spacious, >=42dp touch height, zero clipping/overlap)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabTitles.forEachIndexed { index, title ->
                        val isSelected = selectedTab == index
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedTab = index }
                                .testTag("admin_tab_$index"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) LiquidBlueGradientColor else (if (isDark) Color(0xFF1E293B) else Color(0xFFFFFFFF)),
                            border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder))
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(if (isSelected) LiquidBlueGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val icon = when (index) {
                                        0 -> Icons.Filled.Insights
                                        1 -> Icons.Filled.ContactSupport
                                        2 -> Icons.Filled.People
                                        3 -> Icons.Filled.NotificationsActive
                                        4 -> Icons.Filled.VpnKey
                                        5 -> Icons.Filled.BugReport
                                        6 -> Icons.Filled.LibraryBooks
                                        7 -> Icons.Filled.UploadFile
                                        8 -> Icons.Filled.MenuBook
                                        9 -> Icons.Filled.Report
                                        10 -> Icons.Filled.School
                                        11 -> Icons.Filled.Apartment
                                        else -> Icons.Filled.Report
                                    }
                                    Icon(
                                        icon,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = title,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (index == 1 && pendingRequestsCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFFEF4444)
                                        ) {
                                            Text(
                                                text = "$pendingRequestsCount",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    if (index == 5 && openErrorsCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = BibliobfOrange
                                        ) {
                                            Text(
                                                text = "$openErrorsCount",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        // TAB 0: VUE D'ENSEMBLE & STATISTIQUES RÉELLES
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 10.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    "Statistiques 100% Réelles",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                "Calculées directement à partir des sessions de lecture et des élèves inscrits.",
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                        Icon(Icons.Filled.Storage, contentDescription = null, tint = ElectricBlueGlow)
                                    }
                                }
                            }

                            item {
                                Text(
                                    "Indicateurs Clés de l'Application",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Élèves inscrits",
                                        value = "${stats.totalUsers}",
                                        color = ElectricBlueGlow,
                                        icon = Icons.Filled.People,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.AllUsers }
                                    )
                                    AdminGlassStatCard(
                                        title = "Lecteurs actifs",
                                        value = "${stats.activeUsers}",
                                        color = Color(0xFF10B981),
                                        icon = Icons.Filled.LocalActivity,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.ActiveReaders }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Temps d'étude cumulé",
                                        value = formatStudyTime(stats.totalTimeSpentSeconds),
                                        color = BibliobfOrange,
                                        icon = Icons.Filled.Timer,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.StudyTime }
                                    )
                                    AdminGlassStatCard(
                                        title = "Documents en ligne",
                                        value = "${stats.totalDocuments}",
                                        color = BibliobfPurple,
                                        icon = Icons.Filled.MenuBook,
                                        modifier = Modifier.weight(1f),
                                        onClick = { selectedTab = 6 }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Lectures totales",
                                        value = "${stats.totalReads}",
                                        color = ElectricBluePrimary,
                                        icon = Icons.Filled.AutoStories,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.TotalReads }
                                    )
                                    AdminGlassStatCard(
                                        title = "Téléchargements",
                                        value = "${stats.totalDownloads}",
                                        color = Color(0xFF14B8A6),
                                        icon = Icons.Filled.Download,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.TotalDownloads }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Ouvertures (auj. / total)",
                                        value = "${analyticsReport.opensToday} / ${analyticsReport.totalOpens}",
                                        color = ElectricBlueGlow,
                                        icon = Icons.Filled.OpenInNew,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.Opens(todayOnly = false) }
                                    )
                                    AdminGlassStatCard(
                                        title = "Nouvelles ouv. (auj. / total)",
                                        value = "${analyticsReport.newOpensToday} / ${analyticsReport.totalNewOpens}",
                                        color = BibliobfOrange,
                                        icon = Icons.Filled.FiberNew,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.NewOpens(todayOnly = false) }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Consultations (auj. / total)",
                                        value = "${analyticsReport.consultationsToday} / ${analyticsReport.totalConsultations}",
                                        color = BibliobfGreen,
                                        icon = Icons.Filled.Visibility,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.Consultations(todayOnly = false) }
                                    )
                                    AdminGlassStatCard(
                                        title = "Actifs (7 jours)",
                                        value = "${analyticsReport.retention.active7dCount} / ${analyticsReport.retention.totalUsers}",
                                        color = BibliobfPurple,
                                        icon = Icons.Filled.TrendingUp,
                                        modifier = Modifier.weight(1f),
                                        onClick = { activePeopleFilter = AdminPeopleFilter.Active7Days }
                                    )
                                }
                            }

                            item {
                                AdminDailyMetricsChartCard(
                                    opens14Days = analyticsReport.opens14Days,
                                    consultations14Days = analyticsReport.consultations14Days,
                                    newOpens14Days = analyticsReport.newOpens14Days,
                                    isDark = isDark,
                                    isLoading = isLoadingAnalytics,
                                    onRefresh = {
                                        coroutineScope.launch {
                                            isLoadingAnalytics = true
                                            try {
                                                analyticsSnapshot = com.example.util.AppAnalyticsManager.refreshCloudAnalytics(context)
                                            } catch (_: Exception) {
                                            } finally {
                                                isLoadingAnalytics = false
                                            }
                                        }
                                    },
                                    onDayPeopleClick = { dayKey, shortLabel ->
                                        activePeopleFilter = AdminPeopleFilter.DayActivity(dayKey, shortLabel)
                                    }
                                )
                            }

                            item {
                                AdminRetentionCard(
                                    retention = analyticsReport.retention,
                                    isDark = isDark,
                                    onCohortClick = { cohort ->
                                        activePeopleFilter = when (cohort) {
                                            "D1" -> AdminPeopleFilter.RetentionD1
                                            "D7" -> AdminPeopleFilter.RetentionD7
                                            else -> AdminPeopleFilter.Active7Days
                                        }
                                    }
                                )
                            }

                            item {
                                AdminCityActivityCard(
                                    cities = analyticsReport.cityLeaderboard,
                                    isDark = isDark,
                                    onCityClick = { cityName ->
                                        activePeopleFilter = AdminPeopleFilter.City(cityName)
                                    }
                                )
                            }

                            item {
                                AdminTopSearchesCard(
                                    queries = analyticsReport.topSearchQueries,
                                    isDark = isDark,
                                    onNavigateToImport = { selectedTab = 7 }
                                )
                            }

                            item {
                                AdminTopReadDocsCard(
                                    allDocs = allDocs,
                                    docReadsOverlay = analyticsReport.docReadsOverlay,
                                    isDark = isDark,
                                    onOpenDoc = onNavigateToDetail
                                )
                            }

                            // SECTION RÉPARTITION DU CATALOGUE PAR TYPE
                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Répartition des Documents par Type",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ElectricBlueGlow.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            "${allDocs.size} au total",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.5.sp,
                                            color = ElectricBlueGlow,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Romans & Littérature",
                                        value = "$novelDocsCount",
                                        color = Color(0xFFF59E0B),
                                        icon = Icons.Filled.AutoStories,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Romans"
                                            selectedTab = 6
                                        }
                                    )
                                    AdminGlassStatCard(
                                        title = "Sujets d'Examens & Corrigés",
                                        value = "$examDocsCount",
                                        color = Color(0xFF0284C7),
                                        icon = Icons.Filled.School,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Sujets"
                                            selectedTab = 6
                                        }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Cours & Manuels",
                                        value = "$courseDocsCount",
                                        color = Color(0xFF10B981),
                                        icon = Icons.Filled.MenuBook,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Cours"
                                            selectedTab = 6
                                        }
                                    )
                                    AdminGlassStatCard(
                                        title = "Fiches & Exercices (TD/TP)",
                                        value = "$exerciseDocsCount",
                                        color = Color(0xFF8B5CF6),
                                        icon = Icons.Filled.EditNote,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Exercices"
                                            selectedTab = 6
                                        }
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Devoirs & Compositions",
                                        value = "$homeworkDocsCount",
                                        color = Color(0xFFEC4899),
                                        icon = Icons.Filled.Assignment,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Devoirs"
                                            selectedTab = 6
                                        }
                                    )
                                    AdminGlassStatCard(
                                        title = "Documents Scannés (Photos)",
                                        value = "$scannedDocsCount",
                                        color = Color(0xFF14B8A6),
                                        icon = Icons.Filled.PhotoLibrary,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            selectedDocTypeFilter = "Scannés"
                                            selectedTab = 6
                                        }
                                    )
                                }
                            }

                            // Widget Demandes de documents en attente
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContactSupport,
                                                    contentDescription = null,
                                                    tint = if (pendingRequestsCount > 0) Color(0xFFEF4444) else ElectricBlueGlow,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Demandes de documents ($pendingRequestsCount en attente)",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = if (pendingRequestsCount > 0)
                                                    "Des élèves ont cherché des documents introuvables. Traitez-les pour les rendre disponibles."
                                                else
                                                    "Toutes les demandes de documents d'élèves ont été traitées.",
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Button(
                                            onClick = { selectedTab = 1 },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (pendingRequestsCount > 0) Color(0xFFEF4444) else ElectricBluePrimary
                                            ),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Consulter", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                    }
                                }
                            }

                            // Widget Top des documents les plus recherchés
                            if (topRequestedDocs.isNotEmpty()) {
                                item {
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 16.dp
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.TrendingUp,
                                                contentDescription = null,
                                                tint = Color(0xFFF59E0B),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Top des documents les plus recherchés par les élèves",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            topRequestedDocs.forEachIndexed { rank, stat ->
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isDark) Color(0x331E293B) else Color(0xFFF8FAFC),
                                                    border = BorderStroke(0.6.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = when (rank) {
                                                                    0 -> Color(0xFFF59E0B)
                                                                    1 -> Color(0xFF94A3B8)
                                                                    2 -> Color(0xFFB45309)
                                                                    else -> ElectricBluePrimary
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Text(
                                                                        text = "${rank + 1}",
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = Color.White
                                                                    )
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = stat.queryTitle,
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = ElectricBluePrimary.copy(alpha = 0.15f)
                                                        ) {
                                                            Text(
                                                                text = "${stat.requestCount} demande(s)",
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = ElectricBlueGlow,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Text(
                                        "Actions d'administration rapides",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { selectedTab = 1 },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.ContactSupport, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Demandes", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 4 },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("APIs IA", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 5 },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Erreurs App", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 7 },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Import PDF", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // TAB 1: DEMANDES DE DOCUMENTS DES ÉLÈVES (REQUÊTES SÉCURISÉES ADMIN)
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // En-tête explicatif
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContactSupport,
                                                    contentDescription = null,
                                                    tint = ElectricBlueGlow,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Demandes de Documents des Élèves",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Titres et sujets recherchés par les élèves et introuvables. Traitez ces demandes pour alerter automatiquement l'élève dès la disponibilité.",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                lineHeight = 16.sp
                                            )
                                        }
                                        if (pendingRequestsCount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xFFEF4444).copy(alpha = 0.2f),
                                                border = BorderStroke(1.dp, Color(0xFFEF4444))
                                            ) {
                                                Text(
                                                    text = "$pendingRequestsCount en attente",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFEF4444),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Statistiques clés des requêtes
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Total requêtes",
                                        value = "${allDocumentRequests.size}",
                                        color = ElectricBlueGlow,
                                        icon = Icons.Filled.Inbox,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "En attente",
                                        value = "$pendingRequestsCount",
                                        color = if (pendingRequestsCount > 0) Color(0xFFEF4444) else Color(0xFF10B981),
                                        icon = Icons.Filled.PendingActions,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Disponibles",
                                        value = "${allDocumentRequests.count { it.status == "FULFILLED" }}",
                                        color = Color(0xFF10B981),
                                        icon = Icons.Filled.CheckCircle,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Top 5 des documents les plus recherchés
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.TrendingUp,
                                            contentDescription = null,
                                            tint = Color(0xFFF59E0B),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Top des documents les plus recherchés",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    if (topRequestedDocs.isEmpty()) {
                                        Text(
                                            text = "Aucune recherche répétée enregistrée pour l'instant.",
                                            fontSize = 11.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            topRequestedDocs.forEachIndexed { rank, stat ->
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isDark) Color(0x331E293B) else Color(0xFFF8FAFC),
                                                    border = BorderStroke(0.6.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                            Surface(
                                                                shape = CircleShape,
                                                                color = when (rank) {
                                                                    0 -> Color(0xFFF59E0B)
                                                                    1 -> Color(0xFF94A3B8)
                                                                    2 -> Color(0xFFB45309)
                                                                    else -> ElectricBluePrimary
                                                                },
                                                                modifier = Modifier.size(20.dp)
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Text(
                                                                        text = "${rank + 1}",
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = Color.White
                                                                    )
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = stat.queryTitle,
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = ElectricBluePrimary.copy(alpha = 0.15f)
                                                        ) {
                                                            Text(
                                                                text = "${stat.requestCount} demande(s)",
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = ElectricBlueGlow,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Filtres et barre de recherche
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = requestSearchQuery,
                                        onValueChange = { requestSearchQuery = it },
                                        placeholder = { Text("Filtrer par titre, élève ou classe...") },
                                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                                        trailingIcon = {
                                            if (requestSearchQuery.isNotBlank()) {
                                                IconButton(onClick = { requestSearchQuery = "" }) {
                                                    Icon(Icons.Filled.Clear, contentDescription = "Effacer", tint = Color.Gray)
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        listOf(
                                            "ALL" to "Toutes (${allDocumentRequests.size})",
                                            "PENDING" to "En attente ($pendingRequestsCount)",
                                            "FULFILLED" to "Disponibles (${allDocumentRequests.count { it.status == "FULFILLED" }})"
                                        ).forEach { (statusKey, label) ->
                                            val isSel = requestFilterStatus == statusKey
                                            FilterChip(
                                                selected = isSel,
                                                onClick = { requestFilterStatus = statusKey },
                                                label = { Text(label, fontSize = 11.5.sp) },
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Liste des demandes filtrées
                            val filteredRequests = allDocumentRequests.filter { req ->
                                val matchesStatus = when (requestFilterStatus) {
                                    "PENDING" -> req.status == "PENDING"
                                    "FULFILLED" -> req.status == "FULFILLED"
                                    else -> true
                                }
                                val q = requestSearchQuery.trim().lowercase()
                                val matchesSearch = q.isBlank() ||
                                    req.queryTitle.lowercase().contains(q) ||
                                    req.studentName.lowercase().contains(q) ||
                                    req.studentGrade.lowercase().contains(q)
                                matchesStatus && matchesSearch
                            }

                            if (filteredRequests.isEmpty()) {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Filled.Inbox,
                                        title = "Aucune demande trouvée",
                                        description = "Toutes les demandes de documents ont été traitées ou aucun filtre ne correspond.",
                                        modifier = Modifier.padding(vertical = 32.dp)
                                    )
                                }
                            } else {
                                items(filteredRequests, key = { it.id }) { req ->
                                    val isPending = req.status == "PENDING"
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 14.dp
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "« ${req.queryTitle} »",
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                    )
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    Text(
                                                        text = "Demandé par : ${req.studentName} • Classe : ${req.studentGrade}",
                                                        fontSize = 11.5.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                    )
                                                    Text(
                                                        text = "Date : ${java.text.SimpleDateFormat("dd/MM/yyyy à HH:mm", java.util.Locale.FRANCE).format(java.util.Date(req.requestedAt))}",
                                                        fontSize = 10.5.sp,
                                                        color = if (isDark) DarkTextTertiary else LightTextTertiary
                                                    )
                                                }

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isPending) Color(0xFFEF4444).copy(alpha = 0.15f) else Color(0xFF10B981).copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, if (isPending) Color(0xFFEF4444).copy(alpha = 0.4f) else Color(0xFF10B981).copy(alpha = 0.4f))
                                                ) {
                                                    Text(
                                                        text = if (isPending) "En attente" else "Disponible",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isPending) Color(0xFFEF4444) else Color(0xFF10B981),
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }

                                            if (!isPending && !req.fulfilledDocTitle.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "Document associé : « ${req.fulfilledDocTitle} »",
                                                    fontSize = 11.5.sp,
                                                    color = Color(0xFF10B981),
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedButton(
                                                    onClick = { requestToDelete = req },
                                                    shape = RoundedCornerShape(8.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BibliobfRed),
                                                    modifier = Modifier.heightIn(min = 38.dp)
                                                ) {
                                                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Supprimer", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }

                                                if (isPending) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Button(
                                                        onClick = {
                                                            requestToFulfill = req
                                                            selectedFulfillDocId = null
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                                        modifier = Modifier.heightIn(min = 38.dp)
                                                    ) {
                                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Marquer disponible", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // TAB 2: GESTION DES ÉLÈVES INSCRITS (PLEIN ÉCRAN SCROLLABLE + FILTRES REPLIABLES)
                        val activeFilterCount = (if (selectedUserGradeFilter != "Tous") 1 else 0) +
                            (if (selectedUserCityFilter != "Toutes") 1 else 0) +
                            (if (userSortBy != "SCORE") 1 else 0)

                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .testTag("admin_students_list")
                        ) {
                            // Search bar
                            item {
                                OutlinedTextField(
                                    value = userSearchQuery,
                                    onValueChange = { userSearchQuery = it },
                                    placeholder = { Text("Rechercher un élève (nom, lycée, ville, email)...") },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                                    trailingIcon = {
                                        if (userSearchQuery.isNotBlank()) {
                                            IconButton(
                                                onClick = { userSearchQuery = "" },
                                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(Icons.Filled.Clear, contentDescription = "Effacer", tint = Color.Gray)
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_students_search")
                                )
                            }

                            // Compact Filter & Sort toggle + counter
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${filteredUsers.size} élève(s) affiché(s)",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (activeFilterCount > 0) {
                                            TextButton(
                                                onClick = {
                                                    selectedUserGradeFilter = "Tous"
                                                    selectedUserCityFilter = "Toutes"
                                                    userSortBy = "SCORE"
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text("Réinitialiser", fontSize = 11.5.sp, color = BibliobfRed)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { showUserFilters = !showUserFilters },
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_toggle_user_filters")
                                        ) {
                                            Icon(
                                                Icons.Filled.Tune,
                                                contentDescription = null,
                                                tint = ElectricBlueGlow,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (activeFilterCount > 0) "Filtres ($activeFilterCount)" else "Filtres & Tri",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ElectricBlueGlow
                                            )
                                        }
                                    }
                                }
                            }

                            // Collapsible Filters Panel (Classe, Ville, Tri)
                            item {
                                AnimatedVisibility(visible = showUserFilters) {
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 16.dp
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                "Classe :",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                val grades = listOf("Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BAC", "Licence")
                                                items(grades) { grade ->
                                                    val isSelected = selectedUserGradeFilter == grade
                                                    FilterChip(
                                                        selected = isSelected,
                                                        onClick = { selectedUserGradeFilter = grade },
                                                        label = { Text(grade, fontSize = 11.sp) },
                                                        modifier = Modifier.heightIn(min = 48.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = ElectricBluePrimary,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }

                                            Text(
                                                "Ville :",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                items(availableUserCities) { city ->
                                                    val isSelected = selectedUserCityFilter == city
                                                    FilterChip(
                                                        selected = isSelected,
                                                        onClick = { selectedUserCityFilter = city },
                                                        label = { Text(city, fontSize = 11.sp) },
                                                        modifier = Modifier.heightIn(min = 48.dp),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = BibliobfTeal,
                                                            selectedLabelColor = Color.White
                                                        )
                                                    )
                                                }
                                            }

                                            Text(
                                                "Classement & Tri d'activité :",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                val sortOptions = listOf(
                                                    Triple("SCORE", "Score global", Icons.Filled.EmojiEvents),
                                                    Triple("RECENT", "Plus récents", Icons.Filled.Schedule),
                                                    Triple("OLDEST", "Plus anciens", Icons.Filled.History),
                                                    Triple("NAME_ASC", "Nom A–Z", Icons.Filled.SortByAlpha),
                                                    Triple("GRADE", "Classe", Icons.Filled.School),
                                                    Triple("ROLE", "Rôle", Icons.Filled.AdminPanelSettings),
                                                    Triple("TIME", "Temps d'étude", Icons.Filled.Timer),
                                                    Triple("READS", "Lectures", Icons.Filled.AutoStories),
                                                    Triple("UPLOADS", "Importations", Icons.Filled.UploadFile),
                                                    Triple("SHARES", "Partages", Icons.Filled.Download)
                                                )
                                                items(sortOptions) { (key, label, sortIcon) ->
                                                    val isSelected = userSortBy == key
                                                    FilterChip(
                                                        selected = isSelected,
                                                        onClick = { userSortBy = key },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = sortIcon,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        },
                                                        label = {
                                                            Text(
                                                                text = label,
                                                                fontSize = 11.sp,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                            )
                                                        },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("admin_user_sort_$key"),
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = if (key == "SCORE") BibliobfOrange else ElectricBluePrimary,
                                                            selectedLabelColor = Color.White,
                                                            selectedLeadingIconColor = Color.White
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (filteredUsers.isEmpty()) {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Filled.PersonOff,
                                        title = "Aucun élève trouvé",
                                        description = "Aucun utilisateur ne correspond à votre filtre de recherche."
                                    )
                                }
                            } else {
                                itemsIndexed(filteredUsers, key = { _, it -> "user_${it.user.id}" }) { index, summary ->
                                    val u = summary.user
                                    val rank = index + 1

                                    LiquidGlassCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { userForDetails = summary },
                                        cornerRadius = 14.dp
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Rank badge (SVG Trophy for Top 3, numeric for 4+)
                                            Surface(
                                                shape = CircleShape,
                                                color = when (rank) {
                                                    1 -> Color(0xFFFFD700).copy(alpha = 0.25f)
                                                    2 -> Color(0xFFC0C0C0).copy(alpha = 0.25f)
                                                    3 -> Color(0xFFCD7F32).copy(alpha = 0.25f)
                                                    else -> ElectricBluePrimary.copy(alpha = 0.1f)
                                                },
                                                border = BorderStroke(
                                                    1.dp,
                                                    when (rank) {
                                                        1 -> Color(0xFFFFD700)
                                                        2 -> Color(0xFFC0C0C0)
                                                        3 -> Color(0xFFCD7F32)
                                                        else -> ElectricBluePrimary.copy(alpha = 0.3f)
                                                    }
                                                ),
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (rank <= 3) {
                                                        Icon(
                                                            imageVector = Icons.Filled.EmojiEvents,
                                                            contentDescription = "Rang $rank",
                                                            tint = when (rank) {
                                                                1 -> Color(0xFFD97706)
                                                                2 -> Color(0xFF64748B)
                                                                else -> Color(0xFFB45309)
                                                            },
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    } else {
                                                        Text(
                                                            text = "#$rank",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(8.dp))

                                            StudentAvatar(
                                                photoUri = u.profilePhotoUri,
                                                fullName = u.fullName,
                                                size = 44.dp,
                                                borderWidth = 1.5.dp
                                            )

                                            Spacer(modifier = Modifier.width(10.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        u.fullName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (u.role == "ADMIN") {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = BibliobfPurple.copy(alpha = 0.2f)
                                                        ) {
                                                            Text("ADMIN", fontSize = 9.sp, color = BibliobfPurple, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                                        }
                                                    }
                                                }

                                                val schoolDisplay = if (u.schoolName.isNotBlank()) u.schoolName else "Lycée non renseigné"
                                                val cityDisplay = if (u.city.isNotBlank()) u.city else "Burkina Faso"
                                                Text(
                                                    "${u.gradeLevel} • $schoolDisplay • $cityDisplay",
                                                    fontSize = 11.sp,
                                                    color = ElectricBlueGlow,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )

                                                if (u.email.isNotBlank()) {
                                                    Text(
                                                        u.email,
                                                        fontSize = 10.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = if (isDark) DarkGlassBorder else LightGlassBorder, thickness = 0.5.dp)
                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Real Stats Badges Grid
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = BibliobfOrange.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, BibliobfOrange.copy(alpha = 0.4f)),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.Timer, contentDescription = null, tint = BibliobfOrange, modifier = Modifier.size(12.dp))
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = formatStudyTime(summary.totalReadingTimeSeconds.toLong()),
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = BibliobfOrange,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = ElectricBluePrimary.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.4f)),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.AutoStories, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(12.dp))
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = "${summary.readDocumentsCount} lu(s)",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = ElectricBlueGlow,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = BibliobfGreen.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.4f)),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.UploadFile, contentDescription = null, tint = BibliobfGreen, modifier = Modifier.size(12.dp))
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = "${summary.uploadsCount} publ.",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = BibliobfGreen,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = BibliobfPurple.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, BibliobfPurple.copy(alpha = 0.4f)),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.Share, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(12.dp))
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = "${summary.downloadsCount} part.",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = BibliobfPurple,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Action Buttons Row (48dp min touch targets)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    notifTargetType = "USER"
                                                    notifTargetUser = u
                                                    notifTitle = "Message personnel à ${u.fullName}"
                                                    selectedTab = 3
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Filled.Send, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Notifier", fontSize = 11.5.sp, color = ElectricBlueGlow, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }

                                            OutlinedButton(
                                                onClick = { userToEdit = u },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Modifier", fontSize = 11.5.sp, color = BibliobfPurple, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }

                                            IconButton(
                                                onClick = { userToDelete = u },
                                                modifier = Modifier
                                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(BibliobfRed.copy(alpha = 0.12f))
                                            ) {
                                                Icon(Icons.Filled.DeleteForever, contentDescription = "Supprimer l'élève", tint = BibliobfRed, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        // TAB 2: CENTRE DE NOTIFICATIONS CIBLÉES & ENVOI RÉEL
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (notifDeliveryMode == "POPUP") ElectricBluePrimary.copy(alpha = 0.2f)
                                                    else BibliobfPurple.copy(alpha = 0.2f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (notifDeliveryMode == "POPUP") Icons.Filled.Campaign else Icons.Filled.NotificationsActive,
                                                contentDescription = null,
                                                tint = if (notifDeliveryMode == "POPUP") ElectricBlueGlow else BibliobfPurple
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = if (notifDeliveryMode == "POPUP") "Envoyer un Popup aux Élèves" else "Diffuser une Notification Réelle",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )
                                            Text(
                                                text = if (notifDeliveryMode == "POPUP") {
                                                    "S'affiche en fenêtre modale au centre de l'écran dès que l'élève ouvre l'app."
                                                } else {
                                                    "Délivrance garantie sur le téléphone de chaque élève ciblé dès qu'il a la connexion."
                                                },
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val modes = listOf(
                                            Triple("NOTIFICATION", "Notification", Icons.Filled.NotificationsActive),
                                            Triple("POPUP", "Popup à l'écran", Icons.Filled.Campaign)
                                        )
                                        modes.forEach { (modeKey, modeLabel, modeIcon) ->
                                            val selected = notifDeliveryMode == modeKey
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .testTag("admin_delivery_mode_${modeKey.lowercase()}")
                                                    .clickable { notifDeliveryMode = modeKey },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (selected) {
                                                    if (modeKey == "POPUP") ElectricBluePrimary else BibliobfPurple
                                                } else {
                                                    if (isDark) Color(0x331E293B) else Color(0x33FFFFFF)
                                                },
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (selected) Color.Transparent else (if (isDark) DarkGlassBorder else LightGlassBorder)
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = modeIcon,
                                                        contentDescription = null,
                                                        tint = if (selected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = modeLabel,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (selected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Target selection card
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Text(
                                        "1. Destinataires ciblés",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val targets = listOf(
                                            Triple("ALL", "Tous les élèves", Icons.Filled.Public),
                                            Triple("GRADE", "Par classe", Icons.Filled.School),
                                            Triple("USER", "Élève spécifique", Icons.Filled.Person)
                                        )
                                        targets.forEach { (type, label, icon) ->
                                            val isSelected = notifTargetType == type
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { notifTargetType = type },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0x331E293B) else Color(0x33FFFFFF)),
                                                border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder))
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Icon(icon, contentDescription = null, tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary), modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        label,
                                                        fontSize = 10.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // If target is GRADE
                                    if (notifTargetType == "GRADE") {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text("Sélectionner la classe ciblée :", fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            val grades = listOf("6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BAC", "CAP", "BEP")
                                            items(grades) { g ->
                                                val isSelected = notifTargetGrade == g
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = { notifTargetGrade = g },
                                                    label = { Text(g, fontSize = 11.sp) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = ElectricBluePrimary,
                                                        selectedLabelColor = Color.White
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    // If target is specific USER
                                    if (notifTargetType == "USER") {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text("Élève sélectionné :", fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                        Spacer(modifier = Modifier.height(4.dp))

                                        if (notifTargetUser != null) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = ElectricBluePrimary.copy(alpha = 0.15f),
                                                border = BorderStroke(1.dp, ElectricBluePrimary)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Filled.Person, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(16.dp))
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            "${notifTargetUser?.fullName} (${notifTargetUser?.gradeLevel} - ${notifTargetUser?.schoolName})",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { notifTargetUser = null },
                                                        modifier = Modifier.size(24.dp)
                                                    ) {
                                                        Icon(Icons.Filled.Close, contentDescription = "Changer", tint = Color.Gray, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                        } else {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                OutlinedTextField(
                                                    value = notifUserSearchQuery,
                                                    onValueChange = { notifUserSearchQuery = it },
                                                    placeholder = { Text("Rechercher un élève par nom, classe...", fontSize = 11.sp) },
                                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricBlueGlow) },
                                                    trailingIcon = {
                                                        if (notifUserSearchQuery.isNotEmpty()) {
                                                            IconButton(onClick = { notifUserSearchQuery = "" }, modifier = Modifier.size(20.dp)) {
                                                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                                                            }
                                                        }
                                                    },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))

                                                val matchingUsers = remember(userSummaries, notifUserSearchQuery) {
                                                    val q = notifUserSearchQuery.trim().lowercase()
                                                    userSummaries.map { it.user }
                                                        .filter { u ->
                                                            q.isBlank() ||
                                                            u.fullName.lowercase().contains(q) ||
                                                            u.gradeLevel.lowercase().contains(q) ||
                                                            u.schoolName.lowercase().contains(q) ||
                                                            u.email.lowercase().contains(q)
                                                        }.take(8)
                                                }

                                                if (matchingUsers.isEmpty()) {
                                                    Text(
                                                        "Aucun élève trouvé pour cette recherche.",
                                                        fontSize = 11.sp,
                                                        color = Color.Gray,
                                                        modifier = Modifier.padding(vertical = 4.dp)
                                                    )
                                                } else {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        matchingUsers.forEach { u ->
                                                            Surface(
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = if (isDark) Color(0x221E293B) else Color(0x11000000),
                                                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .clickable {
                                                                        notifTargetUser = u
                                                                        notifTitle = "Message personnel à ${u.fullName}"
                                                                    }
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Icon(Icons.Filled.Person, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(14.dp))
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Column(modifier = Modifier.weight(1f)) {
                                                                        Text(u.fullName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isDark) DarkTextPrimary else LightTextPrimary)
                                                                        Text("${u.gradeLevel} • ${u.schoolName}", fontSize = 10.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                                                    }
                                                                    Text("Sélectionner", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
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

                            // Notification Type
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Text(
                                        "2. Type & Priorité de la notification",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val categories = listOf(
                                            Pair("SYSTEM", "Information"),
                                            Pair("EXAM_ALERT", "Alerte Examen"),
                                            Pair("STUDY_REMINDER", "Rappel Révision"),
                                            Pair("RECOMMENDATION", "Cours Recommandé"),
                                            Pair("URGENT", "Important & Urgent")
                                        )
                                        items(categories) { (catKey, catLabel) ->
                                            val isSelected = notifCategory == catKey
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { notifCategory = catKey },
                                                label = { Text(catLabel, fontSize = 11.sp) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = if (catKey == "URGENT" || catKey == "EXAM_ALERT") BibliobfRed else BibliobfPurple,
                                                    selectedLabelColor = Color.White
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            // Content Fields & Live Preview
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Text(
                                        "3. Contenu du message",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    OutlinedTextField(
                                        value = notifTitle,
                                        onValueChange = { notifTitle = it },
                                        label = { Text("Titre de la notification") },
                                        placeholder = { Text("Ex: BEPC 2025 - Calendrier officiel publié") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    OutlinedTextField(
                                        value = notifMessage,
                                        onValueChange = { notifMessage = it },
                                        label = { Text("Message complet") },
                                        placeholder = { Text("Détaillez le message, les consignes ou les nouveaux sujets mis à disposition...") },
                                        shape = RoundedCornerShape(12.dp),
                                        minLines = 3,
                                        maxLines = 5,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(modifier = Modifier.height(14.dp))

                                    // Live Phone Preview (Notification OR Modal Popup)
                                    Text(
                                        text = if (notifDeliveryMode == "POPUP") {
                                            "Aperçu du popup sur le téléphone de l'élève :"
                                        } else {
                                            "Aperçu de la notification sur le téléphone de l'élève :"
                                        },
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))

                                    val previewAccent = if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") {
                                        BibliobfRed
                                    } else if (notifDeliveryMode == "POPUP") {
                                        ElectricBlueGlow
                                    } else {
                                        BibliobfPurple
                                    }

                                    if (notifDeliveryMode == "POPUP") {
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = if (isDark) Color(0x990F172A) else Color(0xEEFFFFFF),
                                            border = BorderStroke(1.2.dp, previewAccent.copy(alpha = 0.65f))
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(previewAccent.copy(alpha = 0.16f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") Icons.Filled.Warning else Icons.Filled.Campaign,
                                                        contentDescription = null,
                                                        tint = previewAccent,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Text(
                                                    text = if (notifTitle.isBlank()) "Titre du popup" else notifTitle,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    textAlign = TextAlign.Center
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = if (notifMessage.isBlank()) "Le message complet apparaîtra au centre de l'écran de l'élève..." else notifMessage,
                                                    fontSize = 11.5.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                    textAlign = TextAlign.Center,
                                                    lineHeight = 15.sp
                                                )
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = previewAccent
                                                ) {
                                                    Text(
                                                        text = "Compris",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isDark) Color(0x550F172A) else Color(0xCCFFFFFF),
                                            border = BorderStroke(1.dp, previewAccent)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(previewAccent.copy(alpha = 0.2f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") Icons.Filled.Warning else Icons.Filled.NotificationsActive,
                                                        contentDescription = null,
                                                        tint = previewAccent,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            "BiblioBF • $notifCategory",
                                                            fontSize = 10.sp,
                                                            color = previewAccent,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Text("Maintenant", fontSize = 9.sp, color = Color.Gray)
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        if (notifTitle.isBlank()) "Titre de la notification" else notifTitle,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        if (notifMessage.isBlank()) "Le corps du message apparaîtra ici avec toutes les informations pour l'élève..." else notifMessage,
                                                        fontSize = 11.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                        lineHeight = 15.sp
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    // 3. Moment de diffusion
                                    Text(
                                        "3. Mode d'envoi :",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = ElectricBluePrimary.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.Bolt,
                                                contentDescription = null,
                                                tint = ElectricBlueGlow,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = if (notifDeliveryMode == "POPUP") "Affichage en popup dès ouverture" else "Diffusion instantanée en direct",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ElectricBlueGlow
                                                )
                                                Text(
                                                    text = if (notifDeliveryMode == "POPUP") {
                                                        "Le popup s'ouvrira sur les téléphones ciblés (immédiatement ou à la prochaine ouverture)."
                                                    } else {
                                                        "La notification part à la seconde sur les téléphones des élèves (alerte écran verrouillé)."
                                                    },
                                                    fontSize = 11.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(16.dp))

                                    LiquidGlassButton(
                                        text = when {
                                            isSendingNotification -> "Diffusion en cours..."
                                            notifDeliveryMode == "POPUP" -> "Envoyer le popup"
                                            else -> "Diffuser la notification"
                                        },
                                        icon = if (isSendingNotification) null else if (notifDeliveryMode == "POPUP") Icons.Filled.Campaign else Icons.Filled.Send,
                                        isLoading = isSendingNotification,
                                        onClick = {
                                            if (notifTitle.isBlank() || notifMessage.isBlank()) {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("Veuillez saisir un titre et un message")
                                                }
                                                return@LiquidGlassButton
                                            }

                                            if (notifTargetType == "USER" && notifTargetUser == null) {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar("Veuillez sélectionner un élève")
                                                }
                                                return@LiquidGlassButton
                                            }

                                            isSendingNotification = true
                                            val effectiveCategory = if (notifDeliveryMode == "POPUP") {
                                                val mappedStyle = when (notifCategory) {
                                                    "URGENT" -> "URGENT"
                                                    "EXAM_ALERT" -> "EXAM_ALERT"
                                                    "RECOMMENDATION" -> "RECOMMENDATION"
                                                    else -> "INFO"
                                                }
                                                com.example.util.AdminPopupManager.buildPopupCategory(mappedStyle)
                                            } else {
                                                notifCategory
                                            }
                                            coroutineScope.launch {
                                                val result = repository.adminSendTargetedNotification(
                                                    context = context,
                                                    targetType = notifTargetType,
                                                    targetGrade = if (notifTargetType == "GRADE") notifTargetGrade else null,
                                                    targetUserId = if (notifTargetType == "USER") notifTargetUser?.id else null,
                                                    title = notifTitle.trim(),
                                                    message = notifMessage.trim(),
                                                    category = effectiveCategory,
                                                    targetDocId = notifSelectedDocId,
                                                    scheduledFor = null
                                                )

                                                isSendingNotification = false
                                                result.fold(
                                                    onSuccess = { count ->
                                                        val okMsg = if (notifDeliveryMode == "POPUP") {
                                                            "Popup envoyé avec succès à $count élève(s) !"
                                                        } else {
                                                            "Notification diffusée avec succès à $count élève(s) !"
                                                        }
                                                        snackbarHostState.showSnackbar(okMsg)
                                                        notifTitle = ""
                                                        notifMessage = ""
                                                    },
                                                    onFailure = { err ->
                                                        snackbarHostState.showSnackbar("Erreur lors de l'envoi : ${err.message}")
                                                    }
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("btn_admin_send_broadcast")
                                    )
                                }
                            }

                            item {
                                var publishVersionCode by remember {
                                    mutableStateOf((com.example.BuildConfig.VERSION_CODE + 1).toString())
                                }
                                var publishVersionName by remember {
                                    mutableStateOf("1.0.${com.example.BuildConfig.VERSION_CODE + 1}")
                                }
                                var publishReleaseNotes by remember {
                                    mutableStateOf("Nouvelles améliorations, rapidité et corrections de bugs.")
                                }
                                var isPublishingUpdate by remember { mutableStateOf(false) }
                                var livePublishedInfo by remember { mutableStateOf<com.example.util.AppUpdateInfo?>(null) }
                                var isLoadingLiveStatus by remember { mutableStateOf(true) }

                                LaunchedEffect(Unit) {
                                    isLoadingLiveStatus = true
                                    livePublishedInfo = com.example.util.AppUpdateChecker.fetchPublishedVersionStatus(context)
                                    isLoadingLiveStatus = false
                                }

                                LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.SystemUpdate,
                                                contentDescription = null,
                                                tint = BibliobfGreen,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = "Mise à jour Play Store",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                                Text(
                                                    text = "Version installée : ${com.example.BuildConfig.VERSION_NAME} (Code ${com.example.BuildConfig.VERSION_CODE}). Saisissez un code supérieur pour notifier les élèves.",
                                                    fontSize = 11.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))

                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (livePublishedInfo != null) BibliobfGreen.copy(alpha = 0.12f) else Color.Gray.copy(alpha = 0.12f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (livePublishedInfo != null) BibliobfGreen.copy(alpha = 0.4f) else Color.Gray.copy(alpha = 0.25f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = when {
                                                    isLoadingLiveStatus -> "Vérification de la version en ligne..."
                                                    livePublishedInfo != null -> "Actuellement en ligne : v${livePublishedInfo!!.latestVersionName} (Code ${livePublishedInfo!!.latestVersionCode})"
                                                    else -> "Aucune mise à jour publiée en ligne pour le moment."
                                                },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (livePublishedInfo != null) BibliobfGreen else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = publishVersionCode,
                                                onValueChange = { publishVersionCode = it.filter { ch -> ch.isDigit() } },
                                                label = { Text("Code version") },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            OutlinedTextField(
                                                value = publishVersionName,
                                                onValueChange = { publishVersionName = it },
                                                label = { Text("Nom (ex: 1.0.${com.example.BuildConfig.VERSION_CODE + 1})") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1.4f),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))

                                        OutlinedTextField(
                                            value = publishReleaseNotes,
                                            onValueChange = { publishReleaseNotes = it },
                                            label = { Text("Nouveautés de cette version") },
                                            minLines = 2,
                                            maxLines = 4,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp)
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        LiquidGlassButton(
                                            text = if (isPublishingUpdate) "Publication..." else "Publier l'alerte Play Store",
                                            icon = if (isPublishingUpdate) null else Icons.Filled.Publish,
                                            isLoading = isPublishingUpdate,
                                            onClick = {
                                                val codeInt = publishVersionCode.toIntOrNull()
                                                if (codeInt == null || codeInt < 1 || publishVersionName.isBlank()) {
                                                    coroutineScope.launch {
                                                        snackbarHostState.showSnackbar("Veuillez saisir un code et un nom de version valides.")
                                                    }
                                                    return@LiquidGlassButton
                                                }
                                                isPublishingUpdate = true
                                                coroutineScope.launch {
                                                    val res = com.example.util.AppUpdateChecker.publishPlayStoreVersion(
                                                        context = context,
                                                        latestVersionCode = codeInt,
                                                        latestVersionName = publishVersionName,
                                                        releaseNotes = publishReleaseNotes
                                                    )
                                                    isPublishingUpdate = false
                                                    res.fold(
                                                        onSuccess = {
                                                            livePublishedInfo = com.example.util.AppUpdateChecker.fetchPublishedVersionStatus(context)
                                                            snackbarHostState.showSnackbar("Version ${publishVersionName.trim()} ($codeInt) publiée ! Les élèves verront le popup.")
                                                        },
                                                        onFailure = { err ->
                                                            snackbarHostState.showSnackbar(err.message ?: "Erreur lors de la publication.")
                                                        }
                                                    )
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("btn_admin_publish_update")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        // TAB 4: APIs IA, CLÉS GEMINI / VERTEX EXPRESS & TÉLÉMÉTRIE
                        val configVersion by com.example.data.ai.RemoteApiKeyManager.configVersionFlow.collectAsStateWithLifecycle()
                        val cloudSyncStatus by com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.collectAsStateWithLifecycle()
                        var refreshCounter by remember { mutableIntStateOf(0) }
                        var isRefreshingStats by remember { mutableStateOf(false) }
                        var isPublishingCloud by remember { mutableStateOf(false) }
                        var isTestingAllKeys by remember { mutableStateOf(false) }
                        var isTestingLiveQuiz by remember { mutableStateOf(false) }
                        var liveQuizProbeResult by remember {
                            mutableStateOf<com.example.data.ai.AiEducationalTutor.Companion.LiveQuizProbeResult?>(null)
                        }
                        var testingSingleKeyHash by remember { mutableStateOf<String?>(null) }
                        var isSyncingRemoteUrl by remember { mutableStateOf(false) }
                        var showAddKeyDialog by remember { mutableStateOf(false) }
                        var newApiKeyInput by remember { mutableStateOf("") }
                        var isAddingKey by remember { mutableStateOf(false) }
                        var remoteUrlInput by remember {
                            mutableStateOf(com.example.data.ai.RemoteApiKeyManager.getCustomGithubConfigUrl(context))
                        }
                        var telemetrySummary by remember {
                            mutableStateOf(com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context))
                        }
                        var liveDiagnosticsByKeyId by remember {
                            mutableStateOf<Map<String, com.example.data.ai.RemoteApiKeyManager.KeyDiagnosticResult>>(emptyMap())
                        }

                        val keyHealthList = remember(configVersion, refreshCounter, telemetrySummary) {
                            com.example.data.ai.RemoteApiKeyManager.getKeyHealthStatus(context)
                        }

                        LaunchedEffect(Unit) {
                            com.example.data.ai.RemoteApiKeyManager.prefetchIfNeeded(context)
                            com.example.data.ai.RemoteApiKeyManager.forceRefreshNow(context)
                            telemetrySummary = com.example.data.ai.RemoteApiKeyManager.refreshCloudAiStats(context)
                            refreshCounter++
                        }

                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(
                                                    imageVector = Icons.Filled.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = ElectricBlueGlow,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Service IA & Clés API",
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 16.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = ElectricBluePrimary.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "${keyHealthList.count { it.isEnabled }}/${keyHealthList.size} active(s)",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ElectricBlueGlow,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        val syncBannerColor = when (cloudSyncStatus.state) {
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.SYNCED -> Color(0xFF10B981)
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR -> BibliobfRed
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.OFFLINE_LOCAL_ONLY -> BibliobfOrange
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.IDLE -> ElectricBlueGlow
                                        }
                                        val syncBannerIcon = when (cloudSyncStatus.state) {
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.SYNCED -> Icons.Filled.CloudDone
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR -> Icons.Filled.CloudOff
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.OFFLINE_LOCAL_ONLY -> Icons.Filled.WifiOff
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.IDLE -> Icons.Filled.CloudSync
                                        }
                                        val syncBannerText = when (cloudSyncStatus.state) {
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.SYNCED ->
                                                "Cloud synchronisé (${cloudSyncStatus.cloudKeysCount} clé(s) reçues par les élèves)"
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR ->
                                                "Échec publication Cloud : ${cloudSyncStatus.lastError ?: "vérifiez firestore.rules"}"
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.OFFLINE_LOCAL_ONLY ->
                                                "Hors ligne • Clés enregistrées localement en attente de réseau"
                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.IDLE ->
                                                "Relais Round-Robin actif • Bascule rapide multi-clés activée"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = syncBannerColor.copy(alpha = 0.14f),
                                            border = BorderStroke(0.8.dp, syncBannerColor.copy(alpha = 0.4f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = syncBannerIcon,
                                                    contentDescription = null,
                                                    tint = syncBannerColor,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = syncBannerText,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = syncBannerColor,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (isPublishingCloud) return@OutlinedButton
                                                isPublishingCloud = true
                                                coroutineScope.launch {
                                                    val res = com.example.data.ai.RemoteApiKeyManager.republishAndVerifyCloudConfig(context)
                                                    isPublishingCloud = false
                                                    refreshCounter++
                                                    res.fold(
                                                        onSuccess = { st ->
                                                            snackbarHostState.showSnackbar(
                                                                "Publication Cloud confirmée (${st.cloudKeysCount} clé(s) actives pour les élèves)."
                                                            )
                                                        },
                                                        onFailure = { err ->
                                                            snackbarHostState.showSnackbar(
                                                                "Échec Cloud : ${err.message ?: "vérifiez les règles Firestore."}"
                                                            )
                                                        }
                                                    )
                                                }
                                            },
                                            enabled = !isPublishingCloud,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_publish_verify_cloud_ai_btn")
                                        ) {
                                            if (isPublishingCloud) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isPublishingCloud) "Publication & vérification..." else "Publier & vérifier vers les élèves",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Requêtes IA",
                                        value = "${telemetrySummary.totalRequests}",
                                        color = ElectricBlueGlow,
                                        icon = Icons.Filled.Bolt,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Réussites",
                                        value = "${telemetrySummary.totalSuccesses}",
                                        color = Color(0xFF10B981),
                                        icon = Icons.Filled.CheckCircle,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdminGlassStatCard(
                                        title = "Saturation quota",
                                        value = "${telemetrySummary.totalQuota429s}",
                                        color = BibliobfOrange,
                                        icon = Icons.Filled.Speed,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Erreurs / Refus",
                                        value = "${telemetrySummary.totalErrors}",
                                        color = BibliobfRed,
                                        icon = Icons.Filled.ErrorOutline,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showAddKeyDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreen),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("admin_add_api_key_btn")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Ajouter clé",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            if (isTestingAllKeys) return@Button
                                            isTestingAllKeys = true
                                            coroutineScope.launch {
                                                val results = com.example.data.ai.RemoteApiKeyManager.diagnoseAllKeys(context)
                                                val updatedMap = liveDiagnosticsByKeyId.toMutableMap()
                                                results.forEach { updatedMap[it.keyId] = it }
                                                liveDiagnosticsByKeyId = updatedMap
                                                telemetrySummary = com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context)
                                                refreshCounter++
                                                isTestingAllKeys = false
                                                val okCount = results.count { it.working }
                                                snackbarHostState.showSnackbar(
                                                    if (results.isEmpty()) "Aucune clé active à tester."
                                                    else "$okCount/${results.size} clé(s) opérationnelle(s)."
                                                )
                                            }
                                        },
                                        enabled = !isTestingAllKeys,
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("admin_test_all_keys_btn")
                                    ) {
                                        if (isTestingAllKeys) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                        } else {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isTestingAllKeys) "Test..." else "Tester tout",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            item {
                                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Quiz,
                                                    contentDescription = null,
                                                    tint = ElectricBlueGlow,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Vérification réelle des Quiz",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    if (isTestingLiveQuiz) return@OutlinedButton
                                                    isTestingLiveQuiz = true
                                                    coroutineScope.launch {
                                                        val probe = com.example.data.ai.AiEducationalTutor.runLiveQuizProbe(context)
                                                        liveQuizProbeResult = probe
                                                        telemetrySummary = com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context)
                                                        refreshCounter++
                                                        isTestingLiveQuiz = false
                                                        snackbarHostState.showSnackbar(
                                                            if (probe.working) "Quiz réel OK (${probe.latencyMs} ms)"
                                                            else "Échec test Quiz : ${probe.diagnosticMessage}"
                                                        )
                                                    }
                                                },
                                                enabled = !isTestingLiveQuiz,
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("admin_test_live_quiz_btn")
                                            ) {
                                                if (isTestingLiveQuiz) {
                                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                                } else {
                                                    Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                                }
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isTestingLiveQuiz) "Test..." else "Tester Quiz",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        val probe = liveQuizProbeResult
                                        if (probe == null) {
                                            Text(
                                                text = "Lance un vrai test de génération de 3 questions QCM avec le relais multi-clés pour mesurer la rapidité et vérifier la réponse JSON.",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        } else {
                                            val probeColor = if (probe.working) Color(0xFF10B981) else BibliobfRed
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = probeColor.copy(alpha = 0.12f),
                                                border = BorderStroke(0.8.dp, probeColor.copy(alpha = 0.4f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = probe.diagnosticMessage,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = probeColor
                                                    )
                                                    if (probe.keyMasked.isNotBlank() || probe.modelName.isNotBlank()) {
                                                        Text(
                                                            text = "Clé : ${probe.keyMasked.ifBlank { "-" }}  •  ${probe.endpointLabel.ifBlank { "-" }}  •  ${probe.modelName.ifBlank { "-" }}",
                                                            fontSize = 11.sp,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                        )
                                                    }
                                                    probe.questionPreviews.forEachIndexed { idx, qText ->
                                                        Text(
                                                            text = "${idx + 1}. $qText",
                                                            fontSize = 11.sp,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.CloudSync,
                                                contentDescription = null,
                                                tint = ElectricBlueGlow,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Source distante (api-keys.json)",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedTextField(
                                            value = remoteUrlInput,
                                            onValueChange = { remoteUrlInput = it },
                                            placeholder = { Text("https://.../api-keys.json", fontSize = 12.sp) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("admin_remote_keys_url_input")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (isSyncingRemoteUrl) return@OutlinedButton
                                                    isSyncingRemoteUrl = true
                                                    coroutineScope.launch {
                                                        val res = com.example.data.ai.RemoteApiKeyManager.syncRemoteConfigUrlNow(
                                                            context = context,
                                                            urlInput = remoteUrlInput
                                                        )
                                                        isSyncingRemoteUrl = false
                                                        refreshCounter++
                                                        res.fold(
                                                            onSuccess = { count ->
                                                                snackbarHostState.showSnackbar("URL synchronisée ($count clé(s) trouvée(s)).")
                                                            },
                                                            onFailure = { err ->
                                                                snackbarHostState.showSnackbar(err.message ?: "Échec de synchronisation.")
                                                            }
                                                        )
                                                    }
                                                },
                                                enabled = !isSyncingRemoteUrl,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("admin_sync_remote_url_btn")
                                            ) {
                                                if (isSyncingRemoteUrl) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                } else {
                                                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Synchro URL",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    if (isRefreshingStats) return@OutlinedButton
                                                    isRefreshingStats = true
                                                    coroutineScope.launch {
                                                        telemetrySummary = com.example.data.ai.RemoteApiKeyManager.refreshCloudAiStats(context)
                                                        refreshCounter++
                                                        isRefreshingStats = false
                                                        snackbarHostState.showSnackbar("Statistiques actualisées.")
                                                    }
                                                },
                                                enabled = !isRefreshingStats,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("admin_refresh_ai_stats_button")
                                            ) {
                                                if (isRefreshingStats) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                } else {
                                                    Icon(Icons.Filled.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Actualiser stats",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (keyHealthList.isEmpty()) {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Filled.VpnKey,
                                        title = "Aucune clé API configurée",
                                        description = "Ajoute une clé Gemini (AIza...) ou Vertex Express (AQ....) pour activer le secours multi-clés."
                                    )
                                }
                            } else {
                                items(keyHealthList, key = { it.rawKey }) { keyInfo ->
                                    val keyHash = remember(keyInfo.rawKey) { keyInfo.metrics.keyId }
                                    val liveDiag = liveDiagnosticsByKeyId[keyHash]
                                    val isTestingThis = testingSingleKeyHash == keyHash
                                    val statusColor = when (keyInfo.status) {
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.ACTIVE -> Color(0xFF10B981)
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.COOLDOWN_429 -> BibliobfOrange
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.REJECTED -> BibliobfRed
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.DISABLED -> Color(0xFF64748B)
                                    }
                                    val statusLabel = when (keyInfo.status) {
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.ACTIVE -> "ACTIVE"
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.COOLDOWN_429 -> "QUOTA 429"
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.REJECTED -> "REFUSÉE"
                                        com.example.data.ai.RemoteApiKeyManager.KeyStatus.DISABLED -> "DÉSACTIVÉE"
                                    }

                                    LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.VpnKey,
                                                        contentDescription = null,
                                                        tint = statusColor,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Column {
                                                        Text(
                                                            text = keyInfo.maskedPreview,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.sp,
                                                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                            maxLines = 1
                                                        )
                                                        Text(
                                                            text = if (keyInfo.isBuiltInFallback) {
                                                                "${keyInfo.providerLabel} • Intégrée"
                                                            } else {
                                                                keyInfo.providerLabel
                                                            },
                                                            fontSize = 11.sp,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                        )
                                                    }
                                                }

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = statusColor.copy(alpha = 0.16f),
                                                    border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.45f))
                                                ) {
                                                    Text(
                                                        text = statusLabel,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = statusColor,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }

                                            val m = keyInfo.metrics
                                            Text(
                                                text = "Req: ${m.requests}  •  OK: ${m.successes}  •  429: ${m.quota429s}  •  Err: ${m.authErrors + m.otherErrors}",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )

                                            val diagText = liveDiag?.let { d ->
                                                "${d.diagnosticMessage} (${d.latencyMs} ms)"
                                            } ?: m.lastDiagnostic
                                            if (diagText.isNotBlank()) {
                                                val diagIsOk = liveDiag?.working == true || (liveDiag == null && m.lastHttpCode == 200)
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = (if (diagIsOk) Color(0xFF10B981) else BibliobfRed).copy(alpha = 0.10f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = diagText,
                                                        fontSize = 11.sp,
                                                        color = if (diagIsOk) Color(0xFF10B981) else BibliobfRed,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Switch(
                                                        checked = keyInfo.isEnabled,
                                                        onCheckedChange = { checked ->
                                                            coroutineScope.launch {
                                                                val res = com.example.data.ai.RemoteApiKeyManager.setKeyEnabled(
                                                                    context = context,
                                                                    rawKey = keyInfo.rawKey,
                                                                    enabled = checked
                                                                )
                                                                refreshCounter++
                                                                val cloudErr = com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.value.let { st ->
                                                                    if (st.state == com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR) st.lastError else null
                                                                }
                                                                res.fold(
                                                                    onSuccess = {
                                                                        snackbarHostState.showSnackbar(
                                                                            if (cloudErr != null) "Local OK, mais erreur Cloud : $cloudErr"
                                                                            else if (checked) "Clé activée et publiée sur le Cloud." else "Clé désactivée et publiée sur le Cloud."
                                                                        )
                                                                    },
                                                                    onFailure = { err ->
                                                                        snackbarHostState.showSnackbar(err.message ?: "Erreur mise à jour.")
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = if (keyInfo.isEnabled) "Active" else "En pause",
                                                        fontSize = 12.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                    )
                                                }

                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            if (isTestingThis) return@OutlinedButton
                                                            testingSingleKeyHash = keyHash
                                                            coroutineScope.launch {
                                                                val diag = com.example.data.ai.RemoteApiKeyManager.diagnoseSingleKey(
                                                                    context = context,
                                                                    rawKey = keyInfo.rawKey
                                                                )
                                                                liveDiagnosticsByKeyId = liveDiagnosticsByKeyId + (keyHash to diag)
                                                                telemetrySummary = com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context)
                                                                refreshCounter++
                                                                testingSingleKeyHash = null
                                                                snackbarHostState.showSnackbar(
                                                                    if (diag.working) "Clé OK (${diag.latencyMs} ms)"
                                                                    else "Échec test : ${diag.diagnosticMessage}"
                                                                )
                                                            }
                                                        },
                                                        enabled = !isTestingThis,
                                                        shape = RoundedCornerShape(10.dp),
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) {
                                                        if (isTestingThis) {
                                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                                        } else {
                                                            Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        }
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Tester", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                                    }

                                                    IconButton(
                                                        onClick = {
                                                            coroutineScope.launch {
                                                                val res = com.example.data.ai.RemoteApiKeyManager.deleteConfiguredKey(
                                                                    context = context,
                                                                    rawKey = keyInfo.rawKey
                                                                )
                                                                refreshCounter++
                                                                val cloudErr = com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.value.let { st ->
                                                                    if (st.state == com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR) st.lastError else null
                                                                }
                                                                res.fold(
                                                                    onSuccess = {
                                                                        snackbarHostState.showSnackbar(
                                                                            if (cloudErr != null) "Local OK, mais erreur Cloud : $cloudErr"
                                                                            else if (keyInfo.isBuiltInFallback) "Clé intégrée désactivée sur le Cloud."
                                                                            else "Clé supprimée et synchronisée sur le Cloud."
                                                                        )
                                                                    },
                                                                    onFailure = { err ->
                                                                        snackbarHostState.showSnackbar(err.message ?: "Erreur lors de la suppression.")
                                                                    }
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.DeleteOutline,
                                                            contentDescription = "Supprimer cette clé",
                                                            tint = BibliobfRed
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (showAddKeyDialog) {
                            AlertDialog(
                                onDismissRequest = { if (!isAddingKey) showAddKeyDialog = false },
                                title = {
                                    Text(
                                        text = "Ajouter une clé API IA",
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Saisis une clé Gemini (AIza...) ou Vertex Express (AQ....). Tu peux en coller plusieurs séparées par des virgules.",
                                            fontSize = 12.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                        OutlinedTextField(
                                            value = newApiKeyInput,
                                            onValueChange = { newApiKeyInput = it },
                                            placeholder = { Text("AIza... ou AQ....") },
                                            singleLine = false,
                                            maxLines = 3,
                                            enabled = !isAddingKey,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("admin_new_api_key_field")
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            if (isAddingKey) return@Button
                                            val rawInput = newApiKeyInput.trim()
                                            isAddingKey = true
                                            coroutineScope.launch {
                                                val res = com.example.data.ai.RemoteApiKeyManager.addConfiguredKey(
                                                    context = context,
                                                    rawKeyInput = rawInput
                                                )
                                                res.fold(
                                                    onSuccess = {
                                                        val addedKeys = com.example.data.ai.RemoteApiKeyManager.splitAndFilterKeys(rawInput)
                                                        val firstDiag = addedKeys.firstOrNull()?.let { k ->
                                                            com.example.data.ai.RemoteApiKeyManager.diagnoseSingleKey(context, k)
                                                        }
                                                        if (firstDiag != null) {
                                                            liveDiagnosticsByKeyId = liveDiagnosticsByKeyId + (firstDiag.keyId to firstDiag)
                                                        }
                                                        telemetrySummary = com.example.data.ai.RemoteApiKeyManager.getTelemetrySummary(context)
                                                        refreshCounter++
                                                        isAddingKey = false
                                                        newApiKeyInput = ""
                                                        showAddKeyDialog = false
                                                        val cloudSt = com.example.data.ai.RemoteApiKeyManager.cloudSyncStatusFlow.value
                                                        val cloudNote = when (cloudSt.state) {
                                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.SYNCED -> " • Publiée sur le Cloud"
                                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.CLOUD_ERROR -> " • Échec Cloud : ${cloudSt.lastError ?: "règles Firestore"}"
                                                            com.example.data.ai.RemoteApiKeyManager.CloudSyncState.OFFLINE_LOCAL_ONLY -> " • Locale (hors ligne)"
                                                            else -> ""
                                                        }
                                                        snackbarHostState.showSnackbar(
                                                            when {
                                                                firstDiag?.working == true -> "Clé validée (${firstDiag.latencyMs} ms)$cloudNote"
                                                                firstDiag != null -> "Clé ajoutée (test : ${firstDiag.diagnosticMessage})$cloudNote"
                                                                else -> "Clé ajoutée$cloudNote"
                                                            }
                                                        )
                                                    },
                                                    onFailure = { err ->
                                                        isAddingKey = false
                                                        snackbarHostState.showSnackbar(err.message ?: "Clé invalide.")
                                                    }
                                                )
                                            }
                                        },
                                        enabled = !isAddingKey && newApiKeyInput.isNotBlank()
                                    ) {
                                        if (isAddingKey) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }
                                        Text("Ajouter & tester", maxLines = 1, softWrap = false)
                                    }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = { showAddKeyDialog = false },
                                        enabled = !isAddingKey
                                    ) {
                                        Text("Annuler")
                                    }
                                }
                            )
                        }
                    }

                    5 -> {
                        // TAB 5: CENTRE DE SURVEILLANCE DES ERREURS & CRASHS (SILENCIEUX CÔTÉ ÉLÈVE)
                        val filteredErrors = remember(appErrorsList, appErrorCategoryFilter, appErrorStatusFilter) {
                            appErrorsList.filter { err ->
                                val matchesStatus = when (appErrorStatusFilter) {
                                    "OPEN" -> !err.status.equals("RESOLVED", ignoreCase = true)
                                    "RESOLVED" -> err.status.equals("RESOLVED", ignoreCase = true)
                                    else -> true
                                }
                                val matchesCategory = appErrorCategoryFilter == "ALL" ||
                                    err.category.equals(appErrorCategoryFilter, ignoreCase = true)
                                matchesStatus && matchesCategory
                            }
                        }

                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.BugReport, contentDescription = null, tint = BibliobfOrange, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    "Analyseur d'Erreurs & Crashs",
                                                    fontWeight = FontWeight.Black,
                                                    fontSize = 15.5.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                            }
                                            Text(
                                                "${openErrorsCount} ouverte(s) • ${appErrorsList.size - openErrorsCount} résolue(s). Détectés automatiquement chez les élèves sans afficher d'erreur technique.",
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (isLoadingAppErrors) return@IconButton
                                                isLoadingAppErrors = true
                                                coroutineScope.launch {
                                                    appErrorsList = firebaseService.fetchAppErrors(120)
                                                    isLoadingAppErrors = false
                                                }
                                            }
                                        ) {
                                            if (isLoadingAppErrors) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Filled.Refresh, contentDescription = "Actualiser erreurs", tint = ElectricBlueGlow)
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val statuses = listOf("OPEN" to "Ouvertes", "RESOLVED" to "Résolues", "ALL" to "Toutes")
                                        items(statuses) { (code, label) ->
                                            FilterChip(
                                                selected = appErrorStatusFilter == code,
                                                onClick = { appErrorStatusFilter = code },
                                                label = { Text(label, fontSize = 11.5.sp) }
                                            )
                                        }
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val cats = listOf(
                                            "ALL" to "Toutes",
                                            "CRASH" to "Crashs",
                                            "DOCUMENT" to "Documents",
                                            "AI" to "IA",
                                            "THUMBNAIL" to "Miniatures",
                                            "NETWORK" to "Réseau"
                                        )
                                        items(cats) { (code, label) ->
                                            FilterChip(
                                                selected = appErrorCategoryFilter == code,
                                                onClick = { appErrorCategoryFilter = code },
                                                label = { Text(label, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (filteredErrors.isEmpty()) {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Filled.CheckCircle,
                                        title = "Aucune erreur dans cette vue",
                                        description = "L'analyseur remontera automatiquement ici tout crash, PDF illisible, miniature morte ou panne IA."
                                    )
                                }
                            } else {
                                items(filteredErrors, key = { "err_${it.id}" }) { err ->
                                    val isResolved = err.status.equals("RESOLVED", ignoreCase = true)
                                    val catColor = when (err.category.uppercase()) {
                                        "CRASH" -> BibliobfRed
                                        "DOCUMENT" -> BibliobfOrange
                                        "AI" -> BibliobfPurple
                                        "THUMBNAIL" -> ElectricBlueGlow
                                        else -> Color(0xFF14B8A6)
                                    }
                                    val isExpanded = expandedErrorIds.contains(err.id)

                                    LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = catColor.copy(alpha = 0.16f)
                                                    ) {
                                                        Text(
                                                            err.category,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = catColor,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = (if (isResolved) Color(0xFF10B981) else BibliobfRed).copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            if (isResolved) "Résolue" else "Ouverte",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isResolved) Color(0xFF10B981) else BibliobfRed,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = ElectricBluePrimary.copy(alpha = 0.15f)
                                                ) {
                                                    Text(
                                                        text = "×${err.occurrences}",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = ElectricBlueGlow,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }

                                            Text(
                                                text = err.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )

                                            if (err.docTitle.isNotBlank() || err.docId.isNotBlank()) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "Document : ${err.docTitle.ifBlank { err.docId }}",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = ElectricBlueGlow,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                                    )
                                                    if (err.docId.isNotBlank()) {
                                                        TextButton(
                                                            onClick = { onNavigateToDetail(err.docId) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Text("Ouvrir doc", fontSize = 11.sp)
                                                        }
                                                    }
                                                }
                                            }

                                            val errorTimeText = remember(err.updatedAt, err.createdAt) {
                                                val ts = if (err.updatedAt > 0L) err.updatedAt else err.createdAt
                                                if (ts > 0L) {
                                                    try {
                                                        java.text.SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", java.util.Locale.FRANCE)
                                                            .format(java.util.Date(ts))
                                                    } catch (_: Throwable) {
                                                        ""
                                                    }
                                                } else ""
                                            }
                                            val userDisplay = buildString {
                                                val name = err.userName.trim()
                                                val idShort = err.userId.trim().take(18)
                                                val grade = err.userGrade.trim()
                                                if (name.isNotBlank()) append(name)
                                                else if (idShort.isNotBlank()) append(idShort)
                                                else append("Non connecté")
                                                if (grade.isNotBlank()) append(" ($grade)")
                                            }
                                            val deviceDisplay = when {
                                                err.deviceModel.isNotBlank() && err.deviceBrand.isNotBlank() &&
                                                    !err.deviceModel.startsWith(err.deviceBrand, ignoreCase = true) ->
                                                    "${err.deviceBrand} ${err.deviceModel}"
                                                err.deviceModel.isNotBlank() -> err.deviceModel
                                                err.deviceBrand.isNotBlank() -> err.deviceBrand
                                                else -> ""
                                            }
                                            val identityLine = listOfNotNull(
                                                "Utilisateur : $userDisplay",
                                                errorTimeText.takeIf { it.isNotBlank() }?.let { "Heure : $it" }
                                            ).joinToString(" • ")
                                            Text(
                                                text = identityLine,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isDark) DarkTextPrimary.copy(alpha = 0.85f) else LightTextPrimary.copy(alpha = 0.85f)
                                            )
                                            val metaLine = listOfNotNull(
                                                deviceDisplay.takeIf { it.isNotBlank() }?.let { "Appareil : $it" },
                                                err.androidVersion.takeIf { it.isNotBlank() },
                                                err.screen.takeIf { it.isNotBlank() }?.let { "Écran : $it" },
                                                err.appVersion.takeIf { it.isNotBlank() }?.let { "v$it" }
                                            ).joinToString(" • ")
                                            if (metaLine.isNotBlank()) {
                                                Text(
                                                    text = metaLine,
                                                    fontSize = 10.5.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }

                                            if (err.details.isNotBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isDark) Color(0x331E293B) else Color(0xFFF1F5F9),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            expandedErrorIds = if (isExpanded) expandedErrorIds - err.id else expandedErrorIds + err.id
                                                        }
                                                ) {
                                                    Text(
                                                        text = err.details,
                                                        fontSize = 10.5.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                        maxLines = if (isExpanded) 25 else 3,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(8.dp)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        coroutineScope.launch {
                                                            val ok = firebaseService.deleteAppError(err.id)
                                                            if (ok) {
                                                                appErrorsList = appErrorsList.filterNot { it.id == err.id }
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Text("Supprimer", color = BibliobfRed, fontSize = 11.5.sp)
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Button(
                                                    onClick = {
                                                        val targetStatus = if (isResolved) "OPEN" else "RESOLVED"
                                                        coroutineScope.launch {
                                                            val ok = firebaseService.updateAppErrorStatus(err.id, targetStatus)
                                                            if (ok) {
                                                                appErrorsList = appErrorsList.map {
                                                                    if (it.id == err.id) it.copy(status = targetStatus) else it
                                                                }
                                                            }
                                                        }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = if (isResolved) BibliobfOrange else Color(0xFF10B981)
                                                    ),
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        if (isResolved) "Rouvrir" else "Marquer résolue",
                                                        color = Color.White,
                                                        fontSize = 11.5.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    6 -> {
                        // TAB 6: GESTION COMPLÈTE, RÉPARATION MINIATURES & SUPPRESSION DES PDF (was 4)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            // Search bar
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Rechercher un document à gérer...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                                trailingIcon = {
                                    if (searchQuery.isNotBlank()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Filled.Clear, contentDescription = "Effacer", tint = Color.Gray)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Type filter chips with live counts
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val typeFilters = listOf(
                                    "Tous" to allDocs.size,
                                    "Romans" to novelDocsCount,
                                    "Sujets" to examDocsCount,
                                    "Cours" to courseDocsCount,
                                    "Exercices" to exerciseDocsCount,
                                    "Devoirs" to homeworkDocsCount,
                                    "Scannés" to scannedDocsCount
                                )
                                items(typeFilters) { (type, count) ->
                                    val isSelected = selectedDocTypeFilter == type
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedDocTypeFilter = type },
                                        label = {
                                            Text(
                                                "$type ($count)",
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricBluePrimary,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Grade filter
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val grades = listOf("Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BAC", "CAP", "BEP")
                                items(grades) { grade ->
                                    val isSelected = selectedGradeFilter == grade
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedGradeFilter = grade },
                                        label = { Text(grade, fontSize = 11.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricBluePrimary,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${filteredDocs.size} document(s) trouvé(s) sur ${allDocs.size}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                if (selectedDocTypeFilter != "Tous" || selectedGradeFilter != "Tous" || searchQuery.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            searchQuery = ""
                                            selectedDocTypeFilter = "Tous"
                                            selectedGradeFilter = "Tous"
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Réinitialiser", fontSize = 11.5.sp, color = ElectricBlueGlow)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            if (docsNeedingThumbRepair.isNotEmpty() || isRepairingThumbnails) {
                                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    "Migration / Réparation Miniatures GitHub",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                                Text(
                                                    "${docsNeedingThumbRepair.size} document(s) sans vignette WebP GitHub.",
                                                    fontSize = 11.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    if (isRepairingThumbnails) return@Button
                                                    val targets = docsNeedingThumbRepair.toList()
                                                    if (targets.isEmpty()) return@Button
                                                    isRepairingThumbnails = true
                                                    thumbRepairTotal = targets.size
                                                    thumbRepairCurrent = 0
                                                    thumbRepairSucceeded = 0
                                                    coroutineScope.launch {
                                                        for (targetDoc in targets) {
                                                            thumbRepairCurrent++
                                                            thumbRepairCurrentTitle = targetDoc.title
                                                            val res = PdfThumbnailHelper.repairAndUploadThumbnailForAdmin(
                                                                context = context,
                                                                doc = targetDoc,
                                                                firebaseService = firebaseService,
                                                                repository = repository
                                                            )
                                                            if (res.isSuccess) {
                                                                thumbRepairSucceeded++
                                                            }
                                                        }
                                                        isRepairingThumbnails = false
                                                        snackbarHostState.showSnackbar("Miniatures réparées : $thumbRepairSucceeded / $thumbRepairTotal vers GitHub.")
                                                    }
                                                },
                                                enabled = !isRepairingThumbnails,
                                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    if (isRepairingThumbnails) "En cours..." else "Réparer vers GitHub",
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        if (isRepairingThumbnails) {
                                            LinearProgressIndicator(
                                                progress = { if (thumbRepairTotal > 0) thumbRepairCurrent.toFloat() / thumbRepairTotal else 0f },
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                                color = ElectricBluePrimary
                                            )
                                            Text(
                                                text = "$thumbRepairCurrent / $thumbRepairTotal : $thumbRepairCurrentTitle",
                                                fontSize = 10.5.sp,
                                                color = ElectricBlueGlow,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            if (filteredDocs.isEmpty()) {
                                EmptyStateView(
                                    icon = Icons.Filled.SearchOff,
                                    title = "Aucun document correspondant",
                                    description = "Modifiez vos filtres ou effectuez une recherche différente."
                                )
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filteredDocs, key = { "mng_${it.id}" }) { doc ->
                                        val isGithubThumb = PdfThumbnailHelper.isCoverOnGithubOrRelay(doc.coverUrl)
                                        val hasCover = !doc.coverUrl.isNullOrBlank()
                                        val cleanDocTitle = doc.title.replace(Regex("\\s+"), " ").trim()

                                        LiquidGlassCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            cornerRadius = 14.dp
                                        ) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.Top
                                                ) {
                                                    Text(
                                                        cleanDocTitle,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.5.sp,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = when {
                                                            isGithubThumb -> Color(0xFF10B981).copy(alpha = 0.16f)
                                                            hasCover -> ElectricBluePrimary.copy(alpha = 0.16f)
                                                            else -> BibliobfOrange.copy(alpha = 0.16f)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = when {
                                                                isGithubThumb -> "GitHub OK"
                                                                hasCover -> "Vignette"
                                                                else -> "Sans vignette"
                                                            },
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when {
                                                                isGithubThumb -> Color(0xFF10B981)
                                                                hasCover -> ElectricBlueGlow
                                                                else -> BibliobfOrange
                                                            },
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }

                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = ElectricBluePrimary.copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            text = doc.gradeLevel,
                                                            fontSize = 10.sp,
                                                            color = ElectricBlueGlow,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Text(
                                                        "${doc.subject} • ${doc.year} • ${doc.docType}",
                                                        fontSize = 11.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                    )
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = if (doc.rating > 0f) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                                            contentDescription = null,
                                                            tint = if (doc.rating > 0f) BibliobfYellow else (if (isDark) DarkTextTertiary else LightTextTertiary),
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(2.dp))
                                                        Text(
                                                            text = if (doc.rating > 0f) String.format(java.util.Locale.US, "%.1f/5", doc.rating) else "-",
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (doc.rating > 0f) (if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)) else (if (isDark) DarkTextTertiary else LightTextTertiary)
                                                        )
                                                    }
                                                    Text(
                                                        text = "• ${doc.downloadCount} téléch.",
                                                        fontSize = 10.5.sp,
                                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                    )
                                                }

                                                HorizontalDivider(
                                                    color = (if (isDark) DarkGlassBorder else LightGlassBorder).copy(alpha = 0.5f)
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    IconButton(onClick = { onNavigateToDetail(doc.id) }) {
                                                        Icon(Icons.Filled.Visibility, contentDescription = "Consulter", tint = ElectricBlueGlow)
                                                    }
                                                    IconButton(onClick = { documentToEdit = doc }) {
                                                        Icon(Icons.Filled.Edit, contentDescription = "Modifier", tint = BibliobfPurple)
                                                    }
                                                    IconButton(onClick = {
                                                        coroutineScope.launch {
                                                            snackbarHostState.showSnackbar("Extraction de la vignette...")
                                                            val res = PdfThumbnailHelper.repairAndUploadThumbnailForAdmin(
                                                                context = context,
                                                                doc = doc,
                                                                firebaseService = firebaseService,
                                                                repository = repository
                                                            )
                                                            snackbarHostState.showSnackbar(
                                                                if (res.isSuccess) "Vignette générée et liée sur GitHub !" else (res.exceptionOrNull()?.message ?: "Échec vignette")
                                                            )
                                                        }
                                                    }) {
                                                        Icon(Icons.Filled.Image, contentDescription = "Réparer miniature", tint = Color(0xFF10B981))
                                                    }
                                                    IconButton(onClick = {
                                                        coroutineScope.launch {
                                                            repository.adminToggleHide(doc.id, !doc.isHidden)
                                                            snackbarHostState.showSnackbar(if (doc.isHidden) "Document réactivé" else "Document masqué (invisible pour tous les élèves)")
                                                        }
                                                    }) {
                                                        Icon(
                                                            imageVector = if (doc.isHidden) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                                            contentDescription = "Visibilité",
                                                            tint = if (doc.isHidden) BibliobfOrange else Color.Gray
                                                        )
                                                    }
                                                    IconButton(onClick = { documentToDelete = doc }) {
                                                        Icon(Icons.Filled.DeleteForever, contentDescription = "Supprimer", tint = BibliobfRed)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    7 -> {
                        // TAB 7: IMPORTATION MASSIVE DE VRAIS FICHIERS PDF DU TÉLÉPHONE (was 5)
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(ElectricBluePrimary.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Filled.UploadFile, contentDescription = null, tint = ElectricBlueGlow)
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                "Importation Massive de Vrais PDFs",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )
                                            Text(
                                                "Sélectionnez plusieurs PDF sur votre téléphone. Les titres et métadonnées sont classés automatiquement et modifiables avant l'envoi.",
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            // Picker trigger button
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp
                                ) {
                                    Text(
                                        "1. Sélection des fichiers sur votre téléphone",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "La couverture sera fidèlement générée à partir de la première page du PDF original.",
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))

                                    LiquidGlassButton(
                                        text = if (batchList.isEmpty()) "Sélectionner des fichiers PDF" else "Ajouter d'autres fichiers PDF (${batchList.size} prêts)",
                                        icon = Icons.Filled.AddPhotoAlternate,
                                        onClick = {
                                            pdfPickerLauncher.launch("application/pdf")
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // Batch list view
                            if (batchList.isNotEmpty()) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "2. Vérifier et ajuster les métadonnées (${batchList.size} fichiers) :",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                        TextButton(onClick = { batchList.clear() }) {
                                            Text("Tout effacer", color = BibliobfRed, fontSize = 11.sp)
                                        }
                                    }
                                }

                                items(batchList, key = { it.id }) { item ->
                                    BatchPdfItemCard(
                                        item = item,
                                        availableSubjectNames = availableSubjectNames,
                                        onRemove = { batchList.remove(item) },
                                        isDark = isDark
                                    )
                                }

                                item {
                                    Spacer(modifier = Modifier.height(10.dp))

                                    if (isProcessingBatchImport) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            LinearProgressIndicator(
                                                progress = { if (batchProgressTotal > 0) batchProgressCurrent.toFloat() / batchProgressTotal else 0f },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(8.dp)
                                                    .clip(RoundedCornerShape(4.dp)),
                                                color = ElectricBluePrimary
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                "Envoi du document $batchProgressCurrent / $batchProgressTotal : $batchCurrentDocName...",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ElectricBlueGlow
                                            )
                                        }
                                    } else {
                                        LiquidGlassButton(
                                            text = "Envoyer les ${batchList.size} document(s) dans la base centrale",
                                            icon = Icons.Filled.CloudUpload,
                                            onClick = {
                                                if (batchList.isEmpty()) return@LiquidGlassButton
                                                isProcessingBatchImport = true
                                                batchProgressTotal = batchList.size
                                                batchProgressCurrent = 0

                                                coroutineScope.launch {
                                                    val itemsCopy = batchList.toList()
                                                    val successCount = repository.adminMassImportRealPdfItems(
                                                        items = itemsCopy,
                                                        context = context,
                                                        onProgress = { current, total, name ->
                                                            batchProgressCurrent = current
                                                            batchProgressTotal = total
                                                            batchCurrentDocName = name
                                                        }
                                                    )

                                                    isProcessingBatchImport = false
                                                    batchList.clear()
                                                    snackbarHostState.showSnackbar("Succès ! $successCount document(s) PDF réel(s) envoyés et indexés.")
                                                    selectedTab = 6
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    8 -> {
                        // TAB 8: GESTION DES MATIÈRES & PROGRAMMES SCOLAIRES / TECHNIQUES (was 6)
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Header Card with Statistics & Action Button
                            item {
                                LiquidGlassCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 18.dp
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.MenuBook, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    "Programmes & Matières",
                                                    fontSize = 16.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                "${allSubjectsList.size} matière(s) intégrée(s) dans la base centrale",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }

                                        Button(
                                            onClick = { showAddSubjectForm = !showAddSubjectForm },
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (showAddSubjectForm) BibliobfRed.copy(alpha = 0.85f) else ElectricBluePrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("admin_toggle_add_subject_button")
                                        ) {
                                            Icon(
                                                if (showAddSubjectForm) Icons.Filled.Close else Icons.Filled.Add,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                if (showAddSubjectForm) "Fermer le formulaire" else "Nouvelle Matière",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))

                                        // Stats badges
                                        val techCount = allSubjectsList.count { it.isTechnical }
                                        val genCount = allSubjectsList.size - techCount
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                color = AmberGlow.copy(alpha = 0.12f),
                                                border = BorderStroke(1.dp, AmberGlow.copy(alpha = 0.4f))
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text("Filières Techniques", fontSize = 11.sp, color = AmberGlow, fontWeight = FontWeight.SemiBold)
                                                    Text("$techCount matières", fontSize = 16.sp, fontWeight = FontWeight.Black, color = AmberGlow)
                                                }
                                            }

                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                color = ElectricBluePrimary.copy(alpha = 0.12f),
                                                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.4f))
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text("Enseignement Général", fontSize = 11.sp, color = ElectricBlueGlow, fontWeight = FontWeight.SemiBold)
                                                    Text("$genCount matières", fontSize = 16.sp, fontWeight = FontWeight.Black, color = ElectricBlueGlow)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Form for adding/integrating a new subject
                            if (showAddSubjectForm) {
                                item {
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 16.dp
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.AddCircle, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    "Intégrer une Matière au Programme",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                            }

                                            OutlinedTextField(
                                                value = newSubjectName,
                                                onValueChange = { newSubjectName = it },
                                                label = { Text("Nom complet de la matière *") },
                                                placeholder = { Text("Ex: Génie Civil & Bâtiment, Dessin Industriel...") },
                                                singleLine = true,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = newSubjectCode,
                                                    onValueChange = { newSubjectCode = it },
                                                    label = { Text("Sigle / Code") },
                                                    placeholder = { Text("Ex: GCB, ELEC") },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                )

                                                // Technical vs General Toggle
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (newSubjectIsTech) AmberGlow.copy(alpha = 0.15f) else ElectricBluePrimary.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, if (newSubjectIsTech) AmberGlow else ElectricBluePrimary),
                                                    modifier = Modifier
                                                        .weight(1.3f)
                                                        .clickable { newSubjectIsTech = !newSubjectIsTech }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            if (newSubjectIsTech) Icons.Filled.Engineering else Icons.Filled.School,
                                                            contentDescription = null,
                                                            tint = if (newSubjectIsTech) AmberGlow else ElectricBlueGlow,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Column {
                                                            Text(
                                                                if (newSubjectIsTech) "Matière Technique" else "Matière Générale",
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (newSubjectIsTech) AmberGlow else ElectricBlueGlow
                                                            )
                                                            Text(
                                                                if (newSubjectIsTech) "Lycée Pro / F1..F4, G1..G2" else "Collèges & Séries A/C/D",
                                                                fontSize = 9.sp,
                                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            // Target Classes Multi-select
                                            Column {
                                                Text(
                                                    "Classes destinées :",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))

                                                // Quick Select Buttons
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    FilterChip(
                                                        selected = newSubjectTargetGrades.isEmpty(),
                                                        onClick = { newSubjectTargetGrades.clear() },
                                                        label = { Text("Toutes les classes", fontSize = 11.sp) }
                                                    )
                                                    FilterChip(
                                                        selected = newSubjectTargetGrades.containsAll(listOf("Terminale F1", "Terminale F2", "Terminale F3", "Terminale F4", "Terminale G1", "Terminale G2")),
                                                        onClick = {
                                                            newSubjectTargetGrades.clear()
                                                            newSubjectTargetGrades.addAll(listOf("1ère F1", "1ère F2", "1ère F3", "1ère F4", "1ère G1", "1ère G2", "Terminale F1", "Terminale F2", "Terminale F3", "Terminale F4", "Terminale G1", "Terminale G2", "BEP 1", "BEP 2", "CAP 1", "CAP 2"))
                                                            newSubjectIsTech = true
                                                        },
                                                        label = { Text("Filières Techniques", fontSize = 11.sp) }
                                                    )
                                                    FilterChip(
                                                        selected = newSubjectTargetGrades.containsAll(listOf("2nde A", "2nde C", "1ère A", "1ère D", "Terminale A", "Terminale D")),
                                                        onClick = {
                                                            newSubjectTargetGrades.clear()
                                                            newSubjectTargetGrades.addAll(listOf("2nde A", "2nde C", "1ère A", "1ère D", "1ère C", "Terminale A", "Terminale D", "Terminale C"))
                                                        },
                                                        label = { Text("Second cycle général", fontSize = 11.sp) }
                                                    )
                                                    FilterChip(
                                                        selected = newSubjectTargetGrades.containsAll(listOf("6e", "5e", "4e", "3e")),
                                                        onClick = {
                                                            newSubjectTargetGrades.clear()
                                                            newSubjectTargetGrades.addAll(listOf("6e", "5e", "4e", "3e"))
                                                        },
                                                        label = { Text("Collège (6e-3e)", fontSize = 11.sp) }
                                                    )
                                                }

                                                Spacer(modifier = Modifier.height(6.dp))

                                                // Individual class chips
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    EducationTaxonomy.GRADE_LEVELS.forEach { grade ->
                                                        val isSelected = newSubjectTargetGrades.contains(grade)
                                                        FilterChip(
                                                            selected = isSelected,
                                                            onClick = {
                                                                if (isSelected) newSubjectTargetGrades.remove(grade)
                                                                else newSubjectTargetGrades.add(grade)
                                                            },
                                                            label = { Text(grade, fontSize = 10.sp) }
                                                        )
                                                    }
                                                }
                                            }

                                            OutlinedTextField(
                                                value = newSubjectDescription,
                                                onValueChange = { newSubjectDescription = it },
                                                label = { Text("Description / Remarques pédagogiques") },
                                                placeholder = { Text("Ex: Matière officielle du programme technique national burkinabè...") },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            // Save Button
                                            LiquidGlassButton(
                                                text = if (isSavingSubject) "Enregistrement en cours..." else "Intégrer dans la base de données",
                                                icon = Icons.Filled.Save,
                                                onClick = {
                                                    if (newSubjectName.isBlank()) {
                                                        coroutineScope.launch { snackbarHostState.showSnackbar("Le nom de la matière est obligatoire.") }
                                                        return@LiquidGlassButton
                                                    }
                                                    isSavingSubject = true
                                                    coroutineScope.launch {
                                                        val cleanName = newSubjectName.trim()
                                                        val id = "sub_" + cleanName.lowercase().replace(Regex("[^a-z0-9]"), "_").take(30)
                                                        val code = if (newSubjectCode.isNotBlank()) newSubjectCode.trim().uppercase() else cleanName.take(4).uppercase()
                                                        val targetStr = if (newSubjectTargetGrades.isEmpty()) "Toutes les classes" else newSubjectTargetGrades.joinToString(", ")
                                                        val entity = SubjectEntity(
                                                            id = id,
                                                            name = cleanName,
                                                            code = code,
                                                            isTechnical = newSubjectIsTech,
                                                            targetGrades = targetStr,
                                                            iconName = if (newSubjectIsTech) "Engineering" else "School",
                                                            colorHex = if (newSubjectIsTech) "#F59E0B" else "#3B82F6",
                                                            description = newSubjectDescription.trim(),
                                                            isDefault = false
                                                        )
                                                        repository.insertSubject(entity)
                                                        isSavingSubject = false
                                                        showAddSubjectForm = false
                                                        newSubjectName = ""
                                                        newSubjectCode = ""
                                                        newSubjectDescription = ""
                                                        newSubjectTargetGrades.clear()
                                                        snackbarHostState.showSnackbar("Matière \"$cleanName\" intégrée avec succès ! Les documents lui concernant seront automatiquement pris en compte.")
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }

                            // Search & Filter row
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = subjectSearchQuery,
                                        onValueChange = { subjectSearchQuery = it },
                                        placeholder = { Text("Rechercher une matière ou code...", fontSize = 12.sp) },
                                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(16.dp)) },
                                        trailingIcon = {
                                            if (subjectSearchQuery.isNotBlank()) {
                                                IconButton(onClick = { subjectSearchQuery = "" }) {
                                                    Icon(Icons.Filled.Clear, contentDescription = "Effacer", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("Tous", "Technique", "Général").forEach { filter ->
                                            FilterChip(
                                                selected = selectedSubjectFilter == filter,
                                                onClick = { selectedSubjectFilter = filter },
                                                label = { Text(filter, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }

                            // Filtered Subjects List
                            val filteredSubjects = allSubjectsList.filter { subj ->
                                val matchesQuery = subjectSearchQuery.isBlank() ||
                                        subj.name.contains(subjectSearchQuery, ignoreCase = true) ||
                                        subj.code.contains(subjectSearchQuery, ignoreCase = true) ||
                                        subj.targetGrades.contains(subjectSearchQuery, ignoreCase = true)
                                val matchesFilter = when (selectedSubjectFilter) {
                                    "Technique" -> subj.isTechnical
                                    "Général" -> !subj.isTechnical
                                    else -> true
                                }
                                matchesQuery && matchesFilter
                            }

                            if (filteredSubjects.isEmpty()) {
                                item {
                                    EmptyStateView(
                                        icon = Icons.Filled.MenuBook,
                                        title = "Aucune matière trouvée",
                                        description = "Aucune matière ne correspond à votre recherche ou filtre."
                                    )
                                }
                            } else {
                                items(filteredSubjects, key = { it.id }) { subj ->
                                    val docsCount = allDocs.count { it.subject.contains(subj.name, ignoreCase = true) }
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 14.dp
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (subj.isTechnical) AmberGlow.copy(alpha = 0.15f) else ElectricBluePrimary.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, if (subj.isTechnical) AmberGlow else ElectricBluePrimary),
                                                    modifier = Modifier.size(40.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            if (subj.isTechnical) Icons.Filled.Engineering else Icons.Filled.School,
                                                            contentDescription = null,
                                                            tint = if (subj.isTechnical) AmberGlow else ElectricBlueGlow,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.width(10.dp))

                                                Column {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(
                                                            subj.name,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.sp,
                                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                        )
                                                        if (subj.code.isNotBlank()) {
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = if (isDark) Color(0x331E293B) else Color(0x22000000)
                                                            ) {
                                                                Text(
                                                                    subj.code,
                                                                    fontSize = 9.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = ElectricBlueGlow,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(2.dp))

                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = if (subj.isTechnical) AmberGlow.copy(alpha = 0.2f) else ElectricBluePrimary.copy(alpha = 0.2f)
                                                        ) {
                                                            Text(
                                                                if (subj.isTechnical) "Filière Technique" else "Général",
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (subj.isTechnical) AmberGlow else ElectricBlueGlow,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            "$docsCount document(s) associé(s)",
                                                            fontSize = 10.sp,
                                                            color = if (docsCount > 0) ElectricBlueGlow else Color.Gray
                                                        )
                                                    }

                                                    if (subj.targetGrades.isNotBlank()) {
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            "Classes : ${subj.targetGrades}",
                                                            fontSize = 10.sp,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            // Delete button
                                            IconButton(
                                                onClick = { subjectToDelete = subj },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = "Supprimer la matière",
                                                    tint = BibliobfRed.copy(alpha = 0.8f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    9 -> {
                        // TAB 9: SIGNALEMENTS & MODÉRATION (was 7)
                        if (reports.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Filled.CheckCircle,
                                title = "Aucun signalement en attente",
                                description = "Tous les signalements soumis par les élèves ont été résolus."
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(reports, key = { "rep_${it.id}" }) { report ->
                                    LiquidGlassCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = 14.dp
                                    ) {
                                        val reporterDisplay = report.reporterUserName.ifBlank {
                                            userSummaries.firstOrNull { it.user.id == report.reporterUserId }?.user?.fullName ?: "Élève (ID: ${report.reporterUserId})"
                                        }
                                        val publisherDisplay = report.publisherName.ifBlank {
                                            allDocs.firstOrNull { it.id == report.docId }?.authorName ?: "Auteur BiblioBF"
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Filled.ReportProblem, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        "Motif : ${report.reason}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.5.sp,
                                                        color = BibliobfRed
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Description,
                                                        contentDescription = null,
                                                        tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        "Document : ${report.docTitle.ifBlank { "ID: " + report.docId }}",
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 12.sp,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                    )
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = BibliobfOrange.copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    text = report.status,
                                                    fontSize = 10.sp,
                                                    color = BibliobfOrange,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Reporter & Publisher Info Cards
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = ElectricBluePrimary.copy(alpha = 0.12f),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.Person, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text("Signalé par", fontSize = 9.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                                        Text(reporterDisplay, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = BibliobfPurple.copy(alpha = 0.12f),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Filled.UploadFile, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text("Publié par", fontSize = 9.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                                        Text(publisherDisplay, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BibliobfPurple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }

                                        if (report.details.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isDark) Color(0x22FFFFFF) else Color(0x11000000),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "Détails : ${report.details}",
                                                    fontSize = 11.5.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                    modifier = Modifier.padding(8.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(onClick = {
                                                coroutineScope.launch {
                                                    repository.adminDismissReport(report.id)
                                                    snackbarHostState.showSnackbar("Signalement rejeté")
                                                }
                                            }) {
                                                Text("Ignorer", color = Color.Gray, fontSize = 12.sp)
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Button(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        repository.adminResolveReport(report.id, report.docId, deleteDoc = false)
                                                        snackbarHostState.showSnackbar("Signalement résolu")
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreen),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text("Résoudre", color = Color.White, fontSize = 12.sp)
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Button(
                                                onClick = {
                                                    coroutineScope.launch {
                                                        repository.adminResolveReport(report.id, report.docId, deleteDoc = true)
                                                        snackbarHostState.showSnackbar("Document supprimé et signalement résolu")
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text("Supprimer Doc", color = Color.White, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    10 -> {
                        // TAB 10: OUTILS D'APPRENTISSAGE (ASTUCES, FLASHCARDS, QUIZ) (was 8)
                    AdminLearningToolsManagementView(
                        repository = repository,
                        snackbarHostState = snackbarHostState
                    )
                }
                    11 -> {
                        // TAB 11: VILLES & ÉTABLISSEMENTS (SYNCHRONISÉS CLOUD)
                        AdminSchoolsSection(
                            snackbarHostState = snackbarHostState,
                            isDark = isDark,
                            userSummaries = userSummaries,
                            initialCity = selectedSchoolCity
                        )
                    }
            }
        }
    }

    // --- Delete Subject Confirmation Dialog ---
    if (subjectToDelete != null) {
        AlertDialog(
            onDismissRequest = { subjectToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = BibliobfRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Supprimer la matière ?")
                }
            },
            text = {
                Text("Voulez-vous vraiment retirer la matière \"${subjectToDelete?.name}\" de la base de données ? Les documents déjà indexés conserveront leur titre.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sub = subjectToDelete
                        if (sub != null) {
                            coroutineScope.launch {
                                repository.deleteSubject(sub.id)
                                subjectToDelete = null
                                snackbarHostState.showSnackbar("Matière \"${sub.name}\" retirée.")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text("Supprimer", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { subjectToDelete = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Logout Confirmation Dialog ---
    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Logout, contentDescription = null, tint = BibliobfRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Se déconnecter")
                }
            },
            text = {
                Text("Voulez-vous vraiment vous déconnecter de votre compte administrateur ?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text("Déconnexion", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Edit Student Dialog ---
    userToEdit?.let { targetUser ->
        var editName by remember { mutableStateOf(targetUser.fullName) }
        var editGrade by remember { mutableStateOf(targetUser.gradeLevel) }
        var editSchool by remember { mutableStateOf(targetUser.schoolName) }
        var editCity by remember { mutableStateOf(targetUser.city) }
        var editRole by remember { mutableStateOf(targetUser.role) }
        var editNewPassword by remember { mutableStateOf("") }
        var editPasswordError by remember { mutableStateOf<String?>(null) }
        var isSavingUser by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { userToEdit = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ManageAccounts, contentDescription = null, tint = ElectricBlueGlow)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Modifier le compte élève", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Photo de profil de l'élève
                    StudentAvatar(
                        photoUri = targetUser.profilePhotoUri,
                        fullName = targetUser.fullName,
                        size = 64.dp,
                        borderWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Nom complet") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editGrade,
                        onValueChange = { editGrade = it },
                        label = { Text("Classe") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editSchool,
                        onValueChange = { editSchool = it },
                        label = { Text("Établissement scolaire") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editCity,
                        onValueChange = { editCity = it },
                        label = { Text("Ville") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editNewPassword,
                        onValueChange = {
                            editNewPassword = it
                            editPasswordError = null
                        },
                        label = { Text("Nouveau mot de passe (optionnel)") },
                        placeholder = { Text("Laisser vide pour conserver l'actuel") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!editPasswordError.isNullOrBlank()) {
                        Text(
                            text = editPasswordError ?: "",
                            color = BibliobfRed,
                            fontSize = 11.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Rôle :", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row {
                            FilterChip(
                                selected = editRole == "USER",
                                onClick = { editRole = "USER" },
                                label = { Text("Élève") }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            FilterChip(
                                selected = editRole == "ADMIN",
                                onClick = { editRole = "ADMIN" },
                                label = { Text("Admin") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BibliobfPurple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmedPass = editNewPassword.trim()
                        if (trimmedPass.isNotEmpty() && trimmedPass.length < 4) {
                            editPasswordError = "Le mot de passe doit contenir au moins 4 caractères."
                            return@Button
                        }
                        isSavingUser = true
                        coroutineScope.launch {
                            val updatedPasswordHash = if (trimmedPass.isNotEmpty()) {
                                try {
                                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                                    digest.digest(trimmedPass.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
                                } catch (_: Exception) {
                                    trimmedPass
                                }
                            } else {
                                targetUser.password
                            }
                            val updated = targetUser.copy(
                                fullName = editName.trim(),
                                gradeLevel = editGrade.trim(),
                                schoolName = editSchool.trim(),
                                city = editCity.trim(),
                                role = editRole,
                                password = updatedPasswordHash
                            )
                            repository.adminUpdateStudent(updated)
                            isSavingUser = false
                            userToEdit = null
                            val msg = if (trimmedPass.isNotEmpty()) {
                                "Profil et mot de passe de ${updated.fullName} mis à jour."
                            } else {
                                "Profil de ${updated.fullName} mis à jour avec succès."
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    enabled = !isSavingUser
                ) {
                    if (isSavingUser) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Enregistrer", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { userToEdit = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Delete Student Confirmation Dialog ---
    userToDelete?.let { targetUser ->
        AlertDialog(
            onDismissRequest = { if (!isDeletingUser) userToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = BibliobfRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Supprimer l'élève", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "Êtes-vous sûr de vouloir supprimer définitivement le compte de « ${targetUser.fullName} » (${targetUser.email}) ?\n\nCet élève sera déconnecté et ses données supprimées de la base centrale."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeletingUser = true
                        coroutineScope.launch {
                            repository.adminDeleteUser(targetUser.id)
                            isDeletingUser = false
                            userToDelete = null
                            snackbarHostState.showSnackbar("Compte élève supprimé définitivement.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                    enabled = !isDeletingUser
                ) {
                    if (isDeletingUser) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { userToDelete = null }, enabled = !isDeletingUser) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Delete Document Confirmation Dialog ---
    documentToDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) documentToDelete = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = BibliobfRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Supprimer le document")
                }
            },
            text = {
                Text(
                    "Êtes-vous sûr de vouloir supprimer définitivement « ${doc.title} » ?\n\nCette action supprimera également le fichier PDF et la couverture associée de la base cloud Firestore."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeleting = true
                        coroutineScope.launch {
                            repository.adminDeleteDocument(doc.id, context)
                            isDeleting = false
                            documentToDelete = null
                            snackbarHostState.showSnackbar("Document « ${doc.title} » supprimé définitivement.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                    enabled = !isDeleting
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Supprimer définitivement", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { documentToDelete = null },
                    enabled = !isDeleting
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Edit Published Document Dialog ---
    documentToEdit?.let { doc ->
        AdminEditDocumentDialog(
            doc = doc,
            availableSubjects = availableSubjectNames,
            isDark = isDark,
            isSaving = isSavingDocEdit,
            onSave = { updatedDoc, pendingCorrections ->
                isSavingDocEdit = true
                coroutineScope.launch {
                    try {
                        repository.adminUpdateDocument(updatedDoc, pendingCorrections)
                        documentToEdit = null
                        snackbarHostState.showSnackbar("Document « ${updatedDoc.title} » mis à jour et synchronisé sur le cloud !")
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar("Erreur lors de la mise à jour : ${e.message ?: "réessaie"}")
                    } finally {
                        isSavingDocEdit = false
                    }
                }
            },
            onDismiss = { if (!isSavingDocEdit) documentToEdit = null }
        )
    }

    // --- Fulfill Document Request Dialog ---
    requestToFulfill?.let { req ->
        var fulfillDocTitle by remember(req.id) { mutableStateOf(req.queryTitle) }
        var fulfillSearchQuery by remember { mutableStateOf("") }
        val matchingCatalogDocs: List<DocumentEntity> = remember(fulfillSearchQuery, allDocs) {
            if (fulfillSearchQuery.isBlank()) {
                allDocs.filter { it.title.contains(req.queryTitle, ignoreCase = true) || it.subject.contains(req.queryTitle, ignoreCase = true) }.take(6)
            } else {
                allDocs.filter { it.title.contains(fulfillSearchQuery, ignoreCase = true) || it.subject.contains(fulfillSearchQuery, ignoreCase = true) }.take(6)
            }
        }

        AlertDialog(
            onDismissRequest = { if (!isFulfillingRequest) requestToFulfill = null },
            icon = {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(28.dp))
            },
            title = {
                Text("Rendre le document disponible", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Requête de l'élève « ${req.studentName} » (${req.studentGrade}) :",
                        fontSize = 12.5.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ElectricBluePrimary.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "« ${req.queryTitle} »",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlueGlow,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = fulfillDocTitle,
                        onValueChange = { fulfillDocTitle = it },
                        label = { Text("Titre officiel du document") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Associer à un document du catalogue :",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = fulfillSearchQuery,
                        onValueChange = { fulfillSearchQuery = it },
                        placeholder = { Text("Rechercher dans le catalogue...", fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (matchingCatalogDocs.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            matchingCatalogDocs.forEach { doc: DocumentEntity ->
                                val isSelected = selectedFulfillDocId == doc.id
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) Color(0xFF10B981).copy(alpha = 0.15f) else (if (isDark) Color(0x221E293B) else Color(0xFFF1F5F9)),
                                    border = BorderStroke(1.dp, if (isSelected) Color(0xFF10B981) else Color.Transparent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedFulfillDocId = if (isSelected) null else doc.id
                                            if (!isSelected) {
                                                fulfillDocTitle = doc.title
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = {
                                                selectedFulfillDocId = if (isSelected) null else doc.id
                                                if (!isSelected) fulfillDocTitle = doc.title
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(doc.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${doc.subject} • ${doc.gradeLevel}", fontSize = 10.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "L'élève recevra automatiquement une alerte dès sa prochaine connexion l'invitant à consulter son document.",
                        fontSize = 11.sp,
                        color = Color(0xFF10B981),
                        lineHeight = 15.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isFulfillingRequest = true
                        coroutineScope.launch {
                            val finalDocId = selectedFulfillDocId ?: ""
                            val finalTitle = fulfillDocTitle.trim().ifBlank { req.queryTitle }
                            repository.fulfillDocumentRequest(
                                requestId = req.id,
                                docId = finalDocId,
                                docTitle = finalTitle
                            )
                            isFulfillingRequest = false
                            requestToFulfill = null
                            snackbarHostState.showSnackbar("Document marqué disponible. L'élève a été notifié.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                    enabled = !isFulfillingRequest
                ) {
                    if (isFulfillingRequest) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Confirmer la disponibilité", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { requestToFulfill = null }, enabled = !isFulfillingRequest) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Delete Document Request Confirmation Dialog ---
    requestToDelete?.let { req ->
        AlertDialog(
            onDismissRequest = { requestToDelete = null },
            icon = {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(28.dp))
            },
            title = {
                Text("Supprimer la demande", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Text(
                    "Voulez-vous supprimer définitivement la requête « ${req.queryTitle} » soumise par ${req.studentName} (${req.studentGrade}) ?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            repository.deleteDocumentRequest(req.id)
                            requestToDelete = null
                            snackbarHostState.showSnackbar("Demande de document supprimée.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { requestToDelete = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    // --- Clickable Stats People Breakdown Modal ---
    activePeopleFilter?.let { filter ->
        AdminPeopleBreakdownDialog(
            filter = filter,
            userSummaries = userSummaries,
            analyticsReport = analyticsReport,
            isDark = isDark,
            onDismiss = { activePeopleFilter = null },
            onNotifyUser = { u ->
                notifTargetType = "USER"
                notifTargetUser = u
                notifTitle = "Message personnel à ${u.fullName}"
                selectedTab = 3
            },
            onEditUser = { u ->
                userToEdit = u
            },
            onManageCitySchools = { cityName ->
                selectedSchoolCity = cityName
                selectedTab = 11
            }
        )
    }

    // --- Student Full Details Dialog ---
    userForDetails?.let { summary ->
        val u = summary.user
        val act = analyticsReport.userActivityMap[u.id]
        AlertDialog(
            onDismissRequest = { userForDetails = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StudentAvatar(
                        photoUri = u.profilePhotoUri,
                        fullName = u.fullName,
                        size = 40.dp,
                        borderWidth = 1.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(u.fullName, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(u.gradeLevel.ifBlank { "Classe non renseignée" }, fontSize = 12.sp, color = ElectricBlueGlow)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("École : ${u.schoolName.ifBlank { "Non renseignée" }}", fontSize = 12.5.sp)
                    Text("Ville : ${u.city.ifBlank { "Non renseignée" }}", fontSize = 12.5.sp)
                    if (u.email.isNotBlank()) {
                        Text("Email : ${u.email}", fontSize = 12.5.sp)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Score d'activité : ${summary.activityScore}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Temps d'étude : ${formatStudyTime(summary.totalReadingTimeSeconds.toLong())}", fontSize = 12.5.sp)
                    Text("Lectures : ${summary.readDocumentsCount} • Téléchargements : ${summary.downloadsCount}", fontSize = 12.5.sp)
                    Text("Publications : ${summary.uploadsCount}", fontSize = 12.5.sp)
                    if (act != null) {
                        Text("Ouvertures enregistrées : ${act.openCount} • Consultations : ${act.consultCount}", fontSize = 12.5.sp, color = ElectricBlueGlow)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        userForDetails = null
                        userToEdit = u
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary)
                ) {
                    Text("Modifier", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { userForDetails = null }) {
                    Text("Fermer")
                }
            }
        )
    }
}
}

private fun getFileNameFromUri(context: Context, uri: Uri): String? {
    var name: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
    }
    if (name == null) {
        name = uri.path?.substringAfterLast('/')
    }
    return name
}

private fun formatStudyTime(seconds: Long): String {
    if (seconds <= 0) return "0 min"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "${maxOf(1, minutes)} min"
    }
}

@Composable
private fun AdminGlassStatCard(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val isDark = ThemeState.isDarkMode

    LiquidGlassCard(
        modifier = if (onClick != null) {
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable { onClick() }
        } else {
            modifier
        },
        cornerRadius = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                title,
                fontSize = 11.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onClick != null) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = "Voir le détail",
                    tint = color.copy(alpha = 0.8f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchPdfItemCard(
    item: AdminBatchPdfItem,
    availableSubjectNames: List<String>,
    onRemove: () -> Unit,
    isDark: Boolean
) {
    var subject by remember(item.id) { mutableStateOf(item.subject) }
    var gradeLevel by remember(item.id) { mutableStateOf(item.gradeLevel) }
    var title by remember(item.id) { mutableStateOf(item.title) }
    var docType by remember(item.id) { mutableStateOf(item.docType) }
    var year by remember(item.id) { mutableStateOf(item.year.toString()) }

    var isSubjectDropdownExpanded by remember { mutableStateOf(false) }
    var isGradeDropdownExpanded by remember { mutableStateOf(false) }
    var isDocTypeDropdownExpanded by remember { mutableStateOf(false) }

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            item.originalFileName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlueGlow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${item.fileSizeFormatted} • ${item.pageCount} page(s)",
                            fontSize = 10.sp,
                            color = Color.Gray
                        )
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Retirer du lot", tint = BibliobfRed, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Editable Title
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    item.title = it
                },
                label = { Text("Titre du document", fontSize = 11.sp) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Subject & Grade with Dropdowns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Subject Dropdown
                ExposedDropdownMenuBox(
                    expanded = isSubjectDropdownExpanded,
                    onExpandedChange = { isSubjectDropdownExpanded = !isSubjectDropdownExpanded },
                    modifier = Modifier.weight(1.2f)
                ) {
                    OutlinedTextField(
                        value = subject,
                        onValueChange = {
                            subject = it
                            item.subject = it
                        },
                        label = { Text("Matière (Choisir)", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSubjectDropdownExpanded) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = isSubjectDropdownExpanded,
                        onDismissRequest = { isSubjectDropdownExpanded = false }
                    ) {
                        availableSubjectNames.forEach { subj ->
                            val isTech = EducationTaxonomy.TECHNICAL_SUBJECTS.contains(subj)
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            subj,
                                            fontSize = 12.sp,
                                            fontWeight = if (subject == subj) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (isTech) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = AmberGlow.copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    "Tech",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AmberGlow,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    subject = subj
                                    item.subject = subj
                                    isSubjectDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Grade Dropdown
                ExposedDropdownMenuBox(
                    expanded = isGradeDropdownExpanded,
                    onExpandedChange = { isGradeDropdownExpanded = !isGradeDropdownExpanded },
                    modifier = Modifier.weight(0.9f)
                ) {
                    OutlinedTextField(
                        value = gradeLevel,
                        onValueChange = {
                            gradeLevel = it
                            item.gradeLevel = it
                        },
                        label = { Text("Classe", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isGradeDropdownExpanded) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = isGradeDropdownExpanded,
                        onDismissRequest = { isGradeDropdownExpanded = false }
                    ) {
                        EducationTaxonomy.GRADE_LEVELS.forEach { gr ->
                            DropdownMenuItem(
                                text = { Text(gr, fontSize = 12.sp, fontWeight = if (gradeLevel == gr) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    gradeLevel = gr
                                    item.gradeLevel = gr
                                    isGradeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // DocType & Year
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ExposedDropdownMenuBox(
                    expanded = isDocTypeDropdownExpanded,
                    onExpandedChange = { isDocTypeDropdownExpanded = !isDocTypeDropdownExpanded },
                    modifier = Modifier.weight(1.2f)
                ) {
                    OutlinedTextField(
                        value = docType,
                        onValueChange = {
                            docType = it
                            item.docType = it
                        },
                        label = { Text("Type", fontSize = 11.sp) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isDocTypeDropdownExpanded) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = isDocTypeDropdownExpanded,
                        onDismissRequest = { isDocTypeDropdownExpanded = false }
                    ) {
                        EducationTaxonomy.DOC_TYPES.forEach { dt ->
                            DropdownMenuItem(
                                text = { Text(dt, fontSize = 12.sp, fontWeight = if (docType == dt) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    docType = dt
                                    item.docType = dt
                                    isDocTypeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = year,
                    onValueChange = {
                        year = it
                        item.year = it.toIntOrNull() ?: item.year
                    },
                    label = { Text("Année", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
    }
}

// =========================================================================
// ADMIN EDIT PUBLISHED DOCUMENT DIALOG
// =========================================================================
private fun Context.findAdminActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) return currentContext
        currentContext = currentContext.baseContext
    }
    return null
}

private fun createAdminTempCameraUri(ctx: Context): Uri {
    val tempDir = File(ctx.cacheDir, "camera_temp")
    if (!tempDir.exists()) tempDir.mkdirs()
    val tempFile = File(tempDir, "admin_corr_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
    return FileProvider.getUriForFile(
        ctx,
        "${ctx.packageName}.fileprovider",
        tempFile
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminEditDocumentDialog(
    doc: DocumentEntity,
    availableSubjects: List<String>,
    isDark: Boolean,
    isSaving: Boolean,
    onSave: (DocumentEntity, List<PendingCorrectionUpload>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var title by remember(doc.id) { mutableStateOf(doc.title) }
    var gradeLevel by remember(doc.id) { mutableStateOf(doc.gradeLevel) }
    var subject by remember(doc.id) { mutableStateOf(doc.subject) }
    var docType by remember(doc.id) { mutableStateOf(doc.docType) }
    var category by remember(doc.id) { mutableStateOf(doc.category) }
    var yearText by remember(doc.id) { mutableStateOf(doc.year.toString()) }
    var sessionTour by remember(doc.id) { mutableStateOf(doc.sessionTour) }
    var authorName by remember(doc.id) { mutableStateOf(doc.authorName) }
    var description by remember(doc.id) { mutableStateOf(doc.description) }
    var isHidden by remember(doc.id) { mutableStateOf(doc.isHidden) }

    val existingCorrections = remember(doc.id) {
        mutableStateListOf<DocumentCorrectionItem>().apply {
            addAll(CorrectionJsonHelper.parseCorrections(doc.correctionsJson))
        }
    }
    val pendingCorrections = remember(doc.id) {
        mutableStateListOf<PendingCorrectionUpload>()
    }
    var activeAppendPendingId by remember(doc.id) { mutableStateOf<String?>(null) }
    var tempCameraUri by remember(doc.id) { mutableStateOf<Uri?>(null) }
    var correctionStatusHint by remember(doc.id) { mutableStateOf<String?>(null) }

    fun appendOrAddCorrectionImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val appendId = activeAppendPendingId
        activeAppendPendingId = null
        if (appendId != null) {
            val idx = pendingCorrections.indexOfFirst { it.id == appendId }
            if (idx >= 0) {
                val existing = pendingCorrections[idx]
                pendingCorrections[idx] = existing.copy(imageUris = existing.imageUris + uris)
                correctionStatusHint = "${uris.size} photo(s) ajoutée(s) au corrigé."
                return
            }
        }
        val nextNum = existingCorrections.size + pendingCorrections.size + 1
        pendingCorrections.add(
            PendingCorrectionUpload(
                id = "admin_corr_${System.currentTimeMillis()}_${(100..999).random()}",
                title = "Corrigé $nextNum",
                isPdf = false,
                imageUris = uris
            )
        )
        correctionStatusHint = "Corrigé ($nextNum) ajouté avec ${uris.size} photo(s)."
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
                        correctionStatusHint = bytesRes.exceptionOrNull()?.message
                            ?: "Le fichier sélectionné n'est pas un PDF valide."
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    val nextNum = existingCorrections.size + pendingCorrections.size + 1
                    val cleanTitle = name.removeSuffix(".pdf").removeSuffix(".PDF")
                        .replace("_", " ").replace("-", " ").trim()
                    pendingCorrections.add(
                        PendingCorrectionUpload(
                            id = "admin_corr_${System.currentTimeMillis()}_${(100..999).random()}",
                            title = cleanTitle.ifBlank { "Corrigé $nextNum" },
                            isPdf = true,
                            pdfFileName = name,
                            pdfBytes = bytes
                        )
                    )
                    correctionStatusHint = "Corrigé PDF « $name » prêt à être enregistré."
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    correctionStatusHint = "Impossible de lire le PDF du corrigé."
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
        val camUri = tempCameraUri
        if (success && camUri != null) {
            coroutineScope.launch {
                val cropped = DocumentEdgeCropper.autoDetectAndCrop(context, camUri)
                appendOrAddCorrectionImages(listOf(cropped))
            }
        } else {
            activeAppendPendingId = null
        }
    }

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

    val correctionScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pages.isNotEmpty()) {
                appendOrAddCorrectionImages(pages)
            } else {
                activeAppendPendingId = null
            }
        } else {
            activeAppendPendingId = null
        }
    }

    fun launchAdminCorrectionCameraSafely() {
        runCatching {
            val uri = createAdminTempCameraUri(context)
            tempCameraUri = uri
            correctionCameraLauncher.launch(uri)
        }.onFailure {
            activeAppendPendingId = null
            correctionStatusHint = "Impossible d'ouvrir l'appareil photo pour le corrigé."
        }
    }

    fun launchAdminCorrectionScanner() {
        val activity = context.findAdminActivity()
        if (activity != null) {
            scannerClient.getStartScanIntent(activity)
                .addOnSuccessListener { intentSender ->
                    runCatching {
                        correctionScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }.onFailure {
                        launchAdminCorrectionCameraSafely()
                    }
                }
                .addOnFailureListener {
                    launchAdminCorrectionCameraSafely()
                }
        } else {
            launchAdminCorrectionCameraSafely()
        }
    }

    val correctionCameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchAdminCorrectionScanner()
        } else {
            activeAppendPendingId = null
            correctionStatusHint = "Autorisation caméra requise pour scanner un corrigé."
        }
    }

    var isGradeExpanded by remember { mutableStateOf(false) }
    var isSubjectExpanded by remember { mutableStateOf(false) }
    var isDocTypeExpanded by remember { mutableStateOf(false) }
    var isCategoryExpanded by remember { mutableStateOf(false) }

    val gradeLevels = EducationTaxonomy.GRADE_LEVELS
    val docTypes = listOf("Sujet", "Corrigé", "Cours", "Exercices", "Devoir", "Fiche", "Examen Blanc", "Livre", "Roman")
    val categories = listOf("BEPC", "BAC", "Composition", "Concours", "National", "Général") + EducationTaxonomy.NOVEL_GENRES

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = ElectricBlueGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Modifier le Document", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Titre du document") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Classe / Niveau
                item {
                    ExposedDropdownMenuBox(
                        expanded = isGradeExpanded,
                        onExpandedChange = { isGradeExpanded = !isGradeExpanded }
                    ) {
                        OutlinedTextField(
                            value = gradeLevel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Classe / Niveau") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isGradeExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = isGradeExpanded,
                            onDismissRequest = { isGradeExpanded = false }
                        ) {
                            gradeLevels.forEach { g ->
                                DropdownMenuItem(
                                    text = { Text(g, fontWeight = if (g == gradeLevel) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        gradeLevel = g
                                        isGradeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Matière
                item {
                    ExposedDropdownMenuBox(
                        expanded = isSubjectExpanded,
                        onExpandedChange = { isSubjectExpanded = !isSubjectExpanded }
                    ) {
                        OutlinedTextField(
                            value = subject,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Matière") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSubjectExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = isSubjectExpanded,
                            onDismissRequest = { isSubjectExpanded = false }
                        ) {
                            availableSubjects.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s, fontWeight = if (s == subject) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        subject = s
                                        isSubjectExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Type de document
                item {
                    ExposedDropdownMenuBox(
                        expanded = isDocTypeExpanded,
                        onExpandedChange = { isDocTypeExpanded = !isDocTypeExpanded }
                    ) {
                        OutlinedTextField(
                            value = docType,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Type de document") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isDocTypeExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = isDocTypeExpanded,
                            onDismissRequest = { isDocTypeExpanded = false }
                        ) {
                            docTypes.distinct().forEach { dt ->
                                DropdownMenuItem(
                                    text = { Text(dt, fontWeight = if (dt == docType) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        docType = dt
                                        isDocTypeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Catégorie
                item {
                    ExposedDropdownMenuBox(
                        expanded = isCategoryExpanded,
                        onExpandedChange = { isCategoryExpanded = !isCategoryExpanded }
                    ) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Catégorie / Examen") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isCategoryExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = isCategoryExpanded,
                            onDismissRequest = { isCategoryExpanded = false }
                        ) {
                            categories.distinct().forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat, fontWeight = if (cat == category) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        category = cat
                                        isCategoryExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Année & Session
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = yearText,
                            onValueChange = { yearText = it },
                            label = { Text("Année") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = sessionTour,
                            onValueChange = { sessionTour = it },
                            label = { Text("Session / Tour") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Auteur
                item {
                    OutlinedTextField(
                        value = authorName,
                        onValueChange = { authorName = it },
                        label = { Text("Auteur / Publication") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Description
                item {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description / Notes") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Corrigés associés (Gestion Admin complète & Sync Cloud)
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (existingCorrections.isNotEmpty() || pendingCorrections.isNotEmpty()) {
                            ElectricBluePrimary.copy(alpha = 0.08f)
                        } else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (existingCorrections.isNotEmpty() || pendingCorrections.isNotEmpty()) {
                                ElectricBlueGlow.copy(alpha = 0.35f)
                            } else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FactCheck,
                                    contentDescription = null,
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(19.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Corrigé(s) du document (${existingCorrections.size + pendingCorrections.size})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Intégrez ou modifiez un corrigé accessible à tous via le cloud",
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { correctionPdfLauncher.launch("application/pdf") },
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_admin_add_correction_pdf")
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("+ PDF", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        activeAppendPendingId = null
                                        val hasCam = androidx.core.content.ContextCompat.checkSelfPermission(
                                            context,
                                            android.Manifest.permission.CAMERA
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        if (hasCam) {
                                            launchAdminCorrectionScanner()
                                        } else {
                                            correctionCameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                                        }
                                    },
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_admin_add_correction_scanner")
                                ) {
                                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("+ Scanner", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        activeAppendPendingId = null
                                        correctionMultiImageLauncher.launch("image/*")
                                    },
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("btn_admin_add_correction_gallery")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("+ Galerie", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }

                            if (!correctionStatusHint.isNullOrBlank()) {
                                Text(
                                    text = correctionStatusHint ?: "",
                                    fontSize = 11.sp,
                                    color = ElectricBlueGlow,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            existingCorrections.forEachIndexed { idx, corr ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (corr.isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Collections,
                                                contentDescription = null,
                                                tint = if (corr.isPdf) BibliobfRed else AcademicBluePrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            OutlinedTextField(
                                                value = corr.title,
                                                onValueChange = { newTitle ->
                                                    existingCorrections[idx] = corr.copy(title = newTitle)
                                                },
                                                label = { Text("Corrigé publié ${idx + 1}", fontSize = 10.sp) },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { existingCorrections.removeAt(idx) },
                                                enabled = !isSaving,
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "Supprimer le corrigé",
                                                    tint = BibliobfRed
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (corr.isPdf) "PDF en ligne • ${corr.effectivePageCount} page(s)" else "Photos en ligne • ${corr.effectivePageCount} page(s)",
                                            fontSize = 10.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                    }
                                }
                            }

                            pendingCorrections.forEachIndexed { idx, item ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, AcademicBluePrimary.copy(alpha = 0.4f))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Collections,
                                                contentDescription = null,
                                                tint = AcademicBluePrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            OutlinedTextField(
                                                value = item.title,
                                                onValueChange = { newTitle ->
                                                    pendingCorrections[idx] = item.copy(title = newTitle)
                                                },
                                                label = { Text("Nouveau corrigé ${idx + 1}", fontSize = 10.sp) },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { pendingCorrections.removeAt(idx) },
                                                enabled = !isSaving,
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "Retirer le nouveau corrigé",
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
                                                "Nouveau PDF • $ko Ko (envoi au cloud)"
                                            } else {
                                                "${item.imageUris.size} photo(s) prête(s) pour envoi cloud"
                                            }
                                            Text(
                                                text = infoText,
                                                fontSize = 10.5.sp,
                                                color = AcademicBluePrimary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (!item.isPdf) {
                                                TextButton(
                                                    onClick = {
                                                        activeAppendPendingId = item.id
                                                        correctionMultiImageLauncher.launch("image/*")
                                                    },
                                                    enabled = !isSaving
                                                ) {
                                                    Text("+ Photos", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Masquage / Visibilité
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isHidden) BibliobfOrange.copy(alpha = 0.12f) else ElectricBluePrimary.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, if (isHidden) BibliobfOrange.copy(alpha = 0.4f) else ElectricBlueGlow.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isHidden) "Document Masqué (Privé)" else "Document Visible par tous",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = if (isHidden) BibliobfOrange else ElectricBlueGlow
                                )
                                Text(
                                    text = if (isHidden) "Ce document n'apparaît plus chez les élèves." else "Ce document est accessible à tous les élèves.",
                                    fontSize = 10.5.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                            Switch(
                                checked = isHidden,
                                onCheckedChange = { isHidden = it }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedYear = yearText.trim().toIntOrNull() ?: doc.year
                    val serializedExisting = if (existingCorrections.isEmpty()) {
                        null
                    } else {
                        CorrectionJsonHelper.serializeCorrections(existingCorrections)
                    }
                    val updated = doc.copy(
                        title = title.trim(),
                        gradeLevel = gradeLevel,
                        subject = subject,
                        docType = docType,
                        category = category,
                        year = parsedYear,
                        sessionTour = sessionTour.trim(),
                        authorName = authorName.trim(),
                        description = description.trim(),
                        isHidden = isHidden,
                        correctionsJson = serializedExisting,
                        contentKeywords = "${title.trim()} $subject $gradeLevel $category $docType ${authorName.trim()}"
                    )
                    onSave(updated, pendingCorrections.toList())
                },
                enabled = !isSaving && title.isNotBlank()
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Enregistrement...", fontWeight = FontWeight.Bold)
                } else {
                    Text("Enregistrer et publier", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Annuler")
            }
        }
    )
}
