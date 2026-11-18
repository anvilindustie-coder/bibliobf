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
    private const val KEY_USER_PREFIX = "selected_language_user_"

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
            currentLanguage = normalizeSupportedCode(defaultCode)
            return
        }

        val hasUserChosen = sharedPreferences?.getBoolean(KEY_EXPLICIT_SET, false) ?: false
        if (hasUserChosen) {
            val saved = sharedPreferences?.getString(KEY_LANGUAGE, "fr") ?: "fr"
            currentLanguage = normalizeSupportedCode(saved)
        } else {
            // BiblioBF default language is ALWAYS French ("fr"), never overridden by OS Locale
            // (so updates / fresh installs on English-UI devices never force English UI or AI).
            currentLanguage = "fr"
            sharedPreferences?.edit()?.putString(KEY_LANGUAGE, "fr")?.apply()
        }
    }

    fun hasExplicitUserPreference(context: Context? = null): Boolean {
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs?.getBoolean(KEY_EXPLICIT_SET, false) ?: false
    }

    fun setLanguage(
        code: String,
        context: Context? = null,
        explicit: Boolean = true,
        userId: String? = null
    ) {
        val target = normalizeSupportedCode(code)
        currentLanguage = target
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs != null) {
            sharedPreferences = prefs
            val editor = prefs.edit().putString(KEY_LANGUAGE, target)
            if (explicit) {
                editor.putBoolean(KEY_EXPLICIT_SET, true)
            }
            if (!userId.isNullOrBlank()) {
                editor.putString("$KEY_USER_PREFIX$userId", target)
            }
            editor.commit()
        }
    }

    fun saveUserLanguageBackup(context: Context?, userId: String, code: String) {
        if (context == null || userId.isBlank()) return
        val prefs = sharedPreferences ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPreferences = prefs
        prefs.edit().putString("$KEY_USER_PREFIX$userId", normalizeSupportedCode(code)).commit()
    }

    fun getPersistedLanguageForUser(context: Context?, userId: String): String {
        val prefs = sharedPreferences ?: context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val userSpecific = if (userId.isNotBlank()) prefs?.getString("$KEY_USER_PREFIX$userId", null) else null
        if (!userSpecific.isNullOrBlank()) return normalizeSupportedCode(userSpecific)
        if (prefs?.getBoolean(KEY_EXPLICIT_SET, false) == true) {
            return normalizeSupportedCode(prefs.getString(KEY_LANGUAGE, "fr"))
        }
        return "fr"
    }

    fun normalizeSupportedCode(code: String?): String {
        val clean = code?.trim()?.lowercase().orEmpty()
        return if (supportedLanguages.any { it.code == clean }) clean else "fr"
    }

    fun getLanguageItem(code: String = currentLanguage): LanguageItem {
        return supportedLanguages.firstOrNull { it.code == code } ?: supportedLanguages.first()
    }

    fun isRtl(): Boolean {
        return currentLanguage == "ar"
    }
}
