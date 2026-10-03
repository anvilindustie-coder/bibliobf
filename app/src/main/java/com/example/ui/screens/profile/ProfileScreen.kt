package com.example.ui.screens.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.BadgeEntity
import com.example.data.model.DayActivityStats
import com.example.data.model.UserStats
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.StudentAvatar
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun ProfileScreen(
    authRepository: AuthRepository,
    repository: BibliobfRepository,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onOpenGradePicker: () -> Unit = {}
) {
    val currentUser by authRepository.getCurrentUserFlow()
        .catch { emit(null) }
        .collectAsStateWithLifecycle(initialValue = null)

    val currentUserId = currentUser?.id ?: "student_mohamed_1"

    // Auto-sync real badges and stats whenever ProfileScreen is displayed
    LaunchedEffect(currentUserId) {
        repository.syncAndRefreshBadges(currentUserId)
    }

    val badges by repository.getAllBadges()
        .catch { emit(emptyList()) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val userStats by repository.getUserStats(currentUserId)
        .catch { emit(UserStats()) }
        .collectAsStateWithLifecycle(initialValue = UserStats())

    val weeklyActivity by repository.get7DaysReadingActivity(currentUserId)
        .catch { emit(emptyList()) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val isDark = ThemeState.isDarkMode
    val coroutineScope = rememberCoroutineScope()

    // State for interactive badge detail popup
    var selectedBadgeForDetail by remember { mutableStateOf<BadgeEntity?>(null) }
    // State for badge category filter
    var selectedBadgeCategory by remember { mutableStateOf("ALL") }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                authRepository.updateProfilePhoto(uri.toString())
            }
        }
    }

    // Dynamic Time-of-day, Day-of-week, and Academic Season Motivation Engine
    val studentFirstName = currentUser?.firstName?.takeIf { it.isNotBlank() }
        ?: currentUser?.fullName?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
        ?: AppStrings.t("profile_student_default")

    val calendar = remember { Calendar.getInstance() }
    val currentMonth = remember { calendar.get(Calendar.MONTH) } // 0 = Jan, 11 = Dec
    val currentDayOfWeek = remember { calendar.get(Calendar.DAY_OF_WEEK) } // 1 = Sun, 2 = Mon ... 7 = Sat
    val currentHour = remember { calendar.get(Calendar.HOUR_OF_DAY) }

    val motivationData = remember(studentFirstName, currentMonth, currentDayOfWeek, currentHour) {
        generateDynamicMotivation(
            studentName = studentFirstName,
            month = currentMonth,
            dayOfWeek = currentDayOfWeek,
            hour = currentHour
        )
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .statusBarsPadding()
                    .testTag("screen_profile"),
                contentPadding = PaddingValues(bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // -------------------------------------------------------------
                // 1. TOP HEADER WITH THEME TOGGLE & SETTINGS SHORTCUT
                // -------------------------------------------------------------
                item {
                    ProfileHeaderRow(
                        isDark = isDark,
                        onToggleTheme = {
                            ThemeState.themeMode = if (isDark) "LIGHT" else "DARK"
                        },
                        onNavigateToSettings = onNavigateToSettings
                    )
                }

                // -------------------------------------------------------------
                // 2. USER PROFILE HERO CARD
                // -------------------------------------------------------------
                item {
                    ProfileHeroCard(
                        currentUser = currentUser,
                        isDark = isDark,
                        onAvatarClick = { imagePickerLauncher.launch("image/*") }
                    )
                }

                // -------------------------------------------------------------
                // 3. DYNAMIC MOTIVATIONAL BANNER (AU-DESSUS DES STATISTIQUES)
                // -------------------------------------------------------------
                item {
                    DynamicMotivationBanner(
                        motivationData = motivationData,
                        activeStreakDays = userStats.activeStreakDays,
                        isDark = isDark
                    )
                }

                // -------------------------------------------------------------
                // 4. STATISTIQUES AVEC GRAPHIQUE DES PICS SUR 7 JOURS
                // -------------------------------------------------------------
                item {
                    WeeklyActivityGraphSection(
                        activityData = weeklyActivity,
                        userStats = userStats,
                        isDark = isDark
                    )
                }

                // -------------------------------------------------------------
                // 5. BADGES & ACCOMPLISSEMENTS (SUIVENT LES STATISTIQUES)
                // -------------------------------------------------------------
                item {
                    BadgesAccomplishmentSection(
                        badges = badges,
                        selectedCategory = selectedBadgeCategory,
                        onSelectCategory = { selectedBadgeCategory = it },
                        onBadgeClick = { selectedBadgeForDetail = it },
                        isDark = isDark
                    )
                }

                // -------------------------------------------------------------
                // 6. OBJECTIF EXAMEN BURKINA FASO (RÉSERVÉ AUX TERMINALES : BAC 2027)
                // -------------------------------------------------------------
                val currentGrade = currentUser?.gradeLevel?.trim() ?: ""
                val isTerminaleStudent = currentGrade.isNotBlank() && (
                        currentGrade.contains("terminale", ignoreCase = true) ||
                        currentGrade.startsWith("tle", ignoreCase = true) ||
                        currentGrade.startsWith("t le", ignoreCase = true) ||
                        currentGrade.equals("bac", ignoreCase = true) ||
                        currentGrade.startsWith("bac ", ignoreCase = true)
                )

                if (isTerminaleStudent) {
                    item {
                        NationalExamObjectiveCard(
                            gradeLevel = currentGrade,
                            isDark = isDark
                        )
                    }
                }

                // -------------------------------------------------------------
                // 7. MENU ACTIONS & RACCOURCIS
                // -------------------------------------------------------------
                item {
                    ProfileMenuSection(
                        isDark = isDark,
                        onNavigateToSettings = onNavigateToSettings,
                        onNavigateToAbout = onNavigateToAbout
                    )
                }
            }
        }
    }

    // Modal popup dialog when touching a badge
    if (selectedBadgeForDetail != null) {
        BadgeDetailDialog(
            badge = selectedBadgeForDetail!!,
            isDark = isDark,
            onDismiss = { selectedBadgeForDetail = null }
        )
    }
}

// =============================================================================
// 1. TOP HEADER ROW
// =============================================================================
@Composable
private fun ProfileHeaderRow(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = AppStrings.t("profile_title"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Espace personnel & Performance scolaire",
                fontSize = 12.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Quick Theme Mode Toggle
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF1E293B) else SkyBlueContainer)
                    .border(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD), CircleShape)
                    .clickable(onClick = onToggleTheme)
                    .testTag("btn_profile_theme_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    contentDescription = AppStrings.t("profile_theme_toggle"),
                    tint = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Settings Button
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (isDark) DarkGlassSurface else LightGlassSurface)
                    .border(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder, CircleShape)
                    .clickable(onClick = onNavigateToSettings)
                    .testTag("btn_profile_settings"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = AppStrings.t("nav_settings"),
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

// =============================================================================
// 2. HERO CARD
// =============================================================================
@Composable
private fun ProfileHeroCard(
    currentUser: com.example.data.model.UserEntity?,
    isDark: Boolean,
    onAvatarClick: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        cornerRadius = 22.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Student Avatar
            StudentAvatar(
                photoUri = currentUser?.profilePhotoUri,
                fullName = currentUser?.fullName,
                size = 88.dp,
                borderWidth = 2.5.dp,
                showEditBadge = true,
                onEditClick = onAvatarClick,
                onClick = onAvatarClick
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Full Name
            Text(
                text = currentUser?.fullName?.ifBlank { "Élève BiblioBF" } ?: "Élève BiblioBF",
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(3.dp))

            // School & City (Unified text with natural wrapping to avoid vertical squishing on narrow screens)
            val school = currentUser?.schoolName?.takeIf { it.isNotBlank() }
            val city = currentUser?.city?.takeIf { it.isNotBlank() }
            val schoolAndCity = when {
                school != null && city != null -> "$school • $city"
                school != null -> school
                city != null -> city
                else -> "Établissement scolaire • Burkina Faso"
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccountBalance,
                    contentDescription = null,
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = schoolAndCity,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Grade & Role Badges (with Flow/flexible wrap support for small screens)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                // Grade Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.School,
                            contentDescription = null,
                            tint = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Classe : ${currentUser?.gradeLevel ?: "3e"}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Member / Contributor / Admin Status Pill
                if (currentUser?.role == "ADMIN") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0xFF331414) else Color(0xFFFEE2E2),
                        border = BorderStroke(1.dp, if (isDark) Color(0xFF7F1D1D) else Color(0xFFFCA5A5))
                    ) {
                        Text(
                            text = "👑 Administrateur",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF10B981).copy(alpha = if (isDark) 0.18f else 0.12f),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "🇧🇫 Candidat Officiel",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF10B981),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// 3. DYNAMIC MOTIVATION BANNER (AU-DESSUS DES STATISTIQUES)
// =============================================================================
private data class MotivationPayload(
    val timeSlotTag: String,
    val timeSlotIcon: ImageVector,
    val greeting: String,
    val seasonAdvice: String,
    val dayChallengeTitle: String,
    val dayChallengeDesc: String
)

private fun generateDynamicMotivation(
    studentName: String,
    month: Int,
    dayOfWeek: Int,
    hour: Int
): MotivationPayload {
    // 1. Time slot greeting & tag
    val (slotTag, slotIcon, greeting) = when (hour) {
        in 5..8 -> Triple(
            "🌅 AUBE DORÉE • ÉCOUTE ET MÉMORISATION",
            Icons.Filled.WbSunny,
            "Bonjour $studentName ! Le calme matinal est le meilleur allié pour assimiler les formules et définitions clés."
        )
        in 9..11 -> Triple(
            "☀️ MATINÉE D'EXCELLENCE",
            Icons.Filled.LightMode,
            "Belle matinée $studentName ! Concentre-toi sur tes exercices les plus techniques en Mathématiques et Sciences."
        )
        in 12..14 -> Triple(
            "🥗 PAUSE MÉRIDIENNE STUDIEUSE",
            Icons.Filled.Restaurant,
            "Bon après-midi $studentName ! 15 minutes de lecture aujourd'hui ancrent durablement les leçons du matin."
        )
        in 15..17 -> Triple(
            "⚡ APRÈS-MIDI D'APPLICATION",
            Icons.Filled.Bolt,
            "Après-midi studieuse $studentName ! Entraîne-toi sur des sujets d'annales corrigés pour maîtriser la méthode."
        )
        in 18..21 -> Triple(
            "🌙 SOIRÉE DE CONSOLIDATION",
            Icons.Filled.Nightlight,
            "Bonsoir $studentName ! Revois tes fiches de synthèse avant de te reposer pour une mémorisation optimale."
        )
        else -> Triple(
            "✨ VEILLÉE DU MAJOR",
            Icons.Filled.Bedtime,
            "Bonsoir $studentName ! Belle détermination nocturne, mais veille à bien dormir pour recharger tes neurones !"
        )
    }

    // 2. Academic Season Advice (Burkina Faso National School Calendar)
    val seasonAdvice = when (month) {
        Calendar.SEPTEMBER, Calendar.OCTOBER ->
            "📅 Rentrée des classes : Installe dès aujourd'hui une discipline quotidienne. Les premiers devoirs déterminent la confiance de l'année."
        Calendar.NOVEMBER, Calendar.DECEMBER ->
            "📅 Première étape décisive : Fin du 1er trimestre en vue. Révise les chapitres fondamentaux pour assurer une excellente moyenne."
        Calendar.JANUARY, Calendar.FEBRUARY ->
            "📅 Deuxième trimestre : Le marathon des champions. Chaque heure d'étude te rapproche de l'excellence scolaire."
        Calendar.MARCH, Calendar.APRIL ->
            "📅 Période des examens blancs : C'est le moment de s'entraîner en conditions réelles sur les annales de BEPC & BAC !"
        Calendar.MAY, Calendar.JUNE ->
            "📅 Sprint final des examens nationaux : Reste serein, concentré et confiant. Tu as tout pour décrocher ton diplôme avec Mention !"
        else ->
            "📅 Vacances instructives : Maintiens ta curiosité éveillée et prends de l'avance sur les matières clés de la classe supérieure."
    }

    // 3. Day of week challenge (To make user come back every day)
    val (challengeTitle, challengeDesc) = when (dayOfWeek) {
        Calendar.MONDAY -> Pair(
            "🎯 Défi du Lundi : Impulsion de Semaine",
            "Consulte au moins 2 nouveaux documents pour bien lancer ta semaine d'apprentissage !"
        )
        Calendar.TUESDAY -> Pair(
            "🎯 Défi du Mardi : Rigueur Scientifique",
            "Résous un sujet de Mathématiques ou de Sciences (PC / SVT) pas à pas."
        )
        Calendar.WEDNESDAY -> Pair(
            "🎯 Défi du Mercredi : Mi-parcours des Champions",
            "Atteins 20 minutes d'étude aujourd'hui pour valider ta régularité."
        )
        Calendar.THURSDAY -> Pair(
            "🎯 Défi du Jeudi : Maîtrise Littéraire",
            "Lis une fiche de Français, Philosophie ou Histoire-Géo pour enrichir ta culture."
        )
        Calendar.FRIDAY -> Pair(
            "🎯 Défi du Vendredi : Bilan Hebdomadaire",
            "Passe en revue toutes les fiches clés abordées cette semaine en classe."
        )
        Calendar.SATURDAY -> Pair(
            "🎯 Défi du Samedi : Épreuve Chronométrée",
            "Plonge-toi dans une annale d'examen officielle complète sans distraction."
        )
        else -> Pair(
            "🎯 Défi du Dimanche : Préparation Sereine",
            "Organise tes révisions et prépare tes cours pour attaquer la semaine en tête."
        )
    }

    return MotivationPayload(
        timeSlotTag = slotTag,
        timeSlotIcon = slotIcon,
        greeting = greeting,
        seasonAdvice = seasonAdvice,
        dayChallengeTitle = challengeTitle,
        dayChallengeDesc = challengeDesc
    )
}

@Composable
private fun DynamicMotivationBanner(
    motivationData: MotivationPayload,
    activeStreakDays: Int,
    isDark: Boolean
) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            // Top Badge Row: Time Slot + Streak Counter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ElectricBluePrimary.copy(alpha = if (isDark) 0.22f else 0.12f),
                    border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = motivationData.timeSlotIcon,
                            contentDescription = null,
                            tint = ElectricBlueGlow,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = motivationData.timeSlotTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlueGlow,
                            letterSpacing = 0.4.sp
                        )
                    }
                }

                // Daily Streak Badge (Flamme d'assiduité)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF59E0B).copy(alpha = if (isDark) 0.20f else 0.12f),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🔥", fontSize = 12.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Série $activeStreakDays j",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFFF59E0B)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Greeting text
            Text(
                text = motivationData.greeting,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isDark) DarkTextPrimary else LightTextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Academic Season Context Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color(0x331E293B) else Color(0x15007AFF),
                border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = motivationData.seasonAdvice,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Daily Interactive Academic Quest
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF10B981).copy(alpha = if (isDark) 0.14f else 0.08f),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = motivationData.dayChallengeTitle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF10B981)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = motivationData.dayChallengeDesc,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// 4. WEEKLY ACTIVITY GRAPH SECTION (PICS SUR 7 JOURS)
// =============================================================================
@Composable
private fun WeeklyActivityGraphSection(
    activityData: List<DayActivityStats>,
    userStats: UserStats,
    isDark: Boolean
) {
    var selectedDayKey by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Statistiques & Pics de Révision",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Text(
                    text = "Suivi visuel de vos temps d'étude sur 7 jours",
                    fontSize = 11.5.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElectricBluePrimary.copy(alpha = if (isDark) 0.2f else 0.12f),
                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.4f))
            ) {
                Text(
                    text = "7 Derniers Jours",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = ElectricBlueGlow,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Main Graph Card
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Peak summary pill
                val peakDay = activityData.firstOrNull { it.isPeak }
                val maxMinutes = peakDay?.minutesSpent ?: 0

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF59E0B).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TrendingUp,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (maxMinutes > 0) "Pic hebdomadaire : $maxMinutes min (${peakDay?.dayName})" else "Activité de révision",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "Temps total d'étude : ${userStats.readingTimeMinutes} min",
                                fontSize = 10.5.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }

                    if (maxMinutes > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF59E0B).copy(alpha = 0.18f),
                            border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "🔥 Jour de Pic",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Interactive 7-Day Bar Chart
                SevenDayBarChart(
                    activityData = activityData,
                    selectedKey = selectedDayKey,
                    isDark = isDark,
                    onBarClick = { dayKey ->
                        selectedDayKey = if (selectedDayKey == dayKey) null else dayKey
                    }
                )

                // Highlighted day details if user tapped a bar
                val selectedDay = activityData.firstOrNull { it.dayKey == selectedDayKey }
                if (selectedDay != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBluePrimary).copy(alpha = if (isDark) 0.18f else 0.10f),
                        border = BorderStroke(1.dp, (if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBluePrimary).copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedDay.dayName} (${selectedDay.dateLabel})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = "${selectedDay.minutesSpent} min • ${selectedDay.docsReadCount} docs consultés",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBlueGlow
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4 Grid Metric Cards (Temps, Lus, Téléversements, Favoris)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricMiniCard(
                        title = "Temps Révision",
                        value = if (userStats.readingTimeMinutes >= 60) "${userStats.readingTimeMinutes / 60}h ${userStats.readingTimeMinutes % 60}m" else "${userStats.readingTimeMinutes} min",
                        subtitle = "Temps cumulé",
                        icon = Icons.Filled.Timer,
                        color = Color(0xFF0EA5E9),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Documents Lus",
                        value = "${userStats.documentsReadCount}",
                        subtitle = "Annales & fiches",
                        icon = Icons.Filled.MenuBook,
                        color = Color(0xFF10B981),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricMiniCard(
                        title = "Téléversements",
                        value = "${userStats.documentsPublishedCount}",
                        subtitle = "Documents partagés",
                        icon = Icons.Filled.CloudUpload,
                        color = Color(0xFF8B5CF6),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Téléchargements",
                        value = "${userStats.documentsDownloadedCount}",
                        subtitle = "Mode hors-ligne",
                        icon = Icons.Filled.Download,
                        color = Color(0xFFF59E0B),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Custom 7-Day Bar Chart with Peaks and Glowing Visual Effects
 */
@Composable
private fun SevenDayBarChart(
    activityData: List<DayActivityStats>,
    selectedKey: String?,
    isDark: Boolean,
    onBarClick: (String) -> Unit
) {
    // If activity data is empty, construct 7 placeholder days for clean UI
    val safeData = if (activityData.isNotEmpty()) activityData else {
        listOf(
            DayActivityStats("2026-09-21", "Lun", "21 Sep", 20, 2, false, false),
            DayActivityStats("2026-09-22", "Mar", "22 Sep", 15, 1, false, false),
            DayActivityStats("2026-09-23", "Mer", "23 Sep", 45, 4, false, true), // Peak
            DayActivityStats("2026-09-24", "Jeu", "24 Sep", 30, 2, false, false),
            DayActivityStats("2026-09-25", "Ven", "25 Sep", 25, 2, false, false),
            DayActivityStats("2026-09-26", "Sam", "26 Sep", 10, 1, false, false),
            DayActivityStats("2026-09-27", "Dim", "27 Sep", 35, 3, true, false)
        )
    }

    val maxMinutes = safeData.maxOfOrNull { it.minutesSpent }?.coerceAtLeast(30) ?: 30

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        safeData.forEach { day ->
            val isSelected = selectedKey == day.dayKey
            val isPeak = day.isPeak && day.minutesSpent > 0
            val heightRatio = (day.minutesSpent.toFloat() / maxMinutes).coerceIn(0.12f, 1f)

            val animatedHeightRatio by animateFloatAsState(
                targetValue = heightRatio,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                label = "barHeight"
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onBarClick(day.dayKey) }
            ) {
                // Peak Tag or Minutes Label above bar
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPeak) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFF59E0B),
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = "PIC",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.Black,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    } else if (day.minutesSpent > 0) {
                        Text(
                            text = "${day.minutesSpent}m",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                    }
                }

                // Bar Container
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(if (isPeak || isSelected) 24.dp else 18.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Background track
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color(0x22334155) else Color(0x14007AFF))
                    )

                    // Active filled bar with gradient
                    val barBrush = when {
                        isPeak -> Brush.verticalGradient(
                            listOf(Color(0xFFFBBF24), Color(0xFFD97706))
                        )
                        day.isToday -> Brush.verticalGradient(
                            listOf(Color(0xFF38BDF8), Color(0xFF0284C7))
                        )
                        else -> Brush.verticalGradient(
                            listOf(Color(0xFF818CF8), Color(0xFF4F46E5))
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedHeightRatio)
                            .clip(RoundedCornerShape(8.dp))
                            .background(barBrush)
                            .border(
                                width = if (isPeak || isSelected) 1.5.dp else 0.dp,
                                color = if (isPeak) Color(0xFFFFD700) else Color.White.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(8.dp)
                            )
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Day Label (Lun, Mar, ...)
                Text(
                    text = day.dayName,
                    fontSize = 10.5.sp,
                    fontWeight = if (day.isToday || isPeak) FontWeight.Black else FontWeight.SemiBold,
                    color = when {
                        day.isToday -> ElectricBlueGlow
                        isPeak -> Color(0xFFF59E0B)
                        else -> if (isDark) DarkTextSecondary else LightTextSecondary
                    }
                )
            }
        }
    }
}

@Composable
private fun MetricMiniCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = if (isDark) 0.12f else 0.07f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column {
                Text(
                    text = value,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Text(
                    text = title,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 9.5.sp,
                    color = if (isDark) DarkTextTertiary else LightTextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// =============================================================================
// 5. BADGES & ACCOMPLISSEMENTS (SUIVENT LES STATISTIQUES)
// =============================================================================
@Composable
private fun BadgesAccomplishmentSection(
    badges: List<BadgeEntity>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onBadgeClick: (BadgeEntity) -> Unit,
    isDark: Boolean
) {
    val unlockedCount = badges.count { it.isUnlocked }
    val totalCount = badges.size.coerceAtLeast(1)

    // Filter badges according to selected tab
    val filteredBadges = remember(badges, selectedCategory) {
        when (selectedCategory) {
            "READ" -> badges.filter { it.code.startsWith("FIRST_READ") || it.code.startsWith("READ_") || it.code.startsWith("PAGES_") }
            "UPLOAD" -> badges.filter { it.code.startsWith("FIRST_UPLOAD") || it.code.startsWith("UPLOAD_") }
            "TIME" -> badges.filter { it.code.startsWith("TIME_") }
            "STREAK" -> badges.filter { it.code.startsWith("STREAK_") }
            "ALL" -> badges
            else -> badges
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        // Section Header with Unlock Progress
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Badges & Trophées d'Étude",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Text(
                    text = "Gagnés grâce aux lectures, partages et temps passé",
                    fontSize = 11.5.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFF59E0B).copy(alpha = if (isDark) 0.22f else 0.15f),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🏆", fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$unlockedCount / $totalCount",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFF59E0B)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Category Filter Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                BadgeFilterChip(
                    label = "Tous ($totalCount)",
                    isSelected = selectedCategory == "ALL",
                    onClick = { onSelectCategory("ALL") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "📚 Lectures",
                    isSelected = selectedCategory == "READ",
                    onClick = { onSelectCategory("READ") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "📤 Partages",
                    isSelected = selectedCategory == "UPLOAD",
                    onClick = { onSelectCategory("UPLOAD") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "⏱️ Temps d'étude",
                    isSelected = selectedCategory == "TIME",
                    onClick = { onSelectCategory("TIME") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "🔥 Assiduité",
                    isSelected = selectedCategory == "STREAK",
                    onClick = { onSelectCategory("STREAK") },
                    isDark = isDark
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Horizontal Carousel of Rich Badges
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items = filteredBadges, key = { it.id }) { badge ->
                InteractiveBadgeCard(
                    badge = badge,
                    isDark = isDark,
                    onClick = { onBadgeClick(badge) }
                )
            }
        }
    }
}

@Composable
private fun BadgeFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    isDark: Boolean
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) ElectricBluePrimary else (if (isDark) Color(0x331E293B) else Color(0x12007AFF)),
        border = BorderStroke(1.dp, if (isSelected) ElectricBlueGlow else (if (isDark) DarkGlassBorder else LightGlassBorder)),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) Color.White else (if (isDark) DarkTextPrimary else LightTextPrimary),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun InteractiveBadgeCard(
    badge: BadgeEntity,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val displayIcon = when {
        badge.code == "WELCOME_BF" -> "🇧🇫"
        badge.code.startsWith("FIRST_FAV") -> "❤️"
        badge.code.startsWith("FIRST_DOWNLOAD") -> "💾"
        badge.code.startsWith("FIRST_READ") -> "📖"
        badge.code.startsWith("READ_5") -> "📚"
        badge.code.startsWith("READ_15") -> "🎓"
        badge.code.startsWith("READ_30") || badge.code.startsWith("READ_50") -> "🏛️"
        badge.code.startsWith("FIRST_UPLOAD") -> "☁️"
        badge.code.startsWith("UPLOAD_3") -> "🤝"
        badge.code.startsWith("UPLOAD_5") -> "🌟"
        badge.code.startsWith("TIME_15M") -> "⏳"
        badge.code.startsWith("TIME_1H") -> "⏱️"
        badge.code.startsWith("TIME_3H") -> "🧠"
        badge.code.startsWith("TIME_10H") -> "👑"
        badge.code.startsWith("STREAK_") -> "🔥"
        else -> "🏆"
    }

    val progressPercent = (badge.currentProgress.toFloat() / badge.targetThreshold.toFloat()).coerceIn(0f, 1f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = when {
            badge.isUnlocked -> Color(0xFFF59E0B).copy(alpha = if (isDark) 0.16f else 0.10f)
            else -> if (isDark) Color(0x331E293B) else Color(0x15F1F5F9)
        },
        border = BorderStroke(
            1.dp,
            when {
                badge.isUnlocked -> Color(0xFFF59E0B).copy(alpha = 0.6f)
                else -> if (isDark) DarkGlassBorder else LightGlassBorder
            }
        ),
        modifier = Modifier
            .width(140.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Icon Badge circle
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (badge.isUnlocked) Color(0xFFF59E0B).copy(alpha = 0.25f)
                        else (if (isDark) Color(0x44334155) else Color(0x2294A3B8))
                    )
                    .border(
                        1.5.dp,
                        if (badge.isUnlocked) Color(0xFFF59E0B) else Color.Transparent,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = displayIcon,
                    fontSize = 22.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Title
            Text(
                text = badge.title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (badge.isUnlocked) (if (isDark) DarkTextPrimary else LightTextPrimary) else Color.Gray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Progress Bar
            LinearProgressIndicator(
                progress = { progressPercent },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary,
                trackColor = if (isDark) Color(0x44334155) else Color(0x22CBD5E1)
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Progress text / Unlocked mention
            Text(
                text = if (badge.isUnlocked) "Débloqué ! 🏆" else "${badge.currentProgress}/${badge.targetThreshold}",
                fontSize = 10.sp,
                fontWeight = if (badge.isUnlocked) FontWeight.Black else FontWeight.SemiBold,
                color = if (badge.isUnlocked) Color(0xFFF59E0B) else (if (isDark) DarkTextSecondary else LightTextSecondary)
            )
        }
    }
}

/**
 * Modal dialog displaying detailed condition for unlocking the badge
 */
@Composable
private fun BadgeDetailDialog(
    badge: BadgeEntity,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    val progressPercent = (badge.currentProgress.toFloat() / badge.targetThreshold.toFloat()).coerceIn(0f, 1f)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (isDark) Color(0xFF0F172A) else Color.White,
            border = BorderStroke(1.5.dp, if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val badgeAvatar = when {
                    badge.code == "WELCOME_BF" -> "🇧🇫"
                    badge.code.startsWith("FIRST_FAV") -> "❤️"
                    badge.code.startsWith("FIRST_DOWNLOAD") -> "💾"
                    badge.code.startsWith("FIRST_READ") -> "📖"
                    badge.code.startsWith("READ_5") -> "📚"
                    badge.code.startsWith("READ_15") -> "🎓"
                    badge.code.startsWith("READ_30") || badge.code.startsWith("READ_50") -> "🏛️"
                    badge.code.startsWith("FIRST_UPLOAD") -> "☁️"
                    badge.code.startsWith("UPLOAD_3") -> "🤝"
                    badge.code.startsWith("UPLOAD_5") -> "🌟"
                    badge.code.startsWith("TIME_") -> "⏱️"
                    badge.code.startsWith("STREAK_") -> "🔥"
                    badge.isUnlocked -> "🏆"
                    else -> "🎯"
                }

                // Large Badge Avatar
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(if (badge.isUnlocked) Color(0xFFF59E0B).copy(alpha = 0.2f) else Color(0x22007AFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeAvatar,
                        fontSize = 32.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = badge.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = badge.description,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Progress Bar
                LinearProgressIndicator(
                    progress = { progressPercent },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary,
                    trackColor = if (isDark) Color(0xFF334155) else Color(0xFFE2E8F0)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Progression actuelle",
                        fontSize = 11.sp,
                        color = if (isDark) DarkTextTertiary else LightTextTertiary
                    )
                    Text(
                        text = if (badge.isUnlocked) "Débloqué ! 🏆" else "${badge.currentProgress} / ${badge.targetThreshold} (${(progressPercent * 100).toInt()}%)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBlueGlow
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary
                    )
                ) {
                    Text("Fermer", fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

// =============================================================================
// 6. OBJECTIF EXAMEN NATIONAL (BURKINA FASO)
// =============================================================================
@Composable
private fun NationalExamObjectiveCard(
    gradeLevel: String,
    isDark: Boolean
) {
    // Calcul de l'année d'examen pour les Terminales :
    // Au Burkina Faso, l'année scolaire s'écrit 2026/2027 (26/27).
    // Les épreuves ont lieu en juin/juillet (2ème année de la paire scolaire), donc 2027.
    val cal = remember { java.util.Calendar.getInstance() }
    val calYear = remember { cal.get(java.util.Calendar.YEAR) }
    val calMonth = remember { cal.get(java.util.Calendar.MONTH) } // 0..11, septembre = 8
    val examYear = remember { if (calMonth >= 8) calYear + 1 else calYear }
    val examName = "BAC $examYear"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF8B5CF6).copy(alpha = if (isDark) 0.16f else 0.08f),
        border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF8B5CF6).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.MilitaryTech,
                    contentDescription = null,
                    tint = Color(0xFF8B5CF6),
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Objectif National : $examName",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "La constance fait la différence. Entraîne-toi régulièrement sur les fiches corrigées pour faire la fierté du Faso.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }
        }
    }
}

// =============================================================================
// 7. MENU ACTIONS & SETTINGS
// =============================================================================
@Composable
private fun ProfileMenuSection(
    isDark: Boolean,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = AppStrings.t("profile_options_title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isDark) DarkTextPrimary else LightTextPrimary,
            modifier = Modifier.padding(bottom = 2.dp)
        )

        // Settings shortcut
        ProfileMenuActionRow(
            icon = Icons.Filled.Settings,
            title = AppStrings.t("profile_menu_settings"),
            onClick = onNavigateToSettings,
            isDark = isDark
        )

        // About shortcut
        ProfileMenuActionRow(
            icon = Icons.Filled.Info,
            title = AppStrings.t("profile_menu_about"),
            onClick = onNavigateToAbout,
            isDark = isDark
        )
    }
}

@Composable
private fun ProfileMenuActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    isDark: Boolean
) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF0F172A) else SkyBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                modifier = Modifier.weight(1f)
            )

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
