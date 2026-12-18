package com.example.ui.screens.learn

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.UserStats
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.CowrieShellIcon
import com.example.ui.screens.notifications.NotificationsTrayModal
import com.example.util.HapticHelper
import kotlinx.coroutines.launch

enum class LearnSectionSubView {
    HUB,
    ASTUCES,
    FLASHCARDS,
    QUIZ,
    SUMMARIES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnHubScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToDoc: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val currentUser by authRepository.getCurrentUserFlow().collectAsStateWithLifecycle(initialValue = null)
    val userId = currentUser?.id ?: "student_mohamed_1"
    val userGrade = currentUser?.gradeLevel ?: "3e"

    val userStats by repository.getUserStats(userId).collectAsStateWithLifecycle(
        initialValue = UserStats(
            activeStreakDays = 1,
            corisBalance = 10,
            totalXp = 10,
            weeklyGoalTargetPages = 30
        )
    )

    val notifications by repository.getNotifications(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val documentRequests by repository.getStudentDocumentRequests(userId).collectAsStateWithLifecycle(initialValue = emptyList())
    val unreadNotifsCount = remember(notifications) { notifications.count { !it.isRead } }

    var currentSubView by remember { mutableStateOf(LearnSectionSubView.HUB) }
    var showNotificationsModal by remember { mutableStateOf(false) }

    // Intercept Back button when inside a subview to return cleanly to HUB
    BackHandler(enabled = currentSubView != LearnSectionSubView.HUB) {
        currentSubView = LearnSectionSubView.HUB
    }

    AnimatedContent(
        targetState = currentSubView,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "learn_navigation_anim",
        modifier = modifier.fillMaxSize()
    ) { targetState ->
        when (targetState) {
            LearnSectionSubView.HUB -> {
                LearnHubMainContent(
                    userStats = userStats,
                    profilePhotoUri = currentUser?.profilePhotoUri,
                    userFullName = currentUser?.fullName ?: "Élève",
                    unreadNotifsCount = unreadNotifsCount,
                    onOpenNotifications = {
                        HapticHelper.performClick(context)
                        showNotificationsModal = true
                    },
                    onOpenProfile = {
                        HapticHelper.performClick(context)
                        onNavigateToProfile()
                    },
                    onOpenAstuces = {
                        HapticHelper.performClick(context)
                        currentSubView = LearnSectionSubView.ASTUCES
                    },
                    onOpenFlashcards = {
                        HapticHelper.performClick(context)
                        currentSubView = LearnSectionSubView.FLASHCARDS
                    },
                    onOpenQuiz = {
                        HapticHelper.performClick(context)
                        currentSubView = LearnSectionSubView.QUIZ
                    },
                    onOpenSummaries = {
                        HapticHelper.performClick(context)
                        currentSubView = LearnSectionSubView.SUMMARIES
                    },
                    onOpenVideos = {
                        HapticHelper.performClick(context)
                        Toast.makeText(
                            context,
                            "Les cours vidéos arrivent très bientôt sur BiblioBF !",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
            LearnSectionSubView.ASTUCES -> {
                LearnAstucesView(
                    repository = repository,
                    onBack = { currentSubView = LearnSectionSubView.HUB }
                )
            }
            LearnSectionSubView.FLASHCARDS -> {
                LearnFlashcardsView(
                    repository = repository,
                    userId = userId,
                    initialGrade = userGrade,
                    onBack = { currentSubView = LearnSectionSubView.HUB }
                )
            }
            LearnSectionSubView.QUIZ -> {
                LearnQuizView(
                    repository = repository,
                    userId = userId,
                    initialGrade = userGrade,
                    onBack = { currentSubView = LearnSectionSubView.HUB }
                )
            }
            LearnSectionSubView.SUMMARIES -> {
                LearnSummariesView(
                    repository = repository,
                    userId = userId,
                    userGrade = userGrade,
                    onBack = { currentSubView = LearnSectionSubView.HUB }
                )
            }
        }
    }

    // In-App Notification Drawer Modal
    if (showNotificationsModal) {
        NotificationsTrayModal(
            notifications = notifications,
            onDismiss = { showNotificationsModal = false },
            onMarkAllAsRead = {
                coroutineScope.launch {
                    repository.markAllNotificationsAsRead(userId)
                }
            },
            onClearAll = {
                coroutineScope.launch {
                    repository.deleteAllNotificationsForUser(userId)
                }
            },
            onNotificationClick = { notif ->
                showNotificationsModal = false
                if (!notif.targetDocId.isNullOrBlank()) {
                    onNavigateToDoc(notif.targetDocId)
                }
            },
            onMarkNotificationAsRead = { notifId ->
                coroutineScope.launch {
                    repository.markNotificationAsRead(notifId)
                }
            },
            documentRequests = documentRequests,
            onOpenFulfilledDocument = { req ->
                val docId = req.fulfilledDocId
                if (!docId.isNullOrBlank()) {
                    showNotificationsModal = false
                    coroutineScope.launch { repository.markRequestNotified(req.id) }
                    onNavigateToDoc(docId)
                }
            },
            onDeleteDocumentRequest = { requestId ->
                coroutineScope.launch {
                    repository.deleteDocumentRequest(requestId)
                }
            }
        )
    }
}

/**
 * Main Apprendre Hub Screen faithfully reproducing the reference design.
 * Features:
 * - Midnight navy background (#090E1D)
 * - Top stats row: Streak 🔥, Coris 🐚, XP ⚡, Notification 🔔, Profile 👤
 * - Large title "Apprendre" & subtitle "Apprends mieux, réussis plus !"
 * - "OBJECTIF DU JOUR" gradient card with circular XP gauge and 5-segment pill bar
 * - Title "Nos outils d'apprentissage"
 * - 2x2 Grid of 4 colored cards:
 *   1. ASTUCES (Orange gradient)
 *   2. FLASHCARDS (Green gradient)
 *   3. QUIZ (Blue gradient)
 *   4. COURS VIDÉOS (Purple gradient + "BIENTÔT" yellow badge + disabled state)
 */
@Composable
private fun LearnHubMainContent(
    userStats: UserStats,
    profilePhotoUri: String?,
    userFullName: String,
    unreadNotifsCount: Int,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAstuces: () -> Unit,
    onOpenFlashcards: () -> Unit,
    onOpenQuiz: () -> Unit,
    onOpenSummaries: () -> Unit,
    onOpenVideos: () -> Unit
) {
    val scrollState = rememberScrollState()
    val isDark = com.example.ui.theme.ThemeState.isDarkMode
    val bgColor = if (isDark) Color(0xFF090E1D) else Color(0xFFF8FAFC)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtitleColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

    // Calculated values for the daily goal card
    val dailyGoalTargetXp = 300
    // Real XP earned or base progress
    val currentXp = userStats.totalXp
    val todayEarnedXp = (currentXp % dailyGoalTargetXp).coerceAtLeast(0)
    val xpPercentage = ((todayEarnedXp * 100) / dailyGoalTargetXp).coerceIn(0, 100)
    val activePills = if (todayEarnedXp == 0) 1 else ((todayEarnedXp * 5) / dailyGoalTargetXp).coerceIn(1, 5)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 24.dp)
    ) {
        // -------------------------------------------------------------
        // TOP STATS BAR (Streak, Coris, XP, Notifications, Profile)
        // -------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: User Stats (Streak, Cowries, XP)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Streak
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocalFireDepartment,
                        contentDescription = "Série active",
                        tint = Color(0xFFFF7A00),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${userStats.activeStreakDays.coerceAtLeast(1)}",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF7A00),
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 2. Cowrie Points (Coris)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CowrieShellIcon(
                        modifier = Modifier.size(18.dp),
                        shellColor = Color(0xFFFDE68A),
                        rimColor = Color(0xFFD97706)
                    )
                    Text(
                        text = "${userStats.corisBalance.coerceAtLeast(10)}",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB300),
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 3. XP ⚡
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = "XP",
                        tint = Color(0xFF6366F1),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${userStats.totalXp.coerceAtLeast(10)} XP",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF818CF8),
                        fontSize = 15.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right: Actions (Notification bell + Profile Avatar)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Notification Bell with badge
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenNotifications)
                        .testTag("learn_top_notif_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = "Notifications",
                        tint = titleColor,
                        modifier = Modifier.size(22.dp)
                    )
                    if (unreadNotifsCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .align(Alignment.TopEnd)
                                .offset(x = (-4).dp, y = 4.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                    }
                }

                // Profile Avatar
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFF87171), Color(0xFFEF4444))
                            )
                        )
                        .clickable(onClick = onOpenProfile)
                        .testTag("learn_top_profile_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    if (!profilePhotoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(profilePhotoUri)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Photo de profil",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        val initial = userFullName.trim().firstOrNull()?.uppercase() ?: "E"
                        Text(
                            text = initial,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // -------------------------------------------------------------
        // TITLE & SUBTITLE
        // -------------------------------------------------------------
        Text(
            text = "Apprendre",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                letterSpacing = (-0.5).sp
            ),
            modifier = Modifier.testTag("learn_header_title")
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Apprends mieux, réussis plus !",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Normal,
                color = subtitleColor
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // -------------------------------------------------------------
        // OBJECTIF DU JOUR CARD
        // -------------------------------------------------------------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF3B41C5),
                            Color(0xFF4F46E5),
                            Color(0xFF6366F1)
                        )
                    )
                )
                .testTag("learn_daily_goal_card")
        ) {
            // Subtle decorative background circular arcs for depth
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.05f),
                    radius = size.width * 0.45f,
                    center = Offset(size.width * 0.85f, size.height * 0.5f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.03f),
                    radius = size.width * 0.7f,
                    center = Offset(size.width * 0.9f, size.height * 0.8f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Circular Progress Ring (72.dp so percentage & XP sit centered with clear margin)
                Box(
                    modifier = Modifier.size(72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeWidth = 5.5.dp.toPx()
                        val arcRadius = (size.minDimension - strokeWidth) / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)

                        // Inactive track ring
                        drawCircle(
                            color = Color(0xFF312E81).copy(alpha = 0.7f),
                            radius = arcRadius,
                            center = center,
                            style = Stroke(width = strokeWidth)
                        )

                        // Active arc
                        val sweepAngle = if (xpPercentage <= 0) 0f else (xpPercentage * 3.6f).coerceIn(10f, 360f)
                        if (sweepAngle > 0f) {
                            drawArc(
                                color = Color(0xFFFBBF24),
                                startAngle = -90f,
                                sweepAngle = sweepAngle,
                                useCenter = false,
                                topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                                size = Size(arcRadius * 2f, arcRadius * 2f),
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "$xpPercentage%",
                            fontSize = if (xpPercentage >= 100) 12.5.sp else 14.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        )
                        Text(
                            text = "XP",
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFC7D2FE),
                            maxLines = 1,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Right: Details (OBJECTIF DU JOUR, 0 / 300 XP, 5 segments, remaining)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OBJECTIF DU JOUR",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFC7D2FE),
                        letterSpacing = 0.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$todayEarnedXp",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = " / $dailyGoalTargetXp XP",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFE0E7FF),
                            modifier = Modifier.padding(bottom = 2.dp, start = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 5-Segment Progress Bar with pill shapes
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (i in 1..5) {
                                val isActive = i <= activePills
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (isActive) Color(0xFFFBBF24) else Color(0xFF312E81).copy(alpha = 0.6f))
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = "$activePills/5",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE0E7FF)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val remainingXp = (dailyGoalTargetXp - todayEarnedXp).coerceAtLeast(0)
                    Text(
                        text = if (remainingXp == 0) "Objectif du jour complété ! Bravo" else "$remainingXp XP à gagner aujourd'hui",
                        fontSize = 12.sp,
                        color = Color(0xFFC7D2FE)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // -------------------------------------------------------------
        // SECTION TITLE: "Nos outils d'apprentissage"
        // -------------------------------------------------------------
        Text(
            text = "Nos outils d'apprentissage",
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        // -------------------------------------------------------------
        // 2x2 GRID OF 4 CARDS (Astuces, Flashcards, Quiz, Cours Vidéos)
        // -------------------------------------------------------------
        // Row 1: ASTUCES & FLASHCARDS
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 1: 1. ASTUCES
            LearningToolGridCard(
                title = "1. ASTUCES",
                subtitle = "Conseils de révision & étude",
                actionLabel = "COMMENCER",
                gradientColors = listOf(Color(0xFFFF7A00), Color(0xFFFF9E00)),
                icon = Icons.Filled.Lightbulb,
                onClick = onOpenAstuces,
                testTag = "learn_card_astuces",
                modifier = Modifier.weight(1f)
            )

            // Card 2: 2. FLASHCARDS
            LearningToolGridCard(
                title = "2. FLASHCARDS",
                subtitle = "Cartes de mémorisation",
                actionLabel = "COMMENCER",
                gradientColors = listOf(Color(0xFF00C853), Color(0xFF10B981)),
                icon = Icons.Filled.Layers,
                onClick = onOpenFlashcards,
                testTag = "learn_card_flashcards",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Row 2: QUIZ & COURS VIDÉOS
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card 3: 3. QUIZ
            LearningToolGridCard(
                title = "3. QUIZ",
                subtitle = "Teste tes connaissances",
                actionLabel = "COMMENCER",
                gradientColors = listOf(Color(0xFF0284C7), Color(0xFF0EA5E9)),
                icon = Icons.Filled.Psychology,
                onClick = onOpenQuiz,
                testTag = "learn_card_quiz",
                modifier = Modifier.weight(1f)
            )

            // Card 4: 4. COURS VIDÉOS (Disabled, badge BIENTÔT)
            LearningToolGridCard(
                title = "4. COURS VIDÉOS",
                subtitle = "Des cours en vidéo",
                actionLabel = "ARRIVE BIENTÔT",
                gradientColors = listOf(Color(0xFF6D28D9), Color(0xFF7C3AED)),
                icon = Icons.Filled.PlayArrow,
                badgeText = "BIENTÔT",
                isDisabled = true,
                onClick = onOpenVideos,
                testTag = "learn_card_videos",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Featured ultra-light offline summary sheet banner
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            com.example.data.local.SummarySheetStore.reloadFromPrefs(context)
        }
        val savedSummaries by com.example.data.local.SummarySheetStore.sheetsFlow.collectAsStateWithLifecycle()
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onOpenSummaries)
                .testTag("learn_card_summaries"),
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF0F766E), Color(0xFF0D9488), Color(0xFF14B8A6))
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Summarize,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "5. FICHES RÉSUMÉ",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 14.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.24f)
                            ) {
                                Text(
                                    text = "HORS LIGNE",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 9.sp,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (savedSummaries.isNotEmpty()) {
                                "${savedSummaries.size} fiche(s) prête(s) sans connexion • Synthèse rapide 1-2 p."
                            } else {
                                "Synthèse ultra-légère et points clés enregistrés hors ligne"
                            },
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Ouvrir les fiches résumé",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/**
 * Reusable Card matching the reference design for the 4 learning tools.
 */
@Composable
private fun LearningToolGridCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    gradientColors: List<Color>,
    icon: ImageVector,
    badgeText: String? = null,
    isDisabled: Boolean = false,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(gradientColors))
                .padding(11.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top: Icon in frosted circle + optional badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (badgeText != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFFBBF24),
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = Color(0xFF0F172A),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Middle: Title & Subtitle
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 13.5.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Bottom: Action or Status
                if (!isDisabled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 10.5.sp,
                                letterSpacing = 0.4.sp
                            )
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            letterSpacing = 0.4.sp
                        )
                    )
                }
            }
        }
    }
}
