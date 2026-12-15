package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.ThemeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemePersistenceTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("bibliobf_theme_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun darkModeSelection_persistsImmediatelyAcrossColdRestart() {
        ThemeState.applyThemeMode(
            mode = "DARK",
            systemInDark = false,
            context = context,
            userId = "user_dark_1",
            explicit = true
        )
        assertEquals("DARK", ThemeState.themeMode)
        assertTrue(ThemeState.isDarkMode)

        // Simule un redémarrage complet à froid en réinitialisant l'état en mémoire
        ThemeState.themeMode = "LIGHT"
        ThemeState.isDarkMode = false

        ThemeState.init(context)
        assertEquals("DARK", ThemeState.themeMode)
        assertTrue(ThemeState.isDarkMode)
        assertTrue(ThemeState.hasExplicitUserPreference(context))
        assertEquals("DARK", ThemeState.getPersistedThemeModeForUser(context, "user_dark_1"))
    }

    @Test
    fun lightModeSelection_overridesAndPersistsCorrectly() {
        ThemeState.applyThemeMode(
            mode = "DARK",
            systemInDark = false,
            context = context,
            userId = "user_light_2",
            explicit = true
        )
        ThemeState.applyThemeMode(
            mode = "LIGHT",
            systemInDark = true,
            context = context,
            userId = "user_light_2",
            explicit = true
        )

        ThemeState.themeMode = "SYSTEM"
        ThemeState.isDarkMode = true

        ThemeState.init(context)
        assertEquals("LIGHT", ThemeState.themeMode)
        assertFalse(ThemeState.isDarkMode)
    }
}
