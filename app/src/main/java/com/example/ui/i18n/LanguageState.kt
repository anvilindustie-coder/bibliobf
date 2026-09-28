package com.example.ui.i18n

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class LanguageItem(
    val code: String,
    val name: String,
    val nativeName: String,
    val region: String,
    val flagEmoji: String
)

object LanguageState {
    private const val PREFS_NAME = "bibliobf_language_prefs"
    private const val KEY_LANGUAGE = "selected_language"

    var currentLanguage by mutableStateOf("fr")
        private set

    val supportedLanguages = listOf(
        LanguageItem(
            code = "fr",
            name = "Français",
            nativeName = "Français",
            region = "Langue officielle",
            flagEmoji = "🇫🇷"
        ),
        LanguageItem(
            code = "en",
            name = "Anglais",
            nativeName = "English",
            region = "International",
            flagEmoji = "🇬🇧"
        ),
        LanguageItem(
            code = "ar",
            name = "Arabe",
            nativeName = "العربية",
            region = "العالم العربي / Franco-Arabe",
            flagEmoji = "🇸🇦"
        ),
        LanguageItem(
            code = "de",
            name = "Allemand",
            nativeName = "Deutsch",
            region = "Langue vivante (LV2)",
            flagEmoji = "🇩🇪"
        )
    )

    private var sharedPreferences: SharedPreferences? = null

    fun init(context: Context, defaultCode: String? = null) {
        sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = defaultCode ?: sharedPreferences?.getString(KEY_LANGUAGE, "fr") ?: "fr"
        currentLanguage = if (supportedLanguages.any { it.code == saved }) saved else "fr"
    }

    fun setLanguage(code: String, context: Context? = null) {
        val target = if (supportedLanguages.any { it.code == code }) code else "fr"
        currentLanguage = target
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs?.edit()?.putString(KEY_LANGUAGE, target)?.apply()
    }

    fun getLanguageItem(code: String = currentLanguage): LanguageItem {
        return supportedLanguages.firstOrNull { it.code == code } ?: supportedLanguages.first()
    }

    fun isRtl(): Boolean {
        return currentLanguage == "ar"
    }
}
