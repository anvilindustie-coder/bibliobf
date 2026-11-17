package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object ThemeState {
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

    fun toggleDarkMode() {
        isDarkMode = !isDarkMode
        themeMode = if (isDarkMode) "DARK" else "LIGHT"
    }

    fun applyThemeMode(mode: String, systemInDark: Boolean) {
        themeMode = mode
        isDarkMode = when (mode) {
            "DARK" -> true
            "LIGHT" -> false
            else -> systemInDark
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

