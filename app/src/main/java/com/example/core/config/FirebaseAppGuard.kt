package com.example.core.config

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Prevents uncaught IllegalStateException crashes when FirebaseApp failed to initialize
 * (e.g. cold boot / Direct Boot / background service startup edge cases).
 */
object FirebaseAppGuard {
  private const val TAG = "FirebaseAppGuard"

  fun ensureInitialized(context: Context): Boolean {
    val appCtx = context.applicationContext
    val alreadyInitialized = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
    if (alreadyInitialized) return true
    return runCatching {
      FirebaseApp.initializeApp(appCtx) != null || FirebaseApp.getApps(appCtx).isNotEmpty()
    }.onFailure { err ->
      Log.e(TAG, "Firebase initialization unavailable: ${err.javaClass.simpleName}")
    }.getOrDefault(false)
  }

  fun safeAuthOrNull(context: Context): FirebaseAuth? {
    if (!ensureInitialized(context)) return null
    return runCatching { Firebase.auth }.getOrNull()
  }

  fun safeFirestoreOrNull(context: Context): FirebaseFirestore? {
    val appCtx = context.applicationContext
    if (!ensureInitialized(appCtx)) return null
    return runCatching {
      FirebaseFirestore.getInstance(appCtx.getString(R.string.firestore_database_id))
    }.getOrNull()
  }
}
