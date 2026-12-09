package com.example.ui.screens.home

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.DocumentEntity
import com.example.data.model.DocumentRequestEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.AcademicPromotionDialog
import com.example.ui.components.CelebrationRewardDialog
import com.example.ui.components.CompactBookRowItem
import com.example.ui.components.FulfilledDocumentDialog
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.RewardPopupType
import com.example.ui.components.SecretQuestionSetupDialog
import com.example.ui.components.SkeletonHomeScreen
import com.example.ui.components.WelcomeBackDialog
import com.example.ui.screens.notifications.NotificationsTrayModal
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.AcademicProgressionManager
import com.example.util.DocumentExportHelper
import com.example.util.GradeMatcher
import com.example.util.NotificationManagerHelper
import com.example.util.PdfThumbnailHelper
import com.example.util.PromotionProposal
import com.example.util.SecretQuestionPromptManager
import com.example.util.SmartNotificationManager
import com.example.util.WelcomeBackManager
import com.example.util.WelcomeBackSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface HomeModalPopup {
    data class FulfilledDoc(val request: DocumentRequestEntity) : HomeModalPopup
    data class AcademicPromo(val proposal: PromotionProposal) : HomeModalPopup
    data object SecretQuestionSetup : HomeModalPopup
    data class WelcomeBack(val summary: WelcomeBackSummary) : HomeModalPopup
    data object CompositionPromo : HomeModalPopup
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    onNavigateToSearch: (query: String?, grade: String?, subject: String?, docType: String?, category: String?) -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onNavigateToReader: (String, Int) -> Unit = { _, _ -> },
    onNavigateToAiAssistant: (String?, String?) -> Unit,
    onNavigateToUpload: () -> Unit,
    onNavigateToScan: () -> Unit = {},
    onNavigateToNotifications: () -> Unit,
    onNavigateToNovels: (String?) -> Unit = {},
    onOpenGradePicker: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {}
) {
    val context = LocalContext.current
    val viewModel: HomeViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(repository, authRepository, context.applicationContext) as T
            }
        }
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark = ThemeState.isDarkMode
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Notification Permission Launcher for Android 13+ (API 33+)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission requested without sending any unwanted automatic notifications
    }

    // Automatic silent cloud sync when online
    LaunchedEffect(Unit) {
        viewModel.triggerCloudSync()
    }

    // Hero Banner Auto-Carousel with smooth transitions
    var currentHeroSlide by remember { mutableIntStateOf(0) }
    val totalHeroSlides = 5

    LaunchedEffect(Unit) {
        while (true) {
            delay(5500)
            currentHeroSlide = (currentHeroSlide + 1) % totalHeroSlides
        }
    }

    // Filter selection state for dynamic feedback
    var selectedFilter by remember { mutableStateOf("Tous") }

    when (val state = uiState) {
        is HomeUiState.Loading -> {
            LiquidGlassBackground {
                SkeletonHomeScreen(isDark = isDark)
            }
        }
        is HomeUiState.Error -> {
            LiquidGlassBackground {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = "Impossible de charger les documents: ${state.message}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { viewModel.triggerCloudSync(force = true) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                contentColor = if (isDark) IndigoDark else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Réessayer", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        is HomeUiState.Success -> {
            val currentUser = state.currentUser
            val userGrade = currentUser?.gradeLevel ?: "3e"
            val userSeries = currentUser?.seriesOrOption ?: "Enseignement Général"
            val isTechnicalStudent = remember(userGrade, userSeries) {
                GradeMatcher.isTechnicalStudent(userGrade, userSeries)
            }
            val recommendationTrackBadge = remember(userGrade, userSeries, isTechnicalStudent) {
                when {
                    isTechnicalStudent -> {
                        val tech = GradeMatcher.extractTechnicalSeries(userGrade, userSeries)?.uppercase() ?: "Technique"
                        "Filière Technique • $tech"
                    }
                    userSeries.contains("A", ignoreCase = false) || userSeries.contains("Littéraire", ignoreCase = true) -> "Série Littéraire (A)"
                    userSeries.contains("D", ignoreCase = false) -> "Série Scientifique (D)"
                    userSeries.contains("C", ignoreCase = false) -> "Série Scientifique (C)"
                    userGrade in listOf("6e", "5e", "4e", "3e") -> "Collège Général ($userGrade)"
                    else -> "Enseignement Général"
                }
            }
            val studentName = currentUser?.firstName?.takeIf { it.isNotBlank() } ?: "Élève"
            val recommendedDocs = state.recommendedDocs
            val popularDocs = state.popularDocs
            val recentDocs = state.recentDocs
            val scannedAndExamDocs = state.scannedAndExamDocs
            val unreadNotifs = state.unreadNotifsCount
            val downloadedDocs = state.downloadedDocs

            val sharedPrefs = remember(context) { context.getSharedPreferences("bibliobf_promo_prefs", Context.MODE_PRIVATE) }
            val currentCalendar = remember { java.util.Calendar.getInstance() }
            val currentCalMonth = remember { currentCalendar.get(java.util.Calendar.MONTH) } // 0..11
            val currentAcademicYear = remember { currentCalendar.get(java.util.Calendar.YEAR) }
            // Périodes de compositions au Burkina Faso : Trimestre 1 (Nov/Déc - mois 10,11), Trimestre 2 (Fév/Mars - mois 1,2), Trimestre 3 (Mai/Juin - mois 4,5)
            val isCompositionSeason = currentCalMonth in listOf(10, 11, 1, 2, 4, 5)
            val promoDismissKey = "dismissed_composition_promo_${currentAcademicYear}_$currentCalMonth"

            // Strictly ONE modal popup per launch/session (no simultaneous or stacked popups)
            var activeModalPopup by remember { mutableStateOf<HomeModalPopup?>(null) }
            var hasEvaluatedSessionPopup by remember { mutableStateOf(false) }
            var showNotificationsTrayModal by remember { mutableStateOf(false) }
            var activeCelebrationPopup by remember { mutableStateOf<RewardPopupType?>(null) }

            val hasAnyOverlayOpen = activeModalPopup != null || showNotificationsTrayModal || activeCelebrationPopup != null
            val contentBlurRadius by animateDpAsState(
                targetValue = if (hasAnyOverlayOpen) 14.dp else 0.dp,
                animationSpec = tween(250),
                label = "home_modal_blur"
            )

            DisposableEffect(hasAnyOverlayOpen) {
                com.example.util.UiOverlayCoordinator.setHomePopupActive(hasAnyOverlayOpen)
                onDispose {
                    com.example.util.UiOverlayCoordinator.setHomePopupActive(false)
                }
            }

            LaunchedEffect(currentUser?.id, currentUser?.gradeLevel) {
                if (currentUser != null) {
                    withContext(Dispatchers.IO) {
                        repository.ensureInitialRealNotifications(currentUser.id, currentUser.gradeLevel)
                        SmartNotificationManager.recordAppActivity(context, currentUser.id)
                    }

                    if (!hasEvaluatedSessionPopup && activeModalPopup == null) {
                        hasEvaluatedSessionPopup = true
                        val evaluatedPopup = withContext(Dispatchers.IO) {
                            val suppressPostAuthPromo =
                                com.example.util.UiOverlayCoordinator.shouldSuppressPromoForAuthSession(currentUser.id) ||
                                com.example.util.UiOverlayCoordinator.isWithinPostAuthGrace(currentUser.id) ||
                                SecretQuestionPromptManager.isFirstLaunchSession(context, currentUser.id)

                            val unnotified = repository.getUnnotifiedFulfilledRequestsForStudent(currentUser.id)
                            val promo = AcademicProgressionManager.checkPendingPromotion(context, currentUser)
                            val shouldAskSecretQ = SecretQuestionPromptManager.evaluateAndShouldShowOnLaunch(context, currentUser)
                            val welcome = if (suppressPostAuthPromo) null else WelcomeBackManager.evaluateWelcomeBack(context, currentUser)
                            val shouldShowCompPromo = !suppressPostAuthPromo && isCompositionSeason && !sharedPrefs.getBoolean(promoDismissKey, false)

                            when {
                                shouldAskSecretQ -> HomeModalPopup.SecretQuestionSetup
                                unnotified.isNotEmpty() -> HomeModalPopup.FulfilledDoc(unnotified.first())
                                promo != null -> HomeModalPopup.AcademicPromo(promo)
                                welcome != null -> HomeModalPopup.WelcomeBack(welcome)
                                shouldShowCompPromo -> HomeModalPopup.CompositionPromo
                                else -> null
                            }
                        }
                        activeModalPopup = evaluatedPopup
                    }
                }
            }

            // Request notification permission only when NO modal popup is open and once per install
            LaunchedEffect(hasEvaluatedSessionPopup, hasAnyOverlayOpen) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    hasEvaluatedSessionPopup &&
                    !hasAnyOverlayOpen
                ) {
                    val alreadyAsked = withContext(Dispatchers.IO) {
                        sharedPrefs.getBoolean("asked_post_notifications_perm", false)
                    }
                    if (!alreadyAsked) {
                        delay(900)
                        if (activeModalPopup == null && !showNotificationsTrayModal && activeCelebrationPopup == null) {
                            withContext(Dispatchers.IO) {
                                sharedPrefs.edit().putBoolean("asked_post_notifications_perm", true).apply()
                            }
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
            }

            // Time-based greeting logic
            val currentHour = remember {
                java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            }
            val greetingText = when {
                currentHour in 5..11 -> AppStrings.t("home_greeting_morning")
                currentHour in 12..17 -> AppStrings.t("home_greeting_afternoon")
                else -> AppStrings.t("home_greeting_evening")
            }

            // -------------------------------------------------------------
            // ONGLETS PRÉCALCULÉS EN ARRIÈRE-PLAN PAR HomeViewModel (ZERO CALCUL UI)
            // -------------------------------------------------------------
            var selectedSuggestionCategory by remember { mutableStateOf("POUR_TOI") }
            val tabPourToiDocs = state.tabPourToiDocs
            val tabExamDocs = state.tabExamDocs
            val tabScannedDocs = state.tabScannedDocs
            val tabCoursesDocs = state.tabCoursesDocs
            val tabTopRatedDocs = state.tabTopRatedDocs
            val tabNovelDocs = state.tabNovelDocs

            val currentTabDocs = when (selectedSuggestionCategory) {
                "POUR_TOI" -> tabPourToiDocs
                "EXAMS" -> tabExamDocs
                "SCANNED" -> tabScannedDocs
                "COURSES" -> tabCoursesDocs
                "TOP" -> tabTopRatedDocs
                "NOVELS" -> tabNovelDocs
                else -> tabPourToiDocs
            }

            val homeListState = rememberLazyListState()
            val isBrowsingContent by remember {
                derivedStateOf {
                    homeListState.firstVisibleItemIndex > 0 || homeListState.isScrollInProgress
                }
            }

            val fabPromptKeys = remember {
                listOf(
                    "home_ai_prompt_1",
                    "home_ai_prompt_2",
                    "home_ai_prompt_3",
                    "home_ai_prompt_4",
                    "home_ai_prompt_5"
                )
            }
            var fabPromptIndex by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                while (true) {
                    kotlinx.coroutines.delay(4000L)
                    fabPromptIndex = (fabPromptIndex + 1) % fabPromptKeys.size
                }
            }
            val currentFabPrompt = AppStrings.t(fabPromptKeys[fabPromptIndex])

            LiquidGlassBackground {
                Box(modifier = Modifier.fillMaxSize()) {
                    Scaffold(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (contentBlurRadius > 0.dp) Modifier.blur(contentBlurRadius) else Modifier)
                            .imePadding(),
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        floatingActionButton = {
                            ExtendedFloatingActionButton(
                                onClick = { onNavigateToAiAssistant(null, null) },
                                expanded = !isBrowsingContent,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Filled.SmartToy,
                                        contentDescription = "Assistant",
                                        modifier = Modifier.size(22.dp),
                                        tint = if (isDark) SkyBlueLight else Color.White
                                    )
                                },
                                text = {
                                    AnimatedContent(
                                        targetState = currentFabPrompt,
                                        transitionSpec = {
                                            (fadeIn(animationSpec = tween(350)) + slideInVertically { it / 2 }) togetherWith
                                            (fadeOut(animationSpec = tween(350)) + slideOutVertically { -it / 2 })
                                        },
                                        label = "fab_text_rotation"
                                    ) { promptText ->
                                        Text(
                                            text = promptText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                },
                                containerColor = if (isDark) Color(0xFF1E293B) else AcademicBluePrimary,
                                contentColor = if (isDark) SkyBlueLight else Color.White,
                                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 5.dp, pressedElevation = 8.dp),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .padding(bottom = 4.dp)
                                    .testTag("fab_ai_assistant")
                            )
                        },
                        containerColor = Color.Transparent
                    ) { paddingValues ->
                        val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
                        PullToRefreshBox(
                            isRefreshing = isRefreshing,
                            onRefresh = { viewModel.refreshHomeContent() },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues),
                            indicator = {
                                if (isRefreshing) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(20.dp),
                                            color = if (isDark) Color(0xFF0F2642) else Color(0xFFE0F2FE),
                                            border = BorderStroke(1.dp, if (isDark) SkyBlueLight.copy(alpha = 0.5f) else AcademicBluePrimary.copy(alpha = 0.3f)),
                                            shadowElevation = 4.dp
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 2.dp,
                                                    color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Actualisation...",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        ) {
                            LazyColumn(
                                state = homeListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .testTag("screen_home"),
                                contentPadding = PaddingValues(bottom = 88.dp)
                            ) {
                            // -------------------------------------------------------------
                            // 1. TOP HEADER: BRANDING + CLASS BADGE + NOTIFICATIONS
                            // -------------------------------------------------------------
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Brand info with clean light blue accents
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                            .clickable { onOpenGradePicker() }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isDark) Color(0xFF1E293B) else SkyBlueContainer)
                                                .border(
                                                    1.dp,
                                                    if (isDark) DarkGlassBorder else Color(0xFFBAE6FD),
                                                    RoundedCornerShape(12.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.icone_biblio_bf),
                                                contentDescription = "Logo BiblioBF",
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(12.dp)),
                                                contentScale = ContentScale.Fit
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Biblio",
                                                    fontWeight = FontWeight.Black,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    fontSize = 19.sp,
                                                    letterSpacing = (-0.5).sp,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = "BF",
                                                    fontWeight = FontWeight.Black,
                                                    color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                    fontSize = 19.sp,
                                                    letterSpacing = (-0.5).sp,
                                                    maxLines = 1
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isDark) Color(0xFF1E293B) else SkyBlueContainer,
                                                    border = BorderStroke(0.8.dp, if (isDark) DarkGlassBorder else Color(0xFFBAE6FD))
                                                ) {
                                                    Text(
                                                        text = userGrade,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isDark) SkyBlueLight else SkyBlueOnContainer,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "Bibliothèque",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                     // Action buttons: Camera Scan & Notification
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // Quick Camera Scan Button
                                        Surface(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .clickable(onClick = onNavigateToScan)
                                                .border(
                                                    BorderStroke(
                                                        1.dp,
                                                        if (isDark) SkyBlueLight.copy(alpha = 0.5f) else AcademicBluePrimary.copy(alpha = 0.3f)
                                                    ),
                                                    CircleShape
                                                )
                                                .testTag("home_btn_camera_scan"),
                                            shape = CircleShape,
                                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFE0F2FE),
                                            shadowElevation = if (isDark) 0.dp else 1.5.dp
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PhotoCamera,
                                                    contentDescription = "Scanner un sujet avec l'appareil photo",
                                                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }

                                        // Notification Icon Button
                                        Surface(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .clickable { showNotificationsTrayModal = true }
                                                .border(
                                                    BorderStroke(
                                                        1.dp,
                                                        if (unreadNotifs > 0) BibliobfRed.copy(alpha = 0.5f) else (if (isDark) DarkGlassBorder else LightGlassBorder)
                                                    ),
                                                    CircleShape
                                                ),
                                            shape = CircleShape,
                                            color = if (isDark) DarkGlassSurface else LightGlassSurface,
                                            shadowElevation = if (isDark) 0.dp else 1.5.dp
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                BadgedBox(
                                                    badge = {
                                                        if (unreadNotifs > 0) {
                                                            Badge(
                                                                containerColor = BibliobfRed,
                                                                contentColor = Color.White
                                                            ) {
                                                                Text(
                                                                    text = if (unreadNotifs > 9) "9+" else "$unreadNotifs",
                                                                    fontWeight = FontWeight.Bold,
                                                                    fontSize = 9.5.sp
                                                                )
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Icon(
                                                        imageVector = if (unreadNotifs > 0) Icons.Filled.NotificationsActive else Icons.Outlined.Notifications,
                                                        contentDescription = "Notifications",
                                                        tint = if (unreadNotifs > 0) BibliobfRed else (if (isDark) DarkTextPrimary else LightTextPrimary),
                                                        modifier = Modifier.size(21.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 1.bis BANDEAU AUCUN ACCÈS INTERNET (Si hors-ligne / données sans forfait)
                            // -------------------------------------------------------------
                            if (!state.isOnline) {
                                item {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 6.dp)
                                            .testTag("banner_home_no_internet"),
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isDark) Color(0xFF331E1E) else Color(0xFFFEF2F2),
                                        border = BorderStroke(1.dp, if (isDark) Color(0xFF991B1B) else Color(0xFFFECACA)),
                                        shadowElevation = 2.dp
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFDC2626).copy(alpha = 0.15f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.WifiOff,
                                                    contentDescription = null,
                                                    tint = Color(0xFFDC2626),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Aucun accès à Internet",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B)
                                                )
                                                Text(
                                                    text = if (downloadedDocs.isNotEmpty()) {
                                                        "Vos documents téléchargés restent 100% accessibles hors-ligne."
                                                    } else {
                                                        "Vérifiez votre crédit ou réseau mobile. Vous naviguez en mode hors-ligne."
                                                    },
                                                    fontSize = 11.5.sp,
                                                    color = if (isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            TextButton(
                                                onClick = { viewModel.triggerCloudSync() },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "Actualiser",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFDC2626)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 2. MOTIVATIONAL GREETING & HERO CAROUSEL
                            // -------------------------------------------------------------
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$greetingText, ",
                                            fontSize = 15.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                        Text(
                                            text = studentName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HeroCarouselSlide(
                                        slideIndex = currentHeroSlide,
                                        onAskAi = { onNavigateToAiAssistant(null, "Aide-moi à réviser mes examens") },
                                        onExplore = { onNavigateToSearch(null, null, null, null, null) },
                                        onReadNovels = { onNavigateToNovels(null) },
                                        onSlideSelected = { currentHeroSlide = it }
                                    )
                                }
                            }

                            // -------------------------------------------------------------
                            // 3. SEARCH BAR (CLEAN, FLUID TAP)
                            // -------------------------------------------------------------
                            item {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onNavigateToSearch(null, null, null, null, null) }
                                        .border(
                                            BorderStroke(
                                                1.dp,
                                                if (isDark) DarkGlassBorder else LightGlassBorder
                                            ),
                                            RoundedCornerShape(16.dp)
                                        )
                                        .testTag("home_search_bar"),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isDark) DarkGlassSurface else LightGlassSurface,
                                    shadowElevation = if (isDark) 0.dp else 1.5.dp
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Search,
                                            contentDescription = "Recherche",
                                            tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = AppStrings.t("home_search_placeholder"),
                                            fontSize = 13.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isDark) Color(0xFF0F172A) else Color(0xFFF1F5F9),
                                            modifier = Modifier.padding(start = 6.dp)
                                        ) {
                                            Text(
                                                text = AppStrings.t("common_filter_button"),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 3.5 COMPACT NOVELS & LITERATURE PILL BUTTON
                            // -------------------------------------------------------------
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Œuvres au programme",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                    HomeNovelsAccessCard(
                                        isDark = isDark,
                                        onClick = { onNavigateToNovels(null) }
                                    )
                                }
                            }

                            // -------------------------------------------------------------
                            // 4. QUICK FILTER PILLS (ADAPTIVE TO STUDENT'S TRACK & GRADE)
                            // -------------------------------------------------------------
                            item {
                                val dynamicFilterPills = remember(userGrade, userSeries, isTechnicalStudent) {
                                    val baseLevel = GradeMatcher.extractBaseLevel(userGrade)
                                    when {
                                        isTechnicalStudent -> {
                                            val tech = GradeMatcher.extractTechnicalSeries(userGrade, userSeries)
                                            val techName = when (tech) {
                                                "f3" -> "Électrotech"
                                                "f1" -> "Génie Méc"
                                                "g1", "g2" -> "Compta"
                                                else -> "Technique"
                                            }
                                            listOf(
                                                Triple("Tous", Icons.Filled.School, {
                                                    selectedFilter = "Tous"
                                                    onNavigateToSearch(null, userGrade, null, null, null)
                                                }),
                                                Triple("BAC Tech", Icons.Filled.WorkspacePremium, {
                                                    selectedFilter = "BAC Tech"
                                                    onNavigateToSearch(null, userGrade, null, "Examen", null)
                                                }),
                                                Triple(techName, Icons.Filled.Build, {
                                                    selectedFilter = techName
                                                    val sub = if (tech == "f3") "Électrotechnique" else if (tech == "f1") "Génie Mécanique" else if (tech in listOf("g1", "g2")) "Comptabilité" else "Technique"
                                                    onNavigateToSearch(null, userGrade, sub, null, null)
                                                }),
                                                Triple("Maths", Icons.Filled.Calculate, {
                                                    selectedFilter = "Maths"
                                                    onNavigateToSearch(null, userGrade, "Mathématiques", null, null)
                                                }),
                                                Triple("Physique", Icons.Filled.Science, {
                                                    selectedFilter = "Physique"
                                                    onNavigateToSearch(null, userGrade, "Physique-Chimie", null, null)
                                                }),
                                                Triple("Romans", Icons.Filled.AutoStories, {
                                                    selectedFilter = "Romans"
                                                    onNavigateToNovels(null)
                                                })
                                            )
                                        }
                                        baseLevel == "3e" -> listOf(
                                            Triple("Tous", Icons.Filled.School, {
                                                selectedFilter = "Tous"
                                                onNavigateToSearch(null, "3e", null, null, null)
                                            }),
                                            Triple("BEPC", Icons.Filled.WorkspacePremium, {
                                                selectedFilter = "BEPC"
                                                onNavigateToSearch("BEPC", "3e", null, "Examen", null)
                                            }),
                                            Triple("Maths", Icons.Filled.Calculate, {
                                                selectedFilter = "Maths"
                                                onNavigateToSearch(null, "3e", "Mathématiques", null, null)
                                            }),
                                            Triple("PC", Icons.Filled.Science, {
                                                selectedFilter = "PC"
                                                onNavigateToSearch(null, "3e", "Physique-Chimie", null, null)
                                            }),
                                            Triple("SVT", Icons.Filled.Biotech, {
                                                selectedFilter = "SVT"
                                                onNavigateToSearch(null, "3e", "SVT", null, null)
                                            }),
                                            Triple("Français", Icons.Filled.MenuBook, {
                                                selectedFilter = "Français"
                                                onNavigateToSearch(null, "3e", "Français", null, null)
                                            }),
                                            Triple("Romans", Icons.Filled.AutoStories, {
                                                selectedFilter = "Romans"
                                                onNavigateToNovels(null)
                                            })
                                        )
                                        baseLevel == "tle" -> {
                                            val isA = userSeries.contains("A", ignoreCase = true) || userGrade.endsWith("A", ignoreCase = true)
                                            listOf(
                                                Triple("Tous", Icons.Filled.School, {
                                                    selectedFilter = "Tous"
                                                    onNavigateToSearch(null, userGrade, null, null, null)
                                                }),
                                                Triple("BAC", Icons.Filled.WorkspacePremium, {
                                                    selectedFilter = "BAC"
                                                    onNavigateToSearch("BAC", userGrade, null, "Examen", null)
                                                }),
                                                Triple(if (isA) "Philo" else "Maths", if (isA) Icons.Filled.MenuBook else Icons.Filled.Calculate, {
                                                    val sub = if (isA) "Philosophie" else "Mathématiques"
                                                    selectedFilter = sub
                                                    onNavigateToSearch(null, userGrade, sub, null, null)
                                                }),
                                                Triple(if (isA) "Français" else "PC", if (isA) Icons.Filled.AutoStories else Icons.Filled.Science, {
                                                    val sub = if (isA) "Français" else "Physique-Chimie"
                                                    selectedFilter = sub
                                                    onNavigateToSearch(null, userGrade, sub, null, null)
                                                }),
                                                Triple(if (isA) "Hist-Géo" else "SVT", if (isA) Icons.Filled.School else Icons.Filled.Biotech, {
                                                    val sub = if (isA) "Histoire-Géographie" else "SVT"
                                                    selectedFilter = sub
                                                    onNavigateToSearch(null, userGrade, sub, null, null)
                                                }),
                                                Triple("Romans", Icons.Filled.AutoStories, {
                                                    selectedFilter = "Romans"
                                                    onNavigateToNovels(null)
                                                })
                                            )
                                        }
                                        baseLevel in listOf("6e", "5e") -> listOf(
                                            Triple("Tous", Icons.Filled.School, {
                                                selectedFilter = "Tous"
                                                onNavigateToSearch(null, userGrade, null, null, null)
                                            }),
                                            Triple("Français", Icons.Filled.MenuBook, {
                                                selectedFilter = "Français"
                                                onNavigateToSearch(null, userGrade, "Français", null, null)
                                            }),
                                            Triple("Maths", Icons.Filled.Calculate, {
                                                selectedFilter = "Maths"
                                                onNavigateToSearch(null, userGrade, "Mathématiques", null, null)
                                            }),
                                            Triple("SVT", Icons.Filled.Biotech, {
                                                selectedFilter = "SVT"
                                                onNavigateToSearch(null, userGrade, "SVT", null, null)
                                            }),
                                            Triple("Hist-Géo", Icons.Filled.School, {
                                                selectedFilter = "Hist-Géo"
                                                onNavigateToSearch(null, userGrade, "Histoire-Géographie", null, null)
                                            }),
                                            Triple("Romans", Icons.Filled.AutoStories, {
                                                selectedFilter = "Romans"
                                                onNavigateToNovels(null)
                                            })
                                        )
                                        else -> listOf(
                                            Triple("Tous", Icons.Filled.School, {
                                                selectedFilter = "Tous"
                                                onNavigateToSearch(null, userGrade, null, null, null)
                                            }),
                                            Triple("Maths", Icons.Filled.Calculate, {
                                                selectedFilter = "Maths"
                                                onNavigateToSearch(null, userGrade, "Mathématiques", null, null)
                                            }),
                                            Triple("PC", Icons.Filled.Science, {
                                                selectedFilter = "PC"
                                                onNavigateToSearch(null, userGrade, "Physique-Chimie", null, null)
                                            }),
                                            Triple("Français", Icons.Filled.MenuBook, {
                                                selectedFilter = "Français"
                                                onNavigateToSearch(null, userGrade, "Français", null, null)
                                            }),
                                            Triple("SVT", Icons.Filled.Biotech, {
                                                selectedFilter = "SVT"
                                                onNavigateToSearch(null, userGrade, "SVT", null, null)
                                            }),
                                            Triple("Romans", Icons.Filled.AutoStories, {
                                                selectedFilter = "Romans"
                                                onNavigateToNovels(null)
                                            })
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    dynamicFilterPills.forEach { (label, icon, onClick) ->
                                        HomeFilterPill(
                                            label = label,
                                            icon = icon,
                                            isSelected = selectedFilter == label,
                                            onClick = onClick
                                        )
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 5. SUBJECTS PROGRAM SHORTCUTS (MINIMALIST & CLEAN)
                            // -------------------------------------------------------------
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Matières",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                        IconButton(
                                            onClick = { onNavigateToSearch(null, userGrade, null, null, null) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = "Tout voir",
                                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    val userPreferredSubjectsList = remember(currentUser?.preferredSubjects) {
                                        currentUser?.preferredSubjects
                                            ?.split(",", ";", "/")
                                            ?.map { it.trim() }
                                            ?.filter { it.isNotBlank() }
                                            ?: emptyList()
                                    }

                                    val quickSubjects = remember(userGrade, userSeries, isTechnicalStudent, userPreferredSubjectsList) {
                                        val baseLevel = GradeMatcher.extractBaseLevel(userGrade)
                                        val defaultSubjects = when {
                                            isTechnicalStudent -> {
                                                val tech = GradeMatcher.extractTechnicalSeries(userGrade, userSeries)
                                                when (tech) {
                                                    "f3" -> listOf(
                                                        Triple("Électrotech.", "Électrotechnique", Icons.Filled.Build),
                                                        Triple("Schémas", "Schémas", Icons.Filled.Settings),
                                                        Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                        Triple("PC", "Physique-Chimie", Icons.Filled.Science)
                                                    )
                                                    "f1" -> listOf(
                                                        Triple("Génie Méc.", "Génie Mécanique", Icons.Filled.Build),
                                                        Triple("Dessin Tech.", "Dessin Technique", Icons.Filled.Settings),
                                                        Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                        Triple("PC", "Physique-Chimie", Icons.Filled.Science)
                                                    )
                                                    "g1", "g2" -> listOf(
                                                        Triple("Comptabilité", "Comptabilité", Icons.Filled.Calculate),
                                                        Triple("Économie", "Économie", Icons.Filled.MenuBook),
                                                        Triple("Français", "Français", Icons.Filled.MenuBook),
                                                        Triple("Maths", "Mathématiques", Icons.Filled.Calculate)
                                                    )
                                                    else -> listOf(
                                                        Triple("Technique", "Technique", Icons.Filled.Build),
                                                        Triple("Dessin Tech.", "Dessin Technique", Icons.Filled.Settings),
                                                        Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                        Triple("Français", "Français", Icons.Filled.MenuBook)
                                                    )
                                                }
                                            }
                                            baseLevel in listOf("6e", "5e") -> listOf(
                                                Triple("Français", "Français", Icons.Filled.MenuBook),
                                                Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                Triple("SVT", "SVT", Icons.Filled.Biotech),
                                                Triple("Hist-Géo", "Histoire-Géographie", Icons.Filled.School)
                                            )
                                            userSeries.contains("A", ignoreCase = true) || userGrade.endsWith("A", ignoreCase = true) || userSeries.contains("Littéraire", ignoreCase = true) -> listOf(
                                                Triple("Français", "Français", Icons.Filled.MenuBook),
                                                Triple("Philo", "Philosophie", Icons.Filled.AutoStories),
                                                Triple("Hist-Géo", "Histoire-Géographie", Icons.Filled.School),
                                                Triple("Anglais", "Anglais", Icons.Filled.AutoStories)
                                            )
                                            userSeries.contains("D", ignoreCase = true) || userGrade.endsWith("D", ignoreCase = true) -> listOf(
                                                Triple("SVT", "SVT", Icons.Filled.Biotech),
                                                Triple("PC", "Physique-Chimie", Icons.Filled.Science),
                                                Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                Triple("Français", "Français", Icons.Filled.MenuBook)
                                            )
                                            userSeries.contains("C", ignoreCase = true) || userGrade.endsWith("C", ignoreCase = true) -> listOf(
                                                Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                Triple("PC", "Physique-Chimie", Icons.Filled.Science),
                                                Triple("SVT", "SVT", Icons.Filled.Biotech),
                                                Triple("Français", "Français", Icons.Filled.MenuBook)
                                            )
                                            else -> listOf(
                                                Triple("Maths", "Mathématiques", Icons.Filled.Calculate),
                                                Triple("PC", "Physique-Chimie", Icons.Filled.Science),
                                                Triple("SVT", "SVT", Icons.Filled.Biotech),
                                                Triple("Français", "Français", Icons.Filled.MenuBook)
                                            )
                                        }

                                        if (userPreferredSubjectsList.isNotEmpty()) {
                                            // Helper mapping for user's selected subjects of interest
                                            fun mapSubjectToQuickItem(rawSubject: String): Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector> {
                                                val s = rawSubject.trim()
                                                val lower = s.lowercase()
                                                return when {
                                                    lower.startsWith("math") -> Triple("Maths", "Mathématiques", Icons.Filled.Calculate)
                                                    lower.startsWith("physique") || lower.contains("chimie") || lower == "pc" -> Triple("PC", "Physique-Chimie", Icons.Filled.Science)
                                                    lower.startsWith("svt") || lower.contains("biologie") || lower.contains("vie et de la terre") -> Triple("SVT", "SVT", Icons.Filled.Biotech)
                                                    lower.startsWith("français") || lower.startsWith("francais") || lower.contains("littérature") -> Triple("Français", "Français", Icons.Filled.MenuBook)
                                                    lower.startsWith("histoire") || lower.startsWith("géo") || lower.contains("hist-géo") || lower.contains("hist-geo") -> Triple("Hist-Géo", "Histoire-Géographie", Icons.Filled.School)
                                                    lower.startsWith("philo") -> Triple("Philo", "Philosophie", Icons.Filled.AutoStories)
                                                    lower.startsWith("anglais") || lower.startsWith("english") -> Triple("Anglais", "Anglais", Icons.Filled.AutoStories)
                                                    lower.startsWith("allemand") || lower.startsWith("deutsch") -> Triple("Allemand", "Allemand", Icons.Filled.AutoStories)
                                                    lower.startsWith("écono") || lower.startsWith("econo") || lower.contains("droit") || lower == "ses" -> Triple("Économie", s, Icons.Filled.MenuBook)
                                                    lower.startsWith("info") || lower.contains("technologie") || lower == "tic" -> Triple("Info.", "Informatique", Icons.Filled.Settings)
                                                    lower.contains("électrotech") || lower.contains("electrotech") -> Triple("Électrotech.", s, Icons.Filled.Build)
                                                    lower.contains("électron") || lower.contains("electron") -> Triple("Électronique", s, Icons.Filled.Settings)
                                                    lower.contains("mécanique") || lower.contains("mecanique") || lower.contains("construction") -> Triple("Génie Méc.", s, Icons.Filled.Build)
                                                    lower.contains("génie civil") || lower.contains("genie civil") || lower.contains("bâtiment") || lower.contains("batiment") -> Triple("Génie Civil", s, Icons.Filled.Build)
                                                    lower.contains("dessin") || lower.contains("dao") -> Triple("Dessin Tech.", s, Icons.Filled.Settings)
                                                    lower.contains("compta") || lower.contains("finance") -> Triple("Comptabilité", s, Icons.Filled.Calculate)
                                                    lower.contains("secrétariat") || lower.contains("secretariat") || lower.contains("communication") -> Triple("Secrétariat", s, Icons.Filled.Description)
                                                    lower.contains("schéma") || lower.contains("schema") -> Triple("Schémas", s, Icons.Filled.Settings)
                                                    else -> {
                                                        val short = if (s.length > 11) s.take(9) + "." else s
                                                        Triple(short, s, Icons.Filled.MenuBook)
                                                    }
                                                }
                                            }

                                            val customCards = userPreferredSubjectsList.map { mapSubjectToQuickItem(it) }
                                            val distinctCustom = customCards.distinctBy { it.second.lowercase() }
                                            if (distinctCustom.size >= 4) {
                                                distinctCustom.take(4)
                                            } else {
                                                val existingQueries = distinctCustom.map { it.second.lowercase() }.toSet()
                                                val remainingDefaults = defaultSubjects.filter { it.second.lowercase() !in existingQueries }
                                                (distinctCustom + remainingDefaults).take(4)
                                            }
                                        } else {
                                            defaultSubjects
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        quickSubjects.forEach { (subTitle, subQuery, subIcon) ->
                                            SubjectQuickCard(
                                                title = subTitle,
                                                subtitle = "",
                                                icon = subIcon,
                                                modifier = Modifier.weight(1f)
                                            ) { onNavigateToSearch(null, userGrade, subQuery, null, null) }
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 6. SUGGESTIONS RECOMMANDÉES PAR 2 (GRILLE DEUX PAR LIGNE)
                            // -------------------------------------------------------------

                            // En-tête des suggestions et sélecteur interactif de catégories
                            item {
                                Spacer(modifier = Modifier.height(18.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Suggestions pour toi",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { onNavigateToSearch(null, userGrade, null, null, null) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "Tout voir",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                contentDescription = null,
                                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Barre d'onglets de suggestions ergonomiques
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SuggestionCategoryPill(
                                        label = "Pour toi ($userGrade)",
                                        icon = Icons.Filled.School,
                                        isSelected = selectedSuggestionCategory == "POUR_TOI",
                                        onClick = { selectedSuggestionCategory = "POUR_TOI" }
                                    )
                                    SuggestionCategoryPill(
                                        label = "Épreuves & Sujets",
                                        icon = Icons.Filled.WorkspacePremium,
                                        isSelected = selectedSuggestionCategory == "EXAMS",
                                        onClick = { selectedSuggestionCategory = "EXAMS" }
                                    )
                                    if (tabScannedDocs.isNotEmpty()) {
                                        SuggestionCategoryPill(
                                            label = "Sujets scannés",
                                            icon = Icons.Filled.PhotoCamera,
                                            isSelected = selectedSuggestionCategory == "SCANNED",
                                            onClick = { selectedSuggestionCategory = "SCANNED" }
                                        )
                                    }
                                    SuggestionCategoryPill(
                                        label = "Cours & Fiches",
                                        icon = Icons.Filled.MenuBook,
                                        isSelected = selectedSuggestionCategory == "COURSES",
                                        onClick = { selectedSuggestionCategory = "COURSES" }
                                    )
                                    SuggestionCategoryPill(
                                        label = "Les Incontournables",
                                        icon = Icons.Filled.Star,
                                        isSelected = selectedSuggestionCategory == "TOP",
                                        onClick = { selectedSuggestionCategory = "TOP" }
                                    )
                                    if (tabNovelDocs.isNotEmpty()) {
                                        SuggestionCategoryPill(
                                            label = "Romans & Littérature",
                                            icon = Icons.Filled.AutoStories,
                                            isSelected = selectedSuggestionCategory == "NOVELS",
                                            onClick = { selectedSuggestionCategory = "NOVELS" }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            // Grille 2 par 2 des cartes de suggestions dédoublonnées
                            if (currentTabDocs.isNotEmpty()) {
                                val chunkedDocs = currentTabDocs.take(24).chunked(2)
                                items(chunkedDocs, key = { pair -> "grid_${selectedSuggestionCategory}_${pair.first().id}" }) { pair ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        for (doc in pair) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                CompactGridSuggestedCard(
                                                    document = doc,
                                                    onClick = { onNavigateToDetail(doc.id) },
                                                    onReadClick = { onNavigateToReader(doc.id, 1) },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                        if (pair.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (currentTabDocs.size > 24) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val docTypeFilter = when (selectedSuggestionCategory) {
                                                        "EXAMS" -> "Examen"
                                                        "COURSES" -> "Cours"
                                                        "NOVELS" -> "Roman"
                                                        else -> null
                                                    }
                                                    onNavigateToSearch(null, userGrade, null, docTypeFilter, null)
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    text = "Voir tout dans cette catégorie",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                item(key = "home_empty_tab_card") {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isDark) DarkGlassSurface else LightGlassSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isDark) DarkGlassBorder else LightGlassBorder
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 18.dp, vertical = 20.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.AutoStories,
                                                contentDescription = null,
                                                tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                modifier = Modifier.size(30.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = "Aucun document affiché ici pour l'instant",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Actualise le catalogue pour charger les ressources disponibles.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(12.dp))
                                            OutlinedButton(
                                                onClick = { viewModel.refreshHomeContent() },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Actualiser",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(14.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Button(
                                        onClick = onNavigateToLibrary,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .widthIn(max = 560.dp)
                                            .height(48.dp)
                                            .testTag("btn_navigate_library_from_home"),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                            contentColor = if (isDark) IndigoDark else Color.White
                                        ),
                                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.LocalLibrary,
                                            contentDescription = null,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Explorer toute la bibliothèque",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }
                    }
                }
                }
            }

            if (hasAnyOverlayOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x550F172A))
                )
            }

            when (val modal = activeModalPopup) {
                is HomeModalPopup.CompositionPromo -> {
                    CompositionPeriodAdDialog(
                        onDismiss = {
                            activeModalPopup = null
                            sharedPrefs.edit().putBoolean(promoDismissKey, true).apply()
                        },
                        onShare = {
                            activeModalPopup = null
                            sharedPrefs.edit().putBoolean(promoDismissKey, true).apply()
                            onNavigateToScan()
                        }
                    )
                }
                is HomeModalPopup.AcademicPromo -> {
                    if (currentUser != null) {
                        AcademicPromotionDialog(
                            proposal = modal.proposal,
                            onConfirm = { selectedGrade, selectedSeries ->
                                scope.launch {
                                    val success = AcademicProgressionManager.confirmPromotion(
                                        context = context,
                                        user = currentUser,
                                        newGrade = selectedGrade,
                                        newSeries = selectedSeries,
                                        authRepository = authRepository
                                    )
                                    if (success) {
                                        snackbarHostState.showSnackbar("Classe mise à jour : $selectedGrade")
                                    }
                                    activeModalPopup = null
                                }
                            },
                            onModifyManually = {
                                activeModalPopup = null
                                onOpenGradePicker()
                            },
                            onDismissLater = {
                                AcademicProgressionManager.dismissPromotionForNow(context, currentUser.id)
                                activeModalPopup = null
                            }
                        )
                    }
                }
                is HomeModalPopup.SecretQuestionSetup -> {
                    if (currentUser != null) {
                        SecretQuestionSetupDialog(
                            onSave = { question, answer ->
                                val res = authRepository.updateSecretRecovery(question, answer)
                                if (res.isSuccess) {
                                    SecretQuestionPromptManager.markHandled(context, currentUser.id, deferred = false)
                                    activeModalPopup = null
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Question secrète enregistrée avec succès.")
                                    }
                                }
                                res
                            },
                            onPostpone = {
                                SecretQuestionPromptManager.markHandled(context, currentUser.id, deferred = true)
                                activeModalPopup = null
                            }
                        )
                    }
                }
                is HomeModalPopup.WelcomeBack -> {
                    WelcomeBackDialog(
                        studentName = studentName,
                        userGrade = userGrade,
                        userSeries = userSeries,
                        summary = modal.summary,
                        onDismiss = {
                            WelcomeBackManager.markWelcomeBackDisplayed(context, currentUser?.id)
                            activeModalPopup = null
                        },
                        onExploreNewDocs = {
                            WelcomeBackManager.markWelcomeBackDisplayed(context, currentUser?.id)
                            activeModalPopup = null
                            scope.launch {
                                homeListState.animateScrollToItem(index = 5)
                            }
                        }
                    )
                }
                is HomeModalPopup.FulfilledDoc -> {
                    val req = modal.request
                    FulfilledDocumentDialog(
                        request = req,
                        onConsult = {
                            val docId = req.fulfilledDocId
                            scope.launch {
                                repository.markRequestNotified(req.id)
                                activeModalPopup = null
                            }
                            if (!docId.isNullOrBlank()) {
                                onNavigateToReader(docId, 1)
                            } else {
                                onNavigateToSearch(req.queryTitle, null, null, null, null)
                            }
                        },
                        onDismiss = {
                            scope.launch {
                                repository.markRequestNotified(req.id)
                                activeModalPopup = null
                            }
                        }
                    )
                }
                null -> Unit
            }

            if (showNotificationsTrayModal) {
                val modalUserId = currentUser?.id ?: "student_mohamed_1"
                val notifsList by repository.getNotifications(modalUserId).collectAsStateWithLifecycle(initialValue = emptyList())
                val studentRequests by repository.getStudentDocumentRequests(modalUserId).collectAsStateWithLifecycle(initialValue = emptyList())
                NotificationsTrayModal(
                    notifications = notifsList,
                    onDismiss = { showNotificationsTrayModal = false },
                    onMarkAllAsRead = {
                        scope.launch {
                            currentUser?.id?.let { repository.markAllNotificationsAsRead(it) }
                        }
                    },
                    onClearAll = {
                        scope.launch {
                            currentUser?.id?.let { repository.deleteAllNotificationsForUser(it) }
                        }
                    },
                    onNotificationClick = { notif ->
                        showNotificationsTrayModal = false
                        if (!notif.targetDocId.isNullOrBlank()) {
                            onNavigateToDetail(notif.targetDocId)
                        } else when (notif.type) {
                            "CAURIS" -> activeCelebrationPopup = RewardPopupType.CAURIS_MONETIZATION
                            "STREAK" -> activeCelebrationPopup = RewardPopupType.STREAK
                            "HOMEWORK" -> activeCelebrationPopup = RewardPopupType.HOMEWORK_REMINDER
                            else -> onNavigateToNotifications()
                        }
                    },
                    documentRequests = studentRequests,
                    onOpenFulfilledDocument = { req ->
                        val docId = req.fulfilledDocId
                        if (!docId.isNullOrBlank()) {
                            showNotificationsTrayModal = false
                            scope.launch { repository.markRequestNotified(req.id) }
                            onNavigateToDetail(docId)
                        }
                    },
                    onDeleteDocumentRequest = { requestId ->
                        scope.launch {
                            repository.deleteDocumentRequest(requestId)
                        }
                    }
                )
            }

            activeCelebrationPopup?.let { popupType ->
                CelebrationRewardDialog(
                    type = popupType,
                    onDismiss = { activeCelebrationPopup = null },
                    onAction = {
                        val type = activeCelebrationPopup
                        activeCelebrationPopup = null
                        if (type == RewardPopupType.CAURIS_MONETIZATION) {
                            onNavigateToUpload()
                        } else if (type == RewardPopupType.HOMEWORK_REMINDER) {
                            onNavigateToSearch("Devoir", userGrade, null, "Devoir", null)
                        }
                    }
                )
            }
        }
    }
}

// =========================================================================
// CLEAN, ELEGANT SUB-COMPONENTS FOR HOME SCREEN
// =========================================================================

@Composable
fun HomeNovelsAccessCard(
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .testTag("home_card_novels_access"),
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF0284C7), Color(0xFF6366F1))
                    )
                )
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoStories,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Romans",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeFilterPill(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (isDark) Color(0xFF1E293B) else SkyBlueContainer
        } else {
            if (isDark) DarkGlassSurface else LightGlassSurface
        },
        animationSpec = tween(200),
        label = "pill_bg"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (isDark) SkyBlueLight else AcademicBluePrimary
        } else {
            if (isDark) DarkGlassBorder else LightGlassBorder
        },
        animationSpec = tween(200),
        label = "pill_border"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (isDark) SkyBlueLight else SkyBlueOnContainer
        } else {
            if (isDark) DarkTextSecondary else LightTextSecondary
        },
        animationSpec = tween(200),
        label = "pill_content"
    )

    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        shadowElevation = if (isDark || !isSelected) 0.dp else 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor
            )
        }
    }
}

@Composable
private fun SubjectQuickCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .border(
                BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                RoundedCornerShape(14.dp)
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) DarkGlassSurface else LightGlassSurface,
        shadowElevation = if (isDark) 0.dp else 1.5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF0F172A) else SkyBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun HeroCarouselSlide(
    slideIndex: Int,
    onAskAi: () -> Unit,
    onExplore: () -> Unit,
    onReadNovels: () -> Unit = {},
    onSlideSelected: (Int) -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val currentIdx = slideIndex % 5

    val imageRes = when (currentIdx) {
        0 -> R.drawable.img_banner_exam_success_1787227457652
        1 -> R.drawable.onboarding_library_1786750924660
        2 -> R.drawable.onboarding_ai_tutor_1786750938473
        3 -> R.drawable.img_banner_burkina_education_1787227424468
        else -> R.drawable.img_banner_offline_study_1787227472150
    }

    val title = when (currentIdx) {
        0 -> "Annales & Examens"
        1 -> "Romans & Lectures"
        2 -> "Tuteur"
        3 -> "Manuels & Cours"
        else -> "Mode Hors-ligne"
    }

    val subtitle = when (currentIdx) {
        0 -> "Sujets & corrigés types"
        1 -> "Sélection littéraire"
        2 -> "Aide aux devoirs"
        3 -> "Tous les programmes"
        else -> "Lecture sans connexion"
    }

    val buttonLabel = when (currentIdx) {
        1 -> "Lire"
        2 -> "Tuteur"
        else -> "Explorer"
    }

    val slideIcon = when (currentIdx) {
        0 -> Icons.Filled.School
        1 -> Icons.Filled.AutoStories
        2 -> Icons.Filled.Psychology
        3 -> Icons.Filled.MenuBook
        else -> Icons.Filled.CloudDownload
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 115.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(
                1.dp,
                if (isDark) DarkGlassBorder else Color(0x33FFFFFF),
                RoundedCornerShape(18.dp)
            ),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A),
        shadowElevation = 3.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 115.dp)
                .height(IntrinsicSize.Min)
        ) {
            // Background Illustration Image with crossfade
            Crossfade(
                targetState = imageRes,
                animationSpec = tween(500),
                label = "hero_bg_image",
                modifier = Modifier.matchParentSize()
            ) { targetRes ->
                Image(
                    painter = painterResource(id = targetRes),
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            // High-Contrast Refined Horizontal Gradient Scrim for crisp readability
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF00B1120),
                                Color(0xC00B1120),
                                Color(0x300284C7)
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Content: Icon Badge + Title + Subtitle + Dots
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.20f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = slideIcon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            fontSize = 11.5.sp,
                            color = Color(0xFFE2E8F0),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(7.dp))
                        // Indicator Dots (5 dots)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (i in 0 until 5) {
                                Box(
                                    modifier = Modifier
                                        .size(
                                            width = if (i == currentIdx) 16.dp else 5.dp,
                                            height = 4.dp
                                        )
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (i == currentIdx) SkyBlueLight else Color.White.copy(alpha = 0.40f)
                                        )
                                        .clickable { onSlideSelected(i) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Compact Action Pill
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (currentIdx == 1) Color(0xFF22C55E) else SkyBlueLight,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            when (currentIdx) {
                                1 -> onReadNovels()
                                2 -> onAskAi()
                                else -> onExplore()
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = buttonLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (currentIdx == 1) Color.White else IndigoDark
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = if (currentIdx == 1) Color.White else IndigoDark,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompositionPeriodAdDialog(
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    val isDark = ThemeState.isDarkMode

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
                .padding(vertical = 20.dp)
                .testTag("dialog_composition_period_ad"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF0F172A) else Color.White
            ),
            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header style bannière publicitaire officielle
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
                                Text("📢", fontSize = 24.sp)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFF59E0B)
                                ) {
                                    Text(
                                        text = "SPÉCIAL COMPOSITIONS",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.Black,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "Partagez vos Sujets",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                        }

                        // Bouton fermer ✕ en haut à droite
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

                // Contenu annonce
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Les lycées et collèges du Burkina Faso passent leurs compositions. Prenez 30 secondes pour photographier votre épreuve et aidez vos camarades à réviser !",
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1E293B) else Color(0xFFF0FDF4),
                        border = BorderStroke(1.dp, Color(0xFF16A34A).copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "🏆 Trophées & Badges à débloquer :",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🏅", fontSize = 15.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Badge « Premier Partage » (1 sujet)", fontSize = 12.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🌟", fontSize = 15.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Badge « Solidaire » (3 sujets)", fontSize = 12.sp, color = if (isDark) DarkTextSecondary else LightTextSecondary)
                            }
                        }
                    }

                    // Boutons courts et stables pour tous les formats d'écrans
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("btn_close_composition_ad"),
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
                            onClick = onShare,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("btn_share_composition_ad"),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Partager",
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
