package com.example.util

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt

enum class AppLockAvailability {
    AVAILABLE,
    NOT_CONFIGURED,
    UNAVAILABLE
}

object AppLockHelper {
    private const val PREFS_NAME = "compliance_guard_security"
    private const val KEY_BIOMETRIC_LOCK_ENABLED = "biometric_lock_enabled"

    fun isBiometricLockEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BIOMETRIC_LOCK_ENABLED, false)
    }

    fun setBiometricLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BIOMETRIC_LOCK_ENABLED, enabled)
            .apply()
    }

    private fun isDeviceCredentialSecure(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return keyguard?.isDeviceSecure == true
    }

    fun checkAvailability(context: Context): AppLockAvailability {
        val manager = BiometricManager.from(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            when (manager.canAuthenticate(authenticators)) {
                BiometricManager.BIOMETRIC_SUCCESS -> AppLockAvailability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AppLockAvailability.NOT_CONFIGURED
                else -> AppLockAvailability.UNAVAILABLE
            }
        } else {
            val bioResult = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            when {
                bioResult == BiometricManager.BIOMETRIC_SUCCESS -> AppLockAvailability.AVAILABLE
                isDeviceCredentialSecure(context) -> AppLockAvailability.AVAILABLE
                bioResult == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AppLockAvailability.NOT_CONFIGURED
                else -> AppLockAvailability.UNAVAILABLE
            }
        }
    }

    @Suppress("DEPRECATION")
    fun buildPromptInfo(context: Context): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ComplianceGuard AI – Sicherheitssperre")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder
                .setSubtitle("Fingerabdruck, Gesichtserkennung oder Geräte-PIN verwenden")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
        } else {
            val bioReady = BiometricManager.from(context)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
            if (isDeviceCredentialSecure(context)) {
                builder
                    .setSubtitle("Fingerabdruck oder Geräte-PIN verwenden")
                    .setDeviceCredentialAllowed(true)
            } else if (bioReady) {
                builder
                    .setSubtitle("Fingerabdruck oder biometrische Sperre verwenden")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    .setNegativeButtonText("Abbrechen")
            } else {
                builder
                    .setSubtitle("Entsperren")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    .setNegativeButtonText("Abbrechen")
            }
        }
        return builder.build()
    }

    fun shouldBypassOnError(errorCode: Int): Boolean {
        return when (errorCode) {
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_HW_UNAVAILABLE -> true
            else -> false
        }
    }

    fun errorMessageForCode(errorCode: Int): String = when (errorCode) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON ->
            "Entsperrung abgebrochen. Tippen Sie auf „Entsperren“, um fortzufahren."
        BiometricPrompt.ERROR_CANCELED ->
            "Der Entsperrdialog wurde unterbrochen. Bitte tippen Sie auf „Entsperren“."
        BiometricPrompt.ERROR_LOCKOUT ->
            "Zu viele Fehlversuche. Bitte kurz warten und erneut versuchen."
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
            "Biometrische Entsperrung vorübergehend gesperrt. Bitte Geräte-PIN verwenden."
        BiometricPrompt.ERROR_TIMEOUT ->
            "Zeitüberschreitung beim Entsperren. Bitte erneut versuchen."
        else ->
            "Entsperrung nicht möglich. Bitte erneut versuchen."
    }
}
