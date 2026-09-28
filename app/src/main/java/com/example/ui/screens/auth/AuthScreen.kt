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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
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
    val coroutineScope = rememberCoroutineScope()
    val isOnline by remember(context) { NetworkHelper.observeNetwork(context) }
        .collectAsStateWithLifecycle(initialValue = NetworkHelper.isOnline(context))

    var isSignUp by remember { mutableStateOf(initialIsSignUp) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var gradeLevel by remember { mutableStateOf("3e") }
    var schoolName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isGradeDropdownExpanded by remember { mutableStateOf(false) }
    var isSchoolDropdownExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    val isDark = ThemeState.isDarkMode

    val gradeLevels = EducationTaxonomy.GRADE_LEVELS

    val filteredSchools = remember(schoolName) {
        if (schoolName.isBlank()) {
            SchoolDirectory.KAYA_SCHOOLS
        } else {
            val query = schoolName.trim().lowercase()
            val matches = SchoolDirectory.KAYA_SCHOOLS.filter { it.lowercase().contains(query) }
            if (matches.isEmpty()) listOf(schoolName) else matches
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                            text = "🇧🇫 Burkina Faso",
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
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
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
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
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
                            onExpandedChange = { isGradeDropdownExpanded = !isGradeDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = gradeLevel,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Classe actuelle") },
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
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Établissement avec suggestions des écoles de Kaya et du Burkina (OBLIGATOIRE)
                        ExposedDropdownMenuBox(
                            expanded = isSchoolDropdownExpanded,
                            onExpandedChange = { isSchoolDropdownExpanded = !isSchoolDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = schoolName,
                                onValueChange = {
                                    schoolName = it
                                    errorMessage = null
                                    isSchoolDropdownExpanded = true
                                },
                                label = { Text("Établissement scolaire / Lycée *") },
                                placeholder = { Text("Ex : Lycée Provincial de Kaya") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary)
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = isSchoolDropdownExpanded)
                                },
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
                                expanded = isSchoolDropdownExpanded,
                                onDismissRequest = { isSchoolDropdownExpanded = false }
                            ) {
                                filteredSchools.take(8).forEach { school ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(school, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            }
                                        },
                                        onClick = {
                                            schoolName = school
                                            isSchoolDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Quick suggestion pills for Kaya
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Suggestions rapides :",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            items(listOf(
                                "Lycée Provincial de Kaya",
                                "Lycée Municipal de Kaya",
                                "LPR Dr Joseph Issoufou Conombo",
                                "Lycée Sainte Thérèse de Kaya",
                                "Collège Privé Protestant (CPP)",
                                "Lycée Philippe Zinda Kaboré"
                            )) { quickSchool ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SlateBluePrimary.copy(alpha = if (isDark) 0.18f else 0.1f),
                                    border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.25f)),
                                    modifier = Modifier.clickable {
                                        schoolName = quickSchool
                                    }
                                ) {
                                    Text(
                                        text = quickSchool,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SlateBluePrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
                            if (!isOnline) {
                                errorMessage = "Aucune connexion Internet. Veuillez vérifier votre réseau."
                                return@Button
                            }
                            if (isSignUp) {
                                if (firstName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre prénom."
                                    return@Button
                                }
                                if (lastName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre nom de famille."
                                    return@Button
                                }
                                if (schoolName.isBlank()) {
                                    errorMessage = "Veuillez indiquer ou choisir votre établissement scolaire / lycée."
                                    return@Button
                                }
                            } else {
                                if (firstName.isBlank() && lastName.isBlank()) {
                                    errorMessage = "Veuillez entrer votre prénom et nom."
                                    return@Button
                                }
                            }
                            if (password.isBlank()) {
                                errorMessage = "Veuillez entrer votre mot de passe."
                                return@Button
                            }

                            val fullName = listOf(firstName.trim(), lastName.trim()).filter { it.isNotBlank() }.joinToString(" ")

                            isLoading = true
                            errorMessage = null
                            infoMessage = null

                            coroutineScope.launch {
                                if (!NetworkHelper.isOnline(context)) {
                                    isLoading = false
                                    errorMessage = "Aucune connexion Internet. Veuillez vérifier votre réseau et réessayer."
                                    return@launch
                                }

                                val result = if (isSignUp) {
                                    authRepository.signUpSimple(
                                        fullName = fullName,
                                        gradeLevel = gradeLevel,
                                        schoolName = schoolName.trim(),
                                        password = password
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
                            .height(52.dp)
                            .testTag("btn_auth_submit"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isOnline) Color(0xFF94A3B8) else SlateBluePrimary
                        )
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isSignUp) "Création du compte..." else "Connexion en cours...",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        } else if (!isOnline) {
                            Icon(Icons.Filled.WifiOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Aucune connexion Internet",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        } else {
                            Text(
                                text = if (isSignUp) "Créer mon compte scolaire" else "Se connecter",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Footer
            Text(
                text = "BiblioBF • Éducation & Numérique au Burkina Faso 🇧🇫",
                fontSize = 11.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary
            )
        }
    }
}

