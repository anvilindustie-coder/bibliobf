package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DocumentRequestEntity
import com.example.data.model.SecretQuestionCatalog
import com.example.ui.theme.*
import com.example.util.PromotionProposal
import com.example.util.WelcomeBackSummary
import kotlinx.coroutines.launch

/**
 * Clean top-banner modal dialog matching the CompositionPeriodAdDialog visual model,
 * shown on the 2nd app launch after sign-up to configure password recovery.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretQuestionSetupDialog(
    onSave: suspend (question: String, answer: String) -> Result<Unit>,
    onPostpone: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    var selectedQuestion by remember { mutableStateOf(SecretQuestionCatalog.PREDEFINED_QUESTIONS.first()) }
    var answerInput by remember { mutableStateOf("") }
    var isDropdownExpanded by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isSaving) onPostpone() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .wrapContentHeight()
                .padding(vertical = 16.dp)
                .testTag("dialog_secret_question_setup"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF0F172A) else Color.White
            ),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Top banner header matching CompositionPeriodAdDialog model
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF1E40AF), Color(0xFF0F172A))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Security,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFFBBF24)
                                ) {
                                    Text(
                                        text = "PROTECTION DU COMPTE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Question secrète",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = { if (!isSaving) onPostpone() },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                                .testTag("btn_secret_setup_close")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fermer",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Configurez une information de récupération pour pouvoir retrouver et réinitialiser votre mot de passe si vous l'oubliez un jour.",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0F9FF),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ExposedDropdownMenuBox(
                                expanded = isDropdownExpanded,
                                onExpandedChange = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    isDropdownExpanded = !isDropdownExpanded
                                }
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
                                        .testTag("dropdown_secret_setup_question"),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = AcademicBluePrimary,
                                        focusedLabelColor = AcademicBluePrimary
                                    )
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
                                value = answerInput,
                                onValueChange = {
                                    answerInput = it
                                    errorMsg = null
                                },
                                label = { Text("Votre réponse secrète") },
                                placeholder = { Text("Ex : École primaire du Centre") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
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
                                    .testTag("input_secret_setup_answer"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AcademicBluePrimary,
                                    focusedLabelColor = AcademicBluePrimary
                                )
                            )

                            if (errorMsg != null) {
                                Text(
                                    text = errorMsg ?: "",
                                    fontSize = 12.sp,
                                    color = BibliobfRed,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (!isSaving) onPostpone() },
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_secret_setup_later"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
                        ) {
                            Text(
                                text = "Plus tard",
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                val cleanAnswer = answerInput.trim()
                                if (cleanAnswer.length < 2) {
                                    errorMsg = "Entrez une réponse d'au moins 2 caractères."
                                    return@Button
                                }
                                isSaving = true
                                errorMsg = null
                                scope.launch {
                                    val res = onSave(selectedQuestion, cleanAnswer)
                                    isSaving = false
                                    if (res.isFailure) {
                                        errorMsg = res.exceptionOrNull()?.message
                                            ?: "Impossible d'enregistrer pour le moment."
                                    }
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_secret_setup_save"),
                            colors = ButtonDefaults.buttonColors(containerColor = AcademicBluePrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = "Enregistrer",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Beautiful, clean top-banner modal popup shown when the student returns to the app
 * after a period of absence (3+ days), styled cleanly after CompositionPeriodAdDialog.
 */
@Composable
fun WelcomeBackDialog(
    studentName: String,
    userGrade: String,
    summary: WelcomeBackSummary,
    streakDays: Int = 0,
    userSeries: String? = null,
    onDismiss: () -> Unit,
    onExploreNewDocs: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .wrapContentHeight()
                .padding(vertical = 16.dp)
                .testTag("dialog_welcome_back"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF0F172A) else Color.White
            ),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF1D4ED8), Color(0xFF0F172A))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoStories,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF38BDF8)
                                ) {
                                    Text(
                                        text = "BON RETOUR",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Ravi de te revoir !",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fermer",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Content de te retrouver, $studentName ! Ta réussite scolaire commence par ta détermination.",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )

                    val motivationalData = remember(userGrade, userSeries, streakDays) {
                        val cleanGrade = userGrade.trim()
                        val series = (userSeries ?: "").trim().uppercase()

                        when {
                            cleanGrade.contains("Terminale", ignoreCase = true) || cleanGrade.contains("BAC", ignoreCase = true) -> {
                                when {
                                    series.contains("A") || series.contains("LITT") -> Pair(
                                        "Objectif BAC Série A : L'art des lettres et de l'esprit",
                                        "La précision de tes analyses en Français et Philosophie fera toute la différence au Baccalauréat. Révise avec passion et méthode !"
                                    )
                                    series.contains("D") || series.contains("SCIENTIFIQUE D") -> Pair(
                                        "Objectif BAC Série D : La rigueur scientifique en action",
                                        "Chaque théorème de maths et schéma de SVT maîtrisé te rapproche de ta mention. La constance est ta plus grande force !"
                                    )
                                    series.contains("C") || series.contains("SCIENTIFIQUE C") -> Pair(
                                        "Objectif BAC Série C : L'élite des sciences et mathématiques",
                                        "Résous, démontre et affine ta logique. L'excellence au BAC se construit pas à pas dans le calme et la concentration !"
                                    )
                                    series.contains("F") || series.contains("G") || series.contains("TECH") -> Pair(
                                        "Objectif Bac Technique : L'expertise professionnelle",
                                        "Ton savoir-faire technique est précieux pour le Burkina Faso. Chaque calcul et schéma maîtrisé prépare ta victoire à l'examen !"
                                    )
                                    else -> Pair(
                                        "Cap vers le Baccalauréat !",
                                        "La régularité d'aujourd'hui fait la mention de demain. Révise avec confiance et persévérance pour décrocher ton examen !"
                                    )
                                }
                            }
                            cleanGrade.contains("3e", ignoreCase = true) || cleanGrade.contains("BEPC", ignoreCase = true) -> Pair(
                                "En route pour le BEPC !",
                                "La 3e est l'année de toutes les victoires. Chaque sujet type révisé transforme l'effort en réussite assurée."
                            )
                            cleanGrade.contains("BEP", ignoreCase = true) || cleanGrade.contains("CAP", ignoreCase = true) -> Pair(
                                "L'excellence technique se forge chaque jour !",
                                "Chaque notion maîtrisée et chaque exercice pratique résolu construisent ta future expertise professionnelle. Fonce avec confiance !"
                            )
                            cleanGrade.contains("1ère", ignoreCase = true) || cleanGrade.contains("1ere", ignoreCase = true) -> Pair(
                                "En Première, chaque notion consolide ton futur BAC !",
                                "Tu construis les fondations solides de ton cycle terminal. Approfondis tes leçons avec sérénité et régularité."
                            )
                            cleanGrade.contains("2nde", ignoreCase = true) -> Pair(
                                "Bienvenue dans le cycle secondaire supérieur !",
                                "Développe de bonnes méthodes de travail dès la Seconde pour réussir facilement toutes tes futures évaluations."
                            )
                            else -> Pair(
                                "Chaque jour est une opportunité d'apprendre !",
                                "Le savoir est une force qui grandit à chaque révision. Prends quelques minutes aujourd'hui pour progresser sereinement en $cleanGrade !"
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0F9FF),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(AcademicBluePrimary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = motivationalData.first,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = motivationalData.second,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_welcome_continue"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
                        ) {
                            Text(
                                text = "Fermer",
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = {
                                onDismiss()
                                onExploreNewDocs()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_welcome_explore_docs"),
                            colors = ButtonDefaults.buttonColors(containerColor = AcademicBluePrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Réviser",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean top-banner modal dialog shown when a requested document becomes available,
 * following the exact CompositionPeriodAdDialog design language.
 */
@Composable
fun FulfilledDocumentDialog(
    request: DocumentRequestEntity,
    onConsult: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .wrapContentHeight()
                .padding(vertical = 16.dp)
                .testTag("dialog_fulfilled_document"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF0F172A) else Color.White
            ),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF047857), Color(0xFF065F46), Color(0xFF0F172A))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF34D399)
                                ) {
                                    Text(
                                        text = "DEMANDE EXAUCÉE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF064E3B),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Document disponible !",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fermer",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Bonne nouvelle ! Le document que vous aviez demandé est maintenant disponible dans la bibliothèque :",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0FDF4),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = if (isDark) Color(0xFF34D399) else Color(0xFF059669),
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = request.fulfilledDocTitle ?: request.queryTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Prêt pour consultation et révision",
                                    fontSize = 11.5.sp,
                                    color = if (isDark) Color(0xFF4ADE80) else Color(0xFF059669),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_fulfilled_doc_later"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder)
                        ) {
                            Text(
                                text = "Plus tard",
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = onConsult,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_fulfilled_doc_open"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Consulter",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean top-banner modal dialog shown at the start of a new academic year (Burkina Faso),
 * proposing promotion to the next grade with 1-click confirmation or quick adjustments.
 */
@Composable
fun AcademicPromotionDialog(
    proposal: PromotionProposal,
    onConfirm: (selectedGrade: String, selectedSeries: String) -> Unit,
    onModifyManually: () -> Unit,
    onDismissLater: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    var selectedGrade by remember { mutableStateOf(proposal.proposedGrade) }
    var selectedSeries by remember { mutableStateOf(proposal.proposedSeries) }

    Dialog(
        onDismissRequest = onDismissLater,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 450.dp)
                .wrapContentHeight()
                .padding(vertical = 16.dp)
                .testTag("dialog_academic_promotion"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF0F172A) else Color.White
            ),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF1E3A8A), Color(0xFF1D4ED8), Color(0xFF0F172A))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.School,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFFBBF24)
                                ) {
                                    Text(
                                        text = "RENTRÉE ${proposal.academicYearLabel}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF0F172A),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Passage en classe supérieure",
                                    fontSize = 16.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissLater,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fermer",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Une nouvelle année scolaire commence. Félicitations pour tes progrès !",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Classe précédente",
                                    fontSize = 11.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                                ) {
                                    Text(
                                        text = proposal.currentGrade,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else LightTextPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = SlateBluePrimary,
                                modifier = Modifier.size(22.dp)
                            )

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Nouvelle classe",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateBluePrimary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SlateBluePrimary
                                ) {
                                    Text(
                                        text = selectedGrade,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (proposal.alternatives.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Choisis ton orientation :",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            modifier = Modifier.align(Alignment.Start)
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            proposal.alternatives.forEach { opt ->
                                val isChosen = selectedGrade == opt.grade
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isChosen) SlateBluePrimary.copy(alpha = 0.15f) else (if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)),
                                    border = BorderStroke(
                                        1.2.dp,
                                        if (isChosen) SlateBluePrimary else (if (isDark) DarkGlassBorder else Color(0xFFE2E8F0))
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            selectedGrade = opt.grade
                                            selectedSeries = opt.series
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isChosen,
                                            onClick = {
                                                selectedGrade = opt.grade
                                                selectedSeries = opt.series
                                            },
                                            colors = RadioButtonDefaults.colors(selectedColor = SlateBluePrimary)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Text(
                                                text = opt.label,
                                                fontSize = 13.sp,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                                            )
                                            Text(
                                                text = opt.series,
                                                fontSize = 11.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = { onConfirm(selectedGrade, selectedSeries) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_confirm_promotion"),
                        colors = ButtonDefaults.buttonColors(containerColor = SlateBluePrimary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Confirmer mon passage en $selectedGrade",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(
                            onClick = onModifyManually,
                            modifier = Modifier.testTag("btn_modify_grade_manually")
                        ) {
                            Text(
                                text = "Autre classe",
                                fontSize = 12.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }

                        TextButton(
                            onClick = onDismissLater,
                            modifier = Modifier.testTag("btn_dismiss_promotion_later")
                        ) {
                            Text(
                                text = "Plus tard",
                                fontSize = 12.sp,
                                color = SlateBluePrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
