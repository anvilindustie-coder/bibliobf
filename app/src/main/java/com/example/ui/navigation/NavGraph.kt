package com.example.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.LightBackground
import com.example.ui.theme.ThemeState
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.components.BibliobfBottomBar
import com.example.ui.components.GradePickerDialog
import com.example.ui.screens.about.AboutScreen
import com.example.ui.screens.admin.AdminDashboardScreen
import com.example.ui.screens.assistant.AiAssistantScreen
import com.example.ui.screens.auth.AuthScreen
import com.example.ui.screens.detail.DocumentDetailScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.learn.LearnHubScreen
import com.example.ui.screens.library.LibraryScreen
import com.example.ui.screens.notifications.NotificationsScreen
import com.example.ui.screens.novels.NovelsScreen
import com.example.ui.screens.onboarding.ProfileSetupScreen
import com.example.ui.screens.onboarding.WelcomeScreen
import com.example.ui.screens.profile.ProfileScreen
import com.example.ui.screens.reader.PdfReaderScreen
import com.example.ui.screens.search.SearchScreen
import com.example.ui.screens.splash.SplashScreen
import com.example.ui.screens.upload.UploadScreen
import kotlinx.coroutines.launch

@Composable
fun BibliobfNavGraph(
    repository: BibliobfRepository,
    authRepository: AuthRepository,
    navController: NavHostController = rememberNavController()
) {
    val coroutineScope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val context = androidx.compose.ui.platform.LocalContext.current
    var showGradePicker by remember { mutableStateOf(false) }
    val currentUser by authRepository.getCurrentUserFlow().collectAsState(initial = null)
    val sharedUris by com.example.util.SharedImportManager.pendingSharedUris.collectAsStateWithLifecycle(initialValue = emptyList())

    val updateInfo by com.example.util.AppUpdateChecker.liveUpdateInfo.collectAsStateWithLifecycle()
    val pendingAdminPopup by com.example.util.AdminPopupManager.currentPopup.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        com.example.util.AudioHapticFeedbackHelper.ensureInitialized(context)
    }

    LaunchedEffect(currentUser?.id) {
        try {
            com.example.util.AppUpdateChecker.checkForUpdate(context, forceNetwork = true)
        } catch (_: Throwable) {}
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, currentUser?.id) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                com.example.util.AppUpdateChecker.triggerBackgroundCheck(context, forceNetwork = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Panneau de vérification et de choix de catégorie avant importation des documents partagés de l'extérieur
    if (sharedUris.isNotEmpty()) {
        com.example.ui.components.SharedImportVerificationSheet(
            uris = sharedUris,
            currentUser = currentUser,
            repository = repository,
            onDismiss = {
                com.example.util.SharedImportManager.clearPending()
            },
            onImportCompleted = { count, isNovels ->
                if (isNovels) {
                    navController.navigate(Screen.Novels.route) {
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate(Screen.Library.route) {
                        launchSingleTop = true
                    }
                }
            }
        )
    }

    val isHomePopupActive by com.example.util.UiOverlayCoordinator.isHomePopupActive.collectAsStateWithLifecycle()

    LaunchedEffect(currentUser?.id) {
        if (com.example.util.UiOverlayCoordinator.isWithinPostAuthGrace(currentUser?.id)) {
            repository.clearNewlyUnlockedBadge()
        }
    }

    // Pop-up de célébration animée pour les trophées réels débloqués (jamais superposé aux modales d'accueil ou écrans d'auth)
    val newlyUnlockedBadge by repository.newlyUnlockedBadgeFlow.collectAsStateWithLifecycle()
    val isAuthOrOnboardingRoute = currentRoute == null ||
        currentRoute == Screen.Splash.route ||
        currentRoute == Screen.Welcome.route ||
        currentRoute == Screen.Auth.route ||
        currentRoute.startsWith("auth") ||
        currentRoute == Screen.ProfileSetup.route

    LaunchedEffect(isAuthOrOnboardingRoute) {
        com.example.util.AppForegroundTracker.setRouteEligibleForPopup(!isAuthOrOnboardingRoute)
    }

    val canShowBadgeCelebration = newlyUnlockedBadge != null &&
        !isHomePopupActive &&
        sharedUris.isEmpty() &&
        !showGradePicker &&
        !isAuthOrOnboardingRoute

    if (canShowBadgeCelebration) {
        newlyUnlockedBadge?.let { badge ->
            com.example.ui.components.BadgeCelebrationDialog(
                badge = badge,
                onDismiss = {
                    repository.clearNewlyUnlockedBadge()
                }
            )
        }
    }

    val canShowUpdateDialog = updateInfo?.hasUpdate == true &&
        !isAuthOrOnboardingRoute &&
        sharedUris.isEmpty() &&
        !showGradePicker &&
        !isHomePopupActive &&
        !canShowBadgeCelebration

    if (canShowUpdateDialog) {
        updateInfo?.let { info ->
            com.example.ui.components.AppUpdateDialog(
                updateInfo = info,
                onDismissLater = {
                    com.example.util.AppUpdateChecker.markUpdatePromptDismissed(
                        context = context,
                        versionCode = info.latestVersionCode,
                        updatedAtMillis = info.updatedAtMillis
                    )
                },
                onDismissAfterAction = {
                    com.example.util.AppUpdateChecker.clearActivePrompt()
                }
            )
        }
    }

    val isAdminRoute = currentRoute == Screen.AdminDashboard.route
    val canShowAdminPopup = pendingAdminPopup != null &&
        !isAuthOrOnboardingRoute &&
        !isAdminRoute &&
        sharedUris.isEmpty() &&
        !showGradePicker &&
        !isHomePopupActive &&
        !canShowBadgeCelebration &&
        !canShowUpdateDialog

    if (canShowAdminPopup) {
        pendingAdminPopup?.let { popup ->
            com.example.ui.components.AdminBroadcastPopupDialog(
                popup = popup,
                onDismiss = {
                    com.example.util.AdminPopupManager.markDismissed(
                        context = context,
                        popupId = popup.id,
                        userId = currentUser?.id
                    )
                },
                onOpenDocument = { docId ->
                    navController.navigate(Screen.DocumentDetail.createRoute(docId)) {
                        launchSingleTop = true
                    }
                }
            )
        }
    }

    // Direct routing to document when tapped from a smart notification
    val pendingNotifDocId by com.example.util.PendingNotificationManager.pendingDocId.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNotifDocId) {
        val targetId = pendingNotifDocId
        if (!targetId.isNullOrBlank()) {
            com.example.util.PendingNotificationManager.consumePendingDocId()
            navController.navigate(Screen.DocumentDetail.createRoute(targetId)) {
                launchSingleTop = true
            }
        }
    }

    // Start destination is the animated Splash Screen
    val startDestination = Screen.Splash.route

    // Show Bottom Bar on standard main screens
    val shouldShowBottomBar = currentRoute != null && (
        currentRoute == Screen.Home.route ||
        currentRoute == Screen.Search.route ||
        currentRoute.startsWith("search") ||
        currentRoute == Screen.Upload.route ||
        currentRoute.startsWith("upload") ||
        currentRoute == Screen.Library.route ||
        currentRoute == Screen.Learn.route ||
        currentRoute == Screen.Profile.route
    )

    fun navigateToTopLevel(rawRoute: String) {
        val targetRoute = when (rawRoute) {
            "home", Screen.Home.route -> Screen.Home.route
            "search", Screen.Search.route -> Screen.Search.createRoute()
            "upload", Screen.Upload.route -> Screen.Upload.createRoute()
            "library", Screen.Library.route -> Screen.Library.route
            "learn", Screen.Learn.route -> Screen.Learn.route
            "profile", Screen.Profile.route -> Screen.Profile.route
            else -> rawRoute
        }
        val alreadyOnTarget = when {
            targetRoute == Screen.Home.route -> currentRoute == Screen.Home.route
            targetRoute == Screen.Library.route -> currentRoute == Screen.Library.route
            targetRoute == Screen.Learn.route -> currentRoute == Screen.Learn.route
            targetRoute == Screen.Profile.route -> currentRoute == Screen.Profile.route
            rawRoute == "search" -> currentRoute?.startsWith("search") == true
            rawRoute == "upload" -> currentRoute?.startsWith("upload") == true
            else -> currentRoute == targetRoute
        }
        if (alreadyOnTarget) return

        if (targetRoute == Screen.Home.route) {
            val popped = navController.popBackStack(Screen.Home.route, inclusive = false)
            if (!popped || navController.currentBackStackEntry?.destination?.route != Screen.Home.route) {
                navController.navigate(Screen.Home.route) {
                    popUpTo(navController.graph.id) {
                        inclusive = true
                    }
                    launchSingleTop = true
                }
            }
        } else {
            val anchorId = runCatching {
                navController.getBackStackEntry(Screen.Home.route).destination.id
            }.getOrNull() ?: navController.graph.id
            navController.navigate(targetRoute) {
                popUpTo(anchorId) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isDarkMode) DarkBackground else LightBackground)
    ) {
        val useNavigationRail = shouldShowBottomBar && maxWidth >= 700.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                com.example.ui.components.BibliobfNavigationRail(
                    currentRoute = currentRoute,
                    onNavigate = { route -> navigateToTopLevel(route) }
                )
            }

            Scaffold(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                containerColor = if (ThemeState.isDarkMode) DarkBackground else LightBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (shouldShowBottomBar && !useNavigationRail) {
                        BibliobfBottomBar(
                            currentRoute = currentRoute,
                            onNavigate = { route -> navigateToTopLevel(route) }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
            val reduceAnim = ThemeState.reduceAnimations
            NavHost(
                navController = navController,
                startDestination = startDestination,
                enterTransition = {
                    if (reduceAnim) EnterTransition.None
                    else androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(220))
                },
                exitTransition = {
                    if (reduceAnim) ExitTransition.None
                    else androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(180))
                }
            ) {
                // -------------------------------------------------------------
                // 0. ANIMATED SPLASH SCREEN
                // -------------------------------------------------------------
                composable(Screen.Splash.route) {
                    SplashScreen(
                        onAnimationFinished = {
                            coroutineScope.launch {
                                val targetRoute = if (!authRepository.isLoggedIn()) {
                                    Screen.Welcome.route
                                } else {
                                    val user = withContext(Dispatchers.IO) {
                                        authRepository.getCurrentUserSync()
                                    }
                                    if (user == null) {
                                        Screen.Welcome.route
                                    } else if (!user.isProfileCompleted) {
                                        Screen.ProfileSetup.route
                                    } else if (!com.example.util.NetworkHelper.isOnline(context)) {
                                        Screen.Library.route
                                    } else {
                                        Screen.Home.route
                                    }
                                }
                                navController.navigate(targetRoute) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                }

                // -------------------------------------------------------------
                // 1. WELCOME SCREEN
                // -------------------------------------------------------------
                composable(Screen.Welcome.route) {
                    WelcomeScreen(
                        onNavigateToAuth = { isSignUp ->
                            navController.navigate(Screen.Auth.createRoute(isSignUp))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 2. AUTHENTICATION SCREEN (LOGIN & SIGN UP)
                // -------------------------------------------------------------
                composable(
                    route = Screen.Auth.route,
                    arguments = listOf(
                        navArgument("isSignUp") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { backStackEntry ->
                    val isSignUpParam = backStackEntry.arguments?.getBoolean("isSignUp") ?: false
                    AuthScreen(
                        authRepository = authRepository,
                        initialIsSignUp = isSignUpParam,
                        onAuthSuccess = { isProfileCompleted, isAdmin ->
                            if (isAdmin) {
                                navController.navigate(Screen.AdminDashboard.route) {
                                    popUpTo(0) { inclusive = true }
                                }
                            } else if (!isProfileCompleted) {
                                navController.navigate(Screen.ProfileSetup.route) {
                                    popUpTo(0) { inclusive = true }
                                }
                            } else {
                                navController.navigate(Screen.Home.route) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        },
                        onNavigateBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate(Screen.Welcome.route)
                            }
                        }
                    )
                }

                // -------------------------------------------------------------
                // 3. PROFILE SETUP SCREEN (MANDATORY INFORMATION COLLECTION)
                // -------------------------------------------------------------
                composable(Screen.ProfileSetup.route) {
                    ProfileSetupScreen(
                        authRepository = authRepository,
                        onComplete = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }

                // -------------------------------------------------------------
                // 4. MAIN HOME DASHBOARD
                // -------------------------------------------------------------
                composable(Screen.Home.route) {
                    HomeScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateToSearch = { query, grade, subject, docType, category ->
                            navController.navigate(
                                Screen.Search.createRoute(
                                    query = query,
                                    grade = grade,
                                    subject = subject,
                                    docType = docType,
                                    category = category
                                )
                            )
                        },
                        onNavigateToDetail = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        },
                        onNavigateToReader = { docId, page ->
                            navController.navigate(Screen.PdfReader.createRoute(docId, page))
                        },
                        onNavigateToAiAssistant = { docId, q ->
                            navController.navigate(Screen.AiAssistant.createRoute(docId, q))
                        },
                        onNavigateToUpload = {
                            navController.navigate(Screen.Upload.route)
                        },
                        onNavigateToScan = {
                            navController.navigate(Screen.Upload.createRoute(isRoman = false, scanMode = true))
                        },
                        onNavigateToNotifications = {
                            navController.navigate(Screen.Notifications.route)
                        },
                        onNavigateToNovels = { genre ->
                            navController.navigate(Screen.Novels.createRoute(genre))
                        },
                        onOpenGradePicker = {
                            showGradePicker = true
                        },
                        onNavigateToLibrary = {
                            navigateToTopLevel("library")
                        }
                    )
                }

                // -------------------------------------------------------------
                // 5. SEARCH & FILTERS
                // -------------------------------------------------------------
                composable(
                    route = Screen.Search.route,
                    arguments = listOf(
                        navArgument("query") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("grade") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("subject") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("docType") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("category") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { backStackEntry ->
                    val q = backStackEntry.arguments?.getString("query")?.ifBlank { null }
                    val g = backStackEntry.arguments?.getString("grade")?.ifBlank { null }
                    val s = backStackEntry.arguments?.getString("subject")?.ifBlank { null }
                    val d = backStackEntry.arguments?.getString("docType")?.ifBlank { null }
                    val c = backStackEntry.arguments?.getString("category")?.ifBlank { null }

                    SearchScreen(
                        repository = repository,
                        authRepository = authRepository,
                        initialQuery = q,
                        initialGrade = g,
                        initialSubject = s,
                        initialDocType = d,
                        initialCategory = c,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToDetail = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        },
                        onNavigateToReader = { docId, page ->
                            navController.navigate(Screen.PdfReader.createRoute(docId, page))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 6. UPLOAD / PUBLISH (SCOLAIRE OU ROMAN)
                // -------------------------------------------------------------
                composable(
                    route = Screen.Upload.route,
                    arguments = listOf(
                        navArgument("isRoman") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("scanMode") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { backStackEntry ->
                    val isRoman = backStackEntry.arguments?.getBoolean("isRoman") ?: false
                    val scanMode = backStackEntry.arguments?.getBoolean("scanMode") ?: false
                    UploadScreen(
                        repository = repository,
                        authRepository = authRepository,
                        defaultIsRoman = isRoman,
                        initialScanMode = scanMode,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToDetail = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 7. LIBRARY / DOWNLOADS (WITH PDF EXPORT)
                // -------------------------------------------------------------
                composable(Screen.Library.route) {
                    LibraryScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateToDetail = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        },
                        onNavigateToReader = { docId, page ->
                            navController.navigate(Screen.PdfReader.createRoute(docId, page))
                        },
                        onNavigateToUpload = {
                            navController.navigate(Screen.Upload.route)
                        }
                    )
                }

                // -------------------------------------------------------------
                // 7b. APPRENDRE / COURS VIDÉOS & TESTS
                // -------------------------------------------------------------
                composable(Screen.Learn.route) {
                    LearnHubScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateToAssistant = {
                            navController.navigate(Screen.AiAssistant.createRoute())
                        },
                        onNavigateToProfile = {
                            navController.navigate(Screen.Profile.route)
                        },
                        onNavigateToNotifications = {
                            navController.navigate(Screen.Notifications.route)
                        },
                        onNavigateToDoc = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 8. PROFILE & STATS
                // -------------------------------------------------------------
                composable(Screen.Profile.route) {
                    ProfileScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateToSettings = {
                            navController.navigate(Screen.Settings.route)
                        },
                        onNavigateToAbout = {
                            navController.navigate(Screen.About.route)
                        },
                        onOpenGradePicker = {
                            showGradePicker = true
                        }
                    )
                }

                // -------------------------------------------------------------
                // 8A. SETTINGS (MODIFIER INFOS, NOTIFICATIONS, ACCESSIBILITÉ & LOGOUT)
                // -------------------------------------------------------------
                composable(Screen.Settings.route) {
                    com.example.ui.screens.settings.SettingsScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToAbout = {
                            navController.navigate(Screen.About.route)
                        },
                        onNavigateToAdmin = {
                            navController.navigate(Screen.AdminDashboard.route)
                        },
                        onSignOut = {
                            com.example.ui.screens.home.HomeViewModel.clearCachedState()
                            authRepository.signOut()
                            navController.navigate(Screen.Welcome.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }

                // -------------------------------------------------------------
                // 8B. À PROPOS DE BIBLIOBF & DU CRÉATEUR
                // -------------------------------------------------------------
                composable(Screen.About.route) {
                    AboutScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToLibrary = {
                            navigateToTopLevel("library")
                        },
                        onNavigateToAssistant = {
                            navController.navigate(Screen.AiAssistant.createRoute()) {
                                launchSingleTop = true
                            }
                        },
                        onNavigateToLearn = {
                            navigateToTopLevel("learn")
                        }
                    )
                }

                // -------------------------------------------------------------
                // 9. DOCUMENT DETAIL
                // -------------------------------------------------------------
                composable(
                    route = Screen.DocumentDetail.route,
                    arguments = listOf(navArgument("docId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val docId = backStackEntry.arguments?.getString("docId").orEmpty()
                    DocumentDetailScreen(
                        docId = docId,
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToReader = { id, page ->
                            navController.navigate(Screen.PdfReader.createRoute(id, page))
                        },
                        onNavigateToCorrection = { id, corrIdx ->
                            navController.navigate(Screen.PdfReader.createRoute(id, page = 1, correctionIndex = corrIdx))
                        },
                        onNavigateToAiAssistant = { id, q ->
                            navController.navigate(Screen.AiAssistant.createRoute(id, q))
                        },
                        onNavigateToDetail = { id ->
                            navController.navigate(Screen.DocumentDetail.createRoute(id))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 10. PDF READER
                // -------------------------------------------------------------
                composable(
                    route = Screen.PdfReader.route,
                    arguments = listOf(
                        navArgument("docId") { type = NavType.StringType },
                        navArgument("page") {
                            type = NavType.IntType
                            defaultValue = 1
                        },
                        navArgument("correction") {
                            type = NavType.IntType
                            defaultValue = -1
                        }
                    )
                ) { backStackEntry ->
                    val docId = backStackEntry.arguments?.getString("docId").orEmpty()
                    val page = backStackEntry.arguments?.getInt("page") ?: 1
                    val correctionParam = backStackEntry.arguments?.getInt("correction") ?: -1
                    PdfReaderScreen(
                        docId = docId,
                        initialPage = page,
                        initialCorrectionIndex = correctionParam.takeIf { it >= 0 },
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiAssistant = { id, q ->
                            navController.navigate(Screen.AiAssistant.createRoute(id, q))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 11. AI ASSISTANT
                // -------------------------------------------------------------
                composable(
                    route = Screen.AiAssistant.route,
                    arguments = listOf(
                        navArgument("docId") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("question") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { backStackEntry ->
                    val docId = backStackEntry.arguments?.getString("docId")?.ifBlank { null }
                    val question = backStackEntry.arguments?.getString("question")?.ifBlank { null }
                    AiAssistantScreen(
                        docId = docId,
                        initialQuestion = question,
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToDocument = { targetDocId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(targetDocId))
                        },
                        onNavigateToReader = { targetDocId, page ->
                            navController.navigate(Screen.PdfReader.createRoute(targetDocId, page))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 12. NOTIFICATIONS
                // -------------------------------------------------------------
                composable(Screen.Notifications.route) {
                    NotificationsScreen(
                        repository = repository,
                        authRepository = authRepository,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToDoc = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 12B. SECTION DÉDIÉE ROMANS & LITTÉRATURE
                // -------------------------------------------------------------
                composable(
                    route = Screen.Novels.route,
                    arguments = listOf(
                        navArgument("genre") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { backStackEntry ->
                    val g = backStackEntry.arguments?.getString("genre")?.ifBlank { null }
                    NovelsScreen(
                        repository = repository,
                        authRepository = authRepository,
                        initialGenre = g,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToDetail = { docId ->
                            navController.navigate(Screen.DocumentDetail.createRoute(docId))
                        },
                        onNavigateToReader = { docId ->
                            navController.navigate(Screen.PdfReader.createRoute(docId, 1))
                        },
                        onNavigateToUploadNovel = {
                            navController.navigate(Screen.Upload.createRoute(isRoman = true))
                        }
                    )
                }

                // -------------------------------------------------------------
                // 13. ADMIN DASHBOARD (STRICT ADMIN GUARD)
                // -------------------------------------------------------------
                composable(Screen.AdminDashboard.route) {
                    var authResolved by remember { mutableStateOf(false) }
                    var resolvedAdminUser by remember { mutableStateOf<com.example.data.model.UserEntity?>(null) }

                    LaunchedEffect(Unit) {
                        val syncUser = withContext(Dispatchers.IO) {
                            authRepository.getCurrentUserSync()
                        }
                        if (!authResolved) {
                            resolvedAdminUser = syncUser
                            authResolved = true
                        }
                    }

                    LaunchedEffect(authRepository) {
                        authRepository.getCurrentUserFlow().collect { user ->
                            resolvedAdminUser = user
                            authResolved = true
                        }
                    }

                    val isAuthorizedAdmin = resolvedAdminUser?.role?.equals("ADMIN", ignoreCase = true) == true

                    LaunchedEffect(authResolved, isAuthorizedAdmin, resolvedAdminUser?.id) {
                        if (authResolved && !isAuthorizedAdmin) {
                            val fallbackRoute = if (resolvedAdminUser == null) Screen.Welcome.route else Screen.Home.route
                            navController.navigate(fallbackRoute) {
                                popUpTo(Screen.AdminDashboard.route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }

                    if (isAuthorizedAdmin) {
                        AdminDashboardScreen(
                            repository = repository,
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToDetail = { docId ->
                                navController.navigate(Screen.DocumentDetail.createRoute(docId))
                            },
                            onNavigateToPersonalAccount = {
                                navController.navigate(Screen.Home.route) {
                                    popUpTo(navController.graph.id) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onSignOut = {
                                coroutineScope.launch {
                                    com.example.ui.screens.home.HomeViewModel.clearCachedState()
                                    authRepository.signOut()
                                    navController.navigate(Screen.Welcome.route) {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                            }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                }
            }

            val routeLower = currentRoute?.lowercase().orEmpty()
            val isReadingOrExcludedRoute = routeLower.isBlank() ||
                routeLower == Screen.Home.route.lowercase() ||
                routeLower.startsWith("home") ||
                routeLower.startsWith("ai_assistant") ||
                routeLower.startsWith("admin") ||
                routeLower.startsWith("settings") ||
                routeLower.startsWith("about") ||
                routeLower.startsWith("notifications") ||
                routeLower.contains("reader") ||
                routeLower.contains("viewer") ||
                routeLower.contains("correction") ||
                routeLower.contains("pdf")

            val showFloatingAiBubble = !isAuthOrOnboardingRoute &&
                !isAdminRoute &&
                !isHomePopupActive &&
                sharedUris.isEmpty() &&
                !showGradePicker &&
                !isReadingOrExcludedRoute

            if (showFloatingAiBubble) {
                com.example.ui.components.FloatingAiBubbleOverlay(
                    currentRoute = currentRoute,
                    onOpenAssistant = { contextPrompt ->
                        navController.navigate(
                            Screen.AiAssistant.createRoute(
                                docId = null,
                                question = contextPrompt
                            )
                        ) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            com.example.ui.components.InAppNotificationBannerOverlay(
                visibleOnCurrentRoute = !isAuthOrOnboardingRoute && !isHomePopupActive && sharedUris.isEmpty(),
                isAdminUser = currentUser?.role.equals("ADMIN", ignoreCase = true),
                onOpenNotification = { banner ->
                    val docId = banner.targetDocId
                    if (!docId.isNullOrBlank()) {
                        navController.navigate(Screen.DocumentDetail.createRoute(docId)) {
                            launchSingleTop = true
                        }
                    } else {
                        navController.navigate(Screen.Notifications.route) {
                            launchSingleTop = true
                        }
                    }
                }
            )
        }
            }
        }
    }

    if (showGradePicker) {
        GradePickerDialog(
            currentGrade = currentUser?.gradeLevel ?: "3e",
            onGradeSelected = { selected ->
                coroutineScope.launch {
                    authRepository.updateGradeLevel(selected)
                }
            },
            onDismiss = { showGradePicker = false }
        )
    }
}
