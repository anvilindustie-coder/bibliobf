package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.EducationTaxonomy
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.data.model.SecretQuestionCatalog
import com.example.data.model.UserEntity
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.BibliobfCyan
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfRed
import com.example.ui.theme.BibliobfYellow
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.ElectricBluePrimary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.ThemeState
import kotlinx.coroutines.launch

/**
 * Fenêtre unifiée "Paramètres du compte" regroupant :
 * - Onglet Profil (nom, ville, établissement, série, matières)
 * - Onglet Sécurité (modification du mot de passe + question secrète de récupération)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountAndSecurityDialog(
    user: UserEntity?,
    isDark: Boolean,
    initialTab: Int = 0,
    onSaveProfile: (fullName: String, grade: String, school: String, city: String, series: String, subjects: String) -> Unit,
    onChangePassword: suspend (currentPassword: String, newPassword: String) -> Result<Unit>,
    onSaveSecretRecovery: suspend (question: String, answer: String) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Profil fields
    var editFullName by remember(user?.id) { mutableStateOf(user?.fullName.orEmpty()) }
    var editCity by remember(user?.id) { mutableStateOf(user?.city?.ifBlank { "Ouagadougou" } ?: "Ouagadougou") }
    var editSchoolName by remember(user?.id) { mutableStateOf(user?.schoolName.orEmpty()) }
    var editSeries by remember(user?.id) { mutableStateOf(user?.seriesOrOption?.ifBlank { "Enseignement Général" } ?: "Enseignement Général") }
    val activeGrade = user?.gradeLevel?.ifBlank { "3e" } ?: "3e"

    LaunchedEffect(Unit) {
        RemoteSchoolsManager.prefetchAndListen(context)
    }
    val customSchools by RemoteSchoolsManager.customSchoolsFlow.collectAsStateWithLifecycle()
    val hiddenBuiltInSchools by RemoteSchoolsManager.hiddenBuiltInFlow.collectAsStateWithLifecycle()
    val cities = remember(customSchools) { SchoolDirectory.getAllCities(customSchools) }
    val seriesOptions = remember(activeGrade) {
        (EducationTaxonomy.getSeriesOptionsForGrade(activeGrade) + EducationTaxonomy.ALL_SERIES_OPTIONS).distinct()
    }
    val availableSubjects = remember(activeGrade, editSeries) {
        EducationTaxonomy.getSubjectsForProfile(activeGrade, editSeries)
    }
    var selectedSubjectsSet by remember(user?.preferredSubjects, availableSubjects) {
        val saved = (user?.preferredSubjects.orEmpty())
            .split(",", ";")
            .map { EducationTaxonomy.normalizeSubjectName(it) }
            .filter { it.isNotBlank() }
            .toSet()
        mutableStateOf(saved)
    }

    var isCityExpanded by remember { mutableStateOf(false) }
    var isSchoolExpanded by remember { mutableStateOf(false) }
    var isSeriesExpanded by remember { mutableStateOf(false) }
    val filteredSchools = remember(editSchoolName, editCity, customSchools, hiddenBuiltInSchools) {
        SchoolDirectory.searchSchools(
            query = editSchoolName,
            city = editCity,
            strictCity = true,
            customMap = customSchools,
            hiddenMap = hiddenBuiltInSchools
        )
    }

    // Password change state
    val hasExistingPassword = !user?.password.isNullOrBlank()
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showCurrentPass by remember { mutableStateOf(false) }
    var showNewPass by remember { mutableStateOf(false) }
    var showConfirmPass by remember { mutableStateOf(false) }
    var isSavingPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordSuccess by remember { mutableStateOf<String?>(null) }

    // Secret question state
    val defaultQ = SecretQuestionCatalog.PREDEFINED_QUESTIONS.first()
    var selectedQuestion by remember(user?.secretQuestion) {
        mutableStateOf(user?.secretQuestion?.ifBlank { defaultQ } ?: defaultQ)
    }
    var secretAnswer by remember { mutableStateOf("") }
    var isQuestionExpanded by remember { mutableStateOf(false) }
    var isSavingSecret by remember { mutableStateOf(false) }
    var secretError by remember { mutableStateOf<String?>(null) }
    var secretSuccess by remember { mutableStateOf<String?>(null) }
    val isSecretConfigured = !user?.secretQuestion.isNullOrBlank() && !user?.secretAnswerHash.isNullOrBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .widthIn(max = 540.dp)
                .heightIn(max = 660.dp),
            shape = RoundedCornerShape(26.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            border = BorderStroke(
                if (ThemeState.highContrast) 2.dp else 1.dp,
                if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
            ),
            shadowElevation = 16.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    ElectricBluePrimary.copy(alpha = if (isDark) 0.24f else 0.11f),
                                    BibliobfCyan.copy(alpha = if (isDark) 0.14f else 0.06f)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ElectricBluePrimary.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ManageAccounts,
                                    contentDescription = null,
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppStrings.t("settings_row_personal_info"),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 17.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${user?.fullName?.ifBlank { AppStrings.t("profile_student_default") } ?: ""} • $activeGrade",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = ElectricBlueGlow,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = AppStrings.t("action_close"),
                                tint = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }

                    // Segmented Tabs: Profil | Sécurité
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0).copy(alpha = 0.65f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AccountTabPill(
                            label = AppStrings.t("settings_tab_profile"),
                            icon = Icons.Filled.Person,
                            selected = activeTab == 0,
                            isDark = isDark,
                            testTag = "tab_account_profile",
                            modifier = Modifier.weight(1f),
                            onClick = { activeTab = 0 }
                        )
                        AccountTabPill(
                            label = AppStrings.t("settings_tab_security"),
                            icon = Icons.Filled.Shield,
                            selected = activeTab == 1,
                            isDark = isDark,
                            testTag = "tab_account_security",
                            modifier = Modifier.weight(1f),
                            onClick = { activeTab = 1 }
                        )
                    }
                }

                // Body
                AnimatedContent(
                    targetState = activeTab,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    transitionSpec = {
                        fadeIn(tween(180)).togetherWith(fadeOut(tween(140)))
                    },
                    label = "account_tab_transition"
                ) { tab ->
                    if (tab == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth()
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

                            ExposedDropdownMenuBox(
                                expanded = isSchoolExpanded && filteredSchools.isNotEmpty(),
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
                                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth()
                                )
                                ExposedDropdownMenu(
                                    expanded = isSchoolExpanded && filteredSchools.isNotEmpty(),
                                    onDismissRequest = { isSchoolExpanded = false }
                                ) {
                                    filteredSchools.take(8).forEach { school ->
                                        DropdownMenuItem(
                                            text = { Text(school, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                editSchoolName = school
                                                isSchoolExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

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
                                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                                )
                                ExposedDropdownMenu(
                                    expanded = isSeriesExpanded,
                                    onDismissRequest = { isSeriesExpanded = false }
                                ) {
                                    seriesOptions.forEach { s ->
                                        DropdownMenuItem(
                                            text = { Text(s, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                editSeries = s
                                                isSeriesExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = AppStrings.t("field_subjects"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                        maxLines = 1
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ElectricBluePrimary.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "${selectedSubjectsSet.size}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ElectricBlueGlow,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                availableSubjects.chunked(2).forEach { rowSubjects ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowSubjects.forEach { sub ->
                                            val selected = selectedSubjectsSet.contains(sub)
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (selected) ElectricBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (selected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        selectedSubjectsSet = if (selected) selectedSubjectsSet - sub else selectedSubjectsSet + sub
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                                        contentDescription = null,
                                                        tint = if (selected) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(5.dp))
                                                    Text(
                                                        text = sub,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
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
                    } else {
                        // SÉCURITÉ TAB : Mot de passe + Question secrète
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 1. CHANGER DE MOT DE PASSE
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(ElectricBluePrimary.copy(alpha = 0.16f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Lock,
                                                contentDescription = null,
                                                tint = ElectricBlueGlow,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Text(
                                            text = AppStrings.t("settings_password_title"),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                            maxLines = 1
                                        )
                                    }

                                    if (hasExistingPassword) {
                                        PasswordOutlinedField(
                                            value = currentPassword,
                                            onValueChange = {
                                                currentPassword = it
                                                passwordError = null
                                                passwordSuccess = null
                                            },
                                            label = AppStrings.t("settings_password_current"),
                                            visible = showCurrentPass,
                                            onToggleVisible = { showCurrentPass = !showCurrentPass },
                                            testTag = "input_settings_current_password"
                                        )
                                    }

                                    PasswordOutlinedField(
                                        value = newPassword,
                                        onValueChange = {
                                            newPassword = it
                                            passwordError = null
                                            passwordSuccess = null
                                        },
                                        label = AppStrings.t("settings_password_new"),
                                        visible = showNewPass,
                                        onToggleVisible = { showNewPass = !showNewPass },
                                        testTag = "input_settings_new_password"
                                    )

                                    PasswordOutlinedField(
                                        value = confirmPassword,
                                        onValueChange = {
                                            confirmPassword = it
                                            passwordError = null
                                            passwordSuccess = null
                                        },
                                        label = AppStrings.t("settings_password_confirm"),
                                        visible = showConfirmPass,
                                        onToggleVisible = { showConfirmPass = !showConfirmPass },
                                        testTag = "input_settings_confirm_password"
                                    )

                                    if (!passwordError.isNullOrBlank()) {
                                        SecurityFeedbackBanner(
                                            message = passwordError.orEmpty(),
                                            isSuccess = false
                                        )
                                    } else if (!passwordSuccess.isNullOrBlank()) {
                                        SecurityFeedbackBanner(
                                            message = passwordSuccess.orEmpty(),
                                            isSuccess = true
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            val cleanNew = newPassword.trim()
                                            val cleanConfirm = confirmPassword.trim()
                                            if (hasExistingPassword && currentPassword.isBlank()) {
                                                passwordError = "Veuillez saisir votre mot de passe actuel."
                                                return@Button
                                            }
                                            if (cleanNew.length < 4) {
                                                passwordError = "Au moins 4 caractères requis."
                                                return@Button
                                            }
                                            if (cleanNew != cleanConfirm) {
                                                passwordError = "Les mots de passe ne correspondent pas."
                                                return@Button
                                            }
                                            isSavingPassword = true
                                            passwordError = null
                                            passwordSuccess = null
                                            scope.launch {
                                                val res = onChangePassword(currentPassword, cleanNew)
                                                isSavingPassword = false
                                                res.fold(
                                                    onSuccess = {
                                                        currentPassword = ""
                                                        newPassword = ""
                                                        confirmPassword = ""
                                                        passwordSuccess = "Mot de passe mis à jour !"
                                                    },
                                                    onFailure = { err ->
                                                        passwordError = err.message ?: "Erreur lors de la mise à jour."
                                                    }
                                                )
                                            }
                                        },
                                        enabled = !isSavingPassword,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_save_password")
                                    ) {
                                        if (isSavingPassword) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                        } else {
                                            Text(
                                                text = AppStrings.t("settings_password_save"),
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            // 2. QUESTION SECRÈTE DE RÉCUPÉRATION
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(BibliobfGreen.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.LockReset,
                                                    contentDescription = null,
                                                    tint = BibliobfGreen,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Text(
                                                text = AppStrings.t("settings_secret_question_title"),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = (if (isSecretConfigured) BibliobfGreen else BibliobfYellow).copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = if (isSecretConfigured) "Configurée" else "À définir",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSecretConfigured) BibliobfGreen else BibliobfYellow,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    ExposedDropdownMenuBox(
                                        expanded = isQuestionExpanded,
                                        onExpandedChange = { isQuestionExpanded = !isQuestionExpanded }
                                    ) {
                                        OutlinedTextField(
                                            value = selectedQuestion,
                                            onValueChange = {},
                                            readOnly = true,
                                            label = { Text(AppStrings.t("settings_secret_question_title")) },
                                            trailingIcon = {
                                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = isQuestionExpanded)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                                .fillMaxWidth()
                                        )
                                        ExposedDropdownMenu(
                                            expanded = isQuestionExpanded,
                                            onDismissRequest = { isQuestionExpanded = false }
                                        ) {
                                            SecretQuestionCatalog.PREDEFINED_QUESTIONS.forEach { q ->
                                                DropdownMenuItem(
                                                    text = { Text(q, fontSize = 13.sp) },
                                                    onClick = {
                                                        selectedQuestion = q
                                                        isQuestionExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = secretAnswer,
                                        onValueChange = {
                                            secretAnswer = it
                                            secretError = null
                                            secretSuccess = null
                                        },
                                        label = { Text(if (isSecretConfigured) "Nouvelle réponse" else "Votre réponse") },
                                        placeholder = { Text("Au moins 2 caractères") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("input_settings_secret_answer")
                                    )

                                    if (!secretError.isNullOrBlank()) {
                                        SecurityFeedbackBanner(
                                            message = secretError.orEmpty(),
                                            isSuccess = false
                                        )
                                    } else if (!secretSuccess.isNullOrBlank()) {
                                        SecurityFeedbackBanner(
                                            message = secretSuccess.orEmpty(),
                                            isSuccess = true
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            if (secretAnswer.trim().length < 2) {
                                                secretError = "Saisissez au moins 2 caractères."
                                                return@Button
                                            }
                                            isSavingSecret = true
                                            secretError = null
                                            secretSuccess = null
                                            scope.launch {
                                                val res = onSaveSecretRecovery(selectedQuestion, secretAnswer)
                                                isSavingSecret = false
                                                res.fold(
                                                    onSuccess = {
                                                        secretAnswer = ""
                                                        secretSuccess = "Question secrète enregistrée !"
                                                    },
                                                    onFailure = { err ->
                                                        secretError = err.message ?: "Erreur d'enregistrement."
                                                    }
                                                )
                                            }
                                        },
                                        enabled = !isSavingSecret,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = BibliobfGreen),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("btn_save_secret_recovery")
                                    ) {
                                        if (isSavingSecret) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                        } else {
                                            Text(
                                                text = AppStrings.t("action_save"),
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer
                HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (activeTab == 0) AppStrings.t("action_cancel") else AppStrings.t("action_close"),
                            maxLines = 1
                        )
                    }
                    if (activeTab == 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onSaveProfile(
                                    editFullName.trim(),
                                    activeGrade,
                                    editSchoolName.trim(),
                                    editCity.trim(),
                                    editSeries.trim(),
                                    selectedSubjectsSet.joinToString(", ")
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(AppStrings.t("action_save"), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    isDark: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            if (isDark) ElectricBluePrimary else Color.White
        } else {
            Color.Transparent
        },
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    if (isDark) Color.White else ElectricBluePrimary
                } else {
                    if (isDark) DarkTextSecondary else LightTextSecondary
                },
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) {
                    if (isDark) Color.White else LightTextPrimary
                } else {
                    if (isDark) DarkTextSecondary else LightTextSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PasswordOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Next
        ),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun SecurityFeedbackBanner(
    message: String,
    isSuccess: Boolean
) {
    val accent = if (isSuccess) BibliobfGreen else BibliobfRed
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isSuccess) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = message,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
