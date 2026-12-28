package com.example.ui.screens.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.EducationTaxonomy
import com.example.data.model.RemoteSchoolsManager
import com.example.data.model.SchoolDirectory
import com.example.data.model.UserEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.UserAlreadyExistsException
import com.example.ui.theme.AcademicBluePrimary
import com.example.ui.theme.BibliobfCyan
import com.example.ui.theme.BibliobfGreen
import com.example.ui.theme.BibliobfPurple
import com.example.ui.theme.BibliobfRed
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.DarkTextTertiary
import com.example.ui.theme.ElectricBlueGlow
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.LightTextTertiary
import com.example.ui.theme.SkyBlueContainer
import com.example.ui.theme.SkyBlueLight
import com.example.ui.theme.SlateBluePrimary
import com.example.ui.theme.ThemeState
import com.example.util.BurkinabeNameParser
import com.example.util.NetworkHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val TOTAL_SIGNUP_STEPS = 5

@Composable
private fun wizardFieldColors(isDark: Boolean): TextFieldColors {
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SlateBluePrimary,
        unfocusedBorderColor = if (isDark) Color(0xFF475569) else Color(0xFFCBD5E1),
        focusedContainerColor = if (isDark) Color(0xFF0F172A) else Color.White,
        unfocusedContainerColor = if (isDark) Color(0xFF0F172A).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.96f),
        focusedLabelColor = SlateBluePrimary,
        unfocusedLabelColor = if (isDark) DarkTextSecondary else LightTextSecondary,
        focusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary,
        unfocusedTextColor = if (isDark) DarkTextPrimary else LightTextPrimary,
        focusedPlaceholderColor = if (isDark) DarkTextTertiary else LightTextTertiary,
        unfocusedPlaceholderColor = if (isDark) DarkTextTertiary else LightTextTertiary
    )
}

@Composable
fun SignUpWizard(
    authRepository: AuthRepository,
    isDark: Boolean,
    isOnline: Boolean,
    onSwitchToLogin: (prefillName: String, infoMsg: String?) -> Unit,
    onNavigateBack: () -> Unit,
    onCompleted: (UserEntity) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    val customSchools by RemoteSchoolsManager.customSchoolsFlow.collectAsStateWithLifecycle()
    val hiddenBuiltInSchools by RemoteSchoolsManager.hiddenBuiltInFlow.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        RemoteSchoolsManager.prefetchAndListen(context)
    }

    var currentStep by remember { mutableIntStateOf(0) }
    var slideDirection by remember { mutableIntStateOf(1) }
    var showStepHelp by remember { mutableStateOf(false) }

    // Collected student information
    var fullNameInput by remember { mutableStateOf("") }
    var swapFirstNameOrder by remember { mutableStateOf(false) }
    var selectedGrade by remember { mutableStateOf("") }
    var selectedSeries by remember { mutableStateOf("") }
    var showTechnicalSeriesPicker by remember { mutableStateOf(false) }
    var selectedCity by remember { mutableStateOf("") }
    var citySearchQuery by remember { mutableStateOf("") }
    var schoolNameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var completedUserForAssembly by remember { mutableStateOf<UserEntity?>(null) }

    val detectedFirstName = remember(fullNameInput, swapFirstNameOrder) {
        val rawWords = fullNameInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (swapFirstNameOrder && rawWords.size >= 2) {
            val smart = BurkinabeNameParser.extractFirstName(fullNameInput)
            val other = rawWords.firstOrNull { !it.equals(smart, ignoreCase = true) } ?: smart
            other.lowercase().replaceFirstChar { it.titlecase() }
        } else {
            BurkinabeNameParser.extractFirstName(fullNameInput)
        }
    }

    fun goToStep(target: Int) {
        if (target == currentStep) return
        slideDirection = if (target > currentStep) 1 else -1
        currentStep = target.coerceIn(0, TOTAL_SIGNUP_STEPS - 1)
        showStepHelp = false
        errorMessage = null
    }

    fun handleBack(): Boolean {
        if (completedUserForAssembly != null || isSubmitting) return true
        if (showStepHelp) {
            showStepHelp = false
            return true
        }
        if (currentStep == 1 && showTechnicalSeriesPicker) {
            showTechnicalSeriesPicker = false
            return true
        }
        if (currentStep > 0) {
            focusManager.clearFocus()
            keyboardController?.hide()
            goToStep(currentStep - 1)
            return true
        }
        return false
    }

    BackHandler(enabled = currentStep > 0 || showStepHelp || showTechnicalSeriesPicker || completedUserForAssembly != null) {
        handleBack()
    }

    fun submitSignUp() {
        if (isSubmitting) return
        val cleanName = fullNameInput.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isBlank()) {
            goToStep(0)
            errorMessage = "Veuillez entrer votre nom."
            return
        }
        if (selectedGrade.isBlank()) {
            goToStep(1)
            errorMessage = "Veuillez choisir votre classe."
            return
        }
        if (selectedCity.isBlank()) {
            goToStep(2)
            errorMessage = "Veuillez choisir votre ville."
            return
        }
        if (schoolNameInput.trim().isBlank()) {
            goToStep(3)
            errorMessage = "Veuillez indiquer votre établissement."
            return
        }
        if (!isOnline) {
            errorMessage = "Une connexion Internet est nécessaire pour créer votre compte."
            return
        }
        if (passwordInput.trim().length < 4) {
            errorMessage = "Choisissez un mot de passe d'au moins 4 caractères."
            return
        }

        val orderedFullName = if (swapFirstNameOrder) {
            val words = cleanName.split(" ").filter { it.isNotBlank() }
            if (words.size >= 2 && !detectedFirstName.equals(words.first(), ignoreCase = true)) {
                "$detectedFirstName " + words.filterNot { it.equals(detectedFirstName, ignoreCase = true) }.joinToString(" ")
            } else {
                cleanName
            }
        } else {
            cleanName
        }

        focusManager.clearFocus()
        keyboardController?.hide()
        isSubmitting = true
        errorMessage = null

        coroutineScope.launch {
            val result = authRepository.signUpSimple(
                fullName = orderedFullName,
                gradeLevel = selectedGrade,
                schoolName = schoolNameInput.trim(),
                password = passwordInput,
                city = selectedCity,
                seriesOrOption = selectedSeries.ifBlank {
                    EducationTaxonomy.inferDefaultSeriesForGrade(selectedGrade)
                },
                secretQuestion = "",
                secretAnswer = ""
            )
            isSubmitting = false
            result.fold(
                onSuccess = { user ->
                    completedUserForAssembly = user
                },
                onFailure = { err ->
                    if (err is UserAlreadyExistsException) {
                        onSwitchToLogin(err.fullName, err.message)
                    } else {
                        errorMessage = err.message ?: "Impossible de créer le compte pour le moment."
                    }
                }
            )
        }
    }

    if (completedUserForAssembly != null) {
        ProfileAssemblyCelebration(
            user = completedUserForAssembly!!,
            firstName = detectedFirstName,
            isDark = isDark,
            onAnimationFinished = { onCompleted(completedUserForAssembly!!) }
        )
        return
    }

    val bgGradient = if (isDark) {
        Brush.verticalGradient(
            listOf(Color(0xFF060E1F), Color(0xFF0D1D38), Color(0xFF131B35))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFFDCEEFF), Color(0xFFEAF3FF), Color(0xFFF3EEFF))
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (showStepHelp) showStepHelp = false
            }
            .testTag("signup_wizard_root"),
        contentAlignment = Alignment.TopCenter
    ) {
        // Layered geometric backdrop + atmospheric radial glows for crisp surface separation
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ringColor = if (isDark) Color.White.copy(alpha = 0.04f) else SlateBluePrimary.copy(alpha = 0.07f)
            drawCircle(
                color = ringColor,
                radius = size.minDimension * 0.48f,
                center = Offset(size.width * 0.92f, size.height * 0.06f),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = ringColor,
                radius = size.minDimension * 0.34f,
                center = Offset(size.width * 0.08f, size.height * 0.92f),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
        Box(
            modifier = Modifier
                .size(300.dp)
                .offset(x = 115.dp, y = (-45).dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            ElectricBlueGlow.copy(alpha = if (isDark) 0.22f else 0.20f),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(270.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-70).dp, y = 65.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            BibliobfPurple.copy(alpha = if (isDark) 0.18f else 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top bar: Back arrow + 5-segment progress + ? Info button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        if (!handleBack()) {
                            onNavigateBack()
                        }
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("btn_wizard_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                }

                // Animated 5-segment PowerPoint progress indicator
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (idx in 0 until TOTAL_SIGNUP_STEPS) {
                        val isActiveOrPassed = idx <= currentStep
                        val barColor by animateColorAsState(
                            targetValue = when {
                                idx < currentStep -> SlateBluePrimary
                                idx == currentStep -> ElectricBlueGlow
                                isDark -> Color(0xFF334155)
                                else -> Color(0xFFCBD5E1)
                            },
                            animationSpec = tween(260),
                            label = "step_bar_$idx"
                        )
                        val barWeight by animateFloatAsState(
                            targetValue = if (idx == currentStep) 1.55f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "step_weight_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .weight(barWeight)
                                .height(if (isActiveOrPassed) 5.dp else 4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(barColor)
                        )
                    }
                }

                // Small "?" tooltip trigger in the top corner
                IconButton(
                    onClick = { showStepHelp = !showStepHelp },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("btn_signup_step_help")
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                if (showStepHelp) SlateBluePrimary
                                else if (isDark) Color(0xFF1E293B) else SkyBlueContainer
                            )
                            .border(
                                1.dp,
                                if (showStepHelp) SlateBluePrimary
                                else SlateBluePrimary.copy(alpha = 0.35f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showStepHelp) Icons.Filled.Close else Icons.Filled.HelpOutline,
                            contentDescription = "Pourquoi cette information ?",
                            tint = if (showStepHelp) Color.White else SlateBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Concise student-friendly help bubble (short sentence, zero dev jargon)
            AnimatedVisibility(
                visible = showStepHelp,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .testTag("signup_step_help_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF172554) else Color(0xFFE0F2FE),
                    border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.35f)),
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stepHelpExplanation(currentStep),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isDark) DarkTextPrimary else Color(0xFF0C4A6E),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // PowerPoint-style AnimatedContent for steps 0..4
            AnimatedContent(
                targetState = currentStep,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    val dir = slideDirection
                    val enter = slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 310f),
                        initialOffsetX = { width -> dir * width }
                    ) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(280, easing = FastOutSlowInEasing)
                    ) + fadeIn(animationSpec = tween(240))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(230, easing = FastOutSlowInEasing),
                        targetOffsetX = { width -> -dir * (width / 2) }
                    ) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(210, easing = FastOutSlowInEasing)
                    ) + fadeOut(animationSpec = tween(180))
                    enter togetherWith exit
                },
                label = "signup_slide_transition"
            ) { step ->
                when (step) {
                    0 -> StepNameSlide(
                        fullName = fullNameInput,
                        detectedFirstName = detectedFirstName,
                        swapEnabled = fullNameInput.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size >= 2,
                        isDark = isDark,
                        errorMessage = errorMessage,
                        onNameChanged = {
                            fullNameInput = it
                            errorMessage = null
                        },
                        onToggleSwapOrder = { swapFirstNameOrder = !swapFirstNameOrder },
                        onContinue = {
                            if (fullNameInput.trim().isBlank()) {
                                errorMessage = "Dites-nous comment vous vous appelez."
                            } else {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                goToStep(1)
                            }
                        },
                        onSwitchToLogin = { onSwitchToLogin(fullNameInput.trim(), null) }
                    )

                    1 -> StepClassSlide(
                        firstName = detectedFirstName,
                        selectedGrade = selectedGrade,
                        selectedSeries = selectedSeries,
                        showTechnicalSeriesPicker = showTechnicalSeriesPicker,
                        isDark = isDark,
                        onSelectGrade = { grade ->
                            selectedGrade = grade
                            val seriesOpts = EducationTaxonomy.getSeriesOptionsForGrade(grade)
                            val needsSeriesPrompt = seriesOpts.size > 1 &&
                                (grade.contains("Technique", ignoreCase = true) ||
                                    grade.startsWith("BEP", ignoreCase = true) ||
                                    grade.startsWith("CAP", ignoreCase = true) ||
                                    grade.startsWith("Bac Pro", ignoreCase = true) ||
                                    grade.startsWith("BTS", ignoreCase = true))
                            if (needsSeriesPrompt) {
                                selectedSeries = seriesOpts.first()
                                showTechnicalSeriesPicker = true
                            } else {
                                selectedSeries = EducationTaxonomy.inferDefaultSeriesForGrade(grade)
                                showTechnicalSeriesPicker = false
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                goToStep(2)
                            }
                        },
                        onSelectSeriesAndAdvance = { series ->
                            selectedSeries = series
                            showTechnicalSeriesPicker = false
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            goToStep(2)
                        },
                        onBackFromSeries = { showTechnicalSeriesPicker = false }
                    )

                    2 -> StepCitySlide(
                        firstName = detectedFirstName,
                        grade = selectedGrade,
                        selectedCity = selectedCity,
                        searchQuery = citySearchQuery,
                        customSchools = customSchools,
                        isDark = isDark,
                        onSearchChanged = { citySearchQuery = it },
                        onSelectCity = { city ->
                            if (selectedCity != city) {
                                schoolNameInput = ""
                            }
                            selectedCity = city
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            goToStep(3)
                        }
                    )

                    3 -> StepSchoolSlide(
                        city = selectedCity,
                        schoolInput = schoolNameInput,
                        customSchools = customSchools,
                        hiddenBuiltInSchools = hiddenBuiltInSchools,
                        isDark = isDark,
                        errorMessage = errorMessage,
                        onSchoolInputChanged = {
                            schoolNameInput = it
                            errorMessage = null
                        },
                        onSelectSuggestion = { chosen ->
                            schoolNameInput = chosen
                            errorMessage = null
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            coroutineScope.launch {
                                delay(140)
                                goToStep(4)
                            }
                        },
                        onContinueFreeText = {
                            if (schoolNameInput.trim().isBlank()) {
                                errorMessage = "Écrivez le nom de votre établissement pour continuer."
                            } else {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                goToStep(4)
                            }
                        }
                    )

                    4 -> StepPasswordSlide(
                        firstName = detectedFirstName,
                        grade = selectedGrade,
                        city = selectedCity,
                        school = schoolNameInput.trim(),
                        password = passwordInput,
                        passwordVisible = passwordVisible,
                        isOnline = isOnline,
                        isSubmitting = isSubmitting,
                        isDark = isDark,
                        errorMessage = errorMessage,
                        onPasswordChanged = {
                            passwordInput = it
                            errorMessage = null
                        },
                        onTogglePasswordVisible = { passwordVisible = !passwordVisible },
                        onSubmit = { submitSignUp() }
                    )
                }
            }
        }
    }
}

private fun stepHelpExplanation(step: Int): String = when (step) {
    0 -> "Votre prénom permet simplement de vous accueillir personnellement dans votre espace d'étude."
    1 -> "Votre classe sert uniquement à afficher les cours, devoirs et annales adaptés à votre programme."
    2 -> "Votre ville aide à vous proposer les ressources et sujets les plus utilisés près de chez vous."
    3 -> "Votre établissement permet d'adapter les contenus et devoirs courants suivis dans votre lycée."
    else -> "Ce mot de passe protège votre compte et vous permet de retrouver votre progression à tout moment."
}

@Composable
private fun StepNameSlide(
    fullName: String,
    detectedFirstName: String,
    swapEnabled: Boolean,
    isDark: Boolean,
    errorMessage: String?,
    onNameChanged: (String) -> Unit,
    onToggleSwapOrder: () -> Unit,
    onContinue: () -> Unit,
    onSwitchToLogin: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(220)
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF1E293B).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.25f)),
                shadowElevation = if (isDark) 0.dp else 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = SlateBluePrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Dites-nous un peu plus sur vous",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) SkyBlueLight else SlateBluePrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Quel est votre nom ?",
                fontSize = 27.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary
            )

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = onNameChanged,
                    placeholder = { Text("Ex : Mohamed Sawadogo") },
                    leadingIcon = {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = SlateBluePrimary)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onNext = { onContinue() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = wizardFieldColors(isDark),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("input_signup_fullname")
                )

                // Subtle compact circular advance icon (never a huge slab button)
                val ready = fullName.trim().isNotBlank()
                Surface(
                    onClick = onContinue,
                    shape = CircleShape,
                    color = if (ready) SlateBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("btn_signup_name_next")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Continuer",
                            tint = if (ready) Color.White else (if (isDark) DarkTextTertiary else LightTextTertiary),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = fullName.trim().isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BibliobfGreen.copy(alpha = if (isDark) 0.16f else 0.10f),
                        border = BorderStroke(1.dp, BibliobfGreen.copy(alpha = 0.28f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Enchanté, $detectedFirstName",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857)
                            )
                        }
                    }

                    if (swapEnabled) {
                        Surface(
                            onClick = onToggleSwapOrder,
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9),
                            border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapHoriz,
                                    contentDescription = "Inverser prénom",
                                    tint = SlateBluePrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Autre prénom ?",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SlateBluePrimary
                                )
                            }
                        }
                    }
                }
            }

            WizardErrorBanner(errorMessage = errorMessage)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Déjà un compte ? ",
                fontSize = 13.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary
            )
            TextButton(
                onClick = onSwitchToLogin,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.testTag("btn_wizard_switch_login")
            ) {
                Text(
                    text = "Se connecter",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateBluePrimary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepClassSlide(
    firstName: String,
    selectedGrade: String,
    selectedSeries: String,
    showTechnicalSeriesPicker: Boolean,
    isDark: Boolean,
    onSelectGrade: (String) -> Unit,
    onSelectSeriesAndAdvance: (String) -> Unit,
    onBackFromSeries: () -> Unit
) {
    var filterQuery by remember { mutableStateOf("") }
    var isDropdownOpen by remember { mutableStateOf(false) }

    val allGrades = EducationTaxonomy.GRADE_LEVELS
    val filteredGrades = remember(filterQuery) {
        val q = filterQuery.trim().lowercase()
        if (q.isBlank()) allGrades
        else allGrades.filter { it.lowercase().contains(q) }
    }

    val groupedGrades = remember(filteredGrades) {
        listOf(
            "Collège" to filteredGrades.filter { it in listOf("6e", "5e", "4e", "3e") },
            "Lycée Général" to filteredGrades.filter {
                it.startsWith("2nde ") && !it.contains("Technique") && !it.contains("AB3") ||
                    it in listOf("1ère A", "1ère C", "1ère D", "Terminale A", "Terminale C", "Terminale D")
            },
            "Technique & Professionnel" to filteredGrades.filter {
                it.contains("F") || it.contains("G") || it.contains("Technique") || it.contains("AB3") ||
                    it.startsWith("BEP") || it.startsWith("CAP") || it.startsWith("Bac Pro")
            },
            "Supérieur" to filteredGrades.filter { it.startsWith("BTS") || it == "Licence" }
        ).filter { it.second.isNotEmpty() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Ravi de vous retrouver, $firstName",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = SlateBluePrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = if (showTechnicalSeriesPicker) "Quelle est votre filière ?" else "Quelle est votre classe ?",
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Black,
            color = if (isDark) DarkTextPrimary else LightTextPrimary
        )

        if (showTechnicalSeriesPicker) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = selectedGrade,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SlateBluePrimary
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (showTechnicalSeriesPicker) {
            val seriesList = remember(selectedGrade) {
                EducationTaxonomy.getSeriesOptionsForGrade(selectedGrade)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                seriesList.forEach { series ->
                    val isSel = selectedSeries == series
                    Surface(
                        onClick = { onSelectSeriesAndAdvance(series) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSel) SlateBluePrimary.copy(alpha = 0.16f)
                        else if (isDark) Color(0xFF1E293B) else Color.White,
                        border = BorderStroke(
                            if (isSel) 1.5.dp else 1.dp,
                            if (isSel) SlateBluePrimary else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = series,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                TextButton(
                    onClick = onBackFromSeries,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Changer de classe", color = SlateBluePrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            // Sleek interactive dropdown + search box
            OutlinedTextField(
                value = filterQuery,
                onValueChange = {
                    filterQuery = it
                    isDropdownOpen = true
                },
                placeholder = { Text("Ex : 3e") },
                leadingIcon = {
                    Icon(Icons.Filled.School, contentDescription = null, tint = SlateBluePrimary)
                },
                trailingIcon = {
                    IconButton(onClick = { isDropdownOpen = !isDropdownOpen }) {
                        Icon(
                            imageVector = if (isDropdownOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Menu déroulant des classes",
                            tint = SlateBluePrimary
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = wizardFieldColors(isDark),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_signup_grade_search")
            )

            AnimatedVisibility(visible = isDropdownOpen && filteredGrades.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF0F172A) else Color.White,
                    border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.35f)),
                    shadowElevation = 4.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        filteredGrades.forEachIndexed { idx, grade ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isDropdownOpen = false
                                        onSelectGrade(grade)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = grade,
                                    fontSize = 14.5.sp,
                                    fontWeight = if (selectedGrade == grade) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedGrade == grade) SlateBluePrimary else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = SlateBluePrimary.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (idx < filteredGrades.lastIndex) {
                                HorizontalDivider(color = if (isDark) DarkGlassBorder else Color(0xFFF1F5F9))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Organized visual chips for one-tap instant selection
            groupedGrades.forEach { (groupName, itemsInGroup) ->
                Text(
                    text = groupName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    itemsInGroup.forEach { grade ->
                        val isSelected = selectedGrade == grade
                        Surface(
                            onClick = { onSelectGrade(grade) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) SlateBluePrimary
                            else if (isDark) Color(0xFF1E293B) else Color.White,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) SlateBluePrimary else (if (isDark) DarkGlassBorder else SlateBluePrimary.copy(alpha = 0.18f))
                            ),
                            shadowElevation = if (isSelected) 4.dp else if (isDark) 0.dp else 2.dp,
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("chip_grade_$grade")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = grade,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary)
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun StepCitySlide(
    firstName: String,
    grade: String,
    selectedCity: String,
    searchQuery: String,
    customSchools: Map<String, List<String>>,
    isDark: Boolean,
    onSearchChanged: (String) -> Unit,
    onSelectCity: (String) -> Unit
) {
    val matchingCities = remember(searchQuery, customSchools) {
        SchoolDirectory.searchCities(searchQuery, customSchools)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "$firstName • $grade",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = SlateBluePrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Dans quelle ville êtes-vous ?",
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Black,
            color = if (isDark) DarkTextPrimary else LightTextPrimary
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChanged,
            placeholder = { Text("Ex : Koudougou") },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = SlateBluePrimary)
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChanged("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Effacer")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = wizardFieldColors(isDark),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("input_signup_city_search")
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (searchQuery.trim().isNotBlank() && matchingCities.none { it.equals(searchQuery.trim(), ignoreCase = true) }) {
                val customCity = searchQuery.trim()
                item(key = "custom_city_row") {
                    Surface(
                        onClick = { onSelectCity(customCity) },
                        shape = RoundedCornerShape(14.dp),
                        color = SlateBluePrimary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.LocationCity, contentDescription = null, tint = SlateBluePrimary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Utiliser « $customCity »",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateBluePrimary
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = SlateBluePrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            items(matchingCities, key = { it }) { city ->
                val isSelected = selectedCity == city
                Surface(
                    onClick = { onSelectCity(city) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) SlateBluePrimary.copy(alpha = 0.16f)
                    else if (isDark) Color(0xFF1E293B) else Color.White,
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) SlateBluePrimary else (if (isDark) DarkGlassBorder else SlateBluePrimary.copy(alpha = 0.18f))
                    ),
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("city_item_$city")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.LocationCity,
                                contentDescription = null,
                                tint = if (isSelected) SlateBluePrimary else (if (isDark) DarkTextSecondary else LightTextSecondary),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = city,
                                fontSize = 14.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = if (isSelected) SlateBluePrimary else (if (isDark) DarkTextTertiary else LightTextTertiary),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepSchoolSlide(
    city: String,
    schoolInput: String,
    customSchools: Map<String, List<String>>,
    hiddenBuiltInSchools: Map<String, List<String>>,
    isDark: Boolean,
    errorMessage: String?,
    onSchoolInputChanged: (String) -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onContinueFreeText: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(220)
        runCatching { focusRequester.requestFocus() }
    }

    // Strict filtering strictly to establishments in the chosen city!
    // Suggestions are only computed and displayed when user starts typing
    val suggestions = remember(schoolInput, city, customSchools, hiddenBuiltInSchools) {
        if (schoolInput.trim().isBlank()) {
            emptyList()
        } else {
            SchoolDirectory.searchSchools(
                query = schoolInput,
                city = city,
                strictCity = true,
                customMap = customSchools,
                hiddenMap = hiddenBuiltInSchools
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SlateBluePrimary.copy(alpha = if (isDark) 0.18f else 0.10f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.LocationCity, contentDescription = null, tint = SlateBluePrimary, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = city,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) SkyBlueLight else SlateBluePrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Quel est votre établissement ?",
            fontSize = 25.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Black,
            color = if (isDark) DarkTextPrimary else LightTextPrimary
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = schoolInput,
                onValueChange = onSchoolInputChanged,
                placeholder = { Text("Ex : LPRK") },
                leadingIcon = {
                    Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary)
                },
                trailingIcon = {
                    if (schoolInput.isNotEmpty()) {
                        IconButton(onClick = { onSchoolInputChanged("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Effacer")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { onContinueFreeText() }),
                shape = RoundedCornerShape(16.dp),
                colors = wizardFieldColors(isDark),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("input_signup_school")
            )

            val ready = schoolInput.trim().isNotBlank()
            Surface(
                onClick = onContinueFreeText,
                shape = CircleShape,
                color = if (ready) SlateBluePrimary else (if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                modifier = Modifier
                    .size(50.dp)
                    .testTag("btn_signup_school_next")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Continuer avec cet établissement",
                        tint = if (ready) Color.White else (if (isDark) DarkTextTertiary else LightTextTertiary),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        WizardErrorBanner(errorMessage = errorMessage)

        Spacer(modifier = Modifier.height(14.dp))

        if (suggestions.isNotEmpty()) {
            val isSearching = schoolInput.trim().isNotBlank()
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(suggestions.take(12).size, key = { idx -> suggestions[idx] }) { index ->
                    val school = suggestions[index]
                    val sigle = SchoolDirectory.extractSigle(school)
                    val isTopMatch = isSearching && index == 0
                    Surface(
                        onClick = { onSelectSuggestion(school) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isTopMatch) {
                            if (isDark) SlateBluePrimary.copy(alpha = 0.20f) else Color(0xFFEFF6FF)
                        } else if (isDark) {
                            Color(0xFF1E293B)
                        } else {
                            Color.White
                        },
                        border = BorderStroke(
                            width = if (isTopMatch) 1.5.dp else 1.dp,
                            color = if (isTopMatch) SlateBluePrimary.copy(alpha = 0.65f)
                            else if (isDark) DarkGlassBorder
                            else SlateBluePrimary.copy(alpha = 0.18f)
                        ),
                        shadowElevation = if (isDark) 0.dp else 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("school_suggestion_$index")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Filled.Apartment,
                                    contentDescription = null,
                                    tint = SlateBluePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = school,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isTopMatch) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (sigle.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isTopMatch) SlateBluePrimary else SlateBluePrimary.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = sigle,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTopMatch) Color.White else SlateBluePrimary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = if (isTopMatch) SlateBluePrimary else (if (isDark) DarkTextTertiary else LightTextTertiary),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else if (schoolInput.trim().isNotBlank()) {
            val cleanCustom = schoolInput.trim()
            Surface(
                onClick = onContinueFreeText,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp),
                color = SlateBluePrimary.copy(alpha = if (isDark) 0.16f else 0.08f),
                border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Apartment, contentDescription = null, tint = SlateBluePrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = cleanCustom,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = SlateBluePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepPasswordSlide(
    firstName: String,
    grade: String,
    city: String,
    school: String,
    password: String,
    passwordVisible: Boolean,
    isOnline: Boolean,
    isSubmitting: Boolean,
    isDark: Boolean,
    errorMessage: String?,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisible: () -> Unit,
    onSubmit: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(220)
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Dernière étape, $firstName",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = SlateBluePrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "Créez votre mot de passe",
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Black,
            color = if (isDark) DarkTextPrimary else LightTextPrimary
        )

        if (!isOnline) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = BibliobfRed.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.WifiOff, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Activez vos données ou le Wi-Fi pour finaliser votre inscription.",
                        fontSize = 12.sp,
                        color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChanged,
                placeholder = { Text("Au moins 4 caractères") },
                leadingIcon = {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = SlateBluePrimary)
                },
                trailingIcon = {
                    IconButton(onClick = onTogglePasswordVisible) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = "Afficher le mot de passe"
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                shape = RoundedCornerShape(16.dp),
                colors = wizardFieldColors(isDark),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .testTag("input_signup_password")
            )

            val ready = password.trim().length >= 4 && !isSubmitting
            Surface(
                onClick = { if (!isSubmitting) onSubmit() },
                shape = CircleShape,
                color = if (ready) BibliobfGreen else (if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                modifier = Modifier
                    .size(50.dp)
                    .testTag("btn_signup_submit")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Terminer l'inscription",
                            tint = if (ready) Color.White else (if (isDark) DarkTextTertiary else LightTextTertiary),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        WizardErrorBanner(errorMessage = errorMessage)
    }
}

@Composable
private fun WizardErrorBanner(errorMessage: String?) {
    AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            shape = RoundedCornerShape(12.dp),
            color = BibliobfRed.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, BibliobfRed.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = BibliobfRed, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = errorMessage ?: "",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = BibliobfRed
                )
            }
        }
    }
}

/**
 * Animated summary assembly screen that brings together Name, Class, City, and School
 * into a unified BiblioBF student card before transitioning smoothly into Home.
 */
@Composable
private fun ProfileAssemblyCelebration(
    user: UserEntity,
    firstName: String,
    isDark: Boolean,
    onAnimationFinished: () -> Unit
) {
    val cardScale = remember { Animatable(0.86f) }
    val cardAlpha = remember { Animatable(0f) }
    var piecesAssembled by remember { mutableStateOf(false) }
    var showVerifiedBadge by remember { mutableStateOf(false) }

    LaunchedEffect(user.id) {
        launch {
            cardAlpha.animateTo(1f, tween(320))
        }
        launch {
            cardScale.animateTo(
                1f,
                spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        delay(120)
        piecesAssembled = true
        delay(550)
        showVerifiedBadge = true
        delay(1300)
        onAnimationFinished()
    }

    val bg = if (isDark) {
        Brush.verticalGradient(listOf(Color(0xFF071124), Color(0xFF0F172A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFE0F2FE), Color(0xFFF8FAFC), Color.White))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
            .testTag("signup_assembly_animation"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .scale(cardScale.value)
                .alpha(cardAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = showVerifiedBadge,
                enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 280f)) + fadeIn(tween(240))
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(BibliobfGreen, Color(0xFF059669)))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = "Profil prêt",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Bienvenue, $firstName !",
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Votre espace scolaire se prépare...",
                fontSize = 13.5.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = if (isDark) Color(0xFF1E293B) else Color.White,
                border = BorderStroke(1.5.dp, SlateBluePrimary.copy(alpha = 0.35f)),
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AssemblingInfoTile(
                        visible = piecesAssembled,
                        delayMillis = 0,
                        fromLeft = true,
                        icon = Icons.Filled.Person,
                        label = "Élève",
                        value = user.fullName,
                        accent = SlateBluePrimary,
                        isDark = isDark
                    )
                    AssemblingInfoTile(
                        visible = piecesAssembled,
                        delayMillis = 120,
                        fromLeft = false,
                        icon = Icons.Filled.School,
                        label = "Classe",
                        value = user.gradeLevel,
                        accent = ElectricBlueGlow,
                        isDark = isDark
                    )
                    AssemblingInfoTile(
                        visible = piecesAssembled,
                        delayMillis = 240,
                        fromLeft = true,
                        icon = Icons.Filled.LocationCity,
                        label = "Ville",
                        value = user.city,
                        accent = BibliobfCyan,
                        isDark = isDark
                    )
                    AssemblingInfoTile(
                        visible = piecesAssembled,
                        delayMillis = 360,
                        fromLeft = false,
                        icon = Icons.Filled.Apartment,
                        label = "Établissement",
                        value = user.schoolName,
                        accent = BibliobfPurple,
                        isDark = isDark
                    )
                }
            }
        }
    }
}

@Composable
private fun AssemblingInfoTile(
    visible: Boolean,
    delayMillis: Int,
    fromLeft: Boolean,
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    isDark: Boolean
) {
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 420, delayMillis = delayMillis, easing = FastOutSlowInEasing),
        label = "assemble_$label"
    )
    val xOffset = if (fromLeft) ((-48) * (1f - progress)).roundToInt() else (48 * (1f - progress)).roundToInt()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(x = xOffset, y = 0) }
            .alpha(progress),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (isDark) 0.14f else 0.08f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = value,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
