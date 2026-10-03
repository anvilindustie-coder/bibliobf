package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.data.local.BibliobfDatabase
import com.example.data.repository.AuthRepository
import com.example.data.repository.BibliobfRepository
import com.example.ui.navigation.BibliobfNavGraph
import com.example.ui.theme.MyApplicationTheme
import com.example.util.CloudSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var database: BibliobfDatabase
    private lateinit var repository: BibliobfRepository
    private lateinit var authRepository: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize Database and Repositories with fail-safe boundaries
        try {
            com.example.ui.i18n.LanguageState.init(applicationContext)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "LanguageState init caught: ${e.message}")
        }

        try {
            database = BibliobfDatabase.getInstance(applicationContext)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Database init caught: ${e.message}")
        }

        val supabaseService = try {
            com.example.data.supabase.SupabaseService(applicationContext)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "SupabaseService init caught: ${e.message}")
            com.example.data.supabase.SupabaseService(applicationContext)
        }

        authRepository = AuthRepository(
            userDao = database.userDao(),
            context = applicationContext,
            supabaseService = supabaseService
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
            supabaseService = supabaseService,
            subjectDao = database.subjectDao()
        )

        // Background initializations with fail-safe error boundaries
        try {
            CloudSyncWorker.schedulePeriodicSync(applicationContext)
        } catch (e: Throwable) {
            // Ignored if WorkManager unavailable
        }
        try {
            com.example.util.SmartNotificationWorker.schedulePeriodicCheck(applicationContext)
        } catch (e: Throwable) {
            // Ignored if WorkManager unavailable
        }
        try {
            com.example.util.TtsHelper.init(applicationContext)
        } catch (e: Throwable) {
            // Ignored if TTS unavailable
        }

        // Clean up any automatically generated novel documents per user request
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                com.example.data.seed.DatabaseSeeder.purgeSeededNovels(database.documentDao())
                if (database.userDao().getAllUsersDirect().isEmpty()) {
                    com.example.data.seed.DatabaseSeeder.seedAll(
                        userDao = database.userDao(),
                        documentDao = database.documentDao(),
                        badgeDao = database.badgeDao(),
                        notificationDao = database.notificationDao(),
                        readingDao = database.readingDao(),
                        interactionDao = database.interactionDao()
                    )
                }
                repository.syncFromCloud()
                val activeUsers = database.userDao().getAllUsersDirect()
                val currentUsr = activeUsers.firstOrNull()
                if (currentUsr != null) {
                    repository.syncAndRefreshBadges(currentUsr.id)
                    val settings = database.userSettingsDao().getUserSettingsDirect(currentUsr.id)
                    if (settings != null) {
                        withContext(Dispatchers.Main) {
                            com.example.ui.i18n.LanguageState.setLanguage(settings.language, applicationContext)
                            com.example.ui.theme.ThemeState.applyThemeMode(settings.themeMode, com.example.ui.theme.ThemeState.isDarkMode)
                            com.example.ui.theme.ThemeState.applyTextSize(settings.textSize)
                            com.example.ui.theme.ThemeState.highContrast = settings.highContrast
                            com.example.ui.theme.ThemeState.reduceAnimations = settings.reduceAnimations
                            com.example.ui.theme.ThemeState.largeTouchTargets = settings.largeTouchTargets
                        }
                    }
                }
                for (user in activeUsers) {
                    repository.syncBroadcastNotifications(applicationContext, user)
                }
                repository.cleanOrphanedCaches(applicationContext)
            } catch (e: Throwable) {
                // Ignore background sync errors to never crash app
            }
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

        // Record student app activity for intelligent notifications
        com.example.util.SmartNotificationManager.recordAppActivity(applicationContext)

        setContent {
            MyApplicationTheme {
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

    override fun onResume() {
        super.onResume()
        com.example.util.SmartNotificationManager.recordAppActivity(applicationContext)
    }
}
