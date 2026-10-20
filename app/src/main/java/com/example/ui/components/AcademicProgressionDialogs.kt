package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.*
import com.example.util.PromotionOption
import com.example.util.PromotionProposal
import com.example.util.WelcomeBackSummary

/**
 * Beautiful, clean modal popup shown when the student returns to the app
 * after a period of absence (3+ days), presenting new documents added for their grade.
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
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(
                    BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                    RoundedCornerShape(24.dp)
                )
                .testTag("dialog_welcome_back"),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header badge icon
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color(0xFF1E293B) else SkyBlueContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoStories,
                        contentDescription = null,
                        tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Bon retour parmi nous !",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Ravi de te revoir, $studentName ! Ta réussite scolaire commence par ta détermination.",
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Dynamic personalized motivational phrase tailored strictly to class & revision series
                val motivationalData = remember(userGrade, userSeries, streakDays) {
                    val cleanGrade = userGrade.trim()
                    val series = (userSeries ?: "").trim().uppercase()

                    when {
                        // Terminale / BAC
                        cleanGrade.contains("Terminale", ignoreCase = true) || cleanGrade.contains("BAC", ignoreCase = true) -> {
                            when {
                                series.contains("A") || series.contains("LITT") -> Pair(
                                    "Objectif BAC Série A : L'art des lettres et de l'esprit 🎓",
                                    "La précision de tes analyses en Français et Philosophie fera toute la différence au Baccalauréat. Révise avec passion et méthode !"
                                )
                                series.contains("D") || series.contains("SCIENTIFIQUE D") -> Pair(
                                    "Objectif BAC Série D : La rigueur scientifique en action 🔬",
                                    "Chaque théorème de maths et schéma de SVT maîtrisé te rapproche de ta mention. La constance est ta plus grande force !"
                                )
                                series.contains("C") || series.contains("SCIENTIFIQUE C") -> Pair(
                                    "Objectif BAC Série C : L'élite des sciences et mathématiques 📐",
                                    "Résous, démontre et affine ta logique. L'excellence au BAC se construit pas à pas dans le calme et la concentration !"
                                )
                                series.contains("F") || series.contains("G") || series.contains("TECH") -> Pair(
                                    "Objectif Bac Technique : L'expertise professionnelle",
                                    "Ton savoir-faire technique est précieux pour le Burkina Faso. Chaque calcul et schéma maîtrisé prépare ta victoire à l'examen !"
                                )
                                else -> Pair(
                                    "Cap vers le Baccalauréat !",
                                    "La régularité d'aujourd'hui fait la mention de demain. Révise avec confiance et persévérance pour décrocher ton examen avec brio !"
                                )
                            }
                        }
                        // 3e / BEPC
                        cleanGrade.contains("3e", ignoreCase = true) || cleanGrade.contains("BEPC", ignoreCase = true) -> Pair(
                            "En route pour le BEPC !",
                            "La 3e est l'année de toutes les victoires. Chaque sujet type révisé transforme l'effort en réussite assurée. Tu as tout pour briller !"
                        )
                        // Séries Techniques / Professionnelles
                        cleanGrade.contains("BEP", ignoreCase = true) || cleanGrade.contains("CAP", ignoreCase = true) -> Pair(
                            "L'excellence technique se forge chaque jour !",
                            "Chaque notion maîtrisée et chaque exercice résolu construisent ta future expertise professionnelle. Fonce avec confiance !"
                        )
                        // Secondes et Premières
                        cleanGrade.contains("1ère", ignoreCase = true) || cleanGrade.contains("1ere", ignoreCase = true) -> Pair(
                            "En Première, chaque notion consolide ton futur BAC !",
                            "Tu construis les fondations solides de ton cycle terminal. Approfondis tes leçons avec sérénité et régularité."
                        )
                        cleanGrade.contains("2nde", ignoreCase = true) || cleanGrade.contains("2nde", ignoreCase = true) -> Pair(
                            "Bienvenue dans le cycle secondaire supérieur !",
                            "Développe de bonnes méthodes de travail dès la Seconde pour réussir facilement toutes tes futures évaluations."
                        )
                        // Collège (6e, 5e, 4e)
                        else -> Pair(
                            "Chaque jour est une opportunité d'apprendre !",
                            "Le savoir est une force qui grandit à chaque révision. Prends quelques minutes aujourd'hui pour progresser sereinement en $cleanGrade !"
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0F9FF),
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0x330284C7) else Color(0x220284C7)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = motivationalData.first,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = motivationalData.second,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Actions
                Button(
                    onClick = {
                        onDismiss()
                        onExploreNewDocs()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_welcome_explore_docs"),
                    colors = ButtonDefaults.buttonColors(containerColor = AcademicBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Commencer à réviser",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("btn_welcome_continue"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Reprendre mes révisions",
                        fontSize = 13.5.sp,
                        color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Beautiful, non-intrusive modal dialog shown at the start of a new academic year (Burkina Faso),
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
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 450.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(
                    BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD)),
                    RoundedCornerShape(24.dp)
                )
                .testTag("dialog_academic_promotion"),
            shape = RoundedCornerShape(24.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SlateBluePrimary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, SlateBluePrimary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.School,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Rentrée scolaire ${proposal.academicYearLabel}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateBluePrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Passage en classe supérieure",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Une nouvelle année scolaire commence. Félicitations pour tes progrès scolaires !",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Progression visualization card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isDark) Color(0xFF1E293B) else Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Current Grade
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
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) Color.White else LightTextPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        // Arrow
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = SlateBluePrimary,
                            modifier = Modifier.size(22.dp)
                        )

                        // Next Grade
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
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Branching / Series alternatives if any (e.g. 3e -> 2nde A vs 2nde C, 2nde C -> 1ère D vs 1ère C)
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

                Spacer(modifier = Modifier.height(20.dp))

                // Actions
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
                        color = Color.White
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
                            text = "J'ai redoublé / Autre classe",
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
