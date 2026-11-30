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

fun ensureFirebaseApp(context: Context): FirebaseApp? {
    if (FirebaseApp.getApps(context).isNotEmpty()) {
        return FirebaseApp.getInstance()
    }
    return try {
        FirebaseApp.initializeApp(context)
    } catch (_: Throwable) {
        try {
            val opts = FirebaseOptions.Builder()
                .setProjectId(FIREBASE_FALLBACK_PROJECT_ID)
                .setApiKey(FIREBASE_FALLBACK_API_KEY)
                .setApplicationId(FIREBASE_FALLBACK_APP_ID)
                .setStorageBucket(FIREBASE_FALLBACK_STORAGE_BUCKET)
                .setGcmSenderId(FIREBASE_FALLBACK_GCM_SENDER_ID)
                .build()
            FirebaseApp.initializeApp(context, opts)
        } catch (e: Throwable) {
            Log.w(TAG, "Fallback FirebaseApp initialization failed: ${e.message}")
            null
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        ensureFirebaseApp(context) ?: return

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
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
            val directSiteKey = try {
                context.getString(com.example.R.string.recaptcha_site_key).trim()
            } catch (_: Throwable) {
                ""
            }
            val siteKey = if (directSiteKey.isNotBlank()) {
                directSiteKey
            } else {
                val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
                if (resId != 0) context.getString(resId).trim() else ""
            }.ifBlank { "6LfvoCMuAAAAAK48suCmjlZvhrZG1N1uAzvj6fUQ" }

            if (siteKey.isNotBlank()) {
                try {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance()
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } catch (recaptchaErr: Throwable) {
                    Log.w(TAG, "RecaptchaAppCheckProviderFactory install warning: ${recaptchaErr.message}")
                }
            } else {
                Log.w(TAG, "recaptcha_site_key not available in release package, continuing without AppCheck gate.")
            }
        }
    } catch (e: Throwable) {
        Log.w(TAG, "Firebase App Check non-fatal init warning: ${e.message}")
    }
}
