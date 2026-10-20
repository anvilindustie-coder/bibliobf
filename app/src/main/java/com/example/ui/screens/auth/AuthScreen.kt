package com.example.ui.screens.auth

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.EducationTaxonomy
import com.example.data.model.SchoolDirectory
import com.example.data.repository.AuthRepository
import com.example.data.repository.UserAlreadyExistsException
import com.example.ui.theme.*
import com.example.util.NetworkHelper
import kotlinx.coroutines.launch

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
    var city by remember { mutableStateOf("") }
    var schoolName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isGradeDropdownExpanded by remember { mutableStateOf(false) }
    var isCityDropdownExpanded by remember { mutableStateOf(false) }
    var isSchoolDropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    val isDark = ThemeState.isDarkMode

    val gradeLevels = EducationTaxonomy.GRADE_LEVELS
    val cities = SchoolDirectory.CITIES

    val filteredSchools = remember(schoolName, city) {
        SchoolDirectory.searchSchools(schoolName, city)
    }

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
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("screen_auth"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("btn_auth_back")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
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
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Burkina Faso",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateBluePrimary
                        )
                    }
                }
            }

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
                                text = "Aucune connexion Internet",
                                color = Color(0xFFEF4444),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isSignUp)
                                    "La création de compte est impossible hors-ligne. Une connexion Internet est requise pour s'inscrire."
                                else
                                    "La connexion est impossible hors-ligne. Une connexion Internet est requise pour continuer.",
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
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_auth_firstname"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SlateBluePrimary,
                            focusedLabelColor = SlateBluePrimary
                        )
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
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_auth_lastname"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SlateBluePrimary,
                            focusedLabelColor = SlateBluePrimary
                        )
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
                                    .menuAnchor()
                                    .fillMaxWidth()
                                    .testTag("dropdown_auth_grade"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SlateBluePrimary,
                                    focusedLabelColor = SlateBluePrimary
                                )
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
                                            isGradeDropdownExpanded = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    )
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
                                    .menuAnchor()
                                    .fillMaxWidth()
                                    .testTag("dropdown_auth_city"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SlateBluePrimary,
                                    focusedLabelColor = SlateBluePrimary
                                )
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

                        // Établissement
                        ExposedDropdownMenuBox(
                            expanded = isSchoolDropdownExpanded && filteredSchools.isNotEmpty(),
                            onExpandedChange = { isSchoolDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = schoolName,
                                onValueChange = {
                                    schoolName = it
                                    errorMessage = null
                                    isSchoolDropdownExpanded = true
                                },
                                label = { Text("Établissement scolaire / Lycée *") },
                                placeholder = { Text("Nom de l'établissement") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary)
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSchoolDropdownExpanded)
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        isSchoolDropdownExpanded = false
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor()
                                    .fillMaxWidth()
                                    .testTag("input_auth_school"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SlateBluePrimary,
                                    focusedLabelColor = SlateBluePrimary
                                )
                            )

                            ExposedDropdownMenu(
                                expanded = isSchoolDropdownExpanded && filteredSchools.isNotEmpty(),
                                onDismissRequest = { isSchoolDropdownExpanded = false }
                            ) {
                                filteredSchools.take(10).forEach { school ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(school, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        },
                                        onClick = {
                                            schoolName = school
                                            isSchoolDropdownExpanded = false
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    )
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
                            .testTag("input_auth_password"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SlateBluePrimary,
                            focusedLabelColor = SlateBluePrimary
                        )
                    )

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
                            errorMessage = null
                            infoMessage = null

                            coroutineScope.launch {
                                val result = if (isSignUp) {
                                    authRepository.signUpSimple(
                                        fullName = fullName,
                                        gradeLevel = gradeLevel,
                                        schoolName = schoolName.trim(),
                                        password = password,
                                        city = city
                                    )
                                } else {
                                    authRepository.signInSimple(
                                        fullName = fullName,
                                        password = password
                                    )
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
}
}

