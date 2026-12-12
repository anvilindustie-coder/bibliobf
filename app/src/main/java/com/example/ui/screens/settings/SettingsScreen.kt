package com.example.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.EducationTaxonomy
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.data.model.SecretQuestionCatalog
import com.example.data.model.UserSettingsEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.*
import com.example.util.SmartNotificationManager
import com.example.util.TtsHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateBack: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToAdmin: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val systemInDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDark = ThemeState.isDarkMode

    val userId = currentUser?.id ?: "student_mohamed_1"
    val userSettingsFlow = remember(userId) { repository.getUserSettings(userId) }
    val currentSettings by userSettingsFlow.collectAsStateWithLifecycle(initialValue = null)

    // Local mutable state copy for settings — aligned with LanguageState.currentLanguage
    var settingsState by remember(userId) {
        mutableStateOf(
            UserSettingsEntity(
                userId = userId,
                language = LanguageState.currentLanguage
            )
        )
    }

    LaunchedEffect(currentSettings, userId) {
        val loaded = currentSettings
        if (loaded != null) {
            settingsState = loaded
            ThemeState.applyTextSize(loaded.textSize)
            ThemeState.highContrast = loaded.highContrast
            ThemeState.reduceAnimations = loaded.reduceAnimations
            ThemeState.largeTouchTargets = loaded.largeTouchTargets
            ThemeState.ttsSpeed = loaded.ttsVoiceSpeed
            ThemeState.ttsEnabled = true
            if (loaded.language != LanguageState.currentLanguage) {
                LanguageState.setLanguage(loaded.language, context, explicit = true, userId = userId)
            }
        } else {
            val activeLang = LanguageState.getPersistedLanguageForUser(context, userId)
            settingsState = settingsState.copy(userId = userId, language = activeLang)
        }
    }

    fun saveSettings(newSettings: UserSettingsEntity) {
        val normalized = newSettings.copy(userId = userId)
        settingsState = normalized
        LanguageState.setLanguage(normalized.language, context, explicit = true, userId = userId)
        ThemeState.applyThemeMode(normalized.themeMode, systemInDark)
        ThemeState.applyTextSize(normalized.textSize)
        ThemeState.highContrast = normalized.highContrast
        ThemeState.reduceAnimations = normalized.reduceAnimations
        ThemeState.largeTouchTargets = normalized.largeTouchTargets
        ThemeState.ttsSpeed = normalized.ttsVoiceSpeed
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            repository.saveUserSettings(normalized)
        }
    }

    // Dialog & Modal states
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showGradePickerDialog by remember { mutableStateOf(false) }
    var showSmartNotificationsDialog by remember { mutableStateOf(false) }
    var showAccessibilityDialog by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showStudyGoalsDialog by remember { mutableStateOf(false) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showSecretRecoveryDialog by remember { mutableStateOf(false) }
    var showConfirmLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }

    // Edit profile temp fields
    var editFullName by remember { mutableStateOf("") }
    var editSchoolName by remember { mutableStateOf("") }
    var editCity by remember { mutableStateOf("") }
    var editSeries by remember { mutableStateOf("") }
    var editGrade by remember { mutableStateOf("") }
    var editSubjects by remember { mutableStateOf("") }

    // Image Picker for profile photo
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                authRepository.updateProfilePhoto(uri.toString())
                snackbarHostState.showSnackbar("Photo de profil mise à jour avec succès !")
            }
        }
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x221E293B) else Color(0x22FFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_settings_back")
                                .semantics { contentDescription = AppStrings.t("action_back") }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowBack,
                                contentDescription = AppStrings.t("action_back"),
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppStrings.t("nav_settings"),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = AppStrings.t("settings_subtitle"),
                                fontSize = 11.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp)
                    .testTag("screen_settings"),
                contentPadding = PaddingValues(bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. HERO USER PROFILE CARD
                item {
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .clickable {
                                editFullName = currentUser?.fullName ?: ""
                                editSchoolName = currentUser?.schoolName ?: ""
                                editCity = currentUser?.city ?: "Ouagadougou"
                                editSeries = currentUser?.seriesOrOption ?: "Enseignement Général"
                                editGrade = currentUser?.gradeLevel ?: "3e"
                                editSubjects = currentUser?.preferredSubjects ?: ""
                                showEditProfileDialog = true
                            },
                        cornerRadius = 24.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Avatar with camera indicator and cloud sync
                            com.example.ui.components.StudentAvatar(
                                photoUri = currentUser?.profilePhotoUri,
                                fullName = currentUser?.fullName,
                                size = 68.dp,
                                borderWidth = 2.dp,
                                showEditBadge = true,
                                onEditClick = { imagePickerLauncher.launch("image/*") },
                                onClick = { imagePickerLauncher.launch("image/*") }
                            )

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                // Nom complet sur sa propre ligne sans compression
                                Text(
                                    text = currentUser?.fullName?.ifBlank { AppStrings.t("profile_student_default") } ?: AppStrings.t("profile_student_default"),
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                // Établissement
                                Text(
                                    text = currentUser?.schoolName?.ifBlank { AppStrings.t("profile_school_placeholder") } ?: AppStrings.t("profile_school_placeholder"),
                                    fontSize = 12.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(5.dp))

                                // Classe & Ville alignées proprement
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = ElectricBluePrimary.copy(alpha = 0.15f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(0.8.dp, ElectricBlueGlow.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = currentUser?.gradeLevel?.ifBlank { "3e" } ?: "3e",
                                            color = ElectricBlueGlow,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            maxLines = 1
                                        )
                                    }

                                    Text(
                                        text = "${currentUser?.city ?: "Burkina Faso"} • ${AppStrings.t("action_filter_all").replace("Tous", "Modifier").let { AppStrings.t("profile_menu_edit") }}",
                                        fontSize = 11.sp,
                                        color = ElectricBlueGlow,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFEFF6FF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = AppStrings.t("profile_menu_edit"),
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // =========================================================
                // SECTION 1: MON COMPTE & SCOLARITÉ
                // =========================================================
                item {
                    SettingsSectionHeader(title = AppStrings.t("settings_sec_account"), isDark = isDark)
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsGroupCard {
                        SettingsRowItem(
                            icon = Icons.Filled.School,
                            iconTint = SkyBlueLight,
                            iconBg = SkyBlueContainer,
                            title = AppStrings.t("settings_row_change_grade"),
                            isDark = isDark,
                            testTag = "btn_settings_change_grade",
                            showDivider = true,
                            onClick = { showGradePickerDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.Person,
                            iconTint = ElectricBlueGlow,
                            iconBg = ElectricBluePrimary.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_personal_info"),
                            isDark = isDark,
                            testTag = "btn_settings_account",
                            showDivider = true,
                            onClick = {
                                editFullName = currentUser?.fullName ?: ""
                                editSchoolName = currentUser?.schoolName ?: ""
                                editCity = currentUser?.city ?: "Ouagadougou"
                                editSeries = currentUser?.seriesOrOption ?: "Enseignement Général"
                                editGrade = currentUser?.gradeLevel ?: "3e"
                                editSubjects = currentUser?.preferredSubjects ?: ""
                                showEditProfileDialog = true
                            }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.MenuBook,
                            iconTint = BibliobfGreen,
                            iconBg = BibliobfGreen.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_study_goals"),
                            isDark = isDark,
                            testTag = "btn_settings_study_goals",
                            showDivider = true,
                            onClick = { showStudyGoalsDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.LockReset,
                            iconTint = SlateBluePrimary,
                            iconBg = SlateBluePrimary.copy(alpha = 0.15f),
                            title = "Question secrète (Récupération)",
                            statusText = if (!currentUser?.secretQuestion.isNullOrBlank()) "Configurée" else "À configurer",
                            isDark = isDark,
                            testTag = "btn_settings_secret_recovery",
                            showDivider = false,
                            onClick = { showSecretRecoveryDialog = true }
                        )
                    }
                }

                // =========================================================
                // SECTION 2: PRÉFÉRENCES & CONFORT
                // =========================================================
                item {
                    SettingsSectionHeader(title = AppStrings.t("settings_sec_preferences"), isDark = isDark)
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsGroupCard {
                        SettingsRowItem(
                            icon = if (settingsState.notificationsEnabled) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                            iconTint = if (settingsState.notificationsEnabled) BibliobfYellow else Color.Gray,
                            iconBg = (if (settingsState.notificationsEnabled) BibliobfYellow else Color.Gray).copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_notifications"),
                            isDark = isDark,
                            testTag = "btn_settings_notifications",
                            showDivider = true,
                            onClick = { showSmartNotificationsDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.Palette,
                            iconTint = BibliobfPurple,
                            iconBg = BibliobfPurple.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_theme"),
                            isDark = isDark,
                            testTag = "btn_settings_appearance",
                            showDivider = true,
                            onClick = { showAppearanceDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.Language,
                            iconTint = BibliobfCyan,
                            iconBg = BibliobfCyan.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_category_language"),
                            statusText = "${LanguageState.getLanguageItem().nativeName} (${LanguageState.getLanguageItem().flagEmoji})",
                            isDark = isDark,
                            testTag = "btn_settings_language",
                            showDivider = true,
                            onClick = { showLanguageDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.AccessibilityNew,
                            iconTint = Color(0xFFEC4899),
                            iconBg = Color(0xFFEC4899).copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_accessibility"),
                            isDark = isDark,
                            testTag = "btn_settings_accessibility",
                            showDivider = false,
                            onClick = { showAccessibilityDialog = true }
                        )
                    }
                }

                // =========================================================
                // SECTION 3: DONNÉES & SYSTÈME
                // =========================================================
                item {
                    SettingsSectionHeader(title = AppStrings.t("settings_sec_data"), isDark = isDark)
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsGroupCard {
                        SettingsRowItem(
                            icon = Icons.Filled.Storage,
                            iconTint = ElectricBlueGlow,
                            iconBg = ElectricBluePrimary.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_storage"),
                            isDark = isDark,
                            testTag = "btn_settings_storage",
                            showDivider = true,
                            onClick = { showStorageDialog = true }
                        )

                        SettingsRowItem(
                            icon = Icons.Filled.Security,
                            iconTint = MidnightCobalt,
                            iconBg = MidnightCobalt.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_privacy"),
                            isDark = isDark,
                            testTag = "btn_settings_privacy",
                            showDivider = false,
                            onClick = { showPrivacyDialog = true }
                        )
                    }
                }

                // =========================================================
                // SECTION 4: APPLICATION & INFORMATIONS
                // =========================================================
                item {
                    SettingsSectionHeader(title = AppStrings.t("settings_sec_about"), isDark = isDark)
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsGroupCard {
                        if (currentUser?.role == "ADMIN") {
                            SettingsRowItem(
                                icon = Icons.Filled.AdminPanelSettings,
                                iconTint = BibliobfPurple,
                                iconBg = BibliobfPurple.copy(alpha = 0.2f),
                                title = AppStrings.t("settings_row_admin"),
                                isDark = isDark,
                                testTag = "btn_settings_admin",
                                showDivider = true,
                                onClick = onNavigateToAdmin
                            )
                        }

                        SettingsRowItem(
                            icon = Icons.Filled.Info,
                            iconTint = BibliobfYellow,
                            iconBg = BibliobfYellow.copy(alpha = 0.15f),
                            title = AppStrings.t("settings_row_about"),
                            isDark = isDark,
                            testTag = "btn_settings_about",
                            showDivider = false,
                            onClick = onNavigateToAbout
                        )
                    }
                }

                // =========================================================
                // LOGOUT BUTTON
                // =========================================================
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showConfirmLogoutDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("btn_settings_logout")
                            .semantics { contentDescription = AppStrings.t("settings_btn_logout") },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = BibliobfRed.copy(alpha = 0.06f)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Logout,
                            contentDescription = null,
                            tint = BibliobfRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = AppStrings.t("settings_btn_logout"),
                            color = BibliobfRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // GOOGLE PLAY ACCOUNT DELETION COMPLIANT BUTTON
                    TextButton(
                        onClick = { showDeleteAccountDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_settings_delete_account"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = AppStrings.t("settings_btn_delete_account"),
                            color = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // MODAL DIALOGS
    // -------------------------------------------------------------

    // 0. QUICK GRADE PICKER DIALOG (Changer de classe scolaire)
    if (showGradePickerDialog) {
        com.example.ui.components.GradePickerDialog(
            currentGrade = currentUser?.gradeLevel ?: "3e",
            onGradeSelected = { newGrade ->
                showGradePickerDialog = false
                coroutineScope.launch {
                    authRepository.updateGradeLevel(newGrade)
                    snackbarHostState.showSnackbar("Classe mise à jour : $newGrade")
                }
            },
            onDismiss = { showGradePickerDialog = false }
        )
    }

    // 1. SMART NOTIFICATIONS COMPREHENSIVE DIALOG
    if (showSmartNotificationsDialog) {
        SmartNotificationsSettingsDialog(
            settings = settingsState,
            isDark = isDark,
            onSave = { updated ->
                saveSettings(updated)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Préférences de notifications enregistrées !")
                }
            },
            onTestNotification = { category ->
                coroutineScope.launch {
                    val result = SmartNotificationManager.evaluateAndSendSmartNotification(
                        context = context,
                        userId = userId,
                        forceTest = true,
                        forcedCategory = category
                    )
                    if (result.sent) {
                        snackbarHostState.showSnackbar("Notification test envoyée : « ${result.title} »")
                    } else {
                        snackbarHostState.showSnackbar("Évaluation : ${result.reason}")
                    }
                }
            },
            onDismiss = { showSmartNotificationsDialog = false }
        )
    }

    // 2. ACCESSIBILITY DIALOG
    if (showAccessibilityDialog) {
        AccessibilitySettingsDialog(
            settings = settingsState,
            isDark = isDark,
            onSave = { updated ->
                saveSettings(updated)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Paramètres d'accessibilité appliqués !")
                }
            },
            onDismiss = { showAccessibilityDialog = false }
        )
    }

    // 3. APPEARANCE DIALOG
    if (showAppearanceDialog) {
        AppearanceSettingsDialog(
            currentMode = settingsState.themeMode,
            isDark = isDark,
            onSelectMode = { mode ->
                val updated = settingsState.copy(themeMode = mode)
                saveSettings(updated)
                showAppearanceDialog = false
            },
            onDismiss = { showAppearanceDialog = false }
        )
    }

    // LANGUAGE DIALOG
    if (showLanguageDialog) {
        LanguageSettingsDialog(
            currentLang = LanguageState.currentLanguage,
            isDark = isDark,
            onSelectLang = { lang ->
                val updated = settingsState.copy(language = lang)
                saveSettings(updated)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    // 4. STUDY GOALS DIALOG
    if (showStudyGoalsDialog) {
        StudyGoalsSettingsDialog(
            currentGoal = currentUser?.readingGoalPagesPerWeek ?: 30,
            preferredSubjects = currentUser?.preferredSubjects ?: "",
            userGrade = currentUser?.gradeLevel ?: "3e",
            userSeries = currentUser?.seriesOrOption ?: "Enseignement Général",
            isDark = isDark,
            onSave = { newGoal, newSubjects ->
                showStudyGoalsDialog = false
                coroutineScope.launch {
                    authRepository.updateStudyGoals(
                        goalPagesPerWeek = newGoal,
                        subjects = newSubjects
                    )
                    snackbarHostState.showSnackbar("Objectif d'études mis à jour !")
                }
            },
            onDismiss = { showStudyGoalsDialog = false }
        )
    }

    // 5. STORAGE & CACHE DIALOG
    if (showStorageDialog) {
        StorageSettingsDialog(
            repository = repository,
            settings = settingsState,
            isDark = isDark,
            onSave = { updated ->
                saveSettings(updated)
            },
            onClearCache = {
                coroutineScope.launch {
                    val success = repository.clearCache(context)
                    if (success) {
                        snackbarHostState.showSnackbar("Cache de l'application vidé avec succès !")
                    } else {
                        snackbarHostState.showSnackbar("Échec du vidage du cache.")
                    }
                }
            },
            onDismiss = { showStorageDialog = false }
        )
    }

    // 6. PRIVACY & PERMISSIONS DIALOG
    if (showPrivacyDialog) {
        PrivacySettingsDialog(
            context = context,
            isDark = isDark,
            onDismiss = { showPrivacyDialog = false }
        )
    }

    // 6B. SECRET RECOVERY QUESTION DIALOG
    if (showSecretRecoveryDialog) {
        SecretRecoverySettingsDialog(
            currentQuestion = currentUser?.secretQuestion ?: "",
            isDark = isDark,
            onSave = { q, a ->
                coroutineScope.launch {
                    val res = authRepository.updateSecretRecovery(q, a)
                    res.fold(
                        onSuccess = {
                            showSecretRecoveryDialog = false
                            snackbarHostState.showSnackbar("Question secrète enregistrée !")
                        },
                        onFailure = { err ->
                            snackbarHostState.showSnackbar(err.message ?: "Erreur lors de l'enregistrement.")
                        }
                    )
                }
            },
            onDismiss = { showSecretRecoveryDialog = false }
        )
    }

    // 7. EDIT PROFILE DIALOG (Sans sélecteur de classe, design moderne & réactif)
    if (showEditProfileDialog) {
        LaunchedEffect(Unit) {
            RemoteSchoolsManager.prefetchAndListen(context)
        }
        val customSchools by RemoteSchoolsManager.customSchoolsFlow.collectAsStateWithLifecycle()
        val activeGrade = currentUser?.gradeLevel?.ifBlank { editGrade } ?: editGrade.ifBlank { "3e" }
        val cities = remember(customSchools) {
            SchoolDirectory.getAllCities(customSchools)
        }
        val seriesOptions = remember(activeGrade) {
            (EducationTaxonomy.getSeriesOptionsForGrade(activeGrade) + EducationTaxonomy.ALL_SERIES_OPTIONS).distinct()
        }
        val availableSubjectsList = remember(activeGrade, editSeries) {
            EducationTaxonomy.getSubjectsForProfile(activeGrade, editSeries)
        }

        var selectedSubjectsSet by remember(editSubjects, availableSubjectsList) {
            val normalizedSaved = editSubjects.split(",", ";")
                .map { EducationTaxonomy.normalizeSubjectName(it) }
                .filter { it.isNotBlank() }
                .toSet()
            mutableStateOf(normalizedSaved)
        }

        var isCityExpanded by remember { mutableStateOf(false) }
        var isSchoolExpanded by remember { mutableStateOf(false) }
        var isSeriesExpanded by remember { mutableStateOf(false) }

        val dynamicFilteredSchools = remember(editSchoolName, editCity, customSchools) {
            SchoolDirectory.searchSchools(
                query = editSchoolName,
                city = editCity,
                strictCity = true,
                customMap = customSchools
            )
        }

        Dialog(
            onDismissRequest = { showEditProfileDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.93f)
                    .widthIn(max = 520.dp)
                    .heightIn(max = 640.dp),
                shape = RoundedCornerShape(24.dp),
                color = if (isDark) Color(0xFF0F172A) else Color.White,
                border = BorderStroke(
                    if (ThemeState.highContrast) 2.dp else 1.dp,
                    if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                    else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                ),
                shadowElevation = 12.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header moderne avec badge de la classe active (sans sélecteur ici)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        ElectricBluePrimary.copy(alpha = if (isDark) 0.22f else 0.10f),
                                        BibliobfCyan.copy(alpha = if (isDark) 0.14f else 0.06f)
                                    )
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(ElectricBluePrimary.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = AppStrings.t("settings_row_personal_info"),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 16.5.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Text(
                                    text = "Profil • $activeGrade",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ElectricBlueGlow
                                )
                            }
                        }
                        IconButton(onClick = { showEditProfileDialog = false }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = AppStrings.t("action_close"),
                                tint = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }

                    // Contenu scrollable réactif
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = editFullName,
                            onValueChange = { editFullName = it },
                            label = { Text(AppStrings.t("field_fullname")) },
                            leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null, tint = ElectricBlueGlow) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Ville / Localité
                        ExposedDropdownMenuBox(
                            expanded = isCityExpanded,
                            onExpandedChange = { isCityExpanded = !isCityExpanded }
                        ) {
                            OutlinedTextField(
                                value = editCity,
                                onValueChange = { editCity = it },
                                label = { Text(AppStrings.t("field_city")) },
                                leadingIcon = { Icon(Icons.Filled.LocationCity, contentDescription = null, tint = ElectricBlueGlow) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isCityExpanded) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = isCityExpanded,
                                onDismissRequest = { isCityExpanded = false }
                            ) {
                                cities.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text(c, fontWeight = if (c == editCity) FontWeight.Bold else FontWeight.Normal) },
                                        onClick = {
                                            editCity = c
                                            isCityExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Établissement (autocomplétion dynamique)
                        ExposedDropdownMenuBox(
                            expanded = isSchoolExpanded && dynamicFilteredSchools.isNotEmpty(),
                            onExpandedChange = { isSchoolExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = editSchoolName,
                                onValueChange = {
                                    editSchoolName = it
                                    isSchoolExpanded = true
                                },
                                label = { Text(AppStrings.t("field_school")) },
                                leadingIcon = { Icon(Icons.Filled.Apartment, contentDescription = null, tint = ElectricBlueGlow) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSchoolExpanded) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = isSchoolExpanded && dynamicFilteredSchools.isNotEmpty(),
                                onDismissRequest = { isSchoolExpanded = false }
                            ) {
                                dynamicFilteredSchools.take(8).forEach { school ->
                                    DropdownMenuItem(
                                        text = { Text(school, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                                        onClick = {
                                            editSchoolName = school
                                            isSchoolExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Série / Option (adaptée à la classe)
                        ExposedDropdownMenuBox(
                            expanded = isSeriesExpanded,
                            onExpandedChange = { isSeriesExpanded = !isSeriesExpanded }
                        ) {
                            OutlinedTextField(
                                value = editSeries,
                                onValueChange = { editSeries = it },
                                readOnly = true,
                                label = { Text(AppStrings.t("field_series")) },
                                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null, tint = ElectricBlueGlow) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSeriesExpanded) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = isSeriesExpanded,
                                onDismissRequest = { isSeriesExpanded = false }
                            ) {
                                seriesOptions.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s, fontSize = 13.sp, fontWeight = if (s == editSeries) FontWeight.Bold else FontWeight.Normal) },
                                        onClick = {
                                            editSeries = s
                                            isSeriesExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Matières d'intérêt filtrées par classe et option
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Matières d'intérêt",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ElectricBluePrimary.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "${selectedSubjectsSet.size} choisie(s)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ElectricBlueGlow,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            availableSubjectsList.chunked(2).forEach { rowSubjects ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowSubjects.forEach { sub ->
                                        val isSelected = selectedSubjectsSet.contains(sub)
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    selectedSubjectsSet = if (isSelected) {
                                                        selectedSubjectsSet - sub
                                                    } else {
                                                        selectedSubjectsSet + sub
                                                    }
                                                    editSubjects = selectedSubjectsSet.joinToString(", ")
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                                    contentDescription = null,
                                                    tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = sub,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (rowSubjects.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // Actions pied de page
                    HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showEditProfileDialog = false }) {
                            Text(AppStrings.t("action_cancel"))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                showEditProfileDialog = false
                                val finalSubjects = if (selectedSubjectsSet.isNotEmpty()) {
                                    selectedSubjectsSet.joinToString(", ")
                                } else {
                                    editSubjects.trim()
                                }
                                coroutineScope.launch {
                                    authRepository.updateProfile(
                                        fullName = editFullName,
                                        gradeLevel = activeGrade,
                                        schoolName = editSchoolName,
                                        city = editCity,
                                        seriesOrOption = editSeries,
                                        preferredSubjects = finalSubjects
                                    )
                                    snackbarHostState.showSnackbar(AppStrings.t("profile_updated_toast"))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary)
                        ) {
                            Text(AppStrings.t("action_save"), fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }

    // 8. CONFIRM LOGOUT DIALOG
    if (showConfirmLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmLogoutDialog = false },
            title = { Text(AppStrings.t("settings_logout_confirm_title"), fontWeight = FontWeight.Bold) },
            text = { Text(AppStrings.t("settings_logout_confirm_msg")) },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmLogoutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed)
                ) {
                    Text(AppStrings.t("action_logout"), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmLogoutDialog = false }) {
                    Text(AppStrings.t("action_cancel"))
                }
            }
        )
    }

    // 9. GOOGLE PLAY MANDATORY ACCOUNT DELETION DIALOG
    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingAccount) showDeleteAccountDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = BibliobfRed,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = AppStrings.t("settings_delete_account_dialog_title"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = BibliobfRed
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = AppStrings.t("settings_delete_account_dialog_desc"),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                    if (isDeletingAccount) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = BibliobfRed,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Suppression définitive des données...",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = BibliobfRed
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!isDeletingAccount) {
                            isDeletingAccount = true
                            coroutineScope.launch {
                                val result = authRepository.deleteAccount()
                                isDeletingAccount = false
                                showDeleteAccountDialog = false
                                if (result.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        "Votre compte et vos données ont été définitivement supprimés.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    onSignOut()
                                } else {
                                    snackbarHostState.showSnackbar(
                                        "Erreur lors de la suppression : ${result.exceptionOrNull()?.message}"
                                    )
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                    enabled = !isDeletingAccount
                ) {
                    Text("Supprimer définitivement", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAccountDialog = false },
                    enabled = !isDeletingAccount
                ) {
                    Text(AppStrings.t("action_cancel"))
                }
            }
        )
    }
}

// -------------------------------------------------------------
// HELPER UI COMPOSABLES (REDESIGNED SECTIONED SETTINGS)
// -------------------------------------------------------------

@Composable
fun SettingsSectionHeader(title: String, isDark: Boolean) {
    Text(
        text = title.uppercase(),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = if (isDark) ElectricBlueGlow.copy(alpha = 0.85f) else SlateBluePrimary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
fun SettingsRowItem(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    statusText: String? = null,
    isDark: Boolean,
    testTag: String,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (ThemeState.largeTouchTargets) 56.dp else 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onClick() }
                .padding(vertical = 10.dp, horizontal = 2.dp)
                .testTag(testTag)
                .semantics { contentDescription = "$title: ${statusText ?: ""}" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }

            Spacer(modifier = Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                if (!statusText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = if (isDark) DarkTextSecondary.copy(alpha = 0.45f) else LightTextSecondary.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 51.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                thickness = 0.6.dp,
                color = if (isDark) Color(0x1FFFFFFF) else Color(0x14000000)
            )
        }
    }
}

// -------------------------------------------------------------
// SMART NOTIFICATIONS DIALOG
// -------------------------------------------------------------

@Composable
fun SmartNotificationsSettingsDialog(
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onTestNotification: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var notifsEnabled by remember { mutableStateOf(settings.notificationsEnabled) }
    var studyReminders by remember { mutableStateOf(settings.studyRemindersEnabled) }
    var motivation by remember { mutableStateOf(settings.motivationEnabled) }
    var recommendations by remember { mutableStateOf(settings.recommendationsEnabled) }
    var community by remember { mutableStateOf(settings.communityEnabled) }
    var goals by remember { mutableStateOf(settings.goalsEnabled) }
    var important by remember { mutableStateOf(settings.importantEnabled) }

    var freqMode by remember { mutableStateOf(settings.frequencyMode) }
    var maxPerDay by remember { mutableFloatStateOf(settings.maxNotificationsPerDay.toFloat()) }
    var minInterval by remember { mutableFloatStateOf(settings.minIntervalHours.toFloat()) }

    var morning by remember { mutableStateOf(settings.morningEnabled) }
    var afternoon by remember { mutableStateOf(settings.afternoonEnabled) }
    var evening by remember { mutableStateOf(settings.eveningEnabled) }

    var quietHours by remember { mutableStateOf(settings.quietHoursEnabled) }
    var tone by remember { mutableStateOf(settings.messageTone) }

    // Days list: 1=Lun, 2=Mar, 3=Mer, 4=Jeu, 5=Ven, 6=Sam, 7=Dim
    var allowedDaysSet by remember {
        mutableStateOf(
            settings.allowedDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        )
    }

    val daysMap = listOf(
        1 to "Lun",
        2 to "Mar",
        3 to "Mer",
        4 to "Jeu",
        5 to "Ven",
        6 to "Sam",
        7 to "Dim"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = ElectricBlueGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_row_notifications"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // MASTER SWITCH
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (notifsEnabled) ElectricBluePrimary.copy(alpha = 0.12f) else Color.Gray.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, if (notifsEnabled) ElectricBlueGlow.copy(alpha = 0.4f) else Color.Transparent)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Activer les notifications",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "Rappels discrets, non intrusifs et motivants",
                                    fontSize = 11.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                            Switch(
                                checked = notifsEnabled,
                                onCheckedChange = { notifsEnabled = it }
                            )
                        }
                    }
                }

                if (notifsEnabled) {
                    // CATEGORIES
                    item {
                        Text("Catégories autorisées :", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ElectricBlueGlow)
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SettingCheckboxRow("Rappels d'étude (selon vos cours)", studyReminders, Icons.Filled.MenuBook) { studyReminders = it }
                            SettingCheckboxRow("Motivation & Encouragements", motivation, Icons.Filled.TrendingUp) { motivation = it }
                            SettingCheckboxRow("Recommandations personnalisées", recommendations, Icons.Filled.AutoStories) { recommendations = it }
                            SettingCheckboxRow("Rappel d'objectifs hebdomadaires", goals, Icons.Filled.Flag) { goals = it }
                            SettingCheckboxRow("Activités & Communauté", community, Icons.Filled.Groups) { community = it }
                            SettingCheckboxRow("Informations importantes & examens", important, Icons.Filled.Campaign) { important = it }
                        }
                    }

                    // PERIODES DE LA JOURNEE
                    item {
                        Text("Moments de réception :", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ElectricBlueGlow)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = morning,
                                onClick = { morning = !morning },
                                label = { Text("Matin (6h-9h)", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = afternoon,
                                onClick = { afternoon = !afternoon },
                                label = { Text("Midi (13h-16h)", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = evening,
                                onClick = { evening = !evening },
                                label = { Text("Soir (18h-21h30)", fontSize = 11.sp) }
                            )
                        }
                    }

                    // JOURS AUTORISES
                    item {
                        Text("Jours autorisés :", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ElectricBlueGlow)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            daysMap.forEach { (id, label) ->
                                val isSelected = allowedDaysSet.contains(id)
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0x331E293B) else Color(0x22000000)),
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clickable {
                                            allowedDaysSet = if (isSelected) {
                                                if (allowedDaysSet.size > 1) allowedDaysSet - id else allowedDaysSet
                                            } else {
                                                allowedDaysSet + id
                                            }
                                        },
                                    border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else Color.Transparent)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // FREQUENCE
                    item {
                        Text("Fréquence globale :", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ElectricBlueGlow)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("MINIMAL" to "Minimale", "LOW" to "Faible", "NORMAL" to "Normale", "FREQUENT" to "Fréquente").forEach { (mode, label) ->
                                FilterChip(
                                    selected = freqMode == mode,
                                    onClick = { freqMode = mode },
                                    label = { Text(label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    // MODE SILENCIEUX
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color(0x22FFFFFF) else Color(0x11000000)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Mode silencieux de nuit", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("Ne pas déranger entre 22h00 et 06h00", fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                                }
                                Switch(checked = quietHours, onCheckedChange = { quietHours = it })
                            }
                        }
                    }

                    // BOUTON TEST DIRECT
                    item {
                        Button(
                            onClick = { onTestNotification(null) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(AppStrings.t("settings_btn_test_notif"), fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = settings.copy(
                        notificationsEnabled = notifsEnabled,
                        studyRemindersEnabled = studyReminders,
                        motivationEnabled = motivation,
                        recommendationsEnabled = recommendations,
                        communityEnabled = community,
                        goalsEnabled = goals,
                        importantEnabled = important,
                        frequencyMode = freqMode,
                        morningEnabled = morning,
                        afternoonEnabled = afternoon,
                        eveningEnabled = evening,
                        quietHoursEnabled = quietHours,
                        allowedDays = allowedDaysSet.sorted().joinToString(","),
                        messageTone = tone
                    )
                    onSave(updated)
                    onDismiss()
                }
            ) {
                Text(AppStrings.t("action_save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppStrings.t("action_close"))
            }
        }
    )
}

@Composable
fun SettingCheckboxRow(
    title: String,
    checked: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        if (icon != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricBlueGlow,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

// -------------------------------------------------------------
// ACCESSIBILITY DIALOG
// -------------------------------------------------------------

@Composable
fun AccessibilitySettingsDialog(
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTextSize by remember { mutableStateOf(settings.textSize) }
    var highContrast by remember { mutableStateOf(settings.highContrast) }
    var reduceAnimations by remember { mutableStateOf(settings.reduceAnimations) }
    var largeTouchTargets by remember { mutableStateOf(settings.largeTouchTargets) }
    var ttsSpeed by remember { mutableFloatStateOf(settings.ttsVoiceSpeed.coerceIn(0.7f, 1.5f)) }
    val isTtsPlaying = TtsHelper.isSpeaking

    LaunchedEffect(Unit) {
        TtsHelper.init(context)
    }

    Dialog(
        onDismissRequest = {
            TtsHelper.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 500.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            border = BorderStroke(
                if (ThemeState.highContrast) 2.dp else 1.dp,
                if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
            ),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header épuré
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    BibliobfPurple.copy(alpha = if (isDark) 0.24f else 0.10f),
                                    Color(0xFFEC4899).copy(alpha = if (isDark) 0.14f else 0.06f)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(BibliobfPurple.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccessibilityNew,
                                contentDescription = null,
                                tint = BibliobfPurple,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = AppStrings.t("settings_row_accessibility"),
                            fontWeight = FontWeight.Black,
                            fontSize = 16.5.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = {
                        TtsHelper.stop()
                        onDismiss()
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = AppStrings.t("action_close"),
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Grille 2x2 Taille de police
                    Text(
                        text = "Taille de police",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = BibliobfPurple
                    )

                    val sizeOptions = listOf(
                        "SMALL" to "Petite (85%)",
                        "NORMAL" to "Normale (100%)",
                        "LARGE" to "Grande (120%)",
                        "EXTRA_LARGE" to "Très grande (135%)"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sizeOptions.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { (code, label) ->
                                    val selected = selectedTextSize == code
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) BibliobfPurple else (if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC)),
                                        border = BorderStroke(
                                            if (selected) 1.5.dp else 1.dp,
                                            if (selected) BibliobfPurple else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { selectedTextSize = code }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                            }
                                            Text(
                                                text = label,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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

                    // Aperçu en direct
                    val previewFontSize = when (selectedTextSize) {
                        "SMALL" -> 12.sp
                        "LARGE" -> 16.5.sp
                        "EXTRA_LARGE" -> 18.5.sp
                        else -> 14.sp
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BibliobfPurple.copy(alpha = if (isDark) 0.14f else 0.08f),
                        border = BorderStroke(1.dp, BibliobfPurple.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Aperçu : « BiblioBF facilite vos révisions scolaires. »",
                            fontSize = previewFontSize,
                            lineHeight = previewFontSize * 1.35f,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    // Toggles épurés sans descriptions inutiles
                    listOf(
                        Triple(Icons.Filled.Contrast, "Contraste élevé", highContrast to { v: Boolean -> highContrast = v }),
                        Triple(Icons.Filled.Speed, "Réduire les animations", reduceAnimations to { v: Boolean -> reduceAnimations = v }),
                        Triple(Icons.Filled.TouchApp, "Cibles tactiles agrandies", largeTouchTargets to { v: Boolean -> largeTouchTargets = v })
                    ).forEach { (icon, title, binding) ->
                        val (checked, onToggle) = binding
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggle(!checked) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = BibliobfPurple,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                }
                                Switch(
                                    checked = checked,
                                    onCheckedChange = onToggle
                                )
                            }
                        }
                    }

                    // Synthèse vocale TTS
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Vitesse vocale",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BibliobfPurple.copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = "${String.format(java.util.Locale.US, "%.1f", ttsSpeed)}x",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BibliobfPurple,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Slider(
                                value = ttsSpeed,
                                onValueChange = { ttsSpeed = it },
                                valueRange = 0.7f..1.5f,
                                colors = SliderDefaults.colors(
                                    thumbColor = BibliobfPurple,
                                    activeTrackColor = BibliobfPurple
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (isTtsPlaying) {
                                        TtsHelper.stop()
                                    } else {
                                        TtsHelper.speak(
                                            text = "Bienvenue sur BiblioBF. La synthèse vocale est prête pour vos révisions.",
                                            rate = ttsSpeed,
                                            context = context
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = BibliobfPurple),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (isTtsPlaying) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isTtsPlaying) AppStrings.t("settings_btn_stop_tts") else AppStrings.t("settings_btn_test_tts"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        TtsHelper.stop()
                        onDismiss()
                    }) {
                        Text(AppStrings.t("action_cancel"))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            TtsHelper.stop()
                            val updated = settings.copy(
                                textSize = selectedTextSize,
                                highContrast = highContrast,
                                reduceAnimations = reduceAnimations,
                                largeTouchTargets = largeTouchTargets,
                                ttsVoiceSpeed = ttsSpeed
                            )
                            onSave(updated)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BibliobfPurple)
                    ) {
                        Text(AppStrings.t("action_apply"), fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// APPEARANCE DIALOG
// -------------------------------------------------------------

@Composable
fun AppearanceSettingsDialog(
    currentMode: String,
    isDark: Boolean,
    onSelectMode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = BibliobfYellow)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_row_theme"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeOptionItem(
                    title = AppStrings.t("settings_theme_system_opt"),
                    isSelected = currentMode == "SYSTEM",
                    onClick = { onSelectMode("SYSTEM") }
                )
                ThemeOptionItem(
                    title = AppStrings.t("settings_theme_light_opt"),
                    isSelected = currentMode == "LIGHT",
                    onClick = { onSelectMode("LIGHT") }
                )
                ThemeOptionItem(
                    title = AppStrings.t("settings_theme_dark_opt"),
                    isSelected = currentMode == "DARK",
                    onClick = { onSelectMode("DARK") }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppStrings.t("action_close"))
            }
        }
    )
}

@Composable
fun ThemeOptionItem(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) ElectricBluePrimary.copy(alpha = 0.15f) else Color.Transparent,
        border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else Color.Gray.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            if (isSelected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricBlueGlow)
            }
        }
    }
}

// -------------------------------------------------------------
// STUDY GOALS DIALOG
// -------------------------------------------------------------

@Composable
fun StudyGoalsSettingsDialog(
    currentGoal: Int,
    preferredSubjects: String,
    userGrade: String,
    userSeries: String,
    isDark: Boolean,
    onSave: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    var goalPages by remember { mutableFloatStateOf(currentGoal.coerceIn(10, 150).toFloat()) }
    val availableSubjectsList = remember(userGrade, userSeries) {
        EducationTaxonomy.getSubjectsForProfile(userGrade, userSeries)
    }

    var selectedSubjectsSet by remember(preferredSubjects, availableSubjectsList) {
        val normalizedSaved = preferredSubjects.split(",", ";")
            .map { EducationTaxonomy.normalizeSubjectName(it) }
            .filter { it.isNotBlank() }
            .toSet()
        mutableStateOf(normalizedSaved)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            border = BorderStroke(
                if (ThemeState.highContrast) 2.dp else 1.dp,
                if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
            ),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    BibliobfGreen.copy(alpha = if (isDark) 0.24f else 0.12f),
                                    ElectricBluePrimary.copy(alpha = if (isDark) 0.14f else 0.06f)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(BibliobfGreen.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = BibliobfGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = AppStrings.t("settings_row_study_goals"),
                                fontWeight = FontWeight.Black,
                                fontSize = 16.5.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "$userGrade • ${userSeries.ifBlank { "Général" }}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BibliobfGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = AppStrings.t("action_close"),
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Carte Objectif hebdomadaire avec curseur propre + boutons -/+
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0FDF4),
                        border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Objectif hebdomadaire",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BibliobfGreen
                                ) {
                                    Text(
                                        text = "${goalPages.toInt()} pages / sem",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { goalPages = (goalPages - 10f).coerceAtLeast(10f) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Diminuer", modifier = Modifier.size(18.dp))
                                }

                                Slider(
                                    value = goalPages,
                                    onValueChange = { goalPages = it },
                                    valueRange = 10f..150f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = BibliobfGreen,
                                        activeTrackColor = BibliobfGreen,
                                        inactiveTrackColor = BibliobfGreen.copy(alpha = 0.22f)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )

                                FilledTonalIconButton(
                                    onClick = { goalPages = (goalPages + 10f).coerceAtMost(150f) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Augmenter", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // Matières prioritaires adaptées à la classe et l'option de l'élève
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Matières de votre programme",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BibliobfGreen.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "${selectedSubjectsSet.size} choisie(s)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BibliobfGreen,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        availableSubjectsList.chunked(2).forEach { rowSubjects ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowSubjects.forEach { sub ->
                                    val isSelected = selectedSubjectsSet.contains(sub)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) BibliobfGreen else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) BibliobfGreen else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedSubjectsSet = if (isSelected) {
                                                    selectedSubjectsSet - sub
                                                } else {
                                                    selectedSubjectsSet + sub
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                                contentDescription = null,
                                                tint = if (isSelected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = sub,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (rowSubjects.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(AppStrings.t("action_cancel"))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val finalSubjects = selectedSubjectsSet.joinToString(", ")
                            onSave(goalPages.toInt(), finalSubjects)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreen)
                    ) {
                        Text(AppStrings.t("action_save"), fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// STORAGE DIALOG
// -------------------------------------------------------------

@Composable
fun StorageSettingsDialog(
    repository: BibliobfRepository,
    settings: UserSettingsEntity,
    isDark: Boolean,
    onSave: (UserSettingsEntity) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var cacheSizeMb by remember { mutableStateOf("Calcul...") }
    var downloadedDocsSizeMb by remember { mutableStateOf("Calcul...") }
    var wifiOnly by remember { mutableStateOf(settings.wifiOnlyDownload) }
    var dataSavings by remember { mutableStateOf(settings.dataSavingsMode) }

    LaunchedEffect(Unit) {
        val cacheBytes = repository.calculateCacheSizeBytes(context)
        val docsBytes = repository.calculateDownloadedDocsSizeBytes(context)
        cacheSizeMb = String.format(java.util.Locale.US, "%.1f Mo", cacheBytes / (1024f * 1024f))
        downloadedDocsSizeMb = String.format(java.util.Locale.US, "%.1f Mo", docsBytes / (1024f * 1024f))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Storage, contentDescription = null, tint = ElectricBlueGlow)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_storage_title"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ElectricBluePrimary.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = AppStrings.t("settings_storage_offline_docs"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(downloadedDocsSizeMb, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = AppStrings.t("settings_storage_cache_thumbs"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(cacheSizeMb, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                        }
                    }
                }

                SettingCheckboxRow(AppStrings.t("settings_storage_wifi_only"), wifiOnly) {
                    wifiOnly = it
                    onSave(settings.copy(wifiOnlyDownload = it))
                }

                SettingCheckboxRow(AppStrings.t("settings_storage_data_saver"), dataSavings) {
                    dataSavings = it
                    onSave(settings.copy(dataSavingsMode = it))
                }

                Button(
                    onClick = onClearCache,
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed.copy(alpha = 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.t("settings_storage_clear_cache"), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(AppStrings.t("action_close"))
            }
        }
    )
}

// -------------------------------------------------------------
// PRIVACY & PERMISSIONS DIALOG
// -------------------------------------------------------------

@Composable
fun PrivacySettingsDialog(
    context: Context,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ElectricBluePrimary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = ElectricBluePrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = AppStrings.t("settings_privacy_title"),
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Protection des données & Transparence scolaire",
                    fontSize = 11.5.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "BiblioBF applique une politique stricte de confidentialité pour protéger les élèves et enseignants du Burkina Faso conformément aux normes internationales et aux exigences Google Play.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )

                // 1. Données collectées
                PrivacyDetailSection(
                    icon = Icons.Filled.School,
                    title = "1. Données scolaires collectées",
                    description = "• Profil d'étude : Nom, classe actuelle (ex: 3e, Terminale), série, établissement et ville pour adapter automatiquement les devoirs et annales.\n• Compte & Favoris : Adresse e-mail facultative et mot de passe chiffré pour sauvegarder vos révisions.\n• Zéro coordonnée bancaire : Aucun numéro de carte bancaire ni paiement n'est collecté.",
                    iconTint = ElectricBluePrimary,
                    isDark = isDark
                )

                // 2. Engagement de non-revente & Sécurité
                PrivacyDetailSection(
                    icon = Icons.Filled.Lock,
                    title = "2. Confidentialité & Zéro Revente",
                    description = "• Aucune vente de données : Vos informations ne sont jamais vendues, louées ni transmises à des tiers.\n• Zéro publicité ciblée : Aucune régie publicitaire tierce n'a accès à vos habitudes de révision.\n• Chiffrement SSL/TLS : Vos données sont chiffrées lors de toute transmission en ligne.",
                    iconTint = Color(0xFF10B981),
                    isDark = isDark
                )

                // 3. Autorisations requises
                PrivacyDetailSection(
                    icon = Icons.Filled.CameraAlt,
                    title = "3. Autorisations sur votre appareil",
                    description = "• Caméra : Utilisée uniquement avec votre accord pour scanner vos devoirs et numériser le texte (OCR). Aucune photo n'est prise sans votre action.\n• Notifications : Pour vous alerter des nouveaux cours de votre classe et vous encourager dans vos objectifs.\n• Stockage : Pour enregistrer vos PDF et réviser 100% hors-ligne sans connexion internet.",
                    iconTint = Color(0xFFF59E0B),
                    isDark = isDark
                )

                // 4. Suppression de compte
                PrivacyDetailSection(
                    icon = Icons.Filled.DeleteForever,
                    title = "4. Contrôle total & Suppression de compte",
                    description = "Vous conservez le contrôle total. Vous pouvez supprimer définitivement votre compte et effacer l'intégralité de vos données à tout moment depuis les Paramètres (« Supprimer mon compte et mes données ») ou par e-mail.",
                    iconTint = BibliobfRed,
                    isDark = isDark
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Bouton Politique complète en ligne
                Button(
                    onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://bibliobf.netlify.app/privacy")).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Politique de confidentialité : https://bibliobf.netlify.app/privacy", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary)
                ) {
                    Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(AppStrings.t("settings_privacy_online_policy"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Bouton Paramètres Système
                OutlinedButton(
                    onClick = {
                        try {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            Toast.makeText(context, "Impossible d'ouvrir les paramètres système.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(AppStrings.t("settings_btn_open_permissions"), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(AppStrings.t("action_understood"), fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun PrivacyDetailSection(
    icon: ImageVector,
    title: String,
    description: String,
    iconTint: Color,
    isDark: Boolean
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) iconTint.copy(alpha = 0.08f) else iconTint.copy(alpha = 0.05f),
        border = BorderStroke(0.8.dp, iconTint.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }
        }
    }
}

@Composable
fun LanguageSettingsDialog(
    currentLang: String,
    isDark: Boolean,
    onSelectLang: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(currentLang) { mutableStateOf(LanguageState.normalizeSupportedCode(currentLang)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Language, contentDescription = null, tint = BibliobfCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.t("settings_language_dialog_title"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LanguageState.supportedLanguages.forEach { item ->
                    val isChosen = selected == item.code
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selected = item.code },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isChosen) (if (isDark) Color(0xFF1E2E42) else Color(0xFFE0F2FE)) else Color.Transparent,
                        border = if (isChosen) BorderStroke(1.5.dp, BibliobfCyan) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isChosen) AcademicBluePrimary.copy(alpha = 0.2f) else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                    border = BorderStroke(1.dp, if (isChosen) AcademicBluePrimary else (if (isDark) DarkGlassBorder else Color(0xFFCBD5E1)))
                                ) {
                                    Text(
                                        text = item.flagEmoji,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isChosen) AcademicBluePrimary else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = item.nativeName,
                                        fontSize = 14.5.sp,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Text(
                                        text = "${item.name} • ${item.region}",
                                        fontSize = 11.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }
                            RadioButton(
                                selected = isChosen,
                                onClick = { selected = item.code },
                                colors = RadioButtonDefaults.colors(selectedColor = BibliobfCyan)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectLang(selected) },
                colors = ButtonDefaults.buttonColors(containerColor = BibliobfCyan),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(AppStrings.t("action_apply"), fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppStrings.t("action_cancel"), color = if (isDark) DarkTextPrimary else LightTextPrimary)
            }
        },
        shape = RoundedCornerShape(18.dp),
        containerColor = if (isDark) DarkGlassSurface else LightGlassSurface
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretRecoverySettingsDialog(
    currentQuestion: String,
    isDark: Boolean,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultQ = SecretQuestionCatalog.PREDEFINED_QUESTIONS.first()
    var selectedQuestion by remember {
        mutableStateOf(currentQuestion.ifBlank { defaultQ })
    }
    var answer by remember { mutableStateOf("") }
    var isDropdownExpanded by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = if (isDark) DarkGlassSurface else LightGlassSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LockReset, contentDescription = null, tint = SlateBluePrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Question secrète",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Cette question vous permettra de réinitialiser votre mot de passe sans e-mail ni numéro de téléphone.",
                    fontSize = 12.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    lineHeight = 17.sp
                )

                ExposedDropdownMenuBox(
                    expanded = isDropdownExpanded,
                    onExpandedChange = { isDropdownExpanded = !isDropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedQuestion,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Question secrète") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = isDropdownExpanded)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )

                    ExposedDropdownMenu(
                        expanded = isDropdownExpanded,
                        onDismissRequest = { isDropdownExpanded = false }
                    ) {
                        SecretQuestionCatalog.PREDEFINED_QUESTIONS.forEach { q ->
                            DropdownMenuItem(
                                text = { Text(q, fontSize = 13.sp) },
                                onClick = {
                                    selectedQuestion = q
                                    isDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = answer,
                    onValueChange = {
                        answer = it
                        errorText = null
                    },
                    label = { Text("Nouvelle réponse secrète") },
                    placeholder = { Text("Au moins 2 caractères") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_settings_secret_answer")
                )

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText ?: "",
                        color = BibliobfRed,
                        fontSize = 11.5.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (answer.trim().length < 2) {
                        errorText = "Veuillez saisir une réponse d'au moins 2 caractères."
                    } else {
                        onSave(selectedQuestion, answer)
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary),
                modifier = Modifier.testTag("btn_save_secret_recovery")
            ) {
                Text("Enregistrer", fontWeight = FontWeight.Bold, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppStrings.t("action_cancel"))
            }
        }
    )
}
