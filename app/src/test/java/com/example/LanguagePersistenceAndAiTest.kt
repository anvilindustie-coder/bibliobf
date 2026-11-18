package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiEducationalTutor
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LanguageState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguagePersistenceAndAiTest {

    private lateinit var context: Context
    private lateinit var originalLocale: Locale

    @Before
    fun setup() {
        originalLocale = Locale.getDefault()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("bibliobf_language_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        LanguageState.setLanguage("fr", context, explicit = true)
    }

    @Test
    fun englishDeviceLocaleNeverOverridesDefaultFrenchOnInstallOrUpdate() {
        // Simulate English Android device / emulator
        Locale.setDefault(Locale.ENGLISH)

        LanguageState.init(context)
        assertEquals("fr", LanguageState.currentLanguage)
        assertEquals("Accueil", AppStrings.t("nav_home"))
        assertEquals("Bibliothèque", AppStrings.t("nav_library"))
        assertEquals("Paramètres de l'application", AppStrings.t("profile_menu_settings"))
        assertFalse(LanguageState.hasExplicitUserPreference(context))
    }

    @Test
    fun legacyAutoDetectedEnglishWithoutExplicitFlagResetsToFrenchOnUpdate() {
        Locale.setDefault(Locale.ENGLISH)
        // Simulate legacy update state where old code wrote "en" without explicit flag
        context.getSharedPreferences("bibliobf_language_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("selected_language", "en")
            .putBoolean("user_explicitly_set_language", false)
            .commit()

        LanguageState.init(context)
        assertEquals("fr", LanguageState.currentLanguage)
        assertEquals("Accueil", AppStrings.t("nav_home"))
    }

    @Test
    fun explicitUserLanguageChoiceSurvivesInitAndUpdatesUiStrings() {
        Locale.setDefault(Locale.ENGLISH)
        LanguageState.init(context)
        assertEquals("fr", LanguageState.currentLanguage)

        // User explicitly selects English, then switches back to French
        LanguageState.setLanguage("en", context, explicit = true, userId = "user_bf_1")
        assertTrue(LanguageState.hasExplicitUserPreference(context))
        LanguageState.init(context)
        assertEquals("en", LanguageState.currentLanguage)
        assertEquals("Home", AppStrings.t("nav_home"))

        LanguageState.setLanguage("fr", context, explicit = true, userId = "user_bf_1")
        LanguageState.init(context)
        assertEquals("fr", LanguageState.currentLanguage)
        assertEquals("fr", LanguageState.getPersistedLanguageForUser(context, "user_bf_1"))
        assertEquals("Accueil", AppStrings.t("nav_home"))
        assertEquals("Options & Informations", AppStrings.t("profile_options_title"))
    }

    @Test
    fun aiTutorLanguageDetectionStaysFrenchForShortOrTechnicalFrenchQueries() {
        assertEquals("fr", AiEducationalTutor.detectResponseLanguage("NVIDIA", "fr"))
        assertEquals("fr", AiEducationalTutor.detectResponseLanguage("2x + 5 = 11", "fr"))
        assertEquals("fr", AiEducationalTutor.detectResponseLanguage("cest quoi la photosynthese ?", "fr"))
        assertEquals("fr", AiEducationalTutor.detectResponseLanguage("Explique NVIDIA et CUDA", "fr"))
        assertEquals("en", AiEducationalTutor.detectResponseLanguage("What is photosynthesis and how does it work?", "fr"))
    }
}
