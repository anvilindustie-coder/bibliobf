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
        repository.syncAndRefreshBadges(currentUserId, emitCelebration = false)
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

    val studyStats by repository.getStudyStats(currentUserId)
        .catch { emit(null) }
        .collectAsStateWithLifecycle(initialValue = null)

    val dailyActivities by repository.getAllDailyActivitiesForUser(currentUserId)
        .catch { emit(emptyList()) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val isDark = ThemeState.isDarkMode
    val coroutineScope = rememberCoroutineScope()

    // State for interactive badge detail popup
    var selectedBadgeForDetail by remember { mutableStateOf<BadgeEntity?>(null) }
    // State for badge category filter
    var selectedBadgeCategory by remember { mutableStateOf("ALL") }

    var selectedTab by remember { mutableStateOf(ProfileTab.STATS) }
    var sessionCorisDelta by remember(currentUserId, userStats.corisBalance) { mutableIntStateOf(0) }
    val liveCorisBalance = (userStats.corisBalance - sessionCorisDelta).coerceAtLeast(0)
    var leagueData by remember { mutableStateOf(com.example.data.model.LeagueLeaderboardData()) }

    LaunchedEffect(currentUser, userStats, selectedTab) {
        try {
            leagueData = repository.getLeagueLeaderboard(currentUser)
        } catch (_: Exception) {}
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                authRepository.updateProfilePhoto(uri.toString())
            }
        }
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .statusBarsPadding()
                    .testTag("screen_profile"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. HERO PROFILE CARD (Directly matching mockups 1 & 2)
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        HeroProfileHeaderCard(
                            user = currentUser,
                            stats = userStats,
                            displayedCorisOverride = liveCorisBalance,
                            onCorisSpent = { delta -> sessionCorisDelta += delta },
                            onNavigateToSettings = onNavigateToSettings,
                            onChangePhoto = { imagePickerLauncher.launch("image/*") }
                        )
                    }
                }

                // 2. TAB SELECTOR ROW (Stats, Badges, Ligue, Inviter)
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        ProfileTabRowSelector(
                            selectedTab = selectedTab,
                            onTabSelected = { selectedTab = it }
                        )
                    }
                }

                // 3. TAB CONTENT DYNAMICALLY SELECTED
                item {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        when (selectedTab) {
                            ProfileTab.STATS -> {
                                ProfileStatsTab(
                                    stats = userStats,
                                    user = currentUser,
                                    dailyActivities = dailyActivities,
                                    studyStats = studyStats,
                                    badges = badges,
                                    displayedCorisOverride = liveCorisBalance,
                                    onOpenBadges = { selectedTab = ProfileTab.BADGES }
                                )
                            }
                            ProfileTab.BADGES -> {
                                ProfileBadgesTab(
                                    badges = badges,
                                    stats = userStats
                                )
                            }
                            ProfileTab.LEAGUE -> {
                                ProfileLeagueTab(
                                    leagueData = leagueData,
                                    currentUser = currentUser
                                )
                            }
                            ProfileTab.INVITE -> {
                                ProfileInviteTab(
                                    userId = currentUserId,
                                    corisBalance = liveCorisBalance,
                                    onInviteShared = {
                                        repository.recordShareAction(currentUserId)
                                        coroutineScope.launch {
                                            try {
                                                leagueData = repository.getLeagueLeaderboard(currentUser)
                                            } catch (_: Exception) {}
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 4. MENU ACTIONS & RACCOURCIS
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
    selectedBadgeForDetail?.let { badge ->
        BadgeDetailDialog(
            badge = badge,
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
                text = "Profil & Activité",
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
    activeStreakDays: Int,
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
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Student Avatar
            StudentAvatar(
                photoUri = currentUser?.profilePhotoUri,
                fullName = currentUser?.fullName,
                size = 84.dp,
                borderWidth = 2.5.dp,
                showEditBadge = true,
                onEditClick = onAvatarClick,
                onClick = onAvatarClick
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Full Name
            Text(
                text = currentUser?.fullName?.ifBlank { "Élève BiblioBF" } ?: "Élève BiblioBF",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // School & City
            val school = currentUser?.schoolName?.takeIf { it.isNotBlank() }
            val city = currentUser?.city?.takeIf { it.isNotBlank() }
            val schoolAndCity = when {
                school != null && city != null -> "$school • $city"
                school != null -> school
                city != null -> city
                else -> "Établissement scolaire"
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.School,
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Badges Row: Grade & Streak centered
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Grade Pill
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                    border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD))
                ) {
                    Text(
                        text = "Classe : ${currentUser?.gradeLevel ?: "3e"}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                // Streak Badge (cleanly placed next to grade without squeezing)
                if (activeStreakDays > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF59E0B).copy(alpha = if (isDark) 0.20f else 0.12f),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Série $activeStreakDays j",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 3. STATISTIQUES & SUIVI DE RÉVISION (GRAPHIQUE DES PICS SUR 7 JOURS)
// =============================================================================
@Composable
private fun WeeklyActivityGraphSection(
    activityData: List<DayActivityStats>,
    userStats: UserStats,
    studyStats: com.example.data.model.StudyStatsEntity? = null,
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
            Text(
                text = "Statistiques",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary
            )

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = ElectricBluePrimary.copy(alpha = if (isDark) 0.2f else 0.12f),
                border = BorderStroke(1.dp, ElectricBluePrimary.copy(alpha = 0.35f))
            ) {
                Text(
                    text = "7 jours",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ElectricBlueGlow,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
                val peakDay = activityData.firstOrNull { it.isPeak }
                val weeklyMinutes = activityData.sumOf { it.minutesSpent }
                val formattedWeekly = when {
                    weeklyMinutes >= 60 -> {
                        val hours = weeklyMinutes / 60
                        val remainingMinutes = weeklyMinutes % 60
                        if (remainingMinutes > 0) "$hours h $remainingMinutes min" else "$hours h"
                    }
                    weeklyMinutes > 0 -> "$weeklyMinutes min"
                    else -> "0 min"
                }

                // Header info with weekly study time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0284C7).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Temps de la semaine : $formattedWeekly",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Temps total : ${userStats.readingTimeMinutes} min",
                            fontSize = 11.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive 7-Day Bar Chart
                SevenDayBarChart(
                    activityData = activityData,
                    selectedKey = selectedDayKey,
                    isDark = isDark,
                    onBarClick = { dayKey ->
                        selectedDayKey = if (selectedDayKey == dayKey) null else dayKey
                    }
                )

                // Highlighted day details if user tapped a bar, or empty-activity tip
                val selectedDay = activityData.firstOrNull { it.dayKey == selectedDayKey }
                val hasWeeklyActivity = remember(activityData) {
                    activityData.any { it.minutesSpent > 0 || it.docsReadCount > 0 || it.quizzesCompleted > 0 || it.flashcardsReviewed > 0 }
                }
                if (selectedDay != null) {
                    val details = buildList {
                        add("${selectedDay.minutesSpent} min")
                        if (selectedDay.docsReadCount > 0) add("${selectedDay.docsReadCount} doc${if (selectedDay.docsReadCount > 1) "s" else ""}")
                        if (selectedDay.quizzesCompleted > 0) add("${selectedDay.quizzesCompleted} quiz")
                        if (selectedDay.flashcardsReviewed > 0) add("${selectedDay.flashcardsReviewed} fiche${if (selectedDay.flashcardsReviewed > 1) "s" else ""}")
                    }.joinToString(" • ")

                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBluePrimary).copy(alpha = if (isDark) 0.18f else 0.10f),
                        border = BorderStroke(1.dp, (if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBluePrimary).copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedDay.dayName} (${selectedDay.dateLabel})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Text(
                                text = details,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selectedDay.isPeak) Color(0xFFF59E0B) else ElectricBlueGlow
                            )
                        }
                    }
                } else if (!hasWeeklyActivity) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0xFF0F172A).copy(alpha = 0.7f) else Color(0xFFF1F5F9),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Aucune session enregistrée cette semaine — lis un cours, révise des fiches ou fais un quiz pour suivre ton rythme !",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 4 Grid Metric Cards (Temps, Lus, Partages, Téléchargés)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricMiniCard(
                        title = "Temps",
                        value = if (userStats.readingTimeMinutes >= 60) "${userStats.readingTimeMinutes / 60}h ${userStats.readingTimeMinutes % 60}m" else "${userStats.readingTimeMinutes} min",
                        subtitle = "Cumulé",
                        icon = Icons.Filled.Timer,
                        color = Color(0xFF0EA5E9),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Lectures",
                        value = "${userStats.documentsReadCount}",
                        subtitle = "Consultés",
                        icon = Icons.Filled.MenuBook,
                        color = Color(0xFF10B981),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricMiniCard(
                        title = "Partages",
                        value = "${userStats.documentsPublishedCount}",
                        subtitle = "Publiés",
                        icon = Icons.Filled.CloudUpload,
                        color = Color(0xFF8B5CF6),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Hors-ligne",
                        value = "${userStats.documentsDownloadedCount}",
                        subtitle = "Téléchargés",
                        icon = Icons.Filled.Download,
                        color = Color(0xFFF59E0B),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Learning Hub Stats: Flashcards & Quizzes
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricMiniCard(
                        title = "Fiches",
                        value = "${studyStats?.flashcardsMastered ?: 0}",
                        subtitle = "Acquises",
                        icon = Icons.Filled.Style,
                        color = Color(0xFF6366F1),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Quiz",
                        value = "${studyStats?.quizzesCompleted ?: 0}",
                        subtitle = "Complétés",
                        icon = Icons.Filled.Psychology,
                        color = Color(0xFFEC4899),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val accuracy = if (studyStats != null && studyStats.totalQuestionsAnswered > 0) {
                        "${(studyStats.correctAnswersCount * 100) / studyStats.totalQuestionsAnswered}%"
                    } else {
                        "100%"
                    }
                    MetricMiniCard(
                        title = "Précision",
                        value = accuracy,
                        subtitle = "Aux quiz",
                        icon = Icons.Filled.CheckCircle,
                        color = Color(0xFF10B981),
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    MetricMiniCard(
                        title = "Assiduité",
                        value = "${studyStats?.studyStreakDays ?: 1} j",
                        subtitle = "Série active",
                        icon = Icons.Filled.LocalFireDepartment,
                        color = Color(0xFFEF4444),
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
    // If activity data has not emitted yet, construct 7 real empty calendar days (0 min)
    val safeData = remember(activityData) {
        if (activityData.isNotEmpty()) activityData else {
            val dayKeyFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val dateLabelFormat = java.text.SimpleDateFormat("dd MMM", java.util.Locale.FRENCH)
            val dayNames = listOf("Dim", "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam")
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.DAY_OF_YEAR, -6)
            (0..6).map { offset ->
                val dayKey = dayKeyFormat.format(cal.time)
                val dayOfWeek = cal.get(java.util.Calendar.DAY_OF_WEEK)
                val item = DayActivityStats(
                    dayKey = dayKey,
                    dayName = dayNames[(dayOfWeek - 1).coerceIn(0, 6)],
                    dateLabel = dateLabelFormat.format(cal.time),
                    minutesSpent = 0,
                    docsReadCount = 0,
                    isToday = (offset == 6),
                    isPeak = false
                )
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                item
            }
        }
    }

    val rawMax = safeData.maxOfOrNull { it.minutesSpent } ?: 0
    // Dynamic adaptive ceiling with at least 35% headroom so bars never saturate at 100%
    val chartCeilingMinutes = if (rawMax <= 0) 60 else maxOf(60, (rawMax * 1.35f).toInt())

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
            val heightRatio = if (day.minutesSpent <= 0) {
                0.06f
            } else {
                val normalizedRatio = (day.minutesSpent.toFloat() / chartCeilingMinutes).coerceIn(0f, 1f)
                (0.12f + (normalizedRatio * 0.80f)).coerceIn(0.12f, 0.92f)
            }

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
                // Minutes Label above bar
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (day.minutesSpent > 0) {
                        Text(
                            text = "${day.minutesSpent}m",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPeak) (if (isDark) SkyBlueLight else AcademicBluePrimary) else (if (isDark) DarkTextSecondary else LightTextSecondary)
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
            Text(
                text = "Badges",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = if (isDark) DarkTextPrimary else LightTextPrimary
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF59E0B).copy(alpha = if (isDark) 0.22f else 0.15f),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$unlockedCount / $totalCount",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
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
                    label = "Tous",
                    isSelected = selectedCategory == "ALL",
                    onClick = { onSelectCategory("ALL") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "Lectures",
                    isSelected = selectedCategory == "READ",
                    onClick = { onSelectCategory("READ") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "Partages",
                    isSelected = selectedCategory == "UPLOAD",
                    onClick = { onSelectCategory("UPLOAD") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "Temps",
                    isSelected = selectedCategory == "TIME",
                    onClick = { onSelectCategory("TIME") },
                    isDark = isDark
                )
            }
            item {
                BadgeFilterChip(
                    label = "Séries",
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
private fun badgeVectorForCode(code: String, isUnlocked: Boolean): ImageVector = when {
    code == "WELCOME_BF" -> Icons.Filled.Flag
    code.startsWith("FIRST_FAV") -> Icons.Filled.Favorite
    code.startsWith("FIRST_DOWNLOAD") -> Icons.Filled.DownloadDone
    code.startsWith("FIRST_READ") -> Icons.Filled.MenuBook
    code.startsWith("READ_5") -> Icons.Filled.AutoStories
    code.startsWith("READ_15") -> Icons.Filled.School
    code.startsWith("READ_30") || code.startsWith("READ_50") -> Icons.Filled.AccountBalance
    code.startsWith("FIRST_UPLOAD") -> Icons.Filled.CloudUpload
    code.startsWith("UPLOAD_3") -> Icons.Filled.Groups
    code.startsWith("UPLOAD_5") -> Icons.Filled.AutoAwesome
    code.startsWith("TIME_15M") -> Icons.Filled.HourglassBottom
    code.startsWith("TIME_1H") || code.startsWith("TIME_") -> Icons.Filled.Timer
    code.startsWith("TIME_3H") -> Icons.Filled.Psychology
    code.startsWith("TIME_10H") -> Icons.Filled.WorkspacePremium
    code.startsWith("STREAK_") -> Icons.Filled.LocalFireDepartment
    isUnlocked -> Icons.Filled.EmojiEvents
    else -> Icons.Filled.TrackChanges
}

@Composable
private fun InteractiveBadgeCard(
    badge: BadgeEntity,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val displayIcon = badgeVectorForCode(badge.code, badge.isUnlocked)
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
                Icon(
                    imageVector = displayIcon,
                    contentDescription = badge.title,
                    tint = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary,
                    modifier = Modifier.size(22.dp)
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
                text = if (badge.isUnlocked) "Débloqué !" else "${badge.currentProgress}/${badge.targetThreshold}",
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
                val badgeAvatar = badgeVectorForCode(badge.code, badge.isUnlocked)

                // Large Badge Avatar
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(if (badge.isUnlocked) Color(0xFFF59E0B).copy(alpha = 0.2f) else Color(0x22007AFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = badgeAvatar,
                        contentDescription = badge.title,
                        tint = if (badge.isUnlocked) Color(0xFFF59E0B) else ElectricBluePrimary,
                        modifier = Modifier.size(32.dp)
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
                        text = if (badge.isUnlocked) "Débloqué !" else "${badge.currentProgress} / ${badge.targetThreshold} (${(progressPercent * 100).toInt()}%)",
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
                    text = "La constance fait la différence. Entraîne-toi régulièrement pour progresser !",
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
