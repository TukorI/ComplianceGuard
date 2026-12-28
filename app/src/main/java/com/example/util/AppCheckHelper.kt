package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val TAG = "AppCheckHelper"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            val firebaseAppCheck = Firebase.appCheck
            if (com.example.BuildConfig.DEBUG) {
                firebaseAppCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
            } else {
                firebaseAppCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
            }
            Log.d(TAG, "Initialized App Check Provider Factory")
        } else {
            Log.w(TAG, "FirebaseApp not initialized (google-services.json missing); skipping App Check")
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize App Check", e)
    }
}
