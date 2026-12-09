package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

const val FIREBASE_FALLBACK_PROJECT_ID = "biblio-bf-79bf5"
const val FIREBASE_FALLBACK_API_KEY = "AIzaSyBTnyQKtRbJJnHc5QxxddofIg7yHxhotHI"
const val FIREBASE_FALLBACK_APP_ID = "1:121549759850:android:c34bb5ad67029957c17113"
const val FIREBASE_FALLBACK_STORAGE_BUCKET = "biblio-bf-79bf5.firebasestorage.app"
const val FIREBASE_FALLBACK_GCM_SENDER_ID = "121549759850"
const val FIREBASE_FALLBACK_RECAPTCHA_SITE_KEY = "6LfvoCMuAAAAAK48suCmjlZvhrZG1N1uAzvj6fUQ"

private val FIREBASE_INIT_LOCK = Any()

fun ensureFirebaseApp(context: Context): FirebaseApp? {
    val appCtx = context.applicationContext ?: context
    try {
        if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
            return FirebaseApp.getInstance()
        }
    } catch (_: Throwable) {}

    return synchronized(FIREBASE_INIT_LOCK) {
        try {
            if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
                return@synchronized FirebaseApp.getInstance()
            }
        } catch (_: Throwable) {}

        val defaultApp = try {
            FirebaseApp.initializeApp(appCtx)
        } catch (_: Throwable) {
            null
        }
        if (defaultApp != null) {
            return@synchronized defaultApp
        }

        try {
            fun readRes(name: String, fallback: String): String {
                return try {
                    val pkgId = appCtx.resources.getIdentifier(name, "string", appCtx.packageName)
                    val id = if (pkgId != 0) pkgId else appCtx.resources.getIdentifier(name, "string", "com.example")
                    if (id != 0) appCtx.getString(id).trim().ifBlank { fallback } else fallback
                } catch (_: Throwable) {
                    fallback
                }
            }
            val opts = FirebaseOptions.Builder()
                .setProjectId(readRes("project_id", FIREBASE_FALLBACK_PROJECT_ID))
                .setApiKey(readRes("google_api_key", FIREBASE_FALLBACK_API_KEY))
                .setApplicationId(readRes("google_app_id", FIREBASE_FALLBACK_APP_ID))
                .setStorageBucket(readRes("google_storage_bucket", FIREBASE_FALLBACK_STORAGE_BUCKET))
                .setGcmSenderId(readRes("gcm_defaultSenderId", FIREBASE_FALLBACK_GCM_SENDER_ID))
                .setRecaptchaSiteKey(readRes("recaptcha_site_key", FIREBASE_FALLBACK_RECAPTCHA_SITE_KEY))
                .build()
            FirebaseApp.initializeApp(appCtx, opts)
        } catch (e: Throwable) {
            Log.w(TAG, "Fallback FirebaseApp initialization failed: ${e.message}")
            try {
                if (FirebaseApp.getApps(appCtx).isNotEmpty()) FirebaseApp.getInstance() else null
            } catch (_: Throwable) {
                null
            }
        }
    }
}


fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = ensureFirebaseApp(context) ?: return

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit required before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val optionSiteKey = app.options.recaptchaSiteKey?.trim().orEmpty()
            val directSiteKey = try {
                context.getString(com.example.R.string.recaptcha_site_key).trim()
            } catch (_: Throwable) {
                ""
            }
            val resSiteKey = if (directSiteKey.isNotBlank()) {
                directSiteKey
            } else {
                val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
                if (resId != 0) context.getString(resId).trim() else ""
            }
            val siteKey = optionSiteKey.ifBlank { resSiteKey }

            if (siteKey.isNotBlank()) {
                try {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance()
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } catch (recaptchaErr: Throwable) {
                    Log.e(TAG, "RecaptchaAppCheckProviderFactory install error", recaptchaErr)
                }
            } else {
                Log.e(TAG, "recaptcha_site_key not available in release package.")
            }
        }
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
