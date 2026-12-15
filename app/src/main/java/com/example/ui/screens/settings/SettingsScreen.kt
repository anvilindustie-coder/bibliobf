package com.example.ui.screens.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UserSettingsEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.GradePickerDialog
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.StudentAvatar
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.BibliobfCyan
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfPurple
import com.example.ui.theme.BibliobfRed
import com.example.ui.theme.BibliobfYellow
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.MidnightCobalt
import com.example.ui.theme.SkyBlueContainer
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateBluePrimary
import com.example.ui.theme.ThemeState
import com.example.util.SmartNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val systemInDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDark = ThemeState.isDarkMode

    val userId = currentUser?.id ?: "student_mohamed_1"
    val userSettingsFlow = remember(userId) { repository.getUserSettings(userId) }
    val currentSettings by userSettingsFlow.collectAsStateWithLifecycle(initialValue = null)

    var systemNotificationsAllowed by remember {
        mutableStateOf(SmartNotificationManager.areSystemNotificationsEnabled(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemNotificationsAllowed = SmartNotificationManager.areSystemNotificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var settingsState by remember(userId) {
        mutableStateOf(
            UserSettingsEntity(
                userId = userId,
                language = LanguageState.currentLanguage,
                themeMode = ThemeState.themeMode,
                textSize = ThemeState.textSize,
                highContrast = ThemeState.highContrast,
                reduceAnimations = ThemeState.reduceAnimations,
                largeTouchTargets = ThemeState.largeTouchTargets,
                ttsVoiceSpeed = ThemeState.ttsSpeed
            )
        )
    }

    LaunchedEffect(currentSettings, userId) {
        val loaded = currentSettings
        if (loaded != null) {
            val effectiveTheme = if (ThemeState.hasExplicitUserPreference(context)) {
                ThemeState.themeMode
            } else {
                loaded.themeMode
            }
            settingsState = loaded.copy(themeMode = effectiveTheme)
            ThemeState.applyThemeMode(effectiveTheme, systemInDark, context = context, userId = userId, explicit = false)
            ThemeState.persistAccessibility(
                context = context,
                textSize = loaded.textSize,
                highContrast = loaded.highContrast,
                reduceAnimations = loaded.reduceAnimations,
                largeTouchTargets = loaded.largeTouchTargets,
                ttsSpeed = loaded.ttsVoiceSpeed
            )
            ThemeState.ttsEnabled = true
            if (loaded.language != LanguageState.currentLanguage) {
                LanguageState.setLanguage(loaded.language, context, explicit = true, userId = userId)
            }
        } else {
            val activeLang = LanguageState.getPersistedLanguageForUser(context, userId)
            val activeTheme = ThemeState.getPersistedThemeModeForUser(context, userId)
            settingsState = settingsState.copy(userId = userId, language = activeLang, themeMode = activeTheme)
        }
    }

    fun saveSettings(newSettings: UserSettingsEntity) {
        val normalized = newSettings.copy(userId = userId)
        settingsState = normalized
        LanguageState.setLanguage(normalized.language, context, explicit = true, userId = userId)
        ThemeState.applyThemeMode(
            mode = normalized.themeMode,
            systemInDark = systemInDark,
            context = context,
            userId = userId,
            explicit = true
        )
        ThemeState.persistAccessibility(
            context = context,
            textSize = normalized.textSize,
            highContrast = normalized.highContrast,
            reduceAnimations = normalized.reduceAnimations,
            largeTouchTargets = normalized.largeTouchTargets,
            ttsSpeed = normalized.ttsVoiceSpeed
        )
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            repository.saveUserSettings(normalized)
        }
    }

    // Dialog states
    var showAccountSettingsDialog by remember { mutableStateOf(false) }
    var accountDialogInitialTab by remember { mutableIntStateOf(0) }
    var showGradePickerDialog by remember { mutableStateOf(false) }
    var showSmartNotificationsDialog by remember { mutableStateOf(false) }
    var showAccessibilityDialog by remember { mutableStateOf(false) }
    var showAppearanceDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showStudyGoalsDialog by remember { mutableStateOf(false) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showConfirmLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                authRepository.updateProfilePhoto(uri.toString())
                snackbarHostState.showSnackbar("Photo mise à jour")
            }
        }
    }

    val themeLabel = when (settingsState.themeMode) {
        "LIGHT" -> AppStrings.t("settings_theme_light_opt")
        "DARK" -> AppStrings.t("settings_theme_dark_opt")
        else -> AppStrings.t("settings_theme_system_opt")
    }
    val textSizeLabel = when (settingsState.textSize) {
        "SMALL" -> AppStrings.t("settings_text_size_small")
        "LARGE" -> AppStrings.t("settings_text_size_large")
        "EXTRA_LARGE" -> AppStrings.t("settings_text_size_xlarge")
        else -> AppStrings.t("settings_text_size_normal")
    }
    val notifStatusLabel = when {
        !systemNotificationsAllowed -> "Bloquées"
        settingsState.notificationsEnabled -> "Actives"
        else -> "Désactivées"
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x331E293B) else Color(0xCCFFFFFF))
                                .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                                .testTag("btn_settings_back")
                                .semantics { contentDescription = AppStrings.t("action_back") }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = AppStrings.t("action_back"),
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = AppStrings.t("nav_settings"),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 16.dp)
                        .testTag("screen_settings"),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 1. HERO COMPTE ÉLÈVE
                    item {
                        LiquidGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .clickable {
                                    accountDialogInitialTab = 0
                                    showAccountSettingsDialog = true
                                },
                            cornerRadius = 24.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StudentAvatar(
                                    photoUri = currentUser?.profilePhotoUri,
                                    fullName = currentUser?.fullName,
                                    size = 64.dp,
                                    borderWidth = 2.dp,
                                    showEditBadge = true,
                                    onEditClick = { imagePickerLauncher.launch("image/*") },
                                    onClick = { imagePickerLauncher.launch("image/*") }
                                )

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = currentUser?.fullName?.ifBlank { AppStrings.t("profile_student_default") }
                                            ?: AppStrings.t("profile_student_default"),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val schoolLine = listOfNotNull(
                                        currentUser?.schoolName?.takeIf { it.isNotBlank() },
                                        currentUser?.city?.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ").ifBlank { AppStrings.t("profile_school_placeholder") }
                                    Text(
                                        text = schoolLine,
                                        fontSize = 12.5.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = ElectricBluePrimary.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(0.8.dp, ElectricBlueGlow.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = currentUser?.gradeLevel?.ifBlank { "3e" } ?: "3e",
                                                color = ElectricBlueGlow,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        if (currentUser?.role == "ADMIN") {
                                            Surface(
                                                color = BibliobfPurple.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = AppStrings.t("profile_admin"),
                                                    color = BibliobfPurple,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    ElectricBluePrimary.copy(alpha = 0.18f),
                                                    BibliobfCyan.copy(alpha = 0.14f)
                                                )
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ManageAccounts,
                                        contentDescription = AppStrings.t("settings_row_personal_info"),
                                        tint = ElectricBlueGlow,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 2. SECTION COMPTE (Paramètres du compte inclut Profil + Mot de passe + Question secrète)
                    item {
                        SettingsSectionHeader(title = AppStrings.t("settings_sec_account"), isDark = isDark)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsGroupCard {
                            SettingsRowItem(
                                icon = Icons.Filled.School,
                                iconTint = SkyBlueLight,
                                iconBg = SkyBlueContainer,
                                title = AppStrings.t("settings_row_change_grade"),
                                badgeText = currentUser?.gradeLevel?.ifBlank { "3e" } ?: "3e",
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
                                    accountDialogInitialTab = 0
                                    showAccountSettingsDialog = true
                                }
                            )
                            SettingsRowItem(
                                icon = Icons.Filled.MenuBook,
                                iconTint = BibliobfGreen,
                                iconBg = BibliobfGreen.copy(alpha = 0.15f),
                                title = AppStrings.t("settings_row_study_goals"),
                                badgeText = "${currentUser?.readingGoalPagesPerWeek ?: 30} p./sem",
                                isDark = isDark,
                                testTag = "btn_settings_study_goals",
                                showDivider = false,
                                onClick = { showStudyGoalsDialog = true }
                            )
                        }
                    }

                    // 3. SECTION PRÉFÉRENCES
                    item {
                        SettingsSectionHeader(title = AppStrings.t("settings_sec_preferences"), isDark = isDark)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsGroupCard {
                            SettingsRowItem(
                                icon = if (settingsState.notificationsEnabled && systemNotificationsAllowed) {
                                    Icons.Filled.NotificationsActive
                                } else {
                                    Icons.Filled.NotificationsOff
                                },
                                iconTint = if (!systemNotificationsAllowed) BibliobfRed else if (settingsState.notificationsEnabled) BibliobfYellow else Color.Gray,
                                iconBg = (if (!systemNotificationsAllowed) BibliobfRed else if (settingsState.notificationsEnabled) BibliobfYellow else Color.Gray).copy(alpha = 0.15f),
                                title = AppStrings.t("settings_row_notifications"),
                                badgeText = notifStatusLabel,
                                badgeColor = if (!systemNotificationsAllowed) BibliobfRed else null,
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
                                badgeText = themeLabel,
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
                                badgeText = LanguageState.getLanguageItem().flagEmoji,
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
                                badgeText = textSizeLabel,
                                isDark = isDark,
                                testTag = "btn_settings_accessibility",
                                showDivider = false,
                                onClick = { showAccessibilityDialog = true }
                            )
                        }
                    }

                    // 4. SECTION DONNÉES & APPLICATION
                    item {
                        SettingsSectionHeader(title = AppStrings.t("settings_sec_data"), isDark = isDark)
                        Spacer(modifier = Modifier.height(6.dp))
                        SettingsGroupCard {
                            SettingsRowItem(
                                icon = Icons.Filled.Storage,
                                iconTint = ElectricBlueGlow,
                                iconBg = ElectricBluePrimary.copy(alpha = 0.15f),
                                title = AppStrings.t("settings_row_storage"),
                                badgeText = if (settingsState.wifiOnlyDownload) "Wi-Fi" else null,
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
                                showDivider = true,
                                onClick = { showPrivacyDialog = true }
                            )
                            if (currentUser?.role == "ADMIN") {
                                SettingsRowItem(
                                    icon = Icons.Filled.AdminPanelSettings,
                                    iconTint = BibliobfPurple,
                                    iconBg = BibliobfPurple.copy(alpha = 0.18f),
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

                    // 5. ACTIONS SESSION
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = null,
                                    tint = BibliobfRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = AppStrings.t("settings_btn_logout"),
                                    color = BibliobfRed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }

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
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------
    // DIALOGUES INTERNES
    // -------------------------------------------------------------

    if (showGradePickerDialog) {
        GradePickerDialog(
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

    if (showAccountSettingsDialog) {
        AccountAndSecurityDialog(
            user = currentUser,
            isDark = isDark,
            initialTab = accountDialogInitialTab,
            onSaveProfile = { fullName, grade, school, city, series, subjects ->
                showAccountSettingsDialog = false
                coroutineScope.launch {
                    authRepository.updateProfile(
                        fullName = fullName,
                        gradeLevel = grade,
                        schoolName = school,
                        city = city,
                        seriesOrOption = series,
                        preferredSubjects = subjects
                    )
                    snackbarHostState.showSnackbar(AppStrings.t("profile_updated_toast"))
                }
            },
            onChangePassword = { currentPass, newPass ->
                authRepository.changePassword(currentPass, newPass)
            },
            onSaveSecretRecovery = { question, answer ->
                authRepository.updateSecretRecovery(question, answer)
            },
            onDismiss = { showAccountSettingsDialog = false }
        )
    }

    if (showSmartNotificationsDialog) {
        SmartNotificationsSettingsDialog(
            settings = settingsState,
            isDark = isDark,
            onSave = { updated ->
                saveSettings(updated)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Notifications enregistrées")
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
                        snackbarHostState.showSnackbar("Notification envoyée : ${result.title}")
                    } else {
                        snackbarHostState.showSnackbar(result.reason)
                    }
                }
            },
            onDismiss = { showSmartNotificationsDialog = false }
        )
    }

    if (showAccessibilityDialog) {
        AccessibilitySettingsDialog(
            settings = settingsState,
            isDark = isDark,
            onSave = { updated ->
                saveSettings(updated)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Accessibilité mise à jour")
                }
            },
            onDismiss = { showAccessibilityDialog = false }
        )
    }

    if (showAppearanceDialog) {
        AppearanceSettingsDialog(
            currentMode = settingsState.themeMode,
            isDark = isDark,
            onSelectMode = { mode ->
                saveSettings(settingsState.copy(themeMode = mode))
                showAppearanceDialog = false
            },
            onDismiss = { showAppearanceDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguageSettingsDialog(
            currentLang = LanguageState.currentLanguage,
            isDark = isDark,
            onSelectLang = { lang ->
                saveSettings(settingsState.copy(language = lang))
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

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
                    snackbarHostState.showSnackbar("Objectif mis à jour")
                }
            },
            onDismiss = { showStudyGoalsDialog = false }
        )
    }

    if (showStorageDialog) {
        StorageSettingsDialog(
            repository = repository,
            settings = settingsState,
            isDark = isDark,
            onSave = { updated -> saveSettings(updated) },
            onClearCache = {
                val success = repository.clearCache(context)
                snackbarHostState.showSnackbar(
                    if (success) AppStrings.t("msg_cache_cleared")
                    else "Échec du nettoyage"
                )
            },
            onDismiss = { showStorageDialog = false }
        )
    }

    if (showPrivacyDialog) {
        PrivacySettingsDialog(
            context = context,
            isDark = isDark,
            onDismiss = { showPrivacyDialog = false }
        )
    }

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
                                text = "Suppression en cours...",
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
                                        "Compte supprimé.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    onSignOut()
                                } else {
                                    snackbarHostState.showSnackbar(
                                        "Erreur : ${result.exceptionOrNull()?.message}"
                                    )
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BibliobfRed),
                    enabled = !isDeletingAccount
                ) {
                    Text("Supprimer", color = Color.White, fontWeight = FontWeight.Bold)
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

@Composable
fun SettingsSectionHeader(title: String, isDark: Boolean) {
    Text(
        text = title.uppercase(),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        color = if (isDark) ElectricBlueGlow.copy(alpha = 0.9f) else SlateBluePrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
    badgeText: String? = null,
    badgeColor: Color? = null,
    isDark: Boolean,
    testTag: String,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (ThemeState.largeTouchTargets) 56.dp else 50.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onClick() }
                .padding(vertical = 8.dp, horizontal = 2.dp)
                .testTag(testTag)
                .semantics { contentDescription = title },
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

            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )

            if (!badgeText.isNullOrBlank()) {
                val pillAccent = badgeColor ?: (if (isDark) DarkTextSecondary else LightTextSecondary)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (badgeColor != null) badgeColor.copy(alpha = 0.14f)
                    else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = pillAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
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
