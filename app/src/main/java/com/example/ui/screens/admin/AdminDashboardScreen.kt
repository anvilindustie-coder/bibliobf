package com.example.ui.screens.admin

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ai.AiDocClassifier
import com.example.data.model.AdminBatchPdfItem
import com.example.data.model.AdminOverviewStats
import com.example.data.model.AdminUserSummary
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.model.SubjectEntity
import com.example.data.model.UserEntity
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import com.example.util.PdfThumbnailHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("Vue d'ensemble", "Élèves & Temps", "Notifications", "Documents", "Import Massif PDF", "Matières & Séries", "Signalements")

    val snackbarHostState = remember { SnackbarHostState() }
    val classifier = remember { AiDocClassifier() }
    val isDark = ThemeState.isDarkMode

    // --- Logout Confirmation Dialog ---
    var showLogoutDialog by remember { mutableStateOf(false) }

    // --- Search & Filter for Users tab ---
    var userSearchQuery by remember { mutableStateOf("") }
    var selectedUserGradeFilter by remember { mutableStateOf("Tous") }
    var userToEdit by remember { mutableStateOf<UserEntity?>(null) }
    var userToDelete by remember { mutableStateOf<UserEntity?>(null) }
    var isDeletingUser by remember { mutableStateOf(false) }

    // --- Search and filter state for documents tab ---
    var searchQuery by remember { mutableStateOf("") }
    var selectedGradeFilter by remember { mutableStateOf("Tous") }
    var documentToDelete by remember { mutableStateOf<DocumentEntity?>(null) }
    var isDeleting by remember { mutableStateOf(false) }

    // --- Notification Center State ---
    var notifTargetType by remember { mutableStateOf("ALL") } // "ALL", "GRADE", "USER"
    var notifTargetGrade by remember { mutableStateOf("3e") }
    var notifTargetUser by remember { mutableStateOf<UserEntity?>(null) }
    var notifCategory by remember { mutableStateOf("SYSTEM") } // "SYSTEM", "EXAM_ALERT", "STUDY_REMINDER", "RECOMMENDATION", "URGENT"
    var notifTitle by remember { mutableStateOf("") }
    var notifMessage by remember { mutableStateOf("") }
    var notifSelectedDocId by remember { mutableStateOf<String?>(null) }
    var isSendingNotification by remember { mutableStateOf(false) }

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
                        val fileName = getFileNameFromUri(context, uri) ?: "Document_${System.currentTimeMillis()}.pdf"
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                        val isValidPdf = bytes.size >= 4 &&
                                bytes[0] == '%'.code.toByte() &&
                                bytes[1] == 'P'.code.toByte() &&
                                bytes[2] == 'D'.code.toByte() &&
                                bytes[3] == 'F'.code.toByte()

                        if (bytes.size in 51..(50 * 1024 * 1024) && isValidPdf) {
                            val cleanName = fileName.removeSuffix(".pdf").removeSuffix(".PDF")
                            val classified = classifier.analyzeDocument(cleanName)
                            val pageCount = PdfThumbnailHelper.getExactPageCount(context, bytes)
                            val sizeMb = bytes.size / (1024.0 * 1024.0)
                            val sizeFormatted = if (sizeMb >= 1.0) String.format(Locale.US, "%.1f Mo", sizeMb) else "${bytes.size / 1024} Ko"

                            newItems.add(
                                AdminBatchPdfItem(
                                    originalFileName = fileName,
                                    fileBytes = bytes,
                                    title = cleanName.replace("_", " ").replace("-", " "),
                                    subject = classified.subject,
                                    gradeLevel = classified.gradeLevel,
                                    docType = classified.docType,
                                    category = if (classified.gradeLevel.startsWith("3")) "BEPC" else if (classified.gradeLevel.startsWith("T") || classified.gradeLevel.startsWith("1")) "BAC" else "Secondaire",
                                    year = classified.year ?: Calendar.getInstance().get(Calendar.YEAR),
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
                    snackbarHostState.showSnackbar("${newItems.size} document(s) PDF chargé(s) et pré-classé(s) !")
                }
            }
        }
    }

    // Refresh users & stats from cloud on entry
    LaunchedEffect(Unit) {
        try {
            repository.syncUsersFromCloud()
            repository.syncFromCloud()
        } catch (_: Exception) {}
    }

    // Filtered Users
    val filteredUsers = remember(userSummaries, userSearchQuery, selectedUserGradeFilter) {
        userSummaries.filter { summary ->
            val u = summary.user
            val matchesQuery = userSearchQuery.isBlank() ||
                    u.fullName.contains(userSearchQuery, ignoreCase = true) ||
                    u.email.contains(userSearchQuery, ignoreCase = true) ||
                    u.schoolName.contains(userSearchQuery, ignoreCase = true) ||
                    u.city.contains(userSearchQuery, ignoreCase = true)
            val matchesGrade = selectedUserGradeFilter == "Tous" || u.gradeLevel.equals(selectedUserGradeFilter, ignoreCase = true)
            matchesQuery && matchesGrade
        }
    }

    // Filtered Documents
    val filteredDocs = remember(allDocs, searchQuery, selectedGradeFilter) {
        allDocs.filter { doc ->
            val matchesQuery = searchQuery.isBlank() ||
                    doc.title.contains(searchQuery, ignoreCase = true) ||
                    doc.subject.contains(searchQuery, ignoreCase = true) ||
                    doc.gradeLevel.contains(searchQuery, ignoreCase = true)
            val matchesGrade = selectedGradeFilter == "Tous" || doc.gradeLevel.equals(selectedGradeFilter, ignoreCase = true)
            matchesQuery && matchesGrade
        }
    }

    LiquidGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0x44FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_admin_back")
                        ) {
                            Icon(
                                Icons.Filled.ArrowBack,
                                contentDescription = "Retour",
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Administration",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                            }
                            Text(
                                text = "Contrôle élèves & Importation réelle",
                                fontSize = 10.sp,
                                color = ElectricBlueGlow
                            )
                        }
                    }

                    // Action buttons in TopBar: Personal Account, Sync & Logout
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Switch to personal student account
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElectricBluePrimary.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, ElectricBluePrimary),
                            modifier = Modifier.clickable { onNavigateToPersonalAccount() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.School, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Mon Espace",
                                    color = ElectricBlueGlow,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Sync button
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    repository.syncUsersFromCloud()
                                    val docCount = repository.syncFromCloud()
                                    snackbarHostState.showSnackbar("Base synchronisée avec succès ($docCount documents).")
                                }
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0x44FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = "Actualiser", tint = ElectricBlueGlow, modifier = Modifier.size(16.dp))
                        }

                        // Logout button
                        IconButton(
                            onClick = { showLogoutDialog = true },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(BibliobfRed.copy(alpha = 0.15f))
                                .border(1.dp, BibliobfRed.copy(alpha = 0.6f), CircleShape)
                        ) {
                            Icon(Icons.Filled.Logout, contentDescription = "Se déconnecter", tint = BibliobfRed, modifier = Modifier.size(16.dp))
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
                // Horizontal Tabs Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabTitles.forEachIndexed { index, title ->
                        val isSelected = selectedTab == index
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedTab = index },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) LiquidBlueGradientColor else (if (isDark) Color(0x331E293B) else Color(0x44FFFFFF)),
                            border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder))
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(if (isSelected) LiquidBlueGradient else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val icon = when (index) {
                                        0 -> Icons.Filled.Insights
                                        1 -> Icons.Filled.People
                                        2 -> Icons.Filled.NotificationsActive
                                        3 -> Icons.Filled.LibraryBooks
                                        4 -> Icons.Filled.UploadFile
                                        5 -> Icons.Filled.MenuBook
                                        else -> Icons.Filled.Report
                                    }
                                    Icon(
                                        icon,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = title,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        // TAB 0: VUE D'ENSEMBLE & STATISTIQUES RÉELLES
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
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    "Statistiques 100% Réelles",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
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
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Lecteurs actifs",
                                        value = "${stats.activeUsers}",
                                        color = Color(0xFF10B981),
                                        icon = Icons.Filled.LocalActivity,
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
                                        title = "Temps d'étude cumulé",
                                        value = formatStudyTime(stats.totalTimeSpentSeconds),
                                        color = BibliobfOrange,
                                        icon = Icons.Filled.Timer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Documents en ligne",
                                        value = "${stats.totalDocuments}",
                                        color = BibliobfPurple,
                                        icon = Icons.Filled.MenuBook,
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
                                        title = "Lectures totales",
                                        value = "${stats.totalReads}",
                                        color = ElectricBluePrimary,
                                        icon = Icons.Filled.AutoStories,
                                        modifier = Modifier.weight(1f)
                                    )
                                    AdminGlassStatCard(
                                        title = "Téléchargements",
                                        value = "${stats.totalDownloads}",
                                        color = Color(0xFF14B8A6),
                                        icon = Icons.Filled.Download,
                                        modifier = Modifier.weight(1f)
                                    )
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { selectedTab = 1 },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.People, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Élèves", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 2 },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Notifier", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { selectedTab = 4 },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Import PDF", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // TAB 1: GESTION DES ÉLÈVES INSCRITS, TEMPS D'ÉTUDE & CONTRÔLE
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            // Search bar
                            OutlinedTextField(
                                value = userSearchQuery,
                                onValueChange = { userSearchQuery = it },
                                placeholder = { Text("Rechercher un élève par nom, lycée, ville, email...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricBlueGlow) },
                                trailingIcon = {
                                    if (userSearchQuery.isNotBlank()) {
                                        IconButton(onClick = { userSearchQuery = "" }) {
                                            Icon(Icons.Filled.Clear, contentDescription = "Effacer", tint = Color.Gray)
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // Grade filter row
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val grades = listOf("Tous", "6e", "5e", "4e", "3e", "2nde", "1ère", "Terminale", "BAC", "Licence")
                                items(grades) { grade ->
                                    val isSelected = selectedUserGradeFilter == grade
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedUserGradeFilter = grade },
                                        label = { Text(grade, fontSize = 11.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricBluePrimary,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                "${filteredUsers.size} élève(s) inscrit(s)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            if (filteredUsers.isEmpty()) {
                                EmptyStateView(
                                    icon = Icons.Filled.PersonOff,
                                    title = "Aucun élève trouvé",
                                    description = "Aucun utilisateur ne correspond à votre filtre de recherche."
                                )
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(filteredUsers, key = { "user_${it.user.id}" }) { summary ->
                                        val u = summary.user
                                        LiquidGlassCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            cornerRadius = 14.dp
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // User Avatar
                                                Box(
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .clip(CircleShape)
                                                        .background(if (u.role == "ADMIN") BibliobfPurple.copy(alpha = 0.2f) else ElectricBluePrimary.copy(alpha = 0.2f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        if (u.role == "ADMIN") Icons.Filled.AdminPanelSettings else Icons.Filled.Person,
                                                        contentDescription = null,
                                                        tint = if (u.role == "ADMIN") BibliobfPurple else ElectricBlueGlow
                                                    )
                                                }

                                                Spacer(modifier = Modifier.width(12.dp))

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
                                                        color = ElectricBlueGlow
                                                    )

                                                    if (u.email.isNotBlank()) {
                                                        Text(
                                                            u.email,
                                                            fontSize = 10.sp,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))
                                            HorizontalDivider(color = if (isDark) DarkGlassBorder else LightGlassBorder, thickness = 0.5.dp)
                                            Spacer(modifier = Modifier.height(8.dp))

                                            // Real Stats Badges Row for this user
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Real Time Spent
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = BibliobfOrange.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, BibliobfOrange.copy(alpha = 0.4f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(Icons.Filled.Timer, contentDescription = null, tint = BibliobfOrange, modifier = Modifier.size(13.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "Temps: ${formatStudyTime(summary.totalReadingTimeSeconds.toLong())}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = BibliobfOrange
                                                        )
                                                    }
                                                }

                                                // Reads count
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = ElectricBluePrimary.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.4f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(Icons.Filled.AutoStories, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(13.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "${summary.readDocumentsCount} lu(s)",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = ElectricBlueGlow
                                                        )
                                                    }
                                                }

                                                // Downloads count
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = BibliobfPurple.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, BibliobfPurple.copy(alpha = 0.4f))
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(Icons.Filled.Download, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(13.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = "${summary.downloadsCount} téléch.",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = BibliobfPurple
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))

                                            // Action Buttons Row: Direct Notif, Edit, Delete
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                // Send Notif
                                                OutlinedButton(
                                                    onClick = {
                                                        notifTargetType = "USER"
                                                        notifTargetUser = u
                                                        notifTitle = "Message personnel à ${u.fullName}"
                                                        selectedTab = 2
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(vertical = 4.dp)
                                                ) {
                                                    Icon(Icons.Filled.Send, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(13.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Notifier", fontSize = 11.sp, color = ElectricBlueGlow, fontWeight = FontWeight.Bold)
                                                }

                                                // Edit User
                                                OutlinedButton(
                                                    onClick = { userToEdit = u },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(vertical = 4.dp)
                                                ) {
                                                    Icon(Icons.Filled.Edit, contentDescription = null, tint = BibliobfPurple, modifier = Modifier.size(13.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Modifier", fontSize = 11.sp, color = BibliobfPurple, fontWeight = FontWeight.Bold)
                                                }

                                                // Delete User
                                                IconButton(
                                                    onClick = { userToDelete = u },
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(BibliobfRed.copy(alpha = 0.12f))
                                                ) {
                                                    Icon(Icons.Filled.DeleteForever, contentDescription = "Supprimer l'élève", tint = BibliobfRed, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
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
                                                .background(BibliobfPurple.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = BibliobfPurple)
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                "Diffuser une Notification Réelle",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )
                                            Text(
                                                "Délivrance garantie sur le téléphone de chaque élève ciblé dès qu'il a la connexion.",
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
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
                                            Text(
                                                "Veuillez choisir un élève depuis l'onglet « Élèves & Temps » ou via la recherche ci-dessous.",
                                                fontSize = 11.sp,
                                                color = BibliobfOrange
                                            )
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

                                    // Live Phone Notification Preview
                                    Text("Aperçu de la notification sur le téléphone de l'élève :", fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                    Spacer(modifier = Modifier.height(6.dp))

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isDark) Color(0x550F172A) else Color(0xCCFFFFFF),
                                        border = BorderStroke(1.dp, if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") BibliobfRed else ElectricBlueGlow)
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
                                                    .background(
                                                        if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") BibliobfRed.copy(alpha = 0.2f) else ElectricBluePrimary.copy(alpha = 0.2f)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") Icons.Filled.Warning else Icons.Filled.NotificationsActive,
                                                    contentDescription = null,
                                                    tint = if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") BibliobfRed else ElectricBlueGlow,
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
                                                        color = if (notifCategory == "URGENT" || notifCategory == "EXAM_ALERT") BibliobfRed else ElectricBlueGlow,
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

                                    Spacer(modifier = Modifier.height(16.dp))

                                    LiquidGlassButton(
                                        text = if (isSendingNotification) "Envoi et diffusion en cours..." else "Diffuser la notification",
                                        icon = if (isSendingNotification) null else Icons.Filled.Send,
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
                                            coroutineScope.launch {
                                                val result = repository.adminSendTargetedNotification(
                                                    context = context,
                                                    targetType = notifTargetType,
                                                    targetGrade = if (notifTargetType == "GRADE") notifTargetGrade else null,
                                                    targetUserId = if (notifTargetType == "USER") notifTargetUser?.id else null,
                                                    title = notifTitle.trim(),
                                                    message = notifMessage.trim(),
                                                    category = notifCategory,
                                                    targetDocId = notifSelectedDocId
                                                )

                                                isSendingNotification = false
                                                result.fold(
                                                    onSuccess = { count ->
                                                        snackbarHostState.showSnackbar("Notification diffusée avec succès à $count élève(s) !")
                                                        notifTitle = ""
                                                        notifMessage = ""
                                                    },
                                                    onFailure = { err ->
                                                        snackbarHostState.showSnackbar("Erreur lors de l'envoi : ${err.message}")
                                                    }
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    3 -> {
                        // TAB 3: GESTION COMPLÈTE & SUPPRESSION DES PDF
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

                            Text(
                                "${filteredDocs.size} document(s) trouvé(s)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )

                            Spacer(modifier = Modifier.height(8.dp))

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
                                        LiquidGlassCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            cornerRadius = 14.dp
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        doc.title,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            "${doc.subject} • ${doc.year} • ${doc.docType}",
                                                            fontSize = 11.sp,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = if (doc.rating > 0f) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                                            contentDescription = null,
                                                            tint = if (doc.rating > 0f) BibliobfYellow else (if (isDark) DarkTextTertiary else LightTextTertiary),
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = if (doc.rating > 0f) String.format(java.util.Locale.US, "%.1f/5", doc.rating) else "-",
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (doc.rating > 0f) (if (isDark) Color(0xFFFDE047) else Color(0xFFB45309)) else (if (isDark) DarkTextTertiary else LightTextTertiary)
                                                        )
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Icon(
                                                            imageVector = Icons.Filled.Download,
                                                            contentDescription = null,
                                                            tint = SkyBlueLight,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = "${doc.downloadCount} téléch.",
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                        )
                                                    }
                                                }

                                                Row {
                                                    IconButton(onClick = { onNavigateToDetail(doc.id) }) {
                                                        Icon(Icons.Filled.Visibility, contentDescription = "Consulter", tint = ElectricBlueGlow)
                                                    }
                                                    IconButton(onClick = {
                                                        coroutineScope.launch {
                                                            repository.adminToggleHide(doc.id, !doc.isHidden)
                                                            snackbarHostState.showSnackbar(if (doc.isHidden) "Document réactivé" else "Document masqué")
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

                    4 -> {
                        // TAB 4: IMPORTATION MASSIVE DE VRAIS FICHIERS PDF DU TÉLÉPHONE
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
                                                    selectedTab = 3
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    5 -> {
                        // TAB 5: GESTION DES MATIÈRES & PROGRAMMES SCOLAIRES / TECHNIQUES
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
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Filled.MenuBook, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(20.dp))
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        "Programmes & Matières",
                                                        fontSize = 17.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                    )
                                                }
                                                Text(
                                                    "${allSubjectsList.size} matière(s) intégrée(s) dans la base centrale",
                                                    fontSize = 11.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                            }

                                            Button(
                                                onClick = { showAddSubjectForm = !showAddSubjectForm },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (showAddSubjectForm) BibliobfRed.copy(alpha = 0.85f) else ElectricBluePrimary
                                                )
                                            ) {
                                                Icon(
                                                    if (showAddSubjectForm) Icons.Filled.Close else Icons.Filled.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (showAddSubjectForm) "Fermer" else "Nouvelle Matière", fontSize = 12.sp)
                                            }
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

                    6 -> {
                        // TAB 6: SIGNALEMENTS & MODÉRATION (was 5)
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "Signalement : ${report.reason}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = BibliobfRed
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    "Document ID: ${report.docId}",
                                                    fontSize = 11.sp,
                                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                                )
                                                if (report.details.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        report.details,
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                        label = { Text("Établissement / Lycée") },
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
                        isSavingUser = true
                        coroutineScope.launch {
                            val updated = targetUser.copy(
                                fullName = editName.trim(),
                                gradeLevel = editGrade.trim(),
                                schoolName = editSchool.trim(),
                                city = editCity.trim(),
                                role = editRole
                            )
                            repository.adminUpdateStudent(updated)
                            isSavingUser = false
                            userToEdit = null
                            snackbarHostState.showSnackbar("Profil de ${updated.fullName} mis à jour avec succès.")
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
                    "Êtes-vous sûr de vouloir supprimer définitivement « ${doc.title} » ?\n\nCette action supprimera également le fichier PDF et la couverture associée du stockage Supabase."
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
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode

    LiquidGlassCard(
        modifier = modifier,
        cornerRadius = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, color = color)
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
        Spacer(modifier = Modifier.height(4.dp))
        Text(title, fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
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
