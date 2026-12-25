package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckStatusSnapshot(
    val initialized: Boolean = false,
    val providerMode: String = "Uninitialized",
    val hasDebugToken: Boolean = false,
    val hasRecaptchaKey: Boolean = false,
    val lastError: String? = null
)

object AppCheckStatus {
    @Volatile
    var snapshot: AppCheckStatusSnapshot = AppCheckStatusSnapshot()
        internal set

    fun diagnosticSummary(): String {
        val s = snapshot
        return when {
            !s.lastError.isNullOrBlank() -> "App Check error: ${s.lastError}"
            s.providerMode.startsWith("Debug") && !s.hasDebugToken ->
                "App Check uses Debug provider without a pre-registered token. Run via the configured debug launcher or register the device debug token in Firebase Console."
            s.providerMode.startsWith("Debug") ->
                "App Check Debug provider active with stored debug secret."
            s.providerMode.startsWith("reCAPTCHA") ->
                "App Check reCAPTCHA Enterprise provider active."
            else -> "App Check status: ${s.providerMode}"
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val hasRecaptcha = resId != 0 && runCatching { context.getString(resId).isNotBlank() }.getOrDefault(false)

        if (BuildConfig.DEBUG) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            var hasToken = false
            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() avoids race conditions with DebugAppCheckProviderFactory init.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                hasToken = true
                Log.d(TAG, "App Check debug secret configured from Intent extra.")
            } else {
                // Preserve any previously saved debug secret rather than clearing it.
                val existing = prefs.getString(DEBUG_SECRET_KEY, null)
                hasToken = !existing.isNullOrBlank()
                if (hasToken) {
                    Log.d(TAG, "Reusing persisted App Check debug secret.")
                } else {
                    Log.w(TAG, "No debug token found in Intent extra or SharedPreferences.")
                }
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckStatus.snapshot = AppCheckStatusSnapshot(
                initialized = true,
                providerMode = "Debug (Firebase App Check)",
                hasDebugToken = hasToken,
                hasRecaptchaKey = hasRecaptcha,
                lastError = null
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed (hasToken=$hasToken).")
        } else {
            if (hasRecaptcha) {
                val siteKey = context.getString(resId)
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                AppCheckStatus.snapshot = AppCheckStatusSnapshot(
                    initialized = true,
                    providerMode = "reCAPTCHA Enterprise",
                    hasDebugToken = false,
                    hasRecaptchaKey = true,
                    lastError = null
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                val errMsg = "recaptcha_site_key resource missing or blank."
                AppCheckStatus.snapshot = AppCheckStatusSnapshot(
                    initialized = false,
                    providerMode = "Missing Config",
                    hasDebugToken = false,
                    hasRecaptchaKey = false,
                    lastError = errMsg
                )
                Log.e(TAG, errMsg)
            }
        }
    } catch (e: Exception) {
        val msg = e.localizedMessage ?: e.javaClass.simpleName
        AppCheckStatus.snapshot = AppCheckStatusSnapshot(
            initialized = false,
            providerMode = "Error",
            hasDebugToken = false,
            hasRecaptchaKey = false,
            lastError = msg
        )
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

