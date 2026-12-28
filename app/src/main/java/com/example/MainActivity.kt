package com.example

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.example.data.local.BibliobfDatabase
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.navigation.BibliobfNavGraph
import com.example.ui.theme.MyApplicationTheme
import com.example.util.CloudSyncWorker
import com.example.util.SharedImportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var database: BibliobfDatabase
    private lateinit var repository: BibliobfRepository
    private lateinit var authRepository: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.util.configureAppCheck(this, intent)
        com.example.ui.theme.ThemeState.init(applicationContext)
        com.example.ui.i18n.LanguageState.init(applicationContext)
        com.example.data.ai.AiEducationalTutor.initAppContext(applicationContext)
        com.example.data.ai.RemoteApiKeyManager.prefetchIfNeeded(applicationContext)
        com.example.data.model.RemoteSchoolsManager.prefetchAndListen(applicationContext)
        com.example.util.SmartNotificationManager.recordInstallTimeIfNeeded(applicationContext)
        com.example.util.AppForegroundTracker.setForeground(true)
        val initialDark = resolveInitialDarkMode()
        window.setBackgroundDrawableResource(
            if (initialDark) R.color.splash_window_bg_dark else R.color.splash_window_bg_light
        )
        configureEdgeToEdge(initialDark)

        // Configure global Coil ImageLoader with VPN-resilient IPv4-first HTTP/1.1 client and compliant User-Agent
        try {
            val imageOkHttp = com.example.util.NetworkHelper.vpnResilientHttp11Client.newBuilder()
                .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val orig = chain.request()
                    val host = orig.url.host.lowercase()
                    val ua = if (host.contains("wikimedia.org") || host.contains("wikipedia.org")) {
                        "BiblioBF-Educational-App/1.0 (https://bibliobf.com; contact@bibliobf.com)"
                    } else {
                        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                    }
                    val req = orig.newBuilder()
                        .header("User-Agent", ua)
                        .header("Accept", "image/webp,image/png,image/jpeg,image/*,*/*;q=0.8")
                        .build()
                    chain.proceed(req)
                }
                .build()
            coil.Coil.setImageLoader(
                coil.ImageLoader.Builder(applicationContext)
                    .okHttpClient(imageOkHttp)
                    .crossfade(true)
                    .build()
            )
        } catch (_: Throwable) {}

        // Handle documents shared from outside the application
        handleIncomingIntent(intent)

        // Initialize Database and Repositories with fail-safe boundaries
        try {
            com.example.ui.i18n.LanguageState.init(applicationContext)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "LanguageState init caught: ${e.message}")
        }

        database = BibliobfDatabase.getInstance(applicationContext)

        val firebaseService = com.example.data.firebase.FirebaseService(applicationContext)

        authRepository = AuthRepository(
            userDao = database.userDao(),
            context = applicationContext,
            firebaseService = firebaseService
        )
        repository = BibliobfRepository(
            documentDao = database.documentDao(),
            readingDao = database.readingDao(),
            interactionDao = database.interactionDao(),
            badgeDao = database.badgeDao(),
            notificationDao = database.notificationDao(),
            userDao = database.userDao(),
            chatMessageDao = database.chatMessageDao(),
            userSettingsDao = database.userSettingsDao(),
            sentNotificationLogDao = database.sentNotificationLogDao(),
            subjectDao = database.subjectDao(),
            documentRequestDao = database.documentRequestDao(),
            documentCommentDao = database.documentCommentDao(),
            educationalVideoDao = database.educationalVideoDao(),
            quizDao = database.quizDao(),
            flashcardDao = database.flashcardDao(),
            studyStatsDao = database.studyStatsDao(),
            astuceDao = database.astuceDao(),
            context = applicationContext,
            dailyActivityDao = database.dailyActivityDao(),
            firebaseService = firebaseService
        )

        // Background initializations deferred off main thread to prevent startup freezes
        lifecycleScope.launch(Dispatchers.Default) {
            try {
                com.example.util.TtsHelper.init(applicationContext)
            } catch (_: Throwable) {}
            try {
                com.example.util.SmartNotificationManager.recordAppActivity(applicationContext)
            } catch (_: Throwable) {}
        }

        // Local catalog & educational seeding runs offline-first without competing with auth network requests
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                com.example.data.seed.DatabaseSeeder.purgeSeededNovels(database.documentDao())
                database.documentDao().deleteStarterPlaceholderDocuments()
                if (database.userDao().getAllUsersDirect().isEmpty()) {
                    com.example.data.seed.DatabaseSeeder.seedAll(
                        userDao = database.userDao(),
                        documentDao = database.documentDao(),
                        badgeDao = database.badgeDao(),
                        notificationDao = database.notificationDao(),
                        seedStarterDocs = false
                    )
                }
                val existingDocIds = database.documentDao().getAllDocumentIds()
                val needsBundledCatalog = existingDocIds.size < 20 || existingDocIds.all { it.startsWith("starter_") }
                if (needsBundledCatalog) {
                    val bundled = com.example.data.remote.GitHubCatalogClient.loadBundledCatalog(applicationContext)
                    if (bundled.succeeded && bundled.activeDocs.isNotEmpty()) {
                        database.documentDao().insertDocuments(bundled.activeDocs)
                        database.documentDao().deleteStarterPlaceholderDocuments()
                        bundled.hiddenDocIds.forEach { hid ->
                            database.documentDao().deleteDocumentById(hid)
                        }
                    }
                } else {
                    database.documentDao().deleteStarterPlaceholderDocuments()
                }
                com.example.data.seed.DatabaseSeeder.seedLearningHubData(
                    videoDao = database.educationalVideoDao(),
                    quizDao = database.quizDao(),
                    flashcardDao = database.flashcardDao()
                )
                com.example.data.seed.AstucesCatalogSeeder.seedBuiltinAstuces(database.astuceDao())
            } catch (e: Throwable) {
                // Ignore local seeding errors to never crash app
            }

            // Start heavy cloud catalog & notification sync only when a user session is active
            // so login / signup never gets starved on slow cellular or VPN connections.
            try {
                var lastSyncedUserId: String? = null
                authRepository.currentUserId.collect { activeUid ->
                    if (activeUid.isNullOrBlank() || activeUid == lastSyncedUserId) {
                        return@collect
                    }
                    lastSyncedUserId = activeUid
                    try {
                        com.example.util.RealtimeNotificationSyncManager.start(applicationContext)
                        CloudSyncWorker.schedulePeriodicSync(applicationContext)
                        com.example.util.SmartNotificationWorker.schedulePeriodicCheck(applicationContext)
                    } catch (_: Throwable) {}

                    try {
                        // Apply local persisted user settings immediately before awaiting network sync
                        val localPreSync = database.userSettingsDao().getUserSettingsDirect(activeUid)
                        val systemDark = com.example.ui.theme.ThemeState.isSystemNightMode(applicationContext)
                        if (localPreSync != null) {
                            val explicitTheme = com.example.ui.theme.ThemeState.hasExplicitUserPreference(applicationContext)
                            val preTheme = if (explicitTheme) com.example.ui.theme.ThemeState.themeMode else localPreSync.themeMode
                            withContext(Dispatchers.Main) {
                                com.example.ui.theme.ThemeState.applyThemeMode(
                                    mode = preTheme,
                                    systemInDark = systemDark,
                                    context = applicationContext,
                                    userId = activeUid,
                                    explicit = explicitTheme
                                )
                            }
                        }

                        repository.syncFromCloud()
                        val currentUsr = authRepository.getCurrentUser()
                        if (currentUsr != null) {
                            com.example.util.AppAnalyticsManager.recordAppOpen(
                                context = applicationContext,
                                userId = currentUsr.id,
                                city = currentUsr.city,
                                displayName = currentUsr.fullName,
                                gradeLevel = currentUsr.gradeLevel,
                                schoolName = currentUsr.schoolName
                            )
                            repository.restoreCloudUserStateToRoom(currentUsr.id)
                            repository.persistAndSyncUserStatsSnapshot(currentUsr.id, forceCloudSync = false)
                            repository.syncAndRefreshBadges(currentUsr.id, emitCelebration = false)
                            val settings = database.userSettingsDao().getUserSettingsDirect(currentUsr.id)
                            val explicitLangSet = com.example.ui.i18n.LanguageState.hasExplicitUserPreference(applicationContext)
                            val explicitThemeSet = com.example.ui.theme.ThemeState.hasExplicitUserPreference(applicationContext)
                            val effectiveSettings = if (settings == null) {
                                val restoredLang = com.example.ui.i18n.LanguageState.getPersistedLanguageForUser(
                                    applicationContext,
                                    currentUsr.id
                                )
                                val restoredTheme = com.example.ui.theme.ThemeState.getPersistedThemeModeForUser(
                                    applicationContext,
                                    currentUsr.id
                                )
                                val created = com.example.data.model.UserSettingsEntity(
                                    userId = currentUsr.id,
                                    language = restoredLang,
                                    themeMode = restoredTheme
                                )
                                database.userSettingsDao().saveUserSettings(created)
                                created
                            } else {
                                val targetLang = if (explicitLangSet) com.example.ui.i18n.LanguageState.currentLanguage else settings.language
                                val targetTheme = if (explicitThemeSet) com.example.ui.theme.ThemeState.themeMode else settings.themeMode
                                if (settings.language != targetLang || settings.themeMode != targetTheme) {
                                    val synced = settings.copy(language = targetLang, themeMode = targetTheme)
                                    database.userSettingsDao().saveUserSettings(synced)
                                    synced
                                } else {
                                    settings
                                }
                            }

                            withContext(Dispatchers.Main) {
                                com.example.ui.i18n.LanguageState.setLanguage(
                                    code = effectiveSettings.language,
                                    context = applicationContext,
                                    explicit = explicitLangSet || effectiveSettings.language != "fr",
                                    userId = currentUsr.id
                                )
                                com.example.ui.theme.ThemeState.applyThemeMode(
                                    mode = effectiveSettings.themeMode,
                                    systemInDark = systemDark,
                                    context = applicationContext,
                                    userId = currentUsr.id,
                                    explicit = explicitThemeSet || effectiveSettings.themeMode != "LIGHT"
                                )
                                com.example.ui.theme.ThemeState.persistAccessibility(
                                    context = applicationContext,
                                    textSize = effectiveSettings.textSize,
                                    highContrast = effectiveSettings.highContrast,
                                    reduceAnimations = effectiveSettings.reduceAnimations,
                                    largeTouchTargets = effectiveSettings.largeTouchTargets,
                                    ttsSpeed = effectiveSettings.ttsVoiceSpeed
                                )
                            }
                            repository.syncBroadcastNotifications(applicationContext, currentUsr)
                        }
                        repository.cleanOrphanedCaches(applicationContext)
                    } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {}
        }

        // Initialize AppSyncManager for safe, non-saturating real-time communication
        try {
            com.example.util.AppSyncManager.startSyncLoop(
                context = applicationContext,
                repository = repository,
                getCurrentUser = { authRepository.getCurrentUser() },
                scope = lifecycleScope
            )
        } catch (e: Throwable) {
            // Safe fallback
        }

        // Record student app activity handled in background coroutine above

        setContent {
            MyApplicationTheme {
                val isDark = com.example.ui.theme.ThemeState.isDarkMode
                LaunchedEffect(isDark) {
                    configureEdgeToEdge(isDark)
                }
                val layoutDirection = if (com.example.ui.i18n.LanguageState.isRtl()) {
                    androidx.compose.ui.unit.LayoutDirection.Rtl
                } else {
                    androidx.compose.ui.unit.LayoutDirection.Ltr
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        BibliobfNavGraph(
                            repository = repository,
                            authRepository = authRepository
                        )
                    }
                }
            }
        }
    }

    private fun resolveInitialDarkMode(): Boolean {
        return when (com.example.ui.theme.ThemeState.themeMode) {
            "DARK" -> true
            "LIGHT" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun configureEdgeToEdge(isDark: Boolean) {
        if (Build.VERSION.SDK_INT >= 35) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val attrs = window.attributes
            if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS) {
                attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                window.attributes = attrs
            }
            window.isNavigationBarContrastEnforced = false
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                ) { isDark },
                navigationBarStyle = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                ) { isDark }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        com.example.util.AppForegroundTracker.setForeground(true)
        com.example.util.SmartNotificationManager.recordAppActivity(applicationContext)
        com.example.util.AppUpdateChecker.triggerBackgroundCheck(applicationContext, forceNetwork = true)
        if (::repository.isInitialized && ::authRepository.isInitialized) {
            lifecycleScope.launch(Dispatchers.IO) {
                val u = runCatching { authRepository.getCurrentUser() }.getOrNull()
                com.example.util.AppAnalyticsManager.recordAppOpen(
                    context = applicationContext,
                    userId = u?.id,
                    city = u?.city,
                    displayName = u?.fullName,
                    gradeLevel = u?.gradeLevel,
                    schoolName = u?.schoolName
                )
                runCatching { com.example.data.model.RemoteSchoolsManager.refreshIfNeeded(applicationContext) }
                if (u != null) {
                    runCatching { repository.syncBroadcastNotifications(applicationContext, u) }
                    if (u.role.equals("ADMIN", ignoreCase = true)) {
                        runCatching { com.example.util.AdminAlertMonitor.checkAndNotifyIfNeeded(applicationContext) }
                    }
                }
            }
            com.example.util.AppStudyTimeTracker.startTracking(
                scope = lifecycleScope,
                repository = repository,
                getCurrentUserId = { authRepository.currentUserId.value }
            )
        }
    }

    override fun onPause() {
        super.onPause()
        com.example.util.AppForegroundTracker.setForeground(false)
        if (::repository.isInitialized && ::authRepository.isInitialized) {
            com.example.util.AppStudyTimeTracker.flushSession(
                scope = lifecycleScope,
                repository = repository,
                getCurrentUserId = { authRepository.currentUserId.value }
            )
        }
    }

    override fun onStop() {
        super.onStop()
        com.example.util.AppForegroundTracker.setForeground(false)
        com.example.util.NotificationAlarmScheduler.scheduleNextAlarm(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        // Extract targeted document from smart/broadcast notifications
        val targetDocId = intent.getStringExtra("NAVIGATE_DOC_ID")
            ?: intent.getStringExtra("EXTRA_TARGET_DOC_ID")
        if (!targetDocId.isNullOrBlank()) {
            com.example.util.PendingNotificationManager.setPendingDocId(targetDocId)
        }

        val action = intent.action
        val uris = mutableListOf<Uri>()

        try {
            if (Intent.ACTION_SEND == action) {
                @Suppress("DEPRECATION")
                val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: intent.data
                if (streamUri != null) {
                    uris.add(streamUri)
                }
            } else if (Intent.ACTION_SEND_MULTIPLE == action) {
                @Suppress("DEPRECATION")
                val streamUris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                if (streamUris != null) {
                    uris.addAll(streamUris.filterNotNull())
                }
            } else if (Intent.ACTION_VIEW == action) {
                val dataUri = intent.data
                if (dataUri != null) {
                    uris.add(dataUri)
                }
            }
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Erreur extraction intent stream: ${e.message}")
        }

        if (uris.isNotEmpty()) {
            SharedImportManager.setPendingUris(uris)
        }
    }
}
