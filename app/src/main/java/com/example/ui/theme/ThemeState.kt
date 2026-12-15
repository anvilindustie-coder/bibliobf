package com.example.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object ThemeState {
    private const val PREFS_NAME = "bibliobf_theme_prefs"
    private const val KEY_THEME_MODE = "selected_theme_mode"
    private const val KEY_EXPLICIT_SET = "user_explicitly_set_theme"
    private const val KEY_USER_PREFIX = "selected_theme_user_"
    private const val KEY_TEXT_SIZE = "selected_text_size"
    private const val KEY_HIGH_CONTRAST = "selected_high_contrast"
    private const val KEY_REDUCE_ANIMATIONS = "selected_reduce_animations"
    private const val KEY_LARGE_TOUCH = "selected_large_touch"
    private const val KEY_TTS_SPEED = "selected_tts_speed"

    var themeMode by mutableStateOf("LIGHT") // SYSTEM, LIGHT, DARK - Default to Light Mode
    var isDarkMode by mutableStateOf(false)
    var isLiquidGlassEffectEnabled by mutableStateOf(true)

    // Accessibility properties
    var currentLanguage: String
        get() = com.example.ui.i18n.LanguageState.currentLanguage
        set(value) {
            com.example.ui.i18n.LanguageState.setLanguage(value)
        }
    var textSize by mutableStateOf("NORMAL") // SMALL, NORMAL, LARGE, EXTRA_LARGE
    var textSizeMultiplier by mutableFloatStateOf(1.0f)
    var highContrast by mutableStateOf(false)
    var reduceAnimations by mutableStateOf(false)
    var largeTouchTargets by mutableStateOf(false)
    var screenReaderSupport by mutableStateOf(true)
    var ttsEnabled by mutableStateOf(true)
    var ttsSpeed by mutableFloatStateOf(1.0f)

    private var sharedPreferences: SharedPreferences? = null

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPreferences = prefs
        val savedMode = normalizeThemeMode(prefs.getString(KEY_THEME_MODE, "LIGHT"))
        val systemInDark = isSystemNightMode(context)
        themeMode = savedMode
        isDarkMode = resolveIsDark(savedMode, systemInDark)

        applyTextSize(prefs.getString(KEY_TEXT_SIZE, "NORMAL") ?: "NORMAL")
        highContrast = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
        reduceAnimations = prefs.getBoolean(KEY_REDUCE_ANIMATIONS, false)
        largeTouchTargets = prefs.getBoolean(KEY_LARGE_TOUCH, false)
        ttsSpeed = prefs.getFloat(KEY_TTS_SPEED, 1.0f)
    }

    fun isSystemNightMode(context: Context): Boolean {
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun normalizeThemeMode(mode: String?): String {
        return when (mode?.trim()?.uppercase()) {
            "DARK" -> "DARK"
            "SYSTEM" -> "SYSTEM"
            else -> "LIGHT"
        }
    }

    fun resolveIsDark(mode: String, systemInDark: Boolean): Boolean {
        return when (normalizeThemeMode(mode)) {
            "DARK" -> true
            "LIGHT" -> false
            else -> systemInDark
        }
    }

    fun hasExplicitUserPreference(context: Context? = null): Boolean {
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs?.getBoolean(KEY_EXPLICIT_SET, false) ?: false
    }

    fun saveUserThemeBackup(context: Context?, userId: String, mode: String) {
        if (context == null || userId.isBlank()) return
        val prefs = sharedPreferences ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPreferences = prefs
        prefs.edit()
            .putString("$KEY_USER_PREFIX$userId", normalizeThemeMode(mode))
            .commit()
    }

    fun getPersistedThemeModeForUser(context: Context?, userId: String): String {
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userSpecific = if (userId.isNotBlank()) prefs?.getString("$KEY_USER_PREFIX$userId", null) else null
        if (!userSpecific.isNullOrBlank()) return normalizeThemeMode(userSpecific)
        if (prefs?.getBoolean(KEY_EXPLICIT_SET, false) == true) {
            return normalizeThemeMode(prefs.getString(KEY_THEME_MODE, "LIGHT"))
        }
        return normalizeThemeMode(prefs?.getString(KEY_THEME_MODE, "LIGHT"))
    }

    fun toggleDarkMode(context: Context? = null, userId: String? = null) {
        val targetMode = if (isDarkMode) "LIGHT" else "DARK"
        val systemInDark = context?.let { isSystemNightMode(it) } ?: false
        applyThemeMode(
            mode = targetMode,
            systemInDark = systemInDark,
            context = context,
            userId = userId,
            explicit = true
        )
    }

    fun applyThemeMode(
        mode: String,
        systemInDark: Boolean,
        context: Context? = null,
        userId: String? = null,
        explicit: Boolean = false
    ) {
        val normalized = normalizeThemeMode(mode)
        themeMode = normalized
        isDarkMode = resolveIsDark(normalized, systemInDark)
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs != null) {
            sharedPreferences = prefs
            val editor = prefs.edit().putString(KEY_THEME_MODE, normalized)
            if (explicit) {
                editor.putBoolean(KEY_EXPLICIT_SET, true)
            }
            if (!userId.isNullOrBlank()) {
                editor.putString("$KEY_USER_PREFIX$userId", normalized)
            }
            editor.commit()
        }
    }

    fun persistAccessibility(
        context: Context?,
        textSize: String,
        highContrast: Boolean,
        reduceAnimations: Boolean,
        largeTouchTargets: Boolean,
        ttsSpeed: Float
    ) {
        applyTextSize(textSize)
        this.highContrast = highContrast
        this.reduceAnimations = reduceAnimations
        this.largeTouchTargets = largeTouchTargets
        this.ttsSpeed = ttsSpeed
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs != null) {
            sharedPreferences = prefs
            prefs.edit()
                .putString(KEY_TEXT_SIZE, this.textSize)
                .putBoolean(KEY_HIGH_CONTRAST, highContrast)
                .putBoolean(KEY_REDUCE_ANIMATIONS, reduceAnimations)
                .putBoolean(KEY_LARGE_TOUCH, largeTouchTargets)
                .putFloat(KEY_TTS_SPEED, ttsSpeed)
                .commit()
        }
    }

    fun applyTextSize(size: String) {
        textSize = size
        textSizeMultiplier = when (size) {
            "SMALL" -> 0.85f
            "LARGE" -> 1.18f
            "EXTRA_LARGE" -> 1.35f
            else -> 1.0f
        }
    }
}
