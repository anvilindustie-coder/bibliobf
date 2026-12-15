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
const val FIREBASE_FALLBACK_APP_ID = "1:121549759850:android:c34bb5ad67029957c17113"
const val FIREBASE_FALLBACK_STORAGE_BUCKET = "biblio-bf-79bf5.firebasestorage.app"
const val FIREBASE_FALLBACK_GCM_SENDER_ID = "121549759850"

private val FIREBASE_INIT_LOCK = Any()

private fun readFirebaseStringRes(context: Context, name: String, fallback: String = ""): String {
    val appCtx = context.applicationContext ?: context
    return try {
        val pkgId = appCtx.resources.getIdentifier(name, "string", appCtx.packageName)
        val id = if (pkgId != 0) pkgId else appCtx.resources.getIdentifier(name, "string", "com.example")
        if (id != 0) appCtx.getString(id).trim().ifBlank { fallback } else fallback
    } catch (_: Throwable) {
        fallback
    }
}

fun resolveFirebaseWebApiKey(context: Context): String {
    val appCtx = context.applicationContext ?: context
    return try {
        val fromApp = if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
            FirebaseApp.getInstance().options.apiKey?.trim().orEmpty()
        } else ""
        fromApp.ifBlank { readFirebaseStringRes(appCtx, "google_api_key", "") }
    } catch (_: Throwable) {
        readFirebaseStringRes(appCtx, "google_api_key", "")
    }
}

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
            val builder = FirebaseOptions.Builder()
                .setProjectId(readFirebaseStringRes(appCtx, "project_id", FIREBASE_FALLBACK_PROJECT_ID))
                .setApplicationId(readFirebaseStringRes(appCtx, "google_app_id", FIREBASE_FALLBACK_APP_ID))
                .setStorageBucket(readFirebaseStringRes(appCtx, "google_storage_bucket", FIREBASE_FALLBACK_STORAGE_BUCKET))
                .setGcmSenderId(readFirebaseStringRes(appCtx, "gcm_defaultSenderId", FIREBASE_FALLBACK_GCM_SENDER_ID))

            val apiKey = readFirebaseStringRes(appCtx, "google_api_key", "")
            if (apiKey.isNotBlank()) {
                builder.setApiKey(apiKey)
            }
            val recaptchaKey = readFirebaseStringRes(appCtx, RECAPTCHA_SITE_KEY_RES, "")
            if (recaptchaKey.isNotBlank()) {
                builder.setRecaptchaSiteKey(recaptchaKey)
            }
            FirebaseApp.initializeApp(appCtx, builder.build())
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
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance()
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
