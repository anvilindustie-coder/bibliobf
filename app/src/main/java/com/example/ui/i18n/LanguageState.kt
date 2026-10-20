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
    private const val KEY_EXPLICIT_SET = "user_explicitly_set_language"

    var currentLanguage by mutableStateOf("fr")
        private set

    val supportedLanguages = listOf(
        LanguageItem(
            code = "fr",
            name = "Français",
            nativeName = "Français",
            region = "Langue officielle",
            flagEmoji = "FR"
        ),
        LanguageItem(
            code = "en",
            name = "Anglais",
            nativeName = "English",
            region = "International",
            flagEmoji = "EN"
        ),
        LanguageItem(
            code = "ar",
            name = "Arabe",
            nativeName = "العربية",
            region = "العالم العربي / Franco-Arabe",
            flagEmoji = "AR"
        ),
        LanguageItem(
            code = "de",
            name = "Allemand",
            nativeName = "Deutsch",
            region = "Langue vivante (LV2)",
            flagEmoji = "DE"
        )
    )

    private var sharedPreferences: SharedPreferences? = null

    fun init(context: Context, defaultCode: String? = null) {
        sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (defaultCode != null) {
            currentLanguage = if (supportedLanguages.any { it.code == defaultCode }) defaultCode else "fr"
            return
        }

        val hasUserChosen = sharedPreferences?.getBoolean(KEY_EXPLICIT_SET, false) ?: false
        if (hasUserChosen) {
            val saved = sharedPreferences?.getString(KEY_LANGUAGE, "fr") ?: "fr"
            currentLanguage = if (supportedLanguages.any { it.code == saved }) saved else "fr"
        } else {
            // Première ouverture : détecter la langue de l'appareil
            val deviceLang = java.util.Locale.getDefault().language.lowercase()
            val detected = when {
                deviceLang.startsWith("en") -> "en"
                deviceLang.startsWith("ar") -> "ar"
                deviceLang.startsWith("de") -> "de"
                deviceLang.startsWith("fr") -> "fr"
                else -> "fr"
            }
            currentLanguage = detected
            sharedPreferences?.edit()?.putString(KEY_LANGUAGE, detected)?.apply()
        }
    }

    fun setLanguage(code: String, context: Context? = null) {
        val target = if (supportedLanguages.any { it.code == code }) code else "fr"
        currentLanguage = target
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs?.edit()
            ?.putString(KEY_LANGUAGE, target)
            ?.putBoolean(KEY_EXPLICIT_SET, true)
            ?.apply()
    }

    fun getLanguageItem(code: String = currentLanguage): LanguageItem {
        return supportedLanguages.firstOrNull { it.code == code } ?: supportedLanguages.first()
    }

    fun isRtl(): Boolean {
        return currentLanguage == "ar"
    }
}
