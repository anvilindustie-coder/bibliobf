package com.example.ui.screens.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.AuthRepository
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import com.example.util.GradeMatcher
import com.example.util.ProfilePhotoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSetupScreen(
    authRepository: AuthRepository,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val isDark = ThemeState.isDarkMode

    var selectedGrade by remember { mutableStateOf(currentUser?.gradeLevel ?: "3e") }
    var city by remember { mutableStateOf(currentUser?.city?.takeIf { it.isNotBlank() } ?: "Ouagadougou") }
    var selectedSeries by remember { mutableStateOf(currentUser?.seriesOrOption?.takeIf { it.isNotBlank() } ?: "Enseignement Général") }
    
    val isTechnicalProfile = GradeMatcher.isTechnicalStudent(selectedGrade, selectedSeries)

    // Multi-selection for preferred subjects / interests adapts to technical vs general
    val availableSubjects = remember(isTechnicalProfile) {
        if (isTechnicalProfile) {
            listOf(
                "Électrotechnique & Schémas", "Électronique & Systèmes", "Construction & Génie Mécanique",
                "Génie Civil & Bâtiment", "Dessin Technique & DAO", "Comptabilité & Finance",
                "Secrétariat & Communication", "Économie d'Entreprise & Droit", "Mathématiques", "Physique-Chimie", "Français", "Anglais"
            )
        } else {
            listOf(
                "Mathématiques", "SVT", "Physique-Chimie", "Français", "Histoire-Géographie", "Philosophie", "Anglais", "Allemand", "Économie", "Informatique"
            )
        }
    }
    var selectedSubjects by remember(isTechnicalProfile) {
        mutableStateOf(
            currentUser?.preferredSubjects?.takeIf { it.isNotBlank() }
                ?.split(",", ";")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet()
                ?: if (isTechnicalProfile) setOf("Électrotechnique & Schémas", "Mathématiques", "Dessin Technique & DAO") else setOf("Mathématiques", "SVT", "Physique-Chimie")
        )
    }

    var selectedPhotoUri by remember { mutableStateOf<String?>(currentUser?.profilePhotoUri) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Image Picker Launcher
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val userId = currentUser?.id ?: "current_user"
                val compressedFile = withContext(Dispatchers.IO) {
                    ProfilePhotoManager.saveAndCompressProfilePhoto(context, userId, uri)
                }
                if (compressedFile != null) {
                    selectedPhotoUri = compressedFile.absolutePath
                    currentUser?.let { u ->
                        withContext(Dispatchers.IO) {
                            authRepository.updateProfilePhoto(compressedFile.absolutePath)
                        }
                    }
                } else {
                    selectedPhotoUri = uri.toString()
                }
            }
        }
    }

    val gradeLevels = EducationTaxonomy.GRADE_LEVELS
    val seriesList = listOf(
        "Enseignement Général",
        "Série A (Littéraire)",
        "Série D (Scientifique)",
        "Série C (Maths & Sciences)",
        "Série F1 (Génie Mécanique / Construction)",
        "Série F2 (Électronique)",
        "Série F3 (Électrotechnique / Énergie)",
        "Série F4 (Génie Civil / Bâtiment)",
        "Série G1 (Secrétariat & Bureautique)",
        "Série G2 (Comptabilité & Gestion)",
        "BEP Technique / Industriel",
        "CAP Professionnel"
    )

    fun handleSkip() {
        isLoading = true
        coroutineScope.launch {
            authRepository.skipProfileSetup()
            isLoading = false
            onComplete()
        }
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = "Profil Scolaire",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Personnalisation de votre espace",
                            fontSize = 11.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Bouton compact "Passer"
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0x331E293B) else Color(0xFFE0F2FE),
                        border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { handleSkip() }
                            .testTag("btn_skip_onboarding")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Passer",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("screen_profile_setup"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header Welcome Card
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(LiquidBlueGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.School,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bienvenue sur BiblioBF !",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "Personnalisez vos cours et épreuves. Modifiable à tout moment.",
                                fontSize = 11.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                // -------------------------------------------------------------
                // 1. PHOTO DE PROFIL (OPTIONNEL)
                // -------------------------------------------------------------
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
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                text = "1. Photo de profil",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "Personnalise votre espace d'étude",
                                fontSize = 11.sp,
                                color = if (isDark) DarkTextTertiary else LightTextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ElectricBluePrimary.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "Optionnel",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlueGlow,
                                softWrap = false,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!selectedPhotoUri.isNullOrBlank()) {
                            com.example.ui.components.StudentAvatar(
                                photoUri = selectedPhotoUri,
                                fullName = currentUser?.fullName,
                                size = 64.dp,
                                borderWidth = 2.dp,
                                showEditBadge = true,
                                onEditClick = { imagePickerLauncher.launch("image/*") },
                                onClick = { imagePickerLauncher.launch("image/*") }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Color(0x331E293B) else Color(0x33CBD5E1))
                                    .border(2.dp, ElectricBlueGlow, CircleShape)
                                    .clickable { imagePickerLauncher.launch("image/*") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddAPhoto,
                                    contentDescription = "Ajouter une photo",
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { imagePickerLauncher.launch("image/*") },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (selectedPhotoUri != null) "Changer la photo" else "Choisir une photo",
                                    fontSize = 12.sp,
                                    color = ElectricBlueGlow,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (selectedPhotoUri != null) {
                                TextButton(
                                    onClick = { selectedPhotoUri = null },
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Text("Supprimer la photo", fontSize = 11.sp, color = BibliobfRed)
                                }
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // 2. VILLE / LOCALITÉ
                // -------------------------------------------------------------
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Text(
                        text = "2. Ville ou Localité",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        placeholder = { Text("Ex: Kaya, Ouagadougou...") },
                        leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null, tint = ElectricBlueGlow) },
                        modifier = Modifier.fillMaxWidth().testTag("input_setup_city"),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlueGlow,
                            unfocusedBorderColor = if (isDark) DarkGlassBorder else LightGlassBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        items(listOf("Kaya", "Ouagadougou", "Bobo-Dioulasso", "Koudougou", "Ouahigouya", "Banfora", "Fada N'Gourma", "Dédougou", "Tenkodogo", "Autre")) { c ->
                            val isSelected = city == c
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) ElectricBluePrimary.copy(alpha = 0.3f) else (if (isDark) Color(0x221E293B) else Color(0x33E2E8F0)),
                                border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder)),
                                modifier = Modifier.clickable {
                                    city = c
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            ) {
                                Text(
                                    text = c,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) ElectricBlueGlow else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // 3. SÉRIE OU OPTION D'ENSEIGNEMENT
                // -------------------------------------------------------------
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Text(
                        text = "3. Série ou Option",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    Text("Choisissez votre orientation :", fontSize = 11.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        items(seriesList) { s ->
                            val isSelected = selectedSeries == s
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) BibliobfPurple.copy(alpha = 0.3f) else (if (isDark) Color(0x221E293B) else Color(0x44F1F5F9)),
                                border = BorderStroke(1.dp, if (isSelected) BibliobfPurple else (if (isDark) DarkGlassBorder else LightGlassBorder)),
                                modifier = Modifier.clickable {
                                    selectedSeries = s
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            ) {
                                Text(
                                    text = s,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) BibliobfPurple else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // -------------------------------------------------------------
                // 4. CENTRES D'INTÉRÊT / MATIÈRES PRÉFÉRÉES
                // -------------------------------------------------------------
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "4. Matières d'intérêt",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ElectricBluePrimary.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "${selectedSubjects.size} choisie(s)",
                                fontSize = 10.5.sp,
                                color = ElectricBlueGlow,
                                fontWeight = FontWeight.Bold,
                                softWrap = false,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = "Affichées en priorité sur votre accueil.",
                        fontSize = 11.sp,
                        color = if (isDark) DarkTextTertiary else LightTextTertiary
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        items(availableSubjects) { sub ->
                            val isSelected = selectedSubjects.contains(sub)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) ElectricBluePrimary.copy(alpha = 0.35f) else (if (isDark) Color(0x221E293B) else Color(0x33E2E8F0)),
                                border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder)),
                                modifier = Modifier.clickable {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    selectedSubjects = if (isSelected) {
                                        selectedSubjects - sub
                                    } else {
                                        selectedSubjects + sub
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isSelected) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricBlueGlow, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = sub,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) ElectricBlueGlow else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                    )
                                }
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage ?: "",
                        color = BibliobfRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Save and Finish Button
                LiquidGlassButton(
                    text = if (isLoading) "Enregistrement..." else "Enregistrer et continuer",
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        val currentFullName = currentUser?.fullName?.takeIf { it.isNotBlank() } ?: "Élève"
                        val currentSchool = currentUser?.schoolName?.takeIf { it.isNotBlank() } ?: "Lycée de $city"
                        isLoading = true
                        errorMessage = null
                        coroutineScope.launch {
                            val subjectsJoined = selectedSubjects.joinToString(", ")
                            val result = authRepository.completeProfile(
                                fullName = currentFullName,
                                gradeLevel = selectedGrade,
                                schoolName = currentSchool,
                                city = city,
                                seriesOrOption = selectedSeries,
                                preferredSubjects = subjectsJoined,
                                profilePhotoUri = selectedPhotoUri
                            )
                            isLoading = false
                            if (result.isSuccess) {
                                currentUser?.id?.let { uid ->
                                    com.example.util.AcademicProgressionManager.markAccountInitialized(context, uid)
                                }
                                onComplete()
                            } else {
                                errorMessage = result.exceptionOrNull()?.message ?: "Erreur d'enregistrement."
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("btn_save_profile_setup"),
                    icon = Icons.Filled.CheckCircle
                )

                // Secondary Skip Button
                OutlinedButton(
                    onClick = { handleSkip() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
                ) {
                    Text(
                        text = "Passer pour le moment",
                        fontSize = 12.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(30.dp))
            }
        }
    }
}
