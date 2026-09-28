package com.example.ui.screens.home

import android.Manifest
import android.os.Build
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.DocumentEntity
import com.example.data.model.EducationTaxonomy
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.CompactBookRowItem
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.*
import com.example.util.NotificationManagerHelper
import com.example.util.PdfThumbnailHelper
import kotlinx.coroutines.delay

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
    onOpenGradePicker: () -> Unit = {}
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

    // Notification Permission Launcher for Android 13+ (API 33+)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            NotificationManagerHelper.sendSystemNotification(
                context = context,
                title = "Bienvenue sur BiblioBF",
                message = "Vos rappels de révisions et annales d'examens sont maintenant activés !"
            )
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val currentState = uiState
        if (currentState is HomeUiState.Success) {
            currentState.currentUser?.id?.let { uid ->
                NotificationManagerHelper.setupInitialStudyReminders(context, repository, uid)
            }
        }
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
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                        strokeWidth = 3.dp
                    )
                }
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
                            onClick = { viewModel.triggerCloudSync() },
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
            val studentName = currentUser?.firstName?.takeIf { it.isNotBlank() } ?: "Élève"
            val recommendedDocs = state.recommendedDocs
            val popularDocs = state.popularDocs
            val recentDocs = state.recentDocs
            val unreadNotifs = state.unreadNotifsCount

            // Time-based greeting logic
            val currentHour = remember {
                java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            }
            val greetingText = when {
                currentHour in 5..11 -> AppStrings.t("home_greeting_morning")
                currentHour in 12..17 -> AppStrings.t("home_greeting_afternoon")
                else -> AppStrings.t("home_greeting_evening")
            }

            val examDocs = remember(recentDocs, recommendedDocs) {
                (recentDocs + recommendedDocs)
                    .filter {
                        it.category.contains("Examen", ignoreCase = true) ||
                        it.category.contains("Sujet", ignoreCase = true) ||
                        it.title.contains("BEPC", ignoreCase = true) ||
                        it.title.contains("BAC", ignoreCase = true) ||
                        it.docType.contains("Examen", ignoreCase = true)
                    }
                    .distinctBy { it.id }
            }

            val novelDocs = remember(recentDocs, recommendedDocs) {
                (recentDocs + recommendedDocs)
                    .filter {
                        it.docType.equals("Roman", ignoreCase = true) ||
                        it.category.equals("Roman", ignoreCase = true) ||
                        it.category in EducationTaxonomy.NOVEL_GENRES
                    }
                    .distinctBy { it.id }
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
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        floatingActionButton = {
                            ExtendedFloatingActionButton(
                                onClick = { onNavigateToAiAssistant(null, null) },
                                expanded = !isBrowsingContent,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Filled.SmartToy,
                                        contentDescription = "Assistant IA",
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
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .padding(bottom = 72.dp)
                                    .testTag("fab_ai_assistant")
                            )
                        },
                        containerColor = Color.Transparent
                    ) { paddingValues ->
                        LazyColumn(
                            state = homeListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues)
                                .statusBarsPadding()
                                .testTag("screen_home"),
                            contentPadding = PaddingValues(bottom = 96.dp)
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
                                        modifier = Modifier.clickable { onOpenGradePicker() }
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

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Biblio",
                                                    fontWeight = FontWeight.Black,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    fontSize = 20.sp,
                                                    letterSpacing = (-0.5).sp
                                                )
                                                Text(
                                                    text = "BF",
                                                    fontWeight = FontWeight.Black,
                                                    color = if (isDark) SkyBlueLight else AcademicBluePrimary,
                                                    fontSize = 20.sp,
                                                    letterSpacing = (-0.5).sp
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
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "Bibliothèque Scolaire du Faso",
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
                                                .clickable(onClick = onNavigateToNotifications)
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
                                            text = "$studentName 👋",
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
                                                text = "Filtrer",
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
                            // 4. QUICK FILTER PILLS (FLUID SELECTION)
                            // -------------------------------------------------------------
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HomeFilterPill(
                                        label = "Tous",
                                        icon = Icons.Filled.School,
                                        isSelected = selectedFilter == "Tous"
                                    ) {
                                        selectedFilter = "Tous"
                                        onNavigateToSearch(null, null, null, null, null)
                                    }
                                    HomeFilterPill(
                                        label = "Romans",
                                        icon = Icons.Filled.AutoStories,
                                        isSelected = selectedFilter == "Romans"
                                    ) {
                                        selectedFilter = "Romans"
                                        onNavigateToNovels(null)
                                    }
                                    HomeFilterPill(
                                        label = "BEPC",
                                        icon = Icons.Filled.WorkspacePremium,
                                        isSelected = selectedFilter == "BEPC"
                                    ) {
                                        selectedFilter = "BEPC"
                                        onNavigateToSearch("BEPC", "3e", null, "Examen", null)
                                    }
                                    HomeFilterPill(
                                        label = "BAC",
                                        icon = Icons.Filled.WorkspacePremium,
                                        isSelected = selectedFilter == "BAC"
                                    ) {
                                        selectedFilter = "BAC"
                                        onNavigateToSearch("BAC", "Terminale", null, "Examen", null)
                                    }
                                    HomeFilterPill(
                                        label = "Maths",
                                        icon = Icons.Filled.Calculate,
                                        isSelected = selectedFilter == "Maths"
                                    ) {
                                        selectedFilter = "Maths"
                                        onNavigateToSearch(null, null, "Mathématiques", null, null)
                                    }
                                    HomeFilterPill(
                                        label = "PC",
                                        icon = Icons.Filled.Science,
                                        isSelected = selectedFilter == "PC"
                                    ) {
                                        selectedFilter = "PC"
                                        onNavigateToSearch(null, null, "Physique-Chimie", null, null)
                                    }
                                    HomeFilterPill(
                                        label = "SVT",
                                        icon = Icons.Filled.Biotech,
                                        isSelected = selectedFilter == "SVT"
                                    ) {
                                        selectedFilter = "SVT"
                                        onNavigateToSearch(null, null, "SVT", null, null)
                                    }
                                    HomeFilterPill(
                                        label = "Français",
                                        icon = Icons.Filled.MenuBook,
                                        isSelected = selectedFilter == "Français"
                                    ) {
                                        selectedFilter = "Français"
                                        onNavigateToSearch(null, null, "Français", null, null)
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
                                            text = "Matières principales",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                        Text(
                                            text = "Programme Faso",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SubjectQuickCard(
                                            title = "Maths",
                                            subtitle = "Algèbre & Géo",
                                            icon = Icons.Filled.Calculate,
                                            modifier = Modifier.weight(1f)
                                        ) { onNavigateToSearch(null, null, "Mathématiques", null, null) }

                                        SubjectQuickCard(
                                            title = "PC",
                                            subtitle = "Physique & Ch.",
                                            icon = Icons.Filled.Science,
                                            modifier = Modifier.weight(1f)
                                        ) { onNavigateToSearch(null, null, "Physique-Chimie", null, null) }

                                        SubjectQuickCard(
                                            title = "SVT",
                                            subtitle = "Bio & Géologie",
                                            icon = Icons.Filled.Biotech,
                                            modifier = Modifier.weight(1f)
                                        ) { onNavigateToSearch(null, null, "SVT", null, null) }

                                        SubjectQuickCard(
                                            title = "Français",
                                            subtitle = "Gramm. & Textes",
                                            icon = Icons.Filled.MenuBook,
                                            modifier = Modifier.weight(1f)
                                        ) { onNavigateToSearch(null, null, "Français", null, null) }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 6. RECOMMENDED FOR YOU (CLASS-SPECIFIC)
                            // -------------------------------------------------------------
                            if (recommendedDocs.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Recommandés pour ta classe ($userGrade)",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Sélection officielle selon le programme burkinabè",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        TextButton(
                                            onClick = { onNavigateToSearch(null, userGrade, null, null, null) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Voir tout",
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

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(recommendedDocs.take(15), key = { it.id }) { doc ->
                                            CompactBookRowItem(
                                                document = doc,
                                                onClick = { onNavigateToDetail(doc.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // SECTION LES PLUS TÉLÉCHARGÉS (STATISTIQUES & POPULARITÉ)
                            // -------------------------------------------------------------
                            if (popularDocs.isNotEmpty()) {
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
                                                    imageVector = Icons.Filled.FileDownload,
                                                    contentDescription = null,
                                                    tint = AcademicBluePrimary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Les plus téléchargés",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "Documents les plus consultés et les mieux notés",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        TextButton(
                                            onClick = { onNavigateToSearch(null, null, null, null, "POPULAR") },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Voir tout",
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

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(popularDocs.take(15), key = { it.id }) { doc ->
                                            CompactBookRowItem(
                                                document = doc,
                                                onClick = { onNavigateToDetail(doc.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // SECTION ROMANS & LITTÉRATURE (POUR TOUS LES GOÛTS)
                            // -------------------------------------------------------------
                            if (novelDocs.isNotEmpty()) {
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
                                                    Icons.Filled.AutoStories,
                                                    contentDescription = null,
                                                    tint = Color(0xFF16A34A),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Romans & Littérature",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "Pour tous les goûts • Recommandés par les élèves littéraires",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        TextButton(
                                            onClick = { onNavigateToNovels(null) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Explorer",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF16A34A)
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                    contentDescription = null,
                                                    tint = Color(0xFF16A34A),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(novelDocs.take(15), key = { it.id }) { doc ->
                                            CompactBookRowItem(
                                                document = doc,
                                                onClick = { onNavigateToDetail(doc.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 7. ANNALES & EXAMS SECTION (BEPC & BAC)
                            // -------------------------------------------------------------
                            if (examDocs.isNotEmpty()) {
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
                                            Text(
                                                text = "Annales & Épreuves d'Examens",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Épreuves officielles passées et corrigés types",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        TextButton(
                                            onClick = { onNavigateToSearch("Examen", null, null, "Examen", null) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Voir tout",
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

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(examDocs.take(15), key = { it.id }) { doc ->
                                            CompactBookRowItem(
                                                document = doc,
                                                onClick = { onNavigateToDetail(doc.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            // -------------------------------------------------------------
                            // 8. RECENT DOCUMENTS FEED
                            // -------------------------------------------------------------
                            if (recentDocs.isNotEmpty()) {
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
                                            Text(
                                                text = "Dernières publications",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Fichiers et manuels récemment ajoutés",
                                                fontSize = 11.5.sp,
                                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        TextButton(
                                            onClick = { onNavigateToSearch(null, null, null, null, null) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "Explorer",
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

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(recentDocs.take(15), key = { it.id }) { doc ->
                                            CompactBookRowItem(
                                                document = doc,
                                                onClick = { onNavigateToDetail(doc.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// CLEAN, ELEGANT SUB-COMPONENTS FOR HOME SCREEN
// =========================================================================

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
            .height(78.dp)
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
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color(0xFF0F172A) else SkyBlueContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (isDark) SkyBlueLight else AcademicBluePrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                maxLines = 1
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
    val currentIdx = slideIndex % 5

    val imageRes = when (currentIdx) {
        0 -> R.drawable.img_banner_exam_success_1787227457652
        1 -> R.drawable.img_banner_burkina_education_1787227424468
        2 -> R.drawable.img_banner_ai_tutor_1787227442391
        3 -> R.drawable.img_banner_offline_study_1787227472150
        else -> R.drawable.img_banner_burkina_education_1787227424468
    }

    val title = when (currentIdx) {
        0 -> "Annales & examens nationaux"
        1 -> "Grande Sélection de Romans 📖"
        2 -> "Tuteur Scolaire IA Faso"
        3 -> "Programme officiel burkinabè"
        else -> "Documents 100% hors-ligne"
    }

    val subtitle = when (currentIdx) {
        0 -> "Sujets et corrigés types du BEPC & BAC"
        1 -> "Classiques, littérature burkinabè & coups de cœur pour tous les goûts"
        2 -> "Explications claires et exercices résolus"
        3 -> "Manuels officiels de la 6e à la Terminale"
        else -> "Télécharge tes PDF et révise sans connexion"
    }

    val buttonLabel = when (currentIdx) {
        1 -> "Lire Romans"
        2 -> "Demander à l'IA"
        else -> "Explorer"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(138.dp)
            .clip(RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0F172A),
        shadowElevation = 3.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Background Image with crossfade
            Crossfade(
                targetState = imageRes,
                animationSpec = tween(500),
                label = "hero_bg"
            ) { targetRes ->
                Image(
                    painter = painterResource(id = targetRes),
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            // High-Contrast Refined Light Blue Scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF20B1120),
                                Color(0xCC0B1120),
                                Color(0x600284C7)
                            )
                        )
                    )
            )

            // Content Overlay
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Color(0xFFE2E8F0),
                        maxLines = 2,
                        lineHeight = 16.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Indicator Dots (5 dots)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 0 until 5) {
                            Box(
                                modifier = Modifier
                                    .size(
                                        width = if (i == currentIdx) 16.dp else 6.dp,
                                        height = 4.dp
                                    )
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (i == currentIdx) SkyBlueLight else Color.White.copy(alpha = 0.4f)
                                    )
                                    .clickable { onSlideSelected(i) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (currentIdx == 1) Color(0xFF22C55E) else SkyBlueLight,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            when (currentIdx) {
                                1 -> onReadNovels()
                                2 -> onAskAi()
                                else -> onExplore()
                            }
                        }
                ) {
                    Text(
                        text = buttonLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (currentIdx == 1) Color.White else IndigoDark,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
