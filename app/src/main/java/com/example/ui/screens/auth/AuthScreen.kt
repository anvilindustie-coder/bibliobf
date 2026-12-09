package com.example.ui.screens.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.EducationTaxonomy
import com.example.data.model.SchoolDirectory
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.UserAlreadyExistsException
import com.example.ui.theme.*
import com.example.util.NetworkHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun authFieldColors(isDark: Boolean): TextFieldColors {
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SlateBluePrimary,
        unfocusedBorderColor = if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8),
        focusedContainerColor = if (isDark) Color(0xFF0F172A) else Color(0xFFF0F9FF),
        unfocusedContainerColor = if (isDark) Color(0xFF0F172A).copy(alpha = 0.72f) else Color(0xFFF8FAFC),
        focusedLabelColor = SlateBluePrimary,
        unfocusedLabelColor = if (isDark) DarkTextSecondary else LightTextSecondary,
        focusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary,
        unfocusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary,
        focusedPlaceholderColor = if (isDark) DarkTextTertiary else LightTextTertiary,
        unfocusedPlaceholderColor = if (isDark) DarkTextTertiary else LightTextTertiary
    )
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.bringFieldIntoViewOnFocus(
    extraBottomDp: Dp = 112.dp
): Modifier = composed {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    var isFocused by remember { mutableStateOf(false) }
    val imeBottomPx = WindowInsets.ime.getBottom(density)

    suspend fun scrollFieldWithMargin() {
        val extraPx = with(density) { extraBottomDp.toPx() }
        val rect = Rect(
            left = 0f,
            top = 0f,
            right = fieldSize.width.toFloat().coerceAtLeast(1f),
            bottom = fieldSize.height.toFloat().coerceAtLeast(1f) + extraPx
        )
        bringIntoViewRequester.bringIntoView(rect)
    }

    LaunchedEffect(isFocused, imeBottomPx) {
        if (isFocused) {
            scrollFieldWithMargin()
            delay(180)
            scrollFieldWithMargin()
        }
    }

    this
        .bringIntoViewRequester(bringIntoViewRequester)
        .onSizeChanged { fieldSize = it }
        .onFocusChanged { focusState ->
            val becameFocused = focusState.isFocused && !isFocused
            isFocused = focusState.isFocused
            if (becameFocused) {
                coroutineScope.launch { scrollFieldWithMargin() }
            }
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    authRepository: AuthRepository,
    initialIsSignUp: Boolean = false,
    onAuthSuccess: (isProfileCompleted: Boolean, isAdmin: Boolean) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }
        .collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))

    var isSignUp by remember { mutableStateOf(initialIsSignUp) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var gradeLevel by remember { mutableStateOf("") }
    var seriesOrOption by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var schoolName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isGradeDropdownExpanded by remember { mutableStateOf(false) }
    var isSeriesDropdownExpanded by remember { mutableStateOf(false) }
    var isCityDropdownExpanded by remember { mutableStateOf(false) }
    var isSchoolDropdownExpanded by remember { mutableStateOf(false) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var loadingStatusText by remember { mutableStateOf("") }
    val isDark = ThemeState.isDarkMode
    val formBlurRadius by animateDpAsState(
        targetValue = if (isLoading) 10.dp else 0.dp,
        animationSpec = tween(250),
        label = "auth_form_blur"
    )

    val gradeLevels = EducationTaxonomy.GRADE_LEVELS
    val cities = SchoolDirectory.CITIES

    val filteredSchools = remember(schoolName, city) {
        SchoolDirectory.searchSchools(schoolName, city)
    }
    val scrollState = rememberScrollState()
    val lastNameFocusRequester = remember { FocusRequester() }
    val schoolFocusRequester = remember { FocusRequester() }
    val passwordFocusRequester = remember { FocusRequester() }
    val fieldColors = authFieldColors(isDark)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .blur(formBlurRadius)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .testTag("screen_auth"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Bar (pinned cleanly below status bar so scroll/IME never clips it)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("btn_auth_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateBluePrimary.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Burkina Faso",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateBluePrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

            // Clean Brand Header
            Surface(
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(18.dp),
                color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                shadowElevation = 4.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.icone_biblio_bf),
                        contentDescription = "Logo BiblioBF",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (isSignUp) "Créer un compte scolaire" else "Connexion à BiblioBF",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = if (isSignUp)
                    "Accédez aux cours, annales d'examens nationaux et résumés conformes aux programmes"
                else
                    "Entrez vos identifiants pour retrouver vos cours et vos lectures",
                fontSize = 12.5.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Switcher Tabs
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9),
                border = BorderStroke(1.dp, if (isDark) Color(0x3338BDF8) else Color(0x15007AFF))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                isSignUp = false
                                errorMessage = null
                                infoMessage = null
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (!isSignUp) SlateBluePrimary else Color.Transparent
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Se connecter",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (!isSignUp) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary)
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                isSignUp = true
                                errorMessage = null
                                infoMessage = null
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSignUp) SlateBluePrimary else Color.Transparent
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "S'inscrire",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isSignUp) Color.White else (if (isDark) DarkTextSecondary else LightTextSecondary)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Internet Connectivity Status Banner
            if (!isOnline) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                        .testTag("banner_auth_offline"),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.12f),
                    border = BorderStroke(1.5.dp, Color(0xFFEF4444).copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WifiOff,
                                contentDescription = "Aucune connexion Internet",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hors-ligne ou signal très faible",
                                color = Color(0xFFEF4444),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isSignUp)
                                    "Une connexion Internet (même faible) est nécessaire pour créer un nouveau compte scolaire."
                                else
                                    "Connexion absente ou instable. Un compte déjà enregistré sur cet appareil reste accessible hors-ligne.",
                                color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            // Form Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) Color(0xFF1E293B) else Color.White
                ),
                border = BorderStroke(1.dp, if (isDark) Color(0x3338BDF8) else Color(0x15007AFF)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Prénom (Placé en premier)
                    OutlinedTextField(
                        value = firstName,
                        onValueChange = {
                            firstName = it
                            errorMessage = null
                        },
                        label = { Text("Prénom") },
                        placeholder = { Text("Ex : Mohamed") },
                        leadingIcon = {
                            Icon(Icons.Filled.Person, contentDescription = null, tint = SlateBluePrimary)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { lastNameFocusRequester.requestFocus() }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringFieldIntoViewOnFocus()
                            .testTag("input_auth_firstname"),
                        colors = fieldColors
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Nom de famille (Placé à part)
                    OutlinedTextField(
                        value = lastName,
                        onValueChange = {
                            lastName = it
                            errorMessage = null
                        },
                        label = { Text("Nom de famille") },
                        placeholder = { Text("Ex : Sawadogo") },
                        leadingIcon = {
                            Icon(Icons.Filled.Badge, contentDescription = null, tint = SlateBluePrimary)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                if (isSignUp) {
                                    schoolFocusRequester.requestFocus()
                                } else {
                                    passwordFocusRequester.requestFocus()
                                }
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(lastNameFocusRequester)
                            .bringFieldIntoViewOnFocus()
                            .testTag("input_auth_lastname"),
                        colors = fieldColors
                    )

                    // Inscription: Classe & Établissement
                    if (isSignUp) {
                        Spacer(modifier = Modifier.height(12.dp))

                        // Classe Dropdown
                        ExposedDropdownMenuBox(
                            expanded = isGradeDropdownExpanded,
                            onExpandedChange = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                isGradeDropdownExpanded = !isGradeDropdownExpanded
                            }
                        ) {
                            OutlinedTextField(
                                value = gradeLevel,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Classe *") },
                                placeholder = { Text("Sélectionnez votre classe") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isGradeDropdownExpanded) },
                                leadingIcon = {
                                    Icon(Icons.Filled.School, contentDescription = null, tint = SlateBluePrimary)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("dropdown_auth_grade"),
                                colors = fieldColors
                            )

                            ExposedDropdownMenu(
                                expanded = isGradeDropdownExpanded,
                                onDismissRequest = { isGradeDropdownExpanded = false }
                            ) {
                                gradeLevels.forEach { grade ->
                                    DropdownMenuItem(
                                        text = { Text(grade, fontWeight = FontWeight.Medium) },
                                        onClick = {
                                            gradeLevel = grade
                                            seriesOrOption = EducationTaxonomy.inferDefaultSeriesForGrade(grade)
                                            isGradeDropdownExpanded = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    )
                                }
                            }
                        }

                        // Série / Option (adaptée à la classe choisie : Bac Pro 1, Bac Pro 2, BEP, Technique, Général)
                        if (gradeLevel.isNotBlank()) {
                            val availableSeries = remember(gradeLevel) {
                                EducationTaxonomy.getSeriesOptionsForGrade(gradeLevel)
                            }
                            if (availableSeries.size > 1 || seriesOrOption.isNotBlank()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                ExposedDropdownMenuBox(
                                    expanded = isSeriesDropdownExpanded,
                                    onExpandedChange = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        isSeriesDropdownExpanded = !isSeriesDropdownExpanded
                                    }
                                ) {
                                    OutlinedTextField(
                                        value = seriesOrOption.ifBlank { availableSeries.firstOrNull() ?: "Enseignement Général" },
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Série / Option *") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSeriesDropdownExpanded) },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Tune, contentDescription = null, tint = SlateBluePrimary)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        singleLine = true,
                                        modifier = Modifier
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                            .testTag("dropdown_auth_series"),
                                        colors = fieldColors
                                    )

                                    ExposedDropdownMenu(
                                        expanded = isSeriesDropdownExpanded,
                                        onDismissRequest = { isSeriesDropdownExpanded = false }
                                    ) {
                                        availableSeries.forEach { opt ->
                                            DropdownMenuItem(
                                                text = { Text(opt, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                                                onClick = {
                                                    seriesOrOption = opt
                                                    isSeriesDropdownExpanded = false
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Ville
                        ExposedDropdownMenuBox(
                            expanded = isCityDropdownExpanded,
                            onExpandedChange = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                isCityDropdownExpanded = !isCityDropdownExpanded
                            }
                        ) {
                            OutlinedTextField(
                                value = city,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Ville *") },
                                placeholder = { Text("Sélectionnez votre ville") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isCityDropdownExpanded) },
                                leadingIcon = {
                                    Icon(Icons.Filled.LocationCity, contentDescription = null, tint = SlateBluePrimary)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("dropdown_auth_city"),
                                colors = fieldColors
                            )

                            ExposedDropdownMenu(
                                expanded = isCityDropdownExpanded,
                                onDismissRequest = { isCityDropdownExpanded = false }
                            ) {
                                cities.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text(c, fontWeight = FontWeight.Medium) },
                                        onClick = {
                                            city = c
                                            isCityDropdownExpanded = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Établissement scolaire (suggestions intégrées sous la case pour garder le clavier et la saisie visibles)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = schoolName,
                                onValueChange = {
                                    schoolName = it
                                    errorMessage = null
                                    isSchoolDropdownExpanded = true
                                },
                                label = { Text("Établissement scolaire *") },
                                placeholder = { Text("Ex : Nom de votre établissement") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary)
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { isSchoolDropdownExpanded = !isSchoolDropdownExpanded }
                                    ) {
                                        Icon(
                                            imageVector = if (isSchoolDropdownExpanded) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown,
                                            contentDescription = "Afficher les suggestions d'établissements"
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = {
                                        isSchoolDropdownExpanded = false
                                        passwordFocusRequester.requestFocus()
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(schoolFocusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            isSchoolDropdownExpanded = true
                                        } else {
                                            isSchoolDropdownExpanded = false
                                        }
                                    }
                                    .bringFieldIntoViewOnFocus(extraBottomDp = if (isSchoolDropdownExpanded) 190.dp else 112.dp)
                                    .testTag("input_auth_school"),
                                colors = fieldColors
                            )

                            AnimatedVisibility(visible = isSchoolDropdownExpanded && filteredSchools.isNotEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC),
                                    border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.35f)),
                                    shadowElevation = 2.dp
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        filteredSchools.take(5).forEachIndexed { idx, school ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        schoolName = school
                                                        isSchoolDropdownExpanded = false
                                                        passwordFocusRequester.requestFocus()
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Apartment,
                                                    contentDescription = null,
                                                    tint = SlateBluePrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = school,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (idx < filteredSchools.take(5).lastIndex) {
                                                HorizontalDivider(
                                                    color = if (isDark) DarkGlassBorder else LightGlassBorder
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Mot de passe
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorMessage = null
                        },
                        label = { Text("Mot de passe") },
                        placeholder = { Text("Au moins 4 caractères") },
                        leadingIcon = {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = SlateBluePrimary)
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = "Afficher mot de passe"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(passwordFocusRequester)
                            .bringFieldIntoViewOnFocus(extraBottomDp = 128.dp)
                            .testTag("input_auth_password"),
                        colors = fieldColors
                    )

                    if (!isSignUp) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showForgotPasswordDialog = true },
                                modifier = Modifier.testTag("btn_auth_forgot_password"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = SlateBluePrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Mot de passe oublié ?",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SlateBluePrimary
                                )
                            }
                        }
                    }

                    // Info Message (e.g. Redirect from Sign Up)
                    AnimatedVisibility(visible = infoMessage != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = BibliobfGreen.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = BibliobfGreen, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = infoMessage ?: "",
                                    color = BibliobfGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Error Message
                    AnimatedVisibility(visible = errorMessage != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = BibliobfRed.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = errorMessage ?: "",
                                    color = BibliobfRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Submit Button
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            val candidateName = listOf(firstName.trim(), lastName.trim()).filter { it.isNotBlank() }.joinToString(" ")
                            val isSpecialPrivilege = authRepository.checkAdminCredentials(candidateName, password)

                            if (isSignUp) {
                                if (!isOnline) {
                                    errorMessage = "Une connexion Internet est requise pour s'inscrire."
                                    return@Button
                                }
                                if (firstName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre prénom."
                                    return@Button
                                }
                                if (lastName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre nom de famille."
                                    return@Button
                                }
                                if (gradeLevel.isBlank()) {
                                    errorMessage = "Veuillez choisir votre classe."
                                    return@Button
                                }
                                if (city.isBlank()) {
                                    errorMessage = "Veuillez choisir votre ville."
                                    return@Button
                                }
                                if (schoolName.isBlank()) {
                                    errorMessage = "Veuillez indiquer ou choisir votre établissement scolaire."
                                    return@Button
                                }
                            } else {
                                if (firstName.isBlank() && lastName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre prénom ou identifiant."
                                    return@Button
                                }
                            }
                            if (password.isBlank()) {
                                errorMessage = "Veuillez entrer votre mot de passe."
                                return@Button
                            }

                            val fullName = candidateName

                            isLoading = true
                            loadingStatusText = if (isSignUp) {
                                "Création de votre compte scolaire..."
                            } else {
                                "Connexion à votre espace BiblioBF..."
                            }
                            errorMessage = null
                            infoMessage = null

                            coroutineScope.launch {
                                val startedAt = System.currentTimeMillis()
                                val result = if (isSignUp) {
                                    authRepository.signUpSimple(
                                        fullName = fullName,
                                        gradeLevel = gradeLevel,
                                        schoolName = schoolName.trim(),
                                        password = password,
                                        city = city,
                                        seriesOrOption = seriesOrOption,
                                        secretQuestion = "",
                                        secretAnswer = ""
                                    )
                                } else {
                                    authRepository.signInSimple(
                                        fullName = fullName,
                                        password = password
                                    )
                                }

                                val elapsed = System.currentTimeMillis() - startedAt
                                val minLoadingDurationMs = 1500L
                                if (elapsed < minLoadingDurationMs) {
                                    if (result.isSuccess) {
                                        loadingStatusText = if (isSignUp) {
                                            "Préparation de vos ressources..."
                                        } else {
                                            "Restauration de votre progression..."
                                        }
                                    }
                                    delay(minLoadingDurationMs - elapsed)
                                }

                                isLoading = false
                                result.fold(
                                    onSuccess = { user ->
                                        onAuthSuccess(true, user.role == "ADMIN")
                                    },
                                    onFailure = { error ->
                                        if (error is UserAlreadyExistsException) {
                                            isSignUp = false
                                            val parts = error.fullName.trim().split(Regex("\\s+"))
                                            firstName = parts.firstOrNull() ?: error.fullName
                                            lastName = if (parts.size > 1) parts.drop(1).joinToString(" ") else ""
                                            password = ""
                                            infoMessage = error.message
                                            errorMessage = null
                                        } else {
                                            errorMessage = error.message ?: "Une erreur est survenue."
                                            infoMessage = null
                                        }
                                    }
                                )
                            }
                        },
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("btn_auth_submit"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SlateBluePrimary
                        )
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isSignUp) "Création du compte..." else "Connexion en cours...",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = if (isSignUp) "Créer mon compte scolaire" else "Se connecter",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Footer
            Text(
                text = "BiblioBF • Éducation & Numérique au Burkina Faso",
                fontSize = 11.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary
            )
                }
            }

            // Smooth frosted loading overlay for signup & login (~1.5s)
            AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (isDark) Color(0x99020617) else Color(0x88F8FAFC)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("auth_loading_overlay"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (isDark) Color(0xFF0F172A) else Color.White,
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                        shadowElevation = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .widthIn(max = 320.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = SlateBluePrimary,
                                trackColor = SlateBluePrimary.copy(alpha = 0.16f),
                                strokeWidth = 3.5.dp,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = loadingStatusText.ifBlank {
                                    if (isSignUp) "Création du compte..." else "Connexion en cours..."
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                textAlign = TextAlign.Center
                            )
                            LinearProgressIndicator(
                                color = SlateBluePrimary,
                                trackColor = SlateBluePrimary.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
            }
    }
    }

    if (showForgotPasswordDialog) {
        val prefilledName = listOf(firstName.trim(), lastName.trim()).filter { it.isNotBlank() }.joinToString(" ")
        ForgotPasswordSecretDialog(
            initialFullName = prefilledName,
            authRepository = authRepository,
            isDark = isDark,
            onSuccess = { recoveredUser ->
                showForgotPasswordDialog = false
                onAuthSuccess(true, recoveredUser.role == "ADMIN")
            },
            onDismiss = { showForgotPasswordDialog = false }
        )
    }
}

@Composable
private fun ForgotPasswordSecretDialog(
    initialFullName: String,
    authRepository: AuthRepository,
    isDark: Boolean,
    onSuccess: (UserEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(1) }
    var fullNameInput by remember { mutableStateOf(initialFullName) }
    var foundUser by remember { mutableStateOf<UserEntity?>(null) }
    var answerInput by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showNewPass by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        shape = RoundedCornerShape(22.dp),
        containerColor = if (isDark) Color(0xFF1E293B) else Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(SlateBluePrimary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.LockReset,
                        contentDescription = null,
                        tint = SlateBluePrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Réinitialiser le mot de passe",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                    Text(
                        text = if (step == 1) "Étape 1/2 • Retrouver votre compte" else "Étape 2/2 • Question secrète",
                        fontSize = 11.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step == 1) {
                    Text(
                        text = "Entrez votre prénom et votre nom complet tels que vous les avez utilisés à l'inscription.",
                        fontSize = 12.5.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                        lineHeight = 17.sp
                    )
                    OutlinedTextField(
                        value = fullNameInput,
                        onValueChange = {
                            fullNameInput = it
                            dialogError = null
                        },
                        label = { Text("Prénom et Nom complet") },
                        placeholder = { Text("Ex : Mohamed Sawadogo") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = authFieldColors(isDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_reset_fullname")
                    )
                } else {
                    val qText = foundUser?.secretQuestion ?: ""
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateBluePrimary.copy(alpha = if (isDark) 0.18f else 0.08f),
                        border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Question secrète :",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateBluePrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = qText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }
                    }

                    OutlinedTextField(
                        value = answerInput,
                        onValueChange = {
                            answerInput = it
                            dialogError = null
                        },
                        label = { Text("Votre réponse secrète") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = authFieldColors(isDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_reset_secret_answer")
                    )

                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = {
                            newPassword = it
                            dialogError = null
                        },
                        label = { Text("Nouveau mot de passe") },
                        placeholder = { Text("Au moins 4 caractères") },
                        singleLine = true,
                        visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showNewPass = !showNewPass }) {
                                Icon(
                                    imageVector = if (showNewPass) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = "Afficher le mot de passe"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = authFieldColors(isDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_reset_new_password")
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            dialogError = null
                        },
                        label = { Text("Confirmer le mot de passe") },
                        singleLine = true,
                        visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
                        shape = RoundedCornerShape(12.dp),
                        colors = authFieldColors(isDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_reset_confirm_password")
                    )
                }

                if (!dialogError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BibliobfRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = dialogError ?: "",
                            color = BibliobfRed,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isWorking) return@Button
                    if (step == 1) {
                        isWorking = true
                        dialogError = null
                        coroutineScope.launch {
                            val res = authRepository.lookupSecretQuestionForReset(fullNameInput)
                            isWorking = false
                            res.fold(
                                onSuccess = { user ->
                                    foundUser = user
                                    step = 2
                                },
                                onFailure = { err ->
                                    dialogError = err.message ?: "Impossible de trouver ce compte."
                                }
                            )
                        }
                    } else {
                        val user = foundUser
                        if (user == null) {
                            step = 1
                            return@Button
                        }
                        if (newPassword.trim().length < 4) {
                            dialogError = "Le mot de passe doit contenir au moins 4 caractères."
                            return@Button
                        }
                        if (newPassword.trim() != confirmPassword.trim()) {
                            dialogError = "Les deux mots de passe ne correspondent pas."
                            return@Button
                        }
                        isWorking = true
                        dialogError = null
                        coroutineScope.launch {
                            val res = authRepository.resetPasswordWithSecretAnswer(
                                userId = user.id,
                                secretAnswer = answerInput,
                                newPassword = newPassword
                            )
                            isWorking = false
                            res.fold(
                                onSuccess = { recovered -> onSuccess(recovered) },
                                onFailure = { err -> dialogError = err.message ?: "Échec de la réinitialisation." }
                            )
                        }
                    }
                },
                enabled = !isWorking,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary),
                modifier = Modifier.testTag("btn_reset_confirm")
            ) {
                if (isWorking) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = if (step == 1) "Continuer" else "Valider et se connecter",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (step == 2 && !isWorking) {
                        step = 1
                        dialogError = null
                    } else if (!isWorking) {
                        onDismiss()
                    }
                }
            ) {
                Text(if (step == 2) "Retour" else "Annuler")
            }
        }
    )
}

