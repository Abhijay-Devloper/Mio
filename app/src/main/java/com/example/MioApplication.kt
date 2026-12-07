package com.example

import android.app.Application
import com.example.core.calls.TelecomCallBridge
import com.example.core.notifications.MioNotificationHelper
import com.google.firebase.FirebaseApp

class MioApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    if (FirebaseApp.getApps(this).isEmpty()) {
      runCatching { FirebaseApp.initializeApp(this) }
    }
    MioNotificationHelper.ensureChannels(this)
    TelecomCallBridge.ensurePhoneAccountRegistered(this)
  }
}
